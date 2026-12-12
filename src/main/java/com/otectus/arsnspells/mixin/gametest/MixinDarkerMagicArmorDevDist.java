package com.otectus.arsnspells.mixin.gametest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

/**
 * GameTest-only workaround for Deeper and Darker: Spellbooks 1.4.0 on dedicated servers, where
 * {@code WardenMageArmorItem#supplyRenderer()} constructs {@code GenericCustomArmorRenderer}
 * ({@code HumanoidModel}) without side isolation. Never applied in normal gameplay.
 */
@Pseudo
@Mixin(targets = "net.rev.darkermagic.item.WardenMageArmorItem", remap = false)
public abstract class MixinDarkerMagicArmorDevDist {
    /**
     * @author ars_n_spells
     * @reason Dedicated-server GameTest harness cannot load client-only GeoArmorRenderer.
     */
    @Overwrite(remap = false)
    public GeoArmorRenderer<?> supplyRenderer() {
        return null;
    }
}
