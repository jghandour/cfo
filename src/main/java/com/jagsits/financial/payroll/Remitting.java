package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.util.Collections;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The year's remitting.
 *
 * @param averageMonthlyWithholding this year's own (Income Tax Regulations s. 108(1.2)), for the years after; none
 *                                  when nothing was required to be remitted for any month
 * @param remitted                  what this year's pays required to be remitted for each month with something to
 *                                  remit (s. 108(1.2)), for the years after: a year before's {@code remitted}
 * @param type                      the year's remitter type, the one its remittances are by
 */
@With
@Builder(toBuilder = true)
public record Remitting(
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        @Nullable
        Money averageMonthlyWithholding,

        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.2)", name = "Average monthly withholding amount")
        SortedMap<Integer, Money> remitted,

        RemitterType type) {

    public Remitting {
        remitted = Collections.unmodifiableSortedMap(new TreeMap<>(remitted));
        requireNonNull(type);
    }
}
