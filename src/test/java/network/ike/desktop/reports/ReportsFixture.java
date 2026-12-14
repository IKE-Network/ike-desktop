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

import javafx.application.Platform;
import javafx.scene.control.MenuBar;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * An application's problem reports against a {@link LocalGitHub}, with a sign-in kept in memory, the pages it
 * opens recorded, and headless JavaFX for its windows.
 */
final class ReportsFixture implements AutoCloseable {

    final LocalGitHub github;
    final CredentialStore store;
    final GitHubSignIn signIn;
    final ProblemReports reports;
    final List<URI> opened = new CopyOnWriteArrayList<>();
    final List<String> logLines = new CopyOnWriteArrayList<>();

    ReportsFixture() throws IOException {
        this(List.of(new ReportSettings.Subject("Komet", "from:komet", "komet-report.yml",
                () -> "Komet 26.1213.1500, built 2026-12-13 15:00 UTC\nmacOS 26.6 on aarch64; Java 27.0.1.1")));
    }

    ReportsFixture(List<ReportSettings.Subject> subjects) throws IOException {
        github = new LocalGitHub();
        store = CredentialStore.inMemory("test", UUID.randomUUID().toString());
        GitHubClient client = new GitHubClient(github.api, github.web);
        signIn = new GitHubSignIn(client, "Iv1.test", store, Clock.systemUTC(), Duration.ofMillis(1));
        ReportSettings settings = ReportSettings.of("IKE-Network/ike-issues", "Iv1.test", subjects.getFirst())
                .withRecentLog(() -> List.copyOf(logLines))
                .atGitHub(github.api, github.web);
        for (ReportSettings.Subject more : subjects.subList(1, subjects.size())) {
            settings = settings.withSubject(more);
        }
        reports = new ProblemReports(subjects.getFirst().name(), "26.1213.1500", settings, opened::add,
                stage -> new MenuBar(), client, Optional.of(signIn));
        reports.usePrivacy(new PrivacyCheck("/Users/jdoe", "jdoe", List.of("Workbench.local", "Workbench")));
    }

    /** Signs a person in, as a device sign-in would have kept them. */
    void signedInAs(String login) throws IOException {
        String token = "ghu_" + login;
        github.tokens.put(token, login);
        store.write(new SignIn(login, token, null, "", null).toJson());
    }

    @Override
    public void close() {
        github.close();
    }

    /** Starts headless JavaFX, once, and keeps it running when a test closes its last window. */
    static void startFx() throws Exception {
        System.setProperty("glass.platform", "Monocle");
        System.setProperty("monocle.platform", "Headless");
        System.setProperty("prism.order", "sw");
        System.setProperty("prism.text", "t2k");
        CompletableFuture<Void> started = new CompletableFuture<>();
        try {
            Platform.startup(() -> started.complete(null));
        } catch (IllegalStateException alreadyStarted) {
            started.complete(null);
        }
        started.get(30, TimeUnit.SECONDS);
        Platform.setImplicitExit(false);
    }

    /** Runs work on the JavaFX application thread and gives its result. */
    static <T> T fx(Callable<T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(work.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.orTimeout(30, TimeUnit.SECONDS).join();
    }

    /**
     * Waits until something is true, for at most ten seconds. The condition runs on the test's thread: what it
     * reads of a window it reads through {@link #fx}.
     */
    static void eventually(BooleanSupplier condition, String what) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < until) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Not so after ten seconds: " + what);
    }
}
