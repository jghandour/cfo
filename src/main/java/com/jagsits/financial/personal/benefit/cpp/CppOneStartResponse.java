package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimate;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimateResponse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.DeathResponse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.PostRetirementBenefit;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.RetirementPension;
import java.time.Year;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The pension on one start: its amounts in pay to scheduleUntil, with a death what it leaves (the minimum qualifying
 * period, the death benefit, a survivor's pension), and the post-retirement benefits.
 *
 * @param inPay the pension in pay by month (CppInPay): from its first payment, or January of the year its amounts are
 *     in where that's later, each January to scheduleUntil's year or, paid through the month of death (s. 68, 76.2, as
 *     the post-retirement benefits are), the death's; none for a death before the first payment
 * @param reworked the pension as each division after its start reworks it (s. 46(4), 55.2(9)), in order: its parts
 *     with the division and its factor from the month after, in the dollars of the year the pension's amounts are in
 */
@JsonTypeName("ONE_START")
@With
@Builder(toBuilder = true)
public record CppOneStartResponse(
        Engine engine,
        Year asOfYear,
        CppEstimate pension,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "45(2)", name = "Annual adjustments")
        @Statute(act = Act.CANADA_PENSION_PLAN_REGULATIONS, section = "62", name = "Annual adjustment of benefits")
        NavigableMap<YearMonth, Money> inPay,

        List<CppCalculator.ReworkedRetirementPension> reworked,
        @Nullable DeathResponse death,
        List<PostRetirementBenefit> postRetirementBenefits,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
        NavigableMap<YearMonth, Money> postRetirementBenefitsInPay,

        CppCalculator.@Nullable AssignmentResponse assignment,
        List<CppCalculator.DisabilityBenefit> disabilities,
        List<CppCalculator.ChildBenefit> children,
        List<Warning> warnings)
        implements CppEstimateResponse {

    @Override
    public CppOneStartResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public CppOneStartResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(asOfYear);
        requireNonNull(pension);
        inPay = CppInPay.copyOf(inPay);
        reworked = List.copyOf(reworked);
        postRetirementBenefits = List.copyOf(postRetirementBenefits);
        postRetirementBenefitsInPay = CppInPay.copyOf(postRetirementBenefitsInPay);
        disabilities = List.copyOf(disabilities);
        children = List.copyOf(children);
    }

    public static CppOneStartResponseBuilder builder() {
        return new CppOneStartResponseBuilder()
                .reworked(List.of())
                .inPay(Collections.emptyNavigableMap())
                .postRetirementBenefits(List.of())
                .postRetirementBenefitsInPay(Collections.emptyNavigableMap())
                .disabilities(List.of())
                .children(List.of())
                .warnings(List.of());
    }

    public Optional<DeathResponse> findDeath() {
        return Optional.ofNullable(death);
    }

    public Optional<CppCalculator.AssignmentResponse> findAssignment() {
        return Optional.ofNullable(assignment);
    }

    /**
     * The pension as another's survivor's pension combines it, a survivor's own: its first payment and its parts
     * before the start-age adjustment, in the year they're in, and as reworked since.
     */
    @JsonIgnore
    public RetirementPension retirementPension() {
        return RetirementPension.builder()
                .firstPayment(pension.firstPayment())
                .indexedFrom(pension.indexedFrom())
                .base(pension.base())
                .firstAdditional(pension.firstAdditional())
                .secondAdditional(pension.secondAdditional())
                .adjustmentFactor(pension.adjustmentFactor())
                .reworked(reworked)
                .build();
    }

    /**
     * The disability pensions as another's survivor's pension combines them, a survivor's own (s. 58(6) to (7)).
     */
    @JsonIgnore
    public List<CppCalculator.OwnDisabilityPension> disabilityPensions() {
        return disabilities.stream()
                .<CppCalculator.OwnDisabilityPension>mapMulti((benefit, pensions) -> {
                    switch (benefit) {
                        case CppCalculator.DisabilityPension p ->
                            pensions.accept(CppCalculator.OwnDisabilityPension.builder()
                                    .deemed(p.deemed())
                                    .firstPayment(p.firstPayment())
                                    .lastPayment(p.lastPayment())
                                    .flatRate(p.flatRate())
                                    .base(p.base())
                                    .firstAdditional(p.firstAdditional())
                                    .secondAdditional(p.secondAdditional())
                                    .build());
                        case CppCalculator.PostRetirementDisabilityBenefit _, CppCalculator.NoDisabilityBenefit _ -> {}
                    }
                })
                .toList();
    }
}
