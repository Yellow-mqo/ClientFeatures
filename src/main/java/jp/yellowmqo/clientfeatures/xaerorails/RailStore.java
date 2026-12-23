package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** 1つのワールド・次元の線路の記録です。保存と読み込みだけを別のスレッドで行い、ほかはクライアントスレッドから使います。 */
final class RailStore {
    private static final int FORMAT = 0x58524c31;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "Xaero Rail Map storage");
        worker.setDaemon(true);
        return worker;
    });
    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            IO.shutdown();
            try { IO.awaitTermination(5, TimeUnit.SECONDS); }
            catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
        }, "Xaero Rail Map shutdown"));
    }
    /** チャンク内に残っている線路かどうかを答えます。 */
    interface Presence { boolean remains(RailLine line); }

    private final Path file;
    // コアのあるチャンクごとに、コアの座標をキーにして持ちます。
    private final Map<Long, Map<Integer, RailLine>> chunks = new HashMap<Long, Map<Integer, RailLine>>();
    private Future<List<RailLine>> loading;
    private boolean dirty;
    private int version;

    RailStore(Path file) {
        this.file = file;
        loading = IO.submit(() -> read(file));
    }
    /** 読み込みが終わるまではfalseを返します。終わる前の記録で保存済みのファイルを上書きしません。 */
    boolean ready() {
        if (loading == null) return true;
        if (!loading.isDone()) return false;
        try { for (RailLine line : loading.get()) put(line); }
        catch (ExecutionException exception) { XaeroRails.LOG.warn("Could not load the rail map", exception.getCause()); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); return false; }
        loading = null; version++;
        return true;
    }
    int version() { return version; }
    List<RailLine> lines() {
        List<RailLine> result = new ArrayList<RailLine>();
        for (Map<Integer, RailLine> chunk : chunks.values()) result.addAll(chunk.values());
        return result;
    }
    /** 読み込み済みのチャンクで見つけた線路を反映し、撤去された線路を消します。 */
    void update(int chunkX, int chunkZ, List<RailLine> found, Presence presence) {
        Map<Integer, RailLine> known = chunks.get(chunk(chunkX, chunkZ));
        if (known == null && found.isEmpty()) return;
        boolean changed = false;
        Set<Integer> seen = new HashSet<Integer>();
        for (RailLine line : found) {
            seen.add(position(line));
            RailLine old = known == null ? null : known.get(position(line));
            if (line.equals(old)) continue;
            put(line); changed = true;
        }
        known = chunks.get(chunk(chunkX, chunkZ));
        if (known != null) {
            for (Iterator<RailLine> lines = known.values().iterator(); lines.hasNext();) {
                RailLine line = lines.next();
                if (seen.contains(position(line)) || presence.remains(line)) continue;
                lines.remove(); changed = true;
            }
            if (known.isEmpty()) chunks.remove(chunk(chunkX, chunkZ));
        }
        if (changed) { dirty = true; version++; }
    }
    private void put(RailLine line) {
        long key = chunk(line.x >> 4, line.z >> 4);
        Map<Integer, RailLine> lines = chunks.get(key);
        if (lines == null) chunks.put(key, lines = new HashMap<Integer, RailLine>());
        lines.put(position(line), line);
    }
    void flush() {
        if (!dirty || loading != null) return;
        dirty = false;
        List<RailLine> snapshot = lines();
        IO.execute(() -> write(file, snapshot));
    }
    /** 依頼済みの保存が終わるまで待ちます。 */
    static void awaitStorage() throws Exception { IO.submit(() -> { }).get(); }

    private static List<RailLine> read(Path file) throws IOException {
        List<RailLine> result = new ArrayList<RailLine>();
        if (!Files.isRegularFile(file)) return result;
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (input.readInt() != FORMAT) throw new IOException("Unrecognized rail map format");
            for (int count = input.readInt(); count > 0; count--) result.add(RailLine.read(input));
            return result;
        } catch (IOException exception) {
            // 壊れたファイルは残し、新しい記録で上書きしません。
            Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            throw exception;
        }
    }
    private static void write(Path file, List<RailLine> lines) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary))))) {
                output.writeInt(FORMAT); output.writeInt(lines.size());
                for (RailLine line : lines) line.write(output);
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) { XaeroRails.LOG.warn("Could not save the rail map " + file, exception); }
    }
    private static long chunk(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    private static int position(RailLine line) { return line.y << 8 | (line.z & 15) << 4 | line.x & 15; }
}
