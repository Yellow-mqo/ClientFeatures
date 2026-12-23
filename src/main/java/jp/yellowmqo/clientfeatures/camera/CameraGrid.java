package jp.yellowmqo.clientfeatures.camera;

import java.util.Arrays;
import net.minecraft.client.gui.Gui;

// 撮影範囲だけを縦横それぞれ等分し、保存処理が終わった後のプレビューへ描きます。
final class CameraGrid {
    private CameraGrid() {}
    static int[] positions(int from, int to, int divisions) {
        if (divisions < 2 || to - (long) from < 2) return new int[0];
        divisions = Math.min(8, divisions);
        int[] result = new int[divisions - 1]; int count = 0;
        for (int i = 1; i < divisions; i++) {
            int position = from + (int) ((to - (long) from) * i / divisions);
            if (position > from && position < to && (count == 0 || result[count - 1] != position)) result[count++] = position;
        }
        return Arrays.copyOf(result, count);
    }
    static void draw(int left, int top, int right, int bottom, int divisions) {
        if (divisions < 2 || right <= left || bottom <= top) return;
        for (int x : positions(left, right, divisions)) {
            Gui.drawRect(x, top, x + 1, bottom, 0xA0FFFFFF);
        }
        for (int y : positions(top, bottom, divisions)) {
            Gui.drawRect(left, y, right, y + 1, 0xA0FFFFFF);
        }
    }
}
