package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.util.jar.JarFile;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import static org.junit.Assert.*;

// 実物のKaizPatchXのクラスへ、灯りの記録を1か所ずつ差し込めることを確認します。
public class RtmLampTransformerTest {
    @Test public void hooksRealVehicleRendering() throws Exception {
        String path = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR");
        Assume.assumeTrue(path != null && new File(path).isFile());
        try (JarFile jar = new JarFile(path)) {
            assertEquals("[part]", hooks(jar, "jp.ngt.rtm.render.Parts"));
            assertEquals("[body, rollsign]", hooks(jar, "jp.ngt.rtm.entity.vehicle.RenderVehicleBase"));
            assertEquals("[forced, forced, forced]", hooks(jar, "jp.ngt.ngtlib.renderer.GLHelper"));
        }
    }
    // CrossTieなどのMixinが@Overwriteで丸ごと置き換えるメソッドへ差し込むと、目印が消えます。
    @Test public void crossTieDoesNotReplaceHookedMethods() throws Exception {
        String rtm = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR"), crossTie = System.getenv("CLIENTFEATURES_CROSSTIE_JAR");
        Assume.assumeTrue(rtm != null && new File(rtm).isFile() && crossTie != null && new File(crossTie).isFile());
        java.util.Set<String> hooked = new java.util.TreeSet<String>(), replaced = new java.util.TreeSet<String>();
        try (JarFile jar = new JarFile(rtm)) {
            for (String name : new String[] {"jp.ngt.rtm.render.Parts", "jp.ngt.rtm.entity.vehicle.RenderVehicleBase", "jp.ngt.ngtlib.renderer.GLHelper"}) {
                byte[] bytes = com.google.common.io.ByteStreams.toByteArray(jar.getInputStream(jar.getJarEntry(name.replace('.', '/') + ".class")));
                ClassNode node = new ClassNode(); new ClassReader(new RtmLampTransformer().transform(name, name, bytes)).accept(node, 0);
                for (MethodNode method : node.methods) for (AbstractInsnNode code : method.instructions.toArray())
                    if (code instanceof MethodInsnNode && ((MethodInsnNode) code).owner.endsWith("/CameraLamps")) hooked.add(node.name + "." + method.name + method.desc);
            }
        }
        try (JarFile jar = new JarFile(crossTie)) {
            for (java.util.Enumeration<java.util.jar.JarEntry> entries = jar.entries(); entries.hasMoreElements();) {
                java.util.jar.JarEntry entry = entries.nextElement(); if (!entry.getName().contains("/mixins/") || !entry.getName().endsWith(".class")) continue;
                ClassNode node = new ClassNode(); new ClassReader(com.google.common.io.ByteStreams.toByteArray(jar.getInputStream(entry))).accept(node, ClassReader.SKIP_CODE);
                for (String target : targets(node)) for (MethodNode method : node.methods) if (method.visibleAnnotations != null)
                    for (AnnotationNode annotation : method.visibleAnnotations) if (annotation.desc.endsWith("/Overwrite;")) replaced.add(target + "." + method.name + method.desc);
            }
        }
        assertEquals(hooked.toString(), 6, hooked.size());
        assertTrue("CrossTieの書き換えを読めていません", replaced.contains("jp/ngt/rtm/render/ModelObject.renderWithTexture(Ljava/lang/Object;IF)V"));
        hooked.retainAll(replaced); assertTrue("上書きされる差し込み先: " + hooked, hooked.isEmpty());
    }
    private static java.util.List<String> targets(ClassNode node) {
        java.util.List<String> result = new java.util.ArrayList<String>();
        if (node.invisibleAnnotations != null) for (AnnotationNode annotation : node.invisibleAnnotations) if (annotation.desc.endsWith("/Mixin;") && annotation.values != null)
            for (int i = 0; i < annotation.values.size(); i += 2) for (Object target : (java.util.List<?>) (annotation.values.get(i + 1) instanceof java.util.List ? annotation.values.get(i + 1) : java.util.Collections.emptyList()))
                result.add(target instanceof Type ? ((Type) target).getInternalName() : String.valueOf(target).replace('.', '/'));
        return result;
    }
    @Test public void leavesOtherClassesAlone() {
        byte[] bytes = new byte[0];
        assertSame(bytes, new RtmLampTransformer().transform("example.Other", "example.Other", bytes));
        assertNull(new RtmLampTransformer().transform("jp.ngt.rtm.render.Parts", "jp.ngt.rtm.render.Parts", null));
    }
    private static String hooks(JarFile jar, String name) throws Exception {
        byte[] original = com.google.common.io.ByteStreams.toByteArray(jar.getInputStream(jar.getJarEntry(name.replace('.', '/') + ".class")));
        // オフセット画面の差し込みが先に入ったクラスでも確かめます。
        byte[] patched = new RtmLampTransformer().transform(name, name, new RtmGuiTransformer().transform(name, name, original));
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        java.util.List<String> found = new java.util.ArrayList<String>();
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray())
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.endsWith("/CameraLamps")) {
                MethodInsnNode call = (MethodInsnNode) instruction; found.add(call.name);
                new Analyzer(new BasicVerifier()).analyze(node.name, method);
                boolean exists = false;
                for (java.lang.reflect.Method target : jp.yellowmqo.clientfeatures.camera.CameraLamps.class.getMethods())
                    exists |= target.getName().equals(call.name) && Type.getMethodDescriptor(target).equals(call.desc);
                assertTrue(call.name + call.desc, exists);
            }
        java.util.Collections.sort(found); return found.toString();
    }
}
