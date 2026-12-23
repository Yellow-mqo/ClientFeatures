package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/**
 * 駅名と路線名を、互いに重ならず、線にもなるべく重ならない位置へ置きます。
 * 座標は画面のピクセル単位です。大切なものから順に、近い8方向、次に離れた8方向を試し、空きがなければ隠します。
 */
final class LabelLayout {
    static final class Label {
        final double x, y, width, height, gap;
        final int priority;
        /** 左上の、基準の点からのずれです。 */
        double dx, dy;
        boolean visible;
        /** 離して置いたため、引き出し線を描くかどうかです。 */
        boolean leader;
        /** ほかの名前との間に空ける幅と、試す距離の数です。 */
        double padX, padY;
        /** 基準の点を中心にした、細長い印の横と縦の長さの半分です。 */
        double halfX, halfY;
        /** 置いた向きです。 */
        int sideX, sideY;
        int distances = DISTANCES.length;
        /** 自分より優先度の低い駅の印には、重ねて置いてよいかどうかです。 */
        boolean overMarks;
        Label(double x, double y, double width, double height, double gap, int priority) {
            this.x = x; this.y = y; this.width = width; this.height = height; this.gap = gap; this.priority = priority;
        }
    }
    private static final int CELL = 4, AREA = 96;
    // 右・左・下・上・斜めの順に優先します。
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, -1}, {1, 1}, {-1, -1}, {-1, 1}};
    private static final double[] DISTANCES = {0, 0.8, 1.8, 3.2};

    private final Set<Long> lines = new HashSet<Long>();
    private final Map<Long, List<double[]>> placed = new HashMap<Long, List<double[]>>();
    private final Set<Long> near = new HashSet<Long>();
    private final List<double[]> shown = new ArrayList<double[]>();

    LabelLayout(List<Label> labels) {
        // 線の位置は、名前を置く可能性のある場所だけ記録します。
        for (Label label : labels) for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) near.add(key(label.x + x * AREA * 2, label.y + y * AREA * 2, AREA * 2));
    }
    private static long key(double x, double y, int size) { return RouteLayout.mix((long) Math.floor(x / size) << 32 | (long) Math.floor(y / size) & 0xffffffffL); }

    void addLine(double x0, double y0, double x1, double y1) {
        if (!near.contains(key(x0, y0, AREA * 2)) && !near.contains(key(x1, y1, AREA * 2))) return;
        int steps = (int) Math.min(4096, Math.ceil(RouteLayout.length(x1 - x0, y1 - y0) / CELL));
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            lines.add(key(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, CELL));
        }
    }
    void place(List<Label> labels) {
        List<Label> order = new ArrayList<Label>(labels);
        order.sort(Comparator.comparingInt(label -> -label.priority));
        // 駅の印の上にはどの名前も置きません。
        for (Label label : order) occupy(label.x - label.halfX - label.gap * 0.7, label.y - label.halfY - label.gap * 0.7, label.x + label.halfX + label.gap * 0.7, label.y + label.halfY + label.gap * 0.7, label.priority);
        for (Label label : order) {
            double best = Double.MAX_VALUE;
            for (int d = 0; d < label.distances; d++) for (int s = 0; s < SIDES.length; s++) {
                double base = d * 5 + s * 0.4;
                if (base >= best) continue;
                int sx = SIDES[s][0], sy = SIDES[s][1];
                double reach = label.gap + label.height * DISTANCES[d], reachX = reach + label.halfX, reachY = reach + label.halfY;
                double dx = sx == 0 ? -label.width / 2 : sx > 0 ? reachX : -reachX - label.width;
                double dy = sy == 0 ? -label.height / 2 : sy > 0 ? reachY : -reachY - label.height;
                // 斜めは角が基準の点を向くため、その分だけ近づけます。
                if (sx != 0 && sy != 0) { dx -= sx * label.gap * 0.25; dy -= sy * label.gap * 0.25; }
                double x = label.x + dx, y = label.y + dy;
                if (occupied(x, y, x + label.width, y + label.height, label.overMarks ? label.priority : Integer.MIN_VALUE)
                    || label.padX > 0 && near(x - label.padX, y - label.padY, x + label.width + label.padX, y + label.height + label.padY)) continue;
                double score = base + crossed(x, y, label) * 1.5;
                if (score < best) { best = score; label.dx = dx; label.dy = dy; label.sideX = sx; label.sideY = sy; label.visible = true; label.leader = d > 1; }
            }
            if (!label.visible) continue;
            double[] box = {label.x + label.dx, label.y + label.dy, label.x + label.dx + label.width, label.y + label.dy + label.height};
            occupy(box[0], box[1], box[2], box[3], Integer.MAX_VALUE); shown.add(box);
        }
    }
    /** すでに置いた名前が、余白まで含めた範囲にあるかどうかです。駅の印には余白を空けません。 */
    private boolean near(double x0, double y0, double x1, double y1) {
        for (double[] box : shown) if (x0 < box[2] && box[0] < x1 && y0 < box[3] && box[1] < y1) return true;
        return false;
    }
    private int crossed(double x, double y, Label label) {
        int count = 0;
        for (double cx = x; cx < x + label.width; cx += CELL) for (double cy = y; cy < y + label.height; cy += CELL) if (lines.contains(key(cx, cy, CELL))) count++;
        return count;
    }
    private void occupy(double x0, double y0, double x1, double y1, int priority) {
        double[] box = {x0, y0, x1, y1, priority};
        for (int x = (int) Math.floor(x0 / AREA); x <= Math.floor(x1 / AREA); x++) for (int y = (int) Math.floor(y0 / AREA); y <= Math.floor(y1 / AREA); y++) {
            long key = RouteLayout.mix((long) x << 32 | y & 0xffffffffL);
            List<double[]> list = placed.get(key);
            if (list == null) placed.put(key, list = new ArrayList<double[]>());
            list.add(box);
        }
    }
    private boolean occupied(double x0, double y0, double x1, double y1, int priority) {
        for (int x = (int) Math.floor(x0 / AREA); x <= Math.floor(x1 / AREA); x++) for (int y = (int) Math.floor(y0 / AREA); y <= Math.floor(y1 / AREA); y++) {
            List<double[]> list = placed.get(RouteLayout.mix((long) x << 32 | y & 0xffffffffL));
            if (list != null) for (double[] box : list) if (box[4] >= priority && x0 < box[2] && box[0] < x1 && y0 < box[3] && box[1] < y1) return true;
        }
        return false;
    }
}
