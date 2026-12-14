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
import javafx.scene.control.Dialog;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;

/**
 * The sign-in to GitHub, at the top right of the reports' windows: "Signed in to GitHub as @name · Sign Out", or
 * "Sign in to GitHub…". Hidden when the application has no GitHub app to sign in through.
 */
final class SignInBar extends HBox {

    /** GitHub's page where a person ends an app's access to their account. */
    static final String APPLICATIONS_SETTINGS = "settings/apps/authorizations";

    private final ProblemReports reports;
    private final Runnable onChange;
    private final Runnable listener = () -> Platform.runLater(() -> {
        refresh();
        changed();
    });

    /**
     * The sign-in of an application's reports.
     *
     * @param reports  the application's problem reports
     * @param onChange what else to do when someone signs in or out; called on the JavaFX application thread
     */
    SignInBar(ProblemReports reports, Runnable onChange) {
        super(6);
        this.reports = reports;
        this.onChange = onChange;
        setId("signInBar");
        setAlignment(Pos.CENTER_RIGHT);
        reports.signIn().ifPresent(signIn -> signIn.addListener(listener));
        refresh();
    }

    private void changed() {
        onChange.run();
    }

    /** Stops following the sign-in, when the window closes. */
    void dispose() {
        reports.signIn().ifPresent(signIn -> signIn.removeListener(listener));
    }

    /** Shows the sign-in as it is now. */
    void refresh() {
        getChildren().clear();
        Optional<GitHubSignIn> signIn = reports.signIn();
        setVisible(signIn.isPresent());
        setManaged(signIn.isPresent());
        if (signIn.isEmpty()) {
            return;
        }
        Optional<String> login = signIn.get().login();
        if (login.isPresent()) {
            Label as = new Label("Signed in to GitHub as");
            Label name = new Label("@" + login.get());
            name.setId("signInName");
            name.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize()));
            Hyperlink signOut = new Hyperlink("Sign Out");
            signOut.setId("signOut");
            signOut.setOnAction(event -> confirmSignOut(getScene() == null ? null : getScene().getWindow(), login.get()));
            getChildren().addAll(as, name, new Label("·"), signOut);
        } else {
            Hyperlink signInLink = new Hyperlink("Sign in to GitHub…");
            signInLink.setId("signIn");
            signInLink.setOnAction(event -> showSignIn(getScene() == null ? null : getScene().getWindow()));
            getChildren().add(signInLink);
        }
        // Never cut short, however long the name: what is beside the bar wraps instead.
        getChildren().forEach(child -> ((Region) child).setMinWidth(Region.USE_PREF_SIZE));
    }

    /**
     * Asks before signing out, and says how to end the access on GitHub too.
     */
    private void confirmSignOut(Window owner, String login) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Sign Out");
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setHeaderText("Sign out of GitHub on this computer?");
        ButtonType signOut = new ButtonType("Sign Out", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(signOut, ButtonType.CANCEL);
        Label what = new Label(reports.application() + " and the other IKE applications on this computer will no "
                + "longer send reports as @" + login + ".");
        what.setWrapText(true);
        Label onGitHub = new Label("Signing out here does not end their access on GitHub. To end it too:");
        onGitHub.setWrapText(true);
        Hyperlink settings = new Hyperlink("Open your GitHub settings for applications");
        settings.setOnAction(event -> reports.open(reports.github().web().resolve(APPLICATIONS_SETTINGS)));
        VBox content = new VBox(8, what, onGitHub, settings);
        content.setPrefWidth(420);
        dialog.getDialogPane().setContent(content);
        dialog.showAndWait().filter(signOut::equals).ifPresent(chosen -> {
            try {
                reports.signIn().orElseThrow().signOut();
            } catch (IOException unwritable) {
                Dialog<ButtonType> failed = new Dialog<>();
                failed.setTitle("Sign Out");
                failed.setHeaderText("The sign-in could not be removed.");
                failed.setContentText(unwritable.getMessage());
                failed.getDialogPane().getButtonTypes().add(ButtonType.OK);
                failed.showAndWait();
            }
        });
    }

    /**
     * Shows the device sign-in: the code, where to enter it, and how it went.
     *
     * @param owner the window it belongs to; may be {@code null}
     * @return the sign-in's window
     */
    Stage showSignIn(Window owner) {
        GitHubSignIn signIn = reports.signIn().orElseThrow();
        Stage stage = new Stage();
        stage.setTitle("Sign in to GitHub");
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }
        Label heading = new Label("Sign in to GitHub");
        heading.setFont(Font.font(null, FontWeight.BOLD, Font.getDefault().getSize() * 1.3));
        Label status = new Label("Asking GitHub for a code…");
        status.setId("signInStatus");
        status.setWrapText(true);
        TextField code = new TextField();
        code.setId("signInCode");
        code.setEditable(false);
        code.setFocusTraversable(false);
        code.setFont(Font.font("Monospaced", FontWeight.BOLD, Font.getDefault().getSize() * 2));
        code.setAlignment(Pos.CENTER);
        code.setVisible(false);
        code.setManaged(false);
        Button copyAndOpen = new Button("Copy Code and Open GitHub");
        copyAndOpen.setId("signInCopyAndOpen");
        copyAndOpen.setDefaultButton(true);
        copyAndOpen.setVisible(false);
        copyAndOpen.setManaged(false);
        Button again = new Button("Get a New Code");
        again.setId("signInAgain");
        again.setVisible(false);
        again.setManaged(false);
        Button cancel = new Button("Cancel");
        cancel.setId("signInCancel");
        cancel.setCancelButton(true);
        Label never = new Label(reports.application() + " never sees your GitHub password. The sign-in is kept in "
                + signIn.where() + ".");
        never.setWrapText(true);
        HBox buttons = new HBox(8, again, copyAndOpen, cancel);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        VBox content = new VBox(12, heading, status, code, never, buttons);
        content.setPadding(new Insets(20));
        content.setPrefWidth(440);
        stage.setScene(new Scene(content));

        GitHubSignIn.DeviceFlow[] flow = new GitHubSignIn.DeviceFlow[1];
        GitHubSignIn.DeviceFlow.Listener listener = GitHubSignIn.on(new GitHubSignIn.DeviceFlow.Listener() {
            @Override
            public void code(GitHubClient.DeviceCode given) {
                URI page = given.page();
                status.setText("Go to " + page.getHost() + page.getPath() + " and enter this code:");
                code.setText(given.userCode());
                code.setVisible(true);
                code.setManaged(true);
                copyAndOpen.setVisible(true);
                copyAndOpen.setManaged(true);
                copyAndOpen.setOnAction(event -> {
                    ClipboardContent clip = new ClipboardContent();
                    clip.putString(given.userCode());
                    Clipboard.getSystemClipboard().setContent(clip);
                    reports.open(page);
                    status.setText("Enter the code on GitHub's page, then approve. This window closes when you have.");
                });
                again.setVisible(false);
                again.setManaged(false);
                stage.sizeToScene();                // the code and its button were hidden when the window was sized
            }

            @Override
            public void signedIn(String login) {
                stage.close();
            }

            @Override
            public void ended(GitHubSignIn.DeviceFlow.Ending ending, String message) {
                if (ending == GitHubSignIn.DeviceFlow.Ending.CANCELLED) {
                    return;
                }
                status.setText(message);
                code.setVisible(false);
                code.setManaged(false);
                copyAndOpen.setVisible(false);
                copyAndOpen.setManaged(false);
                boolean tryAgain = ending == GitHubSignIn.DeviceFlow.Ending.EXPIRED
                        || ending == GitHubSignIn.DeviceFlow.Ending.UNREACHABLE;
                again.setVisible(tryAgain);
                again.setManaged(tryAgain);
                cancel.setText("Close");
                stage.sizeToScene();
            }
        }, Platform::runLater);
        Runnable start = () -> {
            status.setText("Asking GitHub for a code…");
            cancel.setText("Cancel");
            again.setVisible(false);
            again.setManaged(false);
            stage.sizeToScene();
            flow[0] = signIn.signIn(listener);
        };
        again.setOnAction(event -> start.run());
        cancel.setOnAction(event -> stage.close());
        stage.setOnHidden(event -> {
            if (flow[0] != null) {
                flow[0].cancel();
            }
        });
        start.run();
        stage.show();
        return stage;
    }
}
