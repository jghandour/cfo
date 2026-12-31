package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoan;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each inter-corporate loan names two distinct plan corporations (lenderId and borrowerId), dated advances strictly
 * after startDate and repayments on or after it, all on or before the plan end and either corporation's closing day,
 * repayments not exceeding advances lent by their day, deductibleFrom only when interestDeductible is true, and any
 * opening balance sheets holding the opening principal (Schedule 33 lines 402 and 108).
 */
@Documented
@Constraint(validatedBy = ValidInterCorporateLoans.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidInterCorporateLoans {

    String message() default "is invalid for an inter-corporate loan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidInterCorporateLoans, ProjectionRequest> {

        @Builder(toBuilder = true)
        private record IndexedRepayment(int index, InterCorporateLoan.Repayment repayment) {}

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getInterCorporateLoans().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var corporations = new LinkedHashMap<CorporationId, Corporation>();
            if (request.getCorporations() != null) {
                for (var c : request.getCorporations()) {
                    if (c != null && c.getId() != null) {
                        corporations.putIfAbsent(c.getId(), c);
                    }
                }
            }
            LocalDate start = request.findStartDate().orElse(null);
            boolean completeTaxpayers = hasCompleteTaxpayers(request);
            LocalDate last = completeTaxpayers ? Years.lastDay(request.getLastYear()) : null;
            LifeEvents calendar = completeTaxpayers ? request.getPeopleCalendar() : null;

            var startReceivable = new HashMap<CorporationId, Money>();
            var startPayable = new HashMap<CorporationId, Money>();
            var loans = request.getInterCorporateLoans();
            for (int i = 0; i < loans.size(); i++) {
                var loan = loans.get(i);
                if (loan == null) {
                    continue;
                }
                Corporation lender = loan.getLenderId() == null ? null : corporations.get(loan.getLenderId());
                Corporation borrower = loan.getBorrowerId() == null ? null : corporations.get(loan.getBorrowerId());
                if (loan.getLenderId() != null && lender == null) {
                    violations.at("must be a corporation id", "interCorporateLoans", i, "lenderId");
                }
                if (loan.getBorrowerId() != null) {
                    if (borrower == null) {
                        violations.at("must be a corporation id", "interCorporateLoans", i, "borrowerId");
                    } else if (loan.getBorrowerId().equals(loan.getLenderId())) {
                        violations.at(
                                "must be a different corporation than lenderId",
                                "interCorporateLoans",
                                i,
                                "borrowerId");
                    }
                }
                if (!loan.isInterestDeductible() && loan.findDeductibleFrom().isPresent()) {
                    violations.at(
                            "must be left out when interestDeductible is false",
                            "interCorporateLoans",
                            i,
                            "deductibleFrom");
                }
                LocalDate closingLimit = earliest(closingDay(lender, calendar), closingDay(borrower, calendar));
                var advances = loan.getAdvances();
                if (advances != null) {
                    for (int j = 0; j < advances.size(); j++) {
                        var advance = advances.get(j);
                        if (advance == null) {
                            continue;
                        }
                        var dated = advance.findDate();
                        if (dated.isPresent()) {
                            LocalDate date = dated.get();
                            if (start != null && !date.isAfter(start)) {
                                violations
                                        .parameter("start", start)
                                        .at(
                                                "must be after the start ({start}): what's owed then has no date",
                                                "interCorporateLoans",
                                                i,
                                                "advances",
                                                j,
                                                "date");
                            } else {
                                checkBeforeLimit(
                                        violations,
                                        date,
                                        closingLimit,
                                        last,
                                        "interCorporateLoans",
                                        i,
                                        "advances",
                                        j,
                                        "date");
                            }
                        } else if (advance.getAmount() != null) {
                            if (loan.getLenderId() != null) {
                                startReceivable.merge(loan.getLenderId(), advance.getAmount(), Money::plus);
                            }
                            if (loan.getBorrowerId() != null) {
                                startPayable.merge(loan.getBorrowerId(), advance.getAmount(), Money::plus);
                            }
                        }
                    }
                }
                var repayments = loan.getRepayments();
                if (repayments != null) {
                    var validRepayments = new ArrayList<IndexedRepayment>();
                    for (int j = 0; j < repayments.size(); j++) {
                        var repayment = repayments.get(j);
                        if (repayment == null || repayment.getDate() == null) {
                            continue;
                        }
                        LocalDate date = repayment.getDate();
                        if (start != null && date.isBefore(start)) {
                            violations
                                    .parameter("start", start)
                                    .at(
                                            "must be on or after the start ({start})",
                                            "interCorporateLoans",
                                            i,
                                            "repayments",
                                            j,
                                            "date");
                        } else {
                            checkBeforeLimit(
                                    violations,
                                    date,
                                    closingLimit,
                                    last,
                                    "interCorporateLoans",
                                    i,
                                    "repayments",
                                    j,
                                    "date");
                        }
                        if (repayment.getAmount() != null) {
                            validRepayments.add(IndexedRepayment.builder()
                                    .index(j)
                                    .repayment(repayment)
                                    .build());
                        }
                    }
                    if (advances != null && advances.stream().noneMatch(a -> a == null || a.getAmount() == null)) {
                        validRepayments.sort(
                                Comparator.comparing(r -> r.repayment().getDate()));
                        Money cumulativeRepaid = Money.ZERO;
                        for (var entry : validRepayments) {
                            LocalDate date = entry.repayment().getDate();
                            Money lentByDate = advances.stream()
                                    .filter(a -> a.lentBy(date))
                                    .map(InterCorporateLoan.Advance::getAmount)
                                    .collect(Money.summing());
                            cumulativeRepaid =
                                    cumulativeRepaid.plus(entry.repayment().getAmount());
                            if (cumulativeRepaid.isGreaterThan(lentByDate)) {
                                violations.at(
                                        "exceeds what has been lent by this date",
                                        "interCorporateLoans",
                                        i,
                                        "repayments",
                                        entry.index(),
                                        "amount");
                            }
                        }
                    }
                }
            }

            if (request.getCorporations() != null) {
                for (int i = 0; i < request.getCorporations().size(); i++) {
                    var c = request.getCorporations().get(i);
                    if (c == null || c.getId() == null || c.getOpening() == null) {
                        continue;
                    }
                    var sheet = c.getOpening().findBalanceSheet().orElse(null);
                    if (sheet == null) {
                        continue;
                    }
                    Money rec = startReceivable.getOrDefault(c.getId(), Money.ZERO);
                    if (rec.isPositive()
                            && sheet.getLoansToOtherCorporations() != null
                            && sheet.getLoansToOtherCorporations().isLessThan(rec)) {
                        violations
                                .parameter("owed", rec)
                                .at(
                                        "must be at least the inter-corporate loans owed to it at the start ({owed})",
                                        "corporations",
                                        i,
                                        "opening",
                                        "balanceSheet",
                                        "loansToOtherCorporations");
                    }
                    Money pay = startPayable.getOrDefault(c.getId(), Money.ZERO);
                    if (pay.isPositive() && sheet.getLoansAndAdvances() != null) {
                        Money shLoans = c.getAccounts() == null
                                ? Money.ZERO
                                : c.shareholderLoans().stream()
                                        .map(ShareholderLoanAccount::getBalance)
                                        .filter(Objects::nonNull)
                                        .collect(Money.summing());
                        Money required = shLoans.plus(pay);
                        if (sheet.getLoansAndAdvances().isLessThan(required)) {
                            violations
                                    .parameter("owed", required)
                                    .at(
                                            "must be at least its shareholder loan accounts and inter-corporate loans"
                                                    + " payable at the start ({owed})",
                                            "corporations",
                                            i,
                                            "opening",
                                            "balanceSheet",
                                            "loansAndAdvances");
                        }
                    }
                }
            }
            return violations.none();
        }

        private static void checkBeforeLimit(
                Violations violations,
                LocalDate date,
                @Nullable LocalDate closingLimit,
                @Nullable LocalDate last,
                Object... path) {
            if (closingLimit != null && date.isAfter(closingLimit)) {
                violations
                        .parameter("closes", closingLimit)
                        .at("must be on or before {closes}, when the corporation closes", path);
            } else if (last != null && date.isAfter(last)) {
                violations.parameter("last", last).at("must be on or before {last}", path);
            }
        }

        private static @Nullable LocalDate earliest(@Nullable LocalDate a, @Nullable LocalDate b) {
            if (a != null && b != null) {
                return a.isBefore(b) ? a : b;
            }
            return a != null ? a : b;
        }

        private static @Nullable LocalDate closingDay(@Nullable Corporation c, @Nullable LifeEvents calendar) {
            if (c == null) {
                return null;
            }
            var closes = c.findCloses().orElse(null);
            if (closes == null) {
                return null;
            }
            return switch (closes) {
                case PlanDate.Date date -> date.getDate();
                case PlanDate.Closing _ -> null;
                default -> calendar == null ? null : dayOf(closes, calendar);
            };
        }

        private static @Nullable LocalDate dayOf(PlanDate closes, LifeEvents calendar) {
            try {
                return closes.findDay(calendar).orElse(null);
            } catch (NoSuchElementException _) {
                return null;
            }
        }

        @SuppressWarnings("ConstantValue")
        private static boolean hasCompleteTaxpayers(ProjectionRequest request) {
            if (request.getPeople() == null || request.getTaxpayers().isEmpty()) {
                return false;
            }
            for (Taxpayer person : request.getTaxpayers()) {
                if (person == null
                        || person.getBirthDate() == null
                        || person.getRetirementDate() == null
                        || person.getLifeExpectancy() == null) {
                    return false;
                }
            }
            return true;
        }
    }
}
