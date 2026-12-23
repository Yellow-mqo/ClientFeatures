package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.gui.Gui;

/**
 * 路線の駅の一覧の並びです。上下線分離の反対の線路にある駅は、路線の同じ駅の行にまとめ、反対の線路にだけある駅は途中の行にします。
 * 一覧の左には路線の線を描き、線路が分かれる区間では2本にして、その駅を通らない側を点線にします。
 */
final class StationRows {
    /** 2本目の線を、1本目の線から離す幅です。 */
    static final int APART = 7;
    /** 名前のない駅どうしを、同じ駅とみなす距離(ブロック)です。 */
    private static final double NAMELESS = 48;
    private static final int NONE = Integer.MIN_VALUE;

    static final class Row {
        /** 路線がたどる線路の駅か経由点と、反対の線路の駅です。通らない側はnullです。 */
        final Route.Stop main;
        Route.Stop other;
        /** 駅の並びの上の位置です。 */
        final double at;
        /** 両方の線路にある同じ駅の行です。まとめていれば自分自身、分割していればもう片方の行、片方だけの駅ならnullです。 */
        Row pair;
        Row(Route.Stop main, Route.Stop other, double at) { this.main = main; this.other = other; this.at = at; }
        Route.Stop stop() { return main != null ? main : other; }
        List<Route.Stop> stops() {
            List<Route.Stop> result = new ArrayList<Route.Stop>();
            if (main != null) result.add(main);
            if (other != null) result.add(other);
            return result;
        }
    }
    final List<Row> rows = new ArrayList<Row>();
    /** 線路が2本に分かれている範囲(始めと終わりの、駅の並びの上の位置)です。 */
    final List<double[]> forks = new ArrayList<double[]>();
    private final Route route;

    StationRows(Route route) {
        this.route = route;
        for (int i = 0; i < route.stops.size(); i++) rows.add(new Row(route.stops.get(i), null, i));
        int last = route.stops.size() - 1;
        if (last < 1) return;
        List<Row> added = new ArrayList<Row>();
        for (int s = 0; s < route.spans.size(); s++) if (route.spans.get(s).lane == Route.Lane.SPLIT) for (Route.Part track : route.spans.get(s).tracks) {
            if (track.points.size() < 2) continue;
            double a = route.progress(track.points.get(0)), b = route.progress(track.points.get(track.points.size() - 1));
            double from = Math.max(route.end(s - 1), Math.min(a, b)), to = Math.min(route.end(s), Math.max(a, b));
            if (to <= from) continue;
            forks.add(new double[] {from, to});
            for (Route.Stop stop : track.points) if (!stop.via) {
                if (known(stop, added)) continue;
                Row same = null;
                for (Row row : rows) if (row.other == null && same(row.main, stop) && (same == null || distance(row.main, stop) < distance(same.main, stop))) same = row;
                if (same != null) { same.other = stop; same.pair = same; }
                else added.add(new Row(null, stop, Math.max(1e-6, Math.min(last - 1e-6, Math.max(from, Math.min(to, route.progress(stop)))))));
            }
        }
        // 分割した駅は、もう片方の行から元に戻せるようにします。
        for (Row row : added) if (row.other.split) {
            for (Row each : rows) if (each.other == null && each.pair == null && near(each.main, row.other) && (row.pair == null || distance(each.main, row.other) < distance(row.pair.main, row.other))) row.pair = each;
            if (row.pair != null) row.pair.pair = row;
        }
        rows.addAll(added);
        Collections.sort(rows, Comparator.comparingDouble(row -> row.at));
    }
    /** 経由点を除いた、駅だけの一覧です。経由点は線路の通り道だけを決めるもので、駅ではありません。 */
    static StationRows stations(Route route) {
        StationRows result = new StationRows(route);
        result.rows.removeIf(row -> row.stop().via);
        return result;
    }
    /** 区間を分けたときに写した線路の同じ駅を、2度並べません。 */
    private boolean known(Route.Stop stop, List<Row> added) {
        for (List<Row> list : java.util.Arrays.asList(rows, added)) for (Row row : list) if (row.other != null && row.other.x == stop.x && row.other.z == stop.z) return true;
        return false;
    }
    private static double distance(Route.Stop a, Route.Stop b) { return RouteLayout.length(a.x - b.x, a.z - b.z); }
    private static boolean same(Route.Stop main, Route.Stop other) { return !other.split && near(main, other); }
    private static boolean near(Route.Stop main, Route.Stop other) {
        return main != null && !main.via && (main.sameStation(other) || main.name.isEmpty() && other.name.isEmpty() && distance(main, other) <= NAMELESS);
    }
    /** 行の駅を、両方の線路から消します。区間を分けたときに写した線路の同じ駅も消します。線路の通り道が変わらないよう、反対の線路では点に戻します。 */
    void remove(int index) {
        Row row = rows.get(index);
        if (row.main != null) route.stops.remove(row.main);
        if (row.other != null) for (Route.Span span : route.spans) for (Route.Part track : span.tracks) for (Route.Stop point : track.points)
            if (point.x == row.other.x && point.z == row.other.z) { point.via = true; point.split = false; point.name = point.kana = point.roman = ""; point.y = null; }
    }
    /** 両方の線路にある同じ駅を、別々の2つの駅に分けるか、1つの駅に戻します。 */
    void split(int index) {
        Row row = rows.get(index);
        if (row.pair == null) return;
        Route.Stop other = row.other != null ? row.other : row.pair.other;
        boolean value = !other.split;
        for (Route.Span span : route.spans) for (Route.Part track : span.tracks) for (Route.Stop point : track.points) if (!point.via && point.x == other.x && point.z == other.z) point.split = value;
    }
    /** 名前の右に、文字を置き始める位置までの幅です。 */
    int width() { return forks.isEmpty() ? 0 : APART; }

    /** 一覧の左の線と駅の印を描きます。topは行の上端(一覧の外の行も続きの位置)、heightは行の高さ、clipは描く範囲の上下の端です。 */
    void draw(int x, IntUnaryOperator top, IntUnaryOperator height, int clipTop, int clipBottom) {
        if (rows.isEmpty()) return;
        int color = 0xFF000000 | route.rgb(), last = rows.size() - 1;
        IntUnaryOperator center = i -> top.applyAsInt(i) + 10;
        for (int i = 0; i <= last; i++) {
            int from = top.applyAsInt(i) - 1, to = from + height.applyAsInt(i);
            Row row = rows.get(i);
            // 環状でない路線の線は、最初と最後の駅の印の中央で止めます。環状の路線は、上下へ続く線にします。
            line(x + 2, route.loop || i > 0 ? from : center.applyAsInt(i), route.loop || i < last ? to : center.applyAsInt(i), row.main == null, color, clipTop, clipBottom);
        }
        for (double[] fork : forks) {
            int[] start = place(fork[0], center), end = place(fork[1], center);
            // 分かれる所と合わさる所を同じ駅の間に描くときは、その間いっぱいに広げます。
            int y1 = start[1] == NONE ? start[0] : Math.min(start[2] - 4 - APART, Math.max(start[1] + 4, start[0]));
            int y2 = end[1] == NONE ? end[0] : Math.max(end[1] + 4 + APART, Math.min(end[2] - 4, end[0]));
            if (start[1] != NONE && start[1] == end[1] && start[2] == end[2]) { y1 = start[1] + 4; y2 = end[2] - 4; }
            int from = start[1] == NONE ? y1 : y1 + APART, to = end[1] == NONE ? y2 : y2 - APART;
            for (int k = 0; k < APART; k++) {
                if (start[1] != NONE) rect(x + 2 + k, y1 + k, x + 5 + k, y1 + k + 2, color, clipTop, clipBottom);
                if (end[1] != NONE) rect(x + 2 + k, y2 - k - 2, x + 5 + k, y2 - k, color, clipTop, clipBottom);
            }
            for (int i = 0; i <= last; i++) {
                int a = Math.max(from, top.applyAsInt(i) - 1), b = Math.min(to, top.applyAsInt(i) - 1 + height.applyAsInt(i));
                line(x + 2 + APART, a, b, rows.get(i).other == null && !rows.get(i).main.via, color, clipTop, clipBottom);
            }
            if (start[1] == NONE) rect(x + 2, y1 - 1, x + 5 + APART, y1 + 2, color, clipTop, clipBottom);
            if (end[1] == NONE) rect(x + 2, y2 - 1, x + 5 + APART, y2 + 2, color, clipTop, clipBottom);
        }
        for (int i = 0; i <= last; i++) {
            Row row = rows.get(i);
            if (row.stop().via) continue;
            int y = center.applyAsInt(i);
            rect(x + (row.main == null ? APART : 0), y - 3, x + 7 + (row.other == null ? 0 : APART), y + 4, 0xFFFFFFFF, clipTop, clipBottom);
        }
    }
    /** 並びの上の位置の、一覧での高さと、前後の行の中央の高さです。行の駅そのものの位置なら、前後はNONEです。 */
    private int[] place(double at, IntUnaryOperator center) {
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.main != null && Math.abs(row.at - at) < 0.02) return new int[] {center.applyAsInt(i), NONE, NONE};
            if (row.at <= at) continue;
            int a = center.applyAsInt(i - 1), b = center.applyAsInt(i);
            double from = rows.get(i - 1).at;
            return new int[] {(int) Math.round(a + (b - a) * (at - from) / (row.at - from)), a, b};
        }
        return new int[] {center.applyAsInt(rows.size() - 1), NONE, NONE};
    }
    /** 縦の線です。通らない駅の段は点線にします。 */
    private static void line(int x, int from, int to, boolean dotted, int color, int clipTop, int clipBottom) {
        if (!dotted) { rect(x, from, x + 3, to, color, clipTop, clipBottom); return; }
        for (int y = from + 1; y < to; y += 4) rect(x, y, x + 3, Math.min(to, y + 2), color, clipTop, clipBottom);
    }
    private static void rect(int left, int top, int right, int bottom, int color, int clipTop, int clipBottom) {
        top = Math.max(top, clipTop); bottom = Math.min(bottom, clipBottom);
        if (top < bottom) Gui.drawRect(left, top, right, bottom, color);
    }
}
