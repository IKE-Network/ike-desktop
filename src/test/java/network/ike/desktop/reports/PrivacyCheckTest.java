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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivacyCheckTest {

    private final PrivacyCheck check = new PrivacyCheck("/Users/jdoe", "jdoe", List.of("Workbench.local", "Workbench", "localhost"));

    @Test
    void homeFoldersAreWrittenFromTheTilde() {
        assertEquals("Could not open ~/Solor/my-kb/store", check.scrubbed("Could not open /Users/jdoe/Solor/my-kb/store"));
        assertEquals("~/x and ~/y and ~\\AppData", check.scrubbed("/Users/someone/x and /home/other/y and C:\\Users\\Pat\\AppData"));
    }

    @Test
    void theComputersNameBecomesThisComputerButLocalhostStays() {
        assertEquals("Komet on this computer could not reach localhost",
                check.scrubbed("Komet on Workbench.local could not reach localhost"));
        assertEquals("this computer", check.scrubbed("WORKBENCH"));
    }

    @Test
    void keysEmailsAndTheUserNameAreFoundForThePersonToDecide() {
        String text = "key sk-ant-api03-abcdefghijklmnop and ghp_0123456789abcdefghijABCDEFGHIJ, write to "
                + "pat@example.org or support@ike.network; ask jdoe; password: hunter2";
        List<PrivacyCheck.Finding> found = check.findings(text);
        assertEquals(List.of(
                new PrivacyCheck.Finding(PrivacyCheck.Kind.KEY, "sk-ant-api03-abcdefghijklmnop"),
                new PrivacyCheck.Finding(PrivacyCheck.Kind.KEY, "ghp_0123456789abcdefghijABCDEFGHIJ"),
                new PrivacyCheck.Finding(PrivacyCheck.Kind.KEY, "password: hunter2"),
                new PrivacyCheck.Finding(PrivacyCheck.Kind.EMAIL, "pat@example.org"),
                new PrivacyCheck.Finding(PrivacyCheck.Kind.USER_NAME, "jdoe")), found);
    }

    @Test
    void aWordThatContainsTheUserNameIsNotTheUserName() {
        assertEquals(List.of(), check.findings("jdoes and xjdoe are other words"));
    }

    @Test
    void aFindingIsRemovedEverywhereItOccurs() {
        PrivacyCheck.Finding email = new PrivacyCheck.Finding(PrivacyCheck.Kind.EMAIL, "pat@example.org");
        assertEquals("[an email address removed] wrote to [an email address removed]",
                PrivacyCheck.without("pat@example.org wrote to pat@example.org", email));
    }

    @Test
    void theCheckForThisComputerKnowsItsHomeFolder() {
        String home = System.getProperty("user.home");
        assertTrue(PrivacyCheck.forThisComputer().scrubbed(home + "/x").equals("~/x"));
    }
}
