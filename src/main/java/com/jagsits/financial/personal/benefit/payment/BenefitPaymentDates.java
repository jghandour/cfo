package com.jagsits.financial.personal.benefit.payment;

import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * When Service Canada pays CPP, OAS and the GIS, and CRA the child benefits, the Canada Groceries and Essentials
 * Benefit and the Canada workers benefit's advances (reference/benefits/payment-dates/federal.json); a province's own benefits have their own calendars.
 */
public interface BenefitPaymentDates {

    TablesUsed tablesUsed();

    LocalDate paymentDate(YearMonth month);

    /**
     * The Canada child benefit's, with which CRA pays a province's child benefit.
     */
    LocalDate childBenefitPaymentDate(YearMonth month);

    LocalDate groceriesBenefitPaymentDate(YearMonth month);

    /** The advanced Canada workers benefit's (ITA s. 122.72), in January, July and October. */
    LocalDate workersBenefitAdvancePaymentDate(YearMonth month);
}
