package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 路線を入れる分類を選びます。入力した名前の分類がなければ、その名前で作ります。 */
final class RouteGroupScreen extends MapScreen {
    static final int CANCEL = 1, FIRST_ROW = 1000, LIST_TOP = 46, ROW = 22, LIMIT = 20;

    private final GuiScreen parent, map;
    private final RouteBook book;
    private final Route route;
    /** 並べる分類です。空の文字は「自動」です。 */
    private final List<String> rows = new ArrayList<String>();
    private GuiTextField field;
    private String text = "";
    private int scroll;

    RouteGroupScreen(GuiScreen parent, GuiScreen map, RouteBook book, Route route) { this.parent = parent; this.map = map; this.book = book; this.route = route; }

    int visibleRows() { return Math.max(1, (height - 30 - LIST_TOP) / ROW); }
    int maxScroll() { return Math.max(0, rows.size() - visibleRows()); }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(field);
        field = new GuiTextField(fontRendererObj, left() + 49, 21, panelWidth() - 50, 18);
        field.setMaxStringLength(LIMIT); field.setText(text); field.setFocused(true);
        refresh();
    }
    /** 入力した名前を含む分類に絞り込みます。同じ名前の分類がなければ、新しく作る行を先頭に加えます。 */
    void type(String value) { text = value; scroll = 0; refresh(); }
    private String name() { return text.trim(); }
    @SuppressWarnings("unchecked") private void refresh() {
        Collection<String> names = RouteGroups.names(book.routes());
        rows.clear();
        if (name().isEmpty()) rows.add("");
        else if (!names.contains(name())) rows.add(name());
        boolean create = !name().isEmpty() && !rows.isEmpty();
        for (String group : names) if (group.toLowerCase(Locale.ROOT).contains(name().toLowerCase(Locale.ROOT))) rows.add(group);
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        buttonList.clear();
        for (int row = 0; row < visibleRows() && scroll + row < rows.size(); row++) {
            int index = scroll + row;
            String group = rows.get(index);
            String label = group.isEmpty() ? "自動 (" + RouteGroups.automatic(route) + ")" : index == 0 && create ? "「" + group + "」を作って入れる" : group;
            buttonList.add(new GuiButtonExt(FIRST_ROW + index, left(), LIST_TOP + row * ROW, panelWidth(), 20, label + (route.group.equals(group) ? " §a(今の分類)" : "")));
        }
        buttonList.add(new GuiButtonExt(CANCEL, width / 2 - 100, height - 24, 200, 20, "やめる"));
    }
    List<String> rows() { return rows; }
    /** 分類は路線と一緒に保存するため、入れる路線がなくなった分類は一覧から消えます。 */
    void assign(String group) { route.group = group; book.save(route); }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_ROW) assign(rows.get(button.id - FIRST_ROW));
        mc.displayGuiScreen(parent);
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (mc.currentScreen == this) field.mouseClicked(x, y, button);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            if (!field.getText().trim().isEmpty()) { assign(field.getText().trim()); mc.displayGuiScreen(parent); }
        } else if (field.textboxKeyTyped(character, key)) { if (!text.equals(field.getText())) type(field.getText()); }
        else if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    void scrollBy(int count) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + count));
        if (next != scroll) { scroll = next; refresh(); }
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -1 : 1);
    }
    /** 日本語入力のMODは文字を入力欄へ直接書き込むため、キー入力ではなく中身の変化も見ます。 */
    @Override public void updateScreen() {
        field.updateCursorCounter();
        if (!text.equals(field.getText())) type(field.getText());
    }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override public GuiScreen map() { return map; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        background(mouseX, mouseY);
        drawCenteredString(fontRendererObj, "分類を選ぶ", width / 2, 6, 0xFFFFFF);
        drawString(fontRendererObj, "分類名", left(), 26, 0xFFFFFF);
        field.drawTextBox();
        if (field.getText().isEmpty()) drawString(fontRendererObj, "§8選ぶか、新しい名前を入力", field.xPosition + 4, 26, 0x707070);
        RouteListScreen.scrollBar(left() + panelWidth() + 3, LIST_TOP, visibleRows(), rows.size(), scroll);
        super.drawScreen(mouseX, mouseY, ticks);
    }
}
