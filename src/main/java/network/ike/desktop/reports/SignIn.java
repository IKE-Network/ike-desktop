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

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A person's sign-in to GitHub, as the credential store keeps it. Its text form never shows a token.
 *
 * @param login          the person's GitHub name
 * @param token          the token sent with requests
 * @param tokenExpires   when the token expires, or {@code null} when it does not
 * @param refreshToken   the token that renews it, or blank when it does not expire
 * @param refreshExpires when the renewing token expires, or {@code null}
 */
public record SignIn(String login, String token, Instant tokenExpires, String refreshToken, Instant refreshExpires) {

    /** How long before a token expires it is renewed, so it does not expire on the way to GitHub. */
    static final Duration MARGIN = Duration.ofMinutes(5);

    /**
     * Checks the values.
     *
     * @param login          the GitHub name
     * @param token          the token
     * @param tokenExpires   when it expires, or {@code null}
     * @param refreshToken   the renewing token, or blank
     * @param refreshExpires when that expires, or {@code null}
     */
    public SignIn {
        Objects.requireNonNull(login, "login");
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(refreshToken, "refreshToken");
    }

    /**
     * The sign-in GitHub granted, as of a moment.
     *
     * @param login   the person's GitHub name
     * @param granted what GitHub granted
     * @param now     the moment it was granted
     * @return the sign-in
     */
    static SignIn of(String login, GitHubClient.Granted granted, Instant now) {
        return new SignIn(login, granted.token(),
                granted.expiresIn().isZero() ? null : now.plus(granted.expiresIn()),
                granted.refreshToken(),
                granted.refreshExpires().isZero() ? null : now.plus(granted.refreshExpires()));
    }

    /**
     * Whether the token should be renewed before it is used.
     *
     * @param now the time now
     * @return whether it expires within {@link #MARGIN}
     */
    boolean needsRenewal(Instant now) {
        return tokenExpires != null && !now.plus(MARGIN).isBefore(tokenExpires);
    }

    /** @return the sign-in as the credential store keeps it */
    String toJson() {
        Map<String, Object> members = new LinkedHashMap<>();
        members.put("login", login);
        members.put("token", token);
        members.put("tokenExpires", tokenExpires == null ? null : tokenExpires.toString());
        members.put("refreshToken", refreshToken);
        members.put("refreshExpires", refreshExpires == null ? null : refreshExpires.toString());
        return Json.write(members);
    }

    /**
     * A sign-in as the credential store keeps it.
     *
     * @param json its text
     * @return the sign-in
     * @throws IllegalArgumentException when the text is not a sign-in
     */
    static SignIn fromJson(String json) {
        Map<String, Object> members = Json.object(json);
        String login = Json.text(members, "login");
        String token = Json.text(members, "token");
        if (login.isBlank() || token.isBlank()) {
            throw new IllegalArgumentException("Not a sign-in");
        }
        return new SignIn(login, token, instant(Json.text(members, "tokenExpires")),
                Json.text(members, "refreshToken"), instant(Json.text(members, "refreshExpires")));
    }

    private static Instant instant(String text) {
        return text.isBlank() ? null : Instant.parse(text);
    }

    @Override
    public String toString() {
        return "SignIn[login=" + login + ", tokenExpires=" + tokenExpires + ", refreshExpires=" + refreshExpires + "]";
    }
}
