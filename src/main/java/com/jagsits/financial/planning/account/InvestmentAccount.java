package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.investment.Holdings;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
public abstract sealed class InvestmentAccount extends Account
        permits NonRegisteredAccount,
                TfsaAccount,
                FhsaAccount,
                RespAccount,
                RrspAccount,
                SpousalRrspAccount,
                LockedInAccount {

    @NotNull
    @Valid
    @Builder.Default
    Holdings holdings = SummaryHoldings.NONE;

    /** Listed investments each have their own (none here). */
    @Override
    public Money getBalance() {
        return holdings.accountBalance();
    }

    @Override
    public List<Investment> getInvestments() {
        return holdings.listedInvestments();
    }

    @Override
    public Optional<Rate> findAnnualReturnRate() {
        return holdings.findAnnualReturnRate();
    }

    @Override
    public Optional<Rate> findAssumedReturn(Assumptions assumptions) {
        return Optional.ofNullable(assumptions.getAnnualReturnRate());
    }

    @Override
    public abstract InvestmentAccountBuilder<?, ?> toBuilder();

    @Override
    public Optional<Holdings> findHoldings() {
        return Optional.of(holdings);
    }

    @Override
    public Money openingValue() {
        return getInvestments().isEmpty()
                ? getBalance()
                : getInvestments().stream().map(Investment::getBalance).collect(Money.summing());
    }
}
