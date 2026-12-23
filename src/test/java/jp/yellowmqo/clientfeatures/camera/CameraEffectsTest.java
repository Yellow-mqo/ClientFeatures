package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraEffectsTest {
    @Test public void oldSettingsDisableNewEffectsAndNewPresetsRoundTrip() {
        CameraSettings old = CameraSettings.read(new Properties(), "camera.current.");
        assertFalse(old.bloom); assertEquals(50, old.bloomStrength); assertFalse(old.depthOfField); assertFalse(old.burst); assertEquals(10, old.focusDistance, 0); assertEquals(1, old.burstRate, 0);
        CameraProfiles profiles = new CameraProfiles();
        profiles.current.depthOfField = true; profiles.current.focusDistance = 24.5; profiles.current.blurStrength = 82;
        profiles.current.burst = true; profiles.current.burstRate = 2.4; profiles.current.bloom = true; profiles.current.bloomStrength = 61; profiles.current.bloomRange = 82;
        int preset = profiles.create("遠景の連写", profiles.current);
        CameraProfiles loaded = CameraProfiles.read(profiles.properties()); loaded.apply(0); assertFalse(loaded.current.depthOfField);
        loaded.apply(preset); assertTrue(loaded.current.bloom); assertEquals(61, loaded.current.bloomStrength); assertEquals(82, loaded.current.bloomRange); assertTrue(loaded.current.depthOfField); assertTrue(loaded.current.burst);
        assertEquals(24.5, loaded.current.focusDistance, 0); assertEquals(82, loaded.current.blurStrength, 0); assertEquals(2.4, loaded.current.burstRate, 0);
        loaded.validate();
    }
    @Test public void malformedAndOutOfRangeEffectsCannotBreakRenderingOrSchedule() {
        Properties values = new Properties(); values.setProperty("focusDistance", "NaN"); values.setProperty("blurStrength", "Infinity"); values.setProperty("burstRate", "broken");
        CameraSettings settings = CameraSettings.read(values, ""); settings.validate();
        assertEquals(10, settings.focusDistance, 0); assertEquals(50, settings.blurStrength, 0); assertEquals(1, settings.burstRate, 0);
        values.setProperty("focusDistance", "-5"); values.setProperty("blurStrength", "150"); values.setProperty("burstRate", "0");
        settings = CameraSettings.read(values, ""); settings.validate();
        assertEquals(0.5, settings.focusDistance, 0); assertEquals(100, settings.blurStrength, 0); assertEquals(CameraSettings.BURST_RATE_MIN, settings.burstRate, 0);
        settings.burstRate = Double.NaN;
        try { settings.validate(); fail(); } catch (IllegalArgumentException expected) { }
    }
    // 撮れるのは描画のフレームごとでも、次の予定を前回の予定から数えるため、1秒あたりの枚数は設定どおりになります。
    @Test public void burstKeepsTheSetRateAcrossFrameTiming() {
        for (double rate : new double[] {8, 5, 3}) {
            CameraBurst burst = new CameraBurst(); long start = 1_000_000_000L, frame = 28_000_000L;
            burst.start(start, rate, 28);
            // 押した直後のフレームで1枚目を撮ります。
            burst.captured(start + frame, rate);
            int shots = 1;
            for (long now = start + 2 * frame; now < start + frame + 10_000_000_000L; now += frame)
                if (burst.ready(now, false)) { burst.captured(now, rate); shots++; }
            assertEquals("rate " + rate, rate * 10, shots, 1);
        }
    }
    @Test public void burstWaitsForBothIntervalAndWriterWithoutAccumulatingMissedShots() {
        CameraBurst burst = new CameraBurst(); long start = 5_000_000_000L;
        burst.start(start, 2, 28); assertTrue(burst.running()); assertFalse(burst.ready(start + 499_999_999L, false));
        assertTrue(burst.ready(start + 500_000_000L, false)); assertFalse(burst.ready(start + 10_000_000_000L, true));
        long finished = start + 10_000_000_000L; assertTrue(burst.ready(finished, false)); burst.captured(finished, 2);
        assertFalse(burst.ready(finished, false)); assertTrue(burst.ready(finished + 500_000_000L, false));
        burst.stop(); assertFalse(burst.ready(Long.MAX_VALUE, false));
        assertEquals(1_000_000_000L, CameraBurst.interval(0.1)); assertEquals(200_000_000L, CameraBurst.interval(5));
    }
    @Test public void burstUsesMonotonicDifferencesEvenAcrossTimerOverflow() {
        CameraBurst burst = new CameraBurst(); long now = Long.MAX_VALUE - 100;
        burst.start(now, 1, 28); assertFalse(burst.ready(now, false)); assertTrue(burst.ready(now + 1_000_000_000L, false));
    }
    @Test public void burstOnlyFollowsTheKeyOrMouseButtonThatStartedIt() {
        CameraBurst burst = new CameraBurst(); burst.start(0, 2, 28);
        assertTrue(burst.held(key -> key == 28, button -> false));
        assertFalse(burst.held(key -> key == 156, button -> true));
        burst.start(0, 2, 156); assertTrue(burst.held(key -> key == 156, button -> false));
        burst.start(0, 2, -100); assertTrue(burst.held(key -> false, button -> button == 0));
        assertFalse(burst.held(key -> true, button -> button == 1));
        burst.stop(); assertFalse(burst.held(key -> true, button -> true)); assertFalse(burst.ready(Long.MAX_VALUE, false));
    }
    @Test public void longAndWrappedNoticesRemainReadableWithABoundedDuration() {
        assertEquals(6_000_000_000L, CameraNotice.duration("保存しました", 1));
        String warning = "推奨上限を超えています。保存に時間と一時ディスク領域が必要です。「確認して撮影」または同じ撮影操作をもう一度行うと続行します。";
        assertTrue(CameraNotice.duration(warning, 4) > 10_000_000_000L);
        assertTrue(CameraNotice.duration(warning, 8) > CameraNotice.duration(warning, 4));
        assertEquals(30_000_000_000L, CameraNotice.duration(new String(new char[10000]), 100));
    }
    @Test public void shaderAndDepthCapturesUseTheWholeFrameAndRespectHardwareLimits() {
        CameraSettings settings = new CameraSettings(); assertFalse(CameraShaders.wholeFrame(false, settings)); assertTrue(CameraShaders.wholeFrame(true, settings));
        settings.depthOfField = true; assertTrue(CameraShaders.wholeFrame(false, settings)); settings.blurStrength = 0;
        assertFalse(CameraShaders.wholeFrame(false, settings));
        settings.bloom = true; settings.bloomStrength = 1; assertTrue(CameraShaders.wholeFrame(false, settings));
        // 丸みを加えるレンズの処理は、超広角を有効にしたときだけ使います。
        CameraWideLensConfig.use(false); assertFalse(CameraLens.wide(80.1));
        CameraWideLensConfig.use(true); assertFalse(CameraLens.wide(80)); assertTrue(CameraLens.wide(80.1));
        CameraShaders.validateSize(8192, 4096, 8192);
        try { CameraShaders.validateSize(8193, 4096, 8192); fail(); } catch (IllegalArgumentException expected) { }
    }
    // 「連写・移動」の10行と4つのまとまりの表題がスクロールなしで収まる下端です(88 + 10 * 20 + 4 * 12 + 余白)。
    private static final int TALL = 88 + 260;
    @Test public void allSixTabsUseTheSharedControlsAndKeepEffectsInsideThePanel() {
        CameraControls controls = new CameraControls(); CameraSettings settings = new CameraSettings();
        for (int tab = 0; tab < 6; tab++) {
            controls.action(new GuiButton(300 + tab, 0, 0, ""));
            List<GuiButton> buttons = new ArrayList<GuiButton>(); controls.build(buttons, settings, new CameraNavigation(), 200, 88, 208, TALL, () -> {});
            for (GuiButton button : buttons) {
                assertTrue(button instanceof CameraButton || button instanceof CameraSlider);
                // 「レンズ・表示」は表題を含めて224まで、「構図・保存」は232までに収め、ほかのタブもパネルの下端(TALL)までに収めます。
                assertTrue(button.yPosition + button.height <= (tab == 0 ? 224 : tab == 1 ? 232 : TALL));
            }
            if (tab == 2) {
                GuiButton toggle = button(buttons, 120); assertFalse(settings.depthOfField); assertTrue(toggle.mousePressed(null, 205, toggle.yPosition + 2));
                GuiButton autofocus = button(buttons, CameraControls.AUTOFOCUS);
                assertEquals(toggle.yPosition, autofocus.yPosition);
                assertTrue(toggle.xPosition + toggle.width <= autofocus.xPosition);
                assertTrue(settings.depthOfField); controls.action(button(buttons, 2121)); assertEquals(10.5, settings.focusDistance, 0);
                int last = 0;
                for (int id : new int[] {120, 121, 122, 127, 128, 134, 131, 130}) {
                    int top = button(buttons, id).yPosition;
                    assertTrue(top > last);
                    last = top;
                }
                GuiButton bloom = button(buttons, 134);
                // まとまりの間には、表題の行の分だけ広く空けます。
                assertEquals(CameraControls.HEADING, bloom.yPosition - button(buttons, 128).yPosition - (button(buttons, 131).yPosition - bloom.yPosition));
                assertTrue(bloom.mousePressed(null, bloom.xPosition + 2, bloom.yPosition + 2));
                controls.action(button(buttons, 2130)); assertEquals(51, settings.bloomStrength);
                controls.action(button(buttons, 2131)); assertEquals(51, settings.bloomRange);
                assertTrue(settings.bloom);
            }
            if (tab == 3) {
                assertTrue(button(buttons, 123).mousePressed(null, 205, button(buttons, 123).yPosition + 2)); assertTrue(settings.burst);
                // 連写とインターバル撮影は、片方を有効にするともう片方が無効になります。
                int last = 0;
                for (int id : new int[] {123, 124, 137, 138, 140, 139, 117, 118, 129, 136}) { int top = button(buttons, id).yPosition; assertTrue(top > last); last = top; }
                GuiButton interval = button(buttons, 137);
                assertTrue(interval.mousePressed(null, interval.xPosition + 2, interval.yPosition + 2));
                assertTrue(settings.interval); assertFalse(settings.burst);
                assertTrue(button(buttons, 123).mousePressed(null, 205, button(buttons, 123).yPosition + 2));
                assertTrue(settings.burst); assertFalse(settings.interval);
                controls.action(button(buttons, 2138)); assertEquals(6, settings.intervalSeconds);
                // 停止タイマーは切り替えが無効の間、入力欄と単位のプルダウンを操作できません。
                GuiButton unit = button(buttons, 139);
                assertEquals(200 + 208, unit.xPosition + unit.width);
                assertFalse(settings.intervalTimer); assertFalse(unit.enabled);
                controls.mouseClicked(202, unit.yPosition + 5, 0); assertFalse(controls.typing());
                GuiButton timer = button(buttons, 140);
                assertTrue(timer.mousePressed(null, timer.xPosition + 2, timer.yPosition + 2)); assertTrue(settings.intervalTimer);
                assertEquals(10, settings.intervalStop);
                buttons.clear(); controls.build(buttons, settings, new CameraNavigation(), 200, 88, 208, TALL, () -> {});
                // 有効にすると、入力欄は右の単位のプルダウンと同じ段で、数字だけを受け付けます。
                unit = button(buttons, 139); assertTrue(unit.enabled);
                assertFalse(controls.keyTyped('1', 2));
                controls.mouseClicked(202, unit.yPosition + 5, 0); assertTrue(controls.typing());
                controls.keyTyped('1', 2); controls.keyTyped('a', 30); controls.keyTyped('5', 6);
                // 既定の10の後ろに入力され、数字以外は無視します。
                assertEquals(1015, settings.intervalStop);
                assertTrue(controls.keyTyped('\r', org.lwjgl.input.Keyboard.KEY_RETURN)); assertFalse(controls.typing());
            }
        }
        assertTrue(controls.presetsPage());
    }
    @Test public void autofocusUsesAxialDepthAndRejectsTheSky() {
        double near = 0.05, far = 512;
        float a = (float) (-(far + near) / (far - near)), b = (float) (-2 * far * near / (far - near));
        float rawDepth = (float) ((b / 18 - a + 1) * 0.5);
        assertEquals(18, CameraFocus.perspectiveDistance(rawDepth, a, b), 0.001);
        assertEquals(0.5, CameraFocus.perspectiveDistance(0, a, b), 0);
        assertEquals(256, CameraFocus.perspectiveDistance(Math.nextDown(1F), a, b), 0);
        assertTrue(Double.isNaN(CameraFocus.perspectiveDistance(1, a, b)));
        assertTrue(Double.isNaN(CameraFocus.perspectiveDistance(Float.NaN, a, b)));
        assertEquals(320, CameraFocus.pixelIndex(0.5, 640));
        assertEquals(639, CameraFocus.pixelIndex(1, 640));
    }
    @Test public void legacyBloomMigratesAndShortPanelsCanReachBothSliders() {
        Properties values = new Properties();
        values.setProperty("bloomStrength", "0");
        CameraSettings disabled = CameraSettings.read(values, "");
        assertFalse(disabled.bloom);
        assertTrue(disabled.bloomStrength > 0);
        values.setProperty("bloomStrength", "66");
        CameraSettings settings = CameraSettings.read(values, "");
        assertTrue(settings.bloom);
        assertEquals(66, settings.bloomStrength);
        assertEquals(66, settings.bloomRange);
        settings.bloom = false;
        assertFalse(settings.copy().bloom);
        assertEquals(66, settings.copy().bloomStrength);

        CameraControls controls = new CameraControls();
        controls.action(new GuiButton(302, 0, 0, ""));
        List<GuiButton> buttons = new ArrayList<>();
        for (int scroll = 0; scroll <= 4; scroll++) {
            buttons.clear();
            controls.build(buttons, settings, new CameraNavigation(), 0, 88, 208, 190, () -> {});
            for (GuiButton button : buttons) assertTrue(button.yPosition + button.height <= 190);
            if (scroll < 4) assertTrue(controls.scrollEffects(button(buttons, 133).id));
        }
        controls.action(button(buttons, 2131));
        assertEquals(67, settings.bloomRange);
        assertEquals(66, settings.bloomStrength);
    }
    @Test public void extendedBloomSlidersSaveAndReloadAtTheirMaximum() {
        CameraProfiles profiles = new CameraProfiles();
        CameraSettings settings = profiles.current;
        settings.bloom = true;
        CameraControls controls = new CameraControls();
        controls.action(new GuiButton(302, 0, 0, ""));
        List<GuiButton> buttons = new ArrayList<>();
        controls.build(buttons, settings, new CameraNavigation(), 0, 88, 208, TALL, () -> {});
        for (int id : new int[] {130, 131}) {
            GuiButton slider = button(buttons, id);
            int right = slider.xPosition + slider.width - 1;
            assertTrue(slider.mousePressed(null, right, slider.yPosition));
            slider.mouseReleased(right, slider.yPosition);
            controls.action(button(buttons, id + 2000));
        }
        int preset = profiles.create("ブルーム最大", settings);
        profiles.validate();
        CameraProfiles loaded = CameraProfiles.read(profiles.properties());
        assertEquals(1000, loaded.current.bloomStrength);
        assertEquals(1000, loaded.current.bloomRange);
        loaded.apply(0);
        assertFalse(loaded.current.bloom);
        assertEquals(50, loaded.current.bloomStrength);
        assertEquals(50, loaded.current.bloomRange);
        loaded.apply(preset);
        assertTrue(loaded.current.bloom);
        assertEquals(1000, loaded.current.bloomStrength);
        assertEquals(1000, loaded.current.bloomRange);
    }
    private static GuiButton button(List<GuiButton> buttons, int id) { for (GuiButton button : buttons) if (button.id == id) return button; throw new AssertionError(id); }
}
