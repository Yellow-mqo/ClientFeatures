package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/** 1つの線路(コアのTileEntity)の記録です。分岐は経路ごとに折れ線を持ちます。変更しない値として扱います。 */
final class RailLine {
    static final double TOLERANCE = 0.15;
    final int x, y, z;
    /** 主のモデルに続けて、重ねて設置したモデルを並べます。 */
    final String[] models;
    /** コアの座標からの相対位置を、x・高さ・zの順に並べた折れ線です。 */
    final float[][] paths;
    final float length;
    final double minX, minZ, maxX, maxZ, height;

    RailLine(int x, int y, int z, String[] models, float[][] paths) {
        this.x = x; this.y = y; this.z = z; this.models = models; this.paths = paths;
        double left = Double.MAX_VALUE, top = Double.MAX_VALUE, right = -Double.MAX_VALUE, bottom = -Double.MAX_VALUE, sum = 0, total = 0;
        int count = 0;
        for (float[] path : paths) {
            for (int i = 0; i < path.length; i += 3) {
                left = Math.min(left, path[i]); right = Math.max(right, path[i]);
                top = Math.min(top, path[i + 2]); bottom = Math.max(bottom, path[i + 2]);
                sum += path[i + 1]; count++;
                if (i > 0) total += Math.hypot(path[i] - path[i - 3], path[i + 2] - path[i - 1]);
            }
        }
        minX = x + left; maxX = x + right; minZ = z + top; maxZ = z + bottom;
        height = count == 0 ? y : y + sum / count;
        length = (float) total;
    }

    /** 向きの変化が小さい途中の点を省きます。x・高さ・zの3次元で、省いた点との差をTOLERANCE以内に収めます。 */
    static float[] simplify(float[] points) {
        int count = points.length / 3;
        if (count < 3) return points;
        boolean[] keep = new boolean[count];
        keep[0] = keep[count - 1] = true;
        int[] stack = new int[count * 2];
        int size = 0;
        stack[size++] = 0; stack[size++] = count - 1;
        while (size > 0) {
            int last = stack[--size], first = stack[--size], far = -1;
            double limit = TOLERANCE;
            for (int i = first + 1; i < last; i++) {
                double distance = distance(points, i, first, last);
                if (distance > limit) { limit = distance; far = i; }
            }
            if (far < 0) continue;
            keep[far] = true;
            stack[size++] = first; stack[size++] = far;
            stack[size++] = far; stack[size++] = last;
        }
        float[] result = new float[points.length];
        int used = 0;
        for (int i = 0; i < count; i++) if (keep[i]) {
            System.arraycopy(points, i * 3, result, used, 3);
            used += 3;
        }
        return Arrays.copyOf(result, used);
    }
    private static double distance(float[] p, int point, int first, int last) {
        double ax = p[first * 3], ay = p[first * 3 + 1], az = p[first * 3 + 2];
        double dx = p[last * 3] - ax, dy = p[last * 3 + 1] - ay, dz = p[last * 3 + 2] - az;
        double px = p[point * 3] - ax, py = p[point * 3 + 1] - ay, pz = p[point * 3 + 2] - az;
        double square = dx * dx + dy * dy + dz * dz;
        double t = square == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy + pz * dz) / square));
        px -= t * dx; py -= t * dy; pz -= t * dz;
        return Math.sqrt(px * px + py * py + pz * pz);
    }

    /** 上から見た、線路までの最短距離です。 */
    double distanceTo(double worldX, double worldZ) {
        double best = Double.MAX_VALUE, px = worldX - x, pz = worldZ - z;
        for (float[] path : paths) for (int i = 3; i < path.length; i += 3) {
            double ax = path[i - 3], az = path[i - 1], dx = path[i] - ax, dz = path[i + 2] - az, square = dx * dx + dz * dz;
            double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / square));
            best = Math.min(best, RouteLayout.length(px - ax - t * dx, pz - az - t * dz));
        }
        return best;
    }

    void write(DataOutput output) throws IOException {
        output.writeInt(x); output.writeInt(y); output.writeInt(z);
        output.writeShort(models.length);
        for (String model : models) output.writeUTF(model);
        output.writeShort(paths.length);
        for (float[] path : paths) {
            output.writeInt(path.length);
            for (float value : path) output.writeFloat(value);
        }
    }
    static RailLine read(DataInput input) throws IOException {
        int x = input.readInt(), y = input.readInt(), z = input.readInt();
        String[] models = new String[input.readUnsignedShort()];
        for (int i = 0; i < models.length; i++) models[i] = input.readUTF();
        float[][] paths = new float[input.readUnsignedShort()][];
        for (int i = 0; i < paths.length; i++) {
            int size = input.readInt();
            if (size < 0 || size > 1 << 16 || size % 3 != 0) throw new IOException("Invalid rail path length: " + size);
            paths[i] = new float[size];
            for (int j = 0; j < size; j++) paths[i][j] = input.readFloat();
        }
        return new RailLine(x, y, z, models, paths);
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof RailLine)) return false;
        RailLine line = (RailLine) other;
        return x == line.x && y == line.y && z == line.z && Arrays.equals(models, line.models) && Arrays.deepEquals(paths, line.paths);
    }
    @Override public int hashCode() { return (x * 31 + y) * 31 + z; }
}
