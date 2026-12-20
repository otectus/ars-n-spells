package com.otectus.arsnspells.compat;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-30 regression tests for isolated school field probing, type checking, one-time drift
 * warnings, and ensuring an unavailable field does not disable its sibling field.
 */
class IronsSchoolAttributesTest {

    static final class ValidSchoolStub {
        final Holder<Attribute> powerAttribute;
        final Holder<Attribute> resistanceAttribute;

        ValidSchoolStub(Holder<Attribute> power, Holder<Attribute> resistance) {
            this.powerAttribute = power;
            this.resistanceAttribute = resistance;
        }
    }

    static final class PartialDriftSchoolStub {
        final String powerAttribute = "not_a_holder";
        final Holder<Attribute> resistanceAttribute;

        PartialDriftSchoolStub(Holder<Attribute> resistance) {
            this.resistanceAttribute = resistance;
        }
    }

    static final class RuntimeWrongHolderValueStub {
        @SuppressWarnings("rawtypes")
        final Holder powerAttribute = Holder.direct("not_an_attribute");
    }

    @Test
    void validFieldsResolveIndependently() {
        Holder<Attribute> power = Holder.direct(new RangedAttribute("test.power", 1.0, 0.0, 10.0));
        Holder<Attribute> resistance = Holder.direct(new RangedAttribute("test.resistance", 1.0, 0.0, 10.0));
        ValidSchoolStub school = new ValidSchoolStub(power, resistance);

        var powerSlot = IronsSchoolAttributes.createSlot(ValidSchoolStub.class, "powerAttribute");
        var resistSlot = IronsSchoolAttributes.createSlot(ValidSchoolStub.class, "resistanceAttribute");

        assertFalse(powerSlot.disabled.get());
        assertFalse(resistSlot.disabled.get());
        assertSame(power, IronsSchoolAttributes.readHolderAttribute(school, powerSlot));
        assertSame(resistance, IronsSchoolAttributes.readHolderAttribute(school, resistSlot));
    }

    @Test
    void driftedPowerFieldDisablesOnlyPowerAndPreservesResistance() {
        Holder<Attribute> resistance = Holder.direct(new RangedAttribute("test.resistance", 1.0, 0.0, 10.0));
        PartialDriftSchoolStub school = new PartialDriftSchoolStub(resistance);

        var powerSlot = IronsSchoolAttributes.createSlot(PartialDriftSchoolStub.class, "powerAttribute");
        var resistSlot = IronsSchoolAttributes.createSlot(PartialDriftSchoolStub.class, "resistanceAttribute");

        assertTrue(powerSlot.disabled.get(), "Wrong field type must disable only powerAttribute");
        assertTrue(powerSlot.warned.get(), "Drift must be diagnosed once");
        assertNull(IronsSchoolAttributes.readHolderAttribute(school, powerSlot));

        assertFalse(resistSlot.disabled.get(), "Sibling resistanceAttribute must remain usable");
        assertSame(resistance, IronsSchoolAttributes.readHolderAttribute(school, resistSlot));
    }

    @Test
    void runtimeHolderTypeMismatchDiagnosesOnceAndDisablesSlot() {
        var slot = IronsSchoolAttributes.createSlot(RuntimeWrongHolderValueStub.class, "powerAttribute");
        assertFalse(slot.disabled.get());

        assertNull(IronsSchoolAttributes.readHolderAttribute(new RuntimeWrongHolderValueStub(), slot));
        assertTrue(slot.disabled.get());
        assertTrue(slot.warned.get());
    }

    @Test
    void malformedOrUnnamespacedKeysFailSoftWithoutThrowing() {
        assertNull(IronsSchoolAttributes.power("not valid :: key!"));
        assertNull(IronsSchoolAttributes.resistance("not valid :: key!"));
        assertFalse(IronsSchoolAttributes.hasRegisteredSchool("not valid :: key!"));
        assertTrue(IronsSchoolAttributes.powerFor("not valid :: key!", null).isEmpty());
    }
}
