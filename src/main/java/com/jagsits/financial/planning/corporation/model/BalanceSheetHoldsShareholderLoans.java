package com.jagsits.financial.planning.corporation.model;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.planning.account.InvestmentAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.investment.Investment;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Objects;
import java.util.function.Function;

/**
 * The opening balance sheet's lines hold what the plan's accounts say the corporation has of them: its loans and
 * advances (Schedule 33 line 108, s. 181.2(3)(c)) its shareholder loan accounts' balances, and lines 401, 403 and 404
 * (s. 181.2(4)(a), (c), (d)) what its investment accounts hold of each. Reported on the line.
 */
@Documented
@Constraint(validatedBy = BalanceSheetHoldsShareholderLoans.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface BalanceSheetHoldsShareholderLoans {

    String message() default "must be at least its shareholder loan accounts' balances, which it includes";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BalanceSheetHoldsShareholderLoans, Corporation> {

        private static final String HELD =
                "must be at least what its investment accounts hold of it, which it includes";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Corporation corporation, ConstraintValidatorContext context) {
            if (corporation == null || corporation.getOpening() == null || corporation.getAccounts() == null) {
                return true;
            }
            var sheet = corporation.getOpening().findBalanceSheet().orElse(null);
            if (sheet == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Money lent = corporation.shareholderLoans().stream()
                    .map(ShareholderLoanAccount::getBalance)
                    .filter(Objects::nonNull)
                    .collect(Money.summing());
            holds(
                    violations,
                    sheet.getLoansAndAdvances(),
                    lent,
                    "loansAndAdvances",
                    context.getDefaultConstraintMessageTemplate());
            held(
                    violations,
                    corporation,
                    sheet,
                    Investment.Type.SHARE_OF_A_CORPORATION,
                    "sharesOfOtherCorporations",
                    BalanceSheet::getSharesOfOtherCorporations);
            held(
                    violations,
                    corporation,
                    sheet,
                    Investment.Type.DEBT_OF_A_CORPORATION,
                    "bondsOfOtherCorporations",
                    BalanceSheet::getBondsOfOtherCorporations);
            held(
                    violations,
                    corporation,
                    sheet,
                    Investment.Type.LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION,
                    "financialInstitutionLongTermDebt",
                    BalanceSheet::getFinancialInstitutionLongTermDebt);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void held(
                Violations violations,
                Corporation corporation,
                BalanceSheet sheet,
                Investment.Type type,
                String line,
                Function<BalanceSheet, Money> amount) {
            Money held = corporation.getAccounts().stream()
                    .filter(InvestmentAccount.class::isInstance)
                    .map(InvestmentAccount.class::cast)
                    .filter(a -> a.getHoldings() != null)
                    .map(a -> a.getHoldings().openingValue(type))
                    .collect(Money.summing());
            holds(violations, amount.apply(sheet), held, line, HELD);
        }

        @SuppressWarnings("ConstantValue")
        private static void holds(Violations violations, Money line, Money held, String name, String message) {
            if (line == null || !held.isGreaterThan(line)) {
                return;
            }
            violations.at(message, "opening", "balanceSheet", name);
        }
    }
}
