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
 * Each of the survivor's own disability pensions is paid after the month deemed (s. 69), to a last payment no earlier
 * than its first, no later than the month they reach 65 (s. 70(1)(c): the birthday's, as the calculator's own) and
 * before their retirement pension's first (s. 70(1)(b)), and after the one before's last. Reported on each field.
 */
@Documented
@Constraint(validatedBy = ValidSurvivorDisabilityPensions.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidSurvivorDisabilityPensions {

    String message() default "must be after {month}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidSurvivorDisabilityPensions, CppCalculator.Survivor> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.Survivor survivor, ConstraintValidatorContext context) {
            if (survivor == null || survivor.getDisabilityPensions() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            YearMonth reaches65 = survivor.getBirthDate() == null
                    ? null
                    : YearMonth.from(survivor.getBirthDate().plusYears(rules.standardAge()));
            YearMonth retirement = survivor.findRetirementPension()
                    .map(CppCalculator.RetirementPension::getFirstPayment)
                    .orElse(null);
            YearMonth previous = null;
            var pensions = survivor.getDisabilityPensions();
            for (int i = 0; i < pensions.size(); i++) {
                var pension = pensions.get(i);
                if (pension == null) {
                    continue;
                }
                YearMonth first = pension.getFirstPayment();
                YearMonth last = pension.getLastPayment();
                valid &= after(first, pension.getDeemed(), i, "firstPayment", context);
                valid &= after(first, previous, i, "firstPayment", context);
                valid &= after(last, first == null ? null : first.minusMonths(1), i, "lastPayment", context);
                valid &= notAfter(last, reaches65, i, context);
                valid &= notAfter(last, retirement == null ? null : retirement.minusMonths(1), i, context);
                previous = last;
            }
            return valid;
        }

        private static boolean after(
                @Nullable YearMonth month,
                @Nullable YearMonth than,
                int index,
                String field,
                ConstraintValidatorContext context) {
            if (month == null || than == null || month.isAfter(than)) {
                return true;
            }
            report("must be after {month}", than, index, field, context);
            return false;
        }

        private static boolean notAfter(
                @Nullable YearMonth month, @Nullable YearMonth latest, int index, ConstraintValidatorContext context) {
            if (month == null || latest == null || !month.isAfter(latest)) {
                return true;
            }
            report("must not be after {month}", latest, index, "lastPayment", context);
            return false;
        }

        private static void report(
                String template, YearMonth month, int index, String field, ConstraintValidatorContext context) {
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("month", month)
                    .buildConstraintViolationWithTemplate(template)
                    .addPropertyNode("disabilityPensions")
                    .addPropertyNode(field)
                    .inIterable()
                    .atIndex(index)
                    .addConstraintViolation();
        }
    }
}
