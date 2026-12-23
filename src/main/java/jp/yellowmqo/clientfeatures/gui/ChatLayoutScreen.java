package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import jp.yellowmqo.clientfeatures.chat.ChatLayout;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Chat Layoutの詳細設定です。顔の表示とチャットの上移動をタブで切り替え、各タブの下に有効・無効を置きます。 */
public final class ChatLayoutScreen extends SettingsScreen {
    public static final int HEADS = 0, SHIFT = 1, LOG_OFFSET = 2, INPUT_OFFSET = 3, DRIVER_ONLY = 4;
    private static final int DONE = 5, DISCARD = 6, FIRST_TAB = 20;
    static final String[] TABS = {ChatLayout.HEADS_TITLE, ChatLayout.SHIFT_TITLE};
    /** タブの下の有効・無効の切り替えと、上移動の設定行の位置です。 */
    static final int TOGGLE_Y = 38, ROW_Y = 61;
    private final GuiScreen parent;
    private int section;
    private boolean heads = ChatLayout.heads, shift = ChatLayout.shift, driverOnly = ChatLayout.driverOnly;
    private int logOffset = ChatLayout.offsetUp, inputOffset = ChatLayout.inputOffsetUp;

    public ChatLayoutScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        settingStates.track(HEADS, () -> heads, value -> heads = value, ChatLayout.DEFAULT_HEADS);
        settingStates.track(SHIFT, () -> shift, value -> shift = value, ChatLayout.DEFAULT_SHIFT);
        settingStates.track(LOG_OFFSET, () -> logOffset, value -> logOffset = value, ChatLayout.DEFAULT_LOG_OFFSET);
        settingStates.track(INPUT_OFFSET, () -> inputOffset, value -> inputOffset = value, ChatLayout.DEFAULT_INPUT_OFFSET);
        settingStates.track(DRIVER_ONLY, () -> driverOnly, value -> driverOnly = value, ChatLayout.DEFAULT_DRIVER_ONLY);
        settingStates.hideStatuses(HEADS, SHIFT);
        // 2つの移動量は「実際の画面で調整...」の1行にまとめ、復元ボタンと未保存マークを共有します。
        settingStates.group(LOG_OFFSET, INPUT_OFFSET);
    }

    @Override public GuiScreen settingsParent() { return parent; }

    public int section() { return section; }
    @Override protected String[] pageRoutes() { return new String[] {ChatLayout.TITLE + "/0", ChatLayout.TITLE + "/1"}; }
    public void selectSection(int next) {
        next = Math.max(0, Math.min(TABS.length - 1, next));
        if (section == next) return;
        section = next;
        if (mc != null) initGui();
    }
    /** 設定項目がどのタブにあるかを返します。 */
    public static int sectionOf(int id) { return id == HEADS ? 0 : 1; }

    int logOffset() { return logOffset; }
    int inputOffset() { return inputOffset; }
    void moveShift(int log, int input) { logOffset = log; inputOffset = input; }
    /** 実際のチャットを開いて移動量を変える画面です。 */
    ChatShiftScreen shiftSettings() {
        selectSection(1);
        return new ChatShiftScreen(this);
    }
    /** 調整を始められない理由です。始められるならnullです。 */
    static String adjustBlocked(boolean shift, boolean inWorld) {
        return !shift ? "Chat Shiftを有効にすると調整できます" : !inWorld ? "ワールドに入ると調整できます" : null;
    }
    private String adjustBlocked() { return adjustBlocked(shift, mc != null && mc.theWorld != null && mc.thePlayer != null); }

    @Override public void applyDraft() {
        boolean oldHeads = ChatLayout.heads, oldShift = ChatLayout.shift, oldDriver = ChatLayout.driverOnly;
        int oldLog = ChatLayout.offsetUp, oldInput = ChatLayout.inputOffsetUp;
        ChatLayout.heads = heads; ChatLayout.shift = shift; ChatLayout.driverOnly = driverOnly;
        ChatLayout.offsetUp = logOffset; ChatLayout.inputOffsetUp = inputOffset;
        try { ChatLayout.save(); }
        catch (RuntimeException exception) {
            ChatLayout.heads = oldHeads; ChatLayout.shift = oldShift; ChatLayout.driverOnly = oldDriver;
            ChatLayout.offsetUp = oldLog; ChatLayout.inputOffsetUp = oldInput;
            throw exception;
        }
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        addSettingTabs(FIRST_TAB, section, 0, tab -> tab == 0 ? hasPendingSettings(HEADS)
            : hasPendingSettings(SHIFT, LOG_OFFSET, INPUT_OFFSET, DRIVER_ONLY), TABS);
        // 共通処理で付く未保存マーク用の余白を差し引き、設定行の両端をタブ群に揃えます。
        int left = settingsTabsLeft() - SettingStates.STATUS_INSET;
        int span = settingsTabsWidth() + SettingStates.STATUS_INSET;
        if (section == 0) {
            buttonList.add(new ToggleButton(HEADS, left, TOGGLE_Y, span, TABS[0] + ": ", heads));
        } else {
            buttonList.add(new ToggleButton(SHIFT, left, TOGGLE_Y, span, TABS[1] + ": ", shift));
            // 上移動が無効の間は、適用条件と調整を操作できないようにします。値は保持します。
            GuiButton condition = new GuiButtonExt(DRIVER_ONLY, left, ROW_Y, span, 20, driverOnly ? "適用条件: RTMの運転席のみ" : "適用条件: 常時");
            condition.enabled = shift;
            GuiButton adjust = new GuiButtonExt(LOG_OFFSET, left, ROW_Y + 23, span, 20, "実際の画面で調整...");
            adjust.enabled = adjustBlocked() == null;
            buttonList.add(condition); buttonList.add(adjust);
        }
        buttonList.add(new GuiButton(DONE, settingsLeft(), height - 28, settingsColumnWidth(), 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, settingsRightColumn(), height - 28, settingsColumnWidth(), 20, "破棄"));
        installSettings(DONE, DISCARD, false);
    }

    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        if (section == 0) {
            // 設定が有効・無効だけのタブには、機能の説明を切り替えの下に表示します。
            int top = TOGGLE_Y + 30;
            for (String line : description(section)) {
                drawCenteredString(fontRendererObj, line, width / 2, top, 0xA0A0A0);
                top += 12;
            }
        } else {
            // 今の移動量と、調整できないときはその理由を、調整の行の下に出します。
            int top = ROW_Y + 23 + 26;
            drawCenteredString(fontRendererObj, "ログ: " + logOffset + " px   入力欄: " + inputOffset + " px", settingsTabsLeft() + settingsTabsWidth() / 2, top, 0xE0E0E0);
            String blocked = adjustBlocked();
            if (blocked != null) drawCenteredString(fontRendererObj, blocked, settingsTabsLeft() + settingsTabsWidth() / 2, top + 12, 0xA0A0A0);
        }
        super.drawSettingsScreen(x, y, ticks);
    }

    static java.util.List<String> description(int section) {
        if (section == 0) return java.util.Arrays.asList("チャットの各メッセージの左端に送信者の顔を表示します。",
            "近くにいないプレイヤーの顔は、名前から公式のスキンを取得します。");
        return java.util.Collections.emptyList();
    }

    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || button instanceof SettingResetButton || mouseX < button.xPosition || mouseX >= button.xPosition + button.width
                || mouseY < button.yPosition || mouseY >= button.yPosition + button.height) continue;
            java.util.List<String> help = help(button.id);
            if (help != null) drawHoveringText(help, Math.min(mouseX, width - 280), mouseY, fontRendererObj);
        }
    }

    static java.util.List<String> help(int id) {
        if (id == HEADS) return java.util.Arrays.asList("チャットの各メッセージの左端に送信者の顔を表示します",
            "帽子レイヤーはゲーム内と同じく顔より一回り大きく重ねます");
        if (id == SHIFT) return java.util.Arrays.asList("チャットログと入力欄を個別に上へ移動します");
        if (id == LOG_OFFSET) return java.util.Arrays.asList("チャットを開いた画面で、ログと入力欄を上下にドラッグして動かします");
        return null;
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) { selectSection(button.id - FIRST_TAB); return; }
        if (button.id == HEADS) { heads = !heads; initGui(); }
        else if (button.id == SHIFT) { shift = !shift; initGui(); }
        else if (button.id == DRIVER_ONLY && shift) { driverOnly = !driverOnly; initGui(); }
        else if (button.id == LOG_OFFSET && adjustBlocked() == null) mc.displayGuiScreen(shiftSettings());
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) {
            restoreSettings();
            SettingsSession.discardRetained(this);
            mc.displayGuiScreen(parent);
        }
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            try {
                SettingsSession.retain(this);
                mc.displayGuiScreen(parent);
            } catch (Exception exception) { globalError(exception.getMessage()); }
        } else super.keyTyped(character, key);
    }
}
