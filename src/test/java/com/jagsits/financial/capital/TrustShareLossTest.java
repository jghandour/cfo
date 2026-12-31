package com.jagsits.financial.capital;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class TrustShareLossTest implements WithAssertions {

    /** (a)(iii)'s 1/2. */
    private static final Rate HALF = Rate.of("0.5");

    private static TrustShareLoss.OnTheShares.OnTheSharesBuilder none() {
        return TrustShareLoss.OnTheShares.builder()
                .capitalDividends(Money.ZERO)
                .taxableDividends(Money.ZERO)
                .designatedToCorporationsPartnershipsOrTrusts(Money.ZERO)
                .lifeInsuranceCapitalDividendsDesignated(Money.ZERO);
    }

    @Test
    void designatedToACorporationTakesTheWholeLossNeverPastIt() {
        var dividends = none().designatedToCorporationsPartnershipsOrTrusts(Money.of(50_000))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends, HALF)).isEqualTo(Money.of(30_000));
    }

    @Test
    void capitalDividendsComeOffPastTheTaxableOnes() {
        // (3.2)(a): the lesser of $20,000 and $30,000 - $5,000.
        var dividends = none().capitalDividends(Money.of(20_000))
                .taxableDividends(Money.of(5_000))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends, HALF)).isEqualTo(Money.of(20_000));
    }

    @Test
    void taxableDividendsPastTheLossLeaveNothingForTheCapitalOnes() {
        var dividends = none().capitalDividends(Money.of(20_000))
                .taxableDividends(Money.of(40_000))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends, HALF)).isEqualTo(Money.ZERO);
    }

    @Test
    void afterAnSection104_4DayHalfTheLesserOfTheLossAndTheDaysGainIsLeftOut() {
        // (3.3)(a): min($20,000, $30,000) - 1/2 x min($30,000, $40,000) = $5,000.
        var dividends = none().capitalDividends(Money.of(20_000))
                .deemedDispositionGain(Money.of(40_000))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends, HALF)).isEqualTo(Money.of(5_000));
    }

    @Test
    void afterAnSection104_4DayThatGaveALossNothingIsLeftOut() {
        var dividends = none().capitalDividends(Money.of(20_000))
                .deemedDispositionGain(Money.ZERO)
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends, HALF)).isEqualTo(Money.of(20_000));
    }

    @Test
    void lifeInsuranceCapitalDividendsDesignatedCountUnderSection3_2Alone() {
        var dividends = none().lifeInsuranceCapitalDividendsDesignated(Money.of(10_000));

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends.build(), HALF))
                .isEqualTo(Money.of(10_000));
        assertThat(TrustShareLoss.stopLoss(
                        Money.of(30_000),
                        dividends.deemedDispositionGain(Money.of(1_000)).build(),
                        HALF))
                .isEqualTo(Money.ZERO);
    }

    @Test
    void aGraduatedRateEstatesSharesFromTheDeathLeaveOutHalfTheLesserOfTheLossAndTheGainAtDeath() {
        // (3.2)(a): min($20,000, $30,000) - 1/2 x min($30,000, $24,000) = $8,000; (b)(ii) still counts, $1,000.
        var dividends = none().capitalDividends(Money.of(20_000))
                .lifeInsuranceCapitalDividendsDesignated(Money.of(1_000))
                .capitalGainAtDeath(Money.of(24_000))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(30_000), dividends, HALF)).isEqualTo(Money.of(9_000));
    }

    @Test
    void aSection104_4DaysGainAndAGainAtDeathAreNeverBothGiven() {
        var dividends = none().deemedDispositionGain(Money.of(1_000)).capitalGainAtDeath(Money.of(1_000));

        assertThatIllegalArgumentException().isThrownBy(dividends::build);
    }

    @Test
    void halfACentIsWrittenUp() {
        // (3.3)(a): min($1, $0.01) - 1/2 x $0.01 = $0.005.
        var dividends = none().capitalDividends(Money.of(1))
                .deemedDispositionGain(Money.of("0.01"))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of("0.01"), dividends, HALF)).isEqualTo(Money.of("0.01"));
    }

    @Test
    void lessThanFivePercentEstablishedLeavesADesignatedDividendOutOfBAsFivePercentOrLess() {
        // (C)(II) and (3.32)(a) name the trust, the beneficiary and those not at arm's length with it.
        var dividend = TrustShareLoss.Dividend.builder()
                .kind(TrustShareLoss.Kind.TAXABLE)
                .designated(true)
                .lessThanFivePercentOfEachClassOwned(true)
                .ownedThroughout(true)
                .build();

        assertThat(dividend.countedIn()).containsExactly(TrustShareLoss.Counted.TAXABLE_DIVIDENDS);
    }

    @Test
    void lessThanFivePercentWithoutThe365DaysCountsInBAlone() {
        var dividend = TrustShareLoss.Dividend.builder()
                .kind(TrustShareLoss.Kind.TAXABLE)
                .designated(true)
                .lessThanFivePercentOfEachClassOwned(true)
                .build();

        assertThat(dividend.countedIn())
                .containsExactly(TrustShareLoss.Counted.DESIGNATED_TO_CORPORATIONS_PARTNERSHIPS_OR_TRUSTS);
    }

    @Test
    void lessThanFivePercentEstablishedLeavesADesignatedLifeInsuranceCapitalDividendOutUnderSection3_31() {
        // (3.31)(a)(i) for a dividend designated under s. 104(20) names (C)(II)'s persons too.
        var designated = TrustShareLoss.Dividend.builder()
                .kind(TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL)
                .designated(true)
                .lessThanFivePercentOfEachClassOwned(true)
                .ownedThroughout(true)
                .build();

        var withoutTheFact = TrustShareLoss.Dividend.builder()
                .kind(TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL)
                .designated(true)
                .ownedThroughout(true)
                .build();

        assertThat(designated.countedIn()).isEmpty();
        assertThat(withoutTheFact.countedIn())
                .containsExactly(TrustShareLoss.Counted.LIFE_INSURANCE_CAPITAL_DIVIDENDS_DESIGNATED);
    }

    @Test
    void lessThanFivePercentEstablishedLeavesNoKeptCapitalDividendOut() {
        // (3.31)(a)(ii), a dividend the trust kept, names the trust and those not at arm's length with it alone.
        var kept = TrustShareLoss.Dividend.builder()
                .kind(TrustShareLoss.Kind.CAPITAL)
                .lessThanFivePercentOfEachClassOwned(true)
                .ownedThroughout(true)
                .build();

        assertThat(kept.countedIn()).containsExactly(TrustShareLoss.Counted.CAPITAL_DIVIDENDS);
    }

    @Test
    void aGainIsUntouched() {
        var dividends = none().designatedToCorporationsPartnershipsOrTrusts(Money.of(50_000))
                .build();

        assertThat(TrustShareLoss.stopLoss(Money.of(1_000).negate(), dividends, HALF))
                .isEqualTo(Money.ZERO);
    }

    private static TrustShareLoss.Dividend.DividendBuilder designated(TrustShareLoss.Kind kind) {
        return TrustShareLoss.Dividend.builder().kind(kind).designated(true);
    }

    /**
     * s. 112(6.1)(a), (b)(iii): any dividend but one received under s. 84(3) is qualified; a s. 84(3) one where the
     * trust received it (kept, or not a taxable dividend), or designated it to a private corporation from another
     * private payer, a trust that doesn't designate it, a partnership of such members, or one an individual received.
     */
    @Test
    void aSection84_3DividendIsQualifiedOnlyAsItsBeneficiaryIs() {
        assertThat(designated(TrustShareLoss.Kind.TAXABLE).build().qualified()).isTrue();
        var redemption = designated(TrustShareLoss.Kind.TAXABLE).receivedUnderSubsection84_3(true);
        assertThat(redemption.build().qualified()).isFalse();
        assertThat(redemption.build().toString()).contains("receivedUnderSubsection84_3=true");
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .receivedUnderSubsection84_3(true)
                        .designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation(true)
                        .build()
                        .qualified())
                .isTrue();
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .receivedUnderSubsection84_3(true)
                        .designatedToATrustThatDoesNotDesignateIt(true)
                        .build()
                        .qualified())
                .isTrue();
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .receivedUnderSubsection84_3(true)
                        .designatedToAPartnershipWhoseMembersQualify(true)
                        .build()
                        .qualified())
                .isTrue();
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .receivedUnderSubsection84_3(true)
                        .receivedByAnIndividual(true)
                        .build()
                        .qualified())
                .isTrue();
        // Kept by the trust, or a dividend s. 104(19) doesn't deem not received by it.
        assertThat(TrustShareLoss.Dividend.builder()
                        .kind(TrustShareLoss.Kind.TAXABLE)
                        .receivedUnderSubsection84_3(true)
                        .build()
                        .qualified())
                .isTrue();
        assertThat(designated(TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL)
                        .receivedUnderSubsection84_3(true)
                        .build()
                        .qualified())
                .isTrue();
    }

    /** Where each kind counts by its facts: (a)(i), (a)(ii)(A) to (C), (b)(i), (3.2)(b)(ii), less (3.31)'s and (3.32)'s. */
    @Test
    void eachDividendCountsWhereItsFactsSay() {
        var designatedOnly = TrustShareLoss.Counted.DESIGNATED_TO_CORPORATIONS_PARTNERSHIPS_OR_TRUSTS;
        // A taxable dividend kept or designated to an individual: (a)(ii)(A), (B), whatever else is established.
        assertThat(TrustShareLoss.Dividend.builder()
                        .kind(TrustShareLoss.Kind.TAXABLE)
                        .fivePercentOrLessOfEachClassOwned(true)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .containsExactly(TrustShareLoss.Counted.TAXABLE_DIVIDENDS);
        // Designated to a corporation, partnership or trust: (b)(i), unless (3.32) leaves it out.
        assertThat(designated(TrustShareLoss.Kind.TAXABLE).build().countedIn()).containsExactly(designatedOnly);
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .containsExactly(designatedOnly);
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .fivePercentOrLessOfEachClassOwned(true)
                        .build()
                        .countedIn())
                .containsExactly(designatedOnly);
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .receivedByAnIndividual(true)
                        .build()
                        .countedIn())
                .isEmpty();
        // 5% or less, not less than 5%: out of (b) by (3.32), and not (C)'s.
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .fivePercentOrLessOfEachClassOwned(true)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .isEmpty();
        // A s. 84(3) dividend that isn't qualified is left out by nothing, and isn't (C)'s.
        assertThat(designated(TrustShareLoss.Kind.TAXABLE)
                        .receivedUnderSubsection84_3(true)
                        .fivePercentOrLessOfEachClassOwned(true)
                        .lessThanFivePercentOfEachClassOwned(true)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .containsExactly(designatedOnly);
        // A capital dividend: (a)(i), unless (3.31) leaves it out.
        assertThat(TrustShareLoss.Dividend.builder()
                        .kind(TrustShareLoss.Kind.CAPITAL)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .containsExactly(TrustShareLoss.Counted.CAPITAL_DIVIDENDS);
        assertThat(TrustShareLoss.Dividend.builder()
                        .kind(TrustShareLoss.Kind.CAPITAL)
                        .fivePercentOrLessOfEachClassOwned(true)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .isEmpty();
        // A life insurance capital dividend counts only designated ((3.2)(b)(ii)), unless (3.31) leaves it out.
        assertThat(TrustShareLoss.Dividend.builder()
                        .kind(TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL)
                        .build()
                        .countedIn())
                .isEmpty();
        assertThat(designated(TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL)
                        .build()
                        .countedIn())
                .containsExactly(TrustShareLoss.Counted.LIFE_INSURANCE_CAPITAL_DIVIDENDS_DESIGNATED);
        assertThat(designated(TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL)
                        .fivePercentOrLessOfEachClassOwned(true)
                        .ownedThroughout(true)
                        .build()
                        .countedIn())
                .isEmpty();
    }
}
