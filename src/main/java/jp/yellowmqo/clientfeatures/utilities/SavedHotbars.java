package jp.yellowmqo.clientfeatures.utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 保存タブのアイテムを、起動構成(ゲームフォルダー)ごとのファイルに記録します。ワールドやサーバーには依存しません。
 * 開放した段ごとに9マスを持ち、各マスは置いたときのNBTをそのまま保持します。触れていないマスは読み込みや保存で書き直しません。
 * アイテムは登録名で記録するため、ワールドごとに変わる数値IDに影響されず、導入されていないMODのアイテムも記録を残したまま次に使える環境で表示します。
 */
public final class SavedHotbars {
    public static final int SLOTS = 9;
    /** アイテムのない段は、続けてこの数までしか置けません。 */
    public static final int MAX_EMPTY_RUN = 4;
    static final int VERSION = 2;
    static final String ROWS = "Rows", ITEMS = "Items", SLOT = "Slot", NAME = "Name", SIZE = "Size";
    private static final Logger LOG = LogManager.getLogger("ClientFeatures/SavedHotbars");
    private static SavedHotbars current;
    private final File file;
    // 各段の9マスです。空きはnull、要素は保存した形式の記録です。
    private final List<NBTTagCompound[]> rows = new ArrayList<NBTTagCompound[]>();

    public SavedHotbars(File file) {
        this.file = file;
        load();
        if (trimEmptyRuns()) commit();
    }

    /** 起動構成の設定フォルダー(config/clientfeatures)にある記録です。初めて使うときに読み込みます。 */
    public static synchronized SavedHotbars current() {
        File destination = new File(jp.yellowmqo.clientfeatures.core.ConfigLayout.directory(
            new File(net.minecraft.client.Minecraft.getMinecraft().mcDataDir, "config")), "saved_hotbars.nbt");
        if (current == null || !current.file.equals(destination)) current = new SavedHotbars(destination);
        return current;
    }

    public File file() { return file; }
    /** 開放した段の数です。 */
    public synchronized int size() { return rows.size(); }

    /** マスの記録の複製です。空きならnullです。 */
    public synchronized NBTTagCompound raw(int row, int column) {
        NBTTagCompound item = rows.get(row)[column];
        return item == null ? null : (NBTTagCompound) item.copy();
    }
    /** マスのアイテムを、記録から作った新しい物で返します。空きや、今の環境にないアイテムならnullです。 */
    public synchronized ItemStack get(int row, int column) {
        NBTTagCompound item = rows.get(row)[column];
        return item == null ? null : decode(item);
    }
    /** 記録はあるが、今の環境にないMODのアイテムかどうかです。このマスは削除以外の操作をしません。 */
    public synchronized boolean missing(int row, int column) {
        NBTTagCompound item = rows.get(row)[column];
        return item != null && resolve(item) == null;
    }
    public synchronized boolean occupied(int row, int column) { return rows.get(row)[column] != null; }

    /** マスにアイテムを置きます(nullで空き)。置いた物の複製を記録するため、呼び出し側が後で変えても記録は変わりません。保存はcommitで行います。 */
    public synchronized void put(int row, int column, ItemStack stack) {
        rows.get(row)[column] = stack == null || stack.getItem() == null || stack.stackSize <= 0 ? null : encode(stack, column);
    }

    public synchronized boolean emptyRow(int row) {
        for (NBTTagCompound item : rows.get(row)) if (item != null) return false;
        return true;
    }
    /** 末尾から続くアイテムのない段の数です。 */
    public synchronized int trailingEmptyRows() {
        int count = 0;
        for (int row = rows.size() - 1; row >= 0 && emptyRow(row); row--) count++;
        return count;
    }
    /** 次の段を開放できるかです。アイテムのない段が末尾にMAX_EMPTY_RUN段続いている間は開放しません。 */
    public synchronized boolean canUnlock() { return trailingEmptyRows() < MAX_EMPTY_RUN; }
    /** 本を表示する段です。開放できないときは-1です。本は常に1つだけ、開放した段の次に置きます。 */
    public synchronized int bookRow() { return canUnlock() ? rows.size() : -1; }

    /** 空の段を末尾に開放します。 */
    public synchronized boolean unlock() {
        if (!canUnlock()) return false;
        rows.add(new NBTTagCompound[SLOTS]);
        commit();
        return true;
    }

    /** 段を中のアイテムごと削除し、後ろの段を詰めます。詰めた結果アイテムのない段が続きすぎる場合は、その分も除きます。 */
    public synchronized void remove(int row) {
        rows.remove(row);
        trimEmptyRuns();
        commit();
    }

    /** アイテムのない段がMAX_EMPTY_RUNより多く続く箇所を、MAX_EMPTY_RUN段に詰めます。変えたらtrueです。 */
    public synchronized boolean trimEmptyRuns() {
        boolean changed = false;
        int run = 0;
        for (int row = 0; row < rows.size(); row++) {
            if (!emptyRow(row)) { run = 0; continue; }
            if (++run > MAX_EMPTY_RUN) { rows.remove(row--); run--; changed = true; }
        }
        return changed;
    }

    /**
     * アイテムを開放済みの段へ入れます。同じアイテムの重ねられるマスへ先に足し、残りを最初の空きマスへ置きます。
     * 入りきらなかった残りを返します(すべて入ればnull)。
     */
    public synchronized ItemStack insert(ItemStack stack) {
        if (stack == null) return null;
        ItemStack rest = stack.copy();
        for (int row = 0; row < rows.size() && rest.stackSize > 0; row++) for (int column = 0; column < SLOTS && rest.stackSize > 0; column++) {
            ItemStack stored = get(row, column);
            if (stored == null || !stackable(stored, rest)) continue;
            int moved = Math.min(rest.stackSize, stored.getMaxStackSize() - stored.stackSize);
            if (moved <= 0) continue;
            stored.stackSize += moved; rest.stackSize -= moved;
            put(row, column, stored);
        }
        for (int row = 0; row < rows.size() && rest.stackSize > 0; row++) for (int column = 0; column < SLOTS && rest.stackSize > 0; column++) {
            if (occupied(row, column)) continue;
            put(row, column, rest);
            rest.stackSize = 0;
        }
        return rest.stackSize > 0 ? rest : null;
    }

    /** 段を見分ける目印です。段の削除や詰め直しで番号が変わっても、同じ段を探せます。 */
    synchronized Object token(int row) { return rows.get(row); }
    /** 目印の段の今の番号です。削除された段なら-1です。 */
    synchronized int find(Object token) {
        for (int row = 0; row < rows.size(); row++) if (rows.get(row) == token) return row;
        return -1;
    }

    /**
     * 持ち出したアイテムを元のマスへ戻します。元のマスが空きか同じアイテムならそこへ重ね、入りきらない分や元の段が無い場合は
     * 他のマスへ入れます。それでも入らない分は新しい段を開放して入れ、アイテムを失わないようにします。
     */
    synchronized void giveBack(Object token, int column, ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return;
        ItemStack rest = stack.copy();
        int row = find(token);
        if (row >= 0 && !missing(row, column)) {
            ItemStack stored = get(row, column);
            if (stored == null) { put(row, column, rest); rest = null; }
            else if (stackable(stored, rest)) {
                // 元のマスから持ち出した分なので、最大の個数を超えても元の個数まで戻します。
                stored.stackSize += rest.stackSize; rest = null;
                put(row, column, stored);
            }
        }
        rest = insert(rest);
        while (rest != null) {
            rows.add(new NBTTagCompound[SLOTS]);
            rest = insert(rest);
        }
    }

    /** 重ねられる同じアイテム(種類・耐久値・NBTが一致)かどうかです。 */
    public static boolean stackable(ItemStack a, ItemStack b) {
        return a != null && b != null && a.getItem() == b.getItem() && a.isStackable()
            && (!a.getHasSubtypes() || a.getItemDamage() == b.getItemDamage()) && ItemStack.areItemStackTagsEqual(a, b);
    }

    /** 記録をファイルへ書きます。書けなかった場合も記録はメモリに残り、次の変更で書き直します。 */
    public synchronized boolean commit() {
        try { save(); return true; }
        catch (IOException exception) { LOG.warn("保存タブの記録を書き込めませんでした", exception); return false; }
    }

    /**
     * 1マス分を記録します。標準の形式(id・Count・Damage・tag)に加えて、登録名と個数を別に持ちます。
     * 標準のCountは-128から127までしか表せないため、個数はSizeで復元します。tagは複製して保持します。
     */
    static NBTTagCompound encode(ItemStack stack, int slot) {
        NBTTagCompound item = new NBTTagCompound();
        stack.writeToNBT(item);
        if (stack.getTagCompound() != null) item.setTag("tag", stack.getTagCompound().copy());
        item.setByte(SLOT, (byte) slot);
        Object name = Item.itemRegistry.getNameForObject(stack.getItem());
        item.setString(NAME, name == null ? "" : name.toString());
        item.setInteger(SIZE, stack.stackSize);
        return item;
    }

    /** 記録からアイテムを作ります。登録名が今の環境にない場合はnullを返し、記録はそのまま残します。 */
    public static ItemStack decode(NBTTagCompound item) {
        Item type = resolve(item);
        if (type == null) return null;
        int size = item.hasKey(SIZE, 3) ? item.getInteger(SIZE) : item.getByte("Count");
        ItemStack stack = new ItemStack(type, size, item.getShort("Damage"));
        if (item.hasKey("tag", 10)) stack.setTagCompound((NBTTagCompound) item.getCompoundTag("tag").copy());
        return stack;
    }

    static Item resolve(NBTTagCompound item) {
        String name = item.getString(NAME);
        // 登録名がない古い形式だけ、数値IDで探します。
        Object found = name.isEmpty() ? Item.getItemById(item.getShort("id")) : Item.itemRegistry.getObject(name);
        return found instanceof Item ? (Item) found : null;
    }

    public static String name(NBTTagCompound item) { return item.getString(NAME); }

    private void load() {
        rows.clear();
        if (!file.isFile()) return;
        try (InputStream input = new FileInputStream(file)) {
            NBTTagList list = CompressedStreamTools.readCompressed(input).getTagList(ROWS, 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound[] row = new NBTTagCompound[SLOTS];
                NBTTagList items = list.getCompoundTagAt(i).getTagList(ITEMS, 10);
                for (int j = 0; j < items.tagCount(); j++) {
                    NBTTagCompound item = items.getCompoundTagAt(j);
                    int slot = item.getByte(SLOT);
                    if (slot >= 0 && slot < SLOTS) row[slot] = item;
                }
                rows.add(row);
            }
        } catch (IOException | RuntimeException exception) {
            // 読めない記録は上書きせず、別名で残してから空の状態で始めます。
            rows.clear();
            File broken = new File(file.getParentFile(), file.getName() + ".broken-" + System.currentTimeMillis());
            LOG.warn("保存タブの記録を読み込めないため、{}へ退避します", broken.getName(), exception);
            if (!file.renameTo(broken)) LOG.warn("読み込めない記録を退避できませんでした");
        }
    }

    private void save() throws IOException {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("Version", VERSION);
        NBTTagList list = new NBTTagList();
        for (NBTTagCompound[] row : rows) {
            NBTTagList items = new NBTTagList();
            for (NBTTagCompound item : row) if (item != null) items.appendTag(item.copy());
            NBTTagCompound entry = new NBTTagCompound();
            entry.setTag(ITEMS, items);
            list.appendTag(entry);
        }
        root.setTag(ROWS, list);
        File directory = file.getAbsoluteFile().getParentFile();
        Files.createDirectories(directory.toPath());
        // 書き込み中に終了しても前の記録が残るよう、一時ファイルに書いてから置き換えます。
        File temporary = new File(directory, file.getName() + ".tmp");
        try (OutputStream output = new FileOutputStream(temporary)) { CompressedStreamTools.writeCompressed(root, output); }
        try { Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (IOException atomic) { Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING); }
    }
}
