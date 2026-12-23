package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.List;
import jp.yellowmqo.clientfeatures.gui.ColorPicker;
import jp.yellowmqo.clientfeatures.gui.TextFocus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * 1つの路線の名前・色・駅の並びを編集します。入力した内容はすぐに地図へ反映し、画面を離れるときに保存します。
 * 駅は一覧で見るだけで、「駅を編集」の画面で加えたり直したりします。実在の路線では、名前とカテゴリだけを変えられます。
 */
final class RouteEditScreen extends MapScreen {
    static final int DONE = 1, LOOP = 2, STATIONS = 3, DELETE = 4, TRACKS = 6, GROUP = 7, COLOR = 8, BADGE = 10, NUMBERING = 11;
    /** 各段の上端です。題は、それぞれの部品の左上(上端の8上)へ小さく出します。 */
    static final int NAME_TOP = 21, GROUP_TOP = 50, NUMBER_TOP = 79, ROW = 22;
    /** 設定を送る1段の高さと、送る前に一覧へ空ける高さです。 */
    static final int STAGE = 29, LIST = 72;

    private final GuiScreen parent, map;
    private final RouteBook book;
    private final Route route;
    private GuiTextField name, symbol, first;
    /** 番号の付け方の一覧です。閉じている間はnullです。 */
    private OptionMenu menu;
    private StationRows rows;
    /** 記号と始める数字の欄の幅です。 */
    private static final int SYMBOL = 50, FIRST = 50;
    /** 上の設定を送った段の数と、一覧を送った行の数です。上の設定を送り終えてから、一覧を送ります。 */
    private int shift;
    private int scroll;
    private boolean confirm, deleted;

    RouteEditScreen(GuiScreen parent, GuiScreen map, RouteBook book, Route route) { this.parent = parent; this.map = map; this.book = book; this.route = route; }

    /** 自分で作った路線かどうかです。実在の路線は、駅・色・記号・番号を変えられません。 */
    private boolean own() { return route.shape.isEmpty(); }
    /** 一覧の題の上端です。実在の路線では、番号の段と駅のボタンの段がありません。 */
    private int listTitle() { return place(own() ? 109 : 81); }
    int stationTop() { return listTitle() + 13; }
    int listTop() { return stationTop() + (own() ? 24 : 0); }
    private int listBottom() { return height - 51; }
    /** 上の設定を送った分だけずらした高さです。 */
    private int place(int top) { return top - shift * STAGE; }
    /** 上の設定の、index番目の段が見えているかどうかです。 */
    private boolean shown(int index) { return index >= shift; }
    /** 一覧の高さが足りないときに、上の設定を送れる段の数です。一覧に3行分の高さを空けます。 */
    private int maxShift() {
        int need = rows().size() * ROW, room = listBottom() - listTop() - shift * STAGE + 2, result = 0;
        if (need > room) while (result < (own() ? 3 : 2) && room + result * STAGE < Math.min(need, LIST)) result++;
        return result;
    }
    List<StationRows.Row> rows() {
        if (rows == null) rows = StationRows.stations(route);
        return rows.rows;
    }
    /** 一覧に収まる行の数です。 */
    int visibleRows() { return Math.max(1, (listBottom() - listTop() + 2) / ROW); }
    /** 上の設定を送り終えた後に、一覧を送れる行の数です。 */
    int maxScroll() { return Math.max(0, rows().size() - Math.max(1, (listBottom() - listTop() - (shift - maxShift()) * STAGE + 2) / ROW)); }

    @Override public void initGui() {
        // 画面の大きさが変わっても、入力した文字と入力中の欄を残します。
        readNames();
        int focused = name == null ? 0 : name.isFocused() ? 1 : symbol.isFocused() ? 2 : first.isFocused() ? 3 : 0;
        TextFocus.release(name, symbol, first);
        Keyboard.enableRepeatEvents(true);
        int left = left(), panel = panelWidth();
        name = field(left, NAME_TOP, panel, 20, route.name, 40);
        symbol = field(left, NUMBER_TOP, SYMBOL, 20, route.symbol, 6);
        first = field(left + panel - FIRST, NUMBER_TOP, FIRST, 20, String.valueOf(route.firstNumber), 2);
        name.setFocused(focused == 1); symbol.setFocused(focused == 2); first.setFocused(focused == 3);
        buttons();
    }
    /** 名前・記号・始める数字の欄を路線へ写します。日本語入力のMODは文字を欄へ直接書き込むため、キー入力によらず中身を見ます。 */
    private boolean readNames() {
        if (name == null) return false;
        String newName = name.getText().trim(), newSymbol = own() ? symbol.getText().trim() : route.symbol;
        int newFirst = own() ? number(first.getText().trim(), route.firstNumber) : route.firstNumber;
        if (newName.equals(route.name) && newSymbol.equals(route.symbol) && newFirst == route.firstNumber) return false;
        route.name = newName; route.symbol = newSymbol; route.firstNumber = newFirst;
        book.changed();
        return true;
    }
    /** 0から99までの数字です。全角の数字も使えます。数字でなければ、元の値のままにします。 */
    static int number(String text, int before) {
        try { int value = Integer.parseInt(text); return value < 0 || value > 99 ? before : value; }
        catch (NumberFormatException exception) { return before; }
    }
    GuiTextField firstField() { return first; }
    GuiTextField symbolField() { return symbol; }
    GuiTextField nameField() { return name; }
    private GuiTextField field(int x, int y, int width, int height, String text, int limit) {
        GuiTextField result = new GuiTextField(fontRendererObj, x + 1, y + 1, width - 2, height - 2);
        result.setMaxStringLength(limit); result.setText(text);
        return result;
    }
    @SuppressWarnings("unchecked") private void buttons() {
        buttonList.clear();
        rows = null;
        shift = scroll > 0 ? maxShift() : Math.min(maxShift(), shift);
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        name.yPosition = place(NAME_TOP) + 1; symbol.yPosition = first.yPosition = place(NUMBER_TOP) + 1;
        name.setVisible(shown(0)); symbol.setVisible(shown(2)); first.setVisible(shown(2));
        // 送って見えなくなった欄には、入力を続けさせません。
        for (GuiTextField field : fields()) if (!field.getVisible()) TextFocus.release(field);
        int left = left(), panel = panelWidth(), right = left + panel, half = (panel - 4) / 2;
        boolean own = own();
        if (shown(1)) buttonList.add(new FitButton(GROUP, left, place(GROUP_TOP), own ? half : panel, RouteGroups.of(route) + (route.group.isEmpty() ? " §7(自動)" : "")));
        if (own) {
            if (shown(1)) buttonList.add(new ColorButton(COLOR, right - half, place(GROUP_TOP), half));
            int wide = (panel - SYMBOL - FIRST - 12) / 2, x = left + SYMBOL + 4;
            if (shown(2)) buttonList.add(new FitButton(BADGE, x, place(NUMBER_TOP), wide, RouteBadge.designName(route.badge)));
            if (shown(2)) buttonList.add(new FitButton(NUMBERING, x + wide + 4, place(NUMBER_TOP), panel - SYMBOL - FIRST - 12 - wide, route.numbering.label + " ▼"));
            first.setEnabled(route.numbering != Route.Numbering.NONE);
            if (route.numbering == Route.Numbering.NONE) TextFocus.release(first);
            buttonList.add(new GuiButtonExt(STATIONS, left, stationTop(), half, 20, "駅を編集"));
            buttonList.add(new GuiButtonExt(LOOP, right - half, stationTop(), half, 20, "環状: " + (route.loop ? "はい" : "いいえ")));
        }
        GuiButton tracks = new GuiButtonExt(TRACKS, left + (panel - half) / 2, height - 47, half, 20, "線路の編集");
        tracks.enabled = route.stops.size() > 1;
        buttonList.add(tracks);
        buttonList.add(new GuiButtonExt(DELETE, left, height - 24, half, 20, confirm ? "§c本当に削除" : "路線を削除"));
        buttonList.add(new GuiButtonExt(DONE, right - half, height - 24, half, 20, "完了"));
    }
    @Override protected void actionPerformed(GuiButton button) {
        int index = button.id % 1000;
        readNames();
        if (button.id != DELETE) confirm = false;
        if (button.id == DONE) { mc.displayGuiScreen(parent); return; }
        GuiScreen next = button.id == GROUP ? new RouteGroupScreen(this, map, book, route) : button.id == TRACKS ? new RouteTrackScreen(this, map, book, route)
            : button.id == COLOR ? new RouteColorScreen(this, map, route, value -> { route.setRgb(value); book.changed(); })
            : button.id == BADGE ? new RouteBadgeScreen(this, map, book, route) : button.id == STATIONS ? new RouteStationScreen(this, map, book, route) : null;
        if (next != null) { mc.displayGuiScreen(next); return; }
        if (button.id == NUMBERING) {
            String[] names = new String[Route.Numbering.values().length];
            for (int i = 0; i < names.length; i++) names[i] = Route.Numbering.values()[i].label;
            menu = new OptionMenu(button.xPosition, place(NUMBER_TOP) + 20, button.width, route.numbering.ordinal(), names);
            buttons();
            return;
        }
        if (button.id == LOOP) route.loop = !route.loop;
        else if (button.id == DELETE) {
            if (confirm) { deleted = true; book.delete(route); mc.displayGuiScreen(parent); return; }
            confirm = true;
        } else return;
        book.changed(); buttons();
    }
    void numbering(Route.Numbering value) {
        menu = null;
        if (route.numbering != value) { route.numbering = value; book.changed(); }
        buttons();
    }
    private GuiTextField[] fields() { return own() ? new GuiTextField[] {name, symbol, first} : new GuiTextField[] {name}; }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (menu != null) {
            int option = menu.at(x, y);
            if (button == 0 && option >= 0) numbering(Route.Numbering.values()[option]); else menu = null;
            return;
        }
        super.mouseClicked(x, y, button);
        if (mc != null && mc.currentScreen != this || menu != null) return;
        for (GuiTextField field : fields()) if (field.getVisible()) field.mouseClicked(x, y, button);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) { if (menu != null) menu = null; else mc.displayGuiScreen(parent); return; }
        for (GuiTextField field : fields()) if (field.textboxKeyTyped(character, key)) { if (readNames()) buttons(); return; }
        if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    /** 下へは上の設定から、上へは一覧から先に送ります。 */
    void scrollBy(int rows) {
        int stages = maxShift(), now = shift + scroll, next = Math.max(0, Math.min(stages + maxScroll(), now + rows));
        if (next == now) return;
        menu = null;
        shift = Math.min(stages, next); scroll = next - shift;
        buttons();
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -1 : 1);
    }
    @Override public void updateScreen() {
        for (GuiTextField field : fields()) field.updateCursorCounter();
        if (readNames()) buttons();
        // 入力を終えた欄には、実際に使う数字を出します。
        if (!first.isFocused() && !first.getText().equals(String.valueOf(route.firstNumber))) first.setText(String.valueOf(route.firstNumber));
    }
    @Override public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        menu = null;
        if (!deleted) { readNames(); book.save(route); }
        TextFocus.release(name, symbol, first);
    }
    @Override public GuiScreen map() { return map; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        background(mouseX, mouseY);
        int left = left(), panel = panelWidth(), right = left + panel;
        boolean own = own();
        drawCenteredString(fontRendererObj, "路線の編集", width / 2, 2, 0xFFFFFF);
        if (shown(0)) label("名前", left, place(NAME_TOP));
        if (shown(1)) label("カテゴリ", left, place(GROUP_TOP));
        if (own) {
            int half = (panel - 4) / 2, wide = (panel - SYMBOL - FIRST - 12) / 2;
            if (shown(1)) label("色", right - half, place(GROUP_TOP));
            if (shown(2)) {
                int top = place(NUMBER_TOP);
                label("記号", left, top); label("記号の形", left + SYMBOL + 4, top); label("番号の付け方", left + SYMBOL + 8 + wide, top); label("始める数字", right - FIRST, top);
            }
        }
        // 上の設定との区切りになるよう、題の右から設定欄の右端まで薄い線を伸ばします。
        String title = "駅の一覧 (" + rows().size() + "駅)";
        fontRendererObj.drawStringWithShadow(title, left, listTitle(), 0xFFFFFF);
        drawRect(left + fontRendererObj.getStringWidth(title) + 5, listTitle() + 4, right, listTitle() + 5, 0x70FFFFFF);
        for (GuiTextField field : fields()) field.drawTextBox();
        if (own && route.stops.isEmpty()) drawCenteredString(fontRendererObj, "「駅を編集」を押し、地図で線路の上を順にクリックします。", width / 2, listTop() + 6, 0xE2E2E2);
        List<StationRows.Row> rows = rows();
        for (int row = 0; row < visibleRows() && scroll + row < rows.size(); row++) {
            int y = rowTop(scroll + row), x = left + 14 + this.rows.width();
            String text = rows.get(scroll + row).stop().name;
            fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(text.isEmpty() ? "§7(名前なし)" : text, right - x - 2), x, y + 6, 0xFFFFFF);
        }
        this.rows.draw(left + 3, this::rowTop, index -> ROW, listTop() - 1, Math.min(listBottom(), rowTop(Math.min(rows.size(), scroll + visibleRows())) - 1));
        // 上の設定から送るときは、設定の上端からの長さにします。
        int stages = maxShift(), lines = rows.size() - maxScroll(), top = stages > 0 ? NAME_TOP : listTop();
        RouteListScreen.scrollBar(right + 3, top, listBottom() - top, lines, stages + rows.size(), shift + scroll);
        // 一覧を開いている間は、下のボタンを光らせません。
        super.drawScreen(menu != null ? -1 : mouseX, menu != null ? -1 : mouseY, ticks);
        if (menu != null) menu.draw(fontRendererObj, mouseX, mouseY);
    }
    /** 一覧の外の行も含めた、行の上端です。 */
    private int rowTop(int index) { return listTop() + (index - scroll) * ROW; }
    /** 部品の題を、左上に小さく描きます。 */
    private void label(String text, int x, int top) {
        GL11.glPushMatrix();
        GL11.glTranslatef(x + 1, top - 8, 0); GL11.glScalef(0.8F, 0.8F, 1);
        fontRendererObj.drawStringWithShadow(text, 0, 0, 0xD0D0D0);
        GL11.glPopMatrix();
    }
    /** 路線の色を見本と値で示し、押すと色の画面を開くボタンです。 */
    private final class ColorButton extends GuiButtonExt {
        ColorButton(int id, int x, int y, int width) { super(id, x, y, width, 20, ""); }
        @Override public void drawButton(Minecraft mc, int x, int y) {
            displayString = "";
            super.drawButton(mc, x, y);
            if (!visible) return;
            String value = route.color.toUpperCase(java.util.Locale.ROOT);
            int text = mc.fontRenderer.getStringWidth(value), start = xPosition + (width - text - 16) / 2;
            drawRect(start, yPosition + 5, start + 11, yPosition + 15, 0xFF202020);
            drawRect(start + 1, yPosition + 6, start + 10, yPosition + 14, 0xFF000000 | route.rgb());
            mc.fontRenderer.drawStringWithShadow(value, start + 16, yPosition + 6, 0xFFFFFF);
        }
    }
    /** 路線の色を、設定画面と同じ色の画面で選びます。 */
    static final class RouteColorScreen extends ColorPicker implements MapBackdrop.OnMap {
        private final GuiScreen map;
        RouteColorScreen(GuiScreen parent, GuiScreen map, Route route, java.util.function.IntConsumer accepted) { super(parent, route.name.isEmpty() ? "路線" : route.name, route.rgb(), accepted); this.map = map; }
        @Override public GuiScreen map() { return map; }
        /** ほかの路線の画面と同じく、地図を背景にします。 */
        @Override public void drawDefaultBackground() {
            if (map == null) { super.drawDefaultBackground(); return; }
            height += 24;
            try { MapBackdrop.draw(this, map); } finally { height -= 24; }
        }
        @Override protected boolean standalone() { return true; }
    }
}
