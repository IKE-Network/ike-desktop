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

import javafx.scene.control.MenuBar;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * An application's problem reports: the Report a Problem window, the Reported Problems window, the sign-in to
 * GitHub they share, and the reading and sending behind them. One for each application, made when its menus
 * are first built; {@link #running()} gives it to code of the application's own, such as an assistant that
 * drafts a report.
 *
 * <p>Reading needs no sign-in, since the repository is public. Signed in, reads use the person's token, for
 * GitHub's higher limit, and the person's own reports can be marked.
 */
public final class ProblemReports {

    /** How long a list read from GitHub is shown before it is read again. */
    static final Duration KEEP_LIST = Duration.ofMinutes(5);

    private static final Map<String, ProblemReports> BY_APPLICATION = new ConcurrentHashMap<>();
    private static volatile ProblemReports first;
    private static volatile Supplier<ProblemReports> toMake;

    private final String application;
    private final String version;
    private final ReportSettings settings;
    private final Consumer<URI> open;
    private final Function<Stage, MenuBar> menuBar;
    private final GitHubClient github;
    private final Optional<GitHubSignIn> signIn;
    private volatile PrivacyCheck privacy;
    private volatile ReportList lastList;

    /**
     * The open reports of the application, as last read.
     *
     * @param issues the reports, the person's own first, then newest first
     * @param readAt when they were read
     * @param login  the GitHub name of the person signed in when they were read, if anyone was
     */
    public record ReportList(List<Issue> issues, Instant readAt, Optional<String> login) {

        /**
         * Checks the values.
         *
         * @param issues the reports
         * @param readAt when
         * @param login  who was signed in
         */
        public ReportList {
            issues = List.copyOf(issues);
            Objects.requireNonNull(readAt, "readAt");
            Objects.requireNonNull(login, "login");
        }

        /**
         * Whether a report is the person's own.
         *
         * @param issue the report
         * @return whether the person signed in opened it
         */
        public boolean yours(Issue issue) {
            return login.filter(name -> name.equalsIgnoreCase(issue.author())).isPresent();
        }
    }

    /**
     * A report of the person's, with the replies to it.
     *
     * @param issue   the report
     * @param replies the newest replies, oldest of them first
     * @param more    how many older replies are left out
     */
    public record WithReplies(Issue issue, List<Reply> replies, int more) {

        /**
         * Checks the values.
         *
         * @param issue   the report
         * @param replies the replies
         * @param more    how many are left out
         */
        public WithReplies {
            Objects.requireNonNull(issue, "issue");
            replies = List.copyOf(replies);
        }
    }

    /**
     * The problem reports of an application: made once, the first time it is asked for.
     *
     * @param application the application's name
     * @param version     its version, or blank for a development version
     * @param settings    where its reports go
     * @param open        how it opens a page in a browser
     * @param menuBar     the menu bar of a window of the application's, for the reports' windows
     * @return its problem reports
     */
    public static ProblemReports of(String application, String version, ReportSettings settings, Consumer<URI> open,
                                    Function<Stage, MenuBar> menuBar) {
        ProblemReports reports = BY_APPLICATION.computeIfAbsent(application, name -> {
            ReportSettings inThisRun = settings.inThisRun();
            GitHubClient github = new GitHubClient(inThisRun.api(), inThisRun.web());
            return new ProblemReports(name, version, inThisRun, open, menuBar, github,
                    inThisRun.clientId().map(clientId -> GitHubSignIn.forThisComputer(github, clientId)));
        });
        if (first == null) {
            first = reports;
        }
        return reports;
    }

    /**
     * Says how the running application's problem reports are made, without making them yet, so that a part of the
     * application that asks for them before the person has chosen Report a Problem… or Reported Problems, an
     * assistant's tool for one, still finds them. The first application to say so is the running one.
     *
     * @param make makes the application's problem reports, through {@link #of}
     */
    public static synchronized void offer(Supplier<ProblemReports> make) {
        Objects.requireNonNull(make, "make");
        if (toMake == null) {
            toMake = make;
        }
    }

    /**
     * The problem reports of the application that is running: the first that were made, or else made now, as the
     * application {@linkplain #offer said}.
     *
     * @return them, or empty when the application has none
     */
    public static Optional<ProblemReports> running() {
        Supplier<ProblemReports> make = toMake;
        if (first == null && make != null) {
            make.get();
        }
        return Optional.ofNullable(first);
    }

    /**
     * Problem reports made directly, for a test.
     *
     * @param application the application's name
     * @param version     its version
     * @param settings    where reports go
     * @param open        how it opens a page
     * @param menuBar     a window's menu bar
     * @param github      the client of GitHub
     * @param signIn      the sign-in, if there is a GitHub app to sign in through
     */
    ProblemReports(String application, String version, ReportSettings settings, Consumer<URI> open,
                   Function<Stage, MenuBar> menuBar, GitHubClient github, Optional<GitHubSignIn> signIn) {
        this.application = Objects.requireNonNull(application, "application");
        this.version = Objects.requireNonNull(version, "version");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.open = Objects.requireNonNull(open, "open");
        this.menuBar = Objects.requireNonNull(menuBar, "menuBar");
        this.github = Objects.requireNonNull(github, "github");
        this.signIn = Objects.requireNonNull(signIn, "signIn");
    }

    /** @return the application's name */
    public String application() {
        return application;
    }

    /** @return the application's version, or blank for a development version */
    public String version() {
        return version;
    }

    /** @return where its reports go, as this run uses them */
    public ReportSettings settings() {
        return settings;
    }

    /** @return the sign-in to GitHub, when the application has a GitHub app to sign in through */
    public Optional<GitHubSignIn> signIn() {
        return signIn;
    }

    /** @return the GitHub name of the person signed in here, if anyone is */
    public Optional<String> login() {
        return signIn.flatMap(GitHubSignIn::login);
    }

    /** @return the client of GitHub */
    GitHubClient github() {
        return github;
    }

    /**
     * Opens a page in the browser.
     *
     * @param page the page
     */
    void open(URI page) {
        open.accept(page);
    }

    /**
     * The menu bar for a window of the reports.
     *
     * @param stage the window
     * @return its menu bar
     */
    MenuBar menuBar(Stage stage) {
        return menuBar.apply(stage);
    }

    /** @return the check of what a report must not make public, for the person on this computer */
    PrivacyCheck privacy() {
        PrivacyCheck check = privacy;
        if (check == null) {
            check = PrivacyCheck.forThisComputer();
            privacy = check;
        }
        return check;
    }

    /**
     * Uses a given privacy check, for a test.
     *
     * @param check the check
     */
    void usePrivacy(PrivacyCheck check) {
        privacy = check;
    }

    // ---------------------------------------------------------------- the windows

    /**
     * Opens the Report a Problem window, filled in with a draft. Nothing is sent until the person sends it. Call on
     * the JavaFX application thread.
     *
     * @param owner the window it is opened from; may be {@code null}
     * @param draft what is written so far
     * @return the window
     */
    public Stage showForm(Window owner, ReportDraft draft) {
        return ReportWindow.show(this, owner, draft);
    }

    /**
     * Opens the Reported Problems window, or brings it to the front. Call on the JavaFX application thread.
     *
     * @param owner the window it is opened from; may be {@code null}
     * @return the window
     */
    public Stage showList(Window owner) {
        return ReportedProblemsWindow.show(this, owner);
    }

    // ---------------------------------------------------------------- what a report says

    /**
     * What a report about a subject says about it, with the line that says where it was sent from, checked for
     * what must not be public.
     *
     * @param subject the application the report is about
     * @return the About section's text
     */
    public String about(ReportSettings.Subject subject) {
        String facts;
        try {
            facts = subject.facts().get();
        } catch (RuntimeException unreadable) {
            facts = "";
        }
        return privacy().scrubbed(ReportText.about(facts == null ? "" : facts,
                ReportText.sentFrom(application, version, subject.name())));
    }

    /** @return the warnings and errors the application logged in this run, checked for what must not be public */
    public String recentLog() {
        List<String> lines;
        try {
            lines = settings.recentLog().get();
        } catch (RuntimeException unreadable) {
            lines = List.of();
        }
        return lines == null ? "" : privacy().scrubbed(String.join("\n", lines));
    }

    // ---------------------------------------------------------------- reading and sending

    /**
     * Sends a report under the name of the person signed in.
     *
     * @param title the title
     * @param body  the text
     * @return the issue GitHub opened
     * @throws GitHubException when nobody is signed in, GitHub refuses, or it cannot be reached
     */
    public Issue send(String title, String body) throws GitHubException {
        GitHubSignIn signedIn = signIn.orElseThrow(() -> new GitHubException(GitHubException.Reason.NOT_SIGNED_IN,
                "This application has no GitHub app to sign in through."));
        Issue issue = signedIn.withToken(token -> github.open(settings.repository(), title, body, token));
        lastList = null;
        return issue;
    }

    /**
     * The open reports from every application a report can be about, the person's own first, then newest
     * first. A list read in the last five minutes is given again without asking GitHub, unless asked for fresh.
     *
     * @param fresh whether to read it again even if it was read a moment ago
     * @return the list
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public ReportList openReports(boolean fresh) throws GitHubException {
        ReportList last = lastList;
        Optional<String> login = login();
        if (!fresh && last != null && last.login().equals(login)
                && last.readAt().plus(KEEP_LIST).isAfter(Instant.now())) {
            return last;
        }
        Map<Long, Issue> issues = new LinkedHashMap<>();
        for (ReportSettings.Subject subject : settings.subjects()) {
            for (Issue issue : read(token -> github.issues(settings.repository(),
                    GitHubClient.IssueQuery.open(subject.label()), token))) {
                issues.putIfAbsent(issue.number(), issue);
            }
        }
        List<Issue> sorted = new ArrayList<>(issues.values());
        ReportList unsorted = new ReportList(List.of(), Instant.now(), login);
        sorted.sort(Comparator.comparing((Issue issue) -> !unsorted.yours(issue))
                .thenComparing(Issue::opened, Comparator.reverseOrder()));
        ReportList list = new ReportList(sorted, Instant.now(), login);
        lastList = list;
        return list;
    }

    /** @return the list as last read, if it has been read */
    public Optional<ReportList> lastList() {
        return Optional.ofNullable(lastList);
    }

    /**
     * A person's reports, open or closed, newest first, with the newest replies to each: what an assistant reads
     * to answer "what happened to my report?". Only reports carrying the label of an application a report can be
     * about are given.
     *
     * @param login      the person's GitHub name
     * @param maxReports the most reports to give
     * @param maxReplies the most replies of each to give, the newest
     * @return the reports
     * @throws GitHubException when GitHub refuses or cannot be reached
     */
    public List<WithReplies> reportsBy(String login, int maxReports, int maxReplies) throws GitHubException {
        List<String> labels = settings.subjects().stream().map(ReportSettings.Subject::label).toList();
        List<Issue> theirs = read(token -> github.issues(settings.repository(),
                GitHubClient.IssueQuery.openedBy(login), token)).stream()
                .filter(issue -> issue.labels().stream().anyMatch(labels::contains))
                .limit(maxReports)
                .toList();
        List<WithReplies> reports = new ArrayList<>();
        for (Issue issue : theirs) {
            List<Reply> replies = issue.replies() == 0 ? List.of()
                    : read(token -> github.replies(settings.repository(), issue.number(), token));
            int more = Math.max(0, replies.size() - maxReplies);
            reports.add(new WithReplies(issue, replies.subList(more, replies.size()), more));
        }
        return reports;
    }

    /** A read from GitHub, with a token or without. */
    @FunctionalInterface
    private interface Read<T> {
        T call(Optional<String> token) throws GitHubException;
    }

    /**
     * Reads with the person's token when someone is signed in, for GitHub's higher limit, and without one when
     * nobody is or GitHub no longer accepts the sign-in.
     */
    private <T> T read(Read<T> call) throws GitHubException {
        if (signIn.isPresent() && signIn.get().current().isPresent()) {
            try {
                return signIn.get().withToken(token -> call.call(Optional.of(token)));
            } catch (GitHubException refused) {
                if (refused.reason() != GitHubException.Reason.SIGN_IN_REFUSED
                        && refused.reason() != GitHubException.Reason.NOT_SIGNED_IN) {
                    throw refused;
                }
            }
        }
        return call.call(Optional.empty());
    }

    /**
     * Forgets the problem reports made so far, for a test.
     */
    static void forgetAll() {
        BY_APPLICATION.clear();
        first = null;
        toMake = null;
    }
}
