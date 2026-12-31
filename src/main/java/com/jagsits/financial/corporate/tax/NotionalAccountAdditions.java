package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import lombok.Builder;
import lombok.With;

@With
@Builder(toBuilder = true)
public record NotionalAccountAdditions(
        T2Schedule53Additions grip,
        T2Schedule3Additions eligibleRdtoh,
        T2Schedule3Additions nonEligibleRdtoh,
        T2Schedule89Additions cda)
        implements Deflatable<NotionalAccountAdditions> {

    public NotionalAccountAdditions {
        requireNonNull(grip);
        requireNonNull(eligibleRdtoh);
        requireNonNull(nonEligibleRdtoh);
        requireNonNull(cda);
    }

    @Override
    public NotionalAccountAdditions deflate(Factor inflationFactor) {
        return NotionalAccountAdditions.builder()
                .grip(grip.deflate(inflationFactor))
                .eligibleRdtoh(eligibleRdtoh.deflate(inflationFactor))
                .nonEligibleRdtoh(nonEligibleRdtoh.deflate(inflationFactor))
                .cda(cda.deflate(inflationFactor))
                .build();
    }
}
