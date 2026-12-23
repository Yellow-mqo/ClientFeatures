package jp.yellowmqo.clientfeatures.xaerorails;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;

/** RTMの線路をリフレクションで読みます。RTMのクラスを直接参照しないため、未導入の環境でも読み込めます。 */
final class RtmRails {
    private static final int MAX_SAMPLES = 512;
    private final Class<?> base, core, block;
    private final Method railMaps, property, length, position, height;
    private final Field model, subRails;
    // 線路の形は設置し直すまで変わらないため、経路のオブジェクトが同じ間は前回の記録を使います。
    private final Map<TileEntity, Cached> cache = new WeakHashMap<TileEntity, Cached>();

    private static final class Cached {
        final Object map;
        final RailLine line;
        Cached(Object map, RailLine line) { this.map = map; this.line = line; }
    }

    RtmRails(ClassLoader loader) throws ReflectiveOperationException {
        base = Class.forName("jp.ngt.rtm.rail.TileEntityLargeRailBase", false, loader);
        core = Class.forName("jp.ngt.rtm.rail.TileEntityLargeRailCore", false, loader);
        block = Class.forName("jp.ngt.rtm.rail.BlockLargeRailBase", false, loader);
        Class<?> map = Class.forName("jp.ngt.rtm.rail.util.RailMap", false, loader);
        railMaps = core.getMethod("getAllRailMaps");
        property = core.getMethod("getProperty");
        length = map.getMethod("getLength");
        position = map.getMethod("getRailPos", int.class, int.class);
        height = map.getMethod("getRailHeight", int.class, int.class);
        model = property.getReturnType().getField("railModel");
        Field sub = null;
        try { sub = core.getField("subRails"); } catch (NoSuchFieldException ignored) { /* 重ねて設置する機能のない版です。 */ }
        subRails = sub;
    }
    boolean isRail(TileEntity tile) { return base.isInstance(tile); }
    boolean isCore(TileEntity tile) { return core.isInstance(tile); }
    boolean isRail(Block value) { return block.isInstance(value); }

    String[] models(TileEntity tile) throws ReflectiveOperationException {
        Set<String> names = new LinkedHashSet<String>();
        Object main = property.invoke(tile);
        if (main != null) add(names, main);
        if (subRails != null) for (Object sub : (Collection<?>) subRails.get(tile)) add(names, sub);
        return names.toArray(new String[0]);
    }
    private void add(Set<String> names, Object value) throws ReflectiveOperationException {
        String name = (String) model.get(value);
        if (name != null && !name.isEmpty()) names.add(name);
    }
    /** コアの線路を読み取ります。線路の形が届いていないときはnullを返します。 */
    RailLine line(TileEntity tile) throws ReflectiveOperationException {
        Object[] maps = (Object[]) railMaps.invoke(tile);
        if (maps == null || maps.length == 0 || maps[0] == null) return null;
        String[] models = models(tile);
        Cached cached = cache.get(tile);
        if (cached != null && cached.map == maps[0] && cached.line.x == tile.xCoord && cached.line.y == tile.yCoord
                && cached.line.z == tile.zCoord && Arrays.equals(cached.line.models, models)) return cached.line;
        List<float[]> paths = new ArrayList<float[]>();
        for (Object map : maps) {
            float[] path = map == null ? null : sample(map, tile);
            if (path != null) paths.add(path);
        }
        if (paths.isEmpty()) return null;
        RailLine line = new RailLine(tile.xCoord, tile.yCoord, tile.zCoord, models, paths.toArray(new float[0][]));
        cache.put(tile, new Cached(maps[0], line));
        return line;
    }
    private float[] sample(Object map, TileEntity tile) throws ReflectiveOperationException {
        double total = ((Number) length.invoke(map)).doubleValue();
        if (!(total > 0) || Double.isInfinite(total)) return null;
        int split = (int) Math.max(1, Math.min(MAX_SAMPLES, Math.ceil(total)));
        float[] points = new float[(split + 1) * 3];
        for (int i = 0; i <= split; i++) {
            // RTMの座標は[0]がz、[1]がxです。
            double[] point = (double[]) position.invoke(map, split, i);
            double y = ((Number) height.invoke(map, split, i)).doubleValue();
            points[i * 3] = (float) (point[1] - tile.xCoord);
            points[i * 3 + 1] = (float) (y - tile.yCoord);
            points[i * 3 + 2] = (float) (point[0] - tile.zCoord);
            for (int axis = 0; axis < 3; axis++) if (Float.isNaN(points[i * 3 + axis]) || Float.isInfinite(points[i * 3 + axis])) return null;
        }
        return RailLine.simplify(points);
    }
}
