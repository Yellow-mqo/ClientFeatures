package jp.yellowmqo.clientfeatures.render;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import jp.yellowmqo.clientfeatures.utilities.Utilities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

public final class BrightnessBoost {
    public static final String TITLE = "Brightness Boost";
    private static final String SECTION = "utilities.brightnessBoost";
    private static final String KEY_ENABLED = SECTION + ".enabled";
    private static final String KEY_MODE = SECTION + ".mode";
    public enum Mode { GAMMA, NIGHT_VISION }

    // 初期設定では無効にします。
    public static final boolean DEFAULT_ENABLED = false;
    public static final Mode DEFAULT_MODE = Mode.GAMMA;
    private static boolean enabled = DEFAULT_ENABLED, active;
    private static Mode mode = DEFAULT_MODE;
    private static final KeyBinding KEY = new KeyBinding("key.clientfeatures.brightnessboost", Keyboard.KEY_NONE,
        "key.categories.clientfeatures");
    private static final Field LIGHTMAP = field(EntityRenderer.class, "lightmapUpdateNeeded", "field_78536_aa");
    private static final Field LEFT = field(GuiContainer.class, "guiLeft", "field_147003_i");
    private static final Field TOP = field(GuiContainer.class, "guiTop", "field_147009_r");
    private static final Field WIDTH = field(GuiContainer.class, "xSize", "field_146999_f");
    private static final int EFFECT_OFFSET = 124;
    private static final ResourceLocation INVENTORY_TEXTURE = new ResourceLocation("textures/gui/container/inventory.png");

    public void registerKey() { ClientRegistry.registerKeyBinding(KEY); }
    public static int keyCode() { return KEY.getKeyCode(); }
    public static boolean enabled() { return enabled; }
    public static Mode mode() { return mode; }
    public static void load() {
        Mode saved = DEFAULT_MODE;
        try { saved = Mode.valueOf(UnifiedConfig.snapshot().getProperty(KEY_MODE, "")); }
        catch (IllegalArgumentException ignored) {}
        setRuntimeMode(saved);
        setRuntimeEnabled(UnifiedConfig.bool(KEY_ENABLED, DEFAULT_ENABLED));
    }
    public static void set(boolean enabled, Mode mode) {
        save(enabled, mode);
        setRuntimeMode(mode);
        setRuntimeEnabled(enabled);
    }
    /** Utilities全体と明るさ補正の両方が有効なときだけ、キーで切り替えられます。 */
    public static boolean available() { return enabled && Utilities.enabled(); }
    private static void save(boolean enabled, Mode mode) {
        Properties values = new Properties();
        values.setProperty(KEY_ENABLED, Boolean.toString(enabled));
        values.setProperty(KEY_MODE, mode.name());
        UnifiedConfig.save(SECTION, values);
    }
    private static void setRuntimeMode(Mode value) {
        if (mode == value) return;
        mode = value;
        if (active) invalidateLightmap();
    }
    private static void setRuntimeEnabled(boolean value) {
        enabled = value;
        if (!enabled && active) toggle(false);
    }
    public static float renderGamma(float original) { return active && mode == Mode.GAMMA ? Math.max(20F, original) : original; }
    public static boolean renderNightVisionActive(boolean original) { return original || nightVisionBoost(); }
    public static boolean nightVisionBoost() { return active && mode == Mode.NIGHT_VISION; }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        boolean pressed = KEY.isPressed();
        while (KEY.isPressed()) {}
        if (mc.theWorld == null || !available()) {
            if (active) toggle(false);
        } else if (pressed && mc.currentScreen == null) toggle(!active);
    }

    private static void toggle(boolean value) {
        active = value;
        invalidateLightmap();
    }

    private static void invalidateLightmap() {
        EntityRenderer renderer = Minecraft.getMinecraft().entityRenderer;
        if (LIGHTMAP == null || renderer == null) return;
        try { LIGHTMAP.setBoolean(renderer, true); }
        catch (IllegalAccessException ignored) {}
    }

    private static boolean showsInventoryEffect(Object gui) {
        return active && LEFT != null && TOP != null && (gui instanceof GuiInventory || gui instanceof GuiContainerCreative);
    }

    public static boolean inventoryEffectsEmpty(Collection<?> effects, Object gui) {
        return effects.isEmpty() && !showsInventoryEffect(gui);
    }

    public static int inventoryEffectCount(Collection<?> effects, Object gui) {
        return effects.size() + (showsInventoryEffect(gui) ? 1 : 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void positionInventoryEffect(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (!showsInventoryEffect(event.gui) || WIDTH == null) return;
        try {
            int left = LEFT.getInt(event.gui);
            int minLeft = Math.min(EFFECT_OFFSET, event.gui.width - WIDTH.getInt(event.gui));
            if (left < minLeft) LEFT.setInt(event.gui, minLeft);
        } catch (IllegalAccessException ignored) {}
    }

    @SubscribeEvent
    public void drawInventoryEffect(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!showsInventoryEffect(event.gui)) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        try {
            // ポーション一覧が空でも、インベントリの描画後に明るさ補正の行を追加します。
            int potions = mc.thePlayer.getActivePotionEffects().size();
            int step = potions >= 5 ? 132 / potions : 33;
            int x = Math.max(0, LEFT.getInt(event.gui) - EFFECT_OFFSET);
            int y = TOP.getInt(event.gui) + step * potions;
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
            try {
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                drawInventoryRow(mc, (GuiContainer) event.gui, x, y);
            } finally { GL11.glPopAttrib(); }
        } catch (IllegalAccessException ignored) {}
    }

    private static void drawInventoryRow(Minecraft mc, GuiContainer gui, int x, int y) {
        GL11.glColor4f(1, 1, 1, 1);
        mc.getTextureManager().bindTexture(INVENTORY_TEXTURE);
        gui.drawTexturedModalRect(x, y, 0, 166, 140, 32);
        drawSun(x + 14, y + 15);
        mc.fontRenderer.drawStringWithShadow(I18n.format("gui.clientfeatures.brightnessboost.effect"), x + 28, y + 6, 0xFFFFFF);
        mc.fontRenderer.drawStringWithShadow(I18n.format("gui.clientfeatures.brightnessboost.effect_active"), x + 28, y + 16, 0x7F7F7F);
    }

    private static void drawSun(int x, int y) {
        int orange = 0xFFFFB747, yellow = 0xFFFFD66C, highlight = 0xFFFFEDA0;
        Gui.drawRect(x - 2, y - 3, x + 3, y + 4, orange);
        Gui.drawRect(x - 3, y - 2, x + 4, y + 3, orange);
        Gui.drawRect(x - 1, y - 2, x + 2, y + 3, yellow);
        Gui.drawRect(x - 2, y - 1, x + 3, y + 2, yellow);
        Gui.drawRect(x - 1, y - 2, x + 1, y, highlight);

        Gui.drawRect(x, y - 7, x + 1, y - 4, yellow);
        Gui.drawRect(x, y + 5, x + 1, y + 8, yellow);
        Gui.drawRect(x - 7, y, x - 4, y + 1, yellow);
        Gui.drawRect(x + 5, y, x + 8, y + 1, yellow);
        for (int dx = -1; dx <= 1; dx += 2) for (int dy = -1; dy <= 1; dy += 2) {
            Gui.drawRect(x + dx * 4, y + dy * 4, x + dx * 4 + 1, y + dy * 4 + 1, yellow);
            Gui.drawRect(x + dx * 5, y + dy * 5, x + dx * 5 + 1, y + dy * 5 + 1, yellow);
        }
    }

    private static Field field(Class<?> type, String name, String mappedName) {
        try { return ReflectionHelper.findField(type, name, mappedName); }
        catch (ReflectionHelper.UnableToFindFieldException ignored) { return null; }
    }
}
