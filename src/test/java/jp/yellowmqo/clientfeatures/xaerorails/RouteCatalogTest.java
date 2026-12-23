package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.File;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** CLIENTFEATURES_RAIL_RECORDに線路の記録(.rails)を指定すると、実際のワールドで重なりを確かめます。 */
public class RouteCatalogTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private final RouteCatalog catalog = RouteCatalog.get();

    /** 実在の路線に沿って、40ブロックごとに線路を敷きます。 */
    private List<RailLine> rails(RouteAlignment world, double side, double from, double to, String... names) {
        List<RailLine> result = new ArrayList<RailLine>();
        for (String name : names) {
            RouteCoverage.Shape shape = new RouteCoverage(catalog, world, Collections.<RailLine>emptyList()).find(name);
            int last = shape.x.length - 1;
            for (int i = (int) (last * from); i + 6 <= last * to; i += 6) {
                double dx = shape.x[i + 6] - shape.x[i], dz = shape.z[i + 6] - shape.z[i], length = Math.hypot(dx, dz);
                double px = shape.x[i] - dz / length * side, pz = shape.z[i] + dx / length * side;
                int x = (int) Math.floor(px), z = (int) Math.floor(pz);
                result.add(new RailLine(x, 64, z, new String[] {"a"}, new float[][] {{(float) (px - x), 0, (float) (pz - z), (float) (px - x + dx), 0, (float) (pz - z + dz)}}));
            }
        }
        return result;
    }
    @Test public void bundledRoutesAreCompleteAndOrdered() {
        assertTrue(catalog.entries.size() > 100);
        Set<String> names = new HashSet<String>();
        for (RouteCatalog.Entry entry : catalog.all) {
            assertTrue(entry.name, names.add(entry.name) && entry.stations.length > 1 && entry.x.length > 10);
            for (int i = 0; i < entry.stations.length; i++)
                assertEquals(entry.name, (entry.name.startsWith("JR京葉線(") || entry.name.matches("JR武蔵野線.*支線|JR東海道貨物線.*")) && i == 1, entry.stations[i].isEmpty());
        }
        RouteCatalog.Entry yamanote = catalog.find("JR山手線");
        assertTrue(yamanote.loop); assertEquals(30, yamanote.stations.length);
        assertEquals("渋谷", catalog.find("東急東横線").stations[0]);
        assertEquals("蒲田", catalog.find("東急池上線").stations[14]);
        // 位置の計算: 東京駅は基準点の東約0.6km、ほぼ同じ緯度です。
        RouteCatalog.Entry ginza = catalog.find("JR中央線快速");
        assertEquals("東京", ginza.stations[0]); assertEquals(600, ginza.stationX[0], 250); assertEquals(0, ginza.stationZ[0], 400);
    }
    @Test public void shapeAloneFindsThePositionAndScale() {
        RouteAlignment world = new RouteAlignment(5000, -3000, 1.004, 0, 0);
        List<RailLine> rails = rails(world, 0, 0, 0.6, "JR山手線", "東急東横線", "JR中央線快速");
        rails.addAll(rails(world, 4, 0, 0.6, "JR山手線", "東急東横線", "JR中央線快速"));
        // 基準点を駅から約100ブロック外して選んでも、線路の形で直ります。
        RouteAlignment found = RouteAlignment.fit(catalog, rails, Arrays.asList(RouteAlignment.PRESET, new RouteAlignment(5070, -3060, 1, 0, 0)));
        assertTrue("一致 " + found.share, found.confirmed());
        assertEquals(world.x, found.x, 1.5); assertEquals(world.z, found.z, 1.5); assertEquals(world.scale, found.scale, 0.0003);
        assertFalse("別の場所のワールドには合わせません", RouteAlignment.fit(catalog, rails, Arrays.asList(RouteAlignment.PRESET)).confirmed());
        assertFalse(RouteAlignment.fit(catalog, Collections.<RailLine>emptyList(), Arrays.asList(RouteAlignment.PRESET)).confirmed());
        File file = new File(temporary.getRoot(), "a/alignment.properties");
        assertNull(RouteAlignment.load(file.toPath()));
        found.save(file.toPath()); assertEquals(found.x, RouteAlignment.load(file.toPath()).x, 0); assertTrue(RouteAlignment.load(file.toPath()).confirmed());
    }
    @Test public void onlyTheRouteThatOwnsTheTrackIsMarkedAsBuilt() {
        RouteAlignment world = RouteAlignment.PRESET;
        RouteCoverage coverage = new RouteCoverage(catalog, world, rails(world, 0, 0, 0.5, "JR京浜東北線・根岸線"));
        assertEquals(0.5, coverage.find("JR京浜東北線・根岸線").share, 0.02);
        assertTrue("並走する山手線 " + coverage.find("JR山手線").share, coverage.find("JR山手線").share < 0.03);
        // ワールドで少しずれて敷かれた線路も、近くに別の路線がなければ自分の線路です。
        coverage = new RouteCoverage(catalog, world, rails(world, 9, 0, 1, "首都圏新都市鉄道常磐新線(つくばエクスプレス)"));
        assertTrue("ずれた線路 " + coverage.find("首都圏新都市鉄道常磐新線(つくばエクスプレス)").share, coverage.find("首都圏新都市鉄道常磐新線(つくばエクスプレス)").share > 0.9);
    }
    /** 線路ごと抜けていた区間です。 */
    @Test public void throughLineCoversTheFreightTracks() {
        RouteCatalog.Entry entry = catalog.find("相鉄・JR直通線");
        List<String> stations = Arrays.asList(entry.stations);
        int hazawa = stations.indexOf("羽沢横浜国大"), kosugi = stations.indexOf("武蔵小杉");
        assertEquals(0, hazawa); assertEquals(1, kosugi); assertEquals(2, stations.size());
        // 2駅の間を、途切れずに実際の線路でつなぎます。直線で飛ばした所があれば長い区間になります。
        for (int i = 1; i < entry.x.length; i++) assertTrue(Math.hypot(entry.x[i] - entry.x[i - 1], entry.z[i] - entry.z[i - 1]) < 1500);
        for (String name : new String[] {"北陸新幹線", "JR常磐線", "JR御殿場線", "小湊鉄道線", "関東鉄道常総線"}) assertNotNull(name, catalog.find(name));
        assertEquals(Arrays.asList("千葉", "東千葉", "都賀", "四街道", "物井", "佐倉", "酒々井", "成田", "久住", "滑河"), Arrays.asList(catalog.find("JR成田線").stations).subList(0, 10));
    }
    private void ends(String name, String first, String last) {
        RouteCatalog.Entry entry = catalog.find(name);
        assertNotNull(name, entry);
        assertEquals(name, first, entry.stations[0]); assertEquals(name, last, entry.stations[entry.stations.length - 1]);
    }
    /** 同じ線路を走る系統は、分岐する駅で区切ります。 */
    @Test public void sharedSectionsAreCutAtTheJunctions() {
        ends("JR中央線快速", "東京", "高尾"); ends("JR中央本線", "高尾", "大月");
        ends("JR湘南新宿ライン", "逗子", "宇都宮"); ends("JR湘南新宿ライン(高崎線)", "大宮", "高崎"); ends("JR湘南新宿ライン(東海道線)", "小田原", "大船");
        ends("JR宇都宮線", "東京", "宇都宮"); ends("JR高崎線", "東京", "高崎"); ends("JR横須賀線", "久里浜", "東京"); ends("JR総武快速線", "東京", "千葉");
        ends("JR常磐線快速", "上野", "取手"); ends("JR常磐線", "取手", "水戸"); ends("JR内房線", "蘇我", "安房鴨川"); ends("JR青梅線(短絡線)", "立川", "西立川");
        ends("JR八高南線", "八王子", "高麗川"); ends("JR川越線(埼京・川越線)", "大宮", "川越"); ends("東京メトロ千代田線", "代々木上原", "綾瀬"); ends("東京メトロ千代田線北綾瀬支線", "綾瀬", "北綾瀬"); ends("JR川越線(八高・川越線)", "川越", "高麗川"); ends("JR八高北線", "高麗川", "高崎"); ends("西武池袋線", "池袋", "吾野");
        ends("JR成田線", "千葉", "銚子"); ends("JR成田線空港支線", "成田", "成田空港"); ends("JR成田線我孫子支線", "我孫子", "成田");
        ends("東北新幹線", "東京", "宇都宮"); ends("上越新幹線", "東京", "高崎"); ends("北陸新幹線", "東京", "高崎");
        ends("東武伊勢崎線(東武スカイツリーライン)", "浅草", "東武動物公園"); ends("東武伊勢崎線(押上〜曳舟)", "押上", "曳舟"); ends("京成成田空港線(成田スカイアクセス線)", "京成高砂", "成田空港");
        ends("京急本線", "泉岳寺", "浦賀"); ends("京急久里浜線", "堀ノ内", "三崎口"); ends("JR武蔵野線", "府中本町", "西船橋");
        for (String name : new String[] {"東京メトロ丸ノ内支線", "都電荒川線(東京さくらトラム)", "東武野田線(東武アーバンパークライン)", "京成松戸線(新京成線)", "東京臨海高速鉄道りんかい線"}) assertTrue(name, catalog.entries.contains(catalog.find(name)));
        // 枝は一覧に出さず、路線と一緒に扱います。
        String[][] branches = {{"JR湘南新宿ライン", "JR湘南新宿ライン(高崎線)", "JR湘南新宿ライン(東海道線)"}, {"JR青梅線", "JR青梅線(短絡線)"}, {"JR京葉線", "JR京葉線(西船橋〜市川塩浜)", "JR京葉線(西船橋〜南船橋)"}, {"東武伊勢崎線(東武スカイツリーライン)", "東武伊勢崎線(押上〜曳舟)"}};
        for (String[] each : branches) {
            List<String> found = new ArrayList<String>();
            for (RouteCatalog.Entry branch : catalog.find(each[0]).branches) { found.add(branch.name); assertFalse(catalog.entries.contains(branch)); }
            assertEquals(Arrays.asList(each).subList(1, each.length), found);
        }
        assertNull(catalog.find("京急線快特(三崎口)")); assertNull(catalog.find("JR湘南新宿ライン(高崎線・東海道線)"));
    }
    private void sign(String route, String station, String code, String kana, String roman) {
        RouteCatalog.Entry entry = catalog.find(route);
        Map.Entry<RouteCatalog.Entry, Integer> found = entry.station(station, entry.stationX[0], entry.stationZ[0]);
        assertNotNull(route + station, found);
        assertEquals(Arrays.asList(code, kana, roman), Arrays.asList(found.getKey().codes[found.getValue()], found.getKey().kana[found.getValue()], found.getKey().roman[found.getValue()]));
    }
    @Test public void stationsHaveNumbersAndReadings() {
        sign("JR山手線", "新宿", "JY17", "しんじゅく", "Shinjuku"); sign("東京メトロ丸ノ内支線", "中野坂上", "M06", "なかのさかうえ", "Nakano-sakaue");
        sign("JR湘南新宿ライン", "宮原", "", "みやはら", "Miyahara"); sign("JR中央本線", "大月", "CO32", "おおつき", "Ōtsuki"); sign("京急本線", "泉岳寺", "A07", "せんがくじ", "Sengakuji");
        sign("東武伊勢崎線(東武スカイツリーライン)", "押上", "TS03", "おしあげ", "Oshiage"); sign("東武伊勢崎線(東武スカイツリーライン)", "北千住", "TS09", "きたせんじゅ", "Kita-Senju");
        sign("京成松戸線(新京成線)", "松戸", "KS88", "まつど", "Matsudo"); sign("金沢シーサイドライン", "新杉田", "1", "しんすぎた", "Shin-Sugita");
        sign("JR中央本線", "高尾", "CO24", "たかお", "Takao"); sign("JR中央線快速", "高尾", "JC24", "たかお", "Takao"); sign("JR相模線", "橋本", "JG28", "はしもと", "Hashimoto");
        sign("東京メトロ千代田線", "綾瀬", "C19", "あやせ", "Ayase"); sign("東京メトロ千代田線北綾瀬支線", "北綾瀬", "C20", "きたあやせ", "Kita-ayase");
        sign("JR八高南線", "高麗川", "JW09", "こまがわ", "Komagawa"); sign("JR川越線(八高・川越線)", "川越", "JW14", "かわごえ", "Kawagoe");
        // 会社で表記の違う「ケ」でも見つかります。
        sign("都営新宿線", "市ケ谷", "S04", "いちがや", "Ichigaya");
        assertArrayEquals(new String[] {"しんじゅく", "Shinjuku"}, catalog.reading("新宿")); assertNull(catalog.reading("自作駅"));
        for (RouteCatalog.Entry entry : catalog.all) {
            Set<String> codes = new HashSet<String>();
            int numbered = 0;
            for (int i = 0; i < entry.stations.length; i++) if (!entry.stations[i].isEmpty()) {
                assertTrue(entry.name + entry.stations[i] + entry.kana[i], entry.kana[i].matches("[ぁ-ゖー・]+")); assertFalse(entry.name + entry.stations[i], entry.roman[i].isEmpty());
                assertTrue(entry.name + entry.codes[i], entry.codes[i].matches("([A-Z][A-Za-z]*)?\\d{1,2}|"));
                if (entry.codes[i].isEmpty()) continue;
                numbered++;
                // 都営大江戸線の都庁前は、2回通ります。
                assertTrue(entry.name + " " + entry.stations[i] + " " + entry.codes[i], codes.add(entry.codes[i]) || entry.stations[i].equals("都庁前"));
            }
            // 相互直通の区間などを除き、番号は1つずつ変わります。番号の飛ぶ駅が続けば、抜けている駅があります。
            int jumps = 0;
            for (int i = 1; i < entry.stations.length; i++) {
                String a = entry.codes[i - 1], b = entry.codes[i];
                if (!a.isEmpty() && !b.isEmpty() && a.replaceAll("\\d", "").equals(b.replaceAll("\\d", "")) && Math.abs(Integer.parseInt(a.replaceAll("\\D", "")) - Integer.parseInt(b.replaceAll("\\D", ""))) != 1) jumps++;
            }
            assertTrue(entry.name + " 番号の飛び " + jumps, entry.name.equals("京成成田空港線(成田スカイアクセス線)") || jumps <= 3 && (numbered < 8 || jumps < numbered / 4));
        }
    }
    private void ends(String route, int stations, double kilometers, String first, String last) {
        RouteCatalog.Entry entry = catalog.find(route);
        assertNotNull(route, entry);
        assertEquals(route + Arrays.toString(entry.stations), stations, entry.stations.length);
        assertEquals(route, first, entry.stations[0]); assertEquals(route, last, entry.stations[stations - 1]);
        // 座標の縮尺は東京で1なので、緯度1度あたりの長さから、路線の緯度での縮尺を求めます。
        double middle = (entry.z[0] + entry.z[entry.z.length - 1]) / 2, latitude = RouteCatalog.LATITUDE - middle / (RouteCatalog.z(35) - RouteCatalog.z(36)), length = 0;
        for (int i = 1; i < entry.x.length; i++) length += Math.hypot(entry.x[i] - entry.x[i - 1], entry.z[i] - entry.z[i - 1]);
        length *= Math.cos(Math.toRadians(latitude)) / Math.cos(Math.toRadians(RouteCatalog.LATITUDE)) / 1000;
        assertEquals(route + "の長さ", kilometers, length, 0.8);
    }
    /** 駅の数と営業キロで、駅の抜けと、折り返しや途切れのある線形を見つけます。 */
    @Test public void routesAroundTheExtendedAreaAreComplete() {
        ends("JR両毛線", 22, 91.7, "小山", "高崎"); ends("JR水戸線", 16, 50.2, "小山", "友部"); ends("JR日光線", 7, 40.5, "日光", "宇都宮"); ends("JR東金線", 5, 13.8, "大網", "成東");
        ends("JR鹿島線", 6, 17.4, "鹿島サッカースタジアム", "香取"); ends("JR伊東線", 6, 16.9, "熱海", "伊東");
        ends("東武佐野線", 10, 22.1, "館林", "葛生"); ends("東武小泉線", 7, 12.0, "館林", "西小泉"); ends("東武桐生線", 8, 20.3, "太田", "赤城"); ends("東武宇都宮線", 11, 24.3, "新栃木", "東武宇都宮");
        ends("京成東成田線", 2, 7.1, "京成成田", "東成田"); ends("芝山鉄道", 2, 2.2, "東成田", "芝山千代田"); ends("秩父鉄道", 37, 71.7, "羽生", "三峰口"); ends("上毛電鉄", 23, 25.4, "西桐生", "中央前橋");
        ends("わたらせ渓谷鐵道", 17, 44.1, "桐生", "間藤"); ends("真岡鐵道", 17, 41.9, "下館", "茂木"); ends("宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)", 19, 14.6, "宇都宮駅東口", "芳賀・高根沢工業団地"); ends("いすみ鉄道", 14, 26.8, "大原", "上総中野");
        ends("箱根登山鉄道", 11, 15.0, "小田原", "強羅"); ends("富士急行線", 18, 26.6, "大月", "河口湖"); ends("銚子電鉄", 10, 6.4, "銚子", "外川");
        RouteCatalog.Entry branch = catalog.find("東武小泉線(東小泉〜太田)");
        assertFalse(catalog.entries.contains(branch)); assertTrue(catalog.find("東武小泉線").branches.contains(branch)); assertArrayEquals(new String[] {"東小泉", "竜舞", "太田"}, branch.stations);
        sign("秩父鉄道", "永田", "CR16", "ながた", "Nagata"); sign("富士急行線", "赤坂", "FJ05", "あかさか", "Akasaka"); sign("上毛電鉄", "赤坂", "", "あかさか", "Akasaka");
        sign("JR水戸線", "小田林", "", "おたばやし", "Otabayashi"); sign("箱根登山鉄道", "強羅", "OH57", "ごうら", "Gōra"); sign("芝山鉄道", "芝山千代田", "SR01", "しばやまちよだ", "Shibayama-Chiyoda");
    }
    /** 西船橋から京葉線への2本は、本線の線の上で終わります。 */
    @Test public void keiyoBranchesEndOnTheMainLine() {
        RouteCatalog.Entry main = catalog.find("JR京葉線");
        for (String name : new String[] {"JR京葉線(西船橋〜市川塩浜)", "JR京葉線(西船橋〜南船橋)"}) {
            RouteCatalog.Entry entry = catalog.find(name);
            assertEquals(Arrays.asList("西船橋", ""), Arrays.asList(entry.stations)); assertEquals(1, entry.stationCount()); assertEquals(main.rgb, entry.rgb);
            double x = entry.x[entry.x.length - 1], z = entry.z[entry.z.length - 1], best = Double.MAX_VALUE;
            for (int i = 1; i < main.x.length; i++) best = Math.min(best, java.awt.geom.Line2D.ptSegDist(main.x[i - 1], main.z[i - 1], main.x[i], main.z[i], x, z));
            assertEquals(name, 0, best, 1);
        }
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("k"));
        Route route = book.add(main, RouteAlignment.PRESET);
        assertEquals("西船橋を含む駅の数です", 19, route.stations()); assertEquals(19, main.stationCount()); assertEquals(2, route.parts.size());
        RouteAlignment moved = new RouteAlignment(RouteAlignment.PRESET.x + 50, RouteAlignment.PRESET.z, RouteAlignment.PRESET.scale, 0, 0);
        book.relocate(catalog, RouteAlignment.PRESET, moved);
        List<RouteLayout.Line> lines = RouteLayout.prepare(Arrays.asList(route), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(catalog, moved, Collections.<RailLine>emptyList()));
        assertEquals(3, lines.size());
        for (int i = 0; i < 2; i++) {
            Route.Part part = route.parts.get(i);
            RouteCatalog.Entry entry = catalog.find(part.shape);
            assertTrue(part.points.get(1).via); assertEquals(moved.worldX(entry.stationX[1]), part.points.get(1).x, 0.01);
            RouteLayout.Line line = lines.get(i + 1);
            assertEquals("合流点まで描きます", part.points.get(1).x, line.x[line.x.length - 1], 6); assertTrue(line.joinEnd >= 0); assertEquals("JR京葉線", line.captions.get(0).name);
        }
    }
    /** むさしの号・しもうさ号と特急湘南が通る線路です。駅から出て、相手の線の上で終わります。 */
    @Test public void throughTrainBranchesJoinTheirMainLines() {
        String[][] links = {{"JR武蔵野線大宮支線", "武蔵浦和", "JR湘南新宿ライン", "3500", "4600"}, {"JR武蔵野線西浦和支線", "西浦和", "JR武蔵野線大宮支線", "1200", "2600"},
            {"JR武蔵野線国立支線", "国立", "JR武蔵野線", "1800", "2800"}, {"JR東海道貨物線", "羽沢横浜国大", "JR横須賀線", "5400", "6200"}};
        for (String[] link : links) {
            RouteCatalog.Entry entry = catalog.find(link[0]), main = catalog.find(link[2]);
            assertEquals(Arrays.asList(link[1], ""), Arrays.asList(entry.stations));
            double length = 0, best = Double.MAX_VALUE;
            for (int i = 1; i < entry.x.length; i++) length += Math.hypot(entry.x[i] - entry.x[i - 1], entry.z[i] - entry.z[i - 1]);
            assertTrue(link[0] + " " + length, length > Integer.parseInt(link[3]) && length < Integer.parseInt(link[4]));
            for (int i = 1; i < main.x.length; i++)
                best = Math.min(best, java.awt.geom.Line2D.ptSegDist(main.x[i - 1], main.z[i - 1], main.x[i], main.z[i], entry.x[entry.x.length - 1], entry.z[entry.z.length - 1]));
            assertEquals(link[0], 0, best, 1);
        }
    }
    /** 0.30.2までの版で登録した路線には、その後に加わった支線だけを足します。 */
    @Test public void laterBranchesAreAddedOnce() {
        java.nio.file.Path folder = temporary.getRoot().toPath().resolve("later");
        RouteBook book = new RouteBook(folder);
        RouteAlignment.PRESET.save(book.alignmentFile());
        for (String name : new String[] {"JR武蔵野線", "JR中央線快速", "相鉄・JR直通線"}) { Route route = old(book, name, name); route.sections = 2; book.save(route); }
        book = new RouteBook(folder);
        assertEquals(4, book.routes().size());
        assertNull("消してあった京葉線の枝は戻しません", names(book, "JR京葉線(西船橋〜市川塩浜)"));
        assertEquals(Arrays.asList("国立", ""), part(book, "JR武蔵野線", "JR武蔵野線国立支線")); assertEquals(24, names(book, "JR中央線快速").size());
        assertEquals(Arrays.asList("武蔵浦和", ""), part(book, "JR武蔵野線", "JR武蔵野線大宮支線")); assertEquals(Arrays.asList("西浦和", ""), part(book, "JR武蔵野線", "JR武蔵野線西浦和支線"));
        assertEquals(4, new RouteBook(folder).routes().size());
    }
    /** 描くときに点を省いても、実在の路線のどこも線から離れません。富士山や大平台の折り返しを含みます。 */
    @Test public void straighteningNeverLeavesTheRealLine() {
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        for (RouteCoverage.Shape shape : coverage.shapes()) for (double scale : new double[] {0.05, 0.25, 1, 4}) {
            int count = shape.x.length, at = 0;
            double[] points = new double[count * 2];
            for (int i = 0; i < count; i++) { points[i * 2] = (shape.x[i] - shape.x[0]) * scale; points[i * 2 + 1] = (shape.z[i] - shape.z[0]) * scale; }
            double[] kept = points.clone();
            int used = RoutePainter.straighten(kept, count);
            for (int i = 0; i < count; i++) {
                double x = points[i * 2], z = points[i * 2 + 1];
                if (at < used - 1 && x == kept[at * 2 + 2] && z == kept[at * 2 + 3]) { at++; continue; }
                double best = Double.MAX_VALUE;
                for (int k = Math.max(0, at - 1); k <= Math.min(used - 2, at + 1); k++) {
                    double dx = kept[k * 2 + 2] - kept[k * 2], dz = kept[k * 2 + 3] - kept[k * 2 + 1], square = dx * dx + dz * dz;
                    double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((x - kept[k * 2]) * dx + (z - kept[k * 2 + 1]) * dz) / square));
                    best = Math.min(best, RouteLayout.length(x - kept[k * 2] - dx * t, z - kept[k * 2 + 1] - dz * t));
                }
                assertTrue(shape.entry.name + " " + scale + "倍の点" + i + "のずれ " + best, best < 1);
            }
        }
    }
    /** 路線の枝の駅です。 */
    private static List<String> part(RouteBook book, String shape, String branch) {
        List<String> result = null;
        for (Route.Part part : book.find(shape).parts) if (part.shape.equals(branch)) {
            assertNull("同じ枝は1つだけです: " + branch, result);
            result = new ArrayList<String>();
            for (Route.Stop stop : part.points) result.add(stop.name);
        }
        return result;
    }
    /** 0.31.16まで別の路線だった武蔵野線の支線は武蔵野線の枝に、川越線の2つは新しい名前になります。 */
    @Test public void version0317BranchesAndNames() {
        for (boolean registered : new boolean[] {false, true}) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("v10" + registered);
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            if (registered) { Route main = old(book, "JR武蔵野線", "JR武蔵野線"); main.sections = 9; main.hidden = true; book.save(main); }
            for (String[] each : new String[][] {{"JR武蔵野線大宮支線", "JR武蔵野線大宮支線"}, {"JR武蔵野線西浦和支線", "JR武蔵野線西浦和支線"}, {"JR武蔵野線国立支線", "JR武蔵野線国立支線"},
                    {"JR川越線", "JR川越線(埼京・川越線)"}, {"JR川越線(川越〜高麗川)", "JR川越線(八高・川越線)"}}) {
                Route route = old(book, each[0], each[1]);
                RouteCatalog.Entry entry = catalog.find(each[1]);
                int last = entry.stations.length - 1;
                if (entry.stations[last].isEmpty()) route.stops.add(new Route.Stop("", RouteAlignment.PRESET.worldX(entry.stationX[last]), RouteAlignment.PRESET.worldZ(entry.stationZ[last]), true));
                route.sections = 9; route.only = each[0].endsWith("国立支線"); book.save(route);
            }
            book = new RouteBook(folder);
            assertEquals(3, book.routes().size());
            for (String branch : new String[] {"JR武蔵野線大宮支線", "JR武蔵野線西浦和支線", "JR武蔵野線国立支線"}) { assertNull(names(book, branch)); assertEquals(2, part(book, "JR武蔵野線", branch).size()); }
            Route main = book.find("JR武蔵野線");
            assertEquals("新しく加えた武蔵野線は、支線と同じ表示です", false, main.hidden); assertTrue("「のみ」で選んだ支線の選択を引き継ぎます", main.only);
            assertEquals("JR川越線(埼京・川越線)", book.find("JR川越線(埼京・川越線)").name); assertEquals("JR川越線(八高・川越線)", book.find("JR川越線(八高・川越線)").name);
            assertEquals(3, new RouteBook(folder).routes().size());
        }
        assertNull(catalog.find("JR川越線")); assertNull(catalog.find("JR川越線(川越〜高麗川)"));
        for (String branch : new String[] {"JR武蔵野線大宮支線", "JR武蔵野線西浦和支線", "JR武蔵野線国立支線"}) assertEquals("JR武蔵野線", catalog.find(branch).parent);
    }
    private Route old(RouteBook book, String shape, String... sources) {
        Route route = new Route();
        route.name = route.shape = shape;
        for (String source : sources) {
            RouteCatalog.Entry entry = catalog.find(source);
            for (int i = 0; i < entry.stations.length; i++) {
                final String name = entry.stations[i];
                if (!name.isEmpty() && route.stops.stream().noneMatch(stop -> stop.name.equals(name)))
                    route.stops.add(new Route.Stop(name, RouteAlignment.PRESET.worldX(entry.stationX[i]), RouteAlignment.PRESET.worldZ(entry.stationZ[i]), false));
            }
        }
        book.routes().add(route); book.save(route);
        return route;
    }
    private static List<String> names(RouteBook book, String shape) {
        List<String> result = null;
        for (Route route : book.routes()) if (route.shape.equals(shape)) {
            assertNull("同じ路線は1つだけです: " + shape, result);
            result = new ArrayList<String>();
            for (Route.Stop stop : route.stops) result.add(stop.name);
        }
        return result;
    }
    @Test public void registeredRoutesMoveToTheNewSections() {
        java.nio.file.Path folder = temporary.getRoot().toPath().resolve("sections");
        RouteBook book = new RouteBook(folder);
        RouteAlignment.PRESET.save(book.alignmentFile());
        old(book, "JR中央本線", "JR中央線快速", "JR中央本線").name = "中央東線";
        book.save(book.routes().get(0));
        Route utsunomiya = old(book, "JR宇都宮線", "JR宇都宮線");
        utsunomiya.stops.removeIf(stop -> stop.name.equals("尾久"));
        book.save(utsunomiya);
        Route takasaki = old(book, "JR高崎線", "JR高崎線");
        takasaki.stops.removeIf(stop -> stop.name.equals("東京") || stop.name.equals("尾久")); takasaki.hidden = true; book.save(takasaki);
        Route main = old(book, "京急本線", "京急本線");
        main.stops.remove(0); book.save(main);
        old(book, "京急線快特(三崎口)", "京急本線", "京急久里浜線");
        Route north = old(book, "東北新幹線", "東北新幹線"); north.stops.removeIf(stop -> stop.name.equals("宇都宮")); book.save(north); old(book, "JR武蔵野線", "JR武蔵野線");
        // 0.30.0で加わった路線です。
        Route old = old(book, "JR武蔵野線(西船橋〜市川塩浜)", "JR京葉線(西船橋〜市川塩浜)");
        old.sections = 1; old.stops.add(new Route.Stop("市川塩浜", RouteAlignment.PRESET.worldX(catalog.find("JR京葉線").stationX[8]), RouteAlignment.PRESET.worldZ(catalog.find("JR京葉線").stationZ[8]), false));
        book.save(old);
        // 取手より先の駅を消してあった路線は、新しい区切りに何も残りません。
        old(book, "JR常磐線(中距離)", "JR常磐線快速"); old(book, "JR山手線", "JR山手線"); old(book, "JR青梅線", "JR青梅線");

        book = new RouteBook(folder);
        assertEquals("高尾", names(book, "JR中央本線").get(0)); assertEquals("大月", names(book, "JR中央本線").get(names(book, "JR中央本線").size() - 1));
        assertEquals("付け直した名前は残します", "中央東線", book.find(catalog.find("JR中央本線")).name);
        List<String> trunk = names(book, "JR宇都宮線");
        assertEquals("東京", trunk.get(0)); assertEquals("宇都宮", trunk.get(trunk.size() - 1)); assertFalse("消した駅は戻しません", trunk.contains("尾久"));
        assertEquals("上野", names(book, "JR高崎線").get(0)); assertFalse(book.find("JR宇都宮線").hidden); assertTrue(book.find("JR高崎線").hidden);
        assertEquals(Arrays.asList(catalog.find("京急本線").stations), names(book, "京急本線"));
        assertEquals(Arrays.asList(catalog.find("京急久里浜線").stations), names(book, "京急久里浜線")); assertNull(names(book, "京急線快特(三崎口)"));
        assertEquals(Arrays.asList("東京", "上野", "大宮", "小山", "宇都宮"), names(book, "東北新幹線")); assertEquals("西船橋", names(book, "JR武蔵野線").get(names(book, "JR武蔵野線").size() - 1));
        assertEquals("京葉線の枝になります", 2, book.find("JR京葉線").parts.size());
        assertNull(names(book, "JR武蔵野線(西船橋〜市川塩浜)"));
        assertEquals(Arrays.asList("武蔵浦和", ""), part(book, "JR武蔵野線", "JR武蔵野線大宮支線")); assertEquals(Arrays.asList("西浦和", ""), part(book, "JR武蔵野線", "JR武蔵野線西浦和支線"));
        assertEquals("JR青梅線(短絡線)", book.find("JR青梅線").parts.get(0).shape); assertEquals(2, book.find("JR青梅線").parts.get(0).points.size()); assertEquals(25, names(book, "JR青梅線").size());
        assertNull(names(book, "JR常磐線(中距離)")); assertNull(names(book, "JR常磐線")); assertEquals(30, names(book, "JR山手線").size());
        assertTrue(new File(folder.toFile(), "京急線快特(三崎口).json.bak").isFile()); assertFalse(new File(folder.toFile(), "京急線快特(三崎口).json").exists());
        // 移した後に消した路線は、読み直しても作り直しません。
        int count = book.routes().size();
        book.delete(book.find(catalog.find("京急久里浜線")));
        assertEquals(count - 1, new RouteBook(folder).routes().size());
    }
    /** 0.31.0までの版で登録した路線を、0.31.1のまとめ方と名前へ移します。 */
    @Test public void version031RoutesAreMergedAndRenamed() {
        java.nio.file.Path folder = temporary.getRoot().toPath().resolve("merged");
        RouteBook book = new RouteBook(folder);
        RouteAlignment.PRESET.save(book.alignmentFile());
        String[][] before = {{"JR湘南新宿ライン", "JR湘南新宿ライン"}, {"JR湘南新宿ライン(高崎線)", "JR湘南新宿ライン(高崎線)"}, {"JR青梅線(短絡線)", "JR青梅線(短絡線)"},
            {"JR高崎線", "JR高崎線"}, {"JR横須賀・総武快速線", "JR横須賀線", "JR総武快速線"}, {"JR八高線", "JR八高南線"}, {"JR八高線(高麗川以北)", "JR八高北線"}, {"JR常磐線(中距離)", "JR常磐線"},
            {"JR内房線", "JR内房線"}, {"JR内房線(君津以南)", "JR内房線"}, {"JR成田線", "JR総武本線", "JR成田線", "JR成田線空港支線"}, {"JR成田線(佐倉〜銚子)", "JR成田線"},
            {"西武池袋線", "西武池袋線"}, {"西武池袋線(飯能以西)", "西武池袋線"}, {"東武スカイツリーライン(押上)", "東武伊勢崎線(押上〜曳舟)"}, {"東武スカイツリーライン", "東武伊勢崎線(東武スカイツリーライン)"},
            {"京成松戸線", "京成松戸線(新京成線)"}, {"りんかい線", "東京臨海高速鉄道りんかい線"}, {"東京さくらトラム(都電荒川線)", "都電荒川線(東京さくらトラム)"}, {"東京メトロ丸ノ内線分岐線", "東京メトロ丸ノ内支線"}, {"東武アーバンパークライン", "東武野田線(東武アーバンパークライン)"}};
        for (String[] each : before) old(book, each[0], Arrays.copyOfRange(each, 1, each.length)).sections = 3;
        // 当時の区切りに合わせます。
        book.find("JR高崎線").stops.removeIf(stop -> Arrays.asList("東京 上野 尾久 赤羽 浦和 さいたま新都心".split(" ")).contains(stop.name));
        book.find("JR内房線").stops.removeIf(stop -> Arrays.asList("青堀 大貫 佐貫町 上総湊".split(" ")).contains(stop.name));
        book.find("JR内房線(君津以南)").stops.removeIf(stop -> !Arrays.asList("君津 青堀 大貫 佐貫町 上総湊".split(" ")).contains(stop.name));
        book.find("西武池袋線").stops.removeIf(stop -> Arrays.asList("東飯能 高麗 武蔵横手 東吾野 吾野".split(" ")).contains(stop.name));
        book.find("西武池袋線(飯能以西)").stops.removeIf(stop -> !Arrays.asList("飯能 東飯能 高麗 武蔵横手 東吾野 吾野".split(" ")).contains(stop.name));
        book.find("JR成田線").stops.removeIf(stop -> !Arrays.asList("千葉 東千葉 都賀 四街道 物井 佐倉 酒々井 成田 空港第2ビル 成田空港".split(" ")).contains(stop.name));
        book.find("JR成田線(佐倉〜銚子)").stops.removeIf(stop -> stop.name.equals("久住") || stop.name.equals("香取"));
        book.find("東武スカイツリーライン").stops.removeIf(stop -> stop.name.equals("北千住")); book.find("東武スカイツリーライン").name = "スカイツリー線";
        book.find("京成松戸線").symbol = "SL"; book.find("JR常磐線(中距離)").setRgb(0x123456);
        Route shared = old(book, "JR宇都宮線・高崎線", "JR宇都宮線");
        shared.sections = 3; shared.stops = new ArrayList<Route.Stop>(shared.stops.subList(0, 7));
        for (Route route : book.routes()) book.save(route);

        book = new RouteBook(folder);
        Set<String> shapes = new TreeSet<String>();
        for (Route route : book.routes()) { assertTrue(route.shape, shapes.add(route.shape)); assertTrue(route.shape, catalog.entries.contains(catalog.find(route.shape))); assertEquals(RouteSections.VERSION, route.sections); }
        assertEquals(new TreeSet<String>(Arrays.asList("JR湘南新宿ライン", "JR青梅線", "JR高崎線", "JR横須賀線", "JR総武快速線", "JR八高南線", "JR八高北線", "JR常磐線", "JR内房線", "JR成田線", "JR成田線空港支線", "西武池袋線",
            "東武伊勢崎線(東武スカイツリーライン)", "京成松戸線(新京成線)", "東京臨海高速鉄道りんかい線", "都電荒川線(東京さくらトラム)", "東京メトロ丸ノ内支線", "東武野田線(東武アーバンパークライン)")), shapes);
        for (String name : new String[] {"JR高崎線", "JR横須賀線", "JR総武快速線", "JR八高南線", "JR八高北線", "JR常磐線", "JR内房線", "JR成田線", "JR成田線空港支線", "西武池袋線", "東武伊勢崎線(東武スカイツリーライン)", "JR湘南新宿ライン"})
            assertEquals(name, Arrays.asList(catalog.find(name).stations), names(book, name));
        assertEquals("登録していた枝だけを移します", 1, book.find("JR湘南新宿ライン").parts.size()); assertEquals(18, book.find("JR湘南新宿ライン").parts.get(0).points.size());
        assertEquals("枝を持つ路線がなければ、一緒に登録します", Arrays.asList(catalog.find("JR青梅線").stations), names(book, "JR青梅線"));
        assertEquals("スカイツリー線", book.find("東武伊勢崎線(東武スカイツリーライン)").name); assertEquals(1, book.find("東武伊勢崎線(東武スカイツリーライン)").parts.size());
        assertEquals("KS", book.find("京成松戸線(新京成線)").symbol); assertEquals(0x123456, book.find("JR常磐線").rgb()); assertEquals("JR常磐線", book.find("JR常磐線").name);
        assertEquals("読み直しても変わりません", book.routes().size(), new RouteBook(folder).routes().size());
    }
    /** 終点を先へ延ばした路線です。前の終点を残していた路線と枝だけを延ばし、消してあった駅は戻しません。 */
    @Test public void extendedRoutesReachTheirNewEnds() {
        String[][] ends = {{"JR東海道線", "根府川", "熱海"}, {"JR宇都宮線", "間々田", "宇都宮"}, {"JR高崎線", "新町", "高崎"}, {"JR常磐線", "岩間", "水戸"}, {"JR八高北線", "北藤岡", "高崎"}, {"JR成田線", "水郷", "銚子"},
            {"JR総武本線", "八日市場", "銚子"}, {"JR外房線", "浪花", "安房鴨川"}, {"JR内房線", "上総湊", "安房鴨川"}, {"JR御殿場線", "岩波", "沼津"}, {"東海道新幹線", "小田原", "熱海"}, {"東北新幹線", "小山", "宇都宮"},
            {"上越新幹線", "本庄早稲田", "高崎"}, {"東武伊勢崎線", "県", "伊勢崎"}, {"東武日光線", "藤岡", "東武日光"}, {"京急久里浜線", "京急長沢", "三崎口"}, {"関東鉄道常総線", "大田郷", "下館"}};
        for (boolean cut : new boolean[] {false, true}) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("extended" + cut);
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            for (String[] each : ends) {
                List<String> all = Arrays.asList(catalog.find(each[0]).stations);
                assertEquals(each[2], all.get(all.size() - 1));
                int end = all.indexOf(each[1]);
                assertTrue(each[0], end > 0 && end < all.size() - 1);
                Route route = old(book, each[0], each[0]);
                // 始点の駅は消してあり、cutでは前の終点も消してあります。
                route.stops.removeIf(stop -> all.indexOf(stop.name) > (cut ? end - 1 : end) || stop.name.equals(all.get(0)) && end > 1);
                if (route.stops.size() < 2) route.stops.add(0, new Route.Stop("自分の駅", route.stops.get(0).x, route.stops.get(0).z + 50, false));
                route.sections = 6; book.save(route);
            }
            Route shonan = book.add(catalog.find("JR湘南新宿ライン"), RouteAlignment.PRESET);
            List<String> takasaki = Arrays.asList(catalog.find("JR湘南新宿ライン(高崎線)").stations);
            for (Route.Part part : shonan.parts) if (part.shape.equals("JR湘南新宿ライン(高崎線)")) part.points.removeIf(stop -> takasaki.indexOf(stop.name) > takasaki.indexOf("新町") - (cut ? 1 : 0));
            shonan.sections = 6; book.save(shonan);
            book = new RouteBook(folder);
            for (String[] each : ends) {
                List<String> found = names(book, each[0]), all = Arrays.asList(catalog.find(each[0]).stations);
                assertEquals(each[0], !cut, found.contains(each[2]));
                if (!cut) assertEquals(all.subList(all.indexOf(each[1]), all.size()), found.subList(found.indexOf(each[1]), found.size()));
                if (all.indexOf(each[1]) > 1) assertFalse("消した駅は戻しません", found.contains(all.get(0)));
            }
            for (Route.Part part : book.find("JR湘南新宿ライン").parts) if (part.shape.equals("JR湘南新宿ライン(高崎線)")) assertEquals(cut ? "神保原" : "高崎", part.points.get(part.points.size() - 1).name);
            // 0.31.0までに登録した外房線は、上総一ノ宮が終点です。
            Route sotobo = book.find("JR外房線");
            sotobo.stops = new ArrayList<Route.Stop>(sotobo.stops.subList(0, names(book, "JR外房線").indexOf("上総一ノ宮") + 1)); sotobo.sections = 3; book.save(sotobo);
            assertEquals("安房鴨川", names(new RouteBook(folder), "JR外房線").get(sotobo.stops.size() + 13));
            // 延ばした後に消した駅は、読み直しても戻しません。
            if (cut) continue;
            Route route = book.find("JR宇都宮線");
            route.stops.remove(route.stops.size() - 1); book.save(route);
            assertEquals("雀宮", names(new RouteBook(folder), "JR宇都宮線").get(names(new RouteBook(folder), "JR宇都宮線").size() - 1));
        }
    }
    /** 0.31.5と0.31.6で変えた名前・区切り・記号・色です。自分で変えた名前・記号・色は残します。 */
    @Test public void version0315NamesAndMarks() {
        for (boolean own : new boolean[] {false, true}) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("marks" + own);
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            Object[][] before = {{"西武園線", "西武西武園線", "SK", 0x00A840}, {"JR東海道貨物線(羽沢横浜国大〜東戸塚)", "JR東海道貨物線", "", 0xF68B1E}, {"相鉄・JR直通線", "相鉄・JR直通線", "SO", 0x0C1E56}, {"JR中央本線", "JR中央本線", "", 0x0067C0},
                {"JR相模線", "JR相模線", "", 0x009793}, {"JR八高南線", "JR八高南線", "", 0xA8A39D}, {"多摩モノレール", "多摩都市モノレール", "TT", 0xF58220}};
            for (Object[] each : before) {
                Route route = old(book, (String) each[0], (String) each[1]);
                RouteCatalog.Entry entry = catalog.find((String) each[1]);
                int last = entry.stations.length - 1;
                if (entry.stations[last].isEmpty()) route.stops.add(new Route.Stop("", RouteAlignment.PRESET.worldX(entry.stationX[last]), RouteAlignment.PRESET.worldZ(entry.stationZ[last]), true));
                route.sections = 7; route.symbol = own ? "ZZ" : (String) each[2]; route.setRgb(own ? 0x123456 : (Integer) each[3]); if (own) route.name = "自分" + each[0];
                book.save(route);
            }
            Route kawagoe = old(book, "JR川越線", "JR川越線(埼京・川越線)", "JR川越線(八高・川越線)");
            kawagoe.sections = 7; kawagoe.symbol = "JA"; kawagoe.setRgb(0x00AC9B); kawagoe.stops.removeIf(stop -> stop.name.equals("的場")); book.save(kawagoe);
            book = new RouteBook(folder);
            assertEquals(9, book.routes().size());
            for (Object[] each : before) {
                RouteCatalog.Entry entry = catalog.find((String) each[1]);
                Route route = book.find(entry);
                assertEquals(Arrays.asList(entry.stations), names(book, entry.name));
                assertEquals(own ? "自分" + each[0] : entry.name, route.name); assertEquals(own ? "ZZ" : entry.symbol, route.symbol); assertEquals(own ? 0x123456 : entry.rgb, route.rgb());
            }
            assertEquals(Arrays.asList(catalog.find("JR川越線(埼京・川越線)").stations), names(book, "JR川越線(埼京・川越線)")); assertEquals("JA", book.find("JR川越線(埼京・川越線)").symbol);
            assertEquals("JR川越線(埼京・川越線)", book.find("JR川越線(埼京・川越線)").name);
            Route west = book.find("JR川越線(八高・川越線)");
            assertEquals("JR川越線(八高・川越線)", west.name);
            assertEquals(Arrays.asList("川越", "西川越", "笠幡", "武蔵高萩", "高麗川"), names(book, west.shape)); assertEquals("JW", west.symbol); assertEquals(catalog.find("JR八高南線").rgb, west.rgb());
            assertEquals(Arrays.asList("JR川越線(八高・川越線)"), captions(RouteLayout.prepare(Arrays.asList(west), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList())).get(0)));
        }
        RouteCatalog.Entry tama = catalog.find("多摩都市モノレール");
        assertEquals("路線の色は記号と同じです", RouteBadge.style(tama).color, tama.rgb);
        RouteCatalog.Entry direct = catalog.find("相鉄・JR直通線"), saikyo = catalog.find("JR埼京線");
        assertEquals(saikyo.symbol, direct.symbol); assertEquals(saikyo.rgb, direct.rgb);
        assertEquals(RouteBadge.style(saikyo).form, RouteBadge.style(direct).form); assertEquals(RouteBadge.style(saikyo).color, RouteBadge.style(direct).color); assertEquals(RouteBadge.style(saikyo).text, RouteBadge.style(direct).text);
    }
    /** 千代田線の綾瀬〜北綾瀬は、支線に分けます。北綾瀬を消してあれば、支線は作りません。 */
    @Test public void kitaAyaseBranchIsSeparated() {
        for (boolean cut : new boolean[] {false, true}) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("chiyoda" + cut);
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            Route route = old(book, "東京メトロ千代田線", "東京メトロ千代田線", "東京メトロ千代田線北綾瀬支線");
            route.sections = 8; route.symbol = "C"; route.setRgb(0x123456); route.hidden = true;
            if (cut) route.stops.remove(route.stops.size() - 1);
            book.save(route);
            book = new RouteBook(folder);
            assertEquals(Arrays.asList(catalog.find("東京メトロ千代田線").stations), names(book, "東京メトロ千代田線"));
            assertEquals(cut ? null : Arrays.asList("綾瀬", "北綾瀬"), names(book, "東京メトロ千代田線北綾瀬支線"));
            if (cut) continue;
            Route branch = book.find("東京メトロ千代田線北綾瀬支線");
            assertEquals("C", branch.symbol); assertEquals("付けた色も引き継ぎます", 0x123456, branch.rgb()); assertTrue(branch.hidden);
            assertEquals(2, new RouteBook(folder).routes().size());
        }
    }
    /** 並走する路線の左右は、拡大・縮小しても入れ替わりません。 */
    @Test public void sidesStayTheSameAtEveryZoom() {
        String[][] pairs = {{"JR八高北線", "東武越生線"}, {"JR湘南新宿ライン", "JR高崎線"}, {"JR東海道線", "JR湘南新宿ライン"}, {"京成成田空港線(成田スカイアクセス線)", "北総鉄道北総線"}, {"JR成田線", "JR総武本線"}, {"JR埼京線", "JR湘南新宿ライン"}, {"東京メトロ有楽町線", "東京メトロ副都心線"}, {"JR山手線", "JR京浜東北線・根岸線"}};
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        for (int n = 0; n < pairs.length; n++) {
            RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("sides" + n));
            for (String name : pairs[n]) book.add(catalog.find(name), RouteAlignment.PRESET);
            List<RouteLayout.Line> lines = RouteLayout.prepare(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), coverage);
            RouteLayout.Line a = lines.get(0), b = null;
            for (RouteLayout.Line line : lines) if (b == null && line.route != a.route) b = line;
            List<int[]> samples = new ArrayList<int[]>();
            for (int i = 10; i < a.x.length - 10; i += 10) {
                int near = -1;
                double best = 30;
                for (int k = 10; k < b.x.length - 10; k++) { double distance = Math.hypot(b.x[k] - a.x[i], b.z[k] - a.z[i]); if (distance < best) { best = distance; near = k; } }
                if (near >= 0) samples.add(new int[] {i, near});
            }
            assertTrue(pairs[n][0], samples.size() > 5);
            int[] plus = new int[samples.size()], minus = new int[samples.size()];
            for (int level = 2; level < RouteLayout.LEVELS - 1; level++) {
                double width = RouteLayout.width(level);
                RouteLayout layout = RouteLayout.arrange(lines, width, null);
                RouteLayout.Line first = layout.lines.get(lines.indexOf(a)), second = layout.lines.get(lines.indexOf(b));
                for (int s = 0; s < samples.size(); s++) {
                    int i = samples.get(s)[0], k = samples.get(s)[1];
                    double dx = a.x[i + 5] - a.x[i - 5], dz = a.z[i + 5] - a.z[i - 5], length = Math.hypot(dx, dz);
                    double side = ((second.z[k] + second.oz[k] * width - first.z[i] - first.oz[i] * width) * dx - (second.x[k] + second.ox[k] * width - first.x[i] - first.ox[i] * width) * dz) / length;
                    if (side > width * 0.4) plus[s]++; else if (side < -width * 0.4) minus[s]++;
                }
            }
            int flips = 0;
            for (int s = 0; s < plus.length; s++) if (plus[s] > 0 && minus[s] > 0) flips++;
            System.out.println("Sides " + pairs[n][0] + " / " + pairs[n][1] + " " + flips + " of " + plus.length);
            assertTrue(pairs[n][0] + " " + flips + "/" + plus.length, flips <= plus.length * 0.04);
        }
    }
    /** 0.31.3で、名前だけを変えた路線です。 */
    @Test public void renamedRoutesKeepTheirStationsAndOwnNames() {
        String[][] names = {{"ニューシャトル", "埼玉新都市交通伊奈線(ニューシャトル)"}, {"京成成田スカイアクセス線", "京成成田空港線(成田スカイアクセス線)"}, {"西武山口線", "西武山口線(レオライナー)"}, {"ゆりかもめ", "東京臨海新交通臨海線(ゆりかもめ)"}};
        for (int version : new int[] {0, 5}) for (String own : new String[] {null, "自分の名前"}) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("renamed" + version + (own != null));
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            for (String[] each : names) { Route route = old(book, each[0], each[1]); route.sections = version; if (own != null) route.name = own + each[0]; book.save(route); }
            book = new RouteBook(folder);
            assertEquals(4, book.routes().size());
            for (String[] each : names) {
                assertNull(catalog.find(each[0]));
                assertEquals(own == null ? each[1] : own + each[0], book.find(each[1]).name);
                assertEquals(Arrays.asList(catalog.find(each[1]).stations), names(book, each[1]));
            }
        }
        assertEquals(RouteBadge.Form.DISC, RouteBadge.style(catalog.find(names[3][1])).form); assertEquals(RouteBadge.Form.HEXAGON, RouteBadge.style(catalog.find(names[0][1])).form);
        assertEquals(0xEE7A00, RouteBadge.style(catalog.find(names[1][1])).color); assertEquals(RouteBadge.Form.RINKAI, RouteBadge.style(catalog.find("東京臨海高速鉄道りんかい線")).form);
    }
    /** 0.31.1で佐倉からにした成田線は、千葉まで延ばします。消した駅と、その後の変更は戻しません。 */
    @Test public void naritaLineStartsAtChibaAgain() {
        List<String> all = Arrays.asList(catalog.find("JR成田線").stations);
        for (String shape : new String[] {"JR成田線", "JR成田線(佐倉〜銚子)"}) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("narita" + shape.length());
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            Route route = old(book, shape, "JR成田線");
            route.sections = shape.equals("JR成田線") ? 4 : 3;
            route.stops.removeIf(stop -> all.indexOf(stop.name) < 5 || stop.name.equals("滑河")); book.save(route);
            book = new RouteBook(folder);
            List<String> expected = new ArrayList<String>(all);
            expected.remove("滑河");
            assertEquals(1, book.routes().size()); assertEquals(expected, names(book, "JR成田線"));
            route = book.find("JR成田線");
            route.stops.remove(0); book.save(route);
            assertEquals("東千葉", names(new RouteBook(folder), "JR成田線").get(0));
        }
    }
    /** 宇都宮線と高崎線は、両方を表示している間だけ大宮までを1本にまとめます。青梅線は、青梅から先だけ表記を変えます。 */
    @Test public void sharedAndPartialSectionsChangeOnlyTheCaption() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("captions"));
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        RouteFinder finder = new RouteFinder(Collections.<RailLine>emptyList());
        Route utsunomiya = book.add(catalog.find("JR宇都宮線"), RouteAlignment.PRESET), takasaki = book.add(catalog.find("JR高崎線"), RouteAlignment.PRESET);
        List<RouteLayout.Line> lines = RouteLayout.prepare(book.visibleCopies(), finder, coverage);
        assertEquals(2, lines.size()); assertSame(takasaki, lines.get(1).route.source); assertEquals("大宮", lines.get(1).route.stops.get(0).name); assertEquals(25, takasaki.stops.size());
        assertEquals(Arrays.asList("JR宇都宮線・高崎線", "JR宇都宮線"), captions(lines.get(0))); assertEquals(Arrays.asList("JR高崎線"), captions(lines.get(1)));
        RouteLayout layout = RouteLayout.arrange(lines, 12, null);
        for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals("上野") || station.stop.name.equals("大宮")) {
            StationPlaces places = StationPlaces.of(station, book, Collections.<RailLine>emptyList());
            List<String> names = new ArrayList<String>();
            for (StationPlaces.Place place : places.places) names.add(place.code + " " + place.name);
            assertEquals(station.stop.name.equals("上野") ? Arrays.asList("JU02 JR宇都宮線・高崎線") : Arrays.asList("JU07 JR宇都宮線", "JU07 JR高崎線"), names);
            assertEquals(station.stop.name.equals("上野") ? "うえの" : "おおみや", places.kana);
        }
        utsunomiya.hidden = true;
        lines = RouteLayout.prepare(book.visibleCopies(), finder, coverage);
        assertEquals(1, lines.size()); assertEquals("東京", lines.get(0).route.stops.get(0).name); assertEquals(Arrays.asList("JR高崎線"), captions(lines.get(0)));
        utsunomiya.hidden = false; takasaki.hidden = true;
        assertEquals(Arrays.asList("JR宇都宮線"), captions(RouteLayout.prepare(book.visibleCopies(), finder, coverage).get(0)));
        // まとめる区間の駅を片方だけ消していたら、別々に描きます。
        takasaki.hidden = false; utsunomiya.stops.remove(1);
        assertEquals(Arrays.asList("JR宇都宮線"), captions(RouteLayout.prepare(book.visibleCopies(), finder, coverage).get(0)));
        Route ome = new RouteBook(temporary.getRoot().toPath().resolve("ome")).add(catalog.find("JR青梅線"), RouteAlignment.PRESET);
        RouteLayout.Line line = RouteLayout.prepare(Arrays.asList(ome), finder, coverage).get(0);
        assertEquals(Arrays.asList("JR青梅線", "JR青梅線(東京アドベンチャーライン)"), captions(line));
        assertEquals("JR青梅線", line.name(line.stops[12])); assertEquals("青梅", ome.stops.get(12).name); assertEquals("JR青梅線(東京アドベンチャーライン)", line.name(line.stops[13])); assertEquals("JR青梅線(東京アドベンチャーライン)", line.name(line.stops[24]));
        Route keihin = new RouteBook(temporary.getRoot().toPath().resolve("keihin")).add(catalog.find("JR京浜東北線・根岸線"), RouteAlignment.PRESET);
        line = RouteLayout.prepare(Arrays.asList(keihin), finder, coverage).get(0);
        assertEquals(Arrays.asList("JR京浜東北線", "JR根岸線"), captions(line)); assertEquals("登録名は変えません", "JR京浜東北線・根岸線", keihin.name);
        for (int i = 0; i < keihin.stops.size(); i++) if (keihin.stops.get(i).name.equals("横浜")) { assertEquals("JR京浜東北線", line.name(line.stops[i])); assertEquals("JR根岸線", line.name(line.stops[i + 1])); }
        ome.name = "自分の線";
        assertEquals(Arrays.asList("自分の線"), captions(RouteLayout.prepare(Arrays.asList(ome), finder, coverage).get(0)));
    }
    /** 新幹線は別々に登録し、表示している路線が重なる区間だけ、1本の線と並べた名前にします。 */
    @Test public void shinkansenLinesShareTheirCaptions() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("shinkansen"));
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        RouteFinder finder = new RouteFinder(Collections.<RailLine>emptyList());
        String[] names = {"東北新幹線", "上越新幹線", "北陸新幹線"};
        for (String name : names) book.add(catalog.find(name), RouteAlignment.PRESET);
        // 表示する路線(東北・上越・北陸の順)と、線ごとの「始めの駅: 表記」です。
        String[][] cases = {{"111", "東京: 東北・上越・北陸新幹線, 東北新幹線", "大宮: 上越・北陸新幹線"}, {"110", "東京: 東北・上越新幹線, 東北新幹線", "大宮: 上越新幹線"}, {"101", "東京: 東北・北陸新幹線, 東北新幹線", "大宮: 北陸新幹線"},
            {"011", "東京: 上越・北陸新幹線"}, {"100", "東京: 東北新幹線"}, {"010", "東京: 上越新幹線"}, {"001", "東京: 北陸新幹線"}};
        for (String[] each : cases) {
            for (int i = 0; i < 3; i++) book.find(names[i]).hidden = each[0].charAt(i) == '0';
            List<String> found = new ArrayList<String>();
            for (RouteLayout.Line line : RouteLayout.prepare(book.visibleCopies(), finder, coverage)) {
                found.add(line.list.get(0).name + ": " + String.join(", ", captions(line)));
                // 表記に隙間も重なりもありません。
                int next = 0;
                for (RouteLayout.Caption caption : line.captions) { assertEquals(next, caption.from); next = caption.to + 1; }
                assertEquals(line.x.length, next);
            }
            assertEquals(each[0], Arrays.asList(each).subList(1, each.length), found);
        }
        for (String name : names) book.find(name).hidden = false;
        RouteLayout layout = RouteLayout.arrange(RouteLayout.prepare(book.visibleCopies(), finder, coverage), 12, null);
        Map<String, List<String>> rows = new TreeMap<String, List<String>>();
        for (RouteLayout.Station station : layout.stations) {
            List<String> row = new ArrayList<String>();
            for (StationPlaces.Place place : StationPlaces.of(station, book, Collections.<RailLine>emptyList()).places) row.add(place.name);
            rows.put(station.stop.name, row);
        }
        assertEquals(Arrays.asList("東北・上越・北陸新幹線"), rows.get("上野")); assertEquals(Arrays.asList("東北新幹線", "上越・北陸新幹線"), rows.get("大宮"));
        assertEquals(Arrays.asList("上越・北陸新幹線"), rows.get("本庄早稲田")); assertEquals(Arrays.asList("上越・北陸新幹線"), rows.get("高崎")); assertEquals(Arrays.asList("東北新幹線"), rows.get("小山"));
        // 編集中の路線は、線形を直せるよう1本で描きます。
        List<Route> copies = book.visibleCopies();
        copies.get(2).apart = true;
        List<RouteLayout.Line> lines = RouteLayout.prepare(copies, finder, coverage);
        assertEquals(3, lines.size()); assertEquals(Arrays.asList("北陸新幹線"), captions(lines.get(2))); assertEquals("東京", lines.get(2).list.get(0).name);
        // 名前を付け直した路線は、そのまま並べます。
        book.find("北陸新幹線").name = "かがやき";
        assertEquals(Arrays.asList("東北新幹線・上越新幹線・かがやき", "東北新幹線"), captions(RouteLayout.prepare(book.visibleCopies(), finder, coverage).get(0)));
        assertEquals("JR宇都宮線・高崎線", RouteCatalog.join(Arrays.asList("JR宇都宮線", "JR高崎線")));
    }
    /** 0.31.27までに登録した新幹線と、名前を変えた路線を引き継ぎます。 */
    @Test public void version0328ShinkansenAndNames() {
        String[][] renamed = {{"東京モノレール", "東京モノレール羽田空港線"}, {"つくばエクスプレス", "首都圏新都市鉄道常磐新線(つくばエクスプレス)"}, {"北総線", "北総鉄道北総線"}, {"東葉高速線", "東葉高速鉄道東葉高速線"},
            {"埼玉高速鉄道線", "埼玉高速鉄道埼玉高速鉄道線(埼玉スタジアム線)"}, {"みなとみらい線", "横浜高速鉄道みなとみらい線"}, {"江ノ島電鉄", "江ノ島電鉄江ノ島電鉄線"}, {"宇都宮ライトレール", "宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)"}};
        // すべて登録・東京〜大宮だけ登録・大宮から先だけ登録の3通りです。
        for (int kind = 0; kind < 3; kind++) {
            java.nio.file.Path folder = temporary.getRoot().toPath().resolve("v28-" + kind);
            RouteBook book = new RouteBook(folder);
            RouteAlignment.PRESET.save(book.alignmentFile());
            if (kind != 2) { Route trunk = old(book, "東北・上越・北陸新幹線", "東北新幹線"); trunk.stops = new ArrayList<Route.Stop>(trunk.stops.subList(0, 3)); trunk.sections = 10; trunk.setRgb(0x008000); book.save(trunk); }
            if (kind != 1) {
                Route north = old(book, "東北新幹線", "東北新幹線"); north.stops = new ArrayList<Route.Stop>(north.stops.subList(2, 5)); north.sections = 10; north.setRgb(0x008000); book.save(north);
                Route west = old(book, "上越・北陸新幹線", "上越新幹線"); west.stops = new ArrayList<Route.Stop>(west.stops.subList(2, 6)); west.sections = 10; west.setRgb(0xF15A22); west.hidden = true; book.save(west);
            }
            for (String[] each : renamed) { Route route = old(book, each[0], each[1]); route.sections = 10; if (kind == 1) route.name = "自分の" + each[0]; book.save(route); }
            book = new RouteBook(folder);
            for (String[] each : renamed) { Route route = book.find(each[1]); assertEquals(kind == 1 ? "自分の" + each[0] : each[1], route.name); assertEquals(Arrays.asList(catalog.find(each[1]).stations), names(book, each[1])); assertNull(book.find(each[0])); }
            assertEquals(renamed.length + (kind == 1 ? 1 : 3), book.routes().size());
            for (String name : kind == 1 ? new String[] {"東北新幹線"} : new String[] {"東北新幹線", "上越新幹線", "北陸新幹線"}) {
                Route route = book.find(name);
                List<String> all = Arrays.asList(catalog.find(name).stations);
                assertEquals(name + kind, kind == 0 ? all : kind == 1 ? all.subList(0, 3) : all.subList(2, all.size()), names(book, name));
                assertEquals(name, route.name); assertEquals(name, catalog.find(name).rgb, route.rgb()); assertEquals(name, !name.startsWith("東北"), route.hidden);
                assertEquals(RouteSections.VERSION, route.sections);
            }
            assertEquals("読み直しても変わりません", book.routes().size(), new RouteBook(folder).routes().size());
        }
    }
    private static void up(RouteBook book, String name) {
        int index = book.routes().indexOf(book.find(name));
        book.arrange(Arrays.asList(index - 1, index), Arrays.asList(book.routes().get(index), book.routes().get(index - 1)));
    }
    /** まとめて加えた路線は1度に保存し、1つずつ加えたときと同じ順になります。整列は、変えた順を分類の中だけで標準へ戻します。 */
    @Test public void routesAreAddedTogetherAndSortedInsideTheirGroups() {
        RouteBook one = new RouteBook(temporary.getRoot().toPath().resolve("one")), all = new RouteBook(temporary.getRoot().toPath().resolve("all"));
        for (RouteCatalog.Entry entry : catalog.entries.subList(0, 30)) one.add(entry, RouteAlignment.PRESET);
        all.add(catalog.entries.get(3), RouteAlignment.PRESET);
        Route kept = all.find(catalog.entries.get(3)); kept.hidden = true; all.save(kept);
        long start = System.nanoTime();
        all.addAll(catalog.entries, RouteAlignment.PRESET);
        System.out.println("Add all routes: " + (System.nanoTime() - start) / 1000000 + " ms");
        assertSame("登録済みの路線は作り直しません", kept, all.find(catalog.entries.get(3))); assertTrue(kept.hidden);
        assertEquals(catalog.entries.size(), all.routes().size());
        assertFalse("自分で書いたファイルは読み直しません", all.reload());
        assertEquals(order(all), order(new RouteBook(all.folder)));
        for (List<Integer> places : RouteGroups.split(all.routes()).values()) assertTrue(all.sorted(places));
        for (List<Integer> places : RouteGroups.split(one.routes()).values()) assertTrue(one.sorted(places));
        List<String> standard = order(all);
        List<Integer> places = RouteGroups.split(all.routes()).get("東急");
        List<Route> reversed = new ArrayList<Route>();
        for (int place : places) reversed.add(0, all.routes().get(place));
        all.arrange(places, reversed);
        assertFalse(all.sorted(places)); assertNotEquals(standard, order(all));
        all.sort(Collections.singleton(places));
        assertEquals(standard, order(all)); assertEquals(standard, order(new RouteBook(all.folder)));
    }
    /** 以前に登録した路線は、1度だけ会社ごとの標準の並びにします。後から変えた順は残します。 */
    @Test public void routesFollowTheStandardOrderOfEachCompany() {
        java.nio.file.Path folder = temporary.getRoot().toPath().resolve("standard");
        RouteBook book = new RouteBook(folder);
        RouteAlignment.PRESET.save(book.alignmentFile());
        String[] before = {"西武新宿線", "京急大師線", "JR山手線", "西武多摩湖線", "西武国分寺線", "都営三田線", "西武池袋線", "京急本線", "都営浅草線", "JR中央本線"};
        for (int i = 0; i < before.length; i++) { Route route = old(book, before[i], before[i]); route.order = i; route.sections = 12; book.save(route); }
        List<String> after = Arrays.asList("西武池袋線", "京急本線", "JR山手線", "西武新宿線", "西武多摩湖線", "都営浅草線", "西武国分寺線", "京急大師線", "都営三田線", "JR中央本線");
        for (int i = 0; i < 2; i++) assertEquals(after, order(new RouteBook(folder)));
        book = new RouteBook(folder);
        up(book, "西武新宿線");
        assertEquals("後から変えた順は残します", 2, order(new RouteBook(folder)).indexOf("西武新宿線"));
        // 加えた路線は標準の並びの位置へ入り、利用者が変えた順は残ります。
        book = new RouteBook(temporary.getRoot().toPath().resolve("standard-add"));
        for (String name : new String[] {"西武新宿線", "JR山手線", "西武多摩川線", "西武池袋線", "西武拝島線", "西武秩父線", "JR中央本線"}) book.add(catalog.find(name), RouteAlignment.PRESET);
        assertEquals(Arrays.asList("西武池袋線", "西武秩父線", "西武新宿線", "JR山手線", "西武拝島線", "西武多摩川線", "JR中央本線"), order(book));
        up(book, "西武秩父線"); book.add(catalog.find("西武狭山線"), RouteAlignment.PRESET);
        assertEquals(Arrays.asList("西武秩父線", "西武池袋線", "西武狭山線", "西武新宿線"), order(book).subList(0, 4));
        assertEquals(order(book), order(new RouteBook(book.folder)));
        // 実在の路線は、名前の間違いや抜けがなく、すべて並びに入っています。
        Map<String, Integer> companies = new HashMap<String, Integer>();
        int ranked = 0;
        for (RouteCatalog.Entry entry : catalog.entries) {
            Route route = new Route(); route.name = route.shape = entry.name;
            int company = RouteGroups.standard(route);
            Integer known = companies.putIfAbsent(RouteGroups.of(route), company);
            assertEquals(entry.name, known == null ? company : known, company);
            assertTrue(entry.name, company >= 0); ranked++;
        }
        assertEquals(RouteGroups.standards(), new HashSet<Integer>(companies.values()).size());
        assertEquals(catalog.entries.size(), ranked);
    }
    private static List<String> order(RouteBook book) { List<String> result = new ArrayList<String>(); for (Route route : book.routes()) result.add(route.shape); return result; }
    private static List<String> captions(RouteLayout.Line line) {
        List<String> result = new ArrayList<String>();
        for (RouteLayout.Caption caption : line.captions) result.add(caption.name);
        return result;
    }
    /** 並走する路線だけの乗換駅では、印が線路に沿って寝ません。すべての実在の駅で、印とつなぐ線の向きを測ります。 */
    @Test public void interchangeMarksCrossTheTracks() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("marks"));
        for (RouteCatalog.Entry entry : catalog.entries) book.add(entry, RouteAlignment.PRESET);
        List<RouteLayout.Line> lines = RouteLayout.prepare(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList()));
        for (double scale : new double[] {0.06, 0.3, 1.5}) {
            double width = 6 * (1 - 0.5 * RoutePainter.far(scale));
            RouteLayout layout = RouteLayout.arrange(lines, RouteLayout.width(RouteLayout.level(width / scale)), null);
            int[] bad = new int[2];
            int total = 0;
            StringBuilder names = new StringBuilder();
            for (RouteLayout.Station station : layout.stations) {
                if (station.points.size() < 2) continue;
                boolean counted = false;
                double[] marks = station.marks;
                for (int pass = 0; pass < 2; pass++) {
                    if (pass == 1) { station.marks = new double[marks.length]; for (int i = 0; i < marks.length; i++) station.marks[i] = station.points.get(i); }
                    int state = lying(station, scale, width);
                    if (state >= 0 && pass == 0) { total++; counted = true; }
                    if (state > 0) { bad[pass]++; if (pass == 0) names.append(' ').append(station.stop.name); }
                }
                station.marks = marks;
                for (int i = 0; i < marks.length; i++) assertTrue(station.stop.name, Math.abs(marks[i] - station.points.get(i)) <= 51);
            }
            System.out.println("Marks at " + scale + ": " + bad[1] + " -> " + bad[0] + " of " + total + names);
            assertTrue("寝ている印 " + names, bad[0] <= total * 0.04);
        }
    }
    /** すべての線が平行な駅で、印が線路に沿っていれば1、直角に近ければ0、対象でなければ-1です。 */
    private static int lying(RouteLayout.Station station, double scale, double width) {
        double[] first = null;
        for (int i = 0; i < station.points.size(); i++) {
            RouteLayout.Line line = station.lines.get(i);
            int point = (int) station.marks[i], a = Math.max(0, point - 3), b = Math.min(line.x.length - 1, point + 3);
            double dx = line.x[b] - line.x[a], dz = line.z[b] - line.z[a], length = Math.hypot(dx, dz);
            if (first == null) first = new double[] {dx / length, dz / length};
            else if (Math.abs(first[0] * dx + first[1] * dz) / length < 0.95) return -1;
        }
        RoutePainter.Mark mark = RoutePainter.mark(station, 0, 0, scale, width);
        List<double[]> all = new ArrayList<double[]>(mark.platforms);
        all.addAll(mark.links);
        for (double[] each : all) {
            double x = each[2] - each[0], z = each[3] - each[1], length = Math.hypot(x, z);
            // 45度より寝ていて、線の太さの半分より長い印です。
            if (length > width * 0.5 && Math.abs(x * first[0] + z * first[1]) / length > 0.71) return 1;
        }
        return 0;
    }
    /** CLIENTFEATURES_RAIL_ROUTESに登録済みの路線のフォルダー(写し)を指定すると、実際のデータの引き継ぎを確かめます。 */
    @Test public void recordedRoutesMoveToTheNewSections() {
        String folder = System.getenv("CLIENTFEATURES_RAIL_ROUTES");
        Assume.assumeTrue(folder != null);
        RouteBook book = new RouteBook(new File(folder).toPath());
        Set<String> shapes = new HashSet<String>();
        for (Route route : book.routes()) {
            System.out.println("Route " + route.name + " " + route.stations() + " " + route.stops.get(0).name + " - " + route.stops.get(route.stops.size() - 1).name + (route.parts.isEmpty() ? "" : " +" + route.parts.size()));
            List<String> lacking = new ArrayList<String>(Arrays.asList(catalog.find(route.shape).stations));
            for (Route.Stop stop : route.stops) lacking.remove(stop.name);
            if (!lacking.isEmpty()) System.out.println("Lacking " + route.name + " " + lacking);
            assertTrue(route.name, shapes.add(route.shape)); assertNotNull(route.name, catalog.find(route.shape)); assertTrue(route.name, route.stops.size() > 1);
        }
        for (RouteCatalog.Entry entry : catalog.entries) if (!shapes.contains(entry.name)) System.out.println("Missing " + entry.name);
    }
    private RouteLayout opened(List<RailLine> rails, String... names) {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("opened" + Arrays.hashCode(names) + rails.size()));
        for (String name : names) book.add(catalog.find(name), RouteAlignment.PRESET);
        return RouteLayout.arrange(RouteLayout.whole(RouteLayout.prepare(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(catalog, RouteAlignment.PRESET, rails))), 12, null, false);
    }
    private static int drawn(RouteLayout.Line line) { int count = 0; for (boolean value : line.built) if (value) count++; return count; }
    /** 「開通路線は全線」では、ひと区間でも開通した路線を端から端まで描き、未開通の路線は描きません。 */
    @Test public void openedRoutesAreDrawnToTheirEnds() {
        RouteLayout layout = opened(rails(RouteAlignment.PRESET, 0, 0, 0.5, "東急東横線"), "東急東横線", "小湊鉄道線");
        assertEquals(2, layout.lines.size());
        for (RouteLayout.Line line : layout.lines) assertEquals(line.route.name, line.route.name.equals("東急東横線") ? line.built.length : 0, drawn(line));
        Set<String> stations = new HashSet<String>();
        for (RouteLayout.Station station : layout.stations) { assertTrue(station.built); stations.add(station.stop.name); }
        assertTrue(stations.contains("渋谷") && stations.contains("横浜")); assertFalse(stations.contains("五井"));
    }
    /** 線をまとめた区間でも、元の路線ごとに開通しているかどうかを決めます。 */
    @Test public void sharedSectionsOpenEveryRouteThatUsesThem() {
        String[] names = {"東北新幹線", "上越新幹線", "北陸新幹線"};
        for (RouteLayout.Line line : opened(rails(RouteAlignment.PRESET, 0, 0, 0.25, "上越新幹線"), names).lines) assertEquals(line.route.name, line.built.length, drawn(line));
        for (RouteLayout.Line line : opened(rails(RouteAlignment.PRESET, 0, 0.5, 0.95, "上越新幹線"), names).lines) {
            if (!line.route.name.equals("東北新幹線")) { assertEquals(line.built.length, drawn(line)); continue; }
            int omiya = -1;
            for (int i = 0; i < line.list.size(); i++) if (line.list.get(i).name.equals("大宮")) omiya = line.stops[i];
            assertTrue(omiya > 0); assertEquals("大宮までは上越新幹線の線として描きます", omiya, drawn(line)); assertTrue(line.built[0] && !line.built[omiya]);
        }
    }
    @Test public void layoutFollowsTheRealShapeAndCutsAtTheRemainingStations() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("layout"));
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, rails(RouteAlignment.PRESET, 0, 0, 0.5, "東急東横線"));
        Route route = book.add(catalog.find("東急東横線"), RouteAlignment.PRESET);
        RouteFinder finder = new RouteFinder(Collections.<RailLine>emptyList());
        RouteLayout.Line line = RouteLayout.create(Arrays.asList(route), finder, coverage).lines.get(0);
        assertEquals(route.stops.size(), line.stops.length);
        for (int i = 1; i < line.stops.length; i++) assertTrue("駅は順に並びます", line.stops[i] > line.stops[i - 1]);
        assertTrue(line.built[line.stops[1]]); assertFalse(line.built[line.stops[line.stops.length - 2]]);
        int full = line.x.length;
        while (route.stops.size() > 5) route.stops.remove(5);
        line = RouteLayout.create(Arrays.asList(route), finder, coverage).lines.get(0);
        assertTrue(line.x.length < full / 2); assertEquals(route.stops.get(4).x, line.x[line.stops[4]], 30);
    }
    @Test(timeout = 60000) public void everyRouteCanBeShownTogether() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("all"));
        for (RouteCatalog.Entry entry : catalog.entries) book.add(entry, RouteAlignment.PRESET);
        long start = System.nanoTime();
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        RouteLayout layout = RouteLayout.create(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), coverage);
        System.out.println("Coverage and layout: " + (System.nanoTime() - start) / 1000000 + " ms");
        int points = 0;
        for (RouteLayout.Line line : layout.lines) points += line.x.length;
        System.out.println("All routes: " + points + " points, " + layout.stations.size() + " stations, " + (System.nanoTime() - start) / 1000000 + " ms");
        // 北陸新幹線だけは、全区間を東北・上越新幹線の線にまとめるため、自分の線がありません。
        Set<String> drawn = new HashSet<String>();
        for (RouteLayout.Line line : layout.lines) drawn.add(line.route.shape);
        for (RouteCatalog.Entry entry : catalog.entries) assertEquals(entry.name, !entry.name.equals("北陸新幹線"), drawn.contains(entry.name));
        assertEquals(catalog.all.size() - 1, layout.lines.size());
    }
    /** 実在の路線は、線路が駅の間をつなぐ区間だけ線路に沿い、残りは実際の線形のままです。手で直した位置は、どちらでも変わりません。 */
    @Test public void realRoutesFollowTheRailsThatJoinTheStations() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("follow"));
        Route route = book.add(catalog.find("東急東横線"), RouteAlignment.PRESET);
        RouteFinder none = new RouteFinder(Collections.<RailLine>emptyList());
        RouteLayout.Line plain = RouteLayout.prepare(Arrays.asList(route), none, new RouteCoverage(catalog, RouteAlignment.PRESET, Collections.<RailLine>emptyList())).get(0);
        int from = plain.stops[3], to = plain.stops[6], end = plain.stops[7], last = plain.x.length - 1;
        // 2つ目の駅の手前から先を、実際の線形から8ブロック横へずらして敷きます。
        List<RailLine> rails = new ArrayList<RailLine>();
        for (int i = from - 5; i < end + 5; i++) {
            double[] a = beside(plain, i, 8), b = beside(plain, i + 1, 8);
            int x = (int) Math.floor(a[0]), z = (int) Math.floor(a[1]);
            rails.add(new RailLine(x, 64, z, new String[0], new float[][] {{(float) (a[0] - x), 0, (float) (a[1] - z), (float) (b[0] - x), 0, (float) (b[1] - z)}}));
        }
        RouteCoverage coverage = new RouteCoverage(catalog, RouteAlignment.PRESET, rails);
        RouteFinder finder = new RouteFinder(rails);
        RouteLayout.Line line = RouteLayout.prepare(Arrays.asList(route), finder, coverage).get(0);
        assertEquals("点の数と駅の番号は変えません", plain.x.length, line.x.length); assertArrayEquals(plain.stops, line.stops);
        for (int i = from; i <= to; i++) { assertTrue(line.built[Math.min(i, to - 1)]); 
            double off = Double.MAX_VALUE;
            for (RailLine rail : rails) off = Math.min(off, rail.distanceTo(line.x[i], line.z[i]));
            assertEquals("線路の上 " + i, 0, off, 0.5);
        }
        for (int i = 0; i <= last; i++) if (i < from - 20 || i > to + 20) { assertEquals(plain.x[i], line.x[i], 1e-6); assertEquals(plain.z[i], line.z[i], 1e-6); }
        // 田園調布の手前では、ずらした線路が目黒線の位置に重なるため、この区間の東横線は移しません。
        int parallel = end - 20, owner = 0;
        assertEquals("自由が丘", route.stops.get(6).name); assertEquals("田園調布", route.stops.get(7).name);
        assertFalse(line.built[parallel]); assertEquals(plain.x[parallel], line.x[parallel], 1e-6); assertEquals(plain.z[parallel], line.z[parallel], 1e-6);
        RouteCoverage.Shape meguro = coverage.find("東急目黒線");
        for (int i = 0; i < meguro.x.length; i++) if (meguro.built[i] && RouteLayout.length(meguro.x[i] - plain.x[parallel], meguro.z[i] - plain.z[parallel]) < 20) owner++;
        assertTrue(owner > 0);
        for (int i = 1; i <= last; i++) assertTrue("急に折れません", RouteLayout.length(line.x[i] - line.x[i - 1], line.z[i] - line.z[i - 1]) < 9);
        // 途中が途切れた区間は、実際の線形に戻ります。
        List<RailLine> broken = new ArrayList<RailLine>(rails);
        for (int i = 0; i < 12; i++) broken.remove((from + plain.stops[4]) / 2 - from);
        line = RouteLayout.prepare(Arrays.asList(route), new RouteFinder(broken), new RouteCoverage(catalog, RouteAlignment.PRESET, broken)).get(0);
        int gap = (plain.stops[3] + plain.stops[4]) / 2;
        assertEquals(plain.x[gap], line.x[gap], 1e-6); assertTrue(distance(plain, line.x[plain.stops[6]], line.z[plain.stops[6]], plain.stops[6]) > 6);
    }
    private static double[] beside(RouteLayout.Line line, int i, double side) {
        double dx = line.x[i + 2] - line.x[i - 2], dz = line.z[i + 2] - line.z[i - 2], length = Math.hypot(dx, dz);
        return new double[] {line.x[i] - dz / length * side, line.z[i] + dx / length * side};
    }
    private static double distance(RouteLayout.Line line, double x, double z, int near) {
        double best = Double.MAX_VALUE;
        for (int i = Math.max(1, near - 10); i <= Math.min(line.x.length - 1, near + 10); i++) best = Math.min(best, java.awt.geom.Line2D.ptSegDist(line.x[i - 1], line.z[i - 1], line.x[i], line.z[i], x, z));
        return best;
    }
    private static void diagram(List<RailLine> rails, List<RouteLayout.Line> lines, double cx, double cz, String name) throws Exception {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(900, 900, 1);
        java.awt.Graphics2D g = image.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, 900, 900); g.translate(450, 450); g.scale(0.6, 0.6);
        g.setStroke(new java.awt.BasicStroke(2)); g.setColor(java.awt.Color.GRAY);
        for (RailLine rail : rails) if (Math.abs(rail.x - cx) < 1200 && Math.abs(rail.z - cz) < 1200) for (float[] p : rail.paths) for (int i = 3; i < p.length; i += 3)
            g.draw(new java.awt.geom.Line2D.Double(rail.x + p[i - 3] - cx, rail.z + p[i - 1] - cz, rail.x + p[i] - cx, rail.z + p[i + 2] - cz));
        for (int pass = 0; pass < 2; pass++) for (RouteLayout.Line line : lines) for (int i = 1; i < line.x.length; i++) if (Math.abs(line.x[i] - cx) < 900 && Math.abs(line.z[i] - cz) < 900) {
            g.setColor(pass == 0 ? new java.awt.Color(0x50A0FF) : line.built[i - 1] ? java.awt.Color.RED : new java.awt.Color(0xFFB0B0));
            double[] x = pass == 0 ? line.baseX : line.x, z = pass == 0 ? line.baseZ : line.z;
            g.draw(new java.awt.geom.Line2D.Double(x[i - 1] - cx, z[i - 1] - cz, x[i] - cx, z[i] - cz));
        }
        g.dispose(); new File("build/test-output/follow").mkdirs();
        javax.imageio.ImageIO.write(image, "png", new File("build/test-output/follow/" + name + ".png"));
    }
    /** 実際の記録で、線路に沿わせた区間のずれと、探し直しにかかる時間を書き出します。 */
    @Test public void recordedWorldFollowsTheRails() throws Exception {
        String record = System.getenv("CLIENTFEATURES_RAIL_RECORD"), folder = System.getenv("CLIENTFEATURES_RAIL_ROUTES");
        Assume.assumeTrue(record != null && folder != null);
        RailStore store = new RailStore(new File(record).toPath());
        for (int i = 0; i < 100 && !store.ready(); i++) Thread.sleep(50);
        List<RailLine> lines = store.lines();
        lines.removeIf(line -> line.models.length > 0 && Arrays.stream(line.models).allMatch(jp.yellowmqo.clientfeatures.core.RailMapOptions::looksLikeStructure));
        RouteAlignment alignment = RouteAlignment.update(catalog, lines, null);
        RouteCoverage coverage = new RouteCoverage(catalog, alignment, lines);
        List<Route> routes = new RouteBook(new File(folder).toPath()).visibleCopies();
        RouteFinder finder = null;
        for (int pass = 0; pass < 5; pass++) {
            // 3回目以降は、線路を1本だけ減らします。
            List<RailLine> now = pass < 2 ? lines : new ArrayList<RailLine>(lines.subList(0, lines.size() - pass + 1));
            long start = System.nanoTime();
            finder = new RouteFinder(now, pass == 1 ? null : finder);
            long built = System.nanoTime();
            List<RouteLayout.Line> result = RouteLayout.prepare(routes, finder, coverage);
            System.out.println(String.format("Pass %d: network %d ms, layout %d ms, %d searches", pass, (built - start) / 1000000, (System.nanoTime() - built) / 1000000, finder.searches));
            if (pass > 0) continue;
            for (RouteLayout.Line line : result) {
                int big = 0;
                for (int i = 0; i < line.x.length; i++) if (RouteLayout.length(line.shiftX[i], line.shiftZ[i]) > RouteLayout.length(line.shiftX[big], line.shiftZ[big])) big = i;
                if (RouteLayout.length(line.shiftX[big], line.shiftZ[big]) > 10) diagram(lines, result, line.x[big], line.z[big], line.route.name + line.part);
                int count = 0, opened = 0, own = 0;
                double most = 0;
                RouteCoverage.Shape shape = coverage.find(line.route.shape);
                for (int i = 0; i < line.x.length; i++) {
                    double shift = RouteLayout.length(line.shiftX[i], line.shiftZ[i]);
                    if (shift > 0) count++;
                    if (line.built[i]) opened++;
                    most = Math.max(most, shift);
                }
                if (count > 0) System.out.println(String.format("Follow %s(%d): %d of %d points, most %.1f, built %d, real %.2f", line.route.name, line.part, count, line.x.length, most, opened, shape == null ? 0 : shape.share));
                double turn = 0;
                for (int i = 1; i < line.x.length; i++) turn = Math.max(turn, RouteLayout.length(line.shiftX[i] - line.shiftX[i - 1], line.shiftZ[i] - line.shiftZ[i - 1]));
                if (count > 0 && line.route.parts.isEmpty() && line.route.spans.isEmpty()) { assertTrue(line.route.name + " " + turn, turn < 6); }
                for (int i = 0; i + 1 < line.stops.length; i++) {
                    double far = 0;
                    for (int k = Math.min(line.stops[i], line.stops[i + 1]); k < Math.max(line.stops[i], line.stops[i + 1]); k++) far = Math.max(far, RouteLayout.length(line.shiftX[k], line.shiftZ[k]));
                    if (far > 40) System.out.println(String.format("  Far %s-%s %.0f", line.list.get(i).name, line.list.get(i + 1).name, far));
                }
            }
        }
    }
    @Test public void recordedWorldMatches() throws Exception {
        String record = System.getenv("CLIENTFEATURES_RAIL_RECORD");
        Assume.assumeTrue(record != null);
        RailStore store = new RailStore(new File(record).toPath());
        for (int i = 0; i < 100 && !store.ready(); i++) Thread.sleep(50);
        List<RailLine> lines = store.lines();
        lines.removeIf(line -> line.models.length > 0 && Arrays.stream(line.models).allMatch(jp.yellowmqo.clientfeatures.core.RailMapOptions::looksLikeStructure));
        long start = System.nanoTime();
        RouteAlignment found = RouteAlignment.fit(catalog, lines, Arrays.asList(new RouteAlignment(-420, 280, 1, 0, 0)));
        long fitted = System.nanoTime();
        RouteCoverage coverage = new RouteCoverage(catalog, found, lines);
        System.out.println(String.format("Alignment %.2f %.2f %.6f share %.3f samples %d; %d ms + %d ms", found.x, found.z, found.scale, found.share, found.samples, (fitted - start) / 1000000, (System.nanoTime() - fitted) / 1000000));
        for (RouteCoverage.Shape shape : coverage.shapes()) if (shape.share > 0) System.out.println(String.format("  %s %.3f", shape.entry.name, shape.share));
        assertTrue(found.confirmed());
    }
}
