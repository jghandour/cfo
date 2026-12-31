package com.jagsits.financial.personal.tosi;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Each contribution's days in the year ("safe harbour capital return"'s D over E, ITA s. 120.4(1)) is no more than the
 * applicable year's days (365, or 366 in a leap year).
 */
@Documented
@Constraint(validatedBy = ContributionDays.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ContributionDays {

    String message() default "must not exceed the days in the year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ContributionDays, TosiRequest> {

        @Override
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TosiRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getYear() == null) {
                return true;
            }
            var violations = new Violations(context);
            Year year = request.getYear();
            check(violations, request.getIndividual(), year, List.of("individual"));
            check(violations, request.findSpouse().orElse(null), year, List.of("spouse"));
            var others = request.getOtherSpouses();
            for (int i = 0; others != null && i < others.size(); i++) {
                check(violations, others.get(i), year, List.of("otherSpouses", i));
            }
            request.findDeceasedSpouse()
                    .ifPresent(deceased -> check(
                            violations,
                            deceased,
                            deceased.findDeathDate().map(Year::from).orElse(year),
                            List.of("deceasedSpouse")));
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void check(
                Violations violations, TosiRequest.@Nullable Individual individual, Year year, List<Object> prefix) {
            if (individual == null || individual.getHoldings() == null) {
                return;
            }
            int days = year.length();
            var holdings = individual.getHoldings();
            for (int h = 0; h < holdings.size(); h++) {
                var holding = holdings.get(h);
                if (holding == null || holding.getContributions() == null) {
                    continue;
                }
                var contributions = holding.getContributions();
                for (int c = 0; c < contributions.size(); c++) {
                    var contribution = contributions.get(c);
                    if (contribution != null && contribution.getDaysUsed() > days) {
                        var path = new ArrayList<>(prefix);
                        path.addAll(List.of("holdings", h, "contributions", c, "daysUsed"));
                        violations.at(violations.defaultMessage(), path.toArray());
                    }
                }
            }
        }
    }
}
