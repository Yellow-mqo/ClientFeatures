package jp.yellowmqo.clientfeatures.framescope.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.fps.FpsSnapshot;
import jp.yellowmqo.clientfeatures.framescope.fps.FpsStatistics;
import jp.yellowmqo.clientfeatures.framescope.fps.FrameTimeCollector;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.gui.HudLayoutScreen;
import jp.yellowmqo.clientfeatures.gui.FeatureScreen;
import jp.yellowmqo.clientfeatures.gui.MiniF3Screen;
import jp.yellowmqo.clientfeatures.gui.SettingsScreen;
import jp.yellowmqo.clientfeatures.framescope.overlay.FpsOverlayRenderer;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class FrameScopeClient {

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private final KeyBinding openConfigKey = new KeyBinding(
        "key.framescope.open_config",
        Keyboard.KEY_F8,
        "key.categories.clientfeatures");
    private final FpsStatistics statistics = new FpsStatistics();
    private final FpsOverlayRenderer renderer = new FpsOverlayRenderer();

    private FrameTimeCollector collector = new FrameTimeCollector(FrameScopeConfig.windowSeconds);
    private FpsSnapshot snapshot = FpsSnapshot.EMPTY;
    private World measuredWorld;
    private long lastStatisticsUpdateNanos;
    private long lastInstantaneousUpdateNanos;
    private long worldEnteredNanos;
    private long previousInstantaneousFrameNanos;
    private boolean statisticsUpdateStarted;
    private boolean instantaneousUpdateStarted;
    private boolean warmingUp;
    private boolean previousInstantaneousFrameAvailable;

    public KeyBinding getOpenConfigKey() {
        return openConfigKey;
    }
    public FpsSnapshot snapshot() { return snapshot; }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        long nowNanos = System.nanoTime();
        if (!WorldInfoConfig.miniEnabled || !FrameScopeConfig.enabled) {
            if (measuredWorld != null) resetForWorld(null, nowNanos);
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        World currentWorld = minecraft.theWorld;
        if (currentWorld != measuredWorld) {
            resetForWorld(currentWorld, nowNanos);
        }

        boolean worldAvailable = currentWorld != null;
        long instantaneousFrameTime = captureInstantaneousFrameTime(nowNanos, worldAvailable);
        if (!worldAvailable) {
            return;
        }

        boolean active = Display.isActive();
        if (warmingUp) {
            long warmupNanos = FrameScopeConfig.warmupSeconds * 1_000_000_000L;
            if (nowNanos - worldEnteredNanos < warmupNanos) {
                collector.reset();
                updateInstantaneousFps(nowNanos, instantaneousFrameTime);
                return;
            }
            warmingUp = false;
            collector.reset();
        }

        collector.recordFrame(nowNanos, active);
        if (!active) {
            statisticsUpdateStarted = false;
            snapshot = FpsSnapshot.currentOnly(snapshot.getInstantaneousFps());
            updateInstantaneousFps(nowNanos, instantaneousFrameTime);
            return;
        }
        if (!collector.hasSamples()) {
            return;
        }

        long updateIntervalNanos = FrameScopeConfig.updateNanos(FrameScopeConfig.updateIntervalMillis);
        if (!statisticsUpdateStarted || nowNanos - lastStatisticsUpdateNanos >= updateIntervalNanos) {
            snapshot = statistics.calculate(collector.copyFrameTimes());
            lastStatisticsUpdateNanos = nowNanos;
            statisticsUpdateStarted = true;
            lastInstantaneousUpdateNanos = nowNanos;
            instantaneousUpdateStarted = true;
            return;
        }

        long instantaneousIntervalNanos = FrameScopeConfig.updateNanos(FrameScopeConfig.instantaneousUpdateIntervalMillis);
        if (!instantaneousUpdateStarted || nowNanos - lastInstantaneousUpdateNanos >= instantaneousIntervalNanos) {
            updateInstantaneousFps(nowNanos, instantaneousFrameTime);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !openConfigKey.isPressed()) {
            return;
        }

        final Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.currentScreen instanceof SettingsScreen || minecraft.currentScreen instanceof HudLayoutScreen) return;
        minecraft.displayGuiScreen(new MiniF3Screen(new FeatureScreen(minecraft.currentScreen)).initialTab());
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || !WorldInfoConfig.miniEnabled
                || minecraft.currentScreen instanceof HudLayoutScreen) {
            return;
        }
        renderer.render(minecraft, event.resolution, snapshot);
    }

    private void resetForWorld(World currentWorld, long nowNanos) {
        measuredWorld = currentWorld;
        collector.reset();
        warmingUp = currentWorld != null;
        worldEnteredNanos = nowNanos;
        previousInstantaneousFrameAvailable = false;
        snapshot = warmingUp ? FpsSnapshot.WARMING_UP : FpsSnapshot.EMPTY;
        statisticsUpdateStarted = false;
        instantaneousUpdateStarted = false;
    }

    private long captureInstantaneousFrameTime(long nowNanos, boolean worldAvailable) {
        if (!worldAvailable) {
            previousInstantaneousFrameAvailable = false;
            return 0L;
        }
        if (!previousInstantaneousFrameAvailable) {
            previousInstantaneousFrameNanos = nowNanos;
            previousInstantaneousFrameAvailable = true;
            return 0L;
        }

        long frameTime = nowNanos - previousInstantaneousFrameNanos;
        previousInstantaneousFrameNanos = nowNanos;
        return frameTime > 0L ? frameTime : 0L;
    }

    private void updateInstantaneousFps(long nowNanos, long frameTimeNanos) {
        if (frameTimeNanos == 0L) {
            return;
        }
        long intervalNanos = FrameScopeConfig.updateNanos(FrameScopeConfig.instantaneousUpdateIntervalMillis);
        if (!instantaneousUpdateStarted || nowNanos - lastInstantaneousUpdateNanos >= intervalNanos) {
            snapshot = snapshot.withInstantaneousFps(NANOS_PER_SECOND / frameTimeNanos);
            lastInstantaneousUpdateNanos = nowNanos;
            instantaneousUpdateStarted = true;
        }
    }

    public void applyConfigurationChanges() {
        collector = new FrameTimeCollector(FrameScopeConfig.windowSeconds);
        resetForWorld(Minecraft.getMinecraft().theWorld, System.nanoTime());
    }
}

