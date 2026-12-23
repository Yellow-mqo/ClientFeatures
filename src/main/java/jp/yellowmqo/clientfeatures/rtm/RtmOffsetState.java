package jp.yellowmqo.clientfeatures.rtm;

import net.minecraft.client.gui.GuiTextField;

/** 画面ごとの状態です。値は入力欄と同じ並び(ROLLなどの定数)で持ちます。 */
final class RtmOffsetState {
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
    int mode = RtmOffsetHandles.MODE_POSITION;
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
    final float[][][] ringPoints = new float[RtmOffsetValues.VALUES][][];
    final float[][][] ringEdgeA = new float[RtmOffsetValues.VALUES][][], ringEdgeB = new float[RtmOffsetValues.VALUES][][];
    /** リングの中心線・帯の両端の視点座標です。 */
    final float[][][] ringEye = new float[RtmOffsetValues.VALUES][][], ringEyeA = new float[RtmOffsetValues.VALUES][][], ringEyeB = new float[RtmOffsetValues.VALUES][][];
    /** 各点が、リングが囲む球のカメラ側の半分にどれだけ入っているかです。0以上の所だけを描き、つかめます。 */
    final float[][] ringFront = new float[RtmOffsetValues.VALUES][];
    float[] ringCenter;
    final int[] ringOrientation = new int[RtmOffsetValues.VALUES];
    /** リングをワールドの軸に合わせて置いたならtrueです。そのときの各リングの回転軸(視点座標)も持ちます。 */
    boolean ringWorld;
    final float[][] ringAxisEye = new float[RtmOffsetValues.VALUES][];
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
