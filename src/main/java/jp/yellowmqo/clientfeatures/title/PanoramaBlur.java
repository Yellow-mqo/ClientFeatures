package jp.yellowmqo.clientfeatures.title;

import java.lang.reflect.Field;

public final class PanoramaBlur {
    private static Object previousProgram;
    private static float previousRadius = -1;
    private PanoramaBlur() {}
    public static void apply(Object program) {
        float radius = TitleSettings.active() && OfficialPanoramas.supported(TitleSettings.panorama) ? (float) TitleSettings.blur : 3;
        if (program == previousProgram && radius == previousRadius) return;
        try {
            Object uniforms = program.getClass().getMethod("getInterface").invoke(program);
            Field field = uniforms.getClass().getDeclaredField("radius"); field.setAccessible(true);
            Object uniform = field.get(uniforms);
            uniform.getClass().getMethod("setFloat", float.class).invoke(uniform, radius);
            previousProgram = program; previousRadius = radius;
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException("Angelicaの背景ぼかしを反映できません", exception); }
    }
}
