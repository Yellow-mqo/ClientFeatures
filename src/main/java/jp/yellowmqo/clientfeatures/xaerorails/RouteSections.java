package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/** 実在の路線の区切り方を変えたとき、登録済みの路線を新しい区切りへ移します。消してあった駅は戻しません。 */
final class RouteSections {
    static final int VERSION = 13;
    private static final double NEAR = 300;
    /**
     * 区切りを変えた版、前の路線、引き継ぐ路線の順です。「+駅」は前の路線になかった駅を、「+合流」は名前のない終点を加えます。
     * 初めの「?」はすでに登録しているとき、「!」はほかに引き継ぐ先がなかったときだけ引き継ぎます。
     * 「=」は、区切りを変えずに名前だけを変えます。
     * 枝へ引き継ぐ前に、その枝を持つ路線の名前を直します。
     */
    private static final String[][] CHANGES = {
        {"1", "JR中央線快速", "JR中央線快速"},
        {"1", "JR中央本線", "JR中央本線"},
        {"1", "JR湘南新宿ライン(宇都宮線・横須賀線)", "JR湘南新宿ライン"},
        {"1", "JR湘南新宿ライン(高崎線・東海道線)", "JR湘南新宿ライン", "JR湘南新宿ライン(高崎線)", "JR湘南新宿ライン(東海道線)"},
        {"1", "JR青梅線", "JR青梅線", "JR青梅線(短絡線)"},
        {"2", "JR武蔵野線", "JR武蔵野線", "?JR京葉線(西船橋〜市川塩浜)+合流", "?JR京葉線(西船橋〜南船橋)+合流"},
        {"2", "JR武蔵野線(西船橋〜市川塩浜)", "JR京葉線(西船橋〜市川塩浜)+合流"},
        {"3", "JR武蔵野線", "JR武蔵野線", "JR武蔵野線大宮支線+合流", "JR武蔵野線西浦和支線+合流"},
        {"3", "JR中央線快速", "JR中央線快速", "?JR武蔵野線国立支線+合流"},
        {"3", "相鉄・JR直通線", "相鉄・JR直通線", "JR東海道貨物線+合流"},
        {"1", "東北新幹線", "東北新幹線+宇都宮+小山"},
        {"1", "京成成田スカイアクセス線", "京成成田空港線(成田スカイアクセス線)"},
        {"1", "京急線快特(三崎口)", "京急久里浜線", "京急本線"},
        {"1", "相鉄・JR直通線", "相鉄・JR直通線"},
        {"4", "JR湘南新宿ライン", "JR湘南新宿ライン+栗橋"},
        {"4", "JR湘南新宿ライン(高崎線)", "JR湘南新宿ライン(高崎線)"},
        {"4", "JR湘南新宿ライン(東海道線)", "JR湘南新宿ライン(東海道線)"},
        {"4", "JR青梅線(短絡線)", "JR青梅線(短絡線)"},
        {"4", "JR京葉線(西船橋〜市川塩浜)", "JR京葉線(西船橋〜市川塩浜)"},
        {"4", "JR京葉線(西船橋〜南船橋)", "JR京葉線(西船橋〜南船橋)"},
        {"4", "JR宇都宮線・高崎線", "?JR宇都宮線", "?JR高崎線", "!JR宇都宮線"},
        {"4", "JR横須賀・総武快速線", "JR横須賀線", "JR総武快速線"},
        {"4", "JR八高線", "JR八高南線"},
        {"4", "JR八高線(高麗川以北)", "JR八高北線"},
        {"4", "JR常磐線(中距離)", "JR常磐線"},
        {"4", "JR内房線", "JR内房線"},
        {"4", "JR内房線(君津以南)", "JR内房線"},
        {"4", "JR成田線", "JR成田線空港支線", "JR成田線"},
        {"4", "JR成田線(佐倉〜銚子)", "JR成田線+久住+香取"},
        {"4", "JR相模線", "JR相模線"},
        {"4", "東京メトロ丸ノ内線分岐線", "東京メトロ丸ノ内支線"},
        {"4", "東京さくらトラム(都電荒川線)", "都電荒川線(東京さくらトラム)"},
        {"4", "りんかい線", "東京臨海高速鉄道りんかい線"},
        {"4", "小田急小田原線", "小田急小田原線+千歳船橋+祖師ヶ谷大蔵+喜多見+狛江+和泉多摩川"},
        {"4", "西武池袋線", "西武池袋線"},
        {"4", "西武池袋線(飯能以西)", "西武池袋線"},
        {"4", "西武秩父線", "西武秩父線+芦ヶ久保"},
        {"4", "東武スカイツリーライン", "東武伊勢崎線(東武スカイツリーライン)+北千住"},
        {"4", "東武スカイツリーライン(押上)", "東武伊勢崎線(押上〜曳舟)"},
        {"4", "東武アーバンパークライン", "東武野田線(東武アーバンパークライン)"},
        {"4", "京成松戸線", "京成松戸線(新京成線)"},
        {"5", "JR成田線", "JR成田線+千葉+東千葉+都賀+四街道+物井"},
        {"6", "ニューシャトル", "埼玉新都市交通伊奈線(ニューシャトル)"},
        {"6", "京成成田スカイアクセス線", "京成成田空港線(成田スカイアクセス線)"},
        {"6", "西武山口線", "西武山口線(レオライナー)"},
        {"6", "ゆりかもめ", "東京臨海新交通臨海線(ゆりかもめ)"},
        {"8", "JR川越線", "JR川越線(埼京・川越線)", "JR川越線(八高・川越線)"},
        {"8", "西武園線", "=西武西武園線"},
        {"8", "JR東海道貨物線(羽沢横浜国大〜東戸塚)", "=JR東海道貨物線"},
        {"9", "東京メトロ千代田線", "東京メトロ千代田線", "東京メトロ千代田線北綾瀬支線"},
        {"9", "多摩モノレール", "=多摩都市モノレール"},
        {"10", "JR武蔵野線大宮支線", "JR武蔵野線大宮支線"},
        {"10", "JR武蔵野線西浦和支線", "JR武蔵野線西浦和支線"},
        {"10", "JR武蔵野線国立支線", "JR武蔵野線国立支線"},
        {"10", "JR川越線", "=JR川越線(埼京・川越線)"},
        {"10", "JR川越線(川越〜高麗川)", "=JR川越線(八高・川越線)"},
        {"11", "上越・北陸新幹線", "上越新幹線", "北陸新幹線"},
        {"11", "東北・上越・北陸新幹線", "?東北新幹線", "?上越新幹線", "?北陸新幹線", "!東北新幹線"},
        {"11", "東京モノレール", "=東京モノレール羽田空港線"},
        {"11", "つくばエクスプレス", "=首都圏新都市鉄道常磐新線(つくばエクスプレス)"},
        {"11", "北総線", "=北総鉄道北総線"},
        {"11", "東葉高速線", "=東葉高速鉄道東葉高速線"},
        {"11", "埼玉高速鉄道線", "=埼玉高速鉄道埼玉高速鉄道線(埼玉スタジアム線)"},
        {"11", "みなとみらい線", "=横浜高速鉄道みなとみらい線"},
        {"11", "江ノ島電鉄", "=江ノ島電鉄江ノ島電鉄線"},
        {"11", "宇都宮ライトレール", "=宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)"},
    };
    /** 終点を先へ延ばした路線と、前の終点の駅です。外房線は、0.31.0までの終点の上総一ノ宮からも延ばします。 */
    private static final String[][] EXTENDED = {
        {"JR東海道線", "根府川"}, {"JR湘南新宿ライン", "間々田"}, {"JR湘南新宿ライン(高崎線)", "新町"}, {"JR宇都宮線", "間々田"}, {"JR高崎線", "新町"}, {"JR常磐線", "岩間"}, {"JR八高北線", "北藤岡"},
        {"JR成田線", "水郷"}, {"JR総武本線", "八日市場"}, {"JR外房線", "浪花"}, {"JR外房線", "上総一ノ宮"}, {"JR内房線", "上総湊"}, {"JR御殿場線", "岩波"}, {"東海道新幹線", "小田原"}, {"東北新幹線", "小山"},
        {"上越新幹線", "本庄早稲田"}, {"北陸新幹線", "本庄早稲田"}, {"東武伊勢崎線", "県"}, {"東武日光線", "藤岡"}, {"京急久里浜線", "京急長沢"}, {"関東鉄道常総線", "大田郷"},
    };
    private static final int EXTENDED_VERSION = 7;
    /** 記号と色を変えた版、路線、前の記号、前の色です。自分で変えた記号と色は、そのままにします。 */
    private static final Object[][] MARKED = {{8, "相鉄・JR直通線", "SO", 0x0C1E56}, {8, "JR中央本線", "", 0x0067C0}, {8, "JR相模線", "", 0x009793}, {8, "JR八高南線", "", 0xA8A39D}, {9, "多摩都市モノレール", "TT", 0xF58220}};
    private RouteSections() { }

    static void update(RouteBook book) {
        if (book.alignment == null) return;
        // 移すと版の値が変わるため、読み込んだときの版を覚えておき、後の版の変更も順に当てます。
        Map<Route, Integer> old = new LinkedHashMap<Route, Integer>();
        for (Route route : book.routes()) if (!route.shape.isEmpty() && route.sections < VERSION) old.put(route, route.sections);
        if (old.isEmpty()) return;
        Set<Route> current = new HashSet<Route>(book.routes());
        current.removeAll(old.keySet());
        RouteCatalog catalog = RouteCatalog.get();
        for (String[] change : CHANGES) for (Map.Entry<Route, Integer> entry : old.entrySet()) {
            Route route = entry.getKey();
            if (entry.getValue() < Integer.parseInt(change[0]) && route.shape.equals(change[1]) && book.routes().contains(route)) split(book, catalog, route, change);
        }
        for (Map.Entry<Route, Integer> entry : old.entrySet()) if (book.routes().contains(entry.getKey())) mark(book, catalog, entry.getKey(), entry.getValue());
        // 区切りを移したときに新しくできた路線も延ばします。先に今の版になっていた路線は、消した駅が戻らないよう変えません。
        for (Route route : book.routes()) if (!current.contains(route) && (!old.containsKey(route) || old.get(route) < EXTENDED_VERSION)) lengthen(book, catalog, route);
        // 0.31.32までに登録した路線は、1度だけ会社ごとの標準の並びにします。その後に変えた順は、そのままにします。
        for (Map.Entry<Route, Integer> entry : old.entrySet()) if (entry.getValue() < 13) { book.arrangeStandard(); break; }
        // 区切りの変わらない路線は、版だけを記録します。
        for (Route route : old.keySet()) if (route.sections < VERSION) { route.sections = VERSION; book.save(route); }
    }
    private static void mark(RouteBook book, RouteCatalog catalog, Route route, int version) {
        for (Object[] each : MARKED) if (version < (Integer) each[0] && each[1].equals(route.shape)) {
            RouteCatalog.Entry entry = catalog.find(route.shape);
            boolean symbol = route.symbol.equals(each[2]), color = route.rgb() == (Integer) each[3];
            if (!symbol && !color) return;
            if (symbol) route.symbol = entry.symbol;
            if (color) route.setRgb(entry.rgb);
            book.save(route);
        }
    }
    /** 前の終点の駅が残っている路線と枝を、新しい終点まで延ばします。 */
    private static void lengthen(RouteBook book, RouteCatalog catalog, Route route) {
        Route before = route.copy();
        boolean changed = lengthen(book, catalog, route.shape, route.stops);
        for (Route.Part part : route.parts) changed |= lengthen(book, catalog, part.shape, part.points);
        if (!changed) return;
        book.backup(before); book.save(route);
    }
    private static boolean lengthen(RouteBook book, RouteCatalog catalog, String shape, List<Route.Stop> stops) {
        for (String[] each : EXTENDED) if (each[0].equals(shape)) {
            RouteCatalog.Entry entry = catalog.find(shape);
            List<String> all = Arrays.asList(entry.stations);
            int end = all.indexOf(each[1]), last = -1;
            for (Route.Stop stop : stops) if (!stop.via) last = Math.max(last, all.indexOf(stop.name));
            if (last != end) continue;
            boolean changed = false;
            for (int i = end + 1; i < entry.stations.length; i++)
                changed |= insert(entry, book.alignment, stops, new Route.Stop(entry.stations[i], book.alignment.worldX(entry.stationX[i]), book.alignment.worldZ(entry.stationZ[i]), false));
            return changed;
        }
        return false;
    }
    private static void split(RouteBook book, RouteCatalog catalog, Route route, String[] change) {
        Route before = route.copy();
        boolean used = false, moved = false;
        book.backup(route);
        if (change[2].startsWith("=")) {
            String name = change[2].substring(1);
            if (route.name.equals(route.shape)) route.name = name;
            route.shape = name; book.save(route);
            return;
        }
        for (int i = 2; i < change.length; i++) {
            char when = change[i].charAt(0);
            String[] name = ("?!".indexOf(when) < 0 ? change[i] : change[i].substring(1)).split("\\+");
            RouteCatalog.Entry entry = catalog.find(name[0]);
            boolean registered = book.find(entry.parent.isEmpty() ? entry.name : entry.parent) != null;
            if (when == '?' && !registered || when == '!' && moved) continue;
            List<Route.Stop> stops = new ArrayList<Route.Stop>();
            // 合流で終わる支線は、すぐ横を通るだけの駅(国立支線の西国分寺など)を入れないよう、支線の駅だけを移します。
            boolean joint = change[i].endsWith("+合流");
            for (Route.Stop stop : before.stops)
                if (distance(entry, book.alignment, stop.x, stop.z)[0] <= NEAR && (!joint || has(entry, stop.name)) && !repeated(entry, before, stop)) stops.add(stop.copy());
            if (!stops.isEmpty()) for (int k = 1; k < name.length; k++) extend(entry, book.alignment, stops, name[k]);
            if (!entry.parent.isEmpty()) { moved |= branch(book, catalog, entry, before, stops); continue; }
            Route target = entry.name.equals(route.shape) ? null : book.find(entry);
            if (target != null) { merge(book, entry, target, before, stops, when != '?'); moved = true; continue; }
            if (count(stops) + (joint ? 1 : 0) < 2) continue;
            if (i == 2 || when == '!') {
                target = route; used = true;
                if (route.name.equals(route.shape)) route.name = entry.name;
                // 京成松戸線の駅番号は、京成電鉄の番号に変わりました。
                if (route.symbol.equals("SL")) route.symbol = entry.symbol;
                route.shape = entry.name;
            } else {
                target = new Route();
                target.name = target.shape = entry.name; target.symbol = entry.symbol; target.setRgb(before.symbol.equals(entry.symbol) ? before.rgb() : entry.rgb);
                target.hidden = before.hidden; target.only = before.only; target.order = before.order;
                book.routes().add(target);
            }
            moved = true;
            target.sections = VERSION; target.stops = stops;
            book.save(target);
        }
        // 新しい区切りに駅が残らない路線は外します。
        if (!used) { route.sections = VERSION; book.delete(route); }
    }
    private static boolean has(RouteCatalog.Entry entry, String name) { return Arrays.asList(entry.stations).contains(name); }
    /** 元データの誤りで、「ケ」と「ヶ」の違いだけの駅が2つ入っていたときの、余分な方です。 */
    private static boolean repeated(RouteCatalog.Entry entry, Route before, Route.Stop stop) {
        if (stop.via || has(entry, stop.name)) return false;
        for (Route.Stop other : before.stops) if (!other.name.equals(stop.name) && has(entry, other.name) && RouteCatalog.same(other.name, stop.name)) return true;
        return false;
    }
    /** 前の路線になかった駅か、合流する終点を加えます。端の駅はいつも、途中の駅は残っている駅の間にあるときだけ加えます。 */
    private static void extend(RouteCatalog.Entry entry, RouteAlignment alignment, List<Route.Stop> stops, String name) {
        boolean joint = name.equals("合流");
        int index = Arrays.asList(entry.stations).indexOf(joint ? "" : name);
        Route.Stop stop = new Route.Stop(entry.stations[index], alignment.worldX(entry.stationX[index]), alignment.worldZ(entry.stationZ[index]), joint);
        if (joint || index == entry.stations.length - 1) { stops.add(stop); return; }
        if (index == 0) { insert(entry, alignment, stops, stop); return; }
        double at = distance(entry, alignment, stop.x, stop.z)[1], first = Double.MAX_VALUE, last = -1;
        for (Route.Stop other : stops) { double each = distance(entry, alignment, other.x, other.z)[1]; first = Math.min(first, each); last = Math.max(last, each); }
        if (at > first && at < last) insert(entry, alignment, stops, stop);
    }
    /** 線の順になる位置へ駅を加えます。同じ名前の駅があれば、何もしません。 */
    private static boolean insert(RouteCatalog.Entry entry, RouteAlignment alignment, List<Route.Stop> stops, Route.Stop stop) {
        if (stop.via) return false;
        for (Route.Stop other : stops) if (other.name.equals(stop.name)) return false;
        double at = distance(entry, alignment, stop.x, stop.z)[1];
        int index = 0;
        while (index < stops.size() && distance(entry, alignment, stops.get(index).x, stops.get(index).z)[1] < at) index++;
        stops.add(index, stop);
        return true;
    }
    /** 1つの路線だった線を、別の路線の枝にします。枝を持つ路線がなければ、枝も含めて登録します。 */
    private static boolean branch(RouteBook book, RouteCatalog catalog, RouteCatalog.Entry entry, Route before, List<Route.Stop> stops) {
        Route target = book.find(entry.parent);
        if (target == null) {
            target = book.add(catalog.find(entry.parent), book.alignment);
            target.hidden = before.hidden; target.only = before.only; target.order = before.order;
            book.save(target);
            return true;
        }
        Route.Part part = null;
        for (Route.Part each : target.parts) if (each.shape.equals(entry.name)) part = each;
        if (part == null) {
            if (stops.size() < 2) return false;
            part = new Route.Part(Route.Kind.BRANCH);
            part.shape = entry.name; part.points = stops;
            target.parts.add(part);
        } else for (Route.Stop stop : stops) insert(entry, book.alignment, part.points, stop);
        target.hidden &= before.hidden; target.only |= before.only;
        for (Route.Part each : before.parts) target.parts.add(each.copy());
        book.save(target);
        return true;
    }
    /** 2つの路線が同じ区間になるときは1つにまとめ、片方にだけある駅を線の順に加えます。 */
    private static void merge(RouteBook book, RouteCatalog.Entry entry, Route target, Route before, List<Route.Stop> stops, boolean show) {
        if (show) { target.hidden &= before.hidden; target.only |= before.only; }
        for (Route.Stop stop : stops) insert(entry, book.alignment, target.stops, stop.copy());
        for (Route.Part part : before.parts) target.parts.add(part.copy());
        book.save(target);
    }
    private static int count(List<Route.Stop> stops) {
        int result = 0;
        for (Route.Stop stop : stops) if (!stop.via) result++;
        return result;
    }
    /** 路線までの距離と、一番近い所までの道のりです。 */
    private static double[] distance(RouteCatalog.Entry entry, RouteAlignment alignment, double x, double z) {
        double[] best = {Double.MAX_VALUE, 0};
        double travelled = 0;
        for (int i = 1; i < entry.x.length; i++) {
            double ax = alignment.worldX(entry.x[i - 1]), az = alignment.worldZ(entry.z[i - 1]);
            double dx = alignment.worldX(entry.x[i]) - ax, dz = alignment.worldZ(entry.z[i]) - az, length = Math.hypot(dx, dz);
            double t = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / (length * length)));
            double distance = Math.hypot(ax + dx * t - x, az + dz * t - z);
            if (distance < best[0]) { best[0] = distance; best[1] = travelled + length * t; }
            travelled += length;
        }
        return best;
    }
}
