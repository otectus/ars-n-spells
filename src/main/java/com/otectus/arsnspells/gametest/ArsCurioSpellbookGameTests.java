package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.authlib.GameProfile;
import com.otectus.arsnspells.bridge.NativeManaAccess;
import com.otectus.arsnspells.commands.HeldSpellInspection;
import com.otectus.arsnspells.compat.CompatIds;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.compat.curios.CurioSpellbookCastScope;
import com.otectus.arsnspells.compat.curios.CuriosAccess;
import com.otectus.arsnspells.contract.ResourceUnit;
import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.events.EquipmentHandler;
import com.otectus.arsnspells.util.ManaUtil;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Runtime coverage for Ars Curio Spellbook ({@code ars_curio_spellbook}) across both
 * absent/generic-Curios builds and live {@code CurioSpellbookActionPacket} casts.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class ArsCurioSpellbookGameTests {
    private static final String BATCH = "ans_ars_curio_spellbook";

    private ArsCurioSpellbookGameTests() {}

    @GameTest(template = "platform", batch = BATCH)
    public static void arsCurioSpellbook_curioSlotDiscoveryAndFallbackAreRuntimeSafe(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.get(
            helper.getLevel(), new GameProfile(UUID.randomUUID(), "curio_book_absent"));
        var curios = CuriosApi.getCuriosInventory(player).resolve().orElseThrow().getCurios();
        var chosenEntry = curios.containsKey("spell_book")
            ? java.util.Map.entry("spell_book", curios.get("spell_book"))
            : curios.entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue().getStacks().getSlots() > 0)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Expected at least one Curios slot"));

        String slotId = chosenEntry.getKey();
        IDynamicStackHandler stacks = chosenEntry.getValue().getStacks();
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

            ItemStack book = TouchRegressionGameTests.nativeBook(
                new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE));
            stacks.setStackInSlot(0, book);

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
        var curios = CuriosApi.getCuriosInventory(player).resolve().orElseThrow().getCurios();
        var spellBookHandler = curios.get("spell_book");
        helper.assertTrue(spellBookHandler != null && spellBookHandler.getStacks().getSlots() > 0,
            "ars_curio_spellbook must register the 'spell_book' Curios slot; found " + curios.keySet());

        IDynamicStackHandler stacks = spellBookHandler.getStacks();
        ItemStack previousMain = player.getMainHandItem().copy();
        ItemStack previousCurio = stacks.getStackInSlot(0).copy();
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ItemStack book = TouchRegressionGameTests.nativeBook(
                new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE));
            stacks.setStackInSlot(0, book);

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

    @GameTest(template = "platform", batch = BATCH)
    public static void arsCurioSpellbook_actionPacketCastRoutesPaymentProgressionAndCasterTool(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, CompatIds.ARS_CURIO_SPELLBOOK)) return;
        ServerPlayer player = TestPlayers.get(
            helper.getLevel(), new GameProfile(UUID.randomUUID(), "curio_book_cast"));
        var curios = CuriosApi.getCuriosInventory(player).resolve().orElseThrow().getCurios();
        var spellBookHandler = curios.get("spell_book");
        helper.assertTrue(spellBookHandler != null && spellBookHandler.getStacks().getSlots() > 0,
            "ars_curio_spellbook must register the 'spell_book' Curios slot");

        IDynamicStackHandler stacks = spellBookHandler.getStacks();
        ItemStack previousMain = player.getMainHandItem().copy();
        ItemStack previousCurio = stacks.getStackInSlot(0).copy();
        ItemStack[] capturedCasterTool = { ItemStack.EMPTY };
        Consumer<SpellCastEvent> listener = event -> {
            if (event.getEntity() == player) {
                capturedCasterTool[0] = event.context.getCasterTool().copy();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            stacks.setStackInSlot(0, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(10.0f);

            var manaCap = CapabilityRegistry.getMana(player).resolve().orElseThrow();
            manaCap.setBookTier(0);
            EquipmentIntegration.clearCache(player);
            EquipmentHandler.recomputeContributions(player);

            NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
                var mana = ManaUtil.getNativeMana(player).orElseThrow(IllegalStateException::new);
                mana.setMaxMana(Math.max(100, mana.getMaxMana()));
                mana.setMana(100);
                return null;
            });
            if (IronsCompat.isLoaded()) {
                IronsProxyCastDriver.setIronsMana(player, 100.0f);
            }

            Spell heal = new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE);
            ItemStack book = TouchRegressionGameTests.nativeBook(heal);
            stacks.setStackInSlot(0, book);

            double manaBefore = TouchRegressionGameTests.arsMana(player);
            int affinityBefore = TouchRegressionGameTests.affinity(player, heal);

            Class<?> packetClass = Class.forName("com.codex.arscuriospellbook.network.CurioSpellbookActionPacket");
            Class<?> actionClass = Class.forName("com.codex.arscuriospellbook.network.CurioSpellbookActionPacket$Action");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object castAction = Enum.valueOf((Class<Enum>) actionClass, "CAST");
            Object packet = packetClass.getConstructor(actionClass, int.class).newInstance(castAction, 0);
            Method applyMethod = packetClass.getDeclaredMethod("apply", ServerPlayer.class);
            applyMethod.setAccessible(true);
            applyMethod.invoke(packet, player);

            helper.assertTrue(player.getHealth() > 10.0f,
                "CurioSpellbookActionPacket CAST must heal the caster, health=" + player.getHealth());
            helper.assertTrue(!capturedCasterTool[0].isEmpty()
                    && capturedCasterTool[0].getItem() == ItemsRegistry.ARCHMAGE_SPELLBOOK.get(),
                "SpellContext.casterTool must be restored to the worn Archmage SpellBook, got "
                    + capturedCasterTool[0]);
            helper.assertTrue(TouchRegressionGameTests.arsMana(player) < manaBefore,
                "CurioSpellbookActionPacket cast must spend routed mana: before=" + manaBefore
                    + ", after=" + TouchRegressionGameTests.arsMana(player));
            helper.assertTrue(TouchRegressionGameTests.affinity(player, heal) > affinityBefore,
                "CurioSpellbookActionPacket cast must credit school affinity: before=" + affinityBefore
                    + ", after=" + TouchRegressionGameTests.affinity(player, heal));
            helper.assertTrue(manaCap.getBookTier() >= 3,
                "IManaCap book tier must be refreshed to >= 3, got " + manaCap.getBookTier());
            helper.assertTrue(CurioSpellbookCastScope.activeBook(player.getUUID()).isEmpty(),
                "CurioSpellbookCastScope must leave no lingering thread-local frame");
        } catch (ReflectiveOperationException e) {
            helper.fail("Failed to invoke CurioSpellbookActionPacket reflectively: " + e);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
            stacks.setStackInSlot(0, previousCurio);
            player.setItemInHand(InteractionHand.MAIN_HAND, previousMain);
            EquipmentIntegration.clearCache(player);
            EquipmentHandler.recomputeContributions(player);
        }
        helper.succeed();
    }
}
