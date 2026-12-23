package jp.yellowmqo.clientfeatures.fixes;

import com.sun.jna.*;
import com.sun.jna.ptr.PointerByReference;
import java.io.IOException;
import java.util.*;

/** Windows標準のSQLiteを使い、他のMODのネイティブライブラリから分離します。 */
public final class NativeSqlite {
    private interface Sqlite extends Library {
        int sqlite3_open_v2(String path, PointerByReference db, int flags, Pointer vfs);
        int sqlite3_close(Pointer db);
        int sqlite3_busy_timeout(Pointer db, int milliseconds);
        int sqlite3_prepare_v2(Pointer db, String sql, int length, PointerByReference statement, Pointer tail);
        int sqlite3_bind_text(Pointer statement, int index, String text, int length, Pointer destructor);
        int sqlite3_step(Pointer statement);
        int sqlite3_column_count(Pointer statement);
        Pointer sqlite3_column_text(Pointer statement, int column);
        int sqlite3_changes(Pointer db);
        int sqlite3_finalize(Pointer statement);
    }
    private static final Sqlite API = Native.load("winsqlite3", Sqlite.class,
        Collections.singletonMap(Library.OPTION_STRING_ENCODING, "UTF-8"));
    private NativeSqlite() {}

    public static synchronized String[][] query(String path, boolean write, String sql, String[] parameters) throws IOException {
        PointerByReference handle = new PointerByReference();
        int result = API.sqlite3_open_v2(path, handle, write ? 2 : 1, null);
        Pointer db = handle.getValue();
        try {
            check(result);
            API.sqlite3_busy_timeout(db, 1500);
            PointerByReference prepared = new PointerByReference();
            check(API.sqlite3_prepare_v2(db, sql, -1, prepared, null));
            Pointer statement = prepared.getValue();
            try {
                for (int i = 0; i < parameters.length; i++)
                    check(API.sqlite3_bind_text(statement, i + 1, parameters[i], -1, Pointer.createConstant(-1L)));
                List<String[]> rows = new ArrayList<String[]>();
                while ((result = API.sqlite3_step(statement)) == 100) {
                    String[] row = new String[API.sqlite3_column_count(statement)];
                    for (int i = 0; i < row.length; i++) {
                        Pointer value = API.sqlite3_column_text(statement, i);
                        row[i] = value == null ? "" : value.getString(0, "UTF-8");
                    }
                    rows.add(row);
                }
                if (result != 101) check(result);
                if (API.sqlite3_column_count(statement) == 0) return new String[][] {{Integer.toString(API.sqlite3_changes(db))}};
                return rows.toArray(new String[rows.size()][]);
            } finally { API.sqlite3_finalize(statement); }
        } finally { if (db != null) API.sqlite3_close(db); }
    }
    private static void check(int result) throws IOException {
        // SQL、応答本文、認証情報を例外やログへ含めません。
        if (result != 0) throw new IOException("Modrinth Appの認証情報DBを利用できません (SQLite " + result + ")");
    }
}
