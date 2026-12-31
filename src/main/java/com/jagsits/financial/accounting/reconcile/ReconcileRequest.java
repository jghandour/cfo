package com.jagsits.financial.accounting.reconcile;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A standalone corporate tax return together with optional filed/draft T2 lines per corporation to cross-check
 * against the calculator.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownFiledCorporations
public class ReconcileRequest {

    @NotNull
    @Valid
    CorporateTaxRequest taxReturn;

    @NotNull
    @Builder.Default
    Map<@NotNull CorporationId, @NotNull @Valid FiledReturn> filed = Map.of();
}
