package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Mouse;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;

/** 路線の編集で、クリックやドラッグした位置から線路や点を探し、駅・経由点・区間の境を置いて動かします。 */
final class RouteEditPoints {
    static final int PICK_PIXELS = 14;
    /** 線から駅や区間の境の位置を探す距離と、点をつかめる距離です(画面のピクセル、GUI倍率1あたり)。 */
    static final double LINE_PIXELS = 12, GRAB_PIXELS = 6;
    /** 登録済みの駅は、この距離(ブロック)以内に線路がなければ置けません。 */
    private static final double RAIL_REACH = 64;
    /** 区間の境や線の端の、このブロック数より近くでは区間を分けません。 */
    private static final double CUT_GAP = RouteLayout.STEP * 2;
    /** カーソルの下の、地図の位置です。ボタンや編集の画面に隠れていればnullを返します。 */
    static double[] pointer(GuiMap map, double[] camera) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen == map ? !RailMapOverlay.reachable(map) : RouteEditor.covered == 0 || RouteEditor.masked || Mouse.getX() >= mc.displayWidth - RouteEditor.covered) return null;
        return MapCamera.world(camera, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
    }
    /** 編集中のクリックを受け取ります。座標は画面のピクセルです。 */
    static void clicked(GuiMap map, int x, int y) {
        double[] camera = MapCamera.camera(map), at = MapCamera.world(camera, x, y);
        double reach = MapCamera.reach(PICK_PIXELS / 1.5, camera[2]);
        if (RouteEditor.base == null) { click(RailMapOverlay.visibleLines(), at[0], at[1], reach, MapCamera.reach(LINE_PIXELS, camera[2])); return; }
        Route.Stop stop = pick(stations(true), at[0], at[1], reach);
        RouteAlignment previous = XaeroRails.routes.alignment;
        XaeroRails.routes.alignment = RouteAlignment.at(RouteEditor.base.x, RouteEditor.base.z, stop.x, stop.z, 1);
        XaeroRails.routes.relocate(RouteCatalog.get(), previous, XaeroRails.routes.alignment);
        XaeroRails.routes.alignment.save(XaeroRails.routes.alignmentFile());
        // 選ぶ前の位置で始めた計算の結果は使いません。
        RouteMap.job = null; RouteMap.coverage = null; RouteMap.surveyed = false; RouteEditor.base = null;
        RailMapOverlay.openCatalog();
    }
    /** 地図の位置をクリックしたときの編集です。railsは線路を、lineは路線の線を探す距離です。 */
    static void click(List<RailLine> lines, double x, double z, double rails, double line) {
        if (RouteEditor.mode == RouteEditor.Mode.SELECT) { choose(x, z, line); return; }
        if (RouteEditor.concealed || RouteEditor.mode == RouteEditor.Mode.MOVE) return;
        if (RouteEditor.mode == RouteEditor.Mode.STOPS) { station(lines, x, z, rails, line); return; }
        double[] point = candidate(lines, x, z, rails, line);
        if (point == null) { RouteEditor.notice = refusal(); return; }
        Route.Stop stop = new Route.Stop("", point[0], point[1], true);
        if (RouteEditor.mode == RouteEditor.Mode.VIA) {
            int at = position(point);
            if (at < 0) { RouteEditor.notice = "先に駅を2つ以上追加してください"; return; }
            RouteEditor.remember();
            RouteEditor.editing.stops.add(at, stop); RouteEditor.picked = stop;
        } else if (RouteEditor.mode == RouteEditor.Mode.TRACK) {
            RouteEditor.remember();
            List<Route.Part> tracks = RouteEditor.owner(true);
            if (RouteEditor.trackAt >= tracks.size()) { RouteEditor.trackAt = tracks.size(); tracks.add(new Route.Part(Route.Kind.TRACK)); }
            Route.Part track = tracks.get(RouteEditor.trackAt);
            List<Route.Stop> before = new ArrayList<Route.Stop>(track.points);
            insert(track.points, stop); RouteEditor.picked = stop;
            // 上下線分離の線路には、新しく並走するようになった路線の駅も置きます。
            if (RouteEditor.splitTrack() && track.points.size() > 1 && RouteMap.finder != null) TrackStations.add(RouteEditor.editing, RouteEditor.focus.span, track, before, RouteMap.finder);
        } else {
            RouteEditor.Focus at = RouteEditor.focus.chosen() ? RouteEditor.focus : nearest(x, z, line * 1.5);
            RouteEditor.remember();
            if (at == null || !cut(point, at)) { RouteEditor.history.pop(); RouteEditor.notice = "線路の端や、区間の境のすぐ近くでは分けられません"; return; }
            RouteEditor.focus = RouteEditor.Focus.NONE;
        }
        RouteEditor.notice = "";
        RouteEditor.save();
    }
    /** 駅を加える位置です。lineは加える先の線で、路線の端の先に加えるときはnullです。 */
    private static final class Spot {
        final double[] point;
        final RouteLayout.Line line;
        Spot(double[] point, RouteLayout.Line line) { this.point = point; this.line = line; }
    }
    /** 路線の線か反対の線路の近くなら、近い方の線の上です。どの線からも離れていれば、線路の上の、路線の端の先とします。 */
    private static Spot spot(List<RailLine> lines, double x, double z, double rails, double reach) {
        RouteLayout.Line best = null;
        double[] point = null;
        double least = reach;
        for (RouteLayout.Line each : RouteEditor.editedLines()) {
            if (each.part != 0 && each.track < 0) continue;
            // 反対の線路を路線の線へつないだ部分は、線路の上ではありません。
            int[] range = {each.joinStart >= 0 ? 1 : 0, each.x.length - (each.joinEnd >= 0 ? 2 : 1)};
            double[] found = on(each, range, x, z, least);
            if (found == null || best != null && RouteLayout.length(found[0] - x, found[1] - z) >= least) continue;
            best = each; point = found; least = RouteLayout.length(found[0] - x, found[1] - z);
        }
        int last = best == null ? 0 : best.x.length - 1;
        boolean beyond = best != null && best.part == 0 && !RouteEditor.editing.loop && (RouteLayout.length(best.x[0] - point[0], best.z[0] - point[1]) < 1 || RouteLayout.length(best.x[last] - point[0], best.z[last] - point[1]) < 1);
        if (best != null && !beyond) return new Spot(point, best);
        // 登録済みの駅の近くでは、その駅の横の線路に置きます。
        Route.Stop near = pick(stations(false), x, z, rails);
        double[] rail = near.via ? null : snap(lines, near.x, near.z, RAIL_REACH);
        if (rail == null) rail = snap(lines, x, z, rails);
        if (rail == null) return null;
        RouteLayout.Line main = main();
        if (main != null && !RouteEditor.editing.loop) {
            // 路線の途中と並ぶ別の線路をクリックしたときに、端の先の駅にしません。
            int at = RouteLayout.nearest(main, 0, main.x.length - 1, rail[0], rail[1]);
            if (at > 2 && at < main.x.length - 3 && RouteLayout.length(main.x[at] - rail[0], main.z[at] - rail[1]) < RAIL_REACH) return null;
        }
        return new Spot(rail, null);
    }
    /** クリックした位置に駅を加えます。駅の上なら、その駅を選びます。 */
    private static void station(List<RailLine> lines, double x, double z, double rails, double line) {
        RouteEditor.notice = "";
        Handle over = find(x, z, line / 2);
        if (over != null) { RouteEditor.picked = over.stop; return; }
        Spot spot = spot(lines, x, z, rails, line);
        if (spot == null) { RouteEditor.notice = refusal(); return; }
        Route.Stop stop = new Route.Stop("", spot.point[0], spot.point[1], false);
        List<Route.Stop> list = RouteEditor.editing.stops;
        int index;
        if (spot.line != null && spot.line.track >= 0) {
            if (spot.line.span >= RouteEditor.editing.spans.size() || spot.line.track >= RouteEditor.editing.spans.get(spot.line.span).tracks.size()) return;
            list = RouteEditor.editing.spans.get(spot.line.span).tracks.get(spot.line.track).points;
            name(stop);
            if (!stop.name.isEmpty()) for (Route.Stop other : list) if (stop.sameStation(other)) { RouteEditor.notice = stop.name + "はこの線路に追加済みです。「駅を移動」で動かせます"; return; }
            index = slot(spot.line, list, stop);
        } else {
            // 登録済みの駅の近くでは、その駅の名前と読みを使います。
            Route.Stop near = pick(stations(false), x, z, rails);
            if (!near.via) { stop.name = near.name; stop.kana = near.kana; stop.roman = near.roman; }
            index = spot.line != null ? slot(spot.line, list, stop) : list.size() > 1 && !RouteEditor.editing.loop && distance(list.get(0), stop) < distance(list.get(list.size() - 1), stop) ? 0 : list.size();
            for (int side = index - 1; side <= index; side++) if (side >= 0 && side < list.size() && !stop.name.isEmpty() && stop.sameStation(list.get(side))) { RouteEditor.notice = "同じ駅は続けて追加できません"; return; }
        }
        RouteEditor.remember();
        list.add(index, stop);
        RouteEditor.picked = stop;
        RouteEditor.save();
    }
    /** 線の上の点を入れる、駅か点の並びの中の位置です。 */
    private static int slot(RouteLayout.Line line, List<Route.Stop> list, Route.Stop stop) {
        int count = 0;
        if (line.list.size() == list.size()) {
            int at = RouteLayout.nearest(line, 0, line.x.length - 1, stop.x, stop.z);
            while (count < list.size() && line.stops[count] <= at) count++;
        } else {
            // 線の計算が終わる前に続けて加えたときは、遠回りが一番短い所へ入れます。
            List<Route.Stop> copy = new ArrayList<Route.Stop>(list);
            insert(copy, stop);
            count = copy.indexOf(stop);
        }
        return Math.max(1, Math.min(list.size() - (list == RouteEditor.editing.stops && RouteEditor.editing.loop ? 0 : 1), count));
    }
    /** もう片方の線路の駅に、路線の同じ駅の名前と読みを付けます。近くになければ、ほかの路線の駅を使い、それもなければ名前のない駅にします。 */
    private static void name(Route.Stop stop) {
        List<Route.Stop> own = new ArrayList<Route.Stop>();
        for (Route.Stop each : RouteEditor.editing.stops) if (!each.via && !each.name.isEmpty()) own.add(each);
        // 200ブロック以内なら、同じ駅として名前の変更も揃います。
        Route.Stop near = pick(own, stop.x, stop.z, 200);
        if (near.via) near = pick(stations(false), stop.x, stop.z, 32);
        if (!near.via) { stop.name = near.name; stop.kana = near.kana; stop.roman = near.roman; }
    }
    /** クリックすると点を置く位置です。置けない所ではnullを返します。描画では、この位置をカーソルに合わせて示します。 */
    static double[] candidate(List<RailLine> lines, double x, double z, double rails, double line) {
        aligned = null;
        if (RouteEditor.mode == RouteEditor.Mode.SELECT || RouteEditor.mode == RouteEditor.Mode.MOVE || RouteEditor.concealed) return null;
        if (RouteEditor.mode == RouteEditor.Mode.STOPS) { Spot spot = spot(lines, x, z, rails, line); return spot == null ? null : spot.point; }
        if (RouteEditor.mode == RouteEditor.Mode.CUT) {
            RouteEditor.Focus at = RouteEditor.focus.chosen() ? RouteEditor.focus : nearest(x, z, line * 1.5);
            if (at == null) return null;
            for (RouteLayout.Line each : RouteEditor.editedLines()) {
                int[] range = range(each, at, false);
                if (range == null) continue;
                // 線路の分岐点の近くでは、分岐点に吸い付けます。
                double[] junction = nearest(junctions(each, range), x, z, line * 1.5), point = junction != null ? junction : on(each, range, x, z, line);
                return point != null && apart(each, range, point) ? point : null;
            }
            return null;
        }
        double[] rail = snap(lines, x, z, rails), point = rail == null ? null : align(lines, x, z, rails);
        if (point != null && inside(point)) return point;
        aligned = null;
        return rail != null && inside(rail) ? rail : null;
    }
    /** 点を真横に揃える相手を探す、線路の間の距離(ブロック)です。 */
    private static final double SIDE = 40;
    /** 吸い付いた相手の位置です。分岐点に吸い付いたときは、その分岐点の位置です。吸い付いていなければnullです。 */
    static double[] aligned;
    static double[] aligned() { return aligned; }
    /** 点を揃える相手です。もう片側の線路の点と駅、区間の境で、今置いている線路の点は除きます。 */
    private static List<Route.Stop> targets() {
        List<Route.Stop> own = RouteEditor.mode == RouteEditor.Mode.TRACK ? RouteEditor.track() == null ? null : RouteEditor.track().points : RouteEditor.editing.stops, result = new ArrayList<Route.Stop>();
        if (own != RouteEditor.editing.stops) result.addAll(RouteEditor.editing.stops);
        for (Route.Span span : RouteEditor.editing.allSpans(true)) {
            if (span.end != null) result.add(span.end);
            if (span.lane != Route.Lane.SINGLE) for (Route.Part track : span.tracks) if (track.points != own) result.addAll(track.points);
        }
        return result;
    }
    /**
     * カーソルの下の線路の上で、reachの範囲にある吸い付く位置です。相手の点を通り、相手の線路に垂直な線と交わる位置か、線路の分岐点です。
     * どちらもなければnullを返します。吸い付いた相手はalignedに残します。
     */
    private static double[] align(List<RailLine> lines, double x, double z, double reach) {
        aligned = null;
        double[] rail = rail(lines, x, z, reach), result = null;
        if (rail == null) return null;
        double best = reach;
        for (RouteLayout.Line line : RouteEditor.editedLines()) for (double[] each : line.beside) {
            double distance = RouteLayout.length(each[0] - x, each[1] - z);
            if (distance > best || !along(rail, each[0], each[1])) continue;
            best = distance; result = each; aligned = each;
        }
        for (Route.Stop target : targets()) {
            if (RouteLayout.length(target.x - rail[0], target.z - rail[1]) > SIDE + reach) continue;
            double[] own = rail(lines, target.x, target.z, JUNCTION_REACH);
            if (own == null) continue;
            // 複線の区間の境は2本の線路の間にあるため、向きだけを近くの線路から取ります。
            for (RailLine line : lines) {
                if (x < line.minX - best || x > line.maxX + best || z < line.minZ - best || z > line.maxZ + best) continue;
                for (float[] path : line.paths) for (int i = 3; i < path.length; i += 3) {
                    double ax = line.x + path[i - 3] - target.x, az = line.z + path[i - 1] - target.z, dx = path[i] - path[i - 3], dz = path[i + 2] - path[i - 1];
                    // 相手の線路に沿った向きの成分が0になる所が、真横です。
                    double from = ax * own[2] + az * own[3], change = dx * own[2] + dz * own[3], t = change == 0 ? -1 : -from / change;
                    if (t < 0 || t > 1) continue;
                    double px = ax + dx * t, pz = az + dz * t, distance = RouteLayout.length(target.x + px - x, target.z + pz - z);
                    if (distance > best || RouteLayout.length(px, pz) > SIDE || !along(rail, target.x + px, target.z + pz)) continue;
                    best = distance; result = new double[] {target.x + px, target.z + pz}; aligned = new double[] {target.x, target.z};
                }
            }
        }
        return result;
    }
    /** 位置が、カーソルの下の線路の続きにあるかどうかです。隣の線路へは吸い付けません。 */
    private static boolean along(double[] rail, double x, double z) {
        double dx = x - rail[0], dz = z - rail[1];
        return Math.abs(dx * rail[3] - dz * rail[2]) <= 1 + 0.1 * RouteLayout.length(dx, dz);
    }
    /** 点が、範囲の両端から区間を分けられるだけ離れているかどうかです。 */
    private static boolean apart(RouteLayout.Line line, int[] range, double[] point) {
        for (int end : range) if (RouteLayout.length(line.x[end] - point[0], line.z[end] - point[1]) < CUT_GAP) return false;
        return true;
    }
    /** 線路の分岐点を線の上へ写すとき、線から離れていてもよい距離です。複線の線は、線路から最大で対の線路までの半分ずれます。 */
    private static final double JUNCTION_REACH = 20;
    private static RouteLayout junctionsLayout;
    private static RouteEditor.Focus junctionsFocus;
    private static int junctionsVersion;
    private static List<double[]> junctionsKnown = Collections.emptyList();
    /** 選んだ線路の線の上の、区間を分けられる分岐点です。線路を選んでいなければ、路線のすべての線の分岐点です。 */
    static List<double[]> junctions() {
        int version = XaeroRails.routes == null ? 0 : XaeroRails.routes.version();
        if (RouteMap.layout == junctionsLayout && RouteEditor.focus == junctionsFocus && version == junctionsVersion) return junctionsKnown;
        junctionsLayout = RouteMap.layout; junctionsFocus = RouteEditor.focus; junctionsVersion = version; junctionsKnown = Collections.emptyList();
        List<double[]> result = new ArrayList<double[]>();
        for (RouteLayout.Line line : RouteEditor.editedLines()) for (RouteEditor.Focus each : RouteEditor.focus.chosen() ? Collections.singletonList(RouteEditor.focus) : focuses(line)) { int[] range = range(line, each, false); if (range != null) result.addAll(junctions(line, range)); }
        junctionsKnown = result;
        return junctionsKnown;
    }
    private static List<double[]> junctions(RouteLayout.Line line, int[] range) {
        List<double[]> result = new ArrayList<double[]>();
        for (double[] each : line.junctions) { double[] point = on(line, range, each[0], each[1], JUNCTION_REACH); if (point != null && apart(line, range, point)) result.add(point); }
        return result;
    }
    static double[] nearest(List<double[]> points, double x, double z, double reach) {
        double[] result = null;
        for (double[] each : points) { double distance = RouteLayout.length(each[0] - x, each[1] - z); if (distance <= reach) { reach = distance; result = each; } }
        return result;
    }
    private static String refusal() {
        if (RouteEditor.mode == RouteEditor.Mode.STOPS) return "路線の線の上か、端の駅より先の線路の上をクリックしてください";
        return RouteEditor.mode == RouteEditor.Mode.CUT ? !RouteEditor.focus.chosen() ? "線の上をクリックしてください" : "選んだ線路の線の上をクリックしてください" : "選んだ区間の線路の上をクリックしてください";
    }
    /** 選んだ線路の、線の中での範囲です。wholeなら、中の区間によらず線路の全体です。ほかの線ではnullを返します。 */
    static int[] range(RouteLayout.Line line, boolean whole) { return range(line, RouteEditor.focus, whole); }
    private static int[] range(RouteLayout.Line line, RouteEditor.Focus focus, boolean whole) {
        int last = line.x.length - 1;
        if (!focus.chosen()) return null;
        if (focus.track >= 0) {
            if (line.span != focus.span || line.track != focus.track || focus.span >= RouteEditor.editing.spans.size() || focus.track >= RouteEditor.editing.spans.get(focus.span).tracks.size()) return null;
            return inner(line, RouteEditor.editing.spans.get(focus.span).tracks.get(focus.track).spans, focus.inner, 0, last, whole);
        }
        if (line.part != 0) return null;
        if (focus.span >= RouteEditor.editing.spans.size()) return new int[] {0, last};
        int[] outer = RouteLayout.spans(line, RouteEditor.editing.spans, 0, last)[focus.span];
        return focus.track == RouteEditor.Focus.WHOLE ? whole ? new int[] {0, last} : outer : inner(line, RouteEditor.editing.spans.get(focus.span).spans, focus.inner, outer[0], outer[1], whole);
    }
    private static int[] inner(RouteLayout.Line line, List<Route.Span> spans, int index, int from, int last, boolean whole) {
        return whole || index >= spans.size() ? new int[] {from, last} : RouteLayout.spans(line, spans, from, last)[index];
    }
    private static double[] on(RouteLayout.Line line, int[] range, double x, double z, double reach) {
        double best = reach;
        double[] result = null;
        for (int i = range[0] + 1; i <= range[1]; i++) {
            double ax = line.x[i - 1], az = line.z[i - 1], dx = line.x[i] - ax, dz = line.z[i] - az, square = dx * dx + dz * dz;
            double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / square)), px = ax + dx * t, pz = az + dz * t;
            double distance = RouteLayout.length(px - x, pz - z);
            if (distance <= best) { best = distance; result = new double[] {px, pz}; }
        }
        return result;
    }
    private static RouteLayout.Line main() { for (RouteLayout.Line line : RouteEditor.editedLines()) if (line.part == 0) return line; return null; }
    /** 線路の上の点が、選んだ区間の横にあるかどうかです。 */
    private static boolean inside(double[] point) {
        for (RouteLayout.Line line : RouteEditor.editedLines()) {
            int[] range = range(line, false);
            if (range == null) continue;
            int at = RouteLayout.nearest(line, 0, line.x.length - 1, point[0], point[1]);
            return at >= range[0] - 1 && at <= range[1] + 1;
        }
        // 線がまだ計算されていなければ、線路の上のどこにでも置けます。
        return true;
    }
    /** 経由点を入れる、駅の並びの中の位置です。 */
    private static int position(double[] point) {
        if (RouteEditor.editing.stops.size() < 2) return -1;
        RouteLayout.Line line = main();
        if (line != null && line.list.size() == RouteEditor.editing.stops.size()) {
            int at = RouteLayout.nearest(line, 0, line.x.length - 1, point[0], point[1]), count = 0;
            while (count < RouteEditor.editing.stops.size() && line.stops[count] <= at) count++;
            return Math.max(1, Math.min(RouteEditor.editing.stops.size() - (RouteEditor.editing.loop ? 0 : 1), count));
        }
        return Math.min(RouteEditor.editing.stops.size() - 1, (int) Math.floor(RouteEditor.editing.progress(new Route.Stop("", point[0], point[1], true))) + 1);
    }
    /** 加えた線路へ点を入れます。遠回りが一番短い所へ入れ、端の先なら始めか終わりにつなぎます。 */
    static void insert(List<Route.Stop> points, Route.Stop stop) {
        if (points.size() < 2) { points.add(stop); return; }
        int best = points.size();
        double least = distance(points.get(points.size() - 1), stop);
        if (distance(points.get(0), stop) < least) { best = 0; least = distance(points.get(0), stop); }
        for (int i = 1; i < points.size(); i++) {
            double added = distance(points.get(i - 1), stop) + distance(stop, points.get(i)) - distance(points.get(i - 1), points.get(i));
            if (added < least) { least = added; best = i; }
        }
        points.add(best, stop);
    }
    private static double distance(Route.Stop a, Route.Stop b) { return RouteLayout.length(a.x - b.x, a.z - b.z); }
    /** 指定した線路の線の上の点で、区間を分けます。 */
    private static boolean cut(double[] point, RouteEditor.Focus focus) {
        if (focus.track == RouteEditor.Focus.WHOLE) {
            int index = RouteEditor.editing.cut(RouteEditor.editing.progress(new Route.Stop("", point[0], point[1], true)));
            if (index < 0) return false;
            // 分けた所は、クリックした路線の線の上の位置にします。
            RouteEditor.editing.spans.get(index).end.x = point[0]; RouteEditor.editing.spans.get(index).end.z = point[1];
            return true;
        }
        for (RouteLayout.Line line : RouteEditor.editedLines()) {
            int[] range = range(line, focus, true);
            if (range != null) return RouteLayout.cut(line, RouteEditor.list(focus), range[0], range[1], point[0], point[1]);
        }
        return false;
    }
    /** クリックした線路を選びます。 */
    private static void choose(double x, double z, double reach) {
        RouteEditor.Focus result = nearest(x, z, reach);
        if (result != null) RouteEditor.select(result);
    }
    /** 指定した位置に一番近い線路です。届かなければnullを返します。 */
    private static RouteEditor.Focus nearest(double x, double z, double reach) {
        double best = reach;
        RouteEditor.Focus result = null;
        for (RouteLayout.Line line : RouteEditor.editedLines()) for (RouteEditor.Focus each : focuses(line)) {
            int[] range = range(line, each, false);
            double[] point = range == null ? null : on(line, range, x, z, best);
            if (point == null) continue;
            best = RouteLayout.length(point[0] - x, point[1] - z); result = each;
        }
        return result;
    }
    /** 1本の線の中で選べる線路です。 */
    private static List<RouteEditor.Focus> focuses(RouteLayout.Line line) {
        List<RouteEditor.Focus> result = new ArrayList<RouteEditor.Focus>();
        if (line.span >= 0) {
            if (line.span < RouteEditor.editing.spans.size() && line.track < RouteEditor.editing.spans.get(line.span).tracks.size())
                for (int i = 0; i < Math.max(1, RouteEditor.editing.spans.get(line.span).tracks.get(line.track).spans.size()); i++) result.add(new RouteEditor.Focus(line.span, line.track, i));
        } else if (line.part == 0) for (int s = 0; s < Math.max(1, RouteEditor.editing.spans.size()); s++) {
            if (RouteEditor.editing.spans.isEmpty() || RouteEditor.editing.spans.get(s).lane != Route.Lane.SPLIT) result.add(new RouteEditor.Focus(s, RouteEditor.Focus.WHOLE, 0));
            else for (int i = 0; i < Math.max(1, RouteEditor.editing.spans.get(s).spans.size()); i++) result.add(new RouteEditor.Focus(s, -1, i));
        }
        return result;
    }
    /** 選んだ線路の、線の真ん中の位置です。まだ計算されていなければnullを返します。 */
    static double[] middle() {
        for (RouteLayout.Line line : RouteEditor.editedLines()) {
            int[] range = range(line, false);
            if (range != null) { int at = (range[0] + range[1]) / 2; return new double[] {line.x[at], line.z[at]}; }
        }
        return null;
    }
    /** ドラッグで動かせる点です。 */
    static final class Handle {
        final Route.Stop stop;
        /** 区間の境なら、その区間の一覧と番号と、線の上で動かせる範囲を求める線路です。ほかの点ではnullです。 */
        final List<Route.Span> spans;
        final int index;
        final RouteEditor.Focus owner;
        double startX, startZ;
        boolean moved;
        Handle(Route.Stop stop, List<Route.Span> spans, int index, RouteEditor.Focus owner) { this.stop = stop; this.spans = spans; this.index = index; this.owner = owner; }
    }
    /** つかんでいる点です。 */
    static Handle handle;
    static List<Handle> handles() {
        List<Handle> result = new ArrayList<Handle>();
        if (RouteEditor.editing == null || RouteEditor.concealed) return result;
        if (RouteEditor.stationMode()) {
            for (Route.Stop stop : RouteEditor.editing.stops) if (!stop.via) result.add(new Handle(stop, null, 0, null));
            for (Route.Span span : RouteEditor.editing.spans) if (span.lane == Route.Lane.SPLIT) for (Route.Part track : span.tracks) for (Route.Stop stop : track.points) if (!stop.via) result.add(new Handle(stop, null, 0, null));
            return result;
        }
        if (RouteEditor.mode == RouteEditor.Mode.VIA) for (Route.Stop stop : scope()) if (stop.via) result.add(new Handle(stop, null, 0, null));
        if (RouteEditor.mode == RouteEditor.Mode.TRACK && RouteEditor.track() != null) for (Route.Stop stop : RouteEditor.track().points) result.add(new Handle(stop, null, 0, null));
        // 区間の境は、「区間を分ける」の間だけ出します。
        if (RouteEditor.mode != RouteEditor.Mode.CUT) return result;
        for (int s = 0; s < RouteEditor.editing.spans.size(); s++) {
            Route.Span each = RouteEditor.editing.spans.get(s);
            ends(result, RouteEditor.editing.spans, s, new RouteEditor.Focus(s, RouteEditor.Focus.WHOLE, 0));
            if (each.lane == Route.Lane.SPLIT) for (int i = 0; i < each.spans.size(); i++) ends(result, each.spans, i, new RouteEditor.Focus(s, -1, i));
            for (int t = 0; t < each.tracks.size(); t++) {
                if (each.lane == Route.Lane.SPLIT) for (int i = 0; i < each.tracks.get(t).spans.size(); i++) ends(result, each.tracks.get(t).spans, i, new RouteEditor.Focus(s, t, i));
            }
        }
        return result;
    }
    /** 辿る線路を直すときに並べる、選んだ区間の中の駅と経由点です。 */
    static List<Route.Stop> scope() {
        if (RouteEditor.editing == null || !RouteEditor.focus.chosen() || RouteEditor.editing.spans.isEmpty()) return RouteEditor.editing == null ? new ArrayList<Route.Stop>() : new ArrayList<Route.Stop>(RouteEditor.editing.stops);
        double from = RouteEditor.editing.end(RouteEditor.focus.span - 1), to = RouteEditor.editing.end(RouteEditor.focus.span);
        if (RouteEditor.focus.track == -1) {
            List<Route.Span> inner = RouteEditor.list();
            if (RouteEditor.focus.inner > 0 && RouteEditor.focus.inner <= inner.size()) from = RouteEditor.editing.progress(inner.get(RouteEditor.focus.inner - 1).end);
            if (RouteEditor.focus.inner < inner.size() && inner.get(RouteEditor.focus.inner).end != null) to = RouteEditor.editing.progress(inner.get(RouteEditor.focus.inner).end);
        }
        List<Route.Stop> result = new ArrayList<Route.Stop>();
        for (int i = 0; i < RouteEditor.editing.stops.size(); i++) if (i >= from - 1e-3 && i <= to + 1e-3) result.add(RouteEditor.editing.stops.get(i));
        return result;
    }
    /** 右クリックした点を消します。線路を直す2つの画面だけで使え、消したときにtrueを返します。 */
    static boolean eraseAt(GuiMap map, int x, int y) {
        double[] camera = MapCamera.camera(map), at = MapCamera.world(camera, x, y);
        return erase(at[0], at[1], MapCamera.reach(GRAB_PIXELS, camera[2]));
    }
    static boolean erase(double x, double z, double reach) {
        if (RouteEditor.mode != RouteEditor.Mode.VIA && RouteEditor.mode != RouteEditor.Mode.TRACK || handle != null) return false;
        Handle found = find(x, z, reach);
        return found != null && erase(found.stop);
    }
    /** 経由点か、加えた線路の点を消します。線路には点が2つ要るため、最後の2つは消しません。 */
    static boolean erase(Route.Stop stop) {
        List<Route.Stop> points = RouteEditor.mode == RouteEditor.Mode.VIA && stop.via ? RouteEditor.editing.stops : RouteEditor.mode == RouteEditor.Mode.TRACK && RouteEditor.track() != null ? RouteEditor.track().points : null;
        if (points == null || !points.contains(stop)) return false;
        if (RouteEditor.mode == RouteEditor.Mode.TRACK && points.size() <= 2) { RouteEditor.notice = "線路には点が2つ要ります。線路ごと消すときは「線路を削除」を押します"; return false; }
        RouteEditor.change(() -> points.remove(stop));
        if (RouteEditor.picked == stop) RouteEditor.picked = null;
        return true;
    }
    private static void ends(List<Handle> result, List<Route.Span> spans, int index, RouteEditor.Focus owner) {
        if (index < spans.size() - 1 && spans.get(index).end != null) result.add(new Handle(spans.get(index).end, spans, index, owner));
    }
    static Handle find(double x, double z, double reach) {
        Handle result = null;
        double best = reach;
        for (Handle each : handles()) {
            double distance = RouteLayout.length(each.stop.x - x, each.stop.z - z);
            if (distance <= best) { best = distance; result = each; }
        }
        return result;
    }
    /** 画面のピクセルの位置にある点をつかみます。点がなければfalseを返します。 */
    static boolean press(GuiMap map, int x, int y) {
        double[] camera = MapCamera.camera(map), at = MapCamera.world(camera, x, y);
        return grab(at[0], at[1], MapCamera.reach(GRAB_PIXELS, camera[2]));
    }
    static boolean grab(double x, double z, double reach) {
        // 駅を加える間は、駅の上で押しても地図を動かせます。クリックなら、その駅を選びます。
        handle = RouteEditor.base != null || RouteEditor.mode == RouteEditor.Mode.STOPS ? null : find(x, z, reach);
        if (handle != null) { handle.startX = x; handle.startZ = z; }
        return handle != null;
    }
    static boolean grabbing() { return handle != null; }
    /** つかんでいる点を動かします。駅・経由点・線路の点は線路の上、区間の境は路線の線の上だけを動きます。slackより短い動きは、クリックとみなします。 */
    static void drag(List<RailLine> lines, double x, double z, double reach, double slack) {
        if (handle == null || !handle.moved && RouteLayout.length(x - handle.startX, z - handle.startZ) < slack) return;
        aligned = null;
        double[] point = handle.spans != null ? boundary(x, z, reach) : RouteEditor.stationMode() ? null : align(lines, x, z, reach / 2);
        if (point == null && handle.spans == null) point = snap(lines, x, z, reach);
        if (point == null || point[0] == handle.stop.x && point[1] == handle.stop.z) return;
        if (!handle.moved) RouteEditor.remember();
        handle.moved = true;
        handle.stop.x = point[0]; handle.stop.z = point[1];
        // 動かした駅は、実在の路線の位置を合わせ直しても元へ戻しません。
        if (RouteEditor.editing.stops.contains(handle.stop) && !handle.stop.via) { handle.stop.y = null; handle.stop.edited |= !RouteEditor.editing.shape.isEmpty(); }
        else if (!handle.stop.via) handle.stop.y = null;
        RouteEditor.notice = "";
        // 線も動きに合わせて計算し直します。計算は1つずつ進めるため、重なりません。
        if (XaeroRails.routes != null) XaeroRails.routes.changed();
    }
    /** 区間の境を動かせる、前後の区間の中の位置です。 */
    private static double[] boundary(double x, double z, double reach) {
        for (RouteLayout.Line line : RouteEditor.editedLines()) {
            int[] whole = range(line, handle.owner, true);
            if (whole == null) continue;
            int from = handle.index == 0 ? whole[0] : RouteLayout.nearest(line, whole[0], whole[1], handle.spans.get(handle.index - 1).end.x, handle.spans.get(handle.index - 1).end.z);
            Route.Stop next = handle.spans.get(handle.index + 1).end;
            int to = next == null || handle.index + 2 >= handle.spans.size() ? whole[1] : RouteLayout.nearest(line, whole[0], whole[1], next.x, next.z);
            // 前後の境や線の端とは、分けるときと同じだけ離します。
            int gap = (int) Math.ceil(CUT_GAP / RouteLayout.STEP);
            if (to - from <= gap * 2) return null;
            int[] range = {from + gap, to - gap};
            double[] junction = nearest(junctions(line, range), x, z, reach * 0.6);
            return junction != null ? junction : on(line, range, x, z, reach);
        }
        return null;
    }
    /** 点を離します。動かしていなければ、その点を選びます。 */
    static void release() {
        Handle value = handle;
        handle = null; aligned = null;
        if (value == null) return;
        if (RouteEditor.mode != RouteEditor.Mode.CUT) RouteEditor.picked = value.stop;
        if (value.moved) RouteEditor.save();
    }
    /** 一番近い線路の上の位置です。届く線路がなければnullを返します。 */
    static double[] snap(List<RailLine> lines, double x, double z, double reach) {
        double[] rail = rail(lines, x, z, reach);
        return rail == null ? null : new double[] {rail[0], rail[1]};
    }
    /** 一番近い線路の上の位置(x・z)と、そこでの線路の向き(長さ1のx・z)です。 */
    private static double[] rail(List<RailLine> lines, double x, double z, double reach) {
        double best = reach;
        double[] result = null;
        for (RailLine line : lines) {
            if (x < line.minX - best || x > line.maxX + best || z < line.minZ - best || z > line.maxZ + best) continue;
            for (float[] path : line.paths) for (int i = 3; i < path.length; i += 3) {
                double ax = line.x + path[i - 3], az = line.z + path[i - 1], dx = path[i] - path[i - 3], dz = path[i + 2] - path[i - 1], square = dx * dx + dz * dz;
                double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / square)), px = ax + dx * t, pz = az + dz * t;
                double distance = RouteLayout.length(px - x, pz - z);
                if (distance <= best && square > 0) { best = distance; result = new double[] {px, pz, dx / Math.sqrt(square), dz / Math.sqrt(square)}; }
            }
        }
        return result;
    }
    /** クリックした場所に一番近い駅を選びます。近くに駅がなければ、その場所の経由点を返します。 */
    static Route.Stop pick(List<Route.Stop> stations, double x, double z, double reach) {
        Route.Stop best = null;
        double distance = reach;
        for (Route.Stop station : stations) {
            double value = Math.hypot(station.x - x, station.z - z);
            if (value <= distance) { distance = value; best = station; }
        }
        return best == null ? new Route.Stop("", x, z, true) : best.copy();
    }
    /** 登録済みの駅です。waypointsなら、Xaeroのウェイポイントも加えます。登録済みの駅を先に見て、同じ駅の位置を揃えます。 */
    private static List<Route.Stop> stations(boolean waypoints) {
        List<Route.Stop> result = new ArrayList<Route.Stop>();
        if (XaeroRails.routes != null) for (Route route : XaeroRails.routes.routes()) for (Route.Stop stop : route.allStops()) if (!stop.via && !stop.name.isEmpty()) result.add(stop);
        if (waypoints && SupportMods.minimap()) {
            List<xaero.map.mods.gui.Waypoint> all = SupportMods.xaeroMinimap.getWaypointsFiltered();
            if (all != null) for (xaero.map.mods.gui.Waypoint waypoint : all) {
                Route.Stop stop = new Route.Stop(EnumChatFormatting.getTextWithoutFormattingCodes(waypoint.getName()), waypoint.getX() + 0.5, waypoint.getZ() + 0.5, false);
                boolean known = false;
                for (Route.Stop other : result) if (other.sameStation(stop)) { known = true; break; }
                if (!known) result.add(stop);
            }
        }
        return result;
    }
    private RouteEditPoints() {}
}
