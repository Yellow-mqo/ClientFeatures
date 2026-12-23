package jp.yellowmqo.clientfeatures.rtm;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

/** オフセット画面の専用カメラで見ている間に、HUD・自分の体・手持ちのアイテムを隠します。 */
public final class RtmOffsetOverlay {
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
}
