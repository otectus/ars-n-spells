package com.otectus.arsnspells.gametest;

import io.redspace.ironsspellbooks.api.events.ModifySpellLevelEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Iron's-typed helpers for the 3.4.1 GameTests. Kept out of every {@code @GameTestHolder} class:
 * Forge resolves a holder's synthetic lambda signatures reflectively, and an Iron's type there
 * breaks the whole holder in the Iron's-absent profile.
 */
final class Glyph341IronsSupport {
    private Glyph341IronsSupport() {}

    /** Counts (and optionally changes) Iron's level and cast events for one player. */
    static final class EventProbe implements AutoCloseable {
        final ServerPlayer player;
        final int levelBonus;
        final double costFactor;
        int levelEvents;
        int castEvents;
        int lastCastLevel = -1;
        int lastCastCost = -1;
        private final Consumer<ModifySpellLevelEvent> levels;
        private final Consumer<SpellOnCastEvent> casts;

        EventProbe(ServerPlayer player, int levelBonus, double costFactor) {
            this.player = player;
            this.levelBonus = levelBonus;
            this.costFactor = costFactor;
            this.levels = event -> {
                if (event.getEntity() != player) return;
                levelEvents++;
                if (levelBonus != 0) event.addLevels(levelBonus);
            };
            this.casts = event -> {
                if (event.getEntity() != player) return;
                castEvents++;
                if (costFactor != 1.0) event.setManaCost((int) Math.round(event.getManaCost() * costFactor));
                lastCastLevel = event.getSpellLevel();
                lastCastCost = event.getManaCost();
            };
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ModifySpellLevelEvent.class, levels);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, SpellOnCastEvent.class, casts);
        }

        @Override
        public void close() {
            MinecraftForge.EVENT_BUS.unregister(levels);
            MinecraftForge.EVENT_BUS.unregister(casts);
        }
    }

    /** A probe as a plain handle, so GameTest holders never carry its type in a lambda signature. */
    static AutoCloseable probe(ServerPlayer player, int levelBonus, double costFactor) {
        return new EventProbe(player, levelBonus, costFactor);
    }

    static int levelEvents(AutoCloseable probe) { return ((EventProbe) probe).levelEvents; }
    static int castEvents(AutoCloseable probe) { return ((EventProbe) probe).castEvents; }
    static int lastCastLevel(AutoCloseable probe) { return ((EventProbe) probe).lastCastLevel; }
    static int lastCastCost(AutoCloseable probe) { return ((EventProbe) probe).lastCastCost; }

    static void close(AutoCloseable probe) {
        ((EventProbe) probe).close();
    }

    static int manaCost(String spell, int level) {
        return SpellRegistry.getSpell(new ResourceLocation(spell)).getManaCost(level);
    }

    /**
     * Change Iron's effective maximum level of {@code spell} the way a configuration-event listener
     * does (through Iron's own {@code SpellConfigHolder}), returning the previous value. Iron's
     * getters read it at once; the caller rebuilds ANS's live layer.
     */
    static int setMaxLevel(String spell, int max) {
        AbstractSpell native_ = SpellRegistry.getSpell(new ResourceLocation(spell));
        try {
            Class<?> manager = Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigManager");
            Field instance = manager.getField("INSTANCE");
            Field config = manager.getDeclaredField("config");
            config.setAccessible(true);
            java.util.Map<?, ?> holders = (java.util.Map<?, ?>) config.get(instance.get(null));
            Object holder = holders.get(native_);
            if (holder == null) throw new IllegalStateException("Iron's has no config holder for " + spell + "; was the config built?");
            Object parameter = maxLevelParameter();
            int previous = native_.getMaxLevel();
            holder.getClass().getMethod("set", Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigParameter"), Object.class)
                .invoke(holder, parameter, max);
            native_.resetRarityWeights();
            if (native_.getMaxLevel() != max) throw new IllegalStateException("Iron's still reports " + native_.getMaxLevel() + " for " + spell);
            return previous;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("could not change Iron's maximum level of " + spell, failure);
        }
    }

    /** The parameter object Iron's getMaxLevel reads: SpellConfigParameter.MAX_LEVEL (3.16) or IronConfigParameters.MAX_LEVEL (3.15). */
    private static Object maxLevelParameter() throws ReflectiveOperationException {
        return parameter("MAX_LEVEL");
    }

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
        AbstractSpell native_ = SpellRegistry.getSpell(new ResourceLocation(spell));
        io.redspace.ironsspellbooks.api.spells.SchoolType target =
            io.redspace.ironsspellbooks.api.registry.SchoolRegistry.REGISTRY.get().getValue(new ResourceLocation(school));
        if (target == null) throw new IllegalArgumentException("no Iron's school " + school);
        try {
            Class<?> manager = Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigManager");
            Field config = manager.getDeclaredField("config");
            config.setAccessible(true);
            java.util.Map<?, ?> holders = (java.util.Map<?, ?>) config.get(manager.getField("INSTANCE").get(null));
            Object holder = holders.get(native_);
            if (holder == null) throw new IllegalStateException("Iron's has no config holder for " + spell + "; was the config built?");
            String previous = native_.getSchoolType().getId().toString();
            holder.getClass().getMethod("set", Class.forName("io.redspace.ironsspellbooks.api.config.SpellConfigParameter"), Object.class)
                .invoke(holder, parameter("SCHOOL"), target);
            if (!native_.getSchoolType().getId().toString().equals(school))
                throw new IllegalStateException("Iron's still reports " + native_.getSchoolType().getId() + " for " + spell);
            return previous;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("could not change Iron's school of " + spell, failure);
        }
    }

    /** Put native spells into the first free slots of an Iron's book (growing its capacity to fit). */
    static void addNativeSpells(ItemStack book, String[] spells, int[] levels) {
        ISpellContainer container = ISpellContainer.getOrCreate(book);
        ISpellContainerMutable mutable = container.mutableCopy();
        if (mutable.getMaxSpellCount() < spells.length + 2) mutable.setMaxSpellCount(spells.length + 2);
        for (int i = 0; i < spells.length; i++) mutable.addSpell(SpellRegistry.getSpell(new ResourceLocation(spells[i])), levels[i], false);
        ISpellContainer.set(book, mutable.toImmutable());
    }

    /** The book's native spells in slot order as "id@level", skipping ANS proxies. */
    static List<String> nativeSpells(ItemStack book) {
        List<String> out = new ArrayList<>();
        if (!ISpellContainer.isSpellContainer(book)) return out;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells()) {
            String id = slot.getSpell().getSpellId();
            if (!com.otectus.arsnspells.spell.CrossCastNbt.isArsCrossProxyId(id)) out.add(id + "@" + slot.getLevel());
        }
        return out;
    }

    /** How many ANS proxy slots the book's native container holds. */
    static int proxySlots(ItemStack book) {
        if (!ISpellContainer.isSpellContainer(book)) return 0;
        int count = 0;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells())
            if (com.otectus.arsnspells.spell.CrossCastNbt.isArsCrossProxyId(slot.getSpell().getSpellId())) count++;
        return count;
    }

    static int maxSpellCount(ItemStack book) {
        return ISpellContainer.isSpellContainer(book) ? ISpellContainer.get(book).getMaxSpellCount() : 0;
    }

    static void clearCooldowns(ServerPlayer player) {
        IronsGlyphTestSupport.clearCooldowns(player);
    }

    /** A fresh, uninitialized Iron's UniqueSpellBook carrying at least one locked innate spell. */
    static ItemStack uniqueSpellBook() {
        for (var item : net.minecraftforge.registries.ForgeRegistries.ITEMS) {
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
        var preferred = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
            new ResourceLocation("irons_spellbooks", "netherite_spell_book"));
        if (preferred instanceof io.redspace.ironsspellbooks.item.SpellBook sb
                && !(sb instanceof io.redspace.ironsspellbooks.item.UniqueSpellBook)) {
            ItemStack stack = new ItemStack(sb);
            sb.initializeSpellContainer(stack);
            return stack;
        }
        for (var item : net.minecraftforge.registries.ForgeRegistries.ITEMS) {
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

    /** Non-proxy locked spells in slot order as "id@level#locked". */
    static List<String> lockedNativeSpells(ItemStack book) {
        List<String> out = new ArrayList<>();
        if (!ISpellContainer.isSpellContainer(book)) return out;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells()) {
            String id = slot.getSpell().getSpellId();
            if (!com.otectus.arsnspells.spell.CrossCastNbt.isArsCrossProxyId(id) && slot.isLocked()) {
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
        ISpellContainerMutable mutable = container.mutableCopy();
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

    /** Index in {@code getActiveSpells()} (Iron's SpellSelection wheel index) for {@code poolId}, or -1. */
    static int wheelIndex(ItemStack book, int poolId) {
        if (!ISpellContainer.isSpellContainer(book)) return -1;
        String wanted = com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry.spellId(poolId).toString();
        List<SpellSlot> active = ISpellContainer.get(book).getActiveSpells();
        for (int i = 0; i < active.size(); i++) {
            SpellSlot slot = active.get(i);
            if (slot.getSpell() != null && wanted.equals(slot.getSpell().getSpellId())) {
                return i;
            }
        }
        return -1;
    }

    /** Returns the refusal translation key from selective Inscription Table extraction preview, or null. */
    static String tableExtractionPreviewKey(ItemStack book, int index) {
        var preview = com.otectus.arsnspells.spell.irons.IronsTableExtraction.preview(book, index);
        return preview == null ? null : preview.refusalKey();
    }
}
