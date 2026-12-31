package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.request;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * What ITA s. 125(3.2) refuses of a corporation's assignments of its business limit (T2 page 5), each refusal a request
 * earns given: an amount past (c)'s A − B as line 505 takes it, and a total past the limit with a row past its own A − B.
 */
class BusinessLimitAssignmentsTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId SERVCO = CorporationId.of("servco");
    private static final CorporationId OTHERCO = CorporationId.of("otherco");

    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();
    private final JsonMapper mapper = Json.mapper();

    /**
     * OpCo paid ServCo (outside the request, its year 2026's) $32,100, all of it for services provided directly, none
     * deducted against its own specified income: (c)'s A − B is $32,100. Line 505 is filed in dollars, so a typed
     * $32,100.01 is taken as the form writes it, $32,100, half up (docs/api.md, Errors and warnings), and is within A − B:
     * answered; $32,100.50 is taken as $32,101, a dollar past it: refused. Built in Java, the amount is the one given:
     * $32,100.01 is refused.
     */
    @Test
    void anAmountPastAMinusBIsRefusedAsLine505TakesIt() {
        assertThat(refused(read(json("32100.01")))).isEmpty();
        assertThat(getRequired(
                                read(json("32100.01"))
                                        .getCorporations()
                                        .getFirst()
                                        .getBusinessLimitAssignments(),
                                SERVCO)
                        .getAmount())
                .isEqualTo(Money.of(32_100));
        assertThat(refused(read(json("32100.50"))))
                .extracting(ValidationError::field)
                .containsExactly("corporations[0].businessLimitAssignments[servco].amount");
        assertThat(refused(request(row("32100", "32100.01"))))
                .extracting(ValidationError::field)
                .containsExactly("corporations[0].businessLimitAssignments[servco].amount");
        assertThat(refused(request(row("32100", "32100")))).isEmpty();
    }

    /**
     * OpCo alone has $500,000 of business limit under s. 125(2). It assigns $499,000 to ServCo on $499,000 paid
     * directly (within A − B) and $2,000 to OtherCo on $1,000 paid directly ($1,000 past its A − B): line 515 is
     * $501,000, past the $500,000. Both refusals: the total's, on the map, and OtherCo's row's under (c).
     */
    @Test
    void aTotalPastTheLimitAndARowPastItsOwnAMinusBAreBothRefused() {
        var opco = corporation()
                .businessLimitAssignments(Map.of(
                        SERVCO, assignment("499000", "499000"),
                        OTHERCO, assignment("1000", "2000")))
                .build();

        assertThat(refused(request(opco)))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder(
                        "corporations[0].businessLimitAssignments",
                        "corporations[0].businessLimitAssignments[otherco].amount");
    }

    private static CorporateTaxYear row(String paid, String amount) {
        return corporation()
                .businessLimitAssignments(Map.of(SERVCO, assignment(paid, amount)))
                .build();
    }

    private static CorporateTaxYear.CorporateTaxYearBuilder corporation() {
        return CorporateTaxYear.builder().id(OPCO).name("OpCo").activeBusinessIncome(Money.of(600_000));
    }

    private static BusinessLimitAssignment assignment(String paid, String amount) {
        return BusinessLimitAssignment.builder()
                .incomePaid(Money.of(paid))
                .incomeProvidedDirectly(Money.of(paid))
                .amount(Money.of(amount))
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .build();
    }

    private static String json(String amount) {
        return """
                {"year": 2026, "corporations": [{"id": "opco", "name": "OpCo", "activeBusinessIncome": 600000,
                  "businessLimitAssignments": {"servco": {"incomePaid": 32100, "incomeProvidedDirectly": 32100,
                    "amount": %s, "taxYearStart": "2026-01-01", "taxYearEnd": "2026-12-31"}}}]}
                """.formatted(amount);
    }

    private CorporateTaxRequest read(String json) {
        return mapper.readValue(json, CorporateTaxRequest.class);
    }

    private List<ValidationError> refused(CorporateTaxRequest request) {
        try {
            normalizer.normalize(request);
            return List.of();
        } catch (InvalidRequestException e) {
            return List.copyOf(e.getErrors());
        }
    }
}
