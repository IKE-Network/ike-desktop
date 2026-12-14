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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Where a secret is kept between runs: the operating system's own credential store, reached through the tool
 * each system provides, so no library and no native code are needed. The secret goes to the tool on its
 * standard input, never as an argument, which other programs on the computer could read.
 * <ul>
 *   <li>macOS: the login keychain, through {@code /usr/bin/security};</li>
 *   <li>Windows: Credential Manager, through Windows PowerShell's {@code PasswordVault};</li>
 *   <li>Linux: the Secret Service, through {@code secret-tool}.</li>
 * </ul>
 * Where none of them is there, the secret is kept only until the application quits ({@link #inMemory}).
 */
public interface CredentialStore {

    /**
     * Reads the secret.
     *
     * @return the secret, or empty when none is kept
     * @throws IOException when the store cannot be read
     */
    Optional<String> read() throws IOException;

    /**
     * Keeps a secret, in place of the one kept before.
     *
     * @param secret the secret
     * @throws IOException when the store cannot be written
     */
    void write(String secret) throws IOException;

    /**
     * Removes the secret. Removing one that is not kept does nothing.
     *
     * @throws IOException when the store cannot be written
     */
    void delete() throws IOException;

    /** @return whether the secret outlasts the application */
    boolean lasting();

    /** @return where the secret is kept, in words a person can be shown, such as "your login keychain" */
    String where();

    /**
     * The credential store of this computer, for one secret.
     *
     * @param service what the secret is for, as the store names it
     * @param account whose secret it is, or which of several
     * @param label   what a person sees in the store's own application, such as Keychain Access
     * @return the store
     */
    static CredentialStore forThisComputer(String service, String account, String label) {
        String system = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (system.startsWith("mac") && Files.isExecutable(Path.of(MacKeychain.SECURITY))) {
            return new MacKeychain(service, account, label, null);
        }
        if (system.startsWith("windows")) {
            return new WindowsCredentials(service, account);
        }
        if (system.contains("linux") && SecretService.available()) {
            return new SecretService(service, account, label);
        }
        return inMemory(service, account);
    }

    /**
     * A store that keeps the secret only until the application quits: one for each service and account, shared
     * by the whole application.
     *
     * @param service what the secret is for
     * @param account whose it is
     * @return the store
     */
    static CredentialStore inMemory(String service, String account) {
        return new InMemory(service + "\u0000" + account);
    }

    // ---------------------------------------------------------------- the stores

    /** The secret kept until the application quits. */
    final class InMemory implements CredentialStore {

        private static final Map<String, String> SECRETS = new ConcurrentHashMap<>();
        private final String key;

        private InMemory(String key) {
            this.key = key;
        }

        @Override
        public Optional<String> read() {
            return Optional.ofNullable(SECRETS.get(key));
        }

        @Override
        public void write(String secret) {
            SECRETS.put(key, secret);
        }

        @Override
        public void delete() {
            SECRETS.remove(key);
        }

        @Override
        public boolean lasting() {
            return false;
        }

        @Override
        public String where() {
            return "this application, until it quits";
        }
    }

    /**
     * A macOS keychain, through {@code security}. The secret is kept Base64-encoded, so no quoting can go wrong
     * on the way in, and is written by {@code security -i}, which reads its command from standard input.
     */
    final class MacKeychain implements CredentialStore {

        static final String SECURITY = "/usr/bin/security";

        /** {@code security}'s exit status for an item that is not there. */
        private static final int NOT_FOUND = 44;

        private final String service;
        private final String account;
        private final String label;
        private final Path keychain;

        /**
         * A secret in a keychain.
         *
         * @param service  the item's service
         * @param account  the item's account
         * @param label    the item's name in Keychain Access
         * @param keychain the keychain file, or {@code null} for the login keychain
         */
        MacKeychain(String service, String account, String label, Path keychain) {
            this.service = plain(service);
            this.account = plain(account);
            this.label = plain(label);
            this.keychain = keychain;
        }

        @Override
        public Optional<String> read() throws IOException {
            List<String> command = new ArrayList<>(List.of(SECURITY, "find-generic-password",
                    "-s", service, "-a", account, "-w"));
            keychain().ifPresent(command::add);
            Commands.Result result = Commands.run(command, "");
            if (result.exit() == NOT_FOUND) {
                return Optional.empty();
            }
            result.orFail("read the keychain");
            return Optional.of(decode(result.out().strip()));
        }

        @Override
        public void write(String secret) throws IOException {
            String encoded = Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8));
            String line = "add-generic-password -U -s \"" + service + "\" -a \"" + account + "\" -l \"" + label
                    + "\" -w " + encoded + keychain().map(file -> " \"" + plain(file) + "\"").orElse("") + "\n";
            Commands.run(List.of(SECURITY, "-i"), line).orFail("write to the keychain");
            // security -i reports a failed command only in what it prints, so read the secret back.
            if (!read().filter(secret::equals).isPresent()) {
                throw new IOException("The keychain did not keep the sign-in.");
            }
        }

        @Override
        public void delete() throws IOException {
            List<String> command = new ArrayList<>(List.of(SECURITY, "delete-generic-password",
                    "-s", service, "-a", account));
            keychain().ifPresent(command::add);
            Commands.Result result = Commands.run(command, "");
            if (result.exit() != NOT_FOUND) {
                result.orFail("remove the sign-in from the keychain");
            }
        }

        @Override
        public boolean lasting() {
            return true;
        }

        @Override
        public String where() {
            return keychain == null ? "your login keychain" : "the keychain " + keychain.getFileName();
        }

        private Optional<String> keychain() {
            return Optional.ofNullable(keychain).map(Path::toString);
        }

        private static String decode(String encoded) throws IOException {
            try {
                return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException notBase64) {
                throw new IOException("The keychain item is not one this application wrote.");
            }
        }

        private static String plain(String text) {
            if (text.contains("\"") || text.contains("\n") || text.contains("\\")) {
                throw new IllegalArgumentException("Not a plain keychain name: " + text);
            }
            return text;
        }
    }

    /**
     * Windows Credential Manager, through Windows PowerShell's {@code PasswordVault}. The script, which names
     * only the service and account, goes as {@code -EncodedCommand}; the secret goes on standard input.
     */
    final class WindowsCredentials implements CredentialStore {

        private static final String VAULT = "$ErrorActionPreference = 'Stop'\n"
                + "[void][Windows.Security.Credentials.PasswordVault,Windows.Security.Credentials,ContentType=WindowsRuntime]\n"
                + "$vault = New-Object Windows.Security.Credentials.PasswordVault\n";

        /** The script's exit status for an item that is not there. */
        private static final int NOT_FOUND = 44;

        private final String service;
        private final String account;

        WindowsCredentials(String service, String account) {
            this.service = quoted(service);
            this.account = quoted(account);
        }

        @Override
        public Optional<String> read() throws IOException {
            Commands.Result result = powerShell(VAULT
                    + "try { $item = $vault.Retrieve(" + service + ", " + account + ") } catch { exit " + NOT_FOUND + " }\n"
                    + "$item.RetrievePassword()\n"
                    + "[Console]::Out.Write($item.Password)\n", "");
            if (result.exit() == NOT_FOUND) {
                return Optional.empty();
            }
            result.orFail("read Credential Manager");
            return Optional.of(result.out());
        }

        @Override
        public void write(String secret) throws IOException {
            powerShell(VAULT
                    + "$secret = [Console]::In.ReadToEnd()\n"
                    + "try { $vault.Remove($vault.Retrieve(" + service + ", " + account + ")) } catch { }\n"
                    + "$vault.Add((New-Object Windows.Security.Credentials.PasswordCredential(" + service + ", "
                    + account + ", $secret)))\n", secret).orFail("write to Credential Manager");
        }

        @Override
        public void delete() throws IOException {
            powerShell(VAULT
                    + "try { $vault.Remove($vault.Retrieve(" + service + ", " + account + ")) } catch { }\n", "")
                    .orFail("remove the sign-in from Credential Manager");
        }

        @Override
        public boolean lasting() {
            return true;
        }

        @Override
        public String where() {
            return "Windows Credential Manager";
        }

        private static Commands.Result powerShell(String script, String input) throws IOException {
            String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            return Commands.run(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded),
                    input);
        }

        private static String quoted(String text) {
            return "'" + text.replace("'", "''") + "'";
        }
    }

    /** The Secret Service of a Linux desktop, through {@code secret-tool}, which reads the secret from standard input. */
    final class SecretService implements CredentialStore {

        private final String service;
        private final String account;
        private final String label;

        SecretService(String service, String account, String label) {
            this.service = service;
            this.account = account;
            this.label = label;
        }

        static boolean available() {
            String path = System.getenv().getOrDefault("PATH", "");
            for (String folder : path.split(java.io.File.pathSeparator)) {
                if (!folder.isBlank() && Files.isExecutable(Path.of(folder, "secret-tool"))) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public Optional<String> read() throws IOException {
            Commands.Result result = Commands.run(List.of("secret-tool", "lookup", "service", service, "account", account), "");
            return result.exit() == 0 && !result.out().isEmpty() ? Optional.of(result.out()) : Optional.empty();
        }

        @Override
        public void write(String secret) throws IOException {
            Commands.run(List.of("secret-tool", "store", "--label=" + label, "service", service, "account", account), secret)
                    .orFail("write to the Secret Service");
        }

        @Override
        public void delete() throws IOException {
            Commands.run(List.of("secret-tool", "clear", "service", service, "account", account), "");
        }

        @Override
        public boolean lasting() {
            return true;
        }

        @Override
        public String where() {
            return "your desktop's keyring";
        }
    }

    /** Runs a tool with its input on standard input, and waits a while for it. */
    final class Commands {

        private static final Duration WAIT = Duration.ofSeconds(30);

        private Commands() {
        }

        /**
         * What a tool did.
         *
         * @param exit its exit status
         * @param out  what it printed on standard output
         * @param err  what it printed on standard error
         */
        record Result(int exit, String out, String err) {

            Result orFail(String doing) throws IOException {
                if (exit != 0) {
                    throw new IOException("Could not " + doing + " (status " + exit + ")"
                            + (err.isBlank() ? "." : ": " + err.strip()));
                }
                return this;
            }
        }

        static Result run(List<String> command, String input) throws IOException {
            Process process = new ProcessBuilder(command).start();
            CompletableFuture<String> out = drain(process.getInputStream());
            CompletableFuture<String> err = drain(process.getErrorStream());
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            try {
                if (!process.waitFor(WAIT.toSeconds(), TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new IOException(command.getFirst() + " did not finish in " + WAIT.toSeconds() + " seconds.");
                }
                return new Result(process.exitValue(), out.join(), err.join());
            } catch (InterruptedException interrupted) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Stopped while waiting for " + command.getFirst() + ".");
            }
        }

        private static CompletableFuture<String> drain(InputStream stream) {
            CompletableFuture<String> text = new CompletableFuture<>();
            Thread.ofVirtual().start(() -> {
                try (stream) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    stream.transferTo(bytes);
                    text.complete(bytes.toString(StandardCharsets.UTF_8));
                } catch (IOException failure) {
                    text.complete("");
                }
            });
            return text;
        }
    }
}
