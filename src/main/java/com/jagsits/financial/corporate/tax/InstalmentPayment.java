package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * An actual instalment payment made on account of the taxation year's corporate tax (T2 line 840; ITA ss. 161(2),
 * (2.2), 163.1).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class InstalmentPayment {

    @NotNull
    @Statute(act = Act.INCOME_TAX_ACT, section = "161(2)", name = "Interest on instalments")
    LocalDate date;

    @NotNull
    @Positive
    @FormLine(form = Form.T2, line = "840", name = "Tax instalments paid", precision = Precision.CENTS)
    Money amount;
}
