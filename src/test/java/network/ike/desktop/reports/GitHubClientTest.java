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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubClientTest {

    private static final String REPOSITORY = "IKE-Network/ike-issues";

    private LocalGitHub github;
    private GitHubClient client;

    @BeforeEach
    void start() throws IOException {
        github = new LocalGitHub();
        client = new GitHubClient(github.api, github.web);
    }

    @AfterEach
    void stop() {
        github.close();
    }

    @Test
    void aDeviceCodeSaysWhatToEnterAndWhere() throws GitHubException {
        GitHubClient.DeviceCode code = client.deviceCode("Iv1.test");
        assertEquals("device-1", code.deviceCode());
        assertEquals("WDJB-MJHT", code.userCode());
        assertEquals(github.web.resolve("login/device"), code.page());
        assertEquals(Duration.ofMinutes(15), code.expiresIn());
        assertFalse(code.toString().contains("device-1"), "the device code is never shown");
        assertEquals("client_id=Iv1.test", github.requests.getFirst().body());
    }

    @Test
    void eachOfGitHubsSignInAnswersIsUnderstood() throws GitHubException {
        assertInstanceOf(GitHubClient.Waiting.class, client.token("Iv1.test", "device-1"));
        github.tokenAnswers.add("{\"error\":\"slow_down\",\"interval\":10}");
        github.tokenAnswers.add("{\"error\":\"expired_token\"}");
        github.tokenAnswers.add("{\"error\":\"access_denied\"}");
        github.tokenAnswers.add("{\"error\":\"device_flow_disabled\",\"error_description\":\"Device Flow must be explicitly enabled\"}");
        github.tokenAnswers.add("{\"access_token\":\"ghu_1\",\"expires_in\":28800,\"refresh_token\":\"ghr_1\","
                + "\"refresh_token_expires_in\":15897600,\"token_type\":\"bearer\",\"scope\":\"\"}");
        assertEquals(Duration.ofSeconds(10), ((GitHubClient.SlowDown) client.token("Iv1.test", "device-1")).interval());
        assertInstanceOf(GitHubClient.Expired.class, client.token("Iv1.test", "device-1"));
        assertInstanceOf(GitHubClient.Declined.class, client.token("Iv1.test", "device-1"));
        GitHubClient.Refused refused = (GitHubClient.Refused) client.token("Iv1.test", "device-1");
        assertEquals("device_flow_disabled", refused.error());
        assertTrue(GitHubClient.signInRefusal(refused.error(), refused.description()).contains("not turned on"));
        GitHubClient.Granted granted = (GitHubClient.Granted) client.token("Iv1.test", "device-1");
        assertEquals("ghu_1", granted.token());
        assertEquals(Duration.ofHours(8), granted.expiresIn());
        assertEquals("ghr_1", granted.refreshToken());
        assertFalse(granted.toString().contains("ghu_1"), "a token is never shown");
    }

    @Test
    void readsWhoATokenSignsInAndRefusesOneGitHubDoesNotAccept() throws GitHubException {
        github.tokens.put("ghu_1", "alice");
        assertEquals("alice", client.login("ghu_1"));
        GitHubException refused = assertThrows(GitHubException.class, () -> client.login("ghu_revoked"));
        assertEquals(GitHubException.Reason.SIGN_IN_REFUSED, refused.reason());
    }

    @Test
    void listsTheOpenIssuesWithALabelNewestFirstOverSeveralPagesWithoutPullRequests() throws GitHubException {
        Instant start = Instant.parse("2026-12-01T10:00:00Z");
        for (int i = 0; i < 5; i++) {
            github.issue("Komet report " + i, "bob", List.of("from:komet"), start.plusSeconds(i));
        }
        github.issue("Dashboard report", "bob", List.of("from:ike-dashboard"), start);
        long closed = github.issue("Closed Komet report", "bob", List.of("from:komet"), start);
        github.issueNumbered(closed).put("state", "closed");
        long pull = github.issue("A pull request", "bob", List.of("from:komet"), start);
        github.issueNumbered(pull).put("pull_request", Map.of("url", "x"));
        github.pageSize = 2;

        List<Issue> issues = client.issues(REPOSITORY, GitHubClient.IssueQuery.open("from:komet"), Optional.empty());
        assertEquals(List.of("Komet report 4", "Komet report 3", "Komet report 2", "Komet report 1", "Komet report 0"),
                issues.stream().map(Issue::title).toList());
        Issue newest = issues.getFirst();
        assertEquals("bob", newest.author());
        assertTrue(newest.open());
        assertEquals(List.of("from:komet"), newest.labels());
        assertEquals(start.plusSeconds(4), newest.opened());
        long pages = github.requests.stream().filter(request -> request.path().contains("/issues?")).count();
        assertEquals(3, pages, "five issues two to a page");
        assertTrue(github.requests.stream().noneMatch(LocalGitHub.Request::signedIn), "read without sign-in");
    }

    @Test
    void listsAtMostThreePages() throws GitHubException {
        for (int i = 0; i < 10; i++) {
            github.issue("Report " + i, "bob", List.of("from:komet"), Instant.now());
        }
        github.pageSize = 2;
        assertEquals(6, client.issues(REPOSITORY, GitHubClient.IssueQuery.open("from:komet"), Optional.empty()).size());
    }

    @Test
    void anUnchangedListIsAskedForWithItsTagAndKeptFromBefore() throws GitHubException {
        github.issue("Report", "bob", List.of("from:komet"), Instant.now());
        List<Issue> first = client.issues(REPOSITORY, GitHubClient.IssueQuery.open("from:komet"), Optional.empty());
        List<Issue> second = client.issues(REPOSITORY, GitHubClient.IssueQuery.open("from:komet"), Optional.empty());
        assertEquals(first, second);
        LocalGitHub.Request again = github.requests.getLast();
        assertTrue(again.tag() != null && !again.tag().isBlank(), "the second request sends the first answer's tag");
    }

    @Test
    void aPersonsIssuesAreReadOpenAndClosed() throws GitHubException {
        github.issue("Alice's", "alice", List.of("from:komet"), Instant.now());
        long closed = github.issue("Alice's closed", "alice", List.of("from:komet"), Instant.now());
        github.issueNumbered(closed).put("state", "closed");
        github.issue("Bob's", "bob", List.of("from:komet"), Instant.now());
        List<Issue> hers = client.issues(REPOSITORY, GitHubClient.IssueQuery.openedBy("alice"), Optional.empty());
        assertEquals(List.of("Alice's closed", "Alice's"), hers.stream().map(Issue::title).toList());
        assertFalse(hers.getFirst().open());
    }

    @Test
    void theLimitWithoutSignInSaysWhenItEnds() {
        github.unsignedLeft.set(0);
        GitHubException limited = assertThrows(GitHubException.class,
                () -> client.issues(REPOSITORY, GitHubClient.IssueQuery.open("from:komet"), Optional.empty()));
        assertEquals(GitHubException.Reason.RATE_LIMITED, limited.reason());
        assertEquals(Optional.of(Instant.ofEpochSecond(github.limitResets.get())), limited.until());
    }

    @Test
    void opensAnIssueUnderTheSignedInPersonsNameAndSendsNoLabels() throws GitHubException {
        github.tokens.put("ghu_1", "alice");
        Issue issue = client.open(REPOSITORY, "Window freezes", "### What happened\n\nIt froze.", "ghu_1");
        assertEquals("alice", issue.author());
        assertEquals("Window freezes", issue.title());
        assertEquals(List.of(), issue.labels(), "GitHub drops the labels of someone who cannot push; none are sent");
        Map<String, Object> sent = Json.object(github.requests.getLast().body());
        assertEquals(Map.of("title", "Window freezes", "body", "### What happened\n\nIt froze."), sent);
        assertEquals("### What happened\n\nIt froze.", github.issueNumbered(issue.number()).get("body"));
    }

    @Test
    void readsTheRepliesToAnIssue() throws GitHubException {
        long number = github.issue("Report", "alice", List.of("from:komet"), Instant.now());
        github.reply(number, "kec", "Fixed in 26.1214.", Instant.parse("2026-12-14T09:00:00Z"));
        List<Reply> replies = client.replies(REPOSITORY, number, Optional.empty());
        assertEquals(List.of(new Reply("kec", Instant.parse("2026-12-14T09:00:00Z"), "Fixed in 26.1214.")), replies);
        assertEquals(1, client.issue(REPOSITORY, number, Optional.empty()).replies());
    }

    @Test
    void aRepositoryThatIsNotThereIsSaidInWords() {
        GitHubException refused = assertThrows(GitHubException.class,
                () -> client.issues("nobody/nothing", GitHubClient.IssueQuery.open("x"), Optional.empty()));
        assertEquals(GitHubException.Reason.REFUSED, refused.reason());
        assertTrue(refused.getMessage().contains("found no such repository"), refused.getMessage());
    }

    @Test
    void aGitHubThatCannotBeReachedIsSaidInWords() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        GitHubClient nowhere = new GitHubClient(URI.create("http://127.0.0.1:" + closedPort + "/"),
                URI.create("http://127.0.0.1:" + closedPort + "/"));
        GitHubException unreachable = assertThrows(GitHubException.class, () -> nowhere.deviceCode("Iv1.test"));
        assertEquals(GitHubException.Reason.UNREACHABLE, unreachable.reason());
        assertEquals("GitHub cannot be reached.", unreachable.getMessage());
    }
}
