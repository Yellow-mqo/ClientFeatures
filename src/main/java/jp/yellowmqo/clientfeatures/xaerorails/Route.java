package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 1つの路線です。1路線を1つのJSONファイルに保存するため、フィールド名が保存形式になります。 */
final class Route {
    static final int[] PALETTE = {0xF08300, 0xFFD400, 0x80C241, 0x00A650, 0x00B2A9, 0x00A7DB, 0x0067C0, 0x3A3A9F, 0x8F76D6, 0xE4007F, 0xE60012, 0x8B5A2B};

    /** 駅か、線路の通り道を決める経由点です。 */
    static final class Stop {
        String name = "";
        /** 手で入れたふりがなとローマ字です。空なら、実在の同じ名前の駅の読みを使います。 */
        String kana = "", roman = "";
        double x, z;
        boolean via;
        /** テレポートする高さです。nullなら、近くの線路の高さを使います。 */
        Integer y;
        /** 座標を手で直した駅は、実在の路線の位置を合わせ直しても動かしません。 */
        boolean edited;
        /** 上下線分離の反対の線路の駅を、路線の同じ名前の駅とは別の駅として扱うかどうかです。 */
        boolean split;
        /** 計算のために写した駅の、元の駅です。 */
        transient Stop source;
        Stop() { }
        Stop(String name, double x, double z, boolean via) { this.name = name; this.x = x; this.z = z; this.via = via; }
        Stop copy() {
            Stop result = new Stop(name, x, z, via);
            result.y = y; result.edited = edited; result.split = split; result.source = this; result.kana = kana; result.roman = roman;
            return result;
        }
        /** 別の路線と同じ駅かどうかです。同じ名前で近くにあれば、乗り換えできる1つの駅として扱います。名前のない駅は、同じ位置だけです。 */
        boolean sameStation(Stop other) {
            return !via && !other.via && name.equals(other.name) && Math.hypot(x - other.x, z - other.z) <= (name.isEmpty() ? 1 : 200);
        }
        /** 名前と読みを揃える、1つの駅かどうかです。分割した駅どうしは、同じ名前でも別の駅です。 */
        boolean linked(Stop other) { return split == other.split && sameStation(other); }
    }
    /** 路線に加えた線路です。 */
    enum Kind {
        TRACK("線路"), BRANCH("分岐"),
        /** 0.31.44より前の線路です。読み込むときに、中央はTRACKの複線の区間へ移し、片側だけは捨てます。 */
        CENTER("中央"), ONLY("片側だけ");
        final String label;
        Kind(String label) { this.label = label; }
    }
    /** 地図で順にクリックした点の間の、記録した線路です。 */
    static final class Part {
        Kind kind = Kind.TRACK;
        List<Stop> points = new ArrayList<Stop>();
        /** 分岐の線の形に使う、実在の路線の枝の名前です。空なら、記録した線路をたどります。 */
        String shape = "";
        /** 上下線分離の線路で、並走する路線の駅を置き終えたかどうかです。 */
        boolean sided;
        /** 上下線分離で加えた線路の中の区間です。始点から終点への順に並べ、種類は単線か複線です。空なら、全体が単線です。 */
        List<Span> spans = new ArrayList<Span>();
        Part() { }
        Part(Kind kind) { this.kind = kind; }
        Part copy() {
            Part result = new Part(kind);
            result.shape = shape; result.sided = sided;
            for (Stop point : points) result.points.add(point.copy());
            for (Span span : spans) result.spans.add(span.copy());
            return result;
        }
    }
    /** 区間の線路の数です。 */
    enum Lane {
        SINGLE("単線"), DOUBLE("複線"), SPLIT("上下線分離");
        final String label;
        Lane(String label) { this.label = label; }
    }
    /**
     * 路線の線を区切った1つの区間です。前の区間の終わり(最初の区間は路線の始め)から、endまでです。最後の区間のendはnullです。
     * 複線では、路線がたどる線路と対の線路(tracks)の中間に線を描きます。上下線分離では、加えた線路(tracks)にもそれぞれ線を描きます。
     */
    static final class Span {
        Stop end;
        Lane lane = Lane.SINGLE;
        List<Part> tracks = new ArrayList<Part>();
        /** 上下線分離の区間で、路線がたどる線路の中の区間です。種類は単線か複線です。空なら、全体が単線です。ほかの種類の区間では使いません。 */
        List<Span> spans = new ArrayList<Span>();
        Span() { }
        Span(Stop end, Lane lane) { this.end = end; this.lane = lane; }
        Span copy() {
            Span result = new Span(end == null ? null : end.copy(), lane);
            for (Part track : tracks) result.tracks.add(track.copy());
            for (Span span : spans) result.spans.add(span.copy());
            return result;
        }
    }
    /** 駅番号の付け方です。 */
    enum Numbering {
        NONE("なし"), FORWARD("始点から"), BACKWARD("終点から");
        final String label;
        Numbering(String label) { this.label = label; }
    }
    int format = 1;
    String name = "", symbol = "", color = "#F08300";
    boolean loop, hidden;
    /** 路線の一覧の「のみ」で選んだ路線です。選んだ路線が1つでもあれば、選んだ路線だけを表示します。 */
    boolean only;
    int order;
    /** 路線の一覧での分類の名前です。空なら、路線名から自動で決めます。 */
    String group = "";
    /** 自分で作った路線の記号の形に使う会社の名前です(RouteBadge.DESIGNS)。空なら、JRに似た四角です。 */
    String badge = "";
    /** 自分で作った路線の駅番号の付け方と、起点の駅の番号です。 */
    Numbering numbering = Numbering.NONE;
    int firstNumber = 1;
    /** 線の形に使う実在の路線の名前です。線路が駅の間をつないでいる区間は線路に沿わせます。空なら、記録した線路だけをたどります。 */
    String shape = "";
    /** 実在の路線の区切り方の版です。古い版で加えた路線は、RouteSectionsで今の区切りへ移します。 */
    int sections;
    List<Stop> stops = new ArrayList<Stop>();
    /** 区間の並びです。空なら、全体が単線です。 */
    List<Span> spans = new ArrayList<Span>();
    List<Part> parts = new ArrayList<Part>();
    /** 読み込んだとき、今は使わない線路を捨てたかどうかです。元のファイルを控えとして残します。 */
    transient boolean dropped;
    /** 計算のために写した路線の、元の路線です。 */
    transient Route source;
    /** 編集中のため、重なる区間もほかの路線とまとめずに描くかどうかです。 */
    transient boolean apart;

    /** 分岐の駅と、上下線分離で加えた線路の駅も含めた、すべての駅と経由点です。 */
    List<Stop> allStops() {
        List<Stop> result = new ArrayList<Stop>(stops);
        for (Part part : parts) if (part.kind == Kind.BRANCH) result.addAll(part.points);
        for (Span span : spans) if (span.lane == Lane.SPLIT) for (Part track : span.tracks) result.addAll(track.points);
        return result;
    }
    int rgb() {
        try { return Integer.parseInt(color.substring(1), 16) & 0xFFFFFF; }
        catch (RuntimeException exception) { return PALETTE[0]; }
    }
    void setRgb(int value) { color = String.format("#%06X", value & 0xFFFFFF); }
    int stations() {
        int count = 0;
        for (Stop stop : stops) if (!stop.via) count++;
        Set<String> names = new HashSet<String>();
        for (Stop stop : stops) names.add(stop.name);
        for (Part part : parts) if (part.kind == Kind.BRANCH) for (Stop stop : part.points) if (!stop.via && names.add(stop.name)) count++;
        return count;
    }
    Route copy() {
        Route result = new Route();
        result.name = name; result.symbol = symbol; result.color = color; result.loop = loop; result.hidden = hidden; result.only = only; result.order = order; result.shape = shape; result.group = group; result.sections = sections; result.badge = badge; result.numbering = numbering; result.firstNumber = firstNumber;
        for (Stop stop : stops) result.stops.add(stop.copy());
        for (Span span : spans) result.spans.add(span.copy());
        for (Part part : parts) result.parts.add(part.copy());
        result.source = this;
        return result;
    }
    /** 手で編集したファイルや共有されたファイルの欠けた値を補います。使えない内容ならfalseを返します。 */
    boolean repair() {
        if (format != 1 || stops == null) return false;
        if (name == null) name = "";
        if (symbol == null) symbol = "";
        if (shape == null) shape = "";
        group = group == null ? "" : group.trim();
        if (badge == null) badge = "";
        if (numbering == null) numbering = Numbering.NONE;
        firstNumber = Math.max(0, Math.min(99, firstNumber));
        if (color == null || !color.matches("#[0-9a-fA-F]{6}")) setRgb(PALETTE[0]);
        if (spans == null) spans = new ArrayList<Span>();
        if (parts == null) parts = new ArrayList<Part>();
        for (Part part : parts) if (part != null) { if (part.shape == null) part.shape = ""; part.spans = new ArrayList<Span>(); }
        parts.removeIf(part -> part == null || part.kind == null || part.points == null || part.points.size() < 2 || !repair(part.points));
        // 0.31.44より前の線路は、区間の線路に作り替えます。
        dropped = false;
        for (Part part : new ArrayList<Part>(parts)) if (part.kind == Kind.CENTER || part.kind == Kind.ONLY) {
            parts.remove(part); dropped = true;
            if (part.kind == Kind.CENTER && repair(stops)) legacy(part);
        }
        spans = repair(spans, true);
        return repair(stops);
    }
    /** 区間の一覧の欠けた値を補います。上下線分離を選べるのは、路線の区間(top)だけです。 */
    private static List<Span> repair(List<Span> spans, boolean top) {
        if (spans == null) return new ArrayList<Span>();
        spans.removeIf(span -> span == null || span.end != null && !repair(java.util.Collections.singletonList(span.end)));
        for (Span span : spans) {
            if (span.lane == null || !top && span.lane == Lane.SPLIT) span.lane = Lane.SINGLE;
            if (span.tracks == null) span.tracks = new ArrayList<Part>();
            span.tracks.removeIf(part -> part == null || part.points == null || part.points.size() < 2 || !repair(part.points));
            for (Part part : span.tracks) { part.kind = Kind.TRACK; if (part.shape == null) part.shape = ""; part.spans = top ? repair(part.spans, false) : new ArrayList<Span>(); }
            span.spans = top ? repair(span.spans, false) : new ArrayList<Span>();
        }
        // 最後の区間は、線の終わりまでです。
        if (!spans.isEmpty() && spans.get(spans.size() - 1).end != null) spans.add(new Span(null, spans.get(spans.size() - 1).lane));
        return spans;
    }
    /** 「中央」の線路を、その範囲の複線の区間の対の線路にします。同じ所から始まる線路は、1つの区間にまとめます。 */
    private void legacy(Part part) {
        part.kind = Kind.TRACK;
        for (Stop point : part.points) point.via = true;
        double from = progress(part.points.get(0)), to = progress(part.points.get(part.points.size() - 1));
        if (from > to) { double swap = from; from = to; to = swap; }
        for (Span span : spans) if (span.lane == Lane.DOUBLE && Math.abs(end(spans.indexOf(span) - 1) - from) < 0.2) { span.tracks.add(part); return; }
        if (stops.size() < 2) return;
        cut(from); cut(to);
        for (int i = 0; i < spans.size(); i++) if (end(i - 1) >= from - 1e-6 && end(i) <= to + 1e-6) { spans.get(i).lane = Lane.DOUBLE; spans.get(i).tracks.add(part); return; }
    }
    /** i番目の区間の終わりの、駅の並びの上の位置です。-1は路線の始め、最後の区間は路線の終わりです。 */
    double end(int i) {
        if (i < 0) return 0;
        if (i >= spans.size() || spans.get(i).end == null) return stops.size() - 1;
        return progress(spans.get(i).end);
    }
    /** 指定した位置で区間を分けます。分けた後の区間は、どちらも元の区間と同じ種類と線路です。前の区間の番号を返します。 */
    int cut(double at) {
        if (spans.isEmpty()) spans.add(new Span(null, Lane.SINGLE));
        for (int i = 0; i < spans.size(); i++) {
            if (at > end(i) - 1e-6) continue;
            if (at < end(i - 1) + 1e-3 || at > end(i) - 1e-3) return -1;
            double[] point = point(at);
            // 加えた線路は、分けた両方の区間に残します。使わない側の線路は、線路の画面で消せます。
            Span front = new Span(new Stop("", point[0], point[1], true), spans.get(i).lane);
            Span back = spans.get(i);
            for (Part track : back.tracks) front.tracks.add(track.copy());
            // たどる線路の中の区間は、分けた位置の前と後に振り分けます。
            for (Span each : back.spans) {
                boolean before = each.end != null && progress(each.end) < at;
                Span copy = each.copy();
                if (!before) copy.end = null;
                front.spans.add(copy);
                if (!before) break;
            }
            back.spans.removeIf(each -> each.end != null && progress(each.end) <= at);
            spans.add(i, front);
            return i;
        }
        return -1;
    }
    /** i番目の区間を前の区間とつなぎます。前の区間の種類を残し、線路はまとめます。 */
    void merge(int i) {
        Span previous = spans.get(i - 1), next = spans.get(i);
        if (previous.lane == Lane.SPLIT && (!previous.spans.isEmpty() || next.lane == Lane.SPLIT && !next.spans.isEmpty())) {
            if (previous.spans.isEmpty()) previous.spans.add(new Span(null, Lane.SINGLE));
            previous.spans.get(previous.spans.size() - 1).end = previous.end.copy();
            if (next.lane == Lane.SPLIT && !next.spans.isEmpty()) previous.spans.addAll(next.spans);
            else previous.spans.add(new Span(null, Lane.SINGLE));
        }
        previous.end = next.end;
        // 区間を分けたときに写した線路は、1つだけ残します。
        for (Part track : next.tracks) {
            boolean known = false;
            for (Part each : previous.tracks) known |= same(each.points, track.points);
            if (!known) previous.tracks.add(track);
        }
        spans.remove(i);
        tidy(spans);
    }
    private static boolean same(List<Stop> a, List<Stop> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i).x != b.get(i).x || a.get(i).z != b.get(i).z) return false;
        return true;
    }
    /** 線路の中の区間を、前の区間とつなぎます。 */
    static void merge(List<Span> spans, int i) {
        spans.get(i - 1).end = spans.get(i).end; spans.get(i - 1).tracks.addAll(spans.get(i).tracks);
        spans.remove(i);
        tidy(spans);
    }
    /** 単線で線路のない1区間に戻れば、区間をなくします。 */
    static void tidy(List<Span> spans) {
        if (spans.size() == 1 && spans.get(0).lane == Lane.SINGLE && spans.get(0).tracks.isEmpty()) spans.clear();
    }
    /** 路線の区間と、上下線分離の線路の中の区間です。usedなら、上下線分離でない区間に残っている中の区間を除きます。 */
    List<Span> allSpans(boolean used) {
        List<Span> result = new ArrayList<Span>();
        for (Span span : spans) {
            result.add(span);
            if (used && span.lane != Lane.SPLIT) continue;
            result.addAll(span.spans);
            for (Part track : span.tracks) result.addAll(track.spans);
        }
        return result;
    }
    /** 駅の並びの上の位置(駅の番号と、次の駅までの割合)にある点です。 */
    double[] point(double at) {
        int i = Math.max(0, Math.min(stops.size() - 2, (int) Math.floor(at)));
        double t = Math.max(0, Math.min(1, at - i));
        Stop a = stops.get(i), b = stops.get(i + 1);
        return new double[] {a.x + (b.x - a.x) * t, a.z + (b.z - a.z) * t};
    }
    /** 点に一番近い、駅を結んだ線の上の位置です。整数部が駅の番号、小数部が次の駅までの割合です。 */
    double progress(Stop point) {
        double best = Double.MAX_VALUE, result = 0;
        for (int i = 1; i < stops.size(); i++) {
            Stop a = stops.get(i - 1), b = stops.get(i);
            double dx = b.x - a.x, dz = b.z - a.z, square = dx * dx + dz * dz;
            double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((point.x - a.x) * dx + (point.z - a.z) * dz) / square));
            double distance = Math.hypot(a.x + dx * t - point.x, a.z + dz * t - point.z);
            if (distance < best) { best = distance; result = i - 1 + t; }
        }
        return result;
    }
    /** 自分で作った路線の、駅の番号(記号と2桁の数字)です。番号を付けない路線や経由点では空です。 */
    String code(Stop stop) {
        if (!shape.isEmpty() || numbering == Numbering.NONE || symbol.isEmpty() || stop.via) return "";
        List<Stop> named = new ArrayList<Stop>();
        for (Stop each : stops) if (!each.via && (named.isEmpty() || !named.get(named.size() - 1).sameStation(each))) named.add(each);
        int at = -1;
        for (int i = 0; i < named.size(); i++) if (named.get(i) == stop || at < 0 && named.get(i).sameStation(stop)) at = i;
        if (at < 0) return "";
        int number = firstNumber + (numbering == Numbering.FORWARD ? at : named.size() - 1 - at);
        return symbol + String.format("%02d", number);
    }
    /** 区間に加えた線路を、区間の順につないだ一覧です。地図の線路の番号は、この並びの番号です。 */
    List<Part> tracks() {
        List<Part> result = new ArrayList<Part>();
        for (Span span : allSpans(true)) result.addAll(span.tracks);
        return result;
    }
    private static boolean finite(double value) { return !Double.isNaN(value) && !Double.isInfinite(value); }
    private static boolean repair(List<Stop> stops) {
        for (Stop stop : stops) {
            if (stop == null || !finite(stop.x + stop.z)) return false;
            if (stop.name == null) stop.name = "";
            if (stop.kana == null) stop.kana = "";
            if (stop.roman == null) stop.roman = "";
        }
        return true;
    }
}
