package com.otectus.arsnspells.spell.irons;

import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.spell.IronsSpellbookBinder;
import com.otectus.arsnspells.spell.ScrollKind;
import com.otectus.arsnspells.util.AdvancementUtil;
import io.redspace.ironsspellbooks.api.events.InscribeSpellEvent;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.gui.inscription_table.InscriptionTableMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * The Inscription Table half of the bind workflow (ANS-05 / ANS-06).
 *
 * <p>Protects the transaction across external {@link InscribeSpellEvent} listeners:
 * snapshots menu identity, validity, both slot identities, original stack references, and
 * deep copies (including count and full DataComponents); enforces a per-menu reentrancy guard
 * cleared in {@code finally}; aborts and resyncs without overriding listener state if anything
 * changed or the screen closed; stages the bind on a defensive copy; requires exactly one
 * matching scroll removal and an unchanged destination before committing; rolls back only
 * ANS-owned changes on commit failure; and publishes notifications/advancements only after
 * commit succeeds.
 */
public final class IronsTableBindHandler {

    private static final Set<InscriptionTableMenu> ACTIVE_MENUS =
        Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    private IronsTableBindHandler() {}

    /** What {@link #handle} did, in a shape both the mixin and a GameTest can assert on. */
    public enum Status {
        /** Not an ANS concern; Iron's own inscription logic must run unchanged. */
        PASS_THROUGH,
        /** ANS handled the click and refused it. Nothing was consumed or written. */
        REJECTED,
        /** Another mod cancelled {@link InscribeSpellEvent}, mutated slots, closed the menu, or reentered. */
        CANCELLED,
        /** The spell is now on the book and one scroll has been consumed. */
        BOUND
    }

    /**
     * Result of one table click.
     *
     * @param status what happened
     * @param result the binder's verdict, present for {@link Status#REJECTED} and
     *               {@link Status#BOUND} and null otherwise
     */
    public record Outcome(Status status, @Nullable IronsSpellbookBinder.BindResult result) {
        public boolean wasHandled() {
            return status != Status.PASS_THROUGH;
        }
    }

    private static final Outcome PASS_THROUGH = new Outcome(Status.PASS_THROUGH, null);
    private static final Outcome CANCELLED = new Outcome(Status.CANCELLED, null);

    /**
     * Handle an inscribe click on {@code menu} for {@code player}.
     */
    public static Outcome handle(ServerPlayer player, InscriptionTableMenu menu) {
        if (menu == null) {
            return PASS_THROUGH;
        }
        Slot scrollSlot = menu.getScrollSlot();
        Slot bookSlot = menu.getSpellBookSlot();
        if (scrollSlot == null || bookSlot == null) {
            return PASS_THROUGH;
        }

        // Classify before taking the reentrancy lock so native Iron's scrolls always pass through.
        ItemStack initialScroll = scrollSlot.getItem();
        ScrollKind kind = ScrollKind.classify(initialScroll);
        boolean repairableLegacy = kind == ScrollKind.INVALID && CarrierReconciler.canRepairLegacyCarrier(initialScroll);
        if (kind == ScrollKind.INVALID && !repairableLegacy) {
            notify(player, "message.ars_n_spells.bind.invalid_carrier", ChatFormatting.RED);
            return new Outcome(Status.REJECTED, IronsSpellbookBinder.BindResult.INVALID_CARRIER);
        }
        if (kind != ScrollKind.ANS_CARRIER && !repairableLegacy) {
            return PASS_THROUGH;
        }

        if (!ACTIVE_MENUS.add(menu)) {
            menu.broadcastChanges();
            return CANCELLED;
        }
        try {
            // Re-read inside the reentrancy guard to capture an atomic pre-event snapshot.
            Slot snappedScrollSlot = menu.getScrollSlot();
            Slot snappedBookSlot = menu.getSpellBookSlot();
            if (snappedScrollSlot == null || snappedBookSlot == null) {
                menu.broadcastChanges();
                return CANCELLED;
            }
            boolean wasActiveMenu = player != null && player.containerMenu == menu;
            boolean wasStillValid = player == null || menu.stillValid(player);
            if (!wasStillValid) {
                menu.broadcastChanges();
                return CANCELLED;
            }

            ItemStack origScrollRef = snappedScrollSlot.getItem();
            ItemStack origBookRef = snappedBookSlot.getItem();
            ItemStack scrollSnapshot = origScrollRef.copy();
            ItemStack bookSnapshot = origBookRef.copy();

            // Enforce single-book guard before firing InscribeSpellEvent (ANS-05).
            if (!bookSnapshot.isEmpty() && IronsBookBindingUtil.isIronsSpellBook(bookSnapshot)
                && bookSnapshot.getCount() != 1) {
                notify(player, IronsSpellbookBinder.BindResult.STACKED_BOOK.messageKey(), ChatFormatting.RED);
                return new Outcome(Status.REJECTED, IronsSpellbookBinder.BindResult.STACKED_BOOK);
            }

            // Fire Iron's own event once, passing a defensive single-item scroll copy.
            if (postInscribeEvent(player, scrollSnapshot.copyWithCount(1))) {
                menu.broadcastChanges();
                return CANCELLED;
            }

            // Verify menu validity, open-screen state, slot identities, stack references,
            // counts, and full DataComponents equality after external listeners return (ANS-06).
            if (isMenuOrSlotsMutated(player, menu, wasActiveMenu, snappedScrollSlot, snappedBookSlot,
                    origScrollRef, origBookRef, scrollSnapshot, bookSnapshot)) {
                menu.broadcastChanges();
                return CANCELLED;
            }

            // Stage the bind onto a defensive copy of the book without touching live slots yet.
            ItemStack stagedBook = bookSnapshot.copy();
            IronsSpellbookBinder.BindResult result = IronsSpellbookBinder.bind(
                player, scrollSnapshot.copyWithCount(1), stagedBook, IronsSpellbookBinder.Caller.TABLE);
            if (!result.wasAdded()) {
                notify(player, result.messageKey(), ChatFormatting.RED);
                return new Outcome(Status.REJECTED, result);
            }

            // Re-verify slots immediately prior to commit.
            if (isMenuOrSlotsMutated(player, menu, wasActiveMenu, snappedScrollSlot, snappedBookSlot,
                    origScrollRef, origBookRef, scrollSnapshot, bookSnapshot)) {
                menu.broadcastChanges();
                return CANCELLED;
            }

            // Debit exactly one matching scroll and verify the destination stayed untouched.
            ItemStack removed = snappedScrollSlot.remove(1);
            boolean validRemoval = removed.getCount() == 1 && exactItemPayloadEquals(removed, scrollSnapshot);
            boolean destinationStillCurrent = menu.getSpellBookSlot() == snappedBookSlot
                && snappedBookSlot.getItem() == origBookRef
                && exactStackEquals(snappedBookSlot.getItem(), bookSnapshot)
                && (player == null || menu.stillValid(player))
                && (!wasActiveMenu || player.containerMenu == menu);

            if (!validRemoval || !destinationStillCurrent) {
                rollbackScrollRemoval(snappedScrollSlot, origScrollRef, scrollSnapshot, removed);
                menu.broadcastChanges();
                notify(player, IronsSpellbookBinder.BindResult.FAILED.messageKey(), ChatFormatting.RED);
                return new Outcome(Status.REJECTED, IronsSpellbookBinder.BindResult.FAILED);
            }

            // Commit the staged book components onto the verified destination stack.
            commitComponents(origBookRef, stagedBook);
            snappedBookSlot.setChanged();
            snappedScrollSlot.setChanged();
            menu.broadcastChanges();

            // Publish success message and advancement only after commit succeeds.
            notify(player, IronsSpellbookBinder.BindResult.ADDED.messageKey(), ChatFormatting.GREEN);
            AdvancementUtil.grant(player, "bind_spell");
            return new Outcome(Status.BOUND, result);
        } finally {
            ACTIVE_MENUS.remove(menu);
        }
    }

    private static boolean isMenuOrSlotsMutated(
            @Nullable ServerPlayer player,
            InscriptionTableMenu menu,
            boolean wasActiveMenu,
            Slot expectedScrollSlot,
            Slot expectedBookSlot,
            ItemStack expectedScrollRef,
            ItemStack expectedBookRef,
            ItemStack scrollSnapshot,
            ItemStack bookSnapshot) {
        if (player != null) {
            if (wasActiveMenu && player.containerMenu != menu) {
                return true;
            }
            if (!menu.stillValid(player)) {
                return true;
            }
        }
        Slot curScrollSlot = menu.getScrollSlot();
        Slot curBookSlot = menu.getSpellBookSlot();
        if (curScrollSlot != expectedScrollSlot || curBookSlot != expectedBookSlot) {
            return true;
        }
        ItemStack curScroll = curScrollSlot.getItem();
        ItemStack curBook = curBookSlot.getItem();
        if (curScroll != expectedScrollRef || curBook != expectedBookRef) {
            return true;
        }
        return !exactStackEquals(curScroll, scrollSnapshot) || !exactStackEquals(curBook, bookSnapshot);
    }

    private static void rollbackScrollRemoval(Slot scrollSlot, ItemStack origScrollRef,
                                              ItemStack scrollSnapshot, ItemStack removed) {
        if (removed == null || removed.isEmpty()) {
            return;
        }
        ItemStack current = scrollSlot.getItem();
        if (current.isEmpty()) {
            scrollSlot.set(removed.copy());
            scrollSlot.setChanged();
        } else if (current == origScrollRef && exactItemPayloadEquals(current, removed)
            && current.getCount() + removed.getCount() <= scrollSnapshot.getCount()) {
            current.grow(removed.getCount());
            scrollSlot.setChanged();
        }
    }

    private static void commitComponents(ItemStack target, ItemStack source) {
        if (target.getComponents() instanceof PatchedDataComponentMap targetMap) {
            targetMap.restorePatch(source.getComponentsPatch());
            target.getItem().verifyComponentsAfterLoad(target);
        } else {
            target.applyComponents(source.getComponentsPatch());
        }
    }

    private static boolean exactStackEquals(ItemStack a, ItemStack b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (a.isEmpty() && b.isEmpty()) {
            return true;
        }
        return a.getCount() == b.getCount() && exactItemPayloadEquals(a, b);
    }

    private static boolean exactItemPayloadEquals(ItemStack a, ItemStack b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return false;
        }
        return ItemStack.isSameItemSameComponents(a, b);
    }

    private static boolean postInscribeEvent(ServerPlayer player, ItemStack scroll) {
        SpellData spellData;
        try {
            spellData = ISpellContainer.isSpellContainer(scroll)
                ? ISpellContainer.getOrCreate(scroll).getSpellAtIndex(0)
                : SpellData.EMPTY;
        } catch (Throwable ignored) {
            spellData = SpellData.EMPTY;
        }
        return NeoForge.EVENT_BUS.post(new InscribeSpellEvent(player, spellData)).isCanceled();
    }

    private static void notify(ServerPlayer player, String key, ChatFormatting colour) {
        if (player != null) {
            player.displayClientMessage(
                Component.translatable(key).withStyle(colour), false);
        }
    }
}
