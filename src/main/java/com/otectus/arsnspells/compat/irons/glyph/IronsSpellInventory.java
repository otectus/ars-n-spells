package com.otectus.arsnspells.compat.irons.glyph;

import com.otectus.arsnspells.glyph.catalog.SpellInventoryEntry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SchoolType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the loaded Iron's spell registry into plain {@link SpellInventoryEntry} records.
 *
 * <p>Iron's-isolated: reached only through {@link IronGlyphBridgeImpl}. Every value comes from
 * Iron's own API at the moment of the call, so the result reflects the server's current spell
 * config (maximum levels, rarity weights, disables), which is what the catalog check compares
 * against the shipped startup catalog.
 */
public final class IronsSpellInventory {

    private IronsSpellInventory() {
    }

    public static List<SpellInventoryEntry> snapshot() {
        return snapshotReport().entries();
    }

    public static SpellInventoryEntry.Snapshot snapshotReport() {
        return SpellInventoryReader.readAll(probes());
    }

    static List<SpellInventoryReader.SpellProbe> probes() {
        AbstractSpell none;
        try {
            none = SpellRegistry.none();
        } catch (RuntimeException | LinkageError ignored) {
            none = null;
        }
        List<SpellInventoryReader.SpellProbe> out = new ArrayList<>();
        for (AbstractSpell spell : SpellRegistry.REGISTRY) {
            if (spell == null) continue;
            out.add(probeFor(spell, spell == none));
        }
        return out;
    }

    private static SpellInventoryReader.SpellProbe probeFor(AbstractSpell spell, boolean isNone) {
        return new SpellInventoryReader.SpellProbe() {
            @Override public String spellClassName() { return spell.getClass().getName(); }
            @Override public @Nullable String registryKey() {
                ResourceLocation key = SpellRegistry.REGISTRY.getKey(spell);
                return key == null ? null : key.toString();
            }
            @Override public boolean isNone() { return isNone; }
            @Override public @Nullable String spellId() { return spell.getSpellId(); }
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
            @Override public @Nullable String rarityName(int level) {
                SpellRarity rarity = spell.getRarity(level);
                return rarity == null ? null : rarity.name();
            }
            @Override public int manaCost(int level) { return spell.getManaCost(level); }
            @Override public int castTime(int level) { return spell.getCastTime(level); }
            @Override public int spellCooldown() { return spell.getSpellCooldown(); }
            @Override public int recastCountAtMax(int maxLevel) { return spell.getRecastCount(maxLevel, null); }
            @Override public boolean requiresLearning() { return spell.requiresLearning(); }
            @Override public boolean isEnabled() { return spell.isEnabled(); }
            @Override public boolean allowCrafting() { return spell.allowCrafting(); }
            @Override public boolean allowLooting() { return spell.allowLooting(); }
            @Override public @Nullable String componentId() { return spell.getComponentId(); }
            @Override public @Nullable String translate(String componentId) { return Component.translatable(componentId).getString(); }
            @Override public @Nullable String spellName() { return spell.getSpellName(); }
            @Override public @Nullable String iconResource() {
                ResourceLocation icon = spell.getSpellIconResource();
                return icon == null ? null : icon.toString();
            }
        };
    }

    static String titleCase(String path) {
        return SpellInventoryReader.titleCase(path);
    }
}
