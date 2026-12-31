package com.jagsits.financial.planning.budget;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BudgetItemId;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Scheduled;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface BudgetItem extends Identifiable<BudgetItemId>, Scheduled {

    String getName();

    /** For grouping in a UI, e.g. "Housing". Not used in calculations. */
    @Nullable
    String getGroup();

    /** For whoever reads the plan; not used in calculations. */
    @Nullable
    String getNotes();

    /**
     * A fixed amount per payment, in startDate dollars, as entered (what the budget summary totals); empty while
     * missing, or when a rule works it out in a run.
     */
    Optional<Money> findFixedAmount();

    /** Required for SINGLE; empty: the projection start (BudgetNormalizer). */
    @Override
    Optional<PlanDate> findStarts();

    /** Empty: for life. Not allowed for SINGLE. */
    @Override
    Optional<PlanDate> findEnds();

    /** Empty: the cash-flow account (BudgetNormalizer). */
    Optional<AccountId> findFromAccountId();

    @JsonIgnore
    default AccountId getFromAccountId() {
        return findFromAccountId()
                .orElseThrow(() -> new IllegalStateException("Budget item " + getId() + " isn't normalized"));
    }
}
