package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static jp.yellowmqo.clientfeatures.gui.KeyboardSettings.Tone.*;
import static org.junit.Assert.*;

/** Keyboardの配色がテーマで決まり、「割り当て済み」と「重複」だけをテーマごとに個別に記憶することを確かめます。 */
public class KeyboardThemeTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private FeatureScreen root;
    private Object originalLocale;

    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        Field locale = field(net.minecraft.client.resources.I18n.class, "i18nLocale");
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(new GuiScreen()); root.width = 427; root.height = 216;
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        field(net.minecraft.client.resources.I18n.class, "i18nLocale").set(null, originalLocale);
    }
    private static Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value;
    }
    @SuppressWarnings("unchecked") private static List<GuiButton> buttons(GuiScreen screen) throws Exception {
        return (List<GuiButton>) field(GuiScreen.class, "buttonList").get(screen);
    }

    @Test public void savesOnlyThemeAndTwoColorsPerThemeAndIgnoresOldColorKeys() throws Exception {
        Properties old = new Properties();
        // 以前の形式の色は引き継がず、テーマの既定の配色で始めます。
        old.setProperty("keyboard.color.assigned", "123456"); old.setProperty("keyboard.color.background", "654321");
        KeyboardSettings settings = new KeyboardSettings(old);
        assertEquals(KeyboardSettings.DEFAULT_THEME, settings.theme);
        assertEquals(KeyboardSettings.DEFAULT_ASSIGNED[settings.theme], settings.color(ASSIGNED) & 0xFFFFFF);
        settings.theme = KeyboardSettings.LIGHT; settings.conflict[KeyboardSettings.MIDNIGHT] = 0xABCDEF;
        settings.save();
        Properties saved = UnifiedConfig.snapshot();
        assertEquals("light", saved.getProperty("keyboard.theme"));
        assertEquals("ABCDEF", saved.getProperty("keyboard.color.midnight.conflict"));
        Set<String> colors = new TreeSet<String>();
        for (String key : saved.stringPropertyNames()) if (key.startsWith("keyboard.color.")) colors.add(key);
        assertEquals(KeyboardSettings.THEMES * KeyboardSettings.CUSTOM.length, colors.size());
        KeyboardSettings loaded = KeyboardSettings.current();
        assertEquals(KeyboardSettings.LIGHT, loaded.theme);
        assertEquals(0xABCDEF, loaded.conflict[KeyboardSettings.MIDNIGHT]);
    }

    @Test public void everyThemeKeepsTextReadableAndHoverVisible() {
        KeyboardSettings settings = new KeyboardSettings(new Properties());
        for (int theme = 0; theme < KeyboardSettings.THEMES; theme++) {
            int text = settings.rgb(theme, TEXT);
            for (KeyboardSettings.Tone face : new KeyboardSettings.Tone[] {ASSIGNED, FREE, CONFLICT, BACKGROUND, OTHER, TOOLTIP})
                assertTrue(theme + " " + face, contrast(text, settings.rgb(theme, face)) >= 4.5);
            // ホバー中のボタンは背景色で文字や線を描くため、ホバー枠と背景を見分けられるようにします。
            assertTrue(contrast(settings.rgb(theme, HOVER), settings.rgb(theme, BACKGROUND)) >= 3);
            // キーの状態は面の色で見分けるため、3つの状態を別の色にします。
            assertNotEquals(settings.rgb(theme, FREE), settings.rgb(theme, ASSIGNED));
            assertNotEquals(settings.rgb(theme, ASSIGNED), settings.rgb(theme, CONFLICT));
        }
        // ホバー枠以外のテーマの色は青みのない無彩色にします。
        for (int[] tones : KeyboardSettings.THEME_TONES) for (int i = 0; i < tones.length; i++) if (i != KeyboardSettings.HOVER_TONE) {
            int rgb = tones[i];
            assertTrue(Integer.toHexString(rgb), (rgb >> 16 & 255) == (rgb >> 8 & 255) && (rgb >> 8 & 255) == (rgb & 255));
        }
        // ライトだけは明るい面に暗い文字を置くため、影を付けません。
        settings.theme = KeyboardSettings.LIGHT; assertFalse(settings.textShadow());
        settings.theme = KeyboardSettings.DARK; assertTrue(settings.textShadow());
    }

    @Test public void screenShowsThemeSliderAndOnlyTheSelectedThemesColors() throws Exception {
        KeyboardSettingsScreen screen = new KeyboardSettingsScreen(root);
        screen.width = 427; screen.height = 240; screen.initGui();
        GuiButton theme = buttons(screen).stream().filter(button -> button.id == KeyboardSettingsScreen.THEME).findFirst().get();
        assertTrue(theme instanceof cpw.mods.fml.client.config.GuiSlider);
        assertEquals(KeyboardSettings.DEFAULT_THEME, ((cpw.mods.fml.client.config.GuiSlider) theme).getValueInt());
        String prefix = KeyboardSettingsScreen.class.getName() + ":";
        Set<Integer> ids = new HashSet<Integer>();
        for (int each = 0; each < KeyboardSettings.THEMES; each++) for (int index = 0; index < KeyboardSettings.CUSTOM.length; index++) {
            int id = KeyboardSettingsScreen.colorId(each, index);
            assertTrue(ids.add(id));
            assertNotEquals(KeyboardSettingsScreen.LAYOUT, id); assertNotEquals(KeyboardSettingsScreen.THEME, id);
            assertEquals(each, KeyboardSettingsScreen.themeOfColor(id)); assertEquals(index, KeyboardSettingsScreen.colorIndexOf(id));
            PendingChange change = PendingChange.of(prefix + id + ":0");
            assertEquals(KeyboardSettingsScreen.COLOR_ROUTE + index, change.route);
            assertEquals("Keyboard > " + KeyboardSettings.CUSTOM_LABELS[index] + "(" + KeyboardSettings.THEME_NAMES[each] + ")", change.label);
        }
        assertEquals(-1, KeyboardSettingsScreen.themeOfColor(KeyboardSettingsScreen.THEME));
        assertEquals("Keyboard > テーマ", PendingChange.of(prefix + KeyboardSettingsScreen.THEME + ":0").label);
        // ライトへ切り替えると、ライトの2色だけを出します。ダークで変えた色は保持します。
        int dark = KeyboardSettingsScreen.colorId(KeyboardSettings.DARK, 0), light = KeyboardSettingsScreen.colorId(KeyboardSettings.LIGHT, 0);
        screen.writeDraftValues(Collections.<String, Object>singletonMap(prefix + dark + ":0", 0x123456));
        screen.writeDraftValues(Collections.<String, Object>singletonMap(prefix + KeyboardSettingsScreen.THEME + ":0", KeyboardSettings.LIGHT));
        screen.initGui();
        assertTrue(buttons(screen).stream().anyMatch(button -> button.id == light));
        assertFalse(buttons(screen).stream().anyMatch(button -> button.id == dark));
        assertEquals("割り当て済みの色(ライト)", screen.colorSettings(0).title());
        assertEquals(0xFF000000 | KeyboardSettings.DEFAULT_ASSIGNED[KeyboardSettings.LIGHT], screen.color(ASSIGNED));
        SettingsSession.completePage(screen);
        KeyboardSettings saved = KeyboardSettings.current();
        assertEquals(KeyboardSettings.LIGHT, saved.theme);
        assertEquals(0x123456, saved.assigned[KeyboardSettings.DARK]);
    }

    @Test public void colorPickerCompletesTheColorOfTheThemeItWasOpenedFor() throws Exception {
        KeyboardSettingsScreen screen = new KeyboardSettingsScreen(root);
        screen.width = 427; screen.height = 240; screen.initGui();
        ColorPicker picker = screen.colorSettings(1);
        assertEquals(KeyboardSettingsScreen.COLOR_ROUTE + "1", picker.navigationKey());
        String key = KeyboardSettingsScreen.class.getName() + ":" + KeyboardSettingsScreen.colorId(KeyboardSettings.DEFAULT_THEME, 1) + ":0";
        assertEquals(Collections.singleton(key), picker.draftValues().keySet());
        field(ColorPicker.class, "color").setInt(picker, 0x445566);
        SettingsSession.completePage(picker);
        assertEquals(0x445566, KeyboardSettings.current().conflict[KeyboardSettings.DEFAULT_THEME]);
    }

    /** WCAGの相対輝度によるコントラスト比です。 */
    private static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }
    private static double luminance(int color) {
        double[] channels = {color >> 16 & 255, color >> 8 & 255, color & 255};
        for (int i = 0; i < 3; i++) {
            double value = channels[i] / 255;
            channels[i] = value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }
}
