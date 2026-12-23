package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** SpoutのDLLを呼ぶクラスを、他のMODから分けて読み込みます。JNAは認証機能に同梱したものを使います。 */
final class SpoutBridge {
    private final Method open, send, status, release;

    SpoutBridge() throws IOException {
        if (!System.getProperty("os.name", "").startsWith("Windows") || !System.getProperty("os.arch", "").equals("amd64"))
            throw new IOException("64ビット版のWindowsに対応しています");
        URLClassLoader loader = new URLClassLoader(new URL[] {extract("spout.jar"), extract("launcher-auth.jar")}, null);
        try {
            Class<?> type = loader.loadClass("jp.yellowmqo.clientfeatures.spout.NativeSpout");
            open = type.getMethod("open", String.class);
            send = type.getMethod("send", int.class, int.class, int.class, int.class);
            status = type.getMethod("status");
            release = type.getMethod("release");
        } catch (ReflectiveOperationException | LinkageError exception) {
            loader.close();
            throw new IOException("Spoutのライブラリを読み込めません", exception);
        }
        // DLLはゲームの終了まで使うため、クラスローダーは閉じません。
    }

    void open(String name) throws IOException { call(open, name); }
    boolean send(int texture, int width, int height, int framebuffer) throws IOException {
        return (Boolean) call(send, texture, width, height, framebuffer);
    }
    String status() throws IOException { return (String) call(status); }
    void release() throws IOException { call(release); }

    private static Object call(Method method, Object... arguments) throws IOException {
        try { return method.invoke(null, arguments); }
        catch (InvocationTargetException exception) { throw new IOException("Spoutを呼び出せません: " + exception.getCause().getMessage(), exception.getCause()); }
        catch (IllegalAccessException exception) { throw new IOException("Spoutを呼び出せません", exception); }
    }

    private static URL extract(String name) throws IOException {
        Path file = Files.createTempFile("clientfeatures-", "-" + name); file.toFile().deleteOnExit();
        try (InputStream input = SpoutBridge.class.getResourceAsStream("/clientfeatures/" + name)) {
            if (input == null) throw new IOException("Spoutのライブラリが見つかりません: " + name);
            Files.copy(input, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return file.toUri().toURL();
    }
}
