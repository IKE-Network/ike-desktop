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
 *
 * Copied on 2026-12-11 from komet-desktop (https://github.com/ikmdev/komet-desktop),
 * src/main/java/dev/ikm/komet/desktop/AppMenu.java, and changed by IKE Network.
 */
package network.ike.desktop;

import javafx.application.Platform;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import network.ike.desktop.reports.ProblemReports;
import network.ike.desktop.reports.ReportDraft;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The menu bar every window of an IKE desktop application has, defined once, so each window offers the same
 * menus in the same order on every platform: in the window on Windows and Linux, and in the screen's menu bar
 * on macOS, which the window in front supplies.
 * <ul>
 *   <li>File: the window's own commands, Close Window, Settings… and the application's other settings, and
 *       Quit;</li>
 *   <li>Edit: Undo, Redo, Cut, Copy, Paste and Select All, on the text that has the focus;</li>
 *   <li>the application's own menus, View first;</li>
 *   <li>Window: the macOS Window menu ({@link WindowMenu});</li>
 *   <li>Help: Getting started, for an application with a getting-started page, the application's own help,
 *       Report a Problem… and Reported Problems, for an application that takes problem reports, About the IKE
 *       Network, and About.</li>
 * </ul>
 * Each command has a glyph ({@link Glyph}), which the menus of macOS show beside it as the system's own menus
 * do; the menus drawn in a window on Windows and Linux leave it out.
 *
 * <p>On macOS, About, Settings and Quit go in the app menu instead, the one named after the application, as
 * on every Mac app: {@link MacAppMenu} puts them there once the first window is shown, and each menu bar then
 * drops its own. Elsewhere, and on a Mac where the app menu cannot be reached, About is in Help and Settings
 * and Quit are in File.
 */
public final class StandardMenus {

    /** The key About, Settings and Quit are marked with, the commands that go in the app menu on macOS. */
    static final String APP_COMMAND = "network.ike.desktop.appCommand";

    /** The IKE Network's site, which Help's About the IKE Network and the About box's Powered by IKE open. */
    public static final URI IKE_NETWORK = URI.create("https://ike.network");

    /** The key an Edit item keeps its {@link TextCommand} under, for the menu to enable it as it opens. */
    private static final String TEXT_COMMAND = "network.ike.desktop.textCommand";

    private StandardMenus() {
    }

    /**
     * Starts the menu bar of a window.
     *
     * @param stage the window the menu bar is for, which Close Window and the dialogs act on; {@code null}
     *              for a page shown before the application has a window of its own
     * @param app   the application
     * @return the menu bar's builder
     */
    public static Builder menuBar(Stage stage, DesktopApp app) {
        return new Builder(stage, app);
    }

    /**
     * Builds a window's menu bar: what it holds besides the standard commands.
     */
    public static final class Builder {

        private final Stage stage;
        private final DesktopApp app;
        private final List<MenuItem> fileItems = new ArrayList<>();
        private final List<MenuItem> settingsItems = new ArrayList<>();
        private final List<Menu> menus = new ArrayList<>();
        private final List<MenuItem> helpItems = new ArrayList<>();
        private boolean edit = true;
        private boolean listed = true;

        private Builder(Stage stage, DesktopApp app) {
            this.stage = stage;
            this.app = app;
        }

        /**
         * The window's own commands, first in File.
         *
         * @param items the commands
         * @return this builder
         */
        public Builder fileItems(List<? extends MenuItem> items) {
            fileItems.addAll(items);
            return this;
        }

        /**
         * The application's settings other than Settings…, after it in File. They stay in File on macOS.
         *
         * @param items the commands
         * @return this builder
         */
        public Builder settingsItems(List<? extends MenuItem> items) {
            settingsItems.addAll(items);
            return this;
        }

        /**
         * The application's own menus, after Edit and before Window: View first, as on every Mac app.
         *
         * @param own the menus
         * @return this builder
         */
        public Builder menus(List<Menu> own) {
            menus.addAll(own);
            return this;
        }

        /**
         * The application's own help, after Getting started and before About the IKE Network: the commands
         * of its help books ({@link HelpPage#command}), say.
         *
         * @param items the commands
         * @return this builder
         */
        public Builder helpItems(List<? extends MenuItem> items) {
            helpItems.addAll(items);
            return this;
        }

        /**
         * Leaves Edit out, for a page that has no text to edit yet.
         *
         * @return this builder
         */
        public Builder withoutEdit() {
            edit = false;
            return this;
        }

        /**
         * Leaves the window out of the Window menus, and gives it none: a page shown before the application
         * has its windows.
         *
         * @return this builder
         */
        public Builder unlisted() {
            listed = false;
            return this;
        }

        /**
         * Builds the menu bar, set to use the system's menu bar where the platform has one, and lists the
         * window in every window's Window menu.
         *
         * @return the menu bar, to be put at the top of the window
         */
        public MenuBar build() {
            boolean windowMenu = listed && stage != null;
            MenuBar menuBar = new MenuBar(fileMenu());
            if (edit) {
                menuBar.getMenus().add(editMenu(stage));
            }
            menuBar.getMenus().addAll(menus);
            if (windowMenu) {
                menuBar.getMenus().add(new Menu(WindowMenu.TITLE));
            }
            menuBar.getMenus().add(helpMenu());
            menuBar.setUseSystemMenuBar(true);
            MacAppMenu.whenInstalled(() -> withoutAppCommands(menuBar));
            MacAppMenu.installWhenShown(stage, app, () -> about(stage, app));
            if (windowMenu) {
                WindowMenu.addStage(stage, menuBar, app.inBrowser());
            }
            return menuBar;
        }

        /**
         * File: the window's own commands, Close Window, the settings, and Quit. On macOS Settings and Quit
         * leave for the app menu.
         */
        private Menu fileMenu() {
            Menu file = new Menu("File");
            if (!fileItems.isEmpty()) {
                file.getItems().addAll(fileItems);
                file.getItems().add(new SeparatorMenuItem());
            }
            MenuItem closeWindow = StandardGlyph.CLOSE.on(new MenuItem("Close Window"));
            closeWindow.setAccelerator(new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN));
            // The request the window's close button makes, so the window does what it does then. It goes to
            // the window in front, which on macOS is not always this menu bar's window.
            closeWindow.setOnAction(event -> requestClose(inFrontOf(stage)));
            closeWindow.setDisable(app.inBrowser() || stage == null);
            file.getItems().add(closeWindow);

            List<MenuItem> settings = new ArrayList<>();
            app.settings().ifPresent(action -> {
                MenuItem item = StandardGlyph.SETTINGS.on(appCommand(new MenuItem("Settings…")));
                item.setAccelerator(new KeyCodeCombination(KeyCode.COMMA, KeyCombination.SHORTCUT_DOWN));
                item.setOnAction(event -> action.run());
                settings.add(item);
            });
            settings.addAll(settingsItems);
            if (!settings.isEmpty()) {
                file.getItems().add(new SeparatorMenuItem());
                file.getItems().addAll(settings);
            }

            MenuItem quit = StandardGlyph.QUIT.on(appCommand(new MenuItem("Quit")));
            quit.setAccelerator(new KeyCodeCombination(KeyCode.Q, KeyCombination.SHORTCUT_DOWN));
            quit.setOnAction(event -> app.quit().run());
            file.getItems().addAll(new SeparatorMenuItem(), quit);
            return file;
        }

        /**
         * Help: Getting started, for an application with a page of its own to start from; the application's
         * own help; Report a Problem… and Reported Problems, for an application that takes problem reports;
         * About the IKE Network; and About, which on macOS leaves for the app menu. A separator sets each
         * group apart from the one before it.
         */
        private Menu helpMenu() {
            Menu help = new Menu("Help");
            app.gettingStarted().ifPresent(page -> {
                MenuItem gettingStarted = StandardGlyph.GETTING_STARTED.on(new MenuItem("Getting started"));
                gettingStarted.setOnAction(event -> app.open().accept(page));
                help.getItems().add(gettingStarted);
            });
            help.getItems().addAll(helpItems);
            app.problemReports().ifPresent(settings -> {
                // made when first asked for, from these items or from elsewhere in the application
                ProblemReports.offer(() -> problemReports(app));
                help.getItems().addAll(reportItems(stage, app));
            });
            MenuItem network = StandardGlyph.IKE_NETWORK.on(new MenuItem("About the IKE Network"));
            network.setOnAction(event -> app.open().accept(IKE_NETWORK));
            MenuItem about = StandardGlyph.ABOUT.on(appCommand(new MenuItem("About " + app.name())));
            about.setOnAction(event -> about(stage, app));
            help.getItems().addAll(new SeparatorMenuItem(), network, new SeparatorMenuItem(), about);
            // With no Getting started and no help of the application's own, the first separator sets
            // nothing apart; an application's help may also bring separators of its own.
            withoutLooseSeparators(help.getItems());
            return help;
        }
    }

    /**
     * Report a Problem… and Reported Problems, after a separator: the windows of the application's problem
     * reports, each opened in front of the window the person is looking at.
     *
     * @param stage the window the menu bar is for; may be {@code null}
     * @param app   an application that takes problem reports
     * @return the items
     */
    static List<MenuItem> reportItems(Stage stage, DesktopApp app) {
        MenuItem report = StandardGlyph.REPORT_A_PROBLEM.on(new MenuItem("Report a Problem…"));
        report.setOnAction(event -> problemReports(app).showForm(frontWindow(stage), ReportDraft.empty()));
        MenuItem reported = StandardGlyph.REPORTED_PROBLEMS.on(new MenuItem("Reported Problems"));
        reported.setOnAction(event -> problemReports(app).showList(frontWindow(stage)));
        return List.of(new SeparatorMenuItem(), report, reported);
    }

    /**
     * The problem reports of an application that takes them, made the first time they are asked for. Their
     * windows have the application's standard menu bar, Edit included, so text can be copied and pasted.
     *
     * @param app the application
     * @return its problem reports
     */
    public static ProblemReports problemReports(DesktopApp app) {
        return ProblemReports.of(app.name(), app.build().version(), app.problemReports().orElseThrow(), app.open(),
                window -> menuBar(window, app).build());
    }

    /**
     * Quits the way a person closing each window would: asks every window to close, as its close button
     * does, so each can save or ask, and then exits.
     */
    public static void quit() {
        for (Window window : List.copyOf(Window.getWindows())) {
            if (window instanceof Stage stage) {
                stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                stage.close();
            }
        }
        Platform.exit();
    }

    /**
     * Opens a page in the browser of the computer the application runs on, without waiting for it. It is
     * how an application opens a page unless it says otherwise ({@link DesktopApp#withOpen}), as one that
     * runs in a web browser does.
     *
     * @param page the page
     */
    public static void open(URI page) {
        String system = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> command = system.startsWith("mac") ? List.of("open", page.toString())
                : system.startsWith("windows") ? List.of("rundll32", "url.dll,FileProtocolHandler", page.toString())
                : List.of("xdg-open", page.toString());
        Thread.ofVirtual().name("open-" + page.getHost()).start(() -> {
            try {
                new ProcessBuilder(command).inheritIO().start();
            } catch (IOException failure) {
                System.getLogger(StandardMenus.class.getName())
                        .log(System.Logger.Level.WARNING, "Could not open " + page, failure);
            }
        });
    }

    /**
     * What About does: the application's own About box if it has one, else {@link AboutBox}, belonging to
     * the window in front.
     *
     * @param stage the window the menu bar is for; may be {@code null}
     * @param app   the application
     */
    static void about(Stage stage, DesktopApp app) {
        app.about().ifPresentOrElse(Runnable::run, () -> AboutBox.show(frontWindow(stage), app));
    }

    /** Marks About, Settings and Quit, which go in the app menu on macOS. */
    static MenuItem appCommand(MenuItem item) {
        item.getProperties().put(APP_COMMAND, true);
        return item;
    }

    /**
     * Takes About, Settings and Quit out of a menu bar, once the macOS app menu has them, with the
     * separators that set them apart.
     *
     * @param menuBar a standard menu bar
     */
    static void withoutAppCommands(MenuBar menuBar) {
        for (Menu menu : menuBar.getMenus()) {
            if (menu.getItems().removeIf(item -> item.getProperties().containsKey(APP_COMMAND))) {
                withoutLooseSeparators(menu.getItems());
            }
        }
    }

    /**
     * Takes out of a menu's items every separator that separates nothing: one that is first or last, or
     * that follows another separator.
     *
     * @param items the menu's items
     */
    static void withoutLooseSeparators(List<MenuItem> items) {
        for (int index = items.size() - 1; index >= 0; index--) {
            boolean separatesNothing = index == 0 || index == items.size() - 1
                    || items.get(index - 1) instanceof SeparatorMenuItem;
            if (items.get(index) instanceof SeparatorMenuItem && separatesNothing) {
                items.remove(index);
            }
        }
    }

    /**
     * Edit: the text commands, each enabled when the menu opens if it applies to the text field or area
     * that has the focus. No shortcuts: the text controls have their own, and the menu bar on macOS would
     * take them first.
     *
     * @param stage the window the menu bar is for
     * @return the menu
     */
    static Menu editMenu(Stage stage) {
        Menu edit = new Menu("Edit");
        edit.getItems().addAll(
                textCommand(stage, StandardGlyph.UNDO, "Undo", TextInputControl::isUndoable, TextInputControl::undo),
                textCommand(stage, StandardGlyph.REDO, "Redo", TextInputControl::isRedoable, TextInputControl::redo),
                new SeparatorMenuItem(),
                textCommand(stage, StandardGlyph.CUT, "Cut", text -> text.isEditable() && hasSelection(text), TextInputControl::cut),
                textCommand(stage, StandardGlyph.COPY, "Copy", StandardMenus::hasSelection, TextInputControl::copy),
                textCommand(stage, StandardGlyph.PASTE, "Paste", TextInputControl::isEditable, TextInputControl::paste),
                new SeparatorMenuItem(),
                textCommand(stage, StandardGlyph.SELECT_ALL, "Select All", text -> text.getLength() > 0, TextInputControl::selectAll));
        edit.setOnShowing(event -> enableTextCommands(edit, stage));
        return edit;
    }

    /**
     * Enables each Edit command that applies to the focused text, and disables the others.
     *
     * @param edit  the Edit menu
     * @param stage the window the menu bar is for
     */
    static void enableTextCommands(Menu edit, Stage stage) {
        Optional<TextInputControl> focused = focusedText(stage);
        edit.getItems().forEach(item -> {
            if (item.getProperties().get(TEXT_COMMAND) instanceof TextCommand command) {
                item.setDisable(focused.filter(command.applies()).isEmpty());
            }
        });
    }

    /** An Edit command: when it applies to a text field or area, and what it does to it. */
    private record TextCommand(Predicate<TextInputControl> applies, Consumer<TextInputControl> action) {
    }

    private static MenuItem textCommand(Stage stage, Glyph glyph, String name,
                                        Predicate<TextInputControl> applies, Consumer<TextInputControl> action) {
        MenuItem item = glyph.on(new MenuItem(name));
        item.getProperties().put(TEXT_COMMAND, new TextCommand(applies, action));
        item.setOnAction(event -> focusedText(stage).filter(applies).ifPresent(action));
        item.setDisable(true);
        return item;
    }

    private static boolean hasSelection(TextInputControl text) {
        return text.getSelection().getLength() > 0;
    }

    /**
     * The text field or area that has the focus in the window in front, or, when no window is, in the menu
     * bar's own window.
     */
    private static Optional<TextInputControl> focusedText(Stage stage) {
        Window window = frontWindow(stage);
        if (window == null || window.getScene() == null) {
            return Optional.empty();
        }
        return window.getScene().getFocusOwner() instanceof TextInputControl text ? Optional.of(text) : Optional.empty();
    }

    /**
     * The window in front: the stage that has the focus, or {@code fallback} when none has. A menu's popup is
     * not a stage, so it never counts as the window in front.
     *
     * @param fallback the window to use when none has the focus; may be {@code null}
     * @return the window
     */
    static Window frontWindow(Stage fallback) {
        return Window.getWindows().stream()
                .filter(candidate -> candidate instanceof Stage && candidate.isFocused())
                .findFirst()
                .orElse(fallback);
    }

    /**
     * The window a command of a window's menu bar is about when it acts on "this window": the window itself,
     * or a window of its own that is in front of it. On macOS a window or dialog that has an owner and no
     * menu bar of its own shows its owner's menus in the screen's menu bar, so a command reached there is
     * about the window the person is looking at, not the owner behind it. A window that is not the
     * stage's own, however many owners down, never counts.
     *
     * @param stage the menu bar's window; may be {@code null}
     * @return the focused window furthest down from the stage among those it owns, or the stage itself
     */
    static Window inFrontOf(Stage stage) {
        Window front = stage;
        int furthest = 0;
        for (Window candidate : Window.getWindows()) {
            if (candidate instanceof Stage owned && owned.isShowing() && owned.isFocused()) {
                int below = ownersDownFrom(stage, owned);
                if (below > furthest) {
                    furthest = below;
                    front = owned;
                }
            }
        }
        return front;
    }

    /** How many owners down from a stage a window is; 0 for the stage itself and for a window that is not its own. */
    private static int ownersDownFrom(Stage stage, Stage window) {
        int below = 0;
        for (Window at = window; at instanceof Stage owned; at = owned.getOwner()) {
            if (at == stage) {
                return below;
            }
            below++;
        }
        return 0;
    }

    /**
     * Asks a window to close, as its close button does: a window whose own handler refuses stays open, and
     * a dialog closes only if it can be cancelled.
     *
     * @param window the window; may be {@code null}, when nothing is asked
     */
    static void requestClose(Window window) {
        if (window != null) {
            window.fireEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSE_REQUEST));
        }
    }
}
