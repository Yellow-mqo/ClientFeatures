package jp.yellowmqo.clientfeatures.calculator;

import java.util.ArrayList;
import java.util.List;

/**
 * 計算機の入力状態です。キーごとの入力を1つの単位として持ち、「←」で関数名もまとめて消せるようにします。
 * 「=」の後に数や関数を押すと新しい式を始め、演算子を押すと答えに続けて計算します。
 */
final class Calculator {
    private final List<String> tokens = new ArrayList<String>();
    private boolean degrees = true, evaluated, failed;
    private double answer;
    private String previous = "", message = "";

    boolean degrees() { return degrees; }
    boolean failed() { return failed; }
    String expression() { StringBuilder text = new StringBuilder(); for (String token : tokens) text.append(token); return text.toString(); }

    /** キーを押したときの処理です。actionはキーの表示名です。 */
    void press(String action) {
        failed = false; message = "";
        switch (action) {
            case "C": tokens.clear(); evaluated = false; previous = ""; return;
            case "←":
                if (evaluated) { tokens.clear(); evaluated = false; previous = ""; }
                else if (!tokens.isEmpty()) tokens.remove(tokens.size() - 1);
                return;
            case "=": equals(); return;
            case "DEG": degrees = !degrees; return;
            default: break;
        }
        String token = token(action);
        if (evaluated) {
            // 答えの後に演算子を押したら答えに続け、それ以外は新しい式を始めます。
            if (!continues(token)) tokens.clear();
            // 負の答えに続けるときは括弧で囲み、「-5」の2乗を-(5の2乗)にしないようにします。
            else if (tokens.size() == 1 && tokens.get(0).startsWith("-")) tokens.set(0, "(" + tokens.get(0) + ")");
            evaluated = false; previous = "";
        }
        tokens.add(token);
    }

    /** キーの表示名から、式に入れる文字列を決めます。 */
    static String token(String action) {
        switch (action) {
            case "sin": case "cos": case "tan": case "asin": case "acos": case "atan": case "log": case "ln": case "abs": return action + "(";
            case "√": return "√(";
            case "n!": return "!";
            case "x²": return "^2";
            case "1/x": return "^(−1)";
            case "mod": return " mod ";
            default: return action;
        }
    }

    private static boolean continues(String token) {
        return token.equals("+") || token.equals("−") || token.equals("×") || token.equals("÷") || token.equals("^")
            || token.equals("^2") || token.equals("^(−1)") || token.equals("!") || token.equals(" mod ");
    }

    private void equals() {
        String text = expression();
        if (text.trim().isEmpty() || evaluated) return;
        try {
            double value = Expression.evaluate(text, degrees, answer);
            answer = value;
            previous = text + " =";
            tokens.clear();
            tokens.add(Expression.format(value));
            evaluated = true;
        } catch (Expression.Invalid invalid) {
            failed = true;
            message = invalid.getMessage();
        }
    }

    /** 式の途中で計算できる場合の答えです。計算できなければnullです。 */
    String preview() {
        String text = expression();
        if (text.trim().isEmpty()) return null;
        try { return Expression.format(Expression.evaluate(text, degrees, answer)); }
        catch (Expression.Invalid invalid) { return null; }
    }

    /** チャットへ入れる答えです。計算できる式ならその答え、できなければ前回の答えです。 */
    String result() {
        String value = preview();
        return value != null ? value : Expression.format(answer);
    }

    /** 表示欄の上の行です。直前の式、計算の途中の答え、エラーの理由のいずれかを表示します。 */
    String upperLine() {
        if (failed) return message;
        if (evaluated) return previous;
        String value = preview();
        // 数を1つ入れただけの間は、同じ値を重ねて表示しません。
        if (value == null || tokens.size() <= 1 && !expression().equals("Ans")) return "";
        return "= " + value;
    }

    /** 表示欄の下の行です。入力中の式または答えを表示します。 */
    String lowerLine() { return expression(); }
}
