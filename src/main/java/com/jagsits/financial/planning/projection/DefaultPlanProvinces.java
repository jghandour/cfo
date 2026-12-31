package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.CalculatorYear;
import com.jagsits.financial.common.reference.PublishedYears;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultPlanProvinces implements PlanProvinces {

    private final List<Calculator> personal;
    private final List<Calculator> corporate;

    private final PublishedYears publishedYears;

    @Override
    public Offered offered() {
        return Offered.builder()
                .people(List.copyOf(common(personal)))
                .corporations(List.copyOf(common(corporate)))
                .defaultProvince(Province.DEFAULT)
                .build();
    }

    private Set<Province> common(List<Calculator> calculators) {
        var year = publishedYears.current();
        var all = EnumSet.allOf(Province.class);
        calculators.forEach(c -> all.retainAll(c.provincesIn(year).stream()
                .map(CalculatorYear.ProvinceYear::province)
                .toList()));
        return all;
    }
}
