package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import jp.yellowmqo.clientfeatures.camera.CameraRecordTransfer.Kind;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CameraRecordTransferTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void presetsCanBeExportedAndImportedIndividuallyOrTogether() throws IOException {
        CameraProfiles source = new CameraProfiles();
        CameraSettings settings = new CameraSettings();
        settings.bloomRange = 900;
        settings.fov = 91.5;
        source.create("夜景の撮影", settings);
        settings.fov = 11;
        source.create("遠景", settings);
        CameraRecordTransfer snapshot = CameraRecordTransfer.capture(source, Kind.PRESETS);
        Path single = output("preset.properties"), all = output("presets.properties");
        assertEquals(1, snapshot.write(single, 2, false));
        assertEquals(3, snapshot.write(all, CameraRecordTransfer.ALL, false));

        CameraRecordTransfer imported = CameraRecordTransfer.read(single, Kind.PRESETS);
        assertEquals(1, imported.size);
        assertEquals("遠景", imported.label(0));
        CameraProfiles destination = new CameraProfiles();
        assertEquals(1, imported.appendTo(destination, CameraRecordTransfer.ALL));
        assertEquals(11, destination.presets.get(1).settings.fov, 0);

        imported = CameraRecordTransfer.read(all, Kind.PRESETS);
        assertEquals(1, imported.appendTo(destination, 1));
        assertEquals("夜景の撮影", destination.presets.get(2).name);
        assertEquals(91.5, destination.presets.get(2).settings.fov, 0);
        assertEquals(900, destination.presets.get(2).settings.bloomRange);
        assertEquals(0, imported.appendTo(destination, CameraRecordTransfer.ALL));
        assertEquals(3, destination.presets.size());
    }

    @Test public void positionsKeepWorldsDimensionsOrientationAndIncludedSettings() throws IOException {
        CameraProfiles source = new CameraProfiles();
        CameraPositions.Position first = position("ホーム", "local:検証ワールド", -1);
        source.positionSettings = CameraPositionSettings.EXPOSURE.flag();
        source.current.exposure = 65;
        first.settings.putAll(CameraPositionSettings.capture(source));
        source.positions.add(first);
        source.positions.add(position("折返し", "server:test", 2));
        CameraRecordTransfer snapshot = CameraRecordTransfer.capture(source, Kind.POSITIONS);
        Path single = output("position.properties"), all = output("positions.properties");
        snapshot.write(single, 1, false);
        snapshot.write(all, CameraRecordTransfer.ALL, false);
        CameraProfiles destination = new CameraProfiles();
        assertEquals(1, CameraRecordTransfer.read(single, Kind.POSITIONS).appendTo(destination, 0));
        assertEquals("server:test", destination.positions.entries.get(0).world);
        assertEquals(1, CameraRecordTransfer.read(all, Kind.POSITIONS).appendTo(destination, CameraRecordTransfer.ALL));
        CameraPositions.Position restored = destination.positions.entries.get(1);
        assertEquals(first.name, restored.name);
        assertEquals(first.world, restored.world);
        assertEquals(-1, restored.dimension);
        assertEquals(first.x, restored.x, 0);
        assertEquals(first.yaw, restored.yaw, 0);
        assertEquals(first.pitch, restored.pitch, 0);
        CameraPositionSettings.restore(destination, restored.settings);
        assertEquals(65, destination.current.exposure);
        restored.x++;
        assertEquals(1, CameraRecordTransfer.read(all, Kind.POSITIONS).appendTo(destination, 0));
        assertEquals("ホーム 2", destination.positions.entries.get(2).name);
    }

    @Test public void transferTypeCapacityAndOverwriteAreCheckedBeforeRecordsOrFilesChange() throws IOException {
        CameraProfiles source = new CameraProfiles();
        source.positions.add(position("1", "local:test", 0));
        source.positions.add(position("2", "local:test", 0));
        CameraRecordTransfer snapshot = CameraRecordTransfer.capture(source, Kind.POSITIONS);
        Path file = output("camera.properties");
        snapshot.write(file, CameraRecordTransfer.ALL, false);
        byte[] original = Files.readAllBytes(file);
        try { CameraRecordTransfer.read(file, Kind.PRESETS); fail(); } catch (IOException expected) { }
        try { snapshot.write(file, 0, false); fail(); } catch (FileAlreadyExistsException expected) { }
        assertArrayEquals(original, Files.readAllBytes(file));

        CameraProfiles destination = new CameraProfiles();
        for (int i = 0; i < CameraPositions.LIMIT - 1; i++) destination.positions.add(position("既存 " + i, "local:test", 0));
        try { snapshot.appendTo(destination, CameraRecordTransfer.ALL); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(CameraPositions.LIMIT - 1, destination.positions.entries.size());

        String broken = new String(original, StandardCharsets.UTF_8).replace("camera.position.0.x=12.0", "camera.position.0.x=NaN");
        Files.write(file, broken.getBytes(StandardCharsets.UTF_8));
        try { CameraRecordTransfer.read(file, Kind.POSITIONS); fail(); } catch (IllegalArgumentException expected) { }
        snapshot.write(file, 1, true);
        assertEquals(1, CameraRecordTransfer.read(file, Kind.POSITIONS).size);
    }

    private Path output(String name) { return folder.getRoot().toPath().resolve(name); }

    private static CameraPositions.Position position(String name, String world, int dimension) {
        return new CameraPositions.Position(name, world, dimension, 12, 64, -5, 122, -19);
    }
}
