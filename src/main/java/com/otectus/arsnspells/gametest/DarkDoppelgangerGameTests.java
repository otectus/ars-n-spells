package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistration;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.network.GlyphPressActionPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for Dark Doppelganger ({@code darkdoppelganger}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class DarkDoppelgangerGameTests {
    static final String MODID = "darkdoppelganger";
    private static final String BATCH = "ans_darkdoppelganger";

    private DarkDoppelgangerGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("summon_doppel_minion")) == null) {
            helper.fail("Dark Doppelganger is loaded, but bundled catalog darkdoppelganger did not activate "
                + "(check ars_n_spells/bundled_catalogs/darkdoppelganger.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void darkDoppelgangerLoaded_summonMinionAndPortalSurvivalFlow(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastReviewGameTests.caster(helper, "dd_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ImportedGlyphKey summonKey = new ImportedGlyphKey(id("summon_doppel_minion"), 1);

        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("summon_doppel_minion"), 1), 1,
            GlyphBehavior.current().variant(summonKey).pressGems());
        GlyphPressGameTests.fillSource(press, 10000);
        var plan = press.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.OK, "Summon Doppel Minion I plans cleanly: " + plan.reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        Item ring = BuiltInRegistries.ITEM.get(id("doppelganger_ring"));
        Item neck = BuiltInRegistries.ITEM.get(id("elder_necklace"));
        Item summonScroll = BuiltInRegistries.ITEM.get(id("summon_scroll"));
        helper.assertTrue(ring != Items.AIR && neck != Items.AIR && summonScroll != Items.AIR,
            "Dark Doppelganger gear & summon_scroll registered");

        Vec3 minionSpot = helper.absoluteVec(new Vec3(3.5, 2.0, 3.8));
        ServerPlayer portalPlayer = CastReviewGameTests.caster(helper, "dd_portal");

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(summonKey).getGlyph()), "Summon Doppel Minion I crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                helper.assertTrue(cap.knowsGlyph(glyph("summon_doppel_minion", 1)), "player learns Summon Doppel Minion I");

                setListed(helper, player, true);
                player.moveTo(minionSpot.subtract(1.5, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, minionSpot.subtract(0.0, 0.2, 0.0));
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("summon_doppel_minion", 1)));

                portalPlayer.moveTo(helper.absoluteVec(new Vec3(2.0, 2.0, 0.8)));
                ImportedGlyphGameTests.aim(portalPlayer, helper.absoluteVec(new Vec3(3.5, 1.8, 0.8)));
                ImportedGlyphGameTests.cast(portalPlayer, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("doppel_portal", 1)));
            })
            .thenExecuteAfter(60, () -> {
                List<Mob> minions;
                try {
                    minions = helper.getLevel().getEntitiesOfClass(Mob.class,
                        new AABB(minionSpot, minionSpot).inflate(12.0),
                        m -> "darkdoppelganger:dark_doppelganger_minion".equals(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()));
                } finally {
                    setListed(helper, player, false);
                }
                boolean hasMinions = !minions.isEmpty();
                boolean safeTarget = minions.stream().allMatch(m -> m.getTarget() != player);
                minions.forEach(Mob::discard);
                helper.assertTrue(hasMinions, "Summon Doppel Minion spawns Dark Doppelganger Minion");
                helper.assertTrue(safeTarget, "Doppel minion never targets caster");
                helper.assertTrue(!portalPlayer.getPersistentData().contains("dd_doppel_portal"),
                    "Doppel Portal completion cleans up dd_doppel_portal persistent tag");
            })
            .thenSucceed();
    }

    @SuppressWarnings("unchecked")
    private static void setListed(GameTestHelper helper, ServerPlayer player, boolean add) {
        try {
            PlayerList list = helper.getLevel().getServer().getPlayerList();
            Field uuidField = PlayerList.class.getDeclaredField("playersByUUID");
            uuidField.setAccessible(true);
            Map<UUID, ServerPlayer> byUuid = (Map<UUID, ServerPlayer>) uuidField.get(list);
            if (add) {
                byUuid.put(player.getUUID(), player);
            } else {
                byUuid.remove(player.getUUID());
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("PlayerList mutation failed in GameTest", error);
        }
    }
}
