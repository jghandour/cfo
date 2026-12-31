package com.jagsits.financial.payroll;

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
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * A year of payroll is one year, one province of employment and one inflation rate, every pay's the first's; and an
 * employee's facts for the year (their age, CPP months and election, TD1 claims and the year's deductions) are the
 * same on each of their pays (not the EI exemption: an employment excluded from insurable employment is excluded while
 * its condition holds, EI Act s. 5(2), so each pay's own), which carry no year to date or deductions not recovered of their own
 * (the employee's are before the first). Two of an employee's pays of the same pay day (each its payDay, else its date)
 * are one pay period's (CPP Regulations s. 5(2): one basic exemption a pay period), so their frequency and days in the
 * pay period are the same.
 * The days the employer ceased to carry on business or to have its establishment are in the year too, and its days with
 * an establishment no more than the days to the latter. Reported on the pay's field.
 */
@Documented
@Constraint(validatedBy = {OnePayrollYear.ForRequest.class, OnePayrollYear.ForEmployee.class})
@Target(TYPE)
@Retention(RUNTIME)
@interface OnePayrollYear {

    String message() default "must be the same as the first pay's";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /**
     * Each employee's first pay against the first employee's, in what every pay shares; the remuneration paid apart
     * from the pays and the days the employer ceased in their year.
     */
    class ForRequest implements ConstraintValidator<OnePayrollYear, PayrollRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getEmployees() == null) {
                return true;
            }
            if (!ceasedInYear(request, context)) {
                return false;
            }
            if (request.getEmployees().isEmpty()) {
                var other = request.getPayrollTax() == null
                        ? null
                        : request.getPayrollTax().getOtherRemuneration();
                if (other == null || other.isEmpty()) {
                    context.disableDefaultConstraintViolation();
                    new Violations(context)
                            .at("must not be empty without remuneration paid apart from pays", "employees");
                    return false;
                }
                return true;
            }
            boolean lapses = lapsesInTheYear(request, context);
            var firsts = request.getEmployees().stream()
                    .map(e -> e == null || e.getPays() == null || e.getPays().isEmpty()
                            ? null
                            : e.getPays().getFirst())
                    .toList();
            var first = firsts.stream().filter(Objects::nonNull).findFirst();
            if (first.isEmpty()) {
                return lapses;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = lapses;
            var year = first.get().findYear();
            var other = request.getPayrollTax() == null
                    ? List.<PayrollRequest.OtherRemuneration>of()
                    : request.getPayrollTax().getOtherRemuneration();
            for (int i = 0; year.isPresent() && other != null && i < other.size(); i++) {
                var paid = other.get(i) == null ? null : other.get(i).getPaid();
                if (paid != null && !Year.from(paid).equals(year.get())) {
                    valid = false;
                    new Violations(context)
                            .at("must be in the pays' year", "payrollTax", "otherRemuneration", i, "paid");
                }
            }
            for (int i = 0; i < firsts.size(); i++) {
                var pay = firsts.get(i);
                if (pay == null) {
                    continue;
                }
                for (var field : Fields.differing(first.get(), pay, Fields.YEAR)) {
                    valid = false;
                    new Violations(context)
                            .at(context.getDefaultConstraintMessageTemplate(), "employees", i, "pays", 0, field);
                }
            }
            return valid;
        }

        /**
         * The days the employer ceased to carry on business (s. 108(2)) and to have its establishment in the province,
         * in the request's year; its days with an establishment at most those to the latter.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean ceasedInYear(PayrollRequest request, ConstraintValidatorContext context) {
            var year = request.findYear();
            if (year.isEmpty()) {
                return true;
            }
            boolean valid = true;
            var business = request.getRemitting() == null
                    ? null
                    : request.getRemitting().findCeasedBusiness().orElse(null);
            if (business != null && !Year.from(business).equals(year.get())) {
                valid = reported(context, "must be in the pays' year", "remitting", "ceasedBusiness");
            }
            var facts = request.getPayrollTax();
            var establishment =
                    facts == null ? null : facts.findCeasedEstablishment().orElse(null);
            if (establishment != null && !Year.from(establishment).equals(year.get())) {
                valid = reported(context, "must be in the pays' year", "payrollTax", "ceasedEstablishment");
            } else if (facts != null
                    && establishment != null
                    && facts.findEstablishmentDays().orElse(0) > establishment.getDayOfYear()) {
                valid = reported(
                        context,
                        "must not be more than the days to ceasedEstablishment",
                        "payrollTax",
                        "establishmentDays");
            }
            return valid;
        }

        /**
         * An employee with no pays has only what lapses in the year: each of their deductions not recovered from a
         * payment before it (one in it would be a pay given) whose 12 months end in it. Their death, in the year, is
         * theirs only then (with pays, each pay's).
         */
        @SuppressWarnings("ConstantValue")
        private static boolean lapsesInTheYear(PayrollRequest request, ConstraintValidatorContext context) {
            var year = request.findYear();
            boolean valid = true;
            for (int i = 0; year.isPresent() && i < request.getEmployees().size(); i++) {
                var employee = request.getEmployees().get(i);
                if (employee == null || employee.getPays() == null) {
                    continue;
                }
                var death = employee.findDateOfDeath();
                // The death is the employee's where no pay gives it, in the year as a pay's is.
                String deathMessage = death.isEmpty()
                        ? null
                        : !employee.getPays().isEmpty()
                                ? "must be left out where pays are given (each pay's dateOfDeath)"
                                : Year.from(death.get()).equals(year.get()) ? null : "must be in the pays' year";
                if (deathMessage != null) {
                    valid = false;
                    context.disableDefaultConstraintViolation();
                    new Violations(context).at(deathMessage, "employees", i, "dateOfDeath");
                }
                if (!employee.getPays().isEmpty() || employee.getDeductionsNotRecovered() == null) {
                    continue;
                }
                var entries = employee.getDeductionsNotRecovered();
                for (int n = 0; n < entries.size(); n++) {
                    var entry = entries.get(n);
                    if (entry == null || entry.getPayDate() == null) {
                        continue;
                    }
                    String message = !Year.from(entry.getPayDate()).isBefore(year.get())
                            ? "must be before the pays' year"
                            : Year.from(entry.lastDay()).equals(year.get()) ? null : "must lapse in the pays' year";
                    if (message != null) {
                        valid = false;
                        context.disableDefaultConstraintViolation();
                        new Violations(context).at(message, "employees", i, "deductionsNotRecovered", n, "payDate");
                    }
                }
            }
            return valid;
        }

        private static boolean reported(
                ConstraintValidatorContext context, String message, String parent, String field) {
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, parent, field);
            return false;
        }
    }

    /** Each of an employee's pays against their first. */
    class ForEmployee implements ConstraintValidator<OnePayrollYear, PayrollRequest.Employee> {

        private static final PayPeriodRequest.YearToDate NONE =
                PayPeriodRequest.YearToDate.builder().build();

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest.Employee employee, ConstraintValidatorContext context) {
            if (employee == null
                    || employee.getPays() == null
                    || employee.getPays().isEmpty()) {
                return true;
            }
            var first = employee.getPays().getFirst();
            if (first == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            for (int j = 0; j < employee.getPays().size(); j++) {
                var pay = employee.getPays().get(j);
                if (pay == null) {
                    continue;
                }
                var fields = new ArrayList<>(Fields.differing(first, pay, Fields.YEAR));
                fields.addAll(Fields.differing(first, pay, Fields.EMPLOYEE));
                for (var field : fields) {
                    valid = false;
                    report(context, context.getDefaultConstraintMessageTemplate(), field, j);
                }
                for (var field : Fields.differing(payPeriodsFirst(employee.getPays(), j), pay, Fields.PAY_PERIOD)) {
                    valid = false;
                    report(
                            context,
                            "must be the same as the earlier pay's dated the same pay day: they are one pay period's",
                            field,
                            j);
                }
                if (pay.getYearToDate() != null && !pay.getYearToDate().equals(NONE)) {
                    valid = false;
                    report(
                            context,
                            "must be empty: the employee's year to date is before their first pay",
                            "yearToDate",
                            j);
                }
                if (pay.getDeductionsNotRecovered() != null
                        && !pay.getDeductionsNotRecovered().isEmpty()) {
                    valid = false;
                    report(
                            context,
                            "must be empty: the employee's deductions not recovered are before their first pay",
                            "deductionsNotRecovered",
                            j);
                }
            }
            return valid;
        }

        /**
         * The first pay given that is of {@code pays[j]}'s pay period: dated, of the same pay day (its payDay, else its
         * date), both on a pay day; itself where none is earlier.
         */
        private static PayPeriodRequest payPeriodsFirst(List<PayPeriodRequest> pays, int j) {
            var pay = pays.get(j);
            if (pay.findPayDate().isEmpty() || pay.isNotOnPayDay()) {
                return pay;
            }
            return pays.subList(0, j).stream()
                    .filter(Objects::nonNull)
                    .filter(p -> !p.isNotOnPayDay()
                            && p.findPayDate().isPresent()
                            && p.findPayPeriodPayDay().equals(pay.findPayPeriodPayDay()))
                    .findFirst()
                    .orElse(pay);
        }

        private static void report(ConstraintValidatorContext context, String message, String field, int pay) {
            new Violations(context).at(message, "pays", pay, field);
        }
    }

    final class Fields {

        /** What every pay in the request shares. */
        static final Map<String, Function<PayPeriodRequest, Object>> YEAR = Map.of(
                "year", p -> p.findYear().map(Object.class::cast).orElse(""),
                "province", PayPeriodRequest::getProvince,
                "inflationRate", PayPeriodRequest::getInflationRate);

        /** What every pay of one employee shares. */
        static final Map<String, Function<PayPeriodRequest, Object>> EMPLOYEE = Map.ofEntries(
                Map.entry("age", p -> p.findAge().map(Object.class::cast).orElse("")),
                Map.entry(
                        "birthDate",
                        p -> p.findBirthDate().map(Object.class::cast).orElse("")),
                Map.entry(
                        "dateOfDeath",
                        p -> p.findDateOfDeath().map(Object.class::cast).orElse("")),
                Map.entry(
                        "pensionableMonths",
                        p -> p.findPensionableMonths().map(Object.class::cast).orElse("")),
                Map.entry(
                        "cppElectedToStop",
                        p -> p.findCppElectedToStop().map(Object.class::cast).orElse("")),
                Map.entry(
                        "cppElectionRevoked",
                        p -> p.findCppElectionRevoked().map(Object.class::cast).orElse("")),
                Map.entry("cppStopped", PayPeriodRequest::isCppStopped),
                Map.entry(
                        "federalClaim",
                        p -> p.findFederalClaim().map(Object.class::cast).orElse("")),
                Map.entry(
                        "provincialClaim",
                        p -> p.findProvincialClaim().map(Object.class::cast).orElse("")),
                Map.entry("provincialReductionDependants", PayPeriodRequest::getProvincialReductionDependants),
                Map.entry("authorizedDeductions", PayPeriodRequest::getAuthorizedDeductions),
                Map.entry("northernResidentsDeduction", PayPeriodRequest::getNorthernResidentsDeduction));

        /**
         * What the pays of one pay period share: its length, which sets its basic exemption (CPP Regulations s. 5(5)).
         */
        static final Map<String, Function<PayPeriodRequest, Object>> PAY_PERIOD = Map.of(
                "frequency",
                PayPeriodRequest::getFrequency,
                "daysInPayPeriod",
                p -> p.findDaysInPayPeriod().map(Object.class::cast).orElse(""));

        private Fields() {}

        static List<String> differing(
                PayPeriodRequest first, PayPeriodRequest pay, Map<String, Function<PayPeriodRequest, Object>> fields) {
            return fields.entrySet().stream()
                    .filter(f -> !Objects.equals(
                            f.getValue().apply(first), f.getValue().apply(pay)))
                    .map(Map.Entry::getKey)
                    .sorted()
                    .toList();
        }
    }
}
