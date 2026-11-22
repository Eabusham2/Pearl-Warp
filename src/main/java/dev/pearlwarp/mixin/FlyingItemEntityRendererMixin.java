package dev.pearlwarp.mixin;

import dev.pearlwarp.PearlWarp;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;
import net.minecraft.client.render.entity.state.FlyingItemEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlyingItemEntityRenderer.class)
abstract class FlyingItemEntityRendererMixin {
    @Unique private static final RenderStateDataKey<Integer> PEARLWARP_ID = RenderStateDataKey.create(() -> "pearlwarp:projectile");

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/entity/state/FlyingItemEntityRenderState;F)V",
            at = @At("TAIL"))
    private void pearlwarp$identify(Entity entity, FlyingItemEntityRenderState state, float partial, CallbackInfo ci) {
        if (entity instanceof EnderPearlEntity) state.setData(PEARLWARP_ID, entity.getId());
    }

    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/FlyingItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At("TAIL"))
    private void pearlwarp$submitted(FlyingItemEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                     CameraRenderState camera, CallbackInfo ci) {
        Integer id = state.getData(PEARLWARP_ID);
        if (id != null && !state.invisible && !state.itemRenderState.isEmpty()) {
            PearlWarp.pearlDrawn(id, state.x, state.y + state.height * 0.5, state.z);
        }
    }
}
