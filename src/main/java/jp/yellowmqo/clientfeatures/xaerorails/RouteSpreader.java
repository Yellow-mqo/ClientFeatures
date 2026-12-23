package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/**
 * 並走して重なる路線を、重なる分だけ横へ逃がします。
 * どちら側に並べるかは実際の位置だけで決め、線の幅(縮尺)では変えません。縮尺で変わるのは離す量だけです。
 * 各路線は自分の位置を保つため、離れていく路線は自然に元の位置へ戻り、ほかの路線へ引き寄せられて曲がることはありません。
 */
final class RouteSpreader {
    /** 実際の距離がNEARまでの路線は線の幅だけ離し、FARまでの間で離す量を減らします。縮小したときに、別の場所を通る路線まで押しのけないためです。 */
    private static final double NEAR = 40, FAR = 160;
    /** 線の幅の何倍より短い並走を、交差や分岐とみなして動かさないかです。 */
    private static final double MIN_RUN = 8;
    /** 並べる側を決めるときの点の間隔(STEPの何倍か)、離れているとみなす距離、側の入れ替わりを認める一番短い区間です。 */
    private static final int SIDE_STRIDE = 5;
    private static final double SIDE_CLEAR = 2, SIDE_ZONE = 60;

    /** 1本の線を間引いた点です。 */
    private static final class Track {
        RouteLayout.Line line;
        int group, count;
        int[] points;
        double[] x, z, dx, dz;
        /** 線を描く点かどうかです。描かない点は、ほかの路線を押しのけません。 */
        boolean[] drawn;
        /** 点ごとの、並走する路線の番号・その路線の点・右向きを正とした横の距離・並べる側です。側が0なら動かしません。 */
        int[][] lines, at;
        float[][] side;
        byte[][] order;
        int find(int sample, int other) {
            int[] list = lines[sample];
            for (int i = 0; i < list.length; i++) if (list[i] == other) return i;
            return -1;
        }
    }
    private final Track[] tracks;
    private final double width, step, reach;
    /** 並べる側を決めたものです。これ自身が側を決めるときはnullです。 */
    private final RouteSpreader sides;

    private RouteSpreader(List<RouteLayout.Line> lines, List<Integer> groups, double width, double reach, int stride, boolean unbuilt, RouteSpreader sides) {
        this.width = width; this.reach = reach; this.sides = sides;
        step = stride * RouteLayout.STEP;
        tracks = new Track[lines.size()];
        for (int id = 0; id < tracks.length; id++) tracks[id] = track(lines.get(id), groups.get(id), stride, unbuilt);
    }
    /** 番号が-1の路線は動かしません。 */
    static void spread(List<RouteLayout.Line> lines, List<Integer> groups, double width, boolean unbuilt) {
        // 描かない線も含めて決めると、線の表示を切り替えても側が変わりません。
        RouteSpreader sides = new RouteSpreader(lines, groups, FAR, FAR, SIDE_STRIDE, true, null);
        sides.search();
        for (int id = 0; id < sides.tracks.length; id++) sides.decide(id);
        RouteSpreader spreader = new RouteSpreader(lines, groups, width, Math.max(8, Math.min(width * 4, FAR)), Math.max(1, Math.min(5, (int) (width / 4 / RouteLayout.STEP))), unbuilt, sides);
        spreader.search();
        for (int id = 0; id < spreader.tracks.length; id++) spreader.decide(id);
        for (int id = 0; id < spreader.tracks.length; id++) spreader.mirror(id);
        for (Track track : spreader.tracks) if (track.group >= 0) spreader.move(track);
        spreader.join();
    }
    private static Track track(RouteLayout.Line line, int group, int stride, boolean unbuilt) {
        Track result = new Track();
        int last = line.x.length - 1, count = result.count = (last + stride - 1) / stride + 1;
        result.line = line; result.group = group;
        result.points = new int[count]; result.x = new double[count]; result.z = new double[count]; result.dx = new double[count]; result.dz = new double[count]; result.drawn = new boolean[count];
        for (int i = 0; i < count; i++) { int p = result.points[i] = Math.min(last, i * stride); result.x[i] = line.x[p]; result.z[i] = line.z[p]; result.drawn[i] = unbuilt || line.built[p] || p > 0 && line.built[p - 1]; }
        for (int i = 0; i < count; i++) {
            int a = Math.max(0, i - 2), b = Math.min(count - 1, i + 2);
            double dx = result.x[b] - result.x[a], dz = result.z[b] - result.z[a], length = Math.max(1e-6, RouteLayout.length(dx, dz));
            result.dx[i] = dx / length; result.dz[i] = dz / length;
        }
        result.lines = new int[count][]; result.at = new int[count][]; result.side = new float[count][]; result.order = new byte[count][];
        return result;
    }
    /** 点ごとに、近くを並走するほかの路線を探します。 */
    private void search() {
        Map<Long, int[]> grid = new HashMap<Long, int[]>();
        for (int id = 0; id < tracks.length; id++) if (tracks[id].group >= 0) for (int i = 0; i < tracks[id].count; i++) if (tracks[id].drawn[i]) {
            long key = RouteLayout.cell(tracks[id].x[i], tracks[id].z[i], reach);
            int[] list = grid.get(key);
            // 先頭は使っている数です。
            if (list == null) grid.put(key, list = new int[9]);
            else if (list[0] + 2 >= list.length) grid.put(key, list = Arrays.copyOf(list, list.length * 2));
            list[list[0] + 1] = id; list[list[0] + 2] = i; list[0] += 2;
        }
        double[] best = new double[tracks.length];
        int[] found = new int[tracks.length], touched = new int[tracks.length];
        Arrays.fill(best, Double.MAX_VALUE);
        for (Track track : tracks) for (int i = 0; i < track.count; i++) {
            int count = 0;
            if (track.group >= 0 && track.drawn[i]) for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
                int[] list = grid.get(RouteLayout.cell(track.x[i] + cx * reach, track.z[i] + cz * reach, reach));
                if (list != null) for (int k = 1; k <= list[0]; k += 2) {
                    Track other = tracks[list[k]];
                    if (other.group == track.group) continue;
                    int at = list[k + 1];
                    double distance = RouteLayout.length(other.x[at] - track.x[i], other.z[at] - track.z[i]);
                    if (distance > reach || distance >= best[list[k]] || Math.abs(other.dx[at] * track.dx[i] + other.dz[at] * track.dz[i]) < 0.9) continue;
                    if (best[list[k]] == Double.MAX_VALUE) touched[count++] = list[k];
                    best[list[k]] = distance; found[list[k]] = at;
                }
            }
            int[] lines = new int[count], ats = new int[count];
            float[] sides = new float[count];
            int used = 0;
            for (int k = 0; k < count; k++) {
                int id = touched[k], at = found[id];
                Track other = tracks[id];
                best[id] = Double.MAX_VALUE;
                double x = other.x[at] - track.x[i], z = other.z[at] - track.z[i], along = x * track.dx[i] + z * track.dz[i];
                // 相手の端より先にある所は、並走とみなしません。
                if (Math.abs(along) > step * 1.5) continue;
                double back = along / (other.dx[at] * track.dx[i] + other.dz[at] * track.dz[i]);
                lines[used] = id; ats[used] = at;
                sides[used++] = (float) ((z - other.dz[at] * back) * track.dx[i] - (x - other.dx[at] * back) * track.dz[i]);
            }
            track.lines[i] = Arrays.copyOf(lines, used); track.at[i] = Arrays.copyOf(ats, used); track.side[i] = Arrays.copyOf(sides, used); track.order[i] = new byte[used];
        }
    }
    /** 番号の大きい路線を、この路線のどちら側に並べるかを、並走する区間ごとに決めます。 */
    private void decide(int id) {
        Track track = tracks[id];
        Map<Integer, int[]> open = new HashMap<Integer, int[]>();
        for (int i = 0; i <= track.count; i++) {
            if (i < track.count) for (int other : track.lines[i]) if (other > id) {
                int[] run = open.get(other);
                if (run == null) open.put(other, new int[] {i, i}); else run[1] = i;
            }
            for (Iterator<Map.Entry<Integer, int[]>> iterator = open.entrySet().iterator(); iterator.hasNext();) {
                Map.Entry<Integer, int[]> entry = iterator.next();
                if (i < track.count && i - entry.getValue()[1] <= 3) continue;
                if (sides == null) side(track, entry.getKey(), entry.getValue()[0], entry.getValue()[1]);
                else run(track, id, entry.getKey(), entry.getValue()[0], entry.getValue()[1]);
                iterator.remove();
            }
        }
    }
    /** 短すぎる並走を除き、決めてある側を写します。 */
    private void run(Track track, int id, int other, int from, int to) {
        int close = 0, last = -1;
        double limit = Math.min(width, FAR);
        for (int i = from; i <= to; i++) {
            int at = track.find(i, other);
            if (at >= 0) last = i;
            if (Math.abs(track.side[last][track.find(last, other)]) < limit) close++;
        }
        if (close * step < Math.max(36, Math.min(1500, width * MIN_RUN))) return;
        for (int i = from; i <= to; i++) {
            int at = track.find(i, other);
            if (at >= 0) track.order[i][at] = (byte) sides.order(id, sides.near(id, track.points[i]), other, sides.near(other, tracks[other].points[track.at[i][at]]));
        }
    }
    private int near(int id, int point) { return Math.min(tracks[id].count - 1, (point + SIDE_STRIDE / 2) / SIDE_STRIDE); }
    private void side(Track track, int other, int from, int to) {
        int count = to - from + 1;
        float[] side = new float[count];
        for (int i = 0; i < count; i++) {
            int at = track.find(from + i, other);
            side[i] = at < 0 ? side[i - 1] : track.side[from + i][at];
        }
        // はっきり離れている所で側を決め、重なっている所は長く続く方の側に合わせます。短い入れ替わりは無視します。
        double clear = SIDE_CLEAR;
        List<int[]> zones = new ArrayList<int[]>();
        for (int i = 0; i < count;) {
            int sign = side[i] > clear ? 1 : side[i] < -clear ? -1 : 0, end = i + 1;
            while (end < count && sign == (side[end] > clear ? 1 : side[end] < -clear ? -1 : 0)) end++;
            if (sign != 0 && (end - i) * step >= SIDE_ZONE) {
                int[] last = zones.isEmpty() ? null : zones.get(zones.size() - 1);
                if (last != null && last[2] == sign) last[1] = end; else zones.add(new int[] {i, end, sign});
            }
            i = end;
        }
        byte[] order = new byte[count];
        if (zones.isEmpty()) {
            int middle = (from + to) / 2;
            Arrays.fill(order, (byte) (track.dx[middle] + track.dz[middle] * 0.5 >= 0 ? 1 : -1));
        } else for (int i = 0; i < zones.size(); i++) {
            int[] zone = zones.get(i), before = i == 0 ? null : zones.get(i - 1), after = i == zones.size() - 1 ? null : zones.get(i + 1);
            int start = before == null ? 0 : longer(before, zone) ? zone[0] : before[1], end = after == null ? count : longer(zone, after) ? after[0] : zone[1];
            Arrays.fill(order, start, end, (byte) zone[2]);
        }
        for (int i = 0; i < count; i++) {
            int at = track.find(from + i, other);
            if (at >= 0) track.order[from + i][at] = order[i];
        }
    }
    private static boolean longer(int[] a, int[] b) { return a[1] - a[0] >= b[1] - b[0]; }
    /** 番号の小さい路線で決めた側を、相手から見た側に直して写します。 */
    private void mirror(int id) {
        Track track = tracks[id];
        for (int i = 0; i < track.count; i++) for (int k = 0; k < track.lines[i].length; k++) if (track.lines[i][k] < id) track.order[i][k] = (byte) order(id, i, track.lines[i][k], track.at[i][k]);
    }
    /** 1つ目の路線から見て、2つ目の路線を並べる側です。決めていなければ0です。 */
    private int order(int a, int i, int b, int k) {
        boolean swap = b < a;
        Track track = tracks[swap ? b : a], other = tracks[swap ? a : b];
        int sample = swap ? k : i, opposite = swap ? i : k;
        for (int shift = 0; shift <= 4; shift++) {
            int at = sample + (shift % 2 == 0 ? shift / 2 : -(shift + 1) / 2);
            if (at < 0 || at >= track.count) continue;
            int found = track.find(at, swap ? a : b);
            if (found < 0) continue;
            int order = track.order[at][found];
            return !swap ? order : track.dx[sample] * other.dx[opposite] + track.dz[sample] * other.dz[opposite] > 0 ? -order : order;
        }
        return 0;
    }
    private double gap(double distance) { return distance <= NEAR ? width : width * Math.max(0, 1 - (distance - NEAR) / (FAR - NEAR)); }

    /** 点ごとに、並走する路線との間隔が線の幅以上になる、一番小さいずれを求めてならします。 */
    private void move(Track track) {
        double[] offsets = new double[track.count];
        boolean moved = false;
        for (int i = 0; i < track.count; i++) { offsets[i] = offset(track, i); moved |= offsets[i] != 0; }
        if (!moved) return;
        RouteLayout.Line line = track.line;
        boolean loop = line.route.loop && line.list == line.route.stops && track.count > 8
            && RouteLayout.length(track.x[0] - track.x[track.count - 1], track.z[0] - track.z[track.count - 1]) < RouteLayout.STEP * 2;
        int window = (int) Math.max(1, Math.min(track.count / 2, Math.round(Math.min(width * 2, 600) / step)));
        double[] x = new double[track.count], z = new double[track.count];
        for (int i = 0; i < track.count; i++) { x[i] = -track.dz[i]; z[i] = track.dx[i]; }
        for (int pass = 0; pass < 2; pass++) { offsets = smooth(offsets, window, loop); x = smooth(x, Math.max(1, window / 2), loop); z = smooth(z, Math.max(1, window / 2), loop); }
        for (int i = 0; i < track.count; i++) {
            double length = Math.max(1e-6, RouteLayout.length(x[i], z[i]));
            x[i] *= offsets[i] / length / width; z[i] *= offsets[i] / length / width;
        }
        for (int i = 1; i < track.count; i++) for (int from = track.points[i - 1], to = track.points[i], p = from; p <= to; p++) {
            double t = to == from ? 1 : (double) (p - from) / (to - from);
            line.ox[p] = (float) (x[i - 1] + (x[i] - x[i - 1]) * t); line.oz[p] = (float) (z[i - 1] + (z[i] - z[i - 1]) * t);
        }
    }
    private static double[] smooth(double[] values, int window, boolean loop) {
        int count = values.length, period = count - 1;
        double[] result = new double[count];
        double sum = 0;
        for (int k = -window; k <= window; k++) sum += values[index(k, period, loop)];
        for (int i = 0; i < count; i++) {
            result[i] = sum / (window * 2 + 1);
            sum += values[index(i + window + 1, period, loop)] - values[index(i - window, period, loop)];
        }
        return result;
    }
    private static int index(int i, int period, boolean loop) { return loop ? Math.floorMod(i, period) : Math.max(0, Math.min(period, i)); }

    private double offset(Track track, int i) {
        int count = 1;
        for (byte order : track.order[i]) if (order != 0) count++;
        if (count == 1) return 0;
        // 0番はこの路線です。
        int[] lines = new int[count], at = new int[count], rank = new int[count];
        double[] side = new double[count];
        int[][] orders = new int[count][count];
        at[0] = i;
        for (int k = 0, used = 1; k < track.order[i].length; k++) if (track.order[i][k] != 0) {
            lines[used] = track.lines[i][k]; at[used] = track.at[i][k]; side[used] = track.side[i][k];
            orders[0][used] = track.order[i][k]; orders[used++][0] = -track.order[i][k];
        }
        boolean[][] ignored = new boolean[count][count];
        for (int a = 1; a < count; a++) for (int b = a + 1; b < count; b++) {
            Track first = tracks[lines[a]];
            int order = first.group == tracks[lines[b]].group ? 0 : order(lines[a], at[a], lines[b], at[b]);
            if (first.dx[at[a]] * track.dx[i] + first.dz[at[a]] * track.dz[i] < 0) order = -order;
            ignored[a][b] = ignored[b][a] = order == 0;
            if (order == 0) order = side[b] >= side[a] ? 1 : -1;
            orders[a][b] = order; orders[b][a] = -order;
        }
        Integer[] sorted = new Integer[count];
        for (int a = 0; a < count; a++) { sorted[a] = a; for (int b = 0; b < count; b++) rank[a] -= orders[a][b]; }
        Arrays.sort(sorted, (a, b) -> rank[a] != rank[b] ? Integer.compare(rank[a], rank[b]) : side[a] != side[b] ? Double.compare(side[a], side[b]) : Integer.compare(a, b));
        // 間隔を引いた値を単調にすると、動かす量の2乗の和が一番小さくなります。
        double[] sum = new double[count];
        int[] size = new int[count];
        double passed = 0, own = 0;
        int blocks = 0, mine = 0;
        for (int k = 0; k < count; k++) {
            int each = sorted[k];
            if (k > 0 && !ignored[sorted[k - 1]][each]) passed += gap(Math.abs(side[each] - side[sorted[k - 1]]));
            if (each == 0) { own = passed; mine = k; }
            sum[blocks] = side[each] - passed; size[blocks++] = 1;
            while (blocks > 1 && sum[blocks - 2] / size[blocks - 2] > sum[blocks - 1] / size[blocks - 1]) { blocks--; sum[blocks - 1] += sum[blocks]; size[blocks - 1] += size[blocks]; }
        }
        for (int block = 0, start = 0; block < blocks; start += size[block++]) if (mine < start + size[block]) {
            double value = sum[block] / size[block] + own;
            return Math.abs(value) < 1e-6 ? 0 : value;
        }
        return 0;
    }
    /** 分岐の端と、駅のない合流点で終わる端を、相手の線を動かした後の位置へ合わせます。 */
    private void join() {
        for (int id = 0; id < tracks.length; id++) {
            RouteLayout.Line line = tracks[id].line;
            boolean branch = line.list != line.route.stops;
            for (int end = 0; end < 2; end++) {
                int point = end == 0 ? 0 : line.x.length - 1, target = end == 0 ? line.joinStart : line.joinEnd;
                RouteLayout.Line main = null;
                if (branch) {
                    if (target < 0) continue;
                    for (Track other : tracks) if (other.line.route == line.route && other.line.list == line.route.stops) main = other.line;
                } else {
                    Route.Stop stop = line.list.isEmpty() ? null : line.list.get(end == 0 ? 0 : line.list.size() - 1);
                    if (stop == null || !stop.via || line.route.loop || tracks[id].group < 0) continue;
                    double best = 16;
                    for (Track other : tracks) if (other.group >= 0 && other.group != tracks[id].group) for (int i = 0; i < other.count; i++) {
                        double distance = RouteLayout.length(other.x[i] - line.x[point], other.z[i] - line.z[point]);
                        if (distance < best) { best = distance; main = other.line; target = other.points[i]; }
                    }
                }
                if (main == null) continue;
                int reach = (int) Math.max(1, Math.min(line.x.length - 1, Math.min(width * 4, 1200) / RouteLayout.STEP));
                double ox = main.ox[target] - line.ox[point], oz = main.oz[target] - line.oz[point], x = main.x[target] - line.x[point], z = main.z[target] - line.z[point];
                // 元の線は共有しているため、動かすときは写しを使います。
                if (x != 0 || z != 0) { line.x = line.x.clone(); line.z = line.z.clone(); line.x[point] += x; line.z[point] += z; }
                for (int k = 0; k <= reach; k++) {
                    int p = end == 0 ? k : point - k;
                    double t = (double) k / reach, weight = 1 - t * t * (3 - 2 * t);
                    line.ox[p] += (float) (ox * weight); line.oz[p] += (float) (oz * weight);
                }
            }
        }
    }
}
