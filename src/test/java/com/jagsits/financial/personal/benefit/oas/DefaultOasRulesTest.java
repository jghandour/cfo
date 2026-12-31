package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.StatusOnJuly1977;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Every rule {@link DefaultOasRules} answers for the OAS, GIS and plan validators (zero Spring). */
class DefaultOasRulesTest implements WithAssertions {

    private static final OasRules RULES = OasTestUtils.RULES;
    private static final Year YEAR = RULES.referenceYear();
    private static final LocalDate BORN_1961 = LocalDate.parse("1961-06-15");

    @Test
    void agesResidencyThresholdsAndTables() {
        assertThat(RULES.earliestAge(YEAR)).isEqualTo(65);
        assertThat(RULES.latestAge(YEAR)).isEqualTo(70);
        assertThat(RULES.firstPaymentAt(BORN_1961, 65)).isEqualTo(YearMonth.parse("2026-07"));
        assertThat(RULES.fullResidencyYears(YEAR)).isEqualTo(40);
        assertThat(RULES.qualifies(YEAR, 10)).isTrue();
        assertThat(RULES.qualifies(YEAR, 9)).isFalse();
        assertThat(RULES.qualifiesAbroad(YEAR, 20)).isTrue();
        assertThat(RULES.qualifiesAbroad(YEAR, 19)).isFalse();
        assertThat(RULES.tablesUsed(YEAR).read()).isNotEmpty();
        assertThat(RULES.agreements())
                .singleElement()
                .satisfies(a -> assertThat(a.country()).isEqualTo("US"));
        var inflation = InflationIndex.of(YEAR, Rate.of("0.02"));
        assertThat(RULES.fullPensionFrom75(YearMonth.parse("2026-10"), inflation)
                        .isPositive())
                .isTrue();
        var gis = RULES.gisThresholds(YEAR, inflation);
        assertThat(gis.single().isPositive()).isTrue();
        assertThat(gis.spouseReceivesOas().isPositive()).isTrue();
        assertThat(gis.spouseWithoutOas().isPositive()).isTrue();
    }

    /** The Allowance runs from the month after 60 to the month of 65 (OAS Act s. 19). */
    @Test
    void allowanceAgeWindow() {
        assertThat(RULES.allowanceFrom(BORN_1961)).isEqualTo(YearMonth.parse("2021-07"));
        assertThat(RULES.allowanceAge(BORN_1961, YearMonth.parse("2021-06"))).isFalse();
        assertThat(RULES.allowanceAge(BORN_1961, YearMonth.parse("2021-07"))).isTrue();
        assertThat(RULES.allowanceAge(BORN_1961, YearMonth.parse("2026-06"))).isTrue();
        assertThat(RULES.allowanceAge(BORN_1961, YearMonth.parse("2026-07"))).isFalse();
    }

    @Test
    void periodAbroadProblems() {
        var open = period("2020-01-01", null);
        var closed = period("2020-01-01", "2021-01-01");
        assertThat(RULES.periodAbroadFromProblem(BORN_1961, period("1961-06-15", null), null))
                .isEqualTo("must be after the birth date");
        assertThat(RULES.periodAbroadFromProblem(null, period("1961-06-15", null), null))
                .isNull();
        assertThat(RULES.periodAbroadFromProblem(BORN_1961, period("2020-06-01", null), closed))
                .isEqualTo("must not be before the previous period's end");
        assertThat(RULES.periodAbroadFromProblem(BORN_1961, period("2022-01-01", null), open))
                .isEqualTo("must not follow a period with no end");
        assertThat(RULES.periodAbroadFromProblem(BORN_1961, period("2021-01-01", null), closed))
                .isNull();
        assertThat(RULES.periodAbroadToProblem(BORN_1961, period("2020-01-01", "2020-01-01")))
                .isEqualTo("must be after from");
        assertThat(RULES.periodAbroadToProblem(BORN_1961, closed)).isNull();
        assertThat(RULES.periodAbroadToProblem(BORN_1961, open)).isNull();
    }

    @Test
    void residenceBefore1952Problems() {
        LocalDate born1925 = LocalDate.parse("1925-06-15");
        assertThat(RULES.residenceBefore1952Problem(born1925, 10, 0, 0)).isNull();
        assertThat(RULES.residenceBefore1952Problem(born1925, 1, 0, 13))
                .isEqualTo("must not be more than the residence given");
        // Exact boundary: 1 year + 6 months = 18 months == 18 months before 1952 (valid); 19 invalid
        assertThat(RULES.residenceBefore1952Problem(born1925, 1, 6, 18)).isNull();
        assertThat(RULES.residenceBefore1952Problem(born1925, 1, 6, 19))
                .isEqualTo("must not be more than the residence given");
        // Years omitted: the full pension's 40 years given
        assertThat(RULES.residenceBefore1952Problem(born1925, null, 0, 13)).isNull();
        assertThat(RULES.residenceBefore1952Problem(null, 10, 0, 12)).isNull();
        // 18 on 1943-06-15: 102 months to January 1952
        assertThat(RULES.residenceBefore1952Problem(born1925, 20, 0, 102)).isNull();
        assertThat(RULES.residenceBefore1952Problem(born1925, 20, 0, 103))
                .isEqualTo("must not be more than the months from the 18th birthday to 1952");
        assertThat(RULES.residenceBefore1952Problem(BORN_1961, 20, 0, 1))
                .isEqualTo("must not be more than the months from the 18th birthday to 1952");
    }

    @Test
    void july1977Problems() {
        assertThat(RULES.july1977Problem(null, StatusOnJuly1977.PENSIONER)).isNull();
        assertThat(RULES.july1977Problem(LocalDate.parse("1912-07-01"), StatusOnJuly1977.PENSIONER))
                .isNull();
        assertThat(RULES.july1977Problem(LocalDate.parse("1912-07-02"), StatusOnJuly1977.PENSIONER))
                .isEqualTo("needs one 65 by July 1, 1977");
        assertThat(RULES.july1977Problem(LocalDate.parse("1952-07-01"), StatusOnJuly1977.RESIDENT))
                .isNull();
        assertThat(RULES.july1977Problem(LocalDate.parse("1952-07-02"), StatusOnJuly1977.RESIDENT))
                .isEqualTo("needs one 25 by July 1, 1977");
    }

    @Test
    void residentInCanadaSinceProblems() {
        assertThat(RULES.residentInCanadaSinceProblem(null, List.of(), LocalDate.parse("2000-01-01")))
                .isNull();
        assertThat(RULES.residentInCanadaSinceProblem(BORN_1961, List.of(), BORN_1961))
                .isEqualTo("must be after the birth date");
        assertThat(RULES.residentInCanadaSinceProblem(BORN_1961, List.of(), LocalDate.parse("2026-06-16")))
                .isEqualTo("must be by the 65th birthday");
        var awayAt65 = List.of(PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse("2025-01-01"))
                .build());
        assertThat(RULES.residentInCanadaSinceProblem(BORN_1961, awayAt65, LocalDate.parse("2025-06-01")))
                .isEqualTo("must be before the period of non-residence they're in at 65");
        assertThat(RULES.residentInCanadaSinceProblem(BORN_1961, awayAt65, LocalDate.parse("2000-01-01")))
                .isNull();
    }

    private static PeriodAbroad period(String from, String to) {
        return PeriodAbroad.builder()
                .type(PeriodAbroad.Type.ABSENT)
                .from(LocalDate.parse(from))
                .to(to == null ? null : LocalDate.parse(to))
                .build();
    }
}
