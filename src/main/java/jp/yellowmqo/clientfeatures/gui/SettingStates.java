package jp.yellowmqo.clientfeatures.gui;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.FontRenderer;

// 各画面の編集値と、開いた時点または最後に適用した値を比較します。
public final class SettingStates {
    public static final int DEFAULTS = 9000, RESTORE = 9001, APPLY = 9002;
    public static final int STATUS_INSET = 10;
    private final List<Entry<?>> entries = new ArrayList<Entry<?>>();
    private final Set<Integer> manualResets = new HashSet<Integer>();
    private final Set<Integer> hiddenStatuses = new HashSet<Integer>();
    private final Map<Integer, Set<Integer>> groups = new HashMap<Integer, Set<Integer>>();
    public <T> void track(int id, Supplier<T> read, Consumer<T> write, T defaults) {
        entries.add(new Entry<T>(id, read, write, defaults));
    }
    public void defaults() { for (Entry<?> entry : entries) entry.defaults(); }
    public boolean isDefault() { for (Entry<?> entry : entries) if (!Objects.equals(entry.read.get(), entry.defaults)) return false; return true; }
    public void defaults(int id) { for (Entry<?> entry : entries) if (matches(id, entry.id)) entry.defaults(); }
    public boolean isDefault(int id) { for (Entry<?> entry : entries) if (matches(id, entry.id) && !Objects.equals(entry.read.get(), entry.defaults)) return false; return true; }
    // 保存用のキーを維持しながら、復元ボタンと未保存マークを共有します。
    public void group(int... ids) {
        Set<Integer> members = new HashSet<Integer>();
        for (int id : ids) members.add(id);
        for (int id : ids) groups.put(id, members);
    }
    private boolean matches(int control, int entry) { return control == entry || groups.containsKey(control) && groups.get(control).contains(entry); }
    public void manualResets(int... ids) { for (int id : ids) manualResets.add(id); }
    public void hideStatuses(int... ids) { for (int id : ids) hiddenStatuses.add(id); }
    public void restore() { for (Entry<?> entry : entries) entry.restore(); }
    public void applied() { for (Entry<?> entry : entries) entry.applied(); }
    public void applied(int id) { for (Entry<?> entry : entries) if (entry.id == id) entry.applied(); }
    void applied(String key) { visitValues((name, entry) -> { if (name.equals(key)) entry.applied(); }); }
    void write(String key, Object value) { visitValues((name, entry) -> { if (name.equals(key)) entry.writeValue(value); }); }
    void saved(String key, Object value) { visitValues((name, entry) -> { if (name.equals(key)) entry.saveValue(value); }); }
    public Map<String, Object> savedValues() {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        visitValues((name, entry) -> values.put(name, entry.saved));
        return values;
    }
    public Map<String, Object> defaultValues() {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        visitValues((name, entry) -> values.put(name, entry.defaults));
        return values;
    }
    private void visitValues(BiConsumer<String, Entry<?>> visitor) {
        Map<Integer, Integer> indices = new HashMap<Integer, Integer>();
        for (Entry<?> entry : entries) {
            int index = indices.containsKey(entry.id) ? indices.get(entry.id) : 0;
            visitor.accept(entry.id + ":" + index, entry); indices.put(entry.id, index + 1);
        }
    }
    public boolean dirty() { for (Entry<?> entry : entries) if (entry.state() == 2) return true; return false; }
    Map<String, Object> values() {
        Map<String, Object> values = new LinkedHashMap<String, Object>(); Map<Integer, Integer> indices = new HashMap<Integer, Integer>();
        for (Entry<?> entry : entries) {
            int index = indices.containsKey(entry.id) ? indices.get(entry.id) : 0;
            values.put(entry.id + ":" + index, entry.read.get()); indices.put(entry.id, index + 1);
        }
        return values;
    }
    public int status(int id) { int state = 0; for (Entry<?> entry : entries) if (matches(id, entry.id)) state = Math.max(state, entry.state()); return state; }
    public boolean showsPending(int id) {
        return !hiddenStatuses.contains(id) && entries.stream()
            .anyMatch(entry -> !hiddenStatuses.contains(entry.id) && matches(id, entry.id) && entry.state() == 2);
    }
    public boolean showsPending() {
        return entries.stream().anyMatch(entry -> !hiddenStatuses.contains(entry.id) && entry.state() == 2);
    }
    @SuppressWarnings("unchecked") public void install(List buttons, int width, int height, int done, int cancel, boolean apply, int... removed) {
        Set<Integer> remove = new HashSet<Integer>(); for (int id : removed) remove.add(id);
        for (Iterator<?> iterator = buttons.iterator(); iterator.hasNext();) if (remove.contains(((GuiButton) iterator.next()).id)) iterator.remove();
        int left = SettingsViewport.panelLeft(width), panel = SettingsViewport.panelRight(width) - left;
        int column = (panel - 10) / 2, third = (panel - 30) / 3;
        for (Object value : buttons) {
            GuiButton button = (GuiButton) value;
            if (button.id == done || button.id == cancel) {
                button.yPosition = height - 28; button.width = apply ? third : column - 10;
                button.xPosition = button.id == cancel ? left + panel - button.width : left + 10;
            }
            if (has(button.id)) { button.xPosition += STATUS_INSET; button.width -= STATUS_INSET; }
        }
        List<GuiButton> resets = new ArrayList<GuiButton>();
        for (Object value : buttons) {
            GuiButton button = (GuiButton) value;
            if (has(button.id) && !manualResets.contains(button.id)) {
                button.width -= 24;
                resets.add(new SettingResetButton(button.id, button.xPosition + button.width + 4, button.yPosition, button.height));
            }
        }
        buttons.addAll(resets);
        buttons.add(new GuiButton(DEFAULTS, left + 10, height - 52, column - 10, 20, "すべて既定値へ戻す"));
        buttons.add(new GuiButton(RESTORE, left + panel - (column - 10), height - 52, column - 10, 20, "未保存の変更を戻す"));
        if (apply) buttons.add(new GuiButton(APPLY, left + 10 + (panel - 10 - third) / 2, height - 28, third, 20, "適用"));
        update(buttons);
    }
    public void update(List<?> buttons) {
        for (Object value : buttons) {
            GuiButton button = (GuiButton) value;
            if (button.id == DEFAULTS) button.enabled = !isDefault();
            if (button.id == RESTORE || button.id == APPLY) button.enabled = dirty();
        }
    }
    public void draw(List<?> buttons, FontRenderer font, int width, int height) {
        int y = height - 63;
        String first = "未保存";
        int left = (width - font.getStringWidth(first) - 10) / 2;
        if (showsPending()) {
            icon(left, y + 1, 2); font.drawString(first, left + 10, y, 0xDDDDDD);
        }
        for (Object value : buttons) {
            GuiButton button = (GuiButton) value;
            if (button.visible && showsPending(button.id))
                icon(button.xPosition - 9, button.yPosition + (button.height - 6) / 2, 2);
        }
    }
    private boolean has(int id) { for (Entry<?> entry : entries) if (entry.id == id) return true; return false; }
    public static void icon(int x, int y, int state) {
        if (state == 2) {
            Gui.drawRect(x + 2, y, x + 4, y + 6, 0xFFFFC857); Gui.drawRect(x + 1, y + 1, x + 5, y + 5, 0xFFFFC857); Gui.drawRect(x, y + 2, x + 6, y + 4, 0xFFFFC857);
        }
    }
    private static final class Entry<T> {
        final int id; final Supplier<T> read; final Consumer<T> write; final T defaults; T saved;
        Entry(int id, Supplier<T> read, Consumer<T> write, T defaults) { this.id = id; this.read = read; this.write = write; this.defaults = defaults; saved = read.get(); }
        int state() { T current = read.get(); return !Objects.equals(current, saved) ? 2 : !Objects.equals(current, defaults) ? 1 : 0; }
        void defaults() { write.accept(defaults); }
        void restore() { write.accept(saved); }
        void applied() { saved = read.get(); }
        @SuppressWarnings("unchecked") void writeValue(Object value) { write.accept((T) value); }
        @SuppressWarnings("unchecked") void saveValue(Object value) { saved = (T) value; }
    }
}
