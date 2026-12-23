package jp.yellowmqo.clientfeatures;

import java.io.File;
import java.util.Map;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

public final class LegacySettings {
    private LegacySettings() {}
    public static void importForge(String section, File legacy, boolean includeCategory) {
        if (UnifiedConfig.hasSection(section) || !legacy.isFile()) return;
        Configuration configuration = new Configuration(legacy);
        configuration.load();
        Properties imported = new Properties();
        for (String category : configuration.getCategoryNames()) {
            for (Map.Entry<String, Property> entry : configuration.getCategory(category).getValues().entrySet()) {
                imported.setProperty(section + "." + (includeCategory ? category + "." : "") + entry.getKey(), entry.getValue().getString());
            }
        }
        UnifiedConfig.save(section, imported);
    }
}
