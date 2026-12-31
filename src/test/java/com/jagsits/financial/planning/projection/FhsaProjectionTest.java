package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FhsaProjectionTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void fhsaContributionsRespectRoomAndLifetimeLimitAndClaimDeduction() {
        var result = project(fhsaContributionPlanJson());
        var p1 = PersonId.of("p1");
        var fhsa = AccountId.of("fhsa");

        // 2026..2030: $8,000/yr contributed using FHSA_ROOM -> $40,000 lifetime cap reached in 2030.
        for (int i = 0; i < 5; i++) {
            var h = result.years().get(i).household();
            var fhsaRoom = h.contributionRoom().get(p1).nominal().fhsa();
            assertThat(fhsaRoom).isNotNull();
            assertThat(fhsaRoom.contributed()).isEqualTo(Money.of(8_000));
            assertThat(fhsaRoom.deducted()).isEqualTo(Money.of(8_000));
            assertThat(h.taxes().get(p1).nominal().fhsaDeduction()).isEqualTo(Money.of(8_000));
        }
        assertThat(result.years()
                        .get(4)
                        .household()
                        .accounts()
                        .get(fhsa)
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(40_000));

        // 2031: $40,000 lifetime limit exhausted -> zero contributed, zero deducted.
        var y2031 = result.years().get(5).household();
        assertThat(y2031.contributionRoom().get(p1).nominal().fhsa().contributed())
                .isEqualTo(Money.ZERO);
        assertThat(y2031.contributionRoom().get(p1).nominal().fhsa().deducted()).isEqualTo(Money.ZERO);
    }

    @Test
    void fhsaQualifyingWithdrawalIsTaxFreeAndRollsRemainderToRrspAtMppEnd() {
        var result = project(fhsaQualifyingWithdrawalPlanJson());
        var p1 = PersonId.of("p1");
        var fhsa = AccountId.of("fhsa");
        var rrsp = AccountId.of("rrsp");

        // 2026: $10,000 qualifying withdrawal from $15,000 FHSA -> zero FHSA income on line 12905.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.taxes().get(p1).nominal().income().fhsaIncome()).isNull();
        assertThat(y2026.accounts().get(fhsa).nominal().closing()).isEqualTo(Money.of(5_000));

        // 2027 (qualifyingWithdrawalYear + 1): MPP ends Dec 31 -> remaining $5,000 rolls tax-free into RRSP
        // without using RRSP room and without FHSA taxable income.
        var y2027 = result.years().get(1).household();
        assertThat(y2027.accounts().get(fhsa).nominal().closing()).isEqualTo(Money.ZERO);
        assertThat(y2027.accounts().get(rrsp).nominal().closing()).isEqualTo(Money.of(5_000));
        assertThat(y2027.taxes().get(p1).nominal().income().fhsaIncome()).isNull();
        assertThat(y2027.contributionRoom().get(p1).nominal().rrsp().contributed())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void fhsaNonQualifyingWithdrawalIsTaxedOnLine12905() {
        var result = project(fhsaTaxableWithdrawalPlanJson());
        var p1 = PersonId.of("p1");
        var y2026 = result.years().get(0).household();
        // $5,000 net transferred to chequing grosses up at the 20% lump-sum withholding rate (ITR s. 103(4)):
        // $6,250 gross on T1 line 12905 less $1,250 withheld = $5,000 net.
        assertThat(y2026.taxes().get(p1).nominal().income().fhsaIncome()).isEqualTo(Money.of(6_250));
    }

    @Test
    void fhsaPassesToSurvivingSpouseAsSuccessorHolder() {
        var result = project(fhsaDeathToSpousePlanJson());
        var p1 = PersonId.of("p1");
        var p2 = PersonId.of("p2");
        var fhsa = AccountId.of("fhsa");

        // p1 dies at end of 2026: no FHSA income on p1's final return, account passes to p2 in 2027.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.taxes().get(p1).nominal().income().fhsaIncome()).isNull();
        assertThat(y2026.taxes().get(p1).nominal().income().fhsaOtherIncome()).isNull();
        var y2027 = result.years().get(1).household();
        assertThat(y2027.accounts().get(fhsa).nominal().closing()).isEqualTo(Money.of(20_000));
        assertThat(y2027.taxes().get(p2).nominal().income().fhsaIncome()).isNull();
    }

    @Test
    void fhsaRoomIntoNonFhsaIsRejected() {
        String bad = fhsaContributionPlanJson().replace("\"toAccountId\": \"fhsa\"", "\"toAccountId\": \"chequing\"");
        assertThatThrownBy(() -> project(bad)).isInstanceOf(InvalidRequestException.class);
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String fhsaContributionPlanJson() {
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
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1996-06-15",
                      "retirementDate": "2031-01-01",
                      "lifeExpectancy": 36
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "name": "Salary",
                      "personId": "p1",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "frequency": "YEARLY",
                      "toAccountId": "chequing"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "chequing",
                      "ownerId": "p1",
                      "balance": 100000
                    },
                    {
                      "_type": "FHSA",
                      "id": "fhsa",
                      "ownerId": "p1",
                      "openedYear": 2026,
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "contrib",
                        "fromAccountId": "chequing",
                        "toAccountId": "fhsa",
                        "amount": { "_type": "FHSA_ROOM" },
                        "frequency": "YEARLY"
                      }
                    ]
                  }
                }
                """;
    }

    private static String fhsaQualifyingWithdrawalPlanJson() {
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
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1996-06-15",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 32,
                      "opening": {
                        "fhsaFirstOpenedYear": 2024,
                        "fhsaLifetimeContributed": 16000
                      }
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "chequing",
                      "ownerId": "p1",
                      "balance": 20000
                    },
                    {
                      "_type": "FHSA",
                      "id": "fhsa",
                      "ownerId": "p1",
                      "openedYear": 2024,
                      "holdings": { "_type": "SUMMARY", "balance": 15000, "annualReturnRate": 0 }
                    },
                    {
                      "_type": "RRSP",
                      "id": "rrsp",
                      "ownerId": "p1",
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "buy-home",
                        "fromAccountId": "fhsa",
                        "toAccountId": "chequing",
                        "amount": { "_type": "FIXED", "value": 10000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fhsaQualifyingWithdrawal": true
                      }
                    ]
                  }
                }
                """;
    }

    private static String fhsaTaxableWithdrawalPlanJson() {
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
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1996-06-15",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 31,
                      "opening": {
                        "fhsaFirstOpenedYear": 2024,
                        "fhsaLifetimeContributed": 16000
                      }
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "chequing",
                      "ownerId": "p1",
                      "balance": 20000
                    },
                    {
                      "_type": "FHSA",
                      "id": "fhsa",
                      "ownerId": "p1",
                      "openedYear": 2024,
                      "holdings": { "_type": "SUMMARY", "balance": 15000, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "non-qual",
                        "fromAccountId": "fhsa",
                        "toAccountId": "chequing",
                        "amount": { "_type": "FIXED", "value": 5000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" }
                      }
                    ]
                  }
                }
                """;
    }

    private static String fhsaDeathToSpousePlanJson() {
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
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1996-06-15",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 30,
                      "opening": {
                        "fhsaFirstOpenedYear": 2024,
                        "fhsaLifetimeContributed": 16000
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1996-06-15",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 32
                    }
                  ],
                  "supporterIds": [],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "chequing",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "balance": 20000
                    },
                    {
                      "_type": "FHSA",
                      "id": "fhsa",
                      "ownerId": "p1",
                      "openedYear": 2024,
                      "holdings": { "_type": "SUMMARY", "balance": 20000, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1"
                  }
                }
                """;
    }
}
