package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 実在の路線から、路線図に加えるものを選びます。路線の一覧と同じ分類と順で、畳んで並べます。基準にする駅を選ぶときは、同じ画面で駅を並べます。 */
final class RouteCatalogScreen extends MapScreen {
    static final int DONE = 1, BASE = 2, ADD_ALL = 3, ADD_EVERY = 4, GROUP_ADD = 100, FIRST_ROW = 1000, LIST_TOP = 70, ROW = 22, BUTTON = 50, BUILT_WIDTH = 104, GROUP_WIDTH = 58;
    /** 「線路がある路線」とみなす長さ(ブロック)と割合です。交差や並走による短い一致を除きます。 */
    private static final double MIN_BUILT = 1000, MIN_SHARE = 0.5;

    private final GuiScreen parent, map;
    private final RouteBook book;
    private final RouteCatalog catalog = RouteCatalog.get();
    /** 開いている分類です。ゲームを終えるまで覚えます。 */
    private static final Set<String> opened = new HashSet<String>();
    private final Map<String, List<Integer>> groups = RouteGroups.catalog(catalog.entries);
    /** 並べる行です。分類の見出しは名前(String)、路線と駅は番号(Integer)です。 */
    private final List<Object> rows = new ArrayList<Object>();
    private final List<String> stations = new ArrayList<String>();
    private final List<double[]> positions = new ArrayList<double[]>();
    private GuiTextField search;
    private String filter = "";
    private int scroll;
    private boolean choosing;
    private RouteCoverage shown;

    RouteCatalogScreen(GuiScreen parent, GuiScreen map, RouteBook book) {
        this.parent = parent; this.map = map; this.book = book;
        Set<String> known = new HashSet<String>();
        for (RouteCatalog.Entry entry : catalog.all) for (int i = 0; i < entry.stations.length; i++) if (!entry.stations[i].isEmpty() && known.add(entry.stations[i])) {
            stations.add(entry.stations[i]); positions.add(new double[] {entry.stationX[i], entry.stationZ[i]});
        }
    }
    int visibleRows() { return Math.max(1, (height - 30 - LIST_TOP) / ROW); }
    int maxScroll() { return Math.max(0, rows.size() - visibleRows()); }
    private static double share(RouteCoverage coverage, RouteCatalog.Entry entry) {
        return coverage == null ? 0 : coverage.built(entry)[0];
    }
    /** 割合か長さのどちらかが足りれば、線路がある路線です。 */
    static boolean hasTrack(double[] built) { return built[0] >= MIN_SHARE || built[1] >= MIN_BUILT; }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        boolean focused = search != null && search.isFocused();
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(search);
        search = new GuiTextField(fontRendererObj, searchLeft() + 25, 45, left() + panelWidth() - searchLeft() - 26, 18);
        search.setMaxStringLength(30); search.setText(filter); search.setFocused(focused);
        refresh();
    }
    private int searchLeft() { return left() + BUILT_WIDTH + GROUP_WIDTH + 8; }
    @SuppressWarnings("unchecked") private void refresh() {
        shown = RouteMap.coverage();
        rows.clear();
        if (choosing) { for (int i = 0; i < stations.size(); i++) if (RouteSearch.station(stations.get(i), filter)) rows.add(i); }
        else for (Map.Entry<String, List<Integer>> group : groups.entrySet()) {
            List<Integer> found = new ArrayList<Integer>();
            for (int i : group.getValue()) if (RouteSearch.route(catalog.entries.get(i).name, catalog.entries.get(i).symbol, filter)) found.add(i);
            if (found.isEmpty()) continue;
            rows.add(group.getKey());
            // 検索中は、合う路線が見えるよう分類を開いて並べます。
            if (searching() || opened.contains(group.getKey())) rows.addAll(found);
        }
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        buttonList.clear();
        int left = left(), panel = panelWidth(), right = left + panel;
        buttonList.add(new GuiButtonExt(BASE, right - 90, 20, 90, 20, choosing ? "やめる" : "基準点を選ぶ"));
        GuiButton all = new GuiButtonExt(ADD_ALL, left, 44, BUILT_WIDTH, 20, "線路がある路線を追加");
        all.enabled = !choosing && shown != null;
        buttonList.add(all);
        GuiButton every = new GuiButtonExt(ADD_EVERY, left + BUILT_WIDTH + 2, 44, GROUP_WIDTH, 20, "すべて追加");
        every.enabled = !choosing && book.alignment != null && catalog.entries.stream().anyMatch(entry -> book.find(entry) == null);
        buttonList.add(every);
        for (int row = 0; row < visibleRows() && scroll + row < rows.size(); row++) {
            if (rows.get(scroll + row) instanceof String) {
                String group = (String) rows.get(scroll + row);
                boolean complete = added(group) == groups.get(group).size();
                GuiButton add = new GuiButtonExt(GROUP_ADD + new ArrayList<String>(groups.keySet()).indexOf(group), right - GROUP_WIDTH, LIST_TOP + row * ROW, GROUP_WIDTH, 20, complete ? "追加済み" : "すべて追加");
                add.enabled = !complete && book.alignment != null;
                buttonList.add(add);
                continue;
            }
            int index = (Integer) rows.get(scroll + row);
            GuiButton button = new GuiButtonExt(FIRST_ROW + index, right - BUTTON, LIST_TOP + row * ROW, BUTTON, 20,
                choosing ? "選ぶ" : book.find(catalog.entries.get(index)) == null ? "追加" : "§7外す");
            button.enabled = choosing || book.alignment != null;
            buttonList.add(button);
        }
        buttonList.add(new GuiButtonExt(DONE, width / 2 - 100, height - 24, 200, 20, "完了"));
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == DONE) { mc.displayGuiScreen(parent); return; }
        if (button.id == BASE) { choosing = !choosing; filter = ""; search.setText(""); scroll = 0; }
        else if (button.id == ADD_ALL) addBuilt();
        else if (button.id == ADD_EVERY) book.addAll(catalog.entries, book.alignment);
        else if (button.id >= GROUP_ADD && button.id < GROUP_ADD + groups.size()) book.addAll(entries(new ArrayList<String>(groups.keySet()).get(button.id - GROUP_ADD)), book.alignment);
        else if (button.id >= FIRST_ROW) {
            int index = button.id - FIRST_ROW;
            if (choosing) {
                RouteEditor.chooseBase(stations.get(index), positions.get(index)[0], positions.get(index)[1]);
                mc.displayGuiScreen(map);
                return;
            }
            Route route = book.find(catalog.entries.get(index));
            if (route == null) book.add(catalog.entries.get(index), book.alignment); else book.delete(route);
        } else return;
        refresh();
    }
    private List<RouteCatalog.Entry> entries(String group) {
        List<RouteCatalog.Entry> result = new ArrayList<RouteCatalog.Entry>();
        for (int index : groups.get(group)) result.add(catalog.entries.get(index));
        return result;
    }
    private int added(String group) {
        int result = 0;
        for (RouteCatalog.Entry entry : entries(group)) if (book.find(entry) != null) result++;
        return result;
    }
    private boolean searching() { return !filter.trim().isEmpty(); }
    List<Object> rows() { return rows; }
    void open(String group, boolean value) { if (value) opened.add(group); else opened.remove(group); refresh(); }
    /** 分類の見出しを押したときに開閉する、その行の分類です。なければnullです。 */
    private String header(int x, int y) {
        int slot = y < LIST_TOP ? -1 : (y - LIST_TOP) / ROW;
        if (slot < 0 || slot >= visibleRows() || scroll + slot >= rows.size() || (y - LIST_TOP) % ROW >= 20 || x < left() || x >= left() + panelWidth() - GROUP_WIDTH - 2 || searching()) return null;
        Object row = rows.get(scroll + slot);
        return row instanceof String ? (String) row : null;
    }
    private void addBuilt() {
        List<RouteCatalog.Entry> built = new ArrayList<RouteCatalog.Entry>();
        for (RouteCatalog.Entry entry : catalog.entries) if (hasTrack(shown.built(entry))) built.add(entry);
        book.addAll(built, shown.alignment);
    }
    private String status() {
        if (!RouteMap.surveyed()) return "位置を計算中...";
        if (book.alignment == null) return "§e位置が分かりません。基準点を選んでください";
        if (book.alignment.confirmed()) return "位置: 線路の形に合わせ済み";
        return "§e位置: 仮 (線路の記録が増えると自動で合わせます)";
    }
    /** 欄の中身が変わっていれば、一覧を絞り込み直します。日本語入力のMODは文字を欄へ直接書き込むことがあります。 */
    private void search() { if (!filter.equals(search.getText())) { filter = search.getText(); scroll = 0; refresh(); } }
    @Override public void updateScreen() {
        search.updateCursorCounter(); search();
        RouteMap.survey();
        if (shown != RouteMap.coverage()) refresh();
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button); search.mouseClicked(x, y, button);
        String group = button == 0 ? header(x, y) : null;
        if (group == null) return;
        mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.func_147674_a(new net.minecraft.util.ResourceLocation("gui.button.press"), 1));
        open(group, !opened.contains(group));
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (search.textboxKeyTyped(character, key)) search();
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
        if (wheel != 0) scrollBy(wheel > 0 ? -3 : 3);
    }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override public GuiScreen map() { return map; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        background(mouseX, mouseY);
        int left = left(), panel = panelWidth(), space = panel - BUTTON - 40 - RouteListScreen.INDENT;
        drawCenteredString(fontRendererObj, choosing ? "場所の分かる駅を選ぶ" : "実在の路線  §7© OpenStreetMap contributors", width / 2, 6, 0xFFFFFF);
        fontRendererObj.drawSplitString(status(), left, fontRendererObj.getStringWidth(status()) > panel - 96 ? 21 : 26, panel - 96, 0xFFFFFF);
        drawString(fontRendererObj, "検索", searchLeft(), 50, 0xFFFFFF);
        search.drawTextBox();
        for (int row = 0; row < visibleRows() && scroll + row < rows.size(); row++) {
            int y = LIST_TOP + row * ROW;
            if (rows.get(scroll + row) instanceof String) {
                String group = (String) rows.get(scroll + row);
                RouteListScreen.header(fontRendererObj, group, "追加済み " + added(group) + "/" + groups.get(group).size(), left, y, panel - GROUP_WIDTH - 8, searching() || opened.contains(group), group.equals(header(mouseX, mouseY)), 0xFFFFFF);
                continue;
            }
            int index = (Integer) rows.get(scroll + row);
            if (choosing) { drawString(fontRendererObj, stations.get(index), left + 10, y + 6, 0xFFFFFF); continue; }
            RouteCatalog.Entry entry = catalog.entries.get(index);
            int x = left + RouteListScreen.INDENT;
            drawRect(x, y, x + 6, y + 20, 0xFF000000 | entry.rgb);
            RouteBadge.draw(RouteBadge.symbol(entry), RouteBadge.style(entry), x + 10, y + 1, 18);
            RouteListScreen.title(fontRendererObj, entry.name, entry.stationCount() + "駅" + (shown == null ? "" : "・線路 " + Math.round(share(shown, entry) * 100) + "%"), x + 32, y, space, 0xFFFFFF);
        }
        RouteListScreen.scrollBar(left + panel + 3, LIST_TOP, visibleRows(), rows.size(), scroll);
        super.drawScreen(mouseX, mouseY, ticks);
    }
}
