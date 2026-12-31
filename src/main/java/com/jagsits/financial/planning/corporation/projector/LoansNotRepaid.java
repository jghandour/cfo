package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import java.time.LocalDate;
import java.util.Map;
import java.util.NavigableMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What shareholder loans were due to repay, or were asked to, beyond what their corporations could, each amount on its
 * day: a corporation is warned of it at the close of its taxation year holding the day (CorporateWarnings), whichever
 * of the household's years the day is in. The maps are read as given, never kept.
 *
 * @param scheduled SCHEDULED loan → what each of its dates couldn't repay of what was due on it
 * @param asked     loan → what the household's funding order, or a death's call, asked of it each day that it
 *                  couldn't repay, as far as it adds to what the taxation year was already asked
 */
@Builder(toBuilder = true)
public record LoansNotRepaid(
        Map<AccountId, NavigableMap<LocalDate, Money>> scheduled,
        Map<AccountId, NavigableMap<LocalDate, Money>> asked) {

    public static final LoansNotRepaid NONE =
            LoansNotRepaid.builder().scheduled(Map.of()).asked(Map.of()).build();

    public LoansNotRepaid {
        scheduled = Map.copyOf(scheduled);
        asked = Map.copyOf(asked);
    }

    /**
     * What the loan couldn't repay on the taxation year's days: the more of its SCHEDULED dates' and what was asked of
     * it (a SCHEDULED date and the death after it ask for the same balance).
     */
    Money in(AccountId loanAccountId, TaxYear taxYear) {
        return in(scheduled.get(loanAccountId), taxYear).max(in(asked.get(loanAccountId), taxYear));
    }

    private static Money in(@Nullable NavigableMap<LocalDate, Money> byDate, TaxYear taxYear) {
        Money total = Money.ZERO;
        if (byDate != null) {
            for (var entry : byDate.entrySet()) {
                if (taxYear.contains(entry.getKey())) {
                    total = total.plus(entry.getValue());
                }
            }
        }
        return total;
    }
}
