package jp.yellowmqo.clientfeatures.gui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.lwjgl.input.Keyboard.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class JapaneseKeyboardPanelTest {
    @Test public void standardLwjglUsesWindowsVirtualKeyCodes() {
        // 標準のLWJGL(Windows)は仮想キーからコードを決め、日本語記号用のコードを別名で受け付けます。
        assertKey(false, "半角/全角", KEY_KANJI);
        assertKey(false, "^", KEY_APOSTROPHE, KEY_CIRCUMFLEX);
        assertKey(false, "¥", KEY_BACKSLASH, KEY_YEN);
        assertKey(false, "@", KEY_GRAVE, KEY_AT);
        assertKey(false, "[", KEY_LBRACKET);
        assertKey(false, ";", KEY_EQUALS);
        assertKey(false, ":", KEY_SEMICOLON, KEY_COLON);
        assertKey(false, "]", KEY_RBRACKET);
        assertKey(false, "\\", KEY_UNDERLINE);
        assertKey(false, "無変換", KEY_NOCONVERT);
        assertKey(false, "変換", KEY_CONVERT);
        assertKey(false, "カタカナ/ひらがな", KEY_KANA);
    }

    @Test public void lwjgl3ifyUsesUsPositionCodes() {
        // lwjgl3ify 3.1.1のKeyCodes.sdlScancodeToLwjglが返す値に合わせます。
        assertKey(true, "半角/全角", KEY_GRAVE);
        assertKey(true, "^", KEY_EQUALS);
        assertKey(true, "¥", KEY_YEN);
        assertKey(true, "@", KEY_LBRACKET);
        assertKey(true, "[", KEY_RBRACKET);
        assertKey(true, ";", KEY_SEMICOLON);
        assertKey(true, ":", KEY_APOSTROPHE);
        assertKey(true, "]", KEY_BACKSLASH);
        // 認識されないキーは割り当て不可として残し、未割り当て(0)の設定と一致させません。
        for (String name : new String[] {"\\", "無変換", "変換", "カタカナ/ひらがな"}) assertKey(true, name, KEY_NONE);
        // 文字・数字・機能キーは両方で同じです。
        assertKey(true, "A", KEY_A);
        assertKey(true, "-", KEY_MINUS);
        assertKey(true, "Enter", KEY_RETURN);
    }

    @Test public void bothLayoutsKeepTheSameKeysAndPositions() {
        List<int[]> standard = JapaneseKeyboardPanel.japaneseKeyCodes(false);
        List<int[]> positional = JapaneseKeyboardPanel.japaneseKeyCodes(true);
        assertEquals(standard.size(), positional.size());
        assertNoDuplicateCodes(standard);
        assertNoDuplicateCodes(positional);
    }

    private static void assertKey(boolean positional, String name, int code, int... aliases) {
        assertEquals(name, code, JapaneseKeyboardPanel.japaneseKeyCode(positional, name));
        assertArrayEquals(name, aliases, JapaneseKeyboardPanel.japaneseKeyAliases(positional, name));
    }

    private static void assertNoDuplicateCodes(List<int[]> keys) {
        Set<Integer> seen = new HashSet<>();
        for (int[] codes : keys) for (int code : codes) {
            if (code == KEY_NONE) continue;
            assertTrue("重複したコード: " + code, seen.add(code));
        }
        assertFalse(seen.contains(KEY_NONE));
    }
}
