package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectBreak;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.mojang.authlib.GameProfile;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.bridge.AnsModifierIdentities;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.bridge.ModeChangeCleanup;
import com.otectus.arsnspells.bridge.NativeManaAccess;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.contract.AnsModifierIds;
import com.otectus.arsnspells.contract.ResourceUnit;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.network.CrossCastRequestPacket;
import com.otectus.arsnspells.spell.CrossCastingHandler;
import com.otectus.arsnspells.spell.CrossSpellType;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.util.ManaUtil;
import com.otectus.arsnspells.util.SpellAnalysis;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Runtime coverage for C3 (advancement/affinity/progression boundaries), C4b (persisted decay),
 * #4 (ars_primary login safety), #6/#8 (armor bonuses & ceiling preservation without drift),
 * and #9 (mana regeneration regardless of book acquisition order).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class CrossCastAndSyncGameTests {

    private static final float EPSILON = 0.01f;

    private CrossCastAndSyncGameTests() {}

    @GameTest(template = "platform", batch = "ans_c3_advancement_long")
    public static void ironsLoaded_cancelledLongCrossCastGrantsNoAdvancementAndCompletedGrantsOnce(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        Loaded.cancelledAndCompletedIronsCrossCast(helper);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_c3_advancement_proxy")
    public static void ironsLoaded_arsProxyTouchMissGrantsNoAdvancementOrCooldown(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        Loaded.arsProxyTouchMissThenHit(helper);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_c3_cancelled_ars")
    public static void cancelledArsCastGrantsZeroAffinityAndProgression(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.get(helper.getLevel(), new GameProfile(
            UUID.nameUUIDFromBytes("ans_c3/cancelled_ars".getBytes(StandardCharsets.UTF_8)), "c3_cancel_ars"));
        player.setGameMode(GameType.SURVIVAL);
        TouchRegressionGameTests.fundArs(player);

        Spell heal = new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE);
        String school = SpellAnalysis.analyze(heal).schoolKey();
        int beforeAffinity = player.getCapability(AffinityData.AFFINITY_DATA).map(d -> d.getLevel(school)).orElse(0);
        ItemStack book = TouchRegressionGameTests.nativeBook(heal);
        player.setItemInHand(InteractionHand.MAIN_HAND, book);

        Consumer<SpellCastEvent> cancelListener = event -> {
            if (event.getEntity() == player) {
                event.setCanceled(true);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, SpellCastEvent.class, cancelListener);
        try {
            player.gameMode.useItem(player, helper.getLevel(), book, InteractionHand.MAIN_HAND);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(cancelListener);
        }

        int afterAffinity = player.getCapability(AffinityData.AFFINITY_DATA).map(d -> d.getLevel(school)).orElse(0);
        helper.assertTrue(afterAffinity == beforeAffinity,
            "cancelled Ars cast must not grant affinity (" + beforeAffinity + " -> " + afterAffinity + ")");
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_armor_ars_primary")
    public static void ironsLoaded_arsPrimaryWithoutArmorBonusesKeepsCeilingZeroDriftAndClearsRegen(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        Loaded.arsPrimaryArmorCeilingAndDrift(helper);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_regen_book_order")
    public static void ironsLoaded_bookAcquisitionOrderPreservesManaRegeneration(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        Loaded.bookAcquisitionOrderRegen(helper);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_ars_primary_login")
    public static void arsPrimary_loginAndDecayPersistenceSafeWithOrWithoutIrons(GameTestHelper helper) {
        String prevMode = AnsConfig.MANA_UNIFICATION_MODE.get();
        boolean prevUnified = AnsConfig.ENABLE_MANA_UNIFICATION.get();
        try {
            TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, true);
            TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, "ars_primary");
            BridgeManager.refreshMode();

            ServerPlayer player = TestPlayers.get(helper.getLevel(), new GameProfile(
                UUID.nameUUIDFromBytes("ans_issue4/login_safe".getBytes(StandardCharsets.UTF_8)), "issue4_login"));
            player.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2.0, 2.5)));
            NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
                var cap = ManaUtil.getNativeMana(player).orElseThrow(IllegalStateException::new);
                cap.setMaxMana(100);
                cap.setMana(42.0);
                return null;
            });

            ModeChangeCleanup.reconcile(player);
            double after = NativeManaAccess.with(player, ResourceUnit.ARS_MANA,
                () -> ManaUtil.getNativeMana(player).orElseThrow(IllegalStateException::new).getCurrentMana());
            helper.assertTrue(Math.abs(after - 42.0) < EPSILON,
                "ars_primary reconcile must preserve valid Ars pool balance cleanly, got " + after);

            // Verify AffinityData NBT decayTicks & remainder clear on addLevel in live runtime.
            AffinityData data = new AffinityData();
            data.setLevel("irons_spellbooks:fire", 50);
            for (int i = 0; i < 15; i++) {
                helper.assertTrue(data.advanceDecayTicks(40) == 0, "short session tick must not trigger early");
            }
            data.accrueDecay("irons_spellbooks:fire", 0.75);
            CompoundTag saved = new CompoundTag();
            data.saveToNBT(saved);

            AffinityData reloaded = new AffinityData();
            reloaded.loadFromNBT(saved);
            helper.assertTrue(reloaded.getDecayTicks() == 15, "decayTicks must survive NBT round-trip");
            for (int i = 0; i < 24; i++) {
                helper.assertTrue(reloaded.advanceDecayTicks(40) == 0, "ticks before 40 must keep accumulating");
            }
            helper.assertTrue(reloaded.advanceDecayTicks(40) == 40, "40th online tick across sessions must fire decay");
            reloaded.addLevel("irons_spellbooks:fire", 1);
            helper.assertTrue(reloaded.accrueDecay("irons_spellbooks:fire", 0.3) == 0,
                "positive cast level gain must clear fractional decay remainder");
        } finally {
            TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, prevMode);
            TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, prevUnified);
            BridgeManager.refreshMode();
        }
        helper.succeed();
    }

    private static boolean hasFirstCrossCast(ServerPlayer player) {
        if (player.getServer() == null) return false;
        Advancement adv = player.getServer().getAdvancements()
            .getAdvancement(new ResourceLocation(ArsNSpells.MODID, "first_cross_cast"));
        return adv != null && player.getAdvancements().getOrStartProgress(adv).isDone();
    }

    private static void revokeFirstCrossCast(ServerPlayer player) {
        if (player.getServer() == null) return;
        Advancement adv = player.getServer().getAdvancements()
            .getAdvancement(new ResourceLocation(ArsNSpells.MODID, "first_cross_cast"));
        if (adv == null) return;
        var progress = player.getAdvancements().getOrStartProgress(adv);
        for (String criterion : progress.getCompletedCriteria()) {
            player.getAdvancements().revoke(adv, criterion);
        }
    }

    private static final class Loaded {

        private static ServerPlayer realPlayer(GameTestHelper helper, String scenario) {
            String name = scenario.length() > 16 ? scenario.substring(0, 16) : scenario;
            ServerPlayer player = TestPlayers.get(helper.getLevel(), new GameProfile(
                UUID.nameUUIDFromBytes(("ans_c3/" + scenario).getBytes(StandardCharsets.UTF_8)), name));
            player.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2.0, 2.5)));
            player.setGameMode(GameType.SURVIVAL);
            TouchRegressionGameTests.fundArs(player);
            revokeFirstCrossCast(player);
            io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player).setServerPlayer(player);
            return player;
        }

        static void cancelledAndCompletedIronsCrossCast(GameTestHelper helper) {
            String prevMode = AnsConfig.MANA_UNIFICATION_MODE.get();
            try {
                TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, "iss_primary");
                BridgeManager.refreshMode();

                ServerPlayer player = realPlayer(helper, "c3_irons_long");
                ItemStack fireballStick = new ItemStack(Items.STICK);
                CrossCastingHandler.addCrossModSpell(fireballStick,
                    new ResourceLocation("irons_spellbooks", "fireball"), 1, CrossSpellType.IRONS_SPELLBOOKS);
                player.setItemInHand(InteractionHand.MAIN_HAND, fireballStick);

                boolean initiated = CrossCastingHandler.serverHandleCast(player, fireballStick,
                    InteractionHand.MAIN_HAND, CrossCastRequestPacket.Action.CAST, UUID.randomUUID());
                helper.assertTrue(initiated, "long Iron's cross-cast initiation should begin");
                helper.assertTrue(!hasFirstCrossCast(player),
                    "long Iron's cast must NOT grant first_cross_cast at charge start");

                // Cancel charge before completion.
                player.stopUsingItem();
                io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player).resetCastingState();
                IronsProxyCastDriver.tickUntilCastEnds(player);
                helper.assertTrue(!hasFirstCrossCast(player),
                    "interrupted Iron's cross-cast charge must NOT grant first_cross_cast");

                // Complete a real instant Iron's cross-cast -> startEffect grants once.
                ItemStack healStick = new ItemStack(Items.STICK);
                CrossCastingHandler.addCrossModSpell(healStick,
                    new ResourceLocation("irons_spellbooks", "heal"), 1, CrossSpellType.IRONS_SPELLBOOKS);
                player.setItemInHand(InteractionHand.MAIN_HAND, healStick);
                io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player)
                    .getPlayerCooldowns().clearCooldowns();
                boolean healed = CrossCastingHandler.serverHandleCast(player, healStick,
                    InteractionHand.MAIN_HAND, CrossCastRequestPacket.Action.CAST, UUID.randomUUID());
                IronsProxyCastDriver.tickUntilCastEnds(player);
                helper.assertTrue(healed, "completed Iron's cross-cast should succeed");
                helper.assertTrue(hasFirstCrossCast(player),
                    "completed Iron's cross-cast must grant first_cross_cast once effect starts");
            } finally {
                TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, prevMode);
                BridgeManager.refreshMode();
            }
        }

        static void arsProxyTouchMissThenHit(GameTestHelper helper) {
            ServerPlayer player = realPlayer(helper, "c3_proxy_touch");
            for (int x = 0; x <= 3; x++) {
                for (int y = 4; y <= 12; y++) {
                    for (int z = 0; z <= 3; z++) {
                        helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                    }
                }
            }
            Spell touchBreak = new Spell(MethodTouch.INSTANCE, EffectBreak.INSTANCE);
            ItemStack book = TouchRegressionGameTests.bound(helper, touchBreak, "ProxyTouch");
            int slot = TouchRegressionGameTests.slotOf(helper, book);
            int beforeAffinity = TouchRegressionGameTests.affinity(player, touchBreak);

            TouchRegressionGameTests.lookAtSky(player);
            IronsProxyCastDriver.hotkeyCast(player, book, slot);
            helper.assertTrue(!hasFirstCrossCast(player),
                "Ars proxy Touch miss must NOT grant first_cross_cast");
            helper.assertTrue(TouchRegressionGameTests.affinity(player, touchBreak) == beforeAffinity,
                "Ars proxy Touch miss must NOT grant affinity");
            helper.assertTrue(io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player)
                .getPlayerCooldowns().getSpellCooldowns().isEmpty(),
                "Ars proxy Touch miss must NOT start native proxy cooldown");

            BlockPos target = new BlockPos(3, 2, 2);
            helper.setBlock(target, Blocks.DIRT);
            TouchRegressionGameTests.aimAt(player, helper.absoluteVec(net.minecraft.world.phys.Vec3.atCenterOf(target)));
            io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player)
                .getPlayerCooldowns().clearCooldowns();
            IronsProxyCastDriver.hotkeyCast(player, book, slot);
            helper.assertBlockPresent(Blocks.AIR, target);
            helper.assertTrue(hasFirstCrossCast(player),
                "resolved Ars proxy Touch cast must grant first_cross_cast");
            helper.assertTrue(TouchRegressionGameTests.affinity(player, touchBreak) == beforeAffinity + 1,
                "resolved Ars proxy Touch cast must increment affinity by 1");
        }

        static void arsPrimaryArmorCeilingAndDrift(GameTestHelper helper) {
            String prevMode = AnsConfig.MANA_UNIFICATION_MODE.get();
            boolean prevArmor = AnsConfig.respectArmorBonuses.get();
            boolean prevUnified = AnsConfig.ENABLE_MANA_UNIFICATION.get();
            ServerPlayer player = realPlayer(helper, "armor_drift_f");
            try {
                TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, true);
                TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, "ars_primary");
                TestConfig.set(AnsConfig.respectArmorBonuses, false);
                BridgeManager.refreshMode();

                ManaUtil.getNativeMana(player).ifPresent(cap -> cap.setGlyphBonus(400));
                EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
                Item[] leathers = {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS};
                for (int i = 0; i < slots.length; i++) {
                    ItemStack armor = new ItemStack(leathers[i]);
                    armor.addAttributeModifier(PerkAttributes.MAX_MANA.get(),
                        new AttributeModifier(UUID.nameUUIDFromBytes(("piece_" + i).getBytes(StandardCharsets.UTF_8)),
                            "Piece", 25.0, AttributeModifier.Operation.ADDITION),
                        slots[i]);
                    player.setItemSlot(slots[i], armor);
                    player.doTick();
                }

                float arsMax = EquipmentIntegration.arsRealMaxMana(player);
                com.otectus.arsnspells.events.EquipmentHandler.recomputeContributions(player);
                AttributeInstance ironsMax = player.getAttribute(
                    io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA.get());
                helper.assertTrue(ironsMax != null && ironsMax.getValue() + EPSILON >= arsMax,
                    "ars_primary with respect_armor_bonuses=false must retain shared-pool ceiling");

                UUID regenId = AnsModifierIdentities.uuid(AnsModifierIds.ARS_GEAR_MANA_REGEN);
                AttributeInstance ironsRegen = player.getAttribute(
                    io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MANA_REGEN.get());
                helper.assertTrue(ironsRegen == null || regenId == null || ironsRegen.getModifier(regenId) == null,
                    "ars_primary with respect_armor_bonuses=false must not leave ARS_GEAR_MANA_REGEN modifier");

                double firstMax = ironsMax.getValue();
                for (int step = 0; step < 20; step++) {
                    com.otectus.arsnspells.events.EquipmentHandler.recomputeContributions(player);
                }
                double finalMax = ironsMax.getValue();
                helper.assertTrue(Math.abs(finalMax - firstMax) < EPSILON,
                    "20 repeated recomputes must produce zero drift (" + firstMax + " vs " + finalMax + ")");
            } finally {
                for (EquipmentSlot slot : new EquipmentSlot[] {
                        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    player.setItemSlot(slot, ItemStack.EMPTY);
                }
                ManaUtil.getNativeMana(player).ifPresent(cap -> cap.setGlyphBonus(0));
                com.otectus.arsnspells.bridge.AnsFeatureCleanup.removeAll(player);
                TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, prevMode);
                TestConfig.set(AnsConfig.respectArmorBonuses, prevArmor);
                TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, prevUnified);
                BridgeManager.refreshMode();
            }
        }

        static void bookAcquisitionOrderRegen(GameTestHelper helper) {
            String prevMode = AnsConfig.MANA_UNIFICATION_MODE.get();
            boolean prevUnified = AnsConfig.ENABLE_MANA_UNIFICATION.get();
            Item arsNovice = ForgeRegistries.ITEMS.getValue(new ResourceLocation("ars_nouveau", "novice_spell_book"));
            helper.assertTrue(arsNovice != null && arsNovice != Items.AIR, "ars_nouveau:novice_spell_book must exist");
            try {
                for (int order = 0; order < 2; order++) {
                    ServerPlayer player = realPlayer(helper, "regen_order_" + order);
                    ItemStack ironsBook = IronsProxyCastDriver.nativeBook("irons_spellbooks:heal");
                    ItemStack arsBook = new ItemStack(arsNovice);
                    if (order == 0) {
                        player.getInventory().setItem(0, ironsBook);
                        player.doTick();
                        player.getInventory().setItem(1, arsBook);
                        player.doTick();
                    } else {
                        player.getInventory().setItem(0, arsBook);
                        player.doTick();
                        player.getInventory().setItem(1, ironsBook);
                        player.doTick();
                    }

                    for (String mode : new String[] {"iss_primary", "hybrid", "ars_primary"}) {
                        TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, true);
                        TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, mode);
                        BridgeManager.refreshMode();
                        ModeChangeCleanup.reconcile(player);
                        BridgeManager.getBridge().setMana(player, 10.0f);
                        float before = BridgeManager.getBridge().getMana(player);

                        var magicData = io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player);
                        for (int tick = 0; tick < 20; tick++) {
                            ((io.redspace.ironsspellbooks.capabilities.magic.MagicManager)
                                io.redspace.ironsspellbooks.api.magic.MagicHelper.MAGIC_MANAGER).regenPlayerMana(player, magicData);
                            MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.START, player));
                            MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
                        }
                        float after = BridgeManager.getBridge().getMana(player);
                        helper.assertTrue(after > before,
                            "drained mana must regenerate for book order=" + order + " mode=" + mode
                                + " (" + before + " -> " + after + ")");
                    }
                    // Toggle master unification off and back on, ensure regen continues cleanly.
                    TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, false);
                    BridgeManager.refreshMode();
                    TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, true);
                    TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, "hybrid");
                    BridgeManager.refreshMode();
                    BridgeManager.getBridge().setMana(player, 10.0f);
                    ((io.redspace.ironsspellbooks.capabilities.magic.MagicManager)
                        io.redspace.ironsspellbooks.api.magic.MagicHelper.MAGIC_MANAGER)
                        .regenPlayerMana(player, io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player));
                    helper.assertTrue(BridgeManager.getBridge().getMana(player) > 10.0f,
                        "master toggle round-trip must preserve mana regeneration for order=" + order);
                }
            } finally {
                TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, prevMode);
                TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, prevUnified);
                BridgeManager.refreshMode();
            }
        }
    }
}
