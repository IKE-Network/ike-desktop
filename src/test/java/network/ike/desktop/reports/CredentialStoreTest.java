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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CredentialStoreTest {

    @Test
    void theStoreInMemoryIsSharedByTheApplicationAndLastsUntilItQuits() throws IOException {
        String account = UUID.randomUUID().toString();
        CredentialStore one = CredentialStore.inMemory("service", account);
        CredentialStore two = CredentialStore.inMemory("service", account);
        assertEquals(Optional.empty(), one.read());
        one.write("secret");
        assertEquals(Optional.of("secret"), two.read());
        two.delete();
        assertEquals(Optional.empty(), one.read());
        assertFalse(one.lasting());
    }

    /**
     * The macOS keychain, through {@code security}, in a keychain file made for the test: never the login keychain.
     */
    @Test
    @EnabledOnOs(OS.MAC)
    void aMacKeychainKeepsReplacesAndRemovesASignIn(@TempDir Path folder) throws IOException {
        Path keychain = folder.resolve("test.keychain-db");
        CredentialStore.Commands.run(List.of(CredentialStore.MacKeychain.SECURITY, "create-keychain", "-p", "test",
                keychain.toString()), "").orFail("make a test keychain");
        try {
            CredentialStore.MacKeychain store = new CredentialStore.MacKeychain(GitHubSignIn.SERVICE, "Iv1.test",
                    GitHubSignIn.LABEL, keychain);
            assertEquals(Optional.empty(), store.read());
            SignIn first = new SignIn("alice", "ghu_first", Instant.parse("2026-12-13T20:00:00Z"), "ghr_first", null);
            store.write(first.toJson());
            assertEquals(first, SignIn.fromJson(store.read().orElseThrow()));
            SignIn second = new SignIn("alice", "ghu_second \"quoted\" 'and' $odd", null, "", null);
            store.write(second.toJson());
            assertEquals(second, SignIn.fromJson(store.read().orElseThrow()));
            store.delete();
            assertEquals(Optional.empty(), store.read());
            store.delete();
            assertTrue(store.lasting());
        } finally {
            CredentialStore.Commands.run(List.of(CredentialStore.MacKeychain.SECURITY, "delete-keychain",
                    keychain.toString()), "");
        }
    }

    @Test
    @EnabledOnOs(OS.MAC)
    void onAMacTheStoreIsTheLoginKeychain() {
        CredentialStore store = CredentialStore.forThisComputer(GitHubSignIn.SERVICE, "Iv1.never-written",
                GitHubSignIn.LABEL);
        assertEquals("your login keychain", store.where());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsCredentialManagerKeepsAndRemovesASignIn() throws IOException {
        CredentialStore store = new CredentialStore.WindowsCredentials(GitHubSignIn.SERVICE + ".test",
                UUID.randomUUID().toString());
        try {
            store.write("{\"login\":\"alice\",\"token\":\"ghu_1 'quoted'\"}");
            assertEquals(Optional.of("{\"login\":\"alice\",\"token\":\"ghu_1 'quoted'\"}"), store.read());
        } finally {
            store.delete();
        }
        assertEquals(Optional.empty(), store.read());
    }
}
