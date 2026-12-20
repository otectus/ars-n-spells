package com.otectus.arsnspells.glyph.runtime;

import com.hollingsworth.arsnouveau.api.ANFakePlayer;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.event.SpellResolveEvent;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.casting.QuoteService;
import com.otectus.arsnspells.contract.CostQuote;
import com.otectus.arsnspells.contract.CostRules;
import com.otectus.arsnspells.contract.ResourceAmount;
import com.otectus.arsnspells.glyph.IronGlyphBridge;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.behavior.GlyphBehaviorSnapshot;
import com.otectus.arsnspells.glyph.behavior.VariantBehavior;
import com.otectus.arsnspells.casting.PaymentMessages;
import com.otectus.arsnspells.util.CrossCastTrace;
import com.otectus.arsnspells.util.LogPrivacy;
import com.otectus.arsnspells.util.LogThrottle;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Admission and lifetime of casts that contain imported glyphs.
 *
 * <h2>Admission (at Ars's cast event, before any effect)</h2>
 * The caster must be a player casting through a player route (not a turret, rune, entity or Ars's
 * fake player). Each imported occurrence's spell must be off its native cooldown (or have a native
 * recast pending) and not charging or channelling for another of the player's casts. The first
 * execution of every occurrence is priced and reserved together; any shortage cancels the cast
 * event, so Ars neither resolves nor charges the Ars leg. A cast admitted here can still lose its
 * Ars leg at ANS's own reservation right after this event, in which case everything held here is
 * released.
 *
 * <p><b>Repeated casts (3.4.3).</b> A projectile that hits nothing flies on until Ars removes it, a
 * minute by default. Its prepaid reservation no longer refuses a later cast of the same Iron's spell:
 * admitting that cast first hands back what the player's earlier casts still hold for the spell
 * ({@link #releaseHoldsFor}), and only a charge or channel still running for it refuses the cast
 * ({@link #continuing}). The session limit counts only sessions that still hold something
 * ({@link #activeFor}). An earlier delivery that still arrives pays at its effect boundary, where
 * Iron's cooldown is checked again ({@code GlyphRuntime}).
 *
 * <h2>Lifetime</h2>
 * The session id rides in the cast's {@code SpellContext} tag, which Ars copies into every clone,
 * projectile and delayed event. The session stays open while anything carrying it is still pending
 * (Ars projectiles, Ars delays, ANS charges and channels) and closes when the root has finished and
 * nothing is pending, or at its lifetime bound ({@link #lifetimeTicks()}). Closing releases every
 * reservation that was never spent; spent ones are never refunded. A delivery that arrives after its
 * session reached the bound is told so ({@link #expiredFor}).
 */
@EventBusSubscriber(modid = ArsNSpells.MODID)
public final class GlyphSessions {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlyphSessions.class);

    /** The context tag key carrying the session id. */
    public static final String TAG = "ars_n_spells:glyph_session";
    /**
     * The shortest lifetime bound of a session: 90 seconds, longer than Ars's default projectile
     * lifespan (60 s) plus the longest native charge or channel in the base catalog (Cloud of
     * Regeneration, 10 s). At a session's bound, anything still pending is cancelled and its unspent
     * reservation released; effects that already happened (a summon, a lingering area) are untouched.
     */
    public static final long MAX_SESSION_TICKS = 1800L;
    /** 3.4.3: the longest lifetime bound of a session, 10 minutes, however long Ars lets a projectile fly. */
    public static final long MAX_LIFETIME_TICKS = 12_000L;
    /**
     * 3.4.3: how long a session outlives Ars's longest projectile flight: 15 seconds, room for a charge or
     * channel that a projectile starts at the end of its flight (the longest base one is 10 seconds).
     */
    public static final long LIFETIME_MARGIN_TICKS = 300L;
    /**
     * 3.4.1 review CAST-05: charges and channels a player may have scheduled at once, whatever they
     * cost: a zero-cost or creative cast is bounded too. Each session is also bounded by its permits.
     */
    public static final int MAX_CONTINUATIONS_PER_PLAYER = 16;

    private static final Map<UUID, GlyphCastSession> SESSIONS = new LinkedHashMap<>();
    /** 3.4.3: how many sessions that reached their lifetime bound are remembered. */
    static final int EXPIRED_HISTORY = 1024;
    /** 3.4.3: those sessions' owners by session id, oldest first; bounded, cleared on logout and server stop. */
    private static final Map<UUID, UUID> EXPIRED = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, UUID> eldest) {
            return size() > EXPIRED_HISTORY;
        }
    };
    private static final Map<UUID, UUID> CARRIERS = new HashMap<>();
    private static final Map<SpellContext, UUID> DELAYED = new WeakHashMap<>();
    private static final Map<SpellContext, UUID> ROOTS = new WeakHashMap<>();
    private static final Set<GlyphContinuation> CONTINUATIONS = new HashSet<>();
    private static final Map<UUID, java.util.Deque<OutcomeRecord>> OUTCOMES = new HashMap<>();
    /** Outcomes remembered per player for {@code /ans glyph last} and tests; bounded. */
    public static final int OUTCOME_HISTORY = 16;

    /** One execution's result, kept briefly for diagnostics. */
    public record OutcomeRecord(ResourceLocation spell, int level, GlyphOutcome outcome, String detail, long gameTime) {}

    private GlyphSessions() {
    }

    // ---- Lookup ----

    @Nullable
    public static GlyphCastSession of(SpellContext context) {
        if (context == null || context.tag == null || !context.tag.hasUUID(TAG)) return null;
        GlyphCastSession session = SESSIONS.get(context.tag.getUUID(TAG));
        return session == null || session.closed ? null : session;
    }

    public static List<GlyphCastSession> forPlayer(UUID player) {
        List<GlyphCastSession> out = new ArrayList<>();
        for (GlyphCastSession s : SESSIONS.values()) if (s.owner.equals(player) && !s.closed) out.add(s);
        return out;
    }

    public static int activeCount() {
        return SESSIONS.size();
    }

    /**
     * 3.4.3: {@code player}'s sessions that still hold something, a prepaid reservation or a running charge
     * or channel: what {@code max_active_glyph_sessions_per_player} counts. A cast that is only travelling
     * after its hold was handed back is not active.
     */
    public static int activeFor(UUID player) {
        int count = 0;
        for (GlyphCastSession session : forPlayer(player)) {
            if (session.holding() || continuing(session)) count++;
        }
        return count;
    }

    /** Whether a charge or channel of {@code session}'s is still running. */
    private static boolean continuing(GlyphCastSession session) {
        for (GlyphContinuation continuation : CONTINUATIONS) if (continuation.session == session) return true;
        return false;
    }

    /**
     * 3.4.3: whether a charge or channel of {@code spell} is still running for one of {@code player}'s casts.
     * That alone refuses a second cast of the spell; a cast that is only travelling or delayed does not.
     */
    public static boolean continuing(UUID player, ResourceLocation spell) {
        for (GlyphContinuation continuation : CONTINUATIONS) {
            if (continuation.session.owner.equals(player) && continuation.request.key().ironSpellId().equals(spell)) return true;
        }
        return false;
    }

    /**
     * 3.4.3: a newer cast of {@code spell} is being admitted: hand back what the player's earlier casts still
     * hold for it, exactly as {@link #close} returns it. Their deliveries stay live; one that still arrives
     * pays fresh at its effect boundary, like any later execution, and meets the cooldown check there. A
     * running charge keeps its reservation: it refuses the newer cast instead.
     */
    static void releaseHoldsFor(ServerPlayer player, ResourceLocation spell) {
        for (GlyphCastSession session : forPlayer(player.getUUID())) {
            for (GlyphCastSession.Token token : session.tokens.values()) {
                if (!token.prepaid() || !token.key.ironSpellId().equals(spell)) continue;
                GlyphPayments.release(token.reservation);
                token.reservation = null;
                session.record("released its hold on " + spell + " for a newer cast");
            }
        }
    }

    /**
     * 3.4.3: the lifetime bound of a session admitted now. Ars removes a projectile that hits nothing after
     * its {@code max_lifespan}, a server setting (60 seconds by default, unbounded); a session lives that
     * long plus {@link #LIFETIME_MARGIN_TICKS}, at least {@link #MAX_SESSION_TICKS} and at most
     * {@link #MAX_LIFETIME_TICKS}.
     */
    public static long lifetimeTicks() {
        int seconds;
        try {
            seconds = com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile.INSTANCE.getProjectileLifespan();
        } catch (RuntimeException unavailable) {
            seconds = 60; // Ars's own default, as it answers before its config is loaded
        }
        return lifetimeFor(seconds);
    }

    /** {@link #lifetimeTicks()} for an Ars projectile lifespan of {@code projectileSeconds}. */
    public static long lifetimeFor(long projectileSeconds) {
        long flight = Math.max(0L, projectileSeconds) * 20L;
        return Math.min(MAX_LIFETIME_TICKS, Math.max(MAX_SESSION_TICKS, flight + LIFETIME_MARGIN_TICKS));
    }

    /** 3.4.3: whether {@code context} belongs to a session of {@code player}'s that reached its lifetime bound. */
    public static boolean expiredFor(SpellContext context, UUID player) {
        if (context == null || context.tag == null || !context.tag.hasUUID(TAG)) return false;
        return player.equals(EXPIRED.get(context.tag.getUUID(TAG)));
    }

    /** For the GameTest harness only: bring a player's open sessions to their lifetime bound now. */
    public static void expireForTesting(UUID player) {
        for (GlyphCastSession session : SESSIONS.values()) {
            if (session.owner.equals(player)) session.expiresTick = 0;
        }
    }

    /**
     * The caster as a supported player route, or null (turrets, runes, entities, fake players).
     * Audit ANS-002: NeoForge's own {@code FakePlayer}, which other mods' automation uses, is refused
     * as Ars's {@code ANFakePlayer} always was; the contract reserves imported glyphs for real players.
     */
    @Nullable
    public static ServerPlayer supportedCaster(SpellContext context) {
        if (context == null) return null;
        LivingEntity caster = context.getUnwrappedCaster();
        if (!(caster instanceof ServerPlayer player) || isAutomation(caster) || context.castingTile != null) {
            return null;
        }
        var wrapped = context.getCaster();
        if (wrapped == null) return null;
        var type = wrapped.getCasterType();
        if (type != SpellContext.CasterType.PLAYER && type != SpellContext.CasterType.LIVING_ENTITY) return null;
        return player;
    }

    /** Whether {@code entity} is a fake player of either kind (audit ANS-002). */
    public static boolean isAutomation(@Nullable net.minecraft.world.entity.Entity entity) {
        return entity instanceof net.neoforged.neoforge.common.util.FakePlayer || entity instanceof ANFakePlayer;
    }

    // ---- Admission ----

    /** One imported occurrence of a recipe, with its effective level. */
    record Occurrence(int index, ImportedIronEffect effect, int effectiveLevel) {}

    static List<Occurrence> occurrences(Spell spell, @Nullable LivingEntity caster) {
        List<Occurrence> out = new ArrayList<>();
        List<AbstractSpellPart> recipe = spell.unsafeList();
        for (int i = 0; i < recipe.size(); i++) {
            if (recipe.get(i) instanceof ImportedIronEffect effect) {
                out.add(new Occurrence(i, effect, effectiveLevel(effect,
                    spell.getBuffsAtIndex(i, caster, AugmentAmplify.INSTANCE),
                    spell.getBuffsAtIndex(i, caster, AugmentDampen.INSTANCE))));
            }
        }
        return out;
    }

    /**
     * Base level, raised by Amplify (at most two levels) and lowered by Dampen, bounded below by the
     * spell's minimum. Not bounded above here: {@link #requestedAboveMax} refuses an Amplified level
     * above Iron's live maximum instead of clamping it.
     */
    public static int effectiveLevel(ImportedIronEffect effect, int amplify, int dampen) {
        return GlyphArithmetic.effectiveLevel(effect.key().baseLevel(), effect.entry().minLevel(), Integer.MAX_VALUE,
            amplify, dampen);
    }

    /** Whether {@code level} is above Iron's live maximum for the glyph's spell (a lowered maximum). */
    public static boolean requestedAboveMax(ImportedIronEffect effect, int level) {
        return level > GlyphBehavior.current().liveMax(effect.entry());
    }

    /** Runs before other listeners can act on a cast that will be refused anyway. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSpellCast(SpellCastEvent event) {
        if (event.isCanceled() || event.context == null || event.spell == null) return;
        LivingEntity entity = event.context.getUnwrappedCaster();
        if (entity == null || entity.level().isClientSide()) return;
        List<Occurrence> occurrences = occurrences(event.spell, entity);
        if (occurrences.isEmpty()) return;
        if (of(event.context) != null) return; // Already admitted: the same context entered the resolver again.
        ServerPlayer player = supportedCaster(event.context);
        if (player == null) {
            if (LogThrottle.allow(new UUID(0, 0), 5_000))
                LOGGER.info("[ImportedGlyphs] refused a cast with imported glyphs from an unsupported caster ({}); only player casts may run them",
                    event.context.getCaster() == null ? "none" : event.context.getCaster().getCasterType().id);
            event.setCanceled(true);
            return;
        }
        Component refusal = admit(player, event.context, event.spell, occurrences);
        if (refusal != null) {
            player.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
            for (Occurrence occurrence : occurrences) {
                recordOutcome(player, occurrence.effect().key(), occurrence.effectiveLevel(), GlyphOutcome.REJECTED,
                    "admission: " + detail(refusal));
            }
            event.setCanceled(true);
        }
    }

    /** Admit a root cast. Returns the refusal, or null when admitted (session created and stamped). */
    @Nullable
    static Component admit(ServerPlayer player, SpellContext context, Spell spell, List<Occurrence> occurrences) {
        GlyphBehaviorSnapshot snapshot = GlyphBehavior.current();
        IronGlyphBridge bridge = IronGlyphBridges.get();
        Set<ResourceLocation> spells = new java.util.LinkedHashSet<>();
        for (Occurrence occurrence : occurrences) {
            VariantBehavior behavior = snapshot.variant(occurrence.effect().key());
            if (!behavior.available()) {
                return Component.translatable("ars_n_spells.glyph.validation.dormant", occurrence.effect().spellName(),
                    Component.translatable(behavior.dormancy().translationKey()));
            }
            // A lowered maximum cannot be bypassed with Amplify: refused, never clamped.
            if (requestedAboveMax(occurrence.effect(), occurrence.effectiveLevel())) {
                return Component.translatable("ars_n_spells.glyph.refused.above_max", occurrence.effect().spellName(),
                    occurrence.effectiveLevel(), snapshot.liveMax(occurrence.effect().entry()));
            }
            ResourceLocation spellId = occurrence.effect().key().ironSpellId();
            if (spells.add(spellId)) {
                Component nativeRefusal = bridge.nativeRefusal(player, spellId, !bridge.hasPendingRecast(player, spellId));
                if (nativeRefusal != null) return nativeRefusal;
                // 3.4.3: only a charge or channel still running for the spell keeps this cast out.
                if (continuing(player.getUUID(), spellId)) {
                    return Component.translatable("ars_n_spells.glyph.refused.pending", occurrence.effect().spellName());
                }
            }
        }
        // 3.4.3: before the session limit (a session that holds nothing is not active) and before the
        // reservations below (a caster low on mana pays for this cast with what the earlier one held).
        for (ResourceLocation spellId : spells) releaseHoldsFor(player, spellId);
        if (activeFor(player.getUUID()) >= snapshot.settings().maxActiveSessions()) {
            return Component.translatable("ars_n_spells.glyph.refused.sessions", snapshot.settings().maxActiveSessions());
        }
        CostRules rules = QuoteService.currentRules();
        // 3.4.3: as long as Ars lets this cast's projectile fly, within the published bounds.
        long lifetime = lifetimeTicks();
        GlyphCastSession session = new GlyphCastSession(player, spell, rules,
            snapshot.generation(), player.level().getGameTime(), lifetime, snapshot.settings().maxForeignEmissions());
        boolean charges = bridge.chargesMana(player);
        List<GlyphPayments.Reservation> made = new ArrayList<>();
        boolean accepted = false;
        try {
            for (Occurrence occurrence : occurrences) {
                GlyphCastSession.Token token = new GlyphCastSession.Token(occurrence.index(), occurrence.effect().key());
                ResourceLocation spellId = occurrence.effect().key().ironSpellId();
                // 3.4.1: Iron's own level modifiers, once per occurrence; the quote, the events and the
                // effect all start from it (Iron's native callers apply getLevelFor the same way).
                token.effectiveLevel = occurrence.effectiveLevel();
                token.nativeLevel = bridge.levelFor(spellId, occurrence.effectiveLevel(), player);
                // A native recast is free in Iron's: admit it without its original price.
                if (charges && !bridge.hasPendingRecast(player, spellId)) {
                    CostQuote quote = GlyphPayments.quote(player, bridge.manaCost(spellId, token.nativeLevel), rules);
                    GlyphPayments.Shortage[] shortage = new GlyphPayments.Shortage[1];
                    GlyphPayments.Reservation reservation = GlyphPayments.reserve(player, quote,
                        "glyph:" + session.id + ":" + occurrence.index(), lifetime + 200, shortage);
                    if (reservation == null) {
                        return shortageMessage(occurrence.effect(), shortage[0]);
                    }
                    made.add(reservation);
                    token.reservation = reservation;
                }
                session.tokens.put(occurrence.index(), token);
            }
            if (context.tag == null) return Component.translatable("message.ars_n_spells.cast.payment_failed");
            context.tag.putUUID(TAG, session.id);
            SESSIONS.put(session.id, session);
            ROOTS.put(context, session.id);
            session.record("admitted " + occurrences.size() + " occurrence(s), reserved " + made.size());
            trace(player, session, "admitted", "occurrences", occurrences.size(), "reserved", made.size(), "mode", rules.modeName());
            accepted = true;
            return null;
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("[ImportedGlyphs] admission failed after reserving {} payment attempt(s)", made.size(), failure);
            return Component.translatable("message.ars_n_spells.cast.payment_failed");
        } finally {
            if (!accepted) {
                SESSIONS.remove(session.id);
                ROOTS.remove(context, session.id);
                if (context.tag != null && context.tag.hasUUID(TAG) && session.id.equals(context.tag.getUUID(TAG)))
                    context.tag.remove(TAG);
                made.forEach(GlyphPayments::release);
            }
        }
    }

    /**
     * A refusal as recorded in the outcome history: its translation key when it has one, so
     * diagnostics and tests read a stable reason whatever language the server resolves.
     */
    static String detail(Component why) {
        return why.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translatable
            ? translatable.getKey() : why.getString();
    }

    static Component shortageMessage(ImportedIronEffect effect, @Nullable GlyphPayments.Shortage shortage) {
        if (shortage == null || !Double.isFinite(shortage.required())) {
            return Component.translatable("message.ars_n_spells.cast.payment_failed");
        }
        Component unit = Component.translatable("ars_n_spells.resource." + shortage.unit().name().toLowerCase(java.util.Locale.ROOT));
        return withManaOnlyNote(Component.translatable("message.ars_n_spells.cast.insufficient", unit, effect.spellName(),
            PaymentMessages.amount(shortage.required()), PaymentMessages.amount(Math.max(0, shortage.available()))));
    }

    /**
     * 3.4.1 review PAYMENT-01: Animus pays native Iron's casts with Life Essence inside Iron's own mana
     * block, which an imported glyph never runs through, so imported glyphs are paid only in mana. When
     * Animus is installed, a mana shortage says so instead of leaving the player to wonder why a native
     * cast of the same spell succeeds.
     */
    static Component withManaOnlyNote(Component shortage) {
        if (!net.neoforged.fml.ModList.get().isLoaded(ANIMUS)) return shortage;
        return shortage.copy().append(" ").append(Component.translatable("message.ars_n_spells.glyph.refused.mana_only_note", "Animus"));
    }

    static final String ANIMUS = "animus";

    // ---- Root lifecycle hooks (from MixinSpellResolverPreCast / MixinSpellResolverMana) ----

    /** The root's Ars leg was committed: the form launched. */
    public static void rootLaunched(SpellContext context) {
        UUID id = ROOTS.get(context);
        GlyphCastSession session = id == null ? null : SESSIONS.get(id);
        if (session != null) session.launched = true;
    }

    /**
     * A root resolver entry returned. {@code refusedBeforeEffects}: the cast event was cancelled
     * or the Ars leg could not be reserved, so nothing ran and everything is released.
     */
    public static void rootFinished(SpellContext context, boolean refusedBeforeEffects) {
        UUID id = ROOTS.remove(context);
        GlyphCastSession session = id == null ? null : SESSIONS.get(id);
        if (session == null) return;
        if (refusedBeforeEffects && session.emissions == 0 && session.pending == 0) {
            close(session, GlyphOutcome.CANCELED, "root refused before effects");
            return;
        }
        session.rootFinished = true;
        maybeClose(session);
    }

    // ---- Pending work tracking ----

    static void pendingStarted(GlyphCastSession session) {
        session.pending++;
    }

    static void pendingEnded(GlyphCastSession session) {
        session.pending = Math.max(0, session.pending - 1);
        maybeClose(session);
    }

    static void register(GlyphContinuation continuation) {
        CONTINUATIONS.add(continuation);
    }

    static void unregister(GlyphContinuation continuation) {
        CONTINUATIONS.remove(continuation);
    }

    /** {@code player}'s charges and channels still running. */
    public static int continuationsFor(UUID player) {
        int count = 0;
        for (GlyphContinuation continuation : CONTINUATIONS) if (continuation.session.owner.equals(player)) count++;
        return count;
    }

    /** Every continuation still running, for diagnostics and the leak tests. */
    public static int continuationCount() {
        return CONTINUATIONS.size();
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof EntityProjectileSpell projectile)) return;
        var resolver = projectile.resolver();
        if (resolver == null) return;
        GlyphCastSession session = of(resolver.spellContext);
        if (session != null && CARRIERS.putIfAbsent(projectile.getUUID(), session.id) == null) {
            pendingStarted(session);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        UUID id = CARRIERS.remove(event.getEntity().getUUID());
        GlyphCastSession session = id == null ? null : SESSIONS.get(id);
        if (session != null) pendingEnded(session);
    }

    /** Ars delays: a resume that ended delayed has more to do later; one that ended undelayed is done. */
    @SubscribeEvent
    public static void onResolvePost(SpellResolveEvent.Post event) {
        SpellContext context = event.context;
        GlyphCastSession session = of(context);
        if (session == null) {
            DELAYED.remove(context);
            return;
        }
        boolean ours = context.getDelayedSpellEvent() instanceof GlyphContinuation;
        if (context.isDelayed() && !ours) {
            if (DELAYED.putIfAbsent(context, session.id) == null) pendingStarted(session);
        } else if (DELAYED.remove(context) != null) {
            pendingEnded(session);
        }
    }

    // ---- Closing ----

    static void maybeClose(GlyphCastSession session) {
        if (!session.closed && session.rootFinished && session.pending <= 0) {
            close(session, session.emissions > 0 ? GlyphOutcome.COMPLETED : GlyphOutcome.CANCELED, "nothing pending");
        }
    }

    static void close(GlyphCastSession session, GlyphOutcome outcome, String why) {
        if (session.closed) return;
        session.closed = true;
        int released = 0;
        for (GlyphCastSession.Token token : session.tokens.values()) {
            if (token.prepaid()) {
                GlyphPayments.release(token.reservation);
                released++;
            }
        }
        if (LIFETIME_BOUND.equals(why)) EXPIRED.put(session.id, session.owner);
        for (GlyphContinuation continuation : List.copyOf(CONTINUATIONS)) {
            if (continuation.session == session) continuation.cancel("session closed: " + why);
        }
        session.lastOutcome = session.lastOutcome == null ? outcome : session.lastOutcome;
        session.record("closed (" + why + "), released " + released);
        SESSIONS.remove(session.id);
        LOGGER.debug("[ImportedGlyphs] session {} closed: {} emissions, released {} reservation(s) ({})",
            session.id, session.emissions, released, why);
    }

    /** Why the sweep closes a session that reached its lifetime bound. */
    static final String LIFETIME_BOUND = "lifetime bound reached";

    /**
     * Close every open session: imported glyphs were turned off (3.4.1 review CAST-03). What is in
     * flight stops promptly with its unspent funds returned; a channel that already pulsed keeps its
     * native cooldown.
     */
    public static void closeEverything(String why) {
        for (GlyphCastSession session : List.copyOf(SESSIONS.values())) close(session, GlyphOutcome.CANCELED, why);
    }

    public static void closeAllFor(UUID player, String why) {
        for (GlyphCastSession session : List.copyOf(SESSIONS.values())) {
            if (session.owner.equals(player)) close(session, GlyphOutcome.CANCELED, why);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (SESSIONS.isEmpty() || server.getTickCount() % 20 != 0) return;
        long now = server.overworld().getGameTime();
        for (GlyphCastSession session : List.copyOf(SESSIONS.values())) {
            if (now >= session.expiresTick) {
                close(session, GlyphOutcome.CANCELED, LIFETIME_BOUND);
            } else if (session.ownerGone()) {
                close(session, GlyphOutcome.CANCELED, "owner gone");
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            UUID playerId = event.getEntity().getUUID();
            closeAllFor(playerId, "owner logged out");
            OUTCOMES.remove(playerId);
            EXPIRED.values().removeIf(playerId::equals);
            // ANS-23: clear per-player debug payment history after closing sessions and final releases.
            com.otectus.arsnspells.casting.PaymentTimeline.clear(playerId);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) closeAllFor(player.getUUID(), "owner died");
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            for (GlyphContinuation continuation : List.copyOf(CONTINUATIONS)) {
                if (continuation.session.owner.equals(event.getEntity().getUUID())) continuation.cancel("caster changed dimension");
            }
        }
    }

    /** Iron's own rule for long casts: damage interrupts a charge unless the spell or gear says otherwise. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player) || CONTINUATIONS.isEmpty()) return;
        IronGlyphBridge bridge = IronGlyphBridges.get();
        for (GlyphContinuation continuation : List.copyOf(CONTINUATIONS)) {
            if (continuation.charging() && continuation.session.owner.equals(player.getUUID())
                    && bridge.interruptsCharge(continuation.request.key().ironSpellId(), player, event.getSource())) {
                continuation.cancel("interrupted by damage");
                player.displayClientMessage(Component.translatable("ars_n_spells.glyph.charge_interrupted",
                    continuation.effect.spellName()).withStyle(ChatFormatting.RED), true);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (GlyphCastSession session : List.copyOf(SESSIONS.values())) close(session, GlyphOutcome.CANCELED, "server stopping");
        SESSIONS.clear();
        EXPIRED.clear();
        CARRIERS.clear();
        DELAYED.clear();
        ROOTS.clear();
        CONTINUATIONS.clear();
        OUTCOMES.clear();
        // ANS-23: drain debug payment histories after session teardown completes.
        com.otectus.arsnspells.casting.PaymentTimeline.clearAll();
    }

    static void recordOutcome(ServerPlayer player, com.otectus.arsnspells.glyph.ImportedGlyphKey key, int level,
                              GlyphOutcome outcome, String detail) {
        java.util.Deque<OutcomeRecord> history = OUTCOMES.computeIfAbsent(player.getUUID(), k -> new java.util.ArrayDeque<>());
        if (history.size() >= OUTCOME_HISTORY) history.removeFirst();
        history.addLast(new OutcomeRecord(key.ironSpellId(), level, outcome, detail, player.level().getGameTime()));
    }

    /** One channel pulse as Iron's cast event settled it, for diagnostics and the pulse-level tests. */
    public static void recordPulse(GlyphRequest request, int level, int cost) {
        recordOutcome(request.caster(), request.key(), level, GlyphOutcome.EFFECT_APPLIED, "pulse at level " + level + ", cost " + cost);
    }

    /** The most recent outcomes for {@code player}, oldest first. */
    public static List<OutcomeRecord> outcomes(UUID player) {
        java.util.Deque<OutcomeRecord> history = OUTCOMES.get(player);
        return history == null ? List.of() : List.copyOf(history);
    }

    public static void clearOutcomes(UUID player) {
        OUTCOMES.remove(player);
    }

    static void trace(Player player, GlyphCastSession session, String stage, Object... kv) {
        Object[] all = new Object[kv.length + 4];
        all[0] = "session";
        all[1] = session.id;
        all[2] = "stage";
        all[3] = stage;
        System.arraycopy(kv, 0, all, 4, kv.length);
        CrossCastTrace.log(session.id, player, CrossCastTrace.Side.S, CrossCastTrace.Stage.GLYPH_INVOCATION, all);
    }

    /** Diagnostics: one line per open session of {@code player}. */
    public static List<String> describe(UUID player) {
        List<String> lines = new ArrayList<>();
        for (GlyphCastSession s : forPlayer(player)) {
            double held = 0;
            for (GlyphPayments.Reservation r : s.heldReservations())
                for (ResourceAmount leg : r.quote().legs()) held += leg.amount();
            lines.add(s.id.toString().substring(0, 8) + " emissions=" + s.emissions + " pending=" + s.pending
                + " held=" + PaymentMessages.amount(held) + " generation=" + s.behaviorGeneration
                + " root=" + (s.rootFinished ? "finished" : "running") + " last=" + s.lastOutcome
                + " owner=" + LogPrivacy.token(s.owner));
        }
        return lines;
    }
}
