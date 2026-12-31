package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class NextYear {
    /** The group it is in next year (s. 256(1)); none: associated with none. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1)", name = "Associated corporations")
    @Nullable
    String associatedGroup;

    /** It ends with this year: no next year, and no part in its group's. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(5.1)", name = "Business limit reduction")
    boolean closes;
}
