package jp.yellowmqo.clientfeatures.skin;

import java.util.ArrayList;
import java.util.List;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.GLAllocation;
import java.nio.FloatBuffer;
import org.apache.logging.log4j.LogManager;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

public final class SkinPreviewClient {
    private int[][] buttons = new int[0][];
    private EntityOtherPlayerMP player;
    private GuiMainMenu menu;
    private final ModelBiped fallbackModel = new ModelBiped();
    private boolean unavailable;
    private final FloatBuffer previewAmbient = GLAllocation.createDirectFloatBuffer(4);
    private final SkinTextures skins = new SkinTextures();
    private String profile;
    private final PointerGate pointer = new PointerGate();

    public void preload() {
        preload(false);
    }
    private void preload(boolean settingsPreview) {
        if (!settingsPreview && !SkinSettings.active()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        skins.begin(minecraft);
        String identity = minecraft.getSession().getUsername() + ":" + minecraft.getSession().func_148256_e().getId();
        if (!identity.equals(profile)) {
            player = new EntityOtherPlayerMP(new PreviewWorld(), minecraft.getSession().func_148256_e());
            profile = identity;
        }
        // タイトル画面を待たずにSkinPort側の取得も開始します。
        player.getLocationSkin();
    }

    public void drawSettingsPreview(int x, int y, int width, int height, int requestedScale,
            boolean showName, boolean follow, boolean right, int mouseX, int mouseY) {
        if (width <= 0 || height < 8) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        if (unavailable) { drawStatus(minecraft, x + width / 2, y + height / 2, width, false, "プレビューを表示できません"); return; }
        int nameSpace = showName ? 14 : 2;
        int scale = Math.max(1, Math.min(requestedScale, (int) ((height - nameSpace - 4) / 2.1)));
        int center = x + (right ? width * 3 / 4 : width / 4), bottom = y + height - 2;
        float yaw = follow ? (float) Math.atan((center - mouseX) / 80.0) * 35 : 0;
        float pitch = follow ? SkinLayout.headPitch(mouseY, bottom - scale * 1.65F) : 0;
        // 設定中の値で描画し、保存前の変更をタイトル画面の設定へ書き込みません。
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            preload(true);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            net.minecraft.client.gui.ScaledResolution resolution = new net.minecraft.client.gui.ScaledResolution(minecraft, minecraft.displayWidth, minecraft.displayHeight);
            int factor = resolution.getScaleFactor();
            // プレビューの切り抜きにも、設定画面と同じウィンドウ座標を使います。
            int[] bounds = minecraft.currentScreen instanceof jp.yellowmqo.clientfeatures.gui.SettingsScreen
                ? ((jp.yellowmqo.clientfeatures.gui.SettingsScreen) minecraft.currentScreen).settingsBounds(x, y, width, height)
                : new int[] {x, y, width, height};
            GL11.glScissor(bounds[0] * factor, minecraft.displayHeight - (bounds[1] + bounds[3]) * factor, bounds[2] * factor, bounds[3] * factor);
            boolean rendered = render(minecraft, center, bottom, scale, yaw, pitch);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (rendered && showName) {
                float nameScale = SkinLayout.nameScale(scale);
                String name = minecraft.fontRenderer.trimStringToWidth(minecraft.getSession().getUsername(), SkinLayout.nameWidthLimit(width / 2, scale));
                GL11.glPushMatrix();
                try {
                    GL11.glTranslatef(center, bottom - scale * 1.9F, 0);
                    GL11.glScalef(nameScale, nameScale, 1);
                    minecraft.fontRenderer.drawStringWithShadow(name, -minecraft.fontRenderer.getStringWidth(name) / 2, -12, 0xFFFFFF);
                } finally { GL11.glPopMatrix(); }
            }
            drawLoadStatus(minecraft, x + width / 2, rendered ? y + 8 : y + Math.max(18, height / 2), width, rendered);
        } catch (RuntimeException | LinkageError exception) {
            unavailable = true;
            LogManager.getLogger("ClientFeatures/TitleCanvas").warn("設定画面のスキンプレビューを描画できません", exception);
        } finally { GL11.glPopAttrib(); }
    }

    // ギャラリーのアイコン(CameraGalleryEntry、優先度LOW)など、後から足されたボタンも避けるため最後に読みます。
    @SubscribeEvent(priority = cpw.mods.fml.common.eventhandler.EventPriority.LOWEST) public void initialized(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.gui instanceof GuiMainMenu)) return;
        menu = (GuiMainMenu) event.gui;
        List<int[]> rectangles = new ArrayList<int[]>();
        for (Object object : event.buttonList) {
            GuiButton button = (GuiButton) object;
            if (button.visible) rectangles.add(new int[] {button.xPosition, button.yPosition, button.width, button.height});
        }
        buttons = rectangles.toArray(new int[rectangles.size()][]);
    }

    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!(event.gui instanceof GuiMainMenu) || event.gui != menu || !SkinSettings.active()) return;
        int[] area = SkinLayout.calculate(event.gui.width, event.gui.height, buttons, SkinSettings.right, SkinSettings.scale);
        if (area == null) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        int center = area[0] + area[2] / 2, bottom = area[1] + area[3];
        if (unavailable) { drawStatus(minecraft, center, area[1] + area[3] / 2, area[2], false, "プレビューを表示できません"); return; }
        // 起動直後はマウスが一度動くまで正面を向かせます。
        boolean follow = SkinSettings.followMouse && pointer.follow(org.lwjgl.input.Mouse.getX(), org.lwjgl.input.Mouse.getY());
        float yaw = follow ? (float) Math.atan((center - event.mouseX) / 80.0) * 35 : 0;
        float pitch = follow ? SkinLayout.headPitch(event.mouseY, bottom - area[4] * 1.65F) : 0;
        try {
            preload();
            boolean rendered = render(minecraft, center, bottom, area[4], yaw, pitch);
            drawLoadStatus(minecraft, center, rendered ? area[1] + 8 : area[1] + area[3] / 2, area[2], rendered);
            if (!rendered) return;
        } catch (RuntimeException | LinkageError exception) {
            unavailable = true;
            LogManager.getLogger("ClientFeatures/SkinPreview").warn("スキン表示に失敗したため、今回の起動中はプレビューを停止します", exception);
            return;
        }
        if (SkinSettings.showName) {
            String name = minecraft.fontRenderer.trimStringToWidth(minecraft.getSession().getUsername(), SkinLayout.nameWidthLimit(area[2], area[4]));
            int nameWidth = minecraft.fontRenderer.getStringWidth(name);
            float nameScale = SkinLayout.nameScale(area[4]);
            // 実際のスキン表示倍率に連動し、80のときは従来の文字サイズにします。
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(center, area[1], 0);
                GL11.glScalef(nameScale, nameScale, 1);
                int x = -nameWidth / 2;
                Gui.drawRect(x - 2, -12, x + nameWidth + 2, 0, 0x80000000);
                minecraft.fontRenderer.drawString(name, x, -10, 0xFFFFFF);
            } finally { GL11.glPopMatrix(); }
        }
    }
    private void drawLoadStatus(Minecraft minecraft, int center, int y, int width, boolean rendered) {
        long now = System.nanoTime();
        drawStatus(minecraft, center, y, width, !rendered && skins.loadState().spinning(now), skins.loadState().message(now));
    }
    private void drawStatus(Minecraft minecraft, int center, int y, int width, boolean spinning, String message) {
        if (message.isEmpty()) return;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (spinning) {
                int active = (int) (System.nanoTime() / 100_000_000L % 8);
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI * i / 4;
                    int px = center + (int) Math.round(Math.sin(angle) * 5), py = y - 12 - (int) Math.round(Math.cos(angle) * 5);
                    int shade = 70 + (i - active + 8) % 8 * 25;
                    Gui.drawRect(px - 1, py - 1, px + 1, py + 1, 0xFF000000 | shade << 16 | shade << 8 | shade);
                }
            }
            int top = y;
            for (Object value : minecraft.fontRenderer.listFormattedStringToWidth(message, Math.max(20, width - 8))) {
                String line = (String) value;
                minecraft.fontRenderer.drawStringWithShadow(line, center - minecraft.fontRenderer.getStringWidth(line) / 2, top, 0xDDDDDD);
                top += minecraft.fontRenderer.FONT_HEIGHT;
            }
        } finally { GL11.glPopAttrib(); }
    }
    private boolean render(Minecraft minecraft, int x, int y, int scale, float yaw, float pitch) {
        GL11.glPushMatrix();
        // 直前の描画が残した霧・合成・光源の設定を引き継がないよう、変更する状態をまとめて保存します。
        GL11.glPushAttrib(GL11.GL_LIGHTING_BIT | GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_FOG_BIT);
        boolean culling = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean normalize = GL11.glIsEnabled(GL11.GL_NORMALIZE);
        float oldBrightnessX = OpenGlHelper.lastBrightnessX, oldBrightnessY = OpenGlHelper.lastBrightnessY;
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        boolean lightmap = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_COLOR_MATERIAL);
            GL11.glDisable(GL11.GL_CULL_FACE);
            // 拡大縮小後も法線を単位長に保ち、ワールドの明暗を引き継がず照明を計算します。
            GL11.glEnable(GL11.GL_NORMALIZE);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glTranslatef(x, y, 100);
            GL11.glScalef(-scale, scale, scale);
            GL11.glRotatef(180, 0, 0, 1);
            RenderHelper.enableStandardItemLighting();
            // 左右対称の正面寄りの照明で、向きによる胴体と顔の明暗差を抑えます。
            lightPosition(GL11.GL_LIGHT0, -0.45F, 1, 1.1F);
            lightPosition(GL11.GL_LIGHT1, 0.45F, 1, 1.1F);
            previewAmbient.clear(); previewAmbient.put(0.25F).put(0.25F).put(0.25F).put(1).flip();
            GL11.glLight(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, previewAmbient);
            GL11.glLight(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, previewAmbient);
            // 側面の陰影を残し、正面は元の画像の色に近い明るさにします。
            previewAmbient.clear(); previewAmbient.put(0.6F).put(0.6F).put(0.6F).put(1).flip();
            GL11.glLightModel(GL11.GL_LIGHT_MODEL_AMBIENT, previewAmbient);
            resetSharedState();
            GL11.glRotatef(180 - yaw / 2, 0, 1, 0);
            GL11.glScalef(-0.9375F, -0.9375F, 0.9375F);
            GL11.glTranslatef(0, -1.5078125F, 0);
            ModelBiped model = skins.bind(minecraft, player, fallbackModel);
            // SkinPort等が用意したモデルを使いつつ、RenderLiving系イベントは呼びません。
            if (model == null) return false;
            PreviewModel.render(model, player, yaw / 2, pitch);
            return true;
        } finally {
            GL11.glPopMatrix(); RenderHelper.disableStandardItemLighting();
            GL11.glDisable(GL12.GL_RESCALE_NORMAL);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldBrightnessX, oldBrightnessY);
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            if (lightmap) GL11.glEnable(GL11.GL_TEXTURE_2D); else GL11.glDisable(GL11.GL_TEXTURE_2D);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glColor4f(1, 1, 1, 1);
            if (culling) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
            if (normalize) GL11.glEnable(GL11.GL_NORMALIZE); else GL11.glDisable(GL11.GL_NORMALIZE);
            GL11.glPopAttrib();
        }
    }
    // 設定画面では他の描画の後に表示するため、明るさに関わる状態を毎回同じ値へ戻します。
    private void resetSharedState() {
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        for (int light = GL11.GL_LIGHT2; light <= GL11.GL_LIGHT7; light++) GL11.glDisable(light);
        GL11.glLightModeli(GL11.GL_LIGHT_MODEL_TWO_SIDE, GL11.GL_FALSE);
        GL11.glLightModeli(GL11.GL_LIGHT_MODEL_LOCAL_VIEWER, GL11.GL_FALSE);
        previewAmbient.clear(); previewAmbient.put(0).put(0).put(0).put(1).flip();
        GL11.glMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_SPECULAR, previewAmbient);
        GL11.glMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_EMISSION, previewAmbient);
        // 色の反映先を決めた後に色を指定し、前の描画の暗い色が材質に残らないようにします。
        GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
    }
    private void lightPosition(int light, float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        previewAmbient.clear(); previewAmbient.put(x / length).put(y / length).put(z / length).put(0).flip();
        GL11.glLight(light, GL11.GL_POSITION, previewAmbient);
    }
}
