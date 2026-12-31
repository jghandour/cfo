package com.jagsits.financial.common.form;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

/** An amount on a form's line, with the precision its filer writes it at. */
@Builder(toBuilder = true)
public record FormAmount(Form form, String line, Precision precision, Money amount) {

    public FormAmount {
        requireNonNull(form);
        requireNonNull(line);
        requireNonNull(precision);
        requireNonNull(amount);
    }
}
