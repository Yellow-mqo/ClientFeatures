package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import net.minecraft.client.gui.GuiScreen;

// 新しい機能はこの契約を実装して一覧に登録します。
public interface Feature {
    String title();
    default String description() { return ""; }
    boolean enabled();
    void setEnabled(boolean enabled) throws IOException;
    // 詳細設定の項目がある機能だけが画面を提供します。
    default boolean hasSettings() { return false; }
    default GuiScreen settings(GuiScreen parent) { return null; }
}
