package jp.yellowmqo.clientfeatures.xaerorails;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 1つのワールド・次元の路線をまとめたフォルダーです。フォルダーごと、または路線のファイルごとに受け渡せます。 */
final class RouteBook {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    final Path folder;
    private final List<Route> routes = new ArrayList<Route>();
    private final Map<Route, Path> files = new IdentityHashMap<Route, Path>();
    private String signature = "";
    private int version;
    /** 実在の路線をこのワールドへ置く位置です。まだ決めていないときはnullです。 */
    RouteAlignment alignment;

    RouteBook(Path folder) { this.folder = folder; alignment = RouteAlignment.load(alignmentFile()); reload(); }
    static String folderName(String worldId) {
        String name = worldId.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("[. ]+$", "_");
        return name.isEmpty() ? "_" : name;
    }
    List<Route> routes() { return routes; }
    int version() { return version; }
    void changed() { version++; }
    /** バックグラウンドの計算へ渡す、表示する路線の写しです。 */
    /** 「のみ」で選んだ路線があるかどうかです。 */
    boolean picking() { for (Route route : routes) if (route.only) return true; return false; }
    /** 地図に描く路線かどうかです。「のみ」で選んだ路線があれば、選んだ路線だけを描きます。 */
    boolean shown(Route route) { return shown(route, picking()); }
    private static boolean shown(Route route, boolean picking) { return picking ? route.only : !route.hidden; }
    List<Route> visibleCopies() {
        List<Route> result = new ArrayList<Route>();
        boolean picking = picking();
        for (Route route : routes) if (shown(route, picking)) result.add(route.copy());
        return result;
    }

    /** フォルダーのファイルが外から変わっていたら読み直します。読めないファイルは残したまま飛ばします。 */
    boolean reload() {
        String current = signature();
        if (current.equals(signature)) return false;
        signature = current; routes.clear(); files.clear();
        for (Path file : list()) {
            try {
                Route route = GSON.fromJson(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), Route.class);
                if (route == null || !route.repair()) throw new IOException("Unsupported route format");
                routes.add(route); files.put(route, file);
                if (route.dropped) { backup(route); route.dropped = false; save(route); }
            } catch (IOException | JsonParseException exception) { XaeroRails.LOG.warn("Could not read the route " + file, exception); }
        }
        sort();
        version++;
        RouteSections.update(this);
        return true;
    }
    private List<Path> list() {
        List<Path> result = new ArrayList<Path>();
        if (!Files.isDirectory(folder)) return result;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*.json")) { for (Path file : stream) result.add(file); }
        catch (IOException exception) { XaeroRails.LOG.warn("Could not list routes", exception); }
        Collections.sort(result);
        return result;
    }
    private String signature() {
        StringBuilder result = new StringBuilder();
        for (Path file : list()) try {
            result.append(file.getFileName()).append('|').append(Files.size(file)).append('|').append(Files.getLastModifiedTime(file).toMillis()).append('\n');
        } catch (IOException ignored) { /* 読み取る間に消えたファイルです。 */ }
        return result.toString();
    }

    Path alignmentFile() { return folder.resolve("alignment.properties"); }
    Route find(RouteCatalog.Entry entry) { return find(entry.name); }
    Route find(String shape) {
        for (Route route : routes) if (route.shape.equals(shape)) return route;
        return null;
    }
    /** 実在の路線を、駅をワールドの位置に置いて加えます。 */
    Route add(RouteCatalog.Entry entry, RouteAlignment alignment) {
        Route route = build(entry, alignment);
        routes.add(route); save(route);
        if (insert(route)) number();
        return route;
    }
    /** まだ加えていない実在の路線をまとめて加えます。ファイルは、順が決まってから1度ずつ書きます。 */
    void addAll(Collection<RouteCatalog.Entry> entries, RouteAlignment alignment) {
        Set<Route> changed = Collections.newSetFromMap(new IdentityHashMap<Route, Boolean>());
        for (RouteCatalog.Entry entry : entries) if (find(entry) == null) {
            Route route = build(entry, alignment);
            routes.add(route); insert(route); changed.add(route);
        }
        if (changed.isEmpty()) return;
        for (int i = 0; i < routes.size(); i++) if (routes.get(i).order != i) { routes.get(i).order = i; changed.add(routes.get(i)); }
        for (Route route : changed) write(route);
        version++; signature = signature();
    }
    private Route build(RouteCatalog.Entry entry, RouteAlignment alignment) {
        Route route = new Route();
        route.name = route.shape = entry.name; route.symbol = entry.symbol; route.loop = entry.loop; route.setRgb(entry.rgb); route.sections = RouteSections.VERSION;
        for (Route other : routes) route.order = Math.max(route.order, other.order + 1);
        route.stops = stops(entry, alignment);
        for (RouteCatalog.Entry branch : entry.branches) {
            Route.Part part = new Route.Part(Route.Kind.BRANCH);
            part.shape = branch.name; part.points = stops(branch, alignment);
            route.parts.add(part);
        }
        return route;
    }
    private void sort() { routes.sort(Comparator.<Route>comparingInt(route -> route.order).thenComparing(route -> route.name)); }
    /** 標準の並びを決めた会社の路線を、会社ごとに並べ直します。並びのない会社の路線の位置は変えません。 */
    void arrangeStandard() {
        // 区切りを移したときにできた路線は最後に入っているため、先に元の路線の隣へ戻します。
        sort();
        for (int company = 0; company < RouteGroups.standards(); company++) {
            List<Integer> places = new ArrayList<Integer>();
            List<Route> sorted = new ArrayList<Route>();
            for (int i = 0; i < routes.size(); i++) if (RouteGroups.standard(routes.get(i)) == company) { places.add(i); sorted.add(routes.get(i)); }
            sorted.sort(Comparator.comparingInt(RouteGroups::rank));
            for (int i = 0; i < places.size(); i++) routes.set(places.get(i), sorted.get(i));
        }
        number();
    }
    /** 最後に加えた路線を、標準の並びで後になる路線の前へ入れます。利用者が変えた、ほかの路線どうしの順は残します。位置を変えたらtrueを返します。 */
    private boolean insert(Route route) {
        int company = RouteGroups.standard(route);
        if (company >= 0) for (int i = 0; i < routes.size() - 1; i++) if (RouteGroups.standard(routes.get(i)) == company && RouteGroups.rank(routes.get(i)) > RouteGroups.rank(route)) {
            routes.remove(routes.size() - 1); routes.add(i, route);
            return true;
        }
        return false;
    }
    private void number() {
        for (int i = 0; i < routes.size(); i++) if (routes.get(i).order != i) { routes.get(i).order = i; save(routes.get(i)); }
        version++;
    }
    private static List<Route.Stop> stops(RouteCatalog.Entry entry, RouteAlignment alignment) {
        List<Route.Stop> result = new ArrayList<Route.Stop>();
        for (int i = 0; i < entry.stations.length; i++)
            result.add(new Route.Stop(entry.stations[i], alignment.worldX(entry.stationX[i]), alignment.worldZ(entry.stationZ[i]), entry.stations[i].isEmpty()));
        return result;
    }
    /** 位置を合わせ直したとき、実在の路線から作った駅を新しい位置へ移します。名前か座標を変えた駅と、足した駅は動かしません。 */
    void relocate(RouteCatalog catalog, RouteAlignment alignment) { relocate(catalog, null, alignment); }
    void relocate(RouteCatalog catalog, RouteAlignment previous, RouteAlignment alignment) {
        RouteSections.update(this);
        for (Route route : routes) {
            RouteCatalog.Entry entry = catalog.find(route.shape);
            if (entry == null) continue;
            boolean changed = relocate(entry, route.stops, previous, alignment);
            for (Route.Part part : route.parts) if (catalog.find(part.shape) != null) changed |= relocate(catalog.find(part.shape), part.points, previous, alignment);
            // 区間の境も、実在の線形と一緒に動かします。
            if (previous != null) for (Route.Span span : route.allSpans(false)) if (span.end != null) {
                Route.Stop end = span.end;
                double x = alignment.worldX((end.x - previous.x) / previous.scale), z = alignment.worldZ((end.z - previous.z) / previous.scale);
                if (Math.hypot(end.x - x, end.z - z) > 1) { end.x = x; end.z = z; changed = true; }
            }
            if (changed) save(route);
        }
    }
    private static boolean relocate(RouteCatalog.Entry entry, List<Route.Stop> stops, RouteAlignment previous, RouteAlignment alignment) {
        boolean changed = false;
        for (int i = 0; i < entry.stations.length; i++) {
            double x = alignment.worldX(entry.stationX[i]), z = alignment.worldZ(entry.stationZ[i]);
            // 合流する終点には名前がないため、前の位置で見分けます。
            if (entry.stations[i].isEmpty()) {
                if (previous == null) continue;
                double oldX = previous.worldX(entry.stationX[i]), oldZ = previous.worldZ(entry.stationZ[i]);
                for (Route.Stop stop : stops) if (stop.via && Math.hypot(stop.x - oldX, stop.z - oldZ) <= 1 && Math.hypot(stop.x - x, stop.z - z) > 1) { stop.x = x; stop.z = z; changed = true; }
            } else for (Route.Stop stop : stops) if (!stop.edited && stop.name.equals(entry.stations[i]) && Math.hypot(stop.x - x, stop.z - z) > 1) { stop.x = x; stop.z = z; changed = true; }
        }
        return changed;
    }
    Route create() {
        Route route = new Route();
        route.name = "新しい路線";
        for (Route other : routes) route.order = Math.max(route.order, other.order + 1);
        route.setRgb(Route.PALETTE[routes.size() % Route.PALETTE.length]);
        routes.add(route); version++;
        return route;
    }
    void save(Route route) {
        version++; write(route);
        signature = signature();
    }
    private void write(Route route) {
        Path old = files.get(route), target = target(route, old), temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.createDirectories(folder);
            Files.write(temporary, GSON.toJson(route).getBytes(StandardCharsets.UTF_8));
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            files.put(route, target);
            if (old != null && !old.equals(target)) Files.deleteIfExists(old);
        } catch (IOException exception) { XaeroRails.LOG.warn("Could not save the route " + target, exception); }
    }
    /** 路線名をファイル名にします。ほかの路線が使っている名前には番号を付けます。 */
    private Path target(Route route, Path old) {
        String base = folderName(route.name.trim());
        if (base.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) base = "_" + base;
        if (base.length() > 80) base = base.substring(0, 80);
        for (int number = 1;; number++) {
            Path file = folder.resolve(base + (number == 1 ? "" : "-" + number) + ".json");
            if (file.equals(old) || !Files.exists(file)) return file;
        }
    }
    /** placesの位置にある路線が、「整列」の順に並んでいるかどうかです。 */
    boolean sorted(List<Integer> places) {
        for (int i = 1; i < places.size(); i++) if (RouteGroups.SORTED.compare(routes.get(places.get(i - 1)), routes.get(places.get(i))) > 0) return false;
        return true;
    }
    /** 分類ごとに、その中の路線を「整列」の順に並べ直します。 */
    void sort(Collection<List<Integer>> groups) {
        for (List<Integer> places : groups) {
            List<Route> sorted = new ArrayList<Route>();
            for (int place : places) sorted.add(routes.get(place));
            sorted.sort(RouteGroups.SORTED);
            for (int i = 0; i < places.size(); i++) routes.set(places.get(i), sorted.get(i));
        }
        number();
    }
    /** placesの位置にある路線を、sortedの順に入れ替えます。ほかの路線の位置は変わりません。並走する区間で横に並ぶ順番も、一覧の順になります。 */
    void arrange(List<Integer> places, List<Route> sorted) {
        for (int i = 0; i < places.size(); i++) routes.set(places.get(i), sorted.get(i));
        number();
    }
    /** 乗り換えの駅が分かれないよう、ほかの路線にある同じ駅の名前も一緒に変えます。 */
    void rename(Route owner, Route.Stop stop, String name) {
        if (stop.name.equals(name)) return;
        if (!stop.via && !stop.name.isEmpty() && !name.isEmpty()) for (Route route : routes) {
            boolean changed = false;
            for (Route.Stop other : route.allStops()) if (other != stop && other.linked(stop)) { other.name = name; changed = true; }
            if (changed && route != owner) save(route);
        }
        // 名前を消しても駅のままにします。経由点に名前を付けると、駅になります。
        stop.name = name; stop.via &= name.isEmpty();
        version++;
    }
    /** 駅の読みを決めます。乗り換えの駅で読みが分かれないよう、ほかの路線にある同じ駅の読みも一緒に変えます。 */
    void reading(Route owner, Route.Stop stop, String kana, String roman) {
        if (stop.kana.equals(kana) && stop.roman.equals(roman)) return;
        if (!stop.via && !stop.name.isEmpty()) for (Route route : routes) {
            boolean changed = false;
            for (Route.Stop other : route.allStops()) if (other != stop && other.linked(stop)) { other.kana = kana; other.roman = roman; changed = true; }
            if (changed && route != owner) save(route);
        }
        stop.kana = kana; stop.roman = roman;
        version++;
    }
    /** 中身を作り替える前のファイルを、.bakを付けて残します。前からある控えは上書きしません。 */
    void backup(Route route) {
        Path file = files.get(route);
        if (file == null || !Files.exists(file)) return;
        Path copy = file.resolveSibling(file.getFileName() + ".bak");
        for (int number = 2; Files.exists(copy); number++) copy = file.resolveSibling(file.getFileName() + "." + number + ".bak");
        try { Files.copy(file, copy); }
        catch (IOException exception) { XaeroRails.LOG.warn("Could not back up the route " + file, exception); }
    }
    /** 間違えて消しても戻せるよう、ファイルは.bakを付けて残します。 */
    void delete(Route route) {
        Path file = files.remove(route);
        routes.remove(route); version++;
        if (file != null) try { Files.move(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING); }
        catch (IOException exception) { XaeroRails.LOG.warn("Could not delete the route " + file, exception); }
        signature = signature();
    }
}
