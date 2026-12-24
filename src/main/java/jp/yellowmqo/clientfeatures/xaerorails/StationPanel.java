package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import org.lwjgl.opengl.GL11;

/** 駅を右クリックしたときに出す、駅名標に似せたメニューの中身です。座標はGUIの座標です。Xaeroの部品には依存しません。 */
final class StationPanel {
    /** 1路線の行です。 */
    static final class Row {
        final String symbol, number, name;
        /** 名前の下に小さく添える文字です。なければ空です。 */
        final String detail;
        final RouteBadge.Style style;
        final int rgb;
        Row(String symbol, String number, String name, RouteBadge.Style style, int rgb) { this(symbol, number, name, "", style, rgb); }
        Row(String symbol, String number, String name, String detail, RouteBadge.Style style, int rgb) { this.detail = detail; this.symbol = symbol; this.number = number; this.name = name; this.style = style; this.rgb = rgb; }
    }
    static final int HEADER = 48, BAND = 3, CAPTION = 13, ROW = 24, FOOTER = 17, BADGE = 21, PAD = 8, EDGE = 4, MIN_WIDTH = 168;
    /** 押した所の種類です。0以上は路線の番号です。 */
    static final int NONE = -2, EDIT = -1;

    final String name, kana, roman;
    /** 路線の上に出す操作の説明です。 */
    String caption;
    final boolean teleport;
    final List<Row> rows;
    int x, y, width, height, visible, scroll;
    /** 駅名標と、路線を並べる部分の配色です。 */
    RailMapOptions.Tone tone = XaeroTools.railMapOptions().theme;

    StationPanel(String name, String kana, String roman, boolean teleport, List<Row> rows) {
        this.name = name; this.kana = kana; this.roman = roman; this.teleport = teleport; this.rows = rows;
        caption = teleport ? "路線を選んでテレポート" : "テレポートできません (権限かXaeroの設定)";
    }
    /** 駅番号の入った行を作ります。番号がなければ記号だけ、記号もなければ路線の色だけにします。 */
    static Row row(StationPlaces.Place place) {
        String code = place.code, symbol = code.replaceAll("\\d+$", ""), number = code.substring(symbol.length());
        if (code.isEmpty()) symbol = RouteBadge.symbol(place.route);
        return new Row(symbol, number, place.title().isEmpty() ? "(名前なし)" : place.title(), place.detail(), RouteBadge.style(place.route, symbol), place.route.rgb());
    }
    static StationPanel of(StationPlaces places, boolean teleport) {
        List<Row> rows = new ArrayList<Row>();
        for (StationPlaces.Place place : places.places) rows.add(row(place));
        return new StationPanel(places.name, places.kana, places.roman, teleport, rows);
    }
    /** 押した位置の近くで、画面に収まる場所と大きさを決めます。収まらない路線は送って表示します。 */
    void layout(FontRenderer font, int mouseX, int mouseY, int screenWidth, int screenHeight) {
        for (String each : new String[] {name, kana, caption, "座標を編集..."}) GlyphPages.use(each);
        for (Row row : rows) { GlyphPages.use(row.name); GlyphPages.use(row.detail); }
        int wide = Math.max(font.getStringWidth(name) * 2, font.getStringWidth(caption));
        for (String each : new String[] {kana, roman}) wide = Math.max(wide, unicode(font, () -> font.getStringWidth(each)));
        for (Row row : rows) wide = Math.max(wide, Math.max(font.getStringWidth(row.name), font.getStringWidth(row.detail)) + BADGE + 6);
        width = Math.min(screenWidth - EDGE * 2, Math.max(MIN_WIDTH, wide + PAD * 2 + 4));
        int fixed = HEADER + BAND + CAPTION + FOOTER;
        visible = Math.max(1, Math.min(rows.size(), (screenHeight - EDGE * 2 - fixed) / ROW));
        height = fixed + visible * ROW;
        x = mouseX + 6 + width <= screenWidth - EDGE ? mouseX + 6 : mouseX - 6 - width;
        x = Math.max(EDGE, Math.min(screenWidth - EDGE - width, x));
        y = Math.max(EDGE, Math.min(screenHeight - EDGE - height, mouseY - HEADER / 2));
    }
    boolean contains(int mouseX, int mouseY) { return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height; }
    /** その位置にある行です。 */
    int at(int mouseX, int mouseY) {
        if (!contains(mouseX, mouseY)) return NONE;
        int top = y + HEADER + BAND + CAPTION, bottom = top + visible * ROW;
        if (mouseY >= bottom) return EDIT;
        return mouseY < top ? NONE : scroll + (mouseY - top) / ROW;
    }
    void scroll(int rows) { scroll = Math.max(0, Math.min(this.rows.size() - visible, scroll + rows)); }

    void draw(FontRenderer font, int mouseX, int mouseY, int guiScale) {
        boolean light = tone == RailMapOptions.Tone.LIGHT;
        int hovered = at(mouseX, mouseY), right = x + width, hover = 0xFF000000 | tone.hover, line = 0xFF000000 | tone.line;
        Gui.drawRect(x - 1, y - 1, right + 1, y + height + 1, light ? 0xFF8C8C8C : 0xFF0C0C0C);
        Gui.drawRect(x, y, right, y + HEADER, 0xFF000000 | tone.paper);
        // 読みが分からない駅では、残りを縦の中央に寄せます。
        int middle = x + width / 2, shift = (kana.isEmpty() ? -5 : 0) + (roman.isEmpty() ? 5 : 0);
        fit(font, kana, middle, y + 5, 1, true, 0xFF000000 | tone.reading);
        fit(font, name, middle, y + 16 + shift, 2, false, 0xFF000000 | tone.ink);
        fit(font, roman, middle, y + 36, 1, true, 0xFF000000 | tone.reading);
        band(y + HEADER, right);
        int top = y + HEADER + BAND;
        Gui.drawRect(x, top, right, y + height, 0xFF000000 | tone.body);
        font.drawString(font.trimStringToWidth(caption, width - PAD * 2), x + PAD, top + 3, teleport ? tone.reading : light ? 0xA84A00 : 0xFFB070, !light);
        top += CAPTION;
        for (int slot = 0; slot < visible; slot++) {
            int index = scroll + slot, rowY = top + slot * ROW;
            Row row = rows.get(index);
            if (teleport && hovered == index) Gui.drawRect(x, rowY, right, rowY + ROW, hover);
            if (row.symbol.isEmpty() && row.number.isEmpty()) Gui.drawRect(x + PAD + 4, rowY + 6, x + PAD + BADGE - 4, rowY + ROW - 6, 0xFF000000 | row.rgb);
            else RouteBadge.draw(row.symbol, row.number, row.style, x + PAD, rowY + (ROW - BADGE) / 2.0, BADGE, BADGE * guiScale);
            int textX = x + PAD + BADGE + 6, room = width - PAD * 2 - BADGE - 6;
            if (!row.detail.isEmpty()) font.drawString(font.trimStringToWidth(row.detail, room), textX, rowY + 13, tone.reading, !light);
            font.drawString(font.trimStringToWidth(row.name, room), textX, rowY + (row.detail.isEmpty() ? 8 : 3), teleport ? tone.ink : light ? 0x8A8A8A : 0x9A9A9A, !light);
        }
        int bottom = top + visible * ROW;
        if (rows.size() > visible) {
            int track = visible * ROW, size = Math.max(8, track * visible / rows.size()), at = top + (track - size) * scroll / (rows.size() - visible);
            Gui.drawRect(right - 3, top, right - 1, bottom, line);
            Gui.drawRect(right - 3, at, right - 1, at + size, 0xFF000000 | tone.reading);
        }
        Gui.drawRect(x, bottom, right, bottom + 1, line);
        if (hovered == EDIT) Gui.drawRect(x, bottom + 1, right, y + height, hover);
        font.drawString("座標を編集...", x + PAD, bottom + 5, tone.ink, !light);
        GL11.glColor4f(1, 1, 1, 1);
    }
    /** 乗り入れる路線の色を、駅名標の帯のように並べます。 */
    private void band(int top, int right) {
        List<Integer> colors = new ArrayList<Integer>(new LinkedHashSet<Integer>(colors()));
        for (int i = 0; i < colors.size(); i++)
            Gui.drawRect(x + width * i / colors.size(), top, i == colors.size() - 1 ? right : x + width * (i + 1) / colors.size(), top + BAND, 0xFF000000 | colors.get(i));
    }
    private List<Integer> colors() {
        List<Integer> result = new ArrayList<Integer>();
        for (Row row : rows) result.add(row.rgb);
        return result;
    }
    /** 中央揃えで描きます。幅に収まらない文字は縮めます。 */
    private void fit(FontRenderer font, String value, int middle, int top, float size, boolean thin, int color) {
        if (value.isEmpty()) return;
        Runnable draw = () -> {
            int text = font.getStringWidth(value);
            float scale = Math.min(size, (width - PAD * 2F) / text);
            GL11.glPushMatrix();
            GL11.glTranslatef(middle - text * scale / 2, top + (size - scale) * 4, 0); GL11.glScalef(scale, scale, 1);
            font.drawString(value, 0, 0, color);
            GL11.glPopMatrix();
        };
        if (thin) unicode(font, () -> { draw.run(); return null; }); else draw.run();
    }
    /** 長音の記号が付いた文字だけ形が変わらないよう、全体を同じ細い文字にします。 */
    private static <T> T unicode(FontRenderer font, java.util.function.Supplier<T> action) {
        boolean before = font.getUnicodeFlag();
        font.setUnicodeFlag(true);
        try { return action.get(); } finally { font.setUnicodeFlag(before); }
    }
}
