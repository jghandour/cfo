package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.household.drawdown.LifConversionRule;
import com.jagsits.financial.planning.household.drawdown.RrifConversionRule;
import com.jagsits.financial.planning.household.funding.OneTimeUnlock;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Whether a LIRA unlocks the most its jurisdiction allows when it becomes a LIF, tax-free to the
 * owner's RRSP (its rule's unlockToId, else their first RRSP), or nothing.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class LifUnlock implements DecisionVariable {

    @NotNull
    @NotBlank
    AccountId accountId;

    @NotEmpty
    List<@NotNull Boolean> unlocked;

    @Override
    public int size() {
        return unlocked.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var to = unlocked.get(choice - 1) ? unlockTo(variant.plan()).orElse(null) : null;
        return variant.withConversion(
                accountId,
                rule -> switch (rule) {
                    case LifConversionRule lif ->
                        lif.withOneTimeUnlock(OneTimeUnlock.MAXIMUM)
                                .withUnlockToId(
                                        to == null
                                                ? null
                                                : Optional.ofNullable(lif.getUnlockToId())
                                                        .orElse(to));
                    case RrifConversionRule rrif -> rrif;
                },
                () -> LifConversionRule.builder()
                        .accountId(accountId)
                        .unlockToId(to)
                        .build());
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withUnlocked(choice == 0 ? List.of() : List.of(unlocked.get(choice - 1)));
    }

    private Optional<AccountId> unlockTo(ProjectionRequest plan) {
        var owner = plan.getAccounts().stream()
                .filter(a -> a.getId().equals(accountId))
                .findFirst()
                .flatMap(Account::findOwnerId);
        return plan.getAccounts().stream()
                .filter(a -> a.takesUnlockedFunds() && a.findOwnerId().equals(owner))
                .map(Account::getId)
                .findFirst();
    }

    /**
     * A LIRA whose owner has an RRSP to take it: the other answer than its own (a share less than the most: both).
     */
    static Optional<Offer> open(Account lira, ProjectionRequest plan) {
        var owner = lira.findOwnerId();
        if (plan.getAccounts().stream()
                .noneMatch(a -> a.takesUnlockedFunds() && a.findOwnerId().equals(owner))) {
            return Optional.empty();
        }
        var rule = plan.getDrawdown().getConversions().stream()
                .filter(r -> r.getAccountId().equals(lira.getId()))
                .findFirst()
                .flatMap(r -> switch (r) {
                    case LifConversionRule lif -> Optional.of(lif);
                    case RrifConversionRule _ -> Optional.empty();
                });
        boolean unlocks = rule.map(LifConversionRule::getUnlockToId).isPresent();
        boolean partly = unlocks
                && rule.map(LifConversionRule::getOneTimeUnlock)
                        .filter(u -> !u.equals(OneTimeUnlock.MAXIMUM))
                        .isPresent();
        return Optional.of(Offer.builder()
                .values(LifUnlock.builder()
                        .accountId(lira.getId())
                        .unlocked(partly ? List.of(true, false) : List.of(!unlocks))
                        .build())
                .own(LifUnlock.builder()
                        .accountId(lira.getId())
                        .unlocked(partly ? List.of() : List.of(unlocks))
                        .build())
                .build());
    }
}
