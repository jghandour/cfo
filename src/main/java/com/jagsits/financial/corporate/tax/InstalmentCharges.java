package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * Instalment interest and penalties when actual instalment payments are supplied (ITA ss. 161(2), (2.2), (4.1), 163.1,
 * 248(11), Reg. 4301(a); provincial equivalents via {@link ProvincialCorporateTax}).
 *
 * @param federalInterest              net federal instalment interest after contra-interest offset (s. 161(2), (2.2))
 * @param provincialInterest           net provincial instalment interest after contra-interest offset
 * @param totalInterest                federal and provincial instalment interest together
 * @param federalPenalty               federal penalty for late or deficient instalments (s. 163.1)
 * @param provincialPenalty            provincial penalty for late or deficient instalments
 * @param totalPenalty                 federal and provincial instalment penalties together
 * @param total                        total instalment interest and penalties
 * @param federalNoInstalmentInterest  federal instalment interest if no instalments had been paid (s. 161(2.2)(a),
 *                                     s. 163.1(c))
 * @param provincialNoInstalmentInterest provincial instalment interest if no instalments had been paid
 * @param federalInterestOption        the s. 161(4.1)(a) method with the least total federal instalments; null when no
 *                                     federal instalments were required
 * @param provincialInterestOption     the method used for provincial instalment interest; null when no provincial
 *                                     instalments were required
 */
@With
@Builder(toBuilder = true)
public record InstalmentCharges(
        @Statute(act = Act.INCOME_TAX_ACT, section = "161(2)", name = "Interest on instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "161(2.2)", name = "Contra interest")
        @Statute(act = Act.INCOME_TAX_ACT, section = "248(11)", name = "Compound interest")
        Money federalInterest,

        @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "instalmentInterest")
        Money provincialInterest,

        @Planner Money totalInterest,

        @Statute(act = Act.INCOME_TAX_ACT, section = "163.1", name = "Penalty for late or deficient instalments")
        Money federalPenalty,

        @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "instalmentPenalty")
        Money provincialPenalty,

        @Planner Money totalPenalty,

        @Planner Money total,

        @Statute(act = Act.INCOME_TAX_ACT, section = "161(2.2)", name = "Contra interest")
        @Statute(act = Act.INCOME_TAX_ACT, section = "163.1", name = "Penalty for late or deficient instalments")
        Money federalNoInstalmentInterest,

        @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "instalmentInterest")
        Money provincialNoInstalmentInterest,

        @Statute(act = Act.INCOME_TAX_ACT, section = "161(4.1)", name = "Limitation — corporations") @Nullable
        InstalmentOption federalInterestOption,

        @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "requiresFederalInstalmentOption") @Nullable
        InstalmentOption provincialInterestOption)
        implements Deflatable<InstalmentCharges> {

    public InstalmentCharges {
        requireNonNull(federalInterest);
        requireNonNull(provincialInterest);
        requireNonNull(totalInterest);
        requireNonNull(federalPenalty);
        requireNonNull(provincialPenalty);
        requireNonNull(totalPenalty);
        requireNonNull(total);
        requireNonNull(federalNoInstalmentInterest);
        requireNonNull(provincialNoInstalmentInterest);
    }

    @Override
    public InstalmentCharges deflate(Factor factor) {
        return toBuilder()
                .federalInterest(federalInterest.deflate(factor))
                .provincialInterest(provincialInterest.deflate(factor))
                .totalInterest(totalInterest.deflate(factor))
                .federalPenalty(federalPenalty.deflate(factor))
                .provincialPenalty(provincialPenalty.deflate(factor))
                .totalPenalty(totalPenalty.deflate(factor))
                .total(total.deflate(factor))
                .federalNoInstalmentInterest(federalNoInstalmentInterest.deflate(factor))
                .provincialNoInstalmentInterest(provincialNoInstalmentInterest.deflate(factor))
                .build();
    }
}
