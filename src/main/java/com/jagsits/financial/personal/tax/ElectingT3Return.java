package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Policy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A trust's return with each election the income leaves out chosen by the policy it names ({@link EstateIncome#policy}),
 * then the pure return ({@link T3Return#tax(Year, com.jagsits.financial.common.Elected, InflationIndex)}) given them all
 * (docs/model/estate-tax.md). A request giving every election is one pure call; the return
 * names each election chosen and the policy that chose it.
 */
@RequiredArgsConstructor
final class ElectingT3Return {

    static final String INCOME_DESIGNATED = "ITA s. 104(13.1)";

    static final String GAINS_DESIGNATED = "ITA s. 104(13.2)";

    static final String INCOME_ALLOCATIONS = "T3 line 29";

    static final String NET_CAPITAL_LOSSES = "T3 line 35";

    static final String NON_CAPITAL_LOSSES = "T3 line 34";

    static final String DONATIONS = "T3 Schedule 11A line 11125";

    static final String CARRYOVER = "T3 Schedule 12 line 98";

    static final String FOREIGN_TAX_DEDUCTION = "ITA s. 20(12)";

    static final String FOREIGN_TAX_CREDIT = "T3 Schedule 11 line 11180";

    /** A payout's part that is income, its slip's boxes before line 28, by allocation ({@code allocations[i]}). */
    static final String INCOME_PAYABLE = "ITA s. 104(6)(b), allocations[%d]";

    /** That part's designations, its slip's boxes 21, 23, 49 and 25, by allocation. */
    static final String DESIGNATIONS = "ITA s. 104(19), (21), (22), allocations[%d]";

    private final T3Return pure;
    private final IndexedByYear<TaxTables.Federal> federalTables;

    /**
     * The elections nested innermost first: the credits and the carryover for each gift claim tried, the gifts for each
     * line 29, line 29 for each pair of loss claims (which it leaves as they were), the losses for each line 28 (which raises those left out), line 28 for each payout's part of
     * income (which sets what it can designate), and that part for each s. 20(12) deduction (which moves the income
     * before the allocations). Each rule reads the return's own prepared forms (its lines at a share, its credits on a
     * claim), so the {@link Run} files each request once.
     */
    GraduatedRateEstateTax tax(Year year, EstateIncome income, InflationIndex inflation) {
        var policy = income.policy();
        T3Return.refuseBoxes26PastThePayouts(federalTables.forYear(year, inflation), year, income);
        var run = new Run(year, inflation);
        var optimized = new OptimizingCalculator<EstateIncome, GraduatedRateEstateTax>(
                        elected -> run.filed(elected.request()).tax(),
                        List.of(
                                OptimizingCalculator.Step.of(
                                        EstateIncome.CREDITS,
                                        rule(policy.getForeignTaxCredit().name(), run::mostCredited)),
                                OptimizingCalculator.Step.of(
                                        EstateIncome.DONATIONS,
                                        rule(policy.getDonationsClaimed().name(), run::leastTax)),
                                OptimizingCalculator.Step.of(
                                        EstateIncome.INCOME_ALLOCATIONS,
                                        rule(policy.getIncomeAllocations().name(), run::inFull)),
                                OptimizingCalculator.Step.of(
                                        EstateIncome.LOSSES,
                                        rule(policy.getNetCapitalLossDeduction().name(), run::againstWhatsKept)),
                                OptimizingCalculator.Step.of(
                                        EstateIncome.AMOUNTS_DESIGNATED,
                                        rule(policy.getAmountsDesignated().name(), run::designated)),
                                OptimizingCalculator.Step.of(
                                        EstateIncome.SLIPS,
                                        rule(policy.getIncomePayable().name(), run::upToTheIncome)),
                                OptimizingCalculator.Step.of(
                                        EstateIncome.FOREIGN_TAX_DEDUCTION,
                                        foreignTaxDeductionRule(policy.getForeignTaxDeduction(), run))))
                .calculate(income);
        var chosen = optimized.request().request();
        var result = optimized.result();
        if (EstateIncome.SLIPS.given(income)) {
            return result.toBuilder().elections(made(income, chosen, result)).build();
        }
        var share = run.share(chosen);
        return result.toBuilder()
                .incomeShareOfPayouts(share.rate())
                .warnings(slipsWarnings(income, year, share.cut(), result.warnings()))
                .elections(made(income, chosen, result))
                .build();
    }

    private static Policy<EstateIncome, GraduatedRateEstateTax> rule(
            String name, Function<EstateIncome, EstateIncome> sets) {
        BiFunction<EstateIncome, Function<EstateIncome, GraduatedRateEstateTax>, EstateIncome> set =
                (request, _) -> sets.apply(request);
        return Policy.Rule.of(name, set);
    }

    private static Policy<EstateIncome, GraduatedRateEstateTax> foreignTaxDeductionRule(
            T3Policy.ForeignTaxDeduction policy, Run run) {
        return switch (policy) {
            case NOT_ELECTED -> rule(policy.name(), ElectingT3Return::notDeducted);
            case CREDIT_FIRST -> Policy.Rule.of(policy.name(), run::creditFirst);
        };
    }

    /** {@link T3Policy.ForeignTaxDeduction#NOT_ELECTED}: nothing deducted under s. 20(12). */
    private static EstateIncome notDeducted(EstateIncome income) {
        return withDeduction(income, Money.ZERO);
    }

    private static EstateIncome withDeduction(EstateIncome income, Money deducted) {
        return income.toBuilder().foreignNonBusinessIncomeTaxDeducted(deducted).build();
    }

    /**
     * Where the slips were chosen, the return's warnings about given slips go: the slips past the income warned only
     * where some were given and the one share cut them, box 21 past s. 104(21)(d) only where some were given.
     */
    private static List<Warning> slipsWarnings(EstateIncome income, Year year, boolean cut, List<Warning> warnings) {
        boolean someGiven = income.allocations().stream().anyMatch(a -> a.slip() != null);
        var kept = new ArrayList<Warning>();
        warnings.stream().filter(w -> !aSlipsWarning(w)).forEach(kept::add);
        if (someGiven && cut) {
            kept.add(T3Return.slipsPastTheIncome(year));
        }
        if (someGiven) {
            warnings.stream()
                    .filter(w -> w.code().equals(T3Return.GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS))
                    .forEach(kept::add);
        }
        return kept;
    }

    /**
     * The chosen request's filing warns of slips past the income where the income is below nil with nothing paid out
     * (carrying charges past it): the chosen slips are nil then, and no given slip is past anything.
     */
    private static boolean aSlipsWarning(Warning warning) {
        return warning.code().equals(T3Return.SLIPS_PAST_THE_INCOME)
                || warning.code().equals(T3Return.GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS);
    }

    /** Each election the income left out, as chosen, with the policy that chose it. */
    private static List<ElectionMade> made(EstateIncome given, EstateIncome chosen, GraduatedRateEstateTax tax) {
        var policy = given.policy();
        var made = new ArrayList<ElectionMade>();
        slipsMade(given, chosen, policy, made);
        var designated = chosen.amountsDesignated();
        String line28 = policy.getAmountsDesignated().name();
        // Line 28's rule sets lines 35 and 34 where it designates (Run.designated), which only MOST_THE_LOSSES_CAN_USE
        // does: they're its.
        boolean lossesByLine28 = given.amountsDesignated() == null
                && designated != null
                && designated.total().isPositive();
        if (given.amountsDesignated() == null && designated != null) {
            made.add(amount(INCOME_DESIGNATED, designated.income(), line28));
            made.add(amount(GAINS_DESIGNATED, designated.taxableCapitalGains(), line28));
        }
        if (given.incomeAllocations() == null && chosen.incomeAllocations() != null) {
            made.add(amount(
                    INCOME_ALLOCATIONS,
                    chosen.incomeAllocations(),
                    policy.getIncomeAllocations().name()));
        }
        if (given.netCapitalLossDeduction() == null && chosen.netCapitalLossDeduction() != null) {
            made.add(amount(
                    NET_CAPITAL_LOSSES,
                    tax.netCapitalLossDeduction(),
                    lossesByLine28
                            ? line28
                            : policy.getNetCapitalLossDeduction().name()));
        }
        if (given.nonCapitalLossDeduction() == null && chosen.nonCapitalLossDeduction() != null) {
            made.add(amount(
                    NON_CAPITAL_LOSSES,
                    tax.nonCapitalLossDeduction(),
                    lossesByLine28
                            ? line28
                            : policy.getNonCapitalLossDeduction().name()));
        }
        if (!given.donationsClaimed().isGiven() && chosen.donationsClaimed().isGiven()) {
            made.add(amount(
                    DONATIONS,
                    tax.donationsClaimed(),
                    policy.getDonationsClaimed().name()));
        }
        if (!given.minimumTaxCarryoverClaimed().isGiven()
                && chosen.minimumTaxCarryoverClaimed().isGiven()) {
            made.add(amount(
                    CARRYOVER,
                    tax.minimumTax().carryoverApplied(),
                    policy.getMinimumTaxCarryoverClaimed().name()));
        }
        if (given.foreignNonBusinessIncomeTaxDeducted() == null
                && chosen.foreignNonBusinessIncomeTaxDeducted() != null) {
            made.add(amount(
                    FOREIGN_TAX_DEDUCTION,
                    tax.foreignNonBusinessIncomeTaxDeducted(),
                    policy.getForeignTaxDeduction().name()));
        }
        if (!given.foreignTaxCreditClaimed().isGiven()
                && chosen.foreignTaxCreditClaimed().isGiven()) {
            made.add(amount(
                    FOREIGN_TAX_CREDIT,
                    tax.federalForeignTaxCredit(),
                    policy.getForeignTaxCredit().name()));
        }
        return made;
    }

    /** Each slip the slip rule chose: its part of income by {@code policy.incomePayable}, its designations'. */
    private static void slipsMade(EstateIncome given, EstateIncome chosen, T3Policy policy, List<ElectionMade> made) {
        for (int i = 0; i < given.allocations().size(); i++) {
            var allocation = given.allocations().get(i);
            if (allocation.slip() != null || allocation.deemedIncomeOfThePerson()) {
                continue;
            }
            // The slip rule gives every payout of the trust's a slip.
            var slip = requireNonNull(chosen.allocations().get(i).slip());
            Money designations = slip.capitalGains()
                    .plus(slip.eligibleDividends())
                    .plus(slip.nonEligibleDividends())
                    .plus(slip.foreignIncome());
            made.add(amount(
                    INCOME_PAYABLE.formatted(i),
                    designations.plus(slip.otherIncome()),
                    policy.getIncomePayable().name()));
            made.add(amount(
                    DESIGNATIONS.formatted(i),
                    designations,
                    policy.getDesignations().name()));
        }
    }

    private static ElectionMade amount(String election, Money amount, String policy) {
        return ElectionMade.builder()
                .election(election)
                .amount(amount)
                .policy(policy)
                .build();
    }

    /**
     * What no election moves, and each request's filing: a rule that sets its election to what the filing it read
     * shows files the same return, so the request it sets is filed by that one too.
     */
    @RequiredArgsConstructor
    private final class Run {

        private final Year year;
        private final InflationIndex inflation;
        private final Map<EstateIncome, T3Return.Filed> filed = new HashMap<>();

        @Builder
        private record Share(Rate rate, boolean cut) {}

        /**
         * The slip rule's share by the slips it set: the chosen request's filing reads those slips as given, at a
         * share of one, so the share that set them is kept with them.
         */
        private final Map<List<EstateAllocation>, Share> shares = new HashMap<>();

        /** The one share of a payout on no slip that set the chosen request's slips. */
        Share share(EstateIncome chosen) {
            return requireNonNull(shares.get(chosen.allocations()), "No slips were chosen");
        }

        private T3Return.Filed filed(EstateIncome income) {
            var known = filed.get(income);
            if (known != null) {
                return known;
            }
            var filing = pure.filed(year, income, inflation);
            filed.put(income, filing);
            return filing;
        }

        /**
         * The request {@code from} files, with {@code set}: line 29, the claim of gifts or the credits it set to what
         * that filing shows, which moves nothing before them.
         */
        private EstateIncome alsoFiled(EstateIncome from, EstateIncome set) {
            filed.put(set, filed(from));
            return set;
        }

        /** The claims before the gifts' (lines 28, 35 and 34): its filing with no gift claimed, which they don't read. */
        private T3Return.Filed claims(EstateIncome income) {
            return filed(
                    income.donationsClaimed().isGiven() || !income.donations().isPositive()
                            ? income
                            : income.toBuilder()
                                    .donationsClaimed(Claim.Given.builder()
                                            .amount(Money.ZERO)
                                            .build())
                                    .build());
        }

        /**
         * {@link T3Policy.IncomePayable#UP_TO_THE_INCOME} and {@link T3Policy.Designations#IN_FULL}: each slip the
         * one share's part of its payout ({@link PayoutWithinIncome#withinIncome}, the slips given taken as theirs), each kind
         * designated in full; the share kept with the slips for the projection's payouts on no slip.
         */
        EstateIncome upToTheIncome(EstateIncome income) {
            var federal = federalTables.forYear(year, inflation);
            var lines = PayoutWithinIncome.withinIncome(federal, year, T3Return.asItsSlips(income));
            Rate share = lines.share();
            var parts = lines.income().allocations();
            var allocations = new ArrayList<EstateAllocation>();
            for (int i = 0; i < income.allocations().size(); i++) {
                var allocation = income.allocations().get(i);
                var part = parts.get(i);
                allocations.add(
                        allocation.deemedIncomeOfThePerson()
                                ? allocation
                                : allocation.toBuilder()
                                        .slip(EstateAllocation.Slip.builder()
                                                .capitalGains(part.capitalGains())
                                                .nonEligibleDividends(part.nonEligibleDividends())
                                                .eligibleDividends(part.eligibleDividends())
                                                .foreignIncome(part.foreignIncome())
                                                .otherIncome(part.otherIncome())
                                                .build())
                                        .build());
            }
            shares.put(
                    List.copyOf(allocations),
                    Share.builder().rate(share).cut(lines.cut()).build());
            return income.toBuilder().allocations(allocations).build();
        }

        /**
         * Line 28 by {@code policy.amountsDesignated}: {@link T3Policy.AmountsDesignated#NOT_ELECTED} nil; {@link
         * T3Policy.AmountsDesignated#MOST_THE_LOSSES_CAN_USE} what the return files with it left out (T3Return's
         * mostTheLossesCanUse).
         */
        EstateIncome designated(EstateIncome income) {
            if (income.policy().getAmountsDesignated() == T3Policy.AmountsDesignated.NOT_ELECTED) {
                return income.toBuilder()
                        .amountsDesignated(T3Return.NOT_DESIGNATED)
                        .build();
            }
            var filing = claims(income);
            var set = income.toBuilder().amountsDesignated(filing.designated());
            if (filing.designated().total().isPositive()) {
                // Given line 35 and line 34 are never altered: only omitted loss deductions are set from the filing.
                if (income.netCapitalLossDeduction() == null) {
                    set.netCapitalLossDeduction(filing.tax().netCapitalLossDeduction());
                }
                if (income.nonCapitalLossDeduction() == null) {
                    set.nonCapitalLossDeduction(filing.tax().nonCapitalLossDeduction());
                }
            }
            return set.build();
        }

        /**
         * {@link T3Policy.NetCapitalLossDeduction#UP_TO_THE_GAINS_KEPT} and {@link
         * T3Policy.NonCapitalLossDeduction#MOST_THE_YEAR_CAN_USE}: each left out as the return files it, raised by what
         * line 28 designates.
         */
        EstateIncome againstWhatsKept(EstateIncome income) {
            var tax = claims(income).tax();
            var set = income.toBuilder();
            if (income.netCapitalLossDeduction() == null
                    && !income.netCapitalLosses().isNone()) {
                set.netCapitalLossDeduction(tax.netCapitalLossDeduction());
            }
            if (income.nonCapitalLossDeduction() == null && income.hasNonCapitalLosses()) {
                set.nonCapitalLossDeduction(tax.nonCapitalLossDeduction());
            }
            return set.build();
        }

        /**
         * {@link T3Policy.IncomeAllocations#IN_FULL}: line 27 less line 28 as the return files it left out, a line 28
         * that s. 104(13.3) voids nil; the request it sets files the same return.
         */
        EstateIncome inFull(EstateIncome income) {
            return alsoFiled(
                    income,
                    income.toBuilder()
                            .incomeAllocations(filed(income).tax().incomeAllocations())
                            .build());
        }

        /** {@link T3Policy.DonationsClaimed#LEAST_TAX}: the return's search on its credits (T3Return.leastTaxClaim). */
        EstateIncome leastTax(EstateIncome income) {
            return alsoFiled(
                    income,
                    income.toBuilder()
                            .donationsClaimed(Claim.Given.builder()
                                    .amount(filed(income).tax().donationsClaimed())
                                    .build())
                            .build());
        }

        /**
         * {@link T3Policy.ForeignTaxCredit#IN_FULL} and {@link T3Policy.MinimumTaxCarryoverClaimed#MOST_THE_YEAR_CAN_USE}:
         * each left out the most its limit allows on the gift claim.
         */
        EstateIncome mostCredited(EstateIncome income) {
            var tax = filed(income).tax();
            var set = income.toBuilder();
            if (!income.foreignTaxCreditClaimed().isGiven()
                    && income.foreignTaxPaid().isPositive()) {
                set.foreignTaxCreditClaimed(Claim.Given.builder()
                        .amount(tax.federalForeignTaxCredit())
                        .build());
            }
            if (!income.minimumTaxCarryoverClaimed().isGiven() && income.hasMinimumTaxCarryover()) {
                set.minimumTaxCarryoverClaimed(Claim.Given.builder()
                        .amount(tax.minimumTax().carryoverApplied())
                        .build());
            }
            return alsoFiled(income, set.build());
        }

        private static final int FOREIGN_TAX_ROUNDS = 20;

        /**
         * {@link T3Policy.ForeignTaxDeduction#CREDIT_FIRST}: deducts under s. 20(12) what of the trust's creditable
         * foreign tax the federal and provincial foreign tax credits leave uncovered, measured on a separate uncached
         * evaluation giving the federal credit the full creditable room ({@link T3Return#filedWithFullForeignRoom})
         * and the province's credit as the return filed takes it, and kept only where total tax is no higher than
         * with no s. 20(12) deduction (guarding AMT's 2/3 special foreign tax credit). Fixed-point rounds advance from
         * nil so a plateau of fixed points lands on the round-from-nil solution; any refusal, cap overshoot, or decline
         * resolves over its bracket, and slow tails gallop to the least covered deduction.
         */
        EstateIncome creditFirst(EstateIncome income, Function<EstateIncome, GraduatedRateEstateTax> evaluate) {
            var atNilIncome = notDeducted(income);
            var room0 = roomAt(income, Money.ZERO);
            Money next0 = uncovered(room0).min(maxDeduction(income, room0));
            if (!next0.isPositive()) {
                return atNilIncome;
            }
            var probed = new HashMap<Money, Optional<T3Return.Filed>>();
            Function<Money, T3Return.@Nullable Filed> probe =
                    m -> probed.computeIfAbsent(m, x -> Optional.ofNullable(tryRoomAt(income, x)))
                            .orElse(null);
            var solved = FixedPoint.exactly(SearchState.step(Money.ZERO, next0), FOREIGN_TAX_ROUNDS, state -> {
                Money next = state.next();
                var r = probe.apply(next);
                if (r == null || next.isGreaterThan(maxDeduction(income, r))) {
                    return FixedPoint.Round.of(SearchState.bracket(state.d(), next), Money.ZERO);
                }
                Money after = uncovered(r).min(maxDeduction(income, r));
                if (after.equals(next)) {
                    return FixedPoint.Round.of(SearchState.converged(next), Money.ZERO);
                }
                if (after.isLessThan(next)) {
                    return FixedPoint.Round.of(SearchState.bracket(state.d(), next), Money.ZERO);
                }
                return FixedPoint.Round.of(SearchState.step(next, after), after.minus(next));
            });
            var end = solved.value();
            Money claimed;
            if (end.converged()) {
                claimed = end.d();
            } else {
                Money low = end.d().plus(Money.CENT);
                Money transition = end.high() != null
                        ? Threshold.leastGivenHigh(
                                        low, end.high(), m -> settledAt(income, m, probe), Threshold.EVERY_HALVING)
                                .value()
                        : Threshold.least(
                                        low,
                                        maxDeduction(income, income.foreignTaxPaid())
                                                .plus(Money.CENT),
                                        m -> settledAt(income, m, probe),
                                        low,
                                        Threshold.EVERY_HALVING)
                                .value();
                claimed = validOrPrevious(income, transition, probe);
            }
            if (!claimed.isPositive()) {
                return atNilIncome;
            }
            var candidate = withDeduction(income, claimed);
            var atDeductedTax = evaluate.apply(candidate);
            var atNilTax = evaluate.apply(atNilIncome);
            return atDeductedTax.totalTax().compareTo(atNilTax.totalTax()) <= 0 ? candidate : atNilIncome;
        }

        private static boolean settledAt(
                EstateIncome income, Money m, Function<Money, T3Return.@Nullable Filed> probe) {
            var r = probe.apply(m);
            return r == null
                    || m.isGreaterThan(maxDeduction(income, r))
                    || !uncovered(r).isGreaterThan(m);
        }

        private static Money validOrPrevious(
                EstateIncome income, Money transition, Function<Money, T3Return.@Nullable Filed> probe) {
            var r = probe.apply(transition);
            return r != null && !transition.isGreaterThan(maxDeduction(income, r))
                    ? transition
                    : transition.minus(Money.CENT);
        }

        @Builder
        private record SearchState(
                Money d, Money next, @Nullable Money high, boolean converged) {

            static SearchState step(Money d, Money next) {
                return SearchState.builder().d(d).next(next).converged(false).build();
            }

            static SearchState bracket(Money low, Money high) {
                return SearchState.builder()
                        .d(low)
                        .next(high)
                        .high(high)
                        .converged(false)
                        .build();
            }

            static SearchState converged(Money d) {
                return SearchState.builder()
                        .d(d)
                        .next(d)
                        .high(d)
                        .converged(true)
                        .build();
            }
        }

        private T3Return.@Nullable Filed tryRoomAt(EstateIncome income, Money deducted) {
            try {
                return roomAt(income, deducted);
            } catch (InvalidRequestException invalid) {
                return null;
            }
        }

        private T3Return.Filed roomAt(EstateIncome income, Money deducted) {
            return pure.filedWithFullForeignRoom(year, withDeduction(income, deducted), inflation);
        }

        private static Money maxDeduction(EstateIncome income, T3Return.Filed room) {
            return maxDeduction(income, room.creditableForeignTax());
        }

        private static Money maxDeduction(EstateIncome income, Money creditable) {
            return switch (income.foreignTaxCreditClaimed()) {
                case Claim.Given(var given) -> creditable.minus(given).atLeastZero();
                case Claim.LeftOut _ -> creditable;
            };
        }

        /**
         * What the credits leave of the foreign tax: the federal credit on its full room (or the special foreign tax
         * credit where the minimum tax applies, read as filed), and what the province's credit, its s. 126(1)
         * deductible amount read on the foreign tax the deduction leaves, takes off the province's tax. The rest of the
         * round (the tax, so the gift claim, and the minimum tax test with what follows from it) reads the credit as
         * filed, so each round is the filed return at its deduction but for line 11180.
         */
        private static Money uncovered(T3Return.Filed room) {
            Money federalCredit = room.minimumTaxApplies()
                    ? room.tax().minimumTax().specialForeignTaxCredit()
                    : room.tax().federalForeignTaxCredit();
            Money credited = federalCredit.plus(room.provincialForeignTaxCreditTaken());
            return room.creditableForeignTax().minus(credited).atLeastZero();
        }
    }
}
