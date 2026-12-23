package jp.yellowmqo.clientfeatures.utilities;

import net.minecraft.item.ItemStack;

/**
 * 保存タブのマスを押したときの処理です。保存タブの中ではチェストと同じく、アイテムを持って運んで移動します。
 * 保存タブから持ち上げたアイテムは元のマスを覚えておき(持ち出し中)、ホットバー・インベントリなど保存タブの外へ置いた分や、
 * 画面の外へ落とした分は元のマスへ戻します。つまり保存タブの外へは複製として持ち出し、保存したアイテムは減りません。
 * 保存タブの別のマスへ置いた分は移動として扱い、戻しません。インベントリタブのゴミ箱へ入れた分は削除として扱います。
 */
final class SavedHotbarActions {
    /** 本を置く列(段の中央)です。 */
    static final int BOOK_COLUMN = SavedHotbars.SLOTS / 2;
    // GuiContainerから渡される操作の種類です。
    static final int CLICK = 0, SHIFT = 1, NUMBER = 2, MIDDLE = 3, DROP = 4;

    /** 手に持っている物とホットバーを、画面とテストのどちらからでも扱えるようにします。 */
    interface Hands {
        ItemStack cursor();
        void setCursor(ItemStack stack);
        ItemStack hotbar(int slot);
        void setHotbar(int slot, ItemStack stack);
        void drop(ItemStack stack);
    }

    private final SavedHotbars store;
    // 持ち出し中のアイテムの元の段(目印)・列と、手に持っている物のうち保存タブから来た個数です。
    private Object carryRow;
    private int carryColumn;
    private ItemStack carryItem;
    private int carryCount;

    SavedHotbarActions(SavedHotbars store) { this.store = store; }

    /** 保存タブから持ち出し中の個数です。 */
    int carrying() { return carryItem == null ? 0 : carryCount; }

    /**
     * 段rowの列columnを押したときの処理です。保存した内容が変わればtrueを返し、記録をファイルへ書きます。
     * Shift+右クリックはアイテムのあるマスならそのアイテムを、空きマスなら段を中身ごと削除します。本は押すと次の段を開放します。まだ開放していない段は操作できません。
     */
    boolean click(int row, int column, int button, int type, Hands hands) {
        if (row < 0 || column < 0 || column >= SavedHotbars.SLOTS) return false;
        if (button == 1 && type == SHIFT && row < store.size()) {
            // アイテムのあるマスではそのアイテムだけを、空きマスでは段を中身ごと削除します。
            if (store.occupied(row, column)) { store.put(row, column, null); store.commit(); }
            else store.remove(row);
            return true;
        }
        if (row >= store.size() && !(row == store.bookRow() && column == BOOK_COLUMN)) {
            // まだ開放していない(暗い)マスは、手に持っている物を捨てる場所にします。左クリックはすべて、右クリックは1個を削除します。
            // 保存タブから持ち出した分も元のマスへ戻さずに削除します。保存した内容は変わりません。
            ItemStack held = hands.cursor();
            if (type != CLICK || held == null) return false;
            if (button == 0) held.stackSize = 0; else held.stackSize--;
            hands.setCursor(held.stackSize > 0 ? held : null);
            placed(hands);
            return false;
        }
        if (row == store.bookRow()) return column == BOOK_COLUMN && type == CLICK && store.unlock();
        if (row >= store.size() || store.missing(row, column)) return false;
        ItemStack stored = store.get(row, column), held = hands.cursor();
        boolean changed;
        switch (type) {
            case CLICK: changed = button == 0 ? leftClick(row, column, stored, held, hands) : rightClick(row, column, stored, held, hands); break;
            case SHIFT:
                // 保存タブの外へは複製として移すため、保存した内容は変えません。
                if (stored != null) toHotbar(stored, hands);
                return false;
            case NUMBER:
                if (button < 0 || button >= SavedHotbars.SLOTS) return false;
                if (stored != null) { hands.setHotbar(button, stored); return false; }
                ItemStack moved = hands.hotbar(button);
                if (moved == null) return false;
                // 空きマスでは、ホットバーのアイテムを保存タブへ移します。
                hands.setHotbar(button, null);
                store.put(row, column, moved);
                changed = true; break;
            case MIDDLE:
                // クリエイティブモードの中クリックと同じく、最大の個数の複製を持ちます。
                if (held == null && stored != null) { stored.stackSize = stored.getMaxStackSize(); hands.setCursor(stored); }
                return false;
            case DROP:
                // 落とす物も保存タブの外へ出る複製です。
                if (stored != null) hands.drop(stored.splitStack(button == 0 ? 1 : stored.stackSize));
                return false;
            default: return false;
        }
        if (changed) store.commit();
        return changed;
    }

    /** 左クリック: 取る・置く・重ねる・持ち替え、のチェストと同じ操作です。 */
    private boolean leftClick(int row, int column, ItemStack stored, ItemStack held, Hands hands) {
        if (stored == null && held == null) return false;
        if (held == null) { hands.setCursor(stored); store.put(row, column, null); lift(row, column, stored, stored.stackSize); return true; }
        if (stored == null) { store.put(row, column, held); hands.setCursor(null); placed(hands); return true; }
        if (SavedHotbars.stackable(stored, held)) {
            int moved = Math.min(held.stackSize, stored.getMaxStackSize() - stored.stackSize);
            if (moved <= 0) return false;
            stored.stackSize += moved; held.stackSize -= moved;
            store.put(row, column, stored); hands.setCursor(held.stackSize > 0 ? held : null);
            placed(hands);
            return true;
        }
        // 持ち替えでは、持っていた物をこのマスへ移し、このマスの物を新しく持ち出します。
        store.put(row, column, held); hands.setCursor(stored); lift(row, column, stored, stored.stackSize);
        return true;
    }

    /** 右クリック: 半分を取る・1個置く・1個重ねる・持ち替え、のチェストと同じ操作です。 */
    private boolean rightClick(int row, int column, ItemStack stored, ItemStack held, Hands hands) {
        if (stored == null && held == null) return false;
        if (held == null) {
            ItemStack half = stored.splitStack((stored.stackSize + 1) / 2);
            hands.setCursor(half); store.put(row, column, stored); lift(row, column, half, half.stackSize);
            return true;
        }
        if (stored == null) {
            store.put(row, column, held.splitStack(1)); hands.setCursor(held.stackSize > 0 ? held : null);
            placed(hands);
            return true;
        }
        if (SavedHotbars.stackable(stored, held)) {
            if (stored.stackSize >= stored.getMaxStackSize()) return false;
            stored.stackSize++; held.stackSize--;
            store.put(row, column, stored); hands.setCursor(held.stackSize > 0 ? held : null);
            placed(hands);
            return true;
        }
        store.put(row, column, held); hands.setCursor(stored); lift(row, column, stored, stored.stackSize);
        return true;
    }

    private void lift(int row, int column, ItemStack stack, int count) {
        carryRow = store.token(row); carryColumn = column; carryCount = count;
        carryItem = stack.copy(); carryItem.stackSize = 1;
    }

    /** 保存タブのマスへ置いた分は移動なので、戻さずに持ち出し中の個数だけ減らします。 */
    private void placed(Hands hands) {
        if (carryItem == null) return;
        carryCount = Math.min(carryCount, inCursor(hands.cursor()));
        if (carryCount <= 0) clearCarry();
    }

    private int inCursor(ItemStack cursor) { return cursor != null && sameStack(carryItem, cursor) ? cursor.stackSize : 0; }
    /** 重ねられないアイテム(道具など)も含めて、種類・耐久値・NBTが同じ物かどうかです。 */
    private static boolean sameStack(ItemStack a, ItemStack b) {
        return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage() && ItemStack.areItemStackTagsEqual(a, b);
    }

    /**
     * 保存タブの外での操作(ホットバー・インベントリのマス、画面の外への投げ捨てなど)の後に呼びます。
     * 手から離れた持ち出し中の分を、元のマスへ戻します。discardedがtrue(ゴミ箱)なら戻しません。保存した内容が変わればtrueです。
     */
    boolean settle(Hands hands, boolean discarded) {
        if (carryItem == null) return false;
        int remaining = Math.min(carryCount, inCursor(hands.cursor())), left = carryCount - remaining;
        carryCount = remaining;
        ItemStack item = carryItem;
        Object row = carryRow;
        int column = carryColumn;
        if (carryCount <= 0) clearCarry();
        if (left <= 0 || discarded) return false;
        ItemStack back = item.copy(); back.stackSize = left;
        store.giveBack(row, column, back);
        store.commit();
        return true;
    }

    /** 画面を閉じるときに、持ち出し中の分をすべて元のマスへ戻します。手に持っている分はその個数だけ手から除きます。保存した内容が変わればtrueです。 */
    boolean close(Hands hands) {
        if (carryItem == null) return false;
        ItemStack cursor = hands.cursor();
        int inHand = Math.min(carryCount, inCursor(cursor));
        if (inHand > 0) {
            cursor.stackSize -= inHand;
            hands.setCursor(cursor.stackSize > 0 ? cursor : null);
        }
        ItemStack back = carryItem.copy(); back.stackSize = carryCount;
        Object row = carryRow;
        int column = carryColumn;
        clearCarry();
        store.giveBack(row, column, back);
        store.commit();
        return true;
    }

    private void clearCarry() { carryItem = null; carryRow = null; carryCount = 0; }

    /** Shift+クリックでホットバーへ複製を移します。同じアイテムに重ねてから空きへ置きます。 */
    static void toHotbar(ItemStack stack, Hands hands) {
        for (int slot = 0; slot < SavedHotbars.SLOTS && stack.stackSize > 0; slot++) {
            ItemStack target = hands.hotbar(slot);
            if (target == null || !SavedHotbars.stackable(target, stack)) continue;
            int moved = Math.min(stack.stackSize, target.getMaxStackSize() - target.stackSize);
            if (moved <= 0) continue;
            target.stackSize += moved; stack.stackSize -= moved;
            hands.setHotbar(slot, target);
        }
        for (int slot = 0; slot < SavedHotbars.SLOTS && stack.stackSize > 0; slot++) {
            if (hands.hotbar(slot) != null) continue;
            hands.setHotbar(slot, stack.copy());
            stack.stackSize = 0;
        }
    }

    /** ホットバーのマスをShift+クリックしたときに、保存タブへ移します。変更があればtrueです。 */
    boolean fromHotbar(int slot, Hands hands) {
        ItemStack stack = hands.hotbar(slot);
        if (stack == null) return false;
        ItemStack rest = store.insert(stack);
        if (rest != null && rest.stackSize == stack.stackSize) return false;
        hands.setHotbar(slot, rest);
        store.commit();
        return true;
    }
}
