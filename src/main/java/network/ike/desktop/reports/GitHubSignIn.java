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

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * A person's sign-in to GitHub on this computer, for one GitHub app: signing in with a device code, keeping
 * the sign-in in the credential store, renewing it before it expires, forgetting it when GitHub no longer
 * accepts it, and signing out.
 *
 * <p>Every IKE application on the computer that uses the same GitHub app shares the one sign-in, since they
 * share the credential store's item.
 */
public final class GitHubSignIn {

    /** The credential store's service for a sign-in, the same for every IKE application. */
    static final String SERVICE = "network.ike.github-sign-in";

    /** The credential store's name for a sign-in, as Keychain Access shows it. */
    static final String LABEL = "IKE Network: GitHub sign-in";

    private final GitHubClient github;
    private final String clientId;
    private final CredentialStore store;
    private final Clock clock;
    private final Duration second;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /**
     * The sign-in for a GitHub app, kept in this computer's credential store.
     *
     * @param github   the client of GitHub
     * @param clientId the GitHub app's client ID
     * @return the sign-in
     */
    public static GitHubSignIn forThisComputer(GitHubClient github, String clientId) {
        return new GitHubSignIn(github, clientId, CredentialStore.forThisComputer(SERVICE, clientId, LABEL),
                Clock.systemUTC(), Duration.ofSeconds(1));
    }

    /**
     * A sign-in kept in a given store.
     *
     * @param github   the client of GitHub
     * @param clientId the GitHub app's client ID
     * @param store    where the sign-in is kept
     * @param clock    the clock that says when a token expires
     * @param second   how long a second GitHub asks to wait is: a second, except in a test
     */
    GitHubSignIn(GitHubClient github, String clientId, CredentialStore store, Clock clock, Duration second) {
        this.github = Objects.requireNonNull(github, "github");
        this.clientId = Objects.requireNonNull(clientId, "clientId");
        this.store = Objects.requireNonNull(store, "store");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.second = Objects.requireNonNull(second, "second");
    }

    /** @return where the sign-in is kept, in words a person can be shown */
    public String where() {
        return store.where();
    }

    /** @return whether the sign-in outlasts the application */
    public boolean lasting() {
        return store.lasting();
    }

    /**
     * Calls back whenever someone signs in or out here, or a sign-in is forgotten. The call may come on any
     * thread.
     *
     * @param listener what to call
     */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    /**
     * Stops calling back.
     *
     * @param listener what was called
     */
    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    /**
     * The sign-in kept here, read from the credential store, without asking GitHub.
     *
     * @return the sign-in, or empty when nobody is signed in here or the store cannot be read
     */
    public Optional<SignIn> current() {
        try {
            return store.read().flatMap(GitHubSignIn::signIn);
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    /** @return the GitHub name of the person signed in here, if anyone is */
    public Optional<String> login() {
        return current().map(SignIn::login);
    }

    /**
     * Signs in with a device code, on a thread of its own.
     *
     * @param listener what to tell as the sign-in goes on; called on that thread
     * @return the sign-in under way, which can be cancelled
     */
    public DeviceFlow signIn(DeviceFlow.Listener listener) {
        DeviceFlow flow = new DeviceFlow(listener);
        Thread.ofVirtual().name("github-sign-in").start(() -> flow.run(this));
        return flow;
    }

    /**
     * Removes the sign-in from this computer. It does not end the GitHub app's access on GitHub: that needs the
     * app's client secret, which an installed application must not contain.
     *
     * @throws IOException when the credential store cannot be written
     */
    public void signOut() throws IOException {
        store.delete();
        changed();
    }

    /** A call to GitHub that needs a sign-in's token. */
    @FunctionalInterface
    public interface WithToken<T> {

        /**
         * Makes the call.
         *
         * @param token the token
         * @return the answer
         * @throws GitHubException when GitHub refuses
         */
        T call(String token) throws GitHubException;
    }

    /**
     * Makes a call with the sign-in's token, renewed first when it is about to expire. When GitHub no longer
     * accepts the sign-in, it is forgotten here, and the call throws.
     *
     * @param call the call
     * @param <T>  what it answers
     * @return its answer
     * @throws GitHubException {@link GitHubException.Reason#NOT_SIGNED_IN} when nobody is signed in here,
     *                         {@link GitHubException.Reason#SIGN_IN_REFUSED} when GitHub no longer accepts the
     *                         sign-in, or what the call throws
     */
    public <T> T withToken(WithToken<T> call) throws GitHubException {
        SignIn signIn = current().orElseThrow(() ->
                new GitHubException(GitHubException.Reason.NOT_SIGNED_IN, "You are not signed in to GitHub."));
        if (signIn.needsRenewal(clock.instant())) {
            signIn = renewed(signIn);
        }
        try {
            return call.call(signIn.token());
        } catch (GitHubException refused) {
            if (refused.reason() == GitHubException.Reason.SIGN_IN_REFUSED) {
                forget(signIn);
            }
            throw refused;
        }
    }

    /**
     * Renews a sign-in. If GitHub refuses the renewal because another application on this computer renewed the
     * same sign-in a moment before, the sign-in that application stored is used instead.
     */
    private SignIn renewed(SignIn signIn) throws GitHubException {
        if (signIn.refreshToken().isBlank()) {
            forget(signIn);
            throw refused();
        }
        GitHubClient.TokenAnswer answer = github.renew(clientId, signIn.refreshToken());
        if (answer instanceof GitHubClient.Granted granted) {
            SignIn renewed = SignIn.of(signIn.login(), granted, clock.instant());
            keep(renewed);
            return renewed;
        }
        Optional<SignIn> storedSince = current().filter(stored -> !stored.equals(signIn)
                && !stored.needsRenewal(clock.instant()));
        if (storedSince.isPresent()) {
            return storedSince.get();
        }
        forget(signIn);
        throw refused();
    }

    private static GitHubException refused() {
        return new GitHubException(GitHubException.Reason.SIGN_IN_REFUSED, "GitHub no longer accepts your sign-in.");
    }

    /** Forgets a sign-in GitHub no longer accepts, unless another has been stored since. */
    private void forget(SignIn signIn) {
        try {
            if (current().filter(signIn::equals).isPresent()) {
                store.delete();
            }
        } catch (IOException unwritable) {
            // The sign-in stays; GitHub will refuse it again next time.
        }
        changed();
    }

    private void keep(SignIn signIn) throws GitHubException {
        try {
            store.write(signIn.toJson());
        } catch (IOException unwritable) {
            throw new GitHubException(GitHubException.Reason.REFUSED,
                    "The sign-in could not be kept in " + store.where() + ": " + unwritable.getMessage());
        }
        changed();
    }

    private void changed() {
        listeners.forEach(Runnable::run);
    }

    private static Optional<SignIn> signIn(String json) {
        try {
            return Optional.of(SignIn.fromJson(json));
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException notASignIn) {
            return Optional.empty();
        }
    }

    /**
     * A device sign-in under way: GitHub gives a code, the person enters it on GitHub's page in any browser,
     * and this asks GitHub at the pace it sets whether they have, until they approve or decline, the code
     * expires, or the sign-in is cancelled.
     */
    public static final class DeviceFlow {

        /** How a device sign-in ended without a sign-in. */
        public enum Ending {
            /** The person declined on GitHub. */
            DECLINED,
            /** The code expired before the person entered it. */
            EXPIRED,
            /** GitHub could not be reached. */
            UNREACHABLE,
            /** GitHub refused, or the sign-in could not be kept. */
            REFUSED,
            /** The sign-in was cancelled here. */
            CANCELLED
        }

        /** What a device sign-in tells as it goes on. */
        public interface Listener {

            /**
             * GitHub gave the code the person is to enter.
             *
             * @param code the code and where to enter it
             */
            void code(GitHubClient.DeviceCode code);

            /**
             * The person signed in, and the sign-in is kept.
             *
             * @param login their GitHub name
             */
            void signedIn(String login);

            /**
             * The sign-in ended without signing in.
             *
             * @param ending  how
             * @param message what to tell the person
             */
            void ended(Ending ending, String message);
        }

        private final Listener listener;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile Thread thread;

        private DeviceFlow(Listener listener) {
            this.listener = Objects.requireNonNull(listener, "listener");
        }

        /** Cancels the sign-in; the listener hears {@link Ending#CANCELLED}. */
        public void cancel() {
            cancelled.set(true);
            Thread running = thread;
            if (running != null) {
                running.interrupt();
            }
        }

        private void run(GitHubSignIn signIn) {
            thread = Thread.currentThread();
            GitHubClient.DeviceCode code;
            try {
                code = signIn.github.deviceCode(signIn.clientId);
            } catch (GitHubException refused) {
                end(refused.reason() == GitHubException.Reason.UNREACHABLE ? Ending.UNREACHABLE : Ending.REFUSED,
                        refused.getMessage());
                return;
            }
            if (cancelled.get()) {
                end(Ending.CANCELLED, "The sign-in was cancelled.");
                return;
            }
            listener.code(code);
            Instant deadline = signIn.clock.instant().plus(scaled(code.expiresIn(), signIn.second));
            long interval = Math.max(0, code.interval().toSeconds());
            while (true) {
                if (!pause(interval, signIn.second)) {
                    end(Ending.CANCELLED, "The sign-in was cancelled.");
                    return;
                }
                if (signIn.clock.instant().isAfter(deadline)) {
                    end(Ending.EXPIRED, "The code has expired.");
                    return;
                }
                GitHubClient.TokenAnswer answer;
                try {
                    answer = signIn.github.token(signIn.clientId, code.deviceCode());
                } catch (GitHubException unreachable) {
                    // A moment without the network: keep asking until the code expires.
                    continue;
                }
                switch (answer) {
                    case GitHubClient.Waiting waiting -> {
                    }
                    case GitHubClient.SlowDown slowDown -> interval = slowDown.interval().isZero()
                            ? interval + 5 : slowDown.interval().toSeconds();
                    case GitHubClient.Expired expired -> {
                        end(Ending.EXPIRED, "The code has expired.");
                        return;
                    }
                    case GitHubClient.Declined declined -> {
                        end(Ending.DECLINED, "You declined on GitHub. Nothing was kept.");
                        return;
                    }
                    case GitHubClient.Refused refused -> {
                        end(Ending.REFUSED, GitHubClient.signInRefusal(refused.error(), refused.description()));
                        return;
                    }
                    case GitHubClient.Granted granted -> {
                        granted(signIn, granted);
                        return;
                    }
                }
            }
        }

        private void granted(GitHubSignIn signIn, GitHubClient.Granted granted) {
            try {
                String login = signIn.github.login(granted.token());
                signIn.keep(SignIn.of(login, granted, signIn.clock.instant()));
                listener.signedIn(login);
            } catch (GitHubException refused) {
                end(refused.reason() == GitHubException.Reason.UNREACHABLE ? Ending.UNREACHABLE : Ending.REFUSED,
                        refused.getMessage());
            }
        }

        private void end(Ending ending, String message) {
            listener.ended(cancelled.get() ? Ending.CANCELLED : ending,
                    cancelled.get() ? "The sign-in was cancelled." : message);
        }

        /** Waits a number of GitHub's seconds; false when cancelled. */
        private boolean pause(long seconds, Duration second) {
            if (cancelled.get()) {
                return false;
            }
            try {
                Thread.sleep(second.multipliedBy(seconds));
                return !cancelled.get();
            } catch (InterruptedException interrupted) {
                return false;
            }
        }

        private static Duration scaled(Duration duration, Duration second) {
            return second.multipliedBy(duration.toSeconds());
        }
    }

    /**
     * A listener that hands each event to another thread, such as the JavaFX application thread.
     *
     * @param listener the listener
     * @param thread   what runs a task on the other thread, such as {@code Platform::runLater}
     * @return the listener
     */
    public static DeviceFlow.Listener on(DeviceFlow.Listener listener, Consumer<Runnable> thread) {
        return new DeviceFlow.Listener() {
            @Override
            public void code(GitHubClient.DeviceCode code) {
                thread.accept(() -> listener.code(code));
            }

            @Override
            public void signedIn(String login) {
                thread.accept(() -> listener.signedIn(login));
            }

            @Override
            public void ended(DeviceFlow.Ending ending, String message) {
                thread.accept(() -> listener.ended(ending, message));
            }
        };
    }
}
