package jp.yellowmqo.clientfeatures.gui;

// 設定の基準をウィンドウ中央に保ち、その左の余白へツリーを配置します。
public final class SettingsViewport {
    public static int panelWidth(int width) { return Math.max(0, Math.min(380, width / 2 * 2 - 10)); }
    // 設定欄の左端。狭い画面でも左上のツリー開閉ボタン(8-28 px)と未保存マークの余白を確保します。
    public static final int MIN_PANEL_LEFT = 24;
    // 左端を寄せたときは幅を偶数に保ち、2列の間隔と左右の列幅を揃えます。
    public static int panelLeft(int width) {
        int left = Math.max(MIN_PANEL_LEFT, (width - panelWidth(width)) / 2);
        return left + ((panelRight(width) - left) & 1);
    }
    public static int panelRight(int width) { return (width - panelWidth(width)) / 2 + panelWidth(width); }
    public final int fullWidth, fullHeight, sidebarWidth, contentWidth, contentHeight;
    public final float scale;
    public SettingsViewport(int width, int height) {
        fullWidth = width; fullHeight = height;
        int margin = (width - panelWidth(width)) / 2 - 12;
        sidebarWidth = margin >= 120 ? Math.min(180, margin) : 0;
        contentWidth = width;
        scale = 1;
        contentHeight = Math.max(1, height - 24);
    }
    public int contentX(int x) { return x; }
    public int contentY(int y) { return y; }
    public boolean inSidebar(int x) { return x >= 0 && x < sidebarWidth; }
    public boolean compactNavigation() { return sidebarWidth == 0; }
    public int[] screenBounds(int x, int y, int width, int height) {
        return new int[] {x, y, width, height};
    }
}
