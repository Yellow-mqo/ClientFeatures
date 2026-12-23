package jp.yellowmqo.clientfeatures.xaerorails;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.*;

/** 各社の駅の案内で使う新幹線の図記号を、一辺100の座標で描きます。 */
enum ShinkansenBadge {
    /** JR東日本です。白い枠の中に、正面から見た車両を置きます。 */
    TOHOKU(0x398439) {
        @Override void draw(Graphics2D g, Color color, double line) {
            g.setColor(color); g.fill(new Rectangle2D.Double(0, 0, 100, 100));
            g.setColor(Color.WHITE); g.fill(new Rectangle2D.Double(5, 5, 90, 90));
            g.setColor(color); g.fill(new Rectangle2D.Double(10, 10, 80, 80));
            g.setColor(Color.WHITE);
            both(g, path("M 49 20 C 60 20 69 21.5 71 24.5 C 72.3 27 72.3 30 72 32 L 73.4 30.4 C 76 36 76 42 76 45 C 80 49 81.7 54 81.7 58.5 C 81.7 63 80 67 77.3 70.4 C 75.5 75 74 77.5 72 78.3 C 66 79.4 58 79.6 49 79.6 Z"), true);
            g.setColor(color); stroke(g, Math.max(1.5, line));
            both(g, path("M 73 28 C 71.5 36 69 42 65.2 46"), false);
            both(g, path("M 49 34.8 C 56 34.8 60 35.4 61.8 36.2 C 61 40.5 59 44.4 56.5 44.4 L 49 44.4 Z"), true);
            both(g, path("M 49 31.8 C 53.5 31.8 56.5 32.2 58.5 33.2"), false);
            g.draw(new Ellipse2D.Double(28.5, 53, 43, 21));
            both(g, path("M 82 63.5 C 76 72 63 77 49 77"), false);
        }
    },
    /** JR東海です。 */
    TOKAIDO(0x0B54B0) {
        @Override void draw(Graphics2D g, Color color, double line) {
            panel(g, color);
            both(g, path("M 49 11 C 58 11 62 11.5 66 12.5 L 78 16 C 83.5 17.5 84 21 82.5 25 C 81.5 29 80 31 78 33.5 L 83 31.5 L 83 48 C 85.8 54 86.3 62 85 70 L 83.5 80 C 82.5 85 79 86.2 72 86.6 L 49 87 Z"), true);
            g.setColor(color); stroke(g, Math.max(1.8, line));
            both(g, path("M 84 28 C 79 35 70 41 61.5 46"), false);
            both(g, path("M 84.5 49.5 C 81 49 79.5 48 78.5 46"), false);
            both(g, path("M 86 69.5 C 73 72 61 73.5 49 73.5"), false);
            both(g, path("M 49 17.8 L 58 17.5 L 60 19 L 61.5 15 L 63.2 16 L 65.2 27 L 49 27 Z"), true);
        }
    },
    /** JR北海道です。白い枠の中を、横から見た車両が左へ走ります。 */
    HOKKAIDO(0x76C800) {
        @Override void draw(Graphics2D g, Color color, double line) {
            g.setColor(Color.WHITE); g.fill(new RoundRectangle2D.Double(0, 0, 100, 100, 22, 22));
            // 切り抜きの指定では角がぎざぎざになるため、枠の内側の形と重なる所だけを塗ります。
            Area inside = new Area(new RoundRectangle2D.Double(5, 5, 90, 90, 14, 14));
            g.setPaint(new GradientPaint(0, 5, color, 0, 60, mix(color, Color.WHITE, 0.35))); g.fill(inside);
            Path2D body = path("M 11 51 C 12 46.5 20 44.5 30 42 C 46 37.5 57 27.5 74 26 L 104 24.5 L 104 60 L 19 60 C 13 58 10.5 55 11 51 Z");
            g.setColor(color); within(g, inside, body);
            g.setColor(Color.WHITE); within(g, inside, new Rectangle2D.Double(50, 43, 50, 2.5)); g.fill(new Rectangle2D.Double(81, 32, 9, 8));
            Area low = new Area(body); low.intersect(new Area(new Rectangle2D.Double(0, 50, 110, 12))); within(g, inside, low);
            within(g, inside, new BasicStroke(4.5F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND).createStrokedShape(body));
            g.setColor(mix(color, Color.GRAY, 0.6)); within(g, inside, new Rectangle2D.Double(0, 66, 100, 7));
            g.setColor(Color.WHITE); within(g, inside, new Rectangle2D.Double(0, 73, 100, 7));
            g.setColor(new Color(0x1C2416)); within(g, inside, new Rectangle2D.Double(0, 80, 100, 20));
        }
    },
    /** JR九州です。 */
    KYUSHU(0x2D5CC0) {
        @Override void draw(Graphics2D g, Color color, double line) {
            panel(g, color);
            both(g, path("M 49 9.5 L 62 9.8 C 72 10.5 76 17 79 25 C 81.5 32 83 37 84 41 C 86.5 49 87.8 53 87.8 60 C 87.8 73 85 81 78.5 89.5 L 49 90.2 Z"), true);
            g.setColor(color); stroke(g, Math.max(1.5, line));
            both(g, path("M 49 12 L 62 12 C 70 12.5 74 18 76.5 24.3 L 74.8 25 C 75 28.5 73.5 30.4 70 30.6 L 49 31 Z"), true);
            both(g, path("M 65.5 40 C 67.5 36 72 34.5 72.3 38 L 71.5 52 C 71 55.8 68 55.8 62 55.8 C 60.8 51 63 45 65.5 40 Z"), true);
            both(g, new Rectangle2D.Double(80.5, 56.2, 8, 2.2), true);
            g.fill(path("M 45.5 36.5 L 50 35 L 54.5 36.5 L 50 38.5 Z"));
            both(g, path("M 76.5 91 L 77 76 C 76 66 64 59 49 59"), false);
            g.draw(new Line2D.Double(50, 59, 50, 90));
            both(g, new Rectangle2D.Double(53.5, 80, 14, 2.6), true);
            g.setColor(Color.WHITE);
            for (double[] lamp : new double[][] {{69.8, 39.8, 1.4}, {68.6, 45.8, 1.8}, {66.8, 52, 2.1}}) both(g, new Ellipse2D.Double(lamp[0] - lamp[2], lamp[1] - lamp[2], lamp[2] * 2, lamp[2] * 2), true);
        }
    },
    /** JR西日本です。白い枠の中を、横から見た車両が左へ走ります。 */
    SANYO(0x1F3F80) {
        @Override void draw(Graphics2D g, Color color, double line) {
            panel(g, color);
            stroke(g, Math.max(2.5, line)); g.draw(new RoundRectangle2D.Double(4, 4, 92, 92, 18, 18));
            g.fill(path("M 8 53.5 C 8.5 47.5 17 45.5 31 43 C 43 40.5 51 36 62 31.2 L 92 31.2 L 92 53.5 Z"));
            g.fill(path("M 31.5 40 C 36 35 44 31 57 31 C 48 36 42 38.5 31.5 40 Z"));
            g.fill(new Rectangle2D.Double(5, 65, 87, 4.6));
            g.setColor(mix(color, Color.WHITE, 0.65)); g.fill(path("M 8.5 56 L 92 56 L 92 62.2 L 21 62.2 C 13 61.5 10 59.5 8.5 56 Z"));
            g.setColor(color);
            for (int i = 0; i < 3; i++) g.fill(new RoundRectangle2D.Double(63.4 + i * 10, 39.8, 6, 6.4, 2, 2));
        }
    };

    /** 路線名に含まれる名前と図記号です。図記号のない路線は、同じ会社の近い路線のものを使います。上から順に見ます。 */
    private static final Object[][] NAMES = {
        {"東海道", TOKAIDO}, {"中央", TOKAIDO}, {"北海道", HOKKAIDO}, {"九州", KYUSHU}, {"山陽", SANYO},
        {"東北", TOHOKU}, {"上越", TOHOKU}, {"北陸", TOHOKU}, {"山形", TOHOKU}, {"秋田", TOHOKU}};
    /** 図記号の地の色です。 */
    final int color;
    ShinkansenBadge(int color) { this.color = color; }

    /** 路線名から図記号を選びます。どの新幹線か分からなければnullです。 */
    static ShinkansenBadge find(String name) {
        for (Object[] each : NAMES) if (name.contains((String) each[0])) return (ShinkansenBadge) each[1];
        return null;
    }
    /** lineは、小さく描いても消えず、形もつぶさない線の太さです。 */
    abstract void draw(Graphics2D g, Color color, double line);
    /** 一辺がsizeピクセルの大きさで描きます。 */
    void draw(Graphics2D g, int rgb, int size) {
        AffineTransform before = g.getTransform();
        g.scale(size / 100.0, size / 100.0);
        draw(g, new Color(rgb), Math.min(2.8, 75.0 / size));
        g.setTransform(before);
    }

    /** 角の丸い地を塗り、続けて白で描けるようにします。 */
    private static void panel(Graphics2D g, Color color) {
        g.setColor(color); g.fill(new RoundRectangle2D.Double(0, 0, 100, 100, 20, 20)); g.setColor(Color.WHITE);
    }
    private static void stroke(Graphics2D g, double width) { g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)); }
    /** 右半分の形を、左右の両方に描きます。中央に継ぎ目が出ないよう、形は中央を少し越えて重ねます。 */
    private static void both(Graphics2D g, Shape right, boolean fill) {
        Shape left = new AffineTransform(-1, 0, 0, 1, 100, 0).createTransformedShape(right);
        if (fill) { g.fill(right); g.fill(left); } else { g.draw(right); g.draw(left); }
    }
    private static void within(Graphics2D g, Area inside, Shape shape) { Area area = new Area(shape); area.intersect(inside); g.fill(area); }
    private static Color mix(Color a, Color b, double part) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * part), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * part), (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * part));
    }
    /** M(移動)・L(直線)・C(曲線)・Z(閉じる)と、空白で区切った数で書いた形です。 */
    private static Path2D path(String text) {
        Path2D path = new Path2D.Double();
        String[] parts = text.split(" ");
        for (int i = 0; i < parts.length;) {
            char kind = parts[i++].charAt(0);
            double[] at = new double[kind == 'C' ? 6 : kind == 'Z' ? 0 : 2];
            for (int k = 0; k < at.length; k++) at[k] = Double.parseDouble(parts[i++]);
            if (kind == 'M') path.moveTo(at[0], at[1]);
            else if (kind == 'L') path.lineTo(at[0], at[1]);
            else if (kind == 'C') path.curveTo(at[0], at[1], at[2], at[3], at[4], at[5]);
            else path.closePath();
        }
        return path;
    }
}
