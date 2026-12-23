package jp.yellowmqo.clientfeatures.chat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import jp.yellowmqo.clientfeatures.chat.core.ChatTransformer;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import static org.junit.Assert.*;

public class ChatIntegrationTest {
    @Test public void transformsInstalledIntelliInputReplacementClasses() throws Exception {
        java.io.File fixture = new java.io.File("build/test-fixtures/IntelliInput.jar");
        org.junit.Assume.assumeTrue(fixture.isFile());
        try (java.util.jar.JarFile jar = new java.util.jar.JarFile(fixture)) {
            for (String simple : new String[] {"GuiChat", "GuiTextField"}) {
                String name = "net.minecraft.client.gui." + simple;
                byte[] bytes;
                try (InputStream input = jar.getInputStream(jar.getJarEntry(name.replace('.', '/') + ".class"))) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    bytes = output.toByteArray();
                }
                ClassNode node = new ClassNode(); new ClassReader(new ChatTransformer().transform(name, name, bytes)).accept(node, 0);
                int calls = 0;
                for (MethodNode method : node.methods) {
                    new Analyzer(new BasicVerifier()).analyze(node.name, method);
                    for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode
                        && ((MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/chat/Hooks")) calls++;
                }
                assertTrue(simple, calls >= 2);
            }
        }
    }
    @Test public void transformsRealMinecraftChatAndInputWithoutStackErrors() throws Exception {
        ChatTransformer transformer = new ChatTransformer();
        for (String simple : new String[] {"GuiChat", "GuiTextField", "GuiNewChat"}) {
            String name = "net.minecraft.client.gui." + simple;
            byte[] bytes;
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
                ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                bytes = output.toByteArray();
            }
            ClassNode node = new ClassNode(); new ClassReader(transformer.transform(name, name, bytes)).accept(node, 0);
            int hooks = 0;
            for (MethodNode method : node.methods) {
                new Analyzer(new BasicVerifier()).analyze(node.name, method);
                for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (call.owner.equals("jp/yellowmqo/clientfeatures/chat/Hooks")) hooks++;
                    assertFalse(call.owner.startsWith("jp/chatshift/"));
                }
            }
            assertTrue(simple, hooks > 0);
        }
    }
    private static byte[] chatClass() throws Exception {
        try (InputStream input = ChatIntegrationTest.class.getClassLoader().getResourceAsStream("net/minecraft/client/gui/GuiNewChat.class")) {
            ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }
    private static java.util.Map<String, Integer> calls(ClassNode node, String owner) throws Exception {
        java.util.Map<String, Integer> calls = new java.util.HashMap<String, Integer>();
        for (MethodNode method : node.methods) {
            new Analyzer(new BasicVerifier()).analyze(node.name, method);
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(owner)) calls.merge(((MethodInsnNode) instruction).name, 1, Integer::sum);
            }
        }
        return calls;
    }
    private static final String SIGN_PICTURE = "com/kamesuta/mc/signpic/render/CustomChatRender";
    /** SignPicture 2.8と同じく、本文の描画を同じ引数で始まる自分のフックへ置き換えます。 */
    private static byte[] signPicture(byte[] bytes) {
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        int replaced = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) instruction;
            if (!call.owner.equals("net/minecraft/client/gui/FontRenderer") || !call.name.equals("drawStringWithShadow")) continue;
            org.objectweb.asm.tree.InsnList hook = new org.objectweb.asm.tree.InsnList();
            hook.add(new org.objectweb.asm.tree.VarInsnNode(org.objectweb.asm.Opcodes.ALOAD, 0));
            hook.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ACONST_NULL));
            hook.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ICONST_0));
            hook.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ICONST_0));
            method.instructions.insertBefore(call, hook);
            method.instructions.set(call, new MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC, SIGN_PICTURE, "hookDrawStringWithShadow",
                "(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;IIILnet/minecraft/client/gui/GuiNewChat;Lnet/minecraft/client/gui/ChatLine;II)I", false));
            replaced++;
        }
        assertEquals(1, replaced);
        org.objectweb.asm.ClassWriter writer = new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
    @Test public void numpadCheckRunsBeforeEveryScreenKeyHandlerAndKeepsTheOriginalBody() throws Exception {
        byte[] original;
        try (java.io.InputStream in = net.minecraft.client.gui.GuiScreen.class.getResourceAsStream("GuiScreen.class")) {
            original = org.apache.commons.io.IOUtils.toByteArray(in);
        }
        ClassNode patched = read(new jp.yellowmqo.clientfeatures.chat.core.ChatTransformer().transform("net.minecraft.client.gui.GuiScreen", "net.minecraft.client.gui.GuiScreen", original));
        org.objectweb.asm.tree.MethodNode input = null;
        for (Object entry : patched.methods) {
            org.objectweb.asm.tree.MethodNode method = (org.objectweb.asm.tree.MethodNode) entry;
            if ((method.name.equals("handleKeyboardInput") || method.name.equals("func_146282_l")) && method.desc.equals("()V")) input = method;
        }
        assertNotNull(input);
        // 先頭で計算機の判定を呼び、使わなかったキーは元のkeyTypedへ進みます。
        org.objectweb.asm.tree.AbstractInsnNode first = input.instructions.getFirst();
        while (first.getOpcode() < 0) first = first.getNext();
        first = first.getNext();
        assertTrue(first instanceof org.objectweb.asm.tree.MethodInsnNode);
        assertEquals("calculatorKey", ((org.objectweb.asm.tree.MethodInsnNode) first).name);
        boolean keyTyped = false;
        for (org.objectweb.asm.tree.AbstractInsnNode node : input.instructions.toArray())
            if (node instanceof org.objectweb.asm.tree.MethodInsnNode && (((org.objectweb.asm.tree.MethodInsnNode) node).name.equals("keyTyped")
                || ((org.objectweb.asm.tree.MethodInsnNode) node).name.equals("func_73869_a"))) keyTyped = true;
        assertTrue(keyTyped);
        // チャット以外の画面では何もしません。
        assertFalse(Hooks.calculatorKey(new Object()));
    }
    private static ClassNode read(byte[] bytes) { ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0); return node; }
    private static byte[] heads(byte[] bytes) {
        String name = "net.minecraft.client.gui.GuiNewChat";
        return new ChatTransformer().transform(name, name, bytes);
    }
    @Test public void drawsHeadsThroughChatLineTextBackgroundAndClickPosition() throws Exception {
        ClassNode node = read(heads(chatClass()));
        java.util.Map<String, Integer> calls = calls(node, "jp/yellowmqo/clientfeatures/chat/ChatHeads");
        // 本文の横位置と背景の右端は行ごとに1回ずつ、クリック判定は横位置の補正を1回だけ通します。
        assertEquals(Integer.valueOf(1), calls.get("shiftLine"));
        assertEquals(Integer.valueOf(1), calls.get("backgroundRight"));
        assertEquals(Integer.valueOf(1), calls.get("adjustMouseX"));
        // 本文と背景の描画呼び出しは残し、ほかのMODが後から同じ呼び出しを書き換えられるようにします。
        assertEquals(Integer.valueOf(1), calls(node, "net/minecraft/client/gui/FontRenderer").get("drawStringWithShadow"));
    }
    @Test public void headsWorkBeforeAndAfterSignPictureReplacesTheChatText() throws Exception {
        // SignPictureが先に置き換えた場合も、そのフックの横位置を補正します。
        ClassNode after = read(heads(signPicture(chatClass())));
        assertEquals(Integer.valueOf(1), calls(after, "jp/yellowmqo/clientfeatures/chat/ChatHeads").get("shiftLine"));
        assertEquals(Integer.valueOf(1), calls(after, "jp/yellowmqo/clientfeatures/chat/ChatHeads").get("backgroundRight"));
        assertEquals(Integer.valueOf(1), calls(after, SIGN_PICTURE).get("hookDrawStringWithShadow"));
        // 顔を先に差し込んだ場合も、SignPictureは元の描画呼び出しを見つけて置き換えられます。
        ClassNode before = read(signPicture(heads(chatClass())));
        assertEquals(Integer.valueOf(1), calls(before, "jp/yellowmqo/clientfeatures/chat/ChatHeads").get("shiftLine"));
        assertEquals(Integer.valueOf(1), calls(before, SIGN_PICTURE).get("hookDrawStringWithShadow"));
    }
    @Test public void readsPlayerNamesFromDecoratedTabListEntries() {
        assertEquals(java.util.Arrays.asList("Alex"), ChatHeads.tabNames("§aAlex"));
        assertTrue(ChatHeads.tabNames("§7[§b駅員§7] §fSteve_01").contains("Steve_01"));
        assertEquals("Steve_01", ChatHeads.parseSender("Steve_01: hi", new java.util.HashSet<String>(ChatHeads.tabNames("[Admin]Steve_01"))));
        assertTrue(ChatHeads.tabNames(null).isEmpty());
    }
    @Test public void readsSenderFromVanillaAndKnownPrefixedFormats() {
        java.util.Set<String> known = new java.util.HashSet<String>(java.util.Arrays.asList("Steve_01", "Alex"));
        assertEquals("Notch", ChatHeads.parseSender("<Notch> hello", known));
        assertEquals("Steve_01", ChatHeads.parseSender("[Admin] steve_01: hi", known));
        assertEquals("Alex", ChatHeads.parseSender("Alex » こんにちは", known));
        assertNull(ChatHeads.parseSender("Welcome: to the server", known));
        assertNull(ChatHeads.parseSender("Alexが参加しました", known));
        assertNull(ChatHeads.parseSender("続きの行です", known));
    }
    @Test public void readsSenderFromLunaChatDefaultFormats() {
        java.util.Set<String> known = new java.util.HashSet<String>(java.util.Arrays.asList("Alex", "Steve_01"));
        // チャンネル発言「[チャンネル]名前: 本文」(Japanize変換は同じ行の末尾に付きます)
        assertEquals("Alex", ChatHeads.parseSender("[global]Alex: konnnitiha (こんにちは)", known));
        assertEquals("Alex", ChatHeads.parseSender("[1][Admin] Alex: hi", known));
        // 個人メッセージ「[送信者 -> 宛先] 本文」とBungeeCord経由の「名前@サーバー: 本文」
        assertEquals("Steve_01", ChatHeads.parseSender("[Steve_01 -> Alex] やあ", known));
        assertEquals("Steve_01", ChatHeads.parseSender("[Steve_01@lobby > Alex@main] やあ".replace(" > ", " -> "), known));
        assertEquals("Alex", ChatHeads.parseSender("Alex@main: hello", known));
        // 2行表示のJapanize行は送信者を持たないため、顔を付けずに左端だけ揃えます。
        assertNull(ChatHeads.parseSender("[JP] こんにちは", known));
        assertNull(ChatHeads.parseSender("[Unknown -> Alex] hi", known));
    }
    @Test public void whiteChatReflectiveReadsFollowTheShiftedInput() throws Exception {
        java.io.File fixture = new java.io.File("build/test-fixtures/WhiteChat.jar");
        org.junit.Assume.assumeTrue(fixture.isFile());
        int replaced = 0;
        try (java.util.jar.JarFile jar = new java.util.jar.JarFile(fixture)) {
            for (String path : new String[] {"dev/whitejpn/wechat/ChatBridge.class", "dev/whitejpn/chatime/ChatInput.class"}) {
                byte[] bytes;
                try (InputStream input = jar.getInputStream(jar.getJarEntry(path))) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    bytes = output.toByteArray();
                }
                String name = path.replace('/', '.').substring(0, path.length() - 6);
                ClassNode node = new ClassNode(); new ClassReader(new ChatTransformer().transform(name, name, bytes)).accept(node, 0);
                for (MethodNode method : node.methods) {
                    new Analyzer(new BasicVerifier()).analyze(node.name, method);
                    for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode) {
                        MethodInsnNode call = (MethodInsnNode) instruction;
                        assertFalse(call.owner.equals("java/lang/reflect/Field") && (call.name.equals("get") || call.name.equals("getInt")));
                        // 補完候補は画面の高さも補正し、日本語入力は変換ウィンドウの換算のため入力欄のY座標だけを補正します。
                        if (call.owner.equals("jp/yellowmqo/clientfeatures/chat/Hooks")) assertEquals(path, path.contains("chatime"), call.name.startsWith("readInput"));
                        if (call.owner.equals("jp/yellowmqo/clientfeatures/chat/Hooks")) replaced++;
                    }
                }
            }
        }
        assertTrue(replaced > 0);
    }
    @Test public void reflectiveReadsAdjustOnlyTheChatScreenAndCurrentInput() throws Exception {
        ChatLayout.enabled = true; ChatLayout.shift = true; ChatLayout.driverOnly = false; ChatLayout.inputOffsetUp = 80;
        try {
            Object chat = sun.misc.Unsafe.class.cast(unsafe()).allocateInstance(net.minecraft.client.gui.GuiChat.class);
            Object other = sun.misc.Unsafe.class.cast(unsafe()).allocateInstance(net.minecraft.client.gui.GuiScreen.class);
            java.lang.reflect.Field height = net.minecraft.client.gui.GuiScreen.class.getDeclaredField("height");
            height.setAccessible(true);
            height.setInt(chat, 300); height.setInt(other, 300);
            assertEquals(220, Hooks.readIntField(height, chat));
            assertEquals(220, Hooks.readField(height, chat));
            assertEquals(300, Hooks.readIntField(height, other));
            // 日本語入力の処理には実際の画面の高さを返し、変換ウィンドウの位置の換算をずらしません。
            assertEquals(300, Hooks.readInputIntField(height, chat));
            assertEquals(300, Hooks.readInputField(height, chat));
            ChatLayout.shift = false;
            assertEquals(300, Hooks.readIntField(height, chat));
        } finally { ChatLayout.enabled = false; }
    }
    private static Object unsafe() throws Exception {
        java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        return field.get(null);
    }
    @Test public void migratesChatShiftSettingsOutOfRtmTools() {
        java.util.Properties old = new java.util.Properties();
        old.setProperty("rtmtools.enabled", "true"); old.setProperty("rtmtools.chatShift", "true");
        old.setProperty("rtmtools.offsetUp", "120"); old.setProperty("rtmtools.inputOffsetUp", "30"); old.setProperty("rtmtools.driverOnly", "true");
        ChatLayout.migrate(old);
        assertTrue(ChatLayout.enabled); assertTrue(ChatLayout.shift); assertFalse(ChatLayout.heads);
        assertEquals(120, ChatLayout.offsetUp); assertEquals(30, ChatLayout.inputOffsetUp); assertTrue(ChatLayout.driverOnly);
        old.setProperty("rtmtools.enabled", "false");
        ChatLayout.migrate(old); assertFalse(ChatLayout.enabled);
        // 以前の設定がなければ、顔の表示と上移動を無効にした既定値で始めます。
        ChatLayout.migrate(new java.util.Properties());
        assertFalse(ChatLayout.enabled); assertFalse(ChatLayout.heads); assertFalse(ChatLayout.shift); assertEquals(80, ChatLayout.offsetUp);
    }
    @Test public void hatLayerMatchesInGameScale() {
        assertEquals(1.125F, ChatHeads.HAT / ChatHeads.FACE, 0);
        // 帽子の左右に余白を取り、本文は余白の分も含めてずらします。
        assertTrue(ChatHeads.LEFT > 0 && ChatHeads.GAP > 0);
        assertEquals(ChatHeads.LEFT + ChatHeads.HAT + ChatHeads.GAP, ChatHeads.OFFSET, 0);
    }
    @Test public void relocatedMouseCorrectionAndInputClampingMatchGuiScale() {
        for (int scale = 1; scale <= 4; scale++) for (int offset : new int[] {0, 80, 200}) {
            Hooks.update(offset, scale);
            assertEquals(100, Hooks.adjustMouseY(100 + offset * scale));
        }
        ChatLayout.enabled = true; ChatLayout.shift = true; ChatLayout.driverOnly = false; ChatLayout.inputOffsetUp = 80;
        assertEquals(220, Hooks.adjustInputHeight(300)); assertEquals(16, Hooks.adjustInputHeight(50));
        ChatLayout.shift = false; assertEquals(300, Hooks.adjustInputHeight(300));
        ChatLayout.shift = true;
        ChatLayout.enabled = false; assertEquals(300, Hooks.adjustInputHeight(300));
    }
}
