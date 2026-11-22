package dev.pearlwarp.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.pearlwarp.PearlWarp;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InGameOverlayRenderer.class)
abstract class InGameOverlayRendererMixin {
    @ModifyReturnValue(method = "getInWallBlockState", at = @At("RETURN"))
    private static BlockState pearlwarp$landingEye(BlockState vanilla, PlayerEntity player) {
        return PearlWarp.landingWallOverlay(player, vanilla);
    }
}
