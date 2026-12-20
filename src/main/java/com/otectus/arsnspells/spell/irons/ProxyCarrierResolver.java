package com.otectus.arsnspells.spell.irons;

import com.otectus.arsnspells.compat.curios.CuriosAccess;
import com.otectus.arsnspells.spell.CrossCastNbt;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Exact native context wins; an explicit but stale/ambiguous slot stays unresolved rather than
 * guessing a different carrier; context-free fallback requires one unique matching carrier (ANS-08).
 */
public final class ProxyCarrierResolver {
    private ProxyCarrierResolver() {}

    public record Carrier(ItemStack stack, CompoundTag entry) {}

    /** Parsed indexed Curios slot name ({@code "<slotId>_<index>"}), as formatted by Iron's SpellSelectionManager. */
    public record IndexedCurioSlot(String slotId, int index) {}

    /**
     * Parse Iron's {@code "<identifier>_<index>"} Curios slot string, splitting at the final
     * underscore so slot IDs containing underscores (e.g. {@code "spell_book_0"}) parse cleanly.
     */
    @Nullable
    public static IndexedCurioSlot parseIndexedCurioSlot(@Nullable String slot) {
        if (slot == null || slot.isEmpty()) {
            return null;
        }
        int sep = slot.lastIndexOf('_');
        if (sep <= 0 || sep >= slot.length() - 1) {
            return null;
        }
        String slotId = slot.substring(0, sep);
        String indexText = slot.substring(sep + 1);
        for (int i = 0; i < indexText.length(); i++) {
            char c = indexText.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        try {
            int index = Integer.parseInt(indexText);
            return index >= 0 ? new IndexedCurioSlot(slotId, index) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * Resolve the unique entry for {@code poolId} on {@code stack}. Returns {@code null} when zero
     * or multiple entries on {@code stack} share {@code poolId} (ANS-08).
     */
    @Nullable
    public static Carrier from(@Nullable ItemStack stack, int poolId) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) {
            return null;
        }
        CompoundTag entry = CrossCastNbt.findEntryByProxyPoolId(stack.getTag(), poolId);
        return entry == null ? null : new Carrier(stack, entry);
    }

    /** True when {@code stack} holds duplicate sidecar entries for {@code poolId} (ambiguous within one book). */
    public static boolean hasDuplicateEntries(@Nullable ItemStack stack, int poolId) {
        return stack != null && !stack.isEmpty() && stack.hasTag()
            && CrossCastNbt.countEntriesByProxyPoolId(stack.getTag(), poolId) > 1;
    }

    /**
     * Resolve the server-authoritative carrier stack for an active cast, independent of client
     * wheel selection. Explicit casting items, {@code CastSource.SPELLBOOK}, and explicit equipment
     * slots are authoritative: if an explicit slot is stale, empty, or holds duplicate entries,
     * returns {@code null} rather than falling through to another book.
     */
    @Nullable
    public static Carrier casting(Player player, MagicData data, int poolId) {
        if (player == null || data == null) {
            return null;
        }
        ItemStack nativeItem = data.getPlayerCastingItem();
        if (isSpellContainer(nativeItem)) {
            return from(nativeItem, poolId);
        }
        if (data.getCastSource() == CastSource.SPELLBOOK) {
            ItemStack equipped = Utils.getPlayerSpellbookStack(player);
            if (equipped != null && !equipped.isEmpty()) {
                return from(equipped, poolId);
            }
            return unambiguous(player, poolId);
        }
        String slot = data.getCastingEquipmentSlot();
        if (slot != null && !slot.isEmpty()) {
            ItemStack slotStack = resolveSlotStack(player, slot);
            return isSpellContainer(slotStack) ? from(slotStack, poolId) : null;
        }
        return unambiguous(player, poolId);
    }

    /** True when the authoritative carrier for this cast holds duplicate entries for {@code poolId}. */
    public static boolean isCastingCarrierAmbiguous(Player player, MagicData data, int poolId) {
        if (player == null || data == null) {
            return false;
        }
        ItemStack nativeItem = data.getPlayerCastingItem();
        if (isSpellContainer(nativeItem)) {
            return hasDuplicateEntries(nativeItem, poolId);
        }
        if (data.getCastSource() == CastSource.SPELLBOOK) {
            ItemStack equipped = Utils.getPlayerSpellbookStack(player);
            if (equipped != null && !equipped.isEmpty()) {
                return hasDuplicateEntries(equipped, poolId);
            }
            return hasDuplicateEntries(player.getMainHandItem(), poolId)
                || hasDuplicateEntries(player.getOffhandItem(), poolId);
        }
        String slot = data.getCastingEquipmentSlot();
        if (slot != null && !slot.isEmpty()) {
            ItemStack slotStack = resolveSlotStack(player, slot);
            return isSpellContainer(slotStack) && hasDuplicateEntries(slotStack, poolId);
        }
        return hasDuplicateEntries(Utils.getPlayerSpellbookStack(player), poolId)
            || hasDuplicateEntries(player.getMainHandItem(), poolId)
            || hasDuplicateEntries(player.getOffhandItem(), poolId);
    }

    private static boolean isSpellContainer(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && ISpellContainer.isSpellContainer(stack);
    }

    /**
     * Resolve the stack currently occupying Iron's selection slot {@code slot}, including indexed
     * Curios slots ({@code "<id>_<index>"}) via the gated {@link CuriosAccess} adapter. Returns
     * {@link ItemStack#EMPTY} when the slot is unknown, empty, stale, or Curios lookup failed.
     */
    public static ItemStack resolveSlotStack(@Nullable Player player, @Nullable String slot) {
        if (player == null || slot == null || slot.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (io.redspace.ironsspellbooks.compat.Curios.SPELLBOOK_SLOT.equals(slot)) {
            ItemStack book = Utils.getPlayerSpellbookStack(player);
            return book == null ? ItemStack.EMPTY : book;
        }
        if (SpellSelectionManager.MAINHAND.equals(slot)) {
            return player.getMainHandItem();
        }
        if (SpellSelectionManager.OFFHAND.equals(slot)) {
            return player.getOffhandItem();
        }
        for (EquipmentSlot armor : EquipmentSlot.values()) {
            if (armor.getType() == EquipmentSlot.Type.ARMOR && armor.getName().equals(slot)) {
                return player.getItemBySlot(armor);
            }
        }
        IndexedCurioSlot indexed = parseIndexedCurioSlot(slot);
        if (indexed != null) {
            CuriosAccess.SlotStackResult lookup =
                CuriosAccess.lookupCurioStack(player, indexed.slotId(), indexed.index());
            if (lookup.status() == CuriosAccess.LookupStatus.OK) {
                return lookup.stack();
            }
            return ItemStack.EMPTY;
        }
        return ItemStack.EMPTY;
    }

    /**
     * Resolve the carrier in an explicit selection slot. Treats an explicit but stale/missing/
     * ambiguous slot as unresolved ({@code null}) — callers must NOT fall back to another carrier
     * when explicit slot information was supplied (ANS-08).
     */
    @Nullable
    public static Carrier inSelectionSlot(@Nullable Player player, @Nullable String slot, int poolId) {
        if (player == null || slot == null || slot.isEmpty()) {
            return null;
        }
        ItemStack stack = resolveSlotStack(player, slot);
        return from(stack, poolId);
    }

    /**
     * Context-free fallback used ONLY when no render scope and no selection slot exist: returns
     * the carrier only when exactly one carried candidate holds a unique entry for {@code poolId}.
     */
    @Nullable
    public static Carrier unambiguous(Player player, int poolId) {
        if (player == null) {
            return null;
        }
        return unique(poolId, Utils.getPlayerSpellbookStack(player), player.getMainHandItem(), player.getOffhandItem());
    }

    @Nullable
    public static Carrier unique(int poolId, ItemStack... candidates) {
        Carrier found = null;
        for (ItemStack stack : candidates) {
            if (hasDuplicateEntries(stack, poolId)) {
                return null;
            }
            Carrier next = from(stack, poolId);
            if (next == null) {
                continue;
            }
            if (found != null && found.stack() != next.stack()) {
                return null;
            }
            found = next;
        }
        return found;
    }
}
