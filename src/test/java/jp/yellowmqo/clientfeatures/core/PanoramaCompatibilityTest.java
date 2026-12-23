package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import jp.yellowmqo.clientfeatures.title.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PanoramaCompatibilityTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    public static final class ReplacedMenu {
        private static final String[] field_73978_o = {"元0", "元1", "元2", "元3", "元4", "元5"};
        public static String[] renderSkybox() { return field_73978_o; }
    }
    public static final class Uniform { float value; public void setFloat(float value) { this.value = value; } }
    public static final class Uniforms { private final Uniform radius = new Uniform(); }
    public static final class Program { final Uniforms uniforms = new Uniforms(); public Object getInterface() { return uniforms; } }
    @Test public void realMenuArrayReceivesSelectedTexturesAndRestoresThem() throws Exception {
        Class<?> menu = net.minecraft.client.gui.GuiMainMenu.class;
        java.lang.reflect.Field field = menu.getDeclaredField("titlePanoramaPaths"); field.setAccessible(true);
        Object[] original = (Object[]) field.get(null), saved = original.clone();
        net.minecraft.util.ResourceLocation[] selected = new net.minecraft.util.ResourceLocation[6];
        for (int i = 0; i < 6; i++) selected[i] = new net.minecraft.util.ResourceLocation("clientfeatures:test/panorama_" + i);
        PanoramaBinding binding = new PanoramaBinding(menu);
        try {
            binding.apply(selected); assertSame(original, field.get(null)); assertArrayEquals(selected, (Object[]) field.get(null));
        } finally { binding.apply(null); }
        assertArrayEquals(saved, (Object[]) field.get(null));
    }
    @Test public void replacementRendererSeesSelectionAndRestoresOriginalArray() throws Exception {
        String[] original = ReplacedMenu.renderSkybox(), saved = original.clone();
        PanoramaBinding binding = new PanoramaBinding(ReplacedMenu.class);
        try {
            String[] selected = {"選択0", "選択1", "選択2", "選択3", "選択4", "選択5"};
            binding.apply(selected); assertSame(original, ReplacedMenu.renderSkybox()); assertArrayEquals(selected, ReplacedMenu.renderSkybox());
            try { binding.apply(new String[] {"不足"}); fail(); } catch (IllegalArgumentException expected) { }
            assertArrayEquals(selected, ReplacedMenu.renderSkybox());
            binding.apply(null); assertArrayEquals(saved, ReplacedMenu.renderSkybox());
            selected[0] = "別の背景"; binding.apply(selected); assertArrayEquals(selected, ReplacedMenu.renderSkybox());
        } finally { binding.apply(null); }
    }
    @Test public void angelicaBlurChangesImmediatelyAndRestoresDefault() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "settings.properties"));
        TitleCanvasSettings.setEnabled(true);
        boolean enabled = TitleSettings.enabled; double blur = TitleSettings.blur; String panorama = TitleSettings.panorama;
        try {
            Program program = new Program(); TitleSettings.enabled = true; TitleSettings.panorama = "26.3";
            TitleSettings.blur = 5; PanoramaBlur.apply(program); assertEquals(5, program.uniforms.radius.value, 0);
            TitleSettings.blur = 0; PanoramaBlur.apply(program); assertEquals(0, program.uniforms.radius.value, 0);
            TitleSettings.enabled = false; PanoramaBlur.apply(program); assertEquals(3, program.uniforms.radius.value, 0);
        } finally { TitleSettings.enabled = enabled; TitleSettings.blur = blur; TitleSettings.panorama = panorama; }
    }
    @Test public void patchesInstalledAngelicaRenderer() throws Exception {
        String jar = System.getenv("CLIENTFEATURES_ANGELICA_JAR"); org.junit.Assume.assumeNotNull(jar);
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            String owner = "com/gtnewhorizons/angelica/render/PanoramaRenderer";
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream input = zip.getInputStream(zip.getEntry(owner + ".class"))) {
                byte[] buffer = new byte[8192]; int count; while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            }
            byte[] patched = new TitleTransformer().transform(owner.replace('/', '.'), owner.replace('/', '.'), bytes.toByteArray());
            org.objectweb.asm.tree.ClassNode node = new org.objectweb.asm.tree.ClassNode(); new org.objectweb.asm.ClassReader(patched).accept(node, 0);
            int hooks = 0, sharp = 0, pitch = 0;
            for (org.objectweb.asm.tree.MethodNode method : node.methods) for (org.objectweb.asm.tree.AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode && ((org.objectweb.asm.tree.MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/title/PanoramaBlur")) hooks++;
                if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode && ((org.objectweb.asm.tree.MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/title/SharpPanorama")) sharp++;
                if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode && ((org.objectweb.asm.tree.MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/title/PanoramaView")) pitch++;
            }
            assertEquals(1, hooks); assertEquals(1, sharp); assertEquals(1, pitch);
            for (org.objectweb.asm.tree.MethodNode method : node.methods) {
                new org.objectweb.asm.tree.analysis.Analyzer<org.objectweb.asm.tree.analysis.BasicValue>(new org.objectweb.asm.tree.analysis.BasicVerifier()).analyze(node.name, method);
            }
        }
    }
}
