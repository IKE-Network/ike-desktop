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
package network.ike.desktop;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.stage.Modality;
import javafx.stage.Window;

import java.net.URI;
import java.time.Year;

/**
 * The About box of an IKE desktop application, as Komet's is: the application's icon and name, Powered by
 * IKE, which opens the IKE Network's site, the copyright year, the version, and when it was built.
 */
public final class AboutBox {

    /** The page Powered by IKE opens. */
    static final URI IKE_NETWORK = URI.create("https://ike.network");

    /** The width the Powered by IKE picture is shown at. */
    private static final double LOGO_WIDTH = 150;

    /** The size the application's icon is shown at. */
    private static final double ICON_SIZE = 96;

    private AboutBox() {
    }

    /**
     * Shows the About box of an application, and waits until it is closed.
     *
     * @param owner the window it belongs to; may be {@code null}
     * @param app   the application
     */
    public static void show(Window owner, DesktopApp app) {
        dialog(owner, app).showAndWait();
    }

    /**
     * The About box of an application, not yet shown.
     *
     * @param owner the window it belongs to; may be {@code null}
     * @param app   the application
     * @return the dialog
     */
    static Dialog<ButtonType> dialog(Window owner, DesktopApp app) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("About " + app.name());
        // Owned, so the Windows task bar does not show the dialog as a second window of the application.
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.setResizable(false);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.OK);
        dialog.getDialogPane().setContent(content(app));
        return dialog;
    }

    /**
     * What the About box shows.
     *
     * @param app the application
     * @return the content
     */
    static VBox content(DesktopApp app) {
        VBox content = new VBox(4);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(8, 24, 4, 24));
        if (!app.icons().isEmpty()) {
            ImageView icon = new ImageView(app.icons().getLast());
            icon.setFitWidth(ICON_SIZE);
            icon.setFitHeight(ICON_SIZE);
            icon.setPreserveRatio(true);
            icon.setSmooth(true);
            content.getChildren().add(icon);
        }
        Label name = new Label(app.name());
        name.setFont(Font.font(24));
        name.getStyleClass().add("about-name");
        content.getChildren().add(name);

        ImageView poweredByIke = new ImageView(new Image(
                AboutBox.class.getResource("powered-by-ike-color-on-light.png").toExternalForm()));
        poweredByIke.setFitWidth(LOGO_WIDTH);
        poweredByIke.setPreserveRatio(true);
        poweredByIke.setSmooth(true);
        poweredByIke.setCursor(Cursor.HAND);
        poweredByIke.setOnMouseClicked(event -> app.open().accept(IKE_NETWORK));
        VBox.setMargin(poweredByIke, new Insets(6, 0, 10, 0));
        content.getChildren().add(poweredByIke);

        content.getChildren().add(new Label("Copyright © " + Year.now().getValue()));
        String version = app.build().version();
        content.getChildren().add(new Label("Version: " + (version.isBlank() ? "Development version" : version)));
        if (!app.build().builtAt().isBlank()) {
            content.getChildren().add(new Label("Built: " + app.build().builtAt()));
        }
        return content;
    }
}
