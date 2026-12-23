package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;

// 記録した項目だけを上書きし、古い位置記録もそのまま読み込めるようにします。
enum CameraPositionSettings {
    LENS("レンズ・画角", "fov", "focalLengthMode"),
    EXPOSURE("露出", "exposure"),
    COMPOSITION("構図・画像の大きさ", "aspect", "scale", "sized", "size", "flipped", "barMode", "grid"),
    PLAYERS("プレイヤー表示", "playerVisibility"),
    FOCUS("被写界深度", "depthOfField", "focusDistance", "blurStrength"),
    SHUTTER("モーションブラー", "shutter", "shutterSpeed"),
    BLOOM("ブルーム", "bloom", "bloomStrength", "bloomRange"),
    BURST("連写・インターバル", "burst", "burstRate", "interval", "intervalSeconds", "intervalTimer", "intervalStop", "intervalStopUnit"),
    NAVIGATION("移動・追従", "camera.navigation.movement", "camera.navigation.look", "camera.navigation.followPlayer", "camera.navigation.followView");

    private static final String CAPTURE = "camera.positionSettings.";
    private static final String CURRENT = "camera.current.";
    final String label;
    private final String[] keys;

    CameraPositionSettings(String label, String... keys) {
        this.label = label;
        this.keys = keys;
        for (int i = 0; i < keys.length; i++) if (!keys[i].startsWith("camera.")) keys[i] = CURRENT + keys[i];
    }

    int flag() { return 1 << ordinal(); }
    // 初期設定で位置の記録に含める項目です。
    static final int DEFAULT_SELECTION = LENS.flag() | FOCUS.flag() | BLOOM.flag();

    static void writeSelection(Properties target, int groups) {
        for (CameraPositionSettings group : values()) target.setProperty(CAPTURE + group.name(), "" + ((groups & group.flag()) != 0));
    }

    static int readSelection(Properties source) {
        int groups = 0;
        for (CameraPositionSettings group : values()) {
            String fallback = Boolean.toString((DEFAULT_SELECTION & group.flag()) != 0);
            if (Boolean.parseBoolean(source.getProperty(CAPTURE + group.name(), fallback))) groups |= group.flag();
        }
        return groups;
    }

    static Properties capture(CameraProfiles profiles) {
        Properties current = new Properties(), result = new Properties();
        profiles.current.write(current, CURRENT);
        profiles.navigation.write(current);
        for (CameraPositionSettings group : values()) if ((profiles.positionSettings & group.flag()) != 0) {
            for (String key : group.keys) result.setProperty(key, current.getProperty(key));
        }
        return result;
    }

    static void writeSnapshot(Properties target, String prefix, Properties snapshot) {
        for (CameraPositionSettings group : values()) for (String key : group.keys) {
            String value = snapshot.getProperty(key);
            if (value != null) target.setProperty(prefix + key, value);
        }
    }

    static Properties readSnapshot(Properties source, String prefix) {
        Properties result = new Properties();
        for (CameraPositionSettings group : values()) for (String key : group.keys) {
            String value = source.getProperty(prefix + key);
            if (value != null) result.setProperty(key, value);
        }
        return result;
    }

    static void restore(CameraProfiles profiles, Properties snapshot) {
        if (snapshot.isEmpty()) return;
        Properties current = new Properties();
        profiles.current.write(current, CURRENT);
        profiles.navigation.write(current);
        current.putAll(snapshot);
        // サイズ指定のない以前の記録は、記録した倍率で復元します。
        if (snapshot.containsKey(CURRENT + "scale") && !snapshot.containsKey(CURRENT + "sized")) current.setProperty(CURRENT + "sized", "false");
        profiles.current = CameraSettings.read(current, CURRENT);
        profiles.navigation = CameraNavigation.read(current);
    }
}
