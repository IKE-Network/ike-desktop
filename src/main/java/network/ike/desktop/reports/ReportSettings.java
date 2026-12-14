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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Where an application's problem reports go, and what they say about it: the GitHub repository, the GitHub
 * app a person signs in through, and the applications a report can be about.
 *
 * <p>For a trial, the system properties {@value #REPOSITORY_PROPERTY} and {@value #CLIENT_ID_PROPERTY} send
 * an application's reports to another repository, through another GitHub app, without a new build.
 *
 * @param repository the repository, as {@code owner/name}
 * @param clientId   the GitHub app's client ID; without one nobody can sign in, and a report opens on
 *                   GitHub's new-issue page
 * @param subjects   what a report can be about, the application itself first
 * @param recentLog  the warnings and errors the application logged in this run, newest last, which a person
 *                   may add to a report
 * @param api        GitHub's REST API
 * @param web        GitHub's site
 */
public record ReportSettings(String repository, Optional<String> clientId, List<Subject> subjects,
                             Supplier<List<String>> recentLog, URI api, URI web) {

    /** The system property that names another repository for the reports, for a trial. */
    public static final String REPOSITORY_PROPERTY = "network.ike.reports.repository";

    /** The system property that names another GitHub app's client ID, for a trial. */
    public static final String CLIENT_ID_PROPERTY = "network.ike.reports.clientId";

    /** The repository IKE's applications report problems in. */
    public static final String IKE_ISSUES = "IKE-Network/ike-issues";

    /**
     * The Client ID of the IKE Network Reports GitHub App, which every IKE application signs in through, so that
     * one sign-in serves them all. A Client ID is public: it names the app, and signs in nobody. The app belongs to
     * IKE-Network (app ID 6200397), may read and write issues and nothing else, and allows the device flow.
     */
    public static final String IKE_REPORTS_APP = "Iv23liF6GpAwPJMQOF18";

    /**
     * What a report can be about: an application.
     *
     * @param name     its name, as the report and the form say it
     * @param label    the label its reports carry in the repository, such as {@code from:komet}
     * @param template the issue template its reports open with on GitHub's page, such as {@code komet-report.yml}
     * @param facts    what a report says about it: its version, the system, Java, and the like; never anything
     *                 about the person
     */
    public record Subject(String name, String label, String template, Supplier<String> facts) {

        /**
         * Checks the values.
         *
         * @param name     the name
         * @param label    the label
         * @param template the template
         * @param facts    the facts
         */
        public Subject {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(template, "template");
            Objects.requireNonNull(facts, "facts");
        }
    }

    /**
     * Checks the values.
     *
     * @param repository the repository
     * @param clientId   the client ID, if any
     * @param subjects   the subjects, at least one
     * @param recentLog  the recent warnings and errors
     * @param api        the REST API
     * @param web        the site
     */
    public ReportSettings {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(clientId, "clientId");
        subjects = List.copyOf(subjects);
        if (subjects.isEmpty()) {
            throw new IllegalArgumentException("A report must be about something");
        }
        Objects.requireNonNull(recentLog, "recentLog");
        Objects.requireNonNull(api, "api");
        Objects.requireNonNull(web, "web");
    }

    /**
     * Reports about one application, in a repository on GitHub, through a GitHub app.
     *
     * @param repository the repository, as {@code owner/name}
     * @param clientId   the GitHub app's client ID, or blank when there is none yet
     * @param subject    the application
     * @return the settings
     */
    public static ReportSettings of(String repository, String clientId, Subject subject) {
        return new ReportSettings(repository, clientId == null || clientId.isBlank() ? Optional.empty()
                : Optional.of(clientId.strip()), List.of(subject), List::of, GitHubClient.API, GitHubClient.WEB);
    }

    /**
     * The same settings, with another application a report can be about.
     *
     * @param subject the application
     * @return the settings
     */
    public ReportSettings withSubject(Subject subject) {
        List<Subject> more = new ArrayList<>(subjects);
        more.add(subject);
        return new ReportSettings(repository, clientId, more, recentLog, api, web);
    }

    /**
     * The same settings, with the warnings and errors the application logged in this run.
     *
     * @param lines what reads them, newest last
     * @return the settings
     */
    public ReportSettings withRecentLog(Supplier<List<String>> lines) {
        return new ReportSettings(repository, clientId, subjects, lines, api, web);
    }

    /**
     * The same settings, at another GitHub: a GitHub Enterprise server, or a server that answers as GitHub does
     * for a test.
     *
     * @param restApi the REST API's address
     * @param site    the site's address
     * @return the settings
     */
    public ReportSettings atGitHub(URI restApi, URI site) {
        return new ReportSettings(repository, clientId, subjects, recentLog, restApi, site);
    }

    /**
     * The settings as this run uses them: with the repository and the client ID the system properties name for
     * a trial, when they name one.
     *
     * @return the settings
     */
    public ReportSettings inThisRun() {
        String trialRepository = System.getProperty(REPOSITORY_PROPERTY, "").strip();
        String trialClient = System.getProperty(CLIENT_ID_PROPERTY, "").strip();
        return new ReportSettings(trialRepository.isEmpty() ? repository : trialRepository,
                trialClient.isEmpty() ? clientId : Optional.of(trialClient), subjects, recentLog, api, web);
    }

    /**
     * The subject of a given name.
     *
     * @param name its name; blank for the application itself
     * @return the subject, or the application itself when none has that name
     */
    public Subject subject(String name) {
        return subjects.stream().filter(subject -> subject.name().equals(name)).findFirst().orElse(subjects.getFirst());
    }
}
