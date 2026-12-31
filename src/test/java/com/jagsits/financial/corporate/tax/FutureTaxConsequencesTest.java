package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.app.CfoApplication;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Schedule 53 Part 2: the GRIP adjustment for specified future tax consequences to the first, second and third previous
 * tax years (lines 500, 520, 540; s. 89(1) "general rate income pool" B), each previous year counted by its own years.
 */
class FutureTaxConsequencesTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");

    private static CorporateTaxCalculator calculator;
    private static CorporateTaxNormalizer normalizer;

    @BeforeAll
    static void context() {
        var ctx = new SpringApplicationBuilder(CfoApplication.class)
                .web(WebApplicationType.NONE)
                .logStartupInfo(false)
                .run();
        calculator = ctx.getBean(CorporateTaxCalculator.class);
        normalizer = ctx.getBean(CorporateTaxNormalizer.class);
    }

    /**
     * 2036's loss of $100,000 carries $50,000 back to its third previous tax year, which ran December 30, 2032 to
     * December 31, 2033 (a year of 367 days, starting before a full year back). As filed, its full rate taxable income
     * is $600,000 less line 400's least, the $500,000 business limit: $100,000; with the loss, $550,000 less $500,000:
     * $50,000. Line 540 is H, 0.72, × $50,000 = $36,000, and lines 500 and 520 nil. The year is the third by its end,
     * December 31, 2033: counted by its start, it was the fourth and the line out of the three's range.
     */
    @Test
    void aPreviousYearIsCountedByItsEnd() {
        var request = normalizer.normalize(Json.mapper().readValue("""
                {
                  "year": 2036,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "activeBusinessIncome": -100000,
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 50000,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2033,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "taxYearStart": "2032-12-30",
                          "taxYearEnd": "2033-12-31",
                          "activeBusinessIncome": 600000
                        }
                      ]
                    }
                  ]
                }
                """, CorporateTaxRequest.class));

        var lines =
                getRequired(calculator.calculate(request).corporations(), OPCO).schedule53();

        assertThat(lines.firstPreviousYear()).isEqualTo(Money.ZERO);
        assertThat(lines.secondPreviousYear()).isEqualTo(Money.ZERO);
        assertThat(lines.thirdPreviousYear()).isEqualTo(Money.of(36_000));
        assertThat(lines.futureTaxConsequences()).isEqualTo(Money.of(36_000));
    }
}
