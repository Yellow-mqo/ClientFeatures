package jp.yellowmqo.clientfeatures.gui;

import org.junit.Test;
import static org.junit.Assert.*;

public class SettingStatesTest {
    @Test public void bulkDefaultsButtonUsesCurrentValuesRatherThanUnsavedState() {
        SettingStates states = new SettingStates(); int[] values = {0, 0};
        states.track(1, () -> values[0], next -> values[0] = next, 0);
        states.track(2, () -> values[1], next -> values[1] = next, 0);
        net.minecraft.client.gui.GuiButton defaults = new net.minecraft.client.gui.GuiButton(SettingStates.DEFAULTS, 0, 0, "");
        net.minecraft.client.gui.GuiButton restore = new net.minecraft.client.gui.GuiButton(SettingStates.RESTORE, 0, 0, "");
        java.util.List<net.minecraft.client.gui.GuiButton> buttons = java.util.Arrays.asList(defaults, restore);
        states.update(buttons); assertFalse(defaults.enabled); assertFalse(restore.enabled);
        values[1] = 25; states.applied(); states.update(buttons);
        assertTrue(defaults.enabled); assertFalse(restore.enabled);
        states.defaults(); states.update(buttons);
        assertFalse(defaults.enabled); assertTrue(restore.enabled); assertTrue(states.isDefault());
        states.restore(); states.update(buttons);
        assertTrue(defaults.enabled); assertFalse(restore.enabled); assertFalse(states.isDefault());
    }
    @Test public void appliesAndRestoresAllFieldsAgainstTheLatestAppliedSnapshot() {
        SettingStates states = new SettingStates();
        int[] value = {25, 50};
        states.track(1, () -> value[0], next -> value[0] = next, 0);
        states.track(1, () -> value[1], next -> value[1] = next, 0);
        assertFalse(states.dirty()); assertEquals(1, states.status(1));
        value[0] = 30; assertTrue(states.dirty()); assertEquals(2, states.status(1));
        states.applied(); value[0] = 40; value[1] = 60;
        states.restore(); assertArrayEquals(new int[] {30, 50}, value);
        states.defaults(); assertArrayEquals(new int[] {0, 0}, value); assertEquals(2, states.status(1));
        states.applied(); assertEquals(0, states.status(1)); assertFalse(states.dirty());
    }
    @Test public void individualDefaultsOnlyResetTheirOwnSettingAndStayUnapplied() {
        SettingStates states = new SettingStates(); int[] values = {20, 30};
        states.track(1, () -> values[0], next -> values[0] = next, 5);
        states.track(2, () -> values[1], next -> values[1] = next, 10);
        states.defaults(1);
        assertArrayEquals(new int[] {5, 30}, values); assertTrue(states.isDefault(1)); assertFalse(states.isDefault(2));
        assertEquals(2, states.status(1)); states.restore(); assertArrayEquals(new int[] {20, 30}, values);
    }
    @Test public void groupedControlsShareStatusAndDefaultsButKeepSeparateSavedKeys() {
        SettingStates states = new SettingStates(); boolean[] checked = {false}; String[] image = {""};
        states.track(8, () -> checked[0], next -> checked[0] = next, false);
        states.track(9, () -> image[0], next -> image[0] = next, ""); states.group(8, 9);
        checked[0] = true;
        assertFalse(states.isDefault(9)); assertEquals(2, states.status(9));
        states.defaults(9); assertFalse(checked[0]); assertFalse(states.dirty());
        image[0] = "background.png";
        assertFalse(states.isDefault(9)); assertEquals(2, states.status(8));
        checked[0] = true; states.applied("8:0");
        assertEquals(true, states.savedValues().get("8:0")); assertEquals("", states.savedValues().get("9:0"));
        assertTrue(states.dirty()); assertEquals(2, states.status(8));
        states.defaults(9); assertFalse(checked[0]); assertEquals("", image[0]);
        assertTrue(states.isDefault(9)); assertTrue(states.dirty());
        states.restore(); assertTrue(checked[0]); assertEquals("", image[0]); assertFalse(states.dirty());
    }
}
