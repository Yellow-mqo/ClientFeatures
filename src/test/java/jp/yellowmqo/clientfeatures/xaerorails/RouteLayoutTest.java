package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RouteLayoutTest {
    private static Route route(String name, Object... stops) {
        Route result = new Route();
        result.name = name;
        for (int i = 0; i < stops.length; i += 3) result.stops.add(new Route.Stop((String) stops[i], ((Number) stops[i + 1]).doubleValue(), ((Number) stops[i + 2]).doubleValue(), false));
        return result;
    }
    @org.junit.Rule public org.junit.rules.TemporaryFolder temporary = new org.junit.rules.TemporaryFolder();
    private static RouteFinder rails(double[]... tracks) {
        List<RailLine> result = new ArrayList<RailLine>();
        for (double[] t : tracks) result.add(new RailLine((int) t[0], 64, (int) t[1], new String[] {"a"}, new float[][] {{0, 0, 0, (float) (t[2] - t[0]), 0, (float) (t[3] - t[1])}}));
        return new RouteFinder(result);
    }
    /** 画面での線の中心の位置を、ブロック数で返します。 */
    private static double[] shown(RouteLayout.Line line, int i, double width) { return new double[] {line.x[i] + line.ox[i] * width, line.z[i] + line.oz[i] * width}; }
    private static double shownAt(RouteLayout.Line line, double x, double width) {
        int best = 0;
        for (int i = 0; i < line.x.length; i++) if (Math.abs(line.x[i] - x) < Math.abs(line.x[best] - x)) best = i;
        return shown(line, best, width)[1];
    }
    private static RouteLayout.Line line(String stations, String built, int... stops) {
        Route route = new Route();
        List<Route.Stop> list = new ArrayList<Route.Stop>();
        for (String name : stations.split(",")) list.add(name.equals("*") ? new Route.Stop("", 0, 0, true) : new Route.Stop(name, 0, 0, false));
        RouteLayout.Line line = new RouteLayout.Line(route, list);
        line.stops = stops; line.built = new boolean[built.length()];
        for (int i = 0; i < built.length(); i++) line.built[i] = built.charAt(i) == '1';
        return line;
    }
    /** 来た向きへ戻る所では、折り返す点を省きません。 */
    @Test public void straighteningKeepsTheTipOfASwitchback() {
        for (double drift : new double[] {0, 0.0005, 0.01, 0.2}) {
            double[] points = new double[202];
            for (int i = 0; i <= 100; i++) { points[i * 2] = i <= 50 ? i * 3 : (100 - i) * 3; points[i * 2 + 1] = i <= 50 ? 0 : (i - 50) * 3 * drift; }
            int count = RoutePainter.straighten(points, 101);
            double tip = 0;
            for (int i = 0; i < count; i++) tip = Math.max(tip, points[i * 2]);
            assertEquals("ずれ " + drift, 150, tip, 1e-9);
            assertEquals("真っすぐな所の点は省きます " + drift, 3, count);
            assertTrue(RoutePainter.turns(points, 1));
        }
        assertFalse("直角の曲がりは分けません", RoutePainter.turns(new double[] {0, 0, 5, 0, 5, 5}, 1));
    }
    /** 隣り合う駅の間の9割以上に線路がある路線だけを、開通した区間のある路線とみなします。 */
    @Test public void onlyRoutesWithAWholeStationGapAreOpened() {
        assertTrue(RouteLayout.opened(Arrays.asList(line("A,B,C", "000001111111111000000", 0, 5, 15))));
        assertTrue("記録の抜けによる小さな切れ目は許します", RouteLayout.opened(Arrays.asList(line("A,B", "11111111101", 0, 10))));
        assertFalse("交差や並走で少し重なっただけです", RouteLayout.opened(Arrays.asList(line("A,B,C", "000111100000011110000", 0, 10, 20))));
        assertFalse("経由点までの区間は数えません", RouteLayout.opened(Arrays.asList(line("A,*,B", "11111000000", 0, 5, 10))));
        assertTrue("経由点を挟んでも駅の間で数えます", RouteLayout.opened(Arrays.asList(line("A,*,B", "11111111110", 0, 5, 10))));
        assertFalse(RouteLayout.opened(Arrays.asList(line("A", "1111", 2))));
        assertTrue("枝の線だけでも開通です", RouteLayout.opened(Arrays.asList(line("A,B", "00000", 0, 4), line("C,D", "11110", 0, 4))));
        assertTrue("環状の路線は始めの駅へ戻る区間も数えます", RouteLayout.opened(Arrays.asList(line("A,B", "0000011111", 0, 5, 9))));
    }
    @Test public void parallelRoutesStandSideBySideInTheirRealOrder() {
        // 登録の向きが逆の路線も、実際の左右の順番で並びます。
        RouteLayout layout = RouteLayout.create(Arrays.asList(route("A", "P", 0, 0, "Q", 1000, 0), route("B", "Q", 1000, 8, "P", 0, 8), route("C", "P", 0, 4, "Q", 1000, 4)),
            rails(new double[] {0, 0, 1000, 0}, new double[] {0, 8, 1000, 8}));
        for (double x : new double[] {100, 500, 900}) {
            double a = shownAt(layout.lines.get(0), x, 12), b = shownAt(layout.lines.get(1), x, 12), c = shownAt(layout.lines.get(2), x, 12);
            double[] order = {a, b, c}; Arrays.sort(order);
            assertEquals(a, order[0], 0); assertEquals(b, order[2], 0);
            assertEquals(12, order[1] - order[0], 0.5); assertEquals(12, order[2] - order[1], 0.5);
        }
        assertEquals("同じ名前の駅は1つにまとまります", 2, layout.stations.size());
        for (RouteLayout.Station station : layout.stations) { assertEquals(3, station.routes); assertTrue(station.terminal && station.built); }
    }
    /** 近くを離れて通る路線は、縮小しても相手へ引き寄せられず、動く量は重なる分だけです。 */
    @Test public void routesNeverMoveTowardsAnotherRoute() {
        Route first = route("A", "P", 0, 0, "Q", 4000, 0), second = route("B", "R", 0, 600, "S", 2000, 30, "T", 4000, 600);
        for (double width : new double[] {8, 16, 45, 90}) {
            RouteLayout layout = RouteLayout.arrange(RouteLayout.prepare(Arrays.asList(first, second), rails(), null), width, null);
            for (RouteLayout.Line line : layout.lines) for (int i = 0; i < line.x.length; i++)
                assertTrue(width + ": " + RouteLayout.length(line.ox[i], line.oz[i]), RouteLayout.length(line.ox[i], line.oz[i]) <= 1);
            RouteLayout.Line line = layout.lines.get(1);
            for (int i = 0; i < line.x.length; i++) assertTrue("相手から離れる向きにだけ動きます", line.oz[i] >= -0.001);
            assertEquals("離れた所では元の位置です", 0, line.oz[20], 0.001);
            // 折れ曲がらず、なめらかに戻ります。
            for (int i = 1; i < line.x.length; i++) assertEquals(line.oz[i - 1], line.oz[i], 0.2);
        }
    }
    /** 乗り場が少し離れた同名の駅は1つにし、離れた印を線でつなぎます。 */
    @Test public void distantPlatformsAreOneStationJoinedByALink() {
        List<Route> routes = Arrays.asList(route("A", "大宮", 0, 0, "Q", 3000, 0), route("B", "大宮", 0, 300, "R", 3000, 900), route("C", "大宮", 0, 800, "S", 3000, 1800));
        RouteLayout layout = RouteLayout.create(routes, rails());
        assertEquals("間の乗り場を介して1つになります", 4, layout.stations.size());
        for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals("大宮")) {
            assertEquals(3, station.routes);
            RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, 0.5, 6);
            assertEquals(3, mark.platforms.size()); assertEquals(2, mark.links.size());
            assertEquals("つなぐ線の上も駅です", 0, mark.distance(0, 75), 1);
            mark = RoutePainter.mark(station, 0, 0, 0.005, 6);
            assertEquals("縮小すると1つの印になります", 1, mark.platforms.size()); assertEquals(0, mark.links.size());
        }
        // 登録の順番が違っても、後の路線が間をつなげば1つになります。
        assertEquals(4, RouteLayout.create(Arrays.asList(routes.get(0), routes.get(2), routes.get(1)), rails()).stations.size());
    }
    /** 路線名は、線が画面の端以外に見えていれば画面の中に置きます。 */
    @Test public void routeNamesStayInsideTheScreen() {
        RouteLayout layout = RouteLayout.create(Arrays.asList(route("A", "P", -5000, 0, "Q", 5000, 0).copy(), route("B", "R", 300, -5000, "S", 300, 5000).copy(), route("C", "T", 5000, 100, "U", 5000, 900).copy()), rails());
        List<RouteLabels.Name> widths = new ArrayList<RouteLabels.Name>();
        for (RouteLayout.Line line : layout.lines) for (RouteLayout.Caption caption : line.captions) widths.add(new RouteLabels.Name(line, caption, 120));
        RouteLabels.View view = new RouteLabels.View(0, 0, 1, 6, 400, 200, true);
        List<RouteLabels.Label> labels = RouteLabels.place(view, layout, widths, 20, 6, Collections.<RouteLabels.Label>emptyList());
        assertEquals("画面の外の路線には付けません", 2, labels.size());
        for (RouteLabels.Label label : labels) {
            double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy;
            assertEquals("記号と名前の1組です", 120, label.width, 0); assertTrue(x >= -400 && x + 120 <= 400 && y >= -200 && y + 20 <= 200);
        }
        // 少し動かしても、同じ場所に付けたままにします。
        List<RouteLabels.Label> moved = RouteLabels.place(new RouteLabels.View(3, 2, 1, 6, 400, 200, true), layout, widths, 20, 6, labels);
        for (int i = 0; i < 2; i++) { assertEquals(labels.get(i).point, moved.get(i).point); assertEquals(labels.get(i).side, moved.get(i).side); }
        // 記号と名前の1組が入らないときは、記号だけにせず隠します。
        assertTrue(RouteLabels.place(new RouteLabels.View(300, 1000, 1, 6, 50, 200, true), layout, widths, 20, 6, labels).isEmpty());
        RouteLabels.View narrow = new RouteLabels.View(300, 1000, 1, 6, 140, 200, true);
        assertEquals(1, RouteLabels.place(narrow, layout, widths, 20, 6, labels).size());
        narrow.blocked.add(new double[] {-140, -200, 140, 200});
        assertTrue(RouteLabels.place(narrow, layout, widths, 20, 6, labels).isEmpty());
    }
    /** 線路のない区間を描かないときは、描いていない路線が印の形・路線の数・線のすき間に影響しません。 */
    @Test public void marksUseOnlyTheDrawnRoutes() {
        Route first = route("A", "P", 0, 0, "Q", 3000, 0), hidden = route("B", "P", 0, 100, "Q", 3000, 100), last = route("C", "P", 0, 8, "Q", 3000, 8);
        List<RouteLayout.Line> prepared = RouteLayout.prepare(Arrays.asList(first, hidden, last), rails(new double[] {0, 0, 3000, 0}, new double[] {0, 8, 3000, 8}), null);
        RouteLayout.Line unbuilt = prepared.get(1);
        Arrays.fill(unbuilt.built, false);
        RouteLayout all = RouteLayout.arrange(prepared, 6, null, true), drawn = RouteLayout.arrange(prepared, 6, null, false);
        assertEquals(2, all.stations.size()); assertEquals(2, drawn.stations.size());
        for (RouteLayout.Station station : all.stations) { assertEquals(3, station.routes); assertSame(station, station.whole); }
        for (RouteLayout.Station station : drawn.stations) {
            assertEquals(2, station.routes); assertFalse(station.lines.contains(drawn.lines.get(1)));
            assertEquals("右クリックメニューには、描いていない路線も並べます", 3, station.whole.lines.size());
            RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, 1, 6);
            assertEquals(1, mark.platforms.size()); assertEquals(0, mark.links.size()); assertTrue(mark.size() < 12);
        }
        // 間に描かない路線があっても、描く路線の間は空けません。
        for (RouteLayout.Line line : prepared) line.built = line.built.clone();
        Route middle = route("D", "P", 0, 4, "Q", 3000, 4);
        prepared = RouteLayout.prepare(Arrays.asList(first, middle, last), rails(new double[] {0, 0, 3000, 0}, new double[] {0, 8, 3000, 8}), null);
        Arrays.fill(prepared.get(1).built, false);
        drawn = RouteLayout.arrange(prepared, 12, null, false);
        assertEquals(12, shownAt(drawn.lines.get(2), 1500, 12) - shownAt(drawn.lines.get(0), 1500, 12), 0.5);
        all = RouteLayout.arrange(prepared, 12, null, true);
        assertEquals(24, shownAt(all.lines.get(2), 1500, 12) - shownAt(all.lines.get(0), 1500, 12), 0.5);
        // どの路線も描かない駅は、印を出しません。
        for (RouteLayout.Line line : prepared) Arrays.fill(line.built, false);
        assertTrue(RouteLayout.arrange(prepared, 12, null, false).stations.isEmpty());
    }
    private static List<RouteLabels.Label> labels(RouteLayout layout, RouteLabels.View view) {
        List<RouteLabels.Name> names = new ArrayList<RouteLabels.Name>();
        for (RouteLayout.Line line : layout.lines) for (RouteLayout.Caption caption : line.captions) names.add(new RouteLabels.Name(line, caption, 80));
        return RouteLabels.place(view, layout, names, 20, 6, Collections.<RouteLabels.Label>emptyList());
    }
    /** 画面の端にしか見えていない路線には、名前を出しません。余白があれば、ほかの線に重ねません。 */
    @Test public void routeNamesAvoidTheEdgeAndOtherLines() {
        RouteLayout one = RouteLayout.create(Arrays.asList(route("A", "P", 0, -5000, "Q", 0, 5000)), rails());
        for (double camera : new double[] {0, 300, 375}) {
            List<RouteLabels.Label> found = labels(one, new RouteLabels.View(camera, 0, 1, 6, 400, 400, true));
            assertEquals(camera + "", camera > 360 ? 0 : 1, found.size());
            for (RouteLabels.Label label : found) {
                RouteLabels.View view = new RouteLabels.View(camera, 0, 1, 6, 400, 400, true);
                double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy;
                assertTrue(x >= -360 && x + 80 <= 360 && y >= -360 && y + 20 <= 360);
            }
        }
        // 右側には25ピクセルおきの線が並び、左側は空いています。
        List<Route> routes = new ArrayList<Route>();
        for (int i = 0; i < 12; i++) routes.add(route("L" + i, "P" + i, i * 25, -5000, "Q" + i, i * 25, 5000));
        RouteLayout many = RouteLayout.create(routes, rails());
        RouteLabels.View view = new RouteLabels.View(0, 0, 1, 2, 400, 400, true);
        List<RouteLabels.Name> first = Arrays.asList(new RouteLabels.Name(many.lines.get(0), many.lines.get(0).captions.get(0), 80));
        RouteLabels.Label label = RouteLabels.place(view, many, first, 20, 6, Collections.<RouteLabels.Label>emptyList()).get(0);
        assertTrue("空いている左側に置きます", view.x(label.line, label.point) + label.dx + 80 < 0);
    }
    /** 中央だけ両側をほかの路線に挟まれているときは、その外側へ離さず、線に沿って空いた場所へ移します。 */
    @Test public void routeNamesStayNextToTheirOwnLine() {
        RouteLayout layout = RouteLayout.create(Arrays.asList(route("A", "P", 0, -5000, "Q", 0, 5000), route("B", "R", 14, -120, "S", 14, 120), route("C", "T", -14, -120, "U", -14, 120)), rails());
        RouteLabels.View view = new RouteLabels.View(0, 0, 1, 2, 400, 400, true);
        List<RouteLabels.Name> names = Arrays.asList(new RouteLabels.Name(layout.lines.get(0), layout.lines.get(0).captions.get(0), 80));
        RouteLabels.Label label = RouteLabels.place(view, layout, names, 20, 6, Collections.<RouteLabels.Label>emptyList()).get(0);
        double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy;
        double[] nearest = new double[3];
        for (int k = 0; k < 3; k++) {
            RouteLayout.Line line = layout.lines.get(k);
            nearest[k] = Double.MAX_VALUE;
            for (int i = 0; i < line.x.length; i++)
                nearest[k] = Math.min(nearest[k], Math.hypot(Math.max(0, Math.max(x - view.x(line, i), view.x(line, i) - x - 80)), Math.max(0, Math.max(y - view.y(line, i), view.y(line, i) - y - 20))));
        }
        assertTrue("自分の線までの距離 " + nearest[0], nearest[0] > 0 && nearest[0] < 12);
        assertTrue("ほかの線より自分の線に近い場所です", nearest[0] < nearest[1] && nearest[0] < nearest[2]);
    }
    /** 地図を少しずつ動かしても、路線名は線に対して動きません。置き直すのは、画面の端に来たときとほかの名前に重なったときだけです。 */
    @Test public void routeNamesDoNotShakeWhileMoving() {
        RouteCatalog catalog = RouteCatalog.get();
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("shake"));
        for (RouteCatalog.Entry entry : catalog.entries) book.add(entry, RouteAlignment.PRESET);
        List<RouteLayout.Line> prepared = RouteLayout.prepare(book.visibleCopies(), rails(), new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList()));
        for (double scale : new double[] {0.03, 0.15}) {
            double width = 6;
            RouteLayout layout = RouteLayout.arrange(prepared, RouteLayout.width(RouteLayout.level(width / scale)), null, true);
            RouteLayout.Station center = layout.stations.stream().filter(station -> station.stop.name.equals("新宿")).findFirst().get();
            List<RouteLabels.Name> names = new ArrayList<RouteLabels.Name>();
            for (RouteLayout.Line line : layout.lines) for (RouteLayout.Caption caption : line.captions) names.add(new RouteLabels.Name(line, caption, 24 + caption.name.length() * 18));
            List<RouteLabels.Label> previous = Collections.<RouteLabels.Label>emptyList();
            int moved = 0, total = 0, ends = 0;
            for (int step = 0; step < 120; step++) {
                RouteLabels.View view = new RouteLabels.View(center.x(0) + step * 1.3 / scale, center.z(0) + step * 0.7 / scale, scale, width, 800, 450, true);
                List<RouteLabels.Label> labels = RouteLabels.place(view, layout, names, 24, 7, previous);
                for (RouteLabels.Label label : labels) {
                    for (RouteLabels.Label before : previous) if (before.name.same(label.name)) { total++; if (before.line != label.line || before.point != label.point || before.dx != label.dx || before.dy != label.dy) moved++; }
                    if (!label.line.route.loop && Math.min(label.point - label.name.caption.from, label.name.caption.to - label.point) * RouteLayout.STEP * scale < Math.min(label.width * 0.75, (label.name.caption.to - label.name.caption.from) * RouteLayout.STEP * scale * 0.3) - 1) ends++;
                }
                previous = labels;
            }
            System.out.println("Shake at " + scale + ": " + moved + " of " + total + ", ends " + ends);
            // 回数は路線の並びでも少し変わります(0.03倍で0.98%と1.09%)。揺れを直す前は、0.03倍で約12%でした。
            assertTrue(scale + ": " + moved + " / " + total, total > 1000 && moved < total * 0.02);
        }
    }
    /** 両端が見えている路線では、名前を端の近くに置きません。端しか見えていなければ、そこに置きます。 */
    @Test public void routeNamesStayAwayFromTheEnds() {
        RouteLayout layout = RouteLayout.create(Arrays.asList(route("A", "P", 0, 0, "Q", 600, 0)), rails());
        List<RouteLabels.Name> names = Arrays.asList(new RouteLabels.Name(layout.lines.get(0), layout.lines.get(0).captions.get(0), 80));
        for (double camera = -200; camera <= 800; camera += 50) {
            RouteLabels.View view = new RouteLabels.View(camera, 0, 1, 6, 400, 400, true);
            // 見えている中央の部分が駅名で埋まらない限り、端から80ピクセル以上内側です。
            RouteLabels.Label label = RouteLabels.place(view, layout, names, 20, 6, Collections.<RouteLabels.Label>emptyList()).get(0);
            double x = layout.lines.get(0).x[label.point];
            if (camera >= -100 && camera <= 700) assertTrue(camera + ": " + x, x >= 80 && x <= 520);
        }
        RouteLabels.View view = new RouteLabels.View(-300, 0, 1, 6, 400, 400, true);
        assertEquals("端しか見えないときは、端に置きます", 1, RouteLabels.place(view, layout, names, 20, 6, Collections.<RouteLabels.Label>emptyList()).size());
    }
    /** 実際の距離が近い乗り場は、拡大しても1つの細長い印のままです。 */
    @Test public void nearPlatformsStayOneLongMarkWhenZoomedIn() {
        List<Route> routes = Arrays.asList(route("A", "大宮", 0, 0, "Q", 3000, 0), route("B", "大宮", 0, 120, "R", 3000, 120), route("C", "大宮", 0, 240, "S", 3000, 240), route("D", "大宮", 0, 700, "T", 3000, 700));
        RouteLayout layout = RouteLayout.create(routes, rails());
        RouteLayout.Station station = layout.stations.stream().filter(each -> each.stop.name.equals("大宮")).findFirst().get();
        for (double scale : new double[] {0.25, 1, 4, 16}) {
            RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, scale, 6);
            assertEquals(scale + "", 2, mark.platforms.size()); assertEquals("離れた乗り場だけを細い線でつなぎます", 1, mark.links.size());
            assertEquals(240 * scale, mark.size(), 14); assertEquals(0, mark.halfX(), 1);
        }
        // 1直線に並ばない乗り場へは、同じ太さの枝を伸ばします。
        layout = RouteLayout.create(Arrays.asList(route("A", "大宮", 0, 0, "Q", 3000, 0), route("B", "大宮", 0, 200, "R", 3000, 200), route("C", "大宮", 150, 100, "S", 150, 3000)), rails());
        station = layout.stations.stream().filter(each -> each.stop.name.equals("大宮")).findFirst().get();
        RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, 2, 6);
        assertEquals(0, mark.links.size());
        for (int i = 0; i < station.lines.size(); i++) assertEquals("どの乗り場も印の上です", 0, mark.distance(station.x(i) * 2 + station.ox(i) * 6, station.z(i) * 2 + station.oz(i) * 6), 5);
    }
    /** 拡大率が変わらない間は、地図の位置を画面のピクセルに揃えます。 */
    @Test public void cameraMovesByWholePixels() {
        double scale = 0.37;
        double[] camera = MapCamera.steady(new double[] {1234.5678, -987.654, scale}, scale);
        assertEquals(Math.rint(camera[0] * scale), camera[0] * scale, 1e-6); assertEquals(Math.rint(camera[1] * scale), camera[1] * scale, 1e-6);
        assertTrue(Math.abs(camera[0] - 1234.5678) * scale <= 0.5001 && Math.abs(camera[1] + 987.654) * scale <= 0.5001);
        double[] moving = {1234.5678, -987.654, scale};
        assertSame("拡大の動きの途中では揃えません", moving, MapCamera.steady(moving, 0.36));
    }
    /** 枝の線は、本線の名前が画面に入らないときだけ、同じ名前を1か所に付けます。 */
    @Test public void branchesShareTheNameOfTheirRoute() {
        Route route = route("A", "P", -5000, 0, "Q", 5000, 0);
        route.name = "本線";
        Route.Part part = part(Route.Kind.BRANCH, 0, 0, 0, 5000);
        part.points.set(1, new Route.Stop("R", 0, 5000, false));
        route.parts.add(part);
        RouteLayout layout = RouteLayout.create(Arrays.asList(route.copy()), rails());
        assertEquals(2, layout.lines.size());
        List<RouteLabels.Name> names = new ArrayList<RouteLabels.Name>();
        for (RouteLayout.Line line : layout.lines) for (RouteLayout.Caption caption : line.captions) { assertEquals("本線", caption.name); names.add(new RouteLabels.Name(line, caption, 80)); }
        List<RouteLabels.Label> labels = RouteLabels.place(new RouteLabels.View(0, 0, 1, 6, 400, 200, true), layout, names, 20, 6, Collections.<RouteLabels.Label>emptyList());
        assertEquals(1, labels.size()); assertEquals(0, labels.get(0).line.part);
        labels = RouteLabels.place(new RouteLabels.View(0, 2000, 1, 6, 400, 200, true), layout, names, 20, 6, labels);
        assertEquals(1, labels.size()); assertEquals(1, labels.get(0).line.part);
    }
    private static Route.Part part(Route.Kind kind, double... points) {
        Route.Part result = new Route.Part(kind);
        for (int i = 0; i < points.length; i += 2) result.points.add(new Route.Stop("", points[i], points[i + 1], true));
        return result;
    }
    /** 指定したxに一番近い点のzです。 */
    private static double at(RouteLayout.Line line, double x) {
        int best = 0;
        for (int i = 0; i < line.x.length; i++) if (Math.abs(line.x[i] - x) < Math.abs(line.x[best] - x)) best = i;
        return line.z[best];
    }
    @Test public void doubleSpansPutTheLineBetweenThePairAndSplitSpansDrawEachTrack() {
        RouteFinder rails = rails(new double[] {0, 0, 2000, 0}, new double[] {2000, 8, 0, 8});
        Route route = route("A", "P", 0, 0, "Q", 2000, 0);
        assertEquals("加える前は、たどった線路に沿います", 0, at(RouteLayout.create(Arrays.asList(route), rails).lines.get(0), 1000), 0.01);
        // 複線: 対の線路(向きは逆)との中間に線を描きます。
        Route.Span span = new Route.Span(null, Route.Lane.DOUBLE);
        span.tracks.add(part(Route.Kind.TRACK, 0, 8, 2000, 8));
        route.spans.add(span);
        RouteLayout.Line line = RouteLayout.create(Arrays.asList(route), rails).lines.get(0);
        for (double x : new double[] {100, 1000, 1900}) assertEquals(4, at(line, x), 0.05);
        assertEquals(1, line.tracks.size()); assertEquals(Route.Lane.DOUBLE, line.tracks.get(0).lane);
        // たどる線路と対の線路の両方を加えても、2本の中間です。
        span.tracks.add(0, part(Route.Kind.TRACK, 0, 0, 2000, 0));
        assertEquals(4, at(RouteLayout.create(Arrays.asList(route), rails).lines.get(0), 1000), 0.05);
        span.tracks.remove(0);
        // 区間を分けると、どちらの区間も同じ種類と線路です。
        assertEquals(0, route.cut(0.5)); assertEquals(2, route.spans.size());
        assertEquals(1000, route.spans.get(0).end.x, 0.01); assertEquals(Route.Lane.DOUBLE, route.spans.get(1).lane); assertEquals(1, route.spans.get(0).tracks.size()); assertEquals(1, route.spans.get(1).tracks.size());
        assertEquals("区間の境のすぐ近くでは分けません", -1, route.cut(0.5));
        route.spans.get(1).lane = Route.Lane.SINGLE;
        line = RouteLayout.create(Arrays.asList(route), rails).lines.get(0);
        assertEquals(4, at(line, 500), 0.05); assertEquals(0, at(line, 1500), 0.05);
        // 上下線分離: 加えた線路にも同じ色の線を描きます。
        route.spans.clear(); span.lane = Route.Lane.SPLIT; route.spans.add(span);
        RouteLayout layout = RouteLayout.create(Arrays.asList(route), rails);
        assertEquals(2, layout.lines.size());
        assertEquals(0, at(layout.lines.get(0), 1000), 0.05); assertEquals(8, at(layout.lines.get(1), 1000), 0.05);
        assertSame(layout.lines.get(0).route, layout.lines.get(1).route);
    }
    /** 端の駅の印を、並ぶ乗換駅に合わせて内側へずらしたときは、印より外の線を描きません。 */
    @Test public void linesStopAtTheTerminalMarkMovedInward() {
        RouteFinder rails = rails(new double[] {0, 0, 2000, 0}, new double[] {100, 20, 2000, 20});
        Route first = route("A", "P", 0, 0, "Q", 2000, 0), second = route("B", "P", 100, 20, "R", 2000, 20);
        RouteLayout layout = RouteLayout.create(Arrays.asList(first, second), rails);
        RouteLayout.Line line = layout.lines.get(0);
        assertTrue("" + line.drawFrom, line.drawFrom * RouteLayout.STEP > 50);
        RouteLayout.Station station = null;
        for (RouteLayout.Station each : layout.stations) if (each.stop.name.equals("P")) station = each;
        int at = station.lines.indexOf(line);
        assertEquals("印の位置から描きます", line.drawFrom, station.marks[at], 1e-9);
        assertTrue("もう一方の端は描きます", line.drawTo >= line.x.length - 1);
        // 印をずらさない路線は切りません。
        for (RouteLayout.Line each : RouteLayout.create(Arrays.asList(route("L", "P", 0, 0, "Q", 1000, 0, "R", 1000, 1000)), rails()).lines) assertEquals(0, each.drawFrom, 0);
    }
    @Test public void oldCenterTracksBecomeADoubleSpan() {
        Route route = route("A", "P", 0, 0, "Q", 1000, 0, "R", 2000, 0);
        route.parts.add(part(Route.Kind.CENTER, 500, 0, 1500, 0)); route.parts.add(part(Route.Kind.CENTER, 500, 8, 1500, 8));
        route.parts.add(part(Route.Kind.ONLY, 0, 8, 400, 8));
        assertTrue(route.repair());
        assertTrue(route.dropped); assertTrue(route.parts.isEmpty());
        assertEquals(3, route.spans.size());
        assertEquals(Route.Lane.SINGLE, route.spans.get(0).lane); assertEquals(Route.Lane.DOUBLE, route.spans.get(1).lane); assertEquals(Route.Lane.SINGLE, route.spans.get(2).lane);
        assertEquals("同じ所から始まる線路は1つの区間にまとめます", 2, route.spans.get(1).tracks.size());
        assertEquals(500, route.spans.get(0).end.x, 0.01); assertEquals(1500, route.spans.get(1).end.x, 0.01); assertNull(route.spans.get(2).end);
        RouteLayout.Line line = RouteLayout.create(Arrays.asList(route), rails(new double[] {0, 0, 2000, 0}, new double[] {0, 8, 2000, 8})).lines.get(0);
        assertEquals(4, at(line, 1000), 0.05); assertEquals(0, at(line, 200), 0.05); assertEquals(0, at(line, 1800), 0.05);
    }
    @Test public void branchLeavesTheMainLineInTheSameColour() {
        RouteFinder rails = rails(new double[] {0, 0, 1000, 0}, new double[] {1000, 0, 2000, 0}, new double[] {1000, 0, 1400, 150}, new double[] {1400, 150, 2000, 400});
        Route route = route("A", "P", 0, 0, "Q", 2000, 0);
        Route.Part branch = part(Route.Kind.BRANCH, 900, 0, 2000, 400);
        branch.points.set(1, new Route.Stop("R", 2000, 400, false));
        route.parts.add(branch);
        RouteLayout layout = RouteLayout.create(Arrays.asList(route), rails);
        assertEquals(2, layout.lines.size());
        RouteLayout.Line line = layout.lines.get(1);
        assertSame(layout.lines.get(0).route, line.route);
        assertEquals(0, line.z[0], 0.05); assertEquals(400, line.z[line.z.length - 1], 0.05); assertTrue(line.built[line.x.length / 2]);
        for (RouteLayout.Line each : layout.lines) for (float offset : each.oz) assertEquals("本線と分岐は横に並べません", 0, offset, 0.001);
        assertEquals(3, layout.stations.size());
        for (RouteLayout.Station station : layout.stations) assertEquals(1, station.routes);
    }
    @Test public void parallelRoutesSeparateWhenZoomedInAndWhileEditing() {
        RouteFinder rails = rails(new double[] {0, 0, 2000, 0}, new double[] {0, 8, 2000, 8});
        Route first = route("A", "P", 0, 0, "Q", 2000, 0), second = route("B", "P", 0, 8, "Q", 2000, 8);
        List<RouteLayout.Line> prepared = RouteLayout.prepare(Arrays.asList(first.copy(), second.copy()), rails, null);
        RouteLayout wide = RouteLayout.arrange(prepared, 10, null);
        assertEquals("重なる分だけ離します", 10, shownAt(wide.lines.get(1), 1000, 10) - shownAt(wide.lines.get(0), 1000, 10), 0.2);
        for (RouteLayout layout : new RouteLayout[] {RouteLayout.arrange(prepared, 6, null), RouteLayout.arrange(prepared, 20, second), RouteLayout.arrange(prepared, 20, first)}) {
            assertEquals(0, at(layout.lines.get(0), 1000), 0.05); assertEquals(8, at(layout.lines.get(1), 1000), 0.05);
        }
        for (float offset : RouteLayout.arrange(prepared, 6, null).lines.get(1).oz) assertEquals("重ならなければ動かしません", 0, offset, 0.001);
        for (float offset : RouteLayout.arrange(prepared, 20, second).lines.get(1).oz) assertEquals("編集中の路線は動かしません", 0, offset, 0.001);
        assertEquals(0, RouteLayout.level(1)); assertEquals(RouteLayout.LEVELS - 1, RouteLayout.level(1e6));
        for (double width : new double[] {1, 5, 77}) assertTrue(RouteLayout.width(RouteLayout.level(width)) >= width * 0.999);
    }
    @Test public void clicksSnapToTheNearestTrack() {
        List<RailLine> lines = Arrays.asList(new RailLine(0, 64, 0, new String[] {"a"}, new float[][] {{0, 0, 0, 100, 0, 0}}), new RailLine(0, 64, 4, new String[] {"a"}, new float[][] {{0, 0, 0, 100, 0, 0}}));
        assertArrayEquals(new double[] {50, 4}, RouteEditPoints.snap(lines, 50, 3, 10), 0.001);
        assertArrayEquals(new double[] {50, 0}, RouteEditPoints.snap(lines, 50, 1.5, 10), 0.001);
        assertNull(RouteEditPoints.snap(lines, 50, 30, 10));
    }
    @Test public void crossingRoutesAndUnbuiltSectionsKeepTheirOwnShape() {
        RouteLayout layout = RouteLayout.create(Arrays.asList(route("A", "P", 0, 0, "Q", 1000, 0, "R", 2000, 0), route("B", "S", 500, -500, "T", 500, 500)),
            rails(new double[] {0, 0, 1000, 0}, new double[] {500, -500, 500, 500}));
        for (RouteLayout.Line line : layout.lines) for (float offset : line.oz) assertEquals(0, offset, 0.001);
        RouteLayout.Line line = layout.lines.get(0);
        assertTrue(line.built[line.stops[0]]); assertFalse(line.built[line.stops[1]]);
        for (RouteLayout.Station station : layout.stations) assertEquals(station.stop.name, !"R".equals(station.stop.name), station.built);
    }
    @Test public void sameNameFarAwayIsAnotherStation() {
        RouteLayout layout = RouteLayout.create(Arrays.asList(route("A", "本町", 0, 0, "Q", 1000, 0), route("B", "本町", 5000, 0, "R", 6000, 0)), rails());
        assertEquals(4, layout.stations.size());
    }
    /** 縮小するほど名前を減らし、乗り換えの多い駅を先に残します。 */
    @Test public void namesThinOutInStagesWhenZoomedOut() {
        int previous = Integer.MAX_VALUE;
        for (double scale : new double[] {0.4, 0.1, 0.05, 0.025, 0.012}) {
            List<LabelLayout.Label> labels = new ArrayList<LabelLayout.Label>();
            for (int i = 0; i < 900; i++) {
                int routes = i % 30 == 0 ? 5 : i % 6 == 0 ? 2 : 1;
                LabelLayout.Label label = new LabelLayout.Label(i % 30 * 1200 * scale, i / 30 * 1200 * scale, 58, 20, 6, routes * 4);
                StationNames.thin(label, routes, scale, 2);
                if (StationNames.named(routes, false, scale, 2)) labels.add(label);
            }
            new LabelLayout(labels).place(labels);
            int shown = 0, major = 0;
            for (LabelLayout.Label label : labels) {
                if (!label.visible) continue;
                shown++; if (label.priority == 20) major++;
                if (scale < 0.1) assertFalse("縮小中は引き出し線を使いません", label.leader);
            }
            assertTrue(scale + ": " + shown, shown <= previous && shown > 0); previous = shown;
            if (scale >= 0.1) assertEquals(scale + "", 30, major);
        }
        assertTrue("一番縮小したとき " + previous, previous < 60);
    }
    @Test public void labelsNeverOverlapAndMoveAwayFromEachOther() {
        Random random = new Random(1);
        List<LabelLayout.Label> labels = new ArrayList<LabelLayout.Label>();
        for (int i = 0; i < 400; i++) labels.add(new LabelLayout.Label(random.nextInt(1600) - 800, random.nextInt(900) - 450, 20 + random.nextInt(60), 10, 6, i % 5));
        LabelLayout layout = new LabelLayout(labels);
        layout.addLine(-800, 0, 800, 0);
        layout.place(labels);
        int shown = 0;
        for (int i = 0; i < labels.size(); i++) {
            LabelLayout.Label a = labels.get(i);
            if (!a.visible) continue;
            shown++;
            for (int k = 0; k < i; k++) {
                LabelLayout.Label b = labels.get(k);
                if (b.visible) assertFalse(a.x + a.dx < b.x + b.dx + b.width && b.x + b.dx < a.x + a.dx + a.width && a.y + a.dy < b.y + b.dy + b.height && b.y + b.dy < a.y + a.dy + a.height);
            }
        }
        assertTrue("表示した数 " + shown, shown > 250);
        // 線の上の駅では、線に重ならない上下の位置を選びます。
        LabelLayout.Label single = new LabelLayout.Label(0, 0, 60, 10, 6, 0);
        layout = new LabelLayout(Collections.singletonList(single)); layout.addLine(-200, 0, 200, 0); layout.place(Collections.singletonList(single));
        assertTrue(single.visible && (single.dy > 0 || single.dy + single.height < 0));
    }
}
