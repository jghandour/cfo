package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.*;

/**
 * What tops an income target up is taxable when drawn, each once: an RRSP, RRIF or LIF (the target's person's, when
 * it has one), or a corporation's pools but its CDA (a capital dividend adds no income), undated, in the same order in
 * every target; its depositTo is an account in the request.
 */
@Documented
@Constraint(validatedBy = ValidTopUps.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidTopUps {

    String message() default "must be an account id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidTopUps, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getDrawdown() == null) {
                return true;
            }
            var violations = new Violations(context);
            var drawdown = request.getDrawdown();
            var accountsById = new HashMap<AccountId, Account>();
            for (var account : request.getAccounts()) {
                if (account != null && account.getId() != null) {
                    accountsById.put(account.getId(), account);
                }
            }
            var firstPools = new HashMap<CorporationId, List<List<DividendPool>>>();
            for (int i = 0; i < drawdown.getIncomeTargets().size(); i++) {
                var target = drawdown.getIncomeTargets().get(i);
                if (target == null) {
                    continue;
                }
                if (target.getDepositToId() != null) {
                    var targetAccount = accountsById.get(target.getDepositToId());
                    if (targetAccount == null) {
                        violations.at(violations.defaultMessage(), "drawdown", "incomeTargets", i, "depositToId");
                    } else if (targetAccount instanceof RespAccount) {
                        violations.at(
                                "cannot deposit into an RESP account; use a transfer to contribute to an RESP",
                                "drawdown",
                                "incomeTargets",
                                i,
                                "depositToId");
                    }
                }
                var sources = target.findSources().orElse(List.of());
                var seen = new HashSet<FundingSourceId>();
                // corporation → its pools by run (those next to each other)
                var pools = new LinkedHashMap<CorporationId, List<List<DividendPool>>>();
                CorporationId previous = null;
                for (int j = 0; j < sources.size(); j++) {
                    var source = sources.get(j);
                    var last = previous;
                    previous = null;
                    if (source == null) {
                        continue;
                    }
                    switch (source) {
                        case FundingEntry.Account entry
                        when entry.getAccountId() != null -> {
                            var id = entry.getAccountId();
                            var account = request.getAccounts().stream()
                                    .filter(x -> x != null && id.equals(x.getId()))
                                    .findFirst();
                            var personId = target.getPersonId();
                            String problem = account.isEmpty()
                                    ? "includes an unknown account: {id}"
                                    : !seen.add(id)
                                            ? "lists {id} twice"
                                            : !account.get().taxedOnWithdrawal()
                                                    ? "{id} isn't an RRSP, RRIF, LIF or corporation: drawing it adds no taxable income"
                                                    : personId != null
                                                                    && account.get()
                                                                            .findOwnerId()
                                                                            .filter(personId::equals)
                                                                            .isEmpty()
                                                            ? "{id} isn't the target's person's: it tops up only its owner's income"
                                                            : null;
                            if (problem != null) {
                                violations
                                        .parameter("id", id.value())
                                        .at(problem, "drawdown", "incomeTargets", i, "sources", j, "accountId");
                            }
                        }
                        case FundingEntry.Dividends entry
                        when entry.getCorporationId() != null -> {
                            var id = entry.getCorporationId();
                            if (request.getCorporations().stream().noneMatch(x -> x != null && id.equals(x.getId()))) {
                                violations.at(
                                        "must be a corporation id",
                                        "drawdown",
                                        "incomeTargets",
                                        i,
                                        "sources",
                                        j,
                                        "corporationId");
                            } else if (entry.getPool() == DividendPool.CAPITAL_DIVIDEND_ACCOUNT) {
                                violations.at(
                                        "can't top income up: a capital dividend adds no taxable income",
                                        "drawdown",
                                        "incomeTargets",
                                        i,
                                        "sources",
                                        j,
                                        "pool");
                            } else if (entry.getPool() != null) {
                                var runs = pools.computeIfAbsent(id, _ -> new ArrayList<>());
                                if (runs.stream().anyMatch(run -> run.contains(entry.getPool()))) {
                                    violations
                                            .parameter("id", id.value())
                                            .at(
                                                    "lists {id}'s pool twice",
                                                    "drawdown",
                                                    "incomeTargets",
                                                    i,
                                                    "sources",
                                                    j,
                                                    "pool");
                                }
                                if (!id.equals(last)) {
                                    runs.add(new ArrayList<>());
                                }
                                runs.getLast().add(entry.getPool());
                                previous = id;
                            }
                            if (entry.findStarts().isPresent()
                                    || entry.findEnds().isPresent()) {
                                violations.at(
                                        "isn't for a target's source: the target has its own starts and ends",
                                        "drawdown",
                                        "incomeTargets",
                                        i,
                                        "sources",
                                        j,
                                        entry.findStarts().isPresent() ? "starts" : "ends");
                            }
                        }
                        case FundingEntry.Debt _ ->
                            violations.at(
                                    "can't top income up: borrowing adds no taxable income",
                                    "drawdown",
                                    "incomeTargets",
                                    i,
                                    "sources",
                                    j,
                                    "debtId");
                        default -> {}
                    }
                }
                for (var listed : pools.entrySet()) {
                    var first = firstPools.putIfAbsent(listed.getKey(), listed.getValue());
                    if (first != null && !first.equals(listed.getValue())) {
                        violations
                                .parameter("id", listed.getKey().value())
                                .at(
                                        "lists {id}'s pools otherwise than an earlier target: a corporation's top-ups take one order, in the same runs",
                                        "drawdown",
                                        "incomeTargets",
                                        i,
                                        "sources");
                    }
                }
            }
            return violations.none();
        }
    }
}
