package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** Remuneration an earlier year's statements expensed, unpaid at its end, paid this year. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class EarlierYearRemuneration {
    /** The taxation year it was expensed in: the one ending in the year given. */
    @NotNull
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    Year year;

    /**
     * The last day of the taxation year it was expensed in (T2 line 061): when omitted, this year's fiscal month and
     * day are applied to year. Give it when the earlier year had a different fiscal year-end or two taxation years
     * ended in the same calendar year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    LocalDate yearEnd;

    @NotNull
    @Positive
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    Money amount;

    @NotNull
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    LocalDate paymentDate;

    public Optional<LocalDate> findYearEnd() {
        return Optional.ofNullable(yearEnd);
    }
}
