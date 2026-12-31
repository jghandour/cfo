package com.jagsits.financial.common.form;

import com.jagsits.financial.common.Money;
import java.math.RoundingMode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * How a form has its filer write an amount: in dollars and cents, or in whole dollars (each line's on its
 * {@link FormLine}, its form's source on the {@link Form}). Read from the form's words where it has them, else from its fillable copy's
 * amount fields (a whole-dollar format, {@code num{z,zzz,zzz,zz9}}, or one in cents, {@code num{…9.99}}). A form with
 * neither (filed online only, a slip with no fillable copy) takes cents, the precision the API writes. Rounding to the
 * dollar is to the nearest dollar, half up (under $0.50 down, $0.50 or more up): no form filed in dollars says how, the
 * one instruction found says "Round off the amount to the nearest dollar" (RC4022 and RC4058, GST34 line 101); the
 * owner's convention (2026-11-16).
 */
@Getter
@RequiredArgsConstructor
public enum Precision {
    CENTS(Money.CENT),
    /** Whole dollars: each form's source on its {@link Form}. */
    DOLLARS(Money.DOLLAR);

    /** The least amount a line of this precision shows. */
    @SuppressWarnings("ImmutableEnumChecker") // a Money, a value type no one changes
    private final Money increment;

    public boolean isAt(Money amount) {
        return this == CENTS || amount.isWholeDollars();
    }

    /**
     * The amount as a line of this precision has it written: half up to its least amount. What a request read from
     * JSON takes ({@link FormMoneyDeserializer}) and what the projection writes on the requests it builds.
     */
    public Money written(Money amount) {
        return amount.roundedTo(increment, RoundingMode.HALF_UP);
    }
}
