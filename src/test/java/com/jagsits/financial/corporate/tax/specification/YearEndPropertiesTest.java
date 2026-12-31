package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxRequests;
import com.jagsits.financial.common.specification.corporate.PaymentsModel;
import com.jagsits.financial.common.specification.corporate.Vintages;
import com.jagsits.financial.common.specification.corporate.WindUpModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;

/** What the model's year-end must keep whatever the figures (the year-end comparison's groups, the model alone). */
class YearEndPropertiesTest implements WithAssertions {

    private static final BigDecimal LIMIT = new BigDecimal("500000");

    @Provide
    Arbitrary<CorporateTaxGroup> groups() {
        return CorporateTaxRequests.groups();
    }

    // The runner calls it, by @ForAll("windingUp").
    @SuppressWarnings("unused")
    @Provide
    Arbitrary<CorporateTaxGroup> windingUp() {
        return groups().filter(g -> g.members().stream().anyMatch(m -> m.windUp() != null));
    }

    /**
     * s. 125(3): the members' limits before any reduction (Schedule 23 column 6) add up to $500,000 × the agreement's
     * total, those outside the case's included (none where left out); nil each past 100%.
     */
    @Property(tries = Tries.NORMAL)
    void theMembersSharesAddUpToTheGroupsLimit(@ForAll("groups") CorporateTaxGroup g) {
        Assume.that(g.associated());
        BigDecimal share = g.outside() == null ? null : g.outside().share();
        BigDecimal total = share == null ? BigDecimal.ZERO : share;
        for (var m : g.members()) {
            total = total.add(CorporateTaxGroup.share(m));
        }
        BigDecimal outside =
                total.compareTo(BigDecimal.ONE) > 0 || share == null ? BigDecimal.ZERO : LIMIT.multiply(share);
        BigDecimal members =
                g.file().stream().map(t2 -> t2.schedule23().allocated()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal group = total.compareTo(BigDecimal.ONE) > 0 ? BigDecimal.ZERO : LIMIT.multiply(total);
        assertThat(members.add(outside)).isEqualByComparingTo(group);
    }

    /**
     * A twelve-month year's instalments of each kind, paid by its estimate or its first base, add up to that amount, less
     * the year's refund (s. 157(1)(a)(i), (ii), (1.1)(a)(i), (ii), (3)); paid by its second and first bases, to the
     * first two months' (first period's) share of the second and the first base's remainder past it, nil at least, each
     * instalment less its part of the refund ((iii), (3.1)(b)); nil where s. 157(2.1) and Ontario's s. 116(5) give
     * leave; to within half a cent an instalment for each Act (each paid at the cent); the balance the rest of what
     * they paid. Twelve months
     * counted from the start as the instalments count them: a year from March 1 to the next February 28 before a leap
     * day is a day short of twelve and holds eleven.
     */
    @Property(tries = Tries.NORMAL)
    void theInstalmentsAddUpToTheBase(@ForAll("groups") CorporateTaxGroup g) {
        var returns = g.file();
        var payments = g.payments(returns);
        for (int i = 0; i < returns.size(); i++) {
            var p = payments.get(i);
            var year = g.members().get(i);
            // A subsidiary distributed in the year changes the base within it (Reg. 5301(6)(a), (7)).
            Assume.that(p.instalment() != null
                    && (g.distribution() == null || g.distribution().parent() != i)
                    && PaymentsModel.monthsEnd(year.taxYearStart(), 12).equals(year.taxYearEnd()));
            var facts = year.payments();
            var second = PaymentsModel.secondInstalmentBases(year);
            var t2 = returns.get(i);
            int periods = p.frequency() == PaymentsModel.Frequency.QUARTERLY ? 4 : 12;
            BigDecimal paid = p.paid();
            BigDecimal federal = p.federalLeave()
                    ? BigDecimal.ZERO
                    : paidBy(
                            facts.option(),
                            facts.estimatedTax(),
                            p.federalBase(),
                            second[0],
                            periods,
                            t2.refundableDividendTax().dividendRefund());
            BigDecimal provincial = p.provincialLeave()
                    ? BigDecimal.ZERO
                    : paidBy(
                            facts.provincialOption(),
                            facts.provincialEstimatedTax(),
                            p.provincialBase(),
                            second[1],
                            periods,
                            BigDecimal.ZERO);
            if (p.frequency() == PaymentsModel.Frequency.NONE) {
                assertThat(paid).isZero();
            } else {
                // Each Act's instalment paid at the cent: half a cent from its exact amount at most.
                assertThat(paid)
                        .isCloseTo(
                                federal.add(provincial),
                                within(new BigDecimal("0.01").multiply(BigDecimal.valueOf(periods))));
            }
            // T2 page 9: line 770 less 784 and 840; the Part III tax is on no line of it (s. 184(2)).
            assertThat(p.balance())
                    .isEqualByComparingTo(CorporateTaxModel.netTax(t2)
                            .subtract(t2.schedule89().partIIITax())
                            .subtract(p.instalmentsPaid()));
        }
    }

    /** What a year's instalments by {@code option} pay in all, each less its part of the refund. */
    private static BigDecimal paidBy(
            PaymentsModel.Option option,
            @Nullable BigDecimal estimate,
            BigDecimal firstBase,
            BigDecimal secondBase,
            int periods,
            BigDecimal refund) {
        BigDecimal n = BigDecimal.valueOf(periods);
        return switch (option) {
            // Each of the n instalments is its n-th (to Amounts.MC's digits) less the refund's n-th.
            case ESTIMATED_TAX ->
                Amounts.excess(Amounts.ratio(java.util.Objects.requireNonNull(estimate), n), Amounts.ratio(refund, n))
                        .multiply(n);
            case FIRST_INSTALMENT_BASE ->
                Amounts.excess(Amounts.ratio(firstBase, n), Amounts.ratio(refund, n))
                        .multiply(n);
            case SECOND_AND_FIRST_INSTALMENT_BASES -> {
                int first = periods == 4 ? 1 : 2;
                BigDecimal rest = BigDecimal.valueOf(periods - first);
                BigDecimal part = Amounts.ratio(refund, n);
                BigDecimal firstPeriods = Amounts.ratio(secondBase.multiply(BigDecimal.valueOf(first)), n);
                BigDecimal later = Amounts.ratio(Amounts.excess(firstBase, firstPeriods), rest);
                yield Amounts.excess(Amounts.ratio(secondBase, n), part)
                        .multiply(BigDecimal.valueOf(first))
                        .add(Amounts.excess(later, part).multiply(rest));
            }
        };
    }

    /** Every instalment and balance is paid within the year or after its end, never before its start, never on a Sunday. */
    @Property(tries = Tries.NORMAL)
    void thePaymentsFallOnDaysThatArentHolidays(@ForAll("groups") CorporateTaxGroup g) {
        var payments = g.payments(g.file());
        for (int i = 0; i < payments.size(); i++) {
            var c = g.members().get(i);
            var p = payments.get(i);
            for (LocalDate d : p.instalmentDates()) {
                assertThat(PaymentsModel.holiday(d)).isFalse();
                assertThat(d).isAfterOrEqualTo(c.taxYearStart());
            }
            assertThat(PaymentsModel.holiday(p.balanceDue())).isFalse();
            assertThat(p.balanceDue()).isAfter(c.taxYearEnd().plusMonths(2).minusDays(1));
        }
    }

    /**
     * s. 84(2): what it pays out is its paid-up capital returned and the dividends (none of either distributed on its
     * winding-up into its parent, s. 88(1)(d.1)), the eligible part within the taxable dividend (s. 89(14)); and it pays
     * out everything its tax leaves, to the cent (the draw's elections and its cash fitted to them). Its sale, before
     * the day's dividends, never adds Part III tax at a gain.
     */
    @Property(tries = Tries.NORMAL)
    void aWindUpPaysOutEverything(@ForAll("windingUp") CorporateTaxGroup g) {
        var adjusted = g.fileWithPrecedingYears().adjustedLossYear();
        for (int i = 0; i < adjusted.members().size(); i++) {
            // A member distributing its property to its parent pays nothing out (s. 88(1)(d.1)): its year has none.
            var f = adjusted.member(i).windUp();
            if (f == null) {
                continue;
            }
            var t2 = CorporateTaxModel.file(adjusted.member(i));
            var w = t2.windUp();
            BigDecimal parts = Amounts.sum(
                    w.paidUpCapitalReturned(), w.capitalDividend(), w.eligibleDividend(), w.nonEligibleDividend());
            // Distributed on its winding-up into its parent, none of it is either (s. 88(1)(d.1)).
            assertThat(parts).isEqualByComparingTo(f.intoParent() ? BigDecimal.ZERO : w.paidOut());
            assertThat(w.paidUpCapitalReturned())
                    .isLessThanOrEqualTo(f.paidUpCapital()
                            .add(Amounts.sum(f.shareClasses().stream()
                                    .map(WindUpModel.ShareClass::paidUpCapital)
                                    .toList())));
            // The wind-up's sale comes before the day's dividends, so its gains can only make an election less
            // excessive (s. 89(1) "capital dividend account" (a), s. 184(2)); a sale at a loss takes its non-allowable
            // half off (a) first, so more (seed 8911661832276866877: a $39,764.64 loss). The wind-up's own capital
            // dividend, paid last, may be elected past the account (T2054 line 2A), so the others' excess is compared.
            if (w.capitalGain().signum() >= 0) {
                var excess = t2.schedule89().excess();
                var others = w.capitalDividend().signum() > 0 ? excess.subList(0, excess.size() - 1) : excess;
                assertThat(Amounts.sum(others))
                        .isLessThanOrEqualTo(Amounts.sum(CorporateTaxModel.file(adjusted.member(i).toBuilder()
                                        .windUp(null)
                                        .build())
                                .schedule89()
                                .excess()));
            }
            assertThat(w.eligibleDividend())
                    .isLessThanOrEqualTo(w.eligibleDividend().add(w.nonEligibleDividend()));
            if (!f.intoParent()) {
                assertThat(Amounts.cents(CorporateTaxModel.undistributed(adjusted.member(i))))
                        .isEqualTo("0.00");
            }
        }
    }

    /** Next year opens with this year's closing pools: the GRIP, each RDTOH before the refund, the losses' halves. */
    @Property(tries = Tries.NORMAL)
    void nextYearOpensWithTheClosingPools(@ForAll("groups") CorporateTaxGroup g) {
        for (var t2 : g.file()) {
            var o = t2.opening();
            assertThat(o.grip()).isEqualByComparingTo(t2.schedule53().grip());
            assertThat(o.erdtoh())
                    .isEqualByComparingTo(t2.refundableDividendTax().erdtoh());
            assertThat(o.nerdtoh())
                    .isEqualByComparingTo(t2.refundableDividendTax().nerdtoh());
            assertThat(o.refundFromErdtoh().add(o.refundFromNerdtoh()))
                    .isEqualByComparingTo(t2.refundableDividendTax().dividendRefund());
            // The account carried as written, at the cent, Schedule 89's line 430 its dollar.
            assertThat(Amounts.line(Amounts.nil(o.cda())))
                    .isEqualByComparingTo(t2.schedule89().balance());
            // Line 280 is in full, in dollars: each loss year's balance at the cent over its own rate (s. 111(1.1)(a)
            // C), each within the rounding of the lines it passes through.
            var closing = t2.schedule4().netCapitalLossesClosing();
            BigDecimal inFull = Amounts.sum(closing.stream()
                    .map(b -> b.amount().divide(b.rate(), Amounts.MC))
                    .toList());
            assertThat(inFull.subtract(t2.schedule4().capitalClosing()).abs())
                    .isLessThanOrEqualTo(BigDecimal.valueOf(closing.size() + 1));
            assertThat(Vintages.total(o.nonCapitalLossesByYear())).isEqualByComparingTo(o.nonCapitalLosses());
        }
    }
}
