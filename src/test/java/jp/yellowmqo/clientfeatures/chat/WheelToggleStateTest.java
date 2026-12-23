package jp.yellowmqo.clientfeatures.chat;

import org.junit.Test;
import static org.junit.Assert.*;

public class WheelToggleStateTest {
    @Test public void automaticallyActivatesOncePerBoardingAndKeepsManualOff() {
        WheelToggleState state = new WheelToggleState(); Object train = new Object();
        state.observe(null, 56, true, true);
        state.observe(train, 56, true, true); assertTrue(state.activeFor(train, 56));
        state.toggle();
        for (int i = 0; i < 5; i++) {
            state.observe(train, 56, true, true); assertFalse(state.activeFor(train, 56));
        }
        state.toggle(); assertTrue(state.activeFor(train, 56));
        state.observe(null, 56, true, true); assertFalse(state.activeFor(train, 56));
        state.observe(train, 56, true, true); assertTrue(state.activeFor(train, 56));
        Object other = new Object();
        state.observe(other, 56, true, true);
        assertFalse(state.activeFor(train, 56)); assertTrue(state.activeFor(other, 56));
    }
    @Test public void preservesManualActivationWhenAutomaticActivationIsDisabled() {
        WheelToggleState state = new WheelToggleState(); Object train = new Object();
        state.observe(train, 56, true, false); assertFalse(state.activeFor(train, 56));
        state.toggle(); state.observe(train, 56, true, false); assertTrue(state.activeFor(train, 56));
        state.observe(null, 56, true, false);
        state.observe(train, 56, true, false); assertFalse(state.activeFor(train, 56));
    }
    @Test public void changingSettingsOrKeysWhileSeatedDoesNotCountAsBoarding() {
        WheelToggleState state = new WheelToggleState(); Object train = new Object();
        state.observe(train, 56, false, true);
        state.observe(train, 56, true, true); assertFalse(state.activeFor(train, 56));
        state.toggle();
        state.observe(train, 57, true, true); assertFalse(state.activeFor(train, 57));
        state.observe(train, 0, true, true); assertFalse(state.activeFor(train, 0));
        state.observe(train, 56, true, true); assertFalse(state.activeFor(train, 56));
        state.toggle();
        state.observe(train, 56, false, true); assertFalse(state.activeFor(train, 56));
        state.observe(train, 56, true, true); assertFalse(state.activeFor(train, 56));
        state.observe(null, 56, true, true);
        state.observe(train, 56, true, false);
        state.observe(train, 56, true, true); assertFalse(state.activeFor(train, 56));
    }
}
