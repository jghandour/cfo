package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.time.LocalDate;
import lombok.Builder;

/**
 * A return's or a balance's two days: the one its Act names, and the one it may be filed or paid on, which a time
 * limit's falling on a holiday runs to the next day that isn't one (federal law: Interpretation Act s. 26; a province's,
 * its own rule). The two differ only where the due date is a holiday; a projection pays on the payment date.
 *
 * @param dueDate     the day the Act names, as the government's guides and forms show it
 * @param paymentDate the day it may be paid: the due date, or the next day that isn't a holiday where it is one
 */
@Builder(toBuilder = true)
public record DueDay(LocalDate dueDate, LocalDate paymentDate) {
    public DueDay {
        requireNonNull(dueDate);
        requireNonNull(paymentDate);
    }
}
