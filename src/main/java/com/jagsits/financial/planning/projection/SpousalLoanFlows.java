package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * Emits scheduled advances (when made on or after {@code startDate}) and principal repayments for direct spousal loans.
 */
@Builder
record SpousalLoanFlows(List<SpousalLoan> loans, AccountId cashFlowAccountId, LocalDate startDate, LifeEvents events)
        implements FlowContributor {

    SpousalLoanFlows {
        loans = List.copyOf(loans);
    }

    @Override
    public void addTo(PlanFlows flows) {
        for (var loan : loans) {
            LocalDate date = loan.getDate();
            if (!date.isBefore(startDate) && bothAlive(loan.getLenderId(), loan.getBorrowerId(), date)) {
                flows.add(HouseholdFlow.SpousalLoanAdvance.builder()
                        .date(date)
                        .amount(loan.getAmount())
                        .loanId(loan.getId())
                        .lenderId(loan.getLenderId())
                        .borrowerId(loan.getBorrowerId())
                        .fromAccountId(loan.findFromAccountId().orElse(cashFlowAccountId))
                        .toAccountId(loan.getToAccountId())
                        .build());
            }
            AccountId lenderTo = loan.findLenderToAccountId().orElse(cashFlowAccountId);
            for (var repayment : loan.getRepayments()) {
                LocalDate on = repayment.getDate();
                if (bothAlive(loan.getLenderId(), loan.getBorrowerId(), on)) {
                    flows.add(HouseholdFlow.SpousalLoanRepayment.builder()
                            .date(on)
                            .amount(repayment.getAmount())
                            .loanId(loan.getId())
                            .lenderId(loan.getLenderId())
                            .borrowerId(loan.getBorrowerId())
                            .fromAccountId(repayment.findFromAccountId().orElse(cashFlowAccountId))
                            .toAccountId(lenderTo)
                            .build());
                }
            }
        }
    }

    private boolean bothAlive(PersonId lenderId, PersonId borrowerId, LocalDate date) {
        return !date.isAfter(events.getDeath(lenderId)) && !date.isAfter(events.getDeath(borrowerId));
    }
}
