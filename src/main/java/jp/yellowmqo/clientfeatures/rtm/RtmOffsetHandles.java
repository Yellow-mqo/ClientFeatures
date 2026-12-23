package jp.yellowmqo.clientfeatures.rtm;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.tileentity.TileEntity;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * RTMのオフセット画面(GuiChangeOffset)で、モデルの中心を回り込む専用カメラに切り替え、
 * 位置の矢印・回転のリング・大きさの点をドラッグして値を変更できるようにします。
 * 左側のボタンで操作の種類を選び、選んだ種類のハンドルだけを表示します。
 */
public final class RtmOffsetHandles {
    /** 操作の種類です。 */
    static final int MODE_POSITION = 0, MODE_ROTATION = 1, MODE_SCALE = 2;

    /**
     * 左側のボタンです。上から位置・回転の軸ごとのボタン(左がモデル軸、右がワールド軸)と大きさ、
     * 一番下に視点を原点に・リセット・初期化です。
     */
    static final int BUTTON_SCALE = 962, BUTTON_RESET = 963, BUTTON_ZERO = 964, BUTTON_CENTER = 965,
        BUTTON_MOVE_WORLD = 967, BUTTON_MOVE_MODEL = 968, BUTTON_TURN_WORLD = 969, BUTTON_TURN_MODEL = 970;

    /** 軸のボタンの幅と、見出しの文字の高さ(GUI px)です。2つを隙間なく並べ、他のボタンの幅(64)に揃えます。高さは標準の20です。 */
    static final int AXIS_BUTTON = 32, LABEL_HEIGHT = 11;

    /** 見出しとボタンの縦の位置です。 */
    static final int MOVE_LABEL_Y = 8, MOVE_ROW_Y = MOVE_LABEL_Y + LABEL_HEIGHT, TURN_LABEL_Y = MOVE_ROW_Y + 20 + 6,
        TURN_ROW_Y = TURN_LABEL_Y + LABEL_HEIGHT, SCALE_LABEL_Y = TURN_ROW_Y + 20 + 6, SCALE_ROW_Y = SCALE_LABEL_Y + LABEL_HEIGHT;

    static final int BUTTON_WIDTH = 64, BUTTON_LEFT = 6;

    /** 左のボタンの列と、右の入力欄の列の幅です。文字が読めるよう、この範囲だけ背景を暗くします。 */
    static final int LEFT_PANEL = BUTTON_LEFT + BUTTON_WIDTH + 6, RIGHT_PANEL = 112;

    private static final String[] FIELD_NAMES = {"fieldOffsetX", "fieldOffsetY", "fieldOffsetZ",
        "fieldRotationRoll", "fieldRotationPitch", "fieldRotationYaw", "fieldScale"};

    static final Map<GuiScreen, RtmOffsetState> STATES = new WeakHashMap<GuiScreen, RtmOffsetState>();

    private static Field tileField;

    private static final Field[] textFields = new Field[RtmOffsetValues.VALUES];

    private static Method[] getters, setters;

    static boolean failed;

    private static RtmOrbitCamera activeCamera;

    /**
     * 位置の矢印(worldMove)と回転のリング(worldTurn)を、ワールドの軸に合わせるならtrue、モデルの今の向きに合わせるならfalseです。
     * 位置と回転で別々に選べ、ゲームを終えるまで覚えます。
     */
    static boolean worldMove, worldTurn;

    private RtmOffsetHandles() {}

    static boolean active() { return RtmToolsSettings.enabled && RtmToolsSettings.offsetHandles; }

    /** ハンドルを付けているオフセット画面ならtrueです。ボタンの説明を出すために使います。 */
    public static boolean handles(GuiScreen screen) { return active() && !failed && STATES.containsKey(screen); }

    /** 専用カメラで見ている間はtrueです。HUDを隠すために使います。 */
    static boolean cameraActive() { return activeCamera != null; }

    /** TileEntityPlaceableの各値の取得とModelObject.renderの先頭から呼ばれます。 */
    public static void probe(Object tile, int kind) { RtmOffsetProbe.probe(tile, kind); }

    /** GuiChangeOffset.initGuiの最後に呼ばれます。左側に操作の種類とリセットのボタンを置きます。 */
    @SuppressWarnings("unchecked")
    public static void initButtons(GuiScreen screen, List<?> list) {
        if (!active() || failed) return;
        try {
            RtmOffsetState state = state(screen);
            if (state == null) return;
            // 画面の作り直しで入力欄も作り直されるため、毎回取り直します。
            for (int i = 0; i < RtmOffsetValues.VALUES; i++) state.fields[i] = (GuiTextField) textFields[i].get(screen);
            List<GuiButton> buttons = (List<GuiButton>) list;
            // 位置・回転は、操作の種類と軸を1回で選べるよう、モデル軸(立方体)とワールド軸(地球)の2つずつ並べます。
            int right = BUTTON_LEFT + AXIS_BUTTON;
            buttons.add(new RtmAxisButton(BUTTON_MOVE_MODEL, BUTTON_LEFT, MOVE_ROW_Y, AXIS_BUTTON, RtmAxisButton.CUBE));
            buttons.add(new RtmAxisButton(BUTTON_MOVE_WORLD, right, MOVE_ROW_Y, AXIS_BUTTON, RtmAxisButton.GLOBE));
            buttons.add(new RtmAxisButton(BUTTON_TURN_MODEL, BUTTON_LEFT, TURN_ROW_Y, AXIS_BUTTON, RtmAxisButton.CUBE));
            buttons.add(new RtmAxisButton(BUTTON_TURN_WORLD, right, TURN_ROW_Y, AXIS_BUTTON, RtmAxisButton.GLOBE));
            // 大きさには軸がないため、同じ見出しと絵の形で横長のボタンを1つ置きます。
            buttons.add(new RtmAxisButton(BUTTON_SCALE, BUTTON_LEFT, SCALE_ROW_Y, BUTTON_WIDTH, RtmAxisButton.SCALE));
            // 下部の「適用」などと重なる狭い画面では、一段上に置きます。
            int bottom = screen.height - 28 - (screen.width / 2 - 158 < LEFT_PANEL ? 24 : 0);
            // 押すたびに有効・無効が切り替わり、有効の間はへこんだ見た目にします。
            buttons.add(new RtmToggleButton(BUTTON_CENTER, BUTTON_LEFT, bottom - 48, BUTTON_WIDTH, "視点を原点に"));
            buttons.add(new GuiButtonExt(BUTTON_RESET, BUTTON_LEFT, bottom - 24, BUTTON_WIDTH, 20, "リセット"));
            buttons.add(new GuiButtonExt(BUTTON_ZERO, BUTTON_LEFT, bottom, BUTTON_WIDTH, 20, "初期化"));
            updateButtons(state, buttons);
        } catch (Exception exception) {
            disable(screen, exception);
        }
    }

    static void updateButtons(RtmOffsetState state, List<GuiButton> buttons) {
        for (GuiButton button : buttons) {
            if (button.id == BUTTON_SCALE) button.enabled = state.mode != MODE_SCALE;
            if (button instanceof RtmToggleButton && button.id == BUTTON_CENTER) ((RtmToggleButton) button).on = RtmToolsSettings.offsetHandlesFollowOrigin;
            if (button instanceof RtmAxisButton && axisMode(button.id) >= 0) {
                RtmAxisButton axis = (RtmAxisButton) button;
                int mode = axisMode(button.id);
                boolean selected = (mode == MODE_POSITION ? worldMove : worldTurn) == axis.world;
                // 操作中のボタンは、標準のボタンと同じく押せない(へこんだ)見た目にします。
                axis.enabled = !(selected && state.mode == mode);
            }
        }
    }

    /** 軸のボタンが選ぶ操作の種類です。軸のボタンでなければ-1です。 */
    static int axisMode(int id) {
        if (id == BUTTON_MOVE_WORLD || id == BUTTON_MOVE_MODEL) return MODE_POSITION;
        if (id == BUTTON_TURN_WORLD || id == BUTTON_TURN_MODEL) return MODE_ROTATION;
        return -1;
    }

    /** 軸のボタンを押したときに、操作の種類と、その種類の軸を切り替えます。 */
    static void selectAxis(RtmOffsetState state, int id) {
        int mode = axisMode(id);
        if (mode < 0) return;
        boolean world = id == BUTTON_MOVE_WORLD || id == BUTTON_TURN_WORLD;
        if (mode == MODE_POSITION) worldMove = world; else worldTurn = world;
        state.mode = mode;
    }

    /** GuiChangeOffset.drawScreenの背景描画の代わりに呼ばれます。 */
    public static void drawBackground(GuiScreen screen, int mouseX, int mouseY, float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!active() || failed || mc.theWorld == null) { screen.drawDefaultBackground(); return; }
        try {
            RtmOffsetState state = state(screen);
            if (state == null) { screen.drawDefaultBackground(); return; }
            syncPreview(state);
            if (state.camera != null) {
                // HUDを隠している間は、画面用の行列を他の処理に頼らず整えてから描きます。
                mc.entityRenderer.setupOverlayRendering();
            }
            // 面の裏表の省略と深度の比較は画面によって違うため、元の状態を覚えて戻します。
            boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            float[] projectionMatrix;
            try {
                projectionMatrix = RtmOffsetProbe.probeModel((TileEntity) state.tile, partialTicks);
            } finally {
                RtmOffsetPainter.restoreGuiState(cull, depthTest);
            }
            if (projectionMatrix == null) { screen.drawDefaultBackground(); return; }
            float[][] frames = RtmOffsetProbe.probes.clone();
            int[] order = RtmOffsetProbe.probeOrder.clone();
            float[] values = values(state.tile);
            float mx = Mouse.getX() * screen.width / (float) mc.displayWidth;
            float my = screen.height - Mouse.getY() * screen.height / (float) mc.displayHeight - 1;
            if (state.camera == null) {
                // 最初の描画で求めたモデルの中心を、専用カメラの注視点にします。
                double[] center = RtmOffsetProbe.world(frames[RtmOffsetProbe.PROBE_OFFSET], values);
                if (center == null) { screen.drawDefaultBackground(); return; }
                closeCamera();
                RtmOffsetProbe.logFrames((TileEntity) state.tile, frames, order, values, center);
                state.camera = new RtmOrbitCamera(mc, center[0], center[1], center[2]);
                activeCamera = state.camera;
                // 視点が切り替わるのは次のフレームからなので、このフレームは元の画面のまま描きます。
                screen.drawDefaultBackground();
                state.lastMouseX = mx; state.lastMouseY = my;
                return;
            }
            if (!state.camera.valid()) { disable(screen, new IllegalStateException("ワールドが変わりました")); screen.drawDefaultBackground(); return; }
            state.originWorld = RtmOffsetProbe.world(frames[RtmOffsetProbe.PROBE_OFFSET], values);
            // 「視点を原点に」が有効なら、動かしている間はそのままにし、手を離した後に原点へ一度に移します。
            if (followsOrigin(state) && state.originWorld != null) {
                state.camera.follow(state.originWorld[0], state.originWorld[1], state.originWorld[2]);
            }
            FloatBuffer view = RtmOffsetProbe.matrix(true);
            if (view != null) {
                state.view = new float[16];
                RtmOffsetProbe.rewind(view).get(state.view); RtmOffsetProbe.rewind(view);
            }
            RtmOffsetLayout.updateScreen(state, projectionMatrix, frames, order, values, screen.width, screen.height);
            if (state.guide) RtmOffsetInput.ignoreMouse(state, mx, my); else RtmOffsetInput.handleMouse(state, screen, mx, my);
            state.camera.apply();
            try {
                RtmOffsetPainter.drawHandles(state, mc.displayWidth / (float) Math.max(1, screen.width));
            } finally {
                RtmOffsetPainter.restoreGuiState(cull, depthTest);
                // モデルの深度は以降の画面部品に使わないため消します。
                GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            }
            // 入力欄の見出しやボタンの文字が読めるよう、左右の列だけ背景を暗くします。
            Gui.drawRect(0, 0, LEFT_PANEL, screen.height, 0x90000000);
            Gui.drawRect(screen.width - RIGHT_PANEL, 0, screen.width, screen.height, 0x90000000);
            // 軸のボタンの見出しは、ボタンの外に左揃えで書きます。
            RtmOffsetPainter.drawLabels(mc.fontRenderer);
            RtmOffsetPainter.drawInput(state);
        } catch (RuntimeException exception) {
            disable(screen, exception);
        }
    }

    private static void disable(GuiScreen screen, Exception exception) {
        // RTMの版が違うなどで扱えない場合は、以後は元の画面のまま使えるようにします。
        failed = true;
        closeCamera();
        org.apache.logging.log4j.LogManager.getLogger("ClientFeatures").warn("RTMのオフセット画面のハンドルを無効にしました", exception);
    }

    private static void closeCamera() {
        if (activeCamera != null) activeCamera.close();
        activeCamera = null;
    }

    /** GuiChangeOffset.actionPerformedの先頭から呼ばれます。 */
    @SuppressWarnings("unchecked")
    public static void beforeAction(GuiScreen screen, GuiButton button) {
        RtmOffsetState state = STATES.get(screen);
        if (state == null || failed) return;
        syncPreview(state);
        if (button.id == BUTTON_SCALE || axisMode(button.id) >= 0) {
            if (button.id == BUTTON_SCALE) state.mode = MODE_SCALE; else selectAxis(state, button.id);
            state.dragging = state.hover = -1;
            RtmOffsetInput.closeInput(state);
            updateButtons(state, (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n"));
        }
        if (button.id == BUTTON_CENTER) {
            // 有効にすると、すぐに回り込む中心を今のモデルの原点(オフセットを掛けた位置)へ移します。
            RtmToolsSettings.offsetHandlesFollowOrigin = !RtmToolsSettings.offsetHandlesFollowOrigin;
            RtmToolsSettings.save();
            updateButtons(state, (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n"));
        }
        if (button.id == BUTTON_RESET || button.id == BUTTON_ZERO) {
            RtmOffsetInput.closeInput(state);
            int from = state.mode == MODE_POSITION ? 0 : state.mode == MODE_ROTATION ? RtmOffsetValues.ROLL : RtmOffsetValues.SCALE;
            int to = state.mode == MODE_POSITION ? 2 : state.mode == MODE_ROTATION ? RtmOffsetValues.YAW : RtmOffsetValues.SCALE;
            for (int i = from; i <= to; i++) {
                // リセットは開いたとき(または最後に適用したとき)の値に、初期化は0(大きさは1)に戻します。
                float value = button.id == BUTTON_RESET ? state.committed[i] : i == RtmOffsetValues.SCALE ? 1 : 0;
                state.fields[i].setText(String.valueOf(value));
            }
            syncPreview(state);
        }
        // 0: 適用して閉じる、2: 適用。どちらも入力欄の値がRTMによってそのまま確定されます。
        if (button.id == 0) state.closingApplied = true;
        if (button.id == 0 || button.id == 2) state.committed = values(state.tile);
    }

    /** GuiChangeOffsetを閉じたときに呼ばれます。視点を戻し、適用せずに閉じた場合はプレビューで変えたモデルを元に戻します。 */
    public static void closed(GuiScreen screen) {
        RtmOffsetState state = STATES.remove(screen);
        if (state != null && state.camera != null) {
            state.camera.close();
            if (activeCamera == state.camera) activeCamera = null;
        }
        if (state == null || state.closingApplied || state.committed == null || failed) return;
        apply(state.tile, state.committed, values(state.tile));
    }

    private static RtmOffsetState state(GuiScreen screen) {
        RtmOffsetState state = STATES.get(screen);
        if (state != null) return state;
        try {
            if (tileField == null) {
                tileField = declared(screen.getClass(), "tileEntity");
                for (int i = 0; i < RtmOffsetValues.VALUES; i++) textFields[i] = declared(screen.getClass(), FIELD_NAMES[i]);
            }
            Object tile = tileField.get(screen);
            if (!(tile instanceof TileEntity)) return null;
            if (getters == null) {
                Class<?> placeable = tile.getClass();
                while (placeable != null && !placeable.getName().equals("jp.ngt.ngtlib.block.TileEntityPlaceable")) placeable = placeable.getSuperclass();
                if (placeable == null) return null;
                Method[] get = new Method[RtmOffsetValues.VALUES], set = new Method[RtmOffsetValues.VALUES];
                String[] names = {"OffsetX", "OffsetY", "OffsetZ", "RotationRoll", "RotationPitch", "RotationYaw", "Scale"};
                for (int i = 0; i < RtmOffsetValues.VALUES; i++) get[i] = placeable.getMethod("get" + names[i]);
                set[0] = placeable.getMethod("setOffset", float.class, float.class, float.class, boolean.class);
                for (int i = RtmOffsetValues.ROLL; i < RtmOffsetValues.VALUES; i++) set[i] = placeable.getMethod("set" + names[i], float.class, boolean.class);
                getters = get;
                setters = set;
            }
            GuiTextField[] fields = new GuiTextField[RtmOffsetValues.VALUES];
            for (int i = 0; i < RtmOffsetValues.VALUES; i++) {
                fields[i] = (GuiTextField) textFields[i].get(screen);
                if (fields[i] == null) return null;
            }
            state = new RtmOffsetState();
            state.tile = tile;
            state.fields = fields;
            state.committed = values(tile);
            // 初めて開いたときだけ案内を出します。途中で画面を閉じても、次からは出しません。
            if (!RtmToolsSettings.offsetHandlesGuideShown) {
                state.guide = true;
                RtmToolsSettings.offsetHandlesGuideShown = true;
                RtmToolsSettings.save();
            }
            STATES.put(screen, state);
            return state;
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
    }

    private static Field declared(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    static float[] values(Object tile) {
        try {
            float[] values = new float[RtmOffsetValues.VALUES];
            for (int i = 0; i < RtmOffsetValues.VALUES; i++) values[i] = (Float) getters[i].invoke(tile);
            return values;
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
    }

    /** 変わった値だけを設定します。第2引数falseで、サーバーへ送らず手元の表示だけを変えます。送信はRTMの「適用」が行います。 */
    private static void apply(Object tile, float[] next, float[] current) {
        try {
            if (next[0] != current[0] || next[1] != current[1] || next[2] != current[2]) setters[0].invoke(tile, next[0], next[1], next[2], false);
            for (int i = RtmOffsetValues.ROLL; i < RtmOffsetValues.VALUES; i++) if (next[i] != current[i]) setters[i].invoke(tile, next[i], false);
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
    }

    /** 入力欄の値をモデルの表示へ反映します。数値として読めない欄は今の値のままにします。 */
    static void syncPreview(RtmOffsetState state) {
        float[] current = values(state.tile), next = current.clone();
        for (int i = 0; i < RtmOffsetValues.VALUES; i++) {
            Float value = RtmOffsetValues.parse(state.fields[i].getText());
            if (value != null) next[i] = value;
        }
        // 大きさはRTMの「適用」と同じ範囲に収めます。
        next[RtmOffsetValues.SCALE] = Math.max(0.01F, Math.min(RtmOffsetValues.SCALE_MAX, next[RtmOffsetValues.SCALE]));
        apply(state.tile, next, current);
    }

    /** GuiChangeOffset.keyTypedの先頭から呼ばれます。入力欄を開いている間は、キーをすべて入力欄で受け取ります。 */
    public static boolean keyTyped(GuiScreen screen, char character, int key) {
        RtmOffsetState state = STATES.get(screen);
        if (state == null || state.input == null || failed) return false;
        try {
            // Enterで反映し、Escで反映せずに閉じます。Escで画面は閉じません。
            if (key == 28 || key == 156) RtmOffsetInput.applyInput(state);
            else if (key == 1) RtmOffsetInput.closeInput(state);
            else {
                // 半角の数字・小数点・マイナス以外の文字(全角を含む)は受け付けません。Ctrl操作や削除・カーソル移動のキーは通します。
                if (RtmOffsetValues.numeric(character) || character < 32 || character == 127 || GuiScreen.isCtrlKeyDown()) state.input.textboxKeyTyped(character, key);
                RtmOffsetInput.sanitizeInput(state.input);
            }
        } catch (RuntimeException exception) {
            disable(screen, exception);
        }
        return true;
    }

    /** GuiChangeOffset.mouseClickedの先頭から呼ばれます。入力欄の上なら入力欄で受け取り、外を押したら反映せずに閉じます。 */
    public static boolean mouseClicked(GuiScreen screen, int mx, int my, int button) {
        RtmOffsetState state = STATES.get(screen);
        if (state == null || failed) return false;
        if (state.guide) {
            // 案内を出している間のクリックは、ボタンや入力欄には渡しません。案内のOKボタンだけで閉じます。
            int[] ok = state.guideOk;
            if (button == 0 && ok != null && mx >= ok[0] && mx < ok[2] && my >= ok[1] && my < ok[3]) {
                state.guide = false;
                Minecraft mc = Minecraft.getMinecraft();
                if (mc != null && mc.getSoundHandler() != null) {
                    mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.func_147674_a(
                        new net.minecraft.util.ResourceLocation("gui.button.press"), 1.0F));
                }
            }
            return true;
        }
        if (state.input == null) return false;
        if (RtmOffsetInput.overInput(state, mx, my)) {
            state.input.mouseClicked(mx, my, button);
            state.input.setFocused(true);
            return true;
        }
        RtmOffsetInput.closeInput(state);
        return false;
    }

    /** 視点を原点へ移すならtrueです。ハンドルをドラッグしている間は動かしません。 */
    static boolean followsOrigin(RtmOffsetState state) { return RtmToolsSettings.offsetHandlesFollowOrigin && state.dragging < 0; }

    /** 案内を出している画面ならtrueです。 */
    static boolean guideShowing(GuiScreen screen) { return guideState(screen) != null; }

    /** 案内を出している画面の状態です。出していなければnullです。 */
    static RtmOffsetState guideState(GuiScreen screen) {
        RtmOffsetState state = STATES.get(screen);
        return state != null && state.guide && !failed ? state : null;
    }
}
