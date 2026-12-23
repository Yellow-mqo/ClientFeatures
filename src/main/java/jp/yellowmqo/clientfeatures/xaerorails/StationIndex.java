package jp.yellowmqo.clientfeatures.xaerorails;

import java.text.Normalizer;
import java.util.*;

/** 登録した路線の駅を、名前・ふりがな・ローマ字・駅番号で探します。 */
final class StationIndex {
    /** 同じ名前の近い駅をまとめた、1つの駅です。 */
    static final class Found {
        String name, kana = "", roman = "";
        final List<Route> routes = new ArrayList<Route>();
        final List<Route.Stop> stops = new ArrayList<Route.Stop>();
        final List<String> codes = new ArrayList<String>();
        /** 地図で中央に置く、乗り場の真ん中に一番近い駅の位置です。 */
        double x, z;
        private final List<String> words = new ArrayList<String>();

        private boolean near(Route.Stop stop) {
            for (Route.Stop each : stops) if (RouteLayout.length(each.x - stop.x, each.z - stop.z) <= RouteLayout.COMPLEX) return true;
            return false;
        }
        private void add(Found other) {
            stops.addAll(other.stops);
            for (Route route : other.routes) if (!routes.contains(route)) routes.add(route);
            for (String code : other.codes) if (!codes.contains(code)) codes.add(code);
            if (kana.isEmpty()) kana = other.kana;
            if (roman.isEmpty()) roman = other.roman;
        }
        private void finish() {
            double middleX = 0, middleZ = 0, best = Double.MAX_VALUE;
            for (Route.Stop stop : stops) { middleX += stop.x / stops.size(); middleZ += stop.z / stops.size(); }
            for (Route.Stop stop : stops) {
                double distance = RouteLayout.length(stop.x - middleX, stop.z - middleZ);
                if (distance < best) { best = distance; x = stop.x; z = stop.z; }
            }
            String[] reading = kana.isEmpty() && roman.isEmpty() ? RouteCatalog.get().reading(name) : null;
            if (reading != null) { kana = reading[0]; roman = reading[1]; }
            for (String each : new String[] {name, kana, roman}) words.add(plain(each));
            for (String code : codes) words.add(plain(code));
            words.removeIf(String::isEmpty);
        }
        private RouteBook book;
        /** その路線を地図に描かないかどうかです。「のみ」で選んだ路線がある間は、選んでいない路線を描きません。 */
        boolean hidden(Route route) { return !book.shown(route); }
        /** 乗り入れる路線がすべて非表示で、路線図に出ない駅かどうかです。 */
        boolean hidden() {
            for (Route route : routes) if (!hidden(route)) return false;
            return true;
        }
        /** 合い方です。小さいほどよく、0は全体、2は始め、4は途中が同じです。長音やローマ字の書き方をそろえて合ったときは1を足し、合わなければ-1を返します。 */
        private int match(String text, String loose) {
            int result = -1;
            for (String word : words) {
                int value = rank(word, text);
                // 長音を重ねて入力したときだけそろえ、「おか」で「おおか」が出るような余分な結果を避けます。
                if (!loose.equals(text)) { int other = rank(roman(shorten(word)), roman(loose)); if (other >= 0 && (value < 0 || other + 1 < value)) value = other + 1; }
                if (value < 0) { int other = rank(roman(word), roman(text)); if (other >= 0) value = other + 1; }
                if (value >= 0 && (result < 0 || value < result)) result = value;
            }
            return result;
        }
        private static int rank(String word, String text) {
            int at = word.indexOf(text);
            return at < 0 ? -1 : word.equals(text) ? 0 : at == 0 ? 2 : 4;
        }
    }
    private final List<Found> stations = new ArrayList<Found>();

    StationIndex(RouteBook book) {
        Map<String, List<Found>> names = new LinkedHashMap<String, List<Found>>();
        for (Route route : book.routes()) for (Route.Stop stop : route.allStops()) {
            if (stop.via || stop.name.isEmpty()) continue;
            Found found = new Found();
            found.name = stop.name; found.routes.add(route); found.stops.add(stop);
            found.kana = stop.kana; found.roman = stop.roman;
            Map.Entry<RouteCatalog.Entry, Integer> real = StationPlaces.real(route, stop, book.alignment);
            String own = route.code(stop);
            if (!own.isEmpty()) found.codes.add(own);
            if (real != null) {
                int at = real.getValue();
                if (!real.getKey().codes[at].isEmpty()) found.codes.add(real.getKey().codes[at]);
                if (found.kana.isEmpty()) found.kana = real.getKey().kana[at];
                if (found.roman.isEmpty()) found.roman = real.getKey().roman[at];
            }
            List<Found> same = names.computeIfAbsent(stop.name.replace('ケ', 'ヶ'), key -> new ArrayList<Found>());
            Found first = null;
            // 離れた2つの駅の間にある駅が見つかったら、3つを1つにまとめます。
            for (Iterator<Found> i = same.iterator(); i.hasNext();) {
                Found each = i.next();
                if (!each.near(stop)) continue;
                if (first == null) { first = each; first.add(found); } else { first.add(each); i.remove(); }
            }
            if (first == null) same.add(found);
        }
        for (List<Found> same : names.values()) stations.addAll(same);
        for (Found each : stations) {
            // 地図に出ている路線を先に並べます。
            each.book = book;
            each.routes.sort(Comparator.comparing(each::hidden));
            each.finish();
        }
    }
    List<Found> all() { return stations; }
    /** 合い方のよい順、乗り入れる路線の多い順です。何も入力していなければ、空の一覧を返します。 */
    List<Found> search(String filter) {
        String text = plain(filter);
        if (text.length() > 1 && text.endsWith("駅")) text = text.substring(0, text.length() - 1);
        if (text.isEmpty()) return Collections.emptyList();
        String loose = shorten(text);
        Map<Found, Integer> matched = new IdentityHashMap<Found, Integer>();
        List<Found> result = new ArrayList<Found>();
        for (Found each : stations) {
            int value = each.match(text, loose);
            if (value >= 0) { matched.put(each, value); result.add(each); }
        }
        result.sort(Comparator.<Found>comparingInt(matched::get).thenComparingInt(each -> -each.routes.size()).thenComparing(each -> each.kana.isEmpty() ? each.name : each.kana));
        return result;
    }
    private static final String[] VOWELS = {"あかがさざただなはばぱまやゃらわ", "いきぎしじちぢにひびぴみり", "うくぐすずつづぬふぶぷむゆゅるゔ", "えけげせぜてでねへべぺめれ", "おこごそぞとどのほぼぽもよょろを"};
    /** 長音を1文字に縮めます。「toukyou」「tookyoo」と「tokyo」、「とおきょお」「とーきょー」と「とうきょう」が同じになります。 */
    static String shorten(String text) {
        text = text.replaceAll("o[ou]+", "o").replaceAll("([aiue])\\1+", "$1");
        StringBuilder result = new StringBuilder();
        int vowel = -1;
        for (char c : text.toCharArray()) {
            if (vowel >= 0 && (c == 'ー' || c == "あいうえお".charAt(vowel) || vowel == 4 && c == 'う')) continue;
            result.append(c);
            vowel = -1;
            for (int i = 0; i < VOWELS.length; i++) if (VOWELS[i].indexOf(c) >= 0) vowel = i;
        }
        return result.toString();
    }
    /** 「si」と「shi」、「tu」と「tsu」、「zyo」と「jo」、「shinbashi」と「shimbashi」など、ローマ字の書き方をそろえます。 */
    static String roman(String text) {
        return text.replace("cch", "tch").replace("shi", "si").replaceAll("sh(?=[aueo])", "sy").replace("chi", "ti").replaceAll("ch(?=[aueo])", "ty").replace("tsu", "tu")
            .replace("ji", "zi").replace("di", "zi").replaceAll("[jd]y(?=[aueo])", "zy").replaceAll("j(?=[aueo])", "zy").replaceAll("cy(?=[aueo])", "ty").replace("dzu", "zu").replace("du", "zu").replace("fu", "hu")
            .replaceAll("m(?=[bpm])", "n").replaceAll("nn(?![aiueoy])", "n");
    }
    /** 全角・大文字・長音の記号・カタカナ・区切りの違いを除きます。 */
    static String plain(String text) {
        text = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        // 濁点は残し、ローマ字の長音の記号だけを外します。
        text = Normalizer.normalize(Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("[\\u0300-\\u036F]", ""), Normalizer.Form.NFC);
        StringBuilder result = new StringBuilder();
        for (char c : text.replace('ヶ', 'ケ').toCharArray()) {
            if (Character.isWhitespace(c) || "-・'’.".indexOf(c) >= 0) continue;
            result.append(c >= 'ァ' && c <= 'ヴ' ? (char) (c - 96) : c);
        }
        return result.toString();
    }
}
