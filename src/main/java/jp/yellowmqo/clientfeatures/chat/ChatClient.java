package jp.yellowmqo.clientfeatures.chat;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

public final class ChatClient {
    /** オフセット画面の専用カメラで見ている間は、照準やホットバーがモデルに重ならないようHUDを隠します。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onOverlay(RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !RtmOffsetHandles.cameraActive()) return;
        event.setCanceled(true);
        // 取り消すとGuiIngameForgeは画面用の行列を整える前に戻るため、ここで代わりに整えます。
        // 整えないと、開いている画面の部品がワールド描画の行列のまま描かれ、表示範囲の外に出て見えなくなります。
        net.minecraft.client.Minecraft.getMinecraft().entityRenderer.setupOverlayRendering();
    }

    /** 専用カメラで見ている間は、自分の体と手持ちのアイテムを描きません。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPlayer(net.minecraftforge.client.event.RenderPlayerEvent.Pre event) {
        if (RtmOffsetHandles.cameraActive() && event.entityPlayer == net.minecraft.client.Minecraft.getMinecraft().thePlayer) event.setCanceled(true);
    }

    /** 専用カメラで見ている間は、一人称の腕と手持ちのアイテムを描きません。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (RtmOffsetHandles.cameraActive()) event.setCanceled(true);
    }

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
