package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultEmployerPayroll implements EmployerPayroll {

    /** Income Tax Regulations s. 108(2), CPP Regulations s. 8(2), SOR/97-33 s. 4(5): "within 7 days". */
    private static final int DAYS_AFTER_CEASING = 7;

    private final Undated<PayrollTables> remittances;
    private final TimeLimits timeLimits;

    @Override
    public TablesUsed remittanceTablesUsed() {
        return remittances.used();
    }

    @Override
    public LocalDate remittanceDue(RemitterType remitter, LocalDate paid) {
        return remitter.remittanceDue(paid, timeLimits.holidays(Jurisdiction.FEDERAL));
    }

    @Override
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(2)", name = "Employer ceasing to carry on business")
    public LocalDate ceasedBusinessDue(LocalDate ceased) {
        return ceased.plusDays(DAYS_AFTER_CEASING);
    }

    @Override
    public LocalDate payableOn(LocalDate due) {
        return timeLimits.dueOn(due, Jurisdiction.FEDERAL);
    }

    @Override
    public TablesUsed holidaysTablesUsed() {
        return timeLimits.tablesUsed(Jurisdiction.FEDERAL);
    }

    @Override
    public RemitterType remitterType(WorkingMoney averageMonthlyWithholding) {
        return remittances.file().getRemitterType(averageMonthlyWithholding).getType();
    }
}
