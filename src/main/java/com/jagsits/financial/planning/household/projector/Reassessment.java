package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * What reworking returns after they were settled adds, by person: the tax (line 43500's payable), and what the returns
 * as reworked deem paid less than the settlement refunded (lines 45300, 45200 and 47900: a higher adjusted net income
 * takes the Canada workers benefit or the medical expense supplement away, ITA s. 122.7(2), 122.51(2)), which isn't
 * tax. The next balance owes both.
 *
 * @param paymentsDeemed by person, the payments the reworked returns deem less than the settlement refunded (negative:
 *     more)
 * @param assessed the reworked year's returns as now assessed, which the benefits on it as a base year read
 * @param returns the reworked year's household returns as now filed, from which what else they read is worked out
 * @param benefits what the benefits the year paid on the reworked year as a base year were paid over what they now
 *     are (BenefitSchedule.overpaid), owed with the next balance like the rest (a convention:
 *     docs/model/sales-tax-credits.md); empty until the rework's step works it out
 * @param januaryAdvance a rework at a year's very end, once its return is worked out: what the next January's workers
 *     benefit advance, a sixth of the benefit as redetermined (ITA s. 122.72(1)), moves by (negative: less)
 * @param totalPayable by person whose returns that redetermination refiled, their line 43500 as now filed (the line
 *     41500 add-back, ITA s. 117(2.1), and under CREDIT_FIRST the s. 20(12) deduction s. 120.4(3)'s B moves, in it),
 *     its change already in {@code tax}: for the year's Step 6 as reported
 * @param workersBenefitAdvances by person, the year's advances as that redetermination leaves them (RC210's boxes)
 * @param eiOverpayment by person, what the reworked year's line 45000 refunds more (EI Act s. 96(4), (5): its T4s'
 *     box 18 amended by the premiums a later pay recovered, s. 82(6)), which isn't tax: the next balance is that much
 *     less
 */
@Builder(toBuilder = true)
public record Reassessment(
        Map<PersonId, Money> tax,
        Map<PersonId, Money> paymentsDeemed,
        Map<PersonId, AssessedIncome> assessed,
        Map<PersonId, ReturnAmounts> returns,
        Map<PersonId, BenefitOverpayments> benefits,
        Map<PersonId, Money> januaryAdvance,
        Map<PersonId, Money> totalPayable,
        Map<PersonId, WorkersBenefitAdvancesPaid> workersBenefitAdvances,
        Map<PersonId, Money> eiOverpayment) {

    public static final Reassessment NONE = Reassessment.builder()
            .tax(Map.of())
            .paymentsDeemed(Map.of())
            .assessed(Map.of())
            .returns(Map.of())
            .benefits(Map.of())
            .januaryAdvance(Map.of())
            .totalPayable(Map.of())
            .workersBenefitAdvances(Map.of())
            .eiOverpayment(Map.of())
            .build();

    public Reassessment {
        tax = unmodifiableMap(new LinkedHashMap<>(tax));
        paymentsDeemed = unmodifiableMap(new LinkedHashMap<>(paymentsDeemed));
        assessed = unmodifiableMap(new LinkedHashMap<>(assessed));
        returns = unmodifiableMap(new LinkedHashMap<>(returns));
        benefits = unmodifiableMap(new LinkedHashMap<>(benefits));
        januaryAdvance = unmodifiableMap(new LinkedHashMap<>(januaryAdvance));
        totalPayable = unmodifiableMap(new LinkedHashMap<>(totalPayable));
        workersBenefitAdvances = unmodifiableMap(new LinkedHashMap<>(workersBenefitAdvances));
        eiOverpayment = unmodifiableMap(new LinkedHashMap<>(eiOverpayment));
    }

    /** What each person's next balance owes for it. */
    public Map<PersonId, Money> owed() {
        var owed = new LinkedHashMap<>(tax);
        paymentsDeemed.forEach((id, amount) -> owed.merge(id, amount, Money::plus));
        benefits.forEach((id, overpaid) -> owed.merge(id, overpaid.total(), Money::plus));
        eiOverpayment.forEach((id, refunded) -> owed.merge(id, refunded.negate(), Money::plus));
        return owed;
    }

    public Money totalTax() {
        return Money.sum(tax.values());
    }
}
