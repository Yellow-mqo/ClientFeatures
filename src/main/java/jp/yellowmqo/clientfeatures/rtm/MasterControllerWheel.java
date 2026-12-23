package jp.yellowmqo.clientfeatures.rtm;

import jp.yellowmqo.clientfeatures.chat.DriverContext;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.lang.reflect.Method;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.WheelMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;

public final class MasterControllerWheel {
    private static final int WHEEL_DELTA = 120;
    private static final KeyBinding CONTROL_KEY = new KeyBinding("key.clientfeatures.notch_wheel", Keyboard.KEY_LMENU, "key.categories.clientfeatures");
    private static NotchControls controls;
    private static boolean unavailable;
    private static final WheelToggleState toggleState = new WheelToggleState();

    public void registerKeyBinding() {
        // Forgeの再読み込みで、Minecraft側に保存済みのキーが優先されます。
        CONTROL_KEY.setKeyCode(RtmToolsSettings.legacyWheelKey());
        ClientRegistry.registerKeyBinding(CONTROL_KEY);
        KeyBinding.resetKeyBindingArrayAndHash();
    }

    @SubscribeEvent
    public void keyInput(InputEvent.KeyInputEvent event) {
        if (Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent()) {
            int key = Keyboard.getEventKey();
            toggleOnPress(key == Keyboard.KEY_NONE ? Keyboard.getEventCharacter() + 256 : key);
        }
    }

    private static void toggleOnPress(int key) {
        if (RtmToolsSettings.masterControllerWheelMode != WheelMode.TOGGLE || key == Keyboard.KEY_NONE || key != CONTROL_KEY.getKeyCode()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!hasGameplayFocus(mc)) return;
        Entity train = drivenTrain(mc);
        if (train == null) return;
        refreshToggle(mc);
        toggleState.toggle();
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) refreshToggle(Minecraft.getMinecraft());
    }

    @SubscribeEvent
    public void scroll(MouseEvent event) {
        if (event.buttonstate && event.button >= 0) toggleOnPress(event.button - 100);
        if (event.dwheel == 0) return;
        Entity train = activeTrain();
        if (train == null) return;
        event.setCanceled(true);
        int direction = event.dwheel > 0 ? -1 : 1;
        int steps = Math.max(1, Math.abs(event.dwheel / WHEEL_DELTA));
        try {
            controls.move(train, direction, steps);
        } catch (ReflectiveOperationException | LinkageError exception) {
            disable(exception);
        }
    }

    public static void drawSelection(Gui gui, int x, int y, int u, int v, int width, int height) {
        if (activeTrain() == null) gui.drawTexturedModalRect(x, y, u, v, width, height);
    }

    private static Entity activeTrain() {
        Minecraft mc = Minecraft.getMinecraft();
        refreshToggle(mc);
        if (!RtmToolsSettings.enabled || !RtmToolsSettings.masterControllerWheel || unavailable || !hasGameplayFocus(mc) || !Keyboard.isCreated()) return null;
        int key = CONTROL_KEY.getKeyCode();
        Entity train = drivenTrain(mc);
        if (train == null) return null;
        WheelMode mode = RtmToolsSettings.masterControllerWheelMode;
        boolean held = mode != WheelMode.TOGGLE && GameSettings.isKeyDown(CONTROL_KEY);
        if (!mode.usesNotch(key != Keyboard.KEY_NONE, held, toggleState.activeFor(train, key))) return null;
        try {
            if (controls == null) controls = new NotchControls();
            return train;
        } catch (ReflectiveOperationException | LinkageError exception) {
            disable(exception);
            return null;
        }
    }

    private static boolean hasGameplayFocus(Minecraft mc) {
        return mc != null && mc.currentScreen == null && mc.inGameHasFocus;
    }

    private static Entity drivenTrain(Minecraft mc) {
        if (!RtmToolsSettings.enabled || !RtmToolsSettings.masterControllerWheel || unavailable || mc == null || mc.thePlayer == null) return null;
        return mountedTrain(mc);
    }

    private static Entity mountedTrain(Minecraft mc) {
        if (mc == null || mc.thePlayer == null) return null;
        Entity train = mc.thePlayer.ridingEntity;
        return DriverContext.isDriverMount(train) ? train : null;
    }

    private static void refreshToggle(Minecraft mc) {
        // 設定やGUIを開閉しただけでは、新しい乗車として扱いません。
        toggleState.observe(mountedTrain(mc), CONTROL_KEY.getKeyCode(), RtmToolsSettings.enabled && RtmToolsSettings.masterControllerWheel
            && !unavailable && RtmToolsSettings.masterControllerWheelMode == WheelMode.TOGGLE, RtmToolsSettings.masterControllerWheelAutoOnMount);
    }

    private static void disable(Throwable exception) {
        unavailable = true;
        LogManager.getLogger("ClientFeatures/RTM Tools").warn("RTMのマスコン操作を呼び出せませんでした", exception);
    }

    private static final class NotchControls {
        private final Object handler, recorder;
        private final Method getNotch, setNotch, sendKey, recordNotch;

        NotchControls() throws ReflectiveOperationException {
            // 運転席で初めて使うときに解決し、RTM未導入でもクラスを読み込めるようにします。
            ClassLoader loader = MasterControllerWheel.class.getClassLoader();
            Class<?> trainType = Class.forName("jp.ngt.rtm.entity.train.EntityTrainBase", false, loader);
            Class<?> handlerType = Class.forName("jp.ngt.rtm.event.RTMKeyHandlerClient", false, loader);
            Class<?> recorderType = Class.forName("jp.ngt.rtm.entity.npc.macro.MacroRecorder", false, loader);
            getNotch = trainType.getMethod("getNotch");
            setNotch = trainType.getMethod("setNotch", int.class);
            sendKey = handlerType.getDeclaredMethod("sendKeyToServer", byte.class, String.class);
            sendKey.setAccessible(true);
            recordNotch = recorderType.getMethod("recNotch", World.class, int.class);
            handler = handlerType.getField("INSTANCE").get(null);
            recorder = recorderType.getField("INSTANCE").get(null);
        }

        void move(Entity train, int direction, int steps) throws ReflectiveOperationException {
            // RTMのW/S操作と同じ順序でノッチを変更し、サーバーとマクロにも反映します。
            byte key = (byte) (direction > 0 ? 0 : 1);
            for (int i = 0; i < steps; i++) {
                setNotch.invoke(train, (Integer) getNotch.invoke(train) + direction);
                sendKey.invoke(handler, key, "");
                recordNotch.invoke(recorder, train.worldObj, direction);
            }
        }
    }
}
