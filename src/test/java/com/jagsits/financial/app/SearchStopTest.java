package com.jagsits.financial.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.jagsits.financial.common.Json;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A search stopped while it runs returns the best of the plans it had projected, marked stopped: a scenario can't stop
 * a request it's waiting on. The one-at-a-time size scenario's search, from ten starts (at most 910 plans), stopped
 * once it has started.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class SearchStopTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path REQUEST =
            Path.of("src/test/resources/scenarios/optimizations-size/wire-contract/request.json");

    @Autowired
    MockMvc mvc;

    @Test
    void aStoppedSearchReturnsItsBestSoFar() throws Exception {
        var request = (ObjectNode) JSON.readTree(REQUEST.toFile());
        // Long enough to stop: ten starts, each plan run under every stress case too.
        request.put("searchId", "stop-test");
        request.put("starts", 10);
        var cases = request.putArray("stressCases");
        for (var preset : List.of(
                "CRASH_AT_RETIREMENT",
                "CRASH_NOW",
                "LOST_DECADE",
                "HIGH_INFLATION",
                "STAGFLATION",
                "LONGEVITY",
                "EARLY_DEATH")) {
            cases.addObject().put("_type", "PRESET").put("preset", preset);
        }
        var search = CompletableFuture.supplyAsync(() -> {
            try {
                return mvc.perform(post("/api/v1/optimizations")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(JSON.writeValueAsString(request)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        int status = 404;
        for (int tries = 0; tries < 1000 && status != 200 && !search.isDone(); tries++) {
            status = mvc.perform(get("/api/v1/optimizations/searches/stop-test"))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            if (status != 200) {
                // Polling a request that runs on another thread, as the page does.
                //noinspection BusyWait
                Thread.sleep(10);
            }
        }
        assertThat(status)
                .as(() -> search.isDone() ? search.join() : "still running")
                .isEqualTo(200);
        // The same id again while it runs: refused, the first still there to stop.
        var again = mvc.perform(post("/api/v1/optimizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(request)))
                .andReturn()
                .getResponse();
        assertThat(again.getStatus()).isEqualTo(400);
        assertThat(again.getContentAsString()).contains("searchId").contains("is already running");
        assertThat(mvc.perform(delete("/api/v1/optimizations/searches/stop-test"))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(204);

        JsonNode response = JSON.readTree(search.join());
        assertThat(response.get("stopped").asBoolean()).isTrue();
        assertThat(response.get("runs").asInt()).isLessThan(910);
        assertThat(response.get("best")).isNotNull();
        // Gone once it returns.
        assertThat(mvc.perform(get("/api/v1/optimizations/searches/stop-test"))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);
    }
}
