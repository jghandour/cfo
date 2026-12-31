package com.jagsits.financial.planning.business;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.PayrollRequest;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The payroll calculator's requests as the plan starts them, whoever asks: an employer's year of payroll and a pay of
 * it. Each side fills in what it knows (the household its salaries' pays, the corporations what an employer pays apart
 * from them, the payroll page's Fill from plan a person's first salary), so the plan builds either request here and
 * nowhere else.
 */
public final class PayrollYearRequests {

    private PayrollYearRequests() {}

    /** An employer's year: its employees' pays, with the plan's prices and wages for the years past its tables. */
    public static PayrollRequest year(
            List<PayrollRequest.Employee> employees, InflationIndex prices, InflationIndex wages) {
        return PayrollRequest.builder()
                .employees(employees)
                .prices(InflationIndexRequest.of(prices))
                .wages(InflationIndexRequest.of(wages))
                .build();
    }

    /** An employer's year as a page asks it: its employees' pays, each naming its own inflation. */
    public static PayrollRequest year(List<PayrollRequest.Employee> employees) {
        return PayrollRequest.builder().employees(employees).build();
    }

    /**
     * A pay of {@code year} to fill in, with what every pay of the employee's that year shares: their birth date, and
     * their election to stop contributing to the CPP (form CPT30), its month in the year it's made and every pay
     * stopped in the years after (CPP Act s. 12(1.1)(b)).
     *
     * @param cppElectedToStop the month the election was made in; null: none
     */
    public static PayPeriodRequest.PayPeriodRequestBuilder pay(
            Year year, LocalDate birthDate, @Nullable YearMonth cppElectedToStop) {
        var elected = Optional.ofNullable(cppElectedToStop);
        return PayPeriodRequest.builder()
                .year(year)
                .birthDate(birthDate)
                .cppElectedToStop(
                        elected.filter(month -> Year.from(month).equals(year)).orElse(null))
                .cppStopped(
                        elected.filter(month -> Year.from(month).isBefore(year)).isPresent());
    }
}
