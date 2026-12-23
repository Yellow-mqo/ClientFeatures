package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class RouteScreensTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Before public void closeGroups() { RouteListScreen.closeGroups(); }
    private static final int[][] SIZES = {{320, 240}, {427, 240}, {401, 200}, {640, 360}, {960, 540}};

    private static List<GuiButton> check(GuiScreen screen, int[] size) throws Exception {
        java.lang.reflect.Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true);
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        for (Object button : (List<?>) field.get(screen)) buttons.add((GuiButton) button);
        for (GuiButton a : buttons) {
            assertTrue(a.id + "", a.width > 0 && a.xPosition >= 0 && a.yPosition >= 0 && a.xPosition + a.width <= size[0] && a.yPosition + a.height <= size[1]);
            for (GuiButton b : buttons) if (a != b) assertFalse(a.id + "/" + b.id, a.xPosition < b.xPosition + b.width && b.xPosition < a.xPosition + a.width
                && a.yPosition < b.yPosition + b.height && b.yPosition < a.yPosition + a.height);
        }
        return buttons;
    }
    @Test public void controlsStayInsideAndNeverOverlapAtSmallSizes() throws Exception {
        for (int count : new int[] {0, 3, 30}) {
            RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("r" + count));
            for (int i = 0; i < count; i++) { Route route = book.create(); route.name = "路線" + i; book.save(route); }
            Route edited = new Route();
            for (int i = 0; i < count; i++) edited.stops.add(new Route.Stop("駅" + i, i, 0, false));
            for (int[] size : SIZES) {
                RouteListScreen list = new RouteListScreen(null, book);
                list.width = size[0]; list.height = size[1]; list.initGui(); list.open(RouteGroups.OWN, true); list.scrollBy(100);
                List<GuiButton> buttons = check(list, size);
                if (count == 30) assertTrue(buttons.stream().anyMatch(button -> button.id == RouteListScreen.EDIT + 29));
                StationSearchScreen search = new StationSearchScreen(null, book, false, (x, z) -> { });
                search.width = size[0]; search.height = size[1]; search.initGui(); search.scrollBy(100);
                buttons = check(search, size);
                assertTrue(StationSearchScreen.LIST_TOP + search.visibleRows() * StationSearchScreen.ROW - 2 <= buttons.get(0).yPosition);
                RouteEditScreen edit = new RouteEditScreen(list, null, book, edited);
                edit.width = size[0]; edit.height = size[1]; edit.initGui(); edit.scrollBy(100);
                buttons = check(edit, size);
                assertTrue("一覧は2行以上見えます", count < 2 || edit.visibleRows() >= 2);
                // 上まで戻すと、送っていた設定がすべて出ます。途中のどの位置でも重なりません。
                for (int i = 0; i < 40; i++) { edit.scrollBy(-1); check(edit, size); }
                assertTrue(edit.nameField().getVisible()); for (int id : new int[] {RouteEditScreen.GROUP, RouteEditScreen.COLOR, RouteEditScreen.BADGE, RouteEditScreen.NUMBERING, RouteEditScreen.STATIONS, RouteEditScreen.TRACKS}) assertTrue(check(edit, size).stream().anyMatch(button -> button.id == id));
                RouteStationScreen station = new RouteStationScreen(edit, null, book, edited);
                station.width = size[0]; station.height = size[1]; station.initGui(); station.scrollBy(100);
                buttons = check(station, size);
                if (count == 30) assertTrue(buttons.stream().anyMatch(button -> button.id == RouteStationScreen.REMOVE + 29));
                if (count > 0) { station.editStop(count - 1); for (int i = 0; i < 3; i++) {
                    assertTrue(station.readingField(i).getVisible()); assertTrue("入力欄が下のボタンに重なりません", station.readingField(i).yPosition + station.readingField(i).height <= size[1] - 24);
                    assertEquals("小さい画面でも縦に3段です", station.readingField(0).yPosition + i * RouteStationScreen.FIELD_STEP, station.readingField(i).yPosition); assertEquals(station.readingField(0).xPosition, station.readingField(i).xPosition);
                    assertTrue(station.readingField(i).width >= 50); check(station, size);
                } station.commit(); check(station, size); }
                station.onGuiClosed();
                Route tracks = new Route();
                for (int i = 0; i < count; i++) tracks.spans.add(new Route.Span(i == count - 1 ? null : new Route.Stop("", i, 0, true), Route.Lane.values()[i % 3]));
                if (count > 2) { Route.Part side = new Route.Part(Route.Kind.TRACK); side.points.add(new Route.Stop("", 0, 0, true)); side.points.add(new Route.Stop("", 1, 0, true)); tracks.spans.get(2).tracks.add(side); }
                RouteTrackScreen track = new RouteTrackScreen(edit, null, book, tracks);
                track.width = size[0]; track.height = size[1]; track.initGui(); track.scrollBy(100);
                buttons = check(track, size);
                for (GuiButton button : buttons) assertTrue("設定は右半分に置きます", button.xPosition > size[0] / 2);
                // 最後の区間は上下線分離なので、「×」のある区間の行の下に、両方の線路の行が加わります。
                if (count == 30) assertTrue(buttons.stream().anyMatch(button -> button.id == RouteTrackScreen.REMOVE + track.rows() - 3));
                if (count > 2) { RouteEditor.select(new RouteEditor.Focus(2, RouteEditor.Focus.WHOLE, 0)); track.actionPerformed(new GuiButton(RouteTrackScreen.TRACK, 0, 0, "")); check(track, size); }
                track.onGuiClosed();
            }
        }
    }
    @Test public void searchFiltersRoutesByNameSymbolAndStation() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("f"));
        for (String[] each : new String[][] {{"京王線", "KO", "新宿"}, {"小田急小田原線", "OH", "新宿"}, {"京急本線", "KK", "品川"}}) {
            Route route = book.create(); route.name = each[0]; route.symbol = each[1]; route.stops.add(new Route.Stop(each[2], 0, 0, false)); book.save(route);
        }
        RouteListScreen screen = new RouteListScreen(null, book);
        screen.width = 320; screen.height = 320; screen.initGui();
        assertEquals("初めは分類を閉じています", Arrays.<Object>asList("小田急", "京王", "京急"), screen.rows());
        for (String group : new String[] {"京王", "小田急", "京急"}) screen.open(group, true);
        for (Object[] each : new Object[][] {{"", 3}, {"京", 2}, {"ko", 1}, {"新宿", 2}, {" 品川 ", 1}, {"大阪", 0}}) {
            screen.filter((String) each[0]);
            List<GuiButton> buttons = check(screen, new int[] {320, 320});
            assertEquals(each[0] + "", (long) (Integer) each[1], buttons.stream().filter(button -> button.id >= RouteListScreen.EDIT && button.id < RouteListScreen.ONLY).count());
            // 分類ごとに1路線なので、どれも動かせません。
            for (GuiButton button : buttons) if (button.id >= RouteListScreen.GRIP || button.id == RouteListScreen.SORT_ALL) assertFalse(button.enabled);
        }
        // 絞り込んだ一覧のボタンは、見えている路線に働きます。
        screen.filter("品川");
        GuiButton toggle = check(screen, new int[] {320, 320}).stream().filter(button -> button.id >= RouteListScreen.TOGGLE && button.id < RouteListScreen.EDIT).findFirst().get();
        assertEquals(Arrays.<Object>asList("京急", 2), screen.rows());
        screen.actionPerformed(toggle);
        for (Route route : book.routes()) assertEquals(route.name.equals("京急本線"), route.hidden);
        screen.initGui();
        assertEquals("開き直しても絞り込みを保ちます", 1, check(screen, new int[] {320, 320}).stream().filter(button -> button.id >= RouteListScreen.EDIT && button.id < RouteListScreen.ONLY).count());
    }
    /** 会社などの分類ごとに、表示をまとめて切り替え、選んだ路線や分類だけを表示できます。 */
    /** 路線名と駅名を、ローマ字とかなでも探せます。 */
    @Test public void searchAcceptsRomanLetters() {
        StringBuilder all = new StringBuilder();
        List<String> unknown = new ArrayList<String>();
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) {
            List<String> kana = RouteSearch.kana(entry.name);
            all.append(entry.name).append(" = ").append(String.join(" ", kana)).append(" = ").append(RouteSearch.roman(String.join("", kana))).append('\n');
            if (!String.join("", kana).matches("[ぁ-ゖー0-9a-z]+")) unknown.add(entry.name + kana);
        }
        System.out.println(all);
        assertEquals("どの路線も読みが決まります", Collections.<String>emptyList(), unknown);
        Object[][] cases = {{"JR山手線", "yamanote", "やまのて", "ヤマノテ", "YAMANOTESEN", "ya", "jr", "JY", "山手"}, {"東急東横線", "toyoko", "touyoko", "tokyu", "toukyuu", "とうよこ", "to"}, {"京王井の頭線", "inokashira", "inokasira", "keio", "keiou"},
            {"都営大江戸線", "oedo", "ooedo", "toei"}, {"都営新宿線", "shinjuku", "sinjuku", "sinzyuku", "shinju"}, {"相鉄本線", "sotetsu", "sotetu", "soutetsu"}, {"東葉高速鉄道東葉高速線", "toyo", "kosoku"}, {"日暮里・舎人ライナー", "nippori", "toneri", "rainaa", "raina"},
            {"JR中央線快速", "chuo", "chuuou", "tyuou"}, {"首都圏新都市鉄道常磐新線(つくばエクスプレス)", "tsukuba", "tukuba", "joban", "zyouban"}};
        for (Object[] each : cases) for (int i = 1; i < each.length; i++) assertTrue(each[0] + " " + each[i], RouteSearch.route((String) each[0], RouteCatalog.get().find((String) each[0]).symbol, (String) each[i]));
        assertFalse(RouteSearch.route("JR山手線", "JY", "ginza")); assertFalse("短いローマ字は言葉の始めだけに合います", RouteSearch.route("JR山手線", "JY", "no"));
        Route route = new Route(); route.name = "自分の線"; route.symbol = "A"; route.stops.add(new Route.Stop("新橋", 0, 0, false)); route.stops.add(new Route.Stop("東京", 0, 0, false));
        for (String text : new String[] {"", " ", "shinbashi", "shimbashi", "sinbasi", "しんばし", "tokyo", "toukyou", "新橋", "a"}) assertTrue(text, RouteSearch.matches(route, text));
        for (String text : new String[] {"ueno", "sh", "上野"}) assertFalse(text, RouteSearch.matches(route, text));
        assertTrue(RouteSearch.station("大宮", "omiya")); assertTrue(RouteSearch.station("大宮", "oomiya")); assertFalse(RouteSearch.station("大宮", "ueno"));
        Route own = new Route(); own.name = "謎の渋谷線"; assertTrue("自分で付けた名前も、分かる部分は読めます", RouteSearch.matches(own, "shibuya"));
        // 1文字入力するたびに全路線を調べても、引っかかりません。
        List<Route> routes = new ArrayList<Route>();
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) { Route each = new Route(); each.name = entry.name; each.symbol = entry.symbol; for (String name : entry.stations) each.stops.add(new Route.Stop(name, 0, 0, name.isEmpty())); routes.add(each); }
        for (Route each : routes) RouteSearch.matches(each, "zzzz");
        long start = System.nanoTime();
        for (int i = 0; i < 10; i++) for (Route each : routes) RouteSearch.matches(each, "zzzz");
        long time = (System.nanoTime() - start) / 10000000;
        System.out.println("Route search: " + time + " ms");
        assertTrue(time + " ms", time < 50);
    }
    @Test public void routeListGroupsRoutesAndShowsOnlyTheChosenOnes() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("t"));
        for (String name : new String[] {"東急東横線", "JR山手線", "東海道新幹線", "東京メトロ銀座線", "東急目黒線", "都営浅草線", "東北新幹線", "ディズニーリゾートライン"}) book.add(RouteCatalog.get().find(name), RouteAlignment.PRESET);
        Route own = route(book, "自分の線", "A", 0, "B", 100);
        Map<String, String> expected = new LinkedHashMap<String, String>();
        expected.put("JR山手線", "JR東日本"); expected.put("東北新幹線", "JR東日本"); expected.put("東海道新幹線", "JR東海"); expected.put("東京メトロ銀座線", "東京メトロ");
        expected.put("都営浅草線", "都営"); expected.put("東急東横線", "東急"); expected.put("ディズニーリゾートライン", RouteGroups.OTHER); expected.put("自分の線", RouteGroups.OWN);
        for (String[] each : new String[][] {{"JR東日本", "相鉄・JR直通線", "東京臨海高速鉄道りんかい線", "東北新幹線", "上越新幹線", "北陸新幹線"}, {"小田急", "箱根登山鉄道", "江ノ島電鉄江ノ島電鉄線"}, {"東京メトロ", "東葉高速鉄道東葉高速線"}, {"東急", "横浜高速鉄道みなとみらい線"}, {"相鉄", "相鉄本線"}, {"横浜市営地下鉄", "横浜市営地下鉄ブルーライン"},
            {RouteGroups.OTHER, "東京モノレール羽田空港線", "首都圏新都市鉄道常磐新線(つくばエクスプレス)", "北総鉄道北総線", "埼玉高速鉄道埼玉高速鉄道線(埼玉スタジアム線)", "宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)"}})
            for (int i = 1; i < each.length; i++) { assertNotNull(each[i], RouteCatalog.get().find(each[i])); Route route = new Route(); route.name = route.shape = each[i]; assertEquals(each[i], each[0], RouteGroups.of(route)); }
        for (Route route : book.routes()) if (expected.containsKey(route.name)) assertEquals(route.name, expected.get(route.name), RouteGroups.of(route));
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) { Route route = new Route(); route.name = entry.name; route.shape = entry.name; assertNotEquals(entry.name, RouteGroups.OWN, RouteGroups.of(route)); }
        RouteListScreen screen = new RouteListScreen(null, book);
        screen.width = 427; screen.height = 400; screen.initGui();
        assertEquals(Arrays.<Object>asList("JR東日本", "JR東海", "東京メトロ", "都営", "東急", RouteGroups.OTHER, RouteGroups.OWN), screen.rows());
        java.util.function.Function<Integer, GuiButton> button = id -> { try { return check(screen, new int[] {427, 400}).stream().filter(each -> each.id == id).findFirst().get(); } catch (Exception exception) { throw new IllegalStateException(exception); } };
        int tokyu = screen.rows().indexOf("東急");
        // 「のみ」は押すたびに選び、選んだ路線と分類をいくつでも重ねられます。表示・非表示の設定は残します。
        assertFalse(button.apply(RouteListScreen.CLEAR_ONLY).enabled);
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_ONLY + tokyu));
        assertTrue(((RouteListScreen.PickButton) button.apply(RouteListScreen.GROUP_ONLY + tokyu)).on);
        for (Route route : book.routes()) { assertEquals(route.name, route.name.startsWith("東急"), book.shown(route)); assertFalse(route.hidden); }
        int metro = screen.rows().indexOf("東京メトロ");
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_ONLY + metro));
        assertEquals(3, book.visibleCopies().size());
        assertFalse("選んでいる間は表示を切り替えません", check(screen, new int[] {427, 400}).stream().anyMatch(each -> each.id >= RouteListScreen.TOGGLE && each.id < RouteListScreen.EDIT || each.id >= RouteListScreen.GROUP_TOGGLE && each.id < RouteListScreen.GROUP_ONLY));
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_ONLY + tokyu));
        assertFalse(((RouteListScreen.PickButton) button.apply(RouteListScreen.GROUP_ONLY + tokyu)).on);
        assertEquals(1, book.visibleCopies().size());
        assertTrue(new RouteBook(book.folder).picking());
        screen.actionPerformed(button.apply(RouteListScreen.CLEAR_ONLY));
        for (Route route : book.routes()) { assertTrue(route.name, book.shown(route)); assertFalse(route.only); }
        assertFalse(button.apply(RouteListScreen.CLEAR_ONLY).enabled);
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_TOGGLE + tokyu));
        for (Route route : book.routes()) assertEquals(route.name, route.name.startsWith("東急"), route.hidden);
        assertTrue(button.apply(RouteListScreen.SHOW_ALL).enabled);
        screen.actionPerformed(button.apply(RouteListScreen.SHOW_ALL));
        for (Route route : book.routes()) assertFalse(route.name, route.hidden);
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_ONLY + tokyu));
        screen.actionPerformed(button.apply(RouteListScreen.CLEAR_ONLY));
        for (Route route : book.routes()) if (!route.name.startsWith("東急")) { route.hidden = true; book.save(route); }
        screen.initGui();
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_TOGGLE + tokyu));
        for (Route route : book.routes()) assertTrue(route.name, route.hidden);
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_TOGGLE + tokyu));
        assertEquals(2, book.routes().stream().filter(route -> !route.hidden).count());
        // 一部だけ表示している分類を押すと、すべて隠します。
        screen.open("東急", true);
        int meguro = book.routes().indexOf(book.routes().stream().filter(route -> route.name.equals("東急目黒線")).findFirst().get());
        screen.actionPerformed(button.apply(RouteListScreen.TOGGLE + meguro));
        assertTrue(button.apply(RouteListScreen.GROUP_TOGGLE + tokyu).displayString.contains("一部"));
        screen.actionPerformed(button.apply(RouteListScreen.GROUP_TOGGLE + tokyu));
        for (Route route : book.routes()) assertTrue(route.name, route.hidden);
        screen.actionPerformed(button.apply(RouteListScreen.ONLY + meguro));
        assertTrue(((RouteListScreen.PickButton) button.apply(RouteListScreen.ONLY + meguro)).on);
        for (Route route : book.routes()) assertEquals(route.name, route.name.equals("東急目黒線"), book.shown(route));
        screen.actionPerformed(button.apply(RouteListScreen.ONLY + meguro));
        assertFalse(book.picking());
        screen.actionPerformed(button.apply(RouteListScreen.SHOW_ALL));
        for (Route route : book.routes()) assertFalse(route.name, route.hidden);
        assertFalse(button.apply(RouteListScreen.SHOW_ALL).enabled);
        assertTrue("保存されます", new RouteBook(book.folder).routes().stream().noneMatch(route -> route.hidden));
        // 「整列」は、変えた順を標準の並びへ戻します。分類のボタンは、その分類だけに働きます。
        int sort = RouteListScreen.GROUP_SORT + tokyu;
        screen.actionPerformed(button.apply(RouteListScreen.SORT_ALL));
        assertFalse(button.apply(sort).enabled); assertFalse(button.apply(RouteListScreen.SORT_ALL).enabled);
        // 「整列」は「のみ」の左の列に揃え、見出しを開く範囲とも、路線の「編集」とも重なりません。
        GuiButton arrange = button.apply(sort), only = button.apply(RouteListScreen.GROUP_ONLY + tokyu);
        assertEquals(only.xPosition - 2, arrange.xPosition + arrange.width); assertEquals(arrange.xPosition, button.apply(RouteListScreen.SORT_ALL).xPosition);
        assertEquals("見出しとの間は2です", screen.left() + screen.heading() + 8, arrange.xPosition);
        List<Integer> places = RouteGroups.split(book.routes()).get("東急");
        for (int i = 0; i < 2; i++) {
            book.arrange(places, Arrays.asList(book.routes().get(places.get(1)), book.routes().get(places.get(0)))); screen.initGui();
            assertEquals("東急目黒線", book.routes().get(places.get(0)).name);
            assertTrue(button.apply(sort).enabled);
            screen.actionPerformed(button.apply(i == 0 ? sort : RouteListScreen.SORT_ALL));
            assertEquals("東急東横線", book.routes().get(places.get(0)).name); assertFalse(button.apply(RouteListScreen.SORT_ALL).enabled);
        }
        book.arrange(places, Arrays.asList(book.routes().get(places.get(1)), book.routes().get(places.get(0))));
        List<String> order = new ArrayList<String>();
        for (Route route : book.routes()) order.add(route.name);
        assertTrue(order.toString(), order.indexOf("東急目黒線") < order.indexOf("東急東横線"));
        assertEquals("ほかの分類の順は変わりません", Arrays.asList("JR山手線", "東海道新幹線", "東京メトロ銀座線", "都営浅草線"), order.stream().filter(name -> !name.startsWith("東急") && !name.contains("東北") && !name.contains("ディズニー") && !name.equals("自分の線")).collect(java.util.stream.Collectors.toList()));
        assertEquals(own.name, book.routes().get(book.routes().size() - 1).name);
        screen.open("東急", false);
    }
    /** 前後の段階の駅名を先に計算するときの拡大率は、その段階の拡大率と同じ値になります。キャッシュの名前が一致します。 */
    @Test public void neighbouringZoomStepsMatchTheirOwnStep() {
        for (double scale = 0.004; scale < 40; scale *= 1.037) for (int step = -1; step <= 1; step++) {
            double near = MapCamera.bucket(scale, step);
            assertEquals(scale + " " + step, near, MapCamera.bucket(near, 0), 0);
            assertEquals(near, MapCamera.bucket(scale, 0) * Math.pow(2, step / 4.0), near * 1e-12);
        }
    }
    private static Route route(RouteBook book, String name, Object... stops) throws Exception {
        Route route = book.create(); route.name = name;
        for (int i = 0; i < stops.length; i += 2) route.stops.add(new Route.Stop((String) stops[i], (Integer) stops[i + 1], 0, false));
        book.save(route);
        return route;
    }
    /** 駅名・よみ・ローマ字・駅番号のどれでも、表記の揺れに関係なく同じ駅が先頭に出ます。 */
    @Test public void stationSearchFindsRealStations() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("q"));
        book.alignment = RouteAlignment.PRESET;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        StationIndex index = new StationIndex(book);
        for (String[] each : new String[][] {{"新宿", "新宿"}, {"新宿駅", "新宿"}, {" しんじゅく ", "新宿"}, {"シンジュク", "新宿"}, {"shinjuku", "新宿"}, {"ＳＨＩＮＪＵＫＵ", "新宿"}, {"JY17", "新宿"}, {"jy-17", "新宿"},
                {"とうきょう", "東京"}, {"tokyo", "東京"}, {"toukyou", "東京"}, {"tookyoo", "東京"}, {"Tōkyō", "東京"}, {"とおきょお", "東京"}, {"とーきょー", "東京"}, {"oomiya", "大宮"}, {"oumiya", "大宮"}, {"oume", "青梅"}, {"おおめ", "青梅"}, {"kouenji", "高円寺"}, {"juujou", "十条"}, {"おおみや", "大宮"}, {"おうめ", "青梅"}}) {
            List<StationIndex.Found> found = index.search(each[0]);
            assertFalse(each[0], found.isEmpty()); assertEquals(each[0], each[1], found.get(0).name);
        }
        for (String each : new String[] {"市ヶ谷", "市ケ谷", "いちがや"}) assertTrue(each, StationIndex.plain(index.search(each).get(0).name).equals(StationIndex.plain("市ヶ谷")));
        StationIndex.Found shinjuku = index.search("新宿").get(0);
        assertTrue(shinjuku.routes.size() >= 8); assertTrue(shinjuku.codes.contains("JY17"));
        assertTrue("途中が同じ駅も、後ろに出ます", index.search("新宿").stream().anyMatch(each -> each.name.equals("西武新宿")));
        assertTrue("濁点の違いは区別します", index.search("しんしゅく").isEmpty()); assertTrue(index.search("存在しない駅名").isEmpty());
        assertTrue(index.search("").isEmpty()); assertTrue(index.search("　").isEmpty());
        assertTrue("長音の空港も出ます", index.search("たあみなる").stream().anyMatch(each -> each.name.contains("ターミナル")));
        for (StationIndex.Found each : index.all()) assertTrue(each.name, each.stops.stream().anyMatch(stop -> stop.x == each.x && stop.z == each.z));
    }
    /** ローマ字は、どの書き方で入力しても同じ駅が見つかります。 */
    @Test public void stationSearchAcceptsEveryRomanSpelling() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("ro"));
        book.alignment = RouteAlignment.PRESET;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        StationIndex index = new StationIndex(book);
        for (String[] each : new String[][] {{"sibuya", "渋谷"}, {"shibuya", "渋谷"}, {"sinzyuku", "新宿"}, {"sinjuku", "新宿"}, {"shinjyuku", "新宿"}, {"tiba", "千葉"}, {"chiba", "千葉"},
                {"hutyuu", "府中"}, {"fuchu", "府中"}, {"tatikawa", "立川"}, {"mitukosimae", "三越前"}, {"mitsukoshimae", "三越前"}, {"zyuuzyou", "十条"}, {"shinbashi", "新橋"}, {"simbasi", "新橋"}, {"sinnjuku", "新宿"}}) {
            List<StationIndex.Found> found = index.search(each[0]);
            assertFalse(each[0], found.isEmpty()); assertEquals(each[0], each[1], found.get(0).name);
        }
        // 入力の途中でも、候補が消えません。
        for (String word : new String[] {"sibuya", "shibuya", "sinzyuku", "shinjuku", "tiba", "chiba"}) for (int i = 1; i <= word.length(); i++) assertFalse(word.substring(0, i), index.search(word.substring(0, i)).isEmpty());
        assertTrue("駅番号はそのまま使えます", index.search("JS20").get(0).codes.contains("JS20"));
    }
    static final class Sounds extends net.minecraft.client.audio.SoundHandler {
        int played;
        Sounds() { super(null, null); }
        @Override public void playSound(net.minecraft.client.audio.ISound sound) { played++; }
    }
    private static void set(Class<?> type, Object target, String name, Object value) throws Exception { java.lang.reflect.Field field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value); }
    /** 「のみ」は、1回のクリックで1回だけ選ぶか解除し、音も1回だけ鳴らします。 */
    /** 六つの点をつかんで動かすと、同じ分類の中だけで順が変わり、離したときに保存します。 */
    @Test public void routesMoveByDraggingTheGrip() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("drag"));
        for (String name : new String[] {"東急A", "JR山手線", "東急B", "JR中央線", "東急C", "東急D"}) route(book, name, "A", 0, "B", 100);
        RouteListScreen.closeGroups();
        RouteListScreen screen = new RouteListScreen(null, book);
        int[] size = {427, 400};
        screen.width = size[0]; screen.height = size[1]; screen.initGui(); screen.open("東急", true); screen.open("JR東日本", true);
        // 行は、JR東日本・山手線・中央線・東急・A・B・C・Dの順です。
        int top = RouteListScreen.LIST_TOP + 10, row = RouteListScreen.ROW;
        screen.actionPerformed(check(screen, size).stream().filter(each -> each.id == RouteListScreen.GRIP + 5).findFirst().get());
        screen.mouseClickMove(0, top + 5 * row, 0, 0);
        assertEquals("離すまでは保存しません", Arrays.asList("東急A", "JR山手線", "東急B", "JR中央線", "東急C", "東急D"), names(book));
        check(screen, size);
        screen.mouseMovedOrUp(0, top + 5 * row, 0);
        assertEquals(Arrays.asList("東急A", "JR山手線", "東急D", "JR中央線", "東急B", "東急C"), names(book));
        assertEquals("保存されます", names(book), names(new RouteBook(book.folder)));
        // 別の分類の上まで動かしても、自分の分類の端で止まります。
        screen.actionPerformed(check(screen, size).stream().filter(each -> each.id == RouteListScreen.GRIP + 5).findFirst().get());
        screen.mouseClickMove(0, 0, 0, 0); screen.mouseMovedOrUp(0, 0, 0);
        assertEquals(Arrays.asList("東急C", "JR山手線", "東急A", "JR中央線", "東急D", "東急B"), names(book));
        screen.mouseClickMove(0, top + 7 * row, 0, 0); screen.mouseMovedOrUp(0, top + 7 * row, 0);
        assertEquals("つかんでいなければ動きません", "東急C", names(book).get(0));
        // 入りきらない一覧では、外まで動かすと送ります。
        screen.height = RouteListScreen.LIST_TOP + 30 + 4 * row; screen.initGui();
        screen.actionPerformed(check(screen, new int[] {size[0], screen.height}).stream().filter(each -> each.id == RouteListScreen.GRIP + 1).findFirst().get());
        screen.mouseMovedOrUp(0, top + row, 0); screen.scrollBy(1);
        screen.actionPerformed(check(screen, new int[] {size[0], screen.height}).stream().filter(each -> each.id == RouteListScreen.GRIP).findFirst().get());
        screen.mouseClickMove(0, screen.height, 0, 0);
        for (int tick = 0; tick < 20; tick++) screen.scrollBy(1);
        screen.mouseMovedOrUp(0, screen.height, 0);
        assertEquals(Arrays.asList("東急A", "JR山手線", "東急D", "JR中央線", "東急B", "東急C"), names(book));
        screen.filter("東急");
        for (GuiButton each : check(screen, new int[] {size[0], screen.height})) if (each.id >= RouteListScreen.GRIP) assertFalse("検索中は動かせません", each.enabled);
        RouteListScreen.closeGroups();
    }
    private static List<String> names(RouteBook book) { List<String> result = new ArrayList<String>(); for (Route route : book.routes()) result.add(route.name); return result; }
    @Test public void onlyButtonTogglesOncePerClick() throws Exception {
        java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) field.get(null);
        net.minecraft.client.Minecraft minecraft = (net.minecraft.client.Minecraft) unsafe.allocateInstance(net.minecraft.client.Minecraft.class);
        Sounds sounds = (Sounds) unsafe.allocateInstance(Sounds.class);
        set(net.minecraft.client.Minecraft.class, minecraft, "mcSoundHandler", sounds);
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("once"));
        for (String name : new String[] {"東急東横線", "東急目黒線", "JR山手線"}) route(book, name, "A", 0, "B", 100);
        RouteListScreen screen = new RouteListScreen(null, book);
        set(GuiScreen.class, screen, "mc", minecraft);
        screen.width = 427; screen.height = 400; screen.initGui(); screen.open("東急", true); screen.open("JR東日本", true);
        for (int round = 0; round < 2; round++) for (int kind : new int[] {RouteListScreen.ONLY, RouteListScreen.GROUP_ONLY}) for (int row = 0; row < (kind == RouteListScreen.ONLY ? 3 : 2); row++) for (int step = 0; step < 2; step++) {
            final int id = kind + row;
            GuiButton button = check(screen, new int[] {427, 400}).stream().filter(each -> each.id == id).findFirst().get();
            boolean before = ((RouteListScreen.PickButton) button).on;
            sounds.played = 0;
            screen.mouseClicked(button.xPosition + 5, button.yPosition + 5, 0);
            button = check(screen, new int[] {427, 400}).stream().filter(each -> each.id == id).findFirst().get();
            assertEquals(id + " " + step, !before, ((RouteListScreen.PickButton) button).on);
            assertEquals("音は1回です", 1, sounds.played);
        }
        assertFalse(book.picking());
    }
    /** 駅を指すウェイポイントを除き、独立したものだけに印と名前を付けます。 */
    @Test public void independentWaypointsAvoidStations() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("w"));
        route(book, "北線", "中央", 0, "郊外", 5000);
        Route hidden = route(book, "南線", "港", 9000); hidden.hidden = true; book.save(hidden);
        List<RouteWaypoints.Point> points = new ArrayList<RouteWaypoints.Point>();
        for (Object[] each : new Object[][] {{"中央", 30}, {"郊外", 9500}, {"港", 9000}, {"自宅", 20}, {"倉庫", 60}, {"", 400}}) points.add(new RouteWaypoints.Point(each[0], (String) each[0], (Integer) each[1], 0, 0xFF0000));
        List<RouteWaypoints.Point> result = RouteWaypoints.independent(points, book.visibleCopies());
        List<String> names = new ArrayList<String>();
        for (RouteWaypoints.Point point : result) names.add(point.name);
        assertEquals("遠い同名の場所と、非表示の路線の駅は残します", Arrays.asList("郊外", "港", "自宅", "倉庫", ""), names);
        List<RouteWaypoints.Mark> marks = RouteWaypoints.place(result, new double[] {0, 0, 1}, 8, 2, 2, 9, text -> text.length() * 9, 300, 200, Collections.singletonList(new double[] {-10, -10, 10, 10}));
        assertEquals("画面の外は除きます", Arrays.asList("自宅", "倉庫"), Arrays.asList(marks.get(0).point.name, marks.get(1).point.name)); assertEquals(2, marks.size());
        assertFalse("隣の印と駅に挟まれた名前は出しません", marks.get(0).named); assertTrue(marks.get(1).named);
        assertSame(marks.get(1), RouteWaypoints.at(marks, 61, 1, 2)); assertSame(marks.get(0), RouteWaypoints.at(marks, 20, 0, 2));
        assertSame("名前の上でも反応します", marks.get(1), RouteWaypoints.at(marks, marks.get(1).left + 5, 0, 0)); assertNull(RouteWaypoints.at(marks, 60, 60, 2));
        // 駅にも当たる所では、印の上だけがウェイポイントです。
        RouteWaypoints.Mark depot = marks.get(1);
        assertSame(depot, RouteWaypoints.at(marks, depot.x + depot.radius - 1, depot.y, 4, true));
        assertNull(RouteWaypoints.at(marks, depot.x + depot.radius + 1, depot.y, 4, true)); assertNull(RouteWaypoints.at(marks, depot.left + 5, 0, 4, true));
        assertSame(depot, RouteWaypoints.at(marks, depot.left + 5, 0, 4, false));
    }
    /** 近い同名の駅は1つに、離れた同名の駅は別々に出します。通過点は出しません。 */
    @Test public void stationSearchGroupsNearbyStations() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("g"));
        route(book, "北線", "中央", 0, "郊外", 5000);
        route(book, "南線", "中央", 1000);
        Route last = route(book, "東線", "中央", 500, "郊外", 9000);
        last.stops.add(new Route.Stop("信号場", 7000, 0, true)); book.save(last);
        book.routes().stream().filter(each -> each.name.equals("北線")).forEach(each -> each.hidden = true);
        StationIndex index = new StationIndex(book);
        assertEquals("非表示の路線は後ろに並べます", "北線", index.search("中央").get(0).routes.get(2).name);
        assertFalse("1路線でも表示していれば、地図に出る駅です", index.search("中央").get(0).hidden());
        assertEquals(1, index.search("郊外").stream().filter(StationIndex.Found::hidden).count());
        assertEquals(1, index.search("中央").size()); assertEquals(3, index.search("中央").get(0).routes.size());
        assertEquals("真ん中の乗り場を中央に置きます", 500, index.search("中央").get(0).x, 0);
        assertEquals(2, index.search("郊外").size()); assertTrue(index.search("信号場").isEmpty());
        StationSearchScreen screen = new StationSearchScreen(null, book, false, (x, z) -> { });
        screen.width = 427; screen.height = 240; screen.initGui();
        assertTrue("入力するまで何も出しません", screen.rows().isEmpty());
        screen.filter(" "); assertTrue(screen.rows().isEmpty());
        screen.filter("郊外");
        int x = screen.left(), y = StationSearchScreen.LIST_TOP;
        assertEquals(0, screen.at(x, y)); assertEquals(1, screen.at(x + screen.panelWidth() - 1, y + StationSearchScreen.ROW));
        assertEquals("行の間は選べません", -1, screen.at(x, y + StationSearchScreen.ROW - 1));
        assertEquals(-1, screen.at(x, y + StationSearchScreen.ROW * 2)); assertEquals(-1, screen.at(x - 1, y)); assertEquals(-1, screen.at(x, y - 1));
    }
    private static final class Font extends net.minecraft.client.gui.FontRenderer {
        Font() { super(new net.minecraft.client.settings.GameSettings(), new net.minecraft.util.ResourceLocation("textures/font/ascii.png"), null, false); }
        @Override protected java.io.InputStream getResourceInputStream(net.minecraft.util.ResourceLocation location) { return new java.io.ByteArrayInputStream(new byte[0]); }
        @Override protected void bindTexture(net.minecraft.util.ResourceLocation location) { }
        @Override public int getStringWidth(String value) { return value.length() * 9; }
    }
    /** 駅のメニューは画面に収まり、押した位置と行が一致し、収まらない路線は送って選べます。 */
    @Test public void stationMenuFitsAndFollowsTheScroll() {
        Font font = new Font();
        for (int count : new int[] {1, 3, 14}) for (int[] size : SIZES) for (int[] at : new int[][] {{0, 0}, {size[0] / 2, size[1] / 2}, {size[0] - 1, size[1] - 1}}) {
            List<StationPanel.Row> rows = new ArrayList<StationPanel.Row>();
            for (int i = 0; i < count; i++) rows.add(new StationPanel.Row("JY", "17", "JR青梅線(東京アドベンチャーライン)" + i, RouteBadge.style("JR山手線", "JY", 0x9ACD32, true), i));
            StationPanel panel = new StationPanel("新宿", "しんじゅく", "Shinjuku", true, rows);
            panel.layout(font, at[0], at[1], size[0], size[1]);
            assertTrue(panel.x >= 0 && panel.y >= 0 && panel.x + panel.width <= size[0] && panel.y + panel.height <= size[1]);
            assertTrue(panel.visible >= 1 && panel.visible <= count);
            int middle = panel.x + panel.width / 2, top = panel.y + StationPanel.HEADER + StationPanel.BAND + StationPanel.CAPTION;
            assertEquals(StationPanel.NONE, panel.at(middle, top - 1)); assertEquals(0, panel.at(middle, top)); assertEquals(panel.visible - 1, panel.at(middle, top + panel.visible * StationPanel.ROW - 1));
            assertEquals(StationPanel.EDIT, panel.at(middle, top + panel.visible * StationPanel.ROW)); assertEquals(StationPanel.EDIT, panel.at(middle, panel.y + panel.height - 1));
            assertEquals(StationPanel.NONE, panel.at(middle, panel.y + panel.height)); assertEquals(StationPanel.NONE, panel.at(panel.x - 1, top));
            panel.scroll(-1); assertEquals(0, panel.scroll);
            for (int i = 0; i < 20; i++) panel.scroll(1);
            assertEquals(count - panel.visible, panel.scroll); assertEquals(count - 1, panel.at(middle, top + panel.visible * StationPanel.ROW - 1));
        }
    }
    @Test public void spansAreSavedAndFollowTheAlignment() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("p"));
        Route route = book.add(RouteCatalog.get().find("JR山手線"), RouteAlignment.PRESET);
        assertEquals(0, route.cut(0.25));
        Route.Part part = new Route.Part(Route.Kind.TRACK);
        part.points.add(route.stops.get(0).copy()); part.points.add(new Route.Stop("", route.stops.get(1).x, route.stops.get(1).z, true));
        route.spans.get(0).lane = Route.Lane.DOUBLE; route.spans.get(0).tracks.add(part); book.save(route);
        assertEquals(route.stops.get(0).name + " → " + route.stops.get(0).name + "付近", RouteTrackScreen.describe(route, 0));
        double end = route.spans.get(0).end.x;
        RouteAlignment next = new RouteAlignment(RouteAlignment.PRESET.x + 50, RouteAlignment.PRESET.z, RouteAlignment.PRESET.scale, 0, 0);
        book.relocate(RouteCatalog.get(), RouteAlignment.PRESET, next);
        Route loaded = new RouteBook(book.folder).routes().get(0);
        assertEquals("区間の境も一緒に動きます", end + 50, loaded.spans.get(0).end.x, 0.01);
        assertEquals(Route.Lane.DOUBLE, loaded.spans.get(0).lane); assertEquals(2, loaded.spans.get(0).tracks.get(0).points.size()); assertFalse(loaded.dropped);
        RouteTrackScreen screen = new RouteTrackScreen(null, null, book, route);
        screen.width = 427; screen.height = 240; screen.initGui();
        // 線路を選び、種類を選びます。変えた内容は1つずつ戻せます。
        screen.select(new RouteEditor.Focus(1, RouteEditor.Focus.WHOLE, 0)); screen.choose(Route.Lane.DOUBLE); assertEquals(Route.Lane.DOUBLE, route.spans.get(1).lane);
        screen.actionPerformed(new GuiButton(RouteTrackScreen.UNDO, 0, 0, "")); assertEquals(Route.Lane.DOUBLE, route.spans.get(0).lane); assertNotEquals(1, route.spans.get(0).tracks.size() + 1);
        // 「編集」を開いてから、線路を消します。
        screen.select(new RouteEditor.Focus(0, RouteEditor.Focus.WHOLE, 0)); screen.actionPerformed(new GuiButton(RouteTrackScreen.TRACK, 0, 0, ""));
        assertEquals(1, route.spans.get(0).tracks.size()); assertEquals("線路の点の一覧です", 2, screen.rows());
        screen.actionPerformed(new GuiButton(RouteTrackScreen.DELETE, 0, 0, "")); assertTrue("線路を消します", route.spans.get(0).tracks.isEmpty()); assertEquals(RouteEditor.Mode.SELECT, RouteEditor.mode());
        screen.select(new RouteEditor.Focus(1, RouteEditor.Focus.WHOLE, 0)); screen.choose(Route.Lane.SINGLE); screen.select(new RouteEditor.Focus(0, RouteEditor.Focus.WHOLE, 0)); screen.choose(Route.Lane.SINGLE);
        assertEquals(Route.Lane.SINGLE, route.spans.get(0).lane); assertEquals(Route.Lane.SINGLE, route.spans.get(1).lane);
        screen.actionPerformed(new GuiButton(RouteTrackScreen.REMOVE + 1, 0, 0, "")); assertTrue("単線の1区間に戻れば、区間はなくなります", route.spans.isEmpty());
        screen.onGuiClosed(); assertNull(RouteEditor.editing());
        // 今までのファイルには項目がありません。壊れた項目は、その部分だけを捨てます。
        loaded.spans = null; loaded.parts.add(new Route.Part(null));
        assertTrue(loaded.repair()); assertTrue(loaded.spans.isEmpty() && loaded.parts.isEmpty());
    }
    /** 上下線分離の両方の線路を、一覧の行から別々に設定できます。 */
    @Test public void splitSpansHaveRowsForBothTracks() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("sides"));
        Route route = book.create();
        for (String name : new String[] {"渋谷", "新宿", "大宮"}) route.stops.add(new Route.Stop(name, route.stops.size() * 1000, 0, false));
        Route.Span span = new Route.Span(null, Route.Lane.SPLIT);
        Route.Part part = new Route.Part(Route.Kind.TRACK);
        part.points.add(new Route.Stop("", 2000, 8, true)); part.points.add(new Route.Stop("", 0, 8, true));
        span.tracks.add(part); route.spans.add(span);
        RouteTrackScreen screen = new RouteTrackScreen(null, null, book, route);
        screen.width = 427; screen.height = 240; screen.initGui();
        // 0: 区間、1: 大宮方面、2: 渋谷方面
        assertEquals(3, screen.rows());
        screen.select(new RouteEditor.Focus(0, 0, 0)); screen.choose(Route.Lane.DOUBLE);
        assertEquals(Route.Lane.DOUBLE, part.spans.get(0).lane); assertTrue(span.spans.isEmpty());
        // Ctrl+Zは「1つ戻す」と同じです。
        screen.keyTyped((char) 26, org.lwjgl.input.Keyboard.KEY_Z); part = route.spans.get(0).tracks.get(0); span = route.spans.get(0); assertTrue(part.spans.isEmpty());
        screen.choose(Route.Lane.DOUBLE); assertEquals(1, part.spans.size());
        screen.choose(Route.Lane.SINGLE); assertTrue("単線の1区間に戻れば、区間はなくなります", part.spans.isEmpty());
        // 上下線分離の区間そのものを選んでいる間は、線路を編集する2つのボタンを押せません。
        screen.select(new RouteEditor.Focus(0, RouteEditor.Focus.WHOLE, 0));
        for (GuiButton button : check(screen, new int[] {427, 240})) if (button.id == RouteTrackScreen.TRACK || button.id == RouteTrackScreen.VIA) assertFalse(button.enabled);
        screen.select(new RouteEditor.Focus(0, 0, 0));
        // 「編集表示を隠す」は、画面を閉じると戻ります。
        screen.actionPerformed(new GuiButton(RouteTrackScreen.CONCEAL, 0, 0, "")); assertTrue(RouteEditor.concealed()); screen.actionPerformed(new GuiButton(RouteTrackScreen.CONCEAL, 0, 0, "")); assertFalse(RouteEditor.concealed());
        // たどる線路でも点の一覧に替わり、経由点だけを消せます。
        screen.select(new RouteEditor.Focus(0, -1, 0)); route.stops.add(1, new Route.Stop("", 500, 0, true));
        screen.actionPerformed(new GuiButton(RouteTrackScreen.VIA, 0, 0, "")); assertEquals(RouteEditor.Mode.VIA, RouteEditor.mode()); assertEquals(4, screen.rows());
        for (int[] size : SIZES) { screen.width = size[0]; screen.height = size[1]; screen.initGui(); for (GuiButton button : check(screen, size)) assertTrue("駅には「×」を出しません", button.id < RouteTrackScreen.POINT || button.id == RouteTrackScreen.POINT + 1); }
        screen.actionPerformed(new GuiButton(RouteTrackScreen.POINT, 0, 0, "")); assertEquals("駅は消えません", 4, screen.rows());
        screen.actionPerformed(new GuiButton(RouteTrackScreen.POINT + 1, 0, 0, "")); assertEquals(3, screen.rows()); assertEquals(3, route.stops.size());
        screen.actionPerformed(new GuiButton(RouteTrackScreen.DONE, 0, 0, "")); assertEquals(RouteEditor.Mode.SELECT, RouteEditor.mode());
        screen.select(new RouteEditor.Focus(0, 0, 0));
        screen.actionPerformed(new GuiButton(RouteTrackScreen.VIA, 0, 0, "")); assertTrue(RouteEditor.splitTrack());
        for (int[] size : SIZES) { screen.width = size[0]; screen.height = size[1]; screen.initGui(); check(screen, size); }
        // 点の編集の「完了」は、線路の一覧へ戻ります。
        screen.actionPerformed(new GuiButton(RouteTrackScreen.DONE, 0, 0, "")); assertEquals(RouteEditor.Mode.SELECT, RouteEditor.mode());
        screen.width = 427; screen.height = 240; screen.initGui();
        part.spans.add(new Route.Span(new Route.Stop("", 1500, 8, true), Route.Lane.SINGLE)); part.spans.add(new Route.Span(null, Route.Lane.SINGLE));
        // 分けた線路は、題の行と区間の行になります。
        assertEquals(5, screen.rows());
        screen.actionPerformed(new GuiButton(RouteTrackScreen.REMOVE + 3, 0, 0, "")); assertEquals("最初の区間はつなげません", 2, part.spans.size());
        screen.actionPerformed(new GuiButton(RouteTrackScreen.REMOVE + 4, 0, 0, "")); assertTrue(part.spans.isEmpty());
        // 路線の区間を分けると、たどる線路の中の区間を前後に振り分け、つなぐと元に戻します。
        span.spans.add(new Route.Span(new Route.Stop("", 500, 0, true), Route.Lane.SINGLE)); span.spans.add(new Route.Span(new Route.Stop("", 1500, 0, true), Route.Lane.DOUBLE)); span.spans.add(new Route.Span(null, Route.Lane.SINGLE));
        assertEquals(0, route.cut(1));
        assertEquals(2, route.spans.get(0).spans.size()); assertNull(route.spans.get(0).spans.get(1).end); assertEquals(Route.Lane.DOUBLE, route.spans.get(0).spans.get(1).lane);
        assertEquals(2, route.spans.get(1).spans.size()); assertEquals(1500, route.spans.get(1).spans.get(0).end.x, 0);
        route.merge(1);
        assertEquals(1, route.spans.size()); assertEquals("写した線路は1つに戻します", 1, route.spans.get(0).tracks.size());
        assertEquals(4, route.spans.get(0).spans.size()); assertEquals(1000, route.spans.get(0).spans.get(1).end.x, 0);
        // 線路の中に上下線分離は入れられません。
        route.spans.get(0).spans.get(0).lane = Route.Lane.SPLIT; route.spans.get(0).tracks.get(0).spans = null;
        assertTrue(route.repair()); assertEquals(Route.Lane.SINGLE, route.spans.get(0).spans.get(0).lane); assertTrue(route.spans.get(0).tracks.get(0).spans.isEmpty());
    }
    /** 反対の線路は、まだ加えていなくても行を出し、選ぶと種類の代わりに線路を加えられます。 */
    @Test public void missingOppositeTrackHasARow() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("missing"));
        Route route = book.create();
        for (String name : new String[] {"渋谷", "大宮"}) route.stops.add(new Route.Stop(name, route.stops.size() * 1000, 0, false));
        route.spans.add(new Route.Span(null, Route.Lane.SPLIT));
        RouteTrackScreen screen = new RouteTrackScreen(null, null, book, route);
        screen.width = 427; screen.height = 240; screen.initGui();
        assertEquals(3, screen.rows()); assertFalse(RouteEditor.focus().chosen());
        assertNotEquals(RouteTrackScreen.side(route, 0, -1), RouteTrackScreen.side(route, 0, 0));
        screen.select(new RouteEditor.Focus(0, 0, 0)); assertEquals("選んだままです", 0, RouteEditor.focus().track);
        for (GuiButton button : check(screen, new int[] {427, 240})) if (button.id == RouteTrackScreen.VIA) assertTrue(button.enabled); else if (button.id == RouteTrackScreen.LANE || button.id == RouteTrackScreen.TRACK) assertFalse(button.enabled);
        screen.actionPerformed(new GuiButton(RouteTrackScreen.VIA, 0, 0, "")); assertTrue(RouteEditor.splitTrack()); assertEquals(0, screen.rows());
        screen.onGuiClosed();
    }
    /** 上下線分離の駅は、同じ駅を1行にまとめ、片方だけの駅も途中の行にします。名前の変更と削除は両方の線路に働きます。 */
    @Test public void splitStationsShareRows() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("rows"));
        Route route = split(book);
        StationRows rows = new StationRows(route);
        StringBuilder text = new StringBuilder();
        for (StationRows.Row row : rows.rows) text.append(row.stop().name).append(row.main == null ? "(反対)" : row.other == null ? "" : "(両方)").append(' ');
        assertEquals("A B(両方) C X(反対) D(両方) E ", text.toString()); assertEquals(1, rows.forks.size());
        RouteStationScreen screen = new RouteStationScreen(null, null, book, route);
        screen.width = 427; screen.height = 240; screen.initGui(); assertEquals(6, screen.rows());
        screen.editStop(1); screen.readingField(0).setText("新宿"); screen.guess(0); screen.commit();
        assertEquals("新宿", route.stops.get(1).name); assertEquals("しんじゅく", route.stops.get(1).kana); assertEquals("新宿", route.spans.get(1).tracks.get(0).points.get(3).name);
        assertEquals("決めた後は欄を残しません", -1, screen.editingStop());
        screen.actionPerformed(new GuiButton(RouteStationScreen.REMOVE + 1, 0, 0, ""));
        assertEquals(5, screen.rows()); assertEquals(4, route.stops.size()); assertTrue("線路の通り道は変えません", route.spans.get(1).tracks.get(0).points.get(3).via);
        screen.actionPerformed(new GuiButton(RouteStationScreen.UNDO, 0, 0, "")); assertEquals(6, screen.rows());
        // 両方の線路にある駅だけを分割でき、分けた後は名前も別々に変えられます。統合で1つの行に戻ります。
        List<Integer> split = new ArrayList<Integer>();
        for (GuiButton button : check(screen, new int[] {427, 240})) if (button.id >= RouteStationScreen.SPLIT) { split.add(button.id - RouteStationScreen.SPLIT); assertEquals("分割", button.displayString); }
        assertEquals(Arrays.asList(1, 4), split);
        screen.actionPerformed(new GuiButton(RouteStationScreen.SPLIT + 1, 0, 0, "")); assertEquals(7, screen.rows());
        assertTrue(route.spans.get(1).tracks.get(0).points.get(3).split);
        assertTrue("保存しても残ります", new RouteBook(book.folder).routes().isEmpty() || new RouteBook(book.folder).routes().get(0).spans.get(1).tracks.get(0).points.get(3).split);
        int merged = 0;
        for (GuiButton button : check(screen, new int[] {427, 240})) if (button.displayString.equals("統合")) merged++;
        assertEquals("どちらの行からも戻せます", 2, merged);
        for (int[] size : SIZES) { screen.width = size[0]; screen.height = size[1]; screen.initGui(); check(screen, size); }
        int own = screen.list().get(1).main != null ? 1 : 2;
        screen.actionPerformed(new GuiButton(RouteStationScreen.SPLIT + own, 0, 0, "")); assertEquals(6, screen.rows());
        screen.actionPerformed(new GuiButton(RouteStationScreen.UNDO, 0, 0, "")); assertEquals("分割と統合も戻せます", 7, screen.rows());
        own = screen.list().get(1).main != null ? 1 : 2;
        screen.editStop(own); screen.readingField(0).setText("上のホーム"); screen.commit();
        assertEquals("上のホーム", route.stops.get(1).name); assertEquals("新宿", route.spans.get(1).tracks.get(0).points.get(3).name);
        screen.onGuiClosed();
    }
    /** 上下線分離の両方の線路にある駅は方面で見分け、片方だけの駅やほかの区間では路線名を出します。 */
    @Test public void splitStationsShowTheirDirection() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("bound"));
        Route route = split(book); route.name = "テスト線";
        List<Route.Stop> track = route.spans.get(1).tracks.get(0).points;
        assertEquals("E方面", RouteTrackScreen.bound(route, route.stops.get(1))); assertEquals("A方面", RouteTrackScreen.bound(route, track.get(3)));
        assertEquals("", RouteTrackScreen.bound(route, route.stops.get(2))); assertEquals("", RouteTrackScreen.bound(route, track.get(2))); assertEquals("", RouteTrackScreen.bound(route, route.stops.get(0)));
        for (boolean apart : new boolean[] {false, true}) {
            track.get(3).split = apart;
            RouteLayout layout = RouteLayout.create(book.visibleCopies(), new RouteFinder(java.util.Collections.<RailLine>emptyList()));
            List<String> rows = new ArrayList<String>(); int stations = 0;
            for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals("B")) { stations++; for (StationPanel.Row row : StationPanel.of(StationPlaces.of(station, book, java.util.Collections.<RailLine>emptyList()), true).rows) rows.add(row.name + "/" + row.detail); }
            assertEquals("分割すると別々の駅になります", apart ? 2 : 1, stations);
            assertEquals(new java.util.TreeSet<String>(Arrays.asList("E方面/テスト線", "A方面/テスト線")), new java.util.TreeSet<String>(rows)); assertEquals(2, rows.size());
        }
    }
    /** 地図を描く処理が先に点を離していても、「1つ戻す」をすぐに使えます。 */
    @Test public void movedPointsCanBeUndoneAtOnce() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("moved"));
        Route route = split(book);
        RouteTrackScreen screen = new RouteTrackScreen(null, null, book, route);
        screen.width = 427; screen.height = 240; screen.initGui(); screen.select(new RouteEditor.Focus(1, 0, 0)); screen.actionPerformed(new GuiButton(RouteTrackScreen.VIA, 0, 0, ""));
        assertFalse(undo(screen).enabled);
        List<RailLine> rails = Arrays.asList(new RailLine(0, 0, 0, new String[] {""}, new float[][] {{0, 0, 8, 4000, 0, 8}}));
        assertTrue(RouteEditPoints.grab(2500, 8, 6)); java.lang.reflect.Field grabbed = MapEditScreen.class.getDeclaredField("grabbed"); grabbed.setAccessible(true); grabbed.set(screen, true);
        RouteEditPoints.drag(rails, 2600, 9, 12, 2); RouteEditPoints.release();
        assertEquals(2600, route.spans.get(1).tracks.get(0).points.get(2).x, 0.01);
        screen.updateScreen(); assertTrue("離した直後から押せます", undo(screen).enabled);
        screen.actionPerformed(undo(screen)); assertEquals(2500, route.spans.get(1).tracks.get(0).points.get(2).x, 0.01); assertFalse(undo(screen).enabled);
        screen.onGuiClosed();
    }
    private static GuiButton undo(RouteTrackScreen screen) throws Exception { for (GuiButton button : check(screen, new int[] {427, 240})) if (button.id == RouteTrackScreen.UNDO) return button; throw new AssertionError(); }
    /** BとDの間だけが上下線分離で、反対の線路はCを通らずXを通る路線です。 */
    static Route split(RouteBook book) {
        Route route = book.create();
        for (String name : new String[] {"A", "B", "C", "D", "E"}) route.stops.add(new Route.Stop(name, route.stops.size() * 1000, 0, false));
        route.spans.add(new Route.Span(new Route.Stop("", 500, 0, true), Route.Lane.DOUBLE)); route.spans.add(new Route.Span(new Route.Stop("", 3500, 0, true), Route.Lane.SPLIT)); route.spans.add(new Route.Span(null, Route.Lane.DOUBLE));
        Route.Part part = new Route.Part(Route.Kind.TRACK); part.sided = true;
        for (Object[] each : new Object[][] {{"", 3500}, {"D", 3000}, {"X", 2500}, {"B", 1000}, {"", 500}}) part.points.add(new Route.Stop((String) each[0], (Integer) each[1], 8, ((String) each[0]).isEmpty()));
        route.spans.get(1).tracks.add(part);
        return route;
    }
    /** 実在の路線では、名前とカテゴリだけを変えられ、駅は変えられません。 */
    @Test public void realRoutesOnlyChangeNameAndCategory() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("real"));
        Route route = book.add(RouteCatalog.get().find("JR山手線"), RouteAlignment.PRESET);
        for (int[] size : SIZES) {
            RouteEditScreen screen = new RouteEditScreen(null, null, book, route);
            screen.width = size[0]; screen.height = size[1]; screen.initGui();
            java.util.Set<Integer> ids = new java.util.TreeSet<Integer>();
            for (GuiButton button : check(screen, size)) ids.add(button.id);
            assertEquals(new java.util.TreeSet<Integer>(Arrays.asList(RouteEditScreen.GROUP, RouteEditScreen.TRACKS, RouteEditScreen.DELETE, RouteEditScreen.DONE)), ids);
        }
    }
    /** 画面を作り直すとき、入力中だった古い欄を、選んだままにして捨てません。残すと、欄がないのに日本語入力が続きます。 */
    @Test public void recreatedFieldsLoseTheirFocus() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("focus"));
        Route route = split(book);
        RouteEditScreen edit = new RouteEditScreen(null, null, book, route);
        RouteStationScreen station = new RouteStationScreen(null, null, book, route);
        for (net.minecraft.client.gui.GuiScreen screen : new net.minecraft.client.gui.GuiScreen[] {edit, station, new RouteListScreen(null, book), new StationSearchScreen(null, book, false, (x, z) -> { }), new RouteGroupScreen(null, null, book, route), new RouteCatalogScreen(null, null, book)}) {
            screen.width = 427; screen.height = 240; screen.initGui();
            if (screen == station) station.editStop(0);
            List<net.minecraft.client.gui.GuiTextField> fields = screen == station ? Arrays.asList(station.readingField(0), station.readingField(1), station.readingField(2)) : fields(screen);
            assertFalse(screen.getClass().getName(), fields.isEmpty());
            for (net.minecraft.client.gui.GuiTextField field : fields) field.setFocused(true);
            if (screen == station) station.commit(); else screen.initGui();
            for (net.minecraft.client.gui.GuiTextField field : fields) assertFalse(screen.getClass().getName(), field.isFocused());
        }
        station.editStop(1); net.minecraft.client.gui.GuiTextField reading = station.readingField(0); assertTrue(reading.isFocused());
        station.keyTyped((char) 27, org.lwjgl.input.Keyboard.KEY_ESCAPE); assertFalse("取り消したとき", reading.isFocused()); assertEquals(-1, station.editingStop());
        station.editStop(1); reading = station.readingField(0); station.onGuiClosed(); assertFalse("閉じたとき", reading.isFocused());
        // 始める数字は、直接書き込まれた全角の数字も受け取ります。
        edit.numbering(Route.Numbering.FORWARD); edit.firstField().setFocused(true); edit.firstField().setText("１２"); edit.updateScreen(); assertEquals(12, route.firstNumber);
        edit.firstField().setText("x"); edit.updateScreen(); assertEquals(12, route.firstNumber); edit.firstField().setFocused(false); edit.updateScreen(); assertEquals("12", edit.firstField().getText());
    }
    private static List<net.minecraft.client.gui.GuiTextField> fields(Object screen) throws Exception {
        List<net.minecraft.client.gui.GuiTextField> result = new ArrayList<net.minecraft.client.gui.GuiTextField>();
        for (java.lang.reflect.Field field : screen.getClass().getDeclaredFields()) if (field.getType() == net.minecraft.client.gui.GuiTextField.class) {
            field.setAccessible(true);
            if (field.get(screen) != null) result.add((net.minecraft.client.gui.GuiTextField) field.get(screen));
        }
        return result;
    }
    @Test public void editedStationsStayWhenTheAlignmentChanges() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("s2"));
        Route route = book.add(RouteCatalog.get().find("JR山手線"), RouteAlignment.PRESET);
        Route.Stop edited = route.stops.get(0), other = route.stops.get(1);
        edited.x = 12.5; edited.edited = true;
        double before = other.x;
        book.relocate(RouteCatalog.get(), RouteAlignment.PRESET, new RouteAlignment(RouteAlignment.PRESET.x + 50, RouteAlignment.PRESET.z, RouteAlignment.PRESET.scale, 0, 0));
        assertEquals(12.5, edited.x, 0); assertEquals(before + 50, other.x, 0.01);
    }
    @Test public void catalogAddsAndRemovesRoutesWithoutOverlappingControls() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("c"));
        for (int[] size : SIZES) {
            RouteCatalogScreen screen = new RouteCatalogScreen(null, null, book);
            screen.width = size[0]; screen.height = size[1]; screen.initGui();
            for (GuiButton button : check(screen, size)) if (button.id >= RouteCatalogScreen.FIRST_ROW) assertFalse("位置が決まるまで加えられません", button.enabled);
            assertEquals("初めは分類だけを並べます", 15 - 1, screen.rows().size());
            for (Object group : new ArrayList<Object>(screen.rows())) screen.open((String) group, true);
            screen.scrollBy(1000);
            assertTrue(check(screen, size).stream().anyMatch(button -> button.id >= RouteCatalogScreen.FIRST_ROW));
            assertEquals(14 + RouteCatalog.get().entries.size(), screen.rows().size());
            // 分類の中は、路線の一覧へ加えたときと同じ順です。
            List<String> order = new ArrayList<String>();
            int first = screen.rows().indexOf("JR東日本") + 1;
            for (Object row : screen.rows().subList(first, first + 5)) order.add(RouteCatalog.get().entries.get((Integer) row).name);
            assertEquals(Arrays.asList("東北新幹線", "上越新幹線", "北陸新幹線", "JR東海道線", "JR伊東線"), order);
            for (Object group : new ArrayList<Object>(screen.rows())) if (group instanceof String) screen.open((String) group, false);
            screen.actionPerformed(new GuiButton(RouteCatalogScreen.BASE, 0, 0, "")); check(screen, size);
        }
        book.alignment = RouteAlignment.PRESET;
        RouteCatalogScreen screen = new RouteCatalogScreen(null, null, book);
        screen.width = 427; screen.height = 240; screen.initGui();
        screen.actionPerformed(new GuiButton(RouteCatalogScreen.FIRST_ROW, 0, 0, ""));
        Route route = book.routes().get(0);
        assertEquals("JR山手線", route.name); assertTrue(route.loop); assertEquals(30, route.stations());
        // 位置を合わせ直すと駅も動き、手で足した駅は残ります。
        route.stops.add(new Route.Stop("独自駅", 5, 5, false));
        double before = route.stops.get(0).x;
        book.relocate(RouteCatalog.get(), new RouteAlignment(RouteAlignment.PRESET.x + 100, RouteAlignment.PRESET.z, RouteAlignment.PRESET.scale, 0, 0));
        assertEquals(before + 100, route.stops.get(0).x, 0.01); assertEquals(5, route.stops.get(30).x, 0);
        assertEquals("JR山手線", new RouteBook(book.folder).routes().get(0).shape);
        screen.actionPerformed(new GuiButton(RouteCatalogScreen.FIRST_ROW, 0, 0, ""));
        assertTrue(book.routes().isEmpty());
        // 会社ごとと、すべての路線をまとめて加えます。
        java.util.function.Function<Integer, GuiButton> button = id -> { try { return check(screen, new int[] {427, 240}).stream().filter(each -> each.id == id).findFirst().get(); } catch (Exception exception) { throw new IllegalStateException(exception); } };
        screen.scrollBy(-1000);
        int central = screen.rows().indexOf("JR東海");
        screen.actionPerformed(button.apply(RouteCatalogScreen.GROUP_ADD + central));
        assertEquals(Arrays.asList("東海道新幹線", "JR御殿場線"), Arrays.asList(book.routes().get(0).name, book.routes().get(1).name)); assertEquals(2, book.routes().size());
        assertFalse(button.apply(RouteCatalogScreen.GROUP_ADD + central).enabled); assertTrue(button.apply(RouteCatalogScreen.GROUP_ADD).enabled);
        screen.actionPerformed(button.apply(RouteCatalogScreen.ADD_EVERY));
        assertEquals(RouteCatalog.get().entries.size(), book.routes().size()); assertFalse(button.apply(RouteCatalogScreen.ADD_EVERY).enabled);
    }
    /** 路線を好きな分類へ入れられます。ない分類は作り、空になった分類は消えます。 */
    @Test public void routesCanBeAssignedToNewGroups() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("h"));
        Route own = route(book, "自分の線", "A", 0, "B", 100), other = route(book, "別の線", "A", 0, "C", 100);
        assertEquals("作成した路線", RouteGroups.of(own));
        for (int[] size : SIZES) {
            RouteGroupScreen screen = new RouteGroupScreen(null, null, book, own);
            screen.width = size[0]; screen.height = size[1]; screen.initGui(); check(screen, size);
            assertEquals("", screen.rows().get(0)); assertEquals("JR東日本", screen.rows().get(1)); assertEquals(RouteGroups.OWN, screen.rows().get(screen.rows().size() - 1));
            screen.scrollBy(100); check(screen, size);
            screen.type("東京"); assertEquals(Arrays.asList("東京", "東京メトロ"), screen.rows()); check(screen, size);
            screen.type(" 東京メトロ "); assertEquals(Arrays.asList("東京メトロ"), screen.rows());
        }
        RouteGroupScreen screen = new RouteGroupScreen(null, null, book, own);
        screen.width = 427; screen.height = 240; screen.initGui(); screen.type("架空鉄道"); screen.assign(screen.rows().get(0));
        assertEquals(Arrays.asList("架空鉄道", RouteGroups.OWN), new ArrayList<String>(RouteGroups.split(new RouteBook(book.folder).routes()).keySet()));
        assertTrue(RouteGroups.names(book.routes()).contains("架空鉄道")); assertEquals("架空鉄道", own.copy().group);
        screen.assign("東急"); screen.assign("東急"); assertFalse("使っていない分類は残りません", RouteGroups.names(book.routes()).contains("架空鉄道"));
        screen.assign(""); assertEquals(RouteGroups.OWN, RouteGroups.of(own));
        List<Integer> places = Arrays.asList(0, 1);
        book.sort(Collections.singleton(places)); assertSame("自分で作った路線は名前順です", other, book.routes().get(0));
    }
    @Test public void ownRoutesChooseABadgeDesignAndNumbering() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("n"));
        Route route = book.create();
        route.name = "東急テスト線"; route.symbol = "XY"; route.setRgb(0x123456);
        for (String name : new String[] {"A", "", "C", "D"}) route.stops.add(new Route.Stop(name, route.stops.size() * 1000, 0, name.isEmpty()));
        assertEquals("番号は初めは付けません", "", route.code(route.stops.get(0)));
        assertEquals("選んでいなければ、路線名から形を決めます", RouteBadge.Form.FILLED, RouteBadge.style(route).form); assertEquals("自動", RouteBadge.designName(route.badge));
        RouteEditScreen screen = new RouteEditScreen(null, null, book, route);
        screen.width = 427; screen.height = 240; screen.initGui();
        screen.numbering(Route.Numbering.FORWARD);
        assertEquals(Route.Numbering.FORWARD, route.numbering);
        assertEquals("XY01", route.code(route.stops.get(0))); assertEquals("", route.code(route.stops.get(1))); assertEquals("XY03", route.code(route.stops.get(3)));
        screen.numbering(Route.Numbering.BACKWARD); screen.firstField().setText("2"); screen.updateScreen();
        assertEquals(Route.Numbering.BACKWARD, route.numbering); assertEquals(2, route.firstNumber);
        assertEquals("終点から数えます", "XY04", route.code(route.stops.get(0))); assertEquals("XY02", route.code(route.stops.get(3)));
        RouteBadgeScreen badges = new RouteBadgeScreen(screen, null, book, route);
        badges.width = 427; badges.height = 240; badges.initGui();
        for (int i = 0; i < RouteBadge.DESIGNS.length; i++) if (RouteBadge.DESIGNS[i][0].equals("東京メトロ")) badges.choose(i);
        assertEquals("東京メトロ", route.badge);
        RouteBadge.Style style = RouteBadge.style(route);
        assertEquals(RouteBadge.Form.RING, style.form); assertEquals("路線の色で描きます", 0x123456, style.color);
        for (String[] design : RouteBadge.DESIGNS) assertNotNull(design[0], design[1].isEmpty() ? RouteBadge.style(route.name, "XY", 0x123456, true) : RouteBadge.design(design[1], "XY", 0x123456));
        assertEquals(RouteBadge.Form.SHINKANSEN, RouteBadge.design(RouteBadge.SHINKANSEN, "", 0x123456).form);
        Route loaded = new RouteBook(book.folder).routes().get(0);
        assertEquals("東京メトロ", loaded.badge); assertEquals(Route.Numbering.BACKWARD, loaded.numbering); assertEquals(2, loaded.firstNumber);
        // 実在の路線は、選んだ形や番号を使いません。
        loaded.shape = "JR山手線"; assertEquals("", loaded.code(loaded.stops.get(0)));
    }
    @Test public void stopsCanBeReorderedRemovedAndRecolored() {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("e"));
        Route route = book.create();
        for (String name : new String[] {"A", "B", "C"}) route.stops.add(new Route.Stop(name, route.stops.size(), 0, false));
        RouteStationScreen stations = new RouteStationScreen(null, null, book, route);
        stations.width = 427; stations.height = 400; stations.initGui();
        int first = RouteStationScreen.LIST_TOP + 5;
        // 六つの点でつかみ、1行下へ動かします。
        stations.actionPerformed(new GuiButton(RouteStationScreen.GRIP, 0, 0, ""));
        stations.mouseClickMove(10, first + RouteStationScreen.ROW, 0, 0);
        stations.mouseMovedOrUp(10, first + RouteStationScreen.ROW, 0);
        assertEquals("B", route.stops.get(0).name); assertEquals("A", route.stops.get(1).name); assertSame("選んだ駅が付いていきます", route.stops.get(1), RouteEditor.picked());
        for (int i = 0; i < 3; i++) assertEquals("駅の位置は動きません", i, route.stops.get(i).x, 0);
        // 経由点は越えて、駅名だけが入れ替わります。つかんでから離すまでを、1回で戻せます。
        route.stops.add(1, new Route.Stop("", 9, 0, true)); stations.initGui();
        stations.actionPerformed(new GuiButton(RouteStationScreen.GRIP, 0, 0, "")); stations.mouseClickMove(10, first + RouteStationScreen.ROW, 0, 0); stations.mouseClickMove(10, first + RouteStationScreen.ROW * 2, 0, 0); stations.mouseMovedOrUp(10, 0, 0);
        assertEquals("A", route.stops.get(0).name); assertTrue(route.stops.get(1).via); assertEquals("", route.stops.get(1).name); assertEquals("C", route.stops.get(2).name); assertEquals("B", route.stops.get(3).name); assertEquals(1, route.stops.get(2).x, 0);
        stations.actionPerformed(new GuiButton(RouteStationScreen.UNDO, 0, 0, ""));
        assertEquals("B", route.stops.get(0).name); assertEquals("A", route.stops.get(2).name); assertEquals("C", route.stops.get(3).name);
        route.stops.remove(1); stations.initGui();
        stations.actionPerformed(new GuiButton(RouteStationScreen.REMOVE + 1, 0, 0, ""));
        assertEquals(2, route.stops.size()); assertNull(RouteEditor.picked());
        // 駅名は3行で編集し、読みを自動で入れます。手で直した読みは、そのまま残します。
        stations.editStop(0);
        assertEquals(0, stations.editingStop());
        stations.readingField(0).setText("渋谷"); stations.guess(0);
        assertEquals("しぶや", stations.readingField(1).getText()); assertEquals("Shibuya", stations.readingField(2).getText());
        stations.readingField(1).setText("しぶやえき"); stations.guess(1);
        assertEquals("Shibuyaeki", stations.readingField(2).getText());
        stations.readingField(0).setText("新宿"); stations.guess(0);
        assertEquals("しぶやえき", stations.readingField(1).getText());
        stations.editStop(1);
        assertEquals("新宿", route.stops.get(0).name); assertEquals("しぶやえき", route.stops.get(0).kana); assertEquals("Shibuyaeki", route.stops.get(0).roman);
        stations.commit(); assertEquals(-1, stations.editingStop());
        assertEquals("読みの分からない漢字が残るときは入れません", "", RouteStationScreen.guessKana("鬱駅"));
        stations.onGuiClosed();
        RouteEditScreen screen = new RouteEditScreen(null, null, book, route);
        screen.width = 427; screen.height = 400; screen.initGui();
        // 日本語入力のMODが欄へ直接書き込んだ名前も、キー入力なしで反映します。
        screen.nameField().setText("テスト線"); screen.updateScreen(); assertEquals("テスト線", route.name);
        screen.nameField().setText("テスト本線"); screen.initGui(); assertEquals("画面を作り直しても残ります", "テスト本線", screen.nameField().getText()); assertEquals("テスト本線", route.name);
        screen.actionPerformed(new GuiButton(RouteEditScreen.DELETE, 0, 0, ""));
        assertTrue("1回目の操作では消えません", book.routes().contains(route));
    }
}
