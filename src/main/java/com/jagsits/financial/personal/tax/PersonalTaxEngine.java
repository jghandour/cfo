package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The engine behind {@link PersonalTaxCalculator}, for the hot paths (the projection's households, the optimizer's
 * searches). The year's values other rules use are {@link PersonalTaxRules}.
 */
public interface PersonalTaxEngine {

    /**
     * The return as the Acts give it, each amount one figure from the unrounded ones before it; its marginal rate.
     */
    PersonalTax tax(Year year, TaxpayerIncome income, InflationIndex inflation);

    /**
     * A trust's return, each election the income leaves out chosen by the policy it names ({@link EstateIncome#policy}),
     * then the return given them all (docs/model/estate-tax.md).
     */
    GraduatedRateEstateTax graduatedRateEstate(Year year, EstateIncome income, InflationIndex inflation);

    /** A trust's return with every election given ({@link EstateIncome#ELECTIONS}): nothing chosen. */
    GraduatedRateEstateTax graduatedRateEstate(Year year, Elected<EstateIncome> income, InflationIndex inflation);

    TablesUsed tablesUsed(Year year);

    /**
     * Rounding noise and step bounds for {@code province}'s trust return in solver searches (each bound rounded up to
     * the cent).
     */
    ProvincialTrustSolverBounds trustSolverBounds(Province province);

    /**
     * Per-province rounding noise and step bounds for trust returns in solver searches.
     *
     * @param gains             provincial lines moved by the trust's capital gains
     * @param dividends         provincial lines moved by the trust's taxable dividends
     * @param gifts             provincial donation credit lines on the trust return
     * @param giftRoundingStep  widest flat cent-rounding step on a graduated rate estate's provincial non-refundable
     *     donation credit while its tax is positive
     */
    @Builder(toBuilder = true)
    record ProvincialTrustSolverBounds(Money gains, Money dividends, Money gifts, Money giftRoundingStep) {

        public static final ProvincialTrustSolverBounds ZERO = ProvincialTrustSolverBounds.builder()
                .gains(Money.ZERO)
                .dividends(Money.ZERO)
                .gifts(Money.ZERO)
                .giftRoundingStep(Money.ZERO)
                .build();

        public ProvincialTrustSolverBounds {
            requireNonNull(gains);
            requireNonNull(dividends);
            requireNonNull(gifts);
            requireNonNull(giftRoundingStep);
        }
    }

    /**
     * Whether it chooses the elections a return leaves out (the electing engine), or files each as given and refuses
     * one left out ({@link ElectionNotGiven}, the pure engine).
     */
    boolean choosesElections();

    /**
     * The household's returns for {@code year}, with each return's marginal rate.
     */
    default Map<PersonId, PersonalTax> household(HouseholdYear year) {
        return withMarginalRates(year.year(), householdReturns(year), year.inflation());
    }

    /**
     * The household's returns for {@code year}, without each return's marginal rate (running s. 63's two passes where
     * {@link HouseholdYear#childCare} has expenses and using {@link HouseholdYear#asElected} where a split was already
     * elected).
     *
     * @throws IllegalArgumentException from the pure engine, where an election the household can make is left out
     */
    Household householdReturns(HouseholdYear year);

    /**
     * The household's returns as {@code year} gives its elections, without each return's marginal rate, and each pass's
     * year with its elections as filed: the calculator's, which reports the elections chosen and can give them back.
     *
     * @param withoutChildCare child care's first pass's elections, for the pure engine; null, elected or unused
     * @throws IllegalArgumentException from the pure engine, where an election the household can make is left out
     */
    DefaultPersonalTaxEngine.FiledYear householdReturns(FilingYear year, @Nullable FilingYear withoutChildCare);

    /**
     * A household's year as {@link #householdReturns(HouseholdYear)} takes it.
     *
     * @param policy    the policy choosing any election the incomes leave out
     * @param asElected the couple's pension split already elected (T1032), for "as though" returns; null, chosen by
     *     {@code policy}
     * @param childCare the year's child care expenses (s. 63), whose two passes run inside the engine; null, none
     */
    @Builder(toBuilder = true)
    record HouseholdYear(
            Year year,
            Map<PersonId, TaxpayerIncome> incomes,
            PersonalTaxPolicy policy,
            @Nullable ElectedSplit asElected,
            boolean couple,
            Money donations,
            List<ClaimedDependant> dependants,
            @Nullable ChildCare childCare,
            InflationIndex inflation) {

        public static HouseholdYearBuilder builder() {
            return new HouseholdYearBuilder()
                    .policy(PersonalTaxPolicy.DEFAULT)
                    .donations(Money.ZERO)
                    .dependants(List.of());
        }

        public HouseholdYear {
            requireNonNull(year);
            incomes = unmodifiableMap(new LinkedHashMap<>(incomes));
            requireNonNull(policy);
            requireNonNull(donations);
            dependants = List.copyOf(dependants);
            requireNonNull(inflation);
        }
    }

    /**
     * Of {@code incomes}, each one's maximum split-pension amount (T1032 line 21), as their returns work it: only those
     * with pension income to split.
     */
    Map<PersonId, Money> maximumSplitPensionAmounts(
            Year year, Map<PersonId, TaxpayerIncome> incomes, InflationIndex inflation);

    /** The pension income {@code fromId} elected to split to the spouse (T1032). */
    @Builder(toBuilder = true)
    record ElectedSplit(PersonId fromId, Money amount) {
        public ElectedSplit {
            requireNonNull(fromId);
            requireNonNull(amount);
        }
    }

    Map<PersonId, PersonalTax> withMarginalRates(Year year, Household household, InflationIndex inflation);

    /**
     * Who paid the year's child care expenses (s. 63(1)), and what s. 63(2) and (2.1) read where the two are each
     * other's supporting person (s. 63(3)).
     *
     * @param payments            each one's child care payments by eligible child (T778 Part A, ITA s. 63(1)(b))
     * @param supportingPersons   the two are each other's supporting person
     * @param electedHigherIncome of supporting persons with equal incomes, the one the two elect the higher (s.
     *     63(2.1)); none, neither deducts
     * @param weeks               each one's weeks the other couldn't care for the children (s. 63(2) C(i))
     */
    @Builder(toBuilder = true)
    record ChildCare(
            Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> payments,
            boolean supportingPersons,
            @Nullable PersonId electedHigherIncome,
            Map<PersonId, Integer> weeks) {

        public ChildCare {
            var copied = new LinkedHashMap<PersonId, List<PersonalTaxRequest.ChildCarePayment>>();
            payments.forEach((k, v) -> copied.put(k, List.copyOf(v)));
            payments = unmodifiableMap(copied);
            weeks = unmodifiableMap(new LinkedHashMap<>(weeks));
        }

        public boolean hasPayments() {
            for (var list : payments.values()) {
                for (var cp : list) {
                    if (cp.getAmount().isPositive()) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /**
     * Next year's instalment reminder from a year's return and what the return doesn't hold: its tax deducted (line
     * 43700), the year before's net tax owing and the individual's death ({@code LocalDate.MAX}: none). The return's
     * total payable and instalment base are taken to the cent, a rights or things return's tax with them
     * (docs/model/personal-tax.md, Rounding).
     */
    InstalmentReminder instalmentReminder(
            Year year, PersonalTax tax, Money incomeTaxDeducted, Money netTaxOwingLastYear, LocalDate dateOfDeath);

    /** Next year's instalment reminder from a year's figures as its notice gives them (a plan's opening). */
    InstalmentReminder instalmentReminder(Year year, InstalmentReminder.Facts facts);

    /**
     * Of the pools carried into {@code year} ({@code donations}, each person's {@code ownDonations} and
     * {@code minimumTax}, by the year each amount arose), what the year may claim, and what had expired before it: a
     * gift of more than five years before (s. 118.1(1) "total charitable gifts"), minimum tax of more than seven (s.
     * 120.2(1)(a)).
     */
    CarriedForward carriedIn(
            Year year,
            Map<Year, Money> donations,
            Map<PersonId, Map<Year, Money>> ownDonations,
            Map<PersonId, Map<Year, Money>> minimumTax);

    /**
     * Opening pools, current-year gifts, and loss carrybacks for {@link PersonalTaxEngine#carriedForward}.
     */
    @Builder(toBuilder = true)
    record CarryForwardInputs(
            @ByCalendarYear("individual charitable donation carry-forward pools are tracked by T1 calendar year")
            Map<Year, Money> donations,

            Money donated,
            Map<PersonId, Map<Year, Money>> ownDonations,
            Map<PersonId, Money> ownDonated,
            Map<PersonId, Map<Year, Money>> minimumTax,
            Map<PersonId, T1ALossCarryback> carrybacks) {

        public static CarryForwardInputsBuilder builder() {
            return new CarryForwardInputsBuilder()
                    .donations(Map.of())
                    .donated(Money.ZERO)
                    .ownDonations(Map.of())
                    .ownDonated(Map.of())
                    .minimumTax(Map.of())
                    .carrybacks(Map.of());
        }

        public CarryForwardInputs {
            donations = Maps.copyOf(donations);
            requireNonNull(donated);
            if (ownDonations.isEmpty()) {
                ownDonations = Map.of();
            } else {
                var ownCopy = new LinkedHashMap<PersonId, Map<Year, Money>>(ownDonations.size());
                ownDonations.forEach((k, v) -> ownCopy.put(k, Maps.copyOf(v)));
                ownDonations = unmodifiableMap(ownCopy);
            }
            ownDonated = Maps.copyOf(ownDonated);
            if (minimumTax.isEmpty()) {
                minimumTax = Map.of();
            } else {
                var minCopy = new LinkedHashMap<PersonId, Map<Year, Money>>(minimumTax.size());
                minimumTax.forEach((k, v) -> minCopy.put(k, Maps.copyOf(v)));
                minimumTax = unmodifiableMap(minCopy);
            }
            carrybacks = Maps.copyOf(carrybacks);
        }
    }

    /**
     * What the year's returns carry into the next from the pools they opened with ({@code inputs}), with the gifts
     * donated to the household's pool in the year, each one's own gifts and each person's minimum tax of the year (s.
     * 120.2(1)), once what the returns claimed and recovered is taken, oldest first: each return's gifts claimed come
     * from the oldest of those it claimed (s. 118.1(2.1)), a year's own gifts before the pool's (docs/model/
     * personal-tax.md, Conventions). Each one's losses close less what their T1A carries back, each line granted within
     * what the lines before it leave of the year's loss.
     */
    CarriedForward carriedForward(Year year, CarryForwardInputs inputs, Household household);

    /**
     * A household's returns.
     *
     * @param taxes      each person's return, its marginal rate empty
     * @param claimed    each person's income as their return claims it (the split, the credits chosen)
     * @param dependants the household's claimed dependants
     */
    @Builder(toBuilder = true)
    record Household(
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, TaxpayerIncome> claimed,
            List<ClaimedDependant> dependants) {

        public Household {
            taxes = unmodifiableMap(new LinkedHashMap<>(taxes));
            claimed = unmodifiableMap(new LinkedHashMap<>(claimed));
            dependants = dependants == null ? List.of() : List.copyOf(dependants);
        }

        public static HouseholdBuilder builder() {
            return new HouseholdBuilder().dependants(List.of());
        }
    }

    /**
     * The T3 return: taxable income at the individuals' graduated rates or the top rate (federal Schedule 11, the
     * province's T3 form), less each one's dividend tax credit (not below 0), with what the province adds. A trust has
     * no personal credits or what only individuals pay or get.
     *
     * @param minimumTax                  Schedule 12, every trust's: a graduated rate estate pays no minimum tax (s.
     *     127.55(f)(i)) but deducts its carryover down to its minimum amount and carries over its additional taxes (s.
     *     120.2)
     * @param incomeShareOfPayouts        the one share of every payout but s. 75(2)'s at which the return pays out its
     *     income (s. 104(6)(b) A, s. 104(13)(a)), 1 where the payouts are within it: the part of a payout on no slip
     *     (one weighed before it is allocated, what the trust keeps, a loss), each slip's own part its {@link
     *     EstateT3Slip.IncomePayable}
     * @param actualDividends             with the gross-up only at line 31, as the return adds it
     * @param incomeDesignated            paid out but taxed in the estate (s. 104(13.1), (13.2)), against its losses
     * @param incomeAllocations           paid or made payable to beneficiaries (taxable capital gains, actual dividends
     *     and other income), less incomeDesignated, off the estate's income
     * @param netCapitalLoss              the year's, the allowable part: carried forward, or to the deceased's final
     *     return (s. 164(6))
     * @param nonCapitalLossDeduction     claimed after the net capital losses, which only gains can take
     * @param nonCapitalLosses            at the year's end, one balance a loss year (by its last day), the year's own
     *     among them; none of a loss expired
     * @param donationsClaimed            what federal tax can use of the gifts, up to 75% of net income (Schedule 11A),
     *     all on the estate's T3 (a graduated rate estate's going to the deceased's last two returns isn't modelled)
     * @param elections                   each election the income left out, as chosen, with the policy that chose it
     */
    @Builder(toBuilder = true)
    record GraduatedRateEstateTax(
            @JsonIgnore TablesUsed tables,
            @Planner @JsonIgnore Rate incomeShareOfPayouts,

            @FormLine(form = Form.T3, line = "1", name = "Taxable capital gains", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "1220",
                    name = "Total taxable capital gains (or net capital losses)",
                    precision = Precision.CENTS)
            Money taxableCapitalGains,

            @FormLine(form = Form.T3, line = "3", name = "Actual amount of dividends", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_8,
                    line = "3",
                    name = "Total of the actual amount of dividends from taxable Canadian corporations",
                    precision = Precision.CENTS)
            Money actualDividends,

            @FormLine(form = Form.T3, line = "4", name = "Foreign investment income", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_8,
                    line = "6",
                    name = "Total foreign investment income",
                    precision = Precision.CENTS)
            Money foreignInvestmentIncome,

            @FormLine(form = Form.T3, line = "5", name = "Other investment income", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_8,
                    line = "12",
                    name = "Total other investment income",
                    precision = Precision.CENTS)
            Money otherInvestmentIncome,

            @FormLine(form = Form.T3, line = "12", name = "Other income", precision = Precision.CENTS)
            Money otherIncome,

            @FormLine(form = Form.T3, line = "13", name = "Total income", precision = Precision.CENTS)
            @FormLine(form = Form.T3, line = "14", name = "Total income", precision = Precision.CENTS)
            Money totalIncome,

            @Statute(act = Act.INCOME_TAX_ACT, section = "20(11)", name = "Foreign tax deduction")
            Money foreignTaxDeduction,

            @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
            Money foreignNonBusinessIncomeTaxDeducted,

            @FormLine(
                    form = Form.T3,
                    line = "15",
                    name = "Carrying charges and interest expenses",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_8,
                    line = "17",
                    name = "Total carrying charges and interest expenses",
                    precision = Precision.CENTS)
            Money carryingCharges,

            @FormLine(
                    form = Form.T3,
                    line = "28",
                    name = "Amounts designated under subsections 104(13.1) and (13.2)",
                    precision = Precision.CENTS)
            Money incomeDesignated,

            @FormLine(
                    form = Form.T3,
                    line = "29",
                    name = "Total deductible income allocations",
                    precision = Precision.CENTS)
            Money incomeAllocations,

            @FormLine(form = Form.T3, line = "31", name = "Gross-up of dividends", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_8,
                    line = "32",
                    name = "Total gross-up amount of dividends retained or not designated by the trust",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_12,
                    line = "23",
                    name = "Total gross-up amount of dividends kept by the trust",
                    precision = Precision.CENTS)
            Money dividendGrossUp,

            @FormLine(form = Form.T3, line = "32", name = "Net income", precision = Precision.CENTS)
            @FormLine(form = Form.T3, line = "33", name = "Net income", precision = Precision.CENTS)
            Money netIncome,

            @FormLine(
                    form = Form.T3,
                    line = "34",
                    name = "Non-capital losses of other years",
                    precision = Precision.CENTS)
            Money nonCapitalLossDeduction,

            @FormLine(
                    form = Form.T3,
                    line = "35",
                    name = "Net capital losses of other years",
                    precision = Precision.CENTS)
            Money netCapitalLossDeduction,

            @FormLine(form = Form.T3, line = "45", name = "Taxable income", precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_11,
                    line = "1",
                    name = "Trust's taxable income",
                    precision = Precision.CENTS)
            Money taxableIncome,

            @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"net capital loss\"", name = "Net capital loss")
            Money netCapitalLoss,

            @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
            Map<LocalDate, Money> netCapitalLosses,

            @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
            Map<LocalDate, Money> nonCapitalLosses,

            @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
            Money donationsClaimed,

            @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
            Money donationsCarriedForward,

            @FormLine(
                    form = Form.T3_SCHEDULE_11,
                    line = "11080",
                    name = "Federal tax on taxable income",
                    precision = Precision.CENTS)
            Money federalTaxOnTaxableIncome,

            @FormLine(
                    form = Form.T3_SCHEDULE_11,
                    line = "11110",
                    name = "Federal dividend tax credit",
                    precision = Precision.CENTS)
            Money federalDividendTaxCredit,

            @FormLine(
                    form = Form.T3_SCHEDULE_11,
                    line = "17",
                    name = "Federal donation and gift credit",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T3_SCHEDULE_11A,
                    line = "11120",
                    name = "Donations and gifts tax credit",
                    precision = Precision.CENTS)
            Money federalDonationCredit,

            @FormLine(
                    form = Form.T3_SCHEDULE_11,
                    line = "11180",
                    name = "Federal foreign tax credit",
                    precision = Precision.CENTS)
            Money federalForeignTaxCredit,

            @FormLine(form = Form.T3, line = "47", name = "Federal tax", precision = Precision.CENTS)
            Money federalTax,

            T3Schedule12 minimumTax,
            ProvincialEstateTax provincial,

            @JsonIgnore @StatuteByJurisdiction(by = ProvincialTrustTax.class, method = "instalmentBase")
            Money provincialInstalmentBase,

            List<EstateT3Slip> slips,
            List<ElectionMade> elections,
            @JsonIgnore List<Warning> warnings)
            implements Deflatable<GraduatedRateEstateTax> {

        /** The warning's code where non-capital losses expire unused (s. 111(1)(a)), its amount what expired. */
        public static final String NON_CAPITAL_LOSSES_EXPIRED = "T3_NON_CAPITAL_LOSSES_EXPIRED";

        public GraduatedRateEstateTax {
            requireNonNull(tables);
            requireNonNull(incomeShareOfPayouts);
            requireNonNull(taxableCapitalGains);
            requireNonNull(actualDividends);
            requireNonNull(foreignInvestmentIncome);
            requireNonNull(otherInvestmentIncome);
            requireNonNull(otherIncome);
            requireNonNull(foreignTaxDeduction);
            requireNonNull(foreignNonBusinessIncomeTaxDeducted);
            requireNonNull(carryingCharges);
            requireNonNull(totalIncome);
            requireNonNull(incomeDesignated);
            requireNonNull(incomeAllocations);
            requireNonNull(dividendGrossUp);
            requireNonNull(netIncome);
            requireNonNull(nonCapitalLossDeduction);
            requireNonNull(netCapitalLossDeduction);
            requireNonNull(taxableIncome);
            requireNonNull(netCapitalLoss);
            netCapitalLosses = unmodifiableMap(new LinkedHashMap<>(netCapitalLosses));
            nonCapitalLosses = unmodifiableMap(new LinkedHashMap<>(nonCapitalLosses));
            requireNonNull(donationsClaimed);
            requireNonNull(donationsCarriedForward);
            requireNonNull(federalTaxOnTaxableIncome);
            requireNonNull(federalDividendTaxCredit);
            requireNonNull(federalDonationCredit);
            requireNonNull(federalForeignTaxCredit);
            requireNonNull(federalTax);
            requireNonNull(minimumTax);
            requireNonNull(provincial);
            requireNonNull(provincialInstalmentBase);
            slips = List.copyOf(slips);
            elections = List.copyOf(elections);
            warnings = List.copyOf(warnings);
        }

        @Override
        public GraduatedRateEstateTax deflate(Factor inflationFactor) {
            return toBuilder()
                    .taxableCapitalGains(taxableCapitalGains.deflate(inflationFactor))
                    .actualDividends(actualDividends.deflate(inflationFactor))
                    .foreignInvestmentIncome(foreignInvestmentIncome.deflate(inflationFactor))
                    .otherInvestmentIncome(otherInvestmentIncome.deflate(inflationFactor))
                    .otherIncome(otherIncome.deflate(inflationFactor))
                    .totalIncome(totalIncome.deflate(inflationFactor))
                    .foreignTaxDeduction(foreignTaxDeduction.deflate(inflationFactor))
                    .foreignNonBusinessIncomeTaxDeducted(foreignNonBusinessIncomeTaxDeducted.deflate(inflationFactor))
                    .carryingCharges(carryingCharges.deflate(inflationFactor))
                    .incomeDesignated(incomeDesignated.deflate(inflationFactor))
                    .incomeAllocations(incomeAllocations.deflate(inflationFactor))
                    .dividendGrossUp(dividendGrossUp.deflate(inflationFactor))
                    .netIncome(netIncome.deflate(inflationFactor))
                    .nonCapitalLossDeduction(nonCapitalLossDeduction.deflate(inflationFactor))
                    .netCapitalLossDeduction(netCapitalLossDeduction.deflate(inflationFactor))
                    .taxableIncome(taxableIncome.deflate(inflationFactor))
                    .netCapitalLoss(netCapitalLoss.deflate(inflationFactor))
                    .netCapitalLosses(Deflatable.deflateEach(netCapitalLosses, inflationFactor))
                    .nonCapitalLosses(Deflatable.deflateEach(nonCapitalLosses, inflationFactor))
                    .donationsClaimed(donationsClaimed.deflate(inflationFactor))
                    .donationsCarriedForward(donationsCarriedForward.deflate(inflationFactor))
                    .federalTaxOnTaxableIncome(federalTaxOnTaxableIncome.deflate(inflationFactor))
                    .federalDividendTaxCredit(federalDividendTaxCredit.deflate(inflationFactor))
                    .federalDonationCredit(federalDonationCredit.deflate(inflationFactor))
                    .federalForeignTaxCredit(federalForeignTaxCredit.deflate(inflationFactor))
                    .federalTax(federalTax.deflate(inflationFactor))
                    .minimumTax(minimumTax.deflate(inflationFactor))
                    .provincial(provincial.deflate(inflationFactor))
                    .provincialInstalmentBase(provincialInstalmentBase.deflate(inflationFactor))
                    .slips(slips.stream()
                            .map(slip -> slip.deflate(inflationFactor))
                            .toList())
                    .elections(elections.stream()
                            .map(election -> election.deflate(inflationFactor))
                            .toList())
                    .build();
        }

        /** The foreign tax deducted from income (s. 20(11), (12)): T4013 has both claimed on this line. */
        @JsonProperty
        @FormLine(form = Form.T3, line = "20", name = "Other deductions from total income", precision = Precision.CENTS)
        public Money otherDeductionsFromTotalIncome() {
            return foreignTaxDeduction.plus(foreignNonBusinessIncomeTaxDeducted);
        }

        @JsonProperty
        @FormLine(form = Form.T3, line = "21", name = "Deductions from total income", precision = Precision.CENTS)
        public Money deductionsFromTotalIncome() {
            return carryingCharges.plus(otherDeductionsFromTotalIncome());
        }

        /** Line 22, and line 26 with it: the trust's taxable benefits to a beneficiary (lines 23 to 25) are none. */
        @JsonProperty
        @FormLine(form = Form.T3, line = "22", name = "Total income less deductions", precision = Precision.CENTS)
        @FormLine(form = Form.T3, line = "26", name = "Income before allocations", precision = Precision.CENTS)
        public Money incomeBeforeAllocations() {
            return totalIncome.minus(deductionsFromTotalIncome());
        }

        @JsonProperty
        @FormLine(
                form = Form.T3,
                line = "27",
                name = "Amounts paid or payable to beneficiaries",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "928",
                name = "Total income allocations and designations to beneficiaries",
                precision = Precision.CENTS)
        public Money amountsPaidOrPayable() {
            return incomeAllocations.plus(incomeDesignated);
        }

        /**
         * Line 26 minus line 29 as the form has it, below nil where the deductions pass the income: line 32, the
         * trust's income, is then nil (s. 3), not lines 30 plus 31.
         */
        @JsonProperty
        @FormLine(form = Form.T3, line = "30", name = "Income after allocations", precision = Precision.CENTS)
        public Money incomeAfterAllocations() {
            return incomeBeforeAllocations().minus(incomeAllocations);
        }

        @JsonProperty
        @FormLine(form = Form.T3, line = "44", name = "Deductions from net income", precision = Precision.CENTS)
        public Money deductionsFromNetIncome() {
            return nonCapitalLossDeduction.plus(netCapitalLossDeduction);
        }

        @JsonProperty
        @FormLine(form = Form.T3, line = "50", name = "Total tax payable", precision = Precision.CENTS)
        public Money totalTax() {
            return federalTax.plus(provincial.tax());
        }

        @JsonIgnore
        @FormLine(form = Form.T3_SCHEDULE_11, line = "11150", name = "Basic federal tax", precision = Precision.CENTS)
        public Money basicFederalTax() {
            return federalTaxOnTaxableIncome
                    .minus(federalDonationCredit)
                    .minus(federalDividendTaxCredit)
                    .atLeastZero()
                    .minus(minimumTax.carryoverApplied())
                    .atLeastZero();
        }

        @JsonIgnore
        @FormLine(form = Form.T3_SCHEDULE_11, line = "35", name = "Federal tax payable", precision = Precision.CENTS)
        public Money regularFederalTax() {
            return basicFederalTax().minus(federalForeignTaxCredit).atLeastZero();
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "65",
                name = "Amount by which minimum amount is more than regular federal tax payable",
                precision = Precision.CENTS)
        public Money minimumTaxExcess() {
            return federalTax.minus(regularFederalTax()).atLeastZero();
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12420",
                name = "Basic federal tax for the year",
                precision = Precision.CENTS)
        public Money basicFederalTaxForTheYear() {
            return basicFederalTax().max(minimumTax.minimumAmount());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9231",
                name = "Actual amount of dividends other than eligible dividends (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "923",
                name = "Actual amount of dividends other than eligible dividends (total)",
                precision = Precision.CENTS)
        public Money schedule9NonEligibleDividends() {
            return Money.sum(
                    slips.stream().map(EstateT3Slip::nonEligibleDividends).toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9251",
                name = "Foreign non-business income (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "925",
                name = "Foreign non-business income (total)",
                precision = Precision.CENTS)
        public Money schedule9ForeignNonBusinessIncome() {
            return Money.sum(slips.stream().map(EstateT3Slip::foreignIncome).toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9261",
                name = "Other income (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(form = Form.T3_SCHEDULE_9, line = "926", name = "Other income (total)", precision = Precision.CENTS)
        public Money schedule9OtherIncome() {
            return Money.sum(slips.stream().map(EstateT3Slip::otherIncome).toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9491",
                name = "Actual amount of eligible dividends (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "949",
                name = "Actual amount of eligible dividends (total)",
                precision = Precision.CENTS)
        public Money schedule9EligibleDividends() {
            return Money.sum(slips.stream().map(EstateT3Slip::eligibleDividends).toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9321",
                name = "Taxable amount of dividends other than eligible dividends (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "932",
                name = "Taxable amount of dividends other than eligible dividends (total)",
                precision = Precision.CENTS)
        public Money schedule9TaxableNonEligibleDividends() {
            return Money.sum(slips.stream()
                    .map(EstateT3Slip::taxableNonEligibleDividends)
                    .toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9341",
                name = "Foreign non-business income tax paid (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "934",
                name = "Foreign non-business income tax paid (total)",
                precision = Precision.CENTS)
        public Money schedule9ForeignNonBusinessIncomeTaxPaid() {
            return Money.sum(slips.stream().map(EstateT3Slip::foreignTaxPaid).toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9391",
                name = "Dividend tax credit for dividends other than eligible dividends (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "939",
                name = "Dividend tax credit for dividends other than eligible dividends (total)",
                precision = Precision.CENTS)
        public Money schedule9NonEligibleDividendTaxCredit() {
            return Money.sum(slips.stream()
                    .map(EstateT3Slip::nonEligibleDividendTaxCredit)
                    .toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9501",
                name = "Taxable amount of eligible dividends (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "950",
                name = "Taxable amount of eligible dividends (total)",
                precision = Precision.CENTS)
        public Money schedule9TaxableEligibleDividends() {
            return Money.sum(
                    slips.stream().map(EstateT3Slip::taxableEligibleDividends).toList());
        }

        @JsonIgnore
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "9511",
                name = "Dividend tax credit for eligible dividends (resident beneficiaries)",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T3_SCHEDULE_9,
                line = "951",
                name = "Dividend tax credit for eligible dividends (total)",
                precision = Precision.CENTS)
        public Money schedule9EligibleDividendTaxCredit() {
            return Money.sum(
                    slips.stream().map(EstateT3Slip::eligibleDividendTaxCredit).toList());
        }

        /**
         * The year's instalment bases, one a tax, as a trust is an individual (s. 104(2)): Part I's (Reg. 5300: line
         * 47, nothing deemed paid under s. 120(2) outside Quebec) and the province's under its own rule.
         */
        @JsonIgnore
        public InstalmentBases instalmentBases() {
            return InstalmentBases.builder()
                    .partI(federalTax)
                    .provincial(provincialInstalmentBase)
                    .build();
        }

        /**
         * The part of one of an allocation's payouts of a kind that is of the trust's income (s. 104(6)(b) A, s.
         * 104(13)(a)), where the slip's part of the kind ({@link EstateT3Slip.IncomePayable}) is less than its payouts:
         * the slip's part of the payouts through this one less its part of those before it, each pro rata to the
         * payouts and written down to the cent, so the payouts' parts add up to the slip's (docs/model/estate-tax.md,
         * Conventions).
         *
         * @param part    the slip's part of the kind
         * @param payouts the allocation's payouts of the kind, its request's figure
         * @param before  the allocation's payouts of the kind before this one, in its order (TrustYears: the
         *     corporations' dividends' payouts in the year, then the investments' at its end)
         */
        public static Money partOfIncome(Money part, Money payouts, Money before, Money paid) {
            if (part.compareTo(payouts) == 0) {
                return paid;
            }
            return partOfPayouts(part, payouts, before.plus(paid)).minus(partOfPayouts(part, payouts, before));
        }

        /**
         * The part of a payout on no slip that is of the trust's income, at the T3's {@link #incomeShareOfPayouts}:
         * the part of the payouts of its kind through this one less the part of those before it, each written down to
         * the cent ({@link #ofIncome}).
         *
         * @param before the payouts of the kind before this one, in their order
         */
        public static Money partOfIncome(Rate share, Money before, Money paid) {
            if (share.compareTo(Rate.ONE) == 0) {
                return paid;
            }
            return ofIncome(share, before.plus(paid)).minus(ofIncome(share, before));
        }

        private static Money partOfPayouts(Money part, Money payouts, Money through) {
            return through.compareTo(payouts) >= 0
                    ? part
                    : through.proRata(part, payouts).toMoney(Precision.CENTS, RoundingMode.DOWN);
        }

        /**
         * The part of payouts that is of the trust's income, at the cent as the return and slip write it: down, since
         * only "the part of its income" that became payable is (s. 104(6)(b) A), so no allocation's part, nor line 27's
         * total of them, passes the income; what's left past it is a payment of capital.
         */
        static Money ofIncome(Rate share, Money paid) {
            return paid.times(share).toMoney(Precision.CENTS, RoundingMode.DOWN);
        }

        /** Box 25 of the recipient's slips of what s. 75(2) makes theirs: their foreign income, its tax off. */
        public Money deemedForeignIncome(RecipientId recipient) {
            return Money.sum(slips.stream()
                    .filter(slip -> slip.deemedIncomeOfThePerson() && recipient.equals(slip.recipientId()))
                    .map(EstateT3Slip::foreignIncome)
                    .toList());
        }
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    interface ProvincialEstateTax extends Deflatable<ProvincialEstateTax> {

        /**
         * T3 line 48.
         */
        @JsonProperty
        Money tax();
    }
}
