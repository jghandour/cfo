package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@Builder
@SuppressWarnings("ClassCanBeRecord")
class WithholdingTiers {

    List<Tier> tiers;

    Rate rate(Money amount) {
        return tiers.stream()
                .filter(tier -> tier.getUpTo() == null || !amount.isGreaterThan(tier.getUpTo()))
                .findFirst()
                .orElse(tiers.getLast())
                .getRate();
    }

    List<Money> limits() {
        return tiers.stream()
                .map(Tier::getUpTo)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    @Value
    @Builder
    static class Tier {
        @Nullable
        Money upTo;

        Rate rate;
    }
}
