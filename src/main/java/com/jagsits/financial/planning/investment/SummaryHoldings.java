package com.jagsits.financial.planning.investment;

import static java.util.Objects.requireNonNullElse;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.InvestmentId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Only a non-registered account's are taxed (its yields each year, its gain when sold); a registered account grows at
 * the return.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
@ValidSummaryInvestmentType
public final class SummaryHoldings extends Holdings {

    public static final SummaryHoldings NONE = SummaryHoldings.builder().build();

    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money balance = Money.ZERO;

    /** Empty: the balance, no unrealized gain (AccountNormalizer). */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "54 \"adjusted cost base\"", name = "Adjusted cost base")
    Money adjustedCostBase;

    /** Net of fees. Empty: the plan's assumed return for its account's type (AccountNormalizer). */
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate annualReturnRate;

    /** A non-registered account's are taxed each year; the rest is growth. */
    @NotNull
    @Valid
    @Builder.Default
    Yields yields = Yields.NONE;

    /** What it all is, as an investment's `type`. Empty: none of those. */
    @Getter(AccessLevel.NONE)
    Investment.@Nullable Type investmentType;

    /** Optional cash held inside the account alongside the summary investments. */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Money cashBalance;

    /** Nominal interest rate a year for cashBalance. Empty: 0%. */
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate cashReturnRate;

    /** As an investment's (a non-registered account's, its holdings one): elected out at a holder's death. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
    @DecimalMin("0")
    @DecimalMax("1")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate electedOutOfSpousalRolloverShare;

    @Override
    public Type getType() {
        return Type.SUMMARY;
    }

    public Optional<Rate> findElectedOutOfSpousalRolloverShare() {
        return Optional.ofNullable(electedOutOfSpousalRolloverShare);
    }

    Optional<Money> findAdjustedCostBase() {
        return Optional.ofNullable(adjustedCostBase);
    }

    @Override
    public Optional<Rate> findAnnualReturnRate() {
        return Optional.ofNullable(annualReturnRate);
    }

    public Optional<Money> findCashBalance() {
        return Optional.ofNullable(cashBalance);
    }

    public Optional<Rate> findCashReturnRate() {
        return Optional.ofNullable(cashReturnRate);
    }

    public Optional<Investment.Type> findInvestmentType() {
        return Optional.ofNullable(investmentType);
    }

    @Override
    public Money accountBalance() {
        return balance.plus(requireNonNullElse(cashBalance, Money.ZERO));
    }

    @Override
    @SuppressWarnings("ConstantValue")
    public Money openingValue(Investment.Type type) {
        if (type == Investment.Type.CASH) {
            return requireNonNullElse(cashBalance, Money.ZERO);
        }
        return type == investmentType && balance != null ? balance : Money.ZERO;
    }

    @Override
    public List<Investment> listedInvestments() {
        return List.of();
    }

    @Override
    public Holdings normalized(Rate assumed) {
        return toBuilder()
                .annualReturnRate(findAnnualReturnRate().orElse(assumed))
                .adjustedCostBase(findAdjustedCostBase().orElse(balance))
                .build();
    }

    @Override
    public Optional<Portfolio> findPortfolio(InvestmentId summaryId, boolean taxesGains, boolean toCash) {
        boolean hasCash = cashBalance != null && cashBalance.isPositive();
        if (!taxesGains && !hasCash && !toCash) {
            return Optional.empty();
        }
        var primary = asInvestment(summaryId);
        if (!hasCash && !toCash) {
            return Optional.of(new Portfolio(List.of(primary)));
        }
        var cash = Investment.builder()
                .id(Holdings.syntheticCash(summaryId, List.of(primary)).getId())
                .balance(requireNonNullElse(cashBalance, Money.ZERO))
                .adjustedCostBase(requireNonNullElse(cashBalance, Money.ZERO))
                .annualReturnRate(requireNonNullElse(cashReturnRate, Rate.ZERO))
                .type(Investment.Type.CASH)
                .build();
        var all = List.of(primary, cash);
        return Optional.of(new Portfolio(all, new SummaryCashRule(all)));
    }

    Investment asInvestment(InvestmentId id) {
        return Investment.builder()
                .id(id)
                .balance(balance)
                .adjustedCostBase(findAdjustedCostBase()
                        .orElseThrow(() -> new IllegalStateException("Holdings " + id + " aren't normalized")))
                .annualReturnRate(findAnnualReturnRate()
                        .orElseThrow(() -> new IllegalStateException("Holdings " + id + " aren't normalized")))
                .yields(yields)
                .type(investmentType)
                .electedOutOfSpousalRolloverShare(electedOutOfSpousalRolloverShare)
                .build();
    }
}
