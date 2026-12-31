package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.junit.jupiter.api.Test;

class SafeIncomeTest {

    private final CorporateTaxCalculator corporateTaxCalculator = PlanningTestUtils.corporateTaxCalculator();
    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void corporateTaxRecharacterizesDividendExcessOverSafeIncomeAsCapitalGain() {
        var opcoId = CorporationId.of("opco");
        var holdcoId = CorporationId.of("holdco");
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(opcoId)
                                .name("OpCo")
                                .province(Province.ON)
                                .activeBusinessIncome(Money.of(100000))
                                .dividendsPaid(Dividends.NONE.toBuilder()
                                        .nonEligible(Money.of(100000))
                                        .build())
                                .build(),
                        CorporateTaxYear.builder()
                                .id(holdcoId)
                                .name("HoldCo")
                                .province(Province.ON)
                                .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                        .fromCorporationId(opcoId)
                                        .payerShareholdings(Shareholdings.builder()
                                                .corporationId(opcoId)
                                                .shareClasses(List.of(ShareClass.builder()
                                                        .id(ShareClassId.of("common"))
                                                        .voting(true)
                                                        .common(true)
                                                        .issuedShares(BigDecimal.valueOf(100))
                                                        .build()))
                                                .shareholders(List.of(Shareholding.builder()
                                                        .holderId(holdcoId)
                                                        .shareClassId(ShareClassId.of("common"))
                                                        .shares(BigDecimal.valueOf(100))
                                                        .build()))
                                                .build())
                                        .dividends(Dividends.NONE.toBuilder()
                                                .nonEligible(Money.of(100000))
                                                .build())
                                        .safeIncome(Money.of(40000))
                                        .build()))
                                .build()))
                .build();

        var response = corporateTaxCalculator.calculate(request);
        var holdco = response.corporations().get(holdcoId);

        // $60,000 excess over $40,000 safe income is recharacterized as a capital gain (s. 55(2)(c)): HoldCo controls
        // OpCo (connected, s. 186(2)), whose dividend refund is nil, so no portion of it is subject to Part IV.
        assertThat(holdco.safeIncomeCapitalGain()).isEqualTo(Money.of(60000));
        // Only the $40,000 within safe income stays deductible under s. 112(1).
        assertThat(holdco.taxableDividendsDeductible()).isEqualTo(Money.of(40000));
        // 50% of $60,000 = $30,000 taxable capital gain on Schedule 6, and $30,000 non-taxable half to CDA.
        assertThat(holdco.schedule6().taxableCapitalGains()).isEqualTo(Money.of(30000));
        assertThat(holdco.cda().closing()).isEqualTo(Money.of(30000));
    }

    @Test
    void projectionTracksSafeIncomeAndRecharacterizesExcessIntercorporateDividend() {
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 51
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": []
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        { "holderId": "p1" }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000
                        }
                      ]
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      %s
                      "shareClasses": [
                        { "_type": "COMMON", "id": "common", "name": "Common" }
                      ],
                      "shareholders": [
                        {
                          "holderId": "holdco",
                          "holdings": [ { "shareClassId": "common", "shares": 100 } ]
                        }
                      ],
                      "businessIncome": {
                        "amount": { "_type": "FIXED", "value": 100000 }
                      },
                      "dividends": [
                        {
                          "id": "div",
                          "shareClassId": "common",
                          "type": "NON_ELIGIBLE",
                          "amount": { "_type": "FIXED", "value": 100000 },
                          "frequency": "YEARLY",
                          "starts": { "_type": "DATE", "date": "2026-06-01" },
                          "ends": { "_type": "DATE", "date": "2026-12-31" }
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 150000
                        }
                      ]
                    }
                  ]
                }
                """;

        var enforced = engine.project(
                Json.mapper().readValue(template.formatted("\"openingSafeIncome\": 20000,"), ProjectionRequest.class),
                false);
        var unenforced =
                engine.project(Json.mapper().readValue(template.formatted(""), ProjectionRequest.class), false);

        var holdcoEnforced = enforced.years()
                .getFirst()
                .corporations()
                .get(CorporationId.of("holdco"))
                .nominal();
        var holdcoUnenforced = unenforced
                .years()
                .getFirst()
                .corporations()
                .get(CorporationId.of("holdco"))
                .nominal();

        // With openingSafeIncome = $20,000, $80,000 of the $100,000 dividend is recharacterized as a capital gain.
        assertThat(holdcoEnforced.tax().safeIncomeCapitalGain()).isEqualTo(Money.of(80000));
        assertThat(holdcoEnforced.tax().taxableDividendsDeductible()).isEqualTo(Money.of(20000));
        assertThat(holdcoEnforced.tax().totalTax())
                .isGreaterThan(holdcoUnenforced.tax().totalTax());
        // The gain is realized on the dividend's day, June 1 (Folio S3-F2-C1 ¶1.31.1): the account a capital dividend
        // paid after it would be tested against has its $40,000 untaxed half from then.
        assertThat(holdcoEnforced.tax().cdaBeforeDividends()).first().satisfies(day -> {
            assertThat(day.date()).isEqualTo(LocalDate.parse("2026-06-01"));
            assertThat(day.balance()).isEqualTo(Money.of(40000));
        });

        // Without openingSafeIncome, safe income is not enforced.
        assertThat(holdcoUnenforced.tax().safeIncomeCapitalGain()).isNull();
        assertThat(holdcoUnenforced.tax().taxableDividendsDeductible()).isEqualTo(Money.of(100000));
    }
}
