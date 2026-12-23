package jp.yellowmqo.clientfeatures.camera;

import java.nio.file.Path;
import java.util.Properties;

// レンズの画角は縦方向の画角で、焦点距離は35mm判の縦24mmを基準に換算します。
public final class CameraSettings {
    public double fov = 70;
    public int exposure, aspect, barMode, grid, scale = 100;
    /** trueなら画像の短い辺をsizeにし、falseなら画面に対する倍率(scale)で保存します。 */
    public boolean sized;
    public int size = 1080;
    public boolean flipped, focalLengthMode;
    public PlayerVisibility playerVisibility = PlayerVisibility.OTHERS_ONLY;
    public boolean depthOfField, burst, shutter;
    public int shutterSpeed = 8;
    static final int MAX_BLOOM_PERCENT = 1000;
    public boolean bloom;
    public int bloomStrength = 50, bloomRange = 50;
    boolean bloomActive() { return bloom && bloomStrength > 0; }
    public static final String[] SHUTTER_LABELS = {"1/8000", "1/4000", "1/2000", "1/1000", "1/500", "1/250", "1/125", "1/60", "1/30", "1/15", "1/8", "1/4", "1/2", "1", "2"};
    private static final double[] SHUTTER_SECONDS = {1.0 / 8000, 1.0 / 4000, 1.0 / 2000, 1.0 / 1000, 1.0 / 500, 1.0 / 250, 1.0 / 125, 1.0 / 60, 1.0 / 30, 1.0 / 15, 1.0 / 8, 1.0 / 4, 1.0 / 2, 1, 2};
    public double focusDistance = 10, blurStrength = 50, burstRate = 1;
    /** 連写の頻度の範囲(枚/秒)です。 */
    public static final double BURST_RATE_MIN = 1, BURST_RATE_MAX = 8;
    /** インターバル撮影です。撮影操作で開始し、もう一度の撮影操作で止めるまで、一定の間隔で撮り続けます。 */
    public boolean interval;
    public int intervalSeconds = 5;
    public static final int INTERVAL_MIN = 1, INTERVAL_MAX = 600;
    /** インターバル撮影の停止タイマーです。値は1以上で、単位はINTERVAL_STOP_UNITSの番号です。有効で値が0(空欄)なら入力の誤りとして開始しません。 */
    public boolean intervalTimer;
    public int intervalStop = 10, intervalStopUnit = 1;
    /** 停止タイマーで使う値です。無効なら0です。 */
    int intervalStopValue() { return intervalTimer ? intervalStop : 0; }
    /** 停止タイマーが有効なのに値が1未満(空欄・0)かです。この間はインターバル撮影を開始しません。 */
    boolean intervalStopInvalid() { return intervalTimer && intervalStop < 1; }
    public static final int INTERVAL_STOP_MAX = 9999;
    static final String[] INTERVAL_STOP_UNITS = {"秒", "分", "時間", "枚"};
    static final double MIN_FOCUS_DISTANCE = 0.5, MAX_FOCUS_DISTANCE = 256;
    public static final double MIN_FOV = 0.5, MAX_FOV = 180;
    /** 通常の画角の上限です。これを超える超広角(3方向から描いて合成)は、実験的機能を有効にしたときだけ使えます。 */
    public static final double STANDARD_MAX_FOV = 110;
    static final String WIDE_LENS_KEY = "camera.experimental.wideLens";
    /** 今使える画角の上限です。 */
    public static double maxFov() { return jp.yellowmqo.clientfeatures.core.UnifiedConfig.bool(WIDE_LENS_KEY, false) ? MAX_FOV : STANDARD_MAX_FOV; }
    /** 今使える焦点距離の下限です。 */
    public static double minFocalLength() { double max = maxFov(); return max >= MAX_FOV ? MIN_FOCAL_LENGTH : focalLengthFor(max); }
    /** 画角を今使える上限に収めます。 */
    public void limitFov() { if (fov > maxFov()) fov = maxFov(); }
    public static final double MIN_FOCAL_LENGTH = 0.1;
    public static final double MAX_FOCAL_LENGTH = 12 / Math.tan(Math.toRadians(MIN_FOV / 2));
    public static final String[] ASPECTS = {"画面と同じ", "16:9", "4:3", "1:1", "21:9", "1:2", "2:3", "4:5", "5:7"};
    public static final int[] SCALES = {25, 50, 75, 100, 125, 150, 200, 300, 400};
    /** 画像のサイズ指定で選べる、短い辺の大きさです。 */
    public static final int[] SIZES = {720, 1080, 1440, 2160, 4320};
    private static final double[] RATIOS = {0, 16.0 / 9, 4.0 / 3, 1, 21.0 / 9, 1.0 / 2, 2.0 / 3, 4.0 / 5, 5.0 / 7};
    // 保存済みの番号は維持し、選択欄だけを横長の比率の昇順に並べます。
    public static final int[] ASPECT_ORDER = {0, 3, 7, 2, 8, 6, 1, 5, 4};
    public static final String[] BAR_LABELS = {"なし", "16:9", "9:16"};

    public CameraSettings copy() { Properties p = new Properties(); write(p, ""); return read(p, ""); }
    public double focalLength() { return focalLengthFor(fov); }
    private static final double WIDE_FOCAL_LENGTH = 12 / Math.tan(Math.toRadians(60));

    static double focalLengthFor(double fov) {
        if (fov >= MAX_FOV) return MIN_FOCAL_LENGTH;
        double rectilinear = 12.0 / Math.tan(Math.toRadians(fov / 2));
        // 通常域の焦点距離を保ち、超広角域のスライダーは0.1mmで最大画角に達します。
        return rectilinear >= WIDE_FOCAL_LENGTH ? rectilinear
            : MIN_FOCAL_LENGTH + rectilinear * (1 - MIN_FOCAL_LENGTH / WIDE_FOCAL_LENGTH);
    }
    static double fieldOfView(double mm) {
        if (mm <= MIN_FOCAL_LENGTH) return MAX_FOV;
        double rectilinear = mm >= WIDE_FOCAL_LENGTH ? mm
            : (mm - MIN_FOCAL_LENGTH) / (1 - MIN_FOCAL_LENGTH / WIDE_FOCAL_LENGTH);
        return clamp(Math.toDegrees(2 * Math.atan(12.0 / rectilinear)), MIN_FOV, MAX_FOV);
    }
    public void focalLength(double mm) { fov = Math.min(fieldOfView(mm), maxFov()); }
    // 焦点距離に比例して変更し、超望遠でも小さい画角差でズームできるようにします。
    public void zoom(int direction) { focalLength(focalLength() * Math.pow(1.06, direction)); }
    public double gain() { return Math.pow(2, exposure / 100.0); }
    public double shutterSeconds() { return SHUTTER_SECONDS[shutterSpeed]; }
    /** 撮影間隔の表示です。60秒以上は分と秒で示します。 */
    static String intervalLabel(int seconds) {
        return seconds < 60 ? seconds + "秒" : seconds / 60 + "分" + (seconds % 60 == 0 ? "" : seconds % 60 + "秒");
    }
    public void write(Properties p, String key) {
        p.setProperty(key + "fov", Double.toString(fov)); p.setProperty(key + "exposure", "" + exposure);
        p.setProperty(key + "focalLengthMode", "" + focalLengthMode);
        p.setProperty(key + "aspect", "" + aspect); p.setProperty(key + "scale", "" + scale);
        p.setProperty(key + "sized", "" + sized); p.setProperty(key + "size", "" + size);
        p.setProperty(key + "flipped", "" + flipped); p.setProperty(key + "barMode", "" + barMode);
        p.setProperty(key + "playerVisibility", playerVisibility.name());
        p.setProperty(key + "depthOfField", "" + depthOfField); p.setProperty(key + "focusDistance", "" + focusDistance);
        p.setProperty(key + "blurStrength", "" + blurStrength); p.setProperty(key + "burst", "" + burst);
        p.setProperty(key + "burstRate", "" + burstRate);
        p.setProperty(key + "interval", "" + interval); p.setProperty(key + "intervalSeconds", "" + intervalSeconds);
        p.setProperty(key + "intervalTimer", "" + intervalTimer); p.setProperty(key + "intervalStop", "" + intervalStop); p.setProperty(key + "intervalStopUnit", "" + intervalStopUnit);
        p.setProperty(key + "grid", "" + grid);
        p.setProperty(key + "bloom", "" + bloom);
        p.setProperty(key + "bloomStrength", "" + bloomStrength);
        p.setProperty(key + "bloomRange", "" + bloomRange);
        p.setProperty(key + "shutter", "" + shutter); p.setProperty(key + "shutterSpeed", "" + shutterSpeed);
    }
    public static CameraSettings read(Properties p, String key) {
        CameraSettings s = new CameraSettings();
        try { s.fov = clamp(Double.parseDouble(p.getProperty(key + "fov", "70")), MIN_FOV, MAX_FOV); }
        catch (RuntimeException ignored) { }
        s.focalLengthMode = Boolean.parseBoolean(p.getProperty(key + "focalLengthMode", "false"));
        s.exposure = number(p, key + "exposure", 0, -400, 400);
        s.aspect = number(p, key + "aspect", 0, 0, ASPECTS.length - 1);
        s.scale = choice(p, key + "scale", SCALES, 100);
        s.sized = Boolean.parseBoolean(p.getProperty(key + "sized", "false"));
        s.size = choice(p, key + "size", SIZES, 1080);
        s.flipped = Boolean.parseBoolean(p.getProperty(key + "flipped", "false"));
        s.barMode = number(p, key + "barMode", Boolean.parseBoolean(p.getProperty(key + "blackBars", "false")) ? 1 : 0, 0, 2);
        s.playerVisibility = PlayerVisibility.read(p, key);
        s.depthOfField = Boolean.parseBoolean(p.getProperty(key + "depthOfField", "false"));
        s.burst = Boolean.parseBoolean(p.getProperty(key + "burst", "false"));
        s.focusDistance = decimal(p, key + "focusDistance", 10, MIN_FOCUS_DISTANCE, MAX_FOCUS_DISTANCE);
        s.blurStrength = decimal(p, key + "blurStrength", 50, 0, 100);
        s.burstRate = decimal(p, key + "burstRate", 1, BURST_RATE_MIN, BURST_RATE_MAX);
        // 連写とインターバル撮影は同時に使えないため、両方が有効な保存値ではインターバル撮影を優先します。
        s.interval = Boolean.parseBoolean(p.getProperty(key + "interval", "false"));
        if (s.interval) s.burst = false;
        s.intervalSeconds = number(p, key + "intervalSeconds", 5, INTERVAL_MIN, INTERVAL_MAX);
        s.intervalTimer = Boolean.parseBoolean(p.getProperty(key + "intervalTimer", "false"));
        s.intervalStop = number(p, key + "intervalStop", 10, 0, INTERVAL_STOP_MAX);
        s.intervalStopUnit = number(p, key + "intervalStopUnit", 1, 0, INTERVAL_STOP_UNITS.length - 1);
        s.grid = number(p, key + "grid", 0, 0, 8); if (s.grid == 1) s.grid = 0;
        s.shutter = Boolean.parseBoolean(p.getProperty(key + "shutter", "false"));
        int legacyBloom = number(p, key + "bloomStrength", 0, 0, 100);
        s.bloom = Boolean.parseBoolean(p.getProperty(key + "bloom", Boolean.toString(legacyBloom > 0)));
        if (legacyBloom > 0 || p.containsKey(key + "bloom")) {
            s.bloomStrength = number(p, key + "bloomStrength", s.bloomStrength, 0, MAX_BLOOM_PERCENT);
        }
        s.bloomRange = number(p, key + "bloomRange", legacyBloom > 0 ? legacyBloom : s.bloomRange, 0, MAX_BLOOM_PERCENT);
        s.shutterSpeed = number(p, key + "shutterSpeed", 8, 0, SHUTTER_LABELS.length - 1);
        return s;
    }
    private static double decimal(Properties p, String key, double fallback, double min, double max) {
        try { double value = Double.parseDouble(p.getProperty(key)); return Double.isFinite(value) ? clamp(value, min, max) : fallback; }
        catch (RuntimeException exception) { return fallback; }
    }
    static int number(Properties p, String key, int fallback, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(key)))); }
        catch (RuntimeException exception) { return fallback; }
    }
    /** 一覧にある値だけを受け付けます。 */
    static int choice(Properties p, String key, int[] choices, int fallback) {
        String value = p.getProperty(key);
        for (int choice : choices) if (Integer.toString(choice).equals(value)) return choice;
        return fallback;
    }
    static String sizeLabel(int size) { return size + "p" + (size == 2160 ? " (4K)" : size == 4320 ? " (8K)" : ""); }
    /** 画像の大きさの設定の表示です。 */
    String photoSizeLabel() { return sized ? sizeLabel(size) : scale + "%"; }
    static double clamp(double value, double min, double max) {
        return Double.isNaN(value) || Double.isInfinite(value) ? min : Math.max(min, Math.min(max, value));
    }
    public void validate() {
        if (!Double.isFinite(fov) || fov < MIN_FOV || fov > MAX_FOV || exposure < -400 || exposure > 400
            || aspect < 0 || aspect >= ASPECTS.length || barMode < 0 || barMode > 2 || grid < 0 || grid == 1 || grid > 8
            || !Double.isFinite(focusDistance) || focusDistance < MIN_FOCUS_DISTANCE || focusDistance > MAX_FOCUS_DISTANCE
            || !Double.isFinite(blurStrength) || blurStrength < 0 || blurStrength > 100
            || !Double.isFinite(burstRate) || burstRate < BURST_RATE_MIN || burstRate > BURST_RATE_MAX
            || intervalSeconds < INTERVAL_MIN || intervalSeconds > INTERVAL_MAX
            || intervalStop < 0 || intervalStop > INTERVAL_STOP_MAX || intervalStopUnit < 0 || intervalStopUnit >= INTERVAL_STOP_UNITS.length
            || bloomStrength < 0 || bloomStrength > MAX_BLOOM_PERCENT || bloomRange < 0 || bloomRange > MAX_BLOOM_PERCENT
            || playerVisibility == null || shutterSpeed < 0 || shutterSpeed >= SHUTTER_LABELS.length) throw new IllegalArgumentException("撮影設定の値が範囲外です");
        boolean validScale = false, validSize = false;
        for (int choice : SCALES) validScale |= choice == scale;
        for (int choice : SIZES) validSize |= choice == size;
        if (!validScale || !validSize) throw new IllegalArgumentException("画像の大きさが不正です");
    }
    static void validateDestination(String folder, String prefix) {
        if (folder.length() > 120 || folder.contains("\\") || folder.contains(":") || folder.startsWith("/"))
            throw new IllegalArgumentException("保存先はscreenshots内の相対フォルダー名を/で区切って指定してください");
        for (String part : folder.split("/", -1)) if (part.equals("..") || part.equals(".") || invalidName(part))
            throw new IllegalArgumentException("保存先に使用できない文字または経路が含まれています");
        if (prefix.trim().isEmpty() || prefix.length() > 40 || invalidName(prefix) || prefix.contains("/") || prefix.contains("\\"))
            throw new IllegalArgumentException("ファイル名の先頭は1-40文字で、ファイル名に使える文字を指定してください");
    }
    private static boolean invalidName(String value) {
        if (value.endsWith(".") || value.endsWith(" ")) return true;
        for (char c : value.toCharArray()) if (c < 32 || "<>:\"|?*".indexOf(c) >= 0) return true;
        String stem = value.toUpperCase(java.util.Locale.ROOT).split("\\.", 2)[0];
        return stem.matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]");
    }
    static Path directory(Path gameDirectory, CameraStorage storage) {
        storage.validate(); Path root = gameDirectory.resolve("screenshots").toAbsolutePath().normalize();
        Path result = root.resolve(storage.folder).normalize();
        if (!result.startsWith(root)) throw new IllegalArgumentException("保存先はscreenshots内を指定してください");
        return result;
    }
    public double ratio(int width, int height) {
        double ratio = aspect == 0 ? width / (double) height : RATIOS[aspect];
        return flipped ? 1 / ratio : ratio;
    }
    public double canvasRatio() { return barMode == 2 ? 9.0 / 16 : 16.0 / 9; }
    public static boolean portraitAspect(int aspect) { return RATIOS[aspect] > 0 && RATIOS[aspect] < 1; }
    public static String landscapeLabel(int aspect) {
        String label = ASPECTS[aspect]; if (!portraitAspect(aspect)) return label;
        String[] parts = label.split(":"); return parts[1] + ":" + parts[0];
    }
    public boolean portrait() { return flipped != portraitAspect(aspect); }
    public String aspectLabel() {
        String label = ASPECTS[aspect];
        if (!flipped || aspect == 0) return label;
        String[] parts = label.split(":"); return parts[1] + ":" + parts[0];
    }
    public int[] crop(int width, int height) {
        int w = width, h = height; double ratio = ratio(width, height);
        if (width / (double) height > ratio) w = Math.min(width, Math.max(1, (int) Math.round(height * ratio)));
        else h = Math.min(height, Math.max(1, (int) Math.round(width / ratio)));
        return new int[] {(width - w) / 2, (height - h) / 2, w, h};
    }
}

