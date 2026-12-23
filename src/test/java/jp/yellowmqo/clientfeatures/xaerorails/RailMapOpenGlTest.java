package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.*;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

/** 明示的に有効にした検証環境で、地図と同じ座標系に線路を描いて確認します。 */
public class RailMapOpenGlTest extends RailMapCanvas {
    @Test public void linesKeepTheirWidthAtEveryZoom() throws Exception {
        List<RailLine> lines = new ArrayList<RailLine>();
        lines.add(new RailLine(-100, 64, 10, new String[] {"a"}, new float[][] {{0, 0, 0, 200, 0, 0}}));
        float[] curve = new float[61 * 3];
        for (int i = 0; i <= 60; i++) {
            double angle = Math.PI * i / 60;
            curve[i * 3] = (float) (50 * Math.cos(angle)); curve[i * 3 + 2] = (float) (-50 * Math.sin(angle));
        }
        lines.add(new RailLine(0, 80, 30, new String[] {"b"}, new float[][] {RailLine.simplify(curve)}));
        for (double zoom : new double[] {0.25, 1, 3}) {
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0); GL11.glScaled(zoom, zoom, 1);
            RailPainter.draw(lines, 0, 0, zoom, WIDTH, HEIGHT, 4, RailMapOptions.Tone.DARK);
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            BufferedImage image = read();
            File file = new File("build/test-output/rail-map-" + zoom + ".png"); file.getParentFile().mkdirs(); ImageIO.write(image, "png", file);
            int column = WIDTH / 2 + (int) (-90 * zoom), count = 0;
            int middle = HEIGHT / 2 + (int) (10 * zoom);
            for (int y = middle - 8; y < middle + 8; y++) if (near(image.getRGB(column, y), RailPainter.COLOR)) count++;
            assertTrue("拡大率 " + zoom + " の太さ " + count, count >= 3 && count <= 5);
            // 縁取りなど、線と背景以外の色を描きません。
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++)
                assertTrue(near(image.getRGB(x, y), RailPainter.COLOR) || near(image.getRGB(x, y), RailMapOptions.Tone.DARK.map));
        }
    }
    /** 1本が1ピクセルより短くなるまで縮小しても、続いた線路は途切れません。 */
    @Test public void shortRailsStayConnectedWhenZoomedOut() throws Exception {
        List<RailLine> lines = new ArrayList<RailLine>();
        for (int x = -20000; x < 20000; x += 23) lines.add(rail(x, x / 3, x + 23, (x + 23) / 3));
        for (double zoom : new double[] {0.04, 0.03125, 0.015625, MapZoom.MINIMUM}) {
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0); GL11.glScaled(zoom, zoom, 1);
            RailPainter.draw(lines, 0, 0, zoom, WIDTH, HEIGHT, 2, RailMapOptions.Tone.DARK);
            BufferedImage image = read();
            for (int x = WIDTH / 2 - 150; x < WIDTH / 2 + 150; x++) {
                boolean drawn = false;
                for (int y = 0; y < HEIGHT; y++) drawn |= near(image.getRGB(x, y), RailPainter.COLOR);
                assertTrue("拡大率 " + zoom + " の " + x, drawn);
            }
        }
    }
    /** 並走・乗り換え・線路のない区間を含む路線図を書き出し、線の色と駅の白い印を確認します。 */
    @Test public void routeMapDrawsParallelLinesStationsAndUnbuiltSections() throws Exception {
        List<RailLine> rails = new ArrayList<RailLine>();
        rails.add(rail(-280, 0, 0, 0)); rails.add(rail(0, 0, 100, 60)); rails.add(rail(100, 60, 280, 60));
        rails.add(rail(-280, 5, 0, 5)); rails.add(rail(0, 5, 100, -80)); rails.add(rail(100, -80, 280, -80));
        rails.add(rail(-100, -180, -100, 180));
        List<Route> routes = new ArrayList<Route>();
        routes.add(route(0xF08300, "A", -270, 0, "X", -100, 0, "B", 0, 0, "C", 270, 60));
        routes.add(route(0x0067C0, "A", -270, 0, "X", -100, 0, "B", 0, 0, "D", 270, -80));
        routes.add(route(0x00A650, "N", -100, -170, "X", -100, 0, "S", -100, 170, "E", 200, 170));
        RouteLayout normal = RouteLayout.create(routes, new RouteFinder(rails)), whole = RouteLayout.arrange(RouteLayout.whole(RouteLayout.prepare(routes, new RouteFinder(rails), null)), 12, null, false);
        for (RailMapSettings.Unbuilt style : RailMapSettings.Unbuilt.values()) {
            RouteLayout layout = style == RailMapSettings.Unbuilt.OPENED ? whole : normal;
            boolean unbuilt = style == RailMapSettings.Unbuilt.SOLID || style == RailMapSettings.Unbuilt.DASHED, dashed = style == RailMapSettings.Unbuilt.DASHED;
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
            GL11.glClearColor(1, 1, 1, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            RoutePainter.begin();
            RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
            for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, 0, 0, 1, 6, WIDTH / 2, HEIGHT / 2, unbuilt, dashed);
            for (RouteLayout.Station station : layout.stations) if (unbuilt || station.built)
                RoutePainter.station(RoutePainter.mark(station, 0, 0, 1, 6), station.routes > 1 ? 6.2 : 4.7, 1.6);
            RoutePainter.end();
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            BufferedImage image = read();
            ImageIO.write(image, "png", new File("build/test-output/route-map-" + style + ".png"));
            int[] counts = new int[2];
            for (int y = 180; y < 220; y++) {
                if (near(image.getRGB(WIDTH / 2 - 200, y), 0xF08300)) counts[0]++;
                if (near(image.getRGB(WIDTH / 2 - 200, y), 0x0067C0)) counts[1]++;
            }
            for (int count : counts) assertTrue("並走する線の太さ " + count, count >= 5 && count <= 7);
            int solid = 0;
            for (int x = WIDTH / 2 - 80; x < WIDTH / 2 + 180; x++) if (near(image.getRGB(x, HEIGHT / 2 + 170), 0x00A650)) solid++;
            if (dashed) assertTrue("破線 " + solid, solid > 50 && solid < 220);
            else {
                // 3本とも開通した区間のある路線なので、「開通路線は全線」でも線路のない区間を実線で描きます。
                boolean full = style != RailMapSettings.Unbuilt.HIDDEN;
                assertEquals("実線では途切れません", full ? 260 : 0, solid, full ? 1 : 0);
            }
        }
    }
    /** 端の駅の印を、並ぶ乗換駅に合わせて内側へずらしたときは、印より外へ線を描きません。 */
    @Test public void linesEndAtTheTerminalMark() throws Exception {
        List<RailLine> rails = new ArrayList<RailLine>();
        rails.add(rail(-250, 0, 280, 0)); rails.add(rail(-150, 20, 280, 20));
        List<Route> routes = new ArrayList<Route>();
        routes.add(route(0xF08300, "P", -250, 0, "Q", 270, 0)); routes.add(route(0x0067C0, "P", -150, 20, "R", 270, 20));
        RouteLayout layout = RouteLayout.create(routes, new RouteFinder(rails));
        RouteLayout.Line orange = layout.lines.get(0);
        int[] left = new int[2];
        for (int pass = 0; pass < 2; pass++) {
            // 1回目は、切る前と同じ描き方です。
            double cut = orange.drawFrom;
            if (pass == 0) orange.drawFrom = 0;
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
            RoutePainter.begin();
            RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
            for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, 0, 0, 1, 6, WIDTH / 2, HEIGHT / 2, true, false);
            for (RouteLayout.Station station : layout.stations) RoutePainter.station(RoutePainter.mark(station, 0, 0, 1, 6), station.routes > 1 ? 6.2 : 4.7, 1.6);
            RoutePainter.end();
            orange.drawFrom = cut;
            BufferedImage image = read();
            ImageIO.write(image, "png", new File("build/test-output/terminal-mark-" + (pass == 0 ? "before" : "after") + ".png"));
            for (int x = 0; x < WIDTH / 2 - 170; x++) for (int y = HEIGHT / 2 - 10; y <= HEIGHT / 2 + 10; y++) if (near(image.getRGB(x, y), 0xF08300)) left[pass]++;
        }
        assertTrue("切る前は印の外に線が出ます " + left[0], left[0] > 100);
        assertEquals("印の外に線を描きません", 0, left[1]);
    }
    /** スイッチバックの駅まで、行きも帰りも同じ太さの線が届きます。 */
    private static void set(Class<?> owner, String name, Object value) throws Exception {
        java.lang.reflect.Field field = owner.getDeclaredField(name); field.setAccessible(true); field.set(null, value);
    }
    /** 上下線分離の片方だけが途中で複線になる路線を、地図のクリックで設定し、線を画像に書き出します。 */
    @Test public void oneSideOfASplitSpanBecomesDouble() throws Exception {
        List<RailLine> rails = Arrays.asList(rail(-280, 0, 280, 0), rail(-280, 40, -116, 40), rail(-116, 40, 116, 40), rail(116, 40, 280, 40), rail(-116, 40, -92, 50), rail(-92, 50, 92, 50), rail(92, 50, 116, 40));
        java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("side");
        set(XaeroRails.class, "settings", new RailMapSettings(folder.resolve("settings")));
        XaeroRails.routes = new RouteBook(folder.resolve("routes"));
        Route route = XaeroRails.routes.create();
        route.setRgb(0x0067C0);
        for (Object[] stop : new Object[][] {{"P", -280}, {"Q", 280}}) route.stops.add(new Route.Stop((String) stop[0], (Integer) stop[1], 0, false));
        Route.Span split = new Route.Span(null, Route.Lane.SPLIT);
        Route.Part opposite = new Route.Part(Route.Kind.TRACK);
        opposite.points.add(new Route.Stop("", 280, 40, true)); opposite.points.add(new Route.Stop("", -280, 40, true));
        split.tracks.add(opposite); route.spans.add(split);
        assertEquals("P方面", RouteTrackScreen.side(route, 0, 0)); assertEquals("Q方面", RouteTrackScreen.side(route, 0, -1));
        RouteFinder finder = new RouteFinder(rails);
        set(RouteMap.class, "layout", RouteLayout.create(Arrays.asList(route.copy()), finder));
        // 反対の線路の中だけを分けます。もう一方の線の上では分けません。
        RouteEditor.open(route); RouteEditor.select(new RouteEditor.Focus(0, 0, 0)); RouteEditor.mode(RouteEditor.Mode.CUT);
        cut(0, 0); assertTrue(opposite.spans.isEmpty()); assertFalse(RouteEditor.canUndo());
        cut(110, 41); assertFalse(RouteEditor.focus().chosen()); RouteEditor.select(new RouteEditor.Focus(0, 0, 0)); RouteEditor.mode(RouteEditor.Mode.CUT); assertNotNull("選んだ始点の側だけを分けられます", RouteEditPoints.candidate(rails, 180, 41, 4, 12)); assertNull(RouteEditPoints.candidate(rails, -110, 41, 4, 12));
        RouteEditor.select(new RouteEditor.Focus(0, 0, 1)); cut(-110, 41);
        assertEquals(3, opposite.spans.size()); assertEquals("路線の区間は分けません", 1, route.spans.size()); assertTrue(split.spans.isEmpty());
        assertEquals("始点の側から並べます", 110, opposite.spans.get(0).end.x, 0.1); assertEquals(-110, opposite.spans.get(1).end.x, 0.1);
        cut(-108, 41); assertEquals("区間の境のすぐ近くでは分けません", 3, opposite.spans.size());
        RouteEditor.undo(); opposite = route.spans.get(0).tracks.get(0); assertEquals(2, opposite.spans.size());
        cut(-110, 41); assertEquals("戻した後も続けて分けられます", 3, opposite.spans.size());
        // 真ん中の区間を複線にし、対の線路を加えます。
        opposite.spans.get(1).lane = Route.Lane.DOUBLE;
        RouteEditor.select(new RouteEditor.Focus(0, 0, 1)); RouteEditor.editTrack(false, 0);
        assertNull("区間の外の線路には置けません", RouteEditPoints.candidate(rails, 200, 40, 4, 12));
        track(rails, 90); track(rails, -90);
        RouteEditor.undo(); opposite = route.spans.get(0).tracks.get(0);
        assertEquals(1, opposite.spans.get(1).tracks.get(0).points.size());
        track(rails, -90);
        assertEquals("戻した後は同じ線路の続きになります", 2, opposite.spans.get(1).tracks.get(0).points.size());
        RouteLayout layout = RouteLayout.create(Arrays.asList(route.copy()), finder);
        set(RouteMap.class, "layout", layout);
        RouteLayout.Line main = layout.lines.get(0), side = layout.lines.get(1);
        for (double z : main.z) assertEquals("もう一方の線は動きません", 0, z, 0.01);
        double last = Double.NaN;
        for (int i = 0; i < side.x.length; i++) {
            if (Math.abs(side.x[i]) < 80) assertEquals("対の線路との中間です", 45, side.z[i], 0.05);
            if (Math.abs(side.x[i]) > 150 && Math.abs(side.x[i]) < 275) assertEquals("単線の所は線路の上です", 40, side.z[i], 0.05);
            if (i > 1 && i < side.x.length - 1) assertTrue("境で段差を作りません " + side.x[i] + ": " + last + " → " + side.z[i], Math.abs(side.z[i] - last) < 2);
            last = side.z[i];
        }
        GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2 - 25, 0);
        for (boolean editing : new boolean[] {false, true}) {
            RoutePainter.begin();
            RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
            if (!editing) for (RailLine rail : rails) RoutePainter.capsule(rail.x, rail.z, rail.x + rail.paths[0][3], rail.z + rail.paths[0][5], 1.5, 0xB0B0B0);
            double[] camera = {0, 0, 1};
            if (!editing) for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, 0, 0, 1, 4, WIDTH / 2, HEIGHT / 2, true, false);
            else { RouteMap.drawLines(layout, camera, 4, WIDTH / 2, HEIGHT / 2, true, false); RouteEditPainter.drawTracks(camera, 4, 1, WIDTH, HEIGHT); RouteEditPainter.drawHandles(camera, 4, 1, null); }
            RoutePainter.end();
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            ImageIO.write(read(), "png", new File("build/test-output/route-side-double" + (editing ? "-editing" : "") + ".png"));
        }
        RouteEditor.finishEditing();
        // 保存して読み直しても、線路の中の区間が残ります。
        Route loaded = new RouteBook(folder.resolve("routes")).routes().get(0);
        assertEquals(3, loaded.spans.get(0).tracks.get(0).spans.size()); assertEquals(1, loaded.spans.get(0).tracks.get(0).spans.get(1).tracks.size());
        // 路線がたどる線路の中も、同じように分けられます。
        RouteEditor.open(route); RouteEditor.select(new RouteEditor.Focus(0, -1, 0)); RouteEditor.mode(RouteEditor.Mode.CUT); cut(0, 1); RouteEditor.finishEditing();
        assertEquals(2, route.spans.get(0).spans.size()); assertEquals(3, route.spans.get(0).tracks.get(0).spans.size());
    }
    private static void cut(double x, double z) { RouteEditPoints.click(Collections.<RailLine>emptyList(), x, z, 4, 12); }
    private static void track(List<RailLine> rails, double x) { RouteEditPoints.click(rails, x, 50, 4, 12); }
    /** 駅の追加と、駅・経由点・区間の境・線路の点のドラッグを、地図の位置で確かめます。 */
    @Test public void pointsSnapPreviewAndMove() throws Exception {
        List<RailLine> rails = Arrays.asList(rail(-300, 0, 300, 0), rail(-300, 40, 300, 40));
        java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("points");
        set(XaeroRails.class, "settings", new RailMapSettings(folder.resolve("settings")));
        XaeroRails.routes = new RouteBook(folder.resolve("routes"));
        Route other = XaeroRails.routes.create(); other.stops.add(new Route.Stop("隣", 100, 20, false)); other.stops.get(0).kana = "となり";
        Route route = XaeroRails.routes.create();
        RouteEditor.openStations(route);
        assertNull("線路の外には置けません", RouteEditPoints.candidate(rails, -200, 20, 6, 12));
        RouteEditPoints.click(rails, -200, 20, 6, 12); assertTrue(route.stops.isEmpty()); assertFalse(RouteEditor.notice().isEmpty());
        assertArrayEquals("置く位置を先に示します", new double[] {-200, 0}, RouteEditPoints.candidate(rails, -200, 3, 6, 12), 0.01);
        RouteEditPoints.click(rails, -200, 3, 6, 12);
        assertFalse("名前のない駅にします", route.stops.get(0).via); assertEquals("", route.stops.get(0).name); assertEquals(0, route.stops.get(0).z, 0.01);
        // 登録済みの駅は、名前と読みを使い、近くの線路へ寄せます。
        RouteEditPoints.click(rails, 100, 18, 6, 12);
        assertEquals("隣", route.stops.get(1).name); assertEquals("となり", route.stops.get(1).kana); assertEquals(20, Math.abs(route.stops.get(1).z - 20), 0.01);
        RouteEditor.undo(); assertEquals(1, route.stops.size());
        RouteEditPoints.click(rails, 0, 1, 6, 12); RouteEditPoints.click(rails, 200, 1, 6, 12); assertEquals(3, route.stops.size());
        // 駅をドラッグしても、線路の上だけを動きます。1つ戻すと元の位置です。
        RouteEditor.mode(RouteEditor.Mode.MOVE); assertNull(RouteEditPoints.candidate(rails, 50, 1, 6, 12));
        assertFalse(RouteEditPoints.grab(50, 0, 6)); assertTrue(RouteEditPoints.grab(202, 1, 6));
        RouteEditPoints.drag(rails, 203, 1, 12, 2); assertEquals("少しの動きでは動かしません", 200, route.stops.get(2).x, 0.01);
        RouteEditPoints.drag(rails, 240, 4, 12, 2); RouteEditPoints.drag(rails, 250, 20, 12, 2); RouteEditPoints.release();
        assertEquals("線路のない所では、最後の位置に残ります", 240, route.stops.get(2).x, 0.01); assertEquals(0, route.stops.get(2).z, 0.01);
        assertEquals(240, new RouteBook(folder.resolve("routes")).routes().get(0).stops.get(2).x, 0.01);
        RouteEditor.undo(); assertEquals(200, route.stops.get(2).x, 0.01);
        // 路線の線の上なら前後の駅の間に、端の駅の先なら続きに入ります。途中と並ぶ別の線路には置けません。
        RouteFinder finder = new RouteFinder(rails);
        set(RouteMap.class, "layout", RouteLayout.create(Arrays.asList(route.copy()), finder));
        RouteEditor.openStations(route);
        RouteEditPoints.click(rails, 270, 2, 6, 12); assertEquals("終点の先は、最後に加わります", 270, route.stops.get(3).x, 0.01); RouteEditor.undo();
        RouteEditPoints.click(rails, -270, 2, 6, 12); assertEquals("始点の先は、最初に加わります", -270, route.stops.get(0).x, 0.01); RouteEditor.undo();
        assertEquals(3, route.stops.size()); assertNull(RouteEditPoints.candidate(rails, -100, 40, 6, 12));
        RouteEditPoints.click(rails, -100, 5, 6, 12); assertEquals(-100, route.stops.get(1).x, 0.01); assertEquals(4, route.stops.size());
        assertNotNull("端の駅の先は、並ぶ線路にも加えられます", RouteEditPoints.candidate(rails, 280, 40, 6, 12));
        // 駅を加える間は動かさず、駅の上のクリックはその駅を選びます。編集表示を隠している間は加えません。
        assertFalse(RouteEditPoints.grab(-200, 0, 6)); RouteEditPoints.click(rails, -200, 1, 6, 12); assertEquals(4, route.stops.size()); assertSame(route.stops.get(0), RouteEditor.picked());
        RouteEditor.conceal(true); RouteEditPoints.click(rails, 150, 1, 6, 12); assertEquals(4, route.stops.size()); RouteEditor.conceal(false);
        // 区間を分け、選んだ区間の横の線路だけに経由点を置きます。
        set(RouteMap.class, "layout", RouteLayout.create(Arrays.asList(route.copy()), finder));
        RouteEditor.open(route); RouteEditor.mode(RouteEditor.Mode.CUT); RouteEditPoints.click(rails, 60, 3, 6, 12);
        assertEquals(2, route.spans.size()); assertEquals(60, route.spans.get(0).end.x, 0.01); assertFalse("分けた後は、選んだ線路を外します", RouteEditor.focus().chosen());
        RouteEditor.mode(RouteEditor.Mode.SELECT); RouteEditPoints.click(rails, 150, 3, 6, 12); assertEquals("地図で線路を選べます", 1, RouteEditor.focus().span);
        RouteEditor.mode(RouteEditor.Mode.VIA); assertNull(RouteEditPoints.candidate(rails, -50, 40, 6, 12));
        RouteEditPoints.click(rails, 130, 40, 6, 12); assertTrue(route.stops.get(3).via); assertEquals(40, route.stops.get(3).z, 0.01);
        assertTrue(RouteEditPoints.grab(130, 40, 6)); RouteEditPoints.drag(rails, 140, 41, 12, 2); RouteEditPoints.release(); assertEquals(140, route.stops.get(3).x, 0.01);
        assertTrue(RouteEditPoints.grab(140, 40, 6)); RouteEditPoints.release(); assertEquals("動かさずに離しても残ります", 5, route.stops.size());
        assertFalse(RouteEditPoints.erase(200, 0, 6)); assertTrue("右クリックで消します", RouteEditPoints.erase(140, 40, 6)); assertEquals(4, route.stops.size());
        // 区間の境は、路線の線の上を動きます。
        RouteEditor.mode(RouteEditor.Mode.SELECT); assertFalse("線路を選ぶ画面では、境も点もつかめません", RouteEditPoints.grab(60, 0, 6));
        RouteEditor.mode(RouteEditor.Mode.CUT); assertTrue(RouteEditPoints.grab(60, 0, 6)); RouteEditPoints.drag(rails, 90, 6, 12, 2); RouteEditPoints.release();
        assertEquals(90, route.spans.get(0).end.x, 0.01); assertEquals(0, route.spans.get(0).end.z, 0.01);
        // 加えた線路の点は、間へも足せます。
        List<Route.Stop> points = new ArrayList<Route.Stop>();
        for (int x : new int[] {0, 100, 50, 150, -50}) RouteEditPoints.insert(points, new Route.Stop("", x, 0, true));
        for (int i = 0; i < 5; i++) assertEquals(-50 + i * 50, points.get(i).x, 0.01);
        RouteEditor.finishEditing();
    }
    /** 線路の点は、もう片側の線路の点・駅・区間の境の真横と、線路の分岐点に吸い付きます。 */
    @Test public void trackPointsAlignWithTheOtherTrack() throws Exception {
        // 45度に傾いた2本の線路と、片方から分かれる線路です。
        List<RailLine> rails = Arrays.asList(rail(-300, -300, 300, 300), rail(-300, -290, 200, 210), rail(200, 210, 300, 310), rail(200, 210, 260, 320));
        java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("align");
        set(XaeroRails.class, "settings", new RailMapSettings(folder.resolve("settings")));
        XaeroRails.routes = new RouteBook(folder.resolve("routes"));
        Route route = XaeroRails.routes.create(); route.setRgb(0x0067C0);
        for (int at : new int[] {-280, 0, 280}) route.stops.add(new Route.Stop("駅" + at, at, at, false));
        route.spans.add(new Route.Span(new Route.Stop("", 100, 100, true), Route.Lane.DOUBLE)); route.spans.add(new Route.Span(null, Route.Lane.SINGLE));
        RouteFinder finder = new RouteFinder(rails);
        layout(route, finder); RouteEditor.open(route); RouteEditor.select(new RouteEditor.Focus(0, RouteEditor.Focus.WHOLE, 0)); RouteEditor.editTrack(false, 0);
        // 真横は、駅を通って線路に垂直な線と交わる所です。
        assertArrayEquals("駅の真横", new double[] {-5, 5}, RouteEditPoints.candidate(rails, -3, 8, 6, 12), 0.05); assertArrayEquals(new double[] {0, 0}, RouteEditPoints.aligned(), 0.01);
        assertArrayEquals("区間の境の真横", new double[] {95, 105}, RouteEditPoints.candidate(rails, 93, 104, 6, 12), 0.05);
        double[] free = RouteEditPoints.candidate(rails, 45, 55, 6, 12); assertArrayEquals("離れた所では、線路の上のどこにでも置けます", new double[] {45, 55}, free, 0.05); assertNull(RouteEditPoints.aligned());
        RouteEditPoints.click(rails, -250, -240, 6, 12); RouteEditPoints.click(rails, 93, 104, 6, 12);
        Route.Part track = route.spans.get(0).tracks.get(0); assertEquals(2, track.points.size()); assertEquals(95, track.points.get(1).x, 0.05);
        RouteEditPoints.click(rails, -50, -40, 6, 12); assertTrue(RouteEditPoints.grab(-50, -40, 6)); RouteEditPoints.drag(rails, -7, 4, 12, 2); RouteEditPoints.release();
        assertEquals("動かすときも吸い付きます", -5, track.points.get(1).x, 0.05); assertEquals(5, track.points.get(1).z, 0.05); assertSame(track.points.get(1), RouteEditor.picked());
        assertTrue(RouteEditor.canUndo()); RouteEditor.undo(); track = route.spans.get(0).tracks.get(0); assertEquals(-50, track.points.get(1).x, 0.05);
        assertTrue(RouteEditPoints.erase(-50, -40, 6)); assertEquals(2, track.points.size());
        assertFalse("最後の2つは残します", RouteEditPoints.erase(95, 105, 6.0)); assertEquals(2, track.points.size()); assertFalse(RouteEditor.notice().isEmpty());
        // もう片側の線路の点は、たどる線路を直すときの相手になります。分岐点は、どちらの画面でも相手になります。
        track.points.get(1).x = 45; track.points.get(1).z = 55; layout(route, finder); RouteEditor.mode(RouteEditor.Mode.VIA);
        assertArrayEquals("もう片側の点の真横", new double[] {50, 50}, RouteEditPoints.candidate(rails, 53, 51, 6, 12), 0.05);
        GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
        RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
        double[] camera = {40, 50, 4};
        RailPainter.ribbons(rails, (int) camera[0], (int) camera[1], camera[2], WIDTH, HEIGHT, 2, 0x9A9A9A);
        RouteMap.drawLines((RouteLayout) get(RouteMap.class, "layout"), camera, 6, WIDTH / 2, HEIGHT / 2, true, false); RouteEditPainter.drawPreview(camera, RouteEditPoints.candidate(rails, 53, 51, 6, 12), 6, 2);
        RoutePainter.end();
        ImageIO.write(read(), "png", new File("build/test-output/route-align.png"));
        RouteEditor.finishEditing();
        route.spans.clear(); layout(route, finder); RouteEditor.open(route); RouteEditor.mode(RouteEditor.Mode.VIA);
        assertArrayEquals("分岐点", new double[] {200, 210}, RouteEditPoints.candidate(rails, 196, 208, 6, 12), 0.05);
        RouteEditor.finishEditing();
    }
    /** 上下線分離のもう片方の線路に駅を置くと、路線の同じ駅とつながり、区間の境は線路の分岐点に吸い付きます。 */
    @Test public void oppositeTrackHasStationsAndCutsSnapToJunctions() throws Exception {
        List<RailLine> rails = new ArrayList<RailLine>();
        rails.add(rail(-280, 0, -160, 0)); rails.add(rail(-160, 0, 160, 0)); rails.add(rail(160, 0, 280, 0));
        rails.add(rail(-160, 0, -100, 40)); rails.add(rail(-100, 40, 100, 40)); rails.add(rail(100, 40, 160, 0));
        java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("opposite");
        set(XaeroRails.class, "settings", new RailMapSettings(folder.resolve("settings")));
        XaeroRails.routes = new RouteBook(folder.resolve("routes"));
        Route route = XaeroRails.routes.create(); route.setRgb(0x0067C0);
        for (Object[] each : new Object[][] {{"西", -270}, {"中央", 0}, {"東", 270}}) route.stops.add(new Route.Stop((String) each[0], (Integer) each[1], 0, false));
        route.stops.get(1).kana = "ちゅうおう";
        RouteFinder finder = new RouteFinder(rails);
        layout(route, finder);
        RouteEditor.open(route); RouteEditor.mode(RouteEditor.Mode.CUT);
        assertEquals("分岐と合流の2か所です", 2, RouteEditPoints.junctions().size());
        assertArrayEquals("分岐点に吸い付きます", new double[] {-160, 0}, RouteEditPoints.candidate(rails, -148, 5, 6, 12), 0.01);
        assertEquals("離れた所は、線の上のどこでも分けられます", -120, RouteEditPoints.candidate(rails, -120, 5, 6, 12)[0], 0.01);
        RouteEditPoints.click(rails, -148, 5, 6, 12); assertEquals(-160, route.spans.get(0).end.x, 0.01);
        layout(route, finder); RouteEditor.select(new RouteEditor.Focus(1, RouteEditor.Focus.WHOLE, 0));
        RouteEditPoints.click(rails, 150, 5, 6, 12); assertEquals(160, route.spans.get(1).end.x, 0.01);
        // 間の区間を上下線分離にし、反対の線路に駅を置きます。
        RouteEditor.select(new RouteEditor.Focus(1, RouteEditor.Focus.WHOLE, 0)); RouteEditor.change(() -> RouteEditor.ensure().lane = Route.Lane.SPLIT);
        layout(route, finder); RouteEditor.select(new RouteEditor.Focus(1, 0, 0)); RouteEditor.editTrack(true, 0); assertTrue(RouteEditor.splitTrack()); set(RouteMap.class, "finder", finder);
        RouteEditPoints.click(rails, 100, 41, 6, 12); RouteEditPoints.click(rails, -100, 41, 6, 12);
        Route.Part track = route.spans.get(1).tracks.get(0); assertEquals("並走する駅を自動で置きます", 3, track.points.size());
        assertEquals("中央", track.points.get(1).name); assertEquals(0, track.points.get(1).x, 0.5); assertTrue(track.points.get(0).via && track.points.get(2).via);
        // 消した駅は、点を足しても戻りません。駅の編集で、クリックした方の線路に置けます。
        track.points.remove(1); RouteEditPoints.click(rails, 50, 41, 6, 12); assertEquals(3, track.points.size()); for (Route.Stop point : track.points) assertTrue(point.via);
        track.points.remove(1);
        layout(route, finder); RouteEditor.openStations(route); RouteEditPoints.click(rails, 10, 42, 6, 12); assertEquals("路線の駅は増えません", 3, route.stops.size());
        Route.Stop added = track.points.get(1);
        assertFalse(added.via); assertEquals("路線の同じ駅の名前と読みを使います", "中央", added.name); assertEquals("ちゅうおう", added.kana); assertEquals(40, added.z, 0.01);
        RouteEditPoints.click(rails, 40, 42, 6, 12); assertEquals("同じ駅は2つ置けません", 3, track.points.size());
        RouteLayout done = layout(route, finder);
        int stations = 0;
        for (RouteLayout.Station station : done.stations) if (station.stop.name.equals("中央")) { stations++; assertEquals("両方の線路の駅が1つになります", 2, station.lines.size()); assertFalse(station.terminal); }
        List<StationRows.Row> rows = new StationRows(route).rows; assertEquals("一覧では1つの行です", 3, rows.size()); assertSame(added, rows.get(1).other);
        assertEquals(1, stations);
        for (RouteLayout.Line line : done.lines) if (line.track == 0) for (int i = 0; i < line.x.length; i++) if (Math.abs(line.x[i]) < 90) assertEquals("駅があっても、線路を外れません", 40, line.z[i], 0.01);
        GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
        RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
        for (RouteLayout.Line line : done.lines) RoutePainter.line(line, 0, 0, 1, 6, WIDTH / 2, HEIGHT / 2, true, false);
        for (RouteLayout.Station station : done.stations) RoutePainter.station(RoutePainter.mark(station, 0, 0, 1, 6), 6, 1.5);
        RouteEditor.select(new RouteEditor.Focus(1, 0, 0)); RouteEditor.mode(RouteEditor.Mode.SELECT); RouteEditor.select(new RouteEditor.Focus(0, RouteEditor.Focus.WHOLE, 0));
        RoutePainter.end();
        ImageIO.write(read(), "png", new File("build/test-output/route-opposite-station.png"));
        // 名前を変えると、もう片方の線路の駅も揃い、保存しても残ります。
        XaeroRails.routes.rename(route, route.stops.get(1), "本町"); XaeroRails.routes.save(route);
        Route saved = new RouteBook(folder.resolve("routes")).routes().get(0);
        assertEquals("本町", saved.spans.get(1).tracks.get(0).points.get(1).name); assertFalse(saved.spans.get(1).tracks.get(0).points.get(1).via);
        // 区間を選び直した後の、分岐点の印です。
        Route plain = XaeroRails.routes.create(); plain.setRgb(0x0067C0); plain.stops.add(new Route.Stop("西", -270, 0, false)); plain.stops.add(new Route.Stop("東", 270, 0, false));
        layout(plain, finder); RouteEditor.open(plain); RouteEditor.mode(RouteEditor.Mode.CUT);
        RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
        double[] camera = {0, 0, 1};
        RailPainter.ribbons(rails, 0, 0, 1, WIDTH, HEIGHT, 2, 0x9A9A9A);
        RouteMap.drawLines((RouteLayout) get(RouteMap.class, "layout"), camera, 6, WIDTH / 2, HEIGHT / 2, true, false); RouteEditPainter.drawJunctions(camera, 2); RouteEditPainter.drawPreview(camera, RouteEditPoints.candidate(rails, 150, 4, 6, 12), 6, 2);
        RoutePainter.end();
        ImageIO.write(read(), "png", new File("build/test-output/route-junctions.png"));
        RouteEditor.finishEditing();
    }
    /** 編集中の路線の線を計算し、地図に表示中のものにします。 */
    private static RouteLayout layout(Route route, RouteFinder finder) throws Exception {
        Route copy = route.copy(); copy.apart = true;
        RouteLayout result = RouteLayout.create(Arrays.asList(copy), finder);
        set(RouteMap.class, "layout", result);
        return result;
    }
    private static Object get(Class<?> type, String name) throws Exception { java.lang.reflect.Field field = type.getDeclaredField(name); field.setAccessible(true); return field.get(null); }
    /** 編集中は、ほかの路線を薄い半透明にし、選んだ区間だけを元の濃さで描きます。 */
    @Test public void otherRoutesFadeWhileEditing() throws Exception {
        java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("fade");
        set(XaeroRails.class, "settings", new RailMapSettings(folder.resolve("settings")));
        XaeroRails.routes = new RouteBook(folder.resolve("routes"));
        Route route = XaeroRails.routes.create(), other = XaeroRails.routes.create();
        for (Route each : new Route[] {route, other}) { int z = each == route ? 0 : 60; each.setRgb(each == route ? 0x0067C0 : 0xE60012); each.stops.add(new Route.Stop("P" + z, -280, z, false)); each.stops.add(new Route.Stop("Q" + z, 280, z, false)); }
        route.cut(0.5);
        RouteLayout layout = RouteLayout.create(Arrays.asList(route.copy(), other.copy()), new RouteFinder(Arrays.asList(rail(-280, 0, 280, 0), rail(-280, 60, 280, 60))));
        set(RouteMap.class, "layout", layout);
        RouteEditor.open(route); RouteEditor.select(new RouteEditor.Focus(0, RouteEditor.Focus.WHOLE, 0));
        GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
        RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xFFFFFF, 1);
        RouteMap.drawLines(layout, new double[] {0, 0, 1}, 8, WIDTH / 2, HEIGHT / 2, true, false);
        RoutePainter.end();
        BufferedImage image = read();
        ImageIO.write(image, "png", new File("build/test-output/route-fade.png"));
        assertTrue("選んだ区間", near(image.getRGB(WIDTH / 2 - 140, HEIGHT / 2), 0x0067C0));
        int rest = image.getRGB(WIDTH / 2 + 140, HEIGHT / 2) >> 16 & 255, faint = image.getRGB(WIDTH / 2 - 140, HEIGHT / 2 + 60) & 255;
        assertTrue("選んでいない区間 " + rest, rest > 110 && rest < 145); assertTrue("ほかの路線 " + faint, faint > 180 && faint < 200);
        assertEquals(1, RoutePainter.opacity, 0);
        RouteEditor.finishEditing();
    }
    @Test public void switchbackLinesReachTheirStations() throws Exception {
        RouteCatalog catalog = RouteCatalog.get();
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        for (String[] each : new String[][] {{"富士急行線", "富士山"}, {"箱根登山鉄道", "大平台"}, {"小田急江ノ島線", "藤沢"}}) {
            RouteCatalog.Entry entry = catalog.find(each[0]);
            Route route = new Route();
            route.name = route.shape = each[0]; route.color = "#0033DD";
            double stationX = 0, stationZ = 0;
            for (int i = 0; i < entry.stations.length; i++) {
                double x = RouteAlignment.PRESET.worldX(entry.stationX[i]), z = RouteAlignment.PRESET.worldZ(entry.stationZ[i]);
                route.stops.add(new Route.Stop(entry.stations[i], x, z, false));
                if (entry.stations[i].equals(each[1])) { stationX = x; stationZ = z; }
            }
            RouteLayout layout = RouteLayout.arrange(RouteLayout.prepare(Arrays.asList(route), new RouteFinder(Collections.<RailLine>emptyList()), coverage), 12, null);
            // 駅の印は、駅に一番近い線の点に置きます。
            double best = Double.MAX_VALUE, centerX = 0, centerZ = 0;
            for (RouteLayout.Line line : layout.lines) for (int i = 0; i < line.x.length; i++) {
                double distance = RouteLayout.length(line.x[i] - stationX, line.z[i] - stationZ);
                if (distance < best) { best = distance; centerX = line.x[i]; centerZ = line.z[i]; }
            }
            assertTrue(each[1] + "から線まで " + best, best < RouteLayout.STEP);
            for (double zoom : new double[] {0.25, 1, 2}) {
                GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
                GL11.glClearColor(1, 1, 1, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                RoutePainter.begin();
                RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F4F0, 1);
                for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, centerX, centerZ, zoom, 6, WIDTH / 2, HEIGHT / 2, true, false);
                RoutePainter.end();
                BufferedImage image = read();
                ImageIO.write(image, "png", new File("build/test-output/switchback-" + each[1] + "-" + zoom + ".png"));
                int count = 0;
                for (int y = HEIGHT / 2 - 8; y <= HEIGHT / 2 + 8; y++) for (int x = WIDTH / 2 - 8; x <= WIDTH / 2 + 8; x++) if (near(image.getRGB(x, y), route.rgb())) count++;
                assertTrue(each[1] + " " + zoom + "倍の線の画素 " + count, count >= 36);
            }
        }
    }
    private static RailLine rail(int x0, int z0, int x1, int z1) { return new RailLine(x0, 64, z0, new String[] {"a"}, new float[][] {{0, 0, 0, x1 - x0, 0, z1 - z0}}); }
    private static Route route(int color, Object... stops) {
        Route result = new Route();
        result.setRgb(color);
        for (int i = 0; i < stops.length; i += 3) result.stops.add(new Route.Stop((String) stops[i], (Integer) stops[i + 1], (Integer) stops[i + 2], false));
        return result;
    }
}
