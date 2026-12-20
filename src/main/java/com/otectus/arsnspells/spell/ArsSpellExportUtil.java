package com.otectus.arsnspells.spell;

import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.rituals.InscriptionInputs;
import com.otectus.arsnspells.rituals.InscriptionSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.Optional;

/**
 * Exports an Ars Nouveau spell onto a real Iron's Spellbooks scroll item as an
 * ANS cross-cast sidecar payload. This is the first leg of the 3.0.0
 * Ars &rarr; scroll &rarr; spellbook workflow: the scroll is a carrier that a
 * later binding step copies onto a real spellbook.
 *
 * <p>The class never serializes the spell into a second format &mdash; it routes
 * through {@link CrossCastingHandler#addCrossModSpell(ItemStack, Spell)} so the
 * carrier uses the exact same {@code arsnspells:cross_spells} schema as every
 * other inscribed item, and casting flows through the existing pipeline.
 *
 * <p>No top-level Iron's imports: the scroll item is resolved by registry id
 * string, and the only Iron's-presence concern (whether the scroll item exists)
 * is gated by {@link IronsCompat#isLoaded()}.
 */
public final class ArsSpellExportUtil {
    /** Real Iron's scroll item used as the Ars-spell carrier. */
    public static final ResourceLocation IRONS_SCROLL_ID =
        new ResourceLocation(IronsCompat.MODID, "scroll");

    /** ANS-owned cosmetic marker key (sibling of the cross-spell list, never inside an entry). */
    public static final String TAG_EXPORT_MODE = "arsnspells:export_mode";
    public static final String EXPORT_MODE_SCROLL_CARRIER = "irons_scroll_carrier";

    private ArsSpellExportUtil() {}

    /**
     * Reads the Ars spell carried by {@code stack}, if any. Reuses the ritual
     * source parser so export behaviour never diverges from transcription
     * source parsing. Returns empty for non-Ars sources (e.g. Iron's scrolls).
     */
    public static Optional<Spell> extractArsSpell(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        InscriptionSource source = InscriptionInputs.readSource(stack.copy());
        if (source != null && source.type == CrossSpellType.ARS_NOUVEAU) {
            return Optional.ofNullable(source.arsSpell);
        }
        return Optional.empty();
    }

    /**
     * Builds a real Iron's scroll carrying {@code arsSpell} as an ANS sidecar
     * payload. Returns {@link ItemStack#EMPTY} when Iron's is absent, the scroll
     * item cannot be resolved, or the spell is null.
     */
    public static ItemStack createIronsScrollCarrier(Spell arsSpell) {
        return createIronsScrollCarrier(arsSpell, null, null, null);
    }

    /**
     * Builds an Iron's scroll carrier that also records the Spell Loom display
     * metadata (custom name, nature, icon) on its single Ars entry, so the later
     * book-binding step can surface it in Iron's native spell wheel. Passing null
     * metadata yields a carrier byte-identical to {@link #createIronsScrollCarrier(Spell)}.
     * The proxy pool id stays unallocated here — it is assigned only when the
     * scroll is bound onto an actual spellbook.
     */
    public static ItemStack createIronsScrollCarrier(Spell arsSpell, String customName,
                                                     String nature, String iconSymbol) {
        return createIronsScrollCarrier(arsSpell, customName, nature, iconSymbol, null);
    }

    /**
     * {@link #createIronsScrollCarrier(Spell, String, String, String)} that also records an
     * explicit mechanical school on the entry. Null or empty means Automatic and writes nothing,
     * so the carrier is identical to one made before schools could be chosen. The caller is
     * responsible for having validated {@code school}; nothing here interprets the nature.
     */
    public static ItemStack createIronsScrollCarrier(Spell arsSpell, String customName,
                                                     String nature, String iconSymbol, String school) {
        if (arsSpell == null || !IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        Item item = ForgeRegistries.ITEMS.getValue(IRONS_SCROLL_ID);
        if (item == null) {
            return ItemStack.EMPTY;
        }

        ItemStack out = new ItemStack(item);

        // Iron's treats "is a Scroll item" and "has a spell container" as the same thing and
        // dereferences ISpellContainer.get(...) unguarded in three inscription code paths (one
        // client, two server). A carrier built with only ANS sidecar NBT satisfies
        // `instanceof Scroll` but breaks that invariant, which crashed the client — and would
        // crash a dedicated server — the moment one reached an Inscription Table. Establish the
        // native container FIRST, and refuse to hand back a real Scroll stack if that fails:
        // an empty stack is a visible no-op, an invalid one is a crash waiting in a chest.
        // Gated + referenced by FQN so the Iron's-importing helper only classloads with Iron's
        // present; IronsCompat.isLoaded() was already checked above.
        if (!com.otectus.arsnspells.spell.irons.IronsScrollFactory.initializeCarrierContainer(out)) {
            return ItemStack.EMPTY;
        }

        // Same schema every inscribed item uses -- keeps storage and casting aligned.
        CrossCastNbt.addArsEntryWithMetaToTag(out.getOrCreateTag(),
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, arsSpell.serialize(),
            CrossCastNbt.NO_PROXY_POOL_ID, customName, nature, iconSymbol, school);

        // Cosmetic only; casting still keys off the cross-cast sidecar NBT.
        String label = (customName != null && !customName.isEmpty())
            ? customName : buildDisplayLabel(arsSpell);
        out.setHoverName(Component.translatable("item.ars_n_spells.transcribed_ars_scroll", label));
        out.getOrCreateTag().putString(TAG_EXPORT_MODE, EXPORT_MODE_SCROLL_CARRIER);
        return out;
    }

    /**
     * 3.4.1 review UNBIND-01: a carrier holding exactly {@code entry}, an Ars entry taken off a bound
     * book. The entry is copied whole (the serialized spell, its chosen name, nature, icon and school,
     * and any key a later version added) with its proxy id cleared, so the carrier binds again to a
     * fresh wheel slot exactly like one made at the Spell Loom. Empty when Iron's cannot build a
     * scroll, which callers treat as "cannot extract".
     */
    public static ItemStack carrierFromEntry(net.minecraft.nbt.CompoundTag entry) {
        if (entry == null || !IronsCompat.isLoaded()) return ItemStack.EMPTY;
        Item item = ForgeRegistries.ITEMS.getValue(IRONS_SCROLL_ID);
        if (item == null) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(item);
        if (!com.otectus.arsnspells.spell.irons.IronsScrollFactory.initializeCarrierContainer(out)) return ItemStack.EMPTY;
        net.minecraft.nbt.CompoundTag copy = entry.copy();
        copy.remove(CrossCastNbt.TAG_PROXY_POOL_ID);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        list.add(copy);
        out.getOrCreateTag().put(CrossCastNbt.TAG_CROSS_MOD_SPELLS, list);
        CrossCastNbt.stampSchemaVersion(out.getOrCreateTag());
        String name = copy.getString(CrossCastNbt.TAG_CUSTOM_NAME);
        String label = name.isEmpty() ? labelOf(copy.getCompound(CrossCastNbt.TAG_ARS_SPELL)) : name;
        out.setHoverName(Component.translatable("item.ars_n_spells.transcribed_ars_scroll", label));
        out.getOrCreateTag().putString(TAG_EXPORT_MODE, EXPORT_MODE_SCROLL_CARRIER);
        return out;
    }

    private static String labelOf(net.minecraft.nbt.CompoundTag arsTag) {
        try {
            return buildDisplayLabel(Spell.fromTag(arsTag));
        } catch (RuntimeException unreadable) {
            return "Ars Spell";
        }
    }

    /**
     * Best-effort human-readable label for an Ars spell, derived from its glyph
     * recipe. Used for the carrier hover name and tooltip lines.
     */
    public static String buildDisplayLabel(Spell arsSpell) {
        if (arsSpell == null || arsSpell.recipe == null || arsSpell.recipe.isEmpty()) {
            return "Ars Spell";
        }
        StringBuilder sb = new StringBuilder();
        for (AbstractSpellPart part : arsSpell.recipe) {
            if (part == null || part.getRegistryName() == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" → ");
            }
            sb.append(prettify(part.getRegistryName().getPath()));
            if (sb.length() > 48) {
                sb.append(" …");
                break;
            }
        }
        return sb.length() == 0 ? "Ars Spell" : sb.toString();
    }

    /** "glyph_lightning" -> "Lightning"; drops a leading "glyph_" prefix and title-cases. */
    private static String prettify(String path) {
        String p = path.startsWith("glyph_") ? path.substring("glyph_".length()) : path;
        p = p.replace('_', ' ').trim();
        if (p.isEmpty()) {
            return path;
        }
        return Character.toUpperCase(p.charAt(0)) + p.substring(1).toLowerCase(Locale.ROOT);
    }
}
