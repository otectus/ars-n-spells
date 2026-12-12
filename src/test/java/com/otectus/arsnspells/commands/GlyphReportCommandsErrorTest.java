package com.otectus.arsnspells.commands;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies {@link GlyphReportCommands} failure-formatting helpers never pass null messages to
 * chat components and always direct operators to {@code latest.log}.
 */
class GlyphReportCommandsErrorTest {

    @Test
    void describeFailureHandlesNullThrowableAndNullMessage() {
        String nullFailure = GlyphReportCommands.describeFailure(null);
        assertNotNull(nullFailure);
        assertFalse(nullFailure.isBlank());
        assertTrue(nullFailure.contains("latest.log"));

        String nullIoMsg = GlyphReportCommands.describeFailure(new IOException((String) null));
        assertTrue(nullIoMsg.contains("IOException"));
        assertTrue(nullIoMsg.contains("latest.log"));

        String blankNpe = GlyphReportCommands.describeFailure(new NullPointerException(""));
        assertTrue(blankNpe.contains("NullPointerException"));
        assertTrue(blankNpe.contains("latest.log"));

        String detailed = GlyphReportCommands.describeFailure(new IllegalStateException("disk full"));
        assertTrue(detailed.contains("IllegalStateException: disk full"));
        assertTrue(detailed.contains("latest.log"));
    }

    @Test
    void formatExportIssuesIsEmptyOnlyWhenClean() {
        assertEquals("", GlyphReportCommands.formatExportIssues(0, 0));
        String issues = GlyphReportCommands.formatExportIssues(2, 1);
        assertTrue(issues.contains("2 warning(s)"));
        assertTrue(issues.contains("1 skipped spell(s)"));
        assertTrue(issues.contains("latest.log"));
    }
}
