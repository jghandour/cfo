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
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * Of a couple who were qualified relations for some of the base year's months but not all, each residence with rent or
 * property tax says what of it was paid for those months. Reported on the residence's {@code paidWhileRelated}.
 */
@Documented
@Constraint(validatedBy = PaidWhileRelatedGiven.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PaidWhileRelatedGiven {

    String message() default "must not be null: spouses for {months} of the base year's months, not all";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PaidWhileRelatedGiven, SalesTaxCreditsRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(SalesTaxCreditsRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.findBenefitYear().isEmpty()
                    || request.getIndividual() == null
                    || !complete(request.getIndividual())
                    || request.findSpouse().filter(s -> !complete(s)).isPresent()) {
                return true;
            }
            int months = request.baseYearMonthsRelated();
            if (months == 0 || months == 12) {
                return true;
            }
            context.unwrap(HibernateConstraintValidatorContext.class).addMessageParameter("months", months);
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            report(request.getIndividual(), "individual", context, violations);
            report(request.findSpouse().orElseThrow(), "spouse", context, violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean complete(Person person) {
            return person.getBirthDate() != null;
        }

        @SuppressWarnings("ConstantValue")
        private static void report(
                Person person, String property, ConstraintValidatorContext context, Violations violations) {
            if (person.findResidence()
                    .filter(r -> r.getRent() != null
                            && r.getPropertyTax() != null
                            && r.getPayments().isAnyPaid()
                            && r.findPaidWhileRelated().isEmpty())
                    .isEmpty()) {
                return;
            }
            violations.at(context.getDefaultConstraintMessageTemplate(), property, "residence", "paidWhileRelated");
        }
    }
}
