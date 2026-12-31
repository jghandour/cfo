package com.jagsits.financial.personal.shareholder;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import lombok.RequiredArgsConstructor;

/**
 * The run starts on or after the first prescribed rate stored (s. 80.4(2), Reg. 4301(c)), ends on or after its start
 * and the call falls within it; each advance was lent by the start's year, or on a date in its year by the end (and the
 * call), as a series' borrowing is and every advance where the lender's taxation year ends other than December 31, a
 * series' borrowing on or after the start; each repayment is on or after the start, and the series' repayments and
 * borrowings within the run replace each other in full: a repayment is part of a series only with the loans that make
 * it (ITA s. 15(2.6); {@link ShareholderDebtRequest#unreplacedInSeries}).
 */
@Documented
@Constraint(validatedBy = DatedWithinRun.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface DatedWithinRun {

    String message() default "must be within the run";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<DatedWithinRun, ShareholderDebtRequest> {

        private final Undated<PrescribedRates> rates;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ShareholderDebtRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getStartDate() == null || request.getEndDate() == null) {
                return true;
            }
            var start = request.getStartDate();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var first = rates.file().firstDay();
            if (start.isBefore(first)) {
                violations
                        .parameter("first", first)
                        .at(
                                "must be on or after {first}: the prescribed rates CRA publishes start then"
                                        + " (s. 80.4(2))",
                                "startDate");
            }
            if (request.getEndDate().isBefore(start)) {
                violations.at("must be on or after the start", "endDate");
            }
            var called = request.findCallDate();
            if (called.isPresent()
                    && (called.get().isBefore(start) || called.get().isAfter(request.getEndDate()))) {
                violations.at("must be on or after the start and on or before the end", "callDate");
            }
            var last = called.orElse(request.getEndDate());
            var advances = request.getAdvances();
            for (int k = 0; advances != null && k < advances.size(); k++) {
                var advance = advances.get(k);
                if (advance == null || advance.getYear() == null) {
                    continue;
                }
                var lent = advance.findDate();
                if (lent.isPresent() && !Year.from(lent.get()).equals(advance.getYear())) {
                    violations.at("must be in its year", "advances", k, "date");
                } else if (lent.isPresent()
                        && advance.isPartOfASeries()
                        && lent.get().isBefore(start)) {
                    violations.at(
                            "must be on or after the start: it replaces a repayment of the series within the run",
                            "advances",
                            k,
                            "date");
                } else if (lent.isPresent() && lent.get().isAfter(last)) {
                    violations.at("must be on or before the end and the call", "advances", k, "date");
                } else if (lent.isEmpty() && !request.lenderYearIsCalendar(advance.getYear())) {
                    violations.at(
                            "must be dated: the lender's taxation year it was lent in turns on the day (ITA s. 15(2.6))",
                            "advances",
                            k,
                            "date");
                } else if (lent.isEmpty() && advance.isPartOfASeries()) {
                    violations.at("must be dated: it replaced a repayment of the series", "advances", k, "date");
                } else if (lent.isEmpty() && advance.getYear().isAfter(Year.from(start))) {
                    violations.at("must be lent by the start, or dated", "advances", k, "year");
                }
            }
            var repayments = request.getRepayments();
            var unreplaced = request.unreplacedInSeries();
            for (int k = 0; advances != null && k < advances.size(); k++) {
                if (unreplaced.borrowings().contains(k)) {
                    violations.at(
                            "must be no more than the series' repayments within the run that it replaced (ITA s. 15(2.6)):"
                                    + " lend the rest as an ordinary advance",
                            "advances",
                            k,
                            "amount");
                }
            }
            for (int k = 0; repayments != null && k < repayments.size(); k++) {
                var repayment = repayments.get(k);
                if (repayment != null
                        && repayment.getDate() != null
                        && repayment.getDate().isBefore(start)) {
                    violations.at("must be on or after the start", "repayments", k, "date");
                } else if (unreplaced.repayments().contains(k)) {
                    violations.at(
                            "must be replaced in full within the run by the series' borrowings (ITA s."
                                    + " 15(2.6)): a repayment is part of a series only with the loans that make"
                                    + " it; split what isn't replaced as an ordinary repayment",
                            "repayments",
                            k,
                            "partOfASeries");
                }
            }
            return violations.none();
        }
    }
}
