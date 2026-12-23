package jp.yellowmqo.clientfeatures.rtm;

import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** オフセット画面のハンドル・見出し・数値の入力欄を描きます。 */
final class RtmOffsetPainter {
    static final int[] COLORS = {0xFF4040, 0x40E040, 0x4080FF};

    static final int HOVER_COLOR = 0xFFE040;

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

    static void drawInput(RtmOffsetState state) {
        GuiTextField input = state.input;
        if (input == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        String label = RtmOffsetValues.inputLabel(state.inputTarget);
        int labelWidth = Math.max(input.width, mc.fontRenderer.getStringWidth(label) + 4);
        Gui.drawRect(input.xPosition - 1, input.yPosition - 12, input.xPosition + labelWidth + 1, input.yPosition, 0xC0000000);
        mc.fontRenderer.drawStringWithShadow(label, input.xPosition + 1, input.yPosition - 10,
            state.inputTarget < 3 ? COLORS[state.inputTarget] : state.inputTarget <= RtmOffsetValues.YAW ? COLORS[RtmOffsetMath.ROTATION_AXIS[state.inputTarget]] : 0xFFFFFF);
        // 貼り付けや他のMODの入力で数字以外が入っても取り除きます。
        RtmOffsetInput.sanitizeInput(input);
        input.drawTextBox();
    }

    /** 左の絵のボタンの見出しを書きます。 */
    static void drawLabels(net.minecraft.client.gui.FontRenderer font) {
        font.drawStringWithShadow("位置", RtmOffsetHandles.BUTTON_LEFT, RtmOffsetHandles.MOVE_LABEL_Y, 0xFFFFFF);
        font.drawStringWithShadow("回転", RtmOffsetHandles.BUTTON_LEFT, RtmOffsetHandles.TURN_LABEL_Y, 0xFFFFFF);
        font.drawStringWithShadow("大きさ", RtmOffsetHandles.BUTTON_LEFT, RtmOffsetHandles.SCALE_LABEL_Y, 0xFFFFFF);
    }

    /** 求めておいたGUI座標の形を、選んでいる種類の分だけ描きます。変えた設定は、呼び出し側のrestoreGuiStateで戻します。 */
    static void drawHandles(RtmOffsetState state, float pixelScale) {
        {
            GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_FOG); GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
            if (state.mode == RtmOffsetHandles.MODE_ROTATION) drawRings(state, pixelScale);
            if (state.mode == RtmOffsetHandles.MODE_POSITION && state.screenOrigin != null) for (int axis = 0; axis < 3; axis++) {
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
        if (state.mode == RtmOffsetHandles.MODE_SCALE) drawScaleSquare(state);
    }

    /**
     * 3つのリングの帯を、ワールドと同じ投影で描きます。リングが囲む球のカメラ側の半分だけを描き、モデルには隠しません。
     * 深度は比べず、ringOrderの順に1本ずつ描くため、重なる所では常に後のリングだけが見えます。
     */
    private static void drawRings(RtmOffsetState state, float pixelScale) {
        if (state.projection == null) return;
        FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
        matrix.put(state.projection).flip();
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadMatrix(matrix);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glLineWidth(Math.max(1, pixelScale / 2));
            for (int ring : RtmOffsetLayout.ringOrder(state)) {
                float[][] a = state.ringEyeA[ring], b = state.ringEyeB[ring], center = state.ringEye[ring];
                float[] front = state.ringFront[ring];
                if (state.ringPoints[ring] == null || a == null || b == null || center == null) continue;
                boolean active = ring == state.dragging || state.dragging < 0 && ring == state.hover;
                color(active ? HOVER_COLOR : COLORS[RtmOffsetMath.ROTATION_AXIS[ring]], 1);
                GL11.glBegin(GL11.GL_QUADS);
                for (int i = 0; i < RtmOffsetLayout.RING_SEGMENTS; i++) {
                    float[][] edgeA = RtmOffsetMath.visibleSegment(a, front, i), edgeB = RtmOffsetMath.visibleSegment(b, front, i);
                    if (edgeA == null || edgeB == null) continue;
                    GL11.glVertex3f(edgeA[0][0], edgeA[0][1], edgeA[0][2]);
                    GL11.glVertex3f(edgeB[0][0], edgeB[0][1], edgeB[0][2]);
                    GL11.glVertex3f(edgeB[1][0], edgeB[1][1], edgeB[1][2]);
                    GL11.glVertex3f(edgeA[1][0], edgeA[1][1], edgeA[1][2]);
                }
                GL11.glEnd();
                // 真横から見ても見失わないよう、中心線も描きます。
                GL11.glBegin(GL11.GL_LINES);
                for (int i = 0; i < RtmOffsetLayout.RING_SEGMENTS; i++) {
                    float[][] line = RtmOffsetMath.visibleSegment(center, front, i);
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
    private static void drawScaleSquare(RtmOffsetState state) {
        float[] origin = state.screenOrigin;
        if (origin == null) return;
        boolean active = state.dragging == RtmOffsetValues.SCALE || state.dragging < 0 && state.hover == RtmOffsetValues.SCALE;
        int x = Math.round(origin[0]), y = Math.round(origin[1]), half = (int) RtmOffsetLayout.SQUARE;
        Gui.drawRect(x - half - 1, y - half - 1, x + half + 1, y + half + 1, 0xFF202020);
        Gui.drawRect(x - half, y - half, x + half, y + half, active ? 0xFF000000 | HOVER_COLOR : 0xFFF0F0F0);
    }

    private RtmOffsetPainter() {}
}
