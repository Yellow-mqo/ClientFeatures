package jp.yellowmqo.clientfeatures.camera;

import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// 連写1回分の撮影をまとめます。ファイル名に共通の日時と連番を付け、すべての保存が終わったら結果を1回だけ知らせます。
// 撮影・保存の完了・停止はすべてゲームのスレッドで扱います。
final class CameraSeries {
    /** 保存先の中で、すべての連写のフォルダーをまとめるフォルダーの名前です。 */
    static final String BURST_FOLDER = "burst";
    final String base;
    /** 「連写」「インターバル撮影」など、知らせるときの呼び名です。 */
    final String label;
    private final boolean burst;
    private int reserved, taken, saved, failed, canceled, skipped;
    private boolean ended, reported;
    private long firstShot, lastShot;
    private Path firstFile, lastFile;

    CameraSeries(String prefix, Date start) { this("連写", true, prefix, start); }
    /** burstがfalseなら、実際の枚数/秒を示しません(インターバル撮影)。 */
    CameraSeries(String label, boolean burst, String prefix, Date start) {
        this.label = label; this.burst = burst;
        base = prefix + "_" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss.SSS").format(start);
    }

    /** 撮影を予約します。撮影されずに取り消したらunreserveで戻します。 */
    void reserve() { reserved++; }
    void unreserve() { if (reserved > 0) reserved--; }
    /** 撮影ごとに作るフォルダーの、保存先からの相対位置です。連写はBURST_FOLDERの中に、インターバル撮影は保存先の直下に作ります。 */
    String folder() { return burst ? BURST_FOLDER + "/" + base : base; }
    /** 1枚の撮影を始め、その写真のファイル名(拡張子なし)を返します。 */
    String claim(long now) {
        if (taken == 0) firstShot = now;
        lastShot = now;
        taken++;
        return name(base, taken);
    }
    static String name(String base, int index) { return base + "_" + String.format(Locale.ROOT, "%03d", index); }
    void saved(Path file) { saved++; if (firstFile == null) firstFile = file; lastFile = file; }
    void failed() { failed++; }
    /** 撮影を始めた後、保存の前に取りやめた写真です(シャッターブレの露光の中止など)。 */
    void canceled() { canceled++; }
    /** 保存待ちが多く、撮影の時刻を見送った回数です。 */
    void skipped() { skipped++; }
    void end() { ended = true; }

    boolean ended() { return ended; }
    int taken() { return taken; }
    int skippedCount() { return skipped; }
    int pending() { return taken - saved - failed - canceled; }
    /** 停止して、予約も保存待ちもなくなったかです。 */
    boolean finished() { return ended && reserved == 0 && pending() == 0; }
    /** 結果を知らせる時ならtrueを返し、2回目以降はfalseです。 */
    boolean report() {
        if (!finished() || reported) return false;
        reported = true;
        return true;
    }
    /** 撮影した時刻から求めた、実際の枚数/秒です。2枚未満では0です。 */
    double rate() { return taken < 2 || lastShot == firstShot ? 0 : (taken - 1) * 1e9 / (lastShot - firstShot); }
    Path directory() { return firstFile == null ? null : firstFile.toAbsolutePath().getParent(); }
    boolean success() { return failed == 0 && saved > 0; }

    String summary() {
        StringBuilder text = new StringBuilder(label).append(" ").append(saved).append("枚を保存しました");
        if (saved == 0) text = new StringBuilder(label).append("で保存した写真はありません");
        if (saved > 0) {
            // ファイルは連写ごとのフォルダーにまとめるため、フォルダー名と連番の範囲を示します。
            Path directory = directory(), parent = directory.getParent();
            boolean nested = burst && parent != null && parent.getFileName() != null && parent.getFileName().toString().equals(BURST_FOLDER);
            text.append(": フォルダー ").append(nested ? BURST_FOLDER + "/" : "").append(directory.getFileName()).append(" (").append(number(firstFile));
            if (saved > 1) text.append(" 〜 ").append(number(lastFile));
            text.append(")");
        }
        StringBuilder detail = new StringBuilder();
        if (burst && taken >= 2) detail.append(String.format(Locale.ROOT, "実測 %.1f枚/秒", rate()));
        if (skipped > 0) detail.append(detail.length() == 0 ? "" : "・").append("見送り ").append(skipped).append("枚");
        if (failed > 0) detail.append(detail.length() == 0 ? "" : "・").append("失敗 ").append(failed).append("枚");
        if (canceled > 0) detail.append(detail.length() == 0 ? "" : "・").append("中止 ").append(canceled).append("枚");
        if (detail.length() > 0) text.append("（").append(detail).append("）");
        return text.toString();
    }

    private static String number(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.'), underscore = name.lastIndexOf('_', dot < 0 ? name.length() : dot);
        return underscore < 0 ? name : name.substring(underscore + 1, dot < 0 ? name.length() : dot);
    }

    /** 撮影中の画面下部の表示です。 */
    String progress(int queued) { return progress(queued, -1); }
    /** nextが0以上なら、次の撮影までの秒数を示します(インターバル撮影)。 */
    String progress(int queued, int next) {
        StringBuilder text = new StringBuilder(label).append(ended ? "の保存中: " : "中: ").append(taken).append("枚");
        if (burst && taken >= 2) text.append(String.format(Locale.ROOT, "（実測 %.1f枚/秒）", rate()));
        if (!ended && next >= 0) text.append("・次まで ").append(next).append("秒");
        text.append("・保存待ち ").append(queued).append("枚");
        if (skipped > 0) text.append("・見送り ").append(skipped).append("枚");
        return text.toString();
    }
}
