package jp.yellowmqo.clientfeatures.spout;

import com.sun.jna.*;
import org.lwjgl.opengl.*;

/** 検証用: 指定した名前の映像を別プロセスで受け取り、大きさと、引数で指定した割合の位置の色(RGBA)を標準出力へ書きます。 */
public final class SpoutReceiver {
    private static NativeLibrary library;
    private static Pointer spout;
    public static void main(String[] arguments) throws Exception {
        Pbuffer context = new Pbuffer(16, 16, new PixelFormat(), null, null); context.makeCurrent();
        String path = Native.extractFromResourcePath("/SpoutLibrary.dll", SpoutReceiver.class.getClassLoader()).getAbsolutePath();
        library = NativeLibrary.getInstance(path);
        spout = library.getFunction("GetSpout").invokePointer(new Object[0]);
        call(16, arguments[0]);
        Memory pixels = new Memory(4096L * 4096 * 4);
        int received = 0;
        for (int i = 0; i < 400; i++) {
            // 最初の受信と大きさの変更では、映像を写さずに更新の印だけを返します。
            // 写した画像も、非同期の読み出しのため数枚遅れて届きます。
            if (call(20, pixels, 0x1908, 0, 0) && !call(21) && ++received > 10) {
                int width = number(25), height = number(26);
                StringBuilder line = new StringBuilder("RECEIVED " + width + "x" + height);
                for (int k = 1; k + 1 < arguments.length; k += 2) {
                    int x = (int) (Double.parseDouble(arguments[k]) * width), y = (int) (Double.parseDouble(arguments[k + 1]) * height);
                    line.append(String.format(" %08X", Integer.reverseBytes(pixels.getInt(((long) y * width + x) * 4))));
                }
                System.out.println(line); method(18).invokeVoid(new Object[] {spout}); context.destroy(); return;
            }
            Thread.sleep(25);
        }
        System.out.println("TIMEOUT");
    }
    private static Function method(int index) { return Function.getFunction(spout.getPointer(0).getPointer(index * 8L)); }
    private static int number(int index, Object... arguments) {
        Object[] all = new Object[arguments.length + 1]; all[0] = spout; System.arraycopy(arguments, 0, all, 1, arguments.length);
        return method(index).invokeInt(all);
    }
    private static boolean call(int index, Object... arguments) { return (number(index, arguments) & 0xFF) != 0; }
}
