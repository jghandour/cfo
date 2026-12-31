package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.DividendsDesignated;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.personal.tax.T3Slip;
import com.jagsits.financial.personal.tax.T5Slip;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.trust.TrustSlip;
import com.jagsits.financial.planning.trust.TrustSlipPart;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The year's planned flows (GIS, caps and the levelling of dividends need the whole year's from January,
 * {@link YearContext#plannedIncome()}) or its booked ones (the return, {@link BookedFlows#income()}).
 *
 * @param byPerson           each person's income by character, a trust's dividends as its return designates them
 *     (designations): what's paid of them undesignated is box 26's (TRUST_INCOME)
 * @param splitNotDesignated each person's split income a trust paid out of dividends but didn't designate: its
 *     dividends' part (negative) moved to other income
 * @param trustPaid          each trust's slip to a taxpayer, what it paid of its dividends: the return designates them
 *     (designations)
 */
@Builder(toBuilder = true)
record YearIncome(
        Map<PersonId, TaxableAmounts> byPerson,
        Map<PersonId, TaxableAmounts> deductions,
        Map<PersonId, Map<PayerId, T5Slip>> t5Slips,
        Map<PersonId, Map<PayerId, T3Slip>> t3Slips,
        Map<PersonId, SplitDividends> splitNotDesignated,
        Map<TrustSlip, SlipPaid> trustPaid) {

    YearIncome {
        byPerson = unmodifiableMap(new LinkedHashMap<>(byPerson));
        deductions = unmodifiableMap(new LinkedHashMap<>(deductions));
        t5Slips = copy(t5Slips);
        t3Slips = copy(t3Slips);
        splitNotDesignated = unmodifiableMap(new LinkedHashMap<>(splitNotDesignated));
        trustPaid = unmodifiableMap(new LinkedHashMap<>(trustPaid));
    }

    private static <S> Map<PersonId, Map<PayerId, S>> copy(Map<PersonId, Map<PayerId, S>> slips) {
        var copy = new LinkedHashMap<PersonId, Map<PayerId, S>>();
        slips.forEach((personId, byPayer) -> copy.put(personId, unmodifiableMap(new LinkedHashMap<>(byPayer))));
        return unmodifiableMap(copy);
    }

    static YearIncome of(List<? extends HouseholdFlow> flows) {
        var tally = new Tally();
        flows.forEach(tally::add);
        return tally.total();
    }

    /** What a slip's flows paid of each type of dividend, and of it what's split income. */
    private static final class Paid {
        private Money eligible = Money.ZERO;
        private Money nonEligible = Money.ZERO;
        private Money splitEligible = Money.ZERO;
        private Money splitNonEligible = Money.ZERO;

        SlipPaid paid() {
            return SlipPaid.of(eligible, nonEligible, splitEligible, splitNonEligible);
        }
    }

    /**
     * What a trust paid a taxpayer on a slip of each type of dividend, and of it what's their split income: the totals
     * its return designates (DividendsDesignated), the T3's own.
     */
    @Builder
    record SlipPaid(Money eligible, Money nonEligible, Money splitEligible, Money splitNonEligible) {

        static final SlipPaid NONE = of(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);

        static SlipPaid of(Money eligible, Money nonEligible, Money splitEligible, Money splitNonEligible) {
            return SlipPaid.builder()
                    .eligible(eligible)
                    .nonEligible(nonEligible)
                    .splitEligible(splitEligible)
                    .splitNonEligible(splitNonEligible)
                    .build();
        }

        static SlipPaid of(TrustSlipPart part, Dividends paid) {
            return of(
                    paid.eligible(),
                    paid.nonEligible(),
                    part.split() ? paid.eligible() : Money.ZERO,
                    part.split() ? paid.nonEligible() : Money.ZERO);
        }

        SlipPaid plus(SlipPaid other) {
            return of(
                    eligible.plus(other.eligible),
                    nonEligible.plus(other.nonEligible),
                    splitEligible.plus(other.splitEligible),
                    splitNonEligible.plus(other.splitNonEligible));
        }

        /** The slip's designation, the T3's (DividendsDesignated). */
        DividendsDesignated designated(TrustSlipPart slip) {
            return DividendsDesignated.of(eligible, nonEligible, slip.deemedIncomeOfThePerson());
        }

        /**
         * Of the split income, the part paid undesignated (box 26), each type's in proportion to its split part (a
         * convention: docs/model/trusts.md): its dividends' part (negative) moved to other income.
         */
        SplitDividends splitNotDesignated(DividendsDesignated designated) {
            Money splitEligible = splitPart(eligible.minus(designated.eligible()), this.splitEligible, eligible);
            Money splitNonEligible =
                    splitPart(nonEligible.minus(designated.nonEligible()), this.splitNonEligible, nonEligible);
            return SplitDividends.of(
                    splitEligible.negate(), splitNonEligible.negate(), splitEligible.plus(splitNonEligible));
        }

        /**
         * Of these dividends paid on the slip, the taxable dividends the beneficiary is deemed to receive (s.
         * 104(19)): each type in proportion to the slip's designated part of it, as the split part of what isn't
         * designated is.
         */
        Dividends designatedOf(TrustSlipPart slip, Dividends paidOnIt) {
            var designated = designated(slip);
            return paidOnIt.toBuilder()
                    .eligible(designatedPart(paidOnIt.eligible(), designated.eligible(), eligible))
                    .nonEligible(designatedPart(paidOnIt.nonEligible(), designated.nonEligible(), nonEligible))
                    .build();
        }

        private static Money designatedPart(Money amount, Money designated, Money paid) {
            return designated.equals(paid) || !paid.isPositive()
                    ? amount
                    : amount.proRata(designated, paid).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        private static Money splitPart(Money left, Money split, Money paid) {
            return paid.isPositive() && split.isPositive()
                    ? left.proRata(split, paid).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : Money.ZERO;
        }
    }

    /** In place (folding immutable amounts copied two maps a flow). */
    static final class Tally {
        private final Map<PersonId, Totals<TaxCharacter>> byPerson = new LinkedHashMap<>();
        private final Map<PersonId, Totals<TaxCharacter>> deductions = new LinkedHashMap<>();
        private final Map<PersonId, Map<PayerId, T5Slip>> t5Slips = new LinkedHashMap<>();
        private final Map<TrustSlip, Paid> trustDividends = new LinkedHashMap<>();
        private @Nullable YearIncome total;

        void add(HouseholdFlow flow) {
            var person = flow.findIncomeOf();
            if (person.isEmpty()) {
                return;
            }
            totals(byPerson, person.get()).add(flow.character(), flow.gross());
            addSlip(person.get(), flow);
            var deducted = flow.deductions().byCharacter();
            var deductedFrom = flow.findDeductedFrom();
            if (!deducted.isEmpty() && deductedFrom.isPresent()) {
                var totals = totals(deductions, deductedFrom.get());
                deducted.forEach(totals::add);
            }
            total = null;
        }

        /** A corporation's or an account's dividend comes on its T5, a trust's on its T3 (s. 104(19), s. 75(2)). */
        private void addSlip(PersonId personId, HouseholdFlow flow) {
            Money amount = flow.gross();
            switch (flow.character()) {
                case ELIGIBLE_DIVIDEND -> t5(personId, flow, T5Slip.builder().eligibleDividends(amount));
                case NON_ELIGIBLE_DIVIDEND ->
                    t5(personId, flow, T5Slip.builder().nonEligibleDividends(amount));
                case TRUST_ELIGIBLE_DIVIDEND -> {
                    var paid = trustSlip(personId, flow);
                    paid.eligible = paid.eligible.plus(amount);
                    if (part(flow).split()) {
                        paid.splitEligible = paid.splitEligible.plus(amount);
                    }
                }
                case TRUST_NON_ELIGIBLE_DIVIDEND -> {
                    var paid = trustSlip(personId, flow);
                    paid.nonEligible = paid.nonEligible.plus(amount);
                    if (part(flow).split()) {
                        paid.splitNonEligible = paid.splitNonEligible.plus(amount);
                    }
                }
                default -> {}
            }
        }

        private void t5(PersonId personId, HouseholdFlow flow, T5Slip.T5SlipBuilder slip) {
            var payerId = payer(flow);
            t5Slips.computeIfAbsent(personId, _ -> new LinkedHashMap<>())
                    .merge(payerId, slip.payerId(payerId).build(), T5Slip::plus);
        }

        private Paid trustSlip(PersonId personId, HouseholdFlow flow) {
            var slip = TrustSlip.builder()
                    .personId(personId)
                    .trustId(payer(flow))
                    .part(part(flow).slip())
                    .build();
            return trustDividends.computeIfAbsent(slip, _ -> new Paid());
        }

        private static TrustSlipPart part(HouseholdFlow flow) {
            return flow.findTrustSlipPart()
                    .orElseThrow(() -> new IllegalStateException("A trust's dividend on no slip: " + flow));
        }

        private static PayerId payer(HouseholdFlow flow) {
            return flow.findPayer().orElseThrow(() -> new IllegalStateException("A dividend with no payer: " + flow));
        }

        private static Totals<TaxCharacter> totals(Map<PersonId, Totals<TaxCharacter>> byPerson, PersonId personId) {
            return byPerson.computeIfAbsent(personId, _ -> Totals.byEnum(TaxCharacter.class));
        }

        YearIncome total() {
            var total = this.total;
            if (total == null) {
                total = designated(YearIncome.builder()
                        .byPerson(amounts(byPerson))
                        .deductions(amounts(deductions))
                        .t5Slips(t5Slips)
                        .t3Slips(Map.of())
                        .splitNotDesignated(Map.of())
                        .trustPaid(Map.of())
                        .build());
                this.total = total;
            }
            return total;
        }

        /**
         * Each slip's dividends as the trust's return designates them, the T3's own function (SlipPaid.designated): its
         * T3 slip's boxes 49 and 23; what's paid of them undesignated is box 26 (s. 104(13)(a)), as split income where
         * its dividends were, in proportion to their split part.
         */
        private YearIncome designated(YearIncome income) {
            var byPerson = new LinkedHashMap<>(income.byPerson());
            var t3Slips = new LinkedHashMap<PersonId, Map<PayerId, T3Slip>>();
            var split = new LinkedHashMap<PersonId, SplitDividends>();
            var trustPaid = new LinkedHashMap<TrustSlip, SlipPaid>();
            trustDividends.forEach((slip, paidOn) -> {
                var paid = paidOn.paid();
                trustPaid.put(slip, paid);
                var designated = paid.designated(slip.part());
                t3Slips.computeIfAbsent(slip.personId().requirePerson(), _ -> new LinkedHashMap<>())
                        .merge(slip.trustId(), t3Slip(slip.trustId(), designated), T3Slip::plus);
                if (designated.notDesignated().equals(Money.ZERO)) {
                    return;
                }
                byPerson.put(
                        slip.personId().requirePerson(),
                        byPerson.getOrDefault(slip.personId(), TaxableAmounts.NONE)
                                .plus(
                                        TaxCharacter.TRUST_ELIGIBLE_DIVIDEND,
                                        designated.eligible().minus(paid.eligible()))
                                .plus(
                                        TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND,
                                        designated.nonEligible().minus(paid.nonEligible()))
                                .plus(TaxCharacter.TRUST_INCOME, designated.notDesignated()));
                var splitNotDesignated = paid.splitNotDesignated(designated);
                if (!splitNotDesignated.other().equals(Money.ZERO)) {
                    split.merge(slip.personId().requirePerson(), splitNotDesignated, SplitDividends::plus);
                }
            });
            return income.toBuilder()
                    .byPerson(byPerson)
                    .t3Slips(t3Slips)
                    .splitNotDesignated(split)
                    .trustPaid(trustPaid)
                    .build();
        }

        private static T3Slip t3Slip(PayerId trustId, DividendsDesignated designated) {
            return T3Slip.builder()
                    .payerId(trustId)
                    .eligibleDividends(designated.eligible())
                    .nonEligibleDividends(designated.nonEligible())
                    .build();
        }

        private static Map<PersonId, TaxableAmounts> amounts(Map<PersonId, Totals<TaxCharacter>> byPerson) {
            var amounts = new LinkedHashMap<PersonId, TaxableAmounts>();
            byPerson.forEach((personId, totals) -> amounts.put(personId, TaxableAmounts.of(totals)));
            return amounts;
        }
    }

    Money get(PersonId personId, TaxCharacter character) {
        return byPerson.getOrDefault(personId, TaxableAmounts.NONE).get(character);
    }

    Money deducted(PersonId personId, TaxCharacter character) {
        return deductions.getOrDefault(personId, TaxableAmounts.NONE).get(character);
    }

    /** The T5 slips their dividends came on, by payer. */
    Map<PayerId, T5Slip> t5Slips(PersonId personId) {
        return t5Slips.getOrDefault(personId, Map.of());
    }

    /** The T3 slips their trusts' dividends came on, by trust, as the trusts' returns designate them. */
    Map<PayerId, T3Slip> t3Slips(PersonId personId) {
        return t3Slips.getOrDefault(personId, Map.of());
    }

    /** Their split income a trust paid out of dividends undesignated, moved from the dividends to other income. */
    SplitDividends splitNotDesignated(PersonId personId) {
        return splitNotDesignated.getOrDefault(personId, SplitDividends.NONE);
    }

    /** Each trust's slip to a taxpayer, its dividends as designated (DividendsDesignated). */
    Map<TrustSlip, DividendsDesignated> designations() {
        var designations = new LinkedHashMap<TrustSlip, DividendsDesignated>();
        trustPaid.forEach((slip, paid) -> designations.put(slip, paid.designated(slip.part())));
        return designations;
    }

    /**
     * What a trust's payouts past these add to the person's return, each slip designated on all it then pays, as its T3
     * designates it (the year's, so a trial's return is the one filed with it): the designated dividends, box 26 on
     * line 13000, the T3 slip's change, and the split income in them, as a booked row's is (s. 104(19), s. 120.4(1)
     * "split income" (a)(i) and (c)(ii)(A)): the split rows' dividends (TrustPayoutBook.countIncome adds a booked one's
     * to the year's split income) moved as the slip's undesignated part is.
     */
    ReturnAmounts withTrustPayouts(PersonId personId, PayerId trustId, Map<TrustSlipPart, Dividends> payouts) {
        var added = new LinkedHashMap<TrustSlipPart, SlipPaid>();
        payouts.forEach((part, paid) -> added.merge(part.slip(), SlipPaid.of(part, paid), SlipPaid::plus));
        var amounts = ReturnAmounts.NONE;
        for (var slipAdded : added.entrySet()) {
            var slip = TrustSlip.builder()
                    .personId(personId)
                    .trustId(trustId)
                    .part(slipAdded.getKey())
                    .build();
            var before = trustPaid.getOrDefault(slip, SlipPaid.NONE);
            var after = before.plus(slipAdded.getValue());
            var designatedBefore = before.designated(slip.part());
            var designatedAfter = after.designated(slip.part());
            Money eligible = designatedAfter.eligible().minus(designatedBefore.eligible());
            Money nonEligible = designatedAfter.nonEligible().minus(designatedBefore.nonEligible());
            var splitBefore = before.splitNotDesignated(designatedBefore);
            var splitAfter = after.splitNotDesignated(designatedAfter);
            var splitAdded = slipAdded.getValue();
            amounts = amounts.plus(ReturnAmounts.NONE
                    .withLines(T1Income.builder()
                            .eligibleDividends(eligible)
                            .nonEligibleDividends(nonEligible)
                            .otherIncome(designatedAfter.notDesignated().minus(designatedBefore.notDesignated()))
                            .build())
                    .onT3From(trustId)
                    .withSplitIncome(SplitDividends.of(
                            splitAdded
                                    .splitEligible()
                                    .plus(splitAfter.eligible())
                                    .minus(splitBefore.eligible()),
                            splitAdded
                                    .splitNonEligible()
                                    .plus(splitAfter.nonEligible())
                                    .minus(splitBefore.nonEligible()),
                            splitAfter.other().minus(splitBefore.other()))));
        }
        return amounts;
    }

    Money employment(PersonId personId) {
        return get(personId, TaxCharacter.EMPLOYMENT);
    }

    Money benefits(PersonId personId) {
        return get(personId, TaxCharacter.TAXABLE_BENEFIT);
    }

    /** Line 13000. */
    Money otherIncome(PersonId personId) {
        return get(personId, TaxCharacter.TRUST_OTHER_INCOME).plus(get(personId, TaxCharacter.TRUST_INCOME));
    }

    Money oas(PersonId personId) {
        return get(personId, TaxCharacter.OAS);
    }

    Money usSocialSecurity(PersonId personId) {
        return get(personId, TaxCharacter.US_SOCIAL_SECURITY);
    }

    Money other(PersonId personId) {
        return dividends(personId)
                .plus(cpp(personId))
                .plus(usSocialSecurity(personId))
                .plus(oas(personId));
    }

    /** Actual, not grossed up. */
    Money dividends(PersonId personId) {
        return eligibleDividends(personId).plus(nonEligibleDividends(personId));
    }

    /** Line 12000's actual amount: a corporation's, and a trust's designated (T3 box 49). */
    Money eligibleDividends(PersonId personId) {
        return get(personId, TaxCharacter.ELIGIBLE_DIVIDEND).plus(get(personId, TaxCharacter.TRUST_ELIGIBLE_DIVIDEND));
    }

    /** Line 12010's: a corporation's, and a trust's designated (T3 box 23). */
    Money nonEligibleDividends(PersonId personId) {
        return get(personId, TaxCharacter.NON_ELIGIBLE_DIVIDEND)
                .plus(get(personId, TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND));
    }

    Money cpp(PersonId personId) {
        return get(personId, TaxCharacter.CPP)
                .plus(get(personId, TaxCharacter.CPP_SURVIVOR))
                .plus(get(personId, TaxCharacter.CPP_POST_RETIREMENT))
                .plus(get(personId, TaxCharacter.CPP_DISABILITY));
    }
}
