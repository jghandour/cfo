package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.util.Collections;
import java.util.NoSuchElementException;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ProjectionRequestTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void findMethodsIgnoreEntriesWithMissingIdsAndNeverMatchNullId() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "alex" },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "name": "Missing Id Taxpayer",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "_type": "DEPENDANT",
                      "name": "Missing Id Child",
                      "birthDate": "2015-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2015-01-01"
                    }
                  ],
                  "outsidePeople": [
                    { "relatedPersonIds": ["alex"] },
                    { "id": "out", "relatedPersonIds": ["alex"] }
                  ],
                  "corporations": [
                    { "name": "Missing Id Corp" },
                    { "id": "opco", "name": "OpCo" }
                  ],
                  "incomes": [
                    {
                      "_type": "OTHER",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 1000 }
                    },
                    {
                      "_type": "OTHER",
                      "id": "inc",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 1000 }
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "ownerId": "alex",
                      "balance": 1000
                    },
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 1000
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThat(request.findTaxpayer(PersonId.of("alex"))).isPresent();
        assertThat(request.findTaxpayer(PersonId.of("missing"))).isEmpty();
        assertThat(request.findTaxpayer(null)).isEmpty();

        assertThat(request.findDependant(PersonId.of("kid"))).isPresent();
        assertThat(request.findDependant(PersonId.of("missing"))).isEmpty();
        assertThat(request.findDependant(null)).isEmpty();

        assertThat(request.findOutsidePerson(PersonId.of("out"))).isPresent();
        assertThat(request.findOutsidePerson(PersonId.of("missing"))).isEmpty();
        assertThat(request.findOutsidePerson(null)).isEmpty();

        assertThat(request.findPerson(PersonId.of("alex"))).isPresent();
        assertThat(request.findPerson(PersonId.of("kid"))).isPresent();
        assertThat(request.findPerson(PersonId.of("missing"))).isEmpty();
        assertThat(request.findPerson(null)).isEmpty();

        assertThat(request.findCorporation(CorporationId.of("opco"))).isPresent();
        assertThat(request.findCorporation(CorporationId.of("missing"))).isEmpty();
        assertThat(request.findCorporation(null)).isEmpty();

        assertThat(request.findIncome(IncomeId.of("inc"))).isPresent();
        assertThat(request.findIncome(IncomeId.of("missing"))).isEmpty();
        assertThat(request.findIncome(null)).isEmpty();

        assertThat(request.findAccount(AccountId.of("cash"))).isPresent();
        assertThat(request.findAccount(AccountId.of("missing"))).isEmpty();
        assertThat(request.findAccount(null)).isEmpty();

        assertThatThrownBy(() -> request.getPerson(null)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> request.getTaxpayer(null)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> request.getIncome(null)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> request.getCorporation(null)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void findMethodsHandleNullListsAndNullElements() {
        var withNullLists = ProjectionRequest.builder()
                .people(null)
                .relationships(null)
                .outsidePeople(null)
                .corporations(null)
                .incomes(null)
                .accounts(null)
                .build();

        assertThat(withNullLists.getTaxpayers()).isEmpty();
        assertThat(withNullLists.getDependants()).isEmpty();
        assertThat(withNullLists.hasCouple()).isFalse();
        assertThat(withNullLists.findTaxpayer(PersonId.of("alex"))).isEmpty();
        assertThat(withNullLists.findDependant(PersonId.of("kid"))).isEmpty();
        assertThat(withNullLists.findOutsidePerson(PersonId.of("out"))).isEmpty();
        assertThat(withNullLists.findPerson(PersonId.of("alex"))).isEmpty();
        assertThat(withNullLists.findCorporation(CorporationId.of("opco"))).isEmpty();
        assertThat(withNullLists.findIncome(IncomeId.of("inc"))).isEmpty();
        assertThat(withNullLists.findAccount(AccountId.of("cash"))).isEmpty();
        assertThat(withNullLists.findCashFlowAccount()).isEmpty();

        var withNullElements = ProjectionRequest.builder()
                .people(Collections.singletonList(null))
                .outsidePeople(Collections.singletonList(null))
                .corporations(Collections.singletonList(null))
                .incomes(Collections.singletonList(null))
                .accounts(Collections.singletonList(null))
                .build();

        assertThat(withNullElements.getTaxpayers()).isEmpty();
        assertThat(withNullElements.getDependants()).isEmpty();
        assertThat(withNullElements.findTaxpayer(PersonId.of("alex"))).isEmpty();
        assertThat(withNullElements.findDependant(PersonId.of("kid"))).isEmpty();
        assertThat(withNullElements.findOutsidePerson(PersonId.of("out"))).isEmpty();
        assertThat(withNullElements.findPerson(PersonId.of("alex"))).isEmpty();
        assertThat(withNullElements.findCorporation(CorporationId.of("opco"))).isEmpty();
        assertThat(withNullElements.findIncome(IncomeId.of("inc"))).isEmpty();
        assertThat(withNullElements.findAccount(AccountId.of("cash"))).isEmpty();
    }

    @Test
    void unvalidatedRequestWithMissingIdsReportsValidationErrorsInsteadOfNullPointerException() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "alex" },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "name": "Missing Id",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "_type": "DEPENDANT",
                      "name": "Missing Dep Id",
                      "birthDate": "2015-01-01"
                    }
                  ],
                  "outsidePeople": [
                    { "relatedPersonIds": ["alex"] }
                  ],
                  "corporations": [
                    {
                      "name": "Missing Corp Id",
                      "accounts": [
                        { "_type": "CHEQUING", "id": "c-cash", "balance": 1000 }
                      ]
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "ownerId": "alex",
                      "balance": 1000
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "OTHER",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 1000 }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(request)).isInstanceOf(InvalidRequestException.class);
    }
}
