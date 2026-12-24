package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import jp.yellowmqo.clientfeatures.core.RailMap;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.event.FullscreenDisplayEvent;
import journeymap.api.v2.client.event.FullscreenMapEvent;
import journeymap.api.v2.client.event.PopupMenuEvent;
import journeymap.api.v2.client.fullscreen.ThemeButtonDisplay;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.FullscreenEventRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.input.Mouse;

/** JourneyMapの公式APIのプラグインです。JourneyMapが注釈から見つけて読み込みます。JourneyMap本体は書き換えません。 */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyPlugin implements IClientPlugin {
    static final String ID = "clientfeatures";
    private static final int FINISH_WIDTH = 100, FINISH_TOP = 28;
    static IClientAPI api;

    @Override public String getModId() { return ID; }
    @Override public void initialize(IClientAPI value) {
        if (!RailMap.atStartup()) return;
        api = value;
        JourneyLink.connect();
        FullscreenEventRegistry.FULLSCREEN_RENDER_EVENT.subscribe(ID, event -> new JourneyView(event.getFullscreen()).draw());
        FullscreenEventRegistry.ADDON_BUTTON_DISPLAY_EVENT.subscribe(ID, JourneyPlugin::buttons);
        FullscreenEventRegistry.FULLSCREEN_MAP_CLICK_EVENT.subscribe(ID, JourneyPlugin::clicked);
        FullscreenEventRegistry.FULLSCREEN_MAP_MOVE_EVENT.subscribe(ID, JourneyCheck::moved);
        FullscreenEventRegistry.FULLSCREEN_POPUP_MENU_EVENT.subscribe(ID, JourneyPlugin::menu);
        FullscreenEventRegistry.WAYPOINT_POPUP_MENU_EVENT.subscribe(ID, JourneyPlugin::waypointMenu);
        MinecraftForge.EVENT_BUS.register(this);
        cpw.mods.fml.common.FMLCommonHandler.instance().bus().register(new JourneyMinimap(value));
    }
    private static void buttons(FullscreenDisplayEvent.AddonButtonDisplayEvent event) {
        if (XaeroRails.settings() == null) return;
        GlyphPages.recheck();
        if (XaeroRails.routes != null) XaeroRails.routes.reload();
        ThemeButtonDisplay display = event.getThemeButtonDisplay();
        display.addThemeButton("駅を検索", icon("search"), button -> RailLines.Opener.open(RailMapOverlay.SEARCH_ID));
        display.addThemeButton("路線の登録・編集", icon("routes"), button -> RailLines.Opener.open(RailMapOverlay.ROUTES_ID));
        display.addThemeButton("地図に表示する項目", icon("layers"), button -> RailLines.Opener.open(RailMapOverlay.MODE_ID));
    }
    private static ResourceLocation icon(String name) { return new ResourceLocation(ID, "textures/journeymap/" + name + ".png"); }

    /** 基準の駅の場所を選ぶ間だけ、地図のクリックを受け取ります。 */
    private static void clicked(FullscreenMapEvent.ClickEvent event) {
        if (event.getStage() != FullscreenMapEvent.Stage.PRE || event.getButton() != 0 || !RouteEditor.active()) return;
        MapView view = MapView.of(Minecraft.getMinecraft().currentScreen);
        if (view == null) return;
        event.cancel();
        Minecraft mc = Minecraft.getMinecraft();
        int x = Mouse.getX(), y = mc.displayHeight - Mouse.getY() - 1;
        if (overFinish(view.screen().width, x * view.screen().width / mc.displayWidth, y * view.screen().height / mc.displayHeight)) RailLines.Opener.open(RailMapOverlay.FINISH_ID);
        else RouteEditPoints.clicked(view, x, y);
    }
    static boolean overFinish(int width, int x, int y) { return Math.abs(x - width / 2) <= FINISH_WIDTH / 2 && y >= FINISH_TOP && y < FINISH_TOP + 20; }

    /** 駅の上で右クリックしたときは、JourneyMapのメニューの代わりに駅のメニューを開きます。 */
    private static void menu(PopupMenuEvent.FullscreenPopupMenuEvent event) {
        if (StationMenuScreen.request(MapView.of(event.getFullscreen().getScreen()), Mouse.getX(), mouseY())) event.cancel();
    }
    /** ウェイポイントの印の上では、印が駅と重なっているときだけ駅のメニューを優先します。離れた印では、JourneyMapのメニューを残します。 */
    private static void waypointMenu(PopupMenuEvent.WaypointPopupMenuEvent event) {
        MapView view = MapView.of(event.getFullscreen().getScreen());
        if (view == null || event.getWaypoint() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        double[] camera = view.camera();
        int x = (int) Math.floor(mc.displayWidth / 2 + (event.getWaypoint().getX() + 0.5 - camera[0]) * camera[2]), y = (int) Math.floor(mc.displayHeight / 2 + (event.getWaypoint().getZ() + 0.5 - camera[1]) * camera[2]);
        RouteLayout.Station station = RouteMap.station(view, Mouse.getX(), mouseY());
        if (station != null && RouteMap.station(view, x, y) == station && StationMenuScreen.request(view, Mouse.getX(), mouseY())) event.cancel();
    }
    private static int mouseY() { return Minecraft.getMinecraft().displayHeight - Mouse.getY() - 1; }
    /** 操作の説明と、カーソルの下の線路の説明を、JourneyMapのボタンより手前に描きます。 */
    @SubscribeEvent public void drawn(GuiScreenEvent.DrawScreenEvent.Post event) {
        RailMapSettings settings = XaeroRails.settings();
        if (settings == null || !JourneyView.isMap(event.gui)) return;
        if (RouteEditor.active()) {
            RailLines.hint(event.gui);
            new cpw.mods.fml.client.config.GuiButtonExt(0, event.gui.width / 2 - FINISH_WIDTH / 2, FINISH_TOP, FINISH_WIDTH, 20, "完了").drawButton(event.gui.mc, event.mouseX, event.mouseY);
        }
        if (!settings.shown(RailMapSettings.Layer.ROUTES) || !RouteMap.hovering()) RailLines.describe(event.gui, event.mouseX, event.mouseY);
    }
}
