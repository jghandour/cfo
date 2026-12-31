package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A U.S. state's tax on the U.S. social security benefits and the portion of them it was imposed on go together (s.
 * 126(6)(c)), the portion at most the benefits. Reported on the field at fault.
 */
@Documented
@Constraint(validatedBy = StateTaxWithUsSocialSecurity.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface StateTaxWithUsSocialSecurity {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<StateTaxWithUsSocialSecurity, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null) {
                return true;
            }
            Money tax = person.getUsSocialSecurityStateTaxPaid();
            Money taxed = person.getUsSocialSecurityBenefitsStateTaxed();
            Money benefits = person.getUsSocialSecurityBenefits();
            if (tax == null || taxed == null || benefits == null) {
                return true;
            }
            if (taxed.isGreaterThan(benefits)) {
                return refused(
                        context, "usSocialSecurityBenefitsStateTaxed", "must be at most usSocialSecurityBenefits");
            }
            if (tax.isPositive() && !taxed.isPositive()) {
                return refused(
                        context,
                        "usSocialSecurityBenefitsStateTaxed",
                        "must be given with usSocialSecurityStateTaxPaid: the portion of the benefits it was imposed on");
            }
            if (!tax.isPositive() && taxed.isPositive()) {
                return refused(
                        context,
                        "usSocialSecurityStateTaxPaid",
                        "must be given with usSocialSecurityBenefitsStateTaxed: the state's tax on that portion");
            }
            return true;
        }

        private static boolean refused(ConstraintValidatorContext context, String field, String message) {
            new Violations(context).at(message, field);
            return false;
        }
    }
}
