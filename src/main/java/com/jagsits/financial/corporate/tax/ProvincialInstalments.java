package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTypes;
import java.util.Optional;
import tools.jackson.databind.annotation.JsonTypeIdResolver;

/**
 * How the corporation pays its instalments under its province's Act, an election of its own where the province's Act
 * permits choosing it apart from the federal one, its type by province.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonTypeIdResolver(ProvincialTypes.class)
public interface ProvincialInstalments {

    Province province();

    /** Which of the Act's ways it pays them. Empty: chosen as the federal option. */
    Optional<InstalmentOption> findInstalmentOption();

    /** The tax under the Act it estimates for the year, which the estimate's option pays by: only with it. */
    Optional<Money> findEstimatedTax();

    /**
     * {@code existing} with each field given here set, the rest as {@code existing} has them (where both are the same
     * province; else {@code this}).
     */
    ProvincialInstalments applyTo(ProvincialInstalments existing);
}
