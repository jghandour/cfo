package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.LeastUpTo;
import com.jagsits.financial.common.solver.NeverBelow;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.LossCarriedBackSearcher;
import com.jagsits.financial.estate.FinalReturnsFiler.FinalReturnFiling;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * One run's loss carried back (s. 164(6)(c)): the request's, else the whole of the estate's net capital loss, but where
 * {@code MOST_TO_ESTATE} finds a smaller part proved to leave the estate more by more than the returns' rounding, each
 * found once for the asking.
 */
@RequiredArgsConstructor
final class LossCarriedBackChosen {

    private final RunContext context;
    private final FinalReturnsFiler filer;
    private final EstateReturns estateReturns;
    private final @Nullable LossCarriedBackSearcher searcher;

    /** The filing context shared by floor proofs over a deceased's loss carry-back range. */
    @Builder(toBuilder = true)
    record ProofScope(Way way, PersonId person, Province estateProvince, Money gainAtDeath, WorkingMoney filingNoise) {

        ProofScope {
            requireNonNull(way);
            requireNonNull(person);
            requireNonNull(estateProvince);
            requireNonNull(gainAtDeath);
            requireNonNull(filingNoise);
        }
    }

    /**
     * What the estate's T3 in the year of the loss reads besides the part carried back: its province, the wind-ups'
     * dividends, its gains on the shares with the whole excess carried back (Schedule 1, a net loss negative, the loss
     * s. 40(3.6) denies of what isn't carried back counted), and that loss with nothing carried back: a redeemed
     * class's loss where the estate is affiliated with the corporation immediately after, which s. 40(3.6)(a) deems nil
     * but for the part elected under s. 164(6) (s. 40(3.61)), each part carried back taken from it first.
     */
    @Builder
    record EstatesYear(
            Province province, List<WindUpPaidOut> dividends, Money gainsWithAllCarriedBack, Money lossDenied) {

        EstatesYear {
            requireNonNull(province);
            dividends = List.copyOf(dividends);
            requireNonNull(gainsWithAllCarriedBack);
            requireNonNull(lossDenied);
        }

        /**
         * The estate's gains on the shares with {@code carriedBack} of {@code excess} carried back: those with the
         * whole, less each dollar not carried back that stays the estate's loss (s. 164(6)(c)), but for the part of
         * it s. 40(3.6) denies (the denied loss with {@code carriedBack} elected, less that with the whole).
         */
        Money gains(Money excess, Money carriedBack) {
            return gainsWithAllCarriedBack
                    .minus(excess.minus(carriedBack))
                    .plus(lossDenied.minus(lossDenied.min(carriedBack)))
                    .minus(lossDenied.minus(lossDenied.min(excess)));
        }
    }

    /**
     * What of the estate's net capital loss {@code excess} is carried back to the final return {@code way} (s.
     * 164(6)(c)): the request's, within it; else all of it, but under {@code MOST_TO_ESTATE} where a smaller part is
     * proved to leave the estate's outcome (the final returns' tax and the T3's) lower by more than twice their noise:
     * then the least the search over every cent finds (docs/model/shares-at-death.md, Conventions, Loss carried back).
     * A search that stops short with a cent still at stake is kept (Asking) for its warning.
     */
    Money capitalLossesTransferred(
            Way way,
            PersonId person,
            Money excess,
            Money gainAtDeath,
            EstatesYear estate,
            PersonalTaxResponse withoutShares) {
        if (!way.carriesTheLossBack()) {
            return Money.ZERO;
        }
        Money given = context.givenLossCarriedBack(person);
        if (given != null) {
            return given.min(excess);
        }
        if (!excess.isPositive()
                || context.request().getPolicy().getLossCarriedBack() == SharesAtDeathPolicy.LossCarriedBack.IN_FULL
                || !context.choosing()
                || searcher == null) {
            return excess;
        }
        // Not by the filing's entry: the part is chosen with the final returns' elections as personal tax chooses them
        // at each part (FINAL_RETURNS is the innermost rule), and FINAL_RETURNS then writes the entry for the part
        // chosen. Asked again with that entry (the check that every election is given), the answer is the one chosen:
        // chosen anew with the entry's claims fixed at the reported gain, a part could beat the whole on returns no
        // part would be filed with, and the loss carried back would be left out after its rule.
        var key = List.<Object>of(person, way, gainAtDeath, excess, estate);
        Money cached = context.asking().lossCarriedBackLimits.get(key);
        if (cached != null) {
            return cached;
        }
        var filingNoise = filer.filingNoise(withoutShares);
        var outcomeShape = outcomeShape(person, estate.province(), filingNoise);
        var scope = ProofScope.builder()
                .way(way)
                .person(person)
                .estateProvince(estate.province())
                .gainAtDeath(gainAtDeath)
                .filingNoise(filingNoise)
                .build();
        Money chosen = excess;
        if (!wholeExcessStands(scope, excess, estate, withoutShares, outcomeShape.noise())) {
            var outcomeTax = outcomeTax(way, person, excess, gainAtDeath, estate);
            var found = searcher.search(excess, outcomeShape, outcomeTax);
            if (outcomeTax
                    .apply(found.value())
                    .isLessThan(
                            outcomeTax.apply(excess).minus(outcomeShape.noise().times(2)))) {
                chosen = found.value();
            }
            // Any cent still at stake is a search stopped short (Solver.LOSS_CARRIED_BACK warns where it's reported).
            if (found.convergence().missed().isPositive()) {
                context.asking()
                        .lossCarriedBackSearches
                        .put(searchedKey(person, way, gainAtDeath, chosen), found.convergence());
            }
        }
        context.asking().lossCarriedBackLimits.put(key, chosen);
        return chosen;
    }

    /**
     * What a search that stopped short is kept by, so the outcome it chose finds it: the deceased, the way, the gain at
     * death and the part carried back.
     */
    static List<Object> searchedKey(PersonId person, Way way, Money gainAtDeath, Money carriedBack) {
        return List.of(person, way, gainAtDeath, carriedBack);
    }

    /**
     * The estate's outcome with {@code c} of {@code excess} carried back: the household's tax on the final returns and
     * the estate's T3's in the loss's year, its gains those with the whole less what isn't carried back (a dollar not
     * carried back stays the estate's loss, s. 164(6)(c), but where s. 40(3.6) denies it: {@link EstatesYear#gains}),
     * its gifts those the final returns leave it.
     */
    private Function<Money, WorkingMoney> outcomeTax(
            Way way, PersonId person, Money excess, Money gainAtDeath, EstatesYear estate) {
        var filing = FinalReturnFiling.of(person, way);
        var outcomes = new HashMap<Money, WorkingMoney>();
        return carriedBack -> outcomes.computeIfAbsent(carriedBack, c -> {
            var gains = Map.of(person, SharesOnFinalReturn.of(gainAtDeath, c));
            var filed = filer.finalReturnsTried(gains, filing);
            var estateReturn = estateReturns.estateReturnRequest(
                    person, estate.province(), estate.dividends(), estate.gains(excess, c), filed);
            var t3 = estateReturns.estateReturnTried(estateReturn).tax();
            if (estateReturns.hasGifts(person) && !filer.gives(filing)) {
                Money estateLeft = filed.carriedForward().estateGifts().getOrDefault(person, Money.ZERO);
                Money lost = t3.donationsCarriedForward();
                if (estateLeft.isPositive() && lost.isPositive()) {
                    Money keptForT3 = estateLeft.minus(lost).atLeastZero();
                    filed = filer.finalReturnsTried(gains, filing, Map.of(person, keptForT3));
                }
            }
            return DefaultSharesAtDeathCalculator.householdTax(filed)
                    .plus(t3.totalTax())
                    .toWorking();
        });
    }

    /**
     * Whether no part of {@code excess} carried back can leave the estate's outcome lower than the whole by more than
     * twice its {@code noise}, proved without searching it. For a part {@code c}, the outcome is the final returns' tax
     * F(c) and the T3's; where the T3's gains are nil whatever is carried back (with the whole, a net loss: a dollar
     * not carried back stays the estate's loss, s. 164(6)(c), or where s. 40(3.6) denies it leaves the gains as they
     * are, so never more with less carried back: {@link EstatesYear#gains}), the T3 reads {@code c} only through the gifts the final
     * returns leave it (s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)), never more with less carried back
     * ({@link #giftsLeftNeverMoreWithLessCarriedBack}), and its least tax never rises with more gifts to claim (s.
     * 118.1(3), "such amount as the individual claims"; its T3 has no foreign tax a claim could cost). So for every
     * part, the T3's tax T(c) is at least its tax with the whole carried back T(e), and the whole stands where F is
     * proved never below its value with the whole less the margin over the excess: then F(c) + T(c) ≥ F(e) + T(e) −
     * margin. That margin is the outcome's (twice {@code noise}, the T3's lines among it), as the search takes a part
     * by; F's level may take it whole only because T(c) ≥ T(e) holds exactly, with no noise of the T3's to spare: the
     * gifts T(e) may claim include every claim T(c) may make, at the same net income, and each claim is the least tax
     * to the cent (its search's, which warns GIFT_CLAIM_NOT_SETTLED where it doesn't settle). A premise that held only
     * within the T3's noise would leave F's own noise alone for its level. Where the estate has no gifts, its T3 reads
     * no part at all (T(c) = T(e)), so F alone is proved whatever the returns' claims do, but where they reassess a
     * preceding year (F then never below nil no longer).
     *
     * <ul>
     *   <li>Where the returns have none of the features that can make their tax rise as the gain falls ({@link
     *       DefaultSharesAtDeathCalculator#hasNonMonotoneFeature}: no gifts among them), F is least with the whole,
     *       and the T3's tax doesn't move.
     *   <li>Else by F's values and the slope and noise of {@link #leastTaxShape} between them ({@link NeverBelow}),
     *       at once where that level is below nil (T1 line 43500; no preceding year reassessed); its values and what's
     *       proved of them kept for the person, way, gain at death and the elections the request gives the filing
     *       (none, or its entry: each a function of its own), so the next excess the line 100 search asks takes them.
     * </ul>
     */
    private boolean wholeExcessStands(
            ProofScope scope, Money excess, EstatesYear estate, PersonalTaxResponse withoutShares, WorkingMoney noise) {
        if (estate.gainsWithAllCarriedBack().isPositive()) {
            return false;
        }
        if (!DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                context.request().getFinalReturns())) {
            return true;
        }
        var way = scope.way();
        var person = scope.person();
        var gainAtDeath = scope.gainAtDeath();
        var filingNoise = scope.filingNoise();
        if (carryBackHasNoEffect(way, person, gainAtDeath)) {
            return true;
        }
        var monotoneTax = soleDeceasedMonotoneTax(way, person, gainAtDeath, excess, withoutShares);
        if (monotoneTax != null) {
            var key = proofsKey(way, person, gainAtDeath);
            rung(key, excess, monotoneTax);
            if (raisesGifts(way, person)) {
                rung(baseProofsKey(way, person, gainAtDeath), excess, monotoneTax);
            }
            return true;
        }
        // Without gifts on its T3, the T3 reads no part carried back at all (its gains nil whatever is carried back),
        // so its tax with any part is its tax with the whole, exactly, and only the final returns' tax is to prove.
        // With gifts on its T3 and no explicit finalReturnElections entry, the final return raises past the federal
        // tax with what the T3 leaves lost: either (A) the raised floor F_min(c) (keeping nil for the T3) is proved
        // never below F_raised(e) - margin, or (B) when what the T3 leaves lost is small (or no estate gifts remain at
        // the whole), the unraised F_base(c) is proved never below F_raised(e) + maxRaiseBenefit - margin.
        boolean premise = giftsLeftNeverMoreWithLessCarriedBack(withoutShares);
        if (!premise && (estateReturns.hasGifts(person) || reassesses(withoutShares))) {
            return false;
        }
        var key = proofsKey(way, person, gainAtDeath);
        if (!raisesGifts(way, person)) {
            WorkingMoney level = finalReturnsTax(way, person, SharesOnFinalReturn.of(gainAtDeath, excess))
                    .minus(noise.times(2));
            WorkingMoney least = leastOver(
                    key,
                    scope,
                    excess,
                    level,
                    premise ? householdTaxFloor(way, person, gainAtDeath, excess, true) : null,
                    null);
            if (least == null) {
                return false;
            }
            context.asking()
                    .wholeExcessesProved
                    .computeIfAbsent(key, _ -> new ArrayList<>())
                    .add(excess);
            rung(key, excess, least);
            return true;
        }
        var atExcess = atExcess(way, person, excess, gainAtDeath, estate);
        WorkingMoney level = atExcess.raisedTax().minus(noise.times(2));
        if (!finalReturnsFloorTax(way, person, SharesOnFinalReturn.of(gainAtDeath, excess))
                .isLessThan(level)) {
            WorkingMoney floor = householdTaxFloor(way, person, gainAtDeath, excess, false);
            WorkingMoney least = leastOver(key, scope, excess, level, floor, Money.ZERO);
            if (least != null) {
                context.asking()
                        .wholeExcessesProved
                        .computeIfAbsent(key, _ -> new ArrayList<>())
                        .add(excess);
                rung(key, excess, least);
                return true;
            }
        }
        Rate maxGiftRate = filer.maxProvincialGiftRate(person);
        Money t3Step = estateReturns.giftRoundingStep(estate.province());
        WorkingMoney maxRaiseBenefit = raiseBound(atExcess.lost(), atExcess.noEstateLeft(), maxGiftRate, t3Step);
        WorkingMoney baseLevel = atExcess.raisedTax().plus(maxRaiseBenefit).minus(noise.times(2));
        if (!atExcess.baseTax().isLessThan(baseLevel)) {
            var baseKey = baseProofsKey(way, person, gainAtDeath);
            WorkingMoney baseLeast = leastOver(
                    baseKey, scope, excess, baseLevel, householdTaxFloor(way, person, gainAtDeath, excess, true), null);
            if (baseLeast != null) {
                context.asking()
                        .wholeExcessesProved
                        .computeIfAbsent(baseKey, _ -> new ArrayList<>())
                        .add(excess);
                rung(baseKey, excess, baseLeast);
                return true;
            }
        }
        // Proof C: when 0 < keptForT3 < estateLeft and lost is large (so both F_min and F_base + maxRaiseBenefit have
        // wide gaps), every c <= excess has D(c) <= D(excess) under premise: either D(c) >= t3Claimed(excess) so
        // keptForT3(c) >= keptForT3 - t3Step, or D(c) < t3Claimed(excess) so lost(c) <= t3Step and
        // F_act(c) >= F_base(c) - t3Step * maxGiftRate >= F_kept(c) - t3Step * maxGiftRate.
        if (atExcess.lost().isPositive() && atExcess.keptForT3().isPositive()) {
            WorkingMoney keptLevel = atExcess.raisedTax()
                    .plus(t3Step.toWorking().times(maxGiftRate))
                    .minus(noise.times(2));
            if (!atExcess.raisedTax().isLessThan(keptLevel)) {
                WorkingMoney twoNoise =
                        filer.finalReturnNoise(person).plus(filingNoise).times(2);
                var elections = filer.elections(FinalReturnFiling.of(person, way));
                var prefix = List.<Object>of(person, way, gainAtDeath, elections);
                Money proofKept = proofKeptForT3(prefix, scope, excess, atExcess.keptForT3(), keptLevel.plus(twoNoise));
                var keptKey = List.<Object>of(person, way, gainAtDeath, elections, proofKept);
                WorkingMoney keptFloor = householdTaxFloor(way, person, gainAtDeath, excess, false);
                WorkingMoney keptLeast = leastOver(keptKey, scope, excess, keptLevel, keptFloor, proofKept);
                if (keptLeast != null) {
                    context.asking()
                            .wholeExcessesProved
                            .computeIfAbsent(keptKey, _ -> new ArrayList<>())
                            .add(excess);
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Coarsest reserve {@code k <= keptForT3} whose raised final-return tax at {@code excess} is still at least {@code
     * keptLevel}: reserving less for the T3 lets the final return claim more lost estate gifts, so {@code F_raised(c, k)
     * <= F_raised(c, keptForT3)} for every {@code c}. Reuses any already-started reserve {@code <= keptForT3} first so
     * adjacent line 100s share one {@link NeverBelow} proof cache, and otherwise halves coarsely to find a low reserve
     * covering larger {@code keptForT3} values too.
     */
    private Money proofKeptForT3(
            List<Object> prefix, ProofScope scope, Money excess, Money keptForT3, WorkingMoney keptLevel) {
        var way = scope.way();
        var person = scope.person();
        var atExcessShares = SharesOnFinalReturn.of(scope.gainAtDeath(), excess);
        var existing = context.asking().proofKeptsCarriedBack.get(prefix);
        if (existing != null) {
            for (var prev : existing.headSet(keptForT3, true).descendingSet()) {
                if (!finalReturnsRaisedTax(way, person, atExcessShares, prev).isLessThan(keptLevel)) {
                    return prev;
                }
            }
        }
        Money chosen = keptForT3;
        long dollars = keptForT3.cents() / 100L;
        for (long step : PROOF_KEPT_STEPS_DOLLARS) {
            long bucket = (dollars / step) * step;
            if (bucket > 0 && bucket * 100L < chosen.cents()) {
                Money candidate = Money.of(bucket);
                if (!finalReturnsRaisedTax(way, person, atExcessShares, candidate)
                        .isLessThan(keptLevel)) {
                    chosen = candidate;
                    break;
                }
            }
        }
        // Halve coarsely down from chosen so one low Proof C cache covers all higher keptForT3 probes in the search.
        for (int i = 0; i < 4; i++) {
            long halfDollars = (chosen.cents() / 200L / 1_000L) * 1_000L;
            if (halfDollars <= 0 || halfDollars * 100L >= chosen.cents()) {
                break;
            }
            Money candidate = Money.of(halfDollars);
            if (!finalReturnsRaisedTax(way, person, atExcessShares, candidate).isLessThan(keptLevel)) {
                chosen = candidate;
            } else {
                break;
            }
        }
        context.asking()
                .proofKeptsCarriedBack
                .computeIfAbsent(prefix, _ -> new TreeSet<>())
                .add(chosen);
        return chosen;
    }

    private static final long[] PROOF_KEPT_STEPS_DOLLARS = {10_000L, 5_000L, 1_000L, 100L, 10L};

    /**
     * The least the final returns' tax is proved never below at or above {@code level} with any part from nil to {@code
     * upTo} carried back ({@link NeverBelow#leastOver}), the proofs {@code key} names; null where it isn't. Where this
     * proof first sees their shape not hold, it voids what they showed before: each excess they let stand whole was
     * answered on a premise that doesn't hold, so where one is the part reported it warns, as a search seeing its slope
     * fail does, with the whole range's bound (the outcome's slope over it, and four times its noise).
     */
    private @Nullable WorkingMoney leastOver(
            List<Object> key,
            ProofScope scope,
            Money upTo,
            WorkingMoney level,
            @Nullable WorkingMoney othersTax,
            @Nullable Money keptForT3) {
        var way = scope.way();
        var person = scope.person();
        var gainAtDeath = scope.gainAtDeath();
        var filingNoise = scope.filingNoise();
        var proofs = proofs(key, person, filingNoise);
        boolean held = !proofs.failed();
        WorkingMoney least = proofs.leastOver(
                c -> keptForT3 != null
                        ? finalReturnsRaisedTax(way, person, SharesOnFinalReturn.of(gainAtDeath, c), keptForT3)
                        : finalReturnsTax(way, person, SharesOnFinalReturn.of(gainAtDeath, c)),
                Money.ZERO,
                upTo,
                level,
                LEAST_TAX_LIMIT,
                othersTax);
        if (held && proofs.failed()) {
            var shape = outcomeShape(person, scope.estateProvince(), filingNoise);
            var proved = context.asking().wholeExcessesProved.computeIfAbsent(key, _ -> new ArrayList<>());
            for (Money earlier : proved) {
                context.asking()
                        .lossCarriedBackSearches
                        .put(
                                searchedKey(person, way, gainAtDeath, earlier),
                                Convergence.builder()
                                        .measure(Convergence.Measure.UNEXPLORED)
                                        .steps(LEAST_TAX_LIMIT)
                                        .limit(LEAST_TAX_LIMIT)
                                        .missed(earlier.times(shape.steepest())
                                                .plus(shape.noise().times(4))
                                                .toMoney(Precision.CENTS, RoundingMode.CEILING))
                                        .build());
            }
            proved.clear();
        }
        return least;
    }

    /**
     * What the household's tax on the final returns {@code way} files is never below with any part from nil to {@code
     * upTo} carried back, on the premise {@link #giftsLeftNeverMoreWithLessCarriedBack} takes: for the deceased, the
     * non-decreasing floor of their tax (Part I.2 OAS recovery and any province's floor on taxable income that
     * non-refundable credits cannot reduce, e.g. a provincial flat levy); for everyone else, their full tax when {@code
     * includeOthersFullTax} and neither the household pool nor that person has unclaimed gifts they could claim more of
     * as the deceased's rising income shrinks spouse/transfer credits (or their {@code giftsClaimed} is fixed), else
     * their non-decreasing floor alone. So a return flat at its provincial floor or a survivor's tax doesn't leave the
     * proof walking every few cents.
     */
    private WorkingMoney householdTaxFloor(
            Way way, PersonId person, Money gainAtDeath, Money upTo, boolean includeOthersFullTax) {
        var filing = FinalReturnFiling.of(person, way);
        var filed = filer.finalReturnsTried(Map.of(person, SharesOnFinalReturn.of(gainAtDeath, upTo)), filing);
        var carriedForward = filed.carriedForward();
        boolean poolUnclaimed = carriedForward.donations().values().stream().anyMatch(Money::isPositive)
                || carriedForward.donationsExpired().isPositive();
        boolean fixed = filer.gives(filing);
        var requestPeople = context.request().getFinalReturns().getPeople();
        return filed.people().entrySet().stream()
                .map(e -> {
                    var other = e.getKey();
                    var tax = e.getValue().tax();
                    if (other.equals(person) || !includeOthersFullTax) {
                        return tax.nonDecreasingTaxFloor();
                    }
                    boolean otherFixed = fixed
                            || requestPeople.stream()
                                    .anyMatch(p -> p.getId().equals(other)
                                            && p.findGiftsClaimed().isPresent());
                    boolean otherUnclaimed = poolUnclaimed
                            || carriedForward.ownDonations().getOrDefault(other, Map.of()).values().stream()
                                    .anyMatch(Money::isPositive)
                            || carriedForward
                                    .estateGifts()
                                    .getOrDefault(other, Money.ZERO)
                                    .isPositive();
                    return otherFixed || !otherUnclaimed ? tax.everyReturnsTax() : tax.nonDecreasingTaxFloor();
                })
                .collect(Money.summing())
                .toWorking();
    }

    /**
     * What's proved of the final returns' tax by the loss carried back is of one function: the filing's returns as
     * personal tax chooses them, or with the entry the request gives it (FINAL_RETURNS writes each, its claims fixed at
     * the gain reported), which can be lower elsewhere: by the person, way, gain at death and that entry.
     */
    private List<Object> proofsKey(Way way, PersonId person, Money gainAtDeath) {
        return List.of(person, way, gainAtDeath, filer.elections(FinalReturnFiling.of(person, way)));
    }

    /**
     * Proof key for the unraised final returns' tax {@code F_base(c)} (shared by Proof B of {@link #wholeExcessStands}
     * and {@link CapitalDividendsChosen}'s {@code HeirsBounds} when {@code raisesGifts} is true; equals {@link
     * #proofsKey} otherwise).
     */
    private List<Object> baseProofsKey(Way way, PersonId person, Money gainAtDeath) {
        return raisesGifts(way, person)
                ? List.of(person, way, gainAtDeath, filer.elections(FinalReturnFiling.of(person, way)), false)
                : proofsKey(way, person, gainAtDeath);
    }

    private NeverBelow proofs(List<Object> key, PersonId person, WorkingMoney filingNoise) {
        return context.asking()
                .finalReturnsTaxCarriedBack
                .computeIfAbsent(key, _ -> new NeverBelow(leastTaxShape(person, filingNoise)));
    }

    /** Keeps {@code least}, proved of the final returns' tax over every part from nil to {@code upTo}, as a rung. */
    private void rung(List<Object> key, Money upTo, WorkingMoney least) {
        context.asking()
                .floorsCarriedBack
                .computeIfAbsent(key, _ -> new TreeMap<>())
                .merge(upTo, least, WorkingMoney::max);
    }

    /**
     * Whether the final returns' tax F with any part carried back is bounded by {@link #floorUpTo} for the line 100
     * search ({@link CapitalDividendsChosen}): where {@link #capitalLossesTransferred} chooses the part under {@code
     * MOST_TO_ESTATE} on returns that can make the tax rise as the gain falls, and on the premise {@link
     * #wholeExcessStands} takes (the T3's tax never below its tax with the whole carried back). Elsewhere the part
     * is given, the whole, or chosen without it.
     */
    boolean floorsApply(Way way, PersonId person, PersonalTaxResponse withoutShares) {
        return way.carriesTheLossBack()
                && context.givenLossCarriedBack(person) == null
                && context.request().getPolicy().getLossCarriedBack() != SharesAtDeathPolicy.LossCarriedBack.IN_FULL
                && context.choosing()
                && searcher != null
                && DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        context.request().getFinalReturns())
                && giftsLeftNeverMoreWithLessCarriedBack(withoutShares);
    }

    /**
     * The least the final returns' tax F is proved never below with any part from nil to {@code upTo} carried back:
     * the rung kept at the least figure at or past it (the least over a longer range never above that over a shorter
     * one); null where none is, or the proofs' shape was seen not to hold.
     */
    @Nullable
    WorkingMoney floorUpTo(Way way, PersonId person, Money gainAtDeath, Money upTo, boolean useRaisedFloor) {
        var key = useRaisedFloor ? proofsKey(way, person, gainAtDeath) : baseProofsKey(way, person, gainAtDeath);
        var proofs = context.asking().finalReturnsTaxCarriedBack.get(key);
        var rungs = context.asking().floorsCarriedBack.get(key);
        if ((proofs != null && proofs.failed()) || rungs == null) {
            return null;
        }
        var rung = rungs.ceilingEntry(upTo);
        return rung == null ? null : rung.getValue();
    }

    /**
     * Proves the final returns' tax ({@code F_min} when {@code useRaisedFloor}, else unraised {@code F_base}) never
     * below {@code target} less the outcome's margin ({@link #margin}, the level {@link #wholeExcessStands} proves at,
     * so each proof takes the other's parts) with any part from nil to {@code upTo} carried back, keeping what it
     * proves as a rung ({@link #floorUpTo}); nothing where that level is below {@code wanted}.
     */
    void proveFloor(ProofScope scope, Money upTo, WorkingMoney target, WorkingMoney wanted, boolean useRaisedFloor) {
        var way = scope.way();
        var person = scope.person();
        var gainAtDeath = scope.gainAtDeath();
        var key = useRaisedFloor ? proofsKey(way, person, gainAtDeath) : baseProofsKey(way, person, gainAtDeath);
        // proveFloor is only called when floorsApply (hence withoutShares has no precedingYears).
        if (context.request().getFinalReturns().getPrecedingYears().isEmpty()) {
            var monotoneTax = soleDeceasedMonotoneTax(
                    way,
                    person,
                    gainAtDeath,
                    upTo,
                    filer.finalReturnsTried(Map.of(), FinalReturnFiling.WITHOUT_SHARES));
            if (monotoneTax != null) {
                rung(key, upTo, monotoneTax);
                return;
            }
        }
        WorkingMoney level = target.minus(margin(person, scope.estateProvince(), scope.filingNoise()));
        if (level.isLessThan(wanted)) {
            return;
        }
        WorkingMoney floor = householdTaxFloor(way, person, gainAtDeath, upTo, !useRaisedFloor);
        WorkingMoney least = leastOver(
                key, scope, upTo, level, floor, useRaisedFloor && raisesGifts(way, person) ? Money.ZERO : null);
        if (least != null) {
            rung(key, upTo, least);
        }
    }

    /** Whether every floor {@link #floorUpTo} gave still holds: its proofs' shape not seen to fail. */
    boolean floorsHold(Way way, PersonId person, Money gainAtDeath, boolean useRaisedFloor) {
        var key = useRaisedFloor ? proofsKey(way, person, gainAtDeath) : baseProofsKey(way, person, gainAtDeath);
        var proofs = context.asking().finalReturnsTaxCarriedBack.get(key);
        return proofs == null || !proofs.failed();
    }

    /**
     * How much lower than the whole the estate's outcome must be proved before a part is carried back: twice its
     * noise, with what the filing adds.
     */
    WorkingMoney margin(PersonId person, Province estateProvince, WorkingMoney filingNoise) {
        return outcomeShape(person, estateProvince, filingNoise).noise().times(2);
    }

    static WorkingMoney margin(
            PersonalTaxCalculator personalTax,
            EstateIncomeTaxCalculator estateTax,
            Province deceasedProvince,
            Province estateProvince,
            WorkingMoney filingNoise) {
        return DefaultSharesAtDeathCalculator.finalReturnNoise(personalTax, deceasedProvince)
                .plus(DefaultSharesAtDeathCalculator.estateGainsNoise(estateTax, estateProvince))
                .plus(DefaultSharesAtDeathCalculator.estateGiftsNoise(estateTax, estateProvince))
                .plus(filingNoise)
                .times(2);
    }

    /**
     * Whether carrying back any part of the estate's net capital loss has no effect on the final returns: at nil
     * carried back, the deceased already has no net capital gain (total capital gains <= 0) and zero net income (no
     * rights or things owed at death), so neither Schedule 3 taxable capital gains nor s. 111(2) deductions nor s.
     * 164(6)(f) preceding-year carry-backs can move with {@code c}.
     */
    private boolean carryBackHasNoEffect(Way way, PersonId person, Money gainAtDeath) {
        var returns = context.request().getFinalReturns();
        for (var p : returns.getPeople()) {
            if (p.getId().equals(person) && p.getEmploymentIncomeOwedAtDeath().isPositive()) {
                return false;
            }
        }
        var filedZero = filer.finalReturnsTried(
                Map.of(person, SharesOnFinalReturn.of(gainAtDeath, Money.ZERO)), FinalReturnFiling.of(person, way));
        var personTax = filedZero.people().get(person);
        if (personTax == null) {
            return false;
        }
        var tax = personTax.tax();
        var income = tax.income();
        var taxableCapitalGains = tax.taxableCapitalGains();
        return income != null
                && !income.totalCapitalGains().isPositive()
                && (taxableCapitalGains == null || taxableCapitalGains.isZero())
                && tax.netIncome().isZero();
    }

    /** Whether the final returns reassess a preceding year, whose change in tax can be below nil (s. 152(6)(c)). */
    private boolean reassesses(PersonalTaxResponse withoutShares) {
        return !context.request().getFinalReturns().getPrecedingYears().isEmpty()
                || !withoutShares.precedingYears().isEmpty();
    }

    /**
     * Whether the final returns' claim of the estate's gifts never falls as the deceased's income rises, so the gifts
     * they leave the T3 are never more with less of the loss carried back. Their limit in the year of death is the
     * income (s. 118.1(1) "total gifts" (a)(ii)), and the claim the least that takes the federal tax to nil
     * (docs/model/personal-tax.md, Conventions, Gifts claimed at a death), the estate's gifts taken last: a tax that
     * never falls as the income rises (the credits that move with it, the age amount and the medical expenses' floor,
     * only shrinking; no minimum tax in the year of death, s. 127.55(c)), and what the survivor's claim leaves of the
     * household's pool never more as the deceased's income rises (the spouse amount and the credits transferred, s.
     * 118(1)(a), 118.8, only shrinking). Not where the returns may move it otherwise: a preceding year reassessed (the
     * gifts carried back to it, (c)(i)(C), and claims raised past the federal tax), a separate return of rights or
     * things sharing the year's claim (s. 118.93), foreign tax (a gift can shrink the room of its credit, s. 126), or a
     * couple's claim that moves between them with their incomes (child care, s. 63(2); medical expenses, s. 118.2;
     * the pension split, s. 60.03).
     */
    private boolean giftsLeftNeverMoreWithLessCarriedBack(PersonalTaxResponse withoutShares) {
        var returns = context.request().getFinalReturns();
        var people = returns.getPeople();
        if (!returns.getPrecedingYears().isEmpty()
                || !withoutShares.precedingYears().isEmpty()
                || people.stream()
                        .anyMatch(p -> p.getEmploymentIncomeOwedAtDeath().isPositive()
                                || p.getTotalForeignNonBusinessTaxPaid().isPositive())) {
            return false;
        }
        return people.size() <= 1
                || (people.stream()
                                .allMatch(p -> p.getChildCarePayments().isEmpty()
                                        && p.getMedicalExpenses().isEmpty())
                        && returns.getDependants().stream()
                                .allMatch(d -> d.getMedicalExpenses().isEmpty())
                        && withoutShares.people().values().stream()
                                .allMatch(p -> p.tax().t1032() == null));
    }

    /** {@link FinalReturnsFiler#precedingTotalTax}. */
    Money precedingTotalTax() {
        return filer.precedingTotalTax();
    }

    /**
     * Whether {@code returns} is monotone in {@code person}'s loss carried back over {@code [0, upTo]}: either no
     * non-monotone feature is present, or a sole deceased's gifts are unconstrained even with all of {@code upTo}
     * carried back (leaving nil of {@code estateGifts} for any T3).
     */
    boolean isMonotone(Way way, PersonId person, Money gainAtDeath, Money upTo, PersonalTaxResponse withoutShares) {
        return !DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        context.request().getFinalReturns())
                || soleDeceasedMonotoneTax(way, person, gainAtDeath, upTo, withoutShares) != null;
    }

    /**
     * If a sole deceased's final return is monotone in the loss carried back over {@code [0, upTo]} (and leaves nil of
     * any {@code estateGifts} for the estate's T3, so the T3's claim and tax do not vary with {@code c}), returns its
     * exact household tax at {@code upTo} (the exact minimum over {@code [0, upTo]}); else {@code null}. Requires no
     * rights or things owed at death, no preceding year reassessed even with all of {@code upTo} carried back (nor
     * without the shares), and any available gifts claimed in full within net income even at that lowest gain (with
     * headroom for any foreign tax paid, so neither s. 20(12) nor carry-backs nor the gift cap or claim choice can
     * move the claim anywhere on {@code [0, upTo]}).
     */
    private @Nullable WorkingMoney soleDeceasedMonotoneTax(
            Way way, PersonId person, Money gainAtDeath, Money upTo, PersonalTaxResponse withoutShares) {
        var returns = context.request().getFinalReturns();
        var people = returns.getPeople();
        if (people.size() != 1
                || !withoutShares.precedingYears().isEmpty()
                || people.getFirst().getEmploymentIncomeOwedAtDeath().isPositive()) {
            return null;
        }
        var p = people.getFirst();
        Money totalGifts = returns.getDonations()
                .plus(returns.getDonationsCarriedForward().values().stream().collect(Money.summing()))
                .plus(p.getOwnGifts())
                .plus(p.getEstateGifts())
                .plus(p.getOwnGiftsCarriedForward().values().stream().collect(Money.summing()));
        var filed = filer.finalReturnsTried(
                Map.of(person, SharesOnFinalReturn.of(gainAtDeath, upTo)), FinalReturnFiling.of(person, way));
        if (!filed.precedingYears().isEmpty()) {
            return null;
        }
        var personTax = filed.people().get(person);
        if (personTax == null) {
            return null;
        }
        var tax = personTax.tax();
        Money foreignTax = p.getTotalForeignNonBusinessTaxPaid();
        boolean unconstrained = !totalGifts.isPositive()
                || (!tax.netIncome().minus(foreignTax).isLessThan(totalGifts)
                        && tax.findAllowableDonations().orElse(Money.ZERO).equals(totalGifts)
                        && (!foreignTax.isPositive()
                                || (tax.findForeignNonBusinessIncomeTaxDeducted()
                                                .isEmpty()
                                        && !tax.basicFederalTax().isLessThan(foreignTax))));
        return unconstrained
                ? DefaultSharesAtDeathCalculator.householdTax(filed).toWorking()
                : null;
    }

    /** Whether {@code way}'s filing raises lost estate gifts past the federal tax after the T3 claims its share. */
    boolean raisesGifts(Way way, PersonId person) {
        return estateReturns.hasGifts(person)
                && !filer.gives(FinalReturnFiling.of(person, way))
                && context.request().getFinalReturns().getPeople().stream()
                        .anyMatch(p ->
                                p.getId().equals(person) && p.getEstateGifts().isPositive());
    }

    /** The household's tax on the final returns {@code way} files with the deceased's shares at {@code shares}. */
    private WorkingMoney finalReturnsTax(Way way, PersonId person, SharesOnFinalReturn shares) {
        return DefaultSharesAtDeathCalculator.householdTax(
                        filer.finalReturnsTried(Map.of(person, shares), FinalReturnFiling.of(person, way)))
                .toWorking();
    }

    /**
     * Lower bound on the household's tax on the final returns {@code way} files at {@code shares}: with estate gifts and
     * no explicit {@code finalReturnElections} entry, keeping nil for the T3 gives the widest allowable raise and so
     * a valid lower bound for every T3 claim; elsewhere the unraised final returns' tax.
     */
    private WorkingMoney finalReturnsFloorTax(Way way, PersonId person, SharesOnFinalReturn shares) {
        if (!raisesGifts(way, person)) {
            return finalReturnsTax(way, person, shares);
        }
        return finalReturnsRaisedTax(way, person, shares, Money.ZERO);
    }

    private WorkingMoney finalReturnsRaisedTax(Way way, PersonId person, SharesOnFinalReturn shares, Money keptForT3) {
        return DefaultSharesAtDeathCalculator.householdTax(filer.finalReturnsTried(
                        Map.of(person, shares), FinalReturnFiling.of(person, way), Map.of(person, keptForT3)))
                .toWorking();
    }

    /**
     * Upper bound on how much raising lost estate gifts at any carried-back part {@code c ≤ excess} can reduce the
     * final returns' tax below the unraised {@code F_base(c)}: nil when no estate gifts remain at the excess (so none
     * remain at any smaller {@code c}), else {@code max(lostAtExcess, t3RoundingStep) × maxProvincialGiftRate}, where
     * both bounds come from the deceased's and estate's provinces.
     */
    static WorkingMoney raiseBound(
            Money lostAtExcess, boolean noEstateLeft, Rate maxProvincialGiftRate, Money t3RoundingStep) {
        return noEstateLeft
                ? WorkingMoney.ZERO
                : lostAtExcess.max(t3RoundingStep).toWorking().times(maxProvincialGiftRate);
    }

    @Builder
    private record ExcessState(
            WorkingMoney baseTax, WorkingMoney raisedTax, Money lost, Money keptForT3, boolean noEstateLeft) {}

    /** The final returns' unraised and raised tax and the T3's lost gifts with the whole {@code excess} carried back. */
    private ExcessState atExcess(Way way, PersonId person, Money excess, Money gainAtDeath, EstatesYear estate) {
        var filing = FinalReturnFiling.of(person, way);
        var gains = Map.of(person, SharesOnFinalReturn.of(gainAtDeath, excess));
        var base = filer.finalReturnsTried(gains, filing);
        WorkingMoney baseTax = DefaultSharesAtDeathCalculator.householdTax(base).toWorking();
        Money estateLeft = base.carriedForward().estateGifts().getOrDefault(person, Money.ZERO);
        if (!estateLeft.isPositive()) {
            return ExcessState.builder()
                    .baseTax(baseTax)
                    .raisedTax(baseTax)
                    .lost(Money.ZERO)
                    .keptForT3(Money.ZERO)
                    .noEstateLeft(true)
                    .build();
        }
        var t3 = estateReturns
                .estateReturnTried(estateReturns.estateReturnRequest(
                        person, estate.province(), estate.dividends(), estate.gains(excess, excess), base))
                .tax();
        Money lost = t3.donationsCarriedForward();
        WorkingMoney raisedTax = baseTax;
        Money keptForT3 = estateLeft;
        if (lost.isPositive()) {
            keptForT3 = estateLeft.minus(lost).atLeastZero();
            raisedTax = DefaultSharesAtDeathCalculator.householdTax(
                            filer.finalReturnsTried(gains, filing, Map.of(person, keptForT3)))
                    .toWorking();
        }
        return ExcessState.builder()
                .baseTax(baseTax)
                .raisedTax(raisedTax)
                .lost(lost)
                .keptForT3(keptForT3)
                .noEstateLeft(false)
                .build();
    }

    /**
     * The least the household's tax on the final returns {@code way} files ({@link
     * DefaultSharesAtDeathCalculator#householdTax}) can be with any loss carried back from nil up to a figure within
     * {@code most}, the deceased's gain at death {@code gainAtDeath}: figures the tax is proved never below, for the
     * line 100 search's ceiling ({@link CapitalDividendsChosen}). Whatever {@link #capitalLossesTransferred} carries back is within the excess, so where the
     * excess is at most a figure, the tax with the shares is never below the least up to it. For returns that reassess
     * no preceding year, whose tax is each return's total payable, never below nil (T1 line 43500).
     *
     * <ul>
     *   <li>A way that carries nothing back files the gain at death alone: that, up to any figure.
     *   <li>Where the returns have none of the features that can make the tax rise as the gain falls ({@link
     *       DefaultSharesAtDeathCalculator#hasNonMonotoneFeature}), the tax never falls as the gain rises, so its
     *       least up to any figure within {@code most} is never below its tax with all of {@code most} carried back.
     *   <li>Else nil where the tax is nil with nothing or all of {@code most} carried back; else from the least over
     *       every cent from nil to {@code most} ({@link Optimum#lowest}, {@link #leastTaxShape}): each figure up to
     *       a cent from the values it evaluated and the bound it prunes on between them ({@link LeastUpTo}), proved
     *       whether or not the search settles.
     * </ul>
     */
    LeastUpTo leastTax(Way way, PersonId person, Money most, Money gainAtDeath, WorkingMoney filingNoise) {
        var values = new TreeMap<Money, WorkingMoney>();
        Function<Money, WorkingMoney> taxAt = carriedBack -> values.computeIfAbsent(
                carriedBack, c -> finalReturnsFloorTax(way, person, SharesOnFinalReturn.of(gainAtDeath, c)));
        if (!way.carriesTheLossBack() || !most.isPositive()) {
            return LeastUpTo.atLeast(taxAt.apply(Money.ZERO));
        }
        if (!DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        context.request().getFinalReturns())
                || (context.request().getFinalReturns().getPrecedingYears().isEmpty()
                        && soleDeceasedMonotoneTax(
                                        way,
                                        person,
                                        gainAtDeath,
                                        most,
                                        filer.finalReturnsTried(Map.of(), FinalReturnFiling.WITHOUT_SHARES))
                                != null)) {
            return LeastUpTo.atLeast(taxAt.apply(most));
        }
        if (!taxAt.apply(Money.ZERO).isPositive() || !taxAt.apply(most).isPositive()) {
            return LeastUpTo.atLeast(WorkingMoney.ZERO);
        }
        var shape = leastTaxShape(person, filingNoise);
        Optimum.lowest(taxAt, Money.ZERO, most, shape, LEAST_TAX_LIMIT);
        return LeastUpTo.of(values, shape);
    }

    /**
     * The least tax search's shape ({@link #leastTax}) for {@code person}'s province: slope 1 per dollar of loss
     * carried back, noise from the final return's federal and provincial lines plus {@code filingNoise}, floor nil.
     */
    private Optimum.Shape leastTaxShape(PersonId person, WorkingMoney filingNoise) {
        return Optimum.Shape.builder()
                .noise(filer.finalReturnNoise(person).plus(filingNoise))
                .steepest(BigDecimal.ONE)
                .floor(WorkingMoney.ZERO)
                .build();
    }

    /** The least tax search's evaluations at most: run out, its figures are the bounds between what it evaluated. */
    private static final int LEAST_TAX_LIMIT = 20_000;

    /**
     * The estate's outcome's shape ({@link #outcomeTax}) for {@code person}'s and {@code estateProvince}'s rules:
     * slope 2 (final returns under 1 plus T3 gains and gifts under 1), noise from the final return, the T3's gains
     * and gifts, and {@code filingNoise}, ties to the most carried back.
     */
    private Optimum.Shape outcomeShape(PersonId person, Province estateProvince, WorkingMoney filingNoise) {
        return Optimum.Shape.builder()
                .noise(filer.finalReturnNoise(person)
                        .plus(estateReturns.lossCarryBackNoise(estateProvince))
                        .plus(filingNoise))
                .steepest(BigDecimal.TWO)
                .tieOrder(Optimum.TieOrder.LARGEST_X)
                .build();
    }
}
