package jp.yellowmqo.clientfeatures.xaerocaves;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import xaero.map.MapProcessor;
import xaero.map.WorldMap;
import xaero.map.WorldMapSession;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;
import xaero.map.world.MapDimension;
import xaero.minimap.XaeroMinimap;
import xaero.common.XaeroMinimapSession;

public final class MapHooks {
    static final Logger LOG = LogManager.getLogger("ClientFeatures/XaeroCaves");
    private static final int SAMPLE_RADIUS = 8;
    private static final int[][] OFFSETS = sampleOffsets();
    private static final int[] COLORS = new int[256];
    private static final short[] HEIGHTS = new short[256];
    private static CaveConfig config;
    private static CaveLayer layer;
    private static Path activePath;
    private static String dimensionKey;
    private static int activeTop = CaveSampler.SURFACE;
    private static final CaveAutoHeight AUTO_HEIGHT = new CaveAutoHeight();
    private static int sampleIndex;
    private static int lastChunkX;
    private static int lastChunkZ;
    private static int lastSampleTop;
    private static int ticks;
    private static CaveMenu menu;
    private static World lastWorld;

    private MapHooks() { }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (config == null) config = new CaveConfig(mc.mcDataDir.toPath().resolve("config/xaero-cave-layers.properties"));
        WorldMapSession session = mc.thePlayer == null ? null : WorldMapSession.getCurrentSession();
        if (session == null || mc.theWorld == null) {
            switchLayer(null);
            activeTop = CaveSampler.SURFACE;
            AUTO_HEIGHT.reset();
            dimensionKey = null;
            lastWorld = null;
            menu = null;
            return;
        }

        MapProcessor processor = session.getMapProcessor();
        if (processor == null || !processor.isMapWorldUsable() || processor.getMapWorld() == null) return;
        MapDimension dimension = processor.getMapWorld().getCurrentDimension();
        String worldId = processor.getCurrentWorldId();
        if (dimension == null || worldId == null || processor.getWorld() != mc.theWorld) return;

        World world = mc.theWorld;
        Entity player = mc.thePlayer;
        boolean viewingCurrent = dimension.getDimId() == world.provider.dimensionId;
        boolean ceilingWorld = viewingCurrent && world.provider.hasNoSky;
        if (lastWorld != world) {
            lastWorld = world;
            AUTO_HEIGHT.reset();
        }
        dimensionKey = stableId(worldId) + "." + dimension.getDimId();
        int mode = config.mode(dimensionKey, ceilingWorld);
        // 地図を背景にした画面でも、選んだ地下の高さの表示を続けます。
        boolean inMap = mc.currentScreen instanceof GuiMap || jp.yellowmqo.clientfeatures.xaerorails.MapBackdrop.shows(mc.currentScreen);
        boolean automatic = config.topY == CaveConfig.AUTO || !inMap;
        int requested = selectTop(world, player, viewingCurrent, mode, config.enabled || !inMap, inMap);
        activeTop = requested;
        if (requested == CaveSampler.SURFACE) {
            switchLayer(null);
        } else {
            String layerName = requested == CaveSampler.FULL ? "full" : Integer.toString(requested >> 4);
            String mapId = processor.getCurrentMWId();
            Path path = mc.mcDataDir.toPath().resolve("XaeroCaveLayers").resolve(dimensionKey)
                    .resolve(stableId(mapId == null ? "" : mapId)).resolve(layerName);
            switchLayer(path);
            layer.pump();
            if (viewingCurrent && !(automatic && AUTO_HEIGHT.leavingCave())
                    && (mc.isIntegratedServerRunning() || (processor.isCurrentMultiworldWritable()
                    && (WorldMap.settings.loadChunks || WorldMap.settings.updateChunks)))) {
                capture(mc, world, player, requested);
            }
            if (++ticks % 20 == 0) layer.flush();
        }
        if (menu != null && menu.map == mc.currentScreen) menu.update(config, mode, activeTop);
        else menu = null;
    }

    private static int selectTop(World world, Entity player, boolean viewingCurrent, int mode, boolean enabled, boolean inMap) {
        if (!enabled || mode == CaveConfig.OFF || minimapBlocked()) {
            AUTO_HEIGHT.reset();
            return CaveSampler.SURFACE;
        }
        if (config.topY != CaveConfig.AUTO && inMap) {
            AUTO_HEIGHT.cancelPending();
            return mode == CaveConfig.FULL ? CaveSampler.FULL : config.topY;
        }
        if (!viewingCurrent || config.auto == 0) {
            AUTO_HEIGHT.reset();
            return CaveSampler.SURFACE;
        }
        int measured;
        if (config.auto == -1 && SupportMods.minimap() && XaeroMinimap.instance != null) {
            XaeroMinimapSession session = XaeroMinimapSession.getCurrentSession();
            int cave = session == null ? -1 : session.getMinimapProcessor().getMinimapWriter().getLoadedCaving();
            measured = cave < 0 ? CaveSampler.SURFACE : Math.min(cave, 255);
        } else {
            int radius = config.auto == -1 ? 1 : config.auto - 1;
            measured = CaveSampler.ceiling(world, floor(player.posX), floor(player.boundingBox.minY),
                    floor(player.posZ), radius);
        }
        int top = AUTO_HEIGHT.update(measured, System.nanoTime(), config.toggleMillis * 1000000L);
        return top != CaveSampler.SURFACE && mode == CaveConfig.FULL ? CaveSampler.FULL : top;
    }

    private static boolean minimapBlocked() {
        return SupportMods.minimap() && XaeroMinimap.instance != null && XaeroMinimap.instance.getSettings().caveMapsDisabled();
    }

    private static void capture(Minecraft mc, World world, Entity player, int topY) {
        int x = floor(player.posX) >> 4;
        int z = floor(player.posZ) >> 4;
        if (x != lastChunkX || z != lastChunkZ || (topY >> 4) != (lastSampleTop >> 4)) {
            sampleIndex = 0;
            lastChunkX = x;
            lastChunkZ = z;
            lastSampleTop = topY;
        }
        // 読み込み待ちで足元を飛ばすと、周辺の記録が一巡するまで足元が空欄になります。
        if (sampleIndex == 0 && !layer.readyAt(x, z)) return;
        int radius = Math.min(SAMPLE_RADIUS, Math.max(2, mc.gameSettings.renderDistanceChunks));
        int recorded = 0;
        for (int attempts = 0; attempts < 12 && recorded < 2; attempts++) {
            int[] offset = OFFSETS[sampleIndex];
            sampleIndex = (sampleIndex + 1) % OFFSETS.length;
            if (Math.max(Math.abs(offset[0]), Math.abs(offset[1])) > radius) {
                sampleIndex = 0;
                continue;
            }
            int chunkX = x + offset[0];
            int chunkZ = z + offset[1];
            Chunk chunk = CaveSampler.loaded(world, chunkX, chunkZ);
            if (chunk == null) continue;
            CaveSampler.sample(world, chunk, topY, config.depth, config.legible, COLORS, HEIGHTS);
            if (layer.putChunk(chunkX, chunkZ, COLORS, HEIGHTS)) recorded++;
        }
    }

    private static int[][] sampleOffsets() {
        List<int[]> offsets = new ArrayList<>();
        for (int x = -SAMPLE_RADIUS; x <= SAMPLE_RADIUS; x++) {
            for (int z = -SAMPLE_RADIUS; z <= SAMPLE_RADIUS; z++) offsets.add(new int[]{x, z});
        }
        offsets.sort(Comparator.<int[]>comparingInt(v -> Math.max(Math.abs(v[0]), Math.abs(v[1])))
                .thenComparingInt(v -> v[0] * v[0] + v[1] * v[1]));
        return offsets.toArray(new int[offsets.size()][]);
    }

    private static void switchLayer(Path path) {
        if (path == null ? activePath == null : path.equals(activePath)) return;
        if (layer != null) layer.close();
        activePath = path;
        layer = path == null ? null : new CaveLayer(path);
        sampleIndex = 0;
    }

    public static void terrain(GuiMap map, MapProcessor processor, int originX, int originZ, double zoom) {
        if (layer == null || !config.enabled || zoom <= 0) return;
        if (processor.getMapWorld() == null || processor.getMapWorld().getCurrentDimension() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        int halfWidth = (int) Math.ceil(mc.displayWidth / (zoom * 2)) + 3;
        int halfHeight = (int) Math.ceil(mc.displayHeight / (zoom * 2)) + 3;
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glClearColor(0, 0, 0, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_REPLACE);
            layer.draw(originX, originZ, halfWidth, halfHeight, processor.getMapWorld().getCurrentDimension().getDimId());
        } finally {
            GL11.glPopAttrib();
        }
    }

    public static int height(int surface, int x, int z) {
        return layer == null || !config.enabled ? surface : layer.height(x, z);
    }

    public static void init(GuiMap map) {
        if (menu != null) menu.release();
        if (XaeroCaveLayers.active()) menu = new CaveMenu(map, MapHooks::setTopY);
    }

    public static boolean key(GuiMap map, char character, int keyCode) {
        return menu != null && menu.map == map && menu.key(character, keyCode);
    }

    /** 線路の地図の一覧と同じ場所に開くため、片方を開いたらもう片方を閉じます。 */
    public static boolean menuOpen() { return menu != null && menu.map == Minecraft.getMinecraft().currentScreen && menu.open; }
    public static void closeMenu() {
        if (!menuOpen()) return;
        menu.open = menu.advanced = false; // ボタンの表示は次のupdateで消えます。
    }

    public static void beforeClick(GuiMap map, int x, int y) {
        if (menu != null && menu.map == map) menu.beforeClick(x, y);
    }

    public static void release(GuiMap map, int x, int y, int button) {
        if (button == 0 && menu != null && menu.map == map) menu.release(x, y);
    }

    public static void action(GuiMap map, GuiButton button) {
        if (menu == null || menu.map != map || config == null || dimensionKey == null) return;
        int id = menu.idOf(button);
        World world = Minecraft.getMinecraft().theWorld;
        boolean hasCeiling = world != null && world.provider.hasNoSky
                && dimensionKey.endsWith("." + world.provider.dimensionId);
        int mode = config.mode(dimensionKey, hasCeiling);
        switch (id) {
            case 0:
                menu.open = !menu.open;
                if (!menu.open) menu.advanced = false;
                menu.update(config, mode, activeTop);
                return;
            case 1: mode = (mode + 1) % 3; config.setMode(dimensionKey, mode); break;
            case 4: menu.advanced = !menu.advanced; menu.update(config, mode, activeTop); return;
            case 5: config.auto = config.auto >= 3 ? -1 : config.auto + 1; AUTO_HEIGHT.reset(); break;
            case 6: config.enabled = !config.enabled; break;
            case 7: config.depth = Math.max(1, Math.min(64, config.depth + (GuiScreen.isShiftKeyDown() ? -1 : 1))); break;
            case 8: config.legible = !config.legible; break;
            default: return;
        }
        config.save();
        sampleIndex = 0;
        menu.update(config, mode, activeTop);
    }

    private static void setTopY(int y) {
        if (config == null || config.topY == y) return;
        config.topY = y;
        config.save();
        sampleIndex = 0;
    }

    private static int floor(double coordinate) { return (int) Math.floor(coordinate); }

    public static String stableId(String id) {
        return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
