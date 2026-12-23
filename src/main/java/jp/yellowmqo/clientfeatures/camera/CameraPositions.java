package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

// 記録した視点はワールドとディメンションを照合し、撮影効果とは別に読み込みます。
public final class CameraPositions {
    public static final int LIMIT = 128;
    public final List<Position> entries = new ArrayList<Position>();
    public static final class Position {
        public String name, world;
        public int dimension;
        public double x, y, z, yaw, pitch;
        final Properties settings = new Properties();
        public Position(String name, String world, int dimension, double x, double y, double z, double yaw, double pitch) {
            this.name = name; this.world = world; this.dimension = dimension; this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.pitch = pitch;
        }
        public boolean matches(String world, int dimension) { return this.world.equals(world) && this.dimension == dimension; }
        public void validate() {
            if (name == null || name.trim().isEmpty() || name.length() > 40 || world == null || world.isEmpty()
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(yaw) || !Double.isFinite(pitch)
                || Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000 || Math.abs(y) > 1_000_000 || Math.abs(yaw) > 1_000_000_000 || Math.abs(pitch) > 90)
                throw new IllegalArgumentException("記録する位置・視点の値が不正です");
        }
    }
    public int add(Position position) {
        if (entries.size() >= LIMIT) throw new IllegalArgumentException("位置・視点の記録は最大128件です");
        position.validate(); String stem = position.name.length() > 32 ? position.name.substring(0, 32) : position.name; int serial = 2;
        while (contains(position)) position.name = stem + " " + serial++;
        entries.add(position); return entries.size() - 1;
    }
    private boolean contains(Position position) { for (Position value : entries) if (value.matches(position.world, position.dimension) && value.name.equals(position.name)) return true; return false; }
    public List<Integer> matching(String world, int dimension) {
        List<Integer> result = new ArrayList<Integer>(); for (int i = 0; i < entries.size(); i++) if (entries.get(i).matches(world, dimension)) result.add(i); return result;
    }
    public void write(Properties p) {
        p.setProperty("camera.positions.count", "" + entries.size());
        for (int i = 0; i < entries.size(); i++) {
            Position value = entries.get(i); String key = "camera.position." + i + ".";
            p.setProperty(key + "name", value.name); p.setProperty(key + "world", value.world); p.setProperty(key + "dimension", "" + value.dimension);
            p.setProperty(key + "x", "" + value.x); p.setProperty(key + "y", "" + value.y); p.setProperty(key + "z", "" + value.z);
            p.setProperty(key + "yaw", "" + value.yaw); p.setProperty(key + "pitch", "" + value.pitch);
            CameraPositionSettings.writeSnapshot(p, key + "settings.", value.settings);
        }
    }
    public static CameraPositions read(Properties p) {
        CameraPositions result = new CameraPositions(); int count = CameraSettings.number(p, "camera.positions.count", 0, 0, LIMIT);
        for (int i = 0; i < count; i++) {
            String key = "camera.position." + i + ".";
            try {
                Position value = new Position(p.getProperty(key + "name", "位置 " + (i + 1)), p.getProperty(key + "world", ""), Integer.parseInt(p.getProperty(key + "dimension")),
                    Double.parseDouble(p.getProperty(key + "x")), Double.parseDouble(p.getProperty(key + "y")), Double.parseDouble(p.getProperty(key + "z")),
                    Double.parseDouble(p.getProperty(key + "yaw")), Double.parseDouble(p.getProperty(key + "pitch")));
                value.settings.putAll(CameraPositionSettings.readSnapshot(p, key + "settings."));
                value.validate(); result.entries.add(value);
            } catch (RuntimeException ignored) { }
        }
        return result;
    }
    public void validate() { if (entries.size() > LIMIT) throw new IllegalArgumentException("位置・視点の記録は最大128件です"); for (Position value : entries) value.validate(); }
}
