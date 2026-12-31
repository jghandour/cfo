package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;

/** An instalment day as both CRA's reminder and the year's instalments give it: what two of the methods ask on it. */
public interface InstalmentDay {

    /** The day it may be paid: its due date, or the next day that isn't a holiday where it is one. */
    LocalDate paymentDate();

    /** What CRA's reminders ask (s. 161(4.01)(d)). */
    Money reminders();

    /** A quarter of the preceding year's instalment base (s. 156(1)(a)(ii); Reg. 5300). */
    Money priorYear();
}
