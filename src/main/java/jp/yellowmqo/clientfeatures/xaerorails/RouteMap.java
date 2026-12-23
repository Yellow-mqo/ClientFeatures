package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;

/** 全画面地図の路線図です。通り道の計算と駅名の配置は別のスレッドで行い、終わるまでは前の結果を描きます。 */
final class RouteMap {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "Xaero Route Map");
        worker.setDaemon(true); worker.setPriority(Thread.MIN_PRIORITY);
        return worker;
    });
    private static final long RAIL_UPDATE_NANOS = 5000000000L;
    private static final int PICK_PIXELS = 14;

    static final class Name {
        final RouteLayout.Station station;
        final String text;
        final double size;
        final LabelLayout.Label label;
        Name(RouteLayout.Station station, double size, LabelLayout.Label label) { this.station = station; text = station.stop.name; this.size = size; this.label = label; }
        /** 名前の左上です。配置を計算した拡大率との違いで、細長い印が伸びた分だけ外へずらします。 */
        double left(RoutePainter.Mark mark) { return mark.x() + label.dx + label.sideX * (mark.halfX() - label.halfX); }
        double top(RoutePainter.Mark mark) { return mark.z() + label.dy + label.sideY * (mark.halfY() - label.halfY); }
    }
    static final class Names {
        final List<Name> names = new ArrayList<Name>();
        String key;
    }
    /** 計算の結果です。線路の網は、路線だけを直したときに使い回します。 */
    private static final class Built {
        final RouteFinder finder;
        final List<RouteLayout.Line> lines;
        final Arranged arranged;
        final RouteAlignment alignment;
        final RouteCoverage coverage;
        Built(RouteFinder finder, List<RouteLayout.Line> lines, Arranged arranged, RouteAlignment alignment, RouteCoverage coverage) {
            this.finder = finder; this.lines = lines; this.arranged = arranged; this.alignment = alignment; this.coverage = coverage;
        }
    }
    /** 拡大率に合わせて並走する路線をまとめた結果です。aloneは、線形を直すためにまとめなかった路線です。 */
    private static final class Arranged {
        final RouteLayout layout;
        final int level;
        final Route alone;
        final RailMapSettings.Unbuilt style;
        Arranged(RouteLayout layout, int level, Route alone, RailMapSettings.Unbuilt style) { this.layout = layout; this.level = level; this.alone = alone; this.style = style; }
        static Arranged of(List<RouteLayout.Line> lines, int level, Route alone, RailMapSettings.Unbuilt style) {
            List<RouteLayout.Line> drawn = style == RailMapSettings.Unbuilt.OPENED ? RouteLayout.whole(lines) : lines;
            return new Arranged(RouteLayout.arrange(drawn, RouteLayout.width(level), alone, style == RailMapSettings.Unbuilt.SOLID), level, alone, style);
        }
    }
    private static final int RAIL_COLOR = 0xA9ADB0;
    private static RouteLayout.Station hovered;
    private static Future<Built> job;
    private static Future<Names> nameJob;
    private static Future<Arranged> arrangeJob;
    /** 路線ごとの線と、それを並べた結果です。一度並べた段階は使い回します。 */
    private static List<RouteLayout.Line> prepared;
    private static final List<Arranged> arranged = new ArrayList<Arranged>();
    private static int level = RouteLayout.level(12);
    private static RouteLayout layout;
    private static Names names;
    /** 計算した駅名の配置です。縮小と拡大を繰り返しても、計算し直さずに切り替えます。 */
    private static final Map<String, Names> nameCache = new LinkedHashMap<String, Names>(16, 0.75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Names> eldest) { return size() > 16; }
    };
    /** 前後の段階の、印を描く駅です。駅名と一緒に別のスレッドで選びます。 */
    private static final Map<String, Set<RouteLayout.Station>> shownCache = new java.util.concurrent.ConcurrentHashMap<String, Set<RouteLayout.Station>>();
    /** 駅名の幅です。文字の幅はクライアントスレッドで測り、別のスレッドではこれを使います。 */
    private static Map<String, Integer> widths = Collections.emptyMap();
    private static int widthsLayout = -1;
    /** 駅名の配置は、路線の計算を待たない別のスレッドで行います。 */
    private static final ExecutorService NAMER = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "Xaero Station Names");
        worker.setDaemon(true);
        return worker;
    });
    /** 路線名は地図を動かすたびに置き直すため、路線の計算を待たない別のスレッドで選びます。 */
    private static final ExecutorService LABELER = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "Xaero Route Labels");
        worker.setDaemon(true);
        return worker;
    });
    private static Future<List<RouteLabels.Label>> labelJob;
    private static List<RouteLabels.Label> labels = Collections.emptyList();
    private static RouteLayout labelLayout;
    private static String labelKey = "";
    private static Set<RouteLayout.Station> shown = Collections.emptySet();
    private static String shownKey = "";
    private static RouteBook book;
    private static RailStore store;
    private static int bookVersion = -1, storeVersion = -1, settingsVersion = -1, layoutNumber;
    private static long lastRails;
    private static RouteFinder finder;
    private static RouteCoverage coverage;
    /** 実在の路線の位置を計算するかどうかと、計算し終えたかどうかです。 */
    private static boolean catalogWanted, surveyed;
    private static long retryAt;
    /** 直前の計算にかかった時間です。重いときは、線路の記録に合わせて計算し直す間隔を広げます。 */
    private static volatile long workNanos;
    /** ワールドの中の位置を選んでいる基準の駅です。 */
    private static RouteAlignment base;
    private static String baseName;
    private static Field cameraX, cameraZ, scale;

    /** 地図で編集している路線です。 */
    private static Route editing;
    /** 線から駅や区間の境の位置を探す距離と、点をつかめる距離です(画面のピクセル、GUI倍率1あたり)。 */
    private static final double LINE_PIXELS = 12, GRAB_PIXELS = 6;
    /** 登録済みの駅は、この距離(ブロック)以内に線路がなければ置けません。 */
    private static final double RAIL_REACH = 64;
    /** 区間の境や線の端の、このブロック数より近くでは区間を分けません。 */
    private static final double CUT_GAP = RouteLayout.STEP * 2;

    /** 地図での編集の種類です。駅を加える、駅を動かす、線路を選ぶ、加えた線路の点を置く、区間を分ける、辿る線路を直す、の6つです。 */
    enum Mode { STOPS, MOVE, SELECT, TRACK, CUT, VIA }
    private static Mode mode = Mode.STOPS;
    /** 1つ戻すための写しです。 */
    private static final Deque<Route> history = new ArrayDeque<Route>();

    /** 線路の区間の画面で選んでいる線路です。 */
    static final class Focus {
        /** trackがこの値なら、路線の区間そのものです。 */
        static final int WHOLE = -2;
        /** 路線の区間の番号と、上下線分離で加えた線路の番号(-1は路線がたどる線路)と、その中の区間の番号です。 */
        final int span, track, inner;
        Focus(int span, int track, int inner) { this.span = span; this.track = track; this.inner = inner; }
        /** 何も選んでいない状態です。 */
        static final Focus NONE = new Focus(-1, WHOLE, 0);
        boolean chosen() { return span >= 0; }
        boolean same(Focus other) { return span == other.span && track == other.track && inner == other.inner; }
    }
    private static Focus focus = new Focus(0, Focus.WHOLE, 0);
    /** 点を置いている線路です。sideなら選んだ線路そのもの、それ以外は選んだ区間に加えた線路の番号です。 */
    private static boolean side;
    private static int trackAt;
    /** 駅の編集で選んでいる駅です。 */
    private static Route.Stop picked;
    /** 線路の点など、編集のための表示を一時的に隠しているかどうかです。 */
    private static boolean concealed;
    private static String notice = "";
    /** 編集の画面が地図の右側を隠している幅(ピクセル)です。 */
    private static int covered;
    /** カーソルが、地図の上に重ねたボタンの上にあるかどうかです。 */
    private static boolean masked;
    private RouteMap() { }

    static Route editing() { return editing; }
    static boolean active() { return base != null || editingRoute(); }
    private static boolean editingRoute() {
        return editing != null && XaeroRails.settings() != null && XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES) && XaeroRails.routes != null && XaeroRails.routes.routes().contains(editing);
    }
    static boolean canUndo() { return !history.isEmpty(); }
    static Mode mode() { return mode; }
    static Focus focus() { return focus; }
    static String notice() { return notice; }
    /** 基準の駅を選ぶ間だけ、標準のウェイポイントを表示します。駅の追加では、ウェイポイントは使いません。 */
    static boolean choosingStation() { return base != null; }
    /** 線路の区間の編集を始めます。 */
    static void open(Route route) {
        finishEditing();
        editing = route; mode = Mode.SELECT;
        // 区間が1つだけなら、選んだ状態で始めます。
        focus = route.spans.size() < 2 && (route.spans.isEmpty() || route.spans.get(0).lane != Route.Lane.SPLIT) ? new Focus(0, Focus.WHOLE, 0) : Focus.NONE;
        reveal(route);
        clamp();
    }
    /** 駅の編集を始めます。 */
    static void openStations(Route route) {
        finishEditing();
        editing = route; mode = Mode.STOPS;
        reveal(route);
    }
    private static void reveal(Route route) {
        // 直す線が見えるよう、隠している路線は表示に戻します。
        if (XaeroRails.routes != null && (route.hidden || XaeroRails.routes.picking() && !route.only)) { route.hidden = false; route.only |= XaeroRails.routes.picking(); XaeroRails.routes.save(route); }
        showRoutes();
    }
    static boolean stationMode() { return mode == Mode.STOPS || mode == Mode.MOVE; }
    static Route.Stop picked() { return picked; }
    static void pick(Route.Stop stop) { picked = stop; }
    static boolean concealed() { return concealed; }
    static void conceal(boolean value) { concealed = value; handle = null; }
    /** 線路の記録です。まだ計算していなければnullです。 */
    static RouteFinder finder() { return finder; }
    static void cover(int pixels) { covered = pixels; }
    static void mask(boolean value) { masked = value; }
    /** 編集している線路が、上下線分離で加えた線路かどうかです。 */
    static boolean splitTrack() { return mode == Mode.TRACK && side; }
    /** 選ぶ線路を変えます。置きかけの線路は残しません。 */
    static void select(Focus value) {
        prune();
        focus = value; notice = "";
        if (mode == Mode.TRACK) mode = Mode.SELECT;
        clamp();
    }
    static void mode(Mode value) { prune(); mode = value; notice = ""; if (!stationMode()) picked = null; }
    /** 点を置く線路を決めます。sideがtrueなら、選んでいる加えた線路そのものです。 */
    static void editTrack(boolean chosen, int index) { prune(); mode = Mode.TRACK; side = chosen; trackAt = index; notice = ""; picked = null; }
    static int trackAt() { return trackAt; }
    /** 点を置いている線路です。まだ1つも点がなければnullです。 */
    static Route.Part track() {
        if (editing == null || mode != Mode.TRACK) return null;
        List<Route.Part> tracks = owner(false);
        return tracks != null && trackAt < tracks.size() ? tracks.get(trackAt) : null;
    }
    /** 点を置いている線路の入る一覧です。createがfalseで、まだ区間がなければnullを返します。 */
    private static List<Route.Part> owner(boolean create) {
        if (side) return focus.span < editing.spans.size() ? editing.spans.get(focus.span).tracks : null;
        Route.Span value = create ? ensure() : focused();
        return value == null ? null : value.tracks;
    }
    /** 選んでいる線路の区間の一覧です。 */
    private static List<Route.Span> list() { return list(focus); }
    private static List<Route.Span> list(Focus focus) {
        if (focus.track == Focus.WHOLE || focus.span >= editing.spans.size()) return editing.spans;
        Route.Span outer = editing.spans.get(focus.span);
        // 反対の線路をまだ加えていなければ、区間もありません。
        return focus.track < 0 ? outer.spans : focus.track < outer.tracks.size() ? outer.tracks.get(focus.track).spans : new ArrayList<Route.Span>();
    }
    private static int index() { return focus.track == Focus.WHOLE ? focus.span : focus.inner; }
    /** 選んでいる区間です。分けていない線路ではnullを返します。 */
    static Route.Span focused() {
        if (!focus.chosen()) return null;
        List<Route.Span> spans = list();
        return index() < spans.size() ? spans.get(index()) : null;
    }
    /** 選んでいる区間です。分けていない線路では、全体の区間を作ります。 */
    static Route.Span ensure() {
        List<Route.Span> spans = list();
        if (spans.isEmpty()) spans.add(new Route.Span(null, Route.Lane.SINGLE));
        return spans.get(Math.min(index(), spans.size() - 1));
    }
    /** 区間や線路がなくなったら、残っている所を選び直します。 */
    private static void clamp() {
        if (!focus.chosen()) return;
        int at = Math.max(0, Math.min(editing.spans.size() - 1, focus.span)), track = focus.track;
        if (track != Focus.WHOLE && (editing.spans.isEmpty() || editing.spans.get(at).lane != Route.Lane.SPLIT || track >= Math.max(1, editing.spans.get(at).tracks.size()))) track = Focus.WHOLE;
        focus = new Focus(at, track, focus.inner);
        if (track != Focus.WHOLE) focus = new Focus(at, track, Math.max(0, Math.min(list().size() - 1, focus.inner)));
    }
    /** 一覧やボタンから路線を変えます。変える前の写しを残し、保存します。 */
    static void change(Runnable action) {
        remember(); action.run();
        for (Route.Span each : editing.spans) { Route.tidy(each.spans); for (Route.Part track : each.tracks) Route.tidy(track.spans); }
        Route.tidy(editing.spans);
        clamp(); notice = ""; save();
    }
    /** 点を置いている線路を消します。 */
    static void deleteTrack() {
        List<Route.Part> tracks = owner(false);
        if (track() == null) return;
        change(() -> tracks.remove(trackAt));
        mode = Mode.SELECT;
    }
    private static void save() { if (XaeroRails.routes != null) XaeroRails.routes.save(editing); }
    private static void remember() { history.push(editing.copy()); while (history.size() > 100) history.removeLast(); }
    private static List<RouteLayout.Line> editedLines() {
        List<RouteLayout.Line> result = new ArrayList<RouteLayout.Line>();
        if (layout != null) for (RouteLayout.Line line : layout.lines) if (line.route.source == editing) result.add(line);
        return result;
    }
    /** カーソルの下の、地図の位置です。ボタンや編集の画面に隠れていればnullを返します。 */
    private static double[] pointer(GuiMap map, double[] camera) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen == map ? !RailMapOverlay.reachable(map) : covered == 0 || masked || Mouse.getX() >= mc.displayWidth - covered) return null;
        return world(camera, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
    }
    /** 画面のピクセルの位置を、地図の位置にします。 */
    static double[] world(double[] camera, int x, int y) {
        Minecraft mc = Minecraft.getMinecraft();
        return new double[] {(x - mc.displayWidth / 2) / camera[2] + camera[0], (y - mc.displayHeight / 2) / camera[2] + camera[1]};
    }
    /** 実在の路線を選ぶ画面を開いている間、毎tick呼び出します。 */
    static void survey() { catalogWanted = true; update(); }
    /** 計算中でないかどうかです。 */
    static boolean surveyed() { return surveyed && job == null; }
    static RouteCoverage coverage() { return coverage; }
    /** 次に地図でクリックした場所を、その駅の位置とします。 */
    static void chooseBase(String name, double mapX, double mapZ) {
        finishEditing(); base = new RouteAlignment(mapX, mapZ, 1, 0, 0); baseName = name;
        showRoutes();
    }
    static boolean choosingBase() { return base != null; }
    /** 編集を始めるときと終えるときに、ほかの路線とまとめる区間と、線路の分岐点を計算し直します。 */
    private static void separate() { if (editing != null) bookVersion = -1; }
    private static void showRoutes() {
        separate();
        RailMapSettings settings = XaeroRails.settings();
        if (settings != null && !settings.shown(RailMapSettings.Layer.ROUTES)) { settings.show(RailMapSettings.Layer.ROUTES, true); settings.save(); }
    }
    /** 点が1つだけの線路は使えないため、残しません。 */
    private static void prune() {
        if (editing == null) return;
        boolean removed = false;
        for (Route.Span each : editing.allSpans(false)) removed |= each.tracks.removeIf(value -> value.points.size() < 2);
        if (removed) save();
    }
    static void finishEditing() {
        prune();
        separate();
        editing = null; base = null; history.clear(); mode = Mode.STOPS; focus = new Focus(0, Focus.WHOLE, 0); side = false; trackAt = 0; notice = ""; handle = null; covered = 0; masked = false; picked = null; concealed = false;
    }
    static void undo() {
        if (editing == null || history.isEmpty()) return;
        Route previous = history.pop();
        notice = ""; handle = null; picked = null;
        editing.stops = previous.stops; editing.spans = previous.spans; editing.parts = previous.parts;
        for (Route.Stop stop : editing.stops) stop.source = null;
        clamp();
        save();
    }
    static String editingHint() { return baseName + "駅の場所をクリック (だいたいの位置で構いません)"; }
    /** 今の操作の説明です。 */
    static String guide() {
        if (concealed && mode != Mode.SELECT) return "編集表示を隠しています";
        if (mode == Mode.SELECT) return "直す線路をクリックして選ぶ";
        if (mode == Mode.CUT) return (focus.chosen() ? "選んだ線路の線の上" : "線の上") + "をクリックして区間を分ける (黄色の分岐点に吸い付きます)。白い丸はドラッグで動かせます";
        if (mode == Mode.VIA) return "選んだ区間で通したい線路の上をクリック。経由点はドラッグで動かし、右クリックで消す";
        if (mode == Mode.TRACK) return track() == null ? "線路の始点を、線路の上でクリック" : track().points.size() < 2 ? "線路の終点を、線路の上でクリック" : "通したい線路の上をクリックして点を足す。点はドラッグで動かし、右クリックで消す";
        if (mode == Mode.MOVE) return "駅をドラッグして、線路の上で動かす";
        return editing.stops.isEmpty() ? "最初の駅を、線路の上でクリック" : editing.stops.size() < 2 ? "次の駅を、線路の上でクリック" : "駅を置く位置をクリック (駅の間なら途中に、端の駅の先なら続きに加わります)";
    }

    static double[] camera(GuiMap map) {
        try {
            if (scale == null) {
                cameraX = ReflectionHelper.findField(GuiMap.class, "cameraX");
                cameraZ = ReflectionHelper.findField(GuiMap.class, "cameraZ");
                scale = ReflectionHelper.findField(GuiMap.class, "scale");
            }
            return new double[] {cameraX.getDouble(map), cameraZ.getDouble(map), scale.getDouble(map)};
        } catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
    }

    /** 点を探す距離(ブロック)です。 */
    private static double reach(double pixels, double scale) { return pixels * Math.max(1, guiScale(Minecraft.getMinecraft())) / scale; }
    /** 編集中のクリックを受け取ります。座標は画面のピクセルです。 */
    static void clicked(GuiMap map, int x, int y) {
        double[] camera = camera(map), at = world(camera, x, y);
        double reach = reach(PICK_PIXELS / 1.5, camera[2]);
        if (base == null) { click(RailMapOverlay.visibleLines(), at[0], at[1], reach, reach(LINE_PIXELS, camera[2])); return; }
        Route.Stop stop = pick(stations(true), at[0], at[1], reach);
        RouteAlignment previous = XaeroRails.routes.alignment;
        XaeroRails.routes.alignment = RouteAlignment.at(base.x, base.z, stop.x, stop.z, 1);
        XaeroRails.routes.relocate(RouteCatalog.get(), previous, XaeroRails.routes.alignment);
        XaeroRails.routes.alignment.save(XaeroRails.routes.alignmentFile());
        // 選ぶ前の位置で始めた計算の結果は使いません。
        job = null; coverage = null; surveyed = false; base = null;
        RailMapOverlay.openCatalog();
    }
    /** 地図の位置をクリックしたときの編集です。railsは線路を、lineは路線の線を探す距離です。 */
    static void click(List<RailLine> lines, double x, double z, double rails, double line) {
        if (mode == Mode.SELECT) { choose(x, z, line); return; }
        if (concealed || mode == Mode.MOVE) return;
        if (mode == Mode.STOPS) { station(lines, x, z, rails, line); return; }
        double[] point = candidate(lines, x, z, rails, line);
        if (point == null) { notice = refusal(); return; }
        Route.Stop stop = new Route.Stop("", point[0], point[1], true);
        if (mode == Mode.VIA) {
            int at = position(point);
            if (at < 0) { notice = "先に駅を2つ以上追加してください"; return; }
            remember();
            editing.stops.add(at, stop); picked = stop;
        } else if (mode == Mode.TRACK) {
            remember();
            List<Route.Part> tracks = owner(true);
            if (trackAt >= tracks.size()) { trackAt = tracks.size(); tracks.add(new Route.Part(Route.Kind.TRACK)); }
            Route.Part track = tracks.get(trackAt);
            List<Route.Stop> before = new ArrayList<Route.Stop>(track.points);
            insert(track.points, stop); picked = stop;
            // 上下線分離の線路には、新しく並走するようになった路線の駅も置きます。
            if (splitTrack() && track.points.size() > 1 && finder != null) TrackStations.add(editing, focus.span, track, before, finder);
        } else {
            Focus at = focus.chosen() ? focus : nearest(x, z, line * 1.5);
            remember();
            if (at == null || !cut(point, at)) { history.pop(); notice = "線路の端や、区間の境のすぐ近くでは分けられません"; return; }
            focus = Focus.NONE;
        }
        notice = "";
        save();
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
        for (RouteLayout.Line each : editedLines()) {
            if (each.part != 0 && each.track < 0) continue;
            // 反対の線路を路線の線へつないだ部分は、線路の上ではありません。
            int[] range = {each.joinStart >= 0 ? 1 : 0, each.x.length - (each.joinEnd >= 0 ? 2 : 1)};
            double[] found = on(each, range, x, z, least);
            if (found == null || best != null && RouteLayout.length(found[0] - x, found[1] - z) >= least) continue;
            best = each; point = found; least = RouteLayout.length(found[0] - x, found[1] - z);
        }
        int last = best == null ? 0 : best.x.length - 1;
        boolean beyond = best != null && best.part == 0 && !editing.loop && (RouteLayout.length(best.x[0] - point[0], best.z[0] - point[1]) < 1 || RouteLayout.length(best.x[last] - point[0], best.z[last] - point[1]) < 1);
        if (best != null && !beyond) return new Spot(point, best);
        // 登録済みの駅の近くでは、その駅の横の線路に置きます。
        Route.Stop near = pick(stations(false), x, z, rails);
        double[] rail = near.via ? null : snap(lines, near.x, near.z, RAIL_REACH);
        if (rail == null) rail = snap(lines, x, z, rails);
        if (rail == null) return null;
        RouteLayout.Line main = main();
        if (main != null && !editing.loop) {
            // 路線の途中と並ぶ別の線路をクリックしたときに、端の先の駅にしません。
            int at = RouteLayout.nearest(main, 0, main.x.length - 1, rail[0], rail[1]);
            if (at > 2 && at < main.x.length - 3 && RouteLayout.length(main.x[at] - rail[0], main.z[at] - rail[1]) < RAIL_REACH) return null;
        }
        return new Spot(rail, null);
    }
    /** クリックした位置に駅を加えます。駅の上なら、その駅を選びます。 */
    private static void station(List<RailLine> lines, double x, double z, double rails, double line) {
        notice = "";
        Handle over = find(x, z, line / 2);
        if (over != null) { picked = over.stop; return; }
        Spot spot = spot(lines, x, z, rails, line);
        if (spot == null) { notice = refusal(); return; }
        Route.Stop stop = new Route.Stop("", spot.point[0], spot.point[1], false);
        List<Route.Stop> list = editing.stops;
        int index;
        if (spot.line != null && spot.line.track >= 0) {
            if (spot.line.span >= editing.spans.size() || spot.line.track >= editing.spans.get(spot.line.span).tracks.size()) return;
            list = editing.spans.get(spot.line.span).tracks.get(spot.line.track).points;
            name(stop);
            if (!stop.name.isEmpty()) for (Route.Stop other : list) if (stop.sameStation(other)) { notice = stop.name + "はこの線路に追加済みです。「駅を移動」で動かせます"; return; }
            index = slot(spot.line, list, stop);
        } else {
            // 登録済みの駅の近くでは、その駅の名前と読みを使います。
            Route.Stop near = pick(stations(false), x, z, rails);
            if (!near.via) { stop.name = near.name; stop.kana = near.kana; stop.roman = near.roman; }
            index = spot.line != null ? slot(spot.line, list, stop) : list.size() > 1 && !editing.loop && distance(list.get(0), stop) < distance(list.get(list.size() - 1), stop) ? 0 : list.size();
            for (int side = index - 1; side <= index; side++) if (side >= 0 && side < list.size() && !stop.name.isEmpty() && stop.sameStation(list.get(side))) { notice = "同じ駅は続けて追加できません"; return; }
        }
        remember();
        list.add(index, stop);
        picked = stop;
        save();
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
        return Math.max(1, Math.min(list.size() - (list == editing.stops && editing.loop ? 0 : 1), count));
    }
    /** もう片方の線路の駅に、路線の同じ駅の名前と読みを付けます。近くになければ、ほかの路線の駅を使い、それもなければ名前のない駅にします。 */
    private static void name(Route.Stop stop) {
        List<Route.Stop> own = new ArrayList<Route.Stop>();
        for (Route.Stop each : editing.stops) if (!each.via && !each.name.isEmpty()) own.add(each);
        // 200ブロック以内なら、同じ駅として名前の変更も揃います。
        Route.Stop near = pick(own, stop.x, stop.z, 200);
        if (near.via) near = pick(stations(false), stop.x, stop.z, 32);
        if (!near.via) { stop.name = near.name; stop.kana = near.kana; stop.roman = near.roman; }
    }
    /** クリックすると点を置く位置です。置けない所ではnullを返します。描画では、この位置をカーソルに合わせて示します。 */
    static double[] candidate(List<RailLine> lines, double x, double z, double rails, double line) {
        aligned = null;
        if (mode == Mode.SELECT || mode == Mode.MOVE || concealed) return null;
        if (mode == Mode.STOPS) { Spot spot = spot(lines, x, z, rails, line); return spot == null ? null : spot.point; }
        if (mode == Mode.CUT) {
            Focus at = focus.chosen() ? focus : nearest(x, z, line * 1.5);
            if (at == null) return null;
            for (RouteLayout.Line each : editedLines()) {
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
    private static double[] aligned;
    static double[] aligned() { return aligned; }
    /** 点を揃える相手です。もう片側の線路の点と駅、区間の境で、今置いている線路の点は除きます。 */
    private static List<Route.Stop> targets() {
        List<Route.Stop> own = mode == Mode.TRACK ? track() == null ? null : track().points : editing.stops, result = new ArrayList<Route.Stop>();
        if (own != editing.stops) result.addAll(editing.stops);
        for (Route.Span span : editing.allSpans(true)) {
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
        for (RouteLayout.Line line : editedLines()) for (double[] each : line.beside) {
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
    private static Focus junctionsFocus;
    private static int junctionsVersion;
    private static List<double[]> junctionsKnown = Collections.emptyList();
    /** 選んだ線路の線の上の、区間を分けられる分岐点です。線路を選んでいなければ、路線のすべての線の分岐点です。 */
    static List<double[]> junctions() {
        int version = XaeroRails.routes == null ? 0 : XaeroRails.routes.version();
        if (layout == junctionsLayout && focus == junctionsFocus && version == junctionsVersion) return junctionsKnown;
        junctionsLayout = layout; junctionsFocus = focus; junctionsVersion = version; junctionsKnown = Collections.emptyList();
        List<double[]> result = new ArrayList<double[]>();
        for (RouteLayout.Line line : editedLines()) for (Focus each : focus.chosen() ? Collections.singletonList(focus) : focuses(line)) { int[] range = range(line, each, false); if (range != null) result.addAll(junctions(line, range)); }
        junctionsKnown = result;
        return junctionsKnown;
    }
    private static List<double[]> junctions(RouteLayout.Line line, int[] range) {
        List<double[]> result = new ArrayList<double[]>();
        for (double[] each : line.junctions) { double[] point = on(line, range, each[0], each[1], JUNCTION_REACH); if (point != null && apart(line, range, point)) result.add(point); }
        return result;
    }
    private static double[] nearest(List<double[]> points, double x, double z, double reach) {
        double[] result = null;
        for (double[] each : points) { double distance = RouteLayout.length(each[0] - x, each[1] - z); if (distance <= reach) { reach = distance; result = each; } }
        return result;
    }
    private static String refusal() {
        if (mode == Mode.STOPS) return "路線の線の上か、端の駅より先の線路の上をクリックしてください";
        return mode == Mode.CUT ? !focus.chosen() ? "線の上をクリックしてください" : "選んだ線路の線の上をクリックしてください" : "選んだ区間の線路の上をクリックしてください";
    }
    /** 選んだ線路の、線の中での範囲です。wholeなら、中の区間によらず線路の全体です。ほかの線ではnullを返します。 */
    private static int[] range(RouteLayout.Line line, boolean whole) { return range(line, focus, whole); }
    private static int[] range(RouteLayout.Line line, Focus focus, boolean whole) {
        int last = line.x.length - 1;
        if (!focus.chosen()) return null;
        if (focus.track >= 0) {
            if (line.span != focus.span || line.track != focus.track || focus.span >= editing.spans.size() || focus.track >= editing.spans.get(focus.span).tracks.size()) return null;
            return inner(line, editing.spans.get(focus.span).tracks.get(focus.track).spans, focus.inner, 0, last, whole);
        }
        if (line.part != 0) return null;
        if (focus.span >= editing.spans.size()) return new int[] {0, last};
        int[] outer = RouteLayout.spans(line, editing.spans, 0, last)[focus.span];
        return focus.track == Focus.WHOLE ? whole ? new int[] {0, last} : outer : inner(line, editing.spans.get(focus.span).spans, focus.inner, outer[0], outer[1], whole);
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
    private static RouteLayout.Line main() { for (RouteLayout.Line line : editedLines()) if (line.part == 0) return line; return null; }
    /** 線路の上の点が、選んだ区間の横にあるかどうかです。 */
    private static boolean inside(double[] point) {
        for (RouteLayout.Line line : editedLines()) {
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
        if (editing.stops.size() < 2) return -1;
        RouteLayout.Line line = main();
        if (line != null && line.list.size() == editing.stops.size()) {
            int at = RouteLayout.nearest(line, 0, line.x.length - 1, point[0], point[1]), count = 0;
            while (count < editing.stops.size() && line.stops[count] <= at) count++;
            return Math.max(1, Math.min(editing.stops.size() - (editing.loop ? 0 : 1), count));
        }
        return Math.min(editing.stops.size() - 1, (int) Math.floor(editing.progress(new Route.Stop("", point[0], point[1], true))) + 1);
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
    private static boolean cut(double[] point, Focus focus) {
        if (focus.track == Focus.WHOLE) {
            int index = editing.cut(editing.progress(new Route.Stop("", point[0], point[1], true)));
            if (index < 0) return false;
            // 分けた所は、クリックした路線の線の上の位置にします。
            editing.spans.get(index).end.x = point[0]; editing.spans.get(index).end.z = point[1];
            return true;
        }
        for (RouteLayout.Line line : editedLines()) {
            int[] range = range(line, focus, true);
            if (range != null) return RouteLayout.cut(line, list(focus), range[0], range[1], point[0], point[1]);
        }
        return false;
    }
    /** クリックした線路を選びます。 */
    private static void choose(double x, double z, double reach) {
        Focus result = nearest(x, z, reach);
        if (result != null) select(result);
    }
    /** 指定した位置に一番近い線路です。届かなければnullを返します。 */
    private static Focus nearest(double x, double z, double reach) {
        double best = reach;
        Focus result = null;
        for (RouteLayout.Line line : editedLines()) for (Focus each : focuses(line)) {
            int[] range = range(line, each, false);
            double[] point = range == null ? null : on(line, range, x, z, best);
            if (point == null) continue;
            best = RouteLayout.length(point[0] - x, point[1] - z); result = each;
        }
        return result;
    }
    /** 1本の線の中で選べる線路です。 */
    private static List<Focus> focuses(RouteLayout.Line line) {
        List<Focus> result = new ArrayList<Focus>();
        if (line.span >= 0) {
            if (line.span < editing.spans.size() && line.track < editing.spans.get(line.span).tracks.size())
                for (int i = 0; i < Math.max(1, editing.spans.get(line.span).tracks.get(line.track).spans.size()); i++) result.add(new Focus(line.span, line.track, i));
        } else if (line.part == 0) for (int s = 0; s < Math.max(1, editing.spans.size()); s++) {
            if (editing.spans.isEmpty() || editing.spans.get(s).lane != Route.Lane.SPLIT) result.add(new Focus(s, Focus.WHOLE, 0));
            else for (int i = 0; i < Math.max(1, editing.spans.get(s).spans.size()); i++) result.add(new Focus(s, -1, i));
        }
        return result;
    }
    /** 選んだ線路の、線の真ん中の位置です。まだ計算されていなければnullを返します。 */
    static double[] middle() {
        for (RouteLayout.Line line : editedLines()) {
            int[] range = range(line, false);
            if (range != null) { int at = (range[0] + range[1]) / 2; return new double[] {line.x[at], line.z[at]}; }
        }
        return null;
    }

    /** ドラッグで動かせる点です。 */
    private static final class Handle {
        final Route.Stop stop;
        /** 区間の境なら、その区間の一覧と番号と、線の上で動かせる範囲を求める線路です。ほかの点ではnullです。 */
        final List<Route.Span> spans;
        final int index;
        final Focus owner;
        double startX, startZ;
        boolean moved;
        Handle(Route.Stop stop, List<Route.Span> spans, int index, Focus owner) { this.stop = stop; this.spans = spans; this.index = index; this.owner = owner; }
    }
    /** つかんでいる点です。 */
    private static Handle handle;
    private static List<Handle> handles() {
        List<Handle> result = new ArrayList<Handle>();
        if (editing == null || concealed) return result;
        if (stationMode()) {
            for (Route.Stop stop : editing.stops) if (!stop.via) result.add(new Handle(stop, null, 0, null));
            for (Route.Span span : editing.spans) if (span.lane == Route.Lane.SPLIT) for (Route.Part track : span.tracks) for (Route.Stop stop : track.points) if (!stop.via) result.add(new Handle(stop, null, 0, null));
            return result;
        }
        if (mode == Mode.VIA) for (Route.Stop stop : scope()) if (stop.via) result.add(new Handle(stop, null, 0, null));
        if (mode == Mode.TRACK && track() != null) for (Route.Stop stop : track().points) result.add(new Handle(stop, null, 0, null));
        // 区間の境は、「区間を分ける」の間だけ出します。
        if (mode != Mode.CUT) return result;
        for (int s = 0; s < editing.spans.size(); s++) {
            Route.Span each = editing.spans.get(s);
            ends(result, editing.spans, s, new Focus(s, Focus.WHOLE, 0));
            if (each.lane == Route.Lane.SPLIT) for (int i = 0; i < each.spans.size(); i++) ends(result, each.spans, i, new Focus(s, -1, i));
            for (int t = 0; t < each.tracks.size(); t++) {
                if (each.lane == Route.Lane.SPLIT) for (int i = 0; i < each.tracks.get(t).spans.size(); i++) ends(result, each.tracks.get(t).spans, i, new Focus(s, t, i));
            }
        }
        return result;
    }
    /** 辿る線路を直すときに並べる、選んだ区間の中の駅と経由点です。 */
    static List<Route.Stop> scope() {
        if (editing == null || !focus.chosen() || editing.spans.isEmpty()) return editing == null ? new ArrayList<Route.Stop>() : new ArrayList<Route.Stop>(editing.stops);
        double from = editing.end(focus.span - 1), to = editing.end(focus.span);
        if (focus.track == -1) {
            List<Route.Span> inner = list();
            if (focus.inner > 0 && focus.inner <= inner.size()) from = editing.progress(inner.get(focus.inner - 1).end);
            if (focus.inner < inner.size() && inner.get(focus.inner).end != null) to = editing.progress(inner.get(focus.inner).end);
        }
        List<Route.Stop> result = new ArrayList<Route.Stop>();
        for (int i = 0; i < editing.stops.size(); i++) if (i >= from - 1e-3 && i <= to + 1e-3) result.add(editing.stops.get(i));
        return result;
    }
    /** 右クリックした点を消します。線路を直す2つの画面だけで使え、消したときにtrueを返します。 */
    static boolean eraseAt(GuiMap map, int x, int y) {
        double[] camera = camera(map), at = world(camera, x, y);
        return erase(at[0], at[1], reach(GRAB_PIXELS, camera[2]));
    }
    static boolean erase(double x, double z, double reach) {
        if (mode != Mode.VIA && mode != Mode.TRACK || handle != null) return false;
        Handle found = find(x, z, reach);
        return found != null && erase(found.stop);
    }
    /** 経由点か、加えた線路の点を消します。線路には点が2つ要るため、最後の2つは消しません。 */
    static boolean erase(Route.Stop stop) {
        List<Route.Stop> points = mode == Mode.VIA && stop.via ? editing.stops : mode == Mode.TRACK && track() != null ? track().points : null;
        if (points == null || !points.contains(stop)) return false;
        if (mode == Mode.TRACK && points.size() <= 2) { notice = "線路には点が2つ要ります。線路ごと消すときは「線路を削除」を押します"; return false; }
        change(() -> points.remove(stop));
        if (picked == stop) picked = null;
        return true;
    }
    private static void ends(List<Handle> result, List<Route.Span> spans, int index, Focus owner) {
        if (index < spans.size() - 1 && spans.get(index).end != null) result.add(new Handle(spans.get(index).end, spans, index, owner));
    }
    private static Handle find(double x, double z, double reach) {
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
        double[] camera = camera(map), at = world(camera, x, y);
        return grab(at[0], at[1], reach(GRAB_PIXELS, camera[2]));
    }
    static boolean grab(double x, double z, double reach) {
        // 駅を加える間は、駅の上で押しても地図を動かせます。クリックなら、その駅を選びます。
        handle = base != null || mode == Mode.STOPS ? null : find(x, z, reach);
        if (handle != null) { handle.startX = x; handle.startZ = z; }
        return handle != null;
    }
    static boolean grabbing() { return handle != null; }
    /** つかんでいる点を動かします。駅・経由点・線路の点は線路の上、区間の境は路線の線の上だけを動きます。slackより短い動きは、クリックとみなします。 */
    static void drag(List<RailLine> lines, double x, double z, double reach, double slack) {
        if (handle == null || !handle.moved && RouteLayout.length(x - handle.startX, z - handle.startZ) < slack) return;
        aligned = null;
        double[] point = handle.spans != null ? boundary(x, z, reach) : stationMode() ? null : align(lines, x, z, reach / 2);
        if (point == null && handle.spans == null) point = snap(lines, x, z, reach);
        if (point == null || point[0] == handle.stop.x && point[1] == handle.stop.z) return;
        if (!handle.moved) remember();
        handle.moved = true;
        handle.stop.x = point[0]; handle.stop.z = point[1];
        // 動かした駅は、実在の路線の位置を合わせ直しても元へ戻しません。
        if (editing.stops.contains(handle.stop) && !handle.stop.via) { handle.stop.y = null; handle.stop.edited |= !editing.shape.isEmpty(); }
        else if (!handle.stop.via) handle.stop.y = null;
        notice = "";
        // 線も動きに合わせて計算し直します。計算は1つずつ進めるため、重なりません。
        if (XaeroRails.routes != null) XaeroRails.routes.changed();
    }
    /** 区間の境を動かせる、前後の区間の中の位置です。 */
    private static double[] boundary(double x, double z, double reach) {
        for (RouteLayout.Line line : editedLines()) {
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
        if (mode != Mode.CUT) picked = value.stop;
        if (value.moved) save();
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
    private static int guiScale(Minecraft mc) { return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor(); }

    private static int textScale(Minecraft mc) { int scale = guiScale(mc); return Math.max(1, scale <= 2 ? scale : scale - 1); }

    private static <T> T result(Future<T> future) {
        try { return future.get(); }
        catch (ExecutionException exception) { XaeroRails.LOG.warn("Could not build the route map", exception.getCause()); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
        return null;
    }
    /** 線路のない区間も描くかどうかです。編集中は、いつも描きます。 */
    private static boolean unbuilt() { return style() == RailMapSettings.Unbuilt.SOLID; }
    /** 線の並べ方です。破線と実線は並べ方が同じため、SOLIDにまとめます。 */
    private static RailMapSettings.Unbuilt style() {
        RailMapSettings.Unbuilt value = XaeroRails.settings().unbuilt();
        return active() || value == RailMapSettings.Unbuilt.DASHED ? RailMapSettings.Unbuilt.SOLID : value;
    }
    private static void show(RouteLayout next) { if (layout != next) { layout = next; layoutNumber++; } }
    /** 編集している路線です。線路と見比べ、線の上に点を置けるよう、ほかの路線と並べずに実際の位置へ描きます。 */
    private static Route alone() { return editingRoute() ? editing : null; }
    /** 拡大率や編集の状態に合う並べ方へ切り替えます。計算が終わるまでは前の並べ方で描きます。 */
    private static void arrangeForZoom() {
        if (arrangeJob != null && arrangeJob.isDone()) { Arranged next = result(arrangeJob); arrangeJob = null; if (next != null) { arranged.removeIf(value -> value.alone != next.alone || value.style != next.style); while (arranged.size() >= 6) arranged.remove(0); arranged.add(next); } }
        if (prepared == null) return;
        Route alone = alone();
        RailMapSettings.Unbuilt style = style();
        for (Arranged each : arranged) if (each.level == level && each.alone == alone && each.style == style) { show(each.layout); return; }
        if (arrangeJob != null) return;
        List<RouteLayout.Line> lines = prepared;
        int wanted = level;
        arrangeJob = WORKER.submit(() -> Arranged.of(lines, wanted, alone, style));
    }
    private static void update() {
        RouteBook currentBook = XaeroRails.routes;
        RailStore currentStore = XaeroRails.store;
        if (currentBook != book || currentStore != store) {
            book = currentBook; store = currentStore; bookVersion = storeVersion = -1; layout = null; names = null; labels = Collections.emptyList(); labelJob = null; shownKey = labelKey = ""; shown = Collections.emptySet(); finder = null; coverage = null; surveyed = false; job = null; nameJob = null; arrangeJob = null; prepared = null; arranged.clear(); nameCache.clear(); shownCache.clear(); widthsLayout = -1;
        }
        if (job != null && job.isDone()) {
            Built next = result(job); job = null;
            if (next == null) { retryAt = System.nanoTime() + RAIL_UPDATE_NANOS; surveyed = false; }
            else {
                finder = next.finder; coverage = next.coverage; prepared = next.lines; arrangeJob = null; arranged.clear(); arranged.add(next.arranged); show(next.arranged.layout);
                RouteAlignment alignment = next.alignment, previous = book.alignment;
                if (alignment != null && alignment != book.alignment) {
                    book.alignment = alignment;
                    if (alignment.confirmed()) alignment.save(book.alignmentFile());
                    book.relocate(RouteCatalog.get(), previous, alignment);
                }
            }
        }
        arrangeForZoom();
        if (job != null || book == null || store == null || !store.ready() || retryAt != 0 && System.nanoTime() - retryAt < 0) return;
        retryAt = 0;
        boolean catalog = catalogWanted;
        for (Route route : book.routes()) catalog |= !route.shape.isEmpty();
        int visible = XaeroRails.settings().version();
        boolean rails = finder == null || catalog && !surveyed || storeVersion < 0 || visible != settingsVersion || store.version() != storeVersion && System.nanoTime() - lastRails > Math.max(RAIL_UPDATE_NANOS, workNanos * 10);
        if (!rails && book.version() == bookVersion) return;
        final List<RailLine> lines = rails ? RailMapOverlay.visibleLines() : null;
        final List<Route> routes = book.visibleCopies();
        if (editingRoute()) for (Route route : routes) route.apart = route.source == editing;
        final RouteFinder known = finder;
        final RouteCoverage knownCoverage = coverage;
        final RouteAlignment saved = book.alignment;
        final boolean real = catalog;
        final int wanted = level;
        final Route alone = alone();
        if (rails) { storeVersion = store.version(); settingsVersion = visible; lastRails = System.nanoTime(); }
        bookVersion = book.version();
        surveyed |= rails && catalog;
        RailMapSettings.Unbuilt style = style();
        job = WORKER.submit(() -> {
            long started = System.nanoTime();
            RouteFinder network = lines == null ? known : new RouteFinder(lines, known);
            RouteAlignment alignment = saved;
            RouteCoverage covered = knownCoverage;
            if (lines != null && real) {
                alignment = RouteAlignment.update(RouteCatalog.get(), lines, saved);
                covered = alignment == null ? null : new RouteCoverage(RouteCatalog.get(), alignment, lines);
            }
            List<RouteLayout.Line> result = RouteLayout.prepare(routes, network, covered);
            Arranged first = Arranged.of(result, wanted, alone, style);
            workNanos = System.nanoTime() - started;
            return new Built(network, result, first, alignment, covered);
        });
    }

    private static double steadyScale;
    /**
     * 線・印・名前を別々に整数のピクセルへ丸めると、動かしたときに互いに震えて見えます。
     * 拡大率が変わらない間は地図の位置の方をピクセルに揃え、路線図の全体を一緒に動かします。
     */
    static double[] steady(double[] camera, double previousScale) {
        if (camera[2] != previousScale) return camera;
        return new double[] {Math.round(camera[0] * camera[2]) / camera[2], Math.round(camera[1] * camera[2]) / camera[2], camera[2]};
    }
    /** 地図を描いた後、ウェイポイントの前に描きます。原点は画面の中心、単位は画面のピクセルです。 */
    static void draw(GuiMap map) {
        RailMapSettings settings = XaeroRails.settings();
        Minecraft mc = Minecraft.getMinecraft();
        double[] real = camera(map), camera = steady(real, steadyScale);
        steadyScale = real[2];
        int text = textScale(mc);
        double width = lineWidth(settings, text, camera[2]);
        level = RouteLayout.level(width / camera[2]);
        update();
        hovered = null; hoveredWaypoint = null; waypointMarks = Collections.emptyList();
        RouteLayout current = layout;
        double reachX = mc.displayWidth / 2.0, reachZ = mc.displayHeight / 2.0;
        boolean editing = active(), unbuilt = unbuilt(), dashed = settings.unbuilt() != RailMapSettings.Unbuilt.SOLID;
        boolean terrain = settings.shown(RailMapSettings.Layer.TERRAIN), rails = settings.shown(RailMapSettings.Layer.RAILS);
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glScaled(1 / camera[2], 1 / camera[2], 1);
            GlyphPages.check(mc.getTextureManager());
            RoutePainter.begin();
            if (!terrain) RoutePainter.box(-reachX - 1, -reachZ - 1, reachX * 2 + 2, reachZ * 2 + 2, settings.theme().map, 1);
            // 登録の目印になるよう、登録中と、まだ路線がないときは、隠している線路も細く描きます。
            // 地形と線路の両方を表示しているときは、地形と一緒に描き終えています。
            if (terrain ? !rails && editing : rails || editing || current == null || current.lines.isEmpty()) {
                int originX = (int) Math.floor(real[0]), originZ = (int) Math.floor(real[1]);
                GL11.glPushMatrix();
                GL11.glScaled(camera[2], camera[2], 1); GL11.glTranslated(originX - real[0], originZ - real[1], 0);
                RailPainter.ribbons(RailMapOverlay.visibleLines(), originX, originZ, camera[2], mc.displayWidth, mc.displayHeight, rails ? settings.width() : text, terrain ? RailPainter.COLOR : RAIL_COLOR);
                GL11.glPopMatrix();
            }
            double nameSize = textSize(text, settings.size(RailMapSettings.Text.STATIONS)), waypointRadius = width * 0.8 + text;
            boolean waypoints = settings.shown(RailMapSettings.Layer.WAYPOINTS) && !choosingStation() && xaero.map.WorldMap.settings.waypoints;
            if (waypoints) {
                List<double[]> blocked = new ArrayList<double[]>();
                if (current != null) block(blocked, shown, settings.shown(RailMapSettings.Text.STATIONS) ? names : null, camera, width, reachX, reachZ);
                waypointMarks = RouteWaypoints.place(independent(), camera, waypointRadius, text, nameSize, mc.fontRenderer.FONT_HEIGHT, mc.fontRenderer::getStringWidth, reachX, reachZ, blocked);
            }
            if (current == null) { drawWaypoints(mc.fontRenderer, map, text, camera, nameSize, settings.theme()); return; }
            drawLines(current, camera, width, reachX, reachZ, unbuilt, dashed);
            showStations(current, camera[2], width, text, unbuilt);
            // 右クリックと同じ判定を使い、メニューが開く駅だけを目立たせます。
            if (!editing && RailMapOverlay.reachable(map)) hovered = station(map, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
            for (RouteLayout.Station station : shown) {
                if (!close(station, camera, width, reachX, reachZ)) continue;
                RoutePainter.Mark mark = RoutePainter.mark(station, camera[0], camera[1], camera[2], width);
                RoutePainter.opacity = mine(station) ? 1 : DIM;
                if (mark.visible(reachX + width * 2, reachZ + width * 2)) RoutePainter.station(mark, radius(station, camera[2], width), edge(text, camera[2]));
            }
            RoutePainter.opacity = 1;
            drawNames(mc.fontRenderer, current, camera, width, text, reachX, reachZ, unbuilt, settings.theme());
            drawWaypoints(mc.fontRenderer, map, text, camera, nameSize, settings.theme());
            if (editing) drawEditing(camera, pointer(map, camera), width, text, reachX, reachZ);
            else if (hovered != null) highlight(mc.fontRenderer, hovered, settings.shown(RailMapSettings.Text.STATIONS) ? names : null, camera, width, text, textSize(text, settings.size(RailMapSettings.Text.STATIONS)), settings.theme());
        } finally { RoutePainter.opacity = 1; RoutePainter.end(); GL11.glPopMatrix(); GL11.glPopAttrib(); }
    }
    /** 編集中の路線以外の濃さと、編集中の路線のうち選んでいない線路の濃さです。 */
    static final float DIM = 0.28F, UNCHOSEN = 0.5F;
    /** 路線の線を描きます。編集中は、ほかの路線を薄い半透明にし、選んだ線路だけをはっきり描きます。 */
    static void drawLines(RouteLayout current, double[] camera, double width, double reachX, double reachZ, boolean unbuilt, boolean dashed) {
        boolean edited = editing != null && editingRoute();
        for (int pass = edited ? 0 : 1; pass < 2; pass++) for (RouteLayout.Line line : current.lines) {
            if (edited && (line.route.source == editing) != (pass == 1)) continue;
            RoutePainter.opacity = !edited ? 1 : pass == 0 ? DIM : stationMode() || !focus.chosen() ? 1 : UNCHOSEN;
            RoutePainter.line(line, camera[0], camera[1], camera[2], width, reachX, reachZ, unbuilt, dashed);
        }
        RoutePainter.opacity = 1;
        if (edited && !stationMode() && focus.chosen()) for (RouteLayout.Line line : editedLines()) {
            // 上下線分離の区間を選んでいるときは、その区間に加えた線路も一緒に示します。
            int[] range = focus.track == Focus.WHOLE && line.span == focus.span && line.span >= 0 ? new int[] {0, line.x.length - 1} : range(line, false);
            if (range == null) continue;
            double from = line.drawFrom, to = line.drawTo;
            line.drawFrom = Math.max(from, range[0]); line.drawTo = Math.min(to, range[1]);
            if (line.drawFrom < line.drawTo) RoutePainter.line(line, camera[0], camera[1], camera[2], width, reachX, reachZ, unbuilt, dashed);
            line.drawFrom = from; line.drawTo = to;
        }
    }
    /** 編集中の路線の駅かどうかです。編集していなければ、いつもtrueです。 */
    private static boolean mine(RouteLayout.Station station) {
        if (!editingRoute()) return true;
        for (RouteLayout.Line line : station.lines) if (line.route.source == editing) return true;
        return false;
    }
    /** カーソルの下にある、右クリックでメニューの開く駅です。 */
    static boolean hovering() { return hovered != null || hoveredWaypoint != null; }
    /** カーソルの下にあるウェイポイントです。なければnullを返します。 */
    static Object hoveredWaypoint() { return hoveredWaypoint == null ? null : hoveredWaypoint.point.source; }
    /** 画面のピクセルの位置にある、路線図のウェイポイントです。なければnullを返します。 */
    static Object waypointAt(int mouseX, int mouseY, boolean station) {
        RouteWaypoints.Mark mark = waypoint(mouseX, mouseY, station);
        return mark == null ? null : mark.point.source;
    }
    private static RouteWaypoints.Mark waypoint(int mouseX, int mouseY, boolean station) {
        Minecraft mc = Minecraft.getMinecraft();
        return RouteWaypoints.at(waypointMarks, mouseX - mc.displayWidth / 2, mouseY - mc.displayHeight / 2, textScale(mc) * 3, station);
    }
    private static RouteWaypoints.Mark hoveredWaypoint;
    private static List<RouteWaypoints.Mark> waypointMarks = Collections.emptyList();
    private static List<RouteWaypoints.Point> waypoints = Collections.emptyList();
    private static long waypointsRead;
    private static int waypointsVersion;
    /** 駅と重ならないウェイポイントです。編集や路線の表示の変更は、0.5秒以内に反映します。 */
    private static List<RouteWaypoints.Point> independent() {
        long now = System.nanoTime();
        if (waypointsRead != 0 && now - waypointsRead < 500_000_000L) return waypoints;
        waypointsRead = now;
        List<RouteWaypoints.Point> found = new ArrayList<RouteWaypoints.Point>();
        List<xaero.map.mods.gui.Waypoint> all = SupportMods.minimap() ? SupportMods.xaeroMinimap.getWaypointsFiltered() : null;
        if (all != null) for (xaero.map.mods.gui.Waypoint each : all) if (SupportMods.xaeroMinimap.waypointIsGood(each))
            found.add(new RouteWaypoints.Point(each, EnumChatFormatting.getTextWithoutFormattingCodes(each.getName()), each.getX() + 0.5, each.getZ() + 0.5, each.getRightClickTitleBackgroundColor() & 0xFFFFFF));
        List<RouteWaypoints.Point> next = RouteWaypoints.independent(found, XaeroRails.routes == null ? Collections.<Route>emptyList() : XaeroRails.routes.visibleCopies());
        // 位置か名前が変わったときだけ、路線名の配置を計算し直します。
        boolean same = next.size() == waypoints.size();
        for (int i = 0; same && i < next.size(); i++) same = next.get(i).name.equals(waypoints.get(i).name) && next.get(i).x == waypoints.get(i).x && next.get(i).z == waypoints.get(i).z;
        if (!same) waypointsVersion++;
        return waypoints = next;
    }
    private static void drawWaypoints(FontRenderer font, GuiMap map, int text, double[] camera, double size, RailMapOptions.Tone tone) {
        if (waypointMarks.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!active() && RailMapOverlay.reachable(map)) hoveredWaypoint = waypoint(Mouse.getX(), mc.displayHeight - Mouse.getY() - 1, hovered != null);
        if (hoveredWaypoint != null) hovered = null;
        for (RouteWaypoints.Mark mark : waypointMarks) if (mark != hoveredWaypoint) waypoint(font, mark, text, camera[2], size, tone, false);
        if (hoveredWaypoint != null) waypoint(font, hoveredWaypoint, text, camera[2], size, tone, true);
    }
    /** 印と名前を描きます。カーソルを乗せたときは、駅と同じように印を広げ、名前に下線を引きます。 */
    static void waypoint(FontRenderer font, RouteWaypoints.Mark mark, int text, double scale, double size, RailMapOptions.Tone tone, boolean over) {
        RouteWaypoints.draw(mark, mark.radius + (over ? text : 0), edge(text, scale));
        if (mark.point.name.isEmpty() || !mark.named && !over) return;
        double x = Math.round(mark.left + size), y = Math.round(mark.top + size), wide = font.getStringWidth(mark.point.name) * size, line = y + font.FONT_HEIGHT * size;
        if (!mark.named) RoutePainter.box(x - size * 2, y - size * 2, wide + size * 4, font.FONT_HEIGHT * size + size * 4, tone.edge, 0.85F);
        text(font, mark.point.name, x, y, size, tone.text, tone.edge);
        if (!over) return;
        RoutePainter.box(x - size / 2, line - size / 2, wide + size, size * 2, tone.edge, 1);
        RoutePainter.box(x, line, wide, size, tone.text, 1);
    }
    /** 駅の印を少し大きくし、駅名に下線を引きます。駅名を出していない駅では、印の横に駅名も出します。 */
    static void highlight(FontRenderer font, RouteLayout.Station station, Names names, double[] camera, double width, int text, double size, RailMapOptions.Tone tone) {
        RoutePainter.Mark mark = RoutePainter.mark(station, camera[0], camera[1], camera[2], width);
        double radius = radius(station, camera[2], width), x = mark.x() + radius + mark.halfX() + text * 3, y = mark.z() - (font.FONT_HEIGHT + 1) * size / 2;
        boolean named = false;
        if (names != null) for (Name name : names.names) if (name.station == station && name.label.visible) { x = name.left(mark); y = name.top(mark); named = true; }
        RoutePainter.station(mark, radius + text, edge(text, camera[2]));
        if (station.stop.name.isEmpty()) return;
        x = Math.round(x + size); y = Math.round(y + size);
        double wide = font.getStringWidth(station.stop.name) * size, line = y + font.FONT_HEIGHT * size;
        if (!named) {
            // 場所を空けずに出す駅名なので、線に紛れないよう薄い地を敷きます。
            RoutePainter.box(x - size * 2, y - size * 2, wide + size * 4, font.FONT_HEIGHT * size + size * 4, tone.edge, 0.85F);
            text(font, station.stop.name, x, y, size, tone.text, tone.edge);
        }
        RoutePainter.box(x - size / 2, line - size / 2, wide + size, size * 2, tone.edge, 1);
        RoutePainter.box(x, line, wide, size, tone.text, 1);
    }
    /** 地図を、その位置を中央にした1倍の表示にします。 */
    static void move(GuiMap map, double x, double z) {
        // 動きの途中の値が残ると位置がずれるため、慣性と拡大の動きも止めます。
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestination");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimZ");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "zoomAnim");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, false, "shouldResetCameraPos");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, 1.0, "userScale");
        ReflectionHelper.setPrivateValue(GuiMap.class, null, 1.0, "destScale");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, x, "cameraX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, z, "cameraZ");
    }
    /** 地図の中央の位置を、画面のピクセルの分だけずらします。慣性の動きは止めます。 */
    static void shift(GuiMap map, double pixelsX, double pixelsZ) {
        double[] camera = camera(map);
        center(map, camera[0] + pixelsX / camera[2], camera[1] + pixelsZ / camera[2]);
    }
    static void center(GuiMap map, double x, double z) {
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestination");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimZ");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, x, "cameraX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, z, "cameraZ");
    }
    /** 左のボタンを押している間の地図の移動と、離した後の慣性を、Xaeroの処理に任せます。 */
    static void hold(GuiMap map, boolean down) {
        ReflectionHelper.<xaero.map.gui.MapMouseButtonPress, GuiMap>getPrivateValue(GuiMap.class, map, "leftMouseButton").isDown = down;
    }
    /** 画面を閉じるとき、押しかけの移動を残さず止めます。 */
    static void drop(GuiMap map) {
        hold(map, false);
        ReflectionHelper.setPrivateValue(GuiMap.class, map, -1, "mouseDownPosX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, -1, "mouseDownPosY");
    }
    /** 次に描くときの拡大率です。拡大・縮小の動きの途中でなければ、今と同じです。 */
    static double nextScale(GuiMap map) {
        double now = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, map, "userScale"), wanted = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, null, "destScale");
        xaero.map.animation.Animation animation = ReflectionHelper.getPrivateValue(GuiMap.class, map, "zoomAnim");
        return camera(map)[2] * (now == wanted || animation == null ? 1 : animation.getCurrent() / now);
    }
    /** 動きを止めずに、地図の中央の位置をブロック数だけ横へずらします。ドラッグ中は、押した時の位置も揃えます。 */
    static void nudge(GuiMap map, double blocks) {
        if (blocks == 0) return;
        for (String field : new String[] {"cameraX", "mouseDownCameraX"})
            ReflectionHelper.setPrivateValue(GuiMap.class, map, ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, map, field) + blocks, field);
    }
    /** 拡大率を段階に分け、同じ段階の間は線の太さと名前の配置を変えません。段階の中で一番小さい拡大率で計算するため、重なりは増えません。 */
    private static double bucket(double scale) { return bucket(scale, 0); }
    /** stepだけ離れた段階の拡大率です。 */
    static double bucket(double scale, int step) { return Math.pow(2, (Math.floor(Math.log(scale) / Math.log(2) * 4 + 1e-9) + step) / 4); }
    static double lineWidth(RailMapSettings settings, int text, double scale) { return (settings.width() + 1) * text * (1 - 0.5 * RoutePainter.far(bucket(scale))); }
    static double edge(int text, double scale) { return Math.max(1, text * 0.8 * (1 - 0.4 * RoutePainter.far(bucket(scale)))); }
    /** 印を計算する前に、画面から遠い駅を除きます。 */
    private static boolean close(RouteLayout.Station station, double[] camera, double width, double reachX, double reachZ) {
        double margin = RouteLayout.COMPLEX * 2 * camera[2] + width * 16;
        return Math.abs(station.x(0) - camera[0]) * camera[2] < reachX + margin && Math.abs(station.z(0) - camera[1]) * camera[2] < reachZ + margin;
    }
    private static void showStations(RouteLayout current, double scale, double width, int text, boolean unbuilt) {
        String key = layoutNumber + "/" + bucket(scale) + "/" + width + "/" + text + "/" + unbuilt;
        if (key.equals(shownKey)) return;
        Set<RouteLayout.Station> cached = shownCache.get(key);
        shownKey = key; shown = cached != null ? cached : stations(current, bucket(scale), width, unbuilt);
        if (shownCache.size() > 32) shownCache.clear();
        shownCache.put(key, shown);
    }
    /** 印が重なって線を隠さないよう、乗り入れる路線の多い駅から順に、間を空けて選びます。 */
    static Set<RouteLayout.Station> stations(RouteLayout current, double scale, double width, boolean unbuilt) {
        List<RouteLayout.Station> order = new ArrayList<RouteLayout.Station>();
        for (RouteLayout.Station station : current.stations) if ((unbuilt || station.built) && !crowded(station, scale, width)) order.add(station);
        order.sort(Comparator.comparingInt(station -> -station.priority()));
        Set<RouteLayout.Station> result = new LinkedHashSet<RouteLayout.Station>();
        double far = RoutePainter.far(scale), cell = width * 24;
        Map<Long, List<double[]>> grid = new HashMap<Long, List<double[]>>();
        for (RouteLayout.Station station : order) {
            RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, scale, width);
            double size = radius(station, scale, width) + mark.size() / 2;
            boolean free = true;
            // 縮小するほど間を広く取ります。
            for (int x = -1; x <= 1 && free; x++) for (int z = -1; z <= 1 && free; z++) {
                List<double[]> list = grid.get(RouteLayout.cell(mark.x() + x * cell, mark.z() + z * cell, cell));
                if (list != null) for (double[] other : list) free &= RouteLayout.length(other[0] - mark.x(), other[1] - mark.z()) > (other[2] + size) * (1 + far * 0.8);
            }
            if (!free && far > 0) continue;
            result.add(station);
            long key = RouteLayout.cell(mark.x(), mark.z(), cell);
            List<double[]> list = grid.get(key);
            if (list == null) grid.put(key, list = new ArrayList<double[]>());
            list.add(new double[] {mark.x(), mark.z(), size});
        }
        return result;
    }
    /**
     * 編集中の印です。つかめる点と、クリックで点を置く位置を、カーソルに合わせていつも示します。
     * mouseは地図の上のカーソルの位置で、ボタンなどに隠れていればnullです。
     */
    private static void drawEditing(double[] camera, double[] mouse, double width, int text, double reachX, double reachZ) {
        if (!editingRoute()) return;
        List<RailLine> lines = RailMapOverlay.visibleLines();
        double rails = reach(PICK_PIXELS / 1.5, camera[2]), line = reach(LINE_PIXELS, camera[2]);
        if (handle != null) {
            Minecraft mc = Minecraft.getMinecraft();
            double[] at = world(camera, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
            if (Mouse.isButtonDown(0)) drag(lines, at[0], at[1], rails * 2, reach(2, camera[2])); else release();
        }
        if (editing == null || concealed) return;
        if (!stationMode()) drawTracks(camera, width, text, reachX, reachZ);
        if (mode == Mode.CUT || handle != null && handle.spans != null) drawJunctions(camera, text);
        if (handle != null && aligned != null) drawAligned(camera, new double[] {handle.stop.x, handle.stop.z}, text);
        drawHandles(camera, width, text, handle != null ? handle.stop : mouse == null ? null : over(mouse, camera));
        if (mouse == null || handle != null || over(mouse, camera) != null) return;
        double[] point = candidate(lines, mouse[0], mouse[1], rails, line);
        if (point != null) drawPreview(camera, point, width, text);
    }
    private static Route.Stop over(double[] mouse, double[] camera) {
        Handle found = find(mouse[0], mouse[1], reach(GRAB_PIXELS, camera[2]));
        return found == null ? null : found.stop;
    }
    private static void dot(double[] camera, double x, double z, double radius, int rgb) {
        double sx = (x - camera[0]) * camera[2], sz = (z - camera[1]) * camera[2];
        RoutePainter.capsule(sx, sz, sx, sz, radius, rgb);
    }
    /** クリックで置く点です。駅と区間の境は丸、経由点は四角、加えた線路の点は小さい丸で、どれも薄く重ねて置く前だと分かるようにします。 */
    static void drawPreview(double[] camera, double[] point, double width, int text) {
        if (aligned != null) drawAligned(camera, point, text);
        RoutePainter.opacity = 0.75F;
        if (mode == Mode.VIA) square(camera, point[0], point[1], text, 0xE60012);
        else { dot(camera, point[0], point[1], width * 0.9, 0x303030); dot(camera, point[0], point[1], width * 0.6, mode == Mode.STOPS ? 0xFFFFFF : 0xE60012); }
        RoutePainter.opacity = 1;
    }
    /** 吸い付いた相手と、点を置く位置を、黄色の細い線で結びます。分岐点では、黄色の印だけを出します。 */
    private static void drawAligned(double[] camera, double[] point, int text) {
        double ax = (aligned[0] - camera[0]) * camera[2], az = (aligned[1] - camera[1]) * camera[2], bx = (point[0] - camera[0]) * camera[2], bz = (point[1] - camera[1]) * camera[2];
        RoutePainter.capsule(ax, az, bx, bz, text, 0x303030); RoutePainter.capsule(ax, az, bx, bz, text * 0.5, 0xFFC400);
        dot(camera, aligned[0], aligned[1], text * 3, 0x303030); dot(camera, aligned[0], aligned[1], text * 2, 0xFFC400);
    }
    private static void square(double[] camera, double x, double z, double size, int rgb) {
        double sx = (x - camera[0]) * camera[2], sz = (z - camera[1]) * camera[2];
        RoutePainter.box(sx - size * 2, sz - size * 2, size * 4, size * 4, 0x303030, 1);
        RoutePainter.box(sx - size * 1.3, sz - size * 1.3, size * 2.6, size * 2.6, rgb, 1);
    }
    /** 区間を分けられる分岐点です。縮小して重なる印は省きます。 */
    static void drawJunctions(double[] camera, int text) {
        List<double[]> drawn = new ArrayList<double[]>();
        for (double[] each : junctions()) {
            if (nearest(drawn, each[0], each[1], text * 6 / camera[2]) != null) continue;
            drawn.add(each);
            dot(camera, each[0], each[1], text * 3, 0x303030); dot(camera, each[0], each[1], text * 2, 0xFFC400);
        }
    }
    /** つかめる点です。カーソルを合わせた点とつかんでいる点は、大きくして赤くします。 */
    static void drawHandles(double[] camera, double width, int text, Route.Stop chosen) {
        for (Handle each : handles()) {
            boolean over = each.stop == chosen || chosen == null && each.stop == picked && !stationMode();
            double size = text * (over ? 1.4 : 1);
            if (each.spans != null) { dot(camera, each.stop.x, each.stop.z, width * (over ? 1.2 : 0.9), 0x303030); dot(camera, each.stop.x, each.stop.z, width * (over ? 0.85 : 0.6), over ? 0xE60012 : 0xFFFFFF); }
            else if (!each.stop.via) { if (over || each.stop == picked && stationMode()) { dot(camera, each.stop.x, each.stop.z, width * 1.2, 0x303030); dot(camera, each.stop.x, each.stop.z, width * 0.85, 0xE60012); } }
            else if (mode == Mode.TRACK || !editing.stops.contains(each.stop)) { dot(camera, each.stop.x, each.stop.z, size * 2.8, 0x303030); dot(camera, each.stop.x, each.stop.z, size * 1.8, over ? 0xE60012 : 0xFFFFFF); }
            else square(camera, each.stop.x, each.stop.z, size, over ? 0xE60012 : 0xFFFFFF);
        }
    }
    /** 対の線路と路線の線を結ぶ、はしごの横木の間隔(ブロック)です。 */
    private static final double RUNG = 48;
    /** 加えた線路を描き、複線の対の線路は路線の線と横木で結んで、2本が対だと分かるようにします。点を置いている線路は赤で示します。 */
    static void drawTracks(double[] camera, double width, int text, double reachX, double reachZ) {
        int current = track() == null ? -1 : editing.tracks().indexOf(track());
        for (RouteLayout.Line line : editedLines()) for (RouteLayout.Track track : line.tracks) {
            double[] points = screen(track.points, camera);
            int rgb = track.part == current ? 0xE60012 : 0x303030;
            if (track.lane == Route.Lane.DOUBLE) rungs(line, track.points, camera, text, rgb, reachX, reachZ);
            RoutePainter.stroke(points, RoutePainter.straighten(points, points.length / 2), text * 1.5, rgb, reachX, reachZ);
        }
    }
    private static double[] screen(double[] world, double[] camera) {
        double[] result = new double[world.length];
        for (int i = 0; i < result.length; i += 2) { result[i] = (world[i] - camera[0]) * camera[2]; result[i + 1] = (world[i + 1] - camera[1]) * camera[2]; }
        return result;
    }
    /** 対の線路から路線の線へ、一定の間隔で細い横木を引きます。 */
    private static void rungs(RouteLayout.Line line, double[] track, double[] camera, int text, int rgb, double reachX, double reachZ) {
        double passed = RUNG / 2;
        for (int i = 2; i < track.length; i += 2) {
            double length = RouteLayout.length(track[i] - track[i - 2], track[i + 1] - track[i - 1]);
            passed += length;
            if (passed < RUNG) continue;
            passed = 0;
            double best = 40, bx = 0, bz = 0;
            for (int k = 0; k < line.x.length; k++) {
                double distance = RouteLayout.length(line.x[k] - track[i], line.z[k] - track[i + 1]);
                if (distance < best) { best = distance; bx = line.x[k]; bz = line.z[k]; }
            }
            if (best >= 40) continue;
            double[] points = screen(new double[] {track[i], track[i + 1], bx, bz}, camera);
            RoutePainter.stroke(points, 2, text * 0.8, rgb, reachX, reachZ);
        }
    }
    /** 広い範囲を見ていて駅の印が線を埋めてしまうときは、乗り換えと終点の駅だけを描きます。 */
    private static boolean crowded(RouteLayout.Station station, double scale, double width) { return station.routes < 2 && !station.terminal && 1200 * scale < width * 2.5; }
    static double radius(RouteLayout.Station station, double scale, double width) {
        double far = RoutePainter.far(scale);
        return width * (station.routes > 1 || station.terminal ? 0.95 - 0.2 * far : 0.7) + 0.5 * (1 - far);
    }

    private static void drawNames(FontRenderer font, RouteLayout current, double[] camera, double width, int text, double reachX, double reachZ, boolean unbuilt, RailMapOptions.Tone tone) {
        double bucket = bucket(camera[2]);
        RailMapSettings settings = XaeroRails.settings();
        if (settings.shown(RailMapSettings.Text.STATIONS)) {
            double size = textSize(text, settings.size(RailMapSettings.Text.STATIONS));
            String key = shownKey + "/" + size;
            if (widthsLayout != layoutNumber) {
                // 前後の段階を別のスレッドで計算できるよう、駅名の幅を先に測ります。
                Map<String, Integer> measured = new HashMap<String, Integer>();
                for (RouteLayout.Station station : current.stations) measured.computeIfAbsent(station.stop.name, font::getStringWidth);
                widths = measured; widthsLayout = layoutNumber;
            }
            if (nameJob != null && nameJob.isDone()) { Names next = result(nameJob); nameJob = null; if (next != null) nameCache.put(next.key, next); }
            Names exact = nameCache.get(key);
            if (exact != null) names = exact;
            if (nameJob == null) {
                if (exact == null) nameJob = names(key, current, shown, bucket, width, text, size, font.FONT_HEIGHT, unbuilt);
                else for (int step : new int[] {-1, 1}) {
                    // 次に使いそうな、1段階縮小した配置と1段階拡大した配置を先に用意します。
                    double near = bucket(camera[2], step), nearWidth = lineWidth(settings, text, near);
                    if (RouteLayout.level(nearWidth / near) != level) continue;
                    String nearKey = layoutNumber + "/" + near + "/" + nearWidth + "/" + text + "/" + unbuilt;
                    if (nameCache.containsKey(nearKey + "/" + size)) continue;
                    nameJob = names(nearKey + "/" + size, current, null, near, nearWidth, text, size, font.FONT_HEIGHT, unbuilt);
                    break;
                }
            }
            // 計算を待つ間は前の段階の配置を使い、今の拡大率では出さない名前と、重なる名前を外します。
            boolean stale = names != null && !names.key.equals(key);
            List<double[]> drawn = stale ? new ArrayList<double[]>() : null;
            if (names != null) for (Name name : names.names) {
                if (!name.label.visible || !close(name.station, camera, width, reachX + name.label.width, reachZ)) continue;
                if (stale && !named(name.station.routes, name.station.terminal, bucket, name.size)) continue;
                RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], camera[2], width);
                double x = name.left(mark), y = name.top(mark);
                if (x > reachX || y > reachZ || x + name.label.width < -reachX || y + name.label.height < -reachZ) continue;
                if (stale && overlaps(drawn, x, y, name.label.width, name.label.height)) continue;
                if (name.label.leader) {
                    double edgeX = Math.max(x, Math.min(x + name.label.width, mark.x())), edgeY = Math.max(y, Math.min(y + name.label.height, mark.z()));
                    RoutePainter.color(tone == RailMapOptions.Tone.LIGHT ? 0x808080 : 0xA0A8B0, 0.7F);
                    GL11.glBegin(GL11.GL_LINES); GL11.glVertex2d(mark.x(), mark.z()); GL11.glVertex2d(edgeX, edgeY); GL11.glEnd();
                }
                RoutePainter.opacity = mine(name.station) ? 1 : DIM;
                text(font, name.text, x + name.size, y + name.size, name.size, tone.text, tone.edge);
            }
            RoutePainter.opacity = 1;
        }
        if (settings.shown(RailMapSettings.Text.ROUTES)) drawRouteNames(font, current, camera, width, text, textSize(text, settings.size(RailMapSettings.Text.ROUTES)), reachX, reachZ, unbuilt, tone, settings.shown(RailMapSettings.Text.STATIONS));
    }
    private static void drawRouteNames(FontRenderer font, RouteLayout current, double[] camera, double width, int text, double size, double reachX, double reachZ, boolean unbuilt, RailMapOptions.Tone tone, boolean stations) {
        if (labelJob != null && labelJob.isDone()) { List<RouteLabels.Label> next = result(labelJob); labelJob = null; if (next != null) { labels = next; labelLayout = current; } }
        double height = Math.round((font.FONT_HEIGHT + 3) * size);
        String key = layoutNumber + "/" + camera[0] + "/" + camera[1] + "/" + camera[2] + "/" + width + "/" + size + "/" + reachX + "/" + reachZ + "/" + unbuilt + "/" + (stations && names != null ? names.key : "") + "/" + waypointMarks.size() + "/" + waypointsVersion;
        if (labelJob == null && !key.equals(labelKey)) {
            labelKey = key;
            RouteLabels.View view = new RouteLabels.View(camera[0], camera[1], camera[2], width, reachX, reachZ, unbuilt);
            block(view, shown, stations && names != null ? names : null);
            for (RouteWaypoints.Mark mark : waypointMarks) {
                view.blocked.add(new double[] {mark.x - mark.radius, mark.y - mark.radius, mark.x + mark.radius, mark.y + mark.radius});
                if (mark.named) view.blocked.add(new double[] {mark.left, mark.top, mark.left + mark.width, mark.top + mark.height});
            }
            List<RouteLabels.Name> wanted = new ArrayList<RouteLabels.Name>();
            for (RouteLayout.Line line : current.lines) for (RouteLayout.Caption caption : line.captions) {
                double badge = RouteBadge.symbol(line.route).isEmpty() ? 0 : height, name = caption.name.isEmpty() ? 0 : (font.getStringWidth(caption.name) + 2) * size;
                if (badge + name > 0) wanted.add(new RouteLabels.Name(line, caption, badge + name));
            }
            List<RouteLabels.Label> previous = labels;
            labelJob = LABELER.submit(() -> RouteLabels.place(view, current, wanted, height, width / 2 + text * 2, previous));
        }
        for (RouteLabels.Label label : labels) {
            RouteLayout.Line line = label.line;
            // 線を並べ直した直後は、新しい線の同じ点に付けて描きます。
            if (labelLayout != current) { line = null; for (RouteLayout.Line each : current.lines) if (each.route.source == label.line.route.source && each.part == label.line.part && label.point < each.x.length) line = each; }
            if (line == null) continue;
            double x = Math.round((line.x[label.point] - camera[0]) * camera[2] + line.ox[label.point] * width + label.dx), y = Math.round((line.z[label.point] - camera[1]) * camera[2] + line.oz[label.point] * width + label.dy);
            if (x > reachX || y > reachZ || x + label.width < -reachX || y + height < -reachZ) continue;
            RoutePainter.opacity = editingRoute() && line.route.source != editing ? DIM : 1;
            String symbol = RouteBadge.symbol(line.route);
            if (!symbol.isEmpty()) { RouteBadge.draw(symbol, RouteBadge.style(line.route), x, y, height, (int) height); RoutePainter.begin(); }
            if (!label.name.caption.name.isEmpty()) text(font, label.name.caption.name, x + (symbol.isEmpty() ? 0 : height) + size * 1.5, y + size * 2, size, tone.readable(line.route.rgb()), tone.edge);
        }
        RoutePainter.opacity = 1;
    }
    private static boolean overlaps(List<double[]> drawn, double x, double y, double width, double height) {
        for (double[] each : drawn) if (x < each[2] && each[0] < x + width && y < each[3] && each[1] < y + height) return true;
        drawn.add(new double[] {x, y, x + width, y + height});
        return false;
    }
    /** 駅名の配置を別のスレッドで計算します。shownがnullなら、印を描く駅もそこで選びます。 */
    private static Future<Names> names(String key, RouteLayout current, Set<RouteLayout.Station> shown, double bucket, double width, int text, double size, int height, boolean unbuilt) {
        Map<String, Integer> measured = widths;
        String stationsKey = key.substring(0, key.lastIndexOf('/'));
        return NAMER.submit(() -> {
            Set<RouteLayout.Station> stations = shown;
            if (stations == null) { stations = stations(current, bucket, width, unbuilt); shownCache.put(stationsKey, stations); }
            Names next = collect(name -> measured.getOrDefault(name, name.length() * 8), height, stations, bucket, width, text, size);
            next.key = key;
            arrange(next, current, bucket, width, unbuilt);
            return next;
        });
    }
    /** 路線名を、駅の印と駅名の上に置かないようにします。 */
    static void block(RouteLabels.View view, Collection<RouteLayout.Station> stations, Names names) {
        block(view.blocked, stations, names, new double[] {view.cameraX, view.cameraZ, view.scale}, view.width, view.reachX, view.reachZ);
    }
    /** 駅の印と駅名が占める範囲を加えます。 */
    private static void block(List<double[]> blocked, Collection<RouteLayout.Station> stations, Names names, double[] camera, double width, double reachX, double reachZ) {
        for (RouteLayout.Station station : stations) if (close(station, camera, width, reachX, reachZ)) {
            double radius = radius(station, camera[2], width);
            for (double[] each : RoutePainter.mark(station, camera[0], camera[1], camera[2], width).platforms)
                // 斜めの長い印の周りまで避けないよう、短く区切ります。
                for (int i = 0, count = (int) Math.max(1, Math.min(64, Math.ceil(RouteLayout.length(each[2] - each[0], each[3] - each[1]) / (radius * 3 + 1)))); i < count; i++) {
                    double x0 = each[0] + (each[2] - each[0]) * i / count, z0 = each[1] + (each[3] - each[1]) * i / count, x1 = each[0] + (each[2] - each[0]) * (i + 1) / count, z1 = each[1] + (each[3] - each[1]) * (i + 1) / count;
                    blocked.add(new double[] {Math.min(x0, x1) - radius, Math.min(z0, z1) - radius, Math.max(x0, x1) + radius, Math.max(z0, z1) + radius});
                }
        }
        if (names != null) for (Name name : names.names) if (name.label.visible && close(name.station, camera, width, reachX + name.label.width, reachZ)) {
            RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], camera[2], width);
            double x = name.left(mark), y = name.top(mark);
            blocked.add(new double[] {x, y, x + name.label.width, y + name.label.height});
        }
    }
    /** 線や地形の上でも読めるよう、設定した背景の色で縁取ります。 */
    static void text(FontRenderer font, String value, double x, double y, double size, int color, int edge) {
        GlyphPages.use(value);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glPushMatrix();
        GL11.glTranslated(Math.round(x), Math.round(y), 0); GL11.glScaled(size, size, 1);
        // 半透明の文字は、縁取りを重ねると濃くなるため、文字だけを描きます。
        if (RoutePainter.opacity < 1) color = Math.round(RoutePainter.opacity * 255) << 24 | color & 0xFFFFFF;
        else for (int side = 0; side < 8; side++) {
            float dx = side < 3 ? -1 : side < 5 ? 0 : 1, dy = side == 0 || side == 3 || side == 5 ? -1 : side == 1 || side == 6 ? 0 : 1;
            GL11.glPushMatrix(); GL11.glTranslatef(dx * 0.75F, dy * 0.75F, 0); font.drawString(value, 0, 0, edge); GL11.glPopMatrix();
        }
        font.drawString(value, 0, 0, color);
        GL11.glPopMatrix();
        RoutePainter.begin();
    }
    /** 文字の点が崩れにくいよう、0.5ピクセル刻みにします。 */
    static double textSize(int text, int percent) { return Math.max(0.5, Math.round(text * percent / 50.0) / 2.0); }
    /** 文字の幅はクライアントスレッドで測ります。 */
    static Names collect(ToIntFunction<String> font, int height, Collection<RouteLayout.Station> stations, double scale, double width, int text, double size) {
        Names result = new Names();
        for (RouteLayout.Station station : stations) {
            if (station.stop.name.isEmpty() || !named(station.routes, station.terminal, scale, size)) continue;
            RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, scale, width);
            double gap = radius(station, scale, width) + text;
            LabelLayout.Label label = new LabelLayout.Label(mark.x(), mark.z(), (font.applyAsInt(station.stop.name) + 2) * size, (height + 1) * size, gap, station.priority());
            label.halfX = mark.halfX(); label.halfY = mark.halfY();
            thin(label, station.routes, scale, size);
            result.names.add(new Name(station, size, label));
        }
        return result;
    }
    /**
     * 標準的な駅間(1200ブロック)が文字の大きさの何倍かで、名前を出す駅を段階的に絞ります。
     * 途中の駅、終点、2路線の駅、3路線以上の駅の順に隠し、最後は5路線以上の駅だけを残します。
     */
    static boolean named(int routes, boolean terminal, double scale, double size) {
        double spacing = 1200 * scale / size;
        return spacing >= (routes >= 5 ? 0 : routes >= 3 ? 5 : routes == 2 ? 12 : terminal ? 20 : 28);
    }
    /**
     * 縮小するほど名前の間を空け、乗り入れる路線の少ない駅から段階的に隠します。
     * 引き出し線は、十分に拡大しているときの乗り換え駅だけに使います。
     */
    static void thin(LabelLayout.Label label, int routes, double scale, double size) {
        // 標準的な駅間(1200ブロック)が、3文字の駅名2つ分より狭くなった度合いです。
        double far = Math.max(0, Math.min(5, Math.log(60 * size / (1200 * scale)) / Math.log(2)));
        double rank = routes > 3 ? 0.5 : routes > 1 ? 0.8 : 1.2;
        label.padX = (2 + 9 * far * rank) * size; label.padY = (1 + 5 * far * rank) * size;
        label.overMarks = far > 0.5;
        label.distances = far > 0 ? 1 : routes > 1 ? 3 : 2;
    }
    /** 地図の上の位置にある駅です。印か、表示している駅名の上でなければnullを返します。座標は画面のピクセルです。 */
    static RouteLayout.Station station(GuiMap map, int mouseX, int mouseY) {
        if (layout == null) return null;
        Minecraft mc = Minecraft.getMinecraft();
        RailMapSettings settings = XaeroRails.settings();
        double[] camera = camera(map);
        int text = textScale(mc);
        double x = mouseX - mc.displayWidth / 2, y = mouseY - mc.displayHeight / 2, width = lineWidth(settings, text, camera[2]), best = Double.MAX_VALUE;
        RouteLayout.Station result = null;
        // 毎フレーム調べるため、カーソルから遠い駅は印を計算せずに除きます。
        double[] cursor = {camera[0] + x / camera[2], camera[1] + y / camera[2], camera[2]};
        for (RouteLayout.Station station : shown) {
            if (!close(station, cursor, width, 0, 0)) continue;
            double distance = RoutePainter.mark(station, camera[0], camera[1], camera[2], width).distance(x, y);
            if (distance <= radius(station, camera[2], width) + text * 3 && distance < best) { best = distance; result = station; }
        }
        if (result != null || names == null || !settings.shown(RailMapSettings.Text.STATIONS)) return result;
        for (Name name : names.names) if (name.label.visible && close(name.station, cursor, width, Math.abs(name.label.dx) + name.label.width, Math.abs(name.label.dy) + name.label.height)) {
            RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], camera[2], width);
            double left = name.left(mark), top = name.top(mark);
            if (x >= left && x < left + name.label.width && y >= top && y < top + name.label.height) return name.station;
        }
        return null;
    }
    static void arrange(Names target, RouteLayout current, double scale, double width, boolean unbuilt) {
        List<LabelLayout.Label> labels = new ArrayList<LabelLayout.Label>();
        for (Name name : target.names) labels.add(name.label);
        LabelLayout placement = new LabelLayout(labels);
        for (RouteLayout.Line line : current.lines) for (int i = 1; i < line.x.length; i++) if (unbuilt || line.built[i - 1])
            placement.addLine(line.x[i - 1] * scale + line.ox[i - 1] * width, line.z[i - 1] * scale + line.oz[i - 1] * width,
                line.x[i] * scale + line.ox[i] * width, line.z[i] * scale + line.oz[i] * width);
        placement.place(labels);
    }
}
