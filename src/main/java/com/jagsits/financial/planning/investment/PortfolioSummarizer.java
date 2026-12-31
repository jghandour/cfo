package com.jagsits.financial.planning.investment;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.AccountId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface PortfolioSummarizer {

    PortfolioSummary summarize(PortfolioSummaryRequest request);

    @Builder(toBuilder = true)
    record PortfolioSummary(@Planner Map<AccountId, Money> balances, List<Warning> warnings)
            implements Warned<PortfolioSummary> {

        @Override
        public PortfolioSummary withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static PortfolioSummaryBuilder builder() {
            return new PortfolioSummaryBuilder().warnings(List.of());
        }

        public PortfolioSummary {
            warnings = List.copyOf(warnings);
            balances = unmodifiableMap(new LinkedHashMap<>(balances));
        }
    }

    @Builder(toBuilder = true)
    record PortfolioSummaryRequest(List<AccountInvestments> portfolios) {
        // Read from JSON unvalidated: the list, or an entry in it, may be missing.
        @SuppressWarnings("ConstantValue")
        public PortfolioSummaryRequest {
            portfolios = portfolios == null
                    ? List.of()
                    : portfolios.stream().filter(Objects::nonNull).toList();
        }

        @Builder(toBuilder = true)
        public record AccountInvestments(
                AccountId accountId, @Nullable List<Investment> investments) {
            public AccountInvestments {
                requireNonNull(accountId);
                investments = investments == null ? List.of() : List.copyOf(investments);
            }
        }
    }
}
