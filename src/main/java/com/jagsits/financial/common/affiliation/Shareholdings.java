package com.jagsits.financial.common.affiliation;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.UniqueIds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/** A corporation's share classes and who holds them: what control (s. 251.1(3), 256(1.2)) is drawn from. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ConsistentHoldings
public class Shareholdings {
    @NotNull
    @NotBlank
    CorporationId corporationId;

    @NotEmpty
    @UniqueIds
    @Builder.Default
    List<@Valid ShareClass> shareClasses = List.of();

    @Builder.Default
    List<@Valid Shareholding> shareholders = List.of();
}
