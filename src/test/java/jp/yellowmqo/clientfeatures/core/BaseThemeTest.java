package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.calculator.CalculatorSettings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** 本体設定のテーマと、それに合わせる「自動」、DawnCanvasの以前の色の引き継ぎを確かめます。 */
public class BaseThemeTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File load(String text) throws Exception {
        File file = temporary.newFile();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        Theme.initialize(file);
        return file;
    }

    @Test public void automaticThemesFollowTheMainThemeAndChosenOnesDoNot() throws Exception {
        load("dawncanvas.enabled=true\n");
        CalculatorSettings.load();
        assertEquals(BaseTheme.DARK, BaseTheme.current());
        assertEquals(RailMapOptions.Tone.DARK, RailMap.options(RailMap.Target.XAERO).theme);
        for (int theme = BaseTheme.LIGHT; theme <= BaseTheme.MIDNIGHT; theme++) {
            BaseTheme.save(theme);
            assertEquals(theme, BaseTheme.current());
            assertEquals(CalculatorSettings.THEME_ORDER[theme], CalculatorSettings.shown());
            assertEquals(RailMapOptions.Tone.values()[theme], RailMap.options(RailMap.Target.XAERO).theme);
            assertEquals(BaseTheme.AUTO, RailMap.options(RailMap.Target.XAERO).choice);
            assertArrayEquals(Theme.shade(theme), Theme.active().colors());
            assertEquals(Theme.shadeMemory(theme)[1], memory(0xE6E84A));
        }
        RailMap.setOptions(RailMapOptions.DEFAULT, new RailMapOptions(RailMapOptions.Tone.GRAY, 2, RailMapOptions.DEFAULT.models));
        assertEquals(RailMapOptions.Tone.GRAY, RailMap.options(RailMap.Target.XAERO).theme);
        BaseTheme.save(BaseTheme.LIGHT);
        assertEquals(RailMapOptions.Tone.GRAY, RailMap.options(RailMap.Target.XAERO).theme);
    }
    private static int memory(int original) {
        Theme.fontColor("Memory Used / Total", 0);
        try { return Theme.memoryColor(original); } finally { Theme.fontColor("", 0); }
    }

    @Test public void unknownNamesFallBackAndLabelsShowTheActualTheme() throws Exception {
        load("general.theme=custom\nxaerotools.railMap.theme=custom\n");
        assertEquals(BaseTheme.DARK, BaseTheme.current());
        assertEquals(BaseTheme.AUTO, RailMap.options(RailMap.Target.XAERO).choice);
        assertEquals("自動 (グレー)", BaseTheme.label(BaseTheme.AUTO, BaseTheme.GRAY));
        assertEquals("ライト", BaseTheme.label(BaseTheme.LIGHT, BaseTheme.GRAY));
        for (int theme = BaseTheme.AUTO; theme <= BaseTheme.CUSTOM; theme++) assertEquals(theme, BaseTheme.parse(BaseTheme.key(theme), 99));
    }

    @Test public void savedThemesOfOlderVersionsAreKept() throws Exception {
        load("utilities.calculator.theme=gray\nxaerotools.railMap.theme=light\n");
        CalculatorSettings.load();
        assertEquals(CalculatorSettings.GRAY, CalculatorSettings.shown());
        assertEquals(RailMapOptions.Tone.LIGHT, RailMap.options(RailMap.Target.XAERO).theme);
    }

    @Test public void oldStartupColorsBecomeLightOrCustom() throws Exception {
        assertStartup(BaseTheme.AUTO, "");
        assertStartup(BaseTheme.AUTO, "dawncanvas.enabled=true\ndawncanvas.rtmLoading=true\n");
        String standard = "dawncanvas.enabled=true\ndawncanvas.background=0xFFFFFF\ndawncanvas.font=0x000000\ndawncanvas.barBackground=0xFFFFFF\n"
            + "dawncanvas.barBorder=0xC0C0C0\ndawncanvas.bar=0xCB3D35\ndawncanvas.memory.0=0x78CB34\ndawncanvas.memory.1=0xE6E84A\ndawncanvas.memory.2=0xE42F2F\n";
        assertStartup(BaseTheme.LIGHT, standard);
        assertStartup(BaseTheme.CUSTOM, standard.replace("0xC0C0C0", "0xC0C0C1"));
        assertStartup(BaseTheme.CUSTOM, standard.replace("0xE6E84A", "0x112233"));
        assertStartup(BaseTheme.CUSTOM, standard + "dawncanvas.barLower=0x123456\n");
        assertStartup(BaseTheme.CUSTOM, standard + "dawncanvas.rtm.barUpper=0x123456\n");
        assertStartup(BaseTheme.MIDNIGHT, standard + "dawncanvas.theme=midnight\n");
    }
    private void assertStartup(int expected, String text) throws Exception {
        File file = load(text);
        assertEquals(text, expected, Theme.snapshot().theme);
        // 引き継いだ結果は、保存して読み直しても変わりません。
        Theme.setEnabled(true); Theme.initialize(file);
        assertEquals(text, expected, Theme.snapshot().theme);
    }

    @Test public void customColorsAreKeptWhileAnotherThemeIsChosen() throws Exception {
        File file = load("");
        int[] colors = {0x111111, 0x222222, 0x333333, 0x444444, 0x555555};
        Theme.save(true, colors, Appearance.defaults(), true, 0x666666, 0x777777, new int[] {0x888888, 0x999999}, BaseTheme.GRAY);
        Theme.initialize(file);
        assertArrayEquals(colors, Theme.snapshot().colors());
        assertArrayEquals(Theme.shade(BaseTheme.GRAY), Theme.active().colors());
        int bar = Theme.shade(BaseTheme.GRAY)[4];
        assertArrayEquals(new int[] {bar, bar, bar}, Theme.activeBars()); assertArrayEquals(new int[] {bar, bar}, Theme.activeRtmBars());
        assertEquals(Theme.shade(BaseTheme.GRAY)[0], Theme.resolveColor("background", 0)); assertEquals(Theme.shade(BaseTheme.GRAY)[1], Theme.fontColor(0));
        assertTrue(Theme.darkShade());
        Theme.save(true, colors, Appearance.defaults(), true, 0x666666, 0x777777, new int[] {0x888888, 0x999999}, BaseTheme.CUSTOM);
        assertArrayEquals(new int[] {0x555555, 0x666666, 0x777777}, Theme.activeBars()); assertArrayEquals(new int[] {0x888888, 0x999999}, Theme.activeRtmBars());
        assertFalse(Theme.darkShade());
    }

    /** ライトはForge標準と同じ色で、どのテーマでも文字を読める明るさの差があります。 */
    @Test public void everyShadeKeepsTextReadable() {
        assertArrayEquals(Theme.defaults(), Theme.shade(BaseTheme.LIGHT));
        assertArrayEquals(Appearance.defaults().memory(), Theme.shadeMemory(BaseTheme.LIGHT));
        for (int theme = BaseTheme.LIGHT; theme <= BaseTheme.MIDNIGHT; theme++) {
            int[] colors = Theme.shade(theme);
            assertTrue(contrast(colors[1], colors[0]) >= 7); assertTrue(contrast(colors[1], colors[2]) >= 7);
            assertTrue(contrast(colors[1], colors[4]) >= 3.9);
            for (int memory : Theme.shadeMemory(theme)) assertTrue(theme + " " + Integer.toHexString(memory), contrast(colors[1], memory) >= 3.9);
        }
    }
    private static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }
    private static double luminance(int color) {
        double sum = 0;
        double[] weights = {0.0722, 0.7152, 0.2126};
        for (int i = 0; i < 3; i++) {
            double value = (color >> i * 8 & 255) / 255.0;
            sum += weights[i] * (value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4));
        }
        return sum;
    }
}
