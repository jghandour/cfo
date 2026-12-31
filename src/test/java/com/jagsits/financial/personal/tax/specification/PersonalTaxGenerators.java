package com.jagsits.financial.personal.tax.specification;

import static com.jagsits.financial.common.specification.Generators.all;
import static com.jagsits.financial.common.specification.Generators.between;
import static com.jagsits.financial.common.specification.Generators.centsUpTo;
import static com.jagsits.financial.common.specification.Generators.chance;
import static com.jagsits.financial.common.specification.Generators.days;
import static com.jagsits.financial.common.specification.Generators.optional;
import static com.jagsits.financial.common.specification.Generators.partOf;
import static com.jagsits.financial.common.specification.Generators.sometimes;
import static com.jagsits.financial.common.specification.Generators.split;

import com.jagsits.financial.common.specification.personal.CareCreditModel;
import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.FederalTaxModel;
import com.jagsits.financial.common.specification.personal.GiftCarryBackModel;
import com.jagsits.financial.common.specification.personal.LossCarryBackModel;
import com.jagsits.financial.common.specification.personal.MedicalExpenseSupplementModel;
import com.jagsits.financial.common.specification.personal.PayDeductionsModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.RightsOrThingsModel;
import com.jagsits.financial.common.specification.personal.Step6Model;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Household generators for the unified personal tax specification comparison ({@link PersonalTaxComparisonTest}), built
 * on {@code common.specification.Generators} with weighted branches covering single and couple regions.
 */
// DataFlowIssue: a combination passes each draw its arbitrary makes, never null.
@SuppressWarnings("DataFlowIssue")
final class PersonalTaxGenerators {

    /** Below 2025's maximum first additional CPP contribution (1% of $67,800), so s. 60(e.1)(ii) never binds. */
    private static final int ENHANCED_CPP_BELOW_MAXIMUM = 670;

    /** Below 2025's maximum base CPP contribution (4.95% of $67,800), so s. 118.7's limit never binds. */
    private static final int BASE_CPP_BELOW_MAXIMUM = 3_300;

    /** Below 2025's maximum employee EI premium ($1,077.48). */
    private static final int EI_BELOW_MAXIMUM = 1_000;

    private static final BigDecimal CENT = new BigDecimal("0.01");

    /** The years drawn: 2025 (14.5% rate & top-up), 2026, and 2027 to 2030. */
    private static final Arbitrary<Integer> YEARS = Arbitraries.frequencyOf(
            Tuple.of(1, Arbitraries.just(2025)), Tuple.of(2, Arbitraries.just(2026)), Tuple.of(2, between(2027, 2030)));

    private static final Arbitrary<BigDecimal> INFLATIONS = between(0, 40).map(n -> BigDecimal.valueOf(n, 3));

    private static final Arbitrary<BigDecimal> YEAR_RATES = between(-300, 800).map(n -> BigDecimal.valueOf(n, 4));

    private static final Arbitrary<PersonalTaxCase.Relationship> OTHER_RELATIONSHIPS = Arbitraries.of(
            PersonalTaxCase.Relationship.GRANDCHILD,
            PersonalTaxCase.Relationship.BROTHER_OR_SISTER,
            PersonalTaxCase.Relationship.NIECE_OR_NEPHEW);

    private static final Arbitrary<BigDecimal> SPLIT_SHARES = Arbitraries.frequencyOf(
            Tuple.of(4, Arbitraries.just(BigDecimal.ZERO)),
            Tuple.of(7, between(0, 50).map(n -> BigDecimal.valueOf(n, 2))),
            Tuple.of(1, Arbitraries.just(new BigDecimal("0.50"))));

    private PersonalTaxGenerators() {}

    /** One person filing alone, a married/common-law couple, or two filing together who aren't a couple. */
    sealed interface Household permits Household.Single, Household.Couple, Household.Pair {

        record Single(PersonalTaxCase person) implements Household {}

        record Couple(CoupleCase couple) implements Household {}

        /** Two who aren't a couple (the request's {@code couple: false}), each filing as one alone. */
        record Pair(PersonalTaxCase first, PersonalTaxCase second) implements Household {}
    }

    /** One unified draw over single and couple regions, each focused region a weighted branch. */
    static Arbitrary<Household> households() {
        return openHouseholds()
                .flatMap(PersonalTaxGenerators::nearTheSupplement)
                .flatMap(PersonalTaxGenerators::underALawChange)
                .flatMap(PersonalTaxGenerators::withExplicitClaims)
                .flatMap(PersonalTaxGenerators::withElections)
                .flatMap(PersonalTaxGenerators::withLastYearsSplit)
                .flatMap(PersonalTaxGenerators::withPay)
                .flatMap(PersonalTaxGenerators::withBusinesses)
                .flatMap(PersonalTaxGenerators::separatedInTheYear)
                .flatMap(PersonalTaxGenerators::nearTheInstalmentThreshold);
    }

    /**
     * One alone, three times in four, the tax deducted moved so the year's net tax owing (s. 156.1(1)) is at the $3,000
     * threshold: at it or under it by less than the province's refundable credits where there are some (the CARE
     * credit, so their being taken off, s. 156.1(1.1)(b), decides the test), else within $3 either side of it; last
     * year's net tax owing a cent either side of it, the year before's within $500 of it. Of a couple, always, the same
     * for a spouse with a CARE credit whose tax reaches it (the first where both have one), on that return's Step 6 as
     * the comparison works it (the couple's workers benefit). After every other draw, on the model's own Step 6; a case
     * the model leaves open, or whose tax can't be reached by what is deducted, is left as drawn.
     */
    private static Arbitrary<Household> nearTheInstalmentThreshold(Household h) {
        if (!(h instanceof Household.Single) && !(h instanceof Household.Couple)) {
            return Arbitraries.just(h);
        }
        return Combinators.combine(
                        chance(3, 1),
                        between(1, 100),
                        between(-300, 300),
                        Arbitraries.of(true, false),
                        between(-500, 500))
                .as((asDrawn, share, cents, lastOver, before) -> {
                    var edge = new ThresholdEdge(share, cents, lastOver, before);
                    if (h instanceof Household.Single(var c)) {
                        if (asDrawn) {
                            return h;
                        }
                        Step6Model.Step6 step6;
                        try {
                            step6 = Step6Model.step6(c, PersonalTaxModel.exactLines(c));
                        } catch (RuntimeException open) {
                            return h;
                        }
                        var moved = edge.apply(c, step6, false);
                        return moved == null ? h : (Household) new Household.Single(moved);
                    }
                    var couple = ((Household.Couple) h).couple();
                    try {
                        var returns = List.of(couple.firstReturn(), couple.secondReturn());
                        var people = List.of(couple.first(), couple.second());
                        var benefits = couple.workersBenefits();
                        var limits = couple.advancedWorkersBenefitLimits();
                        for (int i = 0; i < 2; i++) {
                            var r = returns.get(i);
                            var lines = PersonalTaxModel.exactLines(r);
                            BigDecimal care = new BigDecimal(lines.getOrDefault(CareCreditModel.CARE_CREDIT, "0"));
                            if (care.signum() == 0) {
                                continue;
                            }
                            var step6 = Step6Model.step6(
                                    r,
                                    new BigDecimal(lines.get("T1.42000")),
                                    new BigDecimal(lines.get("T1.23500")),
                                    new BigDecimal(lines.get("ON428.90")),
                                    benefits[i],
                                    limits[i],
                                    new BigDecimal(lines.getOrDefault(MedicalExpenseSupplementModel.SUPPLEMENT, "0")),
                                    care);
                            var moved = edge.apply(people.get(i), step6, true);
                            if (moved == null) {
                                continue;
                            }
                            return (Household) new Household.Couple(
                                    i == 0
                                            ? couple.withPeople(moved, couple.second())
                                            : couple.withPeople(couple.first(), moved));
                        }
                    } catch (RuntimeException open) {
                        return h;
                    }
                    return h;
                });
    }

    /** Where {@link #nearTheInstalmentThreshold} puts the year's net tax owing and the two years' before it. */
    private record ThresholdEdge(int share, int cents, boolean lastOver, int before) {

        /**
         * {@code person} with the tax deducted that puts {@code step6}'s net tax owing at the edge, or null where none
         * does; {@code careOnly} keeps a return with no refundable credit as drawn.
         */
        @Nullable
        PersonalTaxCase apply(PersonalTaxCase person, Step6Model.Step6 step6, boolean careOnly) {
            BigDecimal care = step6.provincialCredits();
            if (careOnly && care.signum() == 0) {
                return null;
            }
            BigDecimal target = care.signum() > 0
                    ? THRESHOLD.subtract(PersonalTaxModel.line(care.multiply(BigDecimal.valueOf(share - 1L, 2))))
                    : THRESHOLD.add(BigDecimal.valueOf(cents, 2));
            // Net tax owing before what is deducted (unfloored), less the target, is what must be deducted.
            BigDecimal deducted = step6.totalPayable()
                    .subtract(step6.workersBenefit())
                    .subtract(step6.medicalExpenseSupplement())
                    .subtract(step6.provincialCredits())
                    .subtract(target);
            if (deducted.signum() < 0) {
                return null;
            }
            BigDecimal cent = lastOver ? CENT : CENT.negate();
            return person.toBuilder()
                    .incomeTaxDeducted(deducted)
                    .netTaxOwingLastYear(THRESHOLD.add(cent))
                    .netTaxOwingYearBefore(THRESHOLD.add(BigDecimal.valueOf(before)))
                    .build();
        }
    }

    /** s. 156.1(1) "instalment threshold" (b). */
    private static final BigDecimal THRESHOLD = new BigDecimal("3000");

    /**
     * Each person, half the time as drawn; else union dues (s. 8(1)(i)), up to $3,000 and as often past the employment
     * income as within it, or the medical expenses or the employment income moved to an edge of the medical expense
     * supplement (s. 122.51) to within $3: the medical expenses at 3% of net income (line 33200 nil or a few dollars),
     * or past it by four times the maximum (line 13 at the maximum); the employment income less its deductions at (c)'s
     * floor; one with an infirm parent, their own expenses under 3% of net income beside the parent's (s. 118.2(1)'s B
     * − C negative), their own other lists and their children's emptied, the parent's one expense their own, two
     * times in three; one under 18, most times, and one 18 with no spouse, outliving the year, one time in fourteen,
     * made 17, $500 past the floor (s. 122.51(1) "eligible individual" (b)'s edge, which the minors drawn, a disabled
     * person's ninth, reach too seldom); the net income at B's threshold, or where
     * B takes all of line 14 (the supplement's end); or, its own mode ({@link #worksheetEdge}), the worksheet's rarer
     * edges. Before the claims and elections are drawn, so they are drawn on
     * what this leaves.
     */
    private static Arbitrary<Household> nearTheSupplement(Household h) {
        return switch (h) {
            case Household.Single(var person) ->
                nearTheSupplement(person).map(p -> (Household) new Household.Single(p));
            case Household.Couple(var couple) -> {
                Arbitrary<Household> each = nearTheSupplement(couple.first())
                        .flatMap(first -> nearTheSupplement(couple.second())
                                .map(second -> (Household) new Household.Couple(couple.withPeople(first, second))));
                yield couple.parentIncome() == null
                        ? each
                        : Arbitraries.frequencyOf(
                                Tuple.of(2, each),
                                Tuple.of(1, centsOrDollars(800).map(dues ->
                                        (Household) new Household.Couple(besideTheParent(couple, dues)))));
            }
            case Household.Pair(var first, var second) ->
                nearTheSupplement(first)
                        .flatMap(a -> nearTheSupplement(second).map(b -> (Household) new Household.Pair(a, b)));
        };
    }

    /**
     * A couple's infirm parent (s. 118(1)(d), the parent the couple holds), one time in three: the first's own expenses
     * under 3% of their net income, the second's and the children's none (all in the first's B, s. 118.2(1) B(a)), the
     * parent's one expense the first's own paying past the parent's threshold (D, s. 118.2(1) B(c)): B − C negative, D
     * not.
     */
    private static CoupleCase besideTheParent(CoupleCase couple, BigDecimal dues) {
        var first = couple.first();
        var second = couple.second();
        var own = first.toBuilder()
                .ownMedicalExpenses(List.of())
                .spouseMedicalExpenses(List.of())
                .firstChildMedicalExpenses(List.of())
                .secondChildMedicalExpenses(List.of())
                .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("3000").add(dues),
                        PersonalTaxCase.MedicalExpenseKind.OTHER)))
                .secondAdultMedicalExpenses(List.of())
                .medicalExpenses(threePercent(first)
                        .min(PersonalTaxModel.federalMedicalThreshold(first))
                        .subtract(BigDecimal.ONE)
                        .subtract(dues)
                        .max(BigDecimal.ZERO))
                .build();
        var none = second.toBuilder()
                .ownMedicalExpenses(List.of())
                .spouseMedicalExpenses(List.of())
                .firstChildMedicalExpenses(List.of())
                .secondChildMedicalExpenses(List.of())
                .firstAdultMedicalExpenses(List.of())
                .secondAdultMedicalExpenses(List.of())
                .medicalExpenses(BigDecimal.ZERO)
                .build();
        return couple.withPeople(own, none);
    }

    private static Arbitrary<PersonalTaxCase> nearTheSupplement(PersonalTaxCase c) {
        // Each mode one in fourteen; for one with salary owed at death, mode 13 (WORKSHEET_EDGE) two times in three;
        // for one with an infirm parent, mode 12 (their own expenses beside the parent's) two times in three.
        Arbitrary<Integer> modes = c.employmentOwedAtDeath().signum() > 0
                ? Arbitraries.frequencyOf(Tuple.of(1, between(0, 12)), Tuple.of(2, Arbitraries.just(WORKSHEET_EDGE)))
                : c.adultDependantIncome() != null
                        ? Arbitraries.frequencyOf(
                                Tuple.of(1, between(0, WORKSHEET_EDGE)), Tuple.of(2, Arbitraries.just(12)))
                        : between(0, WORKSHEET_EDGE);
        return Combinators.combine(modes, centsOrDollars(3_000), between(-3, 3))
                .as((mode, dues, delta) -> nearTheSupplement(c, mode, dues, BigDecimal.valueOf(delta)));
    }

    /**
     * The worksheet's rarer edges, a mode of their own: the pay at least $500 past (c)'s floor, so the supplement's
     * worksheet is filled; one with salary owed at death, $2,000 of medical expenses past 3% of net income (a separate
     * return's line 33200 to claim, s. 70(2), s. 118.93); else their own expenses alone, at 3% of net income and $1 to
     * $3 past it (line 33200 a few dollars, every other list emptied).
     */
    private static final int WORKSHEET_EDGE = 13;

    private static PersonalTaxCase worksheetEdge(PersonalTaxCase c, BigDecimal delta) {
        BigDecimal floor = MedicalExpenseSupplementModel.earningsFloor(c)
                .add(c.unionDues())
                .add(c.employmentExpenses())
                .add(new BigDecimal("500"));
        PersonalTaxCase paid =
                c.toBuilder().employmentIncome(c.employmentIncome().max(floor)).build();
        if (c.employmentOwedAtDeath().signum() > 0) {
            return paid.toBuilder()
                    .medicalExpenses(threePercent(paid).add(new BigDecimal("2000")))
                    .build();
        }
        return paid.toBuilder()
                .ownMedicalExpenses(List.of())
                .spouseMedicalExpenses(List.of())
                .firstChildMedicalExpenses(List.of())
                .secondChildMedicalExpenses(List.of())
                .firstAdultMedicalExpenses(List.of())
                .secondAdultMedicalExpenses(List.of())
                .medicalExpenses(threePercent(paid).add(delta.abs().max(BigDecimal.ONE)))
                .build();
    }

    private static PersonalTaxCase nearTheSupplement(PersonalTaxCase c, int mode, BigDecimal dues, BigDecimal delta) {
        boolean eighteenAlone =
                c.age() == 18 && mode == 3 && c.spouseNetIncome() == null && !c.finalReturn() && !c.diesNextYear();
        if ((c.age() < 18 && mode >= 3) || eighteenAlone) {
            // One under 18 is 17, past the floor: (b) alone keeps them from the supplement.
            BigDecimal floor = MedicalExpenseSupplementModel.earningsFloor(c);
            return c.toBuilder()
                    .age(17)
                    .employmentIncome(floor.add(c.unionDues())
                            .add(c.employmentExpenses())
                            .add(new BigDecimal("500"))
                            .add(delta))
                    .medicalExpenses(c.medicalExpenses().add(new BigDecimal("2000")))
                    .build();
        }
        if (mode == WORKSHEET_EDGE) {
            return worksheetEdge(c, delta);
        }
        if (mode < 6) {
            return c;
        }
        if (mode == 6) {
            BigDecimal past = c.employmentIncome().add(dues);
            return c.toBuilder()
                    .unionDues(dues.signum() > 0 && dues.compareTo(new BigDecimal("1500")) > 0 ? past : dues)
                    .build();
        }
        if (mode == 12 && c.adultDependantIncome() != null) {
            // Their own expenses alone under the threshold beside a dependant's past it: s. 118.2(1)'s B − C negative,
            // D not (a child of theirs is in B, s. 118.2(1) B(a)).
            // The children's lists are in B too, so emptied; the parent's one expense of their own paying.
            return c.toBuilder()
                    .ownMedicalExpenses(List.of())
                    .spouseMedicalExpenses(List.of())
                    .firstChildMedicalExpenses(List.of())
                    .secondChildMedicalExpenses(List.of())
                    .medicalExpenses(threePercent(c)
                            .min(PersonalTaxModel.federalMedicalThreshold(c))
                            .subtract(BigDecimal.ONE)
                            .subtract(dues.min(new BigDecimal("800")))
                            .max(BigDecimal.ZERO))
                    .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                            c.claimantSelf(),
                            new BigDecimal("3000").add(dues),
                            PersonalTaxCase.MedicalExpenseKind.OTHER)))
                    .build();
        }
        BigDecimal maximum = MedicalExpenseSupplementModel.maximum(c);
        if (mode == 7 || mode == 8 || mode == 12) {
            BigDecimal threshold =
                    threePercent(c).add(mode == 8 ? maximum.multiply(BigDecimal.valueOf(4)) : BigDecimal.ZERO);
            return c.toBuilder()
                    .medicalExpenses(threshold.add(delta).max(BigDecimal.ZERO))
                    .build();
        }
        var b = c.toBuilder();
        if (c.medicalExpenses().signum() == 0 && c.disabilitySupportsDeduction().signum() == 0) {
            b.medicalExpenses(threePercent(c).add(new BigDecimal("2000")));
        }
        PersonalTaxCase moved = b.build();
        if (mode == 9) {
            BigDecimal floor = MedicalExpenseSupplementModel.earningsFloor(c);
            return moved.toBuilder()
                    .employmentIncome(floor.add(c.unionDues())
                            .add(c.employmentExpenses())
                            .add(delta)
                            .max(BigDecimal.ZERO))
                    .build();
        }
        BigDecimal threshold = MedicalExpenseSupplementModel.threshold(c);
        for (int i = 0; i < 2; i++) {
            BigDecimal target = threshold.add(delta);
            if (mode == 11) {
                BigDecimal line14 = moved.medicalExpenses()
                        .subtract(threePercent(moved))
                        .max(BigDecimal.ZERO)
                        .add(moved.disabilitySupportsDeduction())
                        .multiply(new BigDecimal("0.25"))
                        .min(maximum);
                target = target.add(line14.multiply(BigDecimal.valueOf(20)));
            }
            BigDecimal shift = target.subtract(PersonalTaxModel.netIncome(moved));
            moved = moved.toBuilder()
                    .employmentIncome(moved.employmentIncome()
                            .add(shift)
                            .max(BigDecimal.ZERO)
                            .setScale(2, RoundingMode.HALF_UP))
                    .build();
        }
        return moved;
    }

    /** 3% of the net income, to the dollar. */
    private static BigDecimal threePercent(PersonalTaxCase c) {
        return PersonalTaxModel.netIncome(c).multiply(new BigDecimal("0.03")).setScale(0, RoundingMode.HALF_UP);
    }

    /** Each one's pay deductions given or left to be worked, and their birth date ({@link #pay}). */
    private static Arbitrary<Household> withPay(Household h) {
        return switch (h) {
            case Household.Single(var person) ->
                pay(person, person.dateOfDeath()).map(p -> (Household) new Household.Single(p));
            case Household.Couple(var couple) ->
                pay(couple.first(), couple.firstReturnFacts().dateOfDeath())
                        .flatMap(first -> pay(
                                        couple.second(),
                                        couple.secondReturnFacts().dateOfDeath())
                                .map(second -> (Household) new Household.Couple(couple.withPeople(first, second))));
            case Household.Pair(var first, var second) ->
                pay(first, first.dateOfDeath())
                        .flatMap(a -> pay(second, second.dateOfDeath()).map(b -> (Household) new Household.Pair(a, b)));
        };
    }

    /**
     * A quarter of the employed leave what was deducted from their pay to be worked from it (the request's
     * {@code payDeductions} left out, PayDeductionsModel), one in seven of them in employment that isn't insurable; a
     * third of everyone gives their birth date (a day of the year less their age), the age then left out half the time.
     * Of those whose pay deductions are worked, one with a CPP disability pension, from 19 to 64, has months it
     * excludes (s. 12(1)(b)), to the month of death; one with a retirement pension, its first payment, an election to
     * stop contributing and its revocation as {@link #elections} draws them. In a year CPP covers in part (the 18th or
     * 70th birthday's, a death's, or one with disabled months or an election made or revoked in it), the pay of the
     * months it covers, all of the pay or part, none where it covers none, and those months, given where the birth date
     * isn't and a third of the time where it is; one time in twenty the pay of those months left out, and where the
     * birth date isn't given, one time in twenty the months.
     */
    private static Arbitrary<PersonalTaxCase> pay(PersonalTaxCase c, @Nullable LocalDate death) {
        return pay(c, death, chance(3, 1));
    }

    /**
     * Singles from 60 to 71 with pay and a retirement pension, their pay deductions always worked ({@link #pay}): the
     * households reach a CPT30, its revocation and s. 19(d)'s first year rarely.
     */
    static Arbitrary<PersonalTaxCase> retiringWorkers() {
        return singles()
                .filter(c -> c.age() >= 60
                        && c.age() <= 71
                        && c.employmentIncome().signum() > 0
                        && c.cppBenefits().compareTo(c.cppDisabilityBenefits()) > 0)
                .flatMap(c -> pay(c, c.dateOfDeath(), Arbitraries.just(true)));
    }

    /** {@link #pay}, the employed's pay deductions worked as {@code workedDraw} draws. */
    private static Arbitrary<PersonalTaxCase> pay(
            PersonalTaxCase c, @Nullable LocalDate death, Arbitrary<Boolean> workedDraw) {
        Year born = Year.of(c.year() - c.age());
        boolean disabled = c.cppDisabilityBenefits().signum() > 0;
        boolean employed = c.employmentIncome().signum() > 0 && (!disabled || (c.age() > 18 && c.age() < 65));
        int lastMonth = death != null && death.getYear() == c.year() ? death.getMonthValue() : 12;
        Arbitrary<BigDecimal> monthsPay = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(c.employmentIncome())), Tuple.of(2, partOf(c.employmentIncome(), 100)));
        return Combinators.combine(
                        employed ? workedDraw : Arbitraries.just(false),
                        employed && c.employmentOwedAtDeath().signum() == 0 && !disabled
                                ? chance(4, 1)
                                : Arbitraries.just(false),
                        chance(6, 1),
                        birthDay(born, c.year(), death),
                        chance(2, 1),
                        chance(1, 1),
                        chance(2, 1),
                        monthsPay)
                .flatAs((worked, drawT4, exempt, birth, birthGiven, ageLeftOut, monthsToo, part) -> {
                    boolean useT4 = !worked && drawT4;
                    boolean hasBirth = birthGiven || useT4;
                    var drawn = c.toBuilder()
                            .birthDate(hasBirth ? birth : null)
                            .ageLeftOut(hasBirth && ageLeftOut)
                            .payDeductionsWorked(worked)
                            .eiExempt(worked && exempt);
                    if (hasBirth && diesBeforeTheBirthday(c.year(), birth, death)) {
                        // s. 118(2), s. 122.51(1) "has attained": the age is the one attained before the death.
                        drawn.age(c.age() - 1);
                    }
                    if (useT4) {
                        return t4Slips(c.employmentIncome())
                                .map(slips -> PayDeductionsModel.applied(
                                        drawn.t4Slips(slips).build(), death));
                    }
                    if (!worked) {
                        return Arbitraries.just(drawn.build());
                    }
                    return Combinators.combine(
                                    disabled ? disabledMonths(lastMonth) : Arbitraries.just(Set.<Integer>of()),
                                    elections(c, birth, birthGiven, lastMonth),
                                    chance(19, 1),
                                    chance(19, 1))
                            .as((months, elections, earningsLeftOut, monthsLeftOut) -> {
                                YearMonth made = elections.elected();
                                YearMonth revoked = elections.revoked();
                                drawn.disabledMonths(months)
                                        .cppElectedToStop(made)
                                        .cppElectionRevoked(revoked)
                                        .cppRetirementPensionFirstPayment(elections.firstPayment());
                                if (PayDeductionsModel.partYear(drawn.build(), death)) {
                                    int covered = PayDeductionsModel.coveredMonths(
                                            c.year(), birth, death, months, made, revoked);
                                    boolean monthsGiven = birthGiven ? monthsToo : !monthsLeftOut;
                                    drawn.pensionableEarnings(
                                                    earningsLeftOut ? null : covered == 0 ? BigDecimal.ZERO : part)
                                            .pensionableMonths(monthsGiven ? covered : null);
                                }
                                return PayDeductionsModel.applied(drawn.build(), death);
                            });
                });
    }

    /** One or two T4 slips covering Schedule 8 Part 3 and T2204 (including low insurable earnings and overpayments). */
    private static Arbitrary<List<PersonalTaxCase.T4Slip>> t4Slips(BigDecimal employmentIncome) {
        Arbitrary<BigDecimal> insurable = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(employmentIncome)),
                Tuple.of(1, centsUpTo(new BigDecimal("2500"))),
                Tuple.of(2, centsOrDollars(90_000)));
        Arbitrary<PersonalTaxCase.T4Slip> one = Combinators.combine(
                        centsOrDollars(100_000),
                        insurable,
                        centsOrDollars(4_500),
                        sometimes(2, centsOrDollars(500)),
                        centsOrDollars(1_200))
                .as((pens, ins, cpp, cpp2, ei) -> PersonalTaxCase.T4Slip.builder()
                        .pensionableEarnings(pens)
                        .insurableEarnings(ins)
                        .cpp(cpp)
                        .secondAdditionalCpp(cpp2)
                        .eiPremiums(ei)
                        .build());
        return Arbitraries.frequencyOf(
                Tuple.of(1, one.list().ofSize(1)), Tuple.of(1, one.list().ofSize(2)));
    }

    /** Each one's businesses ({@link #businesses}), after their pay ({@link #withPay}): Schedule 8 Part 5 reads it. */
    static Arbitrary<Household> withBusinesses(Household h) {
        return switch (h) {
            case Household.Single(var person) ->
                businesses(person, person.dateOfDeath()).map(p -> (Household) new Household.Single(p));
            case Household.Couple(var couple) ->
                businesses(couple.first(), couple.firstReturnFacts().dateOfDeath())
                        .flatMap(first -> businesses(
                                        couple.second(),
                                        couple.secondReturnFacts().dateOfDeath())
                                .map(second -> (Household) new Household.Couple(couple.withPeople(first, second))));
            case Household.Pair(var first, var second) ->
                businesses(first, first.dateOfDeath())
                        .flatMap(a -> businesses(second, second.dateOfDeath())
                                .map(b -> (Household) new Household.Pair(a, b)));
        };
    }

    /**
     * None seven times in ten, one business two, two one ({@link #BUSINESSES}), each person alone or beside their pay;
     * a birth date drawn for one who gives none (the request asks it with a business, CPP Act s. 13(1)(a) reading the
     * birthday's month), never after a death in the year, so the age stands. One with pay whose deductions are given
     * has them worked instead (the request reads Schedule 8 Part 5 from the T4s' boxes alone, so refuses given ones),
     * where CPP covers the whole year; none where it covers part of it (their months and pay are pay's to draw), nor
     * beside salary owed at death with deductions given, nor where the months CPP covers are given without a birth
     * date. The
     * contributions of the two preceding years (CPP Act s. 33(3)) each half the time, to $10,000. One with a
     * retirement pension, no pay and no election, from 65 to 70, half the time the election to exclude self-employed
     * earnings ({@link #selfEmployedElection}).
     */
    static Arbitrary<PersonalTaxCase> businesses(PersonalTaxCase c) {
        return businesses(c, c.dateOfDeath());
    }

    /** {@link #businesses(PersonalTaxCase)}, {@code death} the person's (a couple's return facts hold it). */
    static Arbitrary<PersonalTaxCase> businesses(PersonalTaxCase c, @Nullable LocalDate death) {
        if (!c.t4Slips().isEmpty()) {
            return Arbitraries.just(c);
        }
        if (c.birthDate() == null && c.pensionableMonths() != null) {
            // The months CPP covers are given: a birth date drawn here could disagree with them.
            return Arbitraries.just(c);
        }
        if (c.employmentOwedAtDeath().signum() > 0 && !c.payDeductionsWorked()) {
            // Salary owed at death is employment income too: Schedule 8 Part 5 reads its T4's boxes, which given pay
            // deductions don't give.
            return Arbitraries.just(c);
        }
        Arbitrary<List<PersonalTaxCase.T2125>> drawn = Arbitraries.frequencyOf(
                Tuple.of(7, Arbitraries.just(List.of())),
                Tuple.of(2, BUSINESSES.list().ofSize(1)),
                Tuple.of(1, BUSINESSES.list().ofSize(2)));
        LocalDate given = c.birthDate();
        Arbitrary<LocalDate> birth = given != null ? Arbitraries.just(given) : birthNoLaterThanDeath(c, death);
        Arbitrary<List<BigDecimal>> earlier = Combinators.combine(
                        sometimes(2, centsUpTo(new BigDecimal("10000"))),
                        sometimes(2, centsUpTo(new BigDecimal("10000"))))
                .as(List::of);
        return drawn.flatMap(list -> {
            if (list.isEmpty()) {
                return Arbitraries.just(c);
            }
            return Combinators.combine(birth, earlier).flatAs((born, before) -> {
                var dated = c.toBuilder().birthDate(born).build();
                if (dated.employmentIncome().signum() > 0 && !dated.payDeductionsWorked()) {
                    var worked = dated.toBuilder()
                            .payDeductionsWorked(true)
                            .eiExempt(false)
                            .build();
                    if (PayDeductionsModel.partYear(worked, death)) {
                        return Arbitraries.just(c);
                    }
                    dated = PayDeductionsModel.applied(worked, death);
                } else if (dated.payDeductionsWorked() && c.birthDate() == null) {
                    // The birth date drawn here may make a year whose months were unknown workable: its
                    // contributions as now worked, not as drawn before.
                    dated = PayDeductionsModel.applied(dated, death);
                }
                var person = dated;
                return selfEmployedElection(person, death).map(election -> {
                    var with = person.toBuilder()
                            .businesses(list)
                            .selfEmployedContributionsLastYear(before.get(0))
                            .selfEmployedContributionsYearBefore(before.get(1));
                    election.ifPresent(with::cppElectedToStop);
                    return with.build();
                });
            });
        });
    }

    /** A day of the year of birth the age gives, on or before the death's day where they die in the year. */
    private static Arbitrary<LocalDate> birthNoLaterThanDeath(PersonalTaxCase c, @Nullable LocalDate death) {
        Year born = Year.of(c.year() - c.age());
        if (death == null || death.getYear() != c.year()) {
            return between(1, born.length()).map(born::atDay);
        }
        int last = MonthDay.from(death).atYear(born.getValue()).getDayOfYear();
        return between(1, last).map(born::atDay);
    }

    /**
     * Schedule 8 line 50372's month (CPP Act s. 13(1)(b)), for one with a retirement pension, no pay and none drawn,
     * from 65 to 70: half the time none; else, with a birth date, within s. 13(1.2)'s months in the year to the month
     * of death (four times in five), or any month from the year before to the year's last (at times outside them, or
     * before the year: s. 13(2)(b)); without one, any month from the year before to the year's last.
     */
    private static Arbitrary<Optional<YearMonth>> selfEmployedElection(PersonalTaxCase c, @Nullable LocalDate death) {
        boolean pensioner = c.cppBenefits().compareTo(c.cppDisabilityBenefits()) > 0;
        if (!pensioner
                || c.employmentIncome().signum() > 0
                || c.cppElectedToStop() != null
                || c.age() < 65
                || c.age() > 70) {
            return Arbitraries.just(Optional.empty());
        }
        int year = c.year();
        YearMonth yearEnd = YearMonth.of(year, death != null && death.getYear() == year ? death.getMonthValue() : 12);
        Arbitrary<YearMonth> any = monthsBetween(YearMonth.of(year - 1, 1), yearEnd);
        LocalDate birth = c.birthDate();
        if (birth == null) {
            return optional(1, 1, any);
        }
        YearMonth from = YearMonth.from(birth.plusYears(65)).plusMonths(1);
        YearMonth to = YearMonth.from(birth.plusYears(70));
        YearMonth inFrom = from.isAfter(YearMonth.of(year, 1)) ? from : YearMonth.of(year, 1);
        YearMonth inTo = to.isBefore(yearEnd) ? to : yearEnd;
        Arbitrary<YearMonth> within = inFrom.isAfter(inTo) ? any : monthsBetween(inFrom, inTo);
        return optional(1, 1, Arbitraries.frequencyOf(Tuple.of(4, within), Tuple.of(1, any)));
    }

    /**
     * One T2125: a business three times in five, a profession or a commission one each; sales to $150,000 (three times
     * in four) or $400,000, the year's maximum crossed both ways; HST in them half the time (13/113 of them on 3B);
     * the quick method's assistance, last year's reserve and other income one time in five each; a business's or a
     * commission's cost of goods sold one time in four; expenses a share of the sales: below it (three times in
     * five), within 5% of it, or past it to twice it (a loss, one time in five), split over rent, office, professional
     * fees, capital cost allowance and other; meals paid half the time and a long-haul truck driver's one time in ten,
     * in whole dollars (s. 67.1's shares then at the cent); a work space in the home one time in four, its expenses,
     * capital cost allowance and an amount carried in half the time (s. 18(12)(c)), the expenses then past the income
     * at times.
     */
    private static final Arbitrary<PersonalTaxCase.T2125> BUSINESSES = business();

    private static Arbitrary<PersonalTaxCase.T2125> business() {
        Arbitrary<PersonalTaxCase.T2125.Type> types = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(PersonalTaxCase.T2125.Type.BUSINESS)),
                Tuple.of(1, Arbitraries.just(PersonalTaxCase.T2125.Type.PROFESSIONAL)),
                Tuple.of(1, Arbitraries.just(PersonalTaxCase.T2125.Type.COMMISSION)));
        Arbitrary<BigDecimal> sales = Arbitraries.frequencyOf(
                Tuple.of(3, centsUpTo(new BigDecimal("150000"))), Tuple.of(1, centsUpTo(new BigDecimal("400000"))));
        Arbitrary<Integer> expenseShare = Arbitraries.frequencyOf(
                Tuple.of(3, between(0, 95)), Tuple.of(1, between(95, 105)), Tuple.of(1, between(105, 200)));
        Arbitrary<List<BigDecimal>> meals = Combinators.combine(
                        sometimes(2, between(1, 8_000).map(n -> BigDecimal.valueOf((long) n))),
                        sometimes(10, between(1, 6_000).map(n -> BigDecimal.valueOf((long) n))))
                .as(List::of);
        Arbitrary<List<BigDecimal>> workSpace = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        centsUpTo(new BigDecimal("12000")),
                                        centsUpTo(new BigDecimal("2000")),
                                        sometimes(2, centsUpTo(new BigDecimal("6000"))))
                                .as(List::of)));
        Arbitrary<List<BigDecimal>> goods = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        centsUpTo(new BigDecimal("20000")),
                                        centsUpTo(new BigDecimal("80000")),
                                        centsUpTo(new BigDecimal("20000")))
                                .as(List::of)));
        Arbitrary<List<BigDecimal>> other = Combinators.combine(
                        sometimes(5, centsUpTo(new BigDecimal("8000"))),
                        sometimes(5, centsUpTo(new BigDecimal("3000"))),
                        sometimes(5, centsUpTo(new BigDecimal("5000"))))
                .as(List::of);
        return Combinators.combine(types, sales, chance(1, 1), expenseShare, meals, workSpace, goods, other)
                .as((type, gross, hst, share, paid, home, cost, more) -> {
                    BigDecimal salesTax = hst
                            ? gross.multiply(BigDecimal.valueOf(13))
                                    .divide(BigDecimal.valueOf(113), 2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO;
                    BigDecimal collected = more.get(0);
                    BigDecimal expenses = gross.multiply(BigDecimal.valueOf(share))
                            .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
                    BigDecimal fifth = expenses.divide(BigDecimal.valueOf(5), 2, RoundingMode.DOWN);
                    boolean goodsSold = type != PersonalTaxCase.T2125.Type.PROFESSIONAL;
                    return PersonalTaxCase.T2125
                            .of(type)
                            .grossSales(gross)
                            .salesTaxAndAdjustments(salesTax)
                            .quickMethodTaxCollected(collected)
                            .quickMethodTaxRemitted(
                                    collected.multiply(new BigDecimal("0.68")).setScale(2, RoundingMode.HALF_UP))
                            .reservesDeductedLastYear(more.get(1))
                            .otherIncome(more.get(2))
                            .openingInventory(goodsSold ? cost.get(0) : BigDecimal.ZERO)
                            .purchases(goodsSold ? cost.get(1) : BigDecimal.ZERO)
                            .closingInventory(goodsSold ? cost.get(2) : BigDecimal.ZERO)
                            .rent(fifth)
                            .officeExpenses(fifth)
                            .professionalFees(fifth)
                            .capitalCostAllowance(fifth)
                            .otherExpenses(expenses.subtract(fifth.multiply(BigDecimal.valueOf(4))))
                            .mealsAndEntertainment(paid.get(0))
                            .longHaulTruckDriverMeals(paid.get(1))
                            .workSpaceInHomeExpenses(home.get(0))
                            .workSpaceInHomeCapitalCostAllowance(home.get(1))
                            .workSpaceInHomeCarriedForward(home.get(2))
                            .build();
                });
    }

    /**
     * A day of {@code born}, any; for one dying in the year, one time in two a day after the death's (so a death before
     * the birthday: 64 of one 65 by the year, 17 of one 18).
     */
    private static Arbitrary<LocalDate> birthDay(Year born, int year, @Nullable LocalDate death) {
        Arbitrary<LocalDate> any = days(born, born.length());
        if (death == null || death.getYear() != year) {
            return any;
        }
        LocalDate after = MonthDay.from(death).atYear(born.getValue()).plusDays(1);
        if (after.getYear() != born.getValue()) {
            return any;
        }
        return Arbitraries.frequencyOf(
                Tuple.of(1, any),
                Tuple.of(1, between(after.getDayOfYear(), born.length()).map(born::atDay)));
    }

    /**
     * A death in {@code year} before the birthday's anniversary begins (Interpretation Act s. 30), a February 29
     * birthday's none in a year without one.
     */
    static boolean diesBeforeTheBirthday(int year, LocalDate birth, @Nullable LocalDate death) {
        return death != null && death.getYear() == year && MonthDay.from(death).isBefore(MonthDay.from(birth));
    }

    /**
     * The months a disability excludes, to {@code last}: from January, as a pension that ceases; to the last, as one
     * that starts; all of them; or any of them.
     */
    private static Arbitrary<Set<Integer>> disabledMonths(int last) {
        return Arbitraries.frequencyOf(
                Tuple.of(2, between(1, last).map(k -> months(1, k))),
                Tuple.of(2, between(1, last).map(k -> months(k, last))),
                Tuple.of(1, Arbitraries.just(months(1, last))),
                Tuple.of(1, between(1, last).set().ofMinSize(1).ofMaxSize(last)));
    }

    private static Set<Integer> months(int first, int last) {
        return java.util.stream.IntStream.rangeClosed(first, last).boxed().collect(java.util.stream.Collectors.toSet());
    }

    /**
     * An election to stop contributing: within CPT30's months ({@link #firstElectionMonth} to
     * {@link #lastElectionMonth}) in the year to {@code lastMonth} (three times in five), or before the year (one in
     * five), any month where there is none there; or any month from seven years before to the year after
     * ({@link #lastOfAny}, one in five), so outside those months or after the year at times.
     */
    private static Arbitrary<YearMonth> election(int year, LocalDate birth, int lastMonth) {
        YearMonth from = firstElectionMonth(birth);
        YearMonth to = lastElectionMonth(birth);
        YearMonth yearStart = YearMonth.of(year, 1);
        YearMonth yearEnd = YearMonth.of(year, lastMonth);
        YearMonth inFrom = from.isAfter(yearStart) ? from : yearStart;
        YearMonth inTo = to.isBefore(yearEnd) ? to : yearEnd;
        YearMonth beforeTo = to.isBefore(yearStart) ? to : yearStart.minusMonths(1);
        Arbitrary<YearMonth> any = monthsBetween(YearMonth.of(year - 7, 1), lastOfAny(year, lastMonth));
        Arbitrary<YearMonth> inTheYear = inFrom.isAfter(inTo) ? any : monthsBetween(inFrom, inTo);
        Arbitrary<YearMonth> before = from.isAfter(beforeTo) ? any : monthsBetween(from, beforeTo);
        return Arbitraries.frequencyOf(Tuple.of(3, inTheYear), Tuple.of(1, before), Tuple.of(1, any));
    }

    /** CPT30's first month: "the day after you turned 65"'s. */
    private static YearMonth firstElectionMonth(LocalDate birth) {
        return YearMonth.from(birth.plusYears(65).plusDays(1));
    }

    /** CPT30's last: "under 70", the day before the 70th birthday's month (Interpretation Act s. 30). */
    private static YearMonth lastElectionMonth(LocalDate birth) {
        return YearMonth.from(birth.plusYears(70).minusDays(1));
    }

    /** The CPT30 and retirement pension facts {@link #pay} draws. */
    private record CppElections(
            @Nullable YearMonth elected,
            @Nullable YearMonth revoked,
            @Nullable YearMonth firstPayment) {}

    /**
     * One with a retirement pension: from 60 to 71, its first payment in the year (s. 19(d)), to the month of death,
     * half the time with a birth date given and one time in twenty without (refused); from 65 to 71, an election to
     * stop three times in four: after a first payment in the year, from its month to the year's last within CPT30's
     * months (four times in five) or in any month ({@link #election}'s), else {@link #election}'s; one made before the
     * year revoked half the time (CPT30 Part D, s. 12(1.1)(c)), in a month after its year to the year's last within
     * CPT30's months (three times in four), or in any month from six years before to the year after
     * ({@link #lastOfAny}); from 65 to 71 with no election, a revocation one time in twenty, refused.
     */
    private static Arbitrary<CppElections> elections(
            PersonalTaxCase c, LocalDate birth, boolean birthGiven, int lastMonth) {
        boolean pensioner = c.cppBenefits().compareTo(c.cppDisabilityBenefits()) > 0;
        boolean electing = pensioner && c.age() >= 65 && c.age() <= 71;
        int year = c.year();
        Arbitrary<Optional<YearMonth>> firstPayment = pensioner && c.age() >= 60 && c.age() <= 71
                ? birthGiven
                        ? firstPayment(year, birth, lastMonth)
                        : optional(19, 1, between(1, lastMonth).map(m -> YearMonth.of(year, m)))
                : Arbitraries.just(Optional.empty());
        Arbitrary<YearMonth> anyRevocation = monthsBetween(YearMonth.of(year - 6, 1), lastOfAny(year, lastMonth));
        return firstPayment.flatMap(first -> {
            Arbitrary<Optional<YearMonth>> elected;
            if (!electing) {
                elected = Arbitraries.just(Optional.empty());
            } else if (first.isPresent()) {
                YearMonth from = firstElectionMonth(birth);
                YearMonth windowEnd = lastElectionMonth(birth);
                YearMonth start = first.get().isAfter(from) ? first.get() : from;
                YearMonth yearEnd = YearMonth.of(year, lastMonth);
                YearMonth end = windowEnd.isBefore(yearEnd) ? windowEnd : yearEnd;
                Arbitrary<YearMonth> any = election(year, birth, lastMonth);
                elected = optional(
                        1,
                        3,
                        start.isAfter(end)
                                ? any
                                : Arbitraries.frequencyOf(Tuple.of(4, monthsBetween(start, end)), Tuple.of(1, any)));
            } else {
                elected = optional(1, 3, election(year, birth, lastMonth));
            }
            return elected.flatMap(made -> {
                Arbitrary<Optional<YearMonth>> revoked;
                if (made.isEmpty()) {
                    revoked = electing ? optional(19, 1, anyRevocation) : Arbitraries.just(Optional.empty());
                } else if (made.get().getYear() < year) {
                    YearMonth from = YearMonth.of(made.get().getYear() + 1, 1);
                    YearMonth windowEnd = lastElectionMonth(birth);
                    YearMonth yearEnd = YearMonth.of(year, lastMonth);
                    YearMonth to = windowEnd.isBefore(yearEnd) ? windowEnd : yearEnd;
                    Arbitrary<YearMonth> valid = from.isAfter(to) ? anyRevocation : monthsBetween(from, to);
                    revoked = optional(1, 1, Arbitraries.frequencyOf(Tuple.of(3, valid), Tuple.of(1, anyRevocation)));
                } else {
                    revoked = Arbitraries.just(Optional.empty());
                }
                return revoked.map(r -> new CppElections(made.orElse(null), r.orElse(null), first.orElse(null)));
            });
        });
    }

    /**
     * A retirement pension's first payment in the year half the time, to {@code lastMonth}: from the month 60 is
     * reached in (the one after the birthday's, CPP Act s. 67(3.1)(a), s. 2(2)) 19 times in 20, before it (refused)
     * the 20th; where the year has no month from it, one before it a time in twenty.
     */
    private static Arbitrary<Optional<YearMonth>> firstPayment(int year, LocalDate birth, int lastMonth) {
        YearMonth earliest = YearMonth.from(birth.plusYears(60)).plusMonths(1);
        YearMonth yearStart = YearMonth.of(year, 1);
        YearMonth yearEnd = YearMonth.of(year, lastMonth);
        YearMonth from = earliest.isAfter(yearStart) ? earliest : yearStart;
        YearMonth beforeTo = earliest.minusMonths(1).isBefore(yearEnd) ? earliest.minusMonths(1) : yearEnd;
        boolean anyFrom = !from.isAfter(yearEnd);
        boolean anyBefore = !beforeTo.isBefore(yearStart);
        if (!anyFrom) {
            return optional(19, 1, monthsBetween(yearStart, beforeTo));
        }
        Arbitrary<YearMonth> payable = monthsBetween(from, yearEnd);
        return optional(
                1,
                1,
                anyBefore
                        ? Arbitraries.frequencyOf(
                                Tuple.of(19, payable), Tuple.of(1, monthsBetween(yearStart, beforeTo)))
                        : payable);
    }

    /** The last month an election or revocation is drawn in: the year after's last, or in a year of death its month. */
    private static YearMonth lastOfAny(int year, int lastMonth) {
        return lastMonth < 12 ? YearMonth.of(year, lastMonth) : YearMonth.of(year + 1, 12);
    }

    private static Arbitrary<YearMonth> monthsBetween(YearMonth first, YearMonth last) {
        return between(0, (int) first.until(last, java.time.temporal.ChronoUnit.MONTHS))
                .map(first::plusMonths);
    }

    /**
     * Half the time two not a couple, neither filing a final return, separated in the year: each one's income while
     * married and not separated given two times in three (the request's {@code netIncomesBeforeSeparation}, with the
     * RRSP premiums and OAS pension of the period a third of the time each), and the other, where it is, supporting
     * them half the time, the spouse amount on it (s. 118(1)(a) C.1) then claimed or declined. Drawn last,
     * so the period's OAS recovery is worked on each one's final return.
     */
    private static Arbitrary<Household> separatedInTheYear(Household h) {
        if (!(h instanceof Household.Pair(var first, var second)) || first.finalReturn() || second.finalReturn()) {
            return Arbitraries.just(h);
        }
        return Combinators.combine(
                        chance(1, 1),
                        optional(1, 2, separationIncome(first)),
                        optional(1, 2, separationIncome(second)),
                        spouseClaim(),
                        spouseClaim())
                .as((separated, firstIncome, secondIncome, firstClaim, secondClaim) -> {
                    if (!separated) {
                        return h;
                    }
                    var a = first.toBuilder()
                            .separationIncome(firstIncome.orElse(null))
                            .build();
                    var b = second.toBuilder()
                            .separationIncome(secondIncome.orElse(null))
                            .build();
                    return (Household) new Household.Pair(apart(a, b, firstClaim), apart(b, a, secondClaim));
                });
    }

    /**
     * Whether one supports the other ({@code empty}: not), and so their line 30300 claim, made or declined: the model
     * leaves no election open.
     */
    private static Arbitrary<Optional<Boolean>> spouseClaim() {
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(Optional.empty())),
                Tuple.of(1, Arbitraries.just(Optional.of(true))),
                Tuple.of(1, Arbitraries.just(Optional.of(false))));
    }

    /** The period's income, and its RRSP premiums and OAS pension out of the year's a third of the time each. */
    private static Arbitrary<PersonalTaxCase.SeparationIncome> separationIncome(PersonalTaxCase c) {
        Arbitrary<BigDecimal> rrsp = c.rrspDeduction().signum() > 0
                ? sometimes(3, partOf(c.rrspDeduction(), 100))
                : Arbitraries.just(BigDecimal.ZERO);
        Arbitrary<BigDecimal> oas = c.oasPension().signum() > 0
                ? sometimes(3, partOf(c.oasPension(), 100))
                : Arbitraries.just(BigDecimal.ZERO);
        return Combinators.combine(centsOrDollars(60_000), rrsp, oas).as(PersonalTaxCase.SeparationIncome::new);
    }

    /**
     * {@code c} separated in the year from {@code spouse}: a spouse in the year only where the spouse's income while
     * married is given (s. 118(1)(a) C.1, the request's only way to say so), living apart at the end of it.
     */
    private static PersonalTaxCase apart(PersonalTaxCase c, PersonalTaxCase spouse, Optional<Boolean> claim) {
        if (spouse.separationIncome() == null) {
            return c;
        }
        var apart = c.toBuilder()
                .separatedInYear(true)
                .noSpouseAtYearEnd(true)
                .spouseNetIncome(PersonalTaxModel.marriedPeriodSpouseIncome(spouse))
                .supportsSpouse(claim.isPresent());
        claim.ifPresent(apart::claimsSpouseAmount);
        return apart.build();
    }

    /**
     * A couple's T1 line 21000 of the year before, each one's a third of the time (the request's
     * {@code splitPensionDeductionLastYear}): the calculator's LEAST_TAX search weighs it, and with the year's split
     * given no line reads it (PersonalTaxCase). A quarter of the time the split is the request's SHARE_OF_THE_MAXIMUM
     * policy rather than the pensioner's T1032: the share fixes the amount (CoupleCase.split), so the model chooses
     * nothing; LEAST_TAX, which chooses, stays in ElectingPersonalTaxCalculatorTest.
     */
    private static Arbitrary<Household> withLastYearsSplit(Household h) {
        if (!(h instanceof Household.Couple(var couple))) {
            return Arbitraries.just(h);
        }
        return Combinators.combine(
                        sometimes(3, centsOrDollars(20_000)), sometimes(3, centsOrDollars(20_000)), chance(3, 1))
                .as((first, second, byPolicy) -> (Household) new Household.Couple(couple.withPeople(
                                couple.first().toBuilder()
                                        .splitPensionDeductionLastYear(first)
                                        .build(),
                                couple.second().toBuilder()
                                        .splitPensionDeductionLastYear(second)
                                        .build())
                        .withShareOfTheMaximum(byPolicy)));
    }

    /**
     * From 2028, a quarter of the time a stress case's inclusion rate from 2027 to the year ({@link #lawChange}), so
     * the balances carried in are at two rates where their loss years straddle it (s. 111(1.1)(a)'s C), before the
     * claims are drawn against them.
     */
    private static Arbitrary<Household> underALawChange(Household h) {
        int year = switch (h) {
            case Household.Single(var person) -> person.year();
            case Household.Couple(var couple) -> couple.first().year();
            case Household.Pair(var first, var second) -> first.year();
        };
        if (year < 2028) {
            return Arbitraries.just(h);
        }
        return lawChange(year)
                .map(change -> change.<Household>map(ch -> switch (h) {
                            case Household.Single(var person) -> new Household.Single(ch.applied(person));
                            case Household.Couple(var couple) ->
                                new Household.Couple(
                                        couple.withPeople(ch.applied(couple.first()), ch.applied(couple.second())));
                            case Household.Pair(var first, var second) ->
                                new Household.Pair(ch.applied(first), ch.applied(second));
                        })
                        .orElse(h));
    }

    /** One household in twenty {@link #minimumTaxForeignSingle}'s. */
    private static Arbitrary<Household> openHouseholds() {
        return Arbitraries.frequencyOf(
                Tuple.of(19, drawnHouseholds()),
                Tuple.of(1, minimumTaxForeignSingle().map(Household.Single::new)));
    }

    private static Arbitrary<Household> drawnHouseholds() {
        return Arbitraries.frequencyOf(
                Tuple.of(14, generalSingle().map(Household.Single::new)),
                Tuple.of(4, lowIncomeSingle().map(Household.Single::new)),
                Tuple.of(4, owedAtDeathSingle().map(Household.Single::new)),
                Tuple.of(5, giftsAtTheTotalSingle().map(Household.Single::new)),
                Tuple.of(4, lossYearSingle().map(Household.Single::new)),
                Tuple.of(4, foreignAndSplitSingle().map(Household.Single::new)),
                Tuple.of(4, medicalAndDisabilitySingle().map(Household.Single::new)),
                Tuple.of(14, generalCouple().map(Household.Couple::new)),
                Tuple.of(6, childCareCouple().map(Household.Couple::new)),
                Tuple.of(6, deathCouple().map(Household.Couple::new)),
                Tuple.of(4, lowIncomeCouple().map(Household.Couple::new)),
                Tuple.of(4, foreignSplitAndClaimsCouple().map(Household.Couple::new)),
                Tuple.of(6, partBClaimsAndMedicalCouple(false).map(Household.Couple::new)),
                Tuple.of(1, partBClaimsAndMedicalCouple(true).map(Household.Couple::new)),
                Tuple.of(4, notACouple()));
    }

    /**
     * Two filing together who aren't a couple (separated, or never joined), each alone: no dependant between them and
     * no gifts of the household (each one's gifts their own), the same year and prices.
     */
    private static Arbitrary<Household> notACouple() {
        return alone().flatMap(first -> alone().filter(second -> second.year() == first.year())
                .map(second -> (Household) new Household.Pair(
                        first,
                        second.toBuilder()
                                .inflation(first.inflation())
                                .inflationByYear(first.inflationByYear())
                                .wageInflation(first.wageInflation())
                                .wageInflationByYear(first.wageInflationByYear())
                                .build())));
    }

    /** A single return with no dependants, the household's gifts made its own. */
    private static Arbitrary<PersonalTaxCase> alone() {
        return Arbitraries.frequencyOf(Tuple.of(3, generalSingle()), Tuple.of(1, lowIncomeSingle()))
                .filter(c -> c.childAge() == null
                        && c.secondChildAge() == null
                        && c.adultDependantIncome() == null
                        && c.secondAdultDependantIncome() == null)
                .map(c -> {
                    var own = new TreeMap<Integer, BigDecimal>(c.ownGiftsCarriedForward());
                    c.donationsCarriedForward().forEach((year, amount) -> own.merge(year, amount, BigDecimal::add));
                    return c.toBuilder()
                            .ownGifts(c.ownGifts().add(c.donations()))
                            .ownGiftsCarriedForward(own)
                            .donations(BigDecimal.ZERO)
                            .donationsCarriedForward(Map.of())
                            .build();
                });
    }

    /** Single-person draw for single-return metamorphic properties. */
    static Arbitrary<PersonalTaxCase> singles() {
        return openSingles()
                .flatMap(c -> withExplicitClaims(new Household.Single(c))
                        .flatMap(PersonalTaxGenerators::withElections)
                        .map(h -> ((Household.Single) h).person()));
    }

    private static Arbitrary<PersonalTaxCase> openSingles() {
        return Arbitraries.frequencyOf(
                Tuple.of(14, generalSingle()),
                Tuple.of(4, lowIncomeSingle()),
                Tuple.of(4, owedAtDeathSingle()),
                Tuple.of(4, lossYearSingle()),
                Tuple.of(4, foreignAndSplitSingle()),
                Tuple.of(4, medicalAndDisabilitySingle()));
    }

    /**
     * A household's loss year (2027 on), one person three times in five, else a couple (a death in it a third of the
     * time: s. 111(2) for the one who dies), with none to three of the years before as last assessed (2025 on: the
     * years the calculator offers). Each preceding year is the same household that many years earlier: each person
     * their age less the years and their disability as in the loss year, the year's incomes, claims and pools drawn
     * for it (a claim given in part, in whole or left out, so s. 111(3)(b) is met in some and not others); a couple's
     * a death at times (refused for that person). Each person's T1A lines drawn afresh over the three years, past the
     * loss and to a year not filed at times (refused beside the preceding years). A quarter of the time a law change,
     * a single inclusion rate from a year in the loss year's span, applied to every year it reaches (s. 111(1.1)(a)'s
     * conversion). Where the first person carries a loss back and two or more years precede, half the time a line
     * 40427 claim the reassessment reaches beside two preceding years' refusals ({@link
     * #claimingTheReworkedCarryover}). Two times in five, a death in the year whose gifts go back to the year before
     * ({@link #giftCarryBacks}).
     * Drawn by {@code PersonalTaxComparisonTest.agreesOnPrecedingYears}.
     */
    static Arbitrary<LossCarryBackModel.Case> lossCarryBacks() {
        return Arbitraries.frequencyOf(Tuple.of(3, lossesCarriedBack()), Tuple.of(2, giftCarryBacks()));
    }

    private static Arbitrary<LossCarryBackModel.Case> lossesCarriedBack() {
        Arbitrary<LossCarryBackModel.Household> lossYears = Arbitraries.frequencyOf(
                        Tuple.of(3, lossYearSingle().map(c -> (Household) new Household.Single(c))),
                        Tuple.of(2, generalCouple().map(c -> (Household) new Household.Couple(c))),
                        Tuple.of(1, deathCouple().map(c -> (Household) new Household.Couple(c))))
                .flatMap(PersonalTaxGenerators::closed);
        return drawnCarryBacks(lossYears).flatMap(c -> {
            int nearest = nearestCarriedTo(c);
            if (nearest < 0 || c.precedingYears().size() < 2) {
                return Arbitraries.just(c);
            }
            return Arbitraries.frequencyOf(
                    Tuple.of(2, Arbitraries.just(c)),
                    Tuple.of(1, Arbitraries.just(claimingTheReworkedCarryover(c, nearest, true))),
                    Tuple.of(1, Arbitraries.just(claimingTheReworkedCarryover(c, nearest, false))));
        });
    }

    /**
     * A final return's gifts carried back to the year before (docs/model/personal-tax.md, Verification): a
     * death in the year, one person or a couple's, its T1A lines and preceding years drawn as {@link
     * #lossCarryBacks}'s; the year before given four times in five, a single's at times a couple's whose other died in
     * it ({@link #withYearBefore}); then the gifts and the claim ({@link #withGifts}).
     */
    static Arbitrary<LossCarryBackModel.Case> giftCarryBacks() {
        Arbitrary<LossCarryBackModel.Household> deaths = Arbitraries.frequencyOf(
                        Tuple.of(
                                2,
                                lossYearSingle()
                                        .filter(PersonalTaxCase::finalReturn)
                                        .map(c -> (Household) new Household.Single(c))),
                        Tuple.of(1, singleReturn(true, true, false, false).map(c ->
                                (Household) new Household.Single(c))),
                        Tuple.of(2, deathCouple().map(c -> (Household) new Household.Couple(c))))
                .flatMap(PersonalTaxGenerators::closed);
        return drawnCarryBacks(deaths)
                .flatMap(PersonalTaxGenerators::withYearBefore)
                .flatMap(PersonalTaxGenerators::withGifts);
    }

    /**
     * The case with the year before given four times in five where it isn't; a single's, a time in four, a couple's
     * whose other died in it (their final return's claims as assessed), the person as in the year of death a year
     * younger.
     */
    private static Arbitrary<LossCarryBackModel.Case> withYearBefore(LossCarryBackModel.Case c) {
        var lossYear = c.lossYear();
        var change = Optional.ofNullable(c.lawChange());
        Arbitrary<LossCarryBackModel.Household> drawn = precedingYear(lossYear, 1);
        if (lossYear.couple() == null) {
            var person = lossYear.people().getFirst();
            Arbitrary<LossCarryBackModel.Household> widowed = coupleReturn(
                            false, true, false, false, taxYearIn(lossYear.year() - 1))
                    .filter(cc -> cc.death() != null && !cc.firstDies() && cc.survivorDeath() == null)
                    .map(cc -> (Household) new Household.Couple(cc.withPeople(
                            cc.first().toBuilder()
                                    .age(person.age() - 1)
                                    .disability(person.disability())
                                    .diesNextYear(false)
                                    .nonCapitalLossCarriedBack(List.of())
                                    .netCapitalLossCarriedBack(List.of())
                                    .build(),
                            cc.second().toBuilder()
                                    .nonCapitalLossCarriedBack(List.of())
                                    .netCapitalLossCarriedBack(List.of())
                                    .build())))
                    .flatMap(PersonalTaxGenerators::closed)
                    .flatMap(h -> yearBeforeOwnClaims(h, lossYear));
            drawn = Arbitraries.frequencyOf(Tuple.of(3, drawn), Tuple.of(1, widowed));
        }
        Arbitrary<LossCarryBackModel.Household> applied =
                drawn.map(py -> change.map(ch -> applied(py, ch)).orElse(py));
        var others = c.precedingYears().stream()
                .filter(py -> py.year() != lossYear.year() - 1)
                .toList();
        Arbitrary<LossCarryBackModel.Case> given = applied.map(py -> {
            var years = new ArrayList<>(others);
            years.add(py);
            return c.toBuilder().precedingYears(years).build();
        });
        if (LossCarryBackModel.precedingYear(c, 0) != null) {
            return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(c)), Tuple.of(1, given));
        }
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(c)), Tuple.of(4, given));
    }

    /**
     * The year of death's gifts and the year before's claim of them: each person dying in the year their own gifts of
     * the year from nil to two and a half times the final return's income, at times the household's gifts raised and
     * a share of them (or all, or a cent past) theirs; a time in three, gains on gifted securities in the year of death
     * (an s. 127.51 minimum amount, so the carryover it deducts is cut) and in the year before (minimum tax binding).
     * Then {@code giftsClaimedInYearBefore}: below the claim as assessed, at it, between it and what the year before's
     * tax can use, at that, at the limit, past the limit, past the pool, or left out; on a person not dying or with no
     * year before at times (refused), and {@code giftsMadeByThem} on a person not dying.
     */
    private static Arbitrary<LossCarryBackModel.Case> withGifts(LossCarryBackModel.Case c) {
        Arbitrary<LossCarryBackModel.Case> shaped = Arbitraries.just(c);
        for (int i = 0; i < c.lossYear().people().size(); i++) {
            int person = i;
            shaped = shaped.flatMap(x -> giftsOfTheYear(x, person));
        }
        for (int i = 0; i < c.lossYear().people().size(); i++) {
            int person = i;
            shaped = shaped.flatMap(x -> giftsClaimDrawn(x, person));
        }
        return shaped.flatMap(x -> {
            Arbitrary<LossCarryBackModel.Case> claimed = Arbitraries.just(x);
            for (int i = 0; i < x.lossYear().people().size(); i++) {
                int person = i;
                claimed = claimed.flatMap(y -> claimInTheYearBefore(y, person));
            }
            return claimed;
        });
    }

    /**
     * Person {@code i}'s line 34000 in the year of death, drawn where the gifts {@link #giftsOfTheYear} gives the
     * household leave it out (the model chooses nothing: docs/testing.md, A calculator, complete, (11)): as {@link
     * #giftsClaim} draws it, of their own gifts and the household's, a couple's less what the other's drawn claim takes
     * of the household's past their own.
     */
    private static Arbitrary<LossCarryBackModel.Case> giftsClaimDrawn(LossCarryBackModel.Case c, int i) {
        var people = c.lossYear().people();
        var facts = people.get(i);
        var finalClaims = facts.finalReturnClaims();
        if (facts.giftsClaim() != null || (finalClaims != null && finalClaims.giftsClaimed() != null)) {
            return Arbitraries.just(c);
        }
        BigDecimal pool = PersonalTaxModel.ownAvailableGifts(facts);
        for (int j = 0; j < people.size(); j++) {
            var other = people.get(j);
            pool = pool.add(PersonalTaxModel.poolAvailableGifts(other));
            BigDecimal claim = other.giftsClaim();
            if (j != i && claim != null) {
                pool = pool.subtract(claim.subtract(PersonalTaxModel.ownAvailableGifts(other))
                        .max(BigDecimal.ZERO));
            }
        }
        if (pool.signum() <= 0) {
            // The other's claim takes all there is: theirs nil, given, so no election is left open.
            return Arbitraries.just(withPerson(
                    c, i, facts.toBuilder().giftsClaim(BigDecimal.ZERO).build()));
        }
        BigDecimal limit = FederalTaxModel.giftsLimit(c.lossYear().returns().get(i));
        return giftsClaim(pool, limit, 40)
                .map(claim -> withPerson(
                        c, i, facts.toBuilder().giftsClaim(claim.orElse(null)).build()));
    }

    /** Person {@code i}'s gifts of the year of death and the gains that bring in minimum tax, as {@link #withGifts}. */
    private static Arbitrary<LossCarryBackModel.Case> giftsOfTheYear(LossCarryBackModel.Case c, int i) {
        var lossYear = c.lossYear();
        var r = lossYear.returns().get(i);
        var facts = lossYear.people().get(i);
        if (r.dateOfDeath() == null) {
            return Arbitraries.frequencyOf(
                    Tuple.of(39, Arbitraries.just(c)),
                    Tuple.of(
                            1,
                            centsOrDollars(5_000)
                                    .map(made -> withPerson(
                                            c,
                                            i,
                                            facts.toBuilder()
                                                    .giftsMadeByThem(made.add(CENT))
                                                    .build()))));
        }
        BigDecimal income = PersonalTaxModel.netIncome(r).max(BigDecimal.ZERO).add(BigDecimal.valueOf(1_000));
        int holder = lossYear.people().size() > 1
                        && lossYear.people().get(1 - i).donations().signum() > 0
                ? 1 - i
                : i;
        Arbitrary<BigDecimal> own = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(facts.ownGifts())),
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(
                        4,
                        between(1, 250)
                                .map(pct -> income.multiply(BigDecimal.valueOf(pct, 2))
                                        .setScale(2, RoundingMode.DOWN))));
        Arbitrary<BigDecimal> raised = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(
                        1,
                        between(1, 150)
                                .map(pct -> income.multiply(BigDecimal.valueOf(pct, 2))
                                        .setScale(2, RoundingMode.DOWN))));
        Arbitrary<BigDecimal> gifted = sometimes(3, centsUpTo(BigDecimal.valueOf(2_000_000)));
        Arbitrary<BigDecimal> giftedBefore = sometimes(3, centsUpTo(BigDecimal.valueOf(2_000_000)));
        // Their graduated rate estate's gifts (s. 118.1(1) "total charitable gifts" (c)(i)(C)), up to one and a half
        // times the income.
        Arbitrary<BigDecimal> estate = sometimes(
                3,
                between(1, 150)
                        .map(pct -> income.multiply(BigDecimal.valueOf(pct, 2)).setScale(2, RoundingMode.DOWN)));
        return Combinators.combine(own, raised, gifted, giftedBefore, between(0, 40), estate)
                .as((ownGifts, more, gains, gainsBefore, share, estateGifts) -> {
                    var people = new ArrayList<>(lossYear.people());
                    var holding = people.get(holder);
                    people.set(
                            holder,
                            holding.toBuilder()
                                    .donations(holding.donations().add(more))
                                    .build());
                    // What the others haven't said they made: a pooled gift is one person's (s. 118.1(1) "total
                    // charitable gifts" (c)(i)(B), "by the individual").
                    BigDecimal donations = BigDecimal.ZERO;
                    for (int j = 0; j < people.size(); j++) {
                        donations = donations.add(people.get(j).donations());
                        if (j != i) {
                            donations = donations.subtract(people.get(j).giftsMadeByThem());
                        }
                    }
                    donations = donations.max(BigDecimal.ZERO);
                    // Of the household's gifts, theirs: none, a share, all, or (one in forty-one) a cent past them.
                    BigDecimal made = share == 0
                            ? donations.add(CENT)
                            : share <= 10
                                    ? BigDecimal.ZERO
                                    : share <= 20
                                            ? donations
                                            : donations
                                                    .multiply(BigDecimal.valueOf(share - 20L, 2))
                                                    .setScale(2, RoundingMode.DOWN);
                    var deceased = people.get(i);
                    people.set(
                            i,
                            deceased.toBuilder()
                                    .ownGifts(ownGifts)
                                    .estateGifts(estateGifts)
                                    .giftsMadeByThem(made)
                                    .giftedSecuritiesCapitalGains(deceased.giftedSecuritiesCapitalGains()
                                            .add(gains))
                                    .build());
                    var years = new ArrayList<LossCarryBackModel.Household>();
                    for (var py : c.precedingYears()) {
                        if (py.year() == lossYear.year() - 1 && i < py.people().size()) {
                            var before = new ArrayList<>(py.people());
                            var p = before.get(i);
                            before.set(
                                    i,
                                    p.toBuilder()
                                            .giftedSecuritiesCapitalGains(p.giftedSecuritiesCapitalGains()
                                                    .add(gainsBefore))
                                            .build());
                            years.add(withPeople(py, before));
                        } else {
                            years.add(py);
                        }
                    }
                    return c.toBuilder()
                            .lossYear(withPeople(lossYear, people))
                            .precedingYears(years)
                            .build();
                });
    }

    /** Person {@code i}'s {@code giftsClaimedInYearBefore}, as {@link #withGifts} draws it. */
    private static Arbitrary<LossCarryBackModel.Case> claimInTheYearBefore(LossCarryBackModel.Case c, int i) {
        var facts = c.lossYear().people().get(i);
        boolean dies = c.lossYear().returns().get(i).dateOfDeath() != null;
        BigDecimal assessed = GiftCarryBackModel.claimedAsAssessed(c, i);
        BigDecimal pool = GiftCarryBackModel.mayClaim(c, i);
        BigDecimal limit = GiftCarryBackModel.limitOfTheYearBefore(c, i);
        BigDecimal usable = GiftCarryBackModel.usedByTheYearBefore(c, i);
        Arbitrary<Optional<BigDecimal>> claim;
        var yearBefore = LossCarryBackModel.precedingYear(c, 0);
        if (dies
                && yearBefore != null
                && i < yearBefore.people().size()
                && yearBefore.returns().get(i).dateOfDeath() != null) {
            // A drawn household whose person died the year before too (as LossCarryBackModel's T1A draws have at
            // times): a claim drawn at times, refused.
            claim = optional(3, 1, centsOrDollars(10_000));
        } else if (!dies) {
            claim = optional(39, 1, centsOrDollars(10_000));
        } else if (assessed == null || pool == null || limit == null || usable == null) {
            claim = optional(3, 1, centsOrDollars(10_000));
        } else {
            BigDecimal used = usable.max(assessed).min(pool.max(assessed));
            Arbitrary<BigDecimal> drawn = Arbitraries.frequencyOf(
                    Tuple.of(3, Arbitraries.just(assessed)),
                    Tuple.of(6, partOf(used.subtract(assessed), 100).map(assessed::add)),
                    Tuple.of(6, Arbitraries.just(used)),
                    Tuple.of(2, Arbitraries.just(limit.min(pool).max(assessed))),
                    Tuple.of(
                            2,
                            pool.compareTo(limit) > 0
                                    ? partOf(pool.subtract(limit), 100).map(limit::add)
                                    : Arbitraries.just(pool.max(assessed))),
                    Tuple.of(1, Arbitraries.just(assessed.subtract(CENT).max(BigDecimal.ZERO))),
                    Tuple.of(1, Arbitraries.just(pool.add(CENT))));
            claim = Arbitraries.frequencyOf(
                    Tuple.of(1, Arbitraries.just(Optional.empty())), Tuple.of(6, drawn.map(Optional::of)));
        }
        return claim.map(given -> given.isEmpty()
                ? c
                : withPerson(
                        c,
                        i,
                        facts.toBuilder().giftsClaimedInYearBefore(given.get()).build()));
    }

    private static LossCarryBackModel.Case withPerson(LossCarryBackModel.Case c, int i, PersonalTaxCase person) {
        var people = new ArrayList<>(c.lossYear().people());
        people.set(i, person);
        return c.toBuilder().lossYear(withPeople(c.lossYear(), people)).build();
    }

    /** The nearest preceding year (its offset) the first person carries a loss to, or -1. */
    private static int nearestCarriedTo(LossCarryBackModel.Case c) {
        var first = c.lossYear().people().getFirst();
        for (int offset = 0; offset < 3; offset++) {
            if (LossCarryBackModel.precedingYear(c, offset) != null
                    && (lineAt(first.nonCapitalLossCarriedBack(), offset).signum() > 0
                            || lineAt(first.netCapitalLossCarriedBack(), offset).signum() > 0)) {
                return offset;
            }
        }
        return -1;
    }

    /**
     * The case with a line 40427 claim the reassessment reaches beside two preceding years' refusals (docs/testing.md,
     * Reference models: a total held to a limit counts only the claims no other rule refuses): the nearest year the
     * first person carries to ({@code nearest}) deducting as much of $50,000 of additional tax of the year before it
     * as it can (claim left out, so the carry-back leaves more undeducted) and claiming a cent past its non-capital
     * losses, the loss year carrying that year's in too; another preceding year a T3 slip's qualifying pension income
     * a cent past its other income (each refused, the year's own); and the loss year's claim the carryover the
     * preceding years leave reworked with those read as none ({@code reworked}, past the one given wherever the
     * reassessment leaves more), else with them as given (past the first where they leave more).
     */
    private static LossCarryBackModel.Case claimingTheReworkedCarryover(
            LossCarryBackModel.Case c, int nearest, boolean reworked) {
        var first = c.lossYear().people().getFirst();
        int arising = c.lossYear().year() - nearest - 2;
        var preceding = new ArrayList<LossCarryBackModel.Household>();
        boolean slipped = false;
        for (int j = 0; j < c.precedingYears().size(); j++) {
            var py = c.precedingYears().get(j);
            var people = new ArrayList<>(py.people());
            var given = people.getFirst();
            var p = given.toBuilder();
            if (py.year() == arising + 1) {
                var carryovers = new java.util.TreeMap<>(given.minimumTaxCarryovers());
                carryovers.merge(arising, new BigDecimal("50000.00"), BigDecimal::add);
                p.minimumTaxCarryovers(carryovers)
                        .minimumTaxCarryoverClaim(null)
                        .nonCapitalLossesClaim(PersonalTaxModel.nonCapitalLossesAvailable(given)
                                .add(CENT));
            } else if (!slipped) {
                slipped = true;
                var slips = new ArrayList<>(people.getFirst().t3Slips());
                slips.add(PersonalTaxCase.T3Slip.builder()
                        .otherIncome(new BigDecimal("1000.00"))
                        .qualifyingPensionIncome(new BigDecimal("1000.01"))
                        .build());
                p.t3Slips(slips);
            }
            people.set(0, p.build());
            preceding.add(withPeople(py, people));
        }
        var carryovers = new java.util.TreeMap<>(first.minimumTaxCarryovers());
        carryovers.merge(arising, new BigDecimal("1000.00"), BigDecimal::add);
        var lossYearPeople = new ArrayList<>(c.lossYear().people());
        lossYearPeople.set(0, first.toBuilder().minimumTaxCarryovers(carryovers).build());
        var aimed = c.toBuilder()
                .lossYear(withPeople(c.lossYear(), lossYearPeople))
                .precedingYears(preceding)
                .build();
        BigDecimal pool = (reworked
                        ? LossCarryBackModel.lossYearPools(aimed)
                        : LossCarryBackModel.lossYearRefiled(aimed))
                .people()
                .getFirst()
                .minimumTaxCarryover();
        lossYearPeople.set(
                0,
                lossYearPeople.getFirst().toBuilder()
                        .minimumTaxCarryoverClaim(pool)
                        .build());
        return aimed.toBuilder()
                .lossYear(withPeople(aimed.lossYear(), lossYearPeople))
                .build();
    }

    private static BigDecimal lineAt(List<BigDecimal> lines, int offset) {
        return offset < lines.size() ? lines.get(offset) : BigDecimal.ZERO;
    }

    private static Arbitrary<LossCarryBackModel.Case> drawnCarryBacks(
            Arbitrary<LossCarryBackModel.Household> lossYears) {
        return lossYears.filter(h -> h.year() >= 2027).flatMap(lossYear -> {
            // Back to 2025, the first year the reference files store.
            int maxBack = Math.min(3, lossYear.year() - 2025);
            return Combinators.combine(all(maxBack, k -> chance(1, 1)), lawChange(lossYear.year()))
                    .flatAs((filed, change) -> {
                        var years = new ArrayList<Integer>();
                        for (int k = 0; k < maxBack; k++) {
                            if (filed.get(k)) {
                                years.add(k + 1);
                            }
                        }
                        var returns = lossYear.returns();
                        return Combinators.combine(
                                        all(years.size(), i -> precedingYear(lossYear, years.get(i))),
                                        all(
                                                returns.size(),
                                                i -> carriedBackTo(
                                                        LossCarryBackModel.nonCapitalLoss(returns.get(i)), filed)),
                                        all(
                                                returns.size(),
                                                i -> carriedBackTo(
                                                        LossCarryBackModel.netCapitalLoss(returns.get(i)), filed)))
                                .as((preceding, nonCapital, netCapital) -> {
                                    var people = new ArrayList<PersonalTaxCase>();
                                    for (int i = 0; i < lossYear.people().size(); i++) {
                                        var person = lossYear.people().get(i);
                                        // The year's own claim given beside T1A's lines: left out, the room it
                                        // took when the lines were drawn (the model chooses nothing).
                                        BigDecimal own = person.netCapitalLossForYearClaimed();
                                        people.add(person.toBuilder()
                                                .netCapitalLossForYearClaimed(
                                                        own == null && PersonalTaxModel.dyingYear(returns.get(i))
                                                                ? PersonalTaxModel.netCapitalLossForYearDeducted(
                                                                        returns.get(i))
                                                                : own)
                                                .nonCapitalLossCarriedBack(nonCapital.get(i))
                                                .netCapitalLossCarriedBack(netCapital.get(i))
                                                .build());
                                    }
                                    var withLines = withPeople(lossYear, people);
                                    return LossCarryBackModel.Case.builder()
                                            .lossYear(change.map(ch -> applied(withLines, ch))
                                                    .orElse(withLines))
                                            .precedingYears(preceding.stream()
                                                    .map(py -> change.map(ch -> applied(py, ch))
                                                            .orElse(py))
                                                    .toList())
                                            .lawChange(change.orElse(null))
                                            .build();
                                });
                    });
        });
    }

    /**
     * A quarter of the time, an inclusion rate (60%, 2/3 written 0.6667, or 75%) from 2027 to the loss year, half of
     * those with a 50% lower-rate tier up to $50,000 or $250,000.
     */
    private static Arbitrary<Optional<LossCarryBackModel.InclusionChange>> lawChange(int lossYear) {
        Arbitrary<BigDecimal> threshold = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Arbitraries.just(new BigDecimal("50000"))),
                Tuple.of(1, Arbitraries.just(new BigDecimal("250000"))));
        Arbitrary<Optional<LossCarryBackModel.InclusionChange>> change = Combinators.combine(
                        between(2027, lossYear), Arbitraries.of("0.6", "0.6667", "0.75"), threshold)
                .as((from, rate, upTo) -> Optional.of(
                        upTo.signum() > 0
                                ? new LossCarryBackModel.InclusionChange(
                                        from, new BigDecimal(rate), upTo, new BigDecimal("0.5"))
                                : new LossCarryBackModel.InclusionChange(from, new BigDecimal(rate))));
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(Optional.empty())), Tuple.of(1, change));
    }

    private static LossCarryBackModel.Household applied(
            LossCarryBackModel.Household h, LossCarryBackModel.InclusionChange change) {
        return withPeople(h, h.people().stream().map(change::applied).toList());
    }

    /**
     * The net capital losses carried in as balances of loss years (T4037 ch. 5): the total drawn split over one to
     * three of the six years before, from 2001 (one-half since: Scope), the shares from {@code split}; one draw in
     * fifty a balance of a year the request refuses (the year itself, four after it, or 1995's, not one-half).
     */
    private static Map<Integer, BigDecimal> balances(int year, BigDecimal total, LossYears split) {
        var balances = new java.util.TreeMap<Integer, BigDecimal>();
        if (total.signum() == 0) {
            return balances;
        }
        var years = split.yearsBack().stream()
                .map(back -> year - back)
                .filter(y -> y >= 2001)
                .distinct()
                .toList();
        if (years.isEmpty()) {
            years = List.of(year - 1);
        }
        BigDecimal left = total;
        for (int i = 0; i < years.size() - 1; i++) {
            BigDecimal share = total.multiply(BigDecimal.valueOf(split.percent().get(i)))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN)
                    .min(left);
            if (share.signum() > 0) {
                balances.put(years.get(i), share);
                left = left.subtract(share);
            }
        }
        if (left.signum() > 0) {
            balances.merge(years.getLast(), left, BigDecimal::add);
        }
        if (split.refusedYear() != 0) {
            int refused = split.refusedYear() == 1 ? year : split.refusedYear() == 2 ? year + 4 : 1995;
            balances.put(refused, CENT);
        }
        if (split.pre1986Year() != 0) {
            BigDecimal share = balances.getOrDefault(years.getLast(), BigDecimal.ZERO)
                    .multiply(BigDecimal.valueOf(split.pre1986Percent()))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
            if (share.signum() > 0) {
                balances.merge(years.getLast(), share.negate(), BigDecimal::add);
                balances.values().removeIf(b -> b.signum() == 0);
                balances.merge(split.pre1986Year(), share, BigDecimal::add);
            }
        }
        return balances;
    }

    /**
     * The pre-1986 capital loss balance (s. 111(8)): a share of the balances of the loss years before 1986, at most
     * them (C to E.1 taking it down); one draw in fifty with balances a cent past them, refused
     * (Pre1986BalanceWithinItsLosses).
     */
    private static BigDecimal pre1986Balance(Map<Integer, BigDecimal> balances, LossYears split) {
        BigDecimal pre1986 = balances.entrySet().stream()
                .filter(e -> e.getKey() < 1986)
                .map(Map.Entry::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (split.pre1986Refused() && !balances.isEmpty()) {
            return pre1986.add(CENT);
        }
        return pre1986.multiply(BigDecimal.valueOf(split.pre1986BalancePercent()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
    }

    /**
     * How a drawn total splits over loss years: the years back (one in ten a later year's, a loss carried back, so a
     * claim in the year of death or the year before may reach it past the year's own, s. 111(3)(b)(ii)), each share's
     * percent, and a refused year's kind; a
     * share of the last year's balance moved to a loss year before 1986 (1972 to 1985, the law's half), and the
     * pre-1986 balance's percent of those years' balances, or past them.
     */
    private record LossYears(
            List<Integer> yearsBack,
            List<Integer> percent,
            int refusedYear,
            int pre1986Year,
            int pre1986Percent,
            int pre1986BalancePercent,
            boolean pre1986Refused,
            NonCapitalYears nonCapital) {}

    /**
     * The non-capital losses' loss years (s. 111(1)(a)): each code years before the year (one to six, seven to
     * nineteen, exactly twenty, its last year, and twenty-one, expired), a later year's (a loss carried back, -1 to
     * -3), or a year itself past 1000 (2005, ten years and expired; 2003, before either Act's period); the shares of
     * the total between them; and one draw in fifty a cent at the year itself or four after it, refused.
     */
    private record NonCapitalYears(List<Integer> codes, List<Integer> percent, int refused) {}

    private static Arbitrary<NonCapitalYears> nonCapitalYears() {
        Arbitrary<Integer> code = Arbitraries.frequencyOf(
                Tuple.of(6, between(1, 6)),
                Tuple.of(2, between(7, 19)),
                Tuple.of(3, Arbitraries.just(20)),
                Tuple.of(2, Arbitraries.just(21)),
                Tuple.of(1, between(-3, -1)),
                Tuple.of(1, Arbitraries.just(2005)),
                Tuple.of(1, Arbitraries.just(2003)));
        return Combinators.combine(
                        code.list().ofMinSize(1).ofMaxSize(3),
                        between(1, 99).list().ofSize(2),
                        Arbitraries.frequencyOf(
                                Tuple.of(48, Arbitraries.just(0)),
                                Tuple.of(1, Arbitraries.just(1)),
                                Tuple.of(1, Arbitraries.just(2))))
                .as(NonCapitalYears::new);
    }

    /** The non-capital losses drawn split between their loss years, none nil. */
    private static Map<Integer, BigDecimal> nonCapitalBalances(int year, BigDecimal total, NonCapitalYears split) {
        var balances = new TreeMap<Integer, BigDecimal>();
        if (total.signum() > 0) {
            var years = split.codes().stream()
                    .map(code -> code >= 1000 ? code : year - code)
                    .distinct()
                    .toList();
            BigDecimal left = total;
            for (int i = 0; i < years.size() - 1; i++) {
                BigDecimal share = total.multiply(
                                BigDecimal.valueOf(split.percent().get(i)))
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN)
                        .min(left);
                if (share.signum() > 0) {
                    balances.put(years.get(i), share);
                    left = left.subtract(share);
                }
            }
            if (left.signum() > 0) {
                balances.merge(years.getLast(), left, BigDecimal::add);
            }
        }
        if (split.refused() != 0) {
            balances.put(split.refused() == 1 ? year : year + 4, CENT);
        }
        return balances;
    }

    private static Arbitrary<LossYears> lossYears() {
        return Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(9, between(1, 6)), Tuple.of(1, between(-3, -1)))
                                .list()
                                .ofMinSize(1)
                                .ofMaxSize(3),
                        between(1, 99).list().ofSize(2),
                        Arbitraries.frequencyOf(
                                Tuple.of(147, Arbitraries.just(0)),
                                Tuple.of(1, Arbitraries.just(1)),
                                Tuple.of(1, Arbitraries.just(2)),
                                Tuple.of(1, Arbitraries.just(3))),
                        Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(1972, 1985))),
                        between(1, 100),
                        Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(100)), Tuple.of(3, between(0, 100))),
                        Arbitraries.frequencyOf(
                                Tuple.of(49, Arbitraries.just(false)), Tuple.of(1, Arbitraries.just(true))),
                        nonCapitalYears())
                .as(LossYears::new);
    }

    private static LossCarryBackModel.Household withPeople(
            LossCarryBackModel.Household h, List<PersonalTaxCase> people) {
        var couple = h.couple();
        return couple == null
                ? LossCarryBackModel.Household.of(people.getFirst())
                : LossCarryBackModel.Household.of(couple.withPeople(people.get(0), people.get(1)));
    }

    /**
     * The household {@code back} years before the loss year, as last assessed: a return of that year (a couple's a
     * death at times), each person {@code back} years younger with the loss year's disability, no T1A lines and no
     * death the next year set (the model sets it, s. 111(2)).
     */
    private static Arbitrary<LossCarryBackModel.Household> precedingYear(
            LossCarryBackModel.Household lossYear, int back) {
        int year = lossYear.year() - back;
        Arbitrary<Household> drawn = lossYear.couple() == null
                ? singleReturn(false, false, false, false, taxYearIn(year))
                        .map(c -> (Household) new Household.Single(c))
                : Arbitraries.frequencyOf(
                                Tuple.of(4, coupleReturn(false, false, false, false, taxYearIn(year))),
                                Tuple.of(1, coupleReturn(false, true, false, false, taxYearIn(year))))
                        .map(c -> (Household) new Household.Couple(c));
        return drawn.map(h -> {
                    BiFunction<PersonalTaxCase, Integer, PersonalTaxCase> same = (p, i) -> p.toBuilder()
                            .age(lossYear.people().get(i).age() - back)
                            .disability(lossYear.people().get(i).disability())
                            .diesNextYear(false)
                            .nonCapitalLossCarriedBack(List.of())
                            .netCapitalLossCarriedBack(List.of())
                            .build();
                    return switch (h) {
                        case Household.Single(var person) -> (Household) new Household.Single(same.apply(person, 0));
                        case Household.Couple(var couple) ->
                            new Household.Couple(
                                    couple.withPeople(same.apply(couple.first(), 0), same.apply(couple.second(), 1)));
                        case Household.Pair pair -> throw new IllegalArgumentException("no pair carries back");
                    };
                })
                .flatMap(PersonalTaxGenerators::closed)
                .flatMap(h -> back == 1 ? yearBeforeOwnClaims(h, lossYear) : Arbitraries.just(h));
    }

    /**
     * The year before a death in the loss year (s. 111(2)): each dying person's own net capital loss claimed there,
     * drawn as on the return of the year before a death, never left out (T1A's lines may reach it).
     */
    private static Arbitrary<LossCarryBackModel.Household> yearBeforeOwnClaims(
            LossCarryBackModel.Household h, LossCarryBackModel.Household lossYear) {
        var returns = h.returns();
        var dying = lossYear.returns();
        return all(h.people().size(), i -> {
                    boolean dies = i < dying.size() && dying.get(i).dateOfDeath() != null;
                    return dies
                            ? ownClaim(
                                    returns.get(i).toBuilder()
                                            .diesNextYear(true)
                                            .build(),
                                    false)
                            : Arbitraries.just(Optional.<BigDecimal>empty());
                })
                .map(claims -> {
                    var people = new ArrayList<PersonalTaxCase>();
                    for (int i = 0; i < h.people().size(); i++) {
                        people.add(h.people().get(i).toBuilder()
                                .netCapitalLossForYearClaimed(claims.get(i).orElse(null))
                                .build());
                    }
                    return withPeople(h, people);
                });
    }

    /** The household with every election drawn (the model chooses none), as the loss-carry-back case's year. */
    private static Arbitrary<LossCarryBackModel.Household> closed(Household h) {
        return withExplicitClaims(h)
                .flatMap(PersonalTaxGenerators::withElections)
                .map(drawn -> switch (drawn) {
                    case Household.Single(var person) -> LossCarryBackModel.Household.of(person);
                    case Household.Couple(var couple) -> LossCarryBackModel.Household.of(couple);
                    case Household.Pair pair -> throw new IllegalArgumentException("no pair carries back");
                });
    }

    /**
     * T1A's three lines: four times in five within the loss, spread over the years filed ({@code filed}, the first
     * previous year's first); else as {@link #carrybackLines} draws them, past the loss or to a year not filed at
     * times.
     */
    private static Arbitrary<List<BigDecimal>> carriedBackTo(BigDecimal loss, List<Boolean> filed) {
        Arbitrary<List<BigDecimal>> within = partOf(loss, 100)
                .flatMap(total -> split(total, 3))
                .map(parts -> {
                    var lines = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                    var onFiled = new ArrayList<Integer>();
                    for (int k = 0; k < filed.size(); k++) {
                        if (filed.get(k)) {
                            onFiled.add(k);
                        }
                    }
                    for (int k = 0; k < 3 && !onFiled.isEmpty(); k++) {
                        int to = onFiled.get(k % onFiled.size());
                        lines.set(to, lines.get(to).add(parts.get(k)));
                    }
                    return List.copyOf(lines);
                });
        return Arbitraries.frequencyOf(Tuple.of(4, within), Tuple.of(1, carrybackLines(loss)));
    }

    private record TaxYear(
            int year,
            BigDecimal inflation,
            Map<Integer, BigDecimal> inflationByYear,
            @Nullable BigDecimal wageInflation) {}

    /**
     * The year {@code year} as drawn: a published year before 2026 (its amounts and rates stored, no inflation to
     * draw) for a loss carried back to it, else {@link #taxYears}'s for it.
     */
    private static Arbitrary<TaxYear> taxYearIn(int year) {
        return year < 2026
                ? INFLATIONS.map(inflation -> new TaxYear(year, inflation, Map.of(), null))
                : taxYears().filter(ty -> ty.year() == year);
    }

    private static Arbitrary<TaxYear> taxYears() {
        return Combinators.combine(YEARS, INFLATIONS, chance(2, 1), chance(1, 1), INFLATIONS)
                .flatAs((year, inflation, customRates, divergentWages, wageRate) -> {
                    BigDecimal wages =
                            year >= 2028 && divergentWages && wageRate.compareTo(inflation) != 0 ? wageRate : null;
                    if (year <= 2026 || !customRates) {
                        return Arbitraries.just(new TaxYear(year, inflation, Map.of(), wages));
                    }
                    int count = year - 2026;
                    return all(count, i -> optional(1, 1, YEAR_RATES)).map(rates -> {
                        var byYear = new TreeMap<Integer, BigDecimal>();
                        for (int i = 0; i < count; i++) {
                            int y = 2027 + i;
                            rates.get(i).ifPresent(r -> byYear.put(y, r));
                        }
                        return new TaxYear(year, inflation, byYear, wages);
                    });
                });
    }

    private static Arbitrary<BigDecimal> centsOrDollars(int maxDollars) {
        return Arbitraries.frequencyOf(
                Tuple.of(3, centsUpTo(BigDecimal.valueOf(maxDollars))),
                Tuple.of(1, between(0, maxDollars).map(d -> BigDecimal.valueOf(d * 100L, 2))));
    }

    private static Arbitrary<BigDecimal> twoThirds(int maxDollars) {
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(2, centsOrDollars(maxDollars)));
    }

    private record Employment(
            BigDecimal income,
            BigDecimal expenses,
            BigDecimal commissionExpenses,
            BigDecimal baseCpp,
            BigDecimal enhancedCpp,
            BigDecimal ei) {}

    /**
     * The employment and its s. 8(1) expenses: within the income, at it, a cent past it and past it by more (a loss
     * from the source, s. 5(2)), and, with no income, expenses alone.
     */
    private static Arbitrary<Employment> employments(Arbitrary<BigDecimal> incomes, boolean allowExpenses) {
        return incomes.flatMap(income -> {
            if (income.signum() == 0) {
                Arbitrary<BigDecimal> expensesAlone =
                        allowExpenses ? sometimes(10, centsOrDollars(40_000)) : Arbitraries.just(BigDecimal.ZERO);
                return expensesAlone.map(expenses -> new Employment(
                        BigDecimal.ZERO, expenses, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            }
            Arbitrary<BigDecimal> expensesArb = allowExpenses
                    ? sometimes(
                            5,
                            Arbitraries.frequencyOf(
                                    Tuple.of(4, centsOrDollars(20_000).map(e -> e.min(income))),
                                    Tuple.of(1, Arbitraries.just(income)),
                                    Tuple.of(1, Arbitraries.just(income.add(CENT))),
                                    Tuple.of(4, centsOrDollars(80_000).map(income::add))))
                    : Arbitraries.just(BigDecimal.ZERO);
            return Combinators.combine(
                            expensesArb,
                            between(0, 3),
                            centsOrDollars(20_000),
                            centsOrDollars(BASE_CPP_BELOW_MAXIMUM),
                            centsOrDollars(ENHANCED_CPP_BELOW_MAXIMUM),
                            centsOrDollars(EI_BELOW_MAXIMUM))
                    .as((expenses, commKind, commAmt, baseCpp, enhancedCpp, ei) -> {
                        BigDecimal commission = expenses.signum() == 0
                                ? BigDecimal.ZERO
                                : switch (commKind) {
                                    case 0, 1 -> BigDecimal.ZERO;
                                    case 2 -> expenses;
                                    default -> commAmt.min(expenses);
                                };
                        return new Employment(income, expenses, commission, baseCpp, enhancedCpp, ei);
                    });
        });
    }

    private record InvestmentIncomes(
            BigDecimal interest,
            BigDecimal foreignIncome,
            BigDecimal foreignTaxPaid,
            BigDecimal eligibleDividends,
            BigDecimal nonEligibleDividends,
            BigDecimal splitEligibleDividends,
            BigDecimal splitNonEligibleDividends,
            BigDecimal splitOtherIncome,
            List<PersonalTaxCase.T5Slip> t5Slips,
            List<PersonalTaxCase.T3Slip> t3Slips) {}

    private static Arbitrary<PersonalTaxCase.T5Slip> t5Slip() {
        return Combinators.combine(
                        sometimes(2, centsOrDollars(20_000)),
                        sometimes(3, centsOrDollars(20_000)),
                        sometimes(3, centsOrDollars(25_000)),
                        sometimes(2, centsOrDollars(30_000)),
                        sometimes(2, centsOrDollars(30_000)))
                .flatAs((interest, foreignInc, capGainsDiv, elig, nonElig) -> {
                    Arbitrary<BigDecimal> foreignTaxArb =
                            foreignInc.signum() == 0 ? Arbitraries.just(BigDecimal.ZERO) : partOf(foreignInc, 35);
                    return foreignTaxArb.map(foreignTax -> PersonalTaxCase.T5Slip.builder()
                            .interest(interest)
                            .foreignIncome(foreignInc)
                            .foreignTaxPaid(foreignTax)
                            .capitalGainsDividends(capGainsDiv)
                            .eligibleDividends(elig)
                            .nonEligibleDividends(nonElig)
                            .build());
                });
    }

    private static Arbitrary<PersonalTaxCase.T3Slip> t3Slip() {
        return Combinators.combine(
                        sometimes(2, centsOrDollars(25_000)),
                        sometimes(3, centsOrDollars(20_000)),
                        sometimes(2, centsOrDollars(20_000)),
                        sometimes(2, centsOrDollars(30_000)),
                        sometimes(2, centsOrDollars(30_000)))
                .flatAs((capGains, foreignInc, other, elig, nonElig) -> {
                    Arbitrary<BigDecimal> pensionArb = other.signum() == 0
                            ? Arbitraries.frequencyOf(
                                    Tuple.of(39, Arbitraries.just(BigDecimal.ZERO)),
                                    Tuple.of(1, Arbitraries.just(CENT)))
                            : Arbitraries.frequencyOf(
                                    Tuple.of(20, Arbitraries.just(BigDecimal.ZERO)),
                                    Tuple.of(10, partOf(other, 100)),
                                    Tuple.of(8, Arbitraries.just(other)),
                                    Tuple.of(1, Arbitraries.just(other.add(CENT))));
                    Arbitrary<BigDecimal> foreignTaxArb =
                            foreignInc.signum() == 0 ? Arbitraries.just(BigDecimal.ZERO) : partOf(foreignInc, 35);
                    return Combinators.combine(pensionArb, foreignTaxArb)
                            .as((pension, foreignTax) -> PersonalTaxCase.T3Slip.builder()
                                    .capitalGains(capGains)
                                    .foreignNonBusinessIncome(foreignInc)
                                    .foreignNonBusinessIncomeTaxPaid(foreignTax)
                                    .otherIncome(other)
                                    .qualifyingPensionIncome(pension)
                                    .eligibleDividends(elig)
                                    .nonEligibleDividends(nonElig)
                                    .build());
                });
    }

    private static Arbitrary<InvestmentIncomes> investmentIncomes(boolean forceForeignOrSplit) {
        Arbitrary<BigDecimal> interestArb = forceForeignOrSplit ? centsOrDollars(50_000) : twoThirds(50_000);
        return interestArb.flatMap(interest -> {
            Arbitrary<BigDecimal> foreignIncomeArb = interest.signum() == 0
                    ? Arbitraries.just(BigDecimal.ZERO)
                    : forceForeignOrSplit ? partOf(interest, 100) : sometimes(4, partOf(interest, 100));
            return foreignIncomeArb.flatMap(foreignIncome -> {
                Arbitrary<BigDecimal> foreignTaxArb =
                        foreignIncome.signum() == 0 ? Arbitraries.just(BigDecimal.ZERO) : partOf(foreignIncome, 30);
                int splitEligOneIn = forceForeignOrSplit ? 3 : 8;
                int splitNonEligOneIn = forceForeignOrSplit ? 3 : 6;
                int splitOtherOneIn = forceForeignOrSplit ? 4 : 8;
                Arbitrary<List<PersonalTaxCase.T5Slip>> t5Arb = Arbitraries.frequencyOf(
                        Tuple.of(3, Arbitraries.just(List.of())),
                        Tuple.of(1, t5Slip().map(List::of)),
                        Tuple.of(1, Combinators.combine(t5Slip(), t5Slip()).as(List::of)));
                Arbitrary<List<PersonalTaxCase.T3Slip>> t3Arb = Arbitraries.frequencyOf(
                        Tuple.of(3, Arbitraries.just(List.of())),
                        Tuple.of(1, t3Slip().map(List::of)),
                        Tuple.of(1, Combinators.combine(t3Slip(), t3Slip()).as(List::of)));
                return Combinators.combine(
                                foreignTaxArb,
                                twoThirds(150_000),
                                twoThirds(150_000),
                                sometimes(splitEligOneIn, centsOrDollars(30_000)),
                                sometimes(splitNonEligOneIn, centsOrDollars(40_000)),
                                sometimes(splitOtherOneIn, centsOrDollars(20_000)),
                                t5Arb,
                                t3Arb)
                        .as((foreignTax, elig, nonElig, splitElig, splitNonElig, splitOther, t5s, t3s) -> {
                            boolean hasSlips = !t5s.isEmpty() || !t3s.isEmpty();
                            return new InvestmentIncomes(
                                    interest,
                                    foreignIncome,
                                    foreignTax,
                                    hasSlips ? BigDecimal.ZERO : elig,
                                    hasSlips ? BigDecimal.ZERO : nonElig,
                                    splitElig,
                                    splitNonElig,
                                    splitOther,
                                    t5s,
                                    t3s);
                        });
            });
        });
    }

    private record OtherIncomesAndLosses(
            BigDecimal pensionIncome,
            BigDecimal rrifPayments,
            BigDecimal oasPension,
            BigDecimal cppBenefits,
            BigDecimal cppDisabilityBenefits,
            BigDecimal rrspIncome,
            BigDecimal netFederalSupplements,
            BigDecimal otherIncome,
            BigDecimal rentalIncome,
            BigDecimal capitalGains,
            BigDecimal giftedSecuritiesCapitalGains,
            BigDecimal rrspDeduction,
            BigDecimal carryingCharges,
            BigDecimal foreignCarryingCharges,
            BigDecimal shareholderLoanRepaid,
            BigDecimal nonCapitalLosses,
            BigDecimal netCapitalLosses) {}

    private static Arbitrary<OtherIncomesAndLosses> otherIncomesAndLosses(boolean lossHeavy) {
        Arbitrary<BigDecimal> rentalArb = lossHeavy
                ? centsOrDollars(80_000).map(BigDecimal::negate)
                : Arbitraries.frequencyOf(
                        Tuple.of(4, Arbitraries.just(BigDecimal.ZERO)),
                        Tuple.of(1, centsOrDollars(40_000)),
                        Tuple.of(1, centsOrDollars(20_000).map(BigDecimal::negate)));
        Arbitrary<BigDecimal> gainsArb = lossHeavy
                ? Arbitraries.frequencyOf(
                        Tuple.of(2, centsOrDollars(60_000).map(BigDecimal::negate)),
                        Tuple.of(1, centsOrDollars(100_000)))
                : Arbitraries.frequencyOf(
                        Tuple.of(3, Arbitraries.just(BigDecimal.ZERO)),
                        Tuple.of(2, centsOrDollars(50_000).map(BigDecimal::negate)),
                        Tuple.of(4, centsOrDollars(200_000)));
        int lossPoolOneIn = lossHeavy ? 2 : 5;
        return Combinators.combine(
                        twoThirds(100_000),
                        sometimes(4, centsOrDollars(40_000)),
                        sometimes(3, centsOrDollars(10_000)),
                        sometimes(3, centsOrDollars(18_000)),
                        sometimes(5, centsOrDollars(30_000)),
                        sometimes(6, centsOrDollars(12_000)),
                        sometimes(4, centsOrDollars(30_000)),
                        rentalArb)
                .flatAs((pension, rrif, oas, cpp, rrspInc, supplements, other, rental) -> {
                    Arbitrary<BigDecimal> cppDisArb = cpp.signum() == 0
                            ? Arbitraries.just(BigDecimal.ZERO)
                            : Arbitraries.frequencyOf(
                                    Tuple.of(4, Arbitraries.just(BigDecimal.ZERO)),
                                    Tuple.of(2, partOf(cpp, 100)),
                                    Tuple.of(1, Arbitraries.just(cpp)));
                    return Combinators.combine(
                                    cppDisArb,
                                    gainsArb,
                                    sometimes(4, centsOrDollars(200_000)),
                                    twoThirds(35_000),
                                    sometimes(4, centsOrDollars(15_000)),
                                    sometimes(6, centsOrDollars(20_000)),
                                    sometimes(lossPoolOneIn, centsOrDollars(60_000)),
                                    sometimes(lossPoolOneIn, centsOrDollars(40_000)))
                            .flatAs((cppDis, gains, giftedGains, rrspDed, carrying, shLoan, nonCapLoss, netCapLoss) -> {
                                Arbitrary<BigDecimal> foreignCarryingArb = carrying.signum() == 0
                                        ? Arbitraries.just(BigDecimal.ZERO)
                                        : sometimes(2, partOf(carrying, 100));
                                return foreignCarryingArb.map(foreignCarrying -> new OtherIncomesAndLosses(
                                        pension,
                                        rrif,
                                        oas,
                                        cpp,
                                        cppDis,
                                        rrspInc,
                                        supplements,
                                        other,
                                        rental,
                                        gains,
                                        giftedGains,
                                        rrspDed,
                                        carrying,
                                        foreignCarrying,
                                        shLoan,
                                        nonCapLoss,
                                        netCapLoss));
                            });
                });
    }

    /** {@code basicAdvances}, {@code supplementAdvances}: RC210 boxes 10 and 11. */
    private record Step6AndInstalments(
            BigDecimal basicAdvances,
            BigDecimal supplementAdvances,
            BigDecimal incomeTaxDeducted,
            BigDecimal cppOverpayment,
            BigDecimal eiOverpayment,
            BigDecimal instalmentsPaid,
            PersonalTaxCase.InstalmentBases basesLastYear,
            PersonalTaxCase.InstalmentBases basesYearBefore,
            BigDecimal netTaxOwingLastYear,
            BigDecimal netTaxOwingYearBefore) {}

    /**
     * A year's instalment bases, one a tax: Part I's and the province's often, Part I.2's (a recovery tax) and Part
     * X.5's at times, so one tax's base falls to nil from one year to the next while another's rises; the province's
     * negative one time in six it is drawn (Taxation Act, 2007 s. 115(3): its s. 84 credits past its tax).
     */
    private static Arbitrary<PersonalTaxCase.InstalmentBases> instalmentBases() {
        Arbitrary<BigDecimal> provincial = Arbitraries.frequencyOf(
                Tuple.of(5, centsOrDollars(25_000)),
                Tuple.of(1, centsOrDollars(5_000).map(BigDecimal::negate)));
        return Combinators.combine(
                        sometimes(2, centsOrDollars(50_000)),
                        sometimes(3, centsOrDollars(10_000)),
                        sometimes(8, centsOrDollars(3_000)),
                        sometimes(2, provincial))
                .as(PersonalTaxCase.InstalmentBases::new);
    }

    private static Arbitrary<Step6AndInstalments> step6AndInstalments() {
        // s. 156.1(1)'s formula is never below nil (s. 257): the request refuses a negative one, a shape error.
        Arbitrary<BigDecimal> netOwing = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(3, centsOrDollars(20_000)));
        return Combinators.combine(
                        sometimes(4, centsOrDollars(2_000)),
                        sometimes(2, centsOrDollars(40_000)),
                        sometimes(6, centsOrDollars(1_000)),
                        sometimes(6, centsOrDollars(500)),
                        sometimes(4, centsOrDollars(20_000)),
                        instalmentBases(),
                        instalmentBases(),
                        netOwing)
                .flatAs((acwb, withheld, cppOver, eiOver, instPaid, payLast, payBefore, oweLast) -> Combinators.combine(
                                netOwing, sometimes(4, centsOrDollars(600)))
                        .as((oweBefore, supplementAdvances) -> new Step6AndInstalments(
                                acwb,
                                supplementAdvances,
                                withheld,
                                cppOver,
                                eiOver,
                                instPaid,
                                payLast,
                                payBefore,
                                oweLast,
                                oweBefore)));
    }

    /** Prior-year charitable gift carry-forwards (0 to 2 years within {@code year - 5 .. year - 1}). */
    private static Arbitrary<Map<Integer, BigDecimal>> priorYearDonations(int year) {
        return Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(Map.of())),
                Tuple.of(
                        1,
                        Combinators.combine(
                                        between(year - 5, year - 1),
                                        centsOrDollars(10_000).map(a -> a.max(CENT)),
                                        optional(
                                                2,
                                                1,
                                                Combinators.combine(
                                                                between(year - 5, year - 1),
                                                                centsOrDollars(10_000)
                                                                        .map(a -> a.max(CENT)))
                                                        .as(Tuple::of)))
                                .as((y1, a1, secondOpt) -> {
                                    var map = new TreeMap<Integer, BigDecimal>();
                                    map.put(y1, a1);
                                    secondOpt.ifPresent(t -> map.merge(t.get1(), t.get2(), BigDecimal::add));
                                    return Map.copyOf(map);
                                })));
    }

    private record CreditsAndCarryovers(
            boolean disability,
            BigDecimal adoptionExpenses,
            BigDecimal adoptionReimbursements,
            BigDecimal homeBuyersAmount,
            BigDecimal tuitionFees,
            BigDecimal tuitionCarriedForward,
            BigDecimal ontarioTuitionCarriedForward,
            BigDecimal tuitionDesignated,
            BigDecimal tuitionFromChild,
            BigDecimal minimumTaxCarryover,
            int minimumTaxCarryoverYearsBefore,
            BigDecimal disabilitySupportsDeduction,
            BigDecimal movingExpenses,
            boolean fullTimeStudentOver13Weeks) {}

    private static Arbitrary<CreditsAndCarryovers> creditsAndCarryovers(int minTaxOneIn, boolean lowIncome) {
        Arbitrary<BigDecimal> homeBuyers = Arbitraries.frequencyOf(
                Tuple.of(18, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Arbitraries.just(new BigDecimal("10000.00"))),
                Tuple.of(1, centsOrDollars(10_000)));
        return Combinators.combine(
                        chance(7, 1),
                        sometimes(10, centsOrDollars(30_000)),
                        sometimes(20, centsOrDollars(10_000)),
                        homeBuyers,
                        sometimes(8, centsOrDollars(20_000)),
                        sometimes(8, centsOrDollars(40_000)),
                        sometimes(8, centsOrDollars(40_000)),
                        sometimes(2, centsOrDollars(8_000)))
                .flatAs((disability, adoptExp, adoptReimb, home, tuition, tuitionCf, onTuitionCf, tuitionDes) ->
                        Combinators.combine(
                                        sometimes(10, centsOrDollars(8_000)),
                                        sometimes(minTaxOneIn, centsOrDollars(15_000)),
                                        between(1, 7),
                                        sometimes(6, centsOrDollars(15_000)),
                                        sometimes(6, centsOrDollars(15_000)),
                                        lowIncome ? chance(2, 1) : chance(6, 1))
                                .as((tuitionChild, minTax, yearsBefore, disabilitySupports, moving, studentOver13) ->
                                        new CreditsAndCarryovers(
                                                disability,
                                                adoptExp,
                                                adoptReimb,
                                                home,
                                                tuition,
                                                tuitionCf,
                                                onTuitionCf,
                                                tuitionDes,
                                                tuitionChild,
                                                minTax,
                                                yearsBefore,
                                                disabilitySupports,
                                                moving,
                                                studentOver13)));
    }

    private record SingleChildren(
            @Nullable Integer childAge,
            boolean childInfirm,
            boolean childDisabled,
            BigDecimal childNetIncome,
            PersonalTaxCase.@Nullable Relationship childRelationship,
            @Nullable Integer secondChildAge,
            boolean secondChildInfirm,
            boolean secondChildDisabled,
            BigDecimal secondChildNetIncome,
            BigDecimal childCareExpenses) {}

    private static Arbitrary<SingleChildren> singleChildren() {
        return Combinators.combine(
                        optional(3, 1, between(0, 17)),
                        chance(4, 1),
                        chance(5, 1),
                        sometimes(3, centsOrDollars(30_000)),
                        optional(11, 1, between(0, 17)),
                        chance(4, 1),
                        chance(5, 1),
                        sometimes(3, centsOrDollars(30_000)))
                .flatAs(
                        (childAgeOpt,
                                childInfirm,
                                childDis,
                                childIncome,
                                secondAgeOpt,
                                secondInfirm,
                                secondDis,
                                secondIncome) -> Combinators.combine(
                                        optional(3, 1, OTHER_RELATIONSHIPS), sometimes(3, centsOrDollars(20_000)))
                                .as((relOpt, care) -> {
                                    Integer childAge = childAgeOpt.orElse(null);
                                    Integer secondAge = secondAgeOpt.orElse(null);
                                    PersonalTaxCase.Relationship rel =
                                            childAge != null && secondAge == null ? relOpt.orElse(null) : null;
                                    boolean firstDisabled = childAge != null && childDis;
                                    boolean secondDisabled = secondAge != null && secondDis;
                                    // A grandchild's, a sibling's or a niece's too: s. 63(3) "eligible child" (b),
                                    // a child dependent on the person with income no more than s. 118(1.1)'s F.
                                    BigDecimal childCare = childAge != null
                                                    && (secondAge == null || (!firstDisabled && !secondDisabled))
                                            ? care
                                            : BigDecimal.ZERO;
                                    return new SingleChildren(
                                            childAge,
                                            childInfirm,
                                            firstDisabled,
                                            childIncome,
                                            rel,
                                            secondAge,
                                            secondInfirm,
                                            secondDisabled,
                                            secondIncome,
                                            childCare);
                                }));
    }

    private static Arbitrary<LocalDate> deathDateIn(int year) {
        Year y = Year.of(year);
        return Arbitraries.frequencyOf(
                Tuple.of(3, days(y, y.length())), Tuple.of(1, Arbitraries.just(LocalDate.of(year, 12, 31))));
    }

    /** A base person with all facts before dependent claims (s. 20(12), s. 126(1), s. 111, s. 118.1, T1A). */
    private static Arbitrary<PersonalTaxCase> basePerson(
            TaxYear ty,
            boolean allowExpenses,
            boolean forceForeignOrSplit,
            boolean lossHeavy,
            boolean lowIncome,
            int minTaxOneIn) {
        Arbitrary<Employment> empArb =
                employments(lowIncome ? centsOrDollars(45_000) : twoThirds(250_000), allowExpenses);
        Arbitrary<InvestmentIncomes> invArb = lowIncome
                ? Arbitraries.just(new InvestmentIncomes(
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        List.of(),
                        List.of()))
                : investmentIncomes(forceForeignOrSplit);
        Arbitrary<OtherIncomesAndLosses> otherArb = lowIncome
                ? Combinators.combine(
                                sometimes(3, centsOrDollars(10_000)),
                                sometimes(3, centsOrDollars(18_000)),
                                twoThirds(35_000),
                                sometimes(5, centsOrDollars(60_000)),
                                sometimes(5, centsOrDollars(40_000)))
                        .as((oas, cpp, rrsp, nonCap, netCap) -> new OtherIncomesAndLosses(
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                oas,
                                cpp,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                rrsp,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                nonCap,
                                netCap))
                : otherIncomesAndLosses(lossHeavy);
        return Combinators.combine(
                        // The ages s. 118(2) and s. 122.51(1)(b) turn on, more often: a death before the
                        // birthday ({@link #pay}) leaves 64 and 17.
                        Arbitraries.frequencyOf(Tuple.of(19, between(18, 95)), Tuple.of(1, Arbitraries.of(18, 65))),
                        empArb,
                        invArb,
                        otherArb,
                        creditsAndCarryovers(minTaxOneIn, lowIncome),
                        step6AndInstalments(),
                        lossYears(),
                        // A LIF's payments, with a RRIF's on T4RIF box 16: a pension at 65 (s. 118(7)).
                        sometimes(6, centsOrDollars(30_000)))
                .as((age, emp, inv, other, credits, step6, lossYears, lif) -> PersonalTaxCase.nothing()
                        .year(ty.year())
                        .inflation(ty.inflation())
                        .inflationByYear(ty.inflationByYear())
                        .wageInflation(ty.wageInflation())
                        .age(age)
                        .employmentIncome(emp.income())
                        .employmentExpenses(emp.expenses())
                        .commissionEmployeeExpenses(emp.commissionExpenses())
                        .baseCppContributions(emp.baseCpp())
                        .enhancedCppContributions(emp.enhancedCpp())
                        .eiPremiums(emp.ei())
                        .pensionIncome(other.pensionIncome())
                        .rrifPayments(other.rrifPayments().add(lif))
                        .oasPension(other.oasPension())
                        .cppBenefits(other.cppBenefits())
                        .cppDisabilityBenefits(other.cppDisabilityBenefits())
                        .rrspIncome(other.rrspIncome())
                        .netFederalSupplements(other.netFederalSupplements())
                        .otherIncome(other.otherIncome())
                        .rentalIncome(other.rentalIncome())
                        .nonCapitalLosses(
                                nonCapitalBalances(ty.year(), other.nonCapitalLosses(), lossYears.nonCapital()))
                        .netCapitalLosses(balances(ty.year(), other.netCapitalLosses(), lossYears))
                        .pre1986CapitalLossBalance(
                                pre1986Balance(balances(ty.year(), other.netCapitalLosses(), lossYears), lossYears))
                        .interest(inv.interest())
                        .foreignIncome(inv.foreignIncome())
                        .foreignTaxPaid(inv.foreignTaxPaid())
                        .eligibleDividends(inv.eligibleDividends())
                        .nonEligibleDividends(inv.nonEligibleDividends())
                        .splitEligibleDividends(inv.splitEligibleDividends())
                        .splitNonEligibleDividends(inv.splitNonEligibleDividends())
                        .splitOtherIncome(inv.splitOtherIncome())
                        .t5Slips(inv.t5Slips())
                        .t3Slips(inv.t3Slips())
                        .capitalGains(other.capitalGains())
                        .giftedSecuritiesCapitalGains(other.giftedSecuritiesCapitalGains())
                        .rrspDeduction(other.rrspDeduction())
                        .carryingCharges(other.carryingCharges())
                        .foreignCarryingCharges(other.foreignCarryingCharges())
                        .shareholderLoanRepaid(other.shareholderLoanRepaid())
                        .disability(credits.disability())
                        .disabilitySupportsDeduction(credits.disabilitySupportsDeduction())
                        .movingExpenses(credits.movingExpenses())
                        .fullTimeStudentOver13Weeks(credits.fullTimeStudentOver13Weeks())
                        .adoptionExpenses(credits.adoptionExpenses())
                        .adoptionReimbursements(credits.adoptionReimbursements())
                        .homeBuyersAmount(credits.homeBuyersAmount())
                        .tuitionFees(credits.tuitionFees())
                        .tuitionCarriedForward(credits.tuitionCarriedForward())
                        .ontarioTuitionCarriedForward(credits.ontarioTuitionCarriedForward())
                        .tuitionDesignated(credits.tuitionDesignated())
                        .tuitionFromChild(credits.tuitionFromChild())
                        .minimumTaxCarryovers(
                                credits.minimumTaxCarryover().signum() == 0
                                        ? Map.of()
                                        : Map.of(
                                                ty.year() - credits.minimumTaxCarryoverYearsBefore(),
                                                credits.minimumTaxCarryover()))
                        .basicAdvancedWorkersBenefit(step6.basicAdvances())
                        .advancedWorkersBenefitDisabilitySupplement(step6.supplementAdvances())
                        .incomeTaxDeducted(step6.incomeTaxDeducted())
                        .cppOverpayment(step6.cppOverpayment())
                        .eiOverpayment(step6.eiOverpayment())
                        .instalmentsPaid(step6.instalmentsPaid())
                        .instalmentBasesLastYear(step6.basesLastYear())
                        .instalmentBasesYearBefore(step6.basesYearBefore())
                        .netTaxOwingLastYear(step6.netTaxOwingLastYear())
                        .netTaxOwingYearBefore(step6.netTaxOwingYearBefore())
                        .build())
                .flatMap(PersonalTaxGenerators::withUsSocialSecurity)
                .flatMap(PersonalTaxGenerators::withFhsa);
    }

    /** One in six draws FHSA other income (line 12906) and/or FHSA deduction (line 20805). */
    private static Arbitrary<PersonalTaxCase> withFhsa(PersonalTaxCase c) {
        return Combinators.combine(sometimes(6, centsOrDollars(15_000)), sometimes(6, centsOrDollars(8_000)))
                .as((other, deduction) -> c.toBuilder()
                        .fhsaOtherIncome(other)
                        .fhsaDeduction(deduction)
                        .build());
    }

    /**
     * One in six receives U.S. social security benefits, half of them meeting s. 110(1)(h)'s conditions; one in
     * forty-eight states those conditions with no benefits (nothing to deduct). One in three with benefits pays a U.S.
     * state's tax on a portion of them (all of them one time in three, else a part), up to 10% of that portion.
     */
    private static Arbitrary<PersonalTaxCase> withUsSocialSecurity(PersonalTaxCase c) {
        return Combinators.combine(sometimes(6, centsOrDollars(45_000)), chance(1, 1), chance(7, 1))
                .as((benefits, receiving, notReceiving) -> c.toBuilder()
                        .usSocialSecurityBenefits(benefits)
                        .usSocialSecurityBenefitsSinceBefore1996(benefits.signum() > 0 ? receiving : notReceiving)
                        .build())
                .flatMap(withBenefits -> withBenefits.usSocialSecurityBenefits().signum() == 0
                        ? Arbitraries.just(withBenefits)
                        : stateTaxed(withBenefits.usSocialSecurityBenefits())
                                .flatMap(taxed -> sometimes(3, partOf(taxed, 10).map(t -> t.signum() > 0 ? t : CENT))
                                        .map(stateTax -> withBenefits.toBuilder()
                                                .usSocialSecurityStateTaxPaid(stateTax)
                                                .usSocialSecurityBenefitsStateTaxed(
                                                        stateTax.signum() > 0 ? taxed : BigDecimal.ZERO)
                                                .build())));
    }

    /** The portion of the benefits a state taxes: all of them one time in three, else a part, never nil. */
    private static Arbitrary<BigDecimal> stateTaxed(BigDecimal benefits) {
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(benefits)),
                Tuple.of(2, partOf(benefits, 100).map(p -> p.signum() > 0 ? p : benefits)));
    }

    /** A claim over [0, pool], occasionally a cent past {@code pool} (refused). */
    private static Arbitrary<BigDecimal> poolClaim(BigDecimal pool, int refuseOneIn) {
        if (pool.signum() == 0) {
            return Arbitraries.just(BigDecimal.ZERO);
        }
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(pool.add(CENT))), Tuple.of(refuseOneIn - 1, validPoolClaim(pool)));
    }

    private static Arbitrary<BigDecimal> validPoolClaim(BigDecimal pool) {
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Arbitraries.just(pool)),
                Tuple.of(2, partOf(pool, 100)));
    }

    private record ForeignClaims(
            BigDecimal deducted, @Nullable BigDecimal creditClaimed) {}

    private static Arbitrary<ForeignClaims> foreignTaxClaims(PersonalTaxCase c, int refuseOneIn) {
        BigDecimal tax = PersonalTaxModel.nonBusinessIncomeTax(c);
        if (tax.signum() == 0) {
            return Arbitraries.frequencyOf(
                    Tuple.of(refuseOneIn * 4 - 1, Arbitraries.just(new ForeignClaims(BigDecimal.ZERO, null))),
                    Tuple.of(1, Arbitraries.just(new ForeignClaims(CENT, null))));
        }
        Arbitrary<BigDecimal> validDeduction = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Arbitraries.just(tax)),
                Tuple.of(2, partOf(tax, 100)));
        Arbitrary<ForeignClaims> validPair = validDeduction.flatMap(deducted -> {
            BigDecimal lineOne = tax.subtract(deducted);
            Arbitrary<Optional<BigDecimal>> validCredit = Arbitraries.frequencyOf(
                    Tuple.of(2, Arbitraries.just(Optional.of(lineOne))),
                    Tuple.of(1, Arbitraries.just(Optional.empty())),
                    Tuple.of(5, partOf(lineOne, 100).map(Optional::of)));
            return Arbitraries.frequencyOf(
                    Tuple.of(1, Arbitraries.just(new ForeignClaims(deducted, lineOne.add(CENT)))),
                    Tuple.of(refuseOneIn * 2 - 1, validCredit.map(cr -> new ForeignClaims(deducted, cr.orElse(null)))));
        });
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(new ForeignClaims(tax.add(CENT), null))),
                Tuple.of(refuseOneIn * 2 - 1, validPair));
    }

    private static Arbitrary<Optional<BigDecimal>> giftsClaim(BigDecimal pool, BigDecimal limit, int refuseOneIn) {
        if (pool.signum() == 0) {
            return Arbitraries.frequencyOf(
                    Tuple.of(refuseOneIn * 2 - 1, Arbitraries.just(Optional.empty())),
                    Tuple.of(1, Arbitraries.just(Optional.of(CENT))));
        }
        BigDecimal capped = pool.min(limit);
        Arbitrary<BigDecimal> valid = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(2, Arbitraries.just(capped)),
                Tuple.of(1, Arbitraries.just(pool)),
                Tuple.of(3, partOf(capped, 100)));
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(Optional.of(pool.add(CENT)))),
                Tuple.of(refuseOneIn - 1, valid.map(Optional::of)));
    }

    private static Arbitrary<List<BigDecimal>> carrybackLines(BigDecimal loss) {
        Arbitrary<BigDecimal> totalArb = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, partOf(loss, 99)),
                Tuple.of(1, Arbitraries.just(loss)),
                Tuple.of(1, Arbitraries.just(loss.add(CENT))),
                Tuple.of(1, centsOrDollars(20_000).map(loss::add)));
        return totalArb.flatMap(total -> Arbitraries.frequencyOf(
                Tuple.of(1, between(0, 2).map(slot -> {
                    var one = new ArrayList<>(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
                    one.set(slot, total);
                    return List.copyOf(one);
                })),
                Tuple.of(1, split(total, 3))));
    }

    /**
     * A graduated rate estate's gifts (s. 118.1(1) "total charitable gifts" (c)(i)(C)): one time in four on a final
     * return or the year before, up to $40,000 (past the 100% limit at times); one in sixty on another (refused).
     */
    private static Arbitrary<BigDecimal> estateGifts(boolean claimable) {
        return claimable
                ? sometimes(4, centsOrDollars(40_000))
                : sometimes(60, centsOrDollars(5_000).map(a -> a.max(CENT)));
    }

    /** Attaches s. 20(12), s. 126(1), s. 111, s. 120.2, s. 118.1, s. 118(1)(a) and T1A claims to a single person. */
    private static Arbitrary<PersonalTaxCase> withSingleClaims(
            PersonalTaxCase drawn, boolean forceCarryback, int refuseOneIn) {
        return transferred(drawn).flatMap(c -> withSingleClaimsAfterTransfer(c, forceCarryback, refuseOneIn));
    }

    private static Arbitrary<PersonalTaxCase> withSingleClaimsAfterTransfer(
            PersonalTaxCase c, boolean forceCarryback, int refuseOneIn) {
        Arbitrary<Optional<Boolean>> spouseClaim = Arbitraries.frequencyOf(
                Tuple.of(38, Arbitraries.just(Optional.empty())),
                Tuple.of(1, Arbitraries.just(Optional.of(true))),
                Tuple.of(1, Arbitraries.just(Optional.of(false))));
        Arbitrary<Boolean> askCarryback =
                c.finalReturn() ? Arbitraries.just(false) : forceCarryback ? Arbitraries.just(true) : chance(2, 1);
        return Combinators.combine(
                        foreignTaxClaims(c, refuseOneIn),
                        poolClaim(PersonalTaxModel.netCapitalLossesLimit(c), refuseOneIn),
                        poolClaim(PersonalTaxModel.nonCapitalLossesAvailable(c), refuseOneIn),
                        poolClaim(c.minimumTaxCarryover(), refuseOneIn),
                        giftsClaim(PersonalTaxModel.totalAvailableGifts(c), FederalTaxModel.giftsLimit(c), refuseOneIn),
                        spouseClaim,
                        askCarryback)
                .flatAs((foreign, netCapClaim, nonCapClaim, minTaxClaim, gifts, spouse, carryback) -> {
                    var claimed = c.toBuilder()
                            .foreignTaxDeducted(foreign.deducted())
                            .foreignTaxCreditClaimed(foreign.creditClaimed())
                            .netCapitalLossesClaim(netCapClaim)
                            .nonCapitalLossesClaim(nonCapClaim)
                            .minimumTaxCarryoverClaim(minTaxClaim)
                            .giftsClaim(gifts.orElse(null))
                            .claimsSpouseAmount(spouse.orElse(null))
                            .build();
                    return withOwnClaimAndLines(claimed, carryback);
                });
    }

    /** Attaches per-person claims (foreign tax, losses, minimum tax carryover, T1A) for a member of a couple. */
    private static Arbitrary<PersonalTaxCase> withCouplePersonClaims(
            PersonalTaxCase drawn, boolean dies, int refuseOneIn) {
        return transferred(drawn).flatMap(c -> withCouplePersonClaimsAfterTransfer(c, dies, refuseOneIn));
    }

    private static Arbitrary<PersonalTaxCase> withCouplePersonClaimsAfterTransfer(
            PersonalTaxCase c, boolean dies, int refuseOneIn) {
        Arbitrary<Boolean> askCarryback = dies ? Arbitraries.just(false) : chance(3, 1);
        return Combinators.combine(
                        foreignTaxClaims(c, refuseOneIn),
                        poolClaim(PersonalTaxModel.netCapitalLossesLimit(c), refuseOneIn),
                        poolClaim(PersonalTaxModel.nonCapitalLossesAvailable(c), refuseOneIn),
                        poolClaim(c.minimumTaxCarryover(), refuseOneIn),
                        askCarryback)
                .flatAs((foreign, netCapClaim, nonCapClaim, minTaxClaim, carryback) -> {
                    var claimed = c.toBuilder()
                            .foreignTaxDeducted(foreign.deducted())
                            .foreignTaxCreditClaimed(foreign.creditClaimed())
                            .netCapitalLossesClaim(netCapClaim)
                            .nonCapitalLossesClaim(nonCapClaim)
                            .minimumTaxCarryoverClaim(minTaxClaim)
                            .build();
                    return withOwnClaimAndLines(claimed, carryback);
                });
    }

    /**
     * The graduated rate estate's capital losses transferred to the last year (s. 164(6)(c)): a final return's one time
     * in three, up to $120,000 (beside gains at times larger than the deceased's own losses, so both of (f)'s caps
     * bind); another's one time in sixty, refused. Its terminal loss transferred (s. 164(6)(d)) likewise, a final
     * return's one time in four, up to $60,000, of a class with no income on the return, and apart one time in four,
     * up to $60,000 or the rents and a part more, of the rental property's class; another return's either one time in
     * sixty, refused. With either, a third of the time an RRSP deduction (Subdivision e, s. 60(i)) of up to 120% of the
     * total income, so s. 3(c) falls short of what the loss's source and the others' incomes would make of it. With a
     * terminal loss of a source with no income, one time in three, line 23200's other parts beside it on the one
     * return: split income (s. 20(1)(ww)), a shareholder's loan repaid (s. 20(1)(j)) and foreign interest taxed at 20%
     * (s. 20(11)'s 5 points past 15%), each at least the amount drawn.
     */
    private static Arbitrary<PersonalTaxCase> transferred(PersonalTaxCase c) {
        Arbitrary<BigDecimal> amount = c.finalReturn()
                ? sometimes(3, centsOrDollars(120_000))
                : sometimes(60, centsOrDollars(5_000).map(a -> a.max(CENT)));
        Arbitrary<BigDecimal> terminal = c.finalReturn()
                ? sometimes(4, centsOrDollars(60_000))
                : sometimes(60, centsOrDollars(5_000).map(a -> a.max(CENT)));
        BigDecimal rents = c.rentalIncome().max(BigDecimal.ZERO);
        Arbitrary<BigDecimal> rental = c.finalReturn()
                ? sometimes(4, Arbitraries.oneOf(centsOrDollars(60_000), partOf(rents, 150), Arbitraries.just(rents)))
                : sometimes(60, centsOrDollars(5_000).map(a -> a.max(CENT)));
        BigDecimal income = PersonalTaxModel.totalIncome(c).max(BigDecimal.ZERO);
        Arbitrary<BigDecimal> subdivisionE = sometimes(3, partOf(income, 120));
        Arbitrary<Optional<BigDecimal>> line23200 =
                optional(2, 1, centsOrDollars(8_000).map(x -> x.max(CENT)));
        return Combinators.combine(amount, terminal, rental, subdivisionE, line23200)
                .as((a, t, r, rrsp, parts) -> {
                    var b = c.toBuilder()
                            .capitalLossesTransferred(a)
                            .terminalLossTransferred(t)
                            .rentalTerminalLossTransferred(r);
                    if (t.signum() > 0 && c.finalReturn() && parts.isPresent()) {
                        BigDecimal x = parts.get();
                        BigDecimal foreign = c.foreignIncome().add(x);
                        b.splitOtherIncome(c.splitOtherIncome().max(x))
                                .shareholderLoanRepaid(c.shareholderLoanRepaid().max(x))
                                .interest(c.interest().add(x))
                                .foreignIncome(foreign)
                                .foreignTaxPaid(c.foreignTaxPaid()
                                        .max(foreign.multiply(new BigDecimal("0.20"))
                                                .setScale(2, RoundingMode.HALF_UP)));
                    }
                    if (t.add(r).signum() > 0 && c.finalReturn()) {
                        b.rrspDeduction(c.rrspDeduction().add(rrsp));
                    }
                    return b.build();
                });
    }

    /**
     * The year's own net capital loss claimed (s. 111(2)) and, where asked, T1A's lines, drawn within the caps (s.
     * 164(6)(f)) at times past them: in the year of death and the year before, nil, a part, the room the balances
     * carried in leave, the whole loss and a cent past it, and left out only where no T1A line is drawn (the engine's
     * choice then the room); on another, one time in sixty a positive claim, refused.
     */
    private static Arbitrary<PersonalTaxCase> withOwnClaimAndLines(PersonalTaxCase claimed, boolean carryback) {
        return ownClaim(claimed, !carryback).flatMap(own -> {
            var owned = claimed.toBuilder()
                    .netCapitalLossForYearClaimed(own.orElse(null))
                    .build();
            if (!carryback) {
                return Arbitraries.just(owned);
            }
            return Combinators.combine(
                            carrybackLines(LossCarryBackModel.nonCapitalLoss(owned)),
                            carrybackLines(LossCarryBackModel.netCapitalLoss(owned)))
                    .as((nonCapBack, netCapBack) -> owned.toBuilder()
                            .nonCapitalLossCarriedBack(nonCapBack)
                            .netCapitalLossCarriedBack(netCapBack)
                            .build());
        });
    }

    private static Arbitrary<Optional<BigDecimal>> ownClaim(PersonalTaxCase c, boolean leftOut) {
        if (!(c.finalReturn() || c.diesNextYear())) {
            return Arbitraries.frequencyOf(
                    Tuple.of(59, Arbitraries.just(Optional.empty())),
                    Tuple.of(1, centsOrDollars(5_000).map(a -> Optional.of(a.max(CENT)))));
        }
        BigDecimal loss = PersonalTaxModel.netCapitalLoss(c);
        var choices = new ArrayList<Tuple.Tuple2<Integer, Arbitrary<Optional<BigDecimal>>>>();
        if (leftOut) {
            choices.add(Tuple.of(2, Arbitraries.just(Optional.empty())));
        }
        choices.add(Tuple.of(2, Arbitraries.just(Optional.of(BigDecimal.ZERO))));
        if (loss.signum() == 0) {
            choices.add(Tuple.of(1, Arbitraries.just(Optional.of(CENT))));
        } else {
            BigDecimal room = PersonalTaxModel.netCapitalLossForYearDeducted(
                    c.toBuilder().netCapitalLossForYearClaimed(null).build());
            choices.add(Tuple.of(2, partOf(loss, 99).map(Optional::of)));
            choices.add(Tuple.of(2, Arbitraries.just(Optional.of(room))));
            choices.add(Tuple.of(2, Arbitraries.just(Optional.of(loss))));
            choices.add(Tuple.of(1, Arbitraries.just(Optional.of(loss.add(CENT)))));
        }
        return Arbitraries.frequencyOf(choices.toArray(Tuple.Tuple2[]::new));
    }

    private static Arbitrary<PersonalTaxCase> singleReturn(
            boolean forceDeathOwed, boolean forceLossYear, boolean forceForeignOrSplit, boolean lowIncome) {
        return singleReturn(forceDeathOwed, forceLossYear, forceForeignOrSplit, lowIncome, taxYears());
    }

    private static Arbitrary<PersonalTaxCase> singleReturn(
            boolean forceDeathOwed,
            boolean forceLossYear,
            boolean forceForeignOrSplit,
            boolean lowIncome,
            Arbitrary<TaxYear> years) {
        return singleReturn(forceDeathOwed, forceLossYear, forceForeignOrSplit, lowIncome, years, null);
    }

    private static Arbitrary<PersonalTaxCase> singleReturn(
            boolean forceDeathOwed,
            boolean forceLossYear,
            boolean forceForeignOrSplit,
            boolean lowIncome,
            Arbitrary<TaxYear> years,
            java.util.function.@Nullable Function<PersonalTaxCase, Arbitrary<PersonalTaxCase>> shaped) {
        return years.flatMap(ty -> {
            Arbitrary<Boolean> finalArb = forceDeathOwed ? Arbitraries.just(true) : chance(9, 1);
            return finalArb.flatMap(finalReturn -> {
                Arbitrary<Optional<LocalDate>> deathArb =
                        finalReturn ? deathDateIn(ty.year()).map(Optional::of) : Arbitraries.just(Optional.empty());
                Arbitrary<BigDecimal> owedArb = !finalReturn
                        ? Arbitraries.just(BigDecimal.ZERO)
                        : forceDeathOwed
                                ? centsOrDollars(30_000).map(a -> a.max(BigDecimal.ONE))
                                : sometimes(2, centsOrDollars(30_000));
                int minTaxOneIn = forceLossYear ? 2 : 3;
                Arbitrary<Boolean> diesNextArb = finalReturn ? Arbitraries.just(false) : chance(7, 1);
                return Combinators.combine(
                                basePerson(
                                        ty, !finalReturn, forceForeignOrSplit, forceLossYear, lowIncome, minTaxOneIn),
                                singleChildren(),
                                deathArb,
                                owedArb,
                                diesNextArb,
                                sometimes(4, centsOrDollars(20_000)),
                                sometimes(6, centsOrDollars(15_000)),
                                priorYearDonations(ty.year()))
                        .flatAs((person, children, death, owed, diesNext, donations, medical, donationsCf) ->
                                Combinators.combine(
                                                sometimes(6, centsOrDollars(10_000)),
                                                priorYearDonations(ty.year()),
                                                estateGifts(finalReturn || diesNext))
                                        .flatAs((ownGifts, ownGiftsCf, estateGifts) -> {
                                            var full = person.toBuilder()
                                                    .estateGifts(estateGifts)
                                                    .finalReturn(finalReturn)
                                                    .diesNextYear(diesNext)
                                                    .dateOfDeath(death.orElse(null))
                                                    .employmentOwedAtDeath(owed)
                                                    .childAge(children.childAge())
                                                    .childInfirm(children.childInfirm())
                                                    .childDisabled(children.childDisabled())
                                                    .childNetIncome(children.childNetIncome())
                                                    .childRelationship(children.childRelationship())
                                                    .secondChildAge(children.secondChildAge())
                                                    .secondChildInfirm(children.secondChildInfirm())
                                                    .secondChildDisabled(children.secondChildDisabled())
                                                    .secondChildNetIncome(children.secondChildNetIncome())
                                                    .childCareExpenses(children.childCareExpenses())
                                                    .donations(donations)
                                                    .donationsCarriedForward(donationsCf)
                                                    .ownGifts(ownGifts)
                                                    .ownGiftsCarriedForward(ownGiftsCf)
                                                    .medicalExpenses(medical)
                                                    .build();
                                            // shaped: a focused draw's own amounts, set before the claims on them.
                                            return shaped == null
                                                    ? withSingleClaims(full, forceLossYear, 20)
                                                    : shaped.apply(full)
                                                            .flatMap(shape ->
                                                                    withSingleClaims(shape, forceLossYear, 20));
                                        }));
            });
        });
    }

    private static Arbitrary<PersonalTaxCase> generalSingle() {
        return singleReturn(false, false, false, false);
    }

    private static Arbitrary<PersonalTaxCase> lowIncomeSingle() {
        return singleReturn(false, false, false, true);
    }

    /**
     * A death with salary owed elected onto a s. 70(2) return and the s. 118.93 claims of both returns left to the
     * calculator ({@code finalReturnClaims} and {@code rightsOrThingsReturn.claims} absent), among the listed credits
     * medical expenses (up to $15,000), the disability amount half the time, the employment income the death leaves
     * and a pension a third of the time; the spouse amount and the dependants' claims drawn as for any other.
     */
    static Arbitrary<PersonalTaxCase> claimsLeftToTheCalculator() {
        return owedAtDeathSingle()
                .flatMap(c -> Combinators.combine(
                                centsOrDollars(15_000),
                                chance(1, 1),
                                sometimes(3, centsOrDollars(40_000)),
                                sometimes(3, centsOrDollars(15_000)),
                                sometimes(4, centsOrDollars(25_000)))
                        .as((medical, disabled, pension, gis, usSs) -> c.toBuilder()
                                .medicalExpenses(c.medicalExpenses().add(medical))
                                .disability(c.disability() || disabled)
                                .pensionIncome(c.pensionIncome().add(pension))
                                .netFederalSupplements(c.netFederalSupplements().add(gis))
                                .usSocialSecurityBenefits(
                                        c.usSocialSecurityBenefits().add(usSs))
                                .build()))
                .flatMap(c -> withExplicitClaims(new Household.Single(c))
                        .flatMap(PersonalTaxGenerators::withElections)
                        .map(h -> ((Household.Single) h).person()))
                .filter(c -> c.employmentOwedAtDeath().signum() > 0 && Boolean.TRUE.equals(c.electsRightsOrThings()))
                .map(c -> c.toBuilder()
                        .finalReturnClaims(null)
                        .rightsOrThingsClaims(null)
                        .build());
    }

    /**
     * A couple with at least one death whose salary owed is elected onto a s. 70(2) return and whose s. 118.93 / s.
     * 114.2 claims of both returns are left to the calculator ({@code finalReturnClaims} and
     * {@code rightsOrThingsReturn.claims} absent), enriched with medical expenses, disability, pension, GIS and U.S.
     * social security benefits.
     */
    static Arbitrary<CoupleCase> coupleClaimsLeftToTheCalculator() {
        return deathCouple()
                .flatMap(couple -> Combinators.combine(
                                centsOrDollars(15_000),
                                chance(1, 1),
                                sometimes(3, centsOrDollars(40_000)),
                                sometimes(3, centsOrDollars(15_000)),
                                sometimes(4, centsOrDollars(25_000)),
                                centsOrDollars(30_000).map(a -> a.max(BigDecimal.ONE)))
                        .as((medical, disabled, pension, gis, usSs, fallbackOwed) -> {
                            boolean firstDies = couple.firstDies() || couple.survivorDeath() != null;
                            boolean secondDies = !couple.firstDies() || couple.survivorDeath() != null;
                            var p1 = firstDies
                                    ? couple.first().toBuilder()
                                            .employmentOwedAtDeath(
                                                    couple.first()
                                                                            .employmentOwedAtDeath()
                                                                            .signum()
                                                                    > 0
                                                            ? couple.first().employmentOwedAtDeath()
                                                            : fallbackOwed)
                                            .medicalExpenses(couple.first()
                                                    .medicalExpenses()
                                                    .add(medical))
                                            .disability(couple.first().disability() || disabled)
                                            .pensionIncome(couple.first()
                                                    .pensionIncome()
                                                    .add(pension))
                                            .netFederalSupplements(couple.first()
                                                    .netFederalSupplements()
                                                    .add(gis))
                                            .usSocialSecurityBenefits(couple.first()
                                                    .usSocialSecurityBenefits()
                                                    .add(usSs))
                                            .build()
                                    : couple.first();
                            var p2 = secondDies
                                    ? couple.second().toBuilder()
                                            .employmentOwedAtDeath(
                                                    couple.second()
                                                                            .employmentOwedAtDeath()
                                                                            .signum()
                                                                    > 0
                                                            ? couple.second().employmentOwedAtDeath()
                                                            : fallbackOwed)
                                            .medicalExpenses(couple.second()
                                                    .medicalExpenses()
                                                    .add(medical))
                                            .disability(couple.second().disability() || disabled)
                                            .pensionIncome(couple.second()
                                                    .pensionIncome()
                                                    .add(pension))
                                            .netFederalSupplements(couple.second()
                                                    .netFederalSupplements()
                                                    .add(gis))
                                            .usSocialSecurityBenefits(couple.second()
                                                    .usSocialSecurityBenefits()
                                                    .add(usSs))
                                            .build()
                                    : couple.second();
                            return couple.withPeople(p1, p2);
                        }))
                .flatMap(couple -> withExplicitClaims(new Household.Couple(couple))
                        .flatMap(PersonalTaxGenerators::withElections)
                        .map(h -> ((Household.Couple) h).couple()))
                .filter(couple -> (couple.first().employmentOwedAtDeath().signum() > 0
                                && Boolean.TRUE.equals(couple.first().electsRightsOrThings()))
                        || (couple.second().employmentOwedAtDeath().signum() > 0
                                && Boolean.TRUE.equals(couple.second().electsRightsOrThings())))
                .map(couple -> couple.withPeople(
                        Boolean.TRUE.equals(couple.first().electsRightsOrThings())
                                ? couple.first().toBuilder()
                                        .finalReturnClaims(null)
                                        .rightsOrThingsClaims(null)
                                        .build()
                                : couple.first(),
                        Boolean.TRUE.equals(couple.second().electsRightsOrThings())
                                ? couple.second().toBuilder()
                                        .finalReturnClaims(null)
                                        .rightsOrThingsClaims(null)
                                        .build()
                                : couple.second()));
    }

    private static Arbitrary<PersonalTaxCase> owedAtDeathSingle() {
        return singleReturn(true, false, false, false);
    }

    /**
     * A death with salary owed and the household's gifts of the year before one to three times the final return's net
     * income, the final return's claim at its limit, past it (s. 118.1(3) "there may be deducted": taken to it) or all
     * the gifts: what the final return leaves its separate return can then pass what s. 118.93's one total leaves it,
     * federally or in Ontario (the separate return's gifts claim drawn as {@link #separateReturnClaims} draws it).
     */
    private static Arbitrary<PersonalTaxCase> giftsAtTheTotalSingle() {
        return singleReturn(true, false, false, false, taxYears(), c -> {
                    BigDecimal income = c.employmentIncome()
                            .add(c.pensionIncome())
                            .add(c.interest())
                            .add(c.otherIncome())
                            .max(BigDecimal.ZERO)
                            .add(BigDecimal.valueOf(1_000));
                    return between(100, 300)
                            .map(percent -> c.toBuilder()
                                    .donationsCarriedForward(Map.of(
                                            c.year() - 1,
                                            income.multiply(BigDecimal.valueOf(percent))
                                                    .movePointLeft(2)
                                                    .setScale(2, RoundingMode.DOWN)))
                                    .build());
                })
                .flatMap(c -> {
                    BigDecimal limit;
                    try {
                        limit = FederalTaxModel.giftsLimit(c);
                    } catch (IllegalStateException open) {
                        return Arbitraries.just(c);
                    }
                    BigDecimal all = PersonalTaxModel.totalAvailableGifts(c);
                    if (all.compareTo(limit) <= 0) {
                        return Arbitraries.just(c);
                    }
                    return Arbitraries.frequencyOf(
                                    Tuple.of(1, Arbitraries.just(limit)),
                                    Tuple.of(1, partOf(all.subtract(limit), 100).map(limit::add)),
                                    Tuple.of(1, Arbitraries.just(all)))
                            .map(claim -> c.toBuilder().giftsClaim(claim).build());
                });
    }

    private static Arbitrary<PersonalTaxCase> lossYearSingle() {
        return singleReturn(false, true, false, false);
    }

    private static Arbitrary<PersonalTaxCase> foreignAndSplitSingle() {
        return singleReturn(false, false, true, false);
    }

    /**
     * Federal minimum tax with foreign tax (s. 127.54(2), the Taxation Act, 2007 s. 21(3)): a large regular gain and/or
     * gifted securities gain (s. 127.52(1)(d.1), including with a current-year regular capital loss), large gifts (30%
     * to 90% of the taxable half of regular gains, foreign income, and gifted securities, testing s. 118.1(1)'s 75%
     * limit without a 25% bump for s. 38(a.1)), and foreign interest taxed at 15%, so the minimum tax applies and the
     * special foreign tax credit passes s. 126(1)'s.
     */
    private static Arbitrary<PersonalTaxCase> minimumTaxForeignSingle() {
        Arbitrary<BigDecimal> regularGain = Arbitraries.frequencyOf(
                Tuple.of(2, centsFrom(300_000, 3_000_000)),
                Tuple.of(1, centsFrom(0, 100_000).map(BigDecimal::negate)));
        return singleReturn(
                false,
                false,
                true,
                false,
                taxYears(),
                c -> regularGain.flatMap(gain -> {
                    Arbitrary<BigDecimal> giftedArb = gain.signum() <= 0
                            ? centsFrom(800_000, 3_000_000)
                            : sometimes(2, centsFrom(300_000, 2_000_000));
                    return Combinators.combine(giftedArb, centsFrom(20_000, 200_000), between(30, 90))
                            .as((gifted, foreign, percent) -> c.toBuilder()
                                    .capitalGains(gain)
                                    .giftedSecuritiesCapitalGains(gifted)
                                    .interest(c.interest()
                                            .subtract(c.foreignIncome())
                                            .add(foreign))
                                    .foreignIncome(foreign)
                                    .foreignTaxPaid(foreign.multiply(new BigDecimal("0.15"))
                                            .setScale(2, RoundingMode.HALF_UP))
                                    .ownGifts(gain.max(BigDecimal.ZERO)
                                            .divide(BigDecimal.TWO)
                                            .add(foreign)
                                            .add(gifted)
                                            .multiply(BigDecimal.valueOf(percent, 2))
                                            .setScale(2, RoundingMode.HALF_UP))
                                    .build());
                }));
    }

    /** An amount to the cent from {@code low} to {@code high} dollars. */
    private static Arbitrary<BigDecimal> centsFrom(int low, int high) {
        BigDecimal from = BigDecimal.valueOf(low);
        return centsUpTo(BigDecimal.valueOf(high - low)).map(from::add);
    }

    private record CoupleDeaths(
            @Nullable LocalDate death,
            boolean firstDies,
            @Nullable LocalDate survivorDeath) {}

    private static Arbitrary<CoupleDeaths> coupleDeaths(int year, boolean forceDeath, boolean childCareBranch) {
        Arbitrary<Boolean> hasDeath =
                forceDeath ? Arbitraries.just(true) : childCareBranch ? chance(2, 1) : chance(5, 1);
        return hasDeath.flatMap(dies -> {
            if (!dies) {
                return Arbitraries.just(new CoupleDeaths(null, false, null));
            }
            return Combinators.combine(
                            deathDateIn(year), Arbitraries.of(true, false), forceDeath ? chance(1, 1) : chance(2, 1))
                    .flatAs((death, firstDies, bothDie) -> {
                        if (!bothDie) {
                            return Arbitraries.just(new CoupleDeaths(death, firstDies, null));
                        }
                        int day = death.getDayOfYear();
                        int length = Year.of(year).length();
                        Arbitrary<LocalDate> secondDeath = day >= length
                                ? Arbitraries.just(death)
                                : Arbitraries.frequencyOf(
                                        Tuple.of(1, Arbitraries.just(death)),
                                        Tuple.of(2, between(day + 1, length).map(Year.of(year)::atDay)));
                        return secondDeath.map(sd -> new CoupleDeaths(death, firstDies, sd));
                    });
        });
    }

    private record CoupleDependants(
            @Nullable BigDecimal parentIncome,
            boolean parentDisabled,
            @Nullable BigDecimal secondParentIncome,
            boolean secondParentDisabled,
            @Nullable Integer childAge,
            boolean childInfirm,
            boolean childDisabled,
            BigDecimal childNetIncome,
            @Nullable Integer secondChildAge,
            boolean secondChildInfirm,
            boolean secondChildDisabled,
            BigDecimal secondChildNetIncome) {}

    private static Arbitrary<CoupleDependants> coupleDependants(boolean forceChild) {
        Arbitrary<Optional<Integer>> firstChildAge =
                forceChild ? between(0, 15).map(Optional::of) : optional(2, 1, between(0, 17));
        return Combinators.combine(
                        optional(3, 1, centsOrDollars(30_000)),
                        chance(2, 1),
                        optional(11, 1, centsOrDollars(30_000)),
                        chance(2, 1),
                        firstChildAge,
                        chance(3, 1),
                        chance(5, 1),
                        sometimes(3, centsOrDollars(30_000)))
                .flatAs((p1, p1Dis, p2, p2Dis, childAgeOpt, childInfirm, childDis, childInc) -> {
                    Integer childAge = childAgeOpt.orElse(null);
                    if (childAge == null) {
                        return Arbitraries.just(new CoupleDependants(
                                p1.orElse(null),
                                p1Dis,
                                p2.orElse(null),
                                p2Dis,
                                null,
                                false,
                                false,
                                BigDecimal.ZERO,
                                null,
                                false,
                                false,
                                BigDecimal.ZERO));
                    }
                    return Combinators.combine(
                                    optional(2, 1, between(0, 17)),
                                    chance(3, 1),
                                    chance(5, 1),
                                    sometimes(3, centsOrDollars(30_000)))
                            .as((sAge, sInfirm, sDis, sInc) -> new CoupleDependants(
                                    p1.orElse(null),
                                    p1Dis,
                                    p2.orElse(null),
                                    p2Dis,
                                    childAge,
                                    childInfirm,
                                    childDis,
                                    childInc,
                                    sAge.orElse(null),
                                    sInfirm,
                                    sAge.isPresent() && sDis,
                                    sInc));
                });
    }

    private record CoupleUnionAndChildCare(
            int monthsMarried,
            @Nullable LocalDate unionDate,
            int firstWeeksUnavailable,
            int secondWeeksUnavailable,
            @Nullable Boolean childCareElectedHigherFirst,
            boolean firstDiesNextYear,
            boolean secondDiesNextYear) {}

    private static Arbitrary<CoupleUnionAndChildCare> coupleUnionAndChildCare(
            int year, CoupleDeaths deaths, boolean hasChild) {
        boolean aliveBoth = deaths.death() == null;
        boolean firstDiesAtAll = deaths.death() != null && (deaths.firstDies() || deaths.survivorDeath() != null);
        boolean secondDiesAtAll = deaths.death() != null && (!deaths.firstDies() || deaths.survivorDeath() != null);
        Arbitrary<Tuple.Tuple2<Integer, Optional<LocalDate>>> unionArb = !aliveBoth
                ? Arbitraries.just(Tuple.of(12, Optional.empty()))
                : Arbitraries.frequencyOf(
                        Tuple.of(6, Arbitraries.just(Tuple.of(12, Optional.empty()))),
                        Tuple.of(1, between(1, 11).map(m -> Tuple.of(m, Optional.empty()))),
                        Tuple.of(1, between(2, Year.of(year).length()).map(d -> {
                            LocalDate u = Year.of(year).atDay(d);
                            return Tuple.of(13 - u.getMonthValue(), Optional.of(u));
                        })));
        Arbitrary<Integer> weeksArb = aliveBoth && hasChild
                ? Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(1, 53)))
                : Arbitraries.just(0);
        Arbitrary<Optional<Boolean>> electedHigherArb = aliveBoth && hasChild
                ? optional(2, 1, Arbitraries.of(true, false))
                : Arbitraries.just(Optional.empty());
        return Combinators.combine(
                        unionArb,
                        weeksArb,
                        weeksArb,
                        electedHigherArb,
                        firstDiesAtAll ? Arbitraries.just(false) : chance(8, 1),
                        secondDiesAtAll ? Arbitraries.just(false) : chance(8, 1))
                .as((union, w1, w2, elected, d1, d2) -> new CoupleUnionAndChildCare(
                        union.get1(), union.get2().orElse(null), w1, w2, elected.orElse(null), d1, d2));
    }

    private record CoupleSupportAndSplit(
            BigDecimal splitShare,
            boolean secondSplits,
            boolean firstSupports,
            boolean supporterGiven,
            boolean bothSupport,
            boolean secondInfirm,
            @Nullable Boolean firstSpouseClaim,
            @Nullable Boolean secondSpouseClaim) {}

    private static Arbitrary<CoupleSupportAndSplit> coupleSupportAndSplit(boolean forceClaims) {
        Arbitrary<Optional<Boolean>> claimChoice = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(Optional.empty())),
                Tuple.of(1, Arbitraries.just(Optional.of(true))),
                Tuple.of(1, Arbitraries.just(Optional.of(false))));
        return Combinators.combine(
                        SPLIT_SHARES,
                        Arbitraries.of(false, true),
                        Arbitraries.of(false, true),
                        chance(1, 3),
                        chance(3, 1),
                        chance(5, 1),
                        forceClaims ? Arbitraries.just(true) : chance(2, 1))
                .flatAs(
                        (splitShare,
                                secondSplits,
                                firstSupports,
                                supporterGiven,
                                bothWhenGiven,
                                secondInfirm,
                                drawClaims) -> {
                            if (!drawClaims) {
                                return Arbitraries.just(new CoupleSupportAndSplit(
                                        splitShare,
                                        secondSplits,
                                        firstSupports,
                                        supporterGiven,
                                        false,
                                        secondInfirm,
                                        null,
                                        null));
                            }
                            boolean both = supporterGiven && bothWhenGiven;
                            return Combinators.combine(claimChoice, claimChoice).as((firstClaimOpt, secondClaimOpt) -> {
                                Boolean firstClaim = firstClaimOpt.orElse(null);
                                Boolean secondClaim = secondClaimOpt.orElse(null);
                                return new CoupleSupportAndSplit(
                                        splitShare,
                                        secondSplits,
                                        firstSupports,
                                        supporterGiven,
                                        both,
                                        secondInfirm,
                                        firstClaim,
                                        secondClaim);
                            });
                        });
    }

    private static Arbitrary<CoupleCase> coupleReturn(
            boolean forceChildCare, boolean forceDeath, boolean lowIncome, boolean forceForeignSplitAndClaims) {
        return coupleReturn(forceChildCare, forceDeath, lowIncome, forceForeignSplitAndClaims, taxYears());
    }

    private static Arbitrary<CoupleCase> coupleReturn(
            boolean forceChildCare,
            boolean forceDeath,
            boolean lowIncome,
            boolean forceForeignSplitAndClaims,
            Arbitrary<TaxYear> years) {
        return coupleReturnDrawn(forceChildCare, forceDeath, lowIncome, forceForeignSplitAndClaims, years)
                .flatMap(PersonalTaxGenerators::withCoupleOwnClaims);
    }

    /**
     * Each spouse's own net capital loss claimed where they die in the year or the next ({@link #ownClaim}), drawn
     * once both facts are set; left out only where the person asks no T1A line.
     */
    private static Arbitrary<CoupleCase> withCoupleOwnClaims(CoupleCase couple) {
        Function<PersonalTaxCase, Arbitrary<PersonalTaxCase>> drawn =
                p -> (p.finalReturn() || p.diesNextYear()) && p.netCapitalLossForYearClaimed() == null
                        ? ownClaim(p, noLines(p))
                                .map(own -> p.toBuilder()
                                        .netCapitalLossForYearClaimed(own.orElse(null))
                                        .build())
                        : Arbitraries.just(p);
        return Combinators.combine(drawn.apply(couple.first()), drawn.apply(couple.second()))
                .as(couple::withPeople);
    }

    /** Whether the person asks no T1A line. */
    private static boolean noLines(PersonalTaxCase p) {
        return p.nonCapitalLossCarriedBack().stream().allMatch(l -> l.signum() == 0)
                && p.netCapitalLossCarriedBack().stream().allMatch(l -> l.signum() == 0);
    }

    private static Arbitrary<CoupleCase> coupleReturnDrawn(
            boolean forceChildCare,
            boolean forceDeath,
            boolean lowIncome,
            boolean forceForeignSplitAndClaims,
            Arbitrary<TaxYear> years) {
        return years.flatMap(ty -> Combinators.combine(
                        coupleDeaths(ty.year(), forceDeath, forceChildCare),
                        coupleDependants(forceChildCare),
                        coupleSupportAndSplit(forceForeignSplitAndClaims))
                .flatAs((deaths, deps, support) -> {
                    boolean firstDiesAtAll =
                            deaths.death() != null && (deaths.firstDies() || deaths.survivorDeath() != null);
                    boolean secondDiesAtAll =
                            deaths.death() != null && (!deaths.firstDies() || deaths.survivorDeath() != null);
                    Arbitrary<PersonalTaxCase> firstBase = basePerson(
                                    ty, !firstDiesAtAll, forceForeignSplitAndClaims, false, lowIncome, 3)
                            .flatMap(p -> withCouplePersonClaims(p, firstDiesAtAll, 30));
                    Arbitrary<PersonalTaxCase> secondBase = basePerson(
                                    ty, !secondDiesAtAll, forceForeignSplitAndClaims, false, lowIncome, 3)
                            .flatMap(p -> withCouplePersonClaims(p, secondDiesAtAll, 30));
                    Arbitrary<BigDecimal> firstOwed = !firstDiesAtAll
                            ? Arbitraries.just(BigDecimal.ZERO)
                            : forceDeath
                                    ? centsOrDollars(30_000).map(a -> a.max(BigDecimal.ONE))
                                    : sometimes(2, centsOrDollars(30_000));
                    Arbitrary<BigDecimal> secondOwed =
                            !secondDiesAtAll ? Arbitraries.just(BigDecimal.ZERO) : sometimes(2, centsOrDollars(30_000));
                    Arbitrary<BigDecimal> careTotal = deps.childAge() == null
                            ? Arbitraries.just(BigDecimal.ZERO)
                            : forceChildCare
                                    ? centsOrDollars(20_000).map(a -> a.max(BigDecimal.ONE))
                                    : sometimes(3, centsOrDollars(20_000));
                    Arbitrary<BigDecimal> giftPool =
                            forceForeignSplitAndClaims ? centsOrDollars(20_000) : sometimes(2, centsOrDollars(20_000));
                    boolean sameDayChild = deps.childAge() != null
                            && deaths.death() != null
                            && deaths.death().equals(deaths.survivorDeath());
                    Arbitrary<Optional<Boolean>> eligibleIndiv = sameDayChild
                            ? optional(1, 1, Arbitraries.of(true, false))
                            : Arbitraries.just(Optional.empty());
                    return Combinators.combine(
                                    firstBase,
                                    secondBase,
                                    firstOwed,
                                    secondOwed,
                                    careTotal,
                                    giftPool,
                                    eligibleIndiv,
                                    coupleUnionAndChildCare(ty.year(), deaths, deps.childAge() != null))
                            .flatAs((p1, p2, owed1, owed2, care, pool, eligOpt, extra) -> {
                                BigDecimal care1 = care;
                                Arbitrary<BigDecimal> careSplitArb = care.signum() > 0 && deaths.death() != null
                                        ? partOf(care, 99)
                                                .map(p -> p.max(CENT)
                                                        .min(care.subtract(CENT).max(BigDecimal.ZERO)))
                                        : Arbitraries.just(care1);
                                return Combinators.combine(
                                                careSplitArb,
                                                priorYearDonations(ty.year()),
                                                sometimes(6, centsOrDollars(10_000)),
                                                priorYearDonations(ty.year()),
                                                sometimes(6, centsOrDollars(10_000)),
                                                priorYearDonations(ty.year()),
                                                estateGifts(firstDiesAtAll || extra.firstDiesNextYear()),
                                                estateGifts(secondDiesAtAll || extra.secondDiesNextYear()))
                                        .flatAs((firstCare, poolCf, own1, own1Cf, own2, own2Cf, estate1, estate2) -> {
                                            BigDecimal secondCare =
                                                    deaths.death() == null ? BigDecimal.ZERO : care.subtract(firstCare);
                                            var p1Draft = p1.toBuilder()
                                                    .estateGifts(estate1)
                                                    .diesNextYear(extra.firstDiesNextYear())
                                                    .donations(pool)
                                                    .donationsCarriedForward(poolCf)
                                                    .ownGifts(own1)
                                                    .ownGiftsCarriedForward(own1Cf)
                                                    .build();
                                            var p2Draft = p2.toBuilder()
                                                    .estateGifts(estate2)
                                                    .diesNextYear(extra.secondDiesNextYear())
                                                    .donations(BigDecimal.ZERO)
                                                    .donationsCarriedForward(Map.of())
                                                    .ownGifts(own2)
                                                    .ownGiftsCarriedForward(own2Cf)
                                                    .build();
                                            BigDecimal totalPool = PersonalTaxModel.poolAvailableGifts(p1Draft);
                                            // Their estate's gifts are theirs to claim where they die in the year.
                                            BigDecimal firstOwn = PersonalTaxModel.ownAvailableGifts(p1Draft.toBuilder()
                                                    .finalReturn(firstDiesAtAll)
                                                    .build());
                                            BigDecimal secondOwn =
                                                    PersonalTaxModel.ownAvailableGifts(p2Draft.toBuilder()
                                                            .finalReturn(secondDiesAtAll)
                                                            .build());
                                            Arbitrary<Optional<BigDecimal>> firstGiftClaimArb = giftsClaim(
                                                    firstOwn.add(totalPool), FederalTaxModel.giftsLimit(p1Draft), 30);
                                            return firstGiftClaimArb.flatMap(firstGiftOpt -> {
                                                BigDecimal firstGift = firstGiftOpt.orElse(null);
                                                BigDecimal poolUsedByFirst = firstGift == null
                                                        ? BigDecimal.ZERO
                                                        : firstGift
                                                                .subtract(firstOwn)
                                                                .max(BigDecimal.ZERO);
                                                BigDecimal poolLeft = totalPool
                                                        .subtract(poolUsedByFirst)
                                                        .max(BigDecimal.ZERO);
                                                BigDecimal secondAvail = secondOwn.add(poolLeft);
                                                Arbitrary<Optional<BigDecimal>> secondGiftArb = secondAvail.signum()
                                                                        == 0
                                                                && totalPool.signum() > 0
                                                        ? Arbitraries.frequencyOf(
                                                                Tuple.of(
                                                                        7,
                                                                        Arbitraries.just(Optional.of(BigDecimal.ZERO))),
                                                                Tuple.of(
                                                                        1,
                                                                        giftsClaim(
                                                                                totalPool,
                                                                                FederalTaxModel.giftsLimit(p2Draft),
                                                                                20)))
                                                        : giftsClaim(
                                                                secondAvail, FederalTaxModel.giftsLimit(p2Draft), 30);
                                                return secondGiftArb.map(secondGiftOpt -> {
                                                    Boolean elig = eligOpt.orElse(null);
                                                    BigDecimal firstGiftFinal = firstGift;
                                                    BigDecimal secondGift = secondGiftOpt.orElse(null);
                                                    var firstBuilt = p1Draft.toBuilder()
                                                            .childNetIncome(deps.childNetIncome())
                                                            .childDisabled(deps.childDisabled())
                                                            .secondChildAge(deps.secondChildAge())
                                                            .secondChildInfirm(deps.secondChildInfirm())
                                                            .secondChildDisabled(deps.secondChildDisabled())
                                                            .secondChildNetIncome(deps.secondChildNetIncome())
                                                            .childEligibleIndividual(elig)
                                                            .giftsClaim(firstGiftFinal)
                                                            .employmentOwedAtDeath(owed1)
                                                            .childCareExpenses(firstCare)
                                                            .weeksSupportingPersonUnavailable(
                                                                    extra.firstWeeksUnavailable())
                                                            .childCareElectedHigherIncomeFirst(
                                                                    extra.childCareElectedHigherFirst())
                                                            .monthsMarried(extra.monthsMarried())
                                                            .unionDate(extra.unionDate())
                                                            .claimsSpouseAmount(support.firstSpouseClaim())
                                                            .build();
                                                    var secondBuilt = p2Draft.toBuilder()
                                                            .childEligibleIndividual(elig == null ? null : !elig)
                                                            .giftsClaim(secondGift)
                                                            .employmentOwedAtDeath(owed2)
                                                            .childCareExpenses(secondCare)
                                                            .weeksSupportingPersonUnavailable(
                                                                    extra.secondWeeksUnavailable())
                                                            .childCareElectedHigherIncomeFirst(
                                                                    extra.childCareElectedHigherFirst())
                                                            .monthsMarried(extra.monthsMarried())
                                                            .unionDate(extra.unionDate())
                                                            .claimsSpouseAmount(support.secondSpouseClaim())
                                                            .build();
                                                    return new CoupleCase(
                                                            firstBuilt,
                                                            secondBuilt,
                                                            support.splitShare(),
                                                            support.firstSupports(),
                                                            deps.parentIncome(),
                                                            deps.childAge(),
                                                            deps.childInfirm(),
                                                            support.secondInfirm(),
                                                            deps.parentDisabled(),
                                                            support.secondSplits(),
                                                            deaths.death(),
                                                            deaths.firstDies(),
                                                            support.supporterGiven(),
                                                            deps.secondParentIncome(),
                                                            deps.secondParentDisabled(),
                                                            null,
                                                            deaths.survivorDeath(),
                                                            null,
                                                            support.bothSupport());
                                                });
                                            });
                                        });
                            });
                }));
    }

    private static Arbitrary<CoupleCase> generalCouple() {
        return coupleReturn(false, false, false, false);
    }

    private static Arbitrary<CoupleCase> childCareCouple() {
        return coupleReturn(true, false, false, false);
    }

    private static Arbitrary<CoupleCase> deathCouple() {
        return coupleReturn(false, true, false, false);
    }

    private static Arbitrary<CoupleCase> lowIncomeCouple() {
        return coupleReturn(false, false, true, false);
    }

    private static Arbitrary<CoupleCase> foreignSplitAndClaimsCouple() {
        return coupleReturn(false, false, false, true);
    }

    private static final Arbitrary<PersonalTaxCase.MedicalExpenseKind> MEDICAL_KINDS =
            Arbitraries.of(PersonalTaxCase.MedicalExpenseKind.values());

    private static Arbitrary<PersonalTaxCase.MedicalExpense> medicalExpenseEntry(
            Arbitrary<PersonalTaxCase.Claimant> payers,
            boolean patientDisabled,
            boolean patientClaimsDisability,
            boolean under18,
            boolean allowInvalid) {
        Arbitrary<PersonalTaxCase.MedicalExpenseKind> kindArb = allowInvalid
                ? MEDICAL_KINDS
                : patientDisabled
                        ? (patientClaimsDisability
                                ? Arbitraries.of(
                                        PersonalTaxCase.MedicalExpenseKind.OTHER,
                                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)
                                : MEDICAL_KINDS)
                        : Arbitraries.of(
                                PersonalTaxCase.MedicalExpenseKind.OTHER,
                                PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME,
                                PersonalTaxCase.MedicalExpenseKind.NURSING_HOME);
        return Combinators.combine(
                        payers,
                        centsOrDollars(25_000).map(a -> a.max(CENT)),
                        kindArb,
                        between(0, 9),
                        centsOrDollars(15_000))
                .as((payer, amount, kind, careRoll, careAmt) -> {
                    BigDecimal care = BigDecimal.ZERO;
                    if (under18 && kind == PersonalTaxCase.MedicalExpenseKind.OTHER) {
                        if (allowInvalid && careRoll == 0) {
                            care = amount.add(CENT); // refused: careOrSupervision > amount
                        } else if (careRoll <= 3) {
                            care = careAmt.min(amount);
                        }
                    }
                    return PersonalTaxCase.MedicalExpense.of(payer, amount, kind, care);
                });
    }

    private static Arbitrary<List<PersonalTaxCase.MedicalExpense>> medicalExpenseList(
            Arbitrary<PersonalTaxCase.Claimant> payers,
            boolean patientDisabled,
            boolean patientClaimsDisability,
            boolean under18,
            boolean allowInvalid) {
        Arbitrary<PersonalTaxCase.MedicalExpense> entry =
                medicalExpenseEntry(payers, patientDisabled, patientClaimsDisability, under18, allowInvalid);
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(List.of())),
                Tuple.of(2, entry.map(List::of)),
                Tuple.of(1, Combinators.combine(entry, entry).as(List::of)));
    }

    /**
     * A couple's list for one patient: {@link #medicalExpenseList}'s, or, one time in three for a patient (b.1) can
     * reach, attendant care paid by each spouse, each between $5,000 and $18,000, so past half the federal and Ontario
     * limits: each payer's
     * own limit (s. 118.2(2)(b.1)) is told from one shared across them.
     */
    private static Arbitrary<List<PersonalTaxCase.MedicalExpense>> eitherPayersMedicalExpenseList(
            boolean patientDisabled, boolean patientClaimsDisability, boolean under18, boolean allowInvalid) {
        Arbitrary<List<PersonalTaxCase.MedicalExpense>> list = medicalExpenseList(
                Arbitraries.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND),
                patientDisabled,
                patientClaimsDisability,
                under18,
                allowInvalid);
        if (!patientDisabled || allowInvalid) {
            return list;
        }
        return Arbitraries.frequencyOf(Tuple.of(2, list), Tuple.of(1, attendantCareByEach()));
    }

    /** Attendant care paid by each spouse, each between $5,000 and $18,000. */
    private static Arbitrary<List<PersonalTaxCase.MedicalExpense>> attendantCareByEach() {
        Arbitrary<BigDecimal> pastHalf = centsOrDollars(13_000).map(a -> a.add(new BigDecimal("5000")));
        return Combinators.combine(pastHalf, pastHalf)
                .as((a, b) -> List.of(
                        PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.FIRST,
                                a,
                                PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP,
                                BigDecimal.ZERO),
                        PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND,
                                b,
                                PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP,
                                BigDecimal.ZERO)));
    }

    /**
     * Focused single-taxpayer draw of a household's claims and a death's returns (medical kinds + DTC choice, per-child
     * child care payments, explicit finalReturnClaims & rightsOrThingsClaims). Refusals stay in one validation stage
     * per draw so Bean Validation, pre-filing, and post-filing s. 118.93 refusals are each exercised cleanly.
     */
    private static Arbitrary<PersonalTaxCase> medicalAndDisabilitySingle() {
        Arbitrary<PersonalTaxCase.Claimant> selfPayer = Arbitraries.just(PersonalTaxCase.Claimant.FIRST);
        Arbitrary<Optional<Boolean>> optBool = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(Optional.empty())),
                Tuple.of(1, Arbitraries.just(Optional.of(true))),
                Tuple.of(1, Arbitraries.just(Optional.of(false))));
        return taxYears()
                .flatMap(ty -> Combinators.combine(
                                basePerson(ty, true, false, false, false, 6),
                                optional(1, 2, between(0, 17)),
                                chance(2, 1),
                                chance(1, 1),
                                optional(2, 1, between(0, 17)),
                                chance(2, 1),
                                optional(2, 1, centsOrDollars(25_000)),
                                chance(1, 1))
                        .flatAs((person, c1AgeOpt, c1Infirm, c1Dis, c2AgeOpt, c2Dis, adultIncOpt, adultDis) -> {
                            Integer c1Age = c1AgeOpt.orElse(null);
                            Integer c2Age = c1Age == null ? null : c2AgeOpt.orElse(null);
                            BigDecimal adultInc = adultIncOpt.orElse(null);
                            return Combinators.combine(
                                            chance(1, 1),
                                            optBool,
                                            between(0, 9),
                                            chance(4, 1),
                                            optional(1, 2, between(12, 17)))
                                    .flatAs((dis, claimsDisOpt, mode, dies, minorAge) -> {
                                        // s. 118.3(1) C(a): a disabled person under 18 with no child of their own,
                                        // their own medical expenses' care or supervision reducing the supplement.
                                        Optional<Integer> ownMinorAge =
                                                dis && c1Age == null ? minorAge : Optional.empty();
                                        boolean allowMedInvalid = mode == 0 && !dies;
                                        boolean allowBadChildCare = mode == 1 && c1Age != null && !dies;
                                        Boolean claimsDis = allowMedInvalid
                                                ? claimsDisOpt.orElse(null)
                                                : dis ? claimsDisOpt.orElse(null) : null;
                                        boolean selfClaims31600 = dis && !Boolean.FALSE.equals(claimsDis);
                                        boolean c1Claims31800 = c1Age != null && c1Dis;
                                        boolean c2Claims31800 = c2Age != null && c2Dis;
                                        boolean adultClaims31800 = adultInc != null && adultDis;
                                        Arbitrary<BigDecimal> owedArb = dies
                                                ? centsOrDollars(25_000).map(a -> a.max(BigDecimal.ONE))
                                                : Arbitraries.just(BigDecimal.ZERO);
                                        Arbitrary<Optional<LocalDate>> deathArb = dies
                                                ? deathDateIn(ty.year()).map(Optional::of)
                                                : Arbitraries.just(Optional.empty());
                                        return Combinators.combine(
                                                        medicalExpenseList(
                                                                selfPayer,
                                                                dis,
                                                                selfClaims31600,
                                                                ownMinorAge.isPresent(),
                                                                allowMedInvalid),
                                                        c1Age == null
                                                                ? Arbitraries.just(
                                                                        List.<PersonalTaxCase.MedicalExpense>of())
                                                                : medicalExpenseList(
                                                                        selfPayer,
                                                                        c1Dis,
                                                                        c1Claims31800,
                                                                        true,
                                                                        allowMedInvalid),
                                                        c2Age == null
                                                                ? Arbitraries.just(
                                                                        List.<PersonalTaxCase.MedicalExpense>of())
                                                                : medicalExpenseList(
                                                                        selfPayer,
                                                                        c2Dis,
                                                                        c2Claims31800,
                                                                        true,
                                                                        allowMedInvalid),
                                                        adultInc == null
                                                                ? Arbitraries.just(
                                                                        List.<PersonalTaxCase.MedicalExpense>of())
                                                                : medicalExpenseList(
                                                                        selfPayer,
                                                                        adultDis,
                                                                        adultClaims31800,
                                                                        false,
                                                                        allowMedInvalid),
                                                        c1Age == null
                                                                ? Arbitraries.just(
                                                                        List.<PersonalTaxCase.ChildCarePayment>of())
                                                                : childCarePaymentsFor(c1Age, c2Age),
                                                        owedArb,
                                                        deathArb,
                                                        optional(2, 1, centsOrDollars(15_000)))
                                                .flatAs((ownMed, c1Med, c2Med, adultMed, ccPays, owed, death, fcMed) ->
                                                        Combinators.combine(
                                                                        optional(2, 1, centsOrDollars(15_000)),
                                                                        optional(2, 1, centsOrDollars(15_000)))
                                                                .as((fcDis, rotMed) -> {
                                                                    PersonalTaxCase.SeparateReturnClaims fc = null;
                                                                    PersonalTaxCase.SeparateReturnClaims rc = null;
                                                                    Boolean electsRot = null;
                                                                    if (dies
                                                                            && owed.signum() > 0
                                                                            && !allowBadChildCare) {
                                                                        electsRot = true;
                                                                        fc =
                                                                                PersonalTaxCase.SeparateReturnClaims
                                                                                        .builder()
                                                                                        .disabilityAmount(fcDis.orElse(
                                                                                                BigDecimal.ZERO))
                                                                                        .allowableMedicalExpenses(
                                                                                                fcMed.orElse(
                                                                                                        BigDecimal
                                                                                                                .ZERO))
                                                                                        .ontarioDisabilityAmount(
                                                                                                fcDis.orElse(
                                                                                                        BigDecimal
                                                                                                                .ZERO))
                                                                                        .ontarioMedicalExpenses(
                                                                                                fcMed.orElse(
                                                                                                        BigDecimal
                                                                                                                .ZERO))
                                                                                        .build();
                                                                        boolean staticFcRefusal = !dis
                                                                                && fcDis.isPresent()
                                                                                && fcDis.get()
                                                                                                .signum()
                                                                                        > 0;
                                                                        if (rotMed.isPresent() && !staticFcRefusal) {
                                                                            rc =
                                                                                    PersonalTaxCase.SeparateReturnClaims
                                                                                            .builder()
                                                                                            .allowableMedicalExpenses(
                                                                                                    rotMed.get())
                                                                                            .ontarioMedicalExpenses(
                                                                                                    rotMed.get())
                                                                                            .build();
                                                                        }
                                                                    }
                                                                    return person.toBuilder()
                                                                            .age(ownMinorAge.orElse(person.age()))
                                                                            .disability(dis)
                                                                            .claimsDisabilityAmount(claimsDis)
                                                                            .t3Slips(
                                                                                    allowBadChildCare
                                                                                            ? validT3Slips(
                                                                                                    person.t3Slips())
                                                                                            : person.t3Slips())
                                                                            .finalReturn(dies)
                                                                            .dateOfDeath(death.orElse(null))
                                                                            .employmentOwedAtDeath(owed)
                                                                            .electsRightsOrThings(electsRot)
                                                                            .finalReturnClaims(fc)
                                                                            .rightsOrThingsClaims(rc)
                                                                            .childAge(c1Age)
                                                                            .childInfirm(c1Age != null && c1Infirm)
                                                                            .childDisabled(c1Age != null && c1Dis)
                                                                            .secondChildAge(c2Age)
                                                                            .secondChildDisabled(c2Age != null && c2Dis)
                                                                            .adultDependantIncome(adultInc)
                                                                            .adultDependantDisabled(
                                                                                    adultInc != null && adultDis)
                                                                            .ownMedicalExpenses(ownMed)
                                                                            .firstChildMedicalExpenses(c1Med)
                                                                            .secondChildMedicalExpenses(c2Med)
                                                                            .firstAdultMedicalExpenses(adultMed)
                                                                            .childCarePayments(ccPays)
                                                                            .build();
                                                                }));
                                    });
                        }));
    }

    private static List<PersonalTaxCase.T3Slip> validT3Slips(List<PersonalTaxCase.T3Slip> slips) {
        return slips.stream()
                .map(s -> s.qualifyingPensionIncome().compareTo(s.otherIncome()) > 0
                        ? s.toBuilder().qualifyingPensionIncome(s.otherIncome()).build()
                        : s)
                .toList();
    }

    /**
     * Each child's care payments, for a dependant the request knows: one it doesn't is a refusal of the request's own
     * shape (ChildCareFactsKnown), which the model doesn't work, so its law refusals beside it can't be compared.
     */
    private static Arbitrary<List<PersonalTaxCase.ChildCarePayment>> childCarePaymentsFor(
            @Nullable Integer c1Age, @Nullable Integer c2Age) {
        if (c1Age == null) {
            return Arbitraries.just(List.of());
        }
        return Combinators.combine(
                        sometimes(2, centsOrDollars(15_000)),
                        c2Age == null ? Arbitraries.just(BigDecimal.ZERO) : sometimes(2, centsOrDollars(15_000)))
                .as((p1, p2) -> {
                    var list = new ArrayList<PersonalTaxCase.ChildCarePayment>();
                    if (p1.signum() > 0) {
                        list.add(PersonalTaxCase.ChildCarePayment.of(PersonalTaxCase.ChildTarget.FIRST_CHILD, p1));
                    }
                    if (p2.signum() > 0) {
                        list.add(PersonalTaxCase.ChildCarePayment.of(PersonalTaxCase.ChildTarget.SECOND_CHILD, p2));
                    }
                    return List.copyOf(list);
                });
    }

    /**
     * Focused couple draw of a household's claims and a death's returns (explicit provincial spouse claims,
     * independent dependant caregiver & disability claimants, cross-payer medical expenses + DTC choice, per-child
     * child care payments, explicit separate return claims). With {@code dyingPayer} (a branch of its own, one
     * household in 83), a death in the year and the first disabled, their attendant care paid by each spouse (the one
     * dying among them: s. 118.2(2)(b.1)'s limit for one dying in the year), no refused medical expense drawn.
     */
    private static Arbitrary<CoupleCase> partBClaimsAndMedicalCouple(boolean dyingPayer) {
        Arbitrary<PersonalTaxCase.Claimant> claimantOrNobody = Arbitraries.of(
                PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND, PersonalTaxCase.Claimant.NOBODY);
        Arbitrary<Optional<Boolean>> optBool = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(Optional.empty())),
                Tuple.of(1, Arbitraries.just(Optional.of(true))),
                Tuple.of(1, Arbitraries.just(Optional.of(false))));
        return taxYears()
                .flatMap(ty -> Combinators.combine(
                                basePerson(ty, true, false, false, false, 6),
                                basePerson(ty, true, false, false, false, 6),
                                optional(1, 2, between(0, 17)),
                                chance(1, 1),
                                chance(1, 1),
                                optional(2, 1, between(0, 17)),
                                chance(1, 1),
                                optional(2, 1, centsOrDollars(25_000)))
                        .flatAs((p1, p2, c1AgeOpt, c1Infirm, c1Dis, c2AgeOpt, c2Dis, parentIncOpt) -> {
                            Integer c1Age = c1AgeOpt.orElse(null);
                            Integer c2Age = c1Age == null ? null : c2AgeOpt.orElse(null);
                            BigDecimal parentInc = parentIncOpt.orElse(null);
                            return Combinators.combine(
                                            dyingPayer ? Arbitraries.just(true) : chance(1, 1),
                                            chance(1, 1),
                                            optBool,
                                            optBool,
                                            dyingPayer ? between(1, 9) : between(0, 9),
                                            coupleSupportAndSplit(true),
                                            coupleDeaths(ty.year(), dyingPayer, false),
                                            optional(1, 1, claimantOrNobody))
                                    .flatAs(
                                            (p1Dis,
                                                    p2Dis,
                                                    p1DisClaimOpt,
                                                    p2DisClaimOpt,
                                                    mode,
                                                    support,
                                                    deaths,
                                                    cgClaimant) -> {
                                                boolean allowMedInvalid = mode == 0;
                                                boolean allowBadChildCare = mode == 1 && c1Age != null;
                                                Boolean p1DisClaim = allowMedInvalid
                                                        ? p1DisClaimOpt.orElse(null)
                                                        : p1Dis ? p1DisClaimOpt.orElse(null) : null;
                                                Boolean p2DisClaim = allowMedInvalid
                                                        ? p2DisClaimOpt.orElse(null)
                                                        : p2Dis ? p2DisClaimOpt.orElse(null) : null;
                                                boolean p1Claims31600 = p1Dis && !Boolean.FALSE.equals(p1DisClaim);
                                                boolean p2Claims31600 = p2Dis && !Boolean.FALSE.equals(p2DisClaim);
                                                boolean parentClaims31800 = parentInc != null;
                                                return Combinators.combine(
                                                                dyingPayer
                                                                        ? attendantCareByEach()
                                                                        : eitherPayersMedicalExpenseList(
                                                                                p1Dis,
                                                                                p1Claims31600,
                                                                                false,
                                                                                allowMedInvalid),
                                                                eitherPayersMedicalExpenseList(
                                                                        p2Dis, p2Claims31600, false, allowMedInvalid),
                                                                c1Age == null
                                                                        ? Arbitraries.just(
                                                                                List
                                                                                        .<PersonalTaxCase
                                                                                                        .MedicalExpense>
                                                                                                of())
                                                                        : eitherPayersMedicalExpenseList(
                                                                                c1Dis, false, true, allowMedInvalid),
                                                                parentInc == null
                                                                        ? Arbitraries.just(
                                                                                List
                                                                                        .<PersonalTaxCase
                                                                                                        .MedicalExpense>
                                                                                                of())
                                                                        : medicalExpenseList(
                                                                                Arbitraries.just(
                                                                                        PersonalTaxCase.Claimant.FIRST),
                                                                                true,
                                                                                parentClaims31800,
                                                                                false,
                                                                                allowMedInvalid),
                                                                childCarePaymentsFor(c1Age, c2Age),
                                                                childCarePaymentsFor(c1Age, c2Age),
                                                                optBool,
                                                                Combinators.combine(
                                                                                optBool,
                                                                                optional(1, 1, claimantOrNobody))
                                                                        .as(Tuple::of))
                                                        .as(
                                                                (p1Med,
                                                                        p2Med,
                                                                        c1Med,
                                                                        parentMed,
                                                                        cc1,
                                                                        cc2,
                                                                        p1ProvSpouseOpt,
                                                                        p2ProvAndDis) -> {
                                                                    Optional<Boolean> p2ProvSpouseOpt =
                                                                            p2ProvAndDis.get1();
                                                                    Optional<PersonalTaxCase.Claimant> disClaimant =
                                                                            p2ProvAndDis.get2();
                                                                    // When testing Bean Validation UNKNOWN childCare,
                                                                    // keep pre-filing
                                                                    // claims valid so both model and engine report the
                                                                    // same stage.
                                                                    boolean p1Sup = support.supporterGiven()
                                                                            && (support.firstSupports()
                                                                                    || support.bothSupport());
                                                                    boolean p2Sup = support.supporterGiven()
                                                                            && (!support.firstSupports()
                                                                                    || support.bothSupport());
                                                                    Boolean firstSpouse = (allowBadChildCare
                                                                                    && !p1Sup
                                                                                    && Boolean.TRUE.equals(
                                                                                            support.firstSpouseClaim()))
                                                                            ? null
                                                                            : support.firstSpouseClaim();
                                                                    Boolean secondSpouse = (allowBadChildCare
                                                                                    && !p2Sup
                                                                                    && Boolean.TRUE.equals(
                                                                                            support
                                                                                                    .secondSpouseClaim()))
                                                                            ? null
                                                                            : support.secondSpouseClaim();
                                                                    Boolean p1ProvSpouse = (allowBadChildCare
                                                                                    && !p1Sup
                                                                                    && Boolean.TRUE.equals(
                                                                                            p1ProvSpouseOpt.orElse(
                                                                                                    null)))
                                                                            ? null
                                                                            : p1ProvSpouseOpt.orElse(null);
                                                                    Boolean p2ProvSpouse = (allowBadChildCare
                                                                                    && !p2Sup
                                                                                    && Boolean.TRUE.equals(
                                                                                            p2ProvSpouseOpt.orElse(
                                                                                                    null)))
                                                                            ? null
                                                                            : p2ProvSpouseOpt.orElse(null);
                                                                    boolean explicitChildren = c1Age != null
                                                                            && (c1Infirm
                                                                                    || c1Dis
                                                                                    || (c2Age != null && c2Dis));
                                                                    PersonalTaxCase.DependantClaims c1Claims = null;
                                                                    PersonalTaxCase.DependantClaims c2Claims = null;
                                                                    if (explicitChildren) {
                                                                        var b1 =
                                                                                PersonalTaxCase.DependantClaims
                                                                                        .builder();
                                                                        if (c1Infirm && cgClaimant.isPresent()) {
                                                                            b1.caregiverClaimant(cgClaimant.get());
                                                                        }
                                                                        boolean c1BarredByMed = c1Med.stream()
                                                                                .anyMatch(e -> e.kind()
                                                                                                == PersonalTaxCase
                                                                                                        .MedicalExpenseKind
                                                                                                        .ATTENDANT_OR_NURSING_WITH_DTC
                                                                                        || e.kind()
                                                                                                == PersonalTaxCase
                                                                                                        .MedicalExpenseKind
                                                                                                        .FULL_TIME_ATTENDANT_AT_HOME
                                                                                        || e.kind()
                                                                                                == PersonalTaxCase
                                                                                                        .MedicalExpenseKind
                                                                                                        .NURSING_HOME);
                                                                        if (c1Dis
                                                                                && disClaimant.isPresent()
                                                                                && (allowMedInvalid
                                                                                        || !c1BarredByMed)) {
                                                                            b1.disabilityClaimant(disClaimant.get());
                                                                        }
                                                                        c1Claims = b1.build();
                                                                        if (c2Age != null) {
                                                                            var b2 =
                                                                                    PersonalTaxCase.DependantClaims
                                                                                            .builder();
                                                                            if (c2Dis) {
                                                                                b2.disabilityClaimant(
                                                                                        disClaimant.orElse(
                                                                                                PersonalTaxCase.Claimant
                                                                                                        .SECOND));
                                                                            }
                                                                            c2Claims = b2.build();
                                                                        }
                                                                    }
                                                                    var firstBuilt = p1.toBuilder()
                                                                            .disability(p1Dis)
                                                                            .claimsDisabilityAmount(p1DisClaim)
                                                                            .t3Slips(
                                                                                    allowBadChildCare
                                                                                            ? validT3Slips(p1.t3Slips())
                                                                                            : p1.t3Slips())
                                                                            .claimsSpouseAmount(firstSpouse)
                                                                            .claimsProvincialSpouseAmount(p1ProvSpouse)
                                                                            .childDisabled(c1Age != null && c1Dis)
                                                                            .secondChildAge(c2Age)
                                                                            .secondChildDisabled(c2Age != null && c2Dis)
                                                                            .firstChildClaims(c1Claims)
                                                                            .secondChildClaims(c2Claims)
                                                                            .ownMedicalExpenses(p1Med)
                                                                            .firstChildMedicalExpenses(c1Med)
                                                                            .firstAdultMedicalExpenses(parentMed)
                                                                            .childCarePayments(cc1)
                                                                            .build();
                                                                    var secondBuilt = p2.toBuilder()
                                                                            .disability(p2Dis)
                                                                            .claimsDisabilityAmount(p2DisClaim)
                                                                            .t3Slips(
                                                                                    allowBadChildCare
                                                                                            ? validT3Slips(p2.t3Slips())
                                                                                            : p2.t3Slips())
                                                                            .claimsSpouseAmount(secondSpouse)
                                                                            .claimsProvincialSpouseAmount(p2ProvSpouse)
                                                                            .ownMedicalExpenses(p2Med)
                                                                            .childCarePayments(cc2)
                                                                            .build();
                                                                    return new CoupleCase(
                                                                            firstBuilt,
                                                                            secondBuilt,
                                                                            support.splitShare(),
                                                                            support.firstSupports(),
                                                                            parentInc,
                                                                            c1Age,
                                                                            c1Age != null && c1Infirm,
                                                                            support.secondInfirm(),
                                                                            parentInc != null,
                                                                            support.secondSplits(),
                                                                            deaths.death(),
                                                                            deaths.firstDies(),
                                                                            support.supporterGiven(),
                                                                            null,
                                                                            false,
                                                                            null,
                                                                            deaths.survivorDeath(),
                                                                            null,
                                                                            support.bothSupport());
                                                                });
                                            });
                        }));
    }

    /**
     * Every dependant's claims given, whoever claims each of their amounts (nobody, or either person), as a request
     * names them, given to both sides alike: a name the law doesn't allow is refused by both, for the same fields.
     */
    private static Arbitrary<Household> withExplicitClaims(Household h) {
        return switch (h) {
            case Household.Pair(var first, var second) ->
                bothAlone(first, second, PersonalTaxGenerators::withExplicitClaims);
            case Household.Single(var person) -> {
                var slots = openSlots(
                        person.childAge() != null,
                        person.firstChildClaims() == null,
                        person.secondChildAge() != null,
                        person.secondChildClaims() == null,
                        person.adultDependantIncome() != null,
                        person.firstAdultClaims() == null,
                        person.secondAdultDependantIncome() != null,
                        person.secondAdultClaims() == null);
                yield claimsDraw(
                                slots,
                                new boolean[] {
                                    person.childInfirm(),
                                    person.secondChildInfirm(),
                                    person.effectiveAdultInfirm(),
                                    person.effectiveSecondAdultInfirm()
                                },
                                new boolean[] {
                                    person.childDisabled(),
                                    person.secondChildDisabled(),
                                    person.adultDependantDisabled(),
                                    person.secondAdultDependantDisabled()
                                },
                                List.of(List.of(), List.of(), List.of(), List.of()),
                                false)
                        .map(claims -> {
                            var drawn = person.toBuilder()
                                    .firstChildClaims(pick(claims, 0, person.firstChildClaims()))
                                    .secondChildClaims(pick(claims, 1, person.secondChildClaims()))
                                    .firstAdultClaims(pick(claims, 2, person.firstAdultClaims()))
                                    .secondAdultClaims(pick(claims, 3, person.secondAdultClaims()))
                                    .build();
                            return (Household) new Household.Single(drawn);
                        });
            }
            case Household.Couple(var couple) -> {
                var first = couple.first();
                var slots = openSlots(
                        couple.childAge() != null,
                        first.firstChildClaims() == null,
                        first.secondChildAge() != null,
                        first.secondChildClaims() == null,
                        couple.parentIncome() != null,
                        first.firstAdultClaims() == null,
                        couple.secondParentIncome() != null,
                        first.secondAdultClaims() == null);
                yield claimsDraw(
                                slots,
                                new boolean[] {
                                    couple.childInfirm(),
                                    first.secondChildInfirm(),
                                    first.effectiveAdultInfirm(),
                                    first.effectiveSecondAdultInfirm()
                                },
                                new boolean[] {
                                    first.childDisabled(),
                                    first.secondChildDisabled(),
                                    couple.parentDisabled(),
                                    couple.secondParentDisabled()
                                },
                                List.of(
                                        claimantsFor(couple.childToFirst()),
                                        claimantsFor(couple.secondChildToFirst()),
                                        List.of(PersonalTaxCase.Claimant.FIRST),
                                        List.of(PersonalTaxCase.Claimant.FIRST)),
                                true)
                        .map(claims -> {
                            var drawnFirst = first.toBuilder()
                                    .firstChildClaims(pick(claims, 0, first.firstChildClaims()))
                                    .secondChildClaims(pick(claims, 1, first.secondChildClaims()))
                                    .firstAdultClaims(pick(claims, 2, first.firstAdultClaims()))
                                    .secondAdultClaims(pick(claims, 3, first.secondAdultClaims()))
                                    .build();
                            var drawn = new CoupleCase(
                                    drawnFirst,
                                    couple.second(),
                                    couple.splitShare(),
                                    couple.firstSupports(),
                                    couple.parentIncome(),
                                    couple.childAge(),
                                    couple.childInfirm(),
                                    couple.secondInfirm(),
                                    couple.parentDisabled(),
                                    couple.secondSplits(),
                                    couple.death(),
                                    couple.firstDies(),
                                    couple.supporterGiven(),
                                    couple.secondParentIncome(),
                                    couple.secondParentDisabled(),
                                    couple.childToFirst(),
                                    couple.survivorDeath(),
                                    couple.secondChildToFirst(),
                                    couple.bothSupport());
                            return (Household) new Household.Couple(drawn);
                        });
            }
        };
    }

    /**
     * The elections the request would otherwise leave to the engine's rules, drawn and given to both sides (docs/
     * testing.md, A calculator, complete, (11)): the spouse amount (s. 118(1)(a) "may be deducted") of one supporting
     * their spouse, declined beside their (b); and for salary owed at death the s. 70(2) election, and with it the
     * final return's s. 118.93 claims and the separate return's (a) or (b) (s. 70(2)(c), s. 118(4)(a)). The separate
     * return's claim is one the returns can file: (a) beside the final return's (a); beside its (b), (b) for the same
     * dependant or (a); beside neither, neither or (a).
     */
    private static Arbitrary<Household> withElections(Household h) {
        return switch (h) {
            case Household.Pair(var first, var second) ->
                bothAlone(first, second, PersonalTaxGenerators::withElections);
            case Household.Single(var person) -> {
                boolean supports = PersonalTaxModel.supportsSpouse(person);
                yield elections(person, person, PersonalTaxCase.Claimant.FIRST, supports)
                        .flatMap(d -> provincial(d, PersonalTaxCase.Claimant.FIRST, supports))
                        .flatMap(d -> separateReturnClaims(d, refusedWithoutClaims(d.person())))
                        .map(d -> (Household) new Household.Single(d.person()));
            }
            case Household.Couple(var couple) ->
                elections(couple.first(), couple.first(), PersonalTaxCase.Claimant.FIRST, couple.firstSupportsSpouse())
                        .flatMap(first -> elections(
                                        first.holder(),
                                        couple.second(),
                                        PersonalTaxCase.Claimant.SECOND,
                                        couple.secondSupportsSpouse())
                                .map(second -> couple.withPeople(second.holder(), second.person())))
                        .flatMap(elected -> provincial(
                                        new Elected(elected.first(), elected.first()),
                                        PersonalTaxCase.Claimant.FIRST,
                                        elected.firstSupportsSpouse())
                                .flatMap(first -> provincial(
                                                new Elected(first.holder(), elected.second()),
                                                PersonalTaxCase.Claimant.SECOND,
                                                elected.secondSupportsSpouse())
                                        .map(second -> elected.withPeople(second.holder(), second.person()))))
                        .flatMap(elected -> {
                            boolean refused = refusedWithoutClaims(elected);
                            return separateReturnClaims(new Elected(elected.first(), elected.first()), refused)
                                    .flatMap(first -> separateReturnClaims(
                                                    new Elected(first.holder(), elected.second()), refused)
                                            .map(second -> elected.withPeople(second.holder(), second.person())));
                        })
                        .map(Household.Couple::new);
        };
    }

    /** Each of two not a couple drawn as one alone. */
    private static Arbitrary<Household> bothAlone(
            PersonalTaxCase first,
            PersonalTaxCase second,
            java.util.function.Function<Household, Arbitrary<Household>> draw) {
        return draw.apply(new Household.Single(first))
                .flatMap(a -> draw.apply(new Household.Single(second)).map(b -> (Household)
                        new Household.Pair(((Household.Single) a).person(), ((Household.Single) b).person())));
    }

    /** A person's elections drawn, and the dependants' claims (on {@code holder}, the first's) with them. */
    private record Elected(PersonalTaxCase holder, PersonalTaxCase person) {}

    private static Arbitrary<Elected> elections(
            PersonalTaxCase holder, PersonalTaxCase person, PersonalTaxCase.Claimant me, boolean supports) {
        var slots = slotClaims(holder);
        int claimsB = -1;
        for (int i = 0; i < slots.size(); i++) {
            var claims = slots.get(i);
            if (claims != null && claims.eligibleDependantClaimant() == me) {
                claimsB = i;
            }
        }
        boolean mayClaimA = supports && claimsB < 0;
        int b = claimsB;
        boolean open = person.claimsSpouseAmount() == null && supports;
        Arbitrary<Boolean> spouse = open && mayClaimA
                ? Arbitraries.of(true, false)
                : Arbitraries.just(Boolean.TRUE.equals(person.claimsSpouseAmount()));
        return spouse.flatMap(claimsA -> {
            var claimed = open ? person.toBuilder().claimsSpouseAmount(claimsA).build() : person;
            boolean finalClaimsA = mayClaimA && claimsA;
            // An election the case already makes (a Part B draw) keeps its claims; the separate return's (a) or (b)
            // is drawn beside it all the same.
            boolean given = Boolean.TRUE.equals(claimed.electsRightsOrThings());
            boolean owedOpen = claimed.employmentOwedAtDeath().signum() > 0
                    && (claimed.electsRightsOrThings() == null || given)
                    && (given || (claimed.finalReturnClaims() == null && claimed.rightsOrThingsClaims() == null))
                    && claimed.rightsOrThingsClaimsSpouseAmount() == null;
            if (!owedOpen) {
                return Arbitraries.just(new Elected(me == PersonalTaxCase.Claimant.FIRST ? claimed : holder, claimed));
            }
            Arbitrary<Optional<Boolean>> separateA = finalClaimsA
                    ? Arbitraries.just(Optional.of(true))
                    : supports
                            ? Arbitraries.of(Optional.of(true), Optional.of(false))
                            : Arbitraries.just(Optional.of(false));
            // The final return's disability and medical lines in full (left here for separateReturnClaims to fill
            // as the request's convention would) or none.
            Arbitrary<@Nullable BigDecimal> inFullOrNone = Arbitraries.frequencyOf(
                    Tuple.of(3, Arbitraries.just(null)), Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)));
            return Combinators.combine(
                            given ? Arbitraries.just(true) : chance(2, 1),
                            separateA,
                            inFullOrNone,
                            inFullOrNone,
                            inFullOrNone)
                    .as((elected, rotA, disability, medical, s110) -> {
                        if (!elected) {
                            var notElected = claimed.toBuilder()
                                    .electsRightsOrThings(false)
                                    .build();
                            return new Elected(me == PersonalTaxCase.Claimant.FIRST ? notElected : holder, notElected);
                        }
                        boolean separateClaimsA = rotA.orElseThrow();
                        var finalClaims = PersonalTaxCase.SeparateReturnClaims.builder()
                                .disabilityAmount(disability)
                                .disabilityAmountTransferredFromDependant(disability)
                                .ontarioDisabilityAmount(disability)
                                .ontarioDependantDisabilityAmount(disability)
                                .allowableMedicalExpenses(medical)
                                .ontarioMedicalExpenses(medical)
                                .otherPaymentsDeduction(s110)
                                .treatyExemptDeduction(s110)
                                .usSocialSecurityDeduction(s110)
                                .build();
                        var electedCase = claimed.toBuilder()
                                .electsRightsOrThings(true)
                                .finalReturnClaims(given ? claimed.finalReturnClaims() : finalClaims)
                                .rightsOrThingsClaimsSpouseAmount(separateClaimsA)
                                .build();
                        var newHolder = me == PersonalTaxCase.Claimant.FIRST ? electedCase : holder;
                        if (!separateClaimsA && b >= 0) {
                            var claims = java.util.Objects.requireNonNull(slots.get(b));
                            newHolder = withSlotClaims(
                                    newHolder,
                                    b,
                                    claims.toBuilder()
                                            .rightsOrThingsEligibleDependantClaimant(me)
                                            .build());
                            if (me == PersonalTaxCase.Claimant.FIRST) {
                                electedCase = newHolder;
                            }
                        }
                        return new Elected(newHolder, electedCase);
                    });
        });
    }

    /**
     * An elected separate return's claims of the amounts s. 118.93 caps across both returns: each listed line and its
     * gifts claim all that the request's convention leaves it ({@link RightsOrThingsModel#leftForSeparateReturn}), nil,
     * a part of it, or left out (the convention's to fill, the gifts the calculator's election within it); the tuition
     * lines nil. Beside them the final return's claims ({@link FinalClaimsDrawn}): every listed line given as the
     * convention fills it beside the separate return's claims so drawn ({@link RightsOrThingsModel#finalReturn}); as
     * {@link #elections} drew them, lines left out; absent beside the separate return's; or given beside the separate
     * return's absent. Both returns' claims left out is {@link #claimsLeftToTheCalculator}'s. A line the case already
     * gives is kept. A household the model refuses with no claims given ({@code refused}, {@link
     * #refusedWithoutClaims}) has none drawn or filled: the entitlement a claim is held to is worked from a return its
     * request can't file, so the two sides' claim refusals beside the request's own would compare nothing; its final
     * return's claims are given with every line left out and its separate return's absent (both absent, the model's
     * s. 118.93 refusals have no final return to work and fail as an election left open).
     */
    private static Arbitrary<Elected> separateReturnClaims(Elected e, boolean refused) {
        var person = e.person();
        if (!Boolean.TRUE.equals(person.electsRightsOrThings())) {
            return Arbitraries.just(e);
        }
        if (refused) {
            var unclaimed = unclaimed(person);
            return Arbitraries.just(new Elected(e.holder().equals(person) ? unclaimed : e.holder(), unclaimed));
        }
        var given = person.rightsOrThingsClaims() == null
                ? PersonalTaxCase.SeparateReturnClaims.builder().build()
                : person.rightsOrThingsClaims();
        PersonalTaxCase.SeparateReturnClaims left;
        try {
            left = RightsOrThingsModel.leftForSeparateReturn(person);
        } catch (IllegalStateException open) {
            // An election the case leaves open (the separate return's (a) or (b), or both returns' claims): the
            // comparison reports it open rather than comparing the case, so its claims are left as they are.
            return Arbitraries.just(e);
        }
        Arbitrary<PersonalTaxCase.SeparateReturnClaims> federal = Combinators.combine(
                        lineClaim(given.disabilityAmount(), left.disabilityAmount()),
                        lineClaim(
                                given.disabilityAmountTransferredFromDependant(),
                                left.disabilityAmountTransferredFromDependant()),
                        lineClaim(given.allowableMedicalExpenses(), left.allowableMedicalExpenses()),
                        lineClaim(given.canadaEmploymentAmount(), left.canadaEmploymentAmount()),
                        lineClaim(given.pensionAmount(), left.pensionAmount()),
                        lineClaim(given.cppEiAmounts(), left.cppEiAmounts()),
                        lineClaim(given.adoptionExpenses(), left.adoptionExpenses()),
                        lineClaim(given.homeBuyersAmount(), left.homeBuyersAmount()))
                .as((dis, depDis, med, employment, pension, cppEi, adoption, homeBuyers) -> given.toBuilder()
                        .disabilityAmount(dis)
                        .disabilityAmountTransferredFromDependant(depDis)
                        .allowableMedicalExpenses(med)
                        .canadaEmploymentAmount(employment)
                        .pensionAmount(pension)
                        .cppEiAmounts(cppEi)
                        .adoptionExpenses(adoption)
                        .homeBuyersAmount(homeBuyers)
                        .build());
        Arbitrary<PersonalTaxCase.SeparateReturnClaims> claims = Combinators.combine(
                        federal,
                        lineClaim(given.giftsClaimed(), left.giftsClaimed()),
                        lineClaim(given.ontarioDisabilityAmount(), left.ontarioDisabilityAmount()),
                        lineClaim(given.ontarioDependantDisabilityAmount(), left.ontarioDependantDisabilityAmount()),
                        lineClaim(given.ontarioMedicalExpenses(), left.ontarioMedicalExpenses()),
                        lineClaim(given.ontarioPensionAmount(), left.ontarioPensionAmount()),
                        lineClaim(given.ontarioCppEiAmounts(), left.ontarioCppEiAmounts()),
                        lineClaim(given.ontarioAdoptionExpenses(), left.ontarioAdoptionExpenses()))
                .as((fed, gifts, onDis, onDepDis, onMed, onPension, onCppEi, onAdoption) -> fed.toBuilder()
                        .giftsClaimed(gifts)
                        .ontarioDisabilityAmount(onDis)
                        .ontarioDependantDisabilityAmount(onDepDis)
                        .ontarioMedicalExpenses(onMed)
                        .ontarioPensionAmount(onPension)
                        .ontarioCppEiAmounts(onCppEi)
                        .ontarioAdoptionExpenses(onAdoption)
                        .tuitionAmount(orNil(given.tuitionAmount()))
                        .tuitionTransferredFromChild(orNil(given.tuitionTransferredFromChild()))
                        .ontarioTuitionAmount(orNil(given.ontarioTuitionAmount()))
                        .build())
                .flatMap(withProv -> {
                    boolean hasS110 = given.otherPaymentsDeduction() != null
                            || given.treatyExemptDeduction() != null
                            || given.usSocialSecurityDeduction() != null
                            || (left.otherPaymentsDeduction() != null
                                    && left.otherPaymentsDeduction().signum() > 0)
                            || (left.treatyExemptDeduction() != null
                                    && left.treatyExemptDeduction().signum() > 0)
                            || (left.usSocialSecurityDeduction() != null
                                    && left.usSocialSecurityDeduction().signum() > 0);
                    if (!hasS110) {
                        return Arbitraries.just(withProv);
                    }
                    return Combinators.combine(
                                    lineClaim(given.otherPaymentsDeduction(), left.otherPaymentsDeduction()),
                                    lineClaim(given.treatyExemptDeduction(), left.treatyExemptDeduction()),
                                    lineClaim(given.usSocialSecurityDeduction(), left.usSocialSecurityDeduction()))
                            .as((otherPay, treaty, usSs) -> withProv.toBuilder()
                                    .otherPaymentsDeduction(otherPay)
                                    .treatyExemptDeduction(treaty)
                                    .usSocialSecurityDeduction(usSs)
                                    .build());
                });
        Arbitrary<FinalClaimsDrawn> finalClaims = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(FinalClaimsDrawn.FILLED)),
                Tuple.of(2, Arbitraries.just(FinalClaimsDrawn.AS_ELECTED)),
                Tuple.of(1, Arbitraries.just(FinalClaimsDrawn.ABSENT)),
                Tuple.of(1, Arbitraries.just(FinalClaimsDrawn.SEPARATE_RETURNS_ABSENT)));
        return Combinators.combine(claims, finalClaims).as((drawn, onFinal) -> {
            var asElected = person.finalReturnClaims() == null
                    ? PersonalTaxCase.SeparateReturnClaims.builder().build()
                    : person.finalReturnClaims();
            var withSeparate = person.toBuilder().rightsOrThingsClaims(drawn).build();
            var withClaims = switch (onFinal) {
                case FILLED ->
                    withSeparate.toBuilder()
                            .finalReturnClaims(RightsOrThingsModel.finalReturn(withSeparate)
                                    .finalReturnClaims())
                            .build();
                case AS_ELECTED ->
                    withSeparate.toBuilder().finalReturnClaims(asElected).build();
                case ABSENT -> withSeparate.toBuilder().finalReturnClaims(null).build();
                case SEPARATE_RETURNS_ABSENT ->
                    person.toBuilder()
                            .finalReturnClaims(asElected)
                            .rightsOrThingsClaims(null)
                            .build();
            };
            boolean first = e.holder().equals(person);
            return new Elected(first ? withClaims : e.holder(), withClaims);
        });
    }

    /**
     * Whether the model refuses the person's request for a field other than the s. 118.93 claims, with no claims given
     * ({@link #unclaimed}); an election the case leaves open, not refused here (the comparison reports it open).
     */
    private static boolean refusedWithoutClaims(PersonalTaxCase person) {
        if (!Boolean.TRUE.equals(person.electsRightsOrThings())) {
            return false;
        }
        try {
            return PersonalTaxModel.refusals(unclaimed(person)).stream().anyMatch(f -> !isClaimField(f));
        } catch (IllegalStateException open) {
            return false;
        }
    }

    /** The same for a couple, either person's request refused for a field other than the claims. */
    private static boolean refusedWithoutClaims(CoupleCase couple) {
        if (!Boolean.TRUE.equals(couple.first().electsRightsOrThings())
                && !Boolean.TRUE.equals(couple.second().electsRightsOrThings())) {
            return false;
        }
        try {
            return couple.withPeople(unclaimed(couple.first()), unclaimed(couple.second())).refusals().stream()
                    .anyMatch(f -> !isClaimField(f.replaceFirst("^people\\[\\d+]\\.", "")));
        } catch (IllegalStateException open) {
            return false;
        }
    }

    private static boolean isClaimField(String field) {
        return field.startsWith("finalReturnClaims") || field.startsWith("rightsOrThingsReturn");
    }

    /** An elected person with no s. 118.93 claim given: the final return's every line left out, no separate claims. */
    private static PersonalTaxCase unclaimed(PersonalTaxCase person) {
        if (!Boolean.TRUE.equals(person.electsRightsOrThings())) {
            return person;
        }
        return person.toBuilder()
                .finalReturnClaims(
                        PersonalTaxCase.SeparateReturnClaims.builder().build())
                .rightsOrThingsClaims(null)
                .build();
    }

    /** How a deceased's final return's s. 118.93 claims are drawn beside the separate return's. */
    private enum FinalClaimsDrawn {
        /** Every listed line given as the request's convention fills it. */
        FILLED,
        /** As {@link #elections} drew them: lines left out. */
        AS_ELECTED,
        /** Absent, the separate return's given. */
        ABSENT,
        /** As {@link #elections} drew them, the separate return's absent. */
        SEPARATE_RETURNS_ABSENT
    }

    /** A line's claim: one given kept, else all of {@code left}, nil, a part of it, or left out (null). */
    private static Arbitrary<@Nullable BigDecimal> lineClaim(@Nullable BigDecimal given, @Nullable BigDecimal left) {
        if (given != null) {
            return Arbitraries.just(given);
        }
        if (left == null || left.signum() <= 0) {
            return Arbitraries.frequencyOf(
                    Tuple.of(3, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(1, Arbitraries.just(null)));
        }
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(left)),
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, partOf(left, 100)),
                Tuple.of(1, Arbitraries.just(null)));
    }

    private static BigDecimal orNil(@Nullable BigDecimal given) {
        return given == null ? BigDecimal.ZERO : given;
    }

    /**
     * One return's Ontario choice: s. 9(3) ({@code spouse}), or s. 9(4) for the dependant in {@code slot}, or neither.
     */
    private record ProvincialChoice(boolean spouse, int slot) {}

    /**
     * Ontario's s. 9(3) or (4), the person's own on the entitlements the federal claim leaves (docs/model/
     * personal-tax.md), drawn for the final return and an elected separate return: most often the federal claim's
     * counterpart; else s. 9(3) for one supporting their spouse, or s. 9(4) for another dependant, which the
     * entitlements may refuse (both sides compared on it). A federal claim of (a) on the final return leaves s. 9(3)
     * alone. A dependant another names for s. 9(4) is left out (s. 118(4)(b), one for each).
     */
    private static Arbitrary<Elected> provincial(Elected e, PersonalTaxCase.Claimant me, boolean supports) {
        var person = e.person();
        var slots = slotClaims(e.holder());
        boolean given = person.claimsProvincialSpouseAmount() != null;
        int federalB = -1;
        int separateB = -1;
        for (int i = 0; i < slots.size(); i++) {
            var claims = slots.get(i);
            if (claims != null) {
                given |= claims.provincialEligibleDependantClaimant() == me;
                federalB = claims.eligibleDependantClaimant() == me ? i : federalB;
                separateB = claims.rightsOrThingsEligibleDependantClaimant() == me ? i : separateB;
            }
        }
        boolean claimsA = supports && federalB < 0 && Boolean.TRUE.equals(person.claimsSpouseAmount());
        // A s. 9(4) already named leaves s. 9(3) to be given, declined: every election is drawn (C).
        Arbitrary<Optional<ProvincialChoice>> onFinal = given
                ? Arbitraries.just(
                        person.claimsProvincialSpouseAmount() == null
                                ? Optional.of(new ProvincialChoice(false, -1))
                                : Optional.empty())
                : claimsA
                        ? Arbitraries.just(Optional.of(new ProvincialChoice(true, -1)))
                        : provincialChoices(slots, me, supports, federalB, false);
        boolean separate = Boolean.TRUE.equals(person.electsRightsOrThings())
                && person.rightsOrThingsClaimsProvincialSpouseAmount() == null
                && slots.stream()
                        .noneMatch(c -> c != null && c.rightsOrThingsProvincialEligibleDependantClaimant() == me);
        boolean separateNamed = Boolean.TRUE.equals(person.electsRightsOrThings())
                && person.rightsOrThingsClaimsProvincialSpouseAmount() == null
                && !separate;
        Arbitrary<Optional<ProvincialChoice>> onSeparate = !separate
                ? Arbitraries.just(separateNamed ? Optional.of(new ProvincialChoice(false, -1)) : Optional.empty())
                : Boolean.TRUE.equals(person.rightsOrThingsClaimsSpouseAmount())
                        ? Arbitraries.frequencyOf(
                                Tuple.of(4, Arbitraries.just(Optional.of(new ProvincialChoice(true, -1)))),
                                Tuple.of(1, provincialChoices(slots, me, false, -1, true)))
                        : provincialChoices(slots, me, supports, separateB, true);
        return Combinators.combine(onFinal, onSeparate).as((fin, sep) -> {
            var holder = e.holder();
            var drawn = person;
            // s. 9(3) declined is always given beside a s. 9(4) named: the request refuses one without it, a rule of
            // its shape the model doesn't work (it works the refusals the law or the Scope makes).
            if (fin.isPresent()) {
                drawn = drawn.toBuilder()
                        .claimsProvincialSpouseAmount(fin.get().spouse())
                        .build();
            }
            if (sep.isPresent()) {
                drawn = drawn.toBuilder()
                        .rightsOrThingsClaimsProvincialSpouseAmount(sep.get().spouse())
                        .build();
            }
            if (me == PersonalTaxCase.Claimant.FIRST) {
                holder = drawn;
            }
            if (fin.isPresent() && fin.get().slot() >= 0) {
                int slot = fin.get().slot();
                holder = withSlotClaims(
                        holder,
                        slot,
                        java.util.Objects.requireNonNull(slotClaims(holder).get(slot)).toBuilder()
                                .provincialEligibleDependantClaimant(me)
                                .build());
            }
            if (sep.isPresent() && sep.get().slot() >= 0) {
                int slot = sep.get().slot();
                holder = withSlotClaims(
                        holder,
                        slot,
                        java.util.Objects.requireNonNull(slotClaims(holder).get(slot)).toBuilder()
                                .rightsOrThingsProvincialEligibleDependantClaimant(me)
                                .build());
            }
            return new Elected(holder, me == PersonalTaxCase.Claimant.FIRST ? holder : drawn);
        });
    }

    private static Arbitrary<Optional<ProvincialChoice>> provincialChoices(
            List<PersonalTaxCase.@Nullable DependantClaims> slots,
            PersonalTaxCase.Claimant me,
            boolean supports,
            int federalB,
            boolean separate) {
        var choices = new ArrayList<Tuple.Tuple2<Integer, Arbitrary<Optional<ProvincialChoice>>>>();
        choices.add(Tuple.of(4, Arbitraries.just(Optional.of(new ProvincialChoice(false, federalB)))));
        if (supports) {
            choices.add(Tuple.of(1, Arbitraries.just(Optional.of(new ProvincialChoice(true, -1)))));
        }
        for (int i = 0; i < slots.size(); i++) {
            var claims = slots.get(i);
            if (claims == null || i == federalB) {
                continue;
            }
            var other = separate
                    ? claims.rightsOrThingsProvincialEligibleDependantClaimant()
                    : claims.provincialEligibleDependantClaimant();
            if (other == null || other == me) {
                choices.add(Tuple.of(1, Arbitraries.just(Optional.of(new ProvincialChoice(false, i)))));
            }
        }
        if (choices.size() == 1 && !supports && federalB < 0) {
            // Nothing to choose: no spouse supported and no dependant; declined, given (every election drawn).
            return Arbitraries.just(Optional.of(new ProvincialChoice(false, -1)));
        }
        return Arbitraries.frequencyOf(choices.toArray(Tuple.Tuple2[]::new));
    }

    private static List<PersonalTaxCase.@Nullable DependantClaims> slotClaims(PersonalTaxCase holder) {
        var slots = new ArrayList<PersonalTaxCase.@Nullable DependantClaims>();
        slots.add(holder.firstChildClaims());
        slots.add(holder.secondChildClaims());
        slots.add(holder.firstAdultClaims());
        slots.add(holder.secondAdultClaims());
        return slots;
    }

    private static PersonalTaxCase withSlotClaims(
            PersonalTaxCase holder, int slot, PersonalTaxCase.DependantClaims claims) {
        var b = holder.toBuilder();
        switch (slot) {
            case 0 -> b.firstChildClaims(claims);
            case 1 -> b.secondChildClaims(claims);
            case 2 -> b.firstAdultClaims(claims);
            default -> b.secondAdultClaims(claims);
        }
        return b.build();
    }

    private static boolean[] openSlots(
            boolean child1,
            boolean child1Open,
            boolean child2,
            boolean child2Open,
            boolean adult1,
            boolean adult1Open,
            boolean adult2,
            boolean adult2Open) {
        return new boolean[] {child1 && child1Open, child2 && child2Open, adult1 && adult1Open, adult2 && adult2Open};
    }

    private static PersonalTaxCase.@Nullable DependantClaims pick(
            List<Optional<PersonalTaxCase.DependantClaims>> claims,
            int slot,
            PersonalTaxCase.@Nullable DependantClaims given) {
        return claims.get(slot).orElse(given);
    }

    /**
     * A couple's dependant's claimants as the household gives them to the engine: a child assigned to one of them is
     * that one's alone, else either's; a parent the first's (each supporting them, s. 118(6)).
     */
    private static List<PersonalTaxCase.Claimant> claimantsFor(@Nullable Boolean toFirst) {
        if (toFirst == null) {
            return List.of();
        }
        return List.of(toFirst ? PersonalTaxCase.Claimant.FIRST : PersonalTaxCase.Claimant.SECOND);
    }

    private static Arbitrary<List<Optional<PersonalTaxCase.DependantClaims>>> claimsDraw(
            boolean[] open,
            boolean[] infirm,
            boolean[] disabled,
            List<List<PersonalTaxCase.Claimant>> claimants,
            boolean couple) {
        var claimant = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(Optional.<PersonalTaxCase.Claimant>empty())),
                Tuple.of(2, Arbitraries.just(Optional.of(PersonalTaxCase.Claimant.FIRST))),
                Tuple.of(couple ? 2 : 0, Arbitraries.just(Optional.of(PersonalTaxCase.Claimant.SECOND))));
        // The amount for an eligible dependant named less often: s. 118(4)(a) allows one, and a couple only in a year
        // of a death, a union or a separation (s. 118(1)(b)(i)).
        var eligible = Arbitraries.frequencyOf(
                Tuple.of(6, Arbitraries.just(Optional.<PersonalTaxCase.Claimant>empty())),
                Tuple.of(2, Arbitraries.just(Optional.of(PersonalTaxCase.Claimant.FIRST))),
                Tuple.of(couple ? 2 : 0, Arbitraries.just(Optional.of(PersonalTaxCase.Claimant.SECOND))));
        return all(4, i -> {
            if (!open[i]) {
                return Arbitraries.just(Optional.<PersonalTaxCase.DependantClaims>empty());
            }
            return Combinators.combine(eligible, claimant, claimant).as((dependant, caregiver, disability) -> {
                var b = PersonalTaxCase.DependantClaims.builder().claimantIds(claimants.get(i));
                dependant.ifPresent(b::eligibleDependantClaimant);
                if (infirm[i]) {
                    caregiver.ifPresent(b::caregiverClaimant);
                }
                if (disabled[i]) {
                    disability.ifPresent(b::disabilityClaimant);
                }
                return Optional.of(b.build());
            });
        });
    }
}
