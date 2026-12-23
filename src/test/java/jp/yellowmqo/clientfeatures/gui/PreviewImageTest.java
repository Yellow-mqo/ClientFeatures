package jp.yellowmqo.clientfeatures.gui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.IIOImage;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewImageTest {
    @Test public void pngPreservesDimensionsAndTransparency() throws Exception {
        BufferedImage source = solid(17, 9, 0x80123456);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(source, "png", output);
        PreviewImage image = PreviewImage.decode(new ByteArrayInputStream(output.toByteArray()), true);
        assertEquals(17, image.width); assertEquals(9, image.height); assertEquals(1, image.frameCount());
        int[] pixels = new int[17 * 9]; image.copyFrame(0, pixels);
        assertEquals(0x80123456, pixels[0]);
        assertEquals(0, image.frameAt(10000));
    }

    @Test public void gifCombinesPartialFramesRestoresPreviousAndLoopsAtStartupSpeed() throws Exception {
        byte[] gif = animated();
        PreviewImage image = PreviewImage.decode(new ByteArrayInputStream(gif), true);
        assertEquals(4, image.width); assertEquals(4, image.height); assertEquals(3, image.frameCount());
        int[] pixels = new int[16];
        image.copyFrame(1, pixels);
        assertEquals(0x00FF00, pixels[5] & 0xFFFFFF);
        image.copyFrame(2, pixels);
        assertEquals(0xFF0000, pixels[5] & 0xFFFFFF);
        assertEquals(0x0000FF, pixels[15] & 0xFFFFFF);
        assertEquals(0, image.frameAt(99)); assertEquals(1, image.frameAt(100));
        assertEquals(2, image.frameAt(200)); assertEquals(0, image.frameAt(300));
        assertEquals(1, PreviewImage.decode(new ByteArrayInputStream(gif), false).frameCount());
    }

    @Test public void rejectsMissingCorruptAndOversizedImages() throws Exception {
        for (byte[] bytes : new byte[][] {null, new byte[] {1, 2, 3}}) {
            try { PreviewImage.decode(bytes == null ? null : new ByteArrayInputStream(bytes), true); fail(); }
            catch (IOException expected) { /* 読み込み失敗は設定画面で表示できる形で返します。 */ }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(solid(2049, 1, 0), "png", output);
        try { PreviewImage.decode(new ByteArrayInputStream(output.toByteArray()), false); fail(); }
        catch (IOException expected) { /* 画像を展開する前に寸法を制限します。 */ }
    }

    private byte[] animated() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(output)) {
            writer.setOutput(stream); writer.prepareWriteSequence(null);
            frame(writer, solid(4, 4, 0xFFFF0000), 0, 0, "doNotDispose");
            frame(writer, solid(1, 1, 0xFF00FF00), 1, 1, "restoreToPrevious");
            frame(writer, solid(1, 1, 0xFF0000FF), 3, 3, "doNotDispose");
            writer.endWriteSequence();
        } finally { writer.dispose(); }
        return output.toByteArray();
    }
    private void frame(ImageWriter writer, BufferedImage image, int x, int y, String disposal) throws Exception {
        IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), writer.getDefaultWriteParam());
        IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree("javax_imageio_gif_image_1.0");
        IIOMetadataNode descriptor = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
        descriptor.setAttribute("imageLeftPosition", Integer.toString(x)); descriptor.setAttribute("imageTopPosition", Integer.toString(y));
        IIOMetadataNode control = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
        control.setAttribute("disposalMethod", disposal); control.setAttribute("delayTime", "10");
        metadata.setFromTree("javax_imageio_gif_image_1.0", root);
        writer.writeToSequence(new IIOImage(image, null, metadata), writer.getDefaultWriteParam());
    }
    private BufferedImage solid(int width, int height, int color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, color);
        return image;
    }
}
