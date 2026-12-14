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

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A report's text, the same by either way it reaches GitHub: sent through GitHub's API, or opened on GitHub's
 * new-issue page with the application's issue template. The template's fields have the ids
 * {@code what-happened}, {@code expected}, {@code steps}, {@code about} and {@code log}, and their labels are
 * the headings here, so GitHub writes the same text from the page as the application sends.
 *
 * <p>The last line of the About section says which application sent it, and which application it is about
 * when that is another: "Sent from Komet 26.1213.1500." A workflow in the repository reads that line and gives
 * the report its label, since GitHub drops the labels of an issue sent by someone who cannot push.
 */
public final class ReportText {

    /** The most characters GitHub accepts in an issue's text. */
    public static final int MAX_TEXT = 65_536;

    /** The longest new-issue page address the application opens: GitHub refuses one that is too long. */
    static final int MAX_ADDRESS = 7_500;

    /** What GitHub writes for a field left empty in an issue form. */
    static final String NO_RESPONSE = "_No response_";

    /** Said in a field that was shortened to fit the page's address. */
    static final String SHORTENED = "(Shortened. The whole report is on your clipboard: paste it over this text.)";

    private static final Pattern BACKTICKS = Pattern.compile("`{3,}");

    private ReportText() {
    }

    /**
     * What a report says, field by field.
     *
     * @param title        its title
     * @param whatHappened what happened
     * @param expected     what the person expected
     * @param steps        the steps to make it happen again
     * @param about        what it says about the application, with the line that says where it was sent from
     * @param log          the warnings and errors the person chose to add, or blank
     */
    public record Fields(String title, String whatHappened, String expected, String steps, String about, String log) {
    }

    /**
     * The line that says which application sent a report, and which it is about when that is another.
     *
     * @param application the application it is sent from
     * @param version     its version, or blank for a development version
     * @param about       the application it is about
     * @return the line
     */
    public static String sentFrom(String application, String version, String about) {
        String line = "Sent from " + application + (version.isBlank() ? " (a development version)" : " " + version);
        return line + (about.equals(application) ? "." : ", about " + about + ".");
    }

    /**
     * The About section of a report: what it says about the application, then where it was sent from.
     *
     * @param facts    the application's facts
     * @param sentFrom the line that says where it was sent from
     * @return the section's text
     */
    public static String about(String facts, String sentFrom) {
        return (facts.isBlank() ? "" : facts.strip() + "\n\n") + sentFrom;
    }

    /**
     * A report's text, as GitHub's API is sent it.
     *
     * @param fields the fields
     * @return the text, in Markdown
     */
    public static String body(Fields fields) {
        StringBuilder text = new StringBuilder();
        section(text, "What happened", fields.whatHappened());
        section(text, "What you expected", fields.expected());
        section(text, "Steps to repeat it", fields.steps());
        text.append("### About this application\n\n").append(block(fields.about()));
        if (!fields.log().isBlank()) {
            text.append("\n\n### Recent warnings and errors\n\n").append(block(fields.log()));
        }
        return text.toString();
    }

    private static void section(StringBuilder text, String heading, String value) {
        text.append("### ").append(heading).append("\n\n")
                .append(value.isBlank() ? NO_RESPONSE : value.strip()).append("\n\n");
    }

    /** Text as a block GitHub shows as written, fenced by more backticks than the text has in a row. */
    static String block(String value) {
        int longest = 2;
        Matcher run = BACKTICKS.matcher(value);
        while (run.find()) {
            longest = Math.max(longest, run.group().length());
        }
        String fence = "`".repeat(longest + 1);
        return fence + "text\n" + value.strip() + "\n" + fence;
    }

    /**
     * The new-issue page of a repository, with the template and the report filled in.
     *
     * @param page    the page's address, and whether the report had to be shortened to fit it
     * @param whole   the whole report, for the clipboard when it was shortened
     */
    public record NewIssuePage(URI page, boolean shortened, String whole) {
    }

    /**
     * The new-issue page for a report. When the whole report makes the address longer than GitHub takes, the
     * warnings and errors are left out first and then the longest fields are shortened, each saying the whole
     * report is on the clipboard.
     *
     * @param web        GitHub's site
     * @param repository the repository, as {@code owner/name}
     * @param template   the application's issue template
     * @param fields     the report
     * @return the page
     */
    public static NewIssuePage newIssuePage(URI web, String repository, String template, Fields fields) {
        URI page = page(web, repository, template, fields);
        if (page.toString().length() <= MAX_ADDRESS) {
            return new NewIssuePage(page, false, body(fields));
        }
        String happened = fields.whatHappened();
        String expected = fields.expected();
        String steps = fields.steps();
        Fields shortened = new Fields(fields.title(), happened, expected, steps, fields.about(), "");
        while (page(web, repository, template, shortened).toString().length() > MAX_ADDRESS) {
            if (happened.length() >= expected.length() && happened.length() >= steps.length()) {
                happened = cut(happened);
            } else if (expected.length() >= steps.length()) {
                expected = cut(expected);
            } else {
                steps = cut(steps);
            }
            if (happened.isEmpty() && expected.isEmpty() && steps.isEmpty()) {
                break;
            }
            shortened = new Fields(fields.title(), marked(happened, fields.whatHappened()),
                    marked(expected, fields.expected()), marked(steps, fields.steps()), fields.about(), "");
        }
        if (!shortened.whatHappened().contains(SHORTENED) && !shortened.expected().contains(SHORTENED)
                && !shortened.steps().contains(SHORTENED)) {
            // Only the warnings and errors were left out: say so where the person reads first.
            shortened = new Fields(shortened.title(), shortened.whatHappened().strip() + "\n\n" + SHORTENED,
                    shortened.expected(), shortened.steps(), shortened.about(), "");
        }
        return new NewIssuePage(page(web, repository, template, shortened), true, body(fields));
    }

    private static String cut(String text) {
        return text.substring(0, text.length() * 4 / 5);
    }

    private static String marked(String kept, String whole) {
        return kept.length() == whole.length() ? whole : kept.strip() + "…\n\n" + SHORTENED;
    }

    private static URI page(URI web, String repository, String template, Fields fields) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("template", template);
        query.put("title", fields.title());
        query.put("what-happened", fields.whatHappened());
        query.put("expected", fields.expected());
        query.put("steps", fields.steps());
        query.put("about", fields.about());
        if (!fields.log().isBlank()) {
            query.put("log", fields.log());
        }
        StringBuilder address = new StringBuilder(web.toString());
        if (address.charAt(address.length() - 1) != '/') {
            address.append('/');
        }
        address.append(repository).append("/issues/new?");
        boolean first = true;
        for (Map.Entry<String, String> parameter : query.entrySet()) {
            if (parameter.getValue().isBlank() && !List.of("template", "title").contains(parameter.getKey())) {
                continue;
            }
            if (!first) {
                address.append('&');
            }
            first = false;
            address.append(parameter.getKey()).append('=').append(encoded(parameter.getValue()));
        }
        return URI.create(address.toString());
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
