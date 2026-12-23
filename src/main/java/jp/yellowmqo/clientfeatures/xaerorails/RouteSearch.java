package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;

/** 路線の検索です。路線名・記号・駅名を、漢字・かな・ローマ字のどれでも探せます。 */
final class RouteSearch {
    /** 駅名にない言葉と、駅名とは読みの違う言葉です。 */
    private static final String[] WORDS = {
        "山手", "やまのて", "京浜東北", "けいひんとうほく", "根岸", "ねぎし", "東海道", "とうかいどう", "横須賀", "よこすか", "総武", "そうぶ", "快速", "かいそく", "中央", "ちゅうおう", "本線", "ほんせん", "青梅", "おうめ",
        "短絡", "たんらく", "五日市", "いつかいち", "各駅停車", "かくえきていしゃ", "埼京", "さいきょう", "川越", "かわごえ", "八高", "はちこう", "湘南", "しょうなん", "新宿", "しんじゅく", "宇都宮", "うつのみや", "高崎", "たかさき",
        "常磐新", "じょうばんしん", "常磐", "じょうばん", "京葉", "けいよう", "武蔵野", "むさしの", "南武", "なんぶ", "支線", "しせん", "横浜", "よこはま", "鶴見", "つるみ", "相模", "さがみ", "南線", "なんせん", "北線", "ほくせん",
        "成田", "なりた", "空港", "くうこう", "我孫子", "あびこ", "外房", "そとぼう", "内房", "うちぼう", "久留里", "くるり", "御殿場", "ごてんば", "新幹線", "しんかんせん", "東北", "とうほく", "上越", "じょうえつ", "北陸", "ほくりく",
        "東京メトロ", "とうきょうめとろ", "東京", "とうきょう", "銀座", "ぎんざ", "丸ノ内", "まるのうち", "日比谷", "ひびや", "東西", "とうざい", "千代田", "ちよだ", "有楽町", "ゆうらくちょう", "半蔵門", "はんぞうもん", "南北", "なんぼく", "副都心", "ふくとしん",
        "都営", "とえい", "浅草", "あさくさ", "三田", "みた", "大江戸", "おおえど", "都電", "とでん", "荒川", "あらかわ", "舎人", "とねり", "日暮里", "にっぽり", "臨海", "りんかい", "高速鉄道", "こうそくてつどう", "新交通", "しんこうつう", "高速", "こうそく", "交通", "こうつう",
        "羽田", "はねだ", "多摩都市", "たまとし", "多摩湖", "たまこ", "多摩川", "たまがわ", "多摩", "たま", "首都圏", "しゅとけん", "新都市", "しんとし", "都市", "とし", "鉄道", "てつどう", "鐵道", "てつどう", "電鉄", "でんてつ", "急行", "きゅうこう",
        "東急", "とうきゅう", "東横", "とうよこ", "目黒", "めぐろ", "田園都市", "でんえんとし", "大井町", "おおいまち", "池上", "いけがみ", "世田谷", "せたがや", "新横浜", "しんよこはま", "こどもの国", "こどものくに", "小田急", "おだきゅう", "小田原", "おだわら",
        "江ノ島", "えのしま", "京王", "けいおう", "新線", "しんせん", "相模原", "さがみはら", "高尾", "たかお", "競馬場", "けいばじょう", "動物園", "どうぶつえん", "井の頭", "いのかしら", "西武園", "せいぶえん", "西武", "せいぶ", "池袋", "いけぶくろ", "秩父", "ちちぶ",
        "豊島", "としま", "狭山", "さやま", "拝島", "はいじま", "国分寺", "こくぶんじ", "山口", "やまぐち", "東武", "とうぶ", "伊勢崎", "いせさき", "亀戸", "かめいど", "大師", "だいし", "日光", "にっこう", "野田", "のだ", "東上", "とうじょう", "越生", "おごせ",
        "新京成", "しんけいせい", "京成", "けいせい", "押上", "おしあげ", "金町", "かなまち", "千葉", "ちば", "千原", "ちはら", "松戸", "まつど", "北総", "ほくそう", "東葉", "とうよう", "埼玉", "さいたま", "京急", "けいきゅう", "逗子", "ずし", "久里浜", "くりはま", "相鉄", "そうてつ", "直通", "ちょくつう",
        "市営地下鉄", "しえいちかてつ", "金沢", "かなざわ", "伊奈", "いな", "関東", "かんとう", "常総", "じょうそう", "竜ヶ崎", "りゅうがさき", "小湊", "こみなと", "伊豆箱根", "いずはこね", "大雄山", "だいゆうざん", "山万", "やままん", "ユーカリが丘", "ゆーかりがおか",
        "流鉄", "りゅうてつ", "流山", "ながれやま", "号線", "ごうせん", "両毛", "りょうもう", "水戸", "みと", "東金", "とうがね", "鹿島", "かしま", "伊東", "いとう", "佐野", "さの", "小泉", "こいずみ", "桐生", "きりゅう", "東成田", "ひがしなりた", "芝山", "しばやま",
        "上毛", "じょうもう", "渓谷", "けいこく", "真岡", "もおか", "芳賀", "はが", "箱根登山", "はこねとざん", "富士", "ふじ", "銚子", "ちょうし", "大宮", "おおみや", "西浦和", "にしうらわ", "国立", "くにたち", "貨物", "かもつ", "海芝浦", "うみしばうら", "大川", "おおかわ",
        "北綾瀬", "きたあやせ", "山陽", "さんよう", "九州", "きゅうしゅう", "北海道", "ほっかいどう", "線", "せん"};
    private static final String[] ROMAN = {
        "きゃ", "kya", "きゅ", "kyu", "きょ", "kyo", "しゃ", "sha", "しゅ", "shu", "しょ", "sho", "ちゃ", "cha", "ちゅ", "chu", "ちょ", "cho", "にゃ", "nya", "にゅ", "nyu", "にょ", "nyo", "ひゃ", "hya", "ひゅ", "hyu", "ひょ", "hyo",
        "みゃ", "mya", "みゅ", "myu", "みょ", "myo", "りゃ", "rya", "りゅ", "ryu", "りょ", "ryo", "ぎゃ", "gya", "ぎゅ", "gyu", "ぎょ", "gyo", "じゃ", "ja", "じゅ", "ju", "じょ", "jo", "びゃ", "bya", "びゅ", "byu", "びょ", "byo", "ぴゃ", "pya", "ぴゅ", "pyu", "ぴょ", "pyo",
        "しぇ", "she", "じぇ", "je", "ちぇ", "che", "てぃ", "ti", "でぃ", "di", "ふぁ", "fa", "ふぃ", "fi", "ふぇ", "fe", "ふぉ", "fo", "うぃ", "wi", "うぇ", "we"};
    private static final String KANA = "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをんがぎぐげござじずぜぞだぢづでどばびぶべぼぱぴぷぺぽゔぁぃぅぇぉ";
    private static final String[] SINGLE = ("a i u e o ka ki ku ke ko sa shi su se so ta chi tsu te to na ni nu ne no ha hi fu he ho ma mi mu me mo ya yu yo ra ri ru re ro wa o n "
        + "ga gi gu ge go za ji zu ze zo da ji zu de do ba bi bu be bo pa pi pu pe po vu a i u e o").split(" ");
    /** これより短いローマ字は、ほとんどの路線に合ってしまうため、路線名の言葉の始めだけを調べます。 */
    private static final int SHORT = 3;

    /** 1つの名前の、照合する書き方です。 */
    private static final class Words {
        final List<String> plain = new ArrayList<String>(), roman = new ArrayList<String>(), loose = new ArrayList<String>();
        /** 言葉ごとのローマ字の始めです。 */
        final List<String> starts = new ArrayList<String>();
        void add(String word) {
            if (word.isEmpty() || plain.contains(word)) return;
            plain.add(word); roman.add(StationIndex.roman(word)); loose.add(StationIndex.roman(StationIndex.shorten(word)));
        }
        private static boolean any(List<String> words, String text) { for (String word : words) if (word.contains(text)) return true; return false; }
        boolean contains(Text text) { return any(plain, text.plain) || any(roman, text.roman) || text.loose != null && any(loose, text.loose); }
        boolean starts(Text text) { for (String word : starts) if (word.startsWith(text.plain) || StationIndex.roman(word).startsWith(text.roman)) return true; return false; }
    }
    /** 入力した文字です。長音を重ねて入力したときだけ、縮めた形でも調べます。 */
    private static final class Text {
        final String plain, roman, loose;
        Text(String filter) {
            plain = StationIndex.plain(filter); roman = StationIndex.roman(plain);
            String value = StationIndex.shorten(plain);
            loose = value.equals(plain) ? null : StationIndex.roman(value);
        }
        boolean vague() { return plain.length() < SHORT && plain.matches("[a-z]+"); }
    }
    private static final Map<String, Words> NAMES = new HashMap<String, Words>();
    /** 駅名ごとの、ふりがなとローマ字です。 */
    private static Map<String, Words> stations;
    private static final Map<String, String> KANA_OF = new HashMap<String, String>();
    private static int longest;
    private RouteSearch() { }

    private static void prepare() {
        if (stations != null) return;
        Map<String, Words> found = new HashMap<String, Words>();
        for (RouteCatalog.Entry entry : RouteCatalog.get().all) for (int i = 0; i < entry.stations.length; i++) {
            String name = StationIndex.plain(entry.stations[i]), kana = StationIndex.plain(entry.kana[i]);
            if (name.isEmpty()) continue;
            Words words = found.computeIfAbsent(name, key -> new Words());
            words.add(name); words.add(kana); words.add(StationIndex.plain(entry.roman[i]));
            if (name.length() > 1 && !kana.isEmpty()) KANA_OF.putIfAbsent(name, kana);
        }
        for (int i = 0; i < WORDS.length; i += 2) KANA_OF.put(StationIndex.plain(WORDS[i]), StationIndex.plain(WORDS[i + 1]));
        for (String word : KANA_OF.keySet()) longest = Math.max(longest, word.length());
        stations = found;
    }
    /** 名前を言葉に分けた、ふりがなの並びです。読みの分からない漢字はそのまま残します。 */
    static List<String> kana(String name) {
        prepare();
        String text = StationIndex.plain(name);
        List<String> result = new ArrayList<String>();
        StringBuilder rest = new StringBuilder();
        for (int i = 0; i < text.length();) {
            String word = null;
            for (int length = Math.min(longest, text.length() - i); length > 0 && word == null; length--) if (KANA_OF.containsKey(text.substring(i, i + length))) word = text.substring(i, i + length);
            boolean mark = word == null && !Character.isLetterOrDigit(text.charAt(i)) && text.charAt(i) != 'ー';
            if ((word != null || mark) && rest.length() > 0) { result.add(rest.toString()); rest.setLength(0); }
            if (word != null) { result.add(KANA_OF.get(word)); i += word.length(); continue; }
            if (!mark) rest.append(text.charAt(i));
            i++;
        }
        if (rest.length() > 0) result.add(rest.toString());
        return result;
    }
    /** ふりがなをローマ字にします。長音は省き、ほかの文字はそのまま残します。 */
    static String roman(String kana) {
        StringBuilder result = new StringBuilder();
        boolean small = false;
        for (int i = 0; i < kana.length(); i++) {
            String next = null;
            if (kana.charAt(i) == 'っ') { small = true; continue; }
            if (kana.charAt(i) == 'ー') continue;
            if (i + 1 < kana.length()) for (int k = 0; k < ROMAN.length && next == null; k += 2) if (kana.startsWith(ROMAN[k], i)) next = ROMAN[k + 1];
            if (next != null) i++;
            else { int at = KANA.indexOf(kana.charAt(i)); next = at < 0 ? String.valueOf(kana.charAt(i)) : SINGLE[at]; }
            if (small) result.append(next.startsWith("ch") ? 't' : next.charAt(0));
            small = false;
            result.append(next);
        }
        return StationIndex.shorten(result.toString());
    }
    private static Words words(String name) {
        Words words = NAMES.get(name);
        if (words != null) return words;
        words = new Words();
        words.add(StationIndex.plain(name));
        List<String> kana = kana(name);
        words.add(String.join("", kana));
        StringBuilder all = new StringBuilder();
        for (String each : kana) { String roman = roman(each); all.append(roman); words.starts.add(roman); }
        words.add(all.toString());
        NAMES.put(name, words);
        return words;
    }
    /** 路線名か記号に合うかどうかです。 */
    static boolean route(String name, String symbol, String filter) { return route(name, symbol, new Text(filter)); }
    private static boolean route(String name, String symbol, Text text) {
        if (StationIndex.plain(name).contains(text.plain) || StationIndex.plain(symbol).contains(text.plain)) return true;
        return text.vague() ? words(name).starts(text) : words(name).contains(text);
    }
    /** 駅名に合うかどうかです。 */
    static boolean station(String name, String filter) { return station(name, new Text(filter)); }
    private static boolean station(String name, Text text) {
        prepare();
        String plain = StationIndex.plain(name);
        if (plain.contains(text.plain)) return true;
        Words words = stations.get(plain);
        return words != null && words.contains(text);
    }
    /** 路線名・記号・駅名のどれかに合う路線です。 */
    static boolean matches(Route route, String filter) {
        Text text = new Text(filter);
        if (text.plain.isEmpty() || route(route.name, route.symbol, text)) return true;
        for (Route.Stop stop : route.stops) if (!stop.via && (text.vague() ? StationIndex.plain(stop.name).contains(text.plain) : station(stop.name, text))) return true;
        return false;
    }
}
