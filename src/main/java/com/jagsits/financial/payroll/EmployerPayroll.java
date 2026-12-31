package com.jagsits.financial.payroll;

import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;

/** The calculator's remitting rules: the remitter type, when a remittance is due, and the tables they read. */
public interface EmployerPayroll {

    TablesUsed remittanceTablesUsed();

    /**
     * How an employer remits, from its average monthly withholding two calendar years back (T4001), worked unrounded
     * as s. 108(1.2) has it.
     */
    RemitterType remitterType(WorkingMoney averageMonthlyWithholding);

    LocalDate remittanceDue(RemitterType remitter, LocalDate paid);

    /**
     * When what an employer that ceased to carry on business on {@code ceased} withheld and hasn't remitted is due:
     * within 7 days of the day (Income Tax Regulations s. 108(2)).
     */
    LocalDate ceasedBusinessDue(LocalDate ceased);

    /** The day a remittance due on {@code due} may be paid: the next day that isn't a holiday where it is one. */
    LocalDate payableOn(LocalDate due);

    TablesUsed holidaysTablesUsed();
}
