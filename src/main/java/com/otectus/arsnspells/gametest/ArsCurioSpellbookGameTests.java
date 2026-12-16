package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.authlib.GameProfile;
import com.otectus.arsnspells.commands.HeldSpellInspection;
import com.otectus.arsnspells.compat.CompatIds;
import com.otectus.arsnspells.compat.curios.CuriosAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.Map;
import java.util.UUID;

/**
 * Runtime coverage for Ars Curio Spellbook ({@code ars_curio_spellbook}) slot discovery and
 * empty-main-hand inspection/command fallback on NeoForge 1.21.1.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class ArsCurioSpellbookGameTests {
    private static final String BATCH = "ans_ars_curio_spellbook";

    private ArsCurioSpellbookGameTests() {}

    private static ItemStack healBook() {
        ItemStack book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.get());
        SpellCasterRegistry.from(book)
            .setSpell(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE))
            .saveToStack(book);
        return book;
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void arsCurioSpellbook_curioSlotDiscoveryAndFallbackAreRuntimeSafe(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.get(
            helper.getLevel(), new GameProfile(UUID.randomUUID(), "curio_book_absent"));
        Map<String, ICurioStacksHandler> curios = CuriosApi.getCuriosInventory(player).orElseThrow().getCurios();
        String slotId = null;
        ICurioStacksHandler chosenHandler = null;
        for (String preferred : CuriosAccess.ARS_SPELLBOOK_SLOTS) {
            ICurioStacksHandler candidate = curios.get(preferred);
            if (candidate != null && candidate.getStacks().getSlots() > 0) {
                slotId = preferred;
                chosenHandler = candidate;
                break;
            }
        }
        if (chosenHandler == null) {
            var entry = curios.entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue().getStacks().getSlots() > 0)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Expected at least one Curios slot"));
            slotId = entry.getKey();
            chosenHandler = entry.getValue();
        }

        IDynamicStackHandler stacks = chosenHandler.getStacks();
        ItemStack previousMain = player.getMainHandItem().copy();
        ItemStack previousCurio = stacks.getStackInSlot(0).copy();
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            stacks.setStackInSlot(0, ItemStack.EMPTY);

            helper.assertTrue(!CuriosAccess.hasEquippedArsSpellBook(player),
                "empty Curios slots must not report an equipped Ars spellbook");
            helper.assertTrue(CuriosAccess.findEquippedArsSpellBook(player).isEmpty(),
                "findEquippedArsSpellBook must be empty before equipping a book");
            helper.assertTrue(CuriosAccess.mainHandOrEquippedArsSpellBook(player).isEmpty(),
                "mainHandOrEquippedArsSpellBook must be empty when hand and Curios are empty");

            stacks.setStackInSlot(0, healBook());

            helper.assertTrue(CuriosAccess.hasEquippedArsSpellBook(player),
                "equipped Curios Ars spellbook must be discovered even when ars_curio_spellbook is absent");
            var found = CuriosAccess.findEquippedArsSpellBook(player);
            helper.assertTrue(found.isPresent()
                    && slotId.equals(found.get().slotId())
                    && found.get().index() == 0
                    && found.get().stack().getItem() == ItemsRegistry.ARCHMAGE_SPELLBOOK.get(),
                "findEquippedArsSpellBook must return the worn spellbook slot and stack");

            ItemStack fallback = CuriosAccess.mainHandOrEquippedArsSpellBook(player);
            helper.assertTrue(fallback.getItem() == ItemsRegistry.ARCHMAGE_SPELLBOOK.get(),
                "empty main hand must fall back to the equipped Curios Ars spellbook");
            helper.assertTrue(HeldSpellInspection.inspect(player, fallback).valid(),
                "HeldSpellInspection must inspect the Curios fallback Ars spellbook cleanly");

            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            helper.assertTrue(CuriosAccess.mainHandOrEquippedArsSpellBook(player).is(Items.STICK),
                "non-empty main hand must retain priority over the Curios spellbook fallback");
        } finally {
            stacks.setStackInSlot(0, previousCurio);
            player.setItemInHand(InteractionHand.MAIN_HAND, previousMain);
        }
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void arsCurioSpellbook_loadedSlotAndCommandFallbackWork(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, CompatIds.ARS_CURIO_SPELLBOOK)) return;
        ServerPlayer player = TestPlayers.get(
            helper.getLevel(), new GameProfile(UUID.randomUUID(), "curio_book_loaded"));
        Map<String, ICurioStacksHandler> curios = CuriosApi.getCuriosInventory(player).orElseThrow().getCurios();
        ICurioStacksHandler targetHandler = null;
        for (String candidate : CuriosAccess.ARS_SPELLBOOK_SLOTS) {
            ICurioStacksHandler found = curios.get(candidate);
            if (found != null && found.getStacks().getSlots() > 0) {
                targetHandler = found;
                break;
            }
        }
        helper.assertTrue(targetHandler != null,
            "Expected one of Curios slots " + CuriosAccess.ARS_SPELLBOOK_SLOTS + " when "
                + CompatIds.ARS_CURIO_SPELLBOOK + " is loaded; found " + curios.keySet());

        IDynamicStackHandler stacks = targetHandler.getStacks();
        ItemStack previousMain = player.getMainHandItem().copy();
        ItemStack previousCurio = stacks.getStackInSlot(0).copy();
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            stacks.setStackInSlot(0, healBook());

            var found = CuriosAccess.findEquippedArsSpellBook(player);
            helper.assertTrue(found.isPresent()
                    && CuriosAccess.ARS_SPELLBOOK_SLOTS.contains(found.get().slotId())
                    && found.get().index() == 0
                    && found.get().stack().getItem() == ItemsRegistry.ARCHMAGE_SPELLBOOK.get(),
                "findEquippedArsSpellBook must find the book in the dedicated Curios slot");

            ItemStack fallback = CuriosAccess.mainHandOrEquippedArsSpellBook(player);
            helper.assertTrue(fallback.getItem() == ItemsRegistry.ARCHMAGE_SPELLBOOK.get(),
                "mainHandOrEquippedArsSpellBook must return the dedicated-slot book");
            helper.assertTrue(HeldSpellInspection.inspect(player, fallback).valid(),
                "HeldSpellInspection must validate the dedicated-slot book's Ars spell");
        } finally {
            stacks.setStackInSlot(0, previousCurio);
            player.setItemInHand(InteractionHand.MAIN_HAND, previousMain);
        }
        helper.succeed();
    }
}
