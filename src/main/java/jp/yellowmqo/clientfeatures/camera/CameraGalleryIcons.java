package jp.yellowmqo.clientfeatures.camera;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

// ギャラリーのアイコンです。GUI倍率に合わせた実際の画素数で描くため、どの倍率でも輪郭がなめらかです。
final class CameraGalleryIcons {
    /** バツ印、丸の中のi、左右のくの字、重なった2枚(連写のまとまり)です。 */
    enum Icon { CLOSE, INFO, PREVIOUS, NEXT, SERIES }

    private final Map<Integer, CameraGalleryPicture> pictures = new HashMap<Integer, CameraGalleryPicture>();

    /** 一辺24の座標で描いた形を、一辺sizeの画素にします。色は白だけで、形は不透明度で表します。 */
    static int[] paint(Icon icon, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.scale(size / 24.0, size / 24.0);
            g.setColor(Color.WHITE);
            Path2D.Double path = new Path2D.Double();
            switch (icon) {
                case CLOSE:
                    path.moveTo(5, 5); path.lineTo(19, 19); path.moveTo(19, 5); path.lineTo(5, 19);
                    g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(path);
                    break;
                case PREVIOUS:
                case NEXT:
                    double back = icon == Icon.NEXT ? 8.5 : 15.5, tip = 24 - back;
                    path.moveTo(back, 4); path.lineTo(tip, 12); path.lineTo(back, 20);
                    g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(path);
                    break;
                case INFO:
                    g.setStroke(new BasicStroke(2.2F));
                    g.draw(new Ellipse2D.Double(2.1, 2.1, 19.8, 19.8));
                    g.fill(new Ellipse2D.Double(10.5, 5.3, 3, 3));
                    g.fill(new RoundRectangle2D.Double(10.6, 9.6, 2.8, 9.2, 2.8, 2.8));
                    break;
                default:
                    // 後ろの枠を描き、手前の四角の周りを抜いてから手前を塗ります。
                    g.setStroke(new BasicStroke(2.2F));
                    g.draw(new RoundRectangle2D.Double(3.1, 3.1, 13, 13, 3, 3));
                    g.setComposite(AlphaComposite.Clear);
                    g.fill(new RoundRectangle2D.Double(6.5, 6.5, 17.5, 17.5, 5, 5));
                    g.setComposite(AlphaComposite.SrcOver);
                    g.fill(new RoundRectangle2D.Double(8.5, 8.5, 13.5, 13.5, 3, 3));
                    break;
            }
        } finally { g.dispose(); }
        int[] pixels = image.getRGB(0, 0, size, size, null, 0, size);
        // 補間したときに輪郭が黒ずまないよう、透明な所の色も白にします。
        for (int i = 0; i < pixels.length; i++) pixels[i] |= 0xFFFFFF;
        return pixels;
    }

    /** GUIの座標(x, y)に、一辺sizeで影を付けて描きます。factorはGUI倍率です。 */
    void draw(Icon icon, int x, int y, int size, int factor, int color) {
        int actual = size * factor, key = icon.ordinal() << 16 | actual;
        CameraGalleryPicture picture = pictures.get(key);
        if (picture == null) pictures.put(key, picture = new CameraGalleryPicture(paint(icon, actual), actual, actual));
        double shadow = Math.max(1, factor / 2) / (double) factor;
        picture.draw(x + shadow, y + shadow, size, size, 0x90000000);
        picture.draw(x, y, size, size, color);
    }

    void release() {
        for (CameraGalleryPicture picture : pictures.values()) picture.delete();
        pictures.clear();
    }
}
