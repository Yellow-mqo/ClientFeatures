package jp.yellowmqo.clientfeatures.chat;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import jp.yellowmqo.clientfeatures.chat.DriverContext;
import jp.yellowmqo.clientfeatures.chat.Hooks;
import jp.yellowmqo.clientfeatures.chat.ChatLayout;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class DriverContextTest {
    public static final class Player { public Object ridingEntity; }
    public static final class Client { public Player thePlayer = new Player(); }
    private static final Client CLIENT = new Client();
    public static Client client() { return CLIENT; }
    private static final class Input {
        private final int field_146210_g;
        Input(int y) { field_146210_g = y; }
    }
    private static final class Screen {
        private int field_146295_m = 300;
        private Input field_146415_a = new Input(288);
    }
    private static final class MountLoader extends ClassLoader {
        Class<?> create(String name, String parent) {
            ClassWriter writer = new ClassWriter(0);
            writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, parent, null);
            MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
            constructor.visitCode();
            constructor.visitVarInsn(Opcodes.ALOAD, 0);
            constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, parent, "<init>", "()V", false);
            constructor.visitInsn(Opcodes.RETURN);
            constructor.visitMaxs(1, 1);
            constructor.visitEnd();
            writer.visitEnd();
            byte[] bytes = writer.toByteArray();
            return defineClass(name.replace('/', '.'), bytes, 0, bytes.length);
        }
    }
    @org.junit.Test public void followsDriverAndPassengerSwitches() throws Exception {
        // 実環境で確認した運転席・客席の型名を使い、乗降と派生車両を再現します。
        MountLoader loader = new MountLoader();
        loader.create("jp/ngt/rtm/entity/train/EntityTrainBase", "java/lang/Object");
        Object train = loader.create("sample/Train", "jp/ngt/rtm/entity/train/EntityTrainBase").newInstance();
        Object passenger = loader.create("jp/ngt/rtm/entity/train/parts/EntityFloor", "java/lang/Object").newInstance();
        set("minecraftGetter", DriverContextTest.class.getMethod("client"));
        set("playerField", Client.class.getField("thePlayer"));
        set("ridingField", Player.class.getField("ridingEntity"));
        ChatLayout.enabled = true; ChatLayout.shift = true;
        ChatLayout.inputOffsetUp = 80;
        ChatLayout.driverOnly = true;
        Screen screen = new Screen();
        Field inputY = Input.class.getDeclaredField("field_146210_g");
        inputY.setAccessible(true);
        for (Object mount : new Object[] {null, passenger, train, null, new Object(), train}) {
            CLIENT.thePlayer.ridingEntity = mount;
            boolean expected = mount == train;
            if (DriverContext.shouldShift() != expected) { throw new AssertionError("座席判定が一致しません。"); }
            Hooks.refreshInput(screen);
            if (Hooks.adjustInputY(screen.field_146415_a, inputY.getInt(screen.field_146415_a))
                    != (expected ? 208 : 288)) {
                throw new AssertionError("開いたままの入力欄が乗降に追従しません。");
            }
            if (inputY.getInt(screen.field_146415_a) != 288
                    || Hooks.adjustInputY(new Object(), 288) != 288) {
                throw new AssertionError("元の座標または他の入力欄が変更されました。");
            }
        }
        ChatLayout.driverOnly = false;
        CLIENT.thePlayer.ridingEntity = null;
        if (!DriverContext.shouldShift()) { throw new AssertionError("常時モードが動作しません。"); }
        CLIENT.thePlayer = null;
        ChatLayout.driverOnly = true;
        if (DriverContext.shouldShift()) { throw new AssertionError("未入場で位置が変更されました。"); }
        ChatLayout.enabled = false;
        if (DriverContext.shouldShift()) { throw new AssertionError("無効設定が反映されません。"); }
        System.out.println("検証成功: 運転席、客席、降車、他の乗り物、派生車両、未入場、入力欄の乗降追従。");
    }
    private static void set(String name, Object value) throws Exception {
        Field field = DriverContext.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}

