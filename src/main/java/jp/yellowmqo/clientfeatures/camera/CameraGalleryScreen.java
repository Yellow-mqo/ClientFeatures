package jp.yellowmqo.clientfeatures.camera;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import jp.yellowmqo.clientfeatures.camera.CameraGalleryIcons.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

// Cameraで撮った写真をゲーム内で見るギャラリーです。タイトル画面とEscメニューのアイコンから開きます。
// - 一覧: 保存先の写真と、連写・インターバル撮影のまとまりを新しい順に、縦横比のまま隙間なく並べます(CameraGalleryLayout)。
//   まとまりを開くと中の写真を撮影順に並べます。Ctrl + ホイールで写真の大きさを変えます。
// - 拡大表示: 1枚を大きく表示し、前後の写真を左右の端に少しだけ見せます。ホイールで拡大・縮小し、ドラッグで動かします(CameraGalleryZoom)。
//   右上の情報アイコンで、基本情報と埋め込みの撮影設定を出します(初めは非表示)。
// - コピー: 右クリックメニューから、写真をファイルとしてクリップボードへ入れます(CameraFileClipboard)。
// 背景は、ワールドの中では設定画面と同じ標準の背景(drawDefaultBackground)です。Angelicaのメニューぼかしもこの描画に合わせて効きます。
// 画像は別のスレッドで縮めて読み込み、メモリー上だけに保持します(CameraGalleryLoader)。
public final class CameraGalleryScreen extends GuiScreen {
    private static final int CLOSE = 1, INFO = 2, PREVIOUS = 3, NEXT = 4;
    /** GAPは写真の間、TOPは見出しの下端です。 */
    private static final int MARGIN = 8, TOP = 26, GAP = 2, SCROLLBAR = 3, HEADER_BUTTON = 18, INFO_GAP = 6;
    private static final int NAVIGATION_WIDTH = 18, NAVIGATION_HEIGHT = 44, NAVIGATION_INSET = 4;
    private static final int MENU_HEIGHT = 18;
    private static final int UPLOADS_PER_FRAME = 4;
    /** 一覧の画像を保持する画素数の上限です(1画素4バイト、約128 MB)。 */
    private static final long THUMBNAIL_PIXELS = 32L << 20;
    /** 拡大したときに読み直す画像の一辺の上限と、その段階です。 */
    private static final int DETAIL_SIZE = 4096, DETAIL_LEVEL = 1 << 20;
    private static final int BACKGROUND = 0xFF0F0F0F, WORLD_SHADE = 0x60000000, EMPTY = 0x60000000, NEIGHBOR = 0xFF808080, SERIES_SHADE = 0xFFA0A0A0;
    /** 前後の写真を、表示中の写真の枠に収まる大きさから縮める割合です。 */
    private static final double NEIGHBOR_SCALE = 0.85;
    private static final int MIN_ROW = 32, DEFAULT_ROW = 84;
    private static final double ROW_STEP = 1.15;
    private static final long NOTICE_MILLIS = 3000;

    /** 一覧の段の高さの目安です。ゲームを終えるまで覚えておきます。 */
    private static double rowHeight = DEFAULT_ROW;

    private final GuiScreen parent;
    private final Path root;
    private final List<CameraGalleryItems.Item> items;
    private final String scanError;
    /** 開いたときに表示する写真かまとまりのフォルダーです。表示したらnullにします。 */
    private Path initial;
    /** 撮影の通知から開いたならtrueです。Escで、一覧を経ずに元の画面(チャット)へ戻ります。 */
    private final boolean linked;
    /** 開いたときにチャットへ入力していた文です。戻ったときに入れ直します。 */
    private final String draft;
    private CameraGalleryLoader loader;
    private final CameraGalleryIcons iconImages = new CameraGalleryIcons();
    private final Map<Path, Slot> thumbnails = new LinkedHashMap<Path, Slot>(64, 0.75f, true);
    /** 拡大表示中の写真とその前後です。 */
    private final Map<Path, Slot> fulls = new HashMap<Path, Slot>();

    /** 開いているまとまりです。nullなら保存先の一覧です。 */
    private CameraGalleryItems.Item group;
    private int scroll, outerScroll;
    private double outerRowHeight;
    private CameraGalleryLayout layout;
    private int layoutWidth, layoutTarget;
    /** 拡大表示中の写真の番号(photos()の位置)です。-1なら一覧です。 */
    private int viewing = -1;
    private final CameraGalleryZoom zoom = new CameraGalleryZoom();
    private boolean showInfo, dragging, menuOpen;
    private int dragX, dragY, menuX, menuY;
    private String notice = "";
    private long noticeUntil;
    private int textureLimit;

    /** 1枚分の画像と、読み込みの状態です。requestedとloadedは頼んだ大きさと読み込み済みの大きさの段階です(0ならまだ)。 */
    private static final class Slot {
        CameraGalleryPicture picture;
        CameraPngInfo info;
        int sourceWidth, sourceHeight, requested, loaded;
        String error;
        void release() { if (picture != null) picture.delete(); picture = null; }
    }

    /**
     * 枠のないアイコンだけのボタンです。前後へ送るボタンには半透明の背景を敷きます。
     * 前後へ送るボタンは押せる範囲を上下いっぱいに広げ、見える形はその中央にshapeWidth x shapeHeightで描きます。
     */
    private final class IconButton extends GuiButton {
        private final Icon icon;
        private final int iconSize, background, shapeWidth, shapeHeight;
        IconButton(int id, int x, int y, int width, int height, Icon icon, int iconSize, int background, int shapeWidth, int shapeHeight) {
            super(id, x, y, width, height, "");
            this.icon = icon; this.iconSize = iconSize; this.background = background;
            this.shapeWidth = shapeWidth; this.shapeHeight = shapeHeight;
        }
        @Override public void drawButton(Minecraft mc, int x, int y) {
            if (!visible) return;
            boolean hover = !menuOpen && contains(this, x, y);
            int left = xPosition + (width - shapeWidth) / 2, top = yPosition + (height - shapeHeight) / 2;
            if (background != 0) drawRect(left, top, left + shapeWidth, top + shapeHeight, background);
            if (hover) drawRect(left, top, left + shapeWidth, top + shapeHeight, 0x38FFFFFF);
            int color = id == INFO && showInfo ? CameraStyle.ACCENT_ON_PHOTO : hover ? CameraStyle.ON_PHOTO_BRIGHT : CameraStyle.ON_PHOTO;
            iconImages.draw(icon, xPosition + (width - iconSize) / 2, yPosition + (height - iconSize) / 2, iconSize, scaleFactor(), color);
        }
    }

    private static boolean contains(GuiButton button, int x, int y) {
        return button.visible && x >= button.xPosition && y >= button.yPosition
            && x < button.xPosition + button.width && y < button.yPosition + button.height;
    }

    public CameraGalleryScreen(GuiScreen parent, Path root) { this(parent, root, null, false); }

    private CameraGalleryScreen(GuiScreen parent, Path root, Path initial, boolean linked) {
        this.parent = parent;
        this.initial = initial;
        this.linked = linked;
        GuiTextField input = linked ? chatInput(parent) : null;
        draft = input == null ? "" : input.getText();
        this.root = root;
        List<CameraGalleryItems.Item> found = Collections.emptyList();
        String error = null;
        if (root == null) error = "保存先の設定が正しくありません";
        else try { found = CameraGalleryItems.scan(root); }
        catch (java.io.IOException | RuntimeException exception) { error = "保存先を読み込めません"; }
        items = found;
        scanError = error;
    }

    /** 撮影の通知から開きます。initialの写真を拡大表示するか、initialのフォルダーのまとまりを開いた状態で始めます。見つからなければ一覧を表示します。 */
    CameraGalleryScreen(GuiScreen parent, Path root, Path initial) {
        this(parent, root, initial, true);
    }

    /** チャット画面の入力欄です。チャット画面でないか、読めなければnullです。 */
    private static GuiTextField chatInput(GuiScreen screen) {
        if (!(screen instanceof GuiChat)) return null;
        try { return ReflectionHelper.getPrivateValue(GuiChat.class, (GuiChat) screen, "inputField", "field_146415_a"); }
        catch (RuntimeException exception) { return null; }
    }

    /** 元の画面へ戻ります。チャットの入力欄は開き直すと空になるため、入力していた文を入れ直します。 */
    private void leave() {
        mc.displayGuiScreen(parent);
        if (draft.isEmpty() || mc.currentScreen != parent) return;
        GuiTextField input = chatInput(parent);
        if (input != null) input.setText(draft);
    }
    private void showInitial() {
        Path target = initial;
        initial = null;
        for (int i = 0; i < items.size(); i++) {
            CameraGalleryItems.Item item = items.get(i);
            if (!target.equals(item.group() ? item.folder : item.cover().path)) continue;
            // 閉じたときに一覧のその位置へ戻れるよう、先に見える位置までスクロールします。
            reveal(i);
            if (item.group()) openGroup(item);
            else view(photos().indexOf(item.cover()));
            return;
        }
    }

    /** 保存済みの保存先を開きます。保存先の設定が正しくなければnullを返します。 */
    public static Path directory(java.io.File gameDirectory) {
        try { return CameraSettings.directory(gameDirectory.toPath(), CameraConfig.storage()); }
        catch (IllegalArgumentException exception) { return null; }
    }

    @Override public boolean doesGuiPauseGame() { return true; }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        if (Keyboard.isCreated()) Keyboard.enableRepeatEvents(true);
        if (loader == null) loader = new CameraGalleryLoader(2);
        if (textureLimit == 0) textureLimit = Math.max(1024, GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE));
        menuOpen = dragging = false;
        if (initial != null) { showInitial(); if (viewing >= 0 || group != null) return; }
        buttonList.clear();
        int right = width - MARGIN, y = (TOP - HEADER_BUTTON) / 2;
        buttonList.add(new IconButton(CLOSE, right - HEADER_BUTTON, y, HEADER_BUTTON, HEADER_BUTTON, Icon.CLOSE, 12, 0, HEADER_BUTTON, HEADER_BUTTON));
        if (viewing < 0) return;
        buttonList.add(new IconButton(INFO, right - HEADER_BUTTON * 2 - 4, y, HEADER_BUTTON, HEADER_BUTTON, Icon.INFO, 14, 0, HEADER_BUTTON, HEADER_BUTTON));
        int span = NAVIGATION_WIDTH + NAVIGATION_INSET * 2;
        IconButton previous = new IconButton(PREVIOUS, 0, TOP, span, viewerHeight(), Icon.PREVIOUS, 14, 0x80000000, NAVIGATION_WIDTH, NAVIGATION_HEIGHT);
        IconButton next = new IconButton(NEXT, viewerWidth() - span, TOP, span, viewerHeight(), Icon.NEXT, 14, 0x80000000, NAVIGATION_WIDTH, NAVIGATION_HEIGHT);
        previous.visible = viewing > 0;
        next.visible = viewing < photos().size() - 1;
        buttonList.add(previous);
        buttonList.add(next);
    }

    // 一覧の並び -------------------------------------------------------------

    private int count() { return group == null ? items.size() : group.photos.size(); }
    private CameraGalleryItems.Photo cover(int index) { return group == null ? items.get(index).cover() : group.photos.get(index); }
    /** 拡大表示で前後に送る写真です。まとまりの外では、まとまりを除いた1枚ずつの写真を送ります。 */
    private List<CameraGalleryItems.Photo> photos() {
        if (group != null) return group.photos;
        List<CameraGalleryItems.Photo> result = new ArrayList<CameraGalleryItems.Photo>();
        for (CameraGalleryItems.Item item : items) if (!item.group()) result.add(item.cover());
        return result;
    }

    private int gridHeight() { return height - TOP; }
    private CameraGalleryLayout layout() {
        int gridWidth = Math.max(1, width - MARGIN * 2), target = (int) Math.round(rowHeight);
        if (layout == null || layoutWidth != gridWidth || layoutTarget != target) {
            List<CameraGalleryItems.Photo> covers = new ArrayList<CameraGalleryItems.Photo>();
            for (int i = 0; i < count(); i++) covers.add(cover(i));
            // 縦横比は初回だけファイルの先頭から読むため、並行に読みます。
            double[] aspects = covers.parallelStream().mapToDouble(CameraGalleryItems.Photo::aspect).toArray();
            layout = new CameraGalleryLayout(aspects, gridWidth, target, GAP);
            layoutWidth = gridWidth;
            layoutTarget = target;
        }
        return layout;
    }
    private void scrollTo(int value) { scroll = Math.max(0, Math.min(Math.max(0, layout().height + MARGIN - gridHeight()), value)); }
    /** GUIの座標(x, y)にある一覧の番号です。なければ-1です。 */
    private int cellAt(int x, int y) { return y < TOP || count() == 0 ? -1 : layout().at(x - MARGIN, y - TOP + scroll); }
    private void reveal(int index) {
        if (index < 0 || index >= count()) return;
        CameraGalleryLayout.Cell cell = layout().cells.get(index);
        if (cell.y < scroll) scroll = cell.y;
        else if (cell.y + cell.height > scroll + gridHeight() - MARGIN) scroll = cell.y + cell.height - gridHeight() + MARGIN;
        scrollTo(scroll);
    }
    /** 一覧の写真の大きさを変えます。カーソルの下(なければ見えている先頭)の写真が動かないようにスクロールを合わせます。 */
    private void resizeGrid(int notches, int x, int y) {
        if (count() == 0) return;
        int anchor = cellAt(x, y), top = y - TOP;
        if (anchor < 0) {
            top = 0;
            for (anchor = 0; anchor < count() - 1; anchor++) {
                CameraGalleryLayout.Cell cell = layout().cells.get(anchor);
                if (cell.y + cell.height > scroll) break;
            }
        }
        CameraGalleryLayout.Cell before = layout().cells.get(anchor);
        double inside = (top + scroll - before.y) / (double) before.height;
        rowHeight = Math.max(MIN_ROW, Math.min(Math.max(MIN_ROW, gridHeight() - MARGIN), rowHeight * Math.pow(ROW_STEP, notches)));
        CameraGalleryLayout.Cell after = layout().cells.get(anchor);
        scrollTo((int) Math.round(after.y + inside * after.height - top));
    }

    // 操作 --------------------------------------------------------------------

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case CLOSE: back(); break;
            case INFO: showInfo = !showInfo; initGui(); break;
            case PREVIOUS: view(viewing - 1); break;
            case NEXT: view(viewing + 1); break;
            default: break;
        }
    }

    /** 拡大表示は一覧へ、まとまりの中は保存先の一覧へ、保存先の一覧は元の画面へ戻ります。 */
    private void back() {
        if (viewing >= 0) closeViewer();
        else if (group != null) closeGroup();
        else leave();
    }
    private void openGroup(CameraGalleryItems.Item item) {
        group = item;
        layout = null;
        outerScroll = scroll;
        outerRowHeight = rowHeight;
        scroll = 0;
        initGui();
    }
    private void closeGroup() {
        CameraGalleryItems.Item closed = group;
        group = null;
        layout = null;
        scrollTo(outerScroll);
        if (outerRowHeight != rowHeight) reveal(items.indexOf(closed));
        initGui();
    }
    private void view(int index) {
        List<CameraGalleryItems.Photo> photos = photos();
        if (index < 0 || index >= photos.size() || viewing == index) return;
        viewing = index;
        zoom.reset();
        // 前後の写真も読んでおき、送ったときにすぐ表示します。離れた写真は捨てます。
        Set<Path> near = new HashSet<Path>();
        for (int i = Math.max(0, index - 1); i <= Math.min(photos.size() - 1, index + 1); i++) near.add(photos.get(i).path);
        for (Iterator<Map.Entry<Path, Slot>> iterator = fulls.entrySet().iterator(); iterator.hasNext();) {
            Map.Entry<Path, Slot> entry = iterator.next();
            if (!near.contains(entry.getKey())) { entry.getValue().release(); iterator.remove(); }
        }
        for (Path path : near) if (!fulls.containsKey(path)) fulls.put(path, new Slot());
        loader.wantFull(near);
        initGui();
    }
    private void closeViewer() {
        // 一覧では、最後に見た写真が見える位置までスクロールします。
        CameraGalleryItems.Photo last = photos().get(viewing);
        viewing = -1;
        releaseFulls();
        loader.wantFull(Collections.<Path>emptySet());
        for (int i = 0; i < count(); i++) if (cover(i) == last) { reveal(i); break; }
        initGui();
    }
    private void copy() {
        CameraGalleryItems.Photo photo = photos().get(viewing);
        String error = CameraFileClipboard.copy(photo.path.toFile());
        notice = error == null ? "「" + photo.name() + "」をコピーしました" : error;
        noticeUntil = System.currentTimeMillis() + NOTICE_MILLIS;
    }

    private static final String COPY_LABEL = "ファイルをコピー";
    private int menuWidth() { return fontRendererObj.getStringWidth(COPY_LABEL) + 16; }
    private boolean inMenu(int x, int y) { return x >= menuX && y >= menuY && x < menuX + menuWidth() && y < menuY + MENU_HEIGHT; }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (menuOpen) {
            // メニューの外を押したときは、メニューを閉じるだけにします。右クリックなら開き直します。
            menuOpen = false;
            if (button == 0 && inMenu(x, y)) copy();
            if (button != 1) return;
        }
        // 右クリックは、前後へ送る範囲の上でもメニューを開けるようにします。
        if (button == 0) for (Object object : buttonList) if (contains((GuiButton) object, x, y)) { super.mouseClicked(x, y, button); return; }
        if (viewing >= 0) {
            if (y < TOP || x >= viewerWidth()) return;
            if (button == 1) {
                menuOpen = true;
                menuX = Math.max(0, Math.min(x, width - menuWidth()));
                menuY = Math.min(y, height - MENU_HEIGHT);
            } else if (button == 0) { dragging = true; dragX = x; dragY = y; }
            return;
        }
        int index = button == 0 ? cellAt(x, y) : -1;
        if (index < 0) return;
        if (group == null && items.get(index).group()) openGroup(items.get(index));
        else view(photos().indexOf(cover(index)));
    }
    @Override protected void mouseClickMove(int x, int y, int button, long time) {
        super.mouseClickMove(x, y, button, time);
        if (!dragging || viewing < 0) return;
        zoom.x += x - dragX;
        zoom.y += y - dragY;
        dragX = x;
        dragY = y;
        clampZoom();
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        super.mouseMovedOrUp(x, y, button);
        if (button == 0) dragging = false;
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (menuOpen) menuOpen = false;
            else if (linked) leave();
            else back();
            return;
        }
        if (viewing >= 0) {
            if (key == Keyboard.KEY_LEFT) view(viewing - 1);
            else if (key == Keyboard.KEY_RIGHT) view(viewing + 1);
            else if (key == Keyboard.KEY_C && isCtrlKeyDown()) copy();
        } else if (key == Keyboard.KEY_BACK && group != null) closeGroup();
    }

    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0 || mc.currentScreen != this) return;
        wheel(wheel > 0 ? 1 : -1, Mouse.getEventX() * width / mc.displayWidth, height - Mouse.getEventY() * height / mc.displayHeight - 1, isCtrlKeyDown());
    }
    private void wheel(int notches, int x, int y, boolean control) {
        if (viewing >= 0) {
            if (y < TOP || x >= viewerWidth()) return;
            menuOpen = false;
            zoom.wheel(notches, x - viewerWidth() / 2.0, y - TOP - viewerHeight() / 2.0);
            clampZoom();
        } else if (control) resizeGrid(notches, x, y);
        else scrollTo(scroll - notches * Math.max(20, (int) rowHeight / 2));
    }

    @Override public void onGuiClosed() {
        if (Keyboard.isCreated()) Keyboard.enableRepeatEvents(false);
        if (loader != null) { loader.close(); loader = null; }
        for (Slot slot : thumbnails.values()) slot.release();
        thumbnails.clear();
        releaseFulls();
        iconImages.release();
        viewing = -1;
        super.onGuiClosed();
    }
    private void releaseFulls() {
        for (Slot slot : fulls.values()) slot.release();
        fulls.clear();
    }

    // 読み込み ----------------------------------------------------------------

    /** 読み込み済みの画素をテクスチャーにします。1フレームに作る数を抑えます。 */
    private void receive() {
        int uploads = 0;
        CameraGalleryLoader.Result result;
        while (uploads < UPLOADS_PER_FRAME && (result = loader.poll()) != null) {
            Slot slot = (result.kind == CameraGalleryLoader.Kind.FULL ? fulls : thumbnails).get(result.path);
            if (slot == null) continue;
            if (result.skipped()) { if (slot.requested == result.level) slot.requested = slot.loaded; continue; }
            if (result.image == null) { if (slot.picture == null) slot.error = result.error; continue; }
            // 細かい画像を先に受け取っていれば、後から届いた粗い画像は使いません。
            if (result.level <= slot.loaded) continue;
            slot.release();
            slot.picture = new CameraGalleryPicture(result.image.pixels, result.image.width, result.image.height);
            slot.sourceWidth = result.image.sourceWidth; slot.sourceHeight = result.image.sourceHeight;
            slot.loaded = result.level;
            slot.error = null;
            if (result.info != null) slot.info = result.info;
            uploads++;
        }
    }

    /** 表示する幅(実際の画素数)に足りなければ、指定の枠に収まる大きさで読み込みを頼みます。 */
    private void require(Slot slot, CameraGalleryLoader.Kind kind, Path path, double needed, int boxWidth, int boxHeight, int level) {
        if (slot.picture != null && (slot.picture.width >= slot.sourceWidth || needed <= slot.picture.width * 1.05)) return;
        if (level <= slot.requested) return;
        slot.requested = level;
        loader.request(kind, path, Math.max(1, Math.min(textureLimit, boxWidth)), Math.max(1, Math.min(textureLimit, boxHeight)), level);
    }

    private Slot thumbnail(Path path, CameraGalleryLayout.Cell cell, int factor) {
        Slot slot = thumbnails.get(path);
        if (slot == null) thumbnails.put(path, slot = new Slot());
        int level = 144;
        while (level < cell.height * factor && level < 1152) level *= 2;
        require(slot, CameraGalleryLoader.Kind.THUMBNAIL, path, cell.width * factor, level * 10, level, level);
        return slot;
    }

    /** 表示していない一覧の画像を、多すぎる分だけ古い順に捨てます。 */
    private void trimThumbnails(Set<Path> visible) {
        long pixels = 0;
        for (Slot slot : thumbnails.values()) if (slot.picture != null) pixels += slot.picture.pixels();
        for (Iterator<Map.Entry<Path, Slot>> iterator = thumbnails.entrySet().iterator(); pixels > THUMBNAIL_PIXELS && iterator.hasNext();) {
            Map.Entry<Path, Slot> entry = iterator.next();
            if (visible.contains(entry.getKey()) || entry.getValue().picture == null) continue;
            pixels -= entry.getValue().picture.pixels();
            entry.getValue().release();
            iterator.remove();
        }
    }

    private int scaleFactor() { return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor(); }

    // 描画 --------------------------------------------------------------------

    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        CameraStyle.refresh();
        receive();
        if (mc.theWorld != null) {
            drawDefaultBackground();
            // 写真が引き立つよう、設定画面の背景よりさらに暗くします。
            drawRect(0, 0, width, height, WORLD_SHADE);
        } else drawRect(0, 0, width, height, BACKGROUND);
        FontRenderer font = fontRendererObj;
        if (viewing >= 0) drawViewer(font); else drawGrid(font, mouseX, mouseY);
        super.drawScreen(mouseX, mouseY, ticks);
        if (menuOpen) {
            CameraStyle.box(menuX, menuY, menuWidth(), MENU_HEIGHT, CameraStyle.POPUP_BORDER, inMenu(mouseX, mouseY) ? CameraStyle.FILL_HOVER : CameraStyle.POPUP);
            font.drawString(COPY_LABEL, menuX + 8, menuY + 5, inMenu(mouseX, mouseY) ? CameraStyle.TEXT_BRIGHT : CameraStyle.TEXT);
        }
        if (!notice.isEmpty() && System.currentTimeMillis() < noticeUntil) {
            String text = font.trimStringToWidth(notice, width - 40);
            int textWidth = font.getStringWidth(text), x = (width - textWidth) / 2, y = height - 26;
            CameraStyle.box(x - 6, y - 4, textWidth + 12, 16, CameraStyle.POPUP_BORDER, CameraStyle.POPUP);
            font.drawString(text, x, y, CameraStyle.TEXT);
        }
    }

    /** 見出し(左)と枚数(画面の中央)を描きます。 */
    private void drawHeader(FontRenderer font, String title, String count) {
        int countX = (width - font.getStringWidth(count)) / 2;
        font.drawStringWithShadow(font.trimStringToWidth(title, Math.max(1, countX - MARGIN - 12)), MARGIN, 9, CameraStyle.ON_PHOTO_MUTED);
        font.drawStringWithShadow(count, countX, 9, CameraStyle.ON_PHOTO_TITLE);
    }

    private void drawGrid(FontRenderer font, int mouseX, int mouseY) {
        drawHeader(font, group == null ? "ギャラリー" : group.name(), group == null ? countLabel(items) : group.photos.size() + "枚");
        if (scanError != null || count() == 0) {
            String message = scanError != null ? scanError : "写真がありません";
            CameraStyle.centered(font, message, width / 2, height / 2 - 10, CameraStyle.ON_PHOTO);
            CameraStyle.centered(font, font.trimStringToWidth(location(), width - 20), width / 2, height / 2 + 4, CameraStyle.ON_PHOTO_MUTED);
            return;
        }
        scrollTo(scroll);
        CameraGalleryLayout layout = layout();
        int factor = scaleFactor(), area = gridHeight(), ahead = (int) rowHeight;
        Set<Path> wanted = new HashSet<Path>();
        for (int i = 0; i < count(); i++) if (near(layout.cells.get(i), area, ahead)) wanted.add(cover(i).path);
        loader.wantThumbnails(wanted);
        // 後から頼んだものを先に読むため、下から順に頼みます。見えている上の写真から表示されます。
        for (int i = count() - 1; i >= 0; i--) if (near(layout.cells.get(i), area, ahead)) thumbnail(cover(i).path, layout.cells.get(i), factor);
        int hovered = cellAt(mouseX, mouseY);
        scissor(0, TOP, width, area);
        try {
            for (int i = 0; i < count(); i++) if (near(layout.cells.get(i), area, 0)) drawCell(font, i, layout.cells.get(i), i == hovered, factor);
        } finally { GL11.glDisable(GL11.GL_SCISSOR_TEST); }
        int max = layout.height + MARGIN - area;
        if (max > 0) {
            int bar = Math.max(16, area * area / (area + max)), barX = width - SCROLLBAR - 2, barY = TOP + (area - bar) * scroll / max;
            drawRect(barX, barY, barX + SCROLLBAR, barY + bar, 0x90FFFFFF);
        }
        trimThumbnails(wanted);
    }
    private boolean near(CameraGalleryLayout.Cell cell, int area, int margin) {
        return cell.y + cell.height > scroll - margin && cell.y < scroll + area + margin;
    }

    private static String countLabel(List<CameraGalleryItems.Item> items) {
        int photos = 0;
        for (CameraGalleryItems.Item item : items) photos += item.photos.size();
        return photos + "枚";
    }

    private String location() {
        if (root == null) return "Cameraの詳細設定「保存先」を確認してください";
        Path screenshots = mc.mcDataDir.toPath().resolve("screenshots").toAbsolutePath().normalize();
        Path relative = root.startsWith(screenshots) ? screenshots.getParent().relativize(root) : root;
        return "保存先: " + relative.toString().replace('\\', '/');
    }

    private void drawCell(FontRenderer font, int index, CameraGalleryLayout.Cell cell, boolean hover, int factor) {
        int x = MARGIN + cell.x, y = TOP + cell.y - scroll;
        Slot slot = thumbnails.get(cover(index).path);
        boolean series = group == null && items.get(index).group();
        // 連写のまとまりは少し暗くし、明るい写真でも枚数とアイコンを読めるようにします。
        if (slot != null && slot.picture != null) slot.picture.draw(x, y, cell.width, cell.height, series ? SERIES_SHADE : 0xFFFFFFFF);
        else {
            drawRect(x, y, x + cell.width, y + cell.height, EMPTY);
            if (slot != null && slot.error != null)
                CameraStyle.centered(font, font.trimStringToWidth(slot.error, cell.width), x + cell.width / 2, y + cell.height / 2 - 4, CameraStyle.ON_PHOTO_MUTED);
        }
        if (hover) drawRect(x, y, x + cell.width, y + cell.height, 0x28FFFFFF);
        if (series) {
            // 連写のまとまりは、右上に枚数と重なった2枚のアイコンを出します。
            String count = "" + items.get(index).photos.size();
            int iconX = x + cell.width - 15;
            iconImages.draw(Icon.SERIES, iconX, y + 3, 12, factor, CameraStyle.ON_PHOTO_BRIGHT);
            font.drawStringWithShadow(count, iconX - 3 - font.getStringWidth(count), y + 5, CameraStyle.ON_PHOTO_BRIGHT);
        }
    }

    // 拡大表示 ----------------------------------------------------------------

    private int infoWidth() { return Math.min(180, Math.max(120, width / 3)); }
    private int viewerWidth() { return showInfo ? width - MARGIN - infoWidth() - INFO_GAP : width; }
    private int viewerHeight() { return height - TOP - MARGIN; }
    /** 前後の写真を端に見せる幅です。 */
    private int peek() { return Math.max(12, Math.min(28, viewerWidth() / 24)); }
    /** 拡大していないときの写真の大きさです。前後の写真を見せる分を左右に空けます。 */
    private double[] fit(CameraGalleryItems.Photo photo) {
        double boxWidth = Math.max(1, viewerWidth() - 2 * (peek() + 8)), boxHeight = Math.max(1, viewerHeight());
        double w = Math.min(boxWidth, boxHeight * photo.aspect());
        return new double[] {w, w / photo.aspect()};
    }
    private void clampZoom() {
        double[] size = fit(photos().get(viewing));
        zoom.clamp(size[0], size[1], viewerWidth(), viewerHeight());
    }

    private void drawViewer(FontRenderer font) {
        List<CameraGalleryItems.Photo> photos = photos();
        CameraGalleryItems.Photo photo = photos.get(viewing);
        Slot slot = fulls.get(photo.path);
        drawHeader(font, "", (viewing + 1) + " / " + photos.size());
        int areaWidth = viewerWidth(), areaHeight = viewerHeight(), factor = scaleFactor();
        double middleX = areaWidth / 2.0, middleY = TOP + areaHeight / 2.0;
        clampZoom();
        // 前後の写真を先に頼み、表示中の写真を最後に頼んで先に読ませます。
        for (int step = -1; step <= 1; step += 2) if (viewing + step >= 0 && viewing + step < photos.size()) request(photos.get(viewing + step), factor, 1);
        request(photo, factor, zoom.scale);
        scissor(0, TOP, areaWidth, areaHeight);
        try {
            // 拡大中は写真を端まで広げるため、前後の写真は出しません。
            if (!zoom.zoomed()) for (int step = -1; step <= 1; step += 2) {
                if (viewing + step < 0 || viewing + step >= photos.size()) continue;
                CameraGalleryItems.Photo neighbor = photos.get(viewing + step);
                double[] size = fit(neighbor);
                size[0] *= NEIGHBOR_SCALE;
                size[1] *= NEIGHBOR_SCALE;
                drawPhoto(neighbor, step < 0 ? peek() - size[0] : areaWidth - peek(), middleY - size[1] / 2, size[0], size[1], NEIGHBOR);
            }
            double[] size = fit(photo);
            double w = size[0] * zoom.scale, h = size[1] * zoom.scale;
            boolean drawn = drawPhoto(photo, middleX + zoom.x - w / 2, middleY + zoom.y - h / 2, w, h, 0xFFFFFFFF);
            if (!drawn) CameraStyle.centered(font, slot.error != null ? slot.error : "読み込み中...", areaWidth / 2, (int) middleY - 4,
                slot.error != null ? CameraStyle.ON_PHOTO_ERROR : CameraStyle.ON_PHOTO);
        } finally { GL11.glDisable(GL11.GL_SCISSOR_TEST); }
        if (showInfo) drawInfo(font, photo, slot, width - MARGIN - infoWidth(), TOP, infoWidth(), areaHeight);
    }
    private void request(CameraGalleryItems.Photo photo, int factor, double scale) {
        Slot slot = fulls.get(photo.path);
        int boxWidth = Math.max(1, (viewerWidth() - 2 * (peek() + 8)) * factor), boxHeight = Math.max(1, viewerHeight() * factor);
        double needed = fit(photo)[0] * factor * scale;
        if (scale > 1 && slot.loaded > 0) require(slot, CameraGalleryLoader.Kind.FULL, photo.path, needed, DETAIL_SIZE, DETAIL_SIZE, DETAIL_LEVEL);
        else require(slot, CameraGalleryLoader.Kind.FULL, photo.path, needed, boxWidth, boxHeight, boxWidth);
    }
    /** 読み込むまでは一覧の画像を引き伸ばして描きます。どちらもなければ枠だけを塗り、falseを返します。 */
    private boolean drawPhoto(CameraGalleryItems.Photo photo, double x, double y, double w, double h, int color) {
        Slot slot = fulls.get(photo.path);
        if (slot == null || slot.picture == null) slot = thumbnails.get(photo.path);
        if (slot != null && slot.picture != null) { slot.picture.draw(x, y, w, h, color); return true; }
        drawRect((int) Math.round(x), (int) Math.round(y), (int) Math.round(x + w), (int) Math.round(y + h), EMPTY);
        return false;
    }

    private void drawInfo(FontRenderer font, CameraGalleryItems.Photo photo, Slot slot, int x, int y, int width, int height) {
        CameraStyle.box(x, y, width, height, CameraStyle.PANEL_EDGE, CameraStyle.PANEL);
        List<String[]> lines = new ArrayList<String[]>();
        lines.add(new String[] {"基本情報"});
        lines.add(new String[] {"ファイル名", photo.name()});
        lines.add(new String[] {"日時", new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.ROOT).format(new Date(photo.modified))});
        int sourceWidth = slot.info != null && slot.info.width > 0 ? slot.info.width : slot.sourceWidth;
        int sourceHeight = slot.info != null && slot.info.height > 0 ? slot.info.height : slot.sourceHeight;
        lines.add(new String[] {"解像度", sourceWidth > 0 ? sourceWidth + " x " + sourceHeight : "..."});
        lines.add(new String[] {"サイズ", size(photo.size)});
        if (group != null) lines.add(new String[] {"連続撮影", (viewing + 1) + " / " + group.photos.size() + "枚目"});
        lines.add(new String[] {""});
        lines.add(new String[] {"撮影設定"});
        String summary = slot.info == null ? null : slot.info.summary();
        if (slot.loaded == 0 && slot.error == null) lines.add(new String[] {null, "読み込み中..."});
        else if (summary == null) lines.add(new String[] {null, "埋め込みなし"});
        else for (String line : summary.split("\n")) {
            int split = line.indexOf(": ");
            lines.add(split < 0 ? new String[] {null, line} : new String[] {line.substring(0, split), line.substring(split + 2)});
        }
        int textX = x + 6, textWidth = width - 12, lineY = y + 6, bottom = y + height - 4;
        scissor(x, y, width, height);
        try {
            for (String[] line : lines) {
                if (lineY + 9 > bottom) break;
                if (line.length == 1) {
                    if (!line[0].isEmpty()) {
                        font.drawString(line[0], textX, lineY, CameraStyle.TEXT_MUTED);
                        drawRect(textX, lineY + 10, textX + textWidth, lineY + 11, CameraStyle.DIVIDER);
                        lineY += 14;
                    } else lineY += 4;
                    continue;
                }
                if (line[0] != null) { font.drawString(font.trimStringToWidth(line[0], textWidth), textX, lineY, CameraStyle.TEXT_DIM); lineY += 10; }
                @SuppressWarnings("unchecked") List<String> wrapped = font.listFormattedStringToWidth(line[1], textWidth - (line[0] != null ? 6 : 0));
                for (String part : wrapped) {
                    if (lineY + 9 > bottom) break;
                    font.drawString(part, textX + (line[0] != null ? 6 : 0), lineY, CameraStyle.TEXT);
                    lineY += 10;
                }
                lineY += 3;
            }
        } finally { GL11.glDisable(GL11.GL_SCISSOR_TEST); }
    }

    static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    /** GUIの座標の範囲の外を描かないようにします。 */
    private void scissor(int x, int y, int w, int h) {
        int factor = scaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x * factor, mc.displayHeight - (y + h) * factor, Math.max(0, w * factor), Math.max(0, h * factor));
    }
}
