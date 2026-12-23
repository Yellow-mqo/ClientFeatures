package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 1つの駅の座標を、乗り入れる路線ごとに編集します。変えた値だけを、画面を離れるときに保存します。 */
final class StationScreen extends MapScreen {
    static final int DONE = 1, HERE = 1000, RESET = 2000, LIST_TOP = 48, ROW = 22;
    /** 欄の幅は、X・Y・Z・「現在地」・「戻す」の順です。 */
    private static final int[] WIDTHS = {50, 30, 50, 40, 32};

    private final GuiScreen parent;
    private final RouteBook book;
    private final StationPlaces station;
    /** 路線ごとのX・Y・Zの入力です。画面の外へ送っても残します。 */
    private final String[][] values;
    private final boolean[][] changed;
    private final List<GuiTextField> fields = new ArrayList<GuiTextField>();
    private int scroll;

    StationScreen(GuiScreen parent, RouteBook book, StationPlaces station) {
        this.parent = parent; this.book = book; this.station = station;
        values = new String[station.places.size()][]; changed = new boolean[values.length][3];
        for (int i = 0; i < values.length; i++) read(i);
    }
    private void read(int index) {
        StationPlaces.Place place = station.places.get(index);
        values[index] = new String[] {Integer.toString(place.blockX()), place.stop.y == null ? "" : place.stop.y.toString(), Integer.toString(place.blockZ())};
        changed[index] = new boolean[3];
    }
    int visibleRows() { return Math.max(1, (height - 30 - LIST_TOP) / ROW); }
    int maxScroll() { return Math.max(0, values.length - visibleRows()); }
    private int column(int column) {
        int x = left() + panelWidth() + 2;
        for (int i = WIDTHS.length - 1; i >= column; i--) x -= WIDTHS[i] + 2;
        return x;
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        Keyboard.enableRepeatEvents(true);
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(fields.toArray(new GuiTextField[0]));
        buttonList.clear(); fields.clear();
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        for (int row = 0; row < visibleRows() && scroll + row < values.length; row++) {
            int index = scroll + row, y = LIST_TOP + row * ROW;
            for (int i = 0; i < 3; i++) {
                GuiTextField field = new GuiTextField(fontRendererObj, column(i) + 1, y + 1, WIDTHS[i] - 2, 18);
                field.setMaxStringLength(i == 1 ? 3 : 9); field.setText(values[index][i]);
                fields.add(field);
            }
            buttonList.add(new GuiButtonExt(HERE + index, column(3), y, WIDTHS[3], 20, "現在地"));
            GuiButton reset = new GuiButtonExt(RESET + index, column(4), y, WIDTHS[4], 20, "戻す");
            reset.enabled = original(index) != null && station.places.get(index).stop.edited;
            buttonList.add(reset);
        }
        buttonList.add(new GuiButtonExt(DONE, width / 2 - 100, height - 24, 200, 20, "完了"));
    }
    /** 実在の路線から作った駅の、元の位置です。 */
    private double[] original(int index) {
        StationPlaces.Place place = station.places.get(index);
        RouteCatalog.Entry entry = book.alignment == null || place.route.shape.isEmpty() ? null : RouteCatalog.get().find(place.route.shape);
        if (entry == null) return null;
        Map.Entry<RouteCatalog.Entry, Integer> found = entry.station(place.stop.name, (place.stop.x - book.alignment.x) / book.alignment.scale, (place.stop.z - book.alignment.z) / book.alignment.scale);
        return found == null ? null : new double[] {book.alignment.worldX(found.getKey().stationX[found.getValue()]), book.alignment.worldZ(found.getKey().stationZ[found.getValue()])};
    }
    void set(int index, int axis, String value) {
        values[index][axis] = value; changed[index][axis] = true;
    }
    @Override protected void actionPerformed(GuiButton button) {
        int index = button.id % 1000;
        if (button.id == DONE) { mc.displayGuiScreen(parent); return; }
        if (button.id < HERE || index >= values.length) return;
        if (button.id >= RESET) {
            double[] position = original(index);
            if (position == null) return;
            StationPlaces.Place place = station.places.get(index);
            place.stop.x = position[0]; place.stop.z = position[1]; place.stop.y = null; place.stop.edited = false;
            place.x = position[0]; place.z = position[1];
            StationPlaces.locate(place, RailMapOverlay.visibleLines());
            read(index); book.save(place.route);
        } else {
            set(index, 0, Integer.toString((int) Math.floor(mc.thePlayer.posX)));
            set(index, 1, Integer.toString((int) Math.floor(mc.thePlayer.boundingBox.minY)));
            set(index, 2, Integer.toString((int) Math.floor(mc.thePlayer.posZ)));
        }
        initGui();
    }
    private static Integer parse(String value, int limit) {
        try {
            int result = Integer.parseInt(value.trim());
            return Math.abs((long) result) <= limit ? result : null;
        } catch (NumberFormatException exception) { return null; }
    }
    private boolean valid(int index, int axis) {
        String value = values[index][axis];
        return axis == 1 ? value.trim().isEmpty() || parse(value, 255) != null && parse(value, 255) >= 0 : parse(value, 30000000) != null;
    }
    /** 変えた値を保存します。読めない値は元のままにします。 */
    void commit() {
        for (int index = 0; index < values.length; index++) {
            StationPlaces.Place place = station.places.get(index);
            boolean save = false;
            if ((changed[index][0] || changed[index][2]) && valid(index, 0) && valid(index, 2)) {
                int x = parse(values[index][0], 30000000), z = parse(values[index][2], 30000000);
                if (x != place.blockX() || z != place.blockZ()) { place.stop.x = x + 0.5; place.stop.z = z + 0.5; place.stop.edited = true; save = true; }
            }
            if (changed[index][1] && valid(index, 1)) {
                Integer y = values[index][1].trim().isEmpty() ? null : parse(values[index][1], 255);
                if (!Objects.equals(y, place.stop.y)) { place.stop.y = y; save = true; }
            }
            changed[index] = new boolean[3];
            // 開いている間に消えた路線は書き戻しません。
            if (save && book.routes().contains(place.route)) book.save(place.route);
        }
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (mc != null && mc.currentScreen != this) return;
        for (GuiTextField field : fields) field.mouseClicked(x, y, button);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) { mc.displayGuiScreen(parent); return; }
        for (int i = 0; i < fields.size(); i++) {
            GuiTextField field = fields.get(i);
            if (!field.isFocused()) continue;
            if (key == Keyboard.KEY_TAB) {
                int next = (i + (isShiftKeyDown() ? fields.size() - 1 : 1)) % fields.size();
                field.setFocused(false); fields.get(next).setFocused(true);
            } else if (field.textboxKeyTyped(character, key)) {
                int index = scroll + i / 3;
                if (!field.getText().equals(values[index][i % 3])) set(index, i % 3, field.getText());
            }
            return;
        }
        if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    void scrollBy(int rows) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + rows));
        if (next != scroll) { scroll = next; initGui(); }
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -1 : 1);
    }
    @Override public void updateScreen() { for (GuiTextField field : fields) field.updateCursorCounter(); }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); commit(); }
    /** 駅の右クリックメニューから開きます。 */
    @Override MapIcon opener() { return null; }
    @Override public GuiScreen map() { return parent; }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        background(mouseX, mouseY);
        int left = left(), panel = panelWidth();
        drawCenteredString(fontRendererObj, fontRendererObj.trimStringToWidth("駅の座標: " + station.name, panel), width / 2, 6, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "Yが空なら、線路の高さを使います。", width / 2, 20, 0xC4C4C4);
        for (int i = 0; i < 3; i++) drawCenteredString(fontRendererObj, "XYZ".substring(i, i + 1), column(i) + WIDTHS[i] / 2, LIST_TOP - 11, 0xFFFFFF);
        for (int row = 0; row < visibleRows() && scroll + row < values.length; row++) {
            int index = scroll + row, y = LIST_TOP + row * ROW;
            StationPlaces.Place place = station.places.get(index);
            drawRect(left, y, left + 6, y + 20, 0xFF000000 | place.route.rgb());
            RouteBadge.label(fontRendererObj, RouteBadge.symbol(place.route), RouteBadge.style(place.route), place.title(), left + 10, y + 6, column(0) - left - 14, 0xFFFFFF);
            for (int i = 0; i < 3; i++) {
                GuiTextField field = fields.get(row * 3 + i);
                field.setTextColor(valid(index, i) ? 0xE0E0E0 : 0xFF6060);
                field.drawTextBox();
                if (i == 1 && field.getText().isEmpty() && !field.isFocused()) drawString(fontRendererObj, place.railY == null ? "自動" : place.railY.toString(), field.xPosition + 4, field.yPosition + 5, 0x808080);
            }
        }
        RouteListScreen.scrollBar(left + panel + 3, LIST_TOP, visibleRows(), values.length, scroll);
        super.drawScreen(mouseX, mouseY, ticks);
    }
}
