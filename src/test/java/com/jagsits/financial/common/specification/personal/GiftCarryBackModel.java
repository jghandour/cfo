package com.jagsits.financial.common.specification.personal;

import com.jagsits.financial.common.specification.personal.LossCarryBackModel.CarriedOn;
import com.jagsits.financial.common.specification.personal.LossCarryBackModel.Household;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * A final return's gifts carried back to the year before, reassessed for them, worked from the law independently of the
 * engine: beside {@link LossCarryBackModel}, whose {@code Household}s, preceding years as last assessed and loss-year
 * reworking it shares. The year of death is {@link LossCarryBackModel.Case#lossYear()}, the year before its first
 * preceding year. Every claim is given; the model chooses nothing (the year before's line 34000 is the drawn {@code
 * giftsClaimedInYearBefore}, given to both sides: docs/testing.md, A calculator, complete, (10)).
 *
 * <p>Sources (read 2026-12-03, src/test/resources/law/ita-2026-11-29.txt; Taxation Act, 2007,
 * on-taxation-act-2026-07-01.txt; docs/model/personal-tax.md, Gifts carried back from the year of death): ITA s. 118.1(1) "total
 * charitable gifts" (c)(i)(A) (the gifts of the year and the five before, by the individual or their spouse) and (B)
 * (a gift made "by the individual in the year in which the individual dies if the particular year is the taxation year
 * that precedes" it: the individual's alone, never the spouse's), "total gifts" (a)(ii) (the limit all of the income in
 * the year of death and the year before), s. 118.1(2.1) (no gift of a year considered deducted until the gifts of
 * earlier years that can be are), s. 118.1(3) ("such amount as the individual claims"), s. 120.2(1)(b)(ii) (the
 * carryover deducted down to the s. 127.51 minimum amount), s. 120.2(3) (the year's additional tax), s. 127.51, s.
 * 127.531(c) (4/5 of the amount claimed under s. 118.1 in the basic minimum tax credit), s. 127.55(c) (s. 127.5 alone
 * off in the year of death: its s. 127.51 minimum amount still caps the carryover deducted), s. 152(6)(c) (the year
 * before reassessed for the deduction claimed); Taxation Act, 2007 s. 9(21) (Ontario's credit on the federal claim).
 *
 * <p>Facts the law asks that the request can't express: who made a pooled gift of the year of death and when (given:
 * {@code giftsMadeByThem}, the caller's to say each was made by the day of death); interest on the reassessed year (s.
 * 161(7)(a)(iv), 164(5)(d)), not a figure here.
 *
 * <p>Conventions the law leaves to the claimants (Reading 7): of the year of death's gifts the returns of that year
 * leave unclaimed, the deceased's {@code ownGifts} go back first, then the pooled ones they made; of the pool's, those
 * they made before the spouse's. Their graduated rate estate's gifts ({@code estateGifts}, (c)(i)(C) with s.
 * 118.1(5.1)) come after them: made when the estate transfers them (s. 118.1(5)(b)), after the year's gifts, which s.
 * 118.1(2.1) takes first (one made in the year of death has no order among the year's: the engine's convention, the
 * same). The year of death's returns are filed first and their claims held; the year before's
 * rise takes what they leave.
 */
public final class GiftCarryBackModel {

    /** The year before's line 34000 as reassessed, on the year of death's person. */
    public static final String GIFTS_CLAIMED_IN_YEAR_BEFORE = "giftsClaimedInYearBefore";

    /** The pooled gifts of the year the person made. */
    public static final String GIFTS_MADE_BY_THEM = "giftsMadeByThem";

    private GiftCarryBackModel() {}

    /**
     * The gift fields refused on the year of death's people, each {@code people[<i>].<field>} ({@code yearBefore} the
     * year before as last assessed, a death in the year marked on it, if filed): {@code giftsClaimedInYearBefore} on a
     * person not dying in the year, on one who didn't file the year before, below that year's line 34000 as last
     * assessed (s. 152(6)(c) reassesses for a deduction claimed, a lower one being a request under s. 152(4)), taken
     * to line 9's limit above it with no gifts of the year of death (nothing "in respect of a gift made in a
     * subsequent taxation year"), taken to line 9's limit above it within the earlier gifts it takes first (s.
     * 118.1(2.1): none of the year of death's goes back), or past the gifts the year before may claim (its own as last
     * assessed, s. 118.1(1)(c)(i)(A), and the person's own and pooled ones of the year of death, (B)); {@code
     * giftsMadeByThem} positive on a person not dying in the year, or where the people's together pass the household's
     * gifts of the year (a gift is one person's: "by the individual").
     */
    static List<String> refusalsAsGiven(Household lossYear, @Nullable Household yearBefore) {
        var refused = new ArrayList<String>();
        var returns = lossYear.returns();
        BigDecimal donations =
                lossYear.people().stream().map(PersonalTaxCase::donations).reduce(BigDecimal.ZERO, BigDecimal::add);
        // A pooled gift is made by one person ("by the individual", s. 118.1(1) "total charitable gifts" (c)(i)(B)):
        // what the people say they made together is within the household's gifts, each one's refused past them.
        // Only the dying people's count: a survivor's is refused on its own (docs/testing.md, Reference models: a total
        // held to a limit counts only the claims no other rule refuses).
        BigDecimal made = BigDecimal.ZERO;
        for (int i = 0; i < returns.size(); i++) {
            if (returns.get(i).dateOfDeath() != null) {
                made = made.add(lossYear.people().get(i).giftsMadeByThem());
            }
        }
        for (int i = 0; i < returns.size(); i++) {
            PersonalTaxCase facts = lossYear.people().get(i);
            boolean dies = returns.get(i).dateOfDeath() != null;
            String prefix = "people[" + i + "].";
            BigDecimal theirs = facts.giftsMadeByThem();
            if (theirs.signum() > 0 && (!dies || made.compareTo(donations) > 0)) {
                refused.add(prefix + GIFTS_MADE_BY_THEM);
            }
            BigDecimal claim = facts.giftsClaimedInYearBefore();
            if (claim == null) {
                continue;
            }
            if (!dies || yearBefore == null || i >= yearBefore.people().size()) {
                refused.add(prefix + GIFTS_CLAIMED_IN_YEAR_BEFORE);
                continue;
            }
            BigDecimal assessed =
                    FederalTaxModel.giftsClaimed(yearBefore.returns().get(i));
            // s. 152(6)(c) reassesses for a deduction "in respect of a gift made in a subsequent taxation year": with
            // none of the year of death's, a raised claim has nothing to carry back. Reading: raised is the claim taken
            // to line 9's limit ("total gifts" (a)(ii)) past the line as assessed; one the limit brings to that line
            // changes no deduction, so is neither carried back nor asked under s. 152(4).
            boolean noGifts = facts.ownGifts().signum() == 0
                    && theirs.signum() == 0
                    && facts.estateGifts().signum() == 0;
            BigDecimal limited =
                    claim.min(FederalTaxModel.giftsLimit(yearBefore.returns().get(i)));
            if (claim.compareTo(assessed) < 0
                    || (noGifts && limited.compareTo(assessed) > 0)
                    || claim.compareTo(grossPool(lossYear, yearBefore, i).max(assessed)) > 0) {
                refused.add(prefix + GIFTS_CLAIMED_IN_YEAR_BEFORE);
            }
        }
        // Past what the year before may take: earlier gifts no one's return claims, and the person's gifts of the year
        // of death, the year of death's claims of them cut (Reading 3: no gift deducted twice).
        if (yearBefore != null) {
            var shortfalls = new ArrayList<BigDecimal>();
            var ofTheYear = new ArrayList<BigDecimal>();
            for (int i = 0; i < returns.size(); i++) {
                shortfalls.add(BigDecimal.ZERO);
                ofTheYear.add(BigDecimal.ZERO);
            }
            // A claim refused above is no claim: it takes nothing another's needs (NotGiven).
            var people = new ArrayList<PersonalTaxCase>();
            for (int i = 0; i < returns.size(); i++) {
                PersonalTaxCase p = lossYear.people().get(i);
                people.add(
                        refused.contains("people[" + i + "]." + GIFTS_CLAIMED_IN_YEAR_BEFORE)
                                ? p.toBuilder().giftsClaimedInYearBefore(null).build()
                                : p);
            }
            carriedBack(yearBefore, lossYear.withPeople(people), shortfalls, ofTheYear);
            for (int i = 0; i < returns.size(); i++) {
                String field = "people[" + i + "]." + GIFTS_CLAIMED_IN_YEAR_BEFORE;
                BigDecimal claim = people.get(i).giftsClaimedInYearBefore();
                // s. 118.1(2.1): a rise takes the earlier gifts first, so one within them carries none of the year of
                // death's back, and s. 152(6)(c) reassesses only "in respect of a gift made in a subsequent taxation
                // year" (claiming earlier gifts is a request under s. 152(4)). Reading: the rise is the claim taken to
                // line 9's limit ("total gifts" (a)(ii), as carriedBack takes it) past the line as assessed; where the
                // limit leaves none, the deduction is as assessed, neither carried back nor asked under s. 152(4).
                PersonalTaxCase before = yearBefore.returns().get(i);
                boolean earlierAlone = claim != null
                        && claim.min(FederalTaxModel.giftsLimit(before)).compareTo(FederalTaxModel.giftsClaimed(before))
                                > 0
                        && ofTheYear.get(i).signum() == 0;
                if ((shortfalls.get(i).signum() > 0 || earlierAlone) && !refused.contains(field)) {
                    refused.add(field);
                }
            }
        }
        return refused;
    }

    /** Person {@code i}'s return of the year before as last assessed (their death in the year marked), if filed. */
    private static @Nullable PersonalTaxCase yearBeforeReturn(LossCarryBackModel.Case c, int i) {
        Household yearBefore = LossCarryBackModel.precedingYear(c, 0);
        if (yearBefore == null || i >= yearBefore.people().size()) {
            return null;
        }
        return LossCarryBackModel.asFiled(c, yearBefore).returns().get(i);
    }

    /** Person {@code i}'s line 34000 of the year before as last assessed, if they filed it. */
    public static @Nullable BigDecimal claimedAsAssessed(LossCarryBackModel.Case c, int i) {
        PersonalTaxCase r = yearBeforeReturn(c, i);
        return r == null ? null : FederalTaxModel.giftsClaimed(r);
    }

    /** Person {@code i}'s line 9 limit of the year before, if they filed it. */
    public static @Nullable BigDecimal limitOfTheYearBefore(LossCarryBackModel.Case c, int i) {
        PersonalTaxCase r = yearBeforeReturn(c, i);
        return r == null ? null : FederalTaxModel.giftsLimit(r);
    }

    /**
     * The least claim of the year before (as last assessed) whose credit takes all the regular federal tax its other
     * credits leave, to its limit, gifts aside: what the year's tax can use. For the generator's draws.
     */
    public static @Nullable BigDecimal usedByTheYearBefore(LossCarryBackModel.Case c, int i) {
        PersonalTaxCase r = yearBeforeReturn(c, i);
        if (r == null) {
            return null;
        }
        BigDecimal limit = FederalTaxModel.giftsLimit(r);
        return FederalTaxModel.giftsClaimed(
                r.toBuilder().giftsClaim(null).ownGifts(r.ownGifts().add(limit)).build());
    }

    /** {@link #grossPool} for person {@code i} of the case, if they filed the year before. */
    public static @Nullable BigDecimal mayClaim(LossCarryBackModel.Case c, int i) {
        Household yearBefore = LossCarryBackModel.precedingYear(c, 0);
        if (yearBefore == null || i >= yearBefore.people().size()) {
            return null;
        }
        return grossPool(c.lossYear(), LossCarryBackModel.asFiled(c, yearBefore), i);
    }

    /**
     * The gifts the year before may claim as the refusal reads them: person {@code i}'s own gifts there and the
     * household's, the year's and the five before's (s. 118.1(1)(c)(i)(A)), less what the other's claims as assessed
     * there took of the household's (deducted in computing "any individual's tax", held), with their own and pooled
     * gifts of the year of death ((B)). The other's draw is read as {@link #left} reads the claims as assessed: the
     * second's claim past their own and their estate's takes the household's first, then the first's past their own,
     * then the second's of what's left before their estate's (a gift counts "to the extent it is not otherwise
     * included in determining an amount that is deducted": each claim as assessed rests on gifts no other claim
     * takes where the gifts allow it; the estate's gifts last within a return's claim, docs/model/personal-tax.md).
     * Reading: another's claim past their own, their estate's and the household's takes none of the person's own nor
     * of the year of death's. Their return of the year before reaches gifts "in the particular year or any of the five
     * preceding" alone ((A)); a gift of the year of death reaches the year before through (B), the dying person's
     * alone.
     */
    static BigDecimal grossPool(Household lossYear, Household yearBefore, int i) {
        var people = yearBefore.people();
        var returns = yearBefore.returns();
        BigDecimal household = BigDecimal.ZERO;
        for (PersonalTaxCase p : people) {
            household = household.add(PersonalTaxModel.poolAvailableGifts(p));
        }
        BigDecimal others = BigDecimal.ZERO;
        if (people.size() > 1) {
            BigDecimal firstPast = pastOwnGifts(returns.get(0));
            BigDecimal secondPast = pastOwnGifts(returns.get(1));
            BigDecimal firstTakes = firstPast.min(household
                    .subtract(secondPast
                            .subtract(PersonalTaxModel.estateGifts(returns.get(1)))
                            .max(BigDecimal.ZERO))
                    .max(BigDecimal.ZERO));
            others = i == 0 ? secondPast.min(household.subtract(firstTakes)) : firstTakes;
        }
        PersonalTaxCase facts = lossYear.people().get(i);
        return PersonalTaxModel.ownAvailableGifts(people.get(i))
                .add(household.subtract(others).max(BigDecimal.ZERO))
                .add(facts.ownGifts())
                .add(facts.giftsMadeByThem())
                .add(facts.estateGifts());
    }

    /**
     * A return's claims of the year before as assessed past its own gifts there, their estate's aside. Read from the
     * return, as the second's estate's gifts are: a couple's people carry no death (the household marks it on the
     * returns), so their estate's gifts there would read nil.
     */
    private static BigDecimal pastOwnGifts(PersonalTaxCase r) {
        return claimedOnTheReturns(r)
                .subtract(PersonalTaxModel.ownAvailableGifts(r).subtract(PersonalTaxModel.estateGifts(r)))
                .max(BigDecimal.ZERO);
    }

    /**
     * The carry-back on the year before as the losses leave it ({@code yearBefore}, the year of death's household as
     * they leave it {@code lossYear}): each person dying in the year with a {@code giftsClaimedInYearBefore}, in the
     * household's order, has the year before's line 34000 raised to it (taken to line 9's limit, all of the income,
     * "total gifts" (a)(ii)) by the gifts the year before may still claim, oldest first (s. 118.1(2.1)): its own and
     * the household's earlier gifts the year of death's returns can't reach (five years before the year before) or
     * didn't claim (what the year before leaves of a year, less what the year of death claimed of it: those are "so
     * considered" there, s. 118.1(2.1); the year of death's carry-in taken down by the rest, none below nil), then the person's own gifts of the year of death the returns left, then the pooled ones they made.
     * Past what's left to claim, the person's gifts of the year of death its returns claimed go back too (own first,
     * then pooled ones made), and its claims are cut to its pool as left (Reading 3; a gift deducted once, s. 118.1(1)
     * "to the extent it is not otherwise included in determining an amount that is deducted ... for any taxation
     * year"): the dying person's first, then the others', each's final return before its separate return. Earlier
     * gifts the year of death claimed stay with it (s. 118.1(2.1), Reading 4). A claim past all of that is refused
     * ({@link #refusalsAsGiven}), never filed past it. Every other claim in the year before stays as last assessed. None where nothing rises.
     */
    static @Nullable Back carriedBack(Household yearBefore, Household lossYear) {
        var shortfalls = new ArrayList<BigDecimal>();
        var ofTheYear = new ArrayList<BigDecimal>();
        for (int i = 0; i < lossYear.people().size(); i++) {
            shortfalls.add(BigDecimal.ZERO);
            ofTheYear.add(BigDecimal.ZERO);
        }
        return carriedBack(yearBefore, lossYear, shortfalls, ofTheYear);
    }

    /**
     * {@link #carriedBack}, each person's claim past what the year before may take set in {@code shortfalls}, and what
     * it took of the year of death's gifts, left or claimed, in {@code ofTheYear} (by place).
     */
    private static @Nullable Back carriedBack(
            Household yearBefore, Household lossYear, List<BigDecimal> shortfalls, List<BigDecimal> ofTheYear) {
        int y = yearBefore.year();
        int death = lossYear.year();
        var yLeft = left(yearBefore, true);
        var lLeft = left(lossYear, true);
        var lGross = left(lossYear, false);
        var finalClaims = new ArrayList<@Nullable BigDecimal>(List.of());
        var separateClaims = new ArrayList<@Nullable BigDecimal>(List.of());
        for (int i = 0; i < lossYear.people().size(); i++) {
            finalClaims.add(null);
            separateClaims.add(null);
        }
        var people = new ArrayList<>(yearBefore.people());
        var claims = new ArrayList<@Nullable BigDecimal>();
        for (int i = 0; i < people.size(); i++) {
            claims.add(null);
        }
        Map<Integer, BigDecimal> poolTaken = new TreeMap<>();
        var ownTaken = new ArrayList<Map<Integer, BigDecimal>>(List.of(new TreeMap<>(), new TreeMap<>()));
        var currentOwn = new ArrayList<BigDecimal>(List.of(BigDecimal.ZERO, BigDecimal.ZERO));
        var currentEstate = new ArrayList<BigDecimal>(List.of(BigDecimal.ZERO, BigDecimal.ZERO));
        BigDecimal currentPool = BigDecimal.ZERO;
        var current = Current.of(lossYear, lLeft);
        var ownCuts = new ArrayList<BigDecimal>();
        for (int i = 0; i < lossYear.people().size(); i++) {
            ownCuts.add(BigDecimal.ZERO);
        }
        var poolCuts = new java.util.LinkedHashSet<Integer>();
        BigDecimal poolCut = BigDecimal.ZERO;
        boolean rises = false;
        for (int d = 0; d < lossYear.people().size() && d < people.size(); d++) {
            PersonalTaxCase facts = lossYear.people().get(d);
            BigDecimal given = facts.giftsClaimedInYearBefore();
            PersonalTaxCase before = yearBefore.returns().get(d);
            // One who died the year before has no year before to carry back to (refused, as given).
            if (given == null || lossYear.returns().get(d).dateOfDeath() == null || before.dateOfDeath() != null) {
                continue;
            }
            BigDecimal base = FederalTaxModel.giftsClaimed(before);
            BigDecimal rise =
                    given.min(FederalTaxModel.giftsLimit(before)).subtract(base).max(BigDecimal.ZERO);
            BigDecimal taken = BigDecimal.ZERO;
            for (int k = y - 5; k <= y && rise.signum() > 0; k++) {
                boolean reached = k >= death - 5;
                // What the year of death claimed of the year's gifts is "so considered" there: not left.
                BigDecimal own = yLeft.own(d, k);
                if (reached) {
                    own = own.subtract(lGross.own(d, k).subtract(lLeft.own(d, k)))
                            .max(BigDecimal.ZERO);
                }
                BigDecimal t = rise.min(own);
                yLeft.take(d, k, t);
                if (reached) {
                    BigDecimal carried = t.min(lLeft.own(d, k));
                    lLeft.take(d, k, carried);
                    lGross.take(d, k, carried);
                    // Only what came out of the year of death's carry-in: an earlier gift the year of death doesn't
                    // carry in was never in its carry-in, so none of it leaves (s. 118.1(1) "total charitable
                    // gifts"; Reading 4).
                    ownTaken.get(d).merge(k, carried, BigDecimal::add);
                }
                rise = rise.subtract(t);
                taken = taken.add(t);
                BigDecimal pool = yLeft.pool(k);
                if (reached) {
                    pool = pool.subtract(lGross.pool(k).subtract(lLeft.pool(k))).max(BigDecimal.ZERO);
                }
                t = rise.min(pool);
                yLeft.takePool(k, t);
                if (reached) {
                    BigDecimal carried = t.min(lLeft.pool(k));
                    lLeft.takePool(k, carried);
                    lGross.takePool(k, carried);
                    poolTaken.merge(k, carried, BigDecimal::add);
                }
                rise = rise.subtract(t);
                taken = taken.add(t);
            }
            // Reading 7: of the year of death's, the person's own first, then the pooled ones they made.
            BigDecimal own = rise.min(current.ownLeft().get(d));
            current.ownLeft().set(d, current.ownLeft().get(d).subtract(own));
            currentOwn.set(d, currentOwn.get(d).add(own));
            rise = rise.subtract(own);
            taken = taken.add(own);
            BigDecimal made = rise.min(current.madeLeft().get(d));
            current.madeLeft().set(d, current.madeLeft().get(d).subtract(made));
            currentPool = currentPool.add(made);
            rise = rise.subtract(made);
            taken = taken.add(made);
            // Then their estate's, made after the year's gifts (s. 118.1(5)(b), (2.1); (c)(i)(C)).
            BigDecimal estate = rise.min(current.estateLeft().get(d));
            current.estateLeft().set(d, current.estateLeft().get(d).subtract(estate));
            currentEstate.set(d, currentEstate.get(d).add(estate));
            rise = rise.subtract(estate);
            taken = taken.add(estate);
            // Past what's left: the gifts the year of death claimed, in the same order, its claims then cut.
            BigDecimal cut = BigDecimal.ZERO;
            // Earlier gifts the year of death claimed are "so considered" there (s. 118.1(2.1)): the year before's
            // raise
            // never takes them (Reading 4); only the year of death's own gifts its returns claimed go back, cut.
            BigDecimal ownClaimed = rise.min(current.ownClaimed().get(d));
            current.ownClaimed().set(d, current.ownClaimed().get(d).subtract(ownClaimed));
            currentOwn.set(d, currentOwn.get(d).add(ownClaimed));
            rise = rise.subtract(ownClaimed);
            cut = cut.add(ownClaimed);
            ownCuts.set(d, ownCuts.get(d).add(ownClaimed));
            BigDecimal madeClaimed = rise.min(current.madeClaimed().get(d));
            current.madeClaimed().set(d, current.madeClaimed().get(d).subtract(madeClaimed));
            currentPool = currentPool.add(madeClaimed);
            rise = rise.subtract(madeClaimed);
            cut = cut.add(madeClaimed);
            poolCuts.add(d);
            poolCut = poolCut.add(madeClaimed);
            BigDecimal estateClaimed = rise.min(current.estateClaimed().get(d));
            current.estateClaimed().set(d, current.estateClaimed().get(d).subtract(estateClaimed));
            currentEstate.set(d, currentEstate.get(d).add(estateClaimed));
            rise = rise.subtract(estateClaimed);
            cut = cut.add(estateClaimed);
            ownCuts.set(d, ownCuts.get(d).add(estateClaimed));
            taken = taken.add(cut);
            // Past what it may take, refused ({@link #refusalsAsGiven}); never filed past it.
            shortfalls.set(d, rise);
            ofTheYear.set(d, own.add(made).add(estate).add(cut));
            if (taken.signum() > 0) {
                rises = true;
                claims.set(d, base.add(taken));
            }
        }
        if (!rises) {
            return null;
        }
        cutClaims(lossYear, ownCuts, poolCuts, poolCut, current.poolClaimed(), finalClaims, separateClaims);
        var returns = yearBefore.returns();
        for (int i = 0; i < people.size(); i++) {
            PersonalTaxCase p = people.get(i);
            BigDecimal claim = claims.get(i);
            if (claim != null) {
                people.set(i, p.toBuilder().giftsClaim(claim).build());
            } else {
                people.set(i, withGiftsHeld(p, returns.get(i)));
            }
        }
        Household after = yearBefore.withPeople(people);
        // What the year carries on changes by the minimum tax it now carries (s. 120.2(3)) and by the gifts of the
        // years the year of death reaches that went back out of its carry-in; the gifts of five years before the year
        // before had expired.
        CarriedOn diff = CarriedOn.of(after).minus(CarriedOn.of(yearBefore));
        var ownChange = new ArrayList<Map<Integer, BigDecimal>>();
        for (var taken : ownTaken) {
            ownChange.add(negated(taken));
        }
        CarriedOn change = new CarriedOn(
                negated(poolTaken), ownChange, diff.minimumTax(), diff.tuition(), diff.provincialTuition());
        return new Back(
                after,
                change,
                List.copyOf(currentOwn),
                currentPool,
                List.copyOf(currentEstate),
                finalClaims,
                separateClaims,
                List.copyOf(ofTheYear));
    }

    /**
     * {@code p} with each claim of gifts their request leaves out held as last assessed, the line {@code assessed},
     * their return of the year, deducted: line 34000, and with salary owed at death on an elected separate return (s.
     * 70(2)) whose split the request gives, the final return's and the separate return's. The two returns' listed
     * lines left out stay left out, filled again within s. 118.93's total as reassessed (docs/model/personal-tax.md,
     * Separate return readings on reassessment, (i)).
     */
    private static PersonalTaxCase withGiftsHeld(PersonalTaxCase p, PersonalTaxCase assessed) {
        boolean finalLeftOut = FederalTaxModel.explicitGiftsClaim(p) == null;
        if (!separateReturn(p)) {
            return finalLeftOut
                    ? p.toBuilder()
                            .giftsClaim(FederalTaxModel.giftsClaimed(assessed))
                            .build()
                    : p;
        }
        var fc = p.finalReturnClaims();
        var rc = p.rightsOrThingsClaims();
        if (!Boolean.TRUE.equals(p.electsRightsOrThings()) || (fc == null && rc == null)) {
            return p;
        }
        var none = PersonalTaxCase.SeparateReturnClaims.builder().build();
        PersonalTaxCase finalReturn = RightsOrThingsModel.finalReturn(assessed);
        var held = p.toBuilder();
        if (finalLeftOut) {
            held.finalReturnClaims((fc == null ? none : fc)
                    .toBuilder()
                            .giftsClaimed(FederalTaxModel.giftsClaimed(finalReturn))
                            .build());
        }
        if (rc == null || rc.giftsClaimed() == null) {
            held.rightsOrThingsClaims((rc == null ? none : rc)
                    .toBuilder()
                            .giftsClaimed(RightsOrThingsModel.separateGiftsClaimed(assessed, finalReturn))
                            .build());
        }
        return held.build();
    }

    /**
     * The year of death's claims cut to its pool as left (Reading 3): each dying person's by the own gifts of theirs
     * that went back ({@code ownCuts}), and the household's by the pooled ones that did ({@code poolCut}): only the
     * claims that took the year's pool, each by no more of it than it took ({@code poolClaimed}; a gift is cut only
     * from the claim that included it, s. 118.1(1) "to the extent it is not otherwise included in determining an amount
     * that is deducted"), those of the people whose gifts went back first ({@code first}), then the others'; each
     * person's final return's line 34000 first, then the separate return's.
     */
    private static void cutClaims(
            Household lossYear,
            List<BigDecimal> ownCuts,
            java.util.Set<Integer> first,
            BigDecimal poolCut,
            List<BigDecimal> poolClaimed,
            List<@Nullable BigDecimal> finalClaims,
            List<@Nullable BigDecimal> separateClaims) {
        var returns = lossYear.returns();
        var onFinal = new ArrayList<BigDecimal>();
        var onSeparate = new ArrayList<BigDecimal>();
        for (var r : returns) {
            BigDecimal f = LossCarryBackModel.giftsClaimed(r);
            onFinal.add(f);
            onSeparate.add(claimedOnTheReturns(r).subtract(f));
        }
        var order = new ArrayList<>(first);
        for (int i = 0; i < returns.size(); i++) {
            if (!order.contains(i)) {
                order.add(i);
            }
        }
        BigDecimal pool = poolCut;
        for (int i : order) {
            BigDecimal cut = ownCuts.get(i);
            BigDecimal room =
                    onFinal.get(i).add(onSeparate.get(i)).subtract(cut).max(BigDecimal.ZERO);
            BigDecimal fromPool = pool.min(room).min(poolClaimed.get(i));
            pool = pool.subtract(fromPool);
            cut = cut.add(fromPool);
            if (cut.signum() == 0) {
                continue;
            }
            BigDecimal fromFinal = cut.min(onFinal.get(i));
            finalClaims.set(i, onFinal.get(i).subtract(fromFinal));
            separateClaims.set(
                    i, onSeparate.get(i).subtract(cut.subtract(fromFinal)).max(BigDecimal.ZERO));
        }
    }

    /**
     * The carry-back's year before as reassessed, its claims alone ({@code after}; with the gifts they took, {@link
     * #withTheGiftsItTook}), the change in what it carries into the year of death
     * ({@code change}), the year of death's own gifts that went back: each person's own ({@code own}, by their place)
     * and the pooled ones ({@code pool}); and, by place, the year of death's claims cut where the year before's took
     * gifts they had claimed: the final return's line 34000 ({@code finalClaims}) and the separate return's ({@code
     * separateClaims}), none where not cut; and what each one's claim of the year before took of the year of death's
     * gifts, left or claimed ({@code ofTheYear}, by place).
     */
    record Back(
            Household after,
            CarriedOn change,
            List<BigDecimal> own,
            BigDecimal pool,
            List<BigDecimal> estate,
            List<@Nullable BigDecimal> finalClaims,
            List<@Nullable BigDecimal> separateClaims,
            List<BigDecimal> ofTheYear) {

        /**
         * The year before as reassessed, its tax and its refusals worked on it: each one's own gifts with the year of
         * death's their claim took (s. 118.1(1) "total charitable gifts" (c)(i)(B): theirs in the year before), so a
         * claim raised takes of the household's gifts only what it takes past them, and the other spouse's returns,
         * which split the household's gifts with it (a deceased's two returns' s. 118.93 total among them), keep the
         * household's gifts their claims as assessed deducted ("to the extent it is not otherwise included in
         * determining an amount that is deducted ... for any taxation year"; the 100-case run's try 81, seed
         * -5724670361104974372: read on {@code after}, the raised claim past its own gifts drew the household's from
         * the deceased spouse's returns, and their pension and disability amounts, filled within s. 118.93's total,
         * fell with them); and each claim at what its return deducts (Schedule 9 line 34000, s. 118.1(3) "there may
         * be deducted": to line 9's limit), the part of a claim past the limit having deducted none of the gifts it
         * names, which the raise may then take (as {@link #carriedBack} reads what the year leaves; the 6,000-case
         * run's try 3274, seed 1111: the other's claim past their limit named the household's gifts the raise took).
         * {@code after} carries the claims alone, for what the year carries on ({@link #carriedBack}'s change).
         */
        Household withTheGiftsItTook() {
            var people = new ArrayList<PersonalTaxCase>();
            for (int i = 0; i < after.people().size(); i++) {
                PersonalTaxCase p = after.people().get(i);
                people.add(
                        i < ofTheYear.size()
                                ? p.toBuilder()
                                        .ownGifts(p.ownGifts().add(ofTheYear.get(i)))
                                        .build()
                                : p);
            }
            var returns = after.withPeople(people).returns();
            for (int i = 0; i < people.size(); i++) {
                PersonalTaxCase p = people.get(i);
                BigDecimal deducted = LossCarryBackModel.giftsClaimed(returns.get(i));
                var fc = p.finalReturnClaims();
                if (fc != null && fc.giftsClaimed() != null) {
                    if (fc.giftsClaimed().compareTo(deducted) > 0) {
                        people.set(
                                i,
                                p.toBuilder()
                                        .finalReturnClaims(fc.toBuilder()
                                                .giftsClaimed(deducted)
                                                .build())
                                        .build());
                    }
                } else if (p.giftsClaim() != null && p.giftsClaim().compareTo(deducted) > 0) {
                    people.set(i, p.toBuilder().giftsClaim(deducted).build());
                }
            }
            return after.withPeople(people);
        }

        /**
         * The year of death with its gifts of the year less what went back (its carry-ins are {@code change}'s), its
         * claims cut to its pool as left.
         */
        Household into(Household lossYear) {
            var people = new ArrayList<PersonalTaxCase>();
            BigDecimal pool = this.pool;
            for (int i = 0; i < lossYear.people().size(); i++) {
                PersonalTaxCase p = lossYear.people().get(i);
                BigDecimal fromPool = pool.min(p.donations());
                pool = pool.subtract(fromPool);
                var b = p.toBuilder()
                        .ownGifts(p.ownGifts().subtract(i < own.size() ? own.get(i) : BigDecimal.ZERO))
                        .estateGifts(p.estateGifts().subtract(i < estate.size() ? estate.get(i) : BigDecimal.ZERO))
                        .donations(p.donations().subtract(fromPool));
                BigDecimal onFinal = i < finalClaims.size() ? finalClaims.get(i) : null;
                if (onFinal != null) {
                    var fc = p.finalReturnClaims();
                    if (fc != null && fc.giftsClaimed() != null) {
                        b.finalReturnClaims(fc.toBuilder().giftsClaimed(onFinal).build());
                    } else {
                        b.giftsClaim(onFinal);
                    }
                }
                BigDecimal onSeparate = i < separateClaims.size() ? separateClaims.get(i) : null;
                var rc = p.rightsOrThingsClaims();
                if (onSeparate != null && rc != null && rc.giftsClaimed() != null) {
                    b.rightsOrThingsClaims(
                            rc.toBuilder().giftsClaimed(onSeparate).build());
                }
                people.add(b.build());
            }
            return lossYear.withPeople(people);
        }
    }

    /**
     * The year of death's own gifts as its returns' claims leave them (Reading 7: which of the year's receipts the
     * returns claim is the claimants' choice; what goes back is the deceased's own first, then the pooled ones they
     * made): each claim, past the earlier years' gifts it takes first (s. 118.1(2.1)), takes the year's pooled gifts
     * no one dying made first, then the ones they made, a dying person's own last; a survivor's their own first. By
     * place: the own gifts left unclaimed and claimed, the pooled ones each made, left and claimed, and what each
     * claim took of the pool ({@code poolClaimed}).
     */
    private record Current(
            List<BigDecimal> ownLeft,
            List<BigDecimal> ownClaimed,
            List<BigDecimal> madeLeft,
            List<BigDecimal> madeClaimed,
            List<BigDecimal> estateLeft,
            List<BigDecimal> estateClaimed,
            List<BigDecimal> poolClaimed) {

        static Current of(Household lossYear, Left left) {
            var people = lossYear.people();
            var returns = lossYear.returns();
            int n = people.size();
            BigDecimal pool = BigDecimal.ZERO;
            BigDecimal made = BigDecimal.ZERO;
            for (int i = 0; i < n; i++) {
                pool = pool.add(people.get(i).donations());
                if (returns.get(i).dateOfDeath() != null) {
                    made = made.add(people.get(i).giftsMadeByThem());
                }
            }
            BigDecimal available = pool;
            var ownUsed = new ArrayList<BigDecimal>();
            var poolUsed = new ArrayList<BigDecimal>();
            var estateUsed = new ArrayList<BigDecimal>();
            for (int i = 0; i < n; i++) {
                ownUsed.add(BigDecimal.ZERO);
                poolUsed.add(BigDecimal.ZERO);
                estateUsed.add(BigDecimal.ZERO);
            }
            // The survivors first; then the dying in the request's order (the first person's first), each drawing on
            // the pool first but leaving what the dying after them claim past their own (docs/model/personal-tax.md,
            // Conventions, the year of death's claims cut by what went back: the law orders none of the year's gifts).
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < n; i++) {
                    boolean dies = returns.get(i).dateOfDeath() != null;
                    if (dies != (pass == 1)) {
                        continue;
                    }
                    BigDecimal claim = left.atYear().get(i);
                    BigDecimal own = people.get(i).ownGifts();
                    if (!dies) {
                        BigDecimal mine = claim.min(own);
                        ownUsed.set(i, mine);
                        claim = claim.subtract(mine);
                    }
                    BigDecimal later = BigDecimal.ZERO;
                    if (dies) {
                        for (int j = i + 1; j < n; j++) {
                            if (returns.get(j).dateOfDeath() != null) {
                                later = later.add(left.atYear()
                                        .get(j)
                                        .subtract(people.get(j).ownGifts())
                                        .subtract(people.get(j).estateGifts())
                                        .max(BigDecimal.ZERO));
                            }
                        }
                    }
                    BigDecimal fromPool = claim.min(available.subtract(later).max(BigDecimal.ZERO));
                    available = available.subtract(fromPool);
                    poolUsed.set(i, fromPool);
                    if (dies) {
                        ownUsed.set(i, claim.subtract(fromPool).min(own));
                        // The estate's gifts, made after the year's (s. 118.1(5)(b), (2.1)), last.
                        estateUsed.set(
                                i,
                                claim.subtract(fromPool)
                                        .subtract(ownUsed.get(i))
                                        .min(people.get(i).estateGifts()));
                    }
                }
            }
            BigDecimal madeUsed = pool.subtract(available)
                    .subtract(pool.subtract(made).max(BigDecimal.ZERO))
                    .max(BigDecimal.ZERO);
            var ownLeft = new ArrayList<BigDecimal>();
            var madeLeft = new ArrayList<BigDecimal>();
            var madeClaimed = new ArrayList<BigDecimal>();
            var estateLeft = new ArrayList<BigDecimal>();
            for (int i = 0; i < n; i++) {
                ownLeft.add(people.get(i).ownGifts().subtract(ownUsed.get(i)));
                BigDecimal estate =
                        returns.get(i).dateOfDeath() != null ? people.get(i).estateGifts() : BigDecimal.ZERO;
                estateLeft.add(estate.subtract(estateUsed.get(i)));
                BigDecimal theirs =
                        returns.get(i).dateOfDeath() != null ? people.get(i).giftsMadeByThem() : BigDecimal.ZERO;
                BigDecimal claimed = madeUsed.min(theirs);
                madeUsed = madeUsed.subtract(claimed);
                madeLeft.add(theirs.subtract(claimed));
                madeClaimed.add(claimed);
            }
            return new Current(ownLeft, ownUsed, madeLeft, madeClaimed, estateLeft, estateUsed, poolUsed);
        }
    }

    private static boolean separateReturn(PersonalTaxCase p) {
        return p.employmentOwedAtDeath().signum() > 0 && !Boolean.FALSE.equals(p.electsRightsOrThings());
    }

    /**
     * A household year's gifts left unclaimed after its returns ({@code claimed}; else all of them), by the year made, every year it reaches (the five
     * before and its own): each person's own and the household's pool, consumed oldest first, each year's own before
     * its pool (s. 118.1(2.1)); a couple's first person's draw on the pool held to what the second's claim past their
     * own leaves (as the couple's carry-forward has it).
     */
    private static Left left(Household h, boolean claimed) {
        var people = h.people();
        var returns = h.returns();
        int year = h.year();
        var remaining = new BigDecimal[people.size()];
        for (int i = 0; i < people.size(); i++) {
            remaining[i] = claimed ? claimedOnTheReturns(returns.get(i)) : BigDecimal.ZERO;
        }
        BigDecimal totalPool = BigDecimal.ZERO;
        for (PersonalTaxCase p : people) {
            totalPool = totalPool.add(PersonalTaxModel.poolAvailableGifts(p));
        }
        BigDecimal firstPoolLeft = people.size() < 2
                ? totalPool
                : totalPool
                        .subtract(remaining[1]
                                .subtract(PersonalTaxModel.ownAvailableGifts(people.get(1)))
                                .subtract(
                                        returns.get(1).dateOfDeath() != null
                                                ? PersonalTaxModel.estateGifts(returns.get(1))
                                                : BigDecimal.ZERO)
                                .max(BigDecimal.ZERO))
                        .max(BigDecimal.ZERO);
        var own = new ArrayList<Map<Integer, BigDecimal>>(List.of(new TreeMap<>(), new TreeMap<>()));
        var pool = new TreeMap<Integer, BigDecimal>();
        var atYear = new ArrayList<BigDecimal>();
        for (int k = year - 5; k <= year; k++) {
            if (k == year) {
                atYear.addAll(List.of(remaining));
            }
            BigDecimal poolOfYear = BigDecimal.ZERO;
            for (int i = 0; i < people.size(); i++) {
                PersonalTaxCase p = people.get(i);
                BigDecimal mine =
                        k == year ? p.ownGifts() : p.ownGiftsCarriedForward().getOrDefault(k, BigDecimal.ZERO);
                BigDecimal used = remaining[i].min(mine);
                remaining[i] = remaining[i].subtract(used);
                own.get(i).put(k, mine.subtract(used));
                poolOfYear = poolOfYear.add(
                        k == year ? p.donations() : p.donationsCarriedForward().getOrDefault(k, BigDecimal.ZERO));
            }
            BigDecimal used = remaining[0].min(poolOfYear).min(firstPoolLeft);
            remaining[0] = remaining[0].subtract(used);
            firstPoolLeft = firstPoolLeft.subtract(used);
            BigDecimal left = poolOfYear.subtract(used);
            if (people.size() > 1) {
                BigDecimal second = remaining[1].min(left);
                remaining[1] = remaining[1].subtract(second);
                left = left.subtract(second);
            }
            pool.put(k, left);
        }
        return new Left(own, pool, atYear);
    }

    /**
     * Line 34000 of the return and, with salary owed at death on an elected separate return, the separate return's
     * claim (s. 70(2)(c), within s. 118.93); not elected, the final return's with the salary in its income.
     */
    private static BigDecimal claimedOnTheReturns(PersonalTaxCase r) {
        if (r.employmentOwedAtDeath().signum() == 0) {
            return FederalTaxModel.giftsClaimed(r);
        }
        if (!Boolean.TRUE.equals(r.electsRightsOrThings())) {
            return FederalTaxModel.giftsClaimed(PersonalTaxModel.onFinalReturn(r));
        }
        var finalReturn = RightsOrThingsModel.finalReturn(r);
        return FederalTaxModel.giftsClaimed(finalReturn).add(RightsOrThingsModel.separateGiftsClaimed(r, finalReturn));
    }

    /**
     * What a year leaves unclaimed, by the year made: each person's own (by place) and the pool; and each person's
     * claim left for the year's own gifts once the earlier years' are taken ({@code atYear}).
     */
    private record Left(
            List<Map<Integer, BigDecimal>> ownByPerson, Map<Integer, BigDecimal> poolByYear, List<BigDecimal> atYear) {

        BigDecimal own(int person, int year) {
            return ownByPerson.get(person).getOrDefault(year, BigDecimal.ZERO);
        }

        BigDecimal pool(int year) {
            return poolByYear.getOrDefault(year, BigDecimal.ZERO);
        }

        void take(int person, int year, BigDecimal amount) {
            ownByPerson.get(person).merge(year, amount.negate(), BigDecimal::add);
        }

        void takePool(int year, BigDecimal amount) {
            poolByYear.merge(year, amount.negate(), BigDecimal::add);
        }
    }

    private static Map<Integer, BigDecimal> negated(Map<Integer, BigDecimal> a) {
        var out = new TreeMap<Integer, BigDecimal>();
        a.forEach((k, v) -> {
            if (v.signum() != 0) {
                out.put(k, v.negate());
            }
        });
        return out;
    }
}
