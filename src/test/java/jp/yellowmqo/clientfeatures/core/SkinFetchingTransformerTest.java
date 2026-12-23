package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import java.util.jar.JarFile;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import static org.junit.Assert.*;

public class SkinFetchingTransformerTest {
    private static final String PLAYER = "net.minecraft.client.entity.AbstractClientPlayer";
    private static final String PROVIDER = "lain.mods.skins.providers.MojangSkinProvider";
    private static final String HOOK = "jp/yellowmqo/clientfeatures/fixes/SkinRecoveryHooks";
    @Test public void actualMinecraftAndSkinPortClassesArePatchedOnceWithValidStacks() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/net/minecraft/client/entity/AbstractClientPlayer.class")) {
            assertNotNull(input); verify(PLAYER, read(input), 2);
        }
        try (JarFile jar = new JarFile("build/test-fixtures/SkinPort-original.jar");
                InputStream input = jar.getInputStream(jar.getJarEntry(PROVIDER.replace('.', '/') + ".class"))) {
            verify(PROVIDER, read(input), 1);
        }
    }
    @Test public void unrelatedClassesAndNullBytesAreUntouched() {
        SkinFetchingTransformer transformer = new SkinFetchingTransformer();
        byte[] original = new byte[] {1, 2, 3};
        assertSame(original, transformer.transform("Other", "Other", original));
        assertNull(transformer.transform(PLAYER, PLAYER, null));
    }
    private void verify(String name, byte[] original, int expected) throws Exception {
        SkinFetchingTransformer transformer = new SkinFetchingTransformer();
        byte[] patched = transformer.transform(name, name, original);
        assertNotSame(original, patched); assertSame(patched, transformer.transform(name, name, patched));
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        int count = 0;
        for (MethodNode method : node.methods) {
            boolean changed = false;
            for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode
                    && ((MethodInsnNode) instruction).owner.equals(HOOK)) { changed = true; count++; }
            if (changed) new Analyzer(new BasicVerifier()).analyze(node.name, method);
        }
        assertEquals(expected, count);
    }
    private byte[] read(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }
}
