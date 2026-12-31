package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a trust (a graduated rate estate, or any other) earns in a year, by the T3 return's income lines, and what of it
 * it paid or made payable to beneficiaries.
 *
 * @param rates                the estate's, a graduated rate estate's (the default), or another trust's
 * @param taxationYears        its taxation years about the return's, each by its last day; null: calendar years, the
 *     return's the year it is filed for
 * @param province             the deceased's province of residence at death, the estate's
 * @param capitalGains         Schedule 1; a net loss is negative
 * @param giftedSecuritiesCapitalGains capital gains on gifts of publicly listed securities (s. 38(a.1): nil for regular
 *     tax; s. 127.52(1)(d.1): 3/10 for minimum tax)
 * @param eligibleDividends    actual amounts (the gross-up is applied)
 * @param otherIncome          e.g. the CPP death benefit (line 12)
 * @param foreignIncome        before the foreign tax withheld (line 4)
 * @param carryingCharges      interest on money borrowed to earn income from property (s. 20(1)(c); line 15)
 * @param netCapitalLosses     of other years, one balance a loss year (by its last day) at its inclusion rate, as CRA
 *     keeps them (T4037 ch. 5)
 * @param nonCapitalLosses     of other years, one balance a loss year (by its last day), as CRA keeps them (s.
 *     111(1)(a): those of the 20 taxation years immediately preceding and the 3 immediately following)
 * @param donations            gifts the estate made (a gift by will is the estate's), and those of earlier years not
 *     yet claimed
 * @param donationsClaimed     of them, the amount claimed (s. 118.1(3)), within s. 118.1(1)'s limit; left out: the
 *     claim that leaves the year's tax least, and of those the least
 * @param netCapitalLossDeduction of the net capital losses, the amount claimed (s. 111(1)(b), T3 line 35), within them;
 *     one past the trust's own taxable capital gains, the s. 3(b) amount, is taken to them (s. 111(1.1)(a)(i)), used up
 *     whole all the same (s. 111(3)(a)(i.1)); null:
 *     against the gains the estate keeps
 * @param nonCapitalLossDeduction of the non-capital losses, the amount claimed (s. 111(1)(a), T3 line 34), within them;
 *     filed whole, one past what net income less line 35 leaves used up all the same; null: what that leaves
 * @param amountsDesignated    line 28's parts (s. 104(13.1), (13.2)); null: as {@code policy.amountsDesignated} has it
 * @param incomeAllocations    T3 line 29, the amount claimed under s. 104(6)(b) with s. 75(2)'s, within line 27 less
 *     line 28; what's neither claimed nor designated stays the trust's income too; null: as
 *     {@code policy.incomeAllocations} has it
 * @param minimumTaxCarryoverClaimed of the carryover, the amount claimed (s. 120.2(1), Schedule 12 line 98), within it;
 *     one past (b) is taken to it; left out: the most (b) allows
 * @param foreignNonBusinessIncomeTaxDeducted the foreign tax the trust keeps that s. 20(11) leaves, the part deducted
 *     (s. 20(12)), so not credited (s. 126(7) "non-business-income tax" (c)); null: as
 *     {@code policy.foreignTaxDeduction} has it
 * @param foreignTaxCreditClaimed the federal foreign tax credit claimed (s. 126(1)(a), Schedule 11 line 11180), within
 *     the tax left creditable; one past s. 126(1)(b)'s limit is taken to it; left out: the most the limit allows
 * @param minimumTaxCarryover  the additional taxes of the 7 taxation years before not yet deducted (s. 120.2(1)(a); T3
 *     Schedule 12 line 89), as a single lump taken as arising in the preceding taxation year when
 *     {@code minimumTaxCarriedForward} is empty
 * @param minimumTaxCarriedForward the additional taxes of earlier taxation years not yet deducted, keyed by the last
 *     day of the taxation year in which they arose (s. 120.2(1)(a))
 * @param allocations          out of the income above: capital gains out of capitalGains, each kind of dividend out of
 *     its own, other income out of investmentIncome and otherIncome
 * @param deathDeemedDispositionGains in the year of the death s. 104(4)(a) fixes (an alter ego or joint trust's
 *     lifetime beneficiary's), the deemed disposition's capital gains among capitalGains, net: s. 104(6)(b) B(i)(B)
 *     deducts what's paid out only past their taxable part; read only where lifetimeBenefitBeforeDeath, that year
 *     being one B(i) names
 * @param lifetimeBenefitBeforeDeath an alter ego or joint trust whose s. 104(4)(a) death "has not occurred before the
 *     beginning of the year": s. 104(6)(b) B(i)(A) takes what's payable to anyone but the individual whose death it is
 *     off the deduction
 * @param minimumTaxLifted     s. 127.55(e): no minimum tax for a s. 104(4)(a) trust's taxation year that includes the
 *     day of the death
 * @param lawChanges           changes to the law the return is worked out under (a stress case's); none: the law
 */
@Builder(toBuilder = true)
public record EstateIncome(
        TrustRates rates,
        @Nullable TrustTaxationYears taxationYears,
        Province province,
        Money capitalGains,
        Money giftedSecuritiesCapitalGains,
        Money eligibleDividends,
        Money nonEligibleDividends,
        Money investmentIncome,
        Money otherIncome,
        Money foreignIncome,
        Money foreignTaxPaid,
        Money carryingCharges,
        NetCapitalLosses<LocalDate> netCapitalLosses,
        Map<LocalDate, Money> nonCapitalLosses,

        @FormLine(
                form = Form.T3_SCHEDULE_11A,
                line = "11121",
                name = "Total eligible amount of charitable donations",
                precision = Precision.CENTS)
        Money donations,

        Claim donationsClaimed,
        @Nullable Money netCapitalLossDeduction,
        @Nullable Money nonCapitalLossDeduction,
        @Nullable Designations amountsDesignated,
        @Nullable Money incomeAllocations,
        Money minimumTaxCarryover,
        Map<LocalDate, Money> minimumTaxCarriedForward,
        Claim minimumTaxCarryoverClaimed,
        @Nullable Money foreignNonBusinessIncomeTaxDeducted,
        Claim foreignTaxCreditClaimed,
        List<EstateAllocation> allocations,
        T3Policy policy,
        Money deathDeemedDispositionGains,
        boolean lifetimeBenefitBeforeDeath,
        boolean minimumTaxLifted,
        LawChanges lawChanges) {

    /** Each payout's part that is income and its designations: every slip but on what s. 75(2) makes a person's. */
    public static final Election<EstateIncome> SLIPS = election(
            "T3 slip boxes 21, 23, 25, 26 and 49",
            i -> i.allocations().stream().allMatch(a -> a.deemedIncomeOfThePerson() || a.slip() != null));

    /** s. 20(12), where the trust paid foreign tax. */
    public static final Election<EstateIncome> FOREIGN_TAX_DEDUCTION = election(
            "ITA s. 20(12)",
            i -> i.foreignNonBusinessIncomeTaxDeducted() != null
                    || i.foreignTaxPaid().isZero());

    /** Line 28, where the trust pays out what s. 104(6) can deduct. */
    public static final Election<EstateIncome> AMOUNTS_DESIGNATED = election(
            "T3 line 28",
            i -> i.amountsDesignated() != null
                    || i.allocations().stream().allMatch(EstateAllocation::deemedIncomeOfThePerson));

    /** Line 29, where the trust pays out what s. 104(6) can deduct. */
    public static final Election<EstateIncome> INCOME_ALLOCATIONS = election(
            "T3 line 29",
            i -> i.incomeAllocations() != null
                    || i.allocations().stream().allMatch(EstateAllocation::deemedIncomeOfThePerson));

    /** Lines 35 and 34, each where the trust has those losses. */
    public static final Election<EstateIncome> LOSSES = election(
            "T3 lines 35 and 34",
            i -> (i.netCapitalLossDeduction() != null || i.netCapitalLosses().isNone())
                    && (i.nonCapitalLossDeduction() != null || !i.hasNonCapitalLosses()));

    /** Schedule 11A line 11125, where the trust has gifts. */
    public static final Election<EstateIncome> DONATIONS = election(
            "T3 Schedule 11A line 11125",
            i -> i.donationsClaimed().isGiven() || i.donations().isZero());

    /** Schedule 11 line 11180 and Schedule 12 line 98, each where the trust has foreign tax or a carryover. */
    public static final Election<EstateIncome> CREDITS = election(
            "T3 Schedule 11 line 11180 and Schedule 12 line 98",
            i -> (i.foreignTaxCreditClaimed().isGiven() || i.foreignTaxPaid().isZero())
                    && (i.minimumTaxCarryoverClaimed().isGiven() || !i.hasMinimumTaxCarryover()));

    /** Every election of a trust's return, outermost first: s. 20(12) moves the income before the allocations. */
    public static final List<Election<EstateIncome>> ELECTIONS =
            List.of(FOREIGN_TAX_DEDUCTION, SLIPS, AMOUNTS_DESIGNATED, LOSSES, INCOME_ALLOCATIONS, DONATIONS, CREDITS);

    public EstateIncome {
        requireNonNull(rates);
        requireNonNull(province);
        requireNonNull(capitalGains);
        requireNonNull(giftedSecuritiesCapitalGains);
        requireNonNull(eligibleDividends);
        requireNonNull(nonEligibleDividends);
        requireNonNull(investmentIncome);
        requireNonNull(otherIncome);
        requireNonNull(foreignIncome);
        requireNonNull(foreignTaxPaid);
        requireNonNull(carryingCharges);
        requireNonNull(netCapitalLosses);
        nonCapitalLosses = unmodifiableMap(new LinkedHashMap<>(nonCapitalLosses));
        requireNonNull(donations);
        donationsClaimed = donationsClaimed == null ? Claim.LeftOut.LEFT_OUT : donationsClaimed;
        requireNonNull(minimumTaxCarryover);
        minimumTaxCarryoverClaimed =
                minimumTaxCarryoverClaimed == null ? Claim.LeftOut.LEFT_OUT : minimumTaxCarryoverClaimed;
        foreignTaxCreditClaimed = foreignTaxCreditClaimed == null ? Claim.LeftOut.LEFT_OUT : foreignTaxCreditClaimed;
        minimumTaxCarriedForward = unmodifiableMap(new LinkedHashMap<>(minimumTaxCarriedForward));
        allocations = List.copyOf(allocations);
        requireNonNull(policy);
        requireNonNull(deathDeemedDispositionGains);
        requireNonNull(lawChanges);
    }

    boolean hasMinimumTaxCarryover() {
        return minimumTaxCarryover.isPositive()
                || minimumTaxCarriedForward.values().stream().anyMatch(Money::isPositive);
    }

    /**
     * Whether it has a non-capital loss of another year the return may claim (s. 111(1)(a): "such portion as the
     * taxpayer may claim"): line 34 is then a claim to make. One that expired before the year is none, so a trust
     * whose every loss has expired elects nothing on line 34. Without its taxation years the return's year isn't known
     * here, and every balance counts.
     */
    boolean hasNonCapitalLosses() {
        return taxationYears == null
                ? nonCapitalLosses.values().stream().anyMatch(Money::isPositive)
                : !NonCapitalLosses.claimable(taxationYears, nonCapitalLosses).isEmpty();
    }

    /** The non-capital losses the return filed for {@code year} may claim (s. 111(1)(a)): none expired before it. */
    Money nonCapitalLossesClaimable(Year year) {
        return Money.sum(NonCapitalLosses.claimable(taxationYearsIn(year), nonCapitalLosses)
                .values());
    }

    /** Its taxation years about the return's, filed for {@code year}. */
    TrustTaxationYears taxationYearsIn(Year year) {
        return taxationYears != null ? taxationYears : TrustTaxationYears.calendar(year);
    }

    /**
     * Prior-year additional taxes by the last day of the taxation year they arose in:
     * {@code minimumTaxCarriedForward} where given, else the lump {@code minimumTaxCarryover} taken as arising in the
     * taxation year immediately preceding.
     */
    Map<LocalDate, Money> minimumTaxCarryovers(TrustTaxationYears years) {
        if (!minimumTaxCarriedForward.isEmpty()) {
            return minimumTaxCarriedForward;
        }
        return minimumTaxCarryover.isPositive()
                ? Map.of(
                        years.preceding()
                                .orElseThrow(() ->
                                        new IllegalStateException("A carryover in the trust's first taxation year")),
                        minimumTaxCarryover)
                : Map.of();
    }

    private static Election<EstateIncome> election(String formLine, Predicate<EstateIncome> given) {
        return new Election<>() {
            @Override
            public String formLine() {
                return formLine;
            }

            @Override
            public boolean given(EstateIncome income) {
                return given.test(income);
            }
        };
    }

    public static EstateIncomeBuilder builder() {
        return new EstateIncomeBuilder()
                .rates(TrustRates.GRADUATED)
                .lawChanges(LawChanges.NONE)
                .capitalGains(Money.ZERO)
                .giftedSecuritiesCapitalGains(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .investmentIncome(Money.ZERO)
                .otherIncome(Money.ZERO)
                .foreignIncome(Money.ZERO)
                .foreignTaxPaid(Money.ZERO)
                .carryingCharges(Money.ZERO)
                .netCapitalLosses(NetCapitalLosses.none())
                .nonCapitalLosses(Map.of())
                .donations(Money.ZERO)
                .minimumTaxCarryover(Money.ZERO)
                .minimumTaxCarriedForward(Map.of())
                .deathDeemedDispositionGains(Money.ZERO)
                .allocations(List.of())
                .policy(T3Policy.DEFAULT);
    }

    /**
     * T3 line 28's two parts.
     *
     * @param income              s. 104(13.1)'s, of the payouts' taxable capital gains past those of s. 104(13.2), then
     *     of their other income
     * @param taxableCapitalGains s. 104(13.2)'s, of the taxable capital gains s. 104(21) designates
     */
    @Builder(toBuilder = true)
    public record Designations(Money income, Money taxableCapitalGains) {

        public Designations {
            requireNonNull(income);
            requireNonNull(taxableCapitalGains);
        }

        public Money total() {
            return income.plus(taxableCapitalGains);
        }
    }
}
