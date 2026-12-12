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
 * src/main/java/dev/ikm/komet/desktop/MenuGlyph.java, and changed by IKE Network.
 */
package network.ike.desktop;

import javafx.scene.Node;
import javafx.scene.control.MenuItem;
import javafx.scene.paint.Color;
import org.kordamp.ikonli.Ikon;

import java.util.Objects;
import java.util.Optional;

/**
 * The picture beside a command in a menu, as the menus of macOS have one beside each of theirs: shown there,
 * and left out of the menus drawn in a window on Windows and Linux. The standard commands have theirs
 * ({@link StandardGlyph}); an application gives its own commands one with {@link #of(String, Ikon)} or a
 * drawing of its own.
 *
 * <p>A glyph is drawn in a square of {@link #SIZE} units, in one colour: dark for a light menu, light for a
 * dark one. macOS draws it as it is, so it is drawn again when the system's appearance changes.
 */
public interface Glyph {

    /** A glyph's width and height in a menu, in points. */
    int SIZE = 16;

    /**
     * The glyph's name, which with its class tells it apart from every other glyph.
     *
     * @return the name
     */
    String name();

    /**
     * Draws the glyph, on the JavaFX application thread.
     *
     * @param color the one colour to draw it in
     * @return a node {@link #SIZE} units wide and high
     */
    Node draw(Color color);

    /**
     * Gives a command this glyph: the command keeps it, and shows it where menus have pictures.
     *
     * @param item the command
     * @param <T>  the kind of menu item
     * @return the command
     */
    default <T extends MenuItem> T on(T item) {
        return MenuIcons.mark(item, this);
    }

    /**
     * The glyph beside a command: the one it was given with {@link #on(MenuItem)}. An application's test
     * can ask it of each of its commands, to see that none was left without.
     *
     * @param item the command
     * @return its glyph, or empty when it was given none
     */
    static Optional<Glyph> beside(MenuItem item) {
        return Optional.ofNullable(MenuIcons.glyphOf(item));
    }

    /**
     * A glyph of an icon font: the Unicons line set's, to match the standard glyphs.
     *
     * @param name a name that tells it apart from the application's other glyphs
     * @param ikon the icon
     * @return the glyph
     */
    static Glyph of(String name, Ikon ikon) {
        return new IkonGlyph(name, ikon);
    }

    /**
     * A glyph of an icon font.
     *
     * @param name its name
     * @param ikon its icon
     */
    record IkonGlyph(String name, Ikon ikon) implements Glyph {

        /**
         * Checks the values.
         *
         * @param name its name
         * @param ikon its icon
         */
        public IkonGlyph {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(ikon, "ikon");
        }

        @Override
        public Node draw(Color color) {
            return GlyphDrawings.fromFont(ikon, color);
        }
    }
}
