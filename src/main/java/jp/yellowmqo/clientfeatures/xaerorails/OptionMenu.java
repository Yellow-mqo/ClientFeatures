package jp.yellowmqo.clientfeatures.xaerorails;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;

/** ボタンの下に開く、1つを選ぶ一覧です。 */
final class OptionMenu {
    static final int ROW = 14;
    final int x, y, width, chosen;
    final String[] options;
    OptionMenu(int x, int y, int width, int chosen, String... options) { this.x = x; this.y = y; this.width = width; this.chosen = chosen; this.options = options; }

    /** カーソルの下にある項目です。なければ-1です。 */
    int at(int mouseX, int mouseY) {
        int row = mouseY - y;
        return mouseX >= x && mouseX < x + width && row >= 0 && row < options.length * ROW ? row / ROW : -1;
    }
    void draw(FontRenderer font, int mouseX, int mouseY) {
        int over = at(mouseX, mouseY);
        Gui.drawRect(x, y, x + width, y + options.length * ROW + 1, 0xFF000000);
        for (int i = 0; i < options.length; i++) {
            Gui.drawRect(x + 1, y + i * ROW, x + width - 1, y + (i + 1) * ROW, i == over ? 0xFF5A6A8C : i == chosen ? 0xFF404858 : 0xFF2A2C32);
            font.drawStringWithShadow(options[i], x + 6, y + i * ROW + 3, 0xFFFFFF);
        }
    }
}
