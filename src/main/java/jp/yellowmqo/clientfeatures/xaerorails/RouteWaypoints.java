package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import java.util.function.ToIntFunction;

/** 路線図に重ねる、どの駅とも重ならない独立したウェイポイントです。駅の円と見分けられるよう、ひし形の印にします。 */
final class RouteWaypoints {
    static final class Point {
        /** 地図のMODのウェイポイントです。右クリックメニューを開くときに渡します。 */
        final Object source;
        final String name;
        final double x, z;
        final int rgb;
        /** 地図に出しているかどうかです。基準の駅は、隠しているウェイポイントからも選べます。 */
        final boolean shown;
        Point(Object source, String name, double x, double z, int rgb) { this(source, name, x, z, rgb, true); }
        Point(Object source, String name, double x, double z, int rgb, boolean shown) { this.shown = shown; this.source = source; this.name = name; this.x = x; this.z = z; this.rgb = rgb; }
    }
    /** 画面での印と名前の位置です。原点は画面の中心、単位は画面のピクセルです。 */
    static final class Mark {
        final Point point;
        final double x, y, radius, width, height;
        double left, top;
        /** ほかの名前や駅の印と重ならず、名前を出せるかどうかです。 */
        boolean named;
        Mark(Point point, double x, double y, double radius, double width, double height) { this.point = point; this.x = x; this.y = y; this.radius = radius; this.width = width; this.height = height; }
        /** 印か、出している名前の上かどうかです。 */
        boolean contains(double px, double py, double margin) {
            return Math.abs(px - x) + Math.abs(py - y) <= radius + margin || named && px >= left && px < left + width && py >= top && py < top + height;
        }
    }
    private RouteWaypoints() { }

    /** 表示中の路線の駅を指すウェイポイントを除きます。駅の印と名前が、同じ場所に2つ並ばないようにするためです。 */
    static List<Point> independent(List<Point> points, List<Route> routes) {
        Map<String, List<Route.Stop>> stations = new HashMap<String, List<Route.Stop>>();
        for (Route route : routes) for (Route.Stop stop : route.allStops()) if (!stop.via) stations.computeIfAbsent(stop.name, key -> new ArrayList<Route.Stop>()).add(stop);
        List<Point> result = new ArrayList<Point>();
        for (Point point : points) {
            Route.Stop own = new Route.Stop(point.name, point.x, point.z, false);
            boolean station = false;
            for (Route.Stop stop : stations.getOrDefault(point.name, Collections.<Route.Stop>emptyList())) station |= stop.sameStation(own);
            if (!station) result.add(point);
        }
        return result;
    }
    /** 画面に入る印を求め、名前を右か左の空いている側へ置きます。blockedは、駅の印と駅名の範囲(左, 上, 右, 下)です。 */
    static List<Mark> place(List<Point> points, double[] camera, double radius, double gap, double size, int fontHeight, ToIntFunction<String> font, double reachX, double reachZ, List<double[]> blocked) {
        List<Mark> result = new ArrayList<Mark>();
        for (Point point : points) {
            double x = (point.x - camera[0]) * camera[2], y = (point.z - camera[1]) * camera[2];
            if (Math.abs(x) > reachX + radius * 2 || Math.abs(y) > reachZ + radius * 2) continue;
            result.add(new Mark(point, x, y, radius, (font.applyAsInt(point.name) + 2) * size, (fontHeight + 1) * size));
        }
        List<double[]> used = new ArrayList<double[]>(blocked);
        for (Mark mark : result) used.add(new double[] {mark.x - radius, mark.y - radius, mark.x + radius, mark.y + radius});
        for (Mark mark : result) {
            mark.top = mark.y - mark.height / 2;
            for (int side = 0; side < 2 && !mark.named; side++) {
                mark.left = side == 0 ? mark.x + radius + gap : mark.x - radius - gap - mark.width;
                mark.named = !mark.point.name.isEmpty() && free(used, mark);
            }
            if (mark.named) used.add(new double[] {mark.left, mark.top, mark.left + mark.width, mark.top + mark.height});
            else mark.left = mark.x + radius + gap;
        }
        return result;
    }
    private static boolean free(List<double[]> used, Mark mark) {
        for (double[] each : used) if (mark.left < each[2] && each[0] < mark.left + mark.width && mark.top < each[3] && each[1] < mark.top + mark.height) return false;
        return true;
    }
    /** 点に一番近い印です。なければnullです。 */
    static Mark at(List<Mark> marks, double x, double y, double margin) {
        Mark result = null;
        for (Mark mark : marks) if (mark.contains(x, y, margin) && (result == null || Math.hypot(mark.x - x, mark.y - y) < Math.hypot(result.x - x, result.y - y))) result = mark;
        return result;
    }
    /** 点にあるウェイポイントです。駅にも当たるときは、見えている印の上だけをウェイポイントとし、印の周りと名前では駅を優先します。 */
    static Mark at(List<Mark> marks, double x, double y, double margin, boolean station) {
        if (!station) return at(marks, x, y, margin);
        Mark result = at(marks, x, y, 0);
        return result != null && Math.abs(x - result.x) + Math.abs(y - result.y) <= result.radius ? result : null;
    }
    /** 駅と同じ白地に暗い縁の印を、ひし形にし、中央をウェイポイントの色で塗ります。 */
    static void draw(Mark mark, double radius, double edge) {
        RoutePainter.diamond(mark.x, mark.y, radius, 0x303030);
        RoutePainter.diamond(mark.x, mark.y, radius - edge * 1.4, 0xFFFFFF);
        RoutePainter.diamond(mark.x, mark.y, (radius - edge * 1.4) * 0.6, mark.point.rgb);
    }
}
