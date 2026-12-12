package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistrar;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for Dark Doppelganger ({@code darkdoppelganger}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class DarkDoppelgangerGameTests {
    static final String MODID = "darkdoppelganger";
    private static final String BATCH = "ans_darkdoppelganger";

    private DarkDoppelgangerGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().levelsOf(id("summon_doppel_minion")).isEmpty()) {
            helper.fail("Dark Doppelganger is loaded, but bundled catalog darkdoppelganger did not activate "
                + "(check ars_n_spells/bundled_catalogs/darkdoppelganger.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistrar.part(new ImportedGlyphKey(id(spell), level))
            .orElseThrow(() -> new IllegalStateException("missing glyph " + spell + " " + level));
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void darkDoppelgangerLoaded_summonMinionAndPortalSurvivalFlow(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "dd_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("darkdoppelganger:summon_doppel_minion", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(10));
        press.addSource(10000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "darkdoppelganger:summon_doppel_minion", 1),
            "Summon Doppel Minion I plans cleanly: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "press starts");

        Item ring = ForgeRegistries.ITEMS.getValue(id("doppelganger_ring"));
        Item neck = ForgeRegistries.ITEMS.getValue(id("elder_necklace"));
        Item summonScroll = ForgeRegistries.ITEMS.getValue(id("summon_scroll"));
        helper.assertTrue(ring != null && neck != null && summonScroll != null, "Dark Doppelganger gear & summon_scroll registered");

        Vec3 minionSpot = helper.absoluteVec(new Vec3(3.5, 2.0, 3.8));
        ServerPlayer portalPlayer = CastPolicyGameTests.caster(helper, "dd_portal");

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "darkdoppelganger:summon_doppel_minion", 1), "Summon Doppel Minion I crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(glyph("summon_doppel_minion", 1)), "player learns Summon Doppel Minion I");

                setListed(helper, player, true);
                player.moveTo(minionSpot.subtract(1.5, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, minionSpot.subtract(0.0, 0.2, 0.0));
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, glyph("summon_doppel_minion", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(player);

                portalPlayer.moveTo(helper.absoluteVec(new Vec3(2.0, 2.0, 0.8)));
                TouchRegressionGameTests.aimAt(portalPlayer, helper.absoluteVec(new Vec3(3.5, 1.8, 0.8)));
                ImportedGlyphGameTests.cast(helper, portalPlayer, new Spell(MethodTouch.INSTANCE, glyph("doppel_portal", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(portalPlayer);
            })
            .thenExecuteAfter(10, () -> {
                List<Mob> minions;
                try {
                    minions = helper.getLevel().getEntitiesOfClass(Mob.class,
                        new AABB(minionSpot, minionSpot).inflate(12.0),
                        m -> "darkdoppelganger:dark_doppelganger_minion".equals(ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).toString()));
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
                helper.succeed();
            })
            .thenSucceed();
    }

    @SuppressWarnings("unchecked")
    private static void setListed(GameTestHelper helper, ServerPlayer player, boolean add) {
        try {
            PlayerList list = helper.getLevel().getServer().getPlayerList();
            Field uuidField;
            try {
                uuidField = PlayerList.class.getDeclaredField("playersByUUID");
            } catch (NoSuchFieldException ignored) {
                uuidField = PlayerList.class.getDeclaredField("f_11197_");
            }
            uuidField.setAccessible(true);
            Map<UUID, ServerPlayer> byUuid = (Map<UUID, ServerPlayer>) uuidField.get(list);
            Field listField;
            try {
                listField = PlayerList.class.getDeclaredField("players");
            } catch (NoSuchFieldException ignored) {
                listField = PlayerList.class.getDeclaredField("f_11196_");
            }
            listField.setAccessible(true);
            List<ServerPlayer> players = (List<ServerPlayer>) listField.get(list);
            if (add) {
                byUuid.put(player.getUUID(), player);
                if (!players.contains(player)) players.add(player);
            } else {
                byUuid.remove(player.getUUID());
                players.remove(player);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("PlayerList mutation failed in GameTest", error);
        }
    }
}
