package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/** 実在の路線をワールドへ移した線と、その線のどこに線路があるかです。作った後は変えません。 */
final class RouteCoverage {
    /** 自分の線路とみなす横のずれです。隣の線路は約4ブロック離れています。 */
    private static final double OWN = 2.5;
    static final double LOOSE = 14;
    private static final double STEP = RouteLayout.STEP, ALONG = 8;
    private static final int CELL = 16, FILL = 14, MIN_RUN = 17;

    static final class Shape {
        RouteCatalog.Entry entry;
        double[] x, z;
        boolean[] built;
        /** 線路がある割合です。 */
        double share;
    }
    final RouteAlignment alignment;
    private final Map<String, Shape> shapes = new LinkedHashMap<String, Shape>();

    private static final class Rail {
        final double x, z, dx, dz;
        /** 一番近い実在の路線までの横のずれです。 */
        double best = LOOSE;
        Rail(double x, double z, double dx, double dz) { this.x = x; this.z = z; this.dx = dx; this.dz = dz; }
    }
    RouteCoverage(RouteCatalog catalog, RouteAlignment alignment, List<RailLine> lines) {
        this.alignment = alignment;
        Map<Long, List<Rail>> rails = new HashMap<Long, List<Rail>>();
        for (RailLine line : lines) for (float[] path : line.paths) for (int i = 3; i < path.length; i += 3) {
            double dx = path[i] - path[i - 3], dz = path[i + 2] - path[i - 1], length = RouteLayout.length(dx, dz);
            if (length < 0.5) continue;
            int count = (int) Math.ceil(length / ALONG);
            for (int k = 0; k < count; k++) {
                double t = (k + 0.5) / count;
                Rail rail = new Rail(line.x + path[i - 3] + dx * t, line.z + path[i - 1] + dz * t, dx / length, dz / length);
                long key = key(rail.x, rail.z, 0, 0);
                List<Rail> list = rails.get(key);
                if (list == null) rails.put(key, list = new ArrayList<Rail>());
                list.add(rail);
            }
        }
        for (RouteCatalog.Entry entry : catalog.all) shapes.put(entry.name, shape(entry));
        for (Shape shape : shapes.values()) scan(shape, rails, false);
        for (Shape shape : shapes.values()) { scan(shape, rails, true); clean(shape); }
    }
    /** 実在の路線の線が通るマスと、その路線です。離れた線路がほかの路線のものかを調べるときに作ります。 */
    private Map<Long, Set<Shape>> places;
    /**
     * 駅の間をつなぐ線路が、その路線のものかどうかです。並走するほかの路線の線路しかない区間を、開通したように描かないために調べます。
     * 実際の位置の近くでは線路があると判定した所、離れた所ではほかの路線の近くでない所を、自分の線路とみなします。
     */
    boolean owns(Shape shape, RouteLayout.Line line, int[] index, double[] x, double[] z) {
        int count = Math.min(24, x.length), own = 0;
        for (int sample = 0; sample < count; sample++) {
            int step = count == 1 ? 0 : sample * (x.length - 1) / (count - 1);
            double best = Double.MAX_VALUE;
            int near = 0;
            for (int i : index) { double distance = RouteLayout.length(line.x[i] - x[step], line.z[i] - z[step]); if (distance < best) { best = distance; near = i; } }
            if (best <= LOOSE) {
                boolean built = false;
                for (int i = Math.max(0, near - 2); i <= Math.min(line.built.length - 1, near + 2); i++) built |= line.built[i];
                if (built) own++;
            } else if (!foreign(shape, x[step], z[step])) own++;
        }
        return own >= count * 0.8;
    }
    private synchronized boolean foreign(Shape shape, double x, double z) {
        if (places == null) {
            places = new HashMap<Long, Set<Shape>>();
            for (Shape each : shapes.values()) for (int i = 0; i < each.x.length; i++) places.computeIfAbsent(key(each.x[i], each.z[i], 0, 0), key -> new HashSet<Shape>()).add(each);
        }
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Set<Shape> found = places.get(key(x, z, dx, dz));
            if (found != null && (found.size() > 1 || !found.contains(shape))) return true;
        }
        return false;
    }
    Shape find(String name) { return name == null ? null : shapes.get(name); }
    /** 枝も含めた、路線の(線路がある割合, 線路がある長さ)です。 */
    double[] built(RouteCatalog.Entry entry) {
        double length = 0, built = 0;
        for (Shape shape : shapes.values()) if (shape.entry == entry || shape.entry.parent.equals(entry.name)) { length += shape.x.length; built += shape.share * shape.x.length; }
        return new double[] {length == 0 ? 0 : built / length, built * STEP};
    }
    Collection<Shape> shapes() { return shapes.values(); }
    private static long key(double x, double z, int dx, int dz) { return RouteLayout.mix((long) Math.floor(x / CELL) + dx << 32 | (long) Math.floor(z / CELL) + dz & 0xffffffffL); }

    private Shape shape(RouteCatalog.Entry entry) {
        double total = 0;
        for (int i = 1; i < entry.x.length; i++) total += RouteLayout.length(entry.x[i] - entry.x[i - 1], entry.z[i] - entry.z[i - 1]);
        int count = Math.max(1, (int) Math.round(total * alignment.scale / STEP)), at = 1;
        Shape result = new Shape();
        result.entry = entry; result.x = new double[count + 1]; result.z = new double[count + 1]; result.built = new boolean[count + 1];
        double passed = 0;
        for (int i = 0; i <= count; i++) {
            double wanted = total * i / count, length;
            while ((length = RouteLayout.length(entry.x[at] - entry.x[at - 1], entry.z[at] - entry.z[at - 1])) + passed < wanted && at < entry.x.length - 1) { passed += length; at++; }
            double t = length == 0 ? 0 : Math.max(0, Math.min(1, (wanted - passed) / length));
            result.x[i] = alignment.worldX(entry.x[at - 1] + (entry.x[at] - entry.x[at - 1]) * t);
            result.z[i] = alignment.worldZ(entry.z[at - 1] + (entry.z[at] - entry.z[at - 1]) * t);
        }
        return result;
    }
    /**
     * 1回目は線路ごとに一番近い路線までのずれを求め、2回目に線路のある点へ印を付けます。
     * ワールドで少しずれて敷かれた線路も拾いますが、別の路線の方が近い線路は使いません。
     */
    private static void scan(Shape shape, Map<Long, List<Rail>> rails, boolean mark) {
        for (int i = 0; i < shape.x.length; i++) {
            double x = shape.x[i], z = shape.z[i];
            int a = Math.max(0, i - 1), b = Math.min(shape.x.length - 1, i + 1);
            double dx = shape.x[b] - shape.x[a], dz = shape.z[b] - shape.z[a], length = Math.max(1e-6, RouteLayout.length(dx, dz));
            dx /= length; dz /= length;
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
                List<Rail> list = rails.get(key(x, z, cx, cz));
                if (list != null) for (Rail rail : list) {
                    if (Math.abs((rail.x - x) * dx + (rail.z - z) * dz) > ALONG || Math.abs(rail.dx * dx + rail.dz * dz) < 0.95) continue;
                    double side = Math.abs((rail.x - x) * dz - (rail.z - z) * dx);
                    if (side >= LOOSE) continue;
                    if (!mark) rail.best = Math.min(rail.best, side);
                    else if (side < OWN || side <= rail.best + 0.5) shape.built[i] = true;
                }
            }
        }
    }
    /** 駅や分岐で少し途切れた所を埋め、交差する別の路線などの短い一致を捨てます。 */
    private static void clean(Shape shape) {
        runs(shape.built, false, FILL); runs(shape.built, true, MIN_RUN);
        int count = 0;
        for (boolean value : shape.built) if (value) count++;
        shape.share = (double) count / shape.built.length;
    }
    private static void runs(boolean[] values, boolean value, int length) {
        for (int start = 0; start < values.length;) {
            int end = start + 1;
            while (end < values.length && values[end] == values[start]) end++;
            // 路線の端に接する空きは埋めません。
            if (values[start] == value && end - start < length && (value || start > 0 && end < values.length)) Arrays.fill(values, start, end, !value);
            start = end;
        }
    }
}
