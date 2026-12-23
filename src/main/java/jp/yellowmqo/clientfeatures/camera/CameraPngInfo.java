package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

// ギャラリーの情報表示のため、PNGの先頭(画像データより前)だけを読み、画素数と埋め込みの文字情報を取り出します。
// 撮影設定はCameraMetadataが画像データより前に置くため、画像全体を読まずに取り出せます。
final class CameraPngInfo {
    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    /** 文字のチャンク1つの上限です。壊れたファイルで大きな領域を確保しないようにします。 */
    private static final int TEXT_LIMIT = 1 << 20;

    final int width, height;
    /** iTXt・tEXt・zTXtのキーワードと本文です(同じキーワードは最初のもの)。 */
    final Map<String, String> texts;

    private CameraPngInfo(int width, int height, Map<String, String> texts) { this.width = width; this.height = height; this.texts = texts; }

    /** 撮影設定の要約(1行1項目)です。埋め込みがなければnullです。 */
    String summary() { return texts.containsKey(CameraMetadata.SETTINGS_KEYWORD) ? texts.get("Comment") : null; }
    boolean embedded() { return texts.containsKey(CameraMetadata.SETTINGS_KEYWORD); }

    static CameraPngInfo read(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        byte[] signature = new byte[8];
        in.readFully(signature);
        if (!Arrays.equals(signature, SIGNATURE)) throw new IOException("PNGではありません");
        int width = 0, height = 0;
        Map<String, String> texts = new LinkedHashMap<String, String>();
        while (true) {
            int length;
            try { length = in.readInt(); } catch (EOFException end) { break; }
            byte[] type = new byte[4];
            in.readFully(type);
            String name = new String(type, StandardCharsets.US_ASCII);
            if (length < 0) throw new IOException("PNGのチャンクが壊れています");
            if (name.equals("IDAT") || name.equals("IEND")) break;
            boolean text = name.equals("iTXt") || name.equals("tEXt") || name.equals("zTXt");
            if (name.equals("IHDR") || text && length <= TEXT_LIMIT) {
                byte[] data = new byte[length];
                in.readFully(data);
                if (name.equals("IHDR")) {
                    if (length < 8) throw new IOException("PNGのヘッダーが壊れています");
                    width = (data[0] & 255) << 24 | (data[1] & 255) << 16 | (data[2] & 255) << 8 | data[3] & 255;
                    height = (data[4] & 255) << 24 | (data[5] & 255) << 16 | (data[6] & 255) << 8 | data[7] & 255;
                } else {
                    String[] entry = text(name, data);
                    if (entry != null && !texts.containsKey(entry[0])) texts.put(entry[0], entry[1]);
                }
            } else skip(in, length);
            skip(in, 4); // CRC
        }
        return new CameraPngInfo(width, height, texts);
    }

    private static void skip(DataInputStream in, long count) throws IOException {
        while (count > 0) {
            long skipped = in.skip(count);
            if (skipped <= 0) { if (in.read() < 0) throw new EOFException(); skipped = 1; }
            count -= skipped;
        }
    }

    /** 文字のチャンクをキーワードと本文に分けます。読めない形式ならnullです。 */
    static String[] text(String type, byte[] data) {
        int end = indexOf(data, 0);
        if (end <= 0) return null;
        String keyword = new String(data, 0, end, StandardCharsets.ISO_8859_1);
        try {
            if (type.equals("tEXt")) return new String[] {keyword, new String(data, end + 1, data.length - end - 1, StandardCharsets.ISO_8859_1)};
            if (type.equals("zTXt")) {
                if (end + 2 > data.length) return null;
                return new String[] {keyword, new String(inflate(data, end + 2), StandardCharsets.ISO_8859_1)};
            }
            if (end + 3 > data.length) return null;
            boolean compressed = data[end + 1] != 0;
            int language = indexOf(data, end + 3);
            if (language < 0) return null;
            int translated = indexOf(data, language + 1);
            if (translated < 0) return null;
            byte[] body = compressed ? inflate(data, translated + 1) : Arrays.copyOfRange(data, translated + 1, data.length);
            return new String[] {keyword, new String(body, StandardCharsets.UTF_8)};
        } catch (DataFormatException | IOException exception) { return null; }
    }

    private static int indexOf(byte[] data, int from) {
        for (int i = from; i < data.length; i++) if (data[i] == 0) return i;
        return -1;
    }

    private static byte[] inflate(byte[] data, int offset) throws DataFormatException, IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data, offset, data.length - offset);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
                out.write(buffer, 0, count);
                if (out.size() > TEXT_LIMIT) throw new IOException("文字情報が大きすぎます");
            }
            return out.toByteArray();
        } finally { inflater.end(); }
    }
}
