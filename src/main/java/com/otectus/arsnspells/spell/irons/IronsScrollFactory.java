package com.otectus.arsnspells.spell.irons;

import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Creates and inspects the <em>native</em> Iron's spell container on ANS-created scroll
 * carriers and spellbooks.
 *
 * <p>Inspects the registered {@code ComponentRegistry.SPELL_CONTAINER} component directly
 * before calling any defaulting getter, and distinguishes four states:
 * <ul>
 *   <li>{@link ContainerState#ABSENT} — the spell container component is absent.</li>
 *   <li>{@link ContainerState#READABLE} — the component is present and readable.</li>
 *   <li>{@link ContainerState#PRESENT_INVALID} — the component is present but null or fails
 *       slot/active-spell inspection. Never overwritten with a blank container.</li>
 *   <li>{@link ContainerState#PROVIDER_FAILURE} — component lookup or provider threw an
 *       unexpected failure. Never overwritten with a blank container.</li>
 * </ul>
 *
 * <p>Uses {@code ComponentRegistry.SPELL_CONTAINER} directly for removal so Iron's
 * 1.21.1-3.15.0 (which predates {@code ISpellContainer.remove}) stays supported.
 *
 * <p><b>Iron's-isolated.</b> All Iron's API imports are confined here; callers gate on
 * {@code IronsCompat.isLoaded()} first.
 */
public final class IronsScrollFactory {

    /** Strict read-only classification of an Iron's native spell container on an ItemStack. */
    public enum ContainerState {
        ABSENT,
        READABLE,
        PRESENT_INVALID,
        PROVIDER_FAILURE;

        public boolean isUnreadable() {
            return this == PRESENT_INVALID || this == PROVIDER_FAILURE;
        }
    }

    /** Hook allowing regression fixtures to simulate provider read failures safely. */
    @FunctionalInterface
    public interface ContainerReader {
        @Nullable ISpellContainer read(ItemStack stack);
    }

    private static volatile @Nullable ContainerReader readerOverride;

    private IronsScrollFactory() {}

    /** Test-only seam to inject a provider read exception; always reset to {@code null} in {@code finally}. */
    public static void setContainerReaderForTesting(@Nullable ContainerReader reader) {
        readerOverride = reader;
    }

    /**
     * Read-only inspection of {@code stack}'s native Iron's spell container component.
     * Inspects {@code ComponentRegistry.SPELL_CONTAINER} directly without invoking defaulting
     * getters. Never mutates {@code stack}.
     */
    public static ContainerState inspectContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ContainerState.ABSENT;
        }
        ContainerReader override = readerOverride;
        boolean hasComponent;
        try {
            hasComponent = stack.has(ComponentRegistry.SPELL_CONTAINER);
        } catch (Throwable failure) {
            return ContainerState.PROVIDER_FAILURE;
        }
        if (!hasComponent) {
            if (override != null) {
                try {
                    ISpellContainer custom = override.read(stack);
                    if (custom != null) {
                        custom.getMaxSpellCount();
                        custom.getActiveSpells();
                        return ContainerState.READABLE;
                    }
                } catch (Throwable failure) {
                    return ContainerState.PROVIDER_FAILURE;
                }
            }
            return ContainerState.ABSENT;
        }
        try {
            ISpellContainer container = override != null
                ? override.read(stack)
                : stack.get(ComponentRegistry.SPELL_CONTAINER);
            if (container == null) {
                return ContainerState.PRESENT_INVALID;
            }
            int max = container.getMaxSpellCount();
            if (max < 0) {
                return ContainerState.PRESENT_INVALID;
            }
            container.getActiveSpells();
            for (int i = 0; i < max; i++) {
                container.getSpellAtIndex(i);
            }
            return ContainerState.READABLE;
        } catch (LinkageError linkage) {
            return ContainerState.PROVIDER_FAILURE;
        } catch (RuntimeException failure) {
            return override != null ? ContainerState.PROVIDER_FAILURE : ContainerState.PRESENT_INVALID;
        } catch (Throwable failure) {
            return ContainerState.PROVIDER_FAILURE;
        }
    }

    public static boolean isNativeContainerEmpty(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ContainerState state = inspectContainer(stack);
        if (state == ContainerState.ABSENT) return true;
        if (state != ContainerState.READABLE) return false;
        try {
            ContainerReader override = readerOverride;
            ISpellContainer container = override != null
                ? override.read(stack)
                : stack.get(ComponentRegistry.SPELL_CONTAINER);
            return container != null && container.isEmpty();
        } catch (Throwable malformed) {
            return false;
        }
    }

    public static boolean clearNativeContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        // Uses ComponentRegistry.SPELL_CONTAINER directly for Iron's 3.15.0 compatibility
        // (ISpellContainer.remove was added in 3.15.1).
        stack.remove(ComponentRegistry.SPELL_CONTAINER);
        return initializeCarrierContainer(stack);
    }

    /**
     * Give {@code scroll} a valid empty native spell container ONLY when its container is
     * genuinely absent (or return true immediately if already readable).
     *
     * <p>Present-but-invalid containers and provider read failures are NEVER overwritten with a
     * blank container.
     */
    public static boolean initializeCarrierContainer(ItemStack scroll) {
        if (scroll == null || scroll.isEmpty()) {
            return false;
        }
        ContainerState state = inspectContainer(scroll);
        if (state == ContainerState.READABLE) {
            return true;
        }
        if (state != ContainerState.ABSENT) {
            return false;
        }
        try {
            ISpellContainer.set(scroll, ISpellContainer.create(1, false, false));
        } catch (Throwable failure) {
            return false;
        }
        // Re-read and verify rather than assume.
        return inspectContainer(scroll) == ContainerState.READABLE;
    }

    public static boolean hasNativeContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        try {
            return stack.has(ComponentRegistry.SPELL_CONTAINER);
        } catch (Throwable failure) {
            return false;
        }
    }

    public static boolean hasReadableContainer(ItemStack stack) {
        return inspectContainer(stack) == ContainerState.READABLE;
    }

    public static boolean hasUnreadableContainer(ItemStack stack) {
        return inspectContainer(stack).isUnreadable();
    }

    /**
     * True when {@code stack} is an Iron's spell book, by Iron's own published interface.
     */
    public static boolean isSpellBookItem(ItemStack stack) {
        return stack != null && !stack.isEmpty()
            && stack.getItem() instanceof io.redspace.ironsspellbooks.api.item.ISpellbook;
    }
}
