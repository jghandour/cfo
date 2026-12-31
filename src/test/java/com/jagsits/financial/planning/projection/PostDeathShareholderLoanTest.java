package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.shareholder.ShareholderLoans;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PostDeathShareholderLoanTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void scheduledRepaymentAfterDeathGoesToSurvivingSpouseHeirChequing() {
        var result = project(planJson());
        var year2027 = result.years().get(1);

        // Alex dies end of 2026 after paying $5,000 of reimbursed corporate expense in 2026; repaid June 30, 2027.
        // Sam is Alex's spouse and heir under the will, so the $5,000 repayment goes to Sam's chequing account, not
        // Alex's chequing / cash-flow account.
        assertThat(year2027.corporations()
                        .get(CorporationId.of("opco"))
                        .nominal()
                        .shareholderLoanRepayments())
                .isEqualTo(Money.of(5_000));
        assertThat(year2027.household()
                        .accounts()
                        .get(AccountId.of("sam-chequing"))
                        .nominal()
                        .deposits())
                .isEqualTo(Money.of(5_000));
        assertThat(year2027.household()
                        .accounts()
                        .get(AccountId.of("alex-chequing"))
                        .nominal()
                        .deposits())
                .isLessThan(Money.of(5_000));
    }

    @Test
    void scheduledRepaymentAfterDeathLeavesHouseholdWhenEstateHasNoPlanHeir() {
        var p1 = PersonId.of("p1");
        var p2 = PersonId.of("p2");
        var alex = Taxpayer.builder()
                .id(p1)
                .name("Alex")
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2025-01-01"))
                .lifeExpectancy(66)
                .build();
        var sam = Taxpayer.builder()
                .id(p2)
                .name("Sam")
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2025-01-01"))
                .lifeExpectancy(68)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(alex, sam));
        // Separated spouses with gifts to partner revoked: Alex's estate leaves the household when Alex dies at end of
        // 2026.
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder()
                        .personId(p1)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(p2)
                        .date(LocalDate.parse("2028-12-31"))
                        .build(),
                LifeEvent.Union.builder()
                        .first(p1)
                        .second(p2)
                        .date(LocalDate.parse("1990-01-01"))
                        .commonLaw(false)
                        .giftsToPartnerRevoked(Set.of(p1, p2))
                        .build(),
                LifeEvent.Separation.builder()
                        .first(p1)
                        .second(p2)
                        .date(LocalDate.parse("2020-01-01"))
                        .build()));
        var alexChequing = ChequingAccount.builder()
                .id(AccountId.of("alex-chequing"))
                .name("Alex Chequing")
                .ownerId(p1)
                .balance(Money.of(20_000))
                .cashFlowAccount(true)
                .build();
        var samChequing = ChequingAccount.builder()
                .id(AccountId.of("sam-chequing"))
                .name("Sam Chequing")
                .ownerId(p2)
                .balance(Money.of(20_000))
                .build();
        var loan = ShareholderLoanAccount.builder()
                .id(AccountId.of("alex-loan"))
                .name("Due to Alex")
                .shareholderId(p1)
                .balance(Money.ZERO)
                .repayment(ShareholderLoanAccount.Repayment.Scheduled.builder()
                        .afterMonths(6)
                        .build())
                .build();
        var corp = Corporation.builder()
                .id(CorporationId.of("opco"))
                .name("OpCo")
                .accounts(List.of(loan))
                .build();
        var loans =
                new ShareholderLoans(List.of(corp), List.of(alexChequing, samChequing), List.of(), timeline, events);

        var repayments = loans.scheduled();
        var beforeDeath = repayments.stream()
                .filter(r -> !r.date().isAfter(LocalDate.parse("2026-12-31")))
                .toList();
        var afterDeath = repayments.stream()
                .filter(r -> r.date().isAfter(LocalDate.parse("2026-12-31")))
                .toList();
        assertThat(beforeDeath).isNotEmpty();
        assertThat(beforeDeath)
                .allSatisfy(r -> assertThat(r.recipients()).containsExactly(AccountId.of("alex-chequing")));
        assertThat(afterDeath).isNotEmpty();
        assertThat(afterDeath).allSatisfy(r -> assertThat(r.recipients()).isEmpty());
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String planJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 68
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["p1", "p2"], "type": "MARRIED", "startDate": "1990-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "office",
                        "name": "Home office",
                        "amount": {"_type": "FIXED", "value": 5000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-01-01"},
                        "ends": {"_type": "DATE", "date": "2026-12-31"},
                        "fromAccountId": "alex-chequing",
                        "paidBy": {
                          "corporationId": "opco",
                          "share": 1,
                          "method": "REIMBURSED"
                        }
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "alex-chequing", "name": "Alex Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "shareholders": [
                        {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 5}]},
                        {"holderId": "p2", "holdings": [{"shareClassId": "common", "shares": 5}]}
                      ],
                      "accounts": [
                        {"id": "opco-cash", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 50000},
                        {
                          "id": "alex-loan",
                          "name": "Due to Alex",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 0,
                          "repayment": {"_type": "SCHEDULED", "afterMonths": 6}
                        }
                      ]
                    }
                  ]
                }
                """;
    }
}
