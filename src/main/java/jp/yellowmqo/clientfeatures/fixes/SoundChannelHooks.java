package jp.yellowmqo.clientfeatures.fixes;

import java.lang.reflect.Field;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * paulscodeの音声エンジンの初期化へ差し込む処理です。SoundChannelTransformerが呼び出しを追加します。
 * 設定値(SoundSystemConfig)そのものは書き換えず、初期化時に読む値だけを補正するため、
 * Hodgepodge 2.7.193がpostInitや設定変更で64へ戻しても、次の初期化で引き上げた数を使います。
 */
public final class SoundChannelHooks {
    private static final Logger LOG = LogManager.getLogger("ClientFeatures");
    // Libraryを作ったときの設定を、そのinit()まで使います。チャンネルを作るループの条件で毎回呼ばれるためです。
    private static volatile boolean active;
    private static volatile int requested = SoundChannels.LWJGL2_LIMIT;

    private SoundChannelHooks() {}

    /** Libraryのコンストラクターで読む通常チャンネル数を補正します。この時点の設定をinit()まで使います。 */
    public static int normalChannelsForLibrary(int configured) {
        try { active = SoundChannels.active(); requested = SoundChannels.effectiveCount(); }
        catch (RuntimeException exception) { active = false; }
        return normalChannels(configured);
    }

    /** Library.init()で読むSoundSystemConfig.getNumberNormalChannels()の戻り値を補正します。 */
    public static int normalChannels(int configured) {
        return SoundChannels.resolveNormal(configured, active, requested);
    }

    /** Library.init()の終わりで、実際に作成できたチャンネル数を記録します。 */
    public static void channelsCreated(Object library) {
        int normal = size(library, "normalChannels"), streaming = size(library, "streamingChannels");
        SoundChannels.recordEngine(normal, streaming);
        LOG.info("音声チャンネル: 通常 {}、ストリーミング {}（OpenALのソース数 {}）", normal, streaming, SoundChannels.openAlSources());
    }

    // テストで呼び出しを数えます。
    static volatile int openAlChecks;

    /**
     * Library.init()の先頭(OpenALの作成後・チャンネル作成前)で呼ばれます。
     * OpenALが作成済みなら、lwjgl3ifyではOpenALのソース数を求める数まで引き上げます。JavaSoundなどOpenAL以外のライブラリでは何もしません。
     */
    public static void openAlReady(Object library) {
        openAlChecks++;
        int sources = -1;
        try {
            if (!OpenAlSources.created()) { SoundChannels.recordOpenAl(-1); return; }
            if (active && SoundChannels.lwjgl3()) {
                int streaming = paulscode.sound.SoundSystemConfig.getNumberStreamingChannels();
                int normal = Math.min(SoundChannels.LWJGL3_LIMIT, normalChannels(paulscode.sound.SoundSystemConfig.getNumberNormalChannels()));
                sources = OpenAlSources.expand(normal, streaming);
                if (sources < 0) LOG.warn("OpenALのソース数を引き上げられませんでした。既定の上限のまま使います");
            }
            if (sources < 0) sources = OpenAlSources.capacity();
        } catch (Throwable failure) {
            LOG.warn("OpenALのソース数を確認できませんでした", failure);
        }
        SoundChannels.recordOpenAl(sources);
    }

    private static int size(Object library, String name) {
        for (Class<?> type = library == null ? null : library.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name); field.setAccessible(true);
                Object value = field.get(library);
                return value instanceof List ? ((List<?>) value).size() : -1;
            } catch (NoSuchFieldException next) { continue; }
            catch (ReflectiveOperationException | RuntimeException failure) { return -1; }
        }
        return -1;
    }
}
