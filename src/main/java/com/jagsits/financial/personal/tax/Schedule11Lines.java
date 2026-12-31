package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_11;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Federal Schedule 11 working lines: current-year and carried-forward tuition claimed, transferred and carried forward
 * (ITA ss. 118.5, 118.61, 118.81).
 */
@Builder(toBuilder = true)
public record Schedule11Lines(
        @FormLine(
                form = T1_SCHEDULE_11,
                line = "32000",
                name = "Eligible tuition fees paid to Canadian educational institutions",
                precision = Precision.CENTS)
        Money tuitionFees,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "9",
                name = "Unused federal tuition from your notice of assessment",
                precision = Precision.CENTS)
        Money unusedCarriedIn,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "10",
                name = "Total tuition amount available",
                precision = Precision.CENTS)
        Money totalAvailable,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "11",
                name = "Taxable income or federal tax divided by lowest rate",
                precision = Precision.CENTS)
        Money incomeLimit,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "12",
                name = "Federal non-refundable amounts before tuition",
                precision = Precision.CENTS)
        Money creditsBeforeTuition,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "13",
                name = "Tuition room before current-year and unused claims",
                precision = Precision.CENTS)
        Money room,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "14",
                name = "Unused tuition amount claimed",
                precision = Precision.CENTS)
        Money unusedClaimed,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "16",
                name = "Current-year tuition amount claimed",
                precision = Precision.CENTS)
        Money currentYearClaimed,

        @FormLine(form = T1_SCHEDULE_11, line = "17", name = "Your federal tuition amount", precision = Precision.CENTS)
        Money totalClaimed,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "20",
                name = "Total unused federal tuition amount",
                precision = Precision.CENTS)
        Money totalUnused,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "23",
                name = "Unused federal tuition amount available to transfer",
                precision = Precision.CENTS)
        Money availableToTransfer,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "32700",
                name = "Federal tuition amount transferred",
                precision = Precision.CENTS)
        Money transferred,

        @FormLine(
                form = T1_SCHEDULE_11,
                line = "25",
                name = "Unused federal tuition amount available to carry forward",
                precision = Precision.CENTS)
        Money unusedCarriedForward)
        implements Deflatable<Schedule11Lines> {

    public Schedule11Lines {
        requireNonNull(tuitionFees);
        requireNonNull(unusedCarriedIn);
        requireNonNull(totalAvailable);
        requireNonNull(incomeLimit);
        requireNonNull(creditsBeforeTuition);
        requireNonNull(room);
        requireNonNull(unusedClaimed);
        requireNonNull(currentYearClaimed);
        requireNonNull(totalClaimed);
        requireNonNull(totalUnused);
        requireNonNull(availableToTransfer);
        requireNonNull(transferred);
        requireNonNull(unusedCarriedForward);
    }

    @Override
    public Schedule11Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .tuitionFees(tuitionFees.deflate(inflationFactor))
                .unusedCarriedIn(unusedCarriedIn.deflate(inflationFactor))
                .totalAvailable(totalAvailable.deflate(inflationFactor))
                .incomeLimit(incomeLimit.deflate(inflationFactor))
                .creditsBeforeTuition(creditsBeforeTuition.deflate(inflationFactor))
                .room(room.deflate(inflationFactor))
                .unusedClaimed(unusedClaimed.deflate(inflationFactor))
                .currentYearClaimed(currentYearClaimed.deflate(inflationFactor))
                .totalClaimed(totalClaimed.deflate(inflationFactor))
                .totalUnused(totalUnused.deflate(inflationFactor))
                .availableToTransfer(availableToTransfer.deflate(inflationFactor))
                .transferred(transferred.deflate(inflationFactor))
                .unusedCarriedForward(unusedCarriedForward.deflate(inflationFactor))
                .build();
    }
}
