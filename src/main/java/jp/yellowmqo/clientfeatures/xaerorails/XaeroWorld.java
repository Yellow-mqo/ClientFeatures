package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.Loader;
import net.minecraft.client.Minecraft;
import xaero.map.MapProcessor;
import xaero.map.WorldMap;
import xaero.map.WorldMapSession;
import xaero.map.world.MapDimension;

/** Xaeroの地図に合わせて、線路の記録と路線を選びます。Xaero's World Mapがあるときだけ使います。 */
final class XaeroWorld {
    private static final boolean MINIMAP = Loader.isModLoaded("XaeroMinimap");
    private XaeroWorld() { }

    /** 地図で見ているワールド・次元の記録を選び、今いる場所の線路を記録してよいときにtrueを返します。 */
    static boolean select(Minecraft mc) {
        WorldMapSession session = WorldMapSession.getCurrentSession();
        MapProcessor processor = session == null ? null : session.getMapProcessor();
        if (processor == null || !processor.isMapWorldUsable() || processor.getMapWorld() == null) return false;
        MapDimension dimension = processor.getMapWorld().getCurrentDimension();
        String worldId = processor.getCurrentWorldId(), mapId = processor.getCurrentMWId();
        if (dimension == null || worldId == null || processor.getWorld() != mc.theWorld) return false;
        RailWorld.open(mc, worldId, dimension.getDimId(), mapId);
        return XaeroRails.store.ready() && dimension.getDimId() == mc.theWorld.provider.dimensionId
            && (mc.isIntegratedServerRunning() || processor.isCurrentMultiworldWritable()
                && (WorldMap.settings.loadChunks || WorldMap.settings.updateChunks));
    }
    /** チャンクの更新と同じ印を付け、標準の地図を書き直させます。 */
    static void redraw(int chunkX, int chunkZ) {
        xaero.map.core.XaeroWorldMapCore.chunkUpdateCallback(chunkX, chunkZ);
        if (MINIMAP) xaero.common.core.XaeroMinimapCore.chunkUpdateCallback(chunkX, chunkZ);
    }
}
