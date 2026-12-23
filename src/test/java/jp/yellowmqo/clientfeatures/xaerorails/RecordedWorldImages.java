package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

/**
 * 実際のワールドの記録から、路線図と名前の配置を画像に書き出します。
 * 画像が多く1つのクラスでは8分ほどかかるため、4つのクラスに分けて同時に動かします。どの画像も、必ずどれか1つのクラスで描きます。
 */
public abstract class RecordedWorldImages extends RailMapCanvas {
    private static final int GROUPS = 4;
    private final int group;
    RecordedWorldImages(int group) { this.group = group; }

    /** CLIENTFEATURES_RAIL_RECORDに記録を指定すると、実際のワールドの路線図を書き出します。 */
    @Test public void recordedWorldImage() throws Exception {
        String record = System.getenv("CLIENTFEATURES_RAIL_RECORD");
        Assume.assumeTrue(record != null);
        RailStore store = new RailStore(new File(record).toPath());
        for (int i = 0; i < 100 && !store.ready(); i++) Thread.sleep(50);
        List<RailLine> lines = store.lines();
        lines.removeIf(line -> line.models.length > 0 && Arrays.stream(line.models).allMatch(RailMapOptions::looksLikeStructure));
        if (group == 0) for (double zoom : new double[] {0.0625, 0.03125, 0.015625, MapZoom.MINIMUM}) {
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0); GL11.glScaled(zoom, zoom, 1);
            for (int warm = 0; warm < 40; warm++) RailPainter.draw(lines, -5000, -3000, zoom, 1920, 1080, 3, RailMapOptions.Tone.DARK);
            GL11.glFinish();
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) RailPainter.draw(lines, -5000, -3000, zoom, 1920, 1080, 3, RailMapOptions.Tone.DARK);
            GL11.glFinish();
            System.out.println("Rails at " + zoom + ": " + (System.nanoTime() - start) / 10000 + " us, " + lines.size() + " lines");
            ImageIO.write(read(), "png", new File("build/test-output/rails-" + zoom + ".png"));
        }
        RouteCatalog catalog = RouteCatalog.get();
        RouteAlignment alignment = RouteAlignment.update(catalog, lines, null);
        RouteCoverage coverage = new RouteCoverage(catalog, alignment, lines);
        RouteBook book = new RouteBook(new File("build/test-output/routes-" + group + "-" + System.nanoTime()).toPath());
        for (RouteCatalog.Entry entry : catalog.entries) if (RouteCatalogScreen.hasTrack(coverage.built(entry))) book.add(entry, alignment);
        RouteLayout layout = RouteLayout.create(book.visibleCopies(), new RouteFinder(lines), coverage);
        // 記録した線路の一部を加え、線がその線路へ寄ることを確かめます。
        Route saikyo = book.find(catalog.find("JR埼京線"));
        if (saikyo != null) {
            List<RouteLayout.Line> before = RouteLayout.create(Arrays.asList(saikyo.copy()), new RouteFinder(lines), coverage).lines;
            int middle = before.get(0).x.length / 2;
            while (!before.get(0).built[middle] || !before.get(0).built[middle + 100]) middle++;
            Route.Part part = new Route.Part(Route.Kind.TRACK);
            for (int i : new int[] {middle, middle + 100}) {
                double[] rail = RouteMap.snap(lines, before.get(0).x[i], before.get(0).z[i], 8);
                assertNotNull(rail); part.points.add(new Route.Stop("", rail[0], rail[1], true));
            }
            List<Route.Span> spans = saikyo.spans;
            saikyo.spans = new ArrayList<Route.Span>(); saikyo.spans.add(new Route.Span(null, Route.Lane.DOUBLE)); saikyo.spans.get(0).tracks.add(part);
            RouteLayout.Line after = RouteLayout.create(Arrays.asList(saikyo.copy()), new RouteFinder(lines), coverage).lines.get(0);
            double[] rail = RouteMap.snap(lines, after.x[middle + 50], after.z[middle + 50], 8);
            double distance = rail == null ? 99 : Math.hypot(rail[0] - after.x[middle + 50], rail[1] - after.z[middle + 50]);
            System.out.println("Added track: " + after.tracks.size() + " segments, " + distance + " blocks from the rail");
            assertEquals(1, after.tracks.size()); assertTrue(distance < 1);
            saikyo.spans = spans;
        }
        double[][] views = {{-5000, -3000, 0.03, 0}, {-5000, -3000, 0.03, 1}, {-5600, 0, 0.12, 2}, {-5750, -900, 0.6, 1}};
        if (group == 0) for (int i = 0; i < views.length; i++) {
            double[] v = views[i];
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
            RoutePainter.begin();
            RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
            for (int warm = 0; warm < 60; warm++) for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, v[0], v[1], v[2], 3, WIDTH / 2, HEIGHT / 2, v[3] >= 1, v[3] == 1);
            RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
            GL11.glFinish();
            long start = System.nanoTime();
            for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, v[0], v[1], v[2], 3, WIDTH / 2, HEIGHT / 2, v[3] >= 1, v[3] == 1);
            for (RouteLayout.Station station : layout.stations) if ((v[3] >= 1 || station.built)
                && Math.abs(station.x(0) - v[0]) * v[2] < WIDTH / 2 + 20 && Math.abs(station.z(0) - v[1]) * v[2] < HEIGHT / 2 + 20)
                RoutePainter.station(RoutePainter.mark(station, v[0], v[1], v[2], 3), station.routes > 1 ? 3.3 : 2.6, 1);
            RoutePainter.end();
            GL11.glFinish();
            System.out.println("View " + i + ": " + (System.nanoTime() - start) / 1000 + " us, routes " + layout.lines.size());
            ImageIO.write(read(), "png", new File("build/test-output/world-" + i + ".png"));
        }
        List<RouteLayout.Line> prepared = RouteLayout.prepare(book.visibleCopies(), new RouteFinder(lines), coverage);
        for (double zoom : new double[] {0.03, 0.12, 0.6}) drawNames(prepared, -5600, -900, zoom, false);
        for (RouteLayout.Station station : RouteLayout.arrange(prepared, 12, null, false).stations) for (String[] each : new String[][] {{"大宮", "omiya"}, {"新宿", "shinjuku"}, {"品川", "shinagawa"}, {"上野", "ueno"}})
            if (station.stop.name.equals(each[0])) { place = "-" + each[1]; drawNames(prepared, station.x(0), station.z(0), 0.3, false); drawNames(prepared, station.x(0), station.z(0), 1, false); place = ""; }
        // 一番混み合う、すべての路線を表示した場合です。
        for (RouteCatalog.Entry entry : catalog.entries) if (book.find(entry) == null) book.add(entry, alignment);
        prepared = RouteLayout.prepare(book.visibleCopies(), new RouteFinder(lines), coverage);
        for (double zoom : new double[] {0.008, 0.015, 0.03, 0.06, 0.12, 0.25, 0.6, 2}) drawNames(prepared, -5400, -900, zoom, true);
        // 終点を先へ延ばした路線の、端の駅です。
        for (RouteLayout.Station station : RouteLayout.arrange(prepared, 12, null).stations) for (String[] each : new String[][] {{"高崎", "takasaki"}, {"銚子", "choshi"}, {"安房鴨川", "awakamogawa"}, {"熱海", "atami"}, {"宇都宮", "utsunomiya"}, {"越生", "ogose"}, {"高麗川", "komagawa"}, {"羽沢横浜国大", "hazawa"},
            {"小山", "oyama"}, {"桐生", "kiryu"}, {"御花畑", "chichibu"}, {"強羅", "gora"}, {"富士山", "fujisan"}, {"伊東", "ito"}, {"外川", "tokawa"}, {"東宿郷", "higashishukugo"}, {"真岡", "mooka"}, {"東成田", "higashinarita"}})
            if (station.stop.name.equals(each[0])) { place = "-" + each[1]; for (double zoom : new double[] {0.03, 0.06, 0.12, 0.5}) drawNames(prepared, station.x(0), station.z(0), zoom, true); place = ""; }
        // 乗り場の離れた駅です。
        for (RouteLayout.Station station : RouteLayout.arrange(prepared, 12, null).stations) for (String[] each : new String[][] {{"大宮", "omiya"}, {"品川", "shinagawa"}, {"上野", "ueno"}, {"青梅", "ome"}, {"秋葉原", "akihabara"}, {"西船橋", "nishifunabashi"}, {"柏", "kashiwa"}, {"取手", "toride"}, {"新宿", "shinjuku"}, {"横浜", "yokohama"}})
            if (station.stop.name.equals(each[0])) for (double zoom : new double[] {0.3, 1}) { place = "-" + each[1]; drawNames(prepared, station.x(0), station.z(0), zoom, true); place = ""; }
        for (File file : book.folder.toFile().listFiles()) file.delete();
        book.folder.toFile().delete();
    }
    private String place = "";
    private int drawn;
    /** 実際の配置の処理を使い、名前の混み具合を画像に書き出します。文字はテスト用のフォントです。 */
    private void drawNames(List<RouteLayout.Line> prepared, double cameraX, double cameraZ, double zoom, boolean all) throws Exception {
        // 画像は互いに独立しているため、順に1つずつ各クラスへ割り当てます。
        if (drawn++ % GROUPS != group) return;
        int screenX = 1920, screenY = 1080, text = 2;
        double width = 6 * (1 - 0.5 * RoutePainter.far(zoom));
        long start = System.nanoTime();
        RouteLayout layout = RouteLayout.arrange(prepared, RouteLayout.width(RouteLayout.level(width / zoom)), null, all);
        long arranged = System.nanoTime();
        Set<RouteLayout.Station> stations = RouteMap.stations(layout, zoom, width, all);
        RouteMap.Names names = RouteMap.collect(value -> value.length() * 9, 9, stations, zoom, width, text, text);
        RouteMap.arrange(names, layout, zoom, width, all);
        long named = System.nanoTime();
        RouteLabels.View view = new RouteLabels.View(cameraX, cameraZ, zoom, width, screenX / 2.0, screenY / 2.0, all);
        RouteMap.block(view, stations, names);
        double height = 24;
        List<RouteLabels.Name> widths = new ArrayList<RouteLabels.Name>();
        for (RouteLayout.Line line : layout.lines) for (RouteLayout.Caption caption : line.captions)
            widths.add(new RouteLabels.Name(line, caption, (line.route.symbol.isEmpty() ? 0 : height) + (caption.name.length() * 9 + 2) * text));
        List<RouteLabels.Label> labels = RouteLabels.place(view, layout, widths, height, width / 2 + 4, Collections.<RouteLabels.Label>emptyList());
        long placed = System.nanoTime();
        BufferedImage image = new BufferedImage(screenX, screenY, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new java.awt.Color(0xF4F4F0)); g.fillRect(0, 0, screenX, screenY); g.translate(screenX / 2, screenY / 2);
        g.setStroke(new java.awt.BasicStroke((float) width));
        for (RouteLayout.Line line : layout.lines) {
            g.setColor(new java.awt.Color(line.route.rgb()));
            for (int i = 1; i < line.x.length; i++) if (all || line.built[i - 1]) g.draw(new java.awt.geom.Line2D.Double(view.x(line, i - 1), view.y(line, i - 1), view.x(line, i), view.y(line, i)));
        }
        double edge = RouteMap.edge(text, zoom);
        for (RouteLayout.Station station : stations) {
            RoutePainter.Mark mark = RoutePainter.mark(station, cameraX, cameraZ, zoom, width);
            double radius = RouteMap.radius(station, zoom, width);
            for (int pass = 0; pass < 2; pass++) {
                g.setColor(new java.awt.Color(pass == 0 ? 0x303030 : 0xFFFFFF));
                for (int kind = 0; kind < 2; kind++) for (double[] each : kind == 0 ? mark.links : mark.platforms) {
                    g.setStroke(new java.awt.BasicStroke((float) Math.max(1, 2 * (radius * (kind == 0 ? 0.62 : 1) - pass * edge)), java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g.draw(new java.awt.geom.Line2D.Double(each[0], each[1], each[2], each[3]));
                }
            }
        }
        g.setFont(new java.awt.Font("Yu Gothic UI", java.awt.Font.BOLD, 17));
        int shown = 0;
        for (RouteMap.Name name : names.names) {
            if (!name.label.visible) continue;
            RoutePainter.Mark mark = RoutePainter.mark(name.station, cameraX, cameraZ, zoom, width);
            int x = (int) (name.left(mark)), y = (int) (name.top(mark));
            if (Math.abs(x) < screenX / 2 && Math.abs(y) < screenY / 2) shown++;
            write(g, name.text, x + 2, y + 16, java.awt.Color.BLACK);
        }
        Set<Route> visible = new HashSet<Route>(), written = new HashSet<Route>();
        for (RouteLayout.Line line : layout.lines) for (int i = 0; i < line.x.length; i++) if ((all || line.built[Math.min(i, line.built.length - 1)]) && Math.abs(view.x(line, i)) < screenX / 2 - 4 && Math.abs(view.y(line, i)) < screenY / 2 - 4) visible.add(line.route);
        for (int i = 0; i < labels.size(); i++) {
            RouteLabels.Label label = labels.get(i);
            double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy;
            assertTrue("路線名は画面の中に置きます", x >= -screenX / 2 && y >= -screenY / 2 && x + label.width <= screenX / 2 && y + height <= screenY / 2);
            for (int k = 0; k < i; k++) {
                double ox = view.x(labels.get(k).line, labels.get(k).point) + labels.get(k).dx, oy = view.y(labels.get(k).line, labels.get(k).point) + labels.get(k).dy;
                assertFalse("路線名同士は重なりません", x < ox + labels.get(k).width && ox < x + label.width && y < oy + height && oy < y + height);
            }
            Route route = label.line.route;
            if (!route.symbol.isEmpty()) g.drawImage(RouteBadge.image(route.symbol, RouteBadge.style(route), (int) height), (int) x, (int) y, null);
            written.add(route); write(g, label.name.caption.name, (int) (x + (route.symbol.isEmpty() ? 0 : height) + 3), (int) y + 18, new java.awt.Color(route.rgb()));
        }
        List<Double> distances = new ArrayList<Double>();
        int confusing = 0;
        for (RouteLabels.Label label : labels) {
            double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy, own = 1e9, other = 1e9;
            for (RouteLayout.Line line : layout.lines) for (int i = 0; i < line.x.length; i++) {
                if (!all && !line.built[Math.min(i, line.built.length - 1)]) continue;
                double px = view.x(line, i), py = view.y(line, i), away = Math.hypot(Math.max(0, Math.max(x - px, px - x - label.width)), Math.max(0, Math.max(y - py, py - y - height)));
                if (line.route == label.line.route) own = Math.min(own, away); else other = Math.min(other, away);
            }
            distances.add(own); if (other < own - 1) confusing++;
        }
        Collections.sort(distances);
        if (!distances.isEmpty()) System.out.println(String.format("Distance %s%s%s: median %.0f, 90%% %.0f, max %.0f, other line nearer %d of %d", all ? "all " : "", zoom, place, distances.get(distances.size() / 2), distances.get(distances.size() * 9 / 10), distances.get(distances.size() - 1), confusing, distances.size()));
        g.dispose();
        System.out.println((all ? "All names at " : "Names at ") + zoom + ": stations " + shown + ", routes " + written.size() + " of " + visible.size()
            + ", arrange " + (arranged - start) / 1000000 + " ms, names " + (named - arranged) / 1000000 + " ms, labels " + (placed - named) / 1000000 + " ms");
        ImageIO.write(image, "png", new File("build/test-output/names-" + (all ? "all-" : "") + zoom + place + ".png"));
    }
    private static void write(java.awt.Graphics2D g, String text, int x, int y, java.awt.Color color) {
        g.setColor(new java.awt.Color(0xF4F4F0));
        for (int dx = -2; dx <= 2; dx += 2) for (int dy = -2; dy <= 2; dy += 2) g.drawString(text, x + dx, y + dy);
        g.setColor(color); g.drawString(text, x, y);
    }
}
