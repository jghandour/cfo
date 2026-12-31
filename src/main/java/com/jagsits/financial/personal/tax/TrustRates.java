package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;

/** The rates a trust's return is taxed at, federal and the province's alike. */
public enum TrustRates {
    /** A graduated rate estate: an individual's rates (s. 117(2)) and gift credit (s. 118.1(3) D (b)). */
    GRADUATED {
        @Override
        WorkingMoney taxOnTaxableIncome(TaxTables tables, Money taxable) {
            return tables.workingBracketTax(taxable.toWorking());
        }

        @Override
        WorkingMoney donationCredit(TaxTables tables, Money claimed, Money taxable, Money netIncome) {
            return Schedule9.credit(tables, claimed, taxable, netIncome, false);
        }

        // s. 127.55(f)(i): no minimum tax for a year throughout which the trust is a graduated rate estate.
        @Override
        Money federalTax(Money regularTax, T3Schedule12 minimumTax) {
            return regularTax;
        }
    },
    /**
     * Any other trust: the top rate on all of its taxable income (ITA s. 122(1)(a), the highest individual percentage;
     * each province's Act its own, the one split income takes) and the trusts' gift credit rate on all past the first
     * tier (s. 118.1(3) D (a); each province's Act).
     */
    TOP {
        @Override
        WorkingMoney taxOnTaxableIncome(TaxTables tables, Money taxable) {
            return taxable.toWorking().times(tables.splitIncomeRate());
        }

        @Override
        WorkingMoney donationCredit(TaxTables tables, Money claimed, Money taxable, Money netIncome) {
            return Schedule9.trustCredit(tables, claimed, netIncome);
        }

        // s. 127.5: the minimum tax where Division E's tax is less.
        @Override
        Money federalTax(Money regularTax, T3Schedule12 minimumTax) {
            return minimumTax.payable().max(regularTax);
        }
    };

    abstract WorkingMoney taxOnTaxableIncome(TaxTables tables, Money taxable);

    abstract WorkingMoney donationCredit(TaxTables tables, Money claimed, Money taxable, Money netIncome);

    abstract Money federalTax(Money regularTax, T3Schedule12 minimumTax);
}
