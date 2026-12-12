package com.otectus.arsnspells.mixin.irons;

import com.otectus.arsnspells.compat.irons.glyph.IronTargetingScope;
import com.otectus.arsnspells.spell.target.CastTargetKind;
import com.otectus.arsnspells.spell.target.ValidatedCastTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redirects eye-look {@link ClipContext} traces inside an active {@link IronTargetingScope}
 * so add-on spells that call {@code Level#clip(ClipContext)} directly (such as GTBC's Geomancy
 * Plus conduits) land on the Ars target instead of re-tracing the caster's camera look.
 */
@Mixin(ClipContext.class)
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
        IronTargetingScope.Scope scope = IronTargetingScope.current();
        if (scope == null || !scope.redirectAim() || scope.caster() != entity) return;
        if (start == null || end == null || start.distanceToSqr(entity.getEyePosition()) > 0.36) return;
        Vec3 delta = end.subtract(start);
        if (delta.lengthSqr() <= 2.25) return;
        Vec3 look = entity.getLookAngle();
        if (look.lengthSqr() < 1.0e-6 || delta.normalize().dot(look.normalize()) <= 0.995) return;

        ValidatedCastTarget target = scope.invocation().target();
        if (target.kind() == CastTargetKind.BLOCK) {
            BlockPos pos = target.blockPos();
            Vec3 hitLoc = target.location();
            if (pos != null && hitLoc != null) {
                Direction face = target.face() != null ? target.face() : Direction.UP;
                Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
                this.from = hitLoc.add(normal.scale(0.35));
                this.to = Vec3.atCenterOf(pos).subtract(normal.scale(0.35));
            }
        } else if (target.kind() == CastTargetKind.ENTITY) {
            Entity targetEntity = target.entity(entity.level());
            Vec3 loc = targetEntity != null ? targetEntity.position() : target.location();
            if (loc != null) {
                this.from = loc.add(0.0, 0.5, 0.0);
                this.to = loc.subtract(0.0, 2.5, 0.0);
            }
        }
    }
}
