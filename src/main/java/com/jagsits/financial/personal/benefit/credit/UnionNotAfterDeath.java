package com.jagsits.financial.personal.benefit.credit;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The couple's union isn't after either one's death. Reported on cohabitingFrom, once for each. */
@Documented
@Constraint(validatedBy = UnionNotAfterDeath.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface UnionNotAfterDeath {

    String message() default "must not be after individual.died";

    String spouseMessage() default "must not be after spouse.died";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<UnionNotAfterDeath, SalesTaxCreditsRequest> {

        private String individual = "";
        private String spouse = "";

        @Override
        public void initialize(UnionNotAfterDeath constraint) {
            individual = constraint.message();
            spouse = constraint.spouseMessage();
        }

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(SalesTaxCreditsRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var union = request.findCohabitingFrom();
            boolean afterIndividual = union.filter(from -> diedBefore(request.getIndividual(), from))
                    .isPresent();
            boolean afterSpouse = union.filter(
                            from -> diedBefore(request.findSpouse().orElse(null), from))
                    .isPresent();
            if (!afterIndividual && !afterSpouse) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (afterIndividual) {
                violations.at(individual, "cohabitingFrom");
            }
            if (afterSpouse) {
                violations.at(spouse, "cohabitingFrom");
            }
            return violations.none();
        }

        private static boolean diedBefore(@Nullable Person person, LocalDate union) {
            return person != null && person.findDied().filter(union::isAfter).isPresent();
        }
    }
}
