package com.otectus.arsnspells.compat.irons.glyph;

import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

enum NativeLearningRule {
    UNRESTRICTED,
    REQUIRED,
    UNREADABLE;

    private static final Logger LOGGER = LoggerFactory.getLogger(NativeLearningRule.class);
    private static final Set<ResourceLocation> REPORTED = ConcurrentHashMap.newKeySet();

    static NativeLearningRule read(ResourceLocation id, AbstractSpell spell) {
        try {
            var school = spell.getSchoolType();
            if (school == null || school.getId() == null) {
                report(id, spell, "missing school");
                return UNREADABLE;
            }
            NativeLearningRule rule = spell.requiresLearning() ? REQUIRED : UNRESTRICTED;
            return rule;
        } catch (RuntimeException | LinkageError failure) {
            report(id, spell, failure.toString());
            return UNREADABLE;
        }
    }

    static boolean permits(ResourceLocation id, AbstractSpell spell, Player player) {
        return switch (read(id, spell)) {
            case UNRESTRICTED -> true;
            case REQUIRED -> learned(id, spell, player);
            case UNREADABLE -> false;
        };
    }

    private static boolean learned(ResourceLocation id, AbstractSpell spell, Player player) {
        try {
            return spell.isLearned(player);
        } catch (RuntimeException | LinkageError failure) {
            report(id, spell, failure.toString());
            return false;
        }
    }

    private static void report(ResourceLocation id, AbstractSpell spell, String reason) {
        if (!REPORTED.add(id)) return;
        var provider = ModList.get().getModContainerById(id.getNamespace())
            .map(container -> container.getModInfo().getVersion().toString()).orElse("unknown version");
        var irons = ModList.get().getModContainerById("irons_spellbooks")
            .map(container -> container.getModInfo().getVersion().toString()).orElse("unknown version");
        LOGGER.warn("[ImportedGlyphs] Cannot authorize learning for {} ({} {}, Iron's {}): {}",
            id, spell.getClass().getName(), provider, irons, reason);
    }
}
