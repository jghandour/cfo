package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Holidays;
import java.time.DayOfWeek;
import java.time.LocalDate;

/** Income Tax Regulations s. 108. */
public enum RemitterType {
    /** With a perfect compliance history (CRA confirms eligibility). */
    QUARTERLY,
    REGULAR,
    ACCELERATED_THRESHOLD_1,
    ACCELERATED_THRESHOLD_2;

    /**
     * The type CRA requires: quarterly remitting is a permission it gives a small employer, not a rule, so without it
     * such an employer remits as a regular remitter.
     */
    public RemitterType required() {
        return this == QUARTERLY ? REGULAR : this;
    }

    /**
     * When the remittance for a pay is due (Income Tax Regulations s. 108(1), (1.1), (1.12)): quarterly, the 15th of
     * the month after the quarter; regular, the 15th of the next month; threshold 1, the 25th for a pay in the first 15
     * days of a month, else the 10th of the next; threshold 2, "the third day, not including a Saturday or holiday,
     * after the end of" the period of the month the pay is in: the 1st to the 7th, the 8th to the 14th, the 15th to the
     * 21st, the 22nd to the month's last day. The day the regulation names, which may be a holiday (it may then be paid
     * on the next day that isn't, Interpretation Act s. 26).
     */
    public LocalDate remittanceDue(LocalDate paid, Holidays holidays) {
        return switch (this) {
            case QUARTERLY ->
                paid.withMonth((paid.getMonthValue() - 1) / 3 * 3 + 3)
                        .plusMonths(1)
                        .withDayOfMonth(15);
            case REGULAR -> paid.plusMonths(1).withDayOfMonth(15);
            case ACCELERATED_THRESHOLD_1 ->
                paid.getDayOfMonth() <= 15
                        ? paid.withDayOfMonth(25)
                        : paid.plusMonths(1).withDayOfMonth(10);
            case ACCELERATED_THRESHOLD_2 -> {
                LocalDate due = paid.getDayOfMonth() > 21
                        ? paid.withDayOfMonth(paid.lengthOfMonth())
                        : paid.withDayOfMonth((paid.getDayOfMonth() + 6) / 7 * 7);
                for (int days = 0; days < 3; ) {
                    due = due.plusDays(1);
                    if (due.getDayOfWeek() != DayOfWeek.SATURDAY && !holidays.isHoliday(due)) {
                        days++;
                    }
                }
                yield due;
            }
        };
    }
}
