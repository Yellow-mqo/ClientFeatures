package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

// 選択した設定方法のスライダーだけを表示し、切り替え時にも現在の画角を維持します。
final class CameraControls {
    static final int AUTOFOCUS = 135;
    private static final int EFFECT_ROWS = 8, EFFECT_STEP = 23;
    /**
     * まとまりの表題の行の高さです。各まとまりの先頭の行の上に置き、表題の文字(高さ8 px)は、
     * 直前の行の下端(先頭では表題の行の上端)から次の行の上端までの上下中央に描きます。
     */
    static final int HEADING = 14;
    // タブごとの、まとまりの表題です。
    private static final String[][] HEADINGS = {
        {"レンズ", "露出", "表示"},
        {"構図", "画像・映像の大きさ"},
        {"被写界深度", "モーションブラー", "ブルーム"},
        {"連写", "インターバル撮影", "操作速度", "追従"}
    };
    // 表示中のまとまりの表題と、その文字の上端です。
    private final List<String> headingLabels = new ArrayList<String>();
    private final List<Integer> headingTops = new ArrayList<Integer>();
    private int headingX, headingWidth;
    // Spoutへ映像を送っている間です。受け取る側の配置が崩れないよう、映像の大きさを変えられなくします。
    private BooleanSupplier videoLocked = () -> false;
    private final List<CameraButton> videoButtons = new ArrayList<CameraButton>();
    private static final String[] VIDEO_LOCKED_NOTES = {"映像: Spout出力中は変更不可", "映像: 出力中は変更不可", "映像: 固定中"};
    private static final String[] COMPOSITION_NOTES = {"Spout出力中: 映像の大きさも変わります", "映像の大きさも変わります", "映像も変化"};
    private int page, scrollLimit;
    // タブごとの、先頭に表示している行です。
    private final int[] scrollRow = new int[TABS.length];
    private final List<CameraDropdown> dropdowns = new ArrayList<CameraDropdown>();
    private final List<CameraSlider> sliders = new ArrayList<CameraSlider>();
    private final List<CameraToggle> toggles = new ArrayList<CameraToggle>();
    // インターバル撮影の停止タイマーの数値の入力欄です。表示中のタブにないときはnullです。
    private GuiTextField stopField;
    private CameraSettings stopSettings;
    private static final List<String> STOP_UNIT_OPTIONS = Arrays.asList(CameraSettings.INTERVAL_STOP_UNITS);
    private static final PlayerVisibility[] PLAYER_VISIBILITIES = PlayerVisibility.values();
    private static final List<String> PLAYER_VISIBILITY_OPTIONS = new ArrayList<String>();
    private static final FollowMode[] FOLLOW_MODES = FollowMode.values();
    private static final List<String> FOLLOW_OPTIONS = new ArrayList<String>();
    static {
        for (PlayerVisibility visibility : PLAYER_VISIBILITIES) {
            PLAYER_VISIBILITY_OPTIONS.add("プレイヤー表示: " + visibility.label);
        }
        for (FollowMode mode : FOLLOW_MODES) FOLLOW_OPTIONS.add("プレイヤー追従: " + mode.label);
    }
    private static final String[] TABS = {"レンズ・表示", "構図・保存", "撮影効果", "連写・移動", "位置・視点", "プリセット"};
    boolean positionsPage() { return page == 4; }
    boolean presetsPage() { return page == 5; }
    String title() { return "カメラ設定 > " + TABS[page]; }
    /** 映像の設定を使わない検証用です。 */
    @SuppressWarnings("rawtypes") void build(List buttons, CameraSettings settings, CameraNavigation navigation, int x, int y, int width, int bottom, Runnable rebuild) {
        build(buttons, settings, navigation, new CameraVideo(), x, y, width, bottom, rebuild);
    }
    void build(List<GuiButton> buttons, CameraSettings settings, CameraNavigation navigation, int x, int y, int width, Runnable rebuild) {
        build(buttons, settings, navigation, x, y, width, y + EFFECT_ROWS * EFFECT_STEP + 18, rebuild);
    }
    @SuppressWarnings("unchecked") void build(List buttons, CameraSettings settings, CameraNavigation navigation, CameraVideo video, int x, int y, int width, int bottom, Runnable rebuild) {
        boolean typing = stopField != null && stopField.isFocused();
        dropdowns.clear(); sliders.clear(); toggles.clear(); videoButtons.clear(); jp.yellowmqo.clientfeatures.gui.TextFocus.release(stopField); stopField = null; stopSettings = null;
        headingLabels.clear(); headingTops.clear(); headingX = x; headingWidth = width;
        for (int i = 0; i < TABS.length; i++) {
            final int tab = i;
            buttons.add(new CameraButton(300 + i, x + i % 3 * (width + 3) / 3, 26 + i / 3 * 23, (width - 6) / 3, 20, TABS[i]).tab().selected(() -> page == tab));
        }
        if (page == 0) {
            int[] rows = fittedRows(buttons, x, y, bottom, width, 0, 0, 1, 2);
            headings(rows, 0, 0, 1, 2);
            if (rows[0] >= 0) dropdown(buttons, new CameraDropdown(126, x, rows[0], width, () -> Arrays.asList("設定方法: 画角 (度)", "設定方法: レンズ (mm)"),
                () -> settings.focalLengthMode ? 1 : 0, value -> { settings.focalLengthMode = value == 1; rebuild.run(); }));
            if (rows[1] < 0) { }
            else if (settings.focalLengthMode) {
                slider(buttons, 111, x, rows[1], width, CameraSettings.minFocalLength(), CameraSettings.MAX_FOCAL_LENGTH, 0.1,
                    settings::focalLength, settings::focalLength, value -> String.format(Locale.ROOT, "レンズ: %.2f mm", value));
            } else {
                slider(buttons, 110, x, rows[1], width, CameraSettings.MIN_FOV, CameraSettings.maxFov(), 0.1,
                    () -> settings.fov, value -> settings.fov = value, value -> String.format(Locale.ROOT, "画角: %.1f度", value));
            }
            if (rows[2] >= 0) slider(buttons, 112, x, rows[2], width, -400, 400, 10,
                () -> settings.exposure, value -> settings.exposure = (int) value, value -> String.format(Locale.ROOT, "露出: %+.1f EV", value / 100));
            if (rows[3] >= 0) dropdown(buttons, new CameraDropdown(119, x, rows[3], width, () -> PLAYER_VISIBILITY_OPTIONS,
                () -> settings.playerVisibility.ordinal(), value -> settings.playerVisibility = PLAYER_VISIBILITIES[value]));
        } else if (page == 1) {
            int[] rows = fittedRows(buttons, x, y, bottom, width, 0, 0, 0, 1, 1);
            headings(rows, 0, 0, 0, 1, 1);
            if (rows[0] >= 0) dropdown(buttons, new CameraDropdown(113, x, rows[0], width, () -> {
                List<String> names = new ArrayList<String>();
                for (int aspect : CameraSettings.ASPECT_ORDER) names.add("縦横比: " + CameraSettings.landscapeLabel(aspect)); return names;
            }, () -> { for (int i = 0; i < CameraSettings.ASPECT_ORDER.length; i++) if (CameraSettings.ASPECT_ORDER[i] == settings.aspect) return i; return 0; }, value -> {
                boolean portrait = settings.portrait(); settings.aspect = CameraSettings.ASPECT_ORDER[value]; settings.flipped = portrait != CameraSettings.portraitAspect(settings.aspect);
            }));
            if (rows[1] >= 0) buttons.add(new CameraToggle(114, x, rows[1], width / 2 - 2, "縦向き", settings::portrait,
                value -> settings.flipped = value != CameraSettings.portraitAspect(settings.aspect)));
            if (rows[1] >= 0) dropdown(buttons, new CameraDropdown(115, x + width / 2 + 2, rows[1], width / 2 - 2, () -> Arrays.asList("黒帯: なし", "黒帯: 16:9", "黒帯: 9:16"),
                () -> settings.barMode, value -> settings.barMode = value));
            // 左で指定の方法を切り替え、右のプルダウンの中身をサイズと倍率で入れ替えます。値は方法ごとに覚えます。
            if (rows[3] >= 0) size(buttons, 141, 116, x, rows[3], width, "画像", CameraSettings.SIZES, () -> settings.sized, value -> settings.sized = value,
                () -> settings.sized ? settings.size : settings.scale, value -> { if (settings.sized) settings.size = value; else settings.scale = value; });
            if (rows[4] >= 0) size(buttons, 142, 143, x, rows[4], width, "映像", CameraVideo.SIZES, () -> video.sized, value -> video.sized = value,
                () -> video.sized ? video.size : video.scale, value -> { if (video.sized) video.size = value; else video.scale = value; });
            for (Object button : buttons) if (((GuiButton) button).id == 142 || ((GuiButton) button).id == 143) videoButtons.add((CameraButton) button);
            updateVideoLock();
            if (rows[2] >= 0) slider(buttons, 125, x, rows[2], width, 1, 8, 1, () -> Math.max(1, settings.grid),
                value -> settings.grid = value <= 1 ? 0 : (int) value,
                value -> value <= 1 ? "グリッド: なし" : "グリッド: " + (int) value + "分割");
        } else if (page == 2) {
            int[] tops = scrolledRows(buttons, x, y, bottom, width, 0, 0, 0, 1, 1, 2, 2, 2);
            headings(tops, 0, 0, 0, 1, 1, 2, 2, 2);
            for (int row = 0; row < EFFECT_ROWS; row++) {
                int top = tops[row];
                if (top < 0) continue;
                switch (row) {
                    case 0:
                        buttons.add(new CameraToggle(120, x, top, width / 2 - 2, "被写界深度", () -> settings.depthOfField, value -> settings.depthOfField = value));
                        buttons.add(new CameraButton(AUTOFOCUS, x + width / 2 + 2, top, width - width / 2 - 2, 20, "オートフォーカス"));
                        break;
                    case 1: slider(buttons, 121, x, top, width, CameraSettings.MIN_FOCUS_DISTANCE, CameraSettings.MAX_FOCUS_DISTANCE, 0.5,
                        () -> settings.focusDistance, value -> settings.focusDistance = value,
                        value -> String.format(Locale.ROOT, "合焦距離: %.1f blocks", value)); break;
                    case 2: slider(buttons, 122, x, top, width, 0, 100, 1, () -> settings.blurStrength, value -> settings.blurStrength = value,
                        value -> String.format(Locale.ROOT, "ぼかしの強さ: %.0f%%", value)); break;
                    case 3: buttons.add(new CameraToggle(127, x, top, width, "モーションブラー", () -> settings.shutter, value -> settings.shutter = value)); break;
                    case 4: dropdown(buttons, new CameraDropdown(128, x, top, width, () -> {
                        List<String> names = new ArrayList<String>();
                        for (String speed : CameraSettings.SHUTTER_LABELS) names.add("シャッター: " + speed + " 秒");
                        return names;
                    }, () -> settings.shutterSpeed, value -> settings.shutterSpeed = value)); break;
                    case 5: buttons.add(new CameraToggle(134, x, top, width, "ブルーム", () -> settings.bloom, value -> settings.bloom = value)); break;
                    case 6: slider(buttons, 131, x, top, width, 0, CameraSettings.MAX_BLOOM_PERCENT, 1, () -> settings.bloomRange, value -> settings.bloomRange = (int) value,
                        value -> "光の広がり: " + (int) value + "%"); break;
                    case 7: slider(buttons, 130, x, top, width, 0, CameraSettings.MAX_BLOOM_PERCENT, 1, () -> settings.bloomStrength, value -> settings.bloomStrength = (int) value,
                        value -> "光の強さ: " + (int) value + "%"); break;
                }
            }
        } else if (page == 3) {
            // 10行が収まる高さなら間隔を詰めて並べ、収まらなければ「撮影効果」と同じくスクロールします。
            int[] groups = {0, 0, 1, 1, 1, 1, 2, 2, 3, 3};
            int[] rows = fittedRows(buttons, x, y, bottom, width, groups);
            headings(rows, groups);
            // 連写とインターバル撮影は同時に使えないため、片方を有効にするともう片方を無効にします。
            if (rows[0] >= 0) buttons.add(new CameraToggle(123, x, rows[0], width, "連写", () -> settings.burst,
                value -> { settings.burst = value; if (value && settings.interval) { settings.interval = false; rebuild.run(); } }));
            if (rows[1] >= 0) slider(buttons, 124, x, rows[1], width, CameraSettings.BURST_RATE_MIN, CameraSettings.BURST_RATE_MAX, 0.1, () -> settings.burstRate, value -> settings.burstRate = value,
                value -> String.format(Locale.ROOT, "連写頻度: %.1f枚/秒", value));
            if (rows[2] >= 0) buttons.add(new CameraToggle(137, x, rows[2], width, "インターバル撮影", () -> settings.interval,
                value -> { settings.interval = value; if (value && settings.burst) { settings.burst = false; rebuild.run(); } }));
            if (rows[3] >= 0) slider(buttons, 138, x, rows[3], width, CameraSettings.INTERVAL_MIN, CameraSettings.INTERVAL_MAX, 1,
                () -> settings.intervalSeconds, value -> settings.intervalSeconds = (int) Math.round(value),
                value -> "撮影間隔: " + CameraSettings.intervalLabel((int) Math.round(value)));
            // 停止タイマーは、切り替えの下の段で、数値を入力欄に、単位を右のプルダウンで選びます。無効の間は入力欄とプルダウンを操作できません。
            if (rows[4] >= 0) buttons.add(new CameraToggle(140, x, rows[4], width, "停止タイマー", () -> settings.intervalTimer,
                value -> { settings.intervalTimer = value; rebuild.run(); }));
            if (rows[5] >= 0) {
                // 単位は短いため、プルダウンを狭くして入力欄を広く取ります。
                int unitWidth = 60;
                Minecraft mc = Minecraft.getMinecraft();
                stopField = new GuiTextField(mc == null ? null : mc.fontRenderer, x + 1, rows[5] + 1, width - unitWidth - 6, 18);
                stopField.setMaxStringLength(4);
                stopField.setText(settings.intervalStop > 0 ? "" + settings.intervalStop : "");
                stopField.setEnabled(settings.intervalTimer);
                stopField.setFocused(typing && settings.intervalTimer);
                stopSettings = settings;
                CameraDropdown unit = new CameraDropdown(139, x + width - unitWidth, rows[5], unitWidth, () -> STOP_UNIT_OPTIONS,
                    () -> settings.intervalStopUnit, value -> settings.intervalStopUnit = value);
                unit.enabled = settings.intervalTimer;
                dropdown(buttons, unit);
            }
            if (rows[6] >= 0) slider(buttons, 117, x, rows[6], width, 0.05, 20, 0.05, () -> navigation.movement, value -> navigation.movement = value,
                value -> String.format(Locale.ROOT, "移動: %.2f blocks/s", value));
            if (rows[7] >= 0) slider(buttons, 118, x, rows[7], width, 0.05, 2, 0.05, () -> navigation.look, value -> navigation.look = value,
                value -> String.format(Locale.ROOT, "視点速度: %.2f倍", value));
            // 視点追従は、目の周りを回り込む追従モードのときだけ操作できます。
            if (rows[8] >= 0) dropdown(buttons, new CameraDropdown(129, x, rows[8], width, () -> FOLLOW_OPTIONS,
                () -> navigation.followMode.ordinal(), value -> { navigation.followMode = FOLLOW_MODES[value]; rebuild.run(); }));
            if (rows[9] >= 0) {
                CameraToggle view = new CameraToggle(136, x, rows[9], width, "視点追従", () -> navigation.followView, value -> navigation.followView = value);
                view.enabled = navigation.followMode.followsEye();
                buttons.add(view);
            }
        }
        for (Object button : buttons) if (button instanceof CameraToggle) toggles.add((CameraToggle) button);
    }
    /** 大きさの指定の1段です。左に「サイズ」と「倍率」の切り替え、右に値のプルダウンを置きます。 */
    private void size(List<Object> buttons, int toggle, int list, int x, int y, int width, String label, int[] sizes,
        BooleanSupplier sized, Consumer<Boolean> changeMode, IntSupplier read, IntConsumer write) {
        buttons.add(new CameraToggle(toggle, x, y, width / 2 - 2, label, sized, changeMode).choices("サイズ", "倍率"));
        dropdown(buttons, new CameraDropdown(list, x + width / 2 + 2, y, width - width / 2 - 2, () -> {
            List<String> names = new ArrayList<String>();
            for (int value : sized.getAsBoolean() ? sizes : CameraSettings.SCALES) names.add(sized.getAsBoolean() ? CameraSettings.sizeLabel(value) : value + "%");
            return names;
        }, () -> {
            int[] values = sized.getAsBoolean() ? sizes : CameraSettings.SCALES;
            for (int i = 0; i < values.length; i++) if (values[i] == read.getAsInt()) return i;
            return 0;
        }, index -> write.accept((sized.getAsBoolean() ? sizes : CameraSettings.SCALES)[index])));
    }
    /**
     * 行の位置を求め、収まらない行は-1にします。収まらないときは右上に▲▼を置き、先頭の行をずらせるようにします。
     * groupsは行ごとのまとまりの番号で、まとまりの間を少し空けます。
     */
    @SuppressWarnings("unchecked") private int[] scrolledRows(List buttons, int x, int y, int bottom, int width, int... groups) {
        int count = groups.length;
        int[] offsets = new int[count];
        for (int i = 0; i < count; i++) offsets[i] = i * EFFECT_STEP + groups[i] * HEADING;
        // 先頭に見えている行の上には、そのまとまりの表題を置く行を空けます(途中の行からでも表題を出します)。
        int available = bottom - y - HEADING;
        scrollLimit = count - 1;
        while (scrollLimit > 0 && offsets[count - 1] - offsets[scrollLimit - 1] + 20 <= available) scrollLimit--;
        int first = scrollRow[page] = Math.min(scrollRow[page], scrollLimit);
        if (scrollLimit > 0) {
            CameraButton up = new CameraButton(132, x + width - 38, y - 20, 18, 18, "▲");
            CameraButton down = new CameraButton(133, x + width - 18, y - 20, 18, 18, "▼");
            up.enabled = first > 0;
            down.enabled = first < scrollLimit;
            buttons.add(up); buttons.add(down);
        }
        int[] tops = new int[count];
        for (int i = 0; i < count; i++) {
            int top = y + HEADING + offsets[i] - offsets[first];
            tops[i] = i < first || top + 20 > bottom ? -1 : top;
        }
        return tops;
    }
    /** 表題を含めて収まる高さなら間隔を詰めて並べ、収まらなければ「撮影効果」と同じくスクロールします。 */
    private int[] fittedRows(List buttons, int x, int y, int bottom, int width, int... groups) {
        return bottom - y >= groups.length * 20 + (groups[groups.length - 1] + 1) * HEADING ? groupedRows(y, bottom, groups.length, groups)
            : scrolledRows(buttons, x, y, bottom, width, groups);
    }
    /** 各まとまりの先頭の行の上に表題の行を置いて並べます。余った高さは行の間(最大4 px)に配ります。 */
    static int[] groupedRows(int top, int bottom, int count, int... groups) {
        int space = bottom - top - count * 20 - (groups[count - 1] + 1) * HEADING;
        int within = Math.min(4, Math.max(0, space / (count - 1)));
        int[] rows = new int[count];
        for (int i = 0; i < count; i++) rows[i] = top + (groups[i] + 1) * HEADING + i * (20 + within);
        return rows;
    }
    /**
     * まとまりの表題の位置を記録します。表示中の最初の行のまとまりと、先頭の行が見えている各まとまりに付けます。
     * 表題の文字は、そのまとまりで最初に見えている行と、その上に見えている行(なければ表題の行の上端)の間の上下中央に描きます。
     */
    private void headings(int[] rows, int... groups) {
        int shown = -1;
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] < 0 || groups[i] == shown) continue;
            shown = groups[i];
            int above = i > 0 && rows[i - 1] >= 0 ? rows[i - 1] + 20 : rows[i] - HEADING;
            heading(HEADINGS[page][groups[i]], above, rows[i]);
        }
    }
    /** 表題を足します。文字は、上の部品の下端(above)から下の部品の上端(below)までの上下中央に置きます。 */
    void heading(String label, int above, int below) { headingLabels.add(label); headingTops.add((above + below) / 2 - 4); }
    void videoLocked(BooleanSupplier locked) { videoLocked = locked; }
    /** 映像の大きさの操作の可否を、今の出力の状態に合わせます。キーでの切り替えやエラーでの停止も、次の描画で反映します。 */
    void updateVideoLock() {
        boolean locked = videoLocked.getAsBoolean();
        for (CameraButton button : videoButtons) {
            button.enabled = !locked;
            if (locked && button instanceof CameraDropdown && ((CameraDropdown) button).expanded()) ((CameraDropdown) button).toggle();
        }
    }
    /** 表題の右に出す案内の候補です。長い順に並べ、収まるものを使います。なければ空です。 */
    String[] headingNotes(int index) {
        if (page != 1 || !videoLocked.getAsBoolean()) return new String[0];
        return headingLabels.get(index).equals(HEADINGS[1][0]) ? COMPOSITION_NOTES : VIDEO_LOCKED_NOTES;
    }
    /** 表題を左寄せで描き、案内があれば右端に揃えて描きます。 */
    void drawHeadings() {
        updateVideoLock();
        Minecraft mc = Minecraft.getMinecraft();
        for (int i = 0; i < headingLabels.size(); i++) for (String note : headingNotes(i)) {
            int noteWidth = mc.fontRenderer.getStringWidth(note);
            if (mc.fontRenderer.getStringWidth(headingLabels.get(i)) + 8 + noteWidth > headingWidth) continue;
            mc.fontRenderer.drawString(note, headingX + headingWidth - noteWidth, headingTops.get(i), CameraStyle.ACCENT_TEXT);
            break;
        }
        for (int i = 0; i < headingLabels.size(); i++) mc.fontRenderer.drawString(headingLabels.get(i), headingX, headingTops.get(i), CameraStyle.TEXT_MUTED);
    }
    List<String> headingLabels() { return headingLabels; }
    List<Integer> headingTops() { return headingTops; }
    @SuppressWarnings("unchecked") private void dropdown(List buttons, CameraDropdown dropdown) { dropdowns.add(dropdown); buttons.add(dropdown); }
    @SuppressWarnings("unchecked") private void slider(List buttons, int id, int x, int y, int width, double min, double max, double step,
        DoubleSupplier read, DoubleConsumer write, DoubleFunction<String> label) {
        CameraSlider slider = new CameraSlider(id, x + 22, y, width - 44, min, max, step, read, write, label);
        sliders.add(slider); buttons.add(new CameraButton(id + 1000, x, y, 18, 20, "-")); buttons.add(slider);
        buttons.add(new CameraButton(id + 2000, x + width - 18, y, 18, 20, "+"));
    }
    /** ▲▼で、表示中のタブの先頭の行をずらします。 */
    boolean scrollEffects(int id) {
        if (id != 132 && id != 133) return false;
        scrollRow[page] = Math.max(0, Math.min(scrollLimit, scrollRow[page] + (id == 132 ? -1 : 1)));
        return true;
    }
    boolean action(GuiButton button) {
        if (button.id >= 300 && button.id < 300 + TABS.length) { page = button.id - 300; return false; }
        if (button instanceof CameraDropdown) { ((CameraDropdown) button).toggle(); return true; }
        if (button instanceof CameraToggle) return true;
        for (CameraSlider slider : sliders) {
            if (button.id == slider.id + 1000 || button.id == slider.id + 2000) {
                slider.adjustButton(button.id < 2000 ? -1 : 1); return true;
            }
            if (button == slider) return true;
        }
        return false;
    }
    boolean clickPopup(int x, int y) { for (CameraDropdown dropdown : new ArrayList<CameraDropdown>(dropdowns)) if (dropdown.clickPopup(x, y)) return true; return false; }
    boolean wheel(int x, int y, int direction) {
        for (CameraDropdown dropdown : new ArrayList<CameraDropdown>(dropdowns)) if (dropdown.expanded()) {
            dropdown.wheel(x, y, direction); return true;
        }
        for (CameraDropdown dropdown : new ArrayList<CameraDropdown>(dropdowns)) if (dropdown.wheel(x, y, direction)) return true;
        for (CameraToggle toggle : toggles) if (toggle.wheel(x, y, direction)) return true;
        for (CameraSlider slider : sliders) if (x >= slider.xPosition - 22 && x < slider.xPosition + slider.width + 22
            && y >= slider.yPosition && y < slider.yPosition + 20) { slider.adjust(direction); return true; }
        return false;
    }
    /** 停止タイマーの入力欄がキー入力を受け取っているかです。 */
    boolean typing() { return stopField != null && stopField.isFocused(); }
    /**
     * 入力欄へキーを渡します。受け取ったらtrueを返します。数字と編集のキーだけを受け付け、Enter・Escで入力を終えます。
     */
    boolean keyTyped(char character, int key) {
        if (!typing()) return false;
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_ESCAPE) { stopField.setFocused(false); return true; }
        boolean edit = key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE || key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT
            || key == Keyboard.KEY_HOME || key == Keyboard.KEY_END;
        if (Character.isDigit(character) || edit) {
            stopField.textboxKeyTyped(character, key);
            stopSettings.intervalStop = parseStop(stopField.getText());
        }
        return true;
    }
    static int parseStop(String text) {
        try { return Math.max(0, Math.min(CameraSettings.INTERVAL_STOP_MAX, Integer.parseInt(text.trim()))); }
        catch (NumberFormatException exception) { return 0; }
    }
    /** 入力欄の内側を押すと入力を始め、外側を押すと入力を終えます。文字の描画ができるときは、押した位置へカーソルを移します。 */
    void mouseClicked(int x, int y, int button) {
        if (stopField == null) return;
        boolean inside = x >= stopField.xPosition && x < stopField.xPosition + stopField.width
            && y >= stopField.yPosition && y < stopField.yPosition + stopField.height;
        if (!stopSettings.intervalTimer) { stopField.setFocused(false); return; }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.fontRenderer != null) stopField.mouseClicked(x, y, button);
        stopField.setFocused(inside);
    }
    void updateCursor() { if (stopField != null) stopField.updateCursorCounter(); }
    /** 入力欄を描きます。タイマーが有効で値が1未満(空欄・0)なら、枠と文字を赤くし、空欄で入力中でなければ入力の条件を示します。 */
    void drawFields() {
        if (stopField == null) return;
        boolean invalid = stopSettings.intervalStopInvalid();
        CameraStyle.field(stopField, invalid);
        if (invalid && stopField.getText().isEmpty() && !stopField.isFocused()) {
            Minecraft mc = Minecraft.getMinecraft();
            mc.fontRenderer.drawString("1以上を入力してください", stopField.xPosition + 4, stopField.yPosition + (stopField.height - 8) / 2, CameraStyle.ON_PHOTO_ERROR);
        }
    }
    void drawPopups(int x, int y, int height) { for (CameraDropdown dropdown : dropdowns) dropdown.popup(x, y, height); }
    boolean hasSliders() { return !sliders.isEmpty(); }
}

