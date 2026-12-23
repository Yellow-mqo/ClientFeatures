package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 登録した路線の駅を探す画面です。選ぶと地図へ戻り、その駅を中央に表示します。 */
final class StationSearchScreen extends MapScreen {
    /** 選んだ駅の位置へ、地図を動かします。 */
    interface Target { void move(double x, double z); }
    static final int DONE = 1, LIST_TOP = 48, ROW = RouteListScreen.ROW, BADGE = 16, MAX_BADGES = 6;

    private final GuiScreen map;
    private final RouteBook book;
    private final Target target;
    private StationIndex index;
    private List<StationIndex.Found> rows = Collections.emptyList();
    private GuiTextField search;
    String filter = "";
    private int scroll;

    /** 路線図そのものを隠しているかどうかです。 */
    private final boolean layerHidden;

    /** 選んだ後と閉じた後に戻る画面です。 */
    private final GuiScreen origin;
    StationSearchScreen(GuiScreen map, RouteBook book, boolean layerHidden, Target target) { this(map, map, book, layerHidden, target); }
    StationSearchScreen(GuiScreen origin, GuiScreen map, RouteBook book, boolean layerHidden, Target target) { this.origin = origin; this.map = map; this.book = book; this.layerHidden = layerHidden; this.target = target; }

    int visibleRows() { return Math.max(1, (height - 30 - LIST_TOP) / ROW); }
    int maxScroll() { return Math.max(0, rows.size() - visibleRows()); }
    List<StationIndex.Found> rows() { return rows; }

    @SuppressWarnings("unchecked") @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        book.reload();
        index = new StationIndex(book);
        // 開いてすぐ入力できるようにします。
        boolean focused = search == null || search.isFocused();
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(search);
        search = new GuiTextField(fontRendererObj, left() + 31, 23, panelWidth() - 32, 18);
        search.setMaxStringLength(30); search.setText(filter); search.setFocused(focused);
        buttonList.clear();
        buttonList.add(new GuiButtonExt(DONE, width / 2 - 100, height - 24, 200, 20, origin == map ? "地図へ戻る" : "線路の区間へ戻る"));
        rows = index.search(filter);
        scrollBy(0);
    }
    void filter(String text) {
        if (filter.equals(text)) return;
        filter = text; scroll = 0; rows = index.search(filter);
    }
    void scrollBy(int amount) { scroll = Math.max(0, Math.min(maxScroll(), scroll + amount)); }
    /** その位置にある駅の、一覧での番号です。なければ-1です。 */
    int at(int x, int y) {
        int slot = y < LIST_TOP ? -1 : (y - LIST_TOP) / ROW;
        return x >= left() && x < left() + panelWidth() && slot >= 0 && slot < visibleRows() && (y - LIST_TOP) % ROW < ROW - 2 && scroll + slot < rows.size() ? scroll + slot : -1;
    }
    private void choose(int row) {
        if (row < 0 || row >= rows.size()) return;
        mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1));
        target.move(rows.get(row).x, rows.get(row).z);
        mc.displayGuiScreen(origin);
    }
    @Override protected void actionPerformed(GuiButton button) { if (button.id == DONE) mc.displayGuiScreen(origin); }
    /** 日本語入力のMODは文字を入力欄へ直接書き込むため、キー入力ではなく中身の変化を見ます。 */
    @Override public void updateScreen() { search.updateCursorCounter(); filter(search.getText()); }
    @Override protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button); search.mouseClicked(x, y, button);
        if (button == 0) choose(at(x, y));
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -1 : 1);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(origin);
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) { filter(search.getText()); if (!filter.trim().isEmpty()) choose(0); }
        else if (search.textboxKeyTyped(character, key)) filter(search.getText());
        else if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override MapIcon opener() { return MapIcon.SEARCH; }
    @Override public GuiScreen map() { return map; }
    @Override GuiScreen origin() { return origin; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        background(mouseX, mouseY);
        GlyphPages.check(mc.getTextureManager());
        int left = left(), panel = panelWidth(), right = left + panel, hovered = at(mouseX, mouseY);
        drawCenteredString(fontRendererObj, "駅を検索", width / 2, 6, 0xFFFFFF);
        drawString(fontRendererObj, "検索", left + 4, 28, 0xFFFFFF);
        search.drawTextBox();
        if (filter.isEmpty()) fontRendererObj.drawString("駅名・よみ・ローマ字・駅番号", left + 37, 28, 0x707070);
        String message = index.all().isEmpty() ? "路線を登録すると、その駅を検索できます。" : rows.isEmpty() && !filter.trim().isEmpty() ? "「" + filter.trim() + "」に合う駅はありません。" : "";
        drawCenteredString(fontRendererObj, message, width / 2, LIST_TOP + 6, 0xE2E2E2);
        for (int slot = 0; slot < visibleRows() && scroll + slot < rows.size(); slot++) {
            StationIndex.Found found = rows.get(scroll + slot);
            int y = LIST_TOP + slot * ROW, edge = badges(found, right - 4, y + (ROW - 2 - BADGE) / 2, false), space = edge - left - 10;
            drawRect(left, y, right, y + ROW - 2, scroll + slot == hovered ? 0xC0656565 : 0x80272727);
            badges(found, right - 4, y + (ROW - 2 - BADGE) / 2, true);
            GlyphPages.use(found.name); GlyphPages.use(found.kana); GlyphPages.use(routes(found));
            // 地図に印の出ない駅は、名前を暗くして理由を添えます。
            String state = layerHidden ? "路線図が非表示" : found.hidden() ? "非表示" : "";
            if (!state.isEmpty()) { space -= fontRendererObj.getStringWidth(state) + 6; fontRendererObj.drawStringWithShadow(state, edge - 4 - fontRendererObj.getStringWidth(state), y + 1, 0xFFB45A); }
            String name = fontRendererObj.trimStringToWidth(found.name, space), reading = found.kana.isEmpty() ? found.roman : found.kana;
            fontRendererObj.drawStringWithShadow(name, left + 5, y + 1, state.isEmpty() ? 0xFFFFFF : 0xA0A0A0);
            int used = fontRendererObj.getStringWidth(name) + 6;
            if (fontRendererObj.getStringWidth(reading) <= space - used) fontRendererObj.drawStringWithShadow(reading, left + 5 + used, y + 1, 0xA0A0A0);
            fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(routes(found), edge - left - 10), left + 5, y + 11, 0xA0A0A0);
        }
        RouteListScreen.scrollBar(right + 3, LIST_TOP, visibleRows(), rows.size(), scroll);
        super.drawScreen(mouseX, mouseY, ticks);
    }
    private static String routes(StationIndex.Found found) {
        StringBuilder result = new StringBuilder();
        for (Route route : found.routes) result.append(result.length() == 0 ? "" : " / ").append(route.name).append(found.hidden(route) ? "(非表示)" : "");
        return result.toString();
    }
    /** 乗り入れる路線の記号を右端から並べ、左端の位置を返します。同じ見た目の記号は1つにし、非表示の路線の記号は、すべて非表示の駅でだけ出します。 */
    private int badges(StationIndex.Found found, int right, int y, boolean draw) {
        Map<String, Route> symbols = new LinkedHashMap<String, Route>();
        boolean all = found.hidden();
        for (Route route : found.routes) if (!RouteBadge.symbol(route).isEmpty() && (all || !found.hidden(route))) {
            RouteBadge.Style style = RouteBadge.style(route);
            symbols.putIfAbsent(RouteBadge.symbol(route) + style.form + style.color, route);
        }
        List<Route> shown = new ArrayList<Route>(symbols.values());
        int extra = shown.size() - MAX_BADGES;
        String more = extra > 0 ? "+" + extra : "";
        if (extra > 0) shown = shown.subList(0, MAX_BADGES);
        int x = right - fontRendererObj.getStringWidth(more);
        if (draw && extra > 0) fontRendererObj.drawStringWithShadow(more, x, y + 4, 0xA0A0A0);
        if (extra > 0) x -= 3;
        x -= shown.size() * (BADGE + 2);
        if (draw) for (int i = 0; i < shown.size(); i++) RouteBadge.draw(RouteBadge.symbol(shown.get(i)), RouteBadge.style(shown.get(i)), x + i * (BADGE + 2) + 2, y, BADGE);
        return x;
    }
}
