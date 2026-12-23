package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/** 見つけた通り道を路線図らしい線に整えます。重なって見えなくなる所だけ、並走する路線を横へ逃がします。作った後は変えません。 */
final class RouteLayout {
    static final double STEP = 6;
    /** 同じ名前の駅を、離れていても1つの駅としてつなぐ距離です。 */
    static final double COMPLEX = 600;
    static final int BLOCK = 64;
    /** 路線の線から、加えた線路を探す横の距離と、分岐を本線へつなぐ距離です。 */
    private static final double TRACK_REACH = 40, JOIN = 64;
    static final int LEVELS = 21;

    /** 1路線の線です。位置は路線の座標に、線の幅を単位としたずれ(ox・oz)を足して求めます。 */
    static final class Line {
        final Route route;
        /** 地図での表記です。途中の区間だけ名前が変わる路線では、2つ以上になります。 */
        final List<Caption> captions = new ArrayList<Caption>();
        /** 路線の中での線の番号です。本線は0です。 */
        int part;
        /** 上下線分離で加えた線路の線なら、区間の番号と、その区間に加えた線路の番号です。ほかの線では-1です。 */
        int span = -1, track = -1;
        /** 指定した点での表記です。区間の境の駅では、始めの側を使います。 */
        String name(double point) {
            for (Caption caption : captions) if (point >= caption.from && (point <= caption.to)) return caption.name;
            return route.name;
        }
        double[] x, z;
        float[] ox, oz;
        /** 次の点までの区間に線路があるかどうかです。 */
        boolean[] built;
        /** 開通した路線を全線描くときに、描く区間です。ほかの路線とまとめた区間は、どれかが開通していれば描きます。 */
        boolean[] whole;
        /** 駅・経由点ごとの点の番号です。 */
        int[] stops;
        /** 画面の外を飛ばすための、BLOCK点ごとの範囲(minX, minZ, maxX, maxZ)です。 */
        double[][] blocks;
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        /** この線の駅・経由点です。分岐の線では、分岐の点になります。 */
        final List<Route.Stop> list;
        /** 手で直す前の線です。線形を直すときの基準にします。 */
        double[] baseX, baseZ;
        /** 記録した線路に沿わせるために、baseX・baseZから動かしたずれです。 */
        double[] shiftX, shiftZ;
        /** 手で動かした長さです。線路に自動で沿わせた分は含みません。 */
        double moved(int i) { return length(bentX[i] - baseX[i] - shiftX[i], bentZ[i] - baseZ[i] - shiftZ[i]); }
        /** 手で直した後の、ほかの路線とまとめる前の線です。 */
        double[] bentX, bentZ;
        /** 分岐の始点と終点がつながる、本線の点の番号です。つながらなければ-1です。 */
        int joinStart = -1, joinEnd = -1;
        /** 路線に加えた線路の、見つかった通り道です。 */
        final List<Track> tracks = new ArrayList<Track>();
        /** 編集中の路線だけで求める、たどる線路と加えた線路の分岐点(x・z)です。 */
        List<double[]> junctions = Collections.emptyList();
        /** 線と、その横を通る線路にある分岐点です。編集中の路線だけで求めます。 */
        List<double[]> beside = Collections.emptyList();
        /** 描く範囲の、線の上の位置です。端の駅の印を内側へずらしたときは、印より外を描きません。 */
        double drawFrom = 0, drawTo = Double.MAX_VALUE;
        Line(Route route, List<Route.Stop> list) { this.route = route; this.list = list; }
        private Line copy() {
            Line result = new Line(route, list);
            result.baseX = baseX; result.baseZ = baseZ; result.shiftX = shiftX; result.shiftZ = shiftZ; result.bentX = bentX; result.bentZ = bentZ; result.built = built; result.whole = whole; result.stops = stops;
            result.captions.addAll(captions); result.part = part; result.span = span; result.track = track;
            result.joinStart = joinStart; result.joinEnd = joinEnd; result.tracks.addAll(tracks); result.junctions = junctions; result.beside = beside;
            result.x = bentX; result.z = bentZ; result.ox = new float[result.x.length]; result.oz = new float[result.x.length];
            return result;
        }
    }
    /** 線の、ある区間の表記です。区間は点の番号です。 */
    static final class Caption {
        final String name;
        final int from, to;
        Caption(String name, int from, int to) { this.name = name; this.from = from; this.to = to; }
    }
    static final class Track {
        /** 路線に加えた線路の番号(Route.tracks()の並び)と、x・zを順に並べた通り道です。 */
        final int part;
        final double[] points;
        /** 線路を加えた区間の種類です。 */
        final Route.Lane lane;
        Track(int part, double[] points, Route.Lane lane) { this.part = part; this.points = points; this.lane = lane; }
    }
    /** 地図上の1つの駅です。乗り入れる路線ごとの点を持ち、離れた乗り場は細い線でつないで描きます。 */
    static final class Station {
        final Route.Stop stop;
        final List<Line> lines = new ArrayList<Line>();
        final List<Integer> points = new ArrayList<Integer>();
        /** linesと同じ順の、路線ごとの駅です。 */
        final List<Route.Stop> stops = new ArrayList<Route.Stop>();
        /** 線路のある区間に接しているか、路線の端か、です。 */
        boolean built, terminal;
        int routes;
        /** linesと同じ順の、線路のある区間に接しているか、路線の端か、です。 */
        private final List<Boolean> builts = new ArrayList<Boolean>(), ends = new ArrayList<Boolean>();
        /** 描かない路線も含めた駅です。線路のない区間も描くときは、自分自身です。 */
        Station whole = this;
        Station(Route.Stop stop) { this.stop = stop; }
        private void add(Station from, int i) {
            lines.add(from.lines.get(i)); points.add(from.points.get(i)); stops.add(from.stops.get(i)); builts.add(from.builts.get(i)); ends.add(from.ends.get(i));
        }
        private void count() {
            Set<Route> set = new HashSet<Route>();
            for (Line line : lines) set.add(line.route);
            routes = set.size(); built = builts.contains(true); terminal = ends.contains(true);
        }
        /** この駅で線を描く路線だけの駅です。 */
        private Station visible() {
            Station result = new Station(stop);
            for (int i = 0; i < lines.size(); i++) if (builts.get(i)) result.add(this, i);
            result.whole = this; result.count();
            return result;
        }
        /** 同じ名前で、この駅のどれかの乗り場から近ければ、1つの駅としてつなぎます。名前のない駅は、同じ位置だけです。 */
        boolean joins(Route.Stop other) {
            if (stop.split != other.split) return false;
            for (Route.Stop each : stops) if (length(each.x - other.x, each.z - other.z) <= (other.name.isEmpty() ? 1 : COMPLEX)) return true;
            return false;
        }
        /** 印を置く、線の上の位置です。乗り場の位置(points)を、印が線路に直角になるよう線に沿ってずらしたものです。 */
        double[] marks;
        double x(int i) { return value(lines.get(i).x, marks[i]); }
        double z(int i) { return value(lines.get(i).z, marks[i]); }
        double ox(int i) { return value(lines.get(i).ox, marks[i]); }
        double oz(int i) { return value(lines.get(i).oz, marks[i]); }
        int priority() { return routes * 4 + (terminal ? 2 : 0) + (built ? 1 : 0); }
    }
    final List<Line> lines = new ArrayList<Line>();
    final List<Station> stations = new ArrayList<Station>();

    static RouteLayout create(List<Route> routes, RouteFinder finder) { return create(routes, finder, null); }
    static RouteLayout create(List<Route> routes, RouteFinder finder, RouteCoverage coverage) { return arrange(prepare(routes, finder, coverage), 12, null); }
    /** 路線ごとの線を求めます。ほかの路線の影響は受けません。 */
    static List<Line> prepare(List<Route> routes, RouteFinder finder, RouteCoverage coverage) {
        List<Line> result = new ArrayList<Line>();
        Map<Route, List<Section>> sections = new IdentityHashMap<Route, List<Section>>();
        List<Shared> shared = new ArrayList<Shared>();
        for (Route route : share(routes, coverage, sections, shared)) {
            RouteCoverage.Shape shape = coverage == null ? null : coverage.find(route.shape);
            Line line;
            if (shape != null && route.stops.size() > 1) line = rails(trim(follow(route, route.stops, shape)), shape, finder, coverage);
            else {
                List<RouteFinder.Segment> segments = finder.find(route.stops, route.loop);
                if (segments.isEmpty()) continue;
                line = trim(sample(route, route.stops, segments));
            }
            caption(line, sections.get(route));
            List<Line> own = new ArrayList<Line>();
            own.add(line);
            center(line, route.spans, finder);
            if (route.apart) { line.junctions = junctions(finder.find(route.stops, route.loop), route.spans, finder); line.beside = finder.junctions(line.x, line.z, BESIDE); }
            for (Route.Part part : route.parts) if (part.kind == Route.Kind.BRANCH) {
                RouteCoverage.Shape branch = coverage == null ? null : coverage.find(part.shape);
                List<RouteFinder.Segment> segments = branch != null ? null : finder.find(part.points, false);
                if (branch == null && segments.isEmpty()) continue;
                Line added = join(branch != null ? rails(follow(route, part.points, branch), branch, finder, coverage) : sample(route, part.points, segments), line);
                added.part = own.size(); added.captions.add(new Caption(route.name, 0, added.x.length - 1));
                own.add(added);
            }
            for (int s = 0; s < route.spans.size(); s++) if (route.spans.get(s).lane == Route.Lane.SPLIT) for (int t = 0; t < route.spans.get(s).tracks.size(); t++) {
                Route.Part track = route.spans.get(s).tracks.get(t);
                List<RouteFinder.Segment> segments = finder.find(pinned(track.points), false);
                if (segments.isEmpty()) continue;
                Line added = sample(route, track.points, segments);
                center(added, track.spans, finder);
                if (route.apart) added.junctions = junctions(segments, track.spans, finder);
                join(added, line);
                added.span = s; added.track = t; added.part = own.size(); added.captions.add(new Caption(route.name, 0, added.x.length - 1));
                own.add(added);
            }
            for (Line part : own) {
                int count = part.x.length;
                if (part.shiftX == null) { part.shiftX = new double[count]; part.shiftZ = new double[count]; }
                part.baseX = new double[count]; part.baseZ = new double[count];
                for (int i = 0; i < count; i++) { part.baseX[i] = part.x[i] - part.shiftX[i]; part.baseZ[i] = part.z[i] - part.shiftZ[i]; }
            }
            for (Line part : own) { part.bentX = part.x.clone(); part.bentZ = part.z.clone(); }
            // 交差や並走で線路と少し重なっただけの路線を、開通した区間として描かないようにします。
            boolean opened = opened(own);
            for (Line part : own) { part.whole = new boolean[part.built.length]; Arrays.fill(part.whole, opened); if (!opened) Arrays.fill(part.built, false); }
            result.addAll(own);
        }
        open(result, shared);
        return result;
    }
    /** 加えた線路の点です。駅も線路の上に置くため、線路の指定(経由点)と同じ狭い範囲で探し、駅で別の線路へ移らないようにします。 */
    static List<Route.Stop> pinned(List<Route.Stop> points) {
        List<Route.Stop> result = new ArrayList<Route.Stop>();
        for (Route.Stop point : points) result.add(new Route.Stop("", point.x, point.z, true));
        return result;
    }
    /** たどる線路と、区間に加えた対の線路の分岐点です。 */
    /** 線路に点を置くとき、分岐点に吸い付ける範囲の、路線の線からの距離(ブロック)です。 */
    private static final double BESIDE = 48;
    private static List<double[]> junctions(List<RouteFinder.Segment> path, List<Route.Span> spans, RouteFinder finder) {
        List<double[]> result = new ArrayList<double[]>(finder.junctions(path));
        for (Route.Span span : spans) {
            if (span.lane == Route.Lane.SPLIT) for (Route.Span inner : span.spans) for (Route.Part part : inner.tracks) result.addAll(finder.junctions(finder.find(pinned(part.points), false)));
            else for (Route.Part part : span.tracks) result.addAll(finder.junctions(finder.find(pinned(part.points), false)));
        }
        return result;
    }
    /** 線を1本にまとめた区間です。mainの線の、始めからuntilの駅までに、otherの路線も通ります。 */
    private static final class Shared {
        final Route main, other;
        final String until;
        Shared(Route main, Route other, String until) { this.main = root(main); this.other = root(other); this.until = until; }
    }
    private static Route root(Route route) { return route.source == null ? route : route.source; }
    /** まとめた区間にだけ線路がある路線も開通した路線とし、開通した路線が通るまとめた区間は、線を持つ路線が未開通でも描きます。 */
    private static void open(List<Line> lines, List<Shared> shared) {
        Set<Route> opened = Collections.newSetFromMap(new IdentityHashMap<Route, Boolean>());
        for (Line line : lines) if (line.whole.length > 0 && line.whole[0]) opened.add(root(line.route));
        for (Shared each : shared) for (Line line : lines) {
            int end = root(line.route) == each.main && line.part == 0 ? end(line, each.until) : -1;
            if (end >= 0 && opened(Collections.singletonList(line), end)) opened.add(each.other);
        }
        for (Line line : lines) {
            if (opened.contains(root(line.route))) Arrays.fill(line.whole, true);
            else if (line.part == 0) for (Shared each : shared) if (root(line.route) == each.main && opened.contains(each.other)) Arrays.fill(line.whole, 0, Math.max(0, end(line, each.until)), true);
        }
    }
    private static int end(Line line, String until) {
        for (int i = 0; i < line.list.size(); i++) if (line.list.get(i).name.equals(until)) return line.stops[i];
        return -1;
    }
    /** 始めの駅か前の区間の終わりから、この駅までを1本にまとめた区間です。 */
    private static final class Section {
        final String until;
        final List<String> names = new ArrayList<String>();
        Section(String until, String name) { this.until = until; names.add(name); }
    }
    /** 同じ線路を使う路線をまとめます。線を描く路線だけを返し、まとめた区間はsectionsへ入れます。分かれる路線は、分かれた後だけの写しになります。 */
    private static List<Route> share(List<Route> routes, RouteCoverage coverage, Map<Route, List<Section>> sections, List<Shared> shared) {
        List<Route> result = new ArrayList<Route>(routes);
        if (coverage != null) for (String[] rule : RouteCatalog.SHARED) {
            Route main = null;
            Section section = null;
            for (int name = 1; name < rule.length; name++) {
                int index = -1;
                for (int i = 0; i < result.size() && index < 0; i++) if (!result.get(i).apart && result.get(i).shape.equals(rule[name])) index = i;
                if (index < 0) continue;
                Route other = result.get(index);
                if (main == null) { main = other; continue; }
                // まとめる区間の駅が揃っていないときは、別々の線のままにします。
                int split = split(main, other, rule[0]);
                if (split < 1) continue;
                if (section == null) {
                    section = new Section(rule[0], main.name);
                    sections.computeIfAbsent(main, key -> new ArrayList<Section>()).add(section);
                }
                section.names.add(other.name);
                shared.add(new Shared(main, other, rule[0]));
                if (split == other.stops.size() - 1) result.remove(index); else result.set(index, cut(other, split, coverage));
            }
        }
        return result;
    }
    /** まとめる区間の終わりの駅の番号です。片方にしかない駅があれば-1です。 */
    private static int split(Route main, Route other, String until) {
        Set<String> names = new HashSet<String>();
        for (Route.Stop stop : main.stops) names.add(stop.name);
        for (int i = 0; i < other.stops.size(); i++) {
            Route.Stop stop = other.stops.get(i);
            if (!stop.via && !names.contains(stop.name)) return -1;
            if (stop.name.equals(until)) return i;
        }
        return -1;
    }
    private static Route cut(Route route, int split, RouteCoverage coverage) {
        Route result = route.copy();
        result.source = route.source == null ? route : route.source;
        result.stops = new ArrayList<Route.Stop>(route.stops.subList(split, route.stops.size()));
        RouteCoverage.Shape shape = coverage.find(result.shape);
        return result;
    }
    private static int near(RouteCoverage.Shape shape, double x, double z) {
        int result = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < shape.x.length; i++) {
            double distance = length(shape.x[i] - x, shape.z[i] - z);
            if (distance < best) { best = distance; result = i; }
        }
        return result;
    }
    /** 線の表記を区間ごとに決めます。名前を付け直した路線は、その名前だけを使います。 */
    private static void caption(Line line, List<Section> shared) {
        Route route = line.route;
        int last = line.x.length - 1;
        String[] section = RouteCatalog.caption(route.shape);
        if (shared != null) {
            int start = 0;
            for (Section each : shared) {
                int end = start;
                for (int i = 0; i < line.list.size(); i++) if (line.list.get(i).name.equals(each.until)) end = i == line.list.size() - 1 ? last : line.stops[i] - 1;
                String name = RouteCatalog.join(each.names);
                // 同じ名前の区間が続くときは、1つにつなぎます。
                Caption before = line.captions.isEmpty() ? null : line.captions.get(line.captions.size() - 1);
                if (before != null && before.name.equals(name)) { line.captions.remove(before); start = before.from; }
                line.captions.add(new Caption(name, start, end));
                start = end + 1;
            }
            if (start <= last) line.captions.add(new Caption(route.name, start, last));
        } else if (section != null && route.name.equals(route.shape)) {
            int from = -1, to = last;
            for (int i = 0; i < line.list.size(); i++) if (line.list.get(i).name.equals(section[1])) from = line.stops[i]; else if (line.list.get(i).name.equals(section[2])) to = line.stops[i];
            if (from > 0) line.captions.add(new Caption(section.length > 4 && from < to ? section[4] : route.name, 0, from));
            if (from >= 0 && from < to) line.captions.add(new Caption(section[3], from == 0 ? 0 : from + 1, to));
        }
        if (line.captions.isEmpty()) line.captions.add(new Caption(route.name, 0, last));
    }
    /** 並べ方を計算する線の幅(ブロック)です。段階の間は1.41倍ずつです。 */
    static double width(int level) { return Math.pow(2, level / 2.0); }
    /** 線の幅が地図の上でwidthブロックのとき、線が重ならない一番小さい段階です。 */
    static int level(double width) { return Math.max(0, Math.min(LEVELS - 1, (int) Math.ceil(Math.log(width) / Math.log(2) * 2 - 1e-9))); }
    /** 幅がwidthブロックの線が重ならないよう、並走する路線を横へ逃がします。aloneの路線は動かさず、ほかの路線にも影響させません。 */
    static RouteLayout arrange(List<Line> prepared, double width, Route alone) { return arrange(prepared, width, alone, true); }
    /** 開通した路線の全線を、線路のある区間とみなした線です。未開通の路線は、線路のない線のままです。 */
    static List<Line> whole(List<Line> prepared) {
        List<Line> result = new ArrayList<Line>();
        for (Line line : prepared) { Line copy = line.copy(); copy.built = line.whole; result.add(copy); }
        return result;
    }
    /** 線路のない区間を描かない(unbuiltがfalse)ときは、描く線だけを並べ、駅の印も描く線だけで作ります。 */
    static RouteLayout arrange(List<Line> prepared, double width, Route alone, boolean unbuilt) {
        RouteLayout result = new RouteLayout();
        List<Integer> groups = new ArrayList<Integer>();
        int group = -1;
        Route previous = null;
        for (Line line : prepared) {
            if (line.route != previous) { group++; previous = line.route; }
            result.lines.add(line.copy());
            groups.add(alone != null && line.route.source == alone ? -1 : group);
        }
        RouteSpreader.spread(result.lines, groups, width, unbuilt);
        for (Line line : result.lines) bounds(line);
        result.collectStations();
        if (!unbuilt) {
            List<Station> all = new ArrayList<Station>(result.stations);
            result.stations.clear();
            for (Station station : all) if (station.built) result.stations.add(station.visible());
        }
        for (Station station : result.stations) StationMarks.align(station);
        // 環状でない路線の端の駅で、印を線の内側へずらしたときは、印から外の線を描きません。
        for (Station station : result.stations) for (int i = 0; i < station.lines.size(); i++) {
            Line line = station.lines.get(i);
            if (line.part != 0 || line.route.loop) continue;
            int point = station.points.get(i), last = line.x.length - 1;
            if (point == 0) line.drawFrom = Math.max(line.drawFrom, station.marks[i]);
            else if (point == last) line.drawTo = Math.min(line.drawTo, station.marks[i]);
        }
        return result;
    }
    /** 区間の始めと終わりの、線の点の番号です。区間ごとに{始め, 終わり}を返します。 */
    static int[][] spans(Line line) { return spans(line, line.route.spans, 0, line.x.length - 1); }
    /** 線のfromからlastまでを区切る区間の、始めと終わりの点の番号です。 */
    static int[][] spans(Line line, List<Route.Span> spans, int from, int last) {
        int[][] result = new int[spans.size()][];
        for (int s = 0; s < spans.size(); s++) {
            Route.Stop end = spans.get(s).end;
            int to = end != null && s < spans.size() - 1 ? nearest(line, from, last, end.x, end.z) : last;
            result[s] = new int[] {from, to};
            from = to;
        }
        return result;
    }
    /** 線のfromからlastまでで、指定した位置に一番近い点の番号です。 */
    static int nearest(Line line, int from, int last, double x, double z) {
        double best = Double.MAX_VALUE;
        int result = last;
        for (int i = from; i <= last; i++) {
            double distance = length(line.x[i] - x, line.z[i] - z);
            if (distance < best) { best = distance; result = i; }
        }
        return result;
    }
    /** 線のfromからlastまでを区切る区間を、指定した位置で分けます。端や区間の境のすぐ近くなら、分けずにfalseを返します。 */
    static boolean cut(Line line, List<Route.Span> spans, int from, int last, double x, double z) {
        List<Route.Span> list = spans.isEmpty() ? java.util.Collections.singletonList(new Route.Span(null, Route.Lane.SINGLE)) : spans;
        int at = nearest(line, from, last, x, z);
        int[][] ranges = spans(line, list, from, last);
        for (int s = 0; s < ranges.length; s++) {
            if (at > ranges[s][1]) continue;
            for (int end : ranges[s]) if (length(line.x[end] - x, line.z[end] - z) < STEP * 2) return false;
            Route.Span back = list.get(s), front = new Route.Span(new Route.Stop("", x, z, true), back.lane);
            for (Route.Part track : back.tracks) front.tracks.add(track.copy());
            if (spans.isEmpty()) spans.add(back);
            spans.add(s, front);
            return true;
        }
        return false;
    }
    /** 複線の端で、対の線路との中間から元の線路へ滑らかに戻す長さ(ブロック)です。 */
    private static final double RAMP = 32;
    /**
     * 複線の区間で、線がたどる線路と対の線路の中間へ線を寄せます。対の線路が見つからない所は、端から滑らかに戻す部分のほかは動かしません。
     * 線路がたどる線路と対の線路の両方を加えていても、外側の2本の中間になります。
     * spansは線を区切る区間です。上下線分離の区間では、たどる線路の中の区間も同じように扱います。
     */
    private static void center(Line line, List<Route.Span> spans, RouteFinder finder) {
        if (spans.isEmpty()) return;
        Sides sides = new Sides(line);
        int[][] ranges = spans(line, spans, 0, line.x.length - 1);
        for (int s = 0; s < ranges.length; s++) {
            Route.Span span = spans.get(s);
            sides.add(span, ranges[s], finder);
            if (span.lane != Route.Lane.SPLIT) continue;
            int[][] inner = spans(line, span.spans, ranges[s][0], ranges[s][1]);
            for (int i = 0; i < inner.length; i++) sides.add(span.spans.get(i), inner[i], finder);
        }
        sides.apply();
    }
    /** 線の点ごとの、対の線路までの横のずれです。 */
    private static final class Sides {
        final Line line;
        final int count;
        final double[] nx, nz, low, high;
        final boolean[] found;
        final List<Route.Part> tracks;
        Sides(Line line) {
            this.line = line; count = line.x.length; tracks = line.route.tracks();
            nx = new double[count]; nz = new double[count]; low = new double[count]; high = new double[count]; found = new boolean[count];
            for (int i = 0; i < count; i++) { double[] normal = normal(line.x, line.z, i); nx[i] = normal[0]; nz[i] = normal[1]; }
        }
        void add(Route.Span span, int[] range, RouteFinder finder) {
            for (Route.Part part : span.tracks) {
                Map<Long, List<double[]>> grid = new HashMap<Long, List<double[]>>();
                for (RouteFinder.Segment segment : finder.find(pinned(part.points), false)) {
                    if (!segment.built) continue;
                    line.tracks.add(new Track(tracks.indexOf(part), segment.points, span.lane));
                    sampleTrack(segment.points, TRACK_REACH, grid);
                }
                if (span.lane != Route.Lane.DOUBLE) continue;
                for (int i = range[0]; i <= range[1]; i++) {
                    double side = side(grid, TRACK_REACH, line.x[i], line.z[i], nx[i], nz[i]);
                    if (Double.isNaN(side)) continue;
                    found[i] = true; low[i] = Math.min(low[i], side); high[i] = Math.max(high[i], side);
                }
            }
        }
        void apply() {
            double[] before = near(true), after = near(false), side = new double[count];
            for (int i = 0; i < count; i++) {
                if (found[i]) { side[i] = (low[i] + high[i]) / 2; continue; }
                double a = ease(before[i]), b = ease(after[i]), sum = Math.max(1, a + b);
                side[i] = (a * edge(i, -1) + b * edge(i, 1)) / sum;
            }
            for (int i = 0; i < count; i++) {
                line.x[i] += nx[i] * side[i]; line.z[i] += nz[i] * side[i];
                if (!found[i]) continue;
                line.built[i] = true;
                // 対の線路との中間が、そのまま基準の線になります。
                if (line.shiftX != null) line.shiftX[i] = line.shiftZ[i] = 0;
            }
        }
        /** 寄せた点までの、線に沿った長さです。forwardなら始めの側の点、それ以外は終わりの側の点までです。 */
        private double[] near(boolean forward) {
            double[] result = new double[count];
            double distance = RAMP;
            for (int n = 0; n < count; n++) {
                int i = forward ? n : count - 1 - n, last = forward ? i - 1 : i + 1;
                if (n > 0) distance += length(line.x[i] - line.x[last], line.z[i] - line.z[last]);
                if (found[i]) distance = 0;
                result[i] = distance;
            }
            return result;
        }
        private static double ease(double distance) { double t = Math.max(0, 1 - distance / RAMP); return t * t * (3 - 2 * t); }
        /** stepの向きで最初に見つかる、寄せた点のずれです。戻す長さより遠ければ0です。 */
        private double edge(int i, int step) {
            double passed = 0;
            for (int k = i + step; k >= 0 && k < count; k += step) {
                passed += length(line.x[k] - line.x[k - step], line.z[k] - line.z[k - step]);
                if (passed >= RAMP) return 0;
                if (found[k]) return (low[k] + high[k]) / 2;
            }
            return 0;
        }
    }
    /** 分岐の端が本線の近くにあれば、本線の点までつなぎます。 */
    private static Line join(Line line, Line main) {
        for (int end = 0; end < 2; end++) {
            int count = line.x.length, at = end == 0 ? 0 : count - 1, best = -1;
            double distance = JOIN;
            for (int i = 0; i < main.x.length; i++) {
                double value = length(main.x[i] - line.x[at], main.z[i] - line.z[at]);
                if (value < distance) { distance = value; best = i; }
            }
            if (best < 0) continue;
            int shift = end == 0 ? 1 : 0, added = end == 0 ? 0 : count;
            double[] x = new double[count + 1], z = new double[count + 1];
            boolean[] built = new boolean[count + 1];
            System.arraycopy(line.x, 0, x, shift, count); System.arraycopy(line.z, 0, z, shift, count); System.arraycopy(line.built, 0, built, shift, count);
            x[added] = main.x[best]; z[added] = main.z[best];
            if (end == 0) { built[0] = built[1]; line.joinStart = best; for (int i = 0; i < line.stops.length; i++) line.stops[i]++; }
            else { built[count - 1] = count > 1 && built[count - 2]; line.joinEnd = best; }
            if (line.shiftX != null) {
                double[] shiftX = new double[count + 1], shiftZ = new double[count + 1];
                System.arraycopy(line.shiftX, 0, shiftX, shift, count); System.arraycopy(line.shiftZ, 0, shiftZ, shift, count);
                line.shiftX = shiftX; line.shiftZ = shiftZ;
            }
            line.x = x; line.z = z; line.built = built; line.ox = new float[count + 1]; line.oz = new float[count + 1];
        }
        return line;
    }
    /** 直す前の線の上で、指定した位置に一番近い点です。線の番号と点の番号を返します。 */
    static int[] nearest(List<Line> lines, double x, double z) {
        int[] result = null;
        double best = Double.MAX_VALUE;
        for (int l = 0; l < lines.size(); l++) {
            Line line = lines.get(l);
            for (int i = 0; i < line.baseX.length; i++) {
                double distance = length(line.baseX[i] - x, line.baseZ[i] - z);
                if (distance < best) { best = distance; result = new int[] {l, i}; }
            }
        }
        return result;
    }
    private static double[] normal(double[] x, double[] z, int i) {
        int a = Math.max(0, i - 1), b = Math.min(x.length - 1, i + 1);
        double dx = x[b] - x[a], dz = z[b] - z[a], length = Math.max(1e-6, length(dx, dz));
        return new double[] {-dz / length, dx / length};
    }
    private static void sampleTrack(double[] p, double cell, Map<Long, List<double[]>> grid) {
        for (int i = 2; i < p.length; i += 2) {
            double dx = p[i] - p[i - 2], dz = p[i + 1] - p[i - 1], length = length(dx, dz);
            if (length < 1e-6) continue;
            int steps = (int) Math.ceil(length / STEP);
            for (int step = 0; step <= steps; step++) {
                double[] point = {p[i - 2] + dx * step / steps, p[i - 1] + dz * step / steps, dx / length, dz / length};
                long key = cell(point[0], point[1], cell);
                List<double[]> list = grid.get(key);
                if (list == null) grid.put(key, list = new ArrayList<double[]>());
                list.add(point);
            }
        }
    }
    /** 線の点から、横を並走する線路までのずれです。なければNaNを返します。 */
    private static double side(Map<Long, List<double[]>> grid, double reach, double lineX, double lineZ, double nx, double nz) {
        double best = reach, side = Double.NaN;
        for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
            List<double[]> list = grid.get(cell(lineX + cx * reach, lineZ + cz * reach, reach));
            if (list != null) for (double[] point : list) {
                double x = point[0] - lineX, z = point[1] - lineZ, distance = length(x, z);
                // 線路の端より先と、交差する線路は使いません。
                if (distance >= best || Math.abs(x * nz - z * nx) > STEP || Math.abs(point[2] * nz - point[3] * nx) < 0.8) continue;
                // 線路の点との前後のずれの分を、線路の向きに沿って補います。
                double along = (x * nz - z * nx) / (point[2] * nz - point[3] * nx);
                best = distance; side = (x - point[2] * along) * nx + (z - point[3] * along) * nz;
            }
        }
        return side;
    }
    /** 線路のある区間とみなす、駅の間の点の割合です。記録の抜けによる小さな切れ目は許します。 */
    static final double OPENED = 0.9;
    static boolean opened(List<Line> lines) { return opened(lines, Integer.MAX_VALUE); }
    /** 隣り合う駅の間を、limitの点までに1つでも線路がつないでいるかどうかです。経由点は駅に数えません。 */
    private static boolean opened(List<Line> lines, int limit) {
        for (Line line : lines) {
            int previous = -1;
            for (int i = 0; i < line.stops.length; i++) {
                // 環状の路線は、最後に始めの駅へ戻ります。
                Route.Stop stop = line.list.get(i % line.list.size());
                if (stop.via) continue;
                int at = Math.max(0, Math.min(line.built.length - 1, line.stops[i]));
                if (previous >= 0 && at != previous && line.stops[i] <= limit) {
                    int from = Math.min(previous, at), to = Math.max(previous, at), count = 0;
                    for (int k = from; k < to; k++) if (line.built[k]) count++;
                    if (count >= (to - from) * OPENED) return true;
                }
                previous = at;
            }
        }
        return false;
    }
    /** 実在の路線の形をそのまま使い、駅を線の上の一番近い点に置きます。端の駅を消した路線は、残った駅までの線にします。 */
    /**
     * 環状でない路線の線を、名前のある最初と最後の駅で切ります。実在の路線の端には、ほかの路線と合流する点が名前のない経由点として残るため、
     * そのままでは端の駅より先へ線が伸びます。端の外の経由点は、切った端の点に置きます。
     */
    static Line trim(Line line) {
        if (line.route.loop || line.list != line.route.stops) return line;
        int a = -1, b = -1;
        for (int i = 0; i < line.list.size(); i++) if (!line.list.get(i).via) { if (a < 0) a = i; b = i; }
        if (a < 0 || a == b) return line;
        int from = Math.min(line.stops[a], line.stops[b]), to = Math.max(line.stops[a], line.stops[b]);
        if (from == 0 && to == line.x.length - 1) return line;
        line.x = Arrays.copyOfRange(line.x, from, to + 1); line.z = Arrays.copyOfRange(line.z, from, to + 1);
        line.built = Arrays.copyOfRange(line.built, from, to + 1);
        line.ox = new float[line.x.length]; line.oz = new float[line.x.length];
        for (int i = 0; i < line.stops.length; i++) line.stops[i] = Math.max(0, Math.min(to - from, line.stops[i] - from));
        return line;
    }
    private static Line follow(Route route, List<Route.Stop> list, RouteCoverage.Shape shape) {
        Line line = new Line(route, list);
        int size = list.size(), first = shape.x.length - 1, last = 0;
        line.stops = new int[size];
        for (int i = 0; i < size; i++) {
            Route.Stop stop = list.get(i);
            double best = Double.MAX_VALUE;
            for (int k = 0; k < shape.x.length; k++) {
                double distance = length(shape.x[k] - stop.x, shape.z[k] - stop.z);
                if (distance < best) { best = distance; line.stops[i] = k; }
            }
            first = Math.min(first, line.stops[i]); last = Math.max(last, line.stops[i]);
        }
        if (route.loop && list == route.stops || last == first) { first = 0; last = shape.x.length - 1; }
        for (int i = 0; i < size; i++) line.stops[i] -= first;
        line.x = Arrays.copyOfRange(shape.x, first, last + 1); line.z = Arrays.copyOfRange(shape.z, first, last + 1);
        line.built = Arrays.copyOfRange(shape.built, first, last + 1);
        line.ox = new float[line.x.length]; line.oz = new float[line.x.length];
        return line;
    }
    /**
     * 実際の線形の線を、記録した線路が駅の間をつないでいる区間だけ、その線路に沿わせます。点の数と番号は変えません。
     * 線路のない区間は実際の線形のままにし、境では、動かした距離の5倍ほどをかけて滑らかに戻します。
     */
    private static Line rails(Line line, RouteCoverage.Shape shape, RouteFinder finder, RouteCoverage coverage) {
        int last = line.x.length - 1, size = line.stops.length;
        if (last < 1 || size < 2) return line;
        boolean loop = line.route.loop && line.list == line.route.stops && size > 2;
        double[] shiftX = new double[last + 1], shiftZ = new double[last + 1];
        boolean[] placed = new boolean[last + 1], built = line.built.clone();
        List<RouteFinder.Segment> segments = finder.find(line.list, loop);
        List<double[]> jumps = new ArrayList<double[]>();
        for (int s = 0; s < segments.size(); s++) {
            RouteFinder.Segment segment = segments.get(s);
            int from = line.stops[s], to = line.stops[(s + 1) % size], direction = to < from ? -1 : 1, steps = Math.abs(to - from);
            if (loop && s == size - 1) { direction = line.stops[1] < line.stops[0] ? -1 : 1; steps = Math.floorMod((to - from) * direction, last); }
            if (!segment.built || steps == 0) continue;
            double[] p = segment.points, at = new double[p.length / 2];
            for (int i = 1; i < at.length; i++) at[i] = at[i - 1] + length(p[i * 2] - p[i * 2 - 2], p[i * 2 + 1] - p[i * 2 - 1]);
            double total = at[at.length - 1];
            // 大きく遠回りする線路は、別の路線を通っています。
            if (total > steps * STEP * 1.25 + 50 || total < steps * STEP * 0.6 - 50) continue;
            int[] index = new int[steps + 1];
            double[] x = new double[steps + 1], z = new double[steps + 1];
            for (int step = 0, k = 1; step <= steps; step++) {
                int i = from + step * direction;
                index[step] = loop ? Math.floorMod(i, last) : i;
                double wanted = total * step / steps;
                while (k < at.length - 1 && at[k] < wanted) k++;
                double length = at[k] - at[k - 1], t = length == 0 ? 0 : Math.max(0, Math.min(1, (wanted - at[k - 1]) / length));
                x[step] = p[k * 2 - 2] + (p[k * 2] - p[k * 2 - 2]) * t; z[step] = p[k * 2 - 1] + (p[k * 2 + 1] - p[k * 2 - 1]) * t;
            }
            if (!coverage.owns(shape, line, index, x, z)) continue;
            if (placed[index[0]]) jumps.add(new double[] {index[0], direction, x[0] - line.x[index[0]] - shiftX[index[0]], z[0] - line.z[index[0]] - shiftZ[index[0]]});
            boolean closes = loop && s == segments.size() - 1 && placed[index[steps]];
            if (closes) jumps.add(new double[] {index[steps], direction, shiftX[index[steps]] - x[steps] + line.x[index[steps]], shiftZ[index[steps]] - z[steps] + line.z[index[steps]]});
            for (int step = 0; step <= steps - (closes ? 1 : 0); step++) for (int i = index[step];; i = last) {
                shiftX[i] = x[step] - line.x[i]; shiftZ[i] = z[step] - line.z[i]; placed[i] = true;
                if (step < steps && length(shiftX[i], shiftZ[i]) > RouteCoverage.LOOSE) built[i] = true;
                if (!loop || i != 0 || i == last) break;
            }
        }
        // 駅で隣の線路へ移る所は、両側へ半分ずつ寄せて滑らかにつなぎます。
        for (double[] jump : jumps) for (int side = 0; side < 2; side++) {
            int fade = (int) Math.ceil(Math.max(2, length(jump[2], jump[3]) * 5 / STEP));
            for (int step = side; step < fade; step++) {
                int i = (int) (jump[0] + (side == 0 ? step : -step) * jump[1]);
                if (loop) i = Math.floorMod(i, last);
                if (i < 0 || i > last || !placed[i]) break;
                double weight = (side == 0 ? -0.5 : 0.5) * ease(1 - (double) step / fade);
                shiftX[i] += jump[2] * weight; shiftZ[i] += jump[3] * weight;
            }
        }
        double[][] end = {shiftX.clone(), shiftZ.clone()};
        for (int at = 0; at <= last; at++) if (placed[at]) for (int direction = -1; direction <= 1; direction += 2) {
            int fade = (int) Math.ceil(Math.max(2, length(end[0][at], end[1][at]) * 5 / STEP));
            for (int step = 1; step < fade; step++) {
                int i = at + step * direction;
                if (loop) i = Math.floorMod(i, last);
                if (i < 0 || i > last || placed[i]) break;
                double weight = ease(1 - (double) step / fade);
                shiftX[i] += end[0][at] * weight; shiftZ[i] += end[1][at] * weight;
            }
        }
        for (int i = 0; i <= last; i++) { line.x[i] += shiftX[i]; line.z[i] += shiftZ[i]; }
        if (loop) { line.x[last] = line.x[0]; line.z[last] = line.z[0]; shiftX[last] = shiftX[0]; shiftZ[last] = shiftZ[0]; }
        line.shiftX = shiftX; line.shiftZ = shiftZ; line.built = built;
        return line;
    }
    private static double ease(double t) { return t * t * (3 - 2 * t); }
    private static Line sample(Route route, List<Route.Stop> list, List<RouteFinder.Segment> segments) {
        Line line = new Line(route, list);
        List<double[]> points = new ArrayList<double[]>();
        List<Boolean> built = new ArrayList<Boolean>();
        line.stops = new int[segments.size() + 1];
        for (int s = 0; s < segments.size(); s++) {
            RouteFinder.Segment segment = segments.get(s);
            double[] p = segment.points;
            double total = 0;
            for (int i = 2; i < p.length; i += 2) total += length(p[i] - p[i - 2], p[i + 1] - p[i - 1]);
            int count = Math.max(1, (int) Math.round(total / STEP)), at = 2;
            double passed = 0;
            line.stops[s] = points.size();
            for (int step = 0; step < count; step++) {
                double wanted = total * step / count;
                while (at < p.length - 2 && passed + length(p[at] - p[at - 2], p[at + 1] - p[at - 1]) < wanted) { passed += length(p[at] - p[at - 2], p[at + 1] - p[at - 1]); at += 2; }
                double length = length(p[at] - p[at - 2], p[at + 1] - p[at - 1]), t = length == 0 ? 0 : Math.max(0, Math.min(1, (wanted - passed) / length));
                points.add(new double[] {p[at - 2] + (p[at] - p[at - 2]) * t, p[at - 1] + (p[at + 1] - p[at - 1]) * t});
                built.add(segment.built);
            }
            if (s == segments.size() - 1) { points.add(new double[] {p[p.length - 2], p[p.length - 1]}); built.add(false); }
        }
        int count = points.size();
        line.stops[segments.size()] = count - 1;
        line.x = new double[count]; line.z = new double[count]; line.ox = new float[count]; line.oz = new float[count]; line.built = new boolean[count];
        for (int i = 0; i < count; i++) { line.x[i] = points.get(i)[0]; line.z[i] = points.get(i)[1]; line.built[i] = built.get(i); }
        return line;
    }
    private static double value(double[] values, double at) {
        int i = (int) at;
        return i >= values.length - 1 ? values[values.length - 1] : values[i] + (values[i + 1] - values[i]) * (at - i);
    }
    private static double value(float[] values, double at) {
        int i = (int) at;
        return i >= values.length - 1 ? values[values.length - 1] : values[i] + (values[i + 1] - values[i]) * (at - i);
    }
    /** Math.hypotはJava 8で遅いため、桁あふれの心配がない座標ではこちらを使います。 */
    static double length(double x, double z) { return Math.sqrt(x * x + z * z); }
    /** 2つの座標を詰めた番号は、そのままではハッシュがほとんど同じ値になるため、重複しない別の番号へ混ぜます。 */
    static long mix(long key) { return key * 0x9E3779B97F4A7C15L; }
    static long cell(double x, double z, double size) { return mix((long) Math.floor(x / size) << 32 | (long) Math.floor(z / size) & 0xffffffffL); }
    private static void bounds(Line line) {
        for (int i = 0; i < line.x.length; i++) {
            line.minX = Math.min(line.minX, line.x[i]); line.maxX = Math.max(line.maxX, line.x[i]);
            line.minZ = Math.min(line.minZ, line.z[i]); line.maxZ = Math.max(line.maxZ, line.z[i]);
        }
        line.blocks = blocks(line);
    }
    private static double[][] blocks(Line line) {
        double[][] result = new double[(line.x.length + BLOCK - 2) / BLOCK][];
        for (int b = 0; b < result.length; b++) {
            double[] box = result[b] = new double[] {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (int i = b * BLOCK; i <= Math.min(line.x.length - 1, (b + 1) * BLOCK); i++) {
                box[0] = Math.min(box[0], line.x[i]); box[1] = Math.min(box[1], line.z[i]); box[2] = Math.max(box[2], line.x[i]); box[3] = Math.max(box[3], line.z[i]);
            }
        }
        return result;
    }
    /** 名前ごとの駅です。駅の数が多くても、同じ駅をすぐに探せます。 */
    private final Map<String, List<Station>> byName = new HashMap<String, List<Station>>();
    /** 「市ヶ谷」と「市ケ谷」のように、会社で表記の違う「ケ」は同じ字とみなします。 */
    private List<Station> named(String name) {
        name = name.replace('ケ', 'ヶ');
        List<Station> result = byName.get(name);
        if (result == null) byName.put(name, result = new ArrayList<Station>());
        return result;
    }
    private void collectStations() {
        for (Line line : lines) {
            List<Route.Stop> stops = line.list;
            for (int i = 0; i < stops.size(); i++) {
                Route.Stop stop = stops.get(i);
                if (stop.via) continue;
                Station station = null;
                List<Station> known = named(stop.name);
                for (int k = 0; k < known.size(); k++) if (known.get(k).joins(stop)) {
                    if (station == null) { station = known.get(k); continue; }
                    // この乗り場が間に入って近くなった駅は、1つにまとめます。
                    Station other = known.remove(k--);
                    stations.remove(other);
                    for (int from = 0; from < other.lines.size(); from++) station.add(other, from);
                }
                if (station == null) { stations.add(station = new Station(stop)); named(stop.name).add(station); }
                int point = line.stops[i];
                boolean closed = line.list == line.route.stops && line.route.loop && stops.size() > 2;
                station.lines.add(line); station.points.add(point); station.stops.add(stop);
                station.builts.add(line.built[point] || point > 0 && line.built[point - 1] || closed && i == 0 && line.x.length > 1 && line.built[line.x.length - 2]);
                station.ends.add(!closed && line.track < 0 && (i == 0 || i == stops.size() - 1));
            }
        }
        for (Station station : stations) station.count();
    }
}
