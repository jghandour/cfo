package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporateOrder {

    @NotNull
    @NotBlank
    CorporationId corporationId;

    @NotEmpty
    @Builder.Default
    List<AccountId> accountIds = List.of();
}
