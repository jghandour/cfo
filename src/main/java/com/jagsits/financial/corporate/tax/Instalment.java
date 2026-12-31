package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import java.time.LocalDate;
import lombok.Builder;

/**
 * An instalment and its two days.
 *
 * @param dueDate     the day s. 157(1)(a), (1.1)(a) names, as CRA's guide and forms show it
 * @param paymentDate the day it may be paid: the due date, or the next day that isn't a holiday where it is one
 *                    (Interpretation Act s. 26); the day the projection pays it
 */
@Builder(toBuilder = true)
public record Instalment(
        LocalDate dueDate,
        LocalDate paymentDate,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
        Money amount) {
    public Instalment {
        requireNonNull(dueDate);
        requireNonNull(paymentDate);
        requireNonNull(amount);
    }
}
