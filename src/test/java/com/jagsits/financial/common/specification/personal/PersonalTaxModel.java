package com.jagsits.financial.common.specification.personal;

import com.jagsits.financial.common.Ratio;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The personal income tax return (T1) from the Income Tax Act, written without the engine: one person's total income
 * (line 15000), net income (23600) and taxable income (26000); the federal tax is FederalTaxModel's.
 *
 * <p>Sources: the Act as stored (src/test/resources/law/ita-2026-11-12.xml): s. 3, s. 5(2), s. 8(1), s. 38(a), s.
 * 60(e.1), s. 82(1)(a), (a.1) and (b), s. 104(21) and (27), s. 111(1)(a), (b), (1.1), (2), (3) and (8), s. 146(5), s.
 * 164(6)(b) to (f) with s. 9(2) and s. 20(1) and (16), s. 249(1)(c) (read 2026-12-11); the non-capital loss years from
 * the amending Acts' application provisions, S.C. 2006, c. 4, s. 57(1) and (4)
 * (law/budget-implementation-act-2006-2006-06-22.txt) and S.C. 2005, c. 19, s. 20(1) and (3) and its summary
 * (law/budget-implementation-act-2004-no-2-2005-05-13.txt); the T1's lines as T1 General
 * (src/test/resources/forms/t1-2025.txt), Schedule 3 (src/test/resources/forms/t1-schedule-3-2025.txt), T3 slip
 * (forms/t3-slip-2025.txt), and T5 slip (forms/t5-2026.txt) name them; T1A (forms/t1a-2025.txt) for the year's losses
 * carried back, not drawn on a final return (s. 111(2) takes its net capital loss against other income); T4037 ch. 5
 * (forms/t4037-2025.txt: a balance a loss year, applied oldest first) and T4011 ch. 5 (forms/t4011-2023.txt: in the year
 * of death and the year before, what the gains leave readjusted to the loss year's rate) for line 25300. Facts the law
 * asks that the request can't express: a pre-1986 capital loss balance (s. 111(1.1)(b), $2,000 a year against other
 * income) and the capital gains deductions s. 111(2)(b)(iii) subtracts; a loss year before 1988 is read at one-half.
 * Relied on for what the income is: s. 2(2) (taxable income is income less Division C, of which no deduction reaches
 * these cases), s. 5(1) (employment), s. 12(1)(c) (interest), s. 56(1)(a)(i) (pension).
 *
 * <p>The Canada workers benefit (s. 122.7, line 45300) is WorkersBenefitModel's, drawn with low working income in a
 * sixth of the cases from a stream of its own; Ontario's CARE credit (Taxation Act, 2007 s. 103.0.2, ON479 line 63050)
 * CareCreditModel's, on the line 21400 of a person alone with their children. The tuition credit (s. 118.5, s. 118.61;
 * FederalTaxModel.tuitionClaimed) is drawn as the year's fees and the credits carried in, with an amount designated for
 * the spouse (s. 118.81, FederalTaxModel.unusedAmounts' A) and one from a child (s. 118.9, line 32400). The adoption
 * expense credit (s. 118.01(2), FederalTaxModel.adoptionAmount; Taxation Act, 2007 s. 9(11)) is drawn for one child,
 * whose whole credit the person claims; the home buyers' amount (s. 118.05(3), FederalTaxModel.homeBuyersAmount; no
 * Ontario counterpart) as the share of it the person claims. Not compared here though the law reaches them: another
 * province's part (the engine has Ontario's rules only, and the model with it), the child care expense deduction (s.
 * 63, line 21400) but for a person alone with the children they support, their own or a child dependent on them (s.
 * 63(3) "eligible child" (a), (b): a grandchild, a sibling, a niece or nephew, on income no more than s. 118(1.1)'s F),
 * and for a couple (childCareDeduction; the other cases' scenarios, child-care-infirm-adult-brother among them, are
 * hand-checked; a supporting person outside the request, a dependent child's parent residing with the person, s. 63(3)
 * "supporting person" (a), the request can't name: none), and the Ontario Trillium Benefit and the Ontario and Canada
 * child benefits, each its own calculator with its own model. The case's contributions and premiums are taken as
 * payable and paid, within s. 60(e.1)(ii)'s maximum and s. 146(5)'s limit (PersonalTaxCases), or, where the request
 * leaves them to be worked, PayDeductionsModel's on the pay.
 */
public final class PersonalTaxModel {

    public static final String TOTAL_INCOME = "T1.15000";
    public static final String NET_INCOME = "T1.23600";
    public static final String TAXABLE_INCOME = "T1.26000";
    public static final String WORKERS_BENEFIT = "T1.45300";

    /** Line 23200's parts, each by the provision the response names it for. */
    public static final String LINE_23200 = "T1.23200.";

    /** Field name refused when claimsDisabilityAmount == true without certified disability (s. 118.3(1)). */
    public static final String DISABILITY_AMOUNT_CLAIM = "claimsDisabilityAmount";

    /**
     * Totals closer than this are the same tax (docs/testing.md, Reference models: the comparison, the engine's ten
     * places).
     */
    public static final BigDecimal TIE = new BigDecimal("1E-9");

    /** s. 38(a), (b): the year's inclusion rate, the law's half or a stress case's in its place. */
    public static BigDecimal inclusion(PersonalTaxCase c) {
        BigDecimal rate = c.capitalGainsInclusion();
        return rate == null ? PersonalReferenceData.federal(c.year()).capitalGainsInclusionRate() : rate;
    }

    private PersonalTaxModel() {}

    /** The rights-or-things return's tax, outside the final return's lines. */
    public static final String RIGHTS_OR_THINGS_TAX = "RIGHTS_OR_THINGS_TAX";

    /**
     * s. 70(2): the rights or things on the final return, or by election on a separate return as if another person's,
     * with its own s. 118(1) and (2) amounts (s. 118.93 leaving it no other credit the final return takes in full).
     * The election is the person's, as the case gives it.
     */
    public static Map<String, String> compare(PersonalTaxCase year) {
        return rounded(exactLines(year));
    }

    /**
     * The year's lines unrounded, the Act's figures (only the return's written lines round, {@link #rounded}).
     */
    public static Map<String, String> exactLines(PersonalTaxCase year) {
        var lines = returnLines(year);
        lines.putAll(MedicalExpenseSupplementModel.lines(year));
        return lines;
    }

    private static Map<String, String> returnLines(PersonalTaxCase year) {
        if (year.employmentOwedAtDeath().signum() == 0) {
            var together = compareReturn(onFinalReturn(year));
            together.put(RIGHTS_OR_THINGS_TAX, cents(BigDecimal.ZERO));
            return together;
        }
        Boolean elected = year.electsRightsOrThings();
        if (elected == null) {
            throw open("rightsOrThingsReturn.elected");
        }
        if (elected) {
            return separately(year);
        }
        var together = compareReturn(onFinalReturn(year));
        together.put(RIGHTS_OR_THINGS_TAX, cents(BigDecimal.ZERO));
        return together;
    }

    /**
     * An election the case leaves open, named by its request field: the model chooses nothing (docs/testing.md, A
     * calculator, complete, (11)), so it fails where it would have to.
     */
    static IllegalStateException open(String field) {
        return new IllegalStateException("open election: " + field);
    }

    /** The final return and the separate return of rights or things, its tax as RIGHTS_OR_THINGS_TAX. */
    private static Map<String, String> separately(PersonalTaxCase year) {
        var finalReturn = RightsOrThingsModel.finalReturn(year);
        var apart = compareReturn(finalReturn);
        // The gifts the final return leaves are those its tax doesn't need.
        apart.put(RIGHTS_OR_THINGS_TAX, cents(RightsOrThingsModel.tax(year, finalReturn)));
        apart.putAll(RightsOrThingsModel.lines(year, finalReturn));
        return apart;
    }

    /**
     * The year with the salary owed at death on the final return, in the employment income (s. 70(2)); a year already
     * so keeps what it has there.
     */
    public static PersonalTaxCase onFinalReturn(PersonalTaxCase year) {
        BigDecimal owed = year.employmentOwedAtDeath();
        return year.toBuilder()
                .employmentIncome(year.employmentIncome().add(owed))
                .rightsOrThingsInEmployment(year.rightsOrThingsInEmployment().add(owed))
                .employmentOwedAtDeath(BigDecimal.ZERO)
                .finalReturnClaims(null)
                .rightsOrThingsClaims(null)
                .rightsOrThingsClaimsSpouseAmount(null)
                .rightsOrThingsClaimsProvincialSpouseAmount(null)
                .build();
    }

    /** The return's tax as the s. 70(2) election compares it, the separate return's included. */
    public static BigDecimal taxWithRightsOrThings(Map<String, String> lines) {
        return totalTax(lines).add(new BigDecimal(lines.get(RIGHTS_OR_THINGS_TAX)));
    }

    /**
     * Less every payment the returns deem paid on account of the tax, which the person's choices count (the owner's
     * rule, 2026-11-09, widened to every deemed payment, docs/designs/departures-2-credits.md): the Canada workers
     * benefit, the medical expense supplement and the province's refundable credit.
     */
    private static BigDecimal totalTax(Map<String, String> lines) {
        return new BigDecimal(lines.get("T1.42000"))
                .add(new BigDecimal(lines.get("ON428.90")))
                .add(new BigDecimal(lines.get("T1.23500")))
                .subtract(new BigDecimal(lines.getOrDefault(WORKERS_BENEFIT, "0")))
                .subtract(new BigDecimal(lines.getOrDefault(MedicalExpenseSupplementModel.SUPPLEMENT, "0")))
                .subtract(new BigDecimal(lines.getOrDefault(CareCreditModel.CARE_CREDIT, "0")));
    }

    private static Map<String, String> compareReturn(PersonalTaxCase c) {
        var lines = new LinkedHashMap<String, String>();
        lines.put("T1.11500", cents(line11500PensionIncome(c)));
        lines.put("T1.12000", cents(line12000TaxableDividends(c)));
        lines.put("T1.12010", cents(line12010TaxableDividends(c)));
        lines.put("T1.12100", cents(interestIncome(c)));
        lines.put("T1.12600", cents(rentalIncome(c)));
        lines.put("T1.12700", cents(taxableCapitalGains(c)));
        lines.put("T1.13000", cents(line13000OtherIncome(c)));
        lines.putAll(selfEmploymentLines(c));
        lines.put("T1_SCHEDULE_3.17400", cents(slipCapitalGains(c)));
        lines.put("T1_SCHEDULE_3.17600", cents(trustCapitalGains(c)));
        lines.put(TOTAL_INCOME, cents(totalIncome(c)));
        lines.put("T1.20805", cents(c.fhsaDeduction()));
        lines.put("T1.21200", cents(c.unionDues()));
        lines.put("T1.21500", cents(c.disabilitySupportsDeduction()));
        lines.put("T1.21900", cents(c.movingExpenses()));
        lines.put("T1.22000", cents(BigDecimal.ZERO));
        lines.put("T1.23200", cents(otherDeductions(c, splitIncome(c))));
        lines.put(LINE_23200 + "splitIncome", cents(splitIncome(c)));
        lines.put(
                LINE_23200 + "foreignTaxDeduction", cents(foreignTaxDeduction(c).add(foreignTaxDeductedUnder2012(c))));
        lines.put(LINE_23200 + "shareholderLoanDeduction", cents(c.shareholderLoanRepaid()));
        lines.put(LINE_23200 + "terminalLossTransferred", cents(c.terminalLossTransferred()));
        BigDecimal line23300 = netIncomeDeductions(c, splitIncome(c), childCareDeduction(c));
        lines.put("T1.23300", cents(line23300));
        // Line 23400, "Net income before adjustments": line 15000 less line 23300, negative where it is.
        lines.put("T1.23400", cents(totalIncome(c).subtract(line23300)));
        lines.put(NET_INCOME, cents(netIncome(c)));
        // Line 25700, "Add lines 58 to 67": lines 25000, 25200, 25300 and 25600 (s. 110(1)(f), (h); s. 111).
        lines.put(
                "T1.25700",
                cents(section110Deductions(c).add(netCapitalLossesClaimed(c)).add(nonCapitalLossesClaimed(c))));
        lines.put(TAXABLE_INCOME, cents(taxableIncome(c)));
        lines.put("T1.23500", cents(socialBenefitsRepayment(c)));
        if (c.spouseNetIncome() != null) {
            lines.put("T1.11600", cents(c.splitPensionReceived()));
            lines.put("T1.21000", cents(c.splitPensionDeducted()));
        }
        lines.put("T1.25200", cents(nonCapitalLossesClaimed(c)));
        lines.put("T1.25300", cents(netCapitalLossesClaimed(c)));
        if (otherPaymentsDeduction(c).signum() > 0) {
            lines.put("T1.25000", cents(otherPaymentsDeduction(c)));
        }
        if (additionalDeductions(c).signum() > 0) {
            lines.put("T1.25600", cents(additionalDeductions(c)));
        }
        lines.putAll(FederalTaxModel.lines(c));
        lines.putAll(OntarioTaxModel.lines(c));
        if ((c.spouseNetIncome() == null && !c.noSpouseAtYearEnd()) || c.separatedInYear()) {
            // A couple's is the couple's (CoupleCase.workersBenefits); one separated in the year has no eligible spouse
            // at its end (s. 122.7(1) "eligible spouse"), so their own.
            lines.put(WORKERS_BENEFIT, cents(WorkersBenefitModel.single(c)));
        }
        lines.put(CareCreditModel.CARE_CREDIT, cents(CareCreditModel.single(c)));
        if (!c.finalReturn()) {
            lines.putAll(lossesCarried(c));
            lines.putAll(tuitionCarried(c, lines));
        }
        return lines;
    }

    /**
     * The T2125s and the T1's self-employment lines (T2125Model), nil without a business, and the contributions on the
     * self-employed earnings (SelfEmployedCppModel): Schedule 8 Part 4's lines 1 and 10 to 12 (Part 5's 1 and 43 to 45
     * where there is salary too, the same amounts, keyed by Part 4's), line 22200 (s. 60(e)), 31000 (s. 118.7 B(c)),
     * 42100 and ON428's 58280 (Taxation Act, 2007 s. 9(9), the same amount at the lowest rate).
     */
    private static Map<String, String> selfEmploymentLines(PersonalTaxCase c) {
        var lines = new LinkedHashMap<String, String>(T2125Model.lines(c));
        var contributions = SelfEmployedCppModel.contributions(c);
        // Line 1: line 27, prorated by the months of s. 13(1) (the line's note), a loss as it is (line 3 floors it).
        lines.put(
                SCHEDULE_8_PART_4 + "1",
                cents(T2125Model.netSelfEmploymentIncome(c)
                        .multiply(BigDecimal.valueOf(contributions.earningsMonths()))
                        .divide(BigDecimal.valueOf(12), MathContext.DECIMAL128)));
        lines.put(SCHEDULE_8_PART_4 + "10", cents(contributions.base()));
        lines.put(SCHEDULE_8_PART_4 + "11", cents(contributions.first()));
        lines.put(SCHEDULE_8_PART_4 + "12", cents(contributions.second()));
        lines.put("T1.22200", cents(contributions.deduction()));
        lines.put(SELF_EMPLOYED_CONTRIBUTIONS, cents(contributions.payable()));
        return lines;
    }

    /** Schedule 8 Part 4's lines' prefix, {@code <line>} after it. */
    public static final String SCHEDULE_8_PART_4 = "T1_SCHEDULE_8.Part 4 line ";

    /** T1 line 42100, CPP contributions payable on self-employment income. */
    public static final String SELF_EMPLOYED_CONTRIBUTIONS = "T1.42100";

    /** The year's closing tuition: the federal amount (s. 118.61(1)) and the province's credits, as amounts. */
    public static final String TUITION_CARRIED_FORWARD = "carriedForward.tuition";

    public static final String PROVINCIAL_TUITION_CARRIED_FORWARD = "carriedForward.provincialTuition";

    /**
     * s. 118.61(1)'s A + (B − C) − (D + E): the amount carried in and the year's fees, less what the return claims of
     * them (line 32300, C and D) and what it transfers (E, s. 118.81's A), nil below 0; Ontario's, those carried in
     * less what ON428 line 58560 claims of them (Taxation Act, 2007 s. 9(14)): no fees of the year.
     */
    private static Map<String, String> tuitionCarried(PersonalTaxCase c, Map<String, String> lines) {
        BigDecimal claimed = new BigDecimal(lines.get("T1.32300"));
        BigDecimal unused = c.tuitionCarriedForward()
                .add(c.tuitionFees())
                .subtract(claimed)
                .subtract(FederalTaxModel.tuitionTransferred(c))
                .max(BigDecimal.ZERO);
        BigDecimal provincial = c.ontarioTuitionCarriedForward()
                .subtract(new BigDecimal(lines.get("ON428.58560")))
                .max(BigDecimal.ZERO);
        var carried = new LinkedHashMap<String, String>();
        carried.put(TUITION_CARRIED_FORWARD, cents(unused));
        carried.put(PROVINCIAL_TUITION_CARRIED_FORWARD, cents(provincial));
        return carried;
    }

    /** The year's closing loss pools. */
    public static final String NON_CAPITAL_LOSSES_CARRIED_FORWARD = "carriedForward.nonCapitalLosses";

    /** The return's non-capital losses by loss year (PersonalTax.nonCapitalLosses), before T1A's lines. */
    public static final String RETURNS_NON_CAPITAL_LOSSES = "tax.nonCapitalLosses";

    public static final String NET_CAPITAL_LOSSES_CARRIED_FORWARD = "carriedForward.netCapitalLosses";

    /** The non-capital losses expired before the year and at its end. */
    public static final String NON_CAPITAL_LOSSES_EXPIRED = "carriedForward.nonCapitalLossesExpired";

    /** T1A Part 2's amount M and Part 5's S: the lines granted, in total. */
    public static final String NON_CAPITAL_LOSS_CARRIED_BACK = "T1A.M";

    public static final String NET_CAPITAL_LOSS_CARRIED_BACK = "T1A.S";

    /** T1A's lines, the first previous year's first. */
    public static final java.util.List<String> NON_CAPITAL_LINES =
            java.util.List.of("T1A.66270", "T1A.66260", "T1A.66250");

    public static final java.util.List<String> NET_CAPITAL_LINES =
            java.util.List.of("T1A.66380", "T1A.66370", "T1A.66360");

    /**
     * The year's own losses carried back (T1A) and the pools it closes with: those carried in less what the return
     * claims (lines 25200 and 25300) and what expires, plus the year's own loss less what T1A carries back of it. Each
     * T1A line is compared only where the lines together ask no more than the loss: past it, which line is cut is a
     * convention the law leaves open (T1A: "The subtotal cannot be more than amount L"; s. 111(1)(a), (b) let the
     * person claim "such portion as the taxpayer may claim"), so only the total, capped at the loss, is the law's.
     */
    private static Map<String, String> lossesCarried(PersonalTaxCase c) {
        var lines = new LinkedHashMap<String, String>();
        BigDecimal nonCapitalLoss = nonCapitalLossToCarryBack(c);
        BigDecimal netCapitalLoss = netCapitalLossToCarryBack(c);
        BigDecimal nonCapitalBack = carriedBack(c.nonCapitalLossCarriedBack(), nonCapitalLoss);
        BigDecimal netCapitalBack = carriedBack(c.netCapitalLossCarriedBack(), netCapitalLoss);
        var nonCapitalCarried = nonCapitalLossesCarriedForward(c);
        lines.put(
                NON_CAPITAL_LOSSES_CARRIED_FORWARD,
                cents(nonCapitalCarried.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
        nonCapitalCarried.forEach(
                (year, balance) -> lines.put(NON_CAPITAL_LOSSES_CARRIED_FORWARD + "." + year, cents(balance)));
        lines.put(NON_CAPITAL_LOSSES_EXPIRED, cents(nonCapitalLossesExpired(c)));
        // The return's own balances (PersonalTax.nonCapitalLosses): the carry-forward's, the year's own before what
        // T1A carries back of it, which CarriedForward's Javadoc says is the only difference.
        var returns = new java.util.TreeMap<Integer, BigDecimal>(nonCapitalCarried);
        if (nonCapitalBack.signum() > 0) {
            returns.merge(c.year(), nonCapitalBack, BigDecimal::add);
        }
        returns.forEach((year, balance) -> {
            if (balance.signum() > 0) {
                lines.put(RETURNS_NON_CAPITAL_LOSSES + "." + year, cents(balance));
            }
        });
        netCapitalLossesCarriedForward(c)
                .forEach((year, balance) -> lines.put(NET_CAPITAL_LOSSES_CARRIED_FORWARD + "." + year, cents(balance)));
        lines.put(PRE_1986_CAPITAL_LOSS_BALANCE_CARRIED_FORWARD, cents(pre1986CapitalLossBalanceCarriedForward(c)));
        lines.put(NON_CAPITAL_LOSS_CARRIED_BACK, cents(nonCapitalBack));
        lines.put(NET_CAPITAL_LOSS_CARRIED_BACK, cents(netCapitalBack));
        lines.putAll(minimumTaxCarried(c));
        lines.putAll(carriedBackLines(NON_CAPITAL_LINES, c.nonCapitalLossCarriedBack(), nonCapitalLoss));
        lines.putAll(carriedBackLines(NET_CAPITAL_LINES, c.netCapitalLossCarriedBack(), netCapitalLoss));
        return lines;
    }

    /**
     * The balances the year closes with, one a loss year at its rate, none nil (T4037 ch. 5, "Keep separate balances"):
     * those carried in less what line 25300's claim takes of each ({@link #netCapitalLossesLeft}), and the year's own
     * net capital loss (s. 111(8), at the year's rate) less what line 25300 deducts of it in the year before a death
     * and what T1A carries back of it.
     */
    public static java.util.SortedMap<Integer, BigDecimal> netCapitalLossesCarriedForward(PersonalTaxCase c) {
        var balances = netCapitalLossesLeft(c);
        BigDecimal toCarryBack = netCapitalLossToCarryBack(c);
        BigDecimal own = toCarryBack.subtract(carriedBack(c.netCapitalLossCarriedBack(), toCarryBack));
        if (own.signum() > 0) {
            balances.merge(c.year(), own, BigDecimal::add);
        }
        return balances;
    }

    /** Next year's pre-1986 capital loss balance (s. 111(8)). */
    public static final String PRE_1986_CAPITAL_LOSS_BALANCE_CARRIED_FORWARD =
            "carriedForward.pre1986CapitalLossBalance";

    /**
     * s. 111(8) "pre-1986 capital loss balance" for next year: A's G and B's I take in what this year claims of the
     * loss years before 1986 ({@link #taken}), so the year's balance less that, nil below (s. 257); no s. 110.6
     * deduction here for C to E.1.
     */
    public static BigDecimal pre1986CapitalLossBalanceCarriedForward(PersonalTaxCase c) {
        BigDecimal took = taken(c).entrySet().stream()
                .filter(e -> e.getKey() < PRE_1986_BEFORE)
                .map(Map.Entry::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return c.pre1986CapitalLossBalance().subtract(took).max(BigDecimal.ZERO);
    }

    /** s. 111(8) "pre-1986 capital loss balance": A's losses of years ending before 1985 and B's of 1985. */
    static final int PRE_1986_BEFORE = PersonalReferenceData.losses().pre1986CapitalLossBalanceBefore();

    /** The minimum tax carried into next year (T691 Part 8 line 17) and what expires at this year's end (line 16). */
    public static final String MINIMUM_TAX_CARRIED_FORWARD = "carriedForward.minimumTax";

    public static final String MINIMUM_TAX_EXPIRED = "carriedForward.minimumTaxExpired";

    /**
     * T691 Part 8: the carryover less line 40427 (line 13), the year's additional tax (s. 120.2(3), line 14) added, the
     * year seven years before's left expiring (line 16: s. 120.2(1)(a) reaches the seven years before the year, so not
     * next year), the carryover deducted from its oldest year.
     */
    private static Map<String, String> minimumTaxCarried(PersonalTaxCase c) {
        var lines = new LinkedHashMap<String, String>();
        lines.put(
                MINIMUM_TAX_CARRIED_FORWARD,
                cents(minimumTaxCarriedForward(c).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
        lines.put(MINIMUM_TAX_EXPIRED, cents(minimumTaxExpired(c)));
        return lines;
    }

    /**
     * T691 Part 8 line 17 by the year each additional tax arose: what line 40427 leaves of the carryover, deducted from
     * its oldest year, the year seven before's left out (it expires), and the year's own additional tax (s. 120.2(3)).
     */
    public static java.util.SortedMap<Integer, BigDecimal> minimumTaxCarriedForward(PersonalTaxCase c) {
        var carried = new java.util.TreeMap<Integer, BigDecimal>();
        BigDecimal deducted = FederalTaxModel.minimumTaxCarryoverDeducted(c);
        for (var e : c.minimumTaxCarryovers().entrySet()) {
            BigDecimal used = deducted.min(e.getValue());
            deducted = deducted.subtract(used);
            BigDecimal left = e.getValue().subtract(used);
            if (e.getKey() > c.year() - 7 && left.signum() > 0) {
                carried.put(e.getKey(), left);
            }
        }
        BigDecimal additional = FederalTaxModel.additionalTaxForCarryover(c);
        if (additional.signum() > 0) {
            carried.put(c.year(), additional);
        }
        return carried;
    }

    /** T691 Part 8 line 16: what line 40427 leaves, oldest year first, of the years seven or more before. */
    private static BigDecimal minimumTaxExpired(PersonalTaxCase c) {
        BigDecimal deducted = FederalTaxModel.minimumTaxCarryoverDeducted(c);
        BigDecimal expired = BigDecimal.ZERO;
        for (var e : c.minimumTaxCarryovers().entrySet()) {
            BigDecimal used = deducted.min(e.getValue());
            deducted = deducted.subtract(used);
            if (e.getKey() <= c.year() - 7) {
                expired = expired.add(e.getValue().subtract(used));
            }
        }
        return expired;
    }

    /** What T1A grants of the lines asked: their total, no more than the year's loss. */
    private static BigDecimal carriedBack(java.util.List<BigDecimal> asked, BigDecimal loss) {
        return asked.stream().reduce(BigDecimal.ZERO, BigDecimal::add).min(loss);
    }

    /** Each line as asked, where together they ask no more than the loss; none past it. */
    private static Map<String, String> carriedBackLines(
            java.util.List<String> names, java.util.List<BigDecimal> asked, BigDecimal loss) {
        var lines = new LinkedHashMap<String, String>();
        if (asked.stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(loss) > 0) {
            return lines;
        }
        for (int i = 0; i < names.size(); i++) {
            lines.put(names.get(i), cents(i < asked.size() ? asked.get(i) : BigDecimal.ZERO));
        }
        return lines;
    }

    /**
     * s. 111(8) "non-capital loss" for the year, T1A Part 2's amount L: A's E less F (B, D, D.1 and D.2 nil: no s.
     * 110.5 addition, farm loss, s. 111(10) or s. 80 here). E is (a) the loss from employment ({@link #employmentLoss}),
     * from each business (T2125Model.losses) and from property (s. 9(2): a rental loss, and any net investment property loss where s. 20(1)(c)/(bb)/(j) and s.
     * 20(11)/(12) deductions exceed interest and taxable dividends), and (b) the net capital losses of other years
     * deducted under s. 111(1)(b) (line 25300) plus deductions under s. 110(1)(f) (line 25000); F the s. 3(c) amount.
     * The terminal loss an estate transfers (s. 164(6)(d)) moves "any deduction described in paragraph (b)", the
     * estate's s. 20(16) deduction, one in computing income from a business or property "wholly applicable to that
     * source" (s. 20(1)): deducted from the source its class belonged to (s. 9(2)). Of a class whose source has no
     * income on the return it is in E(a) whole, and s. 3(a) (so F) doesn't move; of the rental property's class it
     * comes off the rents ({@link #rentalIncome}), E(a) taking only what passes them.
     */
    public static BigDecimal nonCapitalLoss(PersonalTaxCase c) {
        return line(employmentLoss(c)
                        .add(T2125Model.losses(c))
                        .add(c.terminalLossTransferred())
                        .add(rentalLoss(c))
                        .add(investmentLoss(c))
                        .add(netCapitalLossesClaimed(c))
                        .add(otherPaymentsDeduction(c))
                        .add(treatyExemptDeduction(c))
                        .subtract(incomeUnderThreeC(c)))
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 5(2): the loss from employment, the source's s. 8(1) deductions (lines 21200 and 22900) past its income (line
     * 10100), T1A Part 2's first line.
     */
    private static BigDecimal employmentLoss(PersonalTaxCase c) {
        return employmentDeductions(c).subtract(c.employmentIncome()).max(BigDecimal.ZERO);
    }

    /**
     * s. 8(1): what is deducted in computing the employment income, the dues (s. 8(1)(i), line 21200) and line 22900.
     */
    static BigDecimal employmentDeductions(PersonalTaxCase c) {
        return c.unionDues().add(c.employmentExpenses());
    }

    private static BigDecimal rentalLoss(PersonalTaxCase c) {
        return rentalIncome(c).negate().max(BigDecimal.ZERO);
    }

    /**
     * Line 12600 as amended (s. 164(6)(e)): the rents' income less the estate's terminal loss elected on a class of the
     * rental property, which (d) makes "deductible in computing the income of the taxpayer" as the estate deducted it
     * under s. 20(16), in computing the income from that property (s. 20(1), "wholly applicable to that source"); past
     * the rents, a loss from the property (s. 9(2)), against no other source's income.
     */
    public static BigDecimal rentalIncome(PersonalTaxCase c) {
        return c.rentalIncome().subtract(c.rentalTerminalLossTransferred());
    }

    /**
     * s. 9(2): net loss from investment property when deductions in computing it (s. 20(1)(c)/(bb), s. 20(1)(j), s.
     * 20(11) and s. 20(12)) exceed investment property income (interest, which includes foreign interest, plus taxable
     * dividends).
     */
    private static BigDecimal investmentLoss(PersonalTaxCase c) {
        BigDecimal income = interestIncome(c).add(taxableDividends(c));
        BigDecimal deductions = c.carryingCharges()
                .add(c.shareholderLoanRepaid())
                .add(foreignTaxDeduction(c))
                .add(foreignTaxDeductedUnder2012(c));
        return deductions.subtract(income).max(BigDecimal.ZERO);
    }

    /**
     * s. 3(c): the positive incomes from each source (s. 3(a): each net of the deductions in computing it, s. 8(1)'s
     * from the salary, s. 20(1)(c)/(bb)'s carrying charges, s. 20(1)(j)'s shareholder loan repayment, s. 20(11), (12)
     * and 20(1)(ww)'s from the property they reach) and the taxable capital gains (s. 3(b)), less Subdivision e's
     * deductions (s. 60(c), (e.1), (i) for s. 146(5), (w), s. 62, s. 63, s. 64); nil at least. Adding the employment,
     * rental and investment losses prevents source losses from reducing s. 3(a) before Subdivision e applies (s. 3(d)
     * subtracts them later).
     */
    private static BigDecimal incomeUnderThreeC(PersonalTaxCase c) {
        BigDecimal incomes = totalIncome(c)
                .add(T2125Model.losses(c))
                .add(rentalLoss(c))
                .add(investmentLoss(c))
                .subtract(employmentDeductions(c))
                .add(employmentLoss(c))
                .subtract(c.carryingCharges())
                .subtract(c.shareholderLoanRepaid())
                .subtract(foreignTaxDeduction(c))
                .subtract(foreignTaxDeductedUnder2012(c))
                .subtract(splitIncome(c));
        BigDecimal subdivisionE = c.enhancedCppContributions()
                .add(selfEmployedContributionsDeduction(c))
                .add(c.rrspDeduction())
                .add(c.fhsaDeduction())
                .add(c.splitPensionDeducted())
                .add(c.disabilitySupportsDeduction())
                .add(c.movingExpenses())
                .add(childCareDeduction(c))
                .add(socialBenefitsRepayment(c));
        return incomes.subtract(subdivisionE).max(BigDecimal.ZERO);
    }

    /**
     * s. 111(8) "net capital loss" for the year: the allowable capital losses past the taxable capital gains, Schedule
     * 3 line 19900 where negative, T1A Part 5's amount R (s. 38(b)'s half of the losses; no business investment loss
     * here).
     */
    public static BigDecimal netCapitalLoss(PersonalTaxCase c) {
        return line(totalCapitalGains(c).multiply(inclusion(c))).negate().max(BigDecimal.ZERO);
    }

    /**
     * s. 3(a) and (b): income from each source, then the taxable capital gains less the allowable capital losses, nil
     * when the losses are more (they reduce no other income). Each amount is the line the T1 writes, to the cent.
     */
    public static BigDecimal totalIncome(PersonalTaxCase c) {
        return LastCases.amount(c, LastCases.Figure.TOTAL_INCOME, PersonalTaxModel::totalIncomeWorked);
    }

    private static BigDecimal totalIncomeWorked(PersonalTaxCase c) {
        BigDecimal sources = c.employmentIncome()
                .add(c.oasPension())
                .add(c.netFederalSupplements())
                .add(c.cppBenefits())
                .add(qualifiedPensionIncome(c))
                .add(c.usSocialSecurityBenefits())
                .add(c.rrifPayments())
                .add(c.splitPensionReceived())
                .add(c.rrspIncome())
                .add(c.fhsaOtherIncome())
                .add(c.otherIncome())
                .add(trustNonPensionOtherIncome(c))
                .add(rentalIncome(c))
                .add(T2125Model.netSelfEmploymentIncome(c))
                .add(taxableDividends(c))
                .add(splitIncome(c))
                .add(interestIncome(c));
        return sources.add(taxableCapitalGains(c));
    }

    /** T1 line 22200, s. 60(e) (SelfEmployedCppModel). */
    static BigDecimal selfEmployedContributionsDeduction(PersonalTaxCase c) {
        return LastCases.amount(
                c,
                LastCases.Figure.SELF_EMPLOYED_CONTRIBUTIONS_DEDUCTION,
                PersonalTaxModel::selfEmployedContributionsDeductionWorked);
    }

    private static BigDecimal selfEmployedContributionsDeductionWorked(PersonalTaxCase c) {
        return SelfEmployedCppModel.contributions(c).deduction();
    }

    /**
     * The pension that s. 118(3) reads: the person's own eligible pension income (qualified pension income under s.
     * 118(7)(a) — {@code pensionIncome} and T3 box 31 under s. 104(27)(c) at any age — plus {@code rrifPayments} from
     * age 65) less what they split away, plus what the spouse split to them that qualifies (for a transferee under 65,
     * less any non-qualified portion under s. 60.03(2)(b) / Form T1032 Note 1).
     */
    public static BigDecimal pensionForCredit(PersonalTaxCase c) {
        BigDecimal own = eligiblePensionIncome(c);
        BigDecimal received = c.splitPensionReceived()
                .subtract(c.splitNonEligiblePensionReceived())
                .max(BigDecimal.ZERO);
        return own.subtract(c.splitPensionDeducted()).add(received).max(BigDecimal.ZERO);
    }

    /**
     * The case with its second infirm parent as its only one, for the amounts worked per dependant (s. 118(1)(d), s.
     * 118.3(2), Taxation Act, 2007 s. 9(6.1), (13)); s. 118(1)(b) is for the first alone (CoupleCase.survivorsChoice).
     */
    public static PersonalTaxCase secondDependant(PersonalTaxCase c) {
        return c.toBuilder()
                .adultDependantIncome(c.secondAdultDependantIncome())
                .adultDependantDisabled(c.secondAdultDependantDisabled())
                .adultDependantAgeAtYearEnd(c.secondAdultDependantAgeAtYearEnd())
                .adultDependantRelationship(c.secondAdultDependantRelationship())
                .adultDependantInfirm(c.secondAdultDependantInfirm())
                .spouseMayClaimFirstAdultAsEligibleDependant(c.spouseMayClaimSecondAdultAsEligibleDependant())
                .spouseMayClaimSecondAdultAsEligibleDependant(false)
                .firstAdultClaims(c.secondAdultClaims())
                .firstAdultMedicalExpenses(c.secondAdultMedicalExpenses())
                .secondAdultDependantIncome(null)
                .secondAdultDependantDisabled(false)
                .secondAdultDependantAgeAtYearEnd(null)
                .secondAdultDependantRelationship(null)
                .secondAdultDependantInfirm(null)
                .secondAdultClaims(null)
                .secondAdultMedicalExpenses(List.of())
                .childAge(null)
                .childDisabled(false)
                .spouseClaimedChildAsEligibleDependant(false)
                .firstChildClaims(null)
                .firstChildMedicalExpenses(List.of())
                .secondChildAge(null)
                .secondChildDisabled(false)
                .spouseClaimedSecondChildAsEligibleDependant(false)
                .secondChildClaims(null)
                .secondChildMedicalExpenses(List.of())
                .adultInC(null)
                .build();
    }

    /** Whether the person has a child under 18 (the first or a second). */
    public static boolean hasChild(PersonalTaxCase c) {
        return c.childAge() != null || c.secondChildAge() != null;
    }

    /**
     * The elections the case leaves open, each named by its request field: the model chooses nothing (docs/testing.md,
     * A calculator, complete, (11)), so a case it works gives every one. {@code slots} are the household's
     * dependants, {@code supports} whether the person supports their spouse, {@code me} the person's own claimant,
     * {@code gifts} the gifts they may claim (a couple's, either's: s. 118.1(1) "total charitable gifts").
     */
    static List<String> openElections(
            PersonalTaxCase c,
            List<DependantSlot> slots,
            boolean supports,
            PersonalTaxCase.Claimant me,
            BigDecimal gifts) {
        var open = new java.util.ArrayList<String>();
        if (supports && c.claimsSpouseAmount() == null) {
            open.add("claimsSpouseAmount");
        }
        boolean namedProvincially = slots.stream()
                .anyMatch(s -> s.claims() != null && s.claims().provincialEligibleDependantClaimant() == me);
        // Nothing to choose where no spouse is supported and every dependant is another's s. 9(4) (s. 118(4)(b)).
        boolean dependantLeft = slots.stream()
                .anyMatch(s -> s.claims() == null
                        || s.claims().provincialEligibleDependantClaimant() == null
                        || s.claims().provincialEligibleDependantClaimant() == me);
        if ((supports || dependantLeft) && c.claimsProvincialSpouseAmount() == null && !namedProvincially) {
            open.add("claimsProvincialSpouseAmount");
        }
        if (c.giftsClaim() == null && gifts.signum() > 0) {
            open.add(GIFTS_CLAIM);
        }
        if (c.employmentOwedAtDeath().signum() > 0) {
            if (c.electsRightsOrThings() == null) {
                open.add("rightsOrThingsReturn.elected");
            } else if (c.electsRightsOrThings()) {
                // Both returns' claims left out, the split is the calculator's; beside claims given, what the separate
                // return leaves out, its gifts among them, takes the request's convention (RightsOrThingsModel).
                if (c.finalReturnClaims() == null && c.rightsOrThingsClaims() == null) {
                    open.add("finalReturnClaims");
                }
                boolean namedOnSeparate = slots.stream()
                        .anyMatch(
                                s -> s.claims() != null && s.claims().rightsOrThingsEligibleDependantClaimant() == me);
                if ((supports || !slots.isEmpty())
                        && c.rightsOrThingsClaimsSpouseAmount() == null
                        && !namedOnSeparate) {
                    open.add("rightsOrThingsReturn.claimsSpouseAmount");
                }
                boolean namedOnSeparateProvincially = slots.stream()
                        .anyMatch(s -> s.claims() != null
                                && s.claims().rightsOrThingsProvincialEligibleDependantClaimant() == me);
                if ((supports || !slots.isEmpty())
                        && c.rightsOrThingsClaimsProvincialSpouseAmount() == null
                        && !namedOnSeparateProvincially) {
                    open.add("rightsOrThingsReturn.claimsProvincialSpouseAmount");
                }
            }
        }
        return open;
    }

    /** A single person's open elections ({@link #openElections}), with their dependants' claims. */
    public static List<String> openElections(PersonalTaxCase c) {
        var slots = dependantSlots(c);
        var open = new java.util.ArrayList<String>();
        for (DependantSlot slot : slots) {
            if (slot.claims() == null) {
                open.add("dependants[" + slot.index() + "].claims");
            }
        }
        open.addAll(openElections(c, slots, supportsSpouse(c), c.claimantSelf(), totalAvailableGifts(c)));
        return open;
    }

    /**
     * Whether the child's claims name the person: the one of the couple claiming the caregiver amount, else the
     * eligible dependant amount, else the disability amount; none claimed by either, the one whose net income is the
     * higher ({@code spouseIncome} unknown, the person; equal, neither). The convention that stands for the child's
     * eligible individual where both die the same day and the request names none (docs/model/personal-tax.md: "the
     * one claiming an amount for them, else the higher net income's"; OntarioTaxModel.personalAmount).
     */
    static boolean namedByClaims(
            PersonalTaxCase c, boolean firstChild, BigDecimal netIncome, @Nullable BigDecimal spouseIncome) {
        if ((firstChild ? c.childAge() : c.secondChildAge()) == null) {
            return false;
        }
        var claims = firstChild ? c.firstChildClaims() : c.secondChildClaims();
        if (claims == null) {
            throw open("dependants[" + (firstChild || c.childAge() == null ? 0 : 1) + "].claims");
        }
        for (var owner : java.util.Arrays.asList(
                claims.caregiverClaimant(), claims.eligibleDependantClaimant(), claims.disabilityClaimant())) {
            if (owner == PersonalTaxCase.Claimant.FIRST || owner == PersonalTaxCase.Claimant.SECOND) {
                return owner == c.claimantSelf();
            }
        }
        return spouseIncome == null || compareIncomes(netIncome, spouseIncome) > 0;
    }

    /** Every dependant's claims, which the case must give: the model chooses none of them. */
    static void requireDependantClaims(PersonalTaxCase c) {
        for (DependantSlot slot : dependantSlots(c)) {
            if (slot.claims() == null) {
                throw open("dependants[" + slot.index() + "].claims");
            }
        }
    }

    /** Whether any explicit Part B separate-return field is present on {@code c}. */
    static boolean hasExplicitRightsOrThingsElections(PersonalTaxCase c) {
        return c.finalReturnClaims() != null
                || c.rightsOrThingsClaims() != null
                || c.rightsOrThingsClaimsSpouseAmount() != null
                || c.rightsOrThingsClaimsProvincialSpouseAmount() != null
                || hasAnyRotDependantClaimant(c);
    }

    /** Whether any dependant slot carries an explicit {@code s. 70(2)} eligible-dependant election. */
    static boolean hasAnyRotDependantClaimant(PersonalTaxCase c) {
        for (DependantSlot slot : dependantSlots(c)) {
            var claims = slot.claims();
            if (claims != null
                    && (claims.rightsOrThingsEligibleDependantClaimant() != null
                            || claims.rightsOrThingsProvincialEligibleDependantClaimant() != null)) {
                return true;
            }
        }
        return false;
    }

    /** Whether any explicit dependant claims name a claimant for {@code field} on {@code c}. */
    static boolean claimsEligibleDependantExplicitly(PersonalTaxCase c) {
        return eligibleDependantSlot(c, false) != null;
    }

    /** Descriptor of one dependant attached to a person or household, in request order. */
    record DependantSlot(
            int index,
            boolean isChild,
            int age,
            BigDecimal netIncome,
            PersonalTaxCase.Relationship relationship,
            boolean infirm,
            boolean disabled,
            java.util.List<PersonalTaxCase.MedicalExpense> medicalExpenses,
            PersonalTaxCase.@Nullable DependantClaims claims,
            boolean adultElsewhereCaregiver,
            boolean adultElsewhereOntarioCaregiver,
            boolean adultElsewhereDisability,
            boolean adultElsewhereOntarioDisability) {}

    /** Single-person dependant list: child 1, child 2, adult 1, adult 2. */
    static java.util.List<DependantSlot> dependantSlots(PersonalTaxCase c) {
        var slots = new java.util.ArrayList<DependantSlot>();
        int idx = 0;
        if (c.childAge() != null) {
            slots.add(new DependantSlot(
                    idx++,
                    true,
                    c.childAge(),
                    c.childNetIncome(),
                    c.effectiveChildRelationship(),
                    c.childInfirm(),
                    c.childDisabled(),
                    c.firstChildMedicalExpenses(),
                    c.firstChildClaims(),
                    false,
                    false,
                    false,
                    false));
        }
        if (c.secondChildAge() != null) {
            slots.add(new DependantSlot(
                    idx++,
                    true,
                    c.secondChildAge(),
                    c.secondChildNetIncome(),
                    c.effectiveSecondChildRelationship(),
                    c.secondChildInfirm(),
                    c.secondChildDisabled(),
                    c.secondChildMedicalExpenses(),
                    c.secondChildClaims(),
                    false,
                    false,
                    false,
                    false));
        }
        if (c.adultDependantIncome() != null) {
            slots.add(new DependantSlot(
                    idx++,
                    false,
                    c.adultDependantAge(),
                    c.adultDependantIncome(),
                    c.effectiveAdultRelationship(),
                    c.effectiveAdultInfirm(),
                    c.adultDependantDisabled(),
                    c.firstAdultMedicalExpenses(),
                    c.firstAdultClaims(),
                    c.adultCaregiverElsewhere(),
                    c.ontarioAdultCaregiverElsewhere(),
                    c.adultDisabilityElsewhere(),
                    c.ontarioAdultDisabilityElsewhere()));
        }
        if (c.secondAdultDependantIncome() != null) {
            int secondAge = c.secondAdultDependantAgeAtYearEnd() == null ? 80 : c.secondAdultDependantAgeAtYearEnd();
            slots.add(new DependantSlot(
                    idx++,
                    false,
                    secondAge,
                    c.secondAdultDependantIncome(),
                    c.effectiveSecondAdultRelationship(),
                    c.effectiveSecondAdultInfirm(),
                    c.secondAdultDependantDisabled(),
                    c.secondAdultMedicalExpenses(),
                    c.secondAdultClaims(),
                    c.adultCaregiverElsewhere(),
                    c.ontarioAdultCaregiverElsewhere(),
                    c.adultDisabilityElsewhere(),
                    c.ontarioAdultDisabilityElsewhere()));
        }
        return slots;
    }

    /** The dependant slot whose explicit claims name {@code c} under federal `(b)` or Ontario `s. 9(4)`. */
    static @Nullable DependantSlot eligibleDependantSlot(PersonalTaxCase c, boolean provincial) {
        var me = c.claimantSelf();
        for (DependantSlot slot : dependantSlots(c)) {
            var claims = slot.claims();
            if (claims == null) {
                continue;
            }
            var claimant =
                    provincial ? claims.provincialEligibleDependantClaimant() : claims.eligibleDependantClaimant();
            if (claimant == me) {
                return slot;
            }
        }
        return null;
    }

    /**
     * The dependant slot whose explicit claims name {@code c} on the `s. 70(2)` separate return under `(b)`/`s. 9(4)`.
     */
    static @Nullable DependantSlot rightsOrThingsEligibleDependantSlot(PersonalTaxCase c, boolean provincial) {
        var me = c.claimantSelf();
        for (DependantSlot slot : dependantSlots(c)) {
            var claims = slot.claims();
            if (claims == null) {
                continue;
            }
            var claimant = provincial
                    ? claims.rightsOrThingsProvincialEligibleDependantClaimant()
                    : claims.rightsOrThingsEligibleDependantClaimant();
            if (claimant == me) {
                return slot;
            }
        }
        return null;
    }

    /**
     * Whether {@code person} was unmarried, widowed, newly joined, or separated at some time in the year (`s.
     * 118(1)(b)(i)`), given whether they are part of a couple ({@code person.spouseNetIncome() != null} or coupled).
     */
    static boolean canClaimEligibleDependantByMaritalStatus(PersonalTaxCase person, boolean hasSpouseInYear) {
        if (!hasSpouseInYear) {
            return true;
        }
        return (person.noSpouseAtYearEnd()
                        && !person.separatedInYear()
                        && (!person.finalReturn() || person.spouseDiedEarlier()))
                || person.joinedInYear()
                || person.separatedInYear();
    }

    /** Whether {@code person} claims s. 118(1)(a) on their regular/final return, given whether they support. */
    static boolean isClaimingA(PersonalTaxCase person) {
        return supportsSpouse(person)
                && (Boolean.TRUE.equals(person.claimsSpouseAmount())
                        || (eligibleDependantSlot(person, false) == null
                                && !Boolean.FALSE.equals(person.claimsSpouseAmount())));
    }

    /** Whether a person is entitled to `(b)` for `slot` (`s. 118(1)(b)`), given whether `(a)` is claimed. */
    static boolean isEntitledUnderBFor(
            PersonalTaxCase person,
            DependantSlot slot,
            boolean hasSpouseInYear,
            boolean claimingA,
            boolean samePersonClaimedByOther) {
        if (claimingA
                || samePersonClaimedByOther
                || !canClaimEligibleDependantByMaritalStatus(person, hasSpouseInYear)
                || slot.relationship() == PersonalTaxCase.Relationship.NIECE_OR_NEPHEW) {
            return false;
        }
        if (!slot.isChild()
                && !slot.infirm()
                && slot.relationship() != PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT) {
            return false;
        }
        var claims = slot.claims();
        if (claims == null) {
            throw open("dependants[" + slot.index() + "].claims");
        }
        var me = person.claimantSelf();
        if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me)) {
            return false;
        }
        return claims.eligibleDependantClaimantIds() == null
                || claims.eligibleDependantClaimantIds().contains(me);
    }

    /** s. 118(1)(a)'s "supports the individual's spouse", the case's fact. None alone. */
    public static boolean supportsSpouse(PersonalTaxCase c) {
        return c.spouseNetIncome() != null && c.supportsSpouse();
    }

    /**
     * Whether the return claims (a) (line 30300, "may be deducted"): given as true, it stands, (b) opening on "an
     * individual who does not claim a deduction for the year because of paragraph 118(1)(a)" (a (b) naming beside it is
     * refused, not the (a)); not given, the supporter not claiming (b) instead; given as false, none.
     */
    public static boolean claimsSpouseAmount(PersonalTaxCase c) {
        return supportsSpouse(c)
                && (Boolean.TRUE.equals(c.claimsSpouseAmount())
                        || (eligibleDependantSlot(c, false) == null && c.claimsSpouseAmount() == null));
    }

    /**
     * s. 20(11): in computing the income from each foreign property (each T5 and T3 slip on its own, plus any unslipped
     * foreign income together), the tax on it above 15% of that income, to the cent as the return writes it.
     */
    public static BigDecimal foreignTaxDeduction(PersonalTaxCase c) {
        BigDecimal total = excessOver15(c.foreignIncome(), c.foreignTaxPaid());
        for (var slip : c.t5Slips()) {
            total = total.add(excessOver15(slip.foreignIncome(), slip.foreignTaxPaid()));
        }
        for (var slip : c.t3Slips()) {
            total = total.add(excessOver15(slip.foreignNonBusinessIncome(), slip.foreignNonBusinessIncomeTaxPaid()));
        }
        return total;
    }

    private static BigDecimal excessOver15(BigDecimal income, BigDecimal tax) {
        return line(tax.subtract(income.multiply(new BigDecimal("0.15")))).max(BigDecimal.ZERO);
    }

    /** Total foreign non-business income, slipped and unslipped. */
    public static BigDecimal totalForeignIncome(PersonalTaxCase c) {
        return c.foreignIncome()
                .add(sum(c.t5Slips(), PersonalTaxCase.T5Slip::foreignIncome))
                .add(sum(c.t3Slips(), PersonalTaxCase.T3Slip::foreignNonBusinessIncome));
    }

    /** Total foreign non-business-income tax paid, slipped and unslipped. */
    public static BigDecimal totalForeignTaxPaid(PersonalTaxCase c) {
        return c.foreignTaxPaid()
                .add(sum(c.t5Slips(), PersonalTaxCase.T5Slip::foreignTaxPaid))
                .add(sum(c.t3Slips(), PersonalTaxCase.T3Slip::foreignNonBusinessIncomeTaxPaid));
    }

    /** s. 20(12): the non-business-income tax the person deducts instead of crediting, as the case gives it. */
    public static BigDecimal foreignTaxDeductedUnder2012(PersonalTaxCase c) {
        return c.foreignTaxDeducted();
    }

    /**
     * s. 20(2)'s comparison of the spouses' incomes ("exceeds"), read to {@link #EQUAL_INCOMES}: an equality the
     * model's arithmetic can't represent exactly (a deduction found through the OAS recovery's 0.85, whose quotients
     * recur) is read as equality, neither exceeding. A precision convention: no income the Act computes differs from
     * another by less than this without being equal.
     */
    public static int compareIncomes(BigDecimal income, BigDecimal spouse) {
        BigDecimal difference = income.subtract(spouse);
        return difference.abs().compareTo(EQUAL_INCOMES) < 0 ? 0 : difference.signum();
    }

    /** {@link #compareIncomes}' tolerance, far below any amount and far above DECIMAL128's last digit at incomes. */
    private static final BigDecimal EQUAL_INCOMES = new BigDecimal("1E-20");

    /** The fields refused for a loss claim past the losses carried in (s. 111(1) "such portion"). */
    public static final String NET_CAPITAL_LOSSES_CLAIM = "netCapitalLossesClaimed";

    /** Field name refused for a balance of a year no loss of which the year may deduct. */
    public static final String NET_CAPITAL_LOSSES = "netCapitalLosses";

    /** The field refused for a pre-1986 capital loss balance past the balances of the loss years before 1986. */
    public static final String PRE_1986_CAPITAL_LOSS_BALANCE = "pre1986CapitalLossBalance";

    /**
     * Whether a balance of {@code lossYear} is one the year may deduct: s. 111(1)(b), years before it and the three
     * after it, not the year itself (its own loss is the return's, Schedule 3). A year from 1988 to 2000, whose
     * inclusion rate was not one-half, is out of scope (docs/model/README.md, Scope) and refused.
     */
    static boolean lossYearGiven(PersonalTaxCase c, int lossYear) {
        if (lossYear >= 1988 && lossYear <= 2000) {
            return false;
        }
        return lossYear != c.year() && lossYear <= c.year() + 3;
    }

    public static final String NON_CAPITAL_LOSSES_CLAIM = "nonCapitalLossesClaimed";

    /** The field refused for a line 34000 claim past the household's gifts. */
    public static final String GIFTS_CLAIM = "giftsClaimed";

    /**
     * s. 118.1(3) deducts from the "total charitable gifts" (s. 118.1(1)), the gifts made by the individual or their
     * spouse ((c)(i)(A)): a return's claim past them is refused, and so is each where both returns' claims together
     * are past them, either return's to cut.
     */
    public static boolean giftsRefused(PersonalTaxCase c, @Nullable PersonalTaxCase other, BigDecimal pool) {
        BigDecimal claim = c.giftsClaim();
        if (claim == null) {
            return false;
        }
        BigDecimal others = other == null || other.giftsClaim() == null ? BigDecimal.ZERO : other.giftsClaim();
        return claim.add(others).compareTo(pool) > 0;
    }

    /** The field refused for a line 40427 claim past the carryover (s. 120.2(1) "not exceeding the lesser of"). */
    public static final String MINIMUM_TAX_CARRYOVER_CLAIM = "minimumTaxCarryoverClaimed";

    /** The spouse amount claimed, refused with no spouse in the year, without support, or beside (b). */
    public static final String SPOUSE_AMOUNT_CLAIM = "claimsSpouseAmount";

    /** The provincial spouse amount claimed, refused without entitlement or beside provincial (b). */
    public static final String PROVINCIAL_SPOUSE_AMOUNT_CLAIM = "claimsProvincialSpouseAmount";

    /** The field refused for a s. 20(12) claim past the non-business-income tax. */
    public static final String FOREIGN_TAX_DEDUCTION = "foreignNonBusinessIncomeTaxDeducted";

    /** The field refused for a s. 126(1)(a) claim past T2209 line 1. */
    public static final String FOREIGN_TAX_CREDIT = "foreignTaxCreditClaimed";

    /**
     * What a request with the case's claims is refused for, each {@code <field>}, none for a case the law answers: s.
     * 111(1)(a) and (b) deduct "such portion" of the losses as the taxpayer claims, so no more than them; s. 120.2(1)
     * "such amount as the individual claims not exceeding the lesser of" (a), the carryover, and (b): past (a),
     * refused, past (b) cut, the request asking a claim within its pool; s. 20(12) deducts "any amount that the
     * taxpayer claims that does not exceed the non-business-income tax paid", the tax as s. 126(7) reads it without (c)
     * and (e), so the tax paid less what s. 20(11) deducts, nil without the income (T5 box 15); s. 126(1)(a) credits
     * "such part of ... the non-business-income tax paid", the tax less the s. 20(12) deduction (s. 126(7)(c)), T2209
     * line 1. They gather as {@link NotGiven} has it: R0 as given, then R1 with R0's fields read as not given.
     */
    public static java.util.List<String> refusals(PersonalTaxCase c) {
        return NotGiven.refusals(c, PersonalTaxModel::refusalsAsGiven, NotGiven::person);
    }

    /** Whether the request's shape refuses {@code field} before any return is worked, and so alone (NotGiven). */
    public static boolean refusedAlone(String field) {
        return NotGiven.isMalformed(field);
    }

    /** One person's refusals of the request as given (R0 of {@link #refusals}). */
    static java.util.List<String> refusalsAsGiven(PersonalTaxCase c) {
        var refused = new java.util.ArrayList<String>();
        BigDecimal tax = nonBusinessIncomeTax(c);
        if (c.netCapitalLosses().keySet().stream().anyMatch(year -> !lossYearGiven(c, year))) {
            refused.add(NET_CAPITAL_LOSSES);
        }
        if (c.pre1986CapitalLossBalance()
                        .compareTo(c.netCapitalLosses().entrySet().stream()
                                .filter(e -> e.getKey() < PRE_1986_BEFORE)
                                .map(Map.Entry::getValue)
                                .reduce(BigDecimal.ZERO, BigDecimal::add))
                > 0) {
            // s. 111(8): A and B are what is left of those losses, C to E.1 only taking the balance down.
            refused.add(PRE_1986_CAPITAL_LOSS_BALANCE);
        }
        if (netCapitalLossesClaimPastItsBalances(c)) {
            refused.add(NET_CAPITAL_LOSSES_CLAIM);
        }
        if (c.capitalLossesTransferred().signum() > 0 && !c.finalReturn()) {
            // s. 164(6)(c): "capital losses of the deceased taxpayer ... in the taxpayer's last taxation year".
            refused.add(CAPITAL_LOSSES_TRANSFERRED);
        }
        if (c.terminalLossTransferred().signum() > 0 && !c.finalReturn()) {
            // s. 164(6)(d): "deductible in computing the income of the taxpayer for the taxpayer's last taxation year".
            refused.add(TERMINAL_LOSS_TRANSFERRED);
        }
        if (c.rentalTerminalLossTransferred().signum() > 0 && !c.finalReturn()) {
            refused.add(RENTAL_TERMINAL_LOSS_TRANSFERRED);
        }
        BigDecimal forYear = c.netCapitalLossForYearClaimed();
        if (forYear != null && forYear.signum() > 0) {
            // s. 111(2): only in the year of death and the year before; s. 111(1) "such portion": no more than the
            // loss; s. 111(3)(b)(ii): only once the deductible balances of earlier years are deducted.
            BigDecimal carriedInClaim = c.netCapitalLossesClaim();
            if (!dyingYear(c)
                    || forYear.compareTo(netCapitalLoss(c)) > 0
                    || (carriedInClaim != null
                            && carriedInClaim.compareTo(netCapitalLossesLimit(earlierBalances(c))) < 0)) {
                refused.add(NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
            }
        }
        if (takesALaterYear(c)
                && forYear != null
                && forYear.compareTo(netCapitalLoss(c)) < 0
                && !netCapitalLossesClaimPastItsBalances(c)) {
            // s. 111(3)(b)(ii): nothing of a later year's loss "until the deductible net capital losses ... for
            // preceding taxation years have been deducted", the year's own (deductible here by s. 111(2)) among them.
            refused.add(NET_CAPITAL_LOSSES_CLAIM);
        }
        if (c.nonCapitalLosses().keySet().stream().anyMatch(year -> !nonCapitalLossYearGiven(c, year))) {
            refused.add(NON_CAPITAL_LOSSES);
        }
        if (c.nonCapitalLossesClaim() != null
                && c.nonCapitalLossesClaim().compareTo(nonCapitalLossesAvailable(c)) > 0) {
            refused.add(NON_CAPITAL_LOSSES_CLAIM);
        }
        if (giftsRefused(c, null, totalAvailableGifts(c))) {
            refused.add(GIFTS_CLAIM);
        }
        if (c.estateGifts().signum() > 0 && estateGifts(c).signum() == 0) {
            refused.add(ESTATE_GIFTS);
        }
        if (c.cppDisabilityBenefits().compareTo(c.cppBenefits()) > 0) {
            refused.add("cppDisabilityBenefits");
        }
        refused.addAll(PayDeductionsModel.refusals(c, c.dateOfDeath()));
        if (c.minimumTaxCarryoverClaim() != null
                && c.minimumTaxCarryoverClaim().compareTo(c.minimumTaxCarryover()) > 0) {
            refused.add(MINIMUM_TAX_CARRYOVER_CLAIM);
        }
        // One alone has no spouse in the year; claimsSpouseAmount == true without support (or beside (b) only when
        // !supportsSpouse) is refused; beside valid support + (b), (b) itself is refused instead ("A refused (b)
        // refuses nothing else").
        if (Boolean.TRUE.equals(c.claimsSpouseAmount()) && !supportsSpouse(c)) {
            refused.add(SPOUSE_AMOUNT_CLAIM);
        }
        if (Boolean.TRUE.equals(c.claimsProvincialSpouseAmount()) && !supportsSpouse(c)) {
            refused.add(PROVINCIAL_SPOUSE_AMOUNT_CLAIM);
        }
        if (Boolean.TRUE.equals(c.claimsDisabilityAmount()) && !c.disability()) {
            refused.add(DISABILITY_AMOUNT_CLAIM);
        }
        if (c.foreignTaxDeducted().compareTo(tax) > 0) {
            refused.add(FOREIGN_TAX_DEDUCTION);
        } else if (c.foreignTaxCreditClaimed() != null
                && c.foreignTaxCreditClaimed().compareTo(creditableTax(c)) > 0) {
            refused.add(FOREIGN_TAX_CREDIT);
        }
        for (int i = 0; i < c.t3Slips().size(); i++) {
            var slip = c.t3Slips().get(i);
            if (slip.qualifyingPensionIncome().compareTo(slip.otherIncome()) > 0) {
                refused.add("t3Slips[" + i + "].qualifyingPensionIncome");
            }
        }
        var slots = dependantSlots(c);
        refused.addAll(RightsOrThingsModel.refusals(c));
        refused.addAll(
                dependantRefusals(java.util.List.of(c), slots, java.util.List.of(PersonalTaxCase.Claimant.FIRST)));
        boolean coupled = c.spouseNetIncome() != null;
        refused.addAll(medicalRefusals(
                java.util.List.of(c),
                slots,
                coupled
                        ? java.util.List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND)
                        : java.util.List.of(PersonalTaxCase.Claimant.FIRST),
                coupled));
        refused.addAll(childCareRefusals(c, slots, -1));
        return refused;
    }

    /**
     * All dependant claimant refusals gathered on {@code dependants[j].claims.<field>} across one or two taxpayers in
     * {@code people} and {@code slots}.
     */
    static java.util.List<String> dependantRefusals(
            java.util.List<PersonalTaxCase> people,
            java.util.List<DependantSlot> slots,
            java.util.List<PersonalTaxCase.Claimant> knownClaimants) {
        var asGiven = dependantRefusalsReading(people, slots, knownClaimants);
        // The caregiver amount's (b.1)(ii) "may deduct an amount under paragraph (b)" reads who may claim (b) from the
        // facts and the agreement the (b) namings make (s. 118(4)(b)); Ontario's s. 9(4) "is entitled to a deduction
        // under paragraph 118 (1) (b)" reads the same, with the agreement a child's (b.1) through (ii) makes too. Each
        // reads the claims it depends on as they stand, a refused one none.
        var namings =
                asGiven.stream().filter(PersonalTaxModel::isFederalBNaming).toList();
        var caregivers =
                namings.isEmpty() ? asGiven : dependantRefusalsReading(people, without(slots, namings), knownClaimants);
        var standing = new java.util.ArrayList<>(namings);
        caregivers.stream().filter(field -> isChildCaregiver(field, slots)).forEach(standing::add);
        var provincial = standing.isEmpty()
                ? asGiven
                : dependantRefusalsReading(people, without(slots, standing), knownClaimants);
        var refused = new java.util.LinkedHashSet<String>();
        for (String field : asGiven) {
            if (!readsFederalB(field, slots)) {
                refused.add(field);
            }
        }
        for (String field : caregivers) {
            if (isChildCaregiver(field, slots)) {
                refused.add(field);
            }
        }
        for (String field : provincial) {
            if (readsFederalB(field, slots) && !isChildCaregiver(field, slots)) {
                refused.add(field);
            }
        }
        return java.util.List.copyOf(refused);
    }

    private static boolean isFederalBNaming(String field) {
        return field.endsWith(".claims.eligibleDependantClaimantId")
                || field.endsWith(".claims.rightsOrThingsEligibleDependantClaimantId");
    }

    /** The claims that read who may claim (b): the caregiver amount for a child, the provincial amounts for (b). */
    private static boolean readsFederalB(String field, java.util.List<DependantSlot> slots) {
        return isChildCaregiver(field, slots)
                || field.endsWith(".claims.provincialEligibleDependantClaimantId")
                || field.endsWith(".claims.rightsOrThingsProvincialEligibleDependantClaimantId");
    }

    private static boolean isChildCaregiver(String field, java.util.List<DependantSlot> slots) {
        if (!field.endsWith(".claims.caregiverClaimantId")) {
            return false;
        }
        int index = Integer.parseInt(field.substring("dependants[".length(), field.indexOf(']')));
        return slots.stream().anyMatch(slot -> slot.index() == index && slot.isChild());
    }

    /** The slots with each of {@code fields} (a (b) naming, a caregiver naming) read as not given. */
    private static java.util.List<DependantSlot> without(
            java.util.List<DependantSlot> slots, java.util.List<String> fields) {
        return slots.stream().map(slot -> without(slot, fields)).toList();
    }

    private static DependantSlot without(DependantSlot slot, java.util.List<String> namings) {
        var claims = slot.claims();
        String prefix = "dependants[" + slot.index() + "].claims.";
        if (claims == null) {
            return slot;
        }
        var b = claims.toBuilder();
        if (namings.contains(prefix + "eligibleDependantClaimantId")) {
            b.eligibleDependantClaimant(null);
        }
        if (namings.contains(prefix + "rightsOrThingsEligibleDependantClaimantId")) {
            b.rightsOrThingsEligibleDependantClaimant(null);
        }
        if (namings.contains(prefix + "caregiverClaimantId")) {
            b.caregiverClaimant(null);
        }
        return new DependantSlot(
                slot.index(),
                slot.isChild(),
                slot.age(),
                slot.netIncome(),
                slot.relationship(),
                slot.infirm(),
                slot.disabled(),
                slot.medicalExpenses(),
                b.build(),
                slot.adultElsewhereCaregiver(),
                slot.adultElsewhereOntarioCaregiver(),
                slot.adultElsewhereDisability(),
                slot.adultElsewhereOntarioDisability());
    }

    private static java.util.List<String> dependantRefusalsReading(
            java.util.List<PersonalTaxCase> people,
            java.util.List<DependantSlot> slots,
            java.util.List<PersonalTaxCase.Claimant> knownClaimants) {
        var refused = new java.util.LinkedHashSet<String>();
        var finalBByClaimant = new java.util.EnumMap<PersonalTaxCase.Claimant, java.util.List<Integer>>(
                PersonalTaxCase.Claimant.class);
        var provBByClaimant = new java.util.EnumMap<PersonalTaxCase.Claimant, java.util.List<Integer>>(
                PersonalTaxCase.Claimant.class);
        var rotBByClaimant = new java.util.EnumMap<PersonalTaxCase.Claimant, java.util.List<Integer>>(
                PersonalTaxCase.Claimant.class);
        var rotProvBByClaimant = new java.util.EnumMap<PersonalTaxCase.Claimant, java.util.List<Integer>>(
                PersonalTaxCase.Claimant.class);
        boolean hasRotFedDep = false;
        for (DependantSlot slot : slots) {
            var claims = slot.claims();
            if (claims == null) {
                continue;
            }
            recordFieldList(finalBByClaimant, claims.eligibleDependantClaimant(), slot.index());
            recordFieldList(provBByClaimant, claims.provincialEligibleDependantClaimant(), slot.index());
            recordFieldList(rotBByClaimant, claims.rightsOrThingsEligibleDependantClaimant(), slot.index());
            recordFieldList(
                    rotProvBByClaimant, claims.rightsOrThingsProvincialEligibleDependantClaimant(), slot.index());
            if (claims.rightsOrThingsEligibleDependantClaimant() != null) {
                hasRotFedDep = true;
            }
        }
        for (DependantSlot slot : slots) {
            var claims = slot.claims();
            if (claims == null) {
                continue;
            }
            String prefix = "dependants[" + slot.index() + "].claims.";
            // 1) Federal eligible dependant (30400, s. 118(1)(b))
            var fedB = claims.eligibleDependantClaimant();
            if (isNamed(fedB)) {
                PersonalTaxCase claimant = personFor(people, fedB);
                if (!allowedClaimant(claims, fedB, knownClaimants)
                        || claimant == null
                        || isClaimingA(claimant)
                        || !canClaimBForPerson(claimant, people.size() > 1 || claimant.spouseNetIncome() != null)
                        || (claims.eligibleDependantClaimantIds() != null
                                && !claims.eligibleDependantClaimantIds().contains(fedB))
                        || !eligibleDependantRelationshipAndAge(slot)
                        || finalBByClaimant
                                        .getOrDefault(fedB, java.util.List.of())
                                        .size()
                                > 1
                        || crossPersonBConflict(people, finalBByClaimant, rotBByClaimant, fedB, slot.index())) {
                    refused.add(prefix + "eligibleDependantClaimantId");
                }
            }
            // 2) Caregiver (30500 under 18 s. 118(1)(b.1); 30450 18+ s. 118(1)(d))
            var cg = claims.caregiverClaimant();
            if (isNamed(cg)) {
                PersonalTaxCase claimant = personFor(people, cg);
                boolean ok = allowedClaimant(claims, cg, knownClaimants) && claimant != null && slot.infirm();
                if (ok && slot.isChild()) {
                    ok = slot.relationship() == PersonalTaxCase.Relationship.CHILD
                            && caregiverUnder18Permitted(people, claimant, claims);
                } else if (ok) {
                    ok = !adultBarredByFourC(people, slot, claims, slots);
                }
                if (!ok) {
                    refused.add(prefix + "caregiverClaimantId");
                }
            }
            // 3) Disability transfer (31800, s. 118.3(2))
            var dis = claims.disabilityClaimant();
            if (isNamed(dis)) {
                PersonalTaxCase claimant = personFor(people, dis);
                if (!allowedClaimant(claims, dis, knownClaimants)
                        || claimant == null
                        || !slot.disabled()
                        || !disabilityTransferPermitted(people, claimant, slot, claims, slots)) {
                    refused.add(prefix + "disabilityClaimantId");
                }
            }
            // 4) Separate s. 70(2) return eligible dependant (30400)
            var rotB = claims.rightsOrThingsEligibleDependantClaimant();
            if (isNamed(rotB)) {
                PersonalTaxCase claimant = personFor(people, rotB);
                Boolean rotSpouse = RightsOrThingsModel.rotClaimsSpouseAmount(claimant);
                boolean hasRot = claimant != null
                        && claimant.finalReturn()
                        && claimant.employmentOwedAtDeath().signum() > 0
                        && !Boolean.FALSE.equals(claimant.electsRightsOrThings());
                if (!allowedClaimant(claims, rotB, knownClaimants)
                        || !hasRot
                        || isClaimingA(claimant)
                        || Boolean.TRUE.equals(rotSpouse)
                        || !canClaimBForPerson(claimant, people.size() > 1 || claimant.spouseNetIncome() != null)
                        || (claims.eligibleDependantClaimantIds() != null
                                && !claims.eligibleDependantClaimantIds().contains(rotB))
                        || !eligibleDependantRelationshipAndAge(slot)
                        || rotBByClaimant
                                        .getOrDefault(rotB, java.util.List.of())
                                        .size()
                                > 1
                        || crossPersonBConflict(people, finalBByClaimant, rotBByClaimant, rotB, slot.index())) {
                    refused.add(prefix + "rightsOrThingsEligibleDependantClaimantId");
                }
            }
            // 5) Provincial eligible dependant (ON428 58160)
            var provB = claims.provincialEligibleDependantClaimant();
            if (isNamed(provB)) {
                PersonalTaxCase claimant = personFor(people, provB);
                boolean claimingFedA = claimant != null && isClaimingA(claimant);
                boolean provSpouseConflict =
                        claimant != null && Boolean.TRUE.equals(claimant.claimsProvincialSpouseAmount());
                boolean selfFedBOnOtherSlot = selfClaimedBOnOtherSlot(finalBByClaimant, provB, slot.index());
                boolean otherFedBOnSamePersonOrHome = claimant != null
                        && otherClaimedFedB(people, finalBByClaimant, rotBByClaimant, provB, slot.index());
                if (!allowedClaimant(claims, provB, knownClaimants)
                        || claimant == null
                        || claimingFedA
                        || provSpouseConflict
                        || selfFedBOnOtherSlot
                        || otherFedBOnSamePersonOrHome
                        || !canClaimBForPerson(claimant, people.size() > 1 || claimant.spouseNetIncome() != null)
                        || (claims.eligibleDependantClaimantIds() != null
                                && !claims.eligibleDependantClaimantIds().contains(provB))
                        || !eligibleDependantRelationshipAndAge(slot)
                        || !OntarioTaxModel.entitledUnderFederalB(claimant, slot)
                        || provBByClaimant
                                        .getOrDefault(provB, java.util.List.of())
                                        .size()
                                > 1
                        || crossPersonBConflict(people, provBByClaimant, rotProvBByClaimant, provB, slot.index())) {
                    refused.add(prefix + "provincialEligibleDependantClaimantId");
                }
            }
            // 6) Separate s. 70(2) provincial eligible dependant (ON428 58160)
            var rotProvB = claims.rightsOrThingsProvincialEligibleDependantClaimant();
            if (isNamed(rotProvB)) {
                PersonalTaxCase claimant = personFor(people, rotProvB);
                boolean hasRot = claimant != null
                        && claimant.finalReturn()
                        && claimant.employmentOwedAtDeath().signum() > 0
                        && !Boolean.FALSE.equals(claimant.electsRightsOrThings());
                Boolean rotSpouse = RightsOrThingsModel.rotClaimsSpouseAmount(claimant);
                boolean claimingFinalFedA = claimant != null && isClaimingA(claimant);
                boolean claimingRotFedA =
                        claimant != null && Boolean.TRUE.equals(rotSpouse) && supportsSpouse(claimant);
                Boolean rotProvSpouse = RightsOrThingsModel.rotClaimsProvincialSpouseAmount(claimant);
                boolean selfRotFedBOnOtherSlot = (hasRotFedDep || rotSpouse != null)
                        ? selfClaimedBOnOtherSlot(rotBByClaimant, rotProvB, slot.index())
                        : selfClaimedBOnOtherSlot(finalBByClaimant, rotProvB, slot.index());
                boolean otherFedBOnSamePersonOrHome = claimant != null
                        && otherClaimedFedB(people, finalBByClaimant, rotBByClaimant, rotProvB, slot.index());
                if (!allowedClaimant(claims, rotProvB, knownClaimants)
                        || !hasRot
                        || claimingFinalFedA
                        || claimingRotFedA
                        || Boolean.TRUE.equals(rotProvSpouse)
                        || selfRotFedBOnOtherSlot
                        || otherFedBOnSamePersonOrHome
                        || !canClaimBForPerson(claimant, people.size() > 1 || claimant.spouseNetIncome() != null)
                        || (claims.eligibleDependantClaimantIds() != null
                                && !claims.eligibleDependantClaimantIds().contains(rotProvB))
                        || !eligibleDependantRelationshipAndAge(slot)
                        || rotProvBByClaimant
                                        .getOrDefault(rotProvB, java.util.List.of())
                                        .size()
                                > 1
                        || crossPersonBConflict(people, provBByClaimant, rotProvBByClaimant, rotProvB, slot.index())) {
                    refused.add(prefix + "rightsOrThingsProvincialEligibleDependantClaimantId");
                }
            }
        }
        return java.util.List.copyOf(refused);
    }

    private static void recordFieldList(
            Map<PersonalTaxCase.Claimant, java.util.List<Integer>> map,
            PersonalTaxCase.@Nullable Claimant claimant,
            int index) {
        if (isNamed(claimant)) {
            map.computeIfAbsent(claimant, k -> new java.util.ArrayList<>()).add(index);
        }
    }

    private static boolean isNamed(PersonalTaxCase.@Nullable Claimant claimant) {
        return claimant != null && claimant != PersonalTaxCase.Claimant.NOBODY;
    }

    private static boolean allowedClaimant(
            PersonalTaxCase.DependantClaims claims,
            PersonalTaxCase.Claimant claimant,
            java.util.List<PersonalTaxCase.Claimant> known) {
        return known.contains(claimant)
                && (claims.claimantIds().isEmpty() || claims.claimantIds().contains(claimant));
    }

    private static @Nullable PersonalTaxCase personFor(
            java.util.List<PersonalTaxCase> people, PersonalTaxCase.@Nullable Claimant claimant) {
        if (claimant == PersonalTaxCase.Claimant.FIRST && !people.isEmpty()) {
            return people.getFirst();
        }
        if (claimant == PersonalTaxCase.Claimant.SECOND && people.size() > 1) {
            return people.get(1);
        }
        return null;
    }

    private static boolean eligibleDependantRelationshipAndAge(DependantSlot slot) {
        if (slot.relationship() == PersonalTaxCase.Relationship.NIECE_OR_NEPHEW) {
            return false;
        }
        return slot.isChild()
                || slot.infirm()
                || slot.relationship() == PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT;
    }

    static boolean canClaimBForPerson(PersonalTaxCase person, boolean hasSpouseInYear) {
        return canClaimEligibleDependantByMaritalStatus(person, hasSpouseInYear);
    }

    private static boolean selfClaimedBOnOtherSlot(
            Map<PersonalTaxCase.Claimant, java.util.List<Integer>> fedBByClaimant,
            PersonalTaxCase.Claimant claimant,
            int slotIndex) {
        return fedBByClaimant.getOrDefault(claimant, java.util.List.of()).stream()
                .anyMatch(idx -> idx != slotIndex);
    }

    private static boolean otherClaimedFedB(
            java.util.List<PersonalTaxCase> people,
            Map<PersonalTaxCase.Claimant, java.util.List<Integer>> finalFedB,
            Map<PersonalTaxCase.Claimant, java.util.List<Integer>> rotFedB,
            PersonalTaxCase.Claimant claimant,
            int slotIndex) {
        return crossPersonBConflict(people, finalFedB, rotFedB, claimant, slotIndex);
    }

    private static boolean crossPersonBConflict(
            java.util.List<PersonalTaxCase> people,
            Map<PersonalTaxCase.Claimant, java.util.List<Integer>> finalClaims,
            Map<PersonalTaxCase.Claimant, java.util.List<Integer>> rotClaims,
            PersonalTaxCase.Claimant claimant,
            int slotIndex) {
        if (people.size() < 2) {
            return false;
        }
        PersonalTaxCase.Claimant other = claimant == PersonalTaxCase.Claimant.FIRST
                ? PersonalTaxCase.Claimant.SECOND
                : PersonalTaxCase.Claimant.FIRST;
        var otherFinal = finalClaims.getOrDefault(other, java.util.List.of());
        var otherRot = rotClaims.getOrDefault(other, java.util.List.of());
        if (otherFinal.contains(slotIndex) || otherRot.contains(slotIndex)) {
            return true;
        }
        PersonalTaxCase first = people.getFirst();
        PersonalTaxCase second = people.get(1);
        if (first.joinedInYear() || first.separatedInYear() || second.joinedInYear() || second.separatedInYear()) {
            return false;
        }
        return !otherFinal.isEmpty() || !otherRot.isEmpty();
    }

    /**
     * s. 118(1)(b.1): (i) child lives throughout the year with both parents, OR (ii) claimant does not claim (a) and
     * could deduct (b) for this child ignoring (4)(a), (4)(b)'s same-establishment rule and the child's income.
     */
    private static boolean caregiverUnder18Permitted(
            java.util.List<PersonalTaxCase> people, PersonalTaxCase claimant, PersonalTaxCase.DependantClaims claims) {
        boolean coupled = people.size() > 1;
        if (coupled
                && !claimant.joinedInYear()
                && !claimant.separatedInYear()
                && (!claimant.noSpouseAtYearEnd() || claimant.deathOnLastDay())) {
            return true;
        }
        boolean hasSpouse = coupled || claimant.spouseNetIncome() != null;
        if (isClaimingA(claimant) || !canClaimBForPerson(claimant, hasSpouse)) {
            return false;
        }
        if (claims.eligibleDependantClaimantIds() != null
                && !claims.eligibleDependantClaimantIds().contains(claimant.claimantSelf())) {
            return false;
        }
        var fedB = claims.eligibleDependantClaimant();
        if (isNamed(fedB) && fedB != claimant.claimantSelf()) {
            return false;
        }
        var rotB = claims.rightsOrThingsEligibleDependantClaimant();
        return !(isNamed(rotB) && rotB != claimant.claimantSelf());
    }

    /**
     * s. 118(4)(c): true if anyone eligible in the household is entitled to (a) or (b) in respect of the dependant,
     * respecting s. 118(4)(a) which ends entitlement to (b) for other dependants once (b) is deducted for one.
     */
    static boolean adultBarredByFourC(
            java.util.List<PersonalTaxCase> people,
            DependantSlot slot,
            PersonalTaxCase.@Nullable DependantClaims claims,
            java.util.List<DependantSlot> allSlots) {
        if (!eligibleDependantRelationshipAndAge(slot)) {
            return false;
        }
        if (claims != null && claims.eligibleDependantClaimant() == PersonalTaxCase.Claimant.ELSEWHERE) {
            return true;
        }
        if (people.size() == 1 && spouseMayClaimSlot(people.getFirst(), slot)) {
            return true;
        }
        for (PersonalTaxCase p : people) {
            boolean hasSpouse = people.size() > 1 || p.spouseNetIncome() != null;
            if (!canClaimBForPerson(p, hasSpouse) || isClaimingA(p)) {
                continue;
            }
            if (claimedBOnDifferentSlot(p, slot, allSlots)) {
                continue;
            }
            if (claims == null) {
                return true;
            }
            var id = p.claimantSelf();
            boolean inIds =
                    claims.claimantIds().isEmpty() || claims.claimantIds().contains(id);
            boolean inBIds = claims.eligibleDependantClaimantIds() == null
                    || claims.eligibleDependantClaimantIds().contains(id);
            if (inIds && inBIds) {
                return true;
            }
        }
        return false;
    }

    static boolean spouseMayClaimSlot(PersonalTaxCase c, DependantSlot slot) {
        var target = targetOfSlot(c, slot);
        if (target == null) {
            return false;
        }
        return switch (target) {
            case FIRST_CHILD -> c.spouseMayClaimChildAsEligibleDependant();
            case SECOND_CHILD -> c.spouseMayClaimSecondChildAsEligibleDependant();
            case FIRST_ADULT -> c.spouseMayClaimFirstAdultAsEligibleDependant();
            case SECOND_ADULT -> c.spouseMayClaimSecondAdultAsEligibleDependant();
            case UNKNOWN -> false;
        };
    }

    private static boolean claimedBOnDifferentSlot(
            PersonalTaxCase p, DependantSlot slot, java.util.List<DependantSlot> allSlots) {
        var me = p.claimantSelf();
        for (DependantSlot other : allSlots) {
            var otherClaims = other.claims();
            if (other.index() == slot.index() || otherClaims == null || otherClaims.eligibleDependantClaimant() != me) {
                continue;
            }
            if (!eligibleDependantRelationshipAndAge(other)) {
                continue;
            }
            boolean inIds = otherClaims.claimantIds().isEmpty()
                    || otherClaims.claimantIds().contains(me);
            boolean inBIds = otherClaims.eligibleDependantClaimantIds() == null
                    || otherClaims.eligibleDependantClaimantIds().contains(me);
            if (inIds && inBIds) {
                return true;
            }
        }
        var target = targetOfSlot(p, slot);
        var legacyOrExplicitTarget = FederalTaxModel.claimedEligibleDependantTarget(p);
        return target != null && legacyOrExplicitTarget != null && legacyOrExplicitTarget != target;
    }

    static PersonalTaxCase.@Nullable ChildTarget targetOfSlot(PersonalTaxCase c, DependantSlot slot) {
        int idx = 0;
        if (c.childAge() != null) {
            if (slot.index() == idx++) {
                return PersonalTaxCase.ChildTarget.FIRST_CHILD;
            }
        }
        if (c.secondChildAge() != null) {
            if (slot.index() == idx++) {
                return PersonalTaxCase.ChildTarget.SECOND_CHILD;
            }
        }
        if (c.adultDependantIncome() != null) {
            if (slot.index() == idx++) {
                return PersonalTaxCase.ChildTarget.FIRST_ADULT;
            }
        }
        if (c.secondAdultDependantIncome() != null && slot.index() == idx) {
            return PersonalTaxCase.ChildTarget.SECOND_ADULT;
        }
        return null;
    }

    /**
     * s. 118.3(2)(a): if anyone claimed (b) (30400) for this dependant, ONLY that claimant may claim 31800 (Folio
     * S1-F1-C2 ¶2.35.1); else (2)(a)(ii) requires eligibility under (b) (ignoring marriage) or (d) (if infirm and at 18
     * not barred by (4)(c)).
     */
    private static boolean disabilityTransferPermitted(
            java.util.List<PersonalTaxCase> people,
            PersonalTaxCase claimant,
            DependantSlot slot,
            PersonalTaxCase.DependantClaims claims,
            java.util.List<DependantSlot> allSlots) {
        var me = claimant.claimantSelf();
        var fedB = claims.eligibleDependantClaimant();
        if (isNamed(fedB) && fedB != me) {
            return false;
        }
        var rotB = claims.rightsOrThingsEligibleDependantClaimant();
        if (isNamed(rotB) && rotB != me) {
            return false;
        }
        if (!slot.isChild()
                && slot.relationship() != PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT
                && !slot.infirm()) {
            return false;
        }
        boolean canViaBIfUnmarried = eligibleDependantRelationshipAndAge(slot);
        boolean canViaD = slot.infirm() && !adultBarredByFourC(people, slot, claims, allSlots);
        return canViaBIfUnmarried || canViaD;
    }

    /** s. 126(7) "non-business-income tax": the tax paid less what s. 20(11) deducts. */
    public static BigDecimal nonBusinessIncomeTax(PersonalTaxCase c) {
        return totalForeignTaxPaid(c).subtract(foreignTaxDeduction(c));
    }

    /**
     * T2209 line 1, s. 126(1)(a)'s "non-business-income tax paid" to the one other country: on the foreign property,
     * less what s. 20(11) and (12) deduct ((b), (c)), and a U.S. state's on the U.S. social security benefits less the
     * part "that can reasonably be regarded as relating to an amount that was deductible under subparagraph
     * 110(1)(f)(i)" ((i)): the tax falls on the portion the state taxed, 15% of which is deductible under (f)(i) as
     * every dollar of the benefits is; read as the tax falling on each dollar of that portion alike, so the part is 15%
     * of the tax, to the cent (the words leave how "reasonably" open; the state's own rates on it aren't facts the case
     * has).
     * Neither s. 20(11) nor (12) touches the state's tax: both are for income from property (or business).
     */
    public static BigDecimal creditableTax(PersonalTaxCase c) {
        BigDecimal state = c.usSocialSecurityStateTaxPaid();
        return nonBusinessIncomeTax(c)
                .subtract(foreignTaxDeductedUnder2012(c))
                .add(state.subtract(line(state.multiply(US_SOCIAL_SECURITY_EXEMPT))));
    }

    /**
     * s. 126(1)(b): the share of the tax that (i) the qualifying income from that country, its income from the property
     * computed with s. 20(11)'s and s. 20(12)'s deductions (each "in computing the income ... from ... property"), is
     * of (ii) the income less s. 110(1)(f) and s. 111(1)(b)'s deductions; nil without either. Uncapped: "that
     * proportion of the tax ... that (i) ... is of (ii)" is the tax × (i) / (ii), more than the tax where deductions
     * outside (ii)(A)(III) (an RRSP's, carrying charges) take (ii) below (i); s. 126(1)'s only bound is (a)'s "not
     * exceeding" (b), and where the Act limits a credit by the tax it says so (s. 126(2)(c)). T2209 note (2)'s cap
     * (the net income where the foreign income is more) is the form's.
     */
    public static BigDecimal foreignShare(PersonalTaxCase c) {
        BigDecimal qualifying = qualifyingIncome(c);
        // (ii)(A)(I): the income computed without reference to s. 20(1)(ww); (III) deducts s. 110(1)(f).
        BigDecimal base = incomeWithoutSplitDeduction(c)
                .subtract(otherPaymentsDeduction(c))
                .subtract(treatyExemptDeduction(c))
                .subtract(netCapitalLossesClaimed(c));
        return base.signum() <= 0 ? BigDecimal.ZERO : qualifying.divide(base, MathContext.DECIMAL128);
    }

    /**
     * s. 126(1)(b)(i): the qualifying incomes from the one other country: the income from the foreign property, and of
     * the U.S. social security benefits the portion a U.S. state taxed. The benefits are tax-exempt income (s. 126(7):
     * the convention's Art. XVIII(5) leaves them "taxable only" in Canada), which s. 126(9)(a)(iii) leaves out; but "if
     * any income from a source ... would be tax-exempt income but for the fact that a portion of the income is subject
     * to an income or profits tax imposed by the government of a country other than Canada, the portion is deemed to be
     * income from a separate source" (s. 126(6)(c)), not tax-exempt, counted "without reference to ... any portion of
     * income that was deductible under subparagraph 110(1)(f)(i)" (s. 126(9)(a)(i)): the portion less 15% of it.
     */
    public static BigDecimal qualifyingIncome(PersonalTaxCase c) {
        BigDecimal taxed = c.usSocialSecurityBenefitsStateTaxed();
        return foreignPropertyIncomeOrLoss(c)
                .add(taxed.subtract(line(taxed.multiply(US_SOCIAL_SECURITY_EXEMPT))))
                .max(BigDecimal.ZERO);
    }

    /** The income from the foreign property, computed with s. 20(11)'s, s. 20(12)'s, and s. 4(3)'s deductions. */
    public static BigDecimal foreignPropertyIncome(PersonalTaxCase c) {
        return foreignPropertyIncomeOrLoss(c).max(BigDecimal.ZERO);
    }

    private static BigDecimal foreignPropertyIncomeOrLoss(PersonalTaxCase c) {
        return totalForeignIncome(c)
                .subtract(foreignTaxDeduction(c))
                .subtract(foreignTaxDeductedUnder2012(c))
                .subtract(c.foreignCarryingCharges());
    }

    private static <T> BigDecimal sum(java.util.List<T> items, java.util.function.Function<T, BigDecimal> field) {
        BigDecimal total = BigDecimal.ZERO;
        for (T item : items) {
            total = total.add(field.apply(item));
        }
        return total;
    }

    static BigDecimal nonEligibleGrossUp(BigDecimal actual) {
        return line(actual.multiply(PersonalReferenceData.latestFederal().nonEligibleDividendGrossUpRate()));
    }

    static BigDecimal eligibleGrossUp(BigDecimal actual) {
        return line(actual.multiply(PersonalReferenceData.latestFederal().eligibleDividendGrossUpRate()));
    }

    private static BigDecimal taxableNonEligible(BigDecimal actual) {
        return line(actual.multiply(
                BigDecimal.ONE.add(PersonalReferenceData.latestFederal().nonEligibleDividendGrossUpRate())));
    }

    private static BigDecimal taxableEligible(BigDecimal actual) {
        return line(actual.multiply(
                BigDecimal.ONE.add(PersonalReferenceData.latestFederal().eligibleDividendGrossUpRate())));
    }

    static BigDecimal interestIncome(PersonalTaxCase c) {
        return c.interest()
                .add(sum(c.t5Slips(), PersonalTaxCase.T5Slip::interest))
                .add(sum(c.t5Slips(), PersonalTaxCase.T5Slip::foreignIncome))
                .add(sum(c.t3Slips(), PersonalTaxCase.T3Slip::foreignNonBusinessIncome));
    }

    static BigDecimal slipCapitalGains(PersonalTaxCase c) {
        return sum(c.t5Slips(), PersonalTaxCase.T5Slip::capitalGainsDividends);
    }

    static BigDecimal trustCapitalGains(PersonalTaxCase c) {
        return sum(c.t3Slips(), PersonalTaxCase.T3Slip::capitalGains);
    }

    /** Schedule 3: the year's gains less its losses, the estate's transferred to the last year among them. */
    public static BigDecimal totalCapitalGains(PersonalTaxCase c) {
        return c.capitalGains()
                .add(slipCapitalGains(c))
                .add(trustCapitalGains(c))
                .subtract(c.capitalLossesTransferred());
    }

    static BigDecimal qualifiedPensionIncome(PersonalTaxCase c) {
        return c.pensionIncome().add(sum(c.t3Slips(), PersonalTaxCase.T3Slip::qualifyingPensionIncome));
    }

    static BigDecimal line11500PensionIncome(PersonalTaxCase c) {
        return qualifiedPensionIncome(c)
                .add(c.age() >= 65 ? c.rrifPayments() : BigDecimal.ZERO)
                .add(c.usSocialSecurityBenefits());
    }

    /**
     * s. 118(7): at 65 or older "pension income", the qualified pension income with a RRIF's and a LIF's payments
     * ((a)(iii), (iv)); before, the qualified pension income alone. What s. 118(3) credits and s. 60.03(1) "eligible
     * pension income" splits.
     */
    public static BigDecimal eligiblePensionIncome(PersonalTaxCase c) {
        return qualifiedPensionIncome(c).add(c.age() >= 65 ? c.rrifPayments() : BigDecimal.ZERO);
    }

    static BigDecimal trustNonPensionOtherIncome(PersonalTaxCase c) {
        return sum(c.t3Slips(), s -> s.otherIncome().subtract(s.qualifyingPensionIncome()));
    }

    static BigDecimal line13000OtherIncome(PersonalTaxCase c) {
        return c.otherIncome()
                .add(c.splitOtherIncome())
                .add(c.age() < 65 ? c.rrifPayments() : BigDecimal.ZERO)
                .add(trustNonPensionOtherIncome(c));
    }

    static BigDecimal regularActualEligibleDividends(PersonalTaxCase c) {
        return c.eligibleDividends()
                .add(sum(c.t5Slips(), PersonalTaxCase.T5Slip::eligibleDividends))
                .add(sum(c.t3Slips(), PersonalTaxCase.T3Slip::eligibleDividends));
    }

    static BigDecimal regularActualNonEligibleDividends(PersonalTaxCase c) {
        return c.nonEligibleDividends()
                .add(sum(c.t5Slips(), PersonalTaxCase.T5Slip::nonEligibleDividends))
                .add(sum(c.t3Slips(), PersonalTaxCase.T3Slip::nonEligibleDividends));
    }

    private static BigDecimal regularTaxableNonEligibleDividends(PersonalTaxCase c) {
        return taxableNonEligible(c.nonEligibleDividends())
                .add(sum(c.t5Slips(), s -> taxableNonEligible(s.nonEligibleDividends())))
                .add(sum(c.t3Slips(), s -> taxableNonEligible(s.nonEligibleDividends())));
    }

    private static BigDecimal regularTaxableEligibleDividends(PersonalTaxCase c) {
        return taxableEligible(c.eligibleDividends())
                .add(sum(c.t5Slips(), s -> taxableEligible(s.eligibleDividends())))
                .add(sum(c.t3Slips(), s -> taxableEligible(s.eligibleDividends())));
    }

    public static BigDecimal taxableDividends(PersonalTaxCase c) {
        return regularTaxableNonEligibleDividends(c).add(regularTaxableEligibleDividends(c));
    }

    static BigDecimal line12010TaxableDividends(PersonalTaxCase c) {
        return regularTaxableNonEligibleDividends(c).add(taxableNonEligible(c.splitNonEligibleDividends()));
    }

    static BigDecimal line12000TaxableDividends(PersonalTaxCase c) {
        return line12010TaxableDividends(c)
                .add(regularTaxableEligibleDividends(c))
                .add(taxableEligible(c.splitEligibleDividends()));
    }

    /**
     * T1 line 12700, Schedule 3 line 19900: s. 38(a)'s half of the year's gains less its losses (including Schedule 3
     * lines 17400 and 17600 from T5/T3 slips, s. 104(21)), nil when the losses are more (s. 3(b) takes the excess
     * only; the rest is the year's net capital loss, used in no other year's case here).
     */
    public static BigDecimal taxableCapitalGains(PersonalTaxCase c) {
        BigDecimal net = totalCapitalGains(c).max(BigDecimal.ZERO);
        BigDecimal taxable = line(net.multiply(inclusion(c)));
        var change = c.inclusionChange();
        if (change != null && c.year() >= change.from() && change.lowerRate() != null) {
            BigDecimal reduction =
                    line(net.min(change.lowerRateUpTo()).multiply(change.rate().subtract(change.lowerRate())));
            taxable = taxable.subtract(reduction);
        }
        return taxable;
    }

    /**
     * T1 line 23400, s. 3(c) to (f) but for s. 60(w): less the Subdivision E deductions (the enhanced contributions,
     * s. 60(e.1); the RRSP premiums, s. 146(5)) and the employment expenses (s. 8(1), line 22900), nil where they're
     * more. It is s. 180.2(1)'s adjusted income: no other amount that definition leaves out reaches these cases.
     */
    public static BigDecimal netIncomeBeforeAdjustments(PersonalTaxCase c) {
        return incomeBeforeAdjustments(c, splitIncome(c), childCareDeduction(c));
    }

    /**
     * s. 3 on the year's incomes less its deductions, s. 20(1)(ww)'s taken as {@code splitDeduction} and s. 63's as
     * {@code childCare}; nil at least.
     */
    private static BigDecimal incomeBeforeAdjustments(
            PersonalTaxCase c, BigDecimal splitDeduction, BigDecimal childCare) {
        return unflooredIncomeBeforeAdjustments(c, splitDeduction, childCare).max(BigDecimal.ZERO);
    }

    private static BigDecimal unflooredIncomeBeforeAdjustments(
            PersonalTaxCase c, BigDecimal splitDeduction, BigDecimal childCare) {
        return totalIncome(c).subtract(netIncomeDeductions(c, splitDeduction, childCare));
    }

    /**
     * Line 23300, "Add lines 35 to 52": lines 20800, 20805, 21000, 21200, 21400, 21500, 21900, 22100, 22215, 22900 and
     * 23200 (the case has no support payments, line 22000), s. 20(1)(ww)'s taken as {@code splitDeduction} and s. 63's
     * as {@code childCare}.
     */
    private static BigDecimal netIncomeDeductions(PersonalTaxCase c, BigDecimal splitDeduction, BigDecimal childCare) {
        return c.enhancedCppContributions()
                .add(selfEmployedContributionsDeduction(c))
                .add(c.rrspDeduction())
                .add(c.fhsaDeduction())
                .add(c.splitPensionDeducted())
                .add(c.carryingCharges())
                .add(c.disabilitySupportsDeduction())
                .add(c.movingExpenses())
                .add(childCare)
                .add(employmentDeductions(c))
                .add(otherDeductions(c, splitDeduction));
    }

    /**
     * Line 23200, "Other deductions": what no other line takes, s. 20(1)(j)'s loan repaid, s. 20(11)'s and s. 20(12)'s
     * foreign tax, the estate's terminal loss elected (s. 164(6)(d), which has no source line on the final return) and
     * s. 20(1)(ww)'s {@code splitDeduction}.
     */
    private static BigDecimal otherDeductions(PersonalTaxCase c, BigDecimal splitDeduction) {
        return c.shareholderLoanRepaid()
                .add(foreignTaxDeduction(c))
                .add(foreignTaxDeductedUnder2012(c))
                .add(c.terminalLossTransferred())
                .add(splitDeduction);
    }

    /**
     * T691 Part 1 line 1: taxable income before flooring lines 23400, 23600, and 26000 at zero (form instructions:
     * "if negative, show in brackets").
     */
    static BigDecimal unflooredTaxableIncome(PersonalTaxCase c) {
        return unflooredIncomeBeforeAdjustments(c, splitIncome(c), childCareDeduction(c))
                .subtract(socialBenefitsRepayment(c))
                .subtract(section110Deductions(c))
                .subtract(netCapitalLossesClaimed(c))
                .subtract(nonCapitalLossesClaimed(c));
    }

    /**
     * Taxation Act, 2007 s. 103.0.2(1) "adjusted income": the income computed without s. 20(1)(ww), 60(v.1), 60(w) and
     * s. 63, s. 3 worked anew without them (the cases have no EI benefits to repay under s. 60(v.1)).
     */
    public static BigDecimal careAdjustedIncome(PersonalTaxCase c) {
        return incomeBeforeAdjustments(c, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /**
     * s. 63(2)'s income: computed "without reference to this section and paragraphs 60(v.1) and 60(w)", so s.
     * 20(1)(ww)'s deduction in it.
     */
    public static BigDecimal incomeWithoutChildCare(PersonalTaxCase c) {
        return incomeBeforeAdjustments(c, splitIncome(c), BigDecimal.ZERO);
    }

    public static BigDecimal federalMedicalThreshold(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::medicalExpenseThreshold);
    }

    /**
     * Computed medical totals and child care/supervision amounts under s. 118.2(1) / TA 2007 s. 9(20) / s. 118.3(1)
     * C(a)(ii)(A) for {@code c}'s return.
     */
    record MedicalSummary(
            BigDecimal line33099,
            BigDecimal line33199,
            BigDecimal line58689,
            BigDecimal line58729,
            BigDecimal firstChildCare,
            BigDecimal secondChildCare,
            BigDecimal ownCare) {}

    static MedicalSummary medicalSummary(PersonalTaxCase c) {
        boolean hasEntries = !c.ownMedicalExpenses().isEmpty()
                || !c.spouseMedicalExpenses().isEmpty()
                || !c.firstChildMedicalExpenses().isEmpty()
                || !c.secondChildMedicalExpenses().isEmpty()
                || !c.firstAdultMedicalExpenses().isEmpty()
                || !c.secondAdultMedicalExpenses().isEmpty();
        if (!hasEntries) {
            return new MedicalSummary(
                    c.medicalExpenses(),
                    BigDecimal.ZERO,
                    c.medicalExpenses(),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO);
        }
        var me = c.claimantSelf();
        boolean coupled = c.spouseNetIncome() != null;
        java.util.List<PersonalTaxCase.Claimant> known = coupled
                ? java.util.List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND)
                : java.util.List.of(PersonalTaxCase.Claimant.FIRST);
        boolean firstDies = me == PersonalTaxCase.Claimant.FIRST ? c.finalReturn() : c.spouseFinalReturn();
        boolean secondDies = me == PersonalTaxCase.Claimant.SECOND ? c.finalReturn() : c.spouseFinalReturn();
        BigDecimal[] b33099 = {BigDecimal.ZERO, BigDecimal.ZERO};
        BigDecimal[] d33199 = {BigDecimal.ZERO, BigDecimal.ZERO};
        BigDecimal[] ee58689 = {BigDecimal.ZERO, BigDecimal.ZERO};
        BigDecimal[] gg58729 = {BigDecimal.ZERO, BigDecimal.ZERO};

        java.util.List<PersonalTaxCase.MedicalExpense> ownEntries = c.ownMedicalExpenses();
        if (c.medicalExpenses().signum() > 0) {
            var combined = new java.util.ArrayList<PersonalTaxCase.MedicalExpense>(ownEntries.size() + 1);
            combined.add(PersonalTaxCase.MedicalExpense.of(me, c.medicalExpenses()));
            combined.addAll(ownEntries);
            ownEntries = combined;
        }
        BigDecimal ownCare =
                accumulatePatientEntries(c, ownEntries, known, firstDies, secondDies, b33099, ee58689, true);
        if (coupled) {
            accumulateBPatient(c, c.spouseMedicalExpenses(), known, firstDies, secondDies, b33099, ee58689);
        }
        BigDecimal firstChildCare = BigDecimal.ZERO;
        BigDecimal secondChildCare = BigDecimal.ZERO;
        BigDecimal fedThresh = federalMedicalThreshold(c);
        BigDecimal onThresh = OntarioTaxModel.medicalThreshold(c);
        BigDecimal onDepCap = OntarioTaxModel.medicalDependantCap(c);
        for (DependantSlot slot : dependantSlots(c)) {
            if (slot.medicalExpenses().isEmpty()) {
                continue;
            }
            java.util.List<PersonalTaxCase.Claimant> allowed = slotAllowedPayers(slot, known);
            if (allowed.isEmpty()) {
                continue;
            }
            boolean inB = slot.isChild() && slot.relationship() == PersonalTaxCase.Relationship.CHILD;
            BigDecimal[] depFed = {BigDecimal.ZERO, BigDecimal.ZERO};
            BigDecimal[] depOnt = {BigDecimal.ZERO, BigDecimal.ZERO};
            BigDecimal careSum = accumulatePatientEntries(
                    c,
                    slot.medicalExpenses(),
                    allowed,
                    firstDies,
                    secondDies,
                    inB ? b33099 : depFed,
                    inB ? ee58689 : depOnt,
                    slot.isChild());
            if (slot.isChild()) {
                if (c.childAge() != null && slot.index() == 0) {
                    firstChildCare = careSum;
                } else {
                    secondChildCare = careSum;
                }
            }
            if (!inB) {
                BigDecimal depFedFloor =
                        fedThresh.min(line(slot.netIncome().max(BigDecimal.ZERO).multiply(new BigDecimal("0.03"))));
                BigDecimal depOntFloor =
                        onThresh.min(line(slot.netIncome().max(BigDecimal.ZERO).multiply(new BigDecimal("0.03"))));
                for (int p = 0; p < 2; p++) {
                    if (depFed[p].signum() > 0) {
                        d33199[p] =
                                d33199[p].add(depFed[p].subtract(depFedFloor).max(BigDecimal.ZERO));
                    }
                    if (depOnt[p].signum() > 0) {
                        gg58729[p] = gg58729[p].add(depOnt[p]
                                .subtract(depOntFloor)
                                .max(BigDecimal.ZERO)
                                .min(onDepCap));
                    }
                }
            }
        }
        int myIdx = me == PersonalTaxCase.Claimant.SECOND ? 1 : 0;
        return new MedicalSummary(
                b33099[myIdx], d33199[myIdx], ee58689[myIdx], gg58729[myIdx], firstChildCare, secondChildCare, ownCare);
    }

    private static java.util.List<PersonalTaxCase.Claimant> slotAllowedPayers(
            DependantSlot slot, java.util.List<PersonalTaxCase.Claimant> known) {
        var claims = slot.claims();
        if (claims == null || claims.claimantIds().isEmpty()) {
            return known;
        }
        var allowed = new java.util.ArrayList<PersonalTaxCase.Claimant>();
        for (var k : known) {
            if (claims.claimantIds().contains(k)) {
                allowed.add(k);
            }
        }
        return allowed;
    }

    private static void accumulateBPatient(
            PersonalTaxCase c,
            java.util.List<PersonalTaxCase.MedicalExpense> entries,
            java.util.List<PersonalTaxCase.Claimant> allowed,
            boolean firstDies,
            boolean secondDies,
            BigDecimal[] b33099,
            BigDecimal[] ee58689) {
        if (!entries.isEmpty()) {
            accumulatePatientEntries(c, entries, allowed, firstDies, secondDies, b33099, ee58689, false);
        }
    }

    /**
     * Sums valid entries for one patient across payers in household order ({@code FIRST}, {@code SECOND}), each payer
     * held to their own federal and Ontario {@code (b.1)} limit for the patient (its "individual" is the payer, its
     * "amounts so paid" those paid for the patient (i) names), and returning any federal {@code s. 118.2} care or
     * supervision amount for a child under 18.
     */
    private static BigDecimal accumulatePatientEntries(
            PersonalTaxCase c,
            java.util.List<PersonalTaxCase.MedicalExpense> entries,
            java.util.List<PersonalTaxCase.Claimant> allowed,
            boolean firstDies,
            boolean secondDies,
            BigDecimal[] fedTotals,
            BigDecimal[] ontTotals,
            boolean trackCareOrSupervision) {
        BigDecimal careSum = BigDecimal.ZERO;
        for (PersonalTaxCase.Claimant payer :
                java.util.List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND)) {
            if (!allowed.contains(payer)) {
                continue;
            }
            BigDecimal fedUsedB1 = BigDecimal.ZERO;
            BigDecimal ontUsedB1 = BigDecimal.ZERO;
            int idx = payer == PersonalTaxCase.Claimant.FIRST ? 0 : 1;
            boolean dies = payer == PersonalTaxCase.Claimant.FIRST ? firstDies : secondDies;
            var fed = PersonalReferenceData.federal(c.year());
            BigDecimal fedCap = dies ? fed.medicalAttendantCareDeathCap() : fed.medicalAttendantCareCap();
            BigDecimal ontCap = PersonalReferenceData.ontarioAmount(
                    c,
                    dies
                            ? PersonalReferenceData.OntarioYear::medicalAttendantCareDeathCap
                            : PersonalReferenceData.OntarioYear::medicalAttendantCareCap);
            for (var e : entries) {
                if (e.payer() != payer) {
                    continue;
                }
                BigDecimal fedAllowed;
                BigDecimal ontAllowed;
                if (e.kind() == PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP) {
                    fedAllowed = e.amount().min(fedCap.subtract(fedUsedB1).max(BigDecimal.ZERO));
                    fedUsedB1 = fedUsedB1.add(fedAllowed);
                    ontAllowed = e.amount().min(ontCap.subtract(ontUsedB1).max(BigDecimal.ZERO));
                    ontUsedB1 = ontUsedB1.add(ontAllowed);
                } else {
                    fedAllowed = e.amount();
                    ontAllowed = e.amount();
                }
                fedTotals[idx] = fedTotals[idx].add(fedAllowed);
                ontTotals[idx] = ontTotals[idx].add(ontAllowed);
                if (trackCareOrSupervision) {
                    careSum = careSum.add(
                            e.kind() == PersonalTaxCase.MedicalExpenseKind.OTHER ? e.careOrSupervision() : fedAllowed);
                }
            }
        }
        return careSum;
    }

    /** Whether {@code c} claims any federal {@code 31600} disability amount for themselves on regular/final/70(2). */
    static boolean patientClaims31600(PersonalTaxCase person) {
        if (!person.disability() || Boolean.FALSE.equals(person.claimsDisabilityAmount())) {
            return false;
        }
        boolean rotActive = person.finalReturn()
                && person.employmentOwedAtDeath().signum() > 0
                && !Boolean.FALSE.equals(person.electsRightsOrThings());
        if (!rotActive) {
            return true;
        }
        var fc = person.finalReturnClaims();
        var rc = person.rightsOrThingsClaims();
        boolean finalZero = fc != null
                && fc.disabilityAmount() != null
                && fc.disabilityAmount().signum() == 0;
        boolean rotZero = rc != null
                && rc.disabilityAmount() != null
                && rc.disabilityAmount().signum() == 0;
        return !(finalZero && rotZero);
    }

    /** Whether any valid {@code (b)/(c)/(d)} medical expense on {@code c}'s own list triggers s. 118.3(1)(c). */
    static boolean hasAttendantMedicalOnSelf(PersonalTaxCase c) {
        return hasAttendantMedical(c.ownMedicalExpenses());
    }

    /** Whether {@code entries} contains any positive {@code (b)/(c)/(d)} attendant or nursing-home expense. */
    static boolean hasAttendantMedical(java.util.List<PersonalTaxCase.MedicalExpense> entries) {
        for (var e : entries) {
            if (e.amount().signum() > 0 && isDisabilityBarringMedical(e.kind())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDisabilityBarringMedical(PersonalTaxCase.MedicalExpenseKind kind) {
        return kind == PersonalTaxCase.MedicalExpenseKind.ATTENDANT_OR_NURSING_WITH_DTC
                || kind == PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME
                || kind == PersonalTaxCase.MedicalExpenseKind.NURSING_HOME;
    }

    /** Whether any taxpayer claims {@code 31800} for {@code slot} (s. 118.3(2)(b)). */
    static boolean slotClaims31800(
            java.util.List<PersonalTaxCase> people, DependantSlot slot, java.util.List<DependantSlot> allSlots) {
        if (!slot.disabled()) {
            return false;
        }
        var claims = slot.claims();
        if (claims != null) {
            var dis = claims.disabilityClaimant();
            if (dis == null || dis == PersonalTaxCase.Claimant.NOBODY) {
                return false;
            }
            if (dis == PersonalTaxCase.Claimant.ELSEWHERE) {
                return true;
            }
            var claimant = personFor(people, dis);
            if (claimant == null || !disabilityTransferPermitted(people, claimant, slot, claims, allSlots)) {
                return false;
            }
            return claimantDependantDisabilityPositive(claimant);
        }
        throw open("dependants[" + slot.index() + "].claims");
    }

    private static boolean claimantDependantDisabilityPositive(PersonalTaxCase person) {
        boolean rotActive = person.finalReturn()
                && person.employmentOwedAtDeath().signum() > 0
                && !Boolean.FALSE.equals(person.electsRightsOrThings());
        if (!rotActive) {
            return true;
        }
        var fc = person.finalReturnClaims();
        var rc = person.rightsOrThingsClaims();
        boolean finalZero = fc != null
                && fc.disabilityAmountTransferredFromDependant() != null
                && fc.disabilityAmountTransferredFromDependant().signum() == 0;
        boolean rotZero = rc != null
                && rc.disabilityAmountTransferredFromDependant() != null
                && rc.disabilityAmountTransferredFromDependant().signum() == 0;
        return !(finalZero && rotZero);
    }

    /**
     * All medical expense refusals across people and dependants (s. 118.2, s. 63, s. 118.3(1)(c)/(2)(b)).
     */
    static java.util.List<String> medicalRefusals(
            java.util.List<PersonalTaxCase> people,
            java.util.List<DependantSlot> slots,
            java.util.List<PersonalTaxCase.Claimant> knownClaimants,
            boolean coupled) {
        var refused = new java.util.LinkedHashSet<String>();
        for (int p = 0; p < people.size(); p++) {
            PersonalTaxCase person = people.get(p);
            String basePrefix = people.size() > 1 ? "people[" + p + "].medicalExpenses[" : "medicalExpenses[";
            // The request's list as the person gives it: the amount paid for themselves first, then each entry.
            java.util.List<PersonalTaxCase.MedicalExpense> ownEntries = person.ownMedicalExpenses();
            if (person.medicalExpenses().signum() > 0) {
                var combined = new java.util.ArrayList<PersonalTaxCase.MedicalExpense>(ownEntries.size() + 1);
                combined.add(PersonalTaxCase.MedicalExpense.of(
                        p == 0 ? PersonalTaxCase.Claimant.FIRST : PersonalTaxCase.Claimant.SECOND,
                        person.medicalExpenses()));
                combined.addAll(ownEntries);
                ownEntries = combined;
            }
            checkPatientMedicalEntries(
                    ownEntries,
                    basePrefix,
                    knownClaimants,
                    person.disability(),
                    patientClaims31600(person),
                    true,
                    refused);
            if (people.size() == 1 && !person.spouseMedicalExpenses().isEmpty()) {
                checkPatientMedicalEntries(
                        person.spouseMedicalExpenses(),
                        "spouseMedicalExpenses[",
                        knownClaimants,
                        person.spouseDisabled(),
                        false,
                        coupled,
                        refused);
            }
        }
        for (DependantSlot slot : slots) {
            if (slot.medicalExpenses().isEmpty()) {
                continue;
            }
            var allowed = slotAllowedPayers(slot, knownClaimants);
            checkPatientMedicalEntries(
                    slot.medicalExpenses(),
                    "dependants[" + slot.index() + "].medicalExpenses[",
                    allowed,
                    slot.disabled(),
                    slotClaims31800(people, slot, slots),
                    true,
                    refused);
        }
        return java.util.List.copyOf(refused);
    }

    private static void checkPatientMedicalEntries(
            java.util.List<PersonalTaxCase.MedicalExpense> entries,
            String entryPrefix,
            java.util.List<PersonalTaxCase.Claimant> allowedPayers,
            boolean patientDisabled,
            boolean patientClaimsDisability,
            boolean validPatientRelationship,
            java.util.Set<String> refused) {
        for (int i = 0; i < entries.size(); i++) {
            var e = entries.get(i);
            String itemPrefix = entryPrefix + i + "]";
            if (!validPatientRelationship || e.payer() == null || !allowedPayers.contains(e.payer())) {
                refused.add(itemPrefix + ".payerId");
            }
            if (e.careOrSupervision().signum() < 0
                    || e.careOrSupervision().compareTo(e.amount()) > 0
                    || (e.kind() != PersonalTaxCase.MedicalExpenseKind.OTHER
                            && e.careOrSupervision().signum() > 0)) {
                refused.add(itemPrefix + ".careOrSupervision");
            }
            if (e.amount().signum() > 0) {
                boolean requiresDtc = e.kind() == PersonalTaxCase.MedicalExpenseKind.ATTENDANT_OR_NURSING_WITH_DTC
                        || e.kind() == PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP;
                boolean barredBy31600 = isDisabilityBarringMedical(e.kind()) && patientClaimsDisability;
                if ((requiresDtc && !patientDisabled) || barredBy31600) {
                    refused.add(itemPrefix + ".kind");
                }
            }
        }
    }

    /** Refusals on {@code childCarePayments} targeting unlisted dependants or negative amounts. */
    static java.util.List<String> childCareRefusals(
            PersonalTaxCase person, java.util.List<DependantSlot> slots, int personIndex) {
        var refused = new java.util.LinkedHashSet<String>();
        String prefix = personIndex >= 0 ? "people[" + personIndex + "].childCarePayments[" : "childCarePayments[";
        for (int i = 0; i < person.childCarePayments().size(); i++) {
            var cp = person.childCarePayments().get(i);
            if (resolveChildTarget(person, cp.target(), slots) == null) {
                refused.add(prefix + i + "].dependantId");
            }
            if (cp.amount().signum() < 0) {
                refused.add(prefix + i + "].amount");
            }
        }
        return java.util.List.copyOf(refused);
    }

    private static @Nullable DependantSlot resolveChildTarget(
            PersonalTaxCase c, PersonalTaxCase.@Nullable ChildTarget target, java.util.List<DependantSlot> slots) {
        if (target == null || target == PersonalTaxCase.ChildTarget.UNKNOWN) {
            return null;
        }
        int expectedIdx = expectedSlotIndex(c, target);
        if (expectedIdx < 0) {
            return null;
        }
        for (DependantSlot slot : slots) {
            if (slot.index() == expectedIdx) {
                return slot;
            }
        }
        return null;
    }

    private static int expectedSlotIndex(PersonalTaxCase c, PersonalTaxCase.ChildTarget target) {
        int idx = 0;
        if (c.childAge() != null) {
            if (target == PersonalTaxCase.ChildTarget.FIRST_CHILD) {
                return idx;
            }
            idx++;
        } else if (target == PersonalTaxCase.ChildTarget.FIRST_CHILD) {
            return -1;
        }
        if (c.secondChildAge() != null) {
            if (target == PersonalTaxCase.ChildTarget.SECOND_CHILD) {
                return idx;
            }
            idx++;
        } else if (target == PersonalTaxCase.ChildTarget.SECOND_CHILD) {
            return -1;
        }
        if (c.adultDependantIncome() != null) {
            if (target == PersonalTaxCase.ChildTarget.FIRST_ADULT) {
                return idx;
            }
            idx++;
        } else if (target == PersonalTaxCase.ChildTarget.FIRST_ADULT) {
            return -1;
        }
        if (c.secondAdultDependantIncome() != null) {
            if (target == PersonalTaxCase.ChildTarget.SECOND_ADULT) {
                return idx;
            }
        }
        return -1;
    }

    /**
     * Line 21400, s. 63(1): the expenses, no more than the lesser of 2/3 of earned income (s. 63(3) "earned income"
     * (a) salary received less rights or things on separate return, plus (d) CPP disability pension) and the eligible
     * children's annual child care expense amounts; s. 63(2) has no supporting person to reach.
     */
    public static BigDecimal childCareDeduction(PersonalTaxCase c) {
        if (c.settledChildCareDeduction() != null) {
            return c.settledChildCareDeduction();
        }
        BigDecimal paid = eligibleChildCarePaid(c);
        if (paid.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal earned = childCareEarnedIncomeLimit(c);
        BigDecimal annual = annualChildCareAmount(c);
        return line(paid.min(earned.min(annual)));
    }

    /** Eligible child care expenses paid by {@code c} under {@code s. 63(3)} (Part A or scalar fallback). */
    static BigDecimal eligibleChildCarePaid(PersonalTaxCase c) {
        var slots = dependantSlots(c);
        BigDecimal total = BigDecimal.ZERO;
        for (var cp : c.childCarePaymentsAsGiven()) {
            var slot = resolveChildTarget(c, cp.target(), slots);
            if (slot != null && isEligibleSlotForCare(c, slot)) {
                total = total.add(cp.amount());
            }
        }
        return total;
    }

    /**
     * Two-thirds of s. 63(3) "earned income": salary received, (c) the incomes from the businesses (each one's, a loss
     * not netted) and CPP disability benefits.
     */
    static BigDecimal childCareEarnedIncomeLimit(PersonalTaxCase c) {
        return c.employmentIncome()
                .subtract(c.rightsOrThingsInEmployment())
                .add(T2125Model.incomes(c))
                .add(c.cppDisabilityBenefits())
                .multiply(BigDecimal.TWO)
                .divide(new BigDecimal(3), MathContext.DECIMAL128);
    }

    /** Total s. 63(3) annual child care expense amounts for {@code c}'s eligible children. */
    static BigDecimal annualChildCareAmount(PersonalTaxCase c) {
        BigDecimal total = BigDecimal.ZERO;
        for (DependantSlot slot : dependantSlots(c)) {
            if ((slot.isChild() || slot.relationship() == PersonalTaxCase.Relationship.CHILD)
                    && isEligibleSlotForCare(c, slot)) {
                total = total.add(annualChildCareAmountForSlot(slot));
            }
        }
        return total;
    }

    /** Total s. 63(3) periodic child care expense amount (1/40 of annual) for {@code c}'s eligible children. */
    static BigDecimal periodicChildCareAmount(PersonalTaxCase c) {
        return annualChildCareAmount(c).divide(new BigDecimal("40"), MathContext.DECIMAL128);
    }

    /**
     * Whether {@code slot} is an eligible child under s. 63(3) ("under 16" or infirm/disabled, relationship/income).
     */
    static boolean isEligibleSlotForCare(PersonalTaxCase c, DependantSlot slot) {
        boolean ageOrInfirm = slot.isChild()
                ? (slot.age() <= 16 || slot.infirm() || slot.disabled())
                : (slot.infirm() || slot.disabled());
        if (!ageOrInfirm) {
            return false;
        }
        if (slot.relationship() == PersonalTaxCase.Relationship.CHILD) {
            return true;
        }
        if (!slot.isChild()) {
            return false;
        }
        return slot.netIncome().compareTo(FederalTaxModel.basicPersonalAmountMax(c)) <= 0;
    }

    /**
     * {@code s. 118.3(1) C(a)(ii)(A)} and {@code TA 2007 s. 9(12)} M for the person under 18: the care or supervision
     * part of their own medical expenses, by whichever payer (attendant kinds whole, as allowed). What another outside
     * the case pays for it under s. 63, 64 or 118.2 (a parent's child care, say) the case can't express: none.
     */
    static BigDecimal ownCareOrSupervision(PersonalTaxCase c) {
        return medicalSummary(c).ownCare();
    }

    /**
     * Child care / supervision expenses under {@code s. 118.3(1) C(a)(ii)(A)} and {@code TA 2007 s. 9(12)} for a
     * child under 18: {@code T778 Part A} (or legacy scalar {@code childCareExpenses} + {@code spouseChildCareExpenses}
     * mapped onto {@code FIRST_CHILD}) capped at the actual {@code s. 63} deduction allowed (pro-rata across eligible
     * children by eligible payments, largest-remainder cent rounding), plus {@code s. 118.2} care/supervision across
     * claimants.
     */
    public static BigDecimal childCareForDisabledChild(PersonalTaxCase c, boolean firstChild) {
        MedicalSummary summary = medicalSummary(c);
        BigDecimal medicalCare = firstChild ? summary.firstChildCare() : summary.secondChildCare();
        var target = firstChild ? PersonalTaxCase.ChildTarget.FIRST_CHILD : PersonalTaxCase.ChildTarget.SECOND_CHILD;
        var slots = dependantSlots(c);
        var slot = resolveChildTarget(c, target, slots);
        if (slot == null || !isEligibleSlotForCare(c, slot)) {
            return medicalCare;
        }
        BigDecimal ownDed = childCareDeduction(c);
        BigDecimal spouseDed = c.spouseChildCareDeduction();
        boolean supporting = c.spouseNetIncome() != null
                && !c.noSpouseAtYearEnd()
                && !c.separatedInYear()
                && !c.finalReturn()
                && !c.spouseFinalReturn();
        var eligibleTargets = new java.util.ArrayList<PersonalTaxCase.ChildTarget>();
        for (var t : PersonalTaxCase.ChildTarget.values()) {
            var s = resolveChildTarget(c, t, slots);
            if (s != null && isEligibleSlotForCare(c, s)) {
                eligibleTargets.add(t);
            }
        }
        BigDecimal s63Care;
        if (supporting) {
            var householdPaid = new LinkedHashMap<PersonalTaxCase.ChildTarget, com.jagsits.financial.common.Money>();
            for (var t : eligibleTargets) {
                BigDecimal paid = careExpensesForTarget(
                                c.childCarePayments(), c.childCareExpenses(), scalarTarget(c), t)
                        .add(careExpensesForTarget(
                                c.spouseChildCarePayments(), c.spouseChildCareExpenses(), scalarTarget(c), t));
                if (paid.signum() > 0) {
                    householdPaid.put(t, com.jagsits.financial.common.Money.of(paid));
                }
            }
            s63Care = allocateCareForTarget(ownDed.add(spouseDed), householdPaid, target);
        } else {
            var ownPaid = new LinkedHashMap<PersonalTaxCase.ChildTarget, com.jagsits.financial.common.Money>();
            var spousePaid = new LinkedHashMap<PersonalTaxCase.ChildTarget, com.jagsits.financial.common.Money>();
            for (var t : eligibleTargets) {
                BigDecimal op = careExpensesForTarget(c.childCarePayments(), c.childCareExpenses(), scalarTarget(c), t);
                if (op.signum() > 0) {
                    ownPaid.put(t, com.jagsits.financial.common.Money.of(op));
                }
                BigDecimal sp = careExpensesForTarget(
                        c.spouseChildCarePayments(), c.spouseChildCareExpenses(), scalarTarget(c), t);
                if (sp.signum() > 0) {
                    spousePaid.put(t, com.jagsits.financial.common.Money.of(sp));
                }
            }
            s63Care = allocateCareForTarget(ownDed, ownPaid, target)
                    .add(allocateCareForTarget(spouseDed, spousePaid, target));
        }
        return s63Care.add(medicalCare);
    }

    private static BigDecimal allocateCareForTarget(
            BigDecimal deduction,
            Map<PersonalTaxCase.ChildTarget, com.jagsits.financial.common.Money> paidByTarget,
            PersonalTaxCase.ChildTarget target) {
        if (deduction.signum() <= 0 || !paidByTarget.containsKey(target)) {
            return BigDecimal.ZERO;
        }
        var dedMoney = com.jagsits.financial.common.Money.of(deduction);
        var totalPaid = paidByTarget.values().stream().collect(com.jagsits.financial.common.Money.summing());
        if (!dedMoney.isLessThan(totalPaid)) {
            return paidByTarget.get(target).amount();
        }
        var weights = new LinkedHashMap<PersonalTaxCase.ChildTarget, BigDecimal>(paidByTarget.size());
        paidByTarget.forEach((t, amount) -> weights.put(t, amount.amount()));
        return dedMoney.sharedAmong(weights).get(target).amount();
    }

    /** The household dependant a scalar child care amount is paid for (PersonalTaxCase.childCareTarget). */
    private static PersonalTaxCase.@Nullable ChildTarget scalarTarget(PersonalTaxCase c) {
        return PersonalTaxCase.childCareTarget(
                c.childAge(),
                c.childInfirm() || c.childDisabled(),
                c.secondChildAge(),
                c.secondChildInfirm() || c.secondChildDisabled(),
                c.adultDependantIncome() != null);
    }

    private static BigDecimal careExpensesForTarget(
            List<PersonalTaxCase.ChildCarePayment> payments,
            BigDecimal legacyExpenses,
            PersonalTaxCase.@Nullable ChildTarget legacyTarget,
            PersonalTaxCase.ChildTarget target) {
        if (payments.isEmpty()) {
            // A scalar childCareExpenses is a payment for PersonalTaxCase.childCareTarget's dependant.
            return target == legacyTarget ? legacyExpenses : BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (var cp : payments) {
            if (cp.target() == target) {
                sum = sum.add(cp.amount());
            }
        }
        return sum;
    }

    /** Whether a child is eligible under s. 63(3) ("under 16" or infirm / disabled). */
    static boolean eligibleChildForCare(@Nullable Integer age, boolean infirm, boolean disabled) {
        return age != null && (age <= 16 || infirm || disabled);
    }

    /**
     * s. 63(3) "annual child care expense amount" for an "eligible child": under 16 at any time in the year, or
     * infirm/disabled and dependent on them; $11,000 if an amount may be deducted under s. 118.3 (not barred by
     * s. 118.3(1)(c)/(2)(b)), else $8,000 under 7 at year end, else $5,000.
     */
    private static BigDecimal annualChildCareAmountForSlot(DependantSlot slot) {
        if (slot.disabled() && !hasAttendantMedical(slot.medicalExpenses())) {
            return new BigDecimal("11000");
        }
        return slot.isChild() && slot.age() < 7 ? new BigDecimal("8000") : new BigDecimal("5000");
    }

    /**
     * Line 23500, s. 180.2(2): the lesser of OAS pension plus net federal supplements (A(a)) and 15% of adjusted income
     * above the indexed threshold (A(b), {@code oasRecoveryThreshold}: CRA's 2025 $93,454, 2026 $95,323); B nil,
     * resident all year.
     */
    public static BigDecimal socialBenefitsRepayment(PersonalTaxCase c) {
        return LastCases.amount(
                c, LastCases.Figure.SOCIAL_BENEFITS_REPAYMENT, PersonalTaxModel::socialBenefitsRepaymentWorked);
    }

    private static BigDecimal socialBenefitsRepaymentWorked(PersonalTaxCase c) {
        BigDecimal threshold =
                PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::oasRecoveryThreshold);
        BigDecimal excess = adjustedIncome(c).subtract(threshold).max(BigDecimal.ZERO);
        return line(c.oasPension()
                .add(c.netFederalSupplements())
                .min(excess.multiply(PersonalReferenceData.federal(c.year()).oasRecoveryRate())));
    }

    /**
     * Line 25000, s. 110(1)(f)(ii) and s. 248(28)(a): net federal supplements (line 14600) less the Part I.2 OAS
     * recovery above OAS pension, which s. 60(w) has already deducted; capped by {@code finalReturnClaims} under s.
     * 114.2 when set.
     */
    public static BigDecimal otherPaymentsDeduction(PersonalTaxCase c) {
        BigDecimal entitled = c.netFederalSupplements()
                .subtract(socialBenefitsRepayment(c).subtract(c.oasPension()).max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
        var fc = c.finalReturnClaims();
        return fc != null && fc.otherPaymentsDeduction() != null ? entitled.min(fc.otherPaymentsDeduction()) : entitled;
    }

    /**
     * Line 25600: Art. XVIII(5)(a) of the Canada–U.S. Tax Convention exempts 15% of a U.S. social security benefit,
     * which s. 110(1)(f)(i) deducts; s. 110(1)(h) deducts 35% more where its conditions are met. Each is its own
     * paragraph's amount, written to the cent; neither excludes the other (CRA's line 25600 page: 50% in all).
     */
    public static BigDecimal additionalDeductions(PersonalTaxCase c) {
        return treatyExemptDeduction(c).add(usSocialSecurityDeduction(c));
    }

    /** s. 110(1)(f)(i): the convention's exempt 15%, capped by {@code finalReturnClaims} under s. 114.2 when set. */
    public static BigDecimal treatyExemptDeduction(PersonalTaxCase c) {
        BigDecimal entitled = line(c.usSocialSecurityBenefits().multiply(US_SOCIAL_SECURITY_EXEMPT));
        var fc = c.finalReturnClaims();
        return fc != null && fc.treatyExemptDeduction() != null ? entitled.min(fc.treatyExemptDeduction()) : entitled;
    }

    /** s. 110(1)(h): 35% where (i) or (ii) is met, capped by {@code finalReturnClaims} under s. 114.2 when set. */
    public static BigDecimal usSocialSecurityDeduction(PersonalTaxCase c) {
        BigDecimal entitled = c.usSocialSecurityBenefitsSinceBefore1996()
                ? line(c.usSocialSecurityBenefits().multiply(US_SOCIAL_SECURITY_DEDUCTION))
                : BigDecimal.ZERO;
        var fc = c.finalReturnClaims();
        return fc != null && fc.usSocialSecurityDeduction() != null
                ? entitled.min(fc.usSocialSecurityDeduction())
                : entitled;
    }

    /** Division C's s. 110 deductions, before the losses of other years (s. 111): lines 25000 and 25600. */
    static BigDecimal section110Deductions(PersonalTaxCase c) {
        return otherPaymentsDeduction(c).add(additionalDeductions(c));
    }

    /** Canada–U.S. Tax Convention Art. XVIII(5)(a), as the 1995 Protocol replaced it: "15 per cent". */
    static final BigDecimal US_SOCIAL_SECURITY_EXEMPT =
            PersonalReferenceData.latestFederal().usSocialSecurityExemptRate();

    /** ITA s. 110(1)(h): "35 per cent". */
    static final BigDecimal US_SOCIAL_SECURITY_DEDUCTION =
            PersonalReferenceData.latestFederal().usSocialSecurityDeductionRate();

    /**
     * s. 180.2(1) "adjusted income": the income before s. 60(w) and without s. 20(1)(ww)'s deduction of split income.
     */
    public static BigDecimal adjustedIncome(PersonalTaxCase c) {
        return LastCases.amount(c, LastCases.Figure.ADJUSTED_INCOME, PersonalTaxModel::adjustedIncomeWorked);
    }

    private static BigDecimal adjustedIncomeWorked(PersonalTaxCase c) {
        // s. 3 anew with the split income in and no s. 20(1)(ww) deduction: the other deductions come off it too.
        return incomeBeforeAdjustments(c, BigDecimal.ZERO, childCareDeduction(c));
    }

    /**
     * The income for the year computed as if no amount were deductible under s. 20(1)(ww) (s. 118(2), (4)(a.2), s.
     * 126(1)(b)(ii)(A)(I)): s. 3 worked anew, so a deduction the split income had absorbed still counts.
     */
    public static BigDecimal incomeWithoutSplitDeduction(PersonalTaxCase c) {
        return adjustedIncome(c).subtract(socialBenefitsRepayment(c));
    }

    /**
     * s. 120.4(1) split income, the dividends' taxable amounts (s. 82(1)) and, by its (c), a trust's income paid out
     * of a private corporation's dividends but not designated, at its amount (s. 104(13)(a): no gross-up, no dividend
     * credit), in total income and deducted in computing income (s. 20(1)(ww), line 23200).
     */
    public static BigDecimal splitIncome(PersonalTaxCase c) {
        var fed = PersonalReferenceData.federal(c.year());
        return line(c.splitNonEligibleDividends().multiply(BigDecimal.ONE.add(fed.nonEligibleDividendGrossUpRate())))
                .add(line(c.splitEligibleDividends().multiply(BigDecimal.ONE.add(fed.eligibleDividendGrossUpRate()))))
                .add(c.splitOtherIncome());
    }

    /** The case with only its split dividends, for the credits "in respect of an amount included in" split income. */
    public static PersonalTaxCase onlySplitDividends(PersonalTaxCase c) {
        return c.toBuilder()
                .eligibleDividends(c.splitEligibleDividends())
                .nonEligibleDividends(c.splitNonEligibleDividends())
                .t5Slips(List.of())
                .t3Slips(List.of())
                .build();
    }

    /**
     * The case with all taxable Canadian dividends (regular and split on separate slips, matching T1 lines 12000 and
     * 12010), as T1 line 40425 and ON428 line 61520 read.
     */
    static PersonalTaxCase allDividends(PersonalTaxCase c) {
        if (c.splitEligibleDividends().signum() == 0
                && c.splitNonEligibleDividends().signum() == 0) {
            return c;
        }
        var splitSlip = PersonalTaxCase.T5Slip.builder()
                .eligibleDividends(c.splitEligibleDividends())
                .nonEligibleDividends(c.splitNonEligibleDividends())
                .build();
        var slips = new java.util.ArrayList<>(c.t5Slips());
        slips.add(splitSlip);
        return c.toBuilder().t5Slips(List.copyOf(slips)).build();
    }

    /**
     * s. 118(2)'s B: the income "if ... no amount were deductible under paragraph 20(1)(ww)".
     */
    public static BigDecimal ageIncome(PersonalTaxCase c) {
        return incomeWithoutSplitDeduction(c);
    }

    /** Line 23600: less the s. 60(w) deduction, the Part I.2 tax. */
    public static BigDecimal netIncome(PersonalTaxCase c) {
        return LastCases.amount(c, LastCases.Figure.NET_INCOME, PersonalTaxModel::netIncomeWorked);
    }

    private static BigDecimal netIncomeWorked(PersonalTaxCase c) {
        return netIncomeBeforeAdjustments(c)
                .subtract(socialBenefitsRepayment(c))
                .max(BigDecimal.ZERO);
    }

    /**
     * Line 25300, s. 111(1)(b) and (1.1): of the net capital losses carried in, what is deducted, at the year's rate. A
     * given claim is deducted to (1.1)(a)'s "lesser of" the s. 3(b) amount and the claim, past net income too: what it
     * leaves past the income is a non-capital loss (s. 111(8) E(b)). In the year of death and the year before, (1.1)(b)
     * as s. 111(2)(b) reads it adds the claim's excess over what (a) needs (no s. 110.6 here), so the whole claim is
     * deducted. With no claim, the most the year can use: the balances to the s. 3(b) amount and the net income, all of
     * them in the year of death and the year before to the net income ({@link #netCapitalLossesLimit}). In those two
     * years the year's own loss is deducted too ({@link #netCapitalLossForYearDeducted}).
     */
    public static BigDecimal netCapitalLossesClaimed(PersonalTaxCase c) {
        if (dyingYear(c)) {
            return carriedIn(c).add(netCapitalLossForYearDeducted(c));
        }
        BigDecimal againstGains = againstGains(c);
        return againstGains.add(offOtherIncome(c, againstGains));
    }

    /**
     * s. 111(1.1)(a): the claim at the year's rate to the s. 3(b) amount, past net income too; with no claim, the
     * balances to the s. 3(b) amount and the net income.
     */
    private static BigDecimal againstGains(PersonalTaxCase c) {
        BigDecimal claim = c.netCapitalLossesClaim();
        BigDecimal netLeft = netIncome(c).subtract(section110Deductions(c)).max(BigDecimal.ZERO);
        return claim == null
                ? netCapitalLossesLimit(c).min(taxableCapitalGains(c)).min(netLeft)
                : claim.min(taxableCapitalGains(c));
    }

    /** s. 111(1.1)(b)(i): not indexed. */
    static final BigDecimal PRE_1986_LIMIT =
            PersonalReferenceData.latestFederal().pre1986CapitalLossLimit();

    /**
     * s. 111(1.1)(b), outside the year of death and the year before (s. 111(2)(b) reads it otherwise): the least of
     * $2,000, the pre-1986 capital loss balance and (iii), the amount claimed past what (a) needs of the balances at
     * their own rates, so what is left of them once (a) takes its share ({@code againstGains}), oldest first. A given
     * claim's past (a) is (iii)'s (A), the claim left; with none, the most the year can use: past the net income (a)
     * leaves, nothing.
     */
    private static BigDecimal offOtherIncome(PersonalTaxCase c, BigDecimal againstGains) {
        if (c.pre1986CapitalLossBalance().signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal took = applied(c, againstGains).taken().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal left = netCapitalLossesTotal(c).subtract(took);
        BigDecimal claim = c.netCapitalLossesClaim();
        BigDecimal netLeft = netIncome(c).subtract(section110Deductions(c)).max(BigDecimal.ZERO);
        BigDecimal past = claim == null ? netLeft.subtract(againstGains) : claim.subtract(againstGains);
        return PRE_1986_LIMIT
                .min(c.pre1986CapitalLossBalance())
                .min(left)
                .min(past)
                .max(BigDecimal.ZERO);
    }

    /**
     * What line 25300's claim takes of each balance (s. 111(3)(a)(i.1), "the amount that was claimed"), oldest first
     * (s. 111(3)(b)(ii)): (1.1)(a)'s share at the year's rate, (b)'s as it is (it deducts the amounts claimed, no rate
     * applied), and a given claim's rest past both at the year's rate, deducting nothing. In the year of death and the
     * year before, as s. 111(2)(b) reads (1.1)(b) ({@link #applied}).
     */
    static Map<Integer, BigDecimal> taken(PersonalTaxCase c) {
        if (dyingYear(c)) {
            return applied(c, carriedIn(c)).taken();
        }
        BigDecimal againstGains = againstGains(c);
        BigDecimal offOther = offOtherIncome(c, againstGains);
        if (offOther.signum() == 0) {
            // All at the year's rate, the claim's last balance taken in part once, to the cent.
            return applied(c, carriedIn(c)).taken();
        }
        var taken = new java.util.TreeMap<>(applied(c, againstGains).taken());
        BigDecimal asIs = offOther;
        var rest = new java.util.TreeMap<Integer, BigDecimal>();
        for (var balance : c.netCapitalLosses().entrySet()) {
            BigDecimal left = balance.getValue().subtract(taken.getOrDefault(balance.getKey(), BigDecimal.ZERO));
            BigDecimal took = asIs.min(left).max(BigDecimal.ZERO);
            asIs = asIs.subtract(took);
            if (took.signum() > 0) {
                taken.merge(balance.getKey(), took, BigDecimal::add);
            }
            if (left.subtract(took).signum() > 0) {
                rest.put(balance.getKey(), left.subtract(took));
            }
        }
        BigDecimal claim = c.netCapitalLossesClaim();
        if (claim != null && claim.compareTo(againstGains.add(offOther)) > 0) {
            var past = applied(
                    c.toBuilder().netCapitalLosses(rest).build(),
                    claim.subtract(againstGains).subtract(offOther));
            past.taken().forEach((year, took) -> taken.merge(year, took, BigDecimal::add));
        }
        return taken;
    }

    /**
     * Of line 25300, the net capital losses of other years (the final return's own loss apart): the claim, or with
     * none the most the year can use, to the net income left after line 25000.
     */
    static BigDecimal carriedIn(PersonalTaxCase c) {
        BigDecimal claim = c.netCapitalLossesClaim();
        if (claim != null) {
            return claim;
        }
        BigDecimal netLeft = netIncome(c).subtract(section110Deductions(c)).max(BigDecimal.ZERO);
        if (!dyingYear(c)) {
            return netCapitalLossesLimit(c).min(taxableCapitalGains(c)).min(netLeft);
        }
        if (netCapitalLoss(c).signum() == 0 || laterBalances(c).isEmpty()) {
            BigDecimal own = c.netCapitalLossForYearClaimed();
            return own != null && own.signum() > 0
                    ? netCapitalLossesLimit(earlierBalances(c))
                    : netCapitalLossesLimit(c).min(netLeft);
        }
        // A later year's balance (a loss carried back) only once the year's own loss is deducted, s. 111(3)(b)(ii).
        BigDecimal own = c.netCapitalLossForYearClaimed();
        BigDecimal earlier = own != null && own.signum() > 0
                ? netCapitalLossesLimit(earlierBalances(c))
                : netCapitalLossesLimit(earlierBalances(c)).min(netLeft);
        BigDecimal ownDeducted = own != null
                ? own
                : netCapitalLoss(c).min(netLeft.subtract(earlier)).max(BigDecimal.ZERO);
        if (ownDeducted.compareTo(netCapitalLoss(c)) < 0) {
            return earlier;
        }
        BigDecimal later = netCapitalLossesLimit(
                        c.toBuilder().netCapitalLosses(laterBalances(c)).build())
                .min(netLeft.subtract(earlier).subtract(ownDeducted))
                .max(BigDecimal.ZERO);
        return earlier.add(later);
    }

    /** The field refused for the year's own net capital loss claimed past what s. 111(2) and (3)(b)(ii) allow. */
    public static final String NET_CAPITAL_LOSS_FOR_YEAR_CLAIM = "netCapitalLossForYearClaimed";

    /**
     * Of the year's own net capital loss, what line 25300 deducts: in the year of death and the year before, s.
     * 111(1)(b) as s. 111(2)(a) reads it ("net capital losses for all taxation years", the year's own among them),
     * the claim as given, whole: past the income it is in E(b) of the year's non-capital loss ("an amount deducted
     * under paragraph (1)(b)"), (1.1)(b) as s. 111(2)(b) reads it deducting what (a) doesn't, the s. 3(b) amount nil
     * in a year with a net capital loss. Left out, the room the balances carried in leave (the engine's convention:
     * with no preceding year filed, the year claims what it can use). None in any other year.
     */
    public static BigDecimal netCapitalLossForYearDeducted(PersonalTaxCase c) {
        if (!dyingYear(c)) {
            return BigDecimal.ZERO;
        }
        BigDecimal claim = c.netCapitalLossForYearClaimed();
        if (claim != null) {
            return claim;
        }
        if (takesALaterYear(c)) {
            // s. 111(3)(b)(ii): a claim reaching a later year's balance is allowed only once the year's own is
            // deducted, so beside one the year's own claim is the whole loss.
            return netCapitalLoss(c);
        }
        BigDecimal carriedInClaim = c.netCapitalLossesClaim();
        if (carriedInClaim != null && carriedInClaim.compareTo(netCapitalLossesLimit(earlierBalances(c))) < 0) {
            // s. 111(3)(b)(ii): none of the year's own until the earlier years' deductible balances are deducted, so
            // beside a given claim short of them the year's own claim is nil.
            return BigDecimal.ZERO;
        }
        BigDecimal netLeft = netIncome(c).subtract(section110Deductions(c)).max(BigDecimal.ZERO);
        BigDecimal earlier = laterBalances(c).isEmpty()
                ? carriedIn(c)
                : netCapitalLossesLimit(earlierBalances(c)).min(netLeft);
        return netCapitalLoss(c).min(netLeft.subtract(earlier)).max(BigDecimal.ZERO);
    }

    /**
     * T1A Part 5's amount R: the year's net capital loss less what line 25300 deducts of it in the year of death or
     * the year before.
     */
    public static BigDecimal netCapitalLossToCarryBack(PersonalTaxCase c) {
        BigDecimal left =
                netCapitalLoss(c).subtract(netCapitalLossForYearDeducted(c)).max(BigDecimal.ZERO);
        return c.capitalLossesTransferred().signum() == 0 ? left : left.min(netCapitalLoss(withoutTransfer(c)));
    }

    /** The field refused for a terminal loss transferred to a year that isn't the last (s. 164(6)(d)). */
    public static final String TERMINAL_LOSS_TRANSFERRED = "terminalLossTransferred";

    /** The field refused for a rental property's terminal loss transferred to a year that isn't the last. */
    public static final String RENTAL_TERMINAL_LOSS_TRANSFERRED = "rentalTerminalLossTransferred";

    /** The field refused for capital losses transferred to a year that isn't the last (s. 164(6)(c)). */
    public static final String CAPITAL_LOSSES_TRANSFERRED = "capitalLossesTransferred";

    /**
     * The year without the estate's capital losses transferred under s. 164(6)(c) and its terminal loss under (d), for
     * what (f) keeps from the preceding years: "no amount may be deducted in respect of an amount referred to in
     * paragraph (c) or (d)". Read, by an independent reading of (f) beside s. 3(b) and s. 111
     * (docs/model/personal-tax.md), as the preceding years taking through each channel no more than without the
     * election: the year's gains meet the deceased's own losses first,
     * and the year's own claim is attributed to the transferred losses first, its own part o = c − (N − O), nil at
     * least (N the year's net capital loss, O what it would be without them). The balances carried in claimed as they
     * are.
     */
    static PersonalTaxCase withoutTransfer(PersonalTaxCase c) {
        BigDecimal n = netCapitalLoss(c);
        var without = c.toBuilder()
                .capitalLossesTransferred(BigDecimal.ZERO)
                .terminalLossTransferred(BigDecimal.ZERO)
                .rentalTerminalLossTransferred(BigDecimal.ZERO)
                .netCapitalLossesClaim(carriedIn(c))
                .build();
        BigDecimal own = netCapitalLossForYearDeducted(c)
                .subtract(n.subtract(netCapitalLoss(without)))
                .max(BigDecimal.ZERO);
        return without.toBuilder().netCapitalLossForYearClaimed(own).build();
    }

    /**
     * T1A Part 2's amount L as the lines may take it: the year's non-capital loss, at most, where the estate's capital
     * losses or terminal loss are transferred to it, the loss worked out again without either (s. 164(6)(f), "no amount
     * may be deducted in respect of an amount referred to in paragraph (c) or (d)", {@link #withoutTransfer}).
     */
    public static BigDecimal nonCapitalLossToCarryBack(PersonalTaxCase c) {
        BigDecimal loss = nonCapitalLoss(c);
        return c.capitalLossesTransferred().signum() == 0
                        && c.terminalLossTransferred().signum() == 0
                        && c.rentalTerminalLossTransferred().signum() == 0
                ? loss
                : loss.min(nonCapitalLoss(withoutTransfer(c)));
    }

    /** Whether a given line 25300 claim of the balances carried in passes the most they give (s. 111(1)(b)). */
    static boolean netCapitalLossesClaimPastItsBalances(PersonalTaxCase c) {
        BigDecimal claim = c.netCapitalLossesClaim();
        return claim != null && claim.compareTo(netCapitalLossesLimit(c)) > 0;
    }

    /**
     * Whether, in the year of death or the year before, a given line 25300 claim of the balances carried in takes any
     * of a later year's balance (a loss carried back to the year): the claim takes the balances oldest first (s.
     * 111(3)(b)(ii)), so it does where it passes the most the balances of the years before the year give.
     */
    static boolean takesALaterYear(PersonalTaxCase c) {
        BigDecimal claim = c.netCapitalLossesClaim();
        return dyingYear(c)
                && claim != null
                && !laterBalances(c).isEmpty()
                && claim.compareTo(netCapitalLossesLimit(earlierBalances(c))) > 0;
    }

    /** The case with its balances of loss years before the year alone. */
    static PersonalTaxCase earlierBalances(PersonalTaxCase c) {
        return c.toBuilder()
                .netCapitalLosses(c.netCapitalLosses().entrySet().stream()
                        .filter(e -> e.getKey() < c.year())
                        .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)))
                .build();
    }

    /** The balances of loss years after the year (losses carried back to it). */
    private static Map<Integer, BigDecimal> laterBalances(PersonalTaxCase c) {
        return c.netCapitalLosses().entrySet().stream()
                .filter(e -> e.getKey() > c.year())
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** s. 111(2): the year of death or the year immediately before it. */
    public static boolean dyingYear(PersonalTaxCase c) {
        return c.finalReturn() || c.diesNextYear();
    }

    /** s. 38(a), (b) for a loss year: a stress case's rate from its year, the law's half before it and without one. */
    public static BigDecimal lossYearInclusion(PersonalTaxCase c, int lossYear) {
        BigDecimal statutory = PersonalReferenceData.federal(c.year()).capitalGainsInclusionRate();
        var change = c.inclusionChange();
        if (change != null) {
            return lossYear >= change.from() ? change.rate() : statutory;
        }
        return lossYear == c.year() ? inclusion(c) : statutory;
    }

    /** Exact dollars rounded once to the cent, half up. */
    private static BigDecimal cents(Ratio exact) {
        return new BigDecimal(exact.numerator()).divide(new BigDecimal(exact.denominator()), 2, RoundingMode.HALF_UP);
    }

    /** s. 111(1.1)(a)(ii)'s A × B/C for an amount of a loss year's balance, exact before any line rounds. */
    private static Ratio atTheYearsRateRatio(PersonalTaxCase c, int lossYear, BigDecimal amount) {
        BigDecimal b = inclusion(c);
        BigDecimal cRate = lossYearInclusion(c, lossYear);
        Ratio exact = Ratio.of(amount);
        return b.compareTo(cRate) == 0 ? exact : exact.times(Ratio.of(b)).dividedBy(Ratio.of(cRate));
    }

    /**
     * s. 111(1.1)(a)(ii)'s A × B/C: an amount of a loss year's balance at the year's rate, to the cent half up.
     */
    public static BigDecimal atTheYearsRate(PersonalTaxCase c, int lossYear, BigDecimal amount) {
        BigDecimal b = inclusion(c);
        BigDecimal cRate = lossYearInclusion(c, lossYear);
        return b.compareTo(cRate) == 0 ? amount : cents(atTheYearsRateRatio(c, lossYear, amount));
    }

    /** The inverse: an unrounded amount at the year's rate as the loss year's, × C/B to the cent half up. */
    static BigDecimal atTheLossYearsRate(PersonalTaxCase c, int lossYear, Ratio amount) {
        BigDecimal b = inclusion(c);
        BigDecimal cRate = lossYearInclusion(c, lossYear);
        return cents(
                b.compareTo(cRate) == 0 ? amount : amount.times(Ratio.of(cRate)).dividedBy(Ratio.of(b)));
    }

    /**
     * The most line 25300 may claim of the balances: each at the year's rate (s. 111(1.1)(a)(ii)); in the year of death
     * and the year before, those to the s. 3(b) amount so and the rest as they are, (1.1)(b) as s. 111(2)(b) reads it
     * deducting the amount claimed past what (a) needs at the loss years' own rates (T4011, "readjust the loss that
     * remains").
     */
    public static BigDecimal netCapitalLossesLimit(PersonalTaxCase c) {
        return applied(c, null).covered();
    }

    /**
     * What a deduction at the year's rate ({@code claim}; none, as much as the balances give) takes of each balance,
     * and how much of it they cover. s. 111(3)(b)(ii): the balances oldest first. s. 111(1.1)(a)(ii): each balance's
     * A × B/C is summed unrounded across the balances and the total rounded once to the cent half up, only the last
     * partial balance's A rounded to the cent via {@link #atTheLossYearsRate}; a positive claim reaching that rounded
     * total without reaching (1.1)(b) exhausts every balance in full, while a zero claim takes nothing. s. 111(2)(b) in
     * the year of death and the year before: once the s. 3(b) amount is reached, the rest taken as it is.
     */
    static Applied applied(PersonalTaxCase c, @Nullable BigDecimal claim) {
        if ((claim != null && claim.signum() <= 0) || c.netCapitalLosses().isEmpty()) {
            return new Applied(Map.of(), BigDecimal.ZERO);
        }
        boolean dying = dyingYear(c);
        BigDecimal gains = dying ? taxableCapitalGains(c) : null;
        Ratio totalAtYearsRate = Ratio.ZERO;
        for (var balance : c.netCapitalLosses().entrySet()) {
            totalAtYearsRate = totalAtYearsRate.plus(atTheYearsRateRatio(c, balance.getKey(), balance.getValue()));
        }
        BigDecimal totalRounded = cents(totalAtYearsRate);
        // (1.1)(a) before any (1.1)(b): a claim at or above the single-rounded converted total (or no cap short of it)
        // exhausts every balance in full so a half-cent round-down when C > B leaves no cent unabsorbed.
        if (totalRounded.signum() > 0
                && (claim == null || claim.compareTo(totalRounded) >= 0)
                && (gains == null || gains.compareTo(totalRounded) >= 0)) {
            var taken = new java.util.TreeMap<Integer, BigDecimal>();
            c.netCapitalLosses().forEach((year, balance) -> {
                if (balance.signum() > 0) {
                    taken.put(year, balance);
                }
            });
            return new Applied(taken, totalRounded);
        }
        var taken = new java.util.TreeMap<Integer, BigDecimal>();
        Ratio left = claim == null ? null : Ratio.of(claim);
        Ratio converting = gains == null ? null : Ratio.of(gains.min(totalRounded));
        Ratio covered = Ratio.ZERO;
        for (var balance : c.netCapitalLosses().entrySet()) {
            int lossYear = balance.getKey();
            BigDecimal rest = balance.getValue();
            BigDecimal took = BigDecimal.ZERO;
            if (left != null && left.signum() <= 0) {
                break;
            }
            if ((converting == null && totalRounded.signum() > 0) || (converting != null && converting.signum() > 0)) {
                Ratio room = left == null ? converting : converting == null ? left : left.min(converting);
                Ratio whole = atTheYearsRateRatio(c, lossYear, rest);
                Ratio used;
                if (room == null || whole.compareTo(room) <= 0) {
                    took = rest;
                    used = whole;
                } else {
                    took = atTheLossYearsRate(c, lossYear, room).min(rest);
                    used = room;
                }
                rest = rest.subtract(took);
                covered = covered.plus(used);
                left = left == null ? null : left.minus(used);
                converting = converting == null ? null : converting.minus(used);
            }
            if (converting != null && converting.signum() <= 0 && rest.signum() > 0) {
                BigDecimal asIs = left == null ? rest : cents(left).min(rest);
                took = took.add(asIs);
                covered = covered.plus(Ratio.of(asIs));
                left = left == null ? null : left.minus(Ratio.of(asIs));
            }
            if (took.signum() > 0) {
                taken.put(lossYear, took);
            }
        }
        return new Applied(taken, cents(covered));
    }

    /** Of each balance, what the claim takes (s. 111(3)(a)(i.1)), and the claim the balances cover. */
    record Applied(Map<Integer, BigDecimal> taken, BigDecimal covered) {}

    /**
     * The balances after the year: each less what line 25300's claim takes of it, the whole claim (s. 111(3)(a)(i.1),
     * "the amount that was claimed", past what (1.1)(a) deducts too), none nil.
     */
    static java.util.SortedMap<Integer, BigDecimal> netCapitalLossesLeft(PersonalTaxCase c) {
        var taken = taken(c);
        var left = new java.util.TreeMap<Integer, BigDecimal>();
        c.netCapitalLosses().forEach((year, balance) -> {
            BigDecimal rest = balance.subtract(taken.getOrDefault(year, BigDecimal.ZERO));
            if (rest.signum() > 0) {
                left.put(year, rest);
            }
        });
        return left;
    }

    /** The balances summed, each at its own rate. */
    public static BigDecimal netCapitalLossesTotal(PersonalTaxCase c) {
        return c.netCapitalLosses().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Line 25200, s. 111(1)(a): of the non-capital losses carried in, what is deducted. A given claim is deducted
     * whole, past the income left too: (1)(a) deducts "such portion as the taxpayer may claim" with no income limit
     * (unlike (c), (e)), what passes the income makes no non-capital loss of the year (s. 111(8) E(b) counts (1)(a.1)
     * and (b), not (a)), and s. 111(3)(a)(i) takes what is deducted off the pool, so the excess saves nothing and is
     * gone, taxable income nil. With no claim, the most the year can use: the pool to the income lines 25000 and 25300
     * leave.
     */
    public static BigDecimal nonCapitalLossesClaimed(PersonalTaxCase c) {
        BigDecimal claim = c.nonCapitalLossesClaim();
        return claim != null
                ? claim
                : nonCapitalLossesAvailable(c)
                        .min(netIncome(c).subtract(section110Deductions(c)).subtract(netCapitalLossesClaimed(c)))
                        .max(BigDecimal.ZERO);
    }

    /** The field refused for a balance of a loss year the year can't deduct from (s. 111(1)(a)). */
    public static final String NON_CAPITAL_LOSSES = "nonCapitalLosses";

    /**
     * Whether a balance of {@code lossYear} is one s. 111(1)(a) reaches: the years before the year and the three after
     * it, not the year itself (its own loss is the return's). A year before them is reached, expired ({@link
     * #nonCapitalLossLastYear}).
     */
    static boolean nonCapitalLossYearGiven(PersonalTaxCase c, int lossYear) {
        return lossYear != c.year() && lossYear <= c.year() + 3;
    }

    /**
     * The first loss year S.C. 2006, c. 4, s. 57(4) gives the 20 years: losses "that arise in the 2006 and subsequent
     * taxation years".
     */
    static final int TWENTY_YEARS_FROM = PersonalReferenceData.losses().nonCapitalLossTwentyYearsFrom();

    /**
     * The first loss year S.C. 2005, c. 19, s. 20(3) gives the 10 years: losses of taxation years "that end after March
     * 22, 2004", an individual's taxation year the calendar year (s. 249(1)(c)).
     */
    static final int TEN_YEARS_FROM = 2004;

    /**
     * The last taxation year that may deduct a non-capital loss of {@code lossYear} (s. 111(1)(a): "the 20 taxation
     * years immediately preceding"; calendar years, s. 249(1)(c)): 20 years after it from 2006 (S.C. 2006, c. 4, s.
     * 57(1), (4)), 10 for 2004 and 2005 (S.C. 2005, c. 19, s. 20(1), (3)). Before 2004, the text s. 20(1) replaced
     * isn't stored; the 2005 Act's summary says it "extend[s] the carry-forward period for business losses to 10
     * years", so it was shorter: the loss is read as expired in any year more than nine after it, and the model takes
     * no year that reaches the gap.
     */
    static int nonCapitalLossLastYear(PersonalTaxCase c, int lossYear) {
        if (lossYear >= TWENTY_YEARS_FROM) {
            return lossYear + 20;
        }
        if (lossYear >= TEN_YEARS_FROM) {
            return lossYear + 10;
        }
        if (c.year() <= lossYear + 9) {
            throw new IllegalArgumentException("A loss of " + lossYear + " in " + c.year()
                    + ": the carry-forward period before S.C. 2005, c. 19 isn't stored");
        }
        return lossYear + 9;
    }

    /**
     * The balances the year may deduct, oldest first (s. 111(3)(b)(i)): those s. 111(1)(a) reaches and not expired
     * before the year; a later year's (a loss carried back) after the earlier ones.
     */
    public static java.util.SortedMap<Integer, BigDecimal> nonCapitalLossesDeductible(PersonalTaxCase c) {
        var deductible = new java.util.TreeMap<Integer, BigDecimal>();
        c.nonCapitalLosses().forEach((lossYear, balance) -> {
            if (nonCapitalLossYearGiven(c, lossYear)
                    && (lossYear > c.year() || nonCapitalLossLastYear(c, lossYear) >= c.year())) {
                deductible.put(lossYear, balance);
            }
        });
        return deductible;
    }

    /** The balances not expired, together: the most line 25200 may claim. */
    public static BigDecimal nonCapitalLossesAvailable(PersonalTaxCase c) {
        return nonCapitalLossesDeductible(c).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * What line 25200's claim takes of each balance it may deduct: oldest first, none of a year until those before it
     * are deducted (s. 111(3)(b)(i)), to the cent.
     */
    static java.util.SortedMap<Integer, BigDecimal> nonCapitalLossesTaken(PersonalTaxCase c) {
        var taken = new java.util.TreeMap<Integer, BigDecimal>();
        BigDecimal left = nonCapitalLossesClaimed(c);
        for (var balance : nonCapitalLossesDeductible(c).entrySet()) {
            BigDecimal took = left.min(balance.getValue()).max(BigDecimal.ZERO);
            left = left.subtract(took);
            if (took.signum() > 0) {
                taken.put(balance.getKey(), took);
            }
        }
        return taken;
    }

    /**
     * The balances the year closes with, one a loss year, none nil: each it may deduct less what line 25200 takes of
     * it (s. 111(3)(a)(i)), none whose last year is this one (it expires at the year's end), and the year's own
     * non-capital loss less what T1A carries back of it.
     */
    public static java.util.SortedMap<Integer, BigDecimal> nonCapitalLossesCarriedForward(PersonalTaxCase c) {
        var taken = nonCapitalLossesTaken(c);
        var carried = new java.util.TreeMap<Integer, BigDecimal>();
        nonCapitalLossesDeductible(c).forEach((lossYear, balance) -> {
            BigDecimal left = balance.subtract(taken.getOrDefault(lossYear, BigDecimal.ZERO));
            if (left.signum() > 0 && (lossYear > c.year() || nonCapitalLossLastYear(c, lossYear) > c.year())) {
                carried.put(lossYear, left);
            }
        });
        BigDecimal own = nonCapitalLoss(c).subtract(carriedBack(c.nonCapitalLossCarriedBack(), nonCapitalLoss(c)));
        if (own.signum() > 0) {
            carried.merge(c.year(), own, BigDecimal::add);
        }
        return carried;
    }

    /**
     * The non-capital losses that expire: the balances past their last year before the year, and what line 25200 leaves
     * of those whose last year is this one.
     */
    public static BigDecimal nonCapitalLossesExpired(PersonalTaxCase c) {
        var taken = nonCapitalLossesTaken(c);
        BigDecimal expired = BigDecimal.ZERO;
        for (var balance : c.nonCapitalLosses().entrySet()) {
            int lossYear = balance.getKey();
            if (lossYear < c.year() && nonCapitalLossLastYear(c, lossYear) <= c.year()) {
                expired = expired.add(balance.getValue().subtract(taken.getOrDefault(lossYear, BigDecimal.ZERO)));
            }
        }
        return expired;
    }

    /** The claim as the case gives it; none, the whole pool (PersonalTaxEngine sends it so). */
    public static BigDecimal claimOf(@Nullable BigDecimal claim, BigDecimal pool) {
        return claim == null ? pool : claim;
    }

    /** s. 2(2): net income less Division C's deductions (line 25000 and losses carried forward under s. 111). */
    public static BigDecimal taxableIncome(PersonalTaxCase c) {
        return LastCases.amount(c, LastCases.Figure.TAXABLE_INCOME, PersonalTaxModel::taxableIncomeWorked);
    }

    private static BigDecimal taxableIncomeWorked(PersonalTaxCase c) {
        return netIncome(c)
                .subtract(section110Deductions(c))
                .subtract(netCapitalLossesClaimed(c))
                .subtract(nonCapitalLossesClaimed(c))
                .max(BigDecimal.ZERO);
    }

    /**
     * Spouse's income while married and not separated in a separation year (s. 118(1)(a) C.1, s. 146(5), s. 60(w)).
     * The Act sizes neither deduction of a period; the calculator's conventions (docs/model/personal-tax.md,
     * Separation-year spouse income): the RRSP premiums paid in it up to the year's deduction, and the year's OAS
     * recovery in the proportion the OAS pension received in it is of the year's (s. 180.2(2) A(a)(i)), to the cent.
     */
    public static BigDecimal marriedPeriodSpouseIncome(PersonalTaxCase spouse) {
        var sep = spouse.separationIncome();
        if (sep == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal oas = spouse.oasPension();
        BigDecimal proratedRecovery =
                oas.signum() > 0 && sep.oasPensionWhileMarried().signum() > 0
                        ? line(socialBenefitsRepayment(spouse)
                                .multiply(sep.oasPensionWhileMarried().min(oas))
                                .divide(oas, MathContext.DECIMAL128))
                        : BigDecimal.ZERO;
        return sep.income()
                .subtract(sep.rrspPremiumsWhileMarried().min(spouse.rrspDeduction()))
                .subtract(proratedRecovery)
                .max(BigDecimal.ZERO);
    }

    /**
     * The gifts only the person's return may claim: their own in the year and of the five preceding years (s.
     * 118.1(1)(c)(i)(A)), and their estate's ((c)(i)(C): "by the individual's estate", the individual's alone).
     */
    public static BigDecimal ownAvailableGifts(PersonalTaxCase c) {
        return c.ownGifts()
                .add(carriedWithinFiveYears(c.ownGiftsCarriedForward(), c.year()))
                .add(estateGifts(c));
    }

    /**
     * The estate's gifts the return may claim: (c)(i)(C) reaches "the taxation year in which the individual dies or
     * the preceding taxation year" alone; on another return refused, counting in no pool.
     */
    public static BigDecimal estateGifts(PersonalTaxCase c) {
        return c.finalReturn() || c.dateOfDeath() != null || c.diesNextYear() ? c.estateGifts() : BigDecimal.ZERO;
    }

    /** The request's estate's gifts. */
    public static final String ESTATE_GIFTS = "estateGifts";

    /** What the year's returns leave of the estate's gifts: the estate's to claim on its T3s ((c)(ii)). */
    public static final String ESTATE_GIFTS_CARRIED_FORWARD = "carriedForward.estateGifts";

    /** Sum of household pool gifts in the year and of the five preceding years (s. 118.1(1)(c)(i)(A)). */
    public static BigDecimal poolAvailableGifts(PersonalTaxCase c) {
        return c.donations().add(carriedWithinFiveYears(c.donationsCarriedForward(), c.year()));
    }

    /** Total gifts available for s. 118.1: own gifts plus household pool gifts. */
    public static BigDecimal totalAvailableGifts(PersonalTaxCase c) {
        return ownAvailableGifts(c).add(poolAvailableGifts(c));
    }

    private static BigDecimal carriedWithinFiveYears(Map<Integer, BigDecimal> carried, int year) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int y = year - 5; y < year; y++) {
            sum = sum.add(carried.getOrDefault(y, BigDecimal.ZERO));
        }
        return sum;
    }

    /**
     * Closing charitable gift balances (five-year FIFO carry-forward, own gifts consumed before pool per year), and
     * what the claim leaves of the estate's gifts.
     */
    public record DonationsCarried(
            Map<Integer, BigDecimal> ownDonations,
            Map<Integer, BigDecimal> donations,
            BigDecimal expired,
            BigDecimal estateGifts) {}

    /**
     * s. 118.1(2.1) FIFO consumption of gifts across {@code year - 5 .. year}: in each year oldest-first, own gifts are
     * applied before that year's household pool; any remainder from {@code year - 5} expires, while {@code year - 4 ..
     * year} carry forward.
     */
    public static DonationsCarried donationsCarried(PersonalTaxCase c) {
        return donationsCarried(c, FederalTaxModel.giftsClaimed(c));
    }

    /**
     * The gifts carried as the year's returns leave them: with salary owed at death on an elected separate return (s.
     * 70(2)), what the final return and the separate return each claim (s. 118.1 on the separate return by s.
     * 70(2)(c), within s. 118.93); not elected, what the final return claims with the salary in its income.
     */
    public static DonationsCarried donationsCarriedAfterTheReturns(PersonalTaxCase c) {
        if (c.employmentOwedAtDeath().signum() == 0) {
            return donationsCarried(c);
        }
        if (!Boolean.TRUE.equals(c.electsRightsOrThings())) {
            return donationsCarried(onFinalReturn(c));
        }
        var finalReturn = RightsOrThingsModel.finalReturn(c);
        return donationsCarried(
                c,
                FederalTaxModel.giftsClaimed(finalReturn)
                        .add(RightsOrThingsModel.separateGiftsClaimed(c, finalReturn)));
    }

    /**
     * Same with an explicit federal claimed amount (Schedule 9 line 34000). The estate's gifts are made when the estate
     * transfers them (s. 118.1(5)(b)), after the person's own: s. 118.1(2.1) takes every gift of an earlier year the
     * claim can take first, so the claim takes them last (one made in the year of death has no order among the year's
     * by the law: the engine's convention, docs/model/personal-tax.md, Gifts ordering, takes it last too).
     */
    public static DonationsCarried donationsCarried(PersonalTaxCase c, BigDecimal claimed) {
        BigDecimal estate = estateGifts(c);
        BigDecimal estateUsed = claimed.subtract(ownAvailableGifts(c).subtract(estate))
                .subtract(poolAvailableGifts(c))
                .max(BigDecimal.ZERO)
                .min(estate);
        BigDecimal remaining = claimed.subtract(estateUsed);
        var nextOwn = new LinkedHashMap<Integer, BigDecimal>();
        var nextPool = new LinkedHashMap<Integer, BigDecimal>();
        BigDecimal expired = BigDecimal.ZERO;
        int year = c.year();
        for (int y = year - 5; y <= year; y++) {
            BigDecimal own =
                    y == year ? c.ownGifts() : c.ownGiftsCarriedForward().getOrDefault(y, BigDecimal.ZERO);
            BigDecimal pool =
                    y == year ? c.donations() : c.donationsCarriedForward().getOrDefault(y, BigDecimal.ZERO);
            BigDecimal ownUsed = remaining.min(own);
            remaining = remaining.subtract(ownUsed);
            BigDecimal poolUsed = remaining.min(pool);
            remaining = remaining.subtract(poolUsed);
            BigDecimal ownLeft = own.subtract(ownUsed);
            BigDecimal poolLeft = pool.subtract(poolUsed);
            if (y == year - 5) {
                expired = expired.add(ownLeft).add(poolLeft);
            } else {
                if (ownLeft.signum() > 0) {
                    nextOwn.put(y, ownLeft);
                }
                if (poolLeft.signum() > 0) {
                    nextPool.put(y, poolLeft);
                }
            }
        }
        return new DonationsCarried(Map.copyOf(nextOwn), Map.copyOf(nextPool), expired, estate.subtract(estateUsed));
    }

    /**
     * A figure the filer writes on a line of the T1, its schedules, T1A, T691, T1206, ON428, ON(S11) or ON479 (each
     * filed in dollars and cents): to the cent, half up, so the next line reads the written figure. From the figure
     * first taken to 20 places: a quotient the law leaves a recurring decimal is DECIMAL128's 34 digits, whose last can
     * tip an exact half cent (seed 48224970's workers benefit, $2,200.485 by the Act). A figure of 20 places or fewer
     * is itself at 20 places, so it is rounded as it stands (the same figure, without its digits written out to 20).
     */
    public static BigDecimal line(BigDecimal amount) {
        return amount.scale() <= 20
                ? amount.setScale(2, RoundingMode.HALF_UP)
                : amount.setScale(20, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
    }

    /** An amount as the lines carry it inside the model: exact; {@link #rounded} writes them to the cent. */
    public static String cents(BigDecimal amount) {
        return amount.toPlainString();
    }

    /**
     * The lines to the cent, as the return writes them, from the line first taken to 20 places: a quotient the law
     * leaves a recurring decimal (s. 63(1)'s 2/3 of earned income) is DECIMAL128's 34 digits, whose last can tip an
     * exact half cent (seed 48224970's workers benefit, $2,200.485 by the Act).
     */
    public static Map<String, String> rounded(Map<String, String> lines) {
        var out = new LinkedHashMap<String, String>();
        lines.forEach((k, v) -> out.put(k, line(new BigDecimal(v)).toPlainString()));
        return out;
    }
}
