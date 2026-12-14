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
 */
package network.ike.desktop.reports;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a report must not make public, as far as it can be found mechanically: every report on GitHub is public.
 * <ul>
 *   <li>A path in a person's home folder becomes {@code ~}, and the computer's name becomes "this computer",
 *       without asking.</li>
 *   <li>Anything that looks like a key, token or password, an email address, and the person's user name on the
 *       computer are found, for the person to remove or keep on purpose.</li>
 * </ul>
 * The text of a licensed terminology, or a patient's data, cannot be found this way: the person's own reading,
 * and in Komet the Assistant's, is the check for those.
 */
public final class PrivacyCheck {

    /** What was found. */
    public enum Kind {
        /** Something that looks like a key, a token or a password. */
        KEY("a key or token"),
        /** An email address. */
        EMAIL("an email address"),
        /** The person's user name on this computer. */
        USER_NAME("your user name on this computer");

        private final String words;

        Kind(String words) {
            this.words = words;
        }

        /** @return what it is, in words a person can be shown */
        public String words() {
            return words;
        }
    }

    /**
     * Something in a report that may not belong in public.
     *
     * @param kind what it looks like
     * @param text the text found
     */
    public record Finding(Kind kind, String text) {
    }

    private static final Pattern KEYS = Pattern.compile(
            "sk-ant-[A-Za-z0-9_\\-]{8,}"
                    + "|\\bgh[pousr]_[A-Za-z0-9]{20,}"
                    + "|\\bgithub_pat_[A-Za-z0-9_]{20,}"
                    + "|\\bAKIA[0-9A-Z]{16}\\b"
                    + "|\\bxox[abprs]-[A-Za-z0-9\\-]{10,}"
                    + "|-----BEGIN [A-Z ]*PRIVATE KEY-----"
                    + "|(?i)\\b(?:password|passwd|secret|api[_-]?key)\\s*[:=]\\s*\\S+");

    private static final Pattern EMAILS = Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");

    /** A home folder of anyone, on macOS, Linux or Windows, up to the folder's own name. */
    private static final Pattern HOMES = Pattern.compile(
            "(?:/Users/|/home/)[^/\\s:\"'`]+|(?i:[A-Z]:\\\\Users\\\\)[^\\\\\\s:\"'`]+");

    private final String home;
    private final String userName;
    private final List<String> computerNames;

    /**
     * A check that knows the person's home folder, user name and computer's names.
     *
     * @param home          the home folder
     * @param userName      the user name
     * @param computerNames the computer's names, such as {@code Graphlet.local} and {@code Graphlet}
     */
    PrivacyCheck(String home, String userName, List<String> computerNames) {
        this.home = home == null ? "" : home;
        this.userName = userName == null ? "" : userName;
        this.computerNames = computerNames.stream()
                .filter(name -> name.length() >= 3 && !name.equalsIgnoreCase("localhost"))
                .sorted((a, b) -> b.length() - a.length()).toList();
    }

    /**
     * The check for the person running the application on this computer. Finding the computer's name may ask the
     * network, so it waits at most two seconds for it.
     *
     * @return the check
     */
    public static PrivacyCheck forThisComputer() {
        Set<String> names = new LinkedHashSet<>();
        for (String variable : List.of("HOSTNAME", "COMPUTERNAME")) {
            String name = System.getenv(variable);
            if (name != null && !name.isBlank()) {
                names.add(name.strip());
            }
        }
        try {
            String host = CompletableFuture.supplyAsync(() -> {
                try {
                    return InetAddress.getLocalHost().getHostName();
                } catch (java.io.IOException unknown) {
                    return "";
                }
            }).get(2, TimeUnit.SECONDS);
            if (!host.isBlank()) {
                names.add(host);
            }
        } catch (Exception slowOrUnknown) {
            // The names from the environment, if any, are what there is.
        }
        Set<String> withShortNames = new LinkedHashSet<>(names);
        for (String name : names) {
            int dot = name.indexOf('.');
            if (dot > 0) {
                withShortNames.add(name.substring(0, dot));
            }
        }
        return new PrivacyCheck(System.getProperty("user.home", ""), System.getProperty("user.name", ""),
                List.copyOf(withShortNames));
    }

    /**
     * The text with every home folder path written from {@code ~}, and the computer's name replaced by "this
     * computer".
     *
     * @param text the text
     * @return the text, changed where it needed it
     */
    public String scrubbed(String text) {
        String scrubbed = text;
        if (home.length() > 1) {
            scrubbed = scrubbed.replace(home, "~");
        }
        scrubbed = HOMES.matcher(scrubbed).replaceAll("~");
        for (String name : computerNames) {
            scrubbed = Pattern.compile("(?i)\\b" + Pattern.quote(name) + "\\b").matcher(scrubbed)
                    .replaceAll("this computer");
        }
        return scrubbed;
    }

    /**
     * What in the text may not belong in public, each once, in the order found.
     *
     * @param text the text
     * @return the findings
     */
    public List<Finding> findings(String text) {
        Set<Finding> found = new LinkedHashSet<>();
        add(found, Kind.KEY, KEYS.matcher(text));
        Matcher emails = EMAILS.matcher(text);
        while (emails.find()) {
            String email = emails.group();
            // An address of the IKE Network or of GitHub's own is public already.
            String domain = email.substring(email.indexOf('@') + 1).toLowerCase(Locale.ROOT);
            if (!domain.equals("ike.network") && !domain.endsWith(".github.com") && !domain.equals("github.com")) {
                found.add(new Finding(Kind.EMAIL, email));
            }
        }
        if (userName.length() >= 3) {
            Matcher name = Pattern.compile("(?i)(?<![A-Za-z0-9_])" + Pattern.quote(userName) + "(?![A-Za-z0-9_])")
                    .matcher(text);
            if (name.find()) {
                found.add(new Finding(Kind.USER_NAME, name.group()));
            }
        }
        return new ArrayList<>(found);
    }

    private static void add(Set<Finding> found, Kind kind, Matcher matcher) {
        while (matcher.find()) {
            found.add(new Finding(kind, matcher.group()));
        }
    }

    /**
     * The text without a finding: every place it occurs is replaced by a mark that says what was there.
     *
     * @param text    the text
     * @param finding the finding
     * @return the text without it
     */
    public static String without(String text, Finding finding) {
        return text.replace(finding.text(), "[" + finding.kind().words() + " removed]");
    }
}
