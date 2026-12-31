package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.payroll.PayPeriodRequest.DeductionNotRecovered;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each earlier payment's CPP and EI not recovered is from a payment before the first pay given (CPP Act s. 21(4), EI Act
 * s. 82(6)). One whose 12 months ended in an earlier year lapsed then, its benefit that year's; one whose 12 months
 * ended in the pays' year before the first pay lapses with it (ITA s. 6(1)(a): enjoyed then, given with the employer's
 * next pay), unless a year to date shows earlier pays, which may already hold the benefit. One of a payment in the pays'
 * year is of a pay the year to date holds, so needs one, and is in its figures (D, D2 and D1 are what its pays required,
 * deducted or not): the year's entries together at most them. Each amount at most its payment's year's maximum, the two
 * at least a cent. Reported on the entry's field.
 */
@Documented
@Constraint(
        validatedBy = {NotRecoveredWithinTwelveMonths.ForEmployee.class, NotRecoveredWithinTwelveMonths.ForPay.class})
@Target(TYPE)
@Retention(RUNTIME)
@interface NotRecoveredWithinTwelveMonths {

    String message() default "must be before the first pay";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Created by Spring's constraint validator factory, which injects the contribution tables. */
    @RequiredArgsConstructor
    class ForEmployee implements ConstraintValidator<NotRecoveredWithinTwelveMonths, PayrollRequest.Employee> {

        private final ContributionTables tables;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest.Employee employee, ConstraintValidatorContext context) {
            if (employee == null || employee.getDeductionsNotRecovered() == null || employee.getPays() == null) {
                return true;
            }
            if (employee.getPays().isEmpty()) {
                return lapsesAlone(employee.getDeductionsNotRecovered(), context);
            }
            var first = employee.getPays().getFirst();
            if (first == null
                    || first.findYear().isEmpty()
                    || first.getFrequency() == null
                    || first.getInflationRate() == null
                    || employee.getYearToDate() == null) {
                return true;
            }
            return Entries.valid(
                    tables,
                    employee.getDeductionsNotRecovered(),
                    employee.firstPayDate(),
                    employee.getYearToDate(),
                    InflationIndex.of(first.getYear(), first.getInflationRate()),
                    context);
        }

        /** No pays: the year's remuneration is what lapses in it, so there's some (its year the request's). */
        private boolean lapsesAlone(List<DeductionNotRecovered> entries, ConstraintValidatorContext context) {
            if (!entries.isEmpty()) {
                var first = entries.getFirst();
                return first == null
                        || first.getPayDate() == null
                        || Entries.valid(
                                tables,
                                entries,
                                null,
                                null,
                                InflationIndex.of(Year.from(first.lastDay()), Rate.ZERO),
                                context);
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at("must not be empty without deductionsNotRecovered", "pays");
            return false;
        }
    }

    /** A single pay's, against its own date (an undated pay's, its year's first day). */
    @RequiredArgsConstructor
    class ForPay implements ConstraintValidator<NotRecoveredWithinTwelveMonths, PayPeriodRequest> {

        private final ContributionTables tables;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest pay, ConstraintValidatorContext context) {
            if (pay == null
                    || pay.getDeductionsNotRecovered() == null
                    || pay.findYear().isEmpty()
                    || pay.getInflationRate() == null
                    || pay.getYearToDate() == null) {
                return true;
            }
            Year year = pay.getYear();
            return Entries.valid(
                    tables,
                    pay.getDeductionsNotRecovered(),
                    pay.findPayDate().orElseGet(() -> year.atDay(1)),
                    pay.getYearToDate(),
                    InflationIndex.of(year, pay.getInflationRate()),
                    context);
        }
    }

    final class Entries {

        private Entries() {}

        @SuppressWarnings("ConstantValue")
        static boolean valid(
                ContributionTables tables,
                List<DeductionNotRecovered> entries,
                @Nullable LocalDate firstPay,
                PayPeriodRequest.@Nullable YearToDate toDate,
                InflationIndex wages,
                ConstraintValidatorContext context) {
            var violations = new Violations(context);
            // Without a first pay (a year of lapses alone) every entry's payment is before the year, as if one showed.
            boolean earlierPays = toDate == null || toDate.showsEarlierPays();
            withinYearToDate(entries, firstPay, toDate, violations);
            for (int n = 0; n < entries.size(); n++) {
                var entry = entries.get(n);
                if (entry == null || entry.getPayDate() == null) {
                    continue;
                }
                // Without a first pay (a year of lapses alone), OnePayrollYear puts each in the year.
                if (firstPay != null && !entry.getPayDate().isBefore(firstPay)) {
                    violations.at("must be before the first pay", "deductionsNotRecovered", n, "payDate");
                } else if (firstPay != null
                        && entry.lastDay().isBefore(firstPay)
                        && Year.from(entry.lastDay()).isBefore(Year.from(firstPay))) {
                    violations.at(
                            "must be within the 12 months before the pays' year",
                            "deductionsNotRecovered",
                            n,
                            "payDate");
                } else if (firstPay != null && entry.lastDay().isBefore(firstPay) && earlierPays) {
                    violations.at(
                            "must be within the 12 months before the first pay where yearToDate is given",
                            "deductionsNotRecovered",
                            n,
                            "payDate");
                } else if (firstPay != null
                        && Year.from(entry.getPayDate()).equals(Year.from(firstPay))
                        && !earlierPays) {
                    violations.at(
                            "must be of a pay yearToDate holds (none given)", "deductionsNotRecovered", n, "payDate");
                }
                entry.reportPastItsYear(tables, wages, violations, "deductionsNotRecovered", n);
            }
            return violations.none();
        }

        /**
         * The entries of payments in the pays' year are of pays the year to date holds, so together within its CPP (D),
         * second additional CPP (D2) and EI (D1), each what those pays required, deducted or not; reported on the entry
         * that takes them past it.
         */
        @SuppressWarnings("ConstantValue")
        private static void withinYearToDate(
                List<DeductionNotRecovered> entries,
                @Nullable LocalDate firstPay,
                PayPeriodRequest.@Nullable YearToDate toDate,
                Violations violations) {
            // Without one that shows earlier pays, an entry of the year is refused as of none.
            if (firstPay == null || toDate == null || !toDate.showsEarlierPays()) {
                return;
            }
            Money cpp = Money.ZERO;
            Money second = Money.ZERO;
            Money ei = Money.ZERO;
            boolean cppOver = false;
            boolean secondOver = false;
            boolean eiOver = false;
            for (int n = 0; n < entries.size(); n++) {
                var entry = entries.get(n);
                if (entry == null
                        || entry.getPayDate() == null
                        || !entry.getPayDate().isBefore(firstPay)
                        || !Year.from(entry.getPayDate()).equals(Year.from(firstPay))) {
                    continue;
                }
                if (entry.getCpp() != null) {
                    cpp = cpp.plus(entry.getCpp());
                    if (!cppOver && toDate.getCpp() != null && cpp.isGreaterThan(toDate.getCpp())) {
                        cppOver = true;
                        violations.at(
                                "must not be more, with the year's others, than yearToDate's cpp",
                                "deductionsNotRecovered",
                                n,
                                "cpp");
                    }
                }
                if (entry.getSecondAdditionalCpp() != null) {
                    second = second.plus(entry.getSecondAdditionalCpp());
                    if (!secondOver
                            && toDate.getSecondAdditionalCpp() != null
                            && second.isGreaterThan(toDate.getSecondAdditionalCpp())) {
                        secondOver = true;
                        violations.at(
                                "must not be more, with the year's others, than yearToDate's secondAdditionalCpp",
                                "deductionsNotRecovered",
                                n,
                                "secondAdditionalCpp");
                    }
                }
                if (entry.getEiPremiums() != null) {
                    ei = ei.plus(entry.getEiPremiums());
                    if (!eiOver && toDate.getEiPremiums() != null && ei.isGreaterThan(toDate.getEiPremiums())) {
                        eiOver = true;
                        violations.at(
                                "must not be more, with the year's others, than yearToDate's eiPremiums",
                                "deductionsNotRecovered",
                                n,
                                "eiPremiums");
                    }
                }
            }
        }
    }
}
