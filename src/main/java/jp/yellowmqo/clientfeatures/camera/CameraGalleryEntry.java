package jp.yellowmqo.clientfeatures.camera;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;

// タイトル画面とEscメニューに、ギャラリーを開く20x20のアイコンボタンを置きます。
// 標準のボタン列(タイトル画面は「設定」「終了」の段、Escメニューは「設定」「LANに公開」の段)の右外に置き、
// 純正の言語ボタン(左外)と左右対称にします。列そのものは動かさず、他のMODのボタンと重なる位置には置きません。
// Cameraが有効で、詳細設定「その他」の「ギャラリーボタンを表示」が有効なときだけ出します。
public final class CameraGalleryEntry {
    static final int SIZE = 20, SPACING = 4;
    /** タイトル画面の「終了」「設定」、Escメニューの「設定」「ゲームに戻る」のボタンIDです。 */
    private static final int[] TITLE_ANCHORS = {4, 0}, MENU_ANCHORS = {0, 4};

    static final class IconButton extends GuiButton {
        IconButton(int id, int x, int y) { super(id, x, y, SIZE, SIZE, ""); }
        boolean hovered(int x, int y) { return visible && x >= xPosition && y >= yPosition && x < xPosition + width && y < yPosition + height; }
        @Override public void drawButton(Minecraft mc, int x, int y) {
            if (!visible) return;
            super.drawButton(mc, x, y);
            drawPhoto(xPosition + width / 2, yPosition + height / 2, hovered(x, y) ? 0xFFFFFFA0 : 0xFFE0E0E0);
        }
    }

    /** 写真の形(枠の中に太陽と山)です。#は明るい色、.は暗い色で塗ります。 */
    private static final String[] PHOTO = {
        "##############",
        "#............#",
        "#..##........#",
        "#..##....#...#",
        "#.......###..#",
        "#...#..#####.#",
        "#..#########.#",
        "#.############",
        "##############",
        "##############"
    };

    /** 写真の形を(cx, cy)を中心に描きます。 */
    static void drawPhoto(int cx, int cy, int color) {
        int left = cx - PHOTO[0].length() / 2, top = cy - PHOTO.length / 2;
        Gui.drawRect(left, top, left + PHOTO[0].length(), top + PHOTO.length, 0xFF2A2A2A);
        for (int row = 0; row < PHOTO.length; row++) {
            String line = PHOTO[row];
            for (int start = line.indexOf('#'); start >= 0;) {
                int end = line.indexOf('.', start);
                if (end < 0) end = line.length();
                Gui.drawRect(left + start, top + row, left + end, top + row + 1, color);
                start = line.indexOf('#', end);
            }
        }
    }

    private IconButton button;
    private GuiScreen screen;

    /** ボタンIDの重なりを避け、未使用のIDを返します。 */
    private static int freeId(List<?> buttons) {
        int id = 7350;
        boolean used;
        do {
            used = false;
            for (Object object : buttons) if (((GuiButton) object).id == id) { id++; used = true; break; }
        } while (used);
        return id;
    }

    /**
     * ボタンの位置(x, y)を決めます。buttonsは表示中のボタンの{x, y, 幅, 高さ}、anchorは基準の段のボタンです。
     * 段の右外に置き、画面からはみ出すなら段の左外に置きます。どちらも他のボタンと重なるなら右上の隅に置きます。
     */
    static int[] place(List<int[]> buttons, int[] anchor, int screenWidth, int screenHeight) {
        int top = anchor[1], bottom = anchor[1] + anchor[3];
        int left = anchor[0], right = anchor[0] + anchor[2];
        for (int[] other : buttons) if (other[1] < bottom && other[1] + other[3] > top) {
            left = Math.min(left, other[0]);
            right = Math.max(right, other[0] + other[2]);
        }
        int y = top + (anchor[3] - SIZE) / 2;
        int[][] candidates = {{right + SPACING, y}, {left - SPACING - SIZE, y}, {screenWidth - SIZE - 4, 4}};
        for (int[] candidate : candidates) {
            if (candidate[0] < 2 || candidate[0] + SIZE > screenWidth - 2 || candidate[1] < 0 || candidate[1] + SIZE > screenHeight) continue;
            if (!overlaps(buttons, candidate[0], candidate[1])) return candidate;
        }
        return candidates[2];
    }

    private static boolean overlaps(List<int[]> buttons, int x, int y) {
        for (int[] other : buttons) {
            if (x < other[0] + other[2] && x + SIZE > other[0] && y < other[1] + other[3] && y + SIZE > other[1]) return true;
        }
        return false;
    }

    /** 他のMODが通常の優先度で足したボタンも避けるため、遅めに置きます。スキン表示はこのボタンも含めて避けます。 */
    @SubscribeEvent(priority = EventPriority.LOW) @SuppressWarnings("unchecked")
    public void initialize(GuiScreenEvent.InitGuiEvent.Post event) {
        boolean title = event.gui instanceof GuiMainMenu, menu = event.gui instanceof GuiIngameMenu;
        if (!title && !menu) return;
        button = null;
        screen = null;
        if (!CameraConfig.galleryButton()) return;
        List<int[]> rectangles = new ArrayList<int[]>();
        int[] anchor = null;
        for (int wanted : title ? TITLE_ANCHORS : MENU_ANCHORS) {
            for (Object object : event.buttonList) {
                GuiButton other = (GuiButton) object;
                if (anchor == null && other.visible && other.id == wanted) anchor = new int[] {other.xPosition, other.yPosition, other.width, other.height};
            }
        }
        for (Object object : event.buttonList) {
            GuiButton other = (GuiButton) object;
            if (other.visible) rectangles.add(new int[] {other.xPosition, other.yPosition, other.width, other.height});
        }
        if (anchor == null) anchor = new int[] {event.gui.width / 2 - 100, event.gui.height / 4 + 84, 200, 20};
        int[] position = place(rectangles, anchor, event.gui.width, event.gui.height);
        button = new IconButton(freeId(event.buttonList), position[0], position[1]);
        screen = event.gui;
        event.buttonList.add(button);
    }

    @SubscribeEvent public void clicked(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.button != button || event.button == null || event.gui != screen) return;
        event.setCanceled(true);
        Minecraft mc = Minecraft.getMinecraft();
        mc.displayGuiScreen(new CameraGalleryScreen(event.gui, CameraGalleryScreen.directory(mc.mcDataDir)));
    }

    @SubscribeEvent public void drawn(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (button == null || event.gui != screen || !button.hovered(event.mouseX, event.mouseY)) return;
        Minecraft mc = Minecraft.getMinecraft();
        String text = "ギャラリー";
        int textWidth = mc.fontRenderer.getStringWidth(text);
        int x = Math.min(event.mouseX + 10, event.gui.width - textWidth - 6), y = Math.max(4, event.mouseY - 14);
        Gui.drawRect(x - 3, y - 3, x + textWidth + 3, y + 11, 0xF0100010);
        mc.fontRenderer.drawStringWithShadow(text, x, y, 0xFFFFFF);
    }
}
