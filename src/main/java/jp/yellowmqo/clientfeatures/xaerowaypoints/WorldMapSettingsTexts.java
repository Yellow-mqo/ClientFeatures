package jp.yellowmqo.clientfeatures.xaerowaypoints;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraftforge.client.event.GuiScreenEvent;

/** 全画面地図の設定画面のうち、翻訳の表を使わずに書かれた英語を日本語にします。 */
public final class WorldMapSettingsTexts {
    static final String SCREEN = "xaero.map.gui.GuiWorldMapSettings", FIELD = "screenTitle";
    static final String TITLE = "Xaero's World Map Settings", MINIMAP = "Minimap Settings";
    private boolean broken;

    @SubscribeEvent @SuppressWarnings("unchecked") public void init(GuiScreenEvent.InitGuiEvent.Post event) {
        if (broken || !SCREEN.equals(event.gui.getClass().getName()) || !XaeroWaypoints.japaneseActive()) return;
        try { translate(event.gui, event.buttonList); }
        catch (ReflectiveOperationException | RuntimeException exception) {
            broken = true;
            System.err.println("[XaeroWaypoints] 全画面地図の設定の題名を日本語にできません: " + exception);
        }
    }
    /** 元の英語と同じときだけ置き換えます。題名は画面を開くたびにXaeroが英語で入れ直します。 */
    static void translate(Object screen, List<GuiButton> buttons) throws ReflectiveOperationException {
        for (GuiButton button : buttons) if (MINIMAP.equals(button.displayString)) button.displayString = "ミニマップの設定";
        for (Class<?> type = screen.getClass(); type != null; type = type.getSuperclass()) for (Field field : type.getDeclaredFields()) {
            if (!field.getName().equals(FIELD)) continue;
            field.setAccessible(true);
            if (TITLE.equals(field.get(screen))) field.set(screen, "全画面地図の設定");
            return;
        }
        throw new NoSuchFieldException(FIELD);
    }
}
