package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.awt.Color;
import java.util.Locale;
import java.util.function.IntConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;

public class ColorPicker extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {

    private static final int BUTTON_ALPHA = 50;
    private static final int BUTTON_DONE = 200;
    private static final int BUTTON_CANCEL = 201;
    private static final int TEMPLATE_ID_START = 1000;
    private static final int CHANNEL_STEP_FIRST = 1100, CHANNEL_STEP_WIDTH = 12, CHANNEL_STEP_SPACE = 30;
    private static final int HUE_WIDTH = 10;
    private static final int CHANNEL_FIELD_WIDTH = 34;
    private static final int CHANNEL_GROUP_GAP = 4;
    private static final int RGB_COUNT = 3;
    private static final int TEMPLATE_COLUMNS = 6;
    private static final int TEMPLATE_SIZE = 12;
    private static final int TEMPLATE_GAP = 3;
    private static final DragTarget[] CHANNELS = { DragTarget.RED, DragTarget.GREEN, DragTarget.BLUE,
        DragTarget.HUE, DragTarget.SATURATION, DragTarget.BRIGHTNESS };
    private static final int[] TEMPLATES = { 0xFFFFFF, 0xAAAAAA, 0x555555, 0x000000, 0xFF5555, 0xFFAA00, 0xFFFF55,
        0x55FF55, 0x55FFFF, 0x5555FF, 0xAA55FF, 0xFF55FF };

    private final GuiScreen parentScreen;
    private final String title;
    private final IntConsumer accepted;
    private final boolean background;
    private String navigationKey = "";
    public final String navigationKey() { return navigationKey; }
    public final String title() { return title; }
    public final ColorPicker navigationKey(String key) { navigationKey = key; inheritSavedValues(); return this; }
    /** 親画面の設定と対応させる値の名前です。経路だけでは決まらない(テーマごとに記憶する色など)ときに指定します。 */
    private String draftKey;
    public final ColorPicker draftKey(String key) { draftKey = key; return this; }

    private int color;
    private int initialColor;
    private boolean previewPublished;
    private float hue;
    private float saturation;
    private float brightness;
    private GuiTextField hexField;
    private final GuiTextField[] channelFields = new GuiTextField[CHANNELS.length];
    private GuiButton doneButton;
    private SettingsSlider alphaSlider;
    private boolean validInput = true;
    protected final int selectedColor() { return color; }
    @Override public void validateDraft() { if (!validInput) throw new IllegalStateException("色の入力を確認してください"); }
    public final void previewDraft() { accepted.accept(color); previewPublished = true; }
    final void discardPreview() { if (previewPublished) { accepted.accept(initialColor); previewPublished = false; } }
    @Override public void applyDraft() { accepted.accept(color); }
    @Override public java.util.Map<String, Object> draftValues() {
        java.util.Map<String, Object> values = new java.util.LinkedHashMap<String, Object>();
        String namespace = ""; int id = -1;
        if (draftKey != null) { values.put(draftKey, color); return values; }
        if (navigationKey.startsWith("DawnCanvas/rtm/color/")) {
            values.put(StartupSettings.class.getName() + ":4:" + (1 + Integer.parseInt(navigationKey.substring(navigationKey.lastIndexOf('/') + 1))), color);
            return values;
        } else if (navigationKey.startsWith("DawnCanvas/color/") || navigationKey.startsWith("DawnCanvas/memory/")) {
            namespace = StartupSettings.class.getName();
            id = (navigationKey.startsWith("DawnCanvas/color/") ? 10 : 20) + Integer.parseInt(navigationKey.substring(navigationKey.lastIndexOf('/') + 1));
        } else if (navigationKey.startsWith("FrameScope/0/")) {
            namespace = jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig.class.getName();
            id = navigationKey.endsWith("/background") ? 7 : 6;
        }
        if (id >= 0) values.put(namespace + ":" + id + ":0", color);
        return values;
    }
    private DragTarget dragTarget = DragTarget.NONE;
    private int titleTop;
    private int pickerLeft;
    private int pickerWidth;
    private int pickerTop;
    private int pickerHeight;
    private int hueLeft;
    private int templateTop;
    private int hexLabelTop;
    private int hexFieldTop;
    private int channelLeft;
    private int channelRowHeight;
    private int sliderWidth;
    private int sampleLeft;
    private int sampleTop;
    private int sampleWidth;
    private int sampleHeight;
    private int alphaTop;

    public ColorPicker(GuiScreen parent, String title, int color, IntConsumer accepted) {
        this(parent, title + "の色", false, color, accepted);
    }
    public ColorPicker(GuiScreen parent, String title, int color, int defaultColor, IntConsumer accepted) {
        this(parent, title + "の色", false, color, defaultColor, accepted);
    }

    // FrameScopeと起動画面から同じ画面を開き、対応する項目だけ不透明度を編集します。
    public ColorPicker(GuiScreen parentScreen, String title, boolean background, int initialColor, IntConsumer accepted) {
        this(parentScreen, title, background, initialColor, initialColor, accepted);
    }
    public ColorPicker(GuiScreen parentScreen, String title, boolean background, int initialColor, int defaultColor, IntConsumer accepted) {
        this.parentScreen = parentScreen;
        this.title = title;
        this.accepted = accepted;
        this.background = background;
        color = background ? initialColor : initialColor & 0xFFFFFF;
        this.initialColor = color;
        updateHsbFromColor();
        settingStates = new SettingStates();
        settingStates.manualResets(BUTTON_ALPHA);
        settingStates.track(-10, () -> color, value -> { color = value; updateHsbFromColor(); }, background ? defaultColor : defaultColor & 0xFFFFFF);
        // 不正な入力で数値へ反映されていない場合も、入力欄を元へ戻せるようにします。
        settingStates.track(-10, () -> hexField == null ? formatColor() : hexField.getText(), value -> {},
            String.format(Locale.ROOT, background ? "%08X" : "%06X", background ? defaultColor : defaultColor & 0xFFFFFF));
        for (int row = 0; row < RGB_COUNT; row++) {
            final int index = row;
            int shift = CHANNELS[row].shift;
            settingStates.track(-10, () -> channelFields[index] == null ? Integer.toString(color >> shift & 255)
                : channelFields[index].getText(), value -> {}, Integer.toString(defaultColor >> shift & 255));
        }
        settingStates.track(-10, () -> validInput, value -> {}, true);
        if (background) settingStates.track(BUTTON_ALPHA, () -> color >>> 24, value -> color = value << 24 | color & 0xFFFFFF, defaultColor >>> 24);
    }
    @Override protected void resetDraft(int id) {
        super.resetDraft(id); synchronizeAllFields();
    }
    final void resetFromParent() {
        resetDraft(ALL_SETTINGS); initialColor = color; previewPublished = false;
    }
    final void inheritSavedColor(java.util.Map<String, Object> values) {
        for (String key : draftValues().keySet()) if (values.containsKey(key)) {
            int saved = (Integer) values.get(key);
            settingStates.saved("-10:0", saved);
            settingStates.saved("-10:1", String.format(Locale.ROOT, background ? "%08X" : "%06X", saved));
            settingStates.saved("-10:2", Integer.toString(saved >> 16 & 255));
            settingStates.saved("-10:3", Integer.toString(saved >> 8 & 255));
            settingStates.saved("-10:4", Integer.toString(saved & 255));
            if (background) settingStates.saved(BUTTON_ALPHA + ":0", saved >>> 24);
        }
    }
    final boolean writeColorDraft(java.util.Map<String, Object> values) {
        for (String key : draftValues().keySet()) if (values.containsKey(key)) {
            int next = (Integer) values.get(key);
            boolean changed = color != next;
            color = next; initialColor = next; previewPublished = false;
            updateHsbFromColor(); synchronizeAllFields();
            return changed;
        }
        return false;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        dragTarget = DragTarget.NONE;
        validInput = true;
        buttonList.clear();
        updateLayout();

        int digits = background ? 8 : 6;
        int columnWidth = hueLeft + HUE_WIDTH - pickerLeft;
        TextFocus.release(hexField); TextFocus.release(channelFields);
        hexField = new GuiTextField(fontRendererObj, pickerLeft + (columnWidth - 80) / 2, hexFieldTop, 80, 18);
        hexField.setMaxStringLength(digits);
        hexField.setText(formatColor());

        for (int row = 0; row < CHANNELS.length; row++) {
            GuiTextField field = new GuiTextField(fontRendererObj, channelLeft + 14, channelTop(row),
                CHANNEL_FIELD_WIDTH, channelRowHeight - 2);
            field.setMaxStringLength(3);
            field.setText(Integer.toString(channelNumber(CHANNELS[row])));
            channelFields[row] = field;
            int stepX = sliderLeft() + sliderWidth + 4;
            // 高さ20 px未満でも標準テクスチャの下枠まで描きます。
            buttonList.add(new GuiButtonExt(CHANNEL_STEP_FIRST + row * 2, stepX, channelTop(row), CHANNEL_STEP_WIDTH, channelRowHeight - 2, "-"));
            buttonList.add(new GuiButtonExt(CHANNEL_STEP_FIRST + row * 2 + 1, stepX + CHANNEL_STEP_WIDTH + 2,
                channelTop(row), CHANNEL_STEP_WIDTH, channelRowHeight - 2, "+"));
        }

        int templateWidth = TEMPLATE_COLUMNS * TEMPLATE_SIZE + (TEMPLATE_COLUMNS - 1) * TEMPLATE_GAP;
        int templateLeft = pickerLeft + (columnWidth - templateWidth) / 2;
        int selectedRgb = color & 0xFFFFFF;
        for (int index = 0; index < TEMPLATES.length; index++) {
            buttonList.add(
                new ColorTemplateButton(
                    TEMPLATE_ID_START + index,
                    templateLeft + index % TEMPLATE_COLUMNS * (TEMPLATE_SIZE + TEMPLATE_GAP),
                    templateTop + index / TEMPLATE_COLUMNS * (TEMPLATE_SIZE + TEMPLATE_GAP),
                    TEMPLATE_SIZE,
                    TEMPLATES[index],
                    TEMPLATES[index] == selectedRgb));
        }

        if (background) {
            alphaSlider = new SettingsSlider(BUTTON_ALPHA, pickerLeft, alphaTop, columnWidth, 0, 100, opacityPercent(), slider -> {
                int alpha = Math.round(slider.getValueInt() * 255 / 100.0F);
                if (alpha != color >>> 24) {
                    color = alpha << 24 | color & 0xFFFFFF;
                    synchronizeAllFields();
                } else slider.displayString = I18n.format("gui.clientfeatures.color.alpha", opacityPercent());
            });
            updateControlLabels();
            buttonList.add(alphaSlider);
        }

        doneButton = new GuiButton(BUTTON_DONE, width / 2 - 102, height - 24, 100, 20, I18n.format("gui.clientfeatures.done"));
        buttonList.add(doneButton);
        buttonList.add(
            new GuiButton(BUTTON_CANCEL, width / 2 + 2, height - 24, 100, 20, I18n.format("gui.clientfeatures.discard")));
        installSettings(BUTTON_DONE, BUTTON_CANCEL, false);
        addSliderSteps(BUTTON_ALPHA, 1);
        for (Object value : buttonList) if (((GuiButton) value).id == SettingStates.DEFAULTS) ((GuiButton) value).displayString = "既定値へ戻す";
    }

    @Override
    public void updateScreen() {
        hexField.updateCursorCounter();
        for (GuiTextField field : channelFields) field.updateCursorCounter();
    }

    @Override public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        dragTarget = DragTarget.NONE;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        int channelStep = button.id - CHANNEL_STEP_FIRST;
        if (channelStep >= 0 && channelStep < CHANNELS.length * 2) {
            DragTarget channel = CHANNELS[channelStep / 2];
            int value = channelNumber(channel) + (channelStep % 2 == 0 ? -1 : 1);
            setChannel(channel, clamp01((float) value / channel.maximum));
            return;
        }
        if (button.id >= TEMPLATE_ID_START && button.id < TEMPLATE_ID_START + TEMPLATES.length) {
            int rgb = TEMPLATES[button.id - TEMPLATE_ID_START];
            color = background ? color & 0xFF000000 | rgb : rgb;
            updateHsbFromColor();
            synchronizeAllFields();
            return;
        }

        switch (button.id) {
            case BUTTON_DONE:
                confirmColor();
                break;
            case BUTTON_CANCEL:
                discardPreview();
                mc.displayGuiScreen(parentScreen);
                break;
            default:
                break;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            discardPreview();
            mc.displayGuiScreen(parentScreen);
            return;
        }
        if (keyCode == Keyboard.KEY_RETURN && validInput) {
            confirmColor();
            return;
        }
        if (keyCode == Keyboard.KEY_TAB) {
            int focused = hexField.isFocused() ? 0 : -1;
            for (int row = 0; row < channelFields.length; row++) if (channelFields[row].isFocused()) focused = row + 1;
            int fieldCount = channelFields.length + 1;
            int next = isShiftKeyDown() ? (Math.max(0, focused) + fieldCount - 1) % fieldCount : (focused + 1) % fieldCount;
            hexField.setFocused(next == 0);
            for (int row = 0; row < channelFields.length; row++) channelFields[row].setFocused(next == row + 1);
            return;
        }
        if (hexField.textboxKeyTyped(typedChar, keyCode)) {
            parseHexColor();
            return;
        }
        for (int row = 0; row < channelFields.length; row++) {
            GuiTextField field = channelFields[row];
            String previous = field.getText();
            if (field.textboxKeyTyped(typedChar, keyCode)) {
                if (!previous.equals(field.getText())) parseChannels(row);
                return;
            }
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (handleGlobalClick(mouseX, mouseY, mouseButton)) return;
        hexField.mouseClicked(mouseX, mouseY, mouseButton);
        for (GuiTextField field : channelFields) field.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton == 0 && beginColorDrag(mouseX, mouseY)) return;
        dragTarget = DragTarget.NONE;
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        if (dragTarget != DragTarget.NONE) {
            updateColorFromDrag(mouseX, mouseY);
        }
    }

    @Override
    protected void mouseMovedOrUp(int mouseX, int mouseY, int state) {
        if (state >= 0) {
            dragTarget = DragTarget.NONE;
        }
        super.mouseMovedOrUp(mouseX, mouseY, state);
    }

    @Override
    protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(
            fontRendererObj,
            title,
            width / 2,
            titleTop,
            0xFFFFFF);

        drawSaturationBrightness(pickerLeft, pickerTop, pickerWidth, pickerHeight);
        drawHueBar();
        drawSelectionMarkers();

        drawCenteredString(fontRendererObj, I18n.format("gui.clientfeatures.color.hex"), hexField.xPosition + 40, hexLabelTop, 0xA0A0A0);
        for (int row = 0; row < CHANNELS.length; row++) drawChannelSlider(row);
        Gui.drawRect(sampleLeft, sampleTop, sampleLeft + sampleWidth, sampleTop + sampleHeight, 0xFF808080);
        Gui.drawRect(
            sampleLeft + 2,
            sampleTop + 2,
            sampleLeft + sampleWidth - 2,
            sampleTop + sampleHeight - 2,
            background ? color : 0xFF000000 | color);
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
        hexField.drawTextBox();
        for (GuiTextField field : channelFields) field.drawTextBox();
        SettingStates.icon(hexField.xPosition - 9, hexFieldTop + 6, settingStates.status(-10));
    }

    private int channelTop(int row) {
        return pickerTop + row * channelRowHeight + (row < RGB_COUNT ? 0 : CHANNEL_GROUP_GAP);
    }

    private int sliderLeft() {
        return channelLeft + 14 + CHANNEL_FIELD_WIDTH + 8;
    }

    private void drawChannelSlider(int row) {
        DragTarget channel = CHANNELS[row];
        int center = channelTop(row) + (channelRowHeight - 2) / 2;
        int labelColor = channel.shift >= 0 ? 0x777777 | 0xFF << channel.shift : 0xE0E0E0;
        drawCenteredString(fontRendererObj, String.valueOf("RGBHSV".charAt(row)), channelLeft + 4, center - 4, labelColor);
        int left = sliderLeft();
        for (int offset = 0; offset <= sliderWidth; offset += 4) {
            int end = Math.min(offset + 4, sliderWidth + 1);
            float value = end == sliderWidth + 1 ? 1.0F : (float) offset / sliderWidth;
            Gui.drawRect(left + offset, center - 3, left + end, center + 3, sliderColor(channel, value));
        }
        int marker = left + Math.round(channelFraction(channel) * sliderWidth);
        int markerHalfHeight = Math.min(6, (channelRowHeight - 2) / 2);
        Gui.drawRect(marker - 2, center - markerHalfHeight, marker + 3, center + markerHalfHeight, 0xFF202020);
        Gui.drawRect(marker - 1, center - markerHalfHeight + 1, marker + 2, center + markerHalfHeight - 1, 0xFFFFFFFF);
    }

    private int sliderColor(DragTarget channel, float value) {
        switch (channel) {
            case HUE: return Color.HSBtoRGB(value, 1, 1);
            case SATURATION: return Color.HSBtoRGB(hue, value, brightness);
            case BRIGHTNESS: return Color.HSBtoRGB(hue, saturation, value);
            default:
                int shift = channel.shift;
                return 0xFF000000 | color & ~(255 << shift) | Math.round(value * 255) << shift;
        }
    }

    private float channelFraction(DragTarget channel) {
        switch (channel) {
            case HUE: return hue;
            case SATURATION: return saturation;
            case BRIGHTNESS: return brightness;
            default: return (color >> channel.shift & 255) / 255F;
        }
    }

    private int channelNumber(DragTarget channel) {
        return Math.round(channelFraction(channel) * channel.maximum);
    }

    private void setHsvChannel(DragTarget channel, float value) {
        switch (channel) {
            case HUE: hue = value; break;
            case SATURATION: saturation = value; break;
            case BRIGHTNESS: brightness = value; break;
            default: throw new IllegalArgumentException(channel.name());
        }
    }

    private boolean beginColorDrag(int mouseX, int mouseY) {
        if (mouseX >= pickerLeft && mouseX <= pickerLeft + pickerWidth
            && mouseY >= pickerTop
            && mouseY <= pickerTop + pickerHeight) {
            dragTarget = DragTarget.SATURATION_BRIGHTNESS;
            updateColorFromDrag(mouseX, mouseY);
            return true;
        }
        if (mouseX >= hueLeft - 2 && mouseX <= hueLeft + HUE_WIDTH + 2
            && mouseY >= pickerTop - 2 && mouseY <= pickerTop + pickerHeight + 2) {
            dragTarget = DragTarget.HUE_BAR;
            updateColorFromDrag(mouseX, mouseY);
            return true;
        }
        if (mouseX >= sliderLeft() - 2 && mouseX <= sliderLeft() + sliderWidth + 2) {
            for (int row = 0; row < CHANNELS.length; row++) {
                int top = channelTop(row);
                if (mouseY >= top && mouseY < top + channelRowHeight) {
                    dragTarget = CHANNELS[row];
                    updateColorFromDrag(mouseX, mouseY);
                    return true;
                }
            }
        }
        return false;
    }

    private void updateColorFromDrag(int mouseX, int mouseY) {
        if (dragTarget == DragTarget.SATURATION_BRIGHTNESS) {
            saturation = clamp01((float) (mouseX - pickerLeft) / pickerWidth);
            brightness = 1.0F - clamp01((float) (mouseY - pickerTop) / pickerHeight);
            updateColorFromHsb();
        } else if (dragTarget == DragTarget.HUE_BAR) {
            hue = clamp01((float) (mouseY - pickerTop) / pickerHeight);
            updateColorFromHsb();
        } else {
            float value = clamp01((float) (mouseX - sliderLeft()) / sliderWidth);
            setChannel(dragTarget, value);
        }
    }

    private void setChannel(DragTarget channel, float value) {
        int shift = channel.shift;
        if (shift >= 0) {
            color = (color & ~(255 << shift)) | Math.round(value * 255) << shift;
            updateHsbFromColor();
            synchronizeAllFields();
        } else {
            setHsvChannel(channel, value);
            updateColorFromHsb();
        }
    }

    private void updateColorFromHsb() {
        color = color & 0xFF000000 | ColorValues.rgb(hue, saturation, brightness);
        synchronizeAllFields();
    }

    private void updateHsbFromColor() {
        float[] values = ColorValues.hsb(color);
        hue = values[0];
        saturation = values[1];
        brightness = values[2];
    }

    private void parseHexColor() {
        String text = hexField.getText()
            .trim();
        int expectedLength = background ? 8 : 6;
        boolean valid = text.matches("[0-9a-fA-F]{" + expectedLength + "}");
        hexField.setTextColor(valid ? 0xE0E0E0 : 0xFF5555);
        if (!valid) {
            setInputValidity(false);
            return;
        }

        color = (int) Long.parseLong(text, 16);
        updateHsbFromColor();
        synchronizeFields(0, CHANNELS.length);
        setInputValidity(true);
        updateControlLabels();
        updateTemplateSelection();
    }

    private void parseChannels(int editedRow) {
        boolean rgb = editedRow < RGB_COUNT;
        int first = rgb ? 0 : RGB_COUNT;
        int end = rgb ? RGB_COUNT : CHANNELS.length;
        int[] values = new int[end - first];
        boolean valid = true;
        for (int row = first; row < end; row++) {
            GuiTextField field = channelFields[row];
            int value = parseChannel(field.getText(), CHANNELS[row].maximum);
            field.setTextColor(value >= 0 ? 0xE0E0E0 : 0xFF5555);
            values[row - first] = value;
            valid &= value >= 0;
        }
        if (!valid) {
            setInputValidity(false);
            return;
        }

        if (rgb) {
            color = color & 0xFF000000 | values[0] << 16 | values[1] << 8 | values[2];
            updateHsbFromColor();
            synchronizeFields(RGB_COUNT, CHANNELS.length);
        } else {
            for (int row = first; row < end; row++) {
                DragTarget channel = CHANNELS[row];
                int value = values[row - first];
                // 表示時に丸めた値で、編集していない成分まで上書きしないようにします。
                if (row == editedRow || value != channelNumber(channel)) setHsvChannel(channel, (float) value / channel.maximum);
            }
            color = color & 0xFF000000 | ColorValues.rgb(hue, saturation, brightness);
            synchronizeFields(0, RGB_COUNT);
        }
        hexField.setText(formatColor());
        hexField.setTextColor(0xE0E0E0);
        setInputValidity(true);
        updateTemplateSelection();
    }

    private static int parseChannel(String text, int maximum) {
        try {
            int value = Integer.parseInt(text);
            return value >= 0 && value <= maximum ? value : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void setInputValidity(boolean valid) {
        validInput = valid;
        if (doneButton != null) doneButton.enabled = valid;
    }

    private void synchronizeAllFields() {
        validInput = true;
        if (hexField != null) {
            hexField.setText(formatColor());
            hexField.setTextColor(0xE0E0E0);
        }
        synchronizeFields(0, CHANNELS.length);
        updateControlLabels();
        updateTemplateSelection();
    }

    private void synchronizeFields(int first, int end) {
        for (int row = first; row < end; row++) {
            GuiTextField field = channelFields[row];
            if (field == null) continue;
            field.setText(Integer.toString(channelNumber(CHANNELS[row])));
            field.setTextColor(0xE0E0E0);
        }
    }

    private void updateControlLabels() {
        if (doneButton != null) {
            doneButton.enabled = validInput;
        }
        if (alphaSlider != null) {
            alphaSlider.setValue(opacityPercent());
            alphaSlider.displayString = I18n.format("gui.clientfeatures.color.alpha", opacityPercent());
        }
    }

    private void updateTemplateSelection() {
        int rgb = color & 0xFFFFFF;
        for (Object entry : buttonList) {
            if (entry instanceof ColorTemplateButton) {
                ColorTemplateButton template = (ColorTemplateButton) entry;
                template.selected = template.rgb == rgb;
            }
        }
    }

    private void confirmColor() {
        if (!validInput) {
            return;
        }
        if (completeSettings()) mc.displayGuiScreen(parentScreen);
    }

    private void drawSaturationBrightness(int left, int top, int pickerWidth, int pickerHeight) {
        int stripWidth = 2;
        for (int xOffset = 0; xOffset < pickerWidth; xOffset += stripWidth) {
            float stripSaturation = clamp01((float) xOffset / (pickerWidth - 1));
            int topColor = 0xFF000000 | Color.HSBtoRGB(hue, stripSaturation, 1.0F);
            int right = Math.min(left + xOffset + stripWidth, left + pickerWidth);
            drawGradientRect(left + xOffset, top, right, top + pickerHeight, topColor, 0xFF000000);
        }
    }

    private void drawHueBar() {
        int stripHeight = 2;
        for (int offset = 0; offset < pickerHeight; offset += stripHeight) {
            int end = Math.min(offset + stripHeight, pickerHeight);
            float stripHue = end == pickerHeight ? 1.0F : (float) offset / pickerHeight;
            Gui.drawRect(hueLeft, pickerTop + offset, hueLeft + HUE_WIDTH, pickerTop + end, Color.HSBtoRGB(stripHue, 1, 1));
        }
    }

    private void drawSelectionMarkers() {
        int saturationX = pickerLeft + Math.round(saturation * pickerWidth);
        int brightnessY = pickerTop + Math.round((1.0F - brightness) * pickerHeight);
        drawMarker(saturationX, brightnessY);

        int hueY = pickerTop + Math.round(hue * pickerHeight);
        Gui.drawRect(hueLeft - 3, hueY - 2, hueLeft + HUE_WIDTH + 3, hueY + 3, 0xFF202020);
        Gui.drawRect(hueLeft - 2, hueY - 1, hueLeft + HUE_WIDTH + 2, hueY + 2, 0xFFFFFFFF);
    }

    private static void drawMarker(int centerX, int centerY) {
        Gui.drawRect(centerX - 5, centerY - 1, centerX + 6, centerY + 2, 0xFF202020);
        Gui.drawRect(centerX - 1, centerY - 5, centerX + 2, centerY + 6, 0xFF202020);
        Gui.drawRect(centerX - 4, centerY, centerX + 5, centerY + 1, 0xFFFFFFFF);
        Gui.drawRect(centerX, centerY - 4, centerX + 1, centerY + 5, 0xFFFFFFFF);
    }

    private void updateLayout() {
        titleTop = 6;
        pickerTop = 22;
        int bodyBottom = height - 66;
        int areaWidth = Math.min(settingsWidth(), width - 16);
        int columnGap = 16;
        int columnWidth = (areaWidth - columnGap) / 2;
        pickerLeft = (width - areaWidth) / 2;
        hueLeft = pickerLeft + columnWidth - HUE_WIDTH;
        pickerWidth = hueLeft - pickerLeft - 8;

        int templateRows = (TEMPLATES.length + TEMPLATE_COLUMNS - 1) / TEMPLATE_COLUMNS;
        int templateHeight = templateRows * (TEMPLATE_SIZE + TEMPLATE_GAP) - TEMPLATE_GAP;
        int belowPicker = 6 + 10 + 22 + templateHeight + (background ? 24 : 0);
        pickerHeight = Math.max(12, Math.min(pickerWidth, bodyBottom - pickerTop - belowPicker));
        hexLabelTop = pickerTop + pickerHeight + 6;
        hexFieldTop = hexLabelTop + 10;
        templateTop = hexFieldTop + 22;
        alphaTop = templateTop + templateHeight + 4;

        channelLeft = pickerLeft + columnWidth + columnGap;
        channelRowHeight = Math.max(12, Math.min(20, (bodyBottom - pickerTop - CHANNEL_GROUP_GAP - 16) / CHANNELS.length));
        sliderWidth = Math.max(1, pickerLeft + areaWidth - sliderLeft() - 2 - CHANNEL_STEP_SPACE);
        sampleLeft = channelLeft;
        sampleTop = channelTop(CHANNELS.length - 1) + channelRowHeight + 3;
        sampleWidth = pickerLeft + areaWidth - channelLeft;
        sampleHeight = Math.max(8, Math.min(28, bodyBottom - sampleTop));
    }

    private String formatColor() {
        return String.format(Locale.ROOT, background ? "%08X" : "%06X", color);
    }

    private int opacityPercent() {
        return ((color >>> 24) * 100 + 127) / 255;
    }

    private static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private enum DragTarget {
        NONE(-1, 0), SATURATION_BRIGHTNESS(-1, 0), HUE_BAR(-1, 0),
        RED(16, 255), GREEN(8, 255), BLUE(0, 255),
        HUE(-1, 360), SATURATION(-1, 100), BRIGHTNESS(-1, 100);

        private final int shift;
        private final int maximum;

        DragTarget(int shift, int maximum) {
            this.shift = shift;
            this.maximum = maximum;
        }
    }

    private static final class ColorTemplateButton extends GuiButton {

        private final int rgb;
        private boolean selected;

        private ColorTemplateButton(int id, int x, int y, int size, int rgb, boolean selected) {
            super(id, x, y, size, size, "");
            this.rgb = rgb;
            this.selected = selected;
        }

        @Override
        public void drawButton(Minecraft minecraft, int mouseX, int mouseY) {
            if (!visible) {
                return;
            }
            boolean hovered = mouseX >= xPosition && mouseY >= yPosition
                && mouseX < xPosition + width
                && mouseY < yPosition + height;
            int border = selected ? 0xFFFFFFFF : hovered ? 0xFFB0B0B0 : 0xFF606060;
            Gui.drawRect(xPosition, yPosition, xPosition + width, yPosition + height, border);
            Gui.drawRect(xPosition + 2, yPosition + 2, xPosition + width - 2, yPosition + height - 2, 0xFF000000 | rgb);
        }
    }

    @Override public GuiScreen settingsParent() { return parentScreen; }
}


