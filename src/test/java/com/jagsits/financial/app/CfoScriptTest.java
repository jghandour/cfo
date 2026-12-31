package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static net.javacrumbs.jsonunit.core.Option.IGNORING_ARRAY_ORDER;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.json.JsonMapper;

/**
 * The command line's script (src/main/dist/bin/cfo, docs/architecture.md, app) against the app on a random port, named
 * by {@code CFO_URL}, so it never starts one of its own: a command by its operationId answers what its endpoint does, a
 * 400 is its problem on stderr, and the exits are the script's. Needs sh and curl, as the script does.
 */
@SpringBootTest(classes = CfoApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class CfoScriptTest implements WithAssertions {

    private static final Path CFO = Path.of("src/main/dist/bin/cfo");
    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/personal-tax");

    @LocalServerPort
    int port;

    private record Run(int exit, String out, String err) {}

    private Run cfo(String... arguments) throws IOException, InterruptedException {
        var command = new ArrayList<>(List.of(CFO.toString()));
        command.addAll(List.of(arguments));
        var builder = new ProcessBuilder(command);
        builder.environment().put("CFO_URL", "http://localhost:" + port);
        var process = builder.start();
        var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        var err = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Run(process.waitFor(), out, err);
    }

    @Test
    void aCommandAnswersWhatItsEndpointDoes() throws Exception {
        var scenario = SCENARIOS.resolve("wire-contract");

        var run = cfo("personal-tax", "-f", scenario.resolve("request.json").toString());

        assertThat(run.exit()).as(run.err()).isZero();
        assertThatJson(run.out())
                .whenIgnoringPaths("engine.version")
                .isEqualTo(Files.readString(scenario.resolve("response.json")));
    }

    @Test
    void aQueryParameterIsAnOption() throws Exception {
        var run = cfo("personal-tax-marginal-rates", "--year", "2026", "--age", "67");

        assertThat(run.exit()).as(run.err()).isZero();
        assertThatJson(run.out()).isObject().isNotEmpty();
    }

    @Test
    void aBadRequestIsItsProblemOnStderr() throws Exception {
        var scenario = SCENARIOS.resolve("invalid-child-care-who-paid");

        var run = cfo("personal-tax", "-f", scenario.resolve("request.json").toString());

        assertThat(run.exit()).isEqualTo(1);
        assertThat(run.out()).isEmpty();
        assertThatJson(run.err()).when(IGNORING_ARRAY_ORDER).node("errors").isEqualTo(errorsOf(scenario));
    }

    private static String errorsOf(Path scenario) throws IOException {
        var response = JsonMapper.shared().readTree(Files.readString(scenario.resolve("response.json")));
        return response.get("errors").toString();
    }

    @Test
    void anUnknownCommandOrAMissingArgumentIsExitTwo() throws Exception {
        var unknown = cfo("no-such-command");
        assertThat(unknown.exit()).isEqualTo(2);
        assertThat(unknown.err()).contains("no command no-such-command");

        var missing = cfo("plans-put");
        assertThat(missing.exit()).isEqualTo(2);
        assertThat(missing.err()).contains("needs its path's file");
    }

    @Test
    void theListIsTheTablesCommands() throws Exception {
        var run = cfo("--list");

        assertThat(run.exit()).isZero();
        assertThat(run.out()).contains("personal-tax ", "/api/v1/personal/tax ", "Personal tax\n", "plans-put");
    }

    @Test
    void helpListsTheGuidesSections() throws Exception {
        var run = cfo("help");

        assertThat(run.exit()).as(run.err()).isZero();
        assertThat(run.out()).contains("personal/personal-tax ", "Personal tax\n", "planning/accounts ");
    }

    @Test
    void helpPrintsTheSectionByACommandOrByName() throws Exception {
        var byCommand = cfo("help", "personal-tax");
        var byName = cfo("help", "personal/personal-tax");

        assertThat(byCommand.exit()).as(byCommand.err()).isZero();
        assertThat(byCommand.out()).startsWith("# Personal tax\n");
        assertThat(byName.out()).isEqualTo(byCommand.out());
    }

    @Test
    void helpAtAYearShowsThatYearsFiguresAndARefusedYearIsExitOne() throws Exception {
        var latest = cfo("help", "planning/accounts");
        var earlier = cfo("help", "planning/accounts", "--year", "2025");
        var refused = cfo("help", "planning/accounts", "--year", "1999");

        assertThat(earlier.exit()).as(earlier.err()).isZero();
        assertThat(earlier.out()).isNotEqualTo(latest.out()).startsWith("# ");
        assertThat(refused.exit()).isEqualTo(1);
        assertThat(refused.err()).contains("or later");
    }

    @Test
    void helpOnAnUnknownNameIsExitTwo() throws Exception {
        var run = cfo("help", "no-such-thing");

        assertThat(run.exit()).isEqualTo(2);
        assertThat(run.err()).contains("no section or command no-such-thing");
    }

    @Test
    void theUsageNamesHelp() throws Exception {
        var run = cfo("--help");

        assertThat(run.exit()).isZero();
        assertThat(run.out()).contains("cfo help");
    }
}
