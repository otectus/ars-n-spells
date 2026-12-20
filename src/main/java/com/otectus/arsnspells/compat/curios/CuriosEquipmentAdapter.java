package com.otectus.arsnspells.compat.curios;

import com.google.common.collect.Multimap;
import com.otectus.arsnspells.events.EquipmentHandler;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.event.CurioChangeEvent;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Forge 1.20.1 typed adapter for Curios 5.x (ANS-20).
 *
 * <p>Isolates all {@code top.theillusivec4.curios.*} imports, event subscriptions, and Forge
 * {@code LazyOptional} unwrapping behind the {@code ModPresence.isLoaded("curios")} boundary so
 * common classes remain native-Curios-type-free and all slot reads dispatch through the public
 * Curios interfaces rather than concrete handler classes.
 */
public final class CuriosEquipmentAdapter {
    private static final Logger LOGGER = LoggerFactory.getLogger(CuriosEquipmentAdapter.class);
    private static final AtomicBoolean EVENTS_REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean WARNED_MODIFIER_READ = new AtomicBoolean(false);
    private static final AtomicBoolean WARNED_SLOT_READ = new AtomicBoolean(false);

    private CuriosEquipmentAdapter() {}

    /** Register the typed CurioChangeEvent subscriber once on the Forge gameplay event bus. */
    public static void registerEventsOnce() {
        if (EVENTS_REGISTERED.compareAndSet(false, true)) {
            MinecraftForge.EVENT_BUS.register(EventBridge.class);
        }
    }

    /**
     * Visit every non-empty worn Curio stack together with its Curios attribute modifiers,
     * preserving Curios's own slot context and stable slot UUID.
     */
    public static void forEachWornCurio(
            Player player,
            BiConsumer<ItemStack, Multimap<Attribute, AttributeModifier>> consumer) {
        if (player == null || consumer == null) {
            return;
        }
        try {
            Optional<ICuriosItemHandler> resolved = CuriosApi.getCuriosInventory(player).resolve();
            if (resolved.isEmpty()) {
                return;
            }
            List<SlotResult> worn = resolved.get().findCurios(stack -> !stack.isEmpty());
            for (SlotResult result : worn) {
                ItemStack item = result.stack();
                if (item.isEmpty()) {
                    continue;
                }
                SlotContext context = result.slotContext();
                Multimap<Attribute, AttributeModifier> modifiers = CuriosApi.getAttributeModifiers(
                    context, CuriosApi.getSlotUuid(context), item);
                consumer.accept(item, modifiers);
            }
        } catch (Throwable failure) {
            if (WARNED_MODIFIER_READ.compareAndSet(false, true)) {
                LOGGER.warn("[ANS] Curios equipment modifier read failed; Curios mana bonuses may be skipped: {}: {}",
                    failure.getClass().getSimpleName(), failure.getMessage());
            } else {
                LOGGER.debug("Curios equipment modifier read failed", failure);
            }
        }
    }

    /**
     * Read all Curios slots for {@code player} via the typed {@link ICuriosItemHandler} /
     * {@link ICurioStacksHandler} / {@link IDynamicStackHandler} interfaces.
     */
    public static CuriosAccess.SlotMapResult readSlotMap(Player player) {
        if (player == null) {
            return CuriosAccess.SlotMapResult.ok(Map.of());
        }
        try {
            Optional<ICuriosItemHandler> resolved = CuriosApi.getCuriosInventory(player).resolve();
            if (resolved.isEmpty()) {
                return CuriosAccess.SlotMapResult.ok(Map.of());
            }
            Map<String, ICurioStacksHandler> curios = resolved.get().getCurios();
            if (curios == null || curios.isEmpty()) {
                return CuriosAccess.SlotMapResult.ok(Map.of());
            }
            Map<String, List<ItemStack>> snapshot = new LinkedHashMap<>();
            for (Map.Entry<String, ICurioStacksHandler> entry : curios.entrySet()) {
                String slotId = entry.getKey();
                ICurioStacksHandler handler = entry.getValue();
                if (slotId == null || handler == null) {
                    continue;
                }
                IDynamicStackHandler stacks = handler.getStacks();
                if (stacks == null) {
                    continue;
                }
                int slotCount = Math.max(0, stacks.getSlots());
                List<ItemStack> items = new ArrayList<>(slotCount);
                for (int i = 0; i < slotCount; i++) {
                    ItemStack stack = stacks.getStackInSlot(i);
                    items.add(stack != null ? stack : ItemStack.EMPTY);
                }
                snapshot.put(slotId, items);
            }
            return CuriosAccess.SlotMapResult.ok(snapshot);
        } catch (Throwable failure) {
            if (WARNED_SLOT_READ.compareAndSet(false, true)) {
                LOGGER.warn("[ANS] Curios slot lookup failed; treating as lookup failure rather than empty inventory: {}: {}",
                    failure.getClass().getSimpleName(), failure.getMessage());
            } else {
                LOGGER.debug("Curios slot lookup failed", failure);
            }
            return CuriosAccess.SlotMapResult.failed();
        }
    }

    public static final class EventBridge {
        private EventBridge() {}

        @SubscribeEvent
        public static void onCurioChange(CurioChangeEvent event) {
            if (event.getEntity() instanceof Player player) {
                EquipmentHandler.markCurioDirty(player);
            }
        }
    }
}
