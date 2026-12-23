package jp.yellowmqo.clientfeatures.capes;

import net.minecraft.client.model.*;
import org.junit.Test;
import static org.junit.Assert.*;

// 面のつながり・向き・画像の割り当てを、標準のマントの箱と比べます。
public class CapeShapeTest {
    private static float[] corner(CapeShape shape, int quad, int corner) {
        return java.util.Arrays.copyOfRange(shape.vertices, (quad * 4 + corner) * 8, (quad * 4 + corner + 1) * 8);
    }
    /** 前後・左右・落下で曲がった形です。 */
    private static CapeShape bent(int segments) {
        CapeWalker walker = new CapeWalker(CapeWalker.with(segments, 100, 0)); walker.move(30, 0.3, -0.4, 0.2); return walker.pose();
    }

    // 傾きのない板の全ての角が、標準の箱 (180度回したもの) の角と同じ位置・同じ画像の位置になります。
    @Test public void uprightBoardMatchesTheVanillaBox() throws Exception {
        CapeShape shape = new CapeShape(); shape.board(0);
        ModelBox box = (ModelBox) new ModelBiped().bipedCloak.cubeList.get(0);
        java.lang.reflect.Field quads = null;
        for (java.lang.reflect.Field field : ModelBox.class.getDeclaredFields()) if (field.getType() == TexturedQuad[].class) quads = field;
        quads.setAccessible(true); int found = 0;
        for (TexturedQuad quad : (TexturedQuad[]) quads.get(box)) for (PositionTextureVertex vertex : quad.vertexPositions) {
            boolean match = false;
            for (int i = 0; i < shape.vertexCount(); i++) {
                int at = i * 8;
                match |= Math.abs(shape.vertices[at] * 16 + vertex.vector3D.xCoord) < 1.0E-4 && Math.abs(shape.vertices[at + 1] * 16 - vertex.vector3D.yCoord) < 1.0E-4
                    && Math.abs(shape.vertices[at + 2] * 16 + vertex.vector3D.zCoord) < 1.0E-4 && Math.abs(shape.vertices[at + 3] - vertex.texturePositionX) < 1.0E-5
                    && Math.abs(shape.vertices[at + 4] - vertex.texturePositionY) < 1.0E-5;
            }
            assertTrue(vertex.vector3D + " " + vertex.texturePositionX * 64 + "," + vertex.texturePositionY * 32, match); found++;
        }
        assertEquals(24, found); assertEquals(24, shape.vertexCount());
    }
    // 過去の不具合2: 上面の法線が下を向き、暗く見えていました。
    @Test public void normalsPointOutwards() {
        for (int segments : new int[] {2, 5, 16}) {
            CapeShape shape = bent(segments); int quads = segments * 4 + 2;
            assertEquals(quads * 4, shape.vertexCount());
            for (int quad = 0; quad < quads; quad++) {
                float[] a = corner(shape, quad, 0), b = corner(shape, quad, 1), c = corner(shape, quad, 2);
                double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], vx = c[0] - b[0], vy = c[1] - b[1], vz = c[2] - b[2];
                double x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx, size = Math.sqrt(x * x + y * y + z * z);
                for (int i = 0; i < 4; i++) {
                    float[] n = corner(shape, quad, i);
                    assertEquals(1, Math.sqrt(n[5] * n[5] + n[6] * n[6] + n[7] * n[7]), 1.0E-4);
                    assertTrue("面" + quad + "の法線が裏を向いています", (n[5] * x + n[6] * y + n[7] * z) / size > 0.5);
                }
            }
        }
        CapeShape rest = new CapeWalker(CapeWalker.with(16, 100, 0)).pose();
        assertTrue("上面", corner(rest, 64, 0)[6] < -0.95); assertTrue("底面", corner(rest, 65, 0)[6] > 0.95);
        assertTrue("外側", corner(rest, 0, 0)[7] > 0.95); assertTrue("内側", corner(rest, 1, 0)[7] < -0.95);
    }
    @Test public void segmentsShareTheirEdgesAndKeepTheirThickness() {
        for (int segments : new int[] {2, 3, 16}) {
            CapeShape shape = bent(segments);
            for (int i = 0; i < segments; i++) for (int face = 0; face < 4; face++) {
                if (i + 1 < segments) {
                    // 上の段の下の角と、下の段の上の角は、位置・画像・法線が全て同じです。
                    assertArrayEquals(corner(shape, i * 4 + face, 2), corner(shape, i * 4 + 4 + face, 1), 0);
                    assertArrayEquals(corner(shape, i * 4 + face, 3), corner(shape, i * 4 + 4 + face, 0), 0);
                }
            }
            for (int i = 0; i < segments; i++) {
                float[] outer = corner(shape, i * 4 + 2, 1), inner = corner(shape, i * 4 + 2, 0);
                double thickness = 16 * Math.sqrt(Math.pow(outer[0] - inner[0], 2) + Math.pow(outer[1] - inner[1], 2) + Math.pow(outer[2] - inner[2], 2));
                assertTrue("" + thickness, thickness > 0.99 && thickness < 1.7);
                float[] left = corner(shape, i * 4, 1), right = corner(shape, i * 4, 0);
                assertEquals(10, 16 * Math.sqrt(Math.pow(left[0] - right[0], 2) + Math.pow(left[1] - right[1], 2) + Math.pow(left[2] - right[2], 2)), 0.01);
            }
            // 上端は両肩に固定し、横へねじれません。
            assertEquals(5 / 16.0, corner(shape, 1, 0)[0], 1.0E-6); assertEquals(-5 / 16.0, corner(shape, 1, 1)[0], 1.0E-6);
            for (int i = 0; i < 2; i++) { assertEquals(0, corner(shape, 1, i)[1], 1.0E-6); assertEquals(0, corner(shape, 1, i)[2], 1.0E-6); }
        }
    }
}
