package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * 同梱した実在の路線(関東)です。tools/build_rail_routes.pyで作ります。データは© OpenStreetMap contributors、ODbL 1.0です。
 * 座標は、基準の緯度での1メートルを1単位とするWebメルカトルで持ちます。xは東、zは南が正です。
 */
final class RouteCatalog {
    static final double LATITUDE = 35.68, LONGITUDE = 139.76;
    private static final double RADIUS = 6378137 * Math.cos(Math.toRadians(LATITUDE));

    static final class Entry {
        String name, symbol;
        /** 枝として一緒に扱う路線の名前です。空なら、この線が1つの路線です。 */
        String parent;
        final List<Entry> branches = new ArrayList<Entry>();
        int rgb;
        boolean loop;
        double[] x, z;
        /** 名前が空のものは、ほかの路線へ合流する終点です。駅としては扱いません。 */
        String[] stations;
        double[] stationX, stationZ;
        /** 駅番号(JY17など。なければ空)、ふりがな、ローマ字です。 */
        String[] codes, kana, roman;
        private List<Entry> family() {
            List<Entry> result = new ArrayList<Entry>(branches);
            result.add(0, this);
            return result;
        }
        /** この路線か枝にある、一番近い同じ名前の駅の(線, 番号)です。なければnullを返します。座標は実在の路線のものです。 */
        Map.Entry<Entry, Integer> station(String name, double x, double z) {
            Map.Entry<Entry, Integer> result = null;
            double best = Double.MAX_VALUE;
            for (Entry entry : family()) for (int i = 0; i < entry.stations.length; i++) if (same(entry.stations[i], name) && !name.isEmpty()) {
                double distance = Math.hypot(entry.stationX[i] - x, entry.stationZ[i] - z);
                if (distance < best) { best = distance; result = new AbstractMap.SimpleEntry<Entry, Integer>(entry, i); }
            }
            return result;
        }
        int stationCount() {
            int result = 0;
            Set<String> names = new HashSet<String>();
            for (Entry entry : family()) for (String station : entry.stations) if (!station.isEmpty() && (entry == this || names.add(station))) { result++; names.add(station); }
            return result;
        }
    }
    /** 会社で表記の違う「ケ」と「ヶ」は、同じ字とみなします。 */
    static boolean same(String a, String b) { return a.replace('ケ', 'ヶ').equals(b.replace('ケ', 'ヶ')); }
    /** 途中の区間だけ、地図での表記を変える路線です。路線名、区間の始めの駅、終わりの駅、区間の表記、区間の外の表記(なければ路線名)の順です。 */
    private static final String[][] CAPTIONS = {{"JR青梅線", "青梅", "奥多摩", "JR青梅線(東京アドベンチャーライン)"}, {"JR京浜東北線・根岸線", "横浜", "大船", "JR根岸線", "JR京浜東北線"}};
    static String[] caption(String route) {
        for (String[] each : CAPTIONS) if (each[0].equals(route)) return each;
        return null;
    }
    /**
     * 2つ以上を表示している間だけ、始めの駅からこの駅までを1本の線にまとめ、名前を並べて表記する路線です。
     * まとめる終わりの駅と、路線名の順です。表示している路線のうち、先に書いた路線の線と色で描きます。上から順にまとめます。
     */
    static final String[][] SHARED = {{"大宮", "JR宇都宮線", "JR高崎線"}, {"大宮", "東北新幹線", "上越新幹線", "北陸新幹線"}, {"高崎", "上越新幹線", "北陸新幹線"}};
    static boolean shares(String route) {
        for (String[] each : SHARED) if (Arrays.asList(each).indexOf(route) > 0) return true;
        return false;
    }
    /** まとめた区間の表記です。「JR」と「新幹線」は、1度だけ書きます。 */
    static String join(List<String> names) {
        String start = "JR", end = "新幹線";
        for (String name : names) { if (!name.startsWith("JR")) start = ""; if (!name.endsWith("新幹線")) end = ""; }
        StringBuilder result = new StringBuilder(start);
        for (int i = 0; i < names.size(); i++) result.append(i == 0 ? "" : "・").append(names.get(i), start.length(), names.get(i).length() - end.length());
        return result.append(end).toString();
    }
    /** 枝も含めた、すべての線です。 */
    final List<Entry> all = new ArrayList<Entry>();
    /** 登録できる路線です。枝は含みません。 */
    final List<Entry> entries = new ArrayList<Entry>();
    final String date;
    private final Map<String, Entry> byName = new HashMap<String, Entry>();
    private static RouteCatalog instance;

    private RouteCatalog(DataInputStream input) throws IOException {
        if (input.readInt() != 2) throw new IOException("Unsupported route data");
        date = input.readUTF();
        for (int count = input.readUnsignedShort(); count > 0; count--) {
            Entry entry = new Entry();
            entry.name = input.readUTF(); entry.parent = input.readUTF(); entry.symbol = input.readUTF(); entry.rgb = input.readInt(); entry.loop = input.readBoolean();
            int size = number(input), latitude = 0, longitude = 0;
            entry.x = new double[size]; entry.z = new double[size];
            for (int i = 0; i < size; i++) {
                latitude += number(input); longitude += number(input);
                entry.x[i] = x(longitude / 1e6); entry.z[i] = z(latitude / 1e6);
            }
            size = number(input);
            entry.stations = new String[size]; entry.stationX = new double[size]; entry.stationZ = new double[size];
            entry.codes = new String[size]; entry.kana = new String[size]; entry.roman = new String[size];
            for (int i = 0; i < size; i++) {
                entry.stations[i] = input.readUTF();
                entry.stationZ[i] = z(number(input) / 1e6); entry.stationX[i] = x(number(input) / 1e6);
                entry.codes[i] = input.readUTF(); entry.kana[i] = input.readUTF(); entry.roman[i] = input.readUTF();
            }
            all.add(entry); byName.put(entry.name, entry);
        }
        for (Entry entry : all) if (entry.parent.isEmpty()) entries.add(entry); else byName.get(entry.parent).branches.add(entry);
    }
    static double x(double longitude) { return Math.toRadians(longitude - LONGITUDE) * RADIUS; }
    static double z(double latitude) { return (mercator(LATITUDE) - mercator(latitude)) * RADIUS; }
    private static double mercator(double latitude) { return Math.log(Math.tan(Math.PI / 4 + Math.toRadians(latitude) / 2)); }
    private static int number(DataInputStream input) throws IOException {
        int result = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int value = input.readUnsignedByte();
            result |= (value & 127) << shift;
            if (value < 128) return result >>> 1 ^ -(result & 1);
        }
        throw new IOException("Invalid number in the route data");
    }
    Entry find(String name) { return name == null ? null : byName.get(name); }

    /** 実在の路線から作っていない駅の、名前で探した読みです。(ふりがな, ローマ字)の順で、なければnullを返します。 */
    String[] reading(String name) {
        for (Entry entry : all) for (int i = 0; i < entry.stations.length; i++) if (!name.isEmpty() && same(entry.stations[i], name)) return new String[] {entry.kana[i], entry.roman[i]};
        return null;
    }

    static synchronized RouteCatalog get() {
        if (instance != null) return instance;
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(
            RouteCatalog.class.getResourceAsStream("/assets/clientfeatures/xaero/kanto_routes.bin"))))) { return instance = new RouteCatalog(input); }
        catch (IOException exception) { throw new IllegalStateException("Could not read the bundled route data", exception); }
    }
}
