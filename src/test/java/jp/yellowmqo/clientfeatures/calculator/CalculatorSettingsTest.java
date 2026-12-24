package jp.yellowmqo.clientfeatures.calculator;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.chat.ChatLayout;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** 計算機の設定の既定値と、Chat Layoutに保存していた以前の設定の引き継ぎを確かめます。 */
public class CalculatorSettingsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private File load(String content) throws Exception {
        File file = temporary.newFile();
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        UnifiedConfig.initialize(file); ChatLayout.load(); CalculatorSettings.load();
        return file;
    }
    @Test public void defaultsAreDisabledAndFollowTheMainTheme() throws Exception {
        load("");
        assertFalse(CalculatorSettings.enabled); assertTrue(CalculatorSettings.numpad);
        assertEquals(CalculatorSettings.AUTO, CalculatorSettings.theme); assertEquals(CalculatorSettings.DARK, CalculatorSettings.shown());
        assertArrayEquals(CalculatorSettings.DEFAULT_OPERATOR_COLORS, CalculatorSettings.operatorColors);
        assertArrayEquals(CalculatorSettings.DEFAULT_EQUALS_COLORS, CalculatorSettings.equalsColors);
        // スライダーは明るい順に並べます。
        assertArrayEquals(new int[] {CalculatorSettings.LIGHT, CalculatorSettings.GRAY, CalculatorSettings.DARK, CalculatorSettings.MIDNIGHT}, CalculatorSettings.THEME_ORDER);
    }
    @Test public void oldChatLayoutValuesMoveToUtilities() throws Exception {
        File file = load("chatlayout.enabled=true\nchatlayout.heads=true\nchatlayout.calculator=true\nchatlayout.calculatorNumpad=false\n"
            + "chatlayout.calculatorLeft=120\nchatlayout.calculatorUp=-30\nchatlayout.calculatorTheme=midnight\n"
            + "chatlayout.calculatorOperatorColor=0x111111\nchatlayout.calculatorEqualsColor=0x222222\n"
            + "chatlayout.calculatorLightOperatorColor=0x333333\nchatlayout.calculatorMidnightEqualsColor=0x444444\n");
        // 2回目の起動でも同じ値になり、以前のキーは残りません。
        for (int start = 0; start < 2; start++) {
            assertTrue(CalculatorSettings.enabled); assertTrue(CalculatorSettings.active()); assertFalse(CalculatorSettings.numpad);
            assertEquals(120, CalculatorSettings.left); assertEquals(-30, CalculatorSettings.up);
            assertEquals(CalculatorSettings.MIDNIGHT, CalculatorSettings.theme);
            assertEquals(0x111111, CalculatorSettings.operatorColors[CalculatorSettings.DARK]); assertEquals(0x222222, CalculatorSettings.equalsColors[CalculatorSettings.DARK]);
            assertEquals(0x333333, CalculatorSettings.operatorColors[CalculatorSettings.LIGHT]); assertEquals(0x444444, CalculatorSettings.equalsColors[CalculatorSettings.MIDNIGHT]);
            assertTrue(ChatLayout.enabled); assertTrue(ChatLayout.heads);
            assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains("chatlayout.calculator"));
            UnifiedConfig.initialize(file); ChatLayout.load(); CalculatorSettings.load();
        }
    }
    @Test public void calculatorHiddenByTheOldMasterToggleStaysHidden() throws Exception {
        load("chatlayout.enabled=false\nchatlayout.calculator=true\nchatlayout.calculatorLeft=50\n");
        assertFalse(CalculatorSettings.enabled); assertEquals(50, CalculatorSettings.left);
    }
    @Test public void newValuesWinOverLeftoverOldValues() throws Exception {
        load("chatlayout.enabled=false\nchatlayout.calculator=false\nchatlayout.calculatorLeft=50\n"
            + "utilities.calculator.enabled=true\nutilities.calculator.left=70\n");
        assertTrue(CalculatorSettings.enabled); assertEquals(70, CalculatorSettings.left);
    }
}
