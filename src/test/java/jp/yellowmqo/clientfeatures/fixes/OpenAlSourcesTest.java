package jp.yellowmqo.clientfeatures.fixes;

import org.junit.Test;
import static org.junit.Assert.*;

// 装置を設定し直すときの属性一覧は、周波数・HRTFなどの現在の値を残し、ソース数だけを差し替えます。
public class OpenAlSourcesTest {
    private static final int FREQUENCY = 0x1007, HRTF = 0x1992, SENDS = 0x20003;

    @Test public void replacesOnlyTheSourceCountsAndKeepsTheTerminator() {
        int[] current = {FREQUENCY, 48000, OpenAlSources.ALC_MONO_SOURCES, 255, HRTF, 0,
            OpenAlSources.ALC_STEREO_SOURCES, 1, SENDS, 4, 0, 0, 0};
        assertArrayEquals(new int[] {FREQUENCY, 48000, HRTF, 0, SENDS, 4,
            OpenAlSources.ALC_MONO_SOURCES, 1024, OpenAlSources.ALC_STEREO_SOURCES, 32, 0},
            OpenAlSources.withSources(current, 1024, 32));
    }

    @Test public void buildsAListWhenTheDeviceReportsNoAttributes() {
        int[] expected = {OpenAlSources.ALC_MONO_SOURCES, 300, OpenAlSources.ALC_STEREO_SOURCES, 8, 0};
        assertArrayEquals(expected, OpenAlSources.withSources(null, 300, 8));
        assertArrayEquals(expected, OpenAlSources.withSources(new int[] {0}, 300, 8));
        // 終端のない半端な一覧でも、組になっている部分だけを使います。
        assertArrayEquals(new int[] {FREQUENCY, 44100, OpenAlSources.ALC_MONO_SOURCES, 300, OpenAlSources.ALC_STEREO_SOURCES, 8, 0},
            OpenAlSources.withSources(new int[] {FREQUENCY, 44100, HRTF}, 300, 8));
    }

    @Test public void cannotReadTheDeviceOutsideTheGame() {
        // OpenALを作成していない状態では、ソース数を取得できないことを-1で返します。
        assertEquals(-1, OpenAlSources.capacity());
        assertEquals(-1, OpenAlSources.expand(256, 8));
    }
}
