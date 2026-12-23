package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.*;

/** 実在の路線の座標をワールドの座標へ移す、位置と縮尺です。北が真上のワールドだけを扱います。変更しない値です。 */
final class RouteAlignment {
    /** 東京のサーバーのワールドで、記録した線路から求めた値です。 */
    static final RouteAlignment PRESET = new RouteAlignment(-359.5, 206.1, 1.0066, 0, 0);
    static final int MIN_SAMPLES = 150;
    private static final double MIN_SHARE = 0.3, SAMPLE = 25, STEP = 10;
    private static final double[] RADII = {250, 120, 60, 30, 15, 8, 6, 4, 4, 3, 3, 2.5, 2.5, 2, 2, 2, 2, 2, 2.5};
    private static final int CELL = 32;

    final double x, z, scale;
    /** 線路の標本の数と、そのうち実在の路線と重なった割合です。 */
    final int samples;
    final double share;
    RouteAlignment(double x, double z, double scale, int samples, double share) { this.x = x; this.z = z; this.scale = scale; this.samples = samples; this.share = share; }
    /** 基準点を1つ合わせた、縮尺が1のときの位置です。 */
    static RouteAlignment at(double mapX, double mapZ, double worldX, double worldZ, double scale) {
        return new RouteAlignment(worldX - mapX * scale, worldZ - mapZ * scale, scale, 0, 0);
    }
    double worldX(double value) { return x + value * scale; }
    double worldZ(double value) { return z + value * scale; }
    /** 記録した線路の形で確かめられたかどうかです。 */
    boolean confirmed() { return samples >= MIN_SAMPLES && share >= MIN_SHARE; }

    /** 候補ごとに線路の形へ合わせ、一番よく重なったものを返します。 */
    static RouteAlignment fit(RouteCatalog catalog, List<RailLine> lines, List<RouteAlignment> starts) {
        List<double[]> all = samples(lines);
        int total = all.size(), step = Math.max(1, total / 5000);
        double[][] rails = new double[(total + step - 1) / step][];
        for (int i = 0; i < rails.length; i++) rails[i] = all.get(i * step);
        RouteAlignment best = null;
        for (RouteAlignment start : starts) {
            RouteAlignment result = total < MIN_SAMPLES ? new RouteAlignment(start.x, start.z, start.scale, total, 0) : fit(catalog, rails, start, total);
            if (best == null || result.share > best.share) best = result;
        }
        return best;
    }
    /** 保存した位置を確かめ、必要なときだけ合わせ直します。どこにも重ならないワールドではnullを返します。 */
    static RouteAlignment update(RouteCatalog catalog, List<RailLine> lines, RouteAlignment saved) {
        int total = samples(lines).size();
        // 記録が増えるたびに少しずつ動かないよう、1.5倍に増えるまではそのまま使います。
        if (saved != null && saved.confirmed() && total < saved.samples * 1.5) return saved;
        List<RouteAlignment> starts = new ArrayList<RouteAlignment>();
        if (saved != null) starts.add(saved);
        starts.add(PRESET);
        RouteAlignment result = fit(catalog, lines, starts);
        if (result.confirmed() || total < MIN_SAMPLES) return result;
        return saved;
    }
    private static List<double[]> samples(List<RailLine> lines) {
        List<double[]> result = new ArrayList<double[]>();
        for (RailLine line : lines) for (float[] path : line.paths) for (int i = 3; i < path.length; i += 3) {
            double dx = path[i] - path[i - 3], dz = path[i + 2] - path[i - 1], length = RouteLayout.length(dx, dz);
            int count = (int) Math.max(length < 4 ? 0 : 1, length / SAMPLE);
            for (int k = 0; k < count; k++) {
                double t = (k + 0.5) / count;
                result.add(new double[] {line.x + path[i - 3] + dx * t, line.z + path[i - 1] + dz * t, dx / length, dz / length});
            }
        }
        return result;
    }
    private static long key(double x, double z) { return RouteLayout.mix((long) Math.floor(x / CELL) << 32 | (long) Math.floor(z / CELL) & 0xffffffffL); }

    private static RouteAlignment fit(RouteCatalog catalog, double[][] rails, RouteAlignment start, int total) {
        // 線路の近くにある実在の路線だけを調べます。
        int reach = (int) Math.ceil(RADII[0] / CELL) + 1;
        Map<Long, List<double[]>> grid = new HashMap<Long, List<double[]>>();
        Set<Long> seen = new HashSet<Long>();
        double middleX = 0, middleZ = 0;
        for (double[] rail : rails) {
            double x = (rail[0] - start.x) / start.scale, z = (rail[1] - start.z) / start.scale;
            middleX += rail[0] / rails.length; middleZ += rail[1] / rails.length;
            if (seen.add(key(x, z))) for (int i = -reach; i <= reach; i++) for (int k = -reach; k <= reach; k++) grid.put(key(x + i * CELL, z + k * CELL), null);
        }
        for (RouteCatalog.Entry entry : catalog.all) for (int i = 1; i < entry.x.length; i++) {
            double dx = entry.x[i] - entry.x[i - 1], dz = entry.z[i] - entry.z[i - 1], length = RouteLayout.length(dx, dz);
            int count = (int) Math.max(1, length / STEP);
            for (int k = 0; k < count && length > 0; k++) {
                double t = (k + 0.5) / count, x = entry.x[i - 1] + dx * t, z = entry.z[i - 1] + dz * t;
                long key = key(x, z);
                if (!grid.containsKey(key)) continue;
                List<double[]> list = grid.get(key);
                if (list == null) grid.put(key, list = new ArrayList<double[]>());
                list.add(new double[] {x, z, dx / length, dz / length});
            }
        }
        double x = start.x, z = start.z, scale = start.scale;
        int matched = 0;
        for (double radius : RADII) {
            List<double[]> rows = new ArrayList<double[]>();
            for (double[] rail : rails) {
                double[] near = nearest(grid, (rail[0] - x) / scale, (rail[1] - z) / scale, rail[2], rail[3], radius);
                if (near == null) continue;
                // 線路に直角なずれだけを減らします。前後の位置は、別の向きの線路が決めます。
                double nx = -near[3], nz = near[2], px = x + near[0] * scale, pz = z + near[1] * scale;
                rows.add(new double[] {nx, nz, (nx * (px - middleX) + nz * (pz - middleZ)) / 10000, (rail[0] - px) * nx + (rail[1] - pz) * nz});
            }
            matched = rows.size();
            if (matched < 20) break;
            double[][] m = new double[3][4];
            for (double[] row : rows) for (int i = 0; i < 3; i++) for (int k = 0; k < 4; k++) m[i][k] += row[i] * row[k];
            // 縮尺は、大まかな位置が決まってから動かします。記録の範囲が狭いときに大きく変わらないよう、重しを付けます。
            for (int i = 0; i < 3; i++) m[i][i] += i < 2 ? 0.01 : radius > 60 ? 1e12 : rails.length * 0.0005;
            double[] change = solve(m);
            double factor = 1 + change[2] / 10000;
            x = middleX + (x - middleX) * factor + change[0]; z = middleZ + (z - middleZ) * factor + change[1]; scale *= factor;
        }
        return new RouteAlignment(x, z, scale, total, (double) matched / rails.length);
    }
    private static double[] nearest(Map<Long, List<double[]>> grid, double x, double z, double dx, double dz, double radius) {
        double best = radius;
        double[] result = null;
        int reach = (int) Math.ceil((radius + STEP) / CELL);
        for (int i = -reach; i <= reach; i++) for (int k = -reach; k <= reach; k++) {
            List<double[]> list = grid.get(key(x + i * CELL, z + k * CELL));
            if (list != null) for (double[] p : list) {
                if (Math.abs(p[2] * dx + p[3] * dz) < 0.97 || Math.abs((p[0] - x) * p[2] + (p[1] - z) * p[3]) > STEP) continue;
                double side = Math.abs((p[0] - x) * p[3] - (p[1] - z) * p[2]);
                if (side < best) { best = side; result = p; }
            }
        }
        return result;
    }
    private static double[] solve(double[][] m) {
        for (int i = 0; i < 3; i++) for (int row = 0; row < 3; row++) if (row != i) {
            double factor = m[row][i] / m[i][i];
            for (int k = i; k < 4; k++) m[row][k] -= factor * m[i][k];
        }
        return new double[] {m[0][3] / m[0][0], m[1][3] / m[1][1], m[2][3] / m[2][2]};
    }

    static RouteAlignment load(Path file) {
        if (!Files.isRegularFile(file)) return null;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(file)) {
            values.load(input);
            RouteAlignment result = new RouteAlignment(Double.parseDouble(values.getProperty("x", "")), Double.parseDouble(values.getProperty("z", "")),
                Double.parseDouble(values.getProperty("scale", "")), Integer.parseInt(values.getProperty("samples", "0")), Double.parseDouble(values.getProperty("share", "0")));
            if (result.scale > 0.0001 && Math.abs(result.x + result.z + result.scale) < 1e9) return result;
        } catch (IOException | IllegalArgumentException exception) { XaeroRails.LOG.warn("Could not read the route alignment", exception); }
        return null;
    }
    void save(Path file) {
        Properties values = new Properties();
        values.setProperty("x", Double.toString(x)); values.setProperty("z", Double.toString(z)); values.setProperty("scale", Double.toString(scale));
        values.setProperty("samples", Integer.toString(samples)); values.setProperty("share", Double.toString(share));
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream output = Files.newOutputStream(file)) { values.store(output, "Rail route alignment"); }
        } catch (IOException exception) { XaeroRails.LOG.warn("Could not save the route alignment", exception); }
    }
}
