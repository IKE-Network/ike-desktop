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
 * src/test/java/dev/ikm/komet/desktop/MenuBarTest.java, and changed by IKE Network.
 */
package network.ike.desktop;

import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import network.ike.desktop.reports.ReportSettings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.kordamp.ikonli.unicons.UniconsLine;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The standard menu bar, built headless with Monocle: the menus in their order and their commands, every
 * separator separating something, no shortcut naming two commands, Help with or without Getting started and
 * always with About the IKE Network, the Edit commands on the focused text,
 * Close Window asking the window to close, the macOS Window menu putting windows in places, every command
 * with a glyph, and About, Settings and Quit leaving for the macOS app menu, which Monocle never has.
 */
class StandardMenusTest {

    private final List<String> done = new ArrayList<>();

    @BeforeAll
    static void startToolkit() throws Exception {
        Fx.start();
    }

    private DesktopApp app(boolean withSettings) {
        DesktopApp app = DesktopApp.of("Example App", BuildInfo.UNRECORDED, URI.create("https://example.org/start"))
                .withQuit(() -> done.add("quit"));
        return withSettings ? app.withSettings(() -> done.add("settings")) : app;
    }

    /** A window with a root the menu bar goes at the top of. */
    private record Window(Stage stage, BorderPane root) {
        Window() {
            this(new Stage(), new BorderPane());
            stage.setScene(new Scene(root, 300, 200));
        }
    }

    private MenuBar install(Window window, StandardMenus.Builder builder) {
        MenuBar bar = builder.build();
        window.root().setTop(bar);
        return bar;
    }

    private static List<String> titles(Menu menu) {
        return Fx.on(() -> menu.getItems().stream()
                .map(item -> item instanceof SeparatorMenuItem ? "—" : item.getText())
                .toList());
    }

    private static Menu menu(MenuBar bar, String title) {
        return Fx.on(() -> bar.getMenus().stream().filter(menu -> menu.getText().equals(title)).findFirst().orElseThrow());
    }

    private static MenuItem item(Menu menu, String text) {
        return menu.getItems().stream().filter(item -> text.equals(item.getText())).findFirst().orElseThrow();
    }

    private static void fire(Menu menu, String text) {
        Fx.on(() -> {
            item(menu, text).fire();
            return null;
        });
    }

    private static List<String> menuTitles(MenuBar bar) {
        return Fx.on(() -> bar.getMenus().stream().map(Menu::getText).toList());
    }

    @Test
    void theMenusAreInTheirOrderWithTheirCommands() {
        Window window = Fx.on(Window::new);
        Menu view = Fx.on(() -> new Menu("View", null, StandardGlyph.REFRESH.on(new MenuItem("Refresh"))));
        MenuBar bar = Fx.on(() -> install(window, StandardMenus.menuBar(window.stage(), app(true))
                .fileItems(List.of(StandardGlyph.OPEN.on(new MenuItem("Open Something"))))
                .settingsItems(List.of(StandardGlyph.PREFERENCES.on(new MenuItem("Other Preferences…"))))
                .menus(List.of(view))
                .helpItems(List.of(Glyph.of("guide", UniconsLine.BOOK_OPEN).on(new MenuItem("The Guide"))))));

        assertEquals(List.of("File", "Edit", "View", "Window", "Help"), menuTitles(bar));
        assertTrue(bar.isUseSystemMenuBar());
        assertEquals(List.of("Open Something", "—", "Close Window", "—", "Settings…", "Other Preferences…", "—", "Quit"),
                titles(menu(bar, "File")));
        assertEquals(List.of("Undo", "Redo", "—", "Cut", "Copy", "Paste", "—", "Select All"), titles(menu(bar, "Edit")));
        assertEquals(List.of("Getting started", "The Guide", "—", "About the IKE Network", "—", "About Example App"),
                titles(menu(bar, "Help")));
        assertEquals("Shortcut+W", item(menu(bar, "File"), "Close Window").getAccelerator().getName());
        assertEquals("Shortcut+Comma", item(menu(bar, "File"), "Settings…").getAccelerator().getName());
        assertEquals("Shortcut+Q", item(menu(bar, "File"), "Quit").getAccelerator().getName());
        bar.getMenus().forEach(menu -> assertTrue(separatorsSeparate(menu), menu.getText() + ": " + titles(menu)));
    }

    @Test
    void aPageBeforeTheWindowsHasNoEditAndNoWindowMenu() {
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, app(false)).withoutEdit().unlisted().build());
        assertEquals(List.of("File", "Help"), menuTitles(bar));
        assertEquals(List.of("Close Window", "—", "Quit"), titles(menu(bar, "File")));
        Menu file = menu(bar, "File");
        assertTrue(Fx.on(() -> item(file, "Close Window").isDisable()), "there is no window to close");
    }

    @Test
    void noTwoCommandsShareAShortcut() {
        Window window = Fx.on(Window::new);
        Menu view = Fx.on(() -> new Menu("View"));
        MenuBar bar = Fx.on(() -> install(window, StandardMenus.menuBar(window.stage(), app(true)).menus(List.of(view))));
        Map<KeyCombination, List<String>> byShortcut = new HashMap<>();
        Fx.on(() -> {
            bar.getMenus().forEach(menu -> commandsWithin(menu).stream()
                    .filter(item -> item.getAccelerator() != null)
                    .forEach(item -> byShortcut.computeIfAbsent(item.getAccelerator(), key -> new ArrayList<>())
                            .add(item.getText())));
            return null;
        });
        assertEquals(Map.of(), byShortcut.entrySet().stream().filter(entry -> entry.getValue().size() > 1)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
    }

    @Test
    void theApplicationsCommandsDoWhatTheApplicationSays() {
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, app(true)).unlisted().build());
        fire(menu(bar, "File"), "Settings…");
        fire(menu(bar, "File"), "Quit");
        assertEquals(List.of("settings", "quit"), done);
    }

    @Test
    void anApplicationWithAnAboutBoxOfItsOwnShowsThatOne() {
        DesktopApp ownAbout = app(false).withAbout(() -> done.add("about"));
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, ownAbout).unlisted().build());
        // Where the standard menus put it, and the app menu on macOS is given the same action.
        fire(menu(bar, "Help"), "About Example App");
        Fx.on(() -> {
            StandardMenus.about(null, ownAbout);
            return null;
        });
        assertEquals(List.of("about", "about"), done);
    }

    @Test
    void gettingStartedOpensItsPageTheApplicationsWay() {
        // As an application that runs in a web browser says how: the browser of the computer it runs on is
        // not the one its user is looking at.
        List<URI> opened = new ArrayList<>();
        DesktopApp inBrowser = app(false).runningInBrowser(true).withOpen(opened::add);
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, inBrowser).unlisted().build());
        fire(menu(bar, "Help"), "Getting started");
        assertEquals(List.of(URI.create("https://example.org/start")), opened);
    }

    @Test
    void anApplicationWithNoGettingStartedPageHasNoGettingStarted() {
        DesktopApp noPage = DesktopApp.of("Example App", BuildInfo.UNRECORDED);
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, noPage).unlisted().build());
        // Nothing comes before About the IKE Network, so no separator sets it apart.
        assertEquals(List.of("About the IKE Network", "—", "About Example App"), titles(menu(bar, "Help")));

        MenuBar withHelp = Fx.on(() -> StandardMenus.menuBar(null, noPage)
                .helpItems(List.of(Glyph.of("guide", UniconsLine.BOOK_OPEN).on(new MenuItem("The Guide"))))
                .unlisted().build());
        assertEquals(List.of("The Guide", "—", "About the IKE Network", "—", "About Example App"),
                titles(menu(withHelp, "Help")));
    }

    @Test
    void aboutTheIkeNetworkOpensTheNetworksSiteTheApplicationsWay() {
        List<URI> opened = new ArrayList<>();
        DesktopApp inBrowser = DesktopApp.of("Example App", BuildInfo.UNRECORDED).runningInBrowser(true)
                .withOpen(opened::add);
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, inBrowser).unlisted().build());
        fire(menu(bar, "Help"), "About the IKE Network");
        assertEquals(List.of(URI.create("https://ike.network")), opened);
    }

    @Test
    void anApplicationThatTakesProblemReportsHasThemInHelpAfterItsOwnHelp() {
        ReportSettings reports = ReportSettings.of("IKE-Network/ike-issues", "",
                new ReportSettings.Subject("Example App", "from:example", "example-report.yml", () -> ""));
        DesktopApp taking = DesktopApp.of("Example App", BuildInfo.UNRECORDED).withProblemReports(reports);
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, taking)
                .helpItems(List.of(Glyph.of("guide", UniconsLine.BOOK_OPEN).on(new MenuItem("The Guide"))))
                .unlisted().build());
        Menu help = menu(bar, "Help");
        assertEquals(List.of("The Guide", "—", "Report a Problem…", "Reported Problems", "—", "About the IKE Network",
                "—", "About Example App"), titles(help));
        assertTrue(separatorsSeparate(help), titles(help).toString());
        assertTrue(MenuIcons.glyphOf(item(help, "Report a Problem…")) != null);
        assertTrue(MenuIcons.glyphOf(item(help, "Reported Problems")) != null);

        // With nothing before them, no separator comes first.
        MenuBar alone = Fx.on(() -> StandardMenus.menuBar(null, taking).unlisted().build());
        assertEquals(List.of("Report a Problem…", "Reported Problems", "—", "About the IKE Network", "—",
                "About Example App"), titles(menu(alone, "Help")));

        // An application that does not take them has neither.
        MenuBar not = Fx.on(() -> StandardMenus.menuBar(null, DesktopApp.of("Example App", BuildInfo.UNRECORDED))
                .unlisted().build());
        assertTrue(titles(menu(not, "Help")).stream().noneMatch(title -> title.startsWith("Report")));
    }

    @Test
    void theApplicationsHelpBringsNoLooseSeparators() {
        // Separators of the application's own at the ends of its help would sit next to Help's own.
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, app(false))
                .helpItems(List.of(new SeparatorMenuItem(), new MenuItem("The Guide"), new SeparatorMenuItem()))
                .unlisted().build());
        Menu help = menu(bar, "Help");
        assertEquals(List.of("Getting started", "—", "The Guide", "—", "About the IKE Network", "—",
                "About Example App"), titles(help));
        assertTrue(separatorsSeparate(help), titles(help).toString());

        MenuBar onlySeparators = Fx.on(() -> StandardMenus.menuBar(null, DesktopApp.of("Example App",
                BuildInfo.UNRECORDED)).helpItems(List.of(new SeparatorMenuItem())).unlisted().build());
        assertEquals(List.of("About the IKE Network", "—", "About Example App"), titles(menu(onlySeparators, "Help")));
    }

    @Test
    void withNoAppMenuToReachAboutSettingsAndQuitStayInHelpAndFile() {
        assertEquals(MacAppMenu.State.UNAVAILABLE, MacAppMenu.state(), "Monocle has no app menu");
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, app(true)).unlisted().build());
        assertTrue(titles(menu(bar, "Help")).contains("About Example App"));
        assertTrue(titles(menu(bar, "File")).containsAll(List.of("Settings…", "Quit")));
    }

    @Test
    void onMacAboutSettingsAndQuitLeaveEveryMenuBarForTheAppMenu() {
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, app(true))
                .settingsItems(List.of(new MenuItem("Other Preferences…"))).unlisted().build());
        Fx.on(() -> {
            StandardMenus.withoutAppCommands(bar);
            return null;
        });
        assertEquals(List.of("Close Window", "—", "Other Preferences…"), titles(menu(bar, "File")));
        assertEquals(List.of("Getting started", "—", "About the IKE Network"), titles(menu(bar, "Help")));
        bar.getMenus().forEach(menu -> assertTrue(separatorsSeparate(menu), menu.getText() + ": " + titles(menu)));
    }

    @Test
    void onMacHelpKeepsAboutTheIkeNetworkWhenAboutLeaves() {
        // With no Getting started and no help of its own, About the IKE Network is all Help has left.
        MenuBar bar = Fx.on(() -> StandardMenus.menuBar(null, DesktopApp.of("Example App", BuildInfo.UNRECORDED))
                .unlisted().build());
        Fx.on(() -> {
            StandardMenus.withoutAppCommands(bar);
            return null;
        });
        assertEquals(List.of("About the IKE Network"), titles(menu(bar, "Help")));

        MenuBar withHelp = Fx.on(() -> StandardMenus.menuBar(null, DesktopApp.of("Example App", BuildInfo.UNRECORDED))
                .helpItems(List.of(new MenuItem("The Guide"))).unlisted().build());
        Fx.on(() -> {
            StandardMenus.withoutAppCommands(withHelp);
            return null;
        });
        assertEquals(List.of("The Guide", "—", "About the IKE Network"), titles(menu(withHelp, "Help")));
    }

    @Test
    void theEditCommandsActOnTheTextThatHasTheFocus() {
        TextField field = Fx.on(TextField::new);
        Window window = Fx.on(() -> {
            Window made = new Window();
            made.root().setCenter(field);
            made.stage().show();
            field.requestFocus();
            return made;
        });
        try {
            MenuBar bar = Fx.on(() -> install(window, StandardMenus.menuBar(window.stage(), app(false))));
            Menu edit = menu(bar, "Edit");
            Fx.on(() -> {
                StandardMenus.enableTextCommands(edit, window.stage());
                return null;
            });
            assertTrue(Fx.on(() -> item(edit, "Copy").isDisable()), "nothing is selected in an empty field");
            assertFalse(Fx.on(() -> item(edit, "Paste").isDisable()), "an editable field takes a paste");

            Fx.on(() -> {
                field.setText("travel request");
                StandardMenus.enableTextCommands(edit, window.stage());
                item(edit, "Select All").fire();
                StandardMenus.enableTextCommands(edit, window.stage());
                return null;
            });
            assertEquals("travel request", Fx.on(field::getSelectedText));
            assertFalse(Fx.on(() -> item(edit, "Copy").isDisable()));
            assertFalse(Fx.on(() -> item(edit, "Cut").isDisable()));
        } finally {
            hide(window);
        }
    }

    @Test
    void closeWindowAsksTheWindowToCloseAsItsButtonWould() {
        List<String> asked = new ArrayList<>();
        Window window = Fx.on(() -> {
            Window made = new Window();
            made.stage().setOnCloseRequest(event -> {
                asked.add("close");
                event.consume();
            });
            made.stage().show();
            return made;
        });
        MenuBar bar = Fx.on(() -> install(window, StandardMenus.menuBar(window.stage(), app(false))));
        fire(menu(bar, "File"), "Close Window");
        assertEquals(List.of("close"), asked);
        assertTrue(Fx.on(window.stage()::isShowing), "a window that refuses to close stays open");
        Menu file = menu(bar, "File");
        Fx.on(() -> {
            window.stage().setOnCloseRequest(null);
            item(file, "Close Window").fire();
            return null;
        });
        assertFalse(Fx.on(window.stage()::isShowing));
    }

    /**
     * On macOS a window or dialog that has an owner and no menu bar of its own shows its owner's menus in
     * the screen's menu bar, so the owner's Close Window is the one a person reaches while that window is in
     * front. It must close the window in front, not the owner behind it.
     */
    @Test
    void closeWindowAsksTheWindowInFrontWhenThatWindowShowsItsOwnersMenus() {
        Window owner = Fx.on(() -> {
            Window made = new Window();
            made.stage().show();
            return made;
        });
        MenuBar bar = Fx.on(() -> install(owner, StandardMenus.menuBar(owner.stage(), app(false))));
        Stage owned = Fx.on(() -> {
            Stage made = new Stage();
            made.initOwner(owner.stage());
            made.setScene(new Scene(new BorderPane(), 200, 100));
            made.show();
            made.requestFocus();
            return made;
        });
        try {
            assertTrue(Fx.on(owned::isFocused), "the owned window is in front");
            fire(menu(bar, "File"), "Close Window");
            assertFalse(Fx.on(owned::isShowing), "the window in front closed");
            assertTrue(Fx.on(owner.stage()::isShowing), "its owner stayed open");

            Fx.on(() -> {
                owned.show();
                owned.requestFocus();
                return null;
            });
            assertTrue(Fx.on(owned::isFocused), "the owned window is in front again");
            fire(menu(bar, "Window"), "Close");
            assertFalse(Fx.on(owned::isShowing), "Window > Close closed the window in front too");
            assertTrue(Fx.on(owner.stage()::isShowing), "and its owner stayed open");
        } finally {
            Fx.on(() -> {
                owned.hide();
                return null;
            });
            hide(owner);
        }
    }

    @Test
    void theWindowMenuHasTheSystemsCommandsAndThenTheOpenWindows() {
        Window window = Fx.on(Window::new);
        MenuBar bar = Fx.on(() -> {
            window.stage().setTitle("A window of its own");
            return install(window, StandardMenus.menuBar(window.stage(), app(false)));
        });
        Menu windowMenu = menu(bar, "Window");
        List<String> commands = Fx.on(() -> windowMenu.getItems().stream()
                .filter(item -> !(item instanceof SeparatorMenuItem)).map(MenuItem::getText).toList());
        List<String> systems = List.of("Close", "Minimize", "Zoom", "Fill", "Center", "Move & Resize",
                "Bring All to Front", "Cycle Through Windows");
        assertEquals(systems, commands.subList(0, systems.size()));
        List<String> windows = commands.subList(systems.size(), commands.size());
        assertTrue(windows.contains("A window of its own"), windows.toString());
        assertTrue(separatorsSeparate(windowMenu));

        Menu moveAndResize = submenu(windowMenu, "Move & Resize");
        assertEquals(List.of("Halves", "Left", "Right", "Top", "Bottom",
                "Quarters", "Top Left", "Top Right", "Bottom Left", "Bottom Right",
                "Arrange", "Left & Right", "Right & Left", "Top & Bottom", "Bottom & Top", "Quarters",
                "Return to Previous Size"), Fx.on(() -> moveAndResize.getItems().stream()
                .filter(item -> !(item instanceof SeparatorMenuItem))
                .map(MenuItem::getText)
                .toList()));
        assertTrue(separatorsSeparate(moveAndResize));
        // The three headings name their groups and are no commands.
        assertEquals(List.of("Halves", "Quarters", "Arrange"), Fx.on(() -> moveAndResize.getItems().stream()
                .filter(item -> item.getProperties().containsKey(WindowMenu.HEADING))
                .peek(heading -> assertTrue(heading.isDisable(), heading.getText()))
                .map(MenuItem::getText)
                .toList()));
    }

    @Test
    void theWindowMenuPutsItsWindowInAPlaceAndTakesItBack() {
        Window window = Fx.on(Window::new);
        Rectangle2D start = new Rectangle2D(130, 150, 420, 310);
        MenuBar bar = Fx.on(() -> {
            show(window, start);
            return install(window, StandardMenus.menuBar(window.stage(), app(false)));
        });
        try {
            Menu windowMenu = menu(bar, "Window");
            Menu moveAndResize = submenu(windowMenu, "Move & Resize");
            Rectangle2D area = Fx.on(() -> WindowPlacer.areaOf(window.stage()));

            assertFalse(enabledWhenOpened(windowMenu, moveAndResize).contains("Return to Previous Size"),
                    "no place was chosen yet, so there is no size to go back to");

            fire(moveAndResize, "Left");
            assertEquals(WindowPlace.LEFT.bounds(area, start), bounds(window));
            fire(windowMenu, "Fill");
            assertEquals(area, bounds(window));
            assertTrue(enabledWhenOpened(windowMenu, moveAndResize).contains("Return to Previous Size"));

            fire(moveAndResize, "Return to Previous Size");
            assertEquals(start, bounds(window));
            assertFalse(enabledWhenOpened(windowMenu, moveAndResize).contains("Return to Previous Size"));

            fire(windowMenu, "Center");
            Rectangle2D centered = bounds(window);
            assertEquals(start.getWidth(), centered.getWidth());
            assertEquals(start.getHeight(), centered.getHeight());
            assertEquals(area.getMinX() + area.getWidth() / 2, centered.getMinX() + centered.getWidth() / 2, 0.5);
        } finally {
            hide(window);
        }
    }

    @Test
    void anArrangementNeedsASecondWindowAndPlacesThisWindowFirst() {
        Window front = Fx.on(Window::new);
        Window behind = Fx.on(Window::new);
        Rectangle2D start = new Rectangle2D(100, 120, 400, 300);
        MenuBar frontBar = Fx.on(() -> {
            show(front, start);
            return install(front, StandardMenus.menuBar(front.stage(), app(false)));
        });
        try {
            Menu windowMenu = menu(frontBar, "Window");
            Menu moveAndResize = submenu(windowMenu, "Move & Resize");
            Set<String> alone = enabledWhenOpened(windowMenu, moveAndResize);
            assertFalse(alone.contains("Left & Right") || alone.contains("Top & Bottom"), alone.toString());
            assertTrue(alone.containsAll(Set.of("Left", "Right", "Top Left")), alone.toString());

            Fx.on(() -> {
                show(behind, new Rectangle2D(160, 180, 380, 280));
                return install(behind, StandardMenus.menuBar(behind.stage(), app(false)));
            });
            // A new window rebuilds every Window menu.
            Menu rebuilt = submenu(menu(frontBar, "Window"), "Move & Resize");
            Set<String> together = enabledWhenOpened(menu(frontBar, "Window"), rebuilt);
            assertTrue(together.containsAll(Set.of("Left & Right", "Right & Left", "Top & Bottom", "Bottom & Top")),
                    together.toString());

            Rectangle2D area = Fx.on(() -> WindowPlacer.areaOf(front.stage()));
            fire(rebuilt, "Right & Left");
            assertEquals(WindowPlace.RIGHT.bounds(area, start), bounds(front));
            assertEquals(WindowPlace.LEFT.bounds(area, start), bounds(behind));
        } finally {
            hide(front);
            hide(behind);
        }
    }

    @Test
    void everyCommandHasAGlyph() {
        Window window = Fx.on(Window::new);
        MenuBar bar = Fx.on(() -> install(window, StandardMenus.menuBar(window.stage(), app(true))));
        List<String> without = Fx.on(() -> bar.getMenus().stream()
                .flatMap(menu -> commandsWithin(menu).stream())
                // The open windows are listed with a check mark for the one in front, as the system lists them.
                .filter(item -> !(item instanceof CheckMenuItem))
                .filter(item -> MenuIcons.glyphOf(item) == null)
                .map(MenuItem::getText)
                .toList());
        assertEquals(List.of(), without, "commands with no glyph");

        // Where the menus are the system's, on macOS, each command shows its glyph as an image, the one
        // kind of graphic JavaFX hands on to the system's menu.
        List<String> notShown = Fx.on(() -> bar.getMenus().stream()
                .flatMap(menu -> commandsWithin(menu).stream())
                .filter(item -> MenuIcons.glyphOf(item) != null)
                .filter(item -> (item.getGraphic() instanceof ImageView) != MenuIcons.inMenus())
                .map(MenuItem::getText)
                .toList());
        assertEquals(List.of(), notShown, "glyphs shown on macOS and nowhere else");
    }

    /** Whether no separator is first or last in a menu, or next to another. */
    private static boolean separatorsSeparate(Menu menu) {
        List<MenuItem> items = Fx.on(() -> List.copyOf(menu.getItems()));
        for (int index = 0; index < items.size(); index++) {
            if (items.get(index) instanceof SeparatorMenuItem
                    && (index == 0 || index == items.size() - 1 || items.get(index - 1) instanceof SeparatorMenuItem)) {
                return false;
            }
        }
        return true;
    }

    /** A menu's commands and those of its submenus: every item but separators, headings and the submenus. */
    private static List<MenuItem> commandsWithin(Menu menu) {
        List<MenuItem> commands = new ArrayList<>();
        for (MenuItem item : menu.getItems()) {
            if (item instanceof Menu submenu) {
                commands.addAll(commandsWithin(submenu));
            } else if (!(item instanceof SeparatorMenuItem) && !item.getProperties().containsKey(WindowMenu.HEADING)) {
                commands.add(item);
            }
        }
        return commands;
    }

    private static Menu submenu(Menu menu, String name) {
        return (Menu) Fx.on(() -> item(menu, name));
    }

    /** Puts a window on the screen at the given bounds. */
    private static void show(Window window, Rectangle2D at) {
        window.stage().setX(at.getMinX());
        window.stage().setY(at.getMinY());
        window.stage().setWidth(at.getWidth());
        window.stage().setHeight(at.getHeight());
        window.stage().show();
    }

    private static void hide(Window window) {
        Fx.on(() -> {
            window.stage().hide();
            return null;
        });
    }

    /** The window's bounds once the toolkit has run what the last change left for later. */
    private static Rectangle2D bounds(Window window) {
        Fx.on(() -> null);
        return Fx.on(() -> WindowPlacer.boundsOf(window.stage()));
    }

    /** The commands of a submenu that are enabled when the menu it is in opens. */
    private static Set<String> enabledWhenOpened(Menu menu, Menu submenu) {
        return Fx.on(() -> {
            menu.show();
            Set<String> enabled = submenu.getItems().stream()
                    .filter(item -> !(item instanceof SeparatorMenuItem) && !item.isDisable())
                    .map(MenuItem::getText)
                    .collect(Collectors.toSet());
            menu.hide();
            return enabled;
        });
    }
}
