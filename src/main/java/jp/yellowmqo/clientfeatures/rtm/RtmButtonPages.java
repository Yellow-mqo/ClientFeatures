package jp.yellowmqo.clientfeatures.rtm;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

/** RTMの機能タブのカスタムボタンを、5段3列ずつのページに分けます。 */
public final class RtmButtonPages {
    static final int FIRST_ID = 2000, LAST_ID = 2999;
    static final int COLUMNS = 3, ROWS = 5, PER_PAGE = COLUMNS * ROWS;
    static final int PITCH_X = 57, PITCH_Y = 24, BUTTON_WIDTH = 54;
    static final int ARROW_WIDTH = 20, ARROW_HEIGHT = 12, ARROW_GAP = 2;
    static final int PREVIOUS_ID = 1990, NEXT_ID = 1991, LABEL_ID = 1992;
    // 再初期化(ウィンドウサイズの変更や選択リストからの復帰)でも、同じ画面ではページを保ちます。
    private static final Map<GuiScreen, int[]> PAGES = new WeakHashMap<GuiScreen, int[]>();

    private RtmButtonPages() {}

    static boolean active() { return RtmToolsSettings.enabled && RtmToolsSettings.customButtonPages; }

    /** 16個以上でページを分けます。15個以下は1ページです。 */
    static int pageCount(int buttons) { return buttons > PER_PAGE ? (buttons + PER_PAGE - 1) / PER_PAGE : 1; }

    static int clampPage(int page, int pages) { return Math.max(0, Math.min(page, pages - 1)); }

    /** 番号indexのボタンの、先頭ボタンからの相対位置です。 */
    static int[] offset(int index) {
        int slot = index % PER_PAGE;
        return new int[] {slot % COLUMNS * PITCH_X, slot / COLUMNS * PITCH_Y};
    }

    /** 5段目の下の矢印の段の、先頭ボタン上端からの位置です。 */
    static int arrowRowOffset() { return ROWS * PITCH_Y - (PITCH_Y - 20) + ARROW_GAP; }

    @SuppressWarnings("unchecked")
    public static void apply(GuiScreen screen, List<?> list) {
        List<GuiButton> buttons = (List<GuiButton>) list;
        // 前回のタブで追加した矢印は、タブを切り替えるたびに取り除きます。
        for (Iterator<GuiButton> iterator = buttons.iterator(); iterator.hasNext();) {
            if (iterator.next() instanceof Control) iterator.remove();
        }
        List<GuiButton> custom = new ArrayList<GuiButton>();
        GuiButton first = null;
        for (GuiButton button : buttons) {
            if (button.id < FIRST_ID || button.id > LAST_ID) continue;
            custom.add(button);
            if (button.id == FIRST_ID) first = button;
        }
        int pages = pageCount(custom.size());
        if (!active() || first == null || pages <= 1) { PAGES.remove(screen); return; }
        int[] state = PAGES.get(screen);
        if (state == null) PAGES.put(screen, state = new int[1]);
        state[0] = clampPage(state[0], pages);
        int baseX = first.xPosition, baseY = first.yPosition;
        for (GuiButton button : custom) {
            int index = button.id - FIRST_ID;
            int[] offset = offset(index);
            button.xPosition = baseX + offset[0];
            button.yPosition = baseY + offset[1];
            button.visible = index / PER_PAGE == state[0];
        }
        int y = baseY + arrowRowOffset();
        int right = baseX + (COLUMNS - 1) * PITCH_X + BUTTON_WIDTH;
        buttons.add(new Arrow(PREVIOUS_ID, baseX, y, -1, screen, list));
        buttons.add(new Arrow(NEXT_ID, right - ARROW_WIDTH, y, 1, screen, list));
        buttons.add(new Label(baseX + ARROW_WIDTH, y, right - baseX - ARROW_WIDTH * 2, state, pages));
        updateArrows(buttons, state[0], pages);
    }

    private static void updateArrows(List<GuiButton> buttons, int page, int pages) {
        for (GuiButton button : buttons) {
            if (button.id == PREVIOUS_ID && button instanceof Arrow) button.enabled = page > 0;
            if (button.id == NEXT_ID && button instanceof Arrow) button.enabled = page < pages - 1;
        }
    }

    static void turn(GuiScreen screen, List<?> list, int direction) {
        int[] state = PAGES.get(screen);
        if (state == null) return;
        state[0] += direction;
        // ボタン一覧の走査中に呼ばれるため、追加・削除はせず表示と位置だけを更新します。
        @SuppressWarnings("unchecked") List<GuiButton> buttons = (List<GuiButton>) list;
        int count = 0;
        for (GuiButton button : buttons) if (button.id >= FIRST_ID && button.id <= LAST_ID) count++;
        int pages = pageCount(count);
        state[0] = clampPage(state[0], pages);
        for (GuiButton button : buttons) {
            if (button.id >= FIRST_ID && button.id <= LAST_ID) button.visible = (button.id - FIRST_ID) / PER_PAGE == state[0];
            if (button instanceof Label) ((Label) button).pages = pages;
        }
        updateArrows(buttons, state[0], pages);
    }

    /** RTM側の処理に渡さない、この機能専用のボタンです。 */
    interface Control {}

    /** 枠を薄くした三角形の矢印です。押したときはRTMのactionPerformedを通さずにページを切り替えます。 */
    static final class Arrow extends GuiButtonExt implements Control {
        final int direction;
        private final GuiScreen screen;
        private final List<?> list;

        Arrow(int id, int x, int y, int direction, GuiScreen screen, List<?> list) {
            super(id, x, y, ARROW_WIDTH, ARROW_HEIGHT, "");
            this.direction = direction;
            this.screen = screen;
            this.list = list;
        }

        @Override public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
            if (!super.mousePressed(mc, mouseX, mouseY)) return false;
            func_146113_a(mc.getSoundHandler());
            turn(screen, list, direction);
            return false;
        }

        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            if (!visible) return;
            super.drawButton(mc, mouseX, mouseY);
            int color = !enabled ? 0xFFA0A0A0 : field_146123_n ? 0xFFFFFFA0 : 0xFFE0E0E0;
            drawTriangle(xPosition, yPosition, width, height, direction, color);
        }
    }

    /** 中心を揃えた幅4 px・高さ7 pxの三角形を、列ごとの矩形で描きます。 */
    static void drawTriangle(int x, int y, int width, int height, int direction, int color) {
        int[][] columns = triangle(x, y, width, height, direction);
        for (int[] column : columns) Gui.drawRect(column[0], column[1], column[0] + 1, column[2], color);
    }

    /** 各列の{x, 上端, 下端(含まない)}です。 */
    static int[][] triangle(int x, int y, int width, int height, int direction) {
        int size = 4, tall = size * 2 - 1;
        int left = x + (width - size) / 2, top = y + (height - tall) / 2;
        int[][] columns = new int[size][];
        for (int i = 0; i < size; i++) {
            // 矢印の先端側ほど短くします。
            int half = direction < 0 ? i : size - 1 - i;
            columns[i] = new int[] {left + i, top + size - 1 - half, top + size + half};
        }
        return columns;
    }

    /** 現在のページ番号を表示するだけの、押せない欄です。 */
    static final class Label extends GuiButton implements Control {
        private final int[] state;
        int pages;

        Label(int x, int y, int width, int[] state, int pages) {
            super(LABEL_ID, x, y, width, ARROW_HEIGHT, "");
            this.state = state;
            this.pages = pages;
            enabled = false;
        }

        @Override public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) { return false; }

        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            if (!visible) return;
            String text = label(state[0], pages);
            mc.fontRenderer.drawString(text, xPosition + (width - mc.fontRenderer.getStringWidth(text)) / 2,
                yPosition + (height - 8) / 2, 0x404040);
        }
    }

    static String label(int page, int pages) { return (page + 1) + " / " + pages; }
}
