package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.YearMonth;

class DefaultChildBenefitNormalizer extends ValidatingNormalizer<ChildBenefitRequest>
        implements ChildBenefitNormalizer {

    private final Clock clock;

    DefaultChildBenefitNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    /**
     * The benefit year, whose base year the marital status changes are after, and each child's defaults
     * ({@code Child.withDefaults}).
     */
    @Override
    @SuppressWarnings("ConstantValue")
    protected ChildBenefitRequest complete(ChildBenefitRequest request) {
        var completed = request.findBenefitYear().isPresent()
                ? request
                : request.withBenefitYear(BenefitYear.of(YearMonth.now(clock)));
        if (completed.getChildren() == null) {
            return completed;
        }
        return completed.toBuilder()
                .children(completed.getChildren().stream()
                        .map(child -> child == null ? child : child.withDefaults())
                        .toList())
                .build();
    }
}
