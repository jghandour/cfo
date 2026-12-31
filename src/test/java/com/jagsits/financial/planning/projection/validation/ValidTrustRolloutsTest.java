package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.personal.attribution.CorporateAttributionBeanConfig;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.ConstraintValidatorContext;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Verifies {@link ValidTrustRollouts} bars s. 107(2) rollouts to spouses and minor taxpayers (ITA s. 74.5(5)) when
 * {@code designatedPersonsExcluded} is set.
 */
class ValidTrustRolloutsTest implements WithAssertions {

    private final ValidTrustRollouts.Validator validator = new ValidTrustRollouts.Validator(
            CorporateAttributionBeanConfig.corporateAttributionRules(ReferenceDataTestUtils.of())
                    .file());

    @Test
    void rejectsRolloutToSpouseWhenDesignatedPersonsExcluded() {
        var request = Json.mapper().readValue(SPOUSE_ROLLOUT_PLAN, ProjectionRequest.class);
        assertThat(validator.isValid(request, mockContext())).isFalse();
    }

    @Test
    void rejectsRolloutToMinorTaxpayerWhenDesignatedPersonsExcluded() {
        var request = Json.mapper().readValue(MINOR_TAXPAYER_ROLLOUT_PLAN, ProjectionRequest.class);
        assertThat(validator.isValid(request, mockContext())).isFalse();
    }

    private static ConstraintValidatorContext mockContext() {
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);
        Mockito.when(ctx.getDefaultConstraintMessageTemplate())
                .thenReturn("must be a beneficiary with a capital interest");
        return ctx;
    }

    private static final String SPOUSE_ROLLOUT_PLAN = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1980-01-01",
                 "retirementDate": "2045-01-01", "lifeExpectancy": 85},
                {"_type": "TAXPAYER", "id": "sam", "name": "Sam", "birthDate": "1982-01-01",
                 "retirementDate": "2047-01-01", "lifeExpectancy": 85}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
              "budget": {"ageBasisPersonId": "alex"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "alex", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "trusts": [
                {"id": "ft", "name": "Family Trust", "created": "2020-01-01",
                 "designatedPersonsExcluded": true,
                 "beneficiaries": [{"beneficiaryId": "sam"}],
                 "rollout": {
                   "date": "2026-06-01",
                   "distributions": [{"personId": "sam", "share": 1}]
                 }}
              ]
            }
            """;

    private static final String MINOR_TAXPAYER_ROLLOUT_PLAN = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1980-01-01",
                 "retirementDate": "2045-01-01", "lifeExpectancy": 85},
                {"_type": "TAXPAYER", "id": "minor", "name": "Minor", "birthDate": "2012-01-01",
                 "retirementDate": "2077-01-01", "lifeExpectancy": 85}
              ],
              "relationships": [{"_type": "PARENT", "parentId": "alex", "childId": "minor"}],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
              "budget": {"ageBasisPersonId": "alex"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "alex", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "trusts": [
                {"id": "ft", "name": "Family Trust", "created": "2020-01-01",
                 "designatedPersonsExcluded": true,
                 "beneficiaries": [{"beneficiaryId": "minor"}],
                 "rollout": {
                   "date": "2026-06-01",
                   "distributions": [{"personId": "minor", "share": 1}]
                 }}
              ]
            }
            """;
}
