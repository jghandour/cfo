package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class FreezePayout implements DecisionVariable {

    private static final List<Money> REDEEM_UP_TO = List.of(Money.of(25_000), Money.of(50_000), Money.of(100_000));

    @NotNull
    @NotBlank
    CorporationId corporationId;

    @NotEmpty
    @Builder.Default
    List<Corporation.@Valid @NotNull FreezePayouts> payouts = List.of();

    @Override
    public int size() {
        return payouts.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var payout = payouts.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withCorporations(plan.getCorporations().stream()
                        .map(c -> c.getId().equals(corporationId) ? c.withFreezePayouts(payout) : c)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withPayouts(choice == 0 ? List.of() : List.of(payouts.get(choice - 1)));
    }

    /**
     * A corporation without a freeze pays no freezor: its payouts change nothing.
     */
    @Override
    public int effective(Variant variant, int choice) {
        return variant.plan().getCorporations().stream()
                        .anyMatch(c -> c.getId().equals(corporationId)
                                && c.findFreeze().isPresent())
                ? choice
                : 0;
    }

    /**
     * Its other payouts, for a corporation with a freeze or one the optimizer can try: the other kind of freeze, and a
     * wasting freeze redeeming at most each of a few amounts a year (startDate dollars), but its own.
     */
    static Offer offer(Corporation corporation) {
        var own = corporation.getFreezePayouts();
        var offered = new ArrayList<Corporation.FreezePayouts>();
        offered.add(Corporation.FreezePayouts.Classic.builder().build());
        offered.add(Corporation.FreezePayouts.Wasting.builder().build());
        REDEEM_UP_TO.forEach(limit -> offered.add(
                Corporation.FreezePayouts.Wasting.builder().redeemUpTo(limit).build()));
        offered.removeIf(own::equals);
        return Offer.builder()
                .values(FreezePayout.builder()
                        .corporationId(corporation.getId())
                        .payouts(offered)
                        .build())
                .own(FreezePayout.builder()
                        .corporationId(corporation.getId())
                        .payouts(List.of(own))
                        .build())
                .build();
    }
}
