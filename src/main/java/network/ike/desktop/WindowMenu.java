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
 * src/main/java/dev/ikm/komet/desktop/WindowMenuManager.java, and changed by IKE Network.
 */
package network.ike.desktop;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Subscription;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Window menu of every listed window, as the Window menu of macOS has it: Close, Minimize, Zoom, Fill and
 * Center; Move &amp; Resize with the halves and quarters of the screen, the arrangements of two or more
 * windows and Return to Previous Size; Bring All to Front and Cycle Through Windows; then the open windows,
 * the one in front checked.
 *
 * <p>macOS gives an application these commands only when its Window menu is the system's own, which a JavaFX
 * menu is not, so they are the application's own ({@link WindowPlacer}), and it has them on Windows and Linux
 * as well. Two of the system's are left out, Full Screen Tile and Remove Window from Set, which act on Spaces
 * and Stage Manager and so are the system's alone.
 */
public final class WindowMenu implements ListChangeListener<Window> {

    /** The Window menu's title, by which a menu bar's Window menu is found. */
    static final String TITLE = "Window";

    private static final System.Logger LOG = System.getLogger(WindowMenu.class.getName());
    /** Key under which each window CheckMenuItem stores its focus Subscription for later release. */
    private static final String FOCUS_SUBSCRIPTION = "network.ike.desktop.windowMenu.focusSubscription";
    /** The key a heading in Move &amp; Resize is marked with: a line that names a group and is no command. */
    static final String HEADING = "network.ike.desktop.windowMenu.heading";
    private static final WindowMenu INSTANCE = new WindowMenu();

    private final ConcurrentHashMap<Stage, MenuBar> managedMenus = new ConcurrentHashMap<>();

    /** The listed windows, the one used last first: the order an arrangement gives them their places in. */
    private final List<Stage> lastUsedFirst = new ArrayList<>();

    /** What keeps {@link #lastUsedFirst} in order, by window, released when the window closes. */
    private final Map<Stage, Subscription> focusOrder = new HashMap<>();

    /** Whether the application runs in a web browser, where windows cannot be closed, minimized or placed. */
    private volatile boolean inBrowser;

    private WindowMenu() {
        Window.getWindows().addListener(this);
    }

    /**
     * Lists a window in every listed window's Window menu, and gives its menu bar a Window menu, before Help,
     * if it has none. {@link StandardMenus} does this for every window it builds a menu bar for.
     *
     * @param stage     the window
     * @param menuBar   its menu bar
     * @param inBrowser whether the application runs in a web browser
     */
    public static void addStage(Stage stage, MenuBar menuBar, boolean inBrowser) {
        INSTANCE.inBrowser = inBrowser;
        INSTANCE.managedMenus.put(stage, menuBar);
        INSTANCE.followFocus(stage);
        updateMenus();
    }

    /** Keeps the window's place in {@link #lastUsedFirst}: first each time it takes the focus. */
    private void followFocus(Stage stage) {
        if (focusOrder.containsKey(stage)) {
            return;
        }
        lastUsedFirst.add(stage);
        focusOrder.put(stage, stage.focusedProperty().subscribe(focused -> {
            if (focused) {
                lastUsedFirst.remove(stage);
                lastUsedFirst.addFirst(stage);
            }
        }));
    }

    /**
     * Removes closed windows from every Window menu.
     *
     * @param change the change to the open windows
     */
    @Override
    public void onChanged(Change<? extends Window> change) {
        boolean changed = false;
        while (change.next()) {
            for (Window removed : change.getRemoved()) {
                if (removed instanceof Stage stage && managedMenus.containsKey(stage)) {
                    LOG.log(System.Logger.Level.DEBUG, "Window closed: {0}", stage.getTitle());
                    // The closed window's own Window menu follows every other window's focus; released, the
                    // windows that stay open no longer hold the closed one.
                    managedMenus.remove(stage).getMenus().stream()
                            .filter(menu -> TITLE.equals(menu.getText()))
                            .forEach(WindowMenu::releaseWindowMenuItems);
                    Subscription order = focusOrder.remove(stage);
                    if (order != null) {
                        order.unsubscribe();
                    }
                    lastUsedFirst.remove(stage);
                    changed = true;
                }
            }
        }
        if (changed) {
            updateMenus();
        }
    }

    /**
     * Rebuilds the Window menu in every listed window's menu bar. A menu bar with no Window menu is given
     * one, before Help, or last when it has no Help.
     */
    static void updateMenus() {
        INSTANCE.managedMenus.forEach((stage, menuBar) ->
                windowMenuOf(menuBar).ifPresentOrElse(
                        windowMenu -> addWindowMenuItems(stage, windowMenu),
                        () -> Platform.runLater(() -> {
                            // Windows listed together each ask for the menu before the first request has
                            // run; the later requests find it and fill it again.
                            Optional<Menu> added = windowMenuOf(menuBar);
                            if (added.isPresent()) {
                                addWindowMenuItems(stage, added.get());
                                return;
                            }
                            Menu windowMenu = new Menu(TITLE);
                            int insertAt = menuBar.getMenus().size();
                            for (int index = 0; index < menuBar.getMenus().size(); index++) {
                                if ("Help".equals(menuBar.getMenus().get(index).getText())) {
                                    insertAt = index;
                                    break;
                                }
                            }
                            menuBar.getMenus().add(insertAt, windowMenu);
                            addWindowMenuItems(stage, windowMenu);
                        })));
    }

    private static Optional<Menu> windowMenuOf(MenuBar menuBar) {
        return menuBar.getMenus().stream().filter(menu -> TITLE.equals(menu.getText())).findFirst();
    }

    /** Releases the items' title bindings and focus subscriptions on other windows, then removes the items. */
    private static void releaseWindowMenuItems(Menu windowMenu) {
        windowMenu.getItems().forEach(item -> {
            if (item instanceof CheckMenuItem checkItem) {
                checkItem.textProperty().unbind();
            }
            if (item.getProperties().get(FOCUS_SUBSCRIPTION) instanceof Subscription subscription) {
                subscription.unsubscribe();
            }
        });
        windowMenu.setOnShowing(null);
        windowMenu.getItems().clear();
    }

    private static void addWindowMenuItems(Stage windowStage, Menu windowMenu) {
        // Release the previous build's title bindings and focus subscriptions before discarding the old
        // items, so listeners do not accumulate on each window's properties across rebuilds.
        releaseWindowMenuItems(windowMenu);
        boolean browser = INSTANCE.inBrowser;

        // Close has no shortcut here: File's Close Window has Command-W, and one shortcut names one command.
        MenuItem close = StandardGlyph.CLOSE.on(new MenuItem("Close"));
        // The window in front, as File's Close Window: on macOS a window with no menu bar shows its owner's.
        close.setOnAction(event -> StandardMenus.requestClose(StandardMenus.inFrontOf(windowStage)));
        close.setDisable(browser);

        MenuItem minimize = StandardGlyph.MINIMIZE.on(new MenuItem("Minimize"));
        minimize.setAccelerator(new KeyCodeCombination(KeyCode.M, KeyCombination.SHORTCUT_DOWN));
        minimize.setOnAction(event -> windowStage.setIconified(true));
        minimize.setDisable(browser);

        MenuItem zoom = StandardGlyph.ZOOM.on(new MenuItem("Zoom"));
        zoom.setOnAction(event -> windowStage.setMaximized(!windowStage.isMaximized()));

        // The commands that give the window a place, which a full-screen window cannot take.
        List<MenuItem> placements = new ArrayList<>();
        MenuItem fill = placement(windowStage, WindowPlace.FILL, placements);
        MenuItem center = placement(windowStage, WindowPlace.CENTER, placements);

        Menu moveAndResize = StandardGlyph.MOVE_AND_RESIZE.on(new Menu("Move & Resize"));
        moveAndResize.getItems().add(heading("Halves"));
        WindowPlace.HALVES.forEach(place -> moveAndResize.getItems().add(placement(windowStage, place, placements)));
        moveAndResize.getItems().addAll(new SeparatorMenuItem(), heading("Quarters"));
        WindowPlace.QUARTERS.forEach(place -> moveAndResize.getItems().add(placement(windowStage, place, placements)));
        moveAndResize.getItems().addAll(new SeparatorMenuItem(), heading("Arrange"));
        List<MenuItem> arrangements = new ArrayList<>();
        for (WindowPlace.Arrangement arrangement : WindowPlace.Arrangement.values()) {
            MenuItem item = StandardGlyph.of(arrangement).on(new MenuItem(arrangement.title()));
            item.setOnAction(event -> WindowPlacer.arrange(frontFirst(windowStage), arrangement));
            arrangements.add(item);
        }
        moveAndResize.getItems().addAll(arrangements);
        MenuItem returnToPreviousSize = StandardGlyph.RETURN_TO_PREVIOUS_SIZE.on(new MenuItem("Return to Previous Size"));
        returnToPreviousSize.setOnAction(event -> WindowPlacer.returnToPreviousSize(windowStage));
        moveAndResize.getItems().addAll(new SeparatorMenuItem(), returnToPreviousSize);

        MenuItem bringAll = StandardGlyph.BRING_ALL_TO_FRONT.on(new MenuItem("Bring All to Front"));
        bringAll.setOnAction(event -> {
            // The window used longest ago first, so the windows keep their order and this one stays in front.
            INSTANCE.lastUsedFirst.reversed().stream().filter(stage -> stage != windowStage).forEach(Stage::toFront);
            windowStage.toFront();
        });
        bringAll.setDisable(browser);

        MenuItem cycle = StandardGlyph.CYCLE.on(new MenuItem("Cycle Through Windows"));
        cycle.setAccelerator(new KeyCodeCombination(KeyCode.BACK_QUOTE, KeyCombination.SHORTCUT_DOWN));
        cycle.setOnAction(event -> {
            List<Stage> sorted = INSTANCE.managedMenus.keySet().stream()
                    .sorted(Comparator.comparing(Stage::getTitle, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .toList();
            int index = sorted.indexOf(windowStage);
            sorted.get((index + 1) % sorted.size()).toFront();
        });
        cycle.setDisable(browser);

        windowMenu.getItems().addAll(close, minimize, zoom, fill, center, new SeparatorMenuItem(),
                moveAndResize, new SeparatorMenuItem(), bringAll, cycle, new SeparatorMenuItem());

        // What applies depends on the window as it is when the menu opens: a full-screen window has no place
        // to take, there is a size to go back to only after a place was chosen, and an arrangement needs a
        // second window.
        Runnable whatApplies = () -> {
            boolean fixed = browser || windowStage.isFullScreen();
            zoom.setDisable(fixed || !windowStage.isResizable());
            placements.forEach(item -> item.setDisable(fixed));
            boolean alone = frontFirst(windowStage).size() < 2;
            arrangements.forEach(item -> item.setDisable(fixed || alone));
            returnToPreviousSize.setDisable(fixed || !WindowPlacer.canReturn(windowStage));
        };
        whatApplies.run();
        windowMenu.setOnShowing(event -> whatApplies.run());

        // One CheckMenuItem per open window, checked when that window has the focus.
        INSTANCE.managedMenus.keySet().stream()
                .sorted(Comparator.comparing(Stage::getTitle, Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(stage -> {
                    CheckMenuItem item = new CheckMenuItem();
                    // Bound to the live title, so the entry is right even when the title is set after the
                    // window is listed, and follows later changes.
                    item.textProperty().bind(stage.titleProperty());
                    // subscribe(...) sets the first checked state and follows the focus; the subscription is
                    // released on the next rebuild.
                    item.getProperties().put(FOCUS_SUBSCRIPTION, stage.focusedProperty().subscribe(item::setSelected));
                    item.setOnAction(event -> stage.toFront());
                    windowMenu.getItems().add(item);
                });
    }

    /** A command that puts the window in a place, with the place's name and glyph. */
    private static MenuItem placement(Stage windowStage, WindowPlace place, List<MenuItem> placements) {
        MenuItem item = StandardGlyph.of(place).on(new MenuItem(place.title()));
        item.setOnAction(event -> WindowPlacer.place(windowStage, place));
        placements.add(item);
        return item;
    }

    /**
     * A heading in Move &amp; Resize, as the system's menu has them: the name of the group of commands below
     * it. JavaFX has no heading for a menu, so it is a line that is never enabled.
     */
    private static MenuItem heading(String name) {
        MenuItem heading = new MenuItem(name);
        heading.setDisable(true);
        heading.getProperties().put(HEADING, true);
        return heading;
    }

    /**
     * The windows an arrangement places: the window whose menu it is, then the other listed windows that are
     * on the screen, the one used last first. A minimized or full-screen window takes no place.
     */
    private static List<Stage> frontFirst(Stage front) {
        List<Stage> stages = new ArrayList<>();
        stages.add(front);
        for (Stage stage : INSTANCE.lastUsedFirst) {
            if (stage != front && stage.isShowing() && !stage.isIconified() && !stage.isFullScreen()) {
                stages.add(stage);
            }
        }
        return stages;
    }
}
