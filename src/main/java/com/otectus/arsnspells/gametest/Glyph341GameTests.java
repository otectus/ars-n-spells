package com.otectus.arsnspells.gametest;

import com.google.gson.JsonParser;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellCaster;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectLight;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.block.SpellLoomBlockEntity;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.glyph.GlyphAdmission;
import com.otectus.arsnspells.glyph.GlyphAvailability;
import com.otectus.arsnspells.glyph.GlyphSessions;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphDefinition;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.RegistrationOrderProbe;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.recipe.GlyphMappingSnapshot;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.inscription.LoomInscription;
import com.otectus.arsnspells.registry.ModBlocksRegistry;
import com.otectus.arsnspells.registry.ModItemsRegistry;
import com.otectus.arsnspells.rituals.InscriptionInputs;
import com.otectus.arsnspells.rituals.RitualFeedback;
import com.otectus.arsnspells.rituals.SpellUninscriptionRitual;
import com.otectus.arsnspells.rituals.SpellbookBindingRitual;
import com.otectus.arsnspells.spell.ArsSpellExportUtil;
import com.otectus.arsnspells.spell.CrossCastNbt;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.spell.IronsSpellbookBinder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

import java.util.List;

/**
 * 3.4.1 behaviour, observed in a loaded world: zero and custom Press catalysts, one revalidation
 * per behaviour generation, restored jobs waiting for Iron's configuration, Source conservation,
 * uninscription of a real bound book through the brazier, the level and payment contracts, live
 * maximum changes, session cleanup, and the registry fill order behind the early identity catalog.
 *
 * <p>Tests that publish behaviour, change Iron's configuration or the readiness flag own batches:
 * those are globals every press and cast in the run would see.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class Glyph341GameTests {
    /** One batch per behaviour-publishing test: a published snapshot replaces the global one for every job in the run. */
    private static final String ZERO_BATCH = "ans_341_press_zero";
    private static final String CUSTOM_BATCH = "ans_341_press_custom";
    private static final String REVALIDATION_BATCH = "ans_341_press_revalidation";
    private static final String CONFIG_BATCH = "ans_341_irons_config";
    private static final String READINESS_BATCH = "ans_341_readiness";
    private static final String SCHOOL_BATCH = "ans_341_irons_school";
    private static final String FIREBOLT = "irons_spellbooks:firebolt";
    private static final String HEAL = "irons_spellbooks:heal";

    private Glyph341GameTests() {}

    // ---- D1 zero catalyst --------------------------------------------------------------------

    @GameTest(template = "platform", batch = ZERO_BATCH, timeoutTicks = 300)
    public static void ironsLoaded_press_zeroCatalystConversionCompletesWithAnEmptySlot(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphMappingSnapshot original = GlyphMappingSnapshot.current();
        publish("{\"schema_version\":2,\"spell\":\"irons_spellbooks:firebolt\",\"levels\":{\"1\":{\"catalyst\":{\"count\":0}}}}");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        ServerPlayer player = GlyphPressGameTests.player(helper, "press_zero_cat");
        helper.assertTrue(press.getItems().insertItem(GlyphPressBlockEntity.SLOT_SCROLL, GlyphPressGameTests.scroll(FIREBOLT, 1), false).isEmpty(), "scroll in");
        helper.assertTrue(press.getItems().insertItem(GlyphPressBlockEntity.SLOT_PLATE, GlyphPressGameTests.plates(1), false).isEmpty(), "plate in");
        press.addSource(500);
        GlyphPressPlan plan = press.plan(player);
        if (!plan.ok() || plan.terms().catalystCount() != 0) {
            GlyphMappingSnapshot.publish(original);
            helper.fail("a zero-catalyst conversion with an empty catalyst slot must plan, got " + plan.reason() + " " + plan.terms());
            return;
        }
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        helper.succeedWhen(() -> {
            try {
                helper.assertTrue(!press.working(), "still engraving: " + press.describe());
                helper.assertTrue(GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT), FIREBOLT, 1),
                    "exactly Firebolt I comes out");
                helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_CATALYST).isEmpty(), "nothing was needed or consumed");
                helper.assertTrue(press.getSource() == 0 && press.reservedSource() == 0, "500 Source spent: " + press.describe());
            } finally {
                if (!press.working()) GlyphMappingSnapshot.publish(original);
            }
        });
    }

    @GameTest(template = "platform")
    public static void ironsLoaded_press_positiveCatalystWithAnEmptySlotRefusesAndMovesNothing(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        ServerPlayer player = GlyphPressGameTests.player(helper, "press_pos_cat");
        press.getItems().insertItem(GlyphPressBlockEntity.SLOT_SCROLL, GlyphPressGameTests.scroll(FIREBOLT, 1), false);
        press.getItems().insertItem(GlyphPressBlockEntity.SLOT_PLATE, GlyphPressGameTests.plates(1), false);
        press.addSource(500);
        String before = GlyphPressGameTests.snapshot(press);
        helper.assertTrue(GlyphPressPlan.Reason.NEEDS_CATALYST.code().equals(press.start(player)), "one gem is required by default");
        helper.assertTrue(before.equals(GlyphPressGameTests.snapshot(press)), "a refusal moves nothing");
        press.getItems().insertItem(GlyphPressBlockEntity.SLOT_CATALYST, new ItemStack(Items.OAK_PLANKS, 4), false);
        helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_CATALYST).isEmpty(),
            "an item of no configured catalyst tag is not admitted");
        helper.succeed();
    }

    // ---- D2 custom catalyst tag --------------------------------------------------------------

    @GameTest(template = "platform", batch = CUSTOM_BATCH, timeoutTicks = 300)
    public static void ironsLoaded_press_customCatalystTagIsAdmittedByClickShiftAndHoppers(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphMappingSnapshot original = GlyphMappingSnapshot.current();
        publish("{\"schema_version\":2,\"spell\":\"irons_spellbooks:firebolt\",\"defaults\":{\"catalyst\":{\"tag\":\"minecraft:planks\",\"count\":2}}}");
        try {
            GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
            ItemStack planks = new ItemStack(Items.OAK_PLANKS, 3);
            helper.assertTrue(GlyphPressBlockEntity.accepts(GlyphPressBlockEntity.SLOT_CATALYST, planks), "the slot rule admits the configured tag");
            IItemHandler side = press.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
            ItemStack simulated = side.insertItem(GlyphPressBlockEntity.SLOT_CATALYST, planks.copy(), true);
            helper.assertTrue(simulated.isEmpty() && press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_CATALYST).isEmpty(),
                "a simulated hopper insert is accepted and changes nothing");
            helper.assertTrue(side.insertItem(GlyphPressBlockEntity.SLOT_CATALYST, planks.copy(), false).isEmpty(), "a hopper inserts it");
            helper.assertTrue(GlyphPressGameTests.count(press, GlyphPressBlockEntity.SLOT_CATALYST) == 3, "three planks in the slot");
            press.getItems().insertItem(GlyphPressBlockEntity.SLOT_SCROLL, GlyphPressGameTests.scroll(FIREBOLT, 1), false);
            press.getItems().insertItem(GlyphPressBlockEntity.SLOT_PLATE, GlyphPressGameTests.plates(1), false);
            press.addSource(500);
            ServerPlayer player = GlyphPressGameTests.player(helper, "press_custom_cat");
            GlyphPressPlan plan = press.plan(player);
            helper.assertTrue(plan.ok() && plan.terms().catalystCount() == 2
                    && plan.terms().catalystTag().equals(new ResourceLocation("minecraft", "planks")),
                "the conversion plans on the custom tag: " + plan.reason() + " " + plan.terms());
            // Shift-click from a player's inventory goes through the same rule.
            com.otectus.arsnspells.menu.GlyphPressMenu menu = new com.otectus.arsnspells.menu.GlyphPressMenu(1, player.getInventory(), press,
                java.util.UUID.randomUUID());
            player.getInventory().setItem(0, new ItemStack(Items.BIRCH_PLANKS, 1));
            press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_CATALYST, ItemStack.EMPTY);
            int hotbar = GlyphPressBlockEntity.SLOT_COUNT + 27;
            menu.quickMoveStack(player, hotbar);
            helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_CATALYST).is(Items.BIRCH_PLANKS),
                "shift-click moves a custom-tag catalyst into the press");
        } finally {
            GlyphMappingSnapshot.publish(original);
        }
        helper.succeed();
    }

    // ---- D3 one revalidation per generation ---------------------------------------------------

    @GameTest(template = "platform", batch = REVALIDATION_BATCH, timeoutTicks = 300)
    public static void ironsLoaded_press_unrelatedReloadRevalidatesOnceAndKeepsTheJob(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphMappingSnapshot original = GlyphMappingSnapshot.current();
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        ServerPlayer player = GlyphPressGameTests.player(helper, "press_reval");
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll(FIREBOLT, 1), GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(1));
        press.addSource(500);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        int[] before = {0};
        helper.startSequence()
            .thenExecuteAfter(2, () -> {
                before[0] = press.revalidationCount();
                publish("{\"schema_version\":2,\"type\":\"ars_n_spells:policy\",\"deny_spells\":[\"irons_spellbooks:heal\"]}");
            })
            .thenExecuteAfter(10, () -> {
                try {
                    helper.assertTrue(press.working(), "an unrelated reload leaves the job running: " + press.describe());
                    helper.assertTrue(press.revalidationCount() == before[0] + 1,
                        "it is revalidated exactly once for the new generation, not every tick: " + (press.revalidationCount() - before[0]));
                } finally {
                    GlyphMappingSnapshot.publish(original);
                }
            })
            .thenExecuteAfter(2, () -> helper.assertTrue(press.working(), "restoring the original behaviour leaves it running too"))
            .thenSucceed();
    }

    // ---- D4 restored job waits for Iron's configuration ---------------------------------------

    @GameTest(template = "platform", batch = READINESS_BATCH, timeoutTicks = 400)
    public static void ironsLoaded_press_restoredJobWaitsForIronsConfigurationThenCompletes(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        ServerPlayer player = GlyphPressGameTests.player(helper, "press_ready");
        // Firebolt IV: a level Iron's built-in fallbacks (maximum 1) would wrongly call invalid.
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll(FIREBOLT, 4), GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(2));
        press.addSource(1500);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start: " + press.plan(player).reason());
        CompoundTag saved = press.saveWithFullMetadata();
        int[] progress = {0};
        helper.startSequence()
            .thenExecute(() -> {
                GlyphBehavior.ironsConfigReadyForTesting(false);
                press.load(saved);
                progress[0] = press.progress();
            })
            .thenExecuteAfter(20, () -> {
                try {
                    helper.assertTrue(press.working() && press.pause() == GlyphPressBlockEntity.Pause.AWAITING_CONFIG,
                        "before Iron's configuration is built the restored job waits, it is not cancelled: " + press.describe());
                    helper.assertTrue(press.progress() == progress[0] && press.reservedSource() == 1500,
                        "and it neither advances nor gives up its reservation: " + press.describe());
                } finally {
                    GlyphBehavior.ironsConfigReadyForTesting(true);
                }
            })
            .thenWaitUntil(() -> helper.assertTrue(!press.working(), "the job resumes and completes once configuration is ready: " + press.describe()))
            .thenExecute(() -> helper.assertTrue(GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT), FIREBOLT, 4),
                "exactly Firebolt IV, the scroll's level"))
            .thenSucceed();
    }

    // ---- D5 Source conservation ---------------------------------------------------------------

    @GameTest(template = "platform", batch = READINESS_BATCH)
    public static void ironsLoaded_press_refillThenCancelReturnsTheReservationInFull(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        ServerPlayer player = GlyphPressGameTests.player(helper, "press_refill");
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll(FIREBOLT, 4), GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(2));
        press.addSource(300);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        helper.assertTrue(press.reservedSource() == 300 && press.getSource() == 0, "300 reserved toward 1500: " + press.describe());
        int capacity = press.capacity();
        press.addSource(1_000_000);
        helper.assertTrue(press.getSource() + press.reservedSource() == capacity, "intake stops at the capacity counting the reservation: "
            + press.describe());
        helper.assertTrue(!press.canAcceptSource() && press.getMaxSource() >= press.getSource(), "a full press accepts nothing and never reports a negative room");
        int total = press.getSource() + press.reservedSource();
        press.cancel("test");
        helper.assertTrue(press.getSource() == total, "the cancelled reservation returns in full, nothing clamped away: " + press.describe());
        helper.assertTrue(press.getMaxSource() >= press.getSource(), "Ars sizes a push as max - held; it must not go negative");
        helper.succeed();
    }

    @GameTest(template = "platform")
    public static void press_aMalformedSavedJobReturnsOnlyAValidatedReservation(GameTestHelper helper) {
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        CompoundTag valid = new CompoundTag();
        valid.putInt("schema", GlyphPressBlockEntity.SCHEMA_VERSION);
        valid.putInt("source", 100);
        CompoundTag job = new CompoundTag();
        job.putInt("source_cost", 1500);
        job.putInt("reserved_source", 700);
        job.putString("pause", "NOT_A_PAUSE");
        valid.put("job", job);
        press.load(valid);
        helper.assertTrue(!press.working() && press.getSource() == 800, "an unreadable job is cancelled and its validated 700 returned: " + press.describe());
        CompoundTag forged = valid.copy();
        forged.getCompound("job").putInt("reserved_source", 99_999);
        press.load(forged);
        helper.assertTrue(press.getSource() == 100, "a reservation above its own cost is not trusted, so nothing is minted: " + press.describe());
        CompoundTag huge = valid.copy();
        huge.putInt("source", Integer.MAX_VALUE);
        huge.remove("job");
        press.load(huge);
        helper.assertTrue(press.getSource() <= 200_000, "a corrupt buffer is bounded: " + press.describe());
        helper.succeed();
    }

    // ---- E uninscription of a real bound book --------------------------------------------------

    /**
     * Issue #14: a book bound through the normal workflow (the binding ritual, twice, onto a book
     * that also holds native spells) is uninscribed by the real brazier ritual: every ANS
     * inscription and proxy slot goes, the native spells, name and capacity stay.
     */
    @GameTest(template = "platform", batch = "ans_rituals_uninscribe_book", timeoutTicks = 600)
    public static void ironsLoaded_uninscription_removesOnlyAnsInscriptionsFromARealBoundBook(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ItemStack book = new ItemStack(CrossCastGameTests.findIronsSpellBook());
        Glyph341IronsSupport.addNativeSpells(book, new String[] {HEAL, FIREBOLT}, new int[] {2, 3});
        book.setHoverName(Component.literal("Grimoire of Tests"));
        List<String> natives = Glyph341IronsSupport.nativeSpells(book);
        int capacity = Glyph341IronsSupport.maxSpellCount(book);
        helper.assertTrue(natives.size() == 2, "fixture: two native spells, got " + natives);
        BlockPos brazierPos = new BlockPos(2, 1, 2);
        ItemEntity[] bookEntity = {null};
        RitualBrazierTile[] tile = {null};
        helper.startSequence()
            .thenExecute(() -> {
                ItemEntity carrier = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 1.5), carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)));
                bookEntity[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), book);
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellbookBindingRitual.REGISTRY_PATH);
                tile[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "uninscribe_bind1"));
                helper.assertTrue(carrier.isAlive(), "fixture: carrier dropped");
            })
            // Each phase waits for its ritual's outcome rather than a fixed delay: a freshly generated world runs slower.
            .thenWaitUntil(() -> helper.assertTrue(CrossCastNbt.countArsEntries(bookEntity[0].getItem().getOrCreateTag()) == 1,
                "first bind: one Ars entry"))
            .thenExecute(() -> {
                RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 1.5), carrier(new Spell(MethodSelf.INSTANCE, EffectLight.INSTANCE)));
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellbookBindingRitual.REGISTRY_PATH);
                tile[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "uninscribe_bind2"));
            })
            .thenWaitUntil(() -> helper.assertTrue(CrossCastNbt.countArsEntries(bookEntity[0].getItem().getOrCreateTag()) == 2,
                "second bind: two Ars entries"))
            .thenExecute(() -> {
                ItemStack bound = bookEntity[0].getItem();
                helper.assertTrue(Glyph341IronsSupport.proxySlots(bound) == 2, "two native proxy slots, got " + Glyph341IronsSupport.proxySlots(bound));
                // The classification that broke issue #14: the bound book is inscribed for uninscription.
                InscriptionInputs inputs = InscriptionInputs.classify(List.of(bookEntity[0]), InscriptionInputs.Operation.UNINSCRIPTION);
                helper.assertTrue(inputs.inscribed.size() == 1 && inputs.sources.isEmpty(),
                    "a bound book is an inscribed item for uninscription, not a spell source");
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "uninscribe_run"));
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "the uninscription ritual finished"))
            .thenExecute(() -> {
                ItemStack cleaned = bookEntity[0].getItem();
                helper.assertTrue(CrossCastNbt.countArsEntries(cleaned.getOrCreateTag()) == 0, "every Ars inscription is removed");
                helper.assertTrue(Glyph341IronsSupport.proxySlots(cleaned) == 0, "every proxy slot is removed");
                helper.assertTrue(Glyph341IronsSupport.nativeSpells(cleaned).equals(natives),
                    "the native spells stay exactly: " + Glyph341IronsSupport.nativeSpells(cleaned) + " vs " + natives);
                helper.assertTrue(Glyph341IronsSupport.maxSpellCount(cleaned) == capacity, "the book's own capacity is restored: "
                    + Glyph341IronsSupport.maxSpellCount(cleaned) + " vs " + capacity);
                helper.assertTrue("Grimoire of Tests".equals(cleaned.getHoverName().getString()), "the custom name stays");
                helper.assertTrue(bookEntity[0].isAlive() && cleaned.getCount() == 1, "the book is the same single item, not consumed");
            })
            .thenSucceed();
    }

    /** An unrelated item in range refuses the uninscription and leaves the bound book unchanged, in either drop order. */
    @GameTest(template = "platform", batch = "ans_rituals_uninscribe_stray", timeoutTicks = 600)
    public static void ironsLoaded_uninscription_strayItemRefusesWithoutMutationInEitherOrder(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ItemStack book = new ItemStack(CrossCastGameTests.findIronsSpellBook());
        Glyph341IronsSupport.addNativeSpells(book, new String[] {HEAL}, new int[] {1});
        ItemStack carrierScroll = carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE));
        helper.assertTrue(com.otectus.arsnspells.spell.IronsBookBindingUtil.extractSingleArsEntry(carrierScroll)
            .map(entry -> com.otectus.arsnspells.spell.IronsBookBindingUtil.appendArsSpellToBook(book, entry)).orElse(false),
            "fixture: the book is bound through the binding utility the ritual uses");
        String before = book.save(new CompoundTag()).toString();
        BlockPos brazierPos = new BlockPos(2, 1, 2);
        ItemEntity[] entities = {null, null};
        RitualBrazierTile[] tile = {null};
        helper.startSequence()
            .thenExecute(() -> {
                // Stray first, book second.
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), new ItemStack(Items.TORCH));
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), book.copy());
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "uninscribe_stray"));
            })
            .thenExecuteAfter(AnsRitualTicks.SETTLE, () -> {})
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "the ritual ran and ended"))
            .thenExecute(() -> {
                assertRefusedUnchanged(helper, tile[0], entities[0], before);
                entities[0].discard();
                entities[1].discard();
                // Book first, stray second.
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), book.copy());
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), new ItemStack(Items.TORCH));
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "uninscribe_stray2"));
            })
            .thenExecuteAfter(AnsRitualTicks.SETTLE, () -> {})
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "the second ritual ran and ended"))
            .thenExecute(() -> assertRefusedUnchanged(helper, tile[0], entities[0], before))
            .thenSucceed();
    }

    private static void assertRefusedUnchanged(GameTestHelper helper, RitualBrazierTile tile, ItemEntity book, String before) {
        helper.assertTrue(tile.ritual == null, "the ritual ran and ended");
        helper.assertTrue(book.isAlive(), "the book is still there");
        helper.assertTrue(before.equals(book.getItem().save(new CompoundTag()).toString()), "a refused ritual changes nothing");
        helper.assertTrue(CrossCastNbt.countArsEntries(book.getItem().getOrCreateTag()) == 1, "the inscription is still there");
    }

    /**
     * Core issue #14 regression: 1 Ars spell, 0 native spells, 0 extra dropped items, bound via
     * Loom + Inscription Table, Spellbook Binding ritual, and /ans bind route; uninscribed through
     * real brazier, persisted across save/load, and reusable for rebinding and casting.
     */
    @GameTest(template = "platform", batch = "ans_rituals_uninscribe_single", timeoutTicks = 800)
    public static void ironsLoaded_uninscription_singleArsSpellZeroNativesAllRoutesAndRebindCast(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        // 1. Produce carrier scroll through a real placed Spell Loom.
        BlockPos loomPos = new BlockPos(0, 2, 0);
        helper.setBlock(loomPos, ModBlocksRegistry.SPELL_LOOM.get().defaultBlockState());
        SpellLoomBlockEntity loom = (SpellLoomBlockEntity) helper.getBlockEntity(loomPos);
        ItemStack arsSourceBook = new ItemStack(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
            new ResourceLocation("ars_nouveau", "novice_spell_book")));
        SpellCaster caster = new SpellCaster(arsSourceBook);
        caster.setSpell(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE));
        caster.writeItem(arsSourceBook);
        loom.getItems().setStackInSlot(SpellLoomBlockEntity.SLOT_SOURCE, arsSourceBook);
        loom.getItems().setStackInSlot(SpellLoomBlockEntity.SLOT_SCROLL, new ItemStack(ModItemsRegistry.blankScroll().get()));
        helper.assertTrue("ok".equals(LoomInscription.apply(loom, false)), "Loom creates a carrier scroll");
        ItemStack loomCarrier = loom.getItems().getStackInSlot(SpellLoomBlockEntity.SLOT_OUTPUT).copy();
        helper.assertTrue(!loomCarrier.isEmpty() && IronsBookBindingUtil.extractSingleEntry(loomCarrier).isPresent(),
            "Loom output is an ANS carrier scroll");

        ServerPlayer player = CrossCastGameTests.scenarioPlayer(helper, "single_uninscribe");
        player.setGameMode(GameType.CREATIVE);
        BlockPos brazierPos = new BlockPos(2, 1, 2);
        BlockPos absBrazier = helper.absolutePos(brazierPos);
        String[] observed = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) observed[0] = key; });

        // Route (a): Bind via real Inscription Table onto an empty book (0 native spells).
        ItemStack tableBook = Glyph341IronsSupport.freshEmptySpellBook();
        int baseCap = Glyph341IronsSupport.maxSpellCount(tableBook);
        Object menu = IronsTableDriver.openTable(player);
        IronsTableDriver.put(menu, IronsTableDriver.SLOT_BOOK, tableBook);
        IronsTableDriver.put(menu, IronsTableDriver.SLOT_SCROLL, loomCarrier.copy());
        helper.assertTrue(IronsTableDriver.click(menu, player, -1), "Inscription Table binds the single Ars spell");
        ItemStack boundTable = ItemStack.of(IronsTableDriver.item(menu, IronsTableDriver.SLOT_BOOK).save(new CompoundTag()));
        helper.assertTrue(CrossCastNbt.countArsEntries(boundTable.getOrCreateTag()) == 1
            && Glyph341IronsSupport.nativeSpells(boundTable).isEmpty()
            && Glyph341IronsSupport.proxySlots(boundTable) == 1, "single Ars spell, 0 native spells after table bind");

        // Verify the wheel entry casts before uninscription.
        Glyph341IronsSupport.clearCooldowns(player);
        player.setHealth(10.0f);
        int poolTable = CrossCastNbt.usedProxyPoolIds(boundTable.getOrCreateTag()).iterator().next();
        helper.assertTrue(IronsProxyCastDriver.hotkeyCast(player, boundTable,
            Glyph341IronsSupport.wheelIndex(boundTable, poolTable)),
            "wheel hotkey cast starts for single bound Ars spell");
        helper.assertTrue(player.getHealth() > 10.0f, "single bound Ars spell casts from wheel before uninscription");

        // Route (c): Bind via /ans command binder utility onto an empty book too.
        ItemStack cmdBook = Glyph341IronsSupport.freshEmptySpellBook();
        helper.assertTrue(IronsSpellbookBinder.bind(player, loomCarrier.copy(), cmdBook, IronsSpellbookBinder.Caller.COMMAND).wasAdded(),
            "command route binds single Ars spell");
        helper.assertTrue(CrossCastNbt.countArsEntries(cmdBook.getOrCreateTag()) == 1
            && Glyph341IronsSupport.nativeSpells(cmdBook).isEmpty(), "command-bound book has 1 Ars spell, 0 natives");

        // Route (b): Bind via real Spellbook Binding ritual on a brazier, then uninscribe EACH single-spell book.
        ItemEntity[] entities = {null, null, null};
        RitualBrazierTile[] tile = {null};
        helper.startSequence()
            .thenExecute(() -> {
                observed[0] = null;
                RitualLifecycleGameTests.clearNearbyItems(helper, brazierPos);
                RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 1.5), loomCarrier.copy());
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), Glyph341IronsSupport.freshEmptySpellBook());
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellbookBindingRitual.REGISTRY_PATH);
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null
                    && CrossCastNbt.countArsEntries(entities[1].getItem().getOrCreateTag()) == 1,
                    "binding ritual bound single Ars spell (observed=" + observed[0]
                        + ", nearby=" + RitualLifecycleGameTests.describeNearbyItems(helper, brazierPos)
                        + ", bookAlive=" + entities[1].isAlive()
                        + ", bookRemoval=" + entities[1].getRemovalReason()
                        + ", bookPos=" + entities[1].position() + ")");
            })
            .thenExecute(() -> {
                observed[0] = null;
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "ritual-bound uninscription finished");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "ritual-bound uninscription emitted success, got " + observed[0]);
                ItemStack cleanedRitual = ItemStack.of(entities[1].getItem().save(new CompoundTag()));
                helper.assertTrue(CrossCastNbt.countArsEntries(cleanedRitual.getOrCreateTag()) == 0
                    && Glyph341IronsSupport.proxySlots(cleanedRitual) == 0
                    && Glyph341IronsSupport.maxSpellCount(cleanedRitual) == baseCap, "ritual-bound book cleaned cleanly");
                entities[1].discard();
                entities[2] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), cmdBook);
                observed[0] = null;
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "command-bound uninscription finished");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "command-bound uninscription emitted success, got " + observed[0]);
                ItemStack cleaned = ItemStack.of(entities[2].getItem().save(new CompoundTag()));
                helper.assertTrue(CrossCastNbt.countArsEntries(cleaned.getOrCreateTag()) == 0
                    && Glyph341IronsSupport.proxySlots(cleaned) == 0
                    && Glyph341IronsSupport.maxSpellCount(cleaned) == baseCap, "command-bound book cleaned cleanly");
                entities[2].discard();

                // Now uninscribe ONLY the Inscription-Table-bound book (0 natives, no extra items).
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), boundTable);
                observed[0] = null;
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "table-bound uninscription finished");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "single Ars spell uninscription must succeed, got " + observed[0]);
                var remainingDrops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                    new net.minecraft.world.phys.AABB(absBrazier).inflate(3), net.minecraft.world.entity.Entity::isAlive);
                helper.assertTrue(remainingDrops.size() == 1 && remainingDrops.get(0) == entities[0]
                    && entities[0].getItem().getCount() == 1, "no scroll returned; exactly one book remains: " + remainingDrops);
                ItemStack cleaned = ItemStack.of(entities[0].getItem().save(new CompoundTag()));
                helper.assertTrue(CrossCastNbt.countArsEntries(cleaned.getOrCreateTag()) == 0
                    && !CrossCastNbt.hasCrossModSpells(cleaned.getTag())
                    && Glyph341IronsSupport.proxySlots(cleaned) == 0
                    && Glyph341IronsSupport.maxSpellCount(cleaned) == baseCap,
                    "all ANS entries & proxy slots cleared and capacity restored after save/load");
                // Rebind a spell onto the cleaned book and confirm it casts again.
                helper.assertTrue(IronsSpellbookBinder.bind(player, loomCarrier.copy(), cleaned, IronsSpellbookBinder.Caller.TABLE).wasAdded(),
                    "rebind after uninscription succeeds");
                int reboundPool = CrossCastNbt.usedProxyPoolIds(cleaned.getOrCreateTag()).iterator().next();
                Glyph341IronsSupport.clearCooldowns(player);
                player.setHealth(10.0f);
                helper.assertTrue(IronsProxyCastDriver.hotkeyCast(player, cleaned,
                    Glyph341IronsSupport.wheelIndex(cleaned, reboundPool)),
                    "rebound wheel hotkey cast starts");
                helper.assertTrue(player.getHealth() > 10.0f, "rebound spell casts cleanly after uninscription");
                RitualFeedback.setObserverForTesting(null);
            })
            .thenSucceed();
    }

    /**
     * A UniqueSpellBook (locked innate spells, zero removable spells) keeps its locked spells and
     * capacity when bound (initialized before ISpellContainer.getOrCreate) and when uninscribed.
     */
    @GameTest(template = "platform", batch = "ans_rituals_uninscribe_unique", timeoutTicks = 400)
    public static void ironsLoaded_uninscription_uniqueBookWithLockedInnateSpellsPreservesInnateAndMetadata(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ItemStack unique = Glyph341IronsSupport.uniqueSpellBook();
        helper.assertTrue(!unique.isEmpty(), "fixture: a UniqueSpellBook with locked innate spells exists");
        unique.setHoverName(Component.literal("Unique Codex"));
        unique.enchant(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING, 2);
        unique.getOrCreateTag().putString("third_party_mod_key", "preserve_me");

        // Probe what initialized innate spells & base capacity should be.
        ItemStack expectedInit = unique.copy();
        IronsTableDriver.initializeNativeContainer(expectedInit);
        List<String> lockedExpected = Glyph341IronsSupport.lockedNativeSpells(expectedInit);
        int baseCap = Glyph341IronsSupport.maxSpellCount(expectedInit);
        helper.assertTrue(!lockedExpected.isEmpty(), "fixture: UniqueSpellBook has locked innate spells");

        ServerPlayer player = CrossCastGameTests.scenarioPlayer(helper, "unique_uninscribe");
        player.setGameMode(GameType.CREATIVE);
        ItemStack carrierScroll = carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE));
        helper.assertTrue(IronsSpellbookBinder.bind(player, carrierScroll, unique, IronsSpellbookBinder.Caller.TABLE).wasAdded(),
            "bind onto uninitialized UniqueSpellBook");
        helper.assertTrue(Glyph341IronsSupport.lockedNativeSpells(unique).equals(lockedExpected)
            && Glyph341IronsSupport.maxSpellCount(unique) == baseCap + 1,
            "binding must preserve innate locked spells and true capacity, got " + Glyph341IronsSupport.lockedNativeSpells(unique));

        Glyph341IronsSupport.clearCooldowns(player);
        player.setHealth(10.0f);
        int pool = CrossCastNbt.usedProxyPoolIds(unique.getOrCreateTag()).iterator().next();
        helper.assertTrue(IronsProxyCastDriver.hotkeyCast(player, unique,
            Glyph341IronsSupport.wheelIndex(unique, pool)),
            "unique book wheel hotkey cast starts");
        helper.assertTrue(player.getHealth() > 10.0f, "bound Ars spell casts from UniqueSpellBook");

        BlockPos brazierPos = new BlockPos(2, 1, 2);
        BlockPos absBrazier = helper.absolutePos(brazierPos);
        String[] observed = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) observed[0] = key; });
        ItemEntity[] bookEntity = {null};
        RitualBrazierTile[] tile = {null};
        helper.startSequence()
            .thenExecute(() -> {
                bookEntity[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), unique);
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "unique book uninscription finished"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "expected success on UniqueSpellBook, got " + observed[0]);
                ItemStack cleaned = bookEntity[0].getItem();
                helper.assertTrue(CrossCastNbt.countArsEntries(cleaned.getOrCreateTag()) == 0
                    && Glyph341IronsSupport.proxySlots(cleaned) == 0, "ANS inscription & proxy removed");
                helper.assertTrue(Glyph341IronsSupport.lockedNativeSpells(cleaned).equals(lockedExpected),
                    "locked innate spells stay intact: " + Glyph341IronsSupport.lockedNativeSpells(cleaned));
                helper.assertTrue(Glyph341IronsSupport.maxSpellCount(cleaned) == baseCap,
                    "original preset capacity restored: " + Glyph341IronsSupport.maxSpellCount(cleaned) + " vs " + baseCap);
                helper.assertTrue("Unique Codex".equals(cleaned.getHoverName().getString()), "custom name kept");
                helper.assertTrue(cleaned.getEnchantmentLevel(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING) == 2,
                    "enchantment kept");
                helper.assertTrue("preserve_me".equals(cleaned.getOrCreateTag().getString("third_party_mod_key")),
                    "third-party NBT kept");
                RitualFeedback.setObserverForTesting(null);
            })
            .thenSucceed();
    }

    /**
     * Obstruction feedback & strict validation: native-only book, blank item, mixed no-inscribed,
     * extra source/blank in both orders, multiple inscribed, future schema, and locked proxy slot.
     */
    @GameTest(template = "platform", batch = "ans_rituals_uninscribe_errors", timeoutTicks = 900)
    public static void ironsLoaded_uninscription_refusalFeedbackMatrix(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ServerPlayer player = CrossCastGameTests.scenarioPlayer(helper, "uninscribe_matrix");
        BlockPos brazierPos = new BlockPos(2, 1, 2);
        BlockPos absBrazier = helper.absolutePos(brazierPos);
        String[] observed = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) observed[0] = key; });

        ItemStack bound = Glyph341IronsSupport.freshEmptySpellBook();
        IronsSpellbookBinder.bind(player, carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)), bound, IronsSpellbookBinder.Caller.TABLE);
        ItemStack nativeOnly = Glyph341IronsSupport.freshEmptySpellBook();
        Glyph341IronsSupport.addNativeSpells(nativeOnly, new String[]{HEAL}, new int[]{1});
        ItemStack lockedProxyBook = bound.copy();
        int lockedPool = CrossCastNbt.usedProxyPoolIds(lockedProxyBook.getOrCreateTag()).iterator().next();
        helper.assertTrue(Glyph341IronsSupport.lockProxySlot(lockedProxyBook, lockedPool), "fixture: lock ANS proxy slot");
        ItemStack futureBook = bound.copy();
        futureBook.getOrCreateTag().putInt(CrossCastNbt.TAG_SCHEMA_VERSION, CrossCastNbt.SCHEMA_VERSION + 1);

        RitualBrazierTile[] tile = {null};
        ItemEntity[] entities = {null, null};
        String[] before = {"", ""};

        helper.startSequence()
            // 1. Native-only book alone
            .thenExecute(() -> {
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), nativeOnly.copy());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 1 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.no_inscribed_only_sources".equals(observed[0]),
                    "native-only book key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "native-only unchanged");
                entities[0].discard(); entities[0] = null;
                // 2. Blank item alone
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), Glyph341IronsSupport.freshEmptySpellBook());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 2 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.no_inscribed_only_blanks".equals(observed[0]),
                    "blank-only key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "blank unchanged");
                entities[0].discard(); entities[0] = null;
                // 3. Native-only + blank (zero inscribed)
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), nativeOnly.copy());
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), new ItemStack(Items.STICK));
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 3 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.no_inscribed".equals(observed[0]),
                    "mixed zero-inscribed key: " + observed[0]);
                if (entities[0] != null) { entities[0].discard(); entities[0] = null; }
                if (entities[1] != null) { entities[1].discard(); entities[1] = null; }
                // 4. Bound + extra source (source first)
                observed[0] = null;
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), nativeOnly.copy());
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), bound.copy());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 4 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.unexpected_source".equals(observed[0]),
                    "extra source (source first) key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "bound unchanged");
                if (entities[0] != null) { entities[0].discard(); entities[0] = null; }
                if (entities[1] != null) { entities[1].discard(); entities[1] = null; }
                // 5. Bound + extra source (bound first)
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), bound.copy());
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), nativeOnly.copy());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 5 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.unexpected_source".equals(observed[0]),
                    "extra source (bound first) key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "bound unchanged");
                if (entities[0] != null) { entities[0].discard(); entities[0] = null; }
                if (entities[1] != null) { entities[1].discard(); entities[1] = null; }
                // 6. Bound + extra blank
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), bound.copy());
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), new ItemStack(Items.BOOK));
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 6 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.unexpected_blank".equals(observed[0]),
                    "extra blank key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "bound unchanged");
                if (entities[0] != null) { entities[0].discard(); entities[0] = null; }
                if (entities[1] != null) { entities[1].discard(); entities[1] = null; }
                // 7. Two bound books
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), bound.copy());
                entities[1] = RitualLifecycleGameTests.dropNear(helper, new Vec3(1.5, 2.25, 2.5), bound.copy());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 7 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.multiple_inscribed".equals(observed[0]),
                    "multiple inscribed key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "two bound unchanged");
                if (entities[0] != null) { entities[0].discard(); entities[0] = null; }
                if (entities[1] != null) { entities[1].discard(); entities[1] = null; }
                // 8. Future schema (with v1 sidecar)
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), futureBook.copy());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 8 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.future_format".equals(observed[0]),
                    "future schema key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "future schema unchanged");
                if (entities[0] != null) { entities[0].discard(); entities[0] = null; }
                // 9. Locked ANS proxy slot
                observed[0] = null;
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), lockedProxyBook.copy());
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> helper.assertTrue(tile[0].ritual == null, "step 9 done"))
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.locked_proxy".equals(observed[0]),
                    "locked proxy key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()),
                    "locked proxy left book atomically untouched");
                RitualFeedback.setObserverForTesting(null);
            })
            .thenSucceed();
    }

    /**
     * Edge recovery & safety: future schema without v1 sidecar, undecodable sidecar with/without
     * orphan proxy, legacy schema 0 item, orphan proxy recovery, duplicate proxy slots cleanup vs
     * selective extraction refusal, and Transcription source-first precedence.
     */
    @GameTest(template = "platform", batch = "ans_rituals_uninscribe_recovery", timeoutTicks = 600)
    public static void ironsLoaded_uninscription_recoveryAndSafetyEdgeCases(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ServerPlayer player = CrossCastGameTests.scenarioPlayer(helper, "uninscribe_recovery");
        BlockPos brazierPos = new BlockPos(2, 1, 2);
        BlockPos absBrazier = helper.absolutePos(brazierPos);
        String[] observed = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) observed[0] = key; });

        // Transcription source-first precedence remains intact on a mixed book.
        ItemStack mixedForClassify = Glyph341IronsSupport.freshEmptySpellBook();
        Glyph341IronsSupport.addNativeSpells(mixedForClassify, new String[]{HEAL}, new int[]{1});
        IronsSpellbookBinder.bind(player, carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)),
            mixedForClassify, IronsSpellbookBinder.Caller.TABLE);
        ItemEntity mixedEntity = RitualLifecycleGameTests.dropNear(helper, new Vec3(0.5, 2.25, 0.5), mixedForClassify);
        InscriptionInputs transInputs = InscriptionInputs.classify(List.of(mixedEntity), InscriptionInputs.Operation.TRANSCRIPTION);
        helper.assertTrue(transInputs.sources.size() == 1 && transInputs.inscribed.isEmpty(),
            "Transcription keeps source-first precedence on mixed books");
        mixedEntity.discard();

        // Selective extraction refuses duplicate native proxy slots without mutation.
        ItemStack dupExtract = Glyph341IronsSupport.freshEmptySpellBook();
        IronsSpellbookBinder.bind(player, carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)), dupExtract, IronsSpellbookBinder.Caller.TABLE);
        int dupPool = CrossCastNbt.usedProxyPoolIds(dupExtract.getOrCreateTag()).iterator().next();
        helper.assertTrue(Glyph341IronsSupport.addDuplicateProxySlot(dupExtract, dupPool), "fixture: add duplicate proxy slot");
        helper.assertTrue("message.ars_n_spells.extract.duplicate".equals(
            Glyph341IronsSupport.tableExtractionPreviewKey(dupExtract, IronsTableDriver.proxyIndex(dupExtract, dupPool))),
            "selective extraction refuses duplicate native proxy slots");

        // Future schema without v1 sidecar
        ItemStack futureNoSidecar = new ItemStack(Items.BOOK);
        futureNoSidecar.getOrCreateTag().putInt(CrossCastNbt.TAG_SCHEMA_VERSION, CrossCastNbt.SCHEMA_VERSION + 2);
        // Undecodable sidecar paired with orphan proxy
        ItemStack undecodableBook = dupExtract.copy();
        CrossCastNbt.clearCrossModSpells(undecodableBook);
        undecodableBook.getOrCreateTag().putString(CrossCastNbt.TAG_CROSS_MOD_SPELLS, "corrupt_v99_shape");
        // Legacy v0 sidecar-only item (no proxy slots)
        ItemStack legacyBook = new ItemStack(Items.BOOK);
        CompoundTag spellTag = new CompoundTag();
        spellTag.putString("recipe", "legacy_test");
        CrossCastNbt.addArsEntryWithMetaToTag(legacyBook.getOrCreateTag(),
            new ResourceLocation("ars_n_spells", "gametest"), 1, spellTag, CrossCastNbt.NO_PROXY_POOL_ID, "Legacy", "", "");
        legacyBook.getOrCreateTag().remove(CrossCastNbt.TAG_SCHEMA_VERSION);
        // Orphan proxy book (native proxy slot + native spell, sidecar lost)
        ItemStack orphanBook = Glyph341IronsSupport.freshEmptySpellBook();
        Glyph341IronsSupport.addNativeSpells(orphanBook, new String[]{HEAL}, new int[]{2});
        IronsSpellbookBinder.bind(player, carrier(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE)), orphanBook, IronsSpellbookBinder.Caller.TABLE);
        CrossCastNbt.clearCrossModSpells(orphanBook);

        RitualBrazierTile[] tile = {null};
        ItemEntity[] entities = {null};
        String[] before = {""};

        helper.startSequence()
            // 1. Future schema without sidecar -> future_format
            .thenExecute(() -> {
                observed[0] = null;
                RitualLifecycleGameTests.clearNearbyItems(helper, brazierPos);
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), futureNoSidecar);
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "recovery step 1 done");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.future_format".equals(observed[0]),
                    "future without sidecar key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "future without sidecar unchanged");
                entities[0].discard();
                // 2. Undecodable sidecar + orphan proxy -> unreadable_data
                observed[0] = null;
                RitualLifecycleGameTests.clearNearbyItems(helper, brazierPos);
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), undecodableBook);
                before[0] = entities[0].getItem().save(new CompoundTag()).toString();
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "recovery step 2 done");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.error.unreadable_data".equals(observed[0]),
                    "undecodable sidecar key: " + observed[0]);
                helper.assertTrue(before[0].equals(entities[0].getItem().save(new CompoundTag()).toString()), "undecodable unchanged");
                entities[0].discard();
                // 3. Legacy sidecar-only (schema 0) -> success
                observed[0] = null;
                RitualLifecycleGameTests.clearNearbyItems(helper, brazierPos);
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), legacyBook);
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "recovery step 3 done");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "legacy schema 0 key: " + observed[0]);
                helper.assertTrue(entities[0].getItem().getTag() == null, "legacy book completely clean");
                entities[0].discard();
                // 4. Orphan proxy -> success + keeps native spell
                observed[0] = null;
                RitualLifecycleGameTests.clearNearbyItems(helper, brazierPos);
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), orphanBook);
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "recovery step 4 done");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "orphan proxy key: " + observed[0]);
                helper.assertTrue(Glyph341IronsSupport.proxySlots(entities[0].getItem()) == 0
                    && Glyph341IronsSupport.nativeSpells(entities[0].getItem()).equals(List.of(HEAL + "@2")),
                    "orphan proxy cleared and native spell kept");
                entities[0].discard();
                // 5. Duplicate native proxy slots -> success clears ALL duplicate slots
                observed[0] = null;
                RitualLifecycleGameTests.clearNearbyItems(helper, brazierPos);
                entities[0] = RitualLifecycleGameTests.dropNear(helper, new Vec3(2.5, 2.25, 3.5), dupExtract);
                tile[0] = RitualLifecycleGameTests.lightAnsBrazier(helper, brazierPos, SpellUninscriptionRitual.REGISTRY_PATH);
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                tile[0].startRitual(null);
            })
            .thenWaitUntil(() -> {
                RitualLifecycleGameTests.discardStrayGameTestButtons(helper, brazierPos);
                helper.assertTrue(tile[0].ritual == null, "recovery step 5 done");
            })
            .thenExecute(() -> {
                helper.assertTrue("ritual.ars_n_spells.spell_uninscription.success".equals(observed[0]),
                    "duplicate proxy key: " + observed[0]);
                helper.assertTrue(Glyph341IronsSupport.proxySlots(entities[0].getItem()) == 0
                    && CrossCastNbt.countArsEntries(entities[0].getItem().getOrCreateTag()) == 0,
                    "both duplicate proxy slots & sidecar cleared");
                RitualFeedback.setObserverForTesting(null);
            })
            .thenSucceed();
    }

    private static ItemStack carrier(Spell spell) {
        ItemStack scroll = ArsSpellExportUtil.createIronsScrollCarrier(spell);
        if (scroll.isEmpty()) throw new IllegalStateException("exporting an Ars spell must yield a carrier scroll");
        return scroll;
    }

    /** The ritual's own duration plus settling time. */
    private static final class AnsRitualTicks {
        static final int SETTLE = com.otectus.arsnspells.rituals.AnsRitual.DEFAULT_DURATION_TICKS + 20;
    }

    // ---- C1/C3 levels and money ------------------------------------------------------------------

    /**
     * Iron's level event fires once per occurrence, and the level and cost Iron's cast event
     * settles on are the ones cast and paid: an affinity-style +1 makes Heal I cast at 2, a halved
     * cost is what the pool loses.
     */
    @GameTest(template = "platform", batch = "ans_glyph_modes", timeoutTicks = 100)
    public static void ironsLoaded_levels_nativeModifiersApplyOnceAndTheEventLevelIsCommitted(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ServerPlayer player = TouchRegressionGameTests.aimingPlayer(helper, "glyph_levels");
        player.setGameMode(GameType.SURVIVAL);
        TouchRegressionGameTests.fundArs(player);
        IronsGlyphTestSupport.fundIronsPool(player, 5000.0f);
        IronsGlyphTestSupport.clearCooldowns(player);
        AutoCloseable probe = Glyph341IronsSupport.probe(player, 1, 1.0);
        try {
            ImportedGlyphGameTests.cast(helper, player, new Spell(MethodSelf.INSTANCE, ImportedGlyphGameTests.glyph(HEAL, 1)));
            helper.assertTrue(Glyph341IronsSupport.levelEvents(probe) == 1,
                "ModifySpellLevelEvent fires once for the occurrence, got " + Glyph341IronsSupport.levelEvents(probe));
            helper.assertTrue(Glyph341IronsSupport.castEvents(probe) == 1, "SpellOnCastEvent fires once, got " + Glyph341IronsSupport.castEvents(probe));
            helper.assertTrue(Glyph341IronsSupport.lastCastLevel(probe) == 2, "the +1 bonus reaches the cast event: " + Glyph341IronsSupport.lastCastLevel(probe));
            List<GlyphSessions.CastRecord> records = GlyphSessions.records(player.getUUID());
            GlyphSessions.CastRecord last = records.isEmpty() ? null : records.get(records.size() - 1);
            helper.assertTrue(last != null && last.base() == 1 && last.augmented() == 1 && last.nativeLevel() == 2 && last.finalLevel() == 2,
                "the explanation records base 1, augmented 1, native 2, cast 2: " + last);
        } finally {
            Glyph341IronsSupport.close(probe);
        }
        helper.succeed();
    }

    /**
     * The monetary contract: admission secures Iron's native price, so a cast-event discount
     * cannot rescue a caster who cannot afford it (refused, nothing spent); with enough mana the
     * discounted price is what is charged, exactly, once.
     */
    @GameTest(template = "platform", batch = "ans_glyph_discount", timeoutTicks = 100)
    public static void ironsLoaded_payment_discountSettlesExactlyButCannotRescueAdmission(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        String previousMode = com.otectus.arsnspells.config.AnsConfig.MANA_UNIFICATION_MODE.get();
        TestConfig.set(com.otectus.arsnspells.config.AnsConfig.MANA_UNIFICATION_MODE, "separate");
        com.otectus.arsnspells.bridge.BridgeManager.refreshMode();
        AutoCloseable probe = null;
        try {
            ServerPlayer player = TouchRegressionGameTests.aimingPlayer(helper, "glyph_discount");
            player.setGameMode(GameType.SURVIVAL);
            TouchRegressionGameTests.fundArs(player);
            IronsGlyphTestSupport.clearCooldowns(player);
            Spell spell = new Spell(MethodSelf.INSTANCE, ImportedGlyphGameTests.glyph(HEAL, 1));
            var rules = com.otectus.arsnspells.casting.QuoteService.currentRules();
            double base = com.otectus.arsnspells.glyph.EmissionPayment.quote(player, rules, Glyph341IronsSupport.manaCost(HEAL, 1))
                .total(com.otectus.arsnspells.contract.ResourceUnit.IRONS_MANA);
            double half = com.otectus.arsnspells.glyph.EmissionPayment.quote(player, rules, Math.round(Glyph341IronsSupport.manaCost(HEAL, 1) * 0.5))
                .total(com.otectus.arsnspells.contract.ResourceUnit.IRONS_MANA);
            helper.assertTrue(base > 0 && half < base, "fixture: Heal I costs Iron's mana in separate mode: base " + base + " half " + half);
            probe = Glyph341IronsSupport.probe(player, 0, 0.5);
            IronsGlyphTestSupport.fundIronsPool(player, 5000.0f);
            IronsProxyCastDriver.setIronsMana(player, (float) (base * 0.6));
            double arsBefore = TouchRegressionGameTests.arsMana(player);
            ImportedGlyphGameTests.cast(helper, player, spell);
            helper.assertTrue(Math.abs(IronsProxyCastDriver.ironsMana(player) - base * 0.6) < 1.0e-3 && TouchRegressionGameTests.arsMana(player) == arsBefore,
                "below the native price the cast is refused at admission and nothing is spent: irons " + IronsProxyCastDriver.ironsMana(player));
            helper.assertTrue(Glyph341IronsSupport.castEvents(probe) == 0, "no cast event was posted as a probe");
            IronsGlyphTestSupport.clearCooldowns(player);
            IronsProxyCastDriver.setIronsMana(player, (float) (base * 3));
            ImportedGlyphGameTests.cast(helper, player, spell);
            double spent = base * 3 - IronsProxyCastDriver.ironsMana(player);
            helper.assertTrue(Math.abs(spent - half) < 1.0e-3, "the discounted price is charged exactly once: spent " + spent + ", expected " + half);
        } finally {
            if (probe != null) Glyph341IronsSupport.close(probe);
            TestConfig.set(com.otectus.arsnspells.config.AnsConfig.MANA_UNIFICATION_MODE, previousMode);
            com.otectus.arsnspells.bridge.BridgeManager.refreshMode();
        }
        helper.succeed();
    }

    // ---- B2 live maximum changes --------------------------------------------------------------

    @GameTest(template = "platform", batch = CONFIG_BATCH, timeoutTicks = 100)
    public static void ironsLoaded_liveMaximum_lowerRaiseAndBeyondTheEnvelope(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        ResourceLocation bolt = new ResourceLocation(FIREBOLT);
        int original = IronsGlyphTestSupport.maxLevel(FIREBOLT);
        try {
            Glyph341IronsSupport.setMaxLevel(FIREBOLT, 3);
            GlyphBehavior.rebuild();
            ImportedGlyphDefinition five = catalog.byKey(new ImportedGlyphKey(bolt, 5)).orElseThrow();
            ImportedGlyphDefinition three = catalog.byKey(new ImportedGlyphKey(bolt, 3)).orElseThrow();
            helper.assertTrue(GlyphAvailability.status(five).reason() == GlyphAvailability.Reason.LEVEL_UNSUPPORTED,
                "lowered to 3, Firebolt V is dormant: " + GlyphAvailability.status(five).reason());
            helper.assertTrue(GlyphAvailability.status(three).available(), "Firebolt III stays available");
            var one = ImportedGlyphGameTests.glyph(FIREBOLT, 1);
            helper.assertTrue(one.getAugmentLimit(AugmentAmplify.INSTANCE.getRegistryName()) == 2, "Amplify now reaches only level 3");
            Spell overshoot = new Spell(MethodSelf.INSTANCE, one, AugmentAmplify.INSTANCE, AugmentAmplify.INSTANCE, AugmentAmplify.INSTANCE);
            ServerPlayer player = TouchRegressionGameTests.aimingPlayer(helper, "glyph_lowered");
            helper.assertTrue(GlyphAdmission.requestedLevel(overshoot, 1, one.definition(), player) == 4, "the saved spell asks for level 4");
            player.setGameMode(GameType.SURVIVAL);
            TouchRegressionGameTests.fundArs(player);
            IronsGlyphTestSupport.fundIronsPool(player, 5000.0f);
            IronsGlyphTestSupport.clearCooldowns(player);
            double ars = TouchRegressionGameTests.arsMana(player);
            float irons = IronsProxyCastDriver.ironsMana(player);
            int projectiles = IronsGlyphTestSupport.magicProjectilesNear(player, player.getBoundingBox().inflate(16));
            ImportedGlyphGameTests.cast(helper, player, overshoot);
            helper.assertTrue(TouchRegressionGameTests.arsMana(player) == ars && IronsProxyCastDriver.ironsMana(player) == irons,
                "a low-level glyph cannot pass the lowered maximum through Amplify: refused before anything is paid");
            helper.assertTrue(IronsGlyphTestSupport.magicProjectilesNear(player, player.getBoundingBox().inflate(16)) == projectiles,
                "and nothing was cast");

            // Two levels above whatever envelope is registered (X with the shipped catalog, XV with irons_envelope_15).
            int envelope = catalog.registeredMax(bolt);
            Glyph341IronsSupport.setMaxLevel(FIREBOLT, envelope + 5);
            GlyphBehavior.rebuild();
            ImportedGlyphDefinition ten = catalog.byKey(new ImportedGlyphKey(bolt, 10)).orElseThrow();
            helper.assertTrue(GlyphAvailability.status(ten).available(), "raised above the envelope, the registered level 10 is available");
            var press = com.otectus.arsnspells.glyph.recipe.GlyphPressPlanner.plan(GlyphPressGameTests.scroll(FIREBOLT, 10),
                GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(64), ItemStack.EMPTY, null, 100000);
            helper.assertTrue(press.ok() && GlyphPressGameTests.isGlyph(press.output(), FIREBOLT, 10), "a level-10 scroll presses into exactly level 10: " + press.reason());
            var beyond = com.otectus.arsnspells.glyph.recipe.GlyphPressPlanner.plan(GlyphPressGameTests.scroll(FIREBOLT, envelope + 2),
                GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(64), ItemStack.EMPTY, null, 100000);
            helper.assertTrue(beyond.reason() == GlyphPressPlan.Reason.LEVEL_NOT_CATALOGUED,
                "a level-" + (envelope + 2) + " scroll Iron's now accepts has no identity: reported, never downcast: " + beyond.reason());
        } finally {
            Glyph341IronsSupport.setMaxLevel(FIREBOLT, original);
            GlyphBehavior.rebuild();
        }
        helper.succeed();
    }

    // ---- B3 live school --------------------------------------------------------------------------

    /**
     * A school changed through Iron's own configuration is the school ANS uses: school policy,
     * progression and discount resolution and the diagnostics follow it, while the catalogue keeps
     * recording the school the identity was published with.
     */
    @GameTest(template = "platform", batch = SCHOOL_BATCH, timeoutTicks = 100)
    public static void ironsLoaded_school_liveSchoolDrivesPolicyAndProgression(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ImportedGlyphDefinition bolt = ImportedGlyphCatalog.get().byKey(new ImportedGlyphKey(new ResourceLocation(FIREBOLT), 1)).orElseThrow();
        var part = ImportedGlyphGameTests.glyph(FIREBOLT, 1);
        helper.assertTrue(com.otectus.arsnspells.util.SchoolResolver.resolveKeys(part)
            .equals(List.of(com.otectus.arsnspells.util.SchoolKeys.normalize("irons_spellbooks:fire"))), "fixture: Firebolt starts as fire");
        String original = Glyph341IronsSupport.setSchool(FIREBOLT, "irons_spellbooks:ice");
        try {
            GlyphBehavior.rebuild();
            helper.assertTrue(GlyphBehavior.school(bolt).toString().equals("irons_spellbooks:ice"), "the live school is Iron's: " + GlyphBehavior.school(bolt));
            helper.assertTrue(bolt.school().toString().equals("irons_spellbooks:fire"), "the catalogue still records the published school");
            helper.assertTrue(com.otectus.arsnspells.util.SchoolResolver.resolveKeys(part)
                .equals(List.of(com.otectus.arsnspells.util.SchoolKeys.normalize("irons_spellbooks:ice"))),
                "progression and discounts resolve the live school: " + com.otectus.arsnspells.util.SchoolResolver.resolveKeys(part));
            helper.assertTrue(com.otectus.arsnspells.util.SchoolResolver.resolve(part) == com.otectus.arsnspells.util.SchoolKeys.builtin("irons_spellbooks:ice"),
                "and so does the primary school: " + com.otectus.arsnspells.util.SchoolResolver.resolve(part));
            publish("{\"schema_version\":2,\"type\":\"ars_n_spells:policy\",\"deny_schools\":[\"irons_spellbooks:fire\"]}");
            helper.assertTrue(GlyphAvailability.status(bolt).available(), "denying the catalogued school no longer touches it: " + GlyphAvailability.status(bolt).reason());
            publish("{\"schema_version\":2,\"type\":\"ars_n_spells:policy\",\"deny_schools\":[\"irons_spellbooks:ice\"]}");
            helper.assertTrue(GlyphAvailability.status(bolt).reason() == GlyphAvailability.Reason.DISABLED_BY_DATAPACK,
                "denying the live school does: " + GlyphAvailability.status(bolt).reason());
        } finally {
            Glyph341IronsSupport.setSchool(FIREBOLT, original);
            GlyphBehavior.rebuild();
            restoreMappings();
        }
        helper.succeed();
    }

    // ---- H2 sessions return to baseline --------------------------------------------------------

    @GameTest(template = "platform", batch = "ans_glyph_modes", timeoutTicks = 100)
    public static void ironsLoaded_sessions_instantCastsReturnToBaselineAtOnce(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        ServerPlayer player = TouchRegressionGameTests.aimingPlayer(helper, "glyph_baseline");
        player.setGameMode(GameType.SURVIVAL);
        TouchRegressionGameTests.fundArs(player);
        IronsGlyphTestSupport.fundIronsPool(player, 5000.0f);
        for (int i = 0; i < 5; i++) {
            IronsGlyphTestSupport.clearCooldowns(player);
            ImportedGlyphGameTests.cast(helper, player, new Spell(MethodSelf.INSTANCE, ImportedGlyphGameTests.glyph(HEAL, 1)));
            helper.assertTrue(GlyphSessions.forPlayer(player.getUUID()).isEmpty(),
                "an instant cast's session closes when it returns, not at the lifetime bound (" + GlyphSessions.bookkeeping() + ")");
        }
        helper.succeed();
    }

    // ---- A1.5 / A3 identity evidence ----------------------------------------------------------

    /**
     * The proof behind the early catalog: when Ars registered its glyph items, Iron's spell
     * registry had not been filled yet, so no spell read from it at runtime could get an item.
     */
    @GameTest(template = "platform")
    public static void ironsLoaded_identity_ironsSpellsAreRegisteredAfterGlyphItems(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        List<String> order = RegistrationOrderProbe.order();
        int items = order.indexOf("minecraft:item"), spells = order.indexOf(RegistrationOrderProbe.IRONS_SPELLS.toString());
        helper.assertTrue(items >= 0 && spells > items, "Iron's spell registry fills after the item registry: " + order);
        helper.assertTrue(RegistrationOrderProbe.ironsSpellsAtItemRegistration() == 0,
            "no Iron's spell existed when glyph items were registered, got " + RegistrationOrderProbe.ironsSpellsAtItemRegistration());
        helper.assertTrue(RegistrationOrderProbe.glyphPartsAtItemRegistration() >= ImportedGlyphCatalog.get().size(),
            "every catalogued glyph part was already in Ars's registry then");
        helper.succeed();
    }

    /** Every native spell in the loaded registry is accounted for, and the base catalog leaves none uncatalogued. */
    @GameTest(template = "platform")
    public static void ironsLoaded_identity_reportAccountsForEveryNativeSpell(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        var rows = com.otectus.arsnspells.commands.GlyphReportCommands.rows();
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (var row : rows) listed.add(row.id());
        for (ResourceLocation spell : IronsGlyphTestSupport.playerSpells().keySet())
            helper.assertTrue(listed.contains(spell.toString()), spell + " is missing from the report");
        helper.assertTrue(rows.stream()
                .filter(row -> !row.id().startsWith("aces_spell_utils:"))
                .noneMatch(row -> row.status().equals("not_catalogued")),
            "the base catalog leaves no loaded Iron's spell without an identity: "
                + rows.stream().filter(row -> !row.id().startsWith("aces_spell_utils:") && row.status().equals("not_catalogued")).map(row -> row.id()).toList());
        helper.assertTrue(rows.stream().anyMatch(row -> row.status().equals("excluded")), "proxies and none are reported as excluded");
        helper.succeed();
    }

    // ---- Batch teardown: globals go back even when a test in the batch fails or times out ------

    private static volatile GlyphMappingSnapshot mappingsBeforeBatch;

    @net.minecraft.gametest.framework.BeforeBatch(batch = ZERO_BATCH)
    public static void beforeZeroBatch(net.minecraft.server.level.ServerLevel level) { mappingsBeforeBatch = GlyphMappingSnapshot.current(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = ZERO_BATCH)
    public static void afterZeroBatch(net.minecraft.server.level.ServerLevel level) { restoreMappings(); }

    @net.minecraft.gametest.framework.BeforeBatch(batch = CUSTOM_BATCH)
    public static void beforeCustomBatch(net.minecraft.server.level.ServerLevel level) { mappingsBeforeBatch = GlyphMappingSnapshot.current(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = CUSTOM_BATCH)
    public static void afterCustomBatch(net.minecraft.server.level.ServerLevel level) { restoreMappings(); }

    @net.minecraft.gametest.framework.BeforeBatch(batch = REVALIDATION_BATCH)
    public static void beforeRevalidationBatch(net.minecraft.server.level.ServerLevel level) { mappingsBeforeBatch = GlyphMappingSnapshot.current(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = REVALIDATION_BATCH)
    public static void afterRevalidationBatch(net.minecraft.server.level.ServerLevel level) { restoreMappings(); }

    private static void restoreMappings() {
        if (mappingsBeforeBatch != null && GlyphMappingSnapshot.current() != mappingsBeforeBatch) GlyphMappingSnapshot.publish(mappingsBeforeBatch);
    }

    @net.minecraft.gametest.framework.BeforeBatch(batch = SCHOOL_BATCH)
    public static void beforeSchoolBatch(net.minecraft.server.level.ServerLevel level) { mappingsBeforeBatch = GlyphMappingSnapshot.current(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = SCHOOL_BATCH)
    public static void afterSchoolBatch(net.minecraft.server.level.ServerLevel level) { restoreMappings(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = READINESS_BATCH)
    public static void afterReadinessBatch(net.minecraft.server.level.ServerLevel level) {
        if (IronsCompat.isLoaded() && !GlyphBehavior.ironsConfigReady()) GlyphBehavior.ironsConfigReadyForTesting(true);
    }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ans_rituals_uninscribe_single")
    public static void afterUninscribeSingleBatch(net.minecraft.server.level.ServerLevel level) { RitualFeedback.setObserverForTesting(null); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ans_rituals_uninscribe_unique")
    public static void afterUninscribeUniqueBatch(net.minecraft.server.level.ServerLevel level) { RitualFeedback.setObserverForTesting(null); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ans_rituals_uninscribe_errors")
    public static void afterUninscribeErrorsBatch(net.minecraft.server.level.ServerLevel level) { RitualFeedback.setObserverForTesting(null); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ans_rituals_uninscribe_recovery")
    public static void afterUninscribeRecoveryBatch(net.minecraft.server.level.ServerLevel level) { RitualFeedback.setObserverForTesting(null); }

    // ---- Fixtures ----------------------------------------------------------------------------

    private static void publish(String json) {
        GlyphMappingSnapshot candidate = GlyphMappingSnapshot.build(List.of(new GlyphMappingSnapshot.Source(
            new ResourceLocation("ans_gametest", "behaviour_341"), "gametest", 1000, JsonParser.parseString(json))),
            ImportedGlyphCatalog.get(), GlyphMappingSnapshot.nextGeneration());
        if (!candidate.errors().isEmpty()) throw new IllegalStateException("test behaviour file invalid: " + candidate.errors());
        GlyphMappingSnapshot.publish(candidate);
    }
}
