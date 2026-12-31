package com.jagsits.financial.corporate.tax;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Actual instalment payments made on account of the taxation year's corporate tax (T2 line 840; ITA ss. 161(2), (2.2),
 * 163.1). Present with an empty {@code payments} list means no instalments were paid, distinct from omitting the field
 * on {@link CorporateTaxYear} (which assumes perfect on-time compliance).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class ActualInstalments {

    @NotNull
    @Builder.Default
    List<@NotNull @Valid InstalmentPayment> payments = List.of();
}
