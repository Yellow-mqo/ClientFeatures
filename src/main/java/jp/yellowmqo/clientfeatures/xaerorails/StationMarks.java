package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/**
 * 乗換駅の印を、線路に直角に並べます。並走する路線でも乗り場の位置は前後にずれているため、そのまま結ぶと印が線路に沿って寝てしまいます。
 * そこで、印を置く位置だけを線に沿ってずらします。テレポートなどに使う乗り場の位置は変えません。
 */
final class StationMarks {
    /** 並走とみなす横の距離、線に沿ってずらす距離、交差する線の交点へ寄せる距離(ブロック)です。 */
    private static final double SIDE = 250, SLIDE = 300, CROSS = 150;
    /** 隣の駅までの距離のうち、ずらしてよい割合です。 */
    private static final double SHARE = 0.4;
    private static final double STEP = RouteLayout.STEP;

    private final RouteLayout.Station station;
    private final int count;
    private final double[] x, z, dx, dz;
    private final int[] low, high, group;

    static void align(RouteLayout.Station station) {
        station.marks = new double[station.points.size()];
        for (int i = 0; i < station.marks.length; i++) station.marks[i] = station.points.get(i);
        if (station.marks.length > 1) new StationMarks(station).align();
    }
    private StationMarks(RouteLayout.Station station) {
        this.station = station; count = station.lines.size();
        x = new double[count]; z = new double[count]; dx = new double[count]; dz = new double[count];
        low = new int[count]; high = new int[count]; group = new int[count];
        for (int i = 0; i < count; i++) {
            RouteLayout.Line line = station.lines.get(i);
            int point = station.points.get(i), last = line.x.length - 1, reach = (int) (SLIDE / STEP);
            group[i] = i; x[i] = line.x[point]; z[i] = line.z[point];
            direction(i, point);
            int before = -1, after = last + 1;
            for (int stop : line.stops) { if (stop < point) before = Math.max(before, stop); if (stop > point) after = Math.min(after, stop); }
            low[i] = Math.max(0, point - Math.min(reach, before < 0 ? point : (int) ((point - before) * SHARE)));
            high[i] = Math.min(last, point + Math.min(reach, after > last ? last - point : (int) ((after - point) * SHARE)));
            if (station.whole != station) clip(i, point);
        }
    }
    /** 描かない区間へ印が出ないよう、ずらせる範囲を線路のある所までにします。 */
    private void clip(int i, int point) {
        boolean[] built = station.lines.get(i).built;
        int from = point, to = point;
        while (from > low[i] && built[from - 1]) from--;
        while (to < high[i] && built[to]) to++;
        low[i] = from; high[i] = to;
    }
    private void direction(int i, int point) {
        RouteLayout.Line line = station.lines.get(i);
        int a = Math.max(0, point - 3), b = Math.min(line.x.length - 1, point + 3);
        // 駅で折り返す路線では、前後を結ぶと向きが決まらないため、駅の手前だけを見ます。
        if (RouteLayout.length(line.x[b] - line.x[a], line.z[b] - line.z[a]) < STEP * (b - a) * 0.5 && a < point) b = point;
        double vx = line.x[b] - line.x[a], vz = line.z[b] - line.z[a], length = Math.max(1e-6, RouteLayout.length(vx, vz));
        dx[i] = vx / length; dz[i] = vz / length;
    }
    private void align() {
        for (int i = 0; i < count; i++) for (int k = 0; k < i; k++) if (group[i] != group[k] && parallel(i, k)
            && Math.abs((x[i] - x[k]) * dz[k] - (z[i] - z[k]) * dx[k]) <= SIDE) {
            int from = group[i], to = group[k];
            for (int j = 0; j < count; j++) if (group[j] == from) group[j] = to;
        }
        Map<Integer, List<Integer>> groups = new LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < count; i++) { List<Integer> list = groups.get(group[i]); if (list == null) groups.put(group[i], list = new ArrayList<Integer>()); list.add(i); }
        for (List<Integer> each : groups.values()) if (each.size() > 1) straighten(each);
        // 1路線だけの印は、交差する路線の印に近ければ、交点へ寄せて1つにします。
        for (List<Integer> each : groups.values()) if (each.size() == 1) for (List<Integer> other : groups.values()) if (other != each && cross(each.get(0), other)) break;
    }
    private boolean parallel(int a, int b) { return Math.abs(dx[a] * dx[b] + dz[a] * dz[b]) > 0.9; }

    /** 並走する路線の印を、線路に直角な1本の直線の上へ揃えます。ずらす距離が小さくなる位置を選びます。 */
    private void straighten(List<Integer> members) {
        int first = members.get(0);
        double tx = dx[first], tz = dz[first], from = -Double.MAX_VALUE, to = Double.MAX_VALUE;
        double[] along = new double[members.size()];
        for (int k = 0; k < along.length; k++) {
            int i = members.get(k);
            along[k] = (x[i] - x[first]) * tx + (z[i] - z[first]) * tz;
            // 駅で折り返す路線では、範囲の両端が同じ側にあるため、途中の点も見ます。
            double least = Double.MAX_VALUE, most = -Double.MAX_VALUE;
            for (int point = low[i]; point <= high[i]; point++) { double at = along(i, point, first); least = Math.min(least, at); most = Math.max(most, at); }
            from = Math.max(from, least); to = Math.min(to, most);
        }
        Arrays.sort(along);
        double wanted = (along[(along.length - 1) / 2] + along[along.length / 2]) / 2;
        if (from <= to) wanted = Math.max(from, Math.min(to, wanted));
        for (int i : members) slide(i, first, wanted);
    }
    private double along(int i, int point, int base) {
        RouteLayout.Line line = station.lines.get(i);
        return (line.x[point] - x[base]) * dx[base] + (line.z[point] - z[base]) * dz[base];
    }
    private void slide(int i, int base, double wanted) {
        int point = station.points.get(i);
        double best = Double.MAX_VALUE;
        for (int k = low[i]; k <= high[i]; k++) {
            double value = along(i, k, base) - wanted, next = k < high[i] ? along(i, k + 1, base) - wanted : value;
            // ちょうど横切る区間があれば、その中の位置を使います。なければ、一番近い点にします。
            boolean crossed = value * next <= 0 && value != next;
            double at = crossed ? k + value / (value - next) : k, score = (crossed ? 0 : 10000 + Math.abs(value) * 100) + Math.abs(at - point);
            if (score < best) { best = score; station.marks[i] = at; }
        }
    }
    private boolean cross(int single, List<Integer> others) {
        double best = Double.MAX_VALUE, mark = 0, opposite = 0;
        int reach = (int) (CROSS / STEP), target = -1;
        RouteLayout.Line line = station.lines.get(single);
        int own = station.points.get(single);
        for (int i : others) {
            if (parallel(single, i)) continue;
            RouteLayout.Line other = station.lines.get(i);
            int point = station.points.get(i);
            // 並べた印は動かさず、1路線だけの印どうしなら両方を交点へ寄せます。
            boolean free = others.size() == 1;
            for (int a = Math.max(low[single], own - reach); a <= Math.min(high[single], own + reach); a++)
                for (int b = free ? Math.max(low[i], point - reach) : 0; b <= (free ? Math.min(high[i], point + reach) : 0); b++) {
                    double px = free ? other.x[b] : station.x(i), pz = free ? other.z[b] : station.z(i), distance = RouteLayout.length(line.x[a] - px, line.z[a] - pz);
                    if (distance > STEP * 1.5) continue;
                    double score = distance + (Math.abs(a - own) + (free ? Math.abs(b - point) : 0)) * 0.1;
                    if (score < best) { best = score; mark = a; opposite = free ? b : station.marks[i]; target = i; }
                }
        }
        if (target < 0) return false;
        station.marks[single] = mark; station.marks[target] = opposite;
        return true;
    }
}
