package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.planning.person.Taxpayer;
import org.jspecify.annotations.Nullable;

/** A person's Home Buyers' Plan and Lifelong Learning Plan at the plan's start, as the RRSP request takes them. */
public final class RepaymentPlanOpenings {

    private RepaymentPlanOpenings() {}

    public static RrspRequest.@Nullable HomeBuyersPlan homeBuyersPlan(Taxpayer.Opening opening) {
        return opening.findHomeBuyersPlan()
                .map(hbp -> RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(hbp.getEligibleAmountsReceived())
                        .repaymentsDesignated(hbp.getRepaymentsDesignated())
                        .amountsIncluded(hbp.getAmountsIncluded())
                        .completionDate(hbp.getCompletionDate())
                        .build())
                .orElse(null);
    }

    public static RrspRequest.@Nullable LifelongLearningPlan lifelongLearningPlan(Taxpayer.Opening opening) {
        return opening.findLifelongLearningPlan()
                .map(llp -> RrspRequest.LifelongLearningPlan.builder()
                        .eligibleAmountsReceived(llp.getEligibleAmountsReceived())
                        .repaymentsDesignated(llp.getRepaymentsDesignated())
                        .amountsIncluded(llp.getAmountsIncluded())
                        .participationPeriodStart(llp.getParticipationPeriodStart())
                        .designatedPerson(
                                llp.getStudent() == Taxpayer.LifelongLearningPlanAtStart.Student.SPOUSE
                                        ? RrspRequest.DesignatedPerson.SPOUSE
                                        : RrspRequest.DesignatedPerson.INDIVIDUAL)
                        .qualifyingStudentYears(llp.getQualifyingStudentYears())
                        .build())
                .orElse(null);
    }
}
