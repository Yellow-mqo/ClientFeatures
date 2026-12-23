package jp.yellowmqo.clientfeatures.gui;

import net.minecraft.client.Minecraft;
import cpw.mods.fml.client.config.GuiButtonExt;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL11;

// 各設定の右端に置く復元ボタンです。文字フォントに依存せず戻す矢印を描きます。
public final class SettingResetButton extends GuiButtonExt {
    public final int setting;
    public SettingResetButton(int setting, int x, int y, int height) {
        super(10000 + setting, x, y, 20, height, ""); this.setting = setting;
    }
    public boolean contains(int x, int y) { return visible && x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height; }
    @Override public void drawButton(Minecraft minecraft, int x, int y) {
        super.drawButton(minecraft, x, y);
        if (!visible) return;
        float left = xPosition + (width - 12) / 2.0F, top = yPosition + (height - 12) / 2.0F;
        int color = enabled ? contains(x, y) ? 0xFFECECEC : 0xFFC7C7C7 : 0xFF666666;
        int scale = new ScaledResolution(minecraft, minecraft.displayWidth, minecraft.displayHeight).getScaleFactor();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_HINT_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_LINE_SMOOTH); GL11.glHint(GL11.GL_LINE_SMOOTH_HINT, GL11.GL_NICEST);
            // 線幅もGUIの倍率に合わせ、円の内側と矢じりの隙間を保ちます。
            GL11.glLineWidth(1.35F * scale);
            GL11.glColor4f((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, 1);
            GL11.glBegin(GL11.GL_LINE_STRIP);
            for (int segment = 0; segment <= 48; segment++) {
                double angle = Math.toRadians(-155 + 310.0 * segment / 48);
                GL11.glVertex2d(left + 5.8 + Math.cos(angle) * 4.65, top + 6.5 + Math.sin(angle) * 4.65);
            }
            GL11.glEnd();
            double tipX = left + 5.8 + Math.cos(Math.toRadians(-155)) * 4.65;
            double tipY = top + 6.5 + Math.sin(Math.toRadians(-155)) * 4.65;
            // 矢じりは塗りつぶさず、円弧と同じ細い線の開いた形にします。
            GL11.glBegin(GL11.GL_LINE_STRIP);
            GL11.glVertex2d(tipX, top + 0.8); GL11.glVertex2d(tipX, tipY); GL11.glVertex2d(left + 5.3, tipY);
            GL11.glEnd();
        } finally { GL11.glPopAttrib(); }
    }
}
