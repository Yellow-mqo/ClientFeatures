package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 上下線分離の反対の線路のすぐ近くを通る、路線の駅を探して、反対の線路にも置きます。 */
final class TrackStations {
    /** 並走しているとみなす、駅から線路までの距離(ブロック)です。 */
    private static final double REACH = 40;
    /** 線路の端の点を、そのまま駅にする距離(ブロック)です。 */
    private static final double END = 8;
    private TrackStations() {}

    /** まだ駅を探していない線路に、並走する駅を置きます。1つでも調べたらtrueを返します。 */
    static boolean fill(Route route, RouteFinder finder) {
        boolean result = false;
        if (finder != null) for (int s = 0; s < route.spans.size(); s++) if (route.spans.get(s).lane == Route.Lane.SPLIT) for (Route.Part track : route.spans.get(s).tracks)
            if (!track.sided && track.points.size() > 1) result |= add(route, s, track, Collections.<Route.Stop>emptyList(), finder);
        return result;
    }
    /** beforeは、点を加える前の線路の点です。その時にも通っていた駅は、消した後に戻さないよう加えません。 */
    static boolean add(Route route, int span, Route.Part track, List<Route.Stop> before, RouteFinder finder) {
        List<double[]> path = path(track.points, finder), old = path(before, finder);
        if (path.isEmpty()) return false;
        track.sided = true;
        double from = route.end(span - 1) - 0.05, to = route.end(span) + 0.05;
        for (int i = 0; i < route.stops.size(); i++) {
            Route.Stop stop = route.stops.get(i);
            if (stop.via || i < from || i > to) continue;
            double[] at = near(path, stop);
            if (at == null || near(old, stop) != null || placed(track, stop)) continue;
            Route.Stop end = null;
            for (Route.Stop each : new Route.Stop[] {track.points.get(0), track.points.get(track.points.size() - 1)}) if (RouteLayout.length(each.x - at[0], each.z - at[1]) <= END) end = each;
            if (end == null) {
                end = new Route.Stop("", at[0], at[1], false);
                int index = 0;
                while (index < track.points.size() && along(path, track.points.get(index)) <= at[2]) index++;
                track.points.add(Math.max(1, Math.min(track.points.size() - 1, index)), end);
            }
            end.via = false; end.name = stop.name; end.kana = stop.kana; end.roman = stop.roman;
        }
        return true;
    }
    private static boolean placed(Route.Part track, Route.Stop stop) {
        for (Route.Stop point : track.points) if (!point.via && (stop.name.isEmpty() ? point.name.isEmpty() && RouteLayout.length(point.x - stop.x, point.z - stop.z) <= REACH : point.sameStation(stop))) return true;
        return false;
    }
    /** 点の間の、記録した線路です。x・zと、始めからの長さを並べます。 */
    private static List<double[]> path(List<Route.Stop> points, RouteFinder finder) {
        List<double[]> result = new ArrayList<double[]>();
        if (points.size() < 2) return result;
        double length = 0;
        for (RouteFinder.Segment segment : finder.find(RouteLayout.pinned(points), false)) if (segment.built) for (int i = 0; i < segment.points.length; i += 2) {
            double x = segment.points[i], z = segment.points[i + 1];
            if (!result.isEmpty()) length += RouteLayout.length(x - result.get(result.size() - 1)[0], z - result.get(result.size() - 1)[1]);
            result.add(new double[] {x, z, length});
        }
        return result;
    }
    private static double along(List<double[]> path, Route.Stop point) { double[] at = nearest(path, point); return at == null ? 0 : at[2]; }
    /** 駅の横を通る位置です。線路の端より先にある駅は、横を通っていないためnullです。 */
    private static double[] near(List<double[]> path, Route.Stop stop) {
        double[] at = nearest(path, stop);
        if (at == null || at[3] > REACH) return null;
        for (int side = 0; side < 2; side++) {
            double[] end = path.get(side == 0 ? 0 : path.size() - 1);
            if (Math.abs(end[2] - at[2]) > 0.01) continue;
            // 端の手前の点との向きで、どちらへ伸びているかを決めます。
            double[] inner = end;
            for (int i = 1; i < path.size() && RouteLayout.length(inner[0] - end[0], inner[1] - end[1]) < 4; i++) inner = path.get(side == 0 ? i : path.size() - 1 - i);
            double dx = end[0] - inner[0], dz = end[1] - inner[1], size = RouteLayout.length(dx, dz);
            if (size > 0 && ((stop.x - end[0]) * dx + (stop.z - end[1]) * dz) / size > END) return null;
        }
        return at;
    }
    /** 一番近い位置のx・z・始めからの長さ・距離です。 */
    private static double[] nearest(List<double[]> path, Route.Stop stop) {
        double[] result = null;
        for (int i = 1; i < path.size(); i++) {
            double[] a = path.get(i - 1), b = path.get(i);
            double dx = b[0] - a[0], dz = b[1] - a[1], square = dx * dx + dz * dz;
            double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((stop.x - a[0]) * dx + (stop.z - a[1]) * dz) / square)), x = a[0] + dx * t, z = a[1] + dz * t;
            double distance = RouteLayout.length(stop.x - x, stop.z - z);
            if (result == null || distance < result[3]) result = new double[] {x, z, a[2] + (b[2] - a[2]) * t, distance};
        }
        return result;
    }
}
