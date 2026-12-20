package com.otectus.arsnspells.compat.curios;

import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.otectus.arsnspells.compat.CompatIds;
import com.otectus.arsnspells.compat.ModPresence;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Curios slot access shared by Ars/Iron's spell-discount handlers, Curios-equipped Ars Nouveau
 * spellbook integration, and indexed Curios carrier lookup (ANS-20).
 *
 * <p>Keeps its public API completely native-Curios-type-free. At runtime when Curios is loaded,
 * slot reads dispatch through {@link CuriosEquipmentAdapter} using the typed Curios interfaces.
 * Reflective inventory dispatch (used by custom/test providers) publishes immutable per-class /
 * per-interface bindings rather than caching a single concrete class's method across unrelated
 * implementations, distinguishes lookup failures from empty inventories, and warns once on failure.
 */
public final class CuriosAccess {
    private static final Logger LOGGER = LoggerFactory.getLogger(CuriosAccess.class);

    /**
     * Slot identifiers used by Ars Curio Spellbook across loaders:
     * {@code "spell_book"} on Forge 1.20.1, {@code "ars_spellbook"} on NeoForge 1.21.1.
     */
    public static final List<String> ARS_SPELLBOOK_SLOTS = List.of("spell_book", "ars_spellbook");

    /** Equipped Curio stack paired with the slot identifier and index where it lives. */
    public record EquippedSlot(String slotId, int index, ItemStack stack) {}

    /** Distinguishes empty Curios inventories from absent providers and failed lookups. */
    public enum LookupStatus {
        OK,
        PROVIDER_ABSENT,
        LOOKUP_FAILED
    }

    /** Full snapshot of Curios slot lists paired with lookup status. */
    public record SlotMapResult(LookupStatus status, Map<String, List<ItemStack>> slots) {
        public static SlotMapResult ok(Map<String, List<ItemStack>> slots) {
            return new SlotMapResult(LookupStatus.OK, slots == null ? Map.of() : slots);
        }

        public static SlotMapResult absent() {
            return new SlotMapResult(LookupStatus.PROVIDER_ABSENT, Map.of());
        }

        public static SlotMapResult failed() {
            return new SlotMapResult(LookupStatus.LOOKUP_FAILED, Map.of());
        }
    }

    /** Indexed slot lookup result distinguishing absent/failed provider from empty slot. */
    public record SlotStackResult(LookupStatus status, ItemStack stack) {
        public static SlotStackResult ok(ItemStack stack) {
            return new SlotStackResult(LookupStatus.OK, stack == null ? ItemStack.EMPTY : stack);
        }

        public static SlotStackResult absent() {
            return new SlotStackResult(LookupStatus.PROVIDER_ABSENT, ItemStack.EMPTY);
        }

        public static SlotStackResult failed() {
            return new SlotStackResult(LookupStatus.LOOKUP_FAILED, ItemStack.EMPTY);
        }
    }

    /** Immutable per-class method bindings for reflective providers (never split across fields). */
    private record HandlerBinding(Method getCurios) {}
    private record EntryBinding(Method getStacks) {}
    private record StacksBinding(Method getSlots, Method getStackInSlot) {}

    private static final Map<Class<?>, Optional<HandlerBinding>> HANDLER_BINDINGS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<EntryBinding>> ENTRY_BINDINGS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<StacksBinding>> STACKS_BINDINGS = new ConcurrentHashMap<>();
    private static final AtomicBoolean WARNED_REFLECTIVE_FAILURE = new AtomicBoolean(false);

    private static volatile Function<Player, SlotMapResult> testSlotProvider = null;

    private CuriosAccess() {}

    /** Test seam allowing unit tests to exercise missing, failing, or multi-implementation providers. */
    static void setSlotProviderForTesting(Function<Player, SlotMapResult> provider) {
        testSlotProvider = provider;
        WARNED_REFLECTIVE_FAILURE.set(false);
    }

    static boolean hasWarnedFailureForTesting() {
        return WARNED_REFLECTIVE_FAILURE.get();
    }

    static void clearBindingCachesForTesting() {
        HANDLER_BINDINGS.clear();
        ENTRY_BINDINGS.clear();
        STACKS_BINDINGS.clear();
        WARNED_REFLECTIVE_FAILURE.set(false);
    }

    /** Inspect all Curios slots for {@code player}, preserving provider/failure distinction. */
    public static SlotMapResult inspectSlots(Player player) {
        Function<Player, SlotMapResult> override = testSlotProvider;
        if (override != null) {
            try {
                SlotMapResult result = override.apply(player);
                return result != null ? result : SlotMapResult.failed();
            } catch (Throwable failure) {
                warnReflectiveFailureOnce("test Curios provider failed", failure);
                return SlotMapResult.failed();
            }
        }
        if (player == null) {
            return SlotMapResult.ok(Map.of());
        }
        if (!isCuriosModLoaded()) {
            return SlotMapResult.absent();
        }
        return com.otectus.arsnspells.compat.curios.CuriosEquipmentAdapter.readSlotMap(player);
    }

    /** Generic slot-map snapshot used by reflective inventory resolution and bootstrap-free tests. */
    public record RawSlotMapResult<T>(LookupStatus status, Map<String, List<T>> slots) {
        public static <T> RawSlotMapResult<T> ok(Map<String, List<T>> slots) {
            return new RawSlotMapResult<>(LookupStatus.OK, slots == null ? Map.of() : slots);
        }

        public static <T> RawSlotMapResult<T> absent() {
            return new RawSlotMapResult<>(LookupStatus.PROVIDER_ABSENT, Map.of());
        }

        public static <T> RawSlotMapResult<T> failed() {
            return new RawSlotMapResult<>(LookupStatus.LOOKUP_FAILED, Map.of());
        }
    }

    /**
     * Read Curios slots from an arbitrary reflective inventory handler (or unwrap a Forge
     * {@code LazyOptional} / {@code Optional} holding one). Publishes one immutable binding per
     * concrete class / public declaring interface so multiple implementations coexist safely in
     * the same JVM.
     */
    public static SlotMapResult readReflectiveInventory(Object rawInventory) {
        RawSlotMapResult<ItemStack> raw = readReflectiveSlots(rawInventory,
            obj -> obj instanceof ItemStack stack ? stack : ItemStack.EMPTY);
        return new SlotMapResult(raw.status(), raw.slots());
    }

    static <T> RawSlotMapResult<T> readReflectiveSlots(Object rawInventory, Function<Object, T> elementMapper) {
        if (rawInventory == null) {
            return RawSlotMapResult.absent();
        }
        try {
            Object candidate = rawInventory;
            if (candidate instanceof net.minecraftforge.common.util.LazyOptional<?> lazy) {
                candidate = lazy.resolve();
            }
            if (candidate instanceof Optional<?> opt) {
                if (opt.isEmpty()) {
                    return RawSlotMapResult.ok(Map.of());
                }
                candidate = opt.get();
            }
            if (candidate == null) {
                return RawSlotMapResult.ok(Map.of());
            }
            Optional<HandlerBinding> handlerBinding = resolveHandlerBinding(candidate.getClass());
            if (handlerBinding.isEmpty()) {
                warnReflectiveFailureOnce("Curios handler " + candidate.getClass().getName() + " lacks getCurios()", null);
                return RawSlotMapResult.failed();
            }
            Object rawMap = handlerBinding.get().getCurios().invoke(candidate);
            if (!(rawMap instanceof Map<?, ?> slotMap)) {
                warnReflectiveFailureOnce("Curios handler getCurios() did not return a Map", null);
                return RawSlotMapResult.failed();
            }
            if (slotMap.isEmpty()) {
                return RawSlotMapResult.ok(Map.of());
            }
            Map<String, List<T>> snapshot = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : slotMap.entrySet()) {
                if (!(entry.getKey() instanceof String slotId) || entry.getValue() == null) {
                    continue;
                }
                Object slotHandler = entry.getValue();
                Optional<EntryBinding> entryBinding = resolveEntryBinding(slotHandler.getClass());
                if (entryBinding.isEmpty()) {
                    warnReflectiveFailureOnce("Curios slot handler " + slotHandler.getClass().getName() + " lacks getStacks()", null);
                    return RawSlotMapResult.failed();
                }
                Object stacksObj = entryBinding.get().getStacks().invoke(slotHandler);
                if (stacksObj == null) {
                    continue;
                }
                Optional<StacksBinding> stacksBinding = resolveStacksBinding(stacksObj.getClass());
                if (stacksBinding.isEmpty()) {
                    warnReflectiveFailureOnce("Curios stack handler " + stacksObj.getClass().getName()
                        + " lacks getSlots()/getStackInSlot(int)", null);
                    return RawSlotMapResult.failed();
                }
                Object countObj = stacksBinding.get().getSlots().invoke(stacksObj);
                if (!(countObj instanceof Integer slotCount) || slotCount < 0) {
                    warnReflectiveFailureOnce("Curios stack handler returned invalid slot count", null);
                    return RawSlotMapResult.failed();
                }
                List<T> items = new ArrayList<>(slotCount);
                for (int i = 0; i < slotCount; i++) {
                    Object stackObj = stacksBinding.get().getStackInSlot().invoke(stacksObj, i);
                    items.add(elementMapper.apply(stackObj));
                }
                snapshot.put(slotId, Collections.unmodifiableList(items));
            }
            return RawSlotMapResult.ok(Collections.unmodifiableMap(snapshot));
        } catch (Throwable failure) {
            warnReflectiveFailureOnce("Reflective Curios inventory read failed", failure);
            return RawSlotMapResult.failed();
        }
    }

    /**
     * Count the player's worn curios whose ItemStack carries {@code tag}.
     * Returns 0 if Curios is absent or any inventory access fails.
     */
    public static int countTagged(Player player, TagKey<Item> tag) {
        if (player == null || tag == null) {
            return 0;
        }
        SlotMapResult lookup = inspectSlots(player);
        if (lookup.status() != LookupStatus.OK || lookup.slots().isEmpty()) {
            return 0;
        }
        int count = 0;
        for (List<ItemStack> items : lookup.slots().values()) {
            for (ItemStack stack : items) {
                if (stack != null && !stack.isEmpty() && stack.is(tag)) {
                    count++;
                }
            }
        }
        return count;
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
        SlotMapResult lookup = inspectSlots(player);
        if (lookup.status() != LookupStatus.OK || lookup.slots().isEmpty()) {
            return Optional.empty();
        }
        Map<String, List<ItemStack>> slotMap = lookup.slots();
        Set<String> visited = new HashSet<>();
        if (preferredSlotIds != null) {
            for (String preferred : preferredSlotIds) {
                if (preferred == null || !visited.add(preferred)) {
                    continue;
                }
                Optional<EquippedSlot> match = scanSlotItems(preferred, slotMap.get(preferred), predicate);
                if (match.isPresent()) {
                    return match;
                }
            }
        }
        for (Map.Entry<String, List<ItemStack>> entry : slotMap.entrySet()) {
            String slotId = entry.getKey();
            if (slotId == null || !visited.add(slotId)) {
                continue;
            }
            Optional<EquippedSlot> match = scanSlotItems(slotId, entry.getValue(), predicate);
            if (match.isPresent()) {
                return match;
            }
        }
        return Optional.empty();
    }

    /**
     * Looks up the Curio stack at {@code (slotId, index)}, preserving lookup status so callers can
     * distinguish an empty/missing slot from an unavailable or failing provider.
     */
    public static SlotStackResult lookupCurioStack(Player player, String slotId, int index) {
        if (player == null || slotId == null || index < 0) {
            return SlotStackResult.ok(ItemStack.EMPTY);
        }
        SlotMapResult lookup = inspectSlots(player);
        if (lookup.status() != LookupStatus.OK) {
            return lookup.status() == LookupStatus.PROVIDER_ABSENT
                ? SlotStackResult.absent()
                : SlotStackResult.failed();
        }
        List<ItemStack> items = lookup.slots().get(slotId);
        if (items == null || index >= items.size()) {
            return SlotStackResult.ok(ItemStack.EMPTY);
        }
        ItemStack stack = items.get(index);
        return SlotStackResult.ok(stack != null ? stack : ItemStack.EMPTY);
    }

    /** Reads the Curio stack at {@code (slotId, index)}, returning {@link ItemStack#EMPTY} if unavailable. */
    public static ItemStack getCurioStack(Player player, String slotId, int index) {
        return lookupCurioStack(player, slotId, index).stack();
    }

    private static Optional<EquippedSlot> scanSlotItems(String slotId, List<ItemStack> items, Predicate<ItemStack> predicate) {
        if (items == null) {
            return Optional.empty();
        }
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (stack != null && !stack.isEmpty() && predicate.test(stack)) {
                return Optional.of(new EquippedSlot(slotId, i, stack));
            }
        }
        return Optional.empty();
    }

    private static boolean isCuriosModLoaded() {
        try {
            return ModPresence.isLoaded(CompatIds.CURIOS);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Optional<HandlerBinding> resolveHandlerBinding(Class<?> runtimeClass) {
        return HANDLER_BINDINGS.computeIfAbsent(runtimeClass, cls -> {
            Method m = findPublicMethod(cls, "getCurios");
            if (m == null || !Map.class.isAssignableFrom(m.getReturnType())) {
                return Optional.empty();
            }
            return Optional.of(new HandlerBinding(m));
        });
    }

    private static Optional<EntryBinding> resolveEntryBinding(Class<?> runtimeClass) {
        return ENTRY_BINDINGS.computeIfAbsent(runtimeClass, cls -> {
            Method m = findPublicMethod(cls, "getStacks");
            return m == null ? Optional.empty() : Optional.of(new EntryBinding(m));
        });
    }

    private static Optional<StacksBinding> resolveStacksBinding(Class<?> runtimeClass) {
        return STACKS_BINDINGS.computeIfAbsent(runtimeClass, cls -> {
            Method getSlots = findPublicMethod(cls, "getSlots");
            Method getStackInSlot = findPublicMethod(cls, "getStackInSlot", int.class);
            if (getSlots == null || (getSlots.getReturnType() != int.class && getSlots.getReturnType() != Integer.class)
                || getStackInSlot == null) {
                return Optional.empty();
            }
            return Optional.of(new StacksBinding(getSlots, getStackInSlot));
        });
    }

    /**
     * Resolve a public callable method preferring a public declaring interface when present,
     * falling back to the concrete class's public method (safe for package-private classes that
     * implement a public interface as well as distinct public concrete implementations).
     */
    private static Method findPublicMethod(Class<?> runtimeClass, String name, Class<?>... params) {
        for (Class<?> iface : collectInterfaces(runtimeClass)) {
            if (!isPubliclyAccessible(iface)) {
                continue;
            }
            try {
                Method m = iface.getMethod(name, params);
                if (Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())) {
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
                // continue scanning interfaces
            }
        }
        try {
            Method m = runtimeClass.getMethod(name, params);
            if (Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())) {
                if (!isPubliclyAccessible(m.getDeclaringClass())) {
                    m.setAccessible(true);
                }
                return m;
            }
        } catch (NoSuchMethodException | RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static boolean isPubliclyAccessible(Class<?> type) {
        for (Class<?> cur = type; cur != null; cur = cur.getEnclosingClass()) {
            if (!Modifier.isPublic(cur.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    private static Set<Class<?>> collectInterfaces(Class<?> type) {
        Set<Class<?>> result = new HashSet<>();
        for (Class<?> cur = type; cur != null; cur = cur.getSuperclass()) {
            for (Class<?> iface : cur.getInterfaces()) {
                if (result.add(iface)) {
                    result.addAll(collectInterfaces(iface));
                }
            }
        }
        return result;
    }

    private static void warnReflectiveFailureOnce(String detail, Throwable failure) {
        if (WARNED_REFLECTIVE_FAILURE.compareAndSet(false, true)) {
            if (failure != null) {
                LOGGER.warn("[ANS] {}: {}: {}", detail, failure.getClass().getSimpleName(), failure.getMessage());
            } else {
                LOGGER.warn("[ANS] {}", detail);
            }
        } else if (failure != null) {
            LOGGER.debug(detail, failure);
        }
    }
}
