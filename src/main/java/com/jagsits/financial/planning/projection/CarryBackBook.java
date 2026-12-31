package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxPolicy;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.personal.tax.T1ALossCarryback;
import com.jagsits.financial.planning.common.CarriedBack;
import com.jagsits.financial.planning.common.CarryBackLedger;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Losses;
import com.jagsits.financial.planning.household.projector.AssessedIncome;
import com.jagsits.financial.planning.household.projector.Reassessment;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import java.time.Year;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The committed years' returns and what carrying losses back to them (ITA s. 111(1)(a), (b); T1A) and reworking them
 * later changes: a year's losses go back to the three years before where they save tax, and a later rework of a
 * year's capital gains (a loss found superficial) reassesses it and the years committed after it. Either way what a
 * reassessed year now carries on (gifts, minimum tax, tuition) is carried into the years after it, the loss year among
 * them, and the tax they save is in the refund. A net capital loss
 * is kept at its loss year's inclusion rate, as T1A's lines and the returns' balances are (s. 111(1.1)(a)), and goes
 * back to a year as a balance of its own.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class CarryBackBook {

    /** What the household's tax for a year gives the book, which the book can't work out itself. */
    interface Returns {

        PersonalTaxEngine.Household compute(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack);

        /**
         * The personal tax calculator's request that gives the year's tax on {@code income} with {@code carriedBack}
         * added to each person's losses carried in, their T1A left out.
         */
        PersonalTaxRequest request(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack);

        /**
         * Carries the year's returns into the next, without warning, what they carry on as now assessed, with {@code
         * carriedBack} (the gifts, minimum tax and tuition a carry-back leaves unclaimed); returns each person's T1A as
         * the calculator granted it. {@code commit}: the year's returns as elected are committed again (a rework);
         * otherwise only what they carry on moves (a carry-back to them).
         */
        Map<PersonId, T1ALossCarryback> carryOut(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack, boolean commit);

        /**
         * Of each person's gifts of the year who dies in it, what the year's returns with {@code carriedBack} leave
         * unclaimed: their own, and of the household's those they made (s. 118.1(1) "total charitable gifts"
         * (c)(i)(B)), and their estate's ((c)(i)(C)).
         */
        Map<PersonId, GiftsLeft> giftsLeft(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack);

        /**
         * Of the gifts of the year after {@code carriedBack} puts in each person's pool, and of their estate's, what the
         * year's returns claim (no claim held).
         */
        Map<PersonId, CarriedBack> giftsTaken(
                Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, CarriedBack> carriedBack);

        /** Of those dying in {@code year}, their will's gifts to charities at the death, in plan order. */
        Map<PersonId, Money> willGifts(Year year);

        /**
         * Of {@code id}'s will gifts at their death in {@code year}, what their returns deducted before the estate's T3:
         * the year before's as last assessed plus the final return's ({@code estateGiftsOf(year)} less {@code
         * estateLeft}).
         */
        Money estateGiftsClaimedByDeceased(Year year, PersonId id, Money estateLeft);

        /** FHSA balance distributed to {@code id}'s estate (ITA s. 146.6(14)), other income on the estate's first T3. */
        default Money fhsaToEstate(PersonId id) {
            return Money.ZERO;
        }
    }

    /**
     * Works an estate's first T3 (without wind-up dividends on it) before the final return's lost-gifts raise: given
     * the deceased, any FHSA distributed to the estate (ITA s. 146.6(14)), and what their returns already deducted of
     * their will's gifts, returns what the T3 claims of what's left.
     */
    @FunctionalInterface
    interface EstateT3Claim {
        Money donationsClaimed(PersonId deceased, Money fhsaToEstate, Money claimedByTheDeceased);
    }

    /**
     * A dying person's Schedule 9 line 34000 raised past the federal tax with the will's gifts their estate's T3
     * leaves lost (s. 118.1(3) and the province's counterpart), with any separate return of rights or things election
     * (s. 70(2)) and s. 118.93 splits locked beside it (leaving spouse / eligible-dependant claims open to choose so
     * dependant credits stay intact).
     */
    @Builder(toBuilder = true)
    record RaisedWillGift(
            Money finalReturn,
            @Nullable Boolean rightsOrThingsElected,
            PersonalTaxRequest.@Nullable SeparateReturnClaims rightsOrThingsClaims,
            PersonalTaxRequest.@Nullable SeparateReturnClaims finalReturnClaims) {
        RaisedWillGift {
            requireNonNull(finalReturn);
        }
    }

    /**
     * Of a dying person's gifts of the year, what the year's returns leave unclaimed.
     *
     * @param own    of their own gifts
     * @param made   of the household's they made
     * @param estate of their estate's
     */
    @Builder
    record GiftsLeft(Money own, Money made, Money estate) {

        GiftsLeft {
            requireNonNull(own);
            requireNonNull(made);
            requireNonNull(estate);
        }

        /** Their own and the household's they made: the gifts of the year that go back before the estate's. */
        Money ofTheYear() {
            return own.plus(made);
        }

        Money total() {
            return ofTheYear().plus(estate);
        }
    }

    private final Returns returns;
    private final PersonalTaxCalculator calculator;
    /**
     * The death years whose final returns are filed after the run with gains it doesn't have (s. 70(5): the last death's
     * real estate and shares, an earlier death's shares no one in the plan inherits): their losses and gifts go back
     * only then ({@link #decideAfterRun}).
     */
    private final Set<TaxYear> afterRun;
    /**
     * The household's warnings, to which the calculator's filings add how their searches ended where they stopped short
     * ({@link #unsettled}).
     */
    private final List<Warning> warnings;
    /**
     * Works a non-shares estate's first T3 before the final return's lost-gifts raise; null in standalone unit tests
     * that don't wire {@code PlanEstates}.
     */
    private final @Nullable EstateT3Claim estateT3Claim;

    /**
     * Year → each person's income as the year committed it: a later year's losses carried back rework its returns.
     */
    private final Map<TaxYear, Map<PersonId, ReturnAmounts>> committed = new HashMap<>();
    /**
     * Each person's losses of a year by kind, the earlier year each went to and how much; what's carried into each
     * year from later ones (a final return's gifts among it); the refund each person's losses of a year carried back
     * gave as committed (paid with that year's balance), before any rework cut them.
     */
    private final CarryBackLedger<PersonId, TaxYear> ledger = new CarryBackLedger<>(TaxYear::end);
    /**
     * Year → of the refund each person's losses of that year carried back gave as committed, what the years after
     * those it went to, through the loss year, saved: what they carry on as reassessed.
     */
    private final Map<TaxYear, Map<PersonId, Money>> laterSavings = new HashMap<>();
    /**
     * Year → what each person's return was reworked with since it was committed (superficial losses found later).
     */
    private final Map<TaxYear, Map<PersonId, ReturnAmounts>> reworkedWith = new HashMap<>();
    /**
     * Year of death → each person's final return's gifts of the year that went back to the year before, which the
     * year's returns file without.
     */
    private final Map<TaxYear, Map<PersonId, GiftsSentBack>> sentBack = new HashMap<>();
    /** Year of death → each person's gifts carried back and what they refunded, as committed. */
    private final Map<TaxYear, Map<PersonId, GiftCarryBack>> giftCarryBacks = new HashMap<>();
    /**
     * Year → each person's change of its own tax filed again once its losses or a final return's gifts went back (what
     * the reassessed years now carry into it: Reading 8's minimum tax, the gifts and tuition they no longer claim),
     * settled with its balance; the refunds are the earlier years' change.
     */
    private final Map<TaxYear, Map<PersonId, Money>> refiled = new HashMap<>();
    /**
     * Year decided after the run ({@link #decideAfterRun}) → what deciding it changed of each person's tax as the run
     * filed it, every year together.
     */
    private final Map<TaxYear, Map<PersonId, Money>> afterRunChanges = new HashMap<>();
    /**
     * Year decided after the run whose final returns' gifts were decided before the shares at its deaths were worked
     * ({@link #carryGiftsBackBeforeShares}) → what their going back changed of each person's tax as the run filed it.
     */
    private final Map<TaxYear, Map<PersonId, Money>> giftsBackBeforeShares = new HashMap<>();
    /**
     * Year of death → each dying person whose final return's claim of their will's gifts rose past the federal tax
     * with what their estate's first T3 left lost.
     */
    private final Map<TaxYear, Map<PersonId, RaisedWillGift>> raisedWillGifts = new HashMap<>();

    /**
     * Commits the year's income and decides what it carries back ({@link #decide}), then raises any dying person's
     * final return with the will's gifts their estate's first T3 leaves lost (for years not decided after the run:
     * none of their estates wind up shares on that T3).
     */
    Map<PersonId, LossCarryBack> commit(
            Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, PersonalTax> taxes) {
        committed.put(taxYear(year), Map.copyOf(income));
        if (afterRun.contains(taxYear(year))) {
            ledger.commitRefunds(taxYear(year), Map.of());
            return Map.of();
        }
        var carryBacks = decide(year, taxes);
        raiseWillGifts(year, Map.of(), true);
        return carryBacks;
    }

    /**
     * Carries the committed year's losses back to the earlier years: each person's, with the refund they give where
     * there is one (the earlier years' change; the year's own, filed again, settled with its balance: {@link
     * #refiled(Year)}), read directly from the personal tax calculator's {@code precedingYears} response without
     * replaying the chosen years. Then a final return's gifts the year leaves unclaimed back to the year before, as the
     * calculator chooses them ({@link #carryGiftsBack}), its claims as the losses carried back to it leave them.
     * {@code taxes}: the year's returns as filed, nothing carried back from it.
     */
    private Map<PersonId, LossCarryBack> decide(Year year, Map<PersonId, PersonalTax> taxes) {
        var income = getRequired(committed, taxYear(year));
        var carryBacks = new LinkedHashMap<PersonId, LossCarryBack>();
        var carrying = taxes.entrySet().stream()
                .filter(e -> yearsLoss(Losses.Type.NET_CAPITAL, e.getValue()).isPositive()
                        || yearsLoss(Losses.Type.NON_CAPITAL, e.getValue()).isPositive())
                .map(Map.Entry::getKey)
                .filter(personId -> CarryBackLedger.previousYears(year).stream()
                        .anyMatch(earlier -> committed
                                .getOrDefault(taxYear(earlier), Map.of())
                                .containsKey(personId)))
                .toList();
        Year yearBefore = year.minusYears(1);
        var filedBefore = committed.getOrDefault(taxYear(yearBefore), Map.of());
        // A year whose gifts were decided before the shares at its deaths were worked sends none back again: the year
        // before's claims are given as assessed, so the calculator raises none.
        boolean giftsDecided = giftsBackBeforeShares.containsKey(taxYear(year));
        boolean giving = !giftsDecided && giving(year, income, filedBefore);
        boolean giftsWent = !giftCarryBacks(year).isEmpty();
        if (!carrying.isEmpty() || giving) {
            var optimized = calculator.optimized(
                    giftsDecided ? withYearBeforeClaimsAsAssessed(request(year), filedBefore) : request(year));
            var elected = optimized.request().request();
            var response = optimized.result();
            unsettled(response);
            var chosen = new LinkedHashMap<PersonId, Map<Losses.Type, Map<TaxYear, Money>>>();
            for (var person : elected.getPeople()) {
                var personId = person.getId();
                if (!carrying.contains(personId)) {
                    continue;
                }
                var lines = person.findLossCarryback().orElse(T1ALossCarryback.NONE);
                var capital = CarryBackLedger.byCalendarTaxYear(year, lines.netCapitalLosses());
                var nonCapital = CarryBackLedger.byCalendarTaxYear(year, lines.nonCapitalLosses());
                var to = new EnumMap<Losses.Type, Map<TaxYear, Money>>(Losses.Type.class);
                to.put(Losses.Type.NET_CAPITAL, new TreeMap<>(capital));
                to.put(Losses.Type.NON_CAPITAL, new TreeMap<>(nonCapital));
                ledger.carried(taxYear(year), personId, to);
                if (!capital.isEmpty() || !nonCapital.isEmpty()) {
                    chosen.put(personId, to);
                }
            }
            // Whether gifts go back too, the year before's claims as the losses carried back to it leave them: then
            // the losses' refunds are worked person by person, not read from the response, which has the gifts in it.
            boolean gifts = giving
                    && !raised(
                                    elected,
                                    giftsClaimed(reworked(yearBefore, lossesTo(year, yearBefore, chosen))),
                                    filedBefore)
                            .isEmpty();
            // The response's refunds hold the gifts it would raise the year before by: none read where they went.
            if (chosen.size() == 1 && !gifts && !giftsWent) {
                var entry = chosen.entrySet().iterator().next();
                var personId = entry.getKey();
                var to = entry.getValue();
                var capital = getRequired(to, Losses.Type.NET_CAPITAL);
                var nonCapital = getRequired(to, Losses.Type.NON_CAPITAL);
                recordCarriedBack(year, personId, Losses.Type.NET_CAPITAL, capital);
                recordCarriedBack(year, personId, Losses.Type.NON_CAPITAL, nonCapital);
                carryOn(year, reassessed(year, to));
                Money lossYearBefore =
                        taxes.values().stream().map(HouseholdTax::payable).collect(Money.summing());
                // The earlier years' change is the refund; the loss year's own, filed again with what they now carry
                // into it, is settled with its balance.
                Money saved = precedingSaved(response, null);
                refile(year, personId, response.totalTax().minus(lossYearBefore));
                var directYears = new TreeSet<Year>();
                capital.keySet().forEach(ty -> directYears.add(ty.endsIn()));
                nonCapital.keySet().forEach(ty -> directYears.add(ty.endsIn()));
                Money later = saved.minus(precedingSaved(response, directYears));
                if (!later.isZero()) {
                    laterSavings
                            .computeIfAbsent(taxYear(year), _ -> new HashMap<>())
                            .put(personId, later);
                }
                if (saved.isPositive()) {
                    carryBacks.put(personId, ledger.lossCarryBack(taxYear(year), personId, saved));
                }
            } else if (!chosen.isEmpty()) {
                // Both spouses carried back in the same year, or gifts went back too: attribute each person's share in
                // household order, the losses' first.
                for (var entry : chosen.entrySet()) {
                    var personId = entry.getKey();
                    var to = entry.getValue();
                    var capital = getRequired(to, Losses.Type.NET_CAPITAL);
                    var nonCapital = getRequired(to, Losses.Type.NON_CAPITAL);
                    var years = reassessed(year, to);
                    var earlier = years.stream().filter(y -> !y.equals(year)).toList();
                    Money before = total(earlier);
                    Money lossYearBefore = total(List.of(year));
                    Money direct = applyDirect(year, personId, Losses.Type.NET_CAPITAL, capital)
                            .plus(applyDirect(year, personId, Losses.Type.NON_CAPITAL, nonCapital));
                    carryOn(year, years);
                    Money saved = before.minus(total(earlier));
                    refile(year, personId, total(List.of(year)).minus(lossYearBefore));
                    Money later = saved.minus(direct);
                    if (!later.isZero()) {
                        laterSavings
                                .computeIfAbsent(taxYear(year), _ -> new HashMap<>())
                                .put(personId, later);
                    }
                    if (saved.isPositive()) {
                        carryBacks.put(personId, ledger.lossCarryBack(taxYear(year), personId, saved));
                    }
                }
            }
            if (giving) {
                // Every claim of gifts in the year before as now assessed, the losses carried back to it among them: a
                // reassessment for one person's gifts holds the others' (s. 152(6)(c)).
                var assessed = giftsClaimed(reworked(yearBefore, Map.of()));
                var raised = raised(elected, assessed, filedBefore);
                if (!raised.isEmpty()) {
                    carryGiftsBack(year, raised, assessed, taxes);
                }
            }
        }
        var refunds = new HashMap<PersonId, Money>();
        carryBacks.forEach((personId, carried) -> refunds.put(personId, carried.refund()));
        ledger.commitRefunds(taxYear(year), refunds);
        return carryBacks;
    }

    /** Each person's losses of {@code year} that go to {@code earlier}, of those {@code chosen}. */
    private static Map<PersonId, CarriedBack> lossesTo(
            Year year, Year earlier, Map<PersonId, Map<Losses.Type, Map<TaxYear, Money>>> chosen) {
        var target = taxYear(earlier);
        var to = new HashMap<PersonId, CarriedBack>();
        chosen.forEach((personId, byType) -> {
            Money capital =
                    byType.getOrDefault(Losses.Type.NET_CAPITAL, Map.of()).getOrDefault(target, Money.ZERO);
            Money nonCapital =
                    byType.getOrDefault(Losses.Type.NON_CAPITAL, Map.of()).getOrDefault(target, Money.ZERO);
            if (capital.isPositive() || nonCapital.isPositive()) {
                to.put(
                        personId,
                        CarriedBack.of(
                                taxYear(year).end(),
                                Losses.builder()
                                        .netCapital(capital)
                                        .nonCapital(nonCapital)
                                        .build()));
            }
        });
        return to;
    }

    /** Records a change of the year's own tax, filed again, the person's ({@link #refiled(Year)}). */
    private void refile(Year year, PersonId personId, Money change) {
        if (!change.isZero()) {
            refiled.computeIfAbsent(taxYear(year), _ -> new LinkedHashMap<>()).merge(personId, change, Money::plus);
        }
    }

    /** Whether a final return of the year leaves gifts of it the year before, filed, may take. */
    private boolean giving(Year year, Map<PersonId, ReturnAmounts> income, Map<PersonId, ReturnAmounts> filedBefore) {
        return !filedBefore.isEmpty()
                && returns.giftsLeft(year, income, ledger.carriedIn(taxYear(year))).entrySet().stream()
                        .anyMatch(e -> filedBefore.containsKey(e.getKey())
                                && e.getValue().total().isPositive());
    }

    /**
     * Decides the carry-backs of the years that wait for the run's end ({@link #afterRun}), each on its final returns as
     * filed with the gains the run doesn't have ({@code withGains}, on the year's income as committed), the years in
     * order: its losses carried back ({@link #decide}), so the losses those gains absorb go nowhere (s. 111(8)), and
     * its gifts unless they were decided before the shares ({@link #carryGiftsBackBeforeShares}); then the years from it
     * carry in again what it and they now leave, as a rework does. The refunds shown are the earlier years' change,
     * with the gains; what deciding it changes of every year's tax as the run filed them (without them), by person, the
     * gifts' going back before the shares among it, is paid after the run ({@link #afterRunChanges}). Once.
     */
    void decideAfterRun(BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withGains) {
        for (var decided : new TreeSet<>(afterRun)) {
            var year = decided.endsIn();
            var ran = committed.get(taxYear(year));
            if (ran == null || afterRunChanges.containsKey(taxYear(year))) {
                continue;
            }
            var change = new LinkedHashMap<>(giftsBackBeforeShares.getOrDefault(taxYear(year), Map.of()));
            decidedOn(
                            year,
                            withGains.apply(year, ran),
                            () -> decide(year, reworked(year, Map.of()).taxes()))
                    .forEach((personId, changed) -> change.merge(personId, changed, Money::plus));
            change.values().removeIf(Money::isZero);
            afterRunChanges.put(taxYear(year), Map.copyOf(change));
        }
    }

    /**
     * Raises the returns of the years decided after the run ({@link #afterRun}) with the will's gifts their estates'
     * first T3s leave lost, once the shares and after-run carry-backs are decided: for non-shares estates, the final
     * return, any separate return of rights or things, and the year before; for shares estates
     * ({@code sharesT3Claims}, giving each shares-T3's {@code donationsClaimed}), the year before alone (since
     * {@code SharesAtDeathCalculator} owns and raises the year of death's final returns). What raising them changes of
     * the tax as the run filed it joins {@link #afterRunChanges}. Returns whether any year's returns rose.
     */
    boolean raiseWillGiftsAfterRun(
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withGains,
            Map<PersonId, PlanEstates.SharesEstateReturn> sharesT3Claims) {
        if (estateT3Claim == null && sharesT3Claims.isEmpty()) {
            return false;
        }
        boolean any = false;
        for (var decided : new TreeSet<>(afterRun)) {
            var year = decided.endsIn();
            var ran = committed.get(taxYear(year));
            if (ran == null || returns.willGifts(year).isEmpty()) {
                continue;
            }
            var filed = withGains.apply(year, ran);
            boolean[] yearRaised = {false};
            var delta = decidedOn(year, filed, () -> yearRaised[0] = raiseWillGifts(year, sharesT3Claims, false));
            if (yearRaised[0]) {
                any = true;
            }
            if (!delta.isEmpty()) {
                var change = new LinkedHashMap<>(afterRunChanges.getOrDefault(taxYear(year), Map.of()));
                delta.forEach((personId, changed) -> change.merge(personId, changed, Money::plus));
                change.values().removeIf(Money::isZero);
                afterRunChanges.put(taxYear(year), Map.copyOf(change));
            }
        }
        return any;
    }

    /**
     * For each dying person in {@code year} whose will gives charities and whose returns leave some of those gifts
     * unclaimed, finds their estate's first T3's claim (from {@code sharesT3Claims} for shares estates, or by working
     * the non-shares T3 via {@link #estateT3Claim}) and asks personal tax to raise their returns past the federal tax
     * with what the T3 leaves lost. For non-shares estates, holds any raised current-year claim and updates the year
     * before; for shares estates (whose year-of-death return is filed by {@code SharesAtDeathCalculator}), updates the
     * year before alone. Returns whether any claim rose.
     */
    private boolean raiseWillGifts(
            Year year, Map<PersonId, PlanEstates.SharesEstateReturn> sharesT3Claims, boolean recordRefiled) {
        if (estateT3Claim == null && sharesT3Claims.isEmpty()) {
            return false;
        }
        var willGifts = returns.willGifts(year);
        if (willGifts.isEmpty()) {
            return false;
        }
        Year yearBefore = year.minusYears(1);
        var filedBefore = committed.get(taxYear(yearBefore));
        var income = getRequired(committed, taxYear(year));
        var carriedIn = ledger.carriedIn(taxYear(year));
        var left = returns.giftsLeft(year, income, carriedIn);
        var t3Claims = new LinkedHashMap<PersonId, Money>();
        for (var id : willGifts.keySet()) {
            boolean isShares = sharesT3Claims.containsKey(id);
            if (isShares && (filedBefore == null || !filedBefore.containsKey(id))) {
                continue;
            }
            if (!isShares && estateT3Claim == null) {
                continue;
            }
            var personLeft = left.get(id);
            Money estateLeft = personLeft == null ? Money.ZERO : personLeft.estate();
            if (!estateLeft.isPositive()) {
                continue;
            }
            Money t3Claimed;
            if (isShares) {
                t3Claimed = getRequired(sharesT3Claims, id).donationsClaimed();
            } else if (estateT3Claim != null) {
                t3Claimed = estateT3Claim.donationsClaimed(
                        id, returns.fhsaToEstate(id), returns.estateGiftsClaimedByDeceased(year, id, estateLeft));
            } else {
                continue;
            }
            if (t3Claimed.isLessThan(estateLeft)) {
                t3Claims.put(id, t3Claimed);
            }
        }
        if (t3Claims.isEmpty()) {
            return false;
        }
        var beforeTaxes = reworked(year, Map.of()).taxes();
        var baseRequest = returns.request(year, income, carriedIn);
        Map<PersonId, Money> assessedBefore =
                filedBefore == null ? Map.of() : giftsClaimed(reworked(yearBefore, Map.of()));
        if (filedBefore != null) {
            baseRequest = baseRequest.withPrecedingYears(
                    List.of(returns.request(yearBefore, filedBefore, ledger.carriedIn(taxYear(yearBefore)))));
        }
        // Losses from year are already in yearBefore's request (ledger.carriedIn); giving explicit zero T1A lines
        // keeps them from carrying back again (T1ALossCarryback.NONE leaves every line null / open to choose).
        // Non-candidate dying people keep their current claims held so only t3Claims' people move. For shares estates,
        // hold the death-year final (and any rights-or-things) return at what SharesAtDeath actually filed so only
        // yearBefore raises (never letting FINAL_RETURN consume lost gifts here and then discarding that raise).
        var noLossCarryback = T1ALossCarryback.of(
                List.of(Money.ZERO, Money.ZERO, Money.ZERO), List.of(Money.ZERO, Money.ZERO, Money.ZERO));
        var asked = baseRequest.withPeople(baseRequest.getPeople().stream()
                .map(p -> {
                    var id = p.getId();
                    var withNoLoss = p.withLossCarryback(noLossCarryback);
                    if (t3Claims.containsKey(id)) {
                        var sharesClaim = sharesT3Claims.get(id);
                        if (sharesClaim != null) {
                            var held = withNoLoss
                                    .withGiftsClaimed(sharesClaim.finalReturnGiftsClaimed())
                                    .withGiftsClaimedInYearBefore(null);
                            if (sharesClaim.rightsOrThingsReturn() != null) {
                                held = held.withRightsOrThingsReturn(sharesClaim.rightsOrThingsReturn());
                            }
                            if (sharesClaim.finalReturnClaims() != null) {
                                held = held.withFinalReturnClaims(sharesClaim.finalReturnClaims());
                            }
                            return held;
                        }
                        return withNoLoss.withGiftsClaimed(null).withGiftsClaimedInYearBefore(null);
                    }
                    if (p.findDateOfDeath().isPresent()) {
                        var held = withNoLoss.withGiftsClaimed(getRequired(beforeTaxes, id)
                                .findAllowableDonations()
                                .orElse(Money.ZERO));
                        return filedBefore != null && filedBefore.containsKey(id)
                                ? held.withGiftsClaimedInYearBefore(getRequired(assessedBefore, id))
                                : held;
                    }
                    return withNoLoss;
                })
                .toList());
        var optimized = calculator.optimized(asked, t3Claims);
        unsettled(optimized.result());
        var elected = optimized.request().request();
        boolean anyCurrentRaised = false;
        var raisedYearBefore = new LinkedHashMap<PersonId, Money>();
        for (var person : elected.getPeople()) {
            var id = person.getId();
            if (!t3Claims.containsKey(id)) {
                continue;
            }
            if (!sharesT3Claims.containsKey(id)) {
                var before = getRequired(beforeTaxes, id);
                Money oldFinal = before.findAllowableDonations().orElse(Money.ZERO);
                Money newFinal = person.findGiftsClaimed().orElse(Money.ZERO);
                Money oldSeparate = before.findRightsOrThingsDonations().orElse(Money.ZERO);
                var separate = person.findRightsOrThingsReturn();
                var electedSeparate = separate.filter(PersonalTaxRequest.RightsOrThingsReturn::isElected);
                Money newSeparate = electedSeparate
                        .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                        .orElse(Money.ZERO);
                boolean separateRaised = newSeparate.isGreaterThan(oldSeparate);
                if (newFinal.isGreaterThan(oldFinal) || separateRaised) {
                    raisedWillGifts
                            .computeIfAbsent(taxYear(year), _ -> new LinkedHashMap<>())
                            .put(
                                    id,
                                    RaisedWillGift.builder()
                                            .finalReturn(newFinal)
                                            .rightsOrThingsElected(
                                                    separate.map(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                                                            .orElse(null))
                                            .rightsOrThingsClaims(electedSeparate
                                                    .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                                                    .orElse(null))
                                            .finalReturnClaims(
                                                    electedSeparate.isPresent()
                                                            ? person.findFinalReturnClaims()
                                                                    .orElse(null)
                                                            : null)
                                            .build());
                    anyCurrentRaised = true;
                }
            }
            if (filedBefore != null && filedBefore.containsKey(id)) {
                person.findGiftsClaimedInYearBefore()
                        .filter(claim -> claim.isGreaterThan(getRequired(assessedBefore, id)))
                        .ifPresent(claim -> raisedYearBefore.put(id, claim));
            }
        }
        if (!anyCurrentRaised && raisedYearBefore.isEmpty()) {
            return false;
        }
        if (!raisedYearBefore.isEmpty()) {
            raiseYearBeforeGifts(year, raisedYearBefore, assessedBefore, beforeTaxes);
        }
        if (recordRefiled) {
            var afterTaxes = reworked(year, Map.of()).taxes();
            afterTaxes.forEach((id, afterTax) -> refile(
                    year,
                    id,
                    HouseholdTax.payable(afterTax).minus(HouseholdTax.payable(getRequired(beforeTaxes, id)))));
        }
        return true;
    }

    /**
     * Applies the incremental year-before gift carry-backs raised past the federal tax in {@link #raiseWillGifts}:
     * adds only what wasn't already carried back to {@link #ledger}, {@link #sentBack} and {@link #giftCarryBacks},
     * then carries {@code yearBefore}'s updated carry-outs on to {@code year}.
     */
    private void raiseYearBeforeGifts(
            Year year,
            Map<PersonId, Money> raised,
            Map<PersonId, Money> assessed,
            Map<PersonId, PersonalTax> beforeTaxes) {
        Year before = year.minusYears(1);
        var years = List.of(before, year);
        // carryBacksNow measures year's loss carry-backs to before after the final gifts, so measure giftCarryBacks
        // without year's losses to before to keep giftCarryBacks.refund + lossCarryBacks.refund telescoping cleanly.
        var withoutYearLosses = withoutLossesFrom(year, before);
        Money totalBefore = total(reworked(before, withoutYearLosses));
        assessed.forEach((personId, claim) -> {
            var was = ledger.carriedIn(taxYear(before)).get(personId);
            if (was == null || was.giftsClaimed() == null) {
                ledger.carryIn(taxYear(before), personId, CarriedBack.ofGifts(Money.ZERO, Money.ZERO, claim));
            }
        });
        var holding = sentBack.computeIfAbsent(taxYear(year), _ -> new HashMap<>());
        beforeTaxes.forEach((personId, tax) -> holding.putIfAbsent(
                personId,
                GiftsSentBack.builder()
                        .ownGifts(Money.ZERO)
                        .pooledGifts(Money.ZERO)
                        .estateGifts(Money.ZERO)
                        .claimed(tax.findAllowableDonations().orElse(Money.ZERO))
                        .build()));
        var gifts = new LinkedHashMap<>(giftCarryBacks.getOrDefault(taxYear(year), Map.of()));
        Money pending = Money.ZERO;
        PersonId lastWent = null;
        for (var entry : raised.entrySet()) {
            var personId = entry.getKey();
            Money claim = entry.getValue();
            var left = getRequired(
                    returns.giftsLeft(year, getRequired(committed, taxYear(year)), ledger.carriedIn(taxYear(year))),
                    personId);
            var prev = ledger.carriedIn(taxYear(before), personId);
            var trial = new HashMap<>(ledger.carriedIn(taxYear(before)));
            trial.merge(personId, CarriedBack.ofGifts(left.ofTheYear(), left.estate(), claim), CarriedBack::plus);
            var totalTaken = returns.giftsTaken(before, getRequired(committed, taxYear(before)), trial)
                    .getOrDefault(personId, CarriedBack.NONE);
            Money extraOfTheYear = totalTaken.gifts().minus(prev.gifts()).atLeastZero();
            Money extraEstate =
                    totalTaken.estateGifts().minus(prev.estateGifts()).atLeastZero();
            Money extraWent = extraOfTheYear.plus(extraEstate);
            Money extraOwn = extraOfTheYear.min(left.own());
            ledger.carryIn(taxYear(before), personId, CarriedBack.ofGifts(extraOfTheYear, extraEstate, claim));
            var had = getRequired(holding, personId);
            holding.put(
                    personId,
                    GiftsSentBack.builder()
                            .ownGifts(had.ownGifts().plus(extraOwn))
                            .pooledGifts(had.pooledGifts().plus(extraOfTheYear.minus(extraOwn)))
                            .estateGifts(had.estateGifts().plus(extraEstate))
                            .claimed(had.claimed())
                            .build());
            carryOn(year, years);
            Money totalAfter = total(reworked(before, withoutYearLosses));
            pending = pending.plus(totalBefore.minus(totalAfter));
            if (extraWent.isPositive()) {
                var hadGift = gifts.get(personId);
                gifts.put(
                        personId,
                        hadGift == null
                                ? GiftCarryBack.builder()
                                        .gifts(extraWent)
                                        .refund(pending)
                                        .build()
                                : GiftCarryBack.builder()
                                        .gifts(hadGift.gifts().plus(extraWent))
                                        .refund(hadGift.refund().plus(pending))
                                        .build());
                pending = Money.ZERO;
                lastWent = personId;
            }
            totalBefore = totalAfter;
        }
        if (!pending.isZero()) {
            if (lastWent == null) {
                throw new IllegalStateException(
                        "No gifts of %s went back on raise, yet the year before's tax moved by %s"
                                .formatted(year, pending));
            }
            var last = getRequired(gifts, lastWent);
            gifts.put(
                    lastWent,
                    last.toBuilder().refund(last.refund().plus(pending)).build());
        }
        giftCarryBacks.put(taxYear(year), gifts);
    }

    /** Adjustments negating any losses {@code year} carried back to {@code before}. */
    private Map<PersonId, CarriedBack> withoutLossesFrom(Year year, Year before) {
        var target = taxYear(before);
        var adjustments = new LinkedHashMap<PersonId, CarriedBack>();
        ledger.carriedTo(taxYear(year)).forEach((personId, byType) -> {
            Money netCapital =
                    byType.getOrDefault(Losses.Type.NET_CAPITAL, Map.of()).getOrDefault(target, Money.ZERO);
            Money nonCapital =
                    byType.getOrDefault(Losses.Type.NON_CAPITAL, Map.of()).getOrDefault(target, Money.ZERO);
            if (netCapital.isPositive() || nonCapital.isPositive()) {
                adjustments.put(
                        personId,
                        CarriedBack.of(
                                taxYear(year).end(),
                                Losses.builder()
                                        .netCapital(netCapital.negate())
                                        .nonCapital(nonCapital.negate())
                                        .build()));
            }
        });
        return adjustments;
    }

    /** A dying person's raised will-gift claim in {@code year}, if their estate's T3 left gifts lost. */
    @Nullable
    RaisedWillGift raisedWillGift(Year year, PersonId personId) {
        return raisedWillGifts.getOrDefault(taxYear(year), Map.of()).get(personId);
    }

    /** Each dying person's raised will-gift claim in {@code year}, as they now stand. */
    Map<PersonId, RaisedWillGift> raisedWillGifts(Year year) {
        return Map.copyOf(raisedWillGifts.getOrDefault(taxYear(year), Map.of()));
    }

    /**
     * Carries the gifts of each year decided after the run back to the year before ({@link #carryGiftsBack}), on its
     * final returns as filed with the gains the run doesn't have but the shares' ({@code withOtherGains}), before the
     * shares at its deaths are worked: so every way of the shares sees the year before's claim, each way's final return
     * claiming its own of what it leaves; the losses wait for the shares' gains ({@link #decideAfterRun}), and the
     * gifts don't go back again then (docs/model/estates.md, Conventions). What it changes of every year's tax as the
     * run filed it is paid after the run with what {@link #decideAfterRun} changes. Once.
     */
    void carryGiftsBackBeforeShares(
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, ReturnAmounts>> withOtherGains) {
        for (var decided : new TreeSet<>(afterRun)) {
            var year = decided.endsIn();
            var ran = committed.get(taxYear(year));
            if (ran == null || giftsBackBeforeShares.containsKey(taxYear(year))) {
                continue;
            }
            var filed = withOtherGains.apply(year, ran);
            var filedBefore = committed.getOrDefault(taxYear(year.minusYears(1)), Map.of());
            giftsBackBeforeShares.put(
                    taxYear(year),
                    giving(year, filed, filedBefore) ? decidedOn(year, filed, () -> giftsBack(year)) : Map.of());
        }
    }

    /**
     * The year's gifts back to the year before as the calculator chooses them, its claim sized with the year's losses
     * carried back first as it chooses them, though they aren't booked: they go back after the shares ({@link
     * #decideAfterRun}), and find the room the gifts left them. No claim rises past the federal tax ({@code
     * UP_TO_THE_FEDERAL_TAX}): the gifts the final return without the shares' gain leaves aren't lost, as each way's
     * filing of it claims them. The gifts' part of {@link #decide}.
     */
    private void giftsBack(Year year) {
        Year yearBefore = year.minusYears(1);
        var filedBefore = committed.getOrDefault(taxYear(yearBefore), Map.of());
        var asked = request(year);
        var optimized = calculator.optimized(asked.withPolicy(
                asked.getPolicy().withGiftsClaimed(PersonalTaxPolicy.GiftsClaimed.UP_TO_THE_FEDERAL_TAX)));
        unsettled(optimized.result());
        var elected = optimized.request().request();
        var assessed = giftsClaimed(reworked(yearBefore, Map.of()));
        var raised = raised(elected, assessed, filedBefore);
        if (!raised.isEmpty()) {
            carryGiftsBack(year, raised, assessed, reworked(year, Map.of()).taxes());
        }
    }

    /**
     * How the calculator's searches for a filing the book reads ended where they stopped short ({@link Solver}): its
     * own (child care's elections, a dying person's lost gifts) the year's filing by the engine doesn't run, so they're
     * the household's; one of a solver the year's filing reported for the same people (the pension split) isn't
     * reported again.
     */
    private void unsettled(PersonalTaxResponse response) {
        response.warnings().stream()
                .filter(Solver::isNotSettled)
                .filter(w -> warnings.stream()
                        .noneMatch(had -> had.code().equals(w.code())
                                && Objects.equals(had.year(), w.year())
                                && Set.copyOf(had.about()).equals(Set.copyOf(w.about()))))
                .forEach(warnings::add);
    }

    /**
     * Decides a year after the run on its returns as filed with {@code filed} ({@code deciding}), the years from it
     * then carrying on what it and they now leave, as a rework does; the year left as the run filed it. Returns what
     * deciding it changed of each person's tax as the run filed every year it reaches.
     */
    private Map<PersonId, Money> decidedOn(Year year, Map<PersonId, ReturnAmounts> filed, Runnable deciding) {
        var ran = getRequired(committed, taxYear(year));
        var all = committed.keySet().stream()
                .map(TaxYear::endsIn)
                .filter(y -> !y.isBefore(year.minusYears(CarryBackWindow.YEARS)))
                .sorted()
                .toList();
        var from = all.stream().filter(y -> !y.isBefore(year)).toList();
        var asRun = taxes(all);
        committed.put(taxYear(year), Map.copyOf(filed));
        try {
            deciding.run();
            // The year as filed with its gains carries on what it now leaves, and the years after it again (a
            // survivor's: the pool its returns and the year before now claim less of).
            for (var y : from) {
                granted(
                        y,
                        returns.carryOut(
                                y, getRequired(committed, taxYear(y)), ledger.carriedIn(taxYear(y)), !y.equals(year)));
            }
        } finally {
            committed.put(taxYear(year), ran);
        }
        var change = new LinkedHashMap<PersonId, Money>();
        var after = taxes(all);
        after.forEach((personId, tax) -> {
            Money changed = tax.minus(asRun.getOrDefault(personId, Money.ZERO));
            if (!changed.isZero()) {
                change.put(personId, changed);
            }
        });
        asRun.forEach((personId, tax) -> {
            if (!after.containsKey(personId) && !tax.isZero()) {
                change.put(personId, tax.negate());
            }
        });
        return Map.copyOf(change);
    }

    /** Whether the year's final returns are decided after the run ({@link #afterRun}). */
    boolean decidedAfterRun(Year year) {
        return afterRun.contains(taxYear(year));
    }

    /**
     * By year decided after the run ({@link #decideAfterRun}): what deciding it changed of each person's tax as the run
     * filed it, every year together.
     */
    Map<Year, Map<PersonId, Money>> afterRunChanges() {
        var byYear = new HashMap<Year, Map<PersonId, Money>>();
        afterRunChanges.forEach((decided, changes) -> byYear.put(decided.endsIn(), changes));
        return byYear;
    }

    /** Each return's Schedule 9 line 34000. */
    private static Map<PersonId, Money> giftsClaimed(PersonalTaxEngine.Household household) {
        var claimed = new LinkedHashMap<PersonId, Money>();
        household
                .taxes()
                .forEach((personId, tax) ->
                        claimed.put(personId, tax.findAllowableDonations().orElse(Money.ZERO)));
        return claimed;
    }

    /**
     * Each dying person's year before line 34000 the calculator chose ({@code elected}'s giftsClaimedInYearBefore,
     * {@code PersonalTaxPolicy.GiftsCarriedBack}), where it raises their claim as last assessed ({@code assessed}).
     */
    private static Map<PersonId, Money> raised(
            PersonalTaxRequest elected, Map<PersonId, Money> assessed, Map<PersonId, ReturnAmounts> filedBefore) {
        var raised = new LinkedHashMap<PersonId, Money>();
        for (var person : elected.getPeople()) {
            var id = person.getId();
            if (person.findDateOfDeath().isEmpty() || !filedBefore.containsKey(id)) {
                continue;
            }
            person.findGiftsClaimedInYearBefore()
                    .filter(claim -> claim.isGreaterThan(assessed.getOrDefault(id, Money.ZERO)))
                    .ifPresent(claim -> raised.put(id, claim));
        }
        return raised;
    }

    /**
     * Carries each dying person's gifts of the year back to the year before, its line 34000 raised to the claim the
     * calculator chose ({@code raised}), every other claim there held as last assessed ({@code assessed}): the gifts
     * the year's returns left, their own first, in the year before's pool after its own (s. 118.1(1) "total charitable
     * gifts" (c)(i)(B), s. 118.1(2.1)); what it claims of them taken from the year's pool, and the year filed again
     * with its line 34000 held at what it first chose ({@code taxes}) and what the year before now carries on (s.
     * 120.2(1)(b)(ii): the minimum tax the reassessment adds). The refund is the year before's change, person by person
     * in household order; the year's own is {@link #refiled(Year)}.
     */
    private void carryGiftsBack(
            Year year, Map<PersonId, Money> raised, Map<PersonId, Money> assessed, Map<PersonId, PersonalTax> taxes) {
        Year before = year.minusYears(1);
        var years = List.of(before, year);
        // Both years' tax as the losses left them, claims chosen (M2): the gifts' refund is the year before's change,
        // the year of death's own (the minimum tax it now carries in, Reading 8) its return's filed again.
        Money totalBefore = total(List.of(before));
        Money yearBefore = total(List.of(year));
        // Each claim held where none is yet.
        assessed.forEach((personId, claim) -> {
            var was = ledger.carriedIn(taxYear(before)).get(personId);
            if (was == null || was.giftsClaimed() == null) {
                ledger.carryIn(taxYear(before), personId, CarriedBack.ofGifts(Money.ZERO, Money.ZERO, claim));
            }
        });
        // The year's returns as first filed, their claims kept: refiled for what the reassessment leaves them alone.
        var holding = sentBack.computeIfAbsent(taxYear(year), _ -> new HashMap<>());
        taxes.forEach((personId, tax) -> holding.putIfAbsent(
                personId,
                GiftsSentBack.builder()
                        .ownGifts(Money.ZERO)
                        .pooledGifts(Money.ZERO)
                        .estateGifts(Money.ZERO)
                        .claimed(tax.findAllowableDonations().orElse(Money.ZERO))
                        .build()));
        var gifts = new LinkedHashMap<PersonId, GiftCarryBack>();
        // The change of one whose gifts didn't go (the holds' among it) is the next one's whose did (S-3).
        Money pending = Money.ZERO;
        PersonId lastWent = null;
        for (var entry : raised.entrySet()) {
            var personId = entry.getKey();
            Money claim = entry.getValue();
            var left = getRequired(
                    returns.giftsLeft(year, getRequired(committed, taxYear(year)), ledger.carriedIn(taxYear(year))),
                    personId);
            var trial = new HashMap<>(ledger.carriedIn(taxYear(before)));
            trial.merge(personId, CarriedBack.ofGifts(left.ofTheYear(), left.estate(), claim), CarriedBack::plus);
            var taken = returns.giftsTaken(before, getRequired(committed, taxYear(before)), trial)
                    .getOrDefault(personId, CarriedBack.NONE);
            ledger.carryIn(
                    taxYear(before),
                    personId,
                    taken.toBuilder().giftsClaimed(claim).build());
            Money ofTheYear = taken.gifts();
            Money went = ofTheYear.plus(taken.estateGifts());
            Money own = ofTheYear.min(left.own());
            holding.put(
                    personId,
                    GiftsSentBack.builder()
                            .ownGifts(own)
                            .pooledGifts(ofTheYear.minus(own))
                            .estateGifts(taken.estateGifts())
                            .claimed(getRequired(taxes, personId)
                                    .findAllowableDonations()
                                    .orElse(Money.ZERO))
                            .build());
            carryOn(year, years);
            Money totalAfter = total(List.of(before));
            Money yearAfter = total(List.of(year));
            pending = pending.plus(totalBefore.minus(totalAfter));
            if (went.isPositive()) {
                gifts.put(
                        personId,
                        GiftCarryBack.builder().gifts(went).refund(pending).build());
                pending = Money.ZERO;
                lastWent = personId;
            }
            refile(year, personId, yearAfter.minus(yearBefore));
            totalBefore = totalAfter;
            yearBefore = yearAfter;
        }
        if (!pending.isZero()) {
            if (lastWent == null) {
                throw new IllegalStateException(
                        "No gifts of %s went back, yet the year before's tax moved by %s".formatted(year, pending));
            }
            var last = getRequired(gifts, lastWent);
            gifts.put(
                    lastWent,
                    last.toBuilder().refund(last.refund().plus(pending)).build());
        }
        giftCarryBacks.put(taxYear(year), gifts);
    }

    /** A committed year's returns as they now stand: every carry-back to it in, on its income as committed. */
    Map<PersonId, PersonalTax> asReassessed(Year year) {
        return reworked(year, Map.of()).taxes();
    }

    /**
     * Each person's change of the year's own tax filed again once its losses or a final return's gifts went back,
     * settled with its balance.
     */
    Map<PersonId, Money> refiled(Year year) {
        return refiled.getOrDefault(taxYear(year), Map.of());
    }

    /** Each person's final return's gifts of the year that went back to the year before, as they now stand. */
    Map<PersonId, GiftsSentBack> sentBack(Year year) {
        return Map.copyOf(sentBack.getOrDefault(taxYear(year), Map.of()));
    }

    /** Each person's final return's gifts of the year carried back and what they refunded, as committed. */
    Map<PersonId, GiftCarryBack> giftCarryBacks(Year year) {
        return giftCarryBacks.getOrDefault(taxYear(year), Map.of());
    }

    /** Each person's losses of the year carried back to earlier years, as their T1A has them. */
    Map<PersonId, T1ALossCarryback> carriedBackFrom(Year year) {
        var carrybacks = new LinkedHashMap<PersonId, T1ALossCarryback>();
        ledger.carriedTo(taxYear(year)).forEach((personId, byType) -> {
            var carryback = T1ALossCarryback.of(
                    CarryBackLedger.calendarLines(year, byType.getOrDefault(Losses.Type.NON_CAPITAL, Map.of())),
                    CarryBackLedger.calendarLines(year, byType.getOrDefault(Losses.Type.NET_CAPITAL, Map.of())));
            // A person who carried nothing back has no T1A to give: the calculator carries back what's given.
            if (!carryback.isNone()) {
                carrybacks.put(personId, carryback);
            }
        });
        return carrybacks;
    }

    /**
     * A committed year's losses carried back as they stand now: what a rework since left of them (notCarriedBack), and
     * the refund that gives, each earlier year's tax with every loss carried back to it less with this year's taken
     * out. As committed, the same as {@link #commit} gave.
     */
    Map<PersonId, LossCarryBack> carryBacksNow(Year year) {
        var carryBacks = new LinkedHashMap<PersonId, LossCarryBack>();
        ledger.carriedTo(taxYear(year)).forEach((personId, byType) -> {
            var capital = byType.getOrDefault(Losses.Type.NET_CAPITAL, Map.of());
            var nonCapital = byType.getOrDefault(Losses.Type.NON_CAPITAL, Map.of());
            Money refund = Money.ZERO;
            for (var earlier : new TreeSet<>(Stream.concat(capital.keySet().stream(), nonCapital.keySet().stream())
                    .toList())) {
                var without = CarriedBack.of(
                        taxYear(year).end(),
                        Losses.builder()
                                .netCapital(capital.getOrDefault(earlier, Money.ZERO)
                                        .negate())
                                .nonCapital(nonCapital
                                        .getOrDefault(earlier, Money.ZERO)
                                        .negate())
                                .build());
                refund = refund.plus(total(reworked(earlier.endsIn(), Map.of(personId, without)))
                        .minus(total(reworked(earlier.endsIn(), Map.of()))));
            }
            // What the years after them saved, as committed: a rework since reruns those years with its own
            // reassessment.
            refund = refund.plus(
                    laterSavings.getOrDefault(taxYear(year), Map.of()).getOrDefault(personId, Money.ZERO));
            if (refund.isPositive()) {
                carryBacks.put(personId, ledger.lossCarryBack(taxYear(year), personId, refund));
            }
        });
        return carryBacks;
    }

    /**
     * Of the refund a committed year's losses carried back gave, what a rework since took back (a loss found smaller,
     * the years it went to reassessed again), by person, against those losses as they stand now ({@link
     * #carryBacksNow}): what the reworks' tax ({@code rework}) puts back.
     */
    Map<PersonId, Money> refundsRepaid(Year year, Map<PersonId, LossCarryBack> now) {
        var repaid = new LinkedHashMap<PersonId, Money>();
        ledger.committedRefunds(taxYear(year)).forEach((personId, refund) -> {
            Money taken = refund.minus(Optional.ofNullable(now.get(personId))
                    .map(LossCarryBack::refund)
                    .orElse(Money.ZERO));
            if (!taken.isZero()) {
                repaid.put(personId, taken);
            }
        });
        return repaid;
    }

    Map<PersonId, ReturnAmounts> asReworked(Year year, Map<PersonId, ReturnAmounts> income) {
        var changes = reworkedWith.getOrDefault(taxYear(year), Map.of());
        if (changes.isEmpty()) {
            return income;
        }
        return withChanges(income, changes);
    }

    private static Map<PersonId, ReturnAmounts> withChanges(
            Map<PersonId, ReturnAmounts> income, Map<PersonId, ReturnAmounts> changes) {
        var reworked = new LinkedHashMap<>(income);
        changes.forEach((personId, change) -> reworked.put(
                personId, reworked.getOrDefault(personId, ReturnAmounts.NONE).plus(change)));
        return reworked;
    }

    /**
     * Reworks a committed year's returns with what each person's now adds ({@code changes}: more capital gains, a loss
     * found superficial once later trades were known, s. 54), and the years committed after it, each carrying in what
     * the one before now leaves it (a reassessment of each). Returns each person's tax that much more, all those years
     * together, and the Canada workers benefit the reworked year's adjusted net income as now assessed takes away (s.
     * 122.7(1), (2)) from what its settlement refunded: the next balance owes both.
     */
    Reassessment rework(Year year, Map<PersonId, ReturnAmounts> changes) {
        return rework(year, changes, () -> {});
    }

    /**
     * {@link #rework(Year, Map)}, with {@code given} the year's facts the returns read beyond their incomes moved
     * after the returns as they stood are taken: the advances its tax now reads (HouseholdTax.reworkAdvances).
     */
    Reassessment rework(Year year, Map<PersonId, ReturnAmounts> changes, Runnable given) {
        return reworkIfChanged(year, changes, () -> {
            given.run();
            return true;
        });
    }

    /**
     * {@link #rework(Year, Map, Runnable)} that skips taxpayer reassessment when {@code changes} is empty and
     * {@code given} reports that nothing read by taxpayers' returns moved.
     */
    Reassessment reworkIfChanged(Year year, Map<PersonId, ReturnAmounts> changes, BooleanSupplier given) {
        if (!committed.containsKey(taxYear(year)) && changes.isEmpty()) {
            boolean _ = given.getAsBoolean();
            return Reassessment.NONE;
        }
        var years = committed.keySet().stream()
                .map(TaxYear::endsIn)
                .filter(y -> !y.isBefore(year))
                .sorted()
                .toList();
        // The years it carried losses back to are among those its rework may change.
        var all = committed.keySet().stream()
                .map(TaxYear::endsIn)
                .filter(y -> !y.isBefore(year.minusYears(CarryBackWindow.YEARS)))
                .sorted()
                .toList();
        var before = taxes(all);
        var deemedBefore = paymentsDeemed(year);
        boolean inputsChanged = given.getAsBoolean();
        if (changes.isEmpty() && !inputsChanged) {
            return Reassessment.NONE;
        }
        changes.forEach((personId, change) -> reworkedWith
                .computeIfAbsent(taxYear(year), _ -> new HashMap<>())
                .merge(personId, change, ReturnAmounts::plus));
        var reworked = withChanges(getRequired(committed, taxYear(year)), changes);
        committed.put(taxYear(year), Map.copyOf(reworked));
        for (var y : years) {
            granted(y, returns.carryOut(y, getRequired(committed, taxYear(y)), ledger.carriedIn(taxYear(y)), true));
        }
        var after = taxes(all);
        var more = new LinkedHashMap<PersonId, Money>();
        after.forEach((p, t) -> more.put(p, t.minus(before.getOrDefault(p, Money.ZERO))));
        // Only the reworked year's adjusted net income moves: the carry-backs and carry-forwards are deductions from
        // taxable income.
        var deemedTaken = new LinkedHashMap<PersonId, Money>();
        paymentsDeemed(year).forEach((p, deemed) -> {
            Money taken = deemedBefore.getOrDefault(p, Money.ZERO).minus(deemed);
            if (taken.isPositive() || taken.isNegative()) {
                deemedTaken.put(p, taken);
            }
        });
        var assessed = new LinkedHashMap<PersonId, AssessedIncome>();
        reworked(year, Map.of())
                .taxes()
                .forEach((p, t) -> assessed.put(
                        p,
                        AssessedIncome.builder()
                                .netIncome(t.netIncome())
                                .adjustedIncome(t.adjustedIncome())
                                .workersBenefit(t.workersBenefitDeemedPaid())
                                .workersBenefitDisabilitySupplement(t.workersBenefitDisabilitySupplement())
                                .build()));
        return Reassessment.builder()
                .tax(more)
                .paymentsDeemed(deemedTaken)
                .assessed(assessed)
                .returns(getRequired(committed, taxYear(year)))
                .benefits(Map.of())
                .januaryAdvance(Map.of())
                .workersBenefitAdvances(Map.of())
                .totalPayable(Map.of())
                .eiOverpayment(Map.of())
                .build();
    }

    /**
     * What the calculator granted of a year's T1A as it stood ({@code granted}, a reworked year's loss now smaller):
     * what it no longer grants is taken back from the earlier years it went to (their refund repaid).
     */
    private void granted(Year year, Map<PersonId, T1ALossCarryback> granted) {
        ledger.carriedTo(taxYear(year)).forEach((personId, byType) -> {
            var carryback = granted.getOrDefault(personId, T1ALossCarryback.NONE);
            notGranted(year, personId, byType, Losses.Type.NET_CAPITAL, carryback.netCapitalLosses());
            notGranted(year, personId, byType, Losses.Type.NON_CAPITAL, carryback.nonCapitalLosses());
        });
    }

    private void notGranted(
            Year year,
            PersonId personId,
            Map<Losses.Type, Map<TaxYear, Money>> byType,
            Losses.Type type,
            List<Money> granted) {
        var to = byType.getOrDefault(type, Map.of());
        var left = new TreeMap<>(to);
        var years = CarryBackLedger.previousYears(year);
        for (int i = 0; i < years.size(); i++) {
            var earlier = taxYear(years.get(i));
            Money taken = to.getOrDefault(earlier, Money.ZERO).minus(granted.get(i));
            if (taken.isPositive()) {
                left.put(earlier, granted.get(i));
                ledger.takeBack(taxYear(year), personId, type, earlier, taken);
            }
        }
        ledger.leave(taxYear(year), personId, type, left);
    }

    private Map<PersonId, Money> paymentsDeemed(Year year) {
        var deemed = new HashMap<PersonId, Money>();
        reworked(year, Map.of())
                .taxes()
                .forEach((p, t) -> deemed.put(p, t.paymentsDeemed().total()));
        return deemed;
    }

    private Map<PersonId, Money> taxes(List<Year> years) {
        var total = new HashMap<PersonId, Money>();
        years.forEach(y ->
                reworked(y, Map.of()).taxes().forEach((p, t) -> total.merge(p, HouseholdTax.payable(t), Money::plus)));
        return total;
    }

    /**
     * The year's request with each dying person's year before line 34000 given as now assessed
     * (giftsClaimedInYearBefore), where they filed it: nothing of the year's gifts goes back to it.
     */
    private PersonalTaxRequest withYearBeforeClaimsAsAssessed(
            PersonalTaxRequest asked, Map<PersonId, ReturnAmounts> filedBefore) {
        var assessed = giftsClaimed(reworked(asked.getYear().minusYears(1), Map.of()));
        return asked.withPeople(asked.getPeople().stream()
                .map(p -> p.findDateOfDeath().isPresent() && filedBefore.containsKey(p.getId())
                        ? p.withGiftsClaimedInYearBefore(getRequired(assessed, p.getId()))
                        : p)
                .toList());
    }

    /**
     * The year's request with the committed preceding years as they now stand, for the personal tax calculator's
     * {@code CARRY_BACK} election ({@code MOST_TAX_A_DOLLAR_FIRST}) for the whole household.
     */
    private PersonalTaxRequest request(Year year) {
        var asked = returns.request(year, getRequired(committed, taxYear(year)), ledger.carriedIn(taxYear(year)));
        for (var earlier : CarryBackLedger.previousYears(year)) {
            var filed = committed.get(taxYear(earlier));
            if (filed != null) {
                asked = asked.withPrecedingYears(append(
                        asked.getPrecedingYears(),
                        returns.request(earlier, filed, ledger.carriedIn(taxYear(earlier)))));
            }
        }
        return asked;
    }

    private Money applyDirect(Year year, PersonId personId, Losses.Type type, Map<TaxYear, Money> amounts) {
        Money direct = Money.ZERO;
        var lossEnd = taxYear(year).end();
        for (var entry : new TreeMap<>(amounts).entrySet()) {
            var earlier = entry.getKey();
            var before = reworked(earlier.endsIn(), Map.of());
            var after = reworked(
                    earlier.endsIn(), Map.of(personId, CarriedBack.of(lossEnd, type.losses(entry.getValue()))));
            ledger.carryIn(earlier, personId, CarriedBack.of(lossEnd, type.losses(entry.getValue())));
            direct = direct.plus(total(before).minus(total(after)));
        }
        return direct;
    }

    private Money total(List<Year> years) {
        return years.stream().map(y -> total(reworked(y, Map.of()))).collect(Money.summing());
    }

    private void recordCarriedBack(Year year, PersonId personId, Losses.Type type, Map<TaxYear, Money> amounts) {
        var lossEnd = taxYear(year).end();
        amounts.forEach(
                (earlier, used) -> ledger.carryIn(earlier, personId, CarriedBack.of(lossEnd, type.losses(used))));
    }

    private static Money precedingSaved(PersonalTaxResponse response, @Nullable Set<Year> onlyYears) {
        Money saved = Money.ZERO;
        for (var ry : response.precedingYears()) {
            if (onlyYears != null && !onlyYears.contains(ry.year())) {
                continue;
            }
            for (var r : ry.people().values()) {
                saved = saved.plus(r.taxChange().negate());
            }
        }
        return saved;
    }

    private static List<PersonalTaxRequest> append(List<PersonalTaxRequest> list, PersonalTaxRequest one) {
        var all = new ArrayList<>(list);
        all.add(one);
        return all;
    }

    /**
     * The year's own loss of the kind, what may go back to the three years before (the return's, T1A): never what the
     * losses an estate transfers add to it (s. 164(6)(f)).
     */
    private static Money yearsLoss(Losses.Type type, PersonalTax tax) {
        return type.in(Losses.builder()
                .netCapital(tax.netCapitalLossCarryBackLimit())
                .nonCapital(tax.nonCapitalLossCarryBackLimit())
                .build());
    }

    private PersonalTaxEngine.Household reworked(Year year, Map<PersonId, CarriedBack> more) {
        var losses = new HashMap<>(ledger.carriedIn(taxYear(year)));
        more.forEach((personId, l) -> losses.merge(personId, l, CarriedBack::plus));
        return returns.compute(year, getRequired(committed, taxYear(year)), losses);
    }

    /**
     * The committed years a carry-back of {@code year}'s losses reassesses: from the earliest it goes to through the
     * loss year itself, whose carry-ins the earlier years' carry-forwards set; none where it goes nowhere.
     */
    private List<Year> reassessed(Year year, Map<Losses.Type, Map<TaxYear, Money>> chosen) {
        var earliest = chosen.values().stream()
                .flatMap(to -> to.entrySet().stream())
                .filter(e -> e.getValue().isPositive())
                .map(e -> e.getKey().endsIn())
                .min(Year::compareTo);
        if (earliest.isEmpty()) {
            return List.of();
        }
        return committed.keySet().stream()
                .map(TaxYear::endsIn)
                .filter(y -> !y.isBefore(earliest.get()) && !y.isAfter(year))
                .sorted()
                .toList();
    }

    /**
     * Carries on what each reassessed year before the loss year now leaves the next (s. 118.1(1) "total charitable
     * gifts" (c), s. 120.2(1)(a), s. 118.61(1): what it no longer claims of its gifts, minimum tax and tuition), its
     * returns with the losses carried back to it: so the years after it, the loss year among them, read them. The losses
     * the years carry are as filed: a loss carried back is deducted after the year's own (s. 111(3)(b)), all of it.
     */
    private void carryOn(Year year, List<Year> years) {
        for (var y : years) {
            if (y.equals(year)) {
                continue;
            }
            returns.carryOut(y, getRequired(committed, taxYear(y)), ledger.carriedIn(taxYear(y)), false);
        }
    }

    private static Money total(PersonalTaxEngine.Household household) {
        return household.taxes().values().stream().map(HouseholdTax::payable).collect(Money.summing());
    }

    /** A person's taxation year: the calendar year (ITA s. 249(1)(b)). */
    private static TaxYear taxYear(Year year) {
        return TaxYear.calendar(year);
    }

    Snapshot snapshot() {
        return new Snapshot(
                new HashMap<>(committed),
                ledger.snapshot(),
                copyHash(laterSavings),
                copyHash(reworkedWith),
                copyHash(sentBack),
                copyLinked(giftCarryBacks),
                copyLinked(refiled),
                new HashMap<>(afterRunChanges),
                new HashMap<>(giftsBackBeforeShares),
                copyLinked(raisedWillGifts));
    }

    void restore(Snapshot snapshot) {
        committed.clear();
        committed.putAll(snapshot.committed);
        ledger.restore(snapshot.ledger);
        laterSavings.clear();
        laterSavings.putAll(copyHash(snapshot.laterSavings));
        reworkedWith.clear();
        reworkedWith.putAll(copyHash(snapshot.reworkedWith));
        sentBack.clear();
        sentBack.putAll(copyHash(snapshot.sentBack));
        giftCarryBacks.clear();
        giftCarryBacks.putAll(copyLinked(snapshot.giftCarryBacks));
        refiled.clear();
        refiled.putAll(copyLinked(snapshot.refiled));
        afterRunChanges.clear();
        afterRunChanges.putAll(snapshot.afterRunChanges);
        giftsBackBeforeShares.clear();
        giftsBackBeforeShares.putAll(snapshot.giftsBackBeforeShares);
        raisedWillGifts.clear();
        raisedWillGifts.putAll(copyLinked(snapshot.raisedWillGifts));
    }

    private static <K, V> Map<TaxYear, Map<K, V>> copyHash(Map<TaxYear, Map<K, V>> source) {
        var copy = new HashMap<TaxYear, Map<K, V>>(source.size());
        source.forEach((y, inner) -> copy.put(y, new HashMap<>(inner)));
        return copy;
    }

    private static <K, V> Map<TaxYear, Map<K, V>> copyLinked(Map<TaxYear, Map<K, V>> source) {
        var copy = new HashMap<TaxYear, Map<K, V>>(source.size());
        source.forEach((y, inner) -> copy.put(y, new LinkedHashMap<>(inner)));
        return copy;
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<TaxYear, Map<PersonId, ReturnAmounts>> committed;
        private final CarryBackLedger.Snapshot<PersonId, TaxYear> ledger;
        private final Map<TaxYear, Map<PersonId, Money>> laterSavings;
        private final Map<TaxYear, Map<PersonId, ReturnAmounts>> reworkedWith;
        private final Map<TaxYear, Map<PersonId, GiftsSentBack>> sentBack;
        private final Map<TaxYear, Map<PersonId, GiftCarryBack>> giftCarryBacks;
        private final Map<TaxYear, Map<PersonId, Money>> refiled;
        private final Map<TaxYear, Map<PersonId, Money>> afterRunChanges;
        private final Map<TaxYear, Map<PersonId, Money>> giftsBackBeforeShares;
        private final Map<TaxYear, Map<PersonId, RaisedWillGift>> raisedWillGifts;
    }
}
