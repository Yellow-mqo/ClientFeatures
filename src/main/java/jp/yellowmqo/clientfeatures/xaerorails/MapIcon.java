package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Gui;

/** 全画面地図の左下に並べるアイコンです。20ピクセル四方のボタンの中央に描きます。 */
enum MapIcon {
    /** 地図に表示する項目です。縦の線路の右下に、まぶたの弧と輪の目を重ねます。目の周りの線路は、形が混ざらないように消します。 */
    LAYERS(60,
        ".#....#.........",
        "########........",
        ".#....#.........",
        ".#....#.........",
        ".#....#.........",
        "########........",
        ".#....#.........",
        ".#....#.........",
        ".#....#.........",
        "####............",
        ".#.......####...",
        ".#.....##....##.",
        ".#....#..####..#",
        "####.....#..#...",
        ".#.......#..#...",
        ".#.......####..."),
    /** 路線の登録・編集です。実線の中を破線に抜いた2本の路線が、右下の四角い駅で交わります。 */
    ROUTES(80,
        ".........###....",
        ".........#.#....",
        ".........#.#....",
        ".........###....",
        ".........###....",
        ".........#.#....",
        ".........#.#....",
        ".........###....",
        "........#####...",
        "################",
        "#..##..######..#",
        "################",
        "........#####...",
        ".........#.#....",
        ".........#.#....",
        ".........###...."),
    /** 駅の検索です。虫眼鏡で示します。 */
    SEARCH(100,
        "..#####.....",
        ".#######....",
        "##.....##...",
        "##.....##...",
        "##.....##...",
        "##.....##...",
        "##.....##...",
        ".#######....",
        "..#######...",
        "........###.",
        ".........###",
        "..........##");

    static final int BUTTON = 20;
    /** 画面の下端から、ボタンの上端までの高さです。 */
    final int bottom;
    final int width, height;
    private final int[][] parts;
    MapIcon(int bottom, String... rows) {
        this.bottom = bottom; width = rows[0].length(); height = rows.length; parts = parts(rows);
    }
    /** 「#」の並びを、横に続く部分ごとの四角形にします。 */
    static int[][] parts(String... rows) {
        List<int[]> found = new ArrayList<int[]>();
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) if (rows[y].charAt(x) == '#') {
            int start = x;
            while (x < rows[y].length() && rows[y].charAt(x) == '#') x++;
            found.add(new int[] {start, y, x, y + 1});
        }
        return found.toArray(new int[0][]);
    }
    void draw(int x, int y, int color) { draw(parts, x, y, color); }
    static void draw(int[][] parts, int x, int y, int color) { for (int[] each : parts) Gui.drawRect(x + each[0], y + each[1], x + each[2], y + each[3], color); }
    /** ボタンの左上が(x, y)になる位置へ、影を付けて描きます。カーソルを乗せると少し浮かせます。 */
    void button(int x, int y, boolean over) {
        int left = x + (BUTTON - width) / 2, top = y + (BUTTON - height) / 2 - (over ? 1 : 0);
        draw(left + 1, top + 1, 0xFF3F3F3F);
        draw(left, top, over ? 0xFFFFFFFF : 0xFFE5E5E5);
    }
}
