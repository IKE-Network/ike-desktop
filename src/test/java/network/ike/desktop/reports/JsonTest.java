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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JsonTest {

    @Test
    void readsGitHubsAnswerIntoPlainValues() {
        Map<String, Object> issue = Json.object("{\"number\": 1481, \"title\": \"Concept window \\\"freezes\\\"\","
                + " \"score\": 1.5, \"locked\": false, \"assignee\": null, \"labels\": [{\"name\": \"from:komet\"}],"
                + " \"user\": {\"login\": \"octocat\"}, \"body\": \"line one\\nline two \\u00e9\\/\"}");
        assertEquals(1481L, issue.get("number"));
        assertEquals("Concept window \"freezes\"", issue.get("title"));
        assertEquals(1.5, issue.get("score"));
        assertEquals(false, issue.get("locked"));
        assertNull(issue.get("assignee"));
        assertEquals("octocat", Json.text(Json.member(issue, "user"), "login"));
        assertEquals("line one\nline two \u00e9/", Json.text(issue, "body"));
        assertEquals(List.of(Map.of("name", "from:komet")), issue.get("labels"));
    }

    @Test
    void writesWhatItReadsBack() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("title", "Tabs\tand \"quotes\" and \\ and \u0001");
        value.put("count", 3L);
        value.put("list", List.of(true, "x"));
        value.put("none", null);
        String written = Json.write(value);
        assertEquals(value, Json.object(written));
        assertEquals("{\"a\":\"\\n\"}", Json.write(Map.of("a", "\n")));
    }

    @Test
    void refusesTextThatIsNotJson() {
        assertThrows(IllegalArgumentException.class, () -> Json.read("{\"a\": }"));
        assertThrows(IllegalArgumentException.class, () -> Json.read("[1, 2"));
        assertThrows(IllegalArgumentException.class, () -> Json.read("{\"a\": 1} trailing"));
        assertThrows(IllegalArgumentException.class, () -> Json.read("\"\\x\""));
        assertThrows(IllegalArgumentException.class, () -> Json.object("[]"));
        assertThrows(IllegalArgumentException.class, () -> Json.objects("{}"));
    }

    @Test
    void anArrayOfObjectsLeavesOutWhatIsNotAnObject() {
        assertEquals(1, Json.objects("[{\"a\":1}, 2, \"three\"]").size());
    }
}
