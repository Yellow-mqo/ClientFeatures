package jp.yellowmqo.clientfeatures.xaerorails;

import net.minecraft.client.gui.GuiScreen;

/** JourneyMapがない環境でも読める、JourneyMapとのつなぎ目です。JourneyMapの公式APIの型は、JourneyPluginとJourneyViewだけが使います。 */
final class JourneyLink {
    private static boolean ready;
    private JourneyLink() { }
    /** JourneyMapがこちらのプラグインを読み込んだときに呼びます。 */
    static void connect() { ready = true; }
    static boolean ready() { return ready; }
    static boolean isMap(GuiScreen screen) { return JourneyView.isMap(screen); }
    static MapView view(GuiScreen screen) { return JourneyView.of(screen); }
}
