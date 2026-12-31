package com.jagsits.financial.common.specification.corporate;

import static com.jagsits.financial.common.specification.corporate.Amounts.MC;
import static com.jagsits.financial.common.specification.corporate.Amounts.excess;
import static com.jagsits.financial.common.specification.corporate.Amounts.nil;
import static com.jagsits.financial.common.specification.corporate.Amounts.sum;
import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * Group (4), its first part: a Canadian-controlled private corporation's general rate income pool and its eligible
 * dividends for a taxation year after 2018, worked from the law independently of the engine: ITA s. 89(1) "adjusted
 * taxable income", "excessive eligible dividend designation", "general rate factor" and "general rate income pool", s.
 * 89(14) and Part III.1 (s. 185.1), as stored in src/test/resources/law (ita-2026-11-29) and src/test/resources/forms
 * (Schedule 53's 22 edition, Schedule 55's 19 edition).
 *
 * <p>Taken from groups (1) to (3): taxable income (line 360), the small business deduction (line 430), aggregate
 * investment income (Schedule 7 line 092), the eligible dividends received (Schedule 3's 1D and 1E) and the eligible
 * dividends paid as designated (Schedule 3's line 465 before any election).
 *
 * <p>Facts the case can't express, so the model assumes them: that the corporation was not a deposit insurance
 * corporation and did not become a CCPC in the year (s. 89(4), Schedule 53's Part 4); that no amalgamation or wind-up
 * added to its pool (s. 89(5), (6), Parts 3 and 4: the definition's F); no dividend from a foreign affiliate (E(b));
 * and that the year began after 2011 (the general rate factor's (d)).
 *
 * <p>Reading, where the words leave a choice: A is "before taking into consideration the specified future tax
 * consequences for the particular taxation year", and a later year's loss carried back to it is one (s. 248(1)
 * "specified future tax consequence" (a): the deduction of an amount s. 161(7)(a) refers to), so the case's taxable
 * income, small business income and investment income are the year's without the losses carried back to it
 * ({@code CorporateTaxModel.gripCase}). The pool at the year's end (A − B), which the excessive designation and Part
 * III.1 read, is then the same whether or not a later year's loss reaches the year; B is the year's own, for its losses
 * carried back to the years before it.
 */
public final class GripModel {

    private static final CorporateReferenceData.FederalYear FEDERAL = CorporateReferenceData.federal();

    /** s. 89(1) "general rate factor" (d), every day of a year after 2011. */
    private static final BigDecimal GENERAL_RATE_FACTOR = FEDERAL.generalRateIncomeShare();

    private static final BigDecimal PART_III_1_RATE = FEDERAL.partIII1TaxRate();

    /** s. 185.1(1)(b): the further rate where the designation is under (c) of the definition. */
    private static final BigDecimal ARTIFICIAL_RATE = FEDERAL.partIII1ArtificialTaxRate();

    private GripModel() {}

    /**
     * One of the three years before, its full rate taxable income as the definition's I and J read s. 123.4(1)
     * (without (a)(i) to (iii)), before and after this year's carry-back reached it (Schedule 53's Part 2).
     */
    @Builder(toBuilder = true)
    public record PriorYear(
            BigDecimal taxableIncomeBefore,
            BigDecimal smallBusinessIncomeBefore,
            BigDecimal aggregateInvestmentIncomeBefore,
            BigDecimal taxableIncomeAfter,
            BigDecimal smallBusinessIncomeAfter,
            BigDecimal aggregateInvestmentIncomeAfter) {
        public PriorYear {
            requireNonNull(taxableIncomeBefore);
            requireNonNull(smallBusinessIncomeBefore);
            requireNonNull(aggregateInvestmentIncomeBefore);
            requireNonNull(taxableIncomeAfter);
            requireNonNull(smallBusinessIncomeAfter);
            requireNonNull(aggregateInvestmentIncomeAfter);
        }
    }

    /**
     * The pool's facts in {@link CorporateTaxCase}: Schedule 53's lines 100, 300 and 310, Part 2's years, and Schedule
     * 55's line 180.
     *
     * @param electedOrdinary the part of this year's excessive designation elected under s. 185.1(2) to be a separate
     *                        taxable dividend
     * @param artificial      s. 89(1) "excessive eligible dividend designation" (c): paid to raise the pool
     * @param postWindUp      s. 89(6): what a subsidiary wound up into it under s. 88(1) last year adds at this year's
     *                        end (Schedule 53 line 240, signed)
     * @param claims          the election made per original dividend (s. 185.1(2): "in respect of an eligible dividend
     *                        ... paid by it at a particular time"), each of the year's eligible dividends with the amount
     *                        claimed on it; none given, {@code electedOrdinary} is the year's claim
     */
    @Builder(toBuilder = true)
    public record Facts(
            BigDecimal gripPrior,
            BigDecimal eligibleDividendsPaidPrior,
            BigDecimal excessiveDesignationsPrior,
            List<PriorYear> priorYears,
            BigDecimal electedOrdinary,
            boolean artificial,
            List<Claim> claims,
            BigDecimal postWindUp) {
        public Facts {
            requireNonNull(postWindUp);
            requireNonNull(gripPrior);
            requireNonNull(eligibleDividendsPaidPrior);
            requireNonNull(excessiveDesignationsPrior);
            priorYears = List.copyOf(priorYears);
            requireNonNull(electedOrdinary);
            claims = List.copyOf(claims);
        }

        public static FactsBuilder builder() {
            return new FactsBuilder()
                    .gripPrior(BigDecimal.ZERO)
                    .eligibleDividendsPaidPrior(BigDecimal.ZERO)
                    .excessiveDesignationsPrior(BigDecimal.ZERO)
                    .priorYears(List.of())
                    .electedOrdinary(BigDecimal.ZERO)
                    .claims(List.of())
                    .postWindUp(BigDecimal.ZERO);
        }
    }

    /**
     * One original dividend's election (s. 185.1(2)): the eligible dividend paid on {@code date} and the amount claimed
     * on it, which (a)(ii) takes "not exceeding the excessive eligible dividend designation" of that dividend.
     */
    @Builder(toBuilder = true)
    public record Claim(LocalDate date, BigDecimal eligibleDividend, BigDecimal claimed) {
        public Claim {
            requireNonNull(date);
            requireNonNull(eligibleDividend);
            requireNonNull(claimed);
        }
    }

    /**
     * One year's inputs.
     *
     * @param smallBusinessIncome adjusted taxable income's B, exact: the amount deducted under s. 125(1), line 430 as
     *                            the return writes it, times 100 over the deduction's rate (line 130 its dollars)
     * @param section113Dividends line 210, net of the non-business-income tax on them (E(b)(i)(A))
     */
    @Builder(toBuilder = true)
    public record Case(
            BigDecimal taxableIncome,
            BigDecimal smallBusinessIncome,
            BigDecimal aggregateInvestmentIncome,
            BigDecimal eligibleDividendsReceived,
            BigDecimal section113Dividends,
            BigDecimal eligibleDividendsPaid,
            Facts facts) {
        public Case {
            requireNonNull(taxableIncome);
            requireNonNull(smallBusinessIncome);
            requireNonNull(aggregateInvestmentIncome);
            requireNonNull(eligibleDividendsReceived);
            requireNonNull(section113Dividends);
            requireNonNull(eligibleDividendsPaid);
            requireNonNull(facts);
        }

        public static CaseBuilder builder() {
            return new CaseBuilder()
                    .taxableIncome(BigDecimal.ZERO)
                    .smallBusinessIncome(BigDecimal.ZERO)
                    .aggregateInvestmentIncome(BigDecimal.ZERO)
                    .eligibleDividendsReceived(BigDecimal.ZERO)
                    .section113Dividends(BigDecimal.ZERO)
                    .eligibleDividendsPaid(BigDecimal.ZERO)
                    .facts(Facts.builder().build());
        }

        static Case of(
                CorporateTaxCase c,
                TaxableIncome.Lines taxableIncome,
                Schedule7.Lines schedule7,
                SmallBusinessDeduction.Lines deduction) {
            return builder()
                    .taxableIncome(taxableIncome.taxableIncome())
                    .smallBusinessIncome(Amounts.ratio(
                            deduction.smallBusinessDeduction(),
                            CorporateTaxLaw.smallBusinessDeductionRate(c.taxYearStart(), c.taxYearEnd())))
                    .aggregateInvestmentIncome(schedule7.aggregateInvestmentIncome())
                    .eligibleDividendsReceived(Amounts.sum(c.dividendsReceived().stream()
                            .filter(d -> d.type() == CorporateTaxCase.DividendType.ELIGIBLE)
                            .map(CorporateTaxCase.DividendReceived::amount)
                            .toList()))
                    .eligibleDividendsPaid(c.investmentIncome().eligibleDividendsPaid())
                    .facts(c.generalRateIncomePool())
                    .build();
        }
    }

    /** Schedule 53's Part 1, each line written in dollars ({@link Amounts#line}). */
    @Form("SCHEDULE_53")
    @Builder(toBuilder = true)
    public record Schedule53Lines(
            @Line("100") BigDecimal gripPrior,
            @Line("110") BigDecimal taxableIncome,
            @Line("130") BigDecimal smallBusinessIncome,
            @Line("140") BigDecimal investmentIncome,
            @Line("150") BigDecimal adjustedTaxableIncome,
            @Line("190") BigDecimal afterTaxIncome,
            @Line("200") BigDecimal eligibleDividendsReceived,
            @Line("210") BigDecimal section113Dividends,
            @Line("240") BigDecimal postWindUp,
            @Line("300") BigDecimal eligibleDividendsPaidPrior,
            @Line("310") BigDecimal excessiveDesignationsPrior,
            @Line("490") BigDecimal gripBeforeAdjustment,
            @Line("500") BigDecimal firstPreviousYear,
            @Line("520") BigDecimal secondPreviousYear,
            @Line("540") BigDecimal thirdPreviousYear,
            @Line("560") BigDecimal futureTaxConsequences,
            @Line("590") BigDecimal grip) {}

    /**
     * Schedule 55's Part 1, each line written in dollars, and what the election leaves for next year's Schedule 53 and this year's
     * Schedule 3.
     *
     * @param separateDividend                   s. 185.1(2)(b): the separate dividend as elected, at the cent
     *                                           ({@link #separateDividend})
     * @param eligibleDividendsPaidAfterElection s. 185.1(2)(a): this year's Schedule 3 line 465, the eligible dividends
     *                                           paid less the separate dividend at the cent ({@link #separateDividend})
     * @param excessiveDesignationAfterElection  next year's line 310
     * @param artificialDesignation              s. 89(1) "excessive eligible dividend designation" (c), in dollars:
     *                                           Schedule 55's Parts 1 and 2 don't take it, (a) applying "unless
     *                                           paragraph (c) applies"
     * @param artificialDesignationTax           s. 185.1(1)(a) and (b) on it, in dollars
     */
    @Form("SCHEDULE_55")
    @Builder(toBuilder = true)
    public record Schedule55Lines(
            @Line("150") BigDecimal eligibleDividendsPaid,
            @Line("160") BigDecimal grip,
            @Line("A") BigDecimal excessiveDesignation,
            @Line("180") BigDecimal electedOrdinary,
            @Line("B") BigDecimal taxedDesignation,
            @Line("190") BigDecimal partIII1Tax,
            BigDecimal separateDividend,
            BigDecimal eligibleDividendsPaidAfterElection,
            BigDecimal excessiveDesignationAfterElection,
            BigDecimal artificialDesignation,
            BigDecimal artificialDesignationTax) {

        /**
         * What next year's pool takes off for this year's eligible dividends, its lines 300 less 310: the eligible
         * dividends less the whole excessive designation, elected or not, each as Schedule 55 writes it.
         */
        public BigDecimal eligibleDividendsOffGrip() {
            return Amounts.excess(eligibleDividendsPaid, excessiveDesignationAfterElection.add(electedOrdinary));
        }

        /** T2 line 710: line 190 and the tax on a designation (c) describes. */
        public BigDecimal partIII1TaxPayable() {
            return partIII1Tax.add(artificialDesignationTax);
        }
    }

    /** The (c) designation and its tax, apart from Schedule 55 (A3), as the comparison reads them. */
    @Form("PART_III_1")
    public record ArtificialDesignation(
            @Line("89(1)(c)") BigDecimal designation,
            @Line("185.1(1)") BigDecimal tax) {

        public static ArtificialDesignation of(Schedule55Lines lines) {
            return new ArtificialDesignation(lines.artificialDesignation(), lines.artificialDesignationTax());
        }
    }

    public static Schedule53Lines schedule53(Case c) {
        Facts f = c.facts();
        BigDecimal gripPrior = Amounts.line(f.gripPrior());
        BigDecimal adjustedTaxableIncome = adjustedTaxableIncome(c);
        BigDecimal afterTaxIncome = Amounts.line(GENERAL_RATE_FACTOR.multiply(adjustedTaxableIncome));
        BigDecimal eligibleDividendsReceived = Amounts.line(c.eligibleDividendsReceived());
        BigDecimal section113Dividends = Amounts.line(c.section113Dividends());
        BigDecimal eligibleDividendsPaidPrior = Amounts.line(f.eligibleDividendsPaidPrior());
        BigDecimal excessiveDesignationsPrior = Amounts.line(f.excessiveDesignationsPrior());
        BigDecimal paidPrior = excess(eligibleDividendsPaidPrior, excessiveDesignationsPrior);
        BigDecimal postWindUp = Amounts.line(f.postWindUp());
        BigDecimal beforeAdjustment = Amounts.sum(
                        gripPrior, afterTaxIncome, eligibleDividendsReceived, section113Dividends, postWindUp)
                .subtract(paidPrior);
        List<BigDecimal> byYear = futureTaxConsequencesByYear(f.priorYears());
        BigDecimal futureTaxConsequences = nil(Amounts.sum(byYear));
        // s. 89(1) "general rate income pool" F: s. 89(6)'s amount, in A.
        return Schedule53Lines.builder()
                .postWindUp(postWindUp)
                .gripPrior(gripPrior)
                .taxableIncome(Amounts.line(c.taxableIncome()))
                .smallBusinessIncome(Amounts.line(c.smallBusinessIncome()))
                .investmentIncome(investmentIncome(c))
                .adjustedTaxableIncome(adjustedTaxableIncome)
                .afterTaxIncome(afterTaxIncome)
                .eligibleDividendsReceived(eligibleDividendsReceived)
                .section113Dividends(section113Dividends)
                .eligibleDividendsPaidPrior(eligibleDividendsPaidPrior)
                .excessiveDesignationsPrior(excessiveDesignationsPrior)
                .gripBeforeAdjustment(beforeAdjustment)
                .firstPreviousYear(byYear.get(0))
                .secondPreviousYear(byYear.get(1))
                .thirdPreviousYear(byYear.get(2))
                .futureTaxConsequences(futureTaxConsequences)
                .grip(beforeAdjustment.subtract(futureTaxConsequences))
                .build();
    }

    /**
     * Schedule 55's Part 1 for (a)'s designation; under (c), (a) doesn't apply ("unless paragraph (c) applies to the
     * dividend"), so its lines are written as with none past the pool, and the (c) designation, the dividends as
     * written, is apart with its tax, the next line reading the written dollar (A0). It is next year's line 310 all
     * the same: the pool's G takes "an excessive eligible dividend designation made by the corporation in its
     * preceding taxation year", (c)'s too.
     */
    public static Schedule55Lines schedule55(Case c, Schedule53Lines schedule53) {
        boolean artificial = c.facts().artificial();
        BigDecimal designation = excessiveDesignation(c, schedule53.grip());
        BigDecimal elected = Amounts.line(
                artificial
                        ? BigDecimal.ZERO
                        : c.facts().claims().isEmpty()
                                ? c.facts().electedOrdinary().min(designation)
                                : sum(claimed(c.facts(), designation, c.eligibleDividendsPaid())));
        BigDecimal eligibleDividendsPaid = Amounts.line(c.eligibleDividendsPaid());
        BigDecimal separate =
                artificial ? BigDecimal.ZERO : separateDividend(c.facts(), designation, c.eligibleDividendsPaid());
        BigDecimal artificialDesignation = artificial ? eligibleDividendsPaid : BigDecimal.ZERO;
        return Schedule55Lines.builder()
                .eligibleDividendsPaid(eligibleDividendsPaid)
                .grip(nil(schedule53.grip()))
                .excessiveDesignation(designation)
                .electedOrdinary(elected)
                .taxedDesignation(designation.subtract(elected))
                .partIII1Tax(Amounts.line(PART_III_1_RATE.multiply(designation.subtract(elected))))
                .separateDividend(separate)
                .eligibleDividendsPaidAfterElection(
                        Amounts.line(c.eligibleDividendsPaid().subtract(separate)))
                .excessiveDesignationAfterElection(artificial ? artificialDesignation : designation.subtract(elected))
                .artificialDesignation(artificialDesignation)
                .artificialDesignationTax(
                        Amounts.line(PART_III_1_RATE.add(ARTIFICIAL_RATE).multiply(artificialDesignation)))
                .build();
    }

    /** s. 89(1) "adjusted taxable income", nil at least (s. 257, and D's "the amount, if any"): line 150. */
    public static BigDecimal adjustedTaxableIncome(Case c) {
        return excess(
                Amounts.line(c.taxableIncome()),
                Amounts.line(c.smallBusinessIncome()).add(investmentIncome(c)));
    }

    /** Its C (a): the lesser of aggregate investment income and taxable income, line 140. */
    private static BigDecimal investmentIncome(Case c) {
        return Amounts.line(c.aggregateInvestmentIncome().min(c.taxableIncome()));
    }

    /**
     * B = H × (I − J) (s. 89(1) "general rate income pool"), I and J each the three years' full rate taxable incomes
     * summed, so netted across the years: Schedule 53's Part 2 written as the Act has it (A0), a line for each year
     * before (500, 520, 540), H × (its full rate taxable income before − after), signed, in dollars, nil with no year;
     * each year's full rate taxable income is itself "the amount by which" its taxable income exceeds the rest, so nil
     * at least. The form's per-year floor (K "if negative, enter 0") is the form's, not the Act's: line 560 is their
     * sum, nil at least (s. 257) alone.
     */
    public static List<BigDecimal> futureTaxConsequencesByYear(List<PriorYear> priorYears) {
        var lines = new java.util.ArrayList<BigDecimal>();
        for (PriorYear y : priorYears) {
            BigDecimal before = excess(
                    y.taxableIncomeBefore(), y.smallBusinessIncomeBefore().add(y.aggregateInvestmentIncomeBefore()));
            BigDecimal after = excess(
                    y.taxableIncomeAfter(), y.smallBusinessIncomeAfter().add(y.aggregateInvestmentIncomeAfter()));
            lines.add(Amounts.line(GENERAL_RATE_FACTOR.multiply(before.subtract(after))));
        }
        while (lines.size() < 3) {
            lines.add(BigDecimal.ZERO);
        }
        return lines;
    }

    /**
     * s. 89(1) "excessive eligible dividend designation" (a): (A − B) × C/A summed over the year's eligible dividends is
     * A − B, against the pool at the year's end, which this year's dividends don't reduce (they are next year's G);
     * none where (c) applies.
     */
    public static BigDecimal excessiveDesignation(Case c, BigDecimal grip) {
        return c.facts().artificial() ? BigDecimal.ZERO : excess(Amounts.line(c.eligibleDividendsPaid()), nil(grip));
    }

    /**
     * s. 185.1(2)(b)'s separate dividend as elected, at the cent: "an amount equal to the amount claimed", a dividend
     * paid, so where a claim is taken to its dividend's own excessive designation, off the cent, the dividend is two at
     * the cent, (a)'s and (b)'s, by the largest remainder (docs/model/conventions.md); the undated claim is at the cent
     * already. (a)'s eligible dividend is what's left of those paid, at the cent, not line 150 less line 180.
     */
    static BigDecimal separateDividend(Facts f, BigDecimal designation, BigDecimal eligibleDividendsPaid) {
        if (f.claims().isEmpty()) {
            return f.electedOrdinary().min(designation);
        }
        var claimed = claimed(f, designation, eligibleDividendsPaid);
        BigDecimal separate = BigDecimal.ZERO;
        for (int k = 0; k < claimed.size(); k++) {
            BigDecimal dividend = f.claims().get(k).eligibleDividend();
            separate = separate.add(
                    claimed.get(k).compareTo(dividend) >= 0
                            ? dividend
                            : CorporateTaxGroup.proportion(dividend, dividend, claimed.get(k)));
        }
        return separate;
    }

    /**
     * Each claim as s. 185.1(2)(a)(ii) takes it, at most its dividend's own excessive designation: s. 89(1) (a)'s
     * (A − B) × C/A, the year's {@code designation} (A − B) times the dividend's share of the year's eligible dividends
     * ({@code eligibleDividendsPaid}, A).
     */
    public static List<BigDecimal> claimed(Facts f, BigDecimal designation, BigDecimal eligibleDividendsPaid) {
        return f.claims().stream()
                .map(k -> eligibleDividendsPaid.signum() == 0
                        ? BigDecimal.ZERO
                        : k.claimed()
                                .min(designation.multiply(k.eligibleDividend()).divide(eligibleDividendsPaid, MC)))
                .toList();
    }
}
