package com.jagsits.financial.estate;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 75(2), worked by hand: the gain from property a person contributed is deemed theirs, one amount for the person
 * however many of its parts came from them, written at the cent once.
 */
class Section75AttributionTest implements WithAssertions {

    @Test
    void aContributorsPartsAreOneAmount() {
        // The 21st anniversary (s. 104(4)(b)), 2026-06-15: proceeds $100.05 less $100.00 of cost, a $0.05 gain. Pat
        // contributed 9% and 5% of it: $0.05 × 14% = $0.007, $0.01 Pat's and $0.04 the trust's (each part at the cent,
        // $0.0045 and $0.0025, would be nil and leave the trust all $0.05; found by EstateIncomeTaxModelComparisonTest,
        // seed 4247870803872512858).
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "trustType": "INTER_VIVOS_TRUST",
                  "trustCreated": "2005-06-15",
                  "holdings": [
                    {
                      "name": "opco",
                      "costAmount": 100,
                      "fairMarketValue": 100.05,
                      "contributions": [
                        {"name": "pat", "share": 0.09},
                        {"name": "pat", "share": 0.05}
                      ]
                    }
                  ]
                }
                """, EstateIncomeTaxRequest.class);

        var deemed = EstateIncomeTaxTestUtils.calculate(request)
                .findDeemedDisposition()
                .orElseThrow();

        assertThat(deemed.properties())
                .singleElement()
                .satisfies(p -> assertThat(p.gain()).isEqualTo(Money.of("0.05")));
        assertThat(deemed.attributedGains()).singleElement().satisfies(g -> {
            assertThat(g.name()).isEqualTo("pat");
            assertThat(g.amount()).isEqualTo(Money.of("0.01"));
        });
    }
}
