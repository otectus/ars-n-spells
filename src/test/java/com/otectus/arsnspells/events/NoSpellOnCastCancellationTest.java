package com.otectus.arsnspells.events;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Guards issue #5: SpellOnCastEvent is never cancelled and dead IronsLPHandler remains removed. */
class NoSpellOnCastCancellationTest {

    private static final Pattern SPELL_ON_CAST_PARAM = Pattern.compile(
        "(?:io\\.redspace\\.ironsspellbooks\\.api\\.events\\.)?SpellOnCastEvent\\s+([A-Za-z_]\\w*)");

    @Test
    void deadIronsLpHandlerIsAbsentAndNoMainSourceCancelsSpellOnCastEvent() throws IOException {
        Path stub = Path.of("src/main/java/com/otectus/arsnspells/events/IronsLPHandler.java");
        assertFalse(Files.exists(stub), "IronsLPHandler dead stub must stay deleted");

        String mainMod = Files.readString(Path.of("src/main/java/com/otectus/arsnspells/ArsNSpells.java"));
        assertFalse(mainMod.contains("IronsLPHandler"), "ArsNSpells must not reference dead IronsLPHandler");

        List<String> offenders = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(Path.of("src/main/java"))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = stripComments(Files.readString(p));
                Matcher matcher = SPELL_ON_CAST_PARAM.matcher(code);
                while (matcher.find()) {
                    String var = matcher.group(1);
                    if (Pattern.compile("\\b" + Pattern.quote(var) + "\\s*\\.\\s*setCanceled\\s*\\(")
                            .matcher(code).find()) {
                        offenders.add(p + " (" + var + ".setCanceled)");
                    }
                }
            }
        }
        assertTrue(offenders.isEmpty(), "SpellOnCastEvent must never be cancelled: " + offenders);
    }

    private static String stripComments(String source) {
        String noBlock = source.replaceAll("/\\*[\\s\\S]*?\\*/", "");
        return noBlock.replaceAll("//[^\\r\\n]*", "");
    }
}
