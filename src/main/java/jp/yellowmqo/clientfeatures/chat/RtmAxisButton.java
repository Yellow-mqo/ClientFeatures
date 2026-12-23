package jp.yellowmqo.clientfeatures.chat;

import cpw.mods.fml.client.config.GuiButtonExt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.GL11;

/**
 * RTMオフセット画面で、操作の種類と軸をまとめて選ぶ、絵のボタンです。
 * 文字の代わりに、地球(ワールド軸)・立方体(モデル軸)・広がる四角(大きさ)の白い線画を描きます。
 * 操作中のボタンは、標準のボタンと同じく押せない(へこんだ)見た目にします(呼び出し側がenabledをfalseにします)。
 */
final class RtmAxisButton extends GuiButtonExt {
    /** 絵の大きさ(GUI px)です。高さ20のボタンの枠の内側に収めます。 */
    static final int ICON = 16;
    /** 描く絵の種類です。 */
    static final int GLOBE = 0, CUBE = 1, SCALE = 2;
    private static final DynamicTexture[] TEXTURES = new DynamicTexture[3];

    final int icon;
    /** ワールド軸のボタンならtrueです。 */
    final boolean world;

    RtmAxisButton(int id, int x, int y, int width, int icon) {
        super(id, x, y, width, 20, "");
        this.icon = icon;
        this.world = icon == GLOBE;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!visible) return;
        super.drawButton(mc, mouseX, mouseY);
        drawIcon();
    }

    private void drawIcon() {
        DynamicTexture texture = texture(icon);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
        // 大きく描いた絵を縮小するため、線形補間で滑らかにします。
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        // 押せないボタンの文字(0xA0A0A0)と同じ明るさまで落とします。
        float shade = enabled ? 1 : 0xA0 / (float) 0xF0;
        GL11.glColor4f(shade, shade, shade, 1);
        double left = xPosition + (width - ICON) / 2.0, top = yPosition + (height - ICON) / 2.0;
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(left, top + ICON, zLevel, 0, 1);
        tessellator.addVertexWithUV(left + ICON, top + ICON, zLevel, 1, 1);
        tessellator.addVertexWithUV(left + ICON, top, zLevel, 1, 0);
        tessellator.addVertexWithUV(left, top, zLevel, 0, 0);
        tessellator.draw();
        GL11.glColor4f(1, 1, 1, 1);
    }

    private static DynamicTexture texture(int icon) {
        if (TEXTURES[icon] == null) {
            TEXTURES[icon] = new DynamicTexture(icon == GLOBE ? RtmAxisIcons.globe(RtmAxisIcons.SIZE)
                : icon == CUBE ? RtmAxisIcons.cube(RtmAxisIcons.SIZE) : RtmAxisIcons.scale(RtmAxisIcons.SIZE));
        }
        return TEXTURES[icon];
    }

}
