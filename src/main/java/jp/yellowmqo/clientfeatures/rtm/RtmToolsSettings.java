package jp.yellowmqo.clientfeatures.rtm;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.lwjgl.input.Keyboard;

public final class RtmToolsSettings {
    public static final String TITLE = "RTM Tools";
    public static final String WHEEL_TITLE = "Notch Wheel";
    public static final String GUI_TITLE = "GUI Fixes";
    public static final String SECTION = "rtmtools";
    private static final String LEGACY_WHEEL_KEY = SECTION + ".masterControllerWheelKey";
    private static final String WHEEL_MODE = SECTION + ".masterControllerWheelMode";
    public static boolean enabled, creativeInventory, masterControllerWheel;
    public static boolean thirdPersonCab, inventoryAlignment, customButtonPages, offsetHandles;
    /** オフセット画面の初回の案内(ボタンの強調)を表示済みならtrueです。 */
    public static boolean offsetHandlesGuideShown;
    /** オフセット画面の「視点を原点に」が有効ならtrueです。モデルを動かし終えるたびに、回り込む中心を原点へ移します。 */
    public static boolean offsetHandlesFollowOrigin;
    public static boolean masterControllerWheelAutoOnMount;
    public static WheelMode masterControllerWheelMode = WheelMode.TOGGLE;

    public enum WheelMode {
        HOLD_NOTCH("長押し", "操作キーを押している間だけマスコンを操作できます"),
        TOGGLE("切り替え", "操作キーを押すたびにホイールの操作先が切り替わります"),
        HOLD_HOTBAR("長押しでホットバー", "操作キーを押している間だけホットバーを操作できます");

        final String label, help;

        WheelMode(String label, String help) {
            this.label = label;
            this.help = help;
        }

        WheelMode next() {
            WheelMode[] modes = values();
            return modes[(ordinal() + 1) % modes.length];
        }

        boolean usesNotch(boolean bound, boolean held, boolean toggled) {
            if (!bound) return false;
            if (this == TOGGLE) return toggled;
            return this == HOLD_NOTCH ? held : !held;
        }
    }

    private RtmToolsSettings() {}
    public static WheelMode defaultWheelMode() { return WheelMode.TOGGLE; }
    public static void load() {
        enabled = UnifiedConfig.bool(SECTION + ".enabled", false);
        creativeInventory = UnifiedConfig.bool(SECTION + ".creativeInventory", false);
        thirdPersonCab = UnifiedConfig.bool(SECTION + ".thirdPersonCab", false);
        inventoryAlignment = UnifiedConfig.bool(SECTION + ".inventoryAlignment", false);
        customButtonPages = UnifiedConfig.bool(SECTION + ".customButtonPages", false);
        offsetHandles = UnifiedConfig.bool(SECTION + ".offsetHandles", false);
        offsetHandlesGuideShown = UnifiedConfig.bool(SECTION + ".offsetHandlesGuideShown", false);
        offsetHandlesFollowOrigin = UnifiedConfig.bool(SECTION + ".offsetHandlesFollowOrigin", false);
        masterControllerWheel = UnifiedConfig.bool(SECTION + ".masterControllerWheel", false);
        masterControllerWheelAutoOnMount = UnifiedConfig.bool(SECTION + ".masterControllerWheelAutoOnMount", false);
        masterControllerWheelMode = loadWheelMode();
        save();
    }
    public static void setEnabled(boolean value) { enabled = value; save(); }
    private static WheelMode loadWheelMode() {
        Properties properties = UnifiedConfig.snapshot();
        String mode = properties.getProperty(WHEEL_MODE, "");
        try { return WheelMode.valueOf(mode); }
        catch (IllegalArgumentException ignored) {
            // 旧設定の切り替えの有無を引き継ぎ、どちらの設定もなければ初期値の「切り替え」にします。
            String legacy = properties.getProperty(SECTION + ".masterControllerWheelToggle");
            if (legacy == null) return defaultWheelMode();
            return Boolean.parseBoolean(legacy) ? WheelMode.TOGGLE : WheelMode.HOLD_NOTCH;
        }
    }

    static int legacyWheelKey() {
        return UnifiedConfig.integer(LEGACY_WHEEL_KEY, Keyboard.KEY_LMENU, 2, Keyboard.KEYBOARD_SIZE - 1);
    }
    public static void save() {
        Properties properties = new Properties();
        properties.setProperty(SECTION + ".enabled", Boolean.toString(enabled));
        properties.setProperty(SECTION + ".creativeInventory", Boolean.toString(creativeInventory));
        properties.setProperty(SECTION + ".thirdPersonCab", Boolean.toString(thirdPersonCab));
        properties.setProperty(SECTION + ".inventoryAlignment", Boolean.toString(inventoryAlignment));
        properties.setProperty(SECTION + ".customButtonPages", Boolean.toString(customButtonPages));
        properties.setProperty(SECTION + ".offsetHandles", Boolean.toString(offsetHandles));
        properties.setProperty(SECTION + ".offsetHandlesGuideShown", Boolean.toString(offsetHandlesGuideShown));
        properties.setProperty(SECTION + ".offsetHandlesFollowOrigin", Boolean.toString(offsetHandlesFollowOrigin));
        properties.setProperty(SECTION + ".masterControllerWheel", Boolean.toString(masterControllerWheel));
        properties.setProperty(SECTION + ".masterControllerWheelAutoOnMount", Boolean.toString(masterControllerWheelAutoOnMount));
        properties.setProperty(WHEEL_MODE, masterControllerWheelMode.name());
        // 旧キーはMinecraft側で保存されるまでの初期値として使います。
        String legacyKey = UnifiedConfig.snapshot().getProperty(LEGACY_WHEEL_KEY);
        if (legacyKey != null) properties.setProperty(LEGACY_WHEEL_KEY, legacyKey);
        UnifiedConfig.save(SECTION, properties);
    }
}
