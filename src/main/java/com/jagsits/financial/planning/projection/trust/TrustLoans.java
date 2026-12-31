package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.Contribution;
import com.jagsits.financial.planning.trust.Trust;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

/** The interest a trust pays on what was lent to it, each year on December 31. */
public final class TrustLoans {

    private TrustLoans() {}

    /** Its carrying charges for the year (s. 20(1)(c); T3 line 15). */
    static Money interest(Trust trust, Year year) {
        return Money.sum(
                trust.getContributions().stream().map(c -> c.interest(year)).toList());
    }

    /**
     * What each lender in the plan is paid, into the household's cash-flow account, their interest income (s. 12(1)(c);
     * T1 line 12100) while they live; a lender outside the plan, or one who has died, is paid outside it.
     *
     * @param tables the prescribed rates the loans were weighed against (s. 74.5(2), s. 56(4.2))
     */
    public static List<HouseholdFlow.Scheduled> paid(Year year, DatedPlan plan, TablesUsed tables) {
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        LocalDate end = year.atDay(year.length());
        for (var trust : plan.request().getTrusts()) {
            for (Contribution loan : trust.getContributions()) {
                Money interest = loan.interest(year);
                var lender = loan.findContributorId();
                if (!interest.isPositive()
                        || lender.isEmpty()
                        || end.isAfter(plan.events().getDeath(lender.get()))) {
                    continue;
                }
                flows.add(HouseholdFlow.Income.builder()
                        .date(end)
                        .amount(interest)
                        .toAccountId(
                                CashAccount.getCashFlowAccount(plan.request().getAccounts())
                                        .getId())
                        .personId(lender.get())
                        .gross(interest)
                        .withheld(Money.ZERO)
                        .deductions(TaxableAmounts.NONE)
                        .origin(FlowOrigin.SCHEDULED)
                        .character(TaxCharacter.INTEREST)
                        .tables(tables)
                        .build());
            }
        }
        return flows;
    }
}
