package com.otectus.arsnspells.rituals;

import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.spell.CrossCastNbt;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Mirror of {@link SpellTranscriptionRitual} that removes the cross-cast NBT
 * payload from a single inscribed item. The result is bit-identical to a
 * fresh blank target so the same item can be re-used in a subsequent
 * transcribe ritual without orphan NBT or cycle-index residue.
 *
 * Usable without Iron's: the cleanup is routed through
 * {@link IronsBookBindingUtil#removeAllArsEntries(ItemStack)}, which touches only
 * ANS-owned keys and gates the native-wheel half on Iron's being present. So the ritual
 * still works for a player cleaning up legacy inscribed items after uninstalling Iron's;
 * with Iron's present it additionally removes the native proxy slots, which the old
 * NBT-only strip left behind as selectable, no-op wheel entries.
 *
 * Validation rules (strict, matching transcribe):
 *  <ul>
 *    <li>Exactly one inscribed item in range.</li>
 *    <li>No spell-bearing sources allowed (those belong to transcribe).</li>
 *    <li>No blank items allowed (would imply the player intended transcribe).</li>
 *  </ul>
 * Every violation produces a lang-keyed message naming the offending items.
 */
public class SpellUninscriptionRitual extends AnsRitual {
    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger(SpellUninscriptionRitual.class);

    public static final String REGISTRY_PATH = "spell_uninscription";
    private static final String LANG_PREFIX = "ritual.ars_n_spells.spell_uninscription.";
    private static final int SEARCH_RADIUS = 3;

    @Override
    public void onEnd() {
        Level level = getWorld();
        BlockPos pos = getPos();
        if (level == null || pos == null || level.isClientSide()) {
            return;
        }

        AABB area = new AABB(pos).inflate(SEARCH_RADIUS);
        List<ItemEntity> entities = level.getEntitiesOfClass(ItemEntity.class, area,
            e -> e.isAlive() && !e.getItem().isEmpty());

        if (entities.isEmpty()) {
            error(LANG_PREFIX + "error.empty_range");
            return;
        }

        // Inscribed first: a bound Iron's book also holds native spells, and reading those as a
        // transcription source used to make the ritual refuse it (issue #14).
        InscriptionInputs inputs = InscriptionInputs.classify(entities, InscriptionInputs.Operation.UNINSCRIPTION);

        // No ANS-inscribed item at all: identify what is actually on the ground (future-schema
        // items, unreadable ANS data, native-only spell containers, or blank items) rather than
        // claiming the player meant transcription when there is no inscribed target either.
        if (inputs.inscribed.isEmpty()) {
            for (ItemEntity entity : entities) {
                ItemStack candidate = entity.getItem();
                if (candidate.hasTag() && CrossCastNbt.schemaVersion(candidate.getTag()) > CrossCastNbt.SCHEMA_VERSION) {
                    error(LANG_PREFIX + "error.future_format", candidate.getHoverName().getString(),
                        CrossCastNbt.schemaVersion(candidate.getTag()));
                    return;
                }
            }
            for (ItemEntity entity : entities) {
                ItemStack candidate = entity.getItem();
                if (candidate.hasTag() && CrossCastNbt.hasUndecodableCrossSpells(candidate.getTag())) {
                    error(LANG_PREFIX + "error.unreadable_data", candidate.getHoverName().getString());
                    return;
                }
            }
            if (!inputs.sources.isEmpty() && inputs.blankTargets.isEmpty()) {
                error(LANG_PREFIX + "error.no_inscribed_only_sources",
                    InscriptionInputs.joinNames(inputs.sources));
                return;
            }
            if (!inputs.blankTargets.isEmpty() && inputs.sources.isEmpty()) {
                error(LANG_PREFIX + "error.no_inscribed_only_blanks",
                    InscriptionInputs.joinNames(inputs.blankTargets));
                return;
            }
            error(LANG_PREFIX + "error.no_inscribed");
            return;
        }

        // Sources or blanks alongside an inscribed item mean the player likely meant transcribe
        // or dropped extra items; refuse strictly without mutating anything.
        if (!inputs.sources.isEmpty()) {
            error(LANG_PREFIX + "error.unexpected_source",
                InscriptionInputs.joinNames(inputs.sources));
            return;
        }
        if (!inputs.blankTargets.isEmpty()) {
            error(LANG_PREFIX + "error.unexpected_blank",
                InscriptionInputs.joinNames(inputs.blankTargets));
            return;
        }
        if (inputs.inscribed.size() > 1) {
            error(LANG_PREFIX + "error.multiple_inscribed",
                inputs.inscribed.size(), InscriptionInputs.joinNames(inputs.inscribed));
            return;
        }

        ItemEntity inscribedEntity = inputs.inscribed.get(0);
        ItemStack stack = inscribedEntity.getItem();
        String displayName = stack.getHoverName().getString();

        // Written by a newer ANS: its layout may hold data this build cannot tell apart from
        // ours, so nothing is removed rather than risking a partial, destructive rewrite.
        if (stack.hasTag() && CrossCastNbt.schemaVersion(stack.getTag()) > CrossCastNbt.SCHEMA_VERSION) {
            error(LANG_PREFIX + "error.future_format", displayName,
                CrossCastNbt.schemaVersion(stack.getTag()));
            return;
        }
        if (stack.hasTag() && CrossCastNbt.hasUndecodableCrossSpells(stack.getTag())) {
            error(LANG_PREFIX + "error.unreadable_data", displayName);
            return;
        }
        if (IronsCompat.isLoaded()
                && com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasLockedProxySlot(stack)) {
            error(LANG_PREFIX + "error.locked_proxy", displayName);
            return;
        }

        // Strip cleanly, native side first. This used to call
        // CrossCastNbt.clearCrossModSpells alone, which dropped the sidecar but left
        // Iron's native wheel slots pointing at pool ids that no longer resolved —
        // a selectable entry that did nothing. The pool ids only exist in the sidecar,
        // so they have to be read (and the slots removed) before it is cleared.
        ItemStack updated = stack.copy();
        IronsBookBindingUtil.TeardownResult teardown = IronsBookBindingUtil.teardownArsEntries(updated);
        switch (teardown.status()) {
            case FUTURE_SCHEMA -> {
                error(LANG_PREFIX + "error.future_format", displayName, CrossCastNbt.schemaVersion(stack.getTag()));
                return;
            }
            case LOCKED_PROXY -> {
                error(LANG_PREFIX + "error.locked_proxy", displayName);
                return;
            }
            case UNREADABLE_DATA, UNREADABLE_CONTAINER, FAILED -> {
                error(LANG_PREFIX + "error.unreadable_data", displayName);
                return;
            }
            case NOTHING_TO_REMOVE -> {
                error(LANG_PREFIX + "error.no_inscribed_only_blanks", displayName);
                return;
            }
            case REMOVED -> {
            }
        }
        if (teardown.proxiesRemoved() > 0) {
            LOGGER.debug("Uninscribe removed {} native proxy slot(s) from {}",
                teardown.proxiesRemoved(), displayName);
        }
        inscribedEntity.setItem(updated);

        playUninscribeEffects(level, pos);
        success(LANG_PREFIX + "success", displayName);
    }

    private void playUninscribeEffects(Level level, BlockPos pos) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 1.2;
        double cz = pos.getZ() + 0.5;
        if (level instanceof ServerLevel server) {
            // Ash and smoke read as "ink dissolving / glyphs scattering".
            server.sendParticles(ParticleTypes.ASH, cx, cy, cz, 80, 0.7, 0.5, 0.7, 0.04);
            server.sendParticles(ParticleTypes.SMOKE, cx, cy, cz, 24, 0.4, 0.3, 0.4, 0.02);
        }
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH,
            SoundSource.BLOCKS, 0.7f, 0.85f);
    }

    @Override
    public ResourceLocation getRegistryName() {
        return new ResourceLocation("ars_n_spells", REGISTRY_PATH);
    }
}
