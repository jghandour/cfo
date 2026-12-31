package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.PayerYear;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation outside the cohort, its taxation year ending on another day, paid a member in the member's
 * taxation year out of one of its own: a holder's Part IV tax on a connected payer's dividend is its share of the
 * payer's dividend refund "for its taxation year in which it paid the dividend" (s. 186(1)(b)), so the dividends of
 * each of the payer's years are a row of their own (Schedule 3 column D), with that year's figures.
 *
 * @param payerYear the payer's taxation year the flows are dated in
 * @param flows     what it paid the member on days of both years, as its run booked them: each dividend as the member
 *     receives it (what the payer elected a separate taxable dividend under s. 184(3) or s. 185.1(2) non-eligible,
 *     as (d)(ii) and (c) deem it received)
 * @param figures   the payer's figures for the year: its return's where the year is closed; else as the plan's last
 *     run filed it, and before any run has, its dividends paid so far with no refund
 * @param closed    whether the payer's year is closed, its figures and the flows final; otherwise the member's return
 *     is reassessed as it closes
 * @param safeIncomeByDay day → safe income on hand attributable to the member's taxable dividends from the payer that
 *     day (s. 55(2.1)(c)), where the payer keeps a safe income account; none otherwise
 */
@Builder(toBuilder = true)
record PaidAcross(
        CorporationId payerId,
        TaxYear payerYear,
        List<CorporateFlow> flows,
        PayerYear figures,
        boolean closed,
        @Nullable Map<LocalDate, Money> safeIncomeByDay) {

    PaidAcross {
        flows = List.copyOf(flows);
        safeIncomeByDay = safeIncomeByDay == null ? null : unmodifiableMap(new LinkedHashMap<>(safeIncomeByDay));
    }
}
