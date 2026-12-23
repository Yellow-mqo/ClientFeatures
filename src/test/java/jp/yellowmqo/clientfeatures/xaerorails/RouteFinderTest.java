package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** 隣の線路をたどらないことを、並走・分岐・折り返しなどの配線を作って確認します。 */
public class RouteFinderTest {
    private final List<RailLine> rails = new ArrayList<RailLine>();

    /** 折れ線を、RTMの線路と同じように短い線路へ区切って敷きます。 */
    private void track(double... points) { trackAt(64, points); }
    private void trackAt(int y, double... points) {
        for (int i = 2; i < points.length; i += 2) {
            double x0 = points[i - 2], z0 = points[i - 1], dx = points[i] - x0, dz = points[i + 1] - z0;
            int count = (int) Math.ceil(Math.hypot(dx, dz) / 40);
            for (int k = 0; k < count; k++) {
                double a = (double) k / count, b = (k + 1.0) / count;
                int x = (int) Math.floor(x0 + dx * a), z = (int) Math.floor(z0 + dz * a);
                float[] path = {(float) (x0 + dx * a - x), 0, (float) (z0 + dz * a - z), (float) (x0 + dx * b - x), 0, (float) (z0 + dz * b - z)};
                // 敷いた向きは揃っていないため、交互に逆向きにします。
                if (k % 2 == 1) path = new float[] {path[3], 0, path[5], path[0], 0, path[2]};
                rails.add(new RailLine(x, y, z, new String[] {"a"}, new float[][] {path}));
            }
        }
    }
    private static Route.Stop station(String name, double x, double z) { return new Route.Stop(name, x, z, false); }
    private static Route.Stop via(double x, double z) { return new Route.Stop("", x, z, true); }
    private List<RouteFinder.Segment> find(boolean loop, Route.Stop... stops) { return new RouteFinder(rails).find(Arrays.asList(stops), loop); }
    private static double length(RouteFinder.Segment segment) {
        double result = 0;
        for (int i = 2; i < segment.points.length; i += 2) result += Math.hypot(segment.points[i] - segment.points[i - 2], segment.points[i + 1] - segment.points[i - 1]);
        return result;
    }
    /** 指定した範囲のxで、通った線路のzを返します。 */
    private static Set<Long> tracks(List<RouteFinder.Segment> segments, double from, double to) {
        Set<Long> result = new TreeSet<Long>();
        for (RouteFinder.Segment segment : segments) for (int i = 0; i < segment.points.length; i += 2)
            if (segment.points[i] >= from && segment.points[i] <= to) result.add(Math.round(segment.points[i + 1]));
        return result;
    }

    @Test public void quadrupleTrackStaysOnOneTrackEvenWhenWaypointsSitOnOthers() {
        for (int z = 0; z < 20; z += 5) track(0, z, 2000, z);
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), station("B", 500, 15), station("C", 1000, 5), station("D", 1500, 10), station("E", 1990, 0));
        assertEquals(4, found.size());
        for (RouteFinder.Segment segment : found) assertTrue(segment.built);
        assertEquals("途中で隣の線路へ移りません", 1, tracks(found, 0, 2000).size());
    }
    @Test public void parallelLineThatLeavesLaterIsNotFollowed() {
        // zが0の路線は途中で北へ離れ、zが8の路線だけが次の駅へ続きます。途中の駅の印は別の路線の線路の真上にあります。
        track(0, 0, 1000, 0, 1400, -300, 2000, -900);
        track(0, 8, 1000, 8, 2000, 8);
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), station("B", 500, 0), station("C", 900, 0), station("D", 1900, 8));
        for (RouteFinder.Segment segment : found) assertTrue(segment.built);
        assertEquals("最初から、最後まで続く線路を選びます", Collections.singleton(8L), tracks(found, 0, 2000));
        found = find(false, station("A", 10, 8), station("B", 500, 8), station("C", 900, 8), station("N", 2000, -900));
        assertEquals(Collections.singleton(0L), tracks(found, 0, 990));
    }
    @Test public void crossoversDoNotPullTheRouteToTheNeighbouringTrack() {
        // 隣の線路の真上に駅の印があり、渡り線でいつでも移れる配線です。
        track(0, 0, 2000, 0); track(0, 10, 100, 10, 2000, 10);
        for (int x = 200; x < 1800; x += 200) { track(x, 0, x + 20, 10); }
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), via(60, 0), station("B", 700, 10), station("C", 1300, 0), via(1950, 0), station("D", 1990, 0));
        assertEquals(Collections.singleton(0L), tracks(found, 0, 2000));
    }
    @Test public void parallelLineIsNotUsedWhenTheOwnTrackEnds() {
        track(0, 0, 600, 0);
        track(0, 100, 2000, 100);
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), station("B", 500, 0), station("C", 1500, 0));
        assertTrue(found.get(0).built);
        assertFalse("離れた別の路線をたどらず、線路のない区間にします", found.get(1).built);
        assertEquals(4, found.get(1).points.length);
    }
    @Test public void branchFollowsTheOrderOfStationsAndNeverTurnsSharply() {
        track(0, 0, 1000, 0, 2000, 0);
        track(1000, 0, 1300, 150, 1400, 300, 1400, 1000);
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), station("B", 800, 0), station("C", 1400, 900));
        assertTrue(found.get(0).built && found.get(1).built);
        assertTrue(tracks(found, 1001, 1390).stream().allMatch(z -> z > 0));
        // 分岐の先同士は鋭角なので、本線で折り返さない限り直接は進めません。
        found = find(false, station("D", 1900, 0), station("C", 1400, 900));
        assertFalse(found.get(0).built);
    }
    @Test public void viaPointSelectsTheTrackAndStationsAllowReversal() {
        track(0, 0, 100, 0); track(100, 0, 200, 0, 800, 0, 900, 0);
        track(100, 0, 200, 60, 800, 60, 900, 0);
        track(900, 0, 1000, 0);
        assertFalse(tracks(find(false, station("A", 5, 0), station("B", 990, 0)), 300, 700).contains(60L));
        assertEquals(Collections.singleton(60L), tracks(find(false, station("A", 5, 0), via(500, 60), station("B", 990, 0)), 300, 700));
        // 終点の手前へ戻る路線は、駅で向きを変えます。
        List<RouteFinder.Segment> reversed = find(false, station("A", 5, 0), station("B", 990, 0), station("C", 600, 0));
        assertTrue(reversed.get(1).built); assertEquals(390, length(reversed.get(1)), 5);
    }
    @Test public void shortGapsAreBridgedButLongGapsAndOtherHeightsAreNot() {
        track(0, 0, 400, 0); track(410, 0, 800, 0); track(900, 0, 1200, 0);
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), station("B", 700, 0), station("C", 1100, 0));
        assertTrue(found.get(0).built); assertFalse(found.get(1).built);
        rails.clear();
        track(0, 0, 400, 0); trackAt(80, 400, 0, 800, 0);
        assertFalse(find(false, station("A", 10, 0), station("B", 700, 0)).get(0).built);
    }
    @Test public void searchResumesAfterAnUnbuiltSection() {
        track(0, 0, 500, 0); track(1500, 0, 3000, 0);
        List<RouteFinder.Segment> found = find(false, station("A", 10, 0), station("B", 490, 0), station("C", 1000, 0), station("D", 1510, 0), station("E", 2900, 0));
        boolean[] expected = {true, false, false, true};
        for (int i = 0; i < 4; i++) assertEquals("区間" + i, expected[i], found.get(i).built);
        assertFalse(new RouteFinder(Collections.<RailLine>emptyList()).find(Arrays.asList(station("A", 0, 0), station("B", 9, 0)), false).get(0).built);
    }
    /** 通り道の途中の分岐と合流だけを見つけ、交差・隣の線路・重ねて置いた線路は数えません。 */
    @Test public void junctionsAreFoundOnTheRoute() {
        track(0, 0, 400, 0); track(400, 0, 800, 0); track(800, 0, 1200, 0);
        track(400, 0, 480, 8, 720, 8, 800, 0);
        track(200, -200, 200, 200); track(0, 30, 1200, 30); track(600, 30, 680, 38);
        track(1000, 0, 1040, 0);
        // 継ぎ目に挟まる1ブロックほどの短い線路も、分岐ではありません。
        track(1120, 0, 1121, 0); track(240, 0, 240.7, 0); track(239.4, 0, 240, 0);
        RouteFinder finder = new RouteFinder(rails);
        List<double[]> found = finder.junctions(finder.find(Arrays.asList(station("A", 10, 0), via(600, 0), station("B", 1190, 0)), false));
        found.sort(Comparator.comparingDouble(point -> point[0]));
        assertEquals(2, found.size());
        assertArrayEquals(new double[] {400, 0}, found.get(0), 0.01); assertArrayEquals(new double[] {800, 0}, found.get(1), 0.01);
    }
    @Test public void loopReturnsToTheFirstStation() {
        double[] circle = new double[2 * 73];
        for (int i = 0; i <= 72; i++) { circle[i * 2] = 800 * Math.cos(i * Math.PI / 36); circle[i * 2 + 1] = 800 * Math.sin(i * Math.PI / 36); }
        track(circle);
        List<RouteFinder.Segment> found = find(true, station("A", 800, 0), station("B", 0, 800), station("C", -800, 0), station("D", 0, -800));
        assertEquals(4, found.size());
        for (RouteFinder.Segment segment : found) { assertTrue(segment.built); assertEquals(800 * Math.PI / 2, length(segment), 40); }
    }
    @Test(timeout = 20000) public void largeNetworksFinishQuickly() {
        for (int line = 0; line < 60; line++) { track(0, line * 100, 20000, line * 100); track(line * 300, 0, line * 300 + 6000, 6000); }
        List<Route.Stop> stops = new ArrayList<Route.Stop>();
        for (int i = 0; i < 40; i++) stops.add(station("S" + i, 100 + i * 480, 3000));
        long start = System.nanoTime();
        RouteFinder finder = new RouteFinder(rails);
        for (int route = 0; route < 10; route++) for (RouteFinder.Segment segment : finder.find(stops, false)) assertTrue(segment.built);
        System.out.println("Route search: " + rails.size() + " rails, " + (System.nanoTime() - start) / 1000000 + " ms");
    }
    /** 線路の記録が変わったときは、近くを通る路線だけを探し直します。 */
    @Test public void onlyRoutesNearChangedRailsAreSearchedAgain() {
        RailLine first = new RailLine(0, 64, 0, new String[0], new float[][] {{0, 0, 0, 1000, 0, 0}}), far = new RailLine(50000, 64, 0, new String[0], new float[][] {{0, 0, 0, 1000, 0, 0}});
        List<Route.Stop> near = Arrays.asList(new Route.Stop("A", 0, 0, false), new Route.Stop("B", 1000, 0, false)), distant = Arrays.asList(new Route.Stop("C", 50000, 0, false), new Route.Stop("D", 51000, 0, false));
        RouteFinder before = new RouteFinder(Arrays.asList(first, far));
        before.find(near, false); before.find(distant, false); before.find(near, false);
        assertEquals(2, before.searches);
        RouteFinder after = new RouteFinder(Arrays.asList(first), before);
        assertTrue(after.find(near, false).get(0).built); assertEquals(0, after.searches);
        assertFalse("なくなった線路は使いません", after.find(distant, false).get(0).built); assertEquals(1, after.searches);
        RouteFinder added = new RouteFinder(Arrays.asList(first, far), after);
        assertTrue("増えた線路を使います", added.find(distant, false).get(0).built); assertEquals(1, added.searches);
    }
}
