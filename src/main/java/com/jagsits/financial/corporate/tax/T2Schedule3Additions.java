package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;
import lombok.With;

/**
 * Schedule 3.
 *
 * @param partI              the refundable part of Part I tax on investment income, less the foreign tax credit
 *                           above the allowance (non-eligible RDTOH only)
 * @param portfolioDividends Part IV on portfolio dividends of the account's kind (eligible or non-eligible)
 * @param connectedDividends Part IV on connected dividends: the share of each payer's refund from the matching
 *                           account
 * @param transferred        the account's net RDTOH of the subsidiaries wound up into it in the year (T2 line 525
 *                           or 540, s. 88(1)(e.2))
 */
@With
@Builder(toBuilder = true)
public record T2Schedule3Additions(
        @FormLine(
                form = Form.T2,
                line = "450",
                name = "Refundable portion of Part I tax",
                precision = Precision.DOLLARS)
        Money partI,

        @Statute(act = Act.INCOME_TAX_ACT, section = "186(1)(a)", name = "Part IV tax on portfolio dividends")
        Money portfolioDividends,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "186(1)(b)",
                name = "Part IV tax on dividends from connected corporations")
        Money connectedDividends,

        @Statute(act = Act.INCOME_TAX_ACT, section = "129(4.2)", name = "Part IV tax allocation of losses")
        Money lossReduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(aa)", name = "Refundable dividend tax on hand")
        Money transferred)
        implements Deflatable<T2Schedule3Additions> {

    public T2Schedule3Additions {
        requireNonNull(partI);
        requireNonNull(portfolioDividends);
        requireNonNull(connectedDividends);
        requireNonNull(lossReduction);
        requireNonNull(transferred);
    }

    @Override
    public T2Schedule3Additions deflate(Factor inflationFactor) {
        return T2Schedule3Additions.builder()
                .partI(partI.deflate(inflationFactor))
                .portfolioDividends(portfolioDividends.deflate(inflationFactor))
                .connectedDividends(connectedDividends.deflate(inflationFactor))
                .lossReduction(lossReduction.deflate(inflationFactor))
                .transferred(transferred.deflate(inflationFactor))
                .build();
    }
}
