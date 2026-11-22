package dev.pearlwarp.mixin;

import dev.pearlwarp.PearlWarp;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow public abstract Vec3d getCameraPos();
    @Shadow protected abstract void setPos(Vec3d pos);

    @Inject(method = "update", at = @At("TAIL"))
    private void pearlwarp$glide(World world, Entity focus, boolean thirdPerson, boolean inverse, float partialTick, CallbackInfo ci) {
        Vec3d vanilla = getCameraPos();
        Vec3d shifted = PearlWarp.cameraPosition(world, focus, partialTick, vanilla);
        if (shifted != vanilla) setPos(shifted);
    }
}
