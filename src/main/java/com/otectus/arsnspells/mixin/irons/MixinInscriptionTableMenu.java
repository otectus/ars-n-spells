package com.otectus.arsnspells.mixin.irons;

import com.otectus.arsnspells.spell.irons.ArsCrossProxySpell;
import com.otectus.arsnspells.spell.irons.IronsInscriptionPolicy;
import com.otectus.arsnspells.spell.irons.IronsTableBindHandler;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.gui.inscription_table.InscriptionTableMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Server-side router for the Inscription Table, and the one that matters.
 *
 * <p>Three jobs, all at the head of Iron's own methods so ANS decides before Iron's reads
 * anything:
 * <ol>
 *   <li><b>Crash guard.</b> A malformed scroll hits unguarded {@code ISpellContainer.get(...)}
 *       dereferences on the <b>server thread</b> in both {@code clickMenuButton} and
 *       {@code doInscription} — a crash any player can trigger on a dedicated server, so a
 *       client-side guard alone is not sufficient.</li>
 *   <li><b>Carrier bind.</b> A well-formed ANS carrier has a valid but intentionally empty
 *       container, so Iron's would inscribe {@code SpellRegistry.none()} into the book and
 *       {@code shrink(1)} the scroll. Instead the click is routed to
 *       {@link IronsTableBindHandler}, which binds the Ars payload properly. This is what
 *       makes the table a first-class bind route alongside the ritual and the command.</li>
 *   <li><b>Extraction guard.</b> {@code setupResultSlot} offers the selected book spell for
 *       extraction onto a fresh scroll. Doing that to an ANS proxy entry would hand the
 *       player a scroll holding a proxy with no sidecar payload — a spell that resolves to
 *       nothing — and strand the real entry on the book.</li>
 * </ol>
 *
 * <p>The verdict itself lives in {@link IronsInscriptionPolicy} so this and the client screen
 * mixin cannot disagree.
 *
 * <p><b>Iron's-gated</b> via {@code ArsNSpellsMixinPlugin}. No new mixin class: this is the
 * same target the 3.2.x crash guard already used.
 */
@Mixin(value = InscriptionTableMenu.class, remap = false)
public abstract class MixinInscriptionTableMenu {

    /** Iron's own accessor for the scroll slot; stable from 3.15.0 through 3.16.3. */
    @Shadow
    public abstract Slot getScrollSlot();

    /** Iron's selected wheel index. Only read, never written. */
    @Shadow
    private int selectedSpellIndex;

    /** The player the menu belongs to: a refused extraction is explained to them. */
    @Shadow
    @Final
    private Player player;

    /** The book being edited. Shadowed for the extraction guard's container read. */
    @Shadow
    @Final
    private Slot spellBookSlot;

    /** Backs the result slot; clearing it is how the offered scroll is withdrawn. */
    @Shadow
    @Final
    protected ResultContainer resultContainer;

    /**
     * {@code clickMenuButton} is inherited from vanilla {@code AbstractContainerMenu}, so it
     * needs remapping even though the mixin target itself does not.
     */
    @Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true,
            remap = true, require = 0)
    private void arsnspells$routeMenuButton(Player player, int id,
                                            CallbackInfoReturnable<Boolean> cir) {
        // id >= 0 selects a spell slot and touches no scroll container; only the inscribe
        // action (id < 0) reaches the bind decision.
        if (id >= 0) {
            return;
        }
        IronsInscriptionPolicy.Verdict verdict = arsnspells$verdict();
        if (verdict == IronsInscriptionPolicy.Verdict.ALLOW) {
            return;
        }
        if (verdict.isRejection()) {
            // Returning false leaves the menu untouched and the scroll unconsumed.
            cir.setReturnValue(false);
            arsnspells$notify(player, verdict.messageKey());
            return;
        }
        // BIND_CARRIER: ANS owns this click. Iron's own path is skipped entirely, including
        // its selectedSpellIndex precondition, which is meaningless for a carrier.
        if (player instanceof ServerPlayer serverPlayer
            && (Object) this instanceof InscriptionTableMenu menu) {
            IronsTableBindHandler.handle(serverPlayer, menu);
        }
        cir.setReturnValue(true);
    }

    /**
     * Belt-and-braces: {@code doInscription} is public, so another mod could reach it without
     * going through {@code clickMenuButton}, and Iron's own inscription must never run for a
     * carrier or a malformed scroll.
     */
    @Inject(method = "doInscription", at = @At("HEAD"), cancellable = true, require = 0)
    private void arsnspells$guardDoInscription(int selectedIndex, CallbackInfo ci) {
        if (arsnspells$verdict() != IronsInscriptionPolicy.Verdict.ALLOW) {
            ci.cancel();
        }
    }

    /**
     * 3.4.1 review UNBIND-01: offer a selected ANS entry as a real carrier instead of a bare proxy.
     *
     * <p>Iron's would offer the proxy on a fresh scroll, a spell that resolves to nothing, and its
     * result slot would then remove whatever sits at that wheel index. Here the offer is the carrier
     * {@link com.otectus.arsnspells.spell.irons.IronsTableExtraction#preview} builds from the entry the
     * proxy points to, staged for this menu; taking it commits through
     * {@code MixinInscriptionResultSlot}. A refused entry offers nothing and tells the player why. Both
     * sides run the menu, so client and server agree on the offer without a packet of ours.
     */
    @Inject(method = "setupResultSlot", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void arsnspells$offerAnsExtraction(CallbackInfo ci) {
        com.otectus.arsnspells.spell.irons.IronsTableExtraction.Preview preview;
        try {
            preview = spellBookSlot == null || selectedSpellIndex < 0 ? null
                : com.otectus.arsnspells.spell.irons.IronsTableExtraction.preview(spellBookSlot.getItem(), selectedSpellIndex);
        } catch (Throwable unreadable) {
            preview = null;
        }
        com.otectus.arsnspells.spell.irons.IronsTableExtraction.Preview before =
            com.otectus.arsnspells.spell.irons.IronsTableExtraction.staged(this);
        com.otectus.arsnspells.spell.irons.IronsTableExtraction.stage(this, preview);
        if (preview == null) return;
        if (resultContainer != null) resultContainer.setItem(0, preview.ok() ? preview.result().copy() : ItemStack.EMPTY);
        if (!preview.ok() && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && (before == null || before.poolId() != preview.poolId() || !java.util.Objects.equals(before.refusalKey(), preview.refusalKey())))
            serverPlayer.displayClientMessage(net.minecraft.network.chat.Component.translatable(preview.refusalKey())
                .withStyle(net.minecraft.ChatFormatting.RED), true);
        ci.cancel();
    }


    private IronsInscriptionPolicy.Verdict arsnspells$verdict() {
        return IronsInscriptionPolicy.evaluate(arsnspells$scrollSlotItem(), arsnspells$bookSlotItem());
    }

    private ItemStack arsnspells$bookSlotItem() {
        try {
            return spellBookSlot == null ? ItemStack.EMPTY : spellBookSlot.getItem();
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    private ItemStack arsnspells$scrollSlotItem() {
        try {
            Slot slot = getScrollSlot();
            return slot == null ? ItemStack.EMPTY : slot.getItem();
        } catch (Throwable ignored) {
            // EMPTY -> ALLOW -> unmodified Iron's behaviour.
            return ItemStack.EMPTY;
        }
    }

    /** Chat only ever goes to the server player; the client menu must stay silent. */
    private void arsnspells$notify(Player player, String messageKey) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(
                Component.translatable(messageKey).withStyle(ChatFormatting.RED), false);
        }
    }
}
