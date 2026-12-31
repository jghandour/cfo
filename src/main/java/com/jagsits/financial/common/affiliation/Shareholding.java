package com.jagsits.financial.common.affiliation;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Shareholding {
    /** An individual or a corporation of the request. */
    @NotNull
    @NotBlank
    PartyId holderId;

    @NotNull
    @NotBlank
    ShareClassId shareClassId;

    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)", name = "Control, etc.")
    @NotNull
    @Positive
    BigDecimal shares;
}
