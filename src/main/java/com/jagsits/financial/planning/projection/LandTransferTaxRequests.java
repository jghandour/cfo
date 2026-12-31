package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.planning.property.Property;
import com.jagsits.financial.realty.LandTransferTaxCalculator;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import java.time.LocalDate;

/** The single request-building seam from the projection to {@link LandTransferTaxCalculator}. */
final class LandTransferTaxRequests {

    private LandTransferTaxRequests() {}

    static LandTransferTaxRequest forPurchase(
            Province province, LocalDate purchaseDate, Money purchasePrice, Property.Purchase purchase) {
        return LandTransferTaxRequest.builder()
                .province(province)
                .date(purchaseDate)
                .valueOfTheConsideration(purchasePrice)
                .provincial(purchase.findProvincial().orElse(null))
                .build();
    }
}
