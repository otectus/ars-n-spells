package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.mojang.authlib.GameProfile;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.rituals.AnsRitual;
import com.otectus.arsnspells.rituals.ManaInfusionRitual;
import com.otectus.arsnspells.rituals.SpellTranscriptionRitual;
import com.otectus.arsnspells.rituals.SpellUninscriptionRitual;
import com.otectus.arsnspells.rituals.SpellbookBindingRitual;
import com.otectus.arsnspells.spell.ArsSpellExportUtil;
import com.otectus.arsnspells.spell.CrossModSpellComponents;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Drives ANS rituals through their <em>real lifecycle</em> on a real Ritual Brazier: seat the
 * ritual, light it, let the brazier tick, and only then assert.
 *
 * <p><b>Why the whole lifecycle and not {@code onEnd()} directly.</b> From 3.0.0 through 3.2.2
 * every one-shot ANS ritual shipped with an empty {@code tick()}. Ars only calls
 * {@code AbstractRitual.onEnd()} once {@code RitualContext.isDone} flips, and the only thing that
 * flips it is a ritual calling {@code setFinished()} from its own {@code tick()} -- so the brazier
 * lit, burned forever, and the payload never ran. Nothing caught it: the existing end-to-end tests
 * in {@link CrossCastGameTests} drive the binding utilities directly, and a test that called
 * {@code onEnd()} directly would have passed against the broken build. Hence
 * {@link #everyOneShotRitual_actuallyFinishes}, which is the cheap general guard, plus the binding
 * tests below, which are the specific one.
 *
 * <p><b>Two traps for anyone extending this class.</b> First, {@code AbstractRitual.getWorld()} and
 * {@code getPos()} both dereference the ritual's {@code tile} field, and every ANS {@code onEnd()}
 * early-returns when either is null -- so a ritual that was never seated via
 * {@code RitualBrazierTile.setRitual} makes each assertion below pass while binding nothing. Always
 * go through {@link #lightAnsBrazier}. Second, never assert on chat: {@code FakePlayer}s are not in
 * the level's entity list, so both the initiator lookup and the proximity fallback in
 * {@code RitualFeedback} return null here and no message is ever delivered.
 *
 * <p>Each ritual test runs in a batch of its own on purpose. The rituals scan a 7x7x7 box that
 * overhangs the 5x5 platform, so a neighbouring test's dropped items would drift into range and trip
 * the strict "unexpected items" guard, and a neighbouring ritual (an uninscription next to a binding)
 * would act on the other test's items -- flakes that are very hard to read after the fact.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class RitualLifecycleGameTests {

    /** Long enough for the ritual to finish, short enough to stay inside {@code timeoutTicks}. */
    private static final int RITUAL_SETTLE_TICKS = AnsRitual.DEFAULT_DURATION_TICKS + 20;

    private static final BlockPos BRAZIER = new BlockPos(2, 1, 2);

    private static final GameProfile FAKE_PROFILE =
        new GameProfile(UUID.fromString("0a000000-0000-0000-0000-00000000a11c"), "ans_ritual_gametest");

    private RitualLifecycleGameTests() {
    }

    /**
     * Place a real Ritual Brazier and seat an ANS ritual on it exactly as the tablet does.
     * {@code setRitual} is the same call {@code RitualTablet.useOn} makes, and it is what assigns
     * {@code ritual.tile}, without which the ritual cannot see the world.
     */
    static RitualBrazierTile lightAnsBrazier(GameTestHelper helper, BlockPos local, String path) {
        Block brazier = BuiltInRegistries.BLOCK.get(
            ResourceLocation.fromNamespaceAndPath("ars_nouveau", "ritual_brazier"));
        if (brazier == null) {
            helper.fail("ars_nouveau:ritual_brazier is not registered");
        }
        if (helper.getBlockState(local).is(brazier)) {
            helper.setBlock(local, Blocks.AIR.defaultBlockState());
        }
        helper.setBlock(local, brazier.defaultBlockState());
        if (!(helper.getBlockEntity(local) instanceof RitualBrazierTile tile)) {
            helper.fail("placing ars_nouveau:ritual_brazier produced no RitualBrazierTile at " + local);
            return null;
        }
        tile.setRitual(ResourceLocation.fromNamespaceAndPath(ArsNSpells.MODID, path));
        if (tile.ritual == null) {
            helper.fail(path + " is not registered in Ars's RitualRegistry, so no brazier can run it");
        }
        return tile;
    }

    /**
     * The player who lights every brazier here. Creative and empty-handed so a ritual can only be
     * refused for the reason under test.
     */
    private static ServerPlayer emptyHandedPlayer(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ans_ritual"));
        player.moveTo(helper.absoluteVec(new Vec3(1.0, 2.0, 1.0)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.setGameMode(GameType.CREATIVE);
        return player;
    }

    /** Find any registered Iron's spellbook item (tier-agnostic), or null if none. */
    /**
     * The Iron's spell book fixtures bind into: Iron's netherite spell book when present, else the first
     * book other than the wimpy book (which has no spell slots). Never "whatever registers first": registry
     * order follows the world's saved id snapshot, and a zero-slot first book made binds refuse at random.
     */
    private static Item findIronsSpellBook() {
        Item preferred = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "netherite_spell_book"));
        if (preferred != net.minecraft.world.item.Items.AIR && IronsBookBindingUtil.isIronsSpellBook(new ItemStack(preferred))) return preferred;
        for (Item item : BuiltInRegistries.ITEM) {
            if ("wimpy_spell_book".equals(BuiltInRegistries.ITEM.getKey(item).getPath())) continue;
            if (IronsBookBindingUtil.isIronsSpellBook(new ItemStack(item))) {
                return item;
            }
        }
        return null;
    }

    /**
     * Drop a stack with zero motion, no pickup and no gravity, in the air layer above the platform's
     * floor, so the ritual's 3-block scan is deterministic.
     *
     * <p>3.4.1: a stack spawned at y 1.3 started inside the platform's floor layer, so Minecraft's
     * push-out decided where it ended up, sometimes outside the ritual's range (the intermittent
     * binding-ritual failures recorded for the Forge build). Stacks now start at y 2.25 or higher,
     * hold that position, and must be inside the scanned box of a brazier at (2, 1, 2); a fixture
     * that is not fails loudly instead of flaking.
     */
    static ItemEntity dropNear(GameTestHelper helper, Vec3 local, ItemStack stack) {
        Vec3 placed = new Vec3(local.x, Math.max(local.y, 2.25), local.z);
        Vec3 abs = helper.absoluteVec(placed);
        ItemEntity entity = new ItemEntity(helper.getLevel(), abs.x, abs.y, abs.z, stack, 0.0, 0.0, 0.0);
        entity.setNeverPickUp();
        entity.setNoGravity(true);
        helper.getLevel().addFreshEntity(entity);
        net.minecraft.world.phys.AABB scan = new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);
        if (!scan.contains(entity.position()))
            helper.fail("fixture: " + stack + " at " + entity.position() + " is outside the ritual's scan " + scan);
        return entity;
    }

    static void clearNearbyItems(GameTestHelper helper, BlockPos local) {
        net.minecraft.world.phys.AABB scan = new net.minecraft.world.phys.AABB(helper.absolutePos(local)).inflate(4);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, scan).forEach(ItemEntity::discard);
    }

    static void discardStrayGameTestButtons(GameTestHelper helper, BlockPos local) {
        net.minecraft.world.phys.AABB scan = new net.minecraft.world.phys.AABB(helper.absolutePos(local)).inflate(4);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, scan,
            e -> e.getItem().is(Items.STONE_BUTTON)).forEach(ItemEntity::discard);
    }

    private static ItemStack carrierScrollStack(GameTestHelper helper, int count) {
        Spell heal = new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE);
        ItemStack scroll = ArsSpellExportUtil.createIronsScrollCarrier(heal);
        if (scroll.isEmpty()) {
            helper.fail("exporting an Ars spell must yield a carrier scroll when Iron's is loaded");
        }
        scroll.setCount(count);
        return scroll;
    }

    private static ItemStack ironsBookStack(GameTestHelper helper) {
        Item bookItem = findIronsSpellBook();
        if (bookItem == null) {
            helper.fail("no irons_spellbooks spellbook item is registered despite Iron's being loaded");
        }
        return new ItemStack(bookItem);
    }

    private static int arsEntryCount(ItemEntity entity) {
        return CrossModSpellComponents.countArsEntries(
            CrossModSpellComponents.get(entity.getItem()));
    }

    private static void assertRitualFinished(GameTestHelper helper, RitualBrazierTile tile, String what) {
        if (tile.ritual != null) {
            helper.fail(what + " never finished. Ars runs onEnd() only once a ritual calls "
                + "setFinished() from its own tick(); an empty tick() burns forever.");
        }
    }

    // ------------------------------------------------------------------
    // The general guard: every one-shot ritual must reach onEnd() at all.
    // ------------------------------------------------------------------

    /**
     * Light each one-shot ritual on its own brazier with nothing in range and confirm it ends.
     * No inputs are needed -- the ritual reports an empty range and stops -- so this asserts only
     * the property that was broken: that the ritual completes rather than burning forever.
     */
    @GameTest(template = "platform", timeoutTicks = 200, batch = "ans_rituals_finish")
    public static void everyOneShotRitual_actuallyFinishes(GameTestHelper helper) {
        List<String> paths = new ArrayList<>();
        paths.add(SpellUninscriptionRitual.REGISTRY_PATH);
        if (IronsCompat.isLoaded()) {
            paths.add(SpellTranscriptionRitual.REGISTRY_PATH);
            paths.add(SpellbookBindingRitual.REGISTRY_PATH);
            paths.add(ManaInfusionRitual.REGISTRY_PATH);
        }
        // One brazier per ritual, spread across the platform. Their scan boxes overlap, which is
        // harmless here precisely because no items are dropped.
        BlockPos[] spots = {
            new BlockPos(1, 1, 1), new BlockPos(3, 1, 1),
            new BlockPos(1, 1, 3), new BlockPos(3, 1, 3),
        };
        List<RitualBrazierTile> tiles = new ArrayList<>();
        for (int i = 0; i < paths.size(); i++) {
            RitualBrazierTile tile = lightAnsBrazier(helper, spots[i], paths.get(i));
            tile.startRitual(emptyHandedPlayer(helper));
            tiles.add(tile);
        }
        helper.startSequence()
            .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {
                for (int i = 0; i < tiles.size(); i++) {
                    assertRitualFinished(helper, tiles.get(i), paths.get(i));
                }
            })
            .thenSucceed();
    }

    // ------------------------------------------------------------------
    // Spellbook Binding, end to end through the brazier.
    // ------------------------------------------------------------------

    /** The happy path: dropped carrier scroll + dropped Iron's book, bound by the ritual itself. */
    @GameTest(template = "platform", timeoutTicks = 200, batch = "ans_rituals_bind")
    public static void bindingRitual_bindsDroppedScrollOntoDroppedBook(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) {
            return;
        }
        clearNearbyItems(helper, BRAZIER);
        // Count 2 proves the ritual consumes ONE scroll rather than the whole stack: Iron's scrolls
        // stack to 16, and discarding the entity destroyed the extras.
        ItemEntity scroll = dropNear(helper, new Vec3(2.5, 1.3, 1.5), carrierScrollStack(helper, 2));
        ItemEntity book = dropNear(helper, new Vec3(2.5, 1.3, 3.5), ironsBookStack(helper));
        RitualBrazierTile tile = lightAnsBrazier(helper, BRAZIER, SpellbookBindingRitual.REGISTRY_PATH);

        tile.startRitual(emptyHandedPlayer(helper));

        helper.startSequence()
            .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {
                assertRitualFinished(helper, tile, "Spellbook Binding");
                if (arsEntryCount(book) != 1) {
                    helper.fail("the binding ritual must append the carrier's Ars entry to the book, "
                        + "found " + arsEntryCount(book) + " entries");
                }
                if (CrossModSpellComponents.findEntryByProxyPoolId(book.getItem(), 1).isEmpty()) {
                    helper.fail("the first ritual bind must land in native-wheel proxy pool 1");
                }
                if (!scroll.isAlive() || scroll.getItem().getCount() != 1) {
                    helper.fail("the ritual must consume exactly one scroll from the stack, got "
                        + (scroll.isAlive() ? String.valueOf(scroll.getItem().getCount()) : "discarded"));
                }
            })
            .thenSucceed();
    }

    /**
     * A single unrelated item in range aborts the whole ritual rather than risking a bind against
     * the wrong stack. The happy-path test above is the positive control that stops this one from
     * passing for the wrong reason.
     */
    @GameTest(template = "platform", timeoutTicks = 200, batch = "ans_rituals_stray")
    public static void bindingRitual_strayItemInRangeAbortsWithoutMutating(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) {
            return;
        }
        clearNearbyItems(helper, BRAZIER);
        ItemEntity scroll = dropNear(helper, new Vec3(2.5, 1.3, 1.5), carrierScrollStack(helper, 2));
        ItemEntity book = dropNear(helper, new Vec3(2.5, 1.3, 3.5), ironsBookStack(helper));
        dropNear(helper, new Vec3(1.5, 1.3, 2.5), new ItemStack(Items.TORCH));
        RitualBrazierTile tile = lightAnsBrazier(helper, BRAZIER, SpellbookBindingRitual.REGISTRY_PATH);

        tile.startRitual(emptyHandedPlayer(helper));

        helper.startSequence()
            .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {
                // It still RUNS and ends -- it just refuses to bind.
                assertRitualFinished(helper, tile, "Spellbook Binding");
                if (arsEntryCount(book) != 0) {
                    helper.fail("a stray item in range must abort the bind, but the book gained "
                        + arsEntryCount(book) + " Ars entries");
                }
                if (!scroll.isAlive() || scroll.getItem().getCount() != 2) {
                    helper.fail("an aborted bind must not consume the carrier scroll");
                }
            })
            .thenSucceed();
    }

    /**
     * With {@code allow_ars_spells_in_irons_spellbooks=false} the ritual must refuse and leave both
     * items untouched.
     */
    @GameTest(template = "platform", timeoutTicks = 200, batch = "ans_rituals_config")
    public static void bindingRitual_honoursTheConfigKillSwitch(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) {
            return;
        }
        clearNearbyItems(helper, BRAZIER);
        ItemEntity scroll = dropNear(helper, new Vec3(2.5, 1.3, 1.5), carrierScrollStack(helper, 2));
        ItemEntity book = dropNear(helper, new Vec3(2.5, 1.3, 3.5), ironsBookStack(helper));
        RitualBrazierTile tile = lightAnsBrazier(helper, BRAZIER, SpellbookBindingRitual.REGISTRY_PATH);

        boolean previous = AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.get();
        AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(false);
        try {
            tile.startRitual(emptyHandedPlayer(helper));

        helper.startSequence()
            .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {
                // Restored FIRST, before any assertion can bail out: the config spec is shared
                // across every test in the run, so leaving this false would silently break
                // unrelated tests later in the batch.
                AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(previous);
                assertRitualFinished(helper, tile, "Spellbook Binding");
                if (arsEntryCount(book) != 0) {
                    helper.fail("binding is disabled in config, but the book gained "
                        + arsEntryCount(book) + " Ars entries");
                }
                if (!scroll.isAlive() || scroll.getItem().getCount() != 2) {
                    helper.fail("a config-refused bind must not consume the carrier scroll");
                }
            })
            .thenSucceed();
        } catch (Throwable failure) {
            AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(previous);
            throw failure;
        }
    }

    private static ItemStack filledArsParchment(GameTestHelper helper) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("ars_nouveau", "spell_parchment"));
        if (item == Items.AIR) {
            helper.fail("ars_nouveau:spell_parchment missing");
            return ItemStack.EMPTY;
        }
        ItemStack parchment = new ItemStack(item);
        new com.hollingsworth.arsnouveau.api.spell.SpellCaster()
            .setSpell(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE))
            .saveToStack(parchment);
        return parchment;
    }

    /** A1: Generic transcription refuses future-schema targets and native Iron's scrolls without consuming source. */
    @GameTest(template = "platform", timeoutTicks = 240, batch = "ans_rituals_transcribe_bad")
    public static void transcriptionRitual_refusesUnsupportedTargetsWithoutConsumingSource(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) {
            return;
        }
        clearNearbyItems(helper, BRAZIER);
        ItemEntity source = dropNear(helper, new Vec3(2.5, 1.3, 1.5), filledArsParchment(helper));
        ItemStack futureTarget = new ItemStack(Items.PAPER, 2);
        futureTarget.set(com.otectus.arsnspells.spell.ModDataComponents.SCHEMA_VERSION.get(),
            CrossModSpellComponents.SCHEMA_VERSION + 2);
        ItemStack futureSnapshot = futureTarget.copy();
        ItemEntity target = dropNear(helper, new Vec3(2.5, 1.3, 3.5), futureTarget);

        RitualBrazierTile tile = lightAnsBrazier(helper, BRAZIER, SpellTranscriptionRitual.REGISTRY_PATH);
        tile.startRitual(emptyHandedPlayer(helper));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(tile.ritual == null, "waiting for transcription refusal"))
            .thenExecute(() -> {
                helper.assertTrue(source.isAlive() && source.getItem().getCount() == 1,
                    "source parchment must not be consumed on refused future target");
                helper.assertTrue(target.isAlive() && ItemStack.matches(futureSnapshot, target.getItem()),
                    "future-schema target must be preserved untouched");
                target.setItem(IronsLoomFixtures.blankScroll());
                RitualBrazierTile second = lightAnsBrazier(helper, BRAZIER, SpellTranscriptionRitual.REGISTRY_PATH);
                second.startRitual(emptyHandedPlayer(helper));
            })
            .thenWaitUntil(() -> {
                var be = helper.getBlockEntity(BRAZIER);
                if (be instanceof RitualBrazierTile b) helper.assertTrue(b.ritual == null, "waiting for second refusal");
            })
            .thenExecute(() -> {
                helper.assertTrue(source.isAlive() && source.getItem().getCount() == 1,
                    "source parchment must not be consumed on Iron's scroll target");
                helper.assertTrue(!CrossModSpellComponents.has(target.getItem()),
                    "Iron's scroll must not be written by generic transcription");
            })
            .thenSucceed();
    }

    /** A1: Valid arbitrary-item transcription splits stacked targets and updates ItemEntity with fresh stack references. */
    @GameTest(template = "platform", timeoutTicks = 200, batch = "ans_rituals_transcribe_ok")
    public static void transcriptionRitual_writesValidGenericTargetWithFreshStackReference(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) {
            return;
        }
        clearNearbyItems(helper, BRAZIER);
        ItemEntity source = dropNear(helper, new Vec3(2.5, 1.3, 1.5), filledArsParchment(helper));
        ItemEntity target = dropNear(helper, new Vec3(2.5, 1.3, 3.5), new ItemStack(Items.STICK, 3));
        ItemStack beforeRef = target.getItem();

        RitualBrazierTile tile = lightAnsBrazier(helper, BRAZIER, SpellTranscriptionRitual.REGISTRY_PATH);
        tile.startRitual(emptyHandedPlayer(helper));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(tile.ritual == null, "waiting for transcription completion"))
            .thenExecute(() -> {
                helper.assertTrue(!source.isAlive(), "consumable spell parchment should be spent");
                helper.assertTrue(target.isAlive() && target.getItem().getCount() == 2,
                    "stacked generic target must keep 2 remaining sticks");
                helper.assertTrue(target.getItem() != beforeRef,
                    "remainder stack update must replace ItemEntity stack reference");
                net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(helper.absolutePos(BRAZIER)).inflate(4);
                long inscribedCount = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box,
                    e -> e.isAlive() && e.getItem().is(Items.STICK) && CrossModSpellComponents.has(e.getItem())).size();
                helper.assertTrue(inscribedCount == 1, "expected 1 dropped inscribed stick, found " + inscribedCount);
            })
            .thenSucceed();
    }

    /** A2 + #14: Standalone mixed book uninscribes without ghosts, preserves Anvil capacity, then rebinds, casts, and unbinds. */
    @GameTest(template = "platform", timeoutTicks = 400, batch = "ans_rituals_uninscribe_mixed")
    public static void uninscriptionRitual_standaloneMixedBook_rebindAndCast(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) {
            return;
        }
        clearNearbyItems(helper, BRAZIER);
        ItemStack mixed = IronsLoomFixtures.mixedBookWithUpgradeDuplicateAndOrphan(helper);
        if (mixed.isEmpty()) return;
        int expectedCapAfterUnbind = IronsLoomFixtures.nativeMaxSpellCount(mixed) - 1;

        ItemEntity bookEntity = dropNear(helper, new Vec3(2.5, 1.3, 3.5), mixed);
        ItemStack refBeforeUnbind = bookEntity.getItem();
        RitualBrazierTile unbindTile = lightAnsBrazier(helper, BRAZIER, SpellUninscriptionRitual.REGISTRY_PATH);
        unbindTile.startRitual(emptyHandedPlayer(helper));

        final ItemEntity[] rebindScroll = new ItemEntity[1];
        final RitualBrazierTile[] bindTileRef = new RitualBrazierTile[1];
        final RitualBrazierTile[] unbindAgainRef = new RitualBrazierTile[1];
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(unbindTile.ritual == null, "waiting for standalone uninscription"))
            .thenExecute(() -> {
                helper.assertTrue(bookEntity.getItem() != refBeforeUnbind,
                    "uninscription must publish a fresh ItemStack reference");
                helper.assertTrue(arsEntryCount(bookEntity) == 0, "all ANS sidecar entries must be removed");
                helper.assertTrue(IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 1) < 0
                    && IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 4) < 0,
                    "duplicate and orphan proxy slots must be removed");
                helper.assertTrue(IronsLoomFixtures.hasNativeSpellAtSlot0(bookEntity.getItem()),
                    "native spell at slot 0 must survive");
                helper.assertTrue(IronsLoomFixtures.nativeMaxSpellCount(bookEntity.getItem()) == expectedCapAfterUnbind,
                    "post-bind Anvil capacity upgrade must survive while ANS-added capacity is removed");

                // Stage 2: Rebind via SpellbookBindingRitual and cast via proxy slot.
                rebindScroll[0] = dropNear(helper, new Vec3(2.5, 1.3, 1.5), carrierScrollStack(helper, 1));
                bindTileRef[0] = lightAnsBrazier(helper, BRAZIER, SpellbookBindingRitual.REGISTRY_PATH);
                bindTileRef[0].startRitual(emptyHandedPlayer(helper));
            })
            .thenWaitUntil(() -> helper.assertTrue(
                bindTileRef[0] != null && bindTileRef[0].ritual == null, "waiting for rebind"))
            .thenExecute(() -> {
                helper.assertTrue(arsEntryCount(bookEntity) == 1, "rebound book must have 1 Ars entry");
                ServerPlayer player = ImportedGlyphGameTests.caster(helper, "ritual_rebind_cast", GameType.CREATIVE);
                player.setHealth(10.0f);
                IronsProxyCastDriver.setIronsMana(player, 10000.0f);
                try {
                    int slot = IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 1);
                    helper.assertTrue(slot >= 0, "rebound proxy must occupy a native wheel slot");
                    int wheel = IronsProxyCastDriver.proxyWheelIndex(bookEntity.getItem(), 1);
                    helper.assertTrue(wheel >= 0, "rebound proxy must appear in active spell wheel");
                    helper.assertTrue(IronsProxyCastDriver.hotkeyCast(player, bookEntity.getItem(), wheel),
                        "rebound proxy spell must cast cleanly");
                    helper.assertTrue(player.getHealth() > 10.0f,
                        "rebound Ars Heal spell must actually heal the caster");
                } finally {
                    IronsProxyCastDriver.resetCastingState(player);
                }
                if (rebindScroll[0] != null && rebindScroll[0].isAlive()) rebindScroll[0].discard();
                discardStrayGameTestButtons(helper, BRAZIER);
                unbindAgainRef[0] = lightAnsBrazier(helper, BRAZIER, SpellUninscriptionRitual.REGISTRY_PATH);
                unbindAgainRef[0].startRitual(emptyHandedPlayer(helper));
            })
            .thenWaitUntil(() -> helper.assertTrue(
                unbindAgainRef[0] != null && unbindAgainRef[0].ritual == null, "waiting for second unbind"))
            .thenExecute(() -> {
                helper.assertTrue(arsEntryCount(bookEntity) == 0, "second unbind must clear rebound Ars entry");
                helper.assertTrue(IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 1) < 0,
                    "second unbind must remove rebound proxy slot");
                helper.assertTrue(IronsLoomFixtures.hasNativeSpellAtSlot0(bookEntity.getItem()),
                    "native spell must survive second unbind");
                helper.assertTrue(IronsLoomFixtures.nativeMaxSpellCount(bookEntity.getItem()) == expectedCapAfterUnbind,
                    "capacity must remain intact after second unbind");
            })
            .thenSucceed();
    }
}
