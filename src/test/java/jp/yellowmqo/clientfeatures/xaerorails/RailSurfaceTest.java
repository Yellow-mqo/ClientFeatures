package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.Arrays;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class RailSurfaceTest {
    @After public void cleanup() { RailSurface.reset(null); }

    /** 高架の線路は読み落とさず、屋根や地面の下の線路は描きません。 */
    @Test public void columnsKeepTheHighestRailAndReportOnlyRealChanges() {
        RailSurface.Columns columns = new RailSurface.Columns();
        columns.add(-1, 70, -16); columns.add(-1, 90, -16); columns.add(-1, 80, -16); columns.add(-2, 30, -16);
        assertTrue(RailSurface.put(-1, -1, columns)); assertFalse(RailSurface.put(-1, -1, columns));
        assertEquals(90, RailSurface.start(-1, -1, 15, 0, 67)); assertEquals("地下の線路", 67, RailSurface.start(-1, -1, 14, 0, 67));
        assertEquals(67, RailSurface.start(-1, -1, 13, 0, 67)); assertEquals(67, RailSurface.start(0, 0, 15, 0, 67));
        assertTrue(RailSurface.put(-1, -1, null)); assertFalse(RailSurface.put(-1, -1, null));
    }
    private static NBTTagCompound tile(String id, int x, int y, int z, int coreX, int coreY, int coreZ) {
        NBTTagCompound tile = new NBTTagCompound();
        tile.setString("id", id); tile.setInteger("x", x); tile.setInteger("y", y); tile.setInteger("z", z);
        tile.setInteger("spX", coreX); tile.setInteger("spY", coreY); tile.setInteger("spZ", coreZ);
        return tile;
    }
    private static NBTTagCompound core(int x, int y, int z, String model) {
        NBTTagCompound tile = tile("TERailSectionCore", x, y, z, x, y, z), property = new NBTTagCompound();
        property.setString("RailModel", model); tile.setTag("Property", property);
        return tile;
    }
    @Test public void savedChunksUseTheSameStartHeights() {
        NBTTagList tiles = new NBTTagList();
        tiles.appendTag(tile("TERailBase", 1, 100, 0, 0, 100, 0));
        tiles.appendTag(core(0, 100, 0, "1067mm_PC"));
        tiles.appendTag(core(2, 40, 0, "1067mm_PC"));
        tiles.appendTag(core(3, 40, 0, "baru_platform_c01_l"));
        tiles.appendTag(tile("TERailBase", 4, 40, 0, 99, 40, 0));
        tiles.appendTag(tile("TERailroadSign", 5, 120, 0, 0, 100, 0));
        NBTTagCompound level = new NBTTagCompound(), chunk = new NBTTagCompound();
        level.setTag("TileEntities", tiles); chunk.setTag("Level", level);
        int[] heights = new int[256]; Arrays.fill(heights, 64);
        int[] original = heights.clone();
        int[] result = RailSurface.savedHeights(heights, chunk);
        assertArrayEquals(original, heights);
        assertEquals(100, result[0] + 3); assertEquals(100, result[1] + 3); assertEquals("地下の線路", 64, result[2]);
        assertEquals(64, result[3]); assertEquals(64, result[4]); assertEquals(64, result[5]);
        assertSame(heights, RailSurface.savedHeights(heights, new NBTTagCompound()));
    }
}
