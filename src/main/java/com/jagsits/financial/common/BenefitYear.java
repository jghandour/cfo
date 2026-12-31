package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.IntStream;
import lombok.Builder;

/**
 * The July-to-June year benefits are paid for, named by the year it starts, and the calendar year whose income they
 * use: OAS Act s. 2 "payment period" and "base calendar year"; ITA s. 122.5(1), 122.6(1) "base taxation year" (the
 * second preceding year for January to June, the preceding year for July to December).
 */
@Builder(toBuilder = true)
public record BenefitYear(Year startYear) implements Comparable<BenefitYear> {

    public BenefitYear {
        requireNonNull(startYear);
    }

    public static BenefitYear of(YearMonth month) {
        Year year = Year.from(month);
        return starting(month.getMonth().compareTo(Month.JULY) >= 0 ? year : year.minusYears(1));
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static BenefitYear starting(Year startYear) {
        return BenefitYear.builder().startYear(startYear).build();
    }

    @Override
    @JsonValue
    public Year startYear() {
        return startYear;
    }

    public Year baseYear() {
        return startYear.minusYears(1);
    }

    public YearMonth firstMonth() {
        return startYear.atMonth(Month.JULY);
    }

    public List<YearMonth> months() {
        YearMonth first = firstMonth();
        return IntStream.range(0, 12).mapToObj(first::plusMonths).toList();
    }

    public BenefitYear next() {
        return starting(startYear.plusYears(1));
    }

    @Override
    public int compareTo(BenefitYear other) {
        return startYear.compareTo(other.startYear);
    }
}
