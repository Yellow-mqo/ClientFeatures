package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.List;
import jp.yellowmqo.clientfeatures.core.RailMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;

/** 全画面地図で選んでいる線路と路線図を、ミニマップへ描きます。Xaeroのミニマップには直接、JourneyMapには画像(JourneyMinimap)で重ねます。 */
public final class RailMinimap {
    /** Xaeroのミニマップで、描く基準の位置を変える間隔(ピクセル)です。動くたびに路線名を置き直さないようにします。 */
    static final int CELL = 64;
    /** 日本語の字形(16ピクセル)をつぶさずに描ける、一番小さい文字の倍率です。 */
    static final int NAMES = 2;
    private static final RouteMap.Scene XAERO = new RouteMap.Scene();
    private static boolean failed;
    private RailMinimap() { }

    /** ミニマップに描く範囲です。操作は受け付けません。 */
    static final class View extends MapView {
        private final RailMap.Target target;
        private final double[] camera;
        private final int width, height, text;
        private final double names, turn;
        View(RailMap.Target target, double x, double z, double scale, int width, int height, int text, double names, double turn) {
            this.names = names;
            this.target = target; camera = new double[] {x, z, scale}; this.width = width; this.height = height; this.text = text; this.turn = turn;
        }
        @Override RailMap.Target target() { return target; }
        @Override double[] camera() { return camera.clone(); }
        @Override int width() { return width; }
        @Override int height() { return height; }
        @Override int text() { return text; }
        @Override double names() { return names; }
        @Override boolean mini() { return true; }
        /** Xaeroは地形を描いた後に重ね、JourneyMapの画像は地形を隠したときだけ背景を塗ります。 */
        @Override boolean solid() { return target == RailMap.Target.XAERO || !XaeroRails.settings().shown(RailMapSettings.Layer.TERRAIN); }
        @Override double turn() { return turn; }
        @Override double nextScale() { return camera[2]; }
        @Override GuiScreen screen() { return null; }
        @Override void move(double x, double z) { }
        @Override void center(double x, double z) { }
        @Override void hold(boolean down) { }
        @Override void drop() { }
        @Override void nudge(double blocks) { }
        @Override void wheel(int amount) { }
        @Override void quiet(boolean value) { }
        @Override boolean icons() { return false; }
        @Override boolean reachable() { return false; }
        /** ウェイポイントは、地図のMODがミニマップに描くものを使います。 */
        @Override boolean marksWaypoints() { return false; }
    }

    /** 今のワールドの記録があり、全画面地図や路線の画面を開いていないかどうかです。それらの画面とは、路線図の計算を共有しています。 */
    static boolean ready(Minecraft mc) {
        if (failed || mc.theWorld == null || mc.thePlayer == null || XaeroRails.store == null || XaeroRails.dimension != mc.theWorld.provider.dimensionId) return false;
        GuiScreen screen = mc.currentScreen;
        return !RouteEditor.active() && (screen == null || screen.getClass().getPackage() != RailMinimap.class.getPackage() && MapView.of(screen) == null);
    }
    /** その地図の設定で、ミニマップに描くものがあるかどうかです。 */
    static boolean wanted(RailMapSettings settings) {
        return settings != null && settings.minimap() && (settings.shown(RailMapSettings.Layer.RAILS) || settings.shown(RailMapSettings.Layer.ROUTES) || !settings.shown(RailMapSettings.Layer.TERRAIN));
    }

    /**
     * Xaeroのミニマップが地形を描いた後、エンティティを描く前に、XaeroRailTransformerが差し込んだ呼び出しから使います。
     * 原点はミニマップの中央、単位は描画先の画素です。sinとcosは、Xaeroがエンティティの位置の計算に使う向きです。
     */
    public static void xaero(Entity entity, float partial, int size, double zoom, double sin, double cos, double opacity) {
        Minecraft mc = Minecraft.getMinecraft();
        if (entity == null || zoom <= 0 || !ready(mc)) return;
        XaeroRails.during(RailMap.Target.XAERO, () -> {
            if (!wanted(XaeroRails.settings())) return;
            double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partial, z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partial;
            try { draw(x, z, zoom, size, turn(sin, cos), (float) (opacity / 100)); }
            catch (RuntimeException exception) { fail(exception); }
        });
    }
    static void fail(Exception exception) {
        failed = true;
        LogManager.getLogger("ClientFeatures/XaeroRails").warn("Could not draw the rail map on the minimap", exception);
    }
    /** 地図を回す角度(度)です。北を上に固定していれば0です。 */
    static double turn(double sin, double cos) {
        double result = 90 - Math.toDegrees(Math.atan2(sin, cos));
        return Math.abs(result) < 1e-6 ? 0 : result;
    }
    static double anchor(double at, double scale) { return Math.round(at * scale / CELL) * CELL / scale; }
    static void draw(double x, double z, double scale, int size, double turn, float opacity) {
        double baseX = anchor(x, scale), baseZ = anchor(z, scale);
        // 回したときの角と、基準の位置からのずれまで描きます。
        int reach = (int) Math.ceil(size * (turn == 0 ? 1 : Math.sqrt(2))) + CELL + 2;
        GL11.glPushMatrix();
        try {
            GL11.glRotated(turn, 0, 0, 1);
            GL11.glTranslated((baseX - x) * scale, (baseZ - z) * scale, 0);
            layers(new View(RailMap.Target.XAERO, baseX, baseZ, scale, reach, reach, 1, NAMES, turn), opacity, XAERO);
        } finally { GL11.glPopMatrix(); }
    }

    /** 全画面地図と同じ順に、背景・線路・路線図を描きます。原点は範囲の中央です。色は濃さを掛けた値で、濃さは重ねて残します。 */
    static void layers(View view, float opacity, RouteMap.Scene scene) {
        RailMapSettings settings = XaeroRails.settings();
        boolean terrain = settings.shown(RailMapSettings.Layer.TERRAIN), rails = settings.shown(RailMapSettings.Layer.RAILS), routes = settings.shown(RailMapSettings.Layer.ROUTES);
        double[] camera = view.camera();
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_LINE_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_BLEND); GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_LIGHTING);
            if (!terrain) {
                int rgb = settings.theme().map;
                double x = view.width() / 2.0, y = view.height() / 2.0;
                GL11.glColor4f((rgb >> 16 & 255) / 255F * opacity, (rgb >> 8 & 255) / 255F * opacity, (rgb & 255) / 255F * opacity, opacity);
                GL11.glBegin(GL11.GL_QUADS);
                GL11.glVertex2d(-x, -y); GL11.glVertex2d(-x, y); GL11.glVertex2d(x, y); GL11.glVertex2d(x, -y);
                GL11.glEnd();
            }
            GL11.glScaled(camera[2], camera[2], 1);
            if (rails) {
                List<RailLine> lines = RailLines.visible();
                int originX = (int) Math.floor(camera[0]), originZ = (int) Math.floor(camera[1]);
                GL11.glPushMatrix(); GL11.glTranslated(originX - camera[0], originZ - camera[1], 0);
                RailPainter.ribbons(lines, originX, originZ, camera[2], view.width(), view.height(), settings.width(), terrain ? RailPainter.COLOR : routes ? RouteMap.RAIL_COLOR : settings.theme().rail);
                GL11.glPopMatrix();
            }
            if (routes) scene.draw(view);
        } finally { GL11.glPopMatrix(); GL11.glPopAttrib(); GL11.glColor4f(1, 1, 1, 1); }
    }
}
