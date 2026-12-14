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

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static network.ike.desktop.reports.ReportsFixture.eventually;
import static network.ike.desktop.reports.ReportsFixture.fx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Report a Problem window, in headless JavaFX, sending to a {@link LocalGitHub}. */
class ReportWindowTest {

    private ReportsFixture fixture;
    private Stage stage;

    @BeforeAll
    static void startFx() throws Exception {
        ReportsFixture.startFx();
    }

    @AfterEach
    void stop() {
        if (stage != null) {
            fx(() -> {
                stage.close();
                return null;
            });
        }
        if (fixture != null) {
            fixture.close();
        }
    }

    private Stage show(ReportDraft draft) {
        stage = fx(() -> fixture.reports.showForm(null, draft));
        return stage;
    }

    /** The node with an id, looked up on the JavaFX application thread. */
    private <T extends Node> T find(String id) {
        return fx(() -> node(id));
    }

    /** The node with an id, for work already on the JavaFX application thread. */
    @SuppressWarnings("unchecked")
    private <T extends Node> T node(String id) {
        return (T) stage.getScene().lookup("#" + id);
    }

    private String text(String id) {
        return fx(() -> {
            Node node = stage.getScene().lookup("#" + id);
            return node instanceof Label label ? label.getText()
                    : node instanceof TextInputControl input ? input.getText()
                    : node instanceof Button button ? button.getText() : String.valueOf(node);
        });
    }

    private void type(String id, String text) {
        fx(() -> {
            TextInputControl field = (TextInputControl) stage.getScene().lookup("#" + id);
            field.setText(text);
            return null;
        });
    }

    private void press(String id) {
        fx(() -> {
            ((Button) stage.getScene().lookup("#" + id)).fire();
            return null;
        });
    }

    private static ReportDraft draft(String title, String whatHappened) {
        return new ReportDraft("", title, whatHappened, "It opens.", "1. Open a concept", List.of(), "");
    }

    @Test
    void aSignedInPersonSendsTheReportUnderTheirOwnNameAndSeesItsNumber() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("alice");
        show(draft("Concept window freezes", "It froze when I opened the concept."));
        assertEquals("Report a Problem", fx(stage::getTitle));
        assertEquals("@alice", text("signInName"));
        assertEquals("Send to GitHub", text("reportSend"));
        assertEquals("Cancel", text("reportClose"));
        assertTrue(text("reportAbout").endsWith("Sent from Komet 26.1213.1500."), text("reportAbout"));

        press("reportSend");
        eventually(() -> text("reportStatus").equals("Sent as #1."), "the report is sent");
        Map<String, Object> issue = fixture.github.issueNumbered(1);
        assertEquals("Concept window freezes", issue.get("title"));
        assertEquals(Map.of("login", "alice"), issue.get("user"));
        assertEquals(ReportText.body(fx(() -> ReportWindow.of(stage).fields())), issue.get("body"));
        assertEquals("Close", text("reportClose"));
        assertFalse(fx(() -> node("reportSend").isVisible()));
        assertTrue(fx(() -> ((Node) node("reportOpenSent")).isVisible()));
        fx(() -> {
            ((Hyperlink) stage.getScene().lookup("#reportOpenSent")).fire();
            return null;
        });
        assertEquals(List.of(URI.create(fixture.github.web + "IKE-Network/ike-issues/issues/1")), fixture.opened);
        assertFalse(fx(() -> ((TextInputControl) node("reportTitle")).isEditable()),
                "a sent report is no longer edited");
    }

    @Test
    void withoutSignInTheReportOpensOnGitHubsNewIssuePageAndNothingIsSent() throws Exception {
        fixture = new ReportsFixture();
        show(draft("Concept window freezes", "It froze."));
        assertEquals("Open on GitHub…", text("reportSend"));
        press("reportSend");
        assertEquals(1, fixture.opened.size());
        URI page = fixture.opened.getFirst();
        assertTrue(page.toString().startsWith(fixture.github.web + "IKE-Network/ike-issues/issues/new?"), page.toString());
        assertTrue(page.getRawQuery().contains("template=komet-report.yml"), page.getRawQuery());
        assertTrue(page.getRawQuery().contains("title=Concept%20window%20freezes"), page.getRawQuery());
        assertEquals("GitHub's new-issue page is open in your browser. Click Create there to send the report.",
                text("reportStatus"));
        assertEquals("Close", text("reportClose"));
        assertTrue(fixture.github.requests.stream().noneMatch(request -> request.method().equals("POST")));
    }

    @Test
    void aReportCannotBeSentWithoutATitleAndWhatHappened() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("alice");
        show(ReportDraft.empty());
        assertTrue(fx(() -> node("reportSend").isDisabled()));
        assertEquals("Write a title and what happened.", text("reportStatus"));
        type("reportTitle", "Search is slow");
        assertTrue(fx(() -> node("reportSend").isDisabled()));
        type("reportWhatHappened", "A search took a minute.");
        assertFalse(fx(() -> node("reportSend").isDisabled()));
        assertEquals("", text("reportStatus"));
    }

    @Test
    void anEmailAddressOrAKeyStopsTheReportUntilThePersonRemovesOrKeepsIt() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("alice");
        show(draft("Search is slow", "Ask pat@example.org; the key was sk-ant-api03-abcdefghijklmnop."));
        Pane findings = find("reportFindings");
        assertEquals(2, fx(() -> findings.getChildren().size()));
        assertTrue(fx(() -> node("reportSend").isDisabled()));
        fx(() -> {
            buttons(findings, "Remove").getFirst().fire();
            return null;
        });
        // Keys come first in the findings.
        assertEquals("Ask pat@example.org; the key was [a key or token removed].",
                text("reportWhatHappened"));
        assertEquals(1, fx(() -> findings.getChildren().size()));
        fx(() -> {
            buttons(findings, "Keep").getFirst().fire();
            return null;
        });
        assertEquals(0, fx(() -> findings.getChildren().size()));
        assertFalse(fx(() -> node("reportSend").isDisabled()));
    }

    @Test
    void aHomeFolderOrTheComputersNameIsWrittenSafelyBeforeTheReportIsSent() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("alice");
        show(draft("Store not opened", "Opening /Users/jdoe/Solor/kb failed."));
        assertEquals("Opening ~/Solor/kb failed.", text("reportWhatHappened"), "a drafted path is scrubbed at once");
        type("reportSteps", "Start Komet on Workbench.local");
        press("reportSend");
        eventually(() -> text("reportStatus").startsWith("Sent as #"), "the report is sent");
        String body = (String) fixture.github.issueNumbered(1).get("body");
        assertTrue(body.contains("Start Komet on this computer"), body);
        assertFalse(body.contains("Workbench"), body);
    }

    @Test
    void recentWarningsAndErrorsAreSentOnlyWhenChosen() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("alice");
        show(draft("t", "x"));
        CheckBox addLog = find("reportAddLog");
        assertTrue(fx(addLog::isDisabled));
        assertEquals("Add recent warnings and errors (none were logged in this run)", fx(addLog::getText));
        fx(() -> {
            stage.close();
            return null;
        });

        fixture.logLines.add("10:41:02 WARN Could not read /Users/jdoe/x");
        show(draft("t", "x"));
        CheckBox withLog = find("reportAddLog");
        assertFalse(fx(withLog::isDisabled));
        assertFalse(ReportText.body(fx(() -> ReportWindow.of(stage).fields())).contains("Recent warnings"));
        fx(() -> {
            withLog.setSelected(true);
            return null;
        });
        assertTrue(ReportText.body(fx(() -> ReportWindow.of(stage).fields()))
                .contains("### Recent warnings and errors\n\n```text\n10:41:02 WARN Could not read ~/x\n```"));
    }

    @Test
    void anAssistantsDraftSaysWhoDraftedItAndWhatItLeftOut() throws Exception {
        fixture = new ReportsFixture();
        show(new ReportDraft("", "Search is slow", "A search took a minute.", "", "", List.of(
                "The knowledge base folder: it names where your work is kept.",
                "The concept you searched for: it may be private."), "the Komet Assistant"));
        assertEquals("Drafted by the Komet Assistant. Read it before you send it.", text("reportDraftedBy"));
        List<String> leftOut = fx(() -> labels(stage.getScene().lookup("#reportLeftOut")));
        assertEquals(List.of("The Komet Assistant left out of this report:",
                "• The knowledge base folder: it names where your work is kept.",
                "• The concept you searched for: it may be private.", "This list is not sent."), leftOut);
        assertFalse(ReportText.body(fx(() -> ReportWindow.of(stage).fields())).contains("knowledge base folder"));
    }

    @Test
    void aReportFromOneApplicationAboutAnotherSaysSo() throws Exception {
        fixture = new ReportsFixture(List.of(
                new ReportSettings.Subject("IKE Dashboard", "from:ike-dashboard", "ike-dashboard-report.yml",
                        () -> "IKE Dashboard 26.1213.900"),
                new ReportSettings.Subject("Komet", "from:komet", "komet-report.yml",
                        () -> "Komet 26.1213.1500 is installed")));
        show(draft("Komet will not start", "Nothing opened."));
        assertTrue(text("reportAbout").startsWith("IKE Dashboard 26.1213.900"));
        fx(() -> {
            ((ToggleButton) stage.getScene().lookup("#reportSubjects").lookupAll(".toggle-button").stream()
                    .filter(node -> ((ToggleButton) node).getText().equals("Komet")).findFirst().orElseThrow()).fire();
            return null;
        });
        // The report is sent from the IKE Dashboard and is about Komet.
        assertTrue(text("reportAbout").startsWith("Komet 26.1213.1500 is installed"), text("reportAbout"));
        assertTrue(text("reportAbout").endsWith("Sent from IKE Dashboard 26.1213.1500, about Komet."), text("reportAbout"));
        press("reportSend");
        assertTrue(fixture.opened.getFirst().getRawQuery().contains("template=komet-report.yml"));
    }

    @Test
    void aSignInGitHubNoLongerAcceptsKeepsTheReportAndSaysSo() throws Exception {
        fixture = new ReportsFixture();
        fixture.store.write(new SignIn("alice", "ghu_revoked", null, "", null).toJson());
        show(draft("Search is slow", "A search took a minute."));
        press("reportSend");
        eventually(() -> text("reportStatus").startsWith("GitHub no longer accepts your sign-in."), "refused");
        assertEquals("Search is slow", text("reportTitle"));
        assertEquals("Open on GitHub…", text("reportSend"), "signed out, the page on GitHub is the way left");
        assertFalse(fx(() -> node("reportSend").isDisabled()));
    }

    @Test
    void thePreviewShowsTheTextGitHubWillReceive() throws Exception {
        fixture = new ReportsFixture();
        show(draft("Search is slow", "A search took a minute."));
        press("reportPreview");
        String preview = fx(() -> javafx.stage.Window.getWindows().stream()
                .map(window -> window.getScene().lookup("#reportPreviewText"))
                .filter(node -> node != null).findFirst()
                .map(node -> ((TextInputControl) node).getText()).orElseThrow());
        assertTrue(preview.startsWith("Title: Search is slow\n\n### What happened\n\nA search took a minute."), preview);
        fx(() -> {
            new ArrayList<>(javafx.stage.Window.getWindows()).stream()
                    .filter(window -> window.getScene().lookup("#reportPreviewText") != null)
                    .forEach(window -> window.hide());
            return null;
        });
    }

    @Test
    void aLongGitHubNameIsShownWholeAndTheTextBesideItWraps() throws Exception {
        fixture = new ReportsFixture();
        fixture.signedInAs("a-rather-long-github-login-name");
        show(draft("Search is slow", "A search took a minute."));
        assertEquals("@a-rather-long-github-login-name", text("signInName"));
        fx(() -> {
            Parent root = stage.getScene().getRoot();
            root.applyCss();
            root.layout();
            for (Node node : ((Pane) root.lookup("#signInBar")).getChildren()) {
                javafx.scene.control.Labeled part = (javafx.scene.control.Labeled) node;
                assertTrue(part.getWidth() + 0.5 >= part.prefWidth(-1), "cut short: " + part.getText());
            }
            return null;
        });
    }

    @Test
    void theSignInWindowGrowsToShowTheCodeItsButtonAndEveryLineWhole() throws Exception {
        fixture = new ReportsFixture();
        show(draft("Search is slow", "A search took a minute."));
        fx(() -> {
            ((Hyperlink) node("signIn")).fire();
            return null;
        });
        Stage signIn = fx(() -> new ArrayList<>(javafx.stage.Window.getWindows()).stream()
                .filter(window -> window instanceof Stage given && "Sign in to GitHub".equals(given.getTitle()))
                .map(window -> (Stage) window).findFirst().orElseThrow());
        try {
            eventually(() -> fx(() -> signIn.getScene().lookup("#signInCode").isVisible()), "the code is shown");
            assertEquals("WDJB-MJHT", fx(() -> ((TextInputControl) signIn.getScene().lookup("#signInCode")).getText()));
            eventually(() -> fx(() -> {
                Parent root = signIn.getScene().getRoot();
                root.applyCss();
                root.layout();
                Node copy = root.lookup("#signInCopyAndOpen");
                return copy.isVisible()
                        && copy.localToScene(copy.getBoundsInLocal()).getMaxY() <= signIn.getScene().getHeight();
            }), "the button that copies the code is inside the window");
            fx(() -> {
                for (Node node : signIn.getScene().getRoot().lookupAll(".label")) {
                    Label label = (Label) node;
                    assertTrue(label.getHeight() + 0.5 >= label.prefHeight(label.getWidth()),
                            "cut off: " + label.getText());
                }
                return null;
            });
        } finally {
            fx(() -> {
                signIn.hide();
                return null;
            });
        }
    }

    private static List<Button> buttons(Parent parent, String text) {
        List<Button> found = new ArrayList<>();
        for (Node node : parent.lookupAll(".button")) {
            if (node instanceof Button button && button.getText().equals(text)) {
                found.add(button);
            }
        }
        return found;
    }

    private static List<String> labels(Node parent) {
        List<String> found = new ArrayList<>();
        for (Node node : parent.lookupAll(".label")) {
            found.add(((Label) node).getText());
        }
        return found;
    }
}
