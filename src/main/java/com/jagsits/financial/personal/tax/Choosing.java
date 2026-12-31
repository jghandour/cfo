package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.Map;

/**
 * What the engine has where a year leaves it out: refused on the pure engine, chosen by {@link
 * ElectingPersonalTaxEngine}'s rules on its choosing copy.
 */
interface Choosing {

    /**
     * The pure engine's: a filing's claimants as the returns' and dependants' given claims leave them (one way, or
     * refused), and a return's s. 20(12) deduction refused left out; a return worked apart from its filing holds
     * the filed return's deduction.
     */
    Choosing REFUSED = new Choosing() {
        @Override
        public HouseholdClaims.Claimed claims(
                HouseholdClaims claims,
                YearReturns returns,
                Map<PersonId, TaxpayerIncome> incomes,
                boolean couple,
                FilingYear year,
                HouseholdClaims.SeparateReturns separate) {
            return claims.asGiven(returns, incomes, couple, year.donations(), year.dependants(), separate);
        }

        @Override
        public PersonalTax tax(T1Return t1, Year year, TaxpayerIncome income, Money extra, InflationIndex inflation) {
            return t1.tax(year, income, extra, inflation);
        }

        @Override
        public TaxpayerIncome apart(TaxpayerIncome income, PersonalTax filed) {
            var elections = income.elections();
            return elections.foreignTaxDeduction() != null
                            || !income.lines().foreignNonBusinessTaxPaid().isPositive()
                    ? income
                    : income.withElections(elections.withForeignTaxDeduction(
                            filed.findForeignNonBusinessIncomeTaxDeducted().orElse(Money.ZERO)));
        }
    };

    /** A filing's claimants, where the year leaves them out, and its returns with them. */
    HouseholdClaims.Claimed claims(
            HouseholdClaims claims,
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            FilingYear year,
            HouseholdClaims.SeparateReturns separate);

    /** A return, its s. 20(12) deduction where it leaves it out. */
    PersonalTax tax(T1Return t1, Year year, TaxpayerIncome income, Money extra, InflationIndex inflation);

    /**
     * A filed return's income as a return worked apart from its filing reads it (the marginal rate's, s. 118.93's
     * one return): its s. 20(12) deduction, where the income leaves it out, held as filed or chosen again.
     */
    TaxpayerIncome apart(TaxpayerIncome income, PersonalTax filed);
}
