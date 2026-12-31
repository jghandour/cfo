package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.planning.flow.TaxCharacter.*;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.math.RoundingMode;
import java.util.Map;

final class AccountIncome {

    private AccountIncome() {}

    static void addOwned(Map<PersonId, ReturnAmounts> income, Account account, TaxableAmounts amounts) {
        account.holderShares()
                .forEach((holder, share) -> income.merge(holder, of(amounts, share), ReturnAmounts::plus));
    }

    /**
     * Interest and foreign income are investment income; RRIF withdrawals are kept apart (their line depends on the
     * owner's age); an account's interest for the year is none when negative. Withdrawals aren't shared: registered
     * accounts are never joint.
     */
    static ReturnAmounts of(TaxableAmounts amounts, Rate share) {
        return ReturnAmounts.NONE.toBuilder()
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(amounts.get(INTEREST)
                                .atLeastZero()
                                .plus(amounts.get(FOREIGN_INCOME))
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .rrspIncome(amounts.get(RRSP_WITHDRAWAL))
                        .fhsaIncome(amounts.get(FHSA_WITHDRAWAL).isPositive() ? amounts.get(FHSA_WITHDRAWAL) : null)
                        .fhsaOtherIncome(amounts.get(FHSA_AT_DEATH).isPositive() ? amounts.get(FHSA_AT_DEATH) : null)
                        .otherIncome(amounts.get(RRIF_AT_DEATH)
                                .plus(amounts.get(TRUST_INCOME)
                                        .times(share)
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                        .foreignNonBusinessIncome(
                                amounts.get(FOREIGN_INCOME).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .foreignNonBusinessTaxPaid(amounts.get(FOREIGN_TAX_WITHHELD)
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .eligibleDividends(amounts.get(ELIGIBLE_DIVIDEND)
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .nonEligibleDividends(amounts.get(NON_ELIGIBLE_DIVIDEND)
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .sharesGainOrLoss(
                                amounts.get(CAPITAL_GAIN).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .bondsGainOrLoss(amounts.get(BOND_CAPITAL_GAIN)
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .slipCapitalGains(amounts.get(SLIP_CAPITAL_GAIN)
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .trustCapitalGains(amounts.get(TRUST_CAPITAL_GAIN)
                                .times(share)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .build())
                .rrifWithdrawals(amounts.get(RRIF_WITHDRAWAL))
                .carryingCharges(
                        amounts.get(INVESTMENT_EXPENSE).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }
}
