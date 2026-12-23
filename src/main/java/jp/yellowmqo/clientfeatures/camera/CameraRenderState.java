package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

// 合成処理で変更したプログラム・テクスチャ・行列を呼び出し元へ戻します。
final class CameraRenderState implements AutoCloseable {
    private final int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
    private final int matrix = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
    private final boolean shaders = GLContext.getCapabilities().OpenGL20;
    private final int program = shaders ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0;
    private final boolean attributes;
    CameraRenderState() { this(true); }
    /**
     * attributesがfalseなら、glPushAttribを使わずにプログラム・テクスチャ・行列だけを戻します。
     * ワールドの描画を囲むときに使います。Angelicaでは、属性を積んだ中でさらに属性を積んでワールドを描く
     * (広角の側面の描画など)と、描画を繰り返すうちに描画状態の記録が溢れて落ちます。
     */
    CameraRenderState(boolean attributes) {
        this.attributes = attributes;
        if (attributes) GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix();
    }
    @Override public void close() {
        if (shaders) GL20.glUseProgram(program);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
        if (attributes) GL11.glPopAttrib();
        OpenGlHelper.setActiveTexture(active); GL11.glMatrixMode(matrix);
    }
}
