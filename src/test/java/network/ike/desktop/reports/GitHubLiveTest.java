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
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads GitHub itself, without sign-in, to see that its answers are read as the local stand-in's are. It sends
 * nothing and uses three of the 60 requests an hour GitHub allows without sign-in, so it runs only when asked:
 * {@code -Dike.github.live=true}.
 */
@EnabledIfSystemProperty(named = "ike.github.live", matches = "true")
class GitHubLiveTest {

    @Test
    void readsTheOpenIssuesOfIkeIssuesAndTheRepliesToOne() throws GitHubException {
        GitHubClient github = new GitHubClient(GitHubClient.API, GitHubClient.WEB);
        List<Issue> issues = github.issues(ReportSettings.IKE_ISSUES, GitHubClient.IssueQuery.open("komet"),
                Optional.empty());
        assertFalse(issues.isEmpty());
        for (Issue issue : issues) {
            assertTrue(issue.open());
            assertTrue(issue.labels().contains("komet"), issue.toString());
            assertTrue(issue.page().toString().startsWith("https://github.com/IKE-Network/ike-issues/issues/"));
            assertFalse(issue.author().isBlank());
        }
        Issue answered = issues.stream().filter(issue -> issue.replies() > 0).findFirst().orElse(issues.getFirst());
        List<Reply> replies = github.replies(ReportSettings.IKE_ISSUES, answered.number(), Optional.empty());
        assertTrue(replies.size() <= answered.replies());
    }
}
