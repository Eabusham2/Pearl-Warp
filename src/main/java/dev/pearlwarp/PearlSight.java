package dev.pearlwarp;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** A snapshot from the throwing side of a teleport. Never infer visibility from the landing side. */
record PearlSight(Vec3d eye, Vec3d camera, Vec3d forward, Vec3d side, Vec3d up, double tanY, double aspect) {
    static PearlSight current(ClientPlayerEntity player, float fov) {
        MinecraftClient c = MinecraftClient.getInstance();
        var perspective = c.options.getPerspective();
        Vec3d eye = player.getEyePos();
        Vec3d camera = perspective.isFirstPerson() ? eye : c.gameRenderer.getCamera().getCameraPos();
        float yaw = player.getYaw(), pitch = player.getPitch();
        if (perspective.isFrontView()) {
            yaw += 180;
            pitch = -pitch;
        }
        return view(eye, camera, yaw, pitch, fov);
    }

    static PearlSight rendered(ClientPlayerEntity player, float fov) {
        var camera = MinecraftClient.getInstance().gameRenderer.getCamera();
        Vec3d pos = camera.getCameraPos();
        return view(camera.isThirdPerson() ? player.getEyePos() : pos, pos, camera.getYaw(), camera.getPitch(), fov);
    }

    private static PearlSight view(Vec3d eye, Vec3d camera, float yaw, float pitch, float fov) {
        var window = MinecraftClient.getInstance().getWindow();
        return new PearlSight(eye, camera, Vec3d.fromPolar(pitch, yaw), Vec3d.fromPolar(0, yaw + 90),
                Vec3d.fromPolar(pitch - 90, yaw), Math.tan(Math.toRadians(Math.clamp(fov, 1, 179)) / 2),
                (double) window.getFramebufferWidth() / Math.max(1, window.getFramebufferHeight()));
    }

    PearlSight from(PearlSight departure) {
        return new PearlSight(departure.eye, departure.camera, forward, side, up, tanY, aspect);
    }

    boolean onScreen(Vec3d point) {
        Vec3d delta = point.subtract(camera);
        double depth = forward.dotProduct(delta);
        return depth > 0.01 && Math.abs(side.dotProduct(delta)) <= depth * tanY * aspect
                && Math.abs(up.dotProduct(delta)) <= depth * tanY;
    }

    boolean sees(ClientPlayerEntity player, Vec3d point) {
        return onScreen(point) && clearTo(player, point);
    }

    boolean clearTo(ClientPlayerEntity player, Vec3d point) {
        return clear(player, eye, point) && (eye.equals(camera) || clear(player, camera, point));
    }

    private static boolean clear(ClientPlayerEntity player, Vec3d start, Vec3d point) {
        HitResult hit = player.getEntityWorld().raycast(new RaycastContext(start, point,
                RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, player));
        // A pearl touching the *near face* of a block is still visible.
        return hit.getType() == HitResult.Type.MISS || hit.getPos().squaredDistanceTo(point) < 0.000001;
    }
}
