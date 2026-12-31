package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLossBalances;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.Year;
import java.util.Map;
import lombok.Builder;

/**
 * @param treatyExemptDeduction  the share of the U.S. social security benefits the Canada–U.S. Tax Convention exempts
 *     (Art. XVIII(5)(a)), deducted under s. 110(1)(f)(i): part of line 25600
 * @param usSocialSecurityDeduction s. 110(1)(h)'s share of them: the rest of line 25600, which minimum tax doesn't
 *     allow (s. 127.52(1)(h))
 * @param lossDeduction          net capital losses of other years and, in the year of death and the year before, the
 *     year's own (line 25300)
 * @param netCapitalLossesClaimed what line 25300 claims of the balances carried in, at the year's rate
 * @param netCapitalLossesApplied what comes off each loss year's balance carried in, at its rate: the claim, all of it,
 *     the oldest first (s. 111(3)(a)(i.1), (b)(ii)), of which lossDeduction takes what s. 111(1.1) lets be deducted
 * @param netCapitalLosses       the balances carried forward: those carried in less what the claim took, and the
 *     year's own loss less what the year claimed of it, at the year's rate
 * @param netCapitalLossForYear  the year's own net capital loss less what the year claimed of it (s. 111(2)), at the
 *     year's rate (Schedule 3 line 19900): what may go back to the three years before (s. 111(1)(b), T1A amount R)
 * @param nonCapitalLossTaken    what taxable income takes of nonCapitalLossDeduction: what's left of net income at most
 * @param nonCapitalLosses       the balances carried forward, by loss year: those carried in less the deduction,
 *     oldest first, and the year's own loss
 * @param nonCapitalLossForYear  the year's own non-capital loss (s. 111(8)): what may go back to the three years before
 *     (s. 111(1)(a), T1A)
 * @param netCapitalLossCarryBackLimit what the T1A's net capital lines may total: netCapitalLossForYear (amount R), at
 *     most what the year's net capital loss would be without the capital losses the estate transfers (s. 164(6)(f))
 * @param nonCapitalLossCarryBackLimit what the T1A's non-capital lines may total: nonCapitalLossForYear (amount L), at
 *     most the year's non-capital loss worked out again without the losses the estate transfers (s. 164(6)(f))
 */
@Builder(toBuilder = true)
record T1TaxableIncome(
        Money supplementsDeduction,
        Money treatyExemptDeduction,
        Money usSocialSecurityDeduction,
        Money lossDeduction,
        Money netCapitalLossesClaimed,
        Map<Year, Money> netCapitalLossesApplied,
        NetCapitalLosses<Year> netCapitalLosses,
        Money netCapitalLossForYear,
        Money nonCapitalLossDeduction,
        Money nonCapitalLossTaken,
        Map<Year, Money> nonCapitalLosses,
        Money nonCapitalLossForYear,
        Money netCapitalLossCarryBackLimit,
        Money nonCapitalLossCarryBackLimit,
        Money northernResidentsDeduction,

        @FormLine(
                form = Form.T691,
                line = "Part 1 line 1",
                name = "Taxable income from line 26000",
                precision = Precision.CENTS)
        Money taxableIncome) {

    T1TaxableIncome {
        requireNonNull(supplementsDeduction);
        requireNonNull(treatyExemptDeduction);
        requireNonNull(usSocialSecurityDeduction);
        requireNonNull(lossDeduction);
        requireNonNull(netCapitalLossesClaimed);
        netCapitalLossesApplied = Maps.copyOf(netCapitalLossesApplied);
        requireNonNull(netCapitalLosses);
        requireNonNull(netCapitalLossForYear);
        requireNonNull(nonCapitalLossDeduction);
        requireNonNull(nonCapitalLossTaken);
        nonCapitalLosses = Maps.copyOf(nonCapitalLosses);
        requireNonNull(nonCapitalLossForYear);
        requireNonNull(netCapitalLossCarryBackLimit);
        requireNonNull(nonCapitalLossCarryBackLimit);
        requireNonNull(northernResidentsDeduction);
        requireNonNull(taxableIncome);
    }

    /** Not below 0. */
    Money taxed() {
        return taxableIncome.atLeastZero();
    }

    static T1TaxableIncome of(Year year, TaxTables.Federal federal, TaxpayerIncome income, T1NetIncome net) {
        Money netIncome = net.netIncome();
        var s110Caps = income.separateReturns().section110Caps();
        // The GIS and the Allowance come off again (line 25000, s. 110(1)(f)), before the losses of other years, less
        // the recovery tax past the OAS pension, as the 5000-D1 chart for line 25000 does, taking the recovery from the
        // pension first: CRA's position (s. 110(1)(f) doesn't say), s. 60(w) having deducted that part (arguably s.
        // 248(28)(a)). On a separate return of rights or things (s. 70(2)(c), s. 114.2), s. 110 deductions come from
        // section110Caps directly; on the final return, any cap in section110Caps limits the line.
        Money supplementsDeduction;
        Money treatyExemptDeduction;
        Money usSocialSecurityDeduction;
        if (income.separateReturns().separateReturn()) {
            supplementsDeduction = s110Caps.otherPayments() == null ? Money.ZERO : s110Caps.otherPayments();
            treatyExemptDeduction = s110Caps.treatyExempt() == null ? Money.ZERO : s110Caps.treatyExempt();
            usSocialSecurityDeduction = s110Caps.usSocialSecurity() == null ? Money.ZERO : s110Caps.usSocialSecurity();
        } else {
            Money supplementsRecovered =
                    net.oasRecovery().minus(net.lines().oasPension()).atLeastZero();
            supplementsDeduction = net.lines()
                    .netFederalSupplements()
                    .minus(supplementsRecovered)
                    .atLeastZero();
            var ss = income.usSocialSecurity();
            treatyExemptDeduction = ss.benefits()
                    .times(federal.getUsSocialSecurityExemptRate())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            usSocialSecurityDeduction = ss.sinceBefore1996()
                    ? ss.benefits()
                            .times(federal.getUsSocialSecurityDeductionRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : Money.ZERO;
            if (s110Caps.otherPayments() != null) {
                supplementsDeduction = supplementsDeduction.min(s110Caps.otherPayments());
            }
            if (s110Caps.treatyExempt() != null) {
                treatyExemptDeduction = treatyExemptDeduction.min(s110Caps.treatyExempt());
            }
            if (s110Caps.usSocialSecurity() != null) {
                usSocialSecurityDeduction = usSocialSecurityDeduction.min(s110Caps.usSocialSecurity());
            }
        }
        Money supplementsTaken = supplementsDeduction.min(netIncome.atLeastZero());
        // Line 25600: the U.S. social security benefits' exempt 15% (s. 110(1)(f)(i)), and 35% more where s.
        // 110(1)(h)'s conditions are met (CRA's line 25600 page: 50% in all), each written to the cent. s. 111(8)
        // "non-capital loss" E(b) counts what (f) deducts, as the supplements', and the losses of other years, never
        // (h): the year's
        // loss is what they pass the income by before (h), which only takes the room they leave.
        Money treatyExemptTaken =
                treatyExemptDeduction.min(netIncome.minus(supplementsTaken).atLeastZero());
        Money roomBeforeH =
                netIncome.minus(supplementsTaken).minus(treatyExemptTaken).atLeastZero();
        Money usSocialSecurityTaken = usSocialSecurityDeduction.min(roomBeforeH);
        Money afterSupplements =
                netIncome.minus(supplementsTaken).minus(treatyExemptTaken).minus(usSocialSecurityTaken);
        // Losses of other years come off the gains, and in the year of death and the year before off any income
        // (s. 111(2)); there the year's own too, after them (line 25300: net income's capital part can't be negative,
        // s. 3(b)), what's left of it to carry back (netCapitalLossForYear). Where no claim is given, the
        // most the year can use: never past what's left of net income. A given claim is the taxpayer's to make (s.
        // 111(1)(b)): s. 111(1.1)(a) caps what is deducted at the s. 3(b) amount (s. 111(2)(b)'s (1.1)(b) adds the
        // rest of the claim in the year of death and the year before, so none), never at net income, what passes it
        // a non-capital loss of the year (s. 111(8) E(b)); s. 111(3)(a)(i.1) takes the whole claim off the loss, so
        // what passes the cap saves nothing and is gone. In the year of death and the year before, what the gains
        // leave of the balances is deducted at the loss years' own rates (s. 111(2)(b)'s (1.1)(b)). The capital gains
        // deductions claimed in life would reduce (1.1)(b)'s part; the engine has none. In any other year, with a
        // pre-1986 capital loss balance, (1.1)(b) itself deducts what the claim leaves past (a), up to the least of
        // $2,000 and the balance, at the loss years' own rates.
        var taxableDeductions = income.taxableDeductions();
        var elections = income.elections();
        var losses = taxableDeductions.netCapitalLosses();
        var rates = net.inclusionRates();
        Money gains = net.taxableGains();
        boolean againstAnyIncome = income.status().diesThisYearOrNext();
        Money otherIncome = againstAnyIncome
                ? Money.ZERO
                : taxableDeductions.pre1986CapitalLossBalance().min(federal.getPre1986CapitalLossLimit());
        Money carriedLosses = againstAnyIncome ? losses.mostAgainstAnyIncome(gains, rates) : net.carriedLosses();
        Money room = afterSupplements.atLeastZero();
        // The year's own loss claimed: in the year of death and the year before only (s. 111(2)), at most the loss,
        // deducted after the balances of preceding years and before a later year's carried back (s. 111(3)(b)(ii)),
        // past the room a non-capital loss of the year (s. 111(8) E(b)). Left out, by the rule of the electing
        // calculator's choosing copy (docs/model/personal-tax.md, Conventions): what the room the preceding years'
        // balances leave takes; refused without it, as the other claims of losses are. A carried-in claim left out
        // beside it takes the preceding years' balances, every one where the year's own is claimed (the only claim
        // (3)(b)(ii) allows beside it), and of a later year's, only once the year's own is all claimed, the room they
        // leave.
        Money ownLoss = againstAnyIncome ? net.yearsNetCapitalLoss() : Money.ZERO;
        Money ownGiven = switch (elections.netCapitalLossForYear()) {
            case Claim.Given(var given) -> given.min(ownLoss);
            case Claim.LeftOut _ -> null;
        };
        Money yearsLossClaimed;
        Money carriedInClaim;
        if (againstAnyIncome && ownLoss.isPositive()) {
            Money earlierMost = losses.before(year).mostAgainstAnyIncome(gains, rates);
            switch (elections.netCapitalLosses()) {
                case Claim.Given(var given) -> {
                    carriedInClaim = given.min(carriedLosses);
                    // Left out beside it, as s. 111(3)(b)(ii) orders the years: nil while the claim leaves the
                    // preceding years' balances unclaimed, all of it where the claim takes a later year's, else what
                    // the room the claim leaves takes.
                    Money roomLeft = given.isLessThan(earlierMost)
                            ? Money.ZERO
                            : given.isGreaterThan(earlierMost) ? ownLoss : room.minus(carriedInClaim);
                    yearsLossClaimed = ownGiven != null ? ownGiven : yearsLossLeftOut(income, ownLoss, roomLeft);
                }
                case Claim.LeftOut _ -> {
                    Money earlierClaim = ownGiven != null && ownGiven.isPositive()
                            ? earlierMost
                            : mostTheYearCanUse(income, earlierMost).min(room);
                    yearsLossClaimed =
                            ownGiven != null ? ownGiven : yearsLossLeftOut(income, ownLoss, room.minus(earlierClaim));
                    Money laterClaim = yearsLossClaimed.equals(ownLoss)
                            ? mostTheYearCanUse(
                                            income,
                                            carriedLosses.minus(earlierMost).atLeastZero())
                                    .min(room.minus(earlierClaim)
                                            .minus(yearsLossClaimed)
                                            .atLeastZero())
                            : Money.ZERO;
                    carriedInClaim = earlierClaim.plus(laterClaim);
                }
            }
        } else {
            yearsLossClaimed = Money.ZERO;
            carriedInClaim = switch (elections.netCapitalLosses()) {
                case Claim.Given(var given) -> given.min(carriedLosses);
                case Claim.LeftOut _ ->
                    mostTheYearCanUse(income, carriedLosses)
                            .min(room)
                            .min(mostAgainstGains(againstAnyIncome, room, losses, gains, otherIncome, rates));
            };
        }
        NetCapitalLosses.Applied<Year> applied;
        Money carriedInDeduction;
        if (againstAnyIncome) {
            applied = losses.applyAgainstAnyIncome(carriedInClaim, gains, rates);
            carriedInDeduction = carriedInClaim;
        } else if (otherIncome.isPositive()) {
            var againstOtherIncome = losses.applyAgainstOtherIncome(carriedInClaim, gains, otherIncome, rates);
            applied = againstOtherIncome.applied();
            carriedInDeduction = againstOtherIncome.againstGains().plus(againstOtherIncome.againstOtherIncome());
        } else {
            applied = losses.apply(carriedInClaim, rates);
            carriedInDeduction = carriedInClaim.min(gains);
        }
        Money lossDeduction = carriedInDeduction.plus(yearsLossClaimed);
        Money lossTaken = lossDeduction.min(room);
        Money yearsNonCapitalLoss = net.yearsNonCapitalLoss()
                .plus(supplementsDeduction.minus(supplementsTaken))
                .plus(treatyExemptDeduction.minus(treatyExemptTaken))
                .plus(lossDeduction.minus(lossDeduction.min(roomBeforeH)));
        // Non-capital losses of other years come off what's left (s. 111(1)(a)), where no claim is given all that it
        // takes. A given claim is deducted whole, up to the pool: (a) has no income limit, s. 111(3)(a)(i) uses up what
        // is deducted, and s. 111(8) E(b) leaves it out of the year's loss, so what passes the income saves nothing.
        Money nonCapitalRoom = room.minus(lossTaken);
        // Only the balances not expired before the year are deductible (s. 111(1)(a): the 20 years before it).
        Money nonCapitalPool = Money.sum(NonCapitalLosses.claimable(year, taxableDeductions.nonCapitalLosses())
                .values());
        Money nonCapitalLossDeduction = switch (elections.nonCapitalLosses()) {
            case Claim.Given(var given) -> given.min(nonCapitalPool);
            case Claim.LeftOut _ -> mostTheYearCanUse(income, nonCapitalPool).min(nonCapitalRoom);
        };
        // The claim comes off the balances, the oldest first (s. 111(3)(a)(i), (b)(i)); what's left of one 20 years old
        // expires at the year's end; the year's own loss joins them.
        var nonCapitalCarried =
                NonCapitalLosses.afterClaim(year, taxableDeductions.nonCapitalLosses(), nonCapitalLossDeduction);
        Money nonCapitalLossTaken = nonCapitalLossDeduction.min(nonCapitalRoom);
        // The residency deduction claimed, at most a share of net income (s. 110.7(1)(b)).
        Money northernResidentsDeduction = taxableDeductions
                .northernResidents()
                .min(netIncome
                        .atLeastZero()
                        .times(federal.getNorthernResidentsIncomeRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .min(nonCapitalRoom.minus(nonCapitalLossTaken));
        Money netCapitalLossForYear = net.yearsNetCapitalLoss().minus(yearsLossClaimed);
        Money netCapitalCarryBackLimit = netCapitalLossForYear;
        Money nonCapitalCarryBackLimit = yearsNonCapitalLoss;
        if (net.withoutEstateLosses() != null) {
            var limits = carryBackLimits(
                    year,
                    federal,
                    income,
                    net,
                    LossClaims.builder()
                            .yearsLossClaimed(yearsLossClaimed)
                            .carriedInClaim(carriedInClaim)
                            .nonCapitalLossDeduction(nonCapitalLossDeduction)
                            .nonCapitalLossForYear(yearsNonCapitalLoss)
                            .build());
            netCapitalCarryBackLimit = limits.netCapital();
            nonCapitalCarryBackLimit = limits.nonCapital();
        }
        return T1TaxableIncome.builder()
                .supplementsDeduction(supplementsDeduction)
                .treatyExemptDeduction(treatyExemptDeduction)
                .usSocialSecurityDeduction(usSocialSecurityDeduction)
                .lossDeduction(lossDeduction)
                .netCapitalLossesClaimed(carriedInClaim)
                .netCapitalLossesApplied(applied.taken())
                .netCapitalLosses(
                        applied.left().plus(year, net.yearsNetCapitalLoss().minus(yearsLossClaimed)))
                .netCapitalLossForYear(netCapitalLossForYear)
                .nonCapitalLossDeduction(nonCapitalLossDeduction)
                .nonCapitalLossTaken(nonCapitalLossTaken)
                .nonCapitalLosses(NonCapitalLosses.plus(nonCapitalCarried.carried(), year, yearsNonCapitalLoss))
                .nonCapitalLossForYear(yearsNonCapitalLoss)
                .netCapitalLossCarryBackLimit(netCapitalCarryBackLimit)
                .nonCapitalLossCarryBackLimit(nonCapitalCarryBackLimit)
                .northernResidentsDeduction(northernResidentsDeduction)
                .taxableIncome(afterSupplements
                        .minus(lossTaken)
                        .minus(nonCapitalLossTaken)
                        .minus(northernResidentsDeduction))
                .build();
    }

    /** What the T1A's lines of each kind may total. */
    @Builder
    private record CarryBackLimits(Money netCapital, Money nonCapital) {

        static CarryBackLimits of(Money netCapital, Money nonCapital) {
            return builder().netCapital(netCapital).nonCapital(nonCapital).build();
        }
    }

    /**
     * What the T1A's lines of each kind may total where the final return takes losses the estate elects under s.
     * 164(6)(c) or (d): no more than the years before could take without them: "in computing the taxable income of the
     * deceased taxpayer for a taxation year preceding the taxpayer's last taxation year, no amount may be deducted in
     * respect of an amount referred to in paragraph (c) or (d)" (s. 164(6)(f)). The net capital lines at most the
     * year's net capital loss without the capital losses transferred (O); the non-capital lines at most the year's
     * non-capital loss worked out again without either election, its own net capital loss claim cut to its own part
     * (the claim less the part the transferred losses add to the loss: the elected part claimed first, which never
     * enlarges an earlier year's deduction), the other claims as made (docs/model/personal-tax.md, Losses the estate
     * transfers).
     */
    @Builder(toBuilder = true)
    private record LossClaims(
            Money yearsLossClaimed, Money carriedInClaim, Money nonCapitalLossDeduction, Money nonCapitalLossForYear) {

        LossClaims {
            requireNonNull(yearsLossClaimed);
            requireNonNull(carriedInClaim);
            requireNonNull(nonCapitalLossDeduction);
            requireNonNull(nonCapitalLossForYear);
        }
    }

    private static CarryBackLimits carryBackLimits(
            Year year, TaxTables.Federal federal, TaxpayerIncome income, T1NetIncome net, LossClaims claims) {
        var without = requireNonNull(net.withoutEstateLosses());
        Money ownLoss = without.yearsNetCapitalLoss();
        Money ownClaimed = claims.yearsLossClaimed()
                .minus(net.yearsNetCapitalLoss().minus(ownLoss))
                .atLeastZero();
        var base = income.withoutEstateLosses();
        var asIfNotElected = of(
                year,
                federal,
                base.withElections(base.elections().toBuilder()
                        .netCapitalLossForYear(Claim.of(ownClaimed))
                        .netCapitalLosses(Claim.of(claims.carriedInClaim()))
                        .nonCapitalLosses(Claim.of(claims.nonCapitalLossDeduction()))
                        .build()),
                without);
        Money netCapitalLossForYear = net.yearsNetCapitalLoss().minus(claims.yearsLossClaimed());
        Money nonCapitalLossForYear = claims.nonCapitalLossForYear();
        return CarryBackLimits.of(
                netCapitalLossForYear.min(ownLoss), nonCapitalLossForYear.min(asIfNotElected.nonCapitalLossForYear()));
    }

    /**
     * The most a claim left out deducts besides the room: in the year of death and the year before, any income (s.
     * 111(2)); else the gains, and with a pre-1986 capital loss balance up to {@code otherIncome} more (s. 111(1.1)).
     */
    private static Money mostAgainstGains(
            boolean againstAnyIncome,
            Money room,
            NetCapitalLosses<Year> losses,
            Money gains,
            Money otherIncome,
            NetCapitalLossBalances.InclusionRates<Year> rates) {
        if (againstAnyIncome) {
            return room;
        }
        return otherIncome.isPositive() ? losses.mostAgainstOtherIncome(gains, otherIncome, rates) : gains;
    }

    /**
     * The year's own net capital loss in the year of death or the year before, its claim left out: what the room the
     * balances carried in leave takes ({@code roomLeft}), the rest the T1A's.
     */
    private static Money yearsLossLeftOut(TaxpayerIncome income, Money loss, Money roomLeft) {
        if (loss.isPositive()) {
            ReturnRules.require(income.rules(), ReturnRules.LOSSES);
        }
        return loss.min(roomLeft.atLeastZero());
    }

    /**
     * A pool the return leaves its claim of out, by {@link PersonalTaxPolicy.LossesClaimed#MOST_THE_YEAR_CAN_USE}: all
     * of it, the year's room taking it down.
     */
    private static Money mostTheYearCanUse(TaxpayerIncome income, Money pool) {
        if (pool.isPositive()) {
            ReturnRules.require(income.rules(), ReturnRules.LOSSES);
        }
        return pool;
    }
}
