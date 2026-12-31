package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import java.nio.file.Path;
import java.time.Year;
import java.util.Collections;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * T4 boxes 24 and 26 as the slip's form lines give them: a year's pay up to the maximum insurable earnings and the
 * YAMPE, whether or not CPP was withheld on all of it (RC4120).
 */
class PayrollFormLinesTest implements WithAssertions {

    private static final Path WIRE_CONTRACT = Path.of("src/test/resources/scenarios/payroll/wire-contract");

    @Test
    void capsAtTheMaximums() {
        var request =
                Json.mapper().readValue(WIRE_CONTRACT.resolve("request.json").toFile(), PayrollRequest.class);
        var year = PayrollTestUtils.CALCULATOR
                .calculate(request)
                .employees()
                .getFirst()
                .t4();
        assertThat(box(year, "14")).isEqualByComparingTo(Money.of(120_000));
        assertThat(box(year, "26")).isEqualByComparingTo(Money.of(85_000));
        assertThat(box(year, "24")).isEqualByComparingTo(Money.of(68_900));
    }

    /** 26 biweekly pays of $3,000 in 2026: $78,000, under the YAMPE and over the maximum insurable earnings. */
    @Test
    void underTheYampe() {
        var pay = PayPeriodRequest.builder()
                .year(Year.of(2026))
                .frequency(Frequency.BIWEEKLY)
                .grossPay(Money.of(3_000))
                .age(40)
                .build();
        var request = PayrollRequest.builder()
                .employees(List.of(PayrollRequest.Employee.builder()
                        .pays(Collections.nCopies(26, pay))
                        .build()))
                .build();
        var year = PayrollTestUtils.calculate(request).employees().getFirst().t4();
        assertThat(box(year, "26")).isEqualByComparingTo(Money.of(78_000));
        assertThat(box(year, "24")).isEqualByComparingTo(Money.of(68_900));
    }

    private static Money box(PayrollCalculator.T4Slip year, String box) {
        return FormAmounts.of(year).stream()
                .filter(a -> a.form() == Form.T4 && a.line().equals(box))
                .map(FormAmount::amount)
                .collect(Money.summing());
    }
}
