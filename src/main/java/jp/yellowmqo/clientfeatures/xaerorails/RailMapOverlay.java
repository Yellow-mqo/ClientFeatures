package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.xaerocaves.MapHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import xaero.map.MapProcessor;
import xaero.map.gui.CursorBox;
import xaero.map.gui.GuiDropDown;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;
import xaero.map.gui.ICanTooltip;
import xaero.map.gui.TooltipButton;

/** 全画面地図に線路を線で描き、表示の切り替えと路線の登録のボタンを置きます。 */
public final class RailMapOverlay {
    static final int MODE_ID = 28950, ROUTES_ID = 28952, LAYER_ID = 28955, FINISH_ID = 28954, CATALOG_ID = 28970, STATION_ID = 28971, SEARCH_ID = 28972,
        SIZE_ID = 28962, SLIDER_ID = 28973;
    private static final double HOVER_PIXELS = 8;
    private static Field cameraX, cameraZ, scale;
    private static List<RailLine> visible = Collections.emptyList();
    private static RailStore source;
    private static int storeVersion = -1, settingsVersion = -1;
    private static RailLine hovered;
    private static int opening;
    /** 読み込み中ではなく、この回に地図を描いたかどうかです。 */
    private static boolean mapDrawn;
    private static StationPlaces places;

    /** 変わったときだけ、表示する線路を低い順に並べ直します。重なる線路にカーソルを合わせたとき、高い線路を選ぶためです。 */
    static List<RailLine> visibleLines() {
        RailStore store = XaeroRails.store;
        RailMapSettings settings = XaeroRails.settings();
        if (store == null) { visible = Collections.emptyList(); source = null; return visible; }
        if (store != source || store.version() != storeVersion || settings.version() != settingsVersion) {
            source = store; storeVersion = store.version(); settingsVersion = settings.version();
            List<RailLine> lines = store.lines();
            lines.removeIf(line -> !settings.visible(line.models));
            lines.sort(Comparator.comparingDouble(line -> line.height));
            visible = lines;
        }
        return visible;
    }

    /** 地形を描き終えた直後に、XaeroMapTransformerが差し込んだ呼び出しから使います。座標は地図の原点からのブロック数です。 */
    public static void terrain(GuiMap map, MapProcessor processor, int originX, int originZ, double zoom) {
        RailMapSettings settings = XaeroRails.settings();
        hovered = null;
        if (settings == null || zoom <= 0) return;
        boolean terrain = settings.shown(RailMapSettings.Layer.TERRAIN), rails = settings.shown(RailMapSettings.Layer.RAILS);
        Minecraft mc = Minecraft.getMinecraft();
        // 記録のない部分は、明るいテーマでも黒いままになるため、地形を隠したときと同じ色にします。
        if (terrain && settings.theme() == RailMapOptions.Tone.LIGHT) MapGround.draw(mc.displayWidth, mc.displayHeight, settings.theme().map);
        if (terrain && !rails) return;
        List<RailLine> lines = rails ? visibleLines() : Collections.<RailLine>emptyList();
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            RailPainter.draw(lines, originX, originZ, zoom, mc.displayWidth, mc.displayHeight, settings.width(), terrain ? null : settings.theme());
        } finally { GL11.glPopAttrib(); }
        hovered = nearest(map, lines, mc);
    }

    private static RailLine nearest(GuiMap map, List<RailLine> lines, Minecraft mc) {
        double worldX, worldZ, size;
        try {
            if (scale == null) {
                cameraX = ReflectionHelper.findField(GuiMap.class, "cameraX");
                cameraZ = ReflectionHelper.findField(GuiMap.class, "cameraZ");
                scale = ReflectionHelper.findField(GuiMap.class, "scale");
            }
            size = scale.getDouble(map);
            worldX = (Mouse.getX() - mc.displayWidth / 2) / size + cameraX.getDouble(map);
            worldZ = (mc.displayHeight - Mouse.getY() - 1 - mc.displayHeight / 2) / size + cameraZ.getDouble(map);
        } catch (IllegalAccessException exception) { return null; }
        double best = HOVER_PIXELS / size;
        RailLine result = null;
        for (RailLine line : lines) {
            if (worldX < line.minX - best || worldX > line.maxX + best || worldZ < line.minZ - best || worldZ > line.maxZ + best) continue;
            double distance = line.distanceTo(worldX, worldZ);
            // 重なる線路では、高い線路を優先します。
            if (distance <= best) { best = distance; result = line; }
        }
        return result;
    }

    /** ウェイポイントを描く直前に、XaeroMapTransformerが差し込んだ呼び出しから使います。 */
    public static void routes(GuiMap map) {
        mapDrawn = true;
        RailMapSettings settings = XaeroRails.settings();
        if (settings != null && settings.shown(RailMapSettings.Layer.ROUTES)) RouteMap.draw(map);
    }
    /** 路線図では、ウェイポイントを路線図に合う印で描く(RouteWaypoints)ため、駅を選ぶ間だけ標準の印を使います。 */
    public static boolean showWaypoints(boolean value) {
        RailMapSettings settings = XaeroRails.settings();
        return value && (settings == null || !settings.shown(RailMapSettings.Layer.ROUTES) || RouteEditor.choosingStation());
    }
    /** 地図をドラッグせずにクリックしたとき、XaeroMapTransformerが差し込んだ呼び出しから使います。駅のメニューを開いたときはtrueを返し、標準の右クリックの処理を止めます。 */
    public static boolean clicked(GuiMap map, int button, int x, int y) {
        RailMapSettings settings = XaeroRails.settings();
        if (settings == null) return false;
        if (RouteEditor.active()) { if (button == 0) RouteEditPoints.clicked(map, x, y); return false; }
        if (button != 1 || XaeroRails.routes == null || !settings.shown(RailMapSettings.Layer.ROUTES)) return false;
        RouteLayout.Station station = RouteMap.station(map, x, y);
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
    /** カーソルの下が地図で、ボタンやメニューに隠れていないかどうかです。 */
    static boolean reachable(GuiMap map) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != map) return false;
        int x = Mouse.getX() * map.width / mc.displayWidth, y = map.height - Mouse.getY() * map.height / mc.displayHeight - 1;
        if (button(map, x, y)) return false;
        List<GuiDropDown> menus = ReflectionHelper.getPrivateValue(GuiMap.class, map, "dropdowns");
        for (GuiDropDown menu : menus) if (menu.onDropDown(x, y, map.height)) return false;
        return !(Boolean) ReflectionHelper.getPrivateValue(GuiMap.class, map, "overWaypointsMenu");
    }
    private static boolean button(GuiScreen screen, int x, int y) {
        List<?> shown = ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n");
        for (Object value : shown) {
            GuiButton button = (GuiButton) value;
            if (button.visible && x >= button.xPosition && x < button.xPosition + button.width && y >= button.yPosition && y < button.yPosition + button.height) return true;
        }
        return false;
    }
    /** 駅の座標を編集する画面を開きます。 */
    static void openStation(StationPlaces value) { places = value; opening = STATION_ID; }

    /** 基準点を選び終えたら、実在の路線の画面へ戻ります。 */
    static void openCatalog() { opening = CATALOG_ID; }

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
        if (XaeroRails.settings() == null) return;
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
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        // 線路や駅の編集画面が別の理由で閉じたときに、編集中のままにしません。
        if (event.phase == TickEvent.Phase.END && RouteEditor.editing() != null) {
            GuiScreen screen = Minecraft.getMinecraft().currentScreen;
            if (!(screen instanceof MapEditScreen || screen instanceof StationSearchScreen)) RouteEditor.finishEditing();
        }
        if (opening == 0 || event.phase != TickEvent.Phase.END || Mouse.isButtonDown(0)) return;
        // 押したまま画面を変えると、戻ったときに地図のドラッグが続くため、離してから開きます。
        int id = opening;
        opening = 0;
        Minecraft mc = Minecraft.getMinecraft();
        if (!(mc.currentScreen instanceof GuiMap)) return;
        RouteBook book = XaeroRails.routes;
        if (book != null && id == ROUTES_ID) mc.displayGuiScreen(new RouteListScreen(mc.currentScreen, book));
        else if (book != null && id == SEARCH_ID) {
            GuiMap map = (GuiMap) mc.currentScreen;
            mc.displayGuiScreen(new StationSearchScreen(map, book, !XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES), (x, z) -> MapCamera.move(map, x, z)));
        } else if (book != null && id == STATION_ID) mc.displayGuiScreen(new StationScreen(mc.currentScreen, book, places));
        else if (book != null && (id == CATALOG_ID || id == FINISH_ID && RouteEditor.choosingBase())) {
            RouteEditor.finishEditing();
            mc.displayGuiScreen(new RouteCatalogScreen(new RouteListScreen(mc.currentScreen, book), mc.currentScreen, book));
        }
    }
    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.gui instanceof GuiMap)) return;
        // Xaeroへカーソルの下のウェイポイントを伝え、標準と同じ右クリックメニューやキー操作を使えるようにします。
        if (XaeroRails.settings() != null && XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES) && RouteMap.hoveredWaypoint() != null)
            ReflectionHelper.setPrivateValue(GuiMap.class, (GuiMap) event.gui, current(RouteMap.hoveredWaypoint()), "viewed");
        if (RouteEditor.active()) {
            // 上端の座標の表示と、その下のボタンの間に置きます。
            Minecraft mc = Minecraft.getMinecraft();
            String hint = mc.fontRenderer.trimStringToWidth(RouteEditor.editingHint(), event.gui.width - 50);
            int half = mc.fontRenderer.getStringWidth(hint) / 2 + 4, middle = event.gui.width / 2;
            Gui.drawRect(middle - half, 13, middle + half, 26, 0xE0101820);
            mc.fontRenderer.drawStringWithShadow(hint, middle - half + 4, 16, 0xFFFFFF);
        }
        // アイコンの説明はXaeroが描きます。ボタンの上では、その下の線路の説明を出しません。
        // 駅の上では、目立たせた駅名と重なるため出しません。
        if (button(event.gui, event.mouseX, event.mouseY) || XaeroRails.settings() != null && XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES) && RouteMap.hovering()) return;
        describe(event.gui, event.mouseX, event.mouseY);
    }
    /** カーソルの下にある線路のモデル名と高さを出します。 */
    static void describe(GuiScreen screen, int mouseX, int mouseY) {
        RailLine line = hovered;
        if (line != null) tooltip(screen, String.join(" + ", line.models) + " (高さ " + Math.round(line.height) + ")", mouseX, mouseY);
    }
    private static void tooltip(GuiScreen screen, String text, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getMinecraft();
        int width = mc.fontRenderer.getStringWidth(text) + 6;
        int x = Math.max(0, Math.min(screen.width - width, mouseX + 10)), y = mouseY >= 20 ? mouseY - 16 : mouseY + 12;
        GL11.glPushMatrix();
        GL11.glTranslatef(0, 0, 600);
        Gui.drawRect(x, y, x + width, y + 13, 0xE0101820);
        mc.fontRenderer.drawStringWithShadow(text, x + 3, y + 3, 0xFFFFFF);
        GL11.glPopMatrix();
        GL11.glColor4f(1, 1, 1, 1);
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
            if (XaeroRails.settings().theme() != RailMapOptions.Tone.LIGHT) return;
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
            opening = id;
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
            if (id != MODE_ID) opening = id;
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
