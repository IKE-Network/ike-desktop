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

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportTextTest {

    private static final URI WEB = URI.create("https://github.com/");

    @Test
    void theTextHasTheTemplatesHeadingsAndSaysWhereItWasSentFrom() {
        String about = ReportText.about("Komet 26.1213.1500\nmacOS 26.6 on aarch64",
                ReportText.sentFrom("Komet", "26.1213.1500", "Komet"));
        String body = ReportText.body(new ReportText.Fields("Window freezes", "It froze.", "", "1. Open it", about, ""));
        assertEquals("""
                ### What happened

                It froze.

                ### What you expected

                _No response_

                ### Steps to repeat it

                1. Open it

                ### About this application

                ```text
                Komet 26.1213.1500
                macOS 26.6 on aarch64

                Sent from Komet 26.1213.1500.
                ```""", body);
    }

    @Test
    void theSentFromLineNamesWhatTheReportIsAboutWhenThatIsAnotherApplication() {
        assertEquals("Sent from IKE Dashboard 26.1213.900, about Komet.",
                ReportText.sentFrom("IKE Dashboard", "26.1213.900", "Komet"));
        assertEquals("Sent from Komet (a development version).", ReportText.sentFrom("Komet", "", "Komet"));
    }

    @Test
    void warningsAndErrorsAreTheirOwnSectionOnlyWhenChosen() {
        String body = ReportText.body(new ReportText.Fields("t", "x", "y", "z", "about", "WARN one\nERROR two"));
        assertTrue(body.endsWith("### Recent warnings and errors\n\n```text\nWARN one\nERROR two\n```"), body);
    }

    @Test
    void aBlockIsFencedByMoreBackticksThanItsTextHas() {
        assertEquals("`````text\nsome ```` code\n`````", ReportText.block("some ```` code"));
    }

    @Test
    void theNewIssuePageCarriesTheTemplateAndEveryField() {
        ReportText.Fields fields = new ReportText.Fields("Window freezes", "It froze & stayed.", "It opens.",
                "1. Open it", "Komet 1\n\nSent from Komet 1.", "");
        ReportText.NewIssuePage page = ReportText.newIssuePage(WEB, "IKE-Network/ike-issues", "komet-report.yml", fields);
        assertFalse(page.shortened());
        assertTrue(page.page().toString().startsWith("https://github.com/IKE-Network/ike-issues/issues/new?"));
        Map<String, String> query = query(page.page());
        assertEquals("komet-report.yml", query.get("template"));
        assertEquals("Window freezes", query.get("title"));
        assertEquals("It froze & stayed.", query.get("what-happened"));
        assertEquals("It opens.", query.get("expected"));
        assertEquals("1. Open it", query.get("steps"));
        assertEquals("Komet 1\n\nSent from Komet 1.", query.get("about"));
        assertFalse(query.containsKey("log"));
        assertFalse(query.containsKey("labels"), "a labels parameter gives 404 to anyone who may not label");
        assertFalse(page.page().toString().contains("+"), "spaces are written %20");
    }

    @Test
    void aLongReportLeavesTheLogOutFirstThenShortensTheLongestFieldsAndIsWholeOnTheClipboard() {
        String log = "WARN ".repeat(2000);
        ReportText.Fields onlyLogLong = new ReportText.Fields("t", "short", "short", "short", "about", log);
        ReportText.NewIssuePage withoutLog = ReportText.newIssuePage(WEB, "o/r", "k.yml", onlyLogLong);
        assertTrue(withoutLog.shortened());
        assertFalse(query(withoutLog.page()).containsKey("log"));
        assertTrue(query(withoutLog.page()).get("what-happened").contains(ReportText.SHORTENED));
        assertTrue(withoutLog.whole().contains(log.strip()));

        String happened = "It happened again, and again. ".repeat(400);
        ReportText.Fields long_ = new ReportText.Fields("t", happened, "expected", "steps", "about", "");
        ReportText.NewIssuePage cut = ReportText.newIssuePage(WEB, "o/r", "k.yml", long_);
        assertTrue(cut.shortened());
        assertTrue(cut.page().toString().length() <= ReportText.MAX_ADDRESS + ReportText.SHORTENED.length() * 3,
                "length " + cut.page().toString().length());
        Map<String, String> query = query(cut.page());
        assertTrue(query.get("what-happened").endsWith(ReportText.SHORTENED));
        assertEquals("expected", query.get("expected"));
        assertEquals("about", query.get("about"));
        assertEquals(ReportText.body(long_), cut.whole());
    }

    private static Map<String, String> query(URI page) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String pair : page.getRawQuery().split("&")) {
            int equals = pair.indexOf('=');
            fields.put(pair.substring(0, equals), URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
        }
        return fields;
    }
}
