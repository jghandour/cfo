package com.jagsits.financial.common.specification.personal;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Losses carried back to the three years before (T1A) reassessed in those years, worked from the law independently of
 * the engine: the loss year's household (one person or a couple), the preceding years' households as last assessed,
 * and each person's tax in each preceding year before and after the losses the household's T1A lines carry to it.
 * Every line is given; the model chooses nothing (the carry-back's choice is the engine's alone to test:
 * docs/testing.md, A calculator, complete, (10)).
 *
 * <p>Sources (read 2026-11-27, src/test/resources/law/ita-2026-11-29.txt; T1A, 2025, src/test/resources/forms/
 * t1a-2025.txt): ITA s. 111(1)(a) and (b) (a loss of a year deductible in the 3 preceding years, "such portion as the
 * taxpayer may claim"), s. 111(1.1)(a) (a net capital loss deducted at the earlier year's inclusion rate), s. 111(2)
 * (in the year of death and the year before it, a net capital loss comes off any income), s. 111(3)(b)(i) and (ii)
 * (earlier years' deductible losses deducted first), s. 111(8) "non-capital loss" and "net capital loss", s. 152(6)(c)
 * (the earlier year reassessed for the loss carried back to it). s. 161(7) (the carry-back not reducing interest on
 * the earlier year's tax until the loss year's return) is not modelled: the reassessment's interest isn't a figure
 * here. Division C carry-backs leave the earlier year's net income as it was, so a spouse's figures that read it (the
 * spouse amount) don't move; those that read the other's tax (s. 118.8's transfer) can, and each person of a year
 * reassessed is given.
 *
 * <p>Facts the law asks that the request can't express: interest on the reassessed years (s. 161(7), 164(5)). Each
 * preceding year is given as last assessed; the carry-back reworks the later ones with what the earlier reassessed
 * ones now carry on ({@link #reworked}). A final return's gifts carried back to the year before are {@link
 * GiftCarryBackModel}'s, worked on the year before as the losses leave it.
 */
public final class LossCarryBackModel {

    /** T1A's lines, the first previous year's first, as the request names them past the person. */
    public static final List<String> NON_CAPITAL_FIELDS = List.of(
            "lossCarryback.nonCapitalLossToFirstYear",
            "lossCarryback.nonCapitalLossToSecondYear",
            "lossCarryback.nonCapitalLossToThirdYear");

    public static final List<String> NET_CAPITAL_FIELDS = List.of(
            "lossCarryback.netCapitalLossToFirstYear",
            "lossCarryback.netCapitalLossToSecondYear",
            "lossCarryback.netCapitalLossToThirdYear");

    /** The carry-back as a whole: past the year's loss, or for a person who died before the loss year. */
    public static final String LOSS_CARRYBACK = "lossCarryback";

    private LossCarryBackModel() {}

    /**
     * One year's household: one person alone ({@code couple} none) or a couple, its people in the request's order.
     */
    public record Household(
            List<PersonalTaxCase> people, @Nullable CoupleCase couple) {
        public Household {
            people = List.copyOf(people);
        }

        public static Household of(PersonalTaxCase person) {
            return new Household(List.of(person), null);
        }

        public static Household of(CoupleCase couple) {
            return new Household(List.of(couple.first(), couple.second()), couple);
        }

        public int year() {
            return people.getFirst().year();
        }

        /** Each person's return as the model reads it (a couple's with each other's figures). */
        public List<PersonalTaxCase> returns() {
            if (couple == null) {
                return people;
            }
            var c = couple;
            return List.of(c.firstReturn(), c.secondReturn());
        }

        Household withPeople(List<PersonalTaxCase> changed) {
            return couple == null ? of(changed.getFirst()) : of(couple.withPeople(changed.get(0), changed.get(1)));
        }

        /**
         * The household's refusals, each {@code people[<i>].<field>}: a couple's as CoupleCase works them (each
         * person's own among them, read with the household's deaths and claims), one person's their own.
         */
        public List<String> refusals() {
            return NotGiven.refusals(this, h -> h.refusalsAsGiven(this), Household::withNotGiven);
        }

        /** The household's refusals as given, the split-pension amount {@code given}'s (R0 of {@link #refusals}). */
        List<String> refusalsAsGiven(Household given) {
            if (couple != null) {
                var c = couple;
                return c
                        .refusalsAsGiven(
                                c.splitShare().signum() == 0 || given.couple() == null
                                        ? BigDecimal.ZERO
                                        : given.couple().split())
                        .stream()
                        .distinct()
                        .toList();
            }
            var refused = new ArrayList<String>();
            for (String field : PersonalTaxModel.refusalsAsGiven(people.getFirst())) {
                refused.add(
                        field.startsWith("dependants[") || field.startsWith("people[") ? field : "people[0]." + field);
            }
            return refused.stream().distinct().toList();
        }

        /** The household with each field ({@code people[<i>].} or {@code dependants[<j>].}) read as not given. */
        Household withNotGiven(java.util.Collection<String> fields) {
            if (couple != null) {
                return of(NotGiven.couple(couple, fields));
            }
            return of(NotGiven.person(
                    people.getFirst(),
                    fields.stream()
                            .map(f -> f.startsWith("people[0].") ? f.substring("people[0].".length()) : f)
                            .toList()));
        }
    }

    /** A stress case's inclusion rate from a year (the request's {@code lawChanges}, optionally with a lower tier). */
    public record InclusionChange(
            int from,
            BigDecimal rate,
            BigDecimal lowerRateUpTo,
            @Nullable BigDecimal lowerRate) {
        public InclusionChange {
            requireNonNull(rate);
            lowerRateUpTo = lowerRateUpTo == null ? BigDecimal.ZERO : lowerRateUpTo;
        }

        public InclusionChange(int from, BigDecimal rate) {
            this(from, rate, BigDecimal.ZERO, null);
        }

        /**
         * {@code person} with the rate in force for its year, the law's half before {@code from}, and the change for
         * its balances' loss years.
         */
        public PersonalTaxCase applied(PersonalTaxCase person) {
            return person.toBuilder()
                    .capitalGainsInclusion(person.year() >= from ? rate : null)
                    .inclusionChange(this)
                    .build();
        }
    }

    /**
     * The loss year's household, its T1A lines on each person, with the preceding years' households as last assessed
     * (none to three, distinct, each in the three years before), and the law change the request makes, if any (each
     * person's {@code capitalGainsInclusion} already as it has it).
     */
    @Builder(toBuilder = true)
    public record Case(
            Household lossYear,
            List<Household> precedingYears,
            @Nullable InclusionChange lawChange) {
        public Case {
            requireNonNull(lossYear);
            precedingYears = List.copyOf(precedingYears);
        }

        public static Case single(PersonalTaxCase lossYear, List<PersonalTaxCase> precedingYears) {
            return new Case(
                    Household.of(lossYear),
                    precedingYears.stream().map(Household::of).toList(),
                    null);
        }
    }

    /**
     * s. 152(6)(c): one person's preceding year reassessed, its T1 line 43500 before and after, and its Schedule 9 line
     * 34000 before and after. A deceased's separate return of rights or things for the year (s. 70(2): "a separate
     * return ... and pay the tax", the deceased's own, beside the final return's) gives its tax before and after too,
     * none without that return; the change is across both returns, negative refunded: the two share s. 118.93's one
     * total, so a reassessment that lowers it can raise the separate return's tax.
     */
    @Builder(toBuilder = true)
    public record Reassessed(
            int year,
            int person,
            BigDecimal totalTaxBefore,
            BigDecimal totalTaxAfter,
            @Nullable BigDecimal rightsOrThingsTaxBefore,
            @Nullable BigDecimal rightsOrThingsTaxAfter,
            BigDecimal taxChange,
            BigDecimal giftsClaimedBefore,
            BigDecimal giftsClaimedAfter) {
        public Reassessed {
            requireNonNull(totalTaxBefore);
            requireNonNull(totalTaxAfter);
            requireNonNull(taxChange);
            requireNonNull(giftsClaimedBefore);
            requireNonNull(giftsClaimedAfter);
        }
    }

    /**
     * The request's refusals, gathered as {@link NotGiven} has it: the loss year's household's own, and beside
     * preceding years (none without them: the loss year's lines past the loss are then cut, as the return alone has
     * it), each person's on their own ({@code people[<i>].}): a line to a year the person didn't file
     * in the preceding years; the lines of a kind together past the person's loss for the year (T1A: "The subtotal
     * cannot be more than amount L", and R); a carry-back by a person who died in a preceding year; and each preceding
     * year's own refusals, prefixed {@code precedingYears[<j>].} (in the order given), sorted.
     */
    // ReferenceEquality: x is the case itself, not a variant of it that happens to be equal.
    @SuppressWarnings("ReferenceEquality")
    public static List<String> refusals(Case c) {
        return NotGiven.refusals(c, x -> refusalsAsGiven(x, c, x == c), LossCarryBackModel::withNotGiven).stream()
                .sorted()
                .toList();
    }

    /** The case with each refused field read as not given: the loss year's, and each preceding year's by its prefix. */
    private static Case withNotGiven(Case c, java.util.Collection<String> fields) {
        var lossYear = new ArrayList<String>();
        var preceding = new ArrayList<List<String>>();
        for (int j = 0; j < c.precedingYears().size(); j++) {
            preceding.add(new ArrayList<>());
        }
        for (String field : fields) {
            if (field.startsWith("precedingYears[")) {
                int close = field.indexOf(']');
                int j = Integer.parseInt(field.substring("precedingYears[".length(), close));
                preceding.get(j).add(field.substring(close + 2));
            } else {
                lossYear.add(field);
            }
        }
        var years = new ArrayList<Household>();
        for (int j = 0; j < c.precedingYears().size(); j++) {
            years.add(c.precedingYears().get(j).withNotGiven(preceding.get(j)));
        }
        return c.toBuilder()
                .lossYear(c.lossYear().withNotGiven(lossYear))
                .precedingYears(years)
                .build();
    }

    /**
     * The case's refusals as given ({@code r0}: R0 of {@link #refusals}, else R1's pass), {@code given} the request's
     * split-pension amounts'. The loss year's own are read on the year carrying in what its preceding years, reassessed
     * for the losses, leave it ({@link #lossYearAsTheLossesLeaveIt}). Reading: s. 152(6)(c) redetermines those years'
     * tax for the deduction, and what the loss year carries in is theirs as so determined (s. 118.1(1) "total
     * charitable gifts": the eligible amount "to the extent it is not otherwise included in determining an amount that
     * is deducted under this section ... for any taxation year"; s. 118.61(1) A; s. 120.2(1)(a)), so a claim of the
     * year is held to that carry-in, not to the one the request gives; before the year of death's gifts go back, so
     * with the earlier gifts the year before takes back still carried in (a claim is refused as the request gives it,
     * docs/model/personal-tax.md).
     */
    private static List<String> refusalsAsGiven(Case c, Case given, boolean r0) {
        if (c.precedingYears().isEmpty()) {
            var refused = new ArrayList<String>(c.lossYear().refusalsAsGiven(given.lossYear()));
            refused.addAll(giftRefusals(c, c.lossYear()));
            return refused.stream().distinct().sorted().toList();
        }
        var carryBack = new ArrayList<String>(carryBackRefusals(c));
        var preceding = precedingRefusals(c, given);
        var losses = new ArrayList<String>(carryBack);
        if (r0) {
            losses.addAll(preceding);
        }
        Household carriedIn = lossYearAsTheLossesLeaveIt(c, losses);
        var refused = new ArrayList<String>(carriedIn.refusalsAsGiven(given.lossYear()));
        carryBack.addAll(giftRefusals(c, carriedIn));
        // s. 120.2(1)(a): the loss year's line 40427 claim is held to the carryover as the law has it, "not deducted
        // ... for a taxation year preceding" as those years stand reassessed (s. 152(6)(c)): the year before with its
        // gifts carried back too (lossYearPools), not as the losses alone leave it. The gifts can lower its additional
        // tax as well as raise it (where the losses leave its regular tax nil, they cut only the minimum amount, s.
        // 127.531(c)), so the claim is held to that carryover alone, the losses' pass deciding nothing (the 12,000-case
        // run's try 6485, seed 2618214634003797818). One within the carryover given is held to the new one (into), so
        // never refused.
        refused.removeIf(f -> f.endsWith("." + PersonalTaxModel.MINIMUM_TAX_CARRYOVER_CLAIM));
        var asGiven = c.lossYear().people();
        if (asGiven.stream()
                .anyMatch(p -> p.minimumTaxCarryoverClaim() != null
                        && p.minimumTaxCarryoverClaim().compareTo(p.minimumTaxCarryover()) > 0)) {
            var pools = new ArrayList<String>(carryBack);
            if (r0) {
                pools.addAll(preceding);
            }
            var refiled = lossYearPools(c, pools).people();
            for (int i = 0; i < refiled.size(); i++) {
                BigDecimal claim = refiled.get(i).minimumTaxCarryoverClaim();
                if (claim != null && claim.compareTo(refiled.get(i).minimumTaxCarryover()) > 0) {
                    refused.add("people[" + i + "]." + PersonalTaxModel.MINIMUM_TAX_CARRYOVER_CLAIM);
                }
            }
        }
        // The preceding years file as given and nothing of the carry-back is refused: they're reassessed, and what a
        // year refuses as reassessed is the request's. Else this pass files no reassessment, and the next reads it.
        if (carryBack.isEmpty() && preceding.isEmpty()) {
            refused.addAll(reassessedRefusals(c, given));
        }
        refused.addAll(carryBack);
        refused.addAll(preceding);
        return refused.stream().distinct().sorted().toList();
    }

    /**
     * What the preceding years refuse as reassessed ({@link #reworked}), each {@code precedingYears[<j>].<field>}: s.
     * 152(6)(c) redetermines the year's tax for the deduction, and the year so redetermined is held to its own rules as
     * the year first filed is, on the claims its request gives ({@link #withClaimsAsGiven}). The case that reaches it:
     * a deceased's two returns of the year before (the final return and the separate return of rights or things, s.
     * 70(2)) beside the other spouse's gifts of the next year, their year of death, carried back to it (s. 118.1(1)
     * "total charitable gifts" (c)(i)(B)). s. 118.93 holds the two returns' claims to "the total that could be deducted
     * ... if no separate returns were filed", and one return could deduct of the household's gifts only what the
     * other's return leaves (a gift is deducted once, s. 118.1(1): "to the extent it is not otherwise included in
     * determining an amount that is deducted"); the other's claim, raised, leaves less, so claims given that stood
     * within the total as first assessed can pass it as reassessed (the 20,000-case run's try 18848, seed
     * 6130556473484571904).
     */
    private static List<String> reassessedRefusals(Case c, Case given) {
        var refused = new ArrayList<String>();
        for (var year : reworked(c).years()) {
            Household after = year.after();
            for (int j = 0; j < c.precedingYears().size(); j++) {
                Household request = c.precedingYears().get(j);
                if (request.year() != year.asFiled().year()) {
                    continue;
                }
                Household asGiven = given.precedingYears().get(j);
                for (String field : NotGiven.refusals(
                        withClaimsAsGiven(after, request), h -> h.refusalsAsGiven(asGiven), Household::withNotGiven)) {
                    refused.add("precedingYears[" + j + "]." + field);
                }
            }
        }
        return refused;
    }

    /**
     * {@code year}, reassessed, with a deceased's two returns' claims (s. 70(2)) as its {@code request} gives them, not
     * with the claims of gifts the reassessment holds as last assessed ({@link GiftCarryBackModel#carriedBack}): a
     * refusal is of a claim the request gives. A line it leaves out is no claim of the request's but the
     * calculator's to fill within what s. 118.93's total leaves (docs/model/personal-tax.md, Conventions, s. 118.93's
     * one total, (ii) and (iii)), so where the total falls on reassessment the line falls with it and passes nothing
     * (the 20,000-case run's tries 6145 and 16025, seed 3877499230852205343: the pension amount a separate return's
     * line left out took on the gifts' credit room, the room gone once the other spouse's claim, chosen, took the
     * household's gifts).
     */
    private static Household withClaimsAsGiven(Household year, Household request) {
        var people = new ArrayList<PersonalTaxCase>();
        for (int i = 0; i < year.people().size(); i++) {
            PersonalTaxCase given = request.people().get(i);
            people.add(year.people().get(i).toBuilder()
                    .finalReturnClaims(given.finalReturnClaims())
                    .rightsOrThingsClaims(given.rightsOrThingsClaims())
                    .build());
        }
        return year.withPeople(people);
    }

    /**
     * The gift carry-back's refusals ({@link GiftCarryBackModel#refusalsAsGiven}), the year before as last assessed with
     * each claim its own rules refuse read as none (docs/testing.md, Reference models: a total held to a limit counts
     * only the claims no other rule refuses): the pool it leaves, its line 34000 as assessed and what it may take are
     * the year's without them; the year of death's returns likewise claim none of its gifts by a claim its own rules
     * refuse (a rights or things return's past what it may claim). A person who died in a preceding year has no year
     * before to carry gifts back to: their claim is refused, as their losses' carry-back is ({@link #refusals}).
     * {@code carriedIn} is the loss year carrying in what the losses leave it ({@link #lossYearAsTheLossesLeaveIt}).
     */
    private static List<String> giftRefusals(Case c, Household carriedIn) {
        Household yearBefore = precedingYear(c, 0);
        var refused = new ArrayList<String>();
        // One who died in a preceding year has no carry-back: their claim, refused on its own, takes nothing of what
        // the others' may (F10, the 20,000-case run's seed 6486922712988044624).
        var diedBefore = new ArrayList<String>();
        for (int i = 0; i < c.lossYear().people().size(); i++) {
            if (c.lossYear().people().get(i).giftsClaimedInYearBefore() != null && diedBefore(c, i)) {
                diedBefore.add("people[" + i + "]." + GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE);
            }
        }
        Household lossYear = carriedIn;
        if (!diedBefore.isEmpty()) {
            var people = new ArrayList<PersonalTaxCase>();
            for (int i = 0; i < lossYear.people().size(); i++) {
                var p = lossYear.people().get(i);
                people.add(
                        diedBefore.contains("people[" + i + "]." + GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE)
                                ? p.toBuilder().giftsClaimedInYearBefore(null).build()
                                : p);
            }
            lossYear = lossYear.withPeople(people);
        }
        // The year of death's returns take of its gifts only the claims its own rules don't refuse (a refused claim is
        // none claimed: a separate return's past what it may claim takes nothing the year before may), the carry-back's
        // own fields refused here alone (the 20,000-case run's seed 1624469713198209064, try 13086).
        if (lossYear.people().stream().anyMatch(p -> p.giftsClaimedInYearBefore() != null)) {
            var own = lossYear.refusalsAsGiven(lossYear).stream()
                    .filter(f -> !f.endsWith("." + GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE)
                            && !f.endsWith("." + GiftCarryBackModel.GIFTS_MADE_BY_THEM))
                    .toList();
            if (!own.isEmpty()) {
                lossYear = lossYear.withNotGiven(own);
            }
        }
        if (yearBefore == null) {
            refused.addAll(GiftCarryBackModel.refusalsAsGiven(lossYear, null));
        } else {
            Household asFiled = asFiled(c, yearBefore);
            var own = asFiled.refusalsAsGiven(asFiled);
            refused.addAll(
                    GiftCarryBackModel.refusalsAsGiven(lossYear, own.isEmpty() ? asFiled : asFiled.withNotGiven(own)));
        }
        for (String field : diedBefore) {
            if (!refused.contains(field)) {
                refused.add(field);
            }
        }
        return refused;
    }

    /**
     * The return with its own net capital loss claim read as none where the return refuses it: R, the total the lines
     * are held to, counts only the claims no other rule refuses (docs/testing.md, Reference models: R0).
     */
    private static PersonalTaxCase ownClaimRefusedAsNone(PersonalTaxCase r) {
        return PersonalTaxModel.refusalsAsGiven(r).contains(PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM)
                ? r.toBuilder().netCapitalLossForYearClaimed(BigDecimal.ZERO).build()
                : r;
    }

    /** Whether person {@code i} died in one of the preceding years. */
    private static boolean diedBefore(Case c, int i) {
        return c.precedingYears().stream()
                .anyMatch(py -> i < py.people().size() && py.returns().get(i).dateOfDeath() != null);
    }

    /**
     * Each person's T1A lines refused beside the preceding years, {@code people[<i>].<field>}: a line to a year the
     * person didn't file, the lines of a kind together past the person's loss for the year, a carry-back by a person
     * who died in a preceding year ({@link #refusals}).
     */
    private static List<String> carryBackRefusals(Case c) {
        var refused = new ArrayList<String>();
        var people = c.lossYear().people();
        for (int i = 0; i < people.size(); i++) {
            var lossYear = people.get(i);
            var nonCapital = lossYear.nonCapitalLossCarriedBack();
            var netCapital = lossYear.netCapitalLossCarriedBack();
            String prefix = "people[" + i + "].";
            // A line to a year the person didn't file is refused on its own, and so counts in no total held to
            // amounts L and R ("cannot be more than amount L / R").
            BigDecimal nonCapitalFiled = BigDecimal.ZERO;
            BigDecimal netCapitalFiled = BigDecimal.ZERO;
            for (int offset = 0; offset < 3; offset++) {
                boolean filed = filedBy(c, offset, i) != null;
                if (!filed && at(nonCapital, offset).signum() > 0) {
                    refused.add(prefix + NON_CAPITAL_FIELDS.get(offset));
                }
                if (!filed && at(netCapital, offset).signum() > 0) {
                    refused.add(prefix + NET_CAPITAL_FIELDS.get(offset));
                }
                if (filed) {
                    nonCapitalFiled = nonCapitalFiled.add(at(nonCapital, offset));
                    netCapitalFiled = netCapitalFiled.add(at(netCapital, offset));
                }
            }
            boolean carriesBack = nonCapitalFiled.signum() > 0 || netCapitalFiled.signum() > 0;
            boolean diedBefore = diedBefore(c, i);
            PersonalTaxCase asReturn =
                    ownClaimRefusedAsNone(filed(c.lossYear().returns().get(i)));
            if (nonCapitalFiled.compareTo(nonCapitalLoss(asReturn)) > 0
                    || netCapitalFiled.compareTo(netCapitalLoss(asReturn)) > 0
                    || (carriesBack && diedBefore)) {
                refused.add(prefix + LOSS_CARRYBACK);
            }
        }
        return refused;
    }

    /**
     * Each preceding year's refusals, {@code precedingYears[<j>].<field>}, reading it as filed: the year before a death
     * in the loss year is the one "immediately preceding" it (s. 111(2)), its limits that year's. A preceding year is
     * a year filed, so what it refuses is all its own request would be refused for, gathered as any year's is ({@link
     * NotGiven}: its R0 and its R1): the loss year's pools are worked with every one of them read as not given, an
     * election its second reading refuses (a split-pension amount past the maximum the first reading's refused claims
     * hid) among them (the 20,000-case run's try 12068, seed 6130556473484571904).
     */
    private static List<String> precedingRefusals(Case c, Case given) {
        var refused = new ArrayList<String>();
        for (int j = 0; j < c.precedingYears().size(); j++) {
            Household asGiven = given.precedingYears().get(j);
            for (String field : NotGiven.refusals(
                    asFiled(c, c.precedingYears().get(j)), h -> h.refusalsAsGiven(asGiven), Household::withNotGiven)) {
                refused.add("precedingYears[" + j + "]." + field);
            }
        }
        return refused;
    }

    /** The loss year's household with the carry-ins R0 holds its line 40427 claim to ({@link #lossYearPools}). */
    public static Household lossYearPools(Case c) {
        var refused = new ArrayList<String>(carryBackRefusals(c));
        refused.addAll(precedingRefusals(c, c));
        var gifts = giftRefusals(c, lossYearAsTheLossesLeaveIt(c, refused));
        refused.addAll(gifts);
        return lossYearPools(c, refused);
    }

    /**
     * The loss year's household with what its preceding years, reassessed for the losses alone, carry into it: before
     * the year of death's gifts go back to the year before ({@link #reworked}'s years and change without its gifts),
     * the year's claims as the request gives them read on it ({@link #refusalsAsGiven}). {@code refused} the fields the
     * pass reads as not given, as {@link #lossYearPools} has them.
     */
    private static Household lossYearAsTheLossesLeaveIt(Case c, List<String> refused) {
        var losses = refused.isEmpty() ? reworkedByTheLosses(c, c) : reworkedByTheLosses(withNotGiven(c, refused), c);
        return losses.years().isEmpty() ? c.lossYear() : losses.into(c.lossYear());
    }

    /**
     * The loss year's household with the carry-ins its line 40427 claim is held to: docs/testing.md, Reference models
     * (a total held to a limit counts only the claims no other rule refuses, within each pass). {@code refused} the
     * T1A lines the pass refuses and, in R0, the preceding years' own refusals (each {@code people[<i>].<field>} or
     * {@code precedingYears[<j>].<field>}; R1 reworks its preceding years as given), the preceding years reworked with
     * each read as not given (a line refused carries nothing back), a year as given where its reworking refuses again;
     * with none, {@link #lossYearRefiled}.
     */
    private static Household lossYearPools(Case c, List<String> refused) {
        if (refused.isEmpty()) {
            return lossYearRefiled(c);
        }
        var reworked = reworked(withNotGiven(c, refused), c);
        return reworked.years().isEmpty() ? c.lossYear() : reworked.into(c.lossYear());
    }

    /**
     * Each person of each preceding year reassessed (s. 152(6)(c)), the latest year first, then by person: every year
     * filed from the first one a loss goes back to through the year before the loss year that the loss reaches or
     * whose carry-ins the earlier ones' reassessment changes ({@link #reworked}), each one's row given even at no
     * change in its tax.
     */
    public static List<Reassessed> reassessed(Case c) {
        var years = new ArrayList<Reassessed>();
        for (var y : reworked(c).years()) {
            var before = y.asFiled().returns();
            var after = y.after().returns();
            var advancesBefore = advancesAddedBack(y.asFiled());
            var advancesAfter = advancesAddedBack(y.after());
            for (int i = 0; i < before.size(); i++) {
                BigDecimal taxBefore = totalTax(before.get(i)).add(advancesBefore.get(i));
                BigDecimal taxAfter = totalTax(after.get(i)).add(advancesAfter.get(i));
                BigDecimal separateBefore = rightsOrThingsTax(before.get(i));
                BigDecimal separateAfter = rightsOrThingsTax(after.get(i));
                years.add(Reassessed.builder()
                        .year(y.asFiled().year())
                        .person(i)
                        .totalTaxBefore(taxBefore)
                        .totalTaxAfter(taxAfter)
                        .rightsOrThingsTaxBefore(separateBefore)
                        .rightsOrThingsTaxAfter(separateAfter)
                        .taxChange(taxAfter.add(orNil(separateAfter))
                                .subtract(taxBefore)
                                .subtract(orNil(separateBefore)))
                        .giftsClaimedBefore(giftsClaimed(before.get(i)))
                        .giftsClaimedAfter(giftsClaimed(after.get(i)))
                        .build());
            }
        }
        years.sort(Comparator.comparingInt(Reassessed::year).reversed().thenComparingInt(Reassessed::person));
        return years;
    }

    /**
     * The preceding year {@code offset + 1} years before the loss year as reassessed (s. 152(6)(c)): with what the
     * earlier reassessed years now carry into it ({@link #reworked}), and the losses carried back to it.
     */
    public static Household reassessedYear(Case c, int offset) {
        int year = c.lossYear().year() - (offset + 1);
        return reworked(c).years().stream()
                .filter(y -> y.asFiled().year() == year)
                .map(Reworked.Year::after)
                .findFirst()
                .orElseGet(() -> asFiled(c, requireNonNull(precedingYear(c, offset))));
    }

    /**
     * The preceding years reassessed, oldest first, and the change their reassessment makes in what the last of them
     * carries on. A loss carried back changes the year's tax, and with it what the year carries on to the next: the
     * gifts it leaves undeducted (s. 118.1(1) "total charitable gifts": the eligible amount "to the extent it is not
     * otherwise included in determining an amount that is deducted under this section ... for any taxation year"), the
     * household's and each one's own, by the year made; the minimum tax not yet deducted (s. 120.2(1)(a): "that was
     * not deducted ... for a taxation year preceding the particular year"), by the year it arose; and the unused
     * tuition, federal (s. 118.61(1): A, "the amount determined under this subsection ... at the end of the preceding
     * taxation year", C and D read the year's tax) and Ontario's (Taxation Act, 2007 s. 9(14)). So each later year filed
     * through the year before the loss year is reassessed too where its carry-ins change by the earlier year's change
     * (after, less as filed), none below nil; a person not filing in a year passes theirs over it to their next. The
     * later year's claims are as given (s. 118.1(3), s. 120.2(1): "such amount as the individual claims"), but a line
     * 40427 claim within the carryover given and past the one the year now has, which s. 120.2(1)(a) holds it to. A
     * deceased's two returns (s. 70(2)) keep the s. 118.93 claims the request gives, and the lines it leaves out are
     * filled again within the total as reassessed (the request's convention, docs/model/personal-tax.md, Separate
     * return readings on reassessment, (i)): the year reassessed is worked as any year is, from its request.
     */
    static Reworked reworked(Case c) {
        return reworked(c, c);
    }

    /**
     * {@link #reworked} of {@code c}, but for a preceding year whose reworking refuses a field: that year is {@code
     * asGiven}'s (the same request, {@code c} reading fields of it as not given: {@link #lossYearPools}), the T1A lines
     * still {@code c}'s.
     */
    private static Reworked reworked(Case c, Case asGiven) {
        var losses = reworkedByTheLosses(c, asGiven);
        var years = new ArrayList<>(losses.years());
        var change = losses.change();
        // Then the final return's gifts, on the year before as the losses leave it (docs/model/personal-tax.md,
        // Verification: the losses first).
        Household yearBefore = precedingYear(c, 0);
        if (yearBefore == null) {
            return losses;
        }
        Household asFiled = asFiled(c, yearBefore);
        int last = years.size() - 1;
        boolean reassessed = last >= 0 && years.get(last).asFiled().year() == asFiled.year();
        Household base = reassessed ? years.get(last).after() : asFiled;
        var back = GiftCarryBackModel.carriedBack(base, change.into(c.lossYear()));
        if (back == null) {
            return losses;
        }
        // The year before as reassessed holds the year of death's gifts its raised claims took
        // (Back.withTheGiftsItTook): its tax and its returns' split of the household's gifts are worked on them.
        Household after = back.withTheGiftsItTook();
        if (reassessed) {
            years.set(last, new Reworked.Year(asFiled, after));
        } else {
            years.add(new Reworked.Year(asFiled, after));
        }
        return new Reworked(years, change.plus(back.change()), back);
    }

    /** {@link #reworked}'s years and change for the losses alone, before the final return's gifts go back. */
    // ReferenceEquality: asGiven is c itself when no field is read as not given, not an equal variant.
    @SuppressWarnings("ReferenceEquality")
    private static Reworked reworkedByTheLosses(Case c, Case asGiven) {
        int first = -1;
        for (int offset = 2; offset >= 0 && first < 0; offset--) {
            Household py = precedingYear(c, offset);
            if (py != null && carriesTo(c, offset, py)) {
                first = offset;
            }
        }
        var years = new ArrayList<Reworked.Year>();
        var change = CarriedOn.none();
        for (int offset = first; offset >= 0; offset--) {
            Household given = precedingYear(c, offset);
            if (given == null) {
                continue;
            }
            Household asFiled = asFiled(c, given);
            Household carriedIn = change.into(asFiled);
            if (!carriesTo(c, offset, asFiled) && CarriedOn.sameCarryIns(carriedIn, asFiled)) {
                change = change.passedOver(asFiled);
                continue;
            }
            Household after = withCarriedBack(c, offset, carriedIn);
            Household original = requireNonNull(precedingYear(asGiven, offset));
            if (c != asGiven && !after.refusalsAsGiven(original).isEmpty()) {
                asFiled = asFiled(c, original);
                after = withCarriedBack(c, offset, change.into(asFiled));
            }
            years.add(new Reworked.Year(asFiled, after));
            change = change.passedOver(asFiled).plus(CarriedOn.of(after).minus(CarriedOn.of(asFiled)));
        }
        return new Reworked(List.copyOf(years), change, null);
    }

    /**
     * The loss year's household with what the preceding years, reassessed, now carry into it ({@link #reworked}): the
     * gifts, minimum tax and tuition its return reads are the preceding year's as the law determines them (s. 118.61(1)
     * A, "the amount determined ... at the end of the preceding taxation year"; s. 118.1(1) "total charitable gifts",
     * "deducted ... for any taxation year"; s. 120.2(1)(a), "not deducted ... for a taxation year preceding"), and s.
     * 152(6)(c) redetermines that year's tax for the deduction. Reading: the loss year reads them so, not as first
     * assessed; its claims as given, a line 40427 claim within the carryover given held to the one it now has, and
     * refused only past that ({@link #refusals}).
     */
    public static Household lossYearRefiled(Case c) {
        var reworked = reworked(c);
        return reworked.years().isEmpty() ? c.lossYear() : reworked.into(c.lossYear());
    }

    /**
     * The years {@link #reworked} reassesses, oldest first, the change in what the last of them carries on, and the
     * final return's gifts carried back, if any.
     */
    record Reworked(List<Year> years, CarriedOn change, GiftCarryBackModel.@Nullable Back gifts) {
        record Year(Household asFiled, Household after) {}

        /** The year of death or loss with what the years now carry into it, and its own gifts less what went back. */
        Household into(Household lossYear) {
            Household carriedIn = change.into(lossYear);
            return gifts == null ? carriedIn : gifts.into(carriedIn);
        }
    }

    /** The household's year with each person's T1A lines to it (s. 111(1)(a), (b)). */
    private static Household withCarriedBack(Case c, int offset, Household py) {
        var returns = py.returns();
        var changed = new ArrayList<PersonalTaxCase>();
        for (int i = 0; i < py.people().size(); i++) {
            PersonalTaxCase facts = py.people().get(i);
            if (i >= c.lossYear().people().size()) {
                changed.add(facts);
                continue;
            }
            PersonalTaxCase lossYear = c.lossYear().people().get(i);
            changed.add(withCarriedBack(
                    facts,
                    filed(returns.get(i)),
                    at(lossYear.nonCapitalLossCarriedBack(), offset),
                    at(lossYear.netCapitalLossCarriedBack(), offset),
                    lossYear.year()));
        }
        return py.withPeople(changed);
    }

    /**
     * What a household's year carries on to the next, or a change in it: the household's gifts by the year made, and
     * each person's (by their place in the household) own gifts by the year made, minimum tax by the year it arose and
     * unused tuition, federal and Ontario's. A final return carries nothing on.
     */
    record CarriedOn(
            Map<Integer, BigDecimal> gifts,
            List<Map<Integer, BigDecimal>> ownGifts,
            List<Map<Integer, BigDecimal>> minimumTax,
            List<BigDecimal> tuition,
            List<BigDecimal> provincialTuition) {

        private static final int PEOPLE = 2;

        static CarriedOn none() {
            var empty = new ArrayList<Map<Integer, BigDecimal>>();
            var zero = new ArrayList<BigDecimal>();
            for (int i = 0; i < PEOPLE; i++) {
                empty.add(Map.of());
                zero.add(BigDecimal.ZERO);
            }
            return new CarriedOn(
                    Map.of(), List.copyOf(empty), List.copyOf(empty), List.copyOf(zero), List.copyOf(zero));
        }

        static CarriedOn of(Household h) {
            var returns = h.returns();
            var none = none();
            var own = new ArrayList<>(none.ownGifts());
            var minimumTax = new ArrayList<>(none.minimumTax());
            var tuition = new ArrayList<>(none.tuition());
            var provincial = new ArrayList<>(none.provincialTuition());
            Map<Integer, BigDecimal> gifts;
            var couple = h.couple();
            if (couple != null) {
                var carried = couple.donationsCarried();
                gifts = carried.donations();
                own.set(0, carried.firstOwnDonations());
                own.set(1, carried.secondOwnDonations());
            } else {
                var carried = PersonalTaxModel.donationsCarriedAfterTheReturns(returns.getFirst());
                gifts = carried.donations();
                own.set(0, carried.ownDonations());
            }
            for (int i = 0; i < returns.size(); i++) {
                PersonalTaxCase r = returns.get(i);
                if (r.finalReturn()) {
                    own.set(i, Map.of());
                    continue;
                }
                var lines = PersonalTaxModel.compare(r);
                minimumTax.set(i, PersonalTaxModel.minimumTaxCarriedForward(r));
                tuition.set(i, new BigDecimal(lines.get(PersonalTaxModel.TUITION_CARRIED_FORWARD)));
                provincial.set(i, new BigDecimal(lines.get(PersonalTaxModel.PROVINCIAL_TUITION_CARRIED_FORWARD)));
            }
            return new CarriedOn(gifts, own, minimumTax, tuition, provincial);
        }

        CarriedOn minus(CarriedOn other) {
            return plus(other.negated());
        }

        CarriedOn plus(CarriedOn other) {
            var own = new ArrayList<Map<Integer, BigDecimal>>();
            var minimum = new ArrayList<Map<Integer, BigDecimal>>();
            var federal = new ArrayList<BigDecimal>();
            var provincial = new ArrayList<BigDecimal>();
            for (int i = 0; i < PEOPLE; i++) {
                own.add(sum(ownGifts.get(i), other.ownGifts().get(i)));
                minimum.add(sum(minimumTax.get(i), other.minimumTax().get(i)));
                federal.add(tuition.get(i).add(other.tuition().get(i)));
                provincial.add(
                        provincialTuition.get(i).add(other.provincialTuition().get(i)));
            }
            return new CarriedOn(sum(gifts, other.gifts()), own, minimum, federal, provincial);
        }

        private CarriedOn negated() {
            var own = new ArrayList<Map<Integer, BigDecimal>>();
            var minimum = new ArrayList<Map<Integer, BigDecimal>>();
            for (int i = 0; i < PEOPLE; i++) {
                own.add(negated(ownGifts.get(i)));
                minimum.add(negated(minimumTax.get(i)));
            }
            return new CarriedOn(
                    negated(gifts),
                    own,
                    minimum,
                    tuition.stream().map(BigDecimal::negate).toList(),
                    provincialTuition.stream().map(BigDecimal::negate).toList());
        }

        /** What a person not filing in {@code year} keeps of the change for their next; the rest the year takes in. */
        CarriedOn passedOver(Household year) {
            var none = none();
            var own = new ArrayList<>(none.ownGifts());
            var minimum = new ArrayList<>(none.minimumTax());
            var federal = new ArrayList<>(none.tuition());
            var provincial = new ArrayList<>(none.provincialTuition());
            for (int i = year.people().size(); i < PEOPLE; i++) {
                own.set(i, ownGifts.get(i));
                minimum.set(i, minimumTax.get(i));
                federal.set(i, tuition.get(i));
                provincial.set(i, provincialTuition.get(i));
            }
            return new CarriedOn(Map.of(), own, minimum, federal, provincial);
        }

        /**
         * {@code year}'s people with the change added to what they carry in, none below nil, each year's within what
         * the year can reach (the gifts of the five years before, s. 118.1(1) "total charitable gifts" (c)(i)(A); the
         * minimum tax of the seven, s. 120.2(1)(a)); the household's gifts on the first person's carry-in, a fall
         * taken off the first's, then the second's. A line 40427 claim within the carryover given is held to the new one.
         */
        Household into(Household year) {
            int y = year.year();
            var people = new ArrayList<PersonalTaxCase>();
            for (int i = 0; i < year.people().size(); i++) {
                PersonalTaxCase p = year.people().get(i);
                var carryovers = added(p.minimumTaxCarryovers(), minimumTax.get(i), y - 7, y);
                BigDecimal claim = p.minimumTaxCarryoverClaim();
                BigDecimal pool = carryovers.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                people.add(p.toBuilder()
                        .ownGiftsCarriedForward(added(p.ownGiftsCarriedForward(), ownGifts.get(i), y - 5, y))
                        .minimumTaxCarryovers(carryovers)
                        .minimumTaxCarryoverClaim(
                                claim == null || claim.compareTo(p.minimumTaxCarryover()) > 0 ? claim : claim.min(pool))
                        .tuitionCarriedForward(
                                p.tuitionCarriedForward().add(tuition.get(i)).max(BigDecimal.ZERO))
                        .ontarioTuitionCarriedForward(p.ontarioTuitionCarriedForward()
                                .add(provincialTuition.get(i))
                                .max(BigDecimal.ZERO))
                        .build());
            }
            for (var e : gifts.entrySet()) {
                int made = e.getKey();
                if (made < y - 5 || made >= y) {
                    continue;
                }
                BigDecimal change = e.getValue();
                for (int i = 0; i < people.size() && change.signum() != 0; i++) {
                    var carried = new java.util.TreeMap<>(people.get(i).donationsCarriedForward());
                    BigDecimal held = carried.getOrDefault(made, BigDecimal.ZERO);
                    BigDecimal moved = change.signum() > 0 ? change : change.max(held.negate());
                    change = change.subtract(moved);
                    put(carried, made, held.add(moved));
                    people.set(
                            i,
                            people.get(i).toBuilder()
                                    .donationsCarriedForward(carried)
                                    .build());
                }
            }
            return year.withPeople(people);
        }

        /** Whether each person of the two carries in the same, figure for figure. */
        static boolean sameCarryIns(Household a, Household b) {
            for (int i = 0; i < a.people().size(); i++) {
                PersonalTaxCase x = a.people().get(i);
                PersonalTaxCase y = b.people().get(i);
                BigDecimal xClaim = x.minimumTaxCarryoverClaim();
                BigDecimal yClaim = y.minimumTaxCarryoverClaim();
                if (!same(x.donationsCarriedForward(), y.donationsCarriedForward())
                        || !same(x.ownGiftsCarriedForward(), y.ownGiftsCarriedForward())
                        || !same(x.minimumTaxCarryovers(), y.minimumTaxCarryovers())
                        || (xClaim == null ? yClaim != null : yClaim == null || xClaim.compareTo(yClaim) != 0)
                        || x.tuitionCarriedForward().compareTo(y.tuitionCarriedForward()) != 0
                        || x.ontarioTuitionCarriedForward().compareTo(y.ontarioTuitionCarriedForward()) != 0) {
                    return false;
                }
            }
            return true;
        }

        private static boolean same(Map<Integer, BigDecimal> a, Map<Integer, BigDecimal> b) {
            return sum(a, negated(b)).isEmpty();
        }

        private static Map<Integer, BigDecimal> added(
                Map<Integer, BigDecimal> carried, Map<Integer, BigDecimal> change, int from, int to) {
            var out = new java.util.TreeMap<>(carried);
            change.forEach((made, amount) -> {
                if (made >= from && made < to) {
                    put(out, made, out.getOrDefault(made, BigDecimal.ZERO).add(amount));
                }
            });
            return out;
        }

        private static void put(Map<Integer, BigDecimal> carried, int made, BigDecimal amount) {
            if (amount.signum() > 0) {
                carried.put(made, amount);
            } else {
                carried.remove(made);
            }
        }

        private static Map<Integer, BigDecimal> sum(Map<Integer, BigDecimal> a, Map<Integer, BigDecimal> b) {
            var out = new java.util.TreeMap<>(a);
            b.forEach((k, v) -> out.merge(k, v, BigDecimal::add));
            out.values().removeIf(v -> v.signum() == 0);
            return out;
        }

        private static Map<Integer, BigDecimal> negated(Map<Integer, BigDecimal> a) {
            var out = new java.util.TreeMap<Integer, BigDecimal>();
            a.forEach((k, v) -> out.put(k, v.negate()));
            return out;
        }
    }

    private static boolean carriesTo(Case c, int offset, Household py) {
        var people = c.lossYear().people();
        for (int i = 0; i < Math.min(people.size(), py.people().size()); i++) {
            if (at(people.get(i).nonCapitalLossCarriedBack(), offset).signum() > 0
                    || at(people.get(i).netCapitalLossCarriedBack(), offset).signum() > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * s. 111(2): a person dying in the loss year has the year before it as the year "immediately preceding" the year
     * of death, before and after alike, so the change is the carry-back's alone; their spouse's year is as it was.
     * Reading: the as-last-assessed tax is the year's as the law has it with that fact (the reassessment's {@code
     * totalTaxBefore}), not as first filed.
     */
    public static Household asFiled(Case c, Household py) {
        if (py.year() != c.lossYear().year() - 1) {
            return py;
        }
        var lossYear = c.lossYear().returns();
        var people = new ArrayList<PersonalTaxCase>();
        for (int i = 0; i < py.people().size(); i++) {
            PersonalTaxCase person = py.people().get(i);
            boolean dies = i < lossYear.size() && lossYear.get(i).dateOfDeath() != null;
            people.add(dies ? person.toBuilder().diesNextYear(true).build() : person);
        }
        return py.withPeople(people);
    }

    /**
     * s. 111(1)(a) and (b), (3)(b): the loss added to the person's losses ({@code facts}) as a balance of its loss
     * year, a net capital loss at that year's rate (T4037 ch. 5); a claim the year gave (lines 25200, 25300) raised by
     * it only once the losses of the years before it that the year could deduct are deducted (non-capital: the whole
     * pool, s. 111(1)(a) having no income limit; net capital: what s. 111(1.1) or (2) let it deduct of the balances),
     * as the base, un-reworked return ({@code asReturn}) has them. A claim left out is the most the year can use of the
     * losses, the loss included. A given claim is raised by the whole loss, past the income too: a net capital loss by
     * what it adds to the most line 25300 may claim, at the year's rate (s. 111(1.1)(a): A x B/C; in the year of death
     * and the year before, past the s. 3(b) amount as it is, s. 111(2)(b)).
     */
    static PersonalTaxCase withCarriedBack(
            PersonalTaxCase facts,
            PersonalTaxCase asReturn,
            BigDecimal nonCapital,
            BigDecimal netCapital,
            int lossYear) {
        var after = facts.toBuilder();
        if (nonCapital.signum() > 0) {
            var balances = new java.util.TreeMap<>(facts.nonCapitalLosses());
            balances.merge(lossYear, nonCapital, BigDecimal::add);
            after.nonCapitalLosses(balances);
            BigDecimal claim = facts.nonCapitalLossesClaim();
            if (claim != null
                    && PersonalTaxModel.nonCapitalLossesClaimed(asReturn)
                                    .compareTo(PersonalTaxModel.nonCapitalLossesAvailable(asReturn))
                            >= 0) {
                after.nonCapitalLossesClaim(claim.add(nonCapital));
            }
        }
        if (netCapital.signum() > 0) {
            var balances = new java.util.TreeMap<>(facts.netCapitalLosses());
            balances.merge(lossYear, netCapital, BigDecimal::add);
            after.netCapitalLosses(balances);
            BigDecimal claim = facts.netCapitalLossesClaim();
            BigDecimal deductible = PersonalTaxModel.netCapitalLossesClaimed(
                    asReturn.toBuilder().netCapitalLossesClaim(null).build());
            // In the year before a death, after the year's own loss too (s. 111(3)(b)(ii)): the claim of the balances
            // carried in and the year's own each took all it could.
            boolean tookAll = PersonalTaxModel.dyingYear(asReturn)
                    ? PersonalTaxModel.netCapitalLossForYearDeducted(asReturn)
                                            .compareTo(PersonalTaxModel.netCapitalLoss(asReturn))
                                    >= 0
                            && PersonalTaxModel.carriedIn(asReturn)
                                            .compareTo(PersonalTaxModel.carriedIn(asReturn.toBuilder()
                                                    .netCapitalLossesClaim(null)
                                                    .build()))
                                    >= 0
                    : PersonalTaxModel.netCapitalLossesClaimed(asReturn).compareTo(deductible) >= 0;
            if (claim != null && tookAll) {
                var withLoss = asReturn.toBuilder().netCapitalLosses(balances).build();
                BigDecimal added = PersonalTaxModel.netCapitalLossesLimit(withLoss)
                        .subtract(PersonalTaxModel.netCapitalLossesLimit(asReturn));
                after.netCapitalLossesClaim(claim.add(added));
            }
        }
        return after.build();
    }

    /**
     * Each person's line 41500 (s. 117(2.1)): the lesser of the year's workers benefit, a couple's as the couple
     * shares it, and the advances (b) counts. Line 43500 adds it ({@link #totalTax} doesn't).
     */
    static List<BigDecimal> advancesAddedBack(Household h) {
        var couple = h.couple();
        if (couple == null) {
            var r = h.people().getFirst();
            return List.of(PersonalTaxModel.line(WorkersBenefitModel.single(r))
                    .min(WorkersBenefitModel.advancedWorkersBenefitLimit(r)));
        }
        var benefits = couple.workersBenefits();
        var limits = couple.advancedWorkersBenefitLimits();
        return List.of(
                PersonalTaxModel.line(benefits[0]).min(limits[0]),
                PersonalTaxModel.line(benefits[1]).min(limits[1]));
    }

    /**
     * T1 line 43500 before line 41500: the net federal tax (lines 41700 and 41800), the province's and the OAS
     * repayment, as the return writes them.
     */
    public static BigDecimal totalTax(PersonalTaxCase c) {
        Map<String, String> lines = PersonalTaxModel.compare(c);
        return new BigDecimal(lines.get("T1.42000"))
                .add(new BigDecimal(lines.get("ON428.90")))
                .add(new BigDecimal(lines.get("T1.23500")));
    }

    /**
     * The tax of the return's separate return of rights or things (s. 70(2)), as that return writes it; none where the
     * salary owed at death is on the final return or there is none.
     */
    public static @Nullable BigDecimal rightsOrThingsTax(PersonalTaxCase r) {
        return r.employmentOwedAtDeath().signum() > 0 && Boolean.TRUE.equals(r.electsRightsOrThings())
                ? new BigDecimal(PersonalTaxModel.compare(r).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                : null;
    }

    private static BigDecimal orNil(@Nullable BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    /**
     * Schedule 9 line 34000 as the return writes it: a final return's with the salary owed at death in it unless the
     * separate return is elected (s. 70(2)), whose own claim is apart.
     */
    public static BigDecimal giftsClaimed(PersonalTaxCase r) {
        return r.employmentOwedAtDeath().signum() > 0 && Boolean.TRUE.equals(r.electsRightsOrThings())
                ? FederalTaxModel.giftsClaimed(RightsOrThingsModel.finalReturn(r))
                : FederalTaxModel.giftsClaimed(filed(r));
    }

    /**
     * T1A Part 2's amount L: the year's non-capital loss, held to what (f) of s. 164(6) leaves the preceding years
     * ({@link PersonalTaxModel#nonCapitalLossToCarryBack}).
     */
    public static BigDecimal nonCapitalLoss(PersonalTaxCase c) {
        return PersonalTaxModel.nonCapitalLossToCarryBack(c);
    }

    /**
     * T1A Part 5's amount R: the year's net capital loss less what the year itself deducts of it (s. 111(2)), held to
     * what (f) of s. 164(6) leaves the preceding years ({@link PersonalTaxModel#netCapitalLossToCarryBack}).
     */
    public static BigDecimal netCapitalLoss(PersonalTaxCase c) {
        return PersonalTaxModel.netCapitalLossToCarryBack(c);
    }

    /**
     * The return as the model files it, for the amounts T1A reads off it (L, R) and the claims a reassessment raises:
     * s. 70(2) leaves the salary owed at death in the year-of-death income unless the separate return is elected, and
     * s. 111(8)'s non-capital loss is that income's.
     */
    public static PersonalTaxCase filed(PersonalTaxCase r) {
        return r.employmentOwedAtDeath().signum() > 0 && !Boolean.TRUE.equals(r.electsRightsOrThings())
                ? PersonalTaxModel.onFinalReturn(r)
                : r;
    }

    /** The preceding year {@code offset + 1} years before the loss year, if given. */
    public static @Nullable Household precedingYear(Case c, int offset) {
        int year = c.lossYear().year() - (offset + 1);
        return c.precedingYears().stream()
                .filter(py -> py.year() == year)
                .findFirst()
                .orElse(null);
    }

    /** Person {@code i}'s return of that year, if they filed it. */
    private static @Nullable PersonalTaxCase filedBy(Case c, int offset, int i) {
        Household py = precedingYear(c, offset);
        return py == null || i >= py.people().size() ? null : py.people().get(i);
    }

    private static BigDecimal at(List<BigDecimal> lines, int offset) {
        return offset < lines.size() ? lines.get(offset) : BigDecimal.ZERO;
    }
}
