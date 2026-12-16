package com.otectus.arsnspells.gametest;

import com.google.gson.JsonParser;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.compat.irons.glyph.IronGlyphBridges;
import com.otectus.arsnspells.compat.jei.GlyphPressJeiRecipe;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphItem;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.GlyphAvailability;
import com.otectus.arsnspells.glyph.recipe.GlyphMappingSnapshot;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlanner;
import com.otectus.arsnspells.menu.GlyphPressMenu;
import com.otectus.arsnspells.network.GlyphPressRequestHandler;
import com.otectus.arsnspells.network.GlyphPressRevision;
import com.otectus.arsnspells.network.LoomRequestContext;
import com.otectus.arsnspells.registry.ModBlocksRegistry;
import com.otectus.arsnspells.registry.ModItemsRegistry;
import com.otectus.arsnspells.spell.ArsSpellExportUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 3.4.0: the Glyph Press, end to end in a loaded world.
 *
 * <p>Every conversion runs through the press's own job: real Iron's scrolls in, the server's
 * planner deciding, Source reserved and spent, inputs held until an atomic completion. Requests
 * go through the same handler the network packet uses. Tests that publish a different behaviour
 * snapshot or explode things own their batches, because both reach every press in the world.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class GlyphPressGameTests {
    private static final Logger LOGGER = LoggerFactory.getLogger(GlyphPressGameTests.class);
    private static final String BATCH = "ans_glyph_press";
    private static final BlockPos PRESS = new BlockPos(2, 2, 2);
    private static final String FIREBOLT = "irons_spellbooks:firebolt";

    private GlyphPressGameTests() {}

    // ---- Every profile -----------------------------------------------------------------------

    /** The press, its plate and its stored glyphs are ANS objects: they load and stay dormant without Iron's. */
    @GameTest(template = "platform", batch = BATCH)
    public static void press_storesAndReloadsItsContentsInEveryProfile(GameTestHelper helper) {
        GlyphPressBlockEntity press = place(helper);
        ItemStack glyph = new ItemStack(ForgeRegistries.ITEMS.getValue(new ImportedGlyphKey(new ResourceLocation(FIREBOLT), 2).glyphId()));
        helper.assertTrue(glyph.getItem() instanceof ImportedGlyphItem, "the imported glyph item must exist in every profile");
        IItemHandler unsided = press.getCapability(ForgeCapabilities.ITEM_HANDLER, null).orElseThrow(IllegalStateException::new);
        helper.assertTrue(unsided.insertItem(GlyphPressBlockEntity.SLOT_SCROLL, new ItemStack(Items.PAPER), false).getCount() == 1,
            "a non-scroll must never enter the scroll slot");
        helper.assertTrue(unsided.insertItem(GlyphPressBlockEntity.SLOT_PLATE, plates(2), false).isEmpty(), "plates go in");
        helper.assertTrue(unsided.insertItem(GlyphPressBlockEntity.SLOT_CATALYST, gems(3), false).isEmpty(), "gems go in");
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT, glyph.copy());
        press.addSource(1234);
        CompoundTag saved = press.saveWithFullMetadata();
        GlyphPressBlockEntity copy = new GlyphPressBlockEntity(press.getBlockPos(), press.getBlockState());
        copy.load(saved);
        helper.assertTrue(snapshot(copy).equals(snapshot(press)), "a save/load round trip must keep every slot and the Source");
        GlyphAvailability.Reason reason = GlyphAvailability.status(((ImportedGlyphItem) glyph.getItem()).definition()).reason();
        if (!IronsCompat.isLoaded()) {
            helper.assertTrue(reason == GlyphAvailability.Reason.IRONS_ABSENT, "without Iron's a stored glyph is dormant, got " + reason);
            helper.assertTrue(press.plan(null).reason() == GlyphPressPlan.Reason.NO_SCROLL, "with no scroll there is nothing to plan");
        }
        helper.succeed();
    }

    /** Survival crafting recipes for Glyph Press, Blank Glyph Plate, Spell Loom, Blank Scroll and tablets resolve as intended. */
    @GameTest(template = "platform", batch = BATCH)
    public static void recipes_pressPlateLoomScrollAndTabletsResolvePerProfile(GameTestHelper helper) {
        Level level = helper.getLevel();
        RecipeManager recipes = level.getRecipeManager();

        // Glyph Press crafting recipe is loaded iff Iron's is present.
        var pressId = new ResourceLocation(ArsNSpells.MODID, "glyph_press");
        helper.assertTrue(recipes.byKey(pressId).isPresent() == IronsCompat.isLoaded(),
            "glyph_press recipe present must equal ironsLoaded (" + IronsCompat.isLoaded() + ")");
        if (IronsCompat.isLoaded()) {
            TransientCraftingContainer pressGrid = dummyGrid(helper, 3, 3);
            ItemStack gold = new ItemStack(Items.GOLD_INGOT);
            ItemStack gem = gems(1);
            ItemStack archwood = new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("ars_nouveau", "archwood_planks")));
            ItemStack lectern = new ItemStack(Items.LECTERN);
            ItemStack obsidian = new ItemStack(Items.OBSIDIAN);
            pressGrid.setItem(0, gold.copy()); pressGrid.setItem(1, gem.copy()); pressGrid.setItem(2, gold.copy());
            pressGrid.setItem(3, archwood.copy()); pressGrid.setItem(4, lectern); pressGrid.setItem(5, archwood.copy());
            pressGrid.setItem(6, obsidian.copy()); pressGrid.setItem(7, obsidian.copy()); pressGrid.setItem(8, obsidian.copy());
            var match = recipes.getRecipeFor(RecipeType.CRAFTING, pressGrid, level);
            helper.assertTrue(match.isPresent() && match.get().getId().equals(pressId),
                "glyph_press grid must match ars_n_spells:glyph_press");
            ItemStack craftedPress = match.get().assemble(pressGrid, level.registryAccess());
            helper.assertTrue(craftedPress.is(ModBlocksRegistry.GLYPH_PRESS_ITEM.get()) && craftedPress.getCount() == 1,
                "glyph_press recipe produces 1x Glyph Press, got " + craftedPress);
        }

        // Blank Glyph Plate recipe is always present.
        TransientCraftingContainer plateGrid = dummyGrid(helper, 3, 3);
        plateGrid.setItem(0, new ItemStack(Items.SMOOTH_STONE));
        plateGrid.setItem(1, new ItemStack(Items.GOLD_NUGGET));
        plateGrid.setItem(2, new ItemStack(Items.AMETHYST_SHARD));
        var plateMatch = recipes.getRecipeFor(RecipeType.CRAFTING, plateGrid, level);
        helper.assertTrue(plateMatch.isPresent()
            && plateMatch.get().assemble(plateGrid, level.registryAccess()).is(ModItemsRegistry.blankGlyphPlate().get())
            && plateMatch.get().assemble(plateGrid, level.registryAccess()).getCount() == 2,
            "blank_glyph_plate recipe must always craft 2x plates");

        // Spell Loom & Blank Scroll recipes are always present.
        TransientCraftingContainer loomGrid = dummyGrid(helper, 3, 3);
        loomGrid.setItem(1, new ItemStack(Items.GOLD_INGOT));
        loomGrid.setItem(3, new ItemStack(Items.LAPIS_LAZULI));
        loomGrid.setItem(4, new ItemStack(Items.BOOK));
        loomGrid.setItem(5, new ItemStack(Items.LAPIS_LAZULI));
        loomGrid.setItem(6, new ItemStack(Items.OBSIDIAN));
        loomGrid.setItem(7, new ItemStack(Items.OBSIDIAN));
        loomGrid.setItem(8, new ItemStack(Items.OBSIDIAN));
        var loomMatch = recipes.getRecipeFor(RecipeType.CRAFTING, loomGrid, level);
        helper.assertTrue(loomMatch.isPresent()
            && loomMatch.get().assemble(loomGrid, level.registryAccess()).is(ModBlocksRegistry.SPELL_LOOM_ITEM.get()),
            "spell_loom recipe must always craft 1x Spell Loom");

        TransientCraftingContainer scrollGrid = dummyGrid(helper, 2, 2);
        scrollGrid.setItem(0, new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("ars_nouveau", "blank_parchment"))));
        scrollGrid.setItem(1, gems(1));
        var scrollMatch = recipes.getRecipeFor(RecipeType.CRAFTING, scrollGrid, level);
        helper.assertTrue(scrollMatch.isPresent()
            && scrollMatch.get().assemble(scrollGrid, level.registryAccess()).is(ModItemsRegistry.blankScroll().get()),
            "blank_scroll recipe must always craft 1x Blank Scroll");

        helper.assertTrue(recipes.byKey(new ResourceLocation(ArsNSpells.MODID, "apparatus/spell_uninscription")).isPresent(),
            "spell_uninscription apparatus recipe must always load");
        for (String path : new String[]{"apparatus/spell_transcription", "apparatus/spellbook_binding",
                "apparatus/mana_infusion", "apparatus/mana_well"}) {
            helper.assertTrue(recipes.byKey(new ResourceLocation(ArsNSpells.MODID, path)).isPresent() == IronsCompat.isLoaded(),
                path + " recipe presence must match ironsLoaded (" + IronsCompat.isLoaded() + ")");
        }
        helper.succeed();
    }

    /** Placing the Glyph Press, checking name/menu, and mining with pickaxe vs bare hand. */
    @GameTest(template = "platform", batch = BATCH)
    public static void press_placeOpenAndRecoverWithPickaxe(GameTestHelper helper) {
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_mine");
        helper.assertTrue(ModBlocksRegistry.GLYPH_PRESS.get().getName().getString().equals("Glyph Press")
            || ModBlocksRegistry.GLYPH_PRESS.get().getName().toString().contains("block.ars_n_spells.glyph_press"),
            "Glyph Press block exposes its translation name");
        GlyphPressMenu menu = new GlyphPressMenu(55, player.getInventory(), press, UUID.randomUUID());
        helper.assertTrue(menu.slots.size() == GlyphPressBlockEntity.SLOT_COUNT + 36, "Press menu exposes 4+36 slots");

        // Bare hand must NOT drop the block (requiresCorrectToolForDrops), while contents drop.
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_PLATE, plates(1));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(PRESS)), "survival bare hand breaks press");
        Map<Item, Integer> bareDrops = drops(helper, 3);
        helper.assertTrue(bareDrops.getOrDefault(ModBlocksRegistry.GLYPH_PRESS_ITEM.get(), 0) == 0
            && bareDrops.getOrDefault(ModItemsRegistry.blankGlyphPlate().get(), 0) == 1,
            "bare hand drops no press block but drops stored plate once: " + bareDrops);
        clearDrops(helper, 3);

        // Pickaxe MUST drop both the Glyph Press and its contents.
        GlyphPressBlockEntity rePlaced = place(helper);
        rePlaced.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_PLATE, plates(1));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(PRESS)), "survival pickaxe breaks press");
        Map<Item, Integer> pickDrops = drops(helper, 3);
        helper.assertTrue(pickDrops.getOrDefault(ModBlocksRegistry.GLYPH_PRESS_ITEM.get(), 0) == 1
            && pickDrops.getOrDefault(ModItemsRegistry.blankGlyphPlate().get(), 0) == 1,
            "pickaxe drops 1x Glyph Press and 1x plate: " + pickDrops);
        clearDrops(helper, 3);
        helper.succeed();
    }

    // ---- Conversion ------------------------------------------------------------------------

    /** The worn notebook's worked example, exactly: Firebolt I from 1 gem and 500 Source in 5 seconds. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 300)
    public static void ironsLoaded_bookExample_fireboltI_consumesExactlyItsCost(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_book_ex");
        load(helper, press, scroll(FIREBOLT, 1), plates(3), gems(5));
        press.addSource(2000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok(), "a Firebolt I scroll with plates, gems and Source must plan, got " + plan.reason());
        helper.assertTrue(plan.tier() == 1 && plan.terms().sourceCost() == 500 && plan.terms().catalystCount() == 1
                && plan.terms().durationTicks() == 100,
            "the book's example: tier I, 1 gem, 500 Source, 100 ticks; got tier " + plan.tier() + " " + plan.terms());
        helper.assertTrue(isGlyph(plan.output(), FIREBOLT, 1), "the result must be exactly Firebolt I, got " + plan.output());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        helper.assertTrue(press.state() == GlyphPressBlockEntity.State.PROCESSING && press.reservedSource() == 500
            && press.getSource() == 1500, "500 Source is reserved from the buffer at start: " + press.describe());
        helper.assertTrue(count(press, GlyphPressBlockEntity.SLOT_PLATE) == 3 && count(press, GlyphPressBlockEntity.SLOT_CATALYST) == 5
            && !press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL).isEmpty(),
            "the inputs stay in the press, untouched, until completion");
        helper.runAfterDelay(50, () -> helper.assertTrue(press.working() && press.progress() > 0 && press.progress() < 100,
            "half way the job is still engraving: " + press.describe()));
        helper.succeedWhen(() -> {
            helper.assertTrue(!press.working(), "still engraving: " + press.describe());
            helper.assertTrue(isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT), FIREBOLT, 1)
                && count(press, GlyphPressBlockEntity.SLOT_OUTPUT) == 1, "exactly one Firebolt I glyph");
            helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL).isEmpty(), "the scroll is used up");
            helper.assertTrue(count(press, GlyphPressBlockEntity.SLOT_PLATE) == 2, "exactly one plate is used");
            helper.assertTrue(count(press, GlyphPressBlockEntity.SLOT_CATALYST) == 4, "exactly one gem is used");
            helper.assertTrue(press.getSource() == 1500 && press.reservedSource() == 0, "exactly 500 Source is spent: " + press.describe());
            helper.assertTrue(press.completedCount() == 1, "one completion");
        });
    }

    /** A higher-tier level keeps its exact level and pays tier II terms (Firebolt IV is Uncommon). */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void ironsLoaded_levelIsPreserved_atTierII(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_tier_two");
        load(helper, press, scroll(FIREBOLT, 4), plates(1), gems(2));
        press.addSource(1500);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && plan.tier() == 2 && plan.terms().catalystCount() == 2 && plan.terms().sourceCost() == 1500,
            "Firebolt IV is tier II: 2 gems and 1,500 Source; got " + plan.reason() + " tier " + plan.tier() + " " + plan.terms());
        press.getItems().extractItem(GlyphPressBlockEntity.SLOT_CATALYST, 1, false);
        helper.assertTrue(press.plan(player).reason() == GlyphPressPlan.Reason.NEEDS_CATALYST,
            "one gem short must be refused as needing tier II materials");
        press.getItems().insertItem(GlyphPressBlockEntity.SLOT_CATALYST, gems(1), false);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        helper.succeedWhen(() -> {
            helper.assertTrue(!press.working(), "still engraving: " + press.describe());
            ItemStack out = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT);
            helper.assertTrue(isGlyph(out, FIREBOLT, 4), "the glyph must be exactly level 4, got " + ForgeRegistries.ITEMS.getKey(out.getItem()));
            helper.assertTrue(count(press, GlyphPressBlockEntity.SLOT_CATALYST) == 0 && press.getSource() == 0, "tier II terms are spent");
        });
    }

    /** A blocked output pauses at completion without consuming inputs or Source, then completes once cleared. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void ironsLoaded_press_blockedOutputPausesThenFinishes(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_blocked");
        load(helper, press, scroll(FIREBOLT, 1), plates(1), gems(1));
        press.addSource(500);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT, new ItemStack(Items.DIRT));
        String beforeClear = snapshot(press);
        helper.startSequence()
            .thenExecuteAfter(120, () -> {
                helper.assertTrue(press.working() && press.pause() == GlyphPressBlockEntity.Pause.OUTPUT_BLOCKED,
                    "a blocked output pauses the finished job: " + press.describe());
                helper.assertTrue(beforeClear.equals(snapshot(press)), "inputs and Source stay untouched while blocked");
                press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT, ItemStack.EMPTY);
            })
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT), FIREBOLT, 1),
                "once output clears, the Firebolt I glyph finishes cleanly"))
            .thenSucceed();
    }

    /** End-to-end vertical slice: Blank Glyph Plate + Iron's Firebolt II scroll -> Press -> learn exact level -> cast. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void ironsLoaded_press_verticalSliceFromScrollToCast(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = TouchRegressionGameTests.aimingPlayer(helper, "press_slice");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        TouchRegressionGameTests.fundArs(player);
        var key = new ImportedGlyphKey(new ResourceLocation(FIREBOLT), 2);
        var def = ImportedGlyphCatalog.get().byKey(key).orElseThrow();
        var terms = GlyphMappingSnapshot.current().pressTerms(def, GlyphAvailability.tier(def));
        load(helper, press, scroll(FIREBOLT, 2), plates(1), gems(terms.catalystCount()));
        press.addSource(terms.sourceCost());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "vertical slice job must start");
        Pig[] pigRef = {null};
        float[] pigBefore = {0.0f};
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT), FIREBOLT, 2),
                "press produces exactly Firebolt II"))
            .thenExecute(() -> {
                ItemStack glyph = press.getItems().extractItem(GlyphPressBlockEntity.SLOT_OUTPUT, 1, false);
                var part = com.otectus.arsnspells.glyph.ImportedGlyphRegistrar.part(key).orElseThrow();
                var cap = com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry.getPlayerDataCap(player)
                    .orElseThrow(IllegalStateException::new);
                helper.assertTrue(!cap.knowsGlyph(part), "player does not know Firebolt II yet");
                player.setItemInHand(InteractionHand.MAIN_HAND, glyph);
                glyph.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
                helper.assertTrue(cap.knowsGlyph(part) && player.getMainHandItem().isEmpty(),
                    "using glyph teaches Firebolt II and consumes 1 glyph");
                helper.assertTrue(!cap.knowsGlyph(com.otectus.arsnspells.glyph.ImportedGlyphRegistrar
                    .part(new ImportedGlyphKey(new ResourceLocation(FIREBOLT), 3)).orElseThrow()),
                    "learning level 2 does not teach level 3");
                Pig pig = new Pig(net.minecraft.world.entity.EntityType.PIG, helper.getLevel());
                var pigPos = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 2.0, 2.5));
                pig.moveTo(pigPos.x, pigPos.y, pigPos.z);
                helper.getLevel().addFreshEntity(pig);
                pigBefore[0] = pig.getHealth();
                pigRef[0] = pig;
                TouchRegressionGameTests.aimAt(player, pig.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, player, new com.hollingsworth.arsnouveau.api.spell.Spell(
                    com.hollingsworth.arsnouveau.common.spell.method.MethodTouch.INSTANCE, part));
            })
            .thenWaitUntil(() -> helper.assertTrue(
                pigRef[0].getHealth() < pigBefore[0] || pigRef[0].isRemoved() || pigRef[0].isOnFire(),
                "learned Firebolt II glyph casts at the touched pig"))
            .thenSucceed();
    }

    /** JEI Press recipe listing must respect enable_glyph_press = false (matching NeoForge). */
    @GameTest(template = "platform", batch = "ans_glyph_press_jei_gate")
    public static void ironsLoaded_jeiPressRecipesRespectPressEnabledConfig(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        boolean before = AnsConfig.ENABLE_GLYPH_PRESS.get();
        try {
            TestConfig.set(AnsConfig.ENABLE_GLYPH_PRESS, true);
            helper.assertTrue(!GlyphPressJeiRecipe.build().isEmpty(),
                "with enable_glyph_press=true, JEI press conversions are populated");
            TestConfig.set(AnsConfig.ENABLE_GLYPH_PRESS, false);
            helper.assertTrue(GlyphPressJeiRecipe.build().isEmpty(),
                "with enable_glyph_press=false, JEI press conversions must be empty");
        } finally {
            TestConfig.set(AnsConfig.ENABLE_GLYPH_PRESS, before);
        }
        helper.succeed();
    }

    /** Every input that is not exactly one valid spell is refused with its own reason, and nothing moves. */
    @GameTest(template = "platform", batch = BATCH)
    public static void ironsLoaded_refusesEveryScrollThatIsNotOneValidSpell(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_refusals");
        int max = IronsGlyphTestSupport.maxLevel(FIREBOLT);
        Map<String, Object[]> cases = new java.util.LinkedHashMap<>();
        cases.put("bare scroll", new Object[]{IronsGlyphTestSupport.bareScroll(), GlyphPressPlan.Reason.BLANK_SCROLL});
        cases.put("empty container", new Object[]{IronsGlyphTestSupport.emptyContainerScroll(), GlyphPressPlan.Reason.BLANK_SCROLL});
        cases.put("none spell", new Object[]{IronsGlyphTestSupport.noneScroll(), GlyphPressPlan.Reason.BLANK_SCROLL});
        cases.put("two spells", new Object[]{IronsGlyphTestSupport.scrollWith(2, new String[]{FIREBOLT, "irons_spellbooks:heal"},
            new int[]{1, 1}), GlyphPressPlan.Reason.MULTIPLE_SPELLS});
        cases.put("two-slot scroll, one spell", new Object[]{IronsGlyphTestSupport.scrollWith(2, new String[]{FIREBOLT}, new int[]{1}),
            GlyphPressPlan.Reason.MULTIPLE_SPELLS});
        cases.put("level above max", new Object[]{IronsGlyphTestSupport.scrollHolding(FIREBOLT, max + 1), GlyphPressPlan.Reason.INVALID_LEVEL});
        cases.put("ANS proxy", new Object[]{IronsGlyphTestSupport.proxyScroll(), GlyphPressPlan.Reason.PROXY_SPELL});
        cases.put("exported Ars spell", new Object[]{ArsSpellExportUtil.createIronsScrollCarrier(
            new com.hollingsworth.arsnouveau.api.spell.Spell(com.hollingsworth.arsnouveau.common.spell.method.MethodSelf.INSTANCE,
                com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE), "Export", "arcane", "spell/heal", ""),
            GlyphPressPlan.Reason.ARS_EXPORT});
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_PLATE, plates(2));
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_CATALYST, gems(8));
        press.addSource(4000);
        for (Map.Entry<String, Object[]> entry : cases.entrySet()) {
            ItemStack input = (ItemStack) entry.getValue()[0];
            GlyphPressPlan.Reason expected = (GlyphPressPlan.Reason) entry.getValue()[1];
            helper.assertTrue(!input.isEmpty(), entry.getKey() + ": fixture must be a real scroll");
            press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, input.copy());
            String before = snapshot(press);
            String reason = press.start(player);
            helper.assertTrue(expected.code().equals(reason), entry.getKey() + " must be refused as " + expected.code() + ", got " + reason);
            helper.assertTrue(!press.working() && before.equals(snapshot(press)), entry.getKey() + ": a refusal must move nothing");
        }
        // A non-scroll never reaches the slot, and the planner refuses one handed to it directly.
        helper.assertTrue(GlyphPressPlanner.plan(new ItemStack(Items.BOOK), plates(1), gems(1), ItemStack.EMPTY, player, 4000).reason()
            == GlyphPressPlan.Reason.NOT_A_SCROLL, "a book is not an Iron's scroll");
        helper.succeed();
    }

    /** Iron's learning requirement binds the player who starts the job; an upstream disable binds everyone. */
    @GameTest(template = "platform", batch = BATCH)
    public static void ironsLoaded_enforcesIronsLearningAndUpstreamDisables(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_learning");
        load(helper, press, scroll("irons_spellbooks:abyssal_shroud", 1), plates(1), gems(4));
        press.addSource(3000);
        String before = snapshot(press);
        String refused = press.start(player);
        helper.assertTrue(GlyphPressPlan.Reason.REQUIRES_LEARNING.code().equals(refused),
            "an unlearned eldritch spell must be refused for this player, got " + refused);
        helper.assertTrue(before.equals(snapshot(press)), "the refusal moved items");
        IronsGlyphTestSupport.learn(player, "irons_spellbooks:abyssal_shroud");
        helper.assertTrue(press.plan(player).ok(), "once learned in Iron's, the same press plans it: " + press.plan(player).reason());

        // Cloud of Regeneration ships disabled in Iron's own spell config.
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, scroll("irons_spellbooks:cloud_of_regeneration", 1));
        helper.assertTrue(press.plan(player).reason() == GlyphPressPlan.Reason.SPELL_DISABLED,
            "a spell Iron's disables must be refused, got " + press.plan(player).reason());
        helper.succeed();
    }

    // ---- Requests, viewers and locks -------------------------------------------------------

    /** Two viewers see one job; replayed, stale and duplicate requests change nothing; either can cancel. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void ironsLoaded_twoViewersShareOneJobAndRequestsAreGuarded(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer a = player(helper, "press_viewer_a");
        ServerPlayer b = player(helper, "press_viewer_b");
        load(helper, press, scroll(FIREBOLT, 1), plates(1), gems(1));
        press.addSource(500);
        GlyphPressMenu menuA = new GlyphPressMenu(41, a.getInventory(), press, UUID.randomUUID());
        GlyphPressMenu menuB = new GlyphPressMenu(42, b.getInventory(), press, UUID.randomUUID());
        a.containerMenu = menuA;
        b.containerMenu = menuB;
        String inputs = snapshot(press);
        UUID replayed = UUID.randomUUID();
        helper.startSequence()
            .thenExecute(() -> {
                String started = GlyphPressRequestHandler.execute(a, context(menuA, replayed, GlyphPressRevision.of(menuA)),
                    GlyphPressRequestHandler.ACTION_START);
                helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(started), "viewer A starts the job, got " + started);
                helper.assertTrue(menuA.state() == GlyphPressBlockEntity.State.PROCESSING
                    && menuB.state() == GlyphPressBlockEntity.State.PROCESSING, "both viewers see the one job");
                String replay = GlyphPressRequestHandler.execute(a, context(menuA, replayed, GlyphPressRevision.of(menuA)),
                    GlyphPressRequestHandler.ACTION_START);
                helper.assertTrue(GlyphPressRequestHandler.REJECTED.equals(replay), "a replayed request id is rejected, got " + replay);
            })
            .thenExecuteAfter(5, () -> {
                String second = GlyphPressRequestHandler.execute(b, context(menuB, UUID.randomUUID(), GlyphPressRevision.of(menuB)),
                    GlyphPressRequestHandler.ACTION_START);
                helper.assertTrue(GlyphPressBlockEntity.ALREADY_WORKING.equals(second), "viewer B cannot start a second job, got " + second);
            })
            .thenExecuteAfter(5, () -> {
                String stale = GlyphPressRequestHandler.execute(b, context(menuB, UUID.randomUUID(), "0".repeat(64)),
                    GlyphPressRequestHandler.ACTION_CANCEL);
                helper.assertTrue(GlyphPressRequestHandler.STALE.equals(stale), "a stale revision is refused, got " + stale);
                helper.assertTrue(press.working(), "a stale cancel must not cancel");
            })
            .thenExecuteAfter(5, () -> {
                String cancelled = GlyphPressRequestHandler.execute(b, context(menuB, UUID.randomUUID(), GlyphPressRevision.of(menuB)),
                    GlyphPressRequestHandler.ACTION_CANCEL);
                helper.assertTrue(GlyphPressBlockEntity.CANCELLED.equals(cancelled), "viewer B may cancel, got " + cancelled);
                helper.assertTrue(!press.working() && inputs.equals(snapshot(press)),
                    "cancel returns the inputs untouched and the reserved Source to the buffer: " + press.describe());
                a.containerMenu = a.inventoryMenu;
                b.containerMenu = b.inventoryMenu;
            })
            .thenSucceed();
    }

    /** A running job's inputs cannot be taken, swapped, thrown or topped up through the menu. */
    @GameTest(template = "platform", batch = BATCH)
    public static void ironsLoaded_menuCannotTouchLockedInputs(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_menu_lock");
        load(helper, press, scroll(FIREBOLT, 1), plates(2), gems(3));
        press.addSource(500);
        GlyphPressMenu menu = new GlyphPressMenu(43, player.getInventory(), press, UUID.randomUUID());
        player.containerMenu = menu;
        player.getInventory().setItem(0, gems(10));
        int hotbarZero = GlyphPressBlockEntity.SLOT_COUNT + 27;
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        String locked = snapshot(press);
        helper.assertTrue(menu.quickMoveStack(player, hotbarZero).isEmpty() && player.getInventory().getItem(0).getCount() == 10,
            "shift-click must not top up a locked catalyst stack");
        menu.clicked(GlyphPressBlockEntity.SLOT_CATALYST, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty(), "a locked input cannot be picked up");
        menu.clicked(GlyphPressBlockEntity.SLOT_SCROLL, 0, ClickType.QUICK_MOVE, player);
        menu.clicked(GlyphPressBlockEntity.SLOT_PLATE, 0, ClickType.SWAP, player);
        menu.clicked(GlyphPressBlockEntity.SLOT_PLATE, 0, ClickType.THROW, player);
        helper.assertTrue(locked.equals(snapshot(press)) && press.working(), "no menu action may change a running job's inputs");
        press.cancel("test");
        helper.assertTrue(!menu.quickMoveStack(player, hotbarZero).isEmpty() && count(press, GlyphPressBlockEntity.SLOT_CATALYST) > 3,
            "once cancelled the catalyst slot accepts shift-clicked gems again");
        player.containerMenu = player.inventoryMenu;
        helper.succeed();
    }

    /** Hoppers stage inputs by face and take only the result; a job's inputs refuse them, simulated or real. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void ironsLoaded_hoppersStageInputsAndTakeOnlyTheGlyph(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_hoppers");
        BlockPos above = PRESS.above(), below = PRESS.below(), west = PRESS.west();
        helper.setBlock(above, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        helper.setBlock(west, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
        helper.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity top = (HopperBlockEntity) helper.getBlockEntity(above);
        HopperBlockEntity side = (HopperBlockEntity) helper.getBlockEntity(west);
        HopperBlockEntity bottom = (HopperBlockEntity) helper.getBlockEntity(below);
        top.setItem(0, scroll(FIREBOLT, 1));
        side.setItem(0, plates(1));
        side.setItem(1, gems(1));
        press.addSource(500);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(count(press, GlyphPressBlockEntity.SLOT_PLATE) == 1
                && count(press, GlyphPressBlockEntity.SLOT_CATALYST) == 1
                && !press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL).isEmpty(),
                "the top hopper supplies the scroll and the side hopper the plate and gem"))
            .thenExecute(() -> {
                helper.assertTrue(isEmpty(bottom), "the bottom hopper must never pull an input");
                helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
                top.setItem(0, scroll(FIREBOLT, 2));
                side.setItem(1, gems(4));
                for (Direction face : Direction.values()) {
                    IItemHandler handler = press.getCapability(ForgeCapabilities.ITEM_HANDLER, face).orElseThrow(IllegalStateException::new);
                    for (int slot = GlyphPressBlockEntity.SLOT_SCROLL; slot <= GlyphPressBlockEntity.SLOT_CATALYST; slot++) {
                        helper.assertTrue(handler.extractItem(slot, 64, true).isEmpty(), face + " may not extract input " + slot);
                        helper.assertTrue(handler.insertItem(slot, slot == 0 ? scroll(FIREBOLT, 3) : slot == 1 ? plates(1) : gems(1), true)
                            .getCount() == 1, face + " may not insert into locked input " + slot);
                    }
                }
            })
            .thenWaitUntil(() -> helper.assertTrue(press.completedCount() == 1 && !press.working(), "the job completes"))
            .thenWaitUntil(() -> helper.assertTrue(countIn(bottom, null) == 1, "the bottom hopper takes the glyph"))
            .thenExecute(() -> helper.assertTrue(countIn(bottom, glyphItem(FIREBOLT, 1)) == 1,
                "the bottom hopper holds exactly the Firebolt I glyph and nothing else"))
            .thenSucceed();
    }

    // ---- Lifecycle -------------------------------------------------------------------------

    /** Save mid-job, load into a fresh entity: the same job resumes; a completed one never replays. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 300)
    public static void ironsLoaded_persistsMidJobAndNeverReplaysACompletedOne(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_persist");
        load(helper, press, scroll(FIREBOLT, 1), plates(1), gems(1));
        press.addSource(700);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        helper.startSequence()
            .thenExecuteAfter(30, () -> {
                CompoundTag saved = press.saveWithFullMetadata();
                GlyphPressBlockEntity copy = new GlyphPressBlockEntity(press.getBlockPos(), press.getBlockState());
                copy.load(saved);
                helper.assertTrue(press.jobId() != null && press.jobId().equals(copy.jobId()), "the job identity persists");
                helper.assertTrue(copy.progress() == press.progress() && copy.reservedSource() == press.reservedSource()
                    && copy.getSource() == press.getSource() && snapshot(copy).equals(snapshot(press)),
                    "progress, reservation, Source and items persist together");
                // A save whose inputs no longer match the job (an edited world) is cancelled, never completed.
                CompoundTag edited = saved.copy();
                CompoundTag items = edited.getCompound("items");
                net.minecraft.nbt.ListTag list = items.getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
                list.removeIf(tag -> ((CompoundTag) tag).getInt("Slot") == GlyphPressBlockEntity.SLOT_SCROLL);
                BlockPos other = new BlockPos(0, 2, 0);
                GlyphPressBlockEntity restored = place(helper, other);
                restored.load(edited);
                helper.assertTrue(restored.working(), "the edited job loads");
                GlyphPressBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(other), restored.getBlockState(), restored);
                helper.assertTrue(!restored.working() && restored.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).isEmpty(),
                    "a restored job whose inputs changed is cancelled on its first tick, with no output");
                helper.assertTrue(restored.getSource() == 700, "and its reserved Source returns to the buffer: " + restored.describe());
            })
            .thenWaitUntil(() -> helper.assertTrue(press.completedCount() == 1, "the original job completes"))
            .thenExecute(() -> {
                GlyphPressBlockEntity copy = new GlyphPressBlockEntity(press.getBlockPos(), press.getBlockState());
                copy.load(press.saveWithFullMetadata());
                helper.assertTrue(!copy.working() && count(copy, GlyphPressBlockEntity.SLOT_OUTPUT) == 1,
                    "a completed job is not in the save: reloading never produces a second glyph");
            })
            .thenSucceed();
    }

    /** Breaking a working press drops its inputs once, no glyph, and itself. */
    @GameTest(template = "platform", batch = BATCH)
    public static void ironsLoaded_breakingAWorkingPressDropsItsInputsOnce(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_break");
        load(helper, press, scroll(FIREBOLT, 1), plates(3), gems(5));
        press.addSource(500);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        helper.getLevel().destroyBlock(helper.absolutePos(PRESS), true);
        Map<Item, Integer> drops = drops(helper, 3);
        assertDroppedOnce(helper, drops);
        helper.assertTrue(drops.getOrDefault(ModBlocksRegistry.GLYPH_PRESS_ITEM.get(), 0) == 1, "the press itself drops once, got " + drops);
        helper.succeed();
    }

    /** The same through an explosion. Its own batch: the blast reaches past this test's platform. */
    @GameTest(template = "platform", batch = "ans_glyph_press_explosion")
    public static void ironsLoaded_explodingAWorkingPressDropsItsInputsOnce(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_explode");
        load(helper, press, scroll(FIREBOLT, 1), plates(3), gems(5));
        press.addSource(500);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
        var center = helper.absoluteVec(net.minecraft.world.phys.Vec3.atCenterOf(PRESS));
        helper.getLevel().explode(null, center.x, center.y, center.z, 4.0f, Level.ExplosionInteraction.BLOCK);
        helper.assertTrue(!(helper.getBlockEntity(PRESS) instanceof GlyphPressBlockEntity), "the blast must destroy the press");
        Map<Item, Integer> drops = drops(helper, 8);
        assertDroppedOnce(helper, drops);
        // The block's own loot is subject to explosion decay; its contents never are.
        helper.assertTrue(drops.getOrDefault(ModBlocksRegistry.GLYPH_PRESS_ITEM.get(), 0) <= 1, "the press drops at most once, got " + drops);
        helper.succeed();
    }

    // ---- Source -----------------------------------------------------------------------------

    /** An idle press never looks for Source; a working one draws exactly its cost from a nearby jar. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void ironsLoaded_drawsSourceFromANearbyJarOnlyWhileWorking(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_source");
        BlockPos jarPos = new BlockPos(2, 2, 4);
        helper.setBlock(jarPos, com.hollingsworth.arsnouveau.setup.registry.BlockRegistry.SOURCE_JAR.get().defaultBlockState());
        var jar = (com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile) helper.getBlockEntity(jarPos);
        jar.setSource(2000);
        load(helper, press, scroll(FIREBOLT, 1), plates(1), gems(1));
        helper.startSequence()
            .thenExecuteAfter(60, () -> {
                helper.assertTrue(press.sourceScanCount() == 0 && jar.getSource() == 2000,
                    "an idle press, however long it sits, never looks for Source: scans " + press.sourceScanCount());
                helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job starts with an empty buffer");
                helper.assertTrue(press.reservedSource() == 0 && press.getSource() == 0,
                    "the buffer is empty, so nothing is reserved yet: " + press.describe());
            })
            .thenWaitUntil(() -> helper.assertTrue(press.completedCount() == 1, "the job completes on the jar's Source: " + press.describe()))
            .thenExecute(() -> {
                helper.assertTrue(jar.getSource() == 1500, "exactly 500 Source must leave the jar, it holds " + jar.getSource());
                helper.assertTrue(isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT), FIREBOLT, 1), "the glyph");
                int scans = press.sourceScanCount();
                helper.assertTrue(scans >= 1 && scans <= 3, "lookups are bounded by the scan interval, made " + scans);
            })
            .thenSucceed();
    }

    /**
     * 100 idle presses cost nothing but their ticker's early return: no Source lookups, no plans.
     * Logged as {@code [ANS-PressPerf]} so the run's log records the measurement.
     */
    @GameTest(template = "press_hall", batch = BATCH, timeoutTicks = 200)
    public static void ironsLoaded_performance_hundredIdlePressesDoNoWork(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        List<GlyphPressBlockEntity> presses = new ArrayList<>();
        for (int x = 1; x <= 10; x++)
            for (int z = 1; z <= 10; z++) presses.add(place(helper, new BlockPos(x, 2, z)));
        BlockPos jarPos = new BlockPos(0, 2, 0);
        helper.setBlock(jarPos, com.hollingsworth.arsnouveau.setup.registry.BlockRegistry.SOURCE_JAR.get().defaultBlockState());
        ((com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile) helper.getBlockEntity(jarPos)).setSource(10000);
        helper.startSequence()
            .thenExecuteAfter(100, () -> {
                int scans = presses.stream().mapToInt(GlyphPressBlockEntity::sourceScanCount).sum();
                helper.assertTrue(scans == 0, "100 idle presses over 100 ticks must make no Source lookups, made " + scans);
                Level level = helper.getLevel();
                long started = System.nanoTime();
                int rounds = 200;
                for (int round = 0; round < rounds; round++)
                    for (GlyphPressBlockEntity press : presses)
                        GlyphPressBlockEntity.serverTick(level, press.getBlockPos(), press.getBlockState(), press);
                double nanosPerTick = (System.nanoTime() - started) / (double) (rounds * presses.size());
                LOGGER.info("[ANS-PressPerf] idle_presses={} rounds={} avg_ns_per_idle_press_tick={} source_lookups={}",
                    presses.size(), rounds, String.format(java.util.Locale.ROOT, "%.1f", nanosPerTick), scans);
            })
            .thenSucceed();
    }

    // ---- Behaviour reloads (own batch: a published snapshot reaches every press) -------------

    /** A reload that disables the spell or changes its price cancels the running job at once; an unrelated one does not. */
    @GameTest(template = "platform", batch = "ans_glyph_press_reload", timeoutTicks = 200)
    public static void ironsLoaded_behaviourReloadInvalidatesOnlyAffectedJobs(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_reload");
        load(helper, press, scroll(FIREBOLT, 1), plates(1), gems(1));
        press.addSource(500);
        String inputs = snapshot(press);
        GlyphMappingSnapshot original = GlyphMappingSnapshot.current();
        helper.startSequence()
            .thenExecute(restoring(original, () -> {
                helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job must start");
                publish("{\"schema_version\":1,\"type\":\"ars_n_spells:policy\",\"deny_spells\":[\"irons_spellbooks:heal\"]}");
            }))
            .thenExecuteAfter(3, restoring(original, () -> helper.assertTrue(press.working(), "a reload about another spell must leave the job running")))
            .thenExecute(restoring(original, () -> publish("{\"schema_version\":1,\"spell\":\"irons_spellbooks:firebolt\",\"levels\":{\"1\":{\"source_cost\":600}}}")))
            .thenExecuteAfter(2, restoring(original, () -> {
                helper.assertTrue(!press.working(), "a reload that reprices this level must end the job: " + press.describe());
                helper.assertTrue(inputs.equals(snapshot(press)), "cleanly: inputs and Source as before the start");
                GlyphMappingSnapshot.publish(original);
                helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "the job starts again");
                publish("{\"schema_version\":1,\"type\":\"ars_n_spells:policy\",\"deny_spells\":[\"irons_spellbooks:firebolt\"]}");
            }))
            .thenExecuteAfter(2, restoring(original, () -> {
                helper.assertTrue(!press.working() && inputs.equals(snapshot(press)), "a reload that disables the spell ends the job cleanly");
                helper.assertTrue(press.plan(player).reason() == GlyphPressPlan.Reason.DISABLED_BY_PACK, "and the press now refuses it, naming the pack");
                // An allowlist naming a spell Iron's itself disables cannot enable it.
                publish("{\"schema_version\":1,\"type\":\"ars_n_spells:policy\",\"allow_spells\":[\"irons_spellbooks:cloud_of_regeneration\"]}");
                press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, scroll("irons_spellbooks:cloud_of_regeneration", 1));
                helper.assertTrue(press.plan(player).reason() == GlyphPressPlan.Reason.SPELL_DISABLED,
                    "an ANS allowlist must not override Iron's own disable, got " + press.plan(player).reason());
                GlyphMappingSnapshot.publish(original);
            }))
            .thenSucceed();
    }

    /** B1: 40 synced slots even with null BE, 1-scroll limit on both sides, and detached BE rejection on replace. */
    @GameTest(template = "platform", batch = BATCH)
    public static void pressMenu_scrollLimitDetachedEntityAndClientSlotsMatch(GameTestHelper helper) {
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer player = player(helper, "press_b1_slots");
        player.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2.0, 2.5)));
        GlyphPressMenu server = new GlyphPressMenu(61, player.getInventory(), press, UUID.randomUUID());
        net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        buf.writeBlockPos(helper.absolutePos(new BlockPos(4, 2, 4)));
        buf.writeUUID(server.sessionId());
        GlyphPressMenu client = new GlyphPressMenu(61, player.getInventory(), buf);

        helper.assertTrue(server.slots.size() == GlyphPressBlockEntity.SLOT_COUNT + 36
            && client.slots.size() == server.slots.size(),
            "client and server menus must always construct identical 40 slots");
        helper.assertTrue(server.getSlot(GlyphPressBlockEntity.SLOT_SCROLL).getMaxStackSize() == 1
            && client.getSlot(GlyphPressBlockEntity.SLOT_SCROLL).getMaxStackSize() == 1,
            "both server and client scroll slots must limit stack size to 1");
        helper.assertTrue(server.stillValid(player), "menu is valid beside its own press");
        helper.setBlock(PRESS, Blocks.AIR);
        helper.setBlock(PRESS, ModBlocksRegistry.GLYPH_PRESS.get().defaultBlockState());
        helper.assertTrue(!server.stillValid(player),
            "detached press menu must stay invalid even if an identical block is placed at the same pos");
        helper.succeed();
    }

    /** B2: Stale cancel after job 2 starts with identical stacks is refused, progress leaves revision valid, and learning updates immediately. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 240)
    public static void ironsLoaded_twoViewersStaleCancelAndLearningInvalidation(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        ServerPlayer a = player(helper, "press_b2_a");
        ServerPlayer b = player(helper, "press_b2_b");
        load(helper, press, scroll("irons_spellbooks:abyssal_shroud", 1), plates(2), gems(8));
        press.addSource(4000);
        GlyphPressMenu menuA = new GlyphPressMenu(62, a.getInventory(), press, UUID.randomUUID());
        GlyphPressMenu menuB = new GlyphPressMenu(63, b.getInventory(), press, UUID.randomUUID());
        a.containerMenu = menuA;
        b.containerMenu = menuB;

        helper.assertTrue(menuA.reason() == GlyphPressPlan.Reason.REQUIRES_LEARNING,
            "unlearned spell starts as REQUIRES_LEARNING, got " + menuA.reason());
        IronsGlyphTestSupport.learn(a, "irons_spellbooks:abyssal_shroud");
        helper.assertTrue(menuA.reason() == GlyphPressPlan.Reason.OK,
            "learning the spell elsewhere must invalidate cached plan immediately, got " + menuA.reason());
        IronsGlyphTestSupport.learn(b, "irons_spellbooks:abyssal_shroud");

        String staleStartRev = GlyphPressRevision.of(menuA);
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(
            GlyphPressRequestHandler.execute(a, context(menuA, UUID.randomUUID(), staleStartRev),
                GlyphPressRequestHandler.ACTION_START)),
            "job 1 must start");
        String job1CancelRev = GlyphPressRevision.of(menuA);
        int reservedAfterJob1 = press.reservedSource();

        helper.startSequence()
            .thenExecuteAfter(2, () -> {
                helper.assertTrue(job1CancelRev.equals(GlyphPressRevision.of(menuA)),
                    "progress ticks must not spuriously invalidate the active cancel revision");
                helper.assertTrue(GlyphPressRequestHandler.REJECTED.equals(
                    GlyphPressRequestHandler.execute(a, context(menuA, UUID.randomUUID(), job1CancelRev), 99)),
                    "unknown action must return REJECTED");
                helper.assertTrue(press.working(), "unknown action must leave running job intact");
                helper.assertTrue(GlyphPressBlockEntity.CANCELLED.equals(
                    GlyphPressRequestHandler.execute(b, context(menuB, UUID.randomUUID(), GlyphPressRevision.of(menuB)),
                        GlyphPressRequestHandler.ACTION_CANCEL)),
                    "viewer B cancels job 1");
                helper.assertTrue(GlyphPressRequestHandler.STALE.equals(
                    GlyphPressRequestHandler.execute(a, context(menuA, UUID.randomUUID(), staleStartRev),
                        GlyphPressRequestHandler.ACTION_START)),
                    "stale start revision from before job 1 cannot start job 2 after start/cancel cycle");
                helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(
                    GlyphPressRequestHandler.execute(b, context(menuB, UUID.randomUUID(), GlyphPressRevision.of(menuB)),
                        GlyphPressRequestHandler.ACTION_START)),
                    "viewer B starts job 2 with identical inputs");
                int reservedAfterJob2 = press.reservedSource();
                String delayedCancel = GlyphPressRequestHandler.execute(
                    a, context(menuA, UUID.randomUUID(), job1CancelRev), GlyphPressRequestHandler.ACTION_CANCEL);
                helper.assertTrue(GlyphPressRequestHandler.STALE.equals(delayedCancel),
                    "delayed cancel captured for job 1 must return STALE against job 2, got " + delayedCancel);
                helper.assertTrue(press.working() && press.reservedSource() == reservedAfterJob2
                    && reservedAfterJob2 == reservedAfterJob1,
                    "job 2 and its reserved Source must survive a stale cancel from job 1");
                press.cancel("test_done");
                a.containerMenu = a.inventoryMenu;
                b.containerMenu = b.inventoryMenu;
            })
            .thenSucceed();
    }

    /** B3: Renamed output glyph blocks without clobbering and addSource(Integer.MAX_VALUE) does not wrap buffer negative. */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void ironsLoaded_preservesIncompatibleOutputAndPreventsSourceOverflow(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        GlyphPressBlockEntity press = place(helper);
        press.addSource(250);
        press.addSource(Integer.MAX_VALUE);
        helper.assertTrue(press.getSource() >= 250 && press.getSource() <= press.capacity(),
            "addSource(Integer.MAX_VALUE) must saturate cleanly without wrapping buffer to 0, got " + press.getSource());

        ServerPlayer player = player(helper, "press_b3_out");
        load(helper, press, scroll(FIREBOLT, 1), plates(1), gems(4));
        ItemStack customOutput = new ItemStack(glyphItem(FIREBOLT, 1), 1);
        customOutput.setHoverName(Component.literal("Custom Renamed Glyph"));
        press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT, customOutput);
        helper.assertTrue(press.plan(player).reason() == GlyphPressPlan.Reason.OUTPUT_FULL,
            "renamed output glyph of matching ID must refuse as OUTPUT_FULL, got " + press.plan(player).reason());
        helper.assertTrue("Custom Renamed Glyph".equals(
            press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).getHoverName().getString()),
            "custom output metadata must remain untouched");
        helper.succeed();
    }

    // ---- Fixtures --------------------------------------------------------------------------

    static GlyphPressBlockEntity place(GameTestHelper helper) {
        return place(helper, PRESS);
    }

    static GlyphPressBlockEntity place(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, ModBlocksRegistry.GLYPH_PRESS.get().defaultBlockState());
        return (GlyphPressBlockEntity) helper.getBlockEntity(pos);
    }

    static ServerPlayer player(GameTestHelper helper, String scenario) {
        ServerPlayer player = CrossCastGameTests.scenarioPlayer(helper, scenario);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static ItemStack scroll(String spell, int level) {
        ItemStack scroll = IronGlyphBridges.get().filledScroll(new ResourceLocation(spell), level);
        if (scroll.isEmpty()) throw new IllegalStateException("Iron's could not build a " + spell + " " + level + " scroll");
        return scroll;
    }

    static ItemStack plates(int count) {
        return new ItemStack(ModItemsRegistry.blankGlyphPlate().get(), count);
    }

    static ItemStack gems(int count) {
        return new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("ars_nouveau", "source_gem")), count);
    }

    static void load(GameTestHelper helper, GlyphPressBlockEntity press, ItemStack scroll, ItemStack plates, ItemStack gems) {
        helper.assertTrue(press.getItems().insertItem(GlyphPressBlockEntity.SLOT_SCROLL, scroll, false).isEmpty(), "scroll accepted");
        helper.assertTrue(press.getItems().insertItem(GlyphPressBlockEntity.SLOT_PLATE, plates, false).isEmpty(), "plates accepted");
        helper.assertTrue(press.getItems().insertItem(GlyphPressBlockEntity.SLOT_CATALYST, gems, false).isEmpty(), "gems accepted");
    }

    static Item glyphItem(String spell, int level) {
        return ForgeRegistries.ITEMS.getValue(new ImportedGlyphKey(new ResourceLocation(spell), level).glyphId());
    }

    static boolean isGlyph(ItemStack stack, String spell, int level) {
        return !stack.isEmpty() && stack.is(glyphItem(spell, level));
    }

    static int count(GlyphPressBlockEntity press, int slot) {
        return press.getItems().getStackInSlot(slot).getCount();
    }

    /** Every slot (item, count, tag) and the Source buffer, for "nothing moved" assertions. */
    static String snapshot(GlyphPressBlockEntity press) {
        StringBuilder out = new StringBuilder();
        for (int slot = 0; slot < GlyphPressBlockEntity.SLOT_COUNT; slot++) {
            ItemStack stack = press.getItems().getStackInSlot(slot);
            out.append(slot).append('=').append(ForgeRegistries.ITEMS.getKey(stack.getItem())).append('x').append(stack.getCount())
                .append(stack.hasTag() ? stack.getTag().toString() : "").append(';');
        }
        return out.append("source=").append(press.getSource()).toString();
    }

    private static LoomRequestContext context(GlyphPressMenu menu, UUID request, String revision) {
        return new LoomRequestContext(menu.containerId, menu.sessionId(), request, revision, com.otectus.arsnspells.glyph.behavior.GlyphBehavior.digest());
    }

    private static void publish(String json) {
        GlyphMappingSnapshot candidate = GlyphMappingSnapshot.build(List.of(new GlyphMappingSnapshot.Source(
            new ResourceLocation("ans_gametest", "behaviour"), "gametest", 1000, JsonParser.parseString(json))),
            ImportedGlyphCatalog.get(), GlyphMappingSnapshot.nextGeneration());
        if (!candidate.errors().isEmpty()) throw new IllegalStateException("test behaviour file invalid: " + candidate.errors());
        GlyphMappingSnapshot.publish(candidate);
    }

    /** Run {@code step}; if it fails, put the original behaviour snapshot back before the failure propagates. */
    private static Runnable restoring(GlyphMappingSnapshot original, Runnable step) {
        return () -> {
            try {
                step.run();
            } catch (RuntimeException | Error failure) {
                GlyphMappingSnapshot.publish(original);
                throw failure;
            }
        };
    }

    private static boolean isEmpty(HopperBlockEntity hopper) {
        return countIn(hopper, null) == 0;
    }

    private static int countIn(HopperBlockEntity hopper, Item item) {
        int total = 0;
        for (int i = 0; i < hopper.getContainerSize(); i++) {
            ItemStack stack = hopper.getItem(i);
            if (!stack.isEmpty() && (item == null || stack.is(item))) total += stack.getCount();
        }
        return total;
    }

    private static Map<Item, Integer> drops(GameTestHelper helper, int radius) {
        AABB area = new AABB(helper.absolutePos(PRESS)).inflate(radius);
        Map<Item, Integer> counts = new HashMap<>();
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class, area))
            counts.merge(entity.getItem().getItem(), entity.getItem().getCount(), Integer::sum);
        return counts;
    }

    private static void assertDroppedOnce(GameTestHelper helper, Map<Item, Integer> drops) {
        Item scroll = ForgeRegistries.ITEMS.getValue(GlyphPressPlanner.IRONS_SCROLL);
        helper.assertTrue(drops.getOrDefault(scroll, 0) == 1, "exactly one scroll must drop, got " + drops);
        helper.assertTrue(drops.getOrDefault(ModItemsRegistry.blankGlyphPlate().get(), 0) == 3, "exactly the three plates, got " + drops);
        helper.assertTrue(drops.getOrDefault(gems(1).getItem(), 0) == 5, "exactly the five gems, got " + drops);
        helper.assertTrue(drops.getOrDefault(glyphItem(FIREBOLT, 1), 0) == 0, "no glyph from an unfinished job, got " + drops);
    }

    private static void clearDrops(GameTestHelper helper, int radius) {
        AABB area = new AABB(helper.absolutePos(PRESS)).inflate(radius);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
    }

    private static TransientCraftingContainer dummyGrid(GameTestHelper helper, int width, int height) {
        return new TransientCraftingContainer(
            new net.minecraft.world.inventory.CraftingMenu(0, player(helper, "recipe_probe").getInventory()),
            width, height);
    }
}
