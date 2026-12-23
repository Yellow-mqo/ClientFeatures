package jp.yellowmqo.clientfeatures.xaerorails;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class RouteBadgeTest {
    /** 実在の路線の記号を一覧の画像にし、枠の色と文字が描かれることを確かめます。 */
    @Test public void everyCatalogSymbolIsDrawn() throws Exception {
        Map<String, RouteCatalog.Entry> entries = new TreeMap<String, RouteCatalog.Entry>();
        for (RouteCatalog.Entry entry : RouteCatalog.get().all) if (!entry.symbol.isEmpty()) {
            RouteBadge.Style style = RouteBadge.style(entry);
            String key = entry.symbol + style.form + style.color;
            if (!entries.containsKey(key)) entries.put(key, entry);
        }
        int columns = 8, cell = 150, rows = (entries.size() + columns - 1) / columns, i = 0;
        BufferedImage sheet = new BufferedImage(columns * cell, rows * 90, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0xF4F4F0)); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setFont(new java.awt.Font("Yu Gothic UI", java.awt.Font.PLAIN, 11));
        for (RouteCatalog.Entry entry : entries.values()) {
            RouteBadge.Style style = RouteBadge.style(entry);
            for (int size : new int[] {11, 22, 24, 33, 60}) {
                BufferedImage image = RouteBadge.image(entry.symbol, style, size);
                Set<Integer> colors = new HashSet<Integer>();
                for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) if (image.getRGB(x, y) >>> 24 > 200) colors.add(image.getRGB(x, y));
                assertTrue(entry.name + " " + size, colors.size() > 3);
            }
            int x = i % columns * cell + 4, y = i / columns * 90 + 4;
            g.drawImage(RouteBadge.image(entry.symbol, style, 60), x, y, null);
            g.drawImage(RouteBadge.image(entry.symbol, style, 24), x + 66, y, null);
            g.drawImage(RouteBadge.image(entry.symbol, style, 22), x + 94, y, null);
            g.drawImage(RouteBadge.image(entry.symbol, style, 11), x + 120, y, null);
            // 駅番号を入れると、記号だけのときと違う絵になり、小さくしても下半分に文字が残ります。
            BufferedImage plain = RouteBadge.image(entry.symbol, style, 60), numbered = RouteBadge.image(entry.symbol, "17", style, 60);
            g.drawImage(numbered, x + 66, y + 26, 36, 36, null); g.drawImage(RouteBadge.image(entry.symbol, "17", style, 42), x + 104, y + 24, null);
            int changed = 0;
            for (int py = 0; py < 60; py++) for (int px = 0; px < 60; px++) if (numbered.getRGB(px, py) != plain.getRGB(px, py)) changed++;
            assertTrue(entry.name + " " + changed, changed > 50);
            g.setColor(Color.BLACK); g.drawString(entry.name, x, y + 76); i++;
        }
        g.dispose();
        File file = new File("build/test-output/route-badges.png"); file.getParentFile().mkdirs(); ImageIO.write(sheet, "png", file);
    }
    /** 記号のない新幹線には、その路線か同じ会社の近い路線の図記号を使います。 */
    @Test public void shinkansenLinesUseTheSignOfTheirCompany() throws Exception {
        int lines = 0;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) if (entry.name.contains("新幹線")) {
            lines++;
            RouteBadge.Style style = RouteBadge.style(entry);
            assertEquals(RouteBadge.SHINKANSEN, RouteBadge.symbol(entry)); assertEquals(RouteBadge.Form.SHINKANSEN, style.form);
            assertEquals(entry.name, entry.name.startsWith("東海道") ? ShinkansenBadge.TOKAIDO : ShinkansenBadge.TOHOKU, style.train);
            assertEquals(style.train.color, style.color);
            assertEquals("色を変えた路線", 0x123456, RouteBadge.style(entry.name, RouteBadge.SHINKANSEN, 0x123456, false).color);
        }
        assertEquals(4, lines);
        assertEquals(RouteBadge.Form.WAVE, RouteBadge.style(RouteCatalog.get().find("横浜高速鉄道みなとみらい線")).form); assertEquals(RouteBadge.Form.TSUKUBA, RouteBadge.style(RouteCatalog.get().find("首都圏新都市鉄道常磐新線(つくばエクスプレス)")).form); assertEquals(RouteBadge.Form.ENODEN, RouteBadge.style(RouteCatalog.get().find("江ノ島電鉄江ノ島電鉄線")).form);
        // まだ収録していない新幹線にも、名前で割り当てます。
        Object[][] names = {{"東北新幹線", ShinkansenBadge.TOHOKU}, {"東海道新幹線", ShinkansenBadge.TOKAIDO}, {"北海道新幹線", ShinkansenBadge.HOKKAIDO}, {"九州新幹線", ShinkansenBadge.KYUSHU}, {"山陽新幹線", ShinkansenBadge.SANYO},
            {"上越新幹線", ShinkansenBadge.TOHOKU}, {"北陸新幹線", ShinkansenBadge.TOHOKU}, {"山形新幹線", ShinkansenBadge.TOHOKU}, {"秋田新幹線", ShinkansenBadge.TOHOKU}, {"西九州新幹線", ShinkansenBadge.KYUSHU}, {"中央新幹線", ShinkansenBadge.TOKAIDO}};
        for (Object[] each : names) assertSame(each[1], RouteBadge.style((String) each[0], RouteBadge.SHINKANSEN, 0x123456, true).train);
        BufferedImage sheet = new BufferedImage(1330, 360, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0xF4F4F0)); g.fillRect(0, 0, 1330, 360); g.setColor(new Color(0x202020)); g.fillRect(0, 300, 1330, 60);
        for (int i = 0; i < 5; i++) {
            RouteBadge.Style style = RouteBadge.style((String) names[i][0], RouteBadge.SHINKANSEN, 0, true);
            int x = i * 265 + 10;
            for (int size : new int[] {240, 44, 33, 22, 11}) {
                BufferedImage image = RouteBadge.image(RouteBadge.SHINKANSEN, style, size);
                int white = 0, ground = 0;
                for (int y = 0; y < size; y++) for (int at = 0; at < size; at++) {
                    int rgb = image.getRGB(at, y);
                    if ((rgb >> 16 & 255) > 150 && (rgb >> 8 & 255) > 150 && (rgb & 255) > 150 && rgb >>> 24 > 200) white++; else if (rgb >>> 24 > 200) ground++;
                }
                assertTrue(names[i][0] + " " + size + " 白" + white + " 地" + ground, white > size * size * (size < 20 ? 0.05 : 0.12) && ground > size * size * 0.3);
                if (size == 240) g.drawImage(image, x, 10, null); else { g.drawImage(image, x, 255, null); g.drawImage(image, x, 308, null); x += size + 14; }
            }
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File("build/test-output/route-badge-shinkansen.png"));
        Route own = new Route(); own.name = "自作新幹線"; assertEquals(RouteBadge.SHINKANSEN, RouteBadge.symbol(own));
        own.symbol = "SK"; assertEquals("付けた記号を優先します", "SK", RouteBadge.symbol(own));
        own.name = "JR山手線"; own.symbol = ""; assertEquals("", RouteBadge.symbol(own));
    }
    @Test public void companiesKeepTheirOwnShapesAndRecolouredRoutesUseTheirColour() {
        assertEquals(RouteBadge.Form.SQUARE, RouteBadge.style("JR山手線", "JY", 0x80C241, true).form);
        assertEquals(RouteBadge.Form.RING, RouteBadge.style("東京メトロ銀座線", "G", 0xFF9500, true).form);
        assertEquals(RouteBadge.Form.TRAIN, RouteBadge.style("西武新宿線", "SS", 0x00A6BF, true).form);
        assertEquals(RouteBadge.Form.SQUARE, RouteBadge.style("自作の路線", "A", 0x123456, true).form);
        assertEquals(0xB0BF1E, RouteBadge.style("都営新宿線", "S", 0x6CBB5A, true).color);
        // 0.31.1で名前を変えた路線です。
        assertEquals(RouteBadge.Form.RINKAI, RouteBadge.style("東京臨海高速鉄道りんかい線", "R", 0x00418E, true).form);
        assertNotEquals(RouteBadge.Form.SQUARE, RouteBadge.style("都電荒川線(東京さくらトラム)", "SA", 0xF75D8C, true).form);
        RouteBadge.Style changed = RouteBadge.style("京王線", "KO", 0x123456, false);
        assertEquals(0x123456, changed.color); assertEquals(0x123456, changed.text);
        // 実在の路線から作った路線は、名前を変えても会社の形を保ちます。
        RouteCatalog.Entry entry = null;
        for (RouteCatalog.Entry each : RouteCatalog.get().entries) if (each.name.startsWith("小田急") && !each.symbol.isEmpty()) entry = each;
        Route route = new Route();
        route.name = "急行"; route.symbol = entry.symbol; route.shape = entry.name; route.setRgb(entry.rgb);
        assertEquals(RouteBadge.Form.SOFT, RouteBadge.style(route).form);
        assertEquals(0x0085CE, RouteBadge.style(route).color);
    }
}
