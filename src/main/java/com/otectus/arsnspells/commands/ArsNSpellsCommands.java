package com.otectus.arsnspells.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.otectus.arsnspells.spell.CrossCastNbt;
import com.otectus.arsnspells.spell.SpellSchoolChoice;
import com.otectus.arsnspells.spell.SpellSchoolNames;
import com.otectus.arsnspells.util.SpellAnalysis;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.combat.CombatDebugState;
import com.otectus.arsnspells.combat.IronsAttributeReport;
import com.otectus.arsnspells.compat.SanctifiedLegacyCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.config.ManaUnificationMode;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Admin commands for Ars 'n' Spells.
 */
public class ArsNSpellsCommands {
    private static final Logger LOGGER = LoggerFactory.getLogger(ArsNSpellsCommands.class);

    /** Lowercase config names of every mana mode — drives {@code /ans mode set} tab-completion and validation. */
    private static final String[] MODE_NAMES = buildModeNames();

    private static String[] buildModeNames() {
        ManaUnificationMode[] modes = ManaUnificationMode.values();
        String[] names = new String[modes.length];
        for (int i = 0; i < modes.length; i++) {
            names[i] = modes[i].getConfigName();
        }
        return names;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(
            Commands.literal("ans")
                .then(Commands.literal("mana")
                    .then(Commands.literal("setdefault")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(1.0, 100000.0))
                            .executes(ArsNSpellsCommands::setDefaultMana)
                        )
                    )
                    .then(Commands.literal("getdefault")
                        .executes(ArsNSpellsCommands::getDefaultMana)
                    )
                )
                .then(Commands.literal("debug")
                    .requires(source -> source.hasPermission(2))
                    .executes(ArsNSpellsCommands::toggleDebug)
                    .then(Commands.literal("combat")
                        .executes(ArsNSpellsCommands::debugCombat)
                    )
                )
                .then(Commands.literal("info")
                    .requires(source -> source.hasPermission(2))
                    .then(Commands.argument("target", EntityArgument.player())
                        .executes(ArsNSpellsCommands::showPlayerInfo)
                    )
                )
                .then(Commands.literal("mode")
                    .executes(ArsNSpellsCommands::showMode)
                    .then(Commands.literal("set")
                        // 3.4.1 review CONFIG-01: an operator, the console, or the owner of a
                        // single-player world with cheats off; never a LAN guest or a non-op.
                        .requires(com.otectus.arsnspells.config.ConfigAuthority::mayChange)
                        .then(Commands.argument("mode", StringArgumentType.word())
                            .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MODE_NAMES, builder))
                            .executes(ArsNSpellsCommands::setMode)
                        )
                    )
                )
                .then(Commands.literal("aura")
                    .executes(ArsNSpellsCommands::showOwnAura)
                )
                .then(Commands.literal("export_to_irons_scroll")
                    .requires(source -> source.hasPermission(2))
                    .executes(ctx -> exportToIronsScroll(ctx, ""))
                    .then(Commands.argument("school", ResourceLocationArgument.id())
                        .suggests(SCHOOL_SUGGESTIONS)
                        .executes(ctx -> exportToIronsScroll(ctx, ResourceLocationArgument.getId(ctx, "school").toString())))
                )
                .then(Commands.literal("school")
                    .then(Commands.literal("list")
                        .executes(ArsNSpellsCommands::listSchools))
                    .then(Commands.literal("show")
                        .executes(ArsNSpellsCommands::showHeldSchools))
                    .then(Commands.literal("set")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("auto")
                            .executes(ctx -> setHeldSchool(ctx, "", 0))
                            .then(Commands.argument("entry", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> setHeldSchool(ctx, "", IntegerArgumentType.getInteger(ctx, "entry")))))
                        .then(Commands.argument("school", ResourceLocationArgument.id())
                            .suggests(SCHOOL_SUGGESTIONS)
                            .executes(ctx -> setHeldSchool(ctx, ResourceLocationArgument.getId(ctx, "school").toString(), 0))
                            .then(Commands.argument("entry", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> setHeldSchool(ctx, ResourceLocationArgument.getId(ctx, "school").toString(),
                                    IntegerArgumentType.getInteger(ctx, "entry"))))))
                )
                .then(Commands.literal("bind_scroll_to_irons_book")
                    .requires(source -> source.hasPermission(2))
                    .executes(ArsNSpellsCommands::bindScrollToIronsBook)
                )
                // 3.4.0: imported Iron's glyph diagnostics.
                .then(GlyphDiagnosticsCommands.build())
        );

        LOGGER.debug("Ars 'n' Spells commands registered");
    }

    private static int setDefaultMana(CommandContext<CommandSourceStack> context) {
        double value = DoubleArgumentType.getDouble(context, "value");
        // Forge writes the file in set(); a second save would only race its file watcher (AnsConfig.SAVE_LOCK).
        synchronized (AnsConfig.SAVE_LOCK) {
            AnsConfig.DEFAULT_MAX_MANA.set(value);
        }

        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.mana.setdefault.success", String.format("%.1f", value)),
            true
        );

        LOGGER.info("Default max mana set to {} by {}", value,
            context.getSource().getTextName());
        return 1;
    }

    private static int getDefaultMana(CommandContext<CommandSourceStack> context) {
        double current = AnsConfig.DEFAULT_MAX_MANA.get();
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.mana.getdefault", String.format("%.1f", current)),
            false
        );
        return 1;
    }

    private static int toggleDebug(CommandContext<CommandSourceStack> context) {
        boolean current = AnsConfig.DEBUG_MODE.get();
        synchronized (AnsConfig.SAVE_LOCK) {
            AnsConfig.DEBUG_MODE.set(!current);
        }

        context.getSource().sendSuccess(
            () -> Component.translatable(current ? "commands.ans.debug.disabled" : "commands.ans.debug.enabled")
                .withStyle(current ? ChatFormatting.RED : ChatFormatting.GREEN),
            true
        );
        return 1;
    }

    /**
     * Print everything that decides a cross-mod damage number for the executing player: the
     * config that governs the two bridges, both mods' spell-power attributes, and the last hit
     * each bridge actually touched.
     *
     * <p>This is the answer to "armour does nothing" and its whole family of look-alikes. The
     * fault can be the attribute (zero on the player), the school (the glyph resolved to one
     * the caster has no power in), the config (a toggle off, or a policy that discards the
     * school that mattered) or the formula (the cap swallowed the product), and all four look
     * identical from inside the game. Every one of them is a line below.
     *
     * <p>Chat feedback, never the log: an op running this wants the numbers in front of them,
     * and the damage path itself is forbidden from logging per event.
     *
     * <p>No Iron's type is named here. The Iron's attribute block goes through
     * {@link IronsAttributeReport}, called only inside the presence gate, because this class
     * loads on Iron's-less servers too.
     */
    private static int debugCombat(CommandContext<CommandSourceStack> context) {
        ServerPlayer player;
        try {
            player = context.getSource().getPlayerOrException();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            context.getSource().sendFailure(Component.translatable("commands.ans.export.not_player"));
            return 0;
        }
        CommandSourceStack source = context.getSource();

        source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.header")
            .withStyle(ChatFormatting.GOLD), false);

        // Said first and said plainly: with debug off nothing is recorded, so the two snapshot
        // sections below read "none recorded" even while the bridges are working perfectly.
        // Without this line that empty report looks exactly like the bug being hunted.
        if (!AnsConfig.debugEnabled()) {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.debug_off")
                .withStyle(ChatFormatting.RED), false);
        }

        final String manaMode = AnsConfig.getManaMode().getConfigName();
        final String policy = AnsConfig.getMultiSchoolPowerPolicy().name();
        final String cap = String.format("%.2f", AnsConfig.SPELL_POWER_CAP.get());
        source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.config",
            manaMode, policy, cap).withStyle(ChatFormatting.GRAY), false);

        final boolean crossStats = AnsConfig.flag(AnsConfig.ENABLE_CROSS_MOD_COMBAT_STATS, true);
        final boolean ironsForArs = AnsConfig.flag(AnsConfig.ENABLE_IRONS_POWER_FOR_ARS_DAMAGE, true);
        final boolean arsForIrons = AnsConfig.flag(AnsConfig.ENABLE_ARS_DAMAGE_FOR_IRONS_DAMAGE, true);
        source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.toggles",
            crossStats, ironsForArs, arsForIrons).withStyle(ChatFormatting.GRAY), false);

        final String damageBonus =
            String.format("%.2f", arsAttribute(player, PerkAttributes.SPELL_DAMAGE_BONUS.get()));
        final String maxMana = String.format("%.2f", arsAttribute(player, PerkAttributes.MAX_MANA.get()));
        final String manaRegen =
            String.format("%.2f", arsAttribute(player, PerkAttributes.MANA_REGEN_BONUS.get()));
        source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_attributes",
            damageBonus, maxMana, manaRegen).withStyle(ChatFormatting.AQUA), false);

        // Gated exactly like the Iron's school roster in /ans info: the helper imports Iron's,
        // so it must not classload on a server without it.
        if (com.otectus.arsnspells.compat.IronsCompat.isLoaded()) {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.irons_attributes")
                .withStyle(ChatFormatting.AQUA), false);
            for (java.util.Map.Entry<String, Double> entry : IronsAttributeReport.read(player).entrySet()) {
                final String name = entry.getKey();
                final double raw = entry.getValue();
                // NaN is IronsAttributeReport's "could not read" sentinel; rendering it as a
                // number would misreport an unreadable attribute as a real zero.
                final String value = Double.isNaN(raw)
                    ? Component.translatable("commands.ans.debug.combat.attribute_unavailable").getString()
                    : String.format("%.2f", raw);
                source.sendSuccess(() -> Component.translatable(
                    "commands.ans.debug.combat.attribute_line", name, value), false);
            }
        } else {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.irons_absent")
                .withStyle(ChatFormatting.GRAY), false);
        }

        CombatDebugState.ArsSnapshot ars = CombatDebugState.lastArs(player.getUUID());
        if (ars == null) {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_none")
                .withStyle(ChatFormatting.GRAY), false);
        } else {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_header")
                .withStyle(ChatFormatting.YELLOW), false);
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_spell",
                ars.spellId(), ars.spellName(), ars.crossCast()), false);
            // The whole school set, not only the winner: "matched" being the wrong school is the
            // symptom, and the set is what says whether the resolution or the policy chose it.
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_schools",
                String.join(", ", ars.schools()),
                ars.breakdown().matchedSchool() == null ? "-" : ars.breakdown().matchedSchool()), false);
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_factors",
                String.format("%.2f", ars.breakdown().globalPower()),
                String.format("%.2f", ars.breakdown().schoolPower()),
                String.format("%.2f", ars.breakdown().affinity()),
                String.format("%.2f", ars.breakdown().resonance())), false);
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.ars_result",
                String.format("%.2f", ars.rawDamage()),
                String.format("%.2f", ars.finalDamage()),
                String.format("%.3f", ars.breakdown().multiplier()),
                String.format("%.3f", ars.breakdown().uncapped())), false);
        }

        CombatDebugState.IronsSnapshot irons = CombatDebugState.lastIrons(player.getUUID());
        if (irons == null) {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.irons_none")
                .withStyle(ChatFormatting.GRAY), false);
        } else {
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.irons_header")
                .withStyle(ChatFormatting.YELLOW), false);
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.irons_spell",
                irons.spellId() == null ? "-" : irons.spellId(),
                irons.school() == null ? "-" : irons.school()), false);
            source.sendSuccess(() -> Component.translatable("commands.ans.debug.combat.irons_result",
                String.format("%.2f", irons.nativeAmount()),
                String.format("%.2f", irons.finalAmount()),
                String.format("%.2f", irons.arsBonus())), false);
        }

        return 1;
    }

    /** Ars perk attribute read that reports 0 rather than throwing in front of a diagnostic. */
    private static double arsAttribute(ServerPlayer player,
                                       net.minecraft.world.entity.ai.attributes.Attribute attribute) {
        try {
            return player.getAttributeValue(attribute);
        } catch (Throwable t) {
            return 0.0;
        }
    }

    private static int showPlayerInfo(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(context, "target");

        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.info.header", target.getName().getString())
                .withStyle(ChatFormatting.GOLD),
            false
        );

        // Mana info
        float mana = BridgeManager.getBridge() != null ? BridgeManager.getBridge().getMana(target) : 0;
        float maxMana = BridgeManager.getBridge() != null ? BridgeManager.getBridge().getMaxMana(target) : 0;
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.info.mana",
                String.format("%.1f", mana), String.format("%.1f", maxMana)),
            false
        );

        // Aura info — Covenant of the Seven owns aura state; we read it via reflection
        // bridge. Max-aura is not always exposed by Covenant's API, so display "?" if
        // the bridge could not resolve it.
        int aura = SanctifiedLegacyCompat.getCovenantAura(target);
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.info.aura", aura, "?"),
            false
        );

        // Resonance
        double resonance = ResonanceManager.getResonance(target);
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.info.resonance", String.format("%.3f", resonance)),
            false
        );

        // Ring status
        boolean cursed = SanctifiedLegacyCompat.isAvailable() && SanctifiedLegacyCompat.isWearingCursedRing(target);
        boolean virtue = SanctifiedLegacyCompat.isAvailable() && SanctifiedLegacyCompat.isWearingVirtueRing(target);
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.info.cursed_ring", cursed ? "Active" : "Inactive")
                .withStyle(cursed ? ChatFormatting.RED : ChatFormatting.GRAY),
            false
        );
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.info.virtue_ring", virtue ? "Active" : "Inactive")
                .withStyle(virtue ? ChatFormatting.AQUA : ChatFormatting.GRAY),
            false
        );

        // Affinity tracks - only the player's non-zero tracks, sorted by school id so addon
        // schools show under their full registry id. Same lines as the NeoForge build.
        var tracks = target.getCapability(com.otectus.arsnspells.data.AffinityData.AFFINITY_DATA)
            .map(com.otectus.arsnspells.data.AffinityData::getAllLevels).orElse(java.util.Map.of())
            .entrySet().stream()
            .filter(e -> e.getValue() != null && e.getValue() > 0)
            .sorted(java.util.Map.Entry.comparingByKey())
            .toList();
        if (tracks.isEmpty()) {
            context.getSource().sendSuccess(
                () -> Component.translatable("commands.ans.info.affinity.none"), false);
        } else {
            context.getSource().sendSuccess(
                () -> Component.translatable("commands.ans.info.affinity.header").withStyle(ChatFormatting.AQUA),
                false);
            for (var entry : tracks) {
                final String display = com.otectus.arsnspells.affinity.AffinityType.displayName(entry.getKey());
                final String key = entry.getKey();
                final int level = entry.getValue();
                context.getSource().sendSuccess(
                    () -> Component.translatable("commands.ans.info.affinity.line", display, key, level), false);
            }
        }

        // Registered Iron's school roster (diagnostic). Guarded so SchoolIndex,
        // which imports Iron's types, never classloads on an Iron's-absent server.
        if (com.otectus.arsnspells.compat.IronsCompat.isLoaded()) {
            final int schoolCount = com.otectus.arsnspells.compat.irons_spells.SchoolIndex.allSchools().size();
            context.getSource().sendSuccess(
                () -> Component.translatable("commands.ans.info.schools", schoolCount), false);
        }

        // Iron's diagnostics: raw mana value (what Iron's natively sees) and, with Covenant
        // installed, whether the ring-bypass redirect would inflate it. Useful for diagnosing
        // "spell silently doesn't cast" — if rawIronsMana < spellCost AND ringBypass is false,
        // Iron's would reject the cast at canBeCastedBy with cast_error_mana.
        //
        // Reflection because this command file is loaded on Iron's-less servers too —
        // a direct import would prevent the command class from loading at all.
        if (com.otectus.arsnspells.compat.IronsCompat.isLoaded()) {
            try {
                Class<?> magicDataClass = Class.forName("io.redspace.ironsspellbooks.api.magic.MagicData");
                Object md = magicDataClass
                    .getMethod("getPlayerMagicData", net.minecraft.world.entity.LivingEntity.class)
                    .invoke(null, target);
                final float rawMana = (Float) magicDataClass.getMethod("getMana").invoke(md);
                context.getSource().sendSuccess(
                    () -> Component.translatable("commands.ans.info.irons_raw_mana",
                        String.format("%.1f", rawMana)).withStyle(ChatFormatting.GRAY), false);
                if (SanctifiedLegacyCompat.isAvailable()) {
                    final boolean bypassActive = (cursed && AnsConfig.ENABLE_LP_SYSTEM.get()) || virtue;
                    context.getSource().sendSuccess(
                        () -> Component.translatable("commands.ans.info.ring_bypass", bypassActive)
                            .withStyle(ChatFormatting.GRAY), false);
                }
            } catch (Throwable t) {
                context.getSource().sendSuccess(
                    () -> Component.translatable("commands.ans.info.irons_unavailable",
                        t.getClass().getSimpleName()).withStyle(ChatFormatting.RED), false);
            }
        }

        return 1;
    }

    private static int showOwnAura(CommandContext<CommandSourceStack> context) {
        try {
            ServerPlayer self = context.getSource().getPlayerOrException();
            // Covenant of the Seven owns the aura state; we delegate via reflection.
            int aura = SanctifiedLegacyCompat.getCovenantAura(self);
            context.getSource().sendSuccess(
                () -> Component.translatable("commands.ans.info.aura", aura, "?")
                    .withStyle(ChatFormatting.AQUA),
                false
            );
            return 1;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            context.getSource().sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }
    }

    /**
     * Exports the Ars spell held in the player's main hand onto a real Iron's
     * scroll carrier and places it in their inventory. Admin/test counterpart to
     * the transcription ritual. Routes through ANS util classes so this file
     * stays free of Iron's imports (it loads on Iron's-less servers too).
     */
    private static int exportToIronsScroll(CommandContext<CommandSourceStack> context, String school) {
        ServerPlayer player;
        try {
            player = context.getSource().getPlayerOrException();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            context.getSource().sendFailure(Component.translatable("commands.ans.export.not_player"));
            return 0;
        }
        if (!com.otectus.arsnspells.compat.IronsCompat.isLoaded()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.irons_required"));
            return 0;
        }

        ItemStack source = com.otectus.arsnspells.compat.curios.CuriosAccess.mainHandOrEquippedArsSpellBook(player);
        java.util.Optional<com.hollingsworth.arsnouveau.api.spell.Spell> spell =
            com.otectus.arsnspells.spell.ArsSpellExportUtil.extractArsSpell(source);
        if (spell.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.export.no_ars_spell"));
            return 0;
        }
        java.util.List<String> blacklisted =
            com.otectus.arsnspells.util.ArsSpellIntegrity.blacklistedGlyphIds(spell.get());
        if (!blacklisted.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.export.blacklisted_glyphs",
                com.otectus.arsnspells.util.ArsSpellIntegrity.describeMissing(blacklisted)));
            return 0;
        }

        // Same rules as the Spell Loom: Automatic always, a chosen school only if installed and
        // allowed. Refused before anything is created.
        SpellSchoolChoice.Verdict verdict = SpellSchoolChoice.check(school);
        if (!verdict.usable()) {
            context.getSource().sendFailure(schoolRefusal(verdict, school));
            return 0;
        }
        ItemStack carrier = com.otectus.arsnspells.spell.ArsSpellExportUtil.createIronsScrollCarrier(
            spell.get(), null, null, null, SpellSchoolChoice.normalize(school));
        if (carrier.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.export.scroll_unavailable"));
            return 0;
        }

        player.getInventory().placeItemBackInInventory(carrier);
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.export.success").withStyle(ChatFormatting.GREEN),
            true);
        return 1;
    }

    /**
     * Binds the carrier scroll and Iron's spellbook the player is holding (one in
     * each hand, either order). The scroll's Ars spell is appended to the book's
     * cross-cast sidecar and one scroll is consumed.
     */
    private static int bindScrollToIronsBook(CommandContext<CommandSourceStack> context) {
        ServerPlayer player;
        try {
            player = context.getSource().getPlayerOrException();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            context.getSource().sendFailure(Component.translatable("commands.ans.export.not_player"));
            return 0;
        }
        if (!com.otectus.arsnspells.compat.IronsCompat.isLoaded()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.irons_required"));
            return 0;
        }

        // The ritual honours this at SpellbookBindingRitual.onEnd(); this command did not, so
        // allow_ars_spells_in_irons_spellbooks=false stopped survival players while leaving the
        // op path wide open -- the opposite of what the config comment promises. Checked before
        // the hand contents for the same reason the ritual checks it first: the feature being
        // switched off is not a "you are holding the wrong things" problem.
        if (!AnsConfig.ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS.get()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.bind.disabled"));
            return 0;
        }

        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        ItemStack scroll;
        ItemStack book;
        if (com.otectus.arsnspells.spell.IronsBookBindingUtil.isIronsScroll(main)
            && com.otectus.arsnspells.spell.IronsBookBindingUtil.isIronsSpellBook(off)) {
            scroll = main;
            book = off;
        } else if (com.otectus.arsnspells.spell.IronsBookBindingUtil.isIronsScroll(off)
            && com.otectus.arsnspells.spell.IronsBookBindingUtil.isIronsSpellBook(main)) {
            scroll = off;
            book = main;
        } else {
            context.getSource().sendFailure(Component.translatable("commands.ans.bind.need_scroll_and_book"));
            return 0;
        }

        if (book.getCount() != 1) {
            context.getSource().sendFailure(Component.translatable("commands.ans.bind.stacked_book"));
            return 0;
        }

        // Validation and mutation both live in the shared binder, so this command, the
        // Spellbook Binding ritual and Iron's Inscription Table cannot drift apart on what a
        // bind is allowed to do. The command keeps its own wording, its own permission check
        // and the consumption.
        int maxCap = AnsConfig.MAX_ARS_CROSS_SPELLS_PER_IRONS_SPELLBOOK.get();
        com.otectus.arsnspells.spell.IronsSpellbookBinder.BindResult result =
            com.otectus.arsnspells.spell.IronsSpellbookBinder.bind(player, scroll, book,
                com.otectus.arsnspells.spell.IronsSpellbookBinder.Caller.COMMAND);
        switch (result) {
            case ADDED:
                break;
            case DUPLICATE:
                context.getSource().sendFailure(Component.translatable("commands.ans.bind.duplicate"));
                return 0;
            case BOOK_FULL:
                context.getSource().sendFailure(Component.translatable("commands.ans.bind.book_full",
                    com.otectus.arsnspells.spell.IronsBookBindingUtil.effectiveProxyCeiling(maxCap)));
                return 0;
            case DISABLED:
                context.getSource().sendFailure(Component.translatable("commands.ans.bind.disabled"));
                return 0;
            case NO_BOOK:
                context.getSource().sendFailure(
                    Component.translatable("commands.ans.bind.need_scroll_and_book"));
                return 0;
            case STACKED_BOOK:
                context.getSource().sendFailure(
                    Component.translatable("commands.ans.bind.stacked_book"));
                return 0;
            case UNCASTABLE:
                // Refused before the scroll is consumed, rather than binding a wheel entry
                // that silently does nothing when selected.
                context.getSource().sendFailure(Component.translatable("commands.ans.bind.uncastable"));
                return 0;
            case NOT_A_CARRIER:
            case INVALID_CARRIER:
                context.getSource().sendFailure(
                    Component.translatable("commands.ans.bind.scroll_not_carrier"));
                return 0;
            case FAILED:
            default:
                context.getSource().sendFailure(Component.translatable("commands.ans.bind.failed"));
                return 0;
        }
        scroll.shrink(1);
        com.otectus.arsnspells.util.AdvancementUtil.grant(player, "bind_spell");
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.bind.success").withStyle(ChatFormatting.GREEN),
            true);
        return 1;
    }

    /** Every school id a player may choose, for tab completion. Computed per request. */
    private static final SuggestionProvider<CommandSourceStack> SCHOOL_SUGGESTIONS =
        (context, builder) -> SharedSuggestionProvider.suggest(SpellSchoolChoice.supportedSchools(), builder);

    private static Component schoolRefusal(SpellSchoolChoice.Verdict verdict, String school) {
        return verdict == SpellSchoolChoice.Verdict.DISABLED
            ? Component.translatable("commands.ans.school.disabled")
            : Component.translatable("commands.ans.school.unknown", school);
    }

    /** {@code /ans school list}: the schools a spell can be given here, and whether choices apply. */
    private static int listSchools(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!SpellSchoolChoice.overridesAllowed()) {
            source.sendSuccess(() -> Component.translatable("commands.ans.school.list.disabled")
                .withStyle(ChatFormatting.YELLOW), false);
        }
        java.util.List<String> schools = SpellSchoolChoice.supportedSchools();
        if (schools.isEmpty()) {
            source.sendFailure(Component.translatable("commands.ans.school.list.none"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.ans.school.list.header"), false);
        for (String key : schools) {
            source.sendSuccess(() -> Component.translatable("commands.ans.school.list.entry",
                SpellSchoolNames.name(key), key), false);
        }
        return schools.size();
    }

    /** The held item's inscribed Ars entries, as 1-based entry numbers. Empty when there are none. */
    private static java.util.List<Integer> arsEntries(ItemStack held) {
        java.util.List<Integer> entries = new java.util.ArrayList<>();
        CompoundTag tag = held.getTag();
        if (tag == null || !CrossCastNbt.hasCrossModSpells(tag)) {
            return entries;
        }
        ListTag list = tag.getList(CrossCastNbt.TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            if (list.getCompound(i).contains(CrossCastNbt.TAG_ARS_SPELL, Tag.TAG_COMPOUND)) {
                entries.add(i + 1);
            }
        }
        return entries;
    }

    private static SpellAnalysis.Result glyphsOf(CompoundTag entry) {
        try {
            return SpellAnalysis.analyze(Spell.fromTag(entry.getCompound(CrossCastNbt.TAG_ARS_SPELL)));
        } catch (RuntimeException unreadable) {
            return SpellAnalysis.analyze((Spell) null);
        }
    }

    /** {@code /ans school show}: what each inscribed Ars entry on the held item casts as. */
    private static int showHeldSchools(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        java.util.List<Integer> entries = arsEntries(held);
        if (entries.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("commands.ans.school.no_entries"));
            return 0;
        }
        ListTag list = held.getTag().getList(CrossCastNbt.TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        for (int number : entries) {
            CompoundTag entry = list.getCompound(number - 1);
            SpellAnalysis.Result glyphs = glyphsOf(entry);
            Component label = Component.literal(
                com.otectus.arsnspells.spell.ArsSpellExportUtil.buildDisplayLabel(safeSpell(entry)));
            context.getSource().sendSuccess(() -> Component.translatable("commands.ans.school.show.entry",
                number, label, SpellSchoolNames.describe(CrossCastNbt.storedSchool(entry), glyphs)), false);
        }
        return entries.size();
    }

    private static Spell safeSpell(CompoundTag entry) {
        try {
            return Spell.fromTag(entry.getCompound(CrossCastNbt.TAG_ARS_SPELL));
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * {@code /ans school set <school|auto> [entry]}: change the school of one inscribed Ars entry
     * on the held item in place. The spell, its name, background, icon and any wheel slot are
     * untouched. Every check runs first; a refusal changes nothing.
     */
    private static int setHeldSchool(CommandContext<CommandSourceStack> context, String school, int entryNumber)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        if (CrossCastNbt.schemaVersion(held.getTag()) > CrossCastNbt.SCHEMA_VERSION) {
            source.sendFailure(Component.translatable("arsnspells.crosscast.invalid.future_schema"));
            return 0;
        }
        java.util.List<Integer> entries = arsEntries(held);
        if (entries.isEmpty()) {
            source.sendFailure(Component.translatable("commands.ans.school.no_entries"));
            return 0;
        }
        int number = entryNumber;
        if (number == 0) {
            if (entries.size() != 1) {
                source.sendFailure(Component.translatable("commands.ans.school.choose_entry",
                    entries.size(), held.getTag().getList(CrossCastNbt.TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND).size()));
                return 0;
            }
            number = entries.get(0);
        } else if (!entries.contains(number)) {
            source.sendFailure(Component.translatable("commands.ans.school.bad_entry", number));
            return 0;
        }
        SpellSchoolChoice.Verdict verdict = SpellSchoolChoice.check(school);
        if (!verdict.usable()) {
            source.sendFailure(schoolRefusal(verdict, school));
            return 0;
        }
        CompoundTag entry = held.getTag().getList(CrossCastNbt.TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND)
            .getCompound(number - 1);
        String key = SpellSchoolChoice.normalize(school);
        if (key.equals(SpellSchoolChoice.normalize(CrossCastNbt.storedSchool(entry)))) {
            source.sendFailure(Component.translatable("commands.ans.school.unchanged", number));
            return 0;
        }
        CrossCastNbt.setStoredSchool(entry, key);
        int shown = number;
        source.sendSuccess(() -> Component.translatable("commands.ans.school.set", shown,
            SpellSchoolNames.describe(key, glyphsOf(entry))).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int showMode(CommandContext<CommandSourceStack> context) {
        String requested = AnsConfig.MANA_UNIFICATION_MODE.get();
        String effective = BridgeManager.getCurrentMode().getConfigName();
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.mode.current", requested, effective).withStyle(ChatFormatting.YELLOW), false);
        context.getSource().sendSuccess(() -> Component.translatable(
            com.otectus.arsnspells.config.ConfigAuthority.mayChange(context.getSource())
                ? "commands.ans.mode.can_change" : "commands.ans.mode.cannot_change").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    /**
     * 3.4.1 review CONFIG-01: the same apply as the settings screen ({@code AnsSettingsService}): the
     * mode is validated, written, routed, every online player reconciled, the file saved and every
     * client told, in one step on the server thread.
     */
    private static int setMode(CommandContext<CommandSourceStack> context) {
        String requested = StringArgumentType.getString(context, "mode");
        ManaUnificationMode parsed = null;
        for (ManaUnificationMode mode : ManaUnificationMode.values()) {
            if (mode.getConfigName().equalsIgnoreCase(requested)) {
                parsed = mode;
                break;
            }
        }
        if (parsed == null) {
            context.getSource().sendFailure(Component.translatable("commands.ans.mode.set.invalid", requested));
            return 0;
        }
        var actor = context.getSource().getEntity() instanceof net.minecraft.server.level.ServerPlayer player
            && !context.getSource().hasPermission(com.otectus.arsnspells.config.ConfigAuthority.OPERATOR_LEVEL) ? player : null;
        var outcome = com.otectus.arsnspells.config.AnsSettingsService.apply(actor,
            java.util.Map.of(com.otectus.arsnspells.config.AnsSettings.MODE, parsed.getConfigName()));
        if (!outcome.applied()) {
            context.getSource().sendFailure(Component.translatable(outcome.resultKey(), outcome.requestedMode(), outcome.effectiveMode(), outcome.detail()));
            return 0;
        }
        final String requestedName = outcome.requestedMode();
        final String effectiveName = outcome.effectiveMode();
        context.getSource().sendSuccess(
            () -> Component.translatable("commands.ans.mode.set.success", requestedName, effectiveName).withStyle(ChatFormatting.GREEN), true);
        if (outcome.resultKey().endsWith("not_saved"))
            context.getSource().sendFailure(Component.translatable(outcome.resultKey(), requestedName, effectiveName, outcome.detail()));
        LOGGER.info("Mana unification mode set to {} (effective {}) by {}", requestedName, effectiveName, context.getSource().getTextName());
        return 1;
    }
}
