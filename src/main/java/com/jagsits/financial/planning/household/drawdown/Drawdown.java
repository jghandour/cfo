package com.jagsits.financial.planning.household.drawdown;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.funding.TopUp;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Drawdown {

    /**
     * One not listed never is (it still pays its own budget items and forced RRIF minimums). Absent: every account in
     * listed order; empty: none.
     */
    @Getter(AccessLevel.NONE)
    @Nullable
    List<@NotNull @Valid FundingEntry> sources;

    @NotNull
    @Builder.Default
    Split split = Split.IN_ORDER;

    /**
     * Whether a spousal RRSP is drawn while its withdrawals would still be attributed to the contributor (taxed as
     * their income: contributions in the year or the two before). AVOID holds it until January 1 of its first
     * attribution-free year (RRIF minimums are paid regardless, and are exempt).
     */
    @NotNull
    @Builder.Default
    SpousalAttribution spousalAttribution = SpousalAttribution.AVOID;

    @NotNull
    @Builder.Default
    TopUp topUp = TopUp.DAILY;

    @UniqueIds
    @Builder.Default
    List<@Valid IncomeTarget> incomeTargets = List.of();

    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    GisCeiling gisCeiling;

    @Builder.Default
    List<@Valid RrspDeduction> rrspDeductions = List.of();

    @Builder.Default
    List<@Valid ConversionRule> conversions = List.of();

    @Builder.Default
    List<@Valid CorporateOrder> corporations = List.of();

    public Optional<List<FundingEntry>> findSources() {
        return Optional.ofNullable(sources);
    }

    public Optional<GisCeiling> findGisCeiling() {
        return Optional.ofNullable(gisCeiling);
    }

    @JsonIgnore
    public List<FundingEntry> getSources() {
        return findSources()
                .orElseThrow(() -> new IllegalStateException("No sources until the drawdown is normalized"));
    }

    @JsonIgnore
    public List<FundingSourceId> getSourceIds() {
        return FundingRuns.of(getSources()).stream().map(FundingRuns.Run::id).toList();
    }

    public List<List<FundingEntry.Dividends>> dividendRuns(CorporationId corporationId) {
        return FundingRuns.dividends(getSources(), corporationId);
    }

    public enum Split {
        IN_ORDER,
        /** Each dollar from the owner with the lowest income so far this year until incomes are level, then evenly. */
        EQUALIZE,
        /**
         * Each draw shared by the owners' drawable balances in the group.
         */
        PROPORTIONAL;

        /**
         * With a split other than IN_ORDER, the RRSPs, RRIFs and LIFs in the order are drawn as one group, where the
         * first of them stands: shared between their (living) owners, each drawing their own accounts in this order.
         */
        FundingPolicy policy(List<FundingSourceId> order) {
            return switch (this) {
                case IN_ORDER -> new InOrderFunding(order);
                case EQUALIZE -> new GroupedFunding(order, GroupShare.EQUALIZE);
                case PROPORTIONAL -> new GroupedFunding(order, GroupShare.PROPORTIONAL);
            };
        }

        /** Where the split levels the owners' incomes, its order: what a couple's tie on net incomes is broken from. */
        List<FundingSourceId> equalizedSources(List<FundingSourceId> order) {
            return switch (this) {
                case EQUALIZE -> order;
                case IN_ORDER, PROPORTIONAL -> List.of();
            };
        }
    }

    public enum SpousalAttribution {
        AVOID,
        ALLOW
    }
}
