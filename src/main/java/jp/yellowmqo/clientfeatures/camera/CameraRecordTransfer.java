package jp.yellowmqo.clientfeatures.camera;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

final class CameraRecordTransfer {
    enum Kind {
        POSITIONS("positions", "位置記録", "camera.positions.count", "camera.position.", CameraPositions.LIMIT),
        PRESETS("presets", "撮影プリセット", "camera.presets.count", "camera.preset.", CameraProfiles.LIMIT);

        final String id, label, countKey, entryPrefix;
        final int limit;

        Kind(String id, String label, String countKey, String entryPrefix, int limit) {
            this.id = id; this.label = label; this.countKey = countKey; this.entryPrefix = entryPrefix; this.limit = limit;
        }
    }

    static final int ALL = -1;
    private static final String VERSION = "clientfeatures.camera.transfer.version";
    private static final String TYPE = "clientfeatures.camera.transfer.type";
    private static final long MAX_BYTES = 1024 * 1024;
    final Kind kind;
    private final Properties records;
    final int size;

    private CameraRecordTransfer(Kind kind, Properties records, int size) {
        this.kind = kind; this.records = records; this.size = size;
    }

    static CameraRecordTransfer capture(CameraProfiles draft, Kind kind) {
        Properties values = new Properties();
        if (kind == Kind.POSITIONS) draft.positions.write(values); else draft.writePresets(values);
        return new CameraRecordTransfer(kind, values, Integer.parseInt(values.getProperty(kind.countKey)));
    }

    static CameraRecordTransfer read(Path file, Kind expected) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) throw new IOException("読み込める設定ファイルのサイズは1MBまでです");
        Properties values = new Properties();
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { values.load(reader); }
        if (!"1".equals(values.getProperty(VERSION))) throw new IOException("Cameraの設定ファイル形式に対応していません");
        if (!expected.id.equals(values.getProperty(TYPE))) throw new IOException(expected.label + "のファイルを選んでください");
        int count = CameraSettings.number(values, expected.countKey, 0, 0, expected.limit + 1);
        if (count == 0 || count > expected.limit) throw new IOException("記録の件数が範囲外です");
        CameraRecordTransfer transfer = new CameraRecordTransfer(expected, values, count);
        transfer.decode(ALL);
        return transfer;
    }

    String label(int index) {
        String key = kind.entryPrefix + index + ".";
        String name = records.getProperty(key + "name");
        if (kind == Kind.PRESETS) return name;
        return name + "  (" + records.getProperty(key + "world") + " / DIM " + records.getProperty(key + "dimension") + ")";
    }

    private Properties selection(int index) {
        if (size == 0 || index < ALL || index >= size) throw new IllegalArgumentException("対象の記録がありません");
        Properties result = new Properties();
        result.setProperty(VERSION, "1");
        result.setProperty(TYPE, kind.id);
        result.setProperty(kind.countKey, Integer.toString(index == ALL ? size : 1));
        String prefix = index == ALL ? kind.entryPrefix : kind.entryPrefix + index + ".";
        String destination = index == ALL ? kind.entryPrefix : kind.entryPrefix + "0.";
        for (String key : records.stringPropertyNames()) if (key.startsWith(prefix)) {
            result.setProperty(destination + key.substring(prefix.length()), records.getProperty(key));
        }
        return result;
    }

    private CameraProfiles decode(int index) {
        return decode(selection(index), index == ALL ? size : 1);
    }

    private CameraProfiles decode(Properties values, int count) {
        for (int i = 0; i < count; i++) {
            String prefix = kind.entryPrefix + i + ".";
            String name = values.getProperty(prefix + "name", "");
            if (name.trim().isEmpty() || name.length() > 40) throw new IllegalArgumentException("記録名は1-40文字で指定してください");
            if (kind == Kind.PRESETS && !values.containsKey(prefix + "fov"))
                throw new IllegalArgumentException("撮影プリセットのデータが不足しています");
        }
        CameraProfiles decoded = CameraProfiles.read(values);
        if (kind == Kind.POSITIONS && decoded.positions.entries.size() != count)
            throw new IllegalArgumentException("位置記録の座標・視点・ワールドを確認してください");
        decoded.validate();
        return decoded;
    }

    int write(Path file, int index, boolean replace) throws IOException {
        Properties data = selection(index);
        int count = index == ALL ? size : 1;
        decode(data, count);
        Path target = file.toAbsolutePath();
        Path temporary = Files.createTempFile(target.getParent(), "clientfeatures-camera-", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                data.store(writer, "Client Features Camera");
            }
            if (Files.size(temporary) > MAX_BYTES) throw new IOException("書き出せる設定ファイルのサイズは1MBまでです");
            if (replace) {
                try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
            } else Files.move(temporary, target);
        } finally { Files.deleteIfExists(temporary); }
        return count;
    }

    int appendTo(CameraProfiles draft, int index) {
        CameraProfiles incoming = decode(index);
        int existing = kind == Kind.POSITIONS ? draft.positions.entries.size() : draft.presets.size();
        if (kind == Kind.POSITIONS) {
            incoming.positions.entries.removeIf(entry -> draft.positions.entries.stream().anyMatch(saved -> samePosition(saved, entry)));
        } else incoming.presets.removeIf(preset -> draft.presets.stream().anyMatch(saved -> samePreset(saved, preset)));
        int count = kind == Kind.POSITIONS ? incoming.positions.entries.size() : incoming.presets.size();
        if (existing + count > kind.limit) throw new IllegalArgumentException(kind.label + "は最大" + kind.limit + "件です");
        // すべての項目を検証してから追加し、同名の記録は既存の命名規則で連番を付けます。
        if (kind == Kind.POSITIONS) {
            for (CameraPositions.Position entry : incoming.positions.entries) draft.positions.add(entry);
        } else for (CameraProfiles.Preset preset : incoming.presets) draft.create(preset.name, preset.settings);
        return count;
    }

    private static boolean samePosition(CameraPositions.Position a, CameraPositions.Position b) {
        return a.name.equals(b.name) && a.matches(b.world, b.dimension) && a.x == b.x && a.y == b.y && a.z == b.z
            && a.yaw == b.yaw && a.pitch == b.pitch && a.settings.equals(b.settings);
    }

    private static boolean samePreset(CameraProfiles.Preset a, CameraProfiles.Preset b) {
        if (!a.name.equals(b.name)) return false;
        Properties first = new Properties(), second = new Properties();
        a.settings.write(first, "");
        b.settings.write(second, "");
        return first.equals(second);
    }
}
