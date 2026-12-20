package com.otectus.arsnspells.inscription;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.otectus.arsnspells.block.SpellLoomBlockEntity;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.contract.InscriptionPlan;
import com.otectus.arsnspells.contract.InscriptionPlanner;
import com.otectus.arsnspells.registry.ModItemsRegistry;
import com.otectus.arsnspells.spell.ArsSpellExportUtil;
import com.otectus.arsnspells.spell.CrossModSpell;
import com.otectus.arsnspells.spell.CrossModSpellComponents;
import com.otectus.arsnspells.spell.CrossModSpellList;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.spell.ModDataComponents;
import com.otectus.arsnspells.spell.ScrollKind;
import com.otectus.arsnspells.spell.SpellSchoolChoice;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Optional;

/**
 * The Spell Loom's server-authoritative inscription logic, separated from its packet
 * (audits V18 and V19).
 *
 * <p><b>What changed and why.</b> The loom used to decide and act in one pass inside
 * {@code SpellLoomExportPacket}: it asked "is this scroll free of ANS data?" and, if so,
 * extracted one item from the source slot and one from the scroll slot. That cost players
 * items two ways. A reusable Ars spellbook or caster tome placed in the source slot was
 * consumed like a parchment. And a scroll Iron's itself had filled carries no ANS data, so it
 * passed the blankness test and was overwritten.
 *
 * <p>Now every decision is an {@link InscriptionPlan} produced by {@link InscriptionPlanner}
 * from a {@link StackInscriptionView}, and every movement is an {@link InscriptionOutcome}
 * derived from that plan:
 *
 * <ul>
 *   <li>{@link #plan} and {@link #planConversion} are pure. A preview calls one of them and
 *       moves nothing -- the conversion preview works on a blanked <em>copy</em> of the target,
 *       never the target itself.</li>
 *   <li>{@link #apply} validates everything first and mutates in one block at the end, so a
 *       refusal at any step leaves all three slots exactly as they were.</li>
 *   <li>A reusable source is never consumed, because the plan's {@code consumedUnits} is zero
 *       for one and {@link InscriptionPlan} refuses to be constructed saying otherwise.</li>
 *   <li>One inscription is one unit on both sides; the rest of either stack stays put.</li>
 * </ul>
 *
 * <p>Reason codes returned here are the planner's own where the planner decided, plus the four
 * loader-level codes below for pre-conditions the planner has no view of. They travel back to
 * the client by packet and are never written to a stack, so no saved item changes shape.
 */
public final class LoomInscription {

    /** The output slot still holds a previous carrier. */
    public static final String REASON_OUTPUT_OCCUPIED = "output occupied";
    /** The target is an Iron's scroll and Iron's is not installed. */
    public static final String REASON_IRONS_MISSING = "irons missing";
    /** The source slot holds no readable Ars spell. */
    public static final String REASON_NO_ARS_SPELL = "no ars spell";
    /** Building the carrier scroll failed; nothing was moved. */
    public static final String REASON_CARRIER_FAILED = "carrier failed";
    public static final String REASON_INVALID_TARGET = "invalid target";
    /** The requested school is not a school id, or no installed Iron's school has it. */
    public static final String REASON_SCHOOL_UNKNOWN = "school unknown";
    /** {@code allow_spell_school_override} is off, so only Automatic may be requested. */
    public static final String REASON_SCHOOL_DISABLED = "school disabled";
    /** Changing a school needs a Spell Loom carrier scroll in the target slot. */
    public static final String REASON_NOT_A_CARRIER = "not a carrier";
    /** The carrier already uses the requested school; nothing would change. */
    public static final String REASON_SCHOOL_UNCHANGED = "school unchanged";

    private LoomInscription() {
    }

    /**
     * What the loom would do with its current contents. Pure: reads the three slots and
     * mutates nothing.
     */
    public static InscriptionPlan plan(SpellLoomBlockEntity loom) {
        return plan(loom.getItems(), false);
    }

    /**
     * The same plan over any three-slot view of a Loom: the client plans against its menu's
     * synchronized copy (audit ANS-012), never the block entity it may not have.
     */
    public static InscriptionPlan plan(net.neoforged.neoforge.items.IItemHandler items) {
        return plan(items, false);
    }

    public static InscriptionPlan planConversion(net.neoforged.neoforge.items.IItemHandler items) {
        return plan(items, true);
    }

    /**
     * What the loom would do if the player explicitly chose to convert an already-filled
     * scroll: the same plan, taken against a blanked copy of the target.
     *
     * <p>This is the intentional route audit V18 asks for in place of a silent overwrite. It
     * does not bypass the planner -- the planner still sees a genuine blank and still refuses
     * anything else -- and because the blanking happens on a copy, previewing a conversion is
     * as inert as previewing an ordinary inscription. The spell in the scroll is only actually
     * destroyed by {@link #apply} with {@code convert} set, which no default path passes.
     */
    public static InscriptionPlan planConversion(SpellLoomBlockEntity loom) {
        return plan(loom.getItems(), true);
    }

    /** Reader contract allowing single-decode planning and deterministic test doubles (ANS-32). */
    @FunctionalInterface
    public interface SourceReader {
        Optional<Spell> read(ItemStack defensiveCopy);
    }

    /** Single-decode planning bundle keeping the validated spell and input snapshots together. */
    public record PlannedOperation(InscriptionPlan plan, Spell spell,
                                   ItemStack sourceSnapshot, ItemStack targetSnapshot) {}

    private static volatile SourceReader sourceReaderForTesting = null;

    static void setSourceReaderForTesting(SourceReader reader) {
        sourceReaderForTesting = reader;
    }

    private static SourceReader activeSourceReader() {
        SourceReader override = sourceReaderForTesting;
        return override != null ? override : ArsSpellExportUtil::extractArsSpell;
    }

    static <S, R> Optional<R> decodeOnceSafely(S sourceCopy, java.util.function.Function<S, Optional<R>> reader) {
        if (sourceCopy == null || reader == null) {
            return Optional.empty();
        }
        try {
            Optional<R> result = reader.apply(sourceCopy);
            return result == null ? Optional.empty() : result;
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
    }

    private static Optional<Spell> safeReadSource(ItemStack source, SourceReader reader) {
        if (source == null || source.isEmpty() || reader == null) {
            return Optional.empty();
        }
        return decodeOnceSafely(source.copy(), reader::read);
    }

    private static InscriptionPlan plan(net.neoforged.neoforge.items.IItemHandler items, boolean convert) {
        return planOperation(items, convert, activeSourceReader()).plan();
    }

    /**
     * Resolve one validated source from a defensive stack copy per planning operation (ANS-32).
     * Passes that exact decoded spell through blacklist verification and carrier creation so a
     * stateful or failing caster can never throw via {@code orElseThrow()} or diverge between
     * blacklist check and export.
     */
    public static PlannedOperation planOperation(net.neoforged.neoforge.items.IItemHandler items,
                                                 boolean convert,
                                                 SourceReader reader) {
        ItemStack source = items.getStackInSlot(SpellLoomBlockEntity.SLOT_SOURCE).copy();
        ItemStack target = items.getStackInSlot(SpellLoomBlockEntity.SLOT_SCROLL).copy();
        if (!items.getStackInSlot(SpellLoomBlockEntity.SLOT_OUTPUT).isEmpty()) {
            return new PlannedOperation(new InscriptionPlan(InscriptionClassifier.classify(source),
                InscriptionClassifier.classify(target), 0, 0, REASON_OUTPUT_OCCUPIED), null, source, target);
        }
        if (!IronsCompat.isLoaded()) {
            return new PlannedOperation(new InscriptionPlan(InscriptionClassifier.classify(source),
                InscriptionClassifier.classify(target), 0, 0, REASON_IRONS_MISSING), null, source, target);
        }
        if (!isSupportedLoomTarget(target, convert)) {
            return new PlannedOperation(new InscriptionPlan(InscriptionClassifier.classify(source),
                InscriptionClassifier.classify(target), 0, 0, REASON_INVALID_TARGET), null, source, target);
        }
        Optional<Spell> decoded = safeReadSource(source, reader);
        if (decoded.isEmpty()) {
            return new PlannedOperation(new InscriptionPlan(InscriptionClassifier.classify(source),
                InscriptionClassifier.classify(target), 0, 0, REASON_NO_ARS_SPELL), null, source, target);
        }
        Spell spell = decoded.get();
        if (!com.otectus.arsnspells.util.ArsSpellIntegrity.blacklistedGlyphIds(spell).isEmpty()) {
            return new PlannedOperation(new InscriptionPlan(InscriptionClassifier.classify(source),
                InscriptionClassifier.classify(target), 0, 0, "blacklisted glyphs"), null, source, target);
        }
        ItemStack planned = target;
        if (convert) {
            planned = InscriptionClassifier.blankedSingleCopy(target);
            if (planned.isEmpty()
                || CrossModSpellComponents.has(planned)
                || CrossModSpellComponents.hasUnsupportedFormat(planned)
                || (IronsBookBindingUtil.isIronsScroll(planned)
                    && IronsCompat.isLoaded()
                    && !com.otectus.arsnspells.spell.irons.IronsScrollFactory.isNativeContainerEmpty(planned))
                || InscriptionClassifier.classify(planned) != com.otectus.arsnspells.contract.InscriptionSourceKind.BLANK_PARCHMENT) {
                return new PlannedOperation(new InscriptionPlan(InscriptionClassifier.classify(source),
                    InscriptionClassifier.classify(target), 0, 0, REASON_INVALID_TARGET), null, source, target);
            }
        }
        InscriptionPlan plan = InscriptionPlanner.plan(new StackInscriptionView(source, planned));
        return new PlannedOperation(plan, spell, source, target);
    }

    /**
     * Validate the raw target item (schema, sidecar and native container) BEFORE blankedSingleCopy
     * can erase malformed or future metadata or an unreadable container.
     */
    private static boolean isSupportedLoomTarget(ItemStack target, boolean convert) {
        if (!isTarget(target) || CrossModSpellComponents.hasUnsupportedFormat(target)) {
            return false;
        }
        if (IronsBookBindingUtil.isIronsScroll(target)) {
            if (CrossModSpellComponents.has(target)
                && !com.otectus.arsnspells.spell.irons.IronsScrollFactory.isNativeContainerEmpty(target)) {
                return false;
            }
            if (com.otectus.arsnspells.spell.irons.IronsScrollFactory.hasNativeContainer(target)
                && !com.otectus.arsnspells.spell.irons.IronsScrollFactory.hasReadableContainer(target)) {
                return false;
            }
            return switch (ScrollKind.classify(target)) {
                case NATIVE, ANS_CARRIER -> true;
                case INVALID -> !CrossModSpellComponents.has(target)
                    && !com.otectus.arsnspells.spell.irons.IronsScrollFactory.hasNativeContainer(target);
                default -> false;
            };
        }
        return !CrossModSpellComponents.has(target);
    }

    /** Shared menu/automation/server predicates. Filled targets require explicit conversion. */
    public static boolean isSource(ItemStack stack) {
        return ArsSpellExportUtil.extractArsSpell(stack).isPresent();
    }

    /**
     * Whether {@code stack} may sit in the loom's target slot: an Iron's scroll, or our own
     * blank scroll. The ANS blank exists because stock Iron's ships no recipe for a bare
     * {@code irons_spellbooks:scroll}, so without it the only obtainable targets were scrolls
     * that already held a spell. Either way the output is a real Iron's scroll carrier -- the
     * blank is consumed as the target, not reshaped -- so accepting it costs the planner
     * nothing: it carries no payload and no native container, and classifies as an honest
     * blank.
     *
     * <p>The holder is checked with {@link DeferredHolder#isBound()} so a predicate consulted
     * before registration answers "not a target" instead of throwing.
     */
    public static boolean isTarget(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (IronsBookBindingUtil.isIronsScroll(stack)) {
            return true;
        }
        DeferredHolder<Item, Item> blank = ModItemsRegistry.blankScroll();
        return blank != null && blank.isBound() && stack.is(blank.get());
    }

    /** {@link #apply(SpellLoomBlockEntity, boolean, String, String, String)} with no cosmetics. */
    public static String apply(SpellLoomBlockEntity loom, boolean convert) {
        return apply(loom, convert, "", "", "");
    }

    /**
     * The refusal a requested school earns, or {@code null} when it may be used. Automatic
     * (empty or {@code auto}) is always usable. Pure, so the screen can mirror it.
     */
    public static String schoolReason(String school) {
        return switch (SpellSchoolChoice.check(school)) {
            case AUTOMATIC, ACCEPTED -> null;
            case DISABLED -> REASON_SCHOOL_DISABLED;
            case MALFORMED, NOT_INSTALLED -> REASON_SCHOOL_UNKNOWN;
        };
    }

    /**
     * What {@link #applySchoolChange} would do with the loom as it stands: {@link
     * InscriptionPlan#REASON_OK}, or the reason it would refuse. Pure; moves nothing.
     *
     * <p>Only a Spell Loom carrier scroll in the target slot can be changed: exactly one intact
     * Ars entry, which {@link ScrollKind#ANS_CARRIER} already guarantees. The source and output
     * slots play no part, because the change happens in place.
     */
    public static String planSchoolChange(SpellLoomBlockEntity loom, String school) {
        return planSchoolChange(loom.getItems(), school);
    }

    /** {@link #planSchoolChange(SpellLoomBlockEntity, String)} over any three-slot view (audit ANS-012). */
    public static String planSchoolChange(net.neoforged.neoforge.items.IItemHandler items, String school) {
        if (!IronsCompat.isLoaded()) {
            return REASON_IRONS_MISSING;
        }
        ItemStack target = items.getStackInSlot(SpellLoomBlockEntity.SLOT_SCROLL);
        if (ScrollKind.classify(target) != ScrollKind.ANS_CARRIER) {
            return REASON_NOT_A_CARRIER;
        }
        String refusal = schoolReason(school);
        if (refusal != null) {
            return refusal;
        }
        CrossModSpell entry = IronsBookBindingUtil.extractSingleEntry(target).orElse(null);
        if (entry == null) {
            return REASON_NOT_A_CARRIER;
        }
        if (SpellSchoolChoice.normalize(school).equals(SpellSchoolChoice.normalize(entry.school().orElse("")))) {
            return REASON_SCHOOL_UNCHANGED;
        }
        return InscriptionPlan.REASON_OK;
    }

    /**
     * Give the carrier scroll in the target slot a new school, or make it Automatic, without
     * rebuilding it. Only the entry's school field changes: the spell, its name, background,
     * icon, the native container and the stack size are untouched, and nothing is consumed.
     * Every check runs first against the live stack; the slot is then replaced in one write, so
     * a refusal leaves all three slots exactly as they were.
     */
    public static String applySchoolChange(SpellLoomBlockEntity loom, String school) {
        String reason = planSchoolChange(loom, school);
        if (!InscriptionPlan.REASON_OK.equals(reason)) {
            return reason;
        }
        ItemStackHandler items = loom.getItems();
        ItemStack updated = items.getStackInSlot(SpellLoomBlockEntity.SLOT_SCROLL).copy();
        CrossModSpellList list = CrossModSpellComponents.get(updated);
        if (list.isEmpty()) {
            return REASON_NOT_A_CARRIER;
        }
        updated.set(ModDataComponents.CROSS_SPELLS.get(),
            CrossModSpellComponents.withEntrySchool(list, 0, SpellSchoolChoice.normalize(school)));
        items.setStackInSlot(SpellLoomBlockEntity.SLOT_SCROLL, updated);
        loom.setChanged();
        return InscriptionPlan.REASON_OK;
    }

    /**
     * Run one inscription. Returns {@link InscriptionPlan#REASON_OK} on success, or the reason
     * code that refused it -- in which case nothing at all has moved.
     *
     * @param convert when true, an already-filled target is blanked as part of this operation.
     *                Only ever passed by the explicit conversion action, never by the default
     *                inscribe button.
     */
    public static String apply(SpellLoomBlockEntity loom, boolean convert,
                               String name, String nature, String iconSymbol) {
        return apply(loom, convert, name, nature, iconSymbol, "");
    }

    /**
     * {@link #apply(SpellLoomBlockEntity, boolean, String, String, String)} that also gives the
     * new carrier a mechanical school. Empty or {@code auto} is Automatic. A school this server
     * cannot use is refused before anything moves, like every other refusal here.
     */
    public static String apply(SpellLoomBlockEntity loom, boolean convert,
                               String name, String nature, String iconSymbol, String school) {
        ItemStackHandler items = loom.getItems();
        int revisionBefore = loom.inventoryRevision();

        // Replan freshly on the server for each actual request with a single source decode (ANS-32).
        PlannedOperation op = planOperation(items, convert, activeSourceReader());
        InscriptionPlan plan = op.plan();
        if (!plan.isPermitted()) {
            return plan.reasonCode();
        }
        if (op.spell() == null) {
            return REASON_NO_ARS_SPELL;
        }

        InscriptionOutcome outcome = InscriptionOutcome.of(
            plan, op.sourceSnapshot().getCount(), op.targetSnapshot().getCount());
        if (!outcome.isPermitted()) {
            return outcome.reasonCode();
        }
        String schoolRefusal = schoolReason(school);
        if (schoolRefusal != null) {
            return schoolRefusal;
        }

        ItemStack carrier = ArsSpellExportUtil.createIronsScrollCarrier(
            op.spell(), name, nature, iconSymbol, SpellSchoolChoice.normalize(school));
        if (carrier.isEmpty() || ScrollKind.classify(carrier) != ScrollKind.ANS_CARRIER) {
            return REASON_CARRIER_FAILED;
        }
        carrier.setCount(outcome.transformedTargets());

        // Recheck slot content and revision immediately before writing (ANS-32).
        if (loom.inventoryRevision() != revisionBefore
            || !items.getStackInSlot(SpellLoomBlockEntity.SLOT_OUTPUT).isEmpty()
            || !exactSlotEquals(items.getStackInSlot(SpellLoomBlockEntity.SLOT_SOURCE), op.sourceSnapshot())
            || !exactSlotEquals(items.getStackInSlot(SpellLoomBlockEntity.SLOT_SCROLL), op.targetSnapshot())) {
            return REASON_INVALID_TARGET;
        }

        // Validation complete -- mutation begins here, and only here.
        if (outcome.consumedFromSource() > 0) {
            items.extractItem(SpellLoomBlockEntity.SLOT_SOURCE, outcome.consumedFromSource(), false);
        }
        items.extractItem(SpellLoomBlockEntity.SLOT_SCROLL, outcome.transformedTargets(), false);
        items.setStackInSlot(SpellLoomBlockEntity.SLOT_OUTPUT, carrier);
        loom.setChanged();
        return InscriptionPlan.REASON_OK;
    }

    private static boolean exactSlotEquals(ItemStack live, ItemStack snapshot) {
        if (live.isEmpty() && snapshot.isEmpty()) {
            return true;
        }
        return live.getCount() == snapshot.getCount() && ItemStack.isSameItemSameComponents(live, snapshot);
    }
}
