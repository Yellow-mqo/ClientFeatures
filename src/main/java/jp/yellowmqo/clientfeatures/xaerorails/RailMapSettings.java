package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.core.XaeroTools;

/** 全画面地図の上で変える、線路と路線図の表示の設定です。テーマ・線の太さ・モデルの選択は設定画面(RailMapOptions)で変えます。 */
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
    private final EnumSet<Layer> layers = EnumSet.noneOf(Layer.class);
    private final EnumSet<Text> texts = EnumSet.allOf(Text.class);
    private final int[] sizes = {100, 100};
    private Unbuilt unbuilt = Unbuilt.HIDDEN;

    RailMapSettings(Path file) {
        this.file = file;
        for (Layer layer : Layer.values()) show(layer, layer.initial);
        if (!Files.isRegularFile(file)) return;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(file)) { values.load(input); }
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

    boolean shown(Layer layer) { return layers.contains(layer); }
    void show(Layer layer, boolean value) { if (value) layers.add(layer); else layers.remove(layer); }
    boolean shown(Text text) { return texts.contains(text); }
    void show(Text text, boolean value) { if (value) texts.add(text); else texts.remove(text); }
    /** 名前の大きさ(%)です。 */
    int size(Text text) { return sizes[text.ordinal()]; }
    void changeSize(Text text, int delta) { sizes[text.ordinal()] = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size(text) + delta)); }
    Unbuilt unbuilt() { return unbuilt; }
    void setUnbuilt(Unbuilt value) { unbuilt = value; }
    private static RailMapOptions options() { return XaeroTools.railMapOptions(); }
    /** 地図の背景・駅名・駅のメニューの色です。 */
    RailMapOptions.Tone theme() { return options().theme; }
    int width() { return options().width; }
    /** モデルの選択が変わるたびに増えます。 */
    int version() { return XaeroTools.railMapVersion(); }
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
            try (OutputStream output = Files.newOutputStream(temporary)) { values.store(output, "Xaero Rail Map"); }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) { XaeroRails.LOG.warn("Could not save the rail map settings", exception); }
    }
}
