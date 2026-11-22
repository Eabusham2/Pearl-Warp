package dev.pearlwarp.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pearlwarp.PearlWarp;
import java.util.Set;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPosition;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class ClientPlayNetworkHandlerMixin {
    @WrapOperation(method = "onPlayerPositionLook", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayNetworkHandler;setPosition(Lnet/minecraft/entity/EntityPosition;Ljava/util/Set;Lnet/minecraft/entity/Entity;Z)Z"))
    private boolean pearlwarp$observeTeleport(EntityPosition change, Set<PositionFlag> flags, Entity entity,
                                              boolean interpolate, Operation<Boolean> original) {
        Vec3d from = entity.getEntityPos();
        PearlWarp.beforeTeleport(entity);
        boolean result = original.call(change, flags, entity, interpolate);
        PearlWarp.teleported(entity, from);
        return result;
    }

    @Inject(method = "onPlaySound", at = @At("TAIL"))
    private void pearlwarp$observeLandingSound(PlaySoundS2CPacket packet, CallbackInfo ci) {
        if (packet.getCategory() == SoundCategory.PLAYERS && packet.getSound().value().equals(SoundEvents.ENTITY_PLAYER_TELEPORT)) {
            PearlWarp.landingSound(new Vec3d(packet.getX(), packet.getY(), packet.getZ()));
        }
    }
}
