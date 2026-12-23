package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLContext;

// 時間方向に蓄積するシェーダーの画像と視点を、広角の各方向で独立させます。
public final class CameraShaderViews {
    private static final Map<Object, Previous> matrices = new IdentityHashMap<>();
    private static final List<History> histories = new ArrayList<>();
    private static boolean enabled;
    private static int view, cycle;
    private static int timeCycle = -1, deltaCycle = -1;
    private static float time, delta;
    private static Object pipeline, targets;
    private static int framebuffer;
    private static int[] parityFrames = new int[5];
    private static boolean[] savedParity = new boolean[5];
    // 撮影で描画先の大きさを変えるとき、変える前の時間方向の画像を控えて、変えた後の描画先へ引き伸ばして書き戻します。
    private static Object lastPipeline;
    private static final List<Carried> carried = new ArrayList<>();
    private static boolean carryPending, carryApplied, keepAfterApply;
    // 拡大前に控えた元の大きさの画像です。拡大後の書き戻しに使った後も残し、元の大きさへ戻すときに同じ大きさのまま書き戻します。
    // 大きい画像を縮めて書き戻すと時間がかかるうえ、撮影前のプレビューの履歴の方が戻った直後の画面と合います。
    private static final List<Carried> kept = new ArrayList<>();
    // 使い終えた控えの画像です。大きい画像の削除は撮影中に行うと止まる時間が延びるため、撮影後のフレームで1枚ずつ削除します。
    private static final java.util.ArrayDeque<Integer> retired = new java.util.ArrayDeque<>();

    private CameraShaderViews() {}

    static void frame(boolean value) {
        if (!retired.isEmpty() && !CameraCaptureRenderer.active()) GL11.glDeleteTextures(retired.poll());
        if (!value && enabled) close();
        enabled = value;
        view = 0;
        cycle++;
        CameraShaderExposure.reset();
    }

    public static java.util.function.IntSupplier frameCounter(java.util.function.IntSupplier original) {
        return () -> enabled ? cycle % 720720 : original.getAsInt();
    }

    public static int frameNumber(int original) { return enabled ? cycle % 720720 : original; }

    public static float frameTime(float original, boolean accumulated) {
        if (!enabled) return original;
        if (accumulated) {
            if (timeCycle != cycle) { timeCycle = cycle; time = original; }
            return time;
        }
        if (deltaCycle != cycle) { deltaCycle = cycle; delta = original; }
        return delta;
    }

    static boolean enabled() { return enabled; }
    /**
     * 撮影の描画中かです。元の大きさへ戻した後の描き直しは表示に使うため、プレビューと同じく方向ごとの履歴を使います。
     * 撮影中として扱うと、広げて戻した直後の空の履歴で正面を描き、撮影の直後に右側が一瞬暗くなります。
     */
    static boolean capturing() { return CameraCaptureRenderer.active() && !CameraCaptureRenderer.restoring(); }
    static void direction(int value) { view = value; }
    public static boolean auxiliary() { return enabled && view > 0; }

    public static Object previous(Object original, Object current) {
        if (!enabled || capturing()) return enabled ? current : original;
        Previous entry = matrices.get(current);
        if (entry == null) { entry = new Previous(); matrices.put(current, entry); }
        if (entry.cycles[view] != cycle) {
            entry.previous[view] = entry.latest[view] == null ? copy(current) : entry.latest[view];
            entry.latest[view] = copy(current);
            entry.cycles[view] = cycle;
        }
        return entry.previous[view];
    }

    public static void restore(Object owner) {
        CameraCaptureRenderer.probe("描画の準備(描画先の作り直しを含む)");
        lastPipeline = owner; applyCarry(owner);
        CameraCaptureRenderer.probe("履歴の書き戻し");
        transfer(owner, false, false);
    }
    public static void save(Object owner) {
        CameraCaptureRenderer.probe("ワールドの描画とシェーダーの合成");
        lastPipeline = owner; transfer(owner, true, false);
    }

    /**
     * 描画先の大きさを変える直前に呼び、消さずに次のフレームへ持ち越す画像(TAAの履歴など)を控えます。
     * 大きさを変えると履歴は空になり、物の縁に暗さが残るため、次の描画の準備の後で控えた画像を引き伸ばして書き戻します。
     * 控えられたらtrueです。広角の各方向で履歴を分けている間は、その仕組みに任せて控えません。
     */
    static boolean carryHistory() { return carryHistory(false); }
    /** keepがtrueなら、書き戻した後も控えを残し、restoreKeptで元の大きさへ戻すときに使えるようにします。 */
    static boolean carryHistory(boolean keep) {
        discardCarry();
        carryApplied = false;
        keepAfterApply = keep;
        if (lastPipeline == null || enabled || !GLContext.getCapabilities().OpenGL30) return false;
        if (framebuffer == 0) framebuffer = GL30.glGenFramebuffers();
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        CameraRenderState state = new CameraRenderState();
        try {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            Object currentTargets = field(lastPipeline, "renderTargets");
            Map<?, ?> settings = (Map<?, ?>) call(call(field(lastPipeline, "packDirectives"), "getRenderTargetDirectives"), "getRenderTargetSettings");
            int count = (Integer) call(currentTargets, "getRenderTargetCount");
            for (int i = 0; i < count; i++) {
                Object setting = settings.get(i);
                if (setting == null || (Boolean) call(setting, "shouldClear")) continue;
                Object target = call(currentTargets, "get", i);
                if (target == null) continue;
                Carried item = new Carried(i, (Integer) call(target, "getWidth"), (Integer) call(target, "getHeight"),
                    (Integer) call(call(target, "getInternalFormat"), "getGlFormat"),
                    (Integer) call(field(target, "format"), "getGlFormat"), (Integer) call(field(target, "type"), "getGlFormat"));
                carried.add(item);
                int[] live = {(Integer) call(target, "getMainTexture"), (Integer) call(target, "getAltTexture")};
                for (int side = 0; side < 2; side++) {
                    item.images[side] = item.allocate();
                    copyImage(live[side], item.images[side], item.width, item.height);
                }
            }
            carryPending = !carried.isEmpty();
            return carryPending;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            discardCarry();
            return false;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            state.close();
        }
    }

    /** 直前に控えた画像を、描画の準備で書き戻せたかです。 */
    static boolean carryApplied() { return carryApplied; }

    /**
     * 拡大前に控えて残しておいた画像を、次の描画の準備で書き戻すよう予約します。残っていなければfalseで、
     * その場合は呼び出し側がcarryHistoryで今の画像を控えます。
     */
    static boolean restoreKept() {
        if (kept.isEmpty() || enabled) return false;
        List<Carried> original = new ArrayList<>(kept);
        kept.clear();
        discardCarry();
        carried.addAll(original);
        carryApplied = false;
        keepAfterApply = false;
        carryPending = true;
        return true;
    }

    /** 控えた画像を使わずに捨てます。画像の削除は撮影後のフレームへ回します。 */
    static void discardCarry() {
        carryPending = false;
        for (Carried item : carried) item.retire();
        carried.clear();
        for (Carried item : kept) item.retire();
        kept.clear();
    }

    /** 削除を待っている控えの画像の数です。 */
    static int retiredImages() { return retired.size(); }

    private static void applyCarry(Object owner) {
        if (!carryPending) return;
        carryPending = false;
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        CameraRenderState state = new CameraRenderState();
        int source = GL30.glGenFramebuffers(), destination = GL30.glGenFramebuffers();
        try {
            if (owner != lastPipeline || enabled) return;
            Object currentTargets = field(owner, "renderTargets");
            int count = (Integer) call(currentTargets, "getRenderTargetCount");
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            for (Carried item : carried) {
                if (item.index >= count) continue;
                Object target = call(currentTargets, "get", item.index);
                if (target == null) continue;
                int width = (Integer) call(target, "getWidth"), height = (Integer) call(target, "getHeight");
                int[] live = {(Integer) call(target, "getMainTexture"), (Integer) call(target, "getAltTexture")};
                for (int side = 0; side < 2; side++) {
                    if (width == item.width && height == item.height && GLContext.getCapabilities().OpenGL43) {
                        // 同じ大きさなら、引き伸ばさずにそのまま写します。
                        GL43.glCopyImageSubData(item.images[side], GL11.GL_TEXTURE_2D, 0, 0, 0, 0,
                            live[side], GL11.GL_TEXTURE_2D, 0, 0, 0, 0, width, height, 1);
                        continue;
                    }
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source);
                    GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, item.images[side], 0);
                    GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destination);
                    GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, live[side], 0);
                    GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
                    GL30.glBlitFramebuffer(0, 0, item.width, item.height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT,
                        carryFilter(item.format));
                }
                call(target, "markBothDirty");
            }
            carryApplied = true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // 書き戻せなくても、撮影側の描き重ねでなじませます。
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL30.glDeleteFramebuffers(source);
            GL30.glDeleteFramebuffers(destination);
            state.close();
            if (carryApplied && keepAfterApply) {
                // 拡大前の画像は、元の大きさへ戻すときのために残します。
                kept.addAll(carried);
                carried.clear();
                carryPending = false;
            } else discardCarry();
            keepAfterApply = false;
        }
    }

    /** 整数の画像は補間できないため最も近い画素を、それ以外は線形補間で引き伸ばします。 */
    static int carryFilter(int format) {
        boolean integer = format == GL30.GL_RG_INTEGER || format >= GL30.GL_RED_INTEGER && format <= GL30.GL_BGRA_INTEGER;
        return integer ? GL11.GL_NEAREST : GL11.GL_LINEAR;
    }

    static void center() {
        if (!enabled || CameraCaptureRenderer.active()) return;
        view = 0;
        if (pipeline != null) transfer(pipeline, false, true);
        for (Map.Entry<Object, Previous> item : matrices.entrySet()) {
            Object source = item.getValue().latest[0];
            if (source == null) continue;
            try {
                for (Method method : item.getKey().getClass().getMethods()) {
                    Class<?>[] parameters = method.getParameterTypes();
                    if ("set".equals(method.getName()) && parameters.length == 1 && parameters[0].isInstance(source)) {
                        method.invoke(item.getKey(), source);
                        break;
                    }
                }
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("正面の視点を復元できません", exception);
            }
        }
    }

    private static void transfer(Object owner, boolean save, boolean atEnd) {
        // 撮影中は1つの投影で描き重ねるため、広角の方向ごとの履歴には触れません。
        // 触れると、拡大した大きさで履歴を作り直したり、正面の履歴の偶奇を撮影の描画で上書きしたりして、
        // 撮影後のプレビューで方向ごとの画像が入れ替わり、景色が二重に写ります。
        if (!enabled || capturing() || !GLContext.getCapabilities().OpenGL30) return;
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        CameraRenderState state = new CameraRenderState();
        try {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            Object currentTargets = field(owner, "renderTargets");
            // 描画先の一覧が作り直されただけなら(撮影で広げて戻したときなど)、控えた履歴はsynchronizeTargetsで引き継ぎます。
            if (owner != pipeline) clearImages();
            pipeline = owner;
            targets = currentTargets;
            if (!save) synchronizeTargets(owner);
            Object parity = field(owner, "parityState");
            boolean odd = (Boolean) call(parity, "isOdd");
            java.util.Set<?> parityBuffers = (java.util.Set<?>) call(parity, "parityBuffers");
            boolean swap = !save && parityFrames[view] != 0 && (savedParity[view] == odd) != atEnd;
            if (framebuffer == 0) framebuffer = GL30.glGenFramebuffers();
            for (History history : histories) {
                if (history.images[view][0] == 0) history.allocate(view);
                boolean flip = swap && parityBuffers.contains(history.index);
                for (int side = 0; side < 2; side++) {
                    int source = history.live[side];
                    int stored = history.images[view][save ? side : side ^ (flip ? 1 : 0)];
                    if (save) copyImage(source, stored, history.width, history.height);
                    else copyImage(stored, source, history.width, history.height);
                }
                if (!save) call(history.target, "markBothDirty");
            }
            if (save) { savedParity[view] = odd; parityFrames[view] = cycle; }
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("広角シェーダーの履歴を切り替えられません", exception);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            state.close();
        }
    }

    private static void synchronizeTargets(Object owner) throws ReflectiveOperationException {
        Object directives = call(field(owner, "packDirectives"), "getRenderTargetDirectives");
        Map<?, ?> settings = (Map<?, ?>) call(directives, "getRenderTargetSettings");
        int count = (Integer) call(targets, "getRenderTargetCount");
        List<History> current = new ArrayList<>();
        boolean changed = false;
        for (int i = 0; i < count; i++) {
            Object setting = settings.get(i);
            if (setting == null || (Boolean) call(setting, "shouldClear")) continue;
            Object target = call(targets, "get", i);
            if (target == null) continue;
            int width = (Integer) call(target, "getWidth"), height = (Integer) call(target, "getHeight");
            int main = (Integer) call(target, "getMainTexture"), alt = (Integer) call(target, "getAltTexture");
            int internal = (Integer) call(call(target, "getInternalFormat"), "getGlFormat");
            int format = (Integer) call(field(target, "format"), "getGlFormat"), type = (Integer) call(field(target, "type"), "getGlFormat");
            History existing = null;
            for (History history : histories) if (history.index == i) existing = history;
            if (existing != null && existing.width == width && existing.height == height
                    && existing.internal == internal && existing.format == format && existing.type == type) {
                // 同じ大きさと形式で作り直されただけなら、方向ごとに控えた履歴を残して新しい画像へ付け替えます。
                // 捨てると、撮影で描画先を広げて戻した後に、全方向の履歴が空から始まり数フレーム暗くなります。
                existing.target = target; existing.live[0] = main; existing.live[1] = alt;
            } else {
                if (existing != null) existing.close();
                existing = new History(target, i, width, height, main, alt, internal, format, type);
                changed = true;
            }
            current.add(existing);
        }
        for (History history : histories) if (!current.contains(history)) history.close();
        histories.clear();
        histories.addAll(current);
        if (changed) {
            matrices.clear();
            parityFrames = new int[5];
        }
    }

    private static void copyImage(int source, int destination, int width, int height) {
        if (GLContext.getCapabilities().OpenGL43) {
            GL43.glCopyImageSubData(source, GL11.GL_TEXTURE_2D, 0, 0, 0, 0,
                destination, GL11.GL_TEXTURE_2D, 0, 0, 0, 0, width, height, 1);
        } else {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, source, 0);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, destination);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        }
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static Object call(Object owner, String name, Object... arguments) throws ReflectiveOperationException {
        for (Method method : owner.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().length == arguments.length)
                return method.invoke(owner, arguments);
        }
        throw new NoSuchMethodException(owner.getClass().getName() + "." + name);
    }

    private static Object copy(Object value) {
        try {
            for (Constructor<?> constructor : value.getClass().getConstructors()) {
                Class<?>[] parameters = constructor.getParameterTypes();
                if (parameters.length == 1 && parameters[0].isInstance(value)) return constructor.newInstance(value);
            }
            throw new NoSuchMethodException(value.getClass().getName());
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("広角の視点履歴を保持できません", exception);
        }
    }

    private static void clearImages() {
        for (History history : histories) history.close();
        histories.clear();
        parityFrames = new int[5];
    }

    static void close() {
        clearImages();
        CameraShaderExposure.close();
        matrices.clear();
        pipeline = targets = null;
        if (framebuffer != 0) { GL30.glDeleteFramebuffers(framebuffer); framebuffer = 0; }
    }

    private static final class Previous {
        final int[] cycles = {-1, -1, -1, -1, -1};
        final Object[] previous = new Object[5], latest = new Object[5];
    }

    private static final class Carried {
        final int index, width, height, internal, format, type;
        final int[] images = new int[2];

        Carried(int index, int width, int height, int internal, int format, int type) {
            this.index = index; this.width = width; this.height = height;
            this.internal = internal; this.format = format; this.type = type;
        }

        int allocate() {
            int texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, width, height, 0, format, type, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            return texture;
        }

        void retire() {
            for (int i = 0; i < 2; i++) if (images[i] != 0) { retired.add(images[i]); images[i] = 0; }
        }
    }

    private static final class History {
        Object target;
        final int index, width, height, internal, format, type;
        final int[] live;
        final int[][] images = new int[5][2];

        History(Object target, int index, int width, int height, int main, int alt, int internal, int format, int type) {
            this.target = target;
            this.index = index; this.width = width; this.height = height;
            this.internal = internal; this.format = format; this.type = type;
            live = new int[] {main, alt};
        }

        void allocate(int view) {
            for (int i = 0; i < 2; i++) {
                images[view][i] = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, images[view][i]);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, width, height, 0, format, type, (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, images[view][i], 0);
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL11.glColorMask(true, true, true, true);
                if (format == GL30.GL_RG_INTEGER || format >= GL30.GL_RED_INTEGER && format <= GL30.GL_BGRA_INTEGER) {
                    if (type == GL11.GL_UNSIGNED_INT || type == GL11.GL_UNSIGNED_SHORT || type == GL11.GL_UNSIGNED_BYTE)
                        GL30.glClearBufferu(GL11.GL_COLOR, 0, BufferUtils.createIntBuffer(4));
                    else GL30.glClearBuffer(GL11.GL_COLOR, 0, BufferUtils.createIntBuffer(4));
                } else GL30.glClearBuffer(GL11.GL_COLOR, 0, BufferUtils.createFloatBuffer(4));
            }
        }

        void close() {
            for (int[] pair : images) for (int texture : pair) if (texture != 0) GL11.glDeleteTextures(texture);
            for (int[] pair : images) java.util.Arrays.fill(pair, 0);
        }
    }
}
