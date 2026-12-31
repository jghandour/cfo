package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/**
 * Schedule 33's amounts at the year end (s. 181.2(3), (4)), with no partnership interest and no corporation exempt
 * from Part I.3 among those it holds. Each is a book balance, so taken at the cent; Schedule 33 writes it in dollars.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class BalanceSheet {
    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "101",
            name = "Reserves not deducted in calculating income for the year",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money reserves = Money.ZERO;

    @FormLine(form = Form.T2_SCHEDULE_33, line = "103", name = "Capital stock", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalStock = Money.ZERO;

    @FormLine(form = Form.T2_SCHEDULE_33, line = "104", name = "Retained earnings", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money retainedEarnings = Money.ZERO;

    @FormLine(form = Form.T2_SCHEDULE_33, line = "105", name = "Contributed surplus", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money contributedSurplus = Money.ZERO;

    @FormLine(form = Form.T2_SCHEDULE_33, line = "106", name = "Any other surpluses", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money otherSurpluses = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "107",
            name = "Deferred unrealized foreign exchange gains",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money deferredForeignExchangeGains = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "108",
            name = "All loans and advances to the corporation",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money loansAndAdvances = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "109",
            name = "Indebtedness represented by bonds, debentures, notes, mortgages or similar obligations",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money bondsAndMortgages = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "110",
            name = "Dividends declared but not paid before the end of the year",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendsDeclaredUnpaid = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "111",
            name = "Other indebtedness outstanding for more than 365 days",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money otherIndebtedness = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "121",
            name = "Deferred tax debit balance at the end of the year",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money deferredTaxDebit = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "122",
            name = "Deficit deducted in calculating its shareholders' equity",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money deficit = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "124",
            name = "Deferred unrealized foreign exchange losses at the end of the year",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money deferredForeignExchangeLosses = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "401",
            name = "A share of another corporation",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money sharesOfOtherCorporations = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "402",
            name = "A loan or advance to another corporation",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money loansToOtherCorporations = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "403",
            name = "A bond, debenture, note, mortgage or similar obligation of another corporation",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money bondsOfOtherCorporations = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "404",
            name = "Long-term debt of a financial institution",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money financialInstitutionLongTermDebt = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_33,
            line = "405",
            name = "A dividend payable on a share of the capital stock of another corporation",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendsReceivable = Money.ZERO;

    /** This sheet with these retained earnings (line 104), or below nil, the deficit (line 122). */
    public BalanceSheet retaining(Money earnings) {
        return toBuilder()
                .retainedEarnings(earnings.atLeastZero())
                .deficit(earnings.negate().atLeastZero())
                .build();
    }
}
