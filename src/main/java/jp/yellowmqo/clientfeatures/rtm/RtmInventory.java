package jp.yellowmqo.clientfeatures.rtm;

import jp.yellowmqo.clientfeatures.chat.DriverContext;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;

public final class RtmInventory {
    private RtmInventory() {}

    static boolean canSwitch(Minecraft mc) {
        return RtmToolsSettings.enabled && RtmToolsSettings.creativeInventory && mc.thePlayer != null
            && mc.playerController != null && mc.playerController.isInCreativeMode()
            && DriverContext.isDriverMount(mc.thePlayer.ridingEntity);
    }

    public static boolean creativeShortcut(Minecraft mc) {
        return canSwitch(mc) && GuiScreen.isCtrlKeyDown();
    }

    public static boolean trainInventoryKeyDown(KeyBinding key) {
        // この組み合わせではRTMに入力を消費させず、Minecraft標準の処理に渡します。
        return key.getIsKeyPressed() && !creativeShortcut(Minecraft.getMinecraft());
    }

    public static void request(EntityPlayer player) throws ReflectiveOperationException {
        // RTMのインベントリキーと同じ要求を送り、サーバーが開くコンテナーを使います。
        Class<?> rtm = Class.forName("jp.ngt.rtm.RTMCore");
        Class<?> packet = Class.forName("jp.ngt.rtm.network.PacketRTMKey");
        IMessage request = (IMessage) packet.getConstructor(EntityPlayer.class, byte.class, String.class)
            .newInstance(player, (byte) 4, "");
        SimpleNetworkWrapper network = (SimpleNetworkWrapper) rtm.getField("NETWORK_WRAPPER").get(null);
        network.sendToServer(request);
    }

    public static boolean isTrainInventory(GuiScreen screen) {
        for (Class<?> type = screen == null ? null : screen.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals("jp.ngt.rtm.gui.GuiTrainControlPanel")) return true;
        }
        return false;
    }
}
