package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import jp.yellowmqo.clientfeatures.core.RailMap;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.display.ImageOverlay;
import journeymap.api.v2.client.model.MapImage;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.Context;
import journeymap.api.v2.common.util.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.world.World;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * JourneyMapのミニマップに、線路と路線図の画像を公式APIで重ねます。APIにはミニマップへ直接描く入口がありません。
 * ミニマップより広い範囲を1枚の画像にし、端に近づいたときと、内容が変わったときだけ作り直します。
 */
public final class JourneyMinimap {
    /** 画像の1辺の上限と、ミニマップの外に用意する幅、内容の変化を調べる間隔(tick)です。 */
    static final int MAX_SIZE = 1024, MARGIN = 160, CHECK_TICKS = 20;
    /** 名前の配置の計算を待つ、最長の時間(tick)です。待つ間は前の画像を出し続けます。 */
    static final int WAIT_TICKS = 10;
    static final RouteMap.Scene SCENE = new RouteMap.Scene();
    private final IClientAPI api;
    private ImageOverlay overlay;
    private World world;
    /** 出している画像の範囲と、次に出す画像の範囲です。 */
    private Area area, next;
    private String stamp = "";
    private int[] pixels;
    private int ticks, waited;
    private static Framebuffer target;
    JourneyMinimap(IClientAPI api) { this.api = api; }

    /** 画像にする範囲です。端はブロックの境に揃えます。 */
    static final class Area {
        final int x, z, blocks, size;
        final double scale;
        /** 中央から、ミニマップの端が画像の端に届くまでの距離(ブロック)です。名前の計算を待てるよう、2割を残します。 */
        final double free;
        private Area(int x, int z, int blocks, int size, double scale, double free) { this.x = x; this.z = z; this.blocks = blocks; this.size = size; this.scale = scale; this.free = free; }
        /** 進む向きへ寄せて、作り直す回数を減らします。visibleは、回しても足りるミニマップの対角の長さ(ピクセル)です。 */
        static Area around(double x, double z, double speedX, double speedZ, double scale, double visible) {
            int size = Math.min(MAX_SIZE, ((int) Math.ceil(visible) + MARGIN * 2 + 63) / 64 * 64), blocks = Math.max(2, (int) Math.round(size / scale));
            double free = Math.max(0, (size - visible) / 2 - 4) / scale * 0.8, speed = RouteLayout.length(speedX, speedZ), ahead = speed < 1e-3 ? 0 : Math.min(free * 0.7, speed * 40) / speed;
            return new Area((int) Math.floor(x + speedX * ahead - blocks / 2.0), (int) Math.floor(z + speedZ * ahead - blocks / 2.0), blocks, size, scale, free);
        }
        double centerX() { return x + blocks / 2.0; }
        double centerZ() { return z + blocks / 2.0; }
        boolean covers(double atX, double atZ, double atScale) {
            // 大きなミニマップで余りがないときも、作り直し続けないよう少しの動きは許します。
            double reach = Math.max(free, 16 / scale);
            return atScale == scale && Math.abs(atX - centerX()) <= reach + 1 && Math.abs(atZ - centerZ()) <= reach + 1;
        }
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != world) { hide(); world = mc.theWorld; }
        if (world == null) return;
        XaeroRails.during(RailMap.Target.JOURNEYMAP, () -> {
            if (!RailMinimap.wanted(XaeroRails.settings())) { hide(); return; }
            if (!OpenGlHelper.isFramebufferEnabled() || !RailMinimap.ready(mc)) { next = null; return; }
            try { update(mc); }
            catch (Exception exception) { hide(); RailMinimap.fail(exception); }
        });
    }
    private void hide() {
        if (overlay != null) api.remove(overlay);
        overlay = null; area = next = null; stamp = ""; pixels = null; waited = 0;
    }
    private void update(Minecraft mc) throws Exception {
        UIState state = api.getUIState(Context.UI.Minimap);
        if (state == null || !state.active || state.blockSize <= 0 || state.displayBounds == null || state.dimension != XaeroRails.dimension) return;
        double x = mc.thePlayer.posX, z = mc.thePlayer.posZ;
        boolean moved = area == null || !area.covers(x, z, state.blockSize);
        if (!moved) next = area;
        else if (next == null || next == area || !next.covers(x, z, state.blockSize)) {
            next = Area.around(x, z, x - mc.thePlayer.prevPosX, z - mc.thePlayer.prevPosZ, state.blockSize, RouteLayout.length(state.displayBounds.width, state.displayBounds.height));
            waited = 0;
        }
        if (!moved && waited == 0 && ++ticks % CHECK_TICKS != 0) return;
        int text = Math.max(1, Math.round(new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor() / 2F));
        double names = Math.max(RailMinimap.NAMES, MapCamera.textScale(mc)) / (double) text;
        boolean routes = XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES);
        BufferedImage image = render(next, text, names, () -> {
            // 計算は別のスレッドで進むため、名前の配置が揃うまで、前の画像を残して描き直します。
            if (routes && !RouteMap.settled(SCENE) && waited < WAIT_TICKS) { waited++; return false; }
            waited = 0;
            String now = XaeroRails.settings().stamp() + "/" + (routes ? RouteMap.stamp(SCENE) : "") + "/" + System.identityHashCode(RailLines.visible());
            boolean changed = !now.equals(stamp);
            stamp = now;
            return moved || changed;
        });
        if (image == null) return;
        int[] drawn = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        // 計算し直しても同じ絵なら、差し替えません。
        if (!moved && Arrays.equals(drawn, pixels)) return;
        pixels = drawn; area = next;
        BlockPos from = new BlockPos(area.x, 64, area.z), to = new BlockPos(area.x + area.blocks, 64, area.z + area.blocks);
        MapImage picture = new MapImage(image);
        if (overlay == null) {
            overlay = new ImageOverlay(JourneyPlugin.ID, from, to, picture);
            overlay.setActiveUIs(Context.UI.Minimap).setOverlayGroupName(RailMap.TITLE).setDimension(XaeroRails.dimension);
        } else overlay.setNorthWestPoint(from).setSouthEastPoint(to).setImage(picture).flagForRerender();
        api.show(overlay);
    }

    /** 範囲を別の描画先に描き、画像にします。描いた後にneededがfalseを返せば、読み取らずにnullを返します。終わった後の描画先と設定は、元に戻します。 */
    static BufferedImage render(Area area, int text, double names, BooleanSupplier needed) {
        int before = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING), size = area.size;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
        // 読み取りは下の行から始まるため、北を下にして描き、そのままの順で画像にします。
        GL11.glOrtho(-size / 2.0, size / 2.0, -size / 2.0, size / 2.0, -1000, 1000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        try {
            if (target != null && target.framebufferWidth != size) { target.deleteFramebuffer(); target = null; }
            if (target == null) target = new Framebuffer(size, size, false);
            target.bindFramebuffer(true);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glDisable(GL11.GL_FOG); GL11.glDisable(GL11.GL_LIGHTING); GL11.glColorMask(true, true, true, true);
            GL11.glClearColor(0, 0, 0, 0); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            RailMinimap.layers(new RailMinimap.View(RailMap.Target.JOURNEYMAP, area.centerX(), area.centerZ(), (double) size / area.blocks, size, size, text, names, 0), 1, SCENE);
            if (!needed.getAsBoolean()) return null;
            IntBuffer pixels = BufferUtils.createIntBuffer(size * size);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glReadPixels(0, 0, size, size, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            int[] data = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            pixels.get(data);
            for (int i = 0; i < data.length; i++) data[i] = straight(data[i]);
            return image;
        } finally {
            OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, before);
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
    /** 濃さを掛けて重ねた色を、画像で使う元の色に戻します。 */
    static int straight(int argb) {
        int alpha = argb >>> 24;
        if (alpha == 0 || alpha == 255) return argb;
        int result = alpha << 24;
        for (int shift = 0; shift <= 16; shift += 8) result |= Math.min(255, ((argb >> shift & 255) * 255 + alpha / 2) / alpha) << shift;
        return result;
    }
}
