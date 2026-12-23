package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Mouse;

/** 路線の編集で、つかめる点・置く前の点・加えた線路・分岐点を描きます。 */
final class RouteEditPainter {
    /**
     * 編集中の印です。つかめる点と、クリックで点を置く位置を、カーソルに合わせていつも示します。
     * mouseは地図の上のカーソルの位置で、ボタンなどに隠れていればnullです。
     */
    static void drawEditing(double[] camera, double[] mouse, double width, int text, double reachX, double reachZ) {
        if (!RouteEditor.editingRoute()) return;
        List<RailLine> lines = RailMapOverlay.visibleLines();
        double rails = MapCamera.reach(RouteEditPoints.PICK_PIXELS / 1.5, camera[2]), line = MapCamera.reach(RouteEditPoints.LINE_PIXELS, camera[2]);
        if (RouteEditPoints.handle != null) {
            Minecraft mc = Minecraft.getMinecraft();
            double[] at = MapCamera.world(camera, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
            if (Mouse.isButtonDown(0)) RouteEditPoints.drag(lines, at[0], at[1], rails * 2, MapCamera.reach(2, camera[2])); else RouteEditPoints.release();
        }
        if (RouteEditor.editing == null || RouteEditor.concealed) return;
        if (!RouteEditor.stationMode()) drawTracks(camera, width, text, reachX, reachZ);
        if (RouteEditor.mode == RouteEditor.Mode.CUT || RouteEditPoints.handle != null && RouteEditPoints.handle.spans != null) drawJunctions(camera, text);
        if (RouteEditPoints.handle != null && RouteEditPoints.aligned != null) drawAligned(camera, new double[] {RouteEditPoints.handle.stop.x, RouteEditPoints.handle.stop.z}, text);
        drawHandles(camera, width, text, RouteEditPoints.handle != null ? RouteEditPoints.handle.stop : mouse == null ? null : over(mouse, camera));
        if (mouse == null || RouteEditPoints.handle != null || over(mouse, camera) != null) return;
        double[] point = RouteEditPoints.candidate(lines, mouse[0], mouse[1], rails, line);
        if (point != null) drawPreview(camera, point, width, text);
    }
    private static Route.Stop over(double[] mouse, double[] camera) {
        RouteEditPoints.Handle found = RouteEditPoints.find(mouse[0], mouse[1], MapCamera.reach(RouteEditPoints.GRAB_PIXELS, camera[2]));
        return found == null ? null : found.stop;
    }
    private static void dot(double[] camera, double x, double z, double radius, int rgb) {
        double sx = (x - camera[0]) * camera[2], sz = (z - camera[1]) * camera[2];
        RoutePainter.capsule(sx, sz, sx, sz, radius, rgb);
    }
    /** クリックで置く点です。駅と区間の境は丸、経由点は四角、加えた線路の点は小さい丸で、どれも薄く重ねて置く前だと分かるようにします。 */
    static void drawPreview(double[] camera, double[] point, double width, int text) {
        if (RouteEditPoints.aligned != null) drawAligned(camera, point, text);
        RoutePainter.opacity = 0.75F;
        if (RouteEditor.mode == RouteEditor.Mode.VIA) square(camera, point[0], point[1], text, 0xE60012);
        else { dot(camera, point[0], point[1], width * 0.9, 0x303030); dot(camera, point[0], point[1], width * 0.6, RouteEditor.mode == RouteEditor.Mode.STOPS ? 0xFFFFFF : 0xE60012); }
        RoutePainter.opacity = 1;
    }
    /** 吸い付いた相手と、点を置く位置を、黄色の細い線で結びます。分岐点では、黄色の印だけを出します。 */
    private static void drawAligned(double[] camera, double[] point, int text) {
        double ax = (RouteEditPoints.aligned[0] - camera[0]) * camera[2], az = (RouteEditPoints.aligned[1] - camera[1]) * camera[2], bx = (point[0] - camera[0]) * camera[2], bz = (point[1] - camera[1]) * camera[2];
        RoutePainter.capsule(ax, az, bx, bz, text, 0x303030); RoutePainter.capsule(ax, az, bx, bz, text * 0.5, 0xFFC400);
        dot(camera, RouteEditPoints.aligned[0], RouteEditPoints.aligned[1], text * 3, 0x303030); dot(camera, RouteEditPoints.aligned[0], RouteEditPoints.aligned[1], text * 2, 0xFFC400);
    }
    private static void square(double[] camera, double x, double z, double size, int rgb) {
        double sx = (x - camera[0]) * camera[2], sz = (z - camera[1]) * camera[2];
        RoutePainter.box(sx - size * 2, sz - size * 2, size * 4, size * 4, 0x303030, 1);
        RoutePainter.box(sx - size * 1.3, sz - size * 1.3, size * 2.6, size * 2.6, rgb, 1);
    }
    /** 区間を分けられる分岐点です。縮小して重なる印は省きます。 */
    static void drawJunctions(double[] camera, int text) {
        List<double[]> drawn = new ArrayList<double[]>();
        for (double[] each : RouteEditPoints.junctions()) {
            if (RouteEditPoints.nearest(drawn, each[0], each[1], text * 6 / camera[2]) != null) continue;
            drawn.add(each);
            dot(camera, each[0], each[1], text * 3, 0x303030); dot(camera, each[0], each[1], text * 2, 0xFFC400);
        }
    }
    /** つかめる点です。カーソルを合わせた点とつかんでいる点は、大きくして赤くします。 */
    static void drawHandles(double[] camera, double width, int text, Route.Stop chosen) {
        for (RouteEditPoints.Handle each : RouteEditPoints.handles()) {
            boolean over = each.stop == chosen || chosen == null && each.stop == RouteEditor.picked && !RouteEditor.stationMode();
            double size = text * (over ? 1.4 : 1);
            if (each.spans != null) { dot(camera, each.stop.x, each.stop.z, width * (over ? 1.2 : 0.9), 0x303030); dot(camera, each.stop.x, each.stop.z, width * (over ? 0.85 : 0.6), over ? 0xE60012 : 0xFFFFFF); }
            else if (!each.stop.via) { if (over || each.stop == RouteEditor.picked && RouteEditor.stationMode()) { dot(camera, each.stop.x, each.stop.z, width * 1.2, 0x303030); dot(camera, each.stop.x, each.stop.z, width * 0.85, 0xE60012); } }
            else if (RouteEditor.mode == RouteEditor.Mode.TRACK || !RouteEditor.editing.stops.contains(each.stop)) { dot(camera, each.stop.x, each.stop.z, size * 2.8, 0x303030); dot(camera, each.stop.x, each.stop.z, size * 1.8, over ? 0xE60012 : 0xFFFFFF); }
            else square(camera, each.stop.x, each.stop.z, size, over ? 0xE60012 : 0xFFFFFF);
        }
    }
    /** 対の線路と路線の線を結ぶ、はしごの横木の間隔(ブロック)です。 */
    private static final double RUNG = 48;
    /** 加えた線路を描き、複線の対の線路は路線の線と横木で結んで、2本が対だと分かるようにします。点を置いている線路は赤で示します。 */
    static void drawTracks(double[] camera, double width, int text, double reachX, double reachZ) {
        int current = RouteEditor.track() == null ? -1 : RouteEditor.editing.tracks().indexOf(RouteEditor.track());
        for (RouteLayout.Line line : RouteEditor.editedLines()) for (RouteLayout.Track track : line.tracks) {
            double[] points = screen(track.points, camera);
            int rgb = track.part == current ? 0xE60012 : 0x303030;
            if (track.lane == Route.Lane.DOUBLE) rungs(line, track.points, camera, text, rgb, reachX, reachZ);
            RoutePainter.stroke(points, RoutePainter.straighten(points, points.length / 2), text * 1.5, rgb, reachX, reachZ);
        }
    }
    private static double[] screen(double[] world, double[] camera) {
        double[] result = new double[world.length];
        for (int i = 0; i < result.length; i += 2) { result[i] = (world[i] - camera[0]) * camera[2]; result[i + 1] = (world[i + 1] - camera[1]) * camera[2]; }
        return result;
    }
    /** 対の線路から路線の線へ、一定の間隔で細い横木を引きます。 */
    private static void rungs(RouteLayout.Line line, double[] track, double[] camera, int text, int rgb, double reachX, double reachZ) {
        double passed = RUNG / 2;
        for (int i = 2; i < track.length; i += 2) {
            double length = RouteLayout.length(track[i] - track[i - 2], track[i + 1] - track[i - 1]);
            passed += length;
            if (passed < RUNG) continue;
            passed = 0;
            double best = 40, bx = 0, bz = 0;
            for (int k = 0; k < line.x.length; k++) {
                double distance = RouteLayout.length(line.x[k] - track[i], line.z[k] - track[i + 1]);
                if (distance < best) { best = distance; bx = line.x[k]; bz = line.z[k]; }
            }
            if (best >= 40) continue;
            double[] points = screen(new double[] {track[i], track[i + 1], bx, bz}, camera);
            RoutePainter.stroke(points, 2, text * 0.8, rgb, reachX, reachZ);
        }
    }
    private RouteEditPainter() {}
}
