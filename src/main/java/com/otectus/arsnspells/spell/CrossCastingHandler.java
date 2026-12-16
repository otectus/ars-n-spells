package com.otectus.arsnspells.spell;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCostCalcEvent;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.config.ManaUnificationMode;
import com.otectus.arsnspells.network.CrossCastRequestPayload;
import com.otectus.arsnspells.network.PacketHandler;
import com.otectus.arsnspells.spell.target.CastTargetHint;
import com.otectus.arsnspells.spell.target.CastTargetResolver;
import com.otectus.arsnspells.spell.target.ValidatedCastTarget;
import com.otectus.arsnspells.util.AdvancementUtil;
import com.otectus.arsnspells.util.ArsSpellIntegrity;
import com.otectus.arsnspells.util.CrossCastTrace;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Cross-cast item right-click flow + Ars spell-cost interception.
 *
 * <p>On right-click of an item carrying a {@link CrossModSpellList} component:
 * <ul>
 *   <li>Sneak-right-click cycles the selected inscription forward.</li>
 *   <li>Normal right-click casts the selected inscription via either
 *       {@link SpellResolver} (Ars) or {@link AbstractSpell#attemptInitiateCast}
 *       (Iron's).</li>
 * </ul>
 *
 * <p>For Ars casts: deserialises the embedded {@link Spell} via
 * {@link Spell#CODEC} against {@link NbtOps} (the cross-cast NBT shape was
 * preserved through the data-component port), picks its target on the server
 * and hands it to the matching resolver entry point through
 * {@link ArsCastDispatcher}. For Iron's casts: looks the spell up by id in
 * {@link SpellRegistry#REGISTRY} and starts it with {@link CastSource#SPELLBOOK}
 * semantics, because a generic ANS carrier is reusable (it is not consumed like
 * a native scroll).
 *
 * <p>Interaction precedence (3.4.0) follows an Ars spellbook: a block's or an
 * entity's own right-click interaction (a chest, a villager) runs first and
 * consumes the click; only a click that passes it reaches the item use, where
 * the carrier sends its one cast request. On a block, the carrier item's own
 * use-on behaviour is replaced by the cast. Neither the block event nor the two
 * entity events ever cast, so one click is one request.
 *
 * <p>The {@link SpellCostCalcEvent} hook applies the cross-cast cost
 * multiplier ({@link AnsConfig#CROSS_CAST_COST_MULTIPLIER}) on Ars-side casts
 * routed through {@link CrossCastContext}. Iron's-side multiplier is applied
 * by {@link CrossCastIronsHandler} on {@code SpellOnCastEvent}.
 */
@EventBusSubscriber(modid = ArsNSpells.MODID)
public class CrossCastingHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(CrossCastingHandler.class);

    // TTL for cross-cast context entries lives in CrossCastContext.DEFAULT_TTL_TICKS.

    // -------------------------------------------------------------------------
    //  Static API consumed by the inscribe / uninscribe rituals (unchanged).
    // -------------------------------------------------------------------------

    /** Inscribe an Ars Nouveau spell onto a stack. */
    public static boolean addCrossModSpell(ItemStack stack, Spell spell) {
        if (spell == null || stack == null || stack.isEmpty()) return false;
        CompoundTag arsTag = encodeArsSpell(spell);
        if (arsTag == null || arsTag.isEmpty()) return false;
        return CrossModSpellComponents.addCrossModSpell(
            stack,
            CrossModSpellComponents.ARS_PLACEHOLDER_ID,
            1,
            CrossSpellType.ARS_NOUVEAU,
            arsTag
        );
    }

    /**
     * Serialise a {@link Spell} via its MapCodec into the CompoundTag shape the
     * cross-cast component stores. Shared by inscription, export, and tooltip
     * paths so the payload format never diverges.
     */
    public static CompoundTag encodeArsSpell(Spell spell) {
        if (spell == null) return null;
        var encoded = Spell.CODEC.codec().encodeStart(NbtOps.INSTANCE, spell).result().orElse(null);
        return (encoded instanceof CompoundTag c) ? c : null;
    }

    /** Inscribe a foreign-mod spell by id + level + type. */
    public static boolean addCrossModSpell(ItemStack stack, ResourceLocation spellId, int spellLevel,
                                           CrossSpellType type) {
        return addCrossModSpell(stack, spellId, spellLevel, type, null);
    }

    public static boolean addCrossModSpell(ItemStack stack, ResourceLocation spellId, int spellLevel,
                                           CrossSpellType type, CompoundTag arsSpellTag) {
        return CrossModSpellComponents.addCrossModSpell(stack, spellId, spellLevel, type, arsSpellTag);
    }

    /** Strip every inscription artifact from a stack. */
    public static void clearCrossModSpells(ItemStack stack) {
        CrossModSpellComponents.clear(stack);
    }

    // -------------------------------------------------------------------------
    //  Event handlers
    // -------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        InteractionHand hand = event.getHand();
        // Only process main hand to avoid double-casting.
        if (hand != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        // Payload gate: cross-cast availability is decoupled from mana unification.
        // Disabled mode still permits inscribed items to cast; only mana sharing is
        // suppressed there.
        if (!CrossModSpellComponents.has(stack)) {
            return;
        }
        // 3.0.0: Iron's spellbooks cast their bound Ars entries through Iron's own
        // right-click flow (native wheel -> ars_cross proxy spell -> castArsSpell).
        // Hijacking the click here would suppress Iron's native casting entirely.
        // isIronsSpellBook returns false when Iron's is absent, so this gate is safe
        // on Iron's-less installs.
        if (IronsBookBindingUtil.isIronsSpellBook(stack)) {
            return;
        }
        Player player = event.getEntity();

        if (player.level().isClientSide()) {
            // Client: announce intent via payload, then cancel local use prediction so
            // vanilla item-use animations and side-effects do not race with the
            // server-authoritative cast. The client resolves NOTHING itself; it only sends
            // its aim and what its crosshair rests on, which the server re-checks.
            UUID clientAttempt = UUID.randomUUID();
            CrossCastRequestPayload.Action action = player.isCrouching()
                ? CrossCastRequestPayload.Action.CYCLE
                : CrossCastRequestPayload.Action.CAST;
            int clientIndex = CrossModSpellComponents.get(stack).normalizedIndex();
            CastTargetHint hint = action == CrossCastRequestPayload.Action.CAST
                ? ClientHook.capture(player) : CastTargetHint.ABSENT;
            PacketHandler.sendToServer(
                new CrossCastRequestPayload(hand, action, clientIndex, clientAttempt,
                    com.otectus.arsnspells.network.CarrierFingerprint.of(stack, player.level().registryAccess()), hint));
            CrossCastTrace.log(clientAttempt, player, CrossCastTrace.Side.C,
                CrossCastTrace.Stage.REQUEST_SENT,
                "hand", hand, "action", action, "index", clientIndex, "claim", hint.kind());
            // A consuming result ends this click: without it the client would go on to the
            // offhand item's own use in the same click.
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }

        // Server-side: suppress vanilla right-click. The payload path executes the
        // cast; this cancel only stops native item-use running alongside it. The client
        // still sends the vanilla use packet after its own cancel (NeoForge predicts the
        // use either way), so this branch does fire for every click; it must never cast.
        event.setCanceled(true);
    }

    /**
     * A carrier used on a block: the block's own interaction keeps precedence, the carrier
     * item's own use-on behaviour does not run, and nothing is cast here. The click then reaches
     * the item use, which sends the one cast request. Both sides, so prediction and server agree.
     */
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!CrossModSpellComponents.has(stack) || IronsBookBindingUtil.isIronsSpellBook(stack)
                || event.getEntity().isSecondaryUseActive()) {
            return;
        }
        event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
    }

    /**
     * Server-authoritative cross-cast entry point. Invoked exclusively from
     * {@link CrossCastRequestPayload#handleOnServer}. Re-reads the stack from the
     * sender's hand (no client trust), validates the payload, then dispatches to the
     * upstream runtime.
     *
     * @return true if the cast was attempted (handed off to upstream), false if the
     *         payload was empty, invalid, or rejected before handoff
     */
    public static boolean serverHandleCast(ServerPlayer player, ItemStack item, InteractionHand hand,
                                           CrossCastRequestPayload.Action action, UUID attemptId) {
        return serverHandleCast(player, item, hand, action, attemptId, CastTargetHint.ABSENT);
    }

    /**
     * {@link #serverHandleCast(ServerPlayer, ItemStack, InteractionHand, CrossCastRequestPayload.Action, UUID)}
     * with the client's aim and claimed target, which only ever aim the server's own pick.
     */
    public static boolean serverHandleCast(ServerPlayer player, ItemStack item, InteractionHand hand,
                                           CrossCastRequestPayload.Action action, UUID attemptId,
                                           CastTargetHint hint) {
        if (player == null || item == null || item.isEmpty()) {
            return false;
        }
        if (hand != InteractionHand.MAIN_HAND || action == null || !player.isAlive()
            || player.isSpectator() || player.isSleeping() || player.containerMenu != player.inventoryMenu
            || item != player.getItemInHand(hand) || IronsBookBindingUtil.isIronsSpellBook(item)) {
            return false;
        }
        if (CrossModSpellComponents.schemaVersion(item) > CrossModSpellComponents.SCHEMA_VERSION) {
            player.displayClientMessage(Component.translatable("arsnspells.crosscast.invalid.future_schema"), true);
            return false;
        }
        CrossModSpellList list = CrossModSpellComponents.get(item);
        if (list.isEmpty()) {
            return false;
        }

        int index = list.normalizedIndex();

        if (action == CrossCastRequestPayload.Action.CYCLE) {
            int nextIndex = (index + 1) % list.size();
            CrossModSpellComponents.setSelectedIndex(item, nextIndex);
            player.displayClientMessage(
                Component.translatable("arsnspells.crosscast.selected", nextIndex + 1, list.size())
                    .withStyle(ChatFormatting.AQUA),
                true);
            CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
                CrossCastTrace.Stage.CYCLE_APPLIED,
                "from", index, "to", nextIndex, "size", list.size());
            return true;
        }

        CrossModSpell entry = list.spells().get(index);
        CrossCastValidator.ValidationResult vr =
            CrossCastValidator.validate(entry, index, list.size());
        if (!vr.ok()) {
            CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
                CrossCastTrace.Stage.DESCRIPTOR_REJECTED,
                "reason", vr.reasonKey(), "index", index);
            player.displayClientMessage(
                Component.translatable(vr.reasonKey()).withStyle(ChatFormatting.RED), true);
            return false;
        }
        CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
            CrossCastTrace.Stage.DESCRIPTOR_VALIDATED,
            "type", entry.typeName(), "index", index, "spellId", entry.spellId());

        if (CrossSpellType.ARS_NOUVEAU.name().equals(entry.typeName())) {
            boolean castOk = castArsSpell(player, item, entry, attemptId, hand, hint);
            if (castOk) {
                AdvancementUtil.grant(player, "first_cross_cast");
            }
            return castOk;
        }
        if (CrossSpellType.IRONS_SPELLBOOKS.name().equals(entry.typeName())) {
            // Iron's cross-casts grant first_cross_cast in IronsCastLifecycle.startEffect
            // once a cast (instant, charged, or channelled) actually reaches its effect.
            return castIronsSpell(player, item, entry, attemptId);
        }
        return false;
    }

    /** Capture the final native cost after upstream modifiers, then apply the cross-cast premium once. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onArsSpellCost(SpellCostCalcEvent event) {
        com.otectus.arsnspells.casting.ArsCastPayments.quoteEvent(event);
    }

    private static void logDebug(String message, Object... args) {
        if (AnsConfig.debugEnabled()) {
            LOGGER.info(message, args);
        }
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        // ServerPlayer, not Player: CrossCastContext is server-side state keyed by UUID, and
        // on an integrated server both logical sides share the map. Ticking it for the client
        // player evicted the server player's own in-flight context using client game time.
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            return;
        }
        if (player.tickCount % 20 != 0) {
            return;
        }
        CrossCastContext.cleanupExpired(player, player.level().getGameTime());
    }

    // -------------------------------------------------------------------------
    //  Cast invocation paths
    // -------------------------------------------------------------------------

    /**
     * Cast the Ars Nouveau entry. Deserialises the embedded spell via the
     * Ars 5.x {@link Spell#CODEC}, builds a {@link SpellContext} via
     * {@link SpellContext#fromEntity(Spell, net.minecraft.world.entity.LivingEntity, ItemStack)},
     * picks the target on the server ({@link CastTargetResolver}) and resolves through the
     * entry point the spell's form needs ({@link ArsCastDispatcher}).
     *
     * <p>Public so the native-wheel proxy spells
     * ({@code spell.irons.ArsCrossProxySpell}) can delegate their server-side
     * {@code onCast} into the exact same cost/multiplier/context pipeline.
     */
    public static boolean castArsSpell(Player player, ItemStack stack, CrossModSpell entry) {
        return castArsSpell(player, stack, entry, null);
    }

    /**
     * As {@link #castArsSpell(Player, ItemStack, CrossModSpell)}, carrying the trace
     * attempt id minted at payload receipt so the resolve stages can be correlated with
     * the request that started them. Without a hint the server picks along the player's own
     * rotation, which is what a native wheel, hotkey or staff cast has.
     */
    public static boolean castArsSpell(Player player, ItemStack stack, CrossModSpell entry, UUID attemptId) {
        return castArsSpell(player, stack, entry, attemptId, InteractionHand.MAIN_HAND, null);
    }

    /**
     * The full Ars cast: {@code hand} is the hand the cast is attributed to (a block cast carries
     * it in its use context) and {@code hint} the client's input-time aim, if the request had one.
     */
    public static boolean castArsSpell(Player player, ItemStack stack, CrossModSpell entry, UUID attemptId,
                                       InteractionHand hand, CastTargetHint hint) {
        if (player == null || stack == null || entry == null) return false;
        if (CrossModSpellComponents.schemaVersion(stack) > CrossModSpellComponents.SCHEMA_VERSION) {
            player.displayClientMessage(Component.translatable("arsnspells.crosscast.invalid.future_schema"), true);
            return false;
        }
        if (!entry.payloadWithinBudget()) {
            player.displayClientMessage(Component.translatable("arsnspells.crosscast.invalid.payload_budget"), true);
            return false;
        }
        Optional<CompoundTag> tag = entry.arsSpellTag();
        if (tag.isEmpty()) {
            return false;
        }
        // Checked BEFORE decoding, because decoding is where the evidence is lost: Ars 5.x
        // substitutes EffectBreak for any glyph whose mod is gone, so the decoded Spell is the
        // right length, passes isValid(), casts, and does something the player never built.
        List<String> missingGlyphs = ArsSpellIntegrity.missingGlyphIds(tag.get());
        if (!missingGlyphs.isEmpty()) {
            LOGGER.warn("Cross-mod Ars spell references {} glyph(s) that are no longer registered: {}",
                missingGlyphs.size(), missingGlyphs);
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(
                    Component.translatable("message.ars_n_spells.crosscast.invalid.missing_glyphs",
                        ArsSpellIntegrity.describeMissing(missingGlyphs))
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        // Same pre-decode discipline for glyphs that exist but must not leave their own caster
        // (see ModTags.CROSS_CAST_BLACKLIST). CrossCastValidator already refuses these on the
        // request path; this guards the proxy-spell path, which reaches castArsSpell directly.
        List<String> blacklistedGlyphs = ArsSpellIntegrity.blacklistedGlyphIds(tag.get());
        if (!blacklistedGlyphs.isEmpty()) {
            LOGGER.warn("Cross-mod Ars spell uses {} glyph(s) tagged cross_cast_blacklist: {}",
                blacklistedGlyphs.size(), blacklistedGlyphs);
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(
                    Component.translatable("message.ars_n_spells.crosscast.invalid.blacklisted_glyphs.detail",
                        ArsSpellIntegrity.describeMissing(blacklistedGlyphs))
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }

        Spell spell = decodeArsSpell(tag.get());
        if (spell == null || spell.size() == 0) {
            return false;
        }
        if (player.level().isClientSide()) {
            // Mark on server side only — the right-click event fires on both sides.
            return true;
        }
        SpellContext castContext = null;
        try {
            CrossCastContext.beginWithAttempt(player, CrossSpellType.ARS_NOUVEAU, player.level().getGameTime(), attemptId);
            CrossCastContext.Entry ctxEntry = CrossCastContext.peek(player);
            if (ctxEntry != null) {
                ctxEntry.spellId = entry.spellId().toString();
            }
            castContext = SpellContext.fromEntity(spell, player, stack);
            // The entry's chosen school, validated now against the installed schools and the
            // server setting; null means Automatic. Both the right-click route and the
            // native-wheel proxy reach Ars only through this method, so this is the one place it
            // is applied. Written before the resolver exists, so the cost events, SpellCastEvent
            // and every hit see it, and Ars copies it into each child context, projectile and
            // delayed event the cast spawns.
            SpellSchoolChoice.stamp(castContext, SpellSchoolChoice.effective(entry.school().orElse("")));
            SpellResolver resolver = new SpellResolver(castContext);
            ServerPlayer serverPlayer = (ServerPlayer) player;
            ValidatedCastTarget target = CastTargetResolver.resolve(serverPlayer, spell, hint);
            CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
                CrossCastTrace.Stage.TARGET_RESOLVED, "spell", entry.spellId(), "target", target.describe(),
                "form", spell.getCastMethod() == null ? "none" : spell.getCastMethod().getRegistryName());
            if (target.isRefused() || (target.kind() == ValidatedCastTarget.Kind.AIR
                    && ArsCastDispatcher.requiresTarget(resolver.castType))) {
                // Refused before the resolver runs: no cast event, no reservation, no cooldown.
                ArsCastDispatcher.Result refusal = ArsCastDispatcher.dispatch(serverPlayer, stack, hand, resolver, target, attemptId);
                serverPlayer.displayClientMessage(Component.translatable(refusal.detail()).withStyle(ChatFormatting.RED), true);
                CrossCastContext.clear(player);
                return false;
            }
            CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
                CrossCastTrace.Stage.RESOURCE_CHECK, "spell", entry.spellId());
            CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
                CrossCastTrace.Stage.UPSTREAM_CAST_ENTER, "spell", entry.spellId());
            // canCast runs inside each resolver entry point, exactly as for an Ars spellbook.
            ArsCastDispatcher.Result result = ArsCastDispatcher.dispatch(serverPlayer, stack, hand, resolver, target, attemptId);
            CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
                CrossCastTrace.Stage.UPSTREAM_CAST_EXIT, "spell", entry.spellId(), "accepted", result.accepted(),
                "entry", result.entry());
            if (!result.accepted()) CrossCastContext.clear(player);
            return result.accepted();
        } catch (Throwable t) {
            LOGGER.warn("Ars cross-cast failed for {}: {}", entry.spellId(), t.toString());
            CrossCastContext.clear(player);
            return false;
        } finally {
            if (castContext != null) com.otectus.arsnspells.casting.ArsCastPayments.finish(castContext);
            CrossCastContext.clear(player);
        }
    }

    /**
     * Cast the Iron's entry. Looks up the {@link AbstractSpell} from
     * {@link SpellRegistry#REGISTRY}, then dispatches
     * {@link AbstractSpell#attemptInitiateCast} with the embedded
     * {@link CastSource} (uses trusted native SPELLBOOK semantics for a reusable carrier).
     */
    private static boolean castIronsSpell(Player player, ItemStack stack, CrossModSpell entry,
                                          java.util.UUID attemptId) {
        if (!IronsCompat.isLoaded()) {
            return false;
        }
        AbstractSpell spell;
        try {
            // ANS-014: exact; never Iron's none sentinel standing in for the requested spell.
            spell = com.otectus.arsnspells.spell.irons.IronsSpellLookup.lookupExact(entry.spellId());
        } catch (Throwable t) {
            LOGGER.warn("Iron's spell registry lookup failed for {}: {}", entry.spellId(), t.toString());
            return false;
        }
        if (spell == null) {
            return false;
        }
        CrossCastTrace.log(attemptId, player, CrossCastTrace.Side.S,
            CrossCastTrace.Stage.DESCRIPTOR_VALIDATED,
            "leg", "IRONS", "spellId", entry.spellId(), "level", entry.level());
        if (player.level().isClientSide()) {
            return true;
        }
        if (entry.level() < 1 || entry.level() > spell.getMaxLevel()) return false;
        int level = spell.getLevelFor(entry.level(), player);
        // A generic ANS carrier is reusable; saved COMMAND/MOB/SCROLL cannot bypass native restrictions.
        CastSource source = CastSource.SPELLBOOK;

        try {
            CrossCastContext.begin(player, CrossSpellType.IRONS_SPELLBOOKS, player.level().getGameTime(),
                0, 0, entry.spellId().toString(), attemptId);
            CrossCastContext.Entry ctxEntry = CrossCastContext.peek(player);
            if (ctxEntry != null) {
                ctxEntry.spellId = entry.spellId().toString();
            }
            // attemptInitiateCast(ItemStack, int spellLevel, Level, Player, CastSource, boolean triggerCooldown,
            // String castingEquipmentSlot): the boolean starts the native cooldown on completion; it
            // is not a mana switch (Iron's charges by CastSource).
            boolean ok = spell.attemptInitiateCast(stack, level, player.level(), player, source, true, "");
            if (!ok || (player instanceof ServerPlayer sp && com.otectus.arsnspells.casting.IronsCastLifecycle.aborted(sp))) {
                CrossCastContext.clear(player);
                return false;
            }
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Iron's cross-cast failed for {}: {}", entry.spellId(), t.toString());
            CrossCastContext.clear(player);
            return false;
        } finally {
            // Long casts retain the immutable payment plan on native MagicData, not player ambient state.
            CrossCastContext.clear(player);
        }
    }

    private static Optional<CastSource> parseCastSource(Optional<String> s) {
        if (s == null || s.isEmpty()) return Optional.empty();
        try {
            return Optional.of(CastSource.valueOf(s.get()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Client-only indirection: the common class never names a client type outside this holder. */
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    private static final class ClientHook {
        private ClientHook() {}

        static CastTargetHint capture(Player player) {
            return com.otectus.arsnspells.client.ClientCastTargets.capture(player);
        }
    }

    /** Codec-decode a cross-cast Ars payload back into a {@link Spell}; null on failure. */
    public static Spell decodeArsSpell(CompoundTag tag) {
        try {
            var result = Spell.CODEC.codec().parse(NbtOps.INSTANCE, tag);
            return result.result().orElse(null);
        } catch (Throwable t) {
            LOGGER.warn("Failed to decode Ars cross-spell from tag: {}", t.toString());
            return null;
        }
    }
}
