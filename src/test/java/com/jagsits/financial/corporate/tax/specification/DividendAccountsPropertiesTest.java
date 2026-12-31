package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries.shares;
import static com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries.signed;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CapitalDividendAccountModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries;
import com.jagsits.financial.common.specification.corporate.GripModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;

/** Group (4)'s properties, on the model; the engine joins them with its adapter. */
class DividendAccountsPropertiesTest implements WithAssertions {
    /**
     * s. 89(1) "general rate income pool" G, "excessive eligible dividend designation" (a): what the year's eligible
     * dividends take from next year's pool is never more than the pool has, so it goes below nil only where it already
     * was, or with Part III.1 on the excess.
     */
    @Property(tries = Tries.NORMAL)
    void theGripNeverGoesBelowNilWithoutPartIII1(@ForAll("gripCases") GripModel.Case c) {
        BigDecimal grip = GripModel.schedule53(c).grip();
        var lines = GripModel.schedule55(c, GripModel.schedule53(c));
        BigDecimal next = grip.subtract(lines.eligibleDividendsOffGrip());

        assertThat(next).isGreaterThanOrEqualTo(grip.min(BigDecimal.ZERO));
        if (c.facts().artificial()) {
            // (c): the whole of it designated, Part III.1 on it apart from Schedule 55.
            assertThat(lines.excessiveDesignationAfterElection()).isEqualTo(lines.eligibleDividendsPaid());
        } else if (lines.excessiveDesignation().signum() == 0) {
            // As line 150 writes them, to the dollar: a few cents past the pool designate nothing.
            assertThat(lines.eligibleDividendsPaid()).isLessThanOrEqualTo(grip.max(BigDecimal.ZERO));
        } else if (c.facts().electedOrdinary().signum() == 0
                && lines.excessiveDesignation().compareTo(new BigDecimal("3")) >= 0) {
            // Line 190 in dollars: 20% of a designation of $3 or more is at least the half dollar written as one.
            assertThat(lines.partIII1Tax()).isPositive();
        }
    }

    /**
     * s. 184(2): a capital dividend over the account as written (at the cent) bears Part III at 3/5 of the excess, at
     * the cent; the account stays at nil, line 430 the written account's dollar.
     */
    @Property(tries = Tries.NORMAL)
    void aCapitalDividendOverTheAccountBearsPartIIIAt60Percent(
            @ForAll("amounts") BigDecimal gain, @ForAll("amounts") BigDecimal dividend) {
        var lines = CapitalDividendAccountModel.of(CapitalDividendAccountModel.Case.builder()
                .opening(CapitalDividendAccountModel.Components.NONE)
                .events(List.of(
                        CapitalDividendAccountModel.Disposition.builder()
                                .date(LocalDate.parse("2026-02-01"))
                                .gain(gain)
                                .taxablePart(gain.divide(BigDecimal.TWO))
                                .build(),
                        CapitalDividendAccountModel.CapitalDividendPaid.builder()
                                .date(LocalDate.parse("2026-05-01"))
                                .amount(dividend)
                                .build()))
                .build());
        BigDecimal exact = gain.divide(BigDecimal.TWO);
        BigDecimal account = Amounts.atTheCent(exact.max(BigDecimal.ZERO));
        BigDecimal excess = dividend.subtract(account).max(BigDecimal.ZERO);

        assertThat(lines.partIIITax()).isEqualByComparingTo(Amounts.atTheCent(new BigDecimal("0.6").multiply(excess)));
        assertThat(lines.balance()).isEqualByComparingTo(Amounts.line(account.subtract(dividend.min(account))));
    }

    /** The account is "the amount, if any": a loss after a dividend takes it to nil, not below. */
    @Property(tries = Tries.NORMAL)
    void theCapitalDividendAccountIsNeverNegative(
            @ForAll("amounts") BigDecimal gain, @ForAll("amounts") BigDecimal loss) {
        var lines = CapitalDividendAccountModel.of(CapitalDividendAccountModel.Case.builder()
                .opening(CapitalDividendAccountModel.Components.NONE.toBuilder()
                        .netGains(gain)
                        .capitalDividendsPaid(gain)
                        .build())
                .events(List.of(CapitalDividendAccountModel.Disposition.builder()
                        .date(LocalDate.parse("2026-03-01"))
                        .gain(loss.negate())
                        .taxablePart(loss.negate().divide(BigDecimal.TWO))
                        .build()))
                .build());

        assertThat(lines.balance()).isEqualByComparingTo("0");
    }

    @Provide
    Arbitrary<BigDecimal> amounts() {
        return CorporateTaxArbitraries.amounts();
    }

    @Provide
    Arbitrary<GripModel.Case> gripCases() {
        return Combinators.combine(
                        Combinators.combine(signed(), amounts(), amounts(), amounts())
                                .as(List::of),
                        Combinators.combine(amounts(), amounts(), amounts(), amounts())
                                .as(List::of),
                        shares(),
                        Arbitraries.of(false, true))
                .as((pool, dividends, electedShare, artificial) -> GripModel.Case.builder()
                        .taxableIncome(pool.get(1))
                        .smallBusinessIncome(pool.get(2).min(pool.get(1)))
                        .aggregateInvestmentIncome(pool.get(3))
                        .eligibleDividendsReceived(dividends.get(0))
                        .eligibleDividendsPaid(dividends.get(3))
                        .facts(GripModel.Facts.builder()
                                .gripPrior(pool.get(0))
                                .eligibleDividendsPaidPrior(dividends.get(1))
                                .excessiveDesignationsPrior(dividends.get(2).min(dividends.get(1)))
                                .electedOrdinary(dividends.get(3).multiply(electedShare))
                                .artificial(artificial)
                                .build())
                        .build());
    }
}
