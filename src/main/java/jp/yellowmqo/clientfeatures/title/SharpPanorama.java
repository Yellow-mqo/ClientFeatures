package jp.yellowmqo.clientfeatures.title;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

// ぼかしの強さによらず、6面を画面解像度のまま直接描画します。
public final class SharpPanorama {
    private static final PanoramaMotion MOTION = new PanoramaMotion();
    private SharpPanorama() {}
    public static boolean draw(Object images, int width, int height) {
        if (!PanoramaView.direct() || !TitleBackground.panoramaReady()) return false;
        ResourceLocation[] faces = (ResourceLocation[]) images;
        Minecraft mc = Minecraft.getMinecraft();
        float ticks = (float) MOTION.advance(System.nanoTime(), TitleSettings.speed);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
        Project.gluPerspective(PanoramaView.verticalFov(width, height), width / (float) Math.max(1, height), 0.05F, 10);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        try {
            GL11.glViewport(0, 0, mc.displayWidth, mc.displayHeight);
            GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glColorMask(true, true, true, true);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_BLEND); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_FOG);
            GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glColor4f(1, 1, 1, 1);
            GL11.glRotatef(180, 1, 0, 0);
            GL11.glRotatef(PanoramaView.pitch((float) Math.sin(ticks / 400) * 25 + 20), 1, 0, 0);
            GL11.glRotatef(-ticks * 0.1F, 0, 1, 0);
            for (int i = 0; i < 6; i++) {
                GL11.glPushMatrix();
                if (i == 1) GL11.glRotatef(90, 0, 1, 0);
                if (i == 2) GL11.glRotatef(180, 0, 1, 0);
                if (i == 3) GL11.glRotatef(-90, 0, 1, 0);
                if (i == 4) GL11.glRotatef(90, 1, 0, 0);
                if (i == 5) GL11.glRotatef(-90, 1, 0, 0);
                mc.getTextureManager().bindTexture(faces[i]);
                Tessellator mesh = Tessellator.instance; mesh.startDrawingQuads(); mesh.setColorRGBA_I(0xFFFFFF, 255);
                mesh.addVertexWithUV(-1, -1, 1, 0, 0); mesh.addVertexWithUV(1, -1, 1, 1, 0);
                mesh.addVertexWithUV(1, 1, 1, 1, 1); mesh.addVertexWithUV(-1, 1, 1, 0, 1); mesh.draw();
                GL11.glPopMatrix();
            }
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopAttrib();
        }
        return true;
    }
}
