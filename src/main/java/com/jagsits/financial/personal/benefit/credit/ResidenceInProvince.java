package com.jagsits.financial.personal.benefit.credit;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.ProvincialResidence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * A residence's provincial part is the person's province's: another province's credits don't read it. Reported on
 * {@code residence.provincial}.
 */
@Documented
@Constraint(validatedBy = ResidenceInProvince.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ResidenceInProvince {

    String message() default "must be the person's province's, {province}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ResidenceInProvince, Person> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Person person, ConstraintValidatorContext context) {
            if (person == null || person.getProvince() == null) {
                return true;
            }
            var part = person.findResidence().flatMap(Residence::findProvincial);
            if (part.map(ProvincialResidence::province)
                    .filter(province -> province != person.getProvince())
                    .isEmpty()) {
                return true;
            }
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("province", person.getProvince());
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "residence", "provincial");
            return false;
        }
    }
}
