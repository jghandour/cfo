package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.JsonErrors;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRatesRequest;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;

/**
 * {@link PersonalTaxCalculator#marginalRates} (not reachable through the POST scenarios). 2026 combined rates checked
 * by hand: 14% + 5.05% = 19.05%; 14% + 9.15% = 23.15%; 20.5% + 9.15% = 29.65%; 33% + 13.16% × 1.56 (surtax) = 53.5296%.
 * On a dividend, its gross-up taxed and its credit taken on the gross-up (ITA s. 121's 6/11 and 9/13; Taxation Act,
 * 2007 s. 19.1's 36.3158% and 22.895%; the provincial surtax is on tax before the credit): eligible 1.38 × 29.65% −
 * 0.38 × 6/11 − 0.38 × 36.3158% = 40.917% − 20.727273% − 13.800004% = 6.3897% and at the top 1.38 × (33% + 13.16% ×
 * 1.56) − 0.38 × 6/11 − 0.38 × 36.3158% = 39.343571%; non-eligible 1.15 × 29.65% − 0.15 × 9/13 − 0.15 × 22.895% =
 * 20.2786% and at the top 1.15 × (33% + 13.16% × 1.56) − 0.15 × 9/13 − 0.15 × 22.895% = 47.7402% (TaxTips' 2026
 * Ontario rates, from the worksheet's rounded rates of the taxable amount: 6.39%, 20.28%, 39.34%, 47.74%, the same to
 * the hundredth). A rate is the tax on the next $100 as the return writes it, each line at the cent, so to the
 * hundredth of a percent: $53.53 at the top (53.5296%), $6.39 and $39.34 on eligible dividends; $20.28 and $47.76 on
 * other dividends, where the gross-up's tax, the credits and the surtax are each a line at the cent (20.2786% and
 * 47.7402% exactly).
 */
class MarginalRatesTest implements WithAssertions {

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    @Test
    void bandsForAFiftyYearOld() {
        var body = marginalRatesJson(Year.of(2026), null, 50);
        assertThatJson(body).inPath("$.oasRecoveryThreshold").isEqualTo(95323);
        assertThatJson(body).inPath("$.bands[?(@.to == 53891)].rate").isArray().containsExactly(0.1905);
        assertThatJson(body).inPath("$.bands[?(@.to == 58523)].rate").isArray().containsExactly(0.2315);
        assertThatJson(body)
                .inPath("$.bands[?(@.from == 58523)].rate")
                .isArray()
                .containsExactly(0.2965);
        assertThatJson(body)
                .inPath("$.bands[?(@.from == 258482)].rate")
                .isArray()
                .containsExactly(0.5353);
        assertThatJson(body)
                .inPath("$.bands[?(@.from == 58523)].eligibleDividendRate")
                .isArray()
                .containsExactly(0.0639);
        assertThatJson(body)
                .inPath("$.bands[?(@.from == 58523)].nonEligibleDividendRate")
                .isArray()
                .containsExactly(0.2028);
        assertThatJson(body)
                .inPath("$.bands[?(@.from == 258482)].eligibleDividendRate")
                .isArray()
                .containsExactly(0.3934);
        assertThatJson(body)
                .inPath("$.bands[?(@.from == 258482)].nonEligibleDividendRate")
                .isArray()
                .containsExactly(0.4776);
    }

    @Test
    void fillTargets() {
        var body = marginalRatesJson(Year.of(2026), null, 50);
        assertThatJson(body)
                .inPath("$.fillTargets[?(@.income == 53891)]")
                .isArray()
                .containsExactly(Map.of("income", 53891, "type", "BAND_TOP", "rate", 0.1905, "aboveRate", 0.2315));
        assertThatJson(body)
                .inPath("$.fillTargets[?(@.income == 58523)].aboveRate")
                .isArray()
                .containsExactly(0.2965);
        assertThatJson(body)
                .inPath("$.fillTargets[?(@.type == 'OAS_RECOVERY_THRESHOLD')].income")
                .isArray()
                .containsExactly(95323);
        assertThatJson(body)
                .inPath("$.fillTargets[?(@.income == 258482)].aboveRate")
                .isArray()
                .containsExactly(0.5353);
        var incomes = Json.mapper()
                .readTree(body)
                .get("fillTargets")
                .valueStream()
                .map(t -> t.get("income").decimalValue())
                .toList();
        assertThat(incomes).isSortedAccordingTo(BigDecimal::compareTo);
    }

    /**
     * The bands' cache's stale-key guard: kept by year, province and age, so each year and age asked for after the
     * others filled the cache has its own bands (65 has the age amount, a later year indexed brackets). One province
     * so far.
     */
    @Test
    void eachYearAndAgeHasItsOwnBands() {
        var asked = List.of(List.of(2026, 50), List.of(2026, 70), List.of(2030, 50));
        var first = new ArrayList<String>();
        for (var yearAndAge : asked) {
            first.add(bands(yearAndAge));
        }
        assertThat(first).doesNotHaveDuplicates();
        for (int i = asked.size() - 1; i >= 0; i--) {
            assertThat(bands(asked.get(i))).isEqualTo(first.get(i));
        }
    }

    private String bands(List<Integer> yearAndAge) {
        return marginalRatesJson(Year.of(yearAndAge.get(0)), null, yearAndAge.get(1));
    }

    private String marginalRatesJson(Year year, @Nullable Province province, @Nullable Integer age) {
        var normalized = normalizer.normalize(MarginalRatesRequest.builder()
                .year(year)
                .province(province)
                .age(age)
                .build());
        return Json.mapper()
                .writeValueAsString(calculator.marginalRates(
                        normalized.year(), requireNonNull(normalized.province()), requireNonNull(normalized.age())));
    }

    @Test
    void rejectsAnOutOfRangeYear() {
        assertThatThrownBy(() -> marginalRatesJson(Year.of(1990), null, null))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void rejectsAProvinceWithoutRules() {
        assertThatThrownBy(() ->
                        Json.mapper().readValue("{\"year\":2026,\"province\":\"BC\"}", MarginalRatesRequest.class))
                .isInstanceOfSatisfying(
                        JacksonException.class,
                        e -> assertThat(JsonErrors.of(e))
                                .containsExactly(ValidationError.of(
                                        "province", "must be one of ON: no other province's rules are modelled")));
    }

    @Test
    void rejectsAYearThatIsNotOne() {
        assertThatThrownBy(() -> Json.mapper().readValue("{\"year\":\"next\"}", MarginalRatesRequest.class))
                .isInstanceOfSatisfying(
                        JacksonException.class,
                        e -> assertThat(JsonErrors.of(e))
                                .containsExactly(ValidationError.of("year", "is not a valid value")));
    }
}
