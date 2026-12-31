package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Post-run estate and carry-back settlement once the payment and trust rounds have settled: carries gifts back before
 * shares, decides post-run losses and gifts on the shares' gains, and recalculates the estates once where any filed
 * final return moved.
 */
final class PostRunEstates {

    private PostRunEstates() {}

    static PlanEstates.Result settle(
            DatedPlan plan,
            TrustRounds.Settled round,
            Map<Year, Map<PersonId, Money>> realEstateGains,
            Function<PlanEstates.@org.jspecify.annotations.Nullable Result, PlanEstates.Result> ending) {
        var settled = round.payments();
        var household = settled.householdTax();
        var last = plan.timeline().getLastYear();
        var lastGains = realEstateGains.getOrDefault(last, Map.of());
        // The gifts of the deaths decided after the run go back to the year before first, on the final returns with
        // every gain but the shares', so each way of the shares sees the year before's claim
        // (docs/model/estates.md).
        household.carryGiftsBackBeforeShares((year, incomes) ->
                year.equals(last) ? SharesAtLastDeath.withRealEstateGains(incomes, lastGains) : incomes);
        var ends = ending.apply(null);
        // The carry-backs of the deaths whose final returns the run files without the gains they deem, decided on
        // the returns as filed with them; the shares at the deaths worked again where the returns they're filed on
        // moved, or an estate's balance did, and settled: the gains the decisions read are those worked again.
        var decidedOn = ends;
        BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withGains =
                (year, incomes) -> year.equals(last)
                        ? decidedOn.shares().withGains(SharesAtLastDeath.withRealEstateGains(incomes, lastGains))
                        : decidedOn
                                .earlierShares()
                                .getOrDefault(year, SharesAtLastDeath.Result.NONE)
                                .withGains(incomes);
        household.decideAfterRun(withGains);
        boolean raisedAfterRun = household.raiseWillGiftsAfterRun(withGains, ends.sharesEstateReturnClaims());
        if (!household.estatesAfterRun().isEmpty()
                || raisedAfterRun
                || filedAgain(decidedOn, settled.run(), household, last, lastGains)) {
            // The shares at the deaths asked again with the same request take the answer worked out before.
            ends = ending.apply(decidedOn);
            sameGains(decidedOn, ends);
        }
        return ends;
    }

    /**
     * Whether a death's final returns the shares at death were worked on ({@code ends}) are no longer the household's
     * as now filed: the last year's on its incomes as reworked with its real estate's gains, an earlier year's on its
     * incomes as reworked (PlanEstates).
     */
    private static boolean filedAgain(
            PlanEstates.Result ends, PlanRun run, HouseholdTax household, Year last, Map<PersonId, Money> lastGains) {
        var lastAccounts = run.accounts().getLast();
        var lastFiled = ends.shares()
                .findRequest()
                .map(SharesAtDeathRequest::getFinalReturns)
                .filter(filed -> !filed.equals(household.request(
                        last,
                        SharesAtLastDeath.withRealEstateGains(
                                household.asReworked(last, lastAccounts.returnAmounts()), lastGains),
                        lastAccounts.step6(),
                        lastAccounts.workersBenefitAdvances())));
        if (lastFiled.isPresent()) {
            return true;
        }
        for (var entry : ends.earlierShares().entrySet()) {
            var accounts = run.accountsIn(entry.getKey());
            var filed = entry.getValue().findRequest().map(SharesAtDeathRequest::getFinalReturns);
            if (filed.isPresent()
                    && !filed.get()
                            .equals(household.request(
                                    entry.getKey(),
                                    household.asReworked(entry.getKey(), accounts.returnAmounts()),
                                    accounts.step6(),
                                    accounts.workersBenefitAdvances()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The shares at the deaths worked again on the final returns as the decisions after the run left them ({@code
     * again}) deem the gains the decisions were made on ({@code decidedOn}): else the decisions read gains that aren't
     * the returns' (they'd need deciding again, which a decision once made isn't).
     */
    private static void sameGains(PlanEstates.Result decidedOn, PlanEstates.Result again) {
        var before = finalReturnGains(decidedOn.shares());
        var after = finalReturnGains(again.shares());
        var earlierBefore = new LinkedHashMap<Year, Map<PersonId, List<Money>>>();
        var earlierAfter = new LinkedHashMap<Year, Map<PersonId, List<Money>>>();
        decidedOn.earlierShares().forEach((year, shares) -> earlierBefore.put(year, finalReturnGains(shares)));
        again.earlierShares().forEach((year, shares) -> earlierAfter.put(year, finalReturnGains(shares)));
        if (!before.equals(after) || !earlierBefore.equals(earlierAfter)) {
            throw new IllegalStateException(
                    "The shares at death deem other gains once the carry-backs decided on them are in: %s %s, then %s %s"
                            .formatted(before, earlierBefore, after, earlierAfter));
        }
    }

    /** Each deceased's gain at death and the estate's capital losses elected theirs, as their final return has them. */
    private static Map<PersonId, List<Money>> finalReturnGains(SharesAtLastDeath.Result shares) {
        var gains = new LinkedHashMap<PersonId, List<Money>>();
        shares.shares()
                .forEach(
                        (personId, held) -> gains.put(personId, List.of(held.gain(), held.capitalLossesTransferred())));
        return gains;
    }
}
