package network.ike.desktop;

import javafx.scene.image.Image;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * An IKE desktop application as its menus and About box need it: its name, what its build recorded, the
 * page Help's Getting started opens, what Settings… and Quit do, and its icons.
 *
 * @param name           the application's name: the app menu's title on macOS, and the About box's
 * @param build          what its build recorded, shown in the About box
 * @param gettingStarted the page Help's Getting started opens in the browser
 * @param settings       what Settings… does; without settings there is no Settings…
 * @param quit           what Quit does
 * @param icons          the application's icons, smallest first; the About box shows the largest
 * @param inBrowser      whether it runs in a web browser, where windows cannot be closed, minimized or
 *                       placed from a menu
 */
public record DesktopApp(String name, BuildInfo build, URI gettingStarted, Optional<Runnable> settings,
                         Runnable quit, List<Image> icons, boolean inBrowser) {

    /**
     * Checks the values.
     *
     * @param name           the name
     * @param build          what its build recorded
     * @param gettingStarted the getting-started page
     * @param settings       what Settings… does, if there are settings
     * @param quit           what Quit does
     * @param icons          the icons
     * @param inBrowser      whether it runs in a web browser
     */
    public DesktopApp {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(build, "build");
        Objects.requireNonNull(gettingStarted, "gettingStarted");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(quit, "quit");
        icons = List.copyOf(icons);
    }

    /**
     * An application with no settings and no icons, whose Quit closes every window and then exits
     * ({@link StandardMenus#quit()}).
     *
     * @param name           its name
     * @param build          what its build recorded
     * @param gettingStarted the page Help's Getting started opens
     * @return the application
     */
    public static DesktopApp of(String name, BuildInfo build, URI gettingStarted) {
        return new DesktopApp(name, build, gettingStarted, Optional.empty(), StandardMenus::quit, List.of(), false);
    }

    /**
     * The same application, with settings.
     *
     * @param action what Settings… does
     * @return the application
     */
    public DesktopApp withSettings(Runnable action) {
        return new DesktopApp(name, build, gettingStarted, Optional.of(action), quit, icons, inBrowser);
    }

    /**
     * The same application, quitting its own way.
     *
     * @param action what Quit does
     * @return the application
     */
    public DesktopApp withQuit(Runnable action) {
        return new DesktopApp(name, build, gettingStarted, settings, action, icons, inBrowser);
    }

    /**
     * The same application, with icons.
     *
     * @param images its icons, smallest first
     * @return the application
     */
    public DesktopApp withIcons(List<Image> images) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, images, inBrowser);
    }

    /**
     * The same application, running in a web browser or not.
     *
     * @param browser whether it runs in a web browser
     * @return the application
     */
    public DesktopApp runningInBrowser(boolean browser) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, icons, browser);
    }
}
