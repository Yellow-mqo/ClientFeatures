package jp.yellowmqo.clientfeatures.xaerorails;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/** 線路の記録と路線の保存先です。Xaeroがない環境でも同じフォルダーを使えるよう、Xaeroと同じ規則でワールドの名前を決めます。 */
final class RailWorld {
    /** サーバーで、Xaeroがワールドを1つだけ持つときの地図の名前です。 */
    static final String SERVER_MAP = "mw$default";
    private RailWorld() { }

    /** 今いるワールド・次元の記録を選び、線路を記録してよいときにtrueを返します。 */
    static boolean select(Minecraft mc) {
        boolean single = mc.getIntegratedServer() != null;
        ServerData server = mc.func_147104_D();
        String world = single ? single(mc.getIntegratedServer().getFolderName()) : server(server == null ? null : server.serverIP);
        open(mc, world, mc.theWorld.provider.dimensionId, single ? "" : SERVER_MAP);
        return XaeroRails.store.ready();
    }
    static void open(Minecraft mc, String world, int dimension, String map) {
        Path game = mc.mcDataDir.toPath();
        XaeroRails.dimension = dimension;
        XaeroRails.switchStore(game.resolve("XaeroRailMap").resolve(stableId(world) + "." + dimension).resolve(stableId(map == null ? "" : map) + ".rails"),
            game.resolve("RailRoutes").resolve(RouteBook.folderName(world)).resolve(Integer.toString(dimension)));
    }
    static String single(String folder) { return folder.replace("_", "^us^").replace("[", "%lb%").replace("]", "%rb%"); }
    /** ポートと末尾の点を除いた、サーバーのアドレスによる名前です。 */
    static String server(String address) {
        if (address == null) return "Multiplayer_Unknown";
        int port = address.indexOf(':') != address.lastIndexOf(':') ? address.lastIndexOf("]:") + 1 : address.indexOf(':');
        if (port > 0) address = address.substring(0, port);
        while (address.endsWith(".")) address = address.substring(0, address.length() - 1);
        return "Multiplayer_" + address.replace("[", "").replace("]", "").replace(":", "§");
    }
    static String stableId(String id) { return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString(); }
}
