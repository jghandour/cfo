package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.List;

/**
 * A corporation's payroll remittances, tax instalments and payroll tax owing at the start (unpaidRemittances,
 * unpaidInstalments, payrollTaxBefore.amountsOwing) are due on or after it: one due before it was paid then or is in arrears, which the plan doesn't take. The years
 * before subject to the payroll tax it gives are before the start's, and last year among them where it gives last year's
 * remuneration: an employer paying remuneration in the province in a year is subject to its payroll tax in that year,
 * owing any or not (docs/model/payroll.md).
 */
@Documented
@Constraint(validatedBy = UnpaidRemittancesFromStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface UnpaidRemittancesFromStart {

    String message() default "must be on or after the start ({start}): one due before it isn't owing at the start";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    String BEFORE_START = "must be on or after the start ({start}): one due before it isn't owing at the start";

    class Validator implements ConstraintValidator<UnpaidRemittancesFromStart, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var start = request.getStartDate();
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null) {
                    continue;
                }
                var unpaid = corporation.getUnpaidRemittances();
                for (int j = 0; unpaid != null && j < unpaid.size(); j++) {
                    var remittance = unpaid.get(j);
                    if (remittance != null
                            && remittance.getDueDate() != null
                            && remittance.getDueDate().isBefore(start)) {
                        violations
                                .parameter("start", start)
                                .at(BEFORE_START, "corporations", i, "unpaidRemittances", j, "dueDate");
                    }
                }
                var instalments = corporation.getUnpaidInstalments();
                for (int j = 0; instalments != null && j < instalments.size(); j++) {
                    var instalment = instalments.get(j);
                    if (instalment != null
                            && instalment.getDueDate() != null
                            && instalment.getDueDate().isBefore(start)) {
                        violations
                                .parameter("start", start)
                                .at(BEFORE_START, "corporations", i, "unpaidInstalments", j, "dueDate");
                    }
                }
                var before = corporation.getPayrollTaxBefore();
                if (before == null) {
                    continue;
                }
                if (before.getAmountsOwing() != null) {
                    var owing = before.getAmountsOwing();
                    for (int j = 0; j < owing.size(); j++) {
                        var tax = owing.get(j);
                        if (tax != null
                                && tax.getDueDate() != null
                                && tax.getDueDate().isBefore(start)) {
                            violations
                                    .parameter("start", start)
                                    .at(
                                            BEFORE_START,
                                            "corporations",
                                            i,
                                            "payrollTaxBefore",
                                            "amountsOwing",
                                            j,
                                            "dueDate");
                        }
                    }
                }
                var years = before.findYearsSubjectToTax().orElse(List.of());
                for (int j = 0; j < years.size(); j++) {
                    var year = years.get(j);
                    if (year != null && !year.isBefore(Year.from(start))) {
                        violations
                                .parameter("start", Year.from(start))
                                .at(
                                        "must be before the start's year ({start}): the plan's own years are its own",
                                        "corporations",
                                        i,
                                        "payrollTaxBefore",
                                        "yearsSubjectToTax",
                                        j);
                    }
                }
                var last = Year.from(start).minusYears(1);
                if (before.findYearsSubjectToTax()
                                .filter(given -> !given.contains(last))
                                .isPresent()
                        && before.findRemuneration().filter(Money::isPositive).isPresent()) {
                    violations
                            .parameter("last", last)
                            .at(
                                    "must include {last}: remuneration paid in it makes it a year subject to the tax",
                                    "corporations",
                                    i,
                                    "payrollTaxBefore",
                                    "yearsSubjectToTax");
                }
            }
            return violations.none();
        }
    }
}
