package com.otectus.arsnspells.glyph.behavior;

import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.GlyphMappingInputs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads {@code data/<namespace>/ans_iron_glyphs/**.json} on every data pack (re)load.
 *
 * <p>For each file path the highest-priority pack's copy is used, and which pack supplied it is
 * kept for diagnostics. Parsing and validation happen off the server thread in {@link #prepare};
 * the result is handed to {@link GlyphBehavior#acceptMappings} on the server thread, and the next
 * data pack sync publishes it.
 */
public final class GlyphMappingReloadListener extends SimplePreparableReloadListener<GlyphMappings.Result> {

    @Override
    protected GlyphMappings.Result prepare(ResourceManager manager, ProfilerFiller profiler) {
        return read(manager);
    }

    /** Read and parse every mapping file of {@code manager}; also the dry-run validation command's source. */
    public static GlyphMappings.Result read(ResourceManager manager) {
        GlyphMappingInputs.Read inputs = GlyphMappingInputs.read(manager, GlyphMappings.DIRECTORY);
        List<GlyphMappings.Source> sources = inputs.files().stream().map(file -> {
            ResourceLocation path = file.path();
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(path.getNamespace(),
                path.getPath().substring(GlyphMappings.DIRECTORY.length() + 1, path.getPath().length() - ".json".length()));
            return new GlyphMappings.Source(id, file.pack(), file.rank(), file.json());
        }).toList();
        GlyphMappings.Result parsed = GlyphMappings.parse(sources, ImportedGlyphCatalog.get());
        if (inputs.errors().isEmpty()) return parsed;
        List<String> errors = new ArrayList<>(parsed.errors());
        errors.addAll(inputs.errors());
        return new GlyphMappings.Result(parsed.mappings(), parsed.policy(), List.copyOf(errors), parsed.failedClosed(), parsed.winners(),
            parsed.tiers());
    }

    @Override
    protected void apply(GlyphMappings.Result result, ResourceManager manager, ProfilerFiller profiler) {
        GlyphBehavior.acceptMappings(result);
    }
}
