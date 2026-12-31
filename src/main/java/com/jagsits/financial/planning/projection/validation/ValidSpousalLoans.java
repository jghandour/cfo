package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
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
import java.time.Year;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each direct spousal loan names two distinct taxpayers in the plan as lender and borrower, a borrower's solely-owned
 * taxable non-cash-flow account, non-registered household accounts belonging to the appropriate spouse for principal and
 * interest flows, a loan date not before the first stored prescribed rate (Reg. 4301(c); s. 74.5(2)(a)(i)), missed
 * interest years not before the loan's year, and repayments within the plan totaling at most the loan principal.
 */
@Documented
@Constraint(validatedBy = ValidSpousalLoans.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidSpousalLoans {

    String message() default "is invalid for a spousal loan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidSpousalLoans, ProjectionRequest> {

        private final Undated<PrescribedRates> rates;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getSpousalLoans().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            Map<AccountId, Account> accounts = accountsById(request);
            LocalDate firstRateDay = rates.file().firstDay();
            LocalDate startDate = request.findStartDate().orElse(null);
            LocalDate lastDate = hasCompleteTaxpayers(request) ? Years.lastDay(request.getLastYear()) : null;
            var loans = request.getSpousalLoans();
            for (int i = 0; i < loans.size(); i++) {
                var loan = loans.get(i);
                if (loan == null) {
                    continue;
                }
                if (loan.getLenderId() != null
                        && request.findTaxpayer(loan.getLenderId()).isEmpty()) {
                    violations.at("must be a taxpayer's id", "spousalLoans", i, "lenderId");
                }
                if (loan.getBorrowerId() != null) {
                    if (request.findTaxpayer(loan.getBorrowerId()).isEmpty()) {
                        violations.at("must be a taxpayer's id", "spousalLoans", i, "borrowerId");
                    } else if (loan.getBorrowerId().equals(loan.getLenderId())) {
                        violations.at("must be a different person than lenderId", "spousalLoans", i, "borrowerId");
                    }
                }
                if (loan.getDate() != null) {
                    if (loan.getDate().isBefore(firstRateDay)) {
                        violations
                                .parameter("firstRateDay", firstRateDay)
                                .at(
                                        "must be on or after {firstRateDay}: the prescribed rates CRA publishes start"
                                                + " then (s. 74.5(2)(a)(i))",
                                        "spousalLoans",
                                        i,
                                        "date");
                    } else if (lastDate != null && loan.getDate().isAfter(lastDate)) {
                        violations
                                .parameter("lastDate", lastDate)
                                .at("must be on or before {lastDate}", "spousalLoans", i, "date");
                    }
                }
                int loanIndex = i;
                checkTargetAccount(loan.getToAccountId(), loan.getBorrowerId(), accounts, loanIndex, violations);
                loan.findFromAccountId().ifPresent(from -> {
                    if (checkFlowAccount(
                            from,
                            loan.getLenderId(),
                            "lenderId",
                            accounts,
                            violations,
                            "spousalLoans",
                            loanIndex,
                            "fromAccountId")) {
                        if (from.equals(loan.getToAccountId())) {
                            violations.at(
                                    "must not be the same as toAccountId", "spousalLoans", loanIndex, "fromAccountId");
                        }
                    }
                });
                loan.findLenderToAccountId()
                        .ifPresent(lenderTo -> checkFlowAccount(
                                lenderTo,
                                loan.getLenderId(),
                                "lenderId",
                                accounts,
                                violations,
                                "spousalLoans",
                                loanIndex,
                                "lenderToAccountId"));
                AccountId lenderToId = loan.findLenderToAccountId().orElse(null);
                loan.findInterestFromAccountId().ifPresent(interestFrom -> {
                    if (checkFlowAccount(
                            interestFrom,
                            loan.getBorrowerId(),
                            "borrowerId",
                            accounts,
                            violations,
                            "spousalLoans",
                            loanIndex,
                            "interestFromAccountId")) {
                        if (interestFrom.equals(lenderToId)) {
                            violations.at(
                                    "must not be the same as lenderToAccountId",
                                    "spousalLoans",
                                    loanIndex,
                                    "interestFromAccountId");
                        }
                    }
                });
                if (loan.getDate() != null && loan.getMissedInterestYears() != null) {
                    Year loanYear = Year.from(loan.getDate());
                    for (Year missed : loan.getMissedInterestYears()) {
                        if (missed != null && missed.isBefore(loanYear)) {
                            violations
                                    .parameter("loanYear", loanYear)
                                    .at("must be in or after {loanYear}", "spousalLoans", i, "missedInterestYears");
                            break;
                        }
                    }
                }
                if (loan.getRepayments() != null) {
                    Money totalRepaid = Money.ZERO;
                    for (int j = 0; j < loan.getRepayments().size(); j++) {
                        var repayment = loan.getRepayments().get(j);
                        if (repayment == null) {
                            continue;
                        }
                        int index = i;
                        int repaymentIndex = j;
                        repayment.findFromAccountId().ifPresent(from -> {
                            if (checkFlowAccount(
                                    from,
                                    loan.getBorrowerId(),
                                    "borrowerId",
                                    accounts,
                                    violations,
                                    "spousalLoans",
                                    index,
                                    "repayments",
                                    repaymentIndex,
                                    "fromAccountId")) {
                                if (from.equals(lenderToId)) {
                                    violations.at(
                                            "must not be the same as lenderToAccountId",
                                            "spousalLoans",
                                            index,
                                            "repayments",
                                            repaymentIndex,
                                            "fromAccountId");
                                }
                            }
                        });
                        if (repayment.getDate() != null) {
                            if (loan.getDate() != null && repayment.getDate().isBefore(loan.getDate())) {
                                violations.at(
                                        "must be on or after the loan date",
                                        "spousalLoans",
                                        i,
                                        "repayments",
                                        j,
                                        "date");
                            } else if (startDate != null && repayment.getDate().isBefore(startDate)) {
                                violations.at(
                                        "must be on or after startDate", "spousalLoans", i, "repayments", j, "date");
                            } else if (lastDate != null && repayment.getDate().isAfter(lastDate)) {
                                violations
                                        .parameter("lastDate", lastDate)
                                        .at(
                                                "must be on or before {lastDate}",
                                                "spousalLoans",
                                                i,
                                                "repayments",
                                                j,
                                                "date");
                            }
                        }
                        if (repayment.getAmount() != null) {
                            totalRepaid = totalRepaid.plus(repayment.getAmount());
                        }
                    }
                    if (loan.getAmount() != null && totalRepaid.isGreaterThan(loan.getAmount())) {
                        violations.at("total repayments must not exceed loan amount", "spousalLoans", i, "repayments");
                    }
                }
            }
            return violations.none();
        }

        private static boolean checkFlowAccount(
                AccountId accountId,
                @Nullable PersonId expectedPersonId,
                String expectedField,
                Map<AccountId, Account> accounts,
                Violations violations,
                Object... path) {
            Account account = accounts.get(accountId);
            if (account == null) {
                violations.at("must be a household account id", path);
                return false;
            }
            if (!account.taxesIncome()) {
                violations.at("must be a non-registered or cash account", path);
                return false;
            }
            if (expectedPersonId != null && !belongsTo(account, expectedPersonId)) {
                violations.parameter("expectedField", expectedField).at("must belong to {expectedField}", path);
                return false;
            }
            return true;
        }

        private static boolean belongsTo(Account account, PersonId personId) {
            return account.findOwnerId().filter(personId::equals).isPresent()
                    || account.findCoOwnerId().filter(personId::equals).isPresent();
        }

        @SuppressWarnings("ConstantValue")
        private static void checkTargetAccount(
                AccountId toAccountId,
                PersonId borrowerId,
                Map<AccountId, Account> accounts,
                int i,
                Violations violations) {
            if (toAccountId == null) {
                return;
            }
            Account target = accounts.get(toAccountId);
            if (target == null) {
                violations.at("must be a household account id", "spousalLoans", i, "toAccountId");
                return;
            }
            if (target instanceof CashAccount cash && cash.isCashFlowAccount()) {
                violations.at("must not be the cash-flow account", "spousalLoans", i, "toAccountId");
                return;
            }
            if (!target.taxesIncome()) {
                violations.at("must be a taxable account", "spousalLoans", i, "toAccountId");
                return;
            }
            if (target.findCoOwnerId().isPresent()) {
                violations.at("must be solely owned", "spousalLoans", i, "toAccountId");
                return;
            }
            if (borrowerId != null
                    && !target.findOwnerId().filter(borrowerId::equals).isPresent()) {
                violations.at("must belong to borrowerId", "spousalLoans", i, "toAccountId");
            }
        }

        @SuppressWarnings("ConstantValue")
        private static Map<AccountId, Account> accountsById(ProjectionRequest request) {
            if (request.getAccounts() == null) {
                return Map.of();
            }
            var byId = new HashMap<AccountId, Account>();
            for (var account : request.getAccounts()) {
                if (account != null && account.getId() != null) {
                    byId.putIfAbsent(account.getId(), account);
                }
            }
            return byId;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean hasCompleteTaxpayers(ProjectionRequest request) {
            if (request.getPeople() == null) {
                return false;
            }
            var taxpayers = request.getTaxpayers();
            return !taxpayers.isEmpty()
                    && taxpayers.stream()
                            .allMatch((Taxpayer t) -> t != null
                                    && t.getBirthDate() != null
                                    && t.getRetirementDate() != null
                                    && t.getLifeExpectancy() != null);
        }
    }
}
