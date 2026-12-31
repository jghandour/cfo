package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The year's claims, each "such part as the corporation claims" of what the Act allows. The corporate request's, named as
 * the MCP schema's {@code $defs} name them, beside {@code TaxpayerIncome.Claims} of the personal calculator.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Claims {
    static final Claims MOST = Claims.builder().build();

    /** Empty: nil with nothing to claim; with something, chosen (the most the year can use, after those before). */
    @FormLine(
            form = Form.T2_SCHEDULE_2,
            line = "260",
            name = "Amount applied in the current year against taxable income",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money donations;

    /**
     * In full (the T2's line 332 is the allowable part). Empty: nil with nothing to claim; with something, chosen (the
     * most the year can use).
     */
    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "225",
            name = "Capital losses from previous tax years applied against the current-year net capital gain",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money capitalLosses;

    /** Empty: nil with nothing to claim; with something, chosen (the most the year can use, after those before). */
    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "130",
            name = "Non-capital losses of previous tax years applied in the current tax year",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money nonCapitalLosses;

    /** Claimed to reduce its Part IV tax (s. 186(1)(c), (d)), of what line 130 leaves. */
    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "135",
            name =
                    "Current and previous years non-capital losses applied against current-year taxable dividends subject to Part IV tax",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLossesForPartIV = Money.ZERO;

    /**
     * The foreign tax on its foreign income from property it deducts from that income (s. 20(12)), at most that tax.
     * Empty: what the credits leave of it, unless deducting it raises its Part I tax.
     */
    @FormLine(
            form = Form.T2_SCHEDULE_1,
            line = "407",
            name = "Foreign non-business tax deduction under subsection 20(12)",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money foreignNonBusinessIncomeTaxDeducted;

    /**
     * The part of the foreign tax left after line 407 it claims as the federal credit (s. 126(1)(a)): the credit is the
     * least of it and what s. 126(1) allows (Schedule 21's column 1I); past that, it's taken to that with a warning.
     * Empty: nil with no foreign tax paid; with some, chosen (the most it allows). The province's credit reads the most
     * it allows, whatever is claimed.
     */
    @FormLine(
            form = Form.T2,
            line = "632",
            name = "Federal foreign non-business income tax credit",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money foreignTaxCredit;

    @NotNull
    @Valid
    @Builder.Default
    CarryBack carryBack = CarryBack.NONE;

    public Optional<Money> findDonations() {
        return Optional.ofNullable(donations);
    }

    public Optional<Money> findCapitalLosses() {
        return Optional.ofNullable(capitalLosses);
    }

    public Optional<Money> findNonCapitalLosses() {
        return Optional.ofNullable(nonCapitalLosses);
    }

    public Optional<Money> findForeignNonBusinessIncomeTaxDeducted() {
        return Optional.ofNullable(foreignNonBusinessIncomeTaxDeducted);
    }

    public Optional<Money> findForeignTaxCredit() {
        return Optional.ofNullable(foreignTaxCredit);
    }
}
