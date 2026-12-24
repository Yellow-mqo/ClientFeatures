package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/**
 * 画面に見えている路線の名前を、画面の中へ置きます。
 * 線に沿った場所と向きを順に試し、空きがなければ隠します。記号と名前は1組で置き、片方だけにはしません。座標は画面の中心からのピクセルです。
 */
final class RouteLabels {
    /** 置きたい名前です。幅には記号も含めます。 */
    static final class Name {
        final RouteLayout.Line line;
        final RouteLayout.Caption caption;
        final double width;
        /** 最後に調べた、線を続けて描く区間です。 */
        private int runFrom = 1, runTo;
        /** 場所を探し始める位置の、見えている部分の中での割合です。 */
        private double start = 0.5;
        Name(RouteLayout.Line line, RouteLayout.Caption caption, double width) { this.line = line; this.caption = caption; this.width = width; }
        boolean same(Name other) { return line.route.source == other.line.route.source && line.part == other.line.part && caption.name.equals(other.caption.name); }
    }
    static final class Label {
        final Name name;
        final RouteLayout.Line line;
        final int point, side;
        /** 線の上の点から、名前の左上までのずれです。 */
        final double dx, dy, width;
        /** 置いたときの点と、拡大率・線の太さ・文字の高さ・線との間です。どれも同じ間は、置いた場所を変えません。 */
        private final double score, scale, lineWidth, height, gap;
        double scale() { return scale; }
        Label(Name name, int point, int side, double dx, double dy, double score, View view, double height, double gap) {
            this.name = name; this.line = name.line; this.point = point; this.side = side; this.dx = dx; this.dy = dy; this.width = name.width;
            this.score = score; scale = view.scale; lineWidth = view.width; this.height = height; this.gap = gap;
        }
    }
    /** 画面の中の線と、名前を置けない場所です。 */
    static final class View {
        final double cameraX, cameraZ, scale, width, reachX, reachZ;
        final boolean unbuilt;
        /** 並んで走る路線の名前を1か所に集めず、線に沿って散らすかどうかです。 */
        boolean spread;
        /** 駅名と駅の印の範囲(x0, y0, x1, y1)です。 */
        final List<double[]> blocked = new ArrayList<double[]>();
        View(double cameraX, double cameraZ, double scale, double width, double reachX, double reachZ, boolean unbuilt) {
            this.cameraX = cameraX; this.cameraZ = cameraZ; this.scale = scale; this.width = width; this.reachX = reachX; this.reachZ = reachZ; this.unbuilt = unbuilt;
        }
        double x(RouteLayout.Line line, int point) { return (line.x[point] - cameraX) * scale + line.ox[point] * width; }
        double y(RouteLayout.Line line, int point) { return (line.z[point] - cameraZ) * scale + line.oz[point] * width; }
    }
    /** 名前を置く向きです。最後は、余白のない場所で使う、線の真上です。 */
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, -1}, {1, 1}, {-1, -1}, {-1, 1}, {0, 0}};
    private static final int CELL = 6, ANCHORS = 48, STEPS = 4;
    /** 画面の端から空ける幅の、画面の短い辺の半分に対する割合です。線も名前も、この内側にあるときだけ名前を出します。 */
    private static final double EDGE = 0.1;
    /** 名前の周りに空けたい幅(ピクセル)と、ほかの路線・自分の路線にかかるときに加える点です。候補の場所の違いより重くし、余白を優先します。 */
    private static final double CLEAR = 10, CROSSING = 40, OWN = 22;
    /** 文字の高さ1つ分離れるときと、自分の線より近くにほかの路線があるときに加える点です。どの路線の名前か分からなくなるため、線に沿って別の場所を探すほうを優先します。 */
    private static final double DISTANCE = 16, CONFUSING = 18;

    /** ほかの路線に重ねて置いた名前を動かす、点の差です。わずかな差で行き来しないようにします。 */
    private static final double BETTER = 30;

    private final View view;
    private final double edge;
    private final int columns, rows;
    /** 線の通るマスの、路線の番号です。複数の路線が通るマスはSHAREDです。 */
    private final int[] lines;
    private final Map<Route, Integer> numbers = new IdentityHashMap<Route, Integer>();
    private static final int SHARED = -1;

    private RouteLabels(View view, RouteLayout layout) {
        this.view = view; edge = Math.min(view.reachX, view.reachZ) * EDGE; columns = (int) (view.reachX * 2 / CELL) + 1; rows = (int) (view.reachZ * 2 / CELL) + 1; lines = new int[columns * rows];
        for (RouteLayout.Line line : layout.lines) { int number = number(line); for (int from = 0; from < line.x.length - 1; from += RouteLayout.BLOCK) {
            if (!visible(line, from)) continue;
            int to = Math.min(line.x.length - 1, from + RouteLayout.BLOCK);
            for (int i = from + 1; i <= to; i++) {
                if (!view.unbuilt && !line.built[i - 1]) continue;
                double x = view.x(line, i - 1), y = view.y(line, i - 1), dx = view.x(line, i) - x, dy = view.y(line, i) - y;
                int steps = (int) Math.min(4096, Math.ceil(RouteLayout.length(dx, dy) / CELL));
                for (int k = 0; k <= steps; k++) {
                    double t = steps == 0 ? 0 : (double) k / steps;
                    int column = (int) Math.floor((x + dx * t + view.reachX) / CELL), row = (int) Math.floor((y + dy * t + view.reachZ) / CELL);
                    if (column >= 0 && column < columns && row >= 0 && row < rows) {
                        int cell = row * columns + column;
                        lines[cell] = lines[cell] == 0 || lines[cell] == number ? number : SHARED;
                    }
                }
            }
        } }
    }
    /** 枝は本線と同じ番号にします。 */
    private int number(RouteLayout.Line line) {
        Integer number = numbers.get(line.route);
        if (number == null) numbers.put(line.route, number = numbers.size() + 1);
        return number;
    }
    private boolean visible(RouteLayout.Line line, int point) {
        double[] box = line.blocks[Math.min(line.blocks.length - 1, point / RouteLayout.BLOCK)];
        double margin = view.width * 12;
        return (box[2] - view.cameraX) * view.scale >= -view.reachX - margin && (box[0] - view.cameraX) * view.scale <= view.reachX + margin
            && (box[3] - view.cameraZ) * view.scale >= -view.reachZ - margin && (box[1] - view.cameraZ) * view.scale <= view.reachZ + margin;
    }
    /**
     * 線を続けて描く区間の端に近く、どの路線の名前か紛らわしい点かどうかです。短い区間でも、中央の4割は残します。
     * 表記の変わる駅と、線路のない区間との境目も端とします。環状の路線には端がありません。
     */
    private boolean end(Name name, int point, double height) {
        RouteLayout.Line line = name.line;
        if (name.runFrom > point || name.runTo < point) {
            int last = Math.min(name.caption.to, line.x.length - 1), from = point, to = point;
            while (from > name.caption.from && (view.unbuilt || line.built[from - 1])) from--;
            while (to < last && (view.unbuilt || line.built[to])) to++;
            name.runFrom = from; name.runTo = to;
        }
        if (line.route.loop && line.part == 0 && name.runFrom == 0 && name.runTo == line.x.length - 1) return false;
        double margin = Math.min((name.width * 0.75 + height) / (RouteLayout.STEP * view.scale), (name.runTo - name.runFrom) * 0.3);
        return point - name.runFrom < margin || name.runTo - point < margin;
    }
    /** 前に置いた場所を、そのまま使えるかどうかです。線も駅名も地図と一緒に動くため、画面の端と、ほかの名前だけを確かめます。 */
    private boolean holds(Name name, Label before, double height, double gap, List<double[]> occupied) {
        if (before == null || before.line != name.line || before.width != name.width || before.scale != view.scale || before.lineWidth != view.width || before.height != height || before.gap != gap || !near(name.line, before.point)) return false;
        double left = view.x(name.line, before.point) + before.dx, top = view.y(name.line, before.point) + before.dy;
        return inside(left, top, name.width, height) && !blocked(occupied, left, top, left + name.width, top + height);
    }
    private boolean inside(double left, double top, double width, double height) {
        return left >= edge - view.reachX && top >= edge - view.reachZ && left + width <= view.reachX - edge && top + height <= view.reachZ - edge;
    }
    /** 表記の区間のうち画面の中にある点を、画面で約16ピクセルごとに選びます。 */
    private int[] inside(Name name) {
        RouteLayout.Line line = name.line;
        int stride = (int) Math.max(1, Math.min(RouteLayout.BLOCK, 16 / (RouteLayout.STEP * view.scale))), used = 0;
        int[] result = new int[line.x.length / stride + 1];
        for (int from = 0; from < line.x.length - 1; from += RouteLayout.BLOCK) {
            if (!visible(line, from)) continue;
            for (int i = (from + stride - 1) / stride * stride; i < Math.min(line.x.length - 1, from + RouteLayout.BLOCK); i += stride)
                if (i >= name.caption.from && i <= name.caption.to && (view.unbuilt || line.built[i]) && Math.abs(view.x(line, i)) < view.reachX - edge && Math.abs(view.y(line, i)) < view.reachZ - edge) result[used++] = i;
        }
        return Arrays.copyOf(result, used);
    }
    /**
     * 置けたものだけを返します。前に置いた場所がまだ使えれば、地図を動かしても同じ場所に置きます。
     * 路線の端の近くには、ほかに置ける場所がないときだけ置きます。
     * 枝のある路線は、本線か枝のどこか1か所に置きます。
     */
    static List<Label> place(View view, RouteLayout layout, List<Name> names, double height, double gap, List<Label> previous) {
        RouteLabels labels = new RouteLabels(view, layout);
        final Map<Name, int[]> points = new LinkedHashMap<Name, int[]>();
        for (Name name : names) { int[] each = labels.inside(name); if (each.length > 0) points.put(name, each); }
        List<Name> order = new ArrayList<Name>(points.keySet());
        // 置ける場所の少ない路線から選びます。少しの移動で順番が変わらないよう、数は2倍ごとにまとめます。枝は、本線に置けなかったときだけ使います。
        order.sort(Comparator.<Name>comparingInt(name -> name.line.part == 0 ? 0 : 1).thenComparingInt(name -> 32 - Integer.numberOfLeadingZeros(points.get(name).length)));
        if (view.spread) {
            int count = 0, index = 0;
            for (Name name : order) if (name.line.part == 0) count++;
            for (Name name : order) {
                int[] each = points.get(name);
                int first = each[0], last = each[each.length - 1];
                double start = (index++ % Math.max(1, count) + 0.5) / Math.max(1, count);
                // 点の順は路線ごとに違うため、画面での向きを揃えて数えます。
                name.start = view.x(name.line, first) + view.y(name.line, first) > view.x(name.line, last) + view.y(name.line, last) ? 1 - start : start;
            }
        }
        List<double[]> occupied = new ArrayList<double[]>(view.blocked);
        List<Label> result = new ArrayList<Label>();
        Map<Name, Label> kept = new IdentityHashMap<Name, Label>();
        for (Name name : order) for (Label each : previous) if (each.name.same(name) && each.point >= name.caption.from && each.point <= name.caption.to && each.point < name.line.x.length) kept.put(name, each);
        // よい場所に置いてある名前を先に残し、新しく見えた名前に押し出されないようにします。
        for (Name name : order) {
            Label before = kept.get(name);
            if (name.line.part == 0 && before != null && before.score < CROSSING && !placed(result, name) && labels.holds(name, before, height, gap, occupied) && !labels.end(name, before.point, height)) labels.add(result, occupied, before, height);
        }
        for (Name name : order) {
            if (placed(result, name)) continue;
            Label before = kept.get(name), found = labels.find(name, points.get(name), height, gap, before, occupied, false);
            boolean held = labels.holds(name, before, height, gap, occupied), end = held && labels.end(name, before.point, height);
            if (held && (found == null || !end && found.score > before.score - BETTER)) found = before;
            if (found == null) found = labels.find(name, points.get(name), height, gap, before, occupied, true);
            if (found != null) labels.add(result, occupied, found, height);
        }
        return result;
    }
    private static boolean placed(List<Label> result, Name name) {
        for (Label each : result) if (each.name.line.route == name.line.route && each.name.caption.name.equals(name.caption.name)) return true;
        return false;
    }
    private void add(List<Label> result, List<double[]> occupied, Label label, double height) {
        double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy;
        occupied.add(new double[] {x - 2, y - 1, x + label.width + 2, y + height + 1});
        result.add(label);
    }
    private Label find(Name name, int[] points, double height, double gap, Label before, List<double[]> occupied, boolean ends) {
        RouteLayout.Line line = name.line;
        points = Arrays.stream(points).filter(point -> end(name, point, height) == ends).toArray();
        double width = name.width;
        int number = number(line);
        Label result = null;
        double best = Double.MAX_VALUE;
        int count = Math.min(ANCHORS, points.length);
        for (int anchor = -1; anchor < count; anchor++) {
            boolean kept = anchor < 0;
            if (kept && (before == null || end(name, before.point, height) != ends || Arrays.binarySearch(points, before.point) < 0 && !near(line, before.point))) continue;
            // 見えている部分の中央か、散らすときに割り当てた位置から、両側へ順に試します。
            double share = name.start + (anchor + 1) / 2 * 2.0 / count * (anchor % 2 == 0 ? 0.5 : -0.5), at = points.length * (share - Math.floor(share));
            int point = kept ? before.point : points[(int) Math.max(0, Math.min(points.length - 1, at))];
            double x = view.x(line, point), y = view.y(line, point);
            for (int side = 0; side < SIDES.length; side++) {
                int sx = SIDES[side][0], sy = SIDES[side][1];
                boolean over = sx == 0 && sy == 0;
                for (int step = 0; step < (over ? 1 : STEPS); step++) {
                    double away = height * step / STEPS;
                    double score = (kept ? 0 : anchor * 0.3 + 2) + side * 0.4 + away / height * DISTANCE - (kept && before.side == side ? 8 : 0);
                    if (score >= best) break;
                    double reach = gap + away, dx = sx == 0 ? -width / 2 : sx > 0 ? reach : -reach - width, dy = sy == 0 ? -height / 2 : sy > 0 ? reach : -reach - height;
                    if (sx != 0 && sy != 0) { dx -= sx * gap * 0.25; dy -= sy * gap * 0.25; }
                    double left = x + dx, top = y + dy;
                    if (!inside(left, top, width, height) || blocked(occupied, left, top, left + width, top + height)) continue;
                    // 前と同じ置き方は、少し動いて線に触れただけでは変えません。
                    int inset = kept && before.side == side ? CELL : 0;
                    double[] crossed = crossed(number, left + inset, top + inset, width - inset * 2, height - inset * 2);
                    if (crossed[1] > 0) score += CROSSING + crossed[1] * 120;
                    if (crossed[0] > 0) score += OWN + crossed[0] * 20;
                    if (score >= best) continue;
                    double[] around = crossed(number, left - CLEAR, top - CLEAR, width + CLEAR * 2, height + CLEAR * 2);
                    score += around[1] * 25;
                    // 自分の線までの間とそれより近くに、ほかの路線がないかを調べます。
                    if (crossed[0] == 0 && crossed[1] == 0) {
                        double near = Math.max(0, reach - CELL);
                        if (crossed(number, left - near, top - near, width + near * 2, height + near * 2)[1] > 0) score += CONFUSING;
                    }
                    if (score < best) { best = score; result = new Label(name, point, side, dx, dy, score, view, height, gap); }
                }
            }
        }
        return result;
    }
    private boolean near(RouteLayout.Line line, int point) {
        return (view.unbuilt || line.built[Math.min(point, line.built.length - 1)]) && Math.abs(view.x(line, point)) < view.reachX - edge && Math.abs(view.y(line, point)) < view.reachZ - edge;
    }
    private static boolean blocked(List<double[]> occupied, double x0, double y0, double x1, double y1) {
        for (double[] box : occupied) if (x0 < box[2] && box[0] < x1 && y0 < box[3] && box[1] < y1) return true;
        return false;
    }
    /** 範囲のうち、自分の路線だけが通る割合と、ほかの路線が通る割合です。 */
    private double[] crossed(int number, double x, double y, double width, double height) {
        int own = 0, others = 0, total = 0;
        for (int row = (int) Math.max(0, (y + view.reachZ) / CELL); row <= (y + height + view.reachZ) / CELL && row < rows; row++)
            for (int column = (int) Math.max(0, (x + view.reachX) / CELL); column <= (x + width + view.reachX) / CELL && column < columns; column++) {
                int line = lines[row * columns + column];
                total++;
                if (line == number) own++; else if (line != 0) others++;
            }
        return total == 0 ? new double[2] : new double[] {(double) own / total, (double) others / total};
    }
}
