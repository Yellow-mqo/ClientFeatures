package jp.yellowmqo.clientfeatures.rtm;

import jp.yellowmqo.clientfeatures.chat.DriverContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.opengl.GL11;

public final class RtmGui {
    private RtmGui() {}
    public static void drawPanel(GuiScreen screen, int x, int y, int u, int v, int width, int height) {
        int inset = panelInset();
        if (inset == 0) {
            screen.drawTexturedModalRect(x, y, u, v, width, height);
            return;
        }
        // タブのアイテム描画で変わった透過状態に左右されず、角の外側を透かします。
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            // 先頭の透明な1 pxを飛ばし、同じ画面位置に右端・下端の枠まで描きます。
            screen.drawTexturedModalRect(x + inset, y + inset, u + inset, v + inset, width, height);
        } finally { GL11.glPopAttrib(); }
    }
    /** 機能タブのカスタムボタンをページに分けます。タブの切り替えごとにRTMから呼ばれます。 */
    public static void pageCustomButtons(GuiScreen screen, java.util.List<?> buttons) { RtmButtonPages.apply(screen, buttons); }
    static int panelInset() { return RtmToolsSettings.enabled && RtmToolsSettings.inventoryAlignment ? 1 : 0; }

    public static int hudView(GameSettings settings) {
        Minecraft mc = Minecraft.getMinecraft();
        return hudView(settings.thirdPersonView, mc.thePlayer == null ? null : mc.thePlayer.ridingEntity);
    }

    static int hudView(int view, Object mount) {
        return RtmToolsSettings.enabled && RtmToolsSettings.thirdPersonCab && DriverContext.isDriverMount(mount) ? 0 : view;
    }
}
