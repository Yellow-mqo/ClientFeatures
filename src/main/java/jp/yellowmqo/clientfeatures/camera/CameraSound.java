package jp.yellowmqo.clientfeatures.camera;

import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;

/**
 * カメラの映像を描いている間、音を聞く位置・向きと、環境音を抽選する中心をカメラに合わせます。
 * 標準はどちらもプレイヤーを基準にします。CameraSoundTransformerが呼び出しを追加します。
 * 視点(renderViewEntity)は描画の間しかカメラにならないため、直前のフレームを描いたカメラを覚えて使います。
 */
public final class CameraSound {
    private static Supplier<EntityPlayer> source;

    private CameraSound() {}

    /** フレームの初めに、そのフレームを描くカメラを渡します。カメラで描かないフレームではnullです。 */
    static void frame(Supplier<EntityPlayer> camera) { source = camera; }

    /** カメラを閉じた直後や、ワールドが変わった直後は、次のフレームを待たずにプレイヤーへ戻します。 */
    private static EntityPlayer camera(EntityPlayer player) {
        EntityPlayer camera = source == null || player == null ? null : source.get();
        return camera != null && camera.worldObj == player.worldObj ? camera : null;
    }

    public static EntityPlayer listener(EntityPlayer player) {
        EntityPlayer camera = camera(player);
        return camera == null ? player : camera;
    }

    /** 水・溶岩・火などの環境音とパーティクルを抽選する中心です。 */
    public static int[] ambient(int x, int y, int z) {
        return source == null ? new int[] {x, y, z} : ambient(Minecraft.getMinecraft().thePlayer, x, y, z);
    }

    static int[] ambient(EntityPlayer player, int x, int y, int z) {
        EntityPlayer camera = camera(player);
        // 他のMODが別の場所を指定した呼び出しは変えません。
        if (camera == null || x != floor(player.posX) || y != floor(player.posY) || z != floor(player.posZ)) return new int[] {x, y, z};
        return new int[] {floor(camera.posX), floor(camera.posY), floor(camera.posZ)};
    }

    private static int floor(double value) { return MathHelper.floor_double(value); }
}
