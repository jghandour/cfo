package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.app.CfoApplication;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Non-capital losses carried back to reduce Part IV tax on {@code precedingYears[]} (Schedule 4 lines 911 to 913,
 * ITA s. 186(1)(d)(i)).
 */
class PrecedingYearsPartIVTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");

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

    @Test
    void partIVCarryBackReducesPrecedingYearPartIVTaxAndRdtoh() {
        var request = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "activeBusinessIncome": -10000,
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "nonCapitalLossForPartIVToFirstYear": 6000,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2027,
                      "corporations": [
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "dividendsReceived": [
                            {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);

        var response = calculator.calculate(request);

        assertThat(response.precedingYears()).hasSize(1);
        var reassessed2027 = response.precedingYears().getFirst();
        assertThat(reassessed2027.year()).isEqualTo(Year.of(2027));
        var notice = getRequired(reassessed2027.corporations(), HOLDCO);
        // 38 1/3% of $6,000 = $2,300 Part IV tax reduction and matching ERDTOH reduction.
        assertThat(notice.netTax()).isEqualTo(Money.of(-2300));
        assertThat(notice.eligibleRdtoh()).isEqualTo(Money.of(-2300));
        // Schedule 4 line 911 takes $6,000, leaving $4,000 closing non-capital loss.
        var lossYear = getRequired(response.corporations(), HOLDCO);
        assertThat(lossYear.schedule4().nonCapital().carryBackForPartIVToFirstYear())
                .isEqualTo(Money.of(6000));
        assertThat(lossYear.schedule4().nonCapital().closing()).isEqualTo(Money.of(4000));
    }

    @Test
    void partIVCarryBackSharesNonCapitalLossPoolWithLines901To903() {
        var request = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "activeBusinessIncome": -10000,
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 7000,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "nonCapitalLossForPartIVToFirstYear": 4000,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2027,
                      "corporations": [
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "activeBusinessIncome": 20000,
                          "dividendsReceived": [
                            {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculator.calculate(request))
                .satisfies(e -> assertThat(e.getErrors())
                        .singleElement()
                        .satisfies(err -> assertThat(err.field()).isEqualTo("corporations[0].claims.carryBack")));
    }

    private static CorporateTaxRequest read(String json) {
        return normalizer.normalize(Json.mapper().readValue(json, CorporateTaxRequest.class));
    }
}
