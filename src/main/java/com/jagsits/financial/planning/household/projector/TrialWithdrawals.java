package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;

/** Counted as if made without making them (the fill search tries many). */
@Builder(toBuilder = true)
record TrialWithdrawals(Map<HouseholdSource, Take> takes) {

    static final TrialWithdrawals NONE =
            TrialWithdrawals.builder().takes(Map.of()).build();

    TrialWithdrawals {
        takes = Map.copyOf(takes);
    }

    static TrialWithdrawals of(PersonId personId, Map<HouseholdSource, Money> amounts, LocalDate date) {
        var takes = new LinkedHashMap<HouseholdSource, Take>();
        amounts.forEach((source, amount) -> takes.put(
                source,
                Take.builder().personId(personId).amount(amount).date(date).build()));
        return TrialWithdrawals.builder().takes(takes).build();
    }

    Optional<Take> findTake(HouseholdSource source) {
        return Optional.ofNullable(takes.get(source));
    }

    @Builder(toBuilder = true)
    record Take(PersonId personId, Money amount, LocalDate date) {
        Take {
            requireNonNull(personId);
            requireNonNull(amount);
            requireNonNull(date);
        }
    }
}
