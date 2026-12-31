package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's {@code opening.taxationYearEnds}, where given, are its taxation years' last days, in order, each a
 * fiscal period's end: after the one before and no more than 53 weeks (371 days) after the period began (s. 249.1(1)(a)
 * "no fiscal period may end ... more than 53 weeks after the period began", T4012 lines 060 and 061 "A fiscal period
 * cannot be longer than 53 weeks (371 days)"), the last the opening's last day (the day before this year starts); and
 * each vintage's key (its non-capital losses', gifts' and net capital losses') is one of them. Reported on the entry,
 * or on the map whose key isn't one.
 */
@Documented
@Constraint(validatedBy = TaxationYearEndsGiven.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface TaxationYearEndsGiven {

    /**
     * The most days a year's end may come after the end before it: s. 249.1(1)(a)'s 53 weeks (371 days), the fiscal
     * period's length from the day after that end through its own last day inclusive (T4012 lines 060 and 061;
     * {@link com.jagsits.financial.common.TaxYear#isLongerThanAFiscalPeriod}).
     */
    int MOST_DAYS_APART = 53 * 7;

    String message() default "must give the corporation's taxation years' last days";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TaxationYearEndsGiven, CorporateTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, Violations violations) {
            var requestYear = request.findYear();
            var corporations = request.getCorporations();
            if (corporations == null || requestYear.isEmpty()) {
                return;
            }
            Year year = requestYear.get();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getOpening() == null || c.getOpening().getTaxationYearEnds() == null) {
                    continue;
                }
                var ends = c.getOpening().getTaxationYearEnds();
                if (ends.isEmpty()) {
                    continue;
                }
                LocalDate lastDay = c.openingsLastDay(year);
                for (int k = 0; k < ends.size(); k++) {
                    LocalDate end = ends.get(k);
                    if (end == null) {
                        continue;
                    }
                    LocalDate before = k == 0 ? null : ends.get(k - 1);
                    if (before != null && !end.isAfter(before)) {
                        violations.at(
                                "must come after the one before it",
                                "corporations",
                                i,
                                "opening",
                                "taxationYearEnds",
                                k);
                    } else if (before != null && ChronoUnit.DAYS.between(before, end) > MOST_DAYS_APART) {
                        violations.at(
                                "must end no more than 53 weeks after the year began (ITA s. 249.1(1)(a))",
                                "corporations",
                                i,
                                "opening",
                                "taxationYearEnds",
                                k);
                    } else if (k == ends.size() - 1 && !end.equals(lastDay)) {
                        violations.at(
                                "must end with the opening's last day, the day before this year starts",
                                "corporations",
                                i,
                                "opening",
                                "taxationYearEnds",
                                k);
                    }
                }
                var held = new HashSet<>(ends);
                var opening = c.getOpening();
                held(opening.getNonCapitalLossesByYear(), held, i, "nonCapitalLossesByYear", violations);
                held(opening.getDonations(), held, i, "donations", violations);
                held(opening.getNetCapitalLosses(), held, i, "netCapitalLosses", violations);
            }
        }

        /** Says so on the map where any of {@code vintages}' keys isn't one of the year ends given. */
        private static void held(
                @Nullable Map<LocalDate, ?> vintages,
                Set<LocalDate> ends,
                int corporation,
                String field,
                Violations violations) {
            if (vintages != null && !ends.containsAll(vintages.keySet())) {
                violations.at(
                        "must be keyed by one of opening.taxationYearEnds",
                        "corporations",
                        corporation,
                        "opening",
                        field);
            }
        }
    }
}
