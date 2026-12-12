/*
 * Copyright © 2015 Integrated Knowledge Management (support@ikm.dev)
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
 *
 * Copied on 2026-12-11 from komet-desktop (https://github.com/ikmdev/komet-desktop),
 * src/test/java/dev/ikm/komet/desktop/MenuIconsTest.java, and changed by IKE Network.
 */
package network.ike.desktop;

import javafx.scene.control.MenuItem;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.kordamp.ikonli.unicons.UniconsLine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The glyphs of the commands as the pictures macOS shows beside them: each is drawn at one and at two pixels
 * to a point, in one colour for a light menu and one for a dark menu, and reaches a menu item as an image
 * file JavaFX can load. An application's own glyph is drawn as the standard ones are.
 */
class GlyphTest {

    @BeforeAll
    static void startToolkit() throws Exception {
        Fx.start();
    }

    private static List<Glyph> everyGlyph() {
        List<Glyph> glyphs = new ArrayList<>(Arrays.asList(StandardGlyph.values()));
        glyphs.add(Glyph.of("an application's own", UniconsLine.SERVER_NETWORK));
        return glyphs;
    }

    @Test
    void everyGlyphIsDrawnAtBothSizesAndInBothColours() {
        List<String> empty = new ArrayList<>();
        for (Glyph glyph : everyGlyph()) {
            for (int scale : List.of(1, 2)) {
                for (boolean dark : List.of(false, true)) {
                    WritableImage image = Fx.on(() -> MenuIcons.render(glyph, dark, scale));
                    assertEquals(Glyph.SIZE * scale, (int) image.getWidth(), glyph.name());
                    assertEquals(Glyph.SIZE * scale, (int) image.getHeight(), glyph.name());
                    Ink ink = ink(image);
                    if (ink.pixels < 8 * scale) {
                        empty.add(glyph.name() + " x" + scale + (dark ? " dark" : " light") + ": " + ink.pixels + " pixels");
                    }
                    // Dark menus have light glyphs, light menus dark ones, and nothing else is drawn.
                    assertTrue(dark ? ink.brightest > 0.8 && ink.darkest > 0.8 : ink.brightest < 0.2,
                            glyph.name() + (dark ? " dark: " : " light: ") + ink);
                }
            }
        }
        assertEquals(List.of(), empty, "glyphs that draw nothing, or next to nothing");
    }

    @Test
    void noTwoPlacesOrArrangementsShareAPicture() {
        List<StandardGlyph> places = List.of(StandardGlyph.FILL, StandardGlyph.CENTER, StandardGlyph.LEFT,
                StandardGlyph.RIGHT, StandardGlyph.TOP, StandardGlyph.BOTTOM, StandardGlyph.TOP_LEFT,
                StandardGlyph.TOP_RIGHT, StandardGlyph.BOTTOM_LEFT, StandardGlyph.BOTTOM_RIGHT,
                StandardGlyph.LEFT_AND_RIGHT, StandardGlyph.RIGHT_AND_LEFT, StandardGlyph.TOP_AND_BOTTOM,
                StandardGlyph.BOTTOM_AND_TOP, StandardGlyph.QUARTERS);
        List<String> pictures = places.stream()
                .map(glyph -> Arrays.toString(Fx.on(() -> MenuIcons.pixels(glyph, false, 2))))
                .toList();
        assertEquals(pictures.size(), pictures.stream().distinct().count(), "two places share a picture");
    }

    @Test
    void aGlyphReachesAMenuItemAsAnImageOfItsSizeInPoints() {
        Image image = Fx.on(() -> MenuIcons.image(StandardGlyph.LEFT, false));
        assertNotNull(image, "the image could not be made; the log says why");
        assertFalse(image.isError());
        // Its size in points whatever the screen: twice the pixels on a Retina screen, at the same size.
        assertEquals(Glyph.SIZE, image.getWidth());
        assertEquals(Glyph.SIZE, image.getHeight());
        assertTrue(ink(image).pixels > 0);
        // One image for each glyph and appearance, however many menus show it.
        assertSame(image, Fx.on(() -> MenuIcons.image(StandardGlyph.LEFT, false)));
        assertNotSame(image, Fx.on(() -> MenuIcons.image(StandardGlyph.LEFT, true)));
        // Two glyphs of the same name in different kinds are two pictures.
        assertNotSame(image, Fx.on(() -> MenuIcons.image(Glyph.of("LEFT", UniconsLine.ARROW_LEFT), false)));
    }

    @Test
    void aCommandKeepsItsGlyphAndShowsItOnlyWhereMenusHavePictures() {
        Glyph own = Glyph.of("fleet", UniconsLine.SERVER_NETWORK);
        MenuItem item = Fx.on(() -> own.on(new MenuItem("Fleet")));
        assertSame(own, MenuIcons.glyphOf(item));
        assertEquals(MenuIcons.inMenus(), item.getGraphic() instanceof ImageView);
        assertEquals(null, MenuIcons.glyphOf(new MenuItem("none")));
    }

    @Test
    void anApplicationCanAskWhichGlyphIsBesideACommand() {
        Glyph own = Glyph.of("fleet", UniconsLine.SERVER_NETWORK);
        MenuItem item = Fx.on(() -> own.on(new MenuItem("Fleet")));
        assertEquals(Optional.of(own), Glyph.beside(item));
        assertEquals(Optional.of(StandardGlyph.SAVE), Glyph.beside(Fx.on(() -> StandardGlyph.SAVE.on(new MenuItem("Save")))));
        assertEquals(Optional.empty(), Glyph.beside(new MenuItem("none")));
    }

    @Test
    void thePngWrittenForAGlyphHoldsItsPixels() {
        WritableImage drawn = Fx.on(() -> MenuIcons.render(StandardGlyph.QUARTERS, false, 2));
        Image read = new Image(new ByteArrayInputStream(MenuIcons.png(drawn)));
        assertFalse(read.isError(), () -> String.valueOf(read.getException()));
        assertEquals(drawn.getWidth(), read.getWidth());
        assertEquals(drawn.getHeight(), read.getHeight());
        PixelReader expected = drawn.getPixelReader();
        PixelReader actual = read.getPixelReader();
        for (int y = 0; y < drawn.getHeight(); y++) {
            for (int x = 0; x < drawn.getWidth(); x++) {
                int want = expected.getArgb(x, y);
                int got = actual.getArgb(x, y);
                // A pixel that shows nothing has no colour worth comparing.
                if ((want >>> 24) != 0 || (got >>> 24) != 0) {
                    assertEquals(Integer.toHexString(want), Integer.toHexString(got), "pixel " + x + "," + y);
                }
            }
        }
    }

    /**
     * Writes every standard glyph to one picture, on a light and on a dark ground at four times the size,
     * for a person to look over: {@code target/menu-glyphs.png}.
     */
    @Test
    void theGlyphsCanBeLookedOverInOnePicture() throws IOException {
        List<Glyph> glyphs = everyGlyph();
        int scale = 4;
        int cell = (Glyph.SIZE + 8) * scale;
        int columns = 12;
        int rows = (glyphs.size() + columns - 1) / columns;
        WritableImage sheet = new WritableImage(columns * cell, rows * cell * 2);
        PixelWriter writer = sheet.getPixelWriter();
        for (int half = 0; half < 2; half++) {
            boolean dark = half == 1;
            Color ground = dark ? Color.web("#2b2b2d") : Color.web("#f4f4f6");
            for (int y = 0; y < rows * cell; y++) {
                for (int x = 0; x < columns * cell; x++) {
                    writer.setColor(x, half * rows * cell + y, ground);
                }
            }
            for (int index = 0; index < glyphs.size(); index++) {
                Glyph glyph = glyphs.get(index);
                WritableImage image = Fx.on(() -> MenuIcons.render(glyph, dark, scale));
                PixelReader reader = image.getPixelReader();
                int left = (index % columns) * cell + 4 * scale;
                int top = half * rows * cell + (index / columns) * cell + 4 * scale;
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        Color ink = reader.getColor(x, y);
                        writer.setColor(left + x, top + y, ground.interpolate(
                                Color.color(ink.getRed(), ink.getGreen(), ink.getBlue()), ink.getOpacity()));
                    }
                }
            }
        }
        Path file = Path.of("target", "menu-glyphs.png");
        Files.createDirectories(file.getParent());
        Files.write(file, MenuIcons.png(sheet));
        assertTrue(Files.size(file) > 1000);
    }

    /** What an image shows: how many pixels are drawn at all, and how light and dark the drawn ones are. */
    private record Ink(int pixels, double brightest, double darkest) {
    }

    private static Ink ink(Image image) {
        PixelReader reader = image.getPixelReader();
        int pixels = 0;
        double brightest = 0;
        double darkest = 1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                Color color = reader.getColor(x, y);
                if (color.getOpacity() > 0.2) {
                    pixels++;
                    brightest = Math.max(brightest, color.getBrightness());
                    darkest = Math.min(darkest, color.getBrightness());
                }
            }
        }
        return new Ink(pixels, brightest, darkest);
    }
}
