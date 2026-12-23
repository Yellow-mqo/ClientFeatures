package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/** 路線の一覧で、表示をまとめて切り替える会社などの分類です。直通する会社の路線も、つながる会社に入れます。路線名の始めで決めます。 */
final class RouteGroups {
    /** 分類の名前と、その分類になる路線名の始めです。2つ以上に当てはまるときは、長く一致するほうにします。 */
    private static final String[][] GROUPS = {
        {"JR東日本", "JR", "東北新幹線", "上越新幹線", "北陸新幹線", "相鉄・JR", "東京臨海高速鉄道"},
        {"JR東海", "東海道新幹線", "JR御殿場線"},
        {"東京メトロ", "東京メトロ", "東葉高速"},
        {"都営", "都営", "都電", "日暮里・舎人ライナー"},
        {"東急", "東急", "横浜高速鉄道", "みなとみらい"},
        {"小田急", "小田急", "箱根登山", "江ノ島電鉄"},
        {"京王", "京王"},
        {"西武", "西武"},
        {"東武", "東武"},
        {"京成", "京成"},
        {"京急", "京急"},
        {"相鉄", "相鉄"},
        {"横浜市営地下鉄", "横浜市営地下鉄"},
    };
    static final String OTHER = "その他", OWN = "作成した路線";

    /** 会社ごとの、実在の路線の標準の並びです。 */
    private static final String[][] STANDARD = {
        {"東北新幹線", "上越新幹線", "北陸新幹線", "JR東海道線", "JR伊東線", "JR横須賀線", "JR湘南新宿ライン", "JR京浜東北線・根岸線", "JR横浜線", "JR南武線", "JR南武支線",
            "JR山手線", "JR中央本線", "JR中央線快速", "JR中央・総武線各駅停車", "JR総武快速線", "JR青梅線", "JR五日市線", "JR宇都宮線", "JR高崎線", "JR埼京線",
            "JR川越線(埼京・川越線)", "東京臨海高速鉄道りんかい線", "相鉄・JR直通線", "JR常磐線快速", "JR常磐線各駅停車", "JR常磐線", "JR京葉線", "JR武蔵野線", "JR相模線",
            "JR内房線", "JR外房線", "JR久留里線", "JR東金線", "JR総武本線", "JR成田線空港支線", "JR成田線", "JR成田線我孫子支線", "JR鹿島線", "JR両毛線",
            "JR水戸線", "JR日光線", "JR八高南線", "JR川越線(八高・川越線)", "JR八高北線", "JR鶴見線", "JR鶴見線大川支線", "JR鶴見線海芝浦支線", "JR東海道貨物線"},
        {"東海道新幹線", "JR御殿場線"},
        {"東京メトロ銀座線", "東京メトロ丸ノ内線", "東京メトロ丸ノ内支線", "東京メトロ日比谷線", "東京メトロ東西線", "東葉高速鉄道東葉高速線", "東京メトロ千代田線", "東京メトロ千代田線北綾瀬支線",
            "東京メトロ有楽町線", "東京メトロ半蔵門線", "東京メトロ南北線", "東京メトロ副都心線"},
        {"都営浅草線", "都営三田線", "都営新宿線", "都営大江戸線", "都電荒川線(東京さくらトラム)", "日暮里・舎人ライナー"},
        {"東急東横線", "東急目黒線", "東急新横浜線", "東急田園都市線", "東急大井町線", "東急池上線", "東急多摩川線", "東急世田谷線", "東急こどもの国線", "横浜高速鉄道みなとみらい線"},
        {"小田急小田原線", "小田急江ノ島線", "小田急多摩線", "箱根登山鉄道", "江ノ島電鉄江ノ島電鉄線"},
        {"京王線", "京王新線", "京王相模原線", "京王高尾線", "京王競馬場線", "京王動物園線", "京王井の頭線"},
        {"西武池袋線", "西武秩父線", "西武有楽町線", "西武豊島線", "西武狭山線", "西武山口線(レオライナー)", "西武新宿線", "西武拝島線", "西武多摩湖線", "西武国分寺線", "西武西武園線", "西武多摩川線"},
        {"東武伊勢崎線(東武スカイツリーライン)", "東武亀戸線", "東武大師線", "東武野田線(東武アーバンパークライン)", "東武伊勢崎線", "東武佐野線", "東武桐生線", "東武小泉線", "東武日光線", "東武宇都宮線",
            "東武東上線", "東武越生線"},
        {"京成本線", "京成押上線", "京成金町線", "京成千葉線", "京成千原線", "京成東成田線", "京成成田空港線(成田スカイアクセス線)", "京成松戸線(新京成線)"},
        {"京急本線", "京急久里浜線", "京急逗子線", "京急空港線", "京急大師線"},
        {"相鉄本線", "相鉄いずみ野線", "相鉄新横浜線"},
        {"横浜市営地下鉄ブルーライン", "横浜市営地下鉄グリーンライン"},
        {"東京モノレール羽田空港線", "東京臨海新交通臨海線(ゆりかもめ)", "ディズニーリゾートライン", "多摩都市モノレール", "埼玉新都市交通伊奈線(ニューシャトル)",
            "埼玉高速鉄道埼玉高速鉄道線(埼玉スタジアム線)", "秩父鉄道", "首都圏新都市鉄道常磐新線(つくばエクスプレス)", "流鉄流山線", "関東鉄道常総線", "関東鉄道竜ヶ崎線",
            "真岡鐵道", "金沢シーサイドライン", "湘南モノレール", "伊豆箱根鉄道大雄山線", "富士急行線", "北総鉄道北総線", "芝山鉄道", "銚子電鉄", "小湊鉄道線", "いすみ鉄道", "千葉都市モノレール1号線",
            "千葉都市モノレール2号線", "山万ユーカリが丘線", "わたらせ渓谷鐵道", "上毛電鉄", "宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)"},
    };
    private static final Map<String, Integer> RANKS = new HashMap<String, Integer>();
    static { for (int i = 0; i < STANDARD.length; i++) for (int k = 0; k < STANDARD[i].length; k++) RANKS.put(STANDARD[i][k], i * 1000 + k); }
    /** 標準の並びを決めた会社の数です。 */
    static int standards() { return STANDARD.length; }
    /** 路線がどの会社の標準の並びに入るかです。なければ-1です。 */
    static int standard(Route route) { return RANKS.containsKey(route.shape) ? RANKS.get(route.shape) / 1000 : -1; }
    /** 標準の並びの中での順番です。標準の並びにある路線だけに使います。 */
    static int rank(Route route) { return RANKS.get(route.shape) % 1000; }
    private RouteGroups() { }

    /** 分類の名前です。どれにも当てはまらない実在の路線は「その他」、自分で作った路線は「作成した路線」です。割り当てた分類があれば、それを使います。 */
    static String of(Route route) { return route.group.isEmpty() ? automatic(route) : route.group; }
    /** 路線名から自動で決まる分類です。 */
    static String automatic(Route route) { return of(route.name, !route.shape.isEmpty()); }
    private static String of(String name, boolean real) {
        String result = null;
        int length = 0;
        for (String[] group : GROUPS) for (int i = 1; i < group.length; i++) if (group[i].length() > length && name.startsWith(group[i])) { result = group[0]; length = group[i].length(); }
        return result != null ? result : real ? OTHER : OWN;
    }
    /** 実在の路線の一覧での位置を、分類ごとに標準の並びでまとめます。 */
    static Map<String, List<Integer>> catalog(List<RouteCatalog.Entry> entries) {
        Map<String, List<Integer>> result = new TreeMap<String, List<Integer>>(Comparator.comparingInt(RouteGroups::order));
        for (int i = 0; i < entries.size(); i++) result.computeIfAbsent(of(entries.get(i).name, true), key -> new ArrayList<Integer>()).add(i);
        for (List<Integer> group : result.values()) group.sort(Comparator.comparingInt(i -> RANKS.getOrDefault(entries.get(i).name, 0)));
        return result;
    }
    /** 一覧での分類の順です。利用者が作った分類は、「その他」の後に名前順で並べます。 */
    static int order(String group) {
        for (int i = 0; i < GROUPS.length; i++) if (GROUPS[i][0].equals(group)) return i;
        return group.equals(OTHER) ? GROUPS.length : group.equals(OWN) ? GROUPS.length + 2 : GROUPS.length + 1;
    }
    /** 選べる分類の名前です。路線に割り当てた新しい分類も含みます。 */
    static Collection<String> names(List<Route> routes) {
        Set<String> result = new TreeSet<String>(Comparator.comparingInt(RouteGroups::order).thenComparing(Comparator.naturalOrder()));
        for (String[] group : GROUPS) result.add(group[0]);
        result.add(OTHER); result.add(OWN);
        for (Route route : routes) result.add(of(route));
        return result;
    }
    /** 「整列」の順です。実在の路線を標準の並びにし、その後に、自分で作った路線を名前順に並べます。 */
    static final Comparator<Route> SORTED = Comparator.<Route>comparingInt(route -> RANKS.getOrDefault(route.shape, Integer.MAX_VALUE)).thenComparing(route -> RANKS.containsKey(route.shape) ? "" : route.name);
    /** 路線の一覧での位置を、分類ごとにまとめます。分類の中は一覧の順のままです。 */
    static Map<String, List<Integer>> split(List<Route> routes) {
        Map<String, List<Integer>> result = new TreeMap<String, List<Integer>>(Comparator.comparingInt(RouteGroups::order).thenComparing(Comparator.naturalOrder()));
        for (int i = 0; i < routes.size(); i++) result.computeIfAbsent(of(routes.get(i)), key -> new ArrayList<Integer>()).add(i);
        return result;
    }
}
