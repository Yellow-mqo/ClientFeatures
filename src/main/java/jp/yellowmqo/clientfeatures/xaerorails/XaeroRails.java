package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMap;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.common.MinecraftForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 読み込み済みのチャンクからRTMの線路を少しずつ読み取り、標準の地図の補正と線路の地図へ渡します。XaeroとJourneyMapの、どちらの地図でも使います。 */
public final class XaeroRails {
    static final Logger LOG = LogManager.getLogger("ClientFeatures/XaeroRails");
    private static final int CHUNKS_PER_TICK = 16, SAVE_TICKS = 200;
    private static final long NANOS_PER_TICK = 1000000L;
    /** 地図のMODごとの、地図の上で変える設定です。 */
    private static volatile RailMapSettings settings, journeyMapSettings;
    /** 最後に開いた全画面地図のMODです。地図から開いた画面でも、その地図の設定を使います。 */
    private static RailMap.Target target = RailMap.Target.XAERO;
    static RailStore store;
    /** 今のワールド・次元の路線です。地図を選べていないときはnullです。 */
    static RouteBook routes;
    private static Path storePath;
    /** 記録を選んでいる次元です。 */
    static int dimension;

    private final RtmRails rtm;
    /** 記録するワールドを、Xaeroの地図に合わせるかどうかです。なければ、同じ名前になるように自分で決めます。 */
    private final boolean xaero;
    private World world;
    private int step, ticks;
    private int[][] offsets = new int[0][];
    private int radius = -1;
    private boolean failed;

    private XaeroRails(RtmRails rtm, boolean xaero) { this.rtm = rtm; this.xaero = xaero; }

    public static void initialize() {
        if (!RailMap.atStartup() || !Loader.isModLoaded("RTM")) return;
        boolean xaero = Loader.isModLoaded("XaeroWorldMap") && "1.14.1.33".equals(Loader.instance().getIndexedModList().get("XaeroWorldMap").getVersion());
        if (!xaero && !Loader.isModLoaded("journeymap")) return;
        try {
            XaeroRails rails = new XaeroRails(new RtmRails(XaeroRails.class.getClassLoader()), xaero);
            Path config = new File(Minecraft.getMinecraft().mcDataDir, "config").toPath(), saved = config.resolve("xaero-rail-map.properties");
            if (Loader.isModLoaded("journeymap")) journeyMapSettings = RailMapSettings.journeyMap(config.resolve("journeymap-rail-map.properties"), saved);
            settings = new RailMapSettings(saved);
            RailModels.source = () -> store == null ? null : store.lines();
            FMLCommonHandler.instance().bus().register(rails);
            FMLCommonHandler.instance().bus().register(new RailLines.Opener());
            MinecraftForge.EVENT_BUS.register(new Chooser());
            if (xaero) MinecraftForge.EVENT_BUS.register(new RailMapOverlay());
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOG.warn("Unsupported RTM version. The rail map is disabled.", exception);
        }
    }
    /** 今の地図の、地図の上で変える設定です。Rail Mapが動いていなければnullです。 */
    static RailMapSettings settings() { return target == RailMap.Target.JOURNEYMAP && journeyMapSettings != null ? journeyMapSettings : settings; }
    /** 今の地図の、設定画面で変える設定です。 */
    static RailMapOptions options() { return RailMap.options(target); }
    /** ミニマップを描いている間かどうかです。表示する項目を、全画面地図と分けるために使います。 */
    static boolean minimap;
    /** ミニマップを描く間だけ、その地図のMODの設定を使います。最後に開いた全画面地図の設定は変えません。 */
    static void during(RailMap.Target value, Runnable task) {
        RailMap.Target before = target;
        boolean outer = minimap;
        target = value; minimap = true;
        try { task.run(); } finally { target = before; minimap = outer; }
    }
    /** 開く画面が全画面地図なら、その地図の設定へ切り替えます。ほかの画面では変えません。 */
    static void choose(GuiScreen screen) {
        MapView view = MapView.of(screen);
        if (view != null) target = view.target();
    }
    /** 地図の画面が作られる前に、使う設定を決めます。 */
    public static final class Chooser {
        @SubscribeEvent(priority = EventPriority.LOWEST) public void open(GuiOpenEvent event) { choose(event.gui); }
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || failed) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != world) {
            world = mc.theWorld; step = 0;
            RailSurface.reset(world);
        }
        if (world == null || mc.thePlayer == null) { switchStore(null, null); return; }
        boolean record = xaero ? XaeroWorld.select(mc) : RailWorld.select(mc);
        try { scan(mc, record); }
        catch (ReflectiveOperationException | RuntimeException exception) {
            failed = true;
            LOG.warn("Could not read RTM rails. The rail map stopped updating.", exception);
        }
        if (++ticks % SAVE_TICKS == 0 && store != null) store.flush();
    }

    static void switchStore(Path path, Path routeFolder) {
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
        if (RailSurface.put(chunk.xPosition, chunk.zPosition, columns) && xaero) XaeroWorld.redraw(chunk.xPosition, chunk.zPosition);
        if (record) store.update(chunk.xPosition, chunk.zPosition, lines, line -> remains(chunk, line));
    }
    /** 線路の形がまだ届いていないだけのコアを、撤去されたものと区別します。 */
    private boolean remains(Chunk chunk, RailLine line) {
        if (!rtm.isRail(chunk.getBlock(line.x & 15, line.y, line.z & 15))) return false;
        TileEntity tile = world.getTileEntity(line.x, line.y, line.z);
        return tile == null || rtm.isCore(tile);
    }
    /** 近いチャンクから順に並べます。 */
    static int[][] spiral(int radius) {
        List<int[]> result = new ArrayList<int[]>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) result.add(new int[] {x, z});
        result.sort(Comparator.comparingInt(offset -> offset[0] * offset[0] + offset[1] * offset[1]));
        return result.toArray(new int[0][]);
    }
}
