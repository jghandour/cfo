package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/** An eligible dividend it paid and elected on under s. 185.1(2) (the "original dividend"). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class ExcessiveDesignationClaim {
    /** The day it was paid ((2): "paid by it at a particular time"). */
    @NotNull
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "185.1(2)",
            name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
    LocalDate date;

    /** The original dividend's amount as designated ((a)(i)). */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "185.1(2)(a)",
            name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividend = Money.ZERO;

    /** The amount claimed in the election on it ((a)(ii)), at most its excessive designation. */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "185.1(2)(a)",
            name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money claimed = Money.ZERO;
}
