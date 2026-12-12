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

import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.IkonResolver;

/**
 * How the glyphs are drawn: a glyph of an icon font as text in that font, and the window glyphs as a frame
 * with the part a window takes filled in.
 */
final class GlyphDrawings {

    /** The width of a line. On a half coordinate a line this wide fills one pixel row at the plain scale. */
    private static final double LINE = 1.1;

    /** The window frame's bounds: wider than high, as a window is. */
    private static final double FRAME_X = 1.5;
    private static final double FRAME_Y = 2.5;
    private static final double FRAME_WIDTH = 13;
    private static final double FRAME_HEIGHT = 10;

    /** The room inside the frame that a filled part may take, a gap in from the frame's line. */
    private static final double ROOM_X = 3.5;
    private static final double ROOM_Y = 4.5;
    private static final double ROOM_WIDTH = 9;
    private static final double ROOM_HEIGHT = 6;

    /** The gap between two filled parts that stand side by side or one above the other. */
    private static final double GAP = 1;

    /** How much fainter the second window of an arrangement is drawn. */
    private static final double FAINT = 0.4;

    private GlyphDrawings() {
    }

    /**
     * A glyph of an icon font, as text in that font. An application's icons elsewhere are often {@code FontIcon}s, which
     * take their font from a style; a glyph is drawn outside any window, where no style applies, so it
     * is given the font itself.
     */
    static Node fromFont(Ikon ikon, Color color) {
        Font font = (Font) IkonResolver.getInstance().resolve(ikon.getDescription()).getFont();
        Text glyph = new Text(Character.toString(ikon.getCode()));
        glyph.setFont(Font.font(font.getFamily(), Glyph.SIZE - 1));
        glyph.setFill(color);
        StackPane box = new StackPane(glyph);
        box.resize(Glyph.SIZE, Glyph.SIZE);
        return box;
    }

    private static Pane canvas(Node... shapes) {
        Pane pane = new Pane(shapes);
        pane.resize(Glyph.SIZE, Glyph.SIZE);
        return pane;
    }

    private static <T extends Shape> T line(T shape, Color color) {
        shape.setFill(null);
        shape.setStroke(color);
        shape.setStrokeWidth(LINE);
        shape.setStrokeLineCap(StrokeLineCap.ROUND);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return shape;
    }

    private static Rectangle rounded(double x, double y, double width, double height, double corner) {
        Rectangle rectangle = new Rectangle(x, y, width, height);
        rectangle.setArcWidth(corner * 2);
        rectangle.setArcHeight(corner * 2);
        return rectangle;
    }

    private static Rectangle frame(Color color) {
        return line(rounded(FRAME_X, FRAME_Y, FRAME_WIDTH, FRAME_HEIGHT, 2.2), color);
    }

    /** A window frame with parts of it filled in. */
    static Node window(Color color, Node... parts) {
        Pane pane = canvas(frame(color));
        pane.getChildren().addAll(parts);
        return pane;
    }

    /**
     * A filled part of the frame's room, given as shares of the room. An edge that is inside the room
     * stops half a gap short, so two parts that meet there never touch.
     */
    static Rectangle part(Color color, double x, double y, double width, double height, double opacity) {
        double left = ROOM_X + ROOM_WIDTH * x + (x > 0 ? GAP / 2 : 0);
        double right = ROOM_X + ROOM_WIDTH * (x + width) - (x + width < 1 ? GAP / 2 : 0);
        double top = ROOM_Y + ROOM_HEIGHT * y + (y > 0 ? GAP / 2 : 0);
        double bottom = ROOM_Y + ROOM_HEIGHT * (y + height) - (y + height < 1 ? GAP / 2 : 0);
        Rectangle part = rounded(left, top, right - left, bottom - top, 0.8);
        part.setFill(color.deriveColor(0, 1, 1, opacity));
        part.setStroke(null);
        return part;
    }

    /** The part of the room a place takes: the same shares it takes of a screen. */
    private static Rectangle part(Color color, WindowPlace place, double opacity) {
        Rectangle2D share = place.share();
        return part(color, share.getMinX(), share.getMinY(), share.getWidth(), share.getHeight(), opacity);
    }

    /** The frame with the part of it a place takes filled in. */
    static Node placed(Color color, WindowPlace place) {
        return window(color, part(color, place, 1));
    }

    /** The frame with each window's place filled in, the window in front's the darkest. */
    static Node arranged(Color color, WindowPlace.Arrangement arrangement) {
        Pane pane = canvas(frame(color));
        boolean all = arrangement.places().size() > 2;
        for (int index = 0; index < arrangement.places().size(); index++) {
            pane.getChildren().add(part(color, arrangement.places().get(index), index == 0 || all ? 1 : FAINT));
        }
        return pane;
    }

    /** The frame with a window in the middle of it, smaller than the frame. */
    static Node centered(Color color) {
        Rectangle middle = rounded(5.5, 5.5, 5, 4, 0.8);
        middle.setFill(color);
        middle.setStroke(null);
        return window(color, middle);
    }

    /** The frame, a filled strip at its left, and an arrow sending the window there. */
    static Node moveAndResize(Color color) {
        Rectangle strip = rounded(ROOM_X, ROOM_Y, 3, ROOM_HEIGHT, 0.8);
        strip.setFill(color);
        strip.setStroke(null);
        return window(color, strip,
                line(new Line(12, 7.5, 8.4, 7.5), color),
                line(new Polyline(9.8, 6.1, 8.4, 7.5, 9.8, 8.9), color));
    }

    /** A frame with a bar in it. */
    static Node minimize(Color color) {
        return canvas(frame(color), line(new Line(5.5, 7.5, 10.5, 7.5), color));
    }

    /** Four corners opening outwards around a small frame. */
    static Node zoom(Color color) {
        return canvas(
                line(new Polyline(1.5, 5.5, 1.5, 2.5, 4.5, 2.5), color),
                line(new Polyline(11.5, 2.5, 14.5, 2.5, 14.5, 5.5), color),
                line(new Polyline(14.5, 9.5, 14.5, 12.5, 11.5, 12.5), color),
                line(new Polyline(4.5, 12.5, 1.5, 12.5, 1.5, 9.5), color),
                line(rounded(5.5, 5.5, 5, 4, 0.8), color));
    }

    static Node close(Color color) {
        Line down = line(new Line(4.2, 4.2, 11.8, 11.8), color);
        Line up = line(new Line(4.2, 11.8, 11.8, 4.2), color);
        down.setStrokeWidth(LINE + 0.2);
        up.setStrokeWidth(LINE + 0.2);
        return canvas(down, up);
    }

    /** A frame in dashes: the window that is there and not shown. */
    static Node hide(Color color) {
        Rectangle dashed = frame(color);
        dashed.getStrokeDashArray().setAll(2.0, 1.7);
        return canvas(dashed);
    }

    /**
     * A window in front of another. For Hide Others the one behind is in dashes; for Show All both are
     * whole. Only the part of the one behind that the one in front leaves in view is drawn.
     */
    static Node twoWindows(Color color, boolean behindDashed) {
        Polyline behind = line(new Polyline(5.5, 9.5, 1.5, 9.5, 1.5, 2.5, 10.5, 2.5, 10.5, 6.5), color);
        if (behindDashed) {
            behind.getStrokeDashArray().setAll(2.0, 1.7);
        }
        return canvas(behind, line(rounded(5.5, 6.5, 9, 7, 2), color));
    }

    /** A rounded square with a cross in it. */
    static Node quit(Color color) {
        return canvas(
                line(rounded(2.5, 2.5, 11, 11, 2.8), color),
                line(new Line(5.8, 5.8, 10.2, 10.2), color),
                line(new Line(5.8, 10.2, 10.2, 5.8), color));
    }

    /** Scissors: two loops and two blades that cross. */
    static Node cut(Color color) {
        return canvas(
                line(new Circle(4.3, 4.5, 1.9), color),
                line(new Circle(4.3, 11.5, 1.9), color),
                line(new Line(5.9, 5.6, 13.6, 11.7), color),
                line(new Line(5.9, 10.4, 13.6, 4.3), color));
    }

    /** A selection in dashes around what it holds. */
    static Node selectAll(Color color) {
        Rectangle selection = line(rounded(2.5, 2.5, 11, 11, 1.8), color);
        selection.getStrokeDashArray().setAll(2.0, 1.7);
        Rectangle held = rounded(5.5, 5.5, 5, 5, 0.8);
        held.setFill(color);
        held.setStroke(null);
        return canvas(selection, held);
    }
}
