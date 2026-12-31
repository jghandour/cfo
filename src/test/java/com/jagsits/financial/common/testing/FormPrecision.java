package com.jagsits.financial.common.testing;

import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import java.util.List;

/**
 * The amounts a calculator's response, or a request, puts on form lines at a precision other than the line's (a cent's fraction on a
 * line filed in cents, cents on one filed in dollars): each calculator's tests assert there are none.
 */
public final class FormPrecision {

    private FormPrecision() {}

    public static List<FormAmount> offPrecision(Object response) {
        return FormAmounts.offPrecision(response);
    }
}
