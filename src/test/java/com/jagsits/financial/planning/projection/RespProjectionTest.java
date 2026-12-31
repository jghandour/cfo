package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.Year;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Verifies RESP accounts in the projection: CESG_MAXIMUM, CESG grants, school EAP drawdowns, and 35-yr termination. */
class RespProjectionTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void cesgMaximumContributes2500PerYearAndDeposits500BasicCesg() {
        var result = project(respContributionPlanJson());
        var respId = AccountId.of("resp");

        // 2026: $2,500 contribution + $500 basic CESG (20%, high family income -> no additional CESG) = $3,000.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.accounts().get(respId).nominal().closing()).isEqualTo(Money.of(3_000));

        // 2027: another $2,500 + $500 = $6,000.
        var y2027 = result.years().get(1).household();
        assertThat(y2027.accounts().get(respId).nominal().closing()).isEqualTo(Money.of(6_000));
    }

    /**
     * CESA s. 5(2)(a), s. 6(2), ITA s. 122.6: a young family (far from Allowance age, so no supplement keeps the
     * year's return) still tests additional CESG on the second year before (January's base year) and CLB on the year
     * before (July's base year), not on the current year's income.
     */
    @Test
    void youngFamilyAdditionalCesgAndClbUseBaseYearAdjustedIncome() {
        String planJson = """
        {
          "startDate": "2026-01-01",
          "assumptions": {
            "inflationRate": 0,
            "annualReturnRate": 0
          },
          "people": [
            {
              "_type": "TAXPAYER",
              "id": "alex",
              "name": "Alex",
              "birthDate": "1991-01-01",
              "retirementDate": "2028-12-31",
              "lifeExpectancy": 38
            },
            {
              "_type": "DEPENDANT",
              "id": "child",
              "name": "Sam",
              "birthDate": "2020-01-01"
            }
          ],
          "accounts": [
            {
              "_type": "CHEQUING",
              "id": "cash",
              "ownerId": "alex",
              "balance": 50000,
              "cashFlowAccount": true
            },
            {
              "_type": "RESP",
              "id": "resp",
              "ownerId": "alex",
              "beneficiaryIds": ["child"],
              "openedYear": 2026,
              "holdings": { "_type": "SUMMARY", "balance": 0 }
            }
          ],
          "incomes": [
            {
              "_type": "SALARY",
              "id": "low-2026",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 30000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2026-12-31" },
              "toAccountId": "cash"
            },
            {
              "_type": "SALARY",
              "id": "high-2027-onward",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 150000 },
              "starts": { "_type": "DATE", "date": "2027-01-01" },
              "ends": { "_type": "DATE", "date": "2028-12-31" },
              "toAccountId": "cash"
            }
          ],
          "budget": {
            "ageBasisPersonId": "alex",
            "expenses": [],
            "transfers": [
              {
                "id": "resp-contrib-2028",
                "fromAccountId": "cash",
                "toAccountId": "resp",
                "amount": { "_type": "FIXED", "value": 2500 },
                "starts": { "_type": "DATE", "date": "2028-01-01" },
                "ends": { "_type": "DATE", "date": "2028-12-31" }
              }
            ]
          }
        }
        """;
        var result = project(planJson);
        var respId = AccountId.of("resp");

        // 2026: base year before plan -> falls back to 2026's $30,000 -> first CLB ($500) + $25 fee? (No fee in plan:
        // $500).
        Money y2026 = result.years()
                .get(0)
                .household()
                .accounts()
                .get(respId)
                .nominal()
                .closing();
        // 2027: July 2027's base year is 2026 ($30,000, below CLB threshold), even though 2027's income is $150,000 ->
        // +$100 CLB.
        Money y2027 = result.years()
                .get(1)
                .household()
                .accounts()
                .get(respId)
                .nominal()
                .closing();
        assertThat(y2027.minus(y2026))
                .as("2027 CLB tested on 2026's low base-year income, not 2027's $150k")
                .isEqualTo(Money.of(100));

        // 2028: $2,500 contribution; January 2028's base year is 2026 ($30,000, below first A-CESG threshold) ->
        // $500 basic CESG + $100 additional CESG (20% of first $500), and $0 CLB (July 2028's base year is 2027's
        // $150k).
        Money y2028 = result.years()
                .get(2)
                .household()
                .accounts()
                .get(respId)
                .nominal()
                .closing();
        assertThat(y2028.minus(y2027))
                .as(
                        "2028 contribution + $500 basic CESG + $100 additional CESG (on 2026 base year), $0 CLB (on 2027 base year)")
                .isEqualTo(Money.of(3_100));
    }

    @Test
    void schoolYearWithdrawalDrawsEapFirstTaxedToStudentAndPseTaxFree() {
        var result = project(respEapWithdrawalPlanJson());
        var student = PersonId.of("child");
        var alex = PersonId.of("alex");
        var respId = AccountId.of("resp");

        // Opening RESP: $20,000 total ($12,000 contributions + $4,000 CESG + $4,000 accumulated income).
        // 2026: student is FULL_TIME; withdraws $10,000 -> first 13-week cap $8,000 EAP taxed to student, $2,000 PSE
        // tax-free.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.accounts().get(respId).nominal().closing()).isEqualTo(Money.of(10_000));
        assertThat(y2026.dependantTaxes()).containsKey(student);
        assertThat(y2026.dependantTaxes().get(student).nominal().totalIncome()).isEqualTo(Money.of(8_000));
        // Parent's return is unaffected by student's EAP.
        assertThat(y2026.taxes().get(alex).nominal().totalIncome()).isEqualTo(Money.of(150_000));
    }

    @Test
    void terminationAt35YearsRepaysGrantsReturnsContributionsAndChargesPartX5OnAip() {
        var result = project(respTerminationPlanJson());
        var alex = PersonId.of("alex");
        var respId = AccountId.of("resp");

        // Opened 1991 -> terminates in 2026 (openedYear + 35).
        // Balance $25,000: $10,000 contributions + $5,000 CESG + $10,000 accumulated income; rollAipToRrsp = false.
        // -> $5,000 CESG repaid, $10,000 PSE returned tax-free, $10,000 AIP taxed to Alex + $2,000 Part X.5 on line
        // 41800.
        var y2026 = result.years().stream()
                .filter(y -> y.year().equals(Year.of(2026)))
                .findFirst()
                .orElseThrow()
                .household();
        assertThat(y2026.accounts().get(respId).nominal().closing()).isEqualTo(Money.ZERO);
        var alexTax = y2026.taxes().get(alex).nominal();
        assertThat(alexTax.respAipAdditionalTax()).isEqualTo(Money.of(2_000));
        assertThat(alexTax.totalIncome()).isEqualTo(Money.of(160_000));
    }

    /**
     * s. 146.1(2)(g.1)(ii)(A)(II): the EAPs of the 12 months ending at a payment, to one not yet enrolled full time 13
     * consecutive weeks, at most $8,000. At school from September: September 1's $6,000 EAP leaves $2,000 for October
     * 1's (a month enrolled), the other $4,000 of it a refund of contributions. Sam's income is the $8,000.
     */
    @Test
    void eachEapIsLimitedWithTheOthersOfItsTwelveMonths() {
        var result = project(respEapWithdrawalPlanJson()
                .replace("\"balance\": 20000 }", "\"balance\": 30000 }")
                .replace("\"grantBalance\": 4000", "\"grantBalance\": 6000")
                .replace("\"accumulatedIncomeBalance\": 4000", "\"accumulatedIncomeBalance\": 14000")
                .replace("\"value\": 10000 }", "\"value\": 6000 }")
                .replace("\"transfers\": [", """
                        "transfers": [
                          {
                            "id": "resp-draw-2",
                            "fromAccountId": "resp",
                            "toAccountId": "cash",
                            "amount": { "_type": "FIXED", "value": 6000 },
                            "starts": { "_type": "DATE", "date": "2026-10-01" },
                            "ends": { "_type": "DATE", "date": "2026-10-01" }
                          },"""));
        var y2026 = result.years().get(0).household();
        assertThat(y2026.accounts().get(AccountId.of("resp")).nominal().closing())
                .isEqualTo(Money.of(18_000));
        assertThat(y2026.dependantTaxes().get(PersonId.of("child")).nominal().totalIncome())
                .isEqualTo(Money.of(8_000));
    }

    /**
     * CESR s. 11(1): a refund of contributions with no beneficiary at school repays the grant account's A/B x C, B the
     * assisted contributions, C those withdrawn (assisted first, s. 2(a)). $10,000 contributed, $4,000 of it assisted,
     * $1,000 of grant: a $2,000 refund repays $1,000 x 2,000 / 4,000 = $500, not 20% of it.
     */
    @Test
    void aRefundRepaysTheGrantOnTheAssistedContributionsWithdrawn() {
        var result = project(respEapWithdrawalPlanJson()
                .replace("{ \"from\": \"2026-09\", \"to\": \"2026-12\", \"attendance\": \"FULL_TIME\" }", "")
                .replace("\"balance\": 20000 }", "\"balance\": 12000 }")
                .replace("\"grantBalance\": 4000", "\"grantBalance\": 1000, \"assistedContributionsBalance\": 4000")
                .replace("\"accumulatedIncomeBalance\": 4000", "\"accumulatedIncomeBalance\": 1000")
                .replace("\"value\": 10000 }", "\"value\": 2000 }"));
        var y2026 = result.years().get(0).household();
        assertThat(y2026.accounts().get(AccountId.of("resp")).nominal().closing())
                .isEqualTo(Money.of(9_500));
    }

    /**
     * s. 204.94(2) C, T1172 lines 5 to 7: the RRSP deduction reduces a subscriber's AIPs to $50,000 in their lifetime.
     * Alex used $45,000 of it before: of the $10,000 AIP, $5,000 rolls to the RRSP, $5,000 is income with $1,000 of Part
     * X.5's tax (Alex lives on, so the RRSP isn't income at a death).
     */
    @Test
    void theAipRolledToTheRrspIsWithinTheSubscribersLifetimeFiftyThousand() {
        var result = project(respTerminationPlanJson()
                .replace(
                        "\"lifeExpectancy\": 66",
                        "\"lifeExpectancy\": 90, \"opening\": { \"rrspRoom\": 50000, \"aipRrspReductionsUsed\": 45000 }")
                .replace("\"rollAipToRrsp\": false", "\"rollAipToRrsp\": true")
                .replace(
                        "\"cashFlowAccount\": true",
                        "\"cashFlowAccount\": true }, { \"_type\": \"RRSP\", \"id\": \"rrsp\", \"ownerId\": \"alex\""));
        var y2026 = result.years().stream()
                .filter(y -> y.year().equals(Year.of(2026)))
                .findFirst()
                .orElseThrow()
                .household();
        var alexTax = y2026.taxes().get(PersonId.of("alex")).nominal();
        assertThat(alexTax.respAipAdditionalTax()).isEqualTo(Money.of(1_000));
        // Full $10,000 AIP is included in total income (s. 56(1)(q)); the $5,000 rolled to the RRSP is deducted under
        // s. 146(5), consuming $5,000 of RRSP room.
        assertThat(alexTax.totalIncome()).isEqualTo(Money.of(160_000));
        assertThat(alexTax.rrspDeduction()).isEqualTo(Money.of(5_000));
    }

    @Test
    void cesgMaximumIntoNonRespIsRejected() {
        String bad = respContributionPlanJson().replace("\"toAccountId\": \"resp\"", "\"toAccountId\": \"cash\"");
        assertThatThrownBy(() -> project(bad)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void respWithNonDependantBeneficiaryIsRejected() {
        String bad =
                respContributionPlanJson().replace("\"beneficiaryIds\": [\"child\"]", "\"beneficiaryIds\": [\"alex\"]");
        assertThatThrownBy(() -> project(bad)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void multiBeneficiaryRespWithoutFamilyFlagIsRejected() {
        String bad = respContributionPlanJson()
                .replace("""
                        {
                          "_type": "DEPENDANT",
                          "id": "child",
                          "name": "Sam",
                          "birthDate": "2020-01-01"
                        }""", """
                        {
                          "_type": "DEPENDANT",
                          "id": "child",
                          "name": "Sam",
                          "birthDate": "2020-01-01"
                        },
                        {
                          "_type": "DEPENDANT",
                          "id": "child2",
                          "name": "Riley",
                          "birthDate": "2022-01-01"
                        }""")
                .replace("\"beneficiaryIds\": [\"child\"]", "\"beneficiaryIds\": [\"child\", \"child2\"]");
        assertThatThrownBy(() -> project(bad)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void specifiedFamilyRespIsRejected() {
        String bad = respContributionPlanJson()
                .replace("\"openedYear\": 2026", "\"openedYear\": 2026, \"family\": true, \"specifiedPlan\": true");
        assertThatThrownBy(() -> project(bad)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void schoolCostExpenseDrawsFromStudentsRespBeforeHouseholdCash() {
        String planJson = respEapWithdrawalPlanJson("""
                        [
                          {
                            "id": "tuition-cost",
                            "amount": { "_type": "FIXED", "value": 9000 },
                            "starts": { "_type": "DATE", "date": "2026-09-01" },
                            "ends": { "_type": "DATE", "date": "2026-09-01" },
                            "forPersonId": "child",
                            "schoolCost": true
                          }
                        ]""", "[]");
        var result = project(planJson);
        var y2026 = result.years().get(0).household();
        assertThat(y2026.accounts().get(AccountId.of("resp")).nominal().closing())
                .isEqualTo(Money.of(11_000));
        assertThat(y2026.dependantTaxes().get(PersonId.of("child")).nominal().totalIncome())
                .isEqualTo(Money.of(8_000));
    }

    @Test
    void lowIncomeEapDrawdownDrawsEapUpToLimitLeavingContributionsUntouched() {
        String planJson = respEapWithdrawalPlanJson("[]", "[]")
                .replace("\"openedYear\": 2010,", "\"openedYear\": 2010, \"eapDrawdown\": \"LOW_INCOME\",");
        var result = project(planJson);
        var y2026 = result.years().get(0).household();
        // Grant ($4,000) + accumulated income ($4,000) = $8,000 EAP drawn; $12,000 contributions remain untouched.
        assertThat(y2026.accounts().get(AccountId.of("resp")).nominal().closing())
                .isEqualTo(Money.of(12_000));
        assertThat(y2026.dependantTaxes().get(PersonId.of("child")).nominal().totalIncome())
                .isEqualTo(Money.of(8_000));
    }

    @Test
    void listedHoldingsRespPreservesOpeningContributionsPoolUnderFullRoomEapDrawdown() {
        String planJson = respEapWithdrawalPlanJson("[]", "[]")
                .replace("\"openedYear\": 2010,", "\"openedYear\": 2010, \"eapDrawdown\": \"FULL_ROOM\",")
                .replace(
                        "\"holdings\": { \"_type\": \"SUMMARY\", \"balance\": 20000 }",
                        "\"holdings\": { \"_type\": \"LISTED\", \"investments\": [{ \"id\": \"etf\", \"balance\": 20000 }] }");
        var result = project(planJson);
        var y2026 = result.years().get(0).household();
        // Listed holdings must initialize the $12,000 contributions pool from openingValue(), not getBalance() (0).
        assertThat(y2026.accounts().get(AccountId.of("resp")).nominal().closing())
                .isEqualTo(Money.of(12_000));
        assertThat(y2026.dependantTaxes().get(PersonId.of("child")).nominal().totalIncome())
                .isEqualTo(Money.of(8_000));
    }

    @Test
    void jointRespPassesToSurvivingJointSubscriberOutsideEstate() {
        String planJson = """
        {
          "startDate": "2026-01-01",
          "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
          "supporterIds": [],
          "people": [
            {
              "_type": "TAXPAYER",
              "id": "alex",
              "name": "Alex",
              "birthDate": "1976-01-01",
              "retirementDate": "2026-12-31",
              "lifeExpectancy": 50
            },
            {
              "_type": "TAXPAYER",
              "id": "morgan",
              "name": "Morgan",
              "birthDate": "1976-01-01",
              "retirementDate": "2028-12-31",
              "lifeExpectancy": 52
            },
            {
              "_type": "DEPENDANT",
              "id": "child",
              "name": "Sam",
              "birthDate": "2018-01-01"
            }
          ],
          "accounts": [
            {
              "_type": "CHEQUING",
              "id": "cash",
              "ownerId": "alex",
              "coOwnerId": "morgan",
              "balance": 50000,
              "cashFlowAccount": true
            },
            {
              "_type": "RESP",
              "id": "resp",
              "ownerId": "alex",
              "coOwnerId": "morgan",
              "beneficiaryIds": ["child"],
              "openedYear": 2020,
              "holdings": { "_type": "SUMMARY", "balance": 20000 }
            }
          ],
          "incomes": [
            {
              "_type": "SALARY",
              "id": "alex-salary",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 150000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2026-12-31" },
              "toAccountId": "cash"
            },
            {
              "_type": "SALARY",
              "id": "morgan-salary",
              "personId": "morgan",
              "amount": { "_type": "FIXED", "value": 150000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2028-12-31" },
              "toAccountId": "cash"
            }
          ],
          "budget": { "ageBasisPersonId": "alex", "expenses": [], "transfers": [] }
        }
        """;
        var result = project(planJson);
        // Alex dies in 2026; joint RESP passes to Morgan outside the estate (zero probate on Alex's estate).
        var alexEstate = result.summary().estates().stream()
                .map(e -> e.nominal())
                .filter(e -> e.personId().equals(PersonId.of("alex")))
                .findFirst()
                .orElseThrow();
        assertThat(alexEstate.probate().tax()).isEqualTo(Money.ZERO);
        // RESP remains intact in 2027 under Morgan.
        var y2027 = result.years().get(1).household();
        assertThat(y2027.accounts().get(AccountId.of("resp")).nominal().closing())
                .isEqualTo(Money.of(20_000));
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String respContributionPlanJson() {
        return """
        {
          "startDate": "2026-01-01",
          "assumptions": {
            "inflationRate": 0,
            "annualReturnRate": 0
          },
          "people": [
            {
              "_type": "TAXPAYER",
              "id": "alex",
              "name": "Alex",
              "birthDate": "1976-01-01",
              "retirementDate": "2027-12-31",
              "lifeExpectancy": 51
            },
            {
              "_type": "DEPENDANT",
              "id": "child",
              "name": "Sam",
              "birthDate": "2020-01-01"
            }
          ],
          "accounts": [
            {
              "_type": "CHEQUING",
              "id": "cash",
              "ownerId": "alex",
              "balance": 50000,
              "cashFlowAccount": true
            },
            {
              "_type": "RESP",
              "id": "resp",
              "ownerId": "alex",
              "beneficiaryIds": ["child"],
              "openedYear": 2026
            }
          ],
          "incomes": [
            {
              "_type": "SALARY",
              "id": "alex-salary",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 150000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2027-12-31" },
              "toAccountId": "cash"
            }
          ],
          "budget": {
            "ageBasisPersonId": "alex",
            "expenses": [],
            "transfers": [
              {
                "id": "resp-contrib",
                "fromAccountId": "cash",
                "toAccountId": "resp",
                "amount": { "_type": "CESG_MAXIMUM" },
                "starts": { "_type": "DATE", "date": "2026-01-01" },
                "ends": { "_type": "DATE", "date": "2027-12-31" }
              }
            ]
          }
        }
        """;
    }

    private static String respEapWithdrawalPlanJson() {
        return respEapWithdrawalPlanJson("[]", """
                [
                  {
                    "id": "resp-draw",
                    "fromAccountId": "resp",
                    "toAccountId": "cash",
                    "amount": { "_type": "FIXED", "value": 10000 },
                    "starts": { "_type": "DATE", "date": "2026-09-01" },
                    "ends": { "_type": "DATE", "date": "2026-09-01" }
                  }
                ]""");
    }

    private static String respEapWithdrawalPlanJson(String expensesJson, String transfersJson) {
        return """
        {
          "startDate": "2026-01-01",
          "assumptions": {
            "inflationRate": 0,
            "annualReturnRate": 0
          },
          "people": [
            {
              "_type": "TAXPAYER",
              "id": "alex",
              "name": "Alex",
              "birthDate": "1976-01-01",
              "retirementDate": "2026-12-31",
              "lifeExpectancy": 50
            },
            {
              "_type": "DEPENDANT",
              "id": "child",
              "name": "Sam",
              "birthDate": "2007-01-01",
              "school": [
                { "from": "2026-09", "to": "2026-12", "attendance": "FULL_TIME" }
              ]
            }
          ],
          "accounts": [
            {
              "_type": "CHEQUING",
              "id": "cash",
              "ownerId": "alex",
              "balance": 50000,
              "cashFlowAccount": true
            },
            {
              "_type": "RESP",
              "id": "resp",
              "ownerId": "alex",
              "beneficiaryIds": ["child"],
              "openedYear": 2010,
              "holdings": { "_type": "SUMMARY", "balance": 20000 },
              "grantBalance": 4000,
              "accumulatedIncomeBalance": 4000
            }
          ],
          "incomes": [
            {
              "_type": "SALARY",
              "id": "alex-salary",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 150000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2026-12-31" },
              "toAccountId": "cash"
            }
          ],
          "budget": {
            "ageBasisPersonId": "alex",
            "expenses": %s,
            "transfers": %s
          }
        }
        """.formatted(expensesJson, transfersJson);
    }

    private static String respTerminationPlanJson() {
        return """
        {
          "startDate": "2026-01-01",
          "assumptions": {
            "inflationRate": 0,
            "annualReturnRate": 0
          },
          "people": [
            {
              "_type": "TAXPAYER",
              "id": "alex",
              "name": "Alex",
              "birthDate": "1960-01-01",
              "retirementDate": "2026-12-31",
              "lifeExpectancy": 66
            },
            {
              "_type": "DEPENDANT",
              "id": "child",
              "name": "Sam",
              "birthDate": "1991-01-01"
            }
          ],
          "accounts": [
            {
              "_type": "CHEQUING",
              "id": "cash",
              "ownerId": "alex",
              "balance": 50000,
              "cashFlowAccount": true
            },
            {
              "_type": "RESP",
              "id": "resp",
              "ownerId": "alex",
              "beneficiaryIds": ["child"],
              "openedYear": 1991,
              "holdings": { "_type": "SUMMARY", "balance": 25000 },
              "grantBalance": 5000,
              "accumulatedIncomeBalance": 10000,
              "rollAipToRrsp": false
            }
          ],
          "incomes": [
            {
              "_type": "SALARY",
              "id": "alex-salary",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 150000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2026-12-31" },
              "toAccountId": "cash"
            }
          ],
          "budget": {
            "ageBasisPersonId": "alex",
            "expenses": [],
            "transfers": []
          }
        }
        """;
    }
}
