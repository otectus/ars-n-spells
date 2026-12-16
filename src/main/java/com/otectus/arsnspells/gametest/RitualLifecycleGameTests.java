package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.rituals.AnsRitual;
import com.otectus.arsnspells.rituals.ManaInfusionRitual;
import com.otectus.arsnspells.rituals.RitualFeedback;
import com.otectus.arsnspells.rituals.SpellTranscriptionRitual;
import com.otectus.arsnspells.rituals.SpellUninscriptionRitual;
import com.otectus.arsnspells.rituals.SpellbookBindingRitual;
import com.otectus.arsnspells.spell.ArsSpellExportUtil;
import com.otectus.arsnspells.spell.CrossCastNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Drives ANS rituals through their <em>real lifecycle</em> on a real Ritual Brazier: seat the
 * ritual, light it, let the brazier tick, and only then assert.
 *
 * <p><b>Why the whole lifecycle and not {@code onEnd()} directly.</b> From 3.0.0 through 3.2.2
 * every one-shot ANS ritual shipped with an empty {@code tick()}. Ars only calls
 * {@code AbstractRitual.onEnd()} once {@code RitualContext.isDone} flips, and the only thing that
 * flips it is a ritual calling {@code setFinished()} from its own {@code tick()} -- so the brazier
 * lit, burned forever, and the payload never ran. Nothing caught it: the existing end-to-end tests
 * in {@link CrossCastGameTests} drive {@code /ans bind_scroll_to_irons_book} instead, and a test
 * that called {@code onEnd()} directly would have passed against the broken build. Hence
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
    private static volatile Boolean killSwitchBaseline;

    private RitualLifecycleGameTests() {
    }

    @AfterBatch(batch = "ans_rituals_bind")
    public static void afterBindBatch(ServerLevel level) {
        RitualFeedback.setObserverForTesting(null);
    }

    @AfterBatch(batch = "ans_rituals_uninscribe_mixed")
    public static void afterUninscribeMixedBatch(ServerLevel level) {
        RitualFeedback.setObserverForTesting(null);
    }

    @AfterBatch(batch = "ans_rituals_config")
    public static void afterConfigBatch(ServerLevel level) {
        Boolean prev = killSwitchBaseline;
        killSwitchBaseline = null;
        if (prev != null) {
            AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(prev);
        }
    }

    /**
     * Place a real Ritual Brazier and seat an ANS ritual on it exactly as the tablet does.
     * {@code setRitual} is the same call {@code RitualTablet.useOn} makes, and it is what assigns
     * {@code ritual.tile}, without which the ritual cannot see the world.
     */
    static RitualBrazierTile lightAnsBrazier(GameTestHelper helper, BlockPos local, String path) {
        Block brazier = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("ars_nouveau", "ritual_brazier"));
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
        tile.setRitual(new ResourceLocation(ArsNSpells.MODID, path));
        if (tile.ritual == null) {
            helper.fail(path + " is not registered in Ars's RitualRegistry, so no brazier can run it");
        }
        return tile;
    }

    /**
     * Drop a stack with zero motion, no pickup and no gravity, in the air layer above the
     * platform's floor, so the ritual's 3-block scan is deterministic.
     *
     * <p>3.4.1: the platform's floor occupies local y 1 (the template sits one block above its
     * structure block), so a stack spawned at y 1.3 started inside a floor block and Minecraft's
     * push-out decided where it ended up, sometimes outside the ritual's range. Stacks now start
     * at y 2.25 or higher, hold that position, and must be inside the scanned box of a brazier at
     * {@link #BRAZIER}; a fixture that is not fails loudly instead of flaking.
     */
    static ItemEntity dropNear(GameTestHelper helper, Vec3 local, ItemStack stack) {
        Vec3 placed = new Vec3(local.x, Math.max(local.y, 2.25), local.z);
        Vec3 abs = helper.absoluteVec(placed);
        ItemEntity entity = new ItemEntity(helper.getLevel(), abs.x, abs.y, abs.z, stack, 0.0, 0.0, 0.0);
        entity.setNeverPickUp();
        entity.setNoGravity(true);
        if (!helper.getLevel().addFreshEntity(entity)) {
            helper.fail("addFreshEntity rejected " + stack + " at " + abs);
        }
        net.minecraft.world.phys.AABB scan = new net.minecraft.world.phys.AABB(helper.absolutePos(BRAZIER)).inflate(3);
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

    static String describeNearbyItems(GameTestHelper helper, BlockPos local) {
        net.minecraft.world.phys.AABB scan = new net.minecraft.world.phys.AABB(helper.absolutePos(local)).inflate(4);
        StringBuilder sb = new StringBuilder("[");
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, scan)) {
            if (sb.length() > 1) sb.append(", ");
            sb.append(e.getItem()).append("@").append(e.position()).append(e.isAlive() ? "" : "(dead)");
        }
        return sb.append(']').toString();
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
        Item bookItem = CrossCastGameTests.findIronsSpellBook();
        if (bookItem == null) {
            helper.fail("no irons_spellbooks spellbook item is registered despite Iron's being loaded");
        }
        return new ItemStack(bookItem);
    }

    private static int arsEntryCount(ItemEntity entity) {
        return CrossCastNbt.countArsEntries(entity.getItem().getOrCreateTag());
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
            tile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_finish"));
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
        discardStrayGameTestButtons(helper, BRAZIER);
        BlockPos absBrazier = helper.absolutePos(BRAZIER);
        String[] feedback = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) feedback[0] = key; });

        tile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_bind"));

        helper.startSequence()
            .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {
                try {
                    assertRitualFinished(helper, tile, "Spellbook Binding");
                    if (arsEntryCount(book) != 1) {
                        helper.fail("the binding ritual must append the carrier's Ars entry to the book, "
                            + "found " + arsEntryCount(book) + " entries (feedback=" + feedback[0]
                            + ", nearby=" + describeNearbyItems(helper, BRAZIER) + ")");
                    }
                    if (CrossCastNbt.findEntryByProxyPoolId(book.getItem().getOrCreateTag(), 1) == null) {
                        helper.fail("the first ritual bind must land in native-wheel proxy pool 1");
                    }
                    if (!scroll.isAlive() || scroll.getItem().getCount() != 1) {
                        helper.fail("the ritual must consume exactly one scroll from the stack, got "
                            + (scroll.isAlive() ? String.valueOf(scroll.getItem().getCount()) : "discarded"));
                    }
                } finally {
                    RitualFeedback.setObserverForTesting(null);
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

        tile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_stray"));

        helper.startSequence()
            .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {})
            .thenWaitUntil(() -> assertRitualFinished(helper, tile, "Spellbook Binding"))
            .thenExecute(() -> {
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

        // The kill switch is a single global the whole run shares, so this scenario owns its own
        // batch (ans_rituals_config) and restores the previous value from a finally. Before the
        // split it ticked concurrently with the happy-path bind above, which then observed
        // binding disabled and found 0 entries (audit V26/T0.4).
        boolean previous = AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.get();
        killSwitchBaseline = previous;
        AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(false);
        try {
            tile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_cfg"));

            helper.startSequence()
                .thenExecuteAfter(RITUAL_SETTLE_TICKS, () -> {
                    try {
                        assertRitualFinished(helper, tile, "Spellbook Binding");
                        if (arsEntryCount(book) != 0) {
                            helper.fail("binding is disabled in config, but the book gained "
                                + arsEntryCount(book) + " Ars entries");
                        }
                        if (!scroll.isAlive() || scroll.getItem().getCount() != 2) {
                            helper.fail("a config-refused bind must not consume the carrier scroll");
                        }
                    } finally {
                        AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(previous);
                    }
                })
                .thenSucceed();
        } catch (Throwable failedBeforeTheSequenceRan) {
            AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.set(previous);
            throw failedBeforeTheSequenceRan;
        }
    }

    private static ItemStack filledArsParchment(GameTestHelper helper) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("ars_nouveau", "spell_parchment"));
        if (item == null || item == Items.AIR) {
            helper.fail("ars_nouveau:spell_parchment missing");
            return ItemStack.EMPTY;
        }
        ItemStack parchment = new ItemStack(item);
        new com.hollingsworth.arsnouveau.api.spell.SpellCaster(parchment)
            .setSpell(new Spell(MethodSelf.INSTANCE, EffectHeal.INSTANCE));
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
        futureTarget.getOrCreateTag().putInt(CrossCastNbt.TAG_SCHEMA_VERSION, CrossCastNbt.SCHEMA_VERSION + 2);
        futureTarget.getOrCreateTag().putString("Note", "future");
        ItemStack futureSnapshot = futureTarget.copy();
        ItemEntity target = dropNear(helper, new Vec3(2.5, 1.3, 3.5), futureTarget);

        RitualBrazierTile tile = lightAnsBrazier(helper, BRAZIER, SpellTranscriptionRitual.REGISTRY_PATH);
        tile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_transcribe_bad"));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(tile.ritual == null, "waiting for transcription refusal"))
            .thenExecute(() -> {
                helper.assertTrue(source.isAlive() && source.getItem().getCount() == 1,
                    "source parchment must not be consumed on refused future target");
                helper.assertTrue(target.isAlive() && ItemStack.isSameItemSameTags(futureSnapshot, target.getItem())
                    && target.getItem().getCount() == 2,
                    "future-schema target must be preserved untouched");
                target.setItem(IronsLoomFixtures.blankScroll());
                RitualBrazierTile second = lightAnsBrazier(helper, BRAZIER, SpellTranscriptionRitual.REGISTRY_PATH);
                second.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_transcribe_irons"));
            })
            .thenWaitUntil(() -> {
                var be = helper.getBlockEntity(BRAZIER);
                if (be instanceof RitualBrazierTile b) helper.assertTrue(b.ritual == null, "waiting for second refusal");
            })
            .thenExecute(() -> {
                helper.assertTrue(source.isAlive() && source.getItem().getCount() == 1,
                    "source parchment must not be consumed on Iron's scroll target");
                helper.assertTrue(!CrossCastNbt.hasCrossModSpells(target.getItem().getTag()),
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
        discardStrayGameTestButtons(helper, BRAZIER);
        BlockPos absBrazier = helper.absolutePos(BRAZIER);
        String[] feedback = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) feedback[0] = key; });
        tile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_transcribe_ok"));

        helper.startSequence()
            .thenWaitUntil(() -> {
                discardStrayGameTestButtons(helper, BRAZIER);
                helper.assertTrue(tile.ritual == null, "waiting for transcription completion");
            })
            .thenExecute(() -> {
                try {
                    helper.assertTrue(!source.isAlive(),
                        "consumable spell parchment should be spent (feedback=" + feedback[0]
                            + ", nearby=" + describeNearbyItems(helper, BRAZIER)
                            + ", targetAlive=" + target.isAlive() + "/" + target.getRemovalReason()
                            + "@" + target.position() + ")");
                    helper.assertTrue(target.isAlive() && target.getItem().getCount() == 2,
                        "stacked generic target must keep 2 remaining sticks");
                    helper.assertTrue(target.getItem() != beforeRef,
                        "remainder stack update must replace ItemEntity stack reference");
                    net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(helper.absolutePos(BRAZIER)).inflate(4);
                    long inscribedCount = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box,
                        e -> e.isAlive() && e.getItem().is(Items.STICK) && CrossCastNbt.hasCrossModSpells(e.getItem().getTag())).size();
                    helper.assertTrue(inscribedCount == 1, "expected 1 dropped inscribed stick, found " + inscribedCount);
                } finally {
                    RitualFeedback.setObserverForTesting(null);
                }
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
        BlockPos absBrazier = helper.absolutePos(BRAZIER);
        String[] feedback = {null};
        RitualFeedback.setObserverForTesting((pos, key) -> { if (pos.equals(absBrazier)) feedback[0] = key; });
        RitualBrazierTile unbindTile = lightAnsBrazier(helper, BRAZIER, SpellUninscriptionRitual.REGISTRY_PATH);
        discardStrayGameTestButtons(helper, BRAZIER);
        unbindTile.startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_uninscribe_1"));

        final ItemEntity[] rebindScroll = new ItemEntity[1];
        final RitualBrazierTile[] bindTileRef = new RitualBrazierTile[1];
        final RitualBrazierTile[] unbindAgainRef = new RitualBrazierTile[1];
        helper.startSequence()
            .thenWaitUntil(() -> {
                discardStrayGameTestButtons(helper, BRAZIER);
                helper.assertTrue(unbindTile.ritual == null, "waiting for standalone uninscription");
            })
            .thenExecute(() -> {
                helper.assertTrue(bookEntity.getItem() != refBeforeUnbind,
                    "uninscription must publish a fresh ItemStack reference (feedback=" + feedback[0] + ")");
                helper.assertTrue(arsEntryCount(bookEntity) == 0, "all ANS sidecar entries must be removed");
                helper.assertTrue(IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 1) < 0
                    && IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 4) < 0,
                    "duplicate and orphan proxy slots must be removed");
                helper.assertTrue(IronsLoomFixtures.hasNativeSpellAtSlot0(bookEntity.getItem()),
                    "native spell at slot 0 must survive");
                helper.assertTrue(IronsLoomFixtures.nativeMaxSpellCount(bookEntity.getItem()) == expectedCapAfterUnbind,
                    "post-bind Anvil capacity upgrade must survive while ANS-added capacity is removed");

                // Stage 2: Rebind via SpellbookBindingRitual and cast via proxy slot.
                feedback[0] = null;
                discardStrayGameTestButtons(helper, BRAZIER);
                rebindScroll[0] = dropNear(helper, new Vec3(2.5, 1.3, 1.5), carrierScrollStack(helper, 1));
                bindTileRef[0] = lightAnsBrazier(helper, BRAZIER, SpellbookBindingRitual.REGISTRY_PATH);
                bindTileRef[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_rebind"));
            })
            .thenWaitUntil(() -> {
                discardStrayGameTestButtons(helper, BRAZIER);
                helper.assertTrue(bindTileRef[0] != null && bindTileRef[0].ritual == null, "waiting for rebind");
            })
            .thenExecute(() -> {
                helper.assertTrue(arsEntryCount(bookEntity) == 1,
                    "rebound book must have 1 Ars entry (feedback=" + feedback[0] + ", nearby=" + describeNearbyItems(helper, BRAZIER) + ")");
                var player = CrossCastGameTests.scenarioPlayer(helper, "ritual_rebind_cast");
                Glyph341IronsSupport.clearCooldowns(player);
                player.setHealth(10.0f);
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
                feedback[0] = null;
                unbindAgainRef[0] = lightAnsBrazier(helper, BRAZIER, SpellUninscriptionRitual.REGISTRY_PATH);
                unbindAgainRef[0].startRitual(CrossCastGameTests.scenarioPlayer(helper, "ritual_uninscribe_2"));
            })
            .thenWaitUntil(() -> {
                discardStrayGameTestButtons(helper, BRAZIER);
                helper.assertTrue(unbindAgainRef[0] != null && unbindAgainRef[0].ritual == null, "waiting for second unbind");
            })
            .thenExecute(() -> {
                try {
                    helper.assertTrue(arsEntryCount(bookEntity) == 0,
                        "second unbind must clear rebound Ars entry (feedback=" + feedback[0]
                            + ", nearby=" + describeNearbyItems(helper, BRAZIER) + ")");
                    helper.assertTrue(IronsProxyCastDriver.proxySlotIndex(bookEntity.getItem(), 1) < 0,
                        "second unbind must remove rebound proxy slot");
                    helper.assertTrue(IronsLoomFixtures.hasNativeSpellAtSlot0(bookEntity.getItem()),
                        "native spell must survive second unbind");
                    helper.assertTrue(IronsLoomFixtures.nativeMaxSpellCount(bookEntity.getItem()) == expectedCapAfterUnbind,
                        "capacity must remain intact after second unbind");
                } finally {
                    RitualFeedback.setObserverForTesting(null);
                }
            })
            .thenSucceed();
    }
}
