package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_8;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Federal Schedule 8: Part 3a's summary lines for CPP contributions through employment income (base contributions to T1
 * line 30800, enhanced deduction to line 22215, overpayment to line 44800), and Part 4's or Part 5's on self-employed
 * earnings (CPP Act s. 10: lines 31000, 22200 and 42100 are the T1's), payroll's figures.
 */
@Builder(toBuilder = true)
public record Schedule8Lines(
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "25",
                name = "Base CPP contributions through employment income",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "36",
                name = "Base CPP contributions through employment income",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 5 line 57",
                name = "Base CPP contributions through employment income",
                precision = Precision.CENTS)
        Money baseContributions,

        @FormLine(
                form = T1_SCHEDULE_8,
                line = "28",
                name = "Deduction for CPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "48",
                name = "Deduction for CPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 5 line 69",
                name = "Deduction for CPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        Money enhancedDeduction,

        @FormLine(form = T1_SCHEDULE_8, line = "29", name = "CPP overpayment", precision = Precision.CENTS)
        @FormLine(form = T1_SCHEDULE_8, line = "Part 5 line 50", name = "CPP overpayment", precision = Precision.CENTS)
        Money overpayment,

        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 4 line 1",
                name = "Pensionable net self-employment earnings",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 5 line 1",
                name = "Pensionable net self-employment earnings",
                precision = Precision.CENTS)
        Money selfEmployedEarnings,

        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 4 line 10",
                name = "Required base contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 5 line 43",
                name = "Required base contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        Money selfEmployedBaseContributions,

        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 4 line 11",
                name = "Required first additional contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 5 line 44",
                name = "Required first additional contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        Money selfEmployedFirstAdditionalContributions,

        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 4 line 12",
                name = "Required second additional contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "Part 5 line 45",
                name = "Required second additional contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        Money selfEmployedSecondAdditionalContributions)
        implements Deflatable<Schedule8Lines> {

    public Schedule8Lines {
        requireNonNull(baseContributions);
        requireNonNull(enhancedDeduction);
        requireNonNull(overpayment);
        requireNonNull(selfEmployedEarnings);
        requireNonNull(selfEmployedBaseContributions);
        requireNonNull(selfEmployedFirstAdditionalContributions);
        requireNonNull(selfEmployedSecondAdditionalContributions);
    }

    public static Schedule8LinesBuilder builder() {
        return new Schedule8LinesBuilder()
                .baseContributions(Money.ZERO)
                .enhancedDeduction(Money.ZERO)
                .overpayment(Money.ZERO)
                .selfEmployedEarnings(Money.ZERO)
                .selfEmployedBaseContributions(Money.ZERO)
                .selfEmployedFirstAdditionalContributions(Money.ZERO)
                .selfEmployedSecondAdditionalContributions(Money.ZERO);
    }

    /** The contributions required on the self-employed earnings (s. 10): Part 4 line 14, Part 5 line 47. */
    @JsonIgnore
    @FormLine(
            form = T1_SCHEDULE_8,
            line = "Part 4 line 14",
            name = "CPP contributions payable on self-employment income and other earnings",
            precision = Precision.CENTS)
    @FormLine(form = T1_SCHEDULE_8, line = "Part 5 line 47", name = "Line 43 plus line 46", precision = Precision.CENTS)
    public Money selfEmployedContributions() {
        return selfEmployedBaseContributions
                .plus(selfEmployedFirstAdditionalContributions)
                .plus(selfEmployedSecondAdditionalContributions);
    }

    @Override
    public Schedule8Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .baseContributions(baseContributions.deflate(inflationFactor))
                .enhancedDeduction(enhancedDeduction.deflate(inflationFactor))
                .overpayment(overpayment.deflate(inflationFactor))
                .selfEmployedEarnings(selfEmployedEarnings.deflate(inflationFactor))
                .selfEmployedBaseContributions(selfEmployedBaseContributions.deflate(inflationFactor))
                .selfEmployedFirstAdditionalContributions(
                        selfEmployedFirstAdditionalContributions.deflate(inflationFactor))
                .selfEmployedSecondAdditionalContributions(
                        selfEmployedSecondAdditionalContributions.deflate(inflationFactor))
                .build();
    }
}
