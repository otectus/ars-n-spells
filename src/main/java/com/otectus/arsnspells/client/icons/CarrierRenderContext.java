package com.otectus.arsnspells.client.icons;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;

/**
 * Lexically scoped render carrier context for tooltips, the spell wheel, and the spell bar (ANS-08).
 *
 * <p>Captures the exact {@code ItemStack} and/or explicit selection slot being drawn so a proxy
 * spell resolves only against the option being rendered, never falling back to a different book
 * when two books reuse the same book-local proxy pool id. Every push MUST be paired with
 * {@link #pop()} in a {@code finally} block.
 */
public final class CarrierRenderContext {
    public record Scope(@Nullable String slot, @Nullable ItemStack stack) {}

    private static final ThreadLocal<ArrayDeque<Scope>> SCOPES = ThreadLocal.withInitial(ArrayDeque::new);

    private CarrierRenderContext() {}

    public static void push(@Nullable ItemStack stack) {
        SCOPES.get().push(new Scope(null, stack));
    }

    public static void pushSlot(@Nullable String slot, @Nullable ItemStack stack) {
        SCOPES.get().push(new Scope(slot, stack));
    }

    public static void pop() {
        ArrayDeque<Scope> deque = SCOPES.get();
        if (!deque.isEmpty()) {
            deque.pop();
        }
        if (deque.isEmpty()) {
            SCOPES.remove();
        }
    }

    public static void clearAll() {
        SCOPES.remove();
    }

    @Nullable
    public static Scope currentScope() {
        ArrayDeque<Scope> deque = SCOPES.get();
        return deque.isEmpty() ? null : deque.peek();
    }

    @Nullable
    public static ItemStack current() {
        Scope scope = currentScope();
        return scope == null ? null : scope.stack();
    }
}
