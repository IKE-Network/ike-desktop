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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A server on this computer that answers as GitHub's documentation says GitHub answers, for the parts reporting
 * a problem uses: the device sign-in, who is signed in, a repository's issues and their replies, opening an
 * issue, and the limit on requests without sign-in. It is a stand-in for GitHub at its documented protocol, not a
 * mock: the real client, its JSON and its waiting are what run against it.
 *
 * <p>As GitHub does, it drops the labels of an issue opened by someone who cannot push to the repository, answers
 * an unchanged list with 304 when asked with its tag, and gives its sign-in answers with status 200 even when it
 * refuses.
 */
final class LocalGitHub implements AutoCloseable {

    /** A request it was sent. */
    record Request(String method, String path, boolean signedIn, String tag, String body) {
    }

    private final HttpServer server;
    final URI api;
    final URI web;

    /** The answer to a request for a device code. */
    volatile String deviceCodeAnswer;
    /** The answers to a device sign-in's requests for a token, in order; none left answers "pending". */
    final Deque<String> tokenAnswers = new ConcurrentLinkedDeque<>();
    /** The answers to requests to renew a token, in order; none left refuses the renewal. */
    final Deque<String> renewAnswers = new ConcurrentLinkedDeque<>();
    /** What happens just before GitHub answers a request to renew a token, such as another application's renewal. */
    volatile Runnable beforeRenewal = () -> { };
    /** The tokens GitHub accepts, and whose they are. */
    final Map<String, String> tokens = new ConcurrentHashMap<>();
    /** The people who can push to the repository, whose issues keep their labels. */
    final Set<String> pushers = ConcurrentHashMap.newKeySet();
    /** The repository's issues, as GitHub writes them. */
    final List<Map<String, Object>> issues = new CopyOnWriteArrayList<>();
    /** The replies to each issue. */
    final Map<Long, List<Map<String, Object>>> replies = new ConcurrentHashMap<>();
    /** Every request it was sent. */
    final List<Request> requests = new CopyOnWriteArrayList<>();
    /** How many more requests it answers without sign-in before its limit is used up. */
    final AtomicInteger unsignedLeft = new AtomicInteger(Integer.MAX_VALUE);
    /** When the limit on requests without sign-in ends, in seconds from 1970. */
    final AtomicLong limitResets = new AtomicLong(Instant.now().plusSeconds(1800).getEpochSecond());
    /** How many issues a page has at most, unless the request asks for fewer. */
    volatile int pageSize = 100;

    private final AtomicLong nextNumber = new AtomicLong(1);

    LocalGitHub() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::answer);
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        api = URI.create(origin + "/api/");
        web = URI.create(origin + "/web/");
        deviceCodeAnswer = """
                {"device_code":"device-1","user_code":"WDJB-MJHT","verification_uri":"%slogin/device",\
                "expires_in":900,"interval":0}""".formatted(web);
    }

    /**
     * Adds an issue as GitHub would have it.
     *
     * @param title  its title
     * @param author who opened it
     * @param labels its labels
     * @param opened when it was opened
     * @return its number
     */
    long issue(String title, String author, List<String> labels, Instant opened) {
        long number = nextNumber.getAndIncrement();
        Map<String, Object> issue = new LinkedHashMap<>();
        issue.put("number", number);
        issue.put("title", title);
        issue.put("html_url", web + "IKE-Network/ike-issues/issues/" + number);
        issue.put("user", Map.of("login", author));
        issue.put("labels", labels.stream().map(label -> Map.of("name", label)).toList());
        issue.put("state", "open");
        issue.put("comments", 0L);
        issue.put("created_at", opened.toString());
        issue.put("updated_at", opened.toString());
        issue.put("body", "");
        issues.add(issue);
        return number;
    }

    /**
     * Adds a reply to an issue.
     *
     * @param number the issue
     * @param author who wrote it
     * @param text   what it says
     * @param when   when it was written
     */
    void reply(long number, String author, String text, Instant when) {
        replies.computeIfAbsent(number, n -> new CopyOnWriteArrayList<>())
                .add(Map.of("user", Map.of("login", author), "body", text, "created_at", when.toString()));
        for (Map<String, Object> issue : issues) {
            if (((Long) issue.get("number")) == number) {
                issue.put("comments", (long) replies.get(number).size());
            }
        }
    }

    /** @return the issue with a number, as GitHub has it */
    Map<String, Object> issueNumbered(long number) {
        return issues.stream().filter(issue -> ((Long) issue.get("number")) == number).findFirst().orElseThrow();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    // ---------------------------------------------------------------- answering

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getRawQuery();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            String token = authorization != null && authorization.startsWith("Bearer ")
                    ? authorization.substring("Bearer ".length()) : null;
            requests.add(new Request(method, path + (query == null ? "" : "?" + query), token != null,
                    exchange.getRequestHeaders().getFirst("If-None-Match"), body));

            if (path.equals("/web/login/device/code") && method.equals("POST")) {
                send(exchange, 200, deviceCodeAnswer, Map.of());
                return;
            }
            if (path.equals("/web/login/oauth/access_token") && method.equals("POST")) {
                Map<String, String> form = form(body);
                String answer = switch (form.getOrDefault("grant_type", "")) {
                    case "urn:ietf:params:oauth:grant-type:device_code" -> {
                        String next = tokenAnswers.poll();
                        yield next == null ? "{\"error\":\"authorization_pending\"}" : next;
                    }
                    case "refresh_token" -> {
                        beforeRenewal.run();
                        String next = renewAnswers.poll();
                        yield next == null ? "{\"error\":\"bad_refresh_token\",\"error_description\":\"The refresh token passed is incorrect or expired.\"}" : next;
                    }
                    default -> "{\"error\":\"unsupported_grant_type\"}";
                };
                send(exchange, 200, answer, Map.of());
                return;
            }
            if (!path.startsWith("/api/")) {
                send(exchange, 404, "{\"message\":\"Not Found\"}", Map.of());
                return;
            }
            String login = token == null ? null : tokens.get(token);
            if (token != null && login == null) {
                send(exchange, 401, "{\"message\":\"Bad credentials\"}", Map.of());
                return;
            }
            if (token == null && unsignedLeft.decrementAndGet() < 0) {
                send(exchange, 403, "{\"message\":\"API rate limit exceeded for 127.0.0.1.\"}", Map.of(
                        "x-ratelimit-limit", "60", "x-ratelimit-remaining", "0",
                        "x-ratelimit-reset", Long.toString(limitResets.get())));
                return;
            }
            String rest = path.substring("/api/".length());
            if (rest.equals("user")) {
                if (login == null) {
                    send(exchange, 401, "{\"message\":\"Requires authentication\"}", Map.of());
                } else {
                    send(exchange, 200, Json.write(Map.of("login", login)), Map.of());
                }
                return;
            }
            String issuesPath = "repos/IKE-Network/ike-issues/issues";
            if (rest.equals(issuesPath) && method.equals("GET")) {
                list(exchange, query);
                return;
            }
            if (rest.equals(issuesPath) && method.equals("POST")) {
                if (login == null) {
                    send(exchange, 401, "{\"message\":\"Requires authentication\"}", Map.of());
                    return;
                }
                Map<String, Object> sent = Json.object(body);
                @SuppressWarnings("unchecked")
                List<String> labels = pushers.contains(login) && sent.get("labels") instanceof List<?> named
                        ? (List<String>) named : List.of();
                long number = issue(Json.text(sent, "title"), login, labels, Instant.now());
                Map<String, Object> issue = issueNumbered(number);
                issue.put("body", Json.text(sent, "body"));
                send(exchange, 201, Json.write(issue), Map.of());
                return;
            }
            if (rest.startsWith(issuesPath + "/") && rest.endsWith("/comments")) {
                long number = Long.parseLong(rest.substring(issuesPath.length() + 1, rest.length() - "/comments".length()));
                send(exchange, 200, Json.write(replies.getOrDefault(number, List.of())), Map.of());
                return;
            }
            if (rest.startsWith(issuesPath + "/")) {
                long number = Long.parseLong(rest.substring(issuesPath.length() + 1));
                send(exchange, 200, Json.write(issueNumbered(number)), Map.of());
                return;
            }
            send(exchange, 404, "{\"message\":\"Not Found\"}", Map.of());
        } catch (RuntimeException fault) {
            fault.printStackTrace();
            throw fault;
        }
    }

    private void list(HttpExchange exchange, String query) throws IOException {
        Map<String, String> parameters = form(query == null ? "" : query);
        List<String> labels = parameters.containsKey("labels") ? List.of(parameters.get("labels").split(",")) : List.of();
        String state = parameters.getOrDefault("state", "open");
        String creator = parameters.getOrDefault("creator", "");
        int perPage = Math.min(pageSize, Integer.parseInt(parameters.getOrDefault("per_page", "30")));
        int page = Integer.parseInt(parameters.getOrDefault("page", "1"));
        List<Map<String, Object>> matching = new ArrayList<>();
        for (Map<String, Object> issue : issues) {
            @SuppressWarnings("unchecked")
            List<String> has = ((List<Map<String, Object>>) issue.get("labels")).stream()
                    .map(label -> (String) label.get("name")).toList();
            boolean stateMatches = state.equals("all") || state.equals(issue.get("state"));
            @SuppressWarnings("unchecked")
            String author = (String) ((Map<String, Object>) issue.get("user")).get("login");
            if (has.containsAll(labels) && stateMatches && (creator.isEmpty() || creator.equalsIgnoreCase(author))) {
                matching.add(issue);
            }
        }
        Collections.reverse(matching);
        int from = Math.min(matching.size(), (page - 1) * perPage);
        int to = Math.min(matching.size(), from + perPage);
        String body = Json.write(new ArrayList<>(matching.subList(from, to)));
        String tag = "\"" + Integer.toHexString(body.hashCode()) + "\"";
        if (tag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
            exchange.getResponseHeaders().add("ETag", tag);
            exchange.sendResponseHeaders(304, -1);
            return;
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("ETag", tag);
        if (to < matching.size()) {
            String next = api + "repos/IKE-Network/ike-issues/issues?" + query.replaceAll("&?page=\\d+", "")
                    + "&page=" + (page + 1);
            headers.put("Link", "<" + next + ">; rel=\"next\"");
        }
        send(exchange, 200, body, headers);
    }

    private static Map<String, String> form(String text) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String pair : text.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String key = URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8);
            String value = equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            fields.put(key, value);
        }
        return fields;
    }

    private static void send(HttpExchange exchange, int status, String body, Map<String, String> headers)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        headers.forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
