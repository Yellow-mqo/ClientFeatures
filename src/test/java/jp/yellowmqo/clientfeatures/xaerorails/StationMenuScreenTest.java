package jp.yellowmqo.clientfeatures.xaerorails;

import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.input.Keyboard;
import static org.junit.Assert.*;

/** JourneyMapの地図で開く駅のメニューの、押した所ごとの動きとテレポートの命令を確かめます。 */
public class StationMenuScreenTest {
    private static final class Game extends Minecraft {
        List<GuiScreen> opened;
        Game() { super(null, 0, 0, false, false, null, null, null, null, null, null, null); }
        @Override public void displayGuiScreen(GuiScreen screen) { opened.add(screen); }
        @Override public SoundHandler getSoundHandler() { return sounds; }
        SoundHandler sounds;
    }
    private static final class Sounds extends SoundHandler {
        Sounds() { super(null, null); }
        @Override public void playSound(ISound sound) { }
    }
    private static final class Player extends EntityClientPlayerMP {
        List<String> sent;
        Player() { super(null, null, null, null, null); }
        @Override public void sendChatMessage(String message) { sent.add(message); }
    }
    private static final class World extends WorldClient {
        Chunk chunk; int top;
        World() { super(null, null, 0, null, null); }
        @Override public Chunk getChunkFromBlockCoords(int x, int z) { return chunk; }
        @Override public int getHeightValue(int x, int z) { return top; }
    }
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private final GuiScreen map = new GuiScreen() { };
    private Game game;
    private Player player;
    private World world;
    private RouteBook book;
    private StationPlaces places;
    private Object original;

    private static Field field(Class<?> type, String name) throws Exception { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
    @SuppressWarnings("unchecked") private static <T> T blank(Class<T> type) throws Exception { return (T) ((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(type); }

    @Before public void prepare() throws Exception {
        game = blank(Game.class); game.opened = new ArrayList<GuiScreen>(); game.sounds = blank(Sounds.class);
        player = blank(Player.class); player.sent = new ArrayList<String>(); player.posY = 71.6;
        world = blank(World.class); world.chunk = blank(EmptyChunk.class);
        game.thePlayer = player; game.theWorld = world; game.displayWidth = 854; game.displayHeight = 480;
        Field instance = field(Minecraft.class, "theMinecraft");
        original = instance.get(null); instance.set(null, game);
        book = new RouteBook(temporary.getRoot().toPath().resolve("routes"));
        Route route = book.create();
        route.name = "試験線";
        route.stops.add(new Route.Stop("甲", 100, 200, false)); route.stops.add(new Route.Stop("乙", 5000, 200, false));
        book.save(route);
        for (RouteLayout.Station station : RouteLayout.create(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList())).stations)
            if (station.stop.name.equals("甲")) places = StationPlaces.of(station, book, Collections.<RailLine>emptyList());
        assertEquals(1, places.places.size());
    }
    @After public void restore() throws Exception { field(Minecraft.class, "theMinecraft").set(null, original); XaeroRails.dimension = 0; }

    private StationMenuScreen open(String blocked) throws Exception {
        StationMenuScreen screen = new StationMenuScreen(map, book, places, blocked, 100, 200);
        game.fontRenderer = new RouteScreensTest.Font();
        screen.setWorldAndResolution(game, 427, 240);
        return screen;
    }
    private static StationPanel panel(StationMenuScreen screen) throws Exception { return (StationPanel) field(StationMenuScreen.class, "panel").get(screen); }
    private static int firstRow(StationPanel panel) { return panel.y + StationPanel.HEADER + StationPanel.BAND + StationPanel.CAPTION + 2; }

    @Test public void opensBesideTheCursor() throws Exception {
        assertEquals("854ピクセルの100は、GUIの50です", 50 + 6, panel(open(null)).x);
    }
    @Test public void choosingARouteTeleportsThere() throws Exception {
        StationMenuScreen screen = open(null);
        StationPanel panel = panel(screen);
        screen.mouseClicked(panel.x + 10, firstRow(panel), 1);
        assertTrue("右クリックでは選びません", player.sent.isEmpty());
        screen.mouseClicked(panel.x + 10, firstRow(panel), 0);
        assertEquals("ゲームへ戻ります", Collections.<GuiScreen>singletonList(null), game.opened);
        assertEquals("読み込んでいない場所では、今の高さです", Collections.singletonList("/tp 100 71 200"), player.sent);
        // 読み込んでいる場所では地面の上、線路や決めた高さがあればそちらを使います。
        world.chunk = blank(Chunk.class); world.top = 65;
        screen.mouseClicked(panel.x + 10, firstRow(panel), 0);
        places.places.get(0).railY = 80;
        screen.mouseClicked(panel.x + 10, firstRow(panel), 0);
        places.places.get(0).stop.y = 90;
        screen.mouseClicked(panel.x + 10, firstRow(panel), 0);
        assertEquals(Arrays.asList("/tp 100 71 200", "/tp 100 65 200", "/tp 100 80 200", "/tp 100 90 200"), player.sent);
    }
    @Test public void aBlockedMenuStillEditsTheCoordinates() throws Exception {
        StationMenuScreen screen = open("チートが無効");
        StationPanel panel = panel(screen);
        assertEquals("テレポートできません (チートが無効)", panel.caption);
        screen.mouseClicked(panel.x + 10, firstRow(panel), 0);
        assertTrue(player.sent.isEmpty() && game.opened.isEmpty());
        screen.mouseClicked(panel.x + 10, panel.y + panel.height - 2, 0);
        assertTrue(game.opened.get(0) instanceof StationScreen);
        assertSame(map, ((StationScreen) game.opened.get(0)).map());
    }
    /** 押したまま地図へ戻るとドラッグが始まるため、離したときに閉じます。 */
    @Test public void closesOutsideOnReleaseOrWithEscape() throws Exception {
        StationMenuScreen screen = open(null);
        StationPanel panel = panel(screen);
        screen.mouseMovedOrUp(1, 1, 0);
        screen.mouseClicked(1, 1, 0);
        assertTrue(game.opened.isEmpty());
        screen.mouseMovedOrUp(panel.x + 5, panel.y + 5, 0);
        screen.mouseClicked(1, 1, 1); screen.mouseMovedOrUp(1, 1, 1);
        screen.keyTyped((char) 27, Keyboard.KEY_ESCAPE);
        assertEquals(Arrays.asList(map, map, map), game.opened);
        assertTrue(player.sent.isEmpty());
    }
    /** 見ている地図と別のディメンションにいるときに、同じ座標へ飛ばしません。 */
    @Test public void doesNotTeleportInAnotherDimension() {
        XaeroRails.dimension = 0; player.dimension = -1;
        assertEquals("別のディメンション", StationMenuScreen.blocked(game));
        player.dimension = 0;
        assertNull("サーバーでは、返事に任せます", StationMenuScreen.blocked(game));
    }
}
