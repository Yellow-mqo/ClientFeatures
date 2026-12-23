package jp.yellowmqo.clientfeatures.capes;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

/** マントの揺れの設定です。値は作るときに範囲へ収めるため、使う側で確認する必要はありません。 */
public final class CapeSettings {
    public static final String SWAY_KEY = "minecraftfixes.capeSway", SEGMENTS_KEY = "minecraftfixes.capeSegments",
        GRAVITY_KEY = "minecraftfixes.capeGravityPercent", WIND_KEY = "minecraftfixes.capeWindPercent";
    public static final int MIN_SEGMENTS = 2, MAX_SEGMENTS = 16, MIN_GRAVITY = 20, MAX_GRAVITY = 200, MIN_WIND = 0, MAX_WIND = 100;
    public static final boolean DEFAULT_SWAY = true;
    public static final int DEFAULT_SEGMENTS = 16, DEFAULT_GRAVITY = 100, DEFAULT_WIND = 0;
    private static final CapeSettings DEFAULTS = new CapeSettings(DEFAULT_SWAY, DEFAULT_SEGMENTS, DEFAULT_GRAVITY, DEFAULT_WIND);

    /** 設定の版と、その版で読んだ結果の組です。1つの参照で差し替え、版と結果が食い違わないようにします。 */
    private static final class Cached {
        final int revision;
        final CapeSettings settings;
        Cached(int revision, CapeSettings settings) { this.revision = revision; this.settings = settings; }
    }
    private static volatile Cached cached;

    public final boolean sway;
    /** 縦の分割数です。重力と風は%です。 */
    public final int segments, gravity, wind;

    public CapeSettings(boolean sway, int segments, int gravity, int wind) {
        this.sway = sway;
        this.segments = clamp(segments, MIN_SEGMENTS, MAX_SEGMENTS);
        this.gravity = clamp(gravity, MIN_GRAVITY, MAX_GRAVITY);
        this.wind = clamp(wind, MIN_WIND, MAX_WIND);
    }
    public static CapeSettings defaults() { return DEFAULTS; }

    /** 今の設定です。毎フレーム呼ばれるため、設定が変わるまで読み取った結果を使い回します。 */
    public static CapeSettings current() {
        Cached last = cached;
        // 読む前の版を覚えます。読む間に設定が変わった場合は、次の呼び出しで読み直します。
        int revision = UnifiedConfig.revision();
        if (last != null && last.revision == revision) return last.settings;
        CapeSettings settings = read(UnifiedConfig.snapshot());
        cached = new Cached(revision, settings);
        return settings;
    }
    static CapeSettings read(Properties values) {
        String sway = values.getProperty(SWAY_KEY);
        return new CapeSettings(sway == null ? DEFAULT_SWAY : Boolean.parseBoolean(sway.trim()), number(values, SEGMENTS_KEY, DEFAULT_SEGMENTS),
            number(values, GRAVITY_KEY, DEFAULT_GRAVITY), number(values, WIND_KEY, DEFAULT_WIND));
    }
    public void write(Properties values) {
        values.setProperty(SWAY_KEY, Boolean.toString(sway));
        values.setProperty(SEGMENTS_KEY, Integer.toString(segments));
        values.setProperty(GRAVITY_KEY, Integer.toString(gravity));
        values.setProperty(WIND_KEY, Integer.toString(wind));
    }

    private static int number(Properties values, String key, int fallback) {
        String value = values.getProperty(key);
        if (value == null) return fallback;
        try { return Integer.parseInt(value.trim()); }
        catch (NumberFormatException exception) { return fallback; }
    }
    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    @Override public boolean equals(Object other) {
        if (!(other instanceof CapeSettings)) return false;
        CapeSettings that = (CapeSettings) other;
        return sway == that.sway && segments == that.segments && gravity == that.gravity && wind == that.wind;
    }
    @Override public int hashCode() { return ((segments * 31 + gravity) * 31 + wind) * 2 + (sway ? 1 : 0); }
    @Override public String toString() { return "sway=" + sway + ", segments=" + segments + ", gravity=" + gravity + "%, wind=" + wind + "%"; }
}
