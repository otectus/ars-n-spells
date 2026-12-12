package com.otectus.arsnspells;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves the optional-dependency ranges in {@code mods.toml} actually admit the versions they
 * were written for, using the same maven-artifact implementation FML resolves them with.
 *
 * <p>The range that needs this most is Covenant's: {@code [2.2.6,)} against a jar that declares
 * {@code 2.2.6-hotfix}. Maven sorts a qualifier <em>below</em> its bare release for most
 * qualifier words, so the inclusion is a property of this specific string, not an obvious one —
 * a typo in either half turns the soft dependency into a version-mismatch screen and nothing
 * else in the build would catch it.
 */
class VersionRangeTest {

    private static void assertAdmits(String range, String declared)
        throws InvalidVersionSpecificationException {
        assertTrue(VersionRange.createFromVersionSpec(range)
                .containsVersion(new DefaultArtifactVersion(declared)),
            "mods.toml range " + range + " must admit the shipped version " + declared);
    }

    private static void assertRejects(String range, String declared)
        throws InvalidVersionSpecificationException {
        assertFalse(VersionRange.createFromVersionSpec(range)
                .containsVersion(new DefaultArtifactVersion(declared)),
            "mods.toml range " + range + " must reject " + declared);
    }

    private static String readIronsVersionRangeFromModsToml() throws IOException {
        String toml = Files.readString(TestPaths.of("src/main/resources/META-INF/mods.toml"));
        Matcher matcher = Pattern.compile(
            "modId\\s*=\\s*\"irons_spellbooks\"[\\s\\S]*?versionRange\\s*=\\s*\"([^\"]+)\""
        ).matcher(toml);
        assertTrue(matcher.find(), "mods.toml must declare a versionRange for irons_spellbooks");
        return matcher.group(1);
    }

    @Test
    void arsElementalRange_admitsShippedVersion() throws Exception {
        assertAdmits("[0.6.8.0,)", "0.6.8.0");
    }

    @Test
    void arsZeroRange_admitsShippedVersion() throws Exception {
        assertAdmits("[2.0.2,)", "2.0.2");
    }

    @Test
    void covenantRange_admitsTheHotfixQualifier() throws Exception {
        assertAdmits("[2.2.6,)", "2.2.6-hotfix");
    }

    @Test
    void ironsSpellbooksRange_admitsAll315And316Releases() throws Exception {
        String rawRange = readIronsVersionRangeFromModsToml();
        assertEquals("[1.20.1-3.15.0,1.20.1-4.0.0)", rawRange);
        for (String supported : new String[] {
            "1.20.1-3.15.0", "1.20.1-3.15.6", "1.20.1-3.16.0",
            "1.20.1-3.16.2", "1.20.1-3.16.3", "1.20.1-3.16.4"
        }) {
            assertAdmits(rawRange, supported);
        }
        assertRejects(rawRange, "1.20.1-3.4.0.11");
        assertRejects(rawRange, "1.20.1-4.0.0");
    }
}
