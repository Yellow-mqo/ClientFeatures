package jp.yellowmqo.clientfeatures.xaerocaves;

import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.init.Blocks;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import xaero.map.BlockPos;
import xaero.map.MapWriter;
import xaero.map.WorldMap;
import xaero.map.cache.BlockStateColorTypeCache;
import xaero.map.misc.Misc;
import xaero.map.region.OverlayManager;

final class CaveSampler {
    static final int SURFACE = Integer.MAX_VALUE;
    static final int FULL = Integer.MIN_VALUE;
    static final int UNKNOWN_HEIGHT = -1;
    static final int GLOWING_PIXEL = 0xFD000000;
    private static final BlockPos COLOR_POS = new BlockPos();
    private static MapWriter palette;

    static int ceiling(World world, int x, int y, int z, int radius) {
        int first = Math.max(0, y + 1);
        if (first > 255) return SURFACE;
        int center = SURFACE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int wx = x + dx;
                int wz = z + dz;
                Chunk chunk = loaded(world, wx >> 4, wz >> 4);
                if (chunk == null) return SURFACE;
                int lx = wx & 15;
                int lz = wz & 15;
                if (!world.provider.hasNoSky && chunk.getSavedLightValue(EnumSkyBlock.Sky, lx, first, lz) == 15) return SURFACE;
                int height = world.provider.hasNoSky ? 255 : Math.min(255, chunk.getHeightValue(lx, lz));
                int ceiling = first;
                while (ceiling <= height && !solidCeiling(chunk.getBlock(lx, ceiling, lz))) ceiling++;
                if (ceiling > height) return SURFACE;
                if (dx == 0 && dz == 0) center = Math.min(ceiling, first + 3);
            }
        }
        return center;
    }

    private static boolean solidCeiling(Block block) {
        Material material = block.getMaterial();
        return material.isSolid() && material != Material.leaves && !material.isReplaceable() && material.getMaterialMobility() != 1
                && block.getLightOpacity() != 0 && !palette().shouldOverlay(block, block.getLightOpacity());
    }

    static Chunk loaded(World world, int chunkX, int chunkZ) {
        if (!world.getChunkProvider().chunkExists(chunkX, chunkZ)) return null;
        Chunk chunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        return chunk == null || chunk.isEmpty() ? null : chunk;
    }

    static void sample(World world, Chunk chunk, int topY, int depth, boolean legible, int[] pixels, short[] heights) {
        boolean full = topY == FULL;
        int top = full ? Math.min(255, chunk.getTopFilledSegment() + 15) : topY;
        int bottom = full ? 0 : Math.max(0, top - depth + 1);
        MapWriter writer = palette();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int start = full && !WorldMap.settings.ignoreHeightmaps
                        ? Math.min(top + 1, chunk.getHeightValue(x, z)) : top;
                sampleColumn(world, chunk, x, z, start, bottom, depth, full, legible, writer, pixels, heights);
            }
        }
    }

    private static void sampleColumn(World world, Chunk chunk, int x, int z, int top, int bottom, int depth,
                                     boolean full, boolean legible, MapWriter writer, int[] pixels, short[] heights) {
        int index = z * 16 + x;
        int worldX = (chunk.xPosition << 4) + x;
        int worldZ = (chunk.zPosition << 4) + z;
        pixels[index] = 0;
        heights[index] = UNKNOWN_HEIGHT;
        boolean skipRoof = full;
        boolean inOpening = !full;
        boolean glowingFloor = false;
        float uncovered = 1.0f;
        float red = 0.0f;
        float green = 0.0f;
        float blue = 0.0f;
        for (int y = top; y >= bottom; y--) {
            Block block = y == 256 ? Blocks.air : chunk.getBlock(x, y, z);
            Material material = block.getMaterial();
            if (material == Material.air) {
                inOpening = true;
                continue;
            }
            if (skipRoof) {
                // 全高度では地表側の屋根を越え、地下側の空間を探します。
                if (inOpening && !material.getCanBurn() && solidCeiling(block)) {
                    skipRoof = false;
                    inOpening = false;
                }
                continue;
            }
            if (material.isLiquid()) inOpening = true;
            if (!inOpening) continue;
            int metadata = chunk.getBlockMetadata(x, y, z);
            int state = Misc.getStateId(Block.getIdFromBlock(block), metadata);
            if (block == Blocks.glass || block == Blocks.glass_pane
                    || writer.isInvisible(world, block, metadata, state, WorldMap.settings.flowers)) continue;
            MapColor color = block.getMapColor(metadata);
            if (color == null || (color.colorValue == 0 && WorldMap.settings.colours != 0)) continue;
            int argb = blockColor(writer, world, block, state, worldX, y, worldZ, color.colorValue);
            boolean overlay = writer.shouldOverlay(block, block.getLightOpacity());
            boolean glowing = writer.isGlowing(block);
            float brightness = brightness(world, chunk, x, y, z, top, depth, full, legible, glowing);
            float coverage = overlay ? (argb >>> 24) / 255.0f : 1.0f;
            float contribution = uncovered * coverage * brightness;
            red += (argb >> 16 & 255) * contribution;
            green += (argb >> 8 & 255) * contribution;
            blue += (argb & 255) * contribution;
            if (!overlay) {
                heights[index] = (short) y;
                glowingFloor = glowing;
                break;
            }
            uncovered *= 1.0f - coverage;
        }
        if (heights[index] != UNKNOWN_HEIGHT || uncovered < 1.0f) {
            pixels[index] = (glowingFloor ? GLOWING_PIXEL : 0xFF000000) | ((int) red << 16) | ((int) green << 8) | (int) blue;
        }
    }

    private static float brightness(World world, Chunk chunk, int x, int y, int z, int top, int depth,
                                    boolean full, boolean legible, boolean glowing) {
        if (glowing) return 1.0f;
        if (legible) return legibleBrightness(y, top, depth, full);
        float shade = 1.0f;
        if (WorldMap.settings.lighting) {
            int above = y + 1;
            int block = above > 255 ? 0 : chunk.getSavedLightValue(EnumSkyBlock.Block, x, above, z);
            int sky = world.provider.hasNoSky ? 0
                    : above > 255 ? 15 : chunk.getSavedLightValue(EnumSkyBlock.Sky, x, above, z);
            shade = (9.0f + Math.max(block, sky)) / 24.0f;
        }
        if (WorldMap.settings.terrainDepth) {
            float height = full ? (float) y / world.getActualHeight() : (float) (y - top + depth) / depth;
            float minimum = WorldMap.settings.terrainSlopes >= 2 ? 0.9f : 0.7f;
            float maximum = WorldMap.settings.terrainSlopes >= 2 ? 1.0f : 1.15f;
            shade *= Math.max(minimum, Math.min(maximum, 0.7f + 0.3f * height));
        }
        return shade;
    }

    static float legibleBrightness(int y, int top, int depth, boolean full) {
        if (!full) return Math.min(1.0f, (float) (y - top + depth) / depth);
        // 全高度では64ブロックごとに明暗の向きを反転して、隣り合う高さを見分けやすくします。
        int offset = y & 63;
        int bandHeight = (y & 64) == 0 ? offset : 63 - offset;
        return (17.0f + bandHeight) / 80.0f;
    }

    private static MapWriter palette() {
        if (palette == null) {
            // 地上地図とは別に色キャッシュを持たせます。
            palette = new MapWriter(new OverlayManager(), new BlockStateColorTypeCache());
            if (Minecraft.getMinecraft().getResourceManager() instanceof IReloadableResourceManager) {
                IReloadableResourceManager manager = (IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager();
                manager.registerReloadListener(resources -> palette.requestCachedColoursClear());
            }
        }
        return palette;
    }

    private static int blockColor(MapWriter writer, World world, Block block, int state, int x, int y, int z, int fallback) {
        COLOR_POS.setPos(x, y, z);
        int opacity = block.getMaterial().isLiquid() ? 191 : block == Blocks.ice ? 216 : 127;
        int argb = opacity << 24 | fallback;
        try {
            if (WorldMap.settings.colours == 0) {
                int texture = writer.loadBlockColourFromTexture(state, true, COLOR_POS);
                if (texture >>> 24 != 0) argb = texture;
            }
            if (WorldMap.settings.colours == 0 || WorldMap.settings.biomeColorsVanillaMode) {
                int tint = block.colorMultiplier(world, x, y, z);
                argb = (argb & 0xFF000000)
                        | ((argb >> 16 & 255) * (tint >> 16 & 255) / 255 << 16)
                        | ((argb >> 8 & 255) * (tint >> 8 & 255) / 255 << 8)
                        | ((argb & 255) * (tint & 255) / 255);
            }
        } catch (RuntimeException | LinkageError e) {
            // 色を読み取れないブロックには既定の地図色を使います。
        }
        return argb;
    }

}
