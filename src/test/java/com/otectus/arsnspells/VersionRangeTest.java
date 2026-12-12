package com.otectus.arsnspells;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves the {@code irons_spellbooks} optional-dependency range wired into {@code neoforge.mods.toml}
 * admits every supported 1.21.1 release and excludes unsupported ones, using the same maven-artifact
 * {@link VersionRange} implementation FML resolves ranges with.
 */
class VersionRangeTest {

    private static String readDeclaredIronsRange() throws IOException {
        String toml = Files.readString(TestPaths.of("src/main/resources/META-INF/neoforge.mods.toml"));
        assertTrue(toml.contains("versionRange = \"${irons_spellbooks_version_range}\""),
            "neoforge.mods.toml must expand irons_spellbooks_version_range from gradle.properties");
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(TestPaths.of("gradle.properties"))) {
            props.load(in);
        }
        String range = props.getProperty("irons_spellbooks_version_range");
        assertTrue(range != null && !range.isBlank(), "gradle.properties must define irons_spellbooks_version_range");
        return range.trim();
    }

    private static void assertAdmits(VersionRange spec, String declared) {
        assertTrue(spec.containsVersion(new DefaultArtifactVersion(declared)),
            "neoforge.mods.toml range " + spec + " must admit " + declared);
    }

    private static void assertRejects(VersionRange spec, String declared) {
        assertFalse(spec.containsVersion(new DefaultArtifactVersion(declared)),
            "neoforge.mods.toml range " + spec + " must reject " + declared);
    }

    @Test
    void ironsSpellbooksRange_admitsAll315And316Releases() throws IOException, InvalidVersionSpecificationException {
        String rawRange = readDeclaredIronsRange();
        assertEquals("[1.21.1-3.15.0,1.21.1-4.0.0)", rawRange);
        VersionRange spec = VersionRange.createFromVersionSpec(rawRange);

        for (String supported : new String[] {
            "1.21.1-3.15.0", "1.21.1-3.15.1", "1.21.1-3.15.4", "1.21.1-3.15.5", "1.21.1-3.15.6",
            "1.21.1-3.16.0", "1.21.1-3.16.1", "1.21.1-3.16.2", "1.21.1-3.16.3", "1.21.1-3.16.4"
        }) {
            assertAdmits(spec, supported);
        }
        assertRejects(spec, "1.21.1-3.14.8");
        assertRejects(spec, "1.21.1-4.0.0");
    }
}
