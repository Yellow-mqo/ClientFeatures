package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** 全画面地図の路線図です。通り道の計算と駅名の配置は別のスレッドで行い、終わるまでは前の結果を描きます。 */
final class RouteMap {
    private RouteMap() { }
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "Xaero Route Map");
        worker.setDaemon(true); worker.setPriority(Thread.MIN_PRIORITY);
        return worker;
    });
    private static final long RAIL_UPDATE_NANOS = 5000000000L;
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
    static final int RAIL_COLOR = 0xA9ADB0;
    private static RouteLayout.Station hovered;
    static Future<Built> job;
    private static Future<Arranged> arrangeJob;
    /** 路線ごとの線と、それを並べた結果です。一度並べた段階は使い回します。 */
    private static List<RouteLayout.Line> prepared;
    private static final List<Arranged> arranged = new ArrayList<Arranged>();
    static int level = RouteLayout.level(12);
    static RouteLayout layout;
    static Set<RouteLayout.Station> shown = Collections.emptySet();
    static String shownKey = "";
    private static RouteBook book;
    private static RailStore store;
    static int bookVersion = -1, storeVersion = -1, settingsVersion = -1, layoutNumber;
    private static long lastRails;
    static RouteFinder finder;
    static RouteCoverage coverage;
    /** 実在の路線の位置を計算するかどうかと、計算し終えたかどうかです。 */
    static boolean catalogWanted, surveyed;
    private static long retryAt;
    /** 直前の計算にかかった時間です。重いときは、線路の記録に合わせて計算し直す間隔を広げます。 */
    private static volatile long workNanos;
    /** 線路の記録です。まだ計算していなければnullです。 */
    static RouteFinder finder() { return finder; }
    /** 実在の路線を選ぶ画面を開いている間、毎tick呼び出します。 */
    static void survey() { catalogWanted = true; update(); }
    /** 計算中でないかどうかです。 */
    static boolean surveyed() { return surveyed && job == null; }
    static RouteCoverage coverage() { return coverage; }
    static <T> T result(Future<T> future) {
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
        return RouteEditor.active() || value == RailMapSettings.Unbuilt.DASHED ? RailMapSettings.Unbuilt.SOLID : value;
    }
    /** 並べ方の番号は、どの描く先でも重ならないように付けます。 */
    private static int layouts;
    private static void show(RouteLayout next) { if (layout != next) { layout = next; layoutNumber = ++layouts; } }
    /**
     * 全画面地図・Xaeroのミニマップ・JourneyMapの画像の、描く先ごとの並べ方と名前の配置です。
     * 計算の結果は共有しますが、範囲や拡大率で変わる配置まで共有すると、交互に描くたびに互いの名前を置き換えてちらつきます。
     */
    static final class Scene {
        private RouteBook book;
        private RailStore store;
        private int level, number;
        private RouteLayout layout;
        private Set<RouteLayout.Station> shown;
        private String shownKey;
        private StationNames.State names;
        private void save() { book = RouteMap.book; store = RouteMap.store; level = RouteMap.level; number = layoutNumber; layout = RouteMap.layout; shown = RouteMap.shown; shownKey = RouteMap.shownKey; names = StationNames.save(); }
        /** ワールドを移った後は、前の配置を使いません。 */
        private void load() {
            boolean same = names != null && book == RouteMap.book && store == RouteMap.store;
            RouteMap.level = same ? level : RouteLayout.level(12); layoutNumber = same ? number : ++layouts; RouteMap.layout = same ? layout : null;
            RouteMap.shown = same ? shown : Collections.<RouteLayout.Station>emptySet(); RouteMap.shownKey = same ? shownKey : "";
            StationNames.load(same ? names : new StationNames.State());
        }
        /** この描く先の配置に切り替えて描き、終わったら元の配置に戻します。 */
        void draw(MapView view) {
            Scene outer = new Scene();
            outer.save(); load();
            try { RouteMap.draw(view); } finally { save(); outer.load(); }
        }
    }
    /** 編集している路線です。線路と見比べ、線の上に点を置けるよう、ほかの路線と並べずに実際の位置へ描きます。 */
    private static Route alone() { return RouteEditor.editingRoute() ? RouteEditor.editing : null; }
    /** 拡大率や編集の状態に合う並べ方へ切り替えます。計算が終わるまでは前の並べ方で描きます。 */
    private static void arrangeForZoom() {
        if (arrangeJob != null && arrangeJob.isDone()) { Arranged next = result(arrangeJob); arrangeJob = null; if (next != null) { arranged.removeIf(value -> value.alone != next.alone); while (arranged.size() >= 6) arranged.remove(0); arranged.add(next); } }
        if (prepared == null) return;
        Route alone = alone();
        RailMapSettings.Unbuilt style = style();
        for (Arranged each : arranged) if (each.level == level && each.alone == alone && each.style == style) { arranged.remove(each); arranged.add(each); show(each.layout); return; }
        if (arrangeJob != null) return;
        List<RouteLayout.Line> lines = prepared;
        int wanted = level;
        arrangeJob = WORKER.submit(() -> Arranged.of(lines, wanted, alone, style));
    }
    private static void update() {
        RouteBook currentBook = XaeroRails.routes;
        RailStore currentStore = XaeroRails.store;
        if (currentBook != book || currentStore != store) {
            book = currentBook; store = currentStore; bookVersion = storeVersion = -1; layout = null; StationNames.names = null; StationNames.labels = Collections.emptyList(); StationNames.labelJob = null; shownKey = StationNames.labelKey = ""; shown = Collections.emptySet(); finder = null; coverage = null; surveyed = false; job = null; StationNames.nameJob = null; arrangeJob = null; prepared = null; arranged.clear(); StationNames.nameCache.clear(); StationNames.shownCache.clear(); StationNames.widthsLayout = -1;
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
        final List<RailLine> lines = rails ? RailLines.visible() : null;
        final List<Route> routes = book.visibleCopies();
        if (RouteEditor.editingRoute()) for (Route route : routes) route.apart = route.source == RouteEditor.editing;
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
    /** 地図を描いた後、ウェイポイントの前に描きます。原点は画面の中心、単位は画面のピクセルです。 */
    static void draw(MapView map) {
        RailMapSettings settings = XaeroRails.settings();
        Minecraft mc = Minecraft.getMinecraft();
        double[] real = map.camera(), camera = map.mini() ? real : MapCamera.steady(real, steadyScale);
        if (!map.mini()) steadyScale = real[2];
        int text = map.text();
        double width = lineWidth(settings, text, camera[2]);
        level = RouteLayout.level(width / camera[2]);
        update();
        hovered = null; hoveredWaypoint = null; waypointMarks = Collections.emptyList();
        RouteLayout current = layout;
        double reachX = map.width() / 2.0, reachZ = map.height() / 2.0;
        boolean editing = RouteEditor.active(), unbuilt = unbuilt(), dashed = settings.unbuilt() != RailMapSettings.Unbuilt.SOLID;
        boolean terrain = settings.shown(RailMapSettings.Layer.TERRAIN), rails = settings.shown(RailMapSettings.Layer.RAILS);
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glScaled(1 / camera[2], 1 / camera[2], 1);
            GlyphPages.check(mc.getTextureManager());
            RoutePainter.layered = map.mini(); StationNames.solid = map.solid(); StationNames.fixed = map.mini(); RoutePainter.turn = map.turn(); StationNames.scale = map.names();
            RoutePainter.begin();
            if (!terrain && !map.mini()) RoutePainter.box(-reachX - 1, -reachZ - 1, reachX * 2 + 2, reachZ * 2 + 2, settings.theme().map, 1);
            // 登録の目印になるよう、登録中と、まだ路線がないときは、隠している線路も細く描きます。
            // 地形と線路の両方を表示しているときは、地形と一緒に描き終えています。
            if (!map.mini() && (terrain ? !rails && editing : rails || editing || current == null || current.lines.isEmpty())) {
                int originX = (int) Math.floor(real[0]), originZ = (int) Math.floor(real[1]);
                GL11.glPushMatrix();
                GL11.glScaled(camera[2], camera[2], 1); GL11.glTranslated(originX - real[0], originZ - real[1], 0);
                RailPainter.ribbons(RailLines.visible(), originX, originZ, camera[2], mc.displayWidth, mc.displayHeight, rails ? settings.width() : text, terrain ? RailPainter.COLOR : RAIL_COLOR);
                GL11.glPopMatrix();
            }
            double nameSize = StationNames.textSize(text, settings.size(RailMapSettings.Text.STATIONS)), waypointRadius = width * 0.8 + text;
            boolean waypoints = settings.shown(RailMapSettings.Layer.WAYPOINTS) && !RouteEditor.choosingStation() && map.marksWaypoints();
            if (waypoints) {
                List<double[]> blocked = new ArrayList<double[]>();
                if (current != null) StationNames.block(blocked, shown, settings.shown(RailMapSettings.Text.STATIONS) ? StationNames.names : null, camera, width, reachX, reachZ);
                waypointMarks = RouteWaypoints.place(independent(map), camera, waypointRadius, text, nameSize, mc.fontRenderer.FONT_HEIGHT, mc.fontRenderer::getStringWidth, reachX, reachZ, blocked);
            }
            if (current == null) { drawWaypoints(mc.fontRenderer, map, text, camera, nameSize, settings.theme()); return; }
            drawLines(current, camera, width, reachX, reachZ, unbuilt, dashed);
            showStations(current, camera[2], width, text, unbuilt);
            // 右クリックと同じ判定を使い、メニューが開く駅だけを目立たせます。
            if (!editing && map.reachable()) hovered = station(map, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
            for (RouteLayout.Station station : shown) {
                if (!close(station, camera, width, reachX, reachZ)) continue;
                RoutePainter.Mark mark = RoutePainter.mark(station, camera[0], camera[1], camera[2], width);
                RoutePainter.opacity = mine(station) ? 1 : DIM;
                if (mark.visible(reachX + width * 2, reachZ + width * 2)) RoutePainter.station(mark, radius(station, camera[2], width), edge(text, camera[2]));
            }
            RoutePainter.opacity = 1;
            StationNames.drawNames(mc.fontRenderer, current, camera, width, text, reachX, reachZ, unbuilt, settings.theme());
            drawWaypoints(mc.fontRenderer, map, text, camera, nameSize, settings.theme());
            if (editing) RouteEditPainter.drawEditing(camera, RouteEditPoints.pointer(map, camera), width, text, reachX, reachZ);
            else if (hovered != null) highlight(mc.fontRenderer, hovered, settings.shown(RailMapSettings.Text.STATIONS) ? StationNames.names : null, camera, width, text, StationNames.textSize(text, settings.size(RailMapSettings.Text.STATIONS)), settings.theme());
        } finally { RoutePainter.opacity = 1; RoutePainter.layered = false; StationNames.solid = false; StationNames.fixed = false; RoutePainter.turn = 0; StationNames.scale = 1; RoutePainter.end(); GL11.glPopMatrix(); GL11.glPopAttrib(); }
    }
    /** 描く内容が変わると変わる値です。計算は別のスレッドで進むため、画像に写したものを作り直すかどうかの判断に使います。 */
    static String stamp(Scene scene) { return scene.names == null ? "" : scene.number + "/" + scene.shownKey + "/" + System.identityHashCode(scene.names.names) + "/" + System.identityHashCode(scene.names.labels); }
    /** その描く先の並べ方と名前の配置が、最後に描いた範囲に合うものに揃ったかどうかです。 */
    static boolean settled(Scene scene) { return job == null && arrangeJob == null && scene.layout != null && scene.names.settled(); }
    /** 編集中の路線以外の濃さと、編集中の路線のうち選んでいない線路の濃さです。 */
    static final float DIM = 0.28F, UNCHOSEN = 0.5F;
    /** 路線の線を描きます。編集中は、ほかの路線を薄い半透明にし、選んだ線路だけをはっきり描きます。 */
    static void drawLines(RouteLayout current, double[] camera, double width, double reachX, double reachZ, boolean unbuilt, boolean dashed) {
        boolean edited = RouteEditor.editing != null && RouteEditor.editingRoute();
        for (int pass = edited ? 0 : 1; pass < 2; pass++) for (RouteLayout.Line line : current.lines) {
            if (edited && (line.route.source == RouteEditor.editing) != (pass == 1)) continue;
            RoutePainter.opacity = !edited ? 1 : pass == 0 ? DIM : RouteEditor.stationMode() || !RouteEditor.focus.chosen() ? 1 : UNCHOSEN;
            RoutePainter.line(line, camera[0], camera[1], camera[2], width, reachX, reachZ, unbuilt, dashed);
        }
        RoutePainter.opacity = 1;
        if (edited && !RouteEditor.stationMode() && RouteEditor.focus.chosen()) for (RouteLayout.Line line : RouteEditor.editedLines()) {
            // 上下線分離の区間を選んでいるときは、その区間に加えた線路も一緒に示します。
            int[] range = RouteEditor.focus.track == RouteEditor.Focus.WHOLE && line.span == RouteEditor.focus.span && line.span >= 0 ? new int[] {0, line.x.length - 1} : RouteEditPoints.range(line, false);
            if (range == null) continue;
            double from = line.drawFrom, to = line.drawTo;
            line.drawFrom = Math.max(from, range[0]); line.drawTo = Math.min(to, range[1]);
            if (line.drawFrom < line.drawTo) RoutePainter.line(line, camera[0], camera[1], camera[2], width, reachX, reachZ, unbuilt, dashed);
            line.drawFrom = from; line.drawTo = to;
        }
    }
    /** 編集中の路線の駅かどうかです。編集していなければ、いつもtrueです。 */
    static boolean mine(RouteLayout.Station station) {
        if (!RouteEditor.editingRoute()) return true;
        for (RouteLayout.Line line : station.lines) if (line.route.source == RouteEditor.editing) return true;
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
        return RouteWaypoints.at(waypointMarks, mouseX - mc.displayWidth / 2, mouseY - mc.displayHeight / 2, MapCamera.textScale(mc) * 3, station);
    }
    private static RouteWaypoints.Mark hoveredWaypoint;
    static List<RouteWaypoints.Mark> waypointMarks = Collections.emptyList();
    private static List<RouteWaypoints.Point> waypoints = Collections.emptyList();
    private static long waypointsRead;
    /** 控えを読んだ地図の種類です。別の地図のウェイポイントを混ぜません。 */
    private static Class<?> waypointsFrom;
    static int waypointsVersion;
    /** 駅と重ならないウェイポイントです。編集や路線の表示の変更は、0.5秒以内に反映します。 */
    static List<RouteWaypoints.Point> independent(MapView map) {
        long now = System.nanoTime();
        if (waypointsRead != 0 && waypointsFrom == map.getClass() && now - waypointsRead < 500_000_000L) return waypoints;
        waypointsRead = now; waypointsFrom = map.getClass();
        List<RouteWaypoints.Point> found = new ArrayList<RouteWaypoints.Point>();
        for (RouteWaypoints.Point each : map.waypoints()) if (each.shown) found.add(each);
        List<RouteWaypoints.Point> next = RouteWaypoints.independent(found, XaeroRails.routes == null ? Collections.<Route>emptyList() : XaeroRails.routes.visibleCopies());
        // 位置か名前が変わったときだけ、路線名の配置を計算し直します。
        boolean same = next.size() == waypoints.size();
        for (int i = 0; same && i < next.size(); i++) same = next.get(i).name.equals(waypoints.get(i).name) && next.get(i).x == waypoints.get(i).x && next.get(i).z == waypoints.get(i).z;
        if (!same) waypointsVersion++;
        return waypoints = next;
    }
    private static void drawWaypoints(FontRenderer font, MapView map, int text, double[] camera, double size, RailMapOptions.Tone tone) {
        if (waypointMarks.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!RouteEditor.active() && map.reachable()) hoveredWaypoint = waypoint(Mouse.getX(), mc.displayHeight - Mouse.getY() - 1, hovered != null);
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
        StationNames.text(font, mark.point.name, x, y, size, tone.text, tone.edge);
        if (!over) return;
        RoutePainter.box(x - size / 2, line - size / 2, wide + size, size * 2, tone.edge, 1);
        RoutePainter.box(x, line, wide, size, tone.text, 1);
    }
    /** 駅の印を少し大きくし、駅名に下線を引きます。駅名を出していない駅では、印の横に駅名も出します。 */
    static void highlight(FontRenderer font, RouteLayout.Station station, StationNames.Names names, double[] camera, double width, int text, double size, RailMapOptions.Tone tone) {
        RoutePainter.Mark mark = RoutePainter.mark(station, camera[0], camera[1], camera[2], width);
        double radius = radius(station, camera[2], width), x = mark.x() + radius + mark.halfX() + text * 3, y = mark.z() - (font.FONT_HEIGHT + 1) * size / 2;
        boolean named = false;
        if (names != null) for (StationNames.Name name : names.names) if (name.station == station && name.label.visible) { x = name.left(mark); y = name.top(mark); named = true; }
        RoutePainter.station(mark, radius + text, edge(text, camera[2]));
        if (station.stop.name.isEmpty()) return;
        x = Math.round(x + size); y = Math.round(y + size);
        double wide = font.getStringWidth(station.stop.name) * size, line = y + font.FONT_HEIGHT * size;
        if (!named) {
            // 場所を空けずに出す駅名なので、線に紛れないよう薄い地を敷きます。
            RoutePainter.box(x - size * 2, y - size * 2, wide + size * 4, font.FONT_HEIGHT * size + size * 4, tone.edge, 0.85F);
            StationNames.text(font, station.stop.name, x, y, size, tone.text, tone.edge);
        }
        RoutePainter.box(x - size / 2, line - size / 2, wide + size, size * 2, tone.edge, 1);
        RoutePainter.box(x, line, wide, size, tone.text, 1);
    }
    static double lineWidth(RailMapSettings settings, int text, double scale) { return (settings.width() + 1) * text * (1 - 0.5 * RoutePainter.far(MapCamera.bucket(scale))); }
    static double edge(int text, double scale) { return Math.max(1, text * 0.8 * (1 - 0.4 * RoutePainter.far(MapCamera.bucket(scale)))); }
    /** 印を計算する前に、画面から遠い駅を除きます。 */
    static boolean close(RouteLayout.Station station, double[] camera, double width, double reachX, double reachZ) {
        double margin = RouteLayout.COMPLEX * 2 * camera[2] + width * 16;
        return Math.abs(station.x(0) - camera[0]) * camera[2] < reachX + margin && Math.abs(station.z(0) - camera[1]) * camera[2] < reachZ + margin;
    }
    private static void showStations(RouteLayout current, double scale, double width, int text, boolean unbuilt) {
        String key = layoutNumber + "/" + MapCamera.bucket(scale) + "/" + width + "/" + text + "/" + unbuilt;
        if (key.equals(shownKey)) return;
        Set<RouteLayout.Station> cached = StationNames.shownCache.get(key);
        shownKey = key; shown = cached != null ? cached : stations(current, MapCamera.bucket(scale), width, unbuilt);
        if (StationNames.shownCache.size() > 32) StationNames.shownCache.clear();
        StationNames.shownCache.put(key, shown);
    }
    /** 印が重なって線を隠さないよう、乗り入れる路線の多い駅から順に、間を空けて選びます。 */
    static Set<RouteLayout.Station> stations(RouteLayout current, double scale, double width, boolean unbuilt) {
        List<RouteLayout.Station> order = new ArrayList<RouteLayout.Station>();
        for (RouteLayout.Station station : current.stations) if ((unbuilt || station.built) && !StationNames.crowded(station, scale, width)) order.add(station);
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
    static double radius(RouteLayout.Station station, double scale, double width) {
        double far = RoutePainter.far(scale);
        return width * (station.routes > 1 || station.terminal ? 0.95 - 0.2 * far : 0.7) + 0.5 * (1 - far);
    }
    /** 地図の上の位置にある駅です。印か、表示している駅名の上でなければnullを返します。座標は画面のピクセルです。 */
    static RouteLayout.Station station(MapView map, int mouseX, int mouseY) {
        if (layout == null) return null;
        Minecraft mc = Minecraft.getMinecraft();
        RailMapSettings settings = XaeroRails.settings();
        double[] camera = map.camera();
        int text = MapCamera.textScale(mc);
        double x = mouseX - mc.displayWidth / 2, y = mouseY - mc.displayHeight / 2, width = lineWidth(settings, text, camera[2]), best = Double.MAX_VALUE;
        RouteLayout.Station result = null;
        // 毎フレーム調べるため、カーソルから遠い駅は印を計算せずに除きます。
        double[] cursor = {camera[0] + x / camera[2], camera[1] + y / camera[2], camera[2]};
        for (RouteLayout.Station station : shown) {
            if (!close(station, cursor, width, 0, 0)) continue;
            double distance = RoutePainter.mark(station, camera[0], camera[1], camera[2], width).distance(x, y);
            if (distance <= radius(station, camera[2], width) + text * 3 && distance < best) { best = distance; result = station; }
        }
        if (result != null || StationNames.names == null || !settings.shown(RailMapSettings.Text.STATIONS)) return result;
        for (StationNames.Name name : StationNames.names.names) if (name.label.visible && close(name.station, cursor, width, Math.abs(name.label.dx) + name.label.width, Math.abs(name.label.dy) + name.label.height)) {
            RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], camera[2], width);
            double left = name.left(mark), top = name.top(mark);
            if (x >= left && x < left + name.label.width && y >= top && y < top + name.label.height) return name.station;
        }
        return null;
    }
}
