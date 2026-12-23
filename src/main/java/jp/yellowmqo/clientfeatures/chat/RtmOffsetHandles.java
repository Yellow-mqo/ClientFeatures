package jp.yellowmqo.clientfeatures.chat;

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
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * RTMのオフセット画面(GuiChangeOffset)で、モデルの中心を回り込む専用カメラに切り替え、
 * 位置の矢印・回転のリング・大きさの点をドラッグして値を変更できるようにします。
 * 左側のボタンで操作の種類を選び、選んだ種類のハンドルだけを表示します。
 */
public final class RtmOffsetHandles {
    /** 位置・回転・大きさとも1/64ずつ変えます(回転は1/64度)。2進数で割り切れるため、小数の桁が増えすぎません。 */
    static final float STEP = 1 / 64F, ANGLE_STEP = STEP, SCALE_MIN = 1 / 64F, SCALE_MAX = 10;
    /** 上へ60 GUI px動かすと大きさが2倍になります。 */
    static final float SCALE_DRAG = 60;
    /** 矢印の長さ(画面の高さに対する割合)、リングの半径(矢印に対する倍率)と帯の幅(半径に対する割合)です。 */
    static final float HANDLE_SCREEN = 0.12F, RING_RATIO = 1.35F, RING_WIDTH = 0.08F;
    /** つかめる範囲と、大きさの四角の半分の大きさ(GUI座標)です。 */
    static final float GRAB_DISTANCE = 6, SQUARE = 4;
    static final int RING_SEGMENTS = 64, CONE_SIDES = 12;
    /** 値の並びです。入力欄もこの順で扱います。 */
    static final int ROLL = 3, PITCH = 4, YAW = 5, SCALE = 6, VALUES = 7;
    /** 描画中に記録する座標系です。回転は、その回転値を読んだ時点(回転を掛ける直前)の座標系です。 */
    static final int PROBE_OFFSET = 0, PROBE_ROLL = 1, PROBE_PITCH = 2, PROBE_YAW = 3, PROBE_RENDER = 4, PROBES = 5;
    /** RTMはRoll・Pitch・Yawの順に、それぞれZ・X・Y軸まわりで回します。 */
    static final int[] ROTATION_AXIS = {-1, -1, -1, 2, 0, 1};
    static final int[] COLORS = {0xFF4040, 0x40E040, 0x4080FF};
    static final int HOVER_COLOR = 0xFFE040;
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
    /** 何も描いていないリングの重なりの優先順です。後ほど上に描き、つかむときも上のリングを優先します。 */
    static final int[] RING_ORDER = {ROLL, PITCH, YAW};
    /** 球の手前側とみなす範囲の余裕(半径に対する割合)です。正面から見るリングが数値の誤差で欠けないようにします。 */
    static final float FRONT_MARGIN = 1.0E-3F;
    static final int BUTTON_WIDTH = 64, BUTTON_LEFT = 6;
    /** 左のボタンの列と、右の入力欄の列の幅です。文字が読めるよう、この範囲だけ背景を暗くします。 */
    static final int LEFT_PANEL = BUTTON_LEFT + BUTTON_WIDTH + 6, RIGHT_PANEL = 112;
    private static final String[] FIELD_NAMES = {"fieldOffsetX", "fieldOffsetY", "fieldOffsetZ",
        "fieldRotationRoll", "fieldRotationPitch", "fieldRotationYaw", "fieldScale"};

    private static final Map<GuiScreen, State> STATES = new WeakHashMap<GuiScreen, State>();
    private static final FloatBuffer PROBE = BufferUtils.createFloatBuffer(16);
    private static final float[][] probes = new float[PROBES][];
    /** 各座標系を記録した順番です。回転の前後関係の確認に使います。 */
    private static final int[] probeOrder = new int[PROBES];
    private static int probeCount;
    private static volatile Object probeTarget;
    /** 描き直しているスレッド、その時点のカメラの行列と、ブロックの中心(カメラからの相対位置)です。 */
    private static volatile Thread probeThread;
    static float[] probeView;
    static double[] probeBlock;
    private static Field modelview, projection, tileField;
    private static final Field[] textFields = new Field[VALUES];
    private static Method[] getters, setters;
    private static boolean failed;
    private static RtmOrbitCamera activeCamera;
    /**
     * 位置の矢印(worldMove)と回転のリング(worldTurn)を、ワールドの軸に合わせるならtrue、モデルの今の向きに合わせるならfalseです。
     * 位置と回転で別々に選べ、ゲームを終えるまで覚えます。
     */
    static boolean worldMove, worldTurn;

    private RtmOffsetHandles() {}

    static boolean active() { return Settings.enabled && Settings.offsetHandles; }

    /** ハンドルを付けているオフセット画面ならtrueです。ボタンの説明を出すために使います。 */
    public static boolean handles(GuiScreen screen) { return active() && !failed && STATES.containsKey(screen); }

    /** 専用カメラで見ている間はtrueです。HUDを隠すために使います。 */
    static boolean cameraActive() { return activeCamera != null; }

    /** 画面ごとの状態です。値は入力欄と同じ並び(ROLLなどの定数)で持ちます。 */
    static final class State {
        Object tile;
        GuiTextField[] fields;
        float[] committed;
        RtmOrbitCamera camera;
        boolean closingApplied, wasDown, orbiting;
        /** 初回の案内(ボタンの周りだけを明るく残す)を出している間はtrueです。案内のOKボタンで閉じます。 */
        boolean guide;
        /** 案内を出し始めた時刻(0は未描画)と、描いたOKボタンの範囲(左・上・右・下、まだ出していなければnull)です。 */
        long guideStart;
        int[] guideOk;
        int mode = MODE_POSITION;
        /** 0-2: 位置の矢印、3-5: 回転のリング、6: 大きさの点です。 */
        int hover = -1, dragging = -1;
        float startMouseX, startMouseY, startValue, lastAngle, totalAngle, tangentRadius, lastMouseX, lastMouseY;
        float[] dragVector, tangent;
        /** モデルの原点の奥行きでの、1 GUI pxあたりの長さ(ブロック)です。視点が寄るほど小さくなります。 */
        float blocksPerPixel;
        /** 位置のドラッグに使う割合(始めた時点の値。途中のホイールに合わせて変えます)と、これまでの移動量・直前のマウスの位置です。 */
        float dragRate, dragMoved, dragX, dragY;
        /** 回転のドラッグを始めた時点の値・実際の回転行列と、直前に求めた実際の角度(ラジアン)です。 */
        float[] startValues;
        double[][] startRotation;
        double[] lastActual;
        /** ワールドの軸のリングを回すときの、回転を掛ける直前の座標系で見た回転軸(単位ベクトル)です。モデルの軸ならnullです。 */
        double[] dragAxis;
        float[] screenOrigin;
        /** モデルの原点のワールド座標です。 */
        double[] originWorld;
        float[] projection;
        /** カメラの行列(ワールドの軸を視点座標へ移す)と、オフセットの値を掛ける座標系です。 */
        float[] view, offsetFrame;
        /** ハンドルの配置に使った値です。 */
        float[] shownValues;
        /** 矢印の向き(視点座標の単位ベクトル)と、ドラッグを始めた時点のオフセット・つかんだ矢印の向きです。 */
        final float[][] moveAxes = new float[3][];
        float[] startOffsets, dragAxisEye;
        final float[][] screenAxes = new float[3][];
        final float[][][] cones = new float[3][][];
        final float[] handleLengths = new float[3];
        /** リングの中心線・帯の両端の画面上の点です。 */
        final float[][][] ringPoints = new float[VALUES][][];
        final float[][][] ringEdgeA = new float[VALUES][][], ringEdgeB = new float[VALUES][][];
        /** リングの中心線・帯の両端の視点座標です。 */
        final float[][][] ringEye = new float[VALUES][][], ringEyeA = new float[VALUES][][], ringEyeB = new float[VALUES][][];
        /** 各点が、リングが囲む球のカメラ側の半分にどれだけ入っているかです。0以上の所だけを描き、つかめます。 */
        final float[][] ringFront = new float[VALUES][];
        float[] ringCenter;
        final int[] ringOrientation = new int[VALUES];
        /** リングをワールドの軸に合わせて置いたならtrueです。そのときの各リングの回転軸(視点座標)も持ちます。 */
        boolean ringWorld;
        final float[][] ringAxisEye = new float[VALUES][];
        /** リングを回す直前の座標系(Rollを掛ける直前)です。 */
        float[] rotationBase;
        /** ワールドの軸のリングを回している間の、回転軸(視点座標)と今の回転量(ラジアン)です。手を離すとリングは元の向きに戻ります。 */
        float[] turnAxisEye;
        float turnRadians;
        /** 右ボタンを押したときのハンドルと位置です。動かさずに離すと数値の入力欄を開き、動かすと回り込みにします。 */
        int rightTarget = -1;
        float rightX, rightY;
        boolean wasRight;
        /** ハンドルを右クリックして開いた数値の入力欄と、その対象のハンドルです。 */
        GuiTextField input;
        int inputTarget = -1;
        /** 大きさの入力欄を開いた時点の大きさです。入れた倍率をこれに掛けます。0なら今の大きさを使います。 */
        float inputScale;
        /** 入力値に対して実際に回る向きです(天井に付けた機械のYawなどは-1)。 */
        final int[] signs = {1, 1, 1};
        /** Roll・Pitch・Yawのうち、描画で使われているものです。 */
        final boolean[] rotates = new boolean[3];
    }

    // ---- RTMから呼ばれる処理 ----

    /** TileEntityPlaceableの各値の取得とModelObject.renderの先頭から呼ばれます。描き直し中の対象だけ、その時点の座標系を記録します。 */
    public static void probe(Object tile, int kind) {
        // 描き直しているスレッド以外(EntityCullingの判定など)から読まれた値は、行列が無関係なので記録しません。
        if (tile != probeTarget || probes[kind] != null || Thread.currentThread() != probeThread) return;
        PROBE.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, PROBE);
        float[] matrix = new float[16];
        PROBE.rewind(); PROBE.get(matrix);
        if (!acceptProbe(kind, matrix)) return;
        probes[kind] = matrix;
        probeOrder[kind] = ++probeCount;
    }

    /** 2つの行列が(読み取りの誤差を除いて)同じならtrueです。 */
    static boolean sameMatrix(float[] a, float[] b) {
        if (a == null || b == null) return false;
        for (int i = 0; i < 16; i++) if (Math.abs(a[i] - b[i]) > 1.0E-4F) return false;
        return true;
    }

    /**
     * Rollの座標系(位置へ移して大きさを掛けた後)から、オフセットの座標系(位置へ移す前)を逆算します。
     * Angelicaを入れた環境では、描き始めの最初の取得でブロックへ移す前の行列が読まれることがあり、そのときの代わりに使います。
     */
    static float[] offsetFromRoll(float[] roll, float[] values) {
        if (roll == null) return null;
        float scale = values[SCALE];
        if (!(Math.abs(scale) > 1.0E-6F)) return null;
        float[] frame = roll.clone();
        for (int i = 0; i < 12; i++) frame[i] = roll[i] / scale;
        for (int row = 0; row < 3; row++) {
            frame[12 + row] = roll[12 + row] - (frame[row] * values[0] + frame[4 + row] * values[1] + frame[8 + row] * values[2]);
        }
        return frame;
    }

    /**
     * 記録してよい座標系ならtrueです。オフセットは、原点がブロックの中心から4ブロック以内のものだけを使います。
     * 碍子のように、描画の前(モデルの位置へ移す前)にも位置の値を読むモデルがあるため、離れた座標系は捨てて、描画の中で読まれるのを待ちます。
     * 回転と描画の座標系は、オフセットを記録した後のものだけを使います。
     */
    static boolean acceptProbe(int kind, float[] matrix) {
        if (kind == PROBE_OFFSET) {
            // カメラの行列そのもの(モデルの位置へ移す前)は、カメラがブロックの近くにいても使いません。
            if (probeView != null && sameMatrix(matrix, probeView)) return false;
            return probeBlock == null || plausibleFrame(matrix, probeView, probeBlock[0], probeBlock[1], probeBlock[2]);
        }
        return probes[PROBE_OFFSET] != null;
    }

    /** GuiChangeOffset.initGuiの最後に呼ばれます。左側に操作の種類とリセットのボタンを置きます。 */
    @SuppressWarnings("unchecked")
    public static void initButtons(GuiScreen screen, List<?> list) {
        if (!active() || failed) return;
        try {
            State state = state(screen);
            if (state == null) return;
            // 画面の作り直しで入力欄も作り直されるため、毎回取り直します。
            for (int i = 0; i < VALUES; i++) state.fields[i] = (GuiTextField) textFields[i].get(screen);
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

    static void updateButtons(State state, List<GuiButton> buttons) {
        for (GuiButton button : buttons) {
            if (button.id == BUTTON_SCALE) button.enabled = state.mode != MODE_SCALE;
            if (button instanceof RtmToggleButton && button.id == BUTTON_CENTER) ((RtmToggleButton) button).on = Settings.offsetHandlesFollowOrigin;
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
    static void selectAxis(State state, int id) {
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
            State state = state(screen);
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
                projectionMatrix = probeModel((TileEntity) state.tile, partialTicks);
            } finally {
                restoreGuiState(cull, depthTest);
            }
            if (projectionMatrix == null) { screen.drawDefaultBackground(); return; }
            float[][] frames = probes.clone();
            int[] order = probeOrder.clone();
            float[] values = values(state.tile);
            float mx = Mouse.getX() * screen.width / (float) mc.displayWidth;
            float my = screen.height - Mouse.getY() * screen.height / (float) mc.displayHeight - 1;
            if (state.camera == null) {
                // 最初の描画で求めたモデルの中心を、専用カメラの注視点にします。
                double[] center = world(frames[PROBE_OFFSET], values);
                if (center == null) { screen.drawDefaultBackground(); return; }
                closeCamera();
                logFrames((TileEntity) state.tile, frames, order, values, center);
                state.camera = new RtmOrbitCamera(mc, center[0], center[1], center[2]);
                activeCamera = state.camera;
                // 視点が切り替わるのは次のフレームからなので、このフレームは元の画面のまま描きます。
                screen.drawDefaultBackground();
                state.lastMouseX = mx; state.lastMouseY = my;
                return;
            }
            if (!state.camera.valid()) { disable(screen, new IllegalStateException("ワールドが変わりました")); screen.drawDefaultBackground(); return; }
            state.originWorld = world(frames[PROBE_OFFSET], values);
            // 「視点を原点に」が有効なら、動かしている間はそのままにし、手を離した後に原点へ一度に移します。
            if (followsOrigin(state) && state.originWorld != null) {
                state.camera.follow(state.originWorld[0], state.originWorld[1], state.originWorld[2]);
            }
            FloatBuffer view = matrix(true);
            if (view != null) {
                state.view = new float[16];
                rewind(view).get(state.view); rewind(view);
            }
            updateScreen(state, projectionMatrix, frames, order, values, screen.width, screen.height);
            if (state.guide) ignoreMouse(state, mx, my); else handleMouse(state, screen, mx, my);
            state.camera.apply();
            try {
                drawHandles(state, mc.displayWidth / (float) Math.max(1, screen.width));
            } finally {
                restoreGuiState(cull, depthTest);
                // モデルの深度は以降の画面部品に使わないため消します。
                GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            }
            // 入力欄の見出しやボタンの文字が読めるよう、左右の列だけ背景を暗くします。
            Gui.drawRect(0, 0, LEFT_PANEL, screen.height, 0x90000000);
            Gui.drawRect(screen.width - RIGHT_PANEL, 0, screen.width, screen.height, 0x90000000);
            // 軸のボタンの見出しは、ボタンの外に左揃えで書きます。
            drawLabels(mc.fontRenderer);
            drawInput(state);
        } catch (RuntimeException exception) {
            disable(screen, exception);
        }
    }

    /**
     * 画面の部品を描く前の状態(drawDefaultBackgroundの後と同じ)に、変えた描画の設定を1つずつ戻します。
     * glPushAttrib/glPopAttribの一括の保存・復元は使いません。描画の状態を独自に管理するMOD(AngelicaのDSA有効時など)では、
     * 記録と実際の状態がずれ、色を書かない設定やテクスチャの割り当てが残って画面の部品がすべて見えなくなることがあるためです。
     */
    static void restoreGuiState(boolean cull, boolean depthTest) {
        // 光の具合のテクスチャは、画面の描画では使いません(EntityRenderer.disableLightmapと同じ)。
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        if (cull) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
        if (depthTest) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glPolygonOffset(0, 0);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glLineWidth(1);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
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
        State state = STATES.get(screen);
        if (state == null || failed) return;
        syncPreview(state);
        if (button.id == BUTTON_SCALE || axisMode(button.id) >= 0) {
            if (button.id == BUTTON_SCALE) state.mode = MODE_SCALE; else selectAxis(state, button.id);
            state.dragging = state.hover = -1;
            closeInput(state);
            updateButtons(state, (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n"));
        }
        if (button.id == BUTTON_CENTER) {
            // 有効にすると、すぐに回り込む中心を今のモデルの原点(オフセットを掛けた位置)へ移します。
            Settings.offsetHandlesFollowOrigin = !Settings.offsetHandlesFollowOrigin;
            Settings.save();
            updateButtons(state, (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n"));
        }
        if (button.id == BUTTON_RESET || button.id == BUTTON_ZERO) {
            closeInput(state);
            int from = state.mode == MODE_POSITION ? 0 : state.mode == MODE_ROTATION ? ROLL : SCALE;
            int to = state.mode == MODE_POSITION ? 2 : state.mode == MODE_ROTATION ? YAW : SCALE;
            for (int i = from; i <= to; i++) {
                // リセットは開いたとき(または最後に適用したとき)の値に、初期化は0(大きさは1)に戻します。
                float value = button.id == BUTTON_RESET ? state.committed[i] : i == SCALE ? 1 : 0;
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
        State state = STATES.remove(screen);
        if (state != null && state.camera != null) {
            state.camera.close();
            if (activeCamera == state.camera) activeCamera = null;
        }
        if (state == null || state.closingApplied || state.committed == null || failed) return;
        apply(state.tile, state.committed, values(state.tile));
    }

    // ---- 状態と値 ----

    private static State state(GuiScreen screen) {
        State state = STATES.get(screen);
        if (state != null) return state;
        try {
            if (tileField == null) {
                tileField = declared(screen.getClass(), "tileEntity");
                for (int i = 0; i < VALUES; i++) textFields[i] = declared(screen.getClass(), FIELD_NAMES[i]);
            }
            Object tile = tileField.get(screen);
            if (!(tile instanceof TileEntity)) return null;
            if (getters == null) {
                Class<?> placeable = tile.getClass();
                while (placeable != null && !placeable.getName().equals("jp.ngt.ngtlib.block.TileEntityPlaceable")) placeable = placeable.getSuperclass();
                if (placeable == null) return null;
                Method[] get = new Method[VALUES], set = new Method[VALUES];
                String[] names = {"OffsetX", "OffsetY", "OffsetZ", "RotationRoll", "RotationPitch", "RotationYaw", "Scale"};
                for (int i = 0; i < VALUES; i++) get[i] = placeable.getMethod("get" + names[i]);
                set[0] = placeable.getMethod("setOffset", float.class, float.class, float.class, boolean.class);
                for (int i = ROLL; i < VALUES; i++) set[i] = placeable.getMethod("set" + names[i], float.class, boolean.class);
                getters = get;
                setters = set;
            }
            GuiTextField[] fields = new GuiTextField[VALUES];
            for (int i = 0; i < VALUES; i++) {
                fields[i] = (GuiTextField) textFields[i].get(screen);
                if (fields[i] == null) return null;
            }
            state = new State();
            state.tile = tile;
            state.fields = fields;
            state.committed = values(tile);
            // 初めて開いたときだけ案内を出します。途中で画面を閉じても、次からは出しません。
            if (!Settings.offsetHandlesGuideShown) {
                state.guide = true;
                Settings.offsetHandlesGuideShown = true;
                Settings.save();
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
            float[] values = new float[VALUES];
            for (int i = 0; i < VALUES; i++) values[i] = (Float) getters[i].invoke(tile);
            return values;
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
    }

    /** 変わった値だけを設定します。第2引数falseで、サーバーへ送らず手元の表示だけを変えます。送信はRTMの「適用」が行います。 */
    private static void apply(Object tile, float[] next, float[] current) {
        try {
            if (next[0] != current[0] || next[1] != current[1] || next[2] != current[2]) setters[0].invoke(tile, next[0], next[1], next[2], false);
            for (int i = ROLL; i < VALUES; i++) if (next[i] != current[i]) setters[i].invoke(tile, next[i], false);
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
    }

    /** 入力欄の値をモデルの表示へ反映します。数値として読めない欄は今の値のままにします。 */
    private static void syncPreview(State state) {
        float[] current = values(state.tile), next = current.clone();
        for (int i = 0; i < VALUES; i++) {
            Float value = parse(state.fields[i].getText());
            if (value != null) next[i] = value;
        }
        // 大きさはRTMの「適用」と同じ範囲に収めます。
        next[SCALE] = Math.max(0.01F, Math.min(SCALE_MAX, next[SCALE]));
        apply(state.tile, next, current);
    }

    static Float parse(String text) {
        try {
            float value = Float.parseFloat(text.trim());
            return Float.isNaN(value) || Float.isInfinite(value) ? null : value;
        } catch (NumberFormatException exception) { return null; }
    }

    /** 1/64単位に丸めます。表示はRTMと同じString.valueOfで、2進数で割り切れるため桁が増えすぎません。 */
    static float snap(float value) { return Math.round(value / STEP) * STEP; }

    static String format(float value) {
        float snapped = snap(value);
        return String.valueOf(snapped == 0 ? 0F : snapped);
    }

    /** 刻みを無くしたときの表示の細かさです。小数4桁で、見た目には無段階で動き、浮動小数点の誤差の桁は出しません。 */
    static final float FINE = 1.0E-4F;

    /** モデル軸では、位置と回転を刻まずに動かします。ワールド軸では1/64刻みです。位置と回転は、それぞれで選んだ軸に従います。 */
    static float moveThreshold() { return worldMove ? STEP / 2 : FINE / 2; }

    static float angleThreshold() { return worldTurn ? ANGLE_STEP / 2 : FINE / 2; }

    static String formatMove(float value) { return worldMove ? format(value) : fine(value); }

    static String formatTurn(float value) { return worldTurn ? formatAngle(value) : fine(value % 360); }

    /** 小数4桁に丸めて表示します。 */
    static String fine(float value) {
        float rounded = Math.round(value / FINE) * FINE;
        // 0.1234のような値を、2進数の誤差を含まない短い表記にします。
        return String.valueOf(rounded == 0 ? 0F : Float.parseFloat(String.format(java.util.Locale.ROOT, "%.4f", rounded)));
    }

    /** 回転は1/64度単位に丸め、RTMと同じく360度で割った余りにします。 */
    static String formatAngle(float value) {
        float snapped = (Math.round(value / ANGLE_STEP) * ANGLE_STEP) % 360;
        return String.valueOf(snapped == 0 ? 0F : snapped);
    }

    /** 大きさは1/64単位に丸め、1/64から10倍までに収めます。 */
    static String formatScale(float value) {
        return String.valueOf(Math.max(SCALE_MIN, Math.min(SCALE_MAX, snap(value))));
    }

    /** つかんだ位置から上へ動かすほど大きくします。 */
    static float scaleDrag(float start, float startY, float mouseY) {
        return start * (float) Math.pow(2, (startY - mouseY) / SCALE_DRAG);
    }

    // ---- 座標系の記録 ----

    /**
     * モデルを色を書かずに深度だけ描き、各時点の座標系をprobesに記録して、投影行列を返します。
     * 見えるモデルはワールドの通常の描画で描かれるため、地面や壁に埋まる部分は隠れます。
     * 書いた深度は使わず、ハンドルを描いた後に消します。
     */
    private static float[] probeModel(TileEntity tile, float partialTicks) {
        FloatBuffer view = matrix(true), proj = matrix(false);
        if (view == null || proj == null) return null;
        int previousPass = MinecraftForgeClient.getRenderPass();
        // 変えた設定は、呼び出し側のrestoreGuiStateで1つずつ戻します。
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadMatrix(rewind(proj));
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadMatrix(rewind(view));
        java.util.Arrays.fill(probes, null);
        java.util.Arrays.fill(probeOrder, 0);
        probeCount = 0;
        try {
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glColorMask(false, false, false, false);
            GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(true); GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            probeView = new float[16];
            rewind(view).get(probeView); rewind(view);
            probeBlock = new double[] {tile.xCoord + 0.5 - TileEntityRendererDispatcher.staticPlayerX,
                tile.yCoord + 0.5 - TileEntityRendererDispatcher.staticPlayerY, tile.zCoord + 0.5 - TileEntityRendererDispatcher.staticPlayerZ};
            probeThread = Thread.currentThread();
            for (int pass = 0; pass < 2; pass++) {
                // 碍子のshouldRenderInPassは、モデルの取得(getModelSet→updateWirePos)の中でオフセットを読みます。
                // その時点の行列はモデルの位置へ移す前のものなので、記録はTESRの描画の間だけにします。
                if (!tile.shouldRenderInPass(pass)) continue;
                ForgeHooksClient.setRenderPass(pass);
                probeTarget = tile;
                try {
                    renderForProbe(tile, partialTicks);
                } finally {
                    probeTarget = null;
                }
            }
            if (probes[PROBE_OFFSET] == null && probes[PROBE_ROLL] != null) {
                float[] derived = offsetFromRoll(probes[PROBE_ROLL], values(tile));
                if (derived != null && plausibleFrame(derived, probeView, probeBlock[0], probeBlock[1], probeBlock[2])) {
                    probes[PROBE_OFFSET] = derived;
                    probeOrder[PROBE_OFFSET] = 0;
                }
            }
            if (probes[PROBE_OFFSET] == null) {
                // オフセットを読まない描画の場合は、ブロックの中心下端を基準にした世界の軸を使います。
                GL11.glTranslated(tile.xCoord + 0.5 - TileEntityRendererDispatcher.staticPlayerX,
                    tile.yCoord - TileEntityRendererDispatcher.staticPlayerY, tile.zCoord + 0.5 - TileEntityRendererDispatcher.staticPlayerZ);
                probeTarget = tile;
                probe(tile, PROBE_OFFSET);
            }
            float[] projectionMatrix = new float[16];
            rewind(proj).get(projectionMatrix); rewind(proj);
            return projectionMatrix;
        } finally {
            probeTarget = null;
            probeThread = null;
            probeBlock = null;
            ForgeHooksClient.setRenderPass(previousPass);
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
        }
    }

    /**
     * 座標系を記録するための描画です。TileEntityRendererDispatcherを通さず、ブロックの特殊描画(TESR)を直接呼びます。
     * Angelicaは、Dispatcherから呼ばれたTESRのうち状態の変化が少ないもの(看板・鉄道標識・蛍光灯・碍子・転轍機など)をまとめて描くため、
     * その間の移動や回転を実際の行列に反映せずに記録します。そこで行列を読むと、モデルの位置へ移す前の行列になるためです。
     * Dispatcherの距離による省略も通らないため、遠くのモデルでも記録できます。
     */
    static void renderForProbe(TileEntity tile, float partialTicks) {
        TileEntitySpecialRenderer renderer = TileEntityRendererDispatcher.instance.getSpecialRenderer(tile);
        if (renderer == null) return;
        renderer.renderTileEntityAt(tile, tile.xCoord - TileEntityRendererDispatcher.staticPlayerX,
            tile.yCoord - TileEntityRendererDispatcher.staticPlayerY, tile.zCoord - TileEntityRendererDispatcher.staticPlayerZ, partialTicks);
    }

    /** 記録したオフセットの座標系の原点が、ブロックの中心(カメラから見た位置)から4ブロック以内にあればtrueです。 */
    static boolean plausibleFrame(float[] frame, float[] view, double bx, double by, double bz) {
        if (frame == null || view == null) return false;
        float[] block = transform(view, 0, (float) bx, (float) by, (float) bz, 1);
        float dx = frame[12] - block[0], dy = frame[13] - block[1], dz = frame[14] - block[2];
        return dx * dx + dy * dy + dz * dz <= 16;
    }

    /**
     * オフセット画面を開いたときに、記録した各座標系の原点のワールド座標をログに残します。
     * 原点やカメラの中心がずれたときに、どの座標系が違うかを調べるためのものです。
     */
    private static void logFrames(TileEntity tile, float[][] frames, int[] order, float[] values, double[] center) {
        FloatBuffer view = matrix(true);
        if (view == null) return;
        float[] viewMatrix = new float[16];
        rewind(view).get(viewMatrix); rewind(view);
        String[] names = {"offset", "roll", "pitch", "yaw", "render"};
        StringBuilder text = new StringBuilder();
        for (int kind = 0; kind < PROBES; kind++) {
            text.append(' ').append(names[kind]).append('#').append(order[kind]).append('=');
            if (frames[kind] == null) { text.append('-'); continue; }
            double[] point = inverseAffine(viewMatrix, new float[] {frames[kind][12], frames[kind][13], frames[kind][14]});
            if (point == null) { text.append('?'); continue; }
            text.append(String.format(java.util.Locale.ROOT, "(%.2f,%.2f,%.2f)", TileEntityRendererDispatcher.staticPlayerX + point[0],
                TileEntityRendererDispatcher.staticPlayerY + point[1], TileEntityRendererDispatcher.staticPlayerZ + point[2]));
        }
        org.apache.logging.log4j.LogManager.getLogger("ClientFeatures").info(String.format(java.util.Locale.ROOT,
            "RTMのオフセット画面: %s (%d,%d,%d) メタデータ%d 値%s 中心(%.2f,%.2f,%.2f) カメラ(%.2f,%.2f,%.2f) 座標系:%s",
            tile.getClass().getSimpleName(), tile.xCoord, tile.yCoord, tile.zCoord, tile.getBlockMetadata(), java.util.Arrays.toString(values),
            center[0], center[1], center[2], TileEntityRendererDispatcher.staticPlayerX, TileEntityRendererDispatcher.staticPlayerY,
            TileEntityRendererDispatcher.staticPlayerZ, text));
    }

    /** オフセットの座標系で見たモデルの中心を、ワールド座標に直します。 */
    private static double[] world(float[] offsetFrame, float[] values) {
        FloatBuffer view = matrix(true);
        if (view == null || offsetFrame == null) return null;
        float[] viewMatrix = new float[16];
        rewind(view).get(viewMatrix); rewind(view);
        float[] eye = transform(offsetFrame, 0, values[0], values[1], values[2], 1);
        double[] relative = inverseAffine(viewMatrix, eye);
        if (relative == null) return null;
        return new double[] {TileEntityRendererDispatcher.staticPlayerX + relative[0],
            TileEntityRendererDispatcher.staticPlayerY + relative[1], TileEntityRendererDispatcher.staticPlayerZ + relative[2]};
    }

    /** 列優先の4x4のアフィン変換mの逆変換で、点を戻します。 */
    static double[] inverseAffine(float[] m, float[] point) {
        double[][] inverse = inverse(rotationPart(m));
        if (inverse == null) return null;
        double[] p = {point[0] - m[12], point[1] - m[13], point[2] - m[14]};
        double[] result = new double[3];
        for (int row = 0; row < 3; row++) for (int k = 0; k < 3; k++) result[row] += inverse[row][k] * p[k];
        return result;
    }

    private static FloatBuffer rewind(FloatBuffer buffer) { buffer.rewind(); return buffer; }

    private static FloatBuffer matrix(boolean view) {
        try {
            if (view) {
                if (modelview == null) modelview = ReflectionHelper.findField(ActiveRenderInfo.class, "modelview", "field_74594_j");
                return (FloatBuffer) modelview.get(null);
            }
            if (projection == null) projection = ReflectionHelper.findField(ActiveRenderInfo.class, "projection", "field_74595_k");
            return (FloatBuffer) projection.get(null);
        } catch (Exception exception) {
            failed = true;
            return null;
        }
    }

    // ---- 行列 ----

    /** 列優先の4x4行列でベクトルを変換します。 */
    static float[] transform(float[] m, int base, float x, float y, float z, float w) {
        return new float[] {
            m[base] * x + m[base + 4] * y + m[base + 8] * z + m[base + 12] * w,
            m[base + 1] * x + m[base + 5] * y + m[base + 9] * z + m[base + 13] * w,
            m[base + 2] * x + m[base + 6] * y + m[base + 10] * z + m[base + 14] * w,
            m[base + 3] * x + m[base + 7] * y + m[base + 11] * z + m[base + 15] * w};
    }

    /** 視点座標の点をGUI座標へ変換します。カメラの後ろにある場合はnullです。 */
    static float[] project(float[] projectionMatrix, float[] eye, int width, int height) {
        float[] clip = transform(projectionMatrix, 0, eye[0], eye[1], eye[2], 1);
        if (clip[3] <= 1.0E-4F) return null;
        return new float[] {(clip[0] / clip[3] + 1) / 2 * width, (1 - clip[1] / clip[3]) / 2 * height};
    }

    /** glRotatefと同じく、列優先の4x4行列mの後ろにaxis軸まわりの回転(度)を掛けます。 */
    static float[] rotate(float[] m, int axis, double degrees) {
        double[][] r = axisRotation(axis, Math.toRadians(degrees));
        float[] result = m.clone();
        for (int column = 0; column < 3; column++) for (int row = 0; row < 4; row++) {
            double sum = 0;
            for (int k = 0; k < 3; k++) sum += m[k * 4 + row] * r[k][column];
            result[column * 4 + row] = (float) sum;
        }
        return result;
    }

    /** 列優先の4x4行列の左上3x3を、行・列の順の配列で返します。 */
    private static double[][] rotationPart(float[] m) {
        double[][] r = new double[3][3];
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) r[row][column] = m[column * 4 + row];
        return r;
    }

    private static double[][] inverse(double[][] m) {
        double a = m[0][0], b = m[0][1], c = m[0][2], d = m[1][0], e = m[1][1], f = m[1][2], g = m[2][0], h = m[2][1], i = m[2][2];
        double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        if (Math.abs(det) < 1.0E-12) return null;
        return new double[][] {
            {(e * i - f * h) / det, (c * h - b * i) / det, (b * f - c * e) / det},
            {(f * g - d * i) / det, (a * i - c * g) / det, (c * d - a * f) / det},
            {(d * h - e * g) / det, (b * g - a * h) / det, (a * e - b * d) / det}};
    }

    static double[][] multiply(double[][] a, double[][] b) {
        double[][] result = new double[3][3];
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++)
            for (int k = 0; k < 3; k++) result[row][column] += a[row][k] * b[k][column];
        return result;
    }

    /** axis軸(0: X、1: Y、2: Z)まわりの右手系の回転行列です。 */
    static double[][] axisRotation(int axis, double radians) {
        double c = Math.cos(radians), s = Math.sin(radians);
        if (axis == 0) return new double[][] {{1, 0, 0}, {0, c, -s}, {0, s, c}};
        if (axis == 1) return new double[][] {{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
        return new double[][] {{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
    }

    /** RTMと同じ順(Z→X→Y)に実際の角度(ラジアン)で回した行列です。 */
    static double[][] eulerRotation(double roll, double pitch, double yaw) {
        return multiply(multiply(axisRotation(2, roll), axisRotation(0, pitch)), axisRotation(1, yaw));
    }

    /**
     * 回転行列を、RTMと同じ順(Z→X→Y)の実際の角度(ラジアン)に分けます。
     * 同じ回転になる2通りの角度のうち、previousに近い方を選び、各角度もpreviousから360度の倍数だけずらして近づけます。
     * Yawを使わないモデルは、Roll・Pitchだけで最も近い回転にします。
     */
    static double[] decompose(double[][] t, double[] previous, boolean yaw) {
        double[] first, second;
        if (!yaw) {
            double roll = Math.atan2(t[1][0], t[0][0]), pitch = Math.atan2(t[2][1], t[2][2]);
            first = new double[] {roll, pitch, 0};
            second = first;
        } else {
            double pitch = Math.asin(Math.max(-1, Math.min(1, t[2][1]))), cos = Math.cos(pitch);
            if (Math.abs(cos) > 1.0E-5) {
                double roll = Math.atan2(-t[0][1], t[1][1]), turn = Math.atan2(-t[2][0], t[2][2]);
                first = new double[] {roll, pitch, turn};
                second = new double[] {roll + Math.PI, Math.PI - pitch, turn + Math.PI};
            } else {
                // 真上・真下を向くとRollとYawが同じ回りになるため、Yawは前の値のままにします。
                double turn = previous[2];
                double roll = Math.atan2(t[1][0], t[0][0]) - Math.signum(t[2][1]) * turn;
                first = second = new double[] {roll, pitch, turn};
            }
        }
        double[] a = near(first, previous), b = near(second, previous);
        return distance(a, previous) <= distance(b, previous) ? a : b;
    }

    private static double[] near(double[] angles, double[] previous) {
        double[] result = new double[3];
        for (int i = 0; i < 3; i++) result[i] = previous[i] + wrap(angles[i] - previous[i]);
        return result;
    }

    private static double distance(double[] a, double[] b) {
        return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
    }

    /**
     * 回転を掛ける直前と直後の座標系から、入力値に対して実際にどちら向きへ回ったかを調べます。
     * 天井に付けた機械のように、RTMが値の符号を反転して使う場合は-1です。判定できない場合は0です。
     */
    static int rotationSign(float[] before, float[] after, int axis, float degrees) {
        if (before == null || after == null) return 0;
        double sin = Math.sin(Math.toRadians(degrees));
        if (Math.abs(sin) < Math.sin(Math.toRadians(0.5))) return 0;
        double[][] inverse = inverse(rotationPart(before)), next = rotationPart(after);
        if (inverse == null) return 0;
        int b = (axis + 1) % 3, c = (axis + 2) % 3;
        // 直後の座標系が、直前の座標系をaxis軸まわりに回しただけのものか確かめます。
        // 碍子のように、回転の後に取り付けの向きの回転を続けて掛ける描画では、直後の座標系が別の軸にも回っていて向きを判定できません。
        double axisLength = 0, axisComponent = 0;
        for (int row = 0; row < 3; row++) {
            double component = 0;
            for (int k = 0; k < 3; k++) component += inverse[row][k] * next[k][axis];
            axisLength += component * component;
            if (row == axis) axisComponent = component;
        }
        if (axisLength < 1.0E-12 || axisComponent / Math.sqrt(axisLength) < 0.999) return 0;
        // 直前の座標系で見たb軸の行き先のc成分が、回転角のsinに比例します。
        double cComponent = 0;
        for (int k = 0; k < 3; k++) cComponent += inverse[c][k] * next[k][b];
        if (Math.abs(cComponent) < 1.0E-5) return 0;
        return cComponent * sin > 0 ? 1 : -1;
    }

    // ---- 画面上の位置と操作 ----

    /** 画面上で一定の長さに見えるよう、視点からの距離に合わせた長さ(その座標系のaxis方向の単位)を求めます。 */
    static float handleLength(float[] projectionMatrix, float[] frame, float[] origin, int axis) {
        float[] eye = transform(frame, 0, origin[0], origin[1], origin[2], 1);
        float distance = (float) Math.sqrt(eye[0] * eye[0] + eye[1] * eye[1] + eye[2] * eye[2]);
        // 投影行列の縦の倍率(1/tan(視野角/2))から、画面の高さに対する割合を世界の長さへ直します。
        float worldLength = HANDLE_SCREEN * 2 * Math.max(distance, 0.5F) / Math.max(projectionMatrix[5], 0.01F);
        float axisScale = (float) Math.sqrt(frame[axis * 4] * frame[axis * 4]
            + frame[1 + axis * 4] * frame[1 + axis * 4] + frame[2 + axis * 4] * frame[2 + axis * 4]);
        return worldLength / Math.max(axisScale, 1.0E-4F);
    }

    /** リング上の点です。axisまわりの正の回転で、tが増える向きに進みます。 */
    static float[] ringPoint(int axis, float radius, double t) {
        float[] point = new float[3];
        point[(axis + 1) % 3] = (float) Math.cos(t) * radius;
        point[(axis + 2) % 3] = (float) Math.sin(t) * radius;
        return point;
    }

    /**
     * 3つのリングをまとめた座標系です。RTMの回転を掛け終えた向き(モデルの今の向き)で、
     * リングは常に互いに直角のまま、モデルと一緒に回ります。
     */
    static float[] ringFrame(float[][] frames, float[] values, int[] signs) {
        float[] frame = frames[PROBE_ROLL];
        if (frame == null) return null;
        for (int i = 0; i < 3; i++) if (frames[PROBE_ROLL + i] != null) frame = rotate(frame, ROTATION_AXIS[ROLL + i], signs[i] * values[ROLL + i]);
        return frame;
    }

    static void updateScreen(State state, float[] projectionMatrix, float[][] frames, int[] order, float[] values, int width, int height) {
        float[] offsetFrame = frames[PROBE_OFFSET];
        state.offsetFrame = offsetFrame;
        state.shownValues = values.clone();
        state.projection = projectionMatrix;
        // 回転の向き: 各回転を掛ける直前と直後の座標系を、記録した順番が正しい場合だけ比べます。
        for (int i = 0; i < 3; i++) {
            int kind = PROBE_ROLL + i;
            state.rotates[i] = frames[kind] != null;
            float[] after = frames[kind + 1];
            if (after == null || order[kind + 1] < order[kind]) continue;
            int sign = rotationSign(frames[kind], after, ROTATION_AXIS[ROLL + i], values[ROLL + i]);
            if (sign != 0) state.signs[i] = sign;
        }
        float[] modelFrame = ringFrame(frames, values, state.signs);
        float[] originEye = transform(offsetFrame, 0, values[0], values[1], values[2], 1);
        state.screenOrigin = project(projectionMatrix, originEye, width, height);
        // 矢印は、ワールドの軸かモデルの今の向き(回転を掛け終えた座標系)に合わせます。
        float[] axesFrame = worldMove ? worldFrame(state.view) : modelFrame != null ? modelFrame : offsetFrame;
        for (int axis = 0; axis < 3; axis++) state.moveAxes[axis] = unitColumn(axesFrame, axis);
        float length = worldLength(projectionMatrix, originEye);
        state.blocksPerPixel = length / (HANDLE_SCREEN * height);
        for (int axis = 0; axis < 3; axis++) {
            state.handleLengths[axis] = length;
            float[] direction = state.moveAxes[axis], u = state.moveAxes[(axis + 1) % 3], v = state.moveAxes[(axis + 2) % 3];
            state.screenAxes[axis] = project(projectionMatrix, along(originEye, direction, length), width, height);
            // 矢印の先端の円すいを、先端と底面の円周の点で持ちます。
            float[][] cone = new float[CONE_SIDES + 2][];
            cone[0] = project(projectionMatrix, along(originEye, direction, length * 1.22F), width, height);
            float[] base = along(originEye, direction, length);
            for (int i = 0; i <= CONE_SIDES; i++) {
                double angle = Math.PI * 2 * i / CONE_SIDES;
                float[] point = along(along(base, u, (float) Math.cos(angle) * length * 0.07F), v, (float) Math.sin(angle) * length * 0.07F);
                cone[i + 1] = project(projectionMatrix, point, width, height);
            }
            state.cones[axis] = cone;
        }
        state.ringCenter = null;
        state.ringWorld = false;
        state.rotationBase = frames[PROBE_ROLL];
        for (int ring = ROLL; ring <= YAW; ring++) state.ringPoints[ring] = null;
        if (modelFrame == null) return;
        float[] frame = modelFrame;
        // ワールドの軸のリングは、Roll・Pitch・Yawをすべて使うモデルだけに出します。どの向きの回転も3つの値で表せるためです。
        if (worldTurn && state.rotates[0] && state.rotates[1] && state.rotates[2]) {
            frame = worldFrame(state.view);
            // 回している間は、リングもモデルと一緒に回します。手を離すとワールドの軸の向きに戻ります。
            if (state.dragging >= ROLL && state.dragging <= YAW && state.turnAxisEye != null && state.turnRadians != 0)
                frame = turned(frame, state.turnAxisEye, state.turnRadians);
            frame[12] = modelFrame[12]; frame[13] = modelFrame[13]; frame[14] = modelFrame[14];
            state.ringWorld = true;
        }
        float[] centerEye = transform(frame, 0, 0, 0, 0, 1);
        state.ringCenter = project(projectionMatrix, centerEye, width, height);
        // 3つのリングは同じ半径で、ひとつの球を囲む形にします。
        float radius = RING_RATIO * handleLength(projectionMatrix, frame, new float[3], 0);
        float centerDistance = (float) Math.sqrt(dot(centerEye, centerEye));
        for (int ring = ROLL; ring <= YAW; ring++) {
            // 描画で読まれない回転値(信号のYawなど)は見た目に影響しないため、リングを出しません。
            if (!state.ringWorld && !state.rotates[ring - ROLL]) continue;
            int axis = ROTATION_AXIS[ring];
            state.ringAxisEye[ring] = unitColumn(frame, axis);
            // 帯は回転軸の向きに幅を持たせます(紙の帯を輪にした形)。
            float halfWidth = radius * RING_WIDTH / 2;
            float[][] points = new float[RING_SEGMENTS + 1][], edgeA = new float[RING_SEGMENTS + 1][], edgeB = new float[RING_SEGMENTS + 1][];
            float[][] eye = new float[RING_SEGMENTS + 1][], eyeA = new float[RING_SEGMENTS + 1][], eyeB = new float[RING_SEGMENTS + 1][];
            float[] front = new float[RING_SEGMENTS + 1];
            float ringRadius = 0;
            for (int i = 0; i <= RING_SEGMENTS; i++) {
                float[] point = ringPoint(axis, radius, Math.PI * 2 * i / RING_SEGMENTS);
                eye[i] = transform(frame, 0, point[0], point[1], point[2], 1);
                float[] fromCenter = {eye[i][0] - centerEye[0], eye[i][1] - centerEye[1], eye[i][2] - centerEye[2]};
                ringRadius = Math.max(ringRadius, (float) Math.sqrt(dot(fromCenter, fromCenter)));
                // 中心からカメラへ向かう向きの成分です。負なら、リングが囲む球のカメラから見えない側です。
                front[i] = centerDistance < 1.0E-6F ? 0 : -dot(fromCenter, centerEye) / centerDistance;
                points[i] = project(projectionMatrix, eye[i], width, height);
                point[axis] = halfWidth;
                eyeA[i] = transform(frame, 0, point[0], point[1], point[2], 1);
                edgeA[i] = project(projectionMatrix, eyeA[i], width, height);
                point[axis] = -halfWidth;
                eyeB[i] = transform(frame, 0, point[0], point[1], point[2], 1);
                edgeB[i] = project(projectionMatrix, eyeB[i], width, height);
            }
            for (int i = 0; i <= RING_SEGMENTS; i++) front[i] += ringRadius * FRONT_MARGIN;
            front = bulgeFront(front, points, state.ringCenter);
            state.ringEye[ring] = eye;
            state.ringEyeA[ring] = eyeA;
            state.ringEyeB[ring] = eyeB;
            state.ringFront[ring] = front;
            state.ringPoints[ring] = points;
            state.ringEdgeA[ring] = edgeA;
            state.ringEdgeB[ring] = edgeB;
            state.ringOrientation[ring] = orientation(state.ringCenter, points[0], points[1]);
        }
    }

    /**
     * 手前の半分の境目を、リングが画面上で一番膨らんで見える所(中心から最も離れる点)へずらします。
     * 透視投影では、球の中心を通る面で切ると、膨らみの頂点より手前で途切れて見えるためです。
     * 戻り値は、見える所が正・見えない所が負で、0になる位置が境目です(区間の数を単位とした境目までの距離)。
     * 正面から見るリング(画面上でほぼ円)や、境目が2か所でない場合は元のままにします。
     */
    static float[] bulgeFront(float[] front, float[][] points, float[] center) {
        int n = front.length - 1;
        if (center == null || n < 8) return front;
        double[] d = new double[n];
        double max = 0, min = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (points[i] == null) return front;
            d[i] = Math.hypot(points[i][0] - center[0], points[i][1] - center[1]);
            max = Math.max(max, d[i]); min = Math.min(min, d[i]);
        }
        if (max - min < max * 0.01) return front;
        double enter = Double.NaN, exit = Double.NaN;
        int crossings = 0;
        for (int i = 0; i < n; i++) {
            float a = front[i], b = front[(i + 1) % n];
            if ((a >= 0) == (b >= 0)) continue;
            crossings++;
            double at = bulge(d, (int) Math.round(i + a / (double) (a - b)), n / 8);
            if (b >= 0) enter = at; else exit = at;
        }
        if (crossings != 2 || Double.isNaN(enter) || Double.isNaN(exit)) return front;
        double length = mod(exit - enter, n);
        float[] result = new float[n + 1];
        for (int i = 0; i < n; i++) {
            double s = mod(i - enter, n);
            result[i] = (float) (s <= length ? Math.min(s, length - s) : -Math.min(s - length, n - s));
        }
        result[n] = result[0];
        return result;
    }

    /** startの前後range区間で、dが最大になる位置(放物線で補間した区間番号)です。 */
    private static double bulge(double[] d, int start, int range) {
        int n = d.length, best = start;
        for (int k = start - range; k <= start + range; k++) if (d[(int) mod(k, n)] > d[(int) mod(best, n)]) best = k;
        double before = d[(int) mod(best - 1, n)], here = d[(int) mod(best, n)], after = d[(int) mod(best + 1, n)];
        double curve = before - 2 * here + after;
        double shift = curve < -1.0E-9 ? Math.max(-0.5, Math.min(0.5, 0.5 * (before - after) / curve)) : 0;
        return mod(best + shift, n);
    }

    private static double mod(double value, int n) { return ((value % n) + n) % n; }

    /** 座標系の3つの軸を、視点座標の軸axis(単位ベクトル)まわりにradiansだけ回します。 */
    static float[] turned(float[] frame, float[] axis, float radians) {
        double[][] r = axisAngle(new double[] {axis[0], axis[1], axis[2]}, radians);
        float[] result = frame.clone();
        for (int column = 0; column < 3; column++) for (int row = 0; row < 3; row++) {
            double sum = 0;
            for (int k = 0; k < 3; k++) sum += r[row][k] * frame[column * 4 + k];
            result[column * 4 + row] = (float) sum;
        }
        return result;
    }

    /** ワールドの軸を視点座標で表した座標系です(カメラの行列の回転部分)。行列が無い場合は視点の軸のままです。 */
    static float[] worldFrame(float[] view) {
        float[] frame = new float[16];
        if (view != null) for (int column = 0; column < 3; column++) for (int row = 0; row < 3; row++) frame[column * 4 + row] = view[column * 4 + row];
        else { frame[0] = 1; frame[5] = 1; frame[10] = 1; }
        frame[15] = 1;
        return frame;
    }

    /** 列優先の4x4行列のaxis列(その座標系の軸の向き)を、長さ1にして返します。 */
    static float[] unitColumn(float[] m, int axis) {
        float[] v = {m[axis * 4], m[axis * 4 + 1], m[axis * 4 + 2]};
        float length = (float) Math.sqrt(dot(v, v));
        if (length < 1.0E-6F) return v;
        return new float[] {v[0] / length, v[1] / length, v[2] / length};
    }

    static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static float[] along(float[] point, float[] direction, float length) {
        return new float[] {point[0] + direction[0] * length, point[1] + direction[1] * length, point[2] + direction[2] * length};
    }

    /** 画面上で一定の長さに見える、視点座標(ワールドと同じ縮尺)での矢印の長さです。 */
    static float worldLength(float[] projectionMatrix, float[] eye) {
        float distance = (float) Math.sqrt(eye[0] * eye[0] + eye[1] * eye[1] + eye[2] * eye[2]);
        return HANDLE_SCREEN * 2 * Math.max(distance, 0.5F) / Math.max(projectionMatrix[5], 0.01F);
    }

    /**
     * 矢印の向き(視点座標の単位ベクトル)にdistanceブロック動かしたときの、オフセットの値の変化量です。
     * オフセットは回転を掛ける前の座標系で読まれるため、その座標系へ戻します。
     */
    static float[] offsetDelta(float[] offsetFrame, float[] direction, float distance) {
        float[] moved = {direction[0] * distance, direction[1] * distance, direction[2] * distance};
        if (offsetFrame == null) return moved;
        double[][] inverse = inverse(rotationPart(offsetFrame));
        if (inverse == null) return new float[3];
        float[] result = new float[3];
        for (int row = 0; row < 3; row++) result[row] = (float) (inverse[row][0] * moved[0] + inverse[row][1] * moved[1] + inverse[row][2] * moved[2]);
        return result;
    }

    /** 単位ベクトルaxisまわりの右手系の回転行列です(axisRotationを任意の軸に広げたもの)。 */
    static double[][] axisAngle(double[] axis, double radians) {
        double c = Math.cos(radians), s = Math.sin(radians), t = 1 - c, x = axis[0], y = axis[1], z = axis[2];
        return new double[][] {
            {c + t * x * x, t * x * y - s * z, t * x * z + s * y},
            {t * x * y + s * z, c + t * y * y, t * y * z - s * x},
            {t * x * z - s * y, t * y * z + s * x, c + t * z * z}};
    }

    /** リングが画面上で時計回り(GUI座標の角度が増える向き)に進むなら1、逆なら-1、ほぼ真横から見ている場合は0です。 */
    static int orientation(float[] center, float[] a, float[] b) {
        if (center == null || a == null || b == null) return 0;
        float ax = a[0] - center[0], ay = a[1] - center[1], bx = b[0] - center[0], by = b[1] - center[1];
        double cross = ax * by - ay * bx, lengths = Math.hypot(ax, ay) * Math.hypot(bx, by);
        if (lengths < 1.0E-6 || Math.abs(cross) / lengths < 0.25 * Math.sin(Math.PI * 2 / RING_SEGMENTS)) return 0;
        return cross > 0 ? 1 : -1;
    }

    /** 線分abから点pまでの距離です。 */
    static float distance(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, length = dx * dx + dy * dy;
        float t = length == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / length));
        float cx = ax + t * dx - px, cy = ay + t * dy - py;
        return (float) Math.sqrt(cx * cx + cy * cy);
    }

    /** 矢印の画面上の向きの単位ベクトルです。 */
    static float[] dragDirection(float[] origin, float[] tip) {
        float dx = tip[0] - origin[0], dy = tip[1] - origin[1], length = (float) Math.hypot(dx, dy);
        return length < 1.0E-4F ? new float[2] : new float[] {dx / length, dy / length};
    }

    /** マウスの移動量のうち矢印の向きの成分を、1 GUI pxあたりrateブロックの割合で移動量にします。 */
    static float arrowDelta(float[] direction, float dx, float dy, float rate) {
        return (dx * direction[0] + dy * direction[1]) * rate;
    }

    /**
     * 位置のドラッグの途中で視点の距離がbeforeからafterに変わったとき、以後の割合を合わせます。
     * それまでに動かした量は変えないため、ホイールを回してもモデルは跳びません。
     */
    static void zoomDrag(State state, double before, double after) {
        if (state.dragging >= 0 && state.dragging < 3 && before > 0) state.dragRate *= (float) (after / before);
    }

    /** つかんだ点からのマウスの移動量を、軸の向きに投影したオフセットの変化量です。 */
    static float axisDelta(float[] vector, float dx, float dy) {
        float length = vector[0] * vector[0] + vector[1] * vector[1];
        return length < 1.0E-6F ? 0 : (dx * vector[0] + dy * vector[1]) / length;
    }

    /** 選んでいる種類のハンドルのうち、つかめるものを返します。 */
    static int hit(State state, float mx, float my) {
        float[] origin = state.screenOrigin;
        if (state.mode == MODE_SCALE) {
            return origin != null && Math.abs(mx - origin[0]) <= SQUARE + 2 && Math.abs(my - origin[1]) <= SQUARE + 2 ? SCALE : -1;
        }
        if (state.mode == MODE_POSITION) return hitArrow(origin, state.screenAxes, mx, my);
        int[] order = ringOrder(state);
        int best = -1;
        float bestDistance = GRAB_DISTANCE;
        // 上に描くリングから調べます。帯の上にあれば、描いた見た目どおりそのリングをつかみます。
        for (int k = order.length - 1; k >= 0; k--) {
            int ring = order[k], segment = nearestSegment(state, ring, mx, my);
            if (segment < 0) continue;
            float[][] piece = visibleSegment(state.ringPoints[ring], state.ringFront[ring], segment);
            float distance = distance(mx, my, piece[0][0], piece[0][1], piece[1][0], piece[1][1]);
            if (distance <= bandHalfWidth(state, ring, segment) + 1) return ring;
            if (distance < bestDistance) { best = ring; bestDistance = distance; }
        }
        return best;
    }

    /** リングを描く順です。つかんでいる(またはカーソルを合わせた)リングを最後に描き、重なる所で上に見せます。 */
    static int[] ringOrder(State state) {
        int active = state.dragging >= ROLL && state.dragging <= YAW ? state.dragging
            : state.dragging < 0 && state.hover >= ROLL && state.hover <= YAW ? state.hover : -1;
        int[] order = new int[RING_ORDER.length];
        int n = 0;
        for (int ring : RING_ORDER) if (ring != active) order[n++] = ring;
        if (active >= 0) order[n++] = active;
        return java.util.Arrays.copyOf(order, n);
    }

    /** 区間segmentの帯の、画面上での幅の半分です。 */
    private static float bandHalfWidth(State state, int ring, int segment) {
        float[] a = state.ringEdgeA[ring][segment], b = state.ringEdgeB[ring][segment];
        if (a == null || b == null) return 0;
        return (float) Math.hypot(a[0] - b[0], a[1] - b[1]) / 2;
    }

    /**
     * 区間iのうち、球のカメラ側の半分にある部分の両端です(pointsはfrontと同じ並び)。見えない区間はnullです。
     * 境目をまたぐ区間は、境目の位置で切ります。
     */
    static float[][] visibleSegment(float[][] points, float[] front, int i) {
        if (points == null || points[i] == null || points[i + 1] == null) return null;
        float f0 = front == null ? 0 : front[i], f1 = front == null ? 0 : front[i + 1];
        if (f0 < 0 && f1 < 0) return null;
        if (f0 >= 0 && f1 >= 0) return new float[][] {points[i], points[i + 1]};
        float t = f0 / (f0 - f1);
        float[] cut = lerp(points[i], points[i + 1], t);
        return f0 >= 0 ? new float[][] {points[i], cut} : new float[][] {cut, points[i + 1]};
    }

    private static float[] lerp(float[] a, float[] b, float t) {
        float[] result = new float[a.length];
        for (int k = 0; k < a.length; k++) result[k] = a[k] + (b[k] - a[k]) * t;
        return result;
    }

    /** カメラ側に見えている区間のうち、マウスに最も近いものです。 */
    private static int nearestSegment(State state, int ring, float mx, float my) {
        float[][] points = state.ringPoints[ring];
        if (points == null || state.ringCenter == null) return -1;
        int best = -1;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float[][] piece = visibleSegment(points, state.ringFront[ring], i);
            if (piece == null) continue;
            float distance = distance(mx, my, piece[0][0], piece[0][1], piece[1][0], piece[1][1]);
            if (distance < bestDistance) { best = i; bestDistance = distance; }
        }
        return best;
    }

    static int hitArrow(float[] origin, float[][] axes, float mx, float my) {
        if (origin == null) return -1;
        int best = -1;
        float bestDistance = GRAB_DISTANCE;
        for (int axis = 0; axis < 3; axis++) {
            float[] tip = axes[axis];
            // 視線とほぼ平行で画面上の長さが短い軸は、動かす量が定まらないためつかめません。
            if (tip == null || Math.hypot(tip[0] - origin[0], tip[1] - origin[1]) < 8) continue;
            float distance = distance(mx, my, origin[0], origin[1], tip[0], tip[1]);
            if (distance <= bestDistance) { best = axis; bestDistance = distance; }
        }
        return best;
    }

    @SuppressWarnings("unchecked")
    private static boolean overControl(GuiScreen screen, float mx, float my) {
        try {
            List<GuiButton> buttons = (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n");
            for (GuiButton button : buttons) {
                if (button.visible && mx >= button.xPosition && mx < button.xPosition + button.width
                    && my >= button.yPosition && my < button.yPosition + button.height) return true;
            }
        } catch (RuntimeException ignored) {}
        State state = STATES.get(screen);
        if (state != null && overInput(state, mx, my)) return true;
        // 左のボタンの列と、右側の入力欄と見出しの列です。
        return mx < LEFT_PANEL || mx >= screen.width - RIGHT_PANEL;
    }

    // ---- 右クリックの数値入力 ----

    static final int INPUT_WIDTH = 64, INPUT_HEIGHT = 14;

    private static boolean overInput(State state, float mx, float my) {
        GuiTextField input = state.input;
        // 見出しの行も含めます。
        return input != null && mx >= input.xPosition - 1 && mx < input.xPosition + input.width + 1
            && my >= input.yPosition - 12 && my < input.yPosition + input.height + 1;
    }

    /** ハンドルの近く(矢印は先端、リングはクリックした所、大きさは四角の右)に入力欄を開きます。 */
    private static void openInput(State state, GuiScreen screen, int target, float mx, float my) {
        float[] anchor = target < 3 ? state.screenAxes[target] : target == SCALE ? state.screenOrigin : new float[] {mx, my};
        if (anchor == null) anchor = new float[] {mx, my};
        int x = Math.round(anchor[0]) + 8, y = Math.round(anchor[1]) + 4;
        // 左右の列と画面の端に重ならないようにします。
        x = Math.max(LEFT_PANEL + 2, Math.min(screen.width - RIGHT_PANEL - INPUT_WIDTH - 2, x));
        y = Math.max(14, Math.min(screen.height - INPUT_HEIGHT - 32, y));
        GuiTextField input = new GuiTextField(Minecraft.getMinecraft().fontRenderer, x, y, INPUT_WIDTH, INPUT_HEIGHT);
        input.setMaxStringLength(16);
        // 位置と回転は今からの変化量、大きさは開いた時点の大きさに対する倍率を入れます。
        input.setText(target == SCALE ? "1" : "0");
        state.inputScale = currentValues(state)[SCALE];
        input.setFocused(true);
        input.setCursorPositionEnd();
        input.setSelectionPos(0);
        // RTMの入力欄へキーが渡らないよう、フォーカスを外します。
        if (state.fields != null) for (GuiTextField field : state.fields) if (field != null) field.setFocused(false);
        state.input = input;
        state.inputTarget = target;
        state.dragging = -1;
    }

    static void closeInput(State state) {
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(state.input);
        state.input = null;
        state.inputTarget = -1;
        state.inputScale = 0;
    }

    /** 入力欄の見出しです。位置と回転は今からの変化量、大きさは開いた時点の大きさに対する倍率を入れます。 */
    static String inputLabel(int target) {
        if (target < 3) return "XYZ".charAt(target) + "方向に移動";
        if (target <= YAW) return new String[] {"Roll", "Pitch", "Yaw"}[target - ROLL] + "で回転(度)";
        return "大きさを何倍に";
    }

    /** 今の値です。モデルが無い場合(テスト)は、ハンドルの配置に使った値か入力欄、それも無ければ初期値です。 */
    static float[] currentValues(State state) {
        if (state.tile != null) return values(state.tile);
        if (state.shownValues != null) return state.shownValues.clone();
        float[] result = new float[VALUES];
        result[SCALE] = 1;
        if (state.fields != null) for (int i = 0; i < VALUES; i++) if (state.fields[i] != null) result[i] = parseOr(state.fields[i].getText(), result[i]);
        return result;
    }

    /**
     * 入力した数値をtargetのハンドルで操作したときの、入力欄の並び(長さVALUES)の文字列です。変えない欄はnullです。
     * 位置は矢印の向きにamountブロック、回転はリングの軸まわりにamount度動かします(ドラッグと同じ軸と向き)。大きさは右クリックした時点の大きさのamount倍にします。
     */
    static String[] inputTexts(State state, int target, float amount) {
        float[] current = currentValues(state);
        String[] texts = new String[VALUES];
        if (target < 3) {
            if (state.moveAxes[target] == null) return texts;
            float[] delta = offsetDelta(state.offsetFrame, state.moveAxes[target], amount);
            for (int i = 0; i < 3; i++) if (Math.abs(delta[i]) >= moveThreshold()) texts[i] = formatMove(current[i] + delta[i]);
        } else if (target <= YAW) {
            prepareRotation(state, target, current);
            float[] next = rotationValues(state, target, (float) Math.toRadians(amount));
            for (int i = 0; i < 3; i++) if (Math.abs(next[i] - state.startValues[i]) >= angleThreshold()) texts[ROLL + i] = formatTurn(next[i]);
        } else texts[SCALE] = formatScale((state.inputScale > 0 ? state.inputScale : current[SCALE]) * amount);
        return texts;
    }

    private static void applyInput(State state) {
        Float amount = parse(state.input.getText());
        int target = state.inputTarget;
        String[] texts = amount == null || state.fields == null ? null : inputTexts(state, target, amount);
        closeInput(state);
        if (texts == null) return;
        for (int i = 0; i < VALUES; i++) if (texts[i] != null) state.fields[i].setText(texts[i]);
        syncPreview(state);
    }

    /** GuiChangeOffset.keyTypedの先頭から呼ばれます。入力欄を開いている間は、キーをすべて入力欄で受け取ります。 */
    public static boolean keyTyped(GuiScreen screen, char character, int key) {
        State state = STATES.get(screen);
        if (state == null || state.input == null || failed) return false;
        try {
            // Enterで反映し、Escで反映せずに閉じます。Escで画面は閉じません。
            if (key == 28 || key == 156) applyInput(state);
            else if (key == 1) closeInput(state);
            else {
                // 半角の数字・小数点・マイナス以外の文字(全角を含む)は受け付けません。Ctrl操作や削除・カーソル移動のキーは通します。
                if (numeric(character) || character < 32 || character == 127 || GuiScreen.isCtrlKeyDown()) state.input.textboxKeyTyped(character, key);
                sanitizeInput(state.input);
            }
        } catch (RuntimeException exception) {
            disable(screen, exception);
        }
        return true;
    }

    /** GuiChangeOffset.mouseClickedの先頭から呼ばれます。入力欄の上なら入力欄で受け取り、外を押したら反映せずに閉じます。 */
    public static boolean mouseClicked(GuiScreen screen, int mx, int my, int button) {
        State state = STATES.get(screen);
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
        if (overInput(state, mx, my)) {
            state.input.mouseClicked(mx, my, button);
            state.input.setFocused(true);
            return true;
        }
        closeInput(state);
        return false;
    }

    /** 入力欄に入れてよい文字(半角の数字・小数点・マイナス)です。 */
    static boolean numeric(char character) {
        return character >= '0' && character <= '9' || character == '.' || character == '-';
    }

    /** 入れてよい文字だけを残します。カーソルの位置は、消した分だけ前へ詰めます。 */
    static String numericOnly(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) if (numeric(text.charAt(i))) result.append(text.charAt(i));
        return result.toString();
    }

    private static void sanitizeInput(GuiTextField input) {
        String text = input.getText(), clean = numericOnly(text);
        if (clean.equals(text)) return;
        int cursor = numericOnly(text.substring(0, Math.min(text.length(), input.getCursorPosition()))).length();
        input.setText(clean);
        input.setCursorPosition(cursor);
        input.setSelectionPos(cursor);
    }

    private static void drawInput(State state) {
        GuiTextField input = state.input;
        if (input == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        String label = inputLabel(state.inputTarget);
        int labelWidth = Math.max(input.width, mc.fontRenderer.getStringWidth(label) + 4);
        Gui.drawRect(input.xPosition - 1, input.yPosition - 12, input.xPosition + labelWidth + 1, input.yPosition, 0xC0000000);
        mc.fontRenderer.drawStringWithShadow(label, input.xPosition + 1, input.yPosition - 10,
            state.inputTarget < 3 ? COLORS[state.inputTarget] : state.inputTarget <= YAW ? COLORS[ROTATION_AXIS[state.inputTarget]] : 0xFFFFFF);
        // 貼り付けや他のMODの入力で数字以外が入っても取り除きます。
        sanitizeInput(input);
        input.drawTextBox();
    }

    /**
     * 案内を出している間は、ハンドル・視点の操作を受け付けません。案内を閉じたクリックで操作が始まらないよう、
     * ボタンの押下状態とホイールだけを読み捨てて覚えます。
     */
    private static void ignoreMouse(State state, float mx, float my) {
        state.wasDown = Mouse.isButtonDown(0);
        state.wasRight = Mouse.isButtonDown(1);
        state.hover = -1;
        Mouse.getDWheel();
        state.lastMouseX = mx; state.lastMouseY = my;
    }

    /** 視点を原点へ移すならtrueです。ハンドルをドラッグしている間は動かしません。 */
    static boolean followsOrigin(State state) { return Settings.offsetHandlesFollowOrigin && state.dragging < 0; }

    /** 案内を出している画面ならtrueです。 */
    static boolean guideShowing(GuiScreen screen) { return guideState(screen) != null; }

    /** 案内を出している画面の状態です。出していなければnullです。 */
    static State guideState(GuiScreen screen) {
        State state = STATES.get(screen);
        return state != null && state.guide && !failed ? state : null;
    }

    /** 左の絵のボタンの見出しを書きます。 */
    static void drawLabels(net.minecraft.client.gui.FontRenderer font) {
        font.drawStringWithShadow("位置", BUTTON_LEFT, MOVE_LABEL_Y, 0xFFFFFF);
        font.drawStringWithShadow("回転", BUTTON_LEFT, TURN_LABEL_Y, 0xFFFFFF);
        font.drawStringWithShadow("大きさ", BUTTON_LEFT, SCALE_LABEL_Y, 0xFFFFFF);
    }

    private static void handleMouse(State state, GuiScreen screen, float mx, float my) {
        boolean down = Mouse.isButtonDown(0), right = Mouse.isButtonDown(1);
        // 右ドラッグで、モデルの中心を回り込みます。ハンドルの上で押して動かさずに離すと、数値の入力欄を開きます。
        if (right && !state.wasRight && !state.orbiting && state.dragging < 0 && !overControl(screen, mx, my)) {
            if (state.hover >= 0) { state.rightTarget = state.hover; state.rightX = mx; state.rightY = my; }
            else state.orbiting = true;
        }
        if (right && state.rightTarget >= 0 && Math.hypot(mx - state.rightX, my - state.rightY) > 3) {
            state.rightTarget = -1;
            state.orbiting = true;
        }
        if (!right && state.rightTarget >= 0) {
            openInput(state, screen, state.rightTarget, mx, my);
            state.rightTarget = -1;
        }
        state.wasRight = right;
        if (!right) state.orbiting = false;
        if (state.orbiting) state.camera.orbit(mx - state.lastMouseX, my - state.lastMouseY);
        // ホイールで寄る・離れます。入力欄などの上では動かしません。
        int wheel = Mouse.getDWheel();
        if (wheel != 0 && !overControl(screen, mx, my)) {
            double before = state.camera.distance;
            state.camera.zoom(Integer.signum(wheel));
            zoomDrag(state, before, state.camera.distance);
        }
        state.lastMouseX = mx; state.lastMouseY = my;
        if (state.dragging < 0) {
            state.hover = state.orbiting || overControl(screen, mx, my) ? -1 : hit(state, mx, my);
            if (down && !state.wasDown && state.hover >= 0) startDrag(state, state.hover, mx, my);
        } else if (!down) {
            state.dragging = -1;
        } else drag(state, mx, my);
        state.wasDown = down;
    }

    static void startDrag(State state, int target, float mx, float my) {
        state.dragging = target;
        state.startMouseX = mx; state.startMouseY = my;
        float[] current = currentValues(state);
        state.startValue = current[target];
        if (state.fields != null && state.fields[target] != null) state.fields[target].setFocused(false);
        if (target < 3) {
            // 動かし始めた時点の矢印の画面上の向きと、モデルの距離に応じた割合を使います。矢印が奥・手前のどちらを向いていても割合は同じです。
            float[] tip = state.screenAxes[target];
            state.dragVector = dragDirection(state.screenOrigin, tip);
            state.startOffsets = new float[] {current[0], current[1], current[2]};
            state.dragAxisEye = state.moveAxes[target];
            state.dragRate = state.blocksPerPixel;
            state.dragMoved = 0;
            state.dragX = mx; state.dragY = my;
        } else if (target <= YAW) {
            float[] center = state.ringCenter;
            prepareRotation(state, target, current);
            state.turnAxisEye = state.ringWorld && state.ringAxisEye[target] != null ? state.ringAxisEye[target].clone() : null;
            state.turnRadians = 0;
            state.lastAngle = (float) Math.atan2(my - center[1], mx - center[0]);
            state.totalAngle = 0;
            state.tangent = null;
            if (state.ringOrientation[target] == 0) {
                // ほぼ真横から見ているリングは、つかんだ所の帯に沿った動きを回転量にします。
                float[][] points = state.ringPoints[target];
                int segment = Math.max(0, nearestSegment(state, target, mx, my));
                float dx = points[segment + 1][0] - points[segment][0], dy = points[segment + 1][1] - points[segment][1];
                float length = (float) Math.hypot(dx, dy);
                float radius = 0;
                for (float[] point : points) if (point != null) radius = Math.max(radius, (float) Math.hypot(point[0] - center[0], point[1] - center[1]));
                if (length > 1.0E-4F && radius > 1) {
                    state.tangent = new float[] {dx / length, dy / length};
                    state.tangentRadius = radius;
                }
            }
        }
    }

    /** 回転を始める時点の値・回転行列と、ワールドの軸のリングなら回転を掛ける直前の座標系で見た軸を求めます。 */
    static void prepareRotation(State state, int target, float[] current) {
        state.startValues = new float[] {current[ROLL], current[PITCH], current[YAW]};
        state.lastActual = new double[3];
        for (int i = 0; i < 3; i++) state.lastActual[i] = Math.toRadians(state.signs[i] * state.startValues[i]);
        state.startRotation = eulerRotation(state.lastActual[0], state.lastActual[1], state.lastActual[2]);
        state.dragAxis = null;
        if (state.ringWorld && state.rotationBase != null && state.ringAxisEye[target] != null) {
            // ドラッグ中に視点やリングが動いても、軸は始めた時点のままにします。
            double[][] inverse = inverse(rotationPart(state.rotationBase));
            if (inverse == null) return;
            float[] u = state.ringAxisEye[target];
            double[] local = new double[3];
            for (int row = 0; row < 3; row++) local[row] = inverse[row][0] * u[0] + inverse[row][1] * u[1] + inverse[row][2] * u[2];
            double length = Math.sqrt(local[0] * local[0] + local[1] * local[1] + local[2] * local[2]);
            if (length > 1.0E-9) state.dragAxis = new double[] {local[0] / length, local[1] / length, local[2] / length};
        }
    }

    private static float parseOr(String text, float fallback) {
        Float value = parse(text);
        return value == null ? fallback : value;
    }

    /** ドラッグ中の値を、入力欄の並び(長さVALUES)の文字列で求めます。変えない欄はnullです。 */
    static String[] dragTexts(State state, float mx, float my) {
        int target = state.dragging;
        String[] texts = new String[VALUES];
        if (target < 3) {
            // 途中のホイールで割合が変わるため、前回からの移動量を足していきます。
            state.dragMoved += arrowDelta(state.dragVector, mx - state.dragX, my - state.dragY, state.dragRate);
            state.dragX = mx; state.dragY = my;
            // 斜めの軸に沿って動かすと、X・Y・Zの値がまとめて変わります。
            float[] delta = offsetDelta(state.offsetFrame, state.dragAxisEye, state.dragMoved);
            for (int i = 0; i < 3; i++) {
                // 動かす前の値が刻みの倍数でなくても、つかんだだけでは値を変えません。
                if (Math.abs(delta[i]) >= moveThreshold()) texts[i] = formatMove(state.startOffsets[i] + delta[i]);
            }
        } else if (target <= YAW) {
            float radians;
            if (state.tangent != null) {
                float moved = (mx - state.startMouseX) * state.tangent[0] + (my - state.startMouseY) * state.tangent[1];
                radians = moved / state.tangentRadius;
            } else {
                float[] center = state.ringCenter;
                if (center == null) return texts;
                float angle = (float) Math.atan2(my - center[1], mx - center[0]);
                state.totalAngle += wrap(angle - state.lastAngle);
                state.lastAngle = angle;
                radians = state.totalAngle * state.ringOrientation[target];
            }
            state.turnRadians = radians;
            float[] next = rotationValues(state, target, radians);
            for (int i = 0; i < 3; i++) if (Math.abs(next[i] - state.startValues[i]) >= angleThreshold()) texts[ROLL + i] = formatTurn(next[i]);
        } else {
            float value = scaleDrag(state.startValue, state.startMouseY, my);
            if (Math.abs(value - state.startValue) >= STEP / 2) texts[SCALE] = formatScale(value);
        }
        return texts;
    }

    /**
     * つかんだリングの軸(モデルの今の向きでの軸か、ワールドの軸)まわりにradiansだけ回したときの、Roll・Pitch・Yawの値です。
     * 1つのリングを回しても、回転の組み合わせによっては3つの値がまとめて変わります。
     */
    static float[] rotationValues(State state, int ring, float radians) {
        float[] result = state.startValues.clone();
        int index = ring - ROLL;
        if (state.dragAxis == null && (!state.rotates[0] || !state.rotates[1])) {
            // RollかPitchを使わないモデルは、つかんだリングの値だけを変えます。
            result[index] = state.startValues[index] + (float) Math.toDegrees(radians) * state.signs[index];
            return result;
        }
        // モデルの軸は今の向きの後ろから、ワールドの軸は回転の前から掛けます。
        double[][] target = state.dragAxis != null ? multiply(axisAngle(state.dragAxis, radians), state.startRotation)
            : multiply(state.startRotation, axisRotation(ROTATION_AXIS[ring], radians));
        double[] actual = decompose(target, state.lastActual, state.rotates[2]);
        state.lastActual = actual;
        for (int i = 0; i < 3; i++) {
            if (i == 2 && !state.rotates[2]) continue;
            result[i] = (float) Math.toDegrees(actual[i]) * state.signs[i];
        }
        return result;
    }

    private static void drag(State state, float mx, float my) {
        String[] texts = dragTexts(state, mx, my);
        boolean changed = false;
        for (int i = 0; i < VALUES; i++) {
            if (texts[i] == null || texts[i].equals(state.fields[i].getText())) continue;
            state.fields[i].setText(texts[i]);
            changed = true;
        }
        if (changed) syncPreview(state);
    }

    static float wrap(float radians) { return (float) wrap((double) radians); }

    static double wrap(double radians) {
        while (radians > Math.PI) radians -= Math.PI * 2;
        while (radians <= -Math.PI) radians += Math.PI * 2;
        return radians;
    }

    // ---- ハンドルの描画 ----

    /** 求めておいたGUI座標の形を、選んでいる種類の分だけ描きます。変えた設定は、呼び出し側のrestoreGuiStateで戻します。 */
    static void drawHandles(State state, float pixelScale) {
        {
            GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_FOG); GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
            if (state.mode == MODE_ROTATION) drawRings(state, pixelScale);
            if (state.mode == MODE_POSITION && state.screenOrigin != null) for (int axis = 0; axis < 3; axis++) {
                float[] tip = state.screenAxes[axis];
                if (tip == null) continue;
                boolean active = axis == state.dragging || state.dragging < 0 && axis == state.hover;
                int color = active ? HOVER_COLOR : COLORS[axis];
                if (axis == state.dragging) {
                    // ドラッグ中は、動かせる方向を細い補助線で示します。
                    float dx = tip[0] - state.screenOrigin[0], dy = tip[1] - state.screenOrigin[1];
                    color(color, 0.45F);
                    GL11.glLineWidth(Math.max(1, pixelScale));
                    GL11.glBegin(GL11.GL_LINES);
                    GL11.glVertex2f(state.screenOrigin[0] - dx * 6, state.screenOrigin[1] - dy * 6);
                    GL11.glVertex2f(state.screenOrigin[0] + dx * 6, state.screenOrigin[1] + dy * 6);
                    GL11.glEnd();
                }
                color(color, 1);
                GL11.glLineWidth((active ? 4 : 2.5F) * Math.max(1, pixelScale / 2));
                GL11.glBegin(GL11.GL_LINES);
                GL11.glVertex2f(state.screenOrigin[0], state.screenOrigin[1]);
                GL11.glVertex2f(tip[0], tip[1]);
                GL11.glEnd();
                strip(state.cones[axis], GL11.GL_TRIANGLE_FAN);
            }
        }
        // 大きさの四角はGui.drawRectで描くため、テクスチャとブレンドを画面の描画の状態に戻しておきます。
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
        if (state.mode == MODE_SCALE) drawScaleSquare(state);
    }

    /**
     * 3つのリングの帯を、ワールドと同じ投影で描きます。リングが囲む球のカメラ側の半分だけを描き、モデルには隠しません。
     * 深度は比べず、ringOrderの順に1本ずつ描くため、重なる所では常に後のリングだけが見えます。
     */
    private static void drawRings(State state, float pixelScale) {
        if (state.projection == null) return;
        FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
        matrix.put(state.projection).flip();
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadMatrix(matrix);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glLineWidth(Math.max(1, pixelScale / 2));
            for (int ring : ringOrder(state)) {
                float[][] a = state.ringEyeA[ring], b = state.ringEyeB[ring], center = state.ringEye[ring];
                float[] front = state.ringFront[ring];
                if (state.ringPoints[ring] == null || a == null || b == null || center == null) continue;
                boolean active = ring == state.dragging || state.dragging < 0 && ring == state.hover;
                color(active ? HOVER_COLOR : COLORS[ROTATION_AXIS[ring]], 1);
                GL11.glBegin(GL11.GL_QUADS);
                for (int i = 0; i < RING_SEGMENTS; i++) {
                    float[][] edgeA = visibleSegment(a, front, i), edgeB = visibleSegment(b, front, i);
                    if (edgeA == null || edgeB == null) continue;
                    GL11.glVertex3f(edgeA[0][0], edgeA[0][1], edgeA[0][2]);
                    GL11.glVertex3f(edgeB[0][0], edgeB[0][1], edgeB[0][2]);
                    GL11.glVertex3f(edgeB[1][0], edgeB[1][1], edgeB[1][2]);
                    GL11.glVertex3f(edgeA[1][0], edgeA[1][1], edgeA[1][2]);
                }
                GL11.glEnd();
                // 真横から見ても見失わないよう、中心線も描きます。
                GL11.glBegin(GL11.GL_LINES);
                for (int i = 0; i < RING_SEGMENTS; i++) {
                    float[][] line = visibleSegment(center, front, i);
                    if (line == null) continue;
                    GL11.glVertex3f(line[0][0], line[0][1], line[0][2]);
                    GL11.glVertex3f(line[1][0], line[1][1], line[1][2]);
                }
                GL11.glEnd();
            }
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
        }
    }

    private static void color(int color, float alpha) {
        GL11.glColor4f((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, alpha);
    }

    private static void strip(float[][] points, int mode) {
        if (points == null) return;
        GL11.glBegin(mode);
        for (float[] point : points) if (point != null) GL11.glVertex2f(point[0], point[1]);
        GL11.glEnd();
    }

    /** 中心の四角です。GUI座標で描くため、距離によらず同じ大きさです。 */
    private static void drawScaleSquare(State state) {
        float[] origin = state.screenOrigin;
        if (origin == null) return;
        boolean active = state.dragging == SCALE || state.dragging < 0 && state.hover == SCALE;
        int x = Math.round(origin[0]), y = Math.round(origin[1]), half = (int) SQUARE;
        Gui.drawRect(x - half - 1, y - half - 1, x + half + 1, y + half + 1, 0xFF202020);
        Gui.drawRect(x - half, y - half, x + half, y + half, active ? 0xFF000000 | HOVER_COLOR : 0xFFF0F0F0);
    }
}
