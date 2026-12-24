package jp.yellowmqo.clientfeatures.core;

import java.util.*;
import java.util.regex.Pattern;

/** 設定画面で変える、1つの地図でのRail Mapの設定です。値は変わりません。モデルの選択は、どの地図でも同じです。地図のMODのクラスには依存しません。 */
public final class RailMapOptions {
    /** テーマです。地図の背景・駅名・駅のメニューの色をまとめて決めます。計算機やキーボードのテーマと同じく、明るい順に並べます。 */
    public enum Tone {
        LIGHT("ライト", 0xF4F4F0, 0x1B7FB5, 0xFFFFFF, 0x202020, 0xF8F8F8, 0x222222, 0x646464, 0xE9E9E9, 0xD2D2D2, 0xBEBEBE),
        GRAY("グレー", 0x4A4A4A, 0x6FD3FF, 0x3F3F3F, 0xFFFFFF, 0x555555, 0xFFFFFF, 0xD6D6D6, 0x424242, 0x5E5E5E, 0x6E6E6E),
        DARK("ダーク", 0x191919, 0x6FD3FF, 0x131313, 0xFFFFFF, 0x262626, 0xFFFFFF, 0xB0B0B0, 0x181818, 0x383838, 0x444444),
        MIDNIGHT("ミッドナイト", 0x040404, 0x6FD3FF, 0x000000, 0xE7E7E7, 0x0A0A0A, 0xEEEEEE, 0x9C9C9C, 0x030303, 0x242424, 0x303030);
        public final String label;
        /** 地形を隠したときの地図の背景と、その上の線路の色です。 */
        public final int map, rail;
        /** 地図の駅名と路線名の縁取りと、駅名の文字の色です。 */
        public final int edge, text;
        /** 駅のメニューの、駅名標の地・駅名・読みの色です。青みのない灰色にします。 */
        public final int paper, ink, reading;
        /** 駅のメニューの、路線を並べる部分の地・選んでいる行・区切り線の色です。 */
        public final int body, hover, line;
        Tone(String label, int map, int rail, int edge, int text, int paper, int ink, int reading, int body, int hover, int line) {
            this.label = label; this.map = map; this.rail = rail; this.edge = edge; this.text = text; this.paper = paper; this.ink = ink; this.reading = reading;
            this.body = body; this.hover = hover; this.line = line;
        }
        /** 路線の色の文字が縁取りに埋もれる場合だけ、読める明るさまで白へ近づけます。 */
        public int readable(int rgb) {
            if (this == LIGHT) return rgb;
            for (int step = 0; step <= 10; step++) {
                int color = 0;
                for (int shift = 0; shift <= 16; shift += 8) { int part = rgb >> shift & 255; color |= part + (255 - part) * step / 10 << shift; }
                if ((luminance(color) + 0.05) / (luminance(edge) + 0.05) >= 4) return color;
            }
            return 0xFFFFFF;
        }
        private static double luminance(int rgb) { return 0.2126 * linear(rgb >> 16 & 255) + 0.7152 * linear(rgb >> 8 & 255) + 0.0722 * linear(rgb & 255); }
        private static double linear(int part) { return Math.pow(part / 255.0, 2.2); }
        /** テーマの番号(BaseTheme)のうち、明るい順の4段階から求めます。 */
        static Tone shade(int theme) { return values()[theme]; }
        static Tone of(String name, Tone fallback) {
            for (Tone tone : values()) if (tone.name().equalsIgnoreCase(name)) return tone;
            return fallback;
        }
    }
    /** ミニマップの表示項目です。SYNCが有効な間は、ほかの項目の代わりに全画面地図で選んでいる内容を使います。 */
    public enum Item {
        SYNC("全画面地図と同期", "sync", true), TERRAIN("地形", "terrain", true), RAILS("線路", "rails", false), ROUTES("路線図", "routes", false),
        STATION_NAMES("駅名", "stationNames", false), ROUTE_NAMES("路線名", "routeNames", false);
        public final String label, key;
        public final boolean initial;
        Item(String label, String key, boolean initial) { this.label = label; this.key = "minimap." + key; this.initial = initial; }
    }
    public static final Set<Item> DEFAULT_ITEMS;
    static {
        EnumSet<Item> items = EnumSet.noneOf(Item.class);
        for (Item item : Item.values()) if (item.initial) items.add(item);
        DEFAULT_ITEMS = Collections.unmodifiableSet(items);
    }
    public static final int MIN_WIDTH = 1, MAX_WIDTH = 8, DEFAULT_WIDTH = 2;
    public static final boolean DEFAULT_MINIMAP = false;
    public static final RailMapOptions DEFAULT = new RailMapOptions(BaseTheme.AUTO, DEFAULT_WIDTH, Collections.<String, Boolean>emptyMap());
    /**
     * 線路の設置の仕組みで作られた、ホーム・屋根・道路などのモデル名です。選んでいないモデルの初期の表示だけに使います。
     * 壁や高架が付いた線路(wallL、overpassなど)は走る線路なので含めません。
     */
    private static final Pattern STRUCTURE = Pattern.compile("platform|roof|crosswalk|sidewalk|roadlines|sectionmarker|morido|youheki|"
        + "_pier\\d|expressrailway_wall|_third_[lr]$|^(tk_)?g_tunnel|^p_[brt]\\d*_|(^|_)pf\\d*(_|$)", Pattern.CASE_INSENSITIVE);
    static final String MODEL = "model.";

    /** 選んでいるテーマ(BaseThemeの番号)です。 */
    public final int choice;
    /** 実際に使うテーマです。自動なら、この設定を読んだ時点の本体設定のテーマです。 */
    public final Tone theme;
    public final int width;
    /** ミニマップにも表示するかどうかです。 */
    public final boolean minimap;
    /** 有効にしている、ミニマップの表示項目です。 */
    public final Set<Item> items;
    /** 表示・非表示を自分で選んだモデルです。 */
    public final Map<String, Boolean> models;

    public RailMapOptions(Tone theme, int width, Map<String, Boolean> models) { this(theme.ordinal(), width, models); }
    public RailMapOptions(int choice, int width, Map<String, Boolean> models) { this(choice, width, DEFAULT_MINIMAP, models); }
    public RailMapOptions(int choice, int width, boolean minimap, Map<String, Boolean> models) { this(choice, width, minimap, DEFAULT_ITEMS, models); }
    public RailMapOptions(int choice, int width, boolean minimap, Set<Item> items, Map<String, Boolean> models) {
        this.minimap = minimap;
        EnumSet<Item> copy = EnumSet.noneOf(Item.class); copy.addAll(items); this.items = Collections.unmodifiableSet(copy);
        this.choice = choice; this.theme = Tone.shade(BaseTheme.resolve(choice)); this.width = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, width));
        this.models = Collections.unmodifiableMap(new TreeMap<String, Boolean>(models));
    }
    public static boolean looksLikeStructure(String model) { return STRUCTURE.matcher(model).find(); }
    /** 選んでいないモデルは、名前から線路かどうかを推定します。 */
    public static boolean visible(Map<String, Boolean> models, String model) {
        Boolean chosen = models.get(model);
        return chosen == null ? !looksLikeStructure(model) : chosen;
    }

    /** モデルの選択は共通のcommonから、ほかは地図ごとのprefixから読みます。 */
    static RailMapOptions read(Properties values, String common, String prefix) {
        return new RailMapOptions(shade(values.getProperty(prefix + "theme"), BaseTheme.AUTO), width(values.getProperty(prefix + "railWidth")),
            Boolean.parseBoolean(values.getProperty(prefix + "minimap", Boolean.toString(DEFAULT_MINIMAP))), items(values, prefix), models(values, common));
    }
    private static Set<Item> items(Properties values, String prefix) {
        EnumSet<Item> items = EnumSet.noneOf(Item.class);
        for (Item item : Item.values()) if (Boolean.parseBoolean(values.getProperty(prefix + item.key, Boolean.toString(item.initial)))) items.add(item);
        return items;
    }
    private static Map<String, Boolean> models(Properties values, String prefix) {
        Map<String, Boolean> models = new TreeMap<String, Boolean>();
        for (String key : values.stringPropertyNames()) if (key.startsWith(prefix + MODEL))
            models.put(key.substring(prefix.length() + MODEL.length()), Boolean.parseBoolean(values.getProperty(key)));
        return models;
    }
    private static int shade(String key, int fallback) {
        int theme = BaseTheme.parse(key, fallback);
        return theme == BaseTheme.CUSTOM ? fallback : theme;
    }
    /** 地図ごとの値だけを書きます。 */
    void write(Properties values, String prefix) {
        values.setProperty(prefix + "theme", BaseTheme.key(choice));
        values.setProperty(prefix + "railWidth", Integer.toString(width));
        values.setProperty(prefix + "minimap", Boolean.toString(minimap));
        for (Item item : Item.values()) values.setProperty(prefix + item.key, Boolean.toString(items.contains(item)));
    }
    /** 0.31.7以前の、地図の上で変えていた設定(config/xaero-rail-map.properties)を読みます。 */
    static RailMapOptions old(Properties values) {
        return new RailMapOptions(Tone.of(values.getProperty("routeBackground"), Tone.LIGHT), width(values.getProperty("width")), models(values, ""));
    }
    private static int width(String value) {
        try { return Integer.parseInt(value); } catch (NumberFormatException exception) { return DEFAULT_WIDTH; }
    }
    @Override public boolean equals(Object value) {
        if (!(value instanceof RailMapOptions)) return false;
        RailMapOptions other = (RailMapOptions) value;
        return choice == other.choice && theme == other.theme && width == other.width && minimap == other.minimap && items.equals(other.items) && models.equals(other.models);
    }
    @Override public int hashCode() { return Objects.hash(choice, theme, width, minimap, items, models); }
}
