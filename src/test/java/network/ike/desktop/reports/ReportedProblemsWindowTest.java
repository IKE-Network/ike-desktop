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

import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static network.ike.desktop.reports.ReportsFixture.eventually;
import static network.ike.desktop.reports.ReportsFixture.fx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Reported Problems window, in headless JavaFX, reading from a {@link LocalGitHub}. */
class ReportedProblemsWindowTest {

    private static final Instant MONDAY = Instant.parse("2026-12-07T10:00:00Z");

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

    private String text(String id) {
        return fx(() -> ((Label) stage.getScene().lookup("#" + id)).getText());
    }

    /** The list of reports, for work already on the JavaFX application thread. */
    @SuppressWarnings("unchecked")
    private ListView<Issue> list() {
        return (ListView<Issue>) stage.getScene().lookup("#reportsList");
    }

    private List<String> shownTitles() {
        return fx(() -> ReportedProblemsWindow.of(stage).shownIssues().stream().map(Issue::title).toList());
    }

    @Test
    void theOpenReportsAreListedThePersonsOwnFirstAndEachOpensOnGitHub() throws Exception {
        fixture = new ReportsFixture();
        fixture.github.issue("Search is slow", "bob", List.of("from:komet"), MONDAY);
        fixture.github.issue("Concept window freezes", "alice", List.of("from:komet"), MONDAY.minusSeconds(60));
        long newest = fixture.github.issue("Export drops a column", "bob", List.of("from:komet"), MONDAY.plusSeconds(60));
        fixture.github.reply(newest, "kec", "Thank you.", MONDAY.plusSeconds(120));
        fixture.signedInAs("alice");

        stage = fx(() -> fixture.reports.showList(null));
        assertEquals("Reported Problems", fx(stage::getTitle));
        eventually(() -> fx(() -> ReportedProblemsWindow.of(stage).currentList() != null), "the list is read");
        assertEquals(List.of("Concept window freezes", "Export drops a column", "Search is slow"), shownTitles());
        assertTrue(fx(() -> ReportedProblemsWindow.of(stage).currentList()
                .yours(ReportedProblemsWindow.of(stage).shownIssues().getFirst())));
        assertTrue(text("reportsStatus").matches("Read at \\d\\d:\\d\\d\\."), text("reportsStatus"));
        assertFalse(fx(() -> stage.getScene().lookup("#reportsSignInNote").isVisible()));

        fx(() -> {
            ListView<Issue> list = list();
            list.getSelectionModel().select(1);
            Event.fireEvent(list, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false));
            return null;
        });
        assertEquals(List.of(URI.create(fixture.github.web + "IKE-Network/ike-issues/issues/3")), fixture.opened);
    }

    @Test
    void searchShowsTheReportsWhoseTitleNumberOrAuthorMatch() throws Exception {
        fixture = new ReportsFixture();
        fixture.github.issue("Search is slow", "bob", List.of("from:komet"), MONDAY);
        fixture.github.issue("Concept window freezes", "carol", List.of("from:komet"), MONDAY.plusSeconds(1));
        stage = fx(() -> fixture.reports.showList(null));
        eventually(() -> fx(() -> ReportedProblemsWindow.of(stage).currentList() != null), "the list is read");
        TextField search = fx(() -> (TextField) stage.getScene().lookup("#reportsSearch"));
        fx(() -> {
            search.setText("FREEZE");
            return null;
        });
        assertEquals(List.of("Concept window freezes"), shownTitles());
        fx(() -> {
            search.setText("#1");
            return null;
        });
        assertEquals(List.of("Search is slow"), shownTitles());
        fx(() -> {
            search.setText("carol");
            return null;
        });
        assertEquals(List.of("Concept window freezes"), shownTitles());
    }

    @Test
    void withNobodySignedInTheListSaysSigningInShowsWhichAreYours() throws Exception {
        fixture = new ReportsFixture();
        stage = fx(() -> fixture.reports.showList(null));
        eventually(() -> fx(() -> ReportedProblemsWindow.of(stage).currentList() != null), "the list is read");
        assertTrue(fx(() -> stage.getScene().lookup("#reportsSignInNote").isVisible()));
        assertEquals("There are no open reports from Komet.", fx(() -> ((Label) list().getPlaceholder()).getText()));
    }

    @Test
    void theLimitWithoutSignInSaysWhenTheListCanBeReadAgain() throws Exception {
        fixture = new ReportsFixture();
        fixture.github.unsignedLeft.set(0);
        stage = fx(() -> fixture.reports.showList(null));
        String at = DateTimeFormatter.ofPattern("HH:mm")
                .format(Instant.ofEpochSecond(fixture.github.limitResets.get()).atZone(ZoneId.systemDefault()));
        eventually(() -> text("reportsStatus").startsWith("GitHub allows"), "the limit is reported");
        assertEquals("GitHub allows 60 requests an hour without sign-in. The list can be read again at " + at
                + ". Signing in raises the limit.", text("reportsStatus"));
        assertEquals("The reports could not be read.", fx(() -> ((Label) list().getPlaceholder()).getText()));
    }

    @Test
    void reportedProblemsIsOneWindowBroughtToTheFront() throws Exception {
        fixture = new ReportsFixture();
        stage = fx(() -> fixture.reports.showList(null));
        assertSame(stage, fx(() -> fixture.reports.showList(null)));
    }

    @Test
    void reportAProblemOpensTheFormFromTheList() throws Exception {
        fixture = new ReportsFixture();
        stage = fx(() -> fixture.reports.showList(null));
        Stage form = fx(() -> {
            ((javafx.scene.control.Button) stage.getScene().lookup("#reportsNew")).fire();
            return javafx.stage.Window.getWindows().stream()
                    .filter(window -> window instanceof Stage s && "Report a Problem".equals(s.getTitle()))
                    .map(window -> (Stage) window).findFirst().orElseThrow();
        });
        Node title = fx(() -> form.getScene().lookup("#reportTitle"));
        assertTrue(title != null);
        fx(() -> {
            form.close();
            return null;
        });
    }
}
