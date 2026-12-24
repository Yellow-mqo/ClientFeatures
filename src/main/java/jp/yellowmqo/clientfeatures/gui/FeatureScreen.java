package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public final class FeatureScreen extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    /** 「本体設定...」のボタンの番号です。ページにかかわらず、機能の一覧の上に置きます。 */
    static final int GENERAL = -9;
    private static final int GENERAL_Y = 36, HEADING_Y = 61, ROW_TOP = 73;
    private final GuiScreen parent;
    private int page;
    private int pageSize;
    private String error = "";
    private List<PendingChange> changeChoices;
    private int changePage, changePageSize;

    public FeatureScreen(GuiScreen parent) { this.parent = parent; }
    @Override protected boolean showsGlobalActions() { return false; }
    @Override public void globalError(String message) { error = message; }
    static String warning(int count) {
        return count <= 0 ? "" : count == 1 ? "未保存の変更があります。クリックで確認できます。"
            : "未保存の変更が" + count + "件あります。クリックで確認できます。";
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        if (changeChoices != null) { initChanges(); return; }
        List<Feature> features = FeatureRegistry.all();
        pageSize = Math.max(1, (height - 86 - ROW_TOP) / 22);
        page = Math.min(page, Math.max(0, (features.size() - 1) / pageSize));
        buttonList.add(new cpw.mods.fml.client.config.GuiButtonExt(GENERAL, settingsLeft(), GENERAL_Y, settingsWidth(), 20, GeneralSettingsScreen.TITLE + "..."));
        for (int row = 0; row < pageSize && page * pageSize + row < features.size(); row++) {
            Feature feature = features.get(page * pageSize + row);
            buttonList.add(new ToggleButton((page * pageSize + row) * 2, settingsLeft(), ROW_TOP + row * 22, settingsColumnWidth(),
                feature.title() + ": ", feature.enabled()));
            GuiButton detail = new GuiButton((page * pageSize + row) * 2 + 1, settingsRightColumn(), ROW_TOP + row * 22, settingsColumnWidth(), 20, "詳細設定...");
            detail.enabled = feature.hasSettings();
            buttonList.add(detail);
        }
        if (features.size() > pageSize) {
            GuiButton previous = new GuiButton(-2, Math.max(32, settingsLeft()), 12, 50, 20, "前へ");
            GuiButton next = new GuiButton(-3, settingsLeft() + settingsWidth() - 50, 12, 50, 20, "次へ");
            previous.enabled = page > 0;
            next.enabled = (page + 1) * pageSize < features.size();
            buttonList.add(previous); buttonList.add(next);
        }
        GuiButton done = new GuiButton(-1, settingsLeft(), height - 28, settingsColumnWidth(), 20, "完了");
        GuiButton discard = new GuiButton(-4, settingsRightColumn(), height - 28, settingsColumnWidth(), 20, "破棄");
        done.packedFGColour = 0x55DD77; discard.packedFGColour = 0xFF5555;
        buttonList.add(done); buttonList.add(discard);
    }

    @SuppressWarnings("unchecked") private void initChanges() {
        changePageSize = Math.max(1, (height - 116) / 24);
        changePage = Math.min(changePage, Math.max(0, (changeChoices.size() - 1) / changePageSize));
        for (int row = 0; row < changePageSize && changePage * changePageSize + row < changeChoices.size(); row++) {
            int index = changePage * changePageSize + row;
            String label = changeChoices.get(index).label;
            if (fontRendererObj != null) label = fontRendererObj.trimStringToWidth(label, settingsWidth() - 16);
            buttonList.add(new GuiButton(1000 + index, settingsLeft(), 44 + row * 24, settingsWidth(), 20, label));
        }
        if (changeChoices.size() > changePageSize) {
            GuiButton previous = new GuiButton(-6, settingsLeft(), height - 76, 70, 20, "前へ");
            GuiButton next = new GuiButton(-7, settingsLeft() + settingsWidth() - 70, height - 76, 70, 20, "次へ");
            previous.enabled = changePage > 0; next.enabled = (changePage + 1) * changePageSize < changeChoices.size();
            buttonList.add(previous); buttonList.add(next);
        }
        GuiButton discard = new GuiButton(-8, settingsLeft(), height - 52, settingsWidth(), 20, "すべて破棄");
        discard.packedFGColour = 0xFF5555;
        buttonList.add(discard);
        buttonList.add(new GuiButton(-5, width / 2 - 100, height - 28, 200, 20, "戻る"));
    }
    final void revealControl(int control) {
        changeChoices = null; page = Math.max(0, control / 2) / Math.max(1, pageSize); initGui();
    }
    private void openChange(PendingChange change) {
        try {
            SettingsScreen target = change.destination(this);
            changeChoices = null;
            if (target == this) initGui(); else SettingsSession.openNavigation(target);
        } catch (Exception exception) { globalError(exception.getMessage() == null ? "設定を切り替えられませんでした" : exception.getMessage()); }
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (changeChoices != null) {
            if (button.id == -5) { changeChoices = null; initGui(); }
            else if (button.id == -8) {
                try {
                    SettingsSession.discardPending(this, changeChoices);
                    changeChoices = null; error = ""; initGui();
                } catch (Exception exception) { globalError(exception.getMessage() == null ? "変更を破棄できませんでした" : exception.getMessage()); }
            }
            else if (button.id == -6 || button.id == -7) { changePage += button.id == -6 ? -1 : 1; initGui(); }
            else if (button.id >= 1000 && button.id - 1000 < changeChoices.size()) openChange(changeChoices.get(button.id - 1000));
            return;
        }
        if (button.id == -1 || button.id == -4) {
            try { SettingsSession.finish(this, button.id == -1); }
            catch (Exception exception) { error = exception.getMessage() == null ? "設定を保存できませんでした" : exception.getMessage(); }
            return;
        }
        if (button.id == -2 || button.id == -3) { page += button.id == -2 ? -1 : 1; initGui(); return; }
        if (button.id == GENERAL) { mc.displayGuiScreen(new GeneralSettingsScreen(this)); return; }
        Feature feature = FeatureRegistry.all().get(button.id / 2);
        if (button.id % 2 == 1) {
            if (!feature.hasSettings()) return;
            if (feature.title().equals(MiniF3Screen.TITLE)) {
                try { SettingsSession.openNavigation(SettingsNavigation.navigate(this, MiniF3Screen.TITLE)); }
                catch (Exception exception) { globalError(exception.getMessage()); }
            } else mc.displayGuiScreen(feature.settings(this));
            return;
        }
        try {
            feature.setEnabled(!feature.enabled());
            SettingsScreen retained = SettingsSession.cached(feature.title());
            if (retained != null) {
                java.util.Map<String, Object> value = java.util.Collections.singletonMap("enabled:" + feature.title(), feature.enabled());
                retained.writeDraftValues(value);
                retained.acknowledgeDraftValues(value);
            }
            error = "";
            initGui();
        } catch (IOException | RuntimeException exception) { error = "保存できませんでした。設定フォルダーを確認してください。"; }
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == 1 && changeChoices != null) { changeChoices = null; initGui(); }
        else if (key == 1) mc.displayGuiScreen(parent);
        else super.keyTyped(character, key);
    }

    List<PendingChange> displayedChanges() {
        List<PendingChange> changes = SettingsSession.pendingChanges(this);
        changes.removeIf(change -> !change.showsUnsavedStatus());
        return changes;
    }
    private List<String> warningLines() {
        String message = error.isEmpty() ? warning(displayedChanges().size()) : error;
        return fontRendererObj.listFormattedStringToWidth(message, settingsWidth());
    }
    private void drawFeatureDescription(GuiButton button, int bottom) {
        int rows = Math.min(pageSize, FeatureRegistry.all().size() - page * pageSize);
        String description = button.id == GENERAL ? GeneralSettingsScreen.DESCRIPTION : FeatureRegistry.all().get(button.id / 2).description();
        drawDescriptionBox(description, (width - settingsWidth()) / 2, settingsWidth(), bottom, ROW_TOP - 1 + rows * 22);
    }
    private boolean warningHit(List<String> lines, int x, int y) {
        int top = height - 34 - lines.size() * fontRendererObj.FONT_HEIGHT;
        for (String line : lines) {
            int half = (fontRendererObj.getStringWidth(line) + 1) / 2;
            if (!line.isEmpty() && x >= width / 2 - half && x < width / 2 + half && y >= top && y < top + fontRendererObj.FONT_HEIGHT) return true;
            top += fontRendererObj.FONT_HEIGHT;
        }
        return false;
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (button == 0 && changeChoices == null && error.isEmpty() && warningHit(warningLines(), x, y)) {
            List<PendingChange> changes = displayedChanges();
            PendingChange direct = PendingChange.sharedDestination(changes);
            if (direct != null) openChange(direct);
            else if (!changes.isEmpty()) { changeChoices = changes; changePage = 0; initGui(); }
            return;
        }
        super.mouseClicked(x, y, button);
    }

    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        if (changeChoices != null) {
            drawCenteredString(fontRendererObj, "未保存の変更 (" + changeChoices.size() + "件)", width / 2, 16, 0xFFFFFF);
            drawCenteredString(fontRendererObj, "確認する項目を選んでください", width / 2, 30, 0xAAAAAA);
            if (changeChoices.size() > changePageSize) drawCenteredString(fontRendererObj,
                (changePage + 1) + " / " + ((changeChoices.size() + changePageSize - 1) / changePageSize), width / 2, height - 70, 0xAAAAAA);
            if (!error.isEmpty()) drawCenteredString(fontRendererObj, error, width / 2, height - 88, 0xFF7777);
            super.drawSettingsScreen(mouseX, mouseY, partialTicks); return;
        }
        drawCenteredString(fontRendererObj, "Client Features", width / 2, 16, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "有効・無効", settingsLeft() + settingsColumnWidth() / 2, HEADING_Y, 0xAAAAAA);
        drawCenteredString(fontRendererObj, "詳細設定", width / 2 + 5 + settingsColumnWidth() / 2, HEADING_Y, 0xAAAAAA);
        List<String> lines = warningLines();
        int top = height - 34 - lines.size() * fontRendererObj.FONT_HEIGHT;
        int descriptionBottom = Math.min(height - 48, top - 4);
        boolean hover = error.isEmpty() && warningHit(lines, mouseX, mouseY);
        for (String line : lines) {
            drawCenteredString(fontRendererObj, line, width / 2, top, error.isEmpty() ? hover ? 0xFFF0B0 : 0xFFD07A : 0xFF7777);
            if (hover && !line.isEmpty()) {
                int left = width / 2 - fontRendererObj.getStringWidth(line) / 2;
                drawRect(left, top + fontRendererObj.FONT_HEIGHT, left + fontRendererObj.getStringWidth(line), top + fontRendererObj.FONT_HEIGHT + 1, 0xFFFFF0B0);
            }
            top += fontRendererObj.FONT_HEIGHT;
        }
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
        java.util.Set<Integer> pending = new java.util.HashSet<Integer>();
        for (PendingChange change : displayedChanges()) pending.add(change.overviewControl());
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.visible && (button.id == GENERAL || button.id >= 0 && button.id % 2 == 0) && button.func_146115_a()) {
                drawFeatureDescription(button, descriptionBottom);
            }
            if (pending.contains(button.id)) SettingStates.icon(button.xPosition + 4, button.yPosition + (button.height - 6) / 2, 2);
        }
    }

    @Override public GuiScreen settingsParent() { return parent; }
}

