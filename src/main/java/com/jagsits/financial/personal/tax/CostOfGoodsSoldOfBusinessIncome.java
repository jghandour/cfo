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
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * T2125 Part 3D, the cost of goods sold, is filled "If you have business income": a professional's T2125 has none
 * (line 4A is then line 8299). Reported on each Part 3D amount given.
 */
@Documented
@Constraint(validatedBy = CostOfGoodsSoldOfBusinessIncome.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CostOfGoodsSoldOfBusinessIncome {

    String message() default "must be 0 on a PROFESSIONAL T2125: Part 3D is for business income";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CostOfGoodsSoldOfBusinessIncome, PersonalTaxRequest.T2125> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.T2125 form, ConstraintValidatorContext context) {
            if (form == null || form.getType() == null || !form.getType().professional()) {
                return true;
            }
            var part3D = new LinkedHashMap<String, @Nullable Money>();
            part3D.put("openingInventory", form.getOpeningInventory());
            part3D.put("purchases", form.getPurchases());
            part3D.put("directWageCosts", form.getDirectWageCosts());
            part3D.put("subcontracts", form.getSubcontracts());
            part3D.put("otherCosts", form.getOtherCosts());
            part3D.put("closingInventory", form.getClosingInventory());
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            for (Map.Entry<String, @Nullable Money> line : part3D.entrySet()) {
                if (line.getValue() != null && !line.getValue().isZero()) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), line.getKey());
                }
            }
            return violations.none();
        }
    }
}
