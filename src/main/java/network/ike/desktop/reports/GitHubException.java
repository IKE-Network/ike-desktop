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
import java.util.Optional;

/**
 * GitHub did not do what was asked, and why, in words a person can be shown.
 */
public final class GitHubException extends Exception {

    /** Why GitHub did not do what was asked. */
    public enum Reason {
        /** Nobody is signed in to GitHub here. */
        NOT_SIGNED_IN,
        /** GitHub no longer accepts the sign-in: it was revoked, it expired, or GitHub withdrew it. */
        SIGN_IN_REFUSED,
        /** GitHub's limit on requests is used up until a given time. */
        RATE_LIMITED,
        /** GitHub could not be reached. */
        UNREACHABLE,
        /** GitHub answered, and refused. */
        REFUSED
    }

    private final Reason reason;
    private final transient Instant until;

    /**
     * A refusal.
     *
     * @param reason  why
     * @param message what to tell the person
     * @param until   when the limit ends, for {@link Reason#RATE_LIMITED}; may be {@code null}
     */
    public GitHubException(Reason reason, String message, Instant until) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
        this.until = until;
    }

    /**
     * A refusal with no time to wait for.
     *
     * @param reason  why
     * @param message what to tell the person
     */
    public GitHubException(Reason reason, String message) {
        this(reason, message, null);
    }

    /** @return why GitHub did not do what was asked */
    public Reason reason() {
        return reason;
    }

    /** @return when GitHub's limit on requests ends, when that is the reason and GitHub said */
    public Optional<Instant> until() {
        return Optional.ofNullable(until);
    }
}
