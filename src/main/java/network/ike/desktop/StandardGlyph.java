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
import javafx.scene.paint.Color;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.unicons.UniconsLine;

import java.util.function.Function;

/**
 * The glyphs of the standard commands, and of commands many applications have, in the plain line style of
 * the system's own: most come from the Unicons line set, and the ones that show a window and where it goes
 * are drawn, a frame with the part the window takes filled in, as the system draws them. The system's own
 * symbols can only be had by native code.
 */
public enum StandardGlyph implements Glyph {

    // The app menu
    /** About the application. */
    ABOUT(UniconsLine.INFO_CIRCLE),
    /** Settings…. */
    SETTINGS(UniconsLine.SETTING),
    /** Hide the application. */
    HIDE(GlyphDrawings::hide),
    /** Hide the other applications. */
    HIDE_OTHERS(color -> GlyphDrawings.twoWindows(color, true)),
    /** Show every application. */
    SHOW_ALL(color -> GlyphDrawings.twoWindows(color, false)),
    /** Quit. */
    QUIT(GlyphDrawings::quit),

    // File
    /** Open something. */
    OPEN(UniconsLine.FOLDER_OPEN),
    /** Save. */
    SAVE(UniconsLine.SAVE),
    /** Import. */
    IMPORT(UniconsLine.IMPORT),
    /** Export. */
    EXPORT(UniconsLine.EXPORT),
    /** Preferences other than Settings…. */
    PREFERENCES(UniconsLine.SLIDERS_V),

    // Edit
    /** Undo. */
    UNDO(UniconsLine.CORNER_UP_LEFT_ALT),
    /** Redo. */
    REDO(UniconsLine.CORNER_UP_RIGHT_ALT),
    /** Cut. */
    CUT(GlyphDrawings::cut),
    /** Copy. */
    COPY(UniconsLine.COPY),
    /** Paste. */
    PASTE(UniconsLine.CLIPBOARD),
    /** Select All. */
    SELECT_ALL(GlyphDrawings::selectAll),

    // View
    /** Read again what a window shows. */
    REFRESH(UniconsLine.REFRESH),

    // Help
    /** Getting started. */
    GETTING_STARTED(UniconsLine.QUESTION_CIRCLE),
    /** About the IKE Network: its site. */
    IKE_NETWORK(UniconsLine.GLOBE),
    /** A help book ({@link HelpPage}). */
    HELP_BOOK(UniconsLine.BOOK_OPEN),
    /** Report a Problem…. */
    REPORT_A_PROBLEM(UniconsLine.COMMENT_ALT_EXCLAMATION),
    /** Reported Problems. */
    REPORTED_PROBLEMS(UniconsLine.LIST_UL),

    // Window
    /** Close the window. */
    CLOSE(GlyphDrawings::close),
    /** Minimize the window. */
    MINIMIZE(GlyphDrawings::minimize),
    /** Zoom the window. */
    ZOOM(GlyphDrawings::zoom),
    /** Fill the screen with the window. */
    FILL(color -> GlyphDrawings.placed(color, WindowPlace.FILL)),
    /** Center the window. */
    CENTER(GlyphDrawings::centered),
    /** The Move &amp; Resize submenu. */
    MOVE_AND_RESIZE(GlyphDrawings::moveAndResize),
    /** Bring All to Front. */
    BRING_ALL_TO_FRONT(UniconsLine.LAYER_GROUP),
    /** Cycle Through Windows. */
    CYCLE(UniconsLine.REPEAT),
    /** Return to Previous Size. */
    RETURN_TO_PREVIOUS_SIZE(UniconsLine.HISTORY),
    /** The left half. */
    LEFT(color -> GlyphDrawings.placed(color, WindowPlace.LEFT)),
    /** The right half. */
    RIGHT(color -> GlyphDrawings.placed(color, WindowPlace.RIGHT)),
    /** The top half. */
    TOP(color -> GlyphDrawings.placed(color, WindowPlace.TOP)),
    /** The bottom half. */
    BOTTOM(color -> GlyphDrawings.placed(color, WindowPlace.BOTTOM)),
    /** The top left quarter. */
    TOP_LEFT(color -> GlyphDrawings.placed(color, WindowPlace.TOP_LEFT)),
    /** The top right quarter. */
    TOP_RIGHT(color -> GlyphDrawings.placed(color, WindowPlace.TOP_RIGHT)),
    /** The bottom left quarter. */
    BOTTOM_LEFT(color -> GlyphDrawings.placed(color, WindowPlace.BOTTOM_LEFT)),
    /** The bottom right quarter. */
    BOTTOM_RIGHT(color -> GlyphDrawings.placed(color, WindowPlace.BOTTOM_RIGHT)),
    /** Two windows, left and right. */
    LEFT_AND_RIGHT(color -> GlyphDrawings.arranged(color, WindowPlace.Arrangement.LEFT_AND_RIGHT)),
    /** Two windows, right and left. */
    RIGHT_AND_LEFT(color -> GlyphDrawings.arranged(color, WindowPlace.Arrangement.RIGHT_AND_LEFT)),
    /** Two windows, top and bottom. */
    TOP_AND_BOTTOM(color -> GlyphDrawings.arranged(color, WindowPlace.Arrangement.TOP_AND_BOTTOM)),
    /** Two windows, bottom and top. */
    BOTTOM_AND_TOP(color -> GlyphDrawings.arranged(color, WindowPlace.Arrangement.BOTTOM_AND_TOP)),
    /** Four windows, one in each quarter. */
    QUARTERS(color -> GlyphDrawings.arranged(color, WindowPlace.Arrangement.QUARTERS));

    private final Function<Color, Node> drawing;

    StandardGlyph(Ikon ikon) {
        this(color -> GlyphDrawings.fromFont(ikon, color));
    }

    StandardGlyph(Function<Color, Node> drawing) {
        this.drawing = drawing;
    }

    @Override
    public Node draw(Color color) {
        return drawing.apply(color);
    }

    /**
     * The glyph of a place in the Window menu.
     *
     * @param place the place
     * @return its glyph
     */
    static StandardGlyph of(WindowPlace place) {
        return valueOf(place.name());
    }

    /**
     * The glyph of an arrangement in the Window menu.
     *
     * @param arrangement the arrangement
     * @return its glyph
     */
    static StandardGlyph of(WindowPlace.Arrangement arrangement) {
        return valueOf(arrangement.name());
    }
}
