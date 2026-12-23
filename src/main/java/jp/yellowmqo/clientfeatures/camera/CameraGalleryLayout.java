package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;

// 一覧の並びです。写真の縦横比を変えず、切り抜きもせずに隙間なく詰めるため、段ごとに高さを調整して左右いっぱいに揃えます。
// 最後の段は、引き伸ばすと1枚だけ大きくなるため、目安の高さのまま左から並べます。
final class CameraGalleryLayout {
    static final class Cell {
        final int x, y, width, height;
        Cell(int x, int y, int width, int height) { this.x = x; this.y = y; this.width = width; this.height = height; }
    }

    final List<Cell> cells = new ArrayList<Cell>();
    final int height;

    /** aspectsは写真の幅/高さ、targetは段の高さの目安です。座標は一覧の左上を0とします。 */
    CameraGalleryLayout(double[] aspects, int width, int target, int gap) {
        int y = 0, start = 0;
        while (start < aspects.length) {
            double sum = 0, height = target;
            int end = start;
            boolean full = false;
            while (end < aspects.length) {
                double next = sum + aspects[end];
                double nextHeight = (width - gap * (end - start)) / next;
                if (nextHeight <= target) {
                    // 次の1枚を入れて縮めるか、入れずに広げるか、目安の高さに近い方を選びます。
                    full = true;
                    if (end > start && target - nextHeight > height - target) break;
                    sum = next; height = nextHeight; end++;
                    break;
                }
                sum = next; height = nextHeight; end++;
            }
            if (!full) height = target;
            int rowHeight = Math.max(1, (int) Math.round(height));
            double position = 0;
            for (int i = start; i < end; i++) {
                int left = (int) Math.round(position);
                position += aspects[i] * height;
                int right = full && i == end - 1 ? width - gap * (end - 1 - start) : (int) Math.round(position);
                int offset = gap * (i - start);
                cells.add(new Cell(left + offset, y, Math.max(1, right - left), rowHeight));
            }
            y += rowHeight + gap;
            start = end;
        }
        height = Math.max(0, y - gap);
    }

    /** 一覧の左上からの座標にある番号です。なければ-1です。 */
    int at(int x, int y) {
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            if (cell.y > y) break;
            if (x >= cell.x && x < cell.x + cell.width && y < cell.y + cell.height) return i;
        }
        return -1;
    }
}
