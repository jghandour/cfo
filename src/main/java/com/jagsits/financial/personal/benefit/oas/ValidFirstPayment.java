package com.jagsits.financial.personal.benefit.oas;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * ONE_START's first payment is not before the month after the 65th birthday's: payment begins the month after approval
 * (OAS Act s. 8(1)), effective at the earliest the day the applicant attains 65 (s. 8(2)(b)). The Act sets no latest;
 * a start past 70 earns no more (s. 7.1(4)(b)). Reported on starts.firstPayment.
 */
@Documented
@Constraint(validatedBy = ValidFirstPayment.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidFirstPayment {

    String message() default "must not be before {earliest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidFirstPayment, OasEstimateRequest> {

        private final OasRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OasEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getBirthDate() == null) {
                return true;
            }
            YearMonth firstPayment = request.getStarts() == null
                    ? null
                    : request.getStarts().findFirstPayment().orElse(null);
            if (firstPayment == null) {
                return true;
            }
            var year = rules.referenceYear();
            YearMonth earliest = YearMonth.from(request.getBirthDate().plusYears(rules.earliestAge(year)))
                    .plusMonths(1);
            if (!firstPayment.isBefore(earliest)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("starts")
                    .addPropertyNode("firstPayment")
                    .addConstraintViolation();
            return false;
        }
    }
}
