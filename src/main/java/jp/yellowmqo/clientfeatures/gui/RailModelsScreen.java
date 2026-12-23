package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.xaerorails.RailModels;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 地図に表示する線路のモデルを選ぶ画面です。値は親のXaero Toolsの画面の下書きに書き込み、保存は親と同じく行います。 */
public final class RailModelsScreen extends GuiScreen {
    static final int DONE = 1, AUTOMATIC = 2, SHOW_ALL = 3, HIDE_ALL = 4, FIRST_MODEL = 1000;
    static final int LIST_TOP = 50, ROW = 23, MODEL_WIDTH = 60;
    private final XaeroToolsScreen parent;
    /** 記録した線路のモデルです。画面を開いたときに集計します。 */
    private List<RailModels.Entry> entries;
    private int scroll;

    RailModelsScreen(XaeroToolsScreen parent) { this.parent = parent; }

    public GuiScreen settingsParent() { return parent; }
    private int panel() { return Math.min(380, width - 24); }
    private int left() { return (width - panel()) / 2; }
    int visibleRows() { return Math.max(1, (height - 30 - LIST_TOP) / ROW); }
    int maxScroll() { return Math.max(0, entries.size() - visibleRows()); }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        if (entries == null) entries = RailModels.current();
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        buttonList.clear();
        int left = left(), right = left + panel(), third = (panel() - 8) / 3;
        GuiButton automatic = new GuiButtonExt(AUTOMATIC, left, 22, third, 20, "モデルを自動に");
        GuiButton show = new GuiButtonExt(SHOW_ALL, left + third + 4, 22, panel() - 8 - third * 2, 20, "すべて表示"), hide = new GuiButtonExt(HIDE_ALL, right - third, 22, third, 20, "すべて非表示");
        automatic.enabled = !parent.models().isEmpty(); show.enabled = hide.enabled = !entries.isEmpty();
        buttonList.add(automatic); buttonList.add(show); buttonList.add(hide);
        for (int row = 0; row < visibleRows() && scroll + row < entries.size(); row++)
            buttonList.add(new GuiButtonExt(FIRST_MODEL + scroll + row, right - MODEL_WIDTH, LIST_TOP + row * ROW, MODEL_WIDTH, 20,
                RailMapOptions.visible(parent.models(), entries.get(scroll + row).model) ? "表示" : "§7非表示"));
        buttonList.add(new GuiButtonExt(DONE, width / 2 - 100, height - 24, 200, 20, "完了"));
    }
    @Override protected void actionPerformed(GuiButton button) {
        Map<String, Boolean> next = new TreeMap<String, Boolean>(parent.models());
        if (button.id == DONE) { mc.displayGuiScreen(parent); return; }
        if (button.id == AUTOMATIC) next.clear();
        else if (button.id == SHOW_ALL || button.id == HIDE_ALL) for (RailModels.Entry entry : entries) next.put(entry.model, button.id == SHOW_ALL);
        else if (button.id >= FIRST_MODEL && button.id - FIRST_MODEL < entries.size()) {
            String model = entries.get(button.id - FIRST_MODEL).model;
            next.put(model, !RailMapOptions.visible(next, model));
        } else return;
        parent.chooseModels(next);
        initGui();
    }
    void scrollBy(int rows) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + rows));
        if (next != scroll) { scroll = next; initGui(); }
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && mc.currentScreen == this) scrollBy(wheel > 0 ? -1 : 1);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) scrollBy(key == Keyboard.KEY_UP ? -1 : 1);
        else if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) scrollBy(key == Keyboard.KEY_PRIOR ? -visibleRows() : visibleRows());
    }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        drawDefaultBackground();
        int left = left(), right = left + panel(), space = panel() - MODEL_WIDTH - 8;
        drawCenteredString(fontRendererObj, "表示する線路のモデル", width / 2, 7, 0xFFFFFF);
        if (entries.isEmpty()) drawCenteredString(fontRendererObj, mc.theWorld == null ? "ワールドに入ると、線路のモデルが並びます。" : "このワールドで記録した線路はありません。", width / 2, LIST_TOP + 6, 0xE2E2E2);
        for (int row = 0; row < visibleRows() && scroll + row < entries.size(); row++) {
            RailModels.Entry entry = entries.get(scroll + row);
            int y = LIST_TOP + row * ROW;
            fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(entry.model, space), left, y + 1, RailMapOptions.visible(parent.models(), entry.model) ? 0xFFFFFF : 0x909090);
            fontRendererObj.drawStringWithShadow(entry.count + "本・" + Math.round(entry.length) + " m" + (parent.models().containsKey(entry.model) ? "" : "・自動"), left, y + 11, 0xA0A0A0);
        }
        if (maxScroll() > 0) {
            int track = visibleRows() * ROW - 3, thumb = Math.max(8, track * visibleRows() / entries.size()), top = LIST_TOP + scroll * (track - thumb) / maxScroll();
            drawRect(right + 3, LIST_TOP, right + 5, LIST_TOP + track, 0x665F5F5F);
            drawRect(right + 3, top, right + 5, top + thumb, 0xFFB2B2B2);
        }
        super.drawScreen(mouseX, mouseY, ticks);
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.id == AUTOMATIC && mouseX >= button.xPosition && mouseX < button.xPosition + button.width && mouseY >= button.yPosition && mouseY < button.yPosition + button.height)
                drawHoveringText(Arrays.asList("すべてのモデルの選択を消し、名前から自動で決めます", "ホーム・屋根・道路などは非表示になります"), mouseX, mouseY, fontRendererObj);
        }
    }
}
