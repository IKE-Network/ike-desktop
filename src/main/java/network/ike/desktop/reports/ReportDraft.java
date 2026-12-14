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

import java.util.List;
import java.util.Objects;

/**
 * What a person, or an assistant for them, has written of a report so far. A draft is never sent by itself:
 * it fills in the Report a Problem window, where the person reads it and sends it.
 *
 * @param subject      the name of the application it is about; blank for the application it is reported from
 * @param title        its title
 * @param whatHappened what happened
 * @param expected     what the person expected
 * @param steps        the steps to make it happen again; may be blank
 * @param leftOut      what the drafter left out of the report and why, shown beside it and never sent
 * @param draftedBy    who drafted it, such as "the Komet Assistant"; blank when the person writes it
 */
public record ReportDraft(String subject, String title, String whatHappened, String expected, String steps,
                          List<String> leftOut, String draftedBy) {

    /**
     * Checks the values.
     *
     * @param subject      the application it is about, or blank
     * @param title        the title
     * @param whatHappened what happened
     * @param expected     what was expected
     * @param steps        the steps
     * @param leftOut      what was left out
     * @param draftedBy    who drafted it, or blank
     */
    public ReportDraft {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(whatHappened, "whatHappened");
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(steps, "steps");
        leftOut = List.copyOf(leftOut);
        Objects.requireNonNull(draftedBy, "draftedBy");
    }

    /** @return a draft with nothing written yet, about the application it is reported from */
    public static ReportDraft empty() {
        return new ReportDraft("", "", "", "", "", List.of(), "");
    }
}
