package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

// 前後フレームの動きを推定し、露光時間中の中間像を積分します。
final class CameraShutterBlur {
    // 動きを推定する格子の間隔(px)です。
    // 4 pxにすると、シェーダーのざらつきで格子ごとの動きがばらつき、車体がまだらなもやになりました(0.11.18)。
    static final int STEP = 8;
    // 縮小画像の段数です。最も粗い段(1/8)で±15画素を探すため、1フレームの間に約120 pxまでの移動を追えます。
    // 露光中は毎フレーム取り込むため、前後のフレームの移動はこの範囲に収まりやすくなります。
    static final int LEVELS = 3;
    private static final int COARSE_STRIDE = 8;
    // 推定先に観測がない格子を、近くの動きで埋める回数です(STEP×回数 pxまで届きます)。
    private static final int FILL_PASSES = 2;
    private static final float[] LINEAR = new float[256];
    private static final int[] SRGB = new int[1 << 16];
    // 合成の重い処理を行ごとに分けて並行に進めます。ゲームの描画を妨げないよう、コアの半分までにします。
    private static final java.util.concurrent.ForkJoinPool PARALLEL = new java.util.concurrent.ForkJoinPool(
        Math.max(1, Runtime.getRuntime().availableProcessors() / 2), pool -> {
            java.util.concurrent.ForkJoinWorkerThread thread = java.util.concurrent.ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
            thread.setName("ClientFeatures Camera Blur " + thread.getPoolIndex());
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        }, null, false);

    static {
        for (int i = 0; i < LINEAR.length; i++) {
            double value = i / 255.0;
            LINEAR[i] = (float) (value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4));
        }
        for (int i = 0; i < SRGB.length; i++) {
            double value = i / (double) (SRGB.length - 1);
            SRGB[i] = (int) Math.round(255 * (value <= 0.0031308 ? 12.92 * value : 1.055 * Math.pow(value, 1 / 2.4) - 0.055));
        }
    }
    private final int width, height, columns, rows;
    private final float[] red, green, blue;
    private final float[] x, y;
    private final int[] gridX;
    private final float[] fractionX;

    CameraShutterBlur(int width, int height) {
        this.width = width;
        this.height = height;
        columns = (width - 1) / STEP + 2;
        rows = (height - 1) / STEP + 2;
        red = new float[width * height];
        green = new float[red.length];
        blue = new float[red.length];
        x = new float[columns * rows];
        y = new float[x.length];
        gridX = new int[width];
        fractionX = new float[width];
        for (int px = 0; px < width; px++) {
            gridX[px] = px / STEP;
            fractionX[px] = (px % STEP) / (float) STEP;
        }
    }

    private CameraShutterTiming timing;
    private CameraShutterCapture.Frame before;
    private float total;

    /** 取り込んだ全フレームをまとめて合成します。 */
    CameraRaster render(List<CameraShutterCapture.Frame> frames, double seconds) throws IOException {
        start(frames.get(0), seconds);
        for (int i = 1; i < frames.size(); i++) add(frames.get(i));
        return finish();
    }

    /** 露光の最初のフレームを受け取ります。 */
    void start(CameraShutterCapture.Frame first, double seconds) {
        timing = new CameraShutterTiming(seconds);
        before = first;
        total = 0;
        timing.sample(first.time);
    }

    /**
     * 次のフレームを受け取り、直前のフレームとの間を合成に加えます。
     * 取り込みながら順に呼べるよう、保持するのは直前の1枚だけです。使い終えた直前のフレームの画素を返します。
     */
    int[] add(CameraShutterCapture.Frame after) {
        double[] weights = timing.sample(after.time);
        double interval = weights[0] + weights[1];
        if (interval > 0) {
            float fraction = (float) (2 * weights[1] / interval);
            integrate(before.pixels, after.pixels, fraction, (float) interval);
            total += (float) interval;
        }
        int[] used = before.pixels;
        before = after;
        return used;
    }

    /** 露光時間を超えるフレームを受け取ったかです。 */
    boolean finished() { return timing != null && timing.finished(); }

    /** 合成を仕上げて画像にします。 */
    CameraRaster finish() throws IOException {
        CameraRaster raster = new CameraRaster(width, height);
        boolean success = false;
        try {
            int[] line = new int[width];
            for (int py = 0; py < height; py++) {
                int offset = py * width;
                for (int px = 0; px < width; px++) {
                    int index = offset + px;
                    line[px] = total == 0 ? before.pixels[index]
                        : encode(red[index] / total) << 16 | encode(green[index] / total) << 8 | encode(blue[index] / total);
                }
                raster.tile(0, py, width, 1, line, width);
            }
            success = true;
            return raster;
        } finally { if (!success) raster.close(); }
    }

    private void integrate(int[] before, int[] after, float fraction, float time) {
        if (Arrays.equals(before, after)) {
            for (int i = 0; i < before.length; i++) add(i, before[i], time);
            return;
        }
        Level[] a = pyramid(before), b = pyramid(after);
        Flow forward = estimate(a, b), backward = estimate(b, a);
        int[] cameraMotion = globalMotion(a[0], b[0], forward);
        if (cameraMotion != null) {
            for (int i = 0; i < x.length; i++) {
                x[i] = cameraMotion[0] * 2;
                y[i] = cameraMotion[1] * 2;
            }
            float distance = (float) Math.hypot(cameraMotion[0] * 2, cameraMotion[1] * 2);
            int samples = Math.max(1, Math.min(256, (int) Math.ceil(distance * fraction / 0.75F)));
            for (int i = 0; i < samples; i++)
                accumulate(before, after, fraction * (i + 0.5F) / samples, time / samples);
            return;
        }
        checkConsistency(forward, backward);
        checkConsistency(backward, forward);
        float distance = Math.max(forward.distance, backward.distance);
        if (distance == 0) {
            for (int i = 0; i < before.length; i++) {
                add(i, before[i], time * (1 - fraction * 0.5F));
                add(i, after[i], time * fraction * 0.5F);
            }
            return;
        }
        // 移動中は画素より細かい間隔で軌跡を積分し、速い動きにも点線や二重像が出にくくします。
        int samples = Math.max(1, Math.min(64, (int) Math.ceil(distance * fraction / 0.75F)));
        for (int i = 0; i < samples; i++) {
            float t = fraction * (i + 0.5F) / samples;
            interpolationField(forward, backward, t);
            accumulate(before, after, t, time / samples);
        }
    }

    /** 0からcount-1までの行を、並行に処理します。各行は別々の画素だけを書き換える必要があります。 */
    private static void rows(int count, java.util.function.IntConsumer body) {
        int chunks = Math.min(count, PARALLEL.getParallelism() * 4);
        if (chunks <= 1) { for (int i = 0; i < count; i++) body.accept(i); return; }
        PARALLEL.submit(() -> java.util.stream.IntStream.range(0, chunks).parallel().forEach(chunk -> {
            for (int i = chunk * count / chunks, end = (chunk + 1) * count / chunks; i < end; i++) body.accept(i);
        })).join();
    }

    private Flow estimate(Level[] a, Level[] b) {
        Flow flow = new Flow(columns * rows);
        float[] rowDistance = new float[rows];
        rows(rows, gy -> { for (int gx = 0; gx < columns; gx++) {
            int px = Math.min(width - 1, gx * STEP), py = Math.min(height - 1, gy * STEP);
            int zero = cost(a[0], b[0], px / 2, py / 2, 0, 0);
            if (zero <= 30) continue;
            int dx = 0, dy = 0, best = 0;
            // 1/8から1/2まで順に照合し、小さな探索窓でも大きな移動を追います。
            for (int level = a.length - 1; level >= 0; level--) {
                int cx = px >> (level + 1), cy = py >> (level + 1);
                dx *= 2;
                dy *= 2;
                best = cost(a[level], b[level], cx, cy, dx, dy);
                for (int stride = level == a.length - 1 ? COARSE_STRIDE : 1; stride > 0; stride /= 2) {
                    int originX = dx, originY = dy;
                    for (int sy = originY - stride; sy <= originY + stride; sy += stride) {
                        for (int sx = originX - stride; sx <= originX + stride; sx += stride) {
                            if (sx == originX && sy == originY) continue;
                            int candidate = cost(a[level], b[level], cx, cy, sx, sy);
                            if (candidate < best) {
                                best = candidate;
                                dx = sx;
                                dy = sy;
                            }
                        }
                    }
                }
            }
            int index = gy * columns + gx;
            if (zero - best > 30) {
                flow.x[index] = dx * 2;
                flow.y[index] = dy * 2;
                flow.weight[index] = 1 + Math.min(5F, (zero - best) / 110F);
                rowDistance[gy] = Math.max(rowDistance[gy], (float) Math.hypot(flow.x[index], flow.y[index]));
            }
        } });
        for (float distance : rowDistance) flow.distance = Math.max(flow.distance, distance);
        return flow;
    }

    private static int cost(Level a, Level b, int x, int y, int dx, int dy) {
        int score = 2 * (Math.abs(dx) + Math.abs(dy));
        for (int sy = -2; sy <= 2; sy++) for (int sx = -2; sx <= 2; sx++) {
            score += Math.abs(a.at(x + sx, y + sy) - b.at(x + sx + dx, y + sy + dy));
        }
        return score;
    }

    private Level[] pyramid(int[] pixels) {
        Level[] levels = new Level[LEVELS];
        int w = width, h = height;
        for (int i = 0; i < levels.length; i++) {
            Level previous = i > 0 ? levels[i - 1] : null;
            Level down = new Level((w + 1) / 2, (h + 1) / 2);
            for (int py = 0; py < down.height; py++) {
                int top = 2 * py, bottom = Math.min(top + 1, h - 1);
                for (int px = 0; px < down.width; px++) {
                    int left = 2 * px, right = Math.min(left + 1, w - 1);
                    int sum = previous == null
                        ? luma(pixels[top * w + left]) + luma(pixels[top * w + right])
                            + luma(pixels[bottom * w + left]) + luma(pixels[bottom * w + right])
                        : previous.at(left, top) + previous.at(right, top) + previous.at(left, bottom) + previous.at(right, bottom);
                    down.values[py * down.width + px] = (byte) ((sum + 2) / 4);
                }
            }
            levels[i] = down;
            w = down.width;
            h = down.height;
        }
        return levels;
    }

    private static int luma(int rgb) {
        return ((rgb >> 16 & 255) * 77 + (rgb >> 8 & 255) * 150 + (rgb & 255) * 29 + 128) >> 8;
    }

    private int[] globalMotion(Level a, Level b, Flow flow) {
        // 画面の大半が同じ動きをしている場合は、単一の移動量を使って直線の歪みを防ぎます。
        int[] votes = new int[257 * 257];
        for (int i = 0; i < flow.x.length; i++) {
            int dx = Math.max(-128, Math.min(128, flow.x[i] / 2));
            int dy = Math.max(-128, Math.min(128, flow.y[i] / 2));
            votes[(dy + 128) * 257 + dx + 128]++;
        }
        int dx = 0, dy = 0;
        double best = globalCost(a, b, 0, 0);
        for (int candidate = 0; candidate < 24; candidate++) {
            int bin = 0;
            for (int i = 1; i < votes.length; i++) if (votes[i] > votes[bin]) bin = i;
            if (votes[bin] == 0) break;
            votes[bin] = 0;
            int cx = bin % 257 - 128, cy = bin / 257 - 128;
            double score = globalCost(a, b, cx, cy);
            if (score < best) { best = score; dx = cx; dy = cy; }
        }
        int originX = dx, originY = dy;
        for (int cy = originY - 1; cy <= originY + 1; cy++) for (int cx = originX - 1; cx <= originX + 1; cx++) {
            double score = globalCost(a, b, cx, cy);
            if (score < best) { best = score; dx = cx; dy = cy; }
        }
        return best < 3 ? new int[] {dx, dy} : null;
    }

    private static double globalCost(Level a, Level b, int dx, int dy) {
        int sum = 0, count = 0;
        int marginX = Math.min(a.width / 4, 16), marginY = Math.min(a.height / 4, 16);
        for (int py = marginY; py < a.height - marginY; py += Math.max(1, a.height / 24))
            for (int px = marginX; px < a.width - marginX; px += Math.max(1, a.width / 32)) {
                if (px + dx < 0 || py + dy < 0 || px + dx >= b.width || py + dy >= b.height) continue;
                sum += Math.abs(a.at(px, py) - b.at(px + dx, py + dy));
                count++;
            }
        if (count < Math.max(1, (a.width - 2 * marginX) / Math.max(1, a.width / 32)
                * (a.height - 2 * marginY) / Math.max(1, a.height / 24) / 2)) return Double.POSITIVE_INFINITY;
        return sum / (double) count + 0.02 * (Math.abs(dx) + Math.abs(dy));
    }

    private void checkConsistency(Flow flow, Flow reverse) {
        // 往復で元の位置に戻れない対応は、重ね合わせる際の信頼度を下げます。
        for (int gy = 0; gy < rows; gy++) for (int gx = 0; gx < columns; gx++) {
            int i = gy * columns + gx;
            float toX = Math.max(0, Math.min(columns - 1.001F, gx + flow.x[i] / (float) STEP));
            float toY = Math.max(0, Math.min(rows - 1.001F, gy + flow.y[i] / (float) STEP));
            int left = (int) toX, top = (int) toY, j = top * columns + left;
            float fx = toX - left, fy = toY - top;
            float dx = flow.x[i] + interpolate(reverse.x[j], reverse.x[j + 1],
                reverse.x[j + columns], reverse.x[j + columns + 1], fx, fy);
            float dy = flow.y[i] + interpolate(reverse.y[j], reverse.y[j + 1],
                reverse.y[j + columns], reverse.y[j + columns + 1], fx, fy);
            flow.weight[i] /= 1 + (dx * dx + dy * dy) / 16;
        }
    }

    private void interpolationField(Flow forward, Flow backward, float t) {
        Arrays.fill(x, 0);
        Arrays.fill(y, 0);
        float[] weight = new float[x.length];
        project(forward, t, 1, weight);
        project(backward, 1 - t, -1, weight);
        for (int i = 0; i < x.length; i++) {
            if (weight[i] == 0) continue;
            x[i] /= weight[i];
            y[i] /= weight[i];
        }
        // 投影先に観測がない格子をゼロに落とすと、軌跡が格子ごとに波打つため近傍から補います。
        for (int pass = 0; pass < FILL_PASSES; pass++) {
            boolean filled = false;
            float[] previousX = x.clone(), previousY = y.clone(), previousWeight = weight.clone();
            for (int gy = 0; gy < rows; gy++) for (int gx = 0; gx < columns; gx++) {
                int i = gy * columns + gx;
                if (previousWeight[i] != 0) continue;
                float total = 0, dx = 0, dy = 0;
                for (int ny = Math.max(0, gy - 1); ny <= Math.min(rows - 1, gy + 1); ny++)
                    for (int nx = Math.max(0, gx - 1); nx <= Math.min(columns - 1, gx + 1); nx++) {
                        int neighbor = ny * columns + nx;
                        float w = previousWeight[neighbor];
                        dx += previousX[neighbor] * w;
                        dy += previousY[neighbor] * w;
                        total += w;
                    }
                if (total > 0) { x[i] = dx / total; y[i] = dy / total; weight[i] = total / 9; filled = true; }
            }
            if (!filled) break;
        }
    }

    private void project(Flow flow, float t, int sign, float[] weight) {
        for (int gy = 0; gy < rows; gy++) for (int gx = 0; gx < columns; gx++) {
            int i = gy * columns + gx;
            float confidence = flow.weight[i];
            if (confidence == 0) continue;
            float dx = flow.x[i], dy = flow.y[i];
            float toX = gx + dx * t / STEP, toY = gy + dy * t / STEP;
            int left = (int) Math.floor(toX), top = (int) Math.floor(toY);
            float fx = toX - left, fy = toY - top;
            splat(left, top, dx * sign, dy * sign, confidence * (1 - fx) * (1 - fy), weight);
            splat(left + 1, top, dx * sign, dy * sign, confidence * fx * (1 - fy), weight);
            splat(left, top + 1, dx * sign, dy * sign, confidence * (1 - fx) * fy, weight);
            splat(left + 1, top + 1, dx * sign, dy * sign, confidence * fx * fy, weight);
        }
    }

    private void splat(int px, int py, float dx, float dy, float strength, float[] weight) {
        if (px < 0 || py < 0 || px >= columns || py >= rows) return;
        int i = py * columns + px;
        x[i] += dx * strength;
        y[i] += dy * strength;
        weight[i] += strength;
    }

    private void accumulate(int[] before, int[] after, float t, float time) {
        float first = time * (1 - t), second = time * t;
        rows(height, py -> {
            int row = py / STEP * columns, offset = py * width;
            float fy = (py % STEP) / (float) STEP;
            for (int px = 0; px < width; px++) {
                int grid = row + gridX[px], i = offset + px;
                float fx = fractionX[px];
                float dx = interpolate(x[grid], x[grid + 1], x[grid + columns], x[grid + columns + 1], fx, fy);
                float dy = interpolate(y[grid], y[grid + 1], y[grid + columns], y[grid + columns + 1], fx, fy);
                if (dx == 0 && dy == 0) {
                    add(i, before[i], first);
                    add(i, after[i], second);
                } else {
                    addWarped(i, before, px - t * dx, py - t * dy, first);
                    addWarped(i, after, px + (1 - t) * dx, py + (1 - t) * dy, second);
                }
            }
        });
    }

    private void addWarped(int i, int[] pixels, float px, float py, float strength) {
        float sx = Math.max(0, Math.min(width - 1, px)), sy = Math.max(0, Math.min(height - 1, py));
        int x0 = (int) sx, x1 = Math.min(width - 1, x0 + 1);
        int y0 = (int) sy, y1 = Math.min(height - 1, y0 + 1);
        int a = pixels[y0 * width + x0], b = pixels[y0 * width + x1], c = pixels[y1 * width + x0], d = pixels[y1 * width + x1];
        float fx = sx - x0, fy = sy - y0;
        red[i] += strength * interpolate(LINEAR[a >> 16 & 255], LINEAR[b >> 16 & 255], LINEAR[c >> 16 & 255], LINEAR[d >> 16 & 255], fx, fy);
        green[i] += strength * interpolate(LINEAR[a >> 8 & 255], LINEAR[b >> 8 & 255], LINEAR[c >> 8 & 255], LINEAR[d >> 8 & 255], fx, fy);
        blue[i] += strength * interpolate(LINEAR[a & 255], LINEAR[b & 255], LINEAR[c & 255], LINEAR[d & 255], fx, fy);
    }

    private void add(int i, int rgb, float strength) {
        red[i] += LINEAR[rgb >> 16 & 255] * strength;
        green[i] += LINEAR[rgb >> 8 & 255] * strength;
        blue[i] += LINEAR[rgb & 255] * strength;
    }

    private static int encode(float value) {
        return SRGB[Math.max(0, Math.min(SRGB.length - 1, Math.round(value * (SRGB.length - 1))))];
    }

    private static float interpolate(float a, float b, float c, float d, float x, float y) {
        float top = a + (b - a) * x, bottom = c + (d - c) * x;
        return top + (bottom - top) * y;
    }

    private static final class Level {
        final int width, height;
        final byte[] values;

        Level(int width, int height) {
            this.width = width;
            this.height = height;
            values = new byte[width * height];
        }

        int at(int x, int y) {
            return values[Math.max(0, Math.min(height - 1, y)) * width + Math.max(0, Math.min(width - 1, x))] & 255;
        }
    }

    private static final class Flow {
        final int[] x, y;
        final float[] weight;
        float distance;

        Flow(int count) {
            x = new int[count];
            y = new int[count];
            weight = new float[count];
        }
    }
}