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
/**
 * What every IKE desktop application has the same: the standard menus of its windows, a glyph beside each
 * command, the macOS Window menu with its places for windows, and the About box.
 *
 * <p>On macOS the menus reach the app menu through JavaFX's glass classes, which an application's launcher
 * makes reachable to this module:
 * <pre>
 * --add-exports javafx.graphics/com.sun.glass.ui=network.ike.desktop
 * --add-opens javafx.graphics/com.sun.glass.ui.mac=network.ike.desktop
 * </pre>
 * Without them the menus work as they do on Windows and Linux, About in Help and Settings and Quit in File.
 */
module network.ike.desktop {
    exports network.ike.desktop;
    // Problem reports: the Report a Problem and Reported Problems windows, and the GitHub sign-in behind them.
    exports network.ike.desktop.reports;

    // GitHub's REST API and device sign-in.
    requires java.net.http;

    requires transitive javafx.controls;
    // A command's glyph may be any icon of an Ikonli font; the Unicons line set is the one IKE's menus use.
    requires transitive org.kordamp.ikonli.core;
    requires transitive org.kordamp.ikonli.unicons;
    requires org.kordamp.ikonli.javafx;
}
