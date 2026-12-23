package jp.yellowmqo.clientfeatures.xaerorails;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class RouteBookTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private RouteBook book;
    private Path folder;

    @Before public void initialize() { folder = temporary.getRoot().toPath().resolve("world/0"); book = new RouteBook(folder); }

    private Route add(String name, String... stations) {
        Route route = book.create();
        route.name = name;
        for (String station : stations) route.stops.add(new Route.Stop(station, route.stops.size() * 100, 0, station.isEmpty()));
        book.save(route);
        return route;
    }
    @Test public void routesBecomeReadableFilesThatAnotherFolderCanUse() throws Exception {
        Route route = add("中央線/快速", "新宿", "", "中野");
        route.symbol = "JC"; route.loop = true; route.setRgb(0x123456); book.save(route);
        Path file = folder.resolve("中央線_快速.json");
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(text, text.contains("新宿") && text.contains("#123456"));
        Path shared = temporary.getRoot().toPath().resolve("shared"); Files.createDirectories(shared);
        Files.copy(file, shared.resolve("a.json"));
        Route read = new RouteBook(shared).routes().get(0);
        assertEquals("中央線/快速", read.name); assertEquals("JC", read.symbol); assertTrue(read.loop); assertEquals(0x123456, read.rgb());
        assertEquals(2, read.stations()); assertTrue(read.stops.get(1).via);
    }
    @Test public void renamingMovesTheFileAndSameNamesKeepSeparateFiles() {
        Route first = add("A", "x"), second = add("A", "y");
        assertTrue(Files.exists(folder.resolve("A.json")) && Files.exists(folder.resolve("A-2.json")));
        first.name = "B"; book.save(first);
        assertFalse(Files.exists(folder.resolve("A.json"))); assertTrue(Files.exists(folder.resolve("B.json")));
        assertEquals(2, new RouteBook(folder).routes().size());
        book.delete(first);
        assertTrue("消した路線は控えが残ります", Files.exists(folder.resolve("B.json.bak")));
        assertEquals(1, new RouteBook(folder).routes().size());
    }
    @Test public void filesAddedFromOutsideAreLoadedAndBrokenFilesAreKept() throws Exception {
        add("A", "x", "y");
        assertFalse("自分で保存した内容は読み直しません", book.reload());
        Files.write(folder.resolve("broken.json"), "{".getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("list.json"), "{\"stops\":[null]}".getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("hand.json"), "{\"name\":\"手書き\",\"color\":\"red\",\"stops\":[{\"name\":\"z\",\"x\":1,\"z\":2}]}".getBytes(StandardCharsets.UTF_8));
        assertTrue(book.reload());
        assertEquals(2, book.routes().size()); assertTrue(Files.exists(folder.resolve("broken.json")));
        for (Route route : book.routes()) assertTrue(route.rgb() >= 0);
    }
    @Test public void orderAndStationNamesApplyToEveryRoute() {
        Route a = add("A", "新宿", "中野"), b = add("B", "新宿", "渋谷");
        book.arrange(java.util.Arrays.asList(0, 1), java.util.Arrays.asList(b, a));
        assertSame(b, book.routes().get(0)); assertEquals("B", new RouteBook(folder).routes().get(0).name);
        book.rename(a, a.stops.get(0), "Shinjuku");
        assertEquals("Shinjuku", b.stops.get(0).name); assertEquals("渋谷", b.stops.get(1).name);
        book.rename(a, a.stops.get(0), "");
        assertFalse("名前を消しても駅のままです", a.stops.get(0).via); a.stops.get(0).via = true; book.rename(a, a.stops.get(0), "中央"); assertFalse("経由点に名前を付けると駅になります", a.stops.get(0).via); assertFalse(b.stops.get(0).via);
    }
    @Test public void clickPrefersTheNearestStationAndFallsBackToAPassingPoint() {
        java.util.List<Route.Stop> stations = java.util.Arrays.asList(new Route.Stop("A", 0, 0, false), new Route.Stop("B", 10, 0, false));
        assertEquals("B", RouteEditPoints.pick(stations, 7, 0, 20).name);
        Route.Stop via = RouteEditPoints.pick(stations, 50, 0, 20);
        assertTrue(via.via); assertEquals(50, via.x, 0);
    }
    @Test public void settingsRemainAfterRestart() {
        Path file = temporary.getRoot().toPath().resolve("rail.properties");
        RailMapSettings settings = new RailMapSettings(file);
        assertEquals(RailMapSettings.Unbuilt.HIDDEN, settings.unbuilt());
        settings.show(RailMapSettings.Layer.ROUTES, true); settings.show(RailMapSettings.Layer.TERRAIN, false); settings.setUnbuilt(RailMapSettings.Unbuilt.DASHED); settings.save();
        settings = new RailMapSettings(file);
        assertTrue(settings.shown(RailMapSettings.Layer.ROUTES)); assertFalse(settings.shown(RailMapSettings.Layer.TERRAIN)); assertEquals(RailMapSettings.Unbuilt.DASHED, settings.unbuilt());
    }
}
