package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A period another country credits under a social security agreement (OAS Act s. 40(1)(d)); the country is named as
 * reference/oas/agreements.json names it.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@DatePeriod.EndsAfterItStarts
public class AgreementPeriod implements Dated {

    /**
     * Only the Canada-United States agreement is modelled (docs/model/README.md, Scope): another country is refused.
     */
    @NotBlank
    @FormLine(form = Form.ISP_3550, line = "B6", name = "Residence history")
    String country;

    @NotNull
    @FormLine(form = Form.ISP_3550, line = "B6", name = "Residence history")
    LocalDate from;

    @NotNull
    @FormLine(form = Form.ISP_3550, line = "B6", name = "Residence history")
    LocalDate to;
}
