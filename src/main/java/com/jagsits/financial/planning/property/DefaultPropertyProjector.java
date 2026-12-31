package com.jagsits.financial.planning.property;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.person.Timeline;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class DefaultPropertyProjector implements PropertyProjector {

    @Override
    public Map<Year, Map<PropertyId, Money>> project(List<Property> properties, Timeline timeline, Market market) {
        var years = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        var values = new LinkedHashMap<PropertyId, Money>();
        properties.forEach(p -> values.put(p.getId(), p.getValue()));
        LocalDate from = timeline.startDate();
        for (Year year : timeline.years().toList()) {
            LocalDate to = year.plusYears(1).atDay(1);
            for (var property : properties) {
                var growth = property.getGrowth().between(from, to, market);
                values.put(
                        property.getId(),
                        getRequired(values, property.getId())
                                .times(growth)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
            years.put(year, new LinkedHashMap<>(values));
            from = to;
        }
        return years;
    }
}
