package jp.yellowmqo.clientfeatures.calculator;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class CalculatorTest {
    private static double value(String text) throws Exception { return Expression.evaluate(text, true, 0); }
    private static void invalid(String text) {
        try { value(text); fail(text); } catch (Exception expected) { assertTrue(expected instanceof Expression.Invalid); }
    }

    @Test public void evaluatesArithmeticWithPrecedence() throws Exception {
        assertEquals(14, value("2+3×4"), 0);
        assertEquals(20, value("(2+3)×4"), 0);
        assertEquals(2.5, value("5÷2"), 0);
        assertEquals(-4, value("−2^2"), 0);
        assertEquals(512, value("2^3^2"), 0);
        assertEquals(1, value("7 mod 3"), 0);
        assertEquals(120, value("5!"), 0);
        // 掛け算の記号を省いた式と、閉じ忘れた括弧も計算します。
        assertEquals(6, value("2(3"), 0);
        assertEquals(2 * Math.PI, value("2π"), 1e-12);
        assertEquals(3, value("√(9"), 0);
        assertEquals(1500, value("1.5E3"), 0);
    }

    @Test public void usesDegreesOrRadiansAndCleansTrigonometry() throws Exception {
        assertEquals(0.5, value("sin(30)"), 0);
        assertEquals(0, value("cos(90)"), 0);
        assertEquals(1, value("tan(45)"), 0);
        assertEquals(30, value("asin(0.5)"), 1e-9);
        assertEquals(1, Expression.evaluate("sin(π÷2)", false, 0), 0);
        assertEquals(2, value("log(100)"), 0);
        assertEquals(1, value("ln(e)"), 0);
        assertEquals(3, value("abs(−3)"), 0);
    }

    @Test public void rejectsInvalidExpressions() {
        invalid("1÷0");
        invalid("2+");
        invalid("√(−1)");
        invalid("(−1)!");
        invalid("1)");
    }

    @Test public void formatsWithoutNoiseAndSwitchesToScientificForExtremes() {
        assertEquals("0.3", Expression.format(0.1 + 0.2));
        assertEquals("42", Expression.format(42));
        assertEquals("-1.5", Expression.format(-1.5));
        assertTrue(Expression.format(1e15).contains("E"));
        assertTrue(Expression.format(1e-9).contains("E"));
    }

    @Test public void keysBuildTheExpressionAndContinueFromTheAnswer() {
        Calculator calculator = new Calculator();
        for (String key : new String[] {"1", "2", "+", "3", "="}) calculator.press(key);
        assertEquals("15", calculator.lowerLine());
        assertEquals("12+3 =", calculator.upperLine());
        // 答えの後に演算子を押すと答えに続け、数を押すと新しい式を始めます。
        calculator.press("×"); calculator.press("2"); calculator.press("=");
        assertEquals("30", calculator.lowerLine());
        calculator.press("7");
        assertEquals("7", calculator.lowerLine());
        calculator.press("C");
        calculator.press("Ans"); calculator.press("+"); calculator.press("1");
        assertEquals("= 31", calculator.upperLine());
        assertEquals("31", calculator.result());
        // 関数は名前ごと1回で消します。
        calculator.press("C"); calculator.press("sin"); calculator.press("←");
        assertEquals("", calculator.lowerLine());
        // 負の答えを2乗すると、答え全体を2乗します。
        calculator.press("2"); calculator.press("−"); calculator.press("5"); calculator.press("=");
        calculator.press("x²"); calculator.press("=");
        assertEquals("9", calculator.lowerLine());
        // 計算できない式は理由を表示し、式を残します。
        calculator.press("C"); calculator.press("1"); calculator.press("÷"); calculator.press("0"); calculator.press("=");
        assertTrue(calculator.failed());
        assertEquals("1÷0", calculator.lowerLine());
        assertFalse(calculator.upperLine().isEmpty());
        calculator.press("DEG");
        assertFalse(calculator.degrees());
    }

    @Test public void panelSitsAtTheRightEdgeCenteredAndFunctionsOpenToTheLeft() {
        for (int width : new int[] {320, 427, 640, 853}) for (int height : new int[] {200, 240, 296, 480}) {
            int[] origin = ChatCalculator.origin(width, height);
            assertEquals(width - ChatCalculator.MARGIN, origin[0] + ChatCalculator.MAIN_W);
            assertTrue(origin[1] >= 0);
            // チャットの入力欄(下端14 px)に重ねません。
            assertTrue(origin[1] + ChatCalculator.PANEL_H <= height - 14);
            if (height >= 296) assertTrue(Math.abs(origin[1] + ChatCalculator.PANEL_H / 2 - height / 2) <= 1);
            assertTrue("関数の一覧は計算機の上端より下に収めます", ChatCalculator.functionPanelTop(origin) >= origin[1]);
            List<ChatCalculator.Key> keys = ChatCalculator.keys(width, height);
            assertEquals(24 + 2 + 1 + 15, keys.size());
            int bottom = origin[1] + ChatCalculator.PANEL_H - ChatCalculator.PAD;
            for (ChatCalculator.Key key : keys) {
                assertTrue(key.xPosition >= 0 && key.yPosition >= origin[1]);
                assertTrue(key.yPosition + key.height <= bottom);
                if (key.kind == ChatCalculator.Kind.FUNCTION) {
                    assertTrue("関数は計算機の左側に並べます", key.xPosition + key.width <= origin[0]);
                    assertTrue(key.yPosition >= ChatCalculator.functionPanelTop(origin) + ChatCalculator.PAD);
                } else assertTrue(key.xPosition >= origin[0] + ChatCalculator.PAD
                    && key.xPosition + key.width <= origin[0] + ChatCalculator.MAIN_W - ChatCalculator.PAD);
                for (ChatCalculator.Key other : keys) if (other != key) assertFalse(key.action + " / " + other.action,
                    key.xPosition < other.xPosition + other.width && key.xPosition + key.width > other.xPosition
                    && key.yPosition < other.yPosition + other.height && key.yPosition + key.height > other.yPosition);
            }
        }
        List<ChatCalculator.Key> keys = ChatCalculator.keys(640, 296);
        // 関数の一覧は閉じた状態で始め、f(x)は2段目の左端、Backspaceは1段目の右端に置きます。
        for (ChatCalculator.Key key : keys) assertEquals(key.kind != ChatCalculator.Kind.FUNCTION, key.visible);
        ChatCalculator.Key functions = find(keys, "f(x)"), open = find(keys, "("), back = find(keys, ChatCalculator.BACKSPACE), clear = find(keys, "C");
        assertEquals(open.xPosition, functions.xPosition);
        assertTrue(back.xPosition > clear.xPosition && back.yPosition == clear.yPosition);
        assertEquals("", back.displayString);
        // 最下段は「コピー」と「→ チャット」を2列ずつの幅で並べます。
        ChatCalculator.Key copy = find(keys, ChatCalculator.COPY), send = find(keys, ChatCalculator.SEND);
        assertEquals(copy.yPosition, send.yPosition);
        assertEquals(copy.width, send.width);
        assertEquals(open.xPosition, copy.xPosition);
        assertEquals(back.xPosition + back.width, send.xPosition + send.width);
    }

    private static ChatCalculator.Key find(List<ChatCalculator.Key> keys, String action) {
        for (ChatCalculator.Key key : keys) if (key.action.equals(action)) return key;
        throw new AssertionError(action);
    }

    @Test public void numpadKeysMapToCalculatorKeysAndOtherKeysPassThrough() {
        assertEquals("7", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_NUMPAD7));
        assertEquals("0", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_NUMPAD0));
        assertEquals(".", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_DECIMAL));
        assertEquals("+", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_ADD));
        assertEquals("−", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_SUBTRACT));
        assertEquals("×", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_MULTIPLY));
        assertEquals("÷", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_DIVIDE));
        assertEquals("=", ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_NUMPADENTER));
        // 通常の数字キー・Enter・Backspaceはチャットの入力に使います。
        assertNull(ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_7));
        assertNull(ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_RETURN));
        assertNull(ChatCalculator.numpadAction(org.lwjgl.input.Keyboard.KEY_BACK));
    }

    @Test public void movedCalculatorStaysOnScreenAndOpensFunctionsToTheRightAtTheLeftEdge() {
        try {
            CalculatorSettings.left = 1000; CalculatorSettings.up = 500;
            int[] origin = ChatCalculator.origin(427, 240);
            assertEquals(ChatCalculator.MARGIN, origin[0]);
            assertEquals(2, origin[1]);
            assertTrue(ChatCalculator.functionsOnRight(origin));
            for (ChatCalculator.Key key : ChatCalculator.keys(427, 240))
                if (key.kind == ChatCalculator.Kind.FUNCTION) assertTrue(key.xPosition >= origin[0] + ChatCalculator.MAIN_W && key.xPosition + key.width <= 427);
            CalculatorSettings.up = -500;
            assertEquals(240 - 16 - ChatCalculator.PANEL_H, ChatCalculator.origin(427, 240)[1]);
        } finally {
            CalculatorSettings.left = 0; CalculatorSettings.up = 0;
        }
    }

    @Test public void reciprocalKeyContinuesFromTheAnswer() {
        Calculator calculator = new Calculator();
        calculator.press("4"); calculator.press("1/x"); calculator.press("=");
        assertEquals("0.25", calculator.lowerLine());
        calculator.press("1/x"); calculator.press("=");
        assertEquals("4", calculator.lowerLine());
    }
}
