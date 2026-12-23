package jp.yellowmqo.clientfeatures.framescope.client;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.OldServerPinger;
import org.apache.logging.log4j.LogManager;

final class ServerPing {
    private static final long INTERVAL = 15_000_000_000L, EXPIRES = 60_000_000_000L;
    private static final long TIMEOUT = 8_000_000_000L;
    private ServerData server;
    private Request request;
    private long lastAttempt, lastResponse, latency = -1;

    long read(ServerData current, int playerPing, long now) {
        if (current != server) {
            clear();
            server = current;
        }
        if (playerPing > 0) { cancelRequest(); return playerPing; }
        if (server == null) return -1;
        if (request == null && (lastAttempt == 0 || now - lastAttempt >= INTERVAL)) {
            request = new Request(server);
            lastAttempt = now;
            request.start();
        }
        return latency >= 0 && now - lastResponse <= EXPIRES ? latency : -1;
    }

    void poll(long now) {
        if (request == null || !request.ready) return;
        if (request.failed || now - lastAttempt >= TIMEOUT) { cancelRequest(); return; }
        try {
            request.pinger.func_147223_a();
            if (request.data.pingToServer >= 0) {
                latency = request.data.pingToServer;
                lastResponse = now;
                cancelRequest();
            }
        } catch (RuntimeException exception) {
            LogManager.getLogger("ClientFeatures/MiniF3").debug("サーバー一覧の応答時間を読み取れません", exception);
            cancelRequest();
        }
    }

    void clear() {
        cancelRequest();
        server = null;
        latency = -1;
        lastAttempt = lastResponse = 0;
    }

    private void cancelRequest() {
        if (request == null) return;
        request.cancel();
        request = null;
    }

    private static final class Request implements Runnable {
        final OldServerPinger pinger = new OldServerPinger();
        final ServerData data;
        volatile boolean ready;
        boolean failed;
        private boolean canceled;

        Request(ServerData source) {
            data = new ServerData(source.serverName, source.serverIP);
            data.pingToServer = -1;
        }

        void start() {
            Thread worker = new Thread(this, "ClientFeatures Ping");
            worker.setDaemon(true);
            worker.start();
        }

        @Override public void run() {
            try { pinger.func_147224_a(data); }
            catch (Exception | LinkageError exception) {
                failed = true;
                LogManager.getLogger("ClientFeatures/MiniF3").debug("サーバーの応答時間を計測できません", exception);
            } finally {
                synchronized (this) {
                    ready = true;
                    if (canceled) pinger.func_147226_b();
                }
            }
        }

        synchronized void cancel() {
            canceled = true;
            if (ready) pinger.func_147226_b();
        }
    }
}
