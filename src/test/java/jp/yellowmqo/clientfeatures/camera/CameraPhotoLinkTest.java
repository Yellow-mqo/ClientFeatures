package jp.yellowmqo.clientfeatures.camera;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.event.ClickEvent;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.input.Keyboard;
import static org.junit.Assert.*;

// 撮影の通知をクリックしたときの動作が、クリックした時点の設定に従うことを確かめます。
public class CameraPhotoLinkTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Path root;

    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        root = temporary.getRoot().toPath().resolve("screenshots").toAbsolutePath();
    }
    private static void select(CameraNotificationClick click) {
        CameraProfiles profiles = CameraConfig.snapshot();
        profiles.storage.notificationClick = click;
        CameraConfig.save(profiles);
    }
    private static void check(CameraPhotoLink link, Path expected) {
        assertEquals(ClickEvent.Action.OPEN_FILE, link.getAction());
        assertEquals(expected.toString(), link.getValue());
    }

    @Test public void opensTheImageByDefaultAndFollowsLaterChanges() {
        Path file = root.resolve("camera_1.png");
        CameraPhotoLink link = new CameraPhotoLink(file, false);
        check(link, file);
        select(CameraNotificationClick.FOLDER);
        check(link, root);
        select(CameraNotificationClick.GALLERY);
        assertEquals(ClickEvent.Action.RUN_COMMAND, link.getAction());
        String[] command = link.getValue().split(" ");
        assertEquals("/" + CameraPhotoLink.COMMAND, command[0]);
        // コマンドにはパスを含めず、出した通知の番号だけを受け付けます。
        assertSame(link, CameraPhotoLink.find(new String[] {command[1]}));
        assertNull(CameraPhotoLink.find(new String[] {"999999"}));
        assertNull(CameraPhotoLink.find(new String[] {file.toString()}));
        assertNull(CameraPhotoLink.find(new String[0]));
        select(CameraNotificationClick.IMAGE);
        check(link, file);
    }

    @Test public void seriesOpenTheirFolderAndTheGalleryRoot() {
        Path burst = root.resolve("burst").resolve("camera_b"), interval = root.resolve("camera_i");
        for (CameraNotificationClick click : new CameraNotificationClick[] {CameraNotificationClick.IMAGE, CameraNotificationClick.FOLDER}) {
            select(click);
            check(new CameraPhotoLink(burst, true), burst);
            check(new CameraPhotoLink(interval, true), interval);
        }
        assertEquals(root, new CameraPhotoLink(burst, true).root());
        assertEquals(root, new CameraPhotoLink(interval, true).root());
        assertEquals(root, new CameraPhotoLink(root.resolve("a.png"), false).root());
    }

    @Test public void settingRoundTripsAndFallsBackToTheImage() {
        for (CameraNotificationClick click : CameraNotificationClick.values()) {
            CameraStorage storage = new CameraStorage();
            storage.notificationClick = click;
            Properties properties = new Properties();
            storage.write(properties);
            assertEquals(click, CameraStorage.read(properties).notificationClick);
            assertEquals(click, storage.copy().notificationClick);
        }
        assertEquals(CameraNotificationClick.IMAGE, CameraNotificationClick.read(null));
        assertEquals(CameraNotificationClick.IMAGE, CameraNotificationClick.read("unknown"));
    }

    /** 画面の切り替えだけを覚えるMinecraftです。標準と同じく、チャット画面は開き直すと入力欄を作り直します。 */
    private static final class Client extends Minecraft {
        private Client() { super(null, 0, 0, false, false, null, null, null, null, null, null, null); }
        @Override public void displayGuiScreen(GuiScreen next) {
            currentScreen = next;
            if (next instanceof GuiChat) setInput((GuiChat) next, "");
        }
    }
    private static Field input() throws Exception {
        Field field = GuiChat.class.getDeclaredField("inputField");
        field.setAccessible(true);
        return field;
    }
    private static void setInput(GuiChat chat, String text) {
        try {
            GuiTextField field = new GuiTextField(null, 0, 0, 100, 12);
            field.setText(text);
            input().set(chat, field);
        } catch (Exception exception) { throw new IllegalStateException(exception); }
    }
    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test public void escapeReturnsToTheChatAtOnce() throws Exception {
        java.nio.file.Files.createDirectories(root);
        Client client = (Client) ((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(Client.class);
        GuiChat chat = new GuiChat();
        setInput(chat, "書きかけ");
        CameraGalleryScreen linked = new CameraGalleryScreen(chat, root, root.resolve("camera_1.png"));
        field(GuiScreen.class, "mc").set(linked, client);
        client.currentScreen = linked;
        // 写真を拡大表示していても、一覧を経ずに戻り、入力していた文も残ります。
        field(CameraGalleryScreen.class, "viewing").setInt(linked, 0);
        // 右クリックのメニューが開いていれば、先にメニューだけを閉じます。
        field(CameraGalleryScreen.class, "menuOpen").setBoolean(linked, true);
        linked.keyTyped((char) 0, Keyboard.KEY_ESCAPE);
        assertSame(linked, client.currentScreen);
        linked.keyTyped((char) 0, Keyboard.KEY_ESCAPE);
        assertSame(chat, client.currentScreen);
        assertEquals("書きかけ", ((GuiTextField) input().get(chat)).getText());
    }
}
