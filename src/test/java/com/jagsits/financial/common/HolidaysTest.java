package com.jagsits.financial.common;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.HOLIDAYS;

import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The days no projection's time limit falls on yet (an Ontario time limit on the 27th of December or the 2nd of
 * January), by the files' rules.
 */
class HolidaysTest implements WithAssertions {

    private static final Holidays ONTARIO = ReferenceDataTestUtils.of()
            .read(ReferenceTable.of(HOLIDAYS, Province.ON), "holidays/on.json", Holidays.class)
            .file();
    private static final Holidays FEDERAL_LAW = ReferenceDataTestUtils.of()
            .read(ReferenceTable.of(HOLIDAYS, FEDERAL), "holidays/federal.json", Holidays.class)
            .file();

    /**
     * Legislation Act, 2006 s. 88(5): Christmas on a Saturday (2027) or a Sunday (2022) makes December 27 a holiday
     * too, the Monday after Boxing Day or the Tuesday; on a weekday (2025, a Thursday) it doesn't.
     */
    @Test
    void christmasOnAWeekend() {
        assertThat(ONTARIO.dueOn(LocalDate.parse("2027-12-25"))).isEqualTo(LocalDate.parse("2027-12-28"));
        assertThat(ONTARIO.isHoliday(LocalDate.parse("2027-12-27"))).isTrue();
        assertThat(ONTARIO.dueOn(LocalDate.parse("2022-12-25"))).isEqualTo(LocalDate.parse("2022-12-28"));
        assertThat(ONTARIO.dueOn(LocalDate.parse("2025-12-25"))).isEqualTo(LocalDate.parse("2025-12-27"));
        // Federal law has neither Boxing Day nor s. 88(5): Christmas 2027 runs to the Monday.
        assertThat(FEDERAL_LAW.dueOn(LocalDate.parse("2027-12-25"))).isEqualTo(LocalDate.parse("2027-12-27"));
    }

    /**
     * s. 88(3): New Year's Day on a Sunday (2023) makes the Monday a holiday too; federal law's runs to that Monday.
     */
    @Test
    void newYearsDayOnASunday() {
        assertThat(ONTARIO.dueOn(LocalDate.parse("2023-01-01"))).isEqualTo(LocalDate.parse("2023-01-03"));
        assertThat(FEDERAL_LAW.dueOn(LocalDate.parse("2023-01-01"))).isEqualTo(LocalDate.parse("2023-01-02"));
        assertThat(ONTARIO.isHoliday(LocalDate.parse("2028-01-03"))).isFalse();
    }
}
