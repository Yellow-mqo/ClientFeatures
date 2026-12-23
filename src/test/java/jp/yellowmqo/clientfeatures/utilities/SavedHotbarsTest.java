package jp.yellowmqo.clientfeatures.utilities;

import java.io.File;
import java.nio.file.Files;
import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** 保存タブの記録と操作が、アイテムの情報を変えずに出し入れでき、段の開放・削除の決まりを守ることを確かめます。 */
public class SavedHotbarsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    /** アイテムの登録名を使うため、標準のブロックとアイテムを登録します。FMLの起動処理の代わりに、MODの読み込み中でない空のLoaderを置きます。 */
    @BeforeClass public static void registerItems() throws Exception {
        java.lang.reflect.Field instance = cpw.mods.fml.common.Loader.class.getDeclaredField("instance");
        instance.setAccessible(true);
        if (instance.get(null) == null) {
            java.lang.reflect.Field unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafe.setAccessible(true);
            instance.set(null, ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(cpw.mods.fml.common.Loader.class));
        }
        if (Item.itemRegistry.getObject("minecraft:book") == null) { Block.registerBlocks(); Item.registerItems(); }
    }

    private File file() { return new File(temporary.getRoot(), "config/clientfeatures/saved_hotbars.nbt"); }

    /** 名前・エンチャント・入れ子のタグ・127を超える個数・耐久値を持つアイテムです。 */
    private static ItemStack detailed() {
        ItemStack sword = new ItemStack(Items.diamond_sword, 1, 37);
        sword.setStackDisplayName("名前付きの剣");
        sword.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 5);
        NBTTagCompound custom = new NBTTagCompound();
        custom.setString("Owner", "test"); custom.setLong("Stamp", 1234567890123L);
        NBTTagList list = new NBTTagList(); list.appendTag(new NBTTagString("a")); list.appendTag(new NBTTagString("b"));
        custom.setTag("Values", list);
        sword.getTagCompound().setTag("ModData", custom);
        return sword;
    }

    /** 手に持つ物とホットバーの代わりです。 */
    private static final class TestHands implements SavedHotbarActions.Hands {
        ItemStack cursor;
        final ItemStack[] hotbar = new ItemStack[9];
        final java.util.List<ItemStack> dropped = new java.util.ArrayList<ItemStack>();
        @Override public ItemStack cursor() { return cursor; }
        @Override public void setCursor(ItemStack stack) { cursor = stack; }
        @Override public ItemStack hotbar(int slot) { return hotbar[slot]; }
        @Override public void setHotbar(int slot, ItemStack stack) { hotbar[slot] = stack; }
        @Override public void drop(ItemStack stack) { dropped.add(stack); }
    }
    // 持ち出し中の状態は記録ごとの操作が持つため、同じ記録には同じ操作を使います。
    private final java.util.Map<SavedHotbars, SavedHotbarActions> actions = new java.util.IdentityHashMap<SavedHotbars, SavedHotbarActions>();
    private SavedHotbarActions act(SavedHotbars store) {
        SavedHotbarActions action = actions.get(store);
        if (action == null) actions.put(store, action = new SavedHotbarActions(store));
        return action;
    }
    private boolean left(SavedHotbars store, int row, int column, TestHands hands) {
        return act(store).click(row, column, 0, SavedHotbarActions.CLICK, hands);
    }
    private boolean right(SavedHotbars store, int row, int column, TestHands hands) {
        return act(store).click(row, column, 1, SavedHotbarActions.CLICK, hands);
    }
    private boolean delete(SavedHotbars store, int row, int column, TestHands hands) {
        return act(store).click(row, column, 1, SavedHotbarActions.SHIFT, hands);
    }
    private boolean unlock(SavedHotbars store, TestHands hands) {
        return left(store, store.bookRow(), SavedHotbarActions.BOOK_COLUMN, hands);
    }

    @Test public void bookStartsOnTheTopRowAndMovesDownOneAtATime() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        assertEquals(0, store.size()); assertEquals(0, store.bookRow());
        // 本は中央の列だけで反応し、他の列や右クリック以外の操作では開放しません。
        assertFalse(left(store, 0, 0, hands));
        assertFalse(act(store).click(0, SavedHotbarActions.BOOK_COLUMN, 0, SavedHotbarActions.NUMBER, hands));
        assertNull(hands.hotbar[0]); assertNull(hands.cursor);
        assertTrue(unlock(store, hands));
        assertEquals(1, store.size()); assertEquals(1, store.bookRow());
        // 本はアイテムとして一覧に入れません。表示は少なくとも5段です。
        ItemStack[] layout = SavedHotbarTab.layout(store);
        assertEquals(5 * 9, layout.length);
        for (ItemStack stack : layout) assertNull(stack);
        assertEquals(1, new SavedHotbars(file()).size());
    }

    @Test public void emptyRowsAreLimitedToFourInARow() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        for (int i = 0; i < 4; i++) assertTrue(unlock(store, hands));
        // アイテムのない段が4段続くと、本を表示せず開放できません。
        assertEquals(-1, store.bookRow()); assertFalse(store.unlock());
        assertEquals(5, SavedHotbarTab.rowCount(store));
        hands.cursor = new ItemStack(Items.apple, 3);
        assertTrue(left(store, 3, 0, hands));
        assertEquals(4, store.bookRow());
        assertTrue(unlock(store, hands));
        assertEquals(6, SavedHotbarTab.rowCount(store));
        // 開放した段が5段を超えると、本の段を加えて6段以上を表示します。
        hands.cursor = new ItemStack(Items.bread);
        assertTrue(left(store, 4, 0, hands));
        assertEquals(5, store.bookRow()); assertEquals(6 * 9, SavedHotbarTab.layout(store).length);
    }

    @Test public void itemsMoveLikeAChestAndKeepTheirData() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands); unlock(store, hands);
        hands.cursor = detailed();
        assertTrue(left(store, 0, 2, hands));
        assertNull(hands.cursor);
        // 置いた後に元の物を変えても記録は変わりません。
        NBTTagCompound before = store.raw(0, 2);
        SavedHotbars reloaded = new SavedHotbars(file());
        assertEquals(before, reloaded.raw(0, 2));
        // 取り出すとマスから無くなり、持ったまま別の段のマスへ運べます。
        assertTrue(left(reloaded, 0, 2, hands));
        assertFalse(reloaded.occupied(0, 2));
        ItemStack expected = detailed();
        assertTrue(ItemStack.areItemStacksEqual(expected, hands.cursor));
        assertEquals(expected.getTagCompound(), hands.cursor.getTagCompound());
        assertEquals(37, hands.cursor.getItemDamage());
        assertTrue(left(reloaded, 1, 8, hands));
        assertNull(hands.cursor);
        assertTrue(ItemStack.areItemStacksEqual(expected, new SavedHotbars(file()).get(1, 8)));
        assertEquals("minecraft:diamond_sword", SavedHotbars.name(reloaded.raw(1, 8)));
    }

    @Test public void stackingSplittingAndSwappingFollowChestRules() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands);
        hands.cursor = new ItemStack(Items.arrow, 40);
        left(store, 0, 0, hands);
        hands.cursor = new ItemStack(Items.arrow, 40);
        // 同じアイテムは64個まで重ね、残りは手に残ります。
        assertTrue(left(store, 0, 0, hands));
        assertEquals(64, store.get(0, 0).stackSize); assertEquals(16, hands.cursor.stackSize);
        // 右クリックで1個ずつ置けます。
        assertTrue(right(store, 0, 1, hands));
        assertEquals(1, store.get(0, 1).stackSize); assertEquals(15, hands.cursor.stackSize);
        hands.cursor = null;
        // 何も持たずに右クリックすると半分(切り上げ)を取ります。
        assertTrue(right(store, 0, 0, hands));
        assertEquals(32, hands.cursor.stackSize); assertEquals(32, store.get(0, 0).stackSize);
        // 違うアイテムを持って押すと持ち替えます。
        hands.cursor = new ItemStack(Items.coal, 5);
        assertTrue(left(store, 0, 0, hands));
        assertEquals(Items.arrow, hands.cursor.getItem()); assertEquals(32, hands.cursor.stackSize);
        assertEquals(Items.coal, store.get(0, 0).getItem());
        // NBTの違うアイテムは重ねません。
        ItemStack named = new ItemStack(Items.coal, 1); named.setStackDisplayName("x");
        hands.cursor = named;
        assertTrue(left(store, 0, 0, hands));
        assertEquals("x", store.get(0, 0).getDisplayName()); assertEquals(5, hands.cursor.stackSize);
    }

    @Test public void shiftNumberMiddleAndDropCopyOutOfTheTab() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands);
        hands.hotbar[0] = new ItemStack(Items.arrow, 60);
        hands.hotbar[1] = new ItemStack(Items.stick, 10);
        // ホットバーのShift+クリックで保存タブへ移します(ホットバーからは無くなります)。
        assertTrue(act(store).fromHotbar(1, hands));
        assertNull(hands.hotbar[1]); assertEquals(10, store.get(0, 0).stackSize);
        // 保存タブのShift+クリックは、同じアイテムに重ねてから空きへ、複製をホットバーへ移します。
        hands.cursor = new ItemStack(Items.arrow, 10);
        left(store, 0, 1, hands);
        assertFalse(act(store).click(0, 1, 0, SavedHotbarActions.SHIFT, hands));
        assertEquals(64, hands.hotbar[0].stackSize); assertEquals(6, hands.hotbar[1].stackSize);
        assertEquals(10, store.get(0, 1).stackSize);
        // 数字キーも複製をホットバーのマスへ置きます。
        act(store).click(0, 0, 2, SavedHotbarActions.NUMBER, hands);
        assertEquals(Items.stick, hands.hotbar[2].getItem()); assertEquals(10, store.get(0, 0).stackSize);
        // 空きマスで数字キーを押すと、ホットバーのアイテムを保存タブへ移します。
        assertTrue(act(store).click(0, 2, 2, SavedHotbarActions.NUMBER, hands));
        assertNull(hands.hotbar[2]); assertEquals(Items.stick, store.get(0, 2).getItem());
        // 中クリックは最大の個数の複製を持ちます。
        assertFalse(act(store).click(0, 0, 2, SavedHotbarActions.MIDDLE, hands));
        assertEquals(64, hands.cursor.stackSize); assertEquals(10, store.get(0, 0).stackSize);
        hands.cursor = null;
        // Qキー・Ctrl+Qで落とす物も複製です。
        act(store).click(0, 0, 0, SavedHotbarActions.DROP, hands);
        act(store).click(0, 0, 1, SavedHotbarActions.DROP, hands);
        assertEquals(1, hands.dropped.get(0).stackSize); assertEquals(10, hands.dropped.get(1).stackSize);
        assertEquals(10, store.get(0, 0).stackSize);
    }

    @Test public void itemsMoveInsideTheTabButCopyWhenTakenOut() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands);
        hands.cursor = detailed(); left(store, 0, 0, hands);
        hands.cursor = new ItemStack(Items.arrow, 30); left(store, 0, 1, hands);
        // 保存タブの中では移動です。
        left(store, 0, 0, hands);
        assertFalse(store.occupied(0, 0)); assertEquals(1, act(store).carrying());
        left(store, 0, 5, hands);
        assertNull(hands.cursor); assertEquals(0, act(store).carrying());
        assertTrue(ItemStack.areItemStacksEqual(detailed(), store.get(0, 5)));
        assertFalse(act(store).settle(hands, false));
        assertFalse(store.occupied(0, 0));
        // ホットバーへ置くと(画面側では標準の処理の後にsettleを呼びます)、元のマスへ戻り複製になります。
        left(store, 0, 5, hands);
        hands.hotbar[3] = hands.cursor; hands.cursor = null;
        assertTrue(act(store).settle(hands, false));
        assertTrue(ItemStack.areItemStacksEqual(detailed(), store.get(0, 5)));
        assertTrue(ItemStack.areItemStacksEqual(detailed(), hands.hotbar[3]));
        // 右クリックで半分を持ち、ホットバーへ1個だけ置くと、その1個分だけ戻ります。
        right(store, 0, 1, hands);
        assertEquals(15, store.get(0, 1).stackSize); assertEquals(15, hands.cursor.stackSize);
        hands.cursor.stackSize--; hands.hotbar[4] = new ItemStack(Items.arrow, 1);
        act(store).settle(hands, false);
        assertEquals(16, store.get(0, 1).stackSize); assertEquals(14, act(store).carrying());
        // 残りを保存タブの別のマスへ置くと移動です。
        left(store, 0, 8, hands);
        assertEquals(14, store.get(0, 8).stackSize); assertEquals(16, store.get(0, 1).stackSize);
        // 持ち出した物をゴミ箱へ入れると、戻さずに削除します。
        left(store, 0, 8, hands);
        hands.cursor = null;
        assertFalse(act(store).settle(hands, true));
        assertFalse(store.occupied(0, 8));
        // 画面を閉じるときは、手に持っている分を元のマスへ戻します。
        left(store, 0, 1, hands);
        assertTrue(act(store).close(hands));
        assertNull(hands.cursor); assertEquals(16, new SavedHotbars(file()).get(0, 1).stackSize);
    }

    @Test public void lockedSlotsDiscardHeldItems() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands);
        hands.cursor = new ItemStack(Items.arrow, 10); left(store, 0, 0, hands);
        // 本の段の本以外のマスと、その下の段のマスは暗いマスです。右クリックは1個、左クリックはすべてを削除します。
        hands.cursor = new ItemStack(Items.apple, 5);
        assertFalse(right(store, 1, 0, hands));
        assertEquals(4, hands.cursor.stackSize);
        assertFalse(left(store, 3, 8, hands));
        assertNull(hands.cursor);
        assertEquals(1, store.size()); assertEquals(1, store.bookRow());
        // 保存タブから持ち出した分も、元のマスへ戻さずに削除します。
        left(store, 0, 0, hands);
        left(store, 2, 0, hands);
        assertNull(hands.cursor); assertEquals(0, act(store).carrying());
        assertFalse(act(store).close(hands));
        assertFalse(store.occupied(0, 0)); assertFalse(new SavedHotbars(file()).occupied(0, 0));
        // 手が空なら何もしません。本は押すと開放します。
        assertFalse(left(store, 2, 0, hands));
        assertTrue(left(store, 1, SavedHotbarActions.BOOK_COLUMN, hands));
        assertEquals(2, store.size());
    }

    @Test public void heldItemsReturnSafelyAfterTheirRowWasDeleted() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands); unlock(store, hands);
        hands.cursor = new ItemStack(Items.apple, 3); left(store, 0, 0, hands);
        hands.cursor = new ItemStack(Items.bread, 2); left(store, 1, 4, hands);
        left(store, 1, 4, hands);
        // 持ち出し中に元の段を削除しても、戻す分は他のマスへ入れて失いません。
        assertTrue(delete(store, 1, 0, hands));
        assertEquals(1, store.size());
        act(store).close(hands);
        assertNull(hands.cursor);
        assertEquals(Items.bread, store.get(0, 1).getItem()); assertEquals(2, store.get(0, 1).stackSize);
    }

    @Test public void controlRightClickDeletesTheRowAndLockedRowsIgnoreClicks() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands);
        hands.cursor = new ItemStack(Items.apple); left(store, 0, 0, hands);
        unlock(store, hands);
        hands.cursor = new ItemStack(Items.bread); left(store, 1, 3, hands);
        // まだ開放していない段には置けません(手に持っている物は削除されます)。
        hands.cursor = new ItemStack(Items.coal);
        assertFalse(left(store, 3, 0, hands));
        assertNull(hands.cursor); assertEquals(2, store.size());
        assertEquals(2, store.size());
        assertTrue(delete(store, 0, 5, hands));
        assertEquals(1, store.size());
        assertEquals(Items.bread, new SavedHotbars(file()).get(0, 3).getItem());
    }

    @Test public void longRunsOfEmptyRowsAreTrimmedWhenRowsAreDeleted() {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        // 空3段・アイテムの段・空3段の並びで、アイテムの段を消すと空の段が6段続くため4段に詰めます。
        for (int i = 0; i < 3; i++) unlock(store, hands);
        unlock(store, hands); hands.cursor = new ItemStack(Items.apple); left(store, 3, 0, hands);
        for (int i = 0; i < 3; i++) unlock(store, hands);
        hands.cursor = new ItemStack(Items.bread); left(store, 6, 0, hands);
        assertEquals(7, store.size());
        assertTrue(delete(store, 3, 1, hands));
        assertEquals(5, store.size());
        assertEquals(Items.bread, store.get(4, 0).getItem());
        // 取り出しで空になった段が続きすぎた場合も、詰めて保存します(画面を閉じるときに行います)。
        hands.cursor = null; left(store, 4, 0, hands);
        assertEquals(5, store.size());
        assertTrue(store.trimEmptyRuns()); store.commit();
        assertEquals(4, new SavedHotbars(file()).size());
    }

    @Test public void itemsFromMissingModsStayRecordedAndCannotBeMoved() throws Exception {
        SavedHotbars store = new SavedHotbars(file());
        TestHands hands = new TestHands();
        unlock(store, hands);
        hands.cursor = new ItemStack(Items.stick); left(store, 0, 0, hands);
        hands.cursor = new ItemStack(Items.feather); left(store, 0, 1, hands);
        // 別の環境で保存した、今は導入されていないMODのアイテムを模します。
        NBTTagCompound foreign = store.raw(0, 1);
        foreign.setString(SavedHotbars.NAME, "missingmod:gadget");
        foreign.setShort("id", (short) 31999);
        NBTTagCompound data = new NBTTagCompound(); data.setInteger("Energy", 42); foreign.setTag("tag", data);
        NBTTagCompound row = new NBTTagCompound();
        NBTTagList items = new NBTTagList(); items.appendTag(store.raw(0, 0)); items.appendTag(foreign);
        row.setTag(SavedHotbars.ITEMS, items);
        SavedHotbars written = writeRaw(row);
        assertNull(written.get(0, 1)); assertTrue(written.missing(0, 1));
        ItemStack[] layout = SavedHotbarTab.layout(written);
        assertEquals(Items.stick, layout[0].getItem());
        assertEquals(SavedHotbarTab.MISSING, SavedHotbarTab.marker(layout[1]));
        // 取り出しも上書きもできず、他のマスを変えても記録はそのまま残ります。
        assertFalse(left(written, 0, 1, hands));
        hands.cursor = new ItemStack(Items.coal);
        assertFalse(left(written, 0, 1, hands));
        assertNull(written.insert(new ItemStack(Items.coal, 1)));
        assertFalse(written.missing(0, 2));
        assertEquals(foreign, new SavedHotbars(written.file()).raw(0, 1));
    }

    @Test public void unreadableFileIsKeptAsideInsteadOfOverwritten() throws Exception {
        File file = file();
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), new byte[] {1, 2, 3});
        SavedHotbars store = new SavedHotbars(file);
        assertEquals(0, store.size());
        File[] broken = file.getParentFile().listFiles((dir, name) -> name.startsWith("saved_hotbars.nbt.broken-"));
        assertEquals(1, broken.length);
        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(broken[0].toPath()));
    }

    @Test public void tabsOnTheTopRowFitWithoutOverlapping() {
        int width = 195;
        int[] lefts = new int[7];
        for (int column = 0; column < 5; column++) lefts[column] = SavedHotbarScreen.tabX(false, column, width);
        lefts[5] = SavedHotbarScreen.tabX(true, 0, width);
        lefts[6] = SavedHotbarScreen.tabX(false, 5, width);
        // 保存タブは検索タブのすぐ左に置き、右端の検索タブはGUIの右端に揃えます。
        assertEquals(lefts[6] - SavedHotbarScreen.TAB_PITCH, lefts[5]);
        assertEquals(width, lefts[6] + SavedHotbarScreen.TAB_WIDTH);
        assertEquals(0, lefts[0]);
        for (int i = 1; i < lefts.length; i++) assertTrue("tab " + i, lefts[i - 1] + SavedHotbarScreen.TAB_WIDTH < lefts[i]);
    }

    @Test public void tabIsAddedOnlyWhileAttachedAndKeepsOtherIndexes() {
        CreativeTabs[] before = CreativeTabs.creativeTabArray.clone();
        SavedHotbars store = new SavedHotbars(file());
        SavedHotbarTab tab = SavedHotbarTab.attach(store);
        assertEquals(before.length, tab.getTabIndex());
        assertSame(tab, SavedHotbarTab.attach(store));
        assertEquals(before.length + 1, CreativeTabs.creativeTabArray.length);
        SavedHotbarTab.detach();
        assertArrayEquals(before, CreativeTabs.creativeTabArray);
    }

    private SavedHotbars writeRaw(NBTTagCompound row) throws Exception {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagList rows = new NBTTagList(); rows.appendTag(row); root.setTag(SavedHotbars.ROWS, rows);
        File file = new File(temporary.getRoot(), "raw.nbt");
        try (java.io.OutputStream output = new java.io.FileOutputStream(file)) { net.minecraft.nbt.CompressedStreamTools.writeCompressed(root, output); }
        return new SavedHotbars(file);
    }
}
