package com.jagsits.financial.common.testing;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;

/** What every calculator's tests write the same way: an amount and a day from their text. */
public final class TestUtils {

    private TestUtils() {}

    public static Money money(String amount) {
        return Money.of(amount);
    }

    public static LocalDate day(String date) {
        return LocalDate.parse(date);
    }
}
