package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.InvestmentAccount;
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
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * Each listed investment's ownedSince, the household's and each corporation's, and each corporation's shareholders'
 * holdings', is on or before the start date: the day the shares held then were acquired (s. 112(3.01)(b)).
 */
@Documented
@Constraint(validatedBy = OwnedSinceBeforeStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OwnedSinceBeforeStart {

    String message() default "must be on or before startDate: the day the shares held then were acquired";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OwnedSinceBeforeStart, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            LocalDate start = request.getStartDate();
            var violations = new Violations(context);
            var accounts = request.getAccounts();
            for (int i = 0; accounts != null && i < accounts.size(); i++) {
                for (int k : after(accounts.get(i), start)) {
                    violations.at(
                            violations.defaultMessage(), "accounts", i, "holdings", "investments", k, "ownedSince");
                }
            }
            var corporations = request.getCorporations();
            for (int i = 0; corporations != null && i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                var shareholders = corporation == null ? null : corporation.getShareholders();
                for (int j = 0; shareholders != null && j < shareholders.size(); j++) {
                    var holdings = shareholders.get(j) == null
                            ? null
                            : shareholders.get(j).getHoldings();
                    for (int k = 0; holdings != null && k < holdings.size(); k++) {
                        if (holdings.get(k) != null
                                && holdings.get(k)
                                        .findOwnedSince()
                                        .filter(since -> since.isAfter(start))
                                        .isPresent()) {
                            violations.at(
                                    violations.defaultMessage(),
                                    "corporations",
                                    i,
                                    "shareholders",
                                    j,
                                    "holdings",
                                    k,
                                    "ownedSince");
                        }
                    }
                }
                for (int j = 0;
                        corporation != null
                                && corporation.getAccounts() != null
                                && j < corporation.getAccounts().size();
                        j++) {
                    for (int k : after(corporation.getAccounts().get(j), start)) {
                        violations.at(
                                violations.defaultMessage(),
                                "corporations",
                                i,
                                "accounts",
                                j,
                                "holdings",
                                "investments",
                                k,
                                "ownedSince");
                    }
                }
            }
            return violations.none();
        }

        /** The indexes of an account's listed investments acquired after {@code start}. */
        @SuppressWarnings("ConstantValue")
        private static List<Integer> after(@Nullable Account account, LocalDate start) {
            return switch (account) {
                case InvestmentAccount invested ->
                    switch (invested.getHoldings()) {
                        case ListedHoldings listed ->
                            IntStream.range(0, listed.getInvestments().size())
                                    .filter(k -> listed.getInvestments().get(k) != null
                                            && listed.getInvestments()
                                                    .get(k)
                                                    .findOwnedSince()
                                                    .filter(since -> since.isAfter(start))
                                                    .isPresent())
                                    .boxed()
                                    .toList();
                        case SummaryHoldings _ -> List.of();
                        case null -> List.of();
                    };
                case null, default -> List.of();
            };
        }
    }
}
