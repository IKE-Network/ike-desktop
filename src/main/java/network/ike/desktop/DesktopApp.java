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

import javafx.scene.image.Image;
import network.ike.desktop.reports.ReportSettings;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * An IKE desktop application as its menus and About box need it: its name, what its build recorded, the
 * page Help's Getting started opens if it has one, what Settings… and Quit do, its icons, how it opens a
 * page, and its own About box if it has one.
 *
 * @param name           the application's name: the app menu's title on macOS, and the About box's
 * @param build          what its build recorded, shown in the About box
 * @param gettingStarted the page Help's Getting started opens in the browser; without one there is no
 *                       Getting started
 * @param settings       what Settings… does; without settings there is no Settings…
 * @param quit           what Quit does
 * @param icons          the application's icons, smallest first; the About box shows the largest
 * @param inBrowser      whether it runs in a web browser, where windows cannot be closed, minimized or
 *                       placed from a menu
 * @param open           how it opens a page in a browser: Getting started's, and the IKE Network's from
 *                       Help's About the IKE Network and the About box
 * @param about          what About does, for an application with an About box of its own; without one,
 *                       About shows {@link AboutBox}
 * @param problemReports where problem reports about it go; without them Help has no Report a Problem… and no
 *                       Reported Problems
 */
public record DesktopApp(String name, BuildInfo build, Optional<URI> gettingStarted, Optional<Runnable> settings,
                         Runnable quit, List<Image> icons, boolean inBrowser, Consumer<URI> open,
                         Optional<Runnable> about, Optional<ReportSettings> problemReports) {

    /**
     * Checks the values.
     *
     * @param name           the name
     * @param build          what its build recorded
     * @param gettingStarted the getting-started page, if there is one
     * @param settings       what Settings… does, if there are settings
     * @param quit           what Quit does
     * @param icons          the icons
     * @param inBrowser      whether it runs in a web browser
     * @param open           how it opens a page
     * @param about          what About does, if the application has an About box of its own
     * @param problemReports where problem reports go, if the application takes them
     */
    public DesktopApp {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(build, "build");
        Objects.requireNonNull(gettingStarted, "gettingStarted");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(quit, "quit");
        Objects.requireNonNull(open, "open");
        Objects.requireNonNull(about, "about");
        Objects.requireNonNull(problemReports, "problemReports");
        icons = List.copyOf(icons);
    }

    /**
     * An application with no getting-started page, no settings and no icons, whose Quit closes every window
     * and then exits ({@link StandardMenus#quit()}), which opens a page in the browser of the computer it runs
     * on ({@link StandardMenus#open(URI)}), and whose About shows {@link AboutBox}. Its Help has no Getting
     * started: About the IKE Network is in every application's Help.
     *
     * @param name  its name
     * @param build what its build recorded
     * @return the application
     */
    public static DesktopApp of(String name, BuildInfo build) {
        return new DesktopApp(name, build, Optional.empty(), Optional.empty(), StandardMenus::quit, List.of(), false,
                StandardMenus::open, Optional.empty(), Optional.empty());
    }

    /**
     * An application as {@link #of(String, BuildInfo)} makes it, with a page of its own for Help's Getting
     * started to open.
     *
     * @param name           its name
     * @param build          what its build recorded
     * @param gettingStarted the page Help's Getting started opens
     * @return the application
     */
    public static DesktopApp of(String name, BuildInfo build, URI gettingStarted) {
        return of(name, build).withGettingStarted(gettingStarted);
    }

    /**
     * The same application, with a page of its own for Help's Getting started to open.
     *
     * @param page the page
     * @return the application
     */
    public DesktopApp withGettingStarted(URI page) {
        return new DesktopApp(name, build, Optional.of(page), settings, quit, icons,
                inBrowser, open, about, problemReports);
    }

    /**
     * The same application, with settings.
     *
     * @param action what Settings… does
     * @return the application
     */
    public DesktopApp withSettings(Runnable action) {
        return new DesktopApp(name, build, gettingStarted, Optional.of(action), quit, icons,
                inBrowser, open, about, problemReports);
    }

    /**
     * The same application, quitting its own way.
     *
     * @param action what Quit does
     * @return the application
     */
    public DesktopApp withQuit(Runnable action) {
        return new DesktopApp(name, build, gettingStarted, settings, action, icons,
                inBrowser, open, about, problemReports);
    }

    /**
     * The same application, with icons.
     *
     * @param images its icons, smallest first
     * @return the application
     */
    public DesktopApp withIcons(List<Image> images) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, images,
                inBrowser, open, about, problemReports);
    }

    /**
     * The same application, running in a web browser or not. An application that runs in a web browser
     * opens a page its own way ({@link #withOpen(Consumer)}): the browser of the computer it runs on is not
     * the one its user is looking at.
     *
     * @param browser whether it runs in a web browser
     * @return the application
     */
    public DesktopApp runningInBrowser(boolean browser) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, icons, browser, open, about, problemReports);
    }

    /**
     * The same application, opening a page its own way: through JavaFX's {@code HostServices}, say, which
     * reaches the user's browser when the application runs in one.
     *
     * @param action what opens a page
     * @return the application
     */
    public DesktopApp withOpen(Consumer<URI> action) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, icons,
                inBrowser, action, about, problemReports);
    }

    /**
     * The same application, with an About box of its own in place of {@link AboutBox}. About stays where
     * the standard menus put it: in Help, and in the app menu on macOS.
     *
     * @param action what About does
     * @return the application
     */
    public DesktopApp withAbout(Runnable action) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, icons,
                inBrowser, open, Optional.of(action), problemReports);
    }

    /**
     * The same application, taking problem reports: Help gains Report a Problem… and Reported Problems, which
     * send reports to a GitHub repository and list the open ones.
     *
     * @param reports where the reports go
     * @return the application
     */
    public DesktopApp withProblemReports(ReportSettings reports) {
        return new DesktopApp(name, build, gettingStarted, settings, quit, icons, inBrowser, open, about,
                Optional.of(reports));
    }
}
