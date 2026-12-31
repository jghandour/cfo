package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;

/**
 * Where s. 186(4)(b) decides whether the corporation is connected with a payer (it holds more than 10% of the payer's
 * voting shares without controlling it), each class of the payer's shareholdings gives its fair market value per share:
 * (b)(ii) compares the value of the shares it owns with that of all the payer's issued shares, so a value left out is
 * refused on the class (one of nil stands). The payer's shareholdings are a dividend received's, or a subsidiary's it
 * winds up with (its wind-up's dividends are received from it). Elsewhere the connection reads no value, and none is
 * asked.
 */
@Documented
@Constraint(validatedBy = ConnectionValuesGiven.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ConnectionValuesGiven {

    String message() default
            "must be given: s. 186(4)(b) compares the fair market value of the payer's shares the corporation owns with"
                    + " that of all its issued shares";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ConnectionValuesGiven, CorporateTaxYear> {

        @Override
        @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxYear c, ConstraintValidatorContext context) {
            if (c == null || c.getId() == null || !ReceivedWithinWhatThePayerPaid.Validator.wellFormed(c)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var dividends = c.getDividendsReceived();
            for (int i = 0; dividends != null && i < dividends.size(); i++) {
                var dividend = dividends.get(i);
                var held = dividend == null
                        ? null
                        : dividend.findPayerShareholdings().orElse(null);
                if (held != null) {
                    refuseValuesLeftOut(c, held, violations, context, "dividendsReceived", i, "payerShareholdings");
                }
            }
            var subsidiaries = c.findWindUp().map(WindUpYear::getSubsidiaries).orElse(null);
            for (int j = 0; subsidiaries != null && j < subsidiaries.size(); j++) {
                var subsidiary = subsidiaries.get(j);
                var held = subsidiary == null
                        ? null
                        : subsidiary.findShareholdings().orElse(null);
                if (held != null) {
                    refuseValuesLeftOut(c, held, violations, context, "windUp", "subsidiaries", j, "shareholdings");
                }
            }
            return violations.none();
        }

        /** Each class without its fair market value, where (b) decides by the shareholdings given. */
        private static void refuseValuesLeftOut(
                CorporateTaxYear c,
                Shareholdings held,
                Violations violations,
                ConstraintValidatorContext context,
                Object... path) {
            if (!ReceivedWithinWhatThePayerPaid.Validator.wellFormed(held) || !c.connectionReadsValues(held)) {
                return;
            }
            var classes = held.getShareClasses();
            for (int k = 0; k < classes.size(); k++) {
                if (classes.get(k).findFairMarketValuePerShare().isEmpty()) {
                    var at = new ArrayList<>(List.of(path));
                    at.addAll(List.of("shareClasses", k, "fairMarketValuePerShare"));
                    violations.at(context.getDefaultConstraintMessageTemplate(), at.toArray());
                }
            }
        }
    }
}
