package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.planning.business.Hst;
import java.time.LocalDate;
import java.time.Year;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A June 30 corporation's HST year is its fiscal year, its taxation year (ETA s. 123(1) "fiscal year" (c)), an annual
 * filer's reporting period (s. 245(2)(a)); a method change's {@code fromYear} names the fiscal year ending in that
 * calendar year (ITA s. 249(1.1), as the rows are), the election taking effect on its first day (Streamlined
 * Accounting (GST/HST) Regulations s. 16(1): "to take effect on the first day of the reporting period").
 */
class HstRequestsTest implements WithAssertions {

    private static final String HOLDCO = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "province": "ON",
              "accounts": [
                {"id": "cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true, "balance": 10000,
                 "minimumBalance": 0, "annualReturnRate": 0}
              ],
              "businessIncome": {
                "amount": {"_type": "FIXED", "value": 100000, "growth": {"_type": "NONE"}},
                "hst": {"method": "REGULAR", "changes": [{"fromYear": 2027, "method": "QUICK"}], "revenue": 150000}
              }
            }
            """;

    /**
     * The fiscal year ending in 2027 runs July 1, 2026 to June 30, 2027, the year before it July 1, 2025 to June 30,
     * 2026. The change from 2027 is the quick method for the fiscal year ending in 2027, not for the one ending in 2026
     * (which holds January to June 2026). So the request for the fiscal year ending in 2027 has no election in effect
     * before it (the projection makes it that year, HstMethod.Quick), and the next year's has it in effect from July 1,
     * 2026, the first day of the fiscal year ending in 2027. Each is the fiscal year's: $150,000 of sales over its
     * twelve months (prices flat, the business earning all of it).
     */
    @Test
    void aJune30CorporationsHstYearIsItsFiscalYear() {
        var corporation = CorporateYearRuns.endingJune30(HOLDCO);
        var market = CorporateYearRuns.market();
        var fiscal2027 = corporation.taxYearEndingIn(Year.of(2027));
        assertThat(HstRequests.yearBefore(corporation, fiscal2027))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2025-07-01"))
                        .end(LocalDate.parse("2026-06-30"))
                        .build());
        var hst = Objects.requireNonNull(
                Objects.requireNonNull(corporation.getBusinessIncome()).getHst());
        assertThat(hst.methodIn(Year.from(fiscal2027.end()))).isEqualTo(Hst.Method.QUICK);
        assertThat(hst.methodIn(Year.of(2026))).isEqualTo(Hst.Method.REGULAR);

        HstRequest ending2027 =
                HstRequests.of(corporation, Year.of(2027), market).orElseThrow();
        assertThat(ending2027.findQuickElectionDay()).isEmpty();
        assertThat(ending2027.getSales()).isEqualTo(Money.of(150_000));
        assertThat(ending2027.getMonths()).hasSize(12);

        HstRequest ending2028 =
                HstRequests.of(corporation, Year.of(2028), market).orElseThrow();
        assertThat(ending2028.findQuickElectionDay()).contains(LocalDate.parse("2026-07-01"));
    }
}
