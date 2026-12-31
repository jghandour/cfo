package com.jagsits.financial.personal.attribution;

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
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Each period is within the year, ends on or after it starts, and starts after the one before it ends; each earning, and
 * each payout of a loan's beneficiary, is dated in the year.
 */
@Documented
@Constraint(validatedBy = DatesInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface DatesInTheYear {

    String MESSAGE = "must be within the year, in order, none overlapping";

    String message() default MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DatesInTheYear, SpousalAttributionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SpousalAttributionRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getYear() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Year year = request.getYear();
            periodsValid(year, request.getAttributionPeriods(), violations, "attributionPeriods");
            periodsValid(year, request.getLivingApartPeriods(), violations, "livingApartPeriods");
            var earnings = request.getEarnings();
            for (int k = 0; earnings != null && k < earnings.size(); k++) {
                var earned = earnings.get(k);
                if (earned != null && outsideTheYear(year, earned.getDate())) {
                    violations.at(MESSAGE, "earnings", k, "date");
                }
            }
            var property = request.findTrust()
                    .map(SpousalAttributionRequest.ThroughTrust::getLentOrTransferredProperty)
                    .orElse(null);
            for (int i = 0; property != null && i < property.size(); i++) {
                var loan = property.get(i) == null
                        ? null
                        : property.get(i).findLoan().orElse(null);
                var beneficiaries = loan == null ? null : loan.getBeneficiariesIncome();
                for (int j = 0; beneficiaries != null && j < beneficiaries.size(); j++) {
                    var beneficiary = beneficiaries.get(j);
                    if (beneficiary == null) {
                        continue;
                    }
                    Object[] at = {"trust", "lentOrTransferredProperty", i, "loan", "beneficiariesIncome", j};
                    periodsValid(year, beneficiary.getAttributionPeriods(), violations, then(at, "attributionPeriods"));
                    var payouts = beneficiary.getPayouts();
                    for (int k = 0; payouts != null && k < payouts.size(); k++) {
                        var payout = payouts.get(k);
                        if (payout != null && outsideTheYear(year, payout.getDate())) {
                            violations.at(MESSAGE, then(at, "payouts", k, "date"));
                        }
                    }
                }
            }
            return violations.none();
        }

        /** The periods at {@code list} (its path, the list's name last). */
        @SuppressWarnings("ConstantValue")
        private static void periodsValid(
                Year year,
                @Nullable List<SpousalAttributionRequest.Period> periods,
                Violations violations,
                Object... list) {
            LocalDate previousEnd = null;
            for (int k = 0; periods != null && k < periods.size(); k++) {
                var period = periods.get(k);
                if (period == null || period.getStartDate() == null || period.getEndDate() == null) {
                    previousEnd = null;
                    continue;
                }
                boolean inOrder = previousEnd == null || period.getStartDate().isAfter(previousEnd);
                if (outsideTheYear(year, period) || !inOrder) {
                    violations.at(MESSAGE, then(list, k, "startDate"));
                }
                previousEnd = period.getEndDate();
            }
        }

        private static Object[] then(Object[] path, Object... more) {
            var full = Arrays.copyOf(path, path.length + more.length);
            System.arraycopy(more, 0, full, path.length, more.length);
            return full;
        }

        private static boolean outsideTheYear(Year year, SpousalAttributionRequest.Period period) {
            return !Year.from(period.getStartDate()).equals(year)
                    || !Year.from(period.getEndDate()).equals(year)
                    || period.getEndDate().isBefore(period.getStartDate());
        }

        private static boolean outsideTheYear(Year year, @Nullable LocalDate day) {
            return day != null && !Year.from(day).equals(year);
        }
    }
}
