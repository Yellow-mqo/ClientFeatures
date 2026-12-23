package jp.yellowmqo.clientfeatures.utilities;

import java.util.Arrays;
import java.util.List;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

/**
 * 保存したホットバーのタブです。他のクリエイティブタブのページ数に影響しないよう、
 * SavedHotbarScreenを開いている間だけタブの一覧の末尾に加えます(attach / detach)。
 */
public final class SavedHotbarTab extends CreativeTabs {
    public static final String LABEL = "clientfeatures.savedHotbars";
    /** 見つからないアイテムの代わりの表示に付ける目印です。 */
    static final String MARKER = "ClientFeaturesSavedHotbar";
    static final int MISSING = 2;
    /** 開放した段が少ないうちも、未開放の段を含めてこの数まで並べます。 */
    public static final int MIN_ROWS = 5;
    private static SavedHotbarTab attached;
    private final SavedHotbars store;
    private int page;

    private SavedHotbarTab(int index, SavedHotbars store) {
        super(index, LABEL);
        this.store = store;
    }

    /** タブの一覧に加えます。すでに加えてあれば同じタブを返します。 */
    static SavedHotbarTab attach(SavedHotbars store) {
        CreativeTabs[] tabs = CreativeTabs.creativeTabArray;
        if (attached != null && attached.store == store && attached.getTabIndex() < tabs.length && tabs[attached.getTabIndex()] == attached) return attached;
        detach();
        attached = new SavedHotbarTab(CreativeTabs.getNextID(), store);
        return attached;
    }

    /** タブの一覧から外します。後から別のタブが加わっていた場合は、位置を変えないよう空きにします。 */
    static void detach() {
        if (attached == null) return;
        CreativeTabs[] tabs = CreativeTabs.creativeTabArray;
        int index = attached.getTabIndex();
        if (index == tabs.length - 1 && tabs[index] == attached) CreativeTabs.creativeTabArray = Arrays.copyOf(tabs, index);
        else if (index < tabs.length && tabs[index] == attached) tabs[index] = null;
        attached = null;
    }

    static SavedHotbarTab attached() { return attached; }

    /** どのページを表示していても、検索タブと同じく表示します。 */
    @Override public int getTabPage() { return page; }
    void showOnPage(int page) { this.page = page; }
    @Override public boolean isTabInFirstRow() { return true; }
    @Override public Item getTabIconItem() { return Item.getItemFromBlock(Blocks.bookshelf); }

    /** 開放した段を上から並べ、続けて本の段と未開放の段を並べます。少なくともMIN_ROWS段を表示します。本はアイテムではなく画面側で絵だけを描きます。 */
    @Override @SuppressWarnings({"rawtypes", "unchecked"}) public void displayAllReleventItems(List list) {
        list.addAll(Arrays.asList(layout(store)));
    }

    static ItemStack[] layout(SavedHotbars store) {
        int saved = store.size(), rows = rowCount(store);
        ItemStack[] result = new ItemStack[rows * SavedHotbars.SLOTS];
        for (int row = 0; row < saved; row++) for (int column = 0; column < SavedHotbars.SLOTS; column++) {
            NBTTagCompound item = store.raw(row, column);
            if (item == null) continue;
            ItemStack stack = SavedHotbars.decode(item);
            result[row * SavedHotbars.SLOTS + column] = stack != null ? stack : missing(SavedHotbars.name(item));
        }
        return result;
    }

    static int rowCount(SavedHotbars store) { return Math.max(MIN_ROWS, store.size() + (store.bookRow() >= 0 ? 1 : 0)); }

    static ItemStack missing(String name) {
        ItemStack paper = new ItemStack(Items.paper);
        mark(paper, MISSING, StatCollector.translateToLocal("gui.clientfeatures.savedHotbars.missing"),
            name, StatCollector.translateToLocal("gui.clientfeatures.savedHotbars.missingHelp"));
        return paper;
    }

    private static void mark(ItemStack stack, int kind, String title, String... lore) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger(MARKER, kind);
        NBTTagCompound display = new NBTTagCompound();
        display.setString("Name", EnumChatFormatting.RESET + title);
        NBTTagList lines = new NBTTagList();
        for (String line : lore) lines.appendTag(new NBTTagString(EnumChatFormatting.GRAY + line));
        display.setTag("Lore", lines);
        tag.setTag("display", display);
        stack.setTagCompound(tag);
    }

    /** 代わりの表示ならその種類を、通常のアイテムなら0を返します。 */
    static int marker(ItemStack stack) {
        return stack == null || stack.getTagCompound() == null ? 0 : stack.getTagCompound().getInteger(MARKER);
    }
}
