package jp.yellowmqo.clientfeatures.framescope.client;

import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line;
import jp.yellowmqo.clientfeatures.framescope.overlay.WorldInfoLine;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class WorldInfoClientTest {
    // 初期設定では一部の行だけを表示するため、表示の組み合わせを確かめるテストは全行を表示した状態から始めます。
    private static WorldInfoConfig allVisible() {
        WorldInfoConfig config = new WorldInfoConfig();
        for (Line line : Line.values()) config.setVisible(line, true);
        return config;
    }

    @Test public void tickReadoutUsesMeasuredValuesThenRemoteCadenceThenNominalValues() {
        assertTickReadouts(8.28, 12.0, "TPS: 20.0", "MSPT: 8.28");
        assertTickReadouts(Double.NaN, 16, "TPS: 16.0", "MSPT: 62.50");
        assertTickReadouts(Double.NaN, Double.NaN, "TPS: 20.0", "MSPT: 50.00");
    }

    private static void assertTickReadouts(double measured, double estimated, String tps, String mspt) {
        WorldInfoLine[] lines = new WorldInfoLine[Line.values().length];
        WorldInfoClient.readTickLines(allVisible(), lines, measured, estimated);
        assertEquals(tps + " / " + mspt, lines[Line.TPS.ordinal()].text);
        assertNull(lines[Line.MSPT.ordinal()]);
    }

    @Test public void tickRowsUseTheVisibilityOfEachMetric() {
        WorldInfoConfig config = allVisible();
        WorldInfoLine[] lines = new WorldInfoLine[Line.values().length];
        config.setVisible(Line.TPS, false);
        WorldInfoClient.readTickLines(config, lines, 8.28, 12.0);
        assertNull(lines[Line.TPS.ordinal()]);
        assertEquals("MSPT: 8.28", lines[Line.MSPT.ordinal()].text);
        config.setVisible(Line.TPS, true);
        config.setVisible(Line.MSPT, false);
        WorldInfoClient.readTickLines(config, lines, 8.28, 12.0);
        assertEquals("TPS: 20.0", lines[Line.TPS.ordinal()].text);
        assertNull(lines[Line.MSPT.ordinal()]);
        config.setVisible(Line.TPS, false);
        WorldInfoClient.readTickLines(config, lines, 8.28, 12.0);
        assertNull(lines[Line.TPS.ordinal()]);
        assertNull(lines[Line.MSPT.ordinal()]);
    }

    @Test public void speedRowsShareOneLineWhenBothAreVisible() {
        WorldInfoConfig config = allVisible();
        WorldInfoLine[] lines = new WorldInfoLine[Line.values().length];
        WorldInfoClient.readSpeedLines(config, lines, 0.5, 0.25);
        assertEquals("Speed: 10.00 m/s / H: 5.00 m/s", lines[Line.SPEED.ordinal()].text);
        assertNull(lines[Line.HORIZONTAL_SPEED.ordinal()]);
        config.setVisible(Line.SPEED, false);
        WorldInfoClient.readSpeedLines(config, lines, 0.5, 0.25);
        assertNull(lines[Line.SPEED.ordinal()]);
        assertEquals("Horizontal Speed: 5.00 m/s", lines[Line.HORIZONTAL_SPEED.ordinal()].text);
        config.setVisible(Line.HORIZONTAL_SPEED, false);
        WorldInfoClient.readSpeedLines(config, lines, 0.5, 0.25);
        assertNull(lines[Line.SPEED.ordinal()]);
        assertNull(lines[Line.HORIZONTAL_SPEED.ordinal()]);
        config.setVisible(Line.SPEED, true);
        WorldInfoClient.readSpeedLines(config, lines, 0.5, 0.25);
        assertEquals("Speed: 10.00 m/s", lines[Line.SPEED.ordinal()].text);
        assertNull(lines[Line.HORIZONTAL_SPEED.ordinal()]);
    }

    @Test public void coordinateAndFacingReadoutsMatchMinecraftAxes() {
        assertEquals("X: 12 / Y: 34 / Z: -57", new WorldInfoConfig().formatCoordinates(12.8, 34.2, -56.2));
        assertEquals("Facing: NORTH (Negative Z)", WorldInfoClient.facing(180));
        assertEquals("Facing: EAST (Positive X)", WorldInfoClient.facing(-90));
        assertEquals("Facing: SOUTH (Positive Z)", WorldInfoClient.facing(44));
        assertEquals("Facing: WEST (Negative X)", WorldInfoClient.facing(45));
        assertEquals("Facing: NORTH (Negative Z)", WorldInfoClient.facing(135));
    }

    @Test public void coordinatesAllowReorderedAndOmittedAxes() {
        WorldInfoConfig config = new WorldInfoConfig();
        config.coordinatePattern = "({z}, {x})";
        assertEquals("(-57, 12)", config.formatCoordinates(12.8, 34.2, -56.2));
        config.coordinatePattern = "{x} / {q}";
        assertEquals("X: 12 / Y: 34 / Z: -57", config.formatCoordinates(12.8, 34.2, -56.2));
    }

    @Test public void coordinatesAllowMixedDecimalPrecision() {
        WorldInfoConfig config = new WorldInfoConfig();
        config.coordinatePattern = "{x}, {y:1}, {z:2} / {z:6}";
        assertEquals("12, 34.2, -56.24 / -56.236000", config.formatCoordinates(12.8, 34.16, -56.236));
        config.coordinatePattern = "{x:7}";
        assertEquals("X: 12 / Y: 34 / Z: -57", config.formatCoordinates(12.8, 34.2, -56.2));
    }

    @Test public void anUnreportedPlayerPingDoesNotBecomeAZeroMillisecondReading() {
        ServerPing ping = new ServerPing();
        assertEquals(-1, ping.read(null, 0, 1_000_000));
        assertEquals(37, ping.read(null, 37, 2_000_000));
    }
}
