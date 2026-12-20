package com.otectus.arsnspells.compat.curios;

import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.events.EquipmentHandler;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-20 regression tests for Curios adapter isolation, per-class/interface reflective bindings
 * across distinct concrete handler classes in one JVM, Optional unwrapping, and distinguishing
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
        var alpha = new HandlerAlpha(Map.of("ars_spellbook", new EntryAlpha(new StacksAlpha(2))));
        var beta = new HandlerBeta(Map.of("ring", new EntryBeta(new StacksBeta(3))));

        CuriosAccess.SlotMapResult r1 = CuriosAccess.readReflectiveInventory(Optional.of(alpha));
        assertEquals(CuriosAccess.LookupStatus.OK, r1.status());
        assertEquals(2, r1.slots().get("ars_spellbook").size());

        CuriosAccess.SlotMapResult r2 = CuriosAccess.readReflectiveInventory(Optional.of(beta));
        assertEquals(CuriosAccess.LookupStatus.OK, r2.status());
        assertEquals(3, r2.slots().get("ring").size());

        // Re-reading alpha after beta proves caches are isolated per implementation class.
        CuriosAccess.SlotMapResult r3 = CuriosAccess.readReflectiveInventory(alpha);
        assertEquals(CuriosAccess.LookupStatus.OK, r3.status());
        assertEquals(2, r3.slots().get("ars_spellbook").size());
        assertFalse(CuriosAccess.hasWarnedFailureForTesting());
    }

    @Test
    void missingProviderEmptyOptionalAndFailingLookupAreDistinguished() {
        assertEquals(CuriosAccess.LookupStatus.PROVIDER_ABSENT,
            CuriosAccess.readReflectiveInventory(null).status());

        CuriosAccess.SlotMapResult emptyOpt = CuriosAccess.readReflectiveInventory(Optional.empty());
        assertEquals(CuriosAccess.LookupStatus.OK, emptyOpt.status());
        assertTrue(emptyOpt.slots().isEmpty());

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
        public ItemStack getStackInSlot(int index) { return ItemStack.EMPTY; }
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
        public ItemStack getStackInSlot(int index) { return ItemStack.EMPTY; }
    }

    public static final class BrokenHandler {
        public Map<String, Object> getCurios() {
            throw new IllegalStateException("broken curios handler");
        }
    }
}
