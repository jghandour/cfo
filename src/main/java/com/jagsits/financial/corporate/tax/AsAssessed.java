package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/** Its return as last assessed: what the reassessment's changes are from. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class AsAssessed {
    @FormLine(
            form = Form.T2,
            line = "530",
            name = "Eligible refundable dividend tax on hand at the end of the year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleRdtoh = Money.ZERO;

    @FormLine(
            form = Form.T2,
            line = "545",
            name = "Non-eligible refundable dividend tax on hand at the end of the year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonEligibleRdtoh = Money.ZERO;

    @Statute(act = Act.INCOME_TAX_ACT, section = "129(1)", name = "Dividend refund")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendRefundFromEligibleRdtoh = Money.ZERO;

    @Statute(act = Act.INCOME_TAX_ACT, section = "129(1)", name = "Dividend refund")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendRefundFromNonEligibleRdtoh = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_53,
            line = "590",
            name = "GRIP at the end of the tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @Builder.Default
    Money grip = Money.ZERO;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "89(1) \"excessive eligible dividend designation\"",
            name = "Excessive eligible dividend designation")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money excessiveEligibleDividends = Money.ZERO;

    @FormLine(form = Form.T2, line = "710", name = "Part III.1 tax payable", precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money partIII1Tax = Money.ZERO;

    /** Its net tax as assessed: Part I, III.1 and IV and the province's, less the dividend refund, and Part III. */
    @Given
    @NotNull
    @Builder.Default
    Money netTax = Money.ZERO;

    /** The return as assessed, {@code tax}. */
    public static AsAssessed of(CorporateTax tax) {
        return AsAssessed.builder()
                .eligibleRdtoh(tax.eligibleRdtohBeforeRefund())
                .nonEligibleRdtoh(tax.nonEligibleRdtohBeforeRefund())
                .dividendRefundFromEligibleRdtoh(tax.eligibleRdtoh().reductions())
                .dividendRefundFromNonEligibleRdtoh(tax.nonEligibleRdtoh().reductions())
                .grip(tax.grip().closing())
                .excessiveEligibleDividends(tax.excessEligibleDividends())
                .partIII1Tax(tax.partIII1Tax())
                .netTax(tax.netTax())
                .build();
    }
}
