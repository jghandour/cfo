package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.BoundaryRegions;
import com.jagsits.financial.common.specification.CollectsDifferences;
import com.jagsits.financial.common.specification.Differences;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.personal.CareCreditModel;
import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.FederalTaxModel;
import com.jagsits.financial.common.specification.personal.InstalmentsModel;
import com.jagsits.financial.common.specification.personal.LossCarryBackModel;
import com.jagsits.financial.common.specification.personal.MedicalExpenseSupplementModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxEngine;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.RightsOrThingsModel;
import com.jagsits.financial.common.specification.personal.Step6Model;
import com.jagsits.financial.common.specification.personal.T2125Model;
import com.jagsits.financial.common.specification.personal.WorkersBenefitModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The model's lines against the engine's for both single returns and couples, through the calculator's public entry
 * point. {@link #agreesWithTheModel} runs at the build's tries ({@code -Dspecification.cases}, 20,000 in
 * {@code -Plong-running}); its survey ({@code -Dspecification.survey=N}) tallies differences by field with count,
 * largest gap and shortest example; lines are compared for exact equality at each form's precision.
 */
class PersonalTaxComparisonTest implements WithAssertions {

    private static final Pattern FIGURES = Pattern.compile("model (-?[0-9.]+), engine (-?[0-9.]+)");

    @SuppressWarnings("unused")
    @BeforeAll
    static void survey() {
        String cases = System.getProperty("specification.survey");
        if (cases == null) {
            return;
        }
        var tally = new TreeMap<String, Integer>();
        var largest = new TreeMap<String, BigDecimal>();
        var example = new TreeMap<String, String>();
        long started = System.nanoTime();
        boolean losses = Boolean.getBoolean("specification.survey.losses");
        boolean retiring = Boolean.getBoolean("specification.survey.retiring");
        Arbitrary<?> drawn = losses ? lossCarryBacks() : retiring ? retiringWorkerHouseholds() : households();
        String only = System.getProperty("specification.survey.seeds");
        var seeds = only == null
                ? java.util.stream.LongStream.range(
                                Long.getLong("specification.survey.from", 0),
                                Long.getLong("specification.survey.from", 0) + Long.parseLong(cases))
                        .boxed()
                        .toList()
                : java.util.Arrays.stream(only.split(",")).map(Long::valueOf).toList();
        boolean each = Boolean.getBoolean("specification.survey.each");
        for (long seed : seeds) {
            Object h = drawn.sample(seed);
            List<String> found;
            try {
                found = h instanceof LossCarryBackModel.Case c
                        ? differences(c)
                        : differences((PersonalTaxGenerators.Household) h);
            } catch (RuntimeException e) {
                found = List.of("EXCEPTION: " + e);
                if (only != null) {
                    e.printStackTrace(System.out);
                }
            }
            if (each || only != null) {
                for (String d : found) {
                    System.out.println("SURVEY-SEED " + seed + ": " + d);
                }
                if (only != null) {
                    System.out.println("SURVEY-CASE " + seed + ": " + h);
                }
            }
            for (String d : found) {
                String field = d.substring(0, d.indexOf(':'));
                tally.merge(field, 1, Integer::sum);
                largestGap(largest, field, d);
                example.merge(field, "seed " + seed + ": " + d + " " + h, (a, b) -> a.length() <= b.length() ? a : b);
            }
        }
        System.out.println("SURVEY compared " + cases + " in " + (System.nanoTime() - started) / 1_000_000 + " ms");
        tally.forEach((field, count) -> System.out.println(
                "SURVEY " + field + ": " + count + ", largest " + largest.get(field) + "  e.g. " + example.get(field)));
    }

    private static void largestGap(Map<String, BigDecimal> largest, String field, String difference) {
        var figures = FIGURES.matcher(difference);
        if (figures.find()) {
            BigDecimal gap = new BigDecimal(figures.group(1))
                    .subtract(new BigDecimal(figures.group(2)))
                    .abs();
            largest.merge(field, gap, BigDecimal::max);
        }
    }

    /**
     * The kinds of request the one long-running comparison draws, weighted (docs/testing.md, A calculator, complete:
     * item 13).
     */
    sealed interface Subject {
        record OfHousehold(PersonalTaxGenerators.Household household) implements Subject {}

        record OfCarryBack(LossCarryBackModel.Case carryBack) implements Subject {}

        record OfClaimsLeftOut(PersonalTaxCase person) implements Subject {}

        record OfCoupleClaimsLeftOut(CoupleCase couple) implements Subject {}
    }

    // No edge cases: the households' draws weigh their own regions.
    @Property(edgeCases = false)
    @CollectsDifferences
    void agreesWithTheModel(@ForAll("subjects") Subject subject) {
        regions(subject).forEach(REGIONS::hit);
        switch (subject) {
            case Subject.OfHousehold(var h) -> Differences.of(differences(h));
            case Subject.OfCarryBack(var c) -> Differences.of(differences(c));
            case Subject.OfClaimsLeftOut(var c) -> Differences.of(claimsChosen(c));
            case Subject.OfCoupleClaimsLeftOut(var c) -> Differences.of(claimsChosen(c));
        }
    }

    /**
     * The statutory regions the draws must reach (docs/testing.md, Reference models: the comparison), each decided from
     * the case: a death in the year (a final return, ITA s. 70(1)) and the separate return of rights or things (s.
     * 70(2)); a couple's pension split (s. 60.03); a loss carried back (s. 111(1), T1A); binding minimum tax (s. 127.5,
     * T1 line 41700 > line 40600); a dependant (s. 118(1)(b) to (d), (b.1)) and tuition transferred to a supporter (s.
     * 118.8, 118.9); foreign tax (s. 126); tuition (s. 118.5, 118.61); gifts (s. 118.1); U.S. social security benefits
     * (s. 110(1)(h), the treaty's Article XVIII); CPP worked from pay (CPP Act s. 8) and an election to stop or exclude
     * (s. 12(1.1), 13(1)); split income (s. 120.4); a separation in the year (s. 118(5)); the claims left to the
     * calculator (s. 118.93); self-employment (a business, a business loss, a work space held to income, self-employed
     * earnings beside a salary); published year 2025 (14.5% rate and top-up credit); T4 slips (Schedule 8 Part 3 and
     * T2204); FHSA other income/deduction; divergent wage indexation with active payroll; and tiered capital gains
     * inclusion on positive gains.
     */
    private static final BoundaryRegions REGIONS = BoundaryRegions.of(
            "death",
            "separate return",
            "pension split",
            "loss carry-back",
            "minimum tax",
            "dependant",
            "tuition transferred",
            "foreign tax",
            "tuition",
            "gifts",
            "us social security",
            "cpp from pay",
            "cpp election",
            "split income",
            "separation",
            "claims left out",
            "business",
            "business loss",
            "work space limited by income",
            "self-employed beside a salary",
            "2025",
            "t4 slips",
            "fhsa",
            "divergent wages",
            "tiered inclusion",
            "disabled child care",
            "shareholder loan repaid",
            "foreign carrying charges",
            "gifted securities capital gains");

    @SuppressWarnings("unused")
    @AfterAll
    static void allBoundaryRegionsHit() {
        System.out.println("PersonalTaxComparisonTest boundary regions: " + REGIONS.snapshot());
        REGIONS.assertAllHitWhenCasesAtLeast(1_000);
    }

    /** The regions a subject reaches, each once. */
    private static java.util.Set<String> regions(Subject subject) {
        var hit = new java.util.LinkedHashSet<String>();
        switch (subject) {
            case Subject.OfHousehold(PersonalTaxGenerators.Household.Single(var person)) -> regions(person, hit);
            case Subject.OfHousehold(PersonalTaxGenerators.Household.Couple(var couple)) -> {
                regions(couple.firstReturnFacts(), hit);
                regions(couple.secondReturnFacts(), hit);
                if (couple.splitShare().signum() > 0) {
                    hit.add("pension split");
                }
                if (couple.childAge() != null || couple.parentIncome() != null) {
                    hit.add("dependant");
                }
            }
            case Subject.OfHousehold(PersonalTaxGenerators.Household.Pair(var first, var second)) -> {
                regions(first, hit);
                regions(second, hit);
            }
            case Subject.OfCarryBack ignored -> hit.add("loss carry-back");
            case Subject.OfClaimsLeftOut(var person) -> {
                hit.add("claims left out");
                regions(person, hit);
            }
            case Subject.OfCoupleClaimsLeftOut(var couple) -> {
                hit.add("claims left out");
                regions(couple.firstReturnFacts(), hit);
                regions(couple.secondReturnFacts(), hit);
                if (couple.splitShare().signum() > 0) {
                    hit.add("pension split");
                }
                if (couple.childAge() != null || couple.parentIncome() != null) {
                    hit.add("dependant");
                }
            }
        }
        return hit;
    }

    private static void regions(PersonalTaxCase c, java.util.Set<String> hit) {
        BigDecimal zero = BigDecimal.ZERO;
        if (c.dateOfDeath() != null && c.dateOfDeath().getYear() == c.year()) {
            hit.add("death");
        }
        if (Boolean.TRUE.equals(c.electsRightsOrThings())
                && (c.employmentOwedAtDeath().signum() > 0
                        || c.rightsOrThingsInEmployment().signum() > 0)) {
            hit.add("separate return");
        }
        if (c.splitPensionDeducted().signum() > 0 || c.splitPensionReceived().signum() > 0) {
            hit.add("pension split");
        }
        if (c.year() == 2025) {
            hit.add("2025");
        }
        if (!c.t4Slips().isEmpty()) {
            hit.add("t4 slips");
        }
        if (c.fhsaOtherIncome().signum() > 0 || c.fhsaDeduction().signum() > 0) {
            hit.add("fhsa");
        }
        if ((c.wageInflation() != null || !c.wageInflationByYear().isEmpty())
                && (c.payDeductionsWorked()
                        || !c.t4Slips().isEmpty()
                        || !c.businesses().isEmpty())) {
            hit.add("divergent wages");
        }
        if (c.inclusionChange() != null
                && c.year() >= c.inclusionChange().from()
                && c.inclusionChange().lowerRateUpTo().signum() > 0
                && c.inclusionChange().lowerRate() != null
                && PersonalTaxModel.totalCapitalGains(c).signum() > 0) {
            hit.add("tiered inclusion");
        }
        if (!c.finalReturn() && PersonalTaxModel.refusals(c).isEmpty()) {
            try {
                var fed = FederalTaxModel.lines(c);
                if (new BigDecimal(fed.get("T1.41700")).compareTo(new BigDecimal(fed.get("T1.40600"))) > 0) {
                    hit.add("minimum tax");
                }
            } catch (IllegalStateException ignored) {
                // open election in claims-left-out subject
            }
        }
        if (c.childAge() != null || c.secondChildAge() != null || c.adultDependantIncome() != null) {
            hit.add("dependant");
        }
        if (c.tuitionFromChild().signum() > 0 || c.tuitionDesignated().signum() > 0) {
            hit.add("tuition transferred");
        }
        if (PersonalTaxModel.totalForeignTaxPaid(c).signum() > 0) {
            hit.add("foreign tax");
        }
        if (c.tuitionFees().signum() > 0 || c.tuitionCarriedForward().signum() > 0) {
            hit.add("tuition");
        }
        if (c.donations().signum() > 0 || c.ownGifts().signum() > 0) {
            hit.add("gifts");
        }
        if (c.usSocialSecurityBenefits().signum() > 0) {
            hit.add("us social security");
        }
        if (c.payDeductionsWorked()) {
            hit.add("cpp from pay");
        }
        if (c.cppElectedToStop() != null) {
            hit.add("cpp election");
        }
        if (c.splitEligibleDividends()
                        .add(c.splitNonEligibleDividends())
                        .add(c.splitOtherIncome())
                        .compareTo(zero)
                > 0) {
            hit.add("split income");
        }
        if (c.separatedInYear()) {
            hit.add("separation");
        }
        if ((c.childDisabled()
                        && c.childAge() != null
                        && c.childAge() < 18
                        && PersonalTaxModel.childCareForDisabledChild(c, true).signum() > 0)
                || (c.secondChildDisabled()
                        && c.secondChildAge() != null
                        && c.secondChildAge() < 18
                        && PersonalTaxModel.childCareForDisabledChild(c, false).signum() > 0)) {
            hit.add("disabled child care");
        }
        if (c.shareholderLoanRepaid().signum() > 0) {
            hit.add("shareholder loan repaid");
        }
        if (c.foreignCarryingCharges().signum() > 0) {
            hit.add("foreign carrying charges");
        }
        if (c.giftedSecuritiesCapitalGains().signum() > 0) {
            hit.add("gifted securities capital gains");
        }
        if (c.businesses().isEmpty()) {
            return;
        }
        hit.add("business");
        if (T2125Model.netIncomes(c).stream().anyMatch(net -> net.signum() < 0)) {
            hit.add("business loss");
        }
        if (c.businesses().stream()
                .map(T2125Model::lines)
                .anyMatch(l -> l.line7M().compareTo(l.line7N()) > 0)) {
            hit.add("work space limited by income");
        }
        if (c.employmentIncome().signum() > 0) {
            hit.add("self-employed beside a salary");
        }
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<Subject> subjects() {
        return Arbitraries.frequencyOf(
                Tuple.of(30, households().map(Subject.OfHousehold::new)),
                Tuple.of(5, retiringWorkerHouseholds().map(Subject.OfHousehold::new)),
                Tuple.of(15, lossCarryBacks().map(Subject.OfCarryBack::new)),
                Tuple.of(3, PersonalTaxGenerators.claimsLeftToTheCalculator().map(Subject.OfClaimsLeftOut::new)),
                Tuple.of(
                        1,
                        PersonalTaxGenerators.coupleClaimsLeftToTheCalculator()
                                .map(Subject.OfCoupleClaimsLeftOut::new)));
    }

    /**
     * s. 118.93 where the request leaves both returns' claims to the calculator: the Act leaves the split among lawful
     * ones to the legal representative, so the model, choosing nothing, holds the engine's choice to the law. Both
     * returns' claims are read from the response: the final return's lines and the separate return's
     * (rightsOrThingsCredits and its ON428), every line s. 118.93 lists, federal and Ontario's, each against the
     * election the response reports for it, and the gifts each return claims where the request leaves them out (the
     * elections "Schedule 9 line 34000" and "ITA s. 70(2), Schedule 9 line 34000"), so the model works the claims the
     * engine made, its convention filling none of them; then the case so claimed is compared as given: the model
     * refuses a claim past the taxpayer's entitlement or the listed credits together past one return's total, and works
     * every figure that follows (the separate return's lines and tax, the supplement). And the choice is held to the
     * ways of the request's convention the model can work without a search (docs/model/personal-tax.md, Conventions, s.
     * 118.93's one total): the final return's claims given with every line left out, and the same with its s. 118.2
     * amount nil, each beside the separate return's claims absent, the gifts and the year's own loss as the engine
     * claimed them; the tax on both returns of the claims the engine made, less the payments they deem, is no more than
     * either way's (a way the model refuses is none).
     */
    static List<String> claimsChosen(PersonalTaxCase c) {
        var engine = PersonalTaxEngine.compare(c);
        // The model works the refusals with every claim on the final return (it chooses nothing, and fails where it
        // would have to): s. 118.93's own refusals, of claims the request doesn't give, are none of the request's.
        var model = new ArrayList<String>();
        for (String field : PersonalTaxModel.refusals(
                withClaims(c, PersonalTaxCase.SeparateReturnClaims.builder().build(), null))) {
            String path = field.startsWith("people[") || field.startsWith("dependants[") ? field : "people[0]." + field;
            if (!path.startsWith("people[0].finalReturnClaims")
                    && !path.startsWith("people[0].rightsOrThingsReturn.claims")) {
                model.add(path);
            }
        }
        var refused = refusalsExact(model, List.of(engine));
        if (refused != null) {
            return refused;
        }
        var differences = new ArrayList<String>();
        var chosen = readChosenClaims(c, engine, "", differences);
        var past = PersonalTaxModel.refusals(chosen);
        if (!past.isEmpty()) {
            differences.add("s. 118.93: the engine's claims refused: " + String.join("; ", past));
            return differences;
        }
        differences.addAll(returnDifferences(chosen, engine));
        // Both taxes as the model works them, the choice's on the claims the engine made (its lines the engine's, by
        // the comparison above): one measure for both, where the engine's line 42000 holds line 41500 too.
        BigDecimal chosenTax = PersonalTaxModel.taxWithRightsOrThings(PersonalTaxModel.exactLines(chosen));
        BigDecimal separateGiftsChosen = chosenOrNull(engine, CHOSEN_SEPARATE + GIFTS);
        conventionWays(chosen).forEach((name, onFinal) -> {
            var wayOptions = new ArrayList<PersonalTaxCase>();
            wayOptions.add(withClaims(chosen, onFinal, null));
            if (separateGiftsChosen != null) {
                wayOptions.add(withClaims(
                        chosen,
                        onFinal,
                        PersonalTaxCase.SeparateReturnClaims.builder()
                                .giftsClaimed(separateGiftsChosen)
                                .build()));
            }
            for (var way : wayOptions) {
                if (PersonalTaxModel.refusals(way).isEmpty()) {
                    BigDecimal wayTax = PersonalTaxModel.taxWithRightsOrThings(PersonalTaxModel.exactLines(way));
                    if (chosenTax.compareTo(wayTax) > 0) {
                        differences.add("s. 118.93: the engine's choice leaves " + chosenTax + " of tax, more than the "
                                + wayTax + " of the convention's way " + name);
                        break;
                    }
                }
            }
        });
        return differences;
    }

    /**
     * Same as {@link #claimsChosen(PersonalTaxCase)} for a couple where at least one spouse dies with rights or things
     * elected and both returns' claims left to the calculator.
     */
    static List<String> claimsChosen(CoupleCase couple) {
        var engine = PersonalTaxEngine.compare(couple);
        boolean firstOpen = openSeparateClaims(couple.first());
        boolean secondOpen = openSeparateClaims(couple.second());
        var withoutClaims = couple.withPeople(
                firstOpen
                        ? withClaims(
                                couple.first(),
                                PersonalTaxCase.SeparateReturnClaims.builder().build(),
                                null)
                        : couple.first(),
                secondOpen
                        ? withClaims(
                                couple.second(),
                                PersonalTaxCase.SeparateReturnClaims.builder().build(),
                                null)
                        : couple.second());
        var model = new ArrayList<String>();
        for (String field : withoutClaims.refusals()) {
            boolean firstClaim = firstOpen
                    && (field.startsWith("people[0].finalReturnClaims")
                            || field.startsWith("people[0].rightsOrThingsReturn.claims"));
            boolean secondClaim = secondOpen
                    && (field.startsWith("people[1].finalReturnClaims")
                            || field.startsWith("people[1].rightsOrThingsReturn.claims"));
            if (!firstClaim && !secondClaim) {
                model.add(field);
            }
        }
        var refused = refusalsExact(model, engine);
        if (refused != null) {
            return refused;
        }
        var differences = new ArrayList<String>();
        var chosenFirst =
                firstOpen ? readChosenClaims(couple.first(), engine.get(0), "first.", differences) : couple.first();
        var chosenSecond =
                secondOpen ? readChosenClaims(couple.second(), engine.get(1), "second.", differences) : couple.second();
        var chosen = couple.withPeople(chosenFirst, chosenSecond);
        var past = chosen.refusals();
        if (!past.isEmpty()) {
            differences.add("s. 118.93: the engine's claims refused: " + String.join("; ", past));
            return differences;
        }
        differences.addAll(returnDifferences(chosen, engine));
        BigDecimal chosenTax = coupleTaxWithRightsOrThings(chosen);
        var firstWays = personWayOptions(chosenFirst, firstOpen, engine.get(0));
        var secondWays = personWayOptions(chosenSecond, secondOpen, engine.get(1));
        for (var fw : firstWays.entrySet()) {
            for (var sw : secondWays.entrySet()) {
                for (var p1 : fw.getValue()) {
                    for (var p2 : sw.getValue()) {
                        var way = chosen.withPeople(p1, p2);
                        if (way.refusals().isEmpty()) {
                            BigDecimal wayTax = coupleTaxWithRightsOrThings(way);
                            if (chosenTax.compareTo(wayTax) > 0 && filedLawfully(way, firstOpen, secondOpen)) {
                                differences.add("s. 118.93: the engine's choice leaves " + chosenTax
                                        + " of household tax, more than the " + wayTax + " of the convention's way "
                                        + fw.getKey() + " / " + sw.getKey());
                                return differences;
                            }
                        }
                    }
                }
            }
        }
        return differences;
    }

    /**
     * Whether a couple's convention way stays lawful when its filed claims are made explicit: in a dual-death couple
     * with a shared donation pool, the first spouse's convention fill runs before the second spouse's separate return
     * draws from the pool and can double-count pool gifts room under s. 118.93; such a way is not a lawful competitor.
     */
    private static boolean filedLawfully(CoupleCase way, boolean firstOpen, boolean secondOpen) {
        if (!firstOpen || !secondOpen) {
            return true;
        }
        var firstFiled = withFiledClaims(way.first(), PersonalTaxModel.exactLines(way.firstReturn()));
        var secondFiled = withFiledClaims(way.second(), PersonalTaxModel.exactLines(way.secondReturn()));
        return way.withPeople(firstFiled, secondFiled).refusals().isEmpty();
    }

    private static PersonalTaxCase withFiledClaims(PersonalTaxCase person, Map<String, String> lines) {
        String s = RightsOrThingsModel.SEPARATE;
        var finalBuilder = PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(amount(lines, "T1.31600"))
                .disabilityAmountTransferredFromDependant(amount(lines, "T1.31800"))
                .allowableMedicalExpenses(amount(lines, "T1.33200"))
                .canadaEmploymentAmount(amount(lines, "T1.31260"))
                .tuitionAmount(amount(lines, "T1.32300"))
                .tuitionTransferredFromChild(amount(lines, "T1.32400"))
                .homeBuyersAmount(amount(lines, "T1.31270"))
                .adoptionExpenses(amount(lines, "T1.31300"))
                .pensionAmount(amount(lines, "T1.31400"))
                .cppEiAmounts(
                        amount(lines, "T1.30800").add(amount(lines, "T1.31000")).add(amount(lines, "T1.31200")))
                .ontarioDisabilityAmount(amount(lines, "ON428.58440"))
                .ontarioDependantDisabilityAmount(amount(lines, "ON428.58480"))
                .ontarioMedicalExpenses(amount(lines, "ON428.58769"))
                .ontarioTuitionAmount(amount(lines, "ON428.58560"))
                .ontarioAdoptionExpenses(amount(lines, "ON428.58330"))
                .ontarioPensionAmount(amount(lines, "ON428.58360"))
                .ontarioCppEiAmounts(amount(lines, "ON428.58240")
                        .add(amount(lines, "ON428.58280"))
                        .add(amount(lines, "ON428.58300")));
        var separateBuilder = PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(amount(lines, s + "T1.31600"))
                .disabilityAmountTransferredFromDependant(amount(lines, s + "T1.31800"))
                .allowableMedicalExpenses(amount(lines, s + "T1.33200"))
                .canadaEmploymentAmount(amount(lines, s + "T1.31260"))
                .tuitionAmount(amount(lines, s + "T1.32300"))
                .tuitionTransferredFromChild(amount(lines, s + "T1.32400"))
                .homeBuyersAmount(amount(lines, s + "T1.31270"))
                .adoptionExpenses(amount(lines, s + "T1.31300"))
                .pensionAmount(amount(lines, s + "T1.31400"))
                .cppEiAmounts(amount(lines, s + "T1.30800, 31000 and 31200"))
                .giftsClaimed(
                        person.rightsOrThingsClaims() == null
                                ? null
                                : person.rightsOrThingsClaims().giftsClaimed())
                .ontarioDisabilityAmount(amount(lines, s + "ON428.58440"))
                .ontarioDependantDisabilityAmount(amount(lines, s + "ON428.58480"))
                .ontarioMedicalExpenses(amount(lines, s + "ON428.58769"))
                .ontarioTuitionAmount(amount(lines, s + "ON428.58560"))
                .ontarioAdoptionExpenses(amount(lines, s + "ON428.58330"))
                .ontarioPensionAmount(amount(lines, s + "ON428.58360"))
                .ontarioCppEiAmounts(amount(lines, s + "ON428.58240, 58280 and 58300"));
        return withClaims(person, finalBuilder.build(), separateBuilder.build());
    }

    private static boolean openSeparateClaims(PersonalTaxCase p) {
        return Boolean.TRUE.equals(p.electsRightsOrThings())
                && p.finalReturnClaims() == null
                && p.rightsOrThingsClaims() == null;
    }

    private static Map<String, PersonalTaxCase.SeparateReturnClaims> conventionWays(PersonalTaxCase c) {
        var ways = new LinkedHashMap<String, PersonalTaxCase.SeparateReturnClaims>();
        ways.put(
                "with every line left out",
                PersonalTaxCase.SeparateReturnClaims.builder().build());
        if (c.medicalExpenses().signum() > 0 || !c.ownMedicalExpenses().isEmpty()) {
            ways.put(
                    "with line 33200 nil on the final return",
                    PersonalTaxCase.SeparateReturnClaims.builder()
                            .allowableMedicalExpenses(BigDecimal.ZERO)
                            .ontarioMedicalExpenses(BigDecimal.ZERO)
                            .build());
        }
        if (c.netFederalSupplements().signum() > 0
                || c.usSocialSecurityBenefits().signum() > 0) {
            ways.put(
                    "with s. 110 nil on the final return",
                    PersonalTaxCase.SeparateReturnClaims.builder()
                            .otherPaymentsDeduction(BigDecimal.ZERO)
                            .treatyExemptDeduction(BigDecimal.ZERO)
                            .usSocialSecurityDeduction(BigDecimal.ZERO)
                            .build());
        }
        return ways;
    }

    private static Map<String, List<PersonalTaxCase>> personWayOptions(
            PersonalTaxCase chosen, boolean open, Map<String, String> engine) {
        var out = new LinkedHashMap<String, List<PersonalTaxCase>>();
        if (!open) {
            out.put("unchanged", List.of(chosen));
            return out;
        }
        BigDecimal separateGiftsChosen = chosenOrNull(engine, CHOSEN_SEPARATE + GIFTS);
        conventionWays(chosen).forEach((name, onFinal) -> {
            var options = new ArrayList<PersonalTaxCase>();
            options.add(withClaims(chosen, onFinal, null));
            if (separateGiftsChosen != null) {
                options.add(withClaims(
                        chosen,
                        onFinal,
                        PersonalTaxCase.SeparateReturnClaims.builder()
                                .giftsClaimed(separateGiftsChosen)
                                .build()));
            }
            out.put(name, options);
        });
        return out;
    }

    private static BigDecimal coupleTaxWithRightsOrThings(CoupleCase c) {
        var first = PersonalTaxModel.exactLines(c.firstReturn());
        var second = PersonalTaxModel.exactLines(c.secondReturn());
        var cwb = c.workersBenefits();
        BigDecimal firstTax = PersonalTaxModel.taxWithRightsOrThings(first)
                .add(new BigDecimal(first.getOrDefault(PersonalTaxModel.WORKERS_BENEFIT, "0")))
                .subtract(cwb[0]);
        BigDecimal secondTax = PersonalTaxModel.taxWithRightsOrThings(second)
                .add(new BigDecimal(second.getOrDefault(PersonalTaxModel.WORKERS_BENEFIT, "0")))
                .subtract(cwb[1]);
        return firstTax.add(secondTax);
    }

    private static PersonalTaxCase readChosenClaims(
            PersonalTaxCase c, Map<String, String> engine, String prefix, List<String> differences) {
        var local = new ArrayList<String>();
        for (var listed : LISTED) {
            BigDecimal onFinal = BigDecimal.ZERO;
            for (String line : listed.lines()) {
                onFinal = onFinal.add(amount(engine, line));
            }
            compareChosen(CHOSEN_118_93 + listed.election(), onFinal, engine, local);
            compareChosen(
                    CHOSEN_SEPARATE + CHOSEN_118_93 + listed.election(),
                    amount(engine, RightsOrThingsModel.SEPARATE + listed.separate()),
                    engine,
                    local);
        }
        String s = RightsOrThingsModel.SEPARATE;
        BigDecimal final25000 = amount(engine, "T1.25000");
        BigDecimal sep25000 = amount(engine, s + "T1.25000");
        BigDecimal final25600f = amount(engine, "T1.25600.f");
        BigDecimal sep25600f = amount(engine, s + "T1.25600.f");
        BigDecimal final25600h = amount(engine, "T1.25600.h");
        BigDecimal sep25600h = amount(engine, s + "T1.25600.h");
        var s110Amounts = List.of(
                List.of(final25000, sep25000), List.of(final25600f, sep25600f), List.of(final25600h, sep25600h));
        for (int i = 0; i < S110_LINES.size(); i++) {
            var line = S110_LINES.get(i);
            BigDecimal onFinal = s110Amounts.get(i).get(0);
            BigDecimal onSep = s110Amounts.get(i).get(1);
            if (onFinal.add(onSep).signum() > 0) {
                compareChosen(CHOSEN_114_2 + line.election(), onFinal, engine, local);
                compareChosen(CHOSEN_SEPARATE + CHOSEN_114_2 + line.election(), onSep, engine, local);
            }
        }
        if (prefix.isEmpty()) {
            differences.addAll(local);
        } else {
            differences.addAll(prefixed(prefix, local));
        }
        BigDecimal finalGifts = chosenOrNull(engine, PersonalTaxEngine.CHOSEN + GIFTS);
        BigDecimal ownLoss = c.netCapitalLossForYearClaimed() == null
                ? chosenOrNull(engine, PersonalTaxEngine.CHOSEN + OWN_NET_CAPITAL_LOSS)
                : null;
        var claimed =
                finalGifts == null ? c : c.toBuilder().giftsClaim(finalGifts).build();
        var finalBuilder = PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(amount(engine, "T1.31600"))
                .disabilityAmountTransferredFromDependant(amount(engine, "T1.31800"))
                .allowableMedicalExpenses(amount(engine, "T1.33200"))
                .canadaEmploymentAmount(amount(engine, "T1.31260"))
                .tuitionAmount(amount(engine, "T1.32300"))
                .tuitionTransferredFromChild(amount(engine, "T1.32400"))
                .homeBuyersAmount(amount(engine, "T1.31270"))
                .adoptionExpenses(amount(engine, "T1.31300"))
                .pensionAmount(amount(engine, "T1.31400"))
                .cppEiAmounts(amount(engine, "T1.30800")
                        .add(amount(engine, "T1.31000"))
                        .add(amount(engine, "T1.31200")))
                .ontarioDisabilityAmount(amount(engine, "ON428.58440"))
                .ontarioDependantDisabilityAmount(amount(engine, "ON428.58480"))
                .ontarioMedicalExpenses(amount(engine, "ON428.58769"))
                .ontarioTuitionAmount(amount(engine, "ON428.58560"))
                .ontarioAdoptionExpenses(amount(engine, "ON428.58330"))
                .ontarioPensionAmount(amount(engine, "ON428.58360"))
                .ontarioCppEiAmounts(amount(engine, "ON428.58240")
                        .add(amount(engine, "ON428.58280"))
                        .add(amount(engine, "ON428.58300")));
        var separateBuilder = PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(amount(engine, s + "T1.31600"))
                .disabilityAmountTransferredFromDependant(amount(engine, s + "T1.31800"))
                .allowableMedicalExpenses(amount(engine, s + "T1.33200"))
                .canadaEmploymentAmount(amount(engine, s + "T1.31260"))
                .tuitionAmount(amount(engine, s + "T1.32300"))
                .tuitionTransferredFromChild(amount(engine, s + "T1.32400"))
                .homeBuyersAmount(amount(engine, s + "T1.31270"))
                .adoptionExpenses(amount(engine, s + "T1.31300"))
                .pensionAmount(amount(engine, s + "T1.31400"))
                .cppEiAmounts(amount(engine, s + "T1.30800, 31000 and 31200"))
                .giftsClaimed(chosenOrNull(engine, CHOSEN_SEPARATE + GIFTS))
                .ontarioDisabilityAmount(amount(engine, s + "ON428.58440"))
                .ontarioDependantDisabilityAmount(amount(engine, s + "ON428.58480"))
                .ontarioMedicalExpenses(amount(engine, s + "ON428.58769"))
                .ontarioTuitionAmount(amount(engine, s + "ON428.58560"))
                .ontarioAdoptionExpenses(amount(engine, s + "ON428.58330"))
                .ontarioPensionAmount(amount(engine, s + "ON428.58360"))
                .ontarioCppEiAmounts(amount(engine, s + "ON428.58240, 58280 and 58300"));
        if (final25000.add(sep25000).signum() > 0) {
            finalBuilder.otherPaymentsDeduction(final25000);
            separateBuilder.otherPaymentsDeduction(sep25000);
        }
        if (final25600f.add(sep25600f).signum() > 0) {
            finalBuilder.treatyExemptDeduction(final25600f);
            separateBuilder.treatyExemptDeduction(sep25600f);
        }
        if (final25600h.add(sep25600h).signum() > 0) {
            finalBuilder.usSocialSecurityDeduction(final25600h);
            separateBuilder.usSocialSecurityDeduction(sep25600h);
        }
        return withClaims(
                ownLoss == null
                        ? claimed
                        : claimed.toBuilder()
                                .netCapitalLossForYearClaimed(ownLoss)
                                .build(),
                finalBuilder.build(),
                separateBuilder.build());
    }

    /**
     * Four cases the comparison printed (seeds 3239693002179425466 and 1153623566768606412 at 20,000 tries), kept under
     * {@code personal-tax/specification/}: both returns' claims left to the calculator beside gifts and medical
     * expenses, where the split once chosen left $5.95 to $42.75 more tax than a way of the convention filed as a
     * request (the ways the calculator weighed gave the separate return's gifts the room before the final return's
     * lines, or kept line 33200 off the separate return). The convention's ways are weighed as a request gives them.
     */
    @Test
    void theSplitChosenLeavesNoMoreTaxThanAWayOfTheConvention() throws java.io.IOException {
        for (String name : List.of(
                "claims-left-out-estate-gifts-beside-the-final-returns-lines-case.txt",
                "claims-left-out-own-gifts-beside-the-final-returns-lines-case.txt",
                "claims-left-out-gifts-carried-in-beside-the-final-returns-lines-case.txt",
                "claims-left-out-medical-on-the-separate-return-case.txt")) {
            PersonalTaxCase c;
            try (var in = getClass().getResourceAsStream("/personal-tax/specification/" + name)) {
                c = com.jagsits.financial.common.specification.RecordText.read(
                        new String(
                                java.util.Objects.requireNonNull(in, name).readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8),
                        PersonalTaxCase.class);
            }
            assertThat(claimsChosen(c)).as(name).isEmpty();
        }
    }

    /** One of s. 118.93's listed lines: its election's words, the final return's lines, the separate return's key. */
    private record Listed(String election, List<String> lines, String separate) {}

    /** Every listed line the response reports a chosen claim of, federal and Ontario's. */
    private static final List<Listed> LISTED = List.of(
            new Listed("T1 line 33200", List.of("T1.33200"), "T1.33200"),
            new Listed("T1 line 31600", List.of("T1.31600"), "T1.31600"),
            new Listed("T1 line 31800", List.of("T1.31800"), "T1.31800"),
            new Listed("T1 line 31260", List.of("T1.31260"), "T1.31260"),
            new Listed("T1 line 31400", List.of("T1.31400"), "T1.31400"),
            new Listed(
                    "T1 lines 30800, 31000 and 31200",
                    List.of("T1.30800", "T1.31000", "T1.31200"),
                    "T1.30800, 31000 and 31200"),
            new Listed("T1 line 31300", List.of("T1.31300"), "T1.31300"),
            new Listed("T1 line 31270", List.of("T1.31270"), "T1.31270"),
            new Listed("ON428 line 58769", List.of("ON428.58769"), "ON428.58769"),
            new Listed("ON428 line 58440", List.of("ON428.58440"), "ON428.58440"),
            new Listed("ON428 line 58480", List.of("ON428.58480"), "ON428.58480"),
            new Listed("ON428 line 58360", List.of("ON428.58360"), "ON428.58360"),
            new Listed(
                    "ON428 lines 58240, 58280 and 58300",
                    List.of("ON428.58240", "ON428.58280", "ON428.58300"),
                    "ON428.58240, 58280 and 58300"),
            new Listed("ON428 line 58330", List.of("ON428.58330"), "ON428.58330"));

    private static final List<Listed> S110_LINES = List.of(
            new Listed("T1 line 25000", List.of("T1.25000"), "T1.25000"),
            new Listed("T1 line 25600 (s. 110(1)(f)(i))", List.of("T1.25600.f"), "T1.25600.f"),
            new Listed("T1 line 25600 (s. 110(1)(h))", List.of("T1.25600.h"), "T1.25600.h"));

    private static final String CHOSEN_118_93 = "ITA s. 118.93, ";
    private static final String CHOSEN_114_2 = "ITA s. 114.2, ";
    private static final String GIFTS = "Schedule 9 line 34000";
    private static final String OWN_NET_CAPITAL_LOSS = "T1 line 25300, the year's own net capital loss";
    private static final String CHOSEN_SEPARATE = PersonalTaxEngine.CHOSEN + "ITA s. 70(2), ";

    private static PersonalTaxCase withClaims(
            PersonalTaxCase c,
            PersonalTaxCase.SeparateReturnClaims onFinal,
            PersonalTaxCase.@Nullable SeparateReturnClaims onSeparate) {
        return c.toBuilder()
                .finalReturnClaims(onFinal)
                .rightsOrThingsClaims(onSeparate)
                .build();
    }

    /**
     * An election the response reports against the lines it wrote: the request leaves every listed line of both
     * returns out, so each is reported, its amount the line as filed; one not reported is a difference.
     */
    private static void compareChosen(
            String election, BigDecimal lines, Map<String, String> engine, List<String> differences) {
        String key = election.startsWith(PersonalTaxEngine.CHOSEN) ? election : PersonalTaxEngine.CHOSEN + election;
        if (!engine.containsKey(key)) {
            differences.add(key + ": not reported, the lines "
                    + PersonalTaxModel.line(lines).toPlainString());
            return;
        }
        BigDecimal reported = amount(engine, key);
        if (reported.compareTo(lines) != 0) {
            differences.add(key + ": the lines " + PersonalTaxModel.line(lines).toPlainString() + ", reported "
                    + reported.toPlainString());
        }
    }

    /** An election the response reports, its amount; none where it reports none (the request gave the claim). */
    private static @Nullable BigDecimal chosenOrNull(Map<String, String> lines, String election) {
        String found = lines.get(election);
        return found == null ? null : new BigDecimal(found);
    }

    private static BigDecimal amount(Map<String, String> lines, String line) {
        String found = lines.get(line);
        return found == null || found.equals("absent") ? BigDecimal.ZERO : new BigDecimal(found);
    }

    /**
     * Household survey seed 50037446 (the fixture
     * {@code infirm-parents-excess-on-the-separate-return-claiming-a-case.txt}): 2026, the second dies February 1, the
     * first (18 at the year's end, supporting them) June 3 with $26,917.56 of salary owed at death elected onto a
     * separate return; an infirm child of 16 and an infirm parent of 80 with $26,420 of income at home. The final
     * return claims (b) for the parent at nil past the basic personal amount, (d)'s $8,773 - ($26,420 - $20,601) =
     * $2,954 barred by s. 118(4)(c) and given as (e)'s excess (line 30425). The separate return claims (a), nil on the
     * spouse's income: s. 70(2)(c) gives it the deductions "to which the taxpayer was entitled", and its claim of (a)
     * is another person's (s. 70(2)(a)), so the final return's entitlement to (b) stands there, the parent's (d) barred
     * and (e)'s $2,954 deducted (docs/model/personal-tax.md, the separate return). Worked from the law (after both
     * figures were seen): 14% of $26,917.56, $3,768.46, less 14% of $16,452 + $2,740 ((b.1), the child) + $2,954,
     * $3,100.44, and the gifts' $1,220.47, $28.00 + 29% of $1,020.47, $323.94: $344.08; Ontario's tax is within its
     * reduction, nil. The model left (e) out once the separate return claimed (a), $757.64.
     */
    @Test
    void anInfirmParentsExcessStaysOnTheSeparateReturnClaimingTheSpouseAmount() throws java.io.IOException {
        var h = fixture("infirm-parents-excess-on-the-separate-return-claiming-a-case.txt");
        var couple = ((PersonalTaxGenerators.Household.Couple) h).couple();
        assertThat(PersonalTaxEngine.compare(couple).getFirst().get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("344.08");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * The same on household survey seed 95012672 (the fixture {@code
     * infirm-parents-excess-on-the-separate-return-claiming-a-seed-95012672-case.txt}): a survivor whose separate
     * return claims (a), their infirm parent claimed under (b) on the final return; the parent's (e) excess there too
     * leaves no tax (the model, before: $598.77).
     */
    @Test
    void anInfirmParentsExcessStaysOnTheSeparateReturnOfASurvivor() throws java.io.IOException {
        var h = fixture("infirm-parents-excess-on-the-separate-return-claiming-a-seed-95012672-case.txt");
        var couple = ((PersonalTaxGenerators.Household.Couple) h).couple();
        assertThat(PersonalTaxEngine.compare(couple).getFirst().get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("0.00");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Taxation Act, 2007 s. 21(2)'s B on a 2026 single (the fixture
     * {@code ontario-foreign-tax-credit-gifted-securities-case.txt}): $1,575,708.87 of gifted securities' gains (s.
     * 38(a.1)) and gifts far past the income put the federal tax under s. 127.5, and the Ontario dividend tax credit
     * ($13,547.95) is past the tax before it. s. 21(4) para. 2's tax otherwise payable leaves out s. 19.1's credit and
     * s. 19.2's additional tax, so it is the tax before them: line 8's $31,718.54 less line 50's $26,167.55, $5,550.99
     * (no surtax, carryover, reduction or split income). Worked from the law: E, $26,719.26 less s. 20(12)'s $1,068.60,
     * $25,650.66, over F, the income, $302,390.21, gives B $470.87; A is C, $4,007.89 less the s. 20(12) $1,068.60 (s.
     * 126(7)), $2,939.29, less s. 21(3)'s D, the special foreign tax credit $1,959.53: $979.76. Line 82 is B, $470.87.
     * The engine took the tax after the dividend tax credit, floored at nil, with the credit added back, $13,547.95,
     * and allowed A in full.
     */
    @Test
    void anOntarioForeignTaxCreditsTaxOtherwisePayableIsTheTaxBeforeTheDividendTaxCredit() throws java.io.IOException {
        var h = fixture("ontario-foreign-tax-credit-gifted-securities-case.txt");
        var person = ((PersonalTaxGenerators.Household.Single) h).person();
        assertThat(PersonalTaxEngine.compare(person).get("ON428.82")).isEqualTo("470.87");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Try 1774 of a 20,000-case run, seed 4089466104641948640 (the fixture {@code
     * separate-return-gifts-beside-a-final-return-claim-past-the-gifts-case.txt}): a couple, the second's final return
     * claiming $15,294.22 of gifts, a cent past the household's $15,294.21, refused, their separate return of rights
     * or things claiming none. The separate return's claim is held to the gifts with the final return's as filed:
     * line 9's limit on the return as the year files it, $15,174.68, so the two are within the gifts and the nil
     * claim stands. The engine had read the limit from the return's income alone, before the deductions a filing
     * settles ($19,160.86), counted the whole claim and refused the separate return's too.
     */
    @Test
    void aSeparateReturnsGiftsAreHeldBesideTheFinalReturnsClaimAsTheYearFilesIt() throws java.io.IOException {
        assertThat(differences(fixture("separate-return-gifts-beside-a-final-return-claim-past-the-gifts-case.txt")))
                .isEmpty();
    }

    /**
     * Try 15987 of a 20,000-case run, seed 2172385210272293174 (the fixture {@code
     * gifts-overdrawn-beside-a-separate-return-both-dying-case.txt}): a 2026 couple both dying in the year, with
     * $15,500.50 of the household's gifts and $5,783.86 of the second's own carried in. The first claims $10,473.79,
     * the second $10,810.57 on the final return and $5,783.86 on an elected separate return of rights or things:
     * $21,284.36 of the household's gifts past their own, so all three claims are refused. The year as given doesn't
     * file (the two returns' credits are past s. 118.93's cap), and the engine had then read the second's line 9 limit
     * from its income alone, before the split pension a filing settles: nil in place of $19,166.64, the final return's
     * claim counted as none, and only the cap refused. The separate return's Canada employment amount is refused too,
     * the taxpayer's being nil with no employment income on the final return (s. 70(2)(c)).
     */
    @Test
    void giftsOverdrawnAreRefusedThoughTheYearAsGivenDoesNotFile() throws java.io.IOException {
        var h = fixture("gifts-overdrawn-beside-a-separate-return-both-dying-case.txt");
        var couple = ((PersonalTaxGenerators.Household.Couple) h).couple();
        assertThat(couple.giftsRefusals())
                .containsExactly(
                        "people[0].giftsClaimed",
                        "people[1].giftsClaimed",
                        "people[1].rightsOrThingsReturn.claims.giftsClaimed");
        assertThat(PersonalTaxEngine.compare(couple).getFirst().get(PersonalTaxEngine.REFUSED))
                .isEqualTo("people[0].giftsClaimed; people[1].giftsClaimed;"
                        + " people[1].rightsOrThingsReturn.claims.canadaEmploymentAmount;"
                        + " people[1].rightsOrThingsReturn.claims.giftsClaimed");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Try 9436 of a 20,000-case run, seed 2091963916989178541 (the fixture {@code
     * separate-return-medical-beside-us-social-security-case.txt}): a 2026 single dying December 31 with $29,545.15 of
     * salary owed at death on a s. 70(2) separate return, $12,763.55 of U.S. social security benefits and $2,876.00 of
     * medical expenses, the separate return claiming $1,714.31 of them, the final return none. The separate return's
     * entitlement is the taxpayer's (s. 70(2)(c)), C 3% of the final return's net income, the benefits in it (pay
     * $8,342.18 less the moving expenses it holds, the OAS pension $1,781.63 and the benefits): under $15,000, so C
     * under $450 and the claim within it; s. 118.93 holds the listed lines together to one return's, whose Canada
     * employment amount alone ($1,471 on the salary owed) leaves room. The claim stands.
     */
    @Test
    void aSeparateReturnsMedicalThresholdIsTheFinalReturnsBesideUsSocialSecurityBenefits() throws java.io.IOException {
        var h = fixture("separate-return-medical-beside-us-social-security-case.txt");
        var person = ((PersonalTaxGenerators.Household.Single) h).person();
        assertThat(PersonalTaxModel.refusals(person))
                .doesNotContain("rightsOrThingsReturn.claims.allowableMedicalExpenses");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Retiring-worker survey seed 1362 (the fixture
     * {@code separate-return-medical-without-the-disability-supports-deduction-case.txt}): a 2029 single dying July 5
     * with $11,420.17 of salary owed at death on a s. 70(2) separate return, a $14,077.05 disability supports deduction
     * and a $26,672.85 RRSP deduction, the separate return claiming $25,350.81 of medical expenses, the final return
     * none, neither return the disability amount. The separate return's entitlement is the taxpayer's s. 118.2(1)
     * amount on the final return's income (s. 70(2)(c)): the deductions take its net income to nil, so C is nil and the
     * amount $16,510.30 (the attendant and nursing home, line 33099) plus the child's $8,840.51 (line 33199),
     * $25,350.81: the claim stands, a cent more is past it. s. 118.93's total doesn't bind: one return would claim the
     * disability amount too, which neither return claims here. (On the separate return's own income C would be 3% of
     * $11,420.17, $342.61, and the claim refused, the reading not taken.)
     */
    @Test
    void aSeparateReturnsMedicalClaimIsTheFinalReturnsAmount() throws java.io.IOException {
        var h = fixture("separate-return-medical-without-the-disability-supports-deduction-case.txt");
        var person = ((PersonalTaxGenerators.Household.Single) h).person();
        assertThat(PersonalTaxModel.refusals(person)).isEmpty();
        assertThat(differences(h)).isEmpty();
        var rc = java.util.Objects.requireNonNull(person.rightsOrThingsClaims());
        var pastIt = person.toBuilder()
                .rightsOrThingsClaims(rc.toBuilder()
                        .allowableMedicalExpenses(new BigDecimal("25350.82"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(pastIt))
                .containsExactly("rightsOrThingsReturn.claims.allowableMedicalExpenses");
        assertThat(differences(pastIt)).isEmpty();
    }

    /**
     * Carry-back survey seed 588, drawn with the year before's gift carry-back (the fixture {@code
     * separate-return-gifts-cap-on-the-claims-made-case.txt}, the loss year's couple without the carry-back's fields):
     * a 2029 couple, both dying, each with an elected separate return, $266,586.92 of the second's gifts, the gift
     * claims left out. The returns as worked claim $186,685.23 on the second's final return and none on the first's.
     * s. 118.93 caps "the total of all deductions claimed in all those returns" against one return's: the first's
     * returns claim no gift, so nothing of theirs is past it, and only the dependant's provincial claimant is refused.
     * The model's cap read the first's final return with the household's whole pool merged in, $266,586.92 of gifts it
     * never claims, against the $79,901.69 the second's claim leaves, and refused the separate return's claims.
     */
    @Test
    void aSeparateReturnsCapCountsTheGiftsTheFinalReturnClaims() throws java.io.IOException {
        var h = fixture("separate-return-gifts-cap-on-the-claims-made-case.txt");
        var couple = ((PersonalTaxGenerators.Household.Couple) h).couple();
        assertThat(PersonalTaxEngine.compare(couple).getFirst().get(PersonalTaxEngine.REFUSED))
                .isEqualTo("dependants[1].claims.provincialEligibleDependantClaimantId");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Household survey seed 472 (the fixture {@code minimum-tax-carryover-in-the-year-of-death-case.txt}): a single
     * person dying 2026-12-31 with $1,028,848.19 of gifted securities' gains, $6,361.94 of minimum tax carried in and
     * $2,044.98 claimed on line 40427. s. 127.55(c) switches off s. 127.5 alone, so s. 120.2(1)(b)(ii) still takes s.
     * 127.51's minimum amount off what the line may deduct. Worked from the law after both figures were seen: adjusted
     * taxable income $1,440,493.87 (T691 line 93, 30% of the gifted gains in it) less the $181,440 exemption, at 20.5%,
     * less half the $3,058.92 of credits, about $256,600, is past (b)(i), the regular tax less the dividend tax credit
     * without the tax on split income, about $213,800: line 40427 is nil. The engine had read the minimum amount nil in
     * the year of death and deducted the $2,044.98.
     */
    @Test
    void theYearOfDeathsMinimumTaxCarryoverStopsAtTheMinimumAmount() throws java.io.IOException {
        var h = fixture("minimum-tax-carryover-in-the-year-of-death-case.txt");
        var person = ((PersonalTaxGenerators.Household.Single) h).person();
        assertThat(PersonalTaxEngine.compare(person).get("T1.40427")).isEqualTo("0.00");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Comparison try 440 at seed 2958613100603334967, a loss carry-back's preceding year (the fixture {@code
     * us-social-security-state-tax-under-minimum-tax-case.txt}): 2026, the second spouse with $12,836.03 of U.S. social
     * security benefits, all of which a state taxed for $72.93, no T5 foreign income, and gifted securities' gains
     * putting the federal tax under s. 127.5. The state's tax less its part relating to s. 110(1)(f)(i)'s 15% ($10.94,
     * s. 126(7) "non-business-income tax" (i)) is $61.99, all credited on line 40500 (the taxed benefits, a separate
     * source by s. 126(6)(c), less that 15% are the qualifying income, s. 126(9)(a)(i)), and the special foreign tax
     * credit is that credit (s. 127.54(2)(a): (b) is nil, a state's tax being neither s. 127.54(1)'s foreign taxes
     * nor its benefits foreign income there). Taxation
     * Act, 2007 s. 19.2(3.1)'s H is what "would be determined under Division E ... to be the individual's tax payable",
     * Division E taking s. 126's credit off: line 72 is $7,885.78.
     */
    @Test
    void aStatesTaxOnUsSocialSecurityIsCreditedInDivisionEsTaxUnderMinimumTax() throws java.io.IOException {
        var h = fixture("us-social-security-state-tax-under-minimum-tax-case.txt");
        var couple = ((PersonalTaxGenerators.Household.Couple) h).couple();
        var second = PersonalTaxEngine.compare(couple).get(1);
        assertThat(second.get("T1.40500")).isEqualTo("61.99");
        assertThat(second.get("ON428.72")).isEqualTo("7885.78");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * Taxation Act, 2007 s. 21(2)'s B, "multiplying the tax otherwise payable ... by the ratio of E to F", on survey
     * try 909 (the fixture {@code ontario-foreign-tax-credit-ratio-above-one-case.txt}): a 2026 single under the
     * minimum tax, $53,754.55 of foreign income and $8,063.18 of tax on it, $428.09 deducted under s. 20(12), whose
     * RRSP deduction and carrying charges take the net income to $38,101.51. E, $53,326.46, over F, that income and the
     * $1,589.60 of split income, $39,691.11, is 1.3435: nothing in the words caps it. The tax otherwise payable (s.
     * 21(4) para. 2, without ss. 19.1 and 19.2) is the split income's tax alone, $326.34, the credits taking the rest
     * to nil, so B is $438.45, less than A and the tax it comes off: line 82. The engine capped the ratio at 1, as
     * T2209 note (2) has it, and credited $326.34.
     */
    @Test
    void anOntarioForeignTaxCreditsRatioIsNotCappedAtOne() throws java.io.IOException {
        var h = fixture("ontario-foreign-tax-credit-ratio-above-one-case.txt");
        var person = ((PersonalTaxGenerators.Household.Single) h).person();
        assertThat(PersonalTaxEngine.compare(person).get("ON428.82")).isEqualTo("438.45");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * ITA s. 152(6)(c) reassessment of a year in which the taxpayer died with a separate return of rights or things:
     * the reassessment keeps both returns' s. 118.93 claims as filed.
     */
    @Test
    void section152ReassessmentKeepsDeceasedTwoReturnsClaimsAsFiled() {
        var yearOfDeath2025 = PersonalTaxCase.nothing()
                .year(2025)
                .age(55)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2025-06-30"))
                .interest(new BigDecimal("40000"))
                .employmentIncome(new BigDecimal("20000"))
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .electsRightsOrThings(true)
                .medicalExpenses(new BigDecimal("6000"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("2000"))
                        .ontarioMedicalExpenses(new BigDecimal("2000"))
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("1000"))
                        .ontarioMedicalExpenses(new BigDecimal("1000"))
                        .build())
                .build();
        var lossYear2026 = PersonalTaxCase.nothing()
                .year(2026)
                .age(56)
                .rentalIncome(new BigDecimal("-10000"))
                .nonCapitalLossCarriedBack(List.of(new BigDecimal("10000")))
                .build();
        assertThat(differences(LossCarryBackModel.Case.single(lossYear2026, List.of(yearOfDeath2025))))
                .isEmpty();
    }

    /**
     * ITA s. 118.93 with the year's own net capital loss claimed under s. 111(2): a separate-return claim past the
     * combined s. 118.93 cap is refused identically by the model and the engine even when s. 111(2) lowers the final
     * return's taxable income.
     */
    @Test
    void refusedSeparateReturnClaimsBesideYearsOwnNetCapitalLoss() {
        var deceased = PersonalTaxCase.nothing()
                .year(2026)
                .age(60)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .interest(new BigDecimal("50000"))
                .capitalGains(new BigDecimal("-20000"))
                .netCapitalLossForYearClaimed(new BigDecimal("10000"))
                .employmentOwedAtDeath(new BigDecimal("25000"))
                .electsRightsOrThings(true)
                .medicalExpenses(new BigDecimal("5000"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("3500"))
                        .ontarioMedicalExpenses(new BigDecimal("3500"))
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("3500"))
                        .ontarioMedicalExpenses(new BigDecimal("3500"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(deceased)).isNotEmpty();
        assertThat(differences(new PersonalTaxGenerators.Household.Single(deceased)))
                .isEmpty();
    }

    /**
     * ITA s. 118.8 survivor's transfer (Schedule 2) beside a deceased spouse's s. 70(2) separate return: B and C read
     * the deceased's final return with its listed lines as filed (s. 118.93).
     */
    @Test
    void survivorsTransferReadsDeceasedFinalReturnsListedLinesAsFiled() {
        var deceased = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .interest(new BigDecimal("18000"))
                .pensionIncome(new BigDecimal("3000"))
                .disability(true)
                .employmentOwedAtDeath(new BigDecimal("25000"))
                .electsRightsOrThings(true)
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(new BigDecimal("5000"))
                        .pensionAmount(new BigDecimal("1000"))
                        .ontarioDisabilityAmount(new BigDecimal("5000"))
                        .ontarioPensionAmount(new BigDecimal("1000"))
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(new BigDecimal("5000"))
                        .pensionAmount(new BigDecimal("1000"))
                        .ontarioDisabilityAmount(new BigDecimal("5000"))
                        .ontarioPensionAmount(new BigDecimal("1000"))
                        .build())
                .build();
        var survivor = PersonalTaxCase.nothing()
                .year(2026)
                .age(68)
                .interest(new BigDecimal("80000"))
                .build();
        var couple = new CoupleCase(
                deceased,
                survivor,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                false,
                null,
                false,
                null,
                null,
                null,
                false);
        assertThat(differences(new PersonalTaxGenerators.Household.Couple(couple)))
                .isEmpty();
    }

    /**
     * s. 126(1)(b)'s share above 1 (a 2026 single, $60,000 of foreign interest taxed $9,000, a $30,000 RRSP deduction
     * outside (ii)(A)(III)): (i) $60,000 is of (ii) $30,000 twice, so the limit is twice the tax otherwise payable,
     * $1,896.72 ($4,200 on the taxable income less $2,303.28 of credits); the credit still comes off that tax alone,
     * $1,896.72, the cap at 1 never binding federally (the tax the credit comes off, after the dividend tax credit, is
     * at most the tax otherwise payable). Ontario's B, twice $859.06, is likewise held to the tax, $859.06.
     */
    @Test
    void aForeignShareAboveOneCreditsNoMoreThanTheTax() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .interest(new BigDecimal("60000"))
                .foreignIncome(new BigDecimal("60000"))
                .foreignTaxPaid(new BigDecimal("9000"))
                .rrspDeduction(new BigDecimal("30000"))
                .build();
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get("T1.40500")).isEqualTo("1896.72");
        assertThat(engine.get("ON428.82")).isEqualTo("859.06");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * The same s. 21(2) ratio on survey try 484 (the fixture {@code
     * ontario-foreign-tax-credit-ratio-above-one-under-minimum-tax-case.txt}): a 2026 single under the minimum tax with
     * $190,348.56 of foreign interest, whose RRSP deduction ($34,361.50) and carrying charges take the net income to
     * $177,333.48: E over F is 1.0734. The tax otherwise payable (s. 21(4) para. 2, without s. 19.2's $39,346.21) is
     * line 8's $15,687.74 less the $8,987.13 of credits, with the surtax, $176.52: $6,877.13. B is $7,381.86, under A
     * ($28,552.28 less s. 21(3)'s D, the special foreign tax credit $19,034.85) and the tax it comes off: line 82. The
     * engine, capping the ratio at 1, credited $6,877.13.
     */
    @Test
    void anOntarioForeignTaxCreditsRatioAboveOneUnderTheMinimumTax() throws java.io.IOException {
        var h = fixture("ontario-foreign-tax-credit-ratio-above-one-under-minimum-tax-case.txt");
        var person = ((PersonalTaxGenerators.Household.Single) h).person();
        assertThat(PersonalTaxEngine.compare(person).get("ON428.82")).isEqualTo("7381.86");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * The amount deductible under ITA s. 126(1), read by s. 127.54(2)(a) ("all amounts deductible under section 126")
     * and Taxation Act, 2007 s. 21(3)'s D, against the amount deducted (line 40500): the fixture {@code
     * ontario-foreign-tax-credit-ratio-above-one-case.txt}, a 2026 single under the minimum tax, with $1,000 of foreign
     * tax, none deducted under s. 20(12) and the credit claimed in full. s. 126(7)'s tax otherwise payable, before the
     * dividend tax credit, is s. 120.4(3)'s floor with no D, the split income's $524.57, and the share $53,754.55 over
     * $40,119.20, so (b) is $702.86, the deductible amount; nothing is left for it after the dividend tax credit, so
     * nothing is deducted. The special credit is the greater of $702.86 and (b)'s $666.67 (2/3 of $1,000), $702.86, and
     * Ontario's A is $1,000 less it: line 82 $297.14. Read as the tax left, the deductible amount was nil, the special
     * credit $666.67 and line 82 $333.33.
     */
    @Test
    void theSpecialForeignTaxCreditAndOntariosDReadTheAmountDeductible() throws java.io.IOException {
        var person = ((PersonalTaxGenerators.Household.Single)
                        fixture("ontario-foreign-tax-credit-ratio-above-one-case.txt"))
                .person().toBuilder()
                        .foreignTaxPaid(new BigDecimal("1000"))
                        .foreignTaxDeducted(BigDecimal.ZERO)
                        .foreignTaxCreditClaimed(null)
                        .build();
        var engine = PersonalTaxEngine.compare(person);
        assertThat(engine.get("T1.40500")).isEqualTo("0.00");
        assertThat(engine.get("T691.Part 4 line 11")).isEqualTo("702.86");
        assertThat(engine.get("ON428.82")).isEqualTo("297.14");
        assertThat(differences(person)).isEmpty();
    }

    /**
     * Taxation Act, 2007 s. 21(2)'s D, "deductible ... under subsection 126 (1)", where no minimum tax applies (the
     * fixture {@code ontario-foreign-tax-credit-d-reads-the-deductible-amount-case.txt}, a 2029 single whose credits
     * leave no federal tax for the credit to come off): the deductible amount is $473.24 (on 2027's published amounts
     * indexed, 2026-12-16; $476.84 on 2026's), none deducted, so A is the $634.55 of creditable tax less $473.24,
     * $161.31, less than B: line 82. Read as the amount deducted, D was nil and
     * A $634.55.
     */
    @Test
    void anOntarioForeignTaxCreditsDIsTheAmountDeductible() throws java.io.IOException {
        var h = fixture("ontario-foreign-tax-credit-d-reads-the-deductible-amount-case.txt");
        var engine = PersonalTaxEngine.compare(((PersonalTaxGenerators.Household.Single) h).person());
        assertThat(engine.get("T1.40500")).isEqualTo("0.00");
        assertThat(engine.get("ON428.82")).isEqualTo("161.31");
        assertThat(differences(h)).isEmpty();
    }

    /**
     * The federal and Ontario foreign shares on their own incomes (survey try 9378 at 20,000, the fixture {@code
     * ontario-foreign-share-on-income-floored-with-split-income-case.txt}): a 2030 couple whose first spouse has
     * $11,697.35 of split income and an RRSP deduction and carrying charges that take the rest of the income past nil.
     * ITA s. 126(1)(b)(ii)'s income without s. 20(1)(ww) is s. 3 worked anew, nil, so the federal share and the amount
     * deductible are nil; TA 2007 s. 21(2)'s F is the income earned in Ontario, nil, with the split income added, so
     * Ontario's share is positive, and with D nil its credit is A, the $75.72 the $6.51 deducted under s. 20(12) leaves
     * of the $82.23, within B and the tax above s. 12.1(4)'s floor. The engine took both shares on the floored income
     * with the split income added: the federal deductible amount took all of C and Ontario's credit was nil.
     */
    @Test
    void theFederalAndOntarioForeignSharesOnTheirOwnIncomes() throws java.io.IOException {
        var h = fixture("ontario-foreign-share-on-income-floored-with-split-income-case.txt");
        var couple = ((PersonalTaxGenerators.Household.Couple) h).couple();
        assertThat(PersonalTaxEngine.compare(couple).getFirst().get("ON428.82")).isEqualTo("75.72");
        assertThat(differences(h)).isEmpty();
    }

    /** A household the survey printed, kept under {@code personal-tax/specification/} ({@code RecordText}). */
    private PersonalTaxGenerators.Household fixture(String name) throws java.io.IOException {
        try (var in = getClass().getResourceAsStream("/personal-tax/specification/" + name)) {
            return com.jagsits.financial.common.specification.RecordText.read(
                    new String(
                            java.util.Objects.requireNonNull(in, name).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8),
                    PersonalTaxGenerators.Household.class);
        }
    }

    /**
     * s. 3: more of any income is never less net income. Not on a final return with salary owed at death: s. 70(2)'s
     * election is the person's, and more income can make the separate return worth electing, moving the salary off
     * this one.
     */
    @Property(tries = Tries.NORMAL)
    void moreIncomeIsNeverLessNetIncome(@ForAll("singles") PersonalTaxCase c) {
        Assume.that(c.employmentOwedAtDeath().signum() == 0);
        Assume.that(PersonalTaxModel.refusals(c).isEmpty());
        var more = c.toBuilder()
                .interest(c.interest().add(BigDecimal.valueOf(1_000)))
                .build();
        assertThat(PersonalTaxModel.netIncome(more)).isGreaterThanOrEqualTo(PersonalTaxModel.netIncome(c));
        assertThat(new BigDecimal(PersonalTaxEngine.compare(more).get(PersonalTaxModel.NET_INCOME)))
                .isGreaterThanOrEqualTo(
                        new BigDecimal(PersonalTaxEngine.compare(c).get(PersonalTaxModel.NET_INCOME)));
    }

    @Property(tries = Tries.NORMAL)
    void moreFamilyIncomeIsNeverAHigherCareRate(
            @ForAll("familyIncomes") BigDecimal income, @ForAll("familyIncomeRises") BigDecimal more) {
        assertThat(CareCreditModel.credit(BigDecimal.ONE, income.add(more)))
                .isLessThanOrEqualTo(CareCreditModel.credit(BigDecimal.ONE, income));
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<BigDecimal> familyIncomes() {
        return Arbitraries.bigDecimals().between(BigDecimal.ZERO, new BigDecimal("200000"));
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<BigDecimal> familyIncomeRises() {
        return Arbitraries.bigDecimals().between(BigDecimal.ZERO, new BigDecimal("10000"));
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxGenerators.Household> households() {
        return PersonalTaxGenerators.households();
    }

    /**
     * CPP worked from pay where a CPT30, its revocation or a retirement pension's first year reaches it
     * (PayDeductionsModel), drawn as a branch of {@link #subjects()}.
     */
    static Arbitrary<PersonalTaxGenerators.Household> retiringWorkerHouseholds() {
        return PersonalTaxGenerators.retiringWorkers().map(PersonalTaxGenerators.Household.Single::new);
    }

    /**
     * Carry-back seed 5241069894794484025, try 17,169 (the fixture {@code
     * minimum-tax-claim-within-the-reassessed-carryover-case.txt}): the loss year, 2030, claims $5,848.01 on line 40427
     * with $5,848.00 of 2024's additional tax given as carried over; its net capital loss carried back to 2028, whose
     * deduction (b) holds, leaves $82.85 more of it undeducted there, passed over by 2029's nil claim, so s.
     * 120.2(1)(a)'s "portion ... that was not deducted ... for a taxation year preceding the particular year" is
     * $5,930.85 and the claim within it. 2027's net capital losses claim, a cent past its losses, is refused, and
     * changes nothing the 2030 carryover reads. The engine refused the 2030 claim too, reading the carryover as given
     * once a preceding year refused.
     */
    @Test
    void aMinimumTaxClaimWithinTheReassessedCarryoverStandsBesideAPrecedingYearsRefusal() throws java.io.IOException {
        LossCarryBackModel.Case c;
        String name = "minimum-tax-claim-within-the-reassessed-carryover-case.txt";
        try (var in = getClass().getResourceAsStream("/personal-tax/specification/" + name)) {
            c = com.jagsits.financial.common.specification.RecordText.read(
                    new String(
                            java.util.Objects.requireNonNull(in, name).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8),
                    LossCarryBackModel.Case.class);
        }
        assertThat(String.join("; ", LossCarryBackModel.refusals(c)))
                .isEqualTo("people[0].t3Slips[0].qualifyingPensionIncome; "
                        + "precedingYears[2].people[0].netCapitalLossesClaimed");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back seed 1196 of the survey's draw at this example's commit (the fixture
     * {@code minimum-tax-claim-within-the-carryover-reworked-without-refused-claims-case.txt}): the loss year, 2029,
     * claims $1,911.18 on line 40427 with $1,000.00 of 2027's additional tax given as carried over; its net capital
     * loss carried back to 2028 leaves more of 2027's $50,000 undeducted there (2028's claim left out). 2028 claims a
     * cent of non-capital losses it hasn't and 2027's T3 slip a cent of qualifying pension income past its other
     * income, each refused. docs/testing.md, Reference models: the loss year's pool is the one the years leave reworked
     * with each refused claim as none, $1,911.18, the claim within it; reworked with the cent claimed, $1,911.17, it
     * would be past.
     */
    @Test
    void aMinimumTaxClaimIsHeldToTheCarryoverThePrecedingYearsLeaveWithoutTheirRefusedClaims()
            throws java.io.IOException {
        LossCarryBackModel.Case c;
        String name = "minimum-tax-claim-within-the-carryover-reworked-without-refused-claims-case.txt";
        try (var in = getClass().getResourceAsStream("/personal-tax/specification/" + name)) {
            c = com.jagsits.financial.common.specification.RecordText.read(
                    new String(
                            java.util.Objects.requireNonNull(in, name).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8),
                    LossCarryBackModel.Case.class);
        }
        assertThat(LossCarryBackModel.lossYearRefiled(c).people().getFirst().minimumTaxCarryover())
                .isEqualByComparingTo("1911.17");
        assertThat(String.join("; ", LossCarryBackModel.refusals(c)))
                .isEqualTo("precedingYears[0].people[0].nonCapitalLossesClaimed; "
                        + "precedingYears[1].people[0].t3Slips[0].qualifyingPensionIncome");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Preceding-years seed 8185961380190348320, try 10,016 (the fixture
     * {@code t1032-amount-kept-where-a-slip-is-not-given-case.txt}): the loss year, 2029, claims $1,044.85 on line
     * 40427 with $1,000.00 of 2027's additional tax given as carried over; its net capital loss carried back to 2028
     * leaves more of 2027's $50,000 undeducted there. 2028's T3 slip gives the spouse $8,073.42 of qualifying pension
     * income past their other income, refused, and their T1032 splits $9,800.21. Read with the slip's line not given,
     * the eligible pension income falls to $53,177.87, but the split stays the $9,800.21 the joint election specifies
     * (s. 60.03(1) "split-pension amount"), within half of it: 2028 then leaves $23,292.38 of 2027's undeducted, the
     * loss year $1,044.84, and the claim a cent past it is refused. The model had read the split as its share of the
     * eligible pension income, $8,508.46, and the pool a cent more.
     */
    @Test
    void aRefusedFieldReadAsNotGivenLeavesTheT1032sAmount() throws java.io.IOException {
        LossCarryBackModel.Case c;
        String name = "t1032-amount-kept-where-a-slip-is-not-given-case.txt";
        try (var in = getClass().getResourceAsStream("/personal-tax/specification/" + name)) {
            c = com.jagsits.financial.common.specification.RecordText.read(
                    new String(
                            java.util.Objects.requireNonNull(in, name).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8),
                    LossCarryBackModel.Case.class);
        }
        assertThat(LossCarryBackModel.lossYearPools(c).people().getFirst().minimumTaxCarryover())
                .isEqualByComparingTo("1044.84");
        assertThat(LossCarryBackModel.refusals(c)).contains("people[0].minimumTaxCarryoverClaimed");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back seed 2618214634003797818, try 6,485 of 12,000 (the fixture
     * {@code minimum-tax-claim-past-the-carryover-the-gifts-carried-back-leave-case.txt}): a final return of 2029
     * claims $8,326.01 on line 40427 with $8,326.00 of 2025's additional tax given as carried over, carries net capital
     * losses back to 2028 and 2027 (the third year's line refused: 2026 not filed) and $376,426.26 of gifts back to
     * 2028. 2028 as last assessed: minimum amount $169,106.85, basic federal tax $84,385.35, additional tax (s.
     * 120.2(3)) $84,721.50. Reassessed for the losses alone: $168,437.37 less $83,307.64, $85,129.73, $408.23 more.
     * With the gifts too, their credit takes the basic federal tax to nil but 4/5 of it (s. 127.531(c)) takes more off
     * the minimum amount, to $80,477.42: $80,477.42 additional tax, $4,244.08 less than as assessed, none of 2028's in
     * the carryover the request gives to take it from. s. 120.2(1)(a) reads the years as reassessed, gifts and losses
     * together ("not deducted ... for a taxation year preceding the particular year"), so the carryover is 2025's
     * $8,326.00 alone and the claim, a cent past it, is refused. The model had held the claim to the carryover the
     * losses alone leave, $8,734.23, assuming the gifts could only raise it.
     */
    @Test
    void aMinimumTaxClaimIsHeldToTheCarryoverTheGiftsCarriedBackLeave() throws java.io.IOException {
        var c = carryBackFixture("minimum-tax-claim-past-the-carryover-the-gifts-carried-back-leave-case.txt");
        assertThat(LossCarryBackModel.lossYearPools(c).people().getFirst().minimumTaxCarryovers())
                .isEqualTo(java.util.Map.of(2025, new java.math.BigDecimal("8326.00")));
        assertThat(String.join("; ", LossCarryBackModel.refusals(c)))
                .isEqualTo("people[0].lossCarryback.netCapitalLossToThirdYear; people[0].minimumTaxCarryoverClaimed; "
                        + "people[0].netCapitalLossForYearClaimed");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back try 264 of a comparison run (the fixture {@code gift-carry-back-past-a-nil-limit-case.txt}): the
     * person dies in 2029, $1,154.16 of the household's gifts of the year made by them, and gives 2028's line 34000 as
     * $1,690.01; 2028, assessed at $0.00 with $4,011.00 of 2024's own gifts carried in, has no net income, so line 9's
     * limit is nil ("total gifts" (a)(ii)) and the claim, taken to it, is the line as assessed: no rise, nothing
     * carried back and nothing asked under s. 152(4), so not refused. The model had refused it as a rise within the
     * earlier gifts (s. 118.1(2.1)), comparing the claim as given.
     */
    @Test
    void aYearBeforeClaimTheLimitTakesToTheLineAsAssessedIsNoRise() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-past-a-nil-limit-case.txt");
        assertThat(String.join("; ", LossCarryBackModel.refusals(c)))
                .isEqualTo("people[0].giftsClaimed; precedingYears[2].people[0].claimsSpouseAmount");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * The same with none of the household's gifts of 2029 made by the person, so no gifts of the year of death: the
     * $1,690.01 claim, taken to 2028's nil limit, is the line as assessed, raising nothing, so not refused as a raise
     * with nothing to carry back (s. 152(6)(c)). Both sides had refused it, comparing the claim as given.
     */
    @Test
    void aYearBeforeClaimTheLimitTakesToTheLineAsAssessedStandsWithNoGiftsOfTheYear() throws java.io.IOException {
        var given = carryBackFixture("gift-carry-back-past-a-nil-limit-case.txt");
        var c = new LossCarryBackModel.Case(
                LossCarryBackModel.Household.of(given.lossYear().people().getFirst().toBuilder()
                        .giftsMadeByThem(BigDecimal.ZERO)
                        .build()),
                given.precedingYears(),
                given.lawChange());
        assertThat(String.join("; ", LossCarryBackModel.refusals(c)))
                .isEqualTo("people[0].giftsClaimed; precedingYears[2].people[0].claimsSpouseAmount");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back try 13086 of the 20,000-case run, seed 1624469713198209064 (the fixture {@code
     * gift-carry-back-with-a-refused-separate-return-claim-case.txt}): the person dies December 31, 2029, their rental
     * loss leaving the final return no net income, so its $4,330.37 claim is filed at line 9's nil limit, claiming none
     * of the household's 2026 and 2027 gifts carried in; the rights or things return's $1,015 is within the gifts the
     * final return leaves (its claim counted as filed, nil), but past the taxpayer's limit, which s. 70(2)(c) carries
     * over: line 9 on the final return's net income, nil (s. 118.1(1) "total gifts" (a)(ii)); its Canada employment
     * amount is past the taxpayer's too, the final return having no employment income. Both are refused.
     * 2028's line 34000 is given as $11,820.67 (s. 118.1(1) "total charitable gifts" (c)(i)(B)): its $971.28 as
     * assessed, the $9,849.39 of 2025's, 2027's and 2028's pooled gifts it left that the year of death claims none of,
     * and the $1,000 of 2029's made by the person. The engine had worked what the year before may take from the year
     * of death's claims as given, since the year refuses (the final return's whole $4,330.37, so $2,709.10 of 2027's
     * gone: $9,111.57), and refused the claim; a refused claim is none claimed and a claim past the limit is claimed to
     * it (docs/testing.md, Reference models), so it is now worked from the year filed with what it refuses read as not
     * given.
     */
    @Test
    void aYearBeforeClaimTakesTheGiftsTheYearOfDeathFilesNoneOf() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-with-a-refused-separate-return-claim-case.txt");
        String refused = "people[0].rightsOrThingsReturn.claims.canadaEmploymentAmount;"
                + " people[0].rightsOrThingsReturn.claims.giftsClaimed;"
                + " precedingYears[1].dependants[0].claims.caregiverClaimantId;"
                + " precedingYears[1].people[0].netCapitalLossesClaimed";
        assertThat(String.join("; ", LossCarryBackModel.refusals(c))).isEqualTo(refused);
        assertThat(PersonalTaxEngine.compare(c).getFirst().get(PersonalTaxEngine.REFUSED))
                .isEqualTo(refused);
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back try 728 of a comparison run (the fixture {@code
     * gift-carry-back-beside-a-claim-past-the-households-gifts-case.txt}): the person dies in 2028, their final return
     * claiming all $133,003.43 of their own gifts of the year, and gives 2027's line 34000 as $115,554.18, from $0.00;
     * in 2027 the household has no gifts and the spouse claims $17,449.26, past them and, as the model reads it, past
     * their own (their estate's $20,310.51 given on a return neither a final one nor the year before it). Their claim
     * reaches gifts of 2027 and the five years before alone (s. 118.1(1) "total charitable gifts" (c)(i)(A)), never
     * the person's of 2028 ((B)), so the year before may claim all $133,003.43 and the claim stands, the final return's
     * cut to $17,449.25. The model had taken the spouse's claim off the person's gifts too, the household's left below
     * nil: $115,554.17.
     */
    @Test
    void anotherClaimPastTheHouseholdsGiftsTakesNoneOfTheYearOfDeaths() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-beside-a-claim-past-the-households-gifts-case.txt");
        assertThat(String.join("; ", LossCarryBackModel.refusals(c)))
                .isEqualTo("precedingYears[0].dependants[2].claims.caregiverClaimantId; "
                        + "precedingYears[0].dependants[2].claims.provincialEligibleDependantClaimantId");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back seed 6571911850789653746, try 11,094 (the fixture {@code
     * gift-carry-back-chosen-beside-a-given-claim-case.txt}): both die in 2027; the second gives 2026's line 34000 as
     * $79,753.24, from $0.00: the $5,970.82 of the household's earlier gifts 2026 leaves, their own $3,858.78 of 2025
     * and $69,923.64 of their own gifts of 2027, all it may take. The first leaves theirs out; chosen, any raise takes
     * the household's earlier gifts first (s. 118.1(2.1)), the first person's first, and leaves the given claim short:
     * so it stays as last assessed, and the given claim stands. The engine had chosen the first's raise and refused
     * the second's. 2026's first person, the year before their death, claims none of the year's own net capital loss
     * (s. 111(2), given: the gifts are this case's).
     */
    @Test
    void aChosenYearBeforeClaimLeavesAGivenOneWhatItNeeds() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-chosen-beside-a-given-claim-case.txt");
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.getFirst().get(PersonalTaxEngine.CHOSEN_GIFTS_CLAIMED_IN_YEAR_BEFORE))
                .isEqualTo("838.67");
        assertThat(engine.getFirst().get("PRECEDING.2026.giftsClaimedAfter")).isEqualTo("838.67");
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Carry-back seed -7748838540099340002, try 11,989 (the fixture {@code
     * gift-carry-back-beside-an-estates-gifts-taken-last-case.txt}): the person dies in 2027 and gives 2026's line
     * 34000 as $597,995.52. In 2026 their spouse died, claiming $8,806.27 with $95.00 of their own gifts carried in and
     * $3,478.22 of their estate's: the estate's come last (made when the estate transfers them, s. 118.1(5)(b), after
     * the year's gifts, s. 118.1(2.1)), so the claim takes $8,711.27 of the household's $15,992.00, leaving $7,280.73;
     * with the person's $590,714.78 of 2027 the year before may claim $597,995.51, and the claim a cent past it is
     * refused. The engine had read the spouse's estate gifts as taken before the household's: $601,473.73.
     */
    @Test
    void anotherClaimTakesTheHouseholdsGiftsBeforeItsEstates() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-beside-an-estates-gifts-taken-last-case.txt");
        assertThat(LossCarryBackModel.refusals(c)).containsExactly("people[0].giftsClaimedInYearBefore");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Seed -7953791363511205862, try 16,098 (the fixture {@code
     * gift-carry-back-claim-as-assessed-beside-an-estates-gifts-case.txt}): the person dies in 2027 and gives 2026's
     * line 34000 as the $18,725.83 it claimed, all of the household's gifts. In 2026 their spouse died, claiming
     * $29,272.00 with $665.00 of their own gifts carried in and $28,607.00 of their estate's: the estate's come after
     * what the person's claim leaves of the household's (none), so the claim stands. The engine had given the spouse's
     * claim the household's gifts before the person's and refused it ($0.00 left to claim).
     */
    @Test
    void anotherEstatesClaimTakesWhatTheClaimAsAssessedLeaves() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-claim-as-assessed-beside-an-estates-gifts-case.txt");
        assertThat(LossCarryBackModel.refusals(c))
                .containsExactly(
                        "precedingYears[0].dependants[0].claims.eligibleDependantClaimantId",
                        "precedingYears[0].dependants[1].claims.eligibleDependantClaimantId");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Seed -7953791363511205862, try 3,937 (the fixture
     * {@code gift-carry-back-raise-beside-an-estates-gifts-case.txt}): both die in 2028; the first gives 2027's line
     * 34000 as $30,695.72, from the $28,081.13 it claimed (their own $9,964.75 and the household's $18,116.38), with
     * the $2,614.59 of 2028's pooled gifts they made. In 2027 the second, dying the year after, claimed $40,586.98:
     * $3,244.08 of their own carried in and $37,342.90 of their estate's, which come after what the first's claim
     * leaves of the household's (none), so the year before may claim all $30,695.72. The engine had read the second's
     * claim as taking the household's first: $12,579.34.
     */
    @Test
    void aRaiseKeepsTheHouseholdsGiftsItsClaimAsAssessedTook() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-raise-beside-an-estates-gifts-case.txt");
        assertThat(LossCarryBackModel.refusals(c))
                .containsExactly(
                        "people[0].giftsClaimed",
                        "people[0].lossCarryback",
                        "people[1].lossCarryback",
                        "people[1].lossCarryback.netCapitalLossToThirdYear",
                        "people[1].lossCarryback.nonCapitalLossToThirdYear");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Seed 897617376270572469, try 8,881 (the fixture {@code
     * gift-carry-back-raise-beside-a-spouses-estate-claim-case.txt}): the person dies in 2027 and gives 2026's line
     * 34000 as $15,741.81, from the $14,119.78 it claimed (all of the household's gifts), with the $15,741.80 of 2027's
     * pooled gifts they made. In 2026 their spouse died, claiming $15,293.10 with none of their own gifts and
     * $15,293.10 of their estate's, which come after what the person's claim leaves of the household's (none), so the
     * year before may claim $29,861.58 and the claim stands. The model had read the spouse's claim, their estate's
     * aside, as taking the household's first and refused it ($15,741.80).
     */
    @Test
    void aRaiseBesideASpousesEstateClaimKeepsTheHouseholdsGifts() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-raise-beside-a-spouses-estate-claim-case.txt");
        // The draw's other refusals, on both sides alike; the year before's gift claim among none of them.
        assertThat(LossCarryBackModel.refusals(c))
                .containsExactly(
                        "dependants[0].claims.caregiverClaimantId",
                        "dependants[0].claims.eligibleDependantClaimantId",
                        "dependants[0].claims.provincialEligibleDependantClaimantId",
                        "dependants[0].claims.rightsOrThingsEligibleDependantClaimantId",
                        "dependants[0].claims.rightsOrThingsProvincialEligibleDependantClaimantId",
                        "precedingYears[1].people[0].claimsSpouseAmount");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Seed -839170633868041335, try 7,257 (the fixture {@code
     * gift-carry-back-past-the-earlier-gifts-carried-in-case.txt}): Alex dies in 2028, carrying in $2,001.57 of their
     * own 2023 gifts and $3,332.00 of 2025's, all of which the final return's $14,364.37 claims with their $9,030.80 of
     * 2028. 2027 left $4,702.00 of 2023's, $4,300.40 of 2025's and $1,571.00 of its own; its line 34000 raised from nil
     * to $49,258.08 takes the $5,239.83 of those 2028 doesn't carry in, then $44,018.25 of the estate's gifts. The
     * carry-in loses nothing (s. 118.1(1) "total charitable gifts": its gifts are those "not deducted" for another
     * year), so the estate carries forward $124,646.84. The model had taken all the raise took of 2023's and 2025's
     * off the carry-in, the final return then claiming $2,969.97 of the estate's: $121,676.87.
     */
    @Test
    void aRaiseTakesNothingFromTheCarryInPastWhatItCarriesIn() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-past-the-earlier-gifts-carried-in-case.txt");
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        assertThat(LossCarryBackModel.lossYearRefiled(c).people().getFirst().ownGiftsCarriedForward())
                .isEqualTo(Map.of(2023, new BigDecimal("2001.57"), 2025, new BigDecimal("3332.00")));
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Try 13086's fixture with the final return's limit binding and a refused deduction beside it: no claim on the
     * separate return, $13,671 less rental loss (net income $3,000.33, so the final return's $4,330.37 claim is filed
     * at that), and a s. 20(12) deduction of $1,500 with no foreign tax paid, refused as past the tax paid. The year
     * before may take the gifts the year of death files none of, read with the deduction as not given (a refused field
     * is none claimed): a $9,500.00 claim stands, as without the deduction. The engine had filed the year of death for
     * its claims with the deduction as given (a filing doesn't find it), the final return's limit $1,500 lower, and
     * refused the claim.
     */
    @Test
    void aYearBeforeClaimReadsTheYearOfDeathWithItsOwnRefusalsAsNotGiven() throws java.io.IOException {
        var c = carryBackFixture("gift-carry-back-with-a-refused-separate-return-claim-case.txt");
        PersonalTaxCase given = c.lossYear().people().getFirst();
        var person = given.toBuilder()
                .rentalIncome(given.rentalIncome().add(new BigDecimal("13671")))
                .rightsOrThingsClaims(null)
                .giftsClaimedInYearBefore(new BigDecimal("9500.00"))
                .build();
        String claim = "people[0].giftsClaimedInYearBefore";
        for (String deducted : List.of("0", "1500")) {
            var m = new LossCarryBackModel.Case(
                    LossCarryBackModel.Household.of(person.toBuilder()
                            .foreignTaxPaid(BigDecimal.ZERO)
                            .foreignTaxDeducted(new BigDecimal(deducted))
                            .build()),
                    c.precedingYears(),
                    c.lawChange());
            assertThat(LossCarryBackModel.refusals(m))
                    .as("deducting $%s", deducted)
                    .doesNotContain(claim);
            assertThat(String.valueOf(PersonalTaxEngine.compare(m).getFirst().get(PersonalTaxEngine.REFUSED)))
                    .as("deducting $%s", deducted)
                    .doesNotContain(claim);
            assertThat(differences(m)).as("deducting $%s", deducted).isEmpty();
        }
    }

    /**
     * A case the comparison printed (seed 3239693002179425466 at 20,000 tries, try 16341): a couple in 2029, the first
     * dying with a separate return elected, its lines given and its gifts claim left out, the final return's claims
     * given with every line left out, a claim of the year before given that takes every gift. The claim left out is the
     * calculator's to fill (docs/model/personal-tax.md, Conventions, s. 118.93's one total, (iii)); the engine failed
     * instead ({@code ElectionNotGiven}, "ITA s. 70(2), Schedule 9 line 34000"), filing the year as given, before its
     * gifts go back, with the claim not written.
     */
    @Test
    void aSeparateReturnsGiftsLeftOutAreFilledBesideAYearBeforesClaimGiven() throws java.io.IOException {
        assertThat(differences(carryBackFixture("gift-carry-back-beside-a-separate-returns-gifts-left-out-case.txt")))
                .isEmpty();
    }

    /** A carry-back case a run printed, kept under {@code personal-tax/specification/} ({@code RecordText}). */
    private LossCarryBackModel.Case carryBackFixture(String name) throws java.io.IOException {
        try (var in = getClass().getResourceAsStream("/personal-tax/specification/" + name)) {
            return com.jagsits.financial.common.specification.RecordText.read(
                    new String(
                            java.util.Objects.requireNonNull(in, name).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8),
                    LossCarryBackModel.Case.class);
        }
    }

    /**
     * s. 126(1)(b)'s limit, worked by hand: 2026, $10,000,001.84 of interest, $683,962.39 of it foreign with
     * $102,594.35 of tax paid (under 15%, so s. 20(11) deducts none and T2209 line 1 is all of it), $6,000,000.00 of
     * gifts claimed. The tax otherwise payable is the basic federal tax, $1,291,938.60, and the limit 1,291,938.60 x
     * 683,962.39 / 10,000,001.84 = $88,363.725 exactly (T2209: net foreign non-business income / net income x basic
     * federal tax, no rounding of the fraction given): line 40500 $88,363.73. The share cut at sixteen places, times
     * the tax at ten, fell under the half ($88,363.72).
     */
    @Test
    void theForeignTaxLimitAtExactlyHalfACentGoesUp() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("10000001.84"))
                .foreignIncome(new BigDecimal("683962.39"))
                .foreignTaxPaid(new BigDecimal("102594.35"))
                .donations(new BigDecimal("6000000.00"))
                .giftsClaim(new BigDecimal("6000000.00"))
                .build();
        assertThat(com.jagsits.financial.common.specification.personal.FederalTaxModel.lines(c))
                .containsEntry("T1.40500", "88363.73");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * The Taxation Act, 2007 s. 21.1(2)(d), worked by hand: 2026, $30,000.00 of employment income and $1,000,000.00 of
     * capital gains on gifts of listed securities, nothing else. The gain is nil in income (ITA s. 38(a.1)), so the net
     * income is the $30,000.00, under s. 21.1(3.1)'s $32,500: E nil, D the lesser of $875 and 5.05% of $30,000.00
     * ($1,515.00), $875. But the adjusted taxable income takes 3/10 of the gain (s. 127.52(1)(d.1)): $330,000.00, line
     * 95 $148,560.00 past 2026's $181,440 exemption, line 97 $30,454.80 at 20.5%, many times the regular tax on
     * $30,000.00, so the federal tax is determined under Division E.1 and the person is no eligible individual: line
     * 62140 nil. The engine had deducted the $875.
     */
    @Test
    void noLiftCreditWhereTheFederalTaxIsTheMinimumTax() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("30000.00"))
                .giftedSecuritiesCapitalGains(new BigDecimal("1000000.00"))
                .build();
        assertThat(com.jagsits.financial.common.specification.personal.MinimumTaxModel.lines(c, BigDecimal.ZERO))
                .containsEntry("T691.Part 1 line 93", "330000.00")
                .containsEntry("T691.Part 1 line 95", "148560.00")
                .containsEntry("T691.Part 1 line 97", "30454.80");
        assertThat(PersonalTaxEngine.compare(c)).containsEntry("ON428.62140", "0.00");
        assertThat(differences(c)).isEmpty();
    }

    /** The carry-back's differences: the refusals, or each reassessed year's lines and the loss year's return. */
    static List<String> differences(LossCarryBackModel.Case given) {
        var engine = PersonalTaxEngine.compare(given);
        var c = withChosen(given, engine);
        var refused = LossCarryBackModel.refusals(c);
        String found = engine.getFirst().get(PersonalTaxEngine.REFUSED);
        if (!refused.isEmpty() || found != null) {
            String expected = String.join("; ", refused);
            return expected.equals(found)
                    ? List.of()
                    : List.of(PersonalTaxEngine.REFUSED + ": model " + expected + ", engine " + found);
        }
        // The model chooses nothing (docs/testing.md, A calculator, complete, (11)): the loss year's elections are
        // drawn.
        var lossYearCouple = c.lossYear().couple();
        var open = lossYearCouple != null
                ? lossYearCouple.openElections()
                : PersonalTaxModel.openElections(c.lossYear().people().getFirst());
        if (!open.isEmpty()) {
            return List.of("OPEN: " + String.join("; ", open));
        }
        var reassessed = LossCarryBackModel.reassessed(c);
        var differences = new ArrayList<String>();
        for (int i = 0; i < engine.size(); i++) {
            var model = new LinkedHashMap<String, String>();
            for (var r : reassessed) {
                if (r.person() == i) {
                    String prefix = "PRECEDING." + r.year() + ".";
                    model.put(prefix + "totalTaxBefore", PersonalTaxModel.cents(r.totalTaxBefore()));
                    model.put(prefix + "totalTaxAfter", PersonalTaxModel.cents(r.totalTaxAfter()));
                    model.put(prefix + "taxChange", PersonalTaxModel.cents(r.taxChange()));
                    BigDecimal separateBefore = r.rightsOrThingsTaxBefore();
                    if (separateBefore != null) {
                        model.put(prefix + "rightsOrThingsTaxBefore", PersonalTaxModel.cents(separateBefore));
                    }
                    BigDecimal separateAfter = r.rightsOrThingsTaxAfter();
                    if (separateAfter != null) {
                        model.put(prefix + "rightsOrThingsTaxAfter", PersonalTaxModel.cents(separateAfter));
                    }
                    model.put(
                            prefix + "giftsClaimedBefore",
                            PersonalTaxModel.line(r.giftsClaimedBefore()).toPlainString());
                    model.put(
                            prefix + "giftsClaimedAfter",
                            PersonalTaxModel.line(r.giftsClaimedAfter()).toPlainString());
                }
            }
            var lines = engine.get(i);
            int person = i;
            model.forEach((field, m) -> {
                String e = lines.getOrDefault(field, "absent");
                if (!m.equals(e)) {
                    differences.add(person + "." + field + ": model " + m + ", engine " + e);
                }
            });
            lines.keySet().stream()
                    .filter(k -> k.startsWith("PRECEDING.") && !model.containsKey(k))
                    .forEach(k -> differences.add(person + "." + k + ": model absent, engine " + lines.get(k)));
        }
        // The loss year's own return, with what the reassessed years now carry into it, and with each separate
        // return's chosen gifts applied on the reassessed loss year (its final return's lines left out filled on what
        // the year now carries in), its claims cut with the chosen claim standing as the claim filed.
        var lossYear = withSeparateGiftsChosen(refiledBesideSeparateGiftsChosen(c, engine), engine);
        var couple = lossYear.couple();
        differences.addAll(prefixed(
                "LOSS_YEAR.",
                couple != null
                        ? returnDifferences(couple, engine)
                        : returnDifferences(lossYear.people().getFirst(), engine.getFirst())));
        return differences;
    }

    /**
     * The case with each year before's line 34000 the engine chose where the case left it out ({@code elections[]}):
     * the model chooses nothing (docs/testing.md, A calculator, complete, (11)). Separate-return gifts are injected
     * after reassessment ({@link #withSeparateGiftsChosen(LossCarryBackModel.Household, List)}) so {@code
     * finalReturnClaims} is filled on the reassessed loss year's carry-ins.
     */
    private static LossCarryBackModel.Case withChosen(LossCarryBackModel.Case c, List<Map<String, String>> engine) {
        var given = c.lossYear().people();
        var couple = c.lossYear().couple();
        var people = new ArrayList<>(given);
        for (int i = 0; i < people.size() && i < engine.size(); i++) {
            String amount = engine.get(i).get(PersonalTaxEngine.CHOSEN_GIFTS_CLAIMED_IN_YEAR_BEFORE);
            if (amount != null && people.get(i).giftsClaimedInYearBefore() == null) {
                people.set(
                        i,
                        people.get(i).toBuilder()
                                .giftsClaimedInYearBefore(new BigDecimal(amount))
                                .build());
            }
        }
        if (people.equals(given)) {
            return c;
        }
        return c.toBuilder()
                .lossYear(
                        couple == null
                                ? LossCarryBackModel.Household.of(people.getFirst())
                                : LossCarryBackModel.Household.of(couple.withPeople(people.get(0), people.get(1))))
                .build();
    }

    /**
     * {@link LossCarryBackModel#lossYearRefiled} where a separate return's gifts claim is left to choose: the claim
     * chosen is the claim the return files (the request returned, with its elections written in, files the same), so
     * the year before's claim taking gifts the year's returns had claimed cuts them with it standing as given, the
     * final return's line 34000 first (s. 118.1(1): a gift is deducted once; no provision orders the cut, the
     * request's convention). The year comes back with that claim left out again, {@link
     * #withSeparateGiftsChosen(LossCarryBackModel.Household, List)}'s to write beside the final return's lines.
     */
    private static LossCarryBackModel.Household refiledBesideSeparateGiftsChosen(
            LossCarryBackModel.Case c, List<Map<String, String>> engine) {
        var given = c.lossYear().people();
        var couple = c.lossYear().couple();
        var people = new ArrayList<>(given);
        for (int i = 0; i < people.size() && i < engine.size(); i++) {
            PersonalTaxCase person = people.get(i);
            BigDecimal chosen = chosenOrNull(engine.get(i), CHOSEN_SEPARATE + GIFTS);
            if (chosen != null && leavesSeparateGiftsOut(person)) {
                var rc = person.rightsOrThingsClaims();
                var separate = rc == null
                        ? PersonalTaxCase.SeparateReturnClaims.builder().build()
                        : rc;
                people.set(
                        i,
                        person.toBuilder()
                                .rightsOrThingsClaims(separate.toBuilder()
                                        .giftsClaimed(chosen)
                                        .build())
                                .build());
            }
        }
        if (people.equals(given)) {
            return LossCarryBackModel.lossYearRefiled(c);
        }
        var refiled = LossCarryBackModel.lossYearRefiled(
                c.toBuilder().lossYear(householdOf(couple, people)).build());
        var leftOut = new ArrayList<>(refiled.people());
        for (int i = 0; i < leftOut.size(); i++) {
            if (!people.get(i).equals(given.get(i))) {
                var rc = Objects.requireNonNull(leftOut.get(i).rightsOrThingsClaims());
                leftOut.set(
                        i,
                        leftOut.get(i).toBuilder()
                                .rightsOrThingsClaims(
                                        given.get(i).rightsOrThingsClaims() == null
                                                ? null
                                                : rc.toBuilder()
                                                        .giftsClaimed(null)
                                                        .build())
                                .build());
            }
        }
        return householdOf(refiled.couple(), leftOut);
    }

    private static LossCarryBackModel.Household householdOf(@Nullable CoupleCase couple, List<PersonalTaxCase> people) {
        return couple == null
                ? LossCarryBackModel.Household.of(people.getFirst())
                : LossCarryBackModel.Household.of(couple.withPeople(people.get(0), people.get(1)));
    }

    private static LossCarryBackModel.Household withSeparateGiftsChosen(
            LossCarryBackModel.Household lossYear, List<Map<String, String>> engine) {
        var given = lossYear.people();
        var couple = lossYear.couple();
        var people = new ArrayList<>(given);
        for (int i = 0; i < people.size() && i < engine.size(); i++) {
            var filed = couple == null ? given.get(i) : i == 0 ? couple.firstReturn() : couple.secondReturn();
            people.set(i, withSeparateGiftsChosen(people.get(i), filed, engine.get(i)));
        }
        if (people.equals(given)) {
            return lossYear;
        }
        return couple == null
                ? LossCarryBackModel.Household.of(people.getFirst())
                : LossCarryBackModel.Household.of(couple.withPeople(people.get(0), people.get(1)));
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<LossCarryBackModel.Case> lossCarryBacks() {
        return PersonalTaxGenerators.lossCarryBacks();
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxCase> singles() {
        return PersonalTaxGenerators.singles();
    }

    static List<String> differences(PersonalTaxGenerators.Household h) {
        return switch (h) {
            case PersonalTaxGenerators.Household.Single(var person) -> differences(person, true);
            case PersonalTaxGenerators.Household.Couple(var couple) -> differences(couple, true);
            case PersonalTaxGenerators.Household.Pair(var first, var second) -> differences(first, second);
        };
    }

    /** Two not a couple: each one's lines as their single return's, the refusals the two's together. */
    private static List<String> differences(PersonalTaxCase first, PersonalTaxCase second) {
        var people = List.of(first, second);
        var engine = PersonalTaxEngine.compare(first, second);
        // Each one's refusals as their single return's: the spouse amount and the gifts too, neither being a couple's.
        var refusedFields = new ArrayList<String>();
        for (int i = 0; i < 2; i++) {
            for (String field : PersonalTaxModel.refusals(people.get(i))) {
                refusedFields.add(field.startsWith("people[") ? field : "people[" + i + "]." + field);
            }
        }
        // A field the request's shape refuses (a loss balance the year can't deduct from, a pre-1986 balance past its
        // losses) is refused alone, before any return is worked: the request's, whoever's it is (NotGiven).
        var malformed =
                refusedFields.stream().filter(PersonalTaxModel::refusedAlone).toList();
        var refused = refusalsExact(malformed.isEmpty() ? refusedFields : malformed, engine);
        if (refused != null) {
            return refused;
        }
        var differences = new ArrayList<String>();
        for (int i = 0; i < 2; i++) {
            var c = people.get(i);
            String prefix = i == 0 ? "first." : "second.";
            var open = PersonalTaxModel.openElections(c);
            if (!open.isEmpty()) {
                return List.of("OPEN: " + String.join("; ", open));
            }
            var model = PersonalTaxModel.exactLines(c);
            differences.addAll(prefixed(prefix, compareModelLines(model, engine.get(i))));
            differences.addAll(prefixed(prefix, compareStep6AndInstalments(c, model, null, null, engine.get(i))));
            differences.addAll(prefixed(
                    prefix,
                    compareSingleDonations(c, engine.get(i)).stream()
                            .filter(d -> !d.startsWith(EXPIRED))
                            .toList()));
        }
        // What expires is the household's, each one's own gifts of five years before together, a final return's too.
        BigDecimal expired = people.stream()
                .map(c -> PersonalTaxModel.donationsCarriedAfterTheReturns(c).expired())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        compareMoney(EXPIRED, expired, engine.getFirst(), differences);
        return differences;
    }

    private static final String EXPIRED = "carriedForward.donationsExpired";

    private static final String NET_FEDERAL_TAX = "T1.42000";

    static List<String> differences(PersonalTaxCase c) {
        return differences(c, true);
    }

    static List<String> differences(CoupleCase couple) {
        return differences(couple, true);
    }

    /**
     * The model's lines against the engine's; {@code closed}, an election the case leaves open a difference of its own
     * ({@code OPEN}): the model chooses nothing (docs/testing.md, A calculator, complete, (11)).
     */
    private static List<String> differences(PersonalTaxCase c, boolean closed) {
        var engine = PersonalTaxEngine.compare(c);
        var refused = refusals(List.of(c), List.of(engine));
        if (refused != null) {
            return refused;
        }
        var open = PersonalTaxModel.openElections(c);
        if (closed && !open.isEmpty()) {
            return List.of("OPEN: " + String.join("; ", open));
        }
        var chosen = open.isEmpty() ? withSeparateGiftsChosen(c, c, engine) : c;
        if (!chosen.equals(c)) {
            var past = PersonalTaxModel.refusals(chosen);
            if (!past.isEmpty()) {
                return List.of(SEPARATE_GIFTS_REFUSED + String.join("; ", past));
            }
        }
        return returnDifferences(chosen, engine);
    }

    /** Whether the person gives a return's claims and leaves the separate return's gifts claim out. */
    private static boolean leavesSeparateGiftsOut(PersonalTaxCase person) {
        var rc = person.rightsOrThingsClaims();
        return rc == null ? person.finalReturnClaims() != null : rc.giftsClaimed() == null;
    }

    private static final String SEPARATE_GIFTS_REFUSED = "s. 118.93: the engine's separate return's gifts refused: ";

    /**
     * The person with the separate return's gifts as the engine claimed them, where the request leaves that claim out
     * beside a return's claims given (its election "ITA s. 70(2), Schedule 9 line 34000"). The request's convention
     * bounds the claim (the gifts the final return leaves, what s. 118.93's total then leaves) and the calculator
     * chooses within the bounds (the least claim leaving the least tax, found by a search: docs/model/personal-tax.md,
     * Gifts claimed at a death), so the model, choosing nothing, takes the claim as given and refuses one past the
     * bounds. The final return's lines left out are written first as the convention fills them beside the claim left
     * out, where it counts at none: given, it would count against them. {@code filed} the person's return as the model
     * reads it (a couple's with the other's figures).
     */
    private static PersonalTaxCase withSeparateGiftsChosen(
            PersonalTaxCase person, PersonalTaxCase filed, Map<String, String> engine) {
        BigDecimal chosen = chosenOrNull(engine, CHOSEN_SEPARATE + GIFTS);
        var rc = person.rightsOrThingsClaims();
        if (chosen == null || !leavesSeparateGiftsOut(person)) {
            return person;
        }
        var separate =
                rc == null ? PersonalTaxCase.SeparateReturnClaims.builder().build() : rc;
        return person.toBuilder()
                .finalReturnClaims(RightsOrThingsModel.finalReturn(filed).finalReturnClaims())
                .rightsOrThingsClaims(separate.toBuilder().giftsClaimed(chosen).build())
                .build();
    }

    /** One return's lines against the engine's: the T1's and its schedules', step 6 and instalments, the gifts. */
    private static List<String> returnDifferences(PersonalTaxCase c, Map<String, String> engine) {
        var model = PersonalTaxModel.exactLines(c);
        var diffs = new ArrayList<>(compareModelLines(model, engine));
        diffs.addAll(compareStep6AndInstalments(c, model, null, null, engine));
        diffs.addAll(compareSingleDonations(c, engine));
        return diffs;
    }

    private static List<String> differences(CoupleCase couple, boolean closed) {
        var engine = PersonalTaxEngine.compare(couple);
        var refused = refusalsExact(couple.refusals(), engine);
        if (refused != null) {
            return refused;
        }
        var open = couple.openElections();
        if (closed && !open.isEmpty()) {
            return List.of("OPEN: " + String.join("; ", open));
        }
        if (!open.isEmpty() || (!leavesSeparateGiftsOut(couple.first()) && !leavesSeparateGiftsOut(couple.second()))) {
            return returnDifferences(couple, engine);
        }
        var chosen = couple.withPeople(
                withSeparateGiftsChosen(couple.first(), couple.firstReturn(), engine.get(0)),
                withSeparateGiftsChosen(couple.second(), couple.secondReturn(), engine.get(1)));
        var past = chosen.equals(couple) ? List.<String>of() : chosen.refusals();
        if (!past.isEmpty()) {
            return List.of(SEPARATE_GIFTS_REFUSED + String.join("; ", past));
        }
        return returnDifferences(chosen, engine);
    }

    /** A couple's returns against the engine's, each person's prefixed, and the household's gifts. */
    private static List<String> returnDifferences(CoupleCase c, List<Map<String, String>> engine) {
        var firstReturn = c.firstReturn();
        var secondReturn = c.secondReturn();
        var firstModel = PersonalTaxModel.exactLines(firstReturn);
        var secondModel = PersonalTaxModel.exactLines(secondReturn);
        var differences = new ArrayList<String>();
        differences.addAll(prefixed("first.", compareModelLines(firstModel, engine.get(0))));
        differences.addAll(prefixed("second.", compareModelLines(secondModel, engine.get(1))));
        var benefits = c.workersBenefits();
        for (int i = 0; i < 2; i++) {
            String model = PersonalTaxModel.line(benefits[i]).toPlainString();
            String found = engine.get(i).getOrDefault(PersonalTaxModel.WORKERS_BENEFIT, "absent");
            if (found.equals("absent") || !model.equals(found)) {
                differences.add((i == 0 ? "first." : "second.") + PersonalTaxModel.WORKERS_BENEFIT + ": model " + model
                        + ", engine " + found);
            }
        }
        var acwbLimits = c.advancedWorkersBenefitLimits();
        differences.addAll(prefixed(
                "first.",
                compareStep6AndInstalments(firstReturn, firstModel, benefits[0], acwbLimits[0], engine.get(0))));
        differences.addAll(prefixed(
                "second.",
                compareStep6AndInstalments(secondReturn, secondModel, benefits[1], acwbLimits[1], engine.get(1))));
        differences.addAll(compareCoupleDonations(c, engine));
        return differences;
    }

    private static List<String> prefixed(String prefix, List<String> differences) {
        return differences.stream().map(d -> prefix + d).toList();
    }

    /**
     * Where the model or the engine refuses the request, whether both refuse it for the same fields (each person's
     * {@code people[<i>].<field>}): none, a difference naming both; null where neither refuses.
     */
    static @Nullable List<String> refusals(List<PersonalTaxCase> people, List<Map<String, String>> engine) {
        return refusals(people, engine, List.of());
    }

    /** The same with a couple's own refusals, {@code household} (each {@code people[<i>].<field>}). */
    static @Nullable List<String> refusals(
            List<PersonalTaxCase> people, List<Map<String, String>> engine, List<String> household) {
        var model = new ArrayList<String>(household);
        for (int i = 0; i < people.size(); i++) {
            for (String field : PersonalTaxModel.refusals(people.get(i))) {
                if (people.size() == 1
                        || !(field.equals(PersonalTaxModel.GIFTS_CLAIM)
                                || field.equals(PersonalTaxModel.SPOUSE_AMOUNT_CLAIM))) {
                    model.add(
                            field.startsWith("dependants[") || field.startsWith("people[")
                                    ? field
                                    : "people[" + i + "]." + field);
                }
            }
        }
        return refusalsExact(model, engine);
    }

    private static @Nullable List<String> refusalsExact(List<String> model, List<Map<String, String>> engine) {
        String expected = String.join("; ", model.stream().distinct().sorted().toList());
        String rawFound = engine.getFirst().get(PersonalTaxEngine.REFUSED);
        String found = rawFound == null
                ? null
                : String.join(
                        "; ",
                        java.util.Arrays.stream(rawFound.split("; "))
                                .distinct()
                                .sorted()
                                .toList());
        if (model.isEmpty() && found == null) {
            return null;
        }
        return expected.equals(found)
                ? List.of()
                : List.of(PersonalTaxEngine.REFUSED + ": model " + expected + ", engine " + found);
    }

    /** The model's lines for {@code c} against the engine's {@code engine}. */
    static List<String> differences(PersonalTaxCase c, Map<String, String> engine) {
        return compareModelLines(PersonalTaxModel.exactLines(c), engine);
    }

    private static List<String> compareModelLines(Map<String, String> model, Map<String, String> engine) {
        var differences = new ArrayList<String>();
        for (String field : model.keySet()) {
            if (field.equals(NET_FEDERAL_TAX)) {
                // The return's tax before Schedule 6: line 42000 is compared with line 41500 in it, with Step 6.
                continue;
            }
            String m = model.get(field);
            String e = engine.getOrDefault(field, "absent");
            BigDecimal exact = new BigDecimal(m);
            String rounded = PersonalTaxModel.line(exact).toPlainString();
            if (e.equals("absent") || !rounded.equals(e)) {
                differences.add(field + ": model " + rounded + ", engine " + e);
            }
        }
        return differences;
    }

    private static List<String> compareStep6AndInstalments(
            PersonalTaxCase c,
            Map<String, String> exactLines,
            @Nullable BigDecimal coupleCwb,
            @Nullable BigDecimal coupleAcwbLimit,
            Map<String, String> engine) {
        var diffs = new ArrayList<String>();
        BigDecimal netFed = new BigDecimal(exactLines.get("T1.42000"));
        BigDecimal repay = new BigDecimal(exactLines.get("T1.23500"));
        BigDecimal ontario = new BigDecimal(exactLines.get("ON428.90"));
        BigDecimal cwb = coupleCwb != null
                ? coupleCwb
                : new BigDecimal(exactLines.getOrDefault(PersonalTaxModel.WORKERS_BENEFIT, "0"));
        BigDecimal acwbLimit =
                coupleAcwbLimit != null ? coupleAcwbLimit : WorkersBenefitModel.advancedWorkersBenefitLimit(c);
        BigDecimal care = new BigDecimal(exactLines.getOrDefault(CareCreditModel.CARE_CREDIT, "0"));
        BigDecimal supplement = new BigDecimal(exactLines.getOrDefault(MedicalExpenseSupplementModel.SUPPLEMENT, "0"));
        var step6 = Step6Model.step6(c, netFed, repay, ontario, cwb, acwbLimit, supplement, care);
        var step6Map = Step6Model.lines(step6);
        step6Map.remove(PersonalTaxModel.WORKERS_BENEFIT);
        compareMoneyMap(step6Map, engine, diffs);

        var due = Step6Model.balanceDueDay(c);
        compareExact("balanceDueDay.dueDate", due.dueDate().toString(), engine, diffs);
        compareExact("balanceDueDay.paymentDate", due.paymentDate().toString(), engine, diffs);

        var bases = InstalmentsModel.bases(step6);
        compareMoney("instalmentBases.partI", bases.partI(), engine, diffs);
        compareMoney("instalmentBases.partI2", bases.partI2(), engine, diffs);
        compareMoney("instalmentBases.partX5", bases.partX5(), engine, diffs);
        compareMoney("instalmentBases.provincial", bases.provincial(), engine, diffs);

        var inst = InstalmentsModel.instalments(c, step6);
        compareExact("instalments.required", Boolean.toString(inst.required()), engine, diffs);
        compareExact(
                "instalments.precedingYearsOverThreshold",
                Boolean.toString(inst.precedingYearsOverThreshold()),
                engine,
                diffs);
        compareExact("instalments.count", Integer.toString(inst.instalments().size()), engine, diffs);
        for (int i = 0; i < inst.instalments().size(); i++) {
            var item = inst.instalments().get(i);
            String prefix = "instalments[" + i + "].";
            compareExact(prefix + "dueDate", item.dueDate().toString(), engine, diffs);
            compareExact(prefix + "paymentDate", item.paymentDate().toString(), engine, diffs);
            compareMoney(prefix + "currentYear", item.currentYear(), engine, diffs);
            compareMoney(prefix + "priorYear", item.priorYear(), engine, diffs);
            compareMoney(prefix + "noCalculation", item.noCalculation(), engine, diffs);
            compareMoney(prefix + "reminders", item.reminders(), engine, diffs);
            var contributions = item.contributions();
            compareMoney(prefix + "contributions.currentYear", contributions.currentYear(), engine, diffs);
            compareMoney(prefix + "contributions.priorYear", contributions.priorYear(), engine, diffs);
            compareMoney(prefix + "contributions.noCalculation", contributions.noCalculation(), engine, diffs);
            compareMoney(prefix + "contributions.reminders", contributions.reminders(), engine, diffs);
        }
        compareExact(
                "instalments.selfEmployedContributionsByInstalments",
                Boolean.toString(inst.selfEmployedContributionsByInstalments()),
                engine,
                diffs);

        var rem = InstalmentsModel.reminder(c, step6);
        compareExact("reminder.year", Integer.toString(rem.year()), engine, diffs);
        compareMoney("reminder.netTaxOwing", rem.netTaxOwing(), engine, diffs);
        compareExact("reminder.sent", Boolean.toString(rem.sent()), engine, diffs);
        compareExact("reminder.count", Integer.toString(rem.instalments().size()), engine, diffs);
        for (int i = 0; i < rem.instalments().size(); i++) {
            var item = rem.instalments().get(i);
            String prefix = "reminder[" + i + "].";
            compareExact(prefix + "dueDate", item.dueDate().toString(), engine, diffs);
            compareExact(prefix + "paymentDate", item.paymentDate().toString(), engine, diffs);
            compareMoney(prefix + "reminders", item.reminders(), engine, diffs);
            compareMoney(prefix + "priorYear", item.priorYear(), engine, diffs);
            compareMoney(prefix + "contributions.reminders", item.contributionsReminders(), engine, diffs);
            compareMoney(prefix + "contributions.priorYear", item.contributionsPriorYear(), engine, diffs);
        }
        return diffs;
    }

    private static List<String> compareSingleDonations(PersonalTaxCase c, Map<String, String> engine) {
        var diffs = new ArrayList<String>();
        compareMoney(
                PersonalTaxModel.ESTATE_GIFTS_CARRIED_FORWARD,
                PersonalTaxModel.donationsCarriedAfterTheReturns(c).estateGifts(),
                engine,
                diffs);
        if (c.finalReturn()) {
            return diffs;
        }
        var carried = PersonalTaxModel.donationsCarried(c);
        var money = new LinkedHashMap<String, BigDecimal>();
        int year = c.year();
        for (int y = year - 4; y <= year; y++) {
            money.put("carriedForward.donations." + y, carried.donations().getOrDefault(y, BigDecimal.ZERO));
            money.put("carriedForward.ownDonations." + y, carried.ownDonations().getOrDefault(y, BigDecimal.ZERO));
        }
        money.put("carriedForward.donationsExpired", carried.expired());
        money.forEach((field, value) -> compareMoney(field, value, engine, diffs));
        return diffs;
    }

    private static List<String> compareCoupleDonations(CoupleCase c, List<Map<String, String>> engine) {
        if (c.death() != null) {
            return List.of();
        }
        var carried = c.donationsCarried();
        var diffs = new ArrayList<String>();
        int year = c.first().year();
        for (int y = year - 4; y <= year; y++) {
            compareMoney(
                    "first.carriedForward.donations." + y,
                    "carriedForward.donations." + y,
                    carried.donations().getOrDefault(y, BigDecimal.ZERO),
                    engine.get(0),
                    diffs);
            compareMoney(
                    "first.carriedForward.ownDonations." + y,
                    "carriedForward.ownDonations." + y,
                    carried.firstOwnDonations().getOrDefault(y, BigDecimal.ZERO),
                    engine.get(0),
                    diffs);
            compareMoney(
                    "second.carriedForward.ownDonations." + y,
                    "carriedForward.ownDonations." + y,
                    carried.secondOwnDonations().getOrDefault(y, BigDecimal.ZERO),
                    engine.get(1),
                    diffs);
        }
        compareMoney(
                "first.carriedForward.donationsExpired",
                "carriedForward.donationsExpired",
                carried.expired(),
                engine.get(0),
                diffs);
        compareMoney(
                "first." + PersonalTaxModel.ESTATE_GIFTS_CARRIED_FORWARD,
                PersonalTaxModel.ESTATE_GIFTS_CARRIED_FORWARD,
                carried.firstEstateGifts(),
                engine.get(0),
                diffs);
        compareMoney(
                "second." + PersonalTaxModel.ESTATE_GIFTS_CARRIED_FORWARD,
                PersonalTaxModel.ESTATE_GIFTS_CARRIED_FORWARD,
                carried.secondEstateGifts(),
                engine.get(1),
                diffs);
        return diffs;
    }

    private static void compareMoneyMap(Map<String, String> model, Map<String, String> engine, List<String> diffs) {
        model.forEach((field, m) -> compareMoney(field, new BigDecimal(m), engine, diffs));
    }

    private static void compareMoney(String field, BigDecimal model, Map<String, String> engine, List<String> diffs) {
        compareMoney(field, field, model, engine, diffs);
    }

    private static void compareMoney(
            String label, String engineKey, BigDecimal model, Map<String, String> engine, List<String> diffs) {
        String found = engine.getOrDefault(engineKey, "absent");
        String rounded = PersonalTaxModel.line(model).toPlainString();
        if (found.equals("absent") || !rounded.equals(found)) {
            diffs.add(label + ": model " + rounded + ", engine " + found);
        }
    }

    private static void compareExact(String field, String model, Map<String, String> engine, List<String> diffs) {
        String found = engine.getOrDefault(field, "absent");
        if (!model.equals(found)) {
            diffs.add(field + ": model " + model + ", engine " + found);
        }
    }
}
