package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.mock;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.planning.common.CarryBackLedger;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.investment.TradeRecord;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The reworks' stores are keyed by the calendar year a taxation year ends in (s. 249(1.1)), so for a corporation whose
 * years end June 30 the three taxation years before a loss year (s. 111(1)(a), (b)) are the ones ending in the three
 * calendar years before the one it ends in.
 */
class CorporateReworksByYearEndTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    private static final String CORPORATION = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "accounts": [
                {"id": "cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true, "balance": 0,
                 "minimumBalance": 0, "annualReturnRate": 0}
              ]
            }
            """;

    /**
     * What is worked out for a June 30 corporation: each calendar year's taxation year ending in it runs July 1 to June
     * 30, and the year before its loss year ending June 30, 2027 ended in 2026, the one whose 30 days after its end the
     * loss year's run holds (s. 54 "superficial loss"). The rest is a test of the keying: its years ending June 30, 2023
     * to 2026 filed, each under the calendar year it ends in, the three before the loss year are those filed under 2026,
     * 2025 and 2024, latest first (Schedule 4's first, second and third previous years; 2023's a fourth, out of reach),
     * and what the calculator carries to them lands under the calendar years before the loss year's.
     */
    @Test
    void aJune30YearsLossGoesBackToTheYearsEndingInTheThreeCalendarYearsBefore() {
        var corporation = CorporateYearRuns.endingJune30(CORPORATION);
        var state = CorporateYearRuns.state(corporation, LocalDate.parse("2022-07-01"));
        var reworks = new CorporateReworks(
                mock(CorporateTaxCalculator.class),
                List.of(corporation),
                new RequestCache<CorporateTaxRequest, CorporateTaxResponse>(
                        _ -> {
                            throw new IllegalStateException("No return is asked again");
                        },
                        1),
                Map.of(HOLDCO, state),
                mock(TradeRecord.class));
        for (var year : List.of(Year.of(2023), Year.of(2024), Year.of(2025), Year.of(2026))) {
            var taxYear = corporation.taxYearEndingIn(year);
            assertThat(taxYear.start()).isEqualTo(year.minusYears(1).atMonthDay(MonthDay.parse("--07-01")));
            assertThat(taxYear.end()).isEqualTo(year.atMonthDay(MonthDay.parse("--06-30")));
            reworks.file(year, request(taxYear));
        }
        assertThat(state.taxYearEndingIn(Year.of(2027)).start()).isEqualTo(LocalDate.parse("2026-07-01"));

        var lossYear = Year.of(2027);
        assertThat(corporation.taxYearEndingIn(lossYear))
                .isEqualTo(TaxYear.endingIn(lossYear, MonthDay.parse("--06-30")));
        assertThat(reworks.precedingYears(lossYear))
                .map(r -> r.getCorporations().getFirst())
                .extracting(CorporateTaxYear::findTaxYearEnd)
                .containsExactly(
                        Optional.of(LocalDate.parse("2026-06-30")),
                        Optional.of(LocalDate.parse("2025-06-30")),
                        Optional.of(LocalDate.parse("2024-06-30")));
        assertThat(reworks.precedingYears(lossYear))
                .map(r -> r.getCorporations().getFirst())
                .extracting(CorporateTaxYear::findTaxYearStart)
                .containsExactly(
                        Optional.of(LocalDate.parse("2025-07-01")),
                        Optional.of(LocalDate.parse("2024-07-01")),
                        Optional.of(LocalDate.parse("2023-07-01")));
        assertThat(CarryBackLedger.byCalendarTaxYear(lossYear, List.of(Money.of(100), Money.of(200), Money.of(300))))
                .containsExactly(
                        Map.entry(TaxYear.calendar(Year.of(2024)), Money.of(300)),
                        Map.entry(TaxYear.calendar(Year.of(2025)), Money.of(200)),
                        Map.entry(TaxYear.calendar(Year.of(2026)), Money.of(100)));
        assertThat(reworks.endedBefore(HOLDCO, lossYear)).isEqualTo(Year.of(2026));
    }

    /**
     * HoldCo's year ending June 30, 2027 and OpCo's ending December 31, 2027 close in two cohorts, both in calendar
     * 2027's request (s. 249(1.1)): the first filed is the request itself, the second merged in beside it, in the plan's
     * order (OpCo first), and OpCo's row filed again replaces its own and keeps HoldCo's.
     */
    @Test
    void twoCohortsFiledInOneCalendarYearAreMergedByMember() {
        var holdco = CorporateYearRuns.endingJune30(CORPORATION);
        var opco = Json.mapper()
                .readValue(CORPORATION.replace("holdco", "opco").replace("HoldCo", "OpCo"), Corporation.class);
        var reworks = new CorporateReworks(
                mock(CorporateTaxCalculator.class),
                List.of(opco, holdco),
                new RequestCache<CorporateTaxRequest, CorporateTaxResponse>(
                        _ -> {
                            throw new IllegalStateException("No return is asked again");
                        },
                        1),
                Map.of(),
                mock(TradeRecord.class));
        var y = Year.of(2027);
        var june30 = request(holdco.taxYearEndingIn(y));
        reworks.file(y, june30);
        assertThat(reworks.filed(y)).isSameAs(june30);

        var december31 = request("opco", "OpCo", opco.taxYearEndingIn(y));
        reworks.file(y, december31);
        assertThat(reworks.filed(y).getCorporations())
                .extracting(CorporateTaxYear::getId, CorporateTaxYear::findTaxYearEnd)
                .containsExactly(
                        tuple(OPCO, Optional.of(LocalDate.parse("2027-12-31"))),
                        tuple(HOLDCO, Optional.of(LocalDate.parse("2027-06-30"))));
        assertThat(reworks.filed(y).getYear()).isEqualTo(y);

        var refiled = december31.withCorporations(
                List.of(december31.getCorporations().getFirst().withName("OpCo, as reworked")));
        reworks.file(y, refiled);
        assertThat(reworks.filed(y).getCorporations())
                .extracting(CorporateTaxYear::getName)
                .containsExactly("OpCo, as reworked", "HoldCo");
        assertThat(reworks.filed(y).getCorporations().get(1))
                .isSameAs(june30.getCorporations().getFirst());
    }

    /** Its group's request for the year, HoldCo alone, its lines 060 and 061 its taxation year's. */
    private static CorporateTaxRequest request(TaxYear taxYear) {
        return request("holdco", "HoldCo", taxYear);
    }

    /** Its group's request for the year, the corporation alone, its lines 060 and 061 its taxation year's. */
    private static CorporateTaxRequest request(String id, String name, TaxYear taxYear) {
        return Json.mapper()
                .readValue(
                        """
                        {"year": %s, "corporations": [{"id": "%s", "name": "%s",
                         "taxYearStart": "%s", "taxYearEnd": "%s"}]}
                        """.formatted(Year.from(taxYear.end()), id, name, taxYear.start(), taxYear.end()),
                        CorporateTaxRequest.class);
    }
}
