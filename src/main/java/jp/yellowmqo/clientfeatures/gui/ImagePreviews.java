package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import jp.yellowmqo.clientfeatures.core.StartupAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

public final class ImagePreviews implements AutoCloseable {
    private final ExecutorService loader = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "DawnCanvas-Preview"); thread.setDaemon(true); return thread;
    });
    private final Slot[] slots = {new Slot(), new Slot()};

    public void draw(String[] paths, int x, int y, int width, int height) {
        int columnWidth = (width - 10) / 2;
        for (int i = 0; i < slots.length; i++) {
            slots[i].update(paths[i].trim(), i == 1);
            slots[i].draw(i == 0 ? "中央ロゴ" : "右下ロゴ", x + i * (columnWidth + 10), y, columnWidth, height);
        }
    }
    @Override public void close() {
        loader.shutdownNow();
        for (Slot slot : slots) slot.release();
    }

    private static PreviewImage load(String filename, boolean forge) throws IOException {
        InputStream input;
        if (filename.isEmpty()) {
            input = forge ? StartupAssets.class.getClassLoader().getResourceAsStream("assets/fml/textures/gui/forge.gif")
                : Minecraft.getMinecraft().mcDefaultResourcePack.getInputStream(new ResourceLocation("textures/gui/title/mojang.png"));
        } else input = StartupAssets.preview(filename);
        return PreviewImage.decode(input, forge);
    }

    private final class Slot {
        private String filename;
        private String error = "";
        private Future<PreviewImage> pending;
        private PreviewImage image;
        private DynamicTexture texture;
        private int frame = -1;
        private long changed, started;
        private boolean submitted;

        void update(String value, boolean forge) {
            long now = System.nanoTime() / 1000000;
            if (!value.equals(filename)) {
                release(); filename = value; changed = now; submitted = false; error = "";
            }
            if (!submitted && now - changed >= 300) {
                final String requested = value;
                pending = loader.submit(() -> load(requested, forge)); submitted = true;
            }
            if (pending != null && pending.isDone()) {
                try { image = pending.get(); started = now; }
                catch (Exception exception) {
                    Throwable cause = exception.getCause();
                    error = cause instanceof IOException ? cause.getMessage() : "画像を読み込めません";
                }
                pending = null;
            }
        }

        void draw(String title, int x, int y, int width, int height) {
            FontRenderer font = Minecraft.getMinecraft().fontRenderer;
            font.drawString(title + (filename.isEmpty() ? " (既定)" : ""), x, y, 0xFFFFFF);
            int top = y + 13, areaHeight = height - 28;
            for (int cy = 0; cy < areaHeight; cy += 8) for (int cx = 0; cx < width; cx += 8) {
                Gui.drawRect(x + cx, top + cy, x + Math.min(width, cx + 8), top + Math.min(areaHeight, cy + 8),
                    ((cx / 8 + cy / 8) & 1) == 0 ? 0xFF333333 : 0xFF555555);
            }
            if (image == null) {
                String message = error.isEmpty() ? "読み込み中..." : error;
                font.drawString(font.trimStringToWidth(message, width - 8), x + 4, top + Math.max(0, (areaHeight - 9) / 2), 0xFFFFFF);
                if (!error.isEmpty()) font.drawString("プレビューを表示できません", x, y + height - 10, 0xFFAAAA);
                return;
            }
            int current = image.frameAt(System.nanoTime() / 1000000 - started);
            if (texture == null) texture = new DynamicTexture(image.width, image.height);
            if (current != frame) {
                image.copyFrame(current, texture.getTextureData()); texture.updateDynamicTexture(); frame = current;
            }
            int[] fit = PreviewLayout.fit(image.width, image.height, x, top, width, areaHeight);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            Gui.func_152125_a(fit[0], fit[1], 0, 0, image.width, image.height, fit[2], fit[3], image.width, image.height);
            GL11.glDisable(GL11.GL_BLEND);
            String detail = image.width + " x " + image.height + (image.frameCount() > 1 ? " / " + image.frameCount() + "コマ" : "");
            font.drawString(font.trimStringToWidth(detail, width), x, y + height - 10, 0xAAAAAA);
        }

        void release() {
            if (pending != null) { pending.cancel(true); pending = null; }
            if (texture != null) { texture.deleteGlTexture(); texture = null; }
            image = null; frame = -1;
        }
    }
}
