package jp.yellowmqo.clientfeatures.framescope.gui;

import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.config.OverlayPosition;

final class FrameScopeSettings {

    OverlayPosition position;
    int offsetX;
    int offsetY;
    int windowSeconds;
    int warmupSeconds;
    int instantaneousUpdateIntervalMillis;
    int updateIntervalMillis;
    int textColor;
    boolean textShadow;
    boolean showBackground;
    int backgroundColor;
    int scale = 100, freeX = -1, freeY = -1;

    static FrameScopeSettings current() {
        FrameScopeSettings settings = new FrameScopeSettings();
        settings.position = FrameScopeConfig.position;
        settings.offsetX = FrameScopeConfig.offsetX;
        settings.offsetY = FrameScopeConfig.offsetY;
        settings.windowSeconds = FrameScopeConfig.windowSeconds;
        settings.warmupSeconds = FrameScopeConfig.warmupSeconds;
        settings.instantaneousUpdateIntervalMillis = FrameScopeConfig.instantaneousUpdateIntervalMillis;
        settings.updateIntervalMillis = FrameScopeConfig.updateIntervalMillis;
        settings.textColor = FrameScopeConfig.textColor;
        settings.textShadow = FrameScopeConfig.textShadow;
        settings.showBackground = FrameScopeConfig.showBackground;
        settings.backgroundColor = FrameScopeConfig.backgroundColor;
        settings.scale = FrameScopeConfig.scale;
        settings.freeX = FrameScopeConfig.freeX;
        settings.freeY = FrameScopeConfig.freeY;
        return settings;
    }

    static FrameScopeSettings defaults() {
        FrameScopeSettings settings = new FrameScopeSettings();
        settings.position = OverlayPosition.TOP_LEFT;
        settings.offsetX = 4;
        settings.offsetY = 4;
        settings.windowSeconds = 60;
        settings.warmupSeconds = 3;
        settings.instantaneousUpdateIntervalMillis = 100;
        settings.updateIntervalMillis = 250;
        settings.textColor = 0xFFFFFF;
        settings.textShadow = true;
        settings.showBackground = FrameScopeConfig.DEFAULT_SHOW_BACKGROUND;
        settings.backgroundColor = FrameScopeConfig.DEFAULT_BACKGROUND_COLOR;
        return settings;
    }

    FrameScopeSettings copy() {
        FrameScopeSettings copy = new FrameScopeSettings();
        copy.position = position;
        copy.offsetX = offsetX;
        copy.offsetY = offsetY;
        copy.windowSeconds = windowSeconds;
        copy.warmupSeconds = warmupSeconds;
        copy.instantaneousUpdateIntervalMillis = instantaneousUpdateIntervalMillis;
        copy.updateIntervalMillis = updateIntervalMillis;
        copy.textColor = textColor;
        copy.textShadow = textShadow;
        copy.showBackground = showBackground;
        copy.backgroundColor = backgroundColor;
        copy.scale = scale;
        copy.freeX = freeX;
        copy.freeY = freeY;
        return copy;
    }

    void apply() {
        FrameScopeConfig.position = position;
        FrameScopeConfig.offsetX = offsetX;
        FrameScopeConfig.offsetY = offsetY;
        FrameScopeConfig.windowSeconds = windowSeconds;
        FrameScopeConfig.warmupSeconds = warmupSeconds;
        FrameScopeConfig.instantaneousUpdateIntervalMillis = instantaneousUpdateIntervalMillis;
        FrameScopeConfig.updateIntervalMillis = updateIntervalMillis;
        FrameScopeConfig.textColor = textColor;
        FrameScopeConfig.textShadow = textShadow;
        FrameScopeConfig.showBackground = showBackground;
        FrameScopeConfig.backgroundColor = backgroundColor;
        FrameScopeConfig.scale = scale;
        FrameScopeConfig.freeX = freeX;
        FrameScopeConfig.freeY = freeY;
        FrameScopeConfig.save();
    }

    boolean sameAs(FrameScopeSettings other) {
        return position == other.position
            && offsetX == other.offsetX
            && offsetY == other.offsetY
            && windowSeconds == other.windowSeconds
            && warmupSeconds == other.warmupSeconds
            && instantaneousUpdateIntervalMillis == other.instantaneousUpdateIntervalMillis
            && updateIntervalMillis == other.updateIntervalMillis
            && textColor == other.textColor
            && textShadow == other.textShadow
            && showBackground == other.showBackground
            && backgroundColor == other.backgroundColor
            && scale == other.scale && freeX == other.freeX && freeY == other.freeY;
    }
}

