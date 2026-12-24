package jp.yellowmqo.clientfeatures.xaerorails;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.chunk.EmptyChunk;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** 自分のメニューを加えられない地図(JourneyMap)で、駅を右クリックしたときのメニューを出す画面です。中身はXaeroの地図と同じStationPanelです。 */
final class StationMenuScreen extends GuiScreen implements MapBackdrop.OnMap {
    private final GuiScreen map;
    private final RouteBook book;
    private final StationPlaces places;
    private final StationPanel panel;
    /** 開いたときのカーソルの位置です。単位は画面のピクセルです。 */
    private final int openX, openY;
    /** メニューの外を押しているボタンです。押していなければ-1です。 */
    private int outside = -1;

    /** blockedは、テレポートできない理由です。できるときはnullです。 */
    StationMenuScreen(GuiScreen map, RouteBook book, StationPlaces places, String blocked, int openX, int openY) {
        this.map = map; this.book = book; this.places = places; this.openX = openX; this.openY = openY;
        panel = StationPanel.of(places, blocked == null);
        if (blocked != null) panel.caption = "テレポートできません (" + blocked + ")";
    }
    /** カーソルの下に駅があれば、メニューを開く予約をしてtrueを返します。座標は画面のピクセルです。 */
    static boolean request(MapView view, int x, int y) {
        RailMapSettings settings = XaeroRails.settings();
        if (view == null || settings == null || XaeroRails.routes == null || RouteEditor.active() || !settings.shown(RailMapSettings.Layer.ROUTES)) return false;
        RouteLayout.Station station = RouteMap.station(view, x, y);
        if (station == null) return false;
        StationPlaces places = StationPlaces.of(station, XaeroRails.routes, RailLines.visible());
        if (places.places.isEmpty()) return false;
        RailLines.Opener.menu(places, x, y);
        return true;
    }
    /** テレポートできない理由です。サーバーの権限は事前に分からないため、サーバーの返事に任せます。 */
    static String blocked(Minecraft mc) {
        if (mc.thePlayer.dimension != XaeroRails.dimension) return "別のディメンション";
        return mc.isSingleplayer() && !mc.getIntegratedServer().getConfigurationManager().func_152596_g(mc.thePlayer.getGameProfile()) ? "チートが無効" : null;
    }
    static String command(StationPlaces.Place place, int fallback) { return "/tp " + place.blockX() + " " + place.y(fallback) + " " + place.blockZ(); }
    /** 線路も決めた高さもない駅の高さです。読み込んでいる場所なら地面の上、それ以外は今の高さです。 */
    private int ground(StationPlaces.Place place) {
        int top = mc.theWorld.getChunkFromBlockCoords(place.blockX(), place.blockZ()) instanceof EmptyChunk ? 0 : mc.theWorld.getHeightValue(place.blockX(), place.blockZ());
        return top > 0 ? top : (int) Math.floor(mc.thePlayer.posY);
    }

    @Override public GuiScreen map() { return map; }
    @Override public void initGui() {
        panel.layout(fontRendererObj, openX * width / mc.displayWidth, openY * height / mc.displayHeight, width, height);
        panel.scroll(0);
    }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        MapBackdrop.live(this, map);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        panel.draw(fontRendererObj, mouseX, mouseY, RouteBadge.guiScale());
        GL11.glPopAttrib();
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (!panel.contains(x, y)) { outside = button; return; }
        int row = panel.at(x, y);
        if (button != 0 || row == StationPanel.NONE || row >= 0 && !panel.teleport) return;
        mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1));
        if (row == StationPanel.EDIT) { mc.displayGuiScreen(new StationScreen(map, book, places)); return; }
        StationPlaces.Place place = places.places.get(row);
        String command = command(place, ground(place));
        mc.displayGuiScreen(null);
        mc.thePlayer.sendChatMessage(command);
    }
    /** 外側を押したら、離したときに閉じます。押したまま地図へ戻ると、地図のドラッグが始まるためです。右ボタンなら、そこにある駅のメニューへ移ります。 */
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        if (button < 0 || button != outside) return;
        outside = -1;
        mc.displayGuiScreen(map);
        if (button == 1) request(MapView.of(map), Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) panel.scroll(wheel > 0 ? -1 : 1);
    }
    @Override protected void keyTyped(char character, int key) { if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(map); }
    @Override public boolean doesGuiPauseGame() { return map.doesGuiPauseGame(); }
}
