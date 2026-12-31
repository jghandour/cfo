package com.jagsits.financial.planning.shareholder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.funding.DividendReceived;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class SharesAtLastDeathTest implements WithAssertions {

    /**
     * Alex holds HoldCo and dies on June 15; Sam, who holds nothing, died on March 1, HoldCo receiving the proceeds of
     * its policy on Sam then: paid out before Alex's death, the policy keeps neither its basis nor its fair market value
     * (the calculator refuses both on it), while the policy on Alex keeps its basis.
     */
    @Test
    void aPolicyPaidOutBeforeTheDeathIsSentWithoutItsBasis() {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "finalReturns": {"people": [
                    {"id": "p1", "name": "Alex", "age": 80, "dateOfDeath": "2026-06-15"},
                    {"id": "p2", "name": "Sam", "age": 78, "dateOfDeath": "2026-03-01"}
                  ]},
                  "corporations": [{
                    "id": "holdco", "name": "HoldCo", "taxYearEnd": "2026-12-31",
                    "windUp": {"cash": 250000, "paidUpCapital": 50000},
                    "lifeInsurance": [{"id": "on-sam", "date": "2026-03-01", "proceeds": 50000, "adjustedCostBasis": 10000}]
                  }],
                  "lifeInsurancePolicies": [
                    {"corporationId": "holdco", "insuredId": "p1", "cashSurrenderValue": 12000, "adjustedCostBasis": 20000},
                    {"corporationId": "holdco", "insuredId": "p2", "cashSurrenderValue": 4000, "adjustedCostBasis": 10000,
                     "fairMarketValue": 6000, "lifeInsuranceId": "on-sam"}
                  ],
                  "holdings": [{"holderId": "p1", "corporationId": "holdco", "sharesAdjustedCostBase": 1000}]
                }
                """, SharesAtDeathRequest.class);

        var sent = SharesAtLastDeath.withFairMarketValues(request).getLifeInsurancePolicies();

        assertThat(sent)
                .extracting(
                        p -> p.findAdjustedCostBasis().orElse(null),
                        p -> p.findFairMarketValue().orElse(null))
                .containsExactly(tuple(Money.of(20_000), null), tuple(null, null));
    }

    /**
     * Alex dies on December 31, 2026 holding frozen shares of HoldCo (4 of its 100 shares since 2010, s. 112(3.01) (a)
     * and (b) both met, so their capital dividends are left out). On June 1 HoldCo paid Alex $10,000 on the frozen
     * shares, $6,000 a capital dividend and $4,000 non-eligible, $5,000 of it the s. 84(3) dividend on the shares it
     * redeemed that day. That dividend was received on the shares redeemed, so it comes off the day's first, each kind
     * by its part (s. 84(3), s. 112(3)(b)'s "on the share"): $3,000 capital and $2,000 non-eligible, leaving $3,000 and
     * $2,000 on the shares Alex holds at the death; then (3.01) leaves the $3,000 capital out: $2,000 non-eligible counts
     * against Alex's loss at the death (s. 112(3)(a)). The other way round, the capital left out first, the $5,000 would
     * come off the $4,000 non-eligible alone, leaving nothing.
     */
    @Test
    void aRedemptionsDividendComesOffTheDaysBeforeWhatSection11203_01LeavesOut() {
        var alex = PersonId.of("alex");
        var june1 = LocalDate.parse("2026-06-01");
        var death = LocalDate.parse("2026-12-31");
        var freeze = ClosingFreezeClasses.builder()
                .shareClasses(List.of())
                .otherShareholders(List.of())
                .frozenClass(Associations.FROZEN)
                .growthClass(ShareClassId.of("growth"))
                .frozenOn(LocalDate.parse("2026-01-01"))
                .redeems(true)
                .costs(Map.of())
                .exchanged(Map.of())
                .redemptionDividends(Map.of(alex, Map.of(june1, Money.of(5000))))
                .build();
        var excluded = mock(PersonsExcludedDividends.class, CALLS_REAL_METHODS);
        doReturn(true).when(excluded).leftOut(any(), any(), any());
        var received = DividendReceived.builder()
                .personId(alex)
                .payerId(CorporationId.of("holdco"))
                .date(june1)
                .shareClassId(Associations.FROZEN)
                .dividends(Dividends.NONE.toBuilder()
                        .capital(Money.of(6000))
                        .nonEligible(Money.of(4000))
                        .build())
                .build();

        assertThat(SharesAtLastDeath.counted(List.of(received), freeze, excluded, death))
                .singleElement()
                .satisfies(r -> assertThat(r.dividends())
                        .isEqualTo(Dividends.NONE.toBuilder()
                                .nonEligible(Money.of(2000))
                                .build()));
    }
}
