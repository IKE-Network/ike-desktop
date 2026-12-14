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
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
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

import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The Report a Problem window: a report written by the person, or drafted for them, read and sent by them.
 * Signed in, Send to GitHub opens the issue under their name; not signed in, Open on GitHub… opens GitHub's
 * new-issue page in the browser with the report filled in, and they send it there.
 */
final class ReportWindow {

    /** The window's title. */
    static final String TITLE = "Report a Problem";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final ProblemReports reports;
    private final ReportDraft draft;
    private final Stage stage = new Stage();
    private final SignInBar signInBar;
    private final ToggleGroup subjects = new ToggleGroup();
    private final TextField title = new TextField();
    private final TextArea whatHappened = area("reportWhatHappened", 5);
    private final TextArea expected = area("reportExpected", 3);
    private final TextArea steps = area("reportSteps", 3);
    private final TextArea about = area("reportAbout", 5);
    private final CheckBox addLog = new CheckBox("Add recent warnings and errors");
    private final TextArea log = area("reportLog", 5);
    private final VBox findings = new VBox(4);
    private final Label count = new Label();
    private final Label status = new Label();
    private final Hyperlink sentLink = new Hyperlink("Open on GitHub");
    private final Button preview = new Button("Preview");
    private final Button close = new Button("Cancel");
    private final Button send = new Button();
    private final Set<String> kept = new HashSet<>();
    private boolean sending;
    private boolean handedOff;
    private Issue sent;

    private ReportWindow(ProblemReports reports, ReportDraft draft) {
        this.reports = reports;
        this.draft = draft;
        this.signInBar = new SignInBar(reports, this::refresh);
    }

    /**
     * Opens the window, filled in with a draft.
     *
     * @param reports the application's problem reports
     * @param owner   the window it is opened from; may be {@code null}
     * @param draft   what is written so far
     * @return the window
     */
    static Stage show(ProblemReports reports, Window owner, ReportDraft draft) {
        ReportWindow window = new ReportWindow(reports, draft);
        window.build();
        if (owner != null) {
            window.stage.setX(owner.getX() + 40);
            window.stage.setY(owner.getY() + 40);
        }
        window.stage.show();
        return window.stage;
    }

    private void build() {
        stage.setTitle(TITLE);
        stage.getProperties().put(ReportWindow.class, this);
        PrivacyCheck privacy = reports.privacy();

        Label intro = new Label("Report a problem, or suggest a change, to the people who make " + reports.application() + ".");
        intro.setWrapText(true);
        HBox top = new HBox(12, intro, grow(), signInBar);
        top.setAlignment(Pos.CENTER_LEFT);

        VBox form = new VBox(6);
        form.setPadding(new Insets(16));
        form.getChildren().add(top);
        if (!draft.draftedBy().isBlank()) {
            Label drafted = new Label("Drafted by " + draft.draftedBy() + ". Read it before you send it.");
            drafted.setId("reportDraftedBy");
            drafted.setWrapText(true);
            drafted.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize()));
            form.getChildren().add(drafted);
        }
        List<ReportSettings.Subject> choices = reports.settings().subjects();
        if (choices.size() > 1) {
            HBox chooser = new HBox(0);
            chooser.setId("reportSubjects");
            ReportSettings.Subject chosen = reports.settings().subject(draft.subject());
            for (ReportSettings.Subject subject : choices) {
                ToggleButton button = new ToggleButton(subject.name());
                button.setUserData(subject);
                button.setToggleGroup(subjects);
                button.setSelected(subject.equals(chosen));
                chooser.getChildren().add(button);
            }
            // One of them is always chosen.
            subjects.selectedToggleProperty().addListener((observed, before, now) -> {
                if (now == null && before != null) {
                    before.setSelected(true);
                } else {
                    about.setText(reports.about(subject()));
                }
            });
            HBox row = new HBox(8, new Label("The report is about:"), chooser);
            row.setAlignment(Pos.CENTER_LEFT);
            form.getChildren().add(row);
        }

        title.setId("reportTitle");
        title.setPromptText("A short summary");
        whatHappened.setPromptText("What you did, and what " + reports.application() + " showed or did");
        expected.setPromptText("What you expected to happen instead");
        steps.setPromptText("1. …\n2. …");
        about.setEditable(false);
        about.setWrapText(false);
        log.setEditable(false);
        log.setWrapText(false);

        title.setText(privacy.scrubbed(draft.title()));
        whatHappened.setText(privacy.scrubbed(draft.whatHappened()));
        expected.setText(privacy.scrubbed(draft.expected()));
        steps.setText(privacy.scrubbed(draft.steps()));
        about.setText(reports.about(subject()));
        String recent = reports.recentLog();
        log.setText(recent);
        addLog.setId("reportAddLog");
        addLog.setDisable(recent.isBlank());
        if (recent.isBlank()) {
            addLog.setText("Add recent warnings and errors (none were logged in this run)");
        }
        log.visibleProperty().bind(addLog.selectedProperty());
        log.managedProperty().bind(addLog.selectedProperty());

        form.getChildren().addAll(
                label("Title"), title,
                label("What happened"), whatHappened,
                label("What you expected"), expected,
                label("Steps to repeat it"), steps,
                label("About this application"), about,
                addLog, log);
        if (!draft.leftOut().isEmpty()) {
            form.getChildren().add(leftOut());
        }
        findings.setId("reportFindings");
        form.getChildren().add(findings);
        Label isPublic = new Label("Everything in this report will be public on GitHub.");
        isPublic.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize()));
        count.setId("reportCount");
        HBox publicRow = new HBox(12, isPublic, grow(), count);
        form.getChildren().add(publicRow);
        status.setId("reportStatus");
        status.setWrapText(true);
        sentLink.setId("reportOpenSent");
        sentLink.setVisible(false);
        sentLink.setManaged(false);
        form.getChildren().add(new HBox(8, status, sentLink));

        preview.setId("reportPreview");
        preview.setOnAction(event -> showPreview());
        close.setId("reportClose");
        close.setCancelButton(true);
        close.setOnAction(event -> {
            if (mayClose()) {
                stage.close();
            }
        });
        send.setId("reportSend");
        send.setDefaultButton(true);
        send.setOnAction(event -> sendOrOpen());
        HBox buttons = new HBox(8, preview, grow(), close, send);
        buttons.setPadding(new Insets(10, 16, 14, 16));
        buttons.setAlignment(Pos.CENTER_RIGHT);

        ScrollPane scroll = new ScrollPane(form);
        scroll.setFitToWidth(true);
        BorderPane root = new BorderPane(scroll);
        root.setTop(reports.menuBar(stage));
        root.setBottom(buttons);
        // The form scrolls, so the window fits a small screen: at most the screen's height less a margin.
        double height = Math.min(820, Screen.getPrimary().getVisualBounds().getHeight() - 60);
        stage.setScene(new Scene(root, 680, height));

        for (TextInputControl field : List.of(title, whatHappened, expected, steps)) {
            field.textProperty().addListener((observed, before, now) -> refresh());
            // A path or the computer's name becomes public-safe when the person leaves the field.
            field.focusedProperty().addListener((observed, before, focused) -> {
                if (!focused) {
                    String scrubbed = privacy.scrubbed(field.getText());
                    if (!scrubbed.equals(field.getText())) {
                        field.setText(scrubbed);
                    }
                }
            });
        }
        addLog.selectedProperty().addListener((observed, before, now) -> refresh());
        stage.setOnCloseRequest(event -> {
            if (!mayClose()) {
                event.consume();
            }
        });
        stage.setOnHidden(event -> signInBar.dispose());
        refresh();
    }

    private ReportSettings.Subject subject() {
        if (subjects.getSelectedToggle() != null
                && subjects.getSelectedToggle().getUserData() instanceof ReportSettings.Subject chosen) {
            return chosen;
        }
        return reports.settings().subject(draft.subject());
    }

    private VBox leftOut() {
        VBox box = new VBox(2);
        box.setId("reportLeftOut");
        box.setPadding(new Insets(8));
        box.setStyle("-fx-border-color: #c8c8c8; -fx-border-radius: 4;");
        String drafter = draft.draftedBy();
        Label heading = new Label((drafter.isBlank() ? "Left out"
                : Character.toUpperCase(drafter.charAt(0)) + drafter.substring(1) + " left out")   // begins a sentence
                + " of this report:");
        heading.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize()));
        box.getChildren().add(heading);
        for (String item : draft.leftOut()) {
            Label line = new Label("• " + item);
            line.setWrapText(true);
            box.getChildren().add(line);
        }
        box.getChildren().add(new Label("This list is not sent."));
        return box;
    }

    /** The report's text, as it will be sent. */
    ReportText.Fields fields() {
        return new ReportText.Fields(title.getText().strip(), whatHappened.getText(), expected.getText(),
                steps.getText(), about.getText(), addLog.isSelected() ? log.getText() : "");
    }

    /** Shows the findings, the count and the buttons as the report stands. */
    private void refresh() {
        ReportText.Fields fields = fields();
        String body = ReportText.body(fields);
        int characters = body.length();
        count.setText(NumberFormat.getIntegerInstance().format(characters) + " of "
                + NumberFormat.getIntegerInstance().format(ReportText.MAX_TEXT) + " characters");
        count.setStyle(characters > ReportText.MAX_TEXT ? "-fx-text-fill: #b00020;" : "");

        List<PrivacyCheck.Finding> open = new ArrayList<>();
        for (PrivacyCheck.Finding finding : reports.privacy().findings(fields.title() + "\n" + body)) {
            if (!kept.contains(finding.text())) {
                open.add(finding);
            }
        }
        findings.getChildren().clear();
        for (PrivacyCheck.Finding finding : open) {
            Label what = new Label("This report contains " + finding.kind().words() + ": " + finding.text());
            what.setWrapText(true);
            Button remove = new Button("Remove");
            remove.setOnAction(event -> remove(finding));
            Button keep = new Button("Keep");
            keep.setOnAction(event -> {
                kept.add(finding.text());
                refresh();
            });
            HBox row = new HBox(8, what, grow(), remove, keep);
            row.setAlignment(Pos.CENTER_LEFT);
            findings.getChildren().add(row);
        }

        boolean signedIn = reports.login().isPresent();
        send.setText(signedIn ? "Send to GitHub" : "Open on GitHub…");
        boolean written = !fields.title().isBlank() && !fields.whatHappened().isBlank();
        send.setDisable(sending || sent != null || !written || !open.isEmpty() || characters > ReportText.MAX_TEXT);
        send.setVisible(sent == null);
        send.setManaged(sent == null);
        close.setText(sent != null || handedOff ? "Close" : "Cancel");
        for (TextInputControl field : List.of(title, whatHappened, expected, steps)) {
            field.setEditable(sent == null && !sending);
        }
        if (!written && sent == null && !sending && status.getText().isBlank()) {
            status.setText("Write a title and what happened.");
        } else if (written && "Write a title and what happened.".equals(status.getText())) {
            status.setText("");
        }
    }

    private void remove(PrivacyCheck.Finding finding) {
        for (TextInputControl field : List.of(title, whatHappened, expected, steps)) {
            field.setText(PrivacyCheck.without(field.getText(), finding));
        }
        if (log.getText().contains(finding.text())) {
            log.setText(PrivacyCheck.without(log.getText(), finding));
        }
        if (about.getText().contains(finding.text())) {
            about.setText(PrivacyCheck.without(about.getText(), finding));
        }
        refresh();
    }

    private void showPreview() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(stage);
        dialog.setTitle("Preview");
        dialog.setHeaderText("The text GitHub will receive. GitHub shows its headings as headings.");
        ReportText.Fields fields = fields();
        TextArea text = new TextArea("Title: " + fields.title() + "\n\n" + ReportText.body(fields));
        text.setId("reportPreviewText");
        text.setEditable(false);
        text.setWrapText(true);
        text.setPrefSize(600, 520);
        dialog.getDialogPane().setContent(text);
        dialog.getDialogPane().getButtonTypes().add(new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.show();
    }

    private void sendOrOpen() {
        // A path or the computer's name typed a moment ago is made public-safe before anything leaves.
        PrivacyCheck privacy = reports.privacy();
        for (TextInputControl field : List.of(title, whatHappened, expected, steps)) {
            field.setText(privacy.scrubbed(field.getText()));
        }
        refresh();
        if (send.isDisabled()) {
            return;
        }
        ReportText.Fields fields = fields();
        if (reports.login().isPresent()) {
            sending = true;
            status.setText("Sending…");
            refresh();
            Thread.ofVirtual().name("send-report").start(() -> {
                try {
                    Issue issue = reports.send(fields.title(), ReportText.body(fields));
                    Platform.runLater(() -> sent(issue));
                } catch (GitHubException refused) {
                    Platform.runLater(() -> notSent(refused));
                }
            });
        } else {
            ReportSettings.Subject subject = subject();
            ReportText.NewIssuePage page = ReportText.newIssuePage(reports.github().web(),
                    reports.settings().repository(), subject.template(), fields);
            if (page.shortened()) {
                ClipboardContent clip = new ClipboardContent();
                clip.putString(page.whole());
                Clipboard.getSystemClipboard().setContent(clip);
            }
            reports.open(page.page());
            handedOff = true;
            status.setText((page.shortened()
                    ? "The report is too long for GitHub's page address, so the whole report is on your clipboard. "
                    : "") + "GitHub's new-issue page is open in your browser. Click Create there to send the report.");
            refresh();
        }
    }

    private void sent(Issue issue) {
        sending = false;
        sent = issue;
        status.setText("Sent as #" + issue.number() + ".");
        sentLink.setVisible(true);
        sentLink.setManaged(true);
        sentLink.setOnAction(event -> reports.open(issue.page()));
        refresh();
    }

    private void notSent(GitHubException refused) {
        sending = false;
        status.setText(switch (refused.reason()) {
            case SIGN_IN_REFUSED -> "GitHub no longer accepts your sign-in. Sign in again to send, "
                    + "or open the report on GitHub's page. Your report is kept in this window.";
            case NOT_SIGNED_IN -> "You are not signed in to GitHub. Your report is kept in this window.";
            case RATE_LIMITED -> "GitHub is not accepting more reports from you right now"
                    + refused.until().map(until -> ". Try again at "
                    + TIME.format(until.atZone(ZoneId.systemDefault())) + ".").orElse(".");
            case UNREACHABLE -> "GitHub cannot be reached. Your report is kept in this window.";
            case REFUSED -> refused.getMessage() + " Your report is kept in this window.";
        });
        refresh();
    }

    /** Whether the window may close: asks when it contains a report that was not sent. */
    private boolean mayClose() {
        boolean unsent = sent == null && !handedOff && !sending
                && !(title.getText().isBlank() && whatHappened.getText().isBlank()
                && expected.getText().isBlank() && steps.getText().isBlank());
        if (!unsent) {
            return true;
        }
        Dialog<ButtonType> ask = new Dialog<>();
        ask.initOwner(stage);
        ask.setTitle(TITLE);
        ask.setHeaderText("Close without sending?");
        ask.setContentText("What is written in this report will be lost.");
        ButtonType closeAnyway = new ButtonType("Close", ButtonBar.ButtonData.OK_DONE);
        ask.getDialogPane().getButtonTypes().addAll(closeAnyway, ButtonType.CANCEL);
        Optional<ButtonType> answer = ask.showAndWait();
        return answer.filter(closeAnyway::equals).isPresent();
    }

    private static TextArea area(String id, int rows) {
        TextArea area = new TextArea();
        area.setId(id);
        area.setPrefRowCount(rows);
        area.setWrapText(true);
        return area;
    }

    private static Label label(String text) {
        Label label = new Label(text);
        label.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize()));
        label.setPadding(new Insets(6, 0, 0, 0));
        return label;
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
    static ReportWindow of(Stage stage) {
        return (ReportWindow) stage.getProperties().get(ReportWindow.class);
    }
}
