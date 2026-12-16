package com.otectus.arsnspells.compat.curios;

import com.hollingsworth.arsnouveau.common.items.SpellBook;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Reflection-based Curios slot scan shared by the Ars-side
 * ({@link com.otectus.arsnspells.events.CurioDiscountHandler}), Iron's-side
 * ({@link IronsCurioDiscountHandler}) spell-discount handlers, and Curios-equipped
 * Ars Nouveau spellbook integration.
 *
 * <p>The Curios API is only compile-time here and its inventory types differ between the
 * Forge 1.20.1 (Curios 5.x) and NeoForge 1.21.1 (Curios 9.x) builds, so the scan reaches it
 * reflectively. Method handles are cached after the first lookup to keep the cast hot path
 * cheap. Every access returns 0 / empty / fails soft when Curios is absent or its API shifts,
 * so callers never need a try/catch.
 *
 * @since 2.5.0 (extracted from CurioDiscountHandler so both cast paths share it)
 */
public final class CuriosAccess {
    /**
     * Slot identifiers used by Ars Curio Spellbook across loaders:
     * {@code "spell_book"} on Forge 1.20.1, {@code "ars_spellbook"} on NeoForge 1.21.1.
     */
    public static final List<String> ARS_SPELLBOOK_SLOTS = List.of("spell_book", "ars_spellbook");

    /** Equipped Curio stack paired with the slot identifier and index where it lives. */
    public record EquippedSlot(String slotId, int index, ItemStack stack) {}

    private static volatile boolean initAttempted = false;
    private static volatile Class<?> curiosApi;
    private static volatile Method mGetInventory;
    private static volatile Method mGetCurios;
    private static volatile Method mGetStacks;
    private static volatile Method mGetSlots;
    private static volatile Method mGetStackInSlot;

    private CuriosAccess() {}

    /**
     * Count the player's worn curios whose ItemStack carries {@code tag}.
     * Returns 0 if Curios is absent or any inventory access throws.
     */
    public static int countTagged(Player player, TagKey<Item> tag) {
        if (player == null || tag == null) {
            return 0;
        }
        Map<?, ?> slotMap = resolveSlotMap(player);
        if (slotMap.isEmpty()) {
            return 0;
        }
        try {
            int count = 0;
            for (Object entry : slotMap.values()) {
                Object inv = getStacksHandler(entry);
                if (inv == null) continue;
                int slotCount = getSlotCount(inv);
                for (int i = 0; i < slotCount; i++) {
                    ItemStack stack = getStack(inv, i);
                    if (!stack.isEmpty() && stack.is(tag)) {
                        count++;
                    }
                }
            }
            return count;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Returns true if {@code player} currently wears an Ars Nouveau {@link SpellBook} in Curios. */
    public static boolean hasEquippedArsSpellBook(Player player) {
        return findEquippedArsSpellBook(player).isPresent();
    }

    /**
     * Returns {@code player}'s main-hand stack if non-empty, otherwise the first equipped Curios
     * Ars {@link SpellBook} stack, or {@link ItemStack#EMPTY} if neither is present.
     */
    public static ItemStack mainHandOrEquippedArsSpellBook(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!mainHand.isEmpty()) {
            return mainHand;
        }
        return findEquippedArsSpellBook(player)
            .map(EquippedSlot::stack)
            .orElse(ItemStack.EMPTY);
    }

    /**
     * Finds the first equipped Ars Nouveau {@link SpellBook} in {@code player}'s Curios slots,
     * preferring {@link #ARS_SPELLBOOK_SLOTS} before scanning any remaining Curios slot types.
     */
    public static Optional<EquippedSlot> findEquippedArsSpellBook(Player player) {
        return findMatchingCurio(
            player,
            stack -> stack.getItem() instanceof SpellBook,
            ARS_SPELLBOOK_SLOTS.toArray(String[]::new)
        );
    }

    /**
     * Finds the first non-empty Curio matching {@code predicate} for {@code player}, scanning
     * {@code preferredSlotIds} in order before falling back to any other Curios slots.
     */
    public static Optional<EquippedSlot> findMatchingCurio(
            Player player,
            Predicate<ItemStack> predicate,
            String... preferredSlotIds) {
        if (player == null || predicate == null) {
            return Optional.empty();
        }
        Map<?, ?> slotMap = resolveSlotMap(player);
        if (slotMap.isEmpty()) {
            return Optional.empty();
        }
        try {
            Set<String> visited = new HashSet<>();
            if (preferredSlotIds != null) {
                for (String preferred : preferredSlotIds) {
                    if (preferred == null || !visited.add(preferred)) {
                        continue;
                    }
                    Optional<EquippedSlot> match = scanSlotEntry(preferred, slotMap.get(preferred), predicate);
                    if (match.isPresent()) {
                        return match;
                    }
                }
            }
            for (Map.Entry<?, ?> entry : slotMap.entrySet()) {
                if (!(entry.getKey() instanceof String slotId) || !visited.add(slotId)) {
                    continue;
                }
                Optional<EquippedSlot> match = scanSlotEntry(slotId, entry.getValue(), predicate);
                if (match.isPresent()) {
                    return match;
                }
            }
            return Optional.empty();
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Reads the Curio stack at {@code (slotId, index)}, returning {@link ItemStack#EMPTY} if unavailable. */
    public static ItemStack getCurioStack(Player player, String slotId, int index) {
        if (player == null || slotId == null || index < 0) {
            return ItemStack.EMPTY;
        }
        Map<?, ?> slotMap = resolveSlotMap(player);
        if (slotMap.isEmpty()) {
            return ItemStack.EMPTY;
        }
        try {
            Object entry = slotMap.get(slotId);
            if (entry == null) {
                return ItemStack.EMPTY;
            }
            Object inv = getStacksHandler(entry);
            if (inv == null) {
                return ItemStack.EMPTY;
            }
            int slotCount = getSlotCount(inv);
            if (index >= slotCount) {
                return ItemStack.EMPTY;
            }
            return getStack(inv, index);
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }

    private static Optional<EquippedSlot> scanSlotEntry(String slotId, Object entry, Predicate<ItemStack> predicate)
            throws Throwable {
        if (entry == null) {
            return Optional.empty();
        }
        Object inv = getStacksHandler(entry);
        if (inv == null) {
            return Optional.empty();
        }
        int slotCount = getSlotCount(inv);
        for (int i = 0; i < slotCount; i++) {
            ItemStack stack = getStack(inv, i);
            if (!stack.isEmpty() && predicate.test(stack)) {
                return Optional.of(new EquippedSlot(slotId, i, stack));
            }
        }
        return Optional.empty();
    }

    private static Object getStacksHandler(Object entry) throws Throwable {
        if (mGetStacks == null) {
            mGetStacks = entry.getClass().getMethod("getStacks");
        }
        return mGetStacks.invoke(entry);
    }

    private static int getSlotCount(Object inv) throws Throwable {
        if (mGetSlots == null) {
            mGetSlots = inv.getClass().getMethod("getSlots");
        }
        return (int) mGetSlots.invoke(inv);
    }

    private static ItemStack getStack(Object inv, int index) throws Throwable {
        if (mGetStackInSlot == null) {
            mGetStackInSlot = inv.getClass().getMethod("getStackInSlot", int.class);
        }
        Object obj = mGetStackInSlot.invoke(inv, index);
        return obj instanceof ItemStack stack ? stack : ItemStack.EMPTY;
    }

    private static Map<?, ?> resolveSlotMap(Player player) {
        if (!resolve()) {
            return Map.of();
        }
        try {
            Object optional = mGetInventory.invoke(null, player);
            // Curios 5.x on Forge 1.20.1 answers a LazyOptional; the NeoForge build's Curios 9.x
            // answers a java.util.Optional. Resolve the Forge one to the same shape.
            if (optional instanceof net.minecraftforge.common.util.LazyOptional<?> lazy) {
                optional = lazy.resolve();
            }
            if (!(optional instanceof Optional<?> opt) || opt.isEmpty()) {
                return Map.of();
            }
            Object handler = opt.get();
            if (mGetCurios == null) {
                mGetCurios = handler.getClass().getMethod("getCurios");
            }
            Object slots = mGetCurios.invoke(handler);
            return slots instanceof Map<?, ?> slotMap ? slotMap : Map.of();
        } catch (Throwable t) {
            return Map.of();
        }
    }

    private static boolean resolve() {
        if (curiosApi != null) {
            return true;
        }
        if (initAttempted) {
            return false;
        }
        initAttempted = true;
        try {
            curiosApi = Class.forName("top.theillusivec4.curios.api.CuriosApi", false,
                CuriosAccess.class.getClassLoader());
            mGetInventory = curiosApi.getMethod("getCuriosInventory", LivingEntity.class);
            return true;
        } catch (Throwable t) {
            curiosApi = null;
            return false;
        }
    }
}
