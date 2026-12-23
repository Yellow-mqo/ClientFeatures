package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

/** 認証専用の通信です。転送先を固定し、応答本文やトークンをログへ出しません。 */
class SessionHttp {
    static final class Failure extends IOException {
        final int status;
        final boolean invalid;
        final long retryAfter;
        Failure(String message, int status, boolean invalid, long retryAfter) {
            super(message); this.status = status; this.invalid = invalid; this.retryAfter = retryAfter;
        }
        boolean retryable() { return status == 0 || status == 429 || status >= 500; }
    }
    final Proxy proxy;
    final BooleanSupplier active;
    final long deadline;
    volatile HttpURLConnection connection;
    long serverTime = System.currentTimeMillis();
    SessionHttp(Proxy proxy, BooleanSupplier active, long deadline) { this.proxy = proxy; this.active = active; this.deadline = deadline; }
    void cancel() { HttpURLConnection current = connection; if (current != null) current.disconnect(); }
    void check() throws IOException {
        if (!active.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("接続を取り消しました");
        if (System.nanoTime() > deadline) throw new Failure("認証の待ち時間を超えました。もう一度接続してください。", 408, false, 0);
    }
    JsonObject request(String endpoint, String body, String contentType, Map<String, String> headers) throws IOException {
        check();
        URL url = new URL(endpoint);
        if (!url.getProtocol().equals("https") || !(url.getHost().equals("login.live.com") || url.getHost().equals("device.auth.xboxlive.com")
            || url.getHost().equals("sisu.xboxlive.com") || url.getHost().equals("xsts.auth.xboxlive.com")
            || url.getHost().equals("login.microsoftonline.com") || url.getHost().equals("user.auth.xboxlive.com")
            || url.getHost().equals("api.minecraftservices.com") || url.getHost().equals("sessionserver.mojang.com")))
            throw new IOException("認証の接続先が不正です");
        HttpURLConnection current = open(url);
        connection = current;
        try {
            check();
            int timeout = (int) Math.max(1, Math.min(6000, (deadline - System.nanoTime()) / 1000000));
            current.setConnectTimeout(timeout); current.setReadTimeout(timeout);
            current.setInstanceFollowRedirects(false); current.setUseCaches(false);
            current.setRequestProperty("Accept", "application/json");
            current.setRequestProperty("User-Agent", "ClientFeatures/SessionRecovery");
            for (Map.Entry<String, String> header : headers.entrySet()) current.setRequestProperty(header.getKey(), header.getValue());
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                current.setRequestMethod("POST"); current.setDoOutput(true);
                current.setRequestProperty("Content-Type", contentType);
                current.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = current.getOutputStream()) { output.write(bytes); }
            }
            int status = current.getResponseCode();
            serverTime = current.getHeaderFieldDate("Date", System.currentTimeMillis());
            if (status == 204) return new JsonObject();
            String text;
            try (InputStream input = status >= 400 ? current.getErrorStream() : current.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                if (input != null) {
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = input.read(buffer)) != -1) {
                        check(); if (bytes.size() + count > 1048576) throw new IOException("認証サーバーの応答が大きすぎます");
                        bytes.write(buffer, 0, count);
                    }
                }
                text = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
            if (status < 200 || status >= 300) {
                boolean invalid = false;
                if (url.getHost().equals("sessionserver.mojang.com") && status == 403) {
                    try { invalid = "ForbiddenOperationException".equals(string(new JsonParser().parse(text).getAsJsonObject(), "error")); }
                    catch (RuntimeException ignored) { }
                }
                throw new Failure("認証通信に失敗しました (HTTP " + status + ")", status, invalid, retryAfter(current));
            }
            try { return new JsonParser().parse(text).getAsJsonObject(); }
            catch (RuntimeException exception) { throw new Failure("認証サーバーの応答を読み取れませんでした", 502, false, 0); }
        } catch (SocketTimeoutException exception) { check(); throw new Failure("認証サーバーとの通信がタイムアウトしました", 0, false, 0); }
        catch (Failure | InterruptedIOException exception) { throw exception; }
        catch (javax.net.ssl.SSLHandshakeException exception) { throw new Failure("認証通信の証明書を確認できません。Javaの更新を確認してください。", 495, false, 0); }
        catch (IOException exception) { check(); throw new Failure("認証サーバーとの通信に失敗しました", 0, false, 0); }
        finally { current.disconnect(); connection = null; }
    }
    JsonObject json(String endpoint, JsonObject body, Map<String, String> headers) throws IOException {
        return request(endpoint, body == null ? null : body.toString(), "application/json; charset=utf-8", headers);
    }
    HttpURLConnection open(URL url) throws IOException { return (HttpURLConnection) url.openConnection(proxy); }
    void join(UUID id, String token, String hash) throws IOException {
        JsonObject body = new JsonObject(); body.addProperty("accessToken", token);
        body.addProperty("selectedProfile", id.toString().replace("-", "")); body.addProperty("serverId", hash);
        json("https://sessionserver.mojang.com/session/minecraft/join", body, Collections.emptyMap());
    }
    static String string(JsonObject object, String key) throws IOException {
        try {
            String value = object.get(key).getAsString();
            if (value.isEmpty()) throw new IOException("認証情報が不足しています");
            return value;
        } catch (RuntimeException exception) { throw new IOException("認証サーバーの応答が不正です"); }
    }
    static long retryAfter(HttpURLConnection connection) {
        String header = connection.getHeaderField("Retry-After");
        if (header == null) return 0;
        try { return Math.max(0, Math.min(Long.parseLong(header), Long.MAX_VALUE / 1000)) * 1000; }
        catch (NumberFormatException ignored) { return Math.max(0, connection.getHeaderFieldDate("Retry-After", System.currentTimeMillis()) - System.currentTimeMillis()); }
    }
}
