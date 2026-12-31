package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The funding policy an {@code IncomeTarget} resolves to, its sources as accounts (the request's form is the
 * target's, against ids).
 *
 * @param depositTo where the money goes; null: the cash-flow account
 * @param sources its RRSPs, RRIFs, LIFs and corporations; each person draws on their own accounts among them
 */
@With
@Builder(toBuilder = true)
public record IncomeFill(PersonBound target, @Nullable AccountId depositTo, List<FundingSourceId> sources) {

    public IncomeFill {
        requireNonNull(target);
        sources = List.copyOf(sources);
    }

    public static IncomeFillBuilder builder() {
        return new IncomeFillBuilder().sources(List.of());
    }

    public Optional<AccountId> findDepositTo() {
        return Optional.ofNullable(depositTo);
    }
}
