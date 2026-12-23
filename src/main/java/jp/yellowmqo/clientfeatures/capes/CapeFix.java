package jp.yellowmqo.clientfeatures.capes;

import com.google.common.collect.MapMaker;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.util.Iterator;
import java.util.Map;
import jp.yellowmqo.clientfeatures.fixes.MinecraftFixes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 標準のマントの代わりに、揺れるマントを描きます。バイトコードは書き換えず、イベントだけで差し替えます。 */
public final class CapeFix {
    private static final Logger LOG = LogManager.getLogger("ClientFeatures/CapeFix");
    /** 描かれなくなってから、揺れを忘れるまでのtick数です (5秒)。 */
    static final int KEEP_TICKS = 100;

    /** 1人分の揺れと、最後に描いた時点です。プレイヤーは参照しません。 */
    private static final class Worn {
        final CapeMotion motion;
        int drawn;
        Worn(CapeMotion motion) { this.motion = motion; }
    }
    // Entityは番号が同じなら等しいと扱われるため、同じ実体かどうかで引く、キーを弱く参照する表を使います。
    private final Map<EntityPlayer, Worn> capes = new MapMaker().concurrencyLevel(1).weakKeys().makeMap();
    private final CapeShape shape = new CapeShape();
    private int now;
    private boolean announced, failed;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void renderCape(RenderPlayerEvent.Specials.Pre event) {
        if (!event.renderCape || !(event.entityPlayer instanceof AbstractClientPlayer) || !MinecraftFixes.capesActive()) return;
        try {
            AbstractClientPlayer player = (AbstractClientPlayer) event.entityPlayer;
            ModelBiped model = event.renderer.modelBipedMain;
            boolean cloak = model != null && model.bipedBody != null && model.bipedCloak != null;
            if (!replaces(event.renderCape, true, cloak, cloak && model.bipedCloak.showModel && !model.bipedCloak.isHidden,
                player.getLocationCape() != null, player.isInvisible(), player.getHideCape())) return;
            draw(player, model, event.partialRenderTick);
            // 描き終えてから標準のマントを止めます。途中で失敗したときは、標準のマントが描かれます。
            event.renderCape = false;
            if (!announced) { announced = true; LOG.info("標準のマントを差し替えました ({})", CapeSettings.current()); }
        } catch (RuntimeException | LinkageError exception) {
            if (!failed) { failed = true; LOG.warn("マントを描けないため、標準のマントを使います", exception); }
        }
    }
    /** 標準のマントが描かれる条件を全て満たすときだけ、差し替えます。 */
    static boolean replaces(boolean renderCape, boolean active, boolean hasCloak, boolean cloakShown, boolean hasTexture, boolean invisible, boolean hidden) {
        return renderCape && active && hasCloak && cloakShown && hasTexture && !invisible && !hidden;
    }

    private void draw(AbstractClientPlayer player, ModelBiped model, float partial) {
        Worn worn = capes.get(player);
        if (worn == null) capes.put(player, worn = new Worn(new CapeMotion(player.getEntityId())));
        worn.drawn = now;
        worn.motion.pose(partial, CapeSettings.current(), shape);
        // 標準のマントと同じく、画像は選んだままにします。番号を直接戻すと、Angelicaなどの覚えている状態とずれます。
        Minecraft.getMinecraft().getTextureManager().bindTexture(player.getLocationCape());
        CapePainter.draw(shape, model.bipedBody, armorDepth(armor(player, 2), armor(player, 1)));
    }
    private static boolean armor(EntityPlayer player, int slot) {
        ItemStack stack = player.inventory.armorItemInSlot(slot);
        return stack != null && stack.getItem() instanceof ItemArmor;
    }
    /** 体を覆う防具の厚みです (ピクセル)。標準のモデルは、胸当てを1、レギンスを0.5だけ体より大きく描きます。 */
    static float armorDepth(boolean chestplate, boolean leggings) { return chestplate ? 1 : leggings ? 0.5F : 0; }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || capes.isEmpty()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.theWorld == null || !MinecraftFixes.capesActive()) { capes.clear(); return; }
        if (minecraft.isGamePaused()) return;
        now++;
        CapeSettings settings = CapeSettings.current();
        for (Iterator<Map.Entry<EntityPlayer, Worn>> entries = capes.entrySet().iterator(); entries.hasNext();) {
            Map.Entry<EntityPlayer, Worn> entry = entries.next();
            EntityPlayer player = entry.getKey(); Worn worn = entry.getValue();
            if (player == null || worn == null) continue;
            if (player.worldObj != minecraft.theWorld || expired(now, worn.drawn)) { entries.remove(); continue; }
            worn.motion.tick(player.posX, player.posY, player.posZ, player.renderYawOffset, player.isSneaking(), player.isInWater(),
                player.distanceWalkedModified, player.cameraYaw, settings);
        }
    }
    static boolean expired(int now, int drawn) { return now - drawn > KEEP_TICKS; }
}
