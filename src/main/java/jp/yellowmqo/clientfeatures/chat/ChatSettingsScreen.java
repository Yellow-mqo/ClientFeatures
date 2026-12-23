package jp.yellowmqo.clientfeatures.chat;

import cpw.mods.fml.client.config.GuiButtonExt;
import jp.yellowmqo.clientfeatures.chat.Settings.WheelMode;
import jp.yellowmqo.clientfeatures.gui.ToggleButton;
import jp.yellowmqo.clientfeatures.gui.SettingStates;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public final class ChatSettingsScreen extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    private static final int FIRST_TAB = 10;
    private static final String[] TABS = {"Creative Inventory", Settings.WHEEL_TITLE, Settings.GUI_TITLE};
    public static final int WHEEL_ENABLED = 7, WHEEL_MODE = 9;
    public static final int THIRD_PERSON_CAB = 14, INVENTORY_ALIGNMENT = 15;
    public static final int WHEEL_AUTO_ON_MOUNT = 16, CUSTOM_BUTTON_PAGES = 17, OFFSET_HANDLES = 18;
    private final GuiScreen parent;
    private int section;
    private boolean creativeInventory = Settings.creativeInventory;
    private boolean thirdPersonCab = Settings.thirdPersonCab;
    private boolean inventoryAlignment = Settings.inventoryAlignment;
    private boolean customButtonPages = Settings.customButtonPages;
    private boolean offsetHandles = Settings.offsetHandles;
    private boolean masterControllerWheel = Settings.masterControllerWheel;
    private boolean masterControllerWheelAutoOnMount = Settings.masterControllerWheelAutoOnMount;
    private WheelMode masterControllerWheelMode = Settings.masterControllerWheelMode;
    public ChatSettingsScreen(GuiScreen parent) {
        this.parent = parent; settingStates = new jp.yellowmqo.clientfeatures.gui.SettingStates();
        settingStates.track(4, () -> creativeInventory, value -> creativeInventory = value, false);
        settingStates.track(THIRD_PERSON_CAB, () -> thirdPersonCab, value -> thirdPersonCab = value, false);
        settingStates.track(INVENTORY_ALIGNMENT, () -> inventoryAlignment, value -> inventoryAlignment = value, false);
        settingStates.track(CUSTOM_BUTTON_PAGES, () -> customButtonPages, value -> customButtonPages = value, false);
        settingStates.track(OFFSET_HANDLES, () -> offsetHandles, value -> offsetHandles = value, false);
        settingStates.track(WHEEL_ENABLED, () -> masterControllerWheel, value -> masterControllerWheel = value, false);
        settingStates.track(WHEEL_MODE, () -> masterControllerWheelMode, value -> masterControllerWheelMode = value, Settings.defaultWheelMode());
        settingStates.track(WHEEL_AUTO_ON_MOUNT, () -> masterControllerWheelAutoOnMount, value -> masterControllerWheelAutoOnMount = value, false);
        settingStates.hideStatuses(4, WHEEL_ENABLED, THIRD_PERSON_CAB, INVENTORY_ALIGNMENT, CUSTOM_BUTTON_PAGES, OFFSET_HANDLES);
    }
    @Override public void applyDraft() {
        boolean oldInventory = Settings.creativeInventory;
        boolean oldWheel = Settings.masterControllerWheel;
        boolean oldAutoOnMount = Settings.masterControllerWheelAutoOnMount;
        boolean oldCab = Settings.thirdPersonCab;
        boolean oldAlignment = Settings.inventoryAlignment;
        boolean oldPages = Settings.customButtonPages;
        boolean oldHandles = Settings.offsetHandles;
        WheelMode oldWheelMode = Settings.masterControllerWheelMode;
        Settings.creativeInventory = creativeInventory;
        Settings.thirdPersonCab = thirdPersonCab;
        Settings.inventoryAlignment = inventoryAlignment;
        Settings.customButtonPages = customButtonPages;
        Settings.offsetHandles = offsetHandles;
        Settings.masterControllerWheel = masterControllerWheel;
        Settings.masterControllerWheelAutoOnMount = masterControllerWheelAutoOnMount;
        Settings.masterControllerWheelMode = masterControllerWheelMode;
        try { Settings.save(); }
        catch (RuntimeException exception) {
            Settings.creativeInventory = oldInventory;
            Settings.thirdPersonCab = oldCab;
            Settings.inventoryAlignment = oldAlignment;
            Settings.customButtonPages = oldPages;
            Settings.offsetHandles = oldHandles;
            Settings.masterControllerWheel = oldWheel;
            Settings.masterControllerWheelAutoOnMount = oldAutoOnMount;
            Settings.masterControllerWheelMode = oldWheelMode;
            throw exception;
        }
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        addSettingTabs(FIRST_TAB, section, 0, tab -> {
            if (tab == 0) return hasPendingSettings(4);
            if (tab == 2) return hasPendingSettings(THIRD_PERSON_CAB, INVENTORY_ALIGNMENT, CUSTOM_BUTTON_PAGES, OFFSET_HANDLES);
            return hasPendingSettings(WHEEL_ENABLED, WHEEL_MODE, WHEEL_AUTO_ON_MOUNT);
        }, TABS);
        // 共通処理で付く未保存マーク用の余白を差し引き、設定行の両端をタブ群に揃えます。
        int left = settingsTabsLeft() - SettingStates.STATUS_INSET;
        int span = settingsTabsWidth() + SettingStates.STATUS_INSET;
        if (section == 0) {
            buttonList.add(new ToggleButton(4, left, 38, span, "", creativeInventory));
        } else if (section == 1) {
            buttonList.add(new ToggleButton(WHEEL_ENABLED, left, 38, span, "", masterControllerWheel));
            buttonList.add(new GuiButtonExt(WHEEL_MODE, left, 61, span, 20,
                "操作方式: " + masterControllerWheelMode.label));
            GuiButton autoOnMount = new ToggleButton(WHEEL_AUTO_ON_MOUNT, left, 84, span, "乗車時に自動ON: ", masterControllerWheelAutoOnMount);
            autoOnMount.enabled = masterControllerWheelMode == WheelMode.TOGGLE;
            buttonList.add(autoOnMount);
        } else {
            buttonList.add(new ToggleButton(INVENTORY_ALIGNMENT, left, 38, span, "インベントリの枠補正: ", inventoryAlignment));
            buttonList.add(new ToggleButton(THIRD_PERSON_CAB, left, 61, span, "三人称でも運転台UI: ", thirdPersonCab));
            buttonList.add(new ToggleButton(CUSTOM_BUTTON_PAGES, left, 84, span, "カスタムボタンのページ切替: ", customButtonPages));
            buttonList.add(new ToggleButton(OFFSET_HANDLES, left, 107, span, "オフセットの移動ハンドル: ", offsetHandles));
        }
        // 長いタブ名も収まるように、タブを2列にして設定欄を1段下げます。端数になった最後のタブは1段の全幅を使います。
        int available = settingsTabsWidth() - 4;
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) {
                int tab = button.id - FIRST_TAB;
                int column = tab % 2;
                boolean alone = tab == TABS.length - 1 && column == 0;
                int start = column * available / 2 + column * 4;
                int end = alone ? available + 4 : (column + 1) * available / 2 + column * 4;
                button.xPosition = settingsTabsLeft() + start;
                button.yPosition = 8 + (tab / 2) * 24;
                button.width = end - start;
            } else button.yPosition += 24;
        }
        buttonList.add(new GuiButton(5, settingsLeft(), height - 28, 150, 20, "完了"));
        buttonList.add(new GuiButton(6, settingsRightColumn(), height - 28, 150, 20, "破棄"));
        installSettings(5, 6, true);
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) { selectSection(button.id - FIRST_TAB); return; }
        if (button.id == THIRD_PERSON_CAB) { thirdPersonCab = !thirdPersonCab; initGui(); }
        if (button.id == INVENTORY_ALIGNMENT) { inventoryAlignment = !inventoryAlignment; initGui(); }
        if (button.id == CUSTOM_BUTTON_PAGES) { customButtonPages = !customButtonPages; initGui(); }
        if (button.id == OFFSET_HANDLES) { offsetHandles = !offsetHandles; initGui(); }
        if (button.id == 4) { creativeInventory = !creativeInventory; initGui(); }
        if (button.id == WHEEL_ENABLED) { masterControllerWheel = !masterControllerWheel; initGui(); }
        if (button.id == WHEEL_MODE) { masterControllerWheelMode = masterControllerWheelMode.next(); initGui(); }
        if (button.id == WHEEL_AUTO_ON_MOUNT && masterControllerWheelMode == WheelMode.TOGGLE) {
            masterControllerWheelAutoOnMount = !masterControllerWheelAutoOnMount; initGui();
        }
        if (button.id == 5) {
            if (completeSettings()) mc.displayGuiScreen(parent);
        }
        if (button.id == 6) mc.displayGuiScreen(parent);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == 1) mc.displayGuiScreen(parent); else super.keyTyped(character, key);
    }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        if (section == 0) {
            drawCenteredString(fontRendererObj, "Ctrl + インベントリキーで持ち物を開きます", width / 2, 94, 0xAAAAAA);
            drawCenteredString(fontRendererObj, "画面横のボタンで列車操作と持ち物を切り替えます", width / 2, 108, 0xAAAAAA);
        } else if (section == 1) {
            if (height >= 216) drawCenteredString(fontRendererObj, "上: W / 下: S　キー変更: 操作設定 > Client Features", width / 2, 138, 0xAAAAAA);
        }
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
    }

    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        if (section == 2) { drawGuiFixesTooltip(mouseX, mouseY); return; }
        if (section != 1) return;
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || mouseX < button.xPosition || mouseX >= button.xPosition + button.width
                || mouseY < button.yPosition || mouseY >= button.yPosition + button.height) continue;
            if (button.id == WHEEL_AUTO_ON_MOUNT) drawHoveringText(java.util.Arrays.asList(
                "「切り替え」方式でのみ使用できます", "運転席への乗車時に一度だけマスコン操作をONにします"), Math.min(mouseX, width - 280), mouseY, fontRendererObj);
            if (button.id == WHEEL_MODE) drawHoveringText(java.util.Arrays.asList(masterControllerWheelMode.help,
                "上: W相当 / 下: S相当", "操作キー: 操作設定 > Client Features > Notch Wheel"), Math.min(mouseX, width - 280), mouseY, fontRendererObj);
        }
    }

    /** GUI Fixesの各項目の説明です。設定行が4段あるため、説明はカーソルを合わせたときに出します。 */
    static java.util.List<String> guiFixesHelp(int id) {
        if (id == INVENTORY_ALIGNMENT) return java.util.Arrays.asList("運転席の各タブの背景の右端・下端の欠けを補正します");
        if (id == THIRD_PERSON_CAB) return java.util.Arrays.asList("F5の前方・後方視点でも運転台UIを表示します");
        if (id == CUSTOM_BUTTON_PAGES) return java.util.Arrays.asList("カスタムボタンが16個以上なら15個ずつページに分け、",
            "5段目の下の矢印で切り替えます");
        if (id == OFFSET_HANDLES) return java.util.Arrays.asList("設置型モデルのオフセット画面で、モデルを回り込む専用カメラ(右ドラッグ・ホイール)に切り替え、",
            "左のボタンで位置・回転・大きさを選び、矢印(1/64単位)・", "リング(1度単位)・中心の四角(上下に1/64単位)をドラッグします", "入力欄での数値入力もそのまま使えます");
        return null;
    }

    private void drawGuiFixesTooltip(int mouseX, int mouseY) {
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || mouseX < button.xPosition || mouseX >= button.xPosition + button.width
                || mouseY < button.yPosition || mouseY >= button.yPosition + button.height) continue;
            java.util.List<String> help = guiFixesHelp(button.id);
            if (help != null) drawHoveringText(help, Math.min(mouseX, width - 280), mouseY, fontRendererObj);
        }
    }

    public int section() { return section; }
    @Override protected String[] pageRoutes() { return new String[] {Settings.TITLE + "/0", Settings.TITLE + "/1", Settings.TITLE + "/2"}; }
    public void selectSection(int next) {
        if (section == next) return;
        section = next;
        initGui();
    }

    @Override public GuiScreen settingsParent() { return parent; }
}
