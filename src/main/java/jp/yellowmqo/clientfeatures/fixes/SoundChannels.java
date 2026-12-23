package jp.yellowmqo.clientfeatures.fixes;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

/**
 * 音声の同時再生数(paulscodeの通常チャンネル数)を引き上げる設定と、音声エンジンの状態を扱います。
 * 他のMOD(KaizPatchX・Hodgepodgeなど)が設定した数より下げず、大きい方を使います。
 */
public final class SoundChannels {
    public static final String ENABLED_KEY = "minecraftfixes.soundChannels";
    /** LWJGL 2同梱のOpenALは約256音、lwjgl3ify(LWJGL 3)ではOpenALの上限も引き上げて1024音まで使えます。 */
    public static final int LWJGL2_LIMIT = 256, LWJGL3_LIMIT = 1024;
    public static final boolean DEFAULT_ENABLED = false;
    private static final String LWJGL3IFY_AL = "org.lwjglx.openal.AL";
    private static Boolean lwjgl3;
    // 音声エンジンの初期化ごとに記録します。-1は未取得です。
    private static volatile int createdNormal = -1, createdStreaming = -1, openAlSources = -1;

    private SoundChannels() {}

    public static boolean enabled() { return UnifiedConfig.bool(ENABLED_KEY, DEFAULT_ENABLED); }
    public static boolean active() { return MinecraftFixes.enabled() && enabled(); }
    /** 有効なときに求める数です。数は選ばず、検出した環境の上限(LWJGL 2は256、LWJGL 3は1024)に固定します。 */
    public static int effectiveCount() { return limit(); }

    public static void write(Properties values, boolean enabled) {
        values.setProperty(ENABLED_KEY, Boolean.toString(enabled));
    }

    /** lwjgl3ifyでLWJGL 3を使っているかどうかです。 */
    public static synchronized boolean lwjgl3() {
        if (lwjgl3 == null) {
            boolean found;
            try { Class.forName(LWJGL3IFY_AL, false, SoundChannels.class.getClassLoader()); found = true; }
            catch (Throwable missing) { found = false; }
            lwjgl3 = found;
        }
        return lwjgl3;
    }
    public static int limit() { return lwjgl3() ? LWJGL3_LIMIT : LWJGL2_LIMIT; }
    public static String environment() { return lwjgl3() ? "LWJGL 3 (lwjgl3ify)" : "LWJGL 2"; }

    /** 他のMODが設定した通常チャンネル数(configured)と、この機能で求める数の大きい方を返します。 */
    public static int resolveNormal(int configured, boolean active, int requested) {
        return active ? Math.max(configured, requested) : configured;
    }

    static void recordEngine(int normal, int streaming) { createdNormal = normal; createdStreaming = streaming; }
    static void recordOpenAl(int sources) { openAlSources = sources; }
    public static int createdNormal() { return createdNormal; }
    public static int createdStreaming() { return createdStreaming; }
    public static int openAlSources() { return openAlSources; }

    /** 設定を変えたとき、読み込み済みの音声エンジンを作り直して反映します。Hodgepodgeの「Reload Sounds」と同じ処理です。 */
    public static void reloadSoundSystem() {
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getMinecraft();
            if (minecraft == null || minecraft.getSoundHandler() == null || minecraft.getResourceManager() == null) return;
            minecraft.getSoundHandler().onResourceManagerReload(minecraft.getResourceManager());
        } catch (RuntimeException exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures").warn("音声エンジンを再読み込みできませんでした", exception);
        }
    }
}
