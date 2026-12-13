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

import javafx.scene.control.MenuItem;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A help book an application carries as one HTML page on its class path, opened in the person's browser from
 * a copy on their own computer: at once, and with no network. The page is a book of IKE's help built as one
 * page that names nothing on the network, at {@code META-INF/help-html/<book id>.html}.
 *
 * <p>The copy is written into the application's folder in the user's cache folder, one folder for each
 * version of the application, so each version opens its own help. It is written again when the page it was
 * copied from has changed, as it does from one development build to the next.
 *
 * @param title    the book's title: the name of its command in Help
 * @param resource where the page is on the class path, such as {@code META-INF/help-html/ike-dashboard.html}
 * @param loader   the class loader that finds it
 */
public record HelpPage(String title, String resource, ClassLoader loader) {

    /** Where IKE's help books keep their one-page HTML on the class path. */
    public static final String FOLDER = "META-INF/help-html/";

    /** The version folder of an application whose build recorded no version. */
    static final String DEVELOPMENT = "development";

    private static final System.Logger LOG = System.getLogger(HelpPage.class.getName());

    /**
     * Checks the values.
     *
     * @param title    the book's title
     * @param resource where the page is on the class path
     * @param loader   the class loader that finds it
     */
    public HelpPage {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(resource, "resource");
        Objects.requireNonNull(loader, "loader");
    }

    /**
     * A book by its id, whose page is at {@code META-INF/help-html/<book id>.html}, found by the class loader
     * of this library, which in an application's image is the application's own.
     *
     * @param title  the book's title
     * @param bookId the book's id
     * @return the book
     */
    public static HelpPage of(String title, String bookId) {
        return new HelpPage(title, FOLDER + bookId + ".html", HelpPage.class.getClassLoader());
    }

    /**
     * Whether the page is on the class path.
     *
     * @return whether it is
     */
    public boolean present() {
        return loader.getResource(resource) != null;
    }

    /**
     * The command in Help that opens the book, named by its title, for {@link StandardMenus.Builder#helpItems}.
     * There is none when the page is not on the class path, and none for an application that runs in a web
     * browser: a file on the computer it runs on is not on the person's.
     *
     * @param app the application
     * @return the command, if there is one
     */
    public Optional<MenuItem> command(DesktopApp app) {
        return command(app, cacheFolder());
    }

    /** The command, keeping its copy of the page under a given cache folder. */
    Optional<MenuItem> command(DesktopApp app, Path cacheFolder) {
        if (app.inBrowser() || !present()) {
            return Optional.empty();
        }
        MenuItem item = StandardGlyph.HELP_BOOK.on(new MenuItem(title));
        item.setOnAction(event -> open(app, cacheFolder));
        return Optional.of(item);
    }

    /**
     * Opens the book in the person's browser: its copy, written first if it is not there yet or the page has
     * changed, opened the application's way ({@link DesktopApp#open()}).
     *
     * @param app         the application
     * @param cacheFolder the user's cache folder
     */
    void open(DesktopApp app, Path cacheFolder) {
        URI page;
        try {
            page = localCopy(folder(app, cacheFolder)).toUri();
        } catch (IOException failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not write the help book " + title + " to open it", failure);
            return;
        }
        app.open().accept(page);
    }

    /**
     * The page's copy in a folder: the file already there when it is the same page, else the page written
     * there anew. It is written beside its place and then moved into it, so a browser never reads half a page.
     *
     * @param folder the folder
     * @return the copy
     * @throws IOException when the page cannot be read or written
     */
    Path localCopy(Path folder) throws IOException {
        byte[] page;
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("No help page on the class path at " + resource);
            }
            page = in.readAllBytes();
        }
        Path copy = folder.resolve(fileName());
        if (Files.isRegularFile(copy) && Arrays.equals(Files.readAllBytes(copy), page)) {
            return copy;
        }
        Files.createDirectories(folder);
        Path written = Files.createTempFile(folder, ".help-", ".html");
        try {
            Files.write(written, page);
            try {
                Files.move(written, copy, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(written, copy, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(written);
        }
        return copy;
    }

    /** The page's file name: the last part of its place on the class path. */
    private String fileName() {
        return resource.substring(resource.lastIndexOf('/') + 1);
    }

    /**
     * The folder an application keeps the copies of its help pages in: {@code IKE/<application>/help/<version>}
     * in the user's cache folder, with {@value #DEVELOPMENT} for a build that recorded no version.
     *
     * @param app         the application
     * @param cacheFolder the user's cache folder
     * @return the folder
     */
    static Path folder(DesktopApp app, Path cacheFolder) {
        String version = app.build().version().isBlank() ? DEVELOPMENT : app.build().version();
        return cacheFolder.resolve("IKE").resolve(safe(app.name())).resolve("help").resolve(safe(version));
    }

    /** A name as one part of a path: any character a file name may not have becomes a hyphen. */
    private static String safe(String name) {
        String safe = name.replaceAll("[^\\p{L}\\p{N} ._-]", "-").strip();
        return safe.isEmpty() || safe.chars().allMatch(c -> c == '.') ? "-" : safe;
    }

    /**
     * The user's cache folder on the computer the application runs on.
     *
     * @return the folder
     */
    static Path cacheFolder() {
        return cacheFolder(System.getProperty("os.name", ""), System.getenv(),
                Path.of(System.getProperty("user.home")));
    }

    /**
     * The user's cache folder, as each system has it: {@code ~/Library/Caches} on macOS, {@code %LOCALAPPDATA%}
     * on Windows, and on Linux and the rest {@code $XDG_CACHE_HOME}, or {@code ~/.cache} when that is not set
     * or not an absolute path.
     *
     * @param system      the system's name, as {@code os.name} gives it
     * @param environment the environment
     * @param home        the user's home folder
     * @return the folder
     */
    static Path cacheFolder(String system, Map<String, String> environment, Path home) {
        String name = system.toLowerCase(Locale.ROOT);
        if (name.startsWith("mac")) {
            return home.resolve("Library").resolve("Caches");
        }
        if (name.startsWith("windows")) {
            String local = environment.get("LOCALAPPDATA");
            return local == null || local.isBlank() ? home.resolve("AppData").resolve("Local") : Path.of(local);
        }
        String xdg = environment.get("XDG_CACHE_HOME");
        if (xdg != null && !xdg.isBlank() && Path.of(xdg).isAbsolute()) {
            return Path.of(xdg);
        }
        return home.resolve(".cache");
    }
}
