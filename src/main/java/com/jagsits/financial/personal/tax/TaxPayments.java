package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.Instalments.Contributions;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

/**
 * reference/tax/personal/payments.json; a time limit falling on a holiday runs to the next day that isn't one
 * (Interpretation Act s. 26).
 */
public interface TaxPayments {

    TablesUsed tablesUsed();

    /** The usual balance-due day in {@code year}, April 30 (ITA s. 248(1) "balance-due day" (c)). */
    LocalDate balanceDueIn(Year year);

    /**
     * The balance-due day of {@code taxationYear}'s return for one who died on {@code death} (any later day: alive): the
     * usual one, or six months after a death after October of the year and before the usual day's May (ITA s. 248(1)
     * "balance-due day" (b)); and the day it may be paid, past a holiday.
     */
    default DueDay balanceDueDay(Year taxationYear, LocalDate death) {
        Year due = taxationYear.plusYears(1);
        boolean late = !death.isBefore(taxationYear.atMonth(11).atDay(1))
                && death.isBefore(due.atMonth(5).atDay(1));
        LocalDate day = late ? death.plusMonths(6) : balanceDueIn(due);
        return DueDay.builder().dueDate(day).paymentDate(dueOn(day)).build();
    }

    /** A trust's balance-due day for a taxation year ending on December 31 (ITA s. 248(1) "balance-due day" (a)(ii)). */
    DueDay trustBalanceDueDay(Year taxationYear);

    /**
     * Part XI.01 (TFSA and FHSA) excess-tax return and payment due day for {@code taxationYear}: before July of the
     * following calendar year (June 30, ITA s. 207.07(1)), adjusted past holidays (Interpretation Act s. 26).
     */
    DueDay partXI01DueDay(Year taxationYear);

    /**
     * Part X.1 (RRSP) and Part X.4 (RESP) excess-tax return and payment due day for {@code taxationYear}: within 90
     * days after the end of the year (ITA ss. 204.3(1), 204.92), adjusted past holidays (Interpretation Act s. 26).
     */
    DueDay partXExcessTaxDueDay(Year taxationYear);

    /**
     * The day a time limit falling on {@code day} expires (a balance-due day the Act sets from a date, a death's).
     */
    LocalDate dueOn(LocalDate day);

    /**
     * Instalments are due when last year's net tax owing (tax − withholding) was more than this.
     */
    Money instalmentThreshold();

    /**
     * CPP contributions on self-employed earnings at most this are paid with the balance, not by instalments (CPP Act
     * s. 33(1)).
     */
    Money selfEmployedContributionsThreshold();

    /** The year's instalment due dates (s. 156(1)). */
    List<LocalDate> instalmentDueDatesIn(Year year);

    /** The days the year's instalments may be paid: each due date, or the next day that isn't a holiday where it is. */
    List<LocalDate> instalmentDatesIn(Year year);

    /**
     * {@code year}'s instalments, each method's on each of its instalment days (s. 156(1), 161(4.01)): the current-year
     * on the estimate, the prior-year and no-calculation on the instalment bases, CRA's reminders as the no-calculation
     * option on net tax owing (s. 161(4.01)(d)); due when the year's net tax owing and one of the two preceding years'
     * are over the threshold (s. 156.1(2)(b)); none due on or after a death (s. 156.1(3)). Each tax's on its own base
     * (s. 180.2(6) and s. 204.94(4) apply s. 156 to Parts I.2 and X.5, the province's Act its own), the day's the total:
     * s. 156(1)(b)(ii)'s excess is each tax's, at least nil, the year before's base taken as it is (Reg. 5300's never
     * below nil; a province's as its own Act's words give it, which may be). Every base's days take s.
     * 156(1)'s shape, the province's too. Each at the cent, as CRA's reminders ask and an instalment
     * is paid: the Act sizes each day's on its own (a quarter of a base, half of an excess), so each is that figure
     * rounded half up, not a share of the year's. The CPP contributions on self-employed earnings follow the tax's
     * days by the same methods (CPP Act s. 33(3)) where the tax's instalments are required and the contributions are
     * over s. 33(1)'s $40; the test is the tax's alone (s. 156.1(1)'s net tax owing has no contributions in it).
     */
    default Instalments instalments(Year year, Instalments.Facts facts) {
        var dueDates = instalmentDueDatesIn(year);
        var paymentDates = instalmentDatesIn(year);
        int count = dueDates.size();
        Money threshold = instalmentThreshold();
        boolean preceding = facts.lastYearNetTaxOwing().compareTo(threshold) > 0
                || facts.yearBeforeNetTaxOwing().compareTo(threshold) > 0;
        boolean required = facts.netTaxOwing().compareTo(threshold) > 0 && preceding;
        boolean contributionsByInstalments =
                required && facts.contributions().isGreaterThan(selfEmployedContributionsThreshold());
        Money currentYear = quarters(facts.estimated(), count);
        Money priorYear = quarters(facts.lastYear(), count);
        boolean hasFirst = false;
        Money noCalcFirst = Money.ZERO;
        Money remFirst = Money.ZERO;
        Contributions contribFirst = Contributions.NONE;
        boolean hasSecond = false;
        Money noCalcSecond = Money.ZERO;
        Money remSecond = Money.ZERO;
        Contributions contribSecond = Contributions.NONE;
        var items = new ArrayList<Instalments.Instalment>(count);
        for (int i = 0; i < count; i++) {
            if (!dueDates.get(i).isBefore(facts.dateOfDeath())) {
                continue;
            }
            boolean firstHalf = dueDates.get(i).getMonthValue() <= 6;
            Money noCalc;
            Money rem;
            Contributions contrib;
            if (firstHalf) {
                if (!hasFirst) {
                    noCalcFirst = noCalculation(true, count, facts.lastYear(), facts.yearBefore());
                    remFirst = noCalculation(true, count, facts.lastYearNetTaxOwing(), facts.yearBeforeNetTaxOwing());
                    contribFirst = contributionsByInstalments ? contributions(true, count, facts) : Contributions.NONE;
                    hasFirst = true;
                }
                noCalc = noCalcFirst;
                rem = remFirst;
                contrib = contribFirst;
            } else {
                if (!hasSecond) {
                    noCalcSecond = noCalculation(false, count, facts.lastYear(), facts.yearBefore());
                    remSecond = noCalculation(false, count, facts.lastYearNetTaxOwing(), facts.yearBeforeNetTaxOwing());
                    contribSecond =
                            contributionsByInstalments ? contributions(false, count, facts) : Contributions.NONE;
                    hasSecond = true;
                }
                noCalc = noCalcSecond;
                rem = remSecond;
                contrib = contribSecond;
            }
            items.add(Instalments.Instalment.builder()
                    .dueDate(dueDates.get(i))
                    .paymentDate(paymentDates.get(i))
                    .currentYear(currentYear)
                    .priorYear(priorYear)
                    .noCalculation(noCalc)
                    .reminders(rem)
                    .contributions(contrib)
                    .build());
        }
        return Instalments.builder()
                .required(required)
                .precedingYearsOverThreshold(preceding)
                .instalments(items)
                .selfEmployedContributionsByInstalments(contributionsByInstalments)
                .build();
    }

    /** CPP Act s. 33(3): each method's on the contributions, as s. 156(1)'s on a base. */
    private static Contributions contributions(boolean firstHalf, int count, Instalments.Facts facts) {
        Money noCalculation =
                noCalculation(firstHalf, count, facts.contributionsLastYear(), facts.contributionsYearBefore());
        return Contributions.builder()
                .currentYear(quarter(facts.contributions(), count))
                .priorYear(quarter(facts.contributionsLastYear(), count))
                .noCalculation(noCalculation)
                .reminders(noCalculation)
                .build();
    }

    /** Each tax's quarter of its base, at the cent, the day's their total. */
    private static Money quarters(InstalmentBases bases, int instalments) {
        var each = bases.each();
        Money total = Money.ZERO;
        for (int i = 0; i < each.size(); i++) {
            total = total.plus(quarter(each.get(i), instalments));
        }
        return total;
    }

    /** {@link #noCalculation(boolean, int, Money, Money)} on each tax's bases, the day's their total. */
    private static Money noCalculation(
            boolean firstHalf, int count, InstalmentBases lastYear, InstalmentBases yearBefore) {
        var last = lastYear.each();
        var before = yearBefore.each();
        Money total = Money.ZERO;
        for (int i = 0; i < last.size(); i++) {
            total = total.plus(noCalculation(firstHalf, count, last.get(i), before.get(i)));
        }
        return total;
    }

    /** March and June a quarter of {@code yearBefore}, September and December half of what last exceeds half of it by. */
    private static Money noCalculation(boolean firstHalf, int count, Money lastYear, Money yearBefore) {
        if (firstHalf) {
            return quarter(yearBefore, count);
        }
        return lastYear.toWorking()
                .minus(yearBefore.toWorking().dividedBy(BigDecimal.TWO))
                .atLeastZero()
                .dividedBy(BigDecimal.TWO)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Money quarter(Money base, int instalments) {
        return base.atLeastZero()
                .dividedBy(BigDecimal.valueOf(instalments))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
