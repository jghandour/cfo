package com.jagsits.financial.planning.investment;

import static org.apache.commons.collections4.CollectionUtils.emptyIfNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import java.util.LinkedHashMap;
import java.util.Objects;

class DefaultPortfolioSummarizer implements PortfolioSummarizer {

    @Override
    // Unvalidated partial UI rows may contain null portfolios, investments, or balances.
    @SuppressWarnings("ConstantValue")
    public PortfolioSummary summarize(PortfolioSummaryRequest request) {
        var balances = new LinkedHashMap<AccountId, Money>();
        emptyIfNull(request.portfolios()).stream()
                .filter(p -> p != null && p.accountId() != null)
                .forEach(p -> balances.put(
                        p.accountId(),
                        emptyIfNull(p.investments()).stream()
                                .filter(Objects::nonNull)
                                .map(Investment::getBalance)
                                .filter(Objects::nonNull)
                                .collect(Money.summing())));
        return PortfolioSummary.builder().balances(balances).build();
    }
}
