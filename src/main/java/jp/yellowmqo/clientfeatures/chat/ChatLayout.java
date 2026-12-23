package jp.yellowmqo.clientfeatures.chat;

import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

/** チャット欄の見た目と位置の設定です。RTM Toolsから独立し、RTM未導入でも使えます。 */
public final class ChatLayout {
    public static final String TITLE = "Chat Layout";
    public static final String SECTION = "chatlayout";
    public static final String HEADS_TITLE = "Player Heads", SHIFT_TITLE = "Chat Shift";
    public static final boolean DEFAULT_HEADS = false, DEFAULT_SHIFT = false, DEFAULT_DRIVER_ONLY = false;
    public static final int DEFAULT_LOG_OFFSET = 80, DEFAULT_INPUT_OFFSET = 0;
    public static boolean enabled, heads = DEFAULT_HEADS, shift = DEFAULT_SHIFT, driverOnly = DEFAULT_DRIVER_ONLY;
    public static int offsetUp = DEFAULT_LOG_OFFSET, inputOffsetUp = DEFAULT_INPUT_OFFSET;

    /** 移動量の上限です。 */
    public static final int MAX_OFFSET = 1000;
    /** 実際のチャットで調整している間の、ログと入力欄の移動量です。調整していなければnullです。設定の値は変えません。 */
    private static int[] preview;

    private ChatLayout() {}

    public static void preview(int log, int input) { preview = new int[] {log, input}; }
    public static void endPreview() { preview = null; }
    /** 調整中は、有効・無効や適用条件によらず移動した位置に描きます。 */
    static boolean previewing() { return preview != null; }
    static int logOffset() { int[] values = preview; return values == null ? offsetUp : values[0]; }
    static int inputOffset() { int[] values = preview; return values == null ? inputOffsetUp : values[1]; }

    public static void load() {
        Properties properties = UnifiedConfig.snapshot();
        if (!UnifiedConfig.hasSection(SECTION)) migrate(properties);
        else {
            enabled = UnifiedConfig.bool(SECTION + ".enabled", false);
            heads = UnifiedConfig.bool(SECTION + ".heads", DEFAULT_HEADS);
            shift = UnifiedConfig.bool(SECTION + ".shift", DEFAULT_SHIFT);
            driverOnly = UnifiedConfig.bool(SECTION + ".driverOnly", DEFAULT_DRIVER_ONLY);
            offsetUp = UnifiedConfig.integer(SECTION + ".offsetUp", DEFAULT_LOG_OFFSET, 0, MAX_OFFSET);
            inputOffsetUp = UnifiedConfig.integer(SECTION + ".inputOffsetUp", DEFAULT_INPUT_OFFSET, 0, MAX_OFFSET);
        }
        save();
    }

    /** RTM ToolsのChat Shiftの設定を引き継ぎます。以前の設定がなければ既定値で始めます。 */
    static void migrate(Properties properties) {
        String old = RtmToolsSettings.SECTION + ".";
        boolean known = properties.getProperty(old + "chatShift") != null || properties.getProperty(old + "offsetUp") != null;
        if (!known) {
            enabled = false; heads = DEFAULT_HEADS; shift = DEFAULT_SHIFT; driverOnly = DEFAULT_DRIVER_ONLY;
            offsetUp = DEFAULT_LOG_OFFSET; inputOffsetUp = DEFAULT_INPUT_OFFSET;
            return;
        }
        boolean rtm = Boolean.parseBoolean(properties.getProperty(old + "enabled", "false"));
        boolean oldShift = Boolean.parseBoolean(properties.getProperty(old + "chatShift", "true"));
        boolean oldHeads = Boolean.parseBoolean(properties.getProperty(old + "chatHeads", "false"));
        // 以前は「RTM Toolsの有効化」と「Chat Shift」の両方が必要だったため、その組み合わせを引き継ぎます。
        enabled = rtm && (oldShift || oldHeads);
        shift = oldShift;
        heads = oldHeads;
        driverOnly = Boolean.parseBoolean(properties.getProperty(old + "driverOnly", "false"));
        offsetUp = integer(properties.getProperty(old + "offsetUp"), DEFAULT_LOG_OFFSET);
        inputOffsetUp = integer(properties.getProperty(old + "inputOffsetUp"), DEFAULT_INPUT_OFFSET);
    }

    private static int integer(String value, int fallback) {
        try { return Math.max(0, Math.min(1000, Integer.parseInt(value.trim()))); }
        catch (RuntimeException exception) { return fallback; }
    }

    public static void setEnabled(boolean value) { enabled = value; save(); }

    public static void save() {
        Properties properties = new Properties();
        properties.setProperty(SECTION + ".enabled", Boolean.toString(enabled));
        properties.setProperty(SECTION + ".heads", Boolean.toString(heads));
        properties.setProperty(SECTION + ".shift", Boolean.toString(shift));
        properties.setProperty(SECTION + ".driverOnly", Boolean.toString(driverOnly));
        properties.setProperty(SECTION + ".offsetUp", Integer.toString(offsetUp));
        properties.setProperty(SECTION + ".inputOffsetUp", Integer.toString(inputOffsetUp));
        UnifiedConfig.save(SECTION, properties);
    }
}
