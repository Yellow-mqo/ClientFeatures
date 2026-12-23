package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/**
 * 記録した線路をつないだ網の上で、路線の通り道を探します。
 * 駅間を1つずつ別々に探すと、駅ごとに違う線路を選び、隣の路線へ移ってしまいます。
 * そのため「今いる線路と進む向き」を駅をまたいで引き継ぎ、路線全体で一番短い1本の経路を選びます。
 * 次の駅へ続かない隣の線路は、この時点で候補から外れます。
 */
final class RouteFinder {
    /** 駅から線路を探す距離と、経由点から探す距離です。経由点は線路の指定なので狭くします。 */
    static final double STATION_RADIUS = 64, VIA_RADIUS = 10;
    /** 複々線やホームの幅として、費用をほとんど付けない横のずれです。 */
    private static final double SIDE_FREE = 20;
    private static final double JOIN = 1.25, JOIN_HEIGHT = 2, GAP = 16, GAP_SIDE = 1.5;
    /** 駅で折り返す費用と、つながっていない線路へ駅で移る費用です(ブロック数に換算)。 */
    private static final double REVERSE_COST = 150, CHANGE_COST = 250, SLACK = 400;
    private static final int CELL = 32, JOINT_CELL = 16;

    /** 2つの駅・経由点の間です。線路がつながらない区間は、両端を結ぶ直線にします。 */
    static final class Segment {
        final boolean built;
        final double[] points;
        Segment(boolean built, double[] points) { this.built = built; this.points = points; }
    }
    private static final class Edge {
        final double[] x, y, z, at;
        Edge(RailLine line, float[] path) {
            int count = path.length / 3;
            x = new double[count]; y = new double[count]; z = new double[count]; at = new double[count];
            for (int i = 0; i < count; i++) {
                x[i] = line.x + path[i * 3]; y[i] = line.y + path[i * 3 + 1]; z[i] = line.z + path[i * 3 + 2];
                if (i > 0) at[i] = at[i - 1] + RouteLayout.length(x[i] - x[i - 1], z[i] - z[i - 1]);
            }
        }
        double length() { return at[at.length - 1]; }
    }
    /** 駅の近くを通る線路と、その線路の上で駅に一番近い位置、その線路を選ぶ費用です。 */
    private static final class Candidate {
        final int edge;
        final double at, cost;
        Candidate(int edge, double at, double cost) { this.edge = edge; this.at = at; this.cost = cost; }
    }
    private static final class Layer {
        Candidate[] candidates;
        Map<Integer, Integer> byEdge = new HashMap<Integer, Integer>();
        // 添字は「候補の番号 * 2 + 向き」です。
        double[] arrive, start;
        int[] arriveFrom, startFrom;
        Map<Integer, Integer> parents;
    }
    private static final int NONE = Integer.MIN_VALUE;
    private final List<Edge> edges = new ArrayList<Edge>();
    private final Map<Long, List<Integer>> cells = new HashMap<Long, List<Integer>>(), joints = new HashMap<Long, List<Integer>>();
    // 向き付きの線路は「線路の番号 * 2 + 向き(0は記録の順、1は逆)」で表します。
    private final int[][] next;
    private final double[][] nextCost;
    /** 見つけた通り道です。線路の記録が変わっても、探した範囲の線路が同じならそのまま使います。 */
    private static final class Found {
        final List<Segment> segments;
        /** 通り道が通り得る範囲(minX, minZ, maxX, maxZ)を、駅の間ごとに並べたものです。 */
        final double[][] areas;
        boolean used = true;
        Found(List<Segment> segments, double[][] areas) { this.segments = segments; this.areas = areas; }
        boolean touches(RailLine line) {
            for (double[] area : areas) if (line.maxX >= area[0] && line.minX <= area[2] && line.maxZ >= area[1] && line.minZ <= area[3]) return true;
            return false;
        }
    }
    private final Map<String, Found> found = new HashMap<String, Found>();
    private final Set<RailLine> lines;
    /** 探し直した回数です。 */
    int searches;

    RouteFinder(List<RailLine> lines) { this(lines, null); }
    /** 前の記録から探し直すときは、変わった線路の近くを通らない路線の通り道をpreviousから引き継ぎます。 */
    RouteFinder(List<RailLine> lines, RouteFinder previous) {
        this.lines = new HashSet<RailLine>(lines);
        if (previous != null) {
            List<RailLine> changed = new ArrayList<RailLine>();
            for (RailLine line : this.lines) if (!previous.lines.contains(line)) changed.add(line);
            for (RailLine line : previous.lines) if (!this.lines.contains(line)) changed.add(line);
            synchronized (previous.found) {
                for (Map.Entry<String, Found> entry : previous.found.entrySet()) {
                    Found old = entry.getValue();
                    boolean keep = old.used;
                    for (int i = 0; keep && i < changed.size(); i++) keep = !old.touches(changed.get(i));
                    if (keep) { Found kept = new Found(old.segments, old.areas); kept.used = false; found.put(entry.getKey(), kept); }
                }
            }
        }
        for (RailLine line : lines) for (float[] path : line.paths) {
            if (path.length < 6) continue;
            Edge edge = new Edge(line, path);
            if (edge.length() < 0.01) continue;
            int id = edges.size(); edges.add(edge);
            Set<Long> touched = new HashSet<Long>();
            for (int i = 1; i < edge.x.length; i++) {
                int steps = (int) Math.ceil((edge.at[i] - edge.at[i - 1]) / (CELL / 2.0));
                for (int step = 0; step <= steps; step++) {
                    double t = steps == 0 ? 0 : (double) step / steps;
                    touched.add(key(edge.x[i - 1] + (edge.x[i] - edge.x[i - 1]) * t, edge.z[i - 1] + (edge.z[i] - edge.z[i - 1]) * t, CELL));
                }
            }
            for (long cell : touched) add(cells, cell, id);
            // 端から線路へ入る向きで登録します。
            add(joints, key(edge.x[0], edge.z[0], JOINT_CELL), id * 2);
            add(joints, key(edge.x[edge.x.length - 1], edge.z[edge.z.length - 1], JOINT_CELL), id * 2 + 1);
        }
        next = new int[edges.size() * 2][]; nextCost = new double[edges.size() * 2][];
    }
    private static void add(Map<Long, List<Integer>> map, long key, int value) {
        List<Integer> list = map.get(key);
        if (list == null) map.put(key, list = new ArrayList<Integer>());
        list.add(value);
    }
    private static long key(double x, double z, int size) { return RouteLayout.mix((long) Math.floor(x / size) << 32 | (long) Math.floor(z / size) & 0xffffffffL); }

    /** 向き付きの線路の端での座標と進む向きです。exitがfalseなら入口、trueなら出口を返します。 */
    private double[] joint(int directed, boolean exit) {
        Edge e = edges.get(directed >> 1);
        boolean last = exit == ((directed & 1) == 0);
        int end = last ? e.x.length - 1 : 0, inner = last ? end - 1 : 1;
        double dx = exit ? e.x[end] - e.x[inner] : e.x[inner] - e.x[end], dz = exit ? e.z[end] - e.z[inner] : e.z[inner] - e.z[end];
        double length = Math.max(1e-6, RouteLayout.length(dx, dz));
        return new double[] {e.x[end], e.y[end], e.z[end], dx / length, dz / length};
    }
    /** 出口につながる線路を調べます。折れ曲がる向きへは進めず、記録が少し抜けている所だけは真っすぐ先へ橋渡しします。 */
    private void connect(int directed) {
        double[] exit = joint(directed, true);
        List<Integer> found = new ArrayList<Integer>();
        List<Double> costs = new ArrayList<Double>();
        for (int pass = 0; pass < 2 && found.isEmpty(); pass++)
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                List<Integer> list = joints.get(key(exit[0] + dx * JOINT_CELL, exit[2] + dz * JOINT_CELL, JOINT_CELL));
                if (list != null) for (int other : list) {
                    if (other >> 1 == directed >> 1) continue;
                    double[] entry = joint(other, false);
                    double x = entry[0] - exit[0], z = entry[2] - exit[2], distance = RouteLayout.length(x, z);
                    if (exit[3] * entry[3] + exit[4] * entry[4] < 0.7 || Math.abs(entry[1] - exit[1]) > JOIN_HEIGHT) continue;
                    if (pass == 0 ? distance > JOIN : distance > GAP || x * exit[3] + z * exit[4] <= 0 || Math.abs(x * exit[4] - z * exit[3]) > GAP_SIDE) continue;
                    found.add(other); costs.add(pass == 0 ? distance : distance * 10);
                }
            }
        next[directed] = new int[found.size()]; nextCost[directed] = new double[found.size()];
        for (int i = 0; i < found.size(); i++) { next[directed][i] = found.get(i); nextCost[directed][i] = costs.get(i); }
    }

    private Candidate[] candidates(Route.Stop stop) {
        double radius = stop.via ? VIA_RADIUS : STATION_RADIUS;
        Set<Integer> near = new HashSet<Integer>();
        int reach = (int) Math.ceil(radius / CELL);
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
            List<Integer> list = cells.get(key(stop.x + dx * CELL, stop.z + dz * CELL, CELL));
            if (list != null) near.addAll(list);
        }
        List<Candidate> result = new ArrayList<Candidate>();
        for (int id : near) {
            Edge e = edges.get(id);
            double best = Double.MAX_VALUE, at = 0, cost = 0;
            for (int i = 1; i < e.x.length; i++) {
                double dx = e.x[i] - e.x[i - 1], dz = e.z[i] - e.z[i - 1], square = dx * dx + dz * dz;
                double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((stop.x - e.x[i - 1]) * dx + (stop.z - e.z[i - 1]) * dz) / square));
                double distance = RouteLayout.length(stop.x - e.x[i - 1] - t * dx, stop.z - e.z[i - 1] - t * dz);
                if (distance < best) {
                    best = distance; at = e.at[i - 1] + (e.at[i] - e.at[i - 1]) * t;
                    if (stop.via) { cost = distance * 4; continue; }
                    // 駅の印はホームや隣の線路の上にあることが多いため、横のずれは軽く見て、隣の線路へ移る理由にしません。
                    // 前後のずれは、駅の手前で折り返さないよう、往復の距離より重くします。
                    double side = square == 0 ? distance : Math.abs((stop.x - e.x[i - 1]) * dz - (stop.z - e.z[i - 1]) * dx) / Math.sqrt(square);
                    cost = Math.sqrt(Math.max(0, distance * distance - side * side)) * 4 + side * 0.1 + Math.max(0, side - SIDE_FREE);
                }
            }
            if (best <= radius) result.add(new Candidate(id, at, cost));
        }
        return result.toArray(new Candidate[0]);
    }

    /** 隣り合う駅・経由点の間を順に返します。環状の路線では、最後から最初へ戻る区間を加えます。 */
    List<Segment> find(List<Route.Stop> stops, boolean loop) {
        List<Route.Stop> order = new ArrayList<Route.Stop>(stops);
        if (loop && stops.size() > 2) order.add(stops.get(0));
        StringBuilder text = new StringBuilder();
        for (Route.Stop stop : order) text.append(stop.x).append(stop.via ? '~' : ' ').append(stop.z).append(';');
        String key = text.toString();
        synchronized (found) {
            Found known = found.get(key);
            if (known == null) { searches++; found.put(key, known = new Found(Collections.unmodifiableList(search(order)), areas(order))); }
            known.used = true;
            return known.segments;
        }
    }
    /**
     * 通り道の途中で線路が分かれるか合流する点(x・z)です。向きを変えずに進める線路が2本以上あり、その先が離れていく所を分岐とします。
     * 同じ場所に重ねて置いた線路は、分岐とみなしません。
     */
    List<double[]> junctions(List<Segment> path) {
        List<double[]> result = new ArrayList<double[]>();
        Set<Integer> known = new HashSet<Integer>();
        synchronized (found) {
            for (Segment segment : path) if (segment.built) for (int i = 2; i < segment.points.length; i += 2) {
                double ax = segment.points[i - 2], az = segment.points[i - 1], dx = segment.points[i] - ax, dz = segment.points[i + 1] - az, square = dx * dx + dz * dz;
                int steps = (int) Math.ceil(Math.sqrt(square) / (JOINT_CELL / 2.0));
                for (int step = 0; step <= steps; step++) for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
                    double t = steps == 0 ? 0 : (double) step / steps;
                    List<Integer> list = joints.get(key(ax + dx * t + cx * JOINT_CELL, az + dz * t + cz * JOINT_CELL, JOINT_CELL));
                    if (list != null) for (int entry : list) {
                        if (known.contains(entry)) continue;
                        double[] end = joint(entry, false);
                        double along = square == 0 ? 0 : Math.max(0, Math.min(1, ((end[0] - ax) * dx + (end[2] - az) * dz) / square));
                        if (RouteLayout.length(ax + dx * along - end[0], az + dz * along - end[2]) > JOIN) continue;
                        known.add(entry);
                        if (!splits(entry ^ 1)) continue;
                        boolean near = false;
                        for (double[] other : result) near |= RouteLayout.length(other[0] - end[0], other[1] - end[2]) <= JOIN;
                        if (!near) result.add(new double[] {end[0], end[2]});
                    }
                }
            }
        }
        return result;
    }
    /** 指定した点の並びのどれかからreachの範囲にある、線路の分岐点(x・z)です。並びの間は、reachより短く空けます。 */
    List<double[]> junctions(double[] x, double[] z, double reach) {
        Set<Long> near = new HashSet<Long>();
        for (int i = 0; i < x.length; i++) for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) near.add(RouteLayout.cell(x[i] + cx * reach, z[i] + cz * reach, reach));
        List<double[]> result = new ArrayList<double[]>();
        synchronized (found) {
            for (List<Integer> list : joints.values()) for (int entry : list) {
                double[] end = joint(entry, false);
                if (!near.contains(RouteLayout.cell(end[0], end[2], reach)) || !splits(entry ^ 1)) continue;
                boolean known = false;
                for (double[] other : result) known |= RouteLayout.length(other[0] - end[0], other[1] - end[2]) <= JOIN;
                if (!known) result.add(new double[] {end[0], end[2]});
            }
        }
        return result;
    }
    /** 分岐かどうかを比べる、出口から先の長さと、その前後の幅です。幅は、継ぎ目のずれで進んだ長さが揃わない分を吸収します。 */
    private static final double AHEAD = 24, AROUND = 2;
    /**
     * 出口の先に、離れていく2本の線路があるかどうかです。記録の抜けを越えてつながる線路は数えません。
     * 線路の間には1ブロックほどの短い線路が挟まることがあるため、続く線路も含めて同じ長さだけ進んだ所の、横の離れ方を比べます。
     */
    private boolean splits(int directed) {
        if (next[directed] == null) connect(directed);
        List<List<double[]>> ways = new ArrayList<List<double[]>>();
        for (int i = 0; i < next[directed].length; i++) if (nextCost[directed][i] <= JOIN) {
            List<double[]> ends = new ArrayList<double[]>();
            ahead(next[directed][i], 0, 0, ends);
            for (List<double[]> other : ways) if (!ends.isEmpty() && !other.isEmpty()) {
                double gap = Double.MAX_VALUE;
                for (double[] a : ends) for (double[] b : other) gap = Math.min(gap, apart(a, b));
                if (gap > 0.5) return true;
            }
            ways.add(ends);
        }
        return false;
    }
    /** AHEADだけ進んだ所の、手前と奥の位置(x・z)を集めます。その手前で途切れる線路は、比べられないので集めません。 */
    private void ahead(int directed, double from, int depth, List<double[]> result) {
        double length = edges.get(directed >> 1).length();
        if (from + length >= AHEAD) {
            double[] a = along(directed, Math.max(0, AHEAD - AROUND - from)), b = along(directed, AHEAD - from), c = along(directed, Math.min(length, AHEAD + AROUND - from));
            result.add(new double[] {a[0], a[1], b[0], b[1], c[0], c[1]});
        } else if (depth < 6) {
            if (next[directed] == null) connect(directed);
            for (int i = 0; i < next[directed].length; i++) if (nextCost[directed][i] <= JOIN) ahead(next[directed][i], from + length, depth + 1, result);
        }
    }
    /** 進んだ所の線路どうしの、横の離れ方です。 */
    private static double apart(double[] a, double[] b) {
        double dx = a[4] - a[0], dz = a[5] - a[1], size = RouteLayout.length(dx, dz), x = b[2] - a[2], z = b[3] - a[3];
        return size == 0 ? RouteLayout.length(x, z) : Math.abs(x * dz - z * dx) / size;
    }
    /** 向き付きの線路を、入口から指定した長さだけ進んだ位置です。 */
    private double[] along(int directed, double length) {
        Edge e = edges.get(directed >> 1);
        double at = (directed & 1) == 0 ? length : e.length() - length;
        int i = 1;
        while (i < e.at.length - 1 && e.at[i] < at) i++;
        double step = e.at[i] - e.at[i - 1], t = step == 0 ? 0 : Math.max(0, Math.min(1, (at - e.at[i - 1]) / step));
        return new double[] {e.x[i - 1] + (e.x[i] - e.x[i - 1]) * t, e.z[i - 1] + (e.z[i] - e.z[i - 1]) * t};
    }
    /** advanceで探す長さの上限(直線距離の3.5倍 + 600)から、通り道が外れ得る距離を決めます。 */
    private static double[][] areas(List<Route.Stop> order) {
        double[][] result = new double[Math.max(0, order.size() - 1)][];
        for (int i = 0; i < result.length; i++) {
            Route.Stop a = order.get(i), b = order.get(i + 1);
            double reach = RouteLayout.length(a.x - b.x, a.z - b.z) * 1.25 + 500;
            result[i] = new double[] {Math.min(a.x, b.x) - reach, Math.min(a.z, b.z) - reach, Math.max(a.x, b.x) + reach, Math.max(a.z, b.z) + reach};
        }
        return result;
    }
    private List<Segment> search(List<Route.Stop> order) {
        List<Segment> result = new ArrayList<Segment>();
        if (order.size() < 2) return result;
        Layer[] layers = new Layer[order.size()];
        for (int i = 0; i < layers.length; i++) {
            layers[i] = new Layer();
            layers[i].candidates = candidates(order.get(i));
            for (int c = 0; c < layers[i].candidates.length; c++) layers[i].byEdge.put(layers[i].candidates[c].edge, c);
        }
        fresh(layers[0]);
        int chain = 0;
        for (int i = 0; i + 1 < layers.length; i++) {
            Route.Stop from = order.get(i), to = order.get(i + 1);
            if (advance(layers[i], layers[i + 1], RouteLayout.length(to.x - from.x, to.z - from.z))) {
                depart(layers[i + 1], to);
            } else {
                // ここで線路が途切れます。手前までを確定し、次の駅から探し直します。
                trace(layers, chain, i, result);
                result.add(new Segment(false, new double[] {from.x, from.z, to.x, to.z}));
                fresh(layers[i + 1]);
                chain = i + 1;
            }
        }
        trace(layers, chain, layers.length - 1, result);
        return result;
    }
    private static void fresh(Layer layer) {
        int size = layer.candidates.length * 2;
        layer.start = new double[size]; layer.startFrom = new int[size];
        Arrays.fill(layer.startFrom, -1);
        for (int i = 0; i < size; i++) layer.start[i] = layer.candidates[i >> 1].cost;
    }
    /** 着いた線路をそのまま進むのが基本です。駅でだけ、折り返しと別の線路への移動を費用付きで許します。 */
    private static void depart(Layer layer, Route.Stop stop) {
        int size = layer.candidates.length * 2, best = 0;
        for (int i = 1; i < size; i++) if (layer.arrive[i] < layer.arrive[best]) best = i;
        layer.start = layer.arrive.clone(); layer.startFrom = new int[size];
        for (int i = 0; i < size; i++) {
            layer.startFrom[i] = i;
            if (stop.via) continue;
            double reverse = layer.arrive[i ^ 1] + REVERSE_COST, change = layer.arrive[best] + CHANGE_COST + layer.candidates[i >> 1].cost;
            if (reverse < layer.start[i]) { layer.start[i] = reverse; layer.startFrom[i] = i ^ 1; }
            if (change < layer.start[i]) { layer.start[i] = change; layer.startFrom[i] = best; }
        }
    }
    private static final class Visit implements Comparable<Visit> {
        final int edge;
        final double cost;
        Visit(int edge, double cost) { this.edge = edge; this.cost = cost; }
        @Override public int compareTo(Visit other) { return Double.compare(cost, other.cost); }
    }
    private boolean advance(Layer from, Layer to, double direct) {
        int size = to.candidates.length * 2;
        to.arrive = new double[size]; to.arriveFrom = new int[size]; to.parents = new HashMap<Integer, Integer>();
        Arrays.fill(to.arrive, Double.POSITIVE_INFINITY); Arrays.fill(to.arriveFrom, NONE);
        if (size == 0 || from.start.length == 0) return false;
        Map<Integer, Double> costs = new HashMap<Integer, Double>();
        PriorityQueue<Visit> queue = new PriorityQueue<Visit>();
        double least = Double.POSITIVE_INFINITY, best = Double.POSITIVE_INFINITY;
        for (int state = 0; state < from.start.length; state++) {
            if (Double.isInfinite(from.start[state])) continue;
            Candidate candidate = from.candidates[state >> 1];
            least = Math.min(least, from.start[state]);
            int directed = candidate.edge * 2 + (state & 1);
            double length = edges.get(candidate.edge).length(), at = (state & 1) == 0 ? candidate.at : length - candidate.at;
            Integer same = to.byEdge.get(candidate.edge);
            if (same != null) {
                Candidate target = to.candidates[same];
                double position = (state & 1) == 0 ? target.at : length - target.at, cost = from.start[state] + position - at + target.cost;
                int index = same * 2 + (state & 1);
                if (position >= at && cost < to.arrive[index]) { to.arrive[index] = cost; to.arriveFrom[index] = ~directed; best = Math.min(best, cost); }
            }
            // 出発した線路は、途中から出ることを表すため番号を反転して親に記録します。
            push(directed, ~directed, from.start[state] + length - at, costs, to.parents, queue);
        }
        double limit = least + direct * 3.5 + 600;
        while (!queue.isEmpty()) {
            Visit visit = queue.poll();
            if (visit.cost > Math.min(limit, best + SLACK)) break;
            if (visit.cost > costs.get(visit.edge)) continue;
            double length = edges.get(visit.edge >> 1).length();
            Integer target = to.byEdge.get(visit.edge >> 1);
            if (target != null) {
                Candidate candidate = to.candidates[target];
                double cost = visit.cost + ((visit.edge & 1) == 0 ? candidate.at : length - candidate.at) + candidate.cost;
                int index = target * 2 + (visit.edge & 1);
                if (cost < to.arrive[index]) { to.arrive[index] = cost; to.arriveFrom[index] = visit.edge; best = Math.min(best, cost); }
            }
            push(visit.edge, visit.edge, visit.cost + length, costs, to.parents, queue);
        }
        return !Double.isInfinite(best);
    }
    private void push(int directed, int parent, double cost, Map<Integer, Double> costs, Map<Integer, Integer> parents, PriorityQueue<Visit> queue) {
        if (next[directed] == null) connect(directed);
        for (int i = 0; i < next[directed].length; i++) {
            int other = next[directed][i];
            double total = cost + nextCost[directed][i];
            Double known = costs.get(other);
            if (known != null && known <= total) continue;
            costs.put(other, total); parents.put(other, parent); queue.add(new Visit(other, total));
        }
    }
    /** 途切れずに着けた最後の駅から、選んだ線路を逆にたどります。 */
    private void trace(Layer[] layers, int first, int last, List<Segment> result) {
        if (last == first) return;
        int state = 0;
        for (int i = 1; i < layers[last].arrive.length; i++) if (layers[last].arrive[i] < layers[last].arrive[state]) state = i;
        Segment[] segments = new Segment[last - first];
        for (int layer = last; layer > first; layer--) {
            Candidate target = layers[layer].candidates[state >> 1];
            List<Integer> path = new ArrayList<Integer>();
            int directed = target.edge * 2 + (state & 1), parent = layers[layer].arriveFrom[state];
            if (parent >= 0) {
                while (parent >= 0) { path.add(directed = parent); parent = layers[layer].parents.get(directed); }
                // 着いた線路そのものが先頭に入っています。出発した線路を最後に加えます。
            }
            int origin = ~parent, startState = layers[layer - 1].byEdge.get(origin >> 1) * 2 + (origin & 1);
            Candidate start = layers[layer - 1].candidates[startState >> 1];
            List<double[]> points = new ArrayList<double[]>();
            if (path.isEmpty()) append(points, origin, start.at, target.at);
            else {
                append(points, origin, start.at, (origin & 1) == 0 ? edges.get(origin >> 1).length() : 0);
                for (int i = path.size() - 1; i >= 0; i--) {
                    int edge = path.get(i);
                    double length = edges.get(edge >> 1).length(), enter = (edge & 1) == 0 ? 0 : length;
                    append(points, edge, enter, i == 0 ? target.at : length - enter);
                }
            }
            double[] flat = new double[points.size() * 2];
            for (int i = 0; i < points.size(); i++) { flat[i * 2] = points.get(i)[0]; flat[i * 2 + 1] = points.get(i)[1]; }
            segments[layer - 1 - first] = new Segment(true, flat);
            state = layers[layer - 1].startFrom[startState];
        }
        result.addAll(Arrays.asList(segments));
    }
    /**
     * 線路の上の位置から、指定した向きへ線路をたどります。分かれる所では、案内の線(gx・gz)に近い方へ進みます。
     * 近くに線路がなければnullを返します。
     */
    double[] follow(double x, double z, double dx, double dz, double length, double[] gx, double[] gz) {
        Candidate start = null;
        for (Candidate candidate : candidates(new Route.Stop("", x, z, true))) if (start == null || candidate.cost < start.cost) start = candidate;
        if (start == null) return null;
        Edge edge = edges.get(start.edge);
        double[] before = point(edge, Math.max(0, start.at - 0.5)), after = point(edge, Math.min(edge.length(), start.at + 0.5));
        int directed = start.edge * 2 + ((after[0] - before[0]) * dx + (after[1] - before[1]) * dz >= 0 ? 0 : 1);
        List<double[]> points = new ArrayList<double[]>();
        double end = (directed & 1) == 0 ? edge.length() : 0, left = length - Math.abs(end - start.at);
        append(points, directed, start.at, end);
        Set<Integer> visited = new HashSet<Integer>();
        while (left > 0 && visited.add(directed)) {
            if (next[directed] == null) connect(directed);
            int best = -1;
            double least = Double.MAX_VALUE;
            for (int option : next[directed]) {
                double cost = 0;
                if (next[directed].length > 1) {
                    double[] exit = joint(option, true);
                    cost = Double.MAX_VALUE;
                    for (int i = 0; i < gx.length; i++) cost = Math.min(cost, RouteLayout.length(gx[i] - exit[0], gz[i] - exit[2]));
                }
                if (best < 0 || cost < least) { least = cost; best = option; }
            }
            if (best < 0) break;
            directed = best;
            double total = edges.get(directed >> 1).length();
            append(points, directed, (directed & 1) == 0 ? 0 : total, (directed & 1) == 0 ? total : 0);
            left -= total;
        }
        double[] flat = new double[points.size() * 2];
        for (int i = 0; i < points.size(); i++) { flat[i * 2] = points.get(i)[0]; flat[i * 2 + 1] = points.get(i)[1]; }
        return flat;
    }
    private void append(List<double[]> points, int directed, double from, double to) {
        Edge e = edges.get(directed >> 1);
        points.add(point(e, from));
        if (from <= to) { for (int i = 0; i < e.at.length; i++) if (e.at[i] > from && e.at[i] < to) points.add(new double[] {e.x[i], e.z[i]}); }
        else for (int i = e.at.length - 1; i >= 0; i--) if (e.at[i] < from && e.at[i] > to) points.add(new double[] {e.x[i], e.z[i]});
        points.add(point(e, to));
    }
    private static double[] point(Edge e, double at) {
        int i = 1;
        while (i < e.at.length - 1 && e.at[i] < at) i++;
        double length = e.at[i] - e.at[i - 1], t = length == 0 ? 0 : Math.max(0, Math.min(1, (at - e.at[i - 1]) / length));
        return new double[] {e.x[i - 1] + (e.x[i] - e.x[i - 1]) * t, e.z[i - 1] + (e.z[i] - e.z[i - 1]) * t};
    }
}
