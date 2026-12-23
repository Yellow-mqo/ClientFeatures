package jp.yellowmqo.clientfeatures.spout;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import java.io.File;
import java.io.IOException;

/**
 * SpoutLibrary.dll(2.007.018、64ビット)の呼び出しです。他のMODのJNAと混ざらないよう、専用のクラスローダーで読み込みます。
 * SPOUTLIBRARYはC++の仮想関数の表で呼ぶため、SpoutLibrary.hで宣言された順番を番号で指定します。
 * MSVCは同じ名前の関数を、最初に宣言された位置へ後の宣言から順に並べます。GetName()の前にはGetName(std::string)が入るため、
 * GetName()以降の番号はヘッダーの順番より1つ大きくなります。
 * DLLの版を変えるときは、番号がヘッダーの順番と合うかを確かめてください。
 * すべてOpenGLのコンテキストがあるスレッドから呼びます。
 */
public final class NativeSpout {
    private static final int SET_SENDER_NAME = 0, RELEASE_SENDER = 2, SEND_TEXTURE = 4, GET_NAME = 8, GET_CPU = 14, GET_GLDX = 15;
    private static final int GL_TEXTURE_2D = 0x0DE1;
    // 参照がなくなるとJNAが使用中のDLLを解放するため、ゲームの終了まで持ち続けます。
    private static NativeLibrary library;
    private static Pointer spout, table;

    private NativeSpout() {}

    public static void open(String name) throws IOException {
        if (spout == null) {
            File file = Native.extractFromResourcePath("/SpoutLibrary.dll", NativeSpout.class.getClassLoader());
            library = NativeLibrary.getInstance(file.getAbsolutePath());
            spout = library.getFunction("GetSpout").invokePointer(new Object[0]);
            if (spout == null) throw new IOException("Spoutを初期化できません");
            table = spout.getPointer(0);
        }
        method(SET_SENDER_NAME).invokeVoid(new Object[] {spout, name});
    }

    /** OpenGLのテクスチャを送ります。OpenGLは下の行から始まるため、上下を反転して渡します。終わるとframebufferを描画先に戻します。 */
    public static boolean send(int texture, int width, int height, int framebuffer) {
        return bool(method(SEND_TEXTURE), spout, texture, GL_TEXTURE_2D, width, height, 1, framebuffer);
    }

    /** 送信元の名前と、GPU上で共有できているかです。 */
    public static String status() {
        String mode = bool(method(GET_CPU), spout) ? "CPU経由" : bool(method(GET_GLDX), spout) ? "GPU上で共有" : "GPU共有に非対応";
        return method(GET_NAME).invokePointer(new Object[] {spout}).getString(0) + "・" + mode;
    }

    public static void release() { if (spout != null) method(RELEASE_SENDER).invokeVoid(new Object[] {spout, 0}); }

    private static Function method(int index) { return Function.getFunction(table.getPointer((long) index * Native.POINTER_SIZE)); }
    // C++のboolは下位8ビットだけが有効です。
    private static boolean bool(Function function, Object... arguments) { return (function.invokeInt(arguments) & 0xFF) != 0; }
}
