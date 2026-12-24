package jp.yellowmqo.clientfeatures.gui;

import jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.title.TitleSettingsScreen;

// 集計用の設定キーを、実際に操作できる画面と項目名へ対応付けます。
final class PendingChange {
    final String key, route, label;
    final int control;
    private PendingChange(String key, String route, String label, int control) {
        this.key = key; this.route = route; this.label = label; this.control = control;
    }
    boolean showsUnsavedStatus() {
        return !key.startsWith("enabled:") && !titleToggle()
            && !(route.startsWith("FrameScope/") && control == jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig.BUTTON_ENABLED)
            && !(route.equals(WorldInfoScreen.ROUTE) && control == WorldInfoScreen.ENABLED)
            && !(route.startsWith(jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE + "/") && (control == ChatLayoutScreen.HEADS || control == ChatLayoutScreen.SHIFT))
            && !(route.startsWith(RtmToolsSettings.TITLE + "/") && (control == 4 || control == RtmToolsScreen.WHEEL_ENABLED
                || control == RtmToolsScreen.THIRD_PERSON_CAB || control == RtmToolsScreen.INVENTORY_ALIGNMENT
                || control == RtmToolsScreen.CUSTOM_BUTTON_PAGES || control == RtmToolsScreen.OFFSET_HANDLES));
    }
    private boolean titleToggle() {
        return route.startsWith("TitleCanvas/") && (control == TitleSettingsScreen.SKIN_ENABLED || control == TitleSettingsScreen.PANORAMA_ENABLED);
    }
    int overviewControl() {
        if (route.equals("overview")) return control;
        if (route.equals(GeneralSettingsScreen.ROUTE)) return FeatureScreen.GENERAL;
        int index = 0;
        for (Feature feature : FeatureRegistry.all()) {
            if (route.equals(feature.title()) || route.startsWith(feature.title() + "/")
                    || feature.title().equals(MiniF3Screen.TITLE) && route.startsWith("FrameScope/")) {
                return index * 2 + (titleToggle() ? 0 : 1);
            }
            index++;
        }
        return -1;
    }
    static PendingChange sharedDestination(java.util.List<PendingChange> changes) {
        if (changes.isEmpty()) return null;
        PendingChange first = changes.get(0);
        for (PendingChange change : changes) if (!first.route.equals(change.route)) return null;
        return first;
    }
    static PendingChange of(String key) {
        if (key.startsWith("enabled:")) {
            String name = key.substring(8); int index = 0;
            for (Feature feature : FeatureRegistry.all()) {
                if (feature.title().equals(name)) return new PendingChange(key, "overview", name + " > 有効・無効", index * 2);
                index++;
            }
        }
        int end = key.lastIndexOf(':'), start = key.lastIndexOf(':', end - 1);
        String type = key.substring(0, start); int id = Integer.parseInt(key.substring(start + 1, end));
        int index = Integer.parseInt(key.substring(end + 1));
        if (type.equals(GeneralSettingsScreen.class.getName()))
            return new PendingChange(key, GeneralSettingsScreen.ROUTE, GeneralSettingsScreen.TITLE + " > テーマ", id);
        if (type.equals(StartupSettings.class.getName())) return startup(key, id, index);
        if (type.equals(jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig.class.getName())) return frameScope(key, id);
        if (type.equals(MinecraftFixesScreen.class.getName())) return minecraftFixes(key, id);
        if (type.equals(XaeroToolsScreen.class.getName())) return xaeroTools(key, id);
        if (type.equals(RailMapScreen.class.getName())) return railMap(key, id);
        if (type.equals(UtilitiesScreen.class.getName())) return utilities(key, id);
        if (type.equals(WorldInfoScreen.class.getName())) return worldInfo(key, id);
        if (type.equals(ChatLayoutScreen.class.getName())) return chatLayout(key, id);
        if (type.equals(RtmToolsScreen.class.getName())) return rtmTools(key, id);
        if (type.equals(jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.class.getName())) return camera(key, id);
        if (type.equals(KeyboardSettingsScreen.class.getName())) return keyboard(key, id);
        if (type.equals(TitleSettingsScreen.class.getName())) return titleCanvas(key, id);
        throw new IllegalArgumentException("移動先が見つからない設定です: " + key);
    }
    // 画面ごとの対応です。引数のidは、その画面の項目の番号です。
    private static PendingChange startup(String key, int id, int index) {
        if (id == StartupSettings.THEME) return new PendingChange(key, "DawnCanvas", "DawnCanvas > テーマ", id);
        if (id == 4) return new PendingChange(key, index == 0 ? "DawnCanvas/rtm" : "DawnCanvas/rtm/color/" + (index - 1),
            "DawnCanvas > RTM設定 > " + (index == 0 ? "登録画面の配色" : index == 1 ? "上段のバー" : "下段のバー"), index == 0 ? StartupSettings.RTM_TOGGLE : -1);
        if (id == 3) return new PendingChange(key, "DawnCanvas/logo", "DawnCanvas > " + (index == 0 ? "Minecraftのロゴ" : "Forgeのロゴ"), -1);
        String route = "DawnCanvas/" + (id >= 20 ? "memory/" + (id - 20) : "color/" + (id - 10));
        String[] colors = {"背景の色", "文字の色", "バー背景の色", "バー枠の色", "1段目のバーの色", "2段目のバーの色", "3段目のバーの色"};
        String[] memory = {"メモリ: 通常の色", "メモリ: 警告の色", "メモリ: 危険の色"};
        return new PendingChange(key, route, "DawnCanvas > " + (id >= 20 ? memory[id - 20] : colors[id - 10]), -1);
    }
    private static PendingChange frameScope(String key, int id) {
        if (id >= 14) {
            String label = id == 14 ? "文字サイズ" : id == 15 ? "表示位置" : "有効・無効";
            return new PendingChange(key, "FrameScope/0", "FrameScope > " + label, id);
        }
        if (id <= 3) return new PendingChange(key, "FrameScope/0", "FrameScope > 表示位置",
            jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig.BUTTON_FREE_POSITION);
        String[] names = {"基準位置", "横余白", "縦余白", "文字の影", "背景の表示", "文字色", "背景色", "集計期間", "ログイン待機", "現在FPS更新", "統計更新"};
        int section = id <= 7 ? 0 : 2;
        String route = id == 6 ? "FrameScope/0/text" : id == 7 ? "FrameScope/0/background" : "FrameScope/" + section;
        return new PendingChange(key, route, "FrameScope > " + names[id - 1], id == 6 || id == 7 ? -1 : id);
    }
    private static PendingChange minecraftFixes(String key, int id) {
        String toggle = MinecraftFixesScreen.title(id), title = toggle == null ? jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.CAPES_TITLE : toggle;
        String route = toggle == null || id == MinecraftFixesScreen.CAPES ? MinecraftFixesScreen.CAPES_ROUTE : MinecraftFixesScreen.GENERAL_ROUTE;
        String item = id == MinecraftFixesScreen.CAPE_SEGMENTS ? "上下の分割数" : id == MinecraftFixesScreen.CAPE_GRAVITY ? "重力"
            : id == MinecraftFixesScreen.CAPE_WIND ? "風"
            : id == MinecraftFixesScreen.CAPE_SWAY ? jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.CAPE_SWAY_TITLE : "有効・無効";
        return new PendingChange(key, route, "Minecraft Fixes > " + title + " > " + item, id);
    }
    private static PendingChange xaeroTools(String key, int id) {
        int section = id - XaeroToolsScreen.CAVE_LAYERS;
        return new PendingChange(key, XaeroToolsScreen.ROUTES[section], "Xaero Tools > " + XaeroToolsScreen.TABS[section] + " > 有効・無効", id);
    }
    private static PendingChange railMap(String key, int id) {
        int section = RailMapScreen.sectionOf(id);
        return new PendingChange(key, RailMapScreen.ROUTES[section], "Rail Map > " + RailMapScreen.TABS[section] + " > " + RailMapScreen.title(id), id);
    }
    private static PendingChange utilities(String key, int id) {
        if (id == UtilitiesScreen.BRIGHTNESS || id == UtilitiesScreen.BRIGHTNESS_MODE)
            return new PendingChange(key, UtilitiesScreen.BRIGHTNESS_ROUTE, "Utilities > " + jp.yellowmqo.clientfeatures.render.BrightnessBoost.TITLE
                + " > " + (id == UtilitiesScreen.BRIGHTNESS ? "有効・無効" : "補正方式"), id);
        if (id >= UtilitiesScreen.CALCULATOR) {
            String calculator = "Utilities > " + jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.TITLE + " > ";
            int theme = UtilitiesScreen.themeOfColor(id), color = UtilitiesScreen.colorIndexOf(id);
            if (theme >= 0) return new PendingChange(key, UtilitiesScreen.COLOR_ROUTE + color, calculator + UtilitiesScreen.colorTitle(theme, color), -1);
            return new PendingChange(key, UtilitiesScreen.CALCULATOR_ROUTE, calculator + (id == UtilitiesScreen.POSITION ? "位置"
                : id == UtilitiesScreen.NUMPAD ? "テンキー入力" : id == UtilitiesScreen.THEME ? "テーマ" : "有効・無効"), id);
        }
        return new PendingChange(key, UtilitiesScreen.GENERAL_ROUTE, "Utilities > " + UtilitiesScreen.title(id) + " > 有効・無効", id);
    }
    private static PendingChange worldInfo(String key, int id) {
        String route = WorldInfoScreen.ROUTE;
        if (id >= WorldInfoScreen.NUMBER_FIRST) {
            int number = id - WorldInfoScreen.NUMBER_FIRST;
            return new PendingChange(key, WorldInfoScreen.numberColorRoute(number),
                "World Info > 数値の色 > " + WorldInfoScreen.toneTreeLabel(number), -1);
        }
        String label;
        if (id >= WorldInfoScreen.LINE_FIRST) {
            boolean color = id >= WorldInfoScreen.COLOR_FIRST;
            jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line line =
                jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line.values()[id - (color ? WorldInfoScreen.COLOR_FIRST : WorldInfoScreen.LINE_FIRST)];
            label = WorldInfoScreen.treeLabel(line) + (color ? "の文字色" : "の表示");
            if (color) { route += "/color/" + line.key(); id = -1; }
        } else {
            if (id == WorldInfoScreen.COORDINATE_PATTERN) return new PendingChange(key, route, "World Info > 座標の書式", id);
            if (id == WorldInfoScreen.CLOCK_PATTERN) return new PendingChange(key, route, "World Info > 現実時間の書式", id);
            if (id == WorldInfoScreen.LINE_GAP || id == WorldInfoScreen.HORIZONTAL_PADDING) {
                return new PendingChange(key, route + "/appearance",
                    id == WorldInfoScreen.LINE_GAP ? "World Info > 行の隙間" : "World Info > 背景の左右余白", id);
            }
            String[] names = {"", "有効・無効", "文字サイズ", "表示位置", "影・背景", "速度の単位", "文字の影", "背景", "背景色"};
            label = names[id];
            if (id >= WorldInfoScreen.SHADOW) route += "/appearance";
            if (id == WorldInfoScreen.BACKGROUND_COLOR) { route += "/color"; id = -1; }
        }
        return new PendingChange(key, route, "World Info > " + label, id);
    }
    private static PendingChange chatLayout(String key, int id) {
        String title = jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE;
        int tab = ChatLayoutScreen.sectionOf(id);
        String setting = id == ChatLayoutScreen.LOG_OFFSET ? "ログの上移動" : id == ChatLayoutScreen.INPUT_OFFSET ? "入力欄の上移動"
            : id == ChatLayoutScreen.DRIVER_ONLY ? "適用条件" : "有効・無効";
        return new PendingChange(key, title + "/" + tab, title + " > " + ChatLayoutScreen.TABS[tab] + " > " + setting,
            // 2つの移動量は1つの行にまとめているため、どちらの変更もその行へ移動します。
            id == ChatLayoutScreen.INPUT_OFFSET ? ChatLayoutScreen.LOG_OFFSET : id);
    }
    private static PendingChange rtmTools(String key, int id) {
        if (id == RtmToolsScreen.THIRD_PERSON_CAB || id == RtmToolsScreen.INVENTORY_ALIGNMENT
            || id == RtmToolsScreen.CUSTOM_BUTTON_PAGES || id == RtmToolsScreen.OFFSET_HANDLES)
            return new PendingChange(key, RtmToolsSettings.TITLE + "/2", RtmToolsSettings.TITLE + " > " + RtmToolsSettings.GUI_TITLE + " > "
                + (id == RtmToolsScreen.THIRD_PERSON_CAB ? "三人称でも運転台UI"
                : id == RtmToolsScreen.INVENTORY_ALIGNMENT ? "インベントリの枠補正"
                : id == RtmToolsScreen.CUSTOM_BUTTON_PAGES ? "カスタムボタンのページ切替" : "オフセットの移動ハンドル"), id);
        String title = RtmToolsSettings.TITLE;
        if (id == RtmToolsScreen.WHEEL_ENABLED || id == RtmToolsScreen.WHEEL_MODE || id == RtmToolsScreen.WHEEL_AUTO_ON_MOUNT) {
            String setting = id == RtmToolsScreen.WHEEL_ENABLED ? "有効・無効" : id == RtmToolsScreen.WHEEL_MODE ? "操作方式" : "乗車時に自動ON";
            return new PendingChange(key, title + "/1", title + " > " + RtmToolsSettings.WHEEL_TITLE + " > " + setting, id);
        }
        return new PendingChange(key, title + "/0", title + " > Creative Inventory", id);
    }
    private static PendingChange camera(String key, int id) {
        int section = jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.sectionForControl(id);
        return new PendingChange(key, jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.sectionRoute(section),
            "Camera > " + jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.sectionLabel(section)
                + (id == jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.PANEL_THEME ? " > テーマ"
                : id == jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.HIGHLIGHT ? " > " + jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.HIGHLIGHT_LABEL : ""), id);
    }
    private static PendingChange keyboard(String key, int id) {
        String name = KeyboardSettings.TITLE;
        if (id == KeyboardSettingsScreen.LAYOUT) return new PendingChange(key, name, name + " > 配列", id);
        if (id == KeyboardSettingsScreen.THEME) return new PendingChange(key, name, name + " > テーマ", id);
        int color = KeyboardSettingsScreen.colorIndexOf(id);
        return new PendingChange(key, KeyboardSettingsScreen.COLOR_ROUTE + color,
            name + " > " + KeyboardSettingsScreen.colorTitle(KeyboardSettingsScreen.themeOfColor(id), color), -1);
    }
    private static PendingChange titleCanvas(String key, int id) {
        if (id >= TitleSettingsScreen.SKIN_ENABLED && id <= TitleSettingsScreen.SKIN_SCALE) {
            String[] names = {"有効・無効", "名前表示", "マウスへ向く", "優先表示位置", "大きさ"};
            return new PendingChange(key, "TitleCanvas/0", "スキン表示 > " + names[id - TitleSettingsScreen.SKIN_ENABLED], id);
        }
        String name = id == TitleSettingsScreen.PANORAMA_ENABLED ? "有効・無効" : id == 4 ? "パノラマの選択" : id == 8 ? "テクスチャ直接指定" : id == 9 ? "テクスチャの画像" : id == 2 ? "ぼかし" : id == 7 ? "スクロール速度" : "動き";
        return new PendingChange(key, "TitleCanvas/1", "パノラマ > " + name, id);
    }
    SettingsScreen destination(FeatureScreen root) throws Exception {
        SettingsScreen target = SettingsNavigation.navigate(root, route);
        if (target == root) root.revealControl(control);
        target.focusSetting(control);
        return target;
    }
}
