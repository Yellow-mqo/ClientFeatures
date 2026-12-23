package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import java.util.function.Supplier;

/** 今の地図に記録した線路を、モデルごとに集計します。設定画面から使うため、Xaeroのクラスには依存しません。 */
public final class RailModels {
    /** 1つのモデルの集計です。 */
    public static final class Entry {
        public final String model;
        public int count;
        public double length;
        Entry(String model) { this.model = model; }
    }
    /** 記録した線路です。ワールドに入っていないときはnullを返します。 */
    static volatile Supplier<List<RailLine>> source = () -> null;

    private RailModels() {}
    /** ワールドに入っていないときと、Rail Mapが動いていないときは空です。 */
    public static List<Entry> current() {
        List<RailLine> lines = source.get();
        return lines == null ? Collections.<Entry>emptyList() : entries(lines);
    }
    /** 長く使われているモデルから順に並べます。 */
    static List<Entry> entries(List<RailLine> lines) {
        Map<String, Entry> found = new HashMap<String, Entry>();
        for (RailLine line : lines) for (String model : line.models) {
            Entry entry = found.get(model);
            if (entry == null) found.put(model, entry = new Entry(model));
            entry.count++; entry.length += line.length;
        }
        List<Entry> result = new ArrayList<Entry>(found.values());
        result.sort(Comparator.<Entry>comparingDouble(entry -> -entry.length).thenComparing(entry -> entry.model));
        return result;
    }
}
