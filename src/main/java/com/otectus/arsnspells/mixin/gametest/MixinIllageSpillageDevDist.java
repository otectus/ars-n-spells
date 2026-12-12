package com.otectus.arsnspells.mixin.gametest;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Supplier;

/**
 * GameTest-only workaround for Illage and Spillage: Respillaged 1.2.8 under ForgeGradle
 * userdev ({@code FMLEnvironment.production == false}), where {@code DistExecutor.safeRunForDist}
 * invokes the client lambda to inspect its serialized referent and hits {@code RuntimeDistCleaner}
 * on {@code @OnlyIn(Dist.CLIENT) ClientProxy}. Never applied in normal gameplay or production:
 * {@code ArsNSpellsMixinPlugin} applies it only when {@code -Dans.gametest.castProbe=true} and the
 * third-party class is present.
 */
@Pseudo
@Mixin(targets = "com.yellowbrossproductions.illageandspillage.IllageAndSpillage", remap = false)
public abstract class MixinIllageSpillageDevDist {
    @Redirect(
        method = "<init>()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraftforge/fml/DistExecutor;safeRunForDist(Ljava/util/function/Supplier;Ljava/util/function/Supplier;)Ljava/lang/Object;"
        ),
        remap = false,
        require = 0
    )
    private Object arsnspells$safeRunForDistInGameTest(
        Supplier<DistExecutor.SafeSupplier<Object>> clientTarget,
        Supplier<DistExecutor.SafeSupplier<Object>> serverTarget
    ) {
        Supplier<DistExecutor.SafeSupplier<Object>> selected =
            FMLEnvironment.dist == Dist.CLIENT ? clientTarget : serverTarget;
        return selected.get().get();
    }
}
