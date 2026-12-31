package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.validation.UniqueIds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
@KnownWeightedInvestments
public final class ListedHoldings extends Holdings {

    @NotEmpty
    @UniqueIds
    @Builder.Default
    List<@Valid Investment> investments = List.of();

    @NotNull
    @Valid
    @Builder.Default
    Trading trading = ByValueTrading.builder().build();

    @Override
    public Type getType() {
        return Type.LISTED;
    }

    @Override
    public Money accountBalance() {
        return Money.ZERO;
    }

    @Override
    public List<Investment> listedInvestments() {
        return investments;
    }

    @Override
    @SuppressWarnings("ConstantValue")
    public Money openingValue(Investment.Type type) {
        return investments.stream()
                .filter(i -> i != null && i.getBalance() != null)
                .filter(i -> i.findType().filter(type::equals).isPresent())
                .map(Investment::getBalance)
                .collect(Money.summing());
    }

    @Override
    public Optional<Rate> findAnnualReturnRate() {
        return Optional.empty();
    }

    @Override
    public Holdings normalized(Rate assumed) {
        return toBuilder()
                .investments(investments.stream()
                        .map(i -> i.withAnnualReturnRate(
                                        i.findAnnualReturnRate().orElse(i.isCash() ? Rate.ZERO : assumed))
                                .withAdjustedCostBase(
                                        i.isCash()
                                                ? i.getBalance()
                                                : i.findAdjustedCostBase().orElse(i.getBalance())))
                        .toList())
                .build();
    }

    @Override
    public Optional<Portfolio> findPortfolio(InvestmentId summaryId, boolean taxesGains, boolean toCash) {
        boolean needsCash = toCash && investments.stream().noneMatch(Investment::isCash);
        List<Investment> all = needsCash ? withSyntheticCash(summaryId) : investments;
        return Optional.of(new Portfolio(all, trading.rule(all)));
    }

    private List<Investment> withSyntheticCash(InvestmentId summaryId) {
        var combined = new java.util.ArrayList<>(investments);
        combined.add(Holdings.syntheticCash(summaryId, investments));
        return combined;
    }
}
