package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * The drawdown's sources are accounts and shareholder loans repaid on demand in the request, each once, and the
 * request's corporations' dividends (a corporation as often as its pools): reported on the entry's accountId or
 * corporationId;
 * each corporation's order, at most one per corporation, its own cash and investment accounts, each once.
 */
@Documented
@Constraint(validatedBy = ValidFundingOrder.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidFundingOrder {

    String message() default "must name a household account or a shareholder loan in the request";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidFundingOrder, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getDrawdown() == null) {
                return true;
            }
            var violations = new Violations(context);
            var drawdown = request.getDrawdown();
            var scheduledLoans = new HashSet<FundingSourceId>();
            request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .forEach(c -> c.shareholderLoans().stream()
                            .filter(loan -> !loan.getRepayment().onDemand())
                            .forEach(loan -> scheduledLoans.add(loan.getId())));
            var loans = new HashSet<FundingSourceId>();
            request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .forEach(c -> c.shareholderLoans().forEach(loan -> loans.add(loan.getId())));
            var seen = new HashSet<FundingSourceId>();
            var sources = drawdown.findSources().orElse(List.of());
            for (int i = 0; i < sources.size(); i++) {
                var entry = sources.get(i);
                if (entry == null) {
                    continue;
                }
                switch (entry) {
                    case FundingEntry.Account account
                    when account.getAccountId() != null -> {
                        var id = account.getAccountId();
                        boolean known = loans.contains(id)
                                || request.getAccounts().stream().anyMatch(a -> a != null && id.equals(a.getId()));
                        String problem = !known
                                ? violations.defaultMessage()
                                : scheduledLoans.contains(id)
                                        ? "is a shareholder loan repaid on its schedule (repayment ON_DEMAND to draw it): {id}"
                                        : !seen.add(id) ? "lists {id} twice" : null;
                        if (problem != null) {
                            violations.parameter("id", id.value()).at(problem, "drawdown", "sources", i, "accountId");
                        }
                    }
                    case FundingEntry.Dividends dividends
                    when dividends.getCorporationId() != null -> {
                        var id = dividends.getCorporationId();
                        boolean known =
                                request.getCorporations().stream().anyMatch(c -> c != null && id.equals(c.getId()));
                        if (!known) {
                            violations.at("must be a corporation id", "drawdown", "sources", i, "corporationId");
                        }
                    }
                    case FundingEntry.Debt debtEntry
                    when debtEntry.getDebtId() != null -> {
                        var id = debtEntry.getDebtId();
                        var debt = request.getDebts().stream()
                                .filter(d -> d != null && id.equals(d.getId()))
                                .findFirst();
                        String problem = debt.isEmpty()
                                ? "must be a household debt id"
                                : debt.get().getType() != null
                                                && !debt.get().getType().isRevolving()
                                        ? "must be a revolving credit facility (LOC, PLOC, or HELOC): {id}"
                                        : !seen.add(id) ? "lists {id} twice" : null;
                        if (problem != null) {
                            violations.parameter("id", id.value()).at(problem, "drawdown", "sources", i, "debtId");
                        }
                    }
                    default -> {}
                }
            }
            var ordered = new HashSet<CorporationId>();
            for (int i = 0; i < drawdown.getCorporations().size(); i++) {
                var order = drawdown.getCorporations().get(i);
                if (order == null || order.getCorporationId() == null) {
                    continue;
                }
                var corporation = request.getCorporations().stream()
                        .filter(c -> c != null && order.getCorporationId().equals(c.getId()))
                        .findFirst();
                if (corporation.isEmpty()) {
                    violations.at("must be a corporation id", "drawdown", "corporations", i, "corporationId");
                    continue;
                }
                if (!ordered.add(order.getCorporationId())) {
                    violations.at("has another order", "drawdown", "corporations", i, "corporationId");
                }
                var own = new HashSet<AccountId>();
                corporation.get().getAccounts().stream()
                        .filter(Account::isAsset)
                        .forEach(a -> own.add(a.getId()));
                var listed = new HashSet<AccountId>();
                for (var id : order.getAccountIds()) {
                    String problem = !own.contains(id)
                            ? "isn't one of the corporation's cash or investment accounts: {id}"
                            : !listed.add(id) ? "lists {id} twice" : null;
                    if (problem != null) {
                        violations.parameter("id", id.value()).at(problem, "drawdown", "corporations", i, "accountIds");
                    }
                }
            }
            return violations.none();
        }
    }
}
