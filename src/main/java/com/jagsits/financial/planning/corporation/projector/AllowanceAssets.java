package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.investment.Investment;
import java.util.List;
import lombok.Builder;

/**
 * What its investment accounts hold of the assets in its investment allowance (ITA s. 181.2(4)), at their value: shares
 * of corporations ((a), Schedule 33 line 401), their bonds and notes ((c), line 403) and financial institutions'
 * long-term debt ((d), line 404).
 */
@Builder(toBuilder = true)
record AllowanceAssets(Money shares, Money corporateDebt, Money financialInstitutionDebt) {

    static final AllowanceAssets NONE = AllowanceAssets.builder()
            .shares(Money.ZERO)
            .corporateDebt(Money.ZERO)
            .financialInstitutionDebt(Money.ZERO)
            .build();

    AllowanceAssets {
        requireNonNull(shares);
        requireNonNull(corporateDebt);
        requireNonNull(financialInstitutionDebt);
    }

    static AllowanceAssets of(List<AccountLedger> investments) {
        return AllowanceAssets.builder()
                .shares(held(investments, Investment.Type.SHARE_OF_A_CORPORATION))
                .corporateDebt(held(investments, Investment.Type.DEBT_OF_A_CORPORATION))
                .financialInstitutionDebt(held(investments, Investment.Type.LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION))
                .build();
    }

    private static Money held(List<AccountLedger> investments, Investment.Type type) {
        return investments.stream().map(l -> l.portfolio().value(type)).collect(Money.summing());
    }
}
