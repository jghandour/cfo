package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import org.jspecify.annotations.Nullable;

/** The capital property calculator's Schedule 6 lines A, C and D, as the T2's parts (each row in dollars). */
final class CapitalPropertyParts {

    private CapitalPropertyParts() {}

    static T2Schedule6Parts of(CapitalPropertyResponse.@Nullable Schedule6 lines) {
        return lines == null
                ? T2Schedule6Parts.NONE
                : T2Schedule6Parts.builder()
                        .shares(lines.sharesGainOrLoss())
                        .bonds(lines.bondsGainOrLoss())
                        .otherProperties(lines.otherGainOrLoss())
                        .build();
    }
}
