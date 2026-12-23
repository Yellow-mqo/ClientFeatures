package jp.yellowmqo.clientfeatures.chat;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

public final class ChatClient {
    /** 上移動の前の、チャットログの描画位置です。他のMODがイベントで動かした分も含みます。まだ描いていなければ標準の位置です。 */
    private static int chatX, chatY, chatHeight = -1;
    public static int chatX() { return chatX; }
    public static int chatY(int height) { return chatHeight == height ? chatY : height - 48; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onChat(RenderGameOverlayEvent.Chat event) {
        chatX = event.posX; chatY = event.posY; chatHeight = event.resolution.getScaledHeight();
        if (!DriverContext.shouldShift()) { Hooks.update(0, 1); return; }
        int shift = Math.min(ChatLayout.logOffset(), Math.max(0, event.posY - 12));
        event.posY -= shift;
        Hooks.update(shift, event.resolution.getScaleFactor());
    }
}
