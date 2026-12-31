package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.shareholder.AdvancesNamed;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a shareholder or connected person owes a corporation (DUE_FROM_SHAREHOLDER, ITA s. 15(2)(b), (2.1)) names a
 * taxpayer in the plan (not a dependant, trust or another corporation), was lent by the start (or is dated after it, in
 * its year), and is repaid on or after the start and not beyond what's lent by the day, each repayment for an advance
 * naming one of the account's lent by its day. A repayment set off names a dividend or salary of the borrower's paid by
 * the lender, and isn't part of a series. What the debt's call and the advances' windows decide, a series' entries not
 * replacing each other by the call, interest paid after it, and an advance lent before the start's year still owed when
 * its window closes (income for a year the plan doesn't run, s. 15(2)), the projection refuses on the dated plan
 * (ShareholderDebts), from the calculator's figures.
 */
@Documented
@Constraint(validatedBy = ShareholderDebtsRepaid.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ShareholderDebtsRepaid {

    String message() default "must be a debt the plan can run";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ShareholderDebtsRepaid, ProjectionRequest> {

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
                if (corporation == null || corporation.getAccounts() == null) {
                    continue;
                }
                var accounts = corporation.getAccounts();
                for (var debt : corporation.dueFromShareholders()) {
                    int j = accounts.indexOf(debt);
                    if (debt.getShareholderId() != null
                            && request.findTaxpayer(debt.getShareholderId()).isEmpty()) {
                        boolean corporate = corporations.stream()
                                .anyMatch(c -> c != null
                                        && c.getId() != null
                                        && c.getId()
                                                .value()
                                                .equals(debt.getShareholderId().value()));
                        violations.at(
                                corporate
                                        ? "must name a person in the plan; for a loan between corporations, use"
                                                + " interCorporateLoans"
                                        : "must name a person in the plan",
                                "corporations",
                                i,
                                "accounts",
                                j,
                                "shareholderId");
                    }
                    var advances = debt.getAdvances();
                    var repayments = debt.getRepayments();
                    if (advances.stream().anyMatch(a -> a == null || a.getYear() == null || a.getAmount() == null)
                            || repayments.stream()
                                    .anyMatch(r -> r == null || r.getDate() == null || r.getAmount() == null)) {
                        continue;
                    }
                    boolean dated = true;
                    for (int k = 0; k < advances.size(); k++) {
                        var advance = advances.get(k);
                        var lent = advance.findDate();
                        String message = null;
                        String field = "date";
                        if (lent.isEmpty() && advance.isPartOfASeries()) {
                            message = "must be dated: it replaced a repayment of the series";
                        } else if (lent.isPresent() && !lent.get().isAfter(start)) {
                            message = "must be after the start ({start}): what's owed then has no date";
                        } else if (lent.isPresent() && !Year.from(lent.get()).equals(advance.getYear())) {
                            message = "must be in its year";
                        } else if (lent.isEmpty() && advance.getYear().isAfter(Year.from(start))) {
                            message = "must be lent by the start ({start}), or dated";
                            field = "year";
                        }
                        if (message != null) {
                            violations
                                    .parameter("start", start)
                                    .at(message, "corporations", i, "accounts", j, "advances", k, field);
                            dated = false;
                        }
                    }
                    for (int k = 0; k < repayments.size(); k++) {
                        var repayment = repayments.get(k);
                        var setOff = repayment.findSetOffAgainst();
                        if (setOff.isPresent()) {
                            String message = setOffMessage(request, corporation.getId(), debt, repayment, setOff.get());
                            if (message != null) {
                                violations.at(
                                        message, "corporations", i, "accounts", j, "repayments", k, "setOffAgainst");
                            }
                        }
                        if (repayment.getDate().isBefore(start)) {
                            violations
                                    .parameter("start", start)
                                    .at(
                                            "must be on or after the start ({start})",
                                            "corporations",
                                            i,
                                            "accounts",
                                            j,
                                            "repayments",
                                            k,
                                            "date");
                            dated = false;
                        }
                    }
                    var named = AdvancesNamed.Validator.check(
                            advances,
                            a -> a.findId().orElse(null),
                            DueFromShareholderAccount.Advance::lentBy,
                            repayments,
                            r -> r.findAdvanceId().orElse(null),
                            DueFromShareholderAccount.Repayment::getDate);
                    named.report(violations, "corporations", i, "accounts", j);
                    if (dated && named.none() && debt.repaysMoreThanLent()) {
                        violations.at(
                                "must not repay more than is owed on its day",
                                "corporations",
                                i,
                                "accounts",
                                j,
                                "repayments");
                    }
                }
            }
            return violations.none();
        }

        /**
         * Why a set-off can't be made against the income it names, or none: it must be a dividend or salary of the
         * borrower's paid by the lending corporation, and a set-off is never part of a series (CRA Folio S3-F1-C1
         * ¶1.86). That it pays on the repayment's day is checked once the plan is dated (ShareholderDebts).
         */
        @SuppressWarnings("ConstantValue")
        private static @Nullable String setOffMessage(
                ProjectionRequest request,
                @Nullable CorporationId lender,
                DueFromShareholderAccount debt,
                DueFromShareholderAccount.Repayment repayment,
                IncomeId named) {
            if (repayment.isPartOfASeries()) {
                return "must not be part of a series: a dividend, salary or bonus set off against the debt never is"
                        + " (CRA Folio S3-F1-C1 ¶1.86)";
            }
            var income = request.getIncomes() == null
                    ? Optional.<Income>empty()
                    : request.getIncomes().stream()
                            .filter(n -> n != null && named.equals(n.getId()))
                            .findFirst();
            if (income.isEmpty()) {
                return "must name an income of the plan";
            }
            if (income.get().getType() == Income.Type.OTHER
                    || !Objects.equals(income.get().getPersonId(), debt.getShareholderId())
                    || income.get().findPayerId().filter(p -> p.equals(lender)).isEmpty()) {
                return "must name a dividend or salary of the borrower's paid by this corporation";
            }
            return null;
        }
    }
}
