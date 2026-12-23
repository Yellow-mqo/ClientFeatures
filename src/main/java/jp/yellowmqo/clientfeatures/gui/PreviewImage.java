package jp.yellowmqo.clientfeatures.gui;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import org.w3c.dom.Node;

// 描画処理から分離し、画像の読み込みを別スレッドで実行します。
public final class PreviewImage {
    public final int width, height;
    private final int[][] frames;
    private PreviewImage(int width, int height, int[][] frames) {
        this.width = width; this.height = height; this.frames = frames;
    }
    public int frameCount() { return frames.length; }
    public int frameAt(long elapsedMillis) { return (int) (Math.max(0, elapsedMillis) / 100 % frames.length); }
    public void copyFrame(int index, int[] destination) { System.arraycopy(frames[index], 0, destination, 0, width * height); }

    public static PreviewImage decode(InputStream input, boolean animate) throws IOException {
        if (input == null) throw new IOException("ファイルが見つかりません");
        try (InputStream source = input; ImageInputStream stream = ImageIO.createImageInputStream(source)) {
            java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("画像を読み込めません");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                boolean gif = reader.getFormatName().equalsIgnoreCase("gif");
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (gif) {
                    Node logical = find(tree(reader.getStreamMetadata(), "javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
                    width = attribute(logical, "logicalScreenWidth", width);
                    height = attribute(logical, "logicalScreenHeight", height);
                }
                int count = animate && gif ? reader.getNumImages(true) : 1;
                if (width < 1 || height < 1 || width > 2048 || height > 2048 || count < 1 || count > 256
                        || (long) width * height * count > 16 * 1024 * 1024) throw new IOException("プレビューの画像容量が大きすぎます");
                BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                int[][] frames = new int[count][];
                for (int i = 0; i < count; i++) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("読み込みを中止しました");
                    Node metadata = gif ? tree(reader.getImageMetadata(i), "javax_imageio_gif_image_1.0") : null;
                    Node descriptor = find(metadata, "ImageDescriptor");
                    Node control = find(metadata, "GraphicControlExtension");
                    int x = attribute(descriptor, "imageLeftPosition", 0), y = attribute(descriptor, "imageTopPosition", 0);
                    String disposal = text(control, "disposalMethod", "none");
                    BufferedImage previous = null;
                    if (disposal.equals("restoreToPrevious")) {
                        previous = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                        Graphics2D backup = previous.createGraphics(); backup.drawImage(canvas, 0, 0, null); backup.dispose();
                    }
                    if (reader.getWidth(i) > 2048 || reader.getHeight(i) > 2048) throw new IOException("画像サイズが大きすぎます");
                    BufferedImage frame = reader.read(i);
                    Graphics2D graphics = canvas.createGraphics();
                    graphics.drawImage(frame, x, y, null); graphics.dispose();
                    frames[i] = canvas.getRGB(0, 0, width, height, null, 0, width);
                    if (disposal.equals("restoreToBackgroundColor")) {
                        graphics = canvas.createGraphics(); graphics.setComposite(AlphaComposite.Clear);
                        graphics.fillRect(x, y, frame.getWidth(), frame.getHeight()); graphics.dispose();
                    } else if (previous != null) { canvas.flush(); canvas = previous; }
                    frame.flush();
                }
                canvas.flush();
                return new PreviewImage(width, height, frames);
            } finally { reader.dispose(); }
        }
    }
    private static Node tree(IIOMetadata metadata, String format) { return metadata == null ? null : metadata.getAsTree(format); }
    private static Node find(Node node, String name) {
        if (node == null || node.getNodeName().equals(name)) return node;
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            Node match = find(child, name); if (match != null) return match;
        }
        return null;
    }
    private static String text(Node node, String key, String fallback) {
        Node attribute = node == null || node.getAttributes() == null ? null : node.getAttributes().getNamedItem(key);
        return attribute == null ? fallback : attribute.getNodeValue();
    }
    private static int attribute(Node node, String key, int fallback) { return Integer.parseInt(text(node, key, Integer.toString(fallback))); }
}
