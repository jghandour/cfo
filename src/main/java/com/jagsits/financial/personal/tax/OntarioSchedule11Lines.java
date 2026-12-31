package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.ON_S11;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Schedule ON(S11) working lines: unused Ontario tuition and education amounts claimed and carried forward (Taxation
 * Act, 2007 s. 9(14)).
 */
@Builder(toBuilder = true)
public record OntarioSchedule11Lines(
        @FormLine(
                form = ON_S11,
                line = "1",
                name = "Unused Ontario tuition and education amounts from your notice of assessment",
                precision = Precision.CENTS)
        Money unusedCarriedIn,

        @FormLine(
                form = ON_S11,
                line = "2",
                name = "Taxable income or Ontario tax divided by lowest rate",
                precision = Precision.CENTS)
        Money incomeLimit,

        @FormLine(
                form = ON_S11,
                line = "3",
                name = "Ontario non-refundable amounts before tuition",
                precision = Precision.CENTS)
        Money creditsBeforeTuition,

        @FormLine(form = ON_S11, line = "4", name = "Ontario tuition room", precision = Precision.CENTS)
        Money room,

        @FormLine(
                form = ON_S11,
                line = "5",
                name = "Unused Ontario tuition and education amounts claimed",
                precision = Precision.CENTS)
        Money claimed,

        @FormLine(
                form = ON_S11,
                line = "8",
                name = "Unused provincial tuition and education amounts available to carry forward",
                precision = Precision.CENTS)
        Money unusedCarriedForward)
        implements Deflatable<OntarioSchedule11Lines> {

    public OntarioSchedule11Lines {
        requireNonNull(unusedCarriedIn);
        requireNonNull(incomeLimit);
        requireNonNull(creditsBeforeTuition);
        requireNonNull(room);
        requireNonNull(claimed);
        requireNonNull(unusedCarriedForward);
    }

    @Override
    public OntarioSchedule11Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .unusedCarriedIn(unusedCarriedIn.deflate(inflationFactor))
                .incomeLimit(incomeLimit.deflate(inflationFactor))
                .creditsBeforeTuition(creditsBeforeTuition.deflate(inflationFactor))
                .room(room.deflate(inflationFactor))
                .claimed(claimed.deflate(inflationFactor))
                .unusedCarriedForward(unusedCarriedForward.deflate(inflationFactor))
                .build();
    }
}
