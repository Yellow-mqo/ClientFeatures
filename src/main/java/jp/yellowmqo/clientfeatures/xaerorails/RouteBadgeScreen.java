package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 自分で作った路線の記号の形を、実在の各社の形から選ぶ画面です。路線の記号と色で見本を描きます。 */
final class RouteBadgeScreen extends MapScreen {
    static final int DONE = 1, TOP = 22, CELL_WIDTH = 74, CELL_HEIGHT = 40, BADGE = 22;

    private final GuiScreen parent, map;
    private final RouteBook book;
    private final Route route;
    private int scroll;

    RouteBadgeScreen(GuiScreen parent, GuiScreen map, RouteBook book, Route route) { this.parent = parent; this.map = map; this.book = book; this.route = route; }

    int columns() { return Math.max(1, panelWidth() / CELL_WIDTH); }
    int visibleRows() { return Math.max(1, (height - 30 - TOP) / CELL_HEIGHT); }
    int maxScroll() { return Math.max(0, (RouteBadge.DESIGNS.length + columns() - 1) / columns() - visibleRows()); }
    /** 一覧のi番目の、左上の位置です。見えなければnullです。 */
    private int[] cell(int i) {
        int row = i / columns() - scroll, column = i % columns();
        if (row < 0 || row >= visibleRows()) return null;
        int cell = panelWidth() / columns();
        return new int[] {left() + column * cell, TOP + row * CELL_HEIGHT, cell};
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        buttonList.add(new GuiButtonExt(DONE, width / 2 - 100, height - 24, 200, 20, "完了"));
    }
    @Override protected void actionPerformed(GuiButton button) { if (button.id == DONE) mc.displayGuiScreen(parent); }
    /** i番目の形を選びます。 */
    void choose(int i) {
        if (i < 0 || i >= RouteBadge.DESIGNS.length) return;
        route.badge = RouteBadge.DESIGNS[i][1];
        book.save(route);
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (button != 0 || mc != null && mc.currentScreen != this) return;
        for (int i = 0; i < RouteBadge.DESIGNS.length; i++) {
            int[] at = cell(i);
            if (at != null && x >= at[0] && x < at[0] + at[2] && y >= at[1] && y < at[1] + CELL_HEIGHT - 2) { choose(i); return; }
        }
    }
    void scrollBy(int rows) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + rows));
        if (next != scroll) scroll = next;
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -1 : 1);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    @Override public GuiScreen map() { return map; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        background(mouseX, mouseY);
        drawCenteredString(fontRendererObj, fontRendererObj.trimStringToWidth("記号の形: " + route.name, panelWidth()), width / 2, 6, 0xFFFFFF);
        String symbol = route.symbol.isEmpty() ? "A" : route.symbol;
        for (int i = 0; i < RouteBadge.DESIGNS.length; i++) {
            int[] at = cell(i);
            if (at == null) continue;
            String[] design = RouteBadge.DESIGNS[i];
            boolean chosen = design[1].equals(route.badge), over = mouseX >= at[0] && mouseX < at[0] + at[2] && mouseY >= at[1] && mouseY < at[1] + CELL_HEIGHT - 2;
            if (chosen || over) drawRect(at[0] + 1, at[1], at[0] + at[2] - 1, at[1] + CELL_HEIGHT - 2, chosen ? 0x60FFFFFF : 0x30FFFFFF);
            RouteBadge.Style style = design[1].isEmpty() ? RouteBadge.style(route.name, symbol, route.rgb(), true) : RouteBadge.design(design[1], symbol, route.rgb());
            RouteBadge.draw(style.form == RouteBadge.Form.SHINKANSEN ? RouteBadge.SHINKANSEN : symbol, style, at[0] + (at[2] - BADGE) / 2, at[1] + 2, BADGE);
            String name = fontRendererObj.trimStringToWidth(design[0], at[2] - 4);
            fontRendererObj.drawStringWithShadow(name, at[0] + (at[2] - fontRendererObj.getStringWidth(name)) / 2, at[1] + BADGE + 5, chosen ? 0xFFFFA0 : 0xE0E0E0);
        }
        if (maxScroll() > 0) RouteListScreen.scrollBar(left() + panelWidth() + 3, TOP, visibleRows(), (RouteBadge.DESIGNS.length + columns() - 1) / columns(), scroll);
        super.drawScreen(mouseX, mouseY, ticks);
    }
}
