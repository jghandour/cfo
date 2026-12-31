package com.jagsits.financial.personal.benefit.cpp;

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
import org.jspecify.annotations.Nullable;

/**
 * Each of the survivor's own post-retirement disability benefits is paid to a beneficiary of a retirement pension (s.
 * 44(1)(h)): from no earlier than its first payment, nor than the first month one can be payable for (s. 59.2,
 * 70.01), and after the one before's last; to a last payment no earlier than its first and no later than the month they
 * reach 65 (s. 70.02(b), s. 2(2): the month after the birthday's). Reported on each field.
 */
@Documented
@Constraint(validatedBy = ValidSurvivorPostRetirementDisabilityBenefits.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidSurvivorPostRetirementDisabilityBenefits {

    String message() default "must not be before {month}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator
            implements ConstraintValidator<ValidSurvivorPostRetirementDisabilityBenefits, CppCalculator.Survivor> {

        private static final String LIST = "postRetirementDisabilityBenefits";

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.Survivor survivor, ConstraintValidatorContext context) {
            if (survivor == null || survivor.getPostRetirementDisabilityBenefits() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            YearMonth reaches65 = survivor.getBirthDate() == null
                    ? null
                    : rules.firstPaymentAt(survivor.getBirthDate(), rules.standardAge());
            var own = survivor.findRetirementPension().orElse(null);
            YearMonth previous = null;
            var benefits = survivor.getPostRetirementDisabilityBenefits();
            for (int i = 0; i < benefits.size(); i++) {
                var benefit = benefits.get(i);
                if (benefit == null) {
                    continue;
                }
                YearMonth first = benefit.getFirstPayment();
                YearMonth last = benefit.getLastPayment();
                if (first != null && own == null) {
                    report("must not be given without a retirementPension", null, i, "firstPayment", context);
                    valid = false;
                } else if (own != null) {
                    valid &= notBefore(first, own.getFirstPayment(), i, "firstPayment", context);
                }
                valid &= notBefore(first, rules.postRetirementDisabilityBenefitFrom(), i, "firstPayment", context);
                valid &= notBefore(first, previous == null ? null : previous.plusMonths(1), i, "firstPayment", context);
                valid &= notBefore(last, first, i, "lastPayment", context);
                if (last != null && reaches65 != null && last.isAfter(reaches65)) {
                    report("must not be after {month}", reaches65, i, "lastPayment", context);
                    valid = false;
                }
                previous = last;
            }
            return valid;
        }

        private static boolean notBefore(
                @Nullable YearMonth month,
                @Nullable YearMonth earliest,
                int index,
                String field,
                ConstraintValidatorContext context) {
            if (month == null || earliest == null || !month.isBefore(earliest)) {
                return true;
            }
            report("must not be before {month}", earliest, index, field, context);
            return false;
        }

        private static void report(
                String template,
                @Nullable YearMonth month,
                int index,
                String field,
                ConstraintValidatorContext context) {
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            if (month != null) {
                hibernate.addMessageParameter("month", month);
            }
            hibernate
                    .buildConstraintViolationWithTemplate(template)
                    .addPropertyNode(LIST)
                    .addPropertyNode(field)
                    .inIterable()
                    .atIndex(index)
                    .addConstraintViolation();
        }
    }
}
