package jp.yellowmqo.clientfeatures.fixes;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.io.*;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.security.PublicKey;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.net.Proxy;
import javax.crypto.SecretKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.login.client.C01PacketEncryptionResponse;
import net.minecraft.network.login.server.S01PacketEncryptionRequest;
import net.minecraft.util.*;
import net.minecraftforge.client.event.GuiScreenEvent;
import io.netty.util.concurrent.GenericFutureListener;

/** 接続画面の操作を保ち、成功時だけメインスレッドで認証情報と暗号化を反映します。 */
public final class LoginRecoveryHooks {
    interface HttpFactory { SessionHttp create(Proxy proxy, BooleanSupplier active, long deadline); }
    static HttpFactory httpFactory = SessionHttp::new;
    private static volatile Job current;
    public static boolean begin(Minecraft minecraft, NetworkManager network, S01PacketEncryptionRequest packet) {
        if (!(MinecraftFixes.sessionActive() || MinecraftFixes.retryActive()) || !(minecraft.currentScreen instanceof GuiConnecting)
            || minecraft.func_147104_D() != null && minecraft.func_147104_D().func_152585_d()) return false;
        Job previous = current; if (previous != null) previous.cancel();
        Job job = new Job(minecraft, network, packet); current = job;
        job.thread.start(); return true;
    }
    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        Job job = currentJob(); if (job == null) return;
        if (!job.status.isEmpty()) {
            Minecraft mc = Minecraft.getMinecraft();
            drawStatus(mc.fontRenderer, job.status, event.gui.width, event.gui.height / 2 - 25);
        }
    }
    static void drawStatus(FontRenderer font, String message, int screenWidth, int y) {
        int width = Math.max(1, Math.min(340, screenWidth - 24));
        // 折り返し領域の位置ではなく、各行の実際の文字幅を基準に中央へ配置します。
        for (Object value : font.listFormattedStringToWidth(message, width)) {
            String line = (String) value;
            font.drawString(line, (screenWidth - font.getStringWidth(line)) / 2, y, 0xFFFFFF);
            y += font.FONT_HEIGHT;
        }
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) currentJob();
    }
    private static Job currentJob() {
        Job job = current; if (job == null) return null;
        if (job.minecraft.currentScreen != job.screen || !job.network.isChannelOpen() || !job.enabled()) {
            job.cancel(); current = null; return null;
        }
        if (!job.authComplete && System.nanoTime() > job.http.deadline) {
            job.network.closeChannel(new ChatComponentText("認証の待ち時間を超えました。もう一度接続してください。"));
            job.cancel(); current = null; return null;
        }
        return job;
    }
    private static final class Job implements LoginRecovery.Actions {
        final Minecraft minecraft;
        final NetworkManager network;
        final S01PacketEncryptionRequest packet;
        final GuiScreen screen;
        final Session original;
        final AtomicBoolean active = new AtomicBoolean(true);
        final SessionHttp http;
        final Thread thread;
        final boolean recovery = MinecraftFixes.sessionActive(), retry = MinecraftFixes.retryActive();
        volatile String status = "認証しています...";
        boolean authComplete;
        SessionAuth auth;
        String hash;
        Job(Minecraft minecraft, NetworkManager network, S01PacketEncryptionRequest packet) {
            this.minecraft = minecraft; this.network = network; this.packet = packet;
            screen = minecraft.currentScreen; original = minecraft.getSession();
            http = httpFactory.create(minecraft.getProxy(), () -> active.get() && network.isChannelOpen(), System.nanoTime() + 25000000000L);
            thread = new Thread(this::run, "ClientFeatures Session Recovery"); thread.setDaemon(true);
        }
        boolean enabled() { return (!recovery || MinecraftFixes.sessionActive()) && (!retry || MinecraftFixes.retryActive()); }
        void cancel() { active.set(false); http.cancel(); thread.interrupt(); }
        @Override public void check() throws IOException { http.check(); }
        @Override public void join(String token) throws IOException { http.join(original.func_148256_e().getId(), token, hash); }
        private SessionAuth auth() throws IOException {
            if (auth == null) auth = SessionAuth.find(minecraft.mcDataDir, original.func_148256_e().getId(), http);
            return auth;
        }
        @Override public String cached(String rejected) throws IOException { return auth().cached(rejected); }
        @Override public String refresh() throws IOException { return auth().refresh(); }
        @Override public void status(String value) { status = value; }
        @Override public void pause(long milliseconds, String value) throws IOException {
            status(value);
            if (milliseconds > (http.deadline - System.nanoTime()) / 1000000)
                throw new IOException("認証サーバーが待機を要求しています。時間を空けて接続し直してください。");
            long end = System.nanoTime() + milliseconds * 1000000;
            while (System.nanoTime() < end) {
                check();
                try { Thread.sleep(Math.min(100, Math.max(1, (end - System.nanoTime()) / 1000000))); }
                catch (InterruptedException exception) { Thread.currentThread().interrupt(); check(); }
            }
        }
        void run() {
            try {
                SecretKey secret = CryptManager.createNewSharedKey(); PublicKey key = packet.func_149608_d();
                hash = new BigInteger(CryptManager.getServerIdHash(packet.func_149609_c(), key, secret)).toString(16);
                String token = LoginRecovery.run(original.getToken(), recovery, retry, this);
                minecraft.func_152344_a(() -> {
                    if (!active.get() || !network.isChannelOpen() || minecraft.currentScreen != screen || minecraft.getSession() != original || !enabled()) return;
                    try {
                        if (!token.equals(original.getToken())) replaceSession(minecraft, new Session(auth.name, original.getPlayerID(), token, "mojang"));
                        authComplete = true;
                        status = "接続を続行しています...";
                        network.scheduleOutboundPacket(new C01PacketEncryptionResponse(secret, key, packet.func_149607_e()),
                            (GenericFutureListener<io.netty.util.concurrent.Future<? super Void>>) future -> {
                                if (future.isSuccess() && active.get() && network.isChannelOpen()) network.enableEncryption(secret);
                            });
                    } catch (ReflectiveOperationException exception) { fail("セッションを反映できませんでした。Minecraftを起動し直してください。"); }
                });
            } catch (InterruptedIOException ignored) { }
            catch (IOException exception) { fail(exception.getMessage()); }
            catch (RuntimeException | LinkageError exception) { fail("認証の自動復旧に失敗しました。ランチャーからログインし直してください。"); }
        }
        void fail(String message) {
            minecraft.func_152344_a(() -> {
                if (active.get() && network.isChannelOpen() && minecraft.currentScreen == screen) network.closeChannel(new ChatComponentText(message));
            });
        }
    }
    private static void replaceSession(Minecraft minecraft, Session session) throws ReflectiveOperationException {
        for (String name : new String[] {"session", "field_71449_j"}) {
            try { Field field = Minecraft.class.getDeclaredField(name); field.setAccessible(true); field.set(minecraft, session); return; }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException("Minecraftのセッション");
    }
}
