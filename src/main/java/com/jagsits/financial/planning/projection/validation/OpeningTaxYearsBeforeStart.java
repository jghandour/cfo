package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.projection.ProjectionRequest;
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
 * A corporation's opening holds the taxation years before its first in the plan, its taxation year that includes the
 * start ({@link Corporation#taxYearContaining}): as the corporate tax calculator checks them
 * ({@link Opening#checkYearsBefore}).
 */
@Documented
@Constraint(validatedBy = OpeningTaxYearsBeforeStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OpeningTaxYearsBeforeStart {

    String message() default "must be a taxation year before the plan's first";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OpeningTaxYearsBeforeStart, ProjectionRequest> {

        private static final String PRECEDING_REQUIRED = "is required where the corporation's last taxation year ended"
                + " in the plan's start calendar year: the taxation years that ended in the calendar year before,"
                + " which the business limit's reductions read (ITA s. 125(5.1))";
        private static final String PRECEDING_ONLY_SAME_YEAR = "must be left out unless the corporation's last taxation"
                + " year ended in the plan's start calendar year";
        private static final String SHARE_REQUIRED = "is required where the corporation's last taxation year ended in"
                + " the plan's start calendar year and it was associated in that year (Schedule 23, column 5)";
        private static final String SHARE_ONLY_WHEN_ASSOCIATED = "must be left out unless the corporation's last"
                + " taxation year ended in the plan's start calendar year and it was associated in that year";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var startDate = request.getStartDate();
            var violations = new Violations(context);
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null) {
                    continue;
                }
                int index = i;
                var firstYearStart = corporation.taxYearContaining(startDate).start();
                boolean hasOpening = corporation.findOpening().isPresent();
                if (hasOpening) {
                    corporation.getOpening().checkYearsBefore(firstYearStart, (message, path) -> {
                        List<Object> at = new ArrayList<>(List.of("corporations", index, "opening"));
                        at.addAll(path);
                        violations.at(message, at.toArray());
                    });
                }
                boolean lastYearEndedInStartYear =
                        hasOpening && firstYearStart.minusDays(1).getYear() == startDate.getYear();
                boolean precedingGiven = hasOpening
                        && corporation.getOpening().findPrecedingCalendarYear().isPresent();
                if (lastYearEndedInStartYear && !precedingGiven) {
                    violations.at(PRECEDING_REQUIRED, "corporations", index, "opening", "precedingCalendarYear");
                } else if (!lastYearEndedInStartYear && precedingGiven) {
                    violations.at(PRECEDING_ONLY_SAME_YEAR, "corporations", index, "opening", "precedingCalendarYear");
                }
                boolean shareExpected =
                        lastYearEndedInStartYear && corporation.getOpening().isAssociated();
                boolean shareGiven = hasOpening
                        && corporation.getOpening().findBusinessLimitShare().isPresent();
                if (shareExpected && !shareGiven) {
                    violations.at(SHARE_REQUIRED, "corporations", index, "opening", "businessLimitShare");
                } else if (!shareExpected && shareGiven) {
                    violations.at(SHARE_ONLY_WHEN_ASSOCIATED, "corporations", index, "opening", "businessLimitShare");
                }
            }
            return violations.none();
        }
    }
}
