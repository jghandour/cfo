package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialInstalmentBase;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import lombok.Builder;

/**
 * One province's tax on a trust's return (the T3's provincial form), on the tables its ProvincialTax reads: a graduated
 * rate estate's or another trust's. Another province is another implementation, a bean of the province's own
 * config, picked by the estate's province (EstateIncome). A trust is an individual under the province's Act too, so
 * its instalment base is the province's rule's, on the trust's tax.
 */
interface ProvincialTrustTax extends ProvincialInstalmentBase<PersonalTaxEngine.ProvincialEstateTax> {

    Province province();

    /** Tables this province's trust tax reads for the year. */
    TablesUsed tablesUsed(Year year);

    /** Rounding noise and step bounds for this province's trust return in solver searches. */
    PersonalTaxEngine.ProvincialTrustSolverBounds solverBounds();

    /**
     * A trust's tax on taxable income at its rates ({@code income}): the province's rates less its credit on the
     * {@code donations} claimed, what it adds for the trust, less its dividend tax credit (not below 0), less its
     * foreign tax credit from {@code foreignTax} on its own share of the net income, with what the province adds
     * for the {@code minimumTax} or takes off for its carryover. What it adds or takes off reads the federal figures alone, its carryover a share of the
     * federal carryover applied, so the tax doesn't jump where the federal minimum tax starts or stops applying (the
     * carryover applied is nil wherever it applies: T3Return.leastTaxClaim).
     */
    Tax tax(
            Year year,
            InflationIndex inflation,
            TrustIncome income,
            Money donations,
            ForeignTax foreignTax,
            FederalMinimumTax minimumTax);

    /** The trust's fixed income and dividend credit figures across gift-claim evaluations. */
    @Builder(toBuilder = true)
    record TrustIncome(TrustRates rates, Money taxableIncome, Money netIncome, Money dividendTaxCredit) {

        public TrustIncome {
            requireNonNull(rates);
            requireNonNull(taxableIncome);
            requireNonNull(netIncome);
            requireNonNull(dividendTaxCredit);
        }
    }

    /**
     * One province's trust tax with what its foreign tax credit takes off it (for {@code CREDIT_FIRST}).
     *
     * @param amounts               the province's tax lines
     * @param foreignTaxCreditTaken the provincial foreign tax credit allowed, up to the province's tax before it: what
     *     it takes off that tax
     * @param donationsLevel   a figure the province's tax reads the donations claimed through alone, the federal
     *                         figures it reads held still, and that never falls as they grow: two claims at the same
     *                         federal gift credit and the same figure have the province's tax the same at every claim
     *                         between them (the gift claim's search closes that stretch whole: T3Return)
     */
    @Builder(toBuilder = true)
    record Tax(PersonalTaxEngine.ProvincialEstateTax amounts, Money foreignTaxCreditTaken, Money donationsLevel) {

        public Tax {
            requireNonNull(amounts);
            requireNonNull(foreignTaxCreditTaken);
            requireNonNull(donationsLevel);
        }
    }

    /**
     * The federal foreign tax figures a province's credit rests on.
     *
     * @param nonBusinessIncomeTax the non-business-income tax paid less what ITA s. 20(11) and (12) deduct
     * @param federalAllowed       what ITA s. 126(1) allows of the non-business-income tax, claimed or not (Form T3 FFT
     *     line 12)
     * @param specialCredit        the federal special foreign tax credit (ITA s. 127.54(2); Schedule 12 line 12290)
     * @param foreignIncome        ITA s. 126(1)(b)(i)'s qualifying income from the foreign country
     * @param foreignShareDeductions what ITA s. 126(1)(b)(ii)(A)(III) deducts from the income the federal share is on
     *     (s. 111(1)(b)'s net capital losses), which a province's share may take off its own income too
     */
    @Builder
    record ForeignTax(
            Money nonBusinessIncomeTax,
            Money federalAllowed,
            Money specialCredit,
            Money foreignIncome,
            Money foreignShareDeductions) {}

    /**
     * The federal minimum tax's figures a province's own rests on.
     *
     * @param excess           the minimum tax over Division E's tax, where it applies (s. 127.5)
     * @param carryoverApplied the minimum tax carryover deducted (s. 120.2(1))
     * @param rate             s. 127.51's A
     */
    @Builder
    record FederalMinimumTax(Money excess, Money carryoverApplied, Rate rate) {}
}
