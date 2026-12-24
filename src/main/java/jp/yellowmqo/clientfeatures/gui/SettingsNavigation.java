package jp.yellowmqo.clientfeatures.gui;

import java.util.*;
import jp.yellowmqo.clientfeatures.camera.CameraPresetScreen;
import jp.yellowmqo.clientfeatures.framescope.gui.*;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.title.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import org.lwjgl.opengl.GL11;

// 実際に開ける画面とタブを親子関係にし、通常の操作と同じ編集先へ移動します。
public final class SettingsNavigation extends Gui {
    private static final int MARGIN = 8, PADDING = 6, LABEL = 24;
    /** ツリーを畳む狭い画面で左上に置く、開閉ボタンの右端と下端です。 */
    static final int MENU_END = MARGIN + 20;
    private static final int LINE = 0xFF606060, ROUTE_LINE = 0xFFA0A0A0, HIGHLIGHT = 0xFFFFFFFF;
    private final HamburgerButton menuButton = new HamburgerButton();
    private final Set<String> collapsed = new HashSet<String>();
    private int scroll, contentHeight = 216;
    private String lastSelection = "";
    private boolean drawerOpen;
    private final boolean rtmAvailable;

    public SettingsNavigation() {
        this(jp.yellowmqo.clientfeatures.core.RtmCompatibility.available());
    }
    SettingsNavigation(boolean rtmAvailable) {
        this.rtmAvailable = rtmAvailable;
        for (Entry entry : allEntries()) if (entry.depth > 0 && branch(entry)) collapsed.add(entry.key);
    }
    static final class Entry {
        final String key, label, parent;
        final Feature feature;
        final int page, depth;
        Entry(String key, String label, String parent, Feature feature, int page, int depth) {
            this.key = key; this.label = label; this.parent = parent; this.feature = feature; this.page = page; this.depth = depth;
        }
    }
    List<Entry> allEntries() {
        List<Entry> result = new ArrayList<Entry>();
        result.add(new Entry("overview", "Client Features", "", null, -1, 0));
        result.add(new Entry(GeneralSettingsScreen.ROUTE, GeneralSettingsScreen.TITLE, "overview", null, -1, 1));
        for (Feature feature : FeatureRegistry.all()) {
            String name = feature.title();
            result.add(new Entry(name, name, "overview", feature, -1, 1));
            if (name.equals("DawnCanvas")) {
                result.add(new Entry(name + "/logo", "ロゴ設定", name, feature, -1, 2));
                if (!PreviewLayout.inline(contentHeight) || lastSelection.equals(name + "/logo/preview"))
                    result.add(new Entry(name + "/logo/preview", "ロゴのプレビュー", name + "/logo", feature, -1, 3));
                if (rtmAvailable) {
                    result.add(new Entry(name + "/rtm", "RTM設定", name, feature, -1, 2));
                    for (int i = 0; i < 2; i++) result.add(new Entry(name + "/rtm/color/" + i,
                        i == 0 ? "上段のバーの色" : "下段のバーの色", name + "/rtm", feature, i, 3));
                }
                String[] colors = {"背景の色", "文字の色", "バー背景の色", "バー枠の色", "1段目のバーの色", "2段目のバーの色", "3段目のバーの色"};
                String[] memory = {"メモリ: 通常の色", "メモリ: 警告の色", "メモリ: 危険の色"};
                for (int i = 0; i < colors.length; i++) result.add(new Entry(name + "/color/" + i, colors[i], name, feature, i, 2));
                for (int i = 0; i < memory.length; i++) result.add(new Entry(name + "/memory/" + i, memory[i], name, feature, i, 2));
            } else if (name.equals(MiniF3Screen.TITLE)) {
                String frame = "FrameScope";
                result.add(new Entry(frame, frame, name, feature, 0, 2));
                String[] sections = {"表示・配色", "配置", "計測・更新"};
                for (int i = 0; i < sections.length; i++) {
                    if (i == 1) continue;
                    result.add(new Entry(frame + "/" + i, sections[i], frame, feature, i, 3));
                    if (i == 0) {
                        result.add(new Entry(frame + "/0/text", "文字色", frame + "/0", feature, 0, 4));
                        result.add(new Entry(frame + "/0/background", "背景色", frame + "/0", feature, 0, 4));
                    }
                }
                String info = WorldInfoScreen.ROUTE;
                result.add(new Entry(info, "World Info", name, feature, -1, 2));
                result.add(new Entry(info + "/appearance", "影・背景", info, feature, -1, 3));
                result.add(new Entry(info + "/appearance/color", "背景色", info + "/appearance", feature, -1, 4));
                result.add(new Entry(WorldInfoScreen.NUMBER_ROUTE, "数値の色", info, feature, -1, 3));
                for (int i = 0; i < WorldInfoScreen.NUMBER_COUNT; i++)
                    result.add(new Entry(WorldInfoScreen.numberColorRoute(i), WorldInfoScreen.toneTreeLabel(i),
                        WorldInfoScreen.NUMBER_ROUTE, feature, i, 4));
                for (jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line line : jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line.values()) {
                    result.add(new Entry(info + "/color/" + line.key(), "文字色: " + WorldInfoScreen.treeLabel(line), info, feature, line.ordinal(), 3));
                }
            } else if (name.equals("TitleCanvas") || name.equals(RtmToolsSettings.TITLE) || name.equals(jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE)) {
                String[] tabs = name.equals("TitleCanvas") ? new String[] {"スキン表示", "パノラマ"}
                    : name.equals(RtmToolsSettings.TITLE) ? new String[] {"Creative Inventory", RtmToolsSettings.WHEEL_TITLE, RtmToolsSettings.GUI_TITLE} : ChatLayoutScreen.TABS;
                for (int i = 0; i < tabs.length; i++) result.add(new Entry(name + "/" + i, tabs[i], name, feature, i, 2));
            } else if (name.equals("Camera")) {
                for (int i = 0; i < CameraPresetScreen.sectionCount(); i++)
                    result.add(new Entry(CameraPresetScreen.sectionRoute(i), CameraPresetScreen.sectionLabel(i), name, feature, i, 2));
                int other = CameraPresetScreen.sectionForControl(CameraPresetScreen.HIGHLIGHT);
                result.add(new Entry(CameraPresetScreen.HIGHLIGHT_ROUTE, CameraPresetScreen.HIGHLIGHT_LABEL, CameraPresetScreen.sectionRoute(other), feature, other, 3));
            } else if (name.equals(KeyboardSettings.TITLE)) {
                for (int i = 0; i < KeyboardSettings.CUSTOM_LABELS.length; i++)
                    result.add(new Entry(KeyboardSettingsScreen.COLOR_ROUTE + i, KeyboardSettings.CUSTOM_LABELS[i], name, feature, i, 2));
            } else if (name.equals(jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.TITLE)) {
                result.add(new Entry(MinecraftFixesScreen.GENERAL_ROUTE, MinecraftFixesScreen.TABS[0], name, feature, MinecraftFixesScreen.GENERAL_SECTION, 2));
                result.add(new Entry(MinecraftFixesScreen.CAPES_ROUTE, MinecraftFixesScreen.TABS[1], name, feature, MinecraftFixesScreen.CAPES_SECTION, 2));
            } else if (name.equals(jp.yellowmqo.clientfeatures.utilities.Utilities.TITLE)) {
                for (int i = 0; i < UtilitiesScreen.TAB_COUNT; i++)
                    result.add(new Entry(UtilitiesScreen.ROUTES[i], UtilitiesScreen.TABS[i], name, feature, i, 2));
                for (int i = 0; i < UtilitiesScreen.COLOR_LABELS.length; i++)
                    result.add(new Entry(UtilitiesScreen.COLOR_ROUTE + i, UtilitiesScreen.COLOR_LABELS[i], UtilitiesScreen.CALCULATOR_ROUTE, feature, i, 3));
            } else if (name.equals(jp.yellowmqo.clientfeatures.core.RailMap.TITLE)) {
                for (int i = 0; i < RailMapScreen.TAB_COUNT; i++)
                    result.add(new Entry(RailMapScreen.ROUTES[i], RailMapScreen.TABS[i], name, feature, i, 2));
            } else if (name.equals(jp.yellowmqo.clientfeatures.core.XaeroTools.TITLE)) {
                for (int i = 0; i < XaeroToolsScreen.TAB_COUNT; i++)
                    result.add(new Entry(XaeroToolsScreen.ROUTES[i], XaeroToolsScreen.TABS[i], name, feature, i, 2));
            }
        }
        return result;
    }
    boolean branch(Entry entry) {
        for (Entry candidate : allEntries()) if (candidate.parent.equals(entry.key)) return true;
        return false;
    }
    List<Entry> entries() {
        List<Entry> result = new ArrayList<Entry>(); Map<String, Entry> parents = new HashMap<String, Entry>();
        for (Entry entry : allEntries()) {
            parents.put(entry.key, entry); String parent = entry.parent; boolean visible = true;
            while (!parent.isEmpty()) {
                if (collapsed.contains(parent)) { visible = false; break; }
                Entry ancestor = parents.get(parent); parent = ancestor == null ? "" : ancestor.parent;
            }
            if (visible) result.add(entry);
        }
        return result;
    }
    Set<String> route(String selected) {
        Map<String, Entry> all = new HashMap<String, Entry>(); for (Entry entry : allEntries()) all.put(entry.key, entry);
        Set<String> route = new HashSet<String>(); Entry cursor = all.get(selected);
        while (cursor != null) { route.add(cursor.key); cursor = all.get(cursor.parent); }
        return route;
    }
    private void closeOtherFeatures(Set<String> keep) {
        for (Entry entry : allEntries()) if (entry.depth == 1 && branch(entry) && !keep.contains(entry.key)) collapsed.add(entry.key);
    }
    void focusSelection(String selected) {
        lastSelection = selected;
        Set<String> route = route(selected); closeOtherFeatures(route);
        for (String key : route) collapsed.remove(key);
    }
    void toggleBranch(Entry entry) {
        if (!collapsed.contains(entry.key)) { collapsed.add(entry.key); return; }
        if (entry.depth == 1) closeOtherFeatures(Collections.singleton(entry.key));
        collapsed.remove(entry.key);
    }
    public boolean coversContent(SettingsViewport viewport) { return viewport.compactNavigation() && drawerOpen; }
    public static String selection(SettingsScreen screen) {
        if (screen instanceof MinecraftFixesScreen) {
            return ((MinecraftFixesScreen) screen).section() == MinecraftFixesScreen.CAPES_SECTION
                ? MinecraftFixesScreen.CAPES_ROUTE : MinecraftFixesScreen.GENERAL_ROUTE;
        }
        if (screen instanceof UtilitiesScreen)
            return UtilitiesScreen.ROUTES[((UtilitiesScreen) screen).section()];
        if (screen instanceof ColorPicker && !((ColorPicker) screen).navigationKey().isEmpty()) return ((ColorPicker) screen).navigationKey();
        if (screen instanceof ImagePreviewScreen) return "DawnCanvas/logo/preview";
        if (screen instanceof AppearanceSettings) return "DawnCanvas/logo";
        if (screen instanceof RtmSettings) return "DawnCanvas/rtm";
        if (screen instanceof StartupSettings) {
            int section = ((StartupSettings) screen).section();
            return section == 1 ? "DawnCanvas/logo" : section == 2 ? "DawnCanvas/rtm" : "DawnCanvas";
        }
        if (screen instanceof GeneralSettingsScreen) return GeneralSettingsScreen.ROUTE;
        if (screen instanceof KeyboardSettingsScreen) return KeyboardSettings.TITLE;
        if (screen instanceof RailMapScreen) return RailMapScreen.ROUTES[((RailMapScreen) screen).section()];
        if (screen instanceof XaeroToolsScreen) return XaeroToolsScreen.ROUTES[((XaeroToolsScreen) screen).section()];
        if (screen instanceof GuiFrameScopeConfig) return "FrameScope/" + ((GuiFrameScopeConfig) screen).navigationSection();
        if (screen instanceof MiniF3Screen) return MiniF3Screen.TITLE;
        if (screen instanceof WorldInfoScreen) {
            WorldInfoScreen info = (WorldInfoScreen) screen;
            if (info.numberColors()) return WorldInfoScreen.NUMBER_ROUTE;
            return WorldInfoScreen.ROUTE + (info.appearance() ? "/appearance" : "");
        }
        if (screen instanceof ChatLayoutScreen) return jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE + "/" + ((ChatLayoutScreen) screen).section();
        if (screen instanceof RtmToolsScreen) return RtmToolsSettings.TITLE + "/" + ((RtmToolsScreen) screen).section();
        if (screen instanceof TitleSettingsScreen) return "TitleCanvas/" + ((TitleSettingsScreen) screen).section();
        if (screen instanceof CameraPresetScreen) return CameraPresetScreen.sectionRoute(((CameraPresetScreen) screen).section());
        if (screen.settingsParent() instanceof SettingsScreen) return selection((SettingsScreen) screen.settingsParent());
        return "overview";
    }
    static int[] panelBounds(SettingsViewport viewport) {
        return new int[] {MARGIN, viewport.compactNavigation() ? 36 : MARGIN,
            viewport.compactNavigation() ? Math.min(208, viewport.fullWidth - MARGIN) : viewport.sidebarWidth - MARGIN,
            viewport.fullHeight - MARGIN};
    }
    private int panelWidth(SettingsViewport viewport) { return panelBounds(viewport)[2]; }
    private int top(SettingsViewport viewport) { return panelBounds(viewport)[1] + PADDING; }
    private boolean panelHit(SettingsViewport viewport, int x, int y) {
        int[] bounds = panelBounds(viewport);
        return x >= bounds[0] && x < bounds[2] && y >= bounds[1] && y < bounds[3];
    }
    private boolean toggleHit(SettingsViewport viewport, int x, int y) {
        return viewport.compactNavigation() && menuButton.contains(x, y);
    }
    public boolean contains(SettingsViewport viewport, int x, int y) {
        return toggleHit(viewport, x, y) || ((!viewport.compactNavigation() || drawerOpen) && panelHit(viewport, x, y));
    }
    private List<String> lines(FontRenderer font, Entry entry, int width) {
        String label = entry.key.equals(lastSelection) ? "\u00a7l" + entry.label : entry.label;
        return font.listFormattedStringToWidth(label, Math.max(30, width - LABEL - 8 - entry.depth * 10));
    }
    private int lineStep(FontRenderer font, Entry entry) { return font.FONT_HEIGHT + (entry.key.equals(lastSelection) ? 2 : 0); }
    private int rowHeight(FontRenderer font, Entry entry, int width) { return Math.max(20, lines(font, entry, width).size() * lineStep(font, entry) + 8); }
    private int endIndex(FontRenderer font, SettingsViewport viewport, List<Entry> entries, int start) {
        int top = top(viewport), index = start;
        while (index < entries.size() && top + rowHeight(font, entries.get(index), panelWidth(viewport)) <= viewport.fullHeight - MARGIN - PADDING) {
            top += rowHeight(font, entries.get(index), panelWidth(viewport)); index++;
        }
        return index;
    }
    private void clamp(FontRenderer font, SettingsViewport viewport) {
        List<Entry> entries = entries(); scroll = Math.max(0, Math.min(scroll, entries.size() - 1));
        while (scroll > 0 && endIndex(font, viewport, entries, scroll - 1) == entries.size()) scroll--;
    }
    private void reveal(String selected, FontRenderer font, SettingsViewport viewport) {
        focusSelection(selected);
        List<Entry> visible = entries();
        for (int i = 0; i < visible.size(); i++) if (visible.get(i).key.equals(selected)) {
            if (i < scroll) scroll = i;
            while (i >= endIndex(font, viewport, visible, scroll) && scroll < i) scroll++;
        }
    }
    public void draw(SettingsScreen screen, SettingsViewport viewport, int x, int y) {
        Minecraft minecraft = Minecraft.getMinecraft(); FontRenderer font = minecraft.fontRenderer;
        contentHeight = screen.height; String selected = selection(screen);
        if (!selected.equals(lastSelection)) reveal(selected, font, viewport);
        if (viewport.compactNavigation() && !drawerOpen) { toggle(minecraft, x, y); return; }
        // 文字の影や既存画面の深度が、細い線の角を欠かさないように描画状態を分けます。
        GL11.glPushAttrib(GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_ENABLE_BIT);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        try { drawTree(minecraft, font, selected, viewport, x, y); }
        finally { GL11.glPopAttrib(); }
    }
    private void drawTree(Minecraft minecraft, FontRenderer font, String selected, SettingsViewport viewport, int x, int y) {
        clamp(font, viewport); int right = panelWidth(viewport);
        int[] bounds = panelBounds(viewport);
        drawRect(bounds[0], bounds[1], bounds[2], bounds[3], 0x60000000);
        if (viewport.compactNavigation()) toggle(minecraft, x, y);
        List<Entry> visible = entries(); int top = top(viewport), end = endIndex(font, viewport, visible, scroll);
        List<int[]> connections = new ArrayList<int[]>();
        Set<String> route = route(selected);
        Map<String, Entry> all = new HashMap<String, Entry>(); for (Entry entry : allEntries()) all.put(entry.key, entry);
        Map<String, Integer> indices = new HashMap<String, Integer>();
        Map<Integer, Integer> routeIndices = new HashMap<Integer, Integer>();
        for (int i = 0; i < visible.size(); i++) {
            Entry entry = visible.get(i); indices.put(entry.key, i);
            if (route.contains(entry.key)) routeIndices.put(entry.depth, i);
        }
        for (int i = scroll; i < end; i++) {
            Entry entry = visible.get(i); int height = rowHeight(font, entry, right);
            boolean active = entry.key.equals(selected), hover = x >= MARGIN + PADDING && x < right - PADDING && y >= top && y < top + height;
            int labelX = LABEL + entry.depth * 10;
            if (entry.depth > 0) {
                int lineX = labelX - 14;
                Integer target = routeIndices.get(entry.depth);
                connections.addAll(Arrays.asList(cornerSegments(lineX, top, labelX - 8, top + height / 2,
                    target != null && i <= target ? ROUTE_LINE : LINE, route.contains(entry.key) ? ROUTE_LINE : LINE)));
                if (hasFollowingSibling(visible, i))
                    connections.add(new int[] {lineX, top + height / 2 + 1, lineX + 1, top + height, target != null && i < target ? ROUTE_LINE : LINE});
                // 子孫の行でも祖先の幹をつなぎ、選択先へ至る区間だけを明るくします。
                Entry ancestor = all.get(entry.parent);
                while (ancestor != null && ancestor.depth > 0) {
                    Integer index = indices.get(ancestor.key), routeIndex = routeIndices.get(ancestor.depth);
                    if (index != null && hasFollowingSibling(visible, index)) {
                        int ancestorX = LABEL - 14 + ancestor.depth * 10;
                        connections.add(new int[] {ancestorX, top, ancestorX + 1, top + height, routeIndex != null && i < routeIndex ? ROUTE_LINE : LINE});
                    }
                    ancestor = all.get(ancestor.parent);
                }
            }
            if (branch(entry)) font.drawStringWithShadow(collapsed.contains(entry.key) ? ">" : "v", labelX - 7, top + 6, route.contains(entry.key) ? 0xE2E2E2 : 0xBEBEBE);
            int lineY = top + 5;
            boolean available = entry.feature == null || entry.feature.hasSettings();
            int color = !available ? 0x777777 : active ? HIGHLIGHT : hover ? 0xECECEC : route.contains(entry.key) ? 0xE2E2E2 : 0xBEBEBE;
            for (String line : lines(font, entry, right)) {
                font.drawStringWithShadow(line, labelX, lineY, color);
                if (active) drawRect(labelX, lineY + font.FONT_HEIGHT, labelX + font.getStringWidth(line), lineY + font.FONT_HEIGHT + 1, HIGHLIGHT);
                lineY += lineStep(font, entry);
            }
            top += height;
        }
        // 接続線を文字の後に描き、縦線と横線が共有する角の1 pxを確実に残します。
        for (int[] line : connections) drawRect(line[0], line[1], line[2], line[3], line[4]);
        if (visible.size() > end - scroll) {
            int track = viewport.fullHeight - MARGIN - PADDING - top(viewport), count = Math.max(1, end - scroll);
            int thumb = Math.max(10, track * count / visible.size());
            int thumbTop = top(viewport) + (track - thumb) * scroll / Math.max(1, visible.size() - count);
            drawRect(right - 3, thumbTop, right - 2, thumbTop + thumb, ROUTE_LINE);
        }
    }
    static int[][] cornerSegments(int x, int top, int right, int middle, int verticalColor, int horizontalColor) {
        // 分岐の交点は幹の色にし、暗い横線が明るい縦線を上書きしないようにします。
        return new int[][] {{x, top, x + 1, middle + 1, verticalColor}, {x + 1, middle, right, middle + 1, horizontalColor}};
    }
    static boolean hasFollowingSibling(List<Entry> visible, int index) {
        Entry entry = visible.get(index);
        for (int i = index + 1; i < visible.size(); i++) {
            Entry next = visible.get(i);
            if (next.depth < entry.depth) return false;
            if (next.depth == entry.depth) return next.parent.equals(entry.parent);
        }
        return false;
    }
    private void toggle(Minecraft minecraft, int x, int y) {
        menuButton.drawButton(minecraft, x, y);
    }
    private static final class HamburgerButton extends GuiButton {
        HamburgerButton() { super(-1, MARGIN, MARGIN, 20, 20, ""); }
        boolean contains(int x, int y) { return x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height; }
        @Override public void drawButton(Minecraft minecraft, int x, int y) {
            super.drawButton(minecraft, x, y);
            int color = contains(x, y) ? HIGHLIGHT : 0xFFC8C8C8;
            for (int row = 0; row < 3; row++) drawRect(xPosition + 5, yPosition + 5 + row * 4, xPosition + 15, yPosition + 7 + row * 4, color);
        }
    }
    public void wheel(SettingsViewport viewport, int amount) {
        scroll += amount > 0 ? -2 : 2; clamp(Minecraft.getMinecraft().fontRenderer, viewport);
    }
    public boolean click(SettingsScreen current, SettingsViewport viewport, int x, int y) {
        if (toggleHit(viewport, x, y)) { drawerOpen = !drawerOpen; return true; }
        if (viewport.compactNavigation() && !drawerOpen) return false;
        if (!panelHit(viewport, x, y)) {
            if (viewport.compactNavigation()) { drawerOpen = false; return true; }
            return false;
        }
        FontRenderer font = Minecraft.getMinecraft().fontRenderer; clamp(font, viewport);
        List<Entry> visible = entries(); int top = top(viewport), end = endIndex(font, viewport, visible, scroll);
        for (int i = scroll; i < end; i++) {
            Entry entry = visible.get(i); int height = rowHeight(font, entry, panelWidth(viewport));
            if (y >= top && y < top + height) {
                if (entry.feature != null && !entry.feature.hasSettings()) return true;
                if (branch(entry) && x < LABEL + entry.depth * 10) {
                    toggleBranch(entry);
                    clamp(font, viewport); return true;
                }
                try {
                    SettingsScreen target = navigate(current, entry); drawerOpen = false;
                    if (target != current) SettingsSession.openNavigation(target);
                } catch (Exception exception) { current.globalError(exception.getMessage() == null ? "設定を切り替えられませんでした" : exception.getMessage()); }
                return true;
            }
            top += height;
        }
        return true;
    }
    static SettingsScreen navigate(SettingsScreen current, String key) throws Exception {
        for (Entry entry : SettingsSession.navigation(current).allEntries()) if (entry.key.equals(key)) return navigate(current, entry);
        throw new IllegalArgumentException("設定の移動先が見つかりませんでした");
    }
    static SettingsScreen navigate(SettingsScreen current, Entry entry) throws Exception {
        if (selection(current).equals(entry.key) && !(current instanceof GuiFrameScopeConfig)) return current;
        if (entry.feature != null && current instanceof MinecraftFixesScreen && entry.feature.title().equals(jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.TITLE)) {
            ((MinecraftFixesScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (entry.feature != null && current instanceof RailMapScreen && entry.feature.title().equals(jp.yellowmqo.clientfeatures.core.RailMap.TITLE)) {
            ((RailMapScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (entry.feature != null && current instanceof XaeroToolsScreen && entry.feature.title().equals(jp.yellowmqo.clientfeatures.core.XaeroTools.TITLE)) {
            ((XaeroToolsScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (entry.feature != null && current instanceof UtilitiesScreen && entry.feature.title().equals(jp.yellowmqo.clientfeatures.utilities.Utilities.TITLE)) {
            if (entry.key.startsWith(UtilitiesScreen.COLOR_ROUTE)) return ((UtilitiesScreen) current).colorSettings(entry.page);
            ((UtilitiesScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (entry.feature != null && current instanceof RtmToolsScreen && entry.feature.title().equals(RtmToolsSettings.TITLE)) {
            ((RtmToolsScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (entry.feature != null && current instanceof ChatLayoutScreen && entry.feature.title().equals(jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE)) {
            ((ChatLayoutScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (entry.feature != null && current instanceof TitleSettingsScreen && entry.feature.title().equals("TitleCanvas")) {
            ((TitleSettingsScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        if (current instanceof CameraPresetScreen && entry.feature != null && entry.feature.title().equals("Camera")) {
            if (entry.key.equals(CameraPresetScreen.HIGHLIGHT_ROUTE)) return ((CameraPresetScreen) current).highlightSettings();
            ((CameraPresetScreen) current).selectSection(Math.max(0, entry.page));
            return current;
        }
        SettingsSession.retain(current);
        if (current instanceof GuiFrameScopeConfig && entry.key.startsWith("FrameScope")) {
            GuiFrameScopeConfig frame = (GuiFrameScopeConfig) current; frame.selectNavigationSection(Math.max(0, entry.page));
            if (entry.key.endsWith("/text") || entry.key.endsWith("/background")) return frame.colorSettings(entry.key.endsWith("/background"));
            return current;
        }
        SettingsScreen cached = SettingsSession.cached(entry.key);
        if (cached != null && !(cached instanceof GuiFrameScopeConfig || cached instanceof RtmToolsScreen || cached instanceof ChatLayoutScreen
                || cached instanceof TitleSettingsScreen || cached instanceof WorldInfoScreen || cached instanceof MiniF3Screen)) return cached;
        GuiScreen parent = current.settingsParent();
        while (parent instanceof SettingsScreen) parent = ((SettingsScreen) parent).settingsParent();
        FeatureScreen root = (FeatureScreen) SettingsSession.cached("overview");
        if (root == null) root = new FeatureScreen(parent);
        if (entry.feature == null) return entry.key.equals(GeneralSettingsScreen.ROUTE) ? new GeneralSettingsScreen(root) : root;
        SettingsScreen feature = SettingsSession.cached(entry.feature.title());
        if (feature == null) feature = (SettingsScreen) entry.feature.settings(root);
        if (feature instanceof MiniF3Screen) {
            MiniF3Screen mini = (MiniF3Screen) feature;
            if (entry.key.equals(MiniF3Screen.TITLE)) return mini.initialTab();
            if (entry.key.startsWith("FrameScope")) {
                SettingsScreen retained = SettingsSession.cached("FrameScope");
                GuiFrameScopeConfig frame = retained instanceof GuiFrameScopeConfig ? (GuiFrameScopeConfig) retained : mini.frame();
                frame.selectNavigationSection(Math.max(0, entry.page));
                if (entry.key.endsWith("/text") || entry.key.endsWith("/background")) return frame.colorSettings(entry.key.endsWith("/background"));
                return frame;
            }
            if (entry.key.startsWith(WorldInfoScreen.ROUTE)) {
                WorldInfoScreen info = mini.info();
                if (entry.key.startsWith(WorldInfoScreen.NUMBER_ROUTE)) {
                    info.selectNumberColors();
                    return entry.page < 0 ? info : info.numberColorSettings(entry.page);
                }
                info.selectAppearance(entry.key.startsWith(WorldInfoScreen.ROUTE + "/appearance"));
                if (entry.key.endsWith("/appearance/color")) return info.colorSettings(null);
                if (entry.key.startsWith(WorldInfoScreen.ROUTE + "/color/"))
                    return info.colorSettings(jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line.values()[entry.page]);
                return info;
            }
        }
        if (feature instanceof StartupSettings) {
            StartupSettings startup = (StartupSettings) feature;
            if (entry.key.startsWith("DawnCanvas/logo")) {
                startup.selectSection(1);
                return entry.key.endsWith("/preview") ? startup.logoPreview() : startup;
            }
            if (entry.key.startsWith("DawnCanvas/rtm")) {
                startup.selectSection(2);
                return entry.page < 0 ? startup : startup.rtmColorSettings(entry.page);
            }
            startup.selectSection(0);
            if (entry.key.startsWith("DawnCanvas/color/") || entry.key.startsWith("DawnCanvas/memory/"))
                return startup.colorSettings(entry.page, entry.key.startsWith("DawnCanvas/memory/"));
        }
        if (feature instanceof CameraPresetScreen && entry.key.equals(CameraPresetScreen.HIGHLIGHT_ROUTE)) return ((CameraPresetScreen) feature).highlightSettings();
        if (feature instanceof CameraPresetScreen) ((CameraPresetScreen) feature).selectSection(Math.max(0, entry.page));
        if (feature instanceof KeyboardSettingsScreen && entry.page >= 0)
            return ((KeyboardSettingsScreen) feature).colorSettings(entry.page);
        if (feature instanceof RtmToolsScreen && entry.page >= 0) ((RtmToolsScreen) feature).selectSection(entry.page);
        if (feature instanceof ChatLayoutScreen && entry.page >= 0) ((ChatLayoutScreen) feature).selectSection(entry.page);
        if (feature instanceof TitleSettingsScreen && entry.page >= 0) ((TitleSettingsScreen) feature).selectSection(entry.page);
        if (feature instanceof MinecraftFixesScreen) ((MinecraftFixesScreen) feature).selectSection(Math.max(0, entry.page));
        if (feature instanceof RailMapScreen) ((RailMapScreen) feature).selectSection(Math.max(0, entry.page));
        if (feature instanceof XaeroToolsScreen) ((XaeroToolsScreen) feature).selectSection(Math.max(0, entry.page));
        if (feature instanceof UtilitiesScreen && entry.key.startsWith(UtilitiesScreen.COLOR_ROUTE))
            return ((UtilitiesScreen) feature).colorSettings(entry.page);
        if (feature instanceof UtilitiesScreen) ((UtilitiesScreen) feature).selectSection(Math.max(0, entry.page));
        return feature;
    }
}
