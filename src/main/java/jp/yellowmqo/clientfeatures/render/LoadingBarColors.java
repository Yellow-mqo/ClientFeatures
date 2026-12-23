package jp.yellowmqo.clientfeatures.render;

import cpw.mods.fml.common.ProgressManager;
import jp.yellowmqo.clientfeatures.core.Theme;

public final class LoadingBarColors {
    private LoadingBarColors() {}

    public static int forge(int original, Object bar) {
        if (!Theme.snapshot().enabled) return original;
        java.util.Iterator<ProgressManager.ProgressBar> bars = ProgressManager.barIterator();
        if (bars.hasNext() && bars.next() == bar) return Theme.snapshot().color(4);
        if (!bars.hasNext()) return Theme.lowerBarColor();
        ProgressManager.ProgressBar last = bars.next();
        // Forgeは最初と末尾の2本を描くため、3本以上あるときの末尾が画面上の3段目になります。
        if (!bars.hasNext()) return Theme.lowerBarColor();
        while (bars.hasNext()) last = bars.next();
        return last == bar ? Theme.thirdBarColor() : Theme.lowerBarColor();
    }
}
