package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;

// 設定と利用者の画像をMOD専用フォルダーにまとめます。
public final class ConfigLayout {
    private ConfigLayout() {}

    public static File directory(File config) { return new File(config, "clientfeatures"); }
    public static File features(File config) { return new File(directory(config), "features.properties"); }

    public static File prepare(File config) throws IOException {
        File destination = features(config);
        for (String folder : new String[] {"backgrounds", "panoramas", "cache"}) {
            StartupAssets.migrate(new File(directory(config), folder).toPath(),
                new File(directory(config), "titlecanvas/" + (folder.equals("cache") ? "skins" : folder)).toPath());
        }
        UnifiedConfig.initialize(destination);
        for (File legacy : new File[] {new File(directory(config), "clientfeatures.properties"), new File(config, "clientfeatures.properties")}) {
            if (!legacy.isFile()) continue;
            Properties old = new Properties();
            try (Reader reader = Files.newBufferedReader(legacy.toPath(), StandardCharsets.UTF_8)) { old.load(reader); }
            old = UnifiedConfig.normalize(old);
            java.util.Set<String> sections = new java.util.TreeSet<String>();
            for (String key : old.stringPropertyNames()) if (key.indexOf('.') > 0) {
                String section = key.substring(0, key.indexOf('.'));
                if (key.startsWith("titlecanvas.skin.")) section = "titlecanvas.skin";
                else if (key.startsWith("titlecanvas.background.")) section = "titlecanvas.background";
                sections.add(section);
            }
            for (String section : sections) {
                if (UnifiedConfig.hasSection(section)) continue;
                Properties imported = new Properties();
                for (String key : old.stringPropertyNames()) if (key.startsWith(section + ".")) imported.setProperty(key, old.getProperty(key));
                UnifiedConfig.update(section, imported);
            }
        }
        return destination;
    }
}
