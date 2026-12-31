package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesByProvince;
import com.jagsits.financial.common.solver.Convergence;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A person's return, the T1 and the province's form, each step its form's class: total and net income
 * ({@link T1NetIncome}), taxable income ({@link T1TaxableIncome}), the tax on split income ({@link T1206}), federal tax
 * ({@link Schedule1}, with {@link T691}'s minimum amount), the s. 20(12) deduction search
 * ({@link T1ForeignTaxDeduction}), and the province's ({@link ProvincialTax}).
 */
@RequiredArgsConstructor
final class T1Return {

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final ByProvince<ProvincialTax> provinces;
    private final TablesByProvince returnTables = new TablesByProvince();
    private final T1ForeignTaxDeduction foreignTax = new T1ForeignTaxDeduction(this);

    /**
     * Tax with extra ordinary income added (for the marginal rate); marginalRate is left empty. The s. 20(12) deduction
     * is the return's claim.
     *
     * @throws IllegalArgumentException where a return paying foreign non-business-income tax leaves its deduction out:
     *     {@link #creditFirst}, the electing engine's rule, chooses it
     */
    PersonalTax tax(Year year, TaxpayerIncome income, Money extra, InflationIndex inflation) {
        var given = income.elections().foreignTaxDeduction();
        var federal = federalTables.forYear(year, inflation);
        if (given != null) {
            return tax(year, income, extra, inflation, federal, given);
        }
        if (income.lines().foreignNonBusinessTaxPaid().isPositive()) {
            throw new ElectionNotGiven(ElectingPersonalTaxEngine.FOREIGN_TAX_DEDUCTION.formLine());
        }
        return tax(year, income, extra, inflation, federal, Money.ZERO);
    }

    /**
     * {@link PersonalTaxPolicy.ForeignTaxDeduction#CREDIT_FIRST}, the electing engine's rule: see
     * {@link T1ForeignTaxDeduction#creditFirst}.
     */
    PersonalTax creditFirst(Year year, TaxpayerIncome income, Money extra, InflationIndex inflation) {
        return foreignTax.creditFirst(year, income, extra, inflation, federalTables.forYear(year, inflation));
    }

    PersonalTax tax(
            Year year,
            TaxpayerIncome income,
            Money extra,
            InflationIndex inflation,
            TaxTables.Federal federal,
            Money foreignTaxDeducted) {
        Money creditable = T1NetIncome.creditableForeignTax(federal, income);
        return withRoom(year, income, extra, inflation, foreignTaxDeducted, creditable.minus(foreignTaxDeducted));
    }

    /** Lightweight tax total for inner pension-split search trials where no report lines are read. */
    @Builder(toBuilder = true)
    record TaxTotal(Money totalTax, boolean minimumTaxApplies) {

        TaxTotal {
            requireNonNull(totalTax);
        }

        static TaxTotal of(PersonalTax tax) {
            return TaxTotal.builder()
                    .totalTax(tax.totalTax())
                    .minimumTaxApplies(T1Return.minimumTaxApplies(tax))
                    .build();
        }
    }

    /**
     * Only {@link PersonalTax#totalTax()} and {@link #minimumTaxApplies(PersonalTax)} for a return with no foreign
     * non-business-income tax paid, skipping report-only lines and schedules during inner optimization searches.
     */
    TaxTotal taxTotal(Year year, TaxpayerIncome income, InflationIndex inflation) {
        var federal = federalTables.forYear(year, inflation);
        var provincial = provinces.get(income.province());
        Money nonBusinessIncomeTax = T1NetIncome.usSocialSecurityForeignTax(federal, income);
        var net = T1NetIncome.of(year, federal, income, Money.ZERO, Money.ZERO);
        var taxable = T1TaxableIncome.of(year, federal, income, net);
        var split = T1206.of(year, inflation, federal, provincial, net);
        var slips = net.slips();
        Money fedDtc = line40425(year, federal, income, slips);
        Money regularFedDtc = fedDtc.minus(split.federalDividendTaxCredit()).atLeastZero();
        var walk = federalWalk(income, net, taxable, split, nonBusinessIncomeTax, regularFedDtc);
        var credits = Schedule1.credits(year, federal, walk, split.federal());
        var claimed = income.withClaims(income.claims().withDonations(credits.donations()));
        var minimum = T691.of(federal, claimed, net, taxable, credits);
        var federalTax = Schedule1.tax(federal, net, walk, credits, split, minimum);
        Money provincialTotal = provincial.taxTotal(
                year,
                inflation,
                provincialBasis(claimed, net, taxable, split, federalTax)
                        .dividendTaxCredit(provincialDividendCredit(year, inflation, federal, provincial, claimed, net))
                        .federalMinimumTaxRate(federal.getMinimumTax().getTaxRate())
                        .build());
        Money federalTaxAfterCredits =
                federalTax.federal().plus(split.federal()).minus(federalTax.splitIncomeDisabilityCredit());
        Money totalTax = federalTaxAfterCredits
                .plus(income.credits().respAipAdditionalTax())
                .plus(income.deductions().selfEmployedCpp().payable())
                .plus(provincialTotal)
                .plus(net.oasRecovery());
        return TaxTotal.builder()
                .totalTax(totalTax)
                .minimumTaxApplies(federalTax.minimumTax().isPositive())
                .build();
    }

    /**
     * The return at the deduction, its federal foreign tax credit taking up to {@code creditedUpTo}: what s. 20(12)
     * leaves of the non-business-income tax on the foreign income (s. 126(1)(a)), or, to find the deduction, all of it,
     * so the credit shows its room; with a U.S. state's tax on the U.S. social security benefits besides, which no
     * deduction takes ({@link T1NetIncome#usSocialSecurityForeignTax}). What s. 126(1) allows, the minimum tax's special
     * credit and the province's credit are read on what s. 20(12) leaves, as filed, and so is the rest of the return,
     * the tax and the minimum tax test with what follows from it (Schedule1#tax): each round is the filed return at
     * its deduction but for line 40500.
     */
    PersonalTax withRoom(
            Year year,
            TaxpayerIncome income,
            Money extra,
            InflationIndex inflation,
            Money foreignTaxDeducted,
            Money creditedUpTo) {
        var federal = federalTables.forYear(year, inflation);
        var provincial = provinces.get(income.province());
        Money nonBusinessIncomeTax = creditedUpTo.plus(T1NetIncome.usSocialSecurityForeignTax(federal, income));
        var net = T1NetIncome.of(year, federal, income, extra, foreignTaxDeducted);
        var taxable = T1TaxableIncome.of(year, federal, income, net);
        var split = T1206.of(year, inflation, federal, provincial, net);
        var slips = net.slips();
        Money fedDtc = line40425(year, federal, income, slips);
        Money regularFedDtc = fedDtc.minus(split.federalDividendTaxCredit()).atLeastZero();
        var walk = federalWalk(income, net, taxable, split, nonBusinessIncomeTax, regularFedDtc);
        var credits = Schedule1.credits(year, federal, walk, split.federal());
        var claimed = income.withClaims(income.claims().withDonations(credits.donations()));
        var minimum = T691.of(federal, claimed, net, taxable, credits);
        var federalTax = Schedule1.tax(federal, net, walk, credits, split, minimum);
        var provincialTax = provincial.tax(
                year,
                inflation,
                provincialBasis(claimed, net, taxable, split, federalTax)
                        .dividendTaxCredit(provincialDividendCredit(year, inflation, federal, provincial, claimed, net))
                        .federalMinimumTaxRate(federal.getMinimumTax().getTaxRate())
                        .build());
        var schedule11 = schedule11(federal, claimed, taxable, split, credits);
        var t2209 = t2209(nonBusinessIncomeTax, net, federalTax);
        var builder = PersonalTax.builder()
                .tables(returnTables.get(
                        income.province(), year, y -> federalTables.used(y).plus(provincial.tablesUsed(y))))
                .schedule2(income.claims().schedule2())
                .schedule11(schedule11)
                .t2209(t2209)
                .federalDividendTaxCredit(fedDtc)
                .provincialInstalmentBase(provincial.instalmentBase(provincialTax));
        populateIncomeAndDeductions(builder, year, income, federal, net, foreignTaxDeducted);
        populateTaxableAndLosses(builder, taxable);
        populateFederalAndProvincial(builder, split, credits, minimum, federalTax, provincialTax);
        return builder.build();
    }

    // The foreign tax credit's share is of income computed without reference to s. 20(1)(ww) (s.
    // 126(1)(b)(ii)(A)(I)), s. 3 worked anew so the other deductions come off the split income too, not net income
    // floored at nil with the split income added back; less the s. 111(1)(b) and 110(1)(f) deductions, not s.
    // 110(1)(h)'s ((III)). The province's share is its own, on the income its Act names.
    private static Money foreignShareDeductions(T1TaxableIncome taxable) {
        return taxable.supplementsDeduction()
                .plus(taxable.treatyExemptDeduction())
                .plus(taxable.lossDeduction());
    }

    // The ratio itself, more than 1 where deductions outside (III) take the income below the foreign income: s.
    // 126(1)(b)'s "that proportion of the tax ... that (i) ... is of (ii)" and provincial foreign tax credit statutes'
    // matching ratios cap neither (T2209 note (2)'s cap is the form's alone).
    private static Ratio foreignShare(Money adjustedIncome, Money foreignIncome, Money foreignShareDeductions) {
        Money foreignShareOf = adjustedIncome.minus(foreignShareDeductions);
        return foreignShareOf.isPositive() ? Ratio.of(foreignIncome, foreignShareOf) : Ratio.ZERO;
    }

    private static JurisdictionTax.Basis federalWalk(
            TaxpayerIncome income,
            T1NetIncome net,
            T1TaxableIncome taxable,
            T1206 split,
            Money nonBusinessIncomeTax,
            Money regularFedDtc) {
        Ratio foreignShare = foreignShare(net.adjustedIncome(), net.foreignIncome(), foreignShareDeductions(taxable));
        var taxpayers = income.claims().taxpayersFigures();
        return JurisdictionTax.Basis.builder()
                .income(income)
                .taxableIncome(taxable.taxed())
                .netIncome(net.netIncome())
                .adjustedIncome(net.adjustedIncome())
                .transferFromSpouse(income.claims().transferFromSpouseFederal())
                .medical(income.claims().federalMedical())
                .lineCaps(income.separateReturns().federalLineCaps())
                .dividendTaxCredit(regularFedDtc)
                .splitIncomeTax(Money.ZERO)
                .splitOtherwisePayable(split.federalBeforeCredit())
                .foreignTaxLeft(nonBusinessIncomeTax)
                .foreignShare(foreignShare)
                .tuitionRoom(taxpayers == null ? null : taxpayers.federalTuitionRoom())
                .build();
    }

    private static Money provincialDividendCredit(
            Year year,
            InflationIndex inflation,
            TaxTables.Federal federal,
            ProvincialTax provincial,
            TaxpayerIncome claimed,
            T1NetIncome net) {
        var slips = net.slips();
        var grossUp = federal.getDividendGrossUp();
        var splitIncome = claimed.splitIncome();
        Money unslippedEligible = claimed.lines()
                .eligibleDividends()
                .plus(splitIncome.eligible())
                .minus(slips.eligibleDividends())
                .atLeastZero();
        Money unslippedNonEligible = claimed.lines()
                .nonEligibleDividends()
                .plus(splitIncome.nonEligible())
                .minus(slips.nonEligibleDividends())
                .atLeastZero();
        return provincialDividendCredit(
                year,
                inflation,
                provincial,
                slips.eligibleGrossUp().plus(T1NetIncome.grossUp(unslippedEligible, grossUp.getEligibleRate())),
                slips.nonEligibleGrossUp()
                        .plus(T1NetIncome.grossUp(unslippedNonEligible, grossUp.getNonEligibleRate())));
    }

    private static ProvincialTax.Basis.BasisBuilder provincialBasis(
            TaxpayerIncome claimed, T1NetIncome net, T1TaxableIncome taxable, T1206 split, Schedule1.Tax federalTax) {
        return ProvincialTax.Basis.builder()
                .income(claimed)
                .taxableIncome(taxable.taxed())
                .netIncome(net.netIncome())
                // The province reads the foreign tax as filed, what s. 20(12) leaves, even where the federal
                // credit is given all of it to show its room.
                .foreignTaxPaid(net.creditableForeignTax())
                .specialCreditForeignTaxes(net.specialCreditForeignTaxes())
                .federalForeignTaxAllowed(federalTax.federalForeignTaxDeductible())
                .federalSpecialForeignTaxCredit(federalTax.specialForeignTaxCredit())
                .foreignIncome(net.foreignIncome())
                .foreignShareDeductions(foreignShareDeductions(taxable))
                .splitIncomeTax(split.provincialBeforeCredit())
                .splitDividendTaxCredit(split.provincialDividendTaxCredit())
                .splitIncome(net.splitIncome())
                .adjustedIncome(net.adjustedIncome())
                .incomeBeforeChildCare(net.incomeBeforeChildCare())
                .federalMinimumTax(federalTax.minimumTax())
                .federalCarryoverApplied(federalTax.minimumTaxCarryoverApplied())
                .provincialSchedule2(claimed.claims().provincialSchedule2());
    }

    private static @Nullable Schedule11Lines schedule11(
            TaxTables.Federal federal,
            TaxpayerIncome income,
            T1TaxableIncome taxable,
            T1206 split,
            JurisdictionTax.Credits credits) {
        var tuition = income.tuition();
        if (!tuition.fees().isPositive() && !tuition.carriedForward().isPositive()) {
            return null;
        }
        var tuitionRules = FederalTuitionAndTransfers.of(federal);
        Money incomeLimit = tuitionRules.firstFigure(taxable.taxed());
        Money before = credits.credits().sum(CreditAmounts.BEFORE_TUITION);
        var taxpayers = income.claims().taxpayersFigures();
        Money room = taxpayers != null && taxpayers.federalTuitionRoom() != null
                ? taxpayers.federalTuitionRoom()
                : tuitionRules.tuitionRoom(taxable.taxed(), split.federalBeforeCredit(), credits.credits());
        Money claimedTuition = credits.credits().tuition();
        Money unusedClaimed = tuition.carriedForward().min(claimedTuition);
        Money currentClaimed = tuition.fees().min(claimedTuition.minus(unusedClaimed));
        Money totalAvailable = tuition.fees().plus(tuition.carriedForward());
        Money totalUnused = totalAvailable.minus(claimedTuition).atLeastZero();
        // s. 118.81(a): the year's fees past what of them the tax B leaves takes, which s. 120.4(3)'s floor can keep
        // past the year's claim.
        Money maxTransferable = Schedule2.tuitionTransferable(
                        federal,
                        income,
                        Schedule2.yearsTuition(
                                        tuitionRules,
                                        income,
                                        taxable.taxed(),
                                        split.federalBeforeCredit(),
                                        credits.credits())
                                .ofYear())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money transferred = maxTransferable.min(tuition.designated());
        return Schedule11Lines.builder()
                .tuitionFees(tuition.fees())
                .unusedCarriedIn(tuition.carriedForward())
                .totalAvailable(totalAvailable)
                .incomeLimit(incomeLimit)
                .creditsBeforeTuition(before)
                .room(room)
                .unusedClaimed(unusedClaimed)
                .currentYearClaimed(currentClaimed)
                .totalClaimed(claimedTuition)
                .totalUnused(totalUnused)
                .availableToTransfer(maxTransferable)
                .transferred(transferred)
                .unusedCarriedForward(totalUnused.minus(transferred).atLeastZero())
                .build();
    }

    private static @Nullable T2209Lines t2209(Money nonBusinessIncomeTax, T1NetIncome net, Schedule1.Tax federalTax) {
        if (!nonBusinessIncomeTax.isPositive()) {
            return null;
        }
        return T2209Lines.builder()
                .nonBusinessForeignTaxPaid(nonBusinessIncomeTax)
                .netForeignNonBusinessIncome(net.foreignIncome())
                .taxOtherwisePayableLimit(federalTax.federalForeignTaxLimit())
                .nonBusinessForeignTaxCredit(federalTax.federalForeignTaxDeductible())
                .federalForeignTaxCredit(federalTax.federalForeignTaxCredit())
                .build();
    }

    private static void populateIncomeAndDeductions(
            PersonalTax.PersonalTaxBuilder builder,
            Year year,
            TaxpayerIncome income,
            TaxTables.Federal federal,
            T1NetIncome net,
            Money foreignTaxDeducted) {
        var splitIncome = income.splitIncome();
        var deductions = income.deductions();
        var sources = income.sources();
        var taxCredits = income.credits();
        builder.income(lines(income))
                .splitEligibleDividends(splitIncome.eligible())
                .splitNonEligibleDividends(splitIncome.nonEligible())
                .splitOtherIncome(splitIncome.other())
                .childCareDeduction(deductions.childCare().isPositive() ? deductions.childCare() : null)
                .disabilitySupportsDeduction(
                        deductions.disabilitySupports().isPositive() ? deductions.disabilitySupports() : null)
                .movingExpenses(deductions.movingExpenses().isPositive() ? deductions.movingExpenses() : null)
                .employmentExpenses(
                        deductions.employmentExpenses().isPositive() ? deductions.employmentExpenses() : null)
                .pensionSplitSearch(Convergence.NONE)
                .foreignTaxSearch(Convergence.NONE)
                .workersBenefitAddBackSearch(Convergence.NONE)
                .totalIncome(net.totalIncome())
                .taxableCapitalGains(net.taxableGains())
                .taxableDividends(
                        net.eligibleDividends().plus(net.nonEligibleDividends()).plus(net.splitDividends()))
                .nonEligibleTaxableDividends(net.nonEligibleDividends().plus(net.splitNonEligibleDividends()))
                .t5Slips(t5SlipLines(year, federal, sources.t5Slips()))
                .t3Slips(t3SlipLines(year, federal, sources.t3Slips()))
                .rrspDeduction(deductions.rrsp())
                .fhsaDeduction(deductions.fhsa().isZero() ? null : deductions.fhsa())
                .carryingCharges(deductions.carryingCharges())
                .foreignTaxDeduction(net.foreignTaxDeduction().isZero() ? null : net.foreignTaxDeduction())
                .foreignNonBusinessIncomeTaxDeducted(foreignTaxDeducted.isZero() ? null : foreignTaxDeducted)
                .shareholderLoanDeduction(net.loanRepaid().isZero() ? null : net.loanRepaid())
                .terminalLossTransferred(
                        deductions.terminalLossTransferred().isZero() ? null : deductions.terminalLossTransferred())
                .unionDues(deductions.unionDues().isZero() ? null : deductions.unionDues())
                .supportPaymentsDeduction(deductions.supportPayments().isZero() ? null : deductions.supportPayments())
                .cppDeduction(deductions.enhancedCppContributions())
                .selfEmployedCppDeduction(deductions.selfEmployedCpp().deduction())
                .selfEmployedCppPayable(deductions.selfEmployedCpp().payable())
                .businesses(sources.businesses())
                .electedSplitPensionAmount(Money.ZERO)
                .splitPensionDeduction(Money.ZERO)
                .oasRecovery(net.oasRecovery())
                .netIncome(net.netIncome())
                .adjustedIncome(net.adjustedIncome())
                .incomeBeforeChildCare(net.incomeBeforeChildCare())
                .splitIncome(net.splitIncome())
                .t778(deductions.t778())
                .respAipAdditionalTax(
                        taxCredits.respAipAdditionalTax().isZero() ? null : taxCredits.respAipAdditionalTax());
    }

    private static void populateTaxableAndLosses(PersonalTax.PersonalTaxBuilder builder, T1TaxableIncome taxable) {
        builder.supplementsDeduction(taxable.supplementsDeduction().isZero() ? null : taxable.supplementsDeduction())
                .netCapitalLossDeduction(taxable.lossDeduction().isZero() ? null : taxable.lossDeduction())
                .netCapitalLossesClaimed(taxable.netCapitalLossesClaimed())
                .netCapitalLossesApplied(taxable.netCapitalLossesApplied())
                .netCapitalLosses(taxable.netCapitalLosses().balances())
                .netCapitalLossForYear(taxable.netCapitalLossForYear())
                .nonCapitalLossDeduction(
                        taxable.nonCapitalLossDeduction().isZero() ? null : taxable.nonCapitalLossDeduction())
                .nonCapitalLosses(taxable.nonCapitalLosses())
                .nonCapitalLossForYear(taxable.nonCapitalLossForYear())
                .netCapitalLossCarryBackLimit(taxable.netCapitalLossCarryBackLimit())
                .nonCapitalLossCarryBackLimit(taxable.nonCapitalLossCarryBackLimit())
                .northernResidentsDeduction(taxable.northernResidentsDeduction())
                .additionalDeductions(additionalDeductions(taxable))
                .usSocialSecurityDeduction(
                        taxable.usSocialSecurityDeduction().isZero() ? null : taxable.usSocialSecurityDeduction())
                .taxableIncome(taxable.taxableIncome());
    }

    private static void populateFederalAndProvincial(
            PersonalTax.PersonalTaxBuilder builder,
            T1206 split,
            JurisdictionTax.Credits credits,
            T691Lines minimum,
            Schedule1.Tax federalTax,
            PersonalTax.Provincial provincialTax) {
        builder.federalTaxOnTaxableIncome(credits.taxOnTaxableIncome())
                .federalSplitIncomeTax(split.federalBeforeCredit())
                .t1206(
                        split.federalBeforeCredit().isPositive()
                                ? T1206Lines.builder()
                                        .federalTaxOnSplitIncome(split.federalBeforeCredit())
                                        .nonEligibleDividendTaxCredit(split.federalNonEligibleDividendTaxCredit())
                                        .eligibleDividendTaxCredit(split.federalEligibleDividendTaxCredit())
                                        .dividendTaxCredit(split.federalDividendTaxCredit())
                                        .taxFloor(federalTax.splitIncomeFloor())
                                        .build()
                                : null)
                .federalCredits(credits.credits())
                .federalCreditsAtRate(credits.creditsAtRate())
                .federalTopUpCredit(credits.creditsAdded())
                .federalDonationCredit(credits.donationCredit())
                .schedule9(credits.donations().isPositive() ? credits.donationLines() : null)
                .basicFederalTax(federalTax
                        .basicFederalTax()
                        .plus(split.federal())
                        .minus(federalTax.splitIncomeDisabilityCredit()))
                .federalForeignTaxCredit(federalTax.federalForeignTaxCredit())
                .federalTaxAfterCredits(
                        federalTax.federal().plus(split.federal()).minus(federalTax.splitIncomeDisabilityCredit()))
                .provincial(provincialTax)
                .allowableDonations(credits.donations())
                .t691(
                        federalTax.specialForeignTaxCredit().isZero()
                                        && federalTax.additionalTaxes().isZero()
                                ? minimum
                                : minimum.toBuilder()
                                        .specialForeignTaxCredit(federalTax.specialForeignTaxCredit())
                                        .additionalTaxes(federalTax.additionalTaxes())
                                        .build())
                .minimumTax(federalTax.minimumTax())
                .minimumTaxCarryoverApplied(federalTax.minimumTaxCarryoverApplied())
                .minimumTaxCarryoverRoom(federalTax.minimumTaxCarryoverRoom());
    }

    /**
     * How far a return's lines move its tax as its income moves, in {@code province}: every return's lines ({@link
     * PensionSplitSearch#RETURN_NOISE}) and the province's own ({@link ProvincialTax#lineNoise}).
     */
    WorkingMoney lineNoise(Province province) {
        return PensionSplitSearch.RETURN_NOISE.plus(provinces.get(province).lineNoise());
    }

    /**
     * {@link #lineNoise} with what the household's claims add ({@link PensionSplitSearch#CLAIM_NOISE} and
     * {@link ProvincialTax#claimLineNoise}) when the pension split is searched after the claims.
     */
    WorkingMoney lineNoiseWithClaims(Province province) {
        var provincial = provinces.get(province);
        return lineNoise(province).plus(PensionSplitSearch.CLAIM_NOISE).plus(provincial.claimLineNoise());
    }

    ProvincialTax provincial(Province province) {
        return provinces.get(province);
    }

    /**
     * Where the return's tax's rate falls as its income rises, federally and in its province: the OAS recovery taking
     * all the benefits (s. 180.2(2): the lesser of them and 15% of the adjusted income over the threshold) and the age
     * amount reaching nil (s. 118(2)), the enhanced basic personal amount's phase-out ending (s. 118(1)(c) B), the
     * medical expense threshold reaching its cap or expenses (s. 118.2(1)), the minimum tax carryover's room passing
     * nil (s. 120.2(1)(b)), then the province's ({@link ProvincialTax#rateFalls}), given the federal regular tax's rate
     * rises it reads.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(2)", name = "Social benefits repayment")
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(2)", name = "Age credit")
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
    List<RateChange> rateFalls(Year year, InflationIndex inflation, TaxpayerIncome income) {
        var federal = federalTables.forYear(year, inflation);
        var falls = new ArrayList<RateChange>();
        fullRecovery(federal, income).ifPresent(falls::add);
        if (income.age() >= federal.getCredits().getAge().getFromAge()) {
            falls.add(RateChange.builder()
                    .provision("ITA s. 118(2), the age amount at nil")
                    .line(t -> t.federalCredits().age().negate())
                    .level(Money.ZERO)
                    .guide(ageAmountNil(federal))
                    .build());
        }
        if (federal.getCredits().getBasicPersonal() instanceof TaxTables.CreditAmount.PhasedOut phasedOut) {
            // Its phase-out ends on line 23600 at the next bracket's start; where deductions take line 26000 below
            // line 23600 the bracket doesn't start there with it, so the rate falls.
            falls.add(RateChange.builder()
                    .provision("ITA s. 118(1)(c), the enhanced basic personal amount's phase-out end")
                    .line(PersonalTax::adjustedIncome)
                    .level(federal.getBrackets()
                            .get(phasedOut.getPhasedOutOverBracket())
                            .getFrom())
                    .build());
        }
        medicalThreshold(federal, income).ifPresent(falls::add);
        topUpCredit(federal, income).ifPresent(falls::add);
        carryoverRoom(income).ifPresent(falls::add);
        falls.addAll(provinces
                .get(income.province())
                .rateFalls(year, inflation, income, regularRateRises(year, inflation, income)));
        return List.copyOf(falls);
    }

    /**
     * Where the federal regular tax's rate rises as the return's income rises: each bracket's start (s. 117(2), line
     * 26000), the enhanced basic personal amount's phase-out start (s. 118(1)(c)), the age amount's threshold (s.
     * 118(2)), the pension credit reaching its cap (s. 118(3)), the non-capital losses claimed reaching the pool (s.
     * 111(1)(a): taxable income held, then rising), basic federal tax before the minimum tax carryover passing nil, the
     * carryover's room passing nil (s. 120.2(1)(b)), and the OAS recovery taking all the benefits (line 23600 then moving a dollar a dollar, not 85 cents).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "117(2)", name = "Federal tax rates")
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)", name = "Personal credits")
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(3)", name = "Pension credit")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
    List<RateChange> regularRateRises(Year year, InflationIndex inflation, TaxpayerIncome income) {
        var federal = federalTables.forYear(year, inflation);
        var rises = new ArrayList<RateChange>();
        for (var bracket : federal.getBrackets()) {
            if (bracket.getFrom().isPositive()) {
                rises.add(RateChange.builder()
                        .provision("ITA s. 117(2), a bracket's start")
                        .line(PersonalTax::taxableIncome)
                        .level(bracket.getFrom())
                        .build());
            }
        }
        if (federal.getCredits().getBasicPersonal() instanceof TaxTables.CreditAmount.PhasedOut phasedOut) {
            rises.add(RateChange.builder()
                    .provision("ITA s. 118(1)(c), the enhanced basic personal amount's phase-out")
                    .line(PersonalTax::adjustedIncome)
                    .level(federal.getBrackets()
                            .get(phasedOut.getPhasedOutOverBracket() - 1)
                            .getFrom())
                    .build());
        }
        ageThreshold(federal, income).ifPresent(rises::add);
        rises.add(pensionCreditCap(federal));
        Money nonCapitalPool =
                Money.sum(income.taxableDeductions().nonCapitalLosses().values());
        if (nonCapitalPool.isPositive()) {
            rises.add(RateChange.builder()
                    .provision("ITA s. 111(1)(a), the non-capital losses claimed reaching the pool")
                    .line(t -> Optional.ofNullable(t.nonCapitalLossDeduction()).orElse(Money.ZERO))
                    .level(nonCapitalPool)
                    .build());
        }
        rises.add(RateChange.builder()
                .provision("Basic federal tax before the minimum tax carryover passing nil")
                .line(t -> t.basicFederalTax()
                        .plus(t.findMinimumTaxCarryoverApplied().orElse(Money.ZERO)))
                .level(Money.CENT)
                .build());
        carryoverRoom(income).ifPresent(rises::add);
        fullRecovery(federal, income).ifPresent(rises::add);
        return List.copyOf(rises);
    }

    /**
     * Where the minimum amount's rate changes as the return's income rises (T691 Parts 1 and 2): it passing nil, the
     * gross minimum amount reaching the credits it allows; and those credits' own changes, the age amount's threshold
     * and nil (s. 118(2)) and the pension credit's cap (s. 118(3)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "127.5", name = "Obligation to pay minimum tax")
    List<RateChange> minimumAmountKinks(Year year, InflationIndex inflation, TaxpayerIncome income) {
        var federal = federalTables.forYear(year, inflation);
        var kinks = new ArrayList<RateChange>();
        kinks.add(RateChange.builder()
                .provision("ITA s. 127.51, the minimum amount passing nil")
                .line(t -> t.t691().minimumAmount())
                .level(Money.CENT)
                .build());
        ageThreshold(federal, income).ifPresent(kinks::add);
        if (income.age() >= federal.getCredits().getAge().getFromAge()) {
            kinks.add(RateChange.builder()
                    .provision("ITA s. 118(2), the age amount at nil")
                    .line(t -> t.federalCredits().age().negate())
                    .level(Money.ZERO)
                    .guide(ageAmountNil(federal))
                    .build());
        }
        kinks.add(pensionCreditCap(federal));
        medicalThreshold(federal, income).ifPresent(kinks::add);
        return List.copyOf(kinks);
    }

    /** ITA s. 118.2(1) C: 3% of net income reaching the year's cap or B + D, whichever is less. */
    private static Optional<RateChange> medicalThreshold(TaxTables.Federal federal, TaxpayerIncome income) {
        var medical = income.claims().federalMedical();
        Money expenses = medical.selfAndChildren().plus(otherDependantsMedical(medical));
        if (!expenses.isPositive()) {
            return Optional.empty();
        }
        var credits = federal.getCredits();
        Money ceiling = expenses.min(credits.getMedicalExpenseThreshold());
        Money floor = expenses.minus(ceiling);
        Money cap = income.separateReturns().federalLineCaps().medicalExpenses();
        if (cap != null) {
            floor = floor.min(cap);
        }
        return Optional.of(RateChange.builder()
                .provision("ITA s. 118.2(1), the medical expense threshold")
                .line(t -> t.federalCredits().medicalExpenses().negate())
                .level(floor.negate())
                .guide(RateChange.Guide.reaching(
                        PersonalTax::netIncome, Money.ZERO, ceiling, credits.getMedicalExpenseIncomeRate()))
                .build());
    }

    @FormLine(
            form = Form.T1,
            line = "33199",
            name = "Allowable amount of medical expenses for other dependants",
            precision = Precision.CENTS)
    private static Money otherDependantsMedical(TaxpayerIncome.MedicalAmounts medical) {
        return medical.otherDependants();
    }

    /** ITA s. 118(11): top-up credit crossing nil when medical expenses lift credit amounts past the threshold. */
    private static Optional<RateChange> topUpCredit(TaxTables.Federal federal, TaxpayerIncome income) {
        if (federal.getTopUpCredit() == null
                || !income.claims().federalMedical().selfAndChildren().isPositive()) {
            return Optional.empty();
        }
        return Optional.of(RateChange.builder()
                .provision("ITA s. 118(11), the federal top-up tax credit threshold")
                .line(t -> t.federalTopUpCredit().negate())
                .level(Money.ZERO)
                .build());
    }

    /** Whether the federal tax is the minimum tax (s. 127.5; T691 Part 5 line 11 positive). */
    static boolean minimumTaxApplies(PersonalTax tax) {
        return tax.findMinimumTax().filter(Money::isPositive).isPresent();
    }

    /**
     * The carryover's room passing nil (s. 120.2(1)(b)), where a carryover is in the return: below it the regular tax
     * moves at its rate, past it the carryover takes it and it holds.
     */
    private static Optional<RateChange> carryoverRoom(TaxpayerIncome income) {
        if (!income.credits().minimumTaxCarryover().isPositive()) {
            return Optional.empty();
        }
        return Optional.of(RateChange.builder()
                .provision("ITA s. 120.2(1)(b), the minimum tax carryover's room passing nil")
                .line(PersonalTax::minimumTaxCarryoverRoom)
                .level(Money.CENT)
                .build());
    }

    private static Optional<RateChange> fullRecovery(TaxTables.Federal federal, TaxpayerIncome income) {
        Money benefits = income.lines().oasPension().plus(income.lines().netFederalSupplements());
        if (!benefits.isPositive()) {
            return Optional.empty();
        }
        return Optional.of(RateChange.builder()
                .provision("ITA s. 180.2(2), the OAS recovery taking all the benefits")
                .line(PersonalTax::oasRecovery)
                .level(benefits)
                .guide(RateChange.Guide.reaching(
                        PersonalTax::adjustedIncomeBeforeRecovery,
                        federal.getOasRecovery().getThreshold(),
                        benefits,
                        federal.getOasRecovery().getRate()))
                .build());
    }

    private static Optional<RateChange> ageThreshold(TaxTables.Federal federal, TaxpayerIncome income) {
        var age = federal.getCredits().getAge();
        if (income.age() < age.getFromAge()) {
            return Optional.empty();
        }
        return Optional.of(RateChange.builder()
                .provision("ITA s. 118(2), the age amount's threshold")
                .line(PersonalTax::adjustedIncome)
                .level(age.getIncomeThreshold())
                .build());
    }

    /** The age amount's guide: line 23600 where the reduction, written to the cent, takes the whole amount. */
    private static RateChange.Guide ageAmountNil(TaxTables.Federal federal) {
        var age = federal.getCredits().getAge();
        return RateChange.Guide.reaching(
                PersonalTax::adjustedIncome, age.getIncomeThreshold(), age.getAmount(), age.getReductionRate());
    }

    private static RateChange pensionCreditCap(TaxTables.Federal federal) {
        return RateChange.builder()
                .provision("ITA s. 118(3), the pension credit's cap")
                .line(t -> t.federalCredits().pension())
                .level(federal.getCredits().getPensionIncomeMax())
                .build();
    }

    private static @Nullable List<T5SlipLines> t5SlipLines(Year year, TaxTables.Federal federal, List<T5Slip> slips) {
        if (slips.isEmpty()) {
            return null;
        }
        var result = new ArrayList<T5SlipLines>(slips.size());
        for (int i = 0; i < slips.size(); i++) {
            result.add(T5SlipLines.of(year, federal, slips.get(i)));
        }
        return result;
    }

    private static @Nullable List<T3SlipLines> t3SlipLines(Year year, TaxTables.Federal federal, List<T3Slip> slips) {
        if (slips.isEmpty()) {
            return null;
        }
        var result = new ArrayList<T3SlipLines>(slips.size());
        for (int i = 0; i < slips.size(); i++) {
            result.add(T3SlipLines.of(year, federal, slips.get(i)));
        }
        return result;
    }

    /**
     * The T1's income lines as written: line 13000 with the split other income in it, and line 12600 as amended for the
     * estate's terminal loss on the rental property (s. 164(6)(d), (e)).
     */
    private static T1Income lines(TaxpayerIncome income) {
        var lines = income.lines();
        Money splitOther = income.splitIncome().other();
        Money rentalLoss = income.deductions().rentalTerminalLossTransferred();
        if (splitOther.isZero() && rentalLoss.isZero()) {
            return lines;
        }
        return lines.toBuilder()
                .otherIncome(lines.otherIncome().plus(splitOther))
                .rentalIncome(lines.rentalIncome().minus(rentalLoss))
                .build();
    }

    /** Line 25600: the U.S. social security benefits' deductions; null when none. */
    private static @Nullable Money additionalDeductions(T1TaxableIncome taxable) {
        Money total = taxable.treatyExemptDeduction().plus(taxable.usSocialSecurityDeduction());
        return total.isZero() ? null : total;
    }

    /**
     * Line 40425 as the Federal Worksheet (5000-D1) writes it: its line 5, the slips' credit boxes added (each T5's
     * boxes 26 and 12, each T3's 51 and 39), and lines 6 to 8 only on the dividends no slip shows (its Note 1), across
     * all taxable dividends including split dividends.
     */
    private static Money line40425(
            Year year, TaxTables.Federal federal, TaxpayerIncome income, DividendSlip.Totals slips) {
        var grossUp = federal.getDividendGrossUp();
        var lines = income.lines();
        var split = income.splitIncome();
        Money unslippedEligible = lines.eligibleDividends()
                .plus(split.eligible())
                .minus(slips.eligibleDividends())
                .atLeastZero();
        Money unslippedNonEligible = lines.nonEligibleDividends()
                .plus(split.nonEligible())
                .minus(slips.nonEligibleDividends())
                .atLeastZero();
        Money unslipped = federalDividendCredit(
                year,
                federal,
                T1NetIncome.grossUp(unslippedEligible, grossUp.getEligibleRate()),
                T1NetIncome.grossUp(unslippedNonEligible, grossUp.getNonEligibleRate()));
        return slips.credits().plus(unslipped);
    }

    /**
     * The federal dividend tax credit as its worksheet writes it (the Federal Worksheet, 5000-D1, for line 40425: lines
     * 6 and 7, then 8): the other dividends' part and the eligible dividends' part each to the cent, then their sum.
     */
    static Money federalDividendCredit(
            Year year, TaxTables.Federal federal, Money eligibleGrossUp, Money nonEligibleGrossUp) {
        return federal.dividendCredit(year, eligibleGrossUp, Money.ZERO)
                .plus(federal.dividendCredit(year, Money.ZERO, nonEligibleGrossUp));
    }

    /**
     * The province's dividend tax credit as its worksheet for the provincial form's dividend credit line writes it:
     * each kind's part to the cent, then their sum.
     */
    static Money provincialDividendCredit(
            Year year,
            InflationIndex inflation,
            ProvincialTax provincial,
            Money eligibleGrossUp,
            Money nonEligibleGrossUp) {
        return provincial
                .dividendTaxCredit(year, inflation, eligibleGrossUp, Money.ZERO)
                .plus(provincial.dividendTaxCredit(year, inflation, Money.ZERO, nonEligibleGrossUp));
    }
}
