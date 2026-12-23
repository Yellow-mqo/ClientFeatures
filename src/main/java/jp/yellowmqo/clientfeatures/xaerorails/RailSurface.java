package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/** 標準の地図が1列を上から探し始める高さを、線路に合わせて補正します。地図を作る別のスレッドからも呼ばれます。 */
public final class RailSurface {
    /** チャンク内の列ごとの線路の高さです。線路のない列は-1です。作った後は変えません。 */
    static final class Columns {
        /** その列で一番高い線路です。 */
        final short[] top = new short[256];
        Columns() { Arrays.fill(top, (short) -1); }
        void add(int x, int y, int z) {
            int index = (z & 15) << 4 | x & 15;
            top[index] = (short) Math.max(top[index], y);
        }
        boolean same(Columns other) { return other != null && Arrays.equals(top, other.top); }
    }
    private static final Map<Long, Columns> CHUNKS = new ConcurrentHashMap<Long, Columns>();
    private static volatile World world;

    private RailSurface() { }

    static void reset(World next) { CHUNKS.clear(); world = next; }
    /** 線路の列が前回と変わったときにtrueを返します。 */
    static boolean put(int chunkX, int chunkZ, Columns columns) {
        long key = key(chunkX, chunkZ);
        if (columns == null) return CHUNKS.remove(key) != null;
        if (columns.same(CHUNKS.get(key))) return false;
        CHUNKS.put(key, columns);
        return true;
    }
    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    public static int worldStart(Chunk chunk, int x, int z, int start, boolean cave) {
        return cave || chunk.worldObj != world ? start : start(chunk.xPosition, chunk.zPosition, x, z, start);
    }
    public static int minimapStart(Chunk chunk, int x, int z, int start, int cave) {
        return cave != -1 || chunk.worldObj != world ? start : start(chunk.xPosition, chunk.zPosition, x, z, start);
    }
    static int start(int chunkX, int chunkZ, int x, int z, int start) {
        Columns columns = CHUNKS.get(key(chunkX, chunkZ));
        if (columns == null) return start;
        // 開始位置を線路の高さまで上げるだけなので、屋根や地面の下の線路は描きません。
        return Math.max(start, columns.top[(z & 15) << 4 | x & 15]);
    }

    /** セーブデータの高さの記録を補正した写しを返します。地図はこの値に3を足した高さから探し始めます。 */
    public static int[] savedHeights(int[] heights, NBTTagCompound chunk) {
        if (heights == null || heights.length != 256) return heights;
        NBTTagList tiles = chunk.getCompoundTag("Level").getTagList("TileEntities", 10);
        Columns columns = null;
        for (int i = 0; i < tiles.tagCount(); i++) {
            NBTTagCompound tile = tiles.getCompoundTagAt(i);
            String id = tile.getString("id");
            if (!id.startsWith("TERail") && !id.equals("TETurntableCore") || id.startsWith("TERailroad")) continue;
            if (columns == null) columns = new Columns();
            columns.add(tile.getInteger("x"), tile.getInteger("y"), tile.getInteger("z"));
        }
        if (columns == null) return heights;
        int[] result = heights.clone();
        for (int i = 0; i < result.length; i++)
            if (columns.top[i] >= 0) result[i] = Math.max(heights[i], columns.top[i] - 3);
        return result;
    }
}
