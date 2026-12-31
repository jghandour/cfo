package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxRequests;
import com.jagsits.financial.common.specification.corporate.Schedule1;
import com.jagsits.financial.common.specification.corporate.Schedule2;
import com.jagsits.financial.common.specification.corporate.Schedule4;
import com.jagsits.financial.common.specification.corporate.TaxableIncome;
import com.jagsits.financial.common.specification.corporate.Vintages;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import org.assertj.core.api.WithAssertions;

/** Group (1)'s schedules: identities the Act and the forms make. */
class SpinePropertiesTest implements WithAssertions {

    /** T2 line 360 ("if negative, enter 0"); the deductions never exceed the income. */
    @Property(tries = Tries.NORMAL)
    void taxableIncomeIsNeverBelowNilNorAboveIncome(@ForAll("cases") CorporateTaxCase c) {
        var schedule1 = Schedule1.of(c);
        var taxableIncome = TaxableIncome.of(c, schedule1);
        assertThat(taxableIncome.taxableIncome()).isNotNegative().isLessThanOrEqualTo(schedule1.income());
    }

    /**
     * ITA s. 3: Schedule 1's reconciliation comes to the sources' incomes and gains less their losses, exactly but for
     * what writing each of its lines to the dollar adds or takes away ({@code roundedAway}).
     */
    @Property(tries = Tries.NORMAL)
    void schedule1ReconcilesToTheSources(@ForAll("cases") CorporateTaxCase c) {
        var s1 = Schedule1.of(c);
        var sources = s1.sources();
        assertThat(s1.netIncome())
                .isEqualByComparingTo(Amounts.sum(
                        sources.businessIncome(),
                        sources.propertyIncome(),
                        sources.propertyLosses().negate(),
                        sources.taxableCapitalGains(),
                        s1.roundedAway()));
    }

    /**
     * ITA s. 111(8) "non-capital loss": (A + B) - D, A = E - F, without Schedule 4's route, exactly but for
     * what Schedule 1 wrote to the dollar (its net income, which line 110 is worked from, carries {@code roundedAway}).
     */
    @Property(tries = Tries.NORMAL)
    void theYearsNonCapitalLossIsTheActs(@ForAll("cases") CorporateTaxCase c) {
        var s1 = Schedule1.of(c);
        var ti = TaxableIncome.of(c, s1);
        var sources = s1.sources();
        BigDecimal e = Amounts.sum(
                Amounts.nil(sources.businessIncome().negate()),
                sources.propertyLosses(),
                ti.netCapitalLosses(),
                ti.taxableDividendsDeductible());
        BigDecimal f = Amounts.sum(
                Amounts.nil(sources.businessIncome()), sources.propertyIncome(), sources.taxableCapitalGains());
        assertThat(Schedule4.of(c, s1, ti).nonCapitalCurrentYear())
                .isEqualByComparingTo(Amounts.excess(e, f.add(s1.roundedAway())));
    }

    /** Schedule 4 and Schedule 2: the closing balances follow from the lines and match the balances by year. */
    @Property(tries = Tries.NORMAL)
    void balancesContinue(@ForAll("cases") CorporateTaxCase c) {
        var s1 = Schedule1.of(c);
        var ti = TaxableIncome.of(c, s1);
        var s4 = Schedule4.of(c, s1, ti);
        BigDecimal carriedBack = Amounts.sum(
                s4.nonCapitalCarryBack1(),
                s4.nonCapitalCarryBack2(),
                s4.nonCapitalCarryBack3(),
                s4.nonCapitalCarryBackForPartIV1(),
                s4.nonCapitalCarryBackForPartIV2(),
                s4.nonCapitalCarryBackForPartIV3());
        assertThat(s4.nonCapitalClosing())
                .isNotNegative()
                .isEqualByComparingTo(Amounts.sum(
                                s4.nonCapitalBeginning(),
                                s4.nonCapitalTransferred(),
                                s4.nonCapitalCurrentYear(),
                                s4.nonCapitalApplied().negate())
                        .subtract(s4.nonCapitalAppliedForPartIV())
                        .subtract(carriedBack))
                .isEqualByComparingTo(Vintages.total(s4.nonCapitalCarriedForward()));
        BigDecimal maxCarryBack = s4.nonCapitalCurrentYear()
                .add(Vintages.total(Vintages.ofThisYear(c.losses().nonCapitalTransferred())))
                .add(
                        c.losses().receivedOfTheYear() == null
                                ? BigDecimal.ZERO
                                : c.losses().receivedOfTheYear().nonCapitalElectedFromTheYear());
        assertThat(carriedBack).isLessThanOrEqualTo(maxCarryBack);
        assertThat(s4.capitalClosing()).isNotNegative();
        var s2 = Schedule2.of(c, s1, ti);
        assertThat(s2.closingBalance()).isNotNegative().isEqualByComparingTo(Vintages.total(s2.carriedForward()));
    }

    /** More business income never less taxable income: each claim grows by no more than the income does. */
    @Property(tries = Tries.NORMAL)
    void moreIncomeNeverLessTaxableIncome(@ForAll("cases") CorporateTaxCase c, @ForAll("amounts") BigDecimal more) {
        var richer = c.toBuilder()
                .statements(c.statements().toBuilder()
                        .businessIncome(c.statements().businessIncome().add(more))
                        .build())
                .build();
        assertThat(taxableIncome(richer)).isGreaterThanOrEqualTo(taxableIncome(c));
    }

    private static BigDecimal taxableIncome(CorporateTaxCase c) {
        return TaxableIncome.of(c, Schedule1.of(c)).taxableIncome();
    }

    @Provide
    Arbitrary<CorporateTaxCase> cases() {
        return CorporateTaxRequests.years();
    }

    @Provide
    Arbitrary<BigDecimal> amounts() {
        return Arbitraries.longs().between(1, 50_000_000).map(c -> BigDecimal.valueOf(c, 2));
    }
}
