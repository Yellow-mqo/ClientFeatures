package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import jp.yellowmqo.clientfeatures.chat.DriverContext;
import jp.yellowmqo.clientfeatures.rtm.RtmInventory;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

// 起動時は必ず操作パネルを閉じ、設定値と位置・視点の記録を終了時に保存します。
public final class CameraScreen extends GuiScreen {
    private static final int PANEL_LEFT = 9, PANEL_RIGHT = 10;
    private final CameraClient client;
    private final CameraControls controls = new CameraControls();
    private final CameraZoom zoom = new CameraZoom();
    private CameraProfiles profiles = CameraConfig.snapshot();
    private final CameraExposure exposure = new CameraExposure();
    private final CameraDepthOfField depth = new CameraDepthOfField();
    private final CameraPostEffects postEffects = new CameraPostEffects();
    private final CameraBurst burst = new CameraBurst();
    // 実行中の連写と、予約中の撮影が属する連写です。
    private CameraSeries series, requestSeries;
    // 描画先を広げたまま撮る連写です。使えない条件では、1枚ずつ撮る従来の連写にします。
    private CameraBurstView burstView;
    // Spout出力の高画質で、描画先を広げて描く仕組みです。使っていなければnullです。
    private CameraSpoutView spoutView;
    private boolean spoutViewFailed;
    private int renderLimit;
    // インターバル撮影の予定と、撮った写真をまとめる単位です。
    private final CameraInterval interval = new CameraInterval();
    private CameraSeries intervalSeries;
    private final CameraApproval approval = new CameraApproval();
    private CameraView original;
    private FreeCamera camera;
    private CameraDropdown presets;
    private CameraDropdown positions;
    private GuiTextField positionNameField;
    private GuiTextField presetNameField;
    private List<Integer> positionChoices = new ArrayList<Integer>();
    private int positionIndex = -1, textureLimit = Integer.MAX_VALUE;
    private String positionName = "位置 1", presetName = "撮影プリセット";
    // 2回押しで実行するボタン(上書き・削除)のうち、1回目を押して確認中のボタンの番号です。なければ0です。
    private int armed;
    private int captureDelay;
    private boolean panel, closed, requested, requestedRepeat, persisted, suspended, menuView;
    private boolean reloadProfiles;
    private int selected = -1;
    private String message = "";
    private boolean error;
    private long messageUntil;
    private boolean postEffectsError, infoCollapsed;
    private boolean selectingFocus, focusMiss;
    private long focusLockedUntil;
    private int viewWidth, viewHeight;
    private double previewFov = 70;
    private long frameTime;
    public CameraScreen(CameraClient client) {
        this.client = client;
        JourneyMapScreens.hideMiniMapBehind(CameraScreen.class);
        profiles.startup.apply(settings());
    }
    public CameraSettings settings() { return profiles.current; }
    CameraDepthOfField depth() { return depth; }
    CameraPostEffects postEffects() { return postEffects; }
    double previewFov() { return previewFov; }
    boolean suspended() { return suspended; }
    boolean validContext() { return !closed && camera != null && camera.validContext(); }
    /** 音を聞く位置に使うカメラです。閉じた後はnullを返し、プレイヤーに戻します。 */
    net.minecraft.entity.player.EntityPlayer listener() { return validContext() ? camera.listener() : null; }
    /** チャット・メニュー・インベントリ・他のMODの画面を開いている間も、カメラの映像を描きます。 */
    void previewMenu(float partialTicks) {
        if (!suspended || closed || original == null) return;
        // 開いた画面で画角などを変えられるため、描くたびに今の設定を控え、その値へ戻します。
        original = new CameraView(mc.gameSettings);
        menuView = true;
        depth.beginFrame(); original.apply(mc.gameSettings, settings());
        mc.guiAchievement.func_146257_b(); camera.update(true, client.controllingPlayer(this), profiles.navigation, partialTicks);
        applyFov(settings().fov);
    }
    /** GUIを描く前に呼び、終わりにも念のため呼びます。2回目は、GUIの描画中に変わった設定を上書きしないよう何もしません。 */
    void restoreMenuView() {
        if (!menuView) return;
        menuView = false;
        if (camera != null) camera.close();
        original.restore(mc.gameSettings);
    }
    /**
     * カメラ画面の描画が終わったら、描画の視点と表示設定をプレイヤーへ戻します。
     * F12のプレイヤー操作と同じく、tickの間はプレイヤーを視点にし、次の描画の直前にカメラへ切り替えます。
     * 視点を基準にtickの処理を変えるMODがあっても、乗っている列車やプレイヤーの動きが操作の状態で変わらないようにします。
     */
    void restoreScreenView() {
        if (closed || suspended || original == null || client.controllingPlayer(this)) return;
        if (camera != null) camera.close();
        original.restore(mc.gameSettings);
    }
    void resume() {
        if (!suspended || closed) return;
        // メニューで変更した通常の描画設定を、カメラ終了時にも維持します。
        original = new CameraView(mc.gameSettings);
        if (reloadProfiles) profiles = CameraConfig.snapshot();
        suspended = false; messageUntil = 0; depth.beginFrame(); camera.resetInput();
        zoom.reset(settings().fov, System.nanoTime());
        mc.getSoundHandler().resumeSounds();
    }
    boolean saveForWindow() {
        try { CameraConfig.save(profiles); }
        catch (RuntimeException exception) { result("設定を保存できません: " + exception.getMessage(), false); return false; }
        return true;
    }
    /** Spout出力の設定を切り替えて保存します。カメラを閉じるときの保存で戻らないよう、編集中の設定にも入れます。 */
    void toggleSpout() {
        boolean enabled = !CameraSpout.enabled(), previous = profiles.startup.spout;
        profiles.startup.spout = enabled;
        if (!saveForWindow()) { profiles.startup.spout = previous; return; }
        // エラーで止まった後も、無効にしたときに片付けて、次に有効にすると試し直せます。
        client.spout().tick();
        result("Spout出力を" + (enabled ? "開始しました" : "停止しました"), true);
    }
    private void stopCaptures() {
        client.cancelExposure(this);
        abortBurstView();
        stopBurst(); stopInterval(); cancelRequest();
    }
    void suspendView(boolean reloadProfiles) {
        stopCaptures();
        leaveFocusSelection();
        suspended = true;
        this.reloadProfiles = reloadProfiles;
        restorePlayerView();
        Mouse.setGrabbed(false); if (Keyboard.isCreated()) Keyboard.enableRepeatEvents(false);
    }
    private void openWindow(GuiScreen screen) {
        if (!saveForWindow()) return;
        suspendView(true);
        client.suspend(this, screen);
        if (mc.currentScreen == this) { client.forget(this); resume(); initGui(); }
    }
    private void openInventory() {
        if (DriverContext.isDriverMount(mc.thePlayer.ridingEntity) && !RtmInventory.creativeShortcut(mc)) {
            try { if (saveForWindow()) RtmInventory.request(mc.thePlayer); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
                result("RTMインベントリを開けませんでした", false);
                org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("RTMインベントリを開けませんでした", exception);
            }
            return;
        }
        openWindow(new GuiInventory(mc.thePlayer));
        if (suspended) mc.getNetHandler().addToSendQueue(new net.minecraft.network.play.client.C16PacketClientStatus(
            net.minecraft.network.play.client.C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT));
    }
    void finishSuspended() { persisted = reloadProfiles; dispose(false); }
    void beginPlayerControl() {
        stopCaptures();
        leaveFocusSelection();
        panel = false;
        restorePlayerView();
        camera.resetInput();
        Keyboard.enableRepeatEvents(false);
    }
    void returnToCameraControls(boolean openPanel) {
        if (openPanel) stopCaptures();
        original = new CameraView(mc.gameSettings);
        panel = openPanel;
        camera.resetInput();
    }
    void previewPlayerControl(float partialTicks) {
        original = new CameraView(mc.gameSettings);
        ScaledResolution size = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        if (viewWidth != mc.displayWidth || viewHeight != mc.displayHeight || width != size.getScaledWidth() || height != size.getScaledHeight())
            setWorldAndResolution(mc, size.getScaledWidth(), size.getScaledHeight());
        preview(partialTicks, true);
    }
    void restorePlayerView() {
        camera.close();
        original.restore(mc.gameSettings);
    }
    public void preview(float partialTicks) {
        preview(partialTicks, false);
    }
    void refreshPlayerViewFollow(float partialTicks) {
        // F5の三人称と同じく、ワールドを描く直前のプレイヤーの位置と向きで追従を取り直します。
        if (camera != null && profiles.navigation.followMode != CameraNavigation.FollowMode.OFF)
            camera.refreshViewFollow(profiles.navigation.followMode, profiles.navigation.followsView(), partialTicks);
    }
    private void preview(float partialTicks, boolean playerControl) {
        if (closed || original == null) return;
        depth.beginFrame();
        if (burst.running() && (panel || !Display.isActive() || !settings().burst)) { stopBurst(); cancelRequest(); }
        // インターバル撮影は長く続けるため、パネルを開いてもウィンドウが非アクティブでも止めません。
        if (interval.running() && !settings().interval) { stopInterval(); cancelRequest(); }
        releaseBurst();
        if (client.exposing(this) && !Display.isActive()) { client.cancelExposure(this); result("非アクティブになったためシャッター撮影を中止しました", false); }
        long now = System.nanoTime();
        if (panel) zoom.reset(settings().fov, now);
        original.apply(mc.gameSettings, settings());
        frameTime = now;
        mc.guiAchievement.func_146257_b();
        if (!playerControl) cursor();
        if (camera != null) camera.update(panel || requested && !settings().shutter, playerControl, profiles.navigation, partialTicks);
        applyFov(zoom.sample(settings().fov, now));
    }
    private void applyFov(double fov) {
        // 超広角を無効にした後も、保存済みの広い画角やプリセットは上限に収めて使います。
        settings().limitFov();
        previewFov = Math.min(fov, CameraSettings.maxFov());
        float projection = CameraLens.renderFov(fov, mc.displayWidth, mc.displayHeight);
        mc.gameSettings.fovSetting = projection;
    }
    private void cursor() {
        boolean grab = !panel && Display.isActive();
        if (Mouse.isGrabbed() != grab) { Mouse.setGrabbed(grab); Mouse.getDX(); Mouse.getDY(); }
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        if (viewWidth != 0 && (viewWidth != mc.displayWidth || viewHeight != mc.displayHeight)) {
            stopBurst(); stopInterval(); cancelRequest(); abortBurstView(); client.cancelExposure(this);
        }
        viewWidth = mc.displayWidth; viewHeight = mc.displayHeight;
        if (original == null) { original = new CameraView(mc.gameSettings); camera = new FreeCamera(mc); textureLimit = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE); }
        // 画面を組み直すとき(タブの切り替え・記録の選択など)は、2回押しの確認を取り消します。
        armed = 0;
        Keyboard.enableRepeatEvents(panel); buttonList.clear(); presets = null; positions = null;
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(positionNameField, presetNameField); positionNameField = null; presetNameField = null;
        if (panel) {
            int x = panelX() + 8, w = panelWidth() - 16;
            buttonList.add(new CameraButton(PANEL_LEFT, x, 4, 32, 18, "").arrow(-1).selected(() -> profiles.info.panelOnLeft));
            buttonList.add(new CameraButton(PANEL_RIGHT, x + w - 32, 4, 32, 18, "").arrow(1).selected(() -> !profiles.info.panelOnLeft));
            controls.videoLocked(() -> CameraSpout.enabled() && !client.spout().failed());
            controls.build(buttonList, settings(), profiles.navigation, profiles.video, x, 88, w, height - (height >= 275 ? 60 : 46), this::initGui);
            if (controls.presetsPage()) buildPresets(x, w);
            if (controls.positionsPage()) buildPositions(x, w);
            buttonList.add(new CameraButton(1, x, height - 44, w / 2 - 2, 20, "撮影").primary());
            buttonList.add(new CameraButton(2, x + w / 2 + 2, height - 44, w / 2 - 2, 20, "カメラ終了"));
            buttonList.add(new CameraButton(0, x, height - 22, w / 2 - 2, 20, "設定を閉じる"));
            buttonList.add(new CameraButton(7, x + w / 2 + 2, height - 22, w / 2 - 2, 20, "プレイヤー操作"));
            int infoButtonWidth = Math.min(104, infoWidth() - 8);
            if (infoButtonWidth >= 32) {
                int infoButtonX = profiles.info.panelOnLeft ? width - 4 - infoButtonWidth : 4;
                buttonList.add(new CameraButton(8, infoButtonX, 4, infoButtonWidth, 18, infoButtonLabel()));
            }
        }
        updateButtons();
        if (!client.controllingPlayer(this)) cursor();
    }
    private int panelWidth() { return Math.min(224, width); }
    /**
     * パネルの背景・見出し・区切り線を描きます。景色側の端に細い明るい線を引き、
     * 見出しの下に琥珀色の印と「カメラ設定 > タブ名」(タブ名を明るく)を描きます。
     */
    private void drawPanelFrame() {
        int left = panelX(), right = left + panelWidth(), x = left + 8, w = panelWidth() - 16;
        drawRect(left, 0, right, height, CameraStyle.PANEL);
        int edge = profiles.info.panelOnLeft ? right - 1 : left;
        drawRect(edge, 0, edge + 1, height, CameraStyle.PANEL_EDGE);
        CameraStyle.centered(fontRendererObj, "カメラ設定", left + panelWidth() / 2, 8, CameraStyle.TEXT_TITLE);
        drawRect(x, 72, x + w, 73, CameraStyle.DIVIDER);
        String title = controls.title();
        int split = title.lastIndexOf(" > ");
        drawRect(x, 76, x + 2, 84, CameraStyle.ACCENT);
        String parent = split < 0 ? "" : title.substring(0, split + 3);
        fontRendererObj.drawString(parent, x + 6, 76, CameraStyle.TEXT_DIM);
        fontRendererObj.drawString(title.substring(parent.length()), x + 6 + fontRendererObj.getStringWidth(parent), 76, CameraStyle.TEXT_TITLE);
        // 下の操作ボタンとの区切りは、ヒントの行がある高さのときだけ引きます(低いときは設定の行と重なるため)。
        if (height >= 275) drawRect(x, height - 48, x + w, height - 47, CameraStyle.DIVIDER);
    }
    private int panelX() { return profiles.info.panelOnLeft ? 0 : width - panelWidth(); }
    private int infoWidth() { return panel ? width - panelWidth() : width; }
    private String infoButtonLabel() { return infoCollapsed ? "情報を表示" : "情報を折りたたむ"; }
    /*
     * 「位置・視点」「プリセット」のタブは、「呼び出す」(選択と復元・読み込み・削除)と「保存する」(名前と新規・上書き)を
     * 表題で上下に分け、向きの逆な操作(復元と上書き)を別の段に置きます。上書きと削除は2回押しで実行します。
     */
    // 表題の行(CameraControls.HEADING)の分を空け、表題は上下の部品の間の中央に置きます。名前の入力欄は枠が1 px外側に出ます。
    private static final int CALL_TOP = 88, LIST_Y = CALL_TOP + CameraControls.HEADING, CALL_Y = LIST_Y + 24,
        SAVE_TOP = CALL_Y + 20, NAME_Y = SAVE_TOP + CameraControls.HEADING + 1, SAVE_Y = NAME_Y + 18 + 1 + 4;
    @SuppressWarnings("unchecked") private void buildPresets(int x, int w) {
        controls.heading("呼び出す", CALL_TOP, LIST_Y);
        presets = new CameraDropdown(3, x, LIST_Y, w, () -> {
            List<String> names = new ArrayList<String>(); for (CameraProfiles.Preset preset : profiles.presets) names.add(preset.name); return names;
        }, () -> selected, value -> { selected = value; presetName = profiles.presets.get(value).name; initGui(); });
        presets.enabled = !profiles.presets.isEmpty(); buttonList.add(presets);
        buttonList.add(new CameraButton(6, x, CALL_Y, w, 20, "選択したプリセットを読み込む").outline());
        controls.heading("保存する", SAVE_TOP, NAME_Y - 1);
        presetNameField = new GuiTextField(fontRendererObj, x, NAME_Y, w, 18); presetNameField.setMaxStringLength(40); presetNameField.setText(presetName);
        GuiButton create = new CameraButton(4, x, SAVE_Y, w / 2 - 2, 20, "新しく保存");
        create.enabled = profiles.presets.size() < CameraProfiles.LIMIT; buttonList.add(create);
        buttonList.add(new CameraButton(5, x + w / 2 + 2, SAVE_Y, w / 2 - 2, 20, "").confirmed(() -> armed == 5));
    }
    /** 上書きのボタンの文字です。上書きする記録の名前を「」に入れ、ボタンに収まるよう名前を切り詰めます。確認中は実行の案内にします。 */
    String overwriteLabel(int id, String target, int width) {
        if (armed == id) return "もう一度で上書き";
        if (target == null) return "上書き";
        String suffix = "」に上書き";
        int room = width - 6 - fontRendererObj.getStringWidth("「" + suffix);
        String name = fontRendererObj.trimStringToWidth(target, Math.max(0, room));
        if (name.length() < target.length()) name = fontRendererObj.trimStringToWidth(target, Math.max(0, room - fontRendererObj.getStringWidth("…"))) + "…";
        return "「" + name + suffix;
    }
    private String world() {
        if (mc.getIntegratedServer() != null) return "local:" + mc.getIntegratedServer().getFolderName();
        if (mc.func_147104_D() != null) return "server:" + mc.func_147104_D().serverIP.toLowerCase(Locale.ROOT);
        return mc.getNetHandler() == null ? "session:" + System.identityHashCode(mc.theWorld) : "server:" + mc.getNetHandler().getNetworkManager().getSocketAddress();
    }
    @SuppressWarnings("unchecked") private void buildPositions(int x, int w) {
        positionChoices = profiles.positions.matching(world(), mc.thePlayer.dimension);
        if (!positionChoices.contains(positionIndex)) positionIndex = -1;
        controls.heading("呼び出す", CALL_TOP, LIST_Y);
        positions = new CameraDropdown(44, x, LIST_Y, w, () -> {
            List<String> names = new ArrayList<String>(); for (int index : positionChoices) names.add(profiles.positions.entries.get(index).name); return names;
        }, () -> positionChoices.indexOf(positionIndex), value -> {
            positionIndex = positionChoices.get(value); positionName = profiles.positions.entries.get(positionIndex).name; initGui();
        });
        positions.enabled = !positionChoices.isEmpty(); buttonList.add(positions);
        positions.placeholder("位置・視点の記録を選択");
        // 削除は復元の右に小さく置き、上書きとは別の段にします。
        buttonList.add(new CameraButton(42, x, CALL_Y, w - 58, 20, "位置・視点を復元").outline());
        buttonList.add(new CameraButton(43, x + w - 54, CALL_Y, 54, 20, "").danger(() -> armed == 43));
        controls.heading("保存する", SAVE_TOP, NAME_Y - 1);
        positionNameField = new GuiTextField(fontRendererObj, x, NAME_Y, w, 18); positionNameField.setMaxStringLength(40); positionNameField.setText(positionName);
        GuiButton record = new CameraButton(40, x, SAVE_Y, w / 2 - 2, 20, "新しく記録"); record.enabled = profiles.positions.entries.size() < CameraPositions.LIMIT; buttonList.add(record);
        buttonList.add(new CameraButton(41, x + w / 2 + 2, SAVE_Y, w / 2 - 2, 20, "").confirmed(() -> armed == 41));
        for (Object item : buttonList) { GuiButton button = (GuiButton) item; if (button.id >= 41 && button.id <= 43) button.enabled = positionIndex >= 0; }
    }
    private void updateButtons() {
        CameraGeometry geometry = geometry(); approval.synchronize(geometry);
        for (Object item : buttonList) {
            GuiButton b = (GuiButton) item;
            if (b.id == 1) {
                boolean queue = client.canQueue(geometry);
                b.enabled = interval.running() || !burst.running() && !requested && !client.exposing(this) && queue;
                b.displayString = interval.running() ? "インターバル停止" : burst.running() ? "連写中..." : requested ? "撮影中..." : client.exposing(this) ? "露光中..." : !queue ? "保存待ち..."
                    : approval.waiting(geometry) ? "確認して撮影" : settings().interval ? "インターバル開始" : settings().burst ? "長押しで連写" : "撮影";
            }
            if (b.id == 5 || b.id == 6) b.enabled = selected >= 0 && selected < profiles.presets.size();
            if (b.id == 5) b.displayString = overwriteLabel(5, b.enabled ? profiles.presets.get(selected).name : null, b.width);
            if (b.id == 41) b.displayString = overwriteLabel(41, positionIndex >= 0 && positionIndex < profiles.positions.entries.size()
                ? profiles.positions.entries.get(positionIndex).name : null, b.width);
            if (b.id == 43) b.displayString = armed == 43 ? "削除を確定" : "削除";
        }
    }
    private void togglePanel() {
        if (burst.running() || burstView != null) { stopBurst(); cancelRequest(); abortBurstView(); }
        // インターバル撮影は、パネルを開いて設定を変えたり別のウィンドウを操作したりする間も続けます。
        if (client.exposing(this)) { client.cancelExposure(this); result("設定パネルを開いたためシャッター撮影を中止しました", false); }
        panel = !panel; initGui();
    }
    @Override protected void actionPerformed(GuiButton button) {
        try {
            // 2回押しの確認は、同じボタンをもう一度押したときだけ実行し、ほかのボタンを押したら取り消します。
            if (button.id != armed) armed = 0;
            if (button == presets) { presets.toggle(); return; }
            if (button == positions) { positions.toggle(); return; }
            if (controls.scrollEffects(button.id)) { initGui(); return; }
            if (controls.action(button)) return;
            if (button.id >= 300 && button.id < 306) { initGui(); return; }
            switch (button.id) {
                case 0: togglePanel(); break;
                case 1: shutter(-100); break;
                case 2: close(); break;
                case 7: client.controlPlayer(this); break;
                case 8: infoCollapsed = !infoCollapsed; button.displayString = infoButtonLabel(); break;
                case CameraControls.AUTOFOCUS:
                    stopCaptures();
                    selectingFocus = true;
                    focusMiss = false;
                    break;
                case PANEL_LEFT:
                case PANEL_RIGHT: profiles.info.panelOnLeft = button.id == PANEL_LEFT; break;
                case 4: selected = profiles.create(presetName, settings()); presetName = profiles.presets.get(selected).name; result("プリセットを作成しました。終了時に保存します", true); initGui(); break;
                case 5:
                    if (presetName.trim().isEmpty()) throw new IllegalArgumentException("プリセット名を入力してください");
                    if (armed != 5) { armed = 5; break; }
                    armed = 0;
                    profiles.presets.get(selected).name = presetName.trim(); profiles.presets.get(selected).settings = settings().copy(); result("プリセットを上書きしました。終了時に保存します", true); break;
                case 6: profiles.apply(selected); initGui(); result("プリセットを読み込みました", true); break;
                case 40:
                    positionIndex = profiles.positions.add(capturePosition(positionName.trim().isEmpty() ? "位置 " + (profiles.positions.entries.size() + 1) : positionName.trim()));
                    positionName = profiles.positions.entries.get(positionIndex).name; initGui(); result("位置・視点を記録しました。終了時に保存します", true); break;
                case 41:
                    CameraPositions.Position value = capturePosition(positionName.trim()); value.validate();
                    if (armed != 41) { armed = 41; break; }
                    profiles.positions.entries.set(positionIndex, value); initGui(); result("位置・視点の記録を更新しました", true); break;
                case 42:
                    CameraPositions.Position saved = profiles.positions.entries.get(positionIndex);
                    if (!saved.matches(world(), mc.thePlayer.dimension)) throw new IllegalArgumentException("このワールドの記録ではありません");
                    camera.restore(saved);
                    CameraPositionSettings.restore(profiles, saved.settings);
                    initGui();
                    result(saved.settings.isEmpty() ? "位置・視点を復元しました" : "位置・視点とカメラ設定を復元しました", true); break;
                case 43:
                    if (armed != 43) { armed = 43; break; }
                    profiles.positions.entries.remove(positionIndex); positionIndex = -1; initGui(); break;
                default: break;
            }
        } catch (RuntimeException exception) { result(exception.getMessage(), false); }
    }
    private CameraPositions.Position capturePosition(String name) {
        CameraPositions.Position position = camera.position(name, world(), mc.thePlayer.dimension);
        position.settings.putAll(CameraPositionSettings.capture(profiles));
        return position;
    }
    private void releaseBurst() {
        if (burst.running() && !burst.held(Keyboard::isKeyDown, Mouse::isButtonDown)) {
            stopBurst();
            // 短いクリックでも最初の1枚は撮影し、離した後の追加撮影だけを取り消します。
            if (requestedRepeat) cancelRequest();
        }
    }
    /** 連写を止めます。保存が終わったら、まとめて結果を知らせます。 */
    private void stopBurst() {
        burst.stop();
        if (burstView != null) burstView.stop();
        if (series == null) return;
        CameraSeries ended = series; series = null;
        ended.end(); client.seriesChanged(this, ended);
    }
    /** 停止タイマーの残りの表示です(先頭に「・」を付けます)。タイマーなしなら空です。 */
    private String intervalTimer() {
        if (intervalSeries == null) return "";
        String left = CameraInterval.remainingLabel(interval.elapsed(System.nanoTime()), intervalSeries.taken(), settings().intervalStopValue(), settings().intervalStopUnit);
        return left == null ? "" : "・" + left;
    }
    /** インターバル撮影を止めます。保存が終わったら、まとめて結果を知らせます。 */
    private void stopInterval() {
        interval.stop();
        if (intervalSeries == null) return;
        CameraSeries ended = intervalSeries; intervalSeries = null;
        ended.end(); client.seriesChanged(this, ended);
    }
    /** 描画先を広げたままの連写をすぐに終えます。読み出し中の写真は保存します。 */
    private void abortBurstView() {
        if (burstView == null) return;
        CameraBurstView view = burstView; burstView = null;
        view.close(client);
    }
    /** フレームの描画の始めに、連写中なら描画先を広げます。 */
    void beginBurstFrame() {
        if (burstView == null) return;
        try { burstView.begin(client); }
        catch (RuntimeException exception) { burstView = null; result(exception.getMessage(), false); return; }
        if (burstView.closed()) { burstView = null; return; }
        // 広角の投影の画角は描画先の縦横で決まるため、広げた後の大きさで求め直します。
        applyFov(previewFov);
    }
    /** 広げた描画先が戻っていなければ、画面へ戻します。 */
    void finishBurstFrame() { if (burstView != null) burstView.finish(true); }
    /** Spoutへ送る映像の大きさを、広げる前の画面の大きさから求めます。 */
    private CameraGeometry spoutGeometry() {
        return CameraGeometry.video(spoutEnlarged() ? spoutView.windowWidth() : mc.displayWidth,
            spoutEnlarged() ? spoutView.windowHeight() : mc.displayHeight, settings(), profiles.video);
    }
    /** 送る映像が画面の構図の範囲より大きいなら、画面全体の描画の大きさを返します。不要なときと使えないときはnullです。 */
    private int[] spoutRenderSize(CameraGeometry geometry, int width, int height) {
        if (!CameraSpout.enabled()) { spoutViewFailed = false; return null; }
        if (geometry.renderWidth == width && geometry.renderHeight == height || spoutViewFailed || client.spout().failed() || !net.minecraft.client.renderer.OpenGlHelper.isFramebufferEnabled()) return null;
        if (renderLimit == 0) renderLimit = CameraCaptureRenderer.renderLimit();
        return geometry.renderWidth > renderLimit || geometry.renderHeight > renderLimit ? null : new int[] {geometry.renderWidth, geometry.renderHeight};
    }
    /**
     * ワールドを描く直前に、Spout出力が高画質なら描画先を広げます。広げたらtrueです。
     * 写真を撮るフレームと連写中は、それぞれの仕組みに任せて元の大きさで描きます。超広角は方向ごとに描くため対象にしません。
     */
    boolean beginSpoutFrame() {
        int[] size = fullResolutionFrame() || burst.running() || !CameraLens.singleView(previewFov) ? null
            : spoutRenderSize(spoutGeometry(), mc.displayWidth, mc.displayHeight);
        if (size == null) { closeSpoutView(); return false; }
        if (spoutView == null) spoutView = new CameraSpoutView();
        try { spoutView.begin(size[0], size[1]); }
        catch (RuntimeException exception) {
            // 設定を入れ直すまで、画面の大きさで送り続けます。
            spoutViewFailed = true;
            closeSpoutView();
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("Spout出力を高画質にできません", exception);
            result("Spout出力を高画質にできないため、画面の大きさで送ります", false);
            return false;
        }
        applyFov(previewFov);
        return true;
    }
    void finishSpoutFrame() { if (spoutView != null) spoutView.finish(true); }
    private void closeSpoutView() {
        if (spoutView == null) return;
        CameraSpoutView view = spoutView; spoutView = null;
        view.close();
    }
    private boolean spoutEnlarged() { return spoutView != null && spoutView.enlarged(); }
    /** Spoutへ送る映像の大きさです。写真を撮る間も変えません。 */
    private int[] spoutOutput() {
        int width = spoutEnlarged() ? spoutView.windowWidth() : mc.displayWidth, height = spoutEnlarged() ? spoutView.windowHeight() : mc.displayHeight;
        CameraGeometry geometry = spoutGeometry();
        boolean larger = geometry.renderWidth != width || geometry.renderHeight != height;
        if (!larger || spoutRenderSize(geometry, width, height) != null) return new int[] {geometry.outputWidth, geometry.outputHeight};
        // 広げて描けないときは、画面の大きさのまま送ります。
        int[] crop = settings().crop(width, height);
        return new int[] {crop[2], crop[3]};
    }
    /** 予約中の撮影を取り消します。 */
    private void cancelRequest() {
        requested = false;
        if (requestSeries == null) return;
        CameraSeries canceled = requestSeries; requestSeries = null;
        canceled.unreserve(); client.seriesChanged(this, canceled);
    }
    private void shutter(int trigger) {
        // インターバル撮影中の撮影操作は、停止の操作です。
        if (interval.running()) { stopInterval(); cancelRequest(); updateButtons(); return; }
        if (burst.running() || selectingFocus) return;
        if (requested || client.exposing(this)) return;
        settings().validate(); profiles.storage.validate();
        if (!client.canQueue(geometry())) { result("保存待ちの写真が多いため撮影できません。保存が進むまでお待ちください", false); return; }
        if (!approval.request(geometry(), textureLimit)) {
            result("推奨上限を超えています。保存に時間と一時ディスク領域が必要です。「確認して撮影」または同じ撮影操作をもう一度行うと続行します。", false); updateButtons(); return;
        }
        if (settings().interval && settings().intervalStopInvalid()) {
            result("停止タイマーの値は1以上を入力してください", false); return;
        }
        if (settings().interval) {
            // すぐに1枚目を撮り、もう一度の撮影操作で止めるまで撮り続けます。チャットには開始と終了の1回ずつ知らせます。
            intervalSeries = new CameraSeries("インターバル撮影", false, profiles.storage.prefix, new java.util.Date());
            // パネルは開いたままにし、撮影中も設定を変えられるようにします。
            interval.start(System.nanoTime());
            String timer = CameraInterval.stopLabel(settings().intervalStopValue(), settings().intervalStopUnit);
            client.announce("インターバル撮影を開始しました（" + CameraSettings.intervalLabel(settings().intervalSeconds) + "ごと・"
                + (timer == null ? "" : timer + "・") + "フォルダー " + intervalSeries.folder() + "）。もう一度撮影操作をすると止まります");
            updateButtons();
            return;
        }
        if (settings().burst) {
            burst.start(System.nanoTime(), settings().burstRate, trigger);
            series = new CameraSeries(profiles.storage.prefix, new java.util.Date());
            if (panel) { panel = false; initGui(); }
            CameraGeometry geometry = geometry();
            if (burstView == null && CameraBurstView.eligible(settings(), previewFov(), geometry, CameraCaptureRenderer.renderLimit())) {
                closeSpoutView();
                // 撮影は次のフレームから、広げた描画先で行います。
                burstView = new CameraBurstView(this, settings(), profiles.storage, geometry, series);
                updateButtons();
                return;
            }
        }
        if (settings().shutter && panel) { panel = false; initGui(); }
        requested = true; requestedRepeat = false; captureDelay = settings().shutter ? 0 : 1;
        requestSeries = series; if (series != null) series.reserve();
        updateButtons();
    }
    private CameraGeometry geometry() {
        // 写真の大きさは、Spout出力のために描画先を広げている間もウィンドウを基準にします。
        return spoutEnlarged() ? new CameraGeometry(spoutView.windowWidth(), spoutView.windowHeight(), settings(), textureLimit)
            : new CameraGeometry(mc.displayWidth, mc.displayHeight, settings(), textureLimit);
    }
    private void close() {
        try { CameraConfig.save(profiles); persisted = true; client.forget(this); mc.displayGuiScreen(null); }
        catch (RuntimeException exception) { result("設定を保存できません: " + exception.getMessage(), false); }
    }
    public void result(String text, boolean success) {
        if (!success) { stopBurst(); stopInterval(); }
        message = text == null ? "撮影に失敗しました" : text; error = !success; messageUntil = 0;
    }
    @Override public void onGuiClosed() {
        if (suspended || client.controllingPlayer(this)) return;
        dispose(true);
    }
    private void dispose(boolean restoreView) {
        if (closed) return;
        client.cancelExposure(this);
        closed = true; cancelRequest(); stopBurst(); stopInterval(); abortBurstView(); closeSpoutView();
        client.forget(this);
        try { if (!persisted) CameraConfig.save(profiles); }
        catch (RuntimeException exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("カメラ設定を保存できませんでした", exception);
        } finally {
            if (camera != null) camera.close(); if (restoreView && original != null) original.restore(mc.gameSettings);
            exposure.close(); depth.close(); postEffects.close();
            if (restoreView) { Mouse.setGrabbed(false); Keyboard.enableRepeatEvents(false); }
        }
    }
    @Override public boolean doesGuiPauseGame() { return false; }
    @Override protected void keyTyped(char character, int key) {
        if (mc.currentScreen != this) return;
        if (key == client.openKey().getKeyCode()) { close(); return; }
        if (selectingFocus) {
            if (key == Keyboard.KEY_ESCAPE || key == client.settingsKey().getKeyCode()) leaveFocusSelection();
            return;
        }
        // 停止タイマーの入力中は、Enter・Escも入力の終了に使います。
        if (panel && controls.keyTyped(character, key)) return;
        if (key == client.settingsKey().getKeyCode()) { togglePanel(); return; }
        if (key == Keyboard.KEY_ESCAPE) { if (panel) togglePanel(); else openWindow(new GuiIngameMenu()); return; }
        if (positionNameField != null && positionNameField.isFocused()) { positionNameField.textboxKeyTyped(character, key); positionName = positionNameField.getText(); armed = 0; return; }
        if (presetNameField != null && presetNameField.isFocused()) { presetNameField.textboxKeyTyped(character, key); presetName = presetNameField.getText(); armed = 0; return; }
        if (key != 0 && key == client.playerControlKey().getKeyCode()) { if (!Keyboard.isRepeatEvent()) client.controlPlayer(this); return; }
        if (key != 0 && key == client.spoutKey().getKeyCode()) { if (!Keyboard.isRepeatEvent()) toggleSpout(); return; }
        if (mc.gameSettings.keyBindInventory.getKeyCode() != 0 && key == mc.gameSettings.keyBindInventory.getKeyCode()) { openInventory(); return; }
        if (mc.gameSettings.keyBindChat.getKeyCode() != 0 && key == mc.gameSettings.keyBindChat.getKeyCode()) { openWindow(new GuiChat()); return; }
        if (mc.gameSettings.keyBindCommand.getKeyCode() != 0 && key == mc.gameSettings.keyBindCommand.getKeyCode()) { openWindow(new GuiChat("/")); return; }
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) captureFromKeyboard(key);
    }
    void captureFromKeyboard(int key) {
        if (Keyboard.isRepeatEvent()) return;
        try { shutter(key); } catch (RuntimeException exception) { result(exception.getMessage(), false); }
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (!panel) return;
        if (positions != null && positions.clickPopup(x, y)) return;
        if (presets != null && presets.clickPopup(x, y) || controls.clickPopup(x, y)) return;
        if (positionNameField != null) positionNameField.mouseClicked(x, y, button);
        if (presetNameField != null) presetNameField.mouseClicked(x, y, button);
        controls.mouseClicked(x, y, button);
        boolean panelWasOnLeft = profiles.info.panelOnLeft;
        super.mouseClicked(x, y, button);
        // 同じクリックが移動後のボタンに届かないよう、入力処理後に配置を更新します。
        if (panelWasOnLeft != profiles.info.panelOnLeft) initGui();
    }
    @Override public void handleMouseInput() {
        if (mc.currentScreen != this) return;
        int button = Mouse.getEventButton(); boolean down = Mouse.getEventButtonState();
        if (button >= 0 && !down) releaseBurst();
        if (selectingFocus) {
            if (button == 1 && down) leaveFocusSelection();
            if (button == 0 && down) pickFocus((Mouse.getEventX() + 0.5) / mc.displayWidth,
                1 - (Mouse.getEventY() + 0.5) / mc.displayHeight);
            return;
        }
        int binding = button - 100;
        if (button >= 0 && down && binding == client.settingsKey().getKeyCode()) { togglePanel(); return; }
        if (button >= 0 && down && binding == client.openKey().getKeyCode()) { close(); return; }
        if (button >= 0 && down && binding == client.playerControlKey().getKeyCode()) { client.controlPlayer(this); return; }
        if (button >= 0 && down && binding == client.spoutKey().getKeyCode()) { toggleSpout(); return; }
        if (button >= 0 && down && binding == mc.gameSettings.keyBindInventory.getKeyCode()) { openInventory(); return; }
        if (button >= 0 && down && binding == mc.gameSettings.keyBindChat.getKeyCode()) { openWindow(new GuiChat()); return; }
        if (button >= 0 && down && binding == mc.gameSettings.keyBindCommand.getKeyCode()) { openWindow(new GuiChat("/")); return; }
        if (panel) {
            super.handleMouseInput(); int wheel = Mouse.getEventDWheel();
            if (wheel != 0) {
                int x = Mouse.getX() * width / mc.displayWidth, y = height - Mouse.getY() * height / mc.displayHeight - 1;
                if (positions != null && positions.expanded()) positions.wheel(x, y, wheel > 0 ? 1 : -1);
                else if (positions != null && positions.wheel(x, y, wheel > 0 ? 1 : -1)) { }
                else if (presets != null && presets.expanded()) presets.wheel(x, y, wheel > 0 ? 1 : -1);
                else if (presets == null || !presets.wheel(x, y, wheel > 0 ? 1 : -1)) controls.wheel(x, y, wheel > 0 ? 1 : -1);
            }
        } else {
            int wheel = Mouse.getEventDWheel();
            if (wheel != 0) zoom.wheel(settings(), wheel > 0 ? 1 : -1, System.nanoTime());
            if (button == 0 && down) try { shutter(-100); } catch (RuntimeException exception) { result(exception.getMessage(), false); }
        }
    }
    boolean fullResolutionFrame() { return requested || client.exposing(this) || burstView != null; }

    @Override public void drawScreen(int x, int y, float ticks) {
        CameraStyle.refresh();
        releaseBurst();
        long now = System.nanoTime();
        if (burstView == null && burst.ready(now, requested || client.exposing(this)) && !panel && Display.isActive()) {
            // 保存待ちが多いときは、その時刻の撮影を見送ります。遅れた分をまとめて撮ることはしません。
            if (client.canQueue(geometry())) {
                requested = true; requestedRepeat = true; captureDelay = 0;
                requestSeries = series; if (series != null) series.reserve();
            } else {
                if (series != null) series.skipped();
                burst.captured(now, settings().burstRate);
            }
        }
        // 停止タイマー: 時間は撮影の途中でも、枚数は最後の1枚を撮り終えた時点で止めます。
        if (interval.running() && intervalSeries != null && CameraInterval.remaining(interval.elapsed(now), intervalSeries.taken(),
            settings().intervalStopValue(), settings().intervalStopUnit) == 0 && (settings().intervalStopUnit != 3 || !requested)) {
            stopInterval(); cancelRequest(); updateButtons();
        }
        if (interval.ready(now, requested || client.exposing(this))) {
            // シャッターブレは視点の動きを使うため、パネルを開いている間はその時刻の撮影を見送ります。
            if (client.canQueue(geometry()) && !(panel && settings().shutter)) {
                requested = true; requestedRepeat = true; captureDelay = 0;
                requestSeries = intervalSeries; if (intervalSeries != null) intervalSeries.reserve();
            } else {
                if (intervalSeries != null) intervalSeries.skipped();
                interval.captured(now, settings().intervalSeconds);
            }
        }
        // Spout出力のために広げているフレームでは撮らず、元の大きさで描く次のフレームまで待ちます。
        if (requested && !spoutEnlarged() && captureDelay-- <= 0 && mc.theWorld != null && mc.thePlayer != null) {
            requested = false; requestedRepeat = false;
            CameraSeries shot = requestSeries; requestSeries = null;
            try {
                if (shot != null && shot == intervalSeries) interval.captured(System.nanoTime(), settings().intervalSeconds);
                else burst.captured(System.nanoTime(), settings().burstRate);
                client.capture(this, settings(), profiles.storage, ticks, shot);
            }
            catch (RuntimeException exception) {
                // 描画の途中で失敗すると次のフレームで別のMODが落ちることがあるため、原因を追えるよう記録します。
                org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("撮影に失敗しました", exception);
                result(exception.getMessage(), false);
            }
            finally { if (shot != null) { shot.unreserve(); client.seriesChanged(this, shot); } }
        }
        drawBackdrop(width, height, ticks, true);
        if (selectingFocus && drawFocusSelection()) return;
        x = Mouse.getX() * width / mc.displayWidth;
        y = height - Mouse.getY() * height / mc.displayHeight - 1;
        status();
        if (panel) {
            drawPanelFrame();
            updateButtons(); super.drawScreen(x, y, ticks);
            if (positionNameField != null) CameraStyle.field(positionNameField, false);
            if (presetNameField != null) CameraStyle.field(presetNameField, false);
            controls.drawFields();
            controls.drawHeadings();
            if (controls.hasSliders() && height >= 275)
                fontRendererObj.drawString("±: 微調整 / Shift: x10 / Ctrl: x100", panelX() + 8, height - 57, CameraStyle.TEXT_HINT);
            controls.drawPopups(x, y, height);
            if (positions != null) positions.popup(x, y, height);
            if (presets != null) presets.popup(x, y, height);
        }
        boolean busy = requested || client.saving() || series != null || intervalSeries != null;
        if (busy) messageUntil = 0;
        if (!busy && !message.isEmpty() && messageUntil == 0) {
            int available = Math.max(1, infoWidth() - 16);
            messageUntil = System.nanoTime() + CameraNotice.duration(message, fontRendererObj.listFormattedStringToWidth(message, available).size());
        }
        if (busy || !message.isEmpty() && System.nanoTime() < messageUntil) {
            int available = Math.max(1, infoWidth() - 16);
            int left = profiles.info.panelOnLeft ? width - infoWidth() + 4 : 4;
            String progress = client.exposing(this) ? "露光中です。移動・視点操作でモーションブラーを加えられます..."
                : series != null ? series.progress(client.queued())
                : intervalSeries != null ? intervalSeries.progress(client.queued(), interval.remaining(System.nanoTime())) + intervalTimer()
                : requested ? "撮影中です..." : "保存中です（保存待ち " + client.queued() + "枚）...";
            List<String> lines = fontRendererObj.listFormattedStringToWidth(busy ? progress : message, available);
            int top = Math.max(6, height - 12 - lines.size() * 10);
            drawRect(left, top - 5, left + available + 8, top + lines.size() * 10 + 3, 0xC0000000);
            for (String line : lines) { drawString(fontRendererObj, line, left + 4, top, busy ? 0xFFE699 : error ? 0xFF7777 : 0x88FFAA); top += 10; }
        } else message = "";
    }
    private boolean insideFocusArea(double u, double v) {
        int w = mc.displayWidth, h = mc.displayHeight;
        int[] crop = settings().crop(w, h);
        return u * w >= crop[0] && u * w < crop[0] + crop[2] && v * h >= crop[1] && v * h < crop[1] + crop[3];
    }
    private void pickFocus(double u, double v) {
        if (focusLockedUntil != 0 || depth.focus().pending() || !insideFocusArea(u, v)) return;
        focusMiss = false;
        depth.focus().request(u, v);
    }
    private void leaveFocusSelection() {
        selectingFocus = false;
        focusLockedUntil = 0;
        depth.focus().finish();
    }
    private boolean drawFocusSelection() {
        CameraFocus focus = depth.focus();
        long now = System.nanoTime();
        if (focus.pending()) {
            double distance = focus.finish();
            focusMiss = !Double.isFinite(distance);
            if (!focusMiss) {
                settings().focusDistance = distance;
                focusLockedUntil = now + 700_000_000L;
            }
        }
        if (focusLockedUntil != 0 && now - focusLockedUntil >= 0) {
            leaveFocusSelection();
            return false;
        }
        boolean locked = focusLockedUntil != 0;
        double u = locked ? focus.u() : (Mouse.getX() + 0.5) / mc.displayWidth;
        double v = locked ? focus.v() : 1 - (Mouse.getY() + 0.5) / mc.displayHeight;
        String hint = locked ? String.format(Locale.ROOT, "合焦 %.1f blocks", settings().focusDistance)
            : focusMiss ? "距離を取得できません。別の位置を選択"
            : "撮影範囲を左クリック / Esc・右クリックで戻る";
        int halfText = (fontRendererObj.getStringWidth(hint) + 12) / 2;
        drawRect(width / 2 - halfText, height - 24, width / 2 + halfText, height - 8, 0xB0000000);
        drawCenteredString(fontRendererObj, hint, width / 2, height - 20, focusMiss ? 0xFFE699 : 0xFFFFFF);
        int x = CameraFocus.pixelIndex(u, width), y = CameraFocus.pixelIndex(v, height);
        int color = locked ? 0xFF88FFAA : insideFocusArea(u, v) ? 0xFFFFFFFF : 0x88999999;
        drawRect(x - 12, y - 12, x + 12, y - 11, color);
        drawRect(x - 12, y + 11, x + 12, y + 12, color);
        drawRect(x - 12, y - 11, x - 11, y + 11, color);
        drawRect(x + 11, y - 11, x + 12, y + 11, color);
        return true;
    }
    /** メニューやチャットを開いている間、ワールドを描いた直後に効果をかけて送ります。 */
    void composeMenu(float partialTicks) { compose(partialTicks, false); }
    /** 映像の上に、構図の枠だけを描きます。画面用の行列も整えます。 */
    void drawMenuBackdrop() {
        ScaledResolution resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        drawFrame(resolution.getScaledWidth(), resolution.getScaledHeight());
    }
    private void drawBackdrop(int viewWidth, int viewHeight, float partialTicks, boolean capture) {
        compose(partialTicks, capture);
        drawFrame(viewWidth, viewHeight);
    }
    private void compose(float partialTicks, boolean capture) {
        try {
            postEffects.apply(previewFov, settings(), depth, partialTicks);
            postEffectsError = false;
        } catch (RuntimeException exception) {
            if (!postEffectsError) { postEffectsError = true; result(exception.getMessage(), false); }
        }
        if (burstView != null) {
            try { if (capture) burstView.sample(client, burst, System.nanoTime()); }
            catch (RuntimeException exception) { abortBurstView(); result("連写の撮影に失敗しました: " + exception.getMessage(), false); }
            if (burstView != null) burstView.finish(true);
        }
        if (capture) client.advanceExposure(this, frameTime);
        exposure.preview(settings().exposure);
        // 枠・パネル・情報表示を重ねる前の映像を送ります。
        try { client.spout().frame(settings(), spoutOutput()); }
        catch (RuntimeException exception) { result(exception.getMessage(), false); }
        finishSpoutFrame();
    }
    private void drawFrame(int viewWidth, int viewHeight) {
        mc.entityRenderer.setupOverlayRendering(); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_FOG); GL11.glColor4f(1, 1, 1, 1);
        mask(viewWidth, viewHeight);
    }
    @Override public void updateScreen() { controls.updateCursor(); if (positionNameField != null) positionNameField.updateCursorCounter(); if (presetNameField != null) presetNameField.updateCursorCounter();
        // 日本語入力のMODは文字を欄へ直接書き込むことがあるため、中身も見ます。
        if (positionNameField != null && positionNameField.isFocused()) positionName = positionNameField.getText();
        if (presetNameField != null && presetNameField.isFocused()) presetName = presetNameField.getText();
    }
    private void status() {
        // 出力中の印は、情報表示をたたんでいても出します。
        String spout = client.spout().status();
        if (infoCollapsed && spout.isEmpty()) return;
        double scale = profiles.info.scale / 100.0;
        int available = Math.max(9, (int) ((infoWidth() - 8) / scale) - 8);
        CameraGeometry geometry = geometry();
        boolean playerControl = client.controllingPlayer(this);
        String[] entries = {
            String.format(Locale.ROOT, "レンズ %.1f mm / 画角 %.1f度", settings().focalLength(), settings().fov),
            String.format(Locale.ROOT, "露出 %+.1f EV", settings().exposure / 100.0)
                + (settings().shutter ? " / シャッター " + CameraSettings.SHUTTER_LABELS[settings().shutterSpeed] + " 秒" : ""),
            "縦横比 " + settings().aspectLabel() + " / 黒帯 " + CameraSettings.BAR_LABELS[settings().barMode],
            "PNG " + geometry.outputWidth + " x " + geometry.outputHeight + " px / " + settings().photoSizeLabel(),
            keyName(client.settingsKey().getKeyCode()) + ": 設定 / Enter: "
                + (interval.running() ? "インターバル停止" : settings().interval ? "インターバル開始" : settings().burst ? "長押しで連写" : "撮影")
                + " / Esc: メニュー / " + keyName(mc.gameSettings.keyBindChat.getKeyCode()) + ": チャット"
                + " / " + keyName(mc.gameSettings.keyBindInventory.getKeyCode())
                + (DriverContext.isDriverMount(mc.thePlayer.ridingEntity) ? ": RTMインベントリ" : ": インベントリ"),
            String.format(Locale.ROOT, "移動 %.2f blocks/s / 視点 %.2f倍", profiles.navigation.movement, profiles.navigation.look)
                + (profiles.navigation.followMode == CameraNavigation.FollowMode.OFF ? "" : " / 追従: " + profiles.navigation.followMode.label
                    + (profiles.navigation.followsView() ? " + 視点" : "")),
            panel || playerControl ? "" : "WASD: 水平 / Space・左Shift: 上下 / Alt: 微調整",
            "プレイヤー表示: " + settings().playerVisibility.label
                + (settings().depthOfField ? String.format(Locale.ROOT, " / 合焦 %.1f blocks / 強さ %.0f%%", settings().focusDistance, settings().blurStrength) : "")
                + (burst.running() && series != null ? String.format(Locale.ROOT, " / 連写中 設定 %.1f・実測 %.1f枚/秒", settings().burstRate, series.rate()) : "")
                + (interval.running() ? " / インターバル撮影中 " + CameraSettings.intervalLabel(settings().intervalSeconds) + "ごと" + intervalTimer() : "")
        };
        GL11.glPushMatrix();
        GL11.glTranslated(profiles.info.panelOnLeft ? width - 4 : 4, panel ? 25 : 4, 0);
        GL11.glScaled(scale, scale, 1);
        try {
            int y = 2;
            if (!spout.isEmpty()) y = statusLines("● " + spout, y, available, client.spout().failed() ? 0xFF7777 : 0xFFE699);
            if (infoCollapsed) return;
            if (playerControl || profiles.info.visible[4]) {
                String mode = (playerControl ? "プレイヤー操作" : "カメラ操作") + " / " + keyName(client.playerControlKey().getKeyCode()) + "で切替";
                y = statusLines(mode, y, available, playerControl ? 0xFFE699 : 0xFFFFFF);
            }
            for (int i = 0; i < entries.length; i++) if (profiles.info.visible[i] && !entries[i].isEmpty()) {
                int color = i == 3 && geometry.exceedsRecommended(textureLimit) ? 0xFF7777 : 0xFFFFFF;
                y = statusLines(entries[i], y, available, color);
            }
        } finally { GL11.glPopMatrix(); }
    }
    private int statusLines(String text, int y, int available, int color) {
        for (Object segment : fontRendererObj.listFormattedStringToWidth(text, available)) {
            String line = (String) segment;
            int span = fontRendererObj.getStringWidth(line) + 8;
            int left = profiles.info.panelOnLeft ? -span : 0;
            drawRect(left, y - 1, left + span, y + 10, CameraStyle.INFO_BACK);
            fontRendererObj.drawString(line, left + 4, y, color == 0xFFFFFF ? CameraStyle.ON_PHOTO : color);
            y += 11;
        }
        return y;
    }
    private static String keyName(int key) { return key == 0 ? "未割当" : GameSettings.getKeyDisplayString(key); }
    private void mask(int width, int height) {
        int[] crop = settings().crop(mc.displayWidth, mc.displayHeight);
        int left = crop[0] * width / mc.displayWidth, top = crop[1] * height / mc.displayHeight;
        int right = (crop[0] + crop[2]) * width / mc.displayWidth, bottom = (crop[1] + crop[3]) * height / mc.displayHeight;
        drawRect(0, 0, left, height, 0x80000000); drawRect(right, 0, width, height, 0x80000000);
        drawRect(left, 0, right, top, 0x80000000); drawRect(left, bottom, right, height, 0x80000000);
        CameraGrid.draw(left, top, right, bottom, settings().grid);
    }
}

