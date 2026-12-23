package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import jp.yellowmqo.clientfeatures.xaerocaves.MapHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraftforge.common.MinecraftForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import xaero.map.MapProcessor;
import xaero.map.WorldMap;
import xaero.map.WorldMapSession;
import xaero.map.world.MapDimension;

/** 読み込み済みのチャンクからRTMの線路を少しずつ読み取り、標準の地図の補正と線路の地図へ渡します。 */
public final class XaeroRails {
    static final Logger LOG = LogManager.getLogger("ClientFeatures/XaeroRails");
    private static final int CHUNKS_PER_TICK = 16, SAVE_TICKS = 200;
    private static final long NANOS_PER_TICK = 1000000L;
    private static volatile RailMapSettings settings;
    static RailStore store;
    /** 今のワールド・次元の路線です。地図を選べていないときはnullです。 */
    static RouteBook routes;
    private static Path storePath;

    private final RtmRails rtm;
    private final boolean minimap = Loader.isModLoaded("XaeroMinimap");
    private World world;
    private int step, ticks;
    private int[][] offsets = new int[0][];
    private int radius = -1;
    private boolean failed;

    private XaeroRails(RtmRails rtm) { this.rtm = rtm; }

    public static void initialize() {
        if (!XaeroTools.railMapAtStartup() || !Loader.isModLoaded("XaeroWorldMap") || !Loader.isModLoaded("RTM")) return;
        if (!"1.14.1.33".equals(Loader.instance().getIndexedModList().get("XaeroWorldMap").getVersion())) return;
        try {
            XaeroRails rails = new XaeroRails(new RtmRails(XaeroRails.class.getClassLoader()));
            settings = new RailMapSettings(new File(Minecraft.getMinecraft().mcDataDir, "config/xaero-rail-map.properties").toPath());
            RailModels.source = () -> store == null ? null : store.lines();
            FMLCommonHandler.instance().bus().register(rails);
            RailMapOverlay overlay = new RailMapOverlay();
            FMLCommonHandler.instance().bus().register(overlay);
            MinecraftForge.EVENT_BUS.register(overlay);
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOG.warn("Unsupported RTM version. The rail map is disabled.", exception);
        }
    }
    static RailMapSettings settings() { return settings; }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || failed) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != world) {
            world = mc.theWorld; step = 0;
            RailSurface.reset(world);
        }
        if (world == null || mc.thePlayer == null) { switchStore(null, null); return; }
        boolean record = selectStore(mc);
        try { scan(mc, record); }
        catch (ReflectiveOperationException | RuntimeException exception) {
            failed = true;
            LOG.warn("Could not read RTM rails. The rail map stopped updating.", exception);
        }
        if (++ticks % SAVE_TICKS == 0 && store != null) store.flush();
    }

    /** 地図で見ているワールド・次元の記録を選び、今いる場所の線路を記録してよいときにtrueを返します。 */
    private static boolean selectStore(Minecraft mc) {
        WorldMapSession session = WorldMapSession.getCurrentSession();
        MapProcessor processor = session == null ? null : session.getMapProcessor();
        if (processor == null || !processor.isMapWorldUsable() || processor.getMapWorld() == null) return false;
        MapDimension dimension = processor.getMapWorld().getCurrentDimension();
        String worldId = processor.getCurrentWorldId(), mapId = processor.getCurrentMWId();
        if (dimension == null || worldId == null || processor.getWorld() != mc.theWorld) return false;
        switchStore(mc.mcDataDir.toPath().resolve("XaeroRailMap").resolve(MapHooks.stableId(worldId) + "." + dimension.getDimId())
            .resolve(MapHooks.stableId(mapId == null ? "" : mapId) + ".rails"),
            mc.mcDataDir.toPath().resolve("RailRoutes").resolve(RouteBook.folderName(worldId)).resolve(Integer.toString(dimension.getDimId())));
        return store.ready() && dimension.getDimId() == mc.theWorld.provider.dimensionId
            && (mc.isIntegratedServerRunning() || processor.isCurrentMultiworldWritable()
                && (WorldMap.settings.loadChunks || WorldMap.settings.updateChunks));
    }
    private static void switchStore(Path path, Path routeFolder) {
        if (routeFolder == null) routes = null;
        else if (routes == null || !routes.folder.equals(routeFolder)) routes = new RouteBook(routeFolder);
        if (path == null ? storePath == null : path.equals(storePath)) return;
        if (store != null) store.flush();
        storePath = path;
        store = path == null ? null : new RailStore(path);
    }

    private void scan(Minecraft mc, boolean record) throws ReflectiveOperationException {
        int distance = Math.max(2, mc.gameSettings.renderDistanceChunks);
        if (distance != radius) { radius = distance; offsets = spiral(distance); step = 0; }
        int centerX = (int) Math.floor(mc.thePlayer.posX) >> 4, centerZ = (int) Math.floor(mc.thePlayer.posZ) >> 4;
        long started = System.nanoTime();
        for (int i = 0; i < CHUNKS_PER_TICK && (i == 0 || System.nanoTime() - started < NANOS_PER_TICK); i++) {
            int[] offset = offsets[step];
            step = (step + 1) % offsets.length;
            Chunk chunk = world.getChunkFromChunkCoords(centerX + offset[0], centerZ + offset[1]);
            if (chunk != null && chunk.isChunkLoaded && !(chunk instanceof EmptyChunk)) read(chunk, record);
        }
    }
    private void read(Chunk chunk, boolean record) throws ReflectiveOperationException {
        RailSurface.Columns columns = null;
        List<RailLine> lines = new ArrayList<RailLine>();
        if (!chunk.chunkTileEntityMap.isEmpty()) {
            // コアを調べる間に標準の処理が一覧へ追加することがあるため、写しを使います。
            for (Object value : chunk.chunkTileEntityMap.values().toArray()) {
                TileEntity tile = (TileEntity) value;
                if (!rtm.isRail(tile) || tile.isInvalid() || !rtm.isRail(chunk.getBlock(tile.xCoord & 15, tile.yCoord, tile.zCoord & 15))) continue;
                if (columns == null) columns = new RailSurface.Columns();
                columns.add(tile.xCoord, tile.yCoord, tile.zCoord);
                if (record && rtm.isCore(tile)) {
                    RailLine line = rtm.line(tile);
                    if (line != null) lines.add(line);
                }
            }
        }
        if (RailSurface.put(chunk.xPosition, chunk.zPosition, columns)) redraw(chunk.xPosition, chunk.zPosition);
        if (record) store.update(chunk.xPosition, chunk.zPosition, lines, line -> remains(chunk, line));
    }
    /** 線路の形がまだ届いていないだけのコアを、撤去されたものと区別します。 */
    private boolean remains(Chunk chunk, RailLine line) {
        if (!rtm.isRail(chunk.getBlock(line.x & 15, line.y, line.z & 15))) return false;
        TileEntity tile = world.getTileEntity(line.x, line.y, line.z);
        return tile == null || rtm.isCore(tile);
    }
    /** チャンクの更新と同じ印を付け、標準の地図を書き直させます。 */
    private void redraw(int chunkX, int chunkZ) {
        xaero.map.core.XaeroWorldMapCore.chunkUpdateCallback(chunkX, chunkZ);
        if (minimap) xaero.common.core.XaeroMinimapCore.chunkUpdateCallback(chunkX, chunkZ);
    }

    /** 近いチャンクから順に並べます。 */
    static int[][] spiral(int radius) {
        List<int[]> result = new ArrayList<int[]>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) result.add(new int[] {x, z});
        result.sort(Comparator.comparingInt(offset -> offset[0] * offset[0] + offset[1] * offset[1]));
        return result.toArray(new int[0][]);
    }
}
