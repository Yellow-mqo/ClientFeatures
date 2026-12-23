package jp.yellowmqo.clientfeatures.xaerorails;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** 路線記号を、各社の駅ナンバリングの見た目に似せて描きます。使う大きさの画像をその都度作り、にじませずに表示します。 */
final class RouteBadge {
    enum Form { SQUARE, ROUNDED, SOFT, RING, THIN_RING, DISC, FILLED, PLATE, TRAIN, FLOWER, HEXAGON, RINKAI, ENODEN, TONERI, TSUKUBA, WAVE, SOTETSU, SHINKANSEN }
    static final class Style {
        final Form form;
        /** 枠か塗りの色と、文字の色です。 */
        final int color, text;
        /** 新幹線の図記号です。ほかの形ではnullです。 */
        final ShinkansenBadge train;
        Style(Form form, int color, int text) { this(form, color, text, null); }
        private Style(Form form, int color, int text, ShinkansenBadge train) { this.form = form; this.color = color; this.text = text; this.train = train; }
    }
    /** 記号のない新幹線の路線に使う、車両の図記号です。 */
    static final String SHINKANSEN = "新幹線";
    private static final int INK = 0x101010, WHITE = 0xFFFFFF, OWN = -1;
    /** 路線名の初め、記号(空ならすべて)、形、枠か塗りの色、文字の色です。上から順に見て、OWNは路線の色を使います。 */
    private static final Object[][] STYLES = {
        {"相鉄・JR", "SO", Form.SOTETSU, 0x0071C1, WHITE}, {"相鉄・JR", "JS", Form.SQUARE, 0xE21F26, INK}, {"相鉄・JR", "", Form.SQUARE, OWN, INK},
        {"JR御殿場線", "", Form.PLATE, 0x477543, WHITE}, {"JR", "", Form.SQUARE, OWN, INK},
        {"東京メトロ", "", Form.RING, OWN, INK},
        {"都営", "A", Form.RING, 0xEC6E65, INK}, {"都営", "I", Form.RING, 0x006AB8, INK}, {"都営", "S", Form.RING, 0xB0BF1E, INK}, {"都営", "E", Form.RING, 0xCE045B, INK}, {"都営", "", Form.RING, OWN, INK},
        {"横浜市営", "B", Form.DISC, 0x2F56A5, WHITE}, {"横浜市営", "G", Form.DISC, 0x28846E, WHITE},
        {"ゆりかもめ", "", Form.DISC, 0x1662B8, WHITE}, {"東京臨海新交通", "", Form.DISC, 0x1662B8, WHITE}, {"伊豆箱根", "", Form.DISC, 0x0173BC, WHITE},
        {"京成成田スカイアクセス", "", Form.THIN_RING, 0xEE7A00, 0xEE7A00}, {"京成成田空港", "", Form.THIN_RING, 0xEE7A00, 0xEE7A00}, {"京成松戸", "", Form.THIN_RING, OWN, OWN}, {"京成", "", Form.THIN_RING, 0x011A68, 0x011A68},
        {"北総", "", Form.THIN_RING, 0x051B6D, 0x051B6D}, {"京急", "", Form.THIN_RING, 0x33C2E4, 0x011A68}, {"芝山", "", Form.THIN_RING, OWN, OWN}, {"東葉", "", Form.THIN_RING, 0x5AB65C, INK},
        {"京王井の頭", "", Form.THIN_RING, 0x103675, 0x103675}, {"京王", "", Form.THIN_RING, 0xD5007F, 0xD5007F},
        {"流鉄", "", Form.THIN_RING, 0xD64022, INK}, {"埼玉高速", "", Form.RING, 0x3564AF, INK}, {"江ノ島電鉄", "", Form.ENODEN, 0x00593E, INK},
        {"箱根登山", "", Form.SOFT, OWN, OWN}, {"小田急", "", Form.SOFT, 0x0085CE, 0x0085CE},
        {"東武", "TS", Form.ROUNDED, 0x006CBA, INK}, {"東武", "TI", Form.ROUNDED, 0xE61919, INK}, {"東武", "TN", Form.ROUNDED, 0xF5A200, INK}, {"東武", "TD", Form.ROUNDED, 0x40B4E5, INK},
        {"東武", "TJ", Form.ROUNDED, 0x00428E, INK}, {"東武", "", Form.ROUNDED, OWN, INK},
        {"東急", "SG", Form.FILLED, 0xFCC800, 0x595757}, {"東急", "SH", Form.FILLED, 0x890D84, WHITE}, {"東急", "DT", Form.FILLED, 0x00AA8D, WHITE}, {"東急", "", Form.FILLED, OWN, WHITE},
        {"横浜高速鉄道", "", Form.WAVE, 0x3164A3, WHITE}, {"みなとみらい", "", Form.WAVE, 0x3164A3, WHITE}, {"相鉄", "", Form.SOTETSU, 0x0071C1, WHITE}, {"首都圏新都市鉄道", "", Form.TSUKUBA, 0x0000FF, WHITE}, {"つくばエクスプレス", "", Form.TSUKUBA, 0x0000FF, WHITE},
        {"西武", "SK", Form.TRAIN, 0x38B35C, INK}, {"西武", "ST", Form.TRAIN, 0xF7AA2C, INK}, {"西武", "SY", Form.TRAIN, 0xEC4840, INK}, {"西武", "", Form.TRAIN, OWN, INK},
        {"東京モノレール", "", Form.SQUARE, 0x26326A, INK}, {"多摩都市モノレール", "", Form.SQUARE, 0x27625E, INK}, {"多摩モノレール", "", Form.SQUARE, 0x27625E, INK}, {"日暮里", "", Form.TONERI, 0xD53A77, INK},
        {"東京臨海", "", Form.RINKAI, 0x38257D, WHITE}, {"都電荒川", "", Form.FLOWER, 0xD75B80, INK}, {"ニューシャトル", "", Form.HEXAGON, 0x18A698, WHITE}, {"埼玉新都市", "", Form.HEXAGON, 0x18A698, WHITE},
        {"", "", Form.SQUARE, OWN, INK}};

    /** 自分で作った路線で選べる記号の形です。表示名と、STYLESで探す会社の名前です。 */
    static final String[][] DESIGNS = {
        {"自動", ""}, {"JR", "JR"}, {"東京メトロ", "東京メトロ"}, {"都営", "都営"}, {"東急", "東急"}, {"東武", "東武"}, {"西武", "西武"}, {"小田急", "小田急"},
        {"京王", "京王"}, {"京成", "京成"}, {"京急", "京急"}, {"相鉄", "相鉄"}, {"横浜市営", "横浜市営"}, {"ゆりかもめ", "ゆりかもめ"},
        {"みなとみらい", "みなとみらい"}, {"つくばEX", "首都圏新都市鉄道"}, {"りんかい線", "東京臨海"}, {"日暮里・舎人", "日暮里"},
        {"江ノ電", "江ノ島電鉄"}, {"都電荒川線", "都電荒川"}, {"ニューシャトル", "ニューシャトル"}, {"御殿場線", "JR御殿場線"}, {"新幹線", "新幹線"}};
    /** 選んだ形の表示名です。空は、路線名から決める「自動」です。 */
    static String designName(String badge) {
        for (String[] each : DESIGNS) if (each[1].equals(badge)) return each[0];
        return DESIGNS[0][0];
    }
    private RouteBadge() { }

    /** 地図や一覧で描く記号です。記号を付けていない新幹線では、車両の印になります。 */
    static String symbol(Route route) { return route.shape.isEmpty() && route.badge.equals(SHINKANSEN) && route.symbol.isEmpty() ? SHINKANSEN : symbol(route.symbol, route.shape.isEmpty() ? route.name : route.shape); }
    static String symbol(RouteCatalog.Entry entry) { return symbol(entry.symbol, entry.name); }
    private static String symbol(String symbol, String name) { return symbol.isEmpty() && name.contains(SHINKANSEN) ? SHINKANSEN : symbol; }

    /** 実在の路線から作った路線は、名前を付け直しても元の会社の形を使います。色を変えた路線は、その色で描きます。 */
    static Style style(Route route) { return style(route, symbol(route)); }
    /** 駅番号に使う記号が路線の記号と違うとき(境の駅など)は、その記号の見た目にします。 */
    static Style style(Route route, String symbol) {
        RouteCatalog.Entry entry = route.shape.isEmpty() ? null : RouteCatalog.get().find(route.shape);
        // 自分で作った路線は、選んだ会社の形を路線の色で描きます。選んでいなければ、路線名から決めます。
        if (entry == null) return route.badge.isEmpty() ? style(route.name, symbol, route.rgb(), true) : design(route.badge, symbol, route.rgb());
        return style(entry.name, symbol, route.rgb(), entry.rgb == route.rgb());
    }
    /** 選んだ会社の形を、指定した色で描く見た目です。 */
    static Style design(String badge, String symbol, int rgb) {
        if (badge.equals(SHINKANSEN)) return new Style(Form.SHINKANSEN, rgb, WHITE, ShinkansenBadge.TOHOKU);
        // 記号ごとに色の決まった会社は、記号によらない形があればそれを、なければ会社の最初の形を使います。
        Object[] found = null;
        for (Object[] each : STYLES) if (each[0].equals(badge) && (found == null || ((String) each[1]).isEmpty() && !((String) found[1]).isEmpty())) found = each;
        for (Object[] each : found == null ? new Object[0][] : new Object[][] {found}) {
            int text = (Integer) each[4];
            return new Style((Form) each[2], rgb, text == (Integer) each[3] || text == OWN ? rgb : text);
        }
        return style(badge, symbol, rgb, false);
    }
    static Style style(RouteCatalog.Entry entry) { return style(entry.name, symbol(entry), entry.rgb, true); }
    static Style style(String name, String symbol, int rgb, boolean official) {
        if (symbol.equals(SHINKANSEN)) {
            // 色を変えた路線と、どの新幹線か分からない路線は、路線の色で描きます。
            ShinkansenBadge train = ShinkansenBadge.find(name);
            return new Style(Form.SHINKANSEN, train != null && official ? train.color : rgb, WHITE, train == null ? ShinkansenBadge.TOHOKU : train);
        }
        for (Object[] each : STYLES) if (name.startsWith((String) each[0]) && (((String) each[1]).isEmpty() || each[1].equals(symbol))) {
            int color = (Integer) each[3], text = (Integer) each[4];
            // 枠と同じ色の文字は、枠の色を変えたときに一緒に変えます。
            boolean same = text == color;
            if (color == OWN || !official) color = rgb;
            return new Style((Form) each[2], color, same || text == OWN ? color : text);
        }
        throw new AssertionError();
    }

    static BufferedImage image(String symbol, Style style, int size) { return image(symbol, "", style, size); }
    /** 一辺がsizeピクセルの画像を作ります。番号があれば、実物の駅番号のように記号の下へ大きく並べます。 */
    static BufferedImage image(String symbol, String number, Style style, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double s = size;
        // 文字を収める幅と高さ、縦の中央です。
        double width = 0.6, height = 0.4, middle = 0.5;
        boolean numbered = !symbol.isEmpty() && !number.isEmpty();
        switch (style.form) {
            case SQUARE: round(g, 0, s, s * 0.12, style.color); round(g, s * 0.13, s * 0.74, s * 0.03, WHITE); width = 0.62; height = 0.46; break;
            case ROUNDED: round(g, 0, s, s * 0.45, style.color); round(g, s * 0.13, s * 0.74, s * 0.24, WHITE); height = 0.42; break;
            case SOFT: round(g, 0, s, s * 0.8, style.color); round(g, s * 0.14, s * 0.72, s * 0.56, WHITE); width = 0.54; height = 0.32; break;
            case RING: {
                // 実物と同じく、番号を入れるときは輪を細くします。
                double ring = numbered ? 0.11 : 0.19;
                circle(g, 0, s, style.color); circle(g, s * ring, s * (1 - ring * 2), WHITE); width = numbered ? 0.6 : 0.42; height = numbered ? 0.44 : 0.36; break;
            }
            case THIN_RING: circle(g, 0, s, style.color); circle(g, s * 0.09, s * 0.82, WHITE); height = 0.38; break;
            case DISC: circle(g, 0, s, style.color); height = 0.5; break;
            case FILLED: round(g, 0, s, s * 0.3, style.color); width = 0.7; height = 0.46; break;
            case PLATE: round(g, 0, s, 0, style.color); width = 0.72; height = 0.46; break;
            case WAVE:
                round(g, 0, s, s * 0.12, style.color); width = 0.76; height = 0.38; middle = 0.42;
                g.setColor(new Color(0x29B7C9)); g.setStroke(new BasicStroke((float) (s * 0.055), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new CubicCurve2D.Double(s * 0.16, s * 0.76, s * 0.4, s * 0.64, s * 0.6, s * 0.88, s * 0.84, s * 0.74)); break;
            case SOTETSU:
                round(g, 0, s, 0, style.color); width = 0.72; height = 0.4; middle = 0.43;
                g.setColor(new Color(0xF28C28)); g.fill(new Rectangle2D.Double(s * 0.12, s * 0.74, s * 0.76, Math.max(1, s * 0.06))); break;
            case TSUKUBA:
                round(g, 0, s, s * 0.12, style.color); round(g, s * 0.06, s * 0.88, s * 0.08, WHITE); round(g, s * 0.1, s * 0.8, s * 0.04, style.color); width = 0.64; height = 0.46; break;
            case TONERI:
                round(g, 0, s, s * 0.06, style.color); round(g, s * 0.1, s * 0.8, 0, WHITE); round(g, s * 0.14, s * 0.72, 0, 0x77BB56); round(g, s * 0.19, s * 0.62, 0, WHITE); width = 0.5; height = 0.4; break;
            case ENODEN: circle(g, 0, s, 0xEFD463); circle(g, s * 0.04, s * 0.92, style.color); circle(g, s * 0.11, s * 0.78, WHITE); width = 0.56; height = 0.34; break;
            case RINKAI: circle(g, 0, s, 0x89C6CB); circle(g, s * (numbered ? 0.08 : 0.14), s * (numbered ? 0.84 : 0.72), style.color); width = numbered ? 0.56 : 0.4; height = 0.44; break;
            case HEXAGON: {
                Path2D path = new Path2D.Double();
                for (int i = 0; i < 6; i++) { double a = Math.PI * i / 3, x = s * (0.5 + 0.5 * Math.cos(a)), y = s * (0.5 + 0.5 * Math.sin(a)); if (i == 0) path.moveTo(x, y); else path.lineTo(x, y); }
                path.closePath(); g.setColor(new Color(style.color)); g.fill(path); height = 0.34; break;
            }
            case FLOWER:
                circle(g, 0, s, style.color);
                for (int i = 0; i < 5; i++) { double a = Math.PI * (2 * i / 5.0 - 0.5), r = s * (numbered ? 0.23 : 0.2); g.setColor(Color.WHITE); g.fill(new Ellipse2D.Double(s / 2 + Math.cos(a) * s * 0.21 - r, s / 2 + Math.sin(a) * s * 0.21 - r, r * 2, r * 2)); }
                circle(g, s * 0.3, s * 0.4, WHITE); width = 0.54; height = 0.32; break;
            case SHINKANSEN: style.train.draw(g, style.color, size); g.dispose(); return image;
            case TRAIN: {
                g.setColor(new Color(style.color));
                g.setStroke(new BasicStroke((float) (s * 0.08), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                g.draw(new Line2D.Double(s * 0.3, s * 0.78, s * 0.17, s)); g.draw(new Line2D.Double(s * 0.7, s * 0.78, s * 0.83, s));
                g.fill(new RoundRectangle2D.Double(s * 0.12, 0, s * 0.76, s * 0.88, s * 0.2, s * 0.2));
                g.setColor(Color.WHITE); g.fill(new RoundRectangle2D.Double(s * 0.19, s * 0.08, s * 0.62, s * 0.52, s * 0.08, s * 0.08));
                double lamp = s * 0.12; g.fill(new Ellipse2D.Double(s * 0.22, s * 0.68, lamp, lamp)); g.fill(new Ellipse2D.Double(s * 0.66, s * 0.68, lamp, lamp));
                width = 0.54; height = 0.38; middle = 0.34; break;
            }
        }
        if (number.isEmpty()) write(g, symbol, style, s / 2, s * middle, s * width, s * height);
        else {
            // 1行のときより縦に広く使い、上に記号、下に番号を置きます。
            double room = height * (style.form == Form.FLOWER ? 1.6 : style.form == Form.TRAIN || style.form == Form.HEXAGON || style.form == Form.WAVE || style.form == Form.SOTETSU ? 1.25 : 1.5), top = middle - room / 2;
            if (symbol.isEmpty()) write(g, number, style, s / 2, s * middle, s * width, s * height);
            else {
                write(g, symbol, style, s / 2, s * (top + room * 0.2), s * width * 0.8, s * room * 0.4);
                write(g, number, style, s / 2, s * (top + room * 0.73), s * width * 0.95, s * room * 0.54);
            }
        }
        g.dispose();
        return image;
    }
    /** 幅widthと高さheightに収まる大きさの文字を、(x, y)を中央にして描きます。 */
    private static void write(Graphics2D g, String value, Style style, double x, double y, double width, double height) {
        if (value.isEmpty()) return;
        Shape text = new Font(Font.SANS_SERIF, Font.BOLD, 100).createGlyphVector(new FontRenderContext(null, true, true), value).getOutline();
        Rectangle2D bounds = text.getBounds2D();
        if (bounds.getWidth() <= 0 || bounds.getHeight() <= 0) return;
        // 縦に長くつぶれて見えないよう、横だけは85%まで狭めて収めます。
        double high = height / Math.max(70, bounds.getHeight()), wide = width / bounds.getWidth();
        double scaleX = Math.min(high, wide), scaleY = Math.min(high, scaleX / 0.85);
        AffineTransform transform = AffineTransform.getTranslateInstance(x, y);
        transform.scale(scaleX, scaleY); transform.translate(-bounds.getCenterX(), -bounds.getCenterY());
        g.setColor(new Color(style.text)); g.fill(transform.createTransformedShape(text));
    }
    private static void circle(Graphics2D g, double at, double size, int rgb) { g.setColor(new Color(rgb)); g.fill(new Ellipse2D.Double(at, at, size, size)); }
    private static void round(Graphics2D g, double at, double size, double arc, int rgb) { g.setColor(new Color(rgb)); g.fill(new RoundRectangle2D.Double(at, at, size, size, arc, arc)); }

    /** 使わなくなった大きさの画像がたまらないよう、古いものから消します。 */
    private static final Map<String, Texture> TEXTURES = new LinkedHashMap<String, Texture>(64, 0.75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Texture> eldest) {
            if (size() <= 400) return false;
            Minecraft.getMinecraft().getTextureManager().deleteTexture(eldest.getValue().location);
            return true;
        }
    };
    private static final class Texture {
        final ResourceLocation location;
        Texture(ResourceLocation location) { this.location = location; }
    }
    /** 今の座標系で、左上が(x, y)、一辺がsizeの記号を描きます。pixelsは画面での一辺のピクセル数です。 */
    static void draw(String symbol, Style style, double x, double y, double size, int pixels) { draw(symbol, "", style, x, y, size, pixels); }
    static void draw(String symbol, String number, Style style, double x, double y, double size, int pixels) {
        TextureManager manager = Minecraft.getMinecraft().getTextureManager();
        String key = symbol + "/" + number + "/" + style.form + "/" + style.train + "/" + style.color + "/" + style.text + "/" + pixels;
        Texture texture = TEXTURES.get(key);
        if (texture == null) {
            texture = new Texture(manager.getDynamicTextureLocation("clientfeatures_route", new DynamicTexture(image(symbol, number, style, pixels))));
            TEXTURES.put(key, texture);
        }
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1, 1, 1, RoutePainter.opacity);
        manager.bindTexture(texture.location);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2d(x, y); GL11.glTexCoord2f(0, 1); GL11.glVertex2d(x, y + size);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2d(x + size, y + size); GL11.glTexCoord2f(1, 0); GL11.glVertex2d(x + size, y);
        GL11.glEnd();
        if (!blend) GL11.glDisable(GL11.GL_BLEND);
    }
    /** GUIの座標で記号を描きます。記号がなければ何もしません。 */
    static void draw(String symbol, Style style, int x, int y, int size) { if (!symbol.isEmpty()) draw(symbol, style, x, y, size, size * guiScale()); }
    /** GUIの座標で、記号と路線名を並べて描きます。記号の高さは11です。 */
    static void label(FontRenderer font, String symbol, Style style, String name, int x, int y, int width, int color) {
        int shift = symbol.isEmpty() ? 0 : 14;
        draw(symbol, style, x, y - 1, 11);
        font.drawStringWithShadow(font.trimStringToWidth(name, width - shift), x + shift, y, color);
    }
    static int guiScale() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null ? 1 : new net.minecraft.client.gui.ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
    }
}
