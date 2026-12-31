package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.planning.flow.TaxCharacter.*;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * An account's income as the spousal attribution calculator takes it, by the lines {@link AccountIncome} puts it on,
 * and back. A capital dividend has no line (s. 83(2)(b)), nor has an account any withdrawal: they're left out.
 */
final class PropertyIncomes {

    private PropertyIncomes() {}

    /** An account's income by the calculator's lines. */
    static PropertyIncome of(TaxableAmounts amounts) {
        return PropertyIncome.builder()
                .interestAndInvestmentIncome(amounts.get(INTEREST)
                        .atLeastZero()
                        .plus(amounts.get(TRUST_INCOME))
                        .plus(amounts.get(FOREIGN_INCOME)))
                .foreignNonBusinessIncome(amounts.get(FOREIGN_INCOME))
                .foreignNonBusinessTaxPaid(amounts.get(FOREIGN_TAX_WITHHELD))
                .eligibleDividends(amounts.get(ELIGIBLE_DIVIDEND))
                .nonEligibleDividends(amounts.get(NON_ELIGIBLE_DIVIDEND))
                .sharesGainOrLoss(amounts.get(CAPITAL_GAIN))
                .bondsGainOrLoss(amounts.get(BOND_CAPITAL_GAIN))
                .trustCapitalGains(amounts.capitalGainsOnSlips())
                .carryingCharges(amounts.get(INVESTMENT_EXPENSE))
                .build();
    }

    /**
     * Its parts in time order by {@code weights}, each line a running total at the cent ({@link Money#sharedAtTheCent}),
     * so each line's parts add up to it.
     */
    static List<PropertyIncome> sharedInTime(PropertyIncome income, List<BigDecimal> weights) {
        var interest = income.getInterestAndInvestmentIncome().sharedAtTheCent(weights);
        var foreign = income.getForeignNonBusinessIncome().sharedAtTheCent(weights);
        var foreignTax = income.getForeignNonBusinessTaxPaid().sharedAtTheCent(weights);
        var eligible = income.getEligibleDividends().sharedAtTheCent(weights);
        var nonEligible = income.getNonEligibleDividends().sharedAtTheCent(weights);
        var shareGains = income.getSharesGainOrLoss().sharedAtTheCent(weights);
        var bondGains = income.getBondsGainOrLoss().sharedAtTheCent(weights);
        var trustGains = income.getTrustCapitalGains().sharedAtTheCent(weights);
        var charges = income.getCarryingCharges().sharedAtTheCent(weights);
        var parts = new ArrayList<PropertyIncome>(weights.size());
        for (int i = 0; i < weights.size(); i++) {
            parts.add(PropertyIncome.builder()
                    .interestAndInvestmentIncome(interest.get(i))
                    .foreignNonBusinessIncome(foreign.get(i))
                    .foreignNonBusinessTaxPaid(foreignTax.get(i))
                    .eligibleDividends(eligible.get(i))
                    .nonEligibleDividends(nonEligible.get(i))
                    .sharesGainOrLoss(shareGains.get(i))
                    .bondsGainOrLoss(bondGains.get(i))
                    .trustCapitalGains(trustGains.get(i))
                    .carryingCharges(charges.get(i))
                    .build());
        }
        return parts;
    }

    static ReturnAmounts toReturn(PropertyIncome income) {
        return ReturnAmounts.NONE.toBuilder()
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(income.getInterestAndInvestmentIncome())
                        .foreignNonBusinessIncome(income.getForeignNonBusinessIncome())
                        .foreignNonBusinessTaxPaid(income.getForeignNonBusinessTaxPaid())
                        .eligibleDividends(income.getEligibleDividends())
                        .nonEligibleDividends(income.getNonEligibleDividends())
                        .sharesGainOrLoss(income.getSharesGainOrLoss())
                        .bondsGainOrLoss(income.getBondsGainOrLoss())
                        .trustCapitalGains(income.getTrustCapitalGains())
                        .build())
                .carryingCharges(income.getCarryingCharges())
                .build();
    }

    static ReturnAmounts toGiftedReturn(PropertyIncome income) {
        return ReturnAmounts.NONE.withGiftedSecuritiesCapitalGains(income.getSharesGainOrLoss());
    }
}
