package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A dividend from a connected payer that is a corporation in the request, paid in another of the payer's taxation years
 * than the one the request holds (ITA s. 186(1)(b): the payer's dividend refund "for its taxation year in which it paid
 * the dividend"; Schedule 3, Part 1: "use a separate line to provide the information according to each tax year of the
 * payer corporation", column D): the row gives the payer's figures for that year with its last day, and is read as
 * given. Not run, traced by hand.
 */
class PayersTaxationYearTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    /**
     * Read as given: column L is the payer's refund for that year by HoldCo's part of its taxable dividends, $20,000 ×
     * $30,000 / $60,000 = $10,000 of Part IV tax (line 360), none of it from OpCo's return in the request, whose year
     * paid no dividend and has no refund.
     */
    @Test
    void aRowForAnotherOfThePayersYearsIsReadFromItsFigures() {
        var request = normalizer.normalize(read("\"taxYearEnd\": \"2027-06-30\","));

        assertThat(CorporateTaxRequest.refused(request.getCorporations(), YEAR)).isEmpty();
        var holdco = getRequired(calculator.calculate(request).corporations(), HOLDCO);
        assertThat(holdco.partIVTax()).isEqualTo(Money.of(10_000));
    }

    /** Without the year the line is for, a payer in the request's figures are its own return's: refused. */
    @Test
    void aPayerInTheRequestsFiguresSayWhichOfItsYearsTheyAreFor() {
        var request = read("");

        assertThat(CorporateTaxRequest.refused(request.getCorporations(), YEAR))
                .extracting(ValidationError::field)
                .containsExactly("corporations[0].dividendsReceived[0].payer");
    }

    /**
     * Dividends from two taxation years of the same in-request connected payer (one reading OpCo's 2026 return, one
     * given with OpCo's 2027 figures and taxYearEnd): receivedPastPaid compares only the in-request row ($15,000)
     * against OpCo's 2026 taxable dividends paid ($15,000), not the combined $45,000 across both years.
     */
    @Test
    void dividendsFromTwoTaxationYearsOfAnInRequestPayerAreCheckedPerYear() {
        var json = """
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "dividendsReceived": [
                        {
                          "fromCorporationId": "opco",
                          "payerShareholdings": {
                            "corporationId": "opco",
                            "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100}],
                            "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]
                          },
                          "dividends": {"nonEligible": 15000}
                        },
                        {
                          "fromCorporationId": "opco",
                          "payerShareholdings": {
                            "corporationId": "opco",
                            "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100}],
                            "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]
                          },
                          "payer": {
                            "taxYearEnd": "2027-06-30",
                            "taxableDividendsPaid": 60000,
                            "nonEligibleDividendRefund": 20000
                          },
                          "dividends": {"nonEligible": 30000}
                        }
                      ]
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "taxYearEnd": "2026-06-30",
                      "dividendsPaid": {"nonEligible": 15000}
                    }
                  ]
                }
                """;
        var request = normalizer.normalize(Json.mapper().readValue(json, CorporateTaxRequest.class));

        var holdco = getRequired(calculator.calculate(request).corporations(), HOLDCO);
        assertThat(holdco.partIVTax()).isEqualTo(Money.of(10_000));
    }

    /**
     * HoldCo (calendar 2026) holds every share of OpCo, whose year ends June 30. The request holds OpCo's year ended
     * June 30, 2026, in which it paid nothing; HoldCo's $30,000 non-eligible dividend of October 2026 was paid in
     * OpCo's year ending June 30, 2027.
     *
     * @param payersYear the payer's figures' taxYearEnd as JSON, or nothing
     */
    private CorporateTaxRequest read(String payersYear) {
        var json = """
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "dividendsReceived": [
                        {
                          "fromCorporationId": "opco",
                          "payerShareholdings": {
                            "corporationId": "opco",
                            "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100}],
                            "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]
                          },
                          "payer": {%s
                            "taxableDividendsPaid": 60000,
                            "nonEligibleDividendRefund": 20000
                          },
                          "dividends": {"nonEligible": 30000}
                        }
                      ]
                    },
                    {"id": "opco", "name": "OpCo", "taxYearEnd": "2026-06-30"}
                  ]
                }
                """.formatted(payersYear);
        return Json.mapper().readValue(json, CorporateTaxRequest.class);
    }
}
