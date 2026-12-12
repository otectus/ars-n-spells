package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.mojang.authlib.GameProfile;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.casting.PaymentTimeline;
import com.otectus.arsnspells.compat.ChronomancyCompat;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for Iron's Spells 'n Spellbooks: Chronomancy.
 * Tests Stasis -> Clock Hand combo, overlapping fields -> Paradox, Chrono Double non-fake-player echo replay,
 * World Stop + Rift Heart + mana regen freeze, and restricted spell enforcement.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class ChronomancyGameTests {
    static final String MODID = "chronomancy";
    private static final String BATCH = "ans_chronomancy";

    private ChronomancyGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("temporal_stasis_beam")) == null) {
            helper.fail("Chronomancy is loaded, but bundled catalog chronomancy did not activate "
                + "(check ars_n_spells/bundled_catalogs/chronomancy.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    private static ServerPlayer realPlayer(GameTestHelper helper, String name) {
        ServerPlayer player = TestPlayers.get(helper.getLevel(),
            new GameProfile(UUID.nameUUIDFromBytes(("ans_chrono_" + name).getBytes()), "c_" + name));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 2.0, 2.5)));
        ImportedGlyphGameTests.fund(player);
        PaymentTimeline.enableForTesting(true);
        PaymentTimeline.clear(player.getUUID());
        return player;
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void chronomancyLoaded_stasisToClockHandCombo(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = realPlayer(helper, "stasis");
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ImportedGlyphKey beamKey = new ImportedGlyphKey(id("temporal_stasis_beam"), 1);

        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("temporal_stasis_beam"), 1), 1,
            GlyphBehavior.current().variant(beamKey).pressGems());
        GlyphPressGameTests.fillSource(press, 8000);
        var plan = press.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.OK, "Temporal Stasis Beam I plans cleanly: " + plan.reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        Pig stasisTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig plainTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 4.2));
        MobEffect stasisEffect = BuiltInRegistries.MOB_EFFECT.get(id("temporal_stasis"));
        Item clockHand = BuiltInRegistries.ITEM.get(id("clock_hand"));
        helper.assertTrue(stasisEffect != null && clockHand != Items.AIR, "temporal_stasis and clock_hand registered");

        float[] combat = new float[2];
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(beamKey).getGlyph()), "Temporal Stasis Beam I crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                helper.assertTrue(cap.knowsGlyph(glyph("temporal_stasis_beam", 1)), "player learns Temporal Stasis Beam I");

                player.moveTo(stasisTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, stasisTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("temporal_stasis_beam", 1)));
            })
            .thenExecuteAfter(10, () -> {
                var stasisHolder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(stasisEffect);
                helper.assertTrue(stasisTarget.hasEffect(stasisHolder), "Temporal Stasis Beam applies temporal_stasis to target");
                helper.assertTrue(!plainTarget.hasEffect(stasisHolder), "untargeted pig is not in temporal_stasis");

                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(clockHand));
                DamageSource src = helper.getLevel().damageSources().playerAttack(player);
                float plainBefore = plainTarget.getHealth();
                plainTarget.hurt(src, 6.0f);
                combat[0] = plainBefore - plainTarget.getHealth();

                combat[1] = stasisTarget.getHealth();
                stasisTarget.hurt(src, 6.0f);
                helper.assertTrue(stasisTarget.getHealth() == combat[1],
                    "Temporal Stasis buffers immediate incoming damage");
                helper.assertTrue(!stasisTarget.hasEffect(stasisHolder),
                    "Clock Hand 3x melee strike breaks level-1 Stasis damage cap (" + LoadedCleanup.stasisState(stasisTarget) + ")");
            })
            .thenExecuteAfter(2, () -> {
                float stasisDelta = combat[1] - stasisTarget.getHealth();
                helper.assertTrue(stasisDelta > combat[0],
                    "Clock Hand melee + Stasis release strikes stasised target harder than plain target ("
                        + stasisDelta + " vs " + combat[0] + ")");
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 250)
    public static void chronomancyLoaded_overlappingFieldsProduceParadoxAndCleanse(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player1 = realPlayer(helper, "paradox1");
        ServerPlayer player2 = realPlayer(helper, "paradox2");
        Pig victim = CastReviewGameTests.sturdyPig(helper, new Vec3(3.5, 2.0, 2.5));
        player1.setShiftKeyDown(false);
        player2.setShiftKeyDown(false);
        ImportedGlyphGameTests.aim(player1, victim.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(player1, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("time_dilation_field", 1)));

        helper.startSequence()
            .thenExecuteAfter(30, () -> {
                ImportedGlyphGameTests.aim(player2, victim.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player2, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("accelerated_zone", 1)));
            })
            .thenWaitUntil(() -> {
                AABB box = new AABB(player1.blockPosition()).inflate(16.0);
                List<Entity> paradox = helper.getLevel().getEntities((Entity) null, box,
                    e -> "chronomancy:time_paradox".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()));
                helper.assertTrue(!paradox.isEmpty(), "overlapping Time Dilation Field + Accelerated Zone creates Time Paradox");
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 250)
    public static void chronomancyLoaded_chronoDoubleReplaysCastWithoutFakePlayer(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = realPlayer(helper, "double");
        helper.assertTrue(!player.isFakePlayer(), "Chrono Double requires a non-fake ServerPlayer");
        LoadedCleanup.setListed(helper, player, true);
        Pig target = CastReviewGameTests.sturdyPig(helper, new Vec3(3.3, 2.0, 2.5));
        float hpBefore = target.getHealth();

        ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("chrono_double", 1)));
        AABB aroundPlayer = new AABB(player.blockPosition()).inflate(10.0);

        helper.startSequence()
            .thenWaitUntil(() -> {
                List<Entity> doubles = helper.getLevel().getEntities((Entity) null, aroundPlayer,
                    e -> "chronomancy:chrono_double".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()));
                helper.assertTrue(!doubles.isEmpty(), "Chrono Double spawns for caster");
            })
            .thenExecute(() -> {
                // Firebolt imported glyph cast while ChronoDoubleEntity is active and listed in PlayerList
                ImportedGlyphGameTests.aim(player, target.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE,
                    ImportedGlyphGameTests.glyph("firebolt", 1)));
                long boltCount = helper.getLevel().getEntities((Entity) null, aroundPlayer.inflate(10.0),
                    e -> "irons_spellbooks:firebolt".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())).size();
                helper.assertTrue(boltCount >= 2,
                    "Chrono Double + eligible firebolt cast produces original + echoed firebolt projectiles (count=" + boltCount + ")");
            })
            .thenExecuteAfter(20, () -> {
                helper.assertTrue(target.getHealth() < hpBefore, "Chrono Double echo/cast damaged target");
                LoadedCleanup.removeDoubleFor(player.getUUID());
                LoadedCleanup.setListed(helper, player, false);
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 300)
    public static void chronomancyLoaded_worldStopRiftHeartFreezeAndCleanup(GameTestHelper helper) {
        if (skip(helper)) return;
        // 1. Restricted upstream spells register zero player glyphs and refuse at Press
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        GlyphPressBlockEntity restrictPress = GlyphPressGameTests.press(helper);
        GlyphPressGameTests.load(restrictPress, IronGlyphBridges.get().scrollStack(id("schrodinger_box"), 1), 1, 10);
        GlyphPressGameTests.fillSource(restrictPress, 10000);
        for (String restricted : List.of("schrodinger_box", "spatial_cut")) {
            ResourceLocation spellId = id(restricted);
            helper.assertTrue(catalog.entry(spellId) == null && catalog.restricted(spellId) != null,
                restricted + " is restricted with zero player glyphs");
            ServerPlayer player = GlyphPressGameTests.player(helper, "chr_rest_" + restricted);
            restrictPress.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, IronGlyphBridges.get().scrollStack(spellId, 1));
            var plan = restrictPress.plan(player);
            helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
                restricted + " refuses with RESTRICTED_UPSTREAM: " + plan.reason());
        }

        // 2. World Stop + Rift Heart exemption + mana regen freeze + cleanup
        ServerPlayer caster = realPlayer(helper, "ws_caster");
        ServerPlayer frozen = realPlayer(helper, "ws_frozen");
        ServerPlayer riftPlayer = realPlayer(helper, "ws_rift");
        Item riftHeart = BuiltInRegistries.ITEM.get(id("rift_heart"));
        helper.assertTrue(riftHeart != Items.AIR, "chronomancy:rift_heart registered");

        LoadedCleanup.setRiftHeart(caster, new ItemStack(riftHeart));
        LoadedCleanup.setRiftHeart(riftPlayer, new ItemStack(riftHeart));
        LoadedCleanup.setListed(helper, caster, true);
        LoadedCleanup.setListed(helper, frozen, true);
        LoadedCleanup.setListed(helper, riftPlayer, true);

        WorldStopProbe probe = new WorldStopProbe(helper, caster, frozen, riftPlayer);
        NeoForge.EVENT_BUS.register(probe);

        ImportedGlyphGameTests.cast(caster, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("the_world_stop", 1)));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(probe.done, "World Stop server-tick probe completed"))
            .thenExecuteAfter(5, () -> {
                probe.cleanup();
                if (probe.failure != null) {
                    if (probe.failure instanceof RuntimeException re) throw re;
                    if (probe.failure instanceof Error err) throw err;
                    throw new RuntimeException(probe.failure);
                }
                helper.assertTrue(!ChronomancyCompat.isManaRegenFrozen(frozen),
                    "mana regeneration freeze clears cleanly when World Stop ends");
            })
            .thenSucceed();
    }

    public static final class WorldStopProbe {
        private final GameTestHelper helper;
        private final ServerPlayer caster;
        private final ServerPlayer frozen;
        private final ServerPlayer riftPlayer;
        private int waitTicks;
        private int activeTicks;
        volatile boolean done;
        volatile Throwable failure;
        private boolean cleaned;

        WorldStopProbe(GameTestHelper helper, ServerPlayer caster, ServerPlayer frozen, ServerPlayer riftPlayer) {
            this.helper = helper;
            this.caster = caster;
            this.frozen = frozen;
            this.riftPlayer = riftPlayer;
        }

        @SubscribeEvent
        public void onServerTick(ServerTickEvent.Post event) {
            if (done) return;
            if (!LoadedCleanup.isWorldStopActive()) {
                if (++waitTicks > 80) {
                    failure = new IllegalStateException("The World Stop did not activate within 80 server ticks");
                    done = true;
                    cleanup();
                }
                return;
            }
            if (++activeTicks < 3) return;
            done = true;
            try {
                LoadedCleanup.enlistWithRiftHeart(helper, riftPlayer, caster, frozen);
                helper.assertTrue(ChronomancyCompat.isManaRegenFrozen(frozen),
                    "other players have ANS mana regeneration frozen during The World Stop");
                helper.assertTrue(!ChronomancyCompat.isManaRegenFrozen(caster),
                    "World Stop caster keeps mana regeneration active");
                helper.assertTrue(!ChronomancyCompat.isManaRegenFrozen(riftPlayer),
                    "Rift Heart wearer enlisted in World Stop keeps mana regeneration active");
            } catch (Throwable t) {
                failure = t;
            } finally {
                cleanup();
            }
        }

        void cleanup() {
            if (cleaned) return;
            cleaned = true;
            NeoForge.EVENT_BUS.unregister(this);
            LoadedCleanup.endWorldStopIfActive();
            LoadedCleanup.setListed(helper, caster, false);
            LoadedCleanup.setListed(helper, frozen, false);
            LoadedCleanup.setListed(helper, riftPlayer, false);
            LoadedCleanup.setRiftHeart(caster, ItemStack.EMPTY);
            LoadedCleanup.setRiftHeart(riftPlayer, ItemStack.EMPTY);
        }
    }

    private static final class LoadedCleanup {
        @SuppressWarnings("unchecked")
        static void setListed(GameTestHelper helper, ServerPlayer player, boolean add) {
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

        static void setRiftHeart(ServerPlayer player, ItemStack stack) {
            top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).ifPresent(inv -> {
                for (var handler : inv.getCurios().values()) {
                    if (handler.getStacks().getSlots() > 0) {
                        handler.getStacks().setStackInSlot(0, stack.copy());
                        break;
                    }
                }
            });
        }

        static void removeDoubleFor(UUID owner) {
            try {
                Class<?> mgr = Class.forName("com.chronomancy.temporal.chronodouble.ChronoDoubleManager");
                Method m = mgr.getDeclaredMethod("removeFor", UUID.class);
                m.setAccessible(true);
                m.invoke(null, owner);
            } catch (ReflectiveOperationException ignored) {
            }
        }

        static void enlistWithRiftHeart(GameTestHelper helper, ServerPlayer candidate, ServerPlayer caster, ServerPlayer nonWearer) {
            try {
                Class<?> cls = Class.forName("com.chronomancy.temporal.worldstop.GlobalTimeStopManager");
                helper.assertTrue((Boolean) cls.getMethod("isActive").invoke(null), "The World Stop is active");
                Method tryEnlist = cls.getDeclaredMethod("tryEnlistLate", ServerPlayer.class);
                tryEnlist.setAccessible(true);
                tryEnlist.invoke(null, candidate);
                Method isMover = cls.getMethod("isMover", Entity.class);
                if (!(Boolean) isMover.invoke(null, candidate)) {
                    Method canJoin = cls.getDeclaredMethod("canJoinTrial", ServerPlayer.class, ServerPlayer.class);
                    canJoin.setAccessible(true);
                    helper.assertTrue((Boolean) canJoin.invoke(null, candidate, caster),
                        "Rift Heart wearer passes Chronomancy canJoinTrial");
                    helper.assertTrue(!(Boolean) canJoin.invoke(null, nonWearer, caster),
                        "Player without Rift Heart fails Chronomancy canJoinTrial");
                    Method enlist = cls.getDeclaredMethod("enlist", ServerPlayer.class);
                    enlist.setAccessible(true);
                    enlist.invoke(null, candidate);
                }
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("GlobalTimeStopManager enlistment failed", error);
            }
        }

        static String stasisState(net.minecraft.world.entity.LivingEntity entity) {
            try {
                Class<?> cls = Class.forName("com.chronomancy.effect.TemporalStasisEvents");
                float acc = (Float) cls.getMethod("getAccumulatedDamage", net.minecraft.world.entity.LivingEntity.class).invoke(null, entity);
                float cap = (Float) cls.getMethod("getDamageCap", net.minecraft.world.entity.LivingEntity.class).invoke(null, entity);
                return "acc=" + acc + " cap=" + cap;
            } catch (ReflectiveOperationException error) {
                return "unavailable";
            }
        }

        static boolean isWorldStopActive() {
            try {
                Class<?> cls = Class.forName("com.chronomancy.temporal.worldstop.GlobalTimeStopManager");
                return (Boolean) cls.getMethod("isActive").invoke(null);
            } catch (ReflectiveOperationException error) {
                return false;
            }
        }

        static void endWorldStopIfActive() {
            try {
                Class<?> cls = Class.forName("com.chronomancy.temporal.worldstop.GlobalTimeStopManager");
                if ((Boolean) cls.getMethod("isActive").invoke(null)) {
                    cls.getMethod("end", String.class).invoke(null, "gametest");
                }
            } catch (ReflectiveOperationException ignored) {
                // Chronomancy absent or API changed.
            }
        }
    }
}
