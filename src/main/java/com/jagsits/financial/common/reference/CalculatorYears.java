package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The years a calculator has tables for.
 *
 * @param thisYear        the year a request that names none is for (the API's clock)
 * @param defaultProvince where a request that names no province is taken to be (Province.DEFAULT); none for a
 *                        calculator that reads no province's rules
 */
@Builder(toBuilder = true)
public record CalculatorYears(
        List<CalculatorYear> years, Year thisYear, @Nullable Province defaultProvince) {

    public CalculatorYears {
        years = List.copyOf(years);
    }
}
