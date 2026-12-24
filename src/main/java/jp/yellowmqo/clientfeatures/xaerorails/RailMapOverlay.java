package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.xaerocaves.MapHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import xaero.map.MapProcessor;
import xaero.map.gui.CursorBox;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;
import xaero.map.gui.ICanTooltip;
import xaero.map.gui.TooltipButton;

/** 全画面地図に線路を線で描き、表示の切り替えと路線の登録のボタンを置きます。 */
public final class RailMapOverlay {
    static final int MODE_ID = 28950, ROUTES_ID = 28952, LAYER_ID = 28955, FINISH_ID = 28954, CATALOG_ID = 28970, STATION_ID = 28971, SEARCH_ID = 28972,
        SIZE_ID = 28962, SLIDER_ID = 28973;
    /** 読み込み中ではなく、この回に地図を描いたかどうかです。 */
    private static boolean mapDrawn;
    /** 対応する版のXaeroで動いているかどうかです。JourneyMapだけで動いている間は、差し込んだ呼び出しから何もしません。 */
    private static boolean active;
    RailMapOverlay() { active = true; }
    private static RailMapSettings settings() { return active ? XaeroRails.settings() : null; }

    /** 地形を描き終えた直後に、XaeroMapTransformerが差し込んだ呼び出しから使います。座標は地図の原点からのブロック数です。 */
    public static void terrain(GuiMap map, MapProcessor processor, int originX, int originZ, double zoom) {
        RailMapSettings settings = settings();
        RailLines.leave();
        if (settings == null || zoom <= 0) return;
        boolean terrain = settings.shown(RailMapSettings.Layer.TERRAIN), rails = settings.shown(RailMapSettings.Layer.RAILS);
        Minecraft mc = Minecraft.getMinecraft();
        // 記録のない部分は、明るいテーマでも黒いままになるため、地形を隠したときと同じ色にします。
        if (terrain && settings.theme() == RailMapOptions.Tone.LIGHT) MapGround.draw(mc.displayWidth, mc.displayHeight, settings.theme().map);
        if (terrain && !rails) return;
        List<RailLine> lines = rails ? RailLines.visible() : Collections.<RailLine>emptyList();
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            RailPainter.draw(lines, originX, originZ, zoom, mc.displayWidth, mc.displayHeight, settings.width(), terrain ? null : settings.theme());
        } finally { GL11.glPopAttrib(); }
        RailLines.hover(new XaeroView(map).camera(), lines);
    }

    /** ウェイポイントを描く直前に、XaeroMapTransformerが差し込んだ呼び出しから使います。 */
    public static void routes(GuiMap map) {
        mapDrawn = true;
        RailMapSettings settings = settings();
        if (settings != null && settings.shown(RailMapSettings.Layer.ROUTES)) RouteMap.draw(new XaeroView(map));
    }
    /** 路線図では、ウェイポイントを路線図に合う印で描く(RouteWaypoints)ため、駅を選ぶ間だけ標準の印を使います。 */
    public static boolean showWaypoints(boolean value) {
        RailMapSettings settings = settings();
        return value && (settings == null || !settings.shown(RailMapSettings.Layer.ROUTES) || RouteEditor.choosingStation());
    }
    /** 地図をドラッグせずにクリックしたとき、XaeroMapTransformerが差し込んだ呼び出しから使います。駅のメニューを開いたときはtrueを返し、標準の右クリックの処理を止めます。 */
    public static boolean clicked(GuiMap map, int button, int x, int y) {
        RailMapSettings settings = settings();
        if (settings == null) return false;
        if (RouteEditor.active()) { if (button == 0) RouteEditPoints.clicked(new XaeroView(map), x, y); return false; }
        if (button != 1 || XaeroRails.routes == null || !settings.shown(RailMapSettings.Layer.ROUTES)) return false;
        RouteLayout.Station station = RouteMap.station(new XaeroView(map), x, y);
        Object waypoint = RouteMap.waypointAt(x, y, station != null);
        if (waypoint != null) {
            // 続く標準の右クリックの処理が、このウェイポイントのメニューを開きます。
            ReflectionHelper.setPrivateValue(GuiMap.class, map, current(waypoint), "viewedOnMousePress");
            return false;
        }
        return station != null && StationMenu.open(map, station, x, y);
    }
    /** Xaeroは一覧を更新するたびにウェイポイントを作り直し、古いもののメニューは開きません。元が同じ、今のウェイポイントを返します。 */
    private static xaero.map.mods.gui.Waypoint current(Object value) {
        xaero.map.mods.gui.Waypoint waypoint = (xaero.map.mods.gui.Waypoint) value;
        List<xaero.map.mods.gui.Waypoint> all = SupportMods.minimap() ? SupportMods.xaeroMinimap.getWaypointsFiltered() : null;
        if (all != null) for (xaero.map.mods.gui.Waypoint each : all) if (each == waypoint || each.getOriginal() == waypoint.getOriginal()) return each;
        return waypoint;
    }
    /** 左端のアイコンと重なる標準の「地図の選び方」を、開くアイコン(左下の角)の右へ移します。この段は、ほかの一覧とも重なりません。 */
    private static void moveMapSelection(GuiMap map) {
        List<?> buttons = ReflectionHelper.getPrivateValue(GuiScreen.class, map, "buttonList", "field_146292_n");
        for (Object value : buttons) if (value instanceof TooltipButton) {
            TooltipButton button = (TooltipButton) value;
            if (button.xPosition == 0 && button.yPosition == map.height - 45 && button.width == 150) { button.xPosition = 22; button.yPosition = map.height - 20; }
        }
    }
    /** 地図の画面がボタンを作り終えた直後に、XaeroMapTransformerが差し込んだ呼び出しから使います。 */
    public static void init(GuiMap map) {
        moveMapSelection(map);
        if (settings() == null) return;
        GlyphPages.recheck();
        // 左下の列で、マップの切り替え(高さ-20)と地下表示(高さ-40)の上に置きます。
        map.addGuiButton(new MapButton(ROUTES_ID, MapIcon.ROUTES, map.height));
        map.addGuiButton(new MapButton(SEARCH_ID, MapIcon.SEARCH, map.height));
        // ボタンは並びの順に描くため、ここまでに加えたボタンだけが、一覧を開いている間に暗くなります。
        List<GuiButton> buttons = ReflectionHelper.getPrivateValue(GuiScreen.class, map, "buttonList", "field_146292_n");
        buttons.add(0, new RailMapLayers.Shade(true));
        buttons.add(0, new Plates(map));
        map.addGuiButton(new RailMapLayers.Shade(false));
        map.addGuiButton(new MapButton(MODE_ID, MapIcon.LAYERS, map.height));
        // 線路のボタンの右に、下端を揃えて上へ並べます。
        for (GuiButton button : RailMapLayers.create(22, map.height - 40 - RailMapLayers.HEIGHT, map.width, SizeButton::new)) map.addGuiButton(button);
        int middle = map.width / 2;
        map.addGuiButton(new EditButton(FINISH_ID, middle - 50, 28, 100, "完了"));
        if (XaeroRails.routes != null) XaeroRails.routes.reload();
    }
    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.gui instanceof GuiMap)) return;
        // Xaeroへカーソルの下のウェイポイントを伝え、標準と同じ右クリックメニューやキー操作を使えるようにします。
        if (settings() != null && settings().shown(RailMapSettings.Layer.ROUTES) && RouteMap.hoveredWaypoint() != null)
            ReflectionHelper.setPrivateValue(GuiMap.class, (GuiMap) event.gui, current(RouteMap.hoveredWaypoint()), "viewed");
        if (RouteEditor.active()) RailLines.hint(event.gui);
        // アイコンの説明はXaeroが描きます。ボタンの上では、その下の線路の説明を出しません。
        // 駅の上では、目立たせた駅名と重なるため出しません。
        if (XaeroView.button(event.gui, event.mouseX, event.mouseY) || settings() != null && settings().shown(RailMapSettings.Layer.ROUTES) && RouteMap.hovering()) return;
        RailLines.describe(event.gui, event.mouseX, event.mouseY);
    }
    /** 名前の大きさを変えるボタンに、説明を付けたものです。 */
    static final class SizeButton extends RailMapLayers.Step implements ICanTooltip {
        SizeButton(int id, int x, int y, RailMapSettings.Text text, int direction, boolean crowded) { super(id, x, y, text, direction, crowded); }
        @Override public CursorBox getTooltip() { return visible ? new CursorBox(text.label + (direction > 0 ? "を大きく" : "を小さく")) : null; }
    }
    /** ライトの地図で、端のボタンと方角の後ろに板を敷きます。最初に描くよう、ボタンの並びの先頭に置きます。 */
    static final class Plates extends GuiButton {
        /** 右上の方角の絵の大きさです。 */
        private static final int COMPASS = 32;
        private final GuiMap map;
        Plates(GuiMap map) { super(-1, 0, 0, 0, 0, ""); this.map = map; }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) { return false; }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            boolean drawn = mapDrawn;
            mapDrawn = false;
            if (settings().theme() != RailMapOptions.Tone.LIGHT) return;
            MapBackdrop.plates(ReflectionHelper.<List<?>, GuiScreen>getPrivateValue(GuiScreen.class, map, "buttonList", "field_146292_n"), map.width);
            // 方角はボタンより先に描き終えているため、板を敷いてから同じ絵を描き直します。
            int left = map.width - COMPASS - 2;
            Gui.drawRect(left, 2, left + COMPASS, 2 + COMPASS, MapBackdrop.PLATE);
            GL11.glColor4f(1, 1, 1, 1); GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            mc.getTextureManager().bindTexture(xaero.map.WorldMap.guiTextures);
            drawTexturedModalRect(left, 2, 0, 37, COMPASS, COMPASS);
            GL11.glDisable(GL11.GL_BLEND);
            if (drawn) texts(mc);
        }
        /** Xaeroが地図と一緒に描く、上の座標と下の拡大率です。内容と位置は標準と同じです。 */
        private void texts(Minecraft mc) {
            if (xaero.map.WorldMap.settings.coordinates) {
                int y = value("mouseBlockPosY");
                MapBackdrop.label(mc.fontRenderer, "X: " + value("mouseBlockPosX") + (y == -1 ? "" : " Y: " + y) + " Z: " + value("mouseBlockPosZ"), map.width / 2, 2);
            }
            if (xaero.map.WorldMap.settings.displayZoom) {
                double zoom = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, null, "destScale");
                MapBackdrop.label(mc.fontRenderer, Math.round(zoom * 1000) / 1000.0 + "x", map.width / 2, map.height - 12);
            }
        }
        private int value(String field) { return ReflectionHelper.<Integer, GuiMap>getPrivateValue(GuiMap.class, map, field); }
    }
    /** 基準の駅の場所を選ぶ間だけ現れるボタンです。 */
    static final class EditButton extends GuiButtonExt {
        EditButton(int id, int x, int y, int width, String text) { super(id, x, y, width, 20, text); update(); }
        private void update() { visible = RouteEditor.active(); }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            update();
            if (!super.mousePressed(mc, x, y)) return false;
            RailLines.Opener.open(id);
            return true;
        }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            update();
            super.drawButton(mc, mouseX, mouseY);
        }
    }
    /** 左下のアイコンです。説明は、Xaeroのアイコンと同じ処理で描きます。 */
    static final class MapButton extends GuiButton implements ICanTooltip {
        private final MapIcon icon;
        MapButton(int id, MapIcon icon, int height) { super(id, 0, height - icon.bottom, MapIcon.BUTTON, MapIcon.BUTTON, ""); this.icon = icon; }
        boolean contains(int x, int y) { return visible && x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height; }
        @Override public CursorBox getTooltip() { return visible ? new CursorBox(id == MODE_ID ? "地図に表示する項目" : id == SEARCH_ID ? "駅を検索" : "路線の登録・編集") : null; }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            if (!contains(x, y)) return false;
            if (id != MODE_ID) RailLines.Opener.open(id);
            else {
                RailMapLayers.open(!RailMapLayers.opened());
                // 地下表示のメニューと同じ場所に開くため、片方だけを開きます。
                if (RailMapLayers.opened()) MapHooks.closeMenu();
            }
            return true;
        }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            if (!visible) return;
            if (MapHooks.menuOpen()) RailMapLayers.open(false);
            icon.button(xPosition, yPosition, contains(mouseX, mouseY));
        }
    }
}
