package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import static org.junit.Assert.*;

public class LoginRecoveryTransformerTest {
    @Test public void actualLoginHandlerKeepsValidStacksAndIsPatchedOnlyOnce() throws Exception {
        byte[] original;
        try (InputStream input = getClass().getResourceAsStream("/net/minecraft/client/network/NetHandlerLoginClient.class")) {
            assertNotNull(input); ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count); original = output.toByteArray();
        }
        LoginRecoveryTransformer transformer = new LoginRecoveryTransformer(); String name = "net.minecraft.client.network.NetHandlerLoginClient";
        byte[] patched = transformer.transform(name, name, original); assertNotSame(original, patched);
        assertSame(patched, transformer.transform(name, name, patched));
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0); int hooks = 0;
        for (MethodNode method : node.methods) {
            boolean changed = false;
            for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode
                && ((MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/fixes/LoginRecoveryHooks")) { changed = true; hooks++; }
            if (changed) new Analyzer(new BasicVerifier()).analyze(node.name, method);
        }
        assertEquals(1, hooks);
    }
}
