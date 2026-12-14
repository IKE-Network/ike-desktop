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
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The Reported Problems window: the open reports from the application, the person's own marked "Yours" and
 * first, each opening on GitHub. Reading needs no sign-in.
 */
final class ReportedProblemsWindow {

    /** The window's title. */
    static final String TITLE = "Reported Problems";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final ProblemReports reports;
    private final Stage stage = new Stage();
    private final SignInBar signInBar;
    private final ObservableList<Issue> issues = FXCollections.observableArrayList();
    private final FilteredList<Issue> shown = new FilteredList<>(issues);
    private final ListView<Issue> list = new ListView<>(shown);
    private final TextField search = new TextField();
    private final Label placeholder = new Label();
    private final Label status = new Label();
    private final Label signInNote = new Label("Sign in to GitHub to see which reports are yours.");
    private final Button refresh = new Button("Refresh");
    private ProblemReports.ReportList current;

    private ReportedProblemsWindow(ProblemReports reports) {
        this.reports = reports;
        this.signInBar = new SignInBar(reports, () -> read(true));
    }

    /**
     * Opens the window, or brings the one already open to the front.
     *
     * @param reports the application's problem reports
     * @param owner   the window it is opened from; may be {@code null}
     * @return the window
     */
    static Stage show(ProblemReports reports, Window owner) {
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage open && open.getProperties().get(ReportedProblemsWindow.class) == reports) {
                open.toFront();
                open.requestFocus();
                return open;
            }
        }
        ReportedProblemsWindow window = new ReportedProblemsWindow(reports);
        window.build();
        if (owner != null) {
            window.stage.setX(owner.getX() + 60);
            window.stage.setY(owner.getY() + 60);
        }
        window.stage.show();
        window.read(false);
        return window.stage;
    }

    private void build() {
        stage.setTitle(TITLE);
        stage.getProperties().put(ReportedProblemsWindow.class, reports);
        stage.getProperties().put(ReportedProblemsWindow.class.getName(), this);

        String from = reports.settings().subjects().stream().map(ReportSettings.Subject::name)
                .collect(Collectors.joining(" and "));
        Label heading = new Label("Open reports from " + from);
        heading.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize() * 1.15));
        HBox top = new HBox(12, heading, grow(), signInBar);
        top.setAlignment(Pos.CENTER_LEFT);

        search.setId("reportsSearch");
        search.setPromptText("Search");
        search.textProperty().addListener((observed, before, now) -> filter());
        signInNote.setId("reportsSignInNote");

        list.setId("reportsList");
        placeholder.setText("Reading the reports from GitHub…");
        placeholder.setWrapText(true);
        list.setPlaceholder(placeholder);
        list.setCellFactory(view -> new ReportCell());
        list.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                openSelected();
            }
        });
        list.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                openSelected();
            }
        });
        VBox.setVgrow(list, Priority.ALWAYS);

        status.setId("reportsStatus");
        status.setWrapText(true);
        refresh.setId("reportsRefresh");
        refresh.setOnAction(event -> read(true));
        Button report = new Button("Report a Problem…");
        report.setId("reportsNew");
        report.setOnAction(event -> reports.showForm(stage, ReportDraft.empty()));
        HBox bottom = new HBox(8, status, grow(), refresh, report);
        bottom.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(8, top, search, signInNote, list, bottom);
        content.setPadding(new Insets(16));
        BorderPane root = new BorderPane(content);
        root.setTop(reports.menuBar(stage));
        stage.setScene(new Scene(root, 640, Math.min(560, Screen.getPrimary().getVisualBounds().getHeight() - 60)));
        stage.setOnHidden(event -> signInBar.dispose());
        showSignInNote();
    }

    private void showSignInNote() {
        boolean note = reports.signIn().isPresent() && reports.login().isEmpty();
        signInNote.setVisible(note);
        signInNote.setManaged(note);
    }

    /**
     * Reads the list, on a thread of its own, and shows it.
     *
     * @param fresh whether to ask GitHub even if the list was read a moment ago
     */
    void read(boolean fresh) {
        showSignInNote();
        refresh.setDisable(true);
        status.setText("Reading…");
        Thread.ofVirtual().name("read-reports").start(() -> {
            try {
                ProblemReports.ReportList read = reports.openReports(fresh);
                Platform.runLater(() -> shown(read));
            } catch (GitHubException refused) {
                Platform.runLater(() -> notRead(refused));
            }
        });
    }

    private void shown(ProblemReports.ReportList read) {
        current = read;
        issues.setAll(read.issues());
        filter();
        refresh.setDisable(false);
        status.setText("Read at " + TIME.format(read.readAt().atZone(ZoneId.systemDefault())) + ".");
        String from = reports.settings().subjects().stream().map(ReportSettings.Subject::name)
                .collect(Collectors.joining(" or "));
        placeholder.setText("There are no open reports from " + from + ".");
        showSignInNote();
    }

    private void notRead(GitHubException refused) {
        refresh.setDisable(false);
        Optional<ProblemReports.ReportList> last = reports.lastList();
        last.ifPresent(list -> {
            current = list;
            issues.setAll(list.issues());
            filter();
        });
        String shownSince = last.map(list -> " The list shown was read at "
                + TIME.format(list.readAt().atZone(ZoneId.systemDefault())) + ".").orElse("");
        status.setText(switch (refused.reason()) {
            case RATE_LIMITED -> (reports.login().isPresent()
                    ? "GitHub's limit on requests is used up."
                    : "GitHub allows 60 requests an hour without sign-in.")
                    + refused.until().map(until -> " The list can be read again at "
                    + TIME.format(until.atZone(ZoneId.systemDefault())) + ".").orElse("")
                    + (reports.login().isPresent() || reports.signIn().isEmpty() ? "" : " Signing in raises the limit.")
                    + shownSince;
            case UNREACHABLE -> "GitHub cannot be reached." + shownSince;
            default -> refused.getMessage() + shownSince;
        });
        if (last.isEmpty()) {
            placeholder.setText("The reports could not be read.");
        }
    }

    private void filter() {
        String words = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);
        shown.setPredicate(issue -> words.isEmpty()
                || issue.title().toLowerCase(Locale.ROOT).contains(words)
                || ("#" + issue.number()).contains(words)
                || issue.author().toLowerCase(Locale.ROOT).contains(words));
    }

    private void openSelected() {
        Issue selected = list.getSelectionModel().getSelectedItem();
        if (selected != null) {
            reports.open(selected.page());
        }
    }

    /** One report: its number and title, then who opened it and when, and how many replies it has. */
    private final class ReportCell extends ListCell<Issue> {

        @Override
        protected void updateItem(Issue issue, boolean empty) {
            super.updateItem(issue, empty);
            if (empty || issue == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label number = new Label("#" + issue.number());
            number.setStyle("-fx-text-fill: #6e7781;");
            Label title = new Label(issue.title());
            title.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize()));
            title.setWrapText(true);
            HBox first = new HBox(8, number, title);
            if (current != null && current.yours(issue)) {
                Label yours = new Label("Yours");
                yours.getStyleClass().add("reports-yours");
                yours.setStyle("-fx-background-color: #ddf4ff; -fx-text-fill: #0969da; -fx-padding: 0 6 0 6;"
                        + " -fx-background-radius: 8;");
                first.getChildren().add(yours);
            }
            StringBuilder about = new StringBuilder();
            List<String> subjectNames = reports.settings().subjects().stream()
                    .filter(subject -> issue.labels().contains(subject.label()))
                    .map(ReportSettings.Subject::name).toList();
            if (reports.settings().subjects().size() > 1 && !subjectNames.isEmpty()) {
                about.append(String.join(", ", subjectNames)).append(" · ");
            }
            about.append("opened ").append(DAY.format(issue.opened().atZone(ZoneId.systemDefault())))
                    .append(" by @").append(issue.author())
                    .append(" · ").append(issue.replies() == 1 ? "1 reply" : issue.replies() + " replies");
            Label second = new Label(about.toString());
            second.setStyle("-fx-text-fill: #6e7781;");
            VBox both = new VBox(2, first, second);
            both.setPrefWidth(0);
            setGraphic(both);
            setText(null);
        }
    }

    private static Region grow() {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return space;
    }

    /**
     * The window a stage shows, for a test.
     *
     * @param stage the stage
     * @return its window
     */
    static ReportedProblemsWindow of(Stage stage) {
        return (ReportedProblemsWindow) stage.getProperties().get(ReportedProblemsWindow.class.getName());
    }

    /** @return the reports shown, for a test */
    List<Issue> shownIssues() {
        return List.copyOf(shown);
    }

    /** @return the list as read, for a test */
    ProblemReports.ReportList currentList() {
        return current;
    }
}
