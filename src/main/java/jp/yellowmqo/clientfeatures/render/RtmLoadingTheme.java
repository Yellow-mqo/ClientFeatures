package jp.yellowmqo.clientfeatures.render;

import java.awt.*;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.*;
import javax.swing.border.LineBorder;
import javax.swing.plaf.basic.BasicProgressBarUI;
import jp.yellowmqo.clientfeatures.core.Theme;

// RTM本体への依存を持たず、専用ウィンドウ内のSwing部品だけを変更します。
public final class RtmLoadingTheme {
    private RtmLoadingTheme() {}

    public static void setVisible(final JFrame frame, final boolean visible) {
        if (visible && Theme.snapshot().enabled && Theme.rtmLoading()) {
            Runnable update = () -> {
                try { apply(frame.getContentPane(), Theme.snapshot()); }
                catch (RuntimeException exception) {
                    Logger.getLogger("ClientFeatures").log(Level.WARNING, "RTMの登録画面の配色を変更できません", exception);
                }
            };
            if (SwingUtilities.isEventDispatchThread()) update.run();
            else {
                try { SwingUtilities.invokeAndWait(update); }
                catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                catch (java.lang.reflect.InvocationTargetException exception) {
                    Logger.getLogger("ClientFeatures").log(Level.WARNING, "RTMの登録画面の配色を変更できません", exception.getCause());
                }
            }
        }
        frame.setVisible(visible);
    }

    public static void apply(Component component, final Theme.Snapshot colors) {
        apply(component, colors, Theme.rtmBarColors(), new int[] {0});
    }
    private static void apply(Component component, final Theme.Snapshot colors, int[] fills, int[] index) {
        component.setBackground(new Color(colors.color(0)));
        component.setForeground(new Color(colors.color(1)));
        if (component instanceof JProgressBar) {
            JProgressBar bar = (JProgressBar) component;
            // OSのテーマによる色の上書きを避け、文字色を塗り部分の内外で揃えます。
            bar.setUI(new BasicProgressBarUI() {
                // OSのテーマが分割表示を指定していても、塗り部分を連続させます。
                @Override protected int getCellSpacing() { return 0; }
                @Override protected Color getSelectionBackground() { return new Color(colors.color(1)); }
                @Override protected Color getSelectionForeground() { return new Color(colors.color(1)); }
            });
            bar.setBackground(new Color(colors.color(2)));
            bar.setForeground(new Color(fills[Math.min(index[0]++, 1)]));
            bar.setBorder(new LineBorder(new Color(colors.color(3))));
            bar.setBorderPainted(true);
        } else if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) apply(child, colors, fills, index);
        }
    }
}
