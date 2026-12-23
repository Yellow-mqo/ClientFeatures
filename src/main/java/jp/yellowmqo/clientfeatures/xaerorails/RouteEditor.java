package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import java.util.concurrent.*;

/** 地図で編集している路線の状態です。選んでいる線路や駅、操作の種類、1つ戻すための写しを持ちます。 */
final class RouteEditor {
    /** ワールドの中の位置を選んでいる基準の駅です。 */
    static RouteAlignment base;
    private static String baseName;
    /** 地図で編集している路線です。 */
    static Route editing;
    /** 地図での編集の種類です。駅を加える、駅を動かす、線路を選ぶ、加えた線路の点を置く、区間を分ける、辿る線路を直す、の6つです。 */
    enum Mode { STOPS, MOVE, SELECT, TRACK, CUT, VIA }
    static Mode mode = Mode.STOPS;
    /** 1つ戻すための写しです。 */
    static final Deque<Route> history = new ArrayDeque<Route>();
    /** 線路の区間の画面で選んでいる線路です。 */
    static final class Focus {
        /** trackがこの値なら、路線の区間そのものです。 */
        static final int WHOLE = -2;
        /** 路線の区間の番号と、上下線分離で加えた線路の番号(-1は路線がたどる線路)と、その中の区間の番号です。 */
        final int span, track, inner;
        Focus(int span, int track, int inner) { this.span = span; this.track = track; this.inner = inner; }
        /** 何も選んでいない状態です。 */
        static final Focus NONE = new Focus(-1, WHOLE, 0);
        boolean chosen() { return span >= 0; }
        boolean same(Focus other) { return span == other.span && track == other.track && inner == other.inner; }
    }
    static Focus focus = new Focus(0, Focus.WHOLE, 0);
    /** 点を置いている線路です。sideなら選んだ線路そのもの、それ以外は選んだ区間に加えた線路の番号です。 */
    private static boolean side;
    static int trackAt;
    /** 駅の編集で選んでいる駅です。 */
    static Route.Stop picked;
    /** 線路の点など、編集のための表示を一時的に隠しているかどうかです。 */
    static boolean concealed;
    static String notice = "";
    /** 編集の画面が地図の右側を隠している幅(ピクセル)です。 */
    static int covered;
    /** カーソルが、地図の上に重ねたボタンの上にあるかどうかです。 */
    static boolean masked;
    static Route editing() { return editing; }
    static boolean active() { return base != null || editingRoute(); }
    static boolean editingRoute() {
        return editing != null && XaeroRails.settings() != null && XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES) && XaeroRails.routes != null && XaeroRails.routes.routes().contains(editing);
    }
    static boolean canUndo() { return !history.isEmpty(); }
    static Mode mode() { return mode; }
    static Focus focus() { return focus; }
    static String notice() { return notice; }
    /** 基準の駅を選ぶ間だけ、標準のウェイポイントを表示します。駅の追加では、ウェイポイントは使いません。 */
    static boolean choosingStation() { return base != null; }
    /** 線路の区間の編集を始めます。 */
    static void open(Route route) {
        finishEditing();
        editing = route; mode = Mode.SELECT;
        // 区間が1つだけなら、選んだ状態で始めます。
        focus = route.spans.size() < 2 && (route.spans.isEmpty() || route.spans.get(0).lane != Route.Lane.SPLIT) ? new Focus(0, Focus.WHOLE, 0) : Focus.NONE;
        reveal(route);
        clamp();
    }
    /** 駅の編集を始めます。 */
    static void openStations(Route route) {
        finishEditing();
        editing = route; mode = Mode.STOPS;
        reveal(route);
    }
    private static void reveal(Route route) {
        // 直す線が見えるよう、隠している路線は表示に戻します。
        if (XaeroRails.routes != null && (route.hidden || XaeroRails.routes.picking() && !route.only)) { route.hidden = false; route.only |= XaeroRails.routes.picking(); XaeroRails.routes.save(route); }
        showRoutes();
    }
    static boolean stationMode() { return mode == Mode.STOPS || mode == Mode.MOVE; }
    static Route.Stop picked() { return picked; }
    static void pick(Route.Stop stop) { picked = stop; }
    static boolean concealed() { return concealed; }
    static void conceal(boolean value) { concealed = value; RouteEditPoints.handle = null; }
    static void cover(int pixels) { covered = pixels; }
    static void mask(boolean value) { masked = value; }
    /** 編集している線路が、上下線分離で加えた線路かどうかです。 */
    static boolean splitTrack() { return mode == Mode.TRACK && side; }
    /** 選ぶ線路を変えます。置きかけの線路は残しません。 */
    static void select(Focus value) {
        prune();
        focus = value; notice = "";
        if (mode == Mode.TRACK) mode = Mode.SELECT;
        clamp();
    }
    static void mode(Mode value) { prune(); mode = value; notice = ""; if (!stationMode()) picked = null; }
    /** 点を置く線路を決めます。sideがtrueなら、選んでいる加えた線路そのものです。 */
    static void editTrack(boolean chosen, int index) { prune(); mode = Mode.TRACK; side = chosen; trackAt = index; notice = ""; picked = null; }
    static int trackAt() { return trackAt; }
    /** 点を置いている線路です。まだ1つも点がなければnullです。 */
    static Route.Part track() {
        if (editing == null || mode != Mode.TRACK) return null;
        List<Route.Part> tracks = owner(false);
        return tracks != null && trackAt < tracks.size() ? tracks.get(trackAt) : null;
    }
    /** 点を置いている線路の入る一覧です。createがfalseで、まだ区間がなければnullを返します。 */
    static List<Route.Part> owner(boolean create) {
        if (side) return focus.span < editing.spans.size() ? editing.spans.get(focus.span).tracks : null;
        Route.Span value = create ? ensure() : focused();
        return value == null ? null : value.tracks;
    }
    /** 選んでいる線路の区間の一覧です。 */
    static List<Route.Span> list() { return list(focus); }
    static List<Route.Span> list(Focus focus) {
        if (focus.track == Focus.WHOLE || focus.span >= editing.spans.size()) return editing.spans;
        Route.Span outer = editing.spans.get(focus.span);
        // 反対の線路をまだ加えていなければ、区間もありません。
        return focus.track < 0 ? outer.spans : focus.track < outer.tracks.size() ? outer.tracks.get(focus.track).spans : new ArrayList<Route.Span>();
    }
    private static int index() { return focus.track == Focus.WHOLE ? focus.span : focus.inner; }
    /** 選んでいる区間です。分けていない線路ではnullを返します。 */
    static Route.Span focused() {
        if (!focus.chosen()) return null;
        List<Route.Span> spans = list();
        return index() < spans.size() ? spans.get(index()) : null;
    }
    /** 選んでいる区間です。分けていない線路では、全体の区間を作ります。 */
    static Route.Span ensure() {
        List<Route.Span> spans = list();
        if (spans.isEmpty()) spans.add(new Route.Span(null, Route.Lane.SINGLE));
        return spans.get(Math.min(index(), spans.size() - 1));
    }
    /** 区間や線路がなくなったら、残っている所を選び直します。 */
    private static void clamp() {
        if (!focus.chosen()) return;
        int at = Math.max(0, Math.min(editing.spans.size() - 1, focus.span)), track = focus.track;
        if (track != Focus.WHOLE && (editing.spans.isEmpty() || editing.spans.get(at).lane != Route.Lane.SPLIT || track >= Math.max(1, editing.spans.get(at).tracks.size()))) track = Focus.WHOLE;
        focus = new Focus(at, track, focus.inner);
        if (track != Focus.WHOLE) focus = new Focus(at, track, Math.max(0, Math.min(list().size() - 1, focus.inner)));
    }
    /** 一覧やボタンから路線を変えます。変える前の写しを残し、保存します。 */
    static void change(Runnable action) {
        remember(); action.run();
        for (Route.Span each : editing.spans) { Route.tidy(each.spans); for (Route.Part track : each.tracks) Route.tidy(track.spans); }
        Route.tidy(editing.spans);
        clamp(); notice = ""; save();
    }
    /** 点を置いている線路を消します。 */
    static void deleteTrack() {
        List<Route.Part> tracks = owner(false);
        if (track() == null) return;
        change(() -> tracks.remove(trackAt));
        mode = Mode.SELECT;
    }
    static void save() { if (XaeroRails.routes != null) XaeroRails.routes.save(editing); }
    static void remember() { history.push(editing.copy()); while (history.size() > 100) history.removeLast(); }
    static List<RouteLayout.Line> editedLines() {
        List<RouteLayout.Line> result = new ArrayList<RouteLayout.Line>();
        if (RouteMap.layout != null) for (RouteLayout.Line line : RouteMap.layout.lines) if (line.route.source == editing) result.add(line);
        return result;
    }
    /** 次に地図でクリックした場所を、その駅の位置とします。 */
    static void chooseBase(String name, double mapX, double mapZ) {
        finishEditing(); base = new RouteAlignment(mapX, mapZ, 1, 0, 0); baseName = name;
        showRoutes();
    }
    static boolean choosingBase() { return base != null; }
    /** 編集を始めるときと終えるときに、ほかの路線とまとめる区間と、線路の分岐点を計算し直します。 */
    private static void separate() { if (editing != null) RouteMap.bookVersion = -1; }
    private static void showRoutes() {
        separate();
        RailMapSettings settings = XaeroRails.settings();
        if (settings != null && !settings.shown(RailMapSettings.Layer.ROUTES)) { settings.show(RailMapSettings.Layer.ROUTES, true); settings.save(); }
    }
    /** 点が1つだけの線路は使えないため、残しません。 */
    private static void prune() {
        if (editing == null) return;
        boolean removed = false;
        for (Route.Span each : editing.allSpans(false)) removed |= each.tracks.removeIf(value -> value.points.size() < 2);
        if (removed) save();
    }
    static void finishEditing() {
        prune();
        separate();
        editing = null; base = null; history.clear(); mode = Mode.STOPS; focus = new Focus(0, Focus.WHOLE, 0); side = false; trackAt = 0; notice = ""; RouteEditPoints.handle = null; covered = 0; masked = false; picked = null; concealed = false;
    }
    static void undo() {
        if (editing == null || history.isEmpty()) return;
        Route previous = history.pop();
        notice = ""; RouteEditPoints.handle = null; picked = null;
        editing.stops = previous.stops; editing.spans = previous.spans; editing.parts = previous.parts;
        for (Route.Stop stop : editing.stops) stop.source = null;
        clamp();
        save();
    }
    static String editingHint() { return baseName + "駅の場所をクリック (だいたいの位置で構いません)"; }
    /** 今の操作の説明です。 */
    static String guide() {
        if (concealed && mode != Mode.SELECT) return "編集表示を隠しています";
        if (mode == Mode.SELECT) return "直す線路をクリックして選ぶ";
        if (mode == Mode.CUT) return (focus.chosen() ? "選んだ線路の線の上" : "線の上") + "をクリックして区間を分ける (黄色の分岐点に吸い付きます)。白い丸はドラッグで動かせます";
        if (mode == Mode.VIA) return "選んだ区間で通したい線路の上をクリック。経由点はドラッグで動かし、右クリックで消す";
        if (mode == Mode.TRACK) return track() == null ? "線路の始点を、線路の上でクリック" : track().points.size() < 2 ? "線路の終点を、線路の上でクリック" : "通したい線路の上をクリックして点を足す。点はドラッグで動かし、右クリックで消す";
        if (mode == Mode.MOVE) return "駅をドラッグして、線路の上で動かす";
        return editing.stops.isEmpty() ? "最初の駅を、線路の上でクリック" : editing.stops.size() < 2 ? "次の駅を、線路の上でクリック" : "駅を置く位置をクリック (駅の間なら途中に、端の駅の先なら続きに加わります)";
    }
    private RouteEditor() {}
}
