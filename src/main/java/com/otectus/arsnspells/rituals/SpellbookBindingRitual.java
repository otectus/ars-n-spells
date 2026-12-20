package com.otectus.arsnspells.rituals;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.spell.ArsSpellExportUtil;
import com.otectus.arsnspells.spell.CrossCastingHandler;
import com.otectus.arsnspells.spell.CrossModSpell;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.spell.IronsSpellbookBinder;
import com.otectus.arsnspells.util.AdvancementUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Binds an exported Ars spell carried by a real Iron's scroll onto a real Iron's
 * spellbook. Second leg of the Ars &rarr; scroll &rarr; spellbook workflow.
 *
 * Usage:
 *  <ol>
 *    <li>Drop exactly one carrier scroll (an Iron's scroll exported via the
 *        Spell Loom or {@code /ans export_to_irons_scroll}) near the
 *        brazier.</li>
 *    <li>Drop exactly one Iron's spellbook in the same area.</li>
 *    <li>Activate the ritual. On success the scroll's Ars spell is appended to
 *        the book's cross-cast sidecar (and mirrored into Iron's native wheel
 *        via a proxy slot) and the scroll is consumed.</li>
 *  </ol>
 *
 * Validation runs fully before any item mutation. The bound entry coexists with
 * the book's native spell container and casts through Iron's native flow via
 * the ars_cross proxy spells.
 */
public class SpellbookBindingRitual extends AnsRitual {
    public static final String REGISTRY_PATH = "spellbook_binding";
    private static final String LANG_PREFIX = "ritual.ars_n_spells.spellbook_binding.";
    private static final int SEARCH_RADIUS = 3;

    @Override
    public void onEnd() {
        Level level = getWorld();
        BlockPos pos = getPos();
        if (level == null || pos == null || level.isClientSide()) {
            return;
        }

        // Feature-state checks come before input validation, which reads backwards until you see
        // why: with binding switched off the player used to be told "unexpected item(s) in range"
        // or "drop a carrier scroll and a spell book" -- troubleshooting advice for a ritual that
        // was never going to run -- and never learned the server had the feature disabled.
        if (!AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.get()) {
            error(LANG_PREFIX + "error.disabled");
            return;
        }

        AABB area = new AABB(pos).inflate(SEARCH_RADIUS);
        List<ItemEntity> entities = level.getEntitiesOfClass(ItemEntity.class, area,
            e -> e.isAlive() && !e.getItem().isEmpty());

        if (entities.isEmpty()) {
            error(LANG_PREFIX + "error.empty_range");
            return;
        }

        SpellbookBindingInputs inputs = SpellbookBindingInputs.classify(entities);

        if (inputs.carrierScrolls.isEmpty()) {
            error(LANG_PREFIX + "error.no_scroll");
            return;
        }
        if (inputs.carrierScrolls.size() > 1) {
            error(LANG_PREFIX + "error.multiple_scrolls",
                inputs.carrierScrolls.size(), InscriptionInputs.joinNames(inputs.carrierScrolls));
            return;
        }
        if (inputs.spellbooks.isEmpty()) {
            error(LANG_PREFIX + "error.no_book");
            return;
        }
        if (inputs.spellbooks.size() > 1) {
            error(LANG_PREFIX + "error.multiple_books",
                inputs.spellbooks.size(), InscriptionInputs.joinNames(inputs.spellbooks));
            return;
        }
        // Strict: refuse rather than risk binding the wrong stack when extra
        // items share the brazier, mirroring the uninscribe ritual's philosophy.
        if (!inputs.other.isEmpty()) {
            error(LANG_PREFIX + "error.unexpected_items",
                InscriptionInputs.joinNames(inputs.other));
            return;
        }

        ItemEntity scrollEntity = inputs.carrierScrolls.get(0);
        ItemEntity bookEntity = inputs.spellbooks.get(0);
        ItemStack scrollStack = scrollEntity.getItem();
        ItemStack bookStack = bookEntity.getItem();
        if (bookStack.getCount() != 1) {
            error(LANG_PREFIX + "error.stacked_book",
                bookStack.getHoverName().getString(), bookStack.getCount());
            return;
        }

        // Whoever the feedback goes to is also whoever the bind is credited to: the ritual has
        // no owning player of its own, so resolving it once here keeps the message, the
        // diagnostics and the advancement from ever disagreeing (audit H4).
        ServerPlayer credited =
            recipient() instanceof ServerPlayer player ? player : null;

        // Read the entry for the success label only. The binder is the authority on whether
        // this scroll may be bound; a label we cannot build degrades to a generic one.
        CompoundTag arsTag = IronsBookBindingUtil.extractSingleEntry(scrollStack)
            .flatMap(CrossModSpell::arsSpellTag)
            .orElseGet(CompoundTag::new);

        // Validation and mutation both live in the shared binder, so the ritual, the command
        // and Iron's Inscription Table cannot drift apart on what a bind is allowed to do.
        // Consumption, feedback wording and the advancement stay here.
        int maxCap = AnsConfig.MAX_ARS_CROSS_SPELLS_PER_IRONS_SPELLBOOK.get();
        ItemStack workingBook = bookStack.copy();
        IronsSpellbookBinder.BindResult result = IronsSpellbookBinder.bind(
            credited, scrollStack.copyWithCount(1), workingBook, IronsSpellbookBinder.Caller.RITUAL);
        switch (result) {
            case ADDED:
                break;
            case DUPLICATE:
                error(LANG_PREFIX + "error.duplicate",
                    bookStack.getHoverName().getString());
                return;
            case BOOK_FULL:
                error(LANG_PREFIX + "error.book_full",
                    bookStack.getHoverName().getString(),
                    IronsBookBindingUtil.effectiveProxyCeiling(maxCap));
                return;
            case DISABLED:
                error(LANG_PREFIX + "error.disabled");
                return;
            case NO_BOOK:
                error(LANG_PREFIX + "error.no_book");
                return;
            case STACKED_BOOK:
                error(LANG_PREFIX + "error.stacked_book",
                    bookStack.getHoverName().getString(), bookStack.getCount());
                return;
            case UNCASTABLE:
                // 3.0.3: an unreadable payload is refused BEFORE anything is consumed. Ars 5.x
                // substitutes EffectBreak for a glyph whose mod is gone, so a stale carrier
                // still decodes and would bind an entry that casts something the player never
                // built - and the scroll would already have been eaten.
                error(LANG_PREFIX + "error.uncastable",
                    scrollStack.getHoverName().getString());
                return;
            case NOT_A_CARRIER:
            case INVALID_CARRIER:
                // Classification said this was a valid carrier but the binder's own read
                // failed -- a transient parse problem, not a validation error.
                error(LANG_PREFIX + "error.scroll_parse_failed",
                    scrollStack.getHoverName().getString());
                return;
            case FAILED:
            default:
                // The scroll parsed - addSpellToBook rejected it. Reporting a parse failure
                // sent players to re-drop a scroll that was never the problem; bind_failed
                // names the book, which is where the refusal came from. (The lang key was
                // already shipping, orphaned.)
                error(LANG_PREFIX + "error.bind_failed",
                    bookStack.getHoverName().getString());
                return;
        }
        bookEntity.setItem(workingBook);
        // Consume ONE scroll, preserving any unconsumed remainder byte-for-byte apart from count.
        ItemStack remainingScroll = scrollStack.copy();
        remainingScroll.shrink(1);
        if (remainingScroll.isEmpty()) {
            scrollEntity.discard();
        } else {
            scrollEntity.setItem(remainingScroll);
        }

        playBindEffects(level, pos);
        success(LANG_PREFIX + "success", spellLabel(arsTag));

        if (credited != null) {
            AdvancementUtil.grant(credited, "bind_spell");
        }
    }

    private void playBindEffects(Level level, BlockPos pos) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 1.2;
        double cz = pos.getZ() + 0.5;
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.ENCHANT, cx, cy, cz, 60, 0.6, 0.8, 0.6, 0.2);
            server.sendParticles(ParticleTypes.WITCH, cx, cy, cz, 12, 0.4, 0.5, 0.4, 0.05);
        }
        level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE,
            SoundSource.BLOCKS, 0.8f, 0.9f);
    }

    private String spellLabel(CompoundTag arsTag) {
        try {
            Spell spell = CrossCastingHandler.decodeArsSpell(arsTag);
            return ArsSpellExportUtil.buildDisplayLabel(spell);
        } catch (Exception ignored) {
            return "Ars Spell";
        }
    }

    @Override
    public ResourceLocation getRegistryName() {
        return ResourceLocation.fromNamespaceAndPath("ars_n_spells", REGISTRY_PATH);
    }
}
