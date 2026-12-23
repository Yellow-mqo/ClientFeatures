package jp.yellowmqo.clientfeatures.framescope.client;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Tone;
import jp.yellowmqo.clientfeatures.framescope.gui.HudLayoutScreen;
import jp.yellowmqo.clientfeatures.framescope.overlay.HudPosition;
import jp.yellowmqo.clientfeatures.framescope.overlay.WorldInfoOverlay;
import jp.yellowmqo.clientfeatures.framescope.overlay.WorldInfoLine;
import static jp.yellowmqo.clientfeatures.framescope.overlay.WorldInfoLine.LINE_COLOR;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.apache.logging.log4j.LogManager;

public final class WorldInfoClient {
    private static final String[] DIRECTIONS = {
        "SOUTH (Positive Z)", "WEST (Negative X)", "NORTH (Negative Z)", "EAST (Positive X)"
    };
    private static final double NOMINAL_TPS = 20.0, NOMINAL_MSPT = 50.0;
    private static final long LIVE_INTERVAL_NANOS = 25_000_000L;
    private static final long PING_INTERVAL_NANOS = 50_000_000L;
    private static final long STATISTICS_INTERVAL_NANOS = 500_000_000L;
    private volatile ServerTickEstimate remote;
    private final ServerPing serverPing = new ServerPing();
    private Entity movementSource;
    private double x, y, z, speed, horizontalSpeed;
    private final Readings readings = new Readings();
    private WorldInfoLine[] lines;
    private WorldInfoLine[] renderedLines;
    private WorldInfoConfig renderedConfig;
    private int renderedWidth, renderedHeight;
    private WorldInfoOverlay hud;

    @SubscribeEvent public void connected(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        remote = null;
        if (event.isLocal) return;
        try {
            io.netty.channel.ChannelPipeline pipeline = event.manager.channel().pipeline();
            if (pipeline.get("packet_handler") == null || pipeline.get("clientfeatures_tps") != null) return;
            ServerTickEstimate estimate = new ServerTickEstimate();
            pipeline.addBefore("packet_handler", "clientfeatures_tps", estimate);
            remote = estimate;
        } catch (RuntimeException exception) {
            LogManager.getLogger("ClientFeatures/MiniF3").debug("時刻同期パケットを監視できません", exception);
        }
    }

    @SubscribeEvent public void disconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        remote = null;
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || !(WorldInfoConfig.miniEnabled && WorldInfoConfig.current().enabled
                || mc.currentScreen instanceof HudLayoutScreen)) {
            movementSource = null;
            horizontalSpeed = speed = 0;
            return;
        }
        Entity source = mc.thePlayer.ridingEntity == null ? mc.thePlayer : mc.thePlayer.ridingEntity;
        horizontalSpeed = speed = 0;
        if (source == movementSource) {
            horizontalSpeed = Math.hypot(source.posX - x, source.posZ - z);
            speed = Math.hypot(horizontalSpeed, source.posY - y);
            // ワープや瞬間移動の差分を速度として扱いません。
            if (speed > 32) horizontalSpeed = speed = 0;
        }
        movementSource = source;
        x = source.posX; y = source.posY; z = source.posZ;
    }

    @SubscribeEvent public void refresh(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getMinecraft();
        WorldInfoConfig config = WorldInfoConfig.current();
        boolean editing = mc.currentScreen instanceof HudLayoutScreen;
        long now = System.nanoTime();
        if (mc.theWorld != null && (editing || WorldInfoConfig.miniEnabled && config.enabled && config.visible(Line.PING))) {
            serverPing.poll(now);
        } else serverPing.clear();
        if (mc.theWorld == null || mc.thePlayer == null || !WorldInfoConfig.miniEnabled || !config.enabled) {
            readings.clear();
            lines = null;
            return;
        }
        if (editing) return;
        lines = readLines(mc, config, readings, now);
    }

    @SubscribeEvent public void overlay(RenderGameOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        WorldInfoConfig config = WorldInfoConfig.current();
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !WorldInfoConfig.miniEnabled || !config.enabled
                || mc.gameSettings.showDebugInfo || mc.currentScreen instanceof HudLayoutScreen || lines == null) return;
        int width = event.resolution.getScaledWidth(), height = event.resolution.getScaledHeight();
        if (lines != renderedLines || config != renderedConfig || width != renderedWidth || height != renderedHeight) {
            hud = new WorldInfoOverlay(mc.fontRenderer, config, lines, width, height, false);
            renderedLines = lines;
            renderedConfig = config;
            renderedWidth = width;
            renderedHeight = height;
        }
        hud.draw(HudPosition.pixel(config.x, width, hud.width), HudPosition.pixel(config.y, height, hud.height));
    }

    public WorldInfoLine[] readLines(Minecraft mc, WorldInfoConfig config, Readings sample, long now) {
        Entity player = mc.thePlayer;
        if (player == null || mc.theWorld == null) return new WorldInfoLine[Line.values().length];
        boolean first = sample.world != mc.theWorld || sample.config != config || sample.lines == null;
        boolean liveDue = first || now - sample.liveAt >= LIVE_INTERVAL_NANOS;
        boolean live = liveDue && (config.visible(Line.COORDINATES) || config.visible(Line.ROTATION)
            || config.visible(Line.DIRECTION) || config.visible(Line.SPEED) || config.visible(Line.HORIZONTAL_SPEED));
        int worldMinute = sample.worldMinute;
        if (liveDue) {
            sample.liveAt = now;
            if (config.visible(Line.WORLD_TIME)) {
                worldMinute = (int) (Math.floorMod(mc.theWorld.getWorldTime(), 24000L) * 1440L / 24000L + 360) % 1440;
            }
        }
        boolean worldTime = config.visible(Line.WORLD_TIME) && (first || worldMinute != sample.worldMinute);
        boolean statistics = (config.visible(Line.MEMORY) || config.visible(Line.TPS) || config.visible(Line.MSPT))
            && (first || now - sample.statisticsAt >= STATISTICS_INTERVAL_NANOS);
        boolean ping = config.visible(Line.PING) && (first || now - sample.pingAt >= PING_INTERVAL_NANOS);
        boolean showClock = config.visible(Line.CLOCK);
        long clockMillis = showClock ? System.currentTimeMillis() : 0L;
        long clockSecond = Math.floorDiv(clockMillis, 1000L);
        boolean clock = showClock && (first || clockSecond != sample.clockSecond);
        if (!first && !live && !worldTime && !statistics && !ping && !clock) return sample.lines;
        WorldInfoLine[] result = first ? new WorldInfoLine[Line.values().length] : sample.lines.clone();
        if (live) {
            readLive(mc, config, result);
        }
        if (worldTime) {
            result[Line.WORLD_TIME.ordinal()] = new WorldInfoLine(format("MC time: %02d:%02d", worldMinute / 60, worldMinute % 60));
            sample.worldMinute = worldMinute;
        }
        if (statistics) {
            readStatistics(mc, config, result, now);
            sample.statisticsAt = now;
        }
        if (ping) {
            readPing(mc, config, result, now);
            sample.pingAt = now;
        }
        if (clock) {
            result[Line.CLOCK.ordinal()] = new WorldInfoLine(config.formatClock(
                Instant.ofEpochMilli(clockMillis).atZone(ZoneId.systemDefault())));
            sample.clockSecond = clockSecond;
        }
        sample.world = mc.theWorld;
        sample.config = config;
        sample.lines = result;
        return result;
    }

    private void readLive(Minecraft mc, WorldInfoConfig config, WorldInfoLine[] result) {
        Entity player = mc.thePlayer;
        Entity view = mc.renderViewEntity == null ? player : mc.renderViewEntity;
        result[Line.COORDINATES.ordinal()] = new WorldInfoLine(config.formatCoordinates(player.posX, player.boundingBox.minY, player.posZ));
        result[Line.ROTATION.ordinal()] = new WorldInfoLine(format("Yaw: %.1f° / Pitch: %.1f°",
            MathHelper.wrapAngleTo180_float(view.rotationYaw), view.rotationPitch));
        result[Line.DIRECTION.ordinal()] = new WorldInfoLine(facing(view.rotationYaw));
        readSpeedLines(config, result, speed, horizontalSpeed);
    }

    static void readSpeedLines(WorldInfoConfig config, WorldInfoLine[] result, double speed, double horizontalSpeed) {
        boolean showSpeed = config.visible(Line.SPEED);
        boolean showHorizontal = config.visible(Line.HORIZONTAL_SPEED);
        result[Line.SPEED.ordinal()] = null;
        result[Line.HORIZONTAL_SPEED.ordinal()] = null;
        String horizontal = showHorizontal ? format("%.2f %s", horizontalSpeed * config.speedUnit.factor, config.speedUnit.label) : "";
        if (showSpeed) {
            String speedText = format("Speed: %.2f %s", speed * config.speedUnit.factor, config.speedUnit.label);
            result[Line.SPEED.ordinal()] = showHorizontal
                ? new WorldInfoLine(new String[] {speedText + " / ", "H: " + horizontal}, LINE_COLOR, config.color(Line.HORIZONTAL_SPEED))
                : new WorldInfoLine(speedText);
        } else if (showHorizontal) {
            result[Line.HORIZONTAL_SPEED.ordinal()] = new WorldInfoLine("Horizontal Speed: " + horizontal);
        }
    }

    private void readStatistics(Minecraft mc, WorldInfoConfig config, WorldInfoLine[] result, long now) {
        Runtime runtime = Runtime.getRuntime();
        long mib = 1024 * 1024;
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        double mspt = integratedMspt(mc.getIntegratedServer());
        ServerTickEstimate estimate = remote;
        double estimatedTps = estimate == null ? Double.NaN : estimate.tps(now);
        long percent = max == 0 ? 0 : used * 100 / max;
        Tone tone = percent >= 90 ? Tone.DANGER : percent >= 75 ? Tone.WARNING : Tone.NORMAL;
        int memoryColor = config.numberColor(tone);
        result[Line.MEMORY.ordinal()] = new WorldInfoLine(new String[] {"Mem: ", Long.toString(percent), "% ",
            Long.toString(used / mib), "/", Long.toString(max / mib), "MB"},
            LINE_COLOR, memoryColor, LINE_COLOR, memoryColor, LINE_COLOR, memoryColor, LINE_COLOR);
        readTickLines(config, result, mspt, estimatedTps);
    }

    private void readPing(Minecraft mc, WorldInfoConfig config, WorldInfoLine[] result, long now) {
        if (mc.getIntegratedServer() == null) {
            long ping = serverPing.read(mc.func_147104_D(), playerPing(mc), now);
            Tone pingTone = ping >= 200 ? Tone.DANGER : ping >= 100 ? Tone.WARNING : Tone.NORMAL;
            result[Line.PING.ordinal()] = ping < 0 ? new WorldInfoLine("Ping: --")
                : new WorldInfoLine(new String[] {"Ping: ", ping == 0 ? "<1" : Long.toString(ping), " ms"},
                    LINE_COLOR, config.numberColor(pingTone), LINE_COLOR);
        } else {
            serverPing.clear();
            result[Line.PING.ordinal()] = new WorldInfoLine("Ping: --");
        }
    }

    static String facing(float yaw) { return "Facing: " + DIRECTIONS[MathHelper.floor_double(yaw / 90.0 + 0.5) & 3]; }

    static void readTickLines(WorldInfoConfig config, WorldInfoLine[] result, double measuredMspt, double estimatedTps) {
        boolean measured = Double.isFinite(measuredMspt) && measuredMspt > 0;
        double tps = measured ? Math.min(NOMINAL_TPS, 1000 / measuredMspt)
            : Double.isFinite(estimatedTps) && estimatedTps > 0 ? Math.min(NOMINAL_TPS, estimatedTps) : NOMINAL_TPS;
        // リモートでは処理時間を直接取れないため、時刻同期で観測した1tickの平均間隔を使います。
        double mspt = measured ? measuredMspt : tps == NOMINAL_TPS ? NOMINAL_MSPT : 1000 / tps;
        Tone tpsTone = tps <= 15 ? Tone.DANGER : tps < 18 ? Tone.WARNING : Tone.NORMAL;
        Tone msptTone = mspt >= 1000.0 / 15 ? Tone.DANGER : mspt > NOMINAL_MSPT ? Tone.WARNING : Tone.NORMAL;
        boolean showTps = config.visible(Line.TPS);
        boolean showMspt = config.visible(Line.MSPT);
        result[Line.TPS.ordinal()] = null;
        result[Line.MSPT.ordinal()] = null;
        String msptText = showMspt ? format("%.2f", mspt) : "";
        if (showTps) {
            String tpsText = format("%.1f", tps);
            int tpsColor = config.numberColor(tpsTone);
            result[Line.TPS.ordinal()] = showMspt
                ? new WorldInfoLine(new String[] {"TPS: ", tpsText, " / ", "MSPT: ", msptText},
                    LINE_COLOR, tpsColor, LINE_COLOR, config.color(Line.MSPT), config.numberColor(msptTone))
                : new WorldInfoLine(new String[] {"TPS: ", tpsText}, LINE_COLOR, tpsColor);
        } else if (showMspt) {
            result[Line.MSPT.ordinal()] = new WorldInfoLine(new String[] {"MSPT: ", msptText},
                LINE_COLOR, config.numberColor(msptTone));
        }
    }

    public static final class Readings {
        private World world;
        private WorldInfoConfig config;
        private WorldInfoLine[] lines;
        private long liveAt, statisticsAt, pingAt, clockSecond;
        private int worldMinute;

        private void clear() {
            world = null;
            config = null;
            lines = null;
        }
    }

    private static double integratedMspt(MinecraftServer server) {
        if (server == null) return Double.NaN;
        long nanos = 0;
        int samples = 0;
        for (long time : server.tickTimeArray) if (time > 0) {
            nanos += time;
            samples++;
        }
        return samples == 0 ? Double.NaN : nanos / (samples * 1_000_000D);
    }

    private static int playerPing(Minecraft mc) {
        NetHandlerPlayClient handler = mc.getNetHandler();
        if (handler == null) return -1;
        String name = mc.thePlayer.getCommandSenderName();
        for (Object entry : handler.playerInfoList.toArray()) {
            GuiPlayerInfo player = (GuiPlayerInfo) entry;
            if (name.equals(player.name)) return player.responseTime;
        }
        return -1;
    }

    private static String format(String format, Object... arguments) { return String.format(Locale.ROOT, format, arguments); }
}
