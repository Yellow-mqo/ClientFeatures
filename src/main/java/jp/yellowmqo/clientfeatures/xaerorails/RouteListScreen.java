package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 今のワールド・次元の路線の一覧です。会社などの分類ごとに畳んで並べます。変更はすぐに反映します。 */
final class RouteListScreen extends MapScreen {
    static final int DONE = 1, CREATE = 4, FOLDER = 5, CATALOG = 6, SHOW_ALL = 7, CLEAR_ONLY = 8, SORT_ALL = 9, TOGGLE = 2000, EDIT = 3000, ONLY = 4000, GROUP_TOGGLE = 5000, GROUP_ONLY = 6000, GRIP = 7000, GROUP_SORT = 8000;
    static final int CREATE_TOP = 29, SEARCH_TOP = 53, COLUMN_TOP = 75, LIST_TOP = 98, ROW = 22, TOGGLE_WIDTH = 50, EDIT_WIDTH = 40, ONLY_WIDTH = 34, SORT_WIDTH = 34, INDENT = 12;
    /** 開いている分類です。ゲームを終えるまで覚えます。 */
    private static final Set<String> opened = new HashSet<String>();

    private final GuiScreen map;
    private final RouteBook book;
    /** 並べる行です。分類の見出しは名前(String)、路線は一覧での位置(Integer)です。 */
    private final List<Object> rows = new ArrayList<Object>();
    /** 分類の名前と、その中で検索に合う路線の位置です。 */
    private final List<String> groups = new ArrayList<String>();
    private final Map<String, List<Integer>> members = new HashMap<String, List<Integer>>();
    private FolderButton folder;
    private GuiTextField search;
    private String filter = "";
    private int scroll;
    private String error = "";
    /** 六つの点をつかんで動かしている路線です。離すまでは、行の並びだけを変えます。 */
    private Route dragged;
    private int dragY, dragTicks;

    RouteListScreen(GuiScreen map, RouteBook book) { this.map = map; this.book = book; }

    int visibleRows() { return Math.max(1, (height - 30 - LIST_TOP) / ROW); }
    /** 分類の見出しの、右の数の右端までの幅です。地はその6右まで塗り、2空けて「整列」の列が始まります。 */
    int heading() { return panelWidth() - EDIT_WIDTH - TOGGLE_WIDTH - ONLY_WIDTH - SORT_WIDTH - 14; }
    int maxScroll() { return Math.max(0, rows.size() - visibleRows()); }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        book.reload();
        boolean focused = search != null && search.isFocused();
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(search);
        search = new GuiTextField(fontRendererObj, left() + 31, SEARCH_TOP, panelWidth() - 32, 18);
        search.setMaxStringLength(30); search.setText(filter); search.setFocused(focused);
        refresh();
    }
    private void refresh() {
        dragged = null;
        rows.clear(); groups.clear(); members.clear();
        boolean searching = !filter.trim().isEmpty();
        for (Map.Entry<String, List<Integer>> group : RouteGroups.split(book.routes()).entrySet()) {
            List<Integer> found = new ArrayList<Integer>();
            for (int index : group.getValue()) if (RouteSearch.matches(book.routes().get(index), filter)) found.add(index);
            if (found.isEmpty()) continue;
            groups.add(group.getKey()); members.put(group.getKey(), found);
            rows.add(group.getKey());
            // 検索中は、合う路線が見えるよう分類を開いて並べます。
            if (searching || opened.contains(group.getKey())) rows.addAll(found);
        }
        buttons();
    }
    /** 今の行の並びとスクロールの位置に合わせて、ボタンを置きます。 */
    @SuppressWarnings("unchecked") private void buttons() {
        boolean searching = filterActive();
        buttonList.clear();
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        int left = left(), panel = panelWidth(), right = left + panel;
        int half = (panel - 4) / 2;
        boolean picking = book.picking();
        int edit = right - EDIT_WIDTH, toggle = edit - 2 - TOGGLE_WIDTH, only = toggle - 2 - ONLY_WIDTH, arranging = only - 2 - SORT_WIDTH;
        buttonList.add(new GuiButtonExt(CATALOG, left, CREATE_TOP, half, 20, "実在の路線"));
        buttonList.add(new GuiButtonExt(CREATE, right - half, CREATE_TOP, half, 20, "新しい路線"));
        // 一括の操作は、1つずつ操作するボタンの列の上に置きます。
        GuiButton all = new GuiButtonExt(SHOW_ALL, toggle, COLUMN_TOP, TOGGLE_WIDTH, 20, "全表示");
        all.enabled = !picking && book.routes().stream().anyMatch(route -> route.hidden);
        buttonList.add(all);
        GuiButton clear = new GuiButtonExt(CLEAR_ONLY, only, COLUMN_TOP, ONLY_WIDTH, 20, "解除");
        clear.enabled = picking;
        buttonList.add(clear);
        GuiButton sort = new GuiButtonExt(SORT_ALL, arranging, COLUMN_TOP, SORT_WIDTH, 20, "整列");
        // 検索中は、並べ直す路線の一部しか見えないため使えません。
        sort.enabled = !searching && members.values().stream().anyMatch(places -> !book.sorted(places));
        buttonList.add(sort);
        for (int row = 0; row < visibleRows() && scroll + row < rows.size(); row++) {
            Object value = rows.get(scroll + row);
            int y = LIST_TOP + row * ROW;
            if (value instanceof String) {
                int group = groups.indexOf(value), shown = shownCount((String) value), total = members.get(value).size();
                buttonList.add(new PickButton(GROUP_ONLY + group, only, y, members.get(value).stream().allMatch(each -> book.routes().get(each).only)));
                // 「のみ」で選んでいる間は、表示・非表示の代わりに選んだ路線を描くため、切り替えのボタンを出しません。
                if (!picking) buttonList.add(new GuiButtonExt(GROUP_TOGGLE + group, toggle, y, TOGGLE_WIDTH, 20, shown == total ? "表示" : shown == 0 ? "§7非表示" : "§e一部"));
                GuiButton arrange = new GuiButtonExt(GROUP_SORT + group, arranging, y, SORT_WIDTH, 20, "整列");
                arrange.enabled = !searching && !book.sorted(members.get(value));
                buttonList.add(arrange);
                continue;
            }
            int index = (Integer) value;
            GuiButton grip = new GripButton(GRIP + index, left, y, book.routes().get(index) == dragged);
            // 検索中は、間にある路線が見えず、どこへ動くか分からないため使えません。
            grip.enabled = !searching && members.get(RouteGroups.of(book.routes().get(index))).size() > 1;
            buttonList.add(grip);
            buttonList.add(new PickButton(ONLY + index, only, y, book.routes().get(index).only));
            if (!picking) buttonList.add(new GuiButtonExt(TOGGLE + index, toggle, y, TOGGLE_WIDTH, 20, book.routes().get(index).hidden ? "§7非表示" : "表示"));
            buttonList.add(new GuiButtonExt(EDIT + index, edit, y, EDIT_WIDTH, 20, "編集"));
        }
        buttonList.add(new GuiButtonExt(DONE, width / 2 - 100, height - 24, 200, 20, "完了"));
        folder = new FolderButton(FOLDER, right - 20, height - 24);
        buttonList.add(folder);
    }
    private int shownCount(String group) {
        int result = 0;
        for (int index : members.get(group)) if (book.shown(book.routes().get(index))) result++;
        return result;
    }
    /** 「のみ」で選ぶか、選ぶのをやめます。変わった路線だけを保存します。 */
    private void pick(Collection<Route> routes, boolean value) {
        for (Route route : routes) if (route.only != value) { route.only = value; book.save(route); }
    }
    private List<Route> routes(String group) {
        List<Route> result = new ArrayList<Route>();
        for (int index : members.get(group)) result.add(book.routes().get(index));
        return result;
    }
    private void setGroup(String group, boolean hidden) {
        for (int index : members.get(group)) {
            Route route = book.routes().get(index);
            if (route.hidden != hidden) { route.hidden = hidden; book.save(route); }
        }
    }
    /** 分類を開くか閉じます。 */
    void toggleGroup(String group) { open(group, !opened.contains(group)); }
    /** テストで、ほかのテストが開いた分類を閉じます。 */
    static void closeGroups() { opened.clear(); }
    void open(String group, boolean value) { if (value) opened.add(group); else opened.remove(group); refresh(); }
    List<Object> rows() { return rows; }
    @Override protected void actionPerformed(GuiButton button) {
        int index = button.id % 1000;
        if (button.id == DONE) { mc.displayGuiScreen(map); return; }
        if (button.id == SHOW_ALL) { for (Route route : book.routes()) if (route.hidden) { route.hidden = false; book.save(route); } }
        else if (button.id == CLEAR_ONLY) pick(book.routes(), false);
        else if (button.id == SORT_ALL) book.sort(members.values());
        else if (button.id >= GROUP_SORT) { if (index < groups.size()) book.sort(Collections.singleton(members.get(groups.get(index)))); }
        else if (button.id >= GRIP) { if (index < book.routes().size()) { dragged = book.routes().get(index); dragTicks = 0; buttons(); } return; }
        else if (button.id >= GROUP_ONLY) { if (index < groups.size()) { List<Route> routes = routes(groups.get(index)); pick(routes, !routes.stream().allMatch(route -> route.only)); } }
        else if (button.id >= GROUP_TOGGLE) { if (index < groups.size()) { String group = groups.get(index); setGroup(group, shownCount(group) > 0); } }
        else if (button.id >= ONLY) { if (index < book.routes().size()) { Route route = book.routes().get(index); pick(Collections.singleton(route), !route.only); } }
        else if (button.id == FOLDER) openFolder();
        else if (button.id == CATALOG) { mc.displayGuiScreen(new RouteCatalogScreen(this, map, book)); return; }
        else if (button.id == CREATE) { Route route = book.create(); book.save(route); edit(route); return; }
        else if (index >= book.routes().size() || button.id < TOGGLE) return;
        else if (button.id < EDIT) { Route route = book.routes().get(index); route.hidden = !route.hidden; book.save(route); }
        else { edit(book.routes().get(index)); return; }
        refresh();
    }
    private void edit(Route route) { mc.displayGuiScreen(new RouteEditScreen(this, map, book, route)); }
    private void openFolder() {
        try { Files.createDirectories(book.folder); Desktop.getDesktop().open(book.folder.toFile()); error = ""; }
        catch (IOException | UnsupportedOperationException | SecurityException | IllegalArgumentException exception) { error = "フォルダーを開けませんでした"; }
    }
    void scrollBy(int rows) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + rows));
        if (next == scroll) return;
        scroll = next;
        if (dragged != null) drag(dragY); else buttons();
    }
    /** つかんだ路線の行を、カーソルの高さへ移します。同じ分類の中だけで動きます。 */
    private void drag(int y) {
        dragY = y;
        Integer index = book.routes().indexOf(dragged);
        int from = rows.indexOf(index), first = rows.indexOf(RouteGroups.of(dragged)) + 1;
        if (from < 0) { refresh(); return; }
        int last = first + members.get(RouteGroups.of(dragged)).size() - 1;
        int slot = Math.max(0, Math.min(visibleRows() - 1, Math.floorDiv(y - LIST_TOP, ROW)));
        rows.remove(from); rows.add(Math.max(first, Math.min(last, scroll + slot)), index);
        buttons();
    }
    /** 離したときの並びを保存します。 */
    private void drop() {
        String group = RouteGroups.of(dragged);
        List<Integer> places = members.get(group);
        int first = rows.indexOf(group) + 1;
        List<Route> sorted = new ArrayList<Route>();
        for (Object row : rows.subList(first, first + places.size())) sorted.add(book.routes().get((Integer) row));
        if (!sorted.equals(routes(group))) book.arrange(places, sorted);
        refresh();
    }
    @Override protected void mouseClickMove(int x, int y, int button, long time) {
        if (dragged != null && button == 0) drag(y); else super.mouseClickMove(x, y, button, time);
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (dragged != null && button == 0) drop();
    }
    void filter(String text) {
        if (filter.equals(text)) return;
        filter = text; scroll = 0; refresh();
    }
    /** 日本語入力のMODは文字を入力欄へ直接書き込むため、キー入力ではなく中身の変化を見ます。 */
    @Override public void updateScreen() {
        search.updateCursorCounter(); filter(search.getText());
        // 一覧の上か下の外まで動かしている間は、2tickごとに1行ずつ送ります。
        if (dragged != null && ++dragTicks % 2 == 0) scrollBy(dragY < LIST_TOP ? -1 : dragY >= LIST_TOP + visibleRows() * ROW ? 1 : 0);
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (dragged != null) return;
        super.mouseClicked(x, y, button); search.mouseClicked(x, y, button);
        dragY = y;
        if (dragged != null) return;
        // 分類の見出しのボタンより左を押すと、開くか閉じます。
        int slot = y < LIST_TOP ? -1 : (y - LIST_TOP) / ROW, row = scroll + slot;
        if (button == 0 && slot >= 0 && slot < visibleRows() && row < rows.size() && rows.get(row) instanceof String && !filterActive()
            && x >= left() && x < left() + heading() + 6 && (y - LIST_TOP) % ROW < 20) {
            mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.func_147674_a(new net.minecraft.util.ResourceLocation("gui.button.press"), 1));
            toggleGroup((String) rows.get(row));
        }
    }
    private boolean filterActive() { return !filter.trim().isEmpty(); }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -1 : 1);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(map);
        else if (search.textboxKeyTyped(character, key)) filter(search.getText());
        else if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override public GuiScreen map() { return map; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        // 動かしている間は、通り過ぎるボタンを光らせません。
        if (dragged != null) mouseX = mouseY = -1;
        background(mouseX, mouseY);
        int left = left(), panel = panelWidth(), space = panel - EDIT_WIDTH - TOGGLE_WIDTH - ONLY_WIDTH - 40 - INDENT;
        drawCenteredString(fontRendererObj, error.isEmpty() ? "路線" : "§c" + error, width / 2, 6, 0xFFFFFF);
        if (book.routes().isEmpty()) drawCenteredString(fontRendererObj, "「実在の路線」から選ぶか、「新しい路線」で駅を登録します。", width / 2, LIST_TOP + 6, 0xE2E2E2);
        else if (rows.isEmpty()) drawCenteredString(fontRendererObj, "「" + filter.trim() + "」に合う路線はありません。", width / 2, LIST_TOP + 6, 0xE2E2E2);
        drawString(fontRendererObj, "路線を作成", left, 18, 0xFFFFFF);
        drawRect(left + fontRendererObj.getStringWidth("路線を作成") + 5, 22, left + panel, 23, 0xFF909090);
        drawString(fontRendererObj, "検索", left + 4, SEARCH_TOP + 5, 0xFFFFFF);
        search.drawTextBox();
        int heading = heading();
        for (int row = 0; row < visibleRows() && scroll + row < rows.size(); row++) {
            Object value = rows.get(scroll + row);
            int y = LIST_TOP + row * ROW;
            if (value instanceof String) {
                String group = (String) value;
                int shown = shownCount(group), total = members.get(group).size();
                boolean open = filterActive() || opened.contains(group), over = !filterActive() && mouseY >= y && mouseY < y + 20 && mouseX >= left && mouseX < left + heading + 6;
                header(fontRendererObj, group, shown + "/" + total, left, y, heading, open, over, shown == 0 ? 0x909090 : 0xFFFFFF);
                continue;
            }
            Route route = book.routes().get((Integer) value);
            int x = left + INDENT;
            if (route == dragged) drawRect(left, y - 1, left + panel, y + 21, 0x50FFFFFF);
            drawRect(x, y, x + 6, y + 20, 0xFF000000 | route.rgb());
            RouteBadge.draw(RouteBadge.symbol(route), RouteBadge.style(route), x + 10, y + 1, 18);
            title(fontRendererObj, route.name, route.stations() + "駅" + (route.loop ? "・環状" : ""), x + 32, y, space, book.shown(route) ? 0xFFFFFF : 0x909090);
        }
        RouteListScreen.scrollBar(left + panel + 3, LIST_TOP, visibleRows(), rows.size(), scroll);
        super.drawScreen(mouseX, mouseY, ticks);
        if (folder.over(mouseX, mouseY)) drawHoveringText(Arrays.asList("フォルダーを開く", "§7このワールドの路線のファイルが入っています。", "§7控えを取ったり、ほかの人に渡したりできます。"), mouseX, mouseY, fontRendererObj);
    }
    /** 分類の見出しを描きます。幅は、右の数の右端までです。 */
    static void header(FontRenderer font, String group, String count, int left, int y, int width, boolean open, boolean over, int color) {
        drawRect(left, y, left + width + 6, y + 20, over ? 0x70606060 : 0x50000000);
        font.drawStringWithShadow(open ? "▼" : "▶", left + 4, y + 6, 0xC0C0C0);
        // 小さい画面で名前が切れるときは、数より名前を優先します。
        boolean crowded = font.getStringWidth(group) > width - 24 - font.getStringWidth(count);
        font.drawStringWithShadow(font.trimStringToWidth(group, crowded ? width - 16 : width), left + 16, y + 6, color);
        if (!crowded) font.drawStringWithShadow(count, left + width - font.getStringWidth(count), y + 6, 0xA0A0A0);
    }
    /** 路線名を、欄の幅に収まらなければ2行に分けます。2行目は、右下の駅数の分だけ狭くします。それでも収まらない分は「…」にします。 */
    static List<String> lines(FontRenderer font, String name, int width, int last) {
        if (font.getStringWidth(name) <= width) return Collections.singletonList(name);
        String first = font.trimStringToWidth(name, width);
        // 括弧から後ろが2行目に収まるときは、括弧の前で分けます。
        int bracket = name.indexOf('(');
        if (bracket > 0 && bracket < first.length() && font.getStringWidth(name.substring(bracket)) <= last) first = name.substring(0, bracket);
        String rest = name.substring(first.length());
        if (font.getStringWidth(rest) > last) rest = font.trimStringToWidth(rest, last - font.getStringWidth("…")) + "…";
        return Arrays.asList(first, rest);
    }
    /** 高さ20ピクセルの欄に、路線名と、右下の駅数を描きます。 */
    static void title(FontRenderer font, String name, String count, int x, int y, int width, int color) {
        int room = width - font.getStringWidth(count) - 4;
        List<String> lines = lines(font, name, width, room);
        // 駅数と並べて1行に収まる名前は、縦の中央に置きます。
        int top = lines.size() == 1 && font.getStringWidth(name) <= room ? y + 6 : y + 1;
        for (int i = 0; i < lines.size(); i++) font.drawStringWithShadow(lines.get(i), x, top + i * 10, color);
        font.drawStringWithShadow(count, x + width - font.getStringWidth(count), y + 11, 0xA0A0A0);
    }
    /** 路線のフォルダーを開く、アイコンだけのボタンです。 */
    static final class FolderButton extends GuiButtonExt {
        private static final int[][] ICON = MapIcon.parts(
            ".####.......",
            "#....#......",
            "#.....#####.",
            "#..........#",
            "#..........#",
            "#..........#",
            "#..........#",
            "#..........#",
            "#..........#",
            ".##########.");
        FolderButton(int id, int x, int y) { super(id, x, y, 20, 20, ""); }
        boolean over(int x, int y) { return x >= xPosition && y >= yPosition && x < xPosition + width && y < yPosition + height; }
        @Override public void drawButton(net.minecraft.client.Minecraft mc, int mouseX, int mouseY) {
            super.drawButton(mc, mouseX, mouseY);
            MapIcon.draw(ICON, xPosition + 5, yPosition + 6, 0xFF3F3F3F);
            MapIcon.draw(ICON, xPosition + 4, yPosition + 5, over(mouseX, mouseY) ? 0xFFFFFFA0 : 0xFFE0E0E0);
        }
    }
    /** 路線の順を変えるためにつかむ、六つの点です。 */
    static final class GripButton extends GuiButton {
        private final boolean held;
        GripButton(int id, int x, int y, boolean held) { super(id, x, y, INDENT - 2, 20, ""); this.held = held; }
        @Override public void func_146113_a(net.minecraft.client.audio.SoundHandler sounds) { }
        @Override public void drawButton(net.minecraft.client.Minecraft mc, int mouseX, int mouseY) {
            if (!visible) return;
            boolean over = enabled && mouseX >= xPosition && mouseY >= yPosition && mouseX < xPosition + width && mouseY < yPosition + height;
            int color = !enabled ? 0xFF505050 : held || over ? 0xFFFFFFA0 : 0xFFC0C0C0;
            for (int row = 0; row < 3; row++) for (int column = 0; column < 2; column++) {
                int x = xPosition + 2 + column * 4, y = yPosition + 5 + row * 4;
                drawRect(x + 1, y + 1, x + 3, y + 3, 0xFF202020); drawRect(x, y, x + 2, y + 2, color);
            }
        }
    }
    /** 「のみ」のボタンです。選んでいる間はへこんだ見た目にし、押すと選ぶのをやめます。 */
    static final class PickButton extends GuiButtonExt {
        /** へこんだ見た目の文字の色です。押せないボタンの灰色と見分けられるよう、白にします。 */
        static final int PRESSED_TEXT = 0xFFFFFF;
        final boolean on;
        PickButton(int id, int x, int y, boolean on) { super(id, x, y, ONLY_WIDTH, 20, "のみ"); this.on = on; }
        // 0は押せないボタンの背景(へこんだ見た目)です。
        @Override public int getHoverState(boolean mouseOver) { return on ? 0 : super.getHoverState(mouseOver); }
        @Override public void drawButton(net.minecraft.client.Minecraft mc, int mouseX, int mouseY) {
            boolean over = mouseX >= xPosition && mouseY >= yPosition && mouseX < xPosition + width && mouseY < yPosition + height;
            // カーソルを乗せたら、押せることが分かるよう標準のホバーの色にします。
            packedFGColour = on && !over ? PRESSED_TEXT : 0;
            super.drawButton(mc, mouseX, mouseY);
            // 選んでいる印に、下へ緑の線を引きます。
            if (on && visible) drawRect(xPosition + 3, yPosition + height - 4, xPosition + width - 3, yPosition + height - 3, 0xFF7FD07F);
        }
    }
    static void scrollBar(int x, int y, int rows, int count, int scroll) {
        scrollBar(x, y, rows * ROW - 2, rows, count, scroll);
    }
    /** trackは、バー全体の長さです。 */
    static void scrollBar(int x, int y, int track, int rows, int count, int scroll) {
        if (count <= rows) return;
        int thumb = Math.max(10, track * rows / count), top = y + (track - thumb) * scroll / (count - rows);
        drawRect(x, y, x + 2, y + track, 0x60000000);
        drawRect(x, top, x + 2, top + thumb, 0xFFB0B0B0);
    }
}
