package network.ike.desktop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a build recorded, as an About box shows it. */
class BuildInfoTest {

    @Test
    void aReleaseIsTheVersionItWasReleasedAs() {
        assertEquals(new BuildInfo("1.4.0", "2026-12-04 18:21 UTC"),
                BuildInfo.of("1.4.0", "26.1204.1821", "2026-12-04", "1821"));
    }

    @Test
    void aDevelopmentBuildIsTheVersionItsBuildClockGaveIt() {
        assertEquals("26.1204.1821", BuildInfo.of("1-SNAPSHOT", "26.1204.1821", "2026-12-04", "1821").version());
        assertEquals("1-SNAPSHOT", BuildInfo.of("1-SNAPSHOT", "${build.version}", "", "").version());
    }

    @Test
    void aValueTheBuildDidNotFillInIsNotRecorded() {
        assertEquals(BuildInfo.UNRECORDED, BuildInfo.of("${project.version}", null, "${build.date}", "${hhmm}"));
        assertEquals("2026-12-04", BuildInfo.of("1", "", "2026-12-04", "not a time").builtAt());
        assertEquals("2026-12-04 00:05 UTC", BuildInfo.of("1", "", "2026-12-04", "5").builtAt());
        assertEquals("2026-12-04", BuildInfo.of("1", "", "2026-12-04", "2461").builtAt());
    }

    @Test
    void aBuildClocksVersionNamesTheMinuteItWasMade() {
        assertEquals(new BuildInfo("26.1211.2154", "2026-12-11 21:54 UTC"), BuildInfo.ofClockVersion("26.1211.2154"));
        assertEquals(new BuildInfo("26.101.5", "2026-01-01 00:05 UTC"), BuildInfo.ofClockVersion("26.101.5"));
        // Any other shape is the version alone.
        assertEquals(new BuildInfo("2.3.1", ""), BuildInfo.ofClockVersion("2.3.1"));
        assertEquals(new BuildInfo("26.12.2154", ""), BuildInfo.ofClockVersion("26.12.2154"));
        assertEquals(new BuildInfo("26.1311.2154", ""), BuildInfo.ofClockVersion("26.1311.2154"));
        assertEquals(BuildInfo.UNRECORDED, BuildInfo.ofClockVersion(null));
        assertEquals(BuildInfo.UNRECORDED, BuildInfo.ofClockVersion(" "));
    }

    @Test
    void aRunWithoutALauncherHasNothingRecorded() {
        String was = System.clearProperty(BuildInfo.JPACKAGE_VERSION);
        try {
            assertEquals(BuildInfo.UNRECORDED, BuildInfo.ofApplication());
            System.setProperty(BuildInfo.JPACKAGE_VERSION, "26.1211.2154");
            assertEquals("2026-12-11 21:54 UTC", BuildInfo.ofApplication().builtAt());
        } finally {
            if (was == null) {
                System.clearProperty(BuildInfo.JPACKAGE_VERSION);
            } else {
                System.setProperty(BuildInfo.JPACKAGE_VERSION, was);
            }
        }
    }
}
