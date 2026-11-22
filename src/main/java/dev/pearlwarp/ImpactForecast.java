package dev.pearlwarp;

import dev.pearlwarp.mixin.ProjectileAccess;
import net.minecraft.entity.ProjectileDeflection;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

record ImpactForecast(Vec3d contact, Vec3d destination, double ticksAway) {
    static final int HORIZON = 2;
    static final double POINT_BLANK_REACH = 2.5; // actual travel to the contact, not the feet-to-feet jump

    boolean pointBlankAtLaunch(Vec3d release) {
        return release.squaredDistanceTo(contact) <= POINT_BLANK_REACH * POINT_BLANK_REACH;
    }

    /** Only the next two vanilla physics segments. Never move or tick the real pearl. */
    static ImpactForecast next(EnderPearlEntity pearl) {
        var world = pearl.getEntityWorld();
        Vec3d origin = pearl.getEntityPos(), pos = origin, velocity = pearl.getVelocity();
        for (int i = 0; i < HORIZON; i++) {
            boolean water = i == 0 ? pearl.isTouchingWater() : world.getFluidState(BlockPos.ofFloored(pos)).isIn(FluidTags.WATER);
            velocity = velocity.add(0, -pearl.getFinalGravity(), 0).multiply(water ? 0.8F : 0.99F);
            Vec3d end = pos.add(velocity);
            HitResult hit = world.getCollisionsIncludingWorldBorder(new RaycastContext(pos, end,
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, pearl));
            var box = pearl.getBoundingBox().offset(pos.subtract(origin)).stretch(velocity).expand(1);
            var entityHit = ProjectileUtil.getEntityCollision(world, pearl, pos,
                    hit.getType() == HitResult.Type.MISS ? end : hit.getPos(), box, ((ProjectileAccess) pearl)::pearlwarp$canHit,
                    ProjectileUtil.getToleranceMargin(pearl));
            if (entityHit != null) {
                if (entityHit.getEntity().getProjectileDeflection(pearl) != ProjectileDeflection.NONE) return null;
                hit = entityHit;
            }
            if (hit.getType() != HitResult.Type.MISS) {
                // 1.21.11 teleports to the start of the hit segment, not the block face.
                double fraction = pos.distanceTo(hit.getPos()) / Math.max(1.0e-8, velocity.length());
                return new ImpactForecast(hit.getPos(), pos, i + Math.clamp(fraction, 0, 1));
            }
            pos = end;
        }
        return null;
    }
}
