package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.SortedSet;

public interface PublishedYears {

    SortedSet<Year> years();

    Year current();

    default CalculatorYears of(Calculator calculator) {
        var years = calculator.years(years(), current());
        return CalculatorYears.builder()
                .years(years)
                .thisYear(current())
                .defaultProvince(years.stream().anyMatch(y -> !y.provinces().isEmpty()) ? Province.DEFAULT : null)
                .build();
    }
}
