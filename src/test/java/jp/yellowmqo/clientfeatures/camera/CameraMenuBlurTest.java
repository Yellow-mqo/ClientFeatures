package jp.yellowmqo.clientfeatures.camera;

import java.io.File;
import java.lang.reflect.Field;
import java.util.jar.JarFile;
import org.junit.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class CameraMenuBlurTest {
    public static final class Config { public static String[] menuBlurExcludedGuis; }

    @Test public void addsOnlyTheCameraAndKeepsTheUsersList() throws Exception {
        Field field = CameraMenuBlur.field(Config.class); String camera = CameraScreen.class.getName();
        Config.menuBlurExcludedGuis = new String[] {"example.Gui"};
        CameraMenuBlur.exclude(field); String[] added = Config.menuBlurExcludedGuis;
        assertArrayEquals(new String[] {"example.Gui", camera}, added);
        CameraMenuBlur.exclude(field); assertSame("フレームごとに増えています", added, Config.menuBlurExcludedGuis);
        // 設定の読み直しで一覧が戻っても、次のフレームで除外し直します。
        Config.menuBlurExcludedGuis = new String[0]; CameraMenuBlur.exclude(field);
        assertArrayEquals(new String[] {camera}, Config.menuBlurExcludedGuis);
        Config.menuBlurExcludedGuis = null; CameraMenuBlur.exclude(field);
        assertArrayEquals(new String[] {camera}, Config.menuBlurExcludedGuis);
    }
    @Test public void doesNothingWithoutAngelica() { CameraMenuBlur.exclude(); CameraMenuBlur.exclude(); }

    // 実物のAngelicaが、この一覧と画面のクラス名を比べていることを確かめます。
    @Test public void realAngelicaReadsTheList() throws Exception {
        String path = System.getenv("CLIENTFEATURES_ANGELICA_JAR"); Assume.assumeTrue(path != null && new File(path).isFile());
        try (JarFile jar = new JarFile(path)) {
            Assume.assumeNotNull(jar.getJarEntry("com/gtnewhorizons/angelica/blur/MenuBlur.class"));
            String owner = CameraMenuBlur.CONFIG.replace('.', '/'); boolean declared = false, read = false;
            for (FieldNode field : node(jar, owner).fields) declared |= field.name.equals("menuBlurExcludedGuis") && field.desc.equals("[Ljava/lang/String;")
                && (field.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC);
            for (MethodNode method : node(jar, "com/gtnewhorizons/angelica/blur/MenuBlur").methods) if (method.name.equals("shouldBlur"))
                for (AbstractInsnNode code : method.instructions.toArray()) read |= code instanceof FieldInsnNode && ((FieldInsnNode) code).name.equals("menuBlurExcludedGuis");
            assertTrue(declared); assertTrue(read);
        }
    }
    private static ClassNode node(JarFile jar, String name) throws Exception {
        byte[] bytes = com.google.common.io.ByteStreams.toByteArray(jar.getInputStream(jar.getJarEntry(name + ".class")));
        // テストのASMが知らない新しいクラスの版でも、中身だけを読めるようにします。
        if (bytes[7] > 52) bytes[7] = 52;
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES); return node;
    }
}
