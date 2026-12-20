package com.otectus.arsnspells.compat.curios;

import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.events.EquipmentHandler;
import net.minecraftforge.common.util.LazyOptional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-20 regression tests for Curios adapter isolation, per-class/interface reflective bindings
 * across distinct concrete handler classes in one JVM, LazyOptional unwrapping, and distinguishing
 * provider absence / lookup failure from empty inventories.
 */
class CuriosAccessAdapterTest {

    @AfterEach
    void cleanup() {
        CuriosAccess.setSlotProviderForTesting(null);
        CuriosAccess.clearBindingCachesForTesting();
    }

    @Test
    void twoDistinctConcreteHandlerAndStackClassesCoexistInOneJvm() {
        var alpha = new HandlerAlpha(Map.of("spell_book", new EntryAlpha(new StacksAlpha(2))));
        var beta = new HandlerBeta(Map.of("ring", new EntryBeta(new StacksBeta(3))));

        var r1 = CuriosAccess.readReflectiveSlots(LazyOptional.of(() -> alpha), String::valueOf);
        assertEquals(CuriosAccess.LookupStatus.OK, r1.status());
        assertEquals(2, r1.slots().get("spell_book").size());
        assertEquals("alpha:0", r1.slots().get("spell_book").get(0));

        var r2 = CuriosAccess.readReflectiveSlots(Optional.of(beta), String::valueOf);
        assertEquals(CuriosAccess.LookupStatus.OK, r2.status());
        assertEquals(3, r2.slots().get("ring").size());
        assertEquals("beta:0", r2.slots().get("ring").get(0));

        // Re-reading alpha after beta proves caches are isolated per implementation class.
        var r3 = CuriosAccess.readReflectiveSlots(alpha, String::valueOf);
        assertEquals(CuriosAccess.LookupStatus.OK, r3.status());
        assertEquals(2, r3.slots().get("spell_book").size());
        assertEquals("alpha:1", r3.slots().get("spell_book").get(1));
        assertFalse(CuriosAccess.hasWarnedFailureForTesting());
    }

    @Test
    void missingProviderEmptyOptionalAndFailingLookupAreDistinguished() {
        assertEquals(CuriosAccess.LookupStatus.PROVIDER_ABSENT,
            CuriosAccess.readReflectiveInventory(null).status());

        CuriosAccess.SlotMapResult emptyLazy = CuriosAccess.readReflectiveInventory(LazyOptional.empty());
        assertEquals(CuriosAccess.LookupStatus.OK, emptyLazy.status());
        assertTrue(emptyLazy.slots().isEmpty());

        CuriosAccess.SlotMapResult broken = CuriosAccess.readReflectiveInventory(new BrokenHandler());
        assertEquals(CuriosAccess.LookupStatus.LOOKUP_FAILED, broken.status());
        assertTrue(CuriosAccess.hasWarnedFailureForTesting());

        CuriosAccess.setSlotProviderForTesting(player -> CuriosAccess.SlotMapResult.absent());
        assertEquals(CuriosAccess.LookupStatus.PROVIDER_ABSENT,
            CuriosAccess.inspectSlots(null).status());

        CuriosAccess.setSlotProviderForTesting(player -> {
            throw new IllegalStateException("simulated provider boom");
        });
        assertEquals(CuriosAccess.LookupStatus.LOOKUP_FAILED,
            CuriosAccess.inspectSlots(null).status());
        assertTrue(CuriosAccess.hasWarnedFailureForTesting());
    }

    @Test
    void commonEquipmentClassesExposeNoCuriosTypesInSignatures() {
        assertNoCuriosInSignatures(EquipmentHandler.class);
        assertNoCuriosInSignatures(EquipmentIntegration.class);
        assertNoCuriosInSignatures(CuriosAccess.class);
    }

    private static void assertNoCuriosInSignatures(Class<?> clazz) {
        for (Method m : clazz.getDeclaredMethods()) {
            assertFalse(m.getReturnType().getName().startsWith("top.theillusivec4.curios."),
                clazz.getSimpleName() + "." + m.getName() + " returns native Curios type");
            for (Class<?> param : m.getParameterTypes()) {
                assertFalse(param.getName().startsWith("top.theillusivec4.curios."),
                    clazz.getSimpleName() + "." + m.getName() + " takes native Curios type " + param.getName());
            }
        }
    }

    public static final class HandlerAlpha {
        private final Map<String, EntryAlpha> map;
        HandlerAlpha(Map<String, EntryAlpha> map) { this.map = map; }
        public Map<String, EntryAlpha> getCurios() { return map; }
    }

    public static final class EntryAlpha {
        private final StacksAlpha stacks;
        EntryAlpha(StacksAlpha stacks) { this.stacks = stacks; }
        public StacksAlpha getStacks() { return stacks; }
    }

    public static final class StacksAlpha {
        private final int count;
        StacksAlpha(int count) { this.count = count; }
        public int getSlots() { return count; }
        public Object getStackInSlot(int index) { return "alpha:" + index; }
    }

    public static final class HandlerBeta {
        private final Map<String, EntryBeta> map;
        HandlerBeta(Map<String, EntryBeta> map) { this.map = map; }
        public Map<String, EntryBeta> getCurios() { return map; }
    }

    public static final class EntryBeta {
        private final StacksBeta stacks;
        EntryBeta(StacksBeta stacks) { this.stacks = stacks; }
        public StacksBeta getStacks() { return stacks; }
    }

    public static final class StacksBeta {
        private final int count;
        StacksBeta(int count) { this.count = count; }
        public int getSlots() { return count; }
        public Object getStackInSlot(int index) { return "beta:" + index; }
    }

    public static final class BrokenHandler {
        public Map<String, Object> getCurios() {
            throw new IllegalStateException("broken curios handler");
        }
    }
}
