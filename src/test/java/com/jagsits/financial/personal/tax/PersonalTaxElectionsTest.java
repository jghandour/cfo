package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Json;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link PersonalTaxElections} as a request field: which paths are its own, and what the JSON reads back. */
class PersonalTaxElectionsTest implements WithAssertions {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "people[0].t1032",
                "people[0].t1032.electedAmount",
                "people[1].foreignNonBusinessIncomeTaxDeducted",
                "people[1].foreignTaxCreditClaimed",
                "people[2].netCapitalLossesClaimed",
                "people[2].nonCapitalLossesClaimed",
                "people[0].minimumTaxCarryoverClaimed",
                "people[0].giftsClaimed",
                "people[0].claimsSpouseAmount",
                "people[10].claimsProvincialSpouseAmount",
                "people[0].rightsOrThingsReturn",
                "people[0].rightsOrThingsReturn.elected",
                "people[0].finalReturnClaims",
                "people[0].finalReturnClaims.tuition",
                "people[0].lossCarryback",
                "people[0].lossCarryback.firstYear",
                "dependants[0].claims",
                "dependants[3].claims.disabilityClaimantId"
            })
    void anElectionPathIsOne(String path) {
        assertThat(PersonalTaxElections.isElectionField(path)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "people[0].id",
                "people[0].age",
                "people[0].employmentIncome",
                "people[0].t1032Other",
                "people[0]",
                "people",
                "people[].giftsClaimed",
                "dependants[0].id",
                "dependants[0].age",
                "dependants[0].claimsOther",
                "dependants[0]",
                "giftsClaimed",
                "policy.pensionSplit",
                "spouse.people[0].giftsClaimed"
            })
    void anotherPathIsNot(String path) {
        assertThat(PersonalTaxElections.isElectionField(path)).isFalse();
    }

    @Test
    void absentListsReadBackEmptyAndAbsentElectionsStayAbsent() throws Exception {
        var mapper = Json.mapper();
        var none = mapper.readValue("{}", PersonalTaxElections.class);
        assertThat(none.getPeople()).isEmpty();
        assertThat(none.getDependants()).isEmpty();
        var nulls = mapper.readValue("{\"people\":null,\"dependants\":null}", PersonalTaxElections.class);
        assertThat(nulls).isEqualTo(none);
        var given = mapper.readValue(
                "{\"people\":[{\"id\":\"alex\",\"giftsClaimed\":100}],\"dependants\":[{}]}",
                PersonalTaxElections.class);
        var person = given.getPeople().getFirst();
        assertThat(person.findGiftsClaimed()).isPresent();
        assertThat(person.findNetCapitalLossesClaimed()).isEmpty();
        assertThat(person.findT1032()).isEmpty();
        assertThat(given.getDependants().getFirst().findClaims()).isEmpty();
        assertThat(mapper.readValue(mapper.writeValueAsString(given), PersonalTaxElections.class))
                .isEqualTo(given);
    }
}
