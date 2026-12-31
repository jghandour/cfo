package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1_FEDERAL_WORKSHEET;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_9;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Schedule 9's working lines, the federal credit on the gifts claimed in its tiers (ITA s. 118.1(3)): the first $200
 * at the lowest rate, the rest at the top rate on the part up to taxable income over the top bracket's threshold, and
 * at the rate above the first tier on what's left. Lines 20 to 22 add up to line 34900.
 */
@Builder(toBuilder = true)
public record Schedule9Lines(
        @FormLine(form = T1_SCHEDULE_9, line = "13", name = "Gifts up to the first tier", precision = Precision.CENTS)
        Money firstTier,

        @FormLine(form = T1_SCHEDULE_9, line = "14", name = "Gifts above the first tier", precision = Precision.CENTS)
        Money aboveFirstTier,

        @FormLine(
                form = T1_SCHEDULE_9,
                line = "19",
                name = "Taxable income above the income threshold",
                precision = Precision.CENTS)
        Money taxableIncomeAboveThreshold,

        @FormLine(
                form = T1_SCHEDULE_9,
                line = "F",
                name = "Gifts above the first tier at the top rate",
                precision = Precision.CENTS)
        Money atTopRate,

        @FormLine(form = T1_SCHEDULE_9, line = "20", name = "Credit at the top rate", precision = Precision.CENTS)
        Money topRateCredit,

        @FormLine(
                form = T1_SCHEDULE_9,
                line = "G",
                name = "Gifts above the first tier at the rate above it",
                precision = Precision.CENTS)
        Money atAboveFirstTierRate,

        @FormLine(
                form = T1_SCHEDULE_9,
                line = "21",
                name = "Credit at the rate above the first tier",
                precision = Precision.CENTS)
        Money aboveFirstTierCredit,

        @FormLine(form = T1_SCHEDULE_9, line = "22", name = "Credit on the first tier", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "34990 line 2",
                name = "Amount from line 22 of your Schedule 9",
                precision = Precision.CENTS)
        Money firstTierCredit)
        implements Deflatable<Schedule9Lines> {

    static final Schedule9Lines NONE = Schedule9Lines.builder()
            .firstTier(Money.ZERO)
            .aboveFirstTier(Money.ZERO)
            .taxableIncomeAboveThreshold(Money.ZERO)
            .atTopRate(Money.ZERO)
            .topRateCredit(Money.ZERO)
            .atAboveFirstTierRate(Money.ZERO)
            .aboveFirstTierCredit(Money.ZERO)
            .firstTierCredit(Money.ZERO)
            .build();

    public Schedule9Lines {
        requireNonNull(firstTier);
        requireNonNull(aboveFirstTier);
        requireNonNull(taxableIncomeAboveThreshold);
        requireNonNull(atTopRate);
        requireNonNull(topRateCredit);
        requireNonNull(atAboveFirstTierRate);
        requireNonNull(aboveFirstTierCredit);
        requireNonNull(firstTierCredit);
    }

    /** Line 23: the credit, line 34900. */
    @FormLine(form = T1_SCHEDULE_9, line = "23", name = "Allowable donations", precision = Precision.CENTS)
    Money credit() {
        return firstTierCredit.plus(topRateCredit).plus(aboveFirstTierCredit);
    }

    @Override
    public Schedule9Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .firstTier(firstTier.deflate(inflationFactor))
                .aboveFirstTier(aboveFirstTier.deflate(inflationFactor))
                .taxableIncomeAboveThreshold(taxableIncomeAboveThreshold.deflate(inflationFactor))
                .atTopRate(atTopRate.deflate(inflationFactor))
                .topRateCredit(topRateCredit.deflate(inflationFactor))
                .atAboveFirstTierRate(atAboveFirstTierRate.deflate(inflationFactor))
                .aboveFirstTierCredit(aboveFirstTierCredit.deflate(inflationFactor))
                .firstTierCredit(firstTierCredit.deflate(inflationFactor))
                .build();
    }
}
