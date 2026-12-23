package jp.yellowmqo.clientfeatures.camera;

import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraWideStateTest {
    public static final class Matrix {
        int value;
        public Matrix(Matrix source) { value = source.value; }
        Matrix(int value) { this.value = value; }
    }

    @After public void restore() { CameraShaderViews.frame(false); CameraWorldRender.frame(null); }

    @Test public void previousViewBelongsToTheSameDirectionAndChangesOncePerFrame() {
        Matrix current = new Matrix(10), original = new Matrix(-1);
        CameraShaderViews.frame(true);
        assertEquals(10, ((Matrix) CameraShaderViews.previous(original, current)).value);
        current.value = 11;
        assertEquals(10, ((Matrix) CameraShaderViews.previous(original, current)).value);
        CameraShaderViews.direction(4);
        current.value = 40;
        assertEquals(40, ((Matrix) CameraShaderViews.previous(original, current)).value);
        CameraShaderViews.frame(true);
        current.value = 12;
        assertEquals(10, ((Matrix) CameraShaderViews.previous(original, current)).value);
        CameraShaderViews.direction(4);
        current.value = 42;
        assertEquals(40, ((Matrix) CameraShaderViews.previous(original, current)).value);
        CameraShaderViews.frame(false);
        assertSame(original, CameraShaderViews.previous(original, current));
    }

    @Test public void allFiveFacesUseTheSameTimeAndJitterSequence() {
        CameraShaderViews.frame(true);
        int frame = CameraShaderViews.frameNumber(101);
        assertEquals(0.1F, CameraShaderViews.frameTime(0.1F, false), 0);
        assertEquals(10F, CameraShaderViews.frameTime(10F, true), 0);
        for (int face = 1; face < 5; face++) {
            CameraShaderViews.direction(face);
            assertEquals(frame, CameraShaderViews.frameNumber(101 + face));
            assertEquals(frame, CameraShaderViews.frameCounter(() -> 102).getAsInt());
            assertEquals(0.1F, CameraShaderViews.frameTime(0.002F, false), 0);
            assertEquals(10F, CameraShaderViews.frameTime(10.05F, true), 0);
        }
        CameraShaderViews.frame(true);
        assertEquals(frame + 1, CameraShaderViews.frameNumber(500));
        assertEquals(0.2F, CameraShaderViews.frameTime(0.2F, false), 0);
        CameraShaderViews.frame(false);
        assertEquals(500, CameraShaderViews.frameNumber(500));
        assertEquals(21F, CameraShaderViews.frameTime(21F, true), 0);
    }

    @Test public void sharedShadowTargetsSurviveTheAuxiliaryClearStage() throws Exception {
        java.lang.reflect.Field multi = CameraWorldRender.class.getDeclaredField("multiView");
        multi.setAccessible(true);
        Object target = new Object();
        multi.setBoolean(null, true);
        assertFalse(CameraWorldRender.reuseShadows(false));
        CameraWorldRender.auxiliary(true);
        assertNull(CameraWorldRender.shadowTargets(target));
        assertFalse(CameraWorldRender.reuseShadows(true));
        assertSame(target, CameraWorldRender.shadowTargets(target));
        CameraWorldRender.frame(null);
        assertSame(target, CameraWorldRender.shadowTargets(target));
    }
}
