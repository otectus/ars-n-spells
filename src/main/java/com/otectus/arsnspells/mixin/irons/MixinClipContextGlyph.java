package com.otectus.arsnspells.mixin.irons;

import com.otectus.arsnspells.glyph.runtime.AdapterFrame;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redirects eye-look {@link ClipContext} traces inside an active {@link AdapterFrame} so
 * add-on spells that call {@code Level#clip(ClipContext)} directly (such as GTBC's Geomancy
 * Plus conduits) hit the Ars target instead of re-tracing the caster's camera look.
 */
@Mixin(value = ClipContext.class, remap = false)
public abstract class MixinClipContextGlyph {
    @Mutable
    @Final
    @Shadow
    private Vec3 from;

    @Mutable
    @Final
    @Shadow
    private Vec3 to;

    @Inject(method = "<init>(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/ClipContext$Block;Lnet/minecraft/world/level/ClipContext$Fluid;Lnet/minecraft/world/entity/Entity;)V",
        at = @At("RETURN"), require = 0)
    private void arsnspells$redirectEyeLookClip(Vec3 start, Vec3 end, ClipContext.Block block, ClipContext.Fluid fluid,
                                              Entity entity, CallbackInfo ci) {
        if (entity == null || entity.level().isClientSide()) return;
        AdapterFrame frame = AdapterFrame.forCaster(entity);
        if (frame == null || (frame.raycast == null && frame.targetBlock == null)) return;
        if (start == null || end == null || start.distanceToSqr(entity.getEyePosition()) > 0.36) return;
        Vec3 delta = end.subtract(start);
        if (delta.lengthSqr() <= 2.25) return;
        Vec3 look = entity.getLookAngle();
        if (look.lengthSqr() < 1.0e-6 || delta.normalize().dot(look.normalize()) <= 0.995) return;

        if (frame.raycast instanceof EntityHitResult entityHit) {
            Vec3 loc = entityHit.getEntity().position();
            this.from = loc.add(0.0, 0.5, 0.0);
            this.to = loc.subtract(0.0, 2.5, 0.0);
        } else if (frame.targetBlock != null && frame.targetBlock.getType() == HitResult.Type.BLOCK) {
            Direction face = frame.targetBlock.getDirection();
            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            this.from = frame.targetBlock.getLocation().add(normal.scale(0.35));
            this.to = Vec3.atCenterOf(frame.targetBlock.getBlockPos()).subtract(normal.scale(0.35));
        }
    }
}
