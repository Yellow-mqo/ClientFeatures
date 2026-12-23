package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;

/** 認証情報の内容を出力せず、分離したWindows用のDB接続を呼び出します。 */
final class LauncherDatabase {
    private static Method query;
    private LauncherDatabase() {}
    static synchronized String[][] query(File db, boolean write, String sql, String... parameters) throws IOException {
        if (!db.isFile()) throw new IOException("ランチャーの認証情報が見つかりません");
        try {
            if (query == null) {
                if (!System.getProperty("os.name", "").startsWith("Windows"))
                    throw new IOException("DB形式の認証情報の読み込みはWindowsに対応しています");
                Path jar = Files.createTempFile("clientfeatures-launcher-auth-", ".jar"); jar.toFile().deleteOnExit();
                try (InputStream input = LauncherDatabase.class.getResourceAsStream("/clientfeatures/launcher-auth.jar")) {
                    if (input == null) throw new IOException("認証情報の読み込みライブラリが見つかりません");
                    Files.copy(input, jar, StandardCopyOption.REPLACE_EXISTING);
                }
                final URLClassLoader loader = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
                try { query = loader.loadClass("jp.yellowmqo.clientfeatures.fixes.NativeSqlite")
                    .getMethod("query", String.class, boolean.class, String.class, String[].class); }
                catch (ReflectiveOperationException | LinkageError exception) { loader.close(); throw exception; }
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try { loader.close(); } catch (IOException ignored) { }
                }, "ClientFeatures Launcher Database"));
            }
            return (String[][]) query.invoke(null, db.getAbsolutePath(), write, sql, parameters);
        } catch (InvocationTargetException exception) {
            throw new IOException("ランチャーの認証情報を読み書きできません (" + exception.getCause().getClass().getSimpleName() + ")。時間を空けて接続し直してください");
        } catch (ReflectiveOperationException | LinkageError exception) {
            throw new IOException("ランチャーの認証情報を読み込めません");
        }
    }
}
