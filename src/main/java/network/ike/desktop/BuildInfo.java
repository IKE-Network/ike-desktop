/*
 * Copyright © 2026 IKE Network (support@ike.network)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Copied on 2026-12-11 from komet-desktop (https://github.com/ikmdev/komet-desktop),
 * src/main/java/dev/ikm/komet/desktop/aboutdialog/BuildInfoProperties.java, and changed by IKE Network.
 */
package network.ike.desktop;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What an application's build recorded about it, as its About box shows it: the version a person installed
 * it as and reports a fault against, and when it was built.
 *
 * @param version the version, or blank when the build recorded none, as in a run from a development tree
 * @param builtAt when it was built, as {@code 2026-12-04 18:21 UTC}, or blank when not recorded
 */
public record BuildInfo(String version, String builtAt) {

    /** The application version a jpackage launcher gives its application as a system property. */
    public static final String JPACKAGE_VERSION = "jpackage.app-version";

    /**
     * The build clock's version off Windows, as ike-maven-plugin's {@code jpackage-props} makes it: two
     * digits of the year, then the month and day as one number, then the hours and minutes as one number,
     * in UTC, neither number with leading zeros. On Windows the clock leaves the day out.
     */
    private static final Pattern CLOCK = Pattern.compile("(\\d{2})\\.(\\d{1,2})(\\d{2})\\.(\\d{1,4})");

    /** Nothing recorded: a run from a development tree. */
    public static final BuildInfo UNRECORDED = new BuildInfo("", "");

    /**
     * Checks the values.
     *
     * @param version the version, or blank
     * @param builtAt when it was built, or blank
     */
    public BuildInfo {
        version = Objects.requireNonNull(version, "version").strip();
        builtAt = Objects.requireNonNull(builtAt, "builtAt").strip();
    }

    /**
     * What a build recorded, as Komet's build records it: the application's Maven version, and the build
     * clock's version and time. A released application is the version it was released as. A development
     * build has no version of its own to go by, a {@code -SNAPSHOT} one, so it is the version its build
     * clock gave it, which is also what its installer is named with. A value with a placeholder still in it,
     * as in a build that did not fill the values in, is taken as not recorded.
     *
     * @param mavenVersion the application's Maven version; may be {@code null} or not recorded
     * @param buildVersion the build clock's version, as {@code 26.1204.1821}; may be {@code null} or not recorded
     * @param date         the day it was built, in UTC, as {@code 2026-12-04}; may be {@code null} or not recorded
     * @param hhmm         the time of day it was built, in UTC, as hours and minutes in one number without
     *                     leading zeros ({@code 1821}, or {@code 5} for 00:05); may be {@code null} or not recorded
     * @return what was recorded
     */
    public static BuildInfo of(String mavenVersion, String buildVersion, String date, String hhmm) {
        return new BuildInfo(version(mavenVersion, buildVersion), builtAt(date, hhmm));
    }

    /**
     * What a build clock's version says: it is the version, and it names the minute it was made, as
     * {@code 26.1211.2154} names 2026-12-11 21:54 UTC and {@code 26.101.5} names 2026-01-01 00:05 UTC. A
     * version of any other shape, a Windows build clock's among them, is the version alone.
     *
     * @param clockVersion the version; may be {@code null} or blank when none was recorded
     * @return the version, and when it was built when the version says
     */
    public static BuildInfo ofClockVersion(String clockVersion) {
        if (!recorded(clockVersion)) {
            return UNRECORDED;
        }
        String version = clockVersion.strip();
        Matcher clock = CLOCK.matcher(version);
        if (!clock.matches()) {
            return new BuildInfo(version, "");
        }
        int month = Integer.parseInt(clock.group(2));
        int day = Integer.parseInt(clock.group(3));
        if (month < 1 || month > 12 || day < 1 || day > 31) {
            return new BuildInfo(version, "");
        }
        return new BuildInfo(version, builtAt("20%s-%02d-%02d".formatted(clock.group(1), month, day), clock.group(4)));
    }

    /**
     * What the launcher of an installed application says: the version jpackage gave it
     * ({@value #JPACKAGE_VERSION}), a build clock's version in IKE's builds. Nothing is recorded in a run
     * that has no launcher.
     *
     * @return what the launcher says
     */
    public static BuildInfo ofApplication() {
        return ofClockVersion(System.getProperty(JPACKAGE_VERSION));
    }

    static String version(String mavenVersion, String buildVersion) {
        boolean released = recorded(mavenVersion) && !mavenVersion.strip().endsWith("-SNAPSHOT");
        if (released) {
            return mavenVersion.strip();
        }
        if (recorded(buildVersion)) {
            return buildVersion.strip();
        }
        return recorded(mavenVersion) ? mavenVersion.strip() : "";
    }

    static String builtAt(String date, String hhmm) {
        if (!recorded(date)) {
            return "";
        }
        if (recorded(hhmm)) {
            try {
                int time = Integer.parseInt(hhmm.strip());
                if (time >= 0 && time < 2400 && time % 100 < 60) {
                    return "%s %02d:%02d UTC".formatted(date.strip(), time / 100, time % 100);
                }
            } catch (NumberFormatException notATime) {
                // the day alone
            }
        }
        return date.strip();
    }

    /** Whether the build filled a value in: not missing, not blank, and with no placeholder left in it. */
    private static boolean recorded(String value) {
        return value != null && !value.isBlank() && !value.contains("${");
    }
}
