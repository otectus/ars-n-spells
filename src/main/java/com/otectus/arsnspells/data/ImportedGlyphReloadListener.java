package com.otectus.arsnspells.data;

import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.GlyphMappingInputs;
import com.otectus.arsnspells.network.GlyphPublication;
import com.otectus.arsnspells.glyph.recipe.GlyphMappingSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Loads {@code data/<namespace>/ans_iron_glyphs/**.json} into a {@link GlyphMappingSnapshot}.
 * Each file is the top-most copy of its path (vanilla datapack replacement); its pack's position
 * in the active pack list is its rank, so a higher pack's file for a spell wins.
 *
 * <p>A candidate is validated as a whole. A valid one is published. An invalid one is rejected
 * and the last valid snapshot kept. An invalid first load disables all imported conversions until repaired.
 */
public class ImportedGlyphReloadListener extends SimplePreparableReloadListener<GlyphMappingInputs.Read> {
    private static final Logger LOGGER = LoggerFactory.getLogger(ImportedGlyphReloadListener.class);
    public static final String FOLDER = "ans_iron_glyphs";
    private static final int LOGGED_ERRORS = 100;

    private static volatile GlyphMappingSnapshot lastValid;
    private static GlyphMappingSnapshot pending;
    private static boolean pendingValid;
    private static volatile List<String> lastRejected = List.of();

    @Override
    protected GlyphMappingInputs.Read prepare(ResourceManager manager, ProfilerFiller profiler) {
        return GlyphMappingInputs.read(manager, FOLDER);
    }

    /** Dry run uses the same reader, parser, and wire-size check as a real reload. */
    public record Validation(int files, GlyphMappingSnapshot snapshot) {}

    public static Validation validate(ResourceManager manager) {
        var inputs = GlyphMappingInputs.read(manager, FOLDER);
        return new Validation(inputs.files().size(), candidate(inputs, -1));
    }

    private static GlyphMappingSnapshot candidate(GlyphMappingInputs.Read inputs, int generation) {
        List<GlyphMappingSnapshot.Source> sources = inputs.files().stream().map(file -> {
            ResourceLocation path = file.path();
            ResourceLocation id = new ResourceLocation(path.getNamespace(),
                path.getPath().substring(FOLDER.length() + 1, path.getPath().length() - ".json".length()));
            return new GlyphMappingSnapshot.Source(id, file.pack(), file.rank(), file.json());
        }).toList();
        GlyphMappingSnapshot snapshot = GlyphMappingSnapshot.build(sources, ImportedGlyphCatalog.get(), generation);
        snapshot = snapshot.withErrors(inputs.errors());
        return snapshot.errors().isEmpty() && !GlyphPublication.canEncodeMappings(snapshot)
            ? snapshot.withErrors(List.of("Mapping snapshot exceeds the client publication budget")) : snapshot;
    }

    @Override
    protected void apply(GlyphMappingInputs.Read inputs, ResourceManager manager, ProfilerFiller profiler) {
        GlyphMappingSnapshot candidate = candidate(inputs, GlyphMappingSnapshot.nextGeneration());
        candidate.winners().forEach(winner -> LOGGER.debug("Imported-glyph mapping: {}", winner));
        if (candidate.errors().isEmpty()) {
            pending = candidate;
            pendingValid = true;
            lastRejected = List.of();
            LOGGER.debug("Validated imported-glyph mapping generation {}: {} files, {} spell overrides, digest {}",
                candidate.generation(), inputs.files().size(), candidate.winners().size(), candidate.digest());
            return;
        }
        candidate.errors().stream().limit(LOGGED_ERRORS).forEach(error -> LOGGER.error("Imported-glyph mapping: {}", error));
        if (candidate.errors().size() > LOGGED_ERRORS)
            LOGGER.error("{} further imported-glyph mapping errors suppressed", candidate.errors().size() - LOGGED_ERRORS);
        lastRejected = candidate.errors();
        pending = null;
        GlyphMappingSnapshot kept = lastValid;
        if (kept != null) {
            LOGGER.error("Rejected imported-glyph behaviour generation {} ({} errors); keeping generation {} ({})",
                candidate.generation(), candidate.errors().size(), kept.generation(), kept.digest());
            return;
        }
        var fallback = GlyphMappingSnapshot.failClosed(ImportedGlyphCatalog.get(), candidate.generation());
        if (!GlyphPublication.canEncodeMappings(fallback))
            throw new IllegalStateException("The imported-glyph catalog exceeds the client publication budget");
        pending = fallback;
        pendingValid = false;
        LOGGER.error("First imported-glyph behaviour load had {} errors; imported glyphs are disabled until it is repaired",
            candidate.errors().size());
    }

    /** Commit the staged mapping on the same server-thread pass that accepted the live facts. */
    public static void commit() {
        if (pending == null) return;
        GlyphMappingSnapshot candidate = pending;
        pending = null;
        if (pendingValid) lastValid = candidate;
        GlyphMappingSnapshot.publish(candidate);
        LOGGER.info("Imported-glyph mapping generation {} in force ({})", candidate.generation(), candidate.digest());
    }

    public static void rejectPublication() {
        pending = null;
        lastRejected = List.of("Live facts exceed the client publication budget");
    }

    /** The errors of the most recent rejected or fail-closed load, for {@code /ans glyph mappings}. */
    public static List<String> lastRejected() {
        return lastRejected;
    }

    /** Server stop: the next world starts from the shipped defaults, not this world's packs. */
    public static void reset() {
        lastValid = null;
        pending = null;
        lastRejected = List.of();
        GlyphMappingSnapshot.publish(GlyphMappingSnapshot.defaults());
    }
}
