package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.LumpSumWithholding;
import com.jagsits.financial.personal.registered.WithholdingSchedule;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;

/**
 * The RRSP calculator's withholding schedule, exempt up to what's left of the year's RRIF minimum, by where the
 * annuitant lives when it's paid (Reg. 100(4)(b)).
 */
@RequiredArgsConstructor
final class WithholdingTax {

    private final LumpSumWithholding rules;
    private final Timeline timeline;

    WithholdingSchedule of(PersonId annuitant, LocalDate date, Money exempt) {
        return of(province(annuitant, date), exempt);
    }

    WithholdingSchedule of(Province province, Money exempt) {
        return rules.schedule(province).withExempt(exempt);
    }

    TablesUsed tablesUsed(PersonId annuitant, LocalDate date) {
        return rules.tablesUsed(province(annuitant, date));
    }

    private Province province(PersonId annuitant, LocalDate date) {
        return timeline.findPerson(annuitant)
                .orElseGet(() -> timeline.people().getFirst())
                .provinceOn(date);
    }
}
