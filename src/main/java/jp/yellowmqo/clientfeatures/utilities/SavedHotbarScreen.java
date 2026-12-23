package jp.yellowmqo.clientfeatures.utilities;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * 保存したホットバーのタブを加えたクリエイティブ画面です。標準の画面を継承し、タブの位置と、保存タブのマスを押したときの処理だけを変えます。
 * 上段に7つのタブを並べるため、現在の版と同じくタブの幅を26 px、間隔を27 pxにし、検索タブとその左の保存タブを右端に寄せます。
 * 下段も同じ間隔に揃えます。タブの画像は28 px幅なので、中央の2 pxを除いた左右13 pxずつを描きます。
 */
public final class SavedHotbarScreen extends GuiContainerCreative {
    private static final ResourceLocation TABS = new ResourceLocation("textures/gui/container/creative_inventory/tabs.png");
    static final int TAB_WIDTH = 26, TAB_PITCH = 27, TAB_HEIGHT = 32, TEXTURE_WIDTH = 28, GRID = 45;
    // 閉じたときに保存タブを選んでいたかです。タブは画面を閉じると一覧から外すため、次に開いたときに選び直します。
    private static boolean reopenSaved;
    private static final Field SELECTED = ReflectionHelper.findField(GuiContainerCreative.class, "selectedTabIndex", "field_147058_w");
    private static final Field SCROLL = ReflectionHelper.findField(GuiContainerCreative.class, "currentScroll", "field_147067_x");
    // ページ送りはForgeが加えた部分のため、名前は難読化されません。
    private static final Field TAB_PAGE = ReflectionHelper.findField(GuiContainerCreative.class, "tabPage");
    private static final Field MAX_PAGES = ReflectionHelper.findField(GuiContainerCreative.class, "maxPages");
    private static final Method SELECT = ReflectionHelper.findMethod(GuiContainerCreative.class, null,
        new String[] {"setCurrentCreativeTab", "func_147050_b"}, CreativeTabs.class);
    private final SavedHotbars store;
    private final SavedHotbarActions actions;
    private SavedHotbarTab tab;

    public SavedHotbarScreen(EntityPlayer player, SavedHotbars store) {
        super(player);
        this.store = store;
        this.actions = new SavedHotbarActions(store);
    }

    @Override public void initGui() {
        tab = SavedHotbarTab.attach(store);
        tab.showOnPage(tabPage());
        super.initGui();
        if (mc.currentScreen != this || !mc.playerController.isInCreativeMode()) return;
        fixPages();
        if (reopenSaved) { reopenSaved = false; select(tab); }
    }

    @Override public void onGuiClosed() {
        // 標準の処理は手に持っている物を落とすため、その前に保存タブから持ち出した分を元のマスへ戻します。
        if (mc.thePlayer != null) actions.close(hands);
        super.onGuiClosed();
        // 保存タブを選んだまま一覧から外すと、次に開いたときに存在しないタブを参照するため、標準の最初のタブへ戻しておきます。
        if (tab != null && func_147056_g() == tab.getTabIndex()) {
            reopenSaved = true;
            setStatic(SELECTED, CreativeTabs.tabBlock.getTabIndex());
        }
        SavedHotbarTab.detach();
        tab = null;
        // 取り出しで空になった段が続きすぎる場合は、閉じるときに詰めます。
        if (store.trimEmptyRuns()) store.commit();
    }

    /** ページ数は保存タブを除いたタブの数から、Forgeと同じ式で求めます。保存タブだけのページを作りません。 */
    @SuppressWarnings("unchecked") private void fixPages() {
        int count = CreativeTabs.creativeTabArray.length - 1;
        int pages = count > 12 ? (count - 12) / 10 + 1 : 0;
        set(MAX_PAGES, this, pages);
        if (pages == 0) {
            for (Iterator<GuiButton> buttons = buttonList.iterator(); buttons.hasNext();) {
                int id = buttons.next().id;
                if (id == 101 || id == 102) buttons.remove();
            }
        }
        if (tabPage() > pages) setStatic(TAB_PAGE, pages);
        tab.showOnPage(tabPage());
    }

    @Override protected void actionPerformed(GuiButton button) {
        super.actionPerformed(button);
        if (tab != null) tab.showOnPage(tabPage());
    }

    /** 他のタブの絵はGUIの背後に描かれるため、選んでいない保存タブも背景より先に描きます。 */
    @Override protected void drawGuiContainerBackgroundLayer(float ticks, int mouseX, int mouseY) {
        if (tab != null && func_147056_g() != tab.getTabIndex()) {
            GL11.glColor4f(1, 1, 1, 1);
            RenderHelper.enableGUIStandardItemLighting();
            func_147051_a(tab);
        }
        super.drawGuiContainerBackgroundLayer(ticks, mouseX, mouseY);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        super.drawScreen(mouseX, mouseY, ticks);
        // 保存タブが表示中のページの範囲外にあるときは、標準の処理で説明が出ないため、ここで表示します。
        if (tab != null && !onCurrentPage(tab)) renderCreativeInventoryHoveringText(tab, mouseX, mouseY);
        // 本はアイテムではないため、開放の説明だけを表示します。
        if (overBook(mouseX, mouseY) && mc.thePlayer.inventory.getItemStack() == null) {
            drawHoveringText(Arrays.asList(I18n.format("gui.clientfeatures.savedHotbars.unlock"),
                EnumChatFormatting.GRAY + I18n.format("gui.clientfeatures.savedHotbars.deleteHelp")), mouseX, mouseY, fontRendererObj);
        }
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glDisable(GL11.GL_LIGHTING);
    }

    private boolean onCurrentPage(CreativeTabs creative) {
        int page = tabPage(), start = page * 10 + (page != 0 ? 2 : 0), end = (page + 1) * 10 + 2;
        return creative.getTabIndex() >= start && creative.getTabIndex() < end;
    }

    /** タブの左端(GUIの左端から)です。 */
    int tabX(CreativeTabs creative) { return tabX(creative == tab, creative.getTabColumn(), xSize); }
    static int tabX(boolean saved, int column, int width) {
        if (saved) return width - TAB_WIDTH - TAB_PITCH;
        return column == 5 ? width - TAB_WIDTH : column * TAB_PITCH;
    }

    @Override protected void func_147051_a(CreativeTabs creative) {
        boolean selected = creative.getTabIndex() == func_147056_g(), top = creative.isTabInFirstRow();
        int column = creative.getTabColumn();
        // 保存タブには、左右の端が他のタブと重ならない中間の列の画像を使います。
        int u = (creative == tab ? 4 : column) * TEXTURE_WIDTH, v = (selected ? 32 : 0) + (top ? 0 : 64);
        int x = guiLeft + tabX(creative), y = top ? guiTop - 28 : guiTop + ySize - 4;
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor3f(1, 1, 1);
        GL11.glEnable(GL11.GL_BLEND);
        mc.getTextureManager().bindTexture(TABS);
        int left = TAB_WIDTH / 2, right = TAB_WIDTH - left;
        drawTexturedModalRect(x, y, u, v, left, TAB_HEIGHT);
        drawTexturedModalRect(x + left, y, u + TEXTURE_WIDTH - right, v, right, TAB_HEIGHT);
        zLevel = 100; itemRender.zLevel = 100;
        int iconX = x + (TAB_WIDTH - 16) / 2, iconY = y + 8 + (top ? 1 : -1);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        ItemStack icon = creative.getIconItemStack();
        itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), icon, iconX, iconY);
        itemRender.renderItemOverlayIntoGUI(fontRendererObj, mc.getTextureManager(), icon, iconX, iconY);
        GL11.glDisable(GL11.GL_LIGHTING);
        itemRender.zLevel = 0; zLevel = 0;
    }

    /** タブを押せる範囲です。描く位置と同じ幅にします。 */
    @Override protected boolean func_147049_a(CreativeTabs creative, int x, int y) {
        if (creative != tab && creative.getTabPage() != tabPage() && creative != CreativeTabs.tabAllSearch && creative != CreativeTabs.tabInventory) return false;
        int left = tabX(creative), top = creative.isTabInFirstRow() ? -TAB_HEIGHT : ySize;
        return x >= left && x < left + TAB_WIDTH && y >= top && y <= top + TAB_HEIGHT;
    }

    @Override protected boolean renderCreativeInventoryHoveringText(CreativeTabs creative, int mouseX, int mouseY) {
        int left = tabX(creative), top = creative.isTabInFirstRow() ? -TAB_HEIGHT : ySize;
        if (!func_146978_c(left + 3, top + 3, TAB_WIDTH - 5, 27, mouseX, mouseY)) return false;
        drawCreativeTabHoveringText(I18n.format(creative.getTranslatedTabLabel()), mouseX, mouseY);
        return true;
    }

    /**
     * 保存タブのマスはチェストと同じく、アイテムを持って運んで移動します(SavedHotbarActions)。本を押すと次の段を開放し、
     * Shift+右クリックでアイテムのあるマスはそのアイテムを、空きマスは段を中身ごと削除します。標準の処理(押すたびに複製を渡す)には渡しません。
     * ホットバーのマスのShift+クリックは、標準では消えてしまうため、保存タブへ移します。
     * それ以外の操作(他のタブを含む)は標準の処理に任せ、その後で保存タブから持ち出した分が手から離れていれば元のマスへ戻します(複製として持ち出す)。
     */
    @Override protected void handleMouseClick(Slot slot, int slotId, int button, int clickType) {
        boolean saved = showsSaved();
        // ダブルクリックでまとめて拾う操作は、表示用のマスから複製を集めてしまうため使いません。
        if (saved && clickType == 6) return;
        if (saved && slot != null && !(slot.inventory instanceof InventoryPlayer) && slot.slotNumber < GRID) {
            int row = scrollRow() + slot.slotNumber / SavedHotbars.SLOTS, column = slot.slotNumber % SavedHotbars.SLOTS;
            boolean unlocking = row == store.bookRow(), deleting = clickType == SavedHotbarActions.SHIFT && button == 1 && row < store.size();
            boolean changed = actions.click(row, column, button, clickType, hands);
            if (changed && (unlocking || deleting)) click();
            if (changed) refresh();
            return;
        }
        if (saved && slot != null && slot.inventory instanceof InventoryPlayer && clickType == SavedHotbarActions.SHIFT) {
            if (actions.fromHotbar(slot.getSlotIndex(), hands)) refresh();
            return;
        }
        boolean trash = trash(slot);
        super.handleMouseClick(slot, slotId, button, clickType);
        if (actions.settle(hands, trash) && showsSaved()) refresh();
    }

    /** インベントリタブのゴミ箱のマスです。ここへ入れた持ち出し中のアイテムは、元のマスへ戻さずに削除します。 */
    private boolean trash(Slot slot) {
        return slot != null && func_147056_g() == CreativeTabs.tabInventory.getTabIndex() && slot.inventory instanceof InventoryBasic;
    }

    /** 手に持っている物とホットバーです。ホットバーを変えたら、標準の数字キー操作と同じくサーバーへ送ります。 */
    private final SavedHotbarActions.Hands hands = new SavedHotbarActions.Hands() {
        @Override public ItemStack cursor() { return mc.thePlayer.inventory.getItemStack(); }
        @Override public void setCursor(ItemStack stack) { mc.thePlayer.inventory.setItemStack(stack); }
        @Override public ItemStack hotbar(int slot) { return mc.thePlayer.inventory.mainInventory[slot]; }
        @Override public void setHotbar(int slot, ItemStack stack) {
            mc.thePlayer.inventory.setInventorySlotContents(slot, stack);
            mc.thePlayer.inventoryContainer.detectAndSendChanges();
        }
        @Override public void drop(ItemStack stack) {
            mc.thePlayer.dropPlayerItemWithRandomChoice(stack, true);
            mc.playerController.sendPacketDropItem(stack);
        }
    };

    /** 表示している一番上の段です。標準のスクロール(ContainerCreative.scrollTo)と同じ計算です。 */
    private int scrollRow() {
        int size = SavedHotbarContainer.items(inventorySlots).size(), rows = size / SavedHotbars.SLOTS - 5 + 1;
        float scroll = get(SCROLL, this, 0F);
        return Math.max(0, (int) ((double) (scroll * (float) rows) + 0.5D));
    }

    /** 本は段の中央のマスに絵だけを描きます。まだ開放していない段のマスは暗くします。 */
    @Override protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        super.drawGuiContainerForegroundLayer(mouseX, mouseY);
        if (!showsSaved()) return;
        int top = scrollRow(), book = store.bookRow();
        for (int visible = 0; visible < 5; visible++) {
            int row = top + visible, y = 18 + visible * 18;
            if (row < store.size()) continue;
            for (int column = 0; column < SavedHotbars.SLOTS; column++) {
                int x = 9 + column * 18;
                if (row == book && column == SavedHotbarActions.BOOK_COLUMN) drawBook(x, y);
                else drawRect(x, y, x + 16, y + 16, 0x70000000);
            }
        }
        GL11.glColor4f(1, 1, 1, 1);
    }

    /**
     * 本を描きます。この後で標準の処理が手に持っているアイテムを、アイテム用の光源が有効な前提で描くため、光源は切らずに残します。
     * 光源(GL_LIGHT0/1と色の反映)を切ると、手に持っているアイテムが黒く描かれて見えなくなります。
     */
    private void drawBook(int x, int y) {
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        RenderHelper.enableGUIStandardItemLighting();
        itemRender.renderItemIntoGUI(fontRendererObj, mc.getTextureManager(), BOOK, x, y);
        GL11.glDisable(GL11.GL_LIGHTING);
    }
    private static final ItemStack BOOK = new ItemStack(net.minecraft.init.Items.book);

    /** マウスが本の上にあるかです。 */
    private boolean overBook(int mouseX, int mouseY) {
        int visible = store.bookRow() - scrollRow();
        return showsSaved() && visible >= 0 && visible < 5
            && func_146978_c(9 + SavedHotbarActions.BOOK_COLUMN * 18, 18 + visible * 18, 16, 16, mouseX, mouseY);
    }

    private void click() {
        mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
    }

    boolean showsSaved() { return tab != null && func_147056_g() == tab.getTabIndex(); }

    /** 保存や削除の後に一覧を作り直します。スクロールの位置は保ちます。 */
    @SuppressWarnings("unchecked") private void refresh() {
        List<Object> items = (List<Object>) SavedHotbarContainer.items(inventorySlots);
        items.clear();
        tab.displayAllReleventItems(items);
        float scroll = items.size() > GRID ? get(SCROLL, this, 0F) : 0F;
        set(SCROLL, this, scroll);
        SavedHotbarContainer.scrollTo(inventorySlots, scroll);
    }

    private void select(CreativeTabs creative) {
        try { SELECT.invoke(this, creative); }
        catch (ReflectiveOperationException exception) { throw new IllegalStateException("クリエイティブタブを切り替えられません", exception); }
    }

    private static int tabPage() { return get(TAB_PAGE, null, 0); }

    @SuppressWarnings("unchecked") private static <T> T get(Field field, Object owner, T fallback) {
        try { Object value = field.get(owner); return value == null ? fallback : (T) value; }
        catch (IllegalAccessException exception) { return fallback; }
    }
    private static void set(Field field, Object owner, Object value) {
        try { field.set(owner, value); }
        catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
    }
    private static void setStatic(Field field, Object value) { set(field, null, value); }
}
