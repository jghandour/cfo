package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.InvestmentAccount;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Every investment account's holdings, the household's and each corporation's, have an annualReturnRate (a summary's,
 * or each non-cash listed investment's) or an assumed one (assumptions.annualReturnRate); cash has its own or its
 * assumed one (chequingReturnRate, savingsReturnRate: none by default), an in-account CASH holding defaults to 0%, and
 * a shareholder loan earns none.
 */
@Documented
@Constraint(validatedBy = AccountReturnsDefined.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface AccountReturnsDefined {

    String message() default "is required when assumptions.annualReturn is empty";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AccountReturnsDefined, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getAssumptions() == null) {
                return true;
            }
            var violations = new Violations(context);
            var accounts = request.getAccounts();
            for (int i = 0; i < accounts.size(); i++) {
                for (var path : missing(accounts.get(i), request.getAssumptions())) {
                    violations.at(violations.defaultMessage(), concat("accounts", i, path));
                }
            }
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                for (int j = 0; j < corporation.getAccounts().size(); j++) {
                    for (var path : missing(corporation.getAccounts().get(j), request.getAssumptions())) {
                        violations.at(violations.defaultMessage(), concat("corporations", i, "accounts", j, path));
                    }
                }
            }
            return violations.none();
        }

        /**
         * Where an account that earns a return has none, when the assumptions don't give one for its type: cash's, a
         * summary's, or each listed investment's.
         */
        // Runs before validation: the account's holdings may still be missing.
        @SuppressWarnings({"DataFlowIssue", "ConstantValue"})
        private static List<Object[]> missing(Account account, Assumptions assumptions) {
            if (account.findAssumedReturn(assumptions).isPresent()) {
                return List.of();
            }
            return switch (account) {
                case CashAccount cash ->
                    cash.findAnnualReturnRate().isEmpty()
                            ? List.<Object[]>of(new Object[] {"annualReturnRate"})
                            : List.of();
                case InvestmentAccount invested ->
                    switch (invested.getHoldings()) {
                        case SummaryHoldings summary ->
                            summary.findAnnualReturnRate().isEmpty()
                                    ? List.<Object[]>of(new Object[] {"holdings", "annualReturnRate"})
                                    : List.of();
                        case ListedHoldings listed ->
                            IntStream.range(0, listed.getInvestments().size())
                                    .filter(k -> {
                                        var inv = listed.getInvestments().get(k);
                                        return inv != null
                                                && !inv.isCash()
                                                && inv.findAnnualReturnRate().isEmpty();
                                    })
                                    .mapToObj(k -> new Object[] {"holdings", "investments", k, "annualReturnRate"})
                                    .toList();
                        case null -> List.of();
                    };
                default -> List.of();
            };
        }

        private static Object[] concat(Object... parts) {
            return Arrays.stream(parts)
                    .flatMap(p -> p instanceof Object[] more ? Arrays.stream(more) : Stream.of(p))
                    .toArray();
        }
    }
}
