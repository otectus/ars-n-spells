package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectBreak;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.spell.irons.ProxyCarrierResolver;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R02: two actual native books sharing pool 1 must never resolve to each other. */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class ProxyCarrierGameTests {
    @GameTest(template = "platform")
    public static void twoNativeBooksSharingPoolRefuseAmbiguity(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
            .filter(candidate -> IronsBookBindingUtil.isIronsSpellBook(new ItemStack(candidate))).findFirst().orElse(null);
        if (item == null) { helper.fail("native book fixture missing"); return; }
        ItemStack alpha = new ItemStack(item), beta = new ItemStack(item);
        var first = IronsBookBindingUtil.appendArsSpellToBook(alpha, com.otectus.arsnspells.spell.CrossCastingHandler.encodeArsSpell(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)), "Alpha", "fire", "spell/heal", -1);
        var second = IronsBookBindingUtil.appendArsSpellToBook(beta, com.otectus.arsnspells.spell.CrossCastingHandler.encodeArsSpell(new Spell(MethodSelf.INSTANCE, EffectBreak.INSTANCE)), "Beta", "ice", "spell/break_block", -1);
        if (!first.wasAdded() || !second.wasAdded()) { helper.fail("both distinct real native books must bind pool 1"); return; }
        if (ProxyCarrierResolver.unique(1, alpha, beta) != null) { helper.fail("context-free lookup must refuse two matching carriers"); return; }
        if (ProxyCarrierResolver.unique(1, alpha, alpha).stack() != alpha) { helper.fail("the same physical stack is not ambiguous"); return; }
        if (ProxyCarrierResolver.from(beta, 1).stack() != beta) { helper.fail("exact hovered/native carrier must resolve itself"); return; }
        if (ProxyCarrierResolver.from(ItemStack.EMPTY, 1) != null) { helper.fail("missing native carrier must not invent a match"); return; }
        helper.succeed();
    }

    /**
     * 3.4.6: the wheel lists one entry per proxy id, the worn book's, and its label is resolved
     * through that entry's selection slot. A second carrier of the same pool id held in a hand
     * makes the context-free lookup refuse, which used to drop the label to the generic name.
     */
    @GameTest(template = "platform")
    public static void wornBookNamesTheSharedWheelEntry(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
            .filter(candidate -> IronsBookBindingUtil.isIronsSpellBook(new ItemStack(candidate))).findFirst().orElse(null);
        if (item == null) { helper.fail("native book fixture missing"); return; }
        ItemStack worn = new ItemStack(item), held = new ItemStack(item);
        if (!IronsBookBindingUtil.appendArsSpellToBook(worn, com.otectus.arsnspells.spell.CrossCastingHandler.encodeArsSpell(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)), "Worn", "fire", "spell/heal", -1).wasAdded()
            || !IronsBookBindingUtil.appendArsSpellToBook(held, com.otectus.arsnspells.spell.CrossCastingHandler.encodeArsSpell(new Spell(MethodSelf.INSTANCE, EffectBreak.INSTANCE)), "Held", "ice", "spell/break_block", -1).wasAdded()) {
            helper.fail("both books must bind pool 1"); return;
        }
        ServerPlayer player = TestPlayers.get(helper.getLevel(), new GameProfile(
            java.util.UUID.nameUUIDFromBytes("ans_gametest/worn_wheel_label".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "ans_wheel_label"));
        IronsProxyCastDriver.equipSpellbook(player, worn);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        try {
            if (ProxyCarrierResolver.unambiguous(player, 1) != null) { helper.fail("two carriers of pool 1 must stay ambiguous to a context-free lookup"); return; }
            if (!"Worn".equals(name(ProxyCarrierResolver.inSelectionSlot(player, "spellbook", 1)))) { helper.fail("the spellbook slot must name the worn book's entry"); return; }
            if (!"Held".equals(name(ProxyCarrierResolver.inSelectionSlot(player, "mainhand", 1)))) { helper.fail("the mainhand slot must name the held carrier"); return; }
            if (ProxyCarrierResolver.inSelectionSlot(player, "offhand", 1) != null) { helper.fail("an empty slot must not invent a carrier"); return; }
            if (ProxyCarrierResolver.inSelectionSlot(player, "ring_0", 1) != null || ProxyCarrierResolver.inSelectionSlot(player, null, 1) != null) {
                helper.fail("an unknown slot must fall back to the caller"); return;
            }
            if (ProxyCarrierResolver.inSelectionSlot(player, "spellbook", 2) != null) { helper.fail("a pool id the worn book does not bind must not resolve"); return; }
        } finally {
            IronsProxyCastDriver.equipSpellbook(player, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        helper.succeed();
    }

    private static String name(ProxyCarrierResolver.Carrier carrier) {
        return carrier == null ? null : carrier.entry().customName().orElse(null);
    }
}
