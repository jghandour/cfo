package com.jagsits.financial.app;

import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisNormalizer;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * Each person's GIS request from a plan (GisRequests, what the GIS page fills from the plan): one the
 * calculator takes, at the plan's start month, with their OAS residence and the plan's
 * inflation, a spouse as the plan has them then (receiving the pension from its first month; else one of 60 to 64 for
 * the Allowance) and the incomes left to the page; the projection asks the calculator the same way (GisSchedule).
 */
final class GisRequestsChecks implements WithAssertions {

    @Autowired
    GisCalculator calculator;

    @Autowired
    GisNormalizer normalizer;

    void theMappedRequestIsThePlans(PlanCase plan) {
        var request = plan.request();
        var raw = plan.raw();
        var differences = new ArrayList<String>();
        var start = raw.has("startDate")
                ? YearMonth.parse(raw.get("startDate").asString().substring(0, 7))
                : null;
        for (var person : request.getTaxpayers()) {
            var gis = Objects.requireNonNull(plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                            .personId(person.getId())
                            .build())
                    .gis());
            var normalized = normalizer.normalize(gis);
            var month = normalized.getMonth();
            if (start != null && !month.equals(start)) {
                differences.add(person.getId().value() + ": month " + month + ", the plan starts " + start);
            }
            var given = raw.path("people")
                    .valueStream()
                    .filter(p -> p.path("id").asString().equals(person.getId().value()))
                    .findFirst()
                    .map(p -> p.path("oas").path("residencyYears"))
                    .filter(JsonNode::isNumber);
            if (given.isPresent()
                    && given.get().asInt() != normalized.findResidencyYears().orElse(-1)) {
                differences.add(person.getId().value() + ": residence " + normalized.findResidencyYears());
            }
            var inflation = raw.path("assumptions").path("inflationRate");
            if (inflation.isNumber()
                    && normalized.getInflationRate().value().compareTo(inflation.decimalValue()) != 0) {
                differences.add(person.getId().value() + ": inflation " + normalized.getInflationRate());
            }
            if (normalized.getIncome().isPositive()
                    || normalized.getSpouseIncome().isPositive()
                    || (normalized.getApplicant() == GisRequest.Applicant.SURVIVOR
                            && normalized.getSpouse() != GisRequest.Spouse.NONE)) {
                differences.add(person.getId().value() + ": incomes or a survivor's spouse " + normalized);
            }
            assertThat(calculator.calculate(normalized).months()).hasSize(12);
        }
        assertThat(differences).isEmpty();
    }
}
