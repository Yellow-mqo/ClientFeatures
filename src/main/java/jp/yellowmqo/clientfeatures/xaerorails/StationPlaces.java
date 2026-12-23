package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/** 地図の1つの駅を、乗り入れる路線ごとの駅に分けたものです。座標は路線ごとに持ちます。 */
final class StationPlaces {
    /** 線の上の位置から、線路を探す横の距離です。 */
    private static final double REACH = 20;

    static final class Place {
        final Route route;
        final Route.Stop stop;
        /** 座標を手で直していない駅の、近くの線路の上の位置です。 */
        double x, z;
        /** 線路の上に立つ高さです。線路がなければnullです。 */
        Integer railY;
        /** 地図での路線の表記です。 */
        String name;
        /** 上下線分離で両方の線路にある駅の、線路の呼び名(「○○方面」など)です。ほかの駅では空です。 */
        String bound = "";
        /** 主に出す名前です。上下線分離の駅は、同じ路線が2つ並ぶため、方面で見分けます。 */
        String title() { return bound.endsWith("方面") ? bound : name; }
        /** 小さく添える名前です。なければ空です。 */
        String detail() { return bound.endsWith("方面") ? name : bound; }
        /** 駅番号です。なければ空です。 */
        String code = "";
        Place(Route route, Route.Stop stop) { this.route = route; this.stop = stop; name = route.name; }
        int blockX() { return (int) Math.floor(stop.edited ? stop.x : x); }
        int blockZ() { return (int) Math.floor(stop.edited ? stop.z : z); }
        /** 決めた高さ、線路の高さ、どちらもなければ指定した高さです。 */
        int y(int fallback) { return stop.y != null ? stop.y : railY != null ? railY : fallback; }
    }
    final String name;
    /** ふりがなとローマ字です。分からなければ空です。 */
    String kana = "", roman = "";
    final List<Place> places = new ArrayList<Place>();

    private StationPlaces(String name) { this.name = name; }

    /** 地図を作った後に消した路線と駅は除きます。 */
    static StationPlaces of(RouteLayout.Station station, RouteBook book, List<RailLine> lines) {
        // 線路のない路線の駅も選べるよう、地図に描いていない路線も並べます。
        station = station.whole;
        StationPlaces result = new StationPlaces(station.stop.name);
        for (int i = 0; i < station.stops.size(); i++) {
            RouteLayout.Line line = station.lines.get(i);
            Route route = line.route.source;
            Route.Stop stop = null;
            if (route != null && book.routes().contains(route)) for (Route.Stop each : route.allStops()) if (each == station.stops.get(i).source) stop = each;
            if (stop == null) continue;
            boolean known = false;
            for (Place other : result.places) known |= other.stop == stop;
            if (known) continue;
            Place place = new Place(route, stop);
            place.x = line.bentX[station.points.get(i)]; place.z = line.bentZ[station.points.get(i)];
            place.name = line.name(station.points.get(i));
            place.bound = RouteTrackScreen.bound(route, stop);
            locate(place, lines);
            result.places.add(place);
            result.sign(place, book.alignment);
        }
        // 手で登録した路線の駅は、実在の同じ名前の駅の読みを使います。
        String[] reading = result.kana.isEmpty() && result.roman.isEmpty() ? RouteCatalog.get().reading(result.name) : null;
        if (reading != null) { result.kana = reading[0]; result.roman = reading[1]; }
        return result;
    }
    /** 実在の路線の駅なら、元になった駅を返します。 */
    static Map.Entry<RouteCatalog.Entry, Integer> real(Route route, Route.Stop stop, RouteAlignment alignment) {
        RouteCatalog.Entry entry = RouteCatalog.get().find(route.shape);
        boolean placed = alignment != null;
        return entry == null ? null : entry.station(stop.name, placed ? (stop.x - alignment.x) / alignment.scale : 0, placed ? (stop.z - alignment.z) / alignment.scale : 0);
    }
    /** 実在の路線の駅なら、駅番号と読みを調べます。 */
    private void sign(Place place, RouteAlignment alignment) {
        // 手で入れた読みを、実在の駅の読みより先に使います。
        if (kana.isEmpty()) kana = place.stop.kana;
        if (roman.isEmpty()) roman = place.stop.roman;
        Map.Entry<RouteCatalog.Entry, Integer> found = real(place.route, place.stop, alignment);
        if (found == null) { place.code = place.route.code(place.stop); return; }
        place.code = found.getKey().codes[found.getValue()];
        if (kana.isEmpty()) kana = found.getKey().kana[found.getValue()];
        if (roman.isEmpty()) roman = found.getKey().roman[found.getValue()];
    }
    /** 近くの線路の上へ寄せ、その高さを調べます。線路がなければ、登録した座標を使います。 */
    static void locate(Place place, List<RailLine> lines) {
        double[] rail = place.stop.edited ? null : RouteEditPoints.snap(lines, place.x, place.z, REACH);
        if (rail != null) { place.x = rail[0]; place.z = rail[1]; }
        else { place.x = place.stop.x; place.z = place.stop.z; }
        place.railY = height(lines, place.x, place.z, 4);
    }
    private static Integer height(List<RailLine> lines, double x, double z, double reach) {
        double best = reach;
        Integer result = null;
        for (RailLine line : lines) {
            if (x < line.minX - best || x > line.maxX + best || z < line.minZ - best || z > line.maxZ + best) continue;
            for (float[] path : line.paths) for (int i = 3; i < path.length; i += 3) {
                double ax = line.x + path[i - 3], az = line.z + path[i - 1], dx = path[i] - path[i - 3], dz = path[i + 2] - path[i - 1], square = dx * dx + dz * dz;
                double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / square));
                double distance = RouteLayout.length(ax + dx * t - x, az + dz * t - z);
                // 線路の厚みに埋まらないよう、1ブロック上に立ちます。
                if (distance <= best) { best = distance; result = (int) Math.floor(line.y + path[i - 2] + (path[i + 1] - path[i - 2]) * t) + 1; }
            }
        }
        return result;
    }
}
