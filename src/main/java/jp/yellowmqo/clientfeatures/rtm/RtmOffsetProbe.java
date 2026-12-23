package jp.yellowmqo.clientfeatures.rtm;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** オフセット画面のモデルを描き直し、オフセットと回転を掛ける時点の座標系を記録します。 */
final class RtmOffsetProbe {
    /** 描画中に記録する座標系です。回転は、その回転値を読んだ時点(回転を掛ける直前)の座標系です。 */
    static final int PROBE_OFFSET = 0, PROBE_ROLL = 1, PROBE_PITCH = 2, PROBE_YAW = 3, PROBE_RENDER = 4, PROBES = 5;

    private static final FloatBuffer PROBE = BufferUtils.createFloatBuffer(16);

    static final float[][] probes = new float[PROBES][];

    /** 各座標系を記録した順番です。回転の前後関係の確認に使います。 */
    static final int[] probeOrder = new int[PROBES];

    private static int probeCount;
    private static Field modelview, projection;

    private static volatile Object probeTarget;

    /** 描き直しているスレッド、その時点のカメラの行列と、ブロックの中心(カメラからの相対位置)です。 */
    private static volatile Thread probeThread;

    static float[] probeView;

    static double[] probeBlock;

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
        float scale = values[RtmOffsetValues.SCALE];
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

    /**
     * モデルを色を書かずに深度だけ描き、各時点の座標系をprobesに記録して、投影行列を返します。
     * 見えるモデルはワールドの通常の描画で描かれるため、地面や壁に埋まる部分は隠れます。
     * 書いた深度は使わず、ハンドルを描いた後に消します。
     */
    static float[] probeModel(TileEntity tile, float partialTicks) {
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
                float[] derived = offsetFromRoll(probes[PROBE_ROLL], RtmOffsetHandles.values(tile));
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
        float[] block = RtmOffsetMath.transform(view, 0, (float) bx, (float) by, (float) bz, 1);
        float dx = frame[12] - block[0], dy = frame[13] - block[1], dz = frame[14] - block[2];
        return dx * dx + dy * dy + dz * dz <= 16;
    }

    /**
     * オフセット画面を開いたときに、記録した各座標系の原点のワールド座標をログに残します。
     * 原点やカメラの中心がずれたときに、どの座標系が違うかを調べるためのものです。
     */
    static void logFrames(TileEntity tile, float[][] frames, int[] order, float[] values, double[] center) {
        FloatBuffer view = matrix(true);
        if (view == null) return;
        float[] viewMatrix = new float[16];
        rewind(view).get(viewMatrix); rewind(view);
        String[] names = {"offset", "roll", "pitch", "yaw", "render"};
        StringBuilder text = new StringBuilder();
        for (int kind = 0; kind < PROBES; kind++) {
            text.append(' ').append(names[kind]).append('#').append(order[kind]).append('=');
            if (frames[kind] == null) { text.append('-'); continue; }
            double[] point = RtmOffsetMath.inverseAffine(viewMatrix, new float[] {frames[kind][12], frames[kind][13], frames[kind][14]});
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
    static double[] world(float[] offsetFrame, float[] values) {
        FloatBuffer view = matrix(true);
        if (view == null || offsetFrame == null) return null;
        float[] viewMatrix = new float[16];
        rewind(view).get(viewMatrix); rewind(view);
        float[] eye = RtmOffsetMath.transform(offsetFrame, 0, values[0], values[1], values[2], 1);
        double[] relative = RtmOffsetMath.inverseAffine(viewMatrix, eye);
        if (relative == null) return null;
        return new double[] {TileEntityRendererDispatcher.staticPlayerX + relative[0],
            TileEntityRendererDispatcher.staticPlayerY + relative[1], TileEntityRendererDispatcher.staticPlayerZ + relative[2]};
    }

    static FloatBuffer rewind(FloatBuffer buffer) { buffer.rewind(); return buffer; }

    static FloatBuffer matrix(boolean view) {
        try {
            if (view) {
                if (modelview == null) modelview = ReflectionHelper.findField(ActiveRenderInfo.class, "modelview", "field_74594_j");
                return (FloatBuffer) modelview.get(null);
            }
            if (projection == null) projection = ReflectionHelper.findField(ActiveRenderInfo.class, "projection", "field_74595_k");
            return (FloatBuffer) projection.get(null);
        } catch (Exception exception) {
            RtmOffsetHandles.failed = true;
            return null;
        }
    }

    private RtmOffsetProbe() {}
}
