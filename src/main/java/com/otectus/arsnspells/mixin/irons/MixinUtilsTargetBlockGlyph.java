package com.otectus.arsnspells.mixin.irons;

import com.otectus.arsnspells.glyph.runtime.AdapterFrame;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/**
 * Adapter-scoped: Iron's target-block pick and (for Iron's 1.21.1-3.15.0..3.15.4 before
 * {@code RaycastBuilder}) internal entity raycast for an imported glyph's caster land on the Ars hit.
 */
@Mixin(value = Utils.class, remap = false)
public abstract class MixinUtilsTargetBlockGlyph {

    @Inject(method = "getTargetBlock", at = @At("HEAD"), cancellable = true, require = 0)
    private static void arsnspells$importedGlyphBlock(Level level, LivingEntity entity, ClipContext.Fluid fluid, double reach,
                                                       CallbackInfoReturnable<BlockHitResult> cir) {
        AdapterFrame frame = AdapterFrame.forCaster(entity);
        if (frame != null && frame.targetBlock != null) cir.setReturnValue(frame.targetBlock);
    }

    @Inject(method = "internalRaycastForEntity", at = @At("HEAD"), cancellable = true, require = 0)
    private static void arsnspells$importedGlyphEntityRaycast(
            Level level, Entity originEntity, Vec3 start, Vec3 end, boolean checkForBlocks,
            float bbInflation, Predicate<? super Entity> filter,
            CallbackInfoReturnable<HitResult> cir) {
        AdapterFrame frame = AdapterFrame.forCaster(originEntity);
        if (frame == null || frame.raycast == null) return;
        HitResult hit = frame.raycast;
        if (hit instanceof EntityHitResult entityHit && filter != null && !filter.test(entityHit.getEntity())) {
            Entity refused = entityHit.getEntity();
            hit = BlockHitResult.miss(refused.position(), Direction.UP, refused.blockPosition());
        }
        cir.setReturnValue(hit);
    }
}
