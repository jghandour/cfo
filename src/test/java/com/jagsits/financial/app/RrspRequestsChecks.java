package com.jagsits.financial.app;

import com.jagsits.financial.personal.registered.RrspCalculator;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Each person's RRSP request from a plan (RrspRequests, what the RRSP page fills from the plan) is one the
 * calculator takes, and the room it gives before the year's contributions (A + R − C less the contributions carried in,
 * unfloored as the unused RRSP deduction room is, s. 146(1): T4040 Chart 3 line 44 less line 45) is the projection's
 * opening room for the first year: the mapping against the projector's own use of the calculator.
 */
final class RrspRequestsChecks implements WithAssertions {

    @Autowired
    RrspCalculator calculator;

    void theMappedRequestGivesTheProjectionsOpeningRoom(PlanCase plan) {
        var request = plan.request();
        var first = plan.projectionTree().path("years").path(0);
        var differences = new ArrayList<String>();
        for (var person : request.getTaxpayers()) {
            var rrsp = Objects.requireNonNull(plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                            .personId(person.getId())
                            .build())
                    .rrsp());
            var response = calculator.calculate(rrsp);
            var room = response.deductionLimit().openingRoom().amount().setScale(2, RoundingMode.HALF_UP);
            var projected = first.path("household")
                    .path("contributionRoom")
                    .path(person.getId().value())
                    .path("nominal")
                    .path("rrsp")
                    .path("opening");
            var expected = projected.isMissingNode() ? BigDecimal.ZERO : projected.decimalValue();
            if (room.compareTo(expected) != 0) {
                differences.add(person.getId().value() + ": the calculator " + room + ", the projection " + expected);
            }
        }
        assertThat(differences).isEmpty();
    }

    /** The person's HBP and LLP periods reach the mapped request as the plan gives them. */
    void theMappedRequestCarriesTheRepaymentPlans(PlanCase plan) {
        var request = plan.request();
        for (var person : request.getTaxpayers()) {
            var rrsp = Objects.requireNonNull(plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                            .personId(person.getId())
                            .build())
                    .rrsp());
            var opening = person.getOpening();
            assertThat(rrsp.findHomeBuyersPlan()
                            .map(p -> p.getEligibleAmountsReceived()
                                    .minus(p.getRepaymentsDesignated())
                                    .minus(p.getAmountsIncluded())))
                    .isEqualTo(opening.findHomeBuyersPlan()
                            .map(p -> p.getEligibleAmountsReceived()
                                    .minus(p.getRepaymentsDesignated())
                                    .minus(p.getAmountsIncluded())));
            assertThat(rrsp.findHomeBuyersPlan().map(p -> p.getCompletionDate()))
                    .isEqualTo(opening.findHomeBuyersPlan().map(p -> p.getCompletionDate()));
            assertThat(rrsp.findLifelongLearningPlan().map(p -> p.getParticipationPeriodStart()))
                    .isEqualTo(opening.findLifelongLearningPlan().map(p -> p.getParticipationPeriodStart()));
            assertThat(rrsp.findLifelongLearningPlan().map(p -> p.getQualifyingStudentYears()))
                    .isEqualTo(opening.findLifelongLearningPlan().map(p -> p.getQualifyingStudentYears()));
        }
    }
}
