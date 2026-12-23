package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiOptions;
import net.minecraftforge.client.event.GuiScreenEvent;

public final class OptionsEntry {
    private static final class EntryButton extends GuiButton {
        EntryButton(int id, int x, int y) { super(id, x, y, 150, 20, "Client Features"); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @SuppressWarnings("unchecked")
    public void initialize(GuiScreenEvent.InitGuiEvent.Post event) {
        if (event.gui instanceof GuiControls) {
            JapaneseKeyboardPanel.placeOptions((GuiControls) event.gui, event.buttonList);
            return;
        }
        if (!(event.gui instanceof GuiOptions)) return;
        GuiButton resource = null;
        GuiButton done = null;
        int id = 7300;
        for (Object object : event.buttonList) {
            GuiButton button = (GuiButton) object;
            if (button.id == 105) resource = button;
            if (button.id == 200) done = button;
        }
        boolean used;
        do {
            used = false;
            for (Object object : event.buttonList) if (((GuiButton) object).id == id) { id++; used = true; break; }
        } while (used);
        int resourceY = resource == null ? event.gui.height / 6 + 138 : resource.yPosition;
        int rowY = resourceY + 24;
        int doneY = Math.max(done == null ? rowY + 26 : done.yPosition, rowY + 26);
        int shift = Math.max(0, doneY + 28 - event.gui.height);
        // 小さい画面では上段との空白を詰め、追加行と完了ボタンを画面内に収めます。
        if (shift > 0) for (Object object : event.buttonList) {
            GuiButton button = (GuiButton) object;
            if (button != done && button.yPosition >= resourceY - 96) button.yPosition -= shift;
        }
        if (done != null) done.yPosition = doneY - shift;
        event.buttonList.add(new EntryButton(id, resource == null ? event.gui.width / 2 - 155 : resource.xPosition, rowY - shift));
    }

    @SubscribeEvent public void clicked(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.gui instanceof GuiOptions && event.button instanceof EntryButton) {
            event.setCanceled(true);
            Minecraft.getMinecraft().displayGuiScreen(new FeatureScreen(event.gui));
        }
    }
}

