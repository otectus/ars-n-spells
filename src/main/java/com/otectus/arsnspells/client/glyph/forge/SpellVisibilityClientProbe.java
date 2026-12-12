package com.otectus.arsnspells.client.glyph.forge;

import com.hollingsworth.arsnouveau.api.item.IRadialProvider;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellCaster;
import com.hollingsworth.arsnouveau.client.gui.book.GuiSpellBook;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.otectus.arsnspells.client.glyph.ArsGlyphEditorHost;
import com.otectus.arsnspells.config.AnsClientConfig;
import com.otectus.arsnspells.config.DisplayMode;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistrar;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Opt-in ({@code -Dans.spellVisibilityProbe=true}) disposable-save client driver for the
 * spell-visibility investigation: every personal display mode against an Iron's spellbook worn in
 * the Curios spellbook slot, held in the other hand, kept in the inventory, and absent. It records
 * what the Ars editors, the Ars radial menu and Iron's own spell selection expose, and captures a
 * screenshot of each surface under {@code spell-visibility-review/}.
 */
@Mod.EventBusSubscriber(modid = "ars_n_spells", value = Dist.CLIENT)
public final class SpellVisibilityClientProbe {
    private static final Logger LOGGER = LoggerFactory.getLogger(SpellVisibilityClientProbe.class);
    private static final String SAVE = ForgeGlyphBrowserClientSmoke.SAVE;
    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static boolean started;
    private static int age, captures, failures;
    private static long spellBarMark;
    private static CompletableFuture<Void> serverWork = CompletableFuture.completedFuture(null);

    private record Step(String name, BooleanSupplier action) {}

    private enum Placement { CURIOS, OFFHAND, INVENTORY, ABSENT, CURIOS_AND_OFFHAND }

    private SpellVisibilityClientProbe() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("ans.spellVisibilityProbe")) return;
        Minecraft mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (++age > 12000) throw new IllegalStateException("Spell visibility probe timed out; next=" + (STEPS.isEmpty() ? "none" : STEPS.peek().name()));
        if (mc.getOverlay() != null) return;
        if (!started) {
            if (!(mc.screen instanceof TitleScreen) && (mc.screen == null
                    || !mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) return;
            started = true;
            mc.options.guiScale().set(3);
            mc.getWindow().setWindowed(1280, 960);
            mc.resizeDisplay();
            plan(mc);
            loadWorld(mc);
            return;
        }
        while (!STEPS.isEmpty()) {
            Step step = STEPS.peek();
            boolean done;
            try {
                done = step.action().getAsBoolean();
            } catch (RuntimeException failure) {
                throw new IllegalStateException("Spell visibility probe failed at " + step.name(), failure);
            }
            if (!done) return;
            STEPS.poll();
            LOGGER.info("ANS_VISIBILITY_STEP done={}", step.name());
            return; // one step per tick keeps the client responsive
        }
    }

    private static void plan(Minecraft mc) {
        then("join", () -> mc.player != null && mc.getSingleplayerServer() != null
            && server(mc) != null && CapabilityRegistry.getPlayerDataCap(server(mc)).isPresent());
        serverStep(mc, "seed", SpellVisibilityClientProbe::seed);
        then("seed-synced", () -> mc.player.getMainHandItem().getItem() == ItemsRegistry.ARCHMAGE_SPELLBOOK.get()
            && CapabilityRegistry.getPlayerDataCap(mc.player).map(cap -> cap.getKnownGlyphs().stream()
                .anyMatch(ImportedIronEffect.class::isInstance)).orElse(false));
        for (Placement placement : Placement.values()) {
            serverStep(mc, "place-" + placement, player -> place(player, placement));
            waitTicks(20);
            for (DisplayMode mode : DisplayMode.values()) {
                then("mode-" + placement + "-" + mode, () -> { AnsClientConfig.setMode(mode); mc.setScreen(null); return true; });
                waitTicks(2);
                then("open-" + placement + "-" + mode, () -> {
                    spellBarMark = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames();
                    mc.setScreen(new GuiSpellBook(InteractionHand.MAIN_HAND));
                    return true;
                });
                waitTicks(12);
                then("record-" + placement + "-" + mode, () -> { record(mc, placement + "-" + mode); return true; });
            }
            then("close-" + placement, () -> { AnsClientConfig.setMode(DisplayMode.HIDDEN); mc.setScreen(null); return true; });
            waitTicks(10);
            then("hud-" + placement, () -> {
                hud(mc, placement.name());
                long before = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames();
                spellBarMark = before;
                screenshot(mc, "hud-" + placement);
                return true;
            });
            waitTicks(4);
            then("hud-bar-" + placement, () -> {
                // In the world, with no Ars screen open, the bar is Iron's business: never hidden.
                long hidden = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames() - spellBarMark;
                boolean ok = hidden == 0;
                if (!ok) failures++;
                LOGGER.info("ANS_VISIBILITY_SPELL_BAR label=world-{} ok={} hiddenFrames={}", placement, ok, hidden);
                return true;
            });
            then("radial-" + placement, () -> {
                ItemStack held = mc.player.getMainHandItem();
                if (held.getItem() instanceof IRadialProvider radial) radial.onRadialKeyPressed(held, mc.player);
                return true;
            });
            waitTicks(8);
            then("radial-shot-" + placement, () -> {
                LOGGER.info("ANS_VISIBILITY_RADIAL placement={} screen={}", placement,
                    mc.screen == null ? "none" : mc.screen.getClass().getName());
                screenshot(mc, "radial-" + placement);
                mc.setScreen(null);
                return true;
            });
            if (ModList.get().isLoaded("irons_spellbooks")) {
                then("wheel-" + placement, () -> { Irons.openWheel(); return true; });
                waitTicks(8);
                then("wheel-shot-" + placement, () -> { screenshot(mc, "wheel-" + placement); Irons.closeWheel(); return true; });
            }
        }
        // Live changes while the editor stays open: mode switches and equipment changes.
        serverStep(mc, "live-place-curios", player -> place(player, Placement.CURIOS));
        waitTicks(10);
        then("live-open", () -> { AnsClientConfig.setMode(DisplayMode.HIDDEN); mc.setScreen(new GuiSpellBook(InteractionHand.MAIN_HAND)); return true; });
        waitTicks(12);
        then("live-hidden", () -> { record(mc, "LIVE-HIDDEN"); AnsClientConfig.setMode(DisplayMode.FLAT); return true; });
        waitTicks(12);
        then("live-flat", () -> { record(mc, "LIVE-FLAT"); AnsClientConfig.setMode(DisplayMode.HIDDEN); return true; });
        waitTicks(12);
        then("live-hidden-again", () -> { record(mc, "LIVE-HIDDEN-AGAIN"); return true; });
        serverStep(mc, "live-unequip", player -> place(player, Placement.ABSENT));
        waitTicks(12);
        then("live-unequipped", () -> { record(mc, "LIVE-UNEQUIPPED"); return true; });
        serverStep(mc, "live-reequip", player -> place(player, Placement.CURIOS));
        waitTicks(12);
        then("live-reequipped", () -> { record(mc, "LIVE-REEQUIPPED"); return true; });
        // Another mod's editor subclass keeps its own palette and has no library; Hidden still hides.
        then("replacement-editor", () -> {
            mc.setScreen(null);
            AnsClientConfig.setMode(DisplayMode.HIDDEN);
            long hidden = new ReplacementSpellBook().unlockedSpells.stream().filter(ImportedIronEffect.class::isInstance).count();
            AnsClientConfig.setMode(DisplayMode.GROUPED);
            long grouped = new ReplacementSpellBook().unlockedSpells.stream().filter(ImportedIronEffect.class::isInstance).count();
            boolean ok = hidden == 0 && grouped > 0;
            if (!ok) failures++;
            LOGGER.info("ANS_VISIBILITY_REPLACEMENT ok={} hiddenImports={} groupedImports={}", ok, hidden, grouped);
            return true;
        });
        // The personal spell-bar option turned off: Iron's bar is drawn under the editor again.
        then("bar-option-off", () -> {
            mc.setScreen(null);
            AnsClientConfig.setHideIronsSpellBarInArsBooks(false);
            spellBarMark = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames();
            mc.setScreen(new GuiSpellBook(InteractionHand.MAIN_HAND));
            return true;
        });
        waitTicks(12);
        then("bar-option-off-record", () -> { record(mc, "BAR-OPTION-OFF"); return true; });
        then("bar-option-on", () -> {
            AnsClientConfig.setHideIronsSpellBarInArsBooks(true);
            spellBarMark = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames();
            return true;
        });
        waitTicks(12);
        then("bar-option-on-record", () -> { record(mc, "BAR-OPTION-ON"); mc.setScreen(null); return true; });
        if (ModList.get().isLoaded("irons_spellbooks")) {
            // A worn book and a held book that both bind an Ars spell to the same proxy id: the
            // wheel lists the worn book's entry, so its label must be the worn book's.
            serverStep(mc, "label-seed", player -> Irons.seedLabels(player));
            waitTicks(20);
            then("label-check", () -> {
                String label = Irons.wheelLabel(mc);
                boolean ok = "Worn Book Spell".equals(label);
                if (!ok) failures++;
                // Before 3.4.6 the label came from the context-free lookup, which refuses two carriers.
                boolean legacyFallsBack = com.otectus.arsnspells.spell.irons.ProxyCarrierResolver.unambiguous(mc.player, 1) == null;
                LOGGER.info("ANS_VISIBILITY_LABEL ok={} label={} legacyLookupWouldShowGenericLabel={} iron={}", ok, label, legacyFallsBack, ironState(mc));
                Irons.openWheel();
                return true;
            });
            waitTicks(8);
            then("label-wheel-shot", () -> { screenshot(mc, "wheel-shared-proxy"); Irons.closeWheel(); return true; });
        }
        then("complete", () -> {
            AnsClientConfig.setMode(DisplayMode.GROUPED);
            LOGGER.info("ANS_VISIBILITY_COMPLETE irons={} curios={} captures={} failures={}",
                ModList.get().isLoaded("irons_spellbooks"), ModList.get().isLoaded("curios"), captures, failures);
            mc.stop();
            return true;
        });
    }

    private static void then(String name, BooleanSupplier action) { STEPS.add(new Step(name, action)); }

    private static void waitTicks(int ticks) {
        int[] left = {ticks};
        then("wait-" + ticks, () -> --left[0] <= 0);
    }

    private static void serverStep(Minecraft mc, String name, java.util.function.Consumer<ServerPlayer> work) {
        boolean[] scheduled = {false};
        then(name, () -> {
            if (!scheduled[0]) {
                scheduled[0] = true;
                ServerPlayer player = server(mc);
                serverWork = CompletableFuture.runAsync(() -> work.accept(player), mc.getSingleplayerServer());
                return false;
            }
            if (!serverWork.isDone()) return false;
            serverWork.join();
            return true;
        });
    }

    private static ServerPlayer server(Minecraft mc) {
        return mc.player == null || mc.getSingleplayerServer() == null ? null
            : mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }

    private static void seed(ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.setNoGravity(true);
        player.teleportTo(0.5, 200.0, 0.5);
        ImportedIronEffect firebolt = ImportedGlyphRegistrar.parts().stream()
            .filter(part -> part.definition().spell().toString().equals("irons_spellbooks:firebolt"))
            .min(java.util.Comparator.comparingInt(part -> part.definition().level())).orElse(null);
        var known = new ArrayList<AbstractSpellPart>();
        known.add(MethodSelf.INSTANCE);
        known.addAll(ImportedGlyphRegistrar.parts());
        CapabilityRegistry.getPlayerDataCap(player).orElseThrow(() -> new IllegalStateException("Missing Ars capability")).setKnownGlyphs(known);
        CapabilityRegistry.EventHandler.syncPlayerCap(player);
        ItemStack book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.get());
        SpellCaster caster = new SpellCaster(book);
        caster.setSpell(firebolt == null ? new Spell(MethodSelf.INSTANCE) : new Spell(MethodSelf.INSTANCE, firebolt), 0);
        caster.setSpellName("Saved Iron Glyph", 0);
        caster.writeItem(book);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, book);
        player.inventoryMenu.broadcastChanges();
    }

    private static void place(ServerPlayer player, Placement placement) {
        ItemStack ironBook = ModList.get().isLoaded("irons_spellbooks") ? Irons.book() : ItemStack.EMPTY;
        if (ModList.get().isLoaded("irons_spellbooks")) Irons.equip(player, ItemStack.EMPTY);
        player.getInventory().setItem(8, ItemStack.EMPTY);
        player.getInventory().offhand.set(0, ItemStack.EMPTY);
        switch (placement) {
            case CURIOS -> { if (!ironBook.isEmpty()) Irons.equip(player, ironBook); }
            case OFFHAND -> player.getInventory().offhand.set(0, ironBook);
            case INVENTORY -> player.getInventory().setItem(8, ironBook);
            case ABSENT -> {}
            case CURIOS_AND_OFFHAND -> {
                if (!ironBook.isEmpty()) Irons.equip(player, ironBook);
                player.getInventory().offhand.set(0, ModList.get().isLoaded("irons_spellbooks") ? Irons.book() : ItemStack.EMPTY);
            }
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static void record(Minecraft mc, String label) {
        if (!(mc.screen instanceof GuiSpellBook book)) throw new IllegalStateException("Expected the Ars editor at " + label + ", found " + mc.screen);
        long palette = book.unlockedSpells.stream().filter(ImportedIronEffect.class::isInstance).count();
        long displayed = book.displayedGlyphs.stream().filter(ImportedIronEffect.class::isInstance).count();
        long recipe = book.craftingCells.stream().filter(cell -> cell.getAbstractSpellPart() instanceof ImportedIronEffect).count();
        ArsGlyphEditorHost host = book instanceof ArsGlyphEditorHost h ? h : null;
        boolean bookmark = host != null && host.browserController().bookmark() != null;
        boolean owns = host != null && host.browserOwnsBook();
        DisplayMode mode = AnsClientConfig.mode();
        boolean expectedPalette = mode == DisplayMode.FLAT;
        boolean ok = (palette > 0) == expectedPalette && (displayed > 0) == expectedPalette
            && bookmark == (mode != DisplayMode.HIDDEN) && owns;
        long barHidden = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames() - spellBarMark;
        spellBarMark = com.otectus.arsnspells.client.IronsSpellBarVisibility.hiddenFrames();
        boolean barExpected = AnsClientConfig.hideIronsSpellBarInArsBooks() && ModList.get().isLoaded("irons_spellbooks");
        ok &= barExpected == (barHidden > 0);
        if (!ok) failures++;
        LOGGER.info("ANS_VISIBILITY_ROW spellBarHiddenFrames={} spellBarHideExpected={} ", barHidden, barExpected);
        LOGGER.info("ANS_VISIBILITY_ROW label={} mode={} ok={} paletteImports={} displayedImports={} recipeImports={} bookmark={} owns={} iron={}",
            label, mode.id(), ok, palette, displayed, recipe, bookmark, owns, ironState(mc));
        screenshot(mc, "editor-" + label);
    }

    private static void hud(Minecraft mc, String label) {
        LOGGER.info("ANS_VISIBILITY_HUD label={} held={} offhand={} iron={}", label,
            ForgeRegistries.ITEMS.getKey(mc.player.getMainHandItem().getItem()),
            ForgeRegistries.ITEMS.getKey(mc.player.getOffhandItem().getItem()), ironState(mc));
    }

    private static String ironState(Minecraft mc) {
        return ModList.get().isLoaded("irons_spellbooks") ? Irons.describe(mc) : "absent";
    }

    private static void loadWorld(Minecraft mc) {
        if (!Files.isRegularFile(mc.gameDirectory.toPath().resolve("saves").resolve(SAVE).resolve("level.dat")))
            throw new IllegalStateException("Missing disposable QA save " + SAVE);
        WorldOpenFlows flows = mc.createWorldOpenFlows();
        try {
            var load = ObfuscationReflectionHelper.findMethod(WorldOpenFlows.class, "m_233145_",
                Screen.class, String.class, boolean.class, boolean.class);
            load.invoke(flows, new TitleScreen(), SAVE, false, false);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IllegalStateException("Could not open the disposable QA save", failure);
        }
    }

    private static void screenshot(Minecraft mc, String name) {
        try {
            var directory = mc.gameDirectory.toPath().resolve("spell-visibility-review");
            Files.createDirectories(directory);
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(directory.resolve(name + ".png"));
            }
            captures++;
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Could not capture " + name, failure);
        }
    }

    /** Stands in for another mod's replacement editor: a GuiSpellBook subclass ANS does not host. */
    private static final class ReplacementSpellBook extends GuiSpellBook {
        ReplacementSpellBook() { super(InteractionHand.MAIN_HAND); }
    }

    /** Iron's-only calls, loaded only when Iron's is present. */
    private static final class Irons {
        static ItemStack book() {
            var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("irons_spellbooks", "netherite_spell_book"));
            ItemStack book = new ItemStack(item);
            var mutable = io.redspace.ironsspellbooks.api.spells.ISpellContainer.getOrCreate(book).mutableCopy();
            int index = 0;
            for (String id : List.of("firebolt", "heal", "fireball")) {
                var spell = io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell(new ResourceLocation("irons_spellbooks", id));
                if (spell == null || spell == io.redspace.ironsspellbooks.api.registry.SpellRegistry.none()) continue;
                if (index >= mutable.getMaxSpellCount()) mutable.setMaxSpellCount(index + 1);
                mutable.addSpellAtIndex(spell, spell.getMinLevel(), index++, false);
            }
            io.redspace.ironsspellbooks.api.spells.ISpellContainer.set(book, mutable.toImmutable());
            return book;
        }
        static void equip(ServerPlayer player, ItemStack book) {
            io.redspace.ironsspellbooks.api.util.Utils.setPlayerSpellbookStack(player, book);
        }
        static String describe(Minecraft mc) {
            io.redspace.ironsspellbooks.player.ClientMagicData.updateSpellSelectionManager();
            var ssm = io.redspace.ironsspellbooks.player.ClientMagicData.getSpellSelectionManager();
            List<String> spells = new ArrayList<>();
            for (var option : ssm.getAllSpells()) spells.add(option.slot + ":" + option.spellData.getSpell().getSpellId());
            ItemStack equipped = io.redspace.ironsspellbooks.api.util.Utils.getPlayerSpellbookStack(mc.player);
            return "equipped=" + (equipped == null || equipped.isEmpty() ? "none" : ForgeRegistries.ITEMS.getKey(equipped.getItem()))
                + " ssm=" + spells;
        }
        static void openWheel() {
            io.redspace.ironsspellbooks.player.ClientMagicData.updateSpellSelectionManager();
            io.redspace.ironsspellbooks.gui.overlays.SpellWheelOverlay.instance.open();
        }
        static void closeWheel() { io.redspace.ironsspellbooks.gui.overlays.SpellWheelOverlay.instance.close(); }
        static void seedLabels(ServerPlayer player) {
            ItemStack worn = book();
            ItemStack held = book();
            bind(worn, "Worn Book Spell");
            bind(held, "Held Book Spell");
            equip(player, worn);
            player.getInventory().offhand.set(0, held);
            player.inventoryMenu.broadcastChanges();
        }
        private static void bind(ItemStack book, String name) {
            Spell spell = new Spell(MethodSelf.INSTANCE, com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE);
            if (!com.otectus.arsnspells.spell.IronsBookBindingUtil.appendArsSpellToBook(book, spell.serialize(), name, "water", "spell/heal", -1).wasAdded())
                throw new IllegalStateException("Could not bind " + name);
        }
        /** The label Iron's wheel shows for the worn book's first bound Ars spell. */
        static String wheelLabel(Minecraft mc) {
            io.redspace.ironsspellbooks.player.ClientMagicData.updateSpellSelectionManager();
            for (var option : io.redspace.ironsspellbooks.player.ClientMagicData.getSpellSelectionManager().getAllSpells()) {
                if (option.spellData.getSpell() instanceof com.otectus.arsnspells.spell.irons.ArsCrossProxySpell)
                    return option.spellData.getSpell().getDisplayName(mc.player).getString();
            }
            return "<no proxy on the wheel>";
        }
    }
}
