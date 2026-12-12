package com.otectus.arsnspells.compat.irons.glyph;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SchoolType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.IForgeRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Iron's-isolated: what the loaded Iron's spell registry actually contains, in the shape the
 * imported-glyph catalog is generated from and verified against.
 *
 * <p>The shipped catalog ({@code ars_n_spells/iron_glyph_catalog.json}) is generated from
 * these inventories, taken in development runtimes of each pinned Iron's build with default
 * configs, and committed; a GameTest compares it with the registry of whatever Iron's build is
 * loaded. Rarity per level is read through {@link AbstractSpell#getRarity}, so it reflects the
 * loaded rarity configuration, which is what the default Ars tier is derived from.
 */
public final class IronsSpellInventory {
    private IronsSpellInventory() {}

    public record Entry(String spell, String school, String castType, int minLevel, int maxLevel, int minRarity,
                        List<String> rarityByLevel, boolean requiresLearning, boolean enabled, String spellClass,
                        String icon, boolean ansProxy, boolean none) {}

    public static List<Entry> loaded() {
        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(probes());
        List<Entry> entries = new ArrayList<>(snapshot.entries().size());
        for (SpellInventoryReader.EntryData data : snapshot.entries()) {
            entries.add(new Entry(data.spell(), data.school(), data.castType(), data.minLevel(), data.maxLevel(),
                data.minRarity(), data.rarityByLevel(), data.requiresLearning(), data.enabled(), data.spellClass(),
                data.icon(), data.ansProxy(), data.none()));
        }
        return entries;
    }

    /** The loaded inventory as stable, sorted JSON, labelled with the Iron's build it came from. */
    public static String toJson() {
        return export().json();
    }

    /** Snapshot, serialized JSON, and any per-spell warnings or skips encountered during reading. */
    public static IronGlyphBridge.InventoryExport export() {
        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(probes());
        String version = ModList.get().getModContainerById("irons_spellbooks")
            .map(c -> c.getModInfo().getVersion().toString()).orElse("absent");
        return new IronGlyphBridge.InventoryExport(snapshot.toJson(version), snapshot.warnings(), snapshot.skipped());
    }

    static List<SpellInventoryReader.SpellProbe> probes() {
        IForgeRegistry<AbstractSpell> registry = SpellRegistry.REGISTRY.get();
        if (registry == null) return List.of();
        AbstractSpell noneSpell;
        try {
            noneSpell = SpellRegistry.none();
        } catch (RuntimeException | LinkageError ignored) {
            noneSpell = null;
        }
        List<SpellInventoryReader.SpellProbe> out = new ArrayList<>();
        for (AbstractSpell spell : registry.getValues()) {
            if (spell == null) continue;
            out.add(probeFor(registry, spell, spell == noneSpell));
        }
        return out;
    }

    private static SpellInventoryReader.SpellProbe probeFor(IForgeRegistry<AbstractSpell> registry, AbstractSpell spell, boolean none) {
        return new SpellInventoryReader.SpellProbe() {
            @Override public String spellClassName() { return spell.getClass().getName(); }
            @Override public @Nullable String registryKey() {
                ResourceLocation key = registry.getKey(spell);
                return key == null ? null : key.toString();
            }
            @Override public boolean isNone() { return none; }
            @Override public boolean isAnsProxy() { return spell instanceof com.otectus.arsnspells.spell.irons.ArsCrossProxySpell; }
            @Override public @Nullable String spellResource() {
                ResourceLocation id = spell.getSpellResource();
                return id == null ? null : id.toString();
            }
            @Override public @Nullable String schoolId() {
                SchoolType school = spell.getSchoolType();
                if (school == null) return null;
                ResourceLocation id = school.getId();
                return id == null ? null : id.toString();
            }
            @Override public @Nullable String castTypeName() {
                CastType castType = spell.getCastType();
                return castType == null ? null : castType.name();
            }
            @Override public int minLevel() { return spell.getMinLevel(); }
            @Override public int maxLevel() { return spell.getMaxLevel(); }
            @Override public int minRarity() { return spell.getMinRarity(); }
            @Override public @Nullable String rarityName(int level) {
                SpellRarity rarity = spell.getRarity(level);
                return rarity == null ? null : rarity.name();
            }
            @Override public boolean requiresLearning() { return spell.requiresLearning(); }
            @Override public boolean isEnabled() { return spell.isEnabled(); }
            @Override public @Nullable String iconResource() {
                ResourceLocation icon = spell.getSpellIconResource();
                return icon == null ? null : icon.toString();
            }
        };
    }
}
