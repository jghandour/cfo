package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class UnpaidRemuneration {
    @NotNull
    @Positive
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    Money amount;

    /** None: not paid, or not by a day the request knows. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "78(4)", name = "Unpaid remuneration and other amounts")
    LocalDate paymentDate;

    public Optional<LocalDate> findPaymentDate() {
        return Optional.ofNullable(paymentDate);
    }
}
