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

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * An issue as a list of reports shows it.
 *
 * @param number  its number in the repository
 * @param title   its title
 * @param page    its page on GitHub
 * @param author  the GitHub name of the person who opened it
 * @param opened  when it was opened
 * @param changed when it last changed
 * @param open    whether it is open
 * @param replies how many replies it has
 * @param labels  its labels
 */
public record Issue(long number, String title, URI page, String author, Instant opened, Instant changed,
                    boolean open, int replies, List<String> labels) {

    /**
     * Checks the values.
     *
     * @param number  its number
     * @param title   its title
     * @param page    its page
     * @param author  who opened it
     * @param opened  when it was opened
     * @param changed when it last changed
     * @param open    whether it is open
     * @param replies how many replies
     * @param labels  its labels
     */
    public Issue {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(page, "page");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(opened, "opened");
        Objects.requireNonNull(changed, "changed");
        labels = List.copyOf(labels);
    }
}
