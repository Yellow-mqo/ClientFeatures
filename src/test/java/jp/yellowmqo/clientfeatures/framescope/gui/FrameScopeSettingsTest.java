package jp.yellowmqo.clientfeatures.framescope.gui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FrameScopeSettingsTest {
    @org.junit.Rule public org.junit.rules.TemporaryFolder temporary = new org.junit.rules.TemporaryFolder();

    @Test public void 詳細設定の適用と既定値復元で機能の有効状態を変更しない() throws Exception {
        jp.yellowmqo.clientfeatures.core.UnifiedConfig.initialize(new java.io.File(temporary.getRoot(), "features.properties"));
        boolean enabled = jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.enabled;
        FrameScopeSettings original = FrameScopeSettings.current();
        try {
            jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.enabled = false;
            FrameScopeSettings.defaults().apply();
            assertFalse(jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.enabled);
            jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.enabled = true;
            original.apply();
            assertTrue(jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.enabled);
        } finally {
            jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.enabled = enabled;
            original.apply();
        }
    }

    @Test
    public void 設定値のコピーを独立して編集できる() {
        FrameScopeSettings original = FrameScopeSettings.defaults();
        FrameScopeSettings copy = original.copy();

        assertTrue(copy.sameAs(original));

        copy.warmupSeconds = 5;

        assertFalse(copy.sameAs(original));
        assertTrue(original.warmupSeconds == 3);
    }
}

