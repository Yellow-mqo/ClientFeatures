package jp.yellowmqo.clientfeatures.core;

import java.util.Properties;

public final class Appearance {
    public final String logo;
    public final String forge;
    private final int[] memory;
    public Appearance(String logo, String forge, int[] memory) {
        if (memory.length != 3) throw new IllegalArgumentException("メモリ表示の色は3個必要です");
        this.logo = logo.trim(); this.forge = forge.trim(); this.memory = memory.clone();
    }
    public static Appearance defaults() { return new Appearance("", "", new int[] {0x78CB34, 0xE6E84A, 0xE42F2F}); }
    public int[] memory() { return memory.clone(); }
    public int memoryColor(int original) {
        int[] source = {0x78CB34, 0xE6E84A, 0xE42F2F};
        for (int i = 0; i < source.length; i++) if (original == source[i]) return memory[i];
        return original;
    }
    public static Appearance read(Properties properties) {
        int[] colors = defaults().memory();
        for (int i = 0; i < colors.length; i++) {
            try { colors[i] = Theme.parseColor(properties.getProperty("dawncanvas.memory." + i, Theme.hex(colors[i]))); }
            catch (IllegalArgumentException ignored) { /* 不正な項目だけ既定色に戻します。 */ }
        }
        return new Appearance(properties.getProperty("dawncanvas.logo", ""), properties.getProperty("dawncanvas.forge", ""), colors);
    }
    public void write(Properties properties) {
        properties.setProperty("dawncanvas.logo", logo);
        properties.setProperty("dawncanvas.forge", forge);
        for (int i = 0; i < memory.length; i++) properties.setProperty("dawncanvas.memory." + i, "0x" + Theme.hex(memory[i]));
    }
}
