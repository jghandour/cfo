package com.jagsits.financial.app.guide;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jagsits.financial.app.CfoApplication;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** The guide's endpoints: the sections as text, a section at a year's figures, and a year the data doesn't reach. */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class GuideControllerTest implements WithAssertions {

    private static final String ACCOUNTS = "/api/v1/guide/sections/planning/accounts";

    @Autowired
    MockMvc mvc;

    private String body(String url) throws Exception {
        return mvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void theSectionsAsTextAreALineEach() throws Exception {
        var lines = body("/api/v1/guide?format=text").lines().toList();

        assertThat(lines)
                .hasSizeGreaterThan(50)
                .allSatisfy(line -> assertThat(line.split("\t", -1)).hasSize(3));
        assertThat(lines)
                .contains(
                        "personal/personal-tax\tPersonal tax\tpersonal-tax,personal-tax-marginal-rates,personal-tax-years")
                .contains("general/command-line\tCommand line\t");
    }

    @Test
    void pageAudienceOmitsApiOnlySectionsAndHtmlOmitsFields() throws Exception {
        var allJson = body("/api/v1/guide?audience=all");
        assertThat(allJson).contains("\"command-line\"");

        var pageText = body("/api/v1/guide?format=text&audience=page");
        assertThat(pageText).doesNotContain("general/command-line");

        var pageJson = body("/api/v1/guide?audience=page");
        assertThat(pageJson).doesNotContain("\"command-line\"");

        var html = body("/api/v1/guide/sections/personal/tfsa?format=html");
        assertThat(html)
                .doesNotContain("<h2>Fields</h2>")
                .doesNotContain("TfsaCalculator.TfsaRequest")
                .contains("<details class=\"guide-scope\">");

        var markdown = body("/api/v1/guide/sections/personal/tfsa?format=markdown");
        assertThat(markdown).contains("## Fields").contains("TfsaCalculator.TfsaRequest");
    }

    @Test
    void invalidAudienceReturnsProblemDetail400() throws Exception {
        var body = mvc.perform(get("/api/v1/guide?format=xml&audience=mobile"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body)
                .contains("\"field\":\"format\"")
                .contains("must be json or text")
                .contains("\"field\":\"audience\"")
                .contains("must be all or page");
    }

    @Test
    void aYearShowsThatYearsFigures() throws Exception {
        var latest = body(ACCOUNTS);
        var year2025 = body(ACCOUNTS + "?year=2025");
        var year2027 = body(ACCOUNTS + "?year=2027");
        var year2040 = body(ACCOUNTS + "?year=2040");

        assertThat(year2025).isNotEqualTo(latest);
        assertThat(year2027).isEqualTo(latest).isEqualTo(year2040);
    }

    @Test
    void aYearBeforeTheFirstIsA400WithItsError() throws Exception {
        var body = mvc.perform(get(ACCOUNTS + "?year=1999"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(body).contains("\"field\":\"year\"").contains("or later");
    }

    @Test
    void anUnknownSectionIsA404() throws Exception {
        mvc.perform(get("/api/v1/guide/sections/planning/nothing")).andExpect(status().isNotFound());
    }

    @Test
    void invalidFormatReturnsProblemDetail400() throws Exception {
        var sections = mvc.perform(get("/api/v1/guide?format=xml"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(sections).contains("\"field\":\"format\"").contains("must be json or text");

        var section = mvc.perform(get(ACCOUNTS + "?format=xml"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(section).contains("\"field\":\"format\"").contains("must be markdown or html");
    }

    @Test
    void missingRequiredRequestParamReturnsProblemDetail400() throws Exception {
        var body = mvc.perform(get("/api/v1/personal/tax/marginal-rates"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body).contains("\"field\":\"year\"").contains("must not be null");
    }
}
