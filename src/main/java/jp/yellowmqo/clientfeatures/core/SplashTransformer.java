package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

public final class SplashTransformer implements IClassTransformer, Opcodes {
    private static final String SPLASH = "cpw.mods.fml.client.SplashProgress";
    private static final String THEME = "jp/yellowmqo/clientfeatures/core/Theme";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !(SPLASH.equals(transformedName) || (SPLASH + "$3").equals(transformedName) || (SPLASH + "$SplashFontRenderer").equals(transformedName) || (SPLASH + "$Texture").equals(transformedName))) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        if (SPLASH.equals(transformedName)) {
            MethodNode openWrapper = null;
            for (MethodNode method : node.methods) {
                if ("open".equals(method.name) && method.desc.endsWith(")Ljava/io/InputStream;")) {
                    method.name = "dawncanvas$openOriginal";
                    openWrapper = new MethodNode(ACC_PRIVATE | ACC_STATIC, "open", method.desc, null, new String[] {"java/io/IOException"});
                    openWrapper.instructions.add(new VarInsnNode(ALOAD, 0));
                    openWrapper.instructions.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/core/StartupAssets", "openOrDefault", "(Ljava/lang/Object;)Ljava/io/InputStream;", false));
                    openWrapper.instructions.add(new InsnNode(ARETURN));
                    openWrapper.maxLocals = 1;
                    changed = true;
                }
                boolean color = "getHex".equals(method.name) && "(Ljava/lang/String;I)I".equals(method.desc);
                boolean text = "getString".equals(method.name) && "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;".equals(method.desc);
                if (!color && !text) continue;
                for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext()) {
                    if (instruction.getOpcode() != (color ? IRETURN : ARETURN)) continue;
                    InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(ALOAD, 0));
                    hook.add(new InsnNode(SWAP));
                    hook.add(new MethodInsnNode(INVOKESTATIC, THEME, color ? "resolveColor" : "resolveString",
                        color ? "(Ljava/lang/String;I)I" : "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false));
                    method.instructions.insertBefore(instruction, hook);
                    changed = true;
                }
            }
            if (openWrapper != null) node.methods.add(openWrapper);
        } else if ((SPLASH + "$3").equals(transformedName)) {
            for (MethodNode method : node.methods) {
                if (method.name.equals("drawBar") && method.desc.equals("(Lcpw/mods/fml/common/ProgressManager$ProgressBar;)V")) {
                    int color = 0;
                    for (AbstractInsnNode instruction : method.instructions.toArray()) {
                        if (!(instruction instanceof MethodInsnNode)) continue;
                        MethodInsnNode call = (MethodInsnNode) instruction;
                        if (call.owner.equals(node.name) && call.name.equals("setColor") && call.desc.equals("(I)V") && color++ == 3) {
                            InsnList hook = new InsnList();
                            hook.add(new VarInsnNode(ALOAD, 1));
                            hook.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/render/LoadingBarColors", "forge", "(ILjava/lang/Object;)I", false));
                            method.instructions.insertBefore(call, hook); changed = true;
                        }
                    }
                }
                if (method.name.equals("setColor") && method.desc.equals("(I)V")) {
                    InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(ILOAD, 1));
                    hook.add(new MethodInsnNode(INVOKESTATIC, THEME, "memoryColor", "(I)I", false));
                    hook.add(new VarInsnNode(ISTORE, 1));
                    method.instructions.insert(hook);
                    changed = true;
                }
                if (!method.name.equals("run")) continue;
                int texture = 0;
                boolean logo = false;
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode)) continue;
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (logo && call.owner.equals("org/lwjgl/opengl/GL11") && call.name.equals("glVertex2f")) {
                        call.owner = "jp/yellowmqo/clientfeatures/render/SplashOverlay";
                        call.name = "logoVertex";
                        changed = true;
                    }
                    if (call.owner.equals("org/lwjgl/opengl/GL11") && call.name.equals("glEnd")) logo = false;
                    if (call.owner.equals("org/lwjgl/opengl/Display") && call.name.equals("update")) {
                        method.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC,
                            "jp/yellowmqo/clientfeatures/render/SplashOverlay", "drawCredit", "()V", false));
                        changed = true;
                    }
                    if (call.owner.equals("cpw/mods/fml/client/SplashProgress$Texture") && call.name.equals("bind")) {
                        logo = texture == 0;
                        InsnList hook = new InsnList();
                        hook.add(new InsnNode(texture++ == 0 ? ICONST_0 : ICONST_1));
                        hook.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/render/SplashOverlay", "tintImage", "(Z)V", false));
                        method.instructions.insert(call, hook);
                        changed = true;
                    }
                }
            }
        } else if ((SPLASH + "$Texture").equals(transformedName)) {
            // 画像を読み込んだ直後、テクスチャへ送る前の画像を受け取ります。読み込みの呼び出しは残し、戻り値だけを補正します。
            for (MethodNode method : node.methods) if (method.name.equals("<init>")) for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!call.owner.equals("javax/imageio/ImageReader") || !call.name.equals("read") || !call.desc.equals("(I)Ljava/awt/image/BufferedImage;")) continue;
                InsnList hook = new InsnList();
                hook.add(new VarInsnNode(ALOAD, 1));
                hook.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/render/SplashLogo", "load",
                    "(Ljava/awt/image/BufferedImage;Ljava/lang/Object;)Ljava/awt/image/BufferedImage;", false));
                method.instructions.insert(call, hook);
                changed = true;
            }
        } else {
            // 専用フォント側で色を補正するため、他MODが追加した起動画面の文字にも反映されます。
            String methodName = LoadingPlugin.obfuscated ? "func_78276_b" : "drawString";
            MethodNode method = new MethodNode(ACC_PUBLIC, methodName, "(Ljava/lang/String;III)I", null, null);
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new VarInsnNode(ALOAD, 1));
            method.instructions.add(new VarInsnNode(ILOAD, 2));
            method.instructions.add(new VarInsnNode(ILOAD, 3));
            method.instructions.add(new VarInsnNode(ALOAD, 1));
            method.instructions.add(new VarInsnNode(ILOAD, 4));
            method.instructions.add(new MethodInsnNode(INVOKESTATIC, THEME, "fontColor", "(Ljava/lang/String;I)I", false));
            method.instructions.add(new MethodInsnNode(INVOKESPECIAL, node.superName, methodName, method.desc, false));
            method.instructions.add(new InsnNode(IRETURN));
            method.maxLocals = 5;
            node.methods.add(method);
            changed = true;
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
}
