package jp.yellowmqo.clientfeatures.capes;

import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;

/** 組み立てた面を、体の姿勢に合わせて描きます。変えた描画の状態は、失敗したときも元に戻します。 */
final class CapePainter {
    /** 体の背面の位置と、面が体と重なってちらつかないための隙間です (ピクセル)。 */
    static final float BODY_BACK = 2, GAP = 0.02F;
    private static final float PIXEL = 0.0625F, DEGREES = (float) (180 / Math.PI);

    private CapePainter() {}

    /**
     * @param body 体のモデルです。回転の中心と角度だけを使います。
     * @param armor 防具の厚みです (ピクセル)。
     */
    static void draw(CapeShape shape, ModelRenderer body, float armor) {
        int shading = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(body.rotationPointX * PIXEL, body.rotationPointY * PIXEL, body.rotationPointZ * PIXEL);
            if (body.rotateAngleZ != 0) GL11.glRotatef(body.rotateAngleZ * DEGREES, 0, 0, 1);
            if (body.rotateAngleY != 0) GL11.glRotatef(body.rotateAngleY * DEGREES, 0, 1, 0);
            if (body.rotateAngleX != 0) GL11.glRotatef(body.rotateAngleX * DEGREES, 1, 0, 0);
            GL11.glTranslatef(0, 0, (BODY_BACK + GAP + armor) * PIXEL);
            GL11.glColor4f(1, 1, 1, 1);
            // 標準の描画は面ごとに1色です。曲がりを滑らかに見せる間だけ、頂点の明るさを補間します。
            GL11.glShadeModel(GL11.GL_SMOOTH);
            fill(shape);
        } finally {
            GL11.glShadeModel(shading);
            GL11.glPopMatrix();
        }
    }
    private static void fill(CapeShape shape) {
        Tessellator tessellator = Tessellator.instance;
        // ほかの描画の途中なら、ここで例外になります。その場合は相手の描画に触れません。
        tessellator.startDrawingQuads();
        boolean finished = false;
        try {
            float[] data = shape.vertices;
            for (int i = 0, end = shape.vertexCount() * CapeShape.STRIDE; i < end; i += CapeShape.STRIDE) {
                tessellator.setNormal(data[i + 5], data[i + 6], data[i + 7]);
                tessellator.addVertexWithUV(data[i], data[i + 1], data[i + 2], data[i + 3], data[i + 4]);
            }
            finished = true;
        } finally {
            if (finished) tessellator.draw();
            else {
                // 始めた描画を閉じ、後の描画が「描画中」で失敗しないようにします。元の例外を優先します。
                try { tessellator.draw(); } catch (RuntimeException ignored) {}
            }
        }
    }
}
