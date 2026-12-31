package com.jagsits.financial.planning.household.drawdown;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Span;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = FundingEntry.Account.class, name = "ACCOUNT"),
    @JsonSubTypes.Type(value = FundingEntry.Dividends.class, name = "DIVIDENDS"),
    @JsonSubTypes.Type(value = FundingEntry.Debt.class, name = "DEBT")
})
public sealed interface FundingEntry {

    FundingSourceId source();

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Account implements FundingEntry {

        @NotNull
        @NotBlank
        AccountId accountId;

        @Override
        public FundingSourceId source() {
            return accountId;
        }
    }

    /** A revolving household credit facility (LOC, PLOC, HELOC) drawn on demand to fund shortfalls. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Debt implements FundingEntry {

        @NotNull
        @NotBlank
        DebtId debtId;

        @Override
        public FundingSourceId source() {
            return debtId;
        }
    }

    /**
     * A corporation's entries type its year's dividends, in order; one with none pays capital up to the CDA, then
     * eligible up to the GRIP, then non-eligible.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Dividends implements FundingEntry {

        @NotNull
        @NotBlank
        CorporationId corporationId;

        @NotNull
        DividendPool pool;

        /**
         * From the year this falls in; empty: from the start.
         */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        PlanDate starts;

        /**
         * Until the year before this falls in (its last day's year when that's December 31); empty: to the end.
         */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        PlanDate ends;

        @Override
        public FundingSourceId source() {
            return corporationId;
        }

        public Optional<PlanDate> findStarts() {
            return Optional.ofNullable(starts);
        }

        public Optional<PlanDate> findEnds() {
            return Optional.ofNullable(ends);
        }

        @JsonIgnore
        public Span getSpan() {
            return Span.builder().starts(starts).ends(ends).build();
        }

        public Dividends withSpan(Span span) {
            return toBuilder().starts(span.starts()).ends(span.ends()).build();
        }

        public boolean appliesIn(Year year) {
            return getSpan().covers(year);
        }
    }
}
