package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.ArrayList;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.opengl.GL11;

/** 全画面地図から開いた画面の背景に、開いたときの位置と拡大率の地図をぼかし、暗くして描きます。 */
public final class MapBackdrop {
    /** 地形を表示しているときの暗さです。 */
    static final float TERRAIN = 0.65F;
    /** 明るい地図の上で、端のボタンの後ろに敷く板の色です。 */
    static final int PLATE = 0xC0383838;
    /** カーソルがどの部品にも乗らない位置です。 */
    private static final int AWAY = -10000;

    /** 地図を背景にする画面です。 */
    interface OnMap { GuiScreen map(); }
    private MapBackdrop() {}

    /** 全画面地図を背景にしている画面かどうかです。地図を開いているときと同じ表示を続けるために使います。 */
    public static boolean shows(GuiScreen screen) { return screen instanceof OnMap && ((OnMap) screen).map() != null; }

    /** Xaeroの全画面地図かどうかです。Xaeroのクラスがない環境でも画面を開けるよう、名前で見分けます。 */
    static boolean real(GuiScreen map) { return map != null && map.getClass().getName().equals("xaero.map.gui.GuiMap"); }
    static void draw(MapScreen screen) { draw(screen, screen.map()); }
    static void draw(GuiScreen screen, GuiScreen map) {
        RailMapSettings settings = XaeroRails.settings();
        draw(screen, map, settings == null ? darkness(jp.yellowmqo.clientfeatures.core.XaeroTools.railMapOptions().theme) : settings.shown(RailMapSettings.Layer.TERRAIN) && settings.theme() != RailMapOptions.Tone.LIGHT ? TERRAIN : darkness(settings.theme()));
    }
    /** 明るい背景ほど、文字が読めるように強く暗くします。 */
    static float darkness(RailMapOptions.Tone tone) {
        switch (tone) {
            case LIGHT: return 0.78F;
            case GRAY: return 0.6F;
            case DARK: return 0.5F;
            default: return 0.4F;
        }
    }
    static void draw(GuiScreen screen, GuiScreen map, float darkness) {
        List<?> buttons = live(screen, map);
        if (buttons == null) return;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        MapBlur.draw(mc.displayWidth, mc.displayHeight);
        GL11.glColor4f(1, 1, 1, 1);
        Gui.drawRect(0, 0, screen.width, screen.height, Math.round(darkness * 255) << 24);
        List<GuiButton> edges = edges(buttons, screen.width);
        // 開いたボタンは画面の側が明るく描くため、後ろには残しません。
        MapIcon opener = screen instanceof MapScreen ? ((MapScreen) screen).opener() : null;
        if (opener != null) edges.removeIf(button -> button.xPosition == 0 && button.yPosition == screen.height - opener.bottom);
        dimmed(edges);
        GL11.glColor4f(1, 1, 1, 1);
    }
    /** ぼかしも暗くもせず、ボタンと文字を除いた地図を描きます。外したボタンの一覧を返し、地図がなければ標準の背景を描いてnullを返します。 */
    static List<?> live(GuiScreen screen, GuiScreen map) {
        if (map == null) { screen.drawDefaultBackground(); return null; }
        // 地図を作り直すと編集中の路線まで読み直すため、大きさだけを合わせます。地図へ戻るときは標準の処理が作り直します。
        map.width = screen.width; map.height = screen.height;
        // 地図と一緒に暗くすると明るいテーマで見えなくなるため、ボタンは描く間だけ外し、後で端のものだけを描きます。
        List<?> buttons = ReflectionHelper.getPrivateValue(GuiScreen.class, map, "buttonList", "field_146292_n");
        boolean[] texts = XaeroRails.settings() == null || !real(map) ? null : Texts.hide();
        try {
            ReflectionHelper.setPrivateValue(GuiScreen.class, map, new ArrayList<GuiButton>(), "buttonList", "field_146292_n");
            map.drawScreen(AWAY, AWAY, 0);
        } finally {
            ReflectionHelper.setPrivateValue(GuiScreen.class, map, buttons, "buttonList", "field_146292_n");
            if (texts != null) Texts.restore(texts);
        }
        // 地図は手前の奥行きまで使うため、この後の画面が隠れないように消します。
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        return buttons;
    }
    /** 左右の端のボタンを、押せないと分かる暗さで描きます。色を自分で決めるボタンも暗くなるよう、黒い霧を重ねます。 */
    private static void dimmed(List<GuiButton> buttons) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        GL11.glPushAttrib(GL11.GL_FOG_BIT | GL11.GL_ENABLE_BIT);
        try {
            GL11.glEnable(GL11.GL_FOG); GL11.glFogi(GL11.GL_FOG_MODE, GL11.GL_EXP);
            // GUIは視点から2000の距離に描かれるため、明るさは約45%になります。
            GL11.glFogf(GL11.GL_FOG_DENSITY, 0.0004F);
            java.nio.FloatBuffer black = org.lwjgl.BufferUtils.createFloatBuffer(4); black.put(new float[] {0, 0, 0, 1}).flip();
            GL11.glFog(GL11.GL_FOG_COLOR, black);
            for (GuiButton button : buttons) button.drawButton(mc, AWAY, AWAY);
        } finally { GL11.glPopAttrib(); }
    }
    /** 明るい地図の上でも白いアイコンが見えるよう、左右の端のボタンの後ろに暗い板を敷きます。 */
    static void plates(List<?> buttons, int width) {
        List<GuiButton> targets = edges(buttons, width);
        // 左上の設定ボタンだけは、ほかのボタンより大きい30の幅です。
        for (Object value : buttons) if (((GuiButton) value).xPosition == 0 && ((GuiButton) value).yPosition == 0 && ((GuiButton) value).width == 30) targets.add((GuiButton) value);
        for (GuiButton button : targets) if (button.visible)
            Gui.drawRect(button.xPosition, button.yPosition, button.xPosition + button.width, button.yPosition + button.height, PLATE);
        GL11.glColor4f(1, 1, 1, 1);
    }
    /** 座標と拡大率の文字は先に描き終えているため、同じ奥行き(500)に板を敷いて同じ文字を描き直します。 */
    static void label(net.minecraft.client.gui.FontRenderer font, String text, int center, int y) {
        int half = font.getStringWidth(text) / 2;
        GL11.glPushMatrix(); GL11.glTranslatef(0, 0, 500);
        GL11.glDepthMask(false);
        Gui.drawRect(center - half - 3, Math.max(0, y - 2), center - half + font.getStringWidth(text) + 3, y + 10, PLATE);
        GL11.glColor4f(1, 1, 1, 1);
        font.drawStringWithShadow(text, center - half, y, 0xFFFFFF);
        GL11.glDepthMask(true); GL11.glPopMatrix();
        GL11.glColor4f(1, 1, 1, 1);
    }
    private static List<GuiButton> edges(List<?> buttons, int width) {
        List<GuiButton> result = new ArrayList<GuiButton>();
        for (Object value : buttons) {
            GuiButton button = (GuiButton) value;
            if (button.width > 0 && (button.xPosition + button.width <= MapScreen.SIDE - 2 || button.xPosition >= width - MapScreen.SIDE + 2)) result.add(button);
        }
        return result;
    }
    /** 画面の題名と重なる、地図の座標と拡大率の文字です。Xaeroのクラスは、地図を使うときだけ読みます。 */
    private static final class Texts {
        static boolean[] hide() {
            xaero.map.settings.ModSettings settings = xaero.map.WorldMap.settings;
            boolean[] result = {settings.coordinates, settings.displayZoom};
            settings.coordinates = settings.displayZoom = false;
            return result;
        }
        static void restore(boolean[] values) {
            xaero.map.settings.ModSettings settings = xaero.map.WorldMap.settings;
            settings.coordinates = values[0]; settings.displayZoom = values[1];
        }
    }
}
