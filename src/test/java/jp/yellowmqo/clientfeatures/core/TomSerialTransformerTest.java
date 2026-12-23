package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.*;
import jp.yellowmqo.clientfeatures.fixes.TomSerialCommand;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class TomSerialTransformerTest implements Opcodes {
    private static final String TARGET = TomSerialTransformer.TARGET;
    private static final String NAME = TARGET.replace('.', '/');
    private static final String POWERSHELL = "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe";
    private static final String SCRIPT = "$native='[DllImport(\"kernel32.dll\")]';[Console]::Out.WriteLine('ON')";

    @Test public void encodesScriptsThatContainQuotes() {
        String[] original = {POWERSHELL, "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", SCRIPT};
        String[] fixed = TomSerialCommand.arguments(original);
        assertEquals(Arrays.asList(POWERSHELL, "-NoProfile", "-ExecutionPolicy", "Bypass", "-EncodedCommand"), Arrays.asList(fixed).subList(0, 5));
        assertEquals(SCRIPT, new String(Base64.getDecoder().decode(fixed[5]), StandardCharsets.UTF_16LE));
        assertEquals("元の配列は変えない", "-Command", original[4]);
    }

    @Test public void leavesOtherCommandsAsTheyAre() {
        // 引用符のないスクリプト・`\"`で逃がしたスクリプト・-EncodedCommand・PowerShell以外は補正しない(TOM側で直った場合を含む)。
        String[][] untouched = {
            {POWERSHELL, "-NoProfile", "-Command", "Start-Sleep 1"},
            {POWERSHELL, "-NoProfile", "-Command", "[DllImport(\\\"kernel32.dll\\\")]"},
            {POWERSHELL, "-NoProfile", "-EncodedCommand", "AAAA"},
            {"powershell.exe", "-Command", SCRIPT, "-NoExit"},
            {"reg", "query", "HKLM\\HARDWARE\\DEVICEMAP\\SERIALCOMM"},
            {"cmd.exe", "-Command", SCRIPT},
            {}, null};
        for (String[] command : untouched) assertSame(command, TomSerialCommand.arguments(command));
        assertEquals("-EncodedCommand", TomSerialCommand.arguments(new String[] {"powershell.exe", "-Command", SCRIPT})[1]);
    }

    @Test public void hooksOnlyTheProcessBuilderArgumentsOfTheSwitchClient() throws Exception {
        TomSerialTransformer transformer = new TomSerialTransformer(); byte[] original = fixture();
        assertSame(original, transformer.transform("other", "other", original));
        assertNull(transformer.transform(TARGET, TARGET, null));
        byte[] patched = transformer.transform(TARGET, TARGET, original);
        assertNotSame(original, patched);
        assertSame("二重に差し込まない", patched, transformer.transform(TARGET, TARGET, patched));
        Class<?> type = new Loader().define(patched);
        Method build = type.getMethod("build", String[].class);
        @SuppressWarnings("unchecked") List<String> command = (List<String>) build.invoke(null, (Object) new String[] {POWERSHELL, "-Command", SCRIPT});
        assertEquals("-EncodedCommand", command.get(1));
        @SuppressWarnings("unchecked") List<String> reg = (List<String>) build.invoke(null, (Object) new String[] {"reg", "query"});
        assertEquals(Arrays.asList("reg", "query"), reg);

        ClassWriter writer = new ClassWriter(0); writer.visit(V1_8, ACC_PUBLIC, NAME, null, "java/lang/Object", null); writer.visitEnd();
        byte[] empty = writer.toByteArray();
        assertSame("呼び出しがない版は変えない", empty, transformer.transform(TARGET, TARGET, empty));
    }

    /** 実物のTOMのクラスを変換して起動し、PowerShellがスクリプトを解釈してCOMポートを開きに行くことを確かめます。 */
    @Test public void installedTomOpensThePortInsteadOfFailingToCompile() throws Exception {
        String path = System.getenv("CLIENTFEATURES_TOM_JAR");
        Assume.assumeTrue(path != null && new File(path).isFile() && File.separatorChar == '\\');
        byte[] original;
        try (JarFile jar = new JarFile(path); InputStream input = jar.getInputStream(jar.getJarEntry(NAME + ".class"))) {
            original = read(input);
        }
        byte[] patched = new TomSerialTransformer().transform(TARGET, TARGET, original);
        assertNotSame(original, patched);
        int hooks = 0;
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray())
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(TomSerialTransformer.HOOK)) hooks++;
        assertTrue(hooks >= 1);

        try (TomLoader loader = new TomLoader(new File(path), patched)) {
            Class<?> type = Class.forName(TARGET, true, loader);
            Object client = type.getEnumConstants()[0];
            Field port = type.getDeclaredField("portName"); port.setAccessible(true); port.set(client, "COM250");
            Method start = type.getDeclaredMethod("startDsrMonitorProcess"); start.setAccessible(true);
            Process process = (Process) start.invoke(client);
            String output = new String(read(process.getInputStream()), "MS932");
            process.waitFor();
            assertTrue(output, output.contains("MONITOR opening \\\\.\\COM250"));
            assertTrue(output, output.contains("MONITOR error OPEN_ERROR"));
            assertFalse(output, output.contains("Add-Type"));
        }
    }

    private static byte[] fixture() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, NAME, null, "java/lang/Object", null);
        MethodVisitor build = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "build", "([Ljava/lang/String;)Ljava/util/List;", null, null);
        build.visitCode();
        build.visitTypeInsn(NEW, "java/lang/ProcessBuilder"); build.visitInsn(DUP); build.visitVarInsn(ALOAD, 0);
        build.visitMethodInsn(INVOKESPECIAL, "java/lang/ProcessBuilder", "<init>", "([Ljava/lang/String;)V", false);
        build.visitMethodInsn(INVOKEVIRTUAL, "java/lang/ProcessBuilder", "command", "()Ljava/util/List;", false);
        build.visitInsn(ARETURN); build.visitMaxs(0, 0); build.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] read(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }

    private static final class Loader extends ClassLoader {
        Loader() { super(TomSerialTransformerTest.class.getClassLoader()); }
        Class<?> define(byte[] bytes) { return defineClass(TARGET, bytes, 0, bytes.length); }
    }

    /** 変換したクラスだけを差し替え、TOMの他のクラスはJARから、ForgeとClientFeaturesは親から読みます。 */
    private static final class TomLoader extends java.net.URLClassLoader {
        private final byte[] patched;
        TomLoader(File jar, byte[] patched) throws IOException {
            super(new java.net.URL[] {jar.toURI().toURL()}, TomSerialTransformerTest.class.getClassLoader());
            this.patched = patched;
        }
        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null && name.equals(TARGET)) loaded = defineClass(name, patched, 0, patched.length);
                if (loaded == null && name.startsWith("com.trainop.")) loaded = findClass(name);
                if (loaded == null) return super.loadClass(name, resolve);
                if (resolve) resolveClass(loaded);
                return loaded;
            }
        }
    }
}
