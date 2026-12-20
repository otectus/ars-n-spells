package com.otectus.arsnspells.block;

import com.otectus.arsnspells.menu.SpellLoomMenu;
import com.otectus.arsnspells.inscription.LoomInscription;
import com.otectus.arsnspells.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Backs the {@link SpellLoomBlock}. Holds three slots: an Ars spell source, a
 * blank Iron's scroll, and the inscribed-scroll output. The inscription itself is
 * driven server-side from {@link com.otectus.arsnspells.network.SpellLoomExportPacket}.
 */
public class SpellLoomBlockEntity extends BlockEntity implements MenuProvider {
    private static final Logger LOGGER = LoggerFactory.getLogger(SpellLoomBlockEntity.class);
    public static final int SLOT_SOURCE = 0;
    public static final int SLOT_SCROLL = 1;
    public static final int SLOT_OUTPUT = 2;
    public static final int SLOT_COUNT = 3;

    private final List<CompoundTag> recoveryRecords = new ArrayList<>();
    private int inventoryRevision;

    private final ItemStackHandler items = new ItemStackHandler(SLOT_COUNT) {
        @Override
        public void setSize(int size) {
            super.setSize(SLOT_COUNT);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return switch (slot) {
                case SLOT_SOURCE -> LoomInscription.isSource(stack);
                case SLOT_SCROLL -> LoomInscription.isTarget(stack);
                default -> false;
            };
        }

        @Override
        protected void onContentsChanged(int slot) {
            inventoryRevision++;
            setChanged();
        }
    };
    private LazyOptional<IItemHandler> itemHandler = automation(null);
    private final java.util.EnumMap<Direction, LazyOptional<IItemHandler>> sidedHandlers =
        new java.util.EnumMap<>(Direction.class);

    public SpellLoomBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SPELL_LOOM.get(), pos, state);
        for (Direction direction : Direction.values()) {
            sidedHandlers.put(direction, automation(direction));
        }
    }

    public ItemStackHandler getItems() {
        return items;
    }

    public int inventoryRevision() {
        return inventoryRevision;
    }

    public List<CompoundTag> recoveryRecords() {
        return Collections.unmodifiableList(recoveryRecords);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return (side == null ? itemHandler : sidedHandlers.get(side)).cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        itemHandler.invalidate();
        sidedHandlers.values().forEach(LazyOptional::invalidate);
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        itemHandler = automation(null);
        for (Direction direction : Direction.values()) {
            sidedHandlers.put(direction, automation(direction));
        }
    }

    /** Top supplies sources; horizontal faces supply scrolls; bottom extracts output.
     * Unsided pipes may supply either input and extract output. Only the menu can remove inputs. */
    private LazyOptional<IItemHandler> automation(@Nullable Direction side) {
        return LazyOptional.of(() -> new IItemHandler() {
            @Override public int getSlots() { return SLOT_COUNT; }
            @Override public ItemStack getStackInSlot(int slot) { return items.getStackInSlot(slot); }
            @Override public int getSlotLimit(int slot) { return items.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                boolean face = side == null || (side == Direction.UP && slot == SLOT_SOURCE)
                    || (side != Direction.UP && side != Direction.DOWN && slot == SLOT_SCROLL);
                return face && items.isItemValid(slot, stack);
            }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return isItemValid(slot, stack) ? items.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slot == SLOT_OUTPUT && (side == null || side == Direction.DOWN)
                    ? items.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }
        });
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("items", items.serializeNBT());
        WorkstationInventoryCodec.saveRecoveryRecords(tag, recoveryRecords);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        WorkstationInventoryCodec.DecodeResult<ItemStack> decoded =
            WorkstationInventoryCodec.decode(tag, SLOT_COUNT);
        for (int i = 0; i < SLOT_COUNT; i++) {
            items.setStackInSlot(i, decoded.slots().get(i));
        }
        recoveryRecords.clear();
        recoveryRecords.addAll(decoded.recoveryRecords());
        if (decoded.hadAnomaly()) {
            LOGGER.warn("[SpellLoom] {} loaded malformed inventory ({}); kept {} recovery record(s) without dropping items on load",
                worldPosition, String.join("; ", decoded.warnings()), recoveryRecords.size());
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.ars_n_spells.spell_loom");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new SpellLoomMenu(id, inv, this);
    }

    /** Drops the three working slots and any recoverable records once (called on block removal). */
    public void dropContents() {
        if (level == null) {
            return;
        }
        WorkstationInventoryCodec.DrainResult<ItemStack> drained =
            WorkstationInventoryCodec.drainRecoverableStacks(recoveryRecords);
        SimpleContainer container = new SimpleContainer(SLOT_COUNT + drained.recovered().size());
        int outIdx = 0;
        for (int i = 0; i < SLOT_COUNT; i++) {
            container.setItem(outIdx++, items.getStackInSlot(i).copy());
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
        for (ItemStack recovered : drained.recovered()) {
            container.setItem(outIdx++, recovered.copy());
        }
        if (drained.undecodableCount() > 0) {
            LOGGER.warn("[SpellLoom] {} removed with {} undecodable recovery record(s) that could not be materialized as items",
                worldPosition, drained.undecodableCount());
        }
        Containers.dropContents(level, worldPosition, container);
    }
}
