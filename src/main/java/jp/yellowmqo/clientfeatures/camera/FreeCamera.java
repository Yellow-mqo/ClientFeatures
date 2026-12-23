package jp.yellowmqo.clientfeatures.camera;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

final class FreeCamera {
    /** 開始位置を目から水平に前へ出す距離と、壁との間に空ける距離です(ブロック)。 */
    static final double START_DISTANCE = 0.6, WALL_MARGIN = 0.1;
    private final Minecraft mc;
    private final EntityLivingBase original;
    private final net.minecraft.entity.player.EntityPlayer player;
    private final EntityOtherPlayerMP camera;
    private final CameraMotion motion = new CameraMotion();
    private final CameraFollow follow = new CameraFollow();
    private long previous;
    FreeCamera(Minecraft mc) {
        this.mc = mc; original = mc.renderViewEntity; player = mc.thePlayer;
        camera = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(UUID.randomUUID(), "ClientFeaturesCamera"));
        camera.yOffset = 1.62F; camera.noClip = true;
        motion.x = mc.thePlayer.posX; motion.y = mc.thePlayer.posY - mc.thePlayer.yOffset + 1.62; motion.z = mc.thePlayer.posZ;
        motion.yaw = mc.thePlayer.rotationYaw; motion.pitch = mc.thePlayer.rotationPitch;
        motion.advance(startDistance(mc.theWorld)); synchronize();
    }
    /** 自分の体に埋もれないよう前へ出す距離です。前が壁なら、壁の中へ入らない手前で止めます。 */
    private double startDistance(net.minecraft.world.World world) {
        CameraMotion ahead = new CameraMotion(); ahead.x = motion.x; ahead.y = motion.y; ahead.z = motion.z; ahead.yaw = motion.yaw;
        ahead.advance(START_DISTANCE + WALL_MARGIN);
        net.minecraft.util.MovingObjectPosition hit = world.func_147447_a(net.minecraft.util.Vec3.createVectorHelper(motion.x, motion.y, motion.z),
            net.minecraft.util.Vec3.createVectorHelper(ahead.x, ahead.y, ahead.z), false, true, false);
        return hit == null ? START_DISTANCE : startDistance(Math.hypot(hit.hitVec.xCoord - motion.x, hit.hitVec.zCoord - motion.z));
    }
    static double startDistance(double wall) { return Math.max(0, Math.min(START_DISTANCE, wall - WALL_MARGIN)); }
    void update(boolean locked, boolean playerControl, CameraNavigation navigation, float partialTicks) {
        long now = System.nanoTime(); double seconds = previous == 0 ? 0 : (now - previous) / 1_000_000_000.0; previous = now;
        updateFollow(navigation.followMode, navigation.followsView(), partialTicks);
        // プレイヤー操作中のマウス入力はMinecraft側で処理します。
        if (!playerControl && !locked && Display.isActive()) {
            double precision = precision() ? 0.1 : 1;
            motion.look(Mouse.getDX(), Mouse.getDY(), mc.gameSettings.mouseSensitivity, mc.gameSettings.invertMouse, navigation.look * precision);
            motion.move(down(Keyboard.KEY_W) - down(Keyboard.KEY_S), down(Keyboard.KEY_D) - down(Keyboard.KEY_A),
                down(Keyboard.KEY_SPACE) - down(Keyboard.KEY_LSHIFT), seconds, navigation.movement * precision);
        } else if (!playerControl) { Mouse.getDX(); Mouse.getDY(); }
        synchronize(); mc.renderViewEntity = camera;
    }
    void refreshViewFollow(FollowMode mode, boolean view, float partialTicks) {
        updateFollow(mode, view, partialTicks);
        synchronize();
    }
    private void updateFollow(FollowMode mode, boolean view, float partialTicks) {
        boolean eye = mode.followsEye();
        // ワールドの描画(RenderManager.renderPosX)と同じくlastTickPosから補間します。
        double x = interpolate(player.lastTickPosX, player.posX, partialTicks);
        double y = interpolate(player.lastTickPosY, player.posY, partialTicks);
        double z = interpolate(player.lastTickPosZ, player.posZ, partialTicks);
        if (eye) y += 1.62F - player.yOffset;
        double yaw = interpolate(player.prevRotationYaw, player.rotationYaw, partialTicks);
        double pitch = interpolate(player.prevRotationPitch, player.rotationPitch, partialTicks);
        if (eye && mode != FollowMode.LIVE_VIEW) {
            // 「乗り物の回転」は、マウスで見回した分を除き、車両などがtickの中で回した分だけに追従します。
            // 車両の描画と同じ向きで回すため、時間で均しません(段階的な回転もそのまま追います)。
            yaw -= PlayerTurns.CURRENT.mouseYaw(player, player.rotationYaw);
            pitch -= PlayerTurns.CURRENT.mousePitch(player, player.rotationPitch);
        }
        follow.update(motion, mode, view, x, y, z, yaw, pitch);
    }
    private static double interpolate(double previous, double current, float ticks) { return previous + (current - previous) * ticks; }
    private static int down(int key) { return Keyboard.isKeyDown(key) ? 1 : 0; }
    static boolean precision() { return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU); }
    net.minecraft.entity.player.EntityPlayer listener() { return camera; }
    boolean validContext() { return camera.worldObj == mc.theWorld && player == mc.thePlayer; }
    void resetInput() { previous = 0; Mouse.getDX(); Mouse.getDY(); }
    CameraPositions.Position position(String name, String world, int dimension) {
        return new CameraPositions.Position(name, world, dimension, motion.x, motion.y, motion.z, motion.yaw, motion.pitch);
    }
    void restore(CameraPositions.Position position) {
        position.validate(); motion.x = position.x; motion.y = position.y; motion.z = position.z;
        motion.yaw = position.yaw; motion.pitch = position.pitch; previous = 0; follow.reset(); synchronize(); Mouse.getDX(); Mouse.getDY();
    }
    private void synchronize() {
        camera.setPositionAndRotation(motion.x, motion.y, motion.z, (float) motion.yaw, (float) motion.pitch);
        synchronizePreviousPosition();
        camera.prevRotationYaw = camera.rotationYaw;
        camera.prevRotationPitch = camera.rotationPitch; camera.rotationYawHead = camera.prevRotationYawHead = camera.rotationYaw;
    }
    private void synchronizePreviousPosition() {
        camera.prevPosX = camera.lastTickPosX = motion.x;
        camera.prevPosY = camera.lastTickPosY = motion.y;
        camera.prevPosZ = camera.lastTickPosZ = motion.z;
    }
    void close() { if (mc.renderViewEntity == camera) mc.renderViewEntity = original != null && original.worldObj == mc.theWorld ? original : mc.thePlayer; }
}
