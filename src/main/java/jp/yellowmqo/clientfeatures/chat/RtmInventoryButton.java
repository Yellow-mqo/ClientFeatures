package jp.yellowmqo.clientfeatures.chat;

import java.lang.reflect.Field;
import java.util.List;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C16PacketClientStatus;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.apache.logging.log4j.LogManager;

public final class RtmInventoryButton {
    private static final Field BUTTONS = ReflectionHelper.findField(GuiScreen.class, "buttonList", "field_146292_n");
    private static final Field LEFT = ReflectionHelper.findField(GuiContainer.class, "guiLeft", "field_147003_i");
    private static final Field TOP = ReflectionHelper.findField(GuiContainer.class, "guiTop", "field_147009_r");
    private static final Field WIDTH = ReflectionHelper.findField(GuiContainer.class, "xSize", "field_146999_f");
    private static final Field HEIGHT = ReflectionHelper.findField(GuiContainer.class, "ySize", "field_147000_g");
    private static final int BUTTON_WIDTH = 54, BUTTON_HEIGHT = 20;
    private final GuiButton button = new GuiButton(-1000, 0, 0, BUTTON_WIDTH, BUTTON_HEIGHT, "");
    private GuiContainer pending;

    @SubscribeEvent public void position(GuiScreenEvent.DrawScreenEvent.Pre event) throws IllegalAccessException {
        boolean train = RtmInventory.isTrainInventory(event.gui);
        if (!train && !(event.gui instanceof GuiContainerCreative)) return;
        Minecraft mc = Minecraft.getMinecraft();
        List<GuiButton> buttons = buttons(event.gui);
        if (!RtmInventory.canSwitch(mc)) {
            buttons.remove(button);
            return;
        }

        // 列車操作パネルはタブを変更するとボタン一覧を作り直します。
        if (!buttons.contains(button)) buttons.add(button);
        button.displayString = train ? "持ち物" : "列車操作";
        button.enabled = pending == null && mc.thePlayer.inventory.getItemStack() == null;
        int left = LEFT.getInt(event.gui), top = TOP.getInt(event.gui);
        int panelWidth = WIDTH.getInt(event.gui), panelBottom = top + HEIGHT.getInt(event.gui);
        if (train) {
            positionTrainButton(button, left + panelWidth / 2, panelBottom, event.gui.height);
            return;
        }
        int right = left + panelWidth + 4;
        button.xPosition = right;
        button.yPosition = top;
        if (right + BUTTON_WIDTH + 2 > event.gui.width) {
            // タブの外側に置ける高さを使い、幅が足りない場合にもスロットを覆いません。
            int below = panelBottom + 30;
            int above = top - 30 - BUTTON_HEIGHT;
            if (below + BUTTON_HEIGHT <= event.gui.height || above >= 0) {
                button.xPosition = (event.gui.width - BUTTON_WIDTH) / 2;
                button.yPosition = below + BUTTON_HEIGHT <= event.gui.height ? below : above;
            } else {
                button.xPosition = left - BUTTON_WIDTH - 4;
            }
        }
    }

    static void positionTrainButton(GuiButton button, int panelCenter, int panelBottom, int screenHeight) {
        // 右側のドアスイッチを避け、下のタブより外側に置きます。
        int belowTabs = panelBottom + 30;
        if (belowTabs + button.height + 2 <= screenHeight) {
            button.xPosition = panelCenter - button.width / 2;
            button.yPosition = belowTabs;
        } else {
            button.xPosition = 4;
            button.yPosition = screenHeight - button.height - 4;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<GuiButton> buttons(GuiScreen screen) throws IllegalAccessException {
        return (List<GuiButton>) BUTTONS.get(screen);
    }

    @SubscribeEvent public void click(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.button != button) return;
        event.setCanceled(true);
        Minecraft mc = Minecraft.getMinecraft();
        if (RtmInventory.canSwitch(mc) && mc.thePlayer.inventory.getItemStack() == null) {
            // クリック処理が元のコンテナーを使い終えてから画面を切り替えます。
            button.func_146113_a(mc.getSoundHandler());
            pending = (GuiContainer) event.gui;
        }
    }

    @SubscribeEvent public void switchInventory(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pending == null) return;
        GuiContainer previous = pending;
        pending = null;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != previous || !RtmInventory.canSwitch(mc) || mc.thePlayer.inventory.getItemStack() != null) return;
        if (RtmInventory.isTrainInventory(previous)) {
            mc.getNetHandler().addToSendQueue(new C0DPacketCloseWindow(previous.inventorySlots.windowId));
            mc.getNetHandler().addToSendQueue(new C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT));
            mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
        } else {
            try { RtmInventory.request(mc.thePlayer); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
                String message = "列車操作パネルを開けませんでした";
                mc.thePlayer.addChatMessage(new ChatComponentText(message));
                LogManager.getLogger("ClientFeatures/RTM Tools").warn(message, exception);
            }
        }
    }
}
