package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import xaero.map.gui.GuiDropDown;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;

/**
 * 路線図の駅を右クリックしたときのメニューです。Xaeroの地図が持つメニューの一覧へ加えるため、外側を押すと閉じる、
 * メニューの上のホイールで地図を拡大しない、といった扱いはXaeroのメニューと同じです。テレポートは、Xaeroの設定と権限の確認をそのまま使います。
 */
final class StationMenu extends GuiDropDown {
    private final GuiMap map;
    private final StationPlaces places;
    private final StationPanel panel;
    /** 閉じたメニューを外す一覧です。 */
    private final List<GuiDropDown> removed;
    /** 線路も決めた高さもない駅で使う、カーソルの位置の地図の高さです。 */
    private final int mapY;
    private boolean closed;

    private StationMenu(GuiMap map, StationPlaces places, StationPanel panel, List<GuiDropDown> removed, int mapY) {
        super(new String[] {""}, 0, 0, 0, 0, null);
        this.map = map; this.places = places; this.panel = panel; this.removed = removed; this.mapY = mapY;
    }
    /** メニューを開けたときにtrueを返します。座標は画面のピクセルです。 */
    static boolean open(GuiMap map, RouteLayout.Station station, int x, int y) {
        StationPlaces places = StationPlaces.of(station, XaeroRails.routes, RailMapOverlay.visibleLines());
        if (places.places.isEmpty()) return false;
        Minecraft mc = Minecraft.getMinecraft();
        int scale = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        try {
            int height = (Integer) ReflectionHelper.getPrivateValue(GuiMap.class, map, "rightClickY");
            List<GuiDropDown> open = ReflectionHelper.getPrivateValue(GuiMap.class, map, "dropdowns");
            List<GuiDropDown> removed = ReflectionHelper.getPrivateValue(GuiMap.class, map, "dropdownsToRemove");
            StationPanel panel = StationPanel.of(places, SupportMods.minimap() && SupportMods.xaeroMinimap.canTeleport());
            panel.layout(mc.fontRenderer, x / scale, y / scale, map.width, map.height);
            map.closeRightClick();
            open.add(new StationMenu(map, places, panel, removed, height > 0 ? height + 1 : (int) Math.floor(mc.thePlayer.posY)));
            click(mc);
            return true;
        } catch (RuntimeException exception) {
            XaeroRails.LOG.warn("Could not open the station menu", exception);
            return false;
        }
    }
    private static void click(Minecraft mc) { mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1)); }

    @Override public boolean isClosed() { return closed; }
    @Override public void setClosed(boolean value) {
        // 親のコンストラクターは、最初の項目を選ぶ処理からここを呼びます。まだ開いていないため、閉じた扱いにしません。
        if (removed == null) return;
        if (value && !closed) removed.add(this);
        closed |= value;
    }
    @Override public boolean onDropDown(int x, int y, int screenHeight) { return !closed && panel.contains(x, y); }
    @Override public void mouseClicked(int x, int y, int button, int screenHeight) {
        int row = panel.at(x, y);
        if (closed || button != 0 || row == StationPanel.NONE || row >= 0 && !panel.teleport) return;
        setClosed(true);
        click(Minecraft.getMinecraft());
        if (row == StationPanel.EDIT) { RailMapOverlay.openStation(places); return; }
        StationPlaces.Place place = places.places.get(row);
        SupportMods.xaeroMinimap.teleportToCoordinates(map, place.blockX(), place.y(mapY), place.blockZ());
    }
    @Override public void mouseReleased(int x, int y, int button, int screenHeight) { }
    @Override public void mouseScrolled(int wheel, int x, int y, int screenHeight) { panel.scroll(wheel > 0 ? -1 : 1); }
    @Override public void drawButton(int x, int y, int screenHeight) {
        if (closed) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        // 地図はメニューを奥行き501で描きます。画面に映るのは1000までなので、ほかのメニューより少しだけ手前に置きます。
        GL11.glTranslatef(0, 0, 5);
        panel.draw(Minecraft.getMinecraft().fontRenderer, x, y, RouteBadge.guiScale());
        GL11.glPopMatrix(); GL11.glPopAttrib();
    }
}
