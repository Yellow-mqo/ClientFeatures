package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.UUID;
import java.util.function.LongSupplier;
import jp.yellowmqo.clientfeatures.skin.SkinCache;

/** HTTPの制限応答を画像なしの成功と区別し、公式の公開データだけを取得します。 */
final class SkinHttp {
    interface Connections { HttpURLConnection open(URL url) throws IOException; }
    private final Connections connections;
    private final LongSupplier clock;
    SkinHttp(Connections connections, LongSupplier clock) { this.connections = connections; this.clock = clock; }

    SkinRequests.Image fetch(SkinRequests.Input input) throws IOException {
        try {
            String encoded = input.textures;
            if (encoded == null) {
                JsonObject profile = object(new String(read(new URL("https://sessionserver.mojang.com/session/minecraft/profile/"
                    + input.id.toString().replace("-", "") + "?unsigned=true"), 256 * 1024), StandardCharsets.UTF_8));
                if (!profile.has("id") || !profile.get("id").getAsString().equalsIgnoreCase(input.id.toString().replace("-", "")))
                    throw new IOException("取得したプロフィールのアカウントが一致しません");
                JsonArray properties = profile.getAsJsonArray("properties");
                if (properties != null) for (JsonElement element : properties) {
                    JsonObject property = element.getAsJsonObject();
                    if ("textures".equals(property.get("name").getAsString())) encoded = property.get("value").getAsString();
                }
                if (encoded == null) throw new IOException("プロフィールのスキン情報がありません");
            }
            JsonObject payload = object(new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8));
            JsonObject textures = payload.getAsJsonObject("textures");
            if (textures == null) throw new IOException("スキン情報の形式が不正です");
            if (!textures.has("SKIN")) return new SkinRequests.Image(null);
            JsonObject skin = textures.getAsJsonObject("SKIN");
            URL url = new URL(skin.get("url").getAsString());
            if (!("http".equals(url.getProtocol()) || "https".equals(url.getProtocol()))
                    || !"textures.minecraft.net".equalsIgnoreCase(url.getHost()) || url.getPort() != -1
                    || url.getUserInfo() != null || url.getQuery() != null || url.getRef() != null
                    || !url.getPath().matches("/texture/[0-9a-fA-F]{32,128}"))
                throw new IOException("公式のスキン画像URLではありません");
            JsonObject metadata = skin.getAsJsonObject("metadata");
            boolean slim = metadata != null && metadata.has("model") && "slim".equals(metadata.get("model").getAsString());
            return new SkinRequests.Image(SkinCache.decode(read(new URL("https://textures.minecraft.net" + url.getPath()), SkinCache.MAX_BYTES), slim));
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException | NullPointerException exception) {
            throw new IOException("スキンの取得結果を解析できません", exception);
        }
    }
    /** プレイヤー名(MCID)から現在のUUIDを調べます。該当するアカウントがなければnullを返します。 */
    UUID resolve(String name) throws IOException {
        if (name == null || !name.matches("[A-Za-z0-9_]{1,16}")) throw new IOException("プレイヤー名の形式が不正です");
        IOException failure = null;
        for (String base : new String[] {"https://api.mojang.com/users/profiles/minecraft/", "https://api.minecraftservices.com/minecraft/profile/lookup/name/"}) {
            try {
                byte[] body = read(new URL(base + name), 64 * 1024, true);
                if (body == null || body.length == 0) return null;
                JsonObject profile = object(new String(body, StandardCharsets.UTF_8));
                String id = profile.get("id").getAsString();
                if (!id.matches("[0-9a-fA-F]{32}") || !name.equalsIgnoreCase(profile.get("name").getAsString()))
                    throw new IOException("取得したプロフィールの名前が一致しません");
                return new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16), Long.parseUnsignedLong(id.substring(16), 16));
            } catch (SkinRequests.Retry retry) {
                throw retry;
            } catch (IOException exception) {
                // 一方の取得先が使えなければ、もう一方の公式の取得先で調べます。
                failure = exception;
            } catch (JsonParseException | IllegalStateException | IllegalArgumentException | NullPointerException | UnsupportedOperationException exception) {
                failure = new IOException("プロフィールの検索結果を解析できません", exception);
            }
        }
        throw failure;
    }
    private static JsonObject object(String json) throws IOException {
        JsonElement element = new JsonParser().parse(json);
        if (!element.isJsonObject()) throw new IOException("プロフィールがJSONオブジェクトではありません");
        return element.getAsJsonObject();
    }
    private byte[] read(URL url, int limit) throws IOException { return read(url, limit, false); }
    /** missingAllowedでは、該当なし(HTTP 204・404)をnullで返します。 */
    private byte[] read(URL url, int limit, boolean missingAllowed) throws IOException {
        HttpURLConnection connection = connections.open(url);
        try {
            connection.setConnectTimeout(10000); connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "ClientFeatures/MinecraftFixes (Minecraft 1.7.10)");
            int status = connection.getResponseCode();
            if (status == 429 || status == 503) throw new SkinRequests.Retry("スキン取得先が待機を要求しました: HTTP " + status,
                retryAfter(connection.getHeaderField("Retry-After"), clock.getAsLong()), true);
            if (missingAllowed && (status == 204 || status == 404)) return null;
            if (status != 200) throw new IOException("スキン取得先の応答が不正です: HTTP " + status);
            if (connection.getContentLengthLong() > limit) throw new IOException("スキンの取得結果が大きすぎます");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() > limit - count) throw new IOException("スキンの取得結果が大きすぎます");
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        } finally { connection.disconnect(); }
    }
    static long retryAfter(String value, long now) {
        if (value != null) {
            try { return Math.max(SkinRequests.MIN_RETRY, Math.multiplyExact(Long.parseLong(value.trim()), 1000)); }
            catch (RuntimeException ignored) { /* 日時による指定も確認します。 */ }
            try { return Math.max(SkinRequests.MIN_RETRY, ZonedDateTime.parse(value.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now); }
            catch (RuntimeException ignored) { /* 読めない応答では既定の待機時間を使います。 */ }
        }
        return SkinRequests.MIN_RETRY;
    }
}
