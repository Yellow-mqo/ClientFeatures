package jp.yellowmqo.clientfeatures.fixes;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenALで同時に鳴らせる音の数(ソース数)を読み取り、lwjgl3ify(LWJGL 3)では引き上げます。
 * LWJGL 2とLWJGL 3のどちらでも読み込めるよう、LWJGLの呼び出しはすべてリフレクションで行います。
 */
public final class OpenAlSources {
    static final int ALC_ATTRIBUTES_SIZE = 0x1002, ALC_ALL_ATTRIBUTES = 0x1003;
    static final int ALC_MONO_SOURCES = 0x1010, ALC_STEREO_SOURCES = 0x1011;

    private OpenAlSources() {}

    /**
     * 現在の属性一覧を保ったまま、モノラル・ステレオのソース数だけを差し替えた一覧を返します。
     * 一覧は「属性, 値」の組の並びで、0で終わります。
     */
    public static int[] withSources(int[] current, int mono, int stereo) {
        List<Integer> result = new ArrayList<Integer>();
        for (int i = 0; current != null && i + 1 < current.length && current[i] != 0; i += 2) {
            if (current[i] == ALC_MONO_SOURCES || current[i] == ALC_STEREO_SOURCES) continue;
            result.add(current[i]); result.add(current[i + 1]);
        }
        result.add(ALC_MONO_SOURCES); result.add(mono);
        result.add(ALC_STEREO_SOURCES); result.add(stereo);
        result.add(0);
        int[] array = new int[result.size()];
        for (int i = 0; i < array.length; i++) array[i] = result.get(i);
        return array;
    }

    /** 作成済みのOpenALの装置が使えるソース数(モノラルとステレオの合計)です。取得できなければ-1を返します。 */
    /** OpenALが作成済みかどうかです。LWJGL 2はorg.lwjgl.openal.AL、lwjgl3ifyはorg.lwjglx.openal.ALで確かめます。 */
    public static boolean created() {
        try {
            Class<?> al = Class.forName(SoundChannels.lwjgl3() ? "org.lwjglx.openal.AL" : "org.lwjgl.openal.AL");
            return Boolean.TRUE.equals(al.getMethod("isCreated").invoke(null));
        } catch (Throwable failure) { return false; }
    }
    public static int capacity() {
        try {
            if (SoundChannels.lwjgl3()) return capacity(lwjgl3Device());
            // LWJGL 2: AL.getDevice()のALCdeviceをそのまま渡します。
            Class<?> al = Class.forName("org.lwjgl.openal.AL");
            Object device = al.getMethod("getDevice").invoke(null);
            if (device == null) return -1;
            // LWJGL 2のALC10は、値を直接バッファーへ書き込む形だけを持ちます。
            Class<?> alc = Class.forName("org.lwjgl.openal.ALC10");
            Method get = alc.getMethod("alcGetInteger", Class.forName("org.lwjgl.openal.ALCdevice"), int.class, IntBuffer.class);
            IntBuffer value = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
            get.invoke(null, device, ALC_MONO_SOURCES, value);
            int mono = value.get(0);
            get.invoke(null, device, ALC_STEREO_SOURCES, value);
            return mono + value.get(0);
        } catch (Throwable failure) { return -1; }
    }

    /** LWJGL 3の装置のソース数です。取得できなければ-1を返します。 */
    public static int capacity(long device) {
        try {
            Method get = Class.forName("org.lwjgl.openal.ALC10").getMethod("alcGetInteger", long.class, int.class);
            return ((Integer) get.invoke(null, device, ALC_MONO_SOURCES)) + ((Integer) get.invoke(null, device, ALC_STEREO_SOURCES));
        } catch (Throwable failure) { return -1; }
    }

    /** lwjgl3ifyが作成した装置で、ソース数を引き上げます。結果のソース数を返し、変更できなければ-1を返します。 */
    public static int expand(int mono, int stereo) {
        try { return expand(lwjgl3Device(), mono, stereo); }
        catch (Throwable failure) { return -1; }
    }

    /**
     * LWJGL 3の装置で、現在の属性(周波数・HRTFなど)を保ったままソース数だけを指定して装置を設定し直します。
     * 現在の数で足りる場合は何もしません。設定し直しにはOpenAL Softの拡張ALC_SOFT_HRTFのalcResetDeviceSOFTを使います。
     */
    public static int expand(long device, int mono, int stereo) throws ReflectiveOperationException {
        if (device == 0) return -1;
        Class<?> alc = Class.forName("org.lwjgl.openal.ALC10");
        Method get = alc.getMethod("alcGetInteger", long.class, int.class);
        int currentMono = (Integer) get.invoke(null, device, ALC_MONO_SOURCES);
        int currentStereo = (Integer) get.invoke(null, device, ALC_STEREO_SOURCES);
        if (mono <= currentMono && stereo <= currentStereo) return currentMono + currentStereo;
        Method extension = alc.getMethod("alcIsExtensionPresent", long.class, CharSequence.class);
        if (!(Boolean) extension.invoke(null, device, "ALC_SOFT_HRTF")) return -1;
        int size = (Integer) get.invoke(null, device, ALC_ATTRIBUTES_SIZE);
        int[] attributes = new int[Math.max(1, size)];
        if (size > 0) alc.getMethod("alcGetIntegerv", long.class, int.class, int[].class).invoke(null, device, ALC_ALL_ATTRIBUTES, attributes);
        int[] requested = withSources(attributes, Math.max(mono, currentMono), Math.max(stereo, currentStereo));
        Method reset = Class.forName("org.lwjgl.openal.SOFTHRTF").getMethod("alcResetDeviceSOFT", long.class, int[].class);
        if (!(Boolean) reset.invoke(null, device, requested)) return -1;
        return capacity(device);
    }

    private static long lwjgl3Device() throws ReflectiveOperationException {
        Object device = Class.forName("org.lwjglx.openal.AL").getMethod("getDevice").invoke(null);
        if (device == null) return 0;
        return device.getClass().getField("device").getLong(device);
    }
}
