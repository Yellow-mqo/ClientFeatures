package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;

public enum PlayerVisibility {
    HIDDEN("非表示", false, false),
    SELF_ONLY("自分のみ表示", true, false),
    OTHERS_ONLY("自分以外のみ表示", false, true),
    ALL("表示", true, true);

    final String label;
    private final boolean self, others;

    PlayerVisibility(String label, boolean self, boolean others) {
        this.label = label;
        this.self = self;
        this.others = others;
    }

    boolean shows(boolean isSelf) {
        return isSelf ? self : others;
    }

    static PlayerVisibility read(Properties properties, String key) {
        String value = properties.getProperty(key + "playerVisibility");
        if (value != null) {
            try { return valueOf(value); }
            catch (IllegalArgumentException ignored) { }
        }
        // 旧設定では他のプレイヤーは常に表示していました。
        return Boolean.parseBoolean(properties.getProperty(key + "showPlayer")) ? ALL : OTHERS_ONLY;
    }
}
