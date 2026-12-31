package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * What a T3 slip gives the return: capital gains designated under s. 104(21) (box 21, Schedule 3 line 17600), foreign
 * non-business income and foreign non-business income tax paid designated under ss. 104(22) and (22.1) (boxes 25 and
 * 34, s. 20(11) applied per slip), other income (box 26, less box 31 on line 13000), qualifying pension income
 * designated under s. 104(27) (box 31, line 11500), and dividends designated under s. 104(19) or attributed under s.
 * 75(2) (boxes 49 and 23), the request's. The response's is {@link T3SlipLines}.
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class T3Slip implements DividendSlip {

    /** The trust. */
    @NotNull
    @NotBlank
    PayerId payerId;

    @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalGains = Money.ZERO;

    @FormLine(form = Form.T3_SLIP, line = "25", name = "Foreign non-business income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignNonBusinessIncome = Money.ZERO;

    @FormLine(
            form = Form.T3_SLIP,
            line = "34",
            name = "Foreign non-business income tax paid",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignNonBusinessIncomeTaxPaid = Money.ZERO;

    @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money otherIncome = Money.ZERO;

    @FormLine(form = Form.T3_SLIP, line = "31", name = "Qualifying pension income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money qualifyingPensionIncome = Money.ZERO;

    @FormLine(
            form = Form.T3_SLIP,
            line = "49",
            name = "Actual amount of eligible dividends",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividends = Money.ZERO;

    @FormLine(
            form = Form.T3_SLIP,
            line = "23",
            name = "Actual amount of dividends other than eligible dividends",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonEligibleDividends = Money.ZERO;

    public T3Slip plus(T3Slip other) {
        return toBuilder()
                .capitalGains(capitalGains.plus(other.capitalGains))
                .foreignNonBusinessIncome(foreignNonBusinessIncome.plus(other.foreignNonBusinessIncome))
                .foreignNonBusinessIncomeTaxPaid(
                        foreignNonBusinessIncomeTaxPaid.plus(other.foreignNonBusinessIncomeTaxPaid))
                .otherIncome(otherIncome.plus(other.otherIncome))
                .qualifyingPensionIncome(qualifyingPensionIncome.plus(other.qualifyingPensionIncome))
                .eligibleDividends(eligibleDividends.plus(other.eligibleDividends))
                .nonEligibleDividends(nonEligibleDividends.plus(other.nonEligibleDividends))
                .build();
    }
}
