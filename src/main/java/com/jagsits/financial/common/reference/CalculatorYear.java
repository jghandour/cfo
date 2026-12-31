package com.jagsits.financial.common.reference;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.List;
import lombok.Builder;

/**
 * What a year's tables give a calculator.
 *
 * @param estimated some table it reads has no file for the year: the latest earlier one stands in (grown with
 *                  inflation where indexed)
 * @param provinces the provinces whose rules it has for the year, by the tables it reads; none when it reads no
 *                  province's
 */
@Builder(toBuilder = true)
public record CalculatorYear(Year year, boolean estimated, List<ProvinceYear> provinces) {

    public CalculatorYear {
        requireNonNull(year);
        provinces = List.copyOf(provinces);
    }

    public static CalculatorYearBuilder builder() {
        return new CalculatorYearBuilder().provinces(List.of());
    }

    /**
     * What a year's tables give a calculator for one province.
     *
     * @param estimated some table of the province's it reads has no file for the year
     */
    @Builder(toBuilder = true)
    public record ProvinceYear(Province province, boolean estimated) {

        public ProvinceYear {
            requireNonNull(province);
        }
    }
}
