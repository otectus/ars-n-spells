package com.otectus.arsnspells.spell.irons;

import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Creates and inspects the <em>native</em> Iron's spell container on ANS-created scroll
 * carriers and spellbooks.
 *
 * <p>Distinguishes four native container states so read-only inspection and legacy repair
 * never confuse a genuinely absent container with a present-but-corrupt container or a
 * provider read failure:
 * <ul>
 *   <li>{@link ContainerState#ABSENT} — neither the modern nor legacy Iron's container key
 *       is present on the stack.</li>
 *   <li>{@link ContainerState#READABLE} — a native container is present and decodes cleanly.</li>
 *   <li>{@link ContainerState#PRESENT_INVALID} — a native container key is present, but its
 *       NBT shape is malformed or fails codec decoding. Never overwritten with a blank container.</li>
 *   <li>{@link ContainerState#PROVIDER_FAILURE} — Iron's container provider threw an unexpected
 *       failure (linkage/runtime provider error). Never overwritten with a blank container.</li>
 * </ul>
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
     * Read-only inspection of {@code stack}'s native Iron's spell container, inspecting both the
     * modern ({@code irons_spellbooks:spell_container}) and legacy ({@code ISB_Spells}) NBT keys
     * before invoking Iron's codec getter. Never mutates {@code stack}.
     */
    public static ContainerState inspectContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ContainerState.ABSENT;
        }
        ContainerReader override = readerOverride;
        CompoundTag tag = stack.getTag();
        boolean hasModern = tag != null && tag.contains(ISpellContainer.NBT);
        boolean hasLegacy = tag != null && tag.contains(ISpellContainer.LEGACY_NBT);
        if (!hasModern && !hasLegacy) {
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
            boolean present;
            try {
                present = ISpellContainer.isSpellContainer(stack);
            } catch (Throwable failure) {
                return ContainerState.PROVIDER_FAILURE;
            }
            if (!present) {
                return ContainerState.ABSENT;
            }
        }
        if (tag != null) {
            if (hasModern && !isValidRawContainerShape(tag, ISpellContainer.NBT)) {
                return ContainerState.PRESENT_INVALID;
            }
            if (hasLegacy && !isValidRawContainerShape(tag, ISpellContainer.LEGACY_NBT)) {
                return ContainerState.PRESENT_INVALID;
            }
        }
        try {
            ISpellContainer container = override != null ? override.read(stack) : ISpellContainer.get(stack);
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

    private static boolean isValidRawContainerShape(CompoundTag root, String key) {
        if (!root.contains(key, Tag.TAG_COMPOUND)) {
            return false;
        }
        CompoundTag containerTag = root.getCompound(key);
        if (containerTag.contains("data")) {
            Tag data = containerTag.get("data");
            if (!(data instanceof ListTag list)) {
                return false;
            }
            if (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND) {
                return false;
            }
        }
        if (containerTag.contains("maxSpells") && !containerTag.contains("maxSpells", Tag.TAG_ANY_NUMERIC)) {
            return false;
        }
        return true;
    }

    /**
     * Give {@code scroll} a valid empty native spell container ONLY when its container is
     * genuinely absent (or return true immediately if already readable).
     *
     * <p>Present-but-invalid containers and provider read failures are NEVER overwritten with a
     * blank container: doing so destroys corrupt or foreign data silently.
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

    /**
     * True when {@code stack} carries container NBT under a key Iron's recognises.
     */
    public static boolean hasNativeContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        if (tag != null && (tag.contains(ISpellContainer.NBT) || tag.contains(ISpellContainer.LEGACY_NBT))) {
            return true;
        }
        try {
            return ISpellContainer.isSpellContainer(stack);
        } catch (Throwable failure) {
            return false;
        }
    }

    /**
     * True when the native container is present and decodes cleanly without provider failure.
     */
    public static boolean hasReadableContainer(ItemStack stack) {
        return inspectContainer(stack) == ContainerState.READABLE;
    }

    /**
     * True when a native container key is present but unreadable, or when the container provider
     * failed while inspecting {@code stack}.
     */
    public static boolean hasUnreadableContainer(ItemStack stack) {
        return inspectContainer(stack).isUnreadable();
    }

    /**
     * True when {@code stack}'s <em>own</em> Iron's container reports itself empty (or genuinely absent).
     * Present-but-invalid containers and provider failures return {@code false}.
     */
    public static boolean isNativeContainerEmpty(ItemStack stack) {
        ContainerState state = inspectContainer(stack);
        if (state == ContainerState.ABSENT) {
            return true;
        }
        if (state != ContainerState.READABLE) {
            return false;
        }
        try {
            ContainerReader override = readerOverride;
            ISpellContainer container = override != null ? override.read(stack) : ISpellContainer.get(stack);
            return container != null && container.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Strip {@code stack}'s native container back to the empty single-slot shape, for the
     * explicit filled-scroll conversion route. Callers pass a copy: this destroys the spell
     * that was in there, so it may only ever run on a stack the player has chosen to convert.
     */
    public static boolean clearNativeContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ISpellContainer.remove(stack);
        stack.removeTagKey(ISpellContainer.LEGACY_NBT);
        return initializeCarrierContainer(stack);
    }

    /**
     * True when {@code stack} is an Iron's spell book, by Iron's own published interface.
     */
    public static boolean isSpellBookItem(ItemStack stack) {
        return stack != null && !stack.isEmpty()
            && stack.getItem() instanceof io.redspace.ironsspellbooks.api.item.ISpellbook;
    }
}
