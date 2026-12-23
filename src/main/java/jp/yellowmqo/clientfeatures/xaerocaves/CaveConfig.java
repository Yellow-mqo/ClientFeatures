package jp.yellowmqo.clientfeatures.xaerocaves;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

final class CaveConfig {
    static final int AUTO = -1;
    static final int OFF = 0;
    static final int LAYERED = 1;
    static final int FULL = 2;

    boolean enabled = true;
    boolean legible;
    int auto = -1;
    int depth = 30;
    int toggleMillis = 1000;
    int defaultMode = LAYERED;
    int topY = AUTO;
    private final Properties modes = new Properties();
    private final Path path;

    CaveConfig(Path path) {
        this.path = path;
        if (!Files.isRegularFile(path)) return;
        try (InputStream input = Files.newInputStream(path)) {
            modes.load(input);
        } catch (IOException | IllegalArgumentException e) {
            MapHooks.LOG.warn("Could not read cave settings", e);
        }
        enabled = Boolean.parseBoolean(modes.getProperty("fullScreenCaveMode", "true"));
        legible = Boolean.parseBoolean(modes.getProperty("legibleCaveMaps", "false"));
        auto = number("autoCaveMode", -1, -1, 3);
        depth = number("caveModeDepth", 30, 1, 64);
        toggleMillis = number("caveModeToggleMillis", 1000, 0, 10000);
        defaultMode = number("defaultCaveModeType", LAYERED, OFF, FULL);
        topY = number("topY", AUTO, AUTO, 255);
    }

    int mode(String dimension, boolean hasCeiling) {
        return number("dimension." + dimension, hasCeiling ? FULL : defaultMode, OFF, FULL);
    }

    void setMode(String dimension, int mode) {
        modes.setProperty("dimension." + dimension, Integer.toString(mode));
    }

    private int number(String name, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(modes.getProperty(name))));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    void save() {
        modes.setProperty("fullScreenCaveMode", Boolean.toString(enabled));
        modes.setProperty("legibleCaveMaps", Boolean.toString(legible));
        modes.setProperty("autoCaveMode", Integer.toString(auto));
        modes.setProperty("caveModeDepth", Integer.toString(depth));
        modes.setProperty("caveModeToggleMillis", Integer.toString(toggleMillis));
        modes.setProperty("defaultCaveModeType", Integer.toString(defaultMode));
        modes.setProperty("topY", Integer.toString(topY));
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream output = Files.newOutputStream(temp)) {
                modes.store(output, "Xaero Cave Layers");
            }
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            MapHooks.LOG.warn("Could not save cave settings", e);
        }
    }
}
