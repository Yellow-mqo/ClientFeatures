package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.core.RailMap;

/** 全画面地図の上で変える、線路と路線図の表示の設定です。地図のMODごとに別のファイルへ保存します。テーマ・線の太さ・モデルの選択は設定画面(RailMapOptions)で変えます。 */
final class RailMapSettings {
    /** 地図に重ねる項目です。それぞれ別に表示・非表示を選べます。 */
    enum Layer {
        TERRAIN("地形", true), RAILS("線路", false), ROUTES("路線図", false), WAYPOINTS("路線図のウェイポイント", false);
        final String label;
        final boolean initial;
        Layer(String label, boolean initial) { this.label = label; this.initial = initial; }
        String key() { return "show." + name().toLowerCase(Locale.ROOT); }
    }
    /** 路線図の、線路のない区間の描き方です。描く線の多い順に並べます。 */
    enum Unbuilt {
        SOLID("全部実線"), DASHED("未開通は破線"), OPENED("開通路線は全線"), HIDDEN("開通のみ実線");
        final String label;
        Unbuilt(String label) { this.label = label; }
    }
    /** 路線図に添える名前です。 */
    enum Text {
        STATIONS("駅名"), ROUTES("路線名");
        final String label;
        Text(String label) { this.label = label; }
        String key() { return "names." + name().toLowerCase(Locale.ROOT); }
    }
    static final int MIN_SIZE = 50, MAX_SIZE = 300, SIZE_STEP = 25;

    private final Path file;
    private final RailMap.Target target;
    private final EnumSet<Layer> layers = EnumSet.noneOf(Layer.class);
    private final EnumSet<Text> texts = EnumSet.allOf(Text.class);
    private final int[] sizes = {100, 100};
    private Unbuilt unbuilt = Unbuilt.HIDDEN;

    RailMapSettings(Path file) { this(file, file, RailMap.Target.XAERO); }
    /** JourneyMapの設定です。まだ保存していなければ、Xaeroの地図の今の設定から始め、その後は別々に変わります。 */
    static RailMapSettings journeyMap(Path file, Path xaero) {
        boolean first = !Files.isRegularFile(file);
        RailMapSettings result = new RailMapSettings(file, first ? xaero : file, RailMap.Target.JOURNEYMAP);
        if (first) result.save();
        return result;
    }
    private RailMapSettings(Path file, Path source, RailMap.Target target) {
        this.file = file; this.target = target;
        for (Layer layer : Layer.values()) show(layer, layer.initial);
        if (!Files.isRegularFile(source)) return;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(source)) { values.load(input); }
        catch (IOException | IllegalArgumentException exception) { XaeroRails.LOG.warn("Could not read the rail map settings", exception); }
        // 0.26.0以前は、1つの表示の種類として保存していました。
        String mode = values.getProperty("mode", "");
        show(Layer.TERRAIN, !mode.equals("LINES") && (!mode.equals("ROUTES") || "MAP".equals(values.getProperty("routeBackground"))));
        show(Layer.RAILS, mode.equals("OVERLAY") || mode.equals("LINES"));
        show(Layer.ROUTES, mode.equals("ROUTES"));
        for (Layer layer : Layer.values()) if (values.containsKey(layer.key())) show(layer, Boolean.parseBoolean(values.getProperty(layer.key())));
        for (Text text : Text.values()) {
            show(text, Boolean.parseBoolean(values.getProperty(text.key(), "true")));
            try { changeSize(text, Integer.parseInt(values.getProperty(text.key() + ".size")) - 100); } catch (NumberFormatException ignored) { }
        }
        // 0.27.0以前は、破線で描くかどうかだけを保存していました。
        if (Boolean.parseBoolean(values.getProperty("unbuiltRoutes"))) unbuilt = Unbuilt.DASHED;
        try { unbuilt = Unbuilt.valueOf(values.getProperty("unbuiltStyle", unbuilt.name())); } catch (IllegalArgumentException ignored) { }
    }

    /** ミニマップを描いている間は、同期していなければミニマップの表示項目で決めます。 */
    boolean shown(Layer layer) {
        if (!apart() || layer == Layer.WAYPOINTS) return layers.contains(layer);
        return options().items.contains(layer == Layer.TERRAIN ? RailMapOptions.Item.TERRAIN : layer == Layer.RAILS ? RailMapOptions.Item.RAILS : RailMapOptions.Item.ROUTES);
    }
    private boolean apart() { return XaeroRails.minimap && !options().items.contains(RailMapOptions.Item.SYNC); }
    void show(Layer layer, boolean value) { if (value) layers.add(layer); else layers.remove(layer); }
    boolean shown(Text text) { return apart() ? options().items.contains(text == Text.STATIONS ? RailMapOptions.Item.STATION_NAMES : RailMapOptions.Item.ROUTE_NAMES) : texts.contains(text); }
    void show(Text text, boolean value) { if (value) texts.add(text); else texts.remove(text); }
    /** 名前の大きさ(%)です。 */
    int size(Text text) { return sizes[text.ordinal()]; }
    void changeSize(Text text, int delta) { sizes[text.ordinal()] = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size(text) + delta)); }
    Unbuilt unbuilt() { return unbuilt; }
    void setUnbuilt(Unbuilt value) { unbuilt = value; }
    private RailMapOptions options() { return RailMap.options(target); }
    /** 地図の背景・駅名・駅のメニューの色です。 */
    RailMapOptions.Tone theme() { return options().theme; }
    int width() { return options().width; }
    /** ミニマップにも表示するかどうかです。 */
    boolean minimap() { return options().minimap; }
    /** 見た目を決める値をまとめたものです。変わったかどうかの判断に使います。 */
    String stamp() {
        StringBuilder items = new StringBuilder();
        for (Layer layer : Layer.values()) items.append(shown(layer) ? 1 : 0);
        for (Text text : Text.values()) items.append(shown(text) ? 1 : 0);
        return items + "/" + Arrays.toString(sizes) + "/" + unbuilt + "/" + theme() + "/" + width();
    }
    /** モデルの選択が変わるたびに増えます。 */
    int version() { return RailMap.version(); }
    /** 重ねて設置したモデルのうち1つでも表示するものがあれば、線路として扱います。 */
    boolean visible(String[] names) {
        Map<String, Boolean> models = options().models;
        for (String name : names) if (RailMapOptions.visible(models, name)) return true;
        return names.length == 0;
    }

    void save() {
        Properties values = new Properties();
        for (Layer layer : Layer.values()) values.setProperty(layer.key(), Boolean.toString(shown(layer)));
        for (Text text : Text.values()) { values.setProperty(text.key(), Boolean.toString(shown(text))); values.setProperty(text.key() + ".size", Integer.toString(size(text))); }
        values.setProperty("unbuiltStyle", unbuilt.name());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream output = Files.newOutputStream(temporary)) { values.store(output, "Rail Map"); }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) { XaeroRails.LOG.warn("Could not save the rail map settings", exception); }
    }
}
