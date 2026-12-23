package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.List;
import jp.yellowmqo.clientfeatures.chat.ChatClient;
import jp.yellowmqo.clientfeatures.chat.ChatLayout;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.MathHelper;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/**
 * 実際のチャット画面を開いたまま、ログと入力欄の移動量を上下のドラッグで変える画面です。
 * 標準のチャット画面を継承するため、ログの全行表示や他のMODの入力欄も普段のチャットと同じ見た目になります。
 * 文字の入力・送信・リンクのクリックは受け付けません。値は「決定」で親の設定画面の下書きへ渡し、保存は親と同じく行います。
 */
public final class ChatShiftScreen extends GuiChat {
    static final int LOG = 0, INPUT = 1, NONE = -1;
    static final int ACCEPT = 7400, CANCEL = 7401;
    /** ログが少なくても位置が分かるよう、見本で補う行数です。 */
    static final int SAMPLE_LINES = 5;
    private static final String[] NAMES = {"ログ", "入力欄"};
    private static final String[] SAMPLES = {"<Player> チャットの見本です", "<Player> この行は自分の画面だけに出ます", "<Player> 上下にドラッグして動かします"};
    static final String[] HINTS = {"上下にドラッグ・矢印キーで1 px・Shift+矢印で10 px", "Tabでログと入力欄を切り替え"};
    /** 操作の枠の大きさです。1行目に移動量、続けて説明、その下にボタンを並べます。 */
    static final int PANEL_HEIGHT = 66, PANEL_WIDTH = 280;
    private final ChatLayoutScreen parent;
    /** ログ・入力欄の移動量です。画面に収まらない値も、動かすまではそのまま保ちます。 */
    private final int[] offsets;
    private int selected = LOG, dragging = NONE, startMouseY, startOffset;
    private int panelTop = 4;
    private GuiButton accept, cancel;

    ChatShiftScreen(ChatLayoutScreen parent) {
        this.parent = parent;
        offsets = new int[] {parent.logOffset(), parent.inputOffset()};
    }

    public GuiScreen settingsParent() { return parent; }
    int offset(int target) { return offsets[target]; }
    int selected() { return selected; }

    @Override public void initGui() {
        super.initGui();
        // 文字は受け付けないため、カーソルを出さず、日本語入力も始めません。
        inputField.setCanLoseFocus(true);
        inputField.setFocused(false);
        dragging = NONE;
        ChatLayout.preview(offsets[LOG], offsets[INPUT]);
        placeControls();
    }

    @SuppressWarnings("unchecked") void placeControls() {
        buttonList.clear();
        buttonList.add(accept = new GuiButtonExt(ACCEPT, 0, 0, 0, 20, "決定"));
        buttonList.add(cancel = new GuiButtonExt(CANCEL, 0, 0, 0, 20, "キャンセル"));
        placePanel();
    }

    private int panelWidth() { return Math.min(PANEL_WIDTH, width - 8); }
    private int panelLeft() { return (width - panelWidth()) / 2; }

    /** 操作の枠を、入力欄とログにできるだけ重ならない高さへ置きます。ドラッグ中は動かしません。 */
    private void placePanel() {
        if (dragging == NONE) {
            int best = Integer.MAX_VALUE;
            for (int top : new int[] {4, (height - PANEL_HEIGHT) / 2, height - PANEL_HEIGHT - 4}) {
                // 入力欄は細く、隠れるとつかめないため、ログより優先して避けます。
                int covered = overlap(top, bounds(INPUT)) * 1000 + overlap(top, bounds(LOG));
                if (covered < best) { best = covered; panelTop = top; }
            }
        }
        int half = (panelWidth() - 16) / 2;
        accept.xPosition = panelLeft() + 6; cancel.xPosition = panelLeft() + panelWidth() - 6 - half;
        accept.width = cancel.width = half;
        accept.yPosition = cancel.yPosition = panelTop + PANEL_HEIGHT - 25;
    }
    private static int overlap(int top, int[] bounds) { return Math.max(0, Math.min(top + PANEL_HEIGHT, bounds[3]) - Math.max(top, bounds[1])); }

    /** 画面の中で実際に動く上限です。 */
    int limit(int target) {
        return Math.min(ChatLayout.MAX_OFFSET, Math.max(0, target == LOG ? ChatClient.chatY(height) - 12 : height - 16));
    }
    /** 画面に見えている移動量です。 */
    int shown(int target) { return Math.min(offsets[target], limit(target)); }

    void move(int target, int offset) {
        offsets[target] = Math.max(0, Math.min(limit(target), offset));
        ChatLayout.preview(offsets[LOG], offsets[INPUT]);
    }

    private GuiNewChat log() { return mc == null || mc.ingameGUI == null ? null : mc.ingameGUI.getChatGUI(); }
    private float scale() { return log() == null ? 1 : log().func_146244_h(); }
    /** 描かれているログの行数です。読めなければ0とし、見本だけを重ねます。 */
    private int lines() {
        if (log() == null) return 0;
        try {
            List<?> lines = ReflectionHelper.getPrivateValue(GuiNewChat.class, log(), "field_146253_i");
            return Math.min(lines.size(), log().func_146232_i());
        } catch (RuntimeException exception) { return 0; }
    }

    /** つかめる範囲(左・上・右・下)です。ログは描かれている行と見本の行、入力欄は横長の帯です。 */
    int[] bounds(int target) {
        if (target == INPUT) return new int[] {2, height - 14 - shown(INPUT), width - 2, height - 2 - shown(INPUT)};
        // 標準のログは、イベントの位置から右へ2・下へ20ずらした所を下端とし、9 pxの行を上へ積みます。
        int left = ChatClient.chatX() + 2, bottom = ChatClient.chatY(height) + 20 - shown(LOG);
        int logWidth = log() == null ? 320 : log().func_146228_f();
        int right = left + (int) Math.ceil(logWidth + 4 * scale());
        int top = bottom - (int) Math.ceil(Math.max(SAMPLE_LINES, lines()) * 9 * scale());
        return new int[] {left, Math.max(0, top), Math.min(width, right), bottom};
    }

    /** カーソルの下にある物です。重なる所では、細い入力欄を優先します。 */
    int at(int x, int y) {
        if (x >= panelLeft() && x < panelLeft() + panelWidth() && y >= panelTop && y < panelTop + PANEL_HEIGHT) return NONE;
        for (int target : new int[] {INPUT, LOG}) {
            int[] bounds = bounds(target);
            if (x >= bounds[0] && x < bounds[2] && y >= bounds[1] && y < bounds[3]) return target;
        }
        return NONE;
    }

    @Override public void updateScreen() {
        super.updateScreen();
        // 日本語入力のMODなどが欄へ直接入れた文字も残しません。
        if (!inputField.getText().isEmpty()) inputField.setText("");
    }

    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        placePanel();
        drawSamples();
        int hovered = dragging != NONE ? dragging : at(mouseX, mouseY);
        for (int target : new int[] {LOG, INPUT}) outline(bounds(target), target == selected ? 0xFFFFC857 : target == hovered ? 0xFFFFFFFF : 0xFF909090);
        drawRect(panelLeft(), panelTop, panelLeft() + panelWidth(), panelTop + PANEL_HEIGHT, 0xD0101010);
        super.drawScreen(mouseX, mouseY, ticks);
        for (int target : new int[] {LOG, INPUT})
            drawCenteredString(fontRendererObj, NAMES[target] + ": " + shown(target) + " px", panelLeft() + panelWidth() * (target * 2 + 1) / 4, panelTop + 6,
                target == selected ? 0xFFC857 : 0xE0E0E0);
        for (int i = 0; i < HINTS.length; i++) drawCenteredString(fontRendererObj, HINTS[i], width / 2, panelTop + 18 + i * 10, 0xA0A0A0);
    }

    /** 実際のログの上に続けて、足りない行だけ見本を描きます。チャットの履歴には何も加えません。 */
    private void drawSamples() {
        int first = lines();
        if (first >= SAMPLE_LINES) return;
        float scale = scale();
        int alpha = (int) (255 * (mc.gameSettings.chatOpacity * 0.9F + 0.1F));
        int right = MathHelper.ceiling_float_int((log() == null ? 320 : log().func_146228_f()) / scale) + 4;
        GL11.glPushMatrix();
        GL11.glTranslatef(ChatClient.chatX() + 2, ChatClient.chatY(height) + 20 - shown(LOG), 0);
        GL11.glScalef(scale, scale, 1);
        for (int line = first; line < SAMPLE_LINES; line++) {
            drawRect(0, -line * 9 - 9, right, -line * 9, alpha / 2 << 24);
            GL11.glEnable(GL11.GL_BLEND);
            fontRendererObj.drawStringWithShadow(SAMPLES[line % SAMPLES.length], 0, -line * 9 - 8, 0xFFFFFF | alpha << 24);
        }
        GL11.glPopMatrix();
        GL11.glColor4f(1, 1, 1, 1);
    }

    /** 範囲のすぐ外に1 pxの枠を描きます。画面の端では内側に寄せ、枠が欠けないようにします。 */
    private void outline(int[] bounds, int color) {
        int left = Math.max(0, bounds[0] - 1), top = Math.max(0, bounds[1] - 1), right = Math.min(width, bounds[2] + 1), bottom = Math.min(height, bounds[3] + 1);
        drawRect(left, top, right, top + 1, color);
        drawRect(left, bottom - 1, right, bottom, color);
        drawRect(left, top + 1, left + 1, bottom - 1, color);
        drawRect(right - 1, top + 1, right, bottom - 1, color);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        // 標準の処理はチャットのリンクを開くため呼ばず、この画面のボタンとドラッグだけを扱います。
        if (button != 0) return;
        for (GuiButton control : new GuiButton[] {accept, cancel}) if (control.mousePressed(mc, x, y)) {
            control.func_146113_a(mc.getSoundHandler());
            actionPerformed(control);
            return;
        }
        int target = at(x, y);
        if (target == NONE) return;
        selected = dragging = target;
        startMouseY = y; startOffset = shown(target);
    }

    @Override protected void mouseClickMove(int x, int y, int button, long time) {
        // つかんだだけでは値を変えません。画面に収まらない値を保つためです。
        if (dragging != NONE && startOffset + startMouseY - y != shown(dragging)) move(dragging, startOffset + startMouseY - y);
    }

    @Override protected void mouseMovedOrUp(int x, int y, int button) { if (button == 0) dragging = NONE; }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == ACCEPT) finish(true);
        else if (button.id == CANCEL) finish(false);
    }

    private void finish(boolean accepted) {
        if (accepted) parent.moveShift(offsets[LOG], offsets[INPUT]);
        mc.displayGuiScreen(parent);
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) finish(false);
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) finish(true);
        else if (dragging != NONE) return;
        else if (key == Keyboard.KEY_TAB) selected = selected == LOG ? INPUT : LOG;
        else if (key == Keyboard.KEY_UP) nudge(isShiftKeyDown() ? 10 : 1);
        else if (key == Keyboard.KEY_DOWN) nudge(isShiftKeyDown() ? -10 : -1);
    }

    void nudge(int distance) { move(selected, shown(selected) + distance); }

    @Override public void onGuiClosed() {
        ChatLayout.endPreview();
        super.onGuiClosed();
    }
}
