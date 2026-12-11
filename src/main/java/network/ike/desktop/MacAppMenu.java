package network.ike.desktop;

import com.sun.glass.ui.Application;
import com.sun.glass.ui.Menu;
import com.sun.glass.ui.MenuItem;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.lang.reflect.Method;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The application menu on macOS, the one beside the Apple menu that is named after the application: About
 * and Settings… go there, and its Quit is the application's Quit, as on every Mac app. JavaFX makes that menu
 * itself, with Hide, Hide Others, Show All and a Quit that asks each window to close in turn, and has no
 * public API for it. So this reaches it through JavaFX's internal glass classes, which the application's
 * launcher makes reachable:
 * <pre>
 * --add-exports javafx.graphics/com.sun.glass.ui=network.ike.desktop
 * --add-opens javafx.graphics/com.sun.glass.ui.mac=network.ike.desktop
 * </pre>
 * The second is for the app menu itself, which only the package-private {@code MacApplication} hands out.
 * JavaFX names its Hide and Quit after the app bundle, so in a run without one (a development run) they
 * said "Hide java" and "Quit java"; they say the application's name now. Each command of the menu has a
 * glyph beside it, as the commands of the application's own menus have ({@link Glyph}).
 *
 * <p>JavaFX makes the app menu with the first window it shows, and keeps it when the window in front
 * changes: it rebuilds only the menus after it. So the items go in once, after the first window is shown,
 * and stay. Until then, and on every other platform, About stays in Help and Settings and Quit in File.
 * They stay there too when the app menu cannot be reached, because a launcher lacks the flags or a JavaFX
 * release has changed what this relies on; that is logged as a warning on macOS.
 */
final class MacAppMenu {

    private static final System.Logger LOG = System.getLogger(MacAppMenu.class.getName());

    /** The glass package of {@code Application}, {@code Menu} and {@code MenuItem}. */
    private static final String GLASS = "com.sun.glass.ui";

    /** The glass package of {@code MacApplication}, whose {@code getAppleMenu()} gives the app menu. */
    private static final String GLASS_MAC = "com.sun.glass.ui.mac";

    /** Glass's ⌘ modifier, {@code com.sun.glass.events.KeyEvent.MODIFIER_COMMAND}. */
    private static final int COMMAND = 16;

    /** Where the app menu is: not reached yet, holding the application's commands, or out of reach. */
    enum State { PENDING, INSTALLED, UNAVAILABLE }

    private static State state;

    /** What the menu bars built before the app menu got the application's commands do once it has them. */
    private static final List<Runnable> whenInstalled = new ArrayList<>();

    private MacAppMenu() {
    }

    /**
     * Runs {@code action} once the app menu holds About, Settings and Quit: now if it does, later if it may,
     * never if it cannot. A menu bar gives it the removal of its own About, Settings and Quit.
     *
     * @param action what to do, on the JavaFX application thread
     */
    static void whenInstalled(Runnable action) {
        switch (state()) {
            case INSTALLED -> action.run();
            case PENDING -> whenInstalled.add(action);
            case UNAVAILABLE -> {
            }
        }
    }

    /**
     * Puts About, Settings and Quit in the app menu once {@code stage} is showing, if they are not there yet
     * and can be.
     *
     * @param stage a window that is or will be shown; nothing is done for {@code null}
     * @param app   the application, whose name the menu takes and whose Settings and Quit it holds
     * @param about what About does
     */
    static void installWhenShown(Stage stage, DesktopApp app, Runnable about) {
        if (stage == null || state() != State.PENDING) {
            return;
        }
        if (stage.isShowing()) {
            Platform.runLater(() -> install(app, about));
            return;
        }
        stage.showingProperty().addListener(new ChangeListener<>() {
            @Override
            public void changed(ObservableValue<? extends Boolean> showing, Boolean was, Boolean now) {
                if (now) {
                    showing.removeListener(this);
                    Platform.runLater(() -> install(app, about));
                }
            }
        });
    }

    /**
     * Whether the app menu may be reached: on macOS, with JavaFX's glass packages made reachable to this
     * module.
     *
     * @return whether the app menu may take About, Settings and Quit
     */
    static boolean reachable() {
        Module graphics = Window.class.getModule();
        Module desktop = MacAppMenu.class.getModule();
        return macGlass() && graphics.isExported(GLASS, desktop) && graphics.isOpen(GLASS_MAC, desktop);
    }

    /**
     * Whether JavaFX draws with its macOS glass, which makes the app menu. The headless toolkit tests run
     * on, Monocle, is chosen by {@code glass.platform} and has no app menu, on a Mac or not.
     */
    private static boolean macGlass() {
        return System.getProperty("os.name", "").startsWith("Mac")
                && !"Monocle".equalsIgnoreCase(System.getProperty("glass.platform"));
    }

    /**
     * Where the app menu is.
     *
     * @return the state
     */
    static State state() {
        if (state == null) {
            state = reachable() ? State.PENDING : State.UNAVAILABLE;
            if (state == State.UNAVAILABLE && macGlass()) {
                LOG.log(System.Logger.Level.WARNING, "The macOS app menu cannot be reached: the application was "
                        + "started without --add-exports javafx.graphics/{0}=network.ike.desktop and --add-opens "
                        + "javafx.graphics/{1}=network.ike.desktop, so About stays in Help and Settings and Quit "
                        + "in File", GLASS, GLASS_MAC);
            }
        }
        return state;
    }

    private static void install(DesktopApp app, Runnable about) {
        if (state() != State.PENDING) {
            return;
        }
        try {
            if (!Glass.install(app, about)) {
                // JavaFX had not made the app menu yet; the next window shown tries again.
                return;
            }
            state = State.INSTALLED;
            whenInstalled.forEach(Runnable::run);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            state = State.UNAVAILABLE;
            LOG.log(System.Logger.Level.WARNING,
                    "The macOS app menu could not take About, Settings and Quit; they stay in Help and File", failure);
        } finally {
            if (state != State.PENDING) {
                whenInstalled.clear();
            }
        }
    }

    /** The calls into glass, in a class of their own so that nothing loads them where they cannot run. */
    private static final class Glass {

        /**
         * Puts About and Settings… at the top of the app menu and makes its Quit the application's.
         *
         * @return whether it did; {@code false} when JavaFX has not made the app menu yet
         * @throws ReflectiveOperationException when this JavaFX hands out the app menu differently
         */
        static boolean install(DesktopApp app, Runnable about) throws ReflectiveOperationException {
            Application application = Application.GetApplication();
            Method appleMenu = application.getClass().getMethod("getAppleMenu");
            appleMenu.setAccessible(true);
            if (!(appleMenu.invoke(application) instanceof Menu menu)) {
                return false;
            }
            MenuItem javaFxQuit = commandItem(menu, 'q');
            MenuItem javaFxHide = commandItem(menu, 'h');
            javaFxQuit.setCallback(new Action(app.quit()));
            // JavaFX names them after the bundle, which is "java" in a run without one.
            javaFxQuit.setTitle("Quit " + app.name());
            javaFxHide.setTitle("Hide " + app.name());
            Map<MenuItem, Glyph> glyphs = new LinkedHashMap<>();
            MenuItem aboutItem = application.createMenuItem("About " + app.name(), new Action(about));
            int at = 0;
            menu.insert(aboutItem, at++);
            menu.insert(MenuItem.Separator, at++);
            glyphs.put(aboutItem, StandardGlyph.ABOUT);
            if (app.settings().isPresent()) {
                MenuItem settings = application.createMenuItem("Settings…", new Action(app.settings().get()), ',', COMMAND);
                menu.insert(settings, at++);
                menu.insert(MenuItem.Separator, at);
                glyphs.put(settings, StandardGlyph.SETTINGS);
            }
            LOG.log(System.Logger.Level.INFO, "The macOS app menu holds {0}", titles(menu));

            glyphs.put(javaFxHide, StandardGlyph.HIDE);
            titled(menu, "Hide Others").ifPresent(item -> glyphs.put(item, StandardGlyph.HIDE_OTHERS));
            titled(menu, "Show All").ifPresent(item -> glyphs.put(item, StandardGlyph.SHOW_ALL));
            glyphs.put(javaFxQuit, StandardGlyph.QUIT);
            showGlyphs(glyphs);
            MenuIcons.whenAppearanceChanges(() -> showGlyphs(glyphs));
            return true;
        }

        /**
         * Shows each item's glyph beside it, as the application's own menus show theirs, drawn for the
         * system's appearance as it is now. The app menu works without them: a failure is logged and the
         * items stay as they are.
         */
        private static void showGlyphs(Map<MenuItem, Glyph> glyphs) {
            if (!MenuIcons.inMenus()) {
                return;
            }
            try {
                int scale = MenuIcons.scale();
                int side = Glyph.SIZE * scale;
                boolean dark = MenuIcons.dark();
                glyphs.forEach((item, glyph) -> item.setPixels(Application.GetApplication().createPixels(side, side,
                        IntBuffer.wrap(MenuIcons.pixels(glyph, dark, scale)), scale, scale)));
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(System.Logger.Level.WARNING, "The macOS app menu is shown without pictures", failure);
            }
        }

        /** The app menu's item with a title: JavaFX's Hide Others or Show All. */
        private static Optional<MenuItem> titled(Menu menu, String title) {
            return menu.getItems().stream()
                    .filter(item -> item instanceof MenuItem candidate && title.equals(candidate.getTitle()))
                    .map(MenuItem.class::cast)
                    .findFirst();
        }

        /** The app menu's item with the shortcut ⌘ and {@code key}: JavaFX's Quit (⌘Q) or Hide (⌘H). */
        private static MenuItem commandItem(Menu menu, char key) {
            return menu.getItems().stream()
                    .filter(item -> item instanceof MenuItem candidate
                            && candidate.getShortcutKey() == key && candidate.getShortcutModifiers() == COMMAND)
                    .map(MenuItem.class::cast)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "The app menu has no ⌘" + Character.toUpperCase(key) + " item: " + titles(menu)));
        }

        private static List<String> titles(Menu menu) {
            return menu.getItems().stream()
                    .map(item -> item instanceof MenuItem menuItem ? menuItem.getTitle() : "—")
                    .toList();
        }

        /** A glass menu item's action: glass asks it to validate before the menu opens, and these need not. */
        private record Action(Runnable run) implements MenuItem.Callback {
            @Override
            public void action() {
                run.run();
            }

            @Override
            public void validate() {
            }
        }
    }
}
