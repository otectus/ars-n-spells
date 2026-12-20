package com.otectus.arsnspells.bridge;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-26 regression tests: nested Ars regen tick scopes save/restore the previous UUID,
 * null-player invocations leave the enclosing scope untouched, and inner exceptions still
 * restore outer state and leave the ThreadLocal empty on outermost return.
 */
class ArsRegenTickScopeTest {

    @Test
    void nestedSamePlayerRestoresOuterAndClearsAtEnd() {
        UUID a = UUID.randomUUID();
        assertNull(ArsRegenTickScope.currentForTesting());
        ArsRegenTickScope.run(a, () -> {
            assertTrue(ArsRegenTickScope.isInRegenTickFor(a));
            ArsRegenTickScope.run(a, () -> assertTrue(ArsRegenTickScope.isInRegenTickFor(a)));
            assertTrue(ArsRegenTickScope.isInRegenTickFor(a), "Inner exit must keep outer A scope");
        });
        assertNull(ArsRegenTickScope.currentForTesting());
    }

    @Test
    void nestedDifferentPlayersRestoresOuterPlayer() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ArsRegenTickScope.run(a, () -> {
            assertTrue(ArsRegenTickScope.isInRegenTickFor(a));
            ArsRegenTickScope.run(b, () -> {
                assertTrue(ArsRegenTickScope.isInRegenTickFor(b));
                assertFalse(ArsRegenTickScope.isInRegenTickFor(a));
            });
            assertTrue(ArsRegenTickScope.isInRegenTickFor(a), "Outer player A must be restored after B finishes");
            assertFalse(ArsRegenTickScope.isInRegenTickFor(b));
        });
        assertNull(ArsRegenTickScope.currentForTesting());
    }

    @Test
    void nullPlayerDoesNotClearEnclosingScope() {
        UUID a = UUID.randomUUID();
        AtomicBoolean ran = new AtomicBoolean(false);
        ArsRegenTickScope.run(a, () -> {
            ArsRegenTickScope.run(null, () -> {
                ran.set(true);
                assertTrue(ArsRegenTickScope.isInRegenTickFor(a));
            });
            assertTrue(ArsRegenTickScope.isInRegenTickFor(a), "Null-player call must not clear enclosing scope");
        });
        assertTrue(ran.get());
        assertNull(ArsRegenTickScope.currentForTesting());
    }

    @Test
    void innerExceptionRestoresOuterAndLeavesThreadLocalClean() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ArsRegenTickScope.run(a, () -> {
            assertThrows(IllegalStateException.class, () -> ArsRegenTickScope.run(b, () -> {
                assertEquals(b, ArsRegenTickScope.currentForTesting());
                throw new IllegalStateException("boom");
            }));
            assertEquals(a, ArsRegenTickScope.currentForTesting(), "Outer A must survive inner exception");
        });
        assertNull(ArsRegenTickScope.currentForTesting());
    }
}
