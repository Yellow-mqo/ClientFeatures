package jp.yellowmqo.clientfeatures.camera;

import java.io.File;
import java.lang.reflect.Field;
import jp.yellowmqo.clientfeatures.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.GameSettings;
import net.minecraftforge.client.event.GuiOpenEvent;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

// カメラの上に、チャットのコマンドや他のMODが別の画面を開いても、カメラを終えずに戻れることを確かめます。
public class CameraMenuTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Minecraft mc;
    private CameraClient client;
    private CameraScreen camera;

    /** 体力だけを答える、生きているプレイヤーです。 */
    private static final class Alive extends EntityClientPlayerMP {
        private Alive() { super(null, null, null, null, null); }
        @Override public boolean isEntityAlive() { return true; }
    }

    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        CameraConfig.setEnabled(true);
        mc = allocate(Minecraft.class);
        for (Field field : Minecraft.class.getDeclaredFields()) if (field.getType() == Minecraft.class) { field.setAccessible(true); field.set(null, mc); }
        mc.gameSettings = new GameSettings(); mc.gameSettings.fovSetting = 70;
        mc.theWorld = allocate(WorldClient.class);
        mc.thePlayer = allocate(Alive.class);
        net.minecraft.entity.DataWatcher watcher = new net.minecraft.entity.DataWatcher(null);
        watcher.addObject(6, 20F);
        field(net.minecraft.entity.Entity.class, "dataWatcher").set(mc.thePlayer, watcher);
        client = new CameraClient();
        camera = new CameraScreen(client);
        camera.mc = mc;
        FreeCamera free = allocate(FreeCamera.class);
        EntityOtherPlayerMP entity = allocate(EntityOtherPlayerMP.class); entity.worldObj = mc.theWorld;
        field(FreeCamera.class, "mc").set(free, mc); field(FreeCamera.class, "player").set(free, mc.thePlayer); field(FreeCamera.class, "camera").set(free, entity);
        field(CameraScreen.class, "camera").set(camera, free);
        field(CameraScreen.class, "original").set(camera, new CameraView(mc.gameSettings));
        mc.currentScreen = camera;
    }

    @Test public void anotherModsScreenKeepsTheCamera() throws Exception {
        assertTrue(camera.validContext());
        GuiScreen tims = new GuiScreen();
        assertSame(tims, open(tims));
        assertTrue(camera.suspended());
        assertSame(camera, returning().owner());
        camera.onGuiClosed();
        assertTrue("カメラが閉じました", camera.validContext());
    }

    @Test public void screenOpenedRightAfterReturningFromChatKeepsTheCamera() throws Exception {
        // チャットを閉じてカメラへ戻り、戻り先をまだ覚えている同じtickの中で、コマンドの画面が開きます。
        returning().remember(camera, mc.theWorld, mc.thePlayer);
        open(new GuiScreen());
        assertTrue(camera.suspended());
        camera.onGuiClosed();
        assertTrue("カメラが閉じました", camera.validContext());
        assertSame(camera, returning().owner());
    }

    @Test public void leavingTheWorldOrClosingTheScreenStillEndsTheCamera() throws Exception {
        open(allocate(GuiMainMenu.class));
        assertFalse(camera.suspended()); assertNull(returning().owner());
        open(null);
        assertFalse(camera.suspended()); assertNull(returning().owner());
        mc.theWorld = allocate(WorldClient.class);
        open(new GuiScreen());
        assertFalse("別のワールドの画面でカメラを残しました", camera.suspended());
    }

    @Test public void optionsChangedWhileDrawingTheMenuAreKept() throws Exception {
        field(CameraScreen.class, "menuView").set(camera, true);
        mc.gameSettings.fovSetting = 12;
        camera.restoreMenuView();
        assertEquals(70, mc.gameSettings.fovSetting, 0);
        // 画角のスライダーは画面の描画中に値を変えます。フレームの終わりの2回目の呼び出しで戻しません。
        mc.gameSettings.fovSetting = 95;
        camera.restoreMenuView();
        assertEquals(95, mc.gameSettings.fovSetting, 0);
    }

    @Test public void spoutKeyTogglesTheSavedSettingAndSurvivesClosingTheCamera() throws Exception {
        // 初期状態では割り当てがなく、番号0のキー入力にも反応しません。
        assertEquals(0, client.spoutKey().getKeyCode());
        camera.keyTyped((char) 0, 0);
        assertFalse(CameraSpout.enabled());
        assertEquals("", client.spout().status());
        client.spoutKey().setKeyCode(org.lwjgl.input.Keyboard.KEY_F7);
        camera.toggleSpout();
        assertTrue(CameraSpout.enabled());
        // カメラを閉じるときの保存で、切り替える前の値に戻しません。
        assertTrue(camera.saveForWindow());
        assertTrue(CameraSpout.enabled());
        // エラーで止まった後は、切って入れ直すと試し直せます。
        field(CameraSpout.class, "failed").set(client.spout(), true);
        assertTrue(client.spout().status().contains("エラー"));
        camera.toggleSpout();
        assertFalse(CameraSpout.enabled()); assertFalse(client.spout().failed());
        assertEquals("", client.spout().status());
        camera.toggleSpout();
        assertTrue(CameraSpout.enabled()); assertFalse(client.spout().failed());
    }

    private GuiScreen open(GuiScreen screen) { GuiOpenEvent event = new GuiOpenEvent(screen); client.changingScreen(event); return event.gui; }
    private CameraReturn returning() throws Exception { return (CameraReturn) field(CameraClient.class, "returning").get(client); }
    private static Field field(Class<?> type, String name) throws Exception { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
    @SuppressWarnings("unchecked") private static <T> T allocate(Class<T> type) throws Exception {
        return (T) ((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(type);
    }
}
