package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import jp.yellowmqo.clientfeatures.BuildInfo;

// 撮影設定を写真のPNGへ埋め込むチャンクを作ります。撮影設定だけを入れ、場所や日時などの撮影時の状況は入れません。
// - iTXt「Software」: 書き出したMODと版
// - iTXt「Comment」: 人が読むための要約(画像ツールのコメント欄に出ます)
// - iTXt「ClientFeatures.CameraSettings」: 撮影設定の保存形式(キー=値)。後で設定を読み込むときに使います。
// - eXIf: 写真の標準の項目(焦点距離・35mm判換算・露出補正・シャッタースピード・画素数・ソフト名)
// チャンクはPNGの規定に従い、画像データ(IDAT)より前に置きます。
final class CameraMetadata {
    static final String SETTINGS_KEYWORD = "ClientFeatures.CameraSettings";
    private CameraMetadata() {}

    static String software() { return "ClientFeatures " + BuildInfo.VERSION; }

    /** iTXtのチャンクの中身を、キーワードと文の組で返します。 */
    static Map<String, String> texts(CameraSettings settings) {
        Map<String, String> texts = new java.util.LinkedHashMap<String, String>();
        texts.put("Software", software());
        texts.put("Comment", summary(settings));
        texts.put(SETTINGS_KEYWORD, properties(settings));
        return texts;
    }

    /** 人が読むための撮影設定の要約です。 */
    static String summary(CameraSettings s) {
        List<String> lines = new ArrayList<String>();
        lines.add(String.format(Locale.ROOT, "画角: %.1f度 (35mm判換算 %.1fmm)", s.fov, s.focalLength()));
        lines.add(String.format(Locale.ROOT, "露出: %+.1f EV", s.exposure / 100.0));
        lines.add("縦横比: " + s.aspectLabel() + (s.portrait() ? " (縦向き)" : ""));
        lines.add("黒帯: " + (s.barMode == 0 ? "なし" : s.barMode == 1 ? "16:9" : "9:16"));
        lines.add("画像の大きさ: " + s.photoSizeLabel());
        lines.add("プレイヤー表示: " + s.playerVisibility.label);
        lines.add(s.depthOfField ? String.format(Locale.ROOT, "被写界深度: 合焦距離 %.1f blocks / ぼかしの強さ %.0f%%", s.focusDistance, s.blurStrength) : "被写界深度: OFF");
        lines.add(s.shutter ? "モーションブラー: シャッター " + CameraSettings.SHUTTER_LABELS[s.shutterSpeed] + " 秒" : "モーションブラー: OFF");
        lines.add(s.bloom ? "ブルーム: 光の広がり " + s.bloomRange + "% / 光の強さ " + s.bloomStrength + "%" : "ブルーム: OFF");
        StringBuilder text = new StringBuilder();
        for (String line : lines) { if (text.length() > 0) text.append('\n'); text.append(line); }
        return text.toString();
    }

    /** 撮影設定の保存形式(CameraSettings.write)を、キーの順に1行ずつ「キー=値」で並べます。 */
    static String properties(CameraSettings settings) {
        Properties p = new Properties(); settings.write(p, "");
        Map<String, String> sorted = new TreeMap<String, String>();
        for (String key : p.stringPropertyNames()) sorted.put(key, p.getProperty(key));
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) text.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        return text.toString();
    }

    /** iTXtのチャンクの中身です(圧縮なし・言語の指定なし)。 */
    static byte[] itxt(String keyword, String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] name = keyword.getBytes(StandardCharsets.ISO_8859_1);
        out.write(name, 0, name.length);
        out.write(0); out.write(0); out.write(0); // キーワードの終端・圧縮なし・圧縮方式
        out.write(0); out.write(0); // 言語タグ(空)・翻訳したキーワード(空)
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    private static final int ASCII = 2, SHORT = 3, LONG = 4, RATIONAL = 5, UNDEFINED = 7, SRATIONAL = 10;
    private static final class Entry {
        final int tag, type, count; final byte[] value;
        Entry(int tag, int type, int count, byte[] value) { this.tag = tag; this.type = type; this.count = count; this.value = value; }
    }

    /** eXIfのチャンクの中身(ビッグエンディアンのTIFF形式)です。 */
    static byte[] exif(CameraSettings s, int width, int height) {
        List<Entry> root = new ArrayList<Entry>(), photo = new ArrayList<Entry>();
        byte[] software = (software() + "\0").getBytes(StandardCharsets.US_ASCII);
        root.add(new Entry(0x0131, ASCII, software.length, software));
        double mm = s.focalLength();
        if (s.shutter) photo.add(new Entry(0x829A, RATIONAL, 1, rational(shutterTime(CameraSettings.SHUTTER_LABELS[s.shutterSpeed]))));
        photo.add(new Entry(0x9000, UNDEFINED, 4, "0232".getBytes(StandardCharsets.US_ASCII)));
        photo.add(new Entry(0x9204, SRATIONAL, 1, rational(new long[] {s.exposure, 100})));
        photo.add(new Entry(0x920A, RATIONAL, 1, rational(new long[] {Math.round(mm * 100), 100})));
        photo.add(new Entry(0xA002, LONG, 1, ByteBuffer.allocate(4).putInt(width).array()));
        photo.add(new Entry(0xA003, LONG, 1, ByteBuffer.allocate(4).putInt(height).array()));
        photo.add(new Entry(0xA405, SHORT, 1, ByteBuffer.allocate(2).putShort((short) Math.min(65535, Math.round(mm))).array()));
        // 0th IFDの大きさは、Exif IFDへの位置の値に関係なく決まります。
        int rootLength = ifd(withPointer(root, 0), 8).length;
        byte[] first = ifd(withPointer(root, 8 + rootLength), 8);
        byte[] second = ifd(photo, 8 + rootLength);
        ByteBuffer out = ByteBuffer.allocate(8 + first.length + second.length);
        out.put((byte) 'M').put((byte) 'M').putShort((short) 42).putInt(8).put(first).put(second);
        return out.array();
    }
    private static List<Entry> withPointer(List<Entry> root, int offset) {
        List<Entry> entries = new ArrayList<Entry>(root);
        entries.add(new Entry(0x8769, LONG, 1, ByteBuffer.allocate(4).putInt(offset).array()));
        return entries;
    }
    /** シャッタースピードの表示(「1/60」「2」)を分数にします。 */
    static long[] shutterTime(String label) {
        int slash = label.indexOf('/');
        return slash < 0 ? new long[] {Long.parseLong(label), 1} : new long[] {Long.parseLong(label.substring(0, slash)), Long.parseLong(label.substring(slash + 1))};
    }
    private static byte[] rational(long[] value) { return ByteBuffer.allocate(8).putInt((int) value[0]).putInt((int) value[1]).array(); }
    /** 1つのIFD(項目の一覧と、4バイトに収まらない値)を作ります。startはTIFFの先頭からのIFDの位置です。 */
    private static byte[] ifd(List<Entry> entries, int start) {
        entries = new ArrayList<Entry>(entries);
        entries.sort((a, b) -> Integer.compare(a.tag, b.tag));
        int directory = 2 + entries.size() * 12 + 4, data = 0;
        for (Entry entry : entries) if (entry.value.length > 4) data += (entry.value.length + 1) & ~1;
        ByteBuffer out = ByteBuffer.allocate(directory + data);
        int next = start + directory;
        ByteBuffer extra = ByteBuffer.allocate(data);
        out.putShort((short) entries.size());
        for (Entry entry : entries) {
            out.putShort((short) entry.tag).putShort((short) entry.type).putInt(entry.count);
            if (entry.value.length <= 4) {
                byte[] inline = new byte[4]; System.arraycopy(entry.value, 0, inline, 0, entry.value.length); out.put(inline);
            } else {
                out.putInt(next); extra.put(entry.value); if ((entry.value.length & 1) != 0) extra.put((byte) 0);
                next += (entry.value.length + 1) & ~1;
            }
        }
        out.putInt(0);
        out.put(extra.array());
        return out.array();
    }
}
