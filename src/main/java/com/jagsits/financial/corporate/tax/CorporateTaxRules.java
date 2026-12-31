package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.SortedMap;
import lombok.Builder;

/**
 * The law's corporate figures a projection needs before the year's facts are known, or with no corporation's year to ask
 * for: the dividend refund rate (s. 129(1)), a year's instalments from last year's return (s. 157(1)(a)(ii), (3)), the
 * capital dividend account by day through a day of the year (s. 83(2)(a)) and the day a year's return is due (s.
 * 150(1)(a)). Each is what {@link CorporateTaxCalculator#calculate} works out with the same tables, so the two agree.
 */
public interface CorporateTaxRules {
    /**
     * A taxation year's instalments at a frequency, from last year's tax (option 2), before the year's own tax: as
     * {@link CorporateTaxCalculator#calculate} works them out once it knows the frequency, last year's dividend refund
     * standing in for the year's (s. 157(3)) and the year's tax not tested against the $3,000 (s. 157(2.1)(a)).
     */
    Instalments instalments(TaxYear taxYear, Province province, InstalmentFrequency frequency, Opening opening);

    /**
     * A taxation year's instalments at a frequency, from last year's tax (option 2), as {@link
     * CorporateTaxCalculator#calculate} works them out with the year's own dividend refund (s. 157(3)(b), (3.1)(b)) and
     * its federal and provincial tax, tested against the $3,000 (s. 157(2.1)(a); the province's the same), given: a
     * projection's from the year's return as it last worked it.
     */
    Instalments instalments(
            TaxYear taxYear, Province province, InstalmentFrequency frequency, Opening opening, YearsTax yearsTax);

    /** The year's own dividend refund and tax as its instalments read them (s. 157(2.1)(a), (3)(b), (3.1)(b)). */
    @Builder(toBuilder = true)
    record YearsTax(Money dividendRefund, Money federalTax, Money provincialTax) {
        public YearsTax {
            requireNonNull(dividendRefund);
            requireNonNull(federalTax);
            requireNonNull(provincialTax);
        }
    }

    /**
     * A year's instalments, each base and its days, and last year's balance-due day.
     *
     * @param tables the year's federal and provincial tables, as the year's tax reads them
     */
    @Builder(toBuilder = true)
    record Instalments(
            Money federalBase,
            Money provincialBase,
            Money secondFederalBase,
            Money secondProvincialBase,
            List<Instalment> instalments,
            DueDay lastYearBalanceDue,
            TablesUsed tables,
            boolean federalRequired,
            boolean provincialRequired) {

        public Instalments {
            requireNonNull(federalBase);
            requireNonNull(provincialBase);
            secondFederalBase = secondFederalBase == null ? Money.ZERO : secondFederalBase;
            secondProvincialBase = secondProvincialBase == null ? Money.ZERO : secondProvincialBase;
            instalments = List.copyOf(instalments);
            requireNonNull(lastYearBalanceDue);
            requireNonNull(tables);
        }

        /** What's paid by them, each instalment to the cent: T2 line 840, which the balance takes off. */
        Money paid() {
            return instalments.stream().map(Instalment::amount).collect(Money.summing());
        }
    }

    /**
     * The taxable dividends that would recover each RDTOH balance in the taxation year (s. 129(1)), as the year's
     * return gives what its end leaves (the response's {@code dividendsToRecoverRdtoh}); a balance below nil recovers
     * nothing.
     */
    RdtohRecovery dividendsToRecoverRdtoh(TaxYear taxYear, Money eligibleRdtoh, Money nonEligibleRdtoh);

    /**
     * The capital dividend account immediately before the last of {@code events}' capital dividends, none of the year's
     * paid (s. 83(2)(a)): as {@link CorporateTaxCalculator#calculate} lists it for that day ({@code
     * CorporateTax.cdaBeforeDividends}), a day's other events before its dividends, or the opening's where the days
     * don't move it. The days are the year's so far, so none of the year-end rows the return adds for what the days
     * don't date.
     *
     * @param opening the year's opening, its notional accounts at the start the account's
     */
    Money cdaBeforeLastDividends(TaxYear taxYear, LawChanges law, Opening opening, CdaEvents events);

    /**
     * The dated events through the day for {@link #cdaBeforeLastDividends}.
     *
     * @param separateReceived of the capital dividends the days give as received, those separate taxable dividends in
     *     their place (s. 184(3)(d)(ii)), by the day their payer's original dividend became payable
     * @param lifeInsurance    the policies whose proceeds it received through the days
     * @param woundUp          the subsidiaries wound up into it through the days (the request's
     *     {@code receivedOnWindingUp}): their parts its own from the day it receives their assets
     */
    @Builder(toBuilder = true)
    record CdaEvents(
            List<CdaDay> days,
            SortedMap<LocalDate, Money> separateReceived,
            List<CorporateLifeInsurance> lifeInsurance,
            List<ReceivedOnWindingUp> woundUp) {
        public CdaEvents {
            days = List.copyOf(days);
            separateReceived = Maps.copyOfSorted(separateReceived);
            lifeInsurance = List.copyOf(lifeInsurance);
            woundUp = List.copyOf(woundUp);
        }
    }

    /**
     * The day a taxation year's return is due: within six months after the year's end (s. 150(1)(a)); and the day it
     * may be filed, a holiday running it to the next day that isn't (Interpretation Act s. 26).
     */
    DueDay filingDue(TaxYear taxYear);

    /** The federal business limit for {@code year} before allocation and reductions (ITA s. 125(2); Schedule 23). */
    Money federalBusinessLimit(Year year);

    /** The law's capital gains inclusion rate for {@code year} (s. 38(a)), before a stress case's change. */
    Rate lawInclusionRate(Year year);

    /**
     * The share of a subsidiary's property that counts as "all or substantially all" on a winding-up (Income Tax
     * Regulations s. 5301(6); Folio S4-F8-C1 ¶1.15: 90%).
     */
    Ratio substantiallyAllPropertyShare(Year year);
}
