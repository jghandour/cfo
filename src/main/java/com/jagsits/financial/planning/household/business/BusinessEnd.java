package com.jagsits.financial.planning.household.business;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import lombok.Builder;

/**
 * A sole proprietorship's cessation: the last day the owner actively carries on the business (OAS Regulations s.
 * 13(a)(ii)), feeding GIS {@code CEASED_BUSINESS} statements of estimated income (OAS Act s. 14(2), (3), (5)).
 */
@Builder(toBuilder = true)
public record BusinessEnd(PersonId personId, BusinessId businessId, LocalDate lastDay) {

    public BusinessEnd {
        requireNonNull(personId);
        requireNonNull(businessId);
        requireNonNull(lastDay);
    }
}
