package com.jagsits.financial.personal.benefit.cpp.specification;

import com.jagsits.financial.common.specification.BoundaryRegions;
import com.jagsits.financial.common.specification.CollectsDifferences;
import com.jagsits.financial.common.specification.Differences;
import com.jagsits.financial.common.specification.Generators;
import com.jagsits.financial.common.specification.property.*;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import java.io.File;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CppModelComparisonTest implements WithAssertions {

    private static final Year AS_OF = Year.of(2026);

    private static final YearMonth DEATH_BENEFIT_FROM = YearMonth.parse("2015-01");

    private static final BoundaryRegions REGIONS = BoundaryRegions.of(
            "retirement",
            "early-starts",
            "one-start",
            "divisions",
            "division-refusals",
            "disability",
            "disability-long-record",
            "disability-crdo",
            "retirement-crdo",
            "child-benefits",
            "income-received",
            "self-employed",
            "base-rate-2027",
            "post-retirement-benefit",
            "cpt30-stop-election",
            "projected-year-indexing",
            "feb-29-birth",
            "survivor-basis",
            "survivor-qualification",
            "survivor-pension",
            "survivor-beside-own",
            "survivor-before-2019",
            "survivor-before-1998",
            "survivor-beside-disability",
            "assignment",
            "death-cessation",
            "death-benefit");

    /**
     * Held from 1,000 cases: at the normal run's 100 the rarest region (a draw in thirty or so) is missed by chance
     * about once in twenty runs, which fails a check on nothing (child-rearing had no hit in a run of 2026-12-14).
     */
    @AfterAll
    static void allBoundaryRegionsHit() {
        REGIONS.assertAllHitWhenCasesAtLeast(1_000);
    }

    @SuppressWarnings("unused")
    @BeforeAll
    static void survey() {
        String cases = System.getProperty("specification.survey");
        if (cases == null) {
            return;
        }
        var tally = new TreeMap<String, Integer>();
        var example = new TreeMap<String, String>();
        cases().sampleStream().limit(Long.parseLong(cases)).forEach(c -> {
            for (String d : differences(c)) {
                String field = d.substring(0, d.indexOf(':')).replaceAll("\\[\\d+]\\.", "")
                        + (c.familyAllowance().isEmpty() ? "" : " (child-rearing)")
                        + (c.disabilities().isEmpty() ? "" : " (disability)")
                        + (c.future() == null ? "" : " (future)");
                tally.merge(field, 1, Integer::sum);
                example.putIfAbsent(field, c + " " + d);
            }
        });
        tally.forEach((field, count) ->
                System.out.println("SURVEY " + field + ": " + count + "  e.g. " + example.get(field)));
    }

    /**
     * The one comparison (docs/testing.md, A calculator, complete, (13)): each request one of what the calculator
     * works out (the estimate, at four times the weight, and each part the checks below compare: early starts, one
     * start, disability, income received, child-rearing, the post-retirement benefit, the survivor's, assignment, the
     * death benefit), drawn with its inputs and compared with the model's.
     */
    @Property
    @CollectsDifferences
    void agreesWithTheModelOnEveryRequest(@ForAll("requests") Check check) {
        Differences.check(check.kind(), check.run());
    }

    private static void hitCaseRegions(CppModel.Case c) {
        REGIONS.hitIf(c.birthDate().getMonthValue() == 2 && c.birthDate().getDayOfMonth() == 29, "feb-29-birth");
        REGIONS.hitIf(!c.divisions().isEmpty(), "divisions");
        REGIONS.hitIf(!c.familyAllowance().isEmpty(), "retirement-crdo");
        REGIONS.hitIf(
                c.pricePath() != null || c.wagePath() != null || !c.asOfYear().equals(CppLaw.LAST_PUBLISHED),
                "projected-year-indexing");
    }

    /**
     * A request: what's compared, a record of its drawn inputs whose text reads back (RecordText), so a saved try
     * replays (-Dspecification.replay); its comparison the method its name names.
     */
    sealed interface Check {
        void compare();

        default Runnable run() {
            return this::compare;
        }

        /** The check's name, its comparison's method's. */
        default String kind() {
            String name = getClass().getSimpleName();
            return Character.toLowerCase(name.charAt(0)) + name.substring(1);
        }
    }

    record AgreesWithTheModel(CppModel.Case c) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().agreesWithTheModel(c);
        }
    }

    record AssignmentAgreesWithTheModel(
            CppModel.Case c,
            CppModel.Case record,
            int months,
            int spouseMonths,
            CppDraws.SharingDraw drawn,
            CppDraws.SpouseDraw spouseDrawn)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .assignmentAgreesWithTheModel(c, record, months, spouseMonths, drawn, spouseDrawn);
        }
    }

    record ChildBenefitsAgreeWithTheModel(CppModel.Case c, int months, int draw, CppDraws.ChildrenDraw drawn)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().childBenefitsAgreeWithTheModel(c, months, draw, drawn);
        }
    }

    record DeathBenefitAgreesWithTheModel(
            CppModel.Case c,
            int draw,
            int startAge,
            boolean survived,
            CppDraws.@Nullable MarriageDraw drawn,
            boolean dividedWhileSeparated,
            @Nullable Integer dividedInMonths)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .deathBenefitAgreesWithTheModel(
                            c, draw, startAge, survived, drawn, dividedWhileSeparated, dividedInMonths);
        }
    }

    record DeathBenefitAfterADivisionAgreesWithTheModel(
            CppModel.Case c, int draw, int startAge, int took, boolean afterItsMonths) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .deathBenefitAfterADivisionAgreesWithTheModel(c, draw, startAge, took, afterItsMonths);
        }
    }

    record DisabilityBenefitsAgreeWithTheModel(CppModel.Case c, int months, int draw) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().disabilityBenefitsAgreeWithTheModel(c, months, draw);
        }
    }

    record DivisionRefusalsAgreeWithTheModel(CppModel.Case c, int months, boolean eachAge) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().divisionRefusalsAgreeWithTheModel(c, months, eachAge);
        }
    }

    record EachAgeOnIncomeReceivedAgreesWithTheModel(CppModel.Case given, int electionMonth, boolean elected)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().eachAgeOnIncomeReceivedAgreesWithTheModel(given, electionMonth, elected);
        }
    }

    record EarlyStartsAgreeWithTheModel(CppModel.Case c) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().earlyStartsAgreeWithTheModel(c);
        }
    }

    record ExclusionsAfterADivisionAgreeWithTheModel(
            CppModel.Case c, int draw, int startAge, int took, boolean afterItsMonths) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .exclusionsAfterADivisionAgreeWithTheModel(c, draw, startAge, took, afterItsMonths);
        }
    }

    record FamilyAllowanceDisabilityAgreesWithTheModel(CppModel.Case base, CppDraws.FamilyDraw drawn) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().familyAllowanceDisabilityAgreesWithTheModel(base, drawn);
        }
    }

    record IncomeReceivedAgreesWithTheModel(CppModel.Case given, int months, int draw) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().incomeReceivedAgreesWithTheModel(given, months, draw);
        }
    }

    record LongRecordDisabilityAgreesWithTheModel(CppModel.Case base, CppDraws.LongRecordDraw drawn) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().longRecordDisabilityAgreesWithTheModel(base, drawn);
        }
    }

    record OneStartAgreesWithTheModel(CppModel.Case c, int months) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().oneStartAgreesWithTheModel(c, months);
        }
    }

    record PensionCeasesWithTheDeath(CppModel.Case c, int draw, int startAge) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().pensionCeasesWithTheDeath(c, draw, startAge);
        }
    }

    record PostRetirementBenefitAgreesWithTheModel(CppModel.Case c, int months, int years, int level, int electionMonth)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .postRetirementBenefitAgreesWithTheModel(c, months, years, level, electionMonth);
        }
    }

    record SelfEmployedAgreesWithTheModel(
            CppModel.Case base, int electionMonth, int after, boolean elected, boolean withSalaries) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .selfEmployedAgreesWithTheModel(base, electionMonth, after, elected, withSalaries);
        }
    }

    record SurvivorBasisAgreesWithTheModel(CppModel.Case c, int draw) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().survivorBasisAgreesWithTheModel(c, draw);
        }
    }

    record SurvivorBesideOwnPensionAgreesWithTheModel(
            CppModel.Case c, int draw, int startAge, CppDraws.OwnBesideDraw drawn, List<CppDraws.ReworkDraw> reworks)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().survivorBesideOwnPensionAgreesWithTheModel(c, draw, startAge, drawn, reworks);
        }
    }

    record SurvivorPensionAgreesWithTheModel(
            CppModel.Case c,
            int draw,
            int startAge,
            int survivorOffset,
            int survivorStartAge,
            CppDraws.Own own,
            CppDraws.@Nullable MarriageDraw marriage,
            boolean divided,
            @Nullable Integer dividedInMonths)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .survivorPensionAgreesWithTheModel(
                            c,
                            draw,
                            startAge,
                            survivorOffset,
                            survivorStartAge,
                            own,
                            marriage,
                            divided,
                            dividedInMonths);
        }
    }

    record SurvivorPensionBefore2019AgreesWithTheModel(
            CppModel.Case c,
            int deathMonth,
            int startAge,
            int survivorOffset,
            CppDraws.Before2019Draw drawn,
            boolean december)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .survivorPensionBefore2019AgreesWithTheModel(
                            c, deathMonth, startAge, survivorOffset, drawn, december);
        }
    }

    record SurvivorPensionBesideDisabilityPensionAgreesWithTheModel(
            CppModel.Case c, int draw, int startAge, int survivorDraw, CppDraws.PensionsDraw pensions)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .survivorPensionBesideDisabilityPensionAgreesWithTheModel(
                            c, draw, startAge, survivorDraw, pensions);
        }
    }

    record SurvivorPensionBesideDisabilityPensionBefore2019AgreesWithTheModel(
            CppModel.Case c, int deathMonth, int startAge, int survivorOffset, CppDraws.PensionsDraw pensions)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .survivorPensionBesideDisabilityPensionBefore2019AgreesWithTheModel(
                            c, deathMonth, startAge, survivorOffset, pensions);
        }
    }

    record SurvivorPensionBesideOwnPensionBefore1998AgreesWithTheModel(
            CppModel.Case c, int deathMonth, int startAge, int survivorMonth, int ownStartAge, int ownBase)
            implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest()
                    .survivorPensionBesideOwnPensionBefore1998AgreesWithTheModel(
                            c, deathMonth, startAge, survivorMonth, ownStartAge, ownBase);
        }
    }

    record SurvivorQualificationAgreesWithTheModel(CppModel.Case c, int draw, int startAge) implements Check {
        @Override
        public void compare() {
            new CppModelComparisonTest().survivorQualificationAgreesWithTheModel(c, draw, startAge);
        }
    }

    /** A stage drawn for each request, without edge cases: the shared draws weigh their own regions. */
    private static <T> Arbitrary<T> at(Arbitrary<T> arbitrary) {
        return arbitrary.withoutEdgeCases();
    }

    /** Every kind of request, weighted (each kind's arbitraries made apart). */
    @Provide
    Arbitrary<Check> requests() {
        return Arbitraries.frequencyOf(
                Tuple.of(4, cases().map(c -> new AgreesWithTheModel(c))),
                Tuple.of(1, earlyCases().map(c -> new EarlyStartsAgreeWithTheModel(c))),
                Tuple.of(
                        1,
                        Combinators.combine(cases(), Generators.between(0, 180))
                                .as((c, months) -> new OneStartAgreesWithTheModel(c, months))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases().filter(c -> !c.divisions().isEmpty()),
                                        Generators.between(0, 180),
                                        Arbitraries.of(true, false),
                                        Generators.between(0, 8))
                                .as((c, months, eachAge, draw) -> {
                                    // Each division's month as drawn, left out, or in the year before its last.
                                    var divisions = new ArrayList<CppModel.Division>();
                                    for (int i = 0; i < c.divisions().size(); i++) {
                                        var d = c.divisions().get(i);
                                        int how = (i == 0 ? draw : draw / 3) % 3;
                                        divisions.add(
                                                how == 0
                                                        ? d
                                                        : d.withTookPlace(
                                                                how == 1
                                                                        ? null
                                                                        : d.to().minusYears(1)
                                                                                .atMonth(12)));
                                    }
                                    var given =
                                            c.toBuilder().divisions(divisions).build();
                                    return new DivisionRefusalsAgreeWithTheModel(given, months, eachAge);
                                })),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        disabledCases(), Generators.between(0, 180), Generators.between(0, 1_000_000))
                                .as((c, months, draw) -> new DisabilityBenefitsAgreeWithTheModel(c, months, draw))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        disabledCases(),
                                        Generators.between(0, 180),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(0, 9))
                                .flatAs((c, months, draw, back) -> at(CppDraws.byMonth(
                                                c,
                                                c.disabilities()
                                                                .getFirst()
                                                                .deemed()
                                                                .getYear()
                                                        - 1
                                                        - back))
                                        .map(given -> new IncomeReceivedAgreesWithTheModel(given, months, draw)))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases().filter(c -> c.serviceCanada() == null),
                                        Generators.between(0, 60),
                                        Generators.between(0, 30),
                                        Generators.chance(4, 1))
                                .flatAs((c, electionMonth, after, elected) -> at(CppDraws.byMonth(
                                                c, c.birthDate().getYear() + 18 + after))
                                        .map(given -> new EachAgeOnIncomeReceivedAgreesWithTheModel(
                                                given, electionMonth, elected)))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases().filter(c -> c.serviceCanada() == null),
                                        Generators.between(0, 60),
                                        Generators.between(0, 30),
                                        Generators.chance(3, 1),
                                        Generators.chance(2, 1))
                                .as((c, electionMonth, after, elected, withSalaries) ->
                                        new SelfEmployedAgreesWithTheModel(
                                                c, electionMonth, after, elected, withSalaries))),
                Tuple.of(
                        1,
                        Combinators.combine(cases(), CppDraws.longRecords())
                                .as((base, drawn) -> new LongRecordDisabilityAgreesWithTheModel(base, drawn))),
                Tuple.of(
                        1,
                        Combinators.combine(cases(), CppDraws.families())
                                .as((base, drawn) -> new FamilyAllowanceDisabilityAgreesWithTheModel(base, drawn))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        childCases(),
                                        Generators.between(0, 180),
                                        Generators.between(0, 1_000_000),
                                        CppDraws.children())
                                .as((c, months, draw, drawn) ->
                                        new ChildBenefitsAgreeWithTheModel(c, months, draw, drawn))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases(),
                                        Generators.between(0, 120),
                                        Generators.between(0, 12),
                                        Generators.between(0, 2_000),
                                        Generators.between(0, 24))
                                .as((c, months, years, level, electionMonth) ->
                                        new PostRetirementBenefitAgreesWithTheModel(
                                                c, months, years, level, electionMonth))),
                Tuple.of(
                        1,
                        Combinators.combine(cases(), Generators.between(0, 1_000_000))
                                .as((c, draw) -> new SurvivorBasisAgreesWithTheModel(c, draw))),
                Tuple.of(
                        1,
                        Combinators.combine(cases(), Generators.between(0, 1_000_000), Generators.between(60, 75))
                                .as((c, draw, startAge) ->
                                        new SurvivorQualificationAgreesWithTheModel(c, draw, startAge))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases(),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(60, 75),
                                        Generators.between(-180, 180),
                                        Generators.between(59, 75),
                                        CppDraws.own(),
                                        CppDraws.marriages().injectNull(0.75),
                                        Generators.chance(6, 1))
                                .flatAs((c, draw, startAge, survivorOffset, survivorStartAge, own, marriage, divided) ->
                                        at(Generators.between(-2, 36).injectNull(0.8))
                                                .map(dividedIn -> new SurvivorPensionAgreesWithTheModel(
                                                        c,
                                                        draw,
                                                        startAge,
                                                        survivorOffset,
                                                        survivorStartAge,
                                                        own,
                                                        marriage,
                                                        divided,
                                                        dividedIn)))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases(),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(60, 75),
                                        CppDraws.ownBeside(),
                                        CppDraws.reworks())
                                .as((c, draw, startAge, own, reworks) -> new SurvivorBesideOwnPensionAgreesWithTheModel(
                                        c, draw, startAge, own, reworks))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        earlyCases(),
                                        Generators.between(0, 215),
                                        Generators.between(60, 75),
                                        Generators.between(-12, 360),
                                        CppDraws.before2019(),
                                        Generators.chance(3, 1))
                                .as((c, deathMonth, startAge, survivorOffset, draw, december) ->
                                        new SurvivorPensionBefore2019AgreesWithTheModel(
                                                c, deathMonth, startAge, survivorOffset, draw, december))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        earlyCases(),
                                        Generators.between(0, 35),
                                        Generators.between(60, 75),
                                        Generators.between(0, 23),
                                        Generators.between(60, 61),
                                        Generators.between(0, 100_000))
                                .as((c, deathMonth, startAge, survivorMonth, ownStartAge, ownBase) ->
                                        new SurvivorPensionBesideOwnPensionBefore1998AgreesWithTheModel(
                                                c, deathMonth, startAge, survivorMonth, ownStartAge, ownBase))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases(),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(60, 75),
                                        Generators.between(0, 1_000_000),
                                        CppDraws.pensions())
                                .as((c, draw, startAge, survivorDraw, pensions) ->
                                        new SurvivorPensionBesideDisabilityPensionAgreesWithTheModel(
                                                c, draw, startAge, survivorDraw, pensions))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        earlyCases(),
                                        Generators.between(0, 347),
                                        Generators.between(60, 75),
                                        Generators.between(-12, 360),
                                        CppDraws.pensions())
                                .as((c, deathMonth, startAge, survivorOffset, draw) ->
                                        new SurvivorPensionBesideDisabilityPensionBefore2019AgreesWithTheModel(
                                                c, deathMonth, startAge, survivorOffset, draw))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases(),
                                        cases(),
                                        Generators.between(0, 180),
                                        Generators.between(0, 180),
                                        CppDraws.sharing(),
                                        CppDraws.spouse())
                                .flatAs((c, other, months, spouseMonths, sharing, spouse) -> at(spouseRecord(
                                                c, other, spouseMonths, spouse))
                                        .map(record -> new AssignmentAgreesWithTheModel(
                                                c, record, months, spouseMonths, sharing, spouse)))),
                Tuple.of(
                        1,
                        Combinators.combine(cases(), Generators.between(0, 1_000_000), Generators.between(60, 75))
                                .as((c, draw, startAge) -> new PensionCeasesWithTheDeath(c, draw, startAge))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        cases(),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(60, 75),
                                        Arbitraries.of(true, false),
                                        CppDraws.marriages().injectNull(2.0 / 3),
                                        Arbitraries.frequencyOf(
                                                Tuple.of(3, Arbitraries.just(false)),
                                                Tuple.of(1, Arbitraries.just(true))),
                                        Generators.between(-6, 12).injectNull(0.75))
                                .as((c, draw, startAge, survived, marriage, divided, dividedIn) ->
                                        new DeathBenefitAgreesWithTheModel(
                                                c, draw, startAge, survived, marriage, divided, dividedIn))),
                Tuple.of(
                        2,
                        Combinators.combine(
                                        disabledCases(),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(60, 75),
                                        Generators.between(0, 1_000_000),
                                        Arbitraries.of(true, false))
                                .as((c, draw, startAge, took, after) ->
                                        new DeathBenefitAfterADivisionAgreesWithTheModel(
                                                c, draw, startAge, took, after))),
                Tuple.of(
                        2,
                        Combinators.combine(
                                        disabledCases(),
                                        Generators.between(0, 1_000_000),
                                        Generators.between(60, 75),
                                        Generators.between(0, 1_000_000),
                                        Arbitraries.of(true, false))
                                .as((c, draw, startAge, took, after) -> new ExclusionsAfterADivisionAgreeWithTheModel(
                                        c, draw, startAge, took, after))));
    }

    void agreesWithTheModel(CppModel.Case c) {
        REGIONS.hit("retirement");
        hitCaseRegions(c);
        Differences.of(differences(c));
    }

    void earlyStartsAgreeWithTheModel(CppModel.Case c) {
        REGIONS.hit("early-starts");
        hitCaseRegions(c);
        Differences.of(differences(c));
    }

    /**
     * One start in any month from the month after 60 to the month after 75 (s. 67(3.1) sets no latest; Regulations s.
     * 78.4 stops the increase at 60 months, s. 49(b)(i) the contributory period at 70): its parts, factor and amount.
     */
    void oneStartAgreesWithTheModel(CppModel.Case c, int months) {
        REGIONS.hit("one-start");
        hitCaseRegions(c);
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), CppLaw.EARLIEST_AGE)
                .plusMonths(months);
        var m = CppModel.oneStart(c, CppModel.Wages.of(c), firstPayment);
        var e = CppEngine.oneStartPension(c, firstPayment);
        assertThat(List.of(CppModel.cents(m.mpea()), m.base(), m.firstAdditional(), m.secondAdditional(), m.nominal()))
                .as("first payment %s", firstPayment)
                .usingElementComparator(BigDecimal::compareTo)
                .isEqualTo(List.of(e.mpea(), e.base(), e.firstAdditional(), e.secondAdditional(), e.nominal()));
        assertThat(e.factor()).as("first payment %s", firstPayment).isEqualByComparingTo(asGiven(m.factor()));
        // In pay month by month for 15 years: a division after the start changes it from the month after (s. 46(4)).
        YearMonth until = firstPayment.plusYears(15);
        assertThat(CppEngine.retirementInPay(c, firstPayment, until))
                .as("in pay from %s", firstPayment)
                .isEqualTo(CppModel.retirementInPay(c, m, until));
    }

    /**
     * A division's month refused where the request can't give it so (s. 55.1(1)(c)(i): not before its last year; none
     * where its last year isn't before both the year 65 is reached in and the first payment's): on each age's estimate,
     * or one start from any month from the month after 60 to the month after 75.
     */
    void divisionRefusalsAgreeWithTheModel(CppModel.Case c, int months, boolean eachAge) {
        REGIONS.hit("division-refusals");
        hitCaseRegions(c);
        YearMonth firstPayment = eachAge
                ? null
                : CppModel.reaches(YearMonth.from(c.birthDate()), CppLaw.EARLIEST_AGE)
                        .plusMonths(months);
        assertThat(CppEngine.refusals(c, firstPayment))
                .as("first payment %s", firstPayment)
                .isEqualTo(CppModel.divisionRefusals(c, firstPayment));
    }

    /**
     * What each disability gives (s. 44(1)(b), (h), 56, 59.2, 69, 70, 70.01, 70.02), each benefit's months, minimum
     * qualifying period, parts and amounts in pay to 70: a case with disabilities, the pension asked from any month
     * from the month after 60 to the month after 75 (the earlier s. 70(2) deems where it does), dead in a third of
     * them.
     */
    void disabilityBenefitsAgreeWithTheModel(CppModel.Case c, int months, int draw) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth firstPayment = CppModel.reaches(birth, CppLaw.EARLIEST_AGE).plusMonths(months);
        YearMonth death =
                draw % 3 == 0 ? death(c, draw, c.disabilities().getFirst().deemed()) : null;
        REGIONS.hit("disability");
        hitCaseRegions(c);
        var wages = CppModel.Wages.of(c);
        var model =
                CppModel.disabilityBenefits(c, wages, CppModel.retirementStart(c, wages, firstPayment, death), death)
                        .stream()
                        .map(b -> {
                            var parts = b.parts();
                            return parts == null
                                    ? b
                                    : b.toBuilder()
                                            .parts(new CppModel.Parts(
                                                    CppModel.cents(parts.mpea()),
                                                    parts.base(),
                                                    parts.first(),
                                                    parts.second()))
                                            .build();
                        })
                        .toList();
        assertThat(CppEngine.disabilityBenefits(c, firstPayment, death, CppModel.reaches(birth, CppLaw.LATEST_AGE)))
                .as("first payment %s, death %s", firstPayment, death)
                .isEqualTo(model);
    }

    /**
     * Income received by month (s. 12(1)): a case with disabilities whose years from one to ten before the first is
     * deemed are given by month instead, each year's spread unevenly over its months (some none), the pension asked from any
     * month from the month after 60 to the month after 75, dead in a third (not before it), an election to stop made in a fifth (from the
     * pension's and CPT30's first month to its last): the pension, what each disability gives, and each year's
     * post-retirement benefit from the months received.
     */
    void incomeReceivedAgreesWithTheModel(CppModel.Case given, int months, int draw) {
        YearMonth birth = YearMonth.from(given.birthDate());
        YearMonth firstPayment = CppModel.reaches(birth, CppLaw.EARLIEST_AGE).plusMonths(months);
        YearMonth death = draw % 3 == 0
                ? death(given, draw, given.disabilities().getFirst().deemed())
                : null;
        YearMonth election = draw % 5 == 1
                ? election(given, firstPayment, Year.of(firstPayment.getYear() + draw % 4), 1 + draw % 12)
                : null;
        if (election != null && death != null && death.isBefore(election)) {
            election = null;
        }
        Assume.that(death == null || !death.isBefore(firstPayment));
        REGIONS.hit("income-received");
        REGIONS.hitIf(election != null, "cpt30-stop-election");
        hitCaseRegions(given);
        var wages = CppModel.Wages.of(given);
        var c1 = CppModel.contributory(given, election, death);
        YearMonth start = CppModel.retirementStart(c1, wages, firstPayment, death);
        var read = CppModel.payable(c1, wages, start, death);
        var benefits = new TreeMap<Year, CppEngine.PostRetirement>();
        YearMonth made = election;
        YearMonth scheduleUntil = later(firstPayment, CppModel.reaches(birth, CppLaw.LATEST_AGE));
        YearMonth lastPaidMonth = death != null && death.isBefore(scheduleUntil) ? death : scheduleUntil;
        Year lastPaidYear = lastPaidMonth.isBefore(start)
                ? Year.of(start.getYear()).minusYears(1)
                : Year.of(lastPaidMonth.getYear());
        CppModel.postRetirementEarnings(read, start).forEach((year, earned) -> {
            BigDecimal monthly = CppModel.postRetirementBenefit(
                    c1,
                    wages,
                    year,
                    earned,
                    firstPayment,
                    made != null && made.getYear() == year.getValue() ? made : null);
            benefits.put(
                    year,
                    new CppEngine.PostRetirement(
                            monthly, CppModel.postRetirementBenefitInPay(c1, monthly, year, lastPaidYear)));
        });
        var model = new CppEngine.Received(
                start,
                CppModel.oneStart(c1, wages, firstPayment).nominal(),
                CppModel.disabilityBenefits(c1, wages, start, death).stream()
                        .map(b -> {
                            var parts = b.parts();
                            return parts == null
                                    ? b
                                    : b.toBuilder()
                                            .parts(new CppModel.Parts(
                                                    CppModel.cents(parts.mpea()),
                                                    parts.base(),
                                                    parts.first(),
                                                    parts.second()))
                                            .build();
                        })
                        .toList(),
                benefits);
        var engine = CppEngine.received(given, firstPayment, death, election);
        assertThat(engine)
                .as("first payment %s, death %s, election %s", firstPayment, death, election)
                .usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(model);
    }

    /**
     * EACH_AGE on income received by month (s. 12(1)): a case whose years from one 0 to 30 after 18 are given by month
     * instead, each year's spread unevenly; an election to stop made in a fifth, in any month CPT30 takes it in (from
     * the day after the 65th birthday to the day before the 70th), reaching the ages first paid by then (s.
     * 12(1)(c)(i)).
     */
    void eachAgeOnIncomeReceivedAgreesWithTheModel(CppModel.Case given, int electionMonth, boolean elected) {
        YearMonth drawn = CppLaw.firstElectionMonth(given.birthDate()).plusMonths(electionMonth);
        YearMonth last = CppLaw.lastElectionMonth(given.birthDate());
        YearMonth election = elected ? (drawn.isAfter(last) ? last : drawn) : null;
        REGIONS.hit("income-received");
        REGIONS.hitIf(election != null, "cpt30-stop-election");
        hitCaseRegions(given);
        Differences.of(differences(CppModel.estimate(given, election), CppEngine.estimate(given, election)));
    }

    /**
     * EACH_AGE on self-employed earnings (CPP Act ss. 13, 14, 52(1)(b), 53, 53.1, 53.2): moves years from
     * {@code earnings} to {@code selfEmployed} (alone or beside monthly salaries), across 18, 70, disability, and
     * Schedule 8 / CPT30 elections to stop.
     */
    void selfEmployedAgreesWithTheModel(
            CppModel.Case base, int electionMonth, int after, boolean elected, boolean withSalaries) {
        int fromYear = base.birthDate().getYear() + 18 + after;
        var keptEarnings = new TreeMap<Year, BigDecimal>();
        var selfEmployed = new TreeMap<Year, BigDecimal>();
        var received = new TreeMap<YearMonth, BigDecimal>(base.received());
        base.earnings().forEach((year, amount) -> {
            if (year.getValue() < fromYear) {
                keptEarnings.put(year, amount);
            } else if (withSalaries && amount.signum() > 0) {
                BigDecimal half = amount.divide(BigDecimal.TWO, 2, java.math.RoundingMode.HALF_UP);
                selfEmployed.put(year, half);
                BigDecimal monthly = half.divide(BigDecimal.valueOf(12), 2, java.math.RoundingMode.HALF_UP);
                for (int m = 1; m <= 12; m++) {
                    received.put(year.atMonth(m), monthly);
                }
            } else {
                selfEmployed.put(year, amount);
            }
        });
        CppModel.Case given = base.toBuilder()
                .earnings(keptEarnings)
                .selfEmployed(selfEmployed)
                .received(received)
                .future(null)
                .build();
        // For a Schedule 8 election (no employment income in the election year), earliest is month after 65th birthday.
        YearMonth first = withSalaries
                ? CppLaw.firstElectionMonth(given.birthDate())
                : YearMonth.from(given.birthDate().plusYears(CppLaw.STANDARD_AGE))
                        .plusMonths(1);
        YearMonth last = withSalaries
                ? CppLaw.lastElectionMonth(given.birthDate())
                : YearMonth.from(given.birthDate().plusYears(CppLaw.LATEST_AGE));
        YearMonth drawn = first.plusMonths(electionMonth);
        YearMonth election = elected ? (drawn.isAfter(last) ? last : drawn) : null;
        // A year with no self-employed earnings takes the employee's election (CPT30), whose last month can be the one
        // before Schedule 8's: one born on the first of a month is under 70 only to the month before the birthday's.
        if (election != null
                && !selfEmployed.containsKey(Year.from(election))
                && election.isAfter(CppLaw.lastElectionMonth(given.birthDate()))) {
            election = CppLaw.lastElectionMonth(given.birthDate());
        }
        REGIONS.hit("self-employed");
        REGIONS.hitIf(election != null, "cpt30-stop-election");
        REGIONS.hitIf(selfEmployed.containsKey(Year.of(2027)), "base-rate-2027");
        hitCaseRegions(given);
        Differences.of(differences(CppModel.estimate(given, election), CppEngine.estimate(given, election)));
    }

    /**
     * s. 44(2)(a)(i.1)'s 25 years about its coming into force (S.C. 2007, c. 11, s. 36): one born 1940 to 1965 who
     * earned the YMPE for 22 to 30 years from 18 and then in some of the years before a disability deemed from 2004 to
     * 2011, applied for up to 15 months after (or not said), deemed under s. 44(1)(b)(ii) up to 30 months before in a
     * half; the pension asked at 65.
     */
    void longRecordDisabilityAgreesWithTheModel(CppModel.Case base, CppDraws.LongRecordDraw drawn) {
        LocalDate birth = drawn.birth();
        YearMonth deemed = YearMonth.of(drawn.deemedYear(), drawn.deemedMonth());
        Assume.that(deemed.isBefore(CppModel.reaches(YearMonth.from(birth), CppLaw.STANDARD_AGE)));
        REGIONS.hit("disability-long-record");
        var wages = CppModel.Wages.of(base);
        var earnings = new TreeMap<Year, BigDecimal>();
        int first = Math.max(1966, birth.getYear() + 19);
        for (int year = first; year <= deemed.getYear(); year++) {
            boolean early = year < birth.getYear() + 19 + drawn.full();
            if (early || drawn.later().get(year - first)) {
                earnings.put(Year.of(year), wages.ympe(Year.of(year)));
            }
        }
        YearMonth became = drawn.becameBack() == null ? deemed : deemed.minusMonths(drawn.becameBack());
        YearMonth applied = drawn.appliedAfter() == null ? null : deemed.plusMonths(drawn.appliedAfter());
        var c = base.toBuilder()
                .birthDate(birth)
                .earnings(earnings)
                .familyAllowance(List.of())
                .disabilities(List.of(new CppModel.Disabled(deemed, became, null, applied)))
                .future(null)
                .serviceCanada(null)
                .divisions(List.of())
                .build();
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(birth), CppLaw.STANDARD_AGE);
        var cw = CppModel.Wages.of(c);
        var model =
                CppModel.disabilityBenefits(c, cw, CppModel.retirementStart(c, cw, firstPayment, null), null).stream()
                        .map(b -> b.parts() == null
                                ? b
                                : b.toBuilder()
                                        .parts(new CppModel.Parts(
                                                CppModel.cents(b.parts().mpea()),
                                                b.parts().base(),
                                                b.parts().first(),
                                                b.parts().second()))
                                        .build())
                        .toList();
        assertThat(CppEngine.disabilityBenefits(c, firstPayment, null, firstPayment.plusYears(5)))
                .isEqualTo(model);
    }

    /**
     * s. 44(2.2): one born 1955 to 1980 who earned the YMPE from 18 to the year before a child born when they're 24 to
     * 34 and little or nothing after, a family allowance recipient to the child's seventh birthday's month (its birth
     * month said in three quarters, and then in half the run given to up to 18, the months a child benefit's eligible
     * individual: Regulations s. 77(1)(c) keeps those under seven), became disabled in a month of the year the child reached seven (s. 2(2)) and was
     * deemed so 16 to 40 months later, applying then (s. 44(1)(b)(ii)); the pension asked at 65.
     */
    void familyAllowanceDisabilityAgreesWithTheModel(CppModel.Case base, CppDraws.FamilyDraw drawn) {
        LocalDate birth = drawn.birth();
        LocalDate childBirth = birth.plusYears(drawn.childAge()).plusDays(drawn.childDays());
        YearMonth born = YearMonth.from(childBirth);
        boolean bornGiven = drawn.bornGiven();
        var run = new CppModel.Months(
                born.plusMonths(1),
                bornGiven && drawn.shortBy() != null
                        ? born.plusYears(18).minusMonths(drawn.shortBy())
                        : born.plusYears(7));
        YearMonth reached = CppModel.reaches(born, CppLaw.FAMILY_ALLOWANCE_DEEMED_AGE);
        YearMonth became = YearMonth.of(reached.getYear(), drawn.becameMonth());
        YearMonth deemed = became.plusMonths(drawn.deemedAfter());
        Assume.that(deemed.isBefore(CppModel.reaches(YearMonth.from(birth), CppLaw.STANDARD_AGE)));
        REGIONS.hit("disability-crdo");
        var wages = CppModel.Wages.of(base);
        var earnings = new TreeMap<Year, BigDecimal>();
        int first = Math.max(1966, birth.getYear() + 19);
        for (int year = first; year <= deemed.getYear(); year++) {
            Year y = Year.of(year);
            if (year < childBirth.getYear()) {
                earnings.put(y, wages.ympe(y));
            } else if (drawn.earned().get(year - first) >= 0) {
                earnings.put(y, BigDecimal.valueOf(drawn.earned().get(year - first)));
            }
        }
        var c = base.toBuilder()
                .birthDate(birth)
                .earnings(earnings)
                .familyAllowance(List.of(run))
                .childrenBorn(bornGiven ? Map.of(run, born) : Map.of())
                .disabilities(List.of(new CppModel.Disabled(deemed, became, null, deemed)))
                .future(null)
                .serviceCanada(null)
                .divisions(List.of())
                .build();
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(birth), CppLaw.STANDARD_AGE);
        var cw = CppModel.Wages.of(c);
        var model =
                CppModel.disabilityBenefits(c, cw, CppModel.retirementStart(c, cw, firstPayment, null), null).stream()
                        .map(b -> b.parts() == null
                                ? b
                                : b.toBuilder()
                                        .parts(new CppModel.Parts(
                                                CppModel.cents(b.parts().mpea()),
                                                b.parts().base(),
                                                b.parts().first(),
                                                b.parts().second()))
                                        .build())
                        .toList();
        assertThat(CppEngine.disabilityBenefits(c, firstPayment, null, firstPayment.plusYears(5)))
                .isEqualTo(model);
    }

    /**
     * The disabled contributor's child's and orphan's benefits (s. 44(1)(e), (f), 59, 74, 76) of one to three children
     * born when the contributor is 18 to 50 (one after the death in a tenth), each at school in runs from 17 to 26,
     * full-time or part-time, with gaps (or not at all in a quarter), dying in a twentieth; the contributor's pension
     * asked from any month from 60 to 75, dead in half the cases and leaving a survivor in half of those; amounts in pay
     * to the last child's 26th birthday.
     */
    void childBenefitsAgreeWithTheModel(CppModel.Case c, int months, int draw, CppDraws.ChildrenDraw drawn) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth firstPayment = CppModel.reaches(birth, CppLaw.EARLIEST_AGE).plusMonths(months);
        YearMonth death = !drawn.dies()
                ? null
                : death(
                        c,
                        draw,
                        c.disabilities().isEmpty()
                                ? c.asOfYear().atMonth(1)
                                : c.disabilities().getFirst().deemed());
        boolean survivor = death != null && drawn.survivor();
        REGIONS.hit("child-benefits");
        hitCaseRegions(c);
        var children = new ArrayList<CppModel.Child>();
        YearMonth until = birth;
        for (int i = 0; i < drawn.count(); i++) {
            var d = drawn.children().get(i);
            LocalDate born = c.birthDate().plusMonths(12L * 18 + d.bornMonths());
            if (death != null && d.afterDeath()) {
                born = death.plusMonths(d.afterDeathMonths()).atDay(d.afterDeathDay());
            }
            var school = new ArrayList<CppModel.School>();
            if (d.schooled()) {
                YearMonth from = YearMonth.from(born).plusYears(17).plusMonths(d.firstOffset());
                for (var spell : d.spells()) {
                    if (!from.isBefore(YearMonth.from(born).plusYears(26))) {
                        break;
                    }
                    YearMonth to = from.plusMonths(spell.length());
                    school.add(new CppModel.School(from, to, spell.partTime()));
                    from = to.plusMonths(spell.month() ? 1 : spell.gap());
                }
            }
            YearMonth died =
                    d.diedMonths() == null ? null : YearMonth.from(born).plusMonths(d.diedMonths());
            children.add(CppModel.Child.builder()
                    .birthDate(born)
                    .death(died)
                    .school(school)
                    .build());
            until = later(until, YearMonth.from(born).plusYears(26));
        }
        Year lastYear = Year.of(until.getYear());
        var model = CppModel.childBenefits(c, CppModel.Wages.of(c), firstPayment, death, survivor, children).stream()
                .map(b -> b.toBuilder()
                        .inPay(b.inPay().entrySet().stream()
                                .filter(e -> !Year.from(e.getKey()).isAfter(lastYear))
                                .collect(
                                        TreeMap<YearMonth, BigDecimal>::new,
                                        (m, e) -> m.put(e.getKey(), e.getValue()),
                                        Map::putAll))
                        .build())
                .sorted(BY_RUN)
                .toList();
        // In the order of their runs: the response's order of its list is no figure.
        assertThat(CppEngine.childBenefits(c, firstPayment, death, survivor, children, until).stream()
                        .sorted(BY_RUN)
                        .toList())
                .as("first payment %s, death %s, survivor %s, children %s", firstPayment, death, survivor, children)
                .isEqualTo(model);
    }

    private static final Comparator<CppModel.ChildBenefit> BY_RUN = Comparator.comparing(CppModel.ChildBenefit::type)
            .thenComparingInt(CppModel.ChildBenefit::child)
            .thenComparing(CppModel.ChildBenefit::first);

    /**
     * The post-retirement benefit (s. 59.1) a year's earnings earn, the pension first paid in any month from the month
     * after 60 to the month after 70 and the year any from the pension's to the 72nd birthday's (none once 70 is
     * reached), the earnings from none to twice the year's YAMPE, a fifth of them at or about the basic exemption, and
     * an election to stop contributing in about half the years, made in any month of the year from the pension's and
     * CPT30's first to its last.
     */
    void postRetirementBenefitAgreesWithTheModel(CppModel.Case c, int months, int years, int level, int electionMonth) {
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), CppLaw.EARLIEST_AGE)
                .plusMonths(months);
        Year year = Year.of(firstPayment.getYear()).plusYears(years);
        var wages = CppModel.Wages.of(c);
        BigDecimal earnings = level < 400
                ? BigDecimal.valueOf(3_000L + level * 2L)
                : wages.yampe(year)
                        .multiply(BigDecimal.valueOf(level - 400))
                        .divide(BigDecimal.valueOf(800), 0, RoundingMode.HALF_UP);
        YearMonth election = election(c, firstPayment, year, electionMonth);
        REGIONS.hit("post-retirement-benefit");
        REGIONS.hitIf(election != null, "cpt30-stop-election");
        hitCaseRegions(c);
        YearMonth until = later(firstPayment, year.plusYears(4).atMonth(12));
        BigDecimal modelMonthly = CppModel.postRetirementBenefit(c, wages, year, earnings, firstPayment, election);
        var model = new CppEngine.PostRetirement(
                modelMonthly, CppModel.postRetirementBenefitInPay(c, modelMonthly, year, Year.from(until)));
        assertThat(CppEngine.postRetirementBenefit(c, year, earnings, firstPayment, election, until))
                .as("first payment %s, %s earning %s, election %s", firstPayment, year, earnings, election)
                .usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(model);
    }

    /**
     * The month of {@code year} an election under s. 12(1)(c)(ii) is made in: {@code month} of it where that's from the
     * pension's first payment and CPT30's first month ({@link CppLaw#firstElectionMonth}, taking effect the month
     * after, s. 12(1.1)(b), when 65 is deemed reached, s. 2(2), or later) to its last; else none.
     */
    private static @Nullable YearMonth election(CppModel.Case c, YearMonth firstPayment, Year year, int month) {
        if (month < 1 || month > 12) {
            return null;
        }
        YearMonth made = year.atMonth(month);
        boolean allowed = !made.isBefore(firstPayment)
                && !made.isBefore(CppLaw.firstElectionMonth(c.birthDate()))
                && !made.isAfter(CppLaw.lastElectionMonth(c.birthDate()));
        return allowed ? made : null;
    }

    /**
     * The survivor's pension's basis when the contributor dies before their pension (s. 57(2)(c)(i), (3), 58(3) to
     * (3.6)), each part to the cent, for a death in any month from the as-of year (or 18) to the 70th birthday's.
     */
    void survivorBasisAgreesWithTheModel(CppModel.Case c, int draw) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth from = later(c.asOfYear().atMonth(1), CppModel.reaches(birth, CppLaw.CONTRIBUTORY_AGE));
        YearMonth until = CppModel.reaches(birth, CppLaw.LATEST_AGE).minusMonths(1);
        // Service Canada's estimate has none: it stands.
        Assume.that(!from.isAfter(until) && c.serviceCanada() == null);
        YearMonth death = from.plusMonths(draw % (from.until(until, ChronoUnit.MONTHS) + 1));
        YearMonth latest = CppModel.reaches(birth, CppLaw.LATEST_AGE);
        // A disability pension to 65 has the pension deemed applied for from 65 (s. 70(2)), a death after it no basis.
        Assume.that(death.isBefore(CppModel.retirementStart(c, CppModel.Wages.of(c), latest, death)));
        REGIONS.hit("survivor-basis");
        hitCaseRegions(c);
        var model = CppModel.survivorBasis(c, CppModel.Wages.of(c), death, latest);
        var engine = CppEngine.survivorBasis(c, death);
        assertThat(engine)
                .as("death %s", death)
                .isEqualTo(
                        new CppModel.Parts(CppModel.cents(model.mpea()), model.base(), model.first(), model.second()));
    }

    /**
     * The minimum qualifying period (s. 44(3)) for a death in any month from the as-of year (or 18) to 80, the pension
     * at any start from 60 to 75.
     */
    void survivorQualificationAgreesWithTheModel(CppModel.Case c, int draw, int startAge) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth from = later(c.asOfYear().atMonth(1), CppModel.reaches(birth, CppLaw.CONTRIBUTORY_AGE));
        YearMonth until = CppModel.reaches(birth, 80);
        Assume.that(!from.isAfter(until));
        REGIONS.hit("survivor-qualification");
        hitCaseRegions(c);
        YearMonth death = from.plusMonths(draw % (from.until(until, ChronoUnit.MONTHS) + 1));
        YearMonth firstPayment = CppModel.reaches(birth, startAge);
        assertThat(CppEngine.survivorQualification(c, death, firstPayment))
                .as("death %s, first payment %s", death, firstPayment)
                .isEqualTo(CppModel.survivorQualification(c, CppModel.Wages.of(c), death, firstPayment));
    }

    /**
     * The survivor's pension (s. 58(1), (2)) each month for three years from the death, for a death in any month from
     * 2026 (the flat rate's year, ESDC's figure the model holds) or 18 to 80, the pension at any start from 60 to 75;
     * the survivor born up to 15 years either side, their own pension at any start from 60 to 75 with parts drawn to
     * $1,500 (base) and $400 (each additional), or none; in a quarter of the cases married within the year before the
     * death (s. 63(7), (7.1)), each of its facts drawn, and in a seventh after a division while separated (s. 44.2).
     * The death is in December in a quarter more, the month qualified in the next year (s. 58(9)).
     */
    void survivorPensionAgreesWithTheModel(
            CppModel.Case c,
            int draw,
            int startAge,
            int survivorOffset,
            int survivorStartAge,
            CppDraws.Own own,
            CppDraws.@Nullable MarriageDraw marriage,
            boolean divided,
            @Nullable Integer dividedInMonths) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth death = death(c, draw);
        REGIONS.hit("survivor-pension");
        hitCaseRegions(c);
        // A December death in a quarter of the draws (s. 58(9): qualified the next January).
        if ((draw / 403) % 4 == 0) {
            death = inDecember(c, death);
        }
        YearMonth firstPayment = CppModel.reaches(birth, startAge);
        LocalDate survivorBirth = c.birthDate().plusMonths(survivorOffset);
        // 59: none of their own.
        var ownPension = survivorStartAge < CppLaw.EARLIEST_AGE
                ? null
                : CppModel.OwnPension.builder()
                        .firstPayment(CppModel.reaches(YearMonth.from(survivorBirth), survivorStartAge))
                        .indexedFrom(Year.of(CppModel.reaches(YearMonth.from(survivorBirth), survivorStartAge)
                                .getYear()))
                        .base(BigDecimal.valueOf(own.base(), 2))
                        .first(BigDecimal.valueOf(own.first(), 2))
                        .second(BigDecimal.valueOf(own.second(), 2))
                        .build();
        LocalDate died = dayOf(death, draw);
        var survivor = CppModel.Survivor.builder()
                .birthDate(survivorBirth)
                .own(ownPension)
                .marriage(marriage == null ? null : marriage.at(died))
                .dividedWhileSeparated(divided)
                .dividedWhileSeparatedIn(dividedInMonths == null ? null : death.plusMonths(dividedInMonths))
                .build();
        YearMonth until = death.plusMonths(36);
        assertThat(CppEngine.survivorPension(c, died, firstPayment, survivor, until))
                .as("death %s, first payment %s, %s", died, firstPayment, survivor)
                .isEqualTo(CppModel.survivorPension(c, CppModel.Wages.of(c), died, firstPayment, survivor, until));
    }

    /**
     * The survivor's pension and the survivor's own retirement pension beside it (s. 46(5), 58(2)), each month for eight
     * years from a death in any month from 2019 to 80 (December in a quarter more): the survivor 55 to 67 at the death,
     * so across 65; see {@link CppDraws#ownBeside}; the own pension reworked by none, one or two divisions after its
     * start ({@link CppDraws#reworks}). The law's refusals of the factor and the benefit's runs are compared
     * first ({@link CppModel#survivorRefusals}); a request refused has no months compared.
     */
    void survivorBesideOwnPensionAgreesWithTheModel(
            CppModel.Case c, int draw, int startAge, CppDraws.OwnBesideDraw drawn, List<CppDraws.ReworkDraw> reworks) {
        YearMonth death = death(c, draw, YearMonth.parse("2019-01"));
        REGIONS.hit("survivor-beside-own");
        hitCaseRegions(c);
        if ((draw / 403) % 4 == 0) {
            death = inDecember(c, death);
        }
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), startAge);
        LocalDate died = dayOf(death, draw);
        YearMonth born = death.minusMonths(drawn.ageAtDeath());
        if (drawn.lateBirthday()) {
            born = YearMonth.of(born.getYear(), 11 + drawn.ageAtDeath() % 2);
        }
        LocalDate survivorBirth = born.atDay(1 + (draw / 7) % 28);
        YearMonth ownStart = CppModel.reaches(born, drawn.startAge());
        var own = CppModel.OwnPension.builder()
                .firstPayment(ownStart)
                .indexedFrom(Year.of(ownStart.getYear() + drawn.laterEstimate()))
                .base(BigDecimal.valueOf(drawn.own().base(), 2))
                .first(BigDecimal.valueOf(drawn.own().first(), 2))
                .second(BigDecimal.valueOf(drawn.own().second(), 2))
                .adjustmentFactor(drawn.factor() == null ? null : BigDecimal.valueOf(drawn.factor(), 3));
        YearMonth previous = ownStart;
        var reworked = new ArrayList<CppModel.Rework>();
        for (var rework : reworks) {
            previous = rework.from(previous);
            reworked.add(new CppModel.Rework(
                    previous,
                    BigDecimal.valueOf(rework.base(), 2),
                    BigDecimal.valueOf(rework.first(), 2),
                    BigDecimal.valueOf(rework.second(), 2),
                    BigDecimal.valueOf(rework.factor(), 3)));
        }
        own.reworked(reworked);
        var runs = new ArrayList<CppModel.Months>();
        YearMonth reach65 = CppModel.reaches(born, CppLaw.STANDARD_AGE);
        YearMonth from = ownStart.plusMonths(drawn.benefitRuns().getFirst().startOffset());
        for (int index = 0; index < (drawn.startAge() < CppLaw.STANDARD_AGE ? drawn.runs() : 0); index++) {
            var run = drawn.benefitRuns().get(index);
            // Mostly valid: from February 2019 (s. 70.01) unless drawn before the own pension, by 65 (s. 70.02(b))
            // unless the longest.
            if (run.startOffset() >= 0 && from.isBefore(CppLaw.POST_RETIREMENT_DISABILITY_FROM.plusMonths(1))) {
                from = CppLaw.POST_RETIREMENT_DISABILITY_FROM.plusMonths(1);
            }
            if (from.isAfter(reach65)) {
                break;
            }
            YearMonth to = from.plusMonths(run.length());
            if (to.isAfter(reach65) && run.length() < 30) {
                to = reach65;
            }
            runs.add(new CppModel.Months(from, to));
            from = to.plusMonths(run.gap());
        }
        var survivor = CppModel.Survivor.builder()
                .birthDate(survivorBirth)
                .own(own.build())
                .postRetirementDisabilityBenefits(runs)
                .build();
        YearMonth until = death.plusMonths(96);
        var refused = CppModel.survivorRefusals(survivor);
        assertThat(CppEngine.survivorRefusals(c, died, firstPayment, survivor, until))
                .as("refusals: death %s, %s", died, survivor)
                .isEqualTo(refused);
        if (!refused.isEmpty()) {
            return;
        }
        assertThat(CppEngine.survivorPension(c, died, firstPayment, survivor, until))
                .as("death %s, first payment %s, %s", died, firstPayment, survivor)
                .isEqualTo(CppModel.survivorPension(c, CppModel.Wages.of(c), died, firstPayment, survivor, until));
    }

    /**
     * The survivor's pension before 2019 (s. 44(1)(d)(i), 58(1)(a)) for a death in any month from 2001 to 2018, the
     * pension at any start from 60 to 75, each month to five years after: the survivor born up to 30 years after the
     * contributor (so from under 35 to over 45 at the death), with dependent children at the death to any of the 120
     * months after it in half the cases, disabled for a run of months in a third, their own pension from 60 to 75 in a
     * fifth (before 1998 for those born early enough: s. 58(2)(b), (d)); the death in December in a quarter more (s.
     * 58(9): qualified the next January).
     */
    void survivorPensionBefore2019AgreesWithTheModel(
            CppModel.Case c,
            int deathMonth,
            int startAge,
            int survivorOffset,
            CppDraws.Before2019Draw drawn,
            boolean december) {
        YearMonth drawnDeath = YearMonth.parse("2001-01").plusMonths(deathMonth);
        YearMonth death = december ? YearMonth.of(drawnDeath.getYear(), 12) : drawnDeath;
        YearMonth birth = YearMonth.from(c.birthDate());
        Assume.that(!death.isBefore(CppModel.reaches(birth, CppLaw.CONTRIBUTORY_AGE)));
        REGIONS.hit("survivor-before-2019");
        hitCaseRegions(c);
        YearMonth firstPayment = CppModel.reaches(birth, startAge);
        LocalDate survivorBirth = c.birthDate().plusMonths(survivorOffset);
        var survivor = CppModel.Survivor.builder().birthDate(survivorBirth);
        if (drawn.childrenMonths() != null) {
            survivor.dependentChildrenUntil(death.plusMonths(drawn.childrenMonths()));
        }
        if (drawn.disabled() != null) {
            // A second spell after a recovery: s. 58(1)(a)(ii)'s reduction for each cessation.
            YearMonth from = death.plusMonths(drawn.disabled().fromOffset());
            var spells = new ArrayList<CppModel.Months>();
            for (int spell = 0; spell < drawn.disabled().count(); spell++) {
                var run = drawn.disabled().spells().get(spell);
                YearMonth to = run.open() ? null : from.plusMonths(run.length());
                spells.add(new CppModel.Months(from, to));
                if (to == null) {
                    break;
                }
                from = to.plusMonths(run.gap());
            }
            survivor.disabled(spells);
        }
        YearMonth started = CppModel.reaches(YearMonth.from(survivorBirth), drawn.startAge());
        if (drawn.ownBase() != null) {
            survivor.own(CppModel.OwnPension.builder()
                    .firstPayment(started)
                    .indexedFrom(Year.of(started.getYear()))
                    .base(BigDecimal.valueOf(drawn.ownBase(), 2))
                    .first(BigDecimal.ZERO)
                    .second(BigDecimal.ZERO)
                    .build());
        }
        YearMonth until = death.plusMonths(60);
        var s = survivor.build();
        assertThat(CppEngine.survivorPension(c, death.atDay(1), firstPayment, s, until))
                .as("death %s, first payment %s, %s", death, firstPayment, s)
                .isEqualTo(CppModel.survivorPension(c, CppModel.Wages.of(c), death.atDay(1), firstPayment, s, until));
    }

    /**
     * The survivor's pension beside the survivor's own retirement pension begun before 1998 (s. 58(2)(b) under 65, (d)
     * from 65): a survivor born in 1936 or 1937 whose own pension began at 60 or 61 (1996 to 1998), a death in any
     * month of 2001 to 2003, each month to six years after, through their 65th birthday.
     */
    void survivorPensionBesideOwnPensionBefore1998AgreesWithTheModel(
            CppModel.Case c, int deathMonth, int startAge, int survivorMonth, int ownStartAge, int ownBase) {
        YearMonth death = YearMonth.parse("2001-01").plusMonths(deathMonth);
        YearMonth birth = YearMonth.from(c.birthDate());
        Assume.that(!death.isBefore(CppModel.reaches(birth, CppLaw.CONTRIBUTORY_AGE)));
        REGIONS.hit("survivor-before-1998");
        hitCaseRegions(c);
        YearMonth firstPayment = CppModel.reaches(birth, startAge);
        LocalDate survivorBirth = LocalDate.parse("1936-01-15").plusMonths(survivorMonth);
        YearMonth started = CppModel.reaches(YearMonth.from(survivorBirth), ownStartAge);
        var survivor = CppModel.Survivor.builder()
                .birthDate(survivorBirth)
                .own(CppModel.OwnPension.builder()
                        .firstPayment(started)
                        .indexedFrom(Year.of(started.getYear()))
                        .base(BigDecimal.valueOf(ownBase, 2))
                        .first(BigDecimal.ZERO)
                        .second(BigDecimal.ZERO)
                        .build())
                .build();
        YearMonth until = death.plusMonths(72);
        assertThat(CppEngine.survivorPension(c, death.atDay(1), firstPayment, survivor, until))
                .as("death %s, first payment %s, %s", death, firstPayment, survivor)
                .isEqualTo(CppModel.survivorPension(
                        c, CppModel.Wages.of(c), death.atDay(1), firstPayment, survivor, until));
    }

    /**
     * The survivor's pension beside the survivor's own disability pension (s. 58(6), (6.1), (7)), each month for five
     * years from the death, for a death in any month from the as-of year to 80: the disability deemed from five years
     * before the death to five after (or four months before the contributor's 80th birthday), the survivor born up to
     * 15 years either side and under 65 at its fourth month, so every case has a pension; see
     * {@link #withDisabilityPensions}.
     */
    void survivorPensionBesideDisabilityPensionAgreesWithTheModel(
            CppModel.Case c, int draw, int startAge, int survivorDraw, CppDraws.PensionsDraw pensions) {
        YearMonth death = death(c, draw);
        YearMonth latest = YearMonth.from(c.birthDate()).plusYears(80).minusMonths(4);
        YearMonth deemed = death.plusMonths(pensions.deemedOffset());
        deemed = deemed.isAfter(latest) ? latest : deemed;
        int earliestOffset = (int) Math.max(
                -180,
                YearMonth.from(c.birthDate())
                        .until(deemed.plusMonths(4).minusYears(CppLaw.STANDARD_AGE), ChronoUnit.MONTHS));
        int survivorOffset = earliestOffset + survivorDraw % (180 - earliestOffset + 1);
        survivorBesideDisabilityPension(
                c, death, deemed, startAge, c.birthDate().plusMonths(survivorOffset), pensions);
    }

    /**
     * As {@link #survivorPensionBesideDisabilityPensionAgreesWithTheModel} for a death in any month from 1990 to 2018:
     * before 2019's conditions and reductions (s. 44(1)(d)(i), 58(1)(a)), and (6.2) for a death and a disability deemed
     * before 1998.
     */
    void survivorPensionBesideDisabilityPensionBefore2019AgreesWithTheModel(
            CppModel.Case c, int deathMonth, int startAge, int survivorOffset, CppDraws.PensionsDraw pensions) {
        YearMonth death = YearMonth.parse("1990-01").plusMonths(deathMonth);
        Assume.that(!death.isBefore(CppModel.reaches(YearMonth.from(c.birthDate()), CppLaw.CONTRIBUTORY_AGE)));
        YearMonth deemed = death.plusMonths(pensions.deemedOffset());
        survivorBesideDisabilityPension(
                c, death, deemed, startAge, c.birthDate().plusMonths(survivorOffset), pensions);
    }

    private void survivorBesideDisabilityPension(
            CppModel.Case c,
            YearMonth death,
            YearMonth deemed,
            int startAge,
            LocalDate survivorBirth,
            CppDraws.PensionsDraw drawn) {
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), startAge);
        var survivor = withDisabilityPensions(c, CppModel.Survivor.builder().birthDate(survivorBirth), deemed, drawn);
        // Only the pre-2019 property draws a survivor already 65 at the first payment, or one paid before 1974.
        Assume.that(!survivor.disabilityPensions().isEmpty());
        REGIONS.hit("survivor-beside-disability");
        REGIONS.hitIf(death.isBefore(CppLaw.SURVIVOR_PENSION_FOR_ALL), "survivor-before-2019");
        hitCaseRegions(c);
        YearMonth until = death.plusMonths(60);
        assertThat(CppEngine.survivorPension(c, death.atDay(1), firstPayment, survivor, until))
                .as("death %s, first payment %s, %s", death, firstPayment, survivor)
                .isEqualTo(CppModel.survivorPension(
                        c, CppModel.Wages.of(c), death.atDay(1), firstPayment, survivor, until));
    }

    /**
     * One or two disability pensions of the survivor's own: the first deemed in the month given, paid from the fourth
     * month after (the next in a fifth) to any of the 20 years after or the 65th birthday's month; a second in a third,
     * deemed two to 36 months after the first's last; the flat rate the year's (s. 56(2)), the base drawn to $1,200 and
     * each additional to $300 from its year (2019, 2024); disabled for their months (s. 42(2)(a)) in half, their own
     * retirement pension from 65 in a third, s. 58(7)'s request granted in half.
     */
    private static CppModel.Survivor withDisabilityPensions(
            CppModel.Case c,
            CppModel.Survivor.SurvivorBuilder survivor,
            YearMonth deemed,
            CppDraws.PensionsDraw drawn) {
        var built = survivor.build();
        YearMonth birthday65 = YearMonth.from(built.birthDate()).plusYears(CppLaw.STANDARD_AGE);
        var pensions = new ArrayList<CppModel.OwnDisability>();
        var disabled = new ArrayList<CppModel.Months>();
        for (int index = 0; index < (drawn.two() ? 2 : 1); index++) {
            var p = drawn.pensions().get(index);
            YearMonth first = deemed.plusMonths(p.quick() ? 1 : 4);
            YearMonth last = first.plusMonths(p.length());
            last = last.isAfter(birthday65) ? birthday65 : last;
            if (last.isBefore(first) || first.getYear() < 1974) {
                break;
            }
            Year year = Year.of(first.getYear());
            pensions.add(CppModel.OwnDisability.builder()
                    .deemed(deemed)
                    .first(first)
                    .last(last)
                    .flatRate(CppModel.Planner.disabilityFlatRate(c, year))
                    .base(BigDecimal.valueOf(p.base(), 2))
                    .firstAdditional(
                            year.getValue() < 2019 ? BigDecimal.ZERO : BigDecimal.valueOf(p.firstAdditional(), 2))
                    .secondAdditional(
                            year.getValue() < 2024 ? BigDecimal.ZERO : BigDecimal.valueOf(p.secondAdditional(), 2))
                    .build());
            disabled.add(new CppModel.Months(deemed, last));
            deemed = last.plusMonths(p.gap());
        }
        if (drawn.disabled()) {
            survivor.disabled(disabled);
        }
        if (drawn.ownBase() != null) {
            YearMonth started = birthday65.plusMonths(1);
            survivor.own(CppModel.OwnPension.builder()
                    .firstPayment(started)
                    .indexedFrom(Year.of(started.getYear()))
                    .base(BigDecimal.valueOf(drawn.ownBase(), 2))
                    .first(BigDecimal.ZERO)
                    .second(BigDecimal.ZERO)
                    .build());
        }
        return survivor.disabilityPensions(pensions)
                .fullDisabilityRequest(drawn.fullRequest())
                .build();
    }

    /**
     * Pension sharing (s. 65.1) each month for four years from its commencement: the contributor and a spouse born up
     * to 25 years apart, the spouse a contributor with their own case (the contributor's growth) in three quarters,
     * else one who never contributed; each pension first paid from 60 to 75; approved in any of the 36 months from the
     * first month both pensions are payable (or the contributor's and the non-contributor has reached 60), and the
     * as-of year; the cohabitation from any month from the elder's 16th birthday to the approval (or throughout, in a
     * quarter); living apart in a fifth, divorced in a tenth, either dead in a third, the non-contributor becoming one
     * in a fifth, each in the ten years after the approval.
     */
    void assignmentAgreesWithTheModel(
            CppModel.Case c,
            CppModel.Case record,
            int months,
            int spouseMonths,
            CppDraws.SharingDraw drawn,
            CppDraws.SpouseDraw spouseDrawn) {
        Assume.that(Math.abs(c.birthDate().getYear() - record.birthDate().getYear()) <= 25);
        REGIONS.hit("assignment");
        hitCaseRegions(c);
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), CppLaw.EARLIEST_AGE)
                .plusMonths(months);
        LocalDate spouseBirth = record.birthDate();
        boolean contributor = spouseDrawn.contributor();
        YearMonth spouseFirst = CppModel.reaches(YearMonth.from(spouseBirth), CppLaw.EARLIEST_AGE)
                .plusMonths(spouseMonths);
        YearMonth circumstances = later(
                firstPayment,
                contributor ? spouseFirst : CppModel.reaches(YearMonth.from(spouseBirth), CppLaw.NON_CONTRIBUTOR_AGE));
        YearMonth approved = later(circumstances, c.asOfYear().atMonth(1)).plusMonths(drawn.approvedAfter());
        YearMonth elder16 = YearMonth.from(c.birthDate().isBefore(spouseBirth) ? c.birthDate() : spouseBirth)
                .plusYears(16);
        var sharing = CppModel.Sharing.builder().approved(approved);
        if (drawn.cohabits() && elder16.isBefore(approved)) {
            sharing.cohabitedFrom(
                    elder16.plusMonths(drawn.cohabitedDraw() % (elder16.until(approved, ChronoUnit.MONTHS) + 1)));
        }
        YearMonth apart = drawn.apart() == null ? null : approved.plusMonths(drawn.apart());
        sharing.livingApartFrom(apart);
        if (drawn.divorcedAfter() != null) {
            sharing.divorced((apart == null ? approved : apart).plusMonths(drawn.divorcedAfter()));
        }
        YearMonth death = drawn.death() == null ? null : approved.plusMonths(drawn.death());
        var spouse = CppModel.Spouse.builder()
                .birthDate(spouseBirth)
                .death(spouseDrawn.death() == null ? null : approved.plusMonths(spouseDrawn.death()));
        if (contributor) {
            // In half, their years from two before the first payment's given by month (the record), with an election
            // to stop drawn in its year or the next (s. 12(1)(c)): what their income received leaves out.
            if (spouseDrawn.byMonth()) {
                spouse.election(election(
                        record,
                        spouseFirst,
                        Year.of(spouseFirst.getYear() + spouseDrawn.electionYear()),
                        spouseDrawn.electionMonth()));
            }
            spouse.record(record).firstPayment(spouseFirst);
        } else if (spouseDrawn.contributorAfter() != null) {
            spouse.contributorFrom(approved.plusMonths(spouseDrawn.contributorAfter()));
        }
        YearMonth until = approved.plusMonths(48);
        var s = spouse.build();
        var asked = sharing.build();
        assertThat(CppEngine.assignment(c, firstPayment, death, s, asked, until))
                .as("first payment %s, death %s, %s, %s", firstPayment, death, s, asked)
                .isEqualTo(cents(CppModel.assignment(c, firstPayment, death, s, asked, until)));
    }

    /**
     * The spouse's record for a sharing: their own case on the contributor's growth, in half with their years from two
     * before their first payment's given by month; a spouse who never contributed is as drawn.
     */
    private static Arbitrary<CppModel.Case> spouseRecord(
            CppModel.Case c, CppModel.Case other, int spouseMonths, CppDraws.SpouseDraw spouse) {
        if (!spouse.contributor()) {
            return Arbitraries.just(other);
        }
        var record = other.toBuilder()
                .inflationRate(c.inflationRate())
                .asOfYear(c.asOfYear())
                .pricePath(c.pricePath())
                .wagePath(c.wagePath())
                .build();
        if (!spouse.byMonth()) {
            return Arbitraries.just(record);
        }
        YearMonth spouseFirst = CppModel.reaches(YearMonth.from(other.birthDate()), CppLaw.EARLIEST_AGE)
                .plusMonths(spouseMonths);
        return CppDraws.byMonth(record, spouseFirst.getYear() - 2);
    }

    /**
     * Worked by hand from s. 65.1: Service Canada's estimates at 65, no inflation, as of 2026. The contributor, born
     * May 1961, $12,000 a year from June 2026 ($1,000.00 a month, all base); the spouse, born January 1962, $6,000 from
     * February 2027 ($500.00); living together from July 1990, approved February 2027. The joint contributory period
     * runs from the elder reaching 18, June 1979, to the later contributory period's end, January 2027 (the month
     * before the spouse's pension): 572 months, 439 of them cohabited. From March 2027 each assigns 50% × 439/572 of
     * their base: $383.74 to the spouse, $191.87 back, so $808.13 and $691.87 a month. With a spouse who never
     * contributed, born August 1963 (60 in September 2023) and living together from January 2000, approved June 2026:
     * the period ends with the approval, the later of the contributor's end (May 2026) and the earlier of the approval
     * and the spouse reaching 70: 565 months, 318 cohabited, $281.42 assigned from July 2026, the contributor keeping
     * $718.58.
     */
    @Test
    void assignmentWorkedByHand() {
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1961-05-10"))
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .serviceCanada(BigDecimal.valueOf(12_000))
                .build();
        var spouseCase = c.toBuilder()
                .birthDate(LocalDate.parse("1962-01-20"))
                .serviceCanada(BigDecimal.valueOf(6_000))
                .build();
        var both = CppModel.Spouse.builder()
                .birthDate(spouseCase.birthDate())
                .record(spouseCase)
                .firstPayment(YearMonth.parse("2027-02"))
                .build();
        var sharing = CppModel.Sharing.builder()
                .approved(YearMonth.parse("2027-02"))
                .cohabitedFrom(YearMonth.parse("1990-07"))
                .build();
        YearMonth until = YearMonth.parse("2027-12");
        var expected = new CppModel.AssignedMonth(
                YearMonth.parse("2027-03"),
                new CppModel.Portions(new BigDecimal("394.10"), new BigDecimal("0.00"), new BigDecimal("0.00")),
                new CppModel.Portions(new BigDecimal("191.87"), new BigDecimal("0.00"), new BigDecimal("0.00")),
                new BigDecimal("824.77"),
                new BigDecimal("702.23"));
        for (var a : List.of(
                cents(CppModel.assignment(c, YearMonth.parse("2026-06"), null, both, sharing, until)),
                CppEngine.assignment(c, YearMonth.parse("2026-06"), null, both, sharing, until))) {
            assertThat(List.of(a.joint(), a.cohabitation())).isEqualTo(List.of(572, 439));
            assertThat(a.months().getFirst()).isEqualTo(expected);
            assertThat(a.months()).hasSize(10);
        }
        var nonContributor = CppModel.Spouse.builder()
                .birthDate(LocalDate.parse("1963-08-02"))
                .build();
        var single = CppModel.Sharing.builder()
                .approved(YearMonth.parse("2026-06"))
                .cohabitedFrom(YearMonth.parse("2000-01"))
                .build();
        var alone = new CppModel.AssignedMonth(
                YearMonth.parse("2026-07"),
                new CppModel.Portions(new BigDecimal("281.42"), new BigDecimal("0.00"), new BigDecimal("0.00")),
                new CppModel.Portions(new BigDecimal("0.00"), new BigDecimal("0.00"), new BigDecimal("0.00")),
                new BigDecimal("718.58"),
                new BigDecimal("281.42"));
        for (var a : List.of(
                cents(CppModel.assignment(c, YearMonth.parse("2026-06"), null, nonContributor, single, until)),
                CppEngine.assignment(c, YearMonth.parse("2026-06"), null, nonContributor, single, until))) {
            assertThat(List.of(a.joint(), a.cohabitation())).isEqualTo(List.of(565, 318));
            assertThat(a.months().getFirst()).isEqualTo(alone);
        }
    }

    /**
     * A sharing spouse's election to stop (s. 12(1)(c)(ii)) leaves out their income received after it, as for their
     * own pension: the spouse born January 1962, earning $50,000 a year from 1980 to 2026 and $500 a month in 2027,
     * their pension from February 2027, electing in February (in effect from March, s. 12(1.1)(b)). The pension's year
     * reads the year's contributory salary and wages whole, under the YMPE prorated to its one month (s. 53(1)(a)),
     * so the months after count; the assignment is the one for a spouse who received nothing after February, and not
     * the one for all twelve months.
     */
    @Test
    void assignmentWithTheSpousesElection() {
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1961-05-10"))
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .serviceCanada(BigDecimal.valueOf(12_000))
                .build();
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 1980; y <= 2026; y++) {
            earnings.put(Year.of(y), BigDecimal.valueOf(50_000));
        }
        var received = new TreeMap<YearMonth, BigDecimal>();
        for (int m = 1; m <= 12; m++) {
            received.put(YearMonth.of(2027, m), BigDecimal.valueOf(500));
        }
        var spouseCase = c.toBuilder()
                .birthDate(LocalDate.parse("1962-01-20"))
                .serviceCanada(null)
                .earnings(earnings)
                .received(received)
                .build();
        var toFebruary = spouseCase.toBuilder()
                .received(received.headMap(YearMonth.parse("2027-03")))
                .build();
        var spouse =
                CppModel.Spouse.builder().birthDate(spouseCase.birthDate()).firstPayment(YearMonth.parse("2027-02"));
        var sharing = CppModel.Sharing.builder()
                .approved(YearMonth.parse("2027-02"))
                .cohabitedFrom(YearMonth.parse("1990-07"))
                .build();
        YearMonth first = YearMonth.parse("2026-06");
        YearMonth until = YearMonth.parse("2027-12");
        var elected =
                spouse.record(spouseCase).election(YearMonth.parse("2027-02")).build();
        var cut = spouse.record(toFebruary).election(null).build();
        var whole = spouse.record(spouseCase).election(null).build();
        var engine = CppEngine.assignment(c, first, null, elected, sharing, until);
        assertThat(engine).isEqualTo(CppEngine.assignment(c, first, null, cut, sharing, until));
        assertThat(engine).isNotEqualTo(CppEngine.assignment(c, first, null, whole, sharing, until));
        assertThat(engine).isEqualTo(cents(CppModel.assignment(c, first, null, elected, sharing, until)));
    }

    /** The model's assignment to the cent, as the API writes it. */
    private static CppModel.Assignment cents(CppModel.Assignment a) {
        var sp = a.spousePension();
        CppModel.Pension spousePension = sp == null
                ? null
                : new CppModel.Pension(
                        sp.firstPayment(),
                        CppModel.cents(sp.mpea()),
                        CppModel.cents(sp.base()),
                        CppModel.cents(sp.firstAdditional()),
                        CppModel.cents(sp.secondAdditional()),
                        asGiven(sp.factor()).stripTrailingZeros(),
                        BigDecimal.ZERO,
                        CppModel.cents(sp.nominal()));
        return new CppModel.Assignment(
                a.joint(),
                a.firstJoint(),
                a.secondJoint(),
                a.cohabitation(),
                a.commences(),
                a.ceases(),
                spousePension,
                a.months().stream()
                        .map(m -> new CppModel.AssignedMonth(
                                m.month(),
                                cents(m.toSpouse()),
                                cents(m.toContributor()),
                                CppModel.cents(m.contributorPaid()),
                                CppModel.cents(m.spousePaid())))
                        .toList());
    }

    private static CppModel.Portions cents(CppModel.Portions p) {
        return new CppModel.Portions(CppModel.cents(p.base()), CppModel.cents(p.first()), CppModel.cents(p.second()));
    }

    /**
     * The pension in pay to three years after its first payment, for a death in any month from 2026 or 18 to 80 and a
     * start from 60 to 75: paid to the year of the death, nothing for a death before it starts (s. 68).
     */
    void pensionCeasesWithTheDeath(CppModel.Case c, int draw, int startAge) {
        YearMonth death = death(c, draw);
        REGIONS.hit("death-cessation");
        hitCaseRegions(c);
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), startAge);
        YearMonth until = firstPayment.plusMonths(36);
        assertThat(CppEngine.yearsInPay(c, death, firstPayment, until))
                .as("death %s, first payment %s", death, firstPayment)
                .isEqualTo(CppModel.yearsInPay(c, firstPayment, death, until));
    }

    /**
     * The death benefit (s. 57) for a death in any month from 2015 or 18 to 80 (before 2019's fixed sum and 2025's
     * $5,000), the pension at any start from 60 to 75, with a survivor (whose pension is then payable, unless s. 63(7)
     * bars it: a marriage within the year before the death, in a third of the cases) or none.
     */
    void deathBenefitAgreesWithTheModel(
            CppModel.Case c,
            int draw,
            int startAge,
            boolean survived,
            CppDraws.@Nullable MarriageDraw drawn,
            boolean dividedWhileSeparated,
            @Nullable Integer dividedInMonths) {
        YearMonth death = death(c, draw, DEATH_BENEFIT_FROM);
        REGIONS.hit("death-benefit");
        hitCaseRegions(c);
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), startAge);
        LocalDate died = dayOf(death, draw);
        var marriage = drawn == null ? null : drawn.at(died);
        YearMonth dividedIn = dividedInMonths == null ? null : death.plusMonths(dividedInMonths);
        var survivor = survived
                ? CppModel.Survivor.builder()
                        .birthDate(c.birthDate())
                        .marriage(marriage)
                        .dividedWhileSeparated(dividedWhileSeparated)
                        .dividedWhileSeparatedIn(dividedIn)
                        .build()
                : null;
        var wages = CppModel.Wages.of(c);
        YearMonth effectiveDividedIn = survivor == null ? null : survivor.effectiveDividedWhileSeparatedIn();
        boolean payable = survived
                && CppModel.survivorQualification(c, wages, death, firstPayment).qualifies()
                && (marriage == null || !marriage.barsSurvivorPension(died))
                && !dividedWhileSeparated
                && (effectiveDividedIn == null || effectiveDividedIn.isAfter(death));
        assertThat(CppEngine.deathBenefit(c, died, firstPayment, survivor))
                .as("death %s, first payment %s, survivor %s %s", died, firstPayment, survived, survivor)
                .isEqualByComparingTo(CppModel.cents(CppModel.deathBenefit(c, wages, death, firstPayment, payable)));
    }

    /**
     * The death benefit with no survivor, a case with a disability and one division, the division taking place before
     * the death: in half after the first disability's months (from the month after it ceases, or after the 65th
     * birthday's), so one only the division qualifies is never paid (s. 55.2(9)) and isn't received (s. 57(1.2)(c)); in
     * half from the month it's deemed.
     */
    void deathBenefitAfterADivisionAgreesWithTheModel(
            CppModel.Case given, int draw, int startAge, int took, boolean afterItsMonths) {
        Assume.that(given.divisions().size() == 1);
        YearMonth death = death(given, draw, DEATH_BENEFIT_FROM);
        var disabled = given.disabilities().getFirst();
        YearMonth birthday65 = YearMonth.from(given.birthDate()).plusYears(CppLaw.STANDARD_AGE);
        YearMonth lastMonth =
                disabled.ceases() == null || disabled.ceases().isAfter(birthday65) ? birthday65 : disabled.ceases();
        var division = given.divisions().getFirst();
        YearMonth earliest = later(
                afterItsMonths ? lastMonth.plusMonths(1) : disabled.deemed(),
                YearMonth.of(division.to().getValue(), 1));
        Assume.that(!earliest.isAfter(death));
        REGIONS.hit("death-benefit");
        hitCaseRegions(given);
        YearMonth tookPlace = earliest.plusMonths(took % (earliest.until(death, ChronoUnit.MONTHS) + 1));
        var c = given.toBuilder()
                .divisions(List.of(new CppModel.Division(
                        division.from(),
                        division.to(),
                        division.spouseBirthDate(),
                        division.spouseEarnings(),
                        division.spousePensionFrom(),
                        division.spouseDisabilities(),
                        tookPlace)))
                .build();
        YearMonth firstPayment = CppModel.reaches(YearMonth.from(c.birthDate()), startAge);
        assertThat(CppEngine.deathBenefit(c, dayOf(death, draw), firstPayment, null))
                .as("death %s, first payment %s, division %s", death, firstPayment, tookPlace)
                .isEqualByComparingTo(
                        CppModel.cents(CppModel.deathBenefit(c, CppModel.Wages.of(c), death, firstPayment, false)));
    }

    /**
     * The months a disability excludes (s. 49(c), 44(2)(b)(iii), 51(1)'s B, 55.2(9)): a case with disabilities given one
     * division, of the YMPE's earnings in the years from five before the first is deemed to two before, its own
     * earnings in the six years to it gone in half, so the first often qualifies only on the division; the division
     * taking place before the pension's start, in half after the first's months (from the month after it ceases, or
     * after the 65th birthday's: never paid, nothing excluded), in half from the month it's deemed (paid from the month
     * after). Compared: the pension at a start from 60 to 75, each disability's benefits (a second's period with or
     * without the first's months), and the survivor's basis at a death after the division before the pension.
     */
    void exclusionsAfterADivisionAgreeWithTheModel(
            CppModel.Case given, int draw, int startAge, int took, boolean afterItsMonths) {
        var disabled = given.disabilities().getFirst();
        YearMonth birth = YearMonth.from(given.birthDate());
        int deemedYear = disabled.deemed().getYear();
        int from = Math.max(Math.max(1966, birth.getYear() + 18), deemedYear - 5);
        int to = deemedYear - 2;
        Assume.that(from <= to);
        var wages = CppModel.Wages.of(given);
        var earnings = new TreeMap<>(given.earnings());
        if (draw % 2 == 0) {
            earnings.keySet().removeIf(y -> y.getValue() >= deemedYear - 5 && y.getValue() <= deemedYear);
        }
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = from; y <= to; y++) {
            spouse.put(Year.of(y), wages.ympe(Year.of(y)));
        }
        YearMonth birthday65 = birth.plusYears(CppLaw.STANDARD_AGE);
        YearMonth lastMonth =
                disabled.ceases() == null || disabled.ceases().isAfter(birthday65) ? birthday65 : disabled.ceases();
        YearMonth firstPayment = CppModel.reaches(birth, startAge);
        YearMonth earliest = later(afterItsMonths ? lastMonth.plusMonths(1) : disabled.deemed(), YearMonth.of(to, 1));
        Assume.that(earliest.isBefore(firstPayment));
        YearMonth tookPlace = earliest.plusMonths(took % earliest.until(firstPayment, ChronoUnit.MONTHS));
        var c = given.toBuilder()
                .earnings(earnings)
                .divisions(List.of(new CppModel.Division(
                        Year.of(from), Year.of(to), given.birthDate(), spouse, null, List.of(), tookPlace)))
                .build();
        int months = 12 * (startAge - CppLaw.EARLIEST_AGE);
        oneStartAgreesWithTheModel(c, months);
        disabilityBenefitsAgreeWithTheModel(c, months, draw);
        REGIONS.hit("divisions");
        REGIONS.hit("disability");
        hitCaseRegions(given);

        YearMonth latest = CppModel.reaches(birth, CppLaw.LATEST_AGE);
        YearMonth until = CppModel.retirementStart(c, wages, latest, null).minusMonths(1);
        if (until.isBefore(latest)) {
            YearMonth afterDivision = tookPlace.plusMonths(1);
            if (!afterDivision.isAfter(until)) {
                YearMonth death = afterDivision.plusMonths(draw % (afterDivision.until(until, ChronoUnit.MONTHS) + 1));
                var model = CppModel.survivorBasis(c, wages, death, latest);
                assertThat(CppEngine.survivorBasis(c, death))
                        .as("death %s, division %s", death, tookPlace)
                        .isEqualTo(new CppModel.Parts(
                                CppModel.cents(model.mpea()), model.base(), model.first(), model.second()));
            }
        }
    }

    /**
     * A survivor's pension s. 58 works out to nothing is still one "payable under paragraph 44(1)(d)" (s. 57(1.2)(d)):
     * s. 44(1)(d)(ii) pays it to any survivor of a contributor who met the minimum qualifying period. Born 1962,
     * earning the YMPE 1980 to 2017 (no additional parts), dead in June 2026 before the pension; the survivor 68 then,
     * their own base $2,000 a month (past the ceiling, so the base part is nil, s. 58(2)(c)(i)(B)): nothing each month,
     * and the death benefit is $2,500, not $5,000.
     */
    @Test
    void survivorPensionOfNothingIsPayable() {
        var wages = new CppModel.Wages(BigDecimal.ZERO);
        LocalDate birth = LocalDate.parse("1962-03-10");
        var c = base(birth, "0")
                .earnings(record(
                        birth, y -> y.getValue() >= 1980 && y.getValue() <= 2017 ? wages.ympe(y) : BigDecimal.ZERO))
                .build();
        YearMonth death = YearMonth.parse("2026-06");
        YearMonth firstPayment = YearMonth.parse("2027-04");
        var survivor = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1958-01-05"))
                .own(CppModel.OwnPension.builder()
                        .firstPayment(YearMonth.parse("2023-02"))
                        .indexedFrom(Year.of(2023))
                        .base(new BigDecimal("2000"))
                        .first(BigDecimal.ZERO)
                        .second(BigDecimal.ZERO)
                        .build())
                .build();
        YearMonth until = death.plusMonths(24);
        var model = CppModel.survivorPension(c, wages, death.atDay(1), firstPayment, survivor, until);
        assertThat(model).isNotEmpty().allSatisfy(p -> assertThat(p.monthly()).isZero());
        assertThat(CppEngine.survivorPension(c, death.atDay(1), firstPayment, survivor, until))
                .isEqualTo(model);
        assertThat(CppModel.deathBenefit(c, wages, death, firstPayment, true)).isEqualByComparingTo("2500");
        assertThat(CppEngine.deathBenefit(c, death.atDay(1), firstPayment, survivor))
                .isEqualByComparingTo("2500");
    }

    /**
     * s. 63(7) on the marriage's first anniversary: a year is twelve consecutive months (Interpretation Act s. 37(1)),
     * twelve months after a day ending with the same-numbered day (s. 28), so a death on March 1, 2027 is within one
     * year after a marriage on March 1, 2026. Born 1958, earning the YMPE from 1976, not expected to survive a year
     * at the marriage: living together only from June 1, 2026, a quarter-year short of (7.1)'s year, no survivor's
     * pension; dying March 2, past it, one. (7.1) counts "the period during which" they cohabited, its first day
     * included (not months after a day: s. 28 doesn't apply): from March 1, 2026, March 1 to February 28 is twelve
     * consecutive months, so a death on February 28, 2027 has the year and the pension, one on February 27 neither.
     * From February 29, 2028 before a marriage on March 1, 2028, the twelfth month ends February 28, 2029 (February
     * 2029 has no 29th): a death then has the year, one on February 27 doesn't.
     */
    @Test
    void marriageAnniversary() {
        var wages = new CppModel.Wages(BigDecimal.ZERO);
        LocalDate born = LocalDate.parse("1958-05-10");
        var c = base(born, "0")
                .asOfYear(Year.of(2026))
                .earnings(record(born, y -> y.getValue() <= 2026 ? wages.ympe(y) : BigDecimal.ZERO))
                .build();
        YearMonth firstPayment = YearMonth.parse("2028-06");
        LocalDate married = LocalDate.parse("2026-03-01");
        LocalDate leapMarried = LocalDate.parse("2028-03-01");
        LocalDate leapCohabited = LocalDate.parse("2028-02-29");
        record Asked(LocalDate married, LocalDate died, LocalDate cohabited, boolean paid) {}
        for (var asked : List.of(
                new Asked(married, LocalDate.parse("2027-03-01"), LocalDate.parse("2026-06-01"), false),
                new Asked(married, LocalDate.parse("2027-03-02"), LocalDate.parse("2026-06-01"), true),
                new Asked(married, LocalDate.parse("2027-03-01"), married, true),
                new Asked(married, LocalDate.parse("2027-02-28"), married, true),
                new Asked(married, LocalDate.parse("2027-02-27"), married, false),
                new Asked(leapMarried, LocalDate.parse("2029-02-28"), leapCohabited, true),
                new Asked(leapMarried, LocalDate.parse("2029-02-27"), leapCohabited, false))) {
            var survivor = CppModel.Survivor.builder()
                    .birthDate(born)
                    .marriage(new CppModel.Marriage(asked.married(), asked.cohabited(), false))
                    .build();
            YearMonth until = YearMonth.from(asked.died()).plusMonths(2);
            var model = CppModel.survivorPension(c, wages, asked.died(), firstPayment, survivor, until);
            assertThat(model).as("%s", asked).hasSize(asked.paid() ? 2 : 0);
            assertThat(CppEngine.survivorPension(c, asked.died(), firstPayment, survivor, until))
                    .as("%s", asked)
                    .isEqualTo(model);
        }
    }

    /**
     * s. 57(1)(a): a death before 2019 has the lesser of six times the pension and 10% of the YMPE, at most $2,500.
     * Born 1955, earning the YMPE from 1973, dead in June 2015 before the pension: six times the pension is more than
     * $2,500, so the cap. Earning a tenth of it, six times the pension is less.
     */
    @Test
    void deathBefore2019() {
        for (String share : List.of("1", "0.1")) {
            var wages = new CppModel.Wages(BigDecimal.ZERO);
            var c = base(LocalDate.parse("1955-03-10"), "0")
                    .asOfYear(Year.of(2026))
                    .earnings(record(
                            LocalDate.parse("1955-03-10"),
                            y -> y.getValue() <= 2015
                                    ? wages.ympe(y).multiply(new BigDecimal(share))
                                    : BigDecimal.ZERO))
                    .build();
            YearMonth death = YearMonth.parse("2015-06");
            YearMonth firstPayment = YearMonth.parse("2020-04");
            assertThat(CppEngine.deathBenefit(c, death.atDay(1), firstPayment, null))
                    .as("share %s", share)
                    .isEqualByComparingTo(CppModel.cents(CppModel.deathBenefit(c, wages, death, firstPayment, false)));
            YearMonth started = YearMonth.parse("2015-04");
            assertThat(CppEngine.deathBenefit(c, death.atDay(1), started, null))
                    .as("share %s, in pay", share)
                    .isEqualByComparingTo(CppModel.cents(CppModel.deathBenefit(c, wages, death, started, false)));
        }
    }

    /** A day of the month, by the draw. */
    private static LocalDate dayOf(YearMonth month, int draw) {
        return month.atDay(1 + (draw / 13) % month.lengthOfMonth());
    }

    /** The December of {@code death}'s year, unless that's past the month of reaching 80. */
    private static YearMonth inDecember(CppModel.Case c, YearMonth death) {
        YearMonth december = YearMonth.of(death.getYear(), 12);
        return december.isAfter(CppModel.reaches(YearMonth.from(c.birthDate()), 80)) ? death : december;
    }

    /** A death in any month from the as-of year (or 18) to 80, by the draw. */
    private static YearMonth death(CppModel.Case c, int draw) {
        return death(c, draw, c.asOfYear().atMonth(1));
    }

    /** A death in any month from {@code earliest} (or 18) to 80, by the draw. */
    private static YearMonth death(CppModel.Case c, int draw, YearMonth earliest) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth from = later(earliest, CppModel.reaches(birth, CppLaw.CONTRIBUTORY_AGE));
        YearMonth until = CppModel.reaches(birth, 80);
        Assume.that(!from.isAfter(until));
        return from.plusMonths(draw % (from.until(until, ChronoUnit.MONTHS) + 1));
    }

    /**
     * s. 44(3)(a)'s "year in which the contributor reaches 65" is the birthday's (s. 2(2) excepts it): born December 1,
     * 1957, earning 1976 to 1990, the pension from January 2024, dead in January 2025, 2023 is after it and without
     * contributions, so 47 years count, 15 with contributions.
     */
    @Test
    void yearOf65IsTheBirthdays() {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int year = 1976; year <= 1990; year++) {
            earnings.put(Year.of(year), BigDecimal.valueOf(100_000));
        }
        var c = base(LocalDate.parse("1957-12-01"), "0")
                .earnings(earnings)
                .asOfYear(Year.of(2025))
                .build();
        var death = YearMonth.parse("2025-01");
        var firstPayment = YearMonth.parse("2024-01");
        var expected = new CppModel.Qualification(15, 47, true);
        assertThat(CppModel.survivorQualification(c, new CppModel.Wages(BigDecimal.ZERO), death, firstPayment))
                .isEqualTo(expected);
        assertThat(CppEngine.survivorQualification(c, death, firstPayment)).isEqualTo(expected);
    }

    private static YearMonth later(YearMonth a, YearMonth b) {
        return a.isAfter(b) ? a : b;
    }

    /**
     * ESDC's published maximums by month (published/cpp-estimate/esdc-cpp-maximums-2026.json): the model gives each to
     * the cent, as CppPublishedExamplesTest has the engine do, on the same requests: the retirement pension at 65 (over
     * the YMPE from 17), and the survivor's pension of that contributor dying in the month their pension starts.
     */
    @Test
    void publishedMaximums() {
        var failures = new ArrayList<String>();
        JsonMapper.builder()
                .build()
                .readTree(new File("src/test/resources/published/cpp-estimate/esdc-cpp-maximums-2026.json"))
                .get("cases")
                .valueStream()
                .forEach(m -> {
                    var request = m.get("request");
                    var birthday = LocalDate.parse(request.get("birthDate").asString());
                    var earnings = new TreeMap<Year, BigDecimal>();
                    request.get("source")
                            .get("earnings")
                            .properties()
                            .forEach(e -> earnings.put(
                                    Year.parse(e.getKey()),
                                    new BigDecimal(e.getValue().asString())));
                    var c = CppModel.Case.builder()
                            .birthDate(birthday)
                            .earnings(earnings)
                            .inflationRate(new BigDecimal("0.025"))
                            .asOfYear(AS_OF)
                            .build();
                    var wages = CppModel.Wages.of(c);
                    var expected = m.get("expected");
                    BigDecimal published =
                            new BigDecimal(expected.get(1).get("value").asString());
                    var starts = request.get("starts");
                    BigDecimal model;
                    String label;
                    if (starts.has("death")) {
                        var firstPayment =
                                YearMonth.parse(starts.get("firstPayment").asString());
                        var survivor = CppModel.Survivor.builder()
                                .birthDate(LocalDate.parse(starts.get("death")
                                        .get("survivor")
                                        .get("birthDate")
                                        .asString()))
                                .build();
                        var paid = CppModel.survivorPension(
                                c, wages, firstPayment.atDay(1), firstPayment, survivor, firstPayment.plusMonths(1));
                        model = paid.getFirst().monthly();
                        label = firstPayment + ", the survivor born " + survivor.birthDate();
                    } else {
                        var firstPayment =
                                YearMonth.parse(expected.get(0).get("value").asString());
                        model = CppModel.pension(c, wages, firstPayment).nominal();
                        label = firstPayment.toString();
                    }
                    if (model.compareTo(published) != 0) {
                        failures.add(label + ": model " + model + ", published " + published);
                    }
                });
        assertThat(failures).isEmpty();
    }

    /**
     * Canada.ca's maximum new post-retirement benefit for 2026 at 65, $54.69 a month ("CPP post-retirement benefit:
     * benefit amount", canada.ca/en/services/benefits/publicpensions/cpp/cpp-post-retirement/benefit-amount.html: the
     * base $36.03, the first additional $11.99, the second $6.67, on 2025's maximum earnings): born in December 1960
     * (65 on January 1, 2026), the pension paid from 2021, earning past the YAMPE in 2025. The model and the engine
     * alike.
     */
    @Test
    void publishedPostRetirementMaximum() {
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1960-12-15"))
                .earnings(Map.of())
                .inflationRate(new BigDecimal("0.025"))
                .asOfYear(AS_OF)
                .build();
        YearMonth firstPayment = YearMonth.parse("2021-01");
        BigDecimal earnings = BigDecimal.valueOf(100_000);
        assertThat(List.of(
                        CppModel.postRetirementBenefit(c, CppModel.Wages.of(c), Year.of(2025), earnings, firstPayment),
                        CppEngine.postRetirementBenefit(c, Year.of(2025), earnings, firstPayment, null)))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("54.69"), new BigDecimal("54.69"));
    }

    /**
     * The model's post-retirement benefit in a year with an election to stop contributing (s. 17(b), 17.1(b), 19(b),
     * (d)), by hand, born January 1, 1961, no growth (2027's MPEA $71,540, the YMPE $74,600 and YAMPE $85,000 of 2026),
     * paid from 2027 at 65's adjustment plus 11 months (1.077, a share of $71,540 × 1.077 ÷ $74,600 ÷ 12):
     * <ul>
     *   <li>the pension from March 2026, $40,000 earned in 2026, the election made in June: the maximum 5/12 of the
     *       YMPE, $31,083.33, less the 2/12 the pension took (s. 59.1(2)), A $18,650.00 for the base and first
     *       additional ($10.03 + $3.34), none for the second ($35,416.67 − $31,083.33 less 2/12 of the YAMPE); the
     *       exemption s. 19(d)'s, $583.33 + the lesser of 4/12 of $3,500 (10 months payable less the 6 the election has
     *       effect) and the excess: $13.37, where without it A is $40,000 − $12,433.33 = $27,566.67: $14.83 + $4.94 =
     *       $19.77;</li>
     *   <li>the pension from 2024, the election made in January 2026: no month before it, nothing.</li>
     * </ul>
     */
    @Test
    void postRetirementElectionByHand() {
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1961-01-01"))
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(AS_OF)
                .build();
        var wages = CppModel.Wages.of(c);
        Year year = Year.of(2026);
        assertThat(List.of(
                        CppModel.postRetirementBenefit(
                                c,
                                wages,
                                year,
                                BigDecimal.valueOf(40_000),
                                YearMonth.parse("2026-03"),
                                year.atMonth(6)),
                        CppModel.postRetirementBenefit(
                                c, wages, year, BigDecimal.valueOf(40_000), YearMonth.parse("2026-03"), null),
                        CppModel.postRetirementBenefit(
                                c,
                                wages,
                                year,
                                BigDecimal.valueOf(8_500),
                                YearMonth.parse("2024-02"),
                                year.atMonth(1))))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("13.37"), new BigDecimal("19.77"), BigDecimal.ZERO);
    }

    /**
     * PRB in a year of death (CPP Act ss. 17(a)(ii)(B), 17.1(a)(ii)(B), 19(a)(ii)(B), 19(d)(i)(B)(II)): both the
     * employment-only path and the pension-start-year basic exemption must cap months at the month of death, matching
     * {@link CppModel#postRetirementBenefit}.
     */
    @Test
    void postRetirementBenefitRespectsDeathMonth() {
        LocalDate birth = LocalDate.parse("1961-01-15");
        Year year = Year.of(2026);
        YearMonth firstPayment = YearMonth.parse("2026-03");
        YearMonth death = YearMonth.parse("2026-06");
        BigDecimal earnings = BigDecimal.valueOf(40_000);
        var c = CppModel.Case.builder()
                .birthDate(birth)
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(AS_OF)
                .build();
        BigDecimal model = CppModel.postRetirementBenefit(
                c, CppModel.Wages.of(c), year, earnings, firstPayment, null, death, _ -> false);
        BigDecimal engine = CppEngine.postRetirementBenefit(
                        c, year, earnings, firstPayment, null, death, YearMonth.parse("2027-12"))
                .monthly();
        assertThat(engine).isEqualByComparingTo(model);
        // Without death, 12 months give $19.77; dying in June caps months to 6 (< 12), yielding a strictly lower PRB.
        assertThat(engine).isLessThan(new BigDecimal("19.77"));

        // Death before the PRB year yields zero PRB.
        YearMonth priorDeath = YearMonth.parse("2025-12");
        BigDecimal modelAfterDeath = CppModel.postRetirementBenefit(
                c, CppModel.Wages.of(c), year, earnings, firstPayment, null, priorDeath, _ -> false);
        BigDecimal engineAfterDeath = CppEngine.postRetirementBenefit(
                        c, year, earnings, firstPayment, null, priorDeath, YearMonth.parse("2027-12"))
                .monthly();
        assertThat(engineAfterDeath).isZero();
        assertThat(modelAfterDeath).isZero();
    }

    /**
     * Earnings just under, at and over the basic exemption, the YMPE and the YAMPE, every year from 18, starting at
     * each age; and the same with one year at each level among maximum years.
     */
    @Test
    void earningsThresholds() {
        var cases = new ArrayList<CppModel.Case>();
        for (String birth :
                List.of("1960-06-15", "1965-01-10", "1966-12-31", "1970-03-01", "1985-07-20", "2000-11-30")) {
            LocalDate birthDate = LocalDate.parse(birth);
            for (String rate : List.of("0", "0.025")) {
                var wages = new CppModel.Wages(new BigDecimal(rate));
                for (Level level : Level.values()) {
                    for (BigDecimal step : List.of(new BigDecimal("-1"), BigDecimal.ZERO, BigDecimal.ONE)) {
                        cases.add(base(birthDate, rate)
                                .earnings(record(
                                        birthDate, y -> level.at(wages, y).add(step)))
                                .build());
                        cases.add(base(birthDate, rate)
                                .earnings(record(
                                        birthDate,
                                        y -> y.getValue() == birthDate.getYear() + 40
                                                ? level.at(wages, y).add(step)
                                                : wages.yampe(y)))
                                .build());
                    }
                }
            }
        }
        sweep(cases.stream());
    }

    /**
     * Records of 0 to 52 years of the YMPE from 18 (the minimum of 120 months, the dropouts' 17% and the 480 highest
     * additional months), a birthday at a year's and a month's edges and on February 29, and the start ages either side
     * of 65.
     */
    @Test
    void periodThresholds() {
        var cases = new ArrayList<CppModel.Case>();
        for (String birth : List.of(
                "1958-01-01", "1960-02-29", "1961-01-31", "1961-12-01", "1964-12-31", "1975-02-28", "1990-06-15")) {
            LocalDate birthDate = LocalDate.parse(birth);
            var wages = new CppModel.Wages(BigDecimal.ZERO);
            for (int years : List.of(0, 1, 9, 10, 11, 12, 20, 30, 39, 40, 41, 42, 47, 52)) {
                int first = birthDate.getYear() + 18;
                cases.add(base(birthDate, "0")
                        .earnings(
                                record(birthDate, y -> y.getValue() < first + years ? wages.ympe(y) : BigDecimal.ZERO))
                        .build());
                cases.add(base(birthDate, "0")
                        .earnings(record(
                                birthDate,
                                y -> y.getValue() >= birthDate.getYear() + 70 - years
                                        ? wages.yampe(y)
                                        : BigDecimal.ZERO))
                        .build());
            }
        }
        sweep(cases.stream());
    }

    /**
     * Child-rearing runs before, across and after the enhancements' start, on full, part and no earnings: whole years,
     * and runs from a month within a year (s. 53.3(1)'s M6 and F).
     */
    @Test
    void childRearing() {
        var cases = new ArrayList<CppModel.Case>();
        for (String birth : List.of("1962-04-10", "1980-09-05", "1995-01-20")) {
            LocalDate birthDate = LocalDate.parse(birth);
            var wages = new CppModel.Wages(BigDecimal.ZERO);
            for (int from : List.of(22, 28, 30, 35)) {
                for (int length : List.of(1, 3, 7, 12)) {
                    for (int month : List.of(1, 4, 11)) {
                        YearMonth first = YearMonth.of(birthDate.getYear() + from, month);
                        var run = new CppModel.Months(
                                first, first.plusYears(length).minusMonths(1));
                        for (Level level : List.of(Level.NONE, Level.HALF, Level.YMPE)) {
                            cases.add(base(birthDate, "0")
                                    .familyAllowance(List.of(run))
                                    .earnings(record(
                                            birthDate,
                                            y -> run.includes(y.atMonth(1)) || run.includes(y.atMonth(12))
                                                    ? level.at(wages, y)
                                                    : wages.ympe(y)))
                                    .build());
                        }
                    }
                }
            }
        }
        sweep(cases.stream());
    }

    /**
     * A start at 61's real total meeting 60's exactly in the 100th birthday's month, October 2051, the window's last
     * (the model's division leaving it about 2 × 10⁻²⁸ of a dollar under): a break-even that month, a tie (from a
     * falsified sample, born October 1951, as of 2033, inflation 4.52%).
     */
    @Test
    void breakEvenTiedInTheLastMonth() {
        var earnings = new TreeMap<Year, BigDecimal>();
        int[][] record = {
            {1969, 10207}, {1970, 5215}, {1971, 10919}, {1972, 4747}, {1973, 9324}, {1974, 12300}, {1976, 2291},
            {1977, 9521}, {1978, 302}, {1979, 12692}, {1981, 14700}, {1984, 22076}, {1985, 10085}, {1987, 15074},
            {1988, 1511}, {1989, 27700}, {1990, 11387}, {1991, 63154}, {1992, 29656}, {1994, 49392}, {1996, 332},
            {1997, 58752}, {1998, 26125}, {1999, 81366}, {2000, 18274}, {2001, 3332}, {2002, 47615}, {2003, 31681},
            {2005, 77688}, {2006, 800}
        };
        for (int[] year : record) {
            earnings.put(Year.of(year[0]), BigDecimal.valueOf(year[1]));
        }
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1951-10-02"))
                .earnings(earnings)
                .inflationRate(new BigDecimal("0.0452"))
                .asOfYear(Year.of(2033))
                .serviceCanada(BigDecimal.valueOf(15_600))
                .build();
        var at61 = CppModel.estimate(c).stream()
                .filter(e -> e.startAge() == 61)
                .findFirst()
                .orElseThrow();
        var breakEven = Objects.requireNonNull(at61.breakEvenVs60Real());
        assertThat(List.of(breakEven.month(), breakEven.tie(), breakEven.lastMonth()))
                .isEqualTo(List.of(YearMonth.parse("2051-10"), true, true));
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Exact half-cent base pension from a non-terminating earnings ratio (s. 46(1)(a), 48(1), 51(1)): born July 15,
     * 1966, starting at 60 in August 2026 (504 months, 17% drop-out = 86, divisor 418; 2026 MPEA = $69,180), earning
     * $31,182.80 in 2026's 7 months (prorated YMPE = 74,600 × 7/12 = $43,516.666...). Exact base = 0.25 × 69,180 / 12
     * × (31,182.80 / (74,600 × 7/12)) × 7 / 418 = $17.295 exactly, rounded up to $17.30.
     */
    @Test
    void anExactHalfCentBasePensionGoesUp() {
        var c = base(LocalDate.parse("1966-07-15"), "0.02")
                .earnings(Map.of(Year.of(2026), new BigDecimal("31182.80")))
                .build();
        var at60 = CppModel.estimate(c).stream()
                .filter(e -> e.startAge() == 60)
                .findFirst()
                .orElseThrow();
        assertThat(at60.base()).isEqualByComparingTo("17.30");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Exact tie in s. 48(2)(a)'s child-rearing test: born December 15, 1992, period 2011–2014 (48 months, dying
     * December 2014) with earnings of 1/6 YMPE in 2011 ($8,050 / $48,300), 1/3 in 2012 ($16,700 / $50,100, family
     * allowance recipient), 1/2 in 2013 ($25,550 / $51,100) and 1/3 in 2014 ($17,500 / $52,500). Average = (1/6 + 1/3
     * + 1/2 + 1/3) / 4 = 1/3 exactly, so 2012 is not less than the average and is not deducted; at 16 digits 1/6
     * rounded up and 1/3 down, putting 2012 under the average.
     */
    @Test
    void aChildRearingYearAtTheExactAverageIsNotDeducted() {
        var c = base(LocalDate.parse("1992-12-15"), "0.02")
                .earnings(Map.of(
                        Year.of(2011), new BigDecimal("8050"),
                        Year.of(2012), new BigDecimal("16700"),
                        Year.of(2013), new BigDecimal("25550"),
                        Year.of(2014), new BigDecimal("17500")))
                .familyAllowance(List.of(new CppModel.Months(YearMonth.parse("2012-01"), YearMonth.parse("2012-12"))))
                .build();
        var atDeath = CppModel.childRearing(c, YearMonth.parse("2015-01"));
        assertThat(atDeath.named()).isEmpty();
        var modelBasis =
                CppModel.survivorBasis(c, CppModel.Wages.of(c), YearMonth.parse("2014-12"), YearMonth.parse("2015-01"));
        var engineBasis = CppEngine.survivorBasis(c, YearMonth.parse("2014-12"));
        assertThat(engineBasis.base()).isEqualByComparingTo(modelBasis.base());
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Second additional child-rearing attribution (s. 53.4(1)): born December 15, 1965, starting at 60 in January 2026
     * (2026 MPEA = $69,180), full YAMPE ($73,200) in 2024 and family allowance recipient in 2025 with nil earnings.
     * Exact second additional = 0.3333 × 69,180 / 12 × (12 × 4,700/68,500 + 12 × (12/36) × 9,900/71,300) / 480 =
     * $5.5192..., rounded once to $5.52.
     */
    @Test
    void secondAdditionalAttributionUsesExactBandRatio() {
        var c = base(LocalDate.parse("1965-12-15"), "0.02")
                .earnings(Map.of(Year.of(2024), new BigDecimal("73200")))
                .familyAllowance(List.of(new CppModel.Months(YearMonth.parse("2025-01"), YearMonth.parse("2025-12"))))
                .build();
        var at60 = CppModel.estimate(c).stream()
                .filter(e -> e.startAge() == 60)
                .findFirst()
                .orElseThrow();
        assertThat(at60.secondAdditional()).isEqualByComparingTo("5.52");
        assertThat(differences(c)).isEmpty();
    }

    private void sweep(Stream<CppModel.Case> cases) {
        var failures = new ArrayList<String>();
        cases.forEach(c -> differences(c).forEach(d -> failures.add(d + " in " + c)));
        assertThat(failures).isEmpty();
    }

    private static CppModel.Case.CaseBuilder base(LocalDate birthDate, String rate) {
        return CppModel.Case.builder()
                .birthDate(birthDate)
                .earnings(Map.of())
                .inflationRate(new BigDecimal(rate))
                .asOfYear(AS_OF);
    }

    /** Earnings each year from 18 to 70, by the year. */
    private static Map<Year, BigDecimal> record(LocalDate birthDate, Function<Year, BigDecimal> amount) {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int year = Math.max(1966, birthDate.getYear() + 18); year <= birthDate.getYear() + 70; year++) {
            BigDecimal value = amount.apply(Year.of(year)).max(BigDecimal.ZERO);
            if (value.signum() > 0) {
                earnings.put(Year.of(year), value);
            }
        }
        return earnings;
    }

    /** Where a year's earnings sit against its thresholds. */
    enum Level {
        NONE,
        EXEMPTION,
        HALF,
        YMPE,
        BETWEEN,
        YAMPE,
        ABOVE;

        BigDecimal at(CppModel.Wages wages, Year year) {
            BigDecimal ympe = wages.ympe(year);
            BigDecimal exemption =
                    year.getValue() > 1997 ? CppLaw.BASIC_EXEMPTION_AFTER_1997 : CppLaw.BASIC_EXEMPTION.get(year);
            return switch (this) {
                case NONE -> BigDecimal.ZERO;
                case EXEMPTION -> Objects.requireNonNull(exemption);
                case HALF -> ympe.divide(BigDecimal.TWO, 2, RoundingMode.HALF_UP);
                case YMPE -> ympe;
                case BETWEEN -> ympe.add(wages.yampe(year)).divide(BigDecimal.TWO, 2, RoundingMode.HALF_UP);
                case YAMPE -> wages.yampe(year);
                case ABOVE -> wages.yampe(year).multiply(BigDecimal.TWO);
            };
        }
    }

    /**
     * Born from January 1956 (a pension at 60 in 2016, when the Regulations' factors are final) to December 2006;
     * earnings each year from 18 to a last year of work, at any level from none to twice the YAMPE, gaps among them;
     * child-rearing runs in a third of the cases, a disability run in a fifth, future earnings in a quarter; inflation
     * from -1% to 5% (0 often); as of any year the estimate offers.
     */
    @Provide
    static Arbitrary<CppModel.Case> cases() {
        return CppDraws.cases(LocalDate.parse("1956-01-01"), LocalDate.parse("2006-12-31"));
    }

    /** As {@link #cases()}, half of them with a disability and a record. */
    @Provide
    @SuppressWarnings("unused")
    static Arbitrary<CppModel.Case> childCases() {
        return Arbitraries.oneOf(cases(), disabledCases());
    }

    /** As {@link #cases()}, those with a disability and a record. */
    @Provide
    static Arbitrary<CppModel.Case> disabledCases() {
        return cases().filter(c -> !c.disabilities().isEmpty() && c.serviceCanada() == null);
    }

    /**
     * As {@link #cases()}, born from January 1928 to December 1955: pensions from 1988 to 2025, under s. 46(3)'s factor
     * (before 2011) and the Regulations' rising ones (s. 78.3, 78.4), s. 48(4)(a)(i)'s 15% and 16% drop-outs, and s.
     * 42(1)'s three-year MPEA (before 1998, or born before 1933) and four-year (1998).
     */
    @Provide
    @SuppressWarnings("unused")
    static Arbitrary<CppModel.Case> earlyCases() {
        return CppDraws.cases(LocalDate.parse("1928-01-01"), LocalDate.parse("1955-12-31"));
    }

    /** As "[start age].path: model x, engine y". */
    static List<String> differences(CppModel.Case c) {
        return differences(CppModel.estimate(c), CppEngine.estimate(c));
    }

    private static List<String> differences(List<CppModel.Estimate> model, List<CppModel.Estimate> engine) {
        var differences = new ArrayList<String>();
        var modelAges = model.stream().map(CppModel.Estimate::startAge).toList();
        var engineAges = engine.stream().map(CppModel.Estimate::startAge).toList();
        if (!modelAges.equals(engineAges)) {
            differences.add("startAges: model " + modelAges + ", engine " + engineAges);
            return differences;
        }
        for (int i = 0; i < model.size(); i++) {
            var m = model.get(i);
            var e = engine.get(i);
            String at = "[" + m.startAge() + "].";
            if (!m.firstPayment().equals(e.firstPayment())) {
                differences.add(at + "firstPayment: model " + m.firstPayment() + ", engine " + e.firstPayment());
            }
            compare(differences, at + "mpea", CppModel.cents(m.mpea()), e.mpea());
            compare(differences, at + "base", m.base(), e.base());
            compare(differences, at + "firstAdditional", m.firstAdditional(), e.firstAdditional());
            compare(differences, at + "secondAdditional", m.secondAdditional(), e.secondAdditional());
            compareFactor(differences, at + "adjustmentFactor", m.adjustmentFactor(), e.adjustmentFactor());
            compare(differences, at + "nominal.monthly", m.nominal(), e.nominal());
            compare(differences, at + "real.monthly", m.real(), e.real());
            compareBreakEven(differences, at + "breakEvenVs60.real", m.breakEvenVs60Real(), e.breakEvenVs60Real());
            compareBreakEven(
                    differences, at + "breakEvenVs60.nominal", m.breakEvenVs60Nominal(), e.breakEvenVs60Nominal());
            compareBreakEven(differences, at + "breakEvenVs65.real", m.breakEvenVs65Real(), e.breakEvenVs65Real());
            compareBreakEven(
                    differences, at + "breakEvenVs65.nominal", m.breakEvenVs65Nominal(), e.breakEvenVs65Nominal());
        }
        return differences;
    }

    private static void compareBreakEven(
            List<String> differences, String at, CppModel.@Nullable BreakEven m, CppModel.@Nullable BreakEven e) {
        if (m == null || e == null) {
            // A tie in the window's last month has no month after it: the engine's finite digits may leave it unmet.
            boolean tiedAtTheEnd = m != null && m.tie() && m.lastMonth();
            if ((m != null || e != null) && !tiedAtTheEnd) {
                differences.add(at + ": model " + (m == null ? null : m.month()) + ", engine "
                        + (e == null ? null : e.month()));
            }
            return;
        }
        // An exact tie (start ages' amounts whose ratio makes the totals meet in a whole month) is a month either side
        // in the engine's finite digits.
        boolean tied = m.tie() && Math.abs(m.month().until(e.month(), ChronoUnit.MONTHS)) <= 1;
        if (!m.month().equals(e.month()) && !tied) {
            differences.add(at + ".date: model " + m.month() + ", engine " + e.month());
            return;
        }
        if (tied) {
            return;
        }
        if (m.age().subtract(e.age()).abs().compareTo(new BigDecimal("0.000001")) > 0) {
            differences.add(at + ".age: model " + m.age() + ", engine " + e.age());
        }
    }

    /**
     * s. 46(6)'s single factor is a quotient the law doesn't round, which the response gives to 16 significant digits
     * (its adjustmentFactor says so): the model's, taken to the same digits, is compared exactly (the pension, the
     * figure paid, is compared to the cent).
     */
    private static void compareFactor(List<String> differences, String at, BigDecimal m, BigDecimal e) {
        compare(differences, at, asGiven(m), e);
    }

    /** A factor at the response's precision: 16 significant digits, a half to the even digit. */
    private static BigDecimal asGiven(BigDecimal factor) {
        return factor.round(MathContext.DECIMAL64);
    }

    private static void compare(List<String> differences, String at, BigDecimal m, BigDecimal e) {
        if (m.compareTo(e) != 0) {
            differences.add(at + ": model " + m.stripTrailingZeros().toPlainString() + ", engine "
                    + e.stripTrailingZeros().toPlainString());
        }
    }
}
