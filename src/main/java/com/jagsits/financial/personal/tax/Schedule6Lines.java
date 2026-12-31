package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_6;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Federal Schedule 6 working lines for the Canada workers benefit (basic amount, disability supplement and advanced
 * payments, ITA ss. 122.7, 122.72).
 */
@Builder(toBuilder = true)
public record Schedule6Lines(
        @FormLine(form = T1_SCHEDULE_6, line = "38108", name = "Working income", precision = Precision.CENTS)
        Money workingIncome,

        @FormLine(form = T1_SCHEDULE_6, line = "6", name = "Family working income", precision = Precision.CENTS)
        Money familyWorkingIncome,

        @FormLine(form = T1_SCHEDULE_6, line = "15", name = "Adjusted family net income", precision = Precision.CENTS)
        Money adjustedFamilyNetIncome,

        @FormLine(form = T1_SCHEDULE_6, line = "28", name = "Basic CWB", precision = Precision.CENTS)
        Money basicBenefit,

        @FormLine(form = T1_SCHEDULE_6, line = "40", name = "CWB disability supplement", precision = Precision.CENTS)
        Money disabilitySupplement,

        @FormLine(form = T1_SCHEDULE_6, line = "42", name = "Canada workers benefit", precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_6,
                line = "43",
                name = "Canada workers benefit claimed",
                precision = Precision.CENTS)
        Money totalBenefit,

        @FormLine(
                form = T1_SCHEDULE_6,
                line = "49",
                name = "Advanced Canada workers benefit",
                precision = Precision.CENTS)
        Money advancedWorkersBenefit)
        implements Deflatable<Schedule6Lines> {

    public Schedule6Lines {
        requireNonNull(workingIncome);
        requireNonNull(familyWorkingIncome);
        requireNonNull(adjustedFamilyNetIncome);
        requireNonNull(basicBenefit);
        requireNonNull(disabilitySupplement);
        requireNonNull(totalBenefit);
        requireNonNull(advancedWorkersBenefit);
    }

    @Override
    public Schedule6Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .workingIncome(workingIncome.deflate(inflationFactor))
                .familyWorkingIncome(familyWorkingIncome.deflate(inflationFactor))
                .adjustedFamilyNetIncome(adjustedFamilyNetIncome.deflate(inflationFactor))
                .basicBenefit(basicBenefit.deflate(inflationFactor))
                .disabilitySupplement(disabilitySupplement.deflate(inflationFactor))
                .totalBenefit(totalBenefit.deflate(inflationFactor))
                .advancedWorkersBenefit(advancedWorkersBenefit.deflate(inflationFactor))
                .build();
    }
}
