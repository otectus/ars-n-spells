package com.otectus.arsnspells.compat.curios;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Thread-scoped tracker carrying the worn Ars {@code SpellBook} {@link ItemStack} across
 * {@code CurioSpellbookActionPacket}'s server-side cast dispatch.
 *
 * <p>Ars Curio Spellbook calls {@code ISpellCaster.castSpell(level, player, MAIN_HAND, ...)}, which
 * initializes {@code SpellContext.casterTool} from the player's main hand instead of the Curios
 * slot. Pushing the worn book for the duration of {@code castSpell} lets
 * {@code MixinSpellResolverPreCast} restore {@code SpellContext.casterTool} accurately.
 */
public final class CurioSpellbookCastScope {
    private static final ThreadLocal<Map<UUID, Deque<ItemStack>>> ACTIVE =
        ThreadLocal.withInitial(HashMap::new);

    private CurioSpellbookCastScope() {}

    /**
     * Pushes a copy of {@code spellBook} onto {@code casterId}'s active cast stack. Returns
     * {@code true} if a frame was pushed and the caller must balance it with {@link #pop(UUID)}.
     */
    public static boolean push(UUID casterId, ItemStack spellBook) {
        if (casterId == null || spellBook == null || spellBook.isEmpty()) {
            return false;
        }
        Map<UUID, Deque<ItemStack>> map = ACTIVE.get();
        map.computeIfAbsent(casterId, ignored -> new ArrayDeque<>()).push(spellBook.copy());
        return true;
    }

    /** Pops the current cast frame for {@code casterId} and releases empty thread-local maps. */
    public static void pop(UUID casterId) {
        if (casterId == null) {
            return;
        }
        Map<UUID, Deque<ItemStack>> map = ACTIVE.get();
        Deque<ItemStack> stack = map.get(casterId);
        if (stack != null) {
            if (!stack.isEmpty()) {
                stack.pop();
            }
            if (stack.isEmpty()) {
                map.remove(casterId);
            }
        }
        if (map.isEmpty()) {
            ACTIVE.remove();
        }
    }

    /**
     * Returns the worn Curios spellbook active for {@code casterId} on this thread, or
     * {@link ItemStack#EMPTY} if no Curios cast is currently unwinding.
     */
    public static ItemStack activeBook(UUID casterId) {
        if (casterId == null) {
            return ItemStack.EMPTY;
        }
        Map<UUID, Deque<ItemStack>> map = ACTIVE.get();
        Deque<ItemStack> stack = map.get(casterId);
        if (stack == null || stack.isEmpty()) {
            if (map.isEmpty()) {
                ACTIVE.remove();
            }
            return ItemStack.EMPTY;
        }
        return stack.peek();
    }
}
