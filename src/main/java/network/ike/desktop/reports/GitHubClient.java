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

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The calls to GitHub that reporting a problem needs, through its REST API and its device sign-in, on
 * {@code java.net.http}. It never logs a request's headers, so a token never reaches a log.
 *
 * <p>Every call either answers or throws {@link GitHubException} with words a person can be shown.
 */
public final class GitHubClient {

    /** GitHub's REST API. */
    public static final URI API = URI.create("https://api.github.com/");

    /** GitHub's site, where a person signs in and opens issues. */
    public static final URI WEB = URI.create("https://github.com/");

    /** The pages of one list read at most, 100 issues each. */
    static final int MAX_PAGES = 3;

    private static final Pattern NEXT_PAGE = Pattern.compile("<([^>]+)>;\\s*rel=\"next\"");

    private final URI api;
    private final URI web;
    private final HttpClient http;
    private final Map<URI, Cached> cache = new ConcurrentHashMap<>();

    /** An answer GitHub gave with a tag, kept so the same request can ask whether it changed. */
    private record Cached(String tag, String body, String next) {
    }

    /**
     * A client of GitHub itself.
     */
    public GitHubClient() {
        this(API, WEB);
    }

    /**
     * A client of a GitHub at other addresses: a GitHub Enterprise server, or a server that answers as GitHub
     * does for a test.
     *
     * @param api the REST API's address
     * @param web the site's address
     */
    public GitHubClient(URI api, URI web) {
        this.api = withSlash(api);
        this.web = withSlash(web);
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /** @return the site's address, where a person signs in and opens issues */
    public URI web() {
        return web;
    }

    // ---------------------------------------------------------------- the device sign-in

    /**
     * What GitHub gives to start a device sign-in.
     *
     * @param deviceCode the code this application asks with; never shown
     * @param userCode   the code the person enters on GitHub
     * @param page       where the person enters it
     * @param expiresIn  how long the code lasts
     * @param interval   how long to wait between asking whether the person has entered it
     */
    public record DeviceCode(String deviceCode, String userCode, URI page, Duration expiresIn, Duration interval) {

        @Override
        public String toString() {
            return "DeviceCode[userCode=" + userCode + ", page=" + page + ", expiresIn=" + expiresIn
                    + ", interval=" + interval + "]";
        }
    }

    /** GitHub's answer when asked for a token. */
    public sealed interface TokenAnswer {
    }

    /**
     * The person signed in: the tokens, and how long they last.
     *
     * @param token          the token to send with requests
     * @param expiresIn      how long it lasts, or zero when it does not expire
     * @param refreshToken   the token that renews it, or blank when it does not expire
     * @param refreshExpires how long the renewing token lasts, or zero
     */
    public record Granted(String token, Duration expiresIn, String refreshToken, Duration refreshExpires)
            implements TokenAnswer {

        @Override
        public String toString() {
            return "Granted[expiresIn=" + expiresIn + ", refreshExpires=" + refreshExpires + "]";
        }
    }

    /** The person has not entered the code yet. */
    public record Waiting() implements TokenAnswer {
    }

    /**
     * Asked too often: wait longer between requests.
     *
     * @param interval the wait GitHub now asks for, or zero when it did not say
     */
    public record SlowDown(Duration interval) implements TokenAnswer {
    }

    /** The code expired before the person entered it. */
    public record Expired() implements TokenAnswer {
    }

    /** The person declined on GitHub. */
    public record Declined() implements TokenAnswer {
    }

    /**
     * GitHub refused for another reason.
     *
     * @param error       GitHub's name for the refusal, such as {@code device_flow_disabled}
     * @param description GitHub's words for it
     */
    public record Refused(String error, String description) implements TokenAnswer {
    }

    /**
     * Asks GitHub for a code to start a device sign-in.
     *
     * @param clientId the GitHub app's client ID
     * @return the codes
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public DeviceCode deviceCode(String clientId) throws GitHubException {
        HttpResponse<String> response = send(form(web.resolve("login/device/code"), Map.of("client_id", clientId)));
        Map<String, Object> answer = answer(response);
        if (answer.containsKey("error")) {
            throw new GitHubException(GitHubException.Reason.REFUSED, signInRefusal(Json.text(answer, "error"),
                    Json.text(answer, "error_description")));
        }
        String deviceCode = Json.text(answer, "device_code");
        String userCode = Json.text(answer, "user_code");
        if (deviceCode.isBlank() || userCode.isBlank()) {
            throw new GitHubException(GitHubException.Reason.REFUSED, "GitHub did not give a sign-in code.");
        }
        String page = Json.text(answer, "verification_uri");
        return new DeviceCode(deviceCode, userCode, page.isBlank() ? web.resolve("login/device") : URI.create(page),
                Duration.ofSeconds(Json.number(answer, "expires_in", 900)),
                Duration.ofSeconds(Json.number(answer, "interval", 5)));
    }

    /**
     * Asks GitHub once whether the person has entered the code.
     *
     * @param clientId   the GitHub app's client ID
     * @param deviceCode the device code {@link #deviceCode} gave
     * @return GitHub's answer
     * @throws GitHubException when GitHub cannot be reached or answers with something other than its sign-in answers
     */
    public TokenAnswer token(String clientId, String deviceCode) throws GitHubException {
        return tokenAnswer(form(web.resolve("login/oauth/access_token"), Map.of(
                "client_id", clientId,
                "device_code", deviceCode,
                "grant_type", "urn:ietf:params:oauth:grant-type:device_code")));
    }

    /**
     * Renews an expiring sign-in. A token from a device sign-in renews without the app's client secret.
     *
     * @param clientId     the GitHub app's client ID
     * @param refreshToken the renewing token
     * @return GitHub's answer: {@link Granted} with new tokens, or {@link Refused}
     * @throws GitHubException when GitHub cannot be reached
     */
    public TokenAnswer renew(String clientId, String refreshToken) throws GitHubException {
        return tokenAnswer(form(web.resolve("login/oauth/access_token"), Map.of(
                "client_id", clientId,
                "refresh_token", refreshToken,
                "grant_type", "refresh_token")));
    }

    private TokenAnswer tokenAnswer(HttpRequest request) throws GitHubException {
        Map<String, Object> answer = answer(send(request));
        String error = Json.text(answer, "error");
        return switch (error) {
            case "" -> {
                String token = Json.text(answer, "access_token");
                if (token.isBlank()) {
                    yield new Refused("no_token", "GitHub did not give a token.");
                }
                yield new Granted(token, Duration.ofSeconds(Json.number(answer, "expires_in", 0)),
                        Json.text(answer, "refresh_token"),
                        Duration.ofSeconds(Json.number(answer, "refresh_token_expires_in", 0)));
            }
            case "authorization_pending" -> new Waiting();
            case "slow_down" -> new SlowDown(Duration.ofSeconds(Json.number(answer, "interval", 0)));
            case "expired_token" -> new Expired();
            case "access_denied" -> new Declined();
            default -> new Refused(error, Json.text(answer, "error_description"));
        };
    }

    /**
     * The words for a refusal of the device sign-in.
     *
     * @param error       GitHub's name for it
     * @param description GitHub's words
     * @return what to tell the person
     */
    static String signInRefusal(String error, String description) {
        return switch (error) {
            case "device_flow_disabled" -> "Signing in with a code is not turned on for this application's GitHub app.";
            case "incorrect_client_credentials" -> "GitHub does not know this application's GitHub app.";
            default -> "GitHub refused the sign-in" + (description.isBlank() ? "." : ": " + description);
        };
    }

    // ---------------------------------------------------------------- the REST API

    /**
     * The GitHub name of the person a token signs in.
     *
     * @param token the token
     * @return their GitHub name
     * @throws GitHubException when GitHub refuses the token or cannot be reached
     */
    public String login(String token) throws GitHubException {
        HttpResponse<String> response = send(get(api.resolve("user"), token, null));
        checked(response, "read who is signed in");
        return Json.text(Json.object(response.body()), "login");
    }

    /**
     * Which issues to list.
     *
     * @param labels  only issues with every one of these labels; none for every issue
     * @param state   {@code open}, {@code closed} or {@code all}
     * @param creator only the issues this GitHub name opened; blank for everyone's
     */
    public record IssueQuery(List<String> labels, String state, String creator) {

        /**
         * Checks the values.
         *
         * @param labels  the labels
         * @param state   the state
         * @param creator the creator, or blank
         */
        public IssueQuery {
            labels = List.copyOf(labels);
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(creator, "creator");
        }

        /**
         * The open issues with a label.
         *
         * @param label the label
         * @return the query
         */
        public static IssueQuery open(String label) {
            return new IssueQuery(List.of(label), "open", "");
        }

        /**
         * Every issue one person opened, open or closed.
         *
         * @param creator their GitHub name
         * @return the query
         */
        public static IssueQuery openedBy(String creator) {
            return new IssueQuery(List.of(), "all", creator);
        }
    }

    /**
     * Lists a repository's issues, newest first, up to {@value #MAX_PAGES} pages of 100. Pull requests are left
     * out. An answer GitHub says has not changed since the last time is not sent again.
     *
     * @param repository the repository, as {@code owner/name}
     * @param query      which issues
     * @param token      the sign-in's token, or empty to read without signing in
     * @return the issues
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public List<Issue> issues(String repository, IssueQuery query, Optional<String> token) throws GitHubException {
        Map<String, String> parameters = new LinkedHashMap<>();
        if (!query.labels().isEmpty()) {
            parameters.put("labels", String.join(",", query.labels()));
        }
        parameters.put("state", query.state());
        if (!query.creator().isBlank()) {
            parameters.put("creator", query.creator());
        }
        parameters.put("sort", "created");
        parameters.put("direction", "desc");
        parameters.put("per_page", "100");
        URI page = api.resolve("repos/" + repository + "/issues?" + encode(parameters));
        List<Issue> issues = new ArrayList<>();
        for (int read = 0; page != null && read < MAX_PAGES; read++) {
            Cached answer = cachedGet(page, token, "read the reports in " + repository);
            for (Map<String, Object> issue : Json.objects(answer.body())) {
                if (!issue.containsKey("pull_request")) {
                    issues.add(issue(issue));
                }
            }
            page = answer.next().isBlank() ? null : URI.create(answer.next());
        }
        return issues;
    }

    /**
     * Reads one issue.
     *
     * @param repository the repository, as {@code owner/name}
     * @param number     the issue's number
     * @param token      the sign-in's token, or empty to read without signing in
     * @return the issue
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public Issue issue(String repository, long number, Optional<String> token) throws GitHubException {
        Cached answer = cachedGet(api.resolve("repos/" + repository + "/issues/" + number), token,
                "read report #" + number);
        return issue(Json.object(answer.body()));
    }

    /**
     * Reads the replies to an issue, oldest first: the first 100.
     *
     * @param repository the repository, as {@code owner/name}
     * @param number     the issue's number
     * @param token      the sign-in's token, or empty to read without signing in
     * @return the replies
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public List<Reply> replies(String repository, long number, Optional<String> token) throws GitHubException {
        Cached answer = cachedGet(api.resolve("repos/" + repository + "/issues/" + number + "/comments?per_page=100"),
                token, "read the replies to #" + number);
        List<Reply> replies = new ArrayList<>();
        for (Map<String, Object> comment : Json.objects(answer.body())) {
            replies.add(new Reply(Json.text(Json.member(comment, "user"), "login"),
                    instant(Json.text(comment, "created_at")), Json.text(comment, "body")));
        }
        return replies;
    }

    /**
     * Opens an issue under the name of the person the token signs in. GitHub drops the labels of an issue
     * opened by someone who cannot push to the repository, so none are sent.
     *
     * @param repository the repository, as {@code owner/name}
     * @param title      its title
     * @param body       its text, in Markdown
     * @param token      the sign-in's token
     * @return the issue
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public Issue open(String repository, String title, String body, String token) throws GitHubException {
        Map<String, Object> issue = new LinkedHashMap<>();
        issue.put("title", title);
        issue.put("body", body);
        HttpRequest request = request(api.resolve("repos/" + repository + "/issues"), token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(issue)))
                .build();
        HttpResponse<String> response = send(request);
        checked(response, "open the report in " + repository);
        return issue(Json.object(response.body()));
    }

    private Cached cachedGet(URI page, Optional<String> token, String doing) throws GitHubException {
        URI key = token.isPresent() ? URI.create(page + "#signed-in") : page;
        Cached before = cache.get(key);
        HttpResponse<String> response = send(get(page, token.orElse(null), before == null ? null : before.tag()));
        if (response.statusCode() == 304 && before != null) {
            return before;
        }
        checked(response, doing);
        Cached answer = new Cached(response.headers().firstValue("etag").orElse(""), response.body(),
                next(response.headers().firstValue("link").orElse("")));
        if (!answer.tag().isBlank()) {
            cache.put(key, answer);
        }
        return answer;
    }

    private static String next(String link) {
        Matcher next = NEXT_PAGE.matcher(link);
        return next.find() ? next.group(1) : "";
    }

    private static Issue issue(Map<String, Object> issue) {
        List<String> labels = new ArrayList<>();
        if (issue.get("labels") instanceof List<?> list) {
            for (Object label : list) {
                if (label instanceof Map<?, ?> named && named.get("name") instanceof String name) {
                    labels.add(name);
                }
            }
        }
        return new Issue(Json.number(issue, "number", 0), Json.text(issue, "title"),
                URI.create(Json.text(issue, "html_url")), Json.text(Json.member(issue, "user"), "login"),
                instant(Json.text(issue, "created_at")), instant(Json.text(issue, "updated_at")),
                "open".equals(Json.text(issue, "state")), (int) Json.number(issue, "comments", 0), labels);
    }

    private static Instant instant(String text) {
        try {
            return text.isBlank() ? Instant.EPOCH : Instant.parse(text);
        } catch (DateTimeParseException notATime) {
            return Instant.EPOCH;
        }
    }

    // ---------------------------------------------------------------- requests and answers

    private HttpRequest get(URI page, String token, String tag) {
        HttpRequest.Builder request = request(page, token).GET();
        if (tag != null && !tag.isBlank()) {
            request.header("If-None-Match", tag);
        }
        return request.build();
    }

    private static HttpRequest.Builder request(URI page, String token) {
        HttpRequest.Builder request = HttpRequest.newBuilder(page)
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "IKE-Network-desktop");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return request;
    }

    private static HttpRequest form(URI page, Map<String, String> fields) {
        return HttpRequest.newBuilder(page)
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("User-Agent", "IKE-Network-desktop")
                .POST(HttpRequest.BodyPublishers.ofString(encode(fields)))
                .build();
    }

    private HttpResponse<String> send(HttpRequest request) throws GitHubException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException unreachable) {
            throw new GitHubException(GitHubException.Reason.UNREACHABLE, "GitHub cannot be reached.");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new GitHubException(GitHubException.Reason.UNREACHABLE, "Stopped before GitHub answered.");
        }
    }

    /** The JSON object of a sign-in answer, which GitHub gives with status 200 even when it refuses. */
    private static Map<String, Object> answer(HttpResponse<String> response) throws GitHubException {
        try {
            return Json.object(response.body());
        } catch (IllegalArgumentException notJson) {
            throw new GitHubException(GitHubException.Reason.REFUSED,
                    "GitHub gave an answer that is not a sign-in answer (status " + response.statusCode() + ").");
        }
    }

    /**
     * Checks a REST answer: a success passes, anything else throws in words a person can be shown.
     *
     * @param response the answer
     * @param doing    what was asked, as "read the reports in …", for the words
     * @throws GitHubException unless the answer is a success
     */
    static void checked(HttpResponse<String> response, String doing) throws GitHubException {
        int status = response.statusCode();
        if (status >= 200 && status < 300) {
            return;
        }
        var headers = response.headers();
        if (status == 401) {
            throw new GitHubException(GitHubException.Reason.SIGN_IN_REFUSED, "GitHub no longer accepts your sign-in.");
        }
        if (status == 403 || status == 429) {
            Optional<String> remaining = headers.firstValue("x-ratelimit-remaining");
            Optional<String> retryAfter = headers.firstValue("retry-after");
            if (remaining.filter("0"::equals).isPresent()) {
                Instant until = headers.firstValue("x-ratelimit-reset").map(GitHubClient::epochSeconds).orElse(null);
                throw new GitHubException(GitHubException.Reason.RATE_LIMITED,
                        "GitHub's limit on requests from here is used up.", until);
            }
            if (retryAfter.isPresent()) {
                Instant until = Instant.now().plusSeconds(Math.max(1, longOf(retryAfter.get(), 60)));
                throw new GitHubException(GitHubException.Reason.RATE_LIMITED,
                        "GitHub asks to wait before the next request.", until);
            }
        }
        String message = message(response.body());
        throw new GitHubException(GitHubException.Reason.REFUSED, switch (status) {
            case 404 -> "GitHub could not " + doing + ": it found no such repository or issue.";
            case 410 -> "GitHub could not " + doing + ": issues are turned off there.";
            default -> "GitHub could not " + doing + (message.isBlank() ? " (status " + status + ")." : ": " + message);
        });
    }

    private static Instant epochSeconds(String text) {
        long seconds = longOf(text, -1);
        return seconds < 0 ? null : Instant.ofEpochSecond(seconds);
    }

    private static long longOf(String text, long fallback) {
        try {
            return Long.parseLong(text.strip());
        } catch (NumberFormatException notANumber) {
            return fallback;
        }
    }

    private static String message(String body) {
        try {
            String message = Json.text(Json.object(body), "message");
            return message.endsWith(".") || message.isBlank() ? message : message + ".";
        } catch (IllegalArgumentException notJson) {
            return "";
        }
    }

    private static String encode(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(field -> URLEncoder.encode(field.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private static URI withSlash(URI address) {
        String text = address.toString();
        return text.endsWith("/") ? address : URI.create(text + "/");
    }
}
