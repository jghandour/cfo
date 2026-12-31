package com.jagsits.financial.realty;

import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Ontario-specific land transfer tax facts: the number of single family residences (Land Transfer Tax Act s. 2(1)(b))
 * and first-time homebuyer refund purchasers (s. 9.2).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@JsonTypeName("ON")
public class OntarioPurchase implements LandTransferTaxCalculator.ProvincialPurchase {

    static final int DEFAULT_SINGLE_FAMILY_RESIDENCES = 1;

    /** Number of single family residences contained in the land conveyed (0 for vacant land or commercial). */
    @NotNull
    @Min(0)
    @Builder.Default
    @Statute(act = Act.ONTARIO_LAND_TRANSFER_TAX_ACT, section = "2(1)", name = "Land transfer tax")
    Integer singleFamilyResidences = DEFAULT_SINGLE_FAMILY_RESIDENCES;

    /** Whether the land is situated in the City of Toronto and subject to Toronto Municipal Land Transfer Tax. */
    @Builder.Default
    boolean toronto = false;

    /**
     * Transferees claiming (or sharing in) the Ontario first-time homebuyer refund (s. 9.2(3)). Each entry gives a
     * transferee's share of the property and whether that share qualifies (the purchaser's own share under s. 9.2(3)(a)
     * or their spouse's share under s. 9.2(3)(b)).
     */
    @NotNull
    @Builder.Default
    @Statute(act = Act.ONTARIO_LAND_TRANSFER_TAX_ACT, section = "9.2(3)", name = "First-time purchaser share")
    List<@NotNull @Valid FirstTimePurchaser> firstTimePurchasers = List.of();

    @Override
    public Province province() {
        return Province.ON;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class FirstTimePurchaser {

        /** Ownership share acquired under the conveyance (0 to 1). */
        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1")
        @Statute(act = Act.ONTARIO_LAND_TRANSFER_TAX_ACT, section = "9.2(3)", name = "First-time purchaser share")
        Rate share;

        /** Whether this share qualifies for the first-time homebuyer refund under s. 9.2(1)-(4.1). */
        @Builder.Default
        boolean qualifying = true;
    }
}
