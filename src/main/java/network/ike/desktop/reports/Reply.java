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
package network.ike.desktop.reports;

import java.time.Instant;
import java.util.Objects;

/**
 * A reply to an issue. Anyone with a GitHub account can write one, so its text is what another person wrote.
 *
 * @param author  the GitHub name of the person who wrote it
 * @param written when it was written
 * @param text    what it says, in Markdown
 */
public record Reply(String author, Instant written, String text) {

    /**
     * Checks the values.
     *
     * @param author  who wrote it
     * @param written when
     * @param text    what it says
     */
    public Reply {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(written, "written");
        Objects.requireNonNull(text, "text");
    }
}
