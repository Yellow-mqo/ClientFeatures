package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import org.lwjgl.opengl.GL11;

/** 線路の線を描きます。Xaeroのクラスには依存しません。 */
final class RailPainter {
    /** 地形の上に描くときの色です。 */
    static final int COLOR = 0x6FD3FF;

    private RailPainter() {}
    /** 地形の上に描くときは、背景をnullにします。 */
    static void draw(List<RailLine> lines, int originX, int originZ, double zoom, int screenWidth, int screenHeight, int width, RailMapOptions.Tone background) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        if (background != null) {
            GL11.glClearColor((background.map >> 16 & 255) / 255F, (background.map >> 8 & 255) / 255F, (background.map & 255) / 255F, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        }
        ribbons(lines, originX, originZ, zoom, screenWidth, screenHeight, width, background == null ? COLOR : background.rail);
    }
    /** 線路の線だけを、1単位を1ブロックとする座標へ描きます。 */
    static void ribbons(List<RailLine> lines, int originX, int originZ, double zoom, int screenWidth, int screenHeight, double width, int rgb) {
        double half = width / (2 * zoom), spacing = 1.5 / zoom;
        double reachX = screenWidth / (zoom * 2) + 3 + half, reachZ = screenHeight / (zoom * 2) + 3 + half;
        // 密集した場所で線の間が埋まらないよう、縁取りは付けません。
        color(rgb);
        // 縮小して1ピクセルより小さくなった線路は途切れて見えるため、線の太さの四角にして、同じ画素に1つだけ描きます。地図を動かしてもちらつかないよう、画素は地図の原点から数えます。
        Set<Long> cells = new HashSet<Long>();
        GL11.glBegin(GL11.GL_QUADS);
        for (RailLine line : lines) {
            if (line.maxX < originX - reachX || line.minX > originX + reachX || line.maxZ < originZ - reachZ || line.minZ > originZ + reachZ) continue;
            if (Math.max(line.maxX - line.minX, line.maxZ - line.minZ) * zoom < 1) {
                if (!cells.add(cell(line, zoom))) continue;
                double x = (line.minX + line.maxX) / 2.0 - originX, z = (line.minZ + line.maxZ) / 2.0 - originZ;
                GL11.glVertex2d(x - half, z - half); GL11.glVertex2d(x - half, z + half); GL11.glVertex2d(x + half, z + half); GL11.glVertex2d(x + half, z - half);
                continue;
            }
            double x = (double) line.x - originX, z = (double) line.z - originZ;
            for (float[] path : line.paths) ribbon(path, x, z, half, spacing);
        }
        GL11.glEnd();
    }
    private static long cell(RailLine line, double zoom) {
        return MapZoom.key((int) Math.floor((line.minX + line.maxX) / 2 * zoom), (int) Math.floor((line.minZ + line.maxZ) / 2 * zoom));
    }
    private static void color(int rgb) { GL11.glColor4f((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, 1); }
    /** 折れ線を、隣の区間と継ぎ目を共有する帯として描きます。画面上で近すぎる途中の点は省きます。 */
    private static void ribbon(float[] path, double x, double z, double half, double spacing) {
        int last = path.length / 3 - 1, from = 0;
        if (last < 1) return;
        double[] previous = null;
        for (int i = 1; i <= last; i++) {
            if (i < last && Math.hypot(path[i * 3] - path[from * 3], path[i * 3 + 2] - path[from * 3 + 2]) < spacing) continue;
            if (previous == null) previous = offset(path, from, from, i, half);
            // 次に使う点を先に探し、両側の区間の向きから継ぎ目の幅の向きを決めます。
            int next = i;
            while (next < last) {
                next++;
                if (Math.hypot(path[next * 3] - path[i * 3], path[next * 3 + 2] - path[i * 3 + 2]) >= spacing) break;
            }
            double[] current = offset(path, i, from, next, half);
            double ax = x + path[from * 3], az = z + path[from * 3 + 2], bx = x + path[i * 3], bz = z + path[i * 3 + 2];
            GL11.glVertex2d(ax + previous[0], az + previous[1]); GL11.glVertex2d(ax - previous[0], az - previous[1]);
            GL11.glVertex2d(bx - current[0], bz - current[1]); GL11.glVertex2d(bx + current[0], bz + current[1]);
            previous = current; from = i;
        }
    }
    /** 点pointを通る、前の点fromと次の点toを結ぶ向きに直角な、長さhalfのずれです。 */
    private static double[] offset(float[] path, int point, int from, int to, double half) {
        double dx = path[to * 3] - path[from * 3], dz = path[to * 3 + 2] - path[from * 3 + 2], length = Math.hypot(dx, dz);
        return length == 0 ? new double[] {half, 0} : new double[] {-dz / length * half, dx / length * half};
    }
}
