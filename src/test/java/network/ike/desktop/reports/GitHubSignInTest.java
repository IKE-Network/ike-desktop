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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubSignInTest {

    private static final String GRANTED = "{\"access_token\":\"%s\",\"expires_in\":28800,\"refresh_token\":\"%s\","
            + "\"refresh_token_expires_in\":15897600,\"token_type\":\"bearer\",\"scope\":\"\"}";

    private LocalGitHub github;
    private CredentialStore store;
    private GitHubSignIn signIn;

    @BeforeEach
    void start() throws IOException {
        github = new LocalGitHub();
        store = CredentialStore.inMemory("test", UUID.randomUUID().toString());
        signIn = signIn(Clock.systemUTC());
    }

    private GitHubSignIn signIn(Clock clock) {
        return new GitHubSignIn(new GitHubClient(github.api, github.web), "Iv1.test", store, clock, Duration.ofMillis(1));
    }

    @AfterEach
    void stop() {
        github.close();
    }

    /** What a device sign-in told, in order. */
    private static final class Heard implements GitHubSignIn.DeviceFlow.Listener {
        final CompletableFuture<GitHubClient.DeviceCode> code = new CompletableFuture<>();
        final CompletableFuture<String> outcome = new CompletableFuture<>();

        @Override
        public void code(GitHubClient.DeviceCode given) {
            code.complete(given);
        }

        @Override
        public void signedIn(String login) {
            outcome.complete("signed in as " + login);
        }

        @Override
        public void ended(GitHubSignIn.DeviceFlow.Ending ending, String message) {
            outcome.complete(ending + ": " + message);
        }

        String outcome() throws Exception {
            return outcome.get(20, TimeUnit.SECONDS);
        }
    }

    @Test
    void aDeviceSignInWaitsSlowsDownWhenToldAndKeepsTheSignIn() throws Exception {
        github.tokenAnswers.add("{\"error\":\"authorization_pending\"}");
        github.tokenAnswers.add("{\"error\":\"slow_down\",\"interval\":0}");
        github.tokenAnswers.add(GRANTED.formatted("ghu_alice", "ghr_alice"));
        github.tokens.put("ghu_alice", "alice");
        AtomicInteger changes = new AtomicInteger();
        signIn.addListener(changes::incrementAndGet);
        Heard heard = new Heard();
        signIn.signIn(heard);
        assertEquals("WDJB-MJHT", heard.code.get(20, TimeUnit.SECONDS).userCode());
        assertEquals("signed in as alice", heard.outcome());
        assertEquals(Optional.of("alice"), signIn.login());
        SignIn kept = SignIn.fromJson(store.read().orElseThrow());
        assertEquals("ghu_alice", kept.token());
        assertEquals("ghr_alice", kept.refreshToken());
        assertTrue(kept.tokenExpires().isAfter(Instant.now().plus(Duration.ofHours(7))));
        assertEquals(1, changes.get());
        assertFalse(kept.toString().contains("ghu_alice"));
    }

    @Test
    void aDeclinedSignInKeepsNothing() throws Exception {
        github.tokenAnswers.add("{\"error\":\"access_denied\"}");
        Heard heard = new Heard();
        signIn.signIn(heard);
        assertEquals("DECLINED: You declined on GitHub. Nothing was kept.", heard.outcome());
        assertEquals(Optional.empty(), store.read());
    }

    @Test
    void anExpiredCodeEndsTheSignIn() throws Exception {
        github.tokenAnswers.add("{\"error\":\"expired_token\"}");
        Heard heard = new Heard();
        signIn.signIn(heard);
        assertEquals("EXPIRED: The code has expired.", heard.outcome());
    }

    @Test
    void aGitHubAppWithoutDeviceSignInIsSaidInWords() throws Exception {
        github.tokenAnswers.add("{\"error\":\"device_flow_disabled\"}");
        Heard heard = new Heard();
        signIn.signIn(heard);
        assertTrue(heard.outcome().startsWith("REFUSED: Signing in with a code is not turned on"));
    }

    @Test
    void aCancelledSignInEndsAsCancelled() throws Exception {
        GitHubSignIn slow = new GitHubSignIn(new GitHubClient(github.api, github.web), "Iv1.test", store,
                Clock.systemUTC(), Duration.ofMillis(200));
        github.deviceCodeAnswer = github.deviceCodeAnswer.replace("\"interval\":0", "\"interval\":5");
        Heard heard = new Heard();
        GitHubSignIn.DeviceFlow flow = slow.signIn(heard);
        heard.code.get(20, TimeUnit.SECONDS);
        flow.cancel();
        assertEquals("CANCELLED: The sign-in was cancelled.", heard.outcome());
    }

    @Test
    void anUnreachableGitHubEndsTheSignInAtOnce() throws Exception {
        github.close();
        Heard heard = new Heard();
        signIn.signIn(heard);
        assertEquals("UNREACHABLE: GitHub cannot be reached.", heard.outcome());
    }

    @Test
    void aTokenAboutToExpireIsRenewedFirstAndTheRenewalIsKept() throws Exception {
        Instant now = Instant.parse("2026-12-13T12:00:00Z");
        store.write(new SignIn("alice", "ghu_old", now.plusSeconds(60), "ghr_old", now.plus(Duration.ofDays(30))).toJson());
        github.renewAnswers.add(GRANTED.formatted("ghu_new", "ghr_new"));
        github.tokens.put("ghu_new", "alice");
        GitHubSignIn atNoon = signIn(Clock.fixed(now, ZoneOffset.UTC));
        assertEquals("alice", atNoon.withToken(token -> new GitHubClient(github.api, github.web).login(token)));
        SignIn kept = SignIn.fromJson(store.read().orElseThrow());
        assertEquals("ghu_new", kept.token());
        assertEquals("ghr_new", kept.refreshToken());
        assertTrue(github.requests.stream().anyMatch(request -> request.body().contains("grant_type=refresh_token")
                && !request.body().contains("client_secret")), "renewed without a client secret");
    }

    @Test
    void aRenewalGitHubRefusesForgetsTheSignIn() throws Exception {
        Instant now = Instant.parse("2026-12-13T12:00:00Z");
        store.write(new SignIn("alice", "ghu_old", now.minusSeconds(1), "ghr_old", now.plus(Duration.ofDays(1))).toJson());
        GitHubSignIn atNoon = signIn(Clock.fixed(now, ZoneOffset.UTC));
        GitHubException refused = assertThrows(GitHubException.class, () -> atNoon.withToken(token -> token));
        assertEquals(GitHubException.Reason.SIGN_IN_REFUSED, refused.reason());
        assertEquals(Optional.empty(), store.read());
    }

    @Test
    void aRenewalRefusedBecauseAnotherApplicationRenewedFirstUsesTheOneItStored() throws Exception {
        Instant now = Instant.parse("2026-12-13T12:00:00Z");
        SignIn stale = new SignIn("alice", "ghu_old", now.minusSeconds(1), "ghr_old", now.plus(Duration.ofDays(1)));
        store.write(stale.toJson());
        // The other application renews between this one's read and its renewal: GitHub then refuses the old
        // renewing token, and the store has the other's new sign-in.
        SignIn renewedElsewhere = new SignIn("alice", "ghu_other", now.plus(Duration.ofHours(8)), "ghr_other", null);
        github.beforeRenewal = () -> {
            try {
                store.write(renewedElsewhere.toJson());
            } catch (IOException unwritable) {
                throw new IllegalStateException(unwritable);
            }
        };
        GitHubSignIn second = signIn(Clock.fixed(now, ZoneOffset.UTC));
        assertEquals("ghu_other", second.withToken(token -> token));
    }

    @Test
    void aSignInGitHubNoLongerAcceptsIsForgottenWhenACallIsRefused() throws Exception {
        store.write(new SignIn("alice", "ghu_revoked", null, "", null).toJson());
        GitHubException refused = assertThrows(GitHubException.class,
                () -> signIn.withToken(token -> new GitHubClient(github.api, github.web).login(token)));
        assertEquals(GitHubException.Reason.SIGN_IN_REFUSED, refused.reason());
        assertEquals(Optional.empty(), signIn.current());
    }

    @Test
    void withNobodySignedInACallSaysSo() {
        GitHubException refused = assertThrows(GitHubException.class, () -> signIn.withToken(token -> token));
        assertEquals(GitHubException.Reason.NOT_SIGNED_IN, refused.reason());
    }

    @Test
    void signingOutRemovesTheSignInAndTellsTheListeners() throws Exception {
        store.write(new SignIn("alice", "ghu_1", null, "", null).toJson());
        AtomicInteger changes = new AtomicInteger();
        signIn.addListener(changes::incrementAndGet);
        signIn.signOut();
        assertEquals(Optional.empty(), signIn.login());
        assertEquals(1, changes.get());
        assertEquals(List.of(), github.requests, "signing out asks nothing of GitHub");
    }

    @Test
    void aSignInIsKeptAsTextThatReadsBack() {
        SignIn signIn = new SignIn("alice", "ghu_1", Instant.parse("2026-12-13T20:00:00Z"), "ghr_1", null);
        assertEquals(signIn, SignIn.fromJson(signIn.toJson()));
        assertThrows(IllegalArgumentException.class, () -> SignIn.fromJson("{\"login\":\"alice\"}"));
    }
}
