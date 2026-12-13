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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A help book carried as one HTML page: its command in Help, the copy of the page that command opens, and
 * where that copy is kept. The page is the tests' own, {@code META-INF/help-html/example-book.html}; the
 * copies go to a folder of the test's own, never the user's cache folder.
 */
class HelpPageTest {

    private static final HelpPage BOOK = HelpPage.of("The Example Book", "example-book");

    @TempDir
    Path cache;

    private final List<URI> opened = new ArrayList<>();

    @BeforeAll
    static void startToolkit() throws Exception {
        Fx.start();
    }

    private DesktopApp app(BuildInfo build) {
        return DesktopApp.of("Example App", build).withOpen(opened::add);
    }

    private static byte[] thePage() throws IOException {
        try (InputStream in = HelpPage.class.getClassLoader().getResourceAsStream("META-INF/help-html/example-book.html")) {
            assertNotNull(in, "the tests' page is on the class path");
            return in.readAllBytes();
        }
    }

    @Test
    void aBookOnTheClassPathHasACommandByItsTitleWithAGlyph() {
        Optional<MenuItem> command = Fx.on(() -> BOOK.command(app(BuildInfo.UNRECORDED), cache));
        assertTrue(command.isPresent());
        assertEquals("The Example Book", Fx.on(() -> command.get().getText()));
        assertNotNull(Fx.on(() -> MenuIcons.glyphOf(command.get())), "the command has a glyph");
    }

    @Test
    void aBookWhosePageIsNotOnTheClassPathHasNoCommand() {
        HelpPage missing = HelpPage.of("A Book Not Built", "no-such-book");
        assertEquals(Optional.empty(), Fx.on(() -> missing.command(app(BuildInfo.UNRECORDED), cache)));
    }

    @Test
    void anApplicationInAWebBrowserHasNoCommand() {
        // A file on the computer the application runs on is not on the person's.
        DesktopApp inBrowser = app(BuildInfo.UNRECORDED).runningInBrowser(true);
        assertEquals(Optional.empty(), Fx.on(() -> BOOK.command(inBrowser, cache)));
    }

    @Test
    void theCommandOpensACopyOfThePageTheApplicationsWay() throws IOException {
        MenuItem command = Fx.on(() -> BOOK.command(app(BuildInfo.UNRECORDED), cache)).orElseThrow();
        Fx.on(() -> {
            command.fire();
            return null;
        });

        Path expected = cache.resolve("IKE").resolve("Example App").resolve("help").resolve("development")
                .resolve("example-book.html");
        assertEquals(List.of(expected.toUri()), opened);
        assertEquals("file", opened.getFirst().getScheme());
        assertArrayEquals(thePage(), Files.readAllBytes(expected));
    }

    @Test
    void eachVersionOpensACopyOfItsOwn() {
        DesktopApp released = app(BuildInfo.ofClockVersion("26.1213.2154"));
        BOOK.open(released, cache);
        BOOK.open(app(BuildInfo.UNRECORDED), cache);

        Path help = cache.resolve("IKE").resolve("Example App").resolve("help");
        assertEquals(List.of(help.resolve(released.build().version()).resolve("example-book.html").toUri(),
                help.resolve("development").resolve("example-book.html").toUri()), opened);
    }

    @Test
    void theSamePageIsNotWrittenAgainAndAChangedOneIs() throws IOException {
        Path folder = HelpPage.folder(app(BuildInfo.UNRECORDED), cache);
        Path copy = BOOK.localCopy(folder);
        FileTime longAgo = FileTime.from(Instant.parse("2026-01-01T00:00:00Z"));
        Files.setLastModifiedTime(copy, longAgo);

        assertEquals(copy, BOOK.localCopy(folder));
        assertEquals(longAgo, Files.getLastModifiedTime(copy), "the same page stays as it was");

        // As a development build's page changes from one build to the next.
        Files.writeString(copy, "<html><body>an older page</body></html>", StandardCharsets.UTF_8);
        BOOK.localCopy(folder);
        assertArrayEquals(thePage(), Files.readAllBytes(copy));
        try (var left = Files.list(folder)) {
            assertEquals(List.of(copy), left.toList(), "no half-written page is left beside it");
        }
    }

    @Test
    void aNameAFileCannotHaveBecomesAFolderItCan() {
        DesktopApp odd = DesktopApp.of("Curator: A/B", new BuildInfo("1.0/beta", ""));
        assertEquals(cache.resolve("IKE").resolve("Curator- A-B").resolve("help").resolve("1.0-beta"),
                HelpPage.folder(odd, cache));
    }

    @Test
    void theCacheFolderIsEachSystemsOwn() {
        Path home = Path.of("/home/someone");
        assertEquals(home.resolve("Library/Caches"), HelpPage.cacheFolder("Mac OS X", Map.of(), home));

        Path local = home.resolve("local-application-data");
        assertEquals(local, HelpPage.cacheFolder("Windows 11", Map.of("LOCALAPPDATA", local.toString()), home));
        assertEquals(home.resolve("AppData").resolve("Local"), HelpPage.cacheFolder("Windows 11", Map.of(), home));

        Path xdg = Path.of("/var/cache/someone");
        assertEquals(xdg, HelpPage.cacheFolder("Linux", Map.of("XDG_CACHE_HOME", xdg.toString()), home));
        // The XDG rule: a relative path is not to be used.
        assertEquals(home.resolve(".cache"), HelpPage.cacheFolder("Linux", Map.of("XDG_CACHE_HOME", "cache"), home));
        assertEquals(home.resolve(".cache"), HelpPage.cacheFolder("Linux", Map.of(), home));
    }
}
