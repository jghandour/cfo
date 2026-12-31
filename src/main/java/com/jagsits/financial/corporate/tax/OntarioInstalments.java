package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Ontario's instalments, paid "in accordance with one of the following subparagraphs" of the Taxation Act, 2007 s.
 * 116(1) paragraph 1 (or (1.1)'s by quarters): under s. 116(4), while a collection agreement is in effect and federal
 * instalments are required, the corresponding federal method must be used; an independent option applies only when no
 * federal instalments are required.
 */
@JsonTypeName("ON")
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OntarioInstalments implements ProvincialInstalments {

    /** Which of s. 116(1) paragraph 1's (and (1.1)'s) subparagraphs (i) to (iii) it pays by. */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(1)", name = "Instalments")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(1.1)", name = "Small-CCPC instalments")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    InstalmentOption instalmentOption;

    /**
     * "The amount estimated by it to be the total of its taxes payable under this Act for the year" (s. 116(1)
     * paragraph 1 i, T7B-CORP Worksheet 1's I): only with that option.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(1)", name = "Instalments")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money estimatedTax;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public Optional<InstalmentOption> findInstalmentOption() {
        return Optional.ofNullable(instalmentOption);
    }

    @Override
    public Optional<Money> findEstimatedTax() {
        return Optional.ofNullable(estimatedTax);
    }

    @Override
    public ProvincialInstalments applyTo(ProvincialInstalments existing) {
        if (existing.province() != Province.ON) {
            return this;
        }
        return OntarioInstalments.builder()
                .instalmentOption(findInstalmentOption()
                        .or(existing::findInstalmentOption)
                        .orElse(null))
                .estimatedTax(findEstimatedTax().or(existing::findEstimatedTax).orElse(null))
                .build();
    }
}
