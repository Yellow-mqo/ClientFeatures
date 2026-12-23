package jp.yellowmqo.clientfeatures.chat;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/**
 * RTMオフセット画面の軸の切り替えボタンに描く絵です。ワールド軸は日本を中心に真上から見た地球、モデル軸は立方体の線画です。
 * 画像ファイルを持たず、起動中に一度だけJava 2Dで描いてテクスチャにします。
 */
final class RtmAxisIcons {
    /** 絵の1辺のピクセル数です。GUI倍率4でも粗く見えないよう、表示の大きさより大きく描いて縮小します。 */
    static final int SIZE = 96;

    /** 真上から見る地点(北緯37度・東経136度、日本の中央付近)です。 */
    private static final double CENTER_LAT = Math.toRadians(37), CENTER_LON = Math.toRadians(136);
    /** 地球の円の半径に対する、地図の拡大率です。東アジアの範囲まで寄せます。 */
    private static final double ZOOM = 2.95;

    /** 日本の主な4島の海岸線(経度, 緯度)です。 */
    private static final double[][] JAPAN = {
        {130.9, 34.0, 132.0, 34.3, 133.0, 34.4, 135.0, 34.6, 135.3, 33.7, 136.0, 33.5, 136.9, 34.3, 137.5, 34.7, 138.8, 34.7, 139.8, 35.0,
            140.9, 35.7, 140.6, 36.9, 141.0, 38.3, 141.9, 39.5, 141.5, 40.6, 141.2, 41.3, 140.3, 41.2, 139.9, 40.0, 140.0, 39.0, 139.5, 38.2,
            138.5, 37.5, 137.3, 36.9, 136.7, 37.3, 136.0, 36.0, 135.3, 35.6, 133.0, 35.5, 131.5, 34.6},
        {140.0, 41.5, 141.2, 41.8, 143.3, 42.0, 145.5, 43.3, 144.5, 44.0, 142.0, 45.4, 141.6, 44.3, 141.4, 43.2, 140.0, 42.7},
        {129.8, 33.2, 130.5, 33.9, 131.0, 33.9, 131.8, 33.2, 131.4, 31.4, 130.6, 31.0, 130.2, 31.4, 130.0, 32.5},
        {132.5, 33.0, 133.0, 32.7, 134.2, 33.3, 134.7, 33.8, 134.0, 34.3, 132.9, 34.0},
    };
    /** 周りの陸地(ユーラシア大陸の東側・サハリン・台湾・ルソン島)の海岸線(経度, 緯度)です。 */
    private static final double[][] LAND = {
        {109.2, 12, 108.8, 15.5, 106.5, 18, 108, 21.5, 110.5, 21, 113, 22.3, 117, 23.5, 119.5, 26, 121.5, 29.5, 121.8, 31.2, 120.5, 32.5,
            119.2, 35, 122.4, 37.4, 119, 37.2, 117.8, 38.6, 118, 39.2, 121, 40.8, 121.2, 39.0, 122.5, 40.0, 124.4, 40, 125.2, 37.7, 126.4, 34.5,
            127.5, 34.6, 129.3, 35.3, 129.4, 36.8, 128.4, 38.6, 127.5, 39.8, 129.7, 40.8, 130.7, 42.3, 132.0, 43.2, 133.2, 42.8, 135.5, 43.9,
            138.2, 46.5, 140.4, 48.5, 140.5, 51.5, 141.5, 53.0, 137.5, 54.0, 135.2, 54.7, 138.5, 56.3, 143, 59.3, 148, 59.3, 152, 59, 155, 59.5,
            160, 61.5, 163.5, 62.5, 160, 60, 156.7, 57, 156, 51, 158.5, 52.9, 162, 56, 163.5, 59.5, 170, 60, 177, 62.5, 179, 65, 185, 66,
            190, 66, 190, 72, 160, 72, 130, 74, 110, 77, 80, 73, 70, 60, 70, 30, 80, 15, 100, 13},
        {142, 46, 143.5, 46.8, 143, 49.3, 144.5, 49, 143.2, 51.8, 143, 54, 142.5, 54.3, 142.2, 51.5, 141.8, 48.5},
        {120.1, 23, 120.9, 22, 121.9, 24.5, 121.5, 25.3, 120.2, 24},
        {120, 16, 120.5, 18.5, 122.2, 18.5, 122, 17, 121.5, 15.5, 122.5, 14, 124, 13, 121.5, 13.7, 120.6, 14.3},
    };

    private RtmAxisIcons() {}

    /** 日本を中心に真上から見た地球を、白い線で描きます。輪郭と海岸線を実線、経緯線を薄い細線にします。 */
    static BufferedImage globe(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        double center = size / 2.0, radius = size * RADIUS;
        Shape disc = new Ellipse2D.Double(center - radius, center - radius, radius * 2, radius * 2);
        g.setClip(disc);
        g.setColor(FAINT);
        g.setStroke(new BasicStroke(faintWidth(size)));
        g.draw(new Ellipse2D.Double(center - radius * 0.44, center - radius, radius * 0.88, radius * 2));
        g.draw(path(new double[] {center, center - radius}, new double[] {center, center + radius}));
        // 緯線の代わりに、手前へ膨らむ2本の弧を引きます。
        for (double y : new double[] {-0.375, 0.375}) {
            Path2D arc = new Path2D.Double();
            arc.moveTo(center - radius * 0.97, center + radius * y);
            arc.quadTo(center, center + radius * (y + 0.375), center + radius * 0.97, center + radius * y);
            g.draw(arc);
        }
        g.setColor(LINE);
        g.setStroke(new BasicStroke((float) (size / 60.0), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (double[] coast : LAND) g.draw(coast(coast, size));
        for (double[] coast : JAPAN) g.draw(coast(coast, size));
        g.setClip(null);
        g.setStroke(new BasicStroke(lineWidth(size)));
        g.draw(disc);
        g.dispose();
        return image;
    }

    /** 手前の辺を白い実線、奥の辺を薄い細線にした立方体の線画を描きます。 */
    static BufferedImage cube(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        double c = size / 2.0, r = size * CUBE_RADIUS, h = r * Math.sqrt(3) / 2;
        double[] top = {c, c - r}, upperRight = {c + h, c - r / 2}, lowerRight = {c + h, c + r / 2}, bottom = {c, c + r};
        double[] lowerLeft = {c - h, c + r / 2}, upperLeft = {c - h, c - r / 2}, middle = {c, c};
        g.setColor(FAINT);
        g.setStroke(new BasicStroke(faintWidth(size)));
        g.draw(path(middle, top));
        g.draw(path(middle, lowerLeft));
        g.draw(path(middle, lowerRight));
        g.setColor(LINE);
        g.setStroke(new BasicStroke(lineWidth(size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D outline = path(top, upperRight, lowerRight, bottom, lowerLeft, upperLeft);
        outline.closePath();
        g.draw(outline);
        g.draw(path(upperLeft, middle, upperRight));
        g.draw(path(middle, bottom));
        g.dispose();
        return image;
    }

    /** 大きな四角の左下に小さな四角を置き、そこから右上の角へ広がる矢印を描きます(大きさ)。 */
    static BufferedImage scale(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        double low = size * 0.12, high = size * 0.88, small = size * 0.46, tip = size * 0.78, head = size * 0.22;
        g.setColor(LINE);
        g.setStroke(new BasicStroke(lineWidth(size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new java.awt.geom.Rectangle2D.Double(low, low, high - low, high - low));
        g.draw(new java.awt.geom.Rectangle2D.Double(low, size - small, small - low, small - low));
        double start = small + size * 0.06;
        g.draw(path(new double[] {start, size - start}, new double[] {tip, size - tip}));
        g.draw(path(new double[] {tip - head, size - tip}, new double[] {tip, size - tip}, new double[] {tip, size - tip + head}));
        g.dispose();
        return image;
    }

    /** 線の色と、薄い線の色です。 */
    private static final Color LINE = new Color(0xF0F0F0), FAINT = new Color(240, 240, 240, 140);
    /** 地球の円と立方体の外接円の、絵の1辺に対する半径です。 */
    static final double RADIUS = 0.42, CUBE_RADIUS = 0.45;

    private static float lineWidth(int size) { return size / 18F; }

    private static float faintWidth(int size) { return size / 70F; }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static Path2D path(double[]... points) {
        Path2D path = new Path2D.Double();
        path.moveTo(points[0][0], points[0][1]);
        for (int i = 1; i < points.length; i++) path.lineTo(points[i][0], points[i][1]);
        return path;
    }

    /** 海岸線を、真上から見た地球(正射図法)へ写します。 */
    private static Shape coast(double[] lonLat, int size) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < lonLat.length; i += 2) {
            double[] point = pixel(size, lonLat[i], lonLat[i + 1]);
            if (i == 0) path.moveTo(point[0], point[1]); else path.lineTo(point[0], point[1]);
        }
        path.closePath();
        return path;
    }

    /** 経度・緯度(度)が、1辺sizeの地球の絵のどこに描かれるかを返します。 */
    static double[] pixel(int size, double lonDegrees, double latDegrees) {
        double center = size / 2.0, radius = size * RADIUS, scale = radius * ZOOM;
        // 日本列島が円の中央に来るよう、投影の中心(東経136度・北緯37度)を少し左下へずらします。
        double shiftX = -radius * 0.08, shiftY = radius * 0.08;
        double[] point = project(lonDegrees, latDegrees);
        return new double[] {center + shiftX + point[0] * scale, center + shiftY - point[1] * scale};
    }

    /** 経度・緯度(度)を、中心から見た単位球の上の位置(右・上)に直します。 */
    static double[] project(double lonDegrees, double latDegrees) {
        double lon = Math.toRadians(lonDegrees), lat = Math.toRadians(latDegrees);
        double x = Math.cos(lat) * Math.sin(lon - CENTER_LON);
        double y = Math.cos(CENTER_LAT) * Math.sin(lat) - Math.sin(CENTER_LAT) * Math.cos(lat) * Math.cos(lon - CENTER_LON);
        return new double[] {x, y};
    }
}
