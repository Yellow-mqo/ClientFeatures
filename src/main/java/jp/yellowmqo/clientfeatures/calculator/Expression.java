package jp.yellowmqo.clientfeatures.calculator;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * 計算機の式を解析して計算します。四則演算・べき乗・剰余・階乗・関数・定数を扱います。
 * 「2π」「3(4+5)」のように数と括弧や定数が並ぶ場合は掛け算として扱い、閉じていない括弧は式の終わりで閉じます。
 */
final class Expression {
    /** 式が不完全、または計算できない場合の例外です。 */
    static final class Invalid extends Exception {
        Invalid(String message) { super(message); }
    }

    private final String text;
    private final boolean degrees;
    private final double answer;
    private int position;

    private Expression(String text, boolean degrees, double answer) {
        this.text = text; this.degrees = degrees; this.answer = answer;
    }

    /** 式を計算します。degreesが真なら三角関数の角度を度で扱い、Ansは前回の答えです。 */
    static double evaluate(String text, boolean degrees, double answer) throws Invalid {
        Expression expression = new Expression(normalize(text), degrees, answer);
        if (expression.text.trim().isEmpty()) throw new Invalid("式がありません");
        double value = expression.sum();
        expression.skipSpaces();
        if (expression.position < expression.text.length()) throw new Invalid("式を読み取れません");
        if (Double.isNaN(value) || Double.isInfinite(value)) throw new Invalid("計算できません");
        return value;
    }

    /** 表示用の記号を計算用の記号へそろえます。 */
    static String normalize(String text) {
        return text.replace('×', '*').replace('÷', '/').replace('−', '-');
    }

    private double sum() throws Invalid {
        double value = product();
        while (true) {
            if (take('+')) value += product();
            else if (take('-')) value -= product();
            else return value;
        }
    }

    private double product() throws Invalid {
        double value = unary();
        while (true) {
            if (take('*')) value *= unary();
            else if (take('/')) {
                double divisor = unary();
                if (divisor == 0) throw new Invalid("0では割れません");
                value /= divisor;
            } else if (takeWord("mod")) {
                double divisor = unary();
                if (divisor == 0) throw new Invalid("0では割れません");
                value = value - divisor * Math.floor(value / divisor);
            } else if (startsPrimary()) value *= unary();
            else return value;
        }
    }

    private double unary() throws Invalid {
        if (take('-')) return -unary();
        if (take('+')) return unary();
        return power();
    }

    private double power() throws Invalid {
        double base = postfix();
        // べき乗は右から計算し、-2^2は-(2^2)として扱います。
        if (take('^')) return Math.pow(base, unary());
        return base;
    }

    private double postfix() throws Invalid {
        double value = primary();
        while (take('!')) value = factorial(value);
        return value;
    }

    private double primary() throws Invalid {
        skipSpaces();
        if (position >= text.length()) throw new Invalid("式が途中です");
        char c = text.charAt(position);
        if (c == '(') {
            position++;
            double value = sum();
            // 閉じていない括弧は式の終わりで閉じたものとして扱います。
            if (!take(')') && !atEnd()) throw new Invalid("括弧が閉じていません");
            return value;
        }
        if (Character.isDigit(c) || c == '.') return number();
        if (c == 'π') { position++; return Math.PI; }
        if (c == '√') { position++; return root(argument()); }
        if (takeWord("Ans")) return answer;
        for (String name : new String[] {"asin", "acos", "atan", "sin", "cos", "tan", "log", "ln", "abs", "sqrt", "e"}) {
            if (!takeWord(name)) continue;
            if (name.equals("e")) return Math.E;
            return function(name, argument());
        }
        throw new Invalid("式を読み取れません");
    }

    /** 関数の引数です。括弧で囲む形と、「√9」「sin30」のように直後の値を取る形を扱います。 */
    private double argument() throws Invalid { return postfix(); }

    private double function(String name, double x) throws Invalid {
        double angle = degrees ? Math.toRadians(x) : x;
        switch (name) {
            case "sin": return clean(Math.sin(angle));
            case "cos": return clean(Math.cos(angle));
            case "tan":
                if (degrees && Math.abs(Math.IEEEremainder(x - 90, 180)) < 1e-9) throw new Invalid("計算できません");
                return clean(Math.tan(angle));
            case "asin": return inverse(Math.asin(x));
            case "acos": return inverse(Math.acos(x));
            case "atan": return inverse(Math.atan(x));
            case "log":
                if (x <= 0) throw new Invalid("計算できません");
                return Math.log10(x);
            case "ln":
                if (x <= 0) throw new Invalid("計算できません");
                return Math.log(x);
            case "abs": return Math.abs(x);
            default: return root(x);
        }
    }

    private double inverse(double radians) { return degrees ? clean(Math.toDegrees(radians)) : radians; }

    private static double root(double x) throws Invalid {
        if (x < 0) throw new Invalid("計算できません");
        return Math.sqrt(x);
    }

    /** sin(180°)のような計算誤差による極小値を0に、整数や0.5の倍数のすぐ近くの値をその値にそろえます。 */
    private static double clean(double value) {
        if (Math.abs(value) < 1e-12) return 0;
        double rounded = Math.rint(value * 2) / 2;
        return Math.abs(value - rounded) < 1e-12 ? rounded : value;
    }

    private static double factorial(double n) throws Invalid {
        if (n < 0 || n != Math.rint(n) || n > 170) throw new Invalid("計算できません");
        double result = 1;
        for (int i = 2; i <= (int) n; i++) result *= i;
        return result;
    }

    private double number() throws Invalid {
        int start = position;
        boolean dot = false;
        while (position < text.length()) {
            char c = text.charAt(position);
            if (c == '.') { if (dot) throw new Invalid("小数点が重なっています"); dot = true; }
            else if (!Character.isDigit(c)) break;
            position++;
        }
        String digits = text.substring(start, position);
        if (digits.equals(".")) throw new Invalid("数を読み取れません");
        // 「1.5E3」のような指数表記も読み取ります。表示した答えをそのまま続けて計算できるようにするためです。
        if (position < text.length() && text.charAt(position) == 'E') {
            int exponent = position + 1;
            if (exponent < text.length() && (text.charAt(exponent) == '-' || text.charAt(exponent) == '+')) exponent++;
            int digitsEnd = exponent;
            while (digitsEnd < text.length() && Character.isDigit(text.charAt(digitsEnd))) digitsEnd++;
            if (digitsEnd > exponent) { digits = text.substring(start, digitsEnd); position = digitsEnd; }
        }
        return Double.parseDouble(digits);
    }

    private boolean startsPrimary() {
        skipSpaces();
        if (position >= text.length()) return false;
        char c = text.charAt(position);
        if (c == '(' || c == 'π' || c == '√' || c == '.' || Character.isDigit(c)) return true;
        if (text.startsWith("mod", position)) return false;
        return Character.isLetter(c);
    }

    private boolean take(char expected) {
        skipSpaces();
        if (position < text.length() && text.charAt(position) == expected) { position++; return true; }
        return false;
    }

    private boolean takeWord(String word) {
        skipSpaces();
        if (!text.startsWith(word, position)) return false;
        position += word.length();
        return true;
    }

    private boolean atEnd() { skipSpaces(); return position >= text.length(); }

    private void skipSpaces() { while (position < text.length() && text.charAt(position) == ' ') position++; }

    /** 答えを10桁程度に丸めて表示します。非常に大きい・小さい値は指数表記にします。 */
    static String format(double value) {
        if (value == 0) return "0";
        double magnitude = Math.abs(value);
        if (magnitude >= 1e12 || magnitude < 1e-6) {
            String text = new BigDecimal(value).round(new MathContext(8)).stripTrailingZeros().toString();
            return text.replace("E+", "E");
        }
        return new BigDecimal(value).round(new MathContext(10)).stripTrailingZeros().toPlainString();
    }
}
