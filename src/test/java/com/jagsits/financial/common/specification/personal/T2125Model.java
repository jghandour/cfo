package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Form T2125, one per business, and the T1's self-employment lines (13499 to 13900, line 27), written from the Income
 * Tax Act without the engine.
 *
 * <p>Sources: the Act as stored (src/test/resources/law/ita-2026-11-12.xml, read 2026-12-14): s. 3, s. 9(1), (2), s.
 * 11(1), s. 18(1)(a), (h), s. 18(12), s. 67.1(1), (1.1), (5) "specified percentage", s. 249.1(1); Form T2125 (2025)
 * (src/test/resources/forms/t2125-2025.txt) for its lines and their arithmetic, Parts 3A to 4 and 7, and the T1 (2025)
 * (forms/t1-2025.txt) lines 13499 to 13900 and 27; Guide T4002 (2025) (forms/t4002-2025.txt), line 8523 written at the
 * deductible part.
 *
 * <p>Facts the law asks that the request can't express: whether more than half of a business's gross revenue is rent
 * from land or buildings (CPP Act s. 14(a) leaves such a business out of the self-employed earnings): none is; whether
 * a meal's amount paid is more than is reasonable (s. 67.1(1)(b), (1.1)(b)), or falls under one of s. 67.1(2)'s
 * exceptions: none does; and a long-haul truck driver's meals are each in an eligible travel period (s. 67.1(5)).
 */
public final class T2125Model {

    private T2125Model() {}

    /**
     * One T2125's lines, each at the cent: Part 3A or 3B's subtotal (3C or 3J), the quick method's government
     * assistance (3F or 3M) and the adjusted gross sales or fees (3G or 3N, line 8000); Part 3C's 3O and line 8299; Part
     * 3D's 3P, 3V, 8518 and 8519; Part 4's 4A, 8523, 9368 and 9369; Part 5's 5D; Part 7's 7J to 7P; lines 9945 and
     * 9946.
     */
    public record Lines(
            BigDecimal subtotal,
            BigDecimal quickMethodAssistance,
            BigDecimal adjustedGrossSales,
            BigDecimal line8000,
            BigDecimal line3O,
            BigDecimal line8299,
            BigDecimal line3P,
            BigDecimal line3V,
            BigDecimal line8518,
            BigDecimal line8519,
            BigDecimal line4A,
            BigDecimal line8523,
            BigDecimal line9368,
            BigDecimal line9369,
            BigDecimal line5D,
            BigDecimal line7J,
            BigDecimal line7K,
            BigDecimal line7L,
            BigDecimal line7M,
            BigDecimal line7N,
            BigDecimal line7O,
            BigDecimal line7P,
            BigDecimal line9945,
            BigDecimal line9946) {}

    /** The form's lines in order, each business's work. */
    public static Lines lines(PersonalTaxCase.T2125 b) {
        BigDecimal subtotal = b.grossSales().subtract(b.salesTaxAndAdjustments());
        BigDecimal assistance = b.quickMethodTaxCollected().subtract(b.quickMethodTaxRemitted());
        BigDecimal line8000 = subtotal.add(assistance);
        BigDecimal line3O = b.reservesDeductedLastYear().add(b.otherIncome());
        BigDecimal line8299 = line8000.add(line3O);
        BigDecimal line3V = b.openingInventory()
                .add(b.purchases())
                .add(b.directWageCosts())
                .add(b.subcontracts())
                .add(b.otherCosts());
        BigDecimal line8518 = line3V.subtract(b.closingInventory());
        BigDecimal line8519 = line8299.subtract(line8518);
        BigDecimal line4A = grossForPartFour(b, line8299, line8519);
        BigDecimal line8523 = mealsAndEntertainment(b);
        BigDecimal line9368 = expenses(b, line8523);
        BigDecimal line9369 = line4A.subtract(line9368);
        // No partnership: Part 5's 5A is line 9369, with nothing to add (5B, 9974) or deduct (9943).
        BigDecimal line5D = line9369;
        WorkSpace workSpace = workSpace(b, line5D);
        return new Lines(
                subtotal,
                assistance,
                line8000,
                line8000,
                line3O,
                line8299,
                line8299,
                line3V,
                line8518,
                line8519,
                line4A,
                line8523,
                line9368,
                line9369,
                line5D,
                b.workSpaceInHomeExpenses(),
                b.workSpaceInHomeCapitalCostAllowance(),
                b.workSpaceInHomeCarriedForward(),
                workSpace.available(),
                workSpace.income(),
                workSpace.carriedForward(),
                workSpace.claim(),
                workSpace.claim(),
                line5D.subtract(workSpace.claim()));
    }

    /**
     * Part 4's 4A: a business's or a commission's gross profit (line 8519, Part 3D "If you have business income"), a
     * profession's gross income (line 8299: Part 3D is for business income alone).
     */
    private static BigDecimal grossForPartFour(PersonalTaxCase.T2125 b, BigDecimal line8299, BigDecimal line8519) {
        return b.type() == PersonalTaxCase.T2125.Type.PROFESSIONAL ? line8299 : line8519;
    }

    /**
     * Line 8523: s. 67.1(1) deems the amount paid for food, beverages and entertainment 50 per cent of it "for the
     * purposes of this Act", so the deductible amount, and (1.1) a long-haul truck driver's food and beverages the
     * specified percentage; the line once, to the cent.
     */
    static BigDecimal mealsAndEntertainment(PersonalTaxCase.T2125 b) {
        var fed = PersonalReferenceData.latestFederal();
        return PersonalTaxModel.line(b.mealsAndEntertainment()
                .multiply(fed.mealsAndEntertainmentDeductibleShare())
                .add(b.longHaulTruckDriverMeals().multiply(fed.longHaulTruckDriverMealsDeductibleShare())));
    }

    /** Line 9368, Part 4's amounts 4B to 4V. */
    private static BigDecimal expenses(PersonalTaxCase.T2125 b, BigDecimal line8523) {
        return b.advertising()
                .add(line8523)
                .add(b.badDebts())
                .add(b.insurance())
                .add(b.interestAndBankCharges())
                .add(b.businessTaxesLicencesAndMemberships())
                .add(b.officeExpenses())
                .add(b.officeStationeryAndSupplies())
                .add(b.professionalFees())
                .add(b.managementAndAdministrationFees())
                .add(b.rent())
                .add(b.repairsAndMaintenance())
                .add(b.salariesWagesAndBenefits())
                .add(b.propertyTaxes())
                .add(b.travelExpenses())
                .add(b.utilities())
                .add(b.fuelCosts())
                .add(b.deliveryFreightAndExpress())
                .add(b.motorVehicleExpenses())
                .add(b.capitalCostAllowance())
                .add(b.otherExpenses());
    }

    /** Part 7's 7M, 7N, 7O and 7P. */
    private record WorkSpace(BigDecimal available, BigDecimal income, BigDecimal carriedForward, BigDecimal claim) {}

    /**
     * s. 18(12): the work space's amounts otherwise deductible (7J, 7K) and those (c) deems so from the year before (7L)
     * are 7M; (b) holds the deduction to "the individual's income for the year from the business, computed without
     * reference to the amount and section 34.1", line 5D, nil below (7N: an income is never negative, a loss being
     * apart, s. 9(2)), and what (b) alone denies is carried to the next year ((c), 7O).
     */
    private static WorkSpace workSpace(PersonalTaxCase.T2125 b, BigDecimal line5D) {
        BigDecimal available = b.workSpaceInHomeExpenses()
                .add(b.workSpaceInHomeCapitalCostAllowance())
                .add(b.workSpaceInHomeCarriedForward());
        BigDecimal income = line5D.max(BigDecimal.ZERO);
        return new WorkSpace(available, income, available.subtract(income).max(BigDecimal.ZERO), available.min(income));
    }

    /** Each business's line 9946, the person's businesses in order. */
    public static List<BigDecimal> netIncomes(PersonalTaxCase c) {
        return c.businesses().stream().map(b -> lines(b).line9946()).toList();
    }

    /**
     * T1 line 27, lines 13500, 13700 and 13900 added: the year's T2125s netted, a loss from one business against
     * another's income.
     */
    public static BigDecimal netSelfEmploymentIncome(PersonalTaxCase c) {
        return sum(netIncomes(c), Function.identity());
    }

    /**
     * The businesses' incomes alone, each business a source (s. 3(a)), a loss from one not netted against another's
     * income (s. 63(3) "earned income" (c), s. 122.7(1) "working income" (c), s. 122.51(1) "eligible individual" (c)).
     */
    public static BigDecimal incomes(PersonalTaxCase c) {
        return sum(netIncomes(c), net -> net.max(BigDecimal.ZERO));
    }

    /** The businesses' losses (s. 9(2)), each business's alone, as a positive amount (s. 3(d), s. 111(8) E(a)). */
    public static BigDecimal losses(PersonalTaxCase c) {
        return sum(netIncomes(c), net -> net.negate().max(BigDecimal.ZERO));
    }

    /** The gross (line 8299) or net (line 9946) of the businesses of {@code type}, a T1 line's amount. */
    private static BigDecimal ofType(
            PersonalTaxCase c, PersonalTaxCase.T2125.Type type, Function<Lines, BigDecimal> line) {
        return c.businesses().stream()
                .filter(b -> b.type() == type)
                .map(b -> line.apply(lines(b)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal sum(List<BigDecimal> amounts, Function<BigDecimal, BigDecimal> each) {
        return amounts.stream().map(each).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The T1 line 27 key: "Net self-employment income", lines 22 to 26 added. */
    public static final String LINE_27 = "T1.27";

    /** Each T2125's lines' prefix, its index in the person's businesses. */
    public static final String T2125 = "T2125";

    /**
     * The T1's self-employment lines (each type's gross and net, line 27) and each T2125's, as {@code
     * T2125[<i>].<line>} under the 3A part's names (a profession's 3J, 3M and 3N as 3C, 3F and 3G), Part 3D's for a
     * business or a commission alone; Part 7's 7J to 7L are the request's own amounts, not keyed.
     */
    public static Map<String, String> lines(PersonalTaxCase c) {
        var out = new LinkedHashMap<String, String>();
        var business = PersonalTaxCase.T2125.Type.BUSINESS;
        var professional = PersonalTaxCase.T2125.Type.PROFESSIONAL;
        var commission = PersonalTaxCase.T2125.Type.COMMISSION;
        out.put("T1.13499", PersonalTaxModel.cents(ofType(c, business, Lines::line8299)));
        out.put("T1.13500", PersonalTaxModel.cents(ofType(c, business, Lines::line9946)));
        out.put("T1.13699", PersonalTaxModel.cents(ofType(c, professional, Lines::line8299)));
        out.put("T1.13700", PersonalTaxModel.cents(ofType(c, professional, Lines::line9946)));
        out.put("T1.13899", PersonalTaxModel.cents(ofType(c, commission, Lines::line8299)));
        out.put("T1.13900", PersonalTaxModel.cents(ofType(c, commission, Lines::line9946)));
        out.put(LINE_27, PersonalTaxModel.cents(netSelfEmploymentIncome(c)));
        for (int i = 0; i < c.businesses().size(); i++) {
            Lines l = lines(c.businesses().get(i));
            String at = T2125 + "[" + i + "].";
            put(out, at, "3C", l.subtotal());
            put(out, at, "3F", l.quickMethodAssistance());
            put(out, at, "3G", l.adjustedGrossSales());
            put(out, at, "8000", l.line8000());
            put(out, at, "3O", l.line3O());
            put(out, at, "8299", l.line8299());
            if (c.businesses().get(i).type() != PersonalTaxCase.T2125.Type.PROFESSIONAL) {
                // Part 3D, "If you have business income": a profession's has none.
                put(out, at, "3P", l.line3P());
                put(out, at, "3V", l.line3V());
                put(out, at, "8518", l.line8518());
                put(out, at, "8519", l.line8519());
            }
            put(out, at, "4A", l.line4A());
            put(out, at, "8523", l.line8523());
            put(out, at, "9368", l.line9368());
            put(out, at, "9369", l.line9369());
            put(out, at, "5D", l.line5D());
            put(out, at, "7M", l.line7M());
            put(out, at, "7N", l.line7N());
            put(out, at, "7O", l.line7O());
            put(out, at, "7P", l.line7P());
            put(out, at, "9945", l.line9945());
            put(out, at, "9946", l.line9946());
        }
        return out;
    }

    private static void put(Map<String, String> out, String at, String line, BigDecimal amount) {
        out.put(at + line, PersonalTaxModel.cents(amount));
    }
}
