package dev.pearlwarp.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pearlwarp.PearlWarp;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.entity.projectile.thrown.ThrownEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ThrownEntity.class)
abstract class ThrownEntityMixin {
    // Vanilla scales this by four times the projectile's size; a pearl is 0.25 blocks wide.
    @ModifyExpressionValue(method = "shouldRender(D)Z", at = @At(value = "CONSTANT", args = "doubleValue=64.0"))
    private double pearlwarp$ownPearlRange(double vanilla) {
        return (Object) this instanceof EnderPearlEntity pearl ? PearlWarp.pearlDrawDistance(pearl, vanilla) : vanilla;
    }
}
