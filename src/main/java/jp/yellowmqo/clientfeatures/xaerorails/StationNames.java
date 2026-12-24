package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.opengl.GL11;

/** 路線図の駅名と路線名です。配置を別のスレッドで計算し、縁取った文字を描きます。 */
final class StationNames {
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
    static Future<Names> nameJob;
    static Names names;
    /** 計算した駅名の配置です。縮小と拡大を繰り返しても、計算し直さずに切り替えます。 */
    static final Map<String, Names> nameCache = new LinkedHashMap<String, Names>(16, 0.75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Names> eldest) { return size() > 16; }
    };
    /** 前後の段階の、印を描く駅です。駅名と一緒に別のスレッドで選びます。 */
    static final Map<String, Set<RouteLayout.Station>> shownCache = new java.util.concurrent.ConcurrentHashMap<String, Set<RouteLayout.Station>>();
    /** 駅名の幅です。文字の幅はクライアントスレッドで測り、別のスレッドではこれを使います。 */
    private static Map<String, Integer> widths = Collections.emptyMap();
    static int widthsLayout = -1;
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
    static Future<List<RouteLabels.Label>> labelJob;
    static List<RouteLabels.Label> labels = Collections.emptyList();
    private static RouteLayout labelLayout;
    static String labelKey = "";
    /** 今の拡大率で計算した駅名の配置を使っているかどうかです。 */
    private static boolean exactNames;
    /** 描く先ごとに分けて持つ、名前の配置です。 */
    static final class State {
        Names names;
        List<RouteLabels.Label> labels = Collections.emptyList();
        private Future<List<RouteLabels.Label>> labelJob;
        private RouteLayout labelLayout;
        private String labelKey = "";
        private Map<String, Integer> widths = Collections.emptyMap();
        private int widthsLayout = -1;
        private boolean exactNames;
        boolean settled() { return exactNames && labelJob == null; }
    }
    static State save() {
        State state = new State();
        state.names = names; state.labels = labels; state.labelJob = labelJob; state.labelLayout = labelLayout; state.labelKey = labelKey; state.widths = widths; state.widthsLayout = widthsLayout; state.exactNames = exactNames;
        return state;
    }
    static void load(State state) {
        names = state.names; labels = state.labels; labelJob = state.labelJob; labelLayout = state.labelLayout; labelKey = state.labelKey; widths = state.widths; widthsLayout = state.widthsLayout; exactNames = state.exactNames;
    }
    /** 広い範囲を見ていて駅の印が線を埋めてしまうときは、乗り換えと終点の駅だけを描きます。 */
    static boolean crowded(RouteLayout.Station station, double scale, double width) { return station.routes < 2 && !station.terminal && 1200 * scale < width * 2.5; }
    static void drawNames(FontRenderer font, RouteLayout current, double[] camera, double width, int text, double reachX, double reachZ, boolean unbuilt, RailMapOptions.Tone tone) {
        double bucket = MapCamera.bucket(camera[2]);
        RailMapSettings settings = XaeroRails.settings();
        exactNames = !settings.shown(RailMapSettings.Text.STATIONS);
        if (settings.shown(RailMapSettings.Text.STATIONS)) {
            double size = textSize(text, settings.size(RailMapSettings.Text.STATIONS));
            String key = RouteMap.shownKey + "/" + size;
            if (widthsLayout != RouteMap.layoutNumber) {
                // 前後の段階を別のスレッドで計算できるよう、駅名の幅を先に測ります。
                Map<String, Integer> measured = new HashMap<String, Integer>();
                for (RouteLayout.Station station : current.stations) measured.computeIfAbsent(station.stop.name, font::getStringWidth);
                widths = measured; widthsLayout = RouteMap.layoutNumber;
            }
            if (nameJob != null && nameJob.isDone()) { Names next = RouteMap.result(nameJob); nameJob = null; if (next != null) nameCache.put(next.key, next); }
            Names exact = nameCache.get(key);
            if (exact != null) names = exact;
            exactNames = exact != null;
            if (nameJob == null) {
                if (exact == null) nameJob = names(key, current, RouteMap.shown, bucket, width, text, size, font.FONT_HEIGHT, unbuilt);
                else for (int step : new int[] {-1, 1}) {
                    // 次に使いそうな、1段階縮小した配置と1段階拡大した配置を先に用意します。
                    double near = MapCamera.bucket(camera[2], step), nearWidth = RouteMap.lineWidth(settings, text, near);
                    if (RouteLayout.level(nearWidth / near) != RouteMap.level) continue;
                    String nearKey = RouteMap.layoutNumber + "/" + near + "/" + nearWidth + "/" + text + "/" + unbuilt;
                    if (nameCache.containsKey(nearKey + "/" + size)) continue;
                    nameJob = names(nearKey + "/" + size, current, null, near, nearWidth, text, size, font.FONT_HEIGHT, unbuilt);
                    break;
                }
            }
            // 計算を待つ間は前の段階の配置を使い、今の拡大率では出さない名前と、重なる名前を外します。
            boolean stale = names != null && !names.key.equals(key);
            List<double[]> drawn = stale ? new ArrayList<double[]>() : null;
            if (names != null) for (Name name : names.names) {
                if (!name.label.visible || !RouteMap.close(name.station, camera, width, reachX + name.label.width, reachZ)) continue;
                if (stale && !named(name.station.routes, name.station.terminal, bucket, name.size)) continue;
                RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], camera[2], width);
                double x = name.left(mark), y = name.top(mark);
                if (x > reachX || y > reachZ || x + name.label.width < -reachX || y + name.label.height < -reachZ) continue;
                if (stale && overlaps(drawn, x, y, name.label.width, name.label.height)) continue;
                RoutePainter.upright(mark.x(), mark.z());
                if (name.label.leader) {
                    double edgeX = Math.max(x, Math.min(x + name.label.width, mark.x())), edgeY = Math.max(y, Math.min(y + name.label.height, mark.z()));
                    RoutePainter.color(tone == RailMapOptions.Tone.LIGHT ? 0x808080 : 0xA0A8B0, 0.7F);
                    GL11.glBegin(GL11.GL_LINES); GL11.glVertex2d(mark.x(), mark.z()); GL11.glVertex2d(edgeX, edgeY); GL11.glEnd();
                }
                RoutePainter.opacity = RouteMap.mine(name.station) ? 1 : RouteMap.DIM;
                text(font, name.text, x + name.size, y + name.size, name.size, tone.text, tone.edge);
                RoutePainter.level();
            }
            RoutePainter.opacity = 1;
        }
        if (settings.shown(RailMapSettings.Text.ROUTES)) drawRouteNames(font, current, camera, width, text, textSize(text, settings.size(RailMapSettings.Text.ROUTES)), reachX, reachZ, unbuilt, tone, settings.shown(RailMapSettings.Text.STATIONS));
    }
    private static void drawRouteNames(FontRenderer font, RouteLayout current, double[] camera, double width, int text, double size, double reachX, double reachZ, boolean unbuilt, RailMapOptions.Tone tone, boolean stations) {
        if (labelJob != null && labelJob.isDone()) { List<RouteLabels.Label> next = RouteMap.result(labelJob); labelJob = null; if (next != null) { labels = next; labelLayout = current; } }
        double height = Math.round((font.FONT_HEIGHT + 3) * size);
        // 固定するときは、区画をまたぐまで計算し直しません。名前は区画の中に収まるため、範囲にかかる区画だけで足ります。
        int left = tile(camera[0] * camera[2] - reachX), right = tile(camera[0] * camera[2] + reachX), up = tile(camera[1] * camera[2] - reachZ), down = tile(camera[1] * camera[2] + reachZ);
        String key = RouteMap.layoutNumber + "/" + (fixed ? left + "/" + right + "/" + up + "/" + down : camera[0] + "/" + camera[1]) + "/" + camera[2] + "/" + width + "/" + size + "/" + reachX + "/" + reachZ + "/" + unbuilt + "/" + (stations && names != null ? names.key : "") + "/" + RouteMap.waypointMarks.size() + "/" + RouteMap.waypointsVersion;
        if (labelJob == null && !key.equals(labelKey)) {
            labelKey = key;
            List<RouteLabels.View> views = new ArrayList<RouteLabels.View>();
            if (!fixed) views.add(new RouteLabels.View(camera[0], camera[1], camera[2], width, reachX, reachZ, unbuilt));
            else for (int tileZ = up; tileZ <= down; tileZ++) for (int tileX = left; tileX <= right; tileX++)
                views.add(new RouteLabels.View((tileX + 0.5) * TILE / camera[2], (tileZ + 0.5) * TILE / camera[2], camera[2], width, TILE / 2.0, TILE / 2.0, unbuilt));
            for (RouteLabels.View view : views) view.spread = fixed;
            for (RouteLabels.View view : views) block(view, RouteMap.shown, stations && names != null ? names : null);
            // ミニマップの印は地図のMODが描くため、避けるのは1つの範囲で置くときだけです。
            for (RouteLabels.View view : views) for (RouteWaypoints.Mark mark : RouteMap.waypointMarks) {
                view.blocked.add(new double[] {mark.x - mark.radius, mark.y - mark.radius, mark.x + mark.radius, mark.y + mark.radius});
                if (mark.named) view.blocked.add(new double[] {mark.left, mark.top, mark.left + mark.width, mark.top + mark.height});
            }
            List<RouteLabels.Name> wanted = new ArrayList<RouteLabels.Name>();
            for (RouteLayout.Line line : current.lines) for (RouteLayout.Caption caption : line.captions) {
                double badge = RouteBadge.symbol(line.route).isEmpty() ? 0 : height, name = caption.name.isEmpty() ? 0 : (font.getStringWidth(caption.name) + 2) * size;
                if (badge + name > 0) wanted.add(new RouteLabels.Name(line, caption, badge + name));
            }
            // 固定するときは、どこから来ても同じ場所になるよう、前の場所を使いません。
            List<RouteLabels.Label> previous = fixed ? Collections.<RouteLabels.Label>emptyList() : labels;
            labelJob = LABELER.submit(() -> {
                List<RouteLabels.Label> placed = new ArrayList<RouteLabels.Label>();
                for (RouteLabels.View view : views) placed.addAll(RouteLabels.place(view, current, wanted, height, width / 2 + text * 2, previous));
                return placed;
            });
        }
        for (RouteLabels.Label label : labels) {
            RouteLayout.Line line = label.line;
            // 線を並べ直した直後は、新しい線の同じ点に付けて描きます。
            if (labelLayout != current) { line = null; for (RouteLayout.Line each : current.lines) if (each.route.source == label.line.route.source && each.part == label.line.part && label.point < each.x.length) line = each; }
            if (line == null) continue;
            double x = Math.round((line.x[label.point] - camera[0]) * camera[2] + line.ox[label.point] * width + label.dx), y = Math.round((line.z[label.point] - camera[1]) * camera[2] + line.oz[label.point] * width + label.dy);
            if (x > reachX || y > reachZ || x + label.width < -reachX || y + height < -reachZ) continue;
            RoutePainter.opacity = RouteEditor.editingRoute() && line.route.source != RouteEditor.editing ? RouteMap.DIM : 1;
            String symbol = RouteBadge.symbol(line.route);
            RoutePainter.upright(x - label.dx, y - label.dy);
            if (!symbol.isEmpty()) { RouteBadge.draw(symbol, RouteBadge.style(line.route), x, y, height, (int) height); RoutePainter.begin(); }
            if (!label.name.caption.name.isEmpty()) text(font, label.name.caption.name, x + (symbol.isEmpty() ? 0 : height) + size * 1.5, y + size * 2, size, tone.readable(line.route.rgb()), tone.edge);
            RoutePainter.level();
        }
        RoutePainter.opacity = 1;
    }
    static int tile(double at) { return (int) Math.floor(at / TILE); }
    private static boolean overlaps(List<double[]> drawn, double x, double y, double width, double height) {
        for (double[] each : drawn) if (x < each[2] && each[0] < x + width && y < each[3] && each[1] < y + height) return true;
        drawn.add(new double[] {x, y, x + width, y + height});
        return false;
    }
    /** 駅名の配置を別のスレッドで計算します。shownがnullなら、印を描く駅もそこで選びます。 */
    static Future<Names> names(String key, RouteLayout current, Set<RouteLayout.Station> shown, double bucket, double width, int text, double size, int height, boolean unbuilt) {
        Map<String, Integer> measured = widths;
        String stationsKey = key.substring(0, key.lastIndexOf('/'));
        return NAMER.submit(() -> {
            Set<RouteLayout.Station> stations = shown;
            if (stations == null) { stations = RouteMap.stations(current, bucket, width, unbuilt); shownCache.put(stationsKey, stations); }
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
    static void block(List<double[]> blocked, Collection<RouteLayout.Station> stations, Names names, double[] camera, double width, double reachX, double reachZ) {
        for (RouteLayout.Station station : stations) if (RouteMap.close(station, camera, width, reachX, reachZ)) {
            double radius = RouteMap.radius(station, camera[2], width);
            for (double[] each : RoutePainter.mark(station, camera[0], camera[1], camera[2], width).platforms)
                // 斜めの長い印の周りまで避けないよう、短く区切ります。
                for (int i = 0, count = (int) Math.max(1, Math.min(64, Math.ceil(RouteLayout.length(each[2] - each[0], each[3] - each[1]) / (radius * 3 + 1)))); i < count; i++) {
                    double x0 = each[0] + (each[2] - each[0]) * i / count, z0 = each[1] + (each[3] - each[1]) * i / count, x1 = each[0] + (each[2] - each[0]) * (i + 1) / count, z1 = each[1] + (each[3] - each[1]) * (i + 1) / count;
                    blocked.add(new double[] {Math.min(x0, x1) - radius, Math.min(z0, z1) - radius, Math.max(x0, x1) + radius, Math.max(z0, z1) + radius});
                }
        }
        if (names != null) for (Name name : names.names) if (name.label.visible && RouteMap.close(name.station, camera, width, reachX + name.label.width, reachZ)) {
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
        if (solid) GL11.glColorMask(true, true, true, false);
        // 半透明の文字は、縁取りを重ねると濃くなるため、文字だけを描きます。
        if (RoutePainter.opacity < 1) color = Math.round(RoutePainter.opacity * 255) << 24 | color & 0xFFFFFF;
        else for (int side = 0; side < 8; side++) {
            float dx = side < 3 ? -1 : side < 5 ? 0 : 1, dy = side == 0 || side == 3 || side == 5 ? -1 : side == 1 || side == 6 ? 0 : 1;
            GL11.glPushMatrix(); GL11.glTranslatef(dx * 0.75F, dy * 0.75F, 0); font.drawString(value, 0, 0, edge); GL11.glPopMatrix();
        }
        font.drawString(value, 0, 0, color);
        if (solid) GL11.glColorMask(true, true, true, true);
        GL11.glPopMatrix();
        RoutePainter.begin();
    }
    /** 文字の点が崩れにくいよう、0.5ピクセル刻みにします。 */
    static double textSize(int text, int percent) { return Math.max(0.5, Math.round(text * scale * percent / 50.0) / 2.0); }
    /** 線や印に対する文字の倍率です。ミニマップでは線を細くしても字形がつぶれないよう、文字だけを大きくします。 */
    static double scale = 1;
    /**
     * 描く先の濃さを残して、文字の色だけを重ねるかどうかです。
     * Angelicaは文字を描くとき重ね方を自分の設定に変え、滑らかな縁の半透明で描く先の濃さを上書きするため、後で重ねるゲームの画面が縁から透けます。
     */
    static boolean solid;
    /**
     * 路線名を、見えている範囲に寄せず、地図の決まった場所に置くかどうかです。
     * 狭いミニマップで寄せると、通る路線すべての名前が集まって線を隠すため、はみ出した名前は端で切ります。
     */
    static boolean fixed;
    /** 路線名の場所を決める区画の大きさ(ピクセル)です。各路線の名前を、1つの区画に1つずつ置きます。 */
    static final int TILE = 512;
    /** 文字の幅はクライアントスレッドで測ります。 */
    static Names collect(ToIntFunction<String> font, int height, Collection<RouteLayout.Station> stations, double scale, double width, int text, double size) {
        Names result = new Names();
        for (RouteLayout.Station station : stations) {
            if (station.stop.name.isEmpty() || !named(station.routes, station.terminal, scale, size)) continue;
            RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, scale, width);
            double gap = RouteMap.radius(station, scale, width) + text;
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
    static void arrange(Names target, RouteLayout current, double scale, double width, boolean unbuilt) {
        List<LabelLayout.Label> labels = new ArrayList<LabelLayout.Label>();
        for (Name name : target.names) labels.add(name.label);
        LabelLayout placement = new LabelLayout(labels);
        for (RouteLayout.Line line : current.lines) for (int i = 1; i < line.x.length; i++) if (unbuilt || line.built[i - 1])
            placement.addLine(line.x[i - 1] * scale + line.ox[i - 1] * width, line.z[i - 1] * scale + line.oz[i - 1] * width,
                line.x[i] * scale + line.ox[i] * width, line.z[i] * scale + line.oz[i] * width);
        placement.place(labels);
    }
    private StationNames() {}
}
