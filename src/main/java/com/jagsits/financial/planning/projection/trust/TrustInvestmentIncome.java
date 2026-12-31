package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.planning.trust.Trust;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.Builder;

/**
 * What a round's trusts funded from an account earned from its holdings and paid each person out of their investments,
 * by trust and year: s. 74.3(1)(a) weighs the account's owner's property as one, so the next round's payouts of the
 * corporations' dividends are weighed with them (TrustAttributions). And the part of each of its payouts that was of
 * its income, where they passed it (TrustPayouts).
 *
 * @param incomeParts by trust and year, where its payouts passed its income: its T3 slips' parts of their payouts that
 *     are of its income (TrustIncomeParts); none elsewhere
 */
@Builder
public record TrustInvestmentIncome(
        Map<TrustId, Map<Year, ByTransferor>> years, Map<TrustId, Map<Year, TrustIncomeParts>> incomeParts) {

    static final TrustInvestmentIncome NONE = TrustInvestmentIncome.builder()
            .years(Map.of())
            .incomeParts(Map.of())
            .build();

    public TrustInvestmentIncome {
        years = Map.copyOf(years);
        incomeParts = Map.copyOf(incomeParts);
    }

    /**
     * One side of a trust's year, for s. 74.3(1)(a): its investments', or its payouts of the corporations' dividends.
     *
     * @param fromProperty the trust's income on that side from the owner's property before s. 104(6), that s. 75(2)
     *     doesn't make the owner's ((a)(ii)): on the dividends' side, the interest on what was lent alone
     * @param eligibleDividendsReceived on the dividends' side, the eligible dividends the trust received on shares the
     *     owner's property bought, each with s. 75(2)'s parts of it and what the trust designated (s. 104(19)), for the
     *     calculator to work the property's part of each; none on the investments' side
     * @param nonEligibleDividendsReceived the same of its other dividends
     * @param included what s. 12(1)(m) included of each person's own payouts on that side outside split income ((a)(i),
     *     s. 74.5(13)): s. 75(2)'s taken out, before s. 74.3
     * @param trustsIncomeFromTheHolding on the investments' side, the trust's income for the year from them, the whole
     *     its payouts out of them divide: their distributions' lines s. 12(1)(m) carries to a payout (interest,
     *     dividends at their actual amount, foreign income), less what s. 75(2) makes each transferor's; nil on the
     *     dividends' side
     */
    @Builder
    record Of(
            @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
            PropertyIncome fromProperty,

            @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
            List<SpousalAttributionRequest.DividendReceived> eligibleDividendsReceived,

            @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
            List<SpousalAttributionRequest.DividendReceived> nonEligibleDividendsReceived,

            @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(i)", name = "Amount included under 12(1)(m)")
            Map<PersonId, Money> included,

            @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)", name = "Income from the property")
            Money trustsIncomeFromTheHolding) {

        static final Of NONE = Of.builder()
                .fromProperty(PropertyIncome.NONE)
                .eligibleDividendsReceived(List.of())
                .nonEligibleDividendsReceived(List.of())
                .included(Map.of())
                .build();

        static OfBuilder builder() {
            return new OfBuilder().trustsIncomeFromTheHolding(Money.ZERO);
        }

        Of {
            requireNonNull(fromProperty);
            requireNonNull(trustsIncomeFromTheHolding);
            eligibleDividendsReceived = List.copyOf(eligibleDividendsReceived);
            nonEligibleDividendsReceived = List.copyOf(nonEligibleDividendsReceived);
            included = Map.copyOf(included);
        }

        boolean isNone() {
            return fromProperty.apart(PropertyIncome.NONE).isZero()
                    && eligibleDividendsReceived.isEmpty()
                    && nonEligibleDividendsReceived.isEmpty()
                    && included.values().stream().allMatch(Money::isZero)
                    && trustsIncomeFromTheHolding.isZero();
        }

        Money of(PersonId person) {
            return included.getOrDefault(person, Money.ZERO);
        }

        /** How far apart the two are, in all. */
        private Money apart(Of other) {
            var people = new HashSet<>(included.keySet());
            people.addAll(other.included.keySet());
            return Money.sum(people.stream()
                            .map(p -> of(p).minus(other.of(p)).abs())
                            .toList())
                    .plus(fromProperty.apart(other.fromProperty))
                    .plus(trustsIncomeFromTheHolding
                            .minus(other.trustsIncomeFromTheHolding)
                            .abs())
                    .plus(apart(eligibleDividendsReceived, other.eligibleDividendsReceived))
                    .plus(apart(nonEligibleDividendsReceived, other.nonEligibleDividendsReceived));
        }

        /**
         * Two lists of dividends received, apart: by their amounts, s. 75(2)'s parts of them and what the trust
         * designated, each dividend against its place in the other, one past the other's end against none. Two that
         * differ only in their holdings (the contributions, no amount of their own here) count a cent apart, so a
         * round they change is never taken as settled.
         */
        private static Money apart(
                List<SpousalAttributionRequest.DividendReceived> ours,
                List<SpousalAttributionRequest.DividendReceived> theirs) {
            Money apart = Money.ZERO;
            int both = Math.min(ours.size(), theirs.size());
            for (int i = 0; i < both; i++) {
                var a = ours.get(i);
                var b = theirs.get(i);
                Money by = a.getActualAmount()
                        .minus(b.getActualAmount())
                        .abs()
                        .plus(a.getAttributedBySubsection75Point2()
                                .minus(b.getAttributedBySubsection75Point2())
                                .abs())
                        .plus(a.getDesignated().minus(b.getDesignated()).abs());
                apart = apart.plus(by.isZero() && !a.equals(b) ? Money.CENT : by);
            }
            for (var only : (ours.size() > both ? ours : theirs).subList(both, Math.max(ours.size(), theirs.size()))) {
                apart = apart.plus(only.getActualAmount());
            }
            return apart;
        }
    }

    /**
     * A side of a trust's year by transferor: s. 74.3(1)(a) weighs each one's property as one, apart from another's
     * (each co-owner's share of an account their own transfer).
     */
    @Builder
    record ByTransferor(Map<PersonId, Of> transferors) {

        static final ByTransferor NONE =
                ByTransferor.builder().transferors(Map.of()).build();

        ByTransferor {
            transferors = Map.copyOf(transferors);
        }

        boolean isNone() {
            return transferors.values().stream().allMatch(Of::isNone);
        }

        Of of(PersonId transferor) {
            return transferors.getOrDefault(transferor, Of.NONE);
        }

        private boolean same(ByTransferor other) {
            return apart(other).isZero();
        }

        private Money apart(ByTransferor other) {
            var all = new HashSet<>(transferors.keySet());
            all.addAll(other.transferors.keySet());
            return Money.sum(all.stream().map(t -> of(t).apart(other.of(t))).toList());
        }
    }

    static TrustInvestmentIncome of(List<TrustYear> trusts) {
        var years = new HashMap<TrustId, Map<Year, ByTransferor>>();
        var parts = new HashMap<TrustId, Map<Year, TrustIncomeParts>>();
        trusts.forEach(t -> {
            var theirs = TrustIncomeParts.of(t.request(), t.tax());
            if (theirs.passed()) {
                parts.computeIfAbsent(t.trustId(), _ -> new HashMap<>()).put(t.year(), theirs);
            }
            if (!t.investmentIncome().isNone()) {
                years.computeIfAbsent(t.trustId(), _ -> new HashMap<>()).put(t.year(), t.investmentIncome());
            }
        });
        return TrustInvestmentIncome.builder().years(years).incomeParts(parts).build();
    }

    /** The trust's slips' parts of their payouts that were of its income in the year, as the round found them. */
    TrustIncomeParts incomeParts(TrustId trust, Year year) {
        return incomeParts.getOrDefault(trust, Map.of()).getOrDefault(year, TrustIncomeParts.WHOLE);
    }

    /** The years whose parts differ between the two rounds. */
    private TreeSet<Year> partsApart(TrustInvestmentIncome other) {
        var apart = new TreeSet<Year>();
        var trusts = new HashSet<>(incomeParts.keySet());
        trusts.addAll(other.incomeParts.keySet());
        for (var trust : trusts) {
            var years = new HashSet<>(incomeParts.getOrDefault(trust, Map.of()).keySet());
            years.addAll(other.incomeParts.getOrDefault(trust, Map.of()).keySet());
            for (var year : years) {
                if (!incomeParts(trust, year).same(other.incomeParts(trust, year))) {
                    apart.add(year);
                }
            }
        }
        return apart;
    }

    ByTransferor of(TrustId trust, Year year) {
        return years.getOrDefault(trust, Map.of()).getOrDefault(year, ByTransferor.NONE);
    }

    /**
     * Where the last trust round's figures still differ from those it ran with, though its payouts out of the
     * investments don't: the dividends' payouts were weighed with the round's before last. A warning in the first year
     * they differ, by how much in all.
     */
    List<Warning> unsettled(TrustInvestmentIncome ranWith, List<Trust> trusts) {
        Money difference = Money.ZERO;
        Year first = null;
        var all = new HashSet<>(years.keySet());
        all.addAll(ranWith.years.keySet());
        for (var trust : all) {
            var ours = years.getOrDefault(trust, Map.of());
            var theirs = ranWith.years.getOrDefault(trust, Map.of());
            var each = new TreeSet<>(ours.keySet());
            each.addAll(theirs.keySet());
            for (var year : each) {
                Money apart =
                        ours.getOrDefault(year, ByTransferor.NONE).apart(theirs.getOrDefault(year, ByTransferor.NONE));
                if (!apart.isZero()) {
                    difference = difference.plus(apart);
                    first = first == null || year.isBefore(first) ? year : first;
                }
            }
        }
        // And the part of their payouts of their income, which the dividends' payouts ran with.
        var shares = partsApart(ranWith);
        if (!shares.isEmpty() && (first == null || shares.first().isBefore(first))) {
            first = shares.first();
        }
        if (first == null) {
            return List.of();
        }
        return List.of(Warning.builder()
                .year(first)
                .code("TRUST_PAYOUTS_UNSETTLED")
                .about(trusts.stream().<Id>map(Trust::getId).toList())
                .amount(difference)
                .message("What the trusts' investments earned, from an account's holdings (which s. 74.3 weighs with "
                        + "their payouts of the corporations' dividends), or the part of their payouts that is of "
                        + "their income, didn't settle within the plan's runs: the household's returns take the "
                        + "dividends' payouts as the run's before last found them, apart from the last's by this "
                        + "amount in all.")
                .build());
    }

    /** The same figures, to the cent: a round run with these weighs what the trusts earned. */
    boolean same(TrustInvestmentIncome other) {
        if (!partsApart(other).isEmpty()) {
            return false;
        }
        var trusts = new HashSet<>(years.keySet());
        trusts.addAll(other.years.keySet());
        for (var trust : trusts) {
            var ours = years.getOrDefault(trust, Map.of());
            var theirs = other.years.getOrDefault(trust, Map.of());
            var all = new HashSet<>(ours.keySet());
            all.addAll(theirs.keySet());
            for (var year : all) {
                if (!ours.getOrDefault(year, ByTransferor.NONE).same(theirs.getOrDefault(year, ByTransferor.NONE))) {
                    return false;
                }
            }
        }
        return true;
    }
}
