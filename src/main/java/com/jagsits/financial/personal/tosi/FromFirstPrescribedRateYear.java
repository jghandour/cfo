package com.jagsits.financial.personal.tosi;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The year is one CRA's stored prescribed rates cover (Reg. 4301(c); s. 120.4(1) "safe harbour capital return"), and a
 * deceased spouse who contributed property in support of a business died on or after the first prescribed rate stored
 * (s. 120.4(1.1)(c)(ii) reads their last taxation year's rate).
 */
@Documented
@Constraint(validatedBy = FromFirstPrescribedRateYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface FromFirstPrescribedRateYear {

    String message() default "must be on or after the first prescribed rate stored";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<FromFirstPrescribedRateYear, TosiRequest> {

        private final Undated<PrescribedRates> rates;

        @Override
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(c)", name = "Spouse's excluded amounts")
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable TosiRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var violations = new Violations(context);
            LocalDate firstDay = rates.file().firstDay();
            Year firstYear = Year.from(firstDay);
            Year year = request.getYear();
            if (year != null && year.isBefore(firstYear)) {
                violations
                        .parameter("firstYear", firstYear)
                        .at(
                                "must be {firstYear} or later: the prescribed rates CRA publishes start then"
                                        + " (s. 120.4(1))",
                                "year");
            }
            var deceased = request.findDeceasedSpouse().orElse(null);
            if (deceased != null && hasContributions(deceased)) {
                var death = deceased.findDeathDate().orElse(null);
                if (death != null && death.isBefore(firstDay)) {
                    violations
                            .parameter("firstDay", firstDay)
                            .at(
                                    "must be on or after {firstDay}: the prescribed rates CRA publishes start then"
                                            + " (s. 120.4(1))",
                                    "deceasedSpouse",
                                    "deathDate");
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean hasContributions(TosiRequest.Individual individual) {
            var holdings = individual.getHoldings();
            if (holdings == null) {
                return false;
            }
            for (var holding : holdings) {
                if (holding != null
                        && holding.getContributions() != null
                        && !holding.getContributions().isEmpty()) {
                    return true;
                }
            }
            return false;
        }
    }
}
