package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.RailMap;
import journeymap.api.v2.client.fullscreen.IFullscreen;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** JourneyMapの全画面地図です。公式APIだけで、位置と拡大率を読み、地図を動かし、路線図を重ねます。 */
final class JourneyView extends MapView {
    /** 1倍(1ブロックが1ピクセル)の拡大率です。 */
    private static final int WHOLE = 512;
    /** ほかの画面の背景として描く間、地図の後に描くボタンを隠します。 */
    private static boolean quiet;
    private static final Grip GRIP = new Grip();
    private final IFullscreen map;
    JourneyView(IFullscreen map) { this.map = map; }
    static boolean isMap(GuiScreen screen) { return screen instanceof IFullscreen; }
    static MapView of(GuiScreen screen) { return new JourneyView((IFullscreen) screen); }

    /** ドラッグとホイールによる地図の移動の計算です。位置は、つかんだ時の値から求めるため、ずれが積み重なりません。 */
    static final class Grip {
        /** つかんだ時の地図の位置と、カーソルの位置です。 */
        private double[] from;
        private int fromX, fromY, lastX, lastY;
        /** 拡大・縮小しても動かさない地図の位置と、画面の中央からの距離、前の拡大率です。 */
        private double[] anchor;
        private int waited;

        void hold(double[] camera, int x, int y) { from = camera; fromX = lastX = x; fromY = lastY = y; }
        void release() { from = null; }
        void drop() { from = anchor = null; }
        boolean held() { return from != null; }
        void zoom(double[] camera, double dx, double dy) { anchor = new double[] {camera[0] + dx / camera[2], camera[1] + dy / camera[2], dx, dy, camera[2]}; waited = 0; }
        /** 地図を動かす先の中央です。動かさなくてよければnullです。 */
        double[] target(double[] camera, int x, int y) {
            if (anchor != null) {
                if (camera[2] == anchor[4]) {
                    // 端の拡大率では変わらないため、待ち続けません。
                    if (++waited > 5) anchor = null;
                    return null;
                }
                double[] result = {anchor[0] - anchor[2] / camera[2], anchor[1] - anchor[3] / camera[2]};
                anchor = null;
                if (from != null) hold(new double[] {result[0], result[1], camera[2]}, x, y);
                return result;
            }
            if (from == null || x == lastX && y == lastY) return null;
            lastX = x; lastY = y;
            return new double[] {from[0] - (x - fromX) / camera[2], from[1] - (y - fromY) / camera[2]};
        }
    }
    private static int mouseY() { return Minecraft.getMinecraft().displayHeight - Mouse.getY() - 1; }
    private void follow() {
        double[] target = GRIP.target(camera(), Mouse.getX(), mouseY());
        if (target != null) center(target[0], target[1]);
    }

    @Override GuiScreen screen() { return map.getScreen(); }
    @Override RailMap.Target target() { return RailMap.Target.JOURNEYMAP; }
    @Override double[] camera() {
        UIState state = map.getUiState();
        return new double[] {map.getCenterBlockX(true), map.getCenterBlockZ(true), state == null || state.blockSize <= 0 ? 1 : state.blockSize};
    }
    @Override void move(double x, double z) {
        for (int i = 0; i < 16; i++) {
            int zoom = map.getUiState().zoom;
            if (zoom == WHOLE) break;
            if (zoom < WHOLE) map.zoomIn(); else map.zoomOut();
            if (map.getUiState().zoom == zoom) break;
        }
        center(x, z);
    }
    @Override void center(double x, double z) { map.centerOn(x, z); }
    @Override void hold(boolean down) { if (down) GRIP.hold(camera(), Mouse.getX(), mouseY()); else { follow(); GRIP.release(); } }
    @Override void drop() { GRIP.drop(); }
    @Override double nextScale() { return camera()[2]; }
    /** 拡大・縮小の中心はwheelで決めるため、ずらしません。 */
    @Override void nudge(double blocks) { }
    /** 1段ごとに2倍か半分にし、カーソルの下の位置を保ちます。 */
    @Override void wheel(int amount) {
        if (amount == 0) return;
        Minecraft mc = Minecraft.getMinecraft();
        GRIP.zoom(camera(), Mouse.getX() - mc.displayWidth / 2, mouseY() - mc.displayHeight / 2);
        if (amount > 0) map.zoomIn(); else map.zoomOut();
        follow();
    }
    @Override void quiet(boolean value) {
        if (value) follow();
        quiet = value;
        if (!value) mask(true);
    }
    private static void mask(boolean value) { GL11.glColorMask(value, value, value, value); }
    @Override boolean icons() { return false; }
    @Override boolean reachable() { return Minecraft.getMinecraft().currentScreen == screen(); }
    /** 地形の上ではJourneyMapの印が見えているため、地形を隠して印も隠れるときだけ描きます。 */
    @Override boolean marksWaypoints() { return !XaeroRails.settings().shown(RailMapSettings.Layer.TERRAIN); }
    @Override List<RouteWaypoints.Point> waypoints() {
        if (JourneyPlugin.api == null) return Collections.emptyList();
        List<RouteWaypoints.Point> result = new ArrayList<RouteWaypoints.Point>();
        for (Waypoint each : JourneyPlugin.api.getAllWaypoints(map.getUiState().dimension)) {
            String name = each.getName() == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(each.getName());
            result.add(new RouteWaypoints.Point(each, name, each.getX() + 0.5, each.getZ() + 0.5, each.getColor() & 0xFFFFFF, each.isEnabled() && each.showOnMap()));
        }
        return result;
    }

    /** JourneyMapが地図とウェイポイントを描いた後、ボタンの前に呼ばれます。 */
    void draw() {
        try { if (XaeroRails.settings() != null && XaeroRails.store != null && map.getUiState().dimension == XaeroRails.dimension) layers(); else RailLines.leave(); }
        finally { if (quiet) mask(false); }
    }
    private void layers() {
        RailMapSettings settings = XaeroRails.settings();
        Minecraft mc = Minecraft.getMinecraft();
        double[] camera = camera();
        boolean terrain = settings.shown(RailMapSettings.Layer.TERRAIN), rails = settings.shown(RailMapSettings.Layer.RAILS), routes = settings.shown(RailMapSettings.Layer.ROUTES);
        List<RailLine> lines = rails ? RailLines.visible() : Collections.<RailLine>emptyList();
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_TRANSFORM_BIT);
        // JourneyMapの座標に頼らず、画面の中央を原点、1単位を1ブロックとする座標を自分で決めます。
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity(); GL11.glOrtho(0, mc.displayWidth, mc.displayHeight, 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        GL11.glTranslated(mc.displayWidth / 2, mc.displayHeight / 2, -2000);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glPushMatrix();
            GL11.glScaled(camera[2], camera[2], 1);
            if (rails || !terrain) {
                int originX = (int) Math.floor(camera[0]), originZ = (int) Math.floor(camera[1]);
                GL11.glPushMatrix(); GL11.glTranslated(originX - camera[0], originZ - camera[1], 0);
                RailPainter.draw(lines, originX, originZ, camera[2], mc.displayWidth, mc.displayHeight, settings.width(), terrain ? null : settings.theme());
                GL11.glPopMatrix();
            }
            RailLines.hover(camera, lines);
            if (routes) RouteMap.draw(this);
            GL11.glPopMatrix();
            // 地形を隠すとJourneyMapの描いた自分の位置も隠れるため、描き直します。
            if (!terrain && mc.thePlayer != null) player((mc.thePlayer.posX - camera[0]) * camera[2], (mc.thePlayer.posZ - camera[1]) * camera[2], mc.thePlayer.rotationYaw, MapCamera.textScale(mc));
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glPopAttrib(); GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glColor4f(1, 1, 1, 1);
        }
    }
    /** 自分の位置と向きの矢印です。 */
    private static void player(double x, double y, float yaw, int size) {
        GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glPushMatrix(); GL11.glTranslated(x, y, 0); GL11.glRotatef(yaw + 180, 0, 0, 1);
        arrow(size * 7, 0x202020); arrow(size * 5, 0xFF5050);
        GL11.glPopMatrix(); GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
    private static void arrow(double size, int rgb) {
        GL11.glColor4f((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, 1);
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glVertex2d(0, -size); GL11.glVertex2d(-size * 0.75, size * 0.8); GL11.glVertex2d(0, size * 0.4);
        GL11.glVertex2d(0, -size); GL11.glVertex2d(0, size * 0.4); GL11.glVertex2d(size * 0.75, size * 0.8);
        GL11.glEnd();
    }
}
