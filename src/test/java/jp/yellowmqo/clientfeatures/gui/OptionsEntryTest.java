package jp.yellowmqo.clientfeatures.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiOptions;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.junit.Test;
import static org.junit.Assert.*;

public class OptionsEntryTest {
    @Test public void placesEntryBelowResourcePackWithoutOverlapAtDifferentSizes() {
        for (int height : new int[] {240, 270, 404, 480, 720}) {
            GuiOptions screen = new GuiOptions(null, null);
            screen.width = 427; screen.height = height;
            List<GuiButton> buttons = new ArrayList<GuiButton>();
            int left = screen.width / 2 - 155;
            buttons.add(new GuiButton(0, left, height / 6 - 12, 150, 20, "視野"));
            for (int row = 0; row < 5; row++) for (int column = 0; column < 2; column++) {
                buttons.add(new GuiButton(row == 4 && column == 0 ? 105 : 1000 + row * 2 + column,
                    left + column * 160, height / 6 + 42 + row * 24, 150, 20, "既存の設定"));
            }
            GuiButton resource = buttons.get(9);
            GuiButton done = new GuiButton(200, screen.width / 2 - 100, height / 6 + 168, 200, 20, "完了");
            buttons.add(done);
            new OptionsEntry().initialize(new GuiScreenEvent.InitGuiEvent.Post(screen, buttons));
            GuiButton entry = buttons.get(buttons.size() - 1);
            assertEquals(resource.xPosition, entry.xPosition);
            assertEquals(resource.yPosition + 24, entry.yPosition);
            assertTrue(done.yPosition >= entry.yPosition + 24);
            for (GuiButton a : buttons) {
                assertTrue(a.yPosition >= 0);
                assertTrue(a.yPosition + a.height <= height);
                for (GuiButton b : buttons) if (a != b) assertFalse("ボタンが重なっています",
                    a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition
                    && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
            }
        }
    }
}
