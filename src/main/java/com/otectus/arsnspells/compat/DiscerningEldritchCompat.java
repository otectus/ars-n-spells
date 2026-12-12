package com.otectus.arsnspells.compat;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;

import java.util.Optional;

/**
 * Optional Discerning The Eldritch bridge with zero hard DTE class links.
 * Ensures pure Ars Nouveau casting entry points respect DTE's {@code Silence}
 * mob effect just as Iron's / imported-glyph casts do via {@code SpellPreCastEvent}.
 */
public final class DiscerningEldritchCompat {
    private static final String MODID = "discerning_the_eldritch";
    private static final ResourceLocation SILENCE_ID =
        ResourceLocation.fromNamespaceAndPath(MODID, "silence_potion_effect");

    private static volatile boolean resolved;
    private static volatile Holder<MobEffect> silenceEffect;

    private DiscerningEldritchCompat() {}

    public static boolean isSilenced(LivingEntity entity) {
        if (entity == null || !ModList.get().isLoaded(MODID)) return false;
        Holder<MobEffect> effect = resolveSilence();
        return effect != null && entity.hasEffect(effect);
    }

    private static Holder<MobEffect> resolveSilence() {
        if (resolved) return silenceEffect;
        synchronized (DiscerningEldritchCompat.class) {
            if (resolved) return silenceEffect;
            Optional<Holder.Reference<MobEffect>> holder = BuiltInRegistries.MOB_EFFECT.getHolder(SILENCE_ID);
            silenceEffect = holder.orElse(null);
            resolved = true;
            return silenceEffect;
        }
    }
}
