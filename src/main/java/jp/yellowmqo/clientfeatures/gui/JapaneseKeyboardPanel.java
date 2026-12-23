package jp.yellowmqo.clientfeatures.gui;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import static jp.yellowmqo.clientfeatures.gui.KeyboardSettings.Tone.*;
import static org.lwjgl.input.Keyboard.*;

public final class JapaneseKeyboardPanel {
    private static final String LANG = "clientfeatures.keyboard.";
    private static final int GRID_WIDTH = 105;
    private static final int MOUSE_X = 96;
    private static final int MOUSE_WIDTH = 18;
    private static final int MOUSE_BODY_LEFT = 3;
    private static final int MOUSE_CENTER_LEFT = (MOUSE_BODY_LEFT + MOUSE_WIDTH) / 2;
    private static final int MOUSE_CENTER_RIGHT = MOUSE_CENTER_LEFT + 1;
    private static final int FIRST_MOUSE_CODE = -100;
    // 高さは6段分と、ファンクションキーの下に1/4キー分の隙間を取ります。
    private static final int GRID_HEIGHT = 25;
    private static final int PANEL_TOP = 24;
    private static final int PANEL_CHROME = 46;
    private static final int PANEL_PADDING = 8;
    private static final int MAX_SIDE_KEY_SIZE = 14;
    private static final int OPTION_GAP = 12;
    private static final int OPTION_STEP = 23;
    private static final int OPTION_SPACE = OPTION_GAP + 2 * OPTION_STEP + 20 + 8;
    private static final int OTHER_HEIGHT = 17;
    private static final int MIN_OTHER_KEY_WIDTH = 50;
    private static final int OTHER_LABEL_PADDING = 8;
    private static final int PAGE_WIDTH = 26;
    private static final int LIST_TEXT_PADDING = 24;
    private static final int CONFLICT_ROWS = 2;
    private static final int CONFLICT_ROW_HEIGHT = 16;
    private static final int CONFLICT_HEADER = 16;
    private static final int CONFLICT_HEIGHT = CONFLICT_HEADER + CONFLICT_ROWS * CONFLICT_ROW_HEIGHT;
    // lwjgl3ifyはキーの物理的な位置でコードを決めるため、JIS配列の記号キーのコードが標準のLWJGLと異なります。
    private static final boolean POSITIONAL_KEY_CODES = positionalKeyCodes();
    private static final List<Key> JAPANESE = createKeys(POSITIONAL_KEY_CODES);
    private static final List<Key> ENGLISH = createEnglishKeys();
    private static final String[] JAPANESE_NAMES = createNames(JAPANESE);
    private static final String[] ENGLISH_NAMES = createNames(ENGLISH);
    // Minecraftのボタン番号順に、左、右、ホイール、戻る、進むを配置します。
    // マウスは1/8キー単位で描き、縦3キー分に対して横は2と1/4キー分にします。
    private static final MouseButton[] MOUSE_BUTTONS = {
        new MouseButton("mouseLeft", new MouseRegion(MOUSE_BODY_LEFT, 0, 9, 16),
            new MouseRegion(MOUSE_BODY_LEFT, 11, MOUSE_CENTER_LEFT, 16)),
        new MouseButton("mouseRight", new MouseRegion(12, 0, MOUSE_WIDTH, 16),
            new MouseRegion(MOUSE_CENTER_RIGHT, 11, MOUSE_WIDTH, 16)),
        new MouseButton("mouseWheel", new MouseRegion(9, 0, 12, 11)),
        new MouseButton("mouseBack", new MouseRegion(0, 12, MOUSE_BODY_LEFT, 24)),
        new MouseButton("mouseForward", new MouseRegion(0, 0, MOUSE_BODY_LEFT, 12))
    };
    private static final MouseRegion MOUSE_BASE = new MouseRegion(MOUSE_BODY_LEFT, 16, MOUSE_WIDTH, 24);
    private static KeyboardSettings settings = new KeyboardSettings(new java.util.Properties());
    private static WeakReference<GuiSlot> controlsList = new WeakReference<>(null);
    private static WeakReference<Object[]> controlsEntries = new WeakReference<>(null);
    private static WeakReference<List<?>> controlsButtons = new WeakReference<>(null);
    private static int otherPage;
    private static int highlightedRow = -1;
    private static Conflict conflict;

    public interface BindingEntry {
        Object clientfeaturesBinding();
    }

    private JapaneseKeyboardPanel() {}

    private static boolean wide(GuiScreen screen) {
        return screen.width >= 640 && screen.height >= 224;
    }

    public static void drawControlsBackground(Object screenObject) {
        GuiScreen screen = (GuiScreen) screenObject;
        if (settings.enabled && wide(screen)) {
            // 一覧と同じ土のテクスチャを画面全体に敷きます。
            screen.drawBackground(0);
        } else {
            screen.drawDefaultBackground();
        }
    }

    public static int titleCenter(int screenCenter, Object screenObject) {
        return settings.enabled && wide((GuiScreen) screenObject) ? screenCenter / 2 : screenCenter;
    }

    public static int listCenterWidth(int rowX, int rowWidth) {
        return 2 * rowX + rowWidth - 4;
    }

    public static void resizeList(Object listObject, Object screenObject, Object[] entries) {
        GuiSlot list = (GuiSlot) listObject;
        GuiControls screen = (GuiControls) screenObject;
        settings = KeyboardSettings.current();
        boolean side = settings.enabled && wide(screen);
        int width = side ? screen.width / 2 : screen.width;
        list.func_148122_a(width, screen.height, side ? PANEL_TOP : list.top, list.bottom);
        controlsList = new WeakReference<>(list);
        controlsEntries = new WeakReference<>(entries);
        controlsButtons = new WeakReference<>(null);
        otherPage = 0;
        highlightedRow = -1;
        conflict = null;
    }

    static void placeOptions(GuiControls screen, List<?> buttons) {
        if (!settings.enabled || !wide(screen)) return;
        controlsButtons = new WeakReference<>(buttons);
        KeyboardBounds bounds = sideBounds(screen);
        int index = 0;
        for (Object value : buttons) {
            GuiButton button = (GuiButton) value;
            if (button.id == 200 || button.id == 201) {
                button.xPosition = screen.width / 4 - 155 + (button.id - 200) * 160;
                continue;
            }
            if (button.id != GameSettings.Options.INVERT_MOUSE.returnEnumOrdinal()
                    && button.id != GameSettings.Options.SENSITIVITY.returnEnumOrdinal()
                    && button.id != GameSettings.Options.TOUCHSCREEN.returnEnumOrdinal()) continue;
            button.xPosition = bounds.left + 2 * PANEL_PADDING;
            button.yPosition = bounds.bottom() + conflictHeight() + OPTION_GAP + index++ * OPTION_STEP;
            button.width = bounds.width - 4 * PANEL_PADDING;
        }
    }

    private static KeyboardBounds sideBounds(GuiScreen screen) {
        int split = screen.width / 2;
        int height = screen.height - PANEL_TOP - OPTION_SPACE - conflictHeight();
        return new KeyboardBounds(split, screen.width - split, PANEL_TOP, height,
            MAX_SIDE_KEY_SIZE, false);
    }

    private static final class KeyboardBounds {
        final int left, top, width, pitch, gridLeft;

        KeyboardBounds(int areaLeft, int areaWidth, int areaTop, int areaHeight, int maxPitch, boolean centerVertically) {
            pitch = Math.max(1, Math.min(maxPitch, Math.min((areaWidth - 4 * PANEL_PADDING) * 4 / GRID_WIDTH,
                (areaHeight - PANEL_CHROME) * 4 / GRID_HEIGHT)));
            int gridWidth = GRID_WIDTH * pitch / 4;
            width = Math.min(areaWidth, Math.max(236, gridWidth + 2 * PANEL_PADDING));
            left = areaLeft + (areaWidth - width) / 2;
            gridLeft = left + (width - gridWidth) / 2;
            top = areaTop + (centerVertically ? Math.max(0, (areaHeight - height()) / 2) : 0);
        }

        int height() { return PANEL_CHROME + GRID_HEIGHT * pitch / 4; }
        int right() { return left + width; }
        int bottom() { return top + height(); }
        int keyX(int units) { return gridLeft + units * pitch / 4; }
        int keyY(int row) { return top + 17 + row * pitch + (row == 0 ? 0 : pitch / 4); }
        int mouseTop() { return keyY(5) + pitch - 3 * pitch; }
    }

    private static String[] names() { return settings.english ? ENGLISH_NAMES : JAPANESE_NAMES; }
    private static List<Key> keys() { return settings.english ? ENGLISH : JAPANESE; }

    public static void drawHighlight(int row, int x, int y, int width, int height) {
        if (!settings.enabled || row != highlightedRow) return;
        int left = Math.max(2, Math.min(LIST_TEXT_PADDING - 4, x));
        Gui.drawRect(left, y - 1, x + width, y + height + 3, 0x80707070);
        Gui.drawRect(left, y - 1, left + 2, y + height + 3, 0xFFFFFFFF);
    }

    private static void jumpTo(KeyBinding binding) {
        GuiSlot list = controlsList.get();
        Object[] entries = controlsEntries.get();
        if (list == null || entries == null) return;
        for (int i = 0; i < entries.length; i++) {
            Object entry = entries[i];
            if (!(entry instanceof BindingEntry) || ((BindingEntry) entry).clientfeaturesBinding() != binding) continue;
            highlightedRow = i;
            int center = (list.bottom - list.top - list.slotHeight) / 2;
            int scroll = 4 + list.headerPadding + i * list.slotHeight - center;
            list.scrollBy(scroll - list.getAmountScrolled());
            return;
        }
    }

    public static String keyName(int code) {
        if (code == KEY_NONE) return I18n.format(LANG + "unbound");
        if (settings.enabled && shownOnMouse(code)) return I18n.format(LANG + MOUSE_BUTTONS[code - FIRST_MOUSE_CODE].name);
        String[] names = names();
        if (settings.enabled && code > 0 && code < names.length && names[code] != null) return names[code];
        String name = code < names.length ? GameSettings.getKeyDisplayString(code) : null;
        return name != null ? name : I18n.format(LANG + "keyCode", code);
    }

    public static int drawActionName(Object fontObject, String text, int x, int y, int color, int rowX) {
        FontRenderer font = (FontRenderer) fontObject;
        int left = Math.max(LIST_TEXT_PADDING, x);
        // 標準のキー変更ボタンの左端から余白を引きます。
        int available = rowX + 105 - 4 - left;
        if (font.getStringWidth(text) > available) {
            String ellipsis = "...";
            text = font.trimStringToWidth(text, available - font.getStringWidth(ellipsis)) + ellipsis;
        }
        return font.drawString(text, left, y, color);
    }

    public static void draw(Object screenObject, int mouseX, int mouseY) {
        GuiControls screen = (GuiControls) screenObject;
        if (!settings.enabled) return;
        if (wide(screen)) {
            drawPanel(screen, sideBounds(screen), mouseX, mouseY);
        } else {
            boolean hover = menuHit(mouseX, mouseY);
            Gui.drawRect(4, 3, 24, 21, settings.color(hover ? HOVER : OTHER));
            for (int y = 7; y <= 15; y += 4)
                Gui.drawRect(8, y, 20, y + 1, settings.color(hover ? BACKGROUND : TEXT));
        }
    }

    private static boolean menuHit(int x, int y) { return x >= 4 && x < 24 && y >= 3 && y < 21; }

    private static void drawPanel(GuiScreen screen, KeyboardBounds bounds, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc.fontRenderer;
        int bottom = bounds.bottom();
        Gui.drawRect(bounds.left, bounds.top, bounds.right(), bottom, settings.color(BACKGROUND));
        font.drawString(I18n.format(LANG + (settings.english ? "english" : "title")),
            bounds.left + 6, bounds.top + 5, settings.color(TEXT));

        KeyBinding[] bindings = mc.gameSettings.keyBindings;
        int[] counts = new int[Keyboard.KEYBOARD_SIZE];
        int[] mouseCounts = new int[MOUSE_BUTTONS.length];
        for (KeyBinding binding : bindings) {
            int code = binding.getKeyCode();
            if (code > 0 && code < counts.length) counts[code]++;
            if (shownOnMouse(code)) mouseCounts[code - FIRST_MOUSE_CODE]++;
        }

        Key hovered = keyAt(bounds, mouseX, mouseY);
        for (Key key : keys()) {
            int x = bounds.keyX(key.x);
            int keyRight = bounds.keyX(key.x + key.width) - 1;
            int y = bounds.keyY(key.row);
            int keyBottom = y + bounds.pitch * key.rows - 1;
            if (key.available()) drawKeycap(x, y, keyRight, keyBottom, key.count(counts), hovered == key);
            else drawUnavailableKeycap(x, y, keyRight, keyBottom, hovered == key);
        }
        int mouseCode = drawMouse(font, bounds, mouseCounts, mouseX, mouseY);

        int legendX = bounds.left + 6;
        int legendY = bottom - OTHER_HEIGHT - 11;
        legendX = legend(font, legendX, legendY, ASSIGNED);
        legendX = legend(font, legendX, legendY, FREE);
        legend(font, legendX, legendY, CONFLICT);
        int otherCode = otherKeys(font, bindings, bounds, mouseX, mouseY, true);
        if (conflict != null) conflict.draw(font, bounds, mouseX, mouseY);
        int hoveredCode = mouseCode != KEY_NONE ? mouseCode : otherCode;
        if (hovered != null || hoveredCode != KEY_NONE)
            drawTooltip(screen, font, hovered, hoveredCode, bindings, mouseX, mouseY);
    }

    private static void drawKeycap(int left, int top, int right, int bottom, int count, boolean over) {
        if (over) Gui.drawRect(left, top, right, bottom, settings.color(HOVER));
        int inset = over ? 1 : 0;
        Gui.drawRect(left + inset, top + inset, right - inset, bottom - inset, color(count));
    }

    // ゲームが認識しないキーは割り当てられないため、欄の背景色で枠だけを描きます。
    private static void drawUnavailableKeycap(int left, int top, int right, int bottom, boolean over) {
        Gui.drawRect(left, top, right, bottom, settings.color(over ? HOVER : FREE));
        Gui.drawRect(left + 1, top + 1, right - 1, bottom - 1, settings.color(OTHER));
    }

    private static Key keyAt(KeyboardBounds bounds, int x, int y) {
        for (Key key : keys()) {
            int top = bounds.keyY(key.row);
            if (x >= bounds.keyX(key.x) && x < bounds.keyX(key.x + key.width) - 1
                    && y >= top && y < top + bounds.pitch * key.rows - 1) return key;
        }
        return null;
    }

    private static int mouseAt(KeyboardBounds bounds, int x, int y) {
        for (int i = 0; i < MOUSE_BUTTONS.length; i++) {
            for (MouseRegion region : MOUSE_BUTTONS[i].regions)
                if (region.contains(bounds, x, y)) return FIRST_MOUSE_CODE + i;
        }
        return KEY_NONE;
    }

    private static boolean shownOnMouse(int code) {
        return code >= FIRST_MOUSE_CODE && code < FIRST_MOUSE_CODE + MOUSE_BUTTONS.length;
    }

    private static int drawMouse(FontRenderer font, KeyboardBounds bounds, int[] counts, int mouseX, int mouseY) {
        String title = I18n.format(LANG + "mouse");
        int center = bounds.keyX(MOUSE_X) + MOUSE_WIDTH * bounds.pitch / 16;
        font.drawString(title, center - font.getStringWidth(title) / 2, bounds.mouseTop() - 12, settings.color(TEXT));

        MOUSE_BASE.draw(bounds, settings.color(OTHER), 0);
        int hovered = mouseAt(bounds, mouseX, mouseY);
        for (int i = 0; i < MOUSE_BUTTONS.length; i++) {
            MouseButton button = MOUSE_BUTTONS[i];
            boolean over = hovered == FIRST_MOUSE_CODE + i;
            if (over) {
                for (MouseRegion region : button.regions) region.draw(bounds, settings.color(HOVER), 0);
            }
            for (MouseRegion region : button.regions) region.draw(bounds, color(counts[i]), over ? 1 : 0);
        }
        return hovered;
    }

    private static final class MouseButton {
        final String name;
        final MouseRegion[] regions;

        MouseButton(String name, MouseRegion... regions) {
            this.name = name;
            this.regions = regions;
        }
    }

    private static final class MouseRegion {
        final int left, top, right, bottom;

        MouseRegion(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        private int x(KeyboardBounds bounds, int units) {
            // 左側をピクセルに変換してから反転し、丸めによる左右の幅の差を防ぎます。
            int pitch = bounds.pitch;
            int edgeSum = MOUSE_BODY_LEFT * pitch / 8 + MOUSE_WIDTH * pitch / 8;
            int leftUnits = Math.min(units, MOUSE_BODY_LEFT + MOUSE_WIDTH - units);
            int leftOffset = leftUnits == MOUSE_CENTER_LEFT ? edgeSum / 2 : leftUnits * pitch / 8;
            return bounds.keyX(MOUSE_X) + (units == leftUnits ? leftOffset : edgeSum - leftOffset);
        }
        private int y(KeyboardBounds bounds, int units) { return bounds.mouseTop() + units * bounds.pitch / 8; }

        boolean contains(KeyboardBounds bounds, int mouseX, int mouseY) {
            return mouseX >= x(bounds, left) && mouseX < x(bounds, right) - 1
                && mouseY >= y(bounds, top) && mouseY < y(bounds, bottom) - 1;
        }

        void draw(KeyboardBounds bounds, int color, int inset) {
            int x1 = x(bounds, left) + inset, x2 = x(bounds, right) - 1 - inset;
            int y1 = y(bounds, top) + inset, y2 = y(bounds, bottom) - 1 - inset;
            if (x1 < x2 && y1 < y2) Gui.drawRect(x1, y1, x2, y2, color);
        }
    }

    private static Map<Integer, Integer> otherBindings(KeyBinding[] bindings) {
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        String[] names = names();
        for (KeyBinding binding : bindings) {
            int code = binding.getKeyCode();
            if (code != KEY_NONE && !shownOnMouse(code) && (code < 0 || code >= names.length || names[code] == null)) {
                counts.merge(code, 1, Integer::sum);
            }
        }
        return counts;
    }

    private static int otherKeyStart(FontRenderer font, int left) {
        return left + 13 + font.getStringWidth(I18n.format(LANG + "other"));
    }

    private static int otherKeyWidth(FontRenderer font, Map<Integer, Integer> counts, int room) {
        int width = MIN_OTHER_KEY_WIDTH;
        for (int code : counts.keySet()) {
            width = Math.max(width, font.getStringWidth(keyName(code)) + OTHER_LABEL_PADDING);
        }
        int limit = counts.size() > Math.max(1, room / width) ? room - PAGE_WIDTH : room;
        return Math.max(1, Math.min(width, limit));
    }

    private static int otherPageSize(int room, int keyWidth, int count) {
        int columns = room / keyWidth;
        return Math.max(1, count <= columns ? columns : (room - PAGE_WIDTH) / keyWidth);
    }

    private static int otherKeys(FontRenderer font, KeyBinding[] bindings, KeyboardBounds bounds,
            int mouseX, int mouseY, boolean draw) {
        int left = bounds.left, right = bounds.right(), top = bounds.bottom() - OTHER_HEIGHT;
        Map<Integer, Integer> counts = otherBindings(bindings);
        int keyStart = otherKeyStart(font, left);
        int room = right - keyStart - 2;
        int keyWidth = otherKeyWidth(font, counts, room);
        int pageSize = otherPageSize(room, keyWidth, counts.size());
        int pages = Math.max(1, (counts.size() + pageSize - 1) / pageSize);
        otherPage = Math.min(otherPage, pages - 1);
        if (draw) {
            Gui.drawRect(left, top, right, top + OTHER_HEIGHT, settings.color(OTHER));
            font.drawString(I18n.format(LANG + "other"), left + 6, top + 5, settings.color(TEXT));
        }
        if (counts.isEmpty()) {
            if (draw) font.drawString(I18n.format(LANG + "noOther"), keyStart, top + 5, settings.color(TEXT));
            return KEY_NONE;
        }

        if (!draw && pages > 1 && mouseX >= right - PAGE_WIDTH && mouseX < right - 2
                && mouseY >= top + 2 && mouseY < top + OTHER_HEIGHT - 2) {
            otherPage = (otherPage + 1) % pages;
            return KEY_NONE;
        }
        int hovered = KEY_NONE;
        int index = 0;
        for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
            int column = index++ - otherPage * pageSize;
            if (column < 0) continue;
            if (column >= pageSize) break;
            int x = keyStart + column * keyWidth;
            int end = x + keyWidth - 2;
            boolean over = mouseX >= x && mouseX < end
                && mouseY >= top + 2 && mouseY < top + OTHER_HEIGHT - 2;
            if (over) hovered = entry.getKey();
            if (!draw) continue;
            Gui.drawRect(x, top + 2, end, top + OTHER_HEIGHT - 2, color(entry.getValue()));
            String label = font.trimStringToWidth(keyName(entry.getKey()), keyWidth - OTHER_LABEL_PADDING);
            if (over) Gui.drawRect(x, top + 2, end, top + 3, settings.color(HOVER));
            font.drawString(label, x + 3, top + 5, settings.color(TEXT));
        }
        if (draw && pages > 1) {
            int x = right - PAGE_WIDTH;
            Gui.drawRect(x, top + 2, right - 2, top + OTHER_HEIGHT - 2, settings.color(FREE));
            font.drawString((otherPage + 1) + " ›", x + 3, top + 5, settings.color(TEXT));
        }
        return hovered;
    }

    public static boolean handleClick(Object screenObject, int x, int y, int button) {
        GuiControls screen = (GuiControls) screenObject;
        if (!settings.enabled || button != 0 || screen.buttonId != null) return false;
        highlightedRow = -1;
        if (wide(screen)) {
            int previousHeight = conflictHeight();
            boolean handled = clickPanel(sideBounds(screen), x, y, JapaneseKeyboardPanel::jumpTo);
            List<?> buttons = controlsButtons.get();
            if (buttons != null && previousHeight != conflictHeight()) placeOptions(screen, buttons);
            return handled;
        }
        if (!menuHit(x, y)) return false;
        GuiSlot list = controlsList.get();
        Minecraft.getMinecraft().displayGuiScreen(new FullKeyboard(screen, list == null ? 0 : list.getAmountScrolled()));
        return true;
    }

    private static boolean clickPanel(KeyboardBounds bounds, int x, int y, java.util.function.Consumer<KeyBinding> jump) {
        if (x < bounds.left || x >= bounds.right() || y < bounds.top || y >= bounds.bottom() + conflictHeight()) return false;
        if (y >= bounds.bottom()) {
            KeyBinding target = conflict.click(bounds, x, y);
            if (target != null) jump.accept(target);
            return true;
        }
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding[] bindings = mc.gameSettings.keyBindings;
        Key key = keyAt(bounds, x, y);
        if (key != null && !key.available()) return true;
        int code = key == null ? mouseAt(bounds, x, y) : key.code;
        if (code == KEY_NONE) {
            int previousPage = otherPage;
            code = otherKeys(mc.fontRenderer, bindings, bounds, x, y, false);
            if (code == KEY_NONE) return previousPage != otherPage;
        }
        Conflict selection = new Conflict(key, code);
        List<KeyBinding> matches = selection.bindings();
        conflict = matches.size() > 1 ? selection : null;
        if (matches.size() == 1) jump.accept(matches.get(0));
        return true;
    }

    private static int conflictHeight() { return conflict == null ? 0 : CONFLICT_HEIGHT; }

    private static final class Conflict {
        final Key key;
        final int code;
        int page;

        Conflict(Key key, int code) {
            this.key = key;
            this.code = code;
        }

        List<KeyBinding> bindings() {
            List<KeyBinding> matches = new ArrayList<>();
            for (KeyBinding binding : Minecraft.getMinecraft().gameSettings.keyBindings) {
                if (key == null ? binding.getKeyCode() == code : key.matches(binding.getKeyCode())) matches.add(binding);
            }
            page = Math.min(page, (Math.max(1, matches.size()) - 1) / CONFLICT_ROWS);
            return matches;
        }

        void draw(FontRenderer font, KeyboardBounds bounds, int mouseX, int mouseY) {
            List<KeyBinding> matches = bindings();
            int top = bounds.bottom();
            int right = bounds.right();
            int buttonLeft = right - 53;
            Gui.drawRect(bounds.left, top, right, top + CONFLICT_HEIGHT, settings.color(BACKGROUND));
            String title = key == null ? keyName(code) : key.name;
            font.drawString(font.trimStringToWidth(title, bounds.width - 66), bounds.left + 6, top + 4, settings.color(TEXT));
            if (matches.size() > CONFLICT_ROWS)
                drawLink(font, buttonLeft, top + 1, right - 23, (page + 1) + " ›", mouseX, mouseY);
            drawLink(font, right - 21, top + 1, right - 4, "×", mouseX, mouseY);
            for (int row = 0; row < CONFLICT_ROWS; row++) {
                int index = page * CONFLICT_ROWS + row;
                if (index >= matches.size()) break;
                int y = top + CONFLICT_HEADER + row * CONFLICT_ROW_HEIGHT;
                String name = I18n.format(matches.get(index).getKeyDescription());
                font.drawString(font.trimStringToWidth(name, buttonLeft - bounds.left - 12),
                    bounds.left + 6, y + 3, settings.color(TEXT));
                drawLink(font, buttonLeft, y, right - 4, I18n.format(LANG + "jump"), mouseX, mouseY);
            }
        }

        KeyBinding click(KeyboardBounds bounds, int x, int y) {
            List<KeyBinding> matches = bindings();
            int offset = y - bounds.bottom();
            int right = bounds.right();
            if (offset < CONFLICT_HEADER) {
                if (linkHit(right - 21, 1, right - 4, x, offset)) conflict = null;
                else if (matches.size() > CONFLICT_ROWS && linkHit(right - 53, 1, right - 23, x, offset))
                    page = (page + 1) % ((matches.size() + CONFLICT_ROWS - 1) / CONFLICT_ROWS);
                return null;
            }
            int row = (offset - CONFLICT_HEADER) / CONFLICT_ROW_HEIGHT;
            int index = page * CONFLICT_ROWS + row;
            return index < matches.size() && linkHit(right - 53, CONFLICT_HEADER + row * CONFLICT_ROW_HEIGHT,
                right - 4, x, offset) ? matches.get(index) : null;
        }
    }

    private static boolean linkHit(int left, int top, int right, int x, int y) {
        return x >= left && x < right && y >= top && y < top + CONFLICT_ROW_HEIGHT - 2;
    }

    private static void drawLink(FontRenderer font, int left, int top, int right, String label, int x, int y) {
        boolean over = linkHit(left, top, right, x, y);
        Gui.drawRect(left, top, right, top + CONFLICT_ROW_HEIGHT - 2, settings.color(over ? HOVER : OTHER));
        font.drawString(label, left + (right - left - font.getStringWidth(label)) / 2, top + 3,
            settings.color(over ? BACKGROUND : TEXT));
    }

    private static int color(int count) {
        return settings.color(count == 0 ? FREE : count == 1 ? ASSIGNED : CONFLICT);
    }

    private static int legend(FontRenderer font, int x, int y, KeyboardSettings.Tone tone) {
        String text = tone.label();
        Gui.drawRect(x, y, x + 7, y + 7, settings.color(tone));
        font.drawString(text, x + 10, y, settings.color(TEXT));
        return x + 20 + font.getStringWidth(text);
    }

    private static void drawTooltip(GuiScreen screen, FontRenderer font, Key key, int otherCode,
            KeyBinding[] bindings, int mouseX, int mouseY) {
        List<String> lines = new ArrayList<>();
        lines.add(key == null ? keyName(otherCode) : key.name);
        boolean available = key == null || key.available();
        if (!available) lines.add(I18n.format(LANG + "unavailable"));
        int matches = 0;
        if (available) for (KeyBinding binding : bindings) {
            int code = binding.getKeyCode();
            if (key == null ? code != otherCode : !key.matches(code)) continue;
            if (matches++ < 6) lines.add(I18n.format(binding.getKeyDescription()));
        }
        if (available && matches == 0) lines.add(I18n.format(LANG + "free"));
        if (matches > 6) lines.add("+" + (matches - 6));
        int width = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = font.trimStringToWidth(lines.get(i), screen.width - 12);
            lines.set(i, line);
            width = Math.max(width, font.getStringWidth(line));
        }
        int height = lines.size() * 10 + 6;
        int x = Math.min(mouseX + 10, screen.width - width - 8);
        int y = Math.min(mouseY + 10, screen.height - height - 2);
        Gui.drawRect(x, y, x + width + 6, y + height, settings.color(TOOLTIP));
        for (int i = 0; i < lines.size(); i++) {
            // ライトのテーマは明るい面に暗い文字を置くため、影を付けません。
            if (settings.textShadow()) font.drawStringWithShadow(lines.get(i), x + 3, y + 3 + i * 10, settings.color(TEXT));
            else font.drawString(lines.get(i), x + 3, y + 3 + i * 10, settings.color(TEXT));
        }
    }

    private static final class FullKeyboard extends GuiScreen {
        private final GuiControls parent;
        private final int scroll;
        FullKeyboard(GuiControls parent, int scroll) { this.parent = parent; this.scroll = scroll; }
        private KeyboardBounds bounds() {
            return new KeyboardBounds(0, width, 0, height - 32 - conflictHeight(), Integer.MAX_VALUE, true);
        }

        @Override @SuppressWarnings("unchecked") public void initGui() {
            buttonList.add(new GuiButton(0, width / 2 - 75, height - 28, 150, 20, I18n.format("gui.back")));
        }
        @Override protected void actionPerformed(GuiButton button) { back(); }
        @Override protected void keyTyped(char character, int key) {
            if (key == KEY_ESCAPE) back();
        }
        private void back() {
            mc.displayGuiScreen(parent);
            GuiSlot list = controlsList.get();
            if (mc.currentScreen == parent && list != null) list.scrollBy(scroll);
        }
        @Override protected void mouseClicked(int x, int y, int button) {
            if (button != 0 || !clickPanel(bounds(), x, y, target -> {
                Conflict selection = conflict;
                back();
                if (mc.currentScreen == parent) {
                    conflict = selection;
                    List<?> buttons = controlsButtons.get();
                    if (selection != null && buttons != null) placeOptions(parent, buttons);
                    jumpTo(target);
                }
            })) super.mouseClicked(x, y, button);
        }
        @Override public void drawScreen(int x, int y, float ticks) {
            drawDefaultBackground();
            super.drawScreen(x, y, ticks);
            drawPanel(this, bounds(), x, y);
        }
    }

    private static boolean positionalKeyCodes() {
        try {
            Class.forName("org.lwjglx.input.KeyCodes", false, JapaneseKeyboardPanel.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError exception) {
            return false;
        }
    }

    // 表示名からJIS配列のキーのコードを返します。見つからなければ-1を返します。
    static int japaneseKeyCode(boolean positional, String name) {
        for (Key key : createKeys(positional)) if (key.name.equals(name)) return key.code;
        return -1;
    }

    static int[] japaneseKeyAliases(boolean positional, String name) {
        for (Key key : createKeys(positional)) if (key.name.equals(name)) return key.aliases.clone();
        return null;
    }

    static List<int[]> japaneseKeyCodes(boolean positional) {
        List<int[]> codes = new ArrayList<>();
        for (Key key : createKeys(positional)) {
            int[] all = new int[key.aliases.length + 1];
            all[0] = key.code;
            System.arraycopy(key.aliases, 0, all, 1, key.aliases.length);
            codes.add(all);
        }
        return codes;
    }

    private static List<Key> createKeys(boolean positional) {
        if (positional) return createPositionalKeys();
        List<Key> keys = new ArrayList<>();
        row(keys, 0, 0, key(KEY_ESCAPE, "Esc", 5));
        row(keys, 0, 8, letters("F1 F2 F3 F4", KEY_F1, KEY_F2, KEY_F3, KEY_F4));
        row(keys, 0, 26, letters("F5 F6 F7 F8", KEY_F5, KEY_F6, KEY_F7, KEY_F8));
        row(keys, 0, 44, letters("F9 F10 F11 F12", KEY_F9, KEY_F10, KEY_F11, KEY_F12));
        row(keys, 1, 0, key(KEY_KANJI, 4, "半角/全角"));
        row(keys, 1, 4, letters("1 2 3 4 5 6 7 8 9 0 -", KEY_1, KEY_2, KEY_3, KEY_4, KEY_5,
            KEY_6, KEY_7, KEY_8, KEY_9, KEY_0, KEY_MINUS));
        // Windows版のLWJGLが返すコードと、日本語記号用の別コードを同じキーに対応させます。
        row(keys, 1, 48, key(KEY_APOSTROPHE, 4, "^", KEY_CIRCUMFLEX),
            key(KEY_BACKSLASH, 4, "¥", KEY_YEN), key(KEY_BACK, 4, "Backspace"));
        row(keys, 2, 0, key(KEY_TAB, "Tab", 6));
        row(keys, 2, 6, letters("Q W E R T Y U I O P", KEY_Q, KEY_W, KEY_E, KEY_R, KEY_T, KEY_Y, KEY_U, KEY_I, KEY_O, KEY_P));
        row(keys, 2, 46, key(KEY_GRAVE, 4, "@", KEY_AT), key(KEY_LBRACKET, "[", 4),
            new Key(KEY_RETURN, 6, 2, "Enter"));
        row(keys, 3, 0, key(KEY_CAPITAL, 6, "Caps Lock"));
        row(keys, 3, 6, letters("A S D F G H J K L", KEY_A, KEY_S, KEY_D, KEY_F, KEY_G, KEY_H, KEY_J, KEY_K, KEY_L));
        row(keys, 3, 42, key(KEY_EQUALS, ";", 4), key(KEY_SEMICOLON, 4, ":", KEY_COLON),
            key(KEY_RBRACKET, "]", 4));
        row(keys, 4, 0, key(KEY_LSHIFT, 9, "左 Shift"));
        row(keys, 4, 9, letters("Z X C V B N M , . /", KEY_Z, KEY_X, KEY_C, KEY_V, KEY_B, KEY_N, KEY_M, KEY_COMMA, KEY_PERIOD, KEY_SLASH));
        row(keys, 4, 49, key(KEY_UNDERLINE, "\\", 4), key(KEY_RSHIFT, 7, "右 Shift"));
        row(keys, 5, 0, key(KEY_LCONTROL, 5, "左 Ctrl"), key(KEY_LMETA, 5, "左 Win"),
            key(KEY_LMENU, 5, "左 Alt"), key(KEY_NOCONVERT, "無変換", 7),
            key(KEY_SPACE, "Space", 13), key(KEY_CONVERT, "変換", 6),
            key(KEY_KANA, 6, "カタカナ/ひらがな"), key(KEY_RMENU, 4, "右 Alt"),
            key(KEY_APPS, 4, "Menu"), key(KEY_RCONTROL, 5, "右 Ctrl"));

        row(keys, 0, 62, key(KEY_SYSRQ, 4, "Print Screen"),
            key(KEY_SCROLL, 4, "Scroll Lock"), key(KEY_PAUSE, 4, "Pause"));
        row(keys, 1, 62, key(KEY_INSERT, 4, "Insert"), key(KEY_HOME, 4, "Home"),
            key(KEY_PRIOR, 4, "Page Up"));
        row(keys, 2, 62, key(KEY_DELETE, 4, "Delete"), key(KEY_END, "End", 4),
            key(KEY_NEXT, 4, "Page Down"));
        row(keys, 4, 66, key(KEY_UP, "↑", 4));
        row(keys, 5, 62, letters("← ↓ →", KEY_LEFT, KEY_DOWN, KEY_RIGHT));

        row(keys, 1, 76, key(KEY_NUMLOCK, 4, "Num Lock"), numpad(KEY_DIVIDE, "/"),
            numpad(KEY_MULTIPLY, "*"), numpad(KEY_SUBTRACT, "-"));
        row(keys, 2, 76, numpad(KEY_NUMPAD7, "7"), numpad(KEY_NUMPAD8, "8"), numpad(KEY_NUMPAD9, "9"),
            new Key(KEY_ADD, 4, 2, "Num +"));
        row(keys, 3, 76, numpad(KEY_NUMPAD4, "4"), numpad(KEY_NUMPAD5, "5"), numpad(KEY_NUMPAD6, "6"));
        row(keys, 4, 76, numpad(KEY_NUMPAD1, "1"), numpad(KEY_NUMPAD2, "2"), numpad(KEY_NUMPAD3, "3"),
            new Key(KEY_NUMPADENTER, 4, 2, "Num Enter"));
        row(keys, 5, 76, key(KEY_NUMPAD0, 8, "Num 0"), numpad(KEY_DECIMAL, "."));
        return keys;
    }

    // lwjgl3ify(SDL)はUS配列で同じ位置にあるキーのコードを返します。ろ・無変換・変換・カタカナ/ひらがなは
    // コードが0になりゲームで使えないため、KEY_NONEとして割り当て不可で表示します。
    private static List<Key> createPositionalKeys() {
        List<Key> keys = new ArrayList<>();
        for (Key key : createKeys(false)) {
            int code = positionalCode(key.name, key.code);
            keys.add(position(new Key(code, key.width, key.rows, key.name), key));
        }
        return keys;
    }

    private static int positionalCode(String name, int code) {
        switch (name) {
            case "半角/全角": return KEY_GRAVE;
            case "^": return KEY_EQUALS;
            case "¥": return KEY_YEN;
            case "@": return KEY_LBRACKET;
            case "[": return KEY_RBRACKET;
            case ";": return KEY_SEMICOLON;
            case ":": return KEY_APOSTROPHE;
            case "]": return KEY_BACKSLASH;
            case "\\": case "無変換": case "変換": case "カタカナ/ひらがな": return KEY_NONE;
            default: return code;
        }
    }

    private static Key position(Key key, Key source) {
        key.x = source.x;
        key.row = source.row;
        return key;
    }

    private static List<Key> createEnglishKeys() {
        List<Key> keys = new ArrayList<>();
        // ファンクションキー、カーソルキー、テンキーは共通の位置を使います。
        for (Key key : JAPANESE) if (key.row == 0 || key.x >= 62) keys.add(key);
        row(keys, 1, 0, letters("` 1 2 3 4 5 6 7 8 9 0 - =", KEY_GRAVE, KEY_1, KEY_2, KEY_3,
            KEY_4, KEY_5, KEY_6, KEY_7, KEY_8, KEY_9, KEY_0, KEY_MINUS, KEY_EQUALS));
        row(keys, 1, 52, key(KEY_BACK, "Backspace", 8));
        row(keys, 2, 0, key(KEY_TAB, "Tab", 6));
        row(keys, 2, 6, letters("Q W E R T Y U I O P [ ]", KEY_Q, KEY_W, KEY_E, KEY_R, KEY_T, KEY_Y,
            KEY_U, KEY_I, KEY_O, KEY_P, KEY_LBRACKET, KEY_RBRACKET));
        row(keys, 2, 54, key(KEY_BACKSLASH, "\\", 6));
        row(keys, 3, 0, key(KEY_CAPITAL, "Caps Lock", 7));
        row(keys, 3, 7, letters("A S D F G H J K L ; '", KEY_A, KEY_S, KEY_D, KEY_F, KEY_G, KEY_H,
            KEY_J, KEY_K, KEY_L, KEY_SEMICOLON, KEY_APOSTROPHE));
        row(keys, 3, 51, key(KEY_RETURN, "Enter", 9));
        row(keys, 4, 0, key(KEY_LSHIFT, "Left Shift", 9));
        row(keys, 4, 9, letters("Z X C V B N M , . /", KEY_Z, KEY_X, KEY_C, KEY_V, KEY_B, KEY_N, KEY_M,
            KEY_COMMA, KEY_PERIOD, KEY_SLASH));
        row(keys, 4, 49, key(KEY_RSHIFT, "Right Shift", 11));
        row(keys, 5, 0, key(KEY_LCONTROL, "Left Ctrl", 5), key(KEY_LMETA, "Left Win", 5),
            key(KEY_LMENU, "Left Alt", 5), key(KEY_SPACE, "Space", 25), key(KEY_RMENU, "Right Alt", 5),
            key(KEY_RMETA, "Right Win", 5), key(KEY_APPS, "Menu", 5), key(KEY_RCONTROL, "Right Ctrl", 5));
        return keys;
    }

    private static String[] createNames(List<Key> keys) {
        String[] names = new String[Keyboard.KEYBOARD_SIZE];
        for (Key key : keys) {
            if (!key.available()) continue;
            names[key.code] = key.name;
            for (int alias : key.aliases) names[alias] = key.name;
        }
        return names;
    }

    private static Key numpad(int code, String label) {
        return key(code, 4, "Num " + label);
    }

    private static Key key(int code, String name, int width) {
        return key(code, width, name);
    }

    private static Key key(int code, int width, String name, int... aliases) {
        return new Key(code, width, 1, name, aliases);
    }

    private static Key[] letters(String labels, int... codes) {
        String[] parts = labels.split(" ");
        Key[] keys = new Key[codes.length];
        for (int i = 0; i < codes.length; i++) keys[i] = key(codes[i], parts[i], 4);
        return keys;
    }

    private static void row(List<Key> keys, int row, int x, Key... entries) {
        for (Key key : entries) {
            key.x = x;
            key.row = row;
            keys.add(key);
            x += key.width;
        }
    }

    private static final class Key {
        final int code, width, rows;
        final String name;
        final int[] aliases;
        int x, row;

        Key(int code, int width, int rows, String name, int... aliases) {
            this.code = code;
            this.width = width;
            this.rows = rows;
            this.name = name;
            this.aliases = aliases;
        }

        boolean available() { return code != KEY_NONE; }

        int count(int[] counts) {
            int total = counts[code];
            for (int alias : aliases) total += counts[alias];
            return total;
        }

        boolean matches(int binding) {
            if (!available()) return false;
            if (binding == code) return true;
            for (int alias : aliases) if (binding == alias) return true;
            return false;
        }
    }
}
