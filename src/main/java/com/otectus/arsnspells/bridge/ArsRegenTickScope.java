package com.otectus.arsnspells.bridge;

import java.util.UUID;

/** Server-thread scope identifying native Ars regeneration; ordinary mutations remain usable. */
public final class ArsRegenTickScope {

    private static final ThreadLocal<UUID> IN_REGEN_TICK = new ThreadLocal<>();

    private ArsRegenTickScope() {
    }

    /**
     * Run {@code action} with {@code player} marked as the active native Ars regen tick,
     * saving and restoring any enclosing scope (ANS-26). A {@code null} player executes
     * {@code action} without altering an enclosing scope, and the outermost exit removes the
     * ThreadLocal entry cleanly.
     */
    public static void run(UUID player, Runnable action) {
        if (action == null) {
            return;
        }
        if (player == null) {
            action.run();
            return;
        }
        UUID previous = IN_REGEN_TICK.get();
        IN_REGEN_TICK.set(player);
        try {
            action.run();
        } finally {
            if (previous == null) {
                IN_REGEN_TICK.remove();
            } else {
                IN_REGEN_TICK.set(previous);
            }
        }
    }

    /** Called at the head of Ars's regen tick for {@code player}. */
    public static void enter(UUID player) {
        IN_REGEN_TICK.set(player);
    }

    /** Called at every return of Ars's regen tick. */
    public static void exit() {
        IN_REGEN_TICK.remove();
    }

    /** Package-private probe for reentrancy tests (ANS-26). */
    static UUID currentForTesting() {
        return IN_REGEN_TICK.get();
    }

    /** Whether the mutation currently being processed came from Ars's regen tick for this player. */
    public static boolean isInRegenTickFor(UUID player) {
        UUID inTick = IN_REGEN_TICK.get();
        return inTick != null && inTick.equals(player);
    }
}
