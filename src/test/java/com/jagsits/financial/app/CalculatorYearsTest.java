package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.apache.commons.lang3.StringUtils.split;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.reference.Calculator;
import java.time.Clock;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Each calculator's years: those its tables are all published for (2026 for all; 2025 and 2027 too for the personal
 * tax, payroll and estate income tax calculators and those that read only them, whose CPP, EI and personal tax tables
 * are stored for both, and for the sales tax credits, whose July 2025 and July 2027 benefit years are stored; 2025 for
 * the child benefits, whose July 2025 benefit year is; and 2025 and 2027 for those whose tables are all undated, as
 * GAINS publishes 2025 and EI 2027), then this year and the ten after it, estimated, but for one that's published. Passive income reads the next year's business limit too, which isn't published, so it offers no
 * year of its own. Each year lists the provinces it has rules for (Ontario, where it reads a province's tables), each
 * estimated only in an estimated year, and the default province is there where any is.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class CalculatorYearsTest implements WithAssertions {

    @Autowired
    MockMvc mvc;

    @Autowired
    Clock clock;

    @ParameterizedTest
    @CsvSource({
        "/api/v1/personal/tax/years, 2025 2026 2027, ON",
        "/api/v1/corporate/association/years, 2025 2026 2027, ",
        "/api/v1/corporate/tax/years, 2026 2027, ON",
        "/api/v1/corporate/tax/passive-income/years, 2026, ON",
        "/api/v1/hst/years, 2025 2026 2027, ON",
        "/api/v1/payroll/years, 2025 2026 2027, ON",
        "/api/v1/personal/registered/withdrawal-limits/years, 2026 2027, ON",
        "/api/v1/personal/registered/rrsp/years, 2025 2026 2027, ON",
        "/api/v1/personal/benefit/oas/gis/years, 2026 2027, ON",
        "/api/v1/personal/benefit/oas/estimate/years, 2026 2027, ",
        "/api/v1/personal/benefit/cpp/estimate/years, 2025 2026 2027, ",
        "/api/v1/personal/benefit/child/years, 2025 2026 2027, ON",
        "/api/v1/personal/benefit/sales-tax-credits/years, 2025 2026 2027, ON",
        "/api/v1/estate/probate/years, 2025 2026 2027, ON",
        "/api/v1/estate/income-tax/years, 2025 2026 2027, ON",
        "/api/v1/estate/shares-at-death/years, 2026 2027, ON",
        "/api/v1/estate/property-at-death/years, 2025 2026 2027, ",
        "/api/v1/personal/corporate-attribution/years, 2025 2026 2027, "
    })
    void years(String endpoint, @Nullable String published, @Nullable String provinces) throws Exception {
        String body = mvc.perform(get(endpoint)).andReturn().getResponse().getContentAsString();
        Year current = Year.now(clock);
        var expected = new ArrayList<String>();
        var years = published == null
                ? List.<Year>of()
                : Arrays.stream(split(published)).map(Year::parse).toList();
        years.forEach(year -> expected.add(year + " published"));
        for (int ahead = 0; ahead <= Calculator.YEARS_AHEAD; ahead++) {
            Year year = current.plusYears(ahead);
            if (!years.contains(year)) {
                expected.add(year + " estimated");
            }
        }
        var offered = provinces == null ? List.<String>of() : List.of(split(provinces));
        var answered = Json.mapper().readTree(body);
        var found = new ArrayList<String>();
        for (var year : answered.get("years")) {
            boolean estimated = year.path("estimated").asBoolean(false);
            found.add(year.get("year").asString() + (estimated ? " estimated" : " published"));
            var codes = new ArrayList<String>();
            for (var province : year.path("provinces")) {
                codes.add(province.get("province").asString());
                // A year's own tables are a province's own too.
                assertThat(estimated || !province.path("estimated").asBoolean(false))
                        .as(year.toString())
                        .isTrue();
            }
            assertThat(codes).as(year.toString()).isEqualTo(offered);
        }
        assertThat(found).isEqualTo(expected);
        assertThat(answered.path("defaultProvince").asString(null)).isEqualTo(offered.isEmpty() ? null : "ON");
    }

    @Test
    void planProvinces() throws Exception {
        String body = mvc.perform(get("/api/v1/projections/provinces"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThatJson(body).isEqualTo("{\"people\":[\"ON\"],\"corporations\":[\"ON\"],\"defaultProvince\":\"ON\"}");
    }

    @Test
    void lockedInJurisdictions() throws Exception {
        String body = mvc.perform(get("/api/v1/personal/registered/withdrawal-limits/jurisdictions"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThatJson(body)
                .isEqualTo("{\"jurisdictions\":[\"ON\",\"FED\"],\"defaultJurisdiction\":\"ON\","
                        + "\"funds\":{\"ON\":[\"LIFE_INCOME_FUND\"],"
                        + "\"FED\":[\"LIFE_INCOME_FUND\",\"RESTRICTED_LIFE_INCOME_FUND\"]}}");
    }

    @Test
    void names() throws Exception {
        String body =
                mvc.perform(get("/api/v1/names")).andReturn().getResponse().getContentAsString();
        assertThatJson(body)
                .whenIgnoringPaths("forms", "acts")
                .isEqualTo(
                        "{\"provinces\":{\"ON\":\"Ontario\"},\"jurisdictions\":{\"FEDERAL\":\"Federal\",\"ON\":\"Ontario\"},"
                                + "\"lockedInJurisdictions\":{\"ON\":\"Ontario (FSRA)\",\"FED\":\"Federal (OSFI)\"},\"salesTaxes\":{\"ON\":\"HST\"}}");
        // Every form's and act's name, as the form names itself and the act is cited short.
        assertThatJson(body)
                .node("forms")
                .isObject()
                .hasSize(Form.values().length)
                .containsEntry("T1_SCHEDULE_3", "T1 Schedule 3")
                .containsEntry("T4A_P", "T4A(P)");
        assertThatJson(body)
                .node("acts")
                .isObject()
                .hasSize(Act.values().length)
                .containsEntry("INCOME_TAX_ACT", "ITA");
    }

    @Test
    void topUps() throws Exception {
        String body = mvc.perform(get("/api/v1/projections/top-ups"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThatJson(body)
                .isEqualTo(
                        "{\"accountTypes\":[\"FHSA\",\"RRSP\",\"RRIF\",\"GROUP_RRSP\",\"SPOUSAL_RRSP\",\"SPOUSAL_RRIF\",\"LIRA\",\"LIF\"],"
                                + "\"pools\":[\"GENERAL_RATE_INCOME_POOL\",\"ERDTOH\",\"NERDTOH\",\"NON_ELIGIBLE\"]}");
    }
}
