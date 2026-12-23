package jp.yellowmqo.clientfeatures.fixes;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.capes.CapeSettings;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

/** Minecraft本体の修正をまとめ、全体と個別の有効状態を分けて保存します。 */
public final class MinecraftFixes {
    public static final String TITLE = "Minecraft Fixes", SKIN_TITLE = "Skin Fetching",
        SESSION_TITLE = "Session Recovery", RETRY_TITLE = "Authentication Retry", CAPES_TITLE = "Cape Fix", CAPE_SWAY_TITLE = "揺れ",
        SOUND_TITLE = "Sound Channels", CROSSHAIR_TITLE = "Centered Crosshair";
    private MinecraftFixes() {}
    public static boolean enabled() { return UnifiedConfig.bool("minecraftfixes.enabled", true); }
    public static boolean skinEnabled() { return UnifiedConfig.bool("minecraftfixes.skinFetching", true); }
    public static boolean skinActive() { return enabled() && skinEnabled(); }
    public static boolean sessionEnabled() { return UnifiedConfig.bool("minecraftfixes.sessionRecovery", true); }
    public static boolean retryEnabled() { return UnifiedConfig.bool("minecraftfixes.authenticationRetry", true); }
    public static boolean capesEnabled() { return UnifiedConfig.bool("minecraftfixes.capeFix", true); }
    public static boolean sessionActive() { return enabled() && sessionEnabled(); }
    public static boolean retryActive() { return enabled() && retryEnabled(); }
    public static boolean capesActive() { return enabled() && capesEnabled(); }
    public static void setEnabled(boolean value) { save(value, skinEnabled(), sessionEnabled(), retryEnabled(), capesEnabled()); }
    public static void setSkinEnabled(boolean value) { save(enabled(), value, sessionEnabled(), retryEnabled(), capesEnabled()); }
    public static void setLoginEnabled(boolean session, boolean retry) { save(enabled(), skinEnabled(), session, retry, capesEnabled()); }
    public static void setCapesEnabled(boolean value) { save(enabled(), skinEnabled(), sessionEnabled(), retryEnabled(), value); }
    public static void setCapeSettings(CapeSettings cape) {
        save(enabled(), skinEnabled(), sessionEnabled(), retryEnabled(), capesEnabled(), cape, SoundChannels.enabled(), CenteredCrosshair.enabled());
    }
    public static void setSoundChannels(boolean enabled) {
        save(enabled(), skinEnabled(), sessionEnabled(), retryEnabled(), capesEnabled(), CapeSettings.current(), enabled, CenteredCrosshair.enabled());
    }
    public static void setCenteredCrosshair(boolean enabled) {
        save(enabled(), skinEnabled(), sessionEnabled(), retryEnabled(), capesEnabled(), CapeSettings.current(), SoundChannels.enabled(), enabled);
    }
    /** 詳細設定の各タブの値をまとめて保存します。 */
    public static void setIndividual(boolean skin, boolean session, boolean retry, boolean capes, CapeSettings cape) {
        setIndividual(skin, session, retry, capes, cape, SoundChannels.enabled());
    }
    public static void setIndividual(boolean skin, boolean session, boolean retry, boolean capes, CapeSettings cape,
            boolean sound) {
        setIndividual(skin, session, retry, capes, cape, sound, CenteredCrosshair.enabled());
    }
    public static void setIndividual(boolean skin, boolean session, boolean retry, boolean capes, CapeSettings cape,
            boolean sound, boolean crosshair) {
        save(enabled(), skin, session, retry, capes, cape, sound, crosshair);
    }
    private static void save(boolean enabled, boolean skin, boolean session, boolean retry, boolean capes) {
        save(enabled, skin, session, retry, capes, CapeSettings.current(), SoundChannels.enabled(), CenteredCrosshair.enabled());
    }
    private static void save(boolean enabled, boolean skin, boolean session, boolean retry, boolean capes, CapeSettings cape,
            boolean sound, boolean crosshair) {
        Properties values = new Properties();
        values.setProperty("minecraftfixes.enabled", Boolean.toString(enabled));
        values.setProperty("minecraftfixes.skinFetching", Boolean.toString(skin));
        values.setProperty("minecraftfixes.sessionRecovery", Boolean.toString(session));
        values.setProperty("minecraftfixes.authenticationRetry", Boolean.toString(retry));
        values.setProperty("minecraftfixes.capeFix", Boolean.toString(capes));
        cape.write(values);
        SoundChannels.write(values, sound);
        CenteredCrosshair.write(values, crosshair);
        UnifiedConfig.save("minecraftfixes", values);
    }
}
