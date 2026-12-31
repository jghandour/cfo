package com.jagsits.financial.planning.investment;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.InvestmentId;
import java.util.List;
import java.util.Optional;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = SummaryHoldings.class, name = "SUMMARY"),
    @JsonSubTypes.Type(value = ListedHoldings.class, name = "LISTED")
})
public abstract sealed class Holdings permits SummaryHoldings, ListedHoldings {

    public enum Type {
        SUMMARY,
        LISTED
    }

    @JsonIgnore
    public abstract Type getType();

    /** None when its investments are listed, each with its own. */
    public abstract Money accountBalance();

    public abstract List<Investment> listedInvestments();

    /** What it holds of this type as the plan opens (validation reads it before normalizing: a null one is none). */
    public abstract Money openingValue(Investment.Type type);

    public abstract Optional<Rate> findAnnualReturnRate();

    public abstract Holdings normalized(Rate assumed);

    /**
     * Once normalized, the portfolio its money is in: its listed investments, or a summary as one investment
     * ({@code summaryId}) when its gains are taxed ({@code taxesGains}) or it holds cash; none for a summary otherwise,
     * which grows as a balance.
     */
    public Optional<Portfolio> findPortfolio(InvestmentId summaryId, boolean taxesGains) {
        return findPortfolio(summaryId, taxesGains, false);
    }

    /**
     * As {@link #findPortfolio(InvestmentId, boolean)}; when {@code toCash} is true and the holdings have no
     * {@link Investment.Type#CASH} holding, a zero-balance, zero-rate cash holding is appended for distributions.
     */
    public abstract Optional<Portfolio> findPortfolio(InvestmentId summaryId, boolean taxesGains, boolean toCash);

    static Investment syntheticCash(InvestmentId summaryId, List<Investment> existing) {
        String base = summaryId.value() + "-cash";
        String candidate = base;
        int suffix = 1;
        while (hasId(existing, candidate)) {
            candidate = base + "-" + suffix++;
        }
        return Investment.builder()
                .id(InvestmentId.of(candidate))
                .balance(Money.ZERO)
                .adjustedCostBase(Money.ZERO)
                .annualReturnRate(Rate.ZERO)
                .type(Investment.Type.CASH)
                .build();
    }

    private static boolean hasId(List<Investment> existing, String id) {
        for (var investment : existing) {
            if (investment.getId().value().equals(id)) {
                return true;
            }
        }
        return false;
    }

    abstract HoldingsBuilder<?, ?> toBuilder();
}
