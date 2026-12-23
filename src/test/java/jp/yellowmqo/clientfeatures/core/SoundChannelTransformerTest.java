package jp.yellowmqo.clientfeatures.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import jp.yellowmqo.clientfeatures.fixes.MinecraftFixes;
import jp.yellowmqo.clientfeatures.fixes.SoundChannels;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import paulscode.sound.SoundSystemConfig;
import static org.junit.Assert.*;

// paulscodeの実際のLibraryを書き換えて初期化し、作られるチャンネル数を確かめます。
// Hodgepodge 2.7.193はpostInitと設定変更で通常64・ストリーミング8を書き戻し、
// KaizPatchX 1.10.4は設定が有効ならpreInitで通常1024・ストリーミング32を設定します。
public class SoundChannelTransformerTest implements Opcodes {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private int normal, streaming;

    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        normal = SoundSystemConfig.getNumberNormalChannels(); streaming = SoundSystemConfig.getNumberStreamingChannels();
    }
    @After public void restore() {
        SoundSystemConfig.setNumberNormalChannels(normal); SoundSystemConfig.setNumberStreamingChannels(streaming);
    }

    @Test public void raisesTheChannelsHodgepodgeWroteBackWithoutChangingItsSetting() throws Exception {
        MinecraftFixes.setSoundChannels(true);
        hodgepodge2_7();
        Object library = initializedLibrary();
        assertEquals(256, channels(library, "normalChannels"));
        assertEquals(8, channels(library, "streamingChannels"));
        // 設定値そのものは書き換えないため、Hodgepodgeが次に読む値も64のままです。
        assertEquals(64, SoundSystemConfig.getNumberNormalChannels());
        assertEquals(256, SoundChannels.createdNormal()); assertEquals(8, SoundChannels.createdStreaming());
    }

    @Test public void keepsLargerCountsRequestedByOtherMods() throws Exception {
        MinecraftFixes.setSoundChannels(true);
        SoundSystemConfig.setNumberNormalChannels(1024); SoundSystemConfig.setNumberStreamingChannels(32);
        Object library = initializedLibrary();
        assertEquals(1024, channels(library, "normalChannels"));
        assertEquals(32, channels(library, "streamingChannels"));
    }

    @Test public void leavesTheEngineUnchangedWhenDisabled() throws Exception {
        // 既定は無効です。
        assertFalse(SoundChannels.enabled());
        hodgepodge2_7();
        assertEquals(64, channels(initializedLibrary(), "normalChannels"));
        MinecraftFixes.setSoundChannels(true); MinecraftFixes.setEnabled(false);
        assertFalse(SoundChannels.active());
        assertEquals(64, channels(initializedLibrary(), "normalChannels"));
    }

    @Test public void capsTheCountAtTheLimitOfTheDetectedLwjgl() throws Exception {
        // 数は選ばず、検出した環境の上限を使います。テスト環境はLWJGL 2なので256です。
        assertFalse(SoundChannels.lwjgl3());
        MinecraftFixes.setSoundChannels(true);
        assertEquals(SoundChannels.LWJGL2_LIMIT, SoundChannels.effectiveCount());
        hodgepodge2_7();
        assertEquals(256, channels(initializedLibrary(), "normalChannels"));
    }

    @Test public void initNeverCreatesMoreChannelsThanTheConstructorPrepared() throws Exception {
        // コンストラクターの後に設定が変わっても、チャンネル名の配列の範囲を超えません。
        MinecraftFixes.setSoundChannels(true);
        hodgepodge2_7();
        Object library = library();
        // コンストラクターは256個分の名前を用意します。その後に他のMODが1024へ変えても256までです。
        SoundSystemConfig.setNumberNormalChannels(1024);
        library.getClass().getMethod("init").invoke(library);
        assertEquals(256, channels(library, "normalChannels"));
    }

    @Test public void patchesOnlyOnceAndLeavesOtherClassesAlone() throws Exception {
        SoundChannelTransformer transformer = new SoundChannelTransformer();
        byte[] original = bytes("paulscode/sound/Library.class");
        byte[] once = transformer.transform(SoundChannelTransformer.LIBRARY, SoundChannelTransformer.LIBRARY, original);
        assertNotSame(original, once);
        assertSame(once, transformer.transform(SoundChannelTransformer.LIBRARY, SoundChannelTransformer.LIBRARY, once));
        assertSame(original, transformer.transform("other", "other", original));
        assertNull(transformer.transform(SoundChannelTransformer.LIBRARY, SoundChannelTransformer.LIBRARY, null));
    }

    /**
     * OpenALのソース数の確認・引き上げは、Library.init()の先頭(チャンネル作成の前)で行います。
     * Sound Filtersのように独自のinit()を持つライブラリや、TrainOperationManageのようにAL.create()の
     * 呼び出し先を書き換えたライブラリでも、super.init()を通るため必ず呼ばれます。
     */
    @Test public void checksOpenAlBeforeCreatingChannelsForReplacedLibraries() throws Exception {
        String name = SoundChannelTransformer.LIBRARY;
        byte[] patched = new SoundChannelTransformer().transform(name, name, bytes("paulscode/sound/Library.class"));
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        for (MethodNode method : node.methods) if (method.name.equals("init") && method.desc.equals("()V")) {
            AbstractInsnNode first = method.instructions.getFirst();
            while (first != null && first.getOpcode() < 0) first = first.getNext();
            assertEquals(ALOAD, first.getOpcode());
            assertEquals("openAlReady", ((MethodInsnNode) first.getNext()).name);
        }
        MinecraftFixes.setSoundChannels(true);
        hodgepodge2_7();
        Loader loader = new Loader();
        loader.define(name, patched);
        Class<?> replaced = loader.define("test.ReplacedOpenAlLibrary", replacedLibrary());
        Field checks = Class.forName("jp.yellowmqo.clientfeatures.fixes.SoundChannelHooks").getDeclaredField("openAlChecks");
        checks.setAccessible(true);
        int before = checks.getInt(null);
        Object library = replaced.getConstructor().newInstance();
        replaced.getMethod("init").invoke(library);
        assertEquals(before + 1, checks.getInt(null));
        assertEquals(256, channels(library, "normalChannels"));
        // テスト環境ではOpenALを作成していないため、引き上げずに未取得(-1)とします。
        assertEquals(-1, SoundChannels.openAlSources());
    }

    private static void hodgepodge2_7() {
        SoundSystemConfig.setNumberNormalChannels(64); SoundSystemConfig.setNumberStreamingChannels(8);
    }
    private static Object library() throws Exception {
        String name = SoundChannelTransformer.LIBRARY;
        byte[] patched = new SoundChannelTransformer().transform(name, name, bytes("paulscode/sound/Library.class"));
        return new Loader().define(name, patched).getConstructor().newInstance();
    }
    private static Object initializedLibrary() throws Exception {
        Object library = library();
        library.getClass().getMethod("init").invoke(library);
        return library;
    }
    private static int channels(Object library, String name) throws Exception {
        // 差し替えたライブラリでは、基底のLibraryのフィールドを読みます。
        Class<?> type = library.getClass();
        while (!type.getName().equals(SoundChannelTransformer.LIBRARY)) type = type.getSuperclass();
        Field field = type.getDeclaredField(name); field.setAccessible(true);
        return ((List<?>) field.get(library)).size();
    }
    // Sound Filtersのライブラリを模し、独自のinit()で作成処理(呼び出し先を書き換えた形)を呼んでからsuper.init()を呼びます。
    private static byte[] replacedLibrary() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, "test/ReplacedOpenAlLibrary", null, "paulscode/sound/Library", null);
        MethodVisitor constructor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode(); constructor.visitVarInsn(ALOAD, 0);
        constructor.visitMethodInsn(INVOKESPECIAL, "paulscode/sound/Library", "<init>", "()V", false);
        constructor.visitInsn(RETURN); constructor.visitMaxs(0, 0); constructor.visitEnd();
        MethodVisitor init = writer.visitMethod(ACC_PUBLIC, "init", "()V", null, null);
        init.visitCode();
        init.visitMethodInsn(INVOKESTATIC, "java/lang/System", "nanoTime", "()J", false); init.visitInsn(POP2);
        init.visitVarInsn(ALOAD, 0);
        init.visitMethodInsn(INVOKESPECIAL, "paulscode/sound/Library", "init", "()V", false);
        init.visitInsn(RETURN); init.visitMaxs(0, 0); init.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
    private static byte[] bytes(String resource) throws Exception {
        try (InputStream input = SoundSystemConfig.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(resource, input);
            ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }
    private static final class Loader extends ClassLoader {
        Loader() { super(SoundChannelTransformerTest.class.getClassLoader()); }
        Class<?> define(String name, byte[] bytes) { return defineClass(name, bytes, 0, bytes.length); }
    }
}
