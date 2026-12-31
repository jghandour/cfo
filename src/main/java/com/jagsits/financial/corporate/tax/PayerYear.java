package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A connected payer's figures for its taxation year in which it paid the dividend (Schedule 3's columns I and J,
 * and its own T2's line 465 and amounts CC, FF and II on page 7).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PayerYear {
    /**
     * The last day of the payer's taxation year in which it paid the dividend (ITA s. 186(1)(b): "its taxation year in
     * which it paid the dividend"; Schedule 3, Part 1: "dividends could have been received from more than one tax year
     * of the payer corporation. If so, use a separate line to provide the information according to each tax year of
     * the payer corporation"). Required with the figures of a payer that is a corporation in the request, whose own
     * return otherwise gives them: the line is then read as the holder's return gives it, for another of the payer's
     * taxation years than the one in the request, or for that one as the holder's return reported it (a holder whose
     * year ended first files before the payer's year has ended, and is reassessed once it has). May be left out for a
     * payer outside the request.
     */
    @FormLine(form = Form.T2_SCHEDULE_3, line = "220", name = "Tax year-end of the payer corporation")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearEnd;

    @FormLine(
            form = Form.T2_SCHEDULE_3,
            line = "250",
            name = "Total taxable dividends paid by connected payer corporation",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money taxableDividendsPaid = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_3,
            line = "465",
            name = "Total eligible dividends paid in the tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividendsPaid = Money.ZERO;

    @FormLine(form = Form.T2, line = "CC", name = "Eligible dividend refund", precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividendRefund = Money.ZERO;

    @FormLine(form = Form.T2, line = "FF", name = "Non-eligible dividend refund", precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonEligibleDividendRefund = Money.ZERO;

    @FormLine(
            form = Form.T2,
            line = "II",
            name = "Additional non-eligible dividend refund",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money additionalNonEligibleDividendRefund = Money.ZERO;

    /**
     * A payer's figures as its own return for the year gives them: its Schedule 3 lines 460 and 465 (the taxable and
     * eligible dividends it paid, as its elections under s. 184(3) and s. 185.1(2) leave them, in dollars as a row's
     * columns are written) and its dividend refund (CC, FF, II). For a holder whose own taxation year the request
     * holds and the payer's it doesn't: the payer's year ended on another day (s. 186(1)(b): "its taxation year in
     * which it paid the dividend").
     */
    public static PayerYear of(CorporateTax payer) {
        var refund = payer.dividendRefund();
        return builder()
                .taxableDividendsPaid(payer.schedule3().taxableDividendsPaid())
                .eligibleDividendsPaid(payer.schedule3().eligibleDividendsPaid())
                .eligibleDividendRefund(refund.eligible())
                .nonEligibleDividendRefund(refund.nonEligible())
                .additionalNonEligibleDividendRefund(refund.additionalNonEligible())
                .build();
    }

    public Optional<LocalDate> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd);
    }

    /** Schedule 3's column J, its line 784. */
    @JsonIgnore
    public Money dividendRefund() {
        return eligibleDividendRefund.plus(nonEligibleDividendRefund).plus(additionalNonEligibleDividendRefund);
    }
}
