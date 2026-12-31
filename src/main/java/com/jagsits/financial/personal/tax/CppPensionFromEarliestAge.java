package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.personal.benefit.cpp.CppRules;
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
 * A retirement pension is first paid for no month before the one its earliest age is reached in (CPP Act s. 67(3.1)(a),
 * (2)(a); reached at the beginning of the month after the birthday's, s. 2(2)), as the CPP calculator's firstPayment
 * ({@link CppRules#firstPaymentAt}), where a birthDate gives it. The Act sets no latest: from 70 it is payable from the
 * eleventh month before the application ((3.1)(c)), or for the 12 months from 70 where the application is waived
 * ((3.2)), so a later month is the law's. Reported on cppRetirementPensionFirstPayment.
 */
@Documented
@Constraint(validatedBy = CppPensionFromEarliestAge.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CppPensionFromEarliestAge {

    String message() default "must not be before {earliest}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<CppPensionFromEarliestAge, PersonalTaxRequest.Taxpayer> {

        private final CppRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null || person.getBirthDate() == null) {
                return true;
            }
            var firstPayment = person.findCppRetirementPensionFirstPayment();
            YearMonth earliest = rules.firstPaymentAt(person.getBirthDate(), rules.earliestAge());
            if (firstPayment.isEmpty() || !firstPayment.get().isBefore(earliest)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("earliest", earliest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("cppRetirementPensionFirstPayment")
                    .addConstraintViolation();
            return false;
        }
    }
}
