package jp.yellowmqo.clientfeatures.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.SpeedUnit;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Tone;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

final class WorldInfoScreen extends SettingsScreen {
    static final String ROUTE = "Mini F3/World Info";
    static final int ENABLED = 1, SCALE = 2, PLACEMENT = 3, APPEARANCE = 4, UNIT = 5;
    static final int SHADOW = 6, BACKGROUND = 7, BACKGROUND_COLOR = 8, LINE_FIRST = 20, COLOR_FIRST = 40;
    static final int CLOCK_PATTERN = 9, COORDINATE_PATTERN = 13;
    static final int NUMBER_MENU = 10, NUMBER_FIRST = 60;
    static final int LINE_GAP = 11, HORIZONTAL_PADDING = 12;
    static final String NUMBER_ROUTE = ROUTE + "/numbers";
    private static final Tone[] TONES = Tone.values();
    static final int NUMBER_COUNT = TONES.length;
    private static final int BACK = 90, DONE = 200, DISCARD = 201;
    // タブ(下端28)の下に8 pxの余白を空けて有効・無効を置き、その下から設定行を並べます。
    private static final int TOGGLE_Y = 36, TOP = 62, ROW_HEIGHT = 23, LINE_START = 3;
    private static final Line[] LINES = Line.values();
    private static final String[] TREE_LABELS = {"メモリ使用量", "現実の時刻", "ワールドの時刻", "座標", "視点の向き",
        "方角", "TPS", "MSPT", "速度", "水平速度", "Ping"};
    private final MiniF3Screen parent;
    private final WorldInfoConfig draft = WorldInfoConfig.current().copy();
    private int first, lineScroll, reveal = -1;
    private boolean appearance;
    private boolean numberColors;
    private GuiButton speedUnit;
    private boolean unitsOpen;
    private final List<FormatField> formats = new ArrayList<FormatField>();

    WorldInfoScreen(MiniF3Screen parent) {
        this.parent = parent;
        WorldInfoConfig defaults = new WorldInfoConfig();
        settingStates = new SettingStates();
        settingStates.track(ENABLED, () -> draft.enabled, value -> draft.enabled = value, defaults.enabled);
        settingStates.hideStatuses(ENABLED);
        settingStates.track(SCALE, () -> draft.scale, value -> draft.scale = value, defaults.scale);
        settingStates.track(PLACEMENT, () -> draft.x, value -> draft.x = value, defaults.x);
        settingStates.track(PLACEMENT, () -> draft.y, value -> draft.y = value, defaults.y);
        settingStates.track(UNIT, () -> draft.speedUnit, value -> draft.speedUnit = value, defaults.speedUnit);
        settingStates.track(CLOCK_PATTERN, () -> draft.clockPattern, value -> draft.clockPattern = value, defaults.clockPattern);
        settingStates.track(COORDINATE_PATTERN, () -> draft.coordinatePattern, value -> draft.coordinatePattern = value,
            defaults.coordinatePattern);
        settingStates.track(SHADOW, () -> draft.textShadow, value -> draft.textShadow = value, defaults.textShadow);
        settingStates.track(BACKGROUND, () -> draft.background, value -> draft.background = value, defaults.background);
        settingStates.track(BACKGROUND_COLOR, () -> draft.backgroundColor, value -> draft.backgroundColor = value, defaults.backgroundColor);
        settingStates.track(LINE_GAP, () -> draft.lineGap, value -> draft.lineGap = value, defaults.lineGap);
        settingStates.track(HORIZONTAL_PADDING, () -> draft.horizontalPadding, value -> draft.horizontalPadding = value, defaults.horizontalPadding);
        for (Line line : LINES) {
            settingStates.track(LINE_FIRST + line.ordinal(), () -> draft.visible(line), value -> draft.setVisible(line, value), defaults.visible(line));
            settingStates.track(COLOR_FIRST + line.ordinal(), () -> draft.color(line), value -> draft.setColor(line, value), defaults.color(line));
        }
        for (Tone tone : TONES) {
            settingStates.track(NUMBER_FIRST + tone.ordinal(), () -> draft.numberColor(tone), value -> draft.setNumberColor(tone, value),
                WorldInfoConfig.defaultNumberColor(tone));
        }
    }

    WorldInfoConfig draft() { return draft; }
    void syncColors(int rgb) {
        for (Line line : LINES) draft.setColor(line, rgb);
        SettingsSession.discardWorldInfoColors(this);
    }
    boolean appearance() { return appearance; }
    @Override protected String[] pageRoutes() { return new String[] {ROUTE, ROUTE + "/appearance", NUMBER_ROUTE}; }
    boolean numberColors() { return numberColors; }
    void selectAppearance(boolean value) { selectPage(value, false); }
    void selectNumberColors() { selectPage(false, true); }
    private void selectPage(boolean nextAppearance, boolean nextNumbers) {
        if (appearance == nextAppearance && numberColors == nextNumbers) return;
        if (!appearance && !numberColors) lineScroll = first;
        appearance = nextAppearance;
        numberColors = nextNumbers;
        first = appearance || numberColors ? 0 : lineScroll;
        if (mc != null) initGui();
    }
    @Override public GuiScreen settingsParent() { return parent; }
    @Override public void validateDraft() {
        if (!WorldInfoConfig.validClockPattern(draft.clockPattern)) {
            throw new IllegalStateException(I18n.format("gui.minif3.clock_pattern_invalid"));
        }
        if (!WorldInfoConfig.validCoordinatePattern(draft.coordinatePattern)) {
            throw new IllegalStateException(I18n.format("gui.minif3.coordinate_pattern_invalid"));
        }
    }
    @Override public void applyDraft() { if (settingStates.dirty()) draft.apply(); }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        unitsOpen = false;
        speedUnit = null;
        if (formats.stream().anyMatch(FormatField::focused)) Keyboard.enableRepeatEvents(false);
        formats.clear();
        if (reveal >= 0) {
            first = firstToReveal(reveal);
            reveal = -1;
        }
        first = Math.min(first, rows() - visibleRows());
        int left = settingsLeft(), right = settingsRightColumn(), half = settingsColumnWidth();
        if (appearance) {
            add(toggle(SHADOW, left, rowY(0), half, I18n.format("gui.minif3.shadow"), draft.textShadow));
            add(toggle(BACKGROUND, right, rowY(0), half, I18n.format("gui.minif3.background"), draft.background));
            add(new ColorButton(BACKGROUND_COLOR, left, rowY(1), half, I18n.format("gui.minif3.background_color"), draft.backgroundColor, true));
            addSlider(LINE_GAP, left, rowY(2), half, 0, WorldInfoConfig.MAX_SPACING, draft.lineGap,
                "gui.minif3.line_gap", value -> draft.lineGap = value);
            addSlider(HORIZONTAL_PADDING, right, rowY(2), half, 0, WorldInfoConfig.MAX_SPACING, draft.horizontalPadding,
                "gui.minif3.horizontal_padding", value -> draft.horizontalPadding = value);
            addBack(3);
        } else if (numberColors) {
            for (int i = 0; i < NUMBER_COUNT; i++) {
                int x = i % 2 == 0 ? left : right;
                add(new ColorButton(NUMBER_FIRST + i, x, rowY(i / 2), half, toneLabel(TONES[i]), draft.numberColor(TONES[i])));
            }
            addBack(numberRows());
        } else {
            addSlider(SCALE, left, rowY(0), half, 50, 200, draft.scale, "gui.minif3.scale", value -> draft.scale = value);
            boolean inWorld = mc != null && mc.theWorld != null && mc.thePlayer != null;
            GuiButton layout = new GuiButton(PLACEMENT, right, rowY(0), half, 20,
                I18n.format(inWorld ? "gui.minif3.edit_layout" : "gui.minif3.layout_unavailable"));
            layout.enabled = inWorld;
            add(layout);
            add(new GuiButton(APPEARANCE, left + 10, rowY(1), half - 10, 20, I18n.format("gui.minif3.appearance")));
            add(new GuiButton(NUMBER_MENU, right + 10, rowY(1), half - 10, 20, I18n.format("gui.minif3.number_colors")));
            speedUnit = new GuiButton(UNIT, right, rowY(unitRow()), half, 20, unitLabel());
            add(speedUnit);
            addFormat(CLOCK_PATTERN, right, half, Line.CLOCK, "gui.minif3.clock_pattern", "HH:mm:ss / h:mm a",
                () -> draft.clockPattern, value -> draft.clockPattern = value, WorldInfoConfig::validClockPattern);
            addFormat(COORDINATE_PATTERN, right, half, Line.COORDINATES, "gui.minif3.coordinate_pattern", "{x}, {y:1}, {z:2}",
                () -> draft.coordinatePattern, value -> draft.coordinatePattern = value, WorldInfoConfig::validCoordinatePattern);
            for (Line line : LINES) {
                int id = line.ordinal();
                int y = rowY(lineRow(line));
                add(toggle(LINE_FIRST + id, left, y, half, label(line), draft.visible(line)));
                add(new ColorButton(COLOR_FIRST + id, right, y, half, I18n.format("gui.minif3.text_color"), draft.color(line)));
            }
        }
        for (Object value : buttonList) {
            GuiButton control = (GuiButton) value;
            control.visible = control.yPosition >= TOP && control.yPosition < TOP + visibleRows() * ROW_HEIGHT;
        }
        addSettingTabs(MiniF3Screen.FRAME_TAB, 1, 0, parent::tabHasPending, "FrameScope", "World Info");
        add(toggle(ENABLED, left, TOGGLE_Y, settingsWidth(), I18n.format("gui.minif3.info_toggle"), draft.enabled));
        add(new GuiButton(DONE, left, height - 28, half, 20, I18n.format("gui.clientfeatures.done")));
        add(new GuiButton(DISCARD, right, height - 28, half, 20, I18n.format("gui.clientfeatures.discard")));
        installSettings(DONE, DISCARD, false);
        addSliderSteps(SCALE, 1);
        addSliderSteps(LINE_GAP, 1);
        addSliderSteps(HORIZONTAL_PADDING, 1);
        for (FormatField field : formats) field.initInput();
        for (Object value : buttonList) if (value instanceof SettingResetButton) {
            GuiButton reset = (GuiButton) value;
            reset.visible = ((SettingResetButton) reset).setting == ENABLED
                || reset.yPosition >= TOP && reset.yPosition < TOP + visibleRows() * ROW_HEIGHT;
        }
    }

    private static ToggleButton toggle(int id, int x, int y, int width, String label, boolean active) {
        String state = I18n.format(active ? "gui.minif3.enabled" : "gui.minif3.disabled");
        return new ToggleButton(id, x, y, width, label.isEmpty() ? state : label + "  " + state, active ? state : "");
    }
    @SuppressWarnings("unchecked") private void add(GuiButton button) { buttonList.add(button); }
    private void addSlider(int id, int x, int y, int width, int min, int max, int value, String label, java.util.function.IntConsumer changed) {
        SettingsSlider slider = new SettingsSlider(id, x, y, width, min, max, value, control -> {
            changed.accept(control.getValueInt());
            control.displayString = I18n.format(label, control.getValueInt());
        });
        slider.displayString = I18n.format(label, value);
        add(slider);
    }
    private void addBack(int row) {
        int buttonWidth = (settingsColumnWidth() + 12) & ~1;
        add(new GuiButton(BACK, (width - buttonWidth) / 2, rowY(row) + 8, buttonWidth, 20, I18n.format("gui.minif3.back_to_info")));
    }
    private int rowY(int row) { return TOP + (row - first) * ROW_HEIGHT; }
    private static int lineRow(Line line) {
        int ordinal = line.ordinal();
        return LINE_START + ordinal + (ordinal > Line.CLOCK.ordinal() ? 1 : 0) + (ordinal > Line.COORDINATES.ordinal() ? 1 : 0)
            + (ordinal > Line.HORIZONTAL_SPEED.ordinal() ? 1 : 0);
    }
    private static int unitRow() { return lineRow(Line.HORIZONTAL_SPEED) + 1; }
    private static int numberRows() { return (NUMBER_COUNT + 1) / 2; }
    private int rows() { return numberColors ? numberRows() + 1 : appearance ? 4 : LINE_START + LINES.length + 3; }
    private int visibleRows() { return Math.max(1, Math.min(rows(), (height - 62 - TOP) / ROW_HEIGHT)); }
    private void scroll(int row) {
        int next = Math.max(0, Math.min(rows() - visibleRows(), row));
        if (next != first) { first = next; initGui(); }
    }
    private int firstToReveal(int id) {
        int row = id >= NUMBER_FIRST ? (id - NUMBER_FIRST) / 2
            : id >= COLOR_FIRST ? lineRow(LINES[id - COLOR_FIRST]) : id >= LINE_FIRST ? lineRow(LINES[id - LINE_FIRST])
            : id == UNIT ? unitRow() : id == CLOCK_PATTERN ? lineRow(Line.CLOCK) + 1
            : id == COORDINATE_PATTERN ? lineRow(Line.COORDINATES) + 1
            : appearance ? (id == LINE_GAP || id == HORIZONTAL_PADDING ? 2 : id == BACKGROUND_COLOR ? 1 : 0) : id == APPEARANCE ? 1 : 0;
        return Math.max(0, Math.min(rows() - visibleRows(), row));
    }
    @Override protected void revealSetting(int id) {
        if (id < ENABLED) return;
        if (mc == null) { reveal = id; return; }
        scroll(firstToReveal(id));
    }

    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        if (!appearance && !numberColors) {
            if (first <= LINE_START - 1 && LINE_START - 1 < first + visibleRows()) {
                drawString(fontRendererObj, I18n.format("gui.minif3.lines"), settingsLeft() + 10, rowY(LINE_START - 1) + 6, 0xD1D1D1);
            }
        }
        if (visibleRows() < rows()) {
            int right = settingsLeft() + settingsWidth() + 2, track = visibleRows() * ROW_HEIGHT;
            int thumb = Math.max(8, visibleRows() * track / rows());
            int top = TOP + first * (track - thumb) / (rows() - visibleRows());
            drawRect(right, TOP, right + 2, TOP + track, 0x665F5F5F);
            drawRect(right, top, right + 2, top + thumb, 0xFFB2B2B2);
        }
        super.drawSettingsScreen(x, y, ticks);
        for (FormatField field : formats) field.drawInput();
        if (unitsOpen) drawUnits(x, y);
    }

    @Override protected void actionPerformed(GuiButton button) {
        int id = button.id;
        if (button instanceof cpw.mods.fml.client.config.GuiSlider) return;
        switch (id) {
            case ENABLED: draft.enabled = !draft.enabled; break;
            case MiniF3Screen.FRAME_TAB: parent.openTab(this, id); return;
            case PLACEMENT: parent.editLayout(this); return;
            case APPEARANCE: selectAppearance(true); return;
            case NUMBER_MENU: selectNumberColors(); return;
            case UNIT: unitsOpen = !unitsOpen; speedUnit.displayString = unitLabel(); return;
            case SHADOW: draft.textShadow = !draft.textShadow; break;
            case BACKGROUND: draft.background = !draft.background; break;
            case BACKGROUND_COLOR: mc.displayGuiScreen(colorSettings(null)); return;
            case BACK: selectAppearance(false); return;
            case DONE: if (completeSettings()) parent.returnFrom(this); return;
            case DISCARD:
                restoreSettings();
                SettingsSession.discardRetained(this);
                parent.returnFrom(this);
                return;
            default:
                if (id >= NUMBER_FIRST && id < NUMBER_FIRST + NUMBER_COUNT) {
                    mc.displayGuiScreen(numberColorSettings(id - NUMBER_FIRST)); return;
                }
                if (id >= COLOR_FIRST && id < COLOR_FIRST + LINES.length) {
                    mc.displayGuiScreen(colorSettings(LINES[id - COLOR_FIRST])); return;
                }
                if (id < LINE_FIRST || id >= LINE_FIRST + LINES.length) return;
                Line line = LINES[id - LINE_FIRST];
                draft.setVisible(line, !draft.visible(line));
        }
        initGui();
    }

    @Override protected void keyTyped(char character, int key) {
        if (unitsOpen) {
            if (key == Keyboard.KEY_ESCAPE) closeUnits();
            return;
        }
        for (FormatField field : formats) {
            if (!field.focused()) continue;
            if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_RETURN || key == Keyboard.KEY_TAB) {
                field.input.setFocused(false);
                Keyboard.enableRepeatEvents(false);
                return;
            }
            if (field.input.textboxKeyTyped(character, key)) {
                field.write.accept(field.input.getText());
                field.updateInputColor();
                globalError("");
                return;
            }
        }
        if (key == Keyboard.KEY_ESCAPE) {
            if (appearance || numberColors) selectAppearance(false);
            else parent.returnFrom(this);
        } else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) scroll(first + (key == Keyboard.KEY_UP ? -1 : 1));
        else if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) scroll(first + (key == Keyboard.KEY_PRIOR ? -visibleRows() : visibleRows()));
        else super.keyTyped(character, key);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        if (mc.currentScreen != this || isNavigationPointer() || Mouse.isButtonDown(0) || unitsOpen) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scroll(first + (wheel > 0 ? -1 : 1));
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (button == 0 && unitsOpen) {
            int row = y - unitsTop();
            if (x >= speedUnit.xPosition && x < speedUnit.xPosition + speedUnit.width
                    && row >= 0 && row < SpeedUnit.values().length * 18) draft.speedUnit = SpeedUnit.values()[row / 18];
            closeUnits();
            return;
        }
        boolean focused = false;
        for (FormatField field : formats) if (field.input != null) {
            field.input.mouseClicked(x, y, button);
            focused |= field.focused();
        }
        Keyboard.enableRepeatEvents(focused);
        if (button != 0 || !focused) super.mouseClicked(x, y, button);
    }
    @Override public void updateScreen() {
        for (FormatField field : formats) if (field.input != null) {
            field.input.updateCursorCounter();
            // 日本語入力のMODは文字を欄へ直接書き込むことがあるため、中身も見ます。
            if (field.focused() && !field.input.getText().equals(field.read.get())) { field.write.accept(field.input.getText()); field.updateInputColor(); globalError(""); }
        }
    }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }

    private void addFormat(int id, int x, int width, Line line, String label, String example, Supplier<String> read,
            Consumer<String> write, Predicate<String> valid) {
        FormatField field = new FormatField(id, x, rowY(lineRow(line) + 1), width, label, example, read, write, valid);
        formats.add(field);
        add(field);
    }

    private final class FormatField extends GuiButton {
        private final String label, example;
        private final Supplier<String> read;
        private final Consumer<String> write;
        private final Predicate<String> valid;
        private GuiTextField input;

        FormatField(int id, int x, int y, int width, String label, String example, Supplier<String> read,
                Consumer<String> write, Predicate<String> valid) {
            super(id, x, y, width, 20, "");
            this.label = label;
            this.example = example;
            this.read = read;
            this.write = write;
            this.valid = valid;
        }
        void initInput() {
            if (!visible || fontRendererObj == null) return;
            TextFocus.release(input);
            input = new GuiTextField(fontRendererObj, xPosition + 1, yPosition + 1, width - 2, 18);
            input.setMaxStringLength(WorldInfoConfig.MAX_PATTERN_LENGTH);
            input.setText(read.get());
            updateInputColor();
        }
        boolean focused() { return input != null && input.isFocused(); }
        void updateInputColor() { input.setTextColor(valid.test(read.get()) ? 0xE0E0E0 : 0xFF7777); }
        void drawInput() {
            if (input == null) return;
            int left = settingsLeft() + 10;
            drawString(fontRendererObj, I18n.format(label), left, yPosition + 1, 0xFFFFFF);
            drawString(fontRendererObj, example, left, yPosition + 11, 0xAAAAAA);
            input.drawTextBox();
        }
        @Override public void drawButton(net.minecraft.client.Minecraft mc, int x, int y) {}
    }
    @Override protected void drawSettingTooltip(int x, int y) {
        if (!unitsOpen) super.drawSettingTooltip(x, y);
    }
    private String unitLabel() { return I18n.format("gui.minif3.unit", draft.speedUnit.label) + (unitsOpen ? " ^" : " v"); }
    private int unitsTop() {
        int span = SpeedUnit.values().length * 18;
        return speedUnit.yPosition + speedUnit.height + span <= height - 62
            ? speedUnit.yPosition + speedUnit.height : speedUnit.yPosition - span;
    }
    private void closeUnits() {
        unitsOpen = false;
        speedUnit.displayString = unitLabel();
    }
    private void drawUnits(int mouseX, int mouseY) {
        SpeedUnit[] options = SpeedUnit.values();
        int left = speedUnit.xPosition, right = left + speedUnit.width, top = unitsTop();
        drawRect(left - 1, top - 1, right + 1, top + options.length * 18 + 1, 0xFF979797);
        for (int i = 0; i < options.length; i++) {
            int y = top + i * 18;
            boolean hover = mouseX >= left && mouseX < right && mouseY >= y && mouseY < y + 18;
            drawRect(left, y, right, y + 18, hover ? 0xFF535353 : options[i] == draft.speedUnit ? 0xFF393939 : 0xFF1C1C1C);
            drawString(fontRendererObj, options[i].label, left + 5, y + 5, 0xFFFFFF);
        }
    }

    ColorPicker colorSettings(Line line) {
        String key = line == null ? ROUTE + "/appearance/color" : ROUTE + "/color/" + line.key();
        ColorPicker retained = SettingsSession.retainedColor(key, this);
        return retained != null ? retained : new WorldInfoColorPicker(this, line).navigationKey(key);
    }
    ColorPicker numberColorSettings(int index) {
        String key = numberColorRoute(index);
        ColorPicker retained = SettingsSession.retainedColor(key, this);
        if (retained != null) return retained;
        Tone tone = TONES[index];
        return new WorldInfoColorPicker(this, null, NUMBER_FIRST + index, toneLabel(tone), false,
            draft.numberColor(tone), WorldInfoConfig.defaultNumberColor(tone), color -> draft.setNumberColor(tone, color))
            .navigationKey(key);
    }
    static String numberColorRoute(int index) { return NUMBER_ROUTE + "/" + index; }
    private static String toneLabel(Tone tone) {
        return I18n.format("gui.minif3.tone." + tone.name().toLowerCase(java.util.Locale.ROOT));
    }
    static String toneTreeLabel(int index) { return new String[] {"通常", "警告", "危険"}[index]; }
    static String label(Line line) { return I18n.format("gui.minif3.line." + line.key()); }
    static String treeLabel(Line line) { return TREE_LABELS[line.ordinal()]; }

    private static final class WorldInfoColorPicker extends ColorPicker {
        private static final int SYNC = 250;
        private final WorldInfoScreen info;
        private final Line line;
        private final int control;

        WorldInfoColorPicker(WorldInfoScreen info, Line line) {
            this(info, line, line == null ? BACKGROUND_COLOR : COLOR_FIRST + line.ordinal(),
                line == null ? I18n.format("gui.minif3.background_color") : I18n.format("gui.minif3.line_color", label(line)),
                line == null, line == null ? info.draft.backgroundColor : info.draft.color(line),
                line == null ? WorldInfoConfig.DEFAULT_BACKGROUND : 0xFFFFFF,
                color -> { if (line == null) info.draft.backgroundColor = color; else info.draft.setColor(line, color); });
        }
        WorldInfoColorPicker(WorldInfoScreen info, Line line, int control, String title, boolean background,
                int color, int fallback, java.util.function.IntConsumer accepted) {
            super(info, title, background, color, fallback, accepted);
            this.info = info;
            this.line = line;
            this.control = control;
        }
        @Override public java.util.Map<String, Object> draftValues() {
            return java.util.Collections.singletonMap(WorldInfoScreen.class.getName() + ":" + control + ":0", selectedColor());
        }
        @Override @SuppressWarnings("unchecked") public void initGui() {
            super.initGui();
            if (line == null) return;
            int third = (settingsWidth() - 36) / 3;
            for (Object entry : buttonList) {
                GuiButton button = (GuiButton) entry;
                if (button.id == DONE || button.id == DISCARD) {
                    button.width = third;
                    button.xPosition = button.id == DONE ? settingsLeft() + 10 : settingsLeft() + settingsWidth() - third;
                }
            }
            buttonList.add(new GuiButton(SYNC, settingsLeft() + 10 + (settingsWidth() - 10 - third) / 2, height - 28, third, 20, I18n.format("gui.minif3.sync_colors")));
        }
        @Override protected void actionPerformed(GuiButton button) {
            if (button.id != SYNC) { super.actionPerformed(button); return; }
            try {
                validateDraft();
                info.syncColors(selectedColor());
                mc.displayGuiScreen(info);
            } catch (IllegalStateException exception) { globalError(exception.getMessage()); }
        }
    }
}
