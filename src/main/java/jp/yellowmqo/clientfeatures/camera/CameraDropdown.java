package jp.yellowmqo.clientfeatures.camera;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

// リストはほかの部品の後に描き、開いている間のクリックを先に受け取ります。
final class CameraDropdown extends CameraButton {
    private final Supplier<List<String>> options;
    private final IntSupplier selected;
    private final IntConsumer choose;
    private boolean expanded;
    private String placeholder = "プリセットを選択";
    private int first, popupY, rows;
    CameraDropdown(int id, int x, int y, int width, Supplier<List<String>> options, IntSupplier selected, IntConsumer choose) {
        super(id, x, y, width, 20, ""); this.options = options; this.selected = selected; this.choose = choose;
    }
    boolean contains(int x, int y) { return x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height; }
    void toggle() { expanded = !expanded; first = Math.max(0, selected.getAsInt() - 2); }
    boolean expanded() { return expanded; }
    CameraDropdown placeholder(String label) { placeholder = label; return this; }
    @Override public void drawButton(Minecraft mc, int x, int y) {
        List<String> items = options.get(); int index = selected.getAsInt();
        String label = index >= 0 && index < items.size() ? items.get(index) : placeholder;
        displayString = mc.fontRenderer.trimStringToWidth(label, width - 24) + (expanded ? " ^" : " v");
        super.drawButton(mc, x, y);
    }
    // 「項目名: 値」を中央に描き、開閉の印は右端の小さな三角で示します(開いている間はハイライトカラーの上向き)。
    @Override protected void drawContent(Minecraft mc, int centerX, int y, int color) {
        String label = displayString.substring(0, displayString.length() - 2);
        int value = !enabled ? CameraStyle.TEXT_DISABLED : color == CameraStyle.TEXT_BRIGHT ? CameraStyle.TEXT_BRIGHT : CameraStyle.TEXT_TITLE;
        CameraStyle.labelValue(mc.fontRenderer, label, centerX, y, enabled ? CameraStyle.TEXT_MUTED : CameraStyle.TEXT_DISABLED, value);
        CameraStyle.triangle(xPosition + width - 9, yPosition + height / 2, !expanded,
            !enabled ? CameraStyle.TEXT_DISABLED : expanded ? CameraStyle.ACCENT_TEXT : CameraStyle.TEXT_DIM);
    }
    void popup(int x, int y, int screenHeight) {
        if (!expanded) return;
        List<String> items = options.get(); if (items.isEmpty()) { expanded = false; return; }
        int below = screenHeight - yPosition - height - 4, above = yPosition - 4;
        boolean upward = below < Math.min(5, items.size()) * 18 && above > below;
        rows = Math.min(items.size(), Math.max(1, Math.min(5, (upward ? above : below) / 18)));
        first = Math.max(0, Math.min(first, items.size() - rows)); popupY = upward ? yPosition - rows * 18 : yPosition + height;
        drawRect(xPosition - 1, popupY - 1, xPosition + width + 1, popupY + rows * 18 + 1, vanillaStyle ? 0xFFA0A0A0 : CameraStyle.POPUP_BORDER);
        drawRect(xPosition, popupY, xPosition + width, popupY + rows * 18, vanillaStyle ? 0xFF101010 : CameraStyle.POPUP);
        for (int row = 0; row < rows; row++) {
            int top = popupY + row * 18, index = first + row;
            boolean hover = x >= xPosition && x < xPosition + width && y >= top && y < top + 18;
            String text = Minecraft.getMinecraft().fontRenderer.trimStringToWidth(items.get(index), width - 12);
            if (vanillaStyle) {
                if (hover || selected.getAsInt() == index) drawRect(xPosition, top, xPosition + width, top + 18, hover ? 0xFF606060 : 0xFF383838);
                Minecraft.getMinecraft().fontRenderer.drawStringWithShadow(text, xPosition + 5, top + 5, hover ? 0xFFFFA0 : 0xFFFFFF);
                continue;
            }
            // 選択中の行は左端のハイライトカラーの印と文字色で示し、ホバーした行は面の色を変えます。
            boolean chosen = selected.getAsInt() == index;
            if (hover) drawRect(xPosition, top, xPosition + width, top + 18, CameraStyle.POPUP_HOVER);
            if (chosen) drawRect(xPosition, top + 3, xPosition + 2, top + 15, CameraStyle.ACCENT);
            Minecraft.getMinecraft().fontRenderer.drawString(text, xPosition + 7, top + 5, chosen ? CameraStyle.ACCENT_TEXT : CameraStyle.TEXT);
        }
        if (items.size() > rows) drawRect(xPosition + width - 3, popupY + first * rows * 18 / items.size(), xPosition + width - 1,
            popupY + Math.max(4, (first + rows) * rows * 18 / items.size()), vanillaStyle ? 0xFFB0B0B0 : CameraStyle.TEXT_DIM);
    }
    boolean clickPopup(int x, int y) {
        if (!expanded) return false;
        expanded = false;
        if (x >= xPosition && x < xPosition + width && y >= popupY && y < popupY + rows * 18) {
            int index = first + (y - popupY) / 18;
            if (index < options.get().size()) choose.accept(index);
        }
        return true;
    }
    boolean wheel(int x, int y, int direction) {
        int count = options.get().size(); if (count == 0 || !enabled) return false;
        if (expanded) {
            if (x >= xPosition && x < xPosition + width && (y >= popupY && y < popupY + rows * 18 || contains(x, y)))
                first = Math.max(0, Math.min(count - rows, first - direction));
            return true;
        }
        if (!contains(x, y)) return false;
        choose.accept(Math.max(0, Math.min(count - 1, selected.getAsInt() - direction))); return true;
    }
}
