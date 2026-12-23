package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import xaero.map.gui.GuiMap;

/** 左半分の地図を見ながら、右半分で路線を編集する画面の土台です。地図は、本来の全画面地図と同じ操作で動かせます。 */
abstract class MapEditScreen extends MapScreen {
    static final int ROW = 22, BUTTON = 20;
    /** 右半分の、左右の余白です。右は、一覧のスクロールバーの分だけ広くします。 */
    private static final int MARGIN = 6, BAR = 6;

    final GuiScreen parent, map;
    final RouteBook book;
    final Route route;
    int scroll;
    /** 地図をずらして、左半分の中央に合わせたかどうかです。 */
    private boolean shifted;
    /** 地図を押した位置です。動かしていなければ、離したときにクリックとします。 */
    private int pressX, pressY;
    private boolean pressed;
    /** 地図の点をつかんでいるかどうかです。離したことは、地図を描く処理が先に気付くこともあります。 */
    private boolean grabbed;
    /** 地図の左下の「表示」で開く一覧です。本来の地図と同じ部品を使います。 */
    private List<GuiButton> layers = new ArrayList<GuiButton>();
    private GuiButton pressedLayer;
    /** 駅の検索を開いている間です。戻ったときに編集を続けられるよう、選んだ線路と「1つ戻す」の内容を残します。 */
    private boolean searching;

    MapEditScreen(GuiScreen parent, GuiScreen map, RouteBook book, Route route) { this.parent = parent; this.map = map; this.book = book; this.route = route; }

    /** 地図での編集を始めます。検索から戻ったときのように、既に始めていれば何もしません。 */
    abstract void begin();
    /** 右半分のボタンを作り直します。 */
    abstract void buttons();
    abstract void drawPanel(int mouseX, int mouseY, float ticks);
    /** 地図より手前に開いている一覧があれば、クリックを受け取ってtrueを返します。 */
    boolean captured(int x, int y, int button) { return false; }
    abstract void panelClicked(int x, int y, int button);
    /** 地図のクリックやドラッグで、路線が変わった後の処理です。 */
    abstract void edited();
    /** 入力中の値を決めます。 */
    void commit() { }
    /** Escを押したときです。 */
    void escape() { mc.displayGuiScreen(parent); }
    abstract int rows();
    abstract int listTop();
    int visibleRows() { return Math.max(1, (height - 30 - listTop()) / ROW); }
    int maxScroll() { return Math.max(0, rows() - visibleRows()); }
    /** 設定を置く、右半分の左端です。 */
    final int panel() { return width / 2; }
    @Override int left() { return panel() + MARGIN; }
    @Override int panelWidth() { return width - left() - MARGIN - BAR; }
    @Override MapIcon opener() { return null; }
    @Override public GuiScreen map() { return map; }
    /** 後ろで動かす全画面地図です。 */
    final GuiMap live() { return MapBackdrop.real(map) ? (GuiMap) map : null; }

    @Override public void initGui() {
        begin();
        if (live() != null) {
            RouteEditor.cover((width - panel()) * mc.displayWidth / width);
            // 開く前に中央にあった所を、左半分の中央に移します。閉じるときに戻します。
            if (!shifted) { shifted = true; MapCamera.shift(live(), mc.displayWidth / 4.0, 0); if (!searching) { reveal(); RailMapLayers.open(false); } }
        }
        searching = false;
        // 小さい画面では右の設定に重なりますが、開いている間は一覧を手前にします。
        layers = map == null || XaeroRails.settings() == null ? new ArrayList<GuiButton>() : RailMapLayers.create(22, height - 40 - RailMapLayers.HEIGHT, Integer.MAX_VALUE, RailMapLayers.Step::new);
        buttons();
    }
    /** 地図側の編集は表示中の路線の一覧へ保存するため、別の一覧を渡されたときだけ、ここでも保存します。 */
    final void save() { if (book != XaeroRails.routes) book.save(route); }
    /** 画面を開いたとき、選んだ線路の真ん中が左半分の外にあれば、地図をそこへ動かします。 */
    private void reveal() {
        double[] middle = live() == null ? null : RouteEditPoints.middle();
        if (middle == null) return;
        double[] camera = MapCamera.camera(live());
        double x = (middle[0] - camera[0]) * camera[2] + mc.displayWidth / 2.0, y = (middle[1] - camera[1]) * camera[2] + mc.displayHeight / 2.0;
        if (x > 0 && x < mc.displayWidth / 2.0 && y > 0 && y < mc.displayHeight) return;
        MapCamera.center(live(), middle[0] + mc.displayWidth / 4.0 / camera[2], middle[1]);
    }

    /** ボタンのクリックです。ボタンのない所ならfalseを返します。 */
    final boolean press(int x, int y, int button) {
        boolean over = overButton(x, y);
        super.mouseClicked(x, y, button);
        return over;
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (button == 0 && RailMapLayers.opened()) for (GuiButton each : layers) if (each.mousePressed(mc, x, y)) {
            each.func_146113_a(mc.getSoundHandler()); pressedLayer = each;
            return;
        }
        if (captured(x, y, button)) return;
        if (x >= panel()) { panelClicked(x, y, button); return; }
        commit();
        MapIcon icon = icon(x, y);
        if (live() == null) return;
        if (button == 1 && icon == null && !RouteEditPoints.grabbing()) {
            RouteEditPoints.eraseAt(live(), Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
            save(); buttons();
        }
        if (button != 0) return;
        if (icon != null) {
            mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1));
            if (icon == MapIcon.LAYERS) RailMapLayers.open(!RailMapLayers.opened()); else search();
            return;
        }
        pressX = Mouse.getX(); pressY = mc.displayHeight - Mouse.getY() - 1;
        // 点の上ならその点を、それ以外なら地図を動かします。
        grabbed = RouteEditPoints.press(live(), pressX, pressY);
        if (!grabbed) { pressed = true; MapCamera.hold(live(), true); }
    }
    /** 本来の地図と同じ位置に置く、「表示」と「検索」のうち、カーソルの下にあるものです。 */
    private MapIcon icon(int x, int y) {
        if (map != null) for (MapIcon each : ICONS) if (x >= 0 && x < MapIcon.BUTTON && y >= height - each.bottom && y < height - each.bottom + MapIcon.BUTTON) return each;
        return null;
    }
    private static final MapIcon[] ICONS = {MapIcon.SEARCH, MapIcon.LAYERS};
    private void search() {
        GuiMap target = live();
        searching = true;
        // 閉じるときに地図のずらしを戻し、この画面へ戻ったときにまたずらすため、選んだ駅は左半分の中央に来ます。
        mc.displayGuiScreen(new StationSearchScreen(this, map, book, XaeroRails.settings() != null && !XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES), (x, z) -> MapCamera.move(target, x, z)));
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button != 0) return;
        if (pressedLayer != null) { pressedLayer.mouseReleased(x, y); pressedLayer = null; return; }
        // 本来の地図と同じく、押した所から5ピクセル未満ならクリックとします。
        boolean clicked = pressed && Math.abs(Mouse.getX() - pressX) < 5 && Math.abs(mc.displayHeight - Mouse.getY() - 1 - pressY) < 5;
        if (pressed) MapCamera.hold(live(), false);
        pressed = false;
        if (grabbed) dropped();
        else if (clicked) { RouteEditPoints.clicked(live(), pressX, pressY); edited(); buttons(); }
    }
    /** つかんでいた点を離します。地図を描く処理が先に離していても、「1つ戻す」をすぐ使えるよう、ボタンを作り直します。 */
    final void dropped() {
        grabbed = false;
        if (RouteEditPoints.grabbing()) RouteEditPoints.release();
        edited(); buttons();
    }
    @Override public void updateScreen() { if (grabbed && !RouteEditPoints.grabbing()) dropped(); }
    void scrollBy(int rows) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + rows));
        if (next != scroll) { commit(); scroll = next; buttons(); }
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        if (Mouse.getEventX() * width / mc.displayWidth >= panel()) wheel(wheel);
        // ホイール1段の値は、lwjgl3ifyなどがある環境では120ではありません。値の読み方も含めて、地図の処理をそのまま使います。
        else if (live() != null) live().handleMouseInput();
    }
    void wheel(int wheel) { scrollBy(wheel > 0 ? -1 : 1); }
    @Override protected void keyTyped(char character, int key) {
        // Ctrl+Zは、環境により制御文字(26)で届きます。
        if (character == 26 || key == Keyboard.KEY_Z && isCtrlKeyDown()) { if (!RouteEditPoints.grabbing()) { RouteEditor.undo(); save(); buttons(); } return; }
        if (key == Keyboard.KEY_ESCAPE) { if (RailMapLayers.opened()) RailMapLayers.open(false); else escape(); }
        else if (key == Keyboard.KEY_UP) scrollBy(-1);
        else if (key == Keyboard.KEY_DOWN) scrollBy(1);
    }
    @Override public void onGuiClosed() {
        commit();
        if (searching) RouteEditor.cover(0); else RouteEditor.finishEditing();
        if (live() != null) { MapCamera.drop(live()); if (shifted) MapCamera.shift(live(), -mc.displayWidth / 4.0, 0); }
        RailMapLayers.open(false);
        shifted = pressed = grabbed = false; pressedLayer = null;
    }
    /** ボタンを描きます。手前に一覧を開いている間は、下のボタンを光らせません。 */
    final void controls(int mouseX, int mouseY, float ticks, boolean covered) { super.drawScreen(covered ? -1 : mouseX, covered ? -1 : mouseY, ticks); }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        boolean open = RailMapLayers.opened() && !layers.isEmpty(), overLayers = false;
        if (open) for (GuiButton each : layers) overLayers |= mouseX >= each.xPosition && mouseX < each.xPosition + each.width && mouseY >= each.yPosition && mouseY < each.yPosition + Math.max(20, each.height);
        MapIcon icon = overLayers ? null : icon(mouseX, mouseY);
        RouteEditor.mask(overLayers || icon != null);
        GuiMap moving = live();
        double before = moving == null ? 0 : MapCamera.camera(moving)[2], expected = moving == null ? 0 : MapCamera.nextScale(moving);
        // 縮小は画面の中央を基準にするため、左半分の中央が動かないように、描く前にずらします。
        double shift = moving == null ? 0 : keep(before, expected);
        if (moving != null) MapCamera.nudge(moving, shift);
        MapBackdrop.live(this, map);
        if (moving != null) MapCamera.nudge(moving, keep(before, MapCamera.camera(moving)[2]) - shift);
        drawRect(panel(), 0, width, height, 0xE0181A1E);
        drawRect(panel(), 0, panel() + 1, height, 0xFF000000 | route.rgb());
        icons(icon);
        if (!open || height - 40 - RailMapLayers.HEIGHT > 34) hint();
        drawPanel(mouseX, mouseY, ticks);
        if (open) for (GuiButton each : layers) each.drawButton(mc, mouseX, mouseY);
        if (icon != null) drawHoveringText(Arrays.asList(icon == MapIcon.LAYERS ? "地図に表示する項目" : "駅を検索"), mouseX, mouseY, fontRendererObj);
        else if (moving != null && !overLayers && mouseX < panel()) RailMapOverlay.describe(this, mouseX, mouseY);
    }
    /** 題を、設定の左上に描きます。 */
    final void title(String text) { fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(text, panelWidth()), left(), 7, 0xFFFFFF); }
    /** 拡大率がfromからtoへ縮むとき、左半分の中央を保つためにずらすブロック数です。拡大はカーソルの位置が基準なので、ずらしません。 */
    private double keep(double from, double to) { return to < from ? mc.displayWidth / 4.0 * (1 / to - 1 / from) : 0; }
    /** 本来の地図から持ってきた、「表示」と「検索」のボタンです。 */
    private void icons(MapIcon over) {
        if (map == null) return;
        for (MapIcon each : ICONS) {
            int y = height - each.bottom;
            if (XaeroRails.settings() != null && XaeroRails.settings().theme() == jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT) drawRect(0, y, MapIcon.BUTTON, y + MapIcon.BUTTON, MapBackdrop.PLATE);
            each.button(0, y, each == over);
        }
    }
    /** 地図の上に、今の操作の説明を出します。 */
    private void hint() {
        if (map == null) return;
        List<?> lines = fontRendererObj.listFormattedStringToWidth(RouteEditor.notice().isEmpty() ? RouteEditor.guide() : RouteEditor.notice(), panel() - 16);
        drawRect(4, 4, panel() - 4, 10 + lines.size() * 10, 0xE0101820);
        for (int i = 0; i < lines.size(); i++) drawCenteredString(fontRendererObj, (String) lines.get(i), panel() / 2, 8 + i * 10, RouteEditor.notice().isEmpty() ? 0xFFFFFF : 0xFFD080);
    }
}
