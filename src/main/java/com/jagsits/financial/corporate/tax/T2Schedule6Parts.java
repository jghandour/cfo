package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The year's dispositions as Schedule 6 totals them by part, each the sum of its rows as written (a loss negative):
 * capital property's lines A, B, C and D for ordinary dispositions. The year's own dispositions on a winding-up and
 * gifted qualifying securities (s. 38(a.1), Part 4 and line 895) are added by the calculator, not here.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class T2Schedule6Parts {

    @FormLine(
            form = Form.T2_SCHEDULE_6,
            line = "A",
            name = "Actual gain or loss from the disposition of shares",
            precision = Precision.DOLLARS)
    @NotNull
    @Builder.Default
    Money shares = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_6,
            line = "B",
            name = "Gain or loss on real estate",
            precision = Precision.DOLLARS)
    @NotNull
    @Builder.Default
    Money realEstate = Money.ZERO;

    @FormLine(form = Form.T2_SCHEDULE_6, line = "C", name = "Gain or loss on bonds", precision = Precision.DOLLARS)
    @NotNull
    @Builder.Default
    Money bonds = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_6,
            line = "D",
            name = "Gain or loss on other properties",
            precision = Precision.DOLLARS)
    @NotNull
    @Builder.Default
    Money otherProperties = Money.ZERO;

    public static final T2Schedule6Parts NONE = T2Schedule6Parts.builder().build();

    /** Each part's rows with another's (a change to them: its rows written). */
    public T2Schedule6Parts plus(T2Schedule6Parts other) {
        return new T2Schedule6Parts(
                shares.plus(other.shares),
                realEstate.plus(other.realEstate),
                bonds.plus(other.bonds),
                otherProperties.plus(other.otherProperties));
    }

    public T2Schedule6Parts minus(T2Schedule6Parts other) {
        return plus(other.negate());
    }

    public T2Schedule6Parts negate() {
        return new T2Schedule6Parts(shares.negate(), realEstate.negate(), bonds.negate(), otherProperties.negate());
    }

    Money total() {
        return shares.plus(realEstate).plus(bonds).plus(otherProperties);
    }
}
