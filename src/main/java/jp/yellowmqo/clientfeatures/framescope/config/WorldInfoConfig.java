package jp.yellowmqo.clientfeatures.framescope.config;

import java.time.DateTimeException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jp.yellowmqo.clientfeatures.core.Appearance;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.util.MathHelper;

public final class WorldInfoConfig {
    public enum Line {
        MEMORY(0), CLOCK(1), WORLD_TIME(2), COORDINATES(3), ROTATION(4), DIRECTION(5),
        TPS(6), MSPT(6), SPEED(7), HORIZONTAL_SPEED(7), PING(8);

        private final int oldIndex;
        Line(int oldIndex) { this.oldIndex = oldIndex; }
        public String key() { return name().toLowerCase(Locale.ROOT); }
    }
    public enum SpeedUnit {
        METERS_PER_SECOND("m/s", 20), KILOMETERS_PER_HOUR("km/h", 72), BLOCKS_PER_TICK("blocks/tick", 1);
        public final String label;
        public final int factor;
        SpeedUnit(String label, int factor) { this.label = label; this.factor = factor; }
    }
    public enum Tone { NORMAL, WARNING, DANGER }

    public static final int DEFAULT_BACKGROUND = 0x99000000;
    public static final int DEFAULT_LINE_GAP = 2, DEFAULT_HORIZONTAL_PADDING = 2, MAX_SPACING = 16;
    public static final String DEFAULT_CLOCK_PATTERN = "HH:mm:ss";
    public static final String DEFAULT_COORDINATE_PATTERN = "X: {x} / Y: {y} / Z: {z}";
    public static final int MAX_PATTERN_LENGTH = 64;
    private static final Pattern COORDINATE_TOKEN = Pattern.compile("\\{([xyz])(?::([1-6]))?\\}");
    private static final DateTimeFormatter DEFAULT_CLOCK = DateTimeFormatter.ofPattern(DEFAULT_CLOCK_PATTERN, Locale.ROOT);
    private static final ZonedDateTime CLOCK_PATTERN_EXAMPLE = ZonedDateTime.parse("2026-09-30T23:59:59.999+09:00");
    private static final int[] DEFAULT_TONES = Appearance.defaults().memory();
    private static final String PREFIX = "minif3.";
    private static final int ALL_LINES = (1 << Line.values().length) - 1;
    // 初期設定: メモリ・座標・Pingの3行だけを表示し、Mini F3全体は無効にします。
    public static final int DEFAULT_LINES = (1 << Line.MEMORY.ordinal()) | (1 << Line.COORDINATES.ordinal()) | (1 << Line.PING.ordinal());
    public static final boolean DEFAULT_MINI_ENABLED = false;
    private static WorldInfoConfig current = new WorldInfoConfig();
    public static boolean miniEnabled = DEFAULT_MINI_ENABLED;
    public boolean enabled, textShadow = true, background = true;
    public int scale = 100, x = 9800, y = 8000, backgroundColor = DEFAULT_BACKGROUND;
    public int lineGap = DEFAULT_LINE_GAP, horizontalPadding = DEFAULT_HORIZONTAL_PADDING;
    public SpeedUnit speedUnit = SpeedUnit.METERS_PER_SECOND;
    public String clockPattern = DEFAULT_CLOCK_PATTERN;
    public String coordinatePattern = DEFAULT_COORDINATE_PATTERN;
    private String checkedCoordinatePattern = DEFAULT_COORDINATE_PATTERN;
    private String effectiveCoordinatePattern = DEFAULT_COORDINATE_PATTERN;
    private String parsedClockPattern = DEFAULT_CLOCK_PATTERN;
    private DateTimeFormatter clockFormatter = DEFAULT_CLOCK;
    private int lines = DEFAULT_LINES;
    private final int[] colors = new int[Line.values().length];
    private final int[] numberColors = DEFAULT_TONES.clone();

    public WorldInfoConfig() {
        Arrays.fill(colors, 0xFFFFFF);
    }
    public static WorldInfoConfig current() { return current; }
    public WorldInfoConfig copy() {
        WorldInfoConfig copy = new WorldInfoConfig();
        copy.enabled = enabled;
        copy.textShadow = textShadow;
        copy.background = background;
        copy.scale = scale;
        copy.x = x;
        copy.y = y;
        copy.backgroundColor = backgroundColor;
        copy.lineGap = lineGap;
        copy.horizontalPadding = horizontalPadding;
        copy.speedUnit = speedUnit;
        copy.clockPattern = clockPattern;
        copy.coordinatePattern = coordinatePattern;
        copy.lines = lines;
        System.arraycopy(colors, 0, copy.colors, 0, colors.length);
        System.arraycopy(numberColors, 0, copy.numberColors, 0, numberColors.length);
        return copy;
    }
    public boolean visible(Line line) { return (lines & (1 << line.ordinal())) != 0; }
    public void setVisible(Line line, boolean visible) {
        int bit = 1 << line.ordinal();
        lines = visible ? lines | bit : lines & ~bit;
    }
    public int color(Line line) { return colors[line.ordinal()]; }
    public void setColor(Line line, int rgb) { colors[line.ordinal()] = rgb & 0xFFFFFF; }
    public static int defaultNumberColor(Tone tone) { return DEFAULT_TONES[tone.ordinal()]; }
    public int numberColor(Tone tone) { return numberColors[tone.ordinal()]; }
    public void setNumberColor(Tone tone, int rgb) { numberColors[tone.ordinal()] = rgb & 0xFFFFFF; }
    private static String toneKey(Tone tone) {
        return tone.name().toLowerCase(Locale.ROOT);
    }

    public static boolean validClockPattern(String pattern) {
        if (pattern.trim().isEmpty() || pattern.length() > MAX_PATTERN_LENGTH
                || pattern.chars().anyMatch(Character::isISOControl)) return false;
        try {
            return !DateTimeFormatter.ofPattern(pattern, Locale.ROOT).format(CLOCK_PATTERN_EXAMPLE).trim().isEmpty();
        } catch (IllegalArgumentException | DateTimeException ignored) { return false; }
    }
    public String formatClock(ZonedDateTime time) {
        if (!parsedClockPattern.equals(clockPattern)) {
            clockFormatter = validClockPattern(clockPattern) ? DateTimeFormatter.ofPattern(clockPattern, Locale.ROOT) : DEFAULT_CLOCK;
            parsedClockPattern = clockPattern;
        }
        try { return clockFormatter.format(time); }
        catch (DateTimeException ignored) { return DEFAULT_CLOCK.format(time); }
    }

    public static boolean validCoordinatePattern(String pattern) {
        if (pattern.length() > MAX_PATTERN_LENGTH || pattern.chars().anyMatch(Character::isISOControl)) return false;
        Matcher tokens = COORDINATE_TOKEN.matcher(pattern);
        if (!tokens.find()) return false;
        String text = tokens.replaceAll("");
        return text.indexOf('{') < 0 && text.indexOf('}') < 0;
    }

    public String formatCoordinates(double x, double y, double z) {
        if (!checkedCoordinatePattern.equals(coordinatePattern)) {
            effectiveCoordinatePattern = validCoordinatePattern(coordinatePattern) ? coordinatePattern : DEFAULT_COORDINATE_PATTERN;
            checkedCoordinatePattern = coordinatePattern;
        }
        Matcher tokens = COORDINATE_TOKEN.matcher(effectiveCoordinatePattern);
        StringBuilder formatted = new StringBuilder();
        int end = 0;
        while (tokens.find()) {
            formatted.append(effectiveCoordinatePattern, end, tokens.start());
            char axis = effectiveCoordinatePattern.charAt(tokens.start(1));
            double coordinate = axis == 'x' ? x : axis == 'y' ? y : z;
            if (tokens.start(2) < 0) formatted.append(MathHelper.floor_double(coordinate));
            else formatted.append(String.format(Locale.ROOT, "%." + tokens.group(2) + "f", coordinate));
            end = tokens.end();
        }
        return formatted.append(effectiveCoordinatePattern, end, effectiveCoordinatePattern.length()).toString();
    }

    public static void load() {
        WorldInfoConfig settings = new WorldInfoConfig();
        Properties values = UnifiedConfig.snapshot();
        miniEnabled = UnifiedConfig.bool(PREFIX + "enabled", DEFAULT_MINI_ENABLED);
        settings.enabled = UnifiedConfig.bool(PREFIX + "worldInfo", false);
        settings.textShadow = UnifiedConfig.bool(PREFIX + "shadow", true);
        settings.background = UnifiedConfig.bool(PREFIX + "background", true);
        settings.backgroundColor = color(values, "backgroundColor", DEFAULT_BACKGROUND);
        settings.lineGap = UnifiedConfig.integer(PREFIX + "lineGap", DEFAULT_LINE_GAP, 0, MAX_SPACING);
        settings.horizontalPadding = UnifiedConfig.integer(PREFIX + "horizontalPadding", DEFAULT_HORIZONTAL_PADDING, 0, MAX_SPACING);
        settings.scale = UnifiedConfig.integer(PREFIX + "scale", 100, 50, 200);
        settings.x = UnifiedConfig.integer(PREFIX + "x", 9800, 0, 10000);
        settings.y = UnifiedConfig.integer(PREFIX + "y", 8000, 0, 10000);
        // 旧設定で同じ行にあった値は、分割した両方の行に表示状態を引き継ぎます。
        if (values.getProperty(PREFIX + "lines") != null) {
            int oldMask = UnifiedConfig.integer(PREFIX + "lines", 0x1FF, 0, 0x1FF);
            for (Line line : Line.values()) settings.setVisible(line, (oldMask & (1 << line.oldIndex)) != 0);
        }
        settings.lines = UnifiedConfig.integer(PREFIX + "displayLines", settings.lines, 0, ALL_LINES);
        try { settings.speedUnit = SpeedUnit.valueOf(values.getProperty(PREFIX + "speedUnit", "")); }
        catch (IllegalArgumentException ignored) {}
        String clockPattern = values.getProperty(PREFIX + "clockPattern", DEFAULT_CLOCK_PATTERN);
        if (validClockPattern(clockPattern)) settings.clockPattern = clockPattern;
        String coordinatePattern = values.getProperty(PREFIX + "coordinatePattern", DEFAULT_COORDINATE_PATTERN);
        if (validCoordinatePattern(coordinatePattern)) settings.coordinatePattern = coordinatePattern;
        for (Line line : Line.values()) {
            String oldKey = line == Line.TPS || line == Line.MSPT ? "ticks" : line == Line.HORIZONTAL_SPEED ? "speed" : line.key();
            settings.setColor(line, color(values, "color." + line.key(), color(values, "color." + oldKey, 0xFFFFFF)));
        }
        for (Tone tone : Tone.values()) {
            String suffix = toneKey(tone);
            int legacy = color(values, "numberColor.memory." + suffix, defaultNumberColor(tone));
            settings.setNumberColor(tone, color(values, "numberColor." + suffix, legacy));
        }
        current = settings;
    }
    private static int color(Properties values, String key, int fallback) {
        try { return Integer.parseUnsignedInt(values.getProperty(PREFIX + key, ""), 16); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    public static void setMiniEnabled(boolean enabled) {
        save(current, enabled);
        miniEnabled = enabled;
    }
    public void apply() {
        save(this, miniEnabled);
        current = copy();
    }
    private static void save(WorldInfoConfig settings, boolean enabled) {
        Properties values = new Properties();
        values.setProperty(PREFIX + "enabled", Boolean.toString(enabled));
        values.setProperty(PREFIX + "worldInfo", Boolean.toString(settings.enabled));
        values.setProperty(PREFIX + "shadow", Boolean.toString(settings.textShadow));
        values.setProperty(PREFIX + "background", Boolean.toString(settings.background));
        values.setProperty(PREFIX + "backgroundColor", Integer.toHexString(settings.backgroundColor));
        values.setProperty(PREFIX + "lineGap", Integer.toString(settings.lineGap));
        values.setProperty(PREFIX + "horizontalPadding", Integer.toString(settings.horizontalPadding));
        values.setProperty(PREFIX + "scale", Integer.toString(settings.scale));
        values.setProperty(PREFIX + "x", Integer.toString(settings.x));
        values.setProperty(PREFIX + "y", Integer.toString(settings.y));
        values.setProperty(PREFIX + "displayLines", Integer.toString(settings.lines));
        values.setProperty(PREFIX + "speedUnit", settings.speedUnit.name());
        values.setProperty(PREFIX + "clockPattern", settings.clockPattern);
        values.setProperty(PREFIX + "coordinatePattern", settings.coordinatePattern);
        for (Line line : Line.values()) values.setProperty(PREFIX + "color." + line.key(), Integer.toHexString(settings.color(line)));
        for (Tone tone : Tone.values())
            values.setProperty(PREFIX + "numberColor." + toneKey(tone), Integer.toHexString(settings.numberColor(tone)));
        UnifiedConfig.save("minif3", values);
    }
}
