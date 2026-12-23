package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import net.minecraft.client.Minecraft;
import xaero.map.MapProcessor;
import xaero.map.file.RegionDetection;
import xaero.map.region.LeveledRegion;
import xaero.map.world.MapDimension;

/**
 * 全画面地図を標準の下限より縮小したときの、地形の負荷を抑えます。XaeroMapTransformerが差し込んだ呼び出しから使います。
 * 標準では画面内の512ブロック四方の区画を毎フレームすべて調べるため、探索した区画のない4096ブロック四方の大区画を先に飛ばします。
 */
public final class MapZoom {
    /** 標準の下限の0.0625倍から、3段階縮小できるようにします。 */
    public static final double MINIMUM = 1 / 128.0;
    static final int LEVEL = 3;
    private static final long REFRESH = 500000000L;
    /** 1フレームに描く地形の画像の上限です。標準の下限のまま4Kの画面で描ける枚数より少なくはしません。 */
    private static final int BUDGET = 4096;
    private static MapDimension dimension;
    private static long refreshed;
    /** 大区画ごとの、探索した区画の数です。 */
    private static Map<Long, Integer> explored = new HashMap<Long, Integer>();
    private static Set<Long> shown = new HashSet<Long>();
    private static boolean active;
    private MapZoom() { }

    static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** 描画の前に、描く大区画を決めます。戻り値は、Xaeroがメモリに保つ区画の数の目安です。 */
    public static int viewed(int amount, MapProcessor processor, int level, int minX, int maxX, int minZ, int maxZ) {
        active = level == LEVEL;
        if (!active) return amount;
        MapDimension current = processor.getMapWorld().getCurrentDimension();
        long now = System.nanoTime();
        if (current != dimension || now - refreshed > REFRESH) { dimension = current; refreshed = now; explored = explored(current); }
        Minecraft mc = Minecraft.getMinecraft();
        shown = select(explored, minX, maxX, minZ, maxZ, Math.max(BUDGET, mc.displayWidth / 32 * (mc.displayHeight / 32)));
        return Math.min(amount, shown.size() + 1);
    }
    /** 大区画の中を調べるループの開始位置です。描かない大区画では、ループの終わりを返して中を調べません。 */
    public static int first(int start, int level, int x, int z) { return !active || level != LEVEL || shown.contains(key(x, z)) ? start : 1 << level; }

    private static Map<Long, Integer> explored(MapDimension dimension) {
        Map<Long, Integer> result = new HashMap<Long, Integer>();
        Hashtable<Integer, Hashtable<Integer, RegionDetection>> detected = dimension.getDetectedRegions();
        // 保存済みでまだ使っていない区画は別のスレッドが見つけるため、表ごとに止めて写します。
        if (detected != null) synchronized (detected) {
            for (Map.Entry<Integer, Hashtable<Integer, RegionDetection>> column : detected.entrySet()) synchronized (column.getValue()) {
                for (Integer z : column.getValue().keySet()) result.merge(key(column.getKey() >> LEVEL, z >> LEVEL), 1, Integer::sum);
            }
        }
        Set<LeveledRegion<?>> regions = dimension.getMapRegions().getUnsyncedList();
        synchronized (regions) {
            for (LeveledRegion<?> region : regions) if (region.getLevel() == 0) result.merge(key(region.getRegionX() >> LEVEL, region.getRegionZ() >> LEVEL), 1, Integer::sum);
        }
        return result;
    }
    /** 画面内の探索済みの大区画です。区画の合計がbudgetを超えるときは、画面の中央に近いものから選びます。 */
    static Set<Long> select(Map<Long, Integer> explored, int minX, int maxX, int minZ, int maxZ, int budget) {
        Set<Long> result = new HashSet<Long>();
        int total = 0;
        for (Map.Entry<Long, Integer> entry : explored.entrySet()) {
            int x = (int) (entry.getKey() >> 32), z = (int) (long) entry.getKey();
            if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
            result.add(entry.getKey()); total += entry.getValue();
        }
        if (total <= budget) return result;
        List<Long> order = new ArrayList<Long>(result);
        final double centerX = (minX + maxX) / 2.0, centerZ = (minZ + maxZ) / 2.0;
        order.sort(Comparator.comparingDouble(key -> Math.hypot((int) (key >> 32) - centerX, (int) (long) key - centerZ)));
        result.clear(); total = 0;
        for (Long key : order) {
            total += explored.get(key);
            if (total > budget) break;
            result.add(key);
        }
        return result;
    }
}
