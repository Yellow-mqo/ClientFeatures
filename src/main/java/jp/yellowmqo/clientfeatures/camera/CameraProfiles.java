package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class CameraProfiles {
    public static final int LIMIT = 64;
    public CameraSettings current = new CameraSettings();
    public CameraStorage storage = new CameraStorage();
    public CameraNavigation navigation = new CameraNavigation();
    CameraVideo video = new CameraVideo();
    public CameraPositions positions = new CameraPositions();
    public CameraInfo info = new CameraInfo();
    CameraAppearance appearance = new CameraAppearance();
    /** 初期設定で位置の記録に含める項目(レンズ・画角、被写界深度、ブルーム)です。 */
    public static final int DEFAULT_POSITION_SETTINGS = CameraPositionSettings.DEFAULT_SELECTION;
    int positionSettings = DEFAULT_POSITION_SETTINGS;
    CameraStartup startup = new CameraStartup();
    public final List<Preset> presets = new ArrayList<Preset>();
    public static final class Preset {
        public String name;
        public CameraSettings settings;
        Preset(String name, CameraSettings settings) { this.name = name; this.settings = settings.copy(); }
    }
    public CameraProfiles() { presets.add(new Preset("標準", new CameraSettings())); }
    public int create(String name, CameraSettings settings) {
        if (presets.size() >= LIMIT) throw new IllegalArgumentException("プリセットは最大64件です");
        presets.add(new Preset(uniqueName(name), settings)); return presets.size() - 1;
    }
    public int duplicate(int index) { Preset source = presets.get(index); return create(source.name + "のコピー", source.settings); }
    public void delete(int index) { presets.remove(index); }
    public void apply(int index) { current = presets.get(index).settings.copy(); }
    private String uniqueName(String base) {
        String name = base.trim(); if (name.isEmpty()) name = "新規プリセット";
        if (name.length() > 40) name = name.substring(0, 40);
        String candidate = name; int serial = 2;
        while (containsName(candidate)) { String suffix = " " + serial++; candidate = name.substring(0, Math.min(name.length(), 40 - suffix.length())) + suffix; }
        return candidate;
    }
    private boolean containsName(String name) { for (Preset p : presets) if (p.name.equals(name)) return true; return false; }
    public Properties properties() {
        Properties p = new Properties(); current.write(p, "camera.current."); storage.write(p); navigation.write(p); video.write(p); positions.write(p); info.write(p); appearance.write(p);
        CameraPositionSettings.writeSelection(p, positionSettings);
        p.putAll(startup.properties());
        writePresets(p);
        return p;
    }
    void writePresets(Properties p) {
        p.setProperty("camera.presets.count", "" + presets.size());
        for (int i = 0; i < presets.size(); i++) {
            String key = "camera.preset." + i + "."; Preset preset = presets.get(i);
            p.setProperty(key + "name", preset.name); preset.settings.write(p, key);
        }
    }
    public static CameraProfiles read(Properties p) {
        CameraProfiles result = new CameraProfiles(); result.current = CameraSettings.read(p, "camera.current."); result.storage = CameraStorage.read(p);
        result.navigation = CameraNavigation.read(p); result.video = CameraVideo.read(p); result.positions = CameraPositions.read(p);
        result.info = CameraInfo.read(p); result.appearance = CameraAppearance.read(p); result.positionSettings = CameraPositionSettings.readSelection(p); result.startup = CameraStartup.read(p);
        if (!p.containsKey("camera.presets.count")) return result;
        result.presets.clear(); int count = CameraSettings.number(p, "camera.presets.count", 0, 0, LIMIT);
        for (int i = 0; i < count; i++) {
            String key = "camera.preset." + i + ".";
            result.presets.add(new Preset(p.getProperty(key + "name", "プリセット " + (i + 1)), CameraSettings.read(p, key)));
        }
        return result;
    }
    public void validate() {
        current.validate(); storage.validate(); navigation.validate(); positions.validate(); info.validate(); startup.validate();
        if (presets.size() > LIMIT) throw new IllegalArgumentException("プリセットは最大64件です");
        for (Preset preset : presets) {
            if (preset.name.trim().isEmpty() || preset.name.length() > 40) throw new IllegalArgumentException("プリセット名は1-40文字で指定してください");
            preset.settings.validate();
        }
    }
}
