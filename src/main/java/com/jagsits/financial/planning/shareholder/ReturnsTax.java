package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import java.time.Year;
import java.util.Map;

public interface ReturnsTax {

    Map<PersonId, PersonalTax> of(Year year, Map<PersonId, ReturnAmounts> income);

    /**
     * The personal tax calculator's request that gives {@link #of}'s tax.
     *
     * @param advances by person, the year's workers benefit advances as their RC210 splits them
     */
    PersonalTaxRequest request(
            Year year,
            Map<PersonId, ReturnAmounts> income,
            Map<PersonId, T1Step6> step6,
            Map<PersonId, WorkersBenefitAdvancesPaid> advances);
}
