package jp.yellowmqo.clientfeatures.utilities;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import jp.yellowmqo.clientfeatures.core.Theme;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.input.Keyboard;
import static org.junit.Assert.*;

public class CreativeSearchFocusTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    // 文字幅は1文字6 pxとして計算し、テクスチャは読み込みません。
    private static final FontRenderer FONT = new FontRenderer(new GameSettings(), new ResourceLocation("font/ascii.png"), null, false) {
        @Override protected void bindTexture(ResourceLocation texture) {}
        @Override protected InputStream getResourceInputStream(ResourceLocation resource) { return new ByteArrayInputStream(new byte[0]); }
        @Override public int getStringWidth(String text) { return text == null ? 0 : text.length() * 6; }
    };

    @Before public void initialize() throws Exception { Theme.initialize(new File(temporary.getRoot(), "features.properties")); }

    /** 標準の画面が検索タブを選んだときと同じく、入力中のまま固定した検索欄を作ります。 */
    private static GuiTextField searchTab() {
        GuiTextField field = new GuiTextField(FONT, 82, 6, 89, 9);
        field.setMaxStringLength(15);
        field.setEnableBackgroundDrawing(false);
        field.setVisible(true);
        field.setCanLoseFocus(false);
        field.setFocused(true);
        return field;
    }

    @Test public void selectingTheSearchTabLeavesKeysToTheScreen() {
        GuiTextField field = searchTab();
        assertTrue(CreativeSearchFocus.settle(field));
        assertFalse(field.isFocused()); assertTrue(CreativeSearchFocus.canLoseFocus(field));
        // 入力していない検索欄はEを受け取らないため、標準の処理で画面を閉じます。
        assertFalse(field.textboxKeyTyped('e', Keyboard.KEY_E));
        assertEquals("", field.getText());
        // 2回目以降は状態を変えません。クリックで始めた入力を止めないためです。
        CreativeSearchFocus.click(field, 90, 10);
        assertFalse(CreativeSearchFocus.settle(field)); assertTrue(field.isFocused());
    }

    @Test public void clickingInsideStartsAndClickingOutsideStopsInput() {
        GuiTextField field = searchTab(); CreativeSearchFocus.settle(field);
        CreativeSearchFocus.click(field, 100, 8);
        assertTrue(field.isFocused());
        assertTrue(field.textboxKeyTyped('e', Keyboard.KEY_E));
        assertEquals("e", field.getText());
        CreativeSearchFocus.click(field, 100, 40);
        assertFalse(field.isFocused());
        assertFalse(field.textboxKeyTyped('e', Keyboard.KEY_E));
        assertEquals("e", field.getText());
    }

    @Test public void hiddenFieldIsLeftAlone() {
        GuiTextField field = new GuiTextField(FONT, 82, 6, 89, 9);
        field.setVisible(false); field.setCanLoseFocus(true); field.setFocused(false);
        assertFalse(CreativeSearchFocus.settle(field));
        CreativeSearchFocus.click(field, 100, 8);
        assertFalse(field.isFocused());
    }

    @Test public void disabledFeatureOrOtherScreensAreIgnored() {
        assertNull(CreativeSearchFocus.field(new GuiScreen()));
        assertTrue(Utilities.searchFocusActive());
        Utilities.setSearchFocus(false); assertFalse(Utilities.searchFocusActive());
        Utilities.setSearchFocus(true); Utilities.setEnabled(false); assertFalse(Utilities.searchFocusActive());
        assertTrue(Utilities.searchFocusEnabled()); assertTrue(Utilities.savedHotbarsEnabled());
    }
}
