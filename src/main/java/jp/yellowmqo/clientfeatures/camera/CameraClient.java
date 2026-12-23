package jp.yellowmqo.clientfeatures.camera;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import jp.yellowmqo.clientfeatures.chat.RtmOffsetHandles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

public final class CameraClient {
    private final KeyBinding openKey = new KeyBinding("key.clientfeatures.camera", Keyboard.KEY_F9, "key.categories.clientfeatures");
    private final KeyBinding settingsKey = new KeyBinding("key.clientfeatures.camera_settings", Keyboard.KEY_F10, "key.categories.clientfeatures");
    private final KeyBinding playerControlKey = new KeyBinding("key.clientfeatures.camera_player_control", Keyboard.KEY_F12, "key.categories.clientfeatures");
    // 実験的機能のため、初期状態では割り当てません。
    private final KeyBinding spoutKey = new KeyBinding("key.clientfeatures.camera_spout", Keyboard.KEY_NONE, "key.categories.clientfeatures");
    /** 保存待ちにできる写真の数と、一時ファイルの合計の上限です。超えると次の撮影を見送ります。 */
    static final int QUEUE_LIMIT = 16;
    static final long QUEUE_BYTES = 1L << 30;
    // 撮った写真は保存待ちの列に入れ、保存用のスレッドが順に保存します。撮影は保存の完了を待ちません。
    private final AtomicInteger queued = new AtomicInteger();
    private final AtomicLong queuedBytes = new AtomicLong();
    // シャッターブレの露光中の写真が属する連写と、そのファイル名です。
    private CameraSeries exposureSeries;
    private String exposureName;
    private CameraSettings captureSettings;
    private CameraScreen captureOwner;
    private CameraShutterCapture shutterCapture;
    private final CameraReturn returning = new CameraReturn();
    private CameraScreen playerCamera;
    private CameraScreen playerFrame;
    // チャットやメニューなど、カメラの上に別の画面を開いている間の描画です。
    private CameraScreen menuFrame;
    // その描画のうち、ワールドを描いている間です。開いた画面の中のモデルと区別します。
    private boolean drawingWorld;
    // メニューの上の映像を、このフレームで描き終えたかです。
    private boolean menuComposed;
    private CameraScreen renderOwner;
    // カメラ画面を開いている間の描画です。描画の外ではF12のプレイヤー操作と同じく元の視点へ戻します。
    private CameraScreen screenFrame;
    private final ConcurrentLinkedQueue<Runnable> completions = new ConcurrentLinkedQueue<Runnable>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "ClientFeatures-Camera"); thread.setDaemon(true); return thread;
    });
    private final CameraSpout spout = new CameraSpout();
    CameraSpout spout() { return spout; }
    @SubscribeEvent public void unload(net.minecraftforge.event.world.WorldEvent.Unload event) { if (event.world.isRemote) spout.release(); }
    public KeyBinding openKey() { return openKey; }
    public KeyBinding settingsKey() { return settingsKey; }
    public KeyBinding playerControlKey() { return playerControlKey; }
    public KeyBinding spoutKey() { return spoutKey; }
    public boolean saving() { return queued.get() > 0 || shutterCapture != null; }
    int queued() { return queued.get(); }
    /** 次の写真を保存待ちに加えられるかです。保存待ちがなければ、大きさにかかわらず1枚は撮れます。 */
    boolean canQueue(CameraGeometry geometry) { return canQueue(geometry, 0); }
    /** extraは、読み出し中でまだ保存待ちに入っていない写真の数です。 */
    boolean canQueue(CameraGeometry geometry, int extra) {
        if (shutterCapture != null) return false;
        long size = bytes(geometry);
        return admits(queued.get() + extra, queuedBytes.get() + extra * size, size);
    }
    /** 連写で読み出した写真を保存待ちに加えます。 */
    void queueShot(CameraScreen owner, CameraRaster raster, CameraGeometry geometry, CameraSettings settings, CameraStorage storage,
                   CameraSeries series, String name) {
        write(owner, () -> raster, geometry, settings.copy(), storage.copy(), series, name);
    }
    static boolean admits(int count, long bytes, long next) {
        return count == 0 || count < QUEUE_LIMIT && bytes + next <= QUEUE_BYTES;
    }
    private static long bytes(CameraGeometry geometry) { return (long) geometry.renderWidth * geometry.renderHeight * 4; }
    boolean exposing(CameraScreen owner) { return shutterCapture != null && shutterCapture.owner == owner; }
    void cancelExposure(CameraScreen owner) {
        if (!exposing(owner)) return;
        CameraShutterCapture canceled = shutterCapture; shutterCapture = null;
        CameraSeries series = exposureSeries; exposureSeries = null; exposureName = null;
        try { canceled.close(); }
        finally { if (series != null) { series.canceled(); seriesChanged(owner, series); } }
    }
    void advanceExposure(CameraScreen owner, long frameTime) {
        if (!exposing(owner)) return;
        CameraShutterCapture exposure = shutterCapture;
        try {
            if (!exposure.step(frameTime)) return;
            shutterCapture = null;
            CameraSeries series = exposureSeries; String name = exposureName; exposureSeries = null; exposureName = null;
            // 読み出し用の資源だけ解放し、合成は保存用のスレッドで仕上げます。
            exposure.releaseReadback();
            write(owner, exposure::finish, exposure.geometry, exposure.settings, exposure.storage, series, name);
        } catch (RuntimeException exception) {
            cancelExposure(owner);
            owner.result("シャッター撮影に失敗しました: " + exception.getMessage(), false);
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("シャッター撮影に失敗しました", exception);
        }
    }
    void suspend(CameraScreen owner, GuiScreen screen) {
        Minecraft mc = Minecraft.getMinecraft(); returning.remember(owner, mc.theWorld, mc.thePlayer); mc.displayGuiScreen(screen);
    }
    void forget(CameraScreen screen) { returning.forget(screen); }
    boolean controllingPlayer(CameraScreen screen) { return playerCamera == screen; }
    void controlPlayer(CameraScreen owner) {
        if (!owner.saveForWindow()) return;
        Minecraft mc = Minecraft.getMinecraft();
        returning.forget(owner);
        owner.beginPlayerControl();
        playerCamera = owner;
        // 画面を閉じ、移動・視点・列車操作を通常のゲーム入力に戻します。
        mc.displayGuiScreen(null);
        if (mc.currentScreen == owner) {
            playerCamera = null;
            owner.initGui();
        }
    }
    private void controlCamera(Minecraft mc, boolean openPanel) {
        CameraScreen owner = playerCamera;
        owner.returnToCameraControls(openPanel);
        mc.displayGuiScreen(owner);
        if (mc.currentScreen == owner) playerCamera = null;
        else owner.returnToCameraControls(false);
    }
    private void closePlayerCamera() {
        CameraScreen owner = playerCamera;
        playerCamera = null;
        owner.finishSuspended();
    }
    private boolean canReturn(Minecraft mc) {
        return returning.valid(mc.theWorld, mc.thePlayer, CameraConfig.enabled(), mc.thePlayer != null && !mc.thePlayer.isDead && mc.thePlayer.getHealth() > 0)
            && returning.owner().validContext();
    }
    private void finishReturn() {
        CameraScreen owner = returning.owner();
        if (owner != null) {
            returning.forget(owner);
            if (playerCamera == owner) playerCamera = null;
            owner.finishSuspended();
        }
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public void changingScreen(net.minecraftforge.client.event.GuiOpenEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        boolean leaving = event.gui instanceof GuiMainMenu || event.gui instanceof net.minecraft.client.gui.GuiGameOver
            || event.gui instanceof net.minecraft.client.gui.GuiDisconnected;
        CameraScreen owner = returning.owner();
        if (owner != null) {
            if (!canReturn(mc) || leaving || event.gui instanceof CameraScreen && event.gui != owner) {
                finishReturn();
            } else if (event.gui == null) {
                owner.resume();
                if (playerCamera == owner) returning.forget(owner);
                else event.gui = owner;
            } else if (!owner.suspended()) {
                // チャットなどからカメラへ戻った直後(次のtickの前)に、別の画面が開いた場合です。
                owner.suspendView(owner.saveForWindow());
            }
        } else if (playerCamera != null && event.gui != null && event.gui != playerCamera) {
            if (leaving || !valid(mc, playerCamera)) {
                closePlayerCamera();
            } else {
                playerCamera.suspendView(true);
                returning.remember(playerCamera, mc.theWorld, mc.thePlayer);
            }
        } else if (mc.currentScreen instanceof CameraScreen && event.gui != null && !(event.gui instanceof CameraScreen)
                && !leaving && valid(mc, (CameraScreen) mc.currentScreen)) {
            // 列車操作パネルや、チャットのコマンドなどから他のMODが開く画面です。閉じるとカメラへ戻ります。
            owner = (CameraScreen) mc.currentScreen;
            owner.suspendView(owner.saveForWindow());
            returning.remember(owner, mc.theWorld, mc.thePlayer);
        }
    }
    private static boolean valid(Minecraft mc, CameraScreen owner) {
        return CameraConfig.enabled() && mc.theWorld != null && mc.thePlayer != null && !mc.thePlayer.isDead && mc.thePlayer.getHealth() > 0
            && owner.validContext();
    }
    @SubscribeEvent public void playerShutter(InputEvent.KeyInputEvent event) {
        if (playerCamera == null || Minecraft.getMinecraft().currentScreen != null || !Keyboard.getEventKeyState()) return;
        int key = Keyboard.getEventKey();
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) playerCamera.captureFromKeyboard(key);
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        // 「乗り物の回転」の追従で、tickの外で加わったマウスの見回しを区別します。
        EntityPlayer turning = mc.thePlayer;
        if (event.phase == TickEvent.Phase.START) {
            if (turning != null) PlayerTurns.CURRENT.tickStart(turning, turning.rotationYaw, turning.rotationPitch);
            return;
        }
        PlayerTurns.CURRENT.tickEnd(turning, turning == null ? 0 : turning.rotationYaw, turning == null ? 0 : turning.rotationPitch);
        spout.tick();
        Runnable completion; while ((completion = completions.poll()) != null) completion.run();
        if (returning.owner() != null) {
            if (!canReturn(mc)) finishReturn();
            else if (mc.currentScreen == returning.owner() && !returning.owner().suspended()) returning.forget(returning.owner());
        }
        if (playerCamera != null && !valid(mc, playerCamera)) closePlayerCamera();
        boolean openPressed = consume(openKey);
        boolean settingsPressed = consume(settingsKey);
        boolean controlPressed = consume(playerControlKey);
        boolean spoutPressed = consume(spoutKey);
        if (mc.currentScreen == null) {
            if (playerCamera != null) {
                if (spoutPressed) playerCamera.toggleSpout();
                if (openPressed) closePlayerCamera();
                else if (settingsPressed || controlPressed) controlCamera(mc, settingsPressed);
            } else if (openPressed && CameraConfig.enabled() && mc.theWorld != null && mc.thePlayer != null && !mc.thePlayer.isDead) {
                mc.displayGuiScreen(new CameraScreen(this));
            }
        }
        if (mc.currentScreen instanceof CameraScreen && !valid(mc, (CameraScreen) mc.currentScreen))
            mc.displayGuiScreen(null);
    }
    private static boolean consume(KeyBinding key) {
        if (!key.isPressed()) return false;
        while (key.isPressed()) { }
        return true;
    }
    @SubscribeEvent public void renderStart(TickEvent.RenderTickEvent event) { if (event.phase == TickEvent.Phase.START) render(event); }
    // 他のMODが描画の終わりに画面へ重ねる前に、描画先を元の大きさへ戻し、映像も送り終えます。
    @SubscribeEvent(priority = EventPriority.HIGHEST) public void renderEnd(TickEvent.RenderTickEvent event) { if (event.phase == TickEvent.Phase.END) render(event); }
    private void render(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.phase == TickEvent.Phase.START) {
            menuFrame = menuCamera();
            drawingWorld = menuFrame != null;
            menuComposed = false;
            if (mc.currentScreen instanceof CameraScreen) {
                screenFrame = (CameraScreen) mc.currentScreen;
                screenFrame.preview(event.renderTickTime);
            }
            else if (menuFrame != null) menuFrame.previewMenu(event.renderTickTime);
            else if (mc.currentScreen == null && playerCamera != null && valid(mc, playerCamera)) {
                playerFrame = playerCamera;
                playerFrame.previewPlayerControl(event.renderTickTime);
            }
            CameraScreen owner = mc.currentScreen instanceof CameraScreen ? (CameraScreen) mc.currentScreen : menuFrame != null ? menuFrame : playerFrame;
            CameraWorldRender.frame(owner);
            if (owner != null) CameraMenuBlur.exclude();
            CameraSound.frame(owner == null ? null : owner::listener);
            renderOwner = owner;
            if (owner != null && menuFrame == null) { owner.beginBurstFrame(); owner.beginSpoutFrame(); }
            // メニューなどの画面は、Minecraftがカーソルの位置を求めた後に広げ、画面を描く前に戻します。
            if (menuFrame != null) CameraWorldRender.main(menuFrame::beginSpoutFrame, () -> composeMenu(event.renderTickTime));
            if (owner != null) owner.postEffects().lens().prepare(owner.previewFov(), owner.depth(), event.renderTickTime);
        } else {
            drawingWorld = false;
            try {
                if (playerFrame != null) {
                    try {
                        if (mc.currentScreen == null && playerFrame == playerCamera) playerFrame.drawScreen(0, 0, event.renderTickTime);
                    } finally {
                        playerFrame.postEffects().lens().restore();
                        playerFrame.restorePlayerView();
                        playerFrame = null;
                    }
                } else if (menuFrame != null) {
                    menuFrame.postEffects().lens().restore();
                    menuFrame.restoreMenuView();
                    menuFrame = null;
                }
            } finally {
                CameraScreen owner = renderOwner;
                renderOwner = null;
                // 連写で広げた描画先が戻っていなければ、ここで画面へ戻します。
                if (owner != null) { owner.finishBurstFrame(); owner.finishSpoutFrame(); }
                if (owner != null) owner.postEffects().lens().restore();
                // レンズが描画の視点の向きを戻した後で、視点をプレイヤーへ戻します。
                if (screenFrame != null) { screenFrame.restoreScreenView(); screenFrame = null; }
                CameraWorldRender.endFrame();
            }
        }
    }
    /** メニューの背景の映像を描き終えます。ワールドを描いた直後に呼び、書き換えがない環境ではHUDの前に呼びます。 */
    private void composeMenu(float partialTicks) {
        CameraScreen menu = menuFrame;
        if (menu == null || menuComposed) return;
        menuComposed = true;
        drawingWorld = false;
        try { menu.composeMenu(partialTicks); }
        finally {
            menu.finishSpoutFrame();
            // この後に描く画面は、プレイヤーの視点と元の設定で描きます。画面の描画中に設定を変える部品(画角のスライダーなど)があります。
            menu.postEffects().lens().restore();
            menu.restoreMenuView();
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public void overlay(RenderGameOverlayEvent.Pre event) {
        CameraScreen menu = menuFrame;
        if (menu != null) {
            boolean chat = Minecraft.getMinecraft().currentScreen instanceof GuiChat;
            if (event.type == RenderGameOverlayEvent.ElementType.ALL) {
                composeMenu(event.partialTicks);
                menu.drawMenuBackdrop();
                // チャット以外ではHUDを描きません。画面用の行列は映像を描いた後に整えてあります。
                if (!chat) event.setCanceled(true);
            } else if (!chat || event.type != RenderGameOverlayEvent.ElementType.CHAT) event.setCanceled(true);
        } else if (cameraActive()) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public void hand(RenderHandEvent event) {
        if (cameraActive()) event.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public void fogColors(net.minecraftforge.client.event.EntityViewRenderEvent.FogColors event) {
        CameraScreen owner = currentCamera();
        if (owner != null) owner.postEffects().lens().fogColors(event);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public void worldLast(net.minecraftforge.client.event.RenderWorldLastEvent event) {
        CameraScreen owner = currentCamera();
        if (owner != null) owner.depth().captureDepth(captureSettings != null ? captureSettings : owner.settings(),
            CameraLens.wide(owner.previewFov()));
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public void fieldOfView(net.minecraftforge.client.event.FOVUpdateEvent event) {
        if (cameraActive()) event.newfov = 1;
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public void player(net.minecraftforge.client.event.RenderPlayerEvent.Pre event) {
        Minecraft mc = Minecraft.getMinecraft();
        // インベントリ内の自分のモデルは、撮影用のプレイヤー非表示設定から除外します。
        if (captureSettings == null && !drawingWorld && (menuFrame != null || mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiContainer)) return;
        CameraScreen owner = currentCamera(); CameraSettings settings = captureSettings != null ? captureSettings : owner == null ? null : owner.settings();
        if (settings != null && !settings.playerVisibility.shows(event.entityPlayer == mc.thePlayer)) event.setCanceled(true);
    }
    /** カメラの上に別の画面を開いているとき、映像を描き続けるカメラです。 */
    private CameraScreen menuCamera() {
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        CameraScreen owner = returning.owner();
        // RTMのオフセット画面は、モデルを回り込む専用カメラで描きます。
        return screen != null && !(screen instanceof CameraScreen) && owner != null && owner.suspended() && owner.validContext()
            && !RtmOffsetHandles.handles(screen) ? owner : null;
    }
    private CameraScreen currentCamera() {
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        return screen instanceof CameraScreen ? (CameraScreen) screen : captureOwner != null ? captureOwner
            : screen == null && playerFrame != null ? playerFrame
            : returning.owner() != null && returning.owner().suspended() ? returning.owner() : null;
    }
    private boolean cameraActive() { return CameraCaptureRenderer.active() || currentCamera() != null; }
    public void capture(CameraScreen owner, CameraSettings settings, CameraStorage storage, float partialTicks) {
        capture(owner, settings, storage, partialTicks, null);
    }
    /** seriesを渡すと連写の1枚として扱い、連番のファイル名を付けて、通知は連写の終わりにまとめます。 */
    void capture(CameraScreen owner, CameraSettings settings, CameraStorage storage, float partialTicks, CameraSeries series) {
        settings.validate(); storage.validate();
        Minecraft mc = Minecraft.getMinecraft();
        CameraGeometry geometry = new CameraGeometry(mc.displayWidth, mc.displayHeight, settings, GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE));
        if (!canQueue(geometry)) throw new IllegalStateException(shutterCapture != null ? "露光中です" : "保存待ちの写真が多いため撮影できません");
        String name = series == null ? null : series.claim(System.nanoTime());
        try {
            if (settings.shutter) {
                shutterCapture = new CameraShutterCapture(owner, settings, storage, geometry);
                exposureSeries = series; exposureName = name;
                return;
            }
            CameraRaster pixels;
            captureSettings = settings; captureOwner = owner;
            CameraTimings timings = new CameraTimings("撮影(ゲームが止まる間)");
            try { pixels = CameraCaptureRenderer.capture(geometry, partialTicks, settings, owner.depth(), owner.postEffects(), owner.previewFov(), timings); }
            finally { captureSettings = null; captureOwner = null; }
            timings.log();
            write(owner, () -> pixels, geometry, settings.copy(), storage.copy(), series, name);
        } catch (java.io.IOException exception) {
            if (series != null) series.failed();
            throw new IllegalStateException("撮影画像を一時保存できません", exception);
        } catch (RuntimeException exception) {
            if (series != null) series.failed();
            throw exception;
        }
    }
    /** 撮影の通知からギャラリーを開くコマンドを、クライアント側だけに登録します。 */
    public static void registerCommands() {
        net.minecraftforge.client.ClientCommandHandler.instance.registerCommand(new CameraPhotoLink.Command());
    }
    /** チャットへ1行知らせます。 */
    void announce(String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new ChatComponentText(text));
    }
    /** 連写の撮影・保存・停止のたびに呼び、すべて終わっていれば結果を1回だけ知らせます。 */
    void seriesChanged(CameraScreen owner, CameraSeries series) {
        if (series == null || !series.report()) return;
        Minecraft mc = Minecraft.getMinecraft();
        String text = series.summary();
        if (mc.thePlayer != null) {
            ChatComponentText line = new ChatComponentText(text);
            Path directory = series.directory();
            if (directory != null) line.getChatStyle().setChatClickEvent(new CameraPhotoLink(directory, true)).setUnderlined(true);
            mc.thePlayer.addChatMessage(line);
        }
        if (visible(mc, owner)) owner.result(text, series.success());
    }
    private boolean visible(Minecraft mc, CameraScreen owner) {
        return mc.currentScreen == owner || returning.owner() == owner || playerCamera == owner;
    }
    private interface ImageSource { CameraRaster read() throws java.io.IOException; }

    private void write(CameraScreen owner, ImageSource source, CameraGeometry geometry, CameraSettings shot, CameraStorage destination,
                       CameraSeries series, String name) {
        Minecraft mc = Minecraft.getMinecraft(); Path gameDirectory = mc.mcDataDir.toPath();
        long size = bytes(geometry);
        queued.incrementAndGet(); queuedBytes.addAndGet(size);
        writer.execute(() -> {
            Path result = null; Exception failure = null;
            CameraTimings timings = new CameraTimings("保存(保存用のスレッド)");
            long since = System.nanoTime();
            try (CameraRaster raster = source.read()) {
                // シャッターブレでは、ここで残りのフレームの合成を待ちます。
                timings.add("画像の受け取り(合成の待ち)", System.nanoTime() - since);
                result = CameraImages.save(raster, geometry, shot, gameDirectory, destination, series == null ? null : series.folder(), name, timings);
                timings.log();
            }
            catch (Exception exception) { failure = exception; }
            final Path file = result; final Exception error = failure;
            completions.add(() -> {
                queued.decrementAndGet(); queuedBytes.addAndGet(-size);
                if (series != null) {
                    // 連写の写真は1枚ずつ知らせず、連写の終わりにまとめます。失敗したら連写を止めます。
                    if (error != null) {
                        org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("写真を保存できませんでした", error);
                        series.failed();
                        if (visible(mc, owner)) owner.result("保存に失敗しました: " + error.getMessage(), false);
                    } else series.saved(file);
                    seriesChanged(owner, series);
                    return;
                }
                if (error != null) {
                    org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("写真を保存できませんでした", error);
                    String message = "保存に失敗しました: " + error.getMessage();
                    if (mc.currentScreen == owner || returning.owner() == owner || playerCamera == owner) owner.result(message, false);
                    if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new ChatComponentText(message));
                } else {
                    if (mc.thePlayer != null) {
                        ChatComponentText link = new ChatComponentText("写真を保存しました: " + file.getFileName());
                        link.getChatStyle().setChatClickEvent(new CameraPhotoLink(file, false)).setUnderlined(true);
                        mc.thePlayer.addChatMessage(link);
                    }
                    if (mc.currentScreen == owner || returning.owner() == owner || playerCamera == owner) owner.result("保存しました: " + file.getFileName(), true);
                }
            });
        });
    }
}

