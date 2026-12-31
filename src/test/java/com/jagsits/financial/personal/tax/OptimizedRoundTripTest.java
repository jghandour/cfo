package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.tax.specification.PersonalTaxRequestsEngine;
import org.assertj.core.api.WithAssertions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the calculator files given the elections it chose is what it filed choosing them: {@code
 * calculate(optimized(r).request())}, the pure path, is {@code optimized(r).result()} and {@code calculate(r)}, over
 * the comparison's households (docs/testing.md, Reference models), compared as {@link #filed}; and the elections
 * written in, given back, are written in again as they are.
 */
class OptimizedRoundTripTest implements WithAssertions {

    private static final PersonalTaxCalculator CALCULATOR =
            SpecificationContextEngine.context().getBean(PersonalTaxCalculator.class);

    private static final JsonMapper JSON = Json.mapper();

    private static final PersonalTaxNormalizer NORMALIZER =
            SpecificationContextEngine.context().getBean(PersonalTaxNormalizer.class);

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxRequest> requests() {
        return PersonalTaxRequestsEngine.requests();
    }

    @Property(tries = Tries.NORMAL, edgeCases = false)
    void givenItsElectionsTheRequestFilesTheSame(@ForAll("requests") PersonalTaxRequest generated) {
        PersonalTaxRequest request;
        try {
            request = NORMALIZER.normalize(generated);
        } catch (InvalidRequestException refused) {
            return;
        }
        try {
            var optimized = CALCULATOR.optimized(request);
            var filed = filed(optimized.result());
            var pure = CALCULATOR.calculate(optimized.request());
            assertThat(filed(pure)).isEqualTo(filed);
            // Every figure, those the API leaves out too: where nothing was chosen, the result is the choosing run's.
            pure.people()
                    .forEach((id, person) -> assertThat(optimized
                                    .result()
                                    .people()
                                    .get(id)
                                    .tax()
                                    .withMarginalRate(person.tax().marginalRate()))
                            .isEqualTo(person.tax()));
            assertThat(filed(CALCULATOR.calculate(request))).isEqualTo(filed);
            var written = optimized.request().request();
            assertThat(CALCULATOR.optimized(written).request().request()).isEqualTo(written);
        } catch (InvalidRequestException refused) {
            assertThatThrownBy(() -> CALCULATOR.calculate(request)).isInstanceOf(InvalidRequestException.class);
        }
    }

    /**
     * The response as the API returns it, without what it says of how its elections were chosen: the elections
     * reported (the ones the request left out), the pension split search's convergence warnings (the search is the
     * choosing run's) and each return's marginal rate (the return worked a hundred dollars richer, its elections held
     * where given, chosen again where not).
     */
    static JsonNode filed(PersonalTaxResponse response) {
        var json = (ObjectNode) JSON.valueToTree(response);
        json.get("people").forEach(person -> {
            ((ObjectNode) person).remove("elections");
            ((ObjectNode) person.get("tax")).remove("marginalRate");
        });
        var warnings = json.get("warnings");
        if (warnings != null) {
            var kept = json.arrayNode();
            warnings.forEach(w -> {
                if (!w.get("code").asString().startsWith("PENSION_SPLIT")) {
                    kept.add(w);
                }
            });
            json.set("warnings", kept);
        }
        return json;
    }
}
