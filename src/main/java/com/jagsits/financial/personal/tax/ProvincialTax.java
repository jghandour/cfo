package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialInstalmentBase;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One province's personal tax, on its own tables: what the federal calculation asks of the province, then its tax once
 * federal tax has worked out income and the foreign tax still to credit. Its part of a graduated rate estate's tax is
 * its ProvincialTrustTax, of a pay's withholding its ProvincialWithholding. Another province is another
 * implementation, a bean of the province's own config; the engine picks by the taxpayer's province (TaxpayerIncome,
 * EstateIncome).
 */
interface ProvincialTax extends ProvincialInstalmentBase<PersonalTax.Provincial> {

    Province province();

    TablesUsed tablesUsed(Year year);

    /** This province's tables for {@code year}, indexed to {@code inflation}. */
    TaxTables tables(Year year, InflationIndex inflation);

    Money dividendTaxCredit(Year year, InflationIndex inflation, Money eligibleGrossUp, Money nonEligibleGrossUp);

    /** By its own Act (not necessarily its top bracket's). */
    @FormLine(form = Form.T1206, line = "32", name = "Provincial or territorial split income tax rate")
    Rate splitIncomeRate(Year year, InflationIndex inflation);

    Money bracketTop(Year year, InflationIndex inflation, int bracket);

    /**
     * On this province's amounts, for their spouse to claim (its Schedule 2).
     *
     * @param spouse the spouse's income figures (including grossed-up split income, whose tax the test takes credits
     *     against)
     */
    Schedule2.ProvincialUnused unusedCredits(
            Year year, InflationIndex inflation, TaxpayerIncome income, Schedule2.SpouseFigures spouse);

    /** Each as the income test reads it (with split income: ITA s. 118(4)(a.2)): {@link Schedule1#spouseClaim}. */
    Money spouseClaim(
            Year year,
            InflationIndex inflation,
            Money claimantIncome,
            Money spouseIncome,
            @Nullable Money infirmSpouseIncome);

    /**
     * Whether the province's like credits for a spouse or an eligible dependant are the person's own choice among their
     * federal entitlements, not the federal claim followed ({@link TaxpayerIncome.SeparateReturns#provincialClaim}).
     */
    boolean ownSpouseOrDependantChoice();

    /**
     * Where its like credits are the person's own choice ({@link #ownSpouseOrDependantChoice}): why the province's own
     * rules refuse the spouse amount the person at {@code person} claims of them on a return (the separate return of
     * rights or things' where {@code rightsOrThings}) before the returns are worked, if they do.
     */
    Optional<String> spouseAmountRefused(PersonalTaxRules.ProvincialClaims claims, int person, boolean rightsOrThings);

    /**
     * Where its like credits are the person's own choice ({@link #ownSpouseOrDependantChoice}): why the province's own
     * rules refuse its amount for an eligible dependant named, one of the people, for the dependant at {@code dependant}
     * on a return (the separate return of rights or things' where {@code rightsOrThings}) before the returns are worked,
     * if they do.
     */
    Optional<String> eligibleDependantRefused(
            PersonalTaxRules.ProvincialClaims claims, int dependant, boolean rightsOrThings);

    /** {@link PersonalTaxRules#provincialFormLines}. */
    String formLines(PersonalTaxRules.LikeCredit credit);

    /**
     * Exact total provincial credits on the provisions capped across final and separate returns (ITA s. 118.93's
     * provincial counterpart), on {@code tax}'s claimed credit amounts and {@code gifts} claimed on that return.
     */
    WorkingMoney separateReturnListedCredits(
            Year year, InflationIndex inflation, PersonalTax.Provincial tax, Money gifts);

    /** The credit for {@code gifts} claimed on a return, as {@link #separateReturnListedCredits} counts it. */
    WorkingMoney separateReturnGiftsCredit(Year year, InflationIndex inflation, Money gifts);

    /**
     * The amounts of {@code tax}'s credits on the provisions capped across final and separate returns (ITA s. 118.93's
     * provincial counterpart) but the gifts, each credited at the province's lowest rate.
     */
    Money separateReturnListedAmounts(PersonalTax.Provincial tax);

    /** Statute citation for the province's s. 118.93 counterpart cap across separate returns. */
    String separateReturnCapStatute();

    /**
     * The dependants {@code id}'s return counts toward what the province gives per dependant (a tax reduction), by the
     * province's own rule, read as the return's income stands against the household's (each member's as worked before
     * the claims, which the returns' s. 20(12) deductions can move).
     *
     * @param cohabiting whether the household is a couple living together on December 31
     * @param candidates each dependant the household may count, in its order
     */
    TaxpayerIncome.ProvincialDependants dependants(
            Year year, PersonId id, Map<PersonId, Member> household, boolean cohabiting, List<Candidate> candidates);

    /**
     * One of the household as a province's rule for dependants reads them.
     *
     * @param netIncome       as their return computes it with no claims
     * @param foreignTaxPaid  the non-business-income tax they paid, the most their s. 20(12) deduction moves their
     *     income by with the claims
     * @param outlivedSpouse  their spouse died in the year before its last day and they lived the day after
     */
    @Builder(toBuilder = true)
    record Member(Money netIncome, Money foreignTaxPaid, boolean diesThisYear, boolean outlivedSpouse) {

        public Member {
            requireNonNull(netIncome);
            requireNonNull(foreignTaxPaid);
        }
    }

    /**
     * A dependant the household may count, with who claims an amount for them.
     *
     * @param claiming its own amounts' claimant first
     */
    @Builder
    record Candidate(ClaimedDependant dependant, List<PersonId> claiming) {

        public Candidate {
            requireNonNull(dependant);
            claiming = List.copyOf(claiming);
        }
    }

    PersonalTax.Provincial tax(Year year, InflationIndex inflation, Basis basis);

    /**
     * Only the provincial total tax ({@link PersonalTax.Provincial#total()}), skipping report-only lines and schedules
     * during inner optimization searches.
     */
    default Money taxTotal(Year year, InflationIndex inflation, Basis basis) {
        return tax(year, inflation, basis).total();
    }

    /**
     * Whether {@code income} can produce a non-zero {@link PersonalTax.Provincial#refundableCredits()} for any
     * pension-split amount; false lets the pension-split search skip constructing the full provincial return.
     */
    default boolean mayHaveRefundableCredits(TaxpayerIncome income) {
        return true;
    }

    /**
     * Where the province's tax's rate falls as the return's income rises, and where its tax switches on or off at a
     * level, on its own tables ({@link RateChange}); for the return's incomes before the household's claims (no
     * dependants counted, no partner's income read).
     *
     * @param federalRises where the federal regular tax's rate rises ({@link T1Return#regularRateRises}), for a rule
     *     that reads it
     */
    List<RateChange> rateFalls(
            Year year, InflationIndex inflation, TaxpayerIncome income, List<RateChange> federalRises);

    /**
     * How far the province's own programmes' lines move a return's tax as its income moves, beyond what every return's
     * lines move it ({@link PensionSplitSearch#RETURN_NOISE}, the province's tax lines once among them): its lines
     * counted again where a rule doubles them, and its credits' half-cents (docs/model/personal-tax.md, Pension split
     * stability).
     */
    WorkingMoney lineNoise();

    /**
     * What the province's own household claims add to a return's line noise beyond {@link #lineNoise} and
     * {@link PensionSplitSearch#CLAIM_NOISE} when the pension split is searched after the claims.
     */
    WorkingMoney claimLineNoise();

    /** Rounding noise and gift-rate bounds for this province's personal return in solver searches. */
    PersonalTaxCalculator.ProvincialSolverBounds solverBounds();

    /**
     * The greatest rate at which a dollar of a non-refundable credit amount (such as the spouse amount) moves this
     * province's tax, for the fallback's slope bound on a s. 20(12) piece with claims.
     */
    BigDecimal maxCreditSlopeRate(Year year, InflationIndex inflation);

    /**
     * The greatest rate at which a dollar of the partner's income moves this province's tax through a spouse credit
     * transfer, for the fallback's slope bound on a s. 20(12) piece with claims.
     */
    BigDecimal maxTransferSlopeRate(Year year, InflationIndex inflation);

    /**
     * The greatest rate at which a dollar of the family's adjusted income moves this province's tax through a credit
     * reading the partner's income, for the fallback's slope bound on a s. 20(12) piece with claims.
     */
    BigDecimal partnerIncomeSlopeRate(Year year, InflationIndex inflation);

    /** Whether a credit of this province's that reads the partner's income is positive at either end of a piece. */
    boolean partnerIncomeCreditActive(PersonalTax.Provincial low, PersonalTax.Provincial high);

    /**
     * Levels on both returns' lines where this province's tax stops being convex or jumps when the pension split is
     * searched after the household's claims, for the spouse in this province ({@code forGiver} the giver, else the
     * receiver).
     *
     * @param sameProvince whether both spouses file in this province, so symmetric couple-level jumps are added once
     */
    List<PensionSplitPieces.CoupleChange> coupleChanges(
            Year year,
            InflationIndex inflation,
            PensionSplitPieces.CoupleReturns atZero,
            PensionSplitPieces.CoupleReturns atMax,
            boolean forGiver,
            boolean sameProvince);

    /**
     * Whether any credit of this province's may read the partner's income on {@code income} at an adjusted income no
     * lower than {@code leastAdjustedIncome}.
     */
    boolean readsPartnerIncome(Year year, InflationIndex inflation, TaxpayerIncome income, Money leastAdjustedIncome);

    /**
     * Whether this province's per-dependant amounts (such as a tax reduction) may count {@code dependant} in {@code
     * year}.
     */
    boolean countsDependant(Year year, ClaimedDependant dependant);

    /**
     * What the province's return is worked on, the federal return's figures among them.
     *
     * @param income                  as claimed: the donations those the federal return claims
     * @param taxableIncome           not below 0
     * @param dividendTaxCredit       full provincial dividend tax credit on all dividends (regular and split)
     * @param foreignTaxPaid          the non-business-income tax paid less what ITA s. 20(11) and (12) deduct (T2209
     *     line 1)
     * @param federalForeignTaxAllowed what ITA s. 126(1) allows of it, claimed or not (T2209 line 3)
     * @param foreignIncome           ITA s. 126(1)(b)(i)'s qualifying income from the foreign country
     * @param foreignShareDeductions  what ITA s. 126(1)(b)(ii)(A)(III) deducts from the income the federal share is
     *     on (ss. 111(1)(b) and 110(1)(f)), which a province's share may take off its own income too
     * @param splitIncomeTax          gross provincial tax on split income (before splitDividendTaxCredit)
     * @param splitDividendTaxCredit  provincial dividend tax credit on split dividends
     * @param splitIncome             the split income deducted from net income (ITA s. 20(1)(ww)), grossed up
     * @param adjustedIncome          net income as if split income weren't deducted (ITA s. 20(1)(ww)): the age
     *     amount's income test, and credits on ITA s. 122.6's adjusted income
     * @param incomeBeforeChildCare   income as if nothing were deductible under ITA s. 20(1)(ww), 60(v.1), 60(w) or
     *     63, for a credit on child care expenses
     * @param federalSpecialForeignTaxCredit ITA s. 127.54(2)'s (T691 Part 4 line 11), which a province's foreign tax
     *     credit may read where the minimum tax applies
     * @param federalMinimumTax       T691 Part 5 line 11, which the province adds its share of
     * @param federalCarryoverApplied the federal minimum tax carryover applied (line 40427), which it credits its share
     *     of
     * @param federalMinimumTaxRate   ITA s. 127.51 A's rate, which a province's share may be worked from
     */
    @Builder(toBuilder = true)
    record Basis(
            TaxpayerIncome income,
            Money taxableIncome,
            Money netIncome,
            Money dividendTaxCredit,
            Money foreignTaxPaid,
            Money specialCreditForeignTaxes,
            Money federalForeignTaxAllowed,
            Money federalSpecialForeignTaxCredit,
            Money foreignIncome,
            Money foreignShareDeductions,
            Money splitIncomeTax,
            Money splitDividendTaxCredit,

            @FormLine(
                    form = Form.T1206,
                    line = "31",
                    name = "Total split income from line 4 (Part 3)",
                    precision = Precision.CENTS)
            Money splitIncome,

            Money adjustedIncome,
            Money incomeBeforeChildCare,
            Money federalMinimumTax,
            Money federalCarryoverApplied,
            Rate federalMinimumTaxRate,
            Schedule2.@Nullable ProvincialLines provincialSchedule2) {

        public Basis {
            requireNonNull(income);
            requireNonNull(taxableIncome);
            requireNonNull(netIncome);
            requireNonNull(dividendTaxCredit);
            requireNonNull(foreignTaxPaid);
            requireNonNull(specialCreditForeignTaxes);
            requireNonNull(federalForeignTaxAllowed);
            requireNonNull(federalSpecialForeignTaxCredit);
            requireNonNull(foreignIncome);
            requireNonNull(foreignShareDeductions);
            requireNonNull(splitIncomeTax);
            requireNonNull(splitDividendTaxCredit);
            requireNonNull(splitIncome);
            requireNonNull(adjustedIncome);
            requireNonNull(incomeBeforeChildCare);
            requireNonNull(federalMinimumTax);
            requireNonNull(federalCarryoverApplied);
            requireNonNull(federalMinimumTaxRate);
        }
    }
}
