package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.Collections;
import java.util.List;
import jp.yellowmqo.clientfeatures.gui.TextFocus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/**
 * 路線の駅を地図で加え、動かし、一覧で駅名を直す画面です。左半分に地図、右半分に駅の一覧を置きます。
 * 加える順番は、クリックした位置で決まります。上下線分離の区間では、クリックした方の線路に置きます。
 */
final class RouteStationScreen extends MapEditScreen {
    static final int DONE = 1, ADD = 2, MOVE = 3, UNDO = 4, GRIP = 1000, REMOVE = 3000, SPLIT = 5000;
    static final int TOOLS_TOP = 20, LIST_TOP = 45, INDENT = RouteListScreen.INDENT, SPLIT_WIDTH = 28;
    /** 駅名を編集している行の、入力欄1つ分の高さと間隔です。欄の中に小さな題を置く分だけ高くします。 */
    static final int FIELD = 24, FIELD_STEP = 24, EDIT_ROW = FIELD_STEP * 3;
    /** ダブルクリックとみなす、2回のクリックの間隔(ミリ秒)です。 */
    private static final long DOUBLE_CLICK = 300;
    private static final String[] LABELS = {"漢字", "ひらがな", "ローマ字"};
    private StationRows rows;
    /** 駅名を編集している行と、その漢字・ひらがな・ローマ字の入力欄です。編集していなければ-1です。 */
    private int editing = -1;
    private final GuiTextField[] reading = new GuiTextField[3];
    /** 読みを自動で入れた値です。手で書き換えるまでは、漢字やひらがなの変更に合わせて入れ直します。 */
    private String autoKana = "", autoRoman = "";
    /** 日本語入力のMODは文字を入力欄へ直接書き込むため、キー入力のほかに中身の変化も見ます。 */
    private final String[] seen = new String[3];
    /** 六つの点で名前をつかんでいる駅と、もう動かしたかどうかです。 */
    private Route.Stop dragged;
    private boolean moved;
    private int dragY, dragTicks;
    private int lastRow = -1;
    private long lastClick;
    /** 並走する駅を探し終えた、線路の記録です。 */
    private RouteFinder filled;

    RouteStationScreen(GuiScreen parent, GuiScreen map, RouteBook book, Route route) { super(parent, map, book, route); }

    @Override void begin() {
        Keyboard.enableRepeatEvents(true);
        if (RouteEditor.editing() != route || !RouteEditor.stationMode()) RouteEditor.openStations(route);
        fill();
    }
    /** 反対の線路に、並走する駅をまだ置いていなければ置きます。線路の記録を読み終えるまで待ちます。 */
    private boolean fill() {
        // 線路の記録が変わらない間は、同じ計算を繰り返しません。
        RouteFinder finder = RouteMap.finder();
        if (finder == filled) return false;
        filled = finder;
        if (!TrackStations.fill(route, finder)) return false;
        book.save(route);
        return true;
    }
    @Override int rows() { return list().size(); }
    @Override int listTop() { return LIST_TOP; }
    private int listBottom() { return height - 30; }
    List<StationRows.Row> list() {
        if (rows == null) rows = StationRows.stations(route);
        return rows.rows;
    }
    /** 行の高さです。駅名を編集している行は、入力欄3つ分になります。 */
    private int rowHeight(int index) { return index == editing ? EDIT_ROW : ROW; }
    @Override int visibleRows() {
        int count = 0;
        for (int y = LIST_TOP, index = scroll; index < rows() || count == 0; index++, count++) {
            y += rowHeight(index);
            if (y - 2 > listBottom()) break;
        }
        return Math.max(1, count);
    }
    @Override int maxScroll() {
        int y = listBottom(), index = rows();
        while (index > 0 && y - rowHeight(index - 1) + 2 >= LIST_TOP) y -= rowHeight(--index);
        return Math.max(0, Math.min(index, rows() - 1));
    }
    /** 一覧の外の行も含めた、行の上端です。 */
    private int rowTop(int index) {
        int y = LIST_TOP;
        for (int i = scroll; i < index; i++) y += rowHeight(i);
        for (int i = index; i < scroll; i++) y -= rowHeight(i);
        return y;
    }
    /** 指定した高さにある行です。一覧の外なら-1です。 */
    private int rowAt(int y) {
        if (y < LIST_TOP) return -1;
        for (int index = scroll, count = visibleRows(); index < rows() && count > 0; index++, count--) if (y < rowTop(index) + rowHeight(index)) return index;
        return -1;
    }
    private int rowOf(Route.Stop stop) {
        for (int i = 0; i < rows(); i++) if (list().get(i).stops().contains(stop)) return i;
        return -1;
    }
    private int rowLeft() { return left() + INDENT; }
    /** 行の右端です。分割のボタンがある行では、その分だけ狭くします。 */
    private int rowRight(int index) { return left() + panelWidth() - BUTTON - 2 - (list().get(index).pair == null ? 0 : SPLIT_WIDTH + 2); }
    /** 線と駅の印の右の、駅名を置く左端です。 */
    private int nameLeft() { return rowLeft() + 14 + rows.width(); }

    @SuppressWarnings("unchecked") @Override void buttons() {
        rows = null;
        if (editing >= rows()) close();
        buttonList.clear();
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        int left = left(), panel = panelWidth(), right = left + panel, half = (panel - 4) / 2;
        buttonList.add(new FitButton.Tool(ADD, left, TOOLS_TOP, half, "駅を追加", RouteEditor.mode() == RouteEditor.Mode.STOPS));
        GuiButton move = new FitButton.Tool(MOVE, right - half, TOOLS_TOP, half, "駅を移動", RouteEditor.mode() == RouteEditor.Mode.MOVE);
        move.enabled = !list().isEmpty();
        buttonList.add(move);
        for (int row = 0; row < visibleRows() && scroll + row < rows(); row++) {
            int index = scroll + row, y = rowTop(index);
            StationRows.Row each = list().get(index);
            GuiButton grip = new RouteListScreen.GripButton(GRIP + index, left, y, each.stop() == dragged);
            grip.enabled = rows() > 1;
            buttonList.add(grip);
            if (each.pair != null) buttonList.add(new FitButton(SPLIT + index, right - BUTTON - 2 - SPLIT_WIDTH, y, SPLIT_WIDTH, each.pair == each ? "分割" : "統合"));
            buttonList.add(new GuiButtonExt(REMOVE + index, right - BUTTON, y, BUTTON, 20, "×"));
        }
        GuiButton undo = new GuiButtonExt(UNDO, left, height - 24, half, 20, "1つ戻す");
        undo.enabled = RouteEditor.canUndo();
        buttonList.add(undo);
        buttonList.add(new GuiButtonExt(DONE, right - half, height - 24, half, 20, "完了"));
        place();
    }
    /** 駅名の入力欄を、編集している行の位置へ置きます。 */
    private void place() {
        if (editing < 0) return;
        int y = rowTop(editing), x = nameLeft();
        boolean shown = editing >= scroll && editing < scroll + visibleRows();
        for (int i = 0; i < 3; i++) {
            reading[i].xPosition = x + 1; reading[i].yPosition = y + 1 + i * FIELD_STEP; reading[i].width = rowRight(editing) - x - 2;
            reading[i].setVisible(shown);
        }
    }
    @Override protected void actionPerformed(GuiButton button) {
        int index = button.id % 1000;
        // 駅名を決めると行の数が変わることがあるため、押した行の駅を先に覚えます。
        Route.Stop target = button.id >= GRIP && index < rows() ? list().get(index).stop() : null;
        commit();
        if (button.id == DONE) { mc.displayGuiScreen(parent); return; }
        int row = target == null ? -1 : rowOf(target);
        if (button.id == ADD || button.id == MOVE) RouteEditor.mode(button.id == ADD ? RouteEditor.Mode.STOPS : RouteEditor.Mode.MOVE);
        else if (button.id == UNDO) RouteEditor.undo();
        else if (row >= 0 && button.id >= SPLIT) { StationRows shown = rows; RouteEditor.change(() -> shown.split(row)); }
        else if (row >= 0 && button.id >= REMOVE) {
            StationRows shown = rows;
            RouteEditor.change(() -> shown.remove(row));
            RouteEditor.pick(null); rows = null;
            if (rows() == 0) RouteEditor.mode(RouteEditor.Mode.STOPS);
        } else if (row >= 0) { dragged = target; moved = false; dragTicks = 0; dragY = rowTop(row); RouteEditor.pick(target); }
        save(); buttons();
    }
    /** つかんだ駅名を、カーソルの高さの行の駅へ移します。間の駅名は1つずつずれ、駅の位置は動きません。 */
    private void drag(int y) {
        dragY = y;
        int from = rowOf(dragged);
        if (from < 0) { dragged = null; buttons(); return; }
        List<StationRows.Row> rows = list();
        int over = y < LIST_TOP ? scroll : rowAt(y), to = over < 0 ? Math.min(rows.size() - 1, scroll + visibleRows() - 1) : over;
        if (to == from) return;
        Runnable swap = () -> {
            int step = to > from ? 1 : -1;
            for (int at = from; at != to; at += step) swapNames(rows.get(at), rows.get(at + step));
        };
        // 「1つ戻す」では、つかんでから離すまでをまとめて戻します。
        if (moved) { swap.run(); book.changed(); } else { moved = true; RouteEditor.change(swap); }
        dragged = rows.get(to).stop();
        RouteEditor.pick(dragged);
        buttons();
    }
    /** 2つの行の駅名と読みを入れ替えます。両方の線路にある駅は、どちらの線路でも同じ名前にします。 */
    private static void swapNames(StationRows.Row a, StationRows.Row b) {
        Route.Stop first = a.stop(), second = b.stop();
        String[] one = {first.name, first.kana, first.roman}, two = {second.name, second.kana, second.roman};
        for (Route.Stop stop : a.stops()) { stop.name = two[0]; stop.kana = two[1]; stop.roman = two[2]; }
        for (Route.Stop stop : b.stops()) { stop.name = one[0]; stop.kana = one[1]; stop.roman = one[2]; }
    }
    @Override protected void mouseClickMove(int x, int y, int button, long time) {
        if (dragged != null && button == 0) drag(y); else super.mouseClickMove(x, y, button, time);
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (dragged != null && button == 0) { dragged = null; if (moved) book.save(route); buttons(); }
    }
    @Override void panelClicked(int x, int y, int button) {
        if (dragged != null) return;
        if (editing >= 0) for (GuiTextField field : reading) field.mouseClicked(x, y, button);
        if (editing >= 0) for (GuiTextField field : reading)
            if (field.getVisible() && x >= field.xPosition - 1 && x <= field.xPosition + field.width && y >= field.yPosition - 1 && y <= field.yPosition + field.height) return;
        int index = rowAt(y);
        Route.Stop stop = index < 0 || x < rowLeft() || x >= rowRight(index) ? null : list().get(index).stop();
        if (press(x, y, button) || button != 0) return;
        // 編集していた駅名は、欄の外のクリックで決めます。
        commit();
        RouteEditor.pick(stop);
        if (stop == null) { lastRow = -1; return; }
        long now = Minecraft.getSystemTime();
        boolean twice = index == lastRow && now - lastClick < DOUBLE_CLICK;
        lastRow = twice ? -1 : index; lastClick = now;
        if (twice) editStop(rowOf(stop));
    }
    int editingStop() { return editing; }
    GuiTextField readingField(int i) { return reading[i]; }
    /** 行の駅の、漢字・ひらがな・ローマ字の編集を始めます。 */
    void editStop(int index) {
        commit();
        if (index < 0 || index >= rows()) return;
        Route.Stop stop = list().get(index).stop();
        editing = index;
        String[] values = {stop.name, stop.kana, stop.roman};
        for (int i = 0; i < 3; i++) {
            reading[i] = new GuiTextField(fontRendererObj, 0, 0, 100, FIELD - 2);
            reading[i].setMaxStringLength(40); reading[i].setText(values[i]);
        }
        autoKana = stop.kana.isEmpty() ? "" : null; autoRoman = stop.roman.isEmpty() ? "" : null;
        reading[0].setFocused(true);
        // 行が一覧の下へはみ出すときは、見える所まで送ります。
        scroll = Math.min(scroll, index);
        while (scroll < index && rowTop(index) + EDIT_ROW - 2 > listBottom()) scroll++;
        buttons();
    }
    /** 入力した駅名と読みを決めます。上下線分離の反対の線路にある同じ駅も、分割していなければ揃えます。 */
    @Override void commit() {
        if (editing < 0) return;
        String[] text = new String[3];
        for (int i = 0; i < 3; i++) text[i] = reading[i].getText().trim();
        List<Route.Stop> stops = editing < rows() ? list().get(editing).stops() : Collections.<Route.Stop>emptyList();
        close();
        boolean same = true;
        for (Route.Stop stop : stops) same &= stop.name.equals(text[0]) && stop.kana.equals(text[1]) && stop.roman.equals(text[2]);
        if (!same) RouteEditor.change(() -> { for (Route.Stop stop : stops) { book.rename(route, stop, text[0]); book.reading(route, stop, text[1], text[2]); } });
        save(); buttons();
    }
    /** 駅名の欄を閉じます。 */
    private void close() { TextFocus.release(reading); editing = -1; rows = null; java.util.Arrays.fill(seen, null); }
    /** 漢字かひらがなが変わったとき、手で書き換えていない読みを入れ直します。 */
    void guess(int changed) {
        if (changed == 0 && autoKana != null && reading[1].getText().equals(autoKana)) {
            autoKana = guessKana(reading[0].getText().trim());
            reading[1].setText(autoKana);
        }
        if (changed <= 1 && autoRoman != null && reading[2].getText().equals(autoRoman)) {
            String[] known = changed == 0 ? RouteCatalog.get().reading(reading[0].getText().trim()) : null;
            autoRoman = known != null && reading[1].getText().equals(known[0]) ? known[1] : romanize(reading[1].getText().trim());
            reading[2].setText(autoRoman);
        }
        if (changed == 1) autoKana = null;
        if (changed == 2) autoRoman = null;
    }
    /** 実在の駅の読みか、分かる言葉の読みをつないだものです。読みの分からない漢字が残るときは空にします。 */
    static String guessKana(String name) {
        if (name.isEmpty()) return "";
        String[] known = RouteCatalog.get().reading(name);
        if (known != null && !known[0].isEmpty()) return known[0];
        String joined = String.join("", RouteSearch.kana(name));
        for (char c : joined.toCharArray()) if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS) return "";
        return joined;
    }
    /** ひらがなを、駅名の表記に使う長音を省いたローマ字にし、先頭を大文字にします。 */
    static String romanize(String kana) {
        String plain = RouteSearch.roman(StationIndex.plain(kana));
        return plain.isEmpty() ? "" : Character.toUpperCase(plain.charAt(0)) + plain.substring(1);
    }
    /** 加えた駅か動かした駅の行を、一覧の見える所へ送ります。 */
    @Override void edited() {
        rows = null;
        int index = rowOf(RouteEditor.picked());
        if (index >= 0) scroll = Math.max(index - visibleRows() + 1, Math.min(index, scroll));
    }
    @Override void scrollBy(int by) {
        // 駅名を編集している間も、欄を閉じずに送ります。
        int next = Math.max(0, Math.min(maxScroll(), scroll + by));
        if (next == scroll) return;
        scroll = next;
        if (dragged != null) drag(dragY);
        buttons();
    }
    @Override protected void keyTyped(char character, int key) {
        if (editing < 0) { super.keyTyped(character, key); return; }
        if (key == Keyboard.KEY_ESCAPE) { close(); buttons(); return; }
        for (int i = 0; i < 3; i++) if (reading[i].isFocused()) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_TAB) {
                reading[i].setFocused(false);
                if (i < 2) reading[i + 1].setFocused(true); else commit();
                return;
            }
            String before = reading[i].getText();
            if (reading[i].textboxKeyTyped(character, key) && !reading[i].getText().equals(before)) guess(i);
            return;
        }
        super.keyTyped(character, key);
    }
    @Override public void updateScreen() {
        super.updateScreen();
        if (editing >= 0) for (int i = 0; i < 3; i++) {
            reading[i].updateCursorCounter();
            if (seen[i] != null && !seen[i].equals(reading[i].getText()) && reading[i].isFocused()) guess(i);
            seen[i] = reading[i].getText();
        } else if (dragged == null && fill()) buttons();
        // 一覧の上か下の外まで動かしている間は、2tickごとに1行ずつ送ります。
        if (dragged != null && ++dragTicks % 2 == 0) scrollBy(dragY < LIST_TOP ? -1 : dragY >= listBottom() ? 1 : 0);
    }
    @Override public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (dragged != null) { dragged = null; book.save(route); }
        super.onGuiClosed();
    }
    @Override void drawPanel(int mouseX, int mouseY, float ticks) {
        int left = left();
        title("駅の編集: " + route.name);
        List<StationRows.Row> list = list();
        if (list.isEmpty()) fontRendererObj.drawSplitString("左の地図で、線路の上を順にクリックします。", left, LIST_TOP + 4, panelWidth(), 0xE2E2E2);
        int hovered = dragged == null ? rowAt(mouseY) : -1, last = Math.min(list.size(), scroll + visibleRows());
        for (int index = scroll; index < last; index++) {
            StationRows.Row each = list.get(index);
            int y = rowTop(index), x = nameLeft(), right = rowRight(index);
            boolean over = index == hovered && mouseX >= rowLeft() && mouseX < right;
            drawRect(rowLeft(), y, right, y + rowHeight(index) - 2, each.stops().contains(RouteEditor.picked()) ? 0x60FFFFFF : over ? 0x38FFFFFF : 0x18FFFFFF);
            if (index != editing) fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(each.stop().name.isEmpty() ? "§7(名前なし)" : each.stop().name, right - x - 2), x, y + 6, 0xFFFFFF);
        }
        rows.draw(rowLeft() + 3, this::rowTop, this::rowHeight, LIST_TOP - 1, Math.min(listBottom(), rowTop(last) - 1));
        RouteListScreen.scrollBar(left + panelWidth() + 3, LIST_TOP, listBottom() - LIST_TOP, rows() - maxScroll(), rows(), scroll);
        controls(mouseX, mouseY, ticks, false);
        if (editing >= 0 && reading[0].getVisible()) for (int i = 0; i < 3; i++) drawReading(reading[i], LABELS[i]);
    }
    /**
     * 読みの入力欄です。何も入っていないときは、欄の中に何を入れるかを灰色で出します。
     * 入力中か、中身があるときは、題を左上に小さく出します。
     */
    private void drawReading(GuiTextField field, String label) {
        field.drawTextBox();
        if (!field.isFocused() && field.getText().isEmpty()) { fontRendererObj.drawString(label, field.xPosition + 4, field.yPosition + (field.height - 8) / 2, 0x808080); return; }
        GL11.glPushMatrix();
        GL11.glTranslatef(field.xPosition + 3, field.yPosition + 1, 0); GL11.glScalef(0.75F, 0.75F, 1);
        fontRendererObj.drawString(label, 0, 0, field.isFocused() ? 0xA0C8FF : 0x909090);
        GL11.glPopMatrix();
    }
}
