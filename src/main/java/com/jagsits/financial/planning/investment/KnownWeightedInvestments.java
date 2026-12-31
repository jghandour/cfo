package com.jagsits.financial.planning.investment;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.InvestmentId;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/** Reported on its id, e.g. "trading.weights[1].investmentId". */
@Documented
@Constraint(validatedBy = KnownWeightedInvestments.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownWeightedInvestments {

    String message() default "must be one of the account's investments: {id}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownWeightedInvestments, ListedHoldings> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ListedHoldings holdings, ConstraintValidatorContext context) {
            if (holdings == null || holdings.getTrading() == null || holdings.getInvestments() == null) {
                return true;
            }
            List<TargetWeightsTrading.Weight> weights = switch (holdings.getTrading()) {
                case TargetWeightsTrading targets -> targets.getWeights() == null ? List.of() : targets.getWeights();
                case ByValueTrading _, LeastGainFirstTrading _, MostGainFirstTrading _ -> List.of();
            };
            Set<InvestmentId> investments = new HashSet<>();
            holdings.getInvestments().forEach(i -> investments.add(i.getId()));
            context.disableDefaultConstraintViolation();
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            Set<InvestmentId> weighted = new HashSet<>();
            boolean valid = true;
            for (int i = 0; i < weights.size(); i++) {
                var id = weights.get(i) == null ? null : weights.get(i).getInvestmentId();
                if (id == null) {
                    continue;
                }
                String problem = !investments.contains(id)
                        ? context.getDefaultConstraintMessageTemplate()
                        : !weighted.add(id) ? "investment {id} is weighted twice" : null;
                if (problem != null) {
                    valid = false;
                    hibernate
                            .addMessageParameter("id", id)
                            .buildConstraintViolationWithTemplate(problem)
                            .addPropertyNode("trading")
                            .addPropertyNode("weights")
                            .addPropertyNode("investmentId")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                }
            }
            return valid;
        }
    }
}
