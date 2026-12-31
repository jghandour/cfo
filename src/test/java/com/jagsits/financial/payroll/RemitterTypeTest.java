package com.jagsits.financial.payroll;

import static com.jagsits.financial.payroll.RemitterType.*;

import com.jagsits.financial.common.Federal;
import com.jagsits.financial.common.Holidays;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Remittance due dates by remitter type (Income Tax Regulations s. 108), with the federal holidays (Interpretation Act
 * s. 26, s. 35(1)).
 */
class RemitterTypeTest implements WithAssertions {

    private static Holidays holidays() {
        return ReferenceDataTestUtils.of()
                .read(
                        ReferenceTable.of(ReferenceTable.Type.HOLIDAYS, Federal.FEDERAL),
                        "holidays/federal.json",
                        Holidays.class)
                .file();
    }

    private static Holidays ontarioHolidays() {
        return ReferenceDataTestUtils.of()
                .read(ReferenceTable.of(ReferenceTable.Type.HOLIDAYS, Province.ON), "holidays/on.json", Holidays.class)
                .file();
    }

    /**
     * Monday February 15, 2027 is Family Day, Ontario's holiday (Legislation Act, 2006 s. 88) and not Canada's: an
     * Employer Health Tax instalment due that day (Reg. 319 s. 2, January's) is payable Tuesday the 16th (s. 89(1)), a
     * PD7A remittance due that day (Reg. 108(1), January's) stays.
     */
    @Test
    void familyDayMovesOnlyOntariosDays() {
        assertThat(ontarioHolidays().dueOn(LocalDate.parse("2027-02-15"))).isEqualTo(LocalDate.parse("2027-02-16"));
        assertThat(REGULAR.remittanceDue(LocalDate.parse("2027-01-29"), holidays()))
                .isEqualTo(LocalDate.parse("2027-02-15"));
    }

    @Test
    void dueDates() {
        var holidays = holidays();
        assertThat(QUARTERLY.remittanceDue(LocalDate.parse("2026-02-27"), holidays))
                .isEqualTo(LocalDate.parse("2026-04-15"));
        assertThat(QUARTERLY.remittanceDue(LocalDate.parse("2026-12-15"), holidays))
                .isEqualTo(LocalDate.parse("2027-01-15"));
        assertThat(REGULAR.remittanceDue(LocalDate.parse("2026-12-31"), holidays))
                .isEqualTo(LocalDate.parse("2027-01-15"));
        // November 15, 2026 is a Sunday: due then, payable the next day (s. 26).
        assertThat(REGULAR.remittanceDue(LocalDate.parse("2026-10-30"), holidays))
                .isEqualTo(LocalDate.parse("2026-11-15"));
        assertThat(holidays.dueOn(LocalDate.parse("2026-11-15"))).isEqualTo(LocalDate.parse("2026-11-16"));
        assertThat(ACCELERATED_THRESHOLD_1.remittanceDue(LocalDate.parse("2026-03-15"), holidays))
                .isEqualTo(LocalDate.parse("2026-03-25"));
        assertThat(ACCELERATED_THRESHOLD_1.remittanceDue(LocalDate.parse("2026-03-16"), holidays))
                .isEqualTo(LocalDate.parse("2026-04-10"));
        // Christmas Day, a Friday: due then, payable the Saturday after, not a holiday.
        assertThat(ACCELERATED_THRESHOLD_1.remittanceDue(LocalDate.parse("2026-12-15"), holidays))
                .isEqualTo(LocalDate.parse("2026-12-25"));
        assertThat(holidays.dueOn(LocalDate.parse("2026-12-25"))).isEqualTo(LocalDate.parse("2026-12-26"));
        // Friday the 16th, in the 15th to the 21st (a Wednesday): Thursday, Friday, Monday.
        assertThat(ACCELERATED_THRESHOLD_2.remittanceDue(LocalDate.parse("2026-10-16"), holidays))
                .isEqualTo(LocalDate.parse("2026-10-26"));
        // The 7th itself ends its period (a Wednesday): Thursday, Friday, then Thanksgiving Monday skipped: Tuesday.
        assertThat(ACCELERATED_THRESHOLD_2.remittanceDue(LocalDate.parse("2026-10-07"), holidays))
                .isEqualTo(LocalDate.parse("2026-10-13"));
        // Friday the 30th, in the 22nd to the 31st (a Saturday): Monday, Tuesday, Wednesday.
        assertThat(ACCELERATED_THRESHOLD_2.remittanceDue(LocalDate.parse("2026-10-30"), holidays))
                .isEqualTo(LocalDate.parse("2026-11-04"));
        // December 31 (a Thursday): New Year's Day, the weekend skipped: Monday, Tuesday, Wednesday.
        assertThat(ACCELERATED_THRESHOLD_2.remittanceDue(LocalDate.parse("2026-12-28"), holidays))
                .isEqualTo(LocalDate.parse("2027-01-06"));
    }

    @Test
    void theFederalHolidays() {
        var holidays = holidays();
        // 2026: Easter April 5, Victoria Day May 18, Canada Day a Wednesday, Labour Day September 7, Thanksgiving
        // October 12.
        assertThat(holidays.isHoliday(LocalDate.parse("2026-01-01"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-04-03"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-04-06"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-05-18"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-07-01"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-09-07"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-09-30"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-10-12"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-11-11"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-12-25"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2026-12-26"))).isFalse();
        // July 1, 2029 is a Sunday: Canada Day is July 2 (Holidays Act s. 2(2)); Easter 2027 is March 28.
        assertThat(holidays.isHoliday(LocalDate.parse("2029-07-02"))).isTrue();
        assertThat(holidays.isHoliday(LocalDate.parse("2027-03-26"))).isTrue();
    }
}
