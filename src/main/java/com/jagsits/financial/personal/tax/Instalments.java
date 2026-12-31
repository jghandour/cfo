package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * A year's quarterly instalments, one item for each of the year's instalment days, as CRA's instalment reminder shows
 * a row for each due date (s. 161(4.01): whichever method asks least by a day is the one interest is charged on).
 *
 * @param required                    the year's net tax owing and that of one of the 2 preceding years are over the
 *     threshold (s. 156.1(2)(b))
 * @param precedingYearsOverThreshold the second half of that test, which the year's own tax isn't needed for: either
 *     preceding year's over the threshold (when CRA sends its reminders)
 * @param instalments                 the instalments, by due date
 * @param selfEmployedContributionsByInstalments the CPP contributions on self-employed earnings are paid with the
 *     instalments, each day's contributions part beside its tax: instalments of the tax are required and the year's
 *     contributions are over $40 (CPP Act s. 33(1)); otherwise they're paid with the balance
 */
@Builder(toBuilder = true)
public record Instalments(
        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(2)(b)", name = "No instalment required")
        boolean required,

        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(2)(b)", name = "No instalment required")
        boolean precedingYearsOverThreshold,

        List<Instalment> instalments,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(1)", name = "Payment of contributions")
        boolean selfEmployedContributionsByInstalments) {

    public Instalments {
        instalments = List.copyOf(instalments);
    }

    /**
     * An instalment day and what each method asks on it.
     *
     * @param dueDate       the day s. 156(1)(a) names
     * @param paymentDate   the day it may be paid: its due date, or the next day that isn't a holiday where it is one
     *     (Interpretation Act s. 26); the day the projection pays it
     * @param currentYear   a quarter of the year's estimated tax payable (s. 156(1)(a)(i))
     * @param priorYear     a quarter of the preceding year's instalment base, its tax payable (s. 156(1)(a)(ii); Reg.
     *     5300)
     * @param noCalculation March and June a quarter of the second preceding year's instalment base, September and
     *     December half of what the preceding year's exceeds half of it by (s. 156(1)(b))
     * @param reminders     what CRA's reminders ask (s. 161(4.01)(d)): the no-calculation option on net tax owing,
     *     what's withheld already netted
     * @param contributions the CPP contributions on self-employed earnings due beside the tax by each method (CPP Act
     *     s. 33(3)), where they're paid by instalments
     */
    @Builder
    public record Instalment(
            LocalDate dueDate,
            LocalDate paymentDate,

            @Statute(act = Act.INCOME_TAX_ACT, section = "156(1)", name = "Individuals' quarterly instalments")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "161(4.01)",
                    name = "Limitation on interest for other individuals")
            Money currentYear,

            @Statute(act = Act.INCOME_TAX_ACT, section = "156(1)", name = "Individuals' quarterly instalments")
            @Statute(act = Act.INCOME_TAX_ACT, section = "161(9)", name = "Definitions of instalment base")
            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5300", name = "Instalment base of an individual")
            Money priorYear,

            @Statute(act = Act.INCOME_TAX_ACT, section = "156(1)", name = "Individuals' quarterly instalments")
            Money noCalculation,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "161(4.01)",
                    name = "Limitation on interest for other individuals")
            Money reminders,

            Contributions contributions)
            implements InstalmentDay {

        public Instalment {
            requireNonNull(dueDate);
            requireNonNull(paymentDate);
            requireNonNull(currentYear);
            requireNonNull(priorYear);
            requireNonNull(noCalculation);
            requireNonNull(reminders);
            requireNonNull(contributions);
        }
    }

    /**
     * What each method asks of the CPP contributions on self-employed earnings on an instalment day (CPP Act s. 33(3)),
     * as the tax's methods: a quarter of the year's estimate ((a)(i)) or of the preceding year's ((a)(ii)), or the
     * second preceding year's quarter in March and June and half of what the preceding year's exceeds half of it by in
     * September and December ((b)). CRA's reminders ask the last (CPP Act s. 34(4)(d): "the amounts stated ... in
     * the notices ... sent to the person by the Minister"; s. 36 applies the Income Tax Act only subject to the Part).
     * s. 34(4)(a)'s measure for interest, the year's contributions less $40, is none of these rows: they are what s.
     * 33(3) asks.
     */
    @Builder
    public record Contributions(
            @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
            Money currentYear,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
            Money priorYear,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
            Money noCalculation,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
            Money reminders) {

        public static final Contributions NONE = builder()
                .currentYear(Money.ZERO)
                .priorYear(Money.ZERO)
                .noCalculation(Money.ZERO)
                .reminders(Money.ZERO)
                .build();

        public Contributions {
            requireNonNull(currentYear);
            requireNonNull(priorYear);
            requireNonNull(noCalculation);
            requireNonNull(reminders);
        }
    }

    /**
     * What an instalment day leaves to pay under a method measured on tax payable: what the method asks by then, less
     * what's been withheld (remitted on account of the year's tax as it's withheld, s. 153(1)) and paid by instalments
     * by then, at the cent as it's paid; none below nil.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "153(1)", name = "Withholding")
    public static Money leftToPay(Money dueByThen, Money withheldByThen, Money paidByThen) {
        return dueByThen.minus(withheldByThen).minus(paidByThen).atLeastZero();
    }

    /**
     * The facts a year's instalments are worked out from.
     *
     * @param estimated            the year's own instalment bases, as estimated (the current-year option)
     * @param netTaxOwing          the year's net tax owing (s. 156.1(1)), for the year's own test
     * @param lastYear             the preceding year's instalment bases
     * @param yearBefore           the second preceding year's
     * @param lastYearNetTaxOwing  the preceding year's net tax owing
     * @param yearBeforeNetTaxOwing the second preceding year's
     * @param dateOfDeath an individual's death: no instalment due on or after it (s. 156.1(3)); none,
     *     {@code LocalDate.MAX}
     * @param contributions        the year's CPP contributions required on self-employed earnings (CPP Act s. 10), as
     *     estimated: s. 33(3)(a)(i)'s, and s. 33(1)'s $40 test
     * @param contributionsLastYear the preceding year's (s. 33(3)(a)(ii), (b)(ii))
     * @param contributionsYearBefore the second preceding year's (s. 33(3)(b))
     */
    @Builder
    public record Facts(
            InstalmentBases estimated,
            Money netTaxOwing,
            InstalmentBases lastYear,
            InstalmentBases yearBefore,
            Money lastYearNetTaxOwing,
            Money yearBeforeNetTaxOwing,
            LocalDate dateOfDeath,
            Money contributions,
            Money contributionsLastYear,
            Money contributionsYearBefore) {

        public Facts {
            requireNonNull(estimated);
            requireNonNull(netTaxOwing);
            requireNonNull(lastYear);
            requireNonNull(yearBefore);
            requireNonNull(lastYearNetTaxOwing);
            requireNonNull(yearBeforeNetTaxOwing);
            requireNonNull(dateOfDeath);
            requireNonNull(contributions);
            requireNonNull(contributionsLastYear);
            requireNonNull(contributionsYearBefore);
        }

        public static FactsBuilder builder() {
            return new FactsBuilder()
                    .estimated(InstalmentBases.NONE)
                    .netTaxOwing(Money.ZERO)
                    .lastYear(InstalmentBases.NONE)
                    .yearBefore(InstalmentBases.NONE)
                    .lastYearNetTaxOwing(Money.ZERO)
                    .yearBeforeNetTaxOwing(Money.ZERO)
                    .dateOfDeath(LocalDate.MAX)
                    .contributions(Money.ZERO)
                    .contributionsLastYear(Money.ZERO)
                    .contributionsYearBefore(Money.ZERO);
        }
    }
}
