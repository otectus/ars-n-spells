package com.otectus.arsnspells.compat;

import com.otectus.arsnspells.util.SchoolKeys;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.SchoolType;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Guarded adapter for Iron's Spellbooks school queries (ANS-30).
 *
 * <p>Prefers Iron's supported public {@link SchoolType} APIs ({@link SchoolType#getPowerFor},
 * {@link SchoolType#getResistanceFor}, {@link SchoolType#getDisplayName}) whenever entity-level
 * reads or school registration checks suffice. For attribute-holder lookups ({@link #power},
 * {@link #resistance}), isolates and type-checks the {@code powerAttribute} and
 * {@code resistanceAttribute} {@link Holder} fields independently, diagnoses any schema drift
 * once per field, and disables only the unavailable optional field without affecting the sibling
 * field or public API queries.
 */
public final class IronsSchoolAttributes {
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(IronsSchoolAttributes.class);

    static final class FieldSlot {
        final String name;
        @Nullable final Field field;
        final AtomicBoolean disabled = new AtomicBoolean(false);
        final AtomicBoolean warned = new AtomicBoolean(false);

        FieldSlot(String name, @Nullable Field field) {
            this.name = name;
            this.field = field;
            if (field == null) {
                this.disabled.set(true);
            }
        }

        void markDriftOnce(String reason) {
            disabled.set(true);
            if (warned.compareAndSet(false, true)) {
                LOGGER.warn("[ANS] Iron's SchoolType.{} binding drifted ({}); disabling only this optional school attribute lookup",
                    name, reason);
            }
        }
    }

    private static final class NativeSlots {
        static final FieldSlot POWER = createSlot(SchoolType.class, "powerAttribute");
        static final FieldSlot RESISTANCE = createSlot(SchoolType.class, "resistanceAttribute");
    }

    private IronsSchoolAttributes() {}

    static FieldSlot createSlot(Class<?> schoolClass, String name) {
        try {
            Field field = schoolClass.getDeclaredField(name);
            if (!Holder.class.isAssignableFrom(field.getType())) {
                FieldSlot slot = new FieldSlot(name, null);
                slot.markDriftOnce("expected Holder field type but found " + field.getType().getName());
                return slot;
            }
            field.setAccessible(true);
            return new FieldSlot(name, field);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            FieldSlot slot = new FieldSlot(name, null);
            slot.markDriftOnce(unavailable.getClass().getSimpleName() + ": " + unavailable.getMessage());
            return slot;
        }
    }

    @Nullable
    static Holder<Attribute> readHolderAttribute(Object schoolInstance, FieldSlot slot) {
        if (schoolInstance == null || slot == null || slot.disabled.get() || slot.field == null) {
            return null;
        }
        try {
            Object value = slot.field.get(schoolInstance);
            if (value == null) {
                return null;
            }
            if (!(value instanceof Holder<?> holder)) {
                slot.markDriftOnce("runtime value is " + value.getClass().getName() + ", expected Holder");
                return null;
            }
            Object unwrapped = holder.value();
            if (!(unwrapped instanceof Attribute)) {
                slot.markDriftOnce("Holder value is " + (unwrapped == null ? "null" : unwrapped.getClass().getName())
                    + ", expected Attribute");
                return null;
            }
            @SuppressWarnings("unchecked")
            Holder<Attribute> result = (Holder<Attribute>) holder;
            return result;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            slot.markDriftOnce(failure.getClass().getSimpleName() + ": " + failure.getMessage());
            return null;
        }
    }

    @Nullable
    private static SchoolType lookupRegisteredSchool(String key) {
        String normalized = SchoolKeys.normalize(key);
        if (!SchoolKeys.isNamespaced(normalized)) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(normalized);
        if (id == null) {
            return null;
        }
        try {
            // getSchool has an upstream fallback; query the registry directly so unknown IDs
            // cannot acquire another school's attribute or power value.
            var registry = SchoolRegistry.REGISTRY;
            if (registry == null || !registry.containsKey(id)) {
                return null;
            }
            return registry.get(id);
        } catch (LinkageError | RuntimeException unavailable) {
            return null;
        }
    }

    /** True when {@code key} resolves to an explicitly registered Iron's school (public API, no reflection). */
    public static boolean hasRegisteredSchool(String key) {
        return lookupRegisteredSchool(key) != null;
    }

    /**
     * Read {@code entity}'s elemental power for {@code key} via Iron's public
     * {@link SchoolType#getPowerFor(LivingEntity)} API when {@code key} is registered.
     */
    public static OptionalDouble powerFor(String key, @Nullable LivingEntity entity) {
        if (entity == null) {
            return OptionalDouble.empty();
        }
        SchoolType school = lookupRegisteredSchool(key);
        if (school == null) {
            return OptionalDouble.empty();
        }
        try {
            return OptionalDouble.of(school.getPowerFor(entity));
        } catch (LinkageError | RuntimeException unavailable) {
            return OptionalDouble.empty();
        }
    }

    /**
     * Read {@code entity}'s elemental resistance for {@code key} via Iron's public
     * {@link SchoolType#getResistanceFor(LivingEntity)} API when {@code key} is registered.
     */
    public static OptionalDouble resistanceFor(String key, @Nullable LivingEntity entity) {
        if (entity == null) {
            return OptionalDouble.empty();
        }
        SchoolType school = lookupRegisteredSchool(key);
        if (school == null) {
            return OptionalDouble.empty();
        }
        try {
            return OptionalDouble.of(school.getResistanceFor(entity));
        } catch (LinkageError | RuntimeException unavailable) {
            return OptionalDouble.empty();
        }
    }

    /**
     * Iron's own display name for a registered school, without its colour, or null when no
     * school with this id is registered. Used only for labels; never for identity.
     */
    @Nullable
    public static net.minecraft.network.chat.MutableComponent displayName(String key) {
        SchoolType school = lookupRegisteredSchool(key);
        if (school == null || school.getDisplayName() == null) {
            return null;
        }
        return school.getDisplayName().copy().setStyle(net.minecraft.network.chat.Style.EMPTY);
    }

    @Nullable
    public static Holder<Attribute> power(String key) {
        SchoolType school = lookupRegisteredSchool(key);
        return school == null ? null : readHolderAttribute(school, NativeSlots.POWER);
    }

    @Nullable
    public static Holder<Attribute> resistance(String key) {
        SchoolType school = lookupRegisteredSchool(key);
        return school == null ? null : readHolderAttribute(school, NativeSlots.RESISTANCE);
    }
}
