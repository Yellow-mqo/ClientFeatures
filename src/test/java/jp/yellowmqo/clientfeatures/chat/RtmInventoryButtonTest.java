package jp.yellowmqo.clientfeatures.chat;

import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

public class RtmInventoryButtonTest {
    @Test public void placesTheTrainButtonBelowTheTabsWhenSpaceAllows() {
        GuiButton button = new GuiButton(0, 0, 0, 54, 20, "持ち物");
        RtmInventoryButton.positionTrainButton(button, 240, 218, 270);
        assertEquals(213, button.xPosition);
        assertEquals(248, button.yPosition);
    }

    @Test public void usesTheLeftMarginWhenThePanelFillsTheAvailableHeight() {
        GuiButton button = new GuiButton(0, 0, 0, 54, 20, "持ち物");
        RtmInventoryButton.positionTrainButton(button, 160, 203, 240);
        assertEquals(4, button.xPosition);
        assertEquals(216, button.yPosition);
    }
}
