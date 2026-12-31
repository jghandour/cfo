package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableSet;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.common.Normalized;
import java.time.Year;
import java.util.*;
import java.util.stream.Stream;

/**
 * What a plan's {@link NormalizationStep}s share as they complete it: what they read of the plan as entered (its start
 * year, the provinces it lists), the account ids taken (an account a step adds is named apart from them), and what they
 * added, in order (the response's warnings).
 */
final class PlanCompletion {

    private final Year startYear;
    private final Set<Province> listed;

    private final Set<AccountId> taken = new HashSet<>();
    private final List<Warning> added = new ArrayList<>();

    PlanCompletion(ProjectionRequest entered) {
        startYear = Year.from(entered.getStartDate());
        listed = Stream.concat(
                        entered.getTaxpayers().stream().flatMap(t -> t.residenceProvinces().stream()),
                        entered.getCorporations().stream().flatMap(c -> c.findProvince().stream()))
                .collect(toSet());
        take(Stream.concat(
                entered.getAccounts().stream(),
                entered.getCorporations().stream().flatMap(c -> c.getAccounts().stream())));
    }

    Year startYear() {
        return startYear;
    }

    Set<Province> listed() {
        return unmodifiableSet(listed);
    }

    Set<AccountId> taken() {
        return unmodifiableSet(taken);
    }

    void take(Stream<? extends Account> accounts) {
        accounts.map(Account::getId).forEach(taken::add);
    }

    <T> T add(Normalized<T> normalized) {
        added.addAll(normalized.added());
        return normalized.value();
    }

    List<Warning> added() {
        return List.copyOf(added);
    }
}
