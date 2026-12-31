package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An operation's amounts' sources by path, its request's and its response's, structured as the spec's
 * {@code x-sources} are: what a page labels its inputs and results with.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class SourcesControllerTest implements WithAssertions {

    @Autowired
    MockMvc mvc;

    private String sources(String operationId, int status) throws Exception {
        var response =
                mvc.perform(get("/api/v1/sources/" + operationId)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(status);
        return response.getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void anOperationsRequestAndResponseAmountsByPath() throws Exception {
        var sources = sources("personal-tax", 200);

        assertThatJson(sources).inPath("$.request['people[].medicalExpenses']").isEqualTo("""
                        [{"_type": "FORM_LINE", "form": "T1", "line": "33099",
                          "name": "Medical expenses for self, spouse or common-law partner, and children under 18"},
                         {"_type": "STATUTE", "act": "INCOME_TAX_ACT", "section": "118.2(1)",
                          "name": "Medical expense credit"}]""");
        assertThatJson(sources).node("response.afterTaxIncome").isEqualTo("[{\"_type\": \"PLANNER\"}]");
        assertThatJson(sources)
                .node("response")
                .isObject()
                .containsKey("carriedForward.donations")
                .hasSizeGreaterThan(100);
    }

    @Test
    void anOperationWithNoBodyHasNoRequestSources() throws Exception {
        // Left out, as the API leaves out what's empty.
        assertThatJson(sources("personal-tax-years", 200)).node("request").isAbsent();
    }

    @Test
    void anUnknownOperationIsNotFound() throws Exception {
        sources("no-such-operation", 404);
    }
}
