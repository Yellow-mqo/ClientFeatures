package jp.yellowmqo.clientfeatures.xaerocaves;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import xaero.map.WorldMap;

final class CaveLayer {
    private static final int SIDE = 128;
    private static final int SHIFTS = 7;
    private static final int MASK = SIDE - 1;
    private static final int FORMAT = 0x58434c31;
    private static final int LEGACY_MINIMAP_SHADED = 0xFE000000;
    private static final int MAX_REGIONS = 256;
    private static final int MAX_PENDING = 16;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread worker = new Thread(r, "Xaero Cave Layers storage");
        worker.setDaemon(true);
        return worker;
    });

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            IO.shutdown();
            try {
                IO.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "Xaero Cave Layers shutdown"));
    }

    private final Path folder;
    private final LinkedHashMap<Long, Region> regions = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<Long, Future<Region>> pending = new HashMap<>();
    private final Set<Long> known = new HashSet<>();
    private final ByteBuffer uploadBuffer = BufferUtils.createByteBuffer(SIDE * SIDE * 4);
    private Future<Set<Long>> index;

    CaveLayer(Path folder) {
        this.folder = folder;
        index = IO.submit(this::listRegions);
    }

    boolean readyAt(int chunkX, int chunkZ) {
        if (index != null) return false;
        long key = key(chunkX >> (SHIFTS - 4), chunkZ >> (SHIFTS - 4));
        if (regions.containsKey(key) || (!known.contains(key) && !pending.containsKey(key))) return true;
        request(key);
        return false;
    }

    boolean putChunk(int chunkX, int chunkZ, int[] pixels, short[] heights) {
        int worldX = chunkX << 4;
        int worldZ = chunkZ << 4;
        long key = key(worldX >> SHIFTS, worldZ >> SHIFTS);
        Region region = regions.get(key);
        if (region == null) {
            if (index != null || known.contains(key) || pending.containsKey(key)) {
                request(key);
                return false;
            }
            region = new Region();
            regions.put(key, region);
        }
        if (region.copyChunk(worldX & MASK, worldZ & MASK, pixels, heights)) {
            known.add(key);
            if ((worldX & MASK) == MASK - 15) refreshTexture(x(key) + 1, z(key));
            if ((worldZ & MASK) == MASK - 15) refreshTexture(x(key), z(key) + 1);
            if ((worldX & MASK) == MASK - 15 && (worldZ & MASK) == MASK - 15) refreshTexture(x(key) + 1, z(key) + 1);
        }
        return true;
    }

    int height(int blockX, int blockZ) {
        Region region = regions.get(key(blockX >> SHIFTS, blockZ >> SHIFTS));
        return region == null ? -1 : region.heights[(blockZ & MASK) * SIDE + (blockX & MASK)];
    }

    void pump() {
        if (index != null && index.isDone()) {
            Set<Long> files = result(index);
            if (files != null) known.addAll(files);
            index = null;
        }
        Iterator<Map.Entry<Long, Future<Region>>> tasks = pending.entrySet().iterator();
        while (tasks.hasNext()) {
            Map.Entry<Long, Future<Region>> task = tasks.next();
            if (!task.getValue().isDone()) continue;
            Region region = result(task.getValue());
            if (region == null) known.remove(task.getKey());
            else {
                long key = task.getKey();
                regions.put(key, region);
                refreshTexture(x(key) + 1, z(key));
                refreshTexture(x(key), z(key) + 1);
                refreshTexture(x(key) + 1, z(key) + 1);
            }
            tasks.remove();
        }
        Iterator<Map.Entry<Long, Region>> oldest = regions.entrySet().iterator();
        while (regions.size() > MAX_REGIONS && oldest.hasNext()) {
            Map.Entry<Long, Region> entry = oldest.next();
            save(entry.getKey(), entry.getValue());
            entry.getValue().deleteTexture();
            oldest.remove();
        }
    }

    private static <T> T result(Future<T> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            MapHooks.LOG.warn("Could not load cave map data", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private void request(long key) {
        if (pending.size() < MAX_PENDING && !pending.containsKey(key)) {
            pending.put(key, IO.submit(() -> read(file(key))));
        }
    }

    private void refreshTexture(int x, int z) {
        Region region = regions.get(key(x, z));
        if (region != null) region.needsUpload = true;
    }

    void draw(int originX, int originZ, int halfWidth, int halfHeight, int dimension) {
        List<Long> visible = new ArrayList<>();
        for (long key : known) {
            int x = (x(key) << SHIFTS) - originX;
            int z = (z(key) << SHIFTS) - originZ;
            if (x < halfWidth && x + SIDE > -halfWidth && z < halfHeight && z + SIDE > -halfHeight) visible.add(key);
        }
        visible.sort(Comparator.comparingDouble(key -> Math.hypot((x(key) << SHIFTS) + SIDE / 2.0 - originX,
                (z(key) << SHIFTS) + SIDE / 2.0 - originZ)));

        int uploads = 0;
        int slopes = WorldMap.settings.terrainSlopes;
        int count = Math.min(visible.size(), MAX_REGIONS);
        for (int i = 0; i < count; i++) {
            long key = visible.get(i);
            Region region = regions.get(key);
            if (region == null) {
                request(key);
                continue;
            }
            if ((region.needsUpload || region.uploadedSlopes != slopes) && uploads < 8) {
                region.upload(uploadBuffer, regions.get(key(x(key) - 1, z(key))),
                        regions.get(key(x(key), z(key) - 1)), regions.get(key(x(key) - 1, z(key) - 1)), slopes, dimension);
                uploads++;
            }
            if (region.texture != 0) drawQuad(region.texture, (x(key) << SHIFTS) - originX, (z(key) << SHIFTS) - originZ);
        }
    }

    private static void drawQuad(int texture, int x, int z) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2i(x, z);
        GL11.glTexCoord2f(0, 1); GL11.glVertex2i(x, z + SIDE);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2i(x + SIDE, z + SIDE);
        GL11.glTexCoord2f(1, 0); GL11.glVertex2i(x + SIDE, z);
        GL11.glEnd();
    }

    void flush() {
        for (Map.Entry<Long, Region> entry : regions.entrySet()) save(entry.getKey(), entry.getValue());
    }

    void close() {
        flush();
        if (index != null) index.cancel(false);
        for (Future<Region> task : pending.values()) task.cancel(false);
        for (Region region : regions.values()) region.deleteTexture();
    }

    private void save(long key, Region region) {
        if (!region.dirty) return;
        int[] pixels = region.pixels.clone();
        short[] heights = region.heights.clone();
        region.dirty = false;
        Path file = file(key);
        IO.execute(() -> write(file, pixels, heights));
    }

    private Set<Long> listRegions() throws IOException {
        Set<Long> result = new HashSet<>();
        if (!Files.isDirectory(folder)) return result;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.cave")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                int separator = name.indexOf('_');
                if (separator < 0) continue;
                try {
                    result.add(key(Integer.parseInt(name.substring(0, separator)),
                            Integer.parseInt(name.substring(separator + 1, name.length() - 5))));
                } catch (NumberFormatException ignored) { }
            }
        }
        return result;
    }

    private static Region read(Path file) {
        Region region = new Region();
        if (!Files.isRegularFile(file)) return region;
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (input.readInt() != FORMAT) throw new IOException("Unrecognized cave region format");
            for (int i = 0; i < region.pixels.length; i++) {
                region.pixels[i] = input.readInt();
                region.heights[i] = input.readShort();
            }
            return region;
        } catch (IOException e) {
            MapHooks.LOG.warn("Could not read cave region " + file, e);
            return new Region();
        }
    }

    private static void write(Path file, int[] pixels, short[] heights) {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                output.writeInt(FORMAT);
                for (int i = 0; i < pixels.length; i++) {
                    output.writeInt(pixels[i]);
                    output.writeShort(heights[i]);
                }
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            MapHooks.LOG.warn("Could not save cave region " + file, e);
        }
    }

    private Path file(long key) { return folder.resolve(x(key) + "_" + z(key) + ".cave"); }
    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    private static int x(long key) { return (int) (key >> 32); }
    private static int z(long key) { return (int) key; }

    private static final class Region {
        final int[] pixels = new int[SIDE * SIDE];
        final short[] heights = new short[SIDE * SIDE];
        boolean needsUpload = true;
        boolean dirty;
        int texture;
        int uploadedSlopes = -1;

        Region() { Arrays.fill(heights, (short) -1); }

        boolean copyChunk(int x, int z, int[] colors, short[] levels) {
            boolean changed = false;
            for (int dz = 0; dz < 16; dz++) {
                for (int dx = 0; dx < 16; dx++) {
                    int source = dz * 16 + dx;
                    int target = (z + dz) * SIDE + x + dx;
                    if (pixels[target] == colors[source] && heights[target] == levels[source]) continue;
                    pixels[target] = colors[source];
                    heights[target] = levels[source];
                    changed = true;
                }
            }
            dirty |= changed;
            needsUpload |= changed;
            return changed;
        }

        void upload(ByteBuffer buffer, Region west, Region north, Region northwest, int slopes, int dimension) {
            if (texture == 0) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            buffer.clear();
            for (int i = 0; i < pixels.length; i++) {
                int rgba = pixels[i];
                int y = heights[i];
                // 旧バージョンで保存したMinimapの色には、起伏の陰影が含まれています。
                if (slopes > 0 && y >= 0 && (rgba & 0xFF000000) != LEGACY_MINIMAP_SHADED) {
                    int x = i & MASK;
                    int z = i >> SHIFTS;
                    Region northRegion = z == 0 ? north : this;
                    Region diagonalRegion = x == 0 ? (z == 0 ? northwest : west) : northRegion;
                    int northY = pixelHeight(northRegion, x, z - 1);
                    int diagonalY = pixelHeight(diagonalRegion, x - 1, z - 1);
                    rgba = CaveRelief.shade(rgba, y, northY, diagonalY, slopes, dimension);
                }
                buffer.put((byte) (rgba >> 16));
                buffer.put((byte) (rgba >> 8));
                buffer.put((byte) rgba);
                buffer.put((byte) 255);
            }
            buffer.flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, SIDE, SIDE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
            needsUpload = false;
            uploadedSlopes = slopes;
        }

        private static int pixelHeight(Region region, int x, int z) {
            return region == null ? -1 : region.heights[(z & MASK) * SIDE + (x & MASK)];
        }

        void deleteTexture() {
            if (texture != 0) GL11.glDeleteTextures(texture);
        }
    }
}
