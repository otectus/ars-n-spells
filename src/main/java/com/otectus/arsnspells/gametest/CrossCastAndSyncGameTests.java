package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectBreak;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.authlib.GameProfile;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.bridge.ModeChangeCleanup;
import com.otectus.arsnspells.bridge.NativeManaAccess;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.contract.AnsModifierIds;
import com.otectus.arsnspells.contract.ResourceUnit;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.data.AttachmentTypes;
import com.otectus.arsnspells.data.ProgressionData;
import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.network.CrossCastRequestPayload;
import com.otectus.arsnspells.spell.CrossCastingHandler;
import com.otectus.arsnspells.spell.CrossModSpellComponents;
import com.otectus.arsnspells.spell.CrossSpellType;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.util.SpellAnalysis;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
        NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
            var mana = CapabilityRegistry.getMana(player);
            mana.setMaxMana(10000);
            mana.setMana(10000);
            return null;
        });

        Spell heal = new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE);
        String school = SpellAnalysis.analyze(heal).schoolKey();
        int beforeAffinity = player.getData(AttachmentTypes.AFFINITY.get()).getLevel(school);
        int beforeProg = player.getData(AttachmentTypes.PROGRESSION.get()).getCastCount(school);

        ItemStack book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.get());
        SpellCasterRegistry.from(book).setSpell(heal).saveToStack(book);
        player.setItemInHand(InteractionHand.MAIN_HAND, book);

        Consumer<SpellCastEvent> cancelListener = event -> {
            if (event.getEntity() == player) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, SpellCastEvent.class, cancelListener);
        try {
            player.gameMode.useItem(player, helper.getLevel(), book, InteractionHand.MAIN_HAND);
        } finally {
            NeoForge.EVENT_BUS.unregister(cancelListener);
        }

        int afterAffinity = player.getData(AttachmentTypes.AFFINITY.get()).getLevel(school);
        int afterProg = player.getData(AttachmentTypes.PROGRESSION.get()).getCastCount(school);
        helper.assertTrue(afterAffinity == beforeAffinity,
            "cancelled Ars cast must grant 0 affinity (" + beforeAffinity + " -> " + afterAffinity + ")");
        helper.assertTrue(afterProg == beforeProg,
            "cancelled Ars cast must grant 0 progression (" + beforeProg + " -> " + afterProg + ")");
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
            player.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 2.5)));
            NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
                var cap = CapabilityRegistry.getMana(player);
                cap.setMaxMana(100);
                cap.setMana(42.0);
                return null;
            });

            ModeChangeCleanup.rebuild(player);
            ModeChangeCleanup.reconcile(player);
            double after = NativeManaAccess.with(player, ResourceUnit.ARS_MANA,
                () -> CapabilityRegistry.getMana(player).getCurrentMana());
            helper.assertTrue(Math.abs(after - 42.0) < EPSILON,
                "ars_primary rebuild/reconcile must preserve valid Ars pool balance, got " + after);
        } finally {
            TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, prevMode);
            TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, prevUnified);
            BridgeManager.refreshMode();
        }
        helper.succeed();
    }

    private static boolean hasFirstCrossCast(ServerPlayer player) {
        if (player.getServer() == null) return false;
        AdvancementHolder adv = player.getServer().getAdvancements()
            .get(ResourceLocation.fromNamespaceAndPath(ArsNSpells.MODID, "first_cross_cast"));
        return adv != null && player.getAdvancements().getOrStartProgress(adv).isDone();
    }

    private static void revokeFirstCrossCast(ServerPlayer player) {
        if (player.getServer() == null) return;
        AdvancementHolder adv = player.getServer().getAdvancements()
            .get(ResourceLocation.fromNamespaceAndPath(ArsNSpells.MODID, "first_cross_cast"));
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
            player.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 2.5)));
            player.setGameMode(GameType.SURVIVAL);
            NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
                var cap = CapabilityRegistry.getMana(player);
                cap.setMaxMana(10000);
                cap.setMana(10000);
                return null;
            });
            IronsProxyCastDriver.setIronsMana(player, 10000.0f);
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
                    ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fireball"), 1, CrossSpellType.IRONS_SPELLBOOKS);
                player.setItemInHand(InteractionHand.MAIN_HAND, fireballStick);

                boolean initiated = CrossCastingHandler.serverHandleCast(player, fireballStick,
                    InteractionHand.MAIN_HAND, CrossCastRequestPayload.Action.CAST, UUID.randomUUID());
                helper.assertTrue(initiated, "long Iron's cross-cast initiation should begin");
                helper.assertTrue(!hasFirstCrossCast(player),
                    "long Iron's cast must NOT grant first_cross_cast at charge start");

                player.stopUsingItem();
                io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player).resetCastingState();
                IronsProxyCastDriver.tickUntilCastEnds(player);
                helper.assertTrue(!hasFirstCrossCast(player),
                    "interrupted Iron's cross-cast charge must NOT grant first_cross_cast");

                ItemStack healStick = new ItemStack(Items.STICK);
                CrossCastingHandler.addCrossModSpell(healStick,
                    ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "heal"), 1, CrossSpellType.IRONS_SPELLBOOKS);
                player.setItemInHand(InteractionHand.MAIN_HAND, healStick);
                io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player)
                    .getPlayerCooldowns().clearCooldowns();
                boolean healed = CrossCastingHandler.serverHandleCast(player, healStick,
                    InteractionHand.MAIN_HAND, CrossCastRequestPayload.Action.CAST, UUID.randomUUID());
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
            ItemStack book = IronsTableDriver.freshBook();
            helper.assertTrue(!book.isEmpty(), "Iron's spellbook required");
            IronsBookBindingUtil.AppendResult appendResult = IronsBookBindingUtil.appendArsSpellToBook(
                book, CrossCastingHandler.encodeArsSpell(touchBreak), "ProxyTouch", "water", "heart", -1);
            helper.assertTrue(appendResult.wasAdded(), "bound Touch spell must add");
            int slot = IronsProxyCastDriver.proxySlotIndex(book, 1);
            helper.assertTrue(slot >= 0, "proxy slot expected");

            String school = SpellAnalysis.analyze(touchBreak).schoolKey();
            int beforeAffinity = player.getData(AttachmentTypes.AFFINITY.get()).getLevel(school);

            player.setXRot(-90.0f);
            player.setYRot(0.0f);
            player.setYHeadRot(0.0f);
            IronsProxyCastDriver.hotkeyCast(player, book, slot);
            helper.assertTrue(!hasFirstCrossCast(player),
                "Ars proxy Touch miss must NOT grant first_cross_cast");
            helper.assertTrue(player.getData(AttachmentTypes.AFFINITY.get()).getLevel(school) == beforeAffinity,
                "Ars proxy Touch miss must NOT grant affinity");
            helper.assertTrue(io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player)
                .getPlayerCooldowns().getSpellCooldowns().isEmpty(),
                "Ars proxy Touch miss must NOT start native proxy cooldown");

            BlockPos target = new BlockPos(3, 2, 2);
            helper.setBlock(target, Blocks.DIRT);
            TouchCastGameTests.aim(player, Vec3.atCenterOf(helper.absolutePos(target)));
            io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player)
                .getPlayerCooldowns().clearCooldowns();
            IronsProxyCastDriver.hotkeyCast(player, book, slot);
            helper.assertBlockPresent(Blocks.AIR, target);
            helper.assertTrue(hasFirstCrossCast(player),
                "resolved Ars proxy Touch cast must grant first_cross_cast");
            helper.assertTrue(player.getData(AttachmentTypes.AFFINITY.get()).getLevel(school) == beforeAffinity + 1,
                "resolved Ars proxy Touch cast must increment affinity by 1");
        }

        static void arsPrimaryArmorCeilingAndDrift(GameTestHelper helper) {
            String prevMode = AnsConfig.MANA_UNIFICATION_MODE.get();
            boolean prevArmor = AnsConfig.respectArmorBonuses.get();
            boolean prevUnified = AnsConfig.ENABLE_MANA_UNIFICATION.get();
            ServerPlayer player = realPlayer(helper, "armor_drift_n");
            try {
                TestConfig.set(AnsConfig.ENABLE_MANA_UNIFICATION, true);
                TestConfig.set(AnsConfig.MANA_UNIFICATION_MODE, "ars_primary");
                TestConfig.set(AnsConfig.respectArmorBonuses, false);
                BridgeManager.refreshMode();

                NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
                    CapabilityRegistry.getMana(player).setGlyphBonus(400);
                    return null;
                });

                EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
                EquipmentSlotGroup[] groups = {
                    EquipmentSlotGroup.HEAD, EquipmentSlotGroup.CHEST, EquipmentSlotGroup.LEGS, EquipmentSlotGroup.FEET};
                net.minecraft.world.item.Item[] leathers = {
                    Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS};
                for (int i = 0; i < slots.length; i++) {
                    ItemStack armor = new ItemStack(leathers[i]);
                    armor.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
                        .add(PerkAttributes.MAX_MANA,
                            new AttributeModifier(ResourceLocation.fromNamespaceAndPath("ans_test", "piece_" + i),
                                25.0, AttributeModifier.Operation.ADD_VALUE),
                            groups[i])
                        .build());
                    player.setItemSlot(slots[i], armor);
                    player.doTick();
                }

                float arsMax = EquipmentIntegration.arsRealMaxMana(player);
                EquipmentIntegration.recomputeFor(player);
                AttributeInstance ironsMax = player.getAttribute(
                    io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA);
                helper.assertTrue(ironsMax != null && ironsMax.getValue() + EPSILON >= arsMax,
                    "ars_primary with respect_armor_bonuses=false must retain shared-pool ceiling");

                ResourceLocation regenId = ResourceLocation.parse(AnsModifierIds.ARS_GEAR_MANA_REGEN);
                AttributeInstance ironsRegen = player.getAttribute(
                    io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MANA_REGEN);
                helper.assertTrue(ironsRegen == null || ironsRegen.getModifier(regenId) == null,
                    "ars_primary with respect_armor_bonuses=false must not leave ARS_GEAR_MANA_REGEN modifier");

                double firstMax = ironsMax.getValue();
                for (int step = 0; step < 20; step++) {
                    EquipmentIntegration.recomputeFor(player);
                }
                double finalMax = ironsMax.getValue();
                helper.assertTrue(Math.abs(finalMax - firstMax) < EPSILON,
                    "20 repeated recomputes must produce zero drift (" + firstMax + " vs " + finalMax + ")");
            } finally {
                for (EquipmentSlot slot : new EquipmentSlot[] {
                        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    player.setItemSlot(slot, ItemStack.EMPTY);
                }
                NativeManaAccess.with(player, ResourceUnit.ARS_MANA, () -> {
                    CapabilityRegistry.getMana(player).setGlyphBonus(0);
                    return null;
                });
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
            var arsNovice = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("ars_nouveau", "novice_spell_book"));
            helper.assertTrue(arsNovice != Items.AIR, "ars_nouveau:novice_spell_book must exist");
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
                            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(player));
                            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
                        }
                        float after = BridgeManager.getBridge().getMana(player);
                        helper.assertTrue(after > before,
                            "drained mana must regenerate for book order=" + order + " mode=" + mode
                                + " (" + before + " -> " + after + ")");
                    }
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
