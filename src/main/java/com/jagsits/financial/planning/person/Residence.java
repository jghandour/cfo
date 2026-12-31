package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.Province;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Builder;

@Builder(toBuilder = true)
public record Residence(@NotNull LocalDate from, @NotNull Province province) {}
