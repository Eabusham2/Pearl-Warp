package dev.pearlwarp.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pearlwarp.PearlWarp;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Shadow public abstract boolean isRenderingPanorama();

    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void pearlwarp$beginFrame(RenderTickCounter time, CallbackInfo ci) {
        PearlWarp.beginWorldFrame(!isRenderingPanorama());
    }

    // Include vanilla's in-wall overlay in the dissolve; it otherwise covers the
    // whole first interrupted frame when the new eye position just grazes stone.
    // The HUD is rendered separately, after this hook.
    @Inject(method = "renderWorld", at = @At("RETURN"))
    private void pearlwarp$finishFrame(RenderTickCounter time, CallbackInfo ci) {
        PearlWarp.finishWorldFrame(time.getTickProgress(true));
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void pearlwarp$close(CallbackInfo ci) {
        PearlWarp.closeRenderer();
    }

    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private float pearlwarp$lens(float vanilla, Camera camera, float partialTick, boolean worldProjection) {
        // Vanilla computes a second FOV for the hand. Leave that and panoramic captures alone.
        return worldProjection && !isRenderingPanorama() ? PearlWarp.worldFov(camera.getFocusedEntity(), partialTick, vanilla) : vanilla;
    }
}
