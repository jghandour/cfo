package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * An RRSP year's dates against its year: each contribution, PRPP employer contribution, withdrawal, RRIF payment and
 * other income received in it, a contribution's parts designated as repayments at most it, the death and the departure
 * from Canada in it, a contribution given on last year's return in its first 60 days (and no more deducted than paid),
 * one after it in the 60 days after (s. 146(5)(a)), the spouse's premiums in it or the two years before (s.
 * 146(8.3)(a)), and the birth before its end; and the year itself, one an RRSP dollar limit is stored for (the limits'
 * file has no year of its own for {@code FromFirstStoredYear} to read). The calculator fills an empty year before
 * validating.
 */
@Documented
@Constraint(validatedBy = ValidRrspDates.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidRrspDates {

    String message() default "must be in the year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidRrspDates, RrspRequest> {

        private final RrspRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(RrspRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Year year = request.findYear().get();
            LocalDate first = year.atDay(1);
            LocalDate last = year.atMonth(12).atEndOfMonth();
            String inYear = context.getDefaultConstraintMessageTemplate();
            Year firstStored = rules.firstDollarLimitYear();
            if (year.isBefore(firstStored)) {
                violations
                        .parameter("firstStored", firstStored)
                        .at("must be {firstStored} or later: no earlier year's figures are stored", "year");
            }
            var check = new YearCheck(violations, year, first, last, inYear, request);
            check.withinYear("contributions", request.getContributions(), c -> c.getDate());
            check.withinYear("prppEmployerContributions", request.getPrppEmployerContributions(), c -> c.getDate());
            violations.parameter("days", rules.premiumDaysAfterYearEnd());
            check.within(
                    last.plusDays(1),
                    last.plusDays(rules.premiumDaysAfterYearEnd()),
                    "must be in the {days} days after the year",
                    "contributionsAfterYear",
                    request.getContributionsAfterYear(),
                    c -> c.getDate());
            check.within(
                    first,
                    first.minusDays(1).plusDays(rules.premiumDaysAfterYearEnd()),
                    "must be in the year's first {days} days",
                    "contributionsReportedLastYear",
                    request.getContributionsReportedLastYear(),
                    c -> c.getDate());
            deductedAtMostPaid(violations, request.getContributionsReportedLastYear());
            designatedAtMostPaid(violations, "contributions", request.getContributions());
            designatedAtMostPaid(violations, "contributionsAfterYear", request.getContributionsAfterYear());
            check.withinYear("withdrawals", request.getWithdrawals(), w -> w.getDate());
            check.withinYear("otherIncomeReceived", request.getOtherIncomeReceived(), p -> p.getDate());
            check.rrifPaymentsWithin(request.getRrifs());
            check.withinYear(
                    "transitionalPremiumsReceived", request.getTransitionalPremiumsReceived(), p -> p.getDate());
            check.dayWithin("dateOfDeath", request.findDateOfDeath().orElse(null));
            check.dayWithin(
                    "departureFromCanada", request.findDepartureFromCanada().orElse(null));
            transitionalWithinReceived(violations, request);
            request.findDateOfDeath().ifPresent(death -> notAfterDeath(violations, death, request));
            check.repaymentPlans();
            var birth = request.getBirthDate();
            if (birth != null && Year.from(birth).isAfter(year)) {
                violations.at("must not be after the year", "birthDate");
            }
            var spousal = request.findSpousalPlans();
            if (spousal.isPresent()) {
                var premiumYears = rules.spousalPremiumYears(year);
                for (Year premiumYear : spousal.get().getPremiums().keySet()) {
                    if (premiumYear != null && !premiumYears.contains(premiumYear)) {
                        violations.at("must be the year or one of the two before", "spousalPlans", "premiums");
                    }
                }
            }
            return violations.none();
        }

        /**
         * s. 204.2(1.5) L(i)(C): what takes L down is a part of what J of s. 204.2(1.2) counts, so by each month's end
         * it is no more than what was received out of the plans by then: the withdrawals (an HBP's or LLP's counted
         * whatever the plans make of it), the funds' payments and the other income received.
         */
        @SuppressWarnings("ConstantValue")
        private static void transitionalWithinReceived(Violations violations, RrspRequest request) {
            var received = new EnumMap<Month, Money>(Month.class);
            for (var w : request.getWithdrawals()) {
                if (w != null) {
                    add(received, w.getDate(), w.getAmount());
                }
            }
            for (var fund : request.getRrifs()) {
                for (var p : fund == null ? List.<RrspRequest.RrifPayment>of() : fund.getPayments()) {
                    if (p != null) {
                        add(received, p.getDate(), p.getAmount());
                    }
                }
            }
            for (var p : request.getOtherIncomeReceived()) {
                if (p != null) {
                    add(received, p.getDate(), p.getAmount());
                }
            }
            var transitional = request.getTransitionalPremiumsReceived();
            Money receivedByThen = Money.ZERO;
            Money transitionalByThen = Money.ZERO;
            for (Month month : Month.values()) {
                receivedByThen = receivedByThen.plus(received.getOrDefault(month, Money.ZERO));
                var inMonth = new ArrayList<Integer>();
                for (int i = 0; i < transitional.size(); i++) {
                    var p = transitional.get(i);
                    if (p != null
                            && p.getDate() != null
                            && p.getAmount() != null
                            && p.getDate().getMonth() == month) {
                        transitionalByThen = transitionalByThen.plus(p.getAmount());
                        inMonth.add(i);
                    }
                }
                if (transitionalByThen.isGreaterThan(receivedByThen)) {
                    inMonth.forEach(i -> violations.at(
                            "must not be more than what was received out of the plans by then",
                            "transitionalPremiumsReceived",
                            i,
                            "amount"));
                }
            }
        }

        private static void add(Map<Month, Money> byMonth, @Nullable LocalDate date, @Nullable Money amount) {
            if (date != null && amount != null) {
                byMonth.merge(date.getMonth(), amount, Money::plus);
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void deductedAtMostPaid(Violations violations, List<RrspRequest.ReportedContribution> items) {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                if (item != null
                        && item.getAmount() != null
                        && item.getDeductedLastYear() != null
                        && item.getDesignatedLastYear() != null
                        && item.getHomeBuyersPlanRepayment() != null
                        && item.getLifelongLearningPlanRepayment() != null
                        && item.getExcludedWithdrawalRepayment() != null
                        && item.getDeductedLastYear()
                                .plus(item.getDesignatedLastYear())
                                .plus(item.getHomeBuyersPlanRepayment())
                                .plus(item.getLifelongLearningPlanRepayment())
                                .plus(item.getExcludedWithdrawalRepayment())
                                .isGreaterThan(item.getAmount())) {
                    violations.at(
                            "must not be more than the amount", "contributionsReportedLastYear", i, "deductedLastYear");
                }
            }
        }

        @RequiredArgsConstructor
        private final class YearCheck {

            private final Violations violations;
            private final Year year;
            private final LocalDate first;
            private final LocalDate last;
            private final String inYear;
            private final RrspRequest request;

            @SuppressWarnings("ConstantValue")
            private void rrifPaymentsWithin(List<RrspRequest.Rrif> rrifs) {
                for (int f = 0; f < rrifs.size(); f++) {
                    var fund = rrifs.get(f);
                    var payments = fund == null ? null : fund.getPayments();
                    for (int p = 0; payments != null && p < payments.size(); p++) {
                        var payment = payments.get(p);
                        var day = payment == null ? null : payment.getDate();
                        if (day != null && (day.isBefore(first) || day.isAfter(last))) {
                            violations.at(inYear, "rrifs", f, "payments", p, "date");
                        }
                    }
                }
            }

            /**
             * The HBP's and LLP's facts against the year: a completion date an October 1 (s. 146.01(1) "completion
             * date" (c)), a participation period begun by the year, an amount deemed received at a spouse's death in
             * it, and no repayment designated without the plan (s. 146.01(3), 146.02(3): a designation needs an
             * eligible amount received).
             */
            @SuppressWarnings("ConstantValue")
            private void repaymentPlans() {
                var hbp = request.findHomeBuyersPlan();
                var completionDay = rules.homeBuyersPlan().getCompletionDay();
                if (hbp.isPresent()) {
                    var completion = hbp.get().getCompletionDate();
                    if (completion != null && !MonthDay.from(completion).equals(completionDay)) {
                        violations
                                .parameter(
                                        "month", completionDay.getMonth().getDisplayName(TextStyle.FULL, Locale.CANADA))
                                .parameter("day", completionDay.getDayOfMonth())
                                .at("must be the completion day, {month} {day}", "homeBuyersPlan", "completionDate");
                    }
                    deathInYear(
                            "homeBuyersPlan",
                            hbp.get().findEligibleAmountAtSpousesDeath().orElse(null));
                }
                var llp = request.findLifelongLearningPlan();
                if (llp.isPresent()) {
                    var start = llp.get().getParticipationPeriodStart();
                    if (start != null && start.isAfter(year)) {
                        violations.at("must not be after the year", "lifelongLearningPlan", "participationPeriodStart");
                    }
                    deathInYear(
                            "lifelongLearningPlan",
                            llp.get().findEligibleAmountAtSpousesDeath().orElse(null));
                }
                boolean anyHbp = hbp.isPresent()
                        || request.getWithdrawals().stream()
                                .anyMatch(RrspRequest.HomeBuyersPlanWithdrawal.class::isInstance);
                boolean anyLlp = llp.isPresent()
                        || request.getWithdrawals().stream()
                                .anyMatch(RrspRequest.LifelongLearningPlanWithdrawal.class::isInstance);
                var payments = Stream.concat(
                                Stream.concat(
                                                request.getContributions().stream(),
                                                request.getContributionsAfterYear().stream())
                                        .filter(Objects::nonNull)
                                        .map(c -> List.of(
                                                orNil(c.getHomeBuyersPlanRepayment()),
                                                orNil(c.getLifelongLearningPlanRepayment()))),
                                request.getContributionsReportedLastYear().stream()
                                        .filter(Objects::nonNull)
                                        .map(c -> List.of(
                                                orNil(c.getHomeBuyersPlanRepayment()),
                                                orNil(c.getLifelongLearningPlanRepayment()))))
                        .toList();
                boolean hbpDesignated =
                        payments.stream().anyMatch(parts -> parts.get(0).isPositive());
                boolean llpDesignated =
                        payments.stream().anyMatch(parts -> parts.get(1).isPositive());
                if (hbpDesignated && !anyHbp) {
                    violations.at("needs a Home Buyers' Plan to repay", "homeBuyersPlan");
                }
                if (llpDesignated && !anyLlp) {
                    violations.at("needs a Lifelong Learning Plan to repay", "lifelongLearningPlan");
                }
            }

            /**
             * The spouse's death in the year, and not after the person's own death or departure from Canada: the person
             * elects as the surviving spouse, resident in Canada immediately before it (s. 146.01(7), 146.02(7)).
             */
            @SuppressWarnings("ConstantValue")
            private void deathInYear(String plan, RrspRequest.@Nullable Payment atDeath) {
                var day = atDeath == null ? null : atDeath.getDate();
                if (day == null) {
                    return;
                }
                @Nullable String message = null;
                if (day.isBefore(first) || day.isAfter(last)) {
                    message = inYear;
                } else if (request.findDateOfDeath().filter(day::isAfter).isPresent()) {
                    message = "must not be after the date of death";
                } else if (request.findDepartureFromCanada()
                        .filter(day::isAfter)
                        .isPresent()) {
                    message = "must not be after the departure from Canada";
                }
                if (message != null) {
                    violations.at(message, plan, "eligibleAmountAtSpousesDeath", "date");
                }
            }

            private void dayWithin(String property, @Nullable LocalDate day) {
                if (day != null && (day.isBefore(first) || day.isAfter(last))) {
                    violations.at(inYear, property);
                }
            }

            private <T> void withinYear(String list, List<T> items, Function<T, LocalDate> date) {
                within(first, last, inYear, list, items, date);
            }

            private <T> void within(
                    LocalDate from,
                    LocalDate to,
                    String message,
                    String list,
                    List<T> items,
                    Function<T, LocalDate> date) {
                for (int i = 0; i < items.size(); i++) {
                    var item = items.get(i);
                    var day = item == null ? null : date.apply(item);
                    if (day != null && (day.isBefore(from) || day.isAfter(to))) {
                        violations.at(message, list, i, "date");
                    }
                }
            }
        }

        private static Money orNil(@Nullable Money amount) {
            return amount == null ? Money.ZERO : amount;
        }

        /**
         * Nothing of the person's after their death: no departure from Canada, no withdrawal and no contribution to
         * their own plans (the legal representatives may still pay a spousal plan, s. 146(5.1)).
         */
        @SuppressWarnings("ConstantValue")
        private static void notAfterDeath(Violations violations, LocalDate death, RrspRequest request) {
            String message = "must not be after the date of death";
            var departure = request.findDepartureFromCanada();
            if (departure.isPresent() && departure.get().isAfter(death)) {
                violations.at(message, "departureFromCanada");
            }
            var withdrawals = request.getWithdrawals();
            for (int i = 0; i < withdrawals.size(); i++) {
                var w = withdrawals.get(i);
                if (w != null && w.getDate() != null && w.getDate().isAfter(death)) {
                    violations.at(message, "withdrawals", i, "date");
                }
            }
            ownNotAfterDeath(violations, death, message, "contributions", request.getContributions());
            ownNotAfterDeath(violations, death, message, "contributionsAfterYear", request.getContributionsAfterYear());
        }

        @SuppressWarnings("ConstantValue")
        private static void ownNotAfterDeath(
                Violations violations,
                LocalDate death,
                String message,
                String list,
                List<RrspRequest.Contribution> items) {
            for (int i = 0; i < items.size(); i++) {
                var c = items.get(i);
                if (c != null
                        && !c.isSpousal()
                        && c.getDate() != null
                        && c.getDate().isAfter(death)) {
                    violations.at(message, list, i, "date");
                }
            }
        }

        /**
         * A payment's parts designated as HBP and LLP repayments and as an excluded withdrawal's are at most the
         * payment, and nil on one to a spouse's plan (s. 146.01(3)(a), 146.02(3)(a); "excluded withdrawal" (b)(ii)).
         */
        @SuppressWarnings("ConstantValue")
        private static void designatedAtMostPaid(
                Violations violations, String list, List<RrspRequest.Contribution> items) {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                if (item == null
                        || item.getAmount() == null
                        || item.getHomeBuyersPlanRepayment() == null
                        || item.getLifelongLearningPlanRepayment() == null
                        || item.getExcludedWithdrawalRepayment() == null) {
                    continue;
                }
                Money designated = item.getHomeBuyersPlanRepayment().plus(item.getLifelongLearningPlanRepayment());
                Money excluded = item.getExcludedWithdrawalRepayment();
                String property = excluded.isPositive() ? "excludedWithdrawalRepayment" : "homeBuyersPlanRepayment";
                if (item.isSpousal() && designated.plus(excluded).isPositive()) {
                    violations.at(
                            "must be nil: no repayment is designated of a payment to a spouse's plan",
                            list,
                            i,
                            property);
                } else if (designated.plus(excluded).isGreaterThan(item.getAmount())) {
                    violations.at(
                            excluded.isPositive()
                                    ? "must not be more than the amount, with the parts designated"
                                    : "must not be more than the amount, with the LLP's",
                            list,
                            i,
                            property);
                }
            }
        }
    }
}
