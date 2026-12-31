package com.jagsits.financial.planning.property;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.person.Timeline;
import java.time.Year;
import java.util.List;
import java.util.Map;

public interface PropertyProjector {
    /** year → propertyId → value on December 31. */
    Map<Year, Map<PropertyId, Money>> project(List<Property> properties, Timeline timeline, Market market);
}
