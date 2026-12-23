package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

/**
 * 路線の線路を区間ごとに決める画面です。左半分に地図、右半分に設定を置き、地図を見ながら編集します。
 * 一覧か地図で線路を選び、上のボタンで選んだ線路の区間・種類・加える線路を変えます。
 * 加えた線路の編集では、線路の点の一覧を開き、線路を消すこともできます。
 */
final class RouteTrackScreen extends MapEditScreen {
    static final int DONE = 1, CUT = 2, VIA = 3, LANE = 4, TRACK = 5, UNDO = 6, DELETE = 7, CONCEAL = 8, OTHER = 9, REMOVE = 1000, POINT = 2000;
    static final int TOOLS_TOP = 20, LANE_TOP = 43, LIST_TOP = 68, INDENT = 10;
    /** 種類の一覧です。閉じている間はnullです。 */
    private OptionMenu menu;

    RouteTrackScreen(GuiScreen parent, GuiScreen map, RouteBook book, Route route) { super(parent, map, book, route); }

    /** 一覧の1行です。focusがnullなら選べない行で、線路の題か枝です。removeなら、「×」で前の区間とつなぐか枝を消せます。 */
    static final class Row {
        final RouteEditor.Focus focus;
        final Route.Part branch;
        final String text;
        final Route.Lane lane;
        final int indent;
        final boolean remove;
        Row(RouteEditor.Focus focus, Route.Part branch, String text, Route.Lane lane, int indent, boolean remove) { this.focus = focus; this.branch = branch; this.text = text; this.lane = lane; this.indent = indent; this.remove = remove; }
    }
    /** 路線の区間を並べ、上下線分離の区間の下には両方の線路を字下げして置きます。線路の中を分けていれば、題の下にその区間を並べます。 */
    List<Row> list() {
        List<Row> result = new ArrayList<Row>();
        for (int i = 0; i < Math.max(1, route.spans.size()); i++) {
            Route.Lane lane = route.spans.isEmpty() ? Route.Lane.SINGLE : route.spans.get(i).lane;
            result.add(new Row(new RouteEditor.Focus(i, RouteEditor.Focus.WHOLE, 0), null, describe(route, i), lane, 0, i > 0));
            if (lane != Route.Lane.SPLIT) continue;
            // 反対の線路は、まだ加えていなくても行を出し、選んで加えられるようにします。
            if (route.spans.get(i).tracks.isEmpty()) {
                addSide(result, i, -1);
                result.add(new Row(new RouteEditor.Focus(i, 0, 0), null, side(route, i, 0) + " (線路なし)", Route.Lane.SINGLE, INDENT, false));
            }
            for (int track = -1; track < route.spans.get(i).tracks.size() && !route.spans.get(i).tracks.isEmpty(); track++) addSide(result, i, track);
        }
        for (Route.Part part : route.parts) if (part.kind == Route.Kind.BRANCH) result.add(new Row(null, part, "枝: " + describe(route, part), Route.Lane.SINGLE, 0, true));
        return result;
    }
    /** 上下線分離の片方の線路の中の区間です。trackが-1なら、路線がたどる線路です。 */
    private List<Route.Span> inner(int index, int track) { return track < 0 ? route.spans.get(index).spans : route.spans.get(index).tracks.get(track).spans; }
    /** 上下線分離の片方の線路の行を加えます。 */
    private void addSide(List<Row> result, int i, int track) {
        List<Route.Span> inner = inner(i, track);
        if (inner.size() < 2) { result.add(new Row(new RouteEditor.Focus(i, track, 0), null, side(route, i, track), inner.isEmpty() ? Route.Lane.SINGLE : inner.get(0).lane, INDENT, false)); return; }
        result.add(new Row(null, null, side(route, i, track), null, INDENT, false));
        for (int k = 0; k < inner.size(); k++) result.add(new Row(new RouteEditor.Focus(i, track, k), null, describe(i, track, k), inner.get(k).lane, INDENT * 2, k > 0));
    }
    /** 加えた線路の点を編集しているかどうかです。 */
    private boolean tracking() { return RouteEditor.mode() == RouteEditor.Mode.TRACK; }
    /** 点の一覧に替わっているかどうかです。加えた線路の点か、路線がたどる線路の経由点を直しています。 */
    private boolean fixing() { return tracking() || RouteEditor.mode() == RouteEditor.Mode.VIA; }
    /** 点の一覧に並べる点です。路線がたどる線路では、位置が分かるよう駅も並べます。 */
    private List<Route.Stop> points() { return !tracking() ? RouteEditPoints.scope() : RouteEditor.track() == null ? new ArrayList<Route.Stop>() : RouteEditor.track().points; }
    @Override int rows() { return fixing() ? points().size() : list().size(); }
    /** 同じ区間に加えた対の線路が2本以上あり、切り替えのボタンを出すかどうかです。 */
    private boolean several() { return tracking() && RouteEditor.focused() != null && RouteEditor.focused().tracks.size() > 1 && RouteEditor.focused().tracks.contains(RouteEditor.track()); }
    @Override int listTop() { return fixing() && !several() ? LANE_TOP + 2 : LIST_TOP; }

    /** 選んでいる線路の種類です。 */
    private Route.Lane lane() { Route.Span span = RouteEditor.focused(); return span == null ? Route.Lane.SINGLE : span.lane; }
    private boolean laid() { Route.Span span = RouteEditor.focused(); return span != null && !span.tracks.isEmpty(); }
    /** 上下線分離の区間そのものを選んでいるかどうかです。線路は、下のそれぞれの行を選んで編集します。 */
    private boolean pair() { return RouteEditor.focus().track == RouteEditor.Focus.WHOLE && lane() == Route.Lane.SPLIT; }
    /** 反対の線路の行を選んでいて、まだ線路を加えていないかどうかです。 */
    private boolean missing() {
        RouteEditor.Focus focus = RouteEditor.focus();
        return focus.chosen() && focus.track >= 0 && (focus.span >= route.spans.size() || focus.track >= route.spans.get(focus.span).tracks.size());
    }
    /** 選べる種類です。上下線分離の線路の中では、単線と複線だけです。 */
    private Route.Lane[] lanes() { return RouteEditor.focus().track == RouteEditor.Focus.WHOLE ? Route.Lane.values() : new Route.Lane[] {Route.Lane.SINGLE, Route.Lane.DOUBLE}; }

    @Override void begin() { if (RouteEditor.editing() != route || RouteEditor.stationMode()) RouteEditor.open(route); }
    @SuppressWarnings("unchecked") @Override void buttons() {
        buttonList.clear();
        scroll = Math.max(0, Math.min(maxScroll(), scroll));
        int left = left(), panel = panelWidth(), right = left + panel, half = (panel - 4) / 2;
        boolean ready = route.stops.size() > 1;
        buttonList.add(new FitButton.Tool(CONCEAL, right - half, TOOLS_TOP, half, "編集表示を隠す", RouteEditor.concealed()));
        if (fixing()) {
            if (tracking()) {
                GuiButton delete = new FitButton(DELETE, left, TOOLS_TOP, half, "線路を削除");
                delete.enabled = RouteEditor.track() != null;
                buttonList.add(delete);
            }
            if (several()) buttonList.add(new FitButton(OTHER, left, LANE_TOP, half, "線路 " + (RouteEditor.trackAt() + 1) + "/" + RouteEditor.focused().tracks.size()));
            for (int row = 0; row < visibleRows() && scroll + row < rows(); row++) {
                // 路線がたどる線路では、経由点だけを消せます。駅は駅編集画面で消します。
                if (!tracking() && !points().get(scroll + row).via) continue;
                GuiButton remove = new GuiButtonExt(POINT + scroll + row, right - BUTTON, listTop() + row * ROW, BUTTON, 20, "×");
                // 線路には点が2つ要るため、最後の2つは「線路を削除」で消します。
                remove.enabled = !tracking() || rows() > 2;
                buttonList.add(remove);
            }
        } else {
            GuiButton cut = new FitButton.Tool(CUT, left, TOOLS_TOP, half, "区間を分ける", RouteEditor.mode() == RouteEditor.Mode.CUT);
            cut.enabled = ready;
            buttonList.add(cut);
            // 種類を全幅の1/4、線路を編集する2つのボタンを3/8ずつにします。
            int quarter = (panel - 8) / 4, track = (panel - 8 - quarter) / 2;
            boolean chosen = ready && RouteEditor.focus().chosen(), free = chosen && !pair();
            GuiButton lane = new FitButton(LANE, left, LANE_TOP, quarter, (chosen ? lane().label : "種類") + " ▼");
            // 狭い画面では、文字を縮める前に印を省きます。
            if (fontRendererObj != null && fontRendererObj.getStringWidth(lane.displayString) > quarter - 6) lane.displayString = lane().label;
            lane.enabled = chosen && !missing();
            GuiButton other = new FitButton(TRACK, left + quarter + 4, LANE_TOP, track, laid() && !pair() ? "対の線路を修正" : "対の線路を追加");
            other.enabled = free && !missing() && (laid() || lane() == Route.Lane.DOUBLE);
            GuiButton via = new FitButton(VIA, left + quarter + 8 + track, LANE_TOP, panel - quarter - 8 - track, missing() ? "線路を追加" : "辿る線路を修正");
            via.enabled = free;
            buttonList.add(lane); buttonList.add(other); buttonList.add(via);
            List<Row> list = list();
            for (int row = 0; row < visibleRows() && scroll + row < list.size(); row++) if (list.get(scroll + row).remove)
                buttonList.add(new GuiButtonExt(REMOVE + scroll + row, right - BUTTON, listTop() + row * ROW, BUTTON, 20, "×"));
        }
        GuiButton undo = new GuiButtonExt(UNDO, left, height - 24, half, 20, "1つ戻す");
        undo.enabled = RouteEditor.canUndo();
        buttonList.add(undo);
        buttonList.add(new GuiButtonExt(DONE, right - half, height - 24, half, 20, "完了"));
    }
    @Override protected void actionPerformed(GuiButton button) {
        int index = button.id % 1000;
        if (button.id == DONE) { if (!fixing()) { mc.displayGuiScreen(parent); return; } finish(); }
        else if (button.id == UNDO) RouteEditor.undo();
        else if (button.id == CONCEAL) RouteEditor.conceal(!RouteEditor.concealed());
        else if (button.id == CUT) tool(RouteEditor.Mode.CUT);
        else if (button.id == VIA) {
            // 加えた線路では、その線路の点を直します。
            if (RouteEditor.focus().track >= 0) RouteEditor.editTrack(true, RouteEditor.focus().track); else RouteEditor.mode(RouteEditor.Mode.VIA);
            scroll = 0;
        } else if (button.id == LANE) {
            String[] names = new String[lanes().length];
            int chosen = -1;
            for (int i = 0; i < names.length; i++) { names[i] = lanes()[i].label; if (lanes()[i] == lane()) chosen = i; }
            menu = new OptionMenu(left(), LANE_TOP + 20, Math.max(66, button.width), chosen, names);
        } else if (button.id == TRACK) { RouteEditor.editTrack(false, 0); scroll = 0; }
        else if (button.id == OTHER) RouteEditor.editTrack(false, (RouteEditor.trackAt() + 1) % RouteEditor.focused().tracks.size());
        else if (button.id == DELETE) { RouteEditor.deleteTrack(); scroll = 0; show(); }
        else if (button.id >= POINT) { if (index < rows()) RouteEditPoints.erase(points().get(index)); }
        else if (button.id >= REMOVE && index < list().size()) remove(list().get(index));
        save();
        buttons();
    }
    /** 線路の点の編集を終えて、線路の一覧へ戻ります。 */
    private void finish() { RouteEditor.mode(RouteEditor.Mode.SELECT); scroll = 0; show(); }
    /** もう一度押すと、線路を選ぶ状態へ戻ります。 */
    private void tool(RouteEditor.Mode mode) { RouteEditor.mode(RouteEditor.mode() == mode ? RouteEditor.Mode.SELECT : mode); }
    private void remove(Row row) {
        if (!row.remove) return;
        RouteEditor.change(() -> {
            if (row.branch != null) route.parts.remove(row.branch);
            else if (row.focus.track == RouteEditor.Focus.WHOLE) route.merge(row.focus.span);
            else Route.merge(inner(row.focus.span, row.focus.track), row.focus.inner);
        });
        if (row.branch == null) RouteEditor.select(new RouteEditor.Focus(row.focus.track == RouteEditor.Focus.WHOLE ? row.focus.span - 1 : row.focus.span, row.focus.track, Math.max(0, row.focus.inner - 1)));
    }
    void choose(Route.Lane lane) {
        menu = null;
        if (lane != lane()) RouteEditor.change(() -> RouteEditor.ensure().lane = lane);
        save(); buttons();
    }
    /** 線路を選びます。地図は動かしません。 */
    void select(RouteEditor.Focus focus) {
        RouteEditor.select(focus);
        show(); buttons();
    }
    /** 選んだ線路の行を、一覧の見える所へ送ります。 */
    private void show() {
        List<Row> list = list();
        for (int i = 0; i < list.size(); i++) if (list.get(i).focus != null && list.get(i).focus.same(RouteEditor.focus())) scroll = Math.max(i - visibleRows() + 1, Math.min(i, scroll));
    }
    @Override boolean captured(int x, int y, int button) {
        if (menu == null) return false;
        int option = menu.at(x, y);
        if (button == 0 && option >= 0) choose(lanes()[option]); else menu = null;
        return true;
    }
    @Override void panelClicked(int x, int y, int button) {
        if (press(x, y, button) || button != 0) return;
        if (fixing()) {
            // 行をクリックした点を、地図でも目立たせます。
            int index = scroll + (y - listTop()) / ROW;
            RouteEditor.pick(y < listTop() || index >= Math.min(rows(), scroll + visibleRows()) || x < left() || x >= left() + panelWidth() - BUTTON - 2 ? null : points().get(index));
            return;
        }
        int row = (y - listTop()) / ROW;
        List<Row> list = list();
        RouteEditor.Focus focus = y < listTop() || row >= visibleRows() || x < left() || x >= left() + panelWidth() - BUTTON || scroll + row >= list.size() ? null : list.get(scroll + row).focus;
        // 線路の行のほかをクリックしたら、選んだ線路を外します。
        if (focus != null) select(focus); else if (RouteEditor.focus().chosen()) select(RouteEditor.Focus.NONE);
    }
    @Override void edited() {
        if (!fixing()) { show(); return; }
        // 加えた点か動かした点の行を、見える所へ送ります。
        int index = points().indexOf(RouteEditor.picked());
        if (index >= 0) scroll = Math.max(index - visibleRows() + 1, Math.min(index, scroll));
    }
    @Override void wheel(int wheel) { menu = null; super.wheel(wheel); }
    @Override void escape() {
        // 開いている一覧や選んだ操作があれば、先にそれを終えます。
        if (menu != null) menu = null;
        else if (RouteEditor.mode() != RouteEditor.Mode.SELECT) { finish(); buttons(); }
        else super.escape();
    }

    /** 上下線分離の片方の線路の呼び名です。加えた線路は、始点から終点へ向かう側の終点の駅、路線がたどる線路はその反対側の終点の駅で「○○方面」とします。
     * 環状の路線などで決められなければ、「辿る線路」「反対の線路」とします。 */
    static String side(Route route, int index, int track) {
        java.util.List<Route.Stop> named = new java.util.ArrayList<Route.Stop>(route.stops);
        named.removeIf(stop -> stop.via || stop.name.isEmpty());
        if (index >= route.spans.size() || route.loop || named.size() < 2 || named.get(0).sameStation(named.get(named.size() - 1))) return track < 0 ? "辿る線路" : "反対の線路";
        java.util.List<Route.Part> tracks = route.spans.get(index).tracks;
        // 反対の線路がまだなければ、たどる線路は終点の方へ、反対の線路は始点の方へ向かうとします。
        boolean forward = track < 0;
        if (!tracks.isEmpty()) {
            java.util.List<Route.Stop> points = tracks.get(Math.max(0, Math.min(tracks.size() - 1, track))).points;
            boolean added = points.isEmpty() || route.progress(points.get(0)) <= route.progress(points.get(points.size() - 1));
            forward = track < 0 ? !added : added;
        }
        return named.get(forward ? named.size() - 1 : 0).name + "方面";
    }
    /** 上下線分離で両方の線路に同じ駅があるとき、その駅のある線路の呼び名です。なければ空です。 */
    static String bound(Route route, Route.Stop stop) {
        int at = route.stops.indexOf(stop);
        for (int s = 0; s < route.spans.size(); s++) if (route.spans.get(s).lane == Route.Lane.SPLIT) for (int t = 0; t < route.spans.get(s).tracks.size(); t++) {
            java.util.List<Route.Stop> points = route.spans.get(s).tracks.get(t).points;
            boolean here = points.contains(stop);
            if (!here && (at < route.end(s - 1) - 0.05 || at > route.end(s) + 0.05)) continue;
            for (Route.Stop each : here ? route.stops : points) if (each != stop && each.sameStation(stop)) return side(route, s, here ? t : -1);
        }
        return "";
    }
    /** 片方の線路の中の区間の始めと終わりです。 */
    private String describe(int index, int track, int k) {
        List<Route.Span> inner = inner(index, track);
        if (route.stops.isEmpty()) return "全体";
        Route.Span owner = route.spans.get(index);
        List<Route.Stop> points = track < 0 ? null : owner.tracks.get(track).points;
        Route.Stop from = k > 0 ? inner.get(k - 1).end : points != null ? points.get(0) : index == 0 ? route.stops.get(0) : route.spans.get(index - 1).end;
        Route.Stop to = inner.get(k).end != null ? inner.get(k).end : points != null ? points.get(points.size() - 1) : owner.end != null ? owner.end : route.stops.get(route.stops.size() - 1);
        return near(route, from) + " → " + near(route, to);
    }
    /** 区間の始めと終わりを、一番近い駅の名前で表します。 */
    static String describe(Route route, int index) {
        if (route.stops.isEmpty()) return "駅がありません";
        Route.Stop from = index == 0 ? route.stops.get(0) : route.spans.get(index - 1).end;
        Route.Stop to = route.spans.isEmpty() || route.spans.get(index).end == null ? route.stops.get(route.stops.size() - 1) : route.spans.get(index).end;
        return near(route, from) + " → " + near(route, to);
    }
    /** 枝の始めと終わりの駅です。 */
    static String describe(Route route, Route.Part part) {
        java.util.List<Route.Stop> named = new java.util.ArrayList<Route.Stop>(part.points);
        named.removeIf(stop -> stop.via);
        if (named.size() > 1) return named.get(0).name + " → " + named.get(named.size() - 1).name;
        return part.shape.isEmpty() ? near(route, part.points.get(0)) + " → " + near(route, part.points.get(part.points.size() - 1)) : part.shape;
    }
    private static String near(Route route, Route.Stop point) {
        if (!point.via && !point.name.isEmpty()) return point.name;
        String result = null;
        double best = Double.MAX_VALUE;
        for (Route.Stop stop : route.stops) {
            double distance = RouteLayout.length(stop.x - point.x, stop.z - point.z);
            if (!stop.via && !stop.name.isEmpty() && distance < best) { best = distance; result = stop.name + "付近"; }
        }
        return result == null ? Math.round(point.x) + ", " + Math.round(point.z) : result;
    }
    /** 線路の数を、色の帯の本数で示します。 */
    private void band(int x, int y, Route.Lane lane) {
        int rgb = 0xFF000000 | route.rgb();
        if (lane == Route.Lane.SINGLE) { drawRect(x + 2, y, x + 5, y + 20, rgb); return; }
        drawRect(x, y, x + 2, y + 20, rgb); drawRect(x + 5, y, x + 7, y + 20, rgb);
        if (lane == Route.Lane.DOUBLE) for (int rung = y + 3; rung < y + 20; rung += 5) drawRect(x + 2, rung, x + 5, rung + 1, rgb);
    }
    @Override void drawPanel(int mouseX, int mouseY, float ticks) {
        int left = left(), panel = panelWidth();
        title(fixing() ? editedName() : "線路: " + route.name);
        if (fixing()) points(left, panel); else rows(left, panel, mouseX, mouseY);
        RouteListScreen.scrollBar(left + panel + 3, listTop(), visibleRows(), rows(), scroll);
        controls(mouseX, mouseY, ticks, menu != null);
        if (menu != null) menu.draw(fontRendererObj, mouseX, mouseY);
    }
    /** 点の一覧の題です。上下線分離の線路では、どちらの線路かも添えます。 */
    private String editedName() {
        String verb = tracking() && RouteEditor.track() == null ? "を追加" : "を修正";
        RouteEditor.Focus focus = RouteEditor.focus();
        if (tracking() && !RouteEditor.splitTrack()) return "対の線路" + verb;
        return "辿る線路" + verb + (focus.chosen() && focus.track != RouteEditor.Focus.WHOLE ? ": " + side(route, focus.span, focus.track) : "");
    }
    private void rows(int left, int panel, int mouseX, int mouseY) {
        List<Row> list = list();
        for (int row = 0; row < visibleRows() && scroll + row < list.size(); row++) {
            Row each = list.get(scroll + row);
            int y = listTop() + row * ROW, right = left + panel - BUTTON - 2;
            boolean chosen = each.focus != null && each.focus.same(RouteEditor.focus());
            boolean over = each.focus != null && menu == null && mouseX >= left && mouseX < left + panel - BUTTON && mouseY >= y && mouseY < y + 20;
            if (each.focus != null) drawRect(left + each.indent, y, right, y + 20, chosen ? 0x60FFFFFF : over ? 0x38FFFFFF : 0x18FFFFFF);
            int x = left + each.indent + (each.lane == null ? 0 : 14);
            if (each.lane != null) band(left + each.indent + 2, y, each.lane);
            // 「×」のない行も同じ幅を空け、種類の位置を揃えます。種類は右下に小さく添えます。区間の名前が切れるときは、名前を優先します。
            String label = each.focus == null ? "" : each.lane.label;
            int room = right - x - 2, small = fontRendererObj.getStringWidth(label) + 4;
            boolean fits = !label.isEmpty() && fontRendererObj.getStringWidth(each.text) + small <= room;
            fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(each.text, room), x, y + 6, each.focus == null && each.branch == null ? 0xC4C4C4 : 0xFFFFFF);
            if (fits) fontRendererObj.drawStringWithShadow(label, right - small + 2, y + 6, 0xA0A0A0);
        }
    }
    /** 直している線路の点の一覧です。始点から順に並べます。 */
    private void points(int left, int panel) {
        List<Route.Stop> points = points();
        if (tracking() && points.isEmpty()) { fontRendererObj.drawSplitString("左の地図で、線路の始点と終点を順にクリックします。", left, listTop() + 4, panel, 0xE2E2E2); return; }
        for (int row = 0; row < visibleRows() && scroll + row < points.size(); row++) {
            int index = scroll + row, y = listTop() + row * ROW;
            Route.Stop point = points.get(index);
            drawRect(left, y, left + panel - BUTTON - 2, y + 20, point == RouteEditor.picked() ? 0x60FFFFFF : 0x18FFFFFF);
            String name = !tracking() ? point.via ? "経由点" : "駅" : index == 0 ? "始点" : index == points.size() - 1 ? "終点" : point.via ? "点" + (index + 1) : "駅";
            // 駅は白、線路の通り道だけを決める点は灰色で書きます。
            String text = name + ": " + (point.via ? near(route, point) : point.name.isEmpty() ? "名前のない駅" : point.name);
            fontRendererObj.drawStringWithShadow(fontRendererObj.trimStringToWidth(text, panel - BUTTON - 10), left + 4, y + 6, point.via ? 0xB4B4B4 : 0xFFFFFF);
        }
    }
}
