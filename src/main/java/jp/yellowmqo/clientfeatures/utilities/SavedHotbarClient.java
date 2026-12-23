package jp.yellowmqo.clientfeatures.utilities;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraftforge.client.event.GuiOpenEvent;

/** 標準のクリエイティブ画面を、保存したホットバーのタブを加えた画面に差し替えます。 */
public final class SavedHotbarClient {
    /**
     * 他のMODが独自の画面へ差し替えた場合は、その画面を優先して何もしません。
     * 標準の画面そのもの(継承した画面ではないもの)を開くときだけ差し替えます。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void opening(GuiOpenEvent event) {
        if (event.isCanceled() || event.gui == null || event.gui.getClass() != GuiContainerCreative.class || !Utilities.savedHotbarsActive()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.thePlayer == null) return;
        event.gui = new SavedHotbarScreen(minecraft.thePlayer, SavedHotbars.current());
    }

}
