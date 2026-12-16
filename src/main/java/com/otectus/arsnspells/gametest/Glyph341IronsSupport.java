package com.otectus.arsnspells.gametest;

import io.redspace.ironsspellbooks.api.events.ModifySpellLevelEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Iron's-typed helpers for the 3.4.1 GameTests, kept out of every {@code @GameTestHolder} class so
 * an Iron's type never appears in a holder's lambda signature (the Iron's-absent profile would
 * fail to load the holder).
 */
final class Glyph341IronsSupport {
    private Glyph341IronsSupport() {
    }

    /** Counts and optionally changes Iron's level and cast events for one player. */
    static final class EventProbe implements AutoCloseable {
        int levelEvents;
        int castEvents;
        int lastCastLevel = -1;
        private final Consumer<ModifySpellLevelEvent> levels;
        private final Consumer<SpellOnCastEvent> casts;

        EventProbe(ServerPlayer player, int levelBonus, int castLevelBonus, double costFactor) {
            levels = event -> {
                if (event.getEntity() != player) return;
                levelEvents++;
                if (levelBonus != 0) event.addLevels(levelBonus);
            };
            casts = event -> {
                if (event.getEntity() != player) return;
                castEvents++;
                if (castLevelBonus != 0) event.setSpellLevel(event.getSpellLevel() + castLevelBonus);
                if (costFactor != 1.0) event.setManaCost((int) Math.round(event.getManaCost() * costFactor));
                lastCastLevel = event.getSpellLevel();
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ModifySpellLevelEvent.class, levels);
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, SpellOnCastEvent.class, casts);
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(levels);
            NeoForge.EVENT_BUS.unregister(casts);
        }
    }

    static AutoCloseable probe(ServerPlayer player, int levelBonus, int castLevelBonus, double costFactor) {
        return new EventProbe(player, levelBonus, castLevelBonus, costFactor);
    }

    static int levelEvents(AutoCloseable probe) { return ((EventProbe) probe).levelEvents; }
    static int castEvents(AutoCloseable probe) { return ((EventProbe) probe).castEvents; }
    static int lastCastLevel(AutoCloseable probe) { return ((EventProbe) probe).lastCastLevel; }

    static void close(AutoCloseable probe) {
        ((EventProbe) probe).close();
    }

    static int maxLevel(String spell) {
        return SpellRegistry.getSpell(ResourceLocation.parse(spell)).getMaxLevel();
    }

    /** Change Iron's effective maximum through its own config holder, as a config-event listener does; returns the previous value. */
    static int setMaxLevel(String spell, int max) {
        AbstractSpell native_ = SpellRegistry.getSpell(ResourceLocation.parse(spell));
        try {
            Class<?> manager = Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigManager");
            Field config = manager.getDeclaredField("config");
            config.setAccessible(true);
            java.util.Map<?, ?> holders = (java.util.Map<?, ?>) config.get(manager.getField("INSTANCE").get(null));
            Object holder = holders.get(native_);
            if (holder == null) throw new IllegalStateException("Iron's has no config holder for " + spell);
            Class<?> parameterType = Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigParameter");
            Object parameter = parameter("MAX_LEVEL");
            int previous = native_.getMaxLevel();
            holder.getClass().getMethod("set", parameterType, Object.class).invoke(holder, parameter, max);
            native_.resetRarityWeights();
            if (native_.getMaxLevel() != max) throw new IllegalStateException("Iron's still reports " + native_.getMaxLevel());
            return previous;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("could not change Iron's maximum level of " + spell, failure);
        }
    }

    /** The parameter object Iron's reads: SpellConfigParameter (3.15.1+) or IronConfigParameters (3.15.0). */
    private static Object parameter(String name) throws ReflectiveOperationException {
        try {
            return Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigParameter").getField(name).get(null);
        } catch (NoSuchFieldException olderBuild) {
            return Class.forName("io.redspace.ironsspellbooks.api.config.IronConfigParameters").getField(name).get(null);
        }
    }

    /**
     * Move {@code spell} to another school the way Iron's own configuration does (its
     * {@code SpellConfigHolder}), returning the previous school id. Iron's getSchoolType reads it at
     * once; the caller rebuilds ANS's live layer.
     */
    static String setSchool(String spell, String school) {
        AbstractSpell native_ = SpellRegistry.getSpell(ResourceLocation.parse(spell));
        io.redspace.ironsspellbooks.api.spells.SchoolType target =
            io.redspace.ironsspellbooks.api.registry.SchoolRegistry.REGISTRY.get(ResourceLocation.parse(school));
        if (target == null) throw new IllegalArgumentException("no Iron's school " + school);
        try {
            Class<?> manager = Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigManager");
            Field config = manager.getDeclaredField("config");
            config.setAccessible(true);
            java.util.Map<?, ?> holders = (java.util.Map<?, ?>) config.get(manager.getField("INSTANCE").get(null));
            Object holder = holders.get(native_);
            if (holder == null) throw new IllegalStateException("Iron's has no config holder for " + spell);
            Class<?> parameterType = Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigParameter");
            String previous = native_.getSchoolType().getId().toString();
            holder.getClass().getMethod("set", parameterType, Object.class).invoke(holder, parameter("SCHOOL"), target);
            if (!native_.getSchoolType().getId().toString().equals(school))
                throw new IllegalStateException("Iron's still reports " + native_.getSchoolType().getId());
            return previous;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("could not change Iron's school of " + spell, failure);
        }
    }

    /** The book's native spells in slot order as "id@level", skipping ANS proxies. */
    static List<String> nativeSpells(ItemStack book) {
        List<String> out = new ArrayList<>();
        if (!ISpellContainer.isSpellContainer(book)) return out;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells()) {
            String id = slot.getSpell().getSpellId();
            if (!com.otectus.arsnspells.spell.CrossModSpellComponents.isArsCrossProxyId(id)) out.add(id + "@" + slot.getLevel());
        }
        return out;
    }

    static int proxySlots(ItemStack book) {
        if (!ISpellContainer.isSpellContainer(book)) return 0;
        int count = 0;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells())
            if (com.otectus.arsnspells.spell.CrossModSpellComponents.isArsCrossProxyId(slot.getSpell().getSpellId())) count++;
        return count;
    }

    static int maxSpellCount(ItemStack book) {
        return ISpellContainer.isSpellContainer(book) ? ISpellContainer.get(book).getMaxSpellCount() : 0;
    }

    /** A fresh, uninitialized Iron's UniqueSpellBook carrying at least one locked innate spell. */
    static ItemStack uniqueSpellBook() {
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (item instanceof io.redspace.ironsspellbooks.item.UniqueSpellBook unique) {
                ItemStack probe = new ItemStack(unique);
                unique.initializeSpellContainer(probe);
                if (!lockedNativeSpells(probe).isEmpty()) {
                    return new ItemStack(unique);
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** A fresh Iron's non-unique SpellBook initialized with its default capacity and zero spells. */
    static ItemStack freshEmptySpellBook() {
        var preferred = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "netherite_spell_book"));
        if (preferred instanceof io.redspace.ironsspellbooks.item.SpellBook sb
                && !(sb instanceof io.redspace.ironsspellbooks.item.UniqueSpellBook)) {
            ItemStack stack = new ItemStack(sb);
            sb.initializeSpellContainer(stack);
            return stack;
        }
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (item instanceof io.redspace.ironsspellbooks.item.SpellBook sb
                    && !(sb instanceof io.redspace.ironsspellbooks.item.UniqueSpellBook)
                    && sb.getMaxSpellSlots() > 0) {
                ItemStack stack = new ItemStack(sb);
                sb.initializeSpellContainer(stack);
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Put native spells into the first free slots of an Iron's book (growing its capacity if needed). */
    static void addNativeSpells(ItemStack book, String[] spells, int[] levels) {
        ISpellContainer container = ISpellContainer.getOrCreate(book);
        var mutable = container.mutableCopy();
        if (mutable.getMaxSpellCount() < spells.length + 2) mutable.setMaxSpellCount(spells.length + 2);
        for (int i = 0; i < spells.length; i++) mutable.addSpell(SpellRegistry.getSpell(ResourceLocation.parse(spells[i])), levels[i], false);
        ISpellContainer.set(book, mutable.toImmutable());
    }

    /** Non-proxy locked spells in slot order as "id@level#locked". */
    static List<String> lockedNativeSpells(ItemStack book) {
        List<String> out = new ArrayList<>();
        if (!ISpellContainer.isSpellContainer(book)) return out;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells()) {
            String id = slot.getSpell().getSpellId();
            if (!com.otectus.arsnspells.spell.CrossModSpellComponents.isArsCrossProxyId(id) && slot.isLocked()) {
                out.add(id + "@" + slot.getLevel() + "#locked");
            }
        }
        return out;
    }

    /** Marks the native proxy slot for {@code poolId} as locked ({@code canRemove() == false}). */
    static boolean lockProxySlot(ItemStack book, int poolId) {
        AbstractSpell proxy = com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry.get(poolId);
        if (proxy == null || !ISpellContainer.isSpellContainer(book)) return false;
        ISpellContainer container = ISpellContainer.get(book);
        int index = container.getIndexForSpell(proxy);
        if (index < 0) return false;
        int level = container.getSpellAtIndex(index).getLevel();
        var mutable = container.mutableCopy();
        mutable.removeSpellAtIndex(index);
        boolean ok = mutable.addSpellAtIndex(proxy, level, index, true);
        if (ok) ISpellContainer.set(book, mutable.toImmutable());
        return ok;
    }

    /** Adds a duplicate native proxy slot for {@code poolId} into grown capacity (corrupted container fixture). */
    static boolean addDuplicateProxySlot(ItemStack book, int poolId) {
        AbstractSpell proxy = com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry.get(poolId);
        if (proxy == null || !ISpellContainer.isSpellContainer(book)) return false;
        ISpellContainer existing = ISpellContainer.get(book);
        SpellSlot[] before = existing.getAllSpells();
        SpellSlot[] grown = java.util.Arrays.copyOf(before, before.length + 1);
        grown[before.length] = SpellSlot.of(new io.redspace.ironsspellbooks.api.spells.SpellData(proxy, 1, false), before.length);
        ISpellContainer.set(book, new io.redspace.ironsspellbooks.capabilities.magic.SpellContainer(
            grown.length, existing.isSpellWheel(), existing.mustEquip(), existing.isImproved(), grown));
        return true;
    }

    /** Returns the refusal translation key from selective Inscription Table extraction preview, or null. */
    static String tableExtractionPreviewKey(ItemStack book, int index) {
        var preview = com.otectus.arsnspells.spell.irons.IronsTableExtraction.preview(book, index);
        return preview == null ? null : preview.refusalKey();
    }
}
