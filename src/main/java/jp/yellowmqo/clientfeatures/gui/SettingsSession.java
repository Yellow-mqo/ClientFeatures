package jp.yellowmqo.clientfeatures.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.*;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import jp.yellowmqo.clientfeatures.IntegratedFeatures;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.gui.HudLayoutScreen;
import jp.yellowmqo.clientfeatures.render.BrightnessBoost;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import jp.yellowmqo.clientfeatures.title.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraftforge.client.event.GuiOpenEvent;

public final class SettingsSession {
    private static SettingsSession active;
    private final Theme.Snapshot theme = Theme.snapshot();
    private final Appearance appearance = Theme.appearance();
    private final GuiScreen exit;
    private final SettingsNavigation navigation = new SettingsNavigation();
    private final Map<String, SettingsScreen> drafts = new LinkedHashMap<String, SettingsScreen>();
    private static boolean navigating;
    private final Map<String, Object> originalValues = runtimeValues();
    private final Map<String, Object> confirmedValues = new LinkedHashMap<String, Object>(originalValues);
    private Map<String, Object> runtimeValues = new LinkedHashMap<String, Object>(originalValues);
    private Properties runtimeProperties = UnifiedConfig.snapshot();
    private static Map<String, Object> runtimeValues() {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        values.putAll(new GeneralSettingsScreen(null).draftValues());
        for (Feature feature : FeatureRegistry.all()) {
            values.put("enabled:" + feature.title(), feature.enabled());
            for (SettingsScreen screen : runtimePages(feature)) values.putAll(screen.draftValues());
        }
        return values;
    }
    private static SettingsScreen[] runtimePages(Feature feature) {
        GuiScreen screen = feature.settings(null);
        if (screen instanceof MiniF3Screen) return ((MiniF3Screen) screen).children();
        return screen instanceof SettingsScreen ? new SettingsScreen[] {(SettingsScreen) screen} : new SettingsScreen[0];
    }
    public static int pendingCount(SettingsScreen current) {
        return pendingValues(current).size();
    }
    static List<PendingChange> pendingChanges(SettingsScreen current) {
        List<PendingChange> changes = new ArrayList<PendingChange>();
        for (String key : pendingValues(current).keySet()) changes.add(PendingChange.of(key));
        return changes;
    }
    private static Map<String, Object> pendingValues(SettingsScreen current) {
        begin(current); Properties properties = UnifiedConfig.snapshot();
        if (!properties.equals(active.runtimeProperties)) { active.runtimeValues = runtimeValues(); active.runtimeProperties = properties; }
        Map<String, Object> values = new LinkedHashMap<String, Object>(active.runtimeValues);
        Set<SettingsScreen> unique = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        unique.addAll(active.drafts.values()); GuiScreen cursor = current;
        while (cursor instanceof SettingsScreen) { unique.add((SettingsScreen) cursor); cursor = ((SettingsScreen) cursor).settingsParent(); }
        List<SettingsScreen> pages = new ArrayList<SettingsScreen>(unique);
        Collections.sort(pages, (a, b) -> Integer.compare(depth(a), depth(b)));
        for (SettingsScreen page : pages) values.putAll(page.draftValues());
        Map<String, Object> changed = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> entry : values.entrySet()) if (!Objects.equals(entry.getValue(), active.confirmedValues.get(entry.getKey()))) changed.put(entry.getKey(), entry.getValue());
        return changed;
    }
    private static boolean descendsFrom(SettingsScreen child, SettingsScreen parent) {
        GuiScreen cursor = child;
        while (cursor instanceof SettingsScreen) { if (cursor == parent) return true; cursor = ((SettingsScreen) cursor).settingsParent(); }
        return false;
    }
    static boolean canResetAll(SettingsScreen parent) {
        if (parent instanceof ColorPicker) return !parent.settingStates.isDefault();
        Set<SettingsScreen> unique = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        unique.add(parent);
        if (active != null) for (SettingsScreen draft : active.drafts.values()) if (descendsFrom(draft, parent)) unique.add(draft);
        List<SettingsScreen> pages = new ArrayList<SettingsScreen>(unique);
        Collections.sort(pages, (a, b) -> Integer.compare(depth(a), depth(b)));
        Map<String, Object> values = new LinkedHashMap<String, Object>(), defaults = new LinkedHashMap<String, Object>();
        // 子の保持中の値を優先し、親に残る古い集約値で判定しないようにします。
        for (SettingsScreen page : pages) {
            values.putAll(page.draftValues());
            if (page instanceof ColorPicker) {
                if (parent.onOpenPage(SettingsNavigation.selection(page)) && !page.settingStates.isDefault()) return true;
            } else defaults.putAll(page.defaultDraftValues());
        }
        // 開いている画面(タブ)にある項目だけで判定します。
        for (String key : defaults.keySet())
            if (parent.keyOnOpenPage(key) && !Objects.equals(values.get(key), defaults.get(key))) return true;
        return false;
    }
    public static void completePage(SettingsScreen page) throws Exception {
        begin(page); page.validateDraft();
        Set<SettingsScreen> completed = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        completed.add(page);
        for (SettingsScreen draft : active.drafts.values()) if (descendsFrom(draft, page)) completed.add(draft);
        List<SettingsScreen> pages = new ArrayList<SettingsScreen>(completed);
        Collections.sort(pages, (a, b) -> Integer.compare(depth(b), depth(a)));
        for (SettingsScreen draft : pages) draft.applyDraft();
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        for (SettingsScreen draft : pages) values.putAll(draft.draftValues());
        // 子の完了で確定した色やロゴだけを反映し、親に残る別の編集値は適用しません。
        if (page instanceof ColorPicker || page instanceof AppearanceSettings || page instanceof RtmSettings) for (Feature feature : FeatureRegistry.all()) {
            for (SettingsScreen screen : runtimePages(feature)) if (screen.writeDraftValues(values)) screen.applyDraft();
        }
        active.confirmedValues.putAll(values);
        Set<SettingsScreen> known = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        known.addAll(active.drafts.values()); known.addAll(completed); GuiScreen cursor = page;
        while (cursor instanceof SettingsScreen) { known.add((SettingsScreen) cursor); cursor = ((SettingsScreen) cursor).settingsParent(); }
        for (SettingsScreen draft : known) draft.acknowledgeDraftValues(values);
        if (page.settingStates != null) page.settingStates.applied();
        // 完了した子の古い入力が、次回の表示で新しい編集値を上書きしないようにします。
        active.drafts.values().removeIf(completed::contains);
    }
    public SettingsSession() { exit = null; }
    private SettingsSession(SettingsScreen page) {
        GuiScreen parent = page.settingsParent();
        while (parent instanceof SettingsScreen) parent = ((SettingsScreen) parent).settingsParent();
        if (parent instanceof GuiOptions) {
            try {
                java.lang.reflect.Field field = GuiOptions.class.getDeclaredField("field_146441_g");
                field.setAccessible(true); parent = (GuiScreen) field.get(parent);
            } catch (ReflectiveOperationException ignored) { parent = null; }
        }
        exit = parent;
    }
    public static void begin(SettingsScreen page) {
        if (active != null) return;
        SettingsSession session = new SettingsSession(page); UnifiedConfig.beginEditing(); active = session;
    }
    public static SettingsNavigation navigation(SettingsScreen page) { begin(page); return active.navigation; }
    private static String draftKey(SettingsScreen page) {
        if (page instanceof MinecraftFixesScreen) return jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.TITLE;
        if (page instanceof XaeroToolsScreen) return jp.yellowmqo.clientfeatures.core.XaeroTools.TITLE;
        if (page instanceof UtilitiesScreen) return jp.yellowmqo.clientfeatures.utilities.Utilities.TITLE;
        if (page instanceof jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig) return "FrameScope";
        if (page instanceof WorldInfoScreen) return WorldInfoScreen.ROUTE;
        if (page instanceof RtmToolsScreen) return RtmToolsSettings.TITLE;
        if (page instanceof ChatLayoutScreen) return jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE;
        if (page instanceof TitleSettingsScreen) return "TitleCanvas";
        if (page instanceof jp.yellowmqo.clientfeatures.camera.CameraPresetScreen) return "Camera";
        if (page instanceof StartupSettings) return "DawnCanvas";
        if (page instanceof ColorPicker && ((ColorPicker) page).navigationKey().isEmpty()) return "color@" + System.identityHashCode(page);
        return SettingsNavigation.selection(page);
    }
    static void retain(SettingsScreen page) throws Exception {
        begin(page);
        GuiScreen cursor = page;
        while (cursor instanceof SettingsScreen) { ((SettingsScreen) cursor).validateDraft(); cursor = ((SettingsScreen) cursor).settingsParent(); }
        // 色を親の編集値へだけ渡し、双方の未適用状態と実行中の設定を維持します。
        if (page instanceof ColorPicker) ((ColorPicker) page).previewDraft();
        cursor = page;
        // 画面の編集オブジェクトを保持し、実行中の設定へは反映しません。
        while (cursor instanceof SettingsScreen) {
            SettingsScreen draft = (SettingsScreen) cursor; active.drafts.put(draftKey(draft), draft); cursor = draft.settingsParent();
        }
    }
    static SettingsScreen cached(String key) { return active == null ? null : active.drafts.get(key); }
    static void discardRetained(SettingsScreen page) {
        if (active != null) active.drafts.values().removeIf(value -> descendsFrom(value, page));
    }
    /** 保持している画面の編集中の値を捨てます。同じ設定を親の画面で選び直したときに使います。 */
    public static void discardDraft(String key) { if (active != null) active.drafts.remove(key); }
    static void discardWorldInfoColors(WorldInfoScreen parent) {
        if (active != null) active.drafts.values().removeIf(value -> value.settingsParent() == parent
            && SettingsNavigation.selection(value).startsWith(WorldInfoScreen.ROUTE + "/color/"));
    }
    static void resetChildren(SettingsScreen parent, int control) {
        if (active == null) return;
        for (SettingsScreen child : new HashSet<SettingsScreen>(active.drafts.values())) {
            GuiScreen ancestor = child.settingsParent();
            while (ancestor instanceof SettingsScreen && ancestor != parent) ancestor = ((SettingsScreen) ancestor).settingsParent();
            if (ancestor != parent) continue;
            String route = SettingsNavigation.selection(child);
            boolean reset = control == SettingsScreen.ALL_SETTINGS && parent.onOpenPage(route)
                || parent instanceof StartupSettings && (route.equals("DawnCanvas/color/" + (control - 10)) || route.equals("DawnCanvas/memory/" + (control - 20)))
                || parent instanceof StartupSettings && control == 3 && route.startsWith("DawnCanvas/logo")
                || parent instanceof StartupSettings && control == StartupSettings.RTM_TOGGLE && route.startsWith("DawnCanvas/rtm")
                || parent instanceof StartupSettings && route.equals("DawnCanvas/rtm/color/" + (control - StartupSettings.RTM_UPPER))
                || parent instanceof RtmSettings && route.equals("DawnCanvas/rtm/color/" + (control - 10))
                || parent instanceof KeyboardSettingsScreen && KeyboardSettingsScreen.themeOfColor(control) >= 0
                    && route.equals(KeyboardSettingsScreen.COLOR_ROUTE + KeyboardSettingsScreen.colorIndexOf(control))
                || parent instanceof UtilitiesScreen && UtilitiesScreen.themeOfColor(control) >= 0
                    && route.equals(UtilitiesScreen.COLOR_ROUTE + UtilitiesScreen.colorIndexOf(control))
                || parent instanceof jp.yellowmqo.clientfeatures.camera.CameraPresetScreen && control == jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.HIGHLIGHT
                    && route.equals(jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.HIGHLIGHT_ROUTE)
                || parent instanceof WorldInfoScreen && control == WorldInfoScreen.BACKGROUND_COLOR && route.equals(WorldInfoScreen.ROUTE + "/appearance/color")
                || parent instanceof WorldInfoScreen && control >= WorldInfoScreen.COLOR_FIRST && child instanceof ColorPicker
                    && child.draftValues().containsKey(WorldInfoScreen.class.getName() + ":" + control + ":0")
                || parent instanceof jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig && route.equals("FrameScope/0/" + (control == 6 ? "text" : control == 7 ? "background" : ""));
            if (reset) {
                if (child instanceof ColorPicker) ((ColorPicker) child).resetFromParent();
                else child.resetDraft(SettingsScreen.ALL_SETTINGS);
            }
        }
    }
    static void restoreChildren(SettingsScreen parent) {
        if (active == null) return;
        List<SettingsScreen> children = new ArrayList<SettingsScreen>(new HashSet<SettingsScreen>(active.drafts.values()));
        Collections.sort(children, (a, b) -> Integer.compare(depth(a), depth(b)));
        for (SettingsScreen child : children) if (child != parent && descendsFrom(child, parent)) {
            SettingsScreen ancestor = (SettingsScreen) child.settingsParent();
            child.writeDraftValues(ancestor.draftValues());
        }
    }
    public static ColorPicker retainedColor(String key, GuiScreen parent) {
        SettingsScreen screen = cached(key);
        return screen instanceof ColorPicker && screen.settingsParent() == parent ? (ColorPicker) screen : null;
    }
    static void openNavigation(SettingsScreen target) {
        navigating = true;
        try { Minecraft.getMinecraft().displayGuiScreen(target); } finally { navigating = false; }
    }
    private static int depth(SettingsScreen page) {
        int depth = 0; GuiScreen cursor = page;
        while (cursor instanceof SettingsScreen) { depth++; cursor = ((SettingsScreen) cursor).settingsParent(); }
        return depth;
    }
    private static void applyRetained(SettingsScreen page) throws Exception {
        Set<SettingsScreen> unique = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        Set<SettingsScreen> current = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        unique.addAll(active.drafts.values()); GuiScreen cursor = page;
        while (cursor instanceof SettingsScreen) { unique.add((SettingsScreen) cursor); current.add((SettingsScreen) cursor); cursor = ((SettingsScreen) cursor).settingsParent(); }
        List<SettingsScreen> pages = new ArrayList<SettingsScreen>(unique);
        Collections.sort(pages, (a, b) -> Integer.compare(depth(b), depth(a)));
        // 離れた画面は保持時に検証済みです。閉じたプレビューの画像資源を再検証しません。
        for (SettingsScreen draft : pages) if (current.contains(draft)) draft.validateDraft();
        for (SettingsScreen draft : pages) draft.applyDraft();
    }
    public static void applyChain(SettingsScreen page) throws Exception {
        List<SettingsScreen> chain = new ArrayList<SettingsScreen>();
        GuiScreen cursor = page;
        while (cursor instanceof SettingsScreen) { chain.add((SettingsScreen) cursor); cursor = ((SettingsScreen) cursor).settingsParent(); }
        for (SettingsScreen entry : chain) entry.validateDraft();
        for (SettingsScreen entry : chain) entry.applyDraft();
    }
    public static void finish(SettingsScreen page, boolean apply) throws Exception {
        begin(page); SettingsSession session = active;
        if (apply) applyChanges(page); else cancelChanges();
        Minecraft minecraft = Minecraft.getMinecraft();
        minecraft.displayGuiScreen(minecraft.theWorld != null ? new GuiIngameMenu() : session.exit != null ? session.exit : new GuiMainMenu());
    }
    static void applyChanges(SettingsScreen page) throws Exception {
        begin(page); applyRetained(page); UnifiedConfig.commitEditing(); active = null;
    }
    static void discardPending(SettingsScreen page, List<PendingChange> changes) throws Exception {
        begin(page);
        Map<String, Object> restore = new LinkedHashMap<String, Object>();
        for (PendingChange change : changes) if (active.confirmedValues.containsKey(change.key))
            restore.put(change.key, active.confirmedValues.get(change.key));
        // 一覧の項目だけを最後に完了した値へ戻し、完了済みの変更と保存ファイルを維持します。
        List<SettingsScreen> runtimePages = new ArrayList<SettingsScreen>();
        runtimePages.add(new GeneralSettingsScreen(null));
        for (Feature feature : FeatureRegistry.all()) {
            String enabled = "enabled:" + feature.title();
            if (restore.containsKey(enabled)) feature.setEnabled((Boolean) restore.get(enabled));
            Collections.addAll(runtimePages, runtimePages(feature));
        }
        for (SettingsScreen screen : runtimePages) if (screen.writeDraftValues(restore)) screen.applyDraft();
        Set<SettingsScreen> known = Collections.newSetFromMap(new IdentityHashMap<SettingsScreen, Boolean>());
        known.addAll(active.drafts.values()); GuiScreen cursor = page;
        while (cursor instanceof SettingsScreen) { known.add((SettingsScreen) cursor); cursor = ((SettingsScreen) cursor).settingsParent(); }
        for (SettingsScreen screen : known) { screen.writeDraftValues(restore); screen.acknowledgeDraftValues(restore); }
        active.runtimeValues = runtimeValues(); active.runtimeProperties = UnifiedConfig.snapshot();
    }
    static void cancelChanges() throws Exception {
        SettingsSession session = active;
        if (session != null) {
            UnifiedConfig.restoreEditing();
            try {
                Theme.save(session.theme, session.appearance);
                FrameScopeConfig.load(); WorldInfoConfig.load(); BrightnessBoost.load(); jp.yellowmqo.clientfeatures.chat.ChatLayout.load(); jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.load(); RtmToolsSettings.load(); SkinSettings.load(); TitleSettings.load();
                TitleBackground.retryFailedLoads();
                if (IntegratedFeatures.frameScope != null) IntegratedFeatures.frameScope.applyConfigurationChanges();
            } finally { UnifiedConfig.cancelEditing(); active = null; }
        }
    }
    @SubscribeEvent public void changingScreen(GuiOpenEvent event) {
        if (active == null || navigating) return;
        GuiScreen current = Minecraft.getMinecraft().currentScreen;
        if (event.gui instanceof HudLayoutScreen || current instanceof HudLayoutScreen && ((HudLayoutScreen) current).settingsParent() == event.gui) return;
        // 計算機の位置・チャットの位置・線路のモデルの画面も全画面で開くため、設定の編集を続けたまま行き来します。
        if (event.gui instanceof CalculatorPositionScreen || current instanceof CalculatorPositionScreen && ((CalculatorPositionScreen) current).settingsParent() == event.gui) return;
        if (event.gui instanceof ChatShiftScreen || current instanceof ChatShiftScreen && ((ChatShiftScreen) current).settingsParent() == event.gui) return;
        if (event.gui instanceof RailModelsScreen || current instanceof RailModelsScreen && ((RailModelsScreen) current).settingsParent() == event.gui) return;
        if (event.gui instanceof SettingsScreen) {
            SettingsScreen retained = active.drafts.get(draftKey((SettingsScreen) event.gui));
            if (retained != null && retained.settingsParent() == current) event.gui = retained;
            // 通常の完了・破棄・Escで親へ戻った画面は、保持対象から外します。
            GuiScreen ancestor = current;
            while (ancestor instanceof SettingsScreen && ancestor != event.gui) ancestor = ((SettingsScreen) ancestor).settingsParent();
            if (ancestor == event.gui) while (current instanceof SettingsScreen && current != event.gui) {
                discardRetained((SettingsScreen) current);
                current = ((SettingsScreen) current).settingsParent();
            }
            return;
        }
        try {
            if (current instanceof SettingsScreen) applyRetained((SettingsScreen) current);
            UnifiedConfig.commitEditing(); active = null;
        }
        catch (Exception exception) {
            event.setCanceled(true);
            if (Minecraft.getMinecraft().currentScreen instanceof SettingsScreen)
                ((SettingsScreen) Minecraft.getMinecraft().currentScreen).globalError("設定を保存できませんでした");
        }
    }
}
