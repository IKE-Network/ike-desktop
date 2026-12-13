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

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The About box: the icon and name, Powered by IKE, the copyright year, the version and the build's time. */
class AboutBoxTest {

    private static final URI START = URI.create("https://example.org/start");

    @BeforeAll
    static void startToolkit() throws Exception {
        Fx.start();
    }

    private static List<String> texts(VBox content) {
        return content.getChildren().stream()
                .filter(Label.class::isInstance)
                .map(node -> ((Label) node).getText())
                .toList();
    }

    @Test
    void itNamesTheApplicationAndWhatItsBuildRecorded() {
        DesktopApp app = DesktopApp.of("Example App", BuildInfo.ofClockVersion("26.1211.2154"), START);
        VBox content = Fx.on(() -> AboutBox.content(app));
        assertEquals(List.of("Example App", "Copyright © " + Year.now().getValue(), "Version: 26.1211.2154",
                "Built: 2026-12-11 21:54 UTC"), texts(content));
        List<ImageView> pictures = content.getChildren().stream()
                .filter(ImageView.class::isInstance).map(ImageView.class::cast).toList();
        assertEquals(1, pictures.size(), "Powered by IKE, and no icon for an application without one");
        assertFalse(pictures.getFirst().getImage().isError(), "Powered by IKE loads");
    }

    @Test
    void poweredByIkeOpensTheIkeNetworksSiteTheApplicationsWay() {
        List<URI> opened = new ArrayList<>();
        DesktopApp app = DesktopApp.of("Example App", BuildInfo.UNRECORDED, START).withOpen(opened::add);
        VBox content = Fx.on(() -> AboutBox.content(app));
        ImageView poweredByIke = content.getChildren().stream()
                .filter(ImageView.class::isInstance).map(ImageView.class::cast).findFirst().orElseThrow();
        Fx.on(() -> {
            poweredByIke.getOnMouseClicked().handle(null);
            return null;
        });
        assertEquals(List.of(StandardMenus.IKE_NETWORK), opened);
    }

    @Test
    void aDevelopmentRunSaysSo() {
        DesktopApp app = DesktopApp.of("Example App", BuildInfo.UNRECORDED, START);
        assertEquals(List.of("Example App", "Copyright © " + Year.now().getValue(), "Version: Development version"),
                texts(Fx.on(() -> AboutBox.content(app))));
    }

    @Test
    void itShowsTheApplicationsLargestIconFirst() {
        Image small = new WritableImage(16, 16);
        Image large = new WritableImage(256, 256);
        DesktopApp app = DesktopApp.of("Example App", BuildInfo.UNRECORDED, START).withIcons(List.of(small, large));
        Node first = Fx.on(() -> AboutBox.content(app)).getChildren().getFirst();
        assertTrue(first instanceof ImageView view && view.getImage() == large, String.valueOf(first));
        assertEquals("About Example App", Fx.on(() -> AboutBox.dialog(null, app).getTitle()));
    }
}
