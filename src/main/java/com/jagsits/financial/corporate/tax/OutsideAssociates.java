package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import java.time.Year;
import java.util.Collection;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The associated corporations a request doesn't hold, together (s. 125(3), (5.1)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OutsideAssociates {
    /**
     * The percentages the group's Schedule 23 for the calendar year assigns them, together (column 5; s. 125(3)).
     * Empty: where the members give their own percentages, those are taken as the agreement's and this counts as none
     * in s. 125(3)(a)'s total; where the policy chooses the members' percentages (the policy's
     * business limit agreement), the request doesn't know what the agreement assigns them, which isn't
     * nil, and the members get nil (s. 125(2)).
     */
    @FormLine(form = Form.T2_SCHEDULE_23, line = "5", name = "Percentage of the business limit")
    @DecimalMin("0")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate businessLimitShare;

    /** Theirs for their taxation years ending in the preceding calendar year (s. 125(5.1)(b)). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money adjustedAggregateInvestmentIncome = Money.ZERO;

    /** Theirs for their last taxation years ending in the preceding calendar year (s. 125(5.1)(a)(iii)). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "181.2(1)", name = "Taxable capital employed in Canada")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money taxableCapital = Money.ZERO;

    /** Theirs for their taxation years ending in this year (s. 157(1.3)(b)). Empty: not known. */
    @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money taxableIncomeThisYear;

    /**
     * Theirs for their last taxation years ending in the preceding calendar year, before the losses carried back to
     * them (s. 157(1.3)(b); s. 248(1) "balance-due day" (d)(i)(C)(II)). Empty: not known.
     */
    @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money taxableIncomeLastYear;

    /** Their business limits for those years, each its own (s. 248(1) "business limit"). Empty: not known. */
    @FormLine(
            form = Form.T2,
            line = "428",
            name = "Reduced business limit after assignment",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money businessLimitLastYear;

    /** Theirs for their taxation years ending in this year (s. 157(1.4)(b)). Empty: not known. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "181.2(1)", name = "Taxable capital employed in Canada")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money taxableCapitalThisYear;

    /**
     * Members of a group filed in another request, together, as the request filing them takes them: their
     * percentages of the group's business limit as their years give them (one giving none: not known, {@link
     * #totalShare}), their adjusted aggregate investment income for their taxation years that ended in the calendar
     * year before {@code year} and their taxable capital employed in Canada for the last of them (s. 125(3), (5.1)).
     */
    public static OutsideAssociates of(Year year, Collection<CorporateTaxYear> members) {
        return builder()
                .businessLimitShare(totalShare(members.stream().map(CorporateTaxYear::findBusinessLimitShare)))
                .adjustedAggregateInvestmentIncome(members.stream()
                        .map(c -> c.adjustedAggregateInvestmentIncomeOfPrecedingCalendarYear(year))
                        .collect(Money.summing()))
                .taxableCapital(members.stream()
                        .map(c -> c.taxableCapitalOfPrecedingCalendarYear(year))
                        .collect(Money.summing()))
                .build();
    }

    /**
     * The total of the percentages the agreement assigns several corporations (Schedule 23 column 5): not known where
     * one of them isn't; nil for none.
     */
    public static @Nullable Rate totalShare(Stream<Optional<Rate>> shares) {
        var all = shares.toList();
        return all.stream().anyMatch(Optional::isEmpty)
                ? null
                : all.stream().map(Optional::orElseThrow).reduce(Rate.ZERO, Rate::plus);
    }

    public Optional<Rate> findBusinessLimitShare() {
        return Optional.ofNullable(businessLimitShare);
    }

    public Optional<Money> findTaxableIncomeThisYear() {
        return Optional.ofNullable(taxableIncomeThisYear);
    }

    public Optional<Money> findTaxableIncomeLastYear() {
        return Optional.ofNullable(taxableIncomeLastYear);
    }

    public Optional<Money> findBusinessLimitLastYear() {
        return Optional.ofNullable(businessLimitLastYear);
    }

    public Optional<Money> findTaxableCapitalThisYear() {
        return Optional.ofNullable(taxableCapitalThisYear);
    }
}
