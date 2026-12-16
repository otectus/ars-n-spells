package com.otectus.arsnspells.gametest;

import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.compat.Curios;
import io.redspace.ironsspellbooks.gui.overlays.SpellSelection;
import io.redspace.ironsspellbooks.item.CastingItem;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Drives real Iron's Spellbooks cast machinery from a GameTest, so the cross-cast
 * proxy path is exercised end-to-end instead of being asserted at the NBT layer.
 *
 * <p><b>Iron's-isolated and test-only.</b> Every Iron's import lives here; callers in
 * {@link CrossCastGameTests} gate on {@code IronsCompat.isLoaded()} before touching this
 * class, so it is never classloaded on the default (Iron-absent) gametest run. It
 * deliberately reaches past the public API ({@code compat.Curios},
 * {@code gui.overlays.SpellSelection}) because that is the only way to reproduce what a
 * player actually does: equip a book into the Curios spellbook slot, select a wheel entry,
 * and cast. Both symbols are present and identical in Iron's 3.15.0 and 3.16.2.
 *
 * <p><b>Guards here are defence in depth, not the mechanism.</b> Every entry below re-checks
 * {@code IronsCompat.isLoaded()} and no-ops, but that check runs only once the JVM has already
 * resolved this class -- and resolving it needs Iron's on the classpath. No method's signature
 * names an Iron's type, so the class as a whole is the isolation holder and the guard that
 * actually matters stays in the caller. See {@code CrossCastGameTests#emptyHandedPlayer}.
 *
 * <p>Failures throw rather than returning a status, so a broken harness reports as a test
 * error at the offending step instead of as a silent false pass further down.
 */
final class IronsProxyCastDriver {

    private IronsProxyCastDriver() {
    }

    /**
     * The full player-realistic path: equip {@code book} into the Curios spellbook slot,
     * have Iron's arm the cast, then fire the proxy for {@code poolId}.
     */
    static void castViaEquippedSpellbook(ServerPlayer player, ItemStack book, int poolId) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        AbstractSpell proxy = requireProxy(poolId);
        equipSpellbook(player, book);
        armCast(player, proxy);
        proxy.castSpell(player.serverLevel(), 1, player, CastSource.SPELLBOOK, true);
    }

    /**
     * Fire the proxy without equipping anything, so the only way it can find its payload
     * is the main/off-hand fallback in {@code ArsCrossProxySpell.resolveCastingBook}.
     */
    static void castViaArmedProxyWithoutEquipping(ServerPlayer player, int poolId) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        AbstractSpell proxy = requireProxy(poolId);
        armCast(player, proxy);
        proxy.castSpell(player.serverLevel(), 1, player, CastSource.SPELLBOOK, true);
    }

    private static AbstractSpell requireProxy(int poolId) {
        AbstractSpell proxy = ArsCrossProxyRegistry.get(poolId);
        if (proxy == null) {
            throw new IllegalArgumentException("no proxy spell registered for pool id " + poolId);
        }
        return proxy;
    }

    /**
     * Ask Iron's to initiate the cast. Without this the spell's {@code onCast} is reachable
     * but the surrounding cast state (cooldown, casting slot) is never set up, and the test
     * would be measuring something a player can never trigger.
     */
    private static void armCast(ServerPlayer player, AbstractSpell proxy) {
        boolean armed = proxy.attemptInitiateCast(ItemStack.EMPTY, 1, player.serverLevel(),
            player, CastSource.SPELLBOOK, true, Curios.SPELLBOOK_SLOT);
        if (!armed) {
            throw new IllegalStateException("Iron's refused to initiate the proxy cast for "
                + proxy.getSpellId() + "; the test cannot reach onCast");
        }
    }

    /** Put {@code book} in the Curios spellbook slot, failing loudly if the slot is absent. */
    static void equipSpellbook(ServerPlayer player, ItemStack book) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        Utils.setPlayerSpellbookStack(player, book);
        if (!book.isEmpty() && Utils.getPlayerSpellbookStack(player) == null) {
            throw new IllegalStateException("failed to equip the spellbook into the Curios '"
                + Curios.SPELLBOOK_SLOT + "' slot; the curios inventory capability or its slot "
                + "data is missing on this player");
        }
    }

    /**
     * Select wheel slot {@code index} on the equipped {@code book} and let Iron's own
     * server-side entry point start the cast — the closest thing to a real keypress.
     */
    static boolean initiateViaSpellSelection(ServerPlayer player, ItemStack book, int index) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        equipSpellbook(player, book);
        MagicData.getPlayerMagicData(player).getSyncedData()
            .setSpellSelection(new SpellSelection(Curios.SPELLBOOK_SLOT, index));
        return Utils.serverSideInitiateCast(player);
    }

    /**
     * An Iron's staff, a casting implement: right-clicking it casts the spell selected on the
     * equipped spellbook, and Iron's hands {@code attemptInitiateCast} the staff itself as the
     * casting item and the staff's hand as the equipment slot. Any registered staff will do.
     */
    static ItemStack staff() {
        if (!IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        for (String id : new String[] {"graybeard_staff", "ice_staff", "blood_staff", "pyrium_staff", "staff_of_the_nines"}) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", id));
            if (item instanceof CastingItem) {
                return new ItemStack(item);
            }
        }
        throw new IllegalStateException("no Iron's staff (casting implement) is registered in this Iron's build");
    }

    /**
     * The staff path: equip {@code book}, select wheel slot {@code index}, hold {@code staff} in
     * the main hand and right-click it the way the server does for a use-item packet, then run
     * Iron's cast ticker until the cast ends (an INSTANT cast fires on the next tick).
     *
     * @return whether Iron's started a cast
     */
    static boolean castViaStaffRightClick(ServerPlayer player, ItemStack book, int index, ItemStack staff) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        equipSpellbook(player, book);
        MagicData.getPlayerMagicData(player).getSyncedData()
            .setSpellSelection(new SpellSelection(Curios.SPELLBOOK_SLOT, index));
        return rightClickMainHand(player, staff);
    }

    /**
     * Right-click {@code stack} from the main hand exactly as {@code ServerPlayerGameMode.useItem}
     * does: Iron's {@code ServerPlayerEvents.onUseItem} sees the RightClickItem event first and,
     * unless it cancelled the use, the item's own {@code use} runs. Then the cast is ticked to its end.
     */
    static boolean rightClickMainHand(ServerPlayer player, ItemStack stack) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        PlayerInteractEvent.RightClickItem event = new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND);
        NeoForge.EVENT_BUS.post(event);
        if (!event.isCanceled()) {
            stack.use(player.level(), player, InteractionHand.MAIN_HAND);
        }
        boolean started = MagicData.getPlayerMagicData(player).isCasting();
        tickUntilCastEnds(player);
        return started;
    }

    /** The hotkey path followed by the ticker, so a test can compare it with the staff path. */
    static boolean hotkeyCast(ServerPlayer player, ItemStack book, int index) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        boolean started = initiateViaSpellSelection(player, book, index);
        tickUntilCastEnds(player);
        return started;
    }

    /** Run Iron's own per-player cast ticker ({@code MagicManager.lambda$tick$0}) until no cast is in flight. */
    static void tickUntilCastEnds(ServerPlayer player) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        try {
            var manager = io.redspace.ironsspellbooks.api.magic.MagicHelper.MAGIC_MANAGER;
            var tick = manager.getClass().getDeclaredMethod("lambda$tick$0", boolean.class, Player.class);
            tick.setAccessible(true);
            int guard = 0;
            while (MagicData.getPlayerMagicData(player).isCasting() && guard++ < 500) {
                tick.invoke(manager, false, player);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native ticker failed", error);
        }
        if (MagicData.getPlayerMagicData(player).isCasting()) {
            throw new IllegalStateException("Native cast did not terminate");
        }
    }

    /** A native book carrying only {@code spellId} at level 1 in slot 0. */
    static ItemStack nativeBook(String spellId) {
        if (!IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        AbstractSpell spell = SpellRegistry.getSpell(spellId);
        ItemStack book = IronsTableDriver.freshBook();
        ISpellContainerMutable container = ISpellContainer.getOrCreate(book).mutableCopy();
        for (int i = 0; i < container.getMaxSpellCount(); i++) {
            container.removeSpellAtIndex(i);
        }
        container.setMaxSpellCount(1);
        if (!container.addSpellAtIndex(spell, 1, 0, false)) {
            throw new IllegalStateException("Cannot prepare native book for " + spellId);
        }
        ISpellContainer.set(book, container.toImmutable());
        return book;
    }

    /**
     * Run {@code action} and report every {@code SpellOnCastEvent} Iron's posted for
     * {@code player} meanwhile, as {@code spell@school} strings, so a test can tell a cast that
     * never reached Iron's event from one whose listeners ignored it.
     */
    static java.util.List<String> onCastEvents(ServerPlayer player, Runnable action) {
        java.util.List<String> seen = new java.util.ArrayList<>();
        if (!IronsCompat.isLoaded()) {
            action.run();
            return seen;
        }
        java.util.function.Consumer<io.redspace.ironsspellbooks.api.events.SpellOnCastEvent> listener = event -> {
            if (event.getEntity() == player) {
                seen.add(event.getSpellId() + "@" + (event.getSchoolType() == null ? "null" : event.getSchoolType().getId()));
            }
        };
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, true,
            io.redspace.ironsspellbooks.api.events.SpellOnCastEvent.class, listener);
        try {
            action.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        return seen;
    }

    /** Whether {@code spellId} is on this player's native Iron's cooldown. */
    static boolean onNativeCooldown(ServerPlayer player, String spellId) {
        return IronsCompat.isLoaded()
            && MagicData.getPlayerMagicData(player).getPlayerCooldowns().isOnCooldown(SpellRegistry.getSpell(spellId));
    }

    /** Put {@code spellId} on the player's Iron's cooldown exactly as a native spellbook cast of it does. */
    static void startCooldown(ServerPlayer player, String spellId) {
        io.redspace.ironsspellbooks.api.magic.MagicHelper.MAGIC_MANAGER.addCooldown(player, SpellRegistry.getSpell(spellId), CastSource.SPELLBOOK);
    }

    /**
     * Record the spell id of every Iron's {@code SpellOnCastEvent} {@code player} posts into {@code sink}, until
     * {@link #stopWatching}: the observable that Iron's cast a spell at all, whenever a delivery lands.
     */
    static Object watchCasts(ServerPlayer player, java.util.List<String> sink) {
        java.util.function.Consumer<io.redspace.ironsspellbooks.api.events.SpellOnCastEvent> listener = event -> {
            if (event.getEntity() == player) sink.add(event.getSpellId());
        };
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false,
            io.redspace.ironsspellbooks.api.events.SpellOnCastEvent.class, listener);
        return listener;
    }

    static void stopWatching(Object listener) {
        NeoForge.EVENT_BUS.unregister(listener);
    }

    /** The native Iron's pool, read through the ANS adapter. */
    private static final java.util.Map<java.util.UUID, net.minecraft.world.phys.Vec3> TELEPORTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean teleportsRecorded;

    /**
     * Record every Iron's spell teleport from now on. A FakePlayer's network handler drops
     * teleports, so a GameTest caster never moves; the teleport Iron's itself requested (its own
     * {@code SpellTeleportEvent}, posted just before it moves the entity) is the observable effect.
     */
    static synchronized void recordTeleports() {
        if (teleportsRecorded) return;
        teleportsRecorded = true;
        NeoForge.EVENT_BUS.addListener(io.redspace.ironsspellbooks.api.events.SpellTeleportEvent.class,
            event -> TELEPORTS.put(event.getEntity().getUUID(),
                new net.minecraft.world.phys.Vec3(event.getTargetX(), event.getTargetY(), event.getTargetZ())));
    }

    @org.jetbrains.annotations.Nullable
    static net.minecraft.world.phys.Vec3 lastTeleport(java.util.UUID entity) {
        return TELEPORTS.get(entity);
    }

    static void forgetTeleport(java.util.UUID entity) {
        TELEPORTS.remove(entity);
    }

    /**
     * A native Iron's cost hook, as another mod would install it: halve {@code spellId}'s mana
     * cost in its own {@code SpellOnCastEvent}. Returns the handle that removes it.
     */
    static Runnable halveManaCostOf(String spellId) {
        java.util.function.Consumer<io.redspace.ironsspellbooks.api.events.SpellOnCastEvent> hook = event -> {
            if (spellId.equals(event.getSpellId())) event.setManaCost(event.getManaCost() / 2);
        };
        NeoForge.EVENT_BUS.addListener(io.redspace.ironsspellbooks.api.events.SpellOnCastEvent.class, hook);
        return () -> NeoForge.EVENT_BUS.unregister(hook);
    }

    /** Another mod vetoing {@code spellId} for {@code player} in Iron's own pre-cast event. Returns the handle that removes it. */
    static Runnable vetoPreCast(ServerPlayer player, String spellId) {
        java.util.function.Consumer<io.redspace.ironsspellbooks.api.events.SpellPreCastEvent> veto = event -> {
            if (event.getEntity() == player && spellId.equals(event.getSpellId())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(io.redspace.ironsspellbooks.api.events.SpellPreCastEvent.class, veto);
        return () -> NeoForge.EVENT_BUS.unregister(veto);
    }

    // ---- Glyph Press fixtures: genuine Iron's scroll stacks, valid and deliberately invalid ----

    /** A native Iron's scroll with no spell container at all. */
    static ItemStack blankIronsScroll() {
        return new ItemStack(ItemRegistry.SCROLL.get());
    }

    /** A native scroll whose container holds {@code spellId} at a raw {@code level}, valid or not. */
    static ItemStack rawScroll(String spellId, int level) {
        ItemStack stack = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainerMutable container = ISpellContainer.create(1, false, false).mutableCopy();
        container.addSpellAtIndex(SpellRegistry.getSpell(spellId), level, 0, true);
        ISpellContainer.set(stack, container.toImmutable());
        return stack;
    }

    /** A native scroll carrying two spells, which no Iron's scroll does. */
    static ItemStack twoSpellScroll() {
        ItemStack stack = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainerMutable container = ISpellContainer.create(2, false, false).mutableCopy();
        container.addSpellAtIndex(SpellRegistry.getSpell("irons_spellbooks:firebolt"), 1, 0, true);
        container.addSpellAtIndex(SpellRegistry.getSpell("irons_spellbooks:heal"), 1, 1, true);
        ISpellContainer.set(stack, container.toImmutable());
        return stack;
    }

    /** Iron's own server setting that decides whether creative casters pay mana. */
    static boolean creativeManaCost() {
        return io.redspace.ironsspellbooks.config.ServerConfigs.CREATIVE_MANA_COST.get();
    }

    static void setCreativeManaCost(boolean charged) {
        TestConfig.set(io.redspace.ironsspellbooks.config.ServerConfigs.CREATIVE_MANA_COST, charged);
    }

    static float ironsMana(ServerPlayer player) {
        return IronsCompat.isLoaded()
            ? com.otectus.arsnspells.bridge.BridgeManager.getNativeIronsBridge().getMana(player) : 0.0f;
    }

    /** True when Iron's recorded no casting item for the in-flight cast. */
    static boolean castingItemIsEmpty(ServerPlayer player) {
        if (!IronsCompat.isLoaded()) {
            return true;
        }
        ItemStack stack = MagicData.getPlayerMagicData(player).getPlayerCastingItem();
        return stack == null || stack.isEmpty();
    }

    /** Index of the {@code ars_cross_<poolId>} proxy in {@code book}'s native container, or -1. */
    static int proxySlotIndex(ItemStack book, int poolId) {
        if (!IronsCompat.isLoaded()) {
            return -1;
        }
        if (!ISpellContainer.isSpellContainer(book)) {
            return -1;
        }
        String wanted = ArsCrossProxyRegistry.spellId(poolId).toString();
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells()) {
            if (slot.getSpell() != null && wanted.equals(slot.getSpell().getSpellId())) {
                return slot.index();
            }
        }
        return -1;
    }

    /** Active spell-wheel index (for {@code SpellSelection}) of {@code ars_cross_<poolId>}, or -1. */
    static int proxyWheelIndex(ItemStack book, int poolId) {
        if (!IronsCompat.isLoaded() || !ISpellContainer.isSpellContainer(book)) {
            return -1;
        }
        String wanted = ArsCrossProxyRegistry.spellId(poolId).toString();
        java.util.List<SpellSlot> active = ISpellContainer.get(book).getActiveSpells();
        for (int i = 0; i < active.size(); i++) {
            SpellSlot slot = active.get(i);
            if (slot.getSpell() != null && wanted.equals(slot.getSpell().getSpellId())) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Perform the exact dereference Iron's Inscription Table performs on the scroll slot,
     * and report whether it survives.
     *
     * <p>This is the crash reproduction, spelled the way Iron's spells it:
     * {@code ISpellContainer.get(stack).getSpellAtIndex(0)}. Asserting
     * {@code isSpellContainer(...)} instead would test a <em>different</em> function —
     * that one reads the tag, this one decodes it — and would not catch a container that
     * is present but fails to decode.
     */
    static boolean scrollContainerDereferenceSucceeds(ItemStack stack) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        try {
            ISpellContainer container = ISpellContainer.get(stack);
            if (container == null) {
                return false;
            }
            container.getSpellAtIndex(0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * A scroll carrying the proxy for {@code poolId} in a native container — i.e. exactly what
     * Iron's creative-tab and JEI generators produce for a registered spell.
     */
    static ItemStack makeProxyScroll(int poolId) {
        if (!IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.createScrollContainer(requireProxy(poolId), 1, scroll);
        return scroll;
    }

    /** A scroll carrying a genuine (non-proxy) Iron's spell, or EMPTY if none is registered. */
    static ItemStack makeNativeScroll() {
        if (!IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        for (AbstractSpell spell : SpellRegistry.getEnabledSpells()) {
            if (spell == SpellRegistry.none()
                || ArsCrossProxyRegistry.poolIdOf(spell.getSpellResource()) >= 0) {
                continue;
            }
            ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
            ISpellContainer.createScrollContainer(spell, spell.getMinLevel(), scroll);
            return scroll;
        }
        return ItemStack.EMPTY;
    }

    /** Add a genuine Iron's spell into {@code book}'s native container, alongside whatever is there. */
    static boolean addNativeSpellToBook(ItemStack book) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        for (AbstractSpell spell : SpellRegistry.getEnabledSpells()) {
            if (spell == SpellRegistry.none()
                || ArsCrossProxyRegistry.poolIdOf(spell.getSpellResource()) >= 0) {
                continue;
            }
            ISpellContainerMutable mutable = ISpellContainer.getOrCreate(book).mutableCopy();
            int index = mutable.getMaxSpellCount();
            mutable.setMaxSpellCount(index + 1);
            if (!mutable.addSpellAtIndex(spell, spell.getMinLevel(), index, false)) {
                return false;
            }
            ISpellContainer.set(book, mutable.toImmutable());
            return true;
        }
        return false;
    }

    /**
     * How many genuine (non-proxy) Iron's spells {@code book}'s native container holds.
     *
     * <p>Counts through the modern container Iron's actually writes, so a coexistence test
     * cannot pass by inspecting the legacy {@code ISB_Spells} key that current books no longer
     * use.
     */
    static int nativeSpellCount(ItemStack book) {
        if (!IronsCompat.isLoaded()) {
            return 0;
        }
        if (!ISpellContainer.isSpellContainer(book)) {
            return 0;
        }
        int count = 0;
        for (SpellSlot slot : ISpellContainer.get(book).getActiveSpells()) {
            if (slot == null || slot.getSpell() == null) {
                continue;
            }
            if (ArsCrossProxyRegistry.poolIdOf(slot.getSpell().getSpellResource()) < 0) {
                count++;
            }
        }
        return count;
    }

    static void setIronsMana(ServerPlayer player, float mana) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        MagicData.getPlayerMagicData(player).setMana(mana);
    }

    /** Raise {@code player}'s Iron's maximum mana attribute so a funded pool is not clamped back down. */
    static void setMaxIronsMana(ServerPlayer player, double max) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        var attribute = player.getAttribute(io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA);
        if (attribute != null) attribute.setBaseValue(max);
    }

    /** Learn {@code spellId} in Iron's for {@code player} (Eldritch spells require it). */
    static void learnSpell(ServerPlayer player, String spellId) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        AbstractSpell spell = io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell(spellId);
        MagicData.getPlayerMagicData(player).getSyncedData().learnSpell(spell, false);
    }

    /** A summoned zombie owned by {@code owner}, standing at {@code pos}; the target Sacrifice needs. */
    static net.minecraft.world.entity.Entity ownedSummon(ServerPlayer owner, net.minecraft.world.phys.Vec3 pos) {
        if (!IronsCompat.isLoaded()) {
            return null;
        }
        var zombie = new io.redspace.ironsspellbooks.entity.mobs.SummonedZombie(owner.level(), owner, false);
        zombie.moveTo(pos.x, pos.y, pos.z);
        zombie.setNoAi(true);
        owner.level().addFreshEntity(zombie);
        return zombie;
    }

    /** Recasts of {@code spellId} the player still has (0 when none is pending). */
    static int remainingRecasts(ServerPlayer player, String spellId) {
        if (!IronsCompat.isLoaded()) {
            return 0;
        }
        return MagicData.getPlayerMagicData(player).getPlayerRecasts().getRemainingRecastsForSpell(spellId);
    }

    /** Whether {@code player}'s real Iron's casting slot is casting {@code spellId}. */
    static boolean castingSpell(ServerPlayer player, String spellId) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        MagicData data = MagicData.getPlayerMagicData(player);
        return data.isCasting() && spellId.equals(data.getCastingSpellId());
    }

    /** Clear every native Iron's cooldown and recast of {@code player}. */
    static void clearCooldowns(ServerPlayer player) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        MagicData data = MagicData.getPlayerMagicData(player);
        data.getPlayerCooldowns().clearCooldowns();
        data.getPlayerRecasts().removeAll(io.redspace.ironsspellbooks.capabilities.magic.RecastResult.COMMAND);
    }

    static void resetCastingState(ServerPlayer player) {
        if (!IronsCompat.isLoaded()) {
            return;
        }
        MagicData.getPlayerMagicData(player).resetCastingState();
    }
}
