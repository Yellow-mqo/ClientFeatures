package jp.yellowmqo.clientfeatures.calculator;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSleepMP;
import net.minecraft.client.gui.GuiTextField;
import net.minecraftforge.client.event.GuiScreenEvent;

/**
 * チャットを開いている間、画面の右端・上下中央に縦長の計算機を表示します。
 * 関数の一覧は「f(x)」で計算機の左側に広げます。式・答え・角度の単位・関数の一覧の開閉は、チャットを閉じても保持します。
 */
public final class ChatCalculator {
    /** 他の画面のボタンと重ならない番号を使います。 */
    static final int FIRST_ID = 7300;
    static final int KEY_W = 26, KEY_H = 18, FUNCTION_W = 28, GAP = 2, PAD = 4, DISPLAY_H = 28, MARGIN = 4, COLUMNS = 4;
    /** 関数の一覧で種類の区切りに足す隙間です。 */
    static final int GROUP_GAP = 4;
    static final String BACKSPACE = "←", DEGREES = "DEG", COPY = "コピー", SEND = "→ チャット";
    /** 計算機のキーです。最下段の「コピー」「→ チャット」は2列ずつの幅で並べます。 */
    static final String[][] MAIN = {
        {"(", ")", "C", BACKSPACE},
        {"f(x)", "√", "^", "÷"},
        {"7", "8", "9", "×"},
        {"4", "5", "6", "−"},
        {"1", "2", "3", "+"},
        {"0", ".", "Ans", "="}};
    /** 関数の一覧です。nullの段は種類の区切り(三角関数・対数と定数・その他)です。 */
    static final String[][] FUNCTIONS = {
        {"sin", "cos", "tan"},
        {"asin", "acos", "atan"},
        null,
        {"log", "ln", "π"},
        {"e", "n!", "abs"},
        null,
        {"mod", "x²", "1/x"}};
    static final int ROWS = MAIN.length + 1;
    static final int MAIN_W = PAD * 2 + COLUMNS * KEY_W + (COLUMNS - 1) * GAP, FUNCTION_PANEL_W = PAD * 2 + 3 * FUNCTION_W + 2 * GAP;
    static final int KEYS_H = ROWS * KEY_H + (ROWS - 1) * GAP;
    static final int PANEL_H = PAD + DISPLAY_H + GAP * 2 + KEYS_H + PAD;
    static final int FUNCTION_KEYS_H = 5 * KEY_H + 4 * GAP + 2 * (GAP + GROUP_GAP);

    /** テーマの配色です。四則演算と「=」の色は設定から取ります。 */
    static final class Palette {
        final int panel, frame, key, edge, text, hoverText, open, display, displayFrame, sub, main, copied, error, hoverShift;
        final boolean shadow;
        Palette(int panel, int frame, int key, int edge, int text, int hoverText, int open, int display, int displayFrame,
                int sub, int main, int copied, int error, int hoverShift, boolean shadow) {
            this.panel = panel; this.frame = frame; this.key = key; this.edge = edge; this.text = text; this.hoverText = hoverText;
            this.open = open; this.display = display; this.displayFrame = displayFrame; this.sub = sub; this.main = main;
            this.copied = copied; this.error = error; this.hoverShift = hoverShift; this.shadow = shadow;
        }
    }
    static final Palette DARK = new Palette(0xE81C1C1C, 0xFF5A5A5A, 0x3C3C3C, 0xFF141414, 0xECECEC, 0xFFFFA0, 0xFFE080,
        0xFF0E1216, 0xFF0E1216, 0x909090, 0xFFFFFF, 0x86B38A, 0xFF8080, 24, true);
    /** ライトは文字の影を付けず、カーソルを合わせたキーは少し暗くします。 */
    static final Palette LIGHT = new Palette(0xF0D9D9D9, 0xFF9A9A9A, 0xF2F2F2, 0xFF8C8C8C, 0x2E2E2E, 0x000000, 0xB07A00,
        0xFFFBFBFB, 0xFFA8A8A8, 0x7A7A7A, 0x1E1E1E, 0x3B7A40, 0xC03030, -18, false);
    /** ダークより明るいグレーです。キーを灰色にし、四則演算と「=」も少し明るくします。 */
    static final Palette GRAY = new Palette(0xE82E2E2E, 0xFF6A6A6A, 0x555555, 0xFF1E1E1E, 0xF0F0F0, 0xFFFFA0, 0xFFE080,
        0xFF1A2026, 0xFF1A2026, 0x9A9A9A, 0xFFFFFF, 0x86B38A, 0xFF8080, 24, true);
    /** ダークより暗いミッドナイトです。ほぼ黒の土台に暗いキーを置き、文字も少し抑えます。 */
    static final Palette MIDNIGHT = new Palette(0xF00E0E0E, 0xFF3A3A3A, 0x242424, 0xFF050505, 0xD8D8D8, 0xF0E090, 0xE0C060,
        0xFF060809, 0xFF060809, 0x7A7A7A, 0xF0F0F0, 0x6F9A73, 0xE07070, 20, true);
    /** テーマの番号(CalculatorSettingsのDARK・LIGHT・GRAY・MIDNIGHT)の順に並べた配色です。 */
    private static final Palette[] PALETTES = {DARK, LIGHT, GRAY, MIDNIGHT};
    static Palette palette() { return PALETTES[CalculatorSettings.shown()]; }

    static final Calculator state = new Calculator();
    private static boolean functions;
    /** 「コピー」を押した後、表示欄に知らせを出す期限です。 */
    private static long copiedUntil;
    /** 表示中の画面に入れたキーです。説明の表示に使います。 */
    private static List<Key> current = new ArrayList<Key>();

    /** 計算機を表示する画面かどうかです。ベッドで眠っている間のチャットと、チャットの位置を調整する画面には表示しません。 */
    static boolean shows(GuiScreen screen) {
        return CalculatorSettings.active() && screen instanceof GuiChat && !(screen instanceof GuiSleepMP)
            && !(screen instanceof jp.yellowmqo.clientfeatures.gui.ChatShiftScreen);
    }

    /**
     * 計算機の左上の位置です。既定では右端・上下中央に置き、設定の移動量だけ左と上へずらします。
     * 移動しても画面の外に出ず、チャットの入力欄(下端16 px)にも重ならない範囲に収めます。
     */
    static int[] origin(int width, int height) {
        int left = Math.max(MARGIN, width - MARGIN - MAIN_W - CalculatorSettings.left);
        int top = Math.max(2, Math.min((height - PANEL_H) / 2 - CalculatorSettings.up, height - 16 - PANEL_H));
        return new int[] {left, top};
    }

    /** 関数の一覧を広げる側です。計算機の左側に入りきらないときは右側に広げます。 */
    static boolean functionsOnRight(int[] origin) { return origin[0] - FUNCTION_PANEL_W < 0; }
    /** 関数の一覧の枠の左端です。計算機の枠と1 px重ねます。 */
    static int functionPanelLeft(int[] origin) { return functionsOnRight(origin) ? origin[0] + MAIN_W - 1 : origin[0] - FUNCTION_PANEL_W; }

    static int keysTop(int[] origin) { return origin[1] + PAD + DISPLAY_H + GAP * 2; }

    @SubscribeEvent
    public void init(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!shows(event.gui)) return;
        current = keys(event.gui.width, event.gui.height);
        addAll(event.buttonList, current);
    }

    @SuppressWarnings("unchecked")
    private static void addAll(List<?> buttons, List<Key> keys) { ((List<Object>) buttons).addAll(keys); }

    /** 計算機と関数の一覧のキーを作ります。関数のキーは一覧を閉じている間は隠します。 */
    static List<Key> keys(int width, int height) {
        List<Key> keys = new ArrayList<Key>();
        int[] origin = origin(width, height);
        int top = keysTop(origin), left = origin[0] + PAD;
        int id = FIRST_ID;
        for (int row = 0; row < MAIN.length; row++) for (int column = 0; column < COLUMNS; column++)
            keys.add(new Key(id++, left + column * (KEY_W + GAP), top + row * (KEY_H + GAP), KEY_W, MAIN[row][column], Kind.MAIN));
        int bottom = top + MAIN.length * (KEY_H + GAP), half = KEY_W * 2 + GAP;
        keys.add(new Key(id++, left, bottom, half, COPY, Kind.MAIN));
        keys.add(new Key(id++, left + half + GAP, bottom, half, SEND, Kind.MAIN));
        // 角度の単位は表示欄の左上の文字で切り替えます。
        keys.add(new Key(id++, origin[0] + PAD + 2, origin[1] + PAD + 4, 20, 10, DEGREES, Kind.DISPLAY));
        // 関数の一覧は計算機の下端に揃え、計算機の左側に広げます。
        int functionLeft = functionPanelLeft(origin) + PAD + (functionsOnRight(origin) ? 1 : 0), y = top + KEYS_H - FUNCTION_KEYS_H;
        for (String[] row : FUNCTIONS) {
            if (row == null) { y += GROUP_GAP + GAP; continue; }
            for (int column = 0; column < row.length; column++)
                keys.add(new Key(id++, functionLeft + column * (FUNCTION_W + GAP), y, FUNCTION_W, row[column], Kind.FUNCTION));
            y += KEY_H + GAP;
        }
        refresh(keys);
        return keys;
    }

    /** 関数の一覧の開閉と角度の単位を、キーの表示に反映します。 */
    static void refresh(List<?> buttons) {
        for (Object value : buttons) {
            if (!(value instanceof Key)) continue;
            Key key = (Key) value;
            if (key.kind == Kind.FUNCTION) key.visible = functions;
            if (key.action.equals(DEGREES)) key.displayString = state.degrees() ? "DEG" : "RAD";
        }
    }

    /**
     * テンキーの入力を計算機で受け取ります。テンキーの数字・小数点・四則演算・Enterを使い、使ったキーはチャットへ渡しません。
     * キーを離したときの入力も合わせて受け取り、押したときだけ計算機を操作します。
     */
    public static boolean numpad(GuiScreen screen) {
        if (!CalculatorSettings.numpad || !shows(screen)) return false;
        String action = numpadAction(org.lwjgl.input.Keyboard.getEventKey());
        if (action == null) return false;
        if (org.lwjgl.input.Keyboard.getEventKeyState()) {
            state.press(action);
            refresh(current);
        }
        return true;
    }

    static String numpadAction(int key) {
        switch (key) {
            case org.lwjgl.input.Keyboard.KEY_NUMPAD0: return "0";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD1: return "1";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD2: return "2";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD3: return "3";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD4: return "4";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD5: return "5";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD6: return "6";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD7: return "7";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD8: return "8";
            case org.lwjgl.input.Keyboard.KEY_NUMPAD9: return "9";
            case org.lwjgl.input.Keyboard.KEY_DECIMAL: return ".";
            case org.lwjgl.input.Keyboard.KEY_ADD: return "+";
            case org.lwjgl.input.Keyboard.KEY_SUBTRACT: return "−";
            case org.lwjgl.input.Keyboard.KEY_MULTIPLY: return "×";
            case org.lwjgl.input.Keyboard.KEY_DIVIDE: return "÷";
            case org.lwjgl.input.Keyboard.KEY_NUMPADENTER: case org.lwjgl.input.Keyboard.KEY_NUMPADEQUALS: return "=";
            default: return null;
        }
    }

    /** ボタンの押下音の後に処理します。ボタンの一覧は作り直さず、表示だけを変えます。 */
    @SubscribeEvent
    public void action(GuiScreenEvent.ActionPerformedEvent.Post event) {
        if (!(event.button instanceof Key) || !shows(event.gui)) return;
        String action = ((Key) event.button).action;
        if (action.equals("f(x)")) functions = !functions;
        else if (action.equals(SEND)) insert(event.gui, state.result());
        else if (action.equals(COPY)) {
            GuiScreen.setClipboardString(state.result());
            copiedUntil = System.currentTimeMillis() + 1500;
        } else state.press(action);
        refresh(event.buttonList);
    }

    @SubscribeEvent
    public void drawBackground(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (!shows(event.gui)) return;
        drawPanels(event.gui.width, event.gui.height, functions);
    }

    /** 計算機と関数の一覧の土台、表示欄の枠を描きます。 */
    private static void drawPanels(int width, int height, boolean functions) {
        int[] origin = origin(width, height);
        int bottom = origin[1] + PANEL_H;
        // キーより先に背景を描き、キーと文字が背景の上に重なるようにします。
        Palette palette = palette();
        panel(palette, origin[0], origin[1], origin[0] + MAIN_W, bottom);
        // 関数の一覧は計算機の枠と1 px重ねて、1つの枠に見えるようにします。
        if (functions) {
            int left = functionPanelLeft(origin);
            panel(palette, left, functionPanelTop(origin), left + FUNCTION_PANEL_W + 1, bottom);
        }
        int left = origin[0] + PAD, top = origin[1] + PAD, right = origin[0] + MAIN_W - PAD;
        Gui.drawRect(left, top, right, top + DISPLAY_H, palette.displayFrame);
        Gui.drawRect(left + 1, top + 1, right - 1, top + DISPLAY_H - 1, palette.display);
    }

    static int functionPanelTop(int[] origin) { return origin[1] + PANEL_H - PAD - FUNCTION_KEYS_H - PAD; }

    private static void panel(Palette palette, int left, int top, int right, int bottom) {
        Gui.drawRect(left, top, right, bottom, palette.frame);
        Gui.drawRect(left + 1, top + 1, right - 1, bottom - 1, palette.panel);
    }

    @SubscribeEvent
    public void drawDisplay(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!shows(event.gui)) return;
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        drawText(font, event.gui.width, event.gui.height);
        for (Key key : current) {
            if (key.visible && key.hovered(event.mouseX, event.mouseY)) {
                String help = help(key.action);
                if (help != null) tooltip(font, help, event.mouseX, event.mouseY, event.gui.width);
            }
        }
    }

    /** 表示欄の式と答えを描きます。 */
    private static void drawText(FontRenderer font, int width, int height) {
        int[] origin = origin(width, height);
        int right = origin[0] + MAIN_W - PAD - 2, available = MAIN_W - PAD * 2 - 4;
        // 表示欄の上下に4 pxずつ余白を取り、2行の間も3 px空けます。
        int top = origin[1] + PAD + 5;
        Palette palette = palette();
        boolean copied = System.currentTimeMillis() < copiedUntil;
        String upper = copied ? "コピーしました" : state.upperLine(), lower = state.lowerLine();
        if (!upper.isEmpty()) {
            String text = tail(font, upper, available - 24);
            font.drawString(text, right - font.getStringWidth(text), top, copied ? palette.copied : state.failed() ? palette.error : palette.sub);
        }
        String text = tail(font, lower.isEmpty() ? "0" : lower, available);
        font.drawString(text, right - font.getStringWidth(text), top + 11, palette.main);
    }

    /** 計算機の枠の範囲(左・上・右・下)です。関数の一覧は含みません。 */
    public static int[] bounds(int width, int height, int left, int up) {
        int oldLeft = CalculatorSettings.left, oldUp = CalculatorSettings.up;
        int[] origin;
        try { CalculatorSettings.left = left; CalculatorSettings.up = up; origin = origin(width, height); }
        finally { CalculatorSettings.left = oldLeft; CalculatorSettings.up = oldUp; }
        return new int[] {origin[0], origin[1], origin[0] + MAIN_W, origin[1] + PANEL_H};
    }

    /** 画面に収まる移動量の範囲(左への最大、上への最小・最大)です。位置の調整画面で、動かない値まで動かさないために使います。 */
    public static int[] movableRange(int width, int height) {
        int center = (height - PANEL_H) / 2;
        return new int[] {Math.max(0, width - MARGIN * 2 - MAIN_W), Math.min(0, center - (height - 16 - PANEL_H)), Math.max(0, center - 2)};
    }

    /**
     * 設定画面のプレビューとして、指定した位置・テーマ・色で計算機を描きます。
     * 描く間だけ設定の値を差し替え、描いた後は元に戻します。キーは押せません。
     */
    public static void drawPreview(Minecraft minecraft, int width, int height, int left, int up, int theme, int operator, int equals, boolean functions) {
        int oldLeft = CalculatorSettings.left, oldUp = CalculatorSettings.up, oldTheme = CalculatorSettings.theme;
        int oldOperator = CalculatorSettings.operatorColors[theme], oldEquals = CalculatorSettings.equalsColors[theme];
        boolean oldFunctions = ChatCalculator.functions;
        try {
            CalculatorSettings.left = left; CalculatorSettings.up = up; CalculatorSettings.theme = theme;
            CalculatorSettings.operatorColors[theme] = operator; CalculatorSettings.equalsColors[theme] = equals;
            ChatCalculator.functions = functions;
            drawPanels(width, height, functions);
            List<Key> keys = keys(width, height);
            for (Key key : keys) key.drawButton(minecraft, Integer.MIN_VALUE, Integer.MIN_VALUE);
            drawText(minecraft.fontRenderer, width, height);
        } finally {
            CalculatorSettings.left = oldLeft; CalculatorSettings.up = oldUp; CalculatorSettings.theme = oldTheme;
            CalculatorSettings.operatorColors[theme] = oldOperator; CalculatorSettings.equalsColors[theme] = oldEquals;
            ChatCalculator.functions = oldFunctions;
        }
    }

    /** 表示欄に収まらない長い式は、末尾を残して先頭を省略します。 */
    static String tail(FontRenderer font, String text, int width) {
        if (font.getStringWidth(text) <= width) return text;
        String trimmed = font.trimStringToWidth(text, width - font.getStringWidth("…"), true);
        return "…" + trimmed;
    }

    static String help(String action) {
        switch (action) {
            case "f(x)": return "関数の一覧を開く・閉じる";
            case SEND: return "答えをチャットの入力欄へ入れる";
            case COPY: return "答えをクリップボードへコピーする";
            case "Ans": return "前回の答え";
            case BACKSPACE: return "1つ消す";
            case "C": return "式を消す";
            case DEGREES: return "角度の単位を切り替える(DEG: 度 / RAD: ラジアン)";
            case "mod": return "割った余り";
            case "n!": return "階乗";
            case "abs": return "絶対値";
            case "log": return "常用対数(底10)";
            case "ln": return "自然対数";
            case "1/x": return "逆数";
            default: return null;
        }
    }

    private static void tooltip(FontRenderer font, String text, int mouseX, int mouseY, int screenWidth) {
        int width = font.getStringWidth(text);
        int x = Math.max(4, Math.min(mouseX - width / 2, screenWidth - width - 4)), y = mouseY - 16;
        org.lwjgl.opengl.GL11.glPushMatrix();
        org.lwjgl.opengl.GL11.glTranslatef(0, 0, 300);
        Gui.drawRect(x - 3, y - 3, x + width + 3, y + 11, 0xF0100010);
        Gui.drawRect(x - 3, y - 3, x + width + 3, y - 2, 0x505000FF);
        font.drawStringWithShadow(text, x, y, 0xFFFFFF);
        org.lwjgl.opengl.GL11.glPopMatrix();
    }

    /** 答えをチャットの入力欄のカーソル位置へ入れます。入力欄を置き換えるMODの画面でも、同じ型の入力欄を探します。 */
    static void insert(GuiScreen screen, String text) {
        if (text == null || text.isEmpty()) return;
        for (Class<?> type = screen.getClass(); type != null && type != GuiScreen.class; type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (!GuiTextField.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    GuiTextField input = (GuiTextField) field.get(screen);
                    if (input == null) continue;
                    input.writeText(text);
                    return;
                } catch (ReflectiveOperationException | RuntimeException ignored) { /* 次の候補を探します。 */ }
            }
        }
    }

    private static int channel(int value, int amount) { return Math.max(0, Math.min(255, (value & 255) + amount)); }

    /** 色を明るく(負の値なら暗く)します。キーの左上の縁と、カーソルを合わせたときの面に使います。 */
    static int brighter(int color, int amount) {
        int r = channel(color >> 16, amount), g = channel(color >> 8, amount), b = channel(color, amount);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    enum Kind { MAIN, FUNCTION, DISPLAY }

    /** 計算機のキーです。標準のボタンの画像は使わず、平らな面と左上の明るい縁で描きます。 */
    static final class Key extends GuiButton {
        final String action;
        final Kind kind;
        Key(int id, int x, int y, int width, String label, Kind kind) { this(id, x, y, width, KEY_H, label, kind); }
        Key(int id, int x, int y, int width, int height, String label, Kind kind) {
            super(id, x, y, width, height, label);
            this.action = label; this.kind = kind;
            if (label.equals(BACKSPACE)) displayString = "";
        }
        boolean hovered(int mouseX, int mouseY) {
            return mouseX >= xPosition && mouseY >= yPosition && mouseX < xPosition + width && mouseY < yPosition + height;
        }
        /** 押したときに反応する範囲を、描く範囲と同じにします。 */
        @Override public boolean mousePressed(Minecraft minecraft, int mouseX, int mouseY) {
            return enabled && visible && hovered(mouseX, mouseY);
        }
        /** キーの面の色です。四則演算と「=」は選んでいるテーマの設定の色にします。 */
        int face(Palette palette) {
            if (action.length() == 1 && "÷×−+".contains(action)) return CalculatorSettings.operatorColor();
            if (action.equals("=")) return CalculatorSettings.equalsColor();
            return palette.key;
        }
        @Override public void drawButton(Minecraft minecraft, int mouseX, int mouseY) {
            if (!visible) return;
            field_146123_n = hovered(mouseX, mouseY);
            FontRenderer font = minecraft.fontRenderer;
            Palette palette = palette();
            if (kind == Kind.DISPLAY) {
                font.drawString(displayString, xPosition, yPosition, field_146123_n ? palette.open : palette.sub);
                return;
            }
            int face = brighter(face(palette), field_146123_n ? palette.hoverShift : 0);
            Gui.drawRect(xPosition, yPosition, xPosition + width, yPosition + height, palette.edge);
            Gui.drawRect(xPosition + 1, yPosition + 1, xPosition + width - 1, yPosition + height - 1, brighter(face, 40));
            Gui.drawRect(xPosition + 2, yPosition + 2, xPosition + width - 1, yPosition + height - 1, face);
            boolean open = action.equals("f(x)") && functions;
            int color = open ? palette.open : field_146123_n ? palette.hoverText : palette.text;
            if (action.equals(BACKSPACE)) backspace(xPosition + width / 2, yPosition + height / 2, color);
            else {
                int x = xPosition + (width - font.getStringWidth(displayString)) / 2 + 1, y = yPosition + (height - 7) / 2;
                if (palette.shadow) font.drawStringWithShadow(displayString, x, y, color);
                else font.drawString(displayString, x, y, color);
            }
        }
    }

    /** Backspaceの印を描きます。左を尖らせた札の形の枠と、中の×を線だけで描きます。幅11 px・高さ7 pxで、中心を(x, y)付近に置きます。 */
    static void backspace(int centerX, int centerY, int color) {
        int left = centerX - 5, top = centerY - 3;
        int line = 0xFF000000 | color;
        // 上下の辺と右の辺です。
        Gui.drawRect(left + 3, top, left + 11, top + 1, line);
        Gui.drawRect(left + 3, top + 6, left + 11, top + 7, line);
        Gui.drawRect(left + 10, top, left + 11, top + 7, line);
        // 左の尖った辺は1段ごとに1 pxずらして描きます。
        for (int row = 1; row < 6; row++) Gui.drawRect(left + Math.abs(row - 3), top + row, left + Math.abs(row - 3) + 1, top + row + 1, line);
        // ×は枠の四角い部分の中央に、3 px四方で描きます。
        for (int step = -1; step <= 1; step++) {
            Gui.drawRect(left + 6 + step, top + 3 + step, left + 7 + step, top + 4 + step, line);
            Gui.drawRect(left + 6 + step, top + 3 - step, left + 7 + step, top + 4 - step, line);
        }
    }
}
