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
import network.ike.desktop.BuildInfo;
import network.ike.desktop.DesktopApp;
import network.ike.desktop.StandardMenus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProblemReportsTest {

    private static final Instant MONDAY = Instant.parse("2026-12-07T10:00:00Z");

    private ReportsFixture fixture;

    @AfterEach
    void stop() {
        if (fixture != null) {
            fixture.close();
        }
        ProblemReports.forgetAll();
        System.clearProperty(ReportSettings.REPOSITORY_PROPERTY);
        System.clearProperty(ReportSettings.CLIENT_ID_PROPERTY);
    }

    @Test
    void theOpenReportsOfEveryApplicationAreListedThePersonsOwnFirst() throws Exception {
        fixture = new ReportsFixture(List.of(
                new ReportSettings.Subject("IKE Dashboard", "from:ike-dashboard", "ike-dashboard-report.yml", () -> ""),
                new ReportSettings.Subject("Komet", "from:komet", "komet-report.yml", () -> "")));
        fixture.github.issue("Alice's Komet report", "alice", List.of("from:komet"), MONDAY);
        fixture.github.issue("Bob's Dashboard report", "bob", List.of("from:ike-dashboard"), MONDAY.plusSeconds(60));
        fixture.github.issue("Bob's Komet report", "bob", List.of("from:komet"), MONDAY.plusSeconds(120));
        fixture.github.issue("Not from an application", "bob", List.of("bug"), MONDAY.plusSeconds(180));
        fixture.signedInAs("alice");

        ProblemReports.ReportList list = fixture.reports.openReports(false);
        assertEquals(List.of("Alice's Komet report", "Bob's Komet report", "Bob's Dashboard report"),
                list.issues().stream().map(Issue::title).toList());
        assertTrue(list.yours(list.issues().getFirst()));
        assertFalse(list.yours(list.issues().get(1)));
        assertEquals(Optional.of("alice"), list.login());
        assertTrue(fixture.github.requests.stream().allMatch(LocalGitHub.Request::signedIn),
                "signed in, reads use the person's token for GitHub's higher limit");
    }

    @Test
    void aListReadAMomentAgoIsGivenAgainUnlessAskedForFresh() throws Exception {
        fixture = new ReportsFixture();
        fixture.github.issue("Report", "bob", List.of("from:komet"), MONDAY);
        ProblemReports.ReportList first = fixture.reports.openReports(false);
        int asked = fixture.github.requests.size();
        assertSame(first, fixture.reports.openReports(false));
        assertEquals(asked, fixture.github.requests.size());
        fixture.reports.openReports(true);
        assertEquals(asked + 1, fixture.github.requests.size());
    }

    @Test
    void nobodySignedInReadsWithoutAToken() throws Exception {
        fixture = new ReportsFixture();
        fixture.github.issue("Report", "bob", List.of("from:komet"), MONDAY);
        ProblemReports.ReportList list = fixture.reports.openReports(false);
        assertEquals(1, list.issues().size());
        assertFalse(list.yours(list.issues().getFirst()));
        assertTrue(fixture.github.requests.stream().noneMatch(LocalGitHub.Request::signedIn));
    }

    @Test
    void aSignInGitHubNoLongerAcceptsIsForgottenAndTheListIsReadWithoutIt() throws Exception {
        fixture = new ReportsFixture();
        fixture.github.issue("Report", "bob", List.of("from:komet"), MONDAY);
        fixture.store.write(new SignIn("alice", "ghu_revoked", null, "", null).toJson());
        assertEquals(1, fixture.reports.openReports(true).issues().size());
        assertEquals(Optional.empty(), fixture.reports.login());
    }

    @Test
    void aSentReportIsOpenedUnderThePersonsNameAndTheListIsReadAgainAfterIt() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("alice");
        fixture.reports.openReports(false);
        Issue sent = fixture.reports.send("Window freezes", "### What happened\n\nIt froze.");
        assertEquals("alice", sent.author());
        assertTrue(fixture.reports.lastList().isEmpty(), "the list is read again after a report is sent");
    }

    @Test
    void sendingWithNobodySignedInSaysSo() throws Exception {
        fixture = new ReportsFixture();
        GitHubException refused = assertThrows(GitHubException.class, () -> fixture.reports.send("t", "b"));
        assertEquals(GitHubException.Reason.NOT_SIGNED_IN, refused.reason());
    }

    @Test
    void aPersonsReportsComeWithTheirNewestReplies() throws Exception {
        fixture = new ReportsFixture();
        long answered = fixture.github.issue("Window freezes", "alice", List.of("from:komet"), MONDAY);
        for (int i = 1; i <= 12; i++) {
            fixture.github.reply(answered, "kec", "Reply " + i, MONDAY.plusSeconds(i));
        }
        long closed = fixture.github.issue("Search is slow", "alice", List.of("from:komet", "bug"), MONDAY.plusSeconds(60));
        fixture.github.issueNumbered(closed).put("state", "closed");
        fixture.github.issue("An issue not from Komet", "alice", List.of("tooling"), MONDAY);
        fixture.github.issue("Bob's", "bob", List.of("from:komet"), MONDAY);

        List<ProblemReports.WithReplies> hers = fixture.reports.reportsBy("alice", 20, 10);
        assertEquals(List.of("Search is slow", "Window freezes"), hers.stream().map(r -> r.issue().title()).toList());
        assertFalse(hers.getFirst().issue().open());
        ProblemReports.WithReplies withReplies = hers.get(1);
        assertEquals(10, withReplies.replies().size());
        assertEquals(2, withReplies.more());
        assertEquals("Reply 3", withReplies.replies().getFirst().text());
        assertEquals("Reply 12", withReplies.replies().getLast().text());
    }

    @Test
    void theAboutSectionSaysWhereTheReportWasSentFromAndHidesHomeFoldersAndTheComputersName() throws Exception {
        fixture = new ReportsFixture(List.of(new ReportSettings.Subject("Komet", "from:komet", "komet-report.yml",
                () -> "Komet 26.1213.1500\nOpened /Users/jdoe/Solor/kb on Workbench.local")));
        assertEquals("Komet 26.1213.1500\nOpened ~/Solor/kb on this computer\n\nSent from Komet 26.1213.1500.",
                fixture.reports.about(fixture.reports.settings().subject("")));
        fixture.logLines.add("WARN Could not read /Users/jdoe/x");
        assertEquals("WARN Could not read ~/x", fixture.reports.recentLog());
    }

    @Test
    void anAssistantFindsTheReportsOfAnApplicationWhoseHelpMenuOffersThemBeforeAnyoneChoseAnItem() throws Exception {
        ProblemReports.forgetAll();
        ReportsFixture.startFx();
        ReportSettings settings = ReportSettings.of(ReportSettings.IKE_ISSUES, "",
                new ReportSettings.Subject("Example App", "from:example", "example-report.yml", () -> ""));
        DesktopApp app = DesktopApp.of("Example App", BuildInfo.UNRECORDED).withProblemReports(settings);
        assertTrue(ProblemReports.running().isEmpty(), "nothing has said how to make them");
        ReportsFixture.fx(() -> StandardMenus.menuBar(null, app).unlisted().build());
        ProblemReports running = ProblemReports.running().orElseThrow();
        assertEquals("Example App", running.application());
        assertSame(running, StandardMenus.problemReports(app), "the menu items use the same ones");
    }

    @Test
    void aTrialSendsTheReportsElsewhereThroughAnotherGitHubApp() {
        System.setProperty(ReportSettings.REPOSITORY_PROPERTY, "IKE-Network/ike-issues-trial");
        System.setProperty(ReportSettings.CLIENT_ID_PROPERTY, "Iv1.trial");
        ReportSettings settings = ReportSettings.of(ReportSettings.IKE_ISSUES, "",
                new ReportSettings.Subject("Komet", "from:komet", "komet-report.yml", () -> ""));
        ProblemReports reports = ProblemReports.of("Komet", "1", settings, page -> { }, stage -> new MenuBar());
        assertEquals("IKE-Network/ike-issues-trial", reports.settings().repository());
        assertEquals(Optional.of("Iv1.trial"), reports.settings().clientId());
        assertTrue(reports.signIn().isPresent());
        assertSame(reports, ProblemReports.running().orElseThrow());
        assertSame(reports, ProblemReports.of("Komet", "1", settings, page -> { }, stage -> new MenuBar()));
    }

    @Test
    void anApplicationWithNoGitHubAppHasNoSignIn() {
        ReportSettings settings = ReportSettings.of(ReportSettings.IKE_ISSUES, " ",
                new ReportSettings.Subject("Komet", "from:komet", "komet-report.yml", () -> ""));
        ProblemReports reports = ProblemReports.of("Komet", "1", settings, page -> { }, stage -> new MenuBar());
        assertTrue(reports.signIn().isEmpty());
        assertEquals(URI.create("https://github.com/"), reports.github().web());
    }

    @Test
    void aDraftStartsEmptyAboutTheApplicationItIsReportedFrom() throws IOException {
        fixture = new ReportsFixture();
        assertEquals("Komet", fixture.reports.settings().subject(ReportDraft.empty().subject()).name());
    }
}
