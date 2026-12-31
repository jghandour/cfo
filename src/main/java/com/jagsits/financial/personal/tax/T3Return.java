package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLossBalances;
import com.jagsits.financial.common.NonCapitalLossPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PayoutWithinIncome.Rational;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.T3Line28.Designation;
import com.jagsits.financial.personal.tax.T3Line28.SlipAfterDesignation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A trust's return, a graduated rate estate's or another's: the T3 (with Schedule 9's allocations, Schedule 11's
 * federal tax and Schedule 12's minimum tax), the province's T3 form ({@link ProvincialTrustTax}) and each
 * beneficiary's T3 slip.
 */
@RequiredArgsConstructor
final class T3Return {

    static final String DESIGNATION_INVALID = "T3_DESIGNATION_INVALID";

    static final String SLIPS_PAST_THE_INCOME = "T3_SLIPS_PAST_THE_INCOME";

    private static final String SLIPS_PAST_THE_INCOME_MESSAGE = "The slips given report more than the trust's income"
            + " (ITA s. 104(6)(b) A): each taken at the one share of every kind that pays the income out";

    private static final String NON_CAPITAL_LOSSES_EXPIRED_MESSAGE =
            "Non-capital losses expire unused: one is deductible only in the " + NonCapitalLossPeriod.YEARS
                    + " taxation years after its own (ITA s. 111(1)(a)), and those of a taxation year ending before "
                    + NonCapitalLossPeriod.TWENTY_YEARS_FROM + " have expired.";

    static final String GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS = "T3_GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS";

    private static final String GAINS_PAST_MESSAGE = "Box 21 given passes the trust's net taxable capital gains (ITA s."
            + " 104(21)(d)): taken to them, the taxable part past them in box 26";

    private static final String DESIGNATION_INVALID_MESSAGE =
            "Line 28's designation is invalid, taxable income with" + " it above nil (ITA s. 104(13.3)): filed as nil";

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final ByProvince<ProvincialTax> provinces;
    private final ByProvince<ProvincialTrustTax> trusts;

    /** {@link ProvincialTrustTax#solverBounds}. */
    PersonalTaxEngine.ProvincialTrustSolverBounds solverBounds(Province province) {
        return trusts.get(province).solverBounds();
    }

    /**
     * The return with every election given: one exact figure per amount, as the Acts give it (docs/model/estate-tax.md,
     * Rounding).
     */
    GraduatedRateEstateTax tax(Year year, Elected<EstateIncome> elected, InflationIndex inflation) {
        return filed(year, elected.request(), inflation).tax();
    }

    /**
     * The return, an election left out filed by its rule's prepared form ({@link ElectingT3Return} reads them back):
     * the line 28 policy's designation, the losses against what's kept, the least-tax gift claim and the most credits;
     * each payout's part of income where a slip is given and they pass the income.
     */
    Filed filed(Year year, EstateIncome asked, InflationIndex inflation) {
        return filed(year, asked, inflation, false);
    }

    /**
     * Files the return at its s. 20(12) deduction while giving the federal foreign tax credit the full post-line-28
     * {@code creditableForeignTax} room (before subtracting s. 20(12)), to measure how much of the creditable foreign
     * tax the credits cover ({@link ElectingT3Return}'s {@code CREDIT_FIRST}): the federal credit shows what it could
     * take, while the amount deductible under s. 126(1), and so the minimum tax's special credit and the province's
     * credit, are read on the foreign tax the deduction leaves, as filed. Never used as a filed return itself.
     */
    Filed filedWithFullForeignRoom(Year year, EstateIncome asked, InflationIndex inflation) {
        return filed(year, asked, inflation, true);
    }

    private Filed filed(Year year, EstateIncome asked, InflationIndex inflation, boolean fullForeignRoom) {
        var federal = federalTables.forYear(year, inflation);
        var provincial = provinces.get(asked.province());
        boolean slipsGiven = false;
        for (var a : asked.allocations()) {
            if (a.slip() != null) {
                slipsGiven = true;
                break;
            }
        }
        var lines = PayoutWithinIncome.withinIncome(federal, year, slipsGiven ? asItsSlips(asked) : asked);
        var income = lines.income();
        var law = income.lawChanges();
        Rate lawRate = federal.getCapitalGainsInclusionRate();
        var years = income.taxationYearsIn(year);
        // C is the rate in force for the calendar year a loss year ends in.
        var rates = NetCapitalLossBalances.InclusionRates.<LocalDate>builder()
                .year(year)
                .law(lawRate)
                .changes(law)
                .lossYears(Map.of())
                .yearOf(Year::from)
                .build();
        Money carriedLosses = income.netCapitalLosses().atTheYearsRate(rates);
        Money carriedNonCapitalLosses = income.nonCapitalLossesClaimable(year);
        // s. 104(6)(b): A − B exactly, written at the line, line 27; B is no line (docs/model/estate-tax.md: line 27's
        // cent).
        // B is s. 104(6)(b)(i)'s alone: (B)'s gains are only of the year of a death B(i) names.
        Money deducted = !income.lifetimeBenefitBeforeDeath()
                ? lines.allocations()
                : lines.allocations()
                        .toWorking()
                        .minus(lines.allocations()
                                .minus(lines.deemed())
                                .toWorking()
                                .min(notDeductible(
                                        income, lines.inclusion(), lines.total().minus(lines.deemed()))))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // s. 104(6)(b) deducts what's paid out only up to the income, so s. 20(1)(c)'s interest makes no loss there;
        // past the income with the gross-up it keeps, it is the year's non-capital loss (s. 111(8): F the s. 3(c)
        // amount, E of s. 104(6) only (a.4)'s), what s. 75(2) makes a contributor's no income of the estate's to absorb
        // it.
        var refused = new ArrayList<ValidationError>();
        Money notClaimed = notClaimed(income, deducted, lines.deemed(), refused);
        // Line 32 is line 30 plus line 31, income never less than nil (s. 3): what line 29 doesn't claim of line 27
        // stays in line 30.
        Money net = lines.beforeAllocations()
                .minus(deducted)
                .plus(notClaimed)
                .plus(lines.grossUps())
                .atLeastZero();
        // The net capital losses claimed (s. 111(1)(b), "such portion as" the estate may): as the request gives them,
        // up to the s. 3(b) amount in respect of the trust, the most s. 111(1.1)(a) deducts, the claim used up whole
        // all the same (s. 111(3)(a)(i.1): "the amount that was claimed"); else only against the gains it keeps, so
        // those paid out keep their s. 104(21) designation (s. 104(21.3) D), and within net income, past which they'd
        // be used for nothing; ahead of the non-capital losses (docs/model/estate-tax.md, Conventions).
        Money claimedLosses = income.netCapitalLossDeduction();
        Money netCapitalLossDeduction = claimedLosses != null
                ? claimedLosses.min(lines.ownTaxableGains().atLeastZero())
                : carriedLosses
                        .min(lines.taxableGains().minus(lines.allocatedGains()))
                        .min(net)
                        .atLeastZero();
        Money claimedPastTheDeduction =
                claimedLosses != null ? claimedLosses.minus(netCapitalLossDeduction) : Money.ZERO;
        Money nonCapitalLossDeduction =
                nonCapitalLossDeduction(income, carriedNonCapitalLosses, net, netCapitalLossDeduction);
        Money taxable = taxableIncome(net, netCapitalLossDeduction, nonCapitalLossDeduction);
        var warnings = new ArrayList<Warning>();
        boxes26PastThePayouts(asked, lines.inclusion(), refused);
        var designation = Designation.builder()
                .net(net)
                .netCapitalLossDeduction(netCapitalLossDeduction)
                .nonCapitalLossDeduction(nonCapitalLossDeduction)
                .parts(NOT_DESIGNATED)
                .postLines(lines)
                .slips(List.of())
                .build();
        var given = income.amountsDesignated();
        if (given != null) {
            designation = new T3Line28(
                            federal,
                            income,
                            lines,
                            deducted,
                            notClaimed,
                            carriedLosses,
                            carriedNonCapitalLosses,
                            designation)
                    .designated(given, refused);
            if (designation.total().isZero() && given.total().isPositive() && refused.isEmpty()) {
                if (income.incomeAllocations() != null) {
                    // s. 104(13.3): void, the amount stays paid out (s. 104(13)) and, line 29 as claimed, the trust's.
                    return voided(year, asked, inflation, fullForeignRoom);
                }
                warnings.add(Warning.of(year, DESIGNATION_INVALID, List.of(), DESIGNATION_INVALID_MESSAGE));
            } else {
                lineTwentyNinePastLineTwentyEight(income, deducted, refused);
            }
        } else {
            if (income.policy().getAmountsDesignated() == T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE
                    // With line 29 given, line 28 moves no income of the trust's for its losses to absorb.
                    && income.incomeAllocations() == null
                    // s. 104(13.3): void where taxable income "is greater than nil", by any amount, a half cent too.
                    && !taxable.isGreaterThan(Money.ZERO)) {
                designation = new T3Line28(
                                federal,
                                income,
                                lines,
                                deducted,
                                notClaimed,
                                carriedLosses,
                                carriedNonCapitalLosses,
                                designation)
                        .mostTheLossesCanUse();
            }
            lineTwentyNinePastLineTwentyEight(income, deducted, refused);
        }
        var postLines = designation.postLines();
        Money foreignTaxDeducted = postLines.foreignNonBusinessIncomeTaxDeducted();
        if (!fullForeignRoom && foreignTaxDeducted.isGreaterThan(postLines.creditableForeignTax())) {
            refused.add(ValidationError.of(
                    "foreignNonBusinessIncomeTaxDeducted",
                    "must not be more than the foreign tax the trust keeps that s. 20(11) doesn't deduct"));
        }
        // s. 126(7) "non-business-income tax" (c): what s. 20(12) deducts is no longer there to credit.
        Money creditable =
                postLines.creditableForeignTax().minus(foreignTaxDeducted).atLeastZero();
        Money federalRoom = fullForeignRoom ? postLines.creditableForeignTax() : creditable;
        if (!fullForeignRoom
                && income.foreignTaxCreditClaimed()
                        .findGiven()
                        .filter(credit -> credit.isGreaterThan(creditable))
                        .isPresent()) {
            refused.add(ValidationError.of(
                    "foreignTaxCreditClaimed",
                    "must not be more than the foreign tax the trust keeps, less what s. 20(11) and (12) deduct"));
        }
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
        net = designation.net();
        netCapitalLossDeduction = designation.netCapitalLossDeduction();
        nonCapitalLossDeduction = designation.nonCapitalLossDeduction();
        taxable = taxableIncome(net, netCapitalLossDeduction, nonCapitalLossDeduction);
        // s. 111(8) "non-capital loss": E - F, where E(a) is property loss, E(b) is s. 111(1)(b) deducted, and F is
        // s. 3(c) (before s. 104(6), without s. 75(2)): algebraically E - F = line35 - (beforeAllocations - deemed +
        // grossUps) using the post-line-28 figures, whether property income is positive or a loss.
        Money yearsNonCapitalLoss = netCapitalLossDeduction
                .minus(postLines.beforeAllocations().minus(postLines.deemed()).plus(postLines.grossUps()))
                .atLeastZero();
        var nonCapitalLossesLeft =
                NonCapitalLosses.afterClaim(years, income.nonCapitalLosses(), nonCapitalLossDeduction);
        Money nonCapitalLossesExpired =
                NonCapitalLosses.expiredBefore(years, income.nonCapitalLosses()).plus(nonCapitalLossesLeft.expired());
        if (nonCapitalLossesExpired.isPositive()) {
            warnings.add(Warning.builder()
                    .year(year)
                    .code(GraduatedRateEstateTax.NON_CAPITAL_LOSSES_EXPIRED)
                    .about(List.of())
                    .amount(nonCapitalLossesExpired)
                    .message(NON_CAPITAL_LOSSES_EXPIRED_MESSAGE)
                    .build());
        }
        if (slipsGiven && lines.cut()) {
            warnings.add(slipsPastTheIncome(year));
        }
        Money designated = designation.total();
        var afterDesignation = designation.slips().isEmpty()
                ? T3Line28.applyDesignation(income, lines.inclusion(), Money.ZERO, Money.ZERO)
                : designation.slips();
        // s. 104(21): each beneficiary's designation is of the taxable gains of their s. 104(13) amount before s.
        // 104(13.2) ((13.2)(a): "except in the application of subsection (13) for the purposes of subsection (21)"),
        // the total at most the net taxable capital gains, A - C - D (s. 104(21)(d), (21.3), A and C the trust's own),
        // each in proportion; s. 104(13.2)(b) then takes the beneficiary's s. 104(13.2) amount off the taxable capital
        // gain it deems theirs, the rest of their s. 104(13) amount their other income (docs/model/estate-tax.md,
        // Readings).
        Rational gainsForDesignation = Rational.ZERO;
        for (int i = 0; i < income.allocations().size(); i++) {
            if (!income.allocations().get(i).deemedIncomeOfThePerson()) {
                gainsForDesignation =
                        gainsForDesignation.plus(afterDesignation.get(i).taxableGainsForDesignation());
            }
        }
        Money netTaxableGains = T3Line28.netTaxableCapitalGains(lines, netCapitalLossDeduction);
        Money gainsForDesignationRounded = gainsForDesignation.roundHalfUpCents();
        if (slipsGiven && gainsForDesignationRounded.isGreaterThan(netTaxableGains)) {
            warnings.add(Warning.of(year, GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS, List.of(), GAINS_PAST_MESSAGE));
        }
        Money gainsDesignatedToBeneficiaries = gainsForDesignationRounded.min(netTaxableGains);
        Money yearsLoss = lines.ownGains()
                .negate()
                .atLeastZero()
                .times(lines.inclusion())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // s. 126(1)(b): the country's income, after s. 20(11)'s and (12)'s deductions, over income less the net capital
        // losses deducted (s. 111(1)(b)), uncapped as the individual's is. The province's share is its own, on the
        // income its Act names, from the same income and deductions.
        Money foreignSourceIncome = postLines
                .keptForeign()
                .minus(postLines.foreignTaxDeduction())
                .minus(foreignTaxDeducted)
                .atLeastZero();
        Money incomeForTheLimit = net.minus(netCapitalLossDeduction);
        Ratio foreignShare =
                incomeForTheLimit.isPositive() ? Ratio.of(foreignSourceIncome, incomeForTheLimit) : Ratio.ZERO;
        // Schedule 11 line 8 or 9 (s. 117(2), or s. 122(1)(a)).
        Money fedOnTaxable =
                income.rates().taxOnTaxableIncome(federal, taxable).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money fedDtc = federal.dividendCredit(
                year,
                postLines.eligible().minus(postLines.keptEligible()),
                postLines.nonEligible().minus(postLines.keptNonEligible()));
        Money provincialDtc = provincial.dividendTaxCredit(
                year,
                inflation,
                postLines.eligible().minus(postLines.keptEligible()),
                postLines.nonEligible().minus(postLines.keptNonEligible()));
        var credits = Credits.builder()
                .federal(federal)
                .rates(income.rates())
                .minimumTaxLifted(income.minimumTaxLifted())
                .trust(trusts.get(income.province()))
                .year(year)
                .taxationYears(years)
                .inflation(inflation)
                .taxable(taxable)
                .net(net)
                .taxOnTaxableIncome(fedOnTaxable)
                .dividendTaxCredit(fedDtc)
                .provincialIncome(ProvincialTrustTax.TrustIncome.builder()
                        .rates(income.rates())
                        .taxableIncome(taxable)
                        .netIncome(net)
                        .dividendTaxCredit(provincialDtc)
                        .build())
                .creditableForeignTax(creditable)
                .federalForeignTaxRoom(federalRoom)
                .foreignTaxCreditClaimed(income.foreignTaxCreditClaimed())
                .foreignIncome(foreignSourceIncome)
                .foreignShareDeductions(netCapitalLossDeduction)
                .foreignShare(foreignShare)
                .minimumTaxBase(T3Schedule12.Base.builder()
                        .netIncome(postLines
                                .beforeAllocations()
                                .minus(deducted)
                                .plus(postLines.grossUps())
                                .plus(designated)
                                .plus(notClaimed))
                        // s. 127.52(1)(d)(i), (d.1), (g): regular gains at 1/1 and gifted securities at 3/10 in s.
                        // 3(b), less s. 104(21)'s designation on top of s. 104(6). s. 75(2)'s are the person's, none
                        // of the trust's adjusted taxable income.
                        .ownGains(lines.ownGains())
                        .ownTaxableGains(lines.ownTaxableGains())
                        .gainsDesignatedToBeneficiaries(gainsDesignatedToBeneficiaries)
                        .giftedSecuritiesCapitalGains(income.giftedSecuritiesCapitalGains())
                        .carryingCharges(income.carryingCharges())
                        .grossUp(postLines.grossUps())
                        .netCapitalLossDeduction(netCapitalLossDeduction)
                        .nonCapitalLossDeduction(nonCapitalLossDeduction)
                        .nonBusinessIncomeTax(creditable)
                        .foreignSourceIncome(foreignSourceIncome)
                        .carryovers(T3Schedule12.CarryoverPool.of(federal, years, income.minimumTaxCarryovers(years)))
                        .build())
                .carryoverClaimed(income.minimumTaxCarryoverClaimed())
                .build();
        // A claim past 75% of net income is taken to it (s. 118.1(3): "such amount as the individual claims not
        // exceeding"); the rest carries forward.
        Money limit = Schedule9.trustLimit(federal, income.donations(), net);
        Money claimed = switch (income.donationsClaimed()) {
            case Claim.Given(var gifts) -> gifts.min(limit);
            case Claim.LeftOut _ -> leastTaxGifts(credits, limit, year, warnings);
        };
        var credited = credits.on(claimed);
        var slipsOut = new ArrayList<EstateT3Slip>(income.allocations().size());
        var slips = new Slips(federal, year, income, lines.inclusion(), gainsForDesignation, netTaxableGains);
        for (int i = 0; i < income.allocations().size(); i++) {
            var allocation = income.allocations().get(i);
            slipsOut.add(asItsBeneficiaryHasIt(allocation, slips.slip(allocation, afterDesignation.get(i))));
        }
        var tax = GraduatedRateEstateTax.builder()
                .tables(federalTables.used(year).plus(provincial.tablesUsed(year)))
                .incomeShareOfPayouts(lines.share())
                .taxableCapitalGains(lines.taxableGains())
                .actualDividends(lines.actual())
                .foreignInvestmentIncome(income.foreignIncome())
                .otherInvestmentIncome(income.investmentIncome())
                .otherIncome(income.otherIncome())
                .totalIncome(lines.total())
                .foreignTaxDeduction(postLines.foreignTaxDeduction())
                .foreignNonBusinessIncomeTaxDeducted(foreignTaxDeducted)
                .carryingCharges(income.carryingCharges())
                .incomeDesignated(designated)
                .incomeAllocations(deducted.minus(designated).minus(notClaimed))
                .dividendGrossUp(postLines.grossUps())
                .netIncome(net)
                .nonCapitalLossDeduction(nonCapitalLossDeduction)
                .netCapitalLossDeduction(netCapitalLossDeduction)
                .taxableIncome(taxable)
                .netCapitalLoss(yearsLoss)
                .netCapitalLosses(income.netCapitalLosses()
                        .apply(netCapitalLossDeduction.plus(claimedPastTheDeduction), rates)
                        .left()
                        .plus(years.ends(), yearsLoss)
                        .balances())
                .nonCapitalLosses(
                        NonCapitalLosses.plus(nonCapitalLossesLeft.carried(), years.ends(), yearsNonCapitalLoss))
                .donationsClaimed(claimed)
                .donationsCarriedForward(income.donations().minus(claimed))
                .federalTaxOnTaxableIncome(fedOnTaxable)
                .federalDividendTaxCredit(fedDtc)
                .federalDonationCredit(credited.donationCredit())
                .federalForeignTaxCredit(credited.foreignTaxCredit())
                .federalTax(credited.federalTax())
                .minimumTax(credited.minimumTax())
                .provincial(credited.provincial())
                .provincialInstalmentBase(trusts.get(income.province()).instalmentBase(credited.provincial()))
                .slips(List.copyOf(slipsOut))
                .elections(List.of())
                .warnings(warnings)
                .build();
        return Filed.builder()
                .tax(tax)
                .designated(designation.parts())
                .creditableForeignTax(postLines.creditableForeignTax())
                .provincialForeignTaxCreditTaken(credited.provincialForeignTaxCreditTaken())
                .minimumTaxApplies(credited.minimumTaxApplies())
                .build();
    }

    /** The return with a line 28 s. 104(13.3) voids filed as none, line 29 as given, and the warning. */
    private Filed voided(Year year, EstateIncome asked, InflationIndex inflation, boolean fullForeignRoom) {
        var filed =
                filed(year, asked.toBuilder().amountsDesignated(NOT_DESIGNATED).build(), inflation, fullForeignRoom);
        var warnings = new ArrayList<>(filed.tax().warnings());
        // First, where the return without line 29 puts it.
        warnings.addFirst(Warning.of(year, DESIGNATION_INVALID, List.of(), DESIGNATION_INVALID_MESSAGE));
        return filed.toBuilder()
                .tax(filed.tax().toBuilder().warnings(warnings).build())
                .build();
    }

    static final EstateIncome.Designations NOT_DESIGNATED = EstateIncome.Designations.builder()
            .income(Money.ZERO)
            .taxableCapitalGains(Money.ZERO)
            .build();

    /**
     * The return as filed, with what it doesn't show of its elections.
     *
     * @param designated               line 28's two parts as filed, nil where it's invalid (s. 104(13.3))
     * @param creditableForeignTax     post-line-28 foreign tax kept within s. 20(11)'s 15% limit (before s. 20(12))
     * @param provincialForeignTaxCreditTaken what the provincial foreign tax credit takes off the province's tax
     * @param minimumTaxApplies        whether ITA s. 127.5 minimum tax exceeded regular federal tax
     */
    @Builder(toBuilder = true)
    record Filed(
            GraduatedRateEstateTax tax,
            EstateIncome.Designations designated,
            Money creditableForeignTax,
            Money provincialForeignTaxCreditTaken,
            boolean minimumTaxApplies) {}

    static Warning slipsPastTheIncome(Year year) {
        return Warning.of(year, SLIPS_PAST_THE_INCOME, List.of(), SLIPS_PAST_THE_INCOME_MESSAGE);
    }

    /**
     * The given slips' box 26 refused past what their payouts can be of the trust's income besides the other boxes,
     * before a rule cuts them to its share.
     */
    static void refuseBoxes26PastThePayouts(TaxTables.Federal federal, Year year, EstateIncome asked) {
        var refused = new ArrayList<ValidationError>();
        Rate inclusion = asked.lawChanges().capitalGainsInclusionRate(year, federal.getCapitalGainsInclusionRate());
        boxes26PastThePayouts(asked, inclusion, refused);
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
    }

    /**
     * Each slip's box 26 refused past what its payout can be of the trust's income besides the other boxes: s.
     * 104(13)(a) includes only the trust's income, so of the gains not in box 21 only their taxable part (s. 38(a)),
     * with the other income and what boxes 49, 23 and 25 leave of their kinds (docs/model/estate-tax.md,
     * Readings).
     */
    private static void boxes26PastThePayouts(EstateIncome asked, Rate inclusion, List<ValidationError> refused) {
        var allocations = asked.allocations();
        for (int i = 0; i < allocations.size(); i++) {
            var allocation = allocations.get(i);
            var slip = allocation.slip();
            if (slip == null) {
                continue;
            }
            WorkingMoney most = allocation
                    .capitalGains()
                    .minus(slip.capitalGains())
                    .atLeastZero()
                    .toWorking()
                    .times(inclusion)
                    .plus(allocation
                            .otherIncome()
                            .plus(allocation
                                    .eligibleDividends()
                                    .minus(slip.eligibleDividends())
                                    .atLeastZero())
                            .plus(allocation
                                    .nonEligibleDividends()
                                    .minus(slip.nonEligibleDividends())
                                    .atLeastZero())
                            .plus(allocation
                                    .foreignIncome()
                                    .minus(slip.foreignIncome())
                                    .atLeastZero())
                            .toWorking());
            if (slip.otherIncome().toWorking().isGreaterThan(most)) {
                refused.add(ValidationError.of(
                        "allocations[" + i + "].slip.otherIncome",
                        "must not be more than the allocation's other income, the taxable part of its capital gains"
                                + " past box 21 and what boxes 49, 23 and 25 leave of their kinds"));
            }
        }
    }

    static EstateIncome asItsSlips(EstateIncome asked) {
        return asked.toBuilder()
                .allocations(asked.allocations().stream()
                        .map(EstateAllocation::asItsSlip)
                        .toList())
                .build();
    }

    /**
     * What of line 27 a line 29 given leaves neither claimed (s. 104(6)(b), "the amount that the trust claims not
     * exceeding" A − B) nor designated (line 28 as given): still in the beneficiaries' income (s. 104(13)) and so the
     * trust's too; nil where line 29 is left out, claimed in full. Refused below what s. 75(2) makes a contributor's,
     * none of the trust's income to claim; past line 27 less line 28 it is refused only where line 28 is valid
     * ({@link #lineTwentyNinePastLineTwentyEight}).
     */
    private static Money notClaimed(
            EstateIncome income, Money lineTwentySeven, Money deemed, List<ValidationError> refused) {
        Money claimed = income.incomeAllocations();
        if (claimed == null) {
            return Money.ZERO;
        }
        if (claimed.isLessThan(deemed)) {
            refused.add(ValidationError.of(
                    "incomeAllocations", "must not be less than what s. 75(2) makes a contributor's"));
        }
        // Nil past line 27 less line 28: s. 104(13.3)'s test reads the year "without reference to this subsection",
        // line 28 standing, with which s. 104(13.1) D and s. 104(13.2)(ii) leave line 29 at most what it leaves of line
        // 27; past that, refused where line 28 is valid, else claimed as given (voided).
        return lineTwentySeven.minus(designatedTotal(income)).minus(claimed).atLeastZero();
    }

    private static Money designatedTotal(EstateIncome income) {
        var given = income.amountsDesignated();
        return given != null ? given.total() : Money.ZERO;
    }

    /**
     * A line 29 given past line 27 less a valid line 28: s. 104(13.1)'s D and s. 104(13.2)'s (ii) are "the amount
     * deducted under subsection 104(6)", so line 28 is at most what line 29 leaves of line 27. A line 28 s. 104(13.3)
     * voids is no designation, so bounds nothing.
     */
    private static void lineTwentyNinePastLineTwentyEight(
            EstateIncome income, Money lineTwentySeven, List<ValidationError> refused) {
        Money claimed = income.incomeAllocations();
        if (claimed != null && claimed.isGreaterThan(lineTwentySeven.minus(designatedTotal(income)))) {
            refused.add(ValidationError.of(
                    "incomeAllocations",
                    "must not be more than line 27, the income paid out that s. 104(6)(b) deducts, less line 28"));
        }
    }

    /**
     * Line 34 as given, whole: s. 111(1)(a) deducts "such portion as the taxpayer may claim" with no limit to the
     * year's income (docs/model/estate-tax.md, How it works: line 34's claim past income); else the non-capital losses
     * the year may claim, within what net income less line 35 leaves.
     */
    private static Money nonCapitalLossDeduction(
            EstateIncome income, Money carriedNonCapitalLosses, Money net, Money netCapitalLossDeduction) {
        Money given = income.nonCapitalLossDeduction();
        return given != null
                ? given
                : carriedNonCapitalLosses.min(net.minus(netCapitalLossDeduction).atLeastZero());
    }

    /**
     * T3 lines 1 to 27: the trust's total income, the carrying charges (s. 20(1)(c)) and what the allocations take
     * of it, with the gross-up of the dividends it keeps (s. 82(1)(b)).
     */
    static Lines lines(TaxTables.Federal federal, Year year, EstateIncome asked, Rate share) {
        var income = share.compareTo(Rate.ONE) == 0 ? asked : PayoutWithinIncome.paidOut(asked, share);
        var grossUp = federal.getDividendGrossUp();
        var onItsLines = income.allocations().stream()
                .map(EstateAllocation::onTheTrustsLines)
                .toList();
        var allocated = onItsLines.stream().reduce(EstateAllocation.builder().build(), EstateAllocation::plus);
        // Dividends designated keep their gross-up and credit for the beneficiary (s. 104(19)), at the cent as the
        // return designates them; the estate's are the rest, a part paid but not designated among them (s. 82(1)(b)).
        var designated = onItsLines.stream().map(EstateAllocation::designated).toList();
        Money keptEligible = income.eligibleDividends()
                .minus(Money.sum(
                        designated.stream().map(DividendsDesignated::eligible).toList()));
        Money keptNonEligible = income.nonEligibleDividends()
                .minus(Money.sum(designated.stream()
                        .map(DividendsDesignated::nonEligible)
                        .toList()));
        Money eligible = keptEligible
                .times(Rate.ONE.plus(grossUp.getEligibleRate()))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money nonEligible = keptNonEligible
                .times(Rate.ONE.plus(grossUp.getNonEligibleRate()))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money actual = income.eligibleDividends().plus(income.nonEligibleDividends());
        // The inclusion rate in force (a stress case's change, with its lower rate on the gains the estate keeps: the
        // 2024 proposal's s. 38.01, its A less B); losses of other years are carried at the law's and used at the
        // year's. No gain here has a day of its own, so each is rated on the year's last day, which the calendar year
        // it ends in gives, a change taking effect on a January 1 (docs/model/estate-tax.md, Indexing and years).
        var law = income.lawChanges();
        Rate lawRate = federal.getCapitalGainsInclusionRate();
        Rate inclusion = law.capitalGainsInclusionRate(year, lawRate);
        // What s. 75(2) makes a contributor's: its gain is the person's whole, among those reported (T4013) but none of
        // the trust's own, which s. 38 and s. 3(b) net alone, a loss of its own staying its net capital loss beside it
        // (s. 111(8)), and none of its income among what s. 104(6) deducts.
        var persons = onItsLines.stream()
                .filter(EstateAllocation::deemedIncomeOfThePerson)
                .reduce(EstateAllocation.builder().build(), EstateAllocation::plus);
        // A contributor's loss is reported among the gains too ("must still report the amount", T4013) and is no more
        // the trust's than a gain: its own are what's reported less s. 75(2)'s, a loss with its sign. Paid out, a loss
        // is nothing (onTheTrustsLines).
        Money personsReported = Money.sum(income.allocations().stream()
                .filter(EstateAllocation::deemedIncomeOfThePerson)
                .map(EstateAllocation::capitalGains)
                .toList());
        Money ownGains = income.capitalGains().minus(personsReported);
        Money ownTaxableGains = ownGains.atLeastZero()
                .toWorking()
                .times(inclusion)
                .minus(law.capitalGainsReduction(year, income.capitalGains().minus(allocated.capitalGains())))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money personsGains = persons.capitalGains().times(inclusion).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money taxableGains = ownTaxableGains.plus(personsGains);
        Money allocatedGains = allocated.capitalGains().times(inclusion).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // s. 104(13.1), (13.2) and (21) designate only of the trust's own, paid to the others.
        Money othersGains = allocatedGains.minus(personsGains);
        Money othersOtherIncome = allocated.otherIncome().minus(persons.otherIncome());
        Money total = taxableGains
                .plus(actual)
                .plus(income.investmentIncome())
                .plus(income.foreignIncome())
                .plus(income.otherIncome());
        // Schedule 9: taxable capital gains, actual dividends and other income paid or payable (line 27).
        Money allocations = allocatedGains
                .plus(allocated.eligibleDividends())
                .plus(allocated.nonEligibleDividends())
                .plus(allocated.otherIncome())
                .plus(allocated.foreignIncome());
        Money grossUps = eligible.plus(nonEligible).minus(keptEligible).minus(keptNonEligible);
        // What s. 75(2) makes a contributor's isn't the estate's income: off it whole, none of it in B.
        Money deemed = onItsLines.stream()
                .filter(EstateAllocation::deemedIncomeOfThePerson)
                .map(a -> a.income(inclusion))
                .reduce(WorkingMoney.ZERO, WorkingMoney::plus)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // Foreign tax goes with the foreign income designated to beneficiaries, in proportion (s. 104(22); T3 guide,
        // Schedule 9 line 934); on what the estate keeps, up to 15% of it is credited, the rest deducted (s. 20(11)),
        // as an individual's.
        Money keptForeign = income.foreignIncome().minus(allocated.foreignIncome());
        Money keptForeignTax = income.foreignIncome().isPositive()
                ? income.foreignTaxPaid().times(Ratio.of(keptForeign, income.foreignIncome()))
                : income.foreignTaxPaid();
        Money creditableForeignTax = keptForeignTax.min(keptForeign
                .times(federal.getForeignTaxCredit().getPropertyIncomeLimitRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        Money foreignTaxDeduction = keptForeignTax.minus(creditableForeignTax);
        Money foreignTaxDeducted = requireNonNullElse(income.foreignNonBusinessIncomeTaxDeducted(), Money.ZERO);
        // s. 20(1)(c): the interest comes off before s. 104(6).
        Money beforeAllocations =
                total.minus(foreignTaxDeduction).minus(foreignTaxDeducted).minus(income.carryingCharges());
        return Lines.builder()
                .income(income)
                .share(share)
                .inclusion(inclusion)
                .keptEligible(keptEligible)
                .keptNonEligible(keptNonEligible)
                .eligible(eligible)
                .nonEligible(nonEligible)
                .actual(actual)
                .ownGains(ownGains)
                .ownTaxableGains(ownTaxableGains)
                .taxableGains(taxableGains)
                .allocatedGains(allocatedGains)
                .othersGains(othersGains)
                .othersOtherIncome(othersOtherIncome)
                .total(total)
                .allocations(allocations)
                .grossUps(grossUps)
                .deemed(deemed)
                .keptForeign(keptForeign)
                .creditableForeignTax(creditableForeignTax)
                .foreignTaxDeduction(foreignTaxDeduction)
                .foreignNonBusinessIncomeTaxDeducted(foreignTaxDeducted)
                .beforeAllocations(beforeAllocations)
                .build();
    }

    /**
     * @param income       the trust's income, its payouts at the part of each that is of its income
     * @param share        that part of each payout but s. 75(2)'s
     * @param allocations  Schedule 9's line 27: taxable capital gains, actual dividends and other income paid or
     *     payable
     * @param grossUps     line 31: the gross-up of the dividends the trust keeps
     * @param deemed       what s. 75(2) makes a contributor's among the allocations, none of the trust's income
     * @param steps        the lines worked to find the share, where the payouts pass the income (withinIncome)
     */
    @Builder(toBuilder = true)
    record Lines(
            EstateIncome income,
            Rate share,
            Rate inclusion,
            Money keptEligible,
            Money keptNonEligible,
            Money eligible,
            Money nonEligible,
            Money actual,
            Money ownGains,
            Money ownTaxableGains,
            Money taxableGains,
            Money allocatedGains,
            Money othersGains,
            Money othersOtherIncome,
            Money total,
            Money allocations,
            Money grossUps,
            Money deemed,
            Money keptForeign,
            Money creditableForeignTax,
            Money foreignTaxDeduction,
            Money foreignNonBusinessIncomeTaxDeducted,
            Money beforeAllocations,
            boolean cut,
            int steps) {

        /** The trust's income before s. 104(6) less what's paid out of it, negative where the payouts pass it. */
        Money incomeLeft() {
            return beforeAllocations.minus(allocations).plus(grossUps);
        }
    }

    /**
     * Net income less the losses of other years, not below nil. A net capital loss claimed past net income becomes no
     * non-capital loss: s. 111(8)'s F is the s. 3(c) amount, before s. 104(6), which takes the income paid out off the
     * trust's income itself (its (b): of the income "determined without reference to this subsection"), and of s.
     * 104(6) only (a.4)'s deduction counts toward a loss (E(a.1)); the claim is at most the s. 3(b) gains (s.
     * 111(1.1)(a)(i); docs/model/estate-tax.md, Readings).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(8)", name = "Net capital loss and non-capital loss")
    static Money taxableIncome(Money net, Money netCapitalLossDeduction, Money nonCapitalLossDeduction) {
        return net.minus(netCapitalLossDeduction).minus(nonCapitalLossDeduction).atLeastZero();
    }

    /**
     * The gift claim's search's shape: the tax is never below nil; it moves at most a dollar a dollar of claim (the
     * credits take off at most 33% federally and a province's rate with its surtax, the foreign tax credit's room
     * moving with them at most as much again); and its lines' cents leave it at most ten cents off that. It doesn't
     * jump ({@link #leastTaxClaim}).
     */
    private static final Optimum.Shape GIFT_CLAIM_SHAPE = Optimum.Shape.builder()
            .noise(WorkingMoney.of(new BigDecimal("0.10")))
            .steepest(BigDecimal.ONE)
            .floor(WorkingMoney.ZERO)
            .tieOrder(Optimum.TieOrder.SMALLEST_X)
            .build();

    /** The gift claim search's evaluations at most. */
    static final int GIFT_CLAIM_LIMIT = 10_000;

    /**
     * The gifts a return leaving its claim out claims, by {@link T3Policy.DonationsClaimed#LEAST_TAX}: none with no
     * limit, else the credits' search, warning where it doesn't settle.
     */
    private static Money leastTaxGifts(Credits credits, Money limit, Year year, List<Warning> warnings) {
        if (!limit.isPositive()) {
            return Money.ZERO;
        }
        var leastTax = credits.leastTaxClaim(limit);
        if (!leastTax.convergence().settled()) {
            warnings.add(Solver.GIFT_CLAIM.notSettled(year, List.of(), leastTax.convergence()));
        }
        return leastTax.value();
    }

    /**
     * The whole-cent claim in [0, {@code most}] at which the tax is least, and of those the least, on {@link
     * Optimum#lowestLevelled}. The tax is piecewise linear in the claim but for the lines' cents, and not monotone: the
     * province's foreign tax credit's room can be its tax before credits the gifts no longer reduce, so a gift may only
     * shrink it, the tax V-shaped there. Its level is three figures in order: the federal regular gift credit (Schedule
     * 11, s. 118.1 within the tax on taxable income, s. 118.92) and the negated minimum amount (s. 127.51, read through
     * the uncapped s. 118.1(3) formula credit under s. 127.531(c), or nil where minimum tax is lifted and no carryover
     * is available), which together determine every federal line and never fall as the claim grows; then the province's
     * figure (ProvincialTrustTax.Tax), which its tax reads the claim through, the federal lines held still, and which
     * never falls as it grows. So two claims at one level have every claim between them at the same tax, and a stretch
     * where the claim no longer moves the tax (credits capped at regular tax and minimum amount nil, or a province's
     * tax floored) is closed whole.
     *
     * <p>The tax doesn't jump where the minimum tax starts or stops applying, whether or not that moves one way as the
     * claim grows (the tax otherwise falls with the gift credit faster than the minimum amount, s. 127.531, until the
     * dividend tax credit floors it): the federal tax is the greater of the two (s. 127.5), and what a province adds or
     * takes off for it reads only the federal figures, its carryover a share of the federal carryover applied
     * (ProvincialTrustTax). That carryover is nil wherever the minimum tax applies: a carryover applied takes the tax
     * before the foreign tax credit down to the minimum amount at most (s. 120.2(1)), so the tax otherwise is at least
     * the minimum amount less the foreign tax credit claimed, which the special foreign tax credit is at least (s.
     * 127.54(2): the greater of what s. 126 allows and its own), so at least the minimum tax (s. 127.5(a)): no excess.
     */
    static Solved<Money> leastTaxClaim(Function<Money, Optimum.Levelled> taxAt, Money most) {
        return Optimum.lowestLevelled(taxAt, Money.ZERO, most, GIFT_CLAIM_SHAPE, GIFT_CLAIM_LIMIT);
    }

    /**
     * Schedule 11's credits from line 17 on and the province's, on a claim of gifts: the claim is the estate's (s.
     * 118.1(3), "such amount as the individual claims"), the rest carried forward (s. 118.1(1) "total charitable
     * gifts").
     */
    @Builder
    private record Credits(
            TaxTables.Federal federal,
            TrustRates rates,
            boolean minimumTaxLifted,
            ProvincialTrustTax trust,
            Year year,
            TrustTaxationYears taxationYears,
            InflationIndex inflation,
            Money taxable,
            Money net,
            Money taxOnTaxableIncome,
            Money dividendTaxCredit,
            ProvincialTrustTax.TrustIncome provincialIncome,
            Money creditableForeignTax,
            Money federalForeignTaxRoom,
            Claim foreignTaxCreditClaimed,
            Money foreignIncome,
            Money foreignShareDeductions,
            Ratio foreignShare,
            T3Schedule12.Base minimumTaxBase,
            Claim carryoverClaimed) {

        private static final ProvincialTrustTax.ForeignTax NO_FOREIGN_TAX = ProvincialTrustTax.ForeignTax.builder()
                .nonBusinessIncomeTax(Money.ZERO)
                .federalAllowed(Money.ZERO)
                .specialCredit(Money.ZERO)
                .foreignIncome(Money.ZERO)
                .foreignShareDeductions(Money.ZERO)
                .build();

        /**
         * The whole-cent claim that leaves the year's tax, federal and provincial, least, and of those the least, so
         * the most carries forward (docs/model/estate-tax.md, Conventions): binary search when neither foreign tax,
         * minimum tax carryover nor minimum tax can apply (tax is monotonically non-increasing in the claim), else
         * {@link T3Return#leastTaxClaim} over the claims in cents to the limit.
         */
        Solved<Money> leastTaxClaim(Money limit) {
            if (creditableForeignTax.isZero()
                    && minimumTaxBase.carryovers().claimableTotal().isZero()
                    && (rates == TrustRates.GRADUATED
                            || minimumTaxLifted
                            || minimumTaxBase
                                    .minimumAmount(federal.getMinimumTax(), Money.ZERO)
                                    .isZero())) {
                var noMinimumTax = ProvincialTrustTax.FederalMinimumTax.builder()
                        .excess(Money.ZERO)
                        .carryoverApplied(Money.ZERO)
                        .rate(federal.getMinimumTax().getTaxRate())
                        .build();
                Money atZero = monotoneTax(Money.ZERO, noMinimumTax);
                Money atLimit = monotoneTax(limit, noMinimumTax);
                if (!atLimit.isLessThan(atZero)) {
                    return Solved.of(
                            Money.ZERO,
                            Convergence.builder()
                                    .measure(Convergence.Measure.UNEXPLORED)
                                    .steps(2)
                                    .limit(64)
                                    .missed(Money.ZERO)
                                    .build());
                }
                return Threshold.least(
                        Money.CENT, limit, x -> !monotoneTax(x, noMinimumTax).isGreaterThan(atLimit), 64);
            }
            return T3Return.leastTaxClaim(
                    claim -> {
                        var credited = on(claim);
                        return Optimum.Levelled.builder()
                                .value(credited.tax().toWorking())
                                .level(List.of(
                                        credited.donationCredit(),
                                        credited.minimumTaxLevel(),
                                        credited.provincialDonationsLevel()))
                                .tooth(Money.ZERO)
                                .build();
                    },
                    limit);
        }

        private Money monotoneTax(Money claimed, ProvincialTrustTax.FederalMinimumTax noMinimumTax) {
            Money rawDonationCredit =
                    rates.donationCredit(federal, claimed, taxable, net).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money donationCredit = rawDonationCredit.min(taxOnTaxableIncome);
            Money federalTax = taxOnTaxableIncome
                    .minus(donationCredit)
                    .minus(dividendTaxCredit)
                    .atLeastZero();
            var provincial = trust.tax(year, inflation, provincialIncome, claimed, NO_FOREIGN_TAX, noMinimumTax);
            return federalTax.plus(provincial.amounts().tax());
        }

        Credited on(Money claimed) {
            // s. 118.1(3): the formula credit, uncapped; s. 127.531(c) allows 4/5 of it against minimum tax even where
            // it exceeds regular tax on taxable income (docs/model/estate-tax.md, Readings).
            Money rawDonationCredit =
                    rates.donationCredit(federal, claimed, taxable, net).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            // s. 118.92: the gift credit (s. 118.1) comes off before the dividend tax credit (s. 121), so it is at most
            // the tax on taxable income; Schedule 11 takes the dividend credit first (line 17 at most line 13 less line
            // 16), and the Act is followed (docs/model/estate-tax.md, Readings).
            Money donationCredit = rawDonationCredit.min(taxOnTaxableIncome);
            Money beforeForeignTaxCredit = taxOnTaxableIncome
                    .minus(donationCredit)
                    .minus(dividendTaxCredit)
                    .atLeastZero();
            // Schedule 11 line 20: the carryover, down to the minimum amount (s. 120.2(1)).
            Money minimumAmount = minimumTaxBase.minimumAmount(federal.getMinimumTax(), rawDonationCredit);
            Money minimumTaxLevel = minimumTaxLifted
                            && minimumTaxBase.carryovers().claimableTotal().isZero()
                    ? Money.ZERO
                    : minimumAmount.negate();
            Money carryoverApplied =
                    minimumTaxBase.carryoverApplied(carryoverClaimed, minimumAmount, beforeForeignTaxCredit);
            // The amount deductible under s. 126(1) (Form T3 FFT): the lesser of (a) the non-business-income tax and
            // (b) the share of s. 126(7)'s tax otherwise payable (after the gift credit and the carryover, before the
            // dividend credit), with no other cap; s. 127.54(2)(a), s. 120.2(3)(c)(ii) and the province's credit read
            // it, whatever is claimed.
            Money otherwisePayable = taxOnTaxableIncome
                    .minus(donationCredit)
                    .minus(carryoverApplied)
                    .atLeastZero();
            Money creditLimit = creditableForeignTax.min(otherwisePayable.times(foreignShare));
            // Schedule 11 line 11180, the amount deducted: the claim up to what is deductible, and no more than the
            // tax left for it to come off, after the dividend credit and the carryover (a non-refundable credit gives
            // no refund). Measured for CREDIT_FIRST, line 11180 alone takes the whole foreign tax as its room, to show
            // what the federal credit could take; the rest of the return (the tax, so the gift claim, the minimum tax
            // test and the province's) reads the credit as filed, on the foreign tax the deduction leaves, so the
            // measuring return is the filed one at every deduction but for that line.
            Money afterCarryover = beforeForeignTaxCredit.minus(carryoverApplied);
            Money foreignTaxCredit = deducted(federalForeignTaxRoom, otherwisePayable, afterCarryover);
            Money filedForeignTaxCredit = deducted(creditableForeignTax, otherwisePayable, afterCarryover);
            Money regularTax = afterCarryover.minus(filedForeignTaxCredit).atLeastZero();
            var minimumTax = T3Schedule12.of(
                    federal,
                    taxationYears,
                    minimumTaxBase,
                    T3Schedule12.Credits.builder()
                            .minimumAmount(minimumAmount)
                            .carryoverApplied(carryoverApplied)
                            .federalForeignTaxDeductible(creditLimit)
                            .taxBeforeForeignTaxCredit(afterCarryover)
                            .build());
            Money minimumTaxExcess = minimumTaxLifted
                    ? Money.ZERO
                    : rates.federalTax(regularTax, minimumTax).minus(regularTax);
            Money federalTax = regularTax.plus(minimumTaxExcess);
            var provincial = trust.tax(
                    year,
                    inflation,
                    provincialIncome,
                    claimed,
                    ProvincialTrustTax.ForeignTax.builder()
                            .nonBusinessIncomeTax(creditableForeignTax)
                            .federalAllowed(creditLimit)
                            .specialCredit(minimumTax.specialForeignTaxCredit())
                            .foreignIncome(foreignIncome)
                            .foreignShareDeductions(foreignShareDeductions)
                            .build(),
                    ProvincialTrustTax.FederalMinimumTax.builder()
                            .excess(minimumTaxExcess)
                            .carryoverApplied(carryoverApplied)
                            .rate(federal.getMinimumTax().getTaxRate())
                            .build());
            return Credited.builder()
                    .donationCredit(donationCredit)
                    .minimumTaxLevel(minimumTaxLevel)
                    .foreignTaxCredit(foreignTaxCredit)
                    .federalTax(federalTax)
                    .minimumTax(minimumTax)
                    .minimumTaxApplies(minimumTaxExcess.isPositive())
                    .provincial(provincial.amounts())
                    .provincialForeignTaxCreditTaken(provincial.foreignTaxCreditTaken())
                    .provincialDonationsLevel(provincial.donationsLevel())
                    .build();
        }

        /** Line 11180 with the credit's room {@code room}: the claim, or all, up to the room, the limit and the tax. */
        private Money deducted(Money room, Money otherwisePayable, Money afterCarryover) {
            Money atMost = room.min(otherwisePayable.times(foreignShare)).min(afterCarryover.atLeastZero());
            return switch (foreignTaxCreditClaimed) {
                case Claim.Given(var given) -> given.min(atMost);
                case Claim.LeftOut _ -> atMost;
            };
        }
    }

    @Builder
    private record Credited(
            Money donationCredit,
            Money minimumTaxLevel,
            Money foreignTaxCredit,
            Money federalTax,
            T3Schedule12 minimumTax,
            boolean minimumTaxApplies,
            PersonalTaxEngine.ProvincialEstateTax provincial,
            Money provincialForeignTaxCreditTaken,
            Money provincialDonationsLevel) {

        Money tax() {
            return federalTax.plus(provincial.tax());
        }
    }

    /**
     * The slip as its type of beneficiary has it (box 18): a corporation's without the dividends' taxable amounts and
     * credits, which T4013 fills only "if the beneficiary is an individual or a trust (other than a registered
     * charity)" (boxes 32, 39, 50 and 51), s. 82(1)(b)'s gross-up and s. 121's credit being an individual's.
     */
    private static EstateT3Slip asItsBeneficiaryHasIt(EstateAllocation allocation, EstateT3Slip slip) {
        if (allocation.beneficiaryCode().grossedUp()) {
            return slip;
        }
        return slip.toBuilder()
                .taxableEligibleDividends(Money.ZERO)
                .eligibleDividendTaxCredit(Money.ZERO)
                .taxableNonEligibleDividends(Money.ZERO)
                .nonEligibleDividendTaxCredit(Money.ZERO)
                .build();
    }

    /**
     * The T3 slip's boxes (CRA, "How to fill out the T3 slip"): dividends grossed up and credited at the federal rates;
     * every kind less what line 28 designated to keep in the trust (s. 104(13.1), (13.2)); box 21 the gains s. 104(21)
     * designates, held to the trust's net taxable capital gains (s. 104(21)(d)) in proportion, less the s. 104(13.2)
     * amount (its (b)), the taxable part of the gains past it in box 26. What s. 75(2) makes a contributor's is
     * reported as theirs whole (T4013), none of it designated: its gains and other income as they are, its foreign
     * income net of its tax, with none of the tax.
     */
    @RequiredArgsConstructor
    private static final class Slips {

        private final TaxTables.Federal federal;
        private final Year year;
        private final EstateIncome income;
        private final Rate inclusion;
        private final Rational gainsForDesignation;
        private final Money netTaxableGains;

        private EstateT3Slip slip(EstateAllocation allocation, SlipAfterDesignation after) {
            var grossUp = federal.getDividendGrossUp();
            var credit = federal.getDividendTaxCredit();
            if (allocation.deemedIncomeOfThePerson()) {
                var designated = allocation.designated();
                Money actualEligible = designated.eligible();
                Money actualNonEligible = designated.nonEligible();
                Money eligible = actualEligible
                        .times(Rate.ONE.plus(grossUp.getEligibleRate()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money nonEligible = actualNonEligible
                        .times(Rate.ONE.plus(grossUp.getNonEligibleRate()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                return EstateT3Slip.builder()
                        .name(allocation.name())
                        .recipientId(allocation.recipientId())
                        .deemedIncomeOfThePerson(true)
                        // A loss s. 75(2) makes the person's, whole and "in brackets" on a slip of its own (T4013).
                        .capitalGains(allocation.capitalGains())
                        .eligibleDividends(actualEligible)
                        .taxableEligibleDividends(eligible)
                        .eligibleDividendTaxCredit(eligible.minus(actualEligible)
                                .times(credit.getEligible().grossUpCreditRate(year))
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .nonEligibleDividends(actualNonEligible)
                        .taxableNonEligibleDividends(nonEligible)
                        .nonEligibleDividendTaxCredit(nonEligible
                                .minus(actualNonEligible)
                                .times(credit.getNonEligible().grossUpCreditRate(year))
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .otherIncome(allocation.otherIncome())
                        .dividendsNotDesignated(designated.notDesignated())
                        // s. 75(2)'s less its foreign tax, which comes off in computing it (s. 20(11), (12)): no credit
                        // is
                        // the person's, s. 104(22.1) deeming tax paid only on s. 104(13)'s income
                        // (docs/model/trusts.md).
                        .foreignIncome(allocation
                                .foreignIncome()
                                .minus(allocation.foreignTaxPaid())
                                .atLeastZero())
                        // s. 104(22.1) deems paid only the tax on income s. 104(22) designates, which s. 75(2)'s isn't.
                        .foreignTaxPaid(Money.ZERO)
                        .incomePayable(null)
                        .build();
            }
            Rational netTaxableGainsR = Rational.of(netTaxableGains);
            Rational designatedUnderSection21 = gainsForDesignation.isGreaterThan(netTaxableGainsR)
                    ? after.taxableGainsForDesignation().times(netTaxableGainsR).dividedBy(gainsForDesignation)
                    : after.taxableGainsForDesignation();
            // s. 104(13.2)(b): the taxable capital gain s. 104(21) deems theirs, less their s. 104(13.2) amount, nil at
            // least; never more than the gains left in their s. 104(13) amount, so the rest of those is other income.
            Rational designatedTaxableGains =
                    designatedUnderSection21.minus(after.gainsDesignated()).atLeastZero();
            Rational gainsAsOtherIncome = after.remTaxableGains().minus(designatedTaxableGains);
            Money designatedGains = designatedTaxableGains
                    .dividedBy(Rational.of(inclusion.value()))
                    .roundHalfUpCents();
            // Each box's taxable amount and credit worked from its actual amount as the slip reports it, at the cent
            // (the
            // form computes box 50 from box 49, box 32 from box 23), so the slip and the beneficiary's T1 read one
            // figure.
            Money actualEligible = after.box49Eligible();
            Money actualNonEligible = after.box23NonEligible();
            Money eligible = actualEligible
                    .times(Rate.ONE.plus(grossUp.getEligibleRate()))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money nonEligible = actualNonEligible
                    .times(Rate.ONE.plus(grossUp.getNonEligibleRate()))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money preNotDesignated = allocation.designated().notDesignated();
            Money dividendsNotDesignated = after.remOther()
                    .min(Rational.of(preNotDesignated))
                    .plus(after.undesignatedDividendFractions())
                    .roundHalfUpCents();
            Money box25Foreign = after.box25Foreign();
            return EstateT3Slip.builder()
                    .name(allocation.name())
                    .recipientId(allocation.recipientId())
                    .deemedIncomeOfThePerson(false)
                    .capitalGains(designatedGains)
                    .eligibleDividends(actualEligible)
                    .taxableEligibleDividends(eligible)
                    .eligibleDividendTaxCredit(eligible.minus(actualEligible)
                            .times(credit.getEligible().grossUpCreditRate(year))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .nonEligibleDividends(actualNonEligible)
                    .taxableNonEligibleDividends(nonEligible)
                    .nonEligibleDividendTaxCredit(nonEligible
                            .minus(actualNonEligible)
                            .times(credit.getNonEligible().grossUpCreditRate(year))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .otherIncome(after.remOther()
                            .plus(after.undesignatedFractions())
                            .plus(gainsAsOtherIncome)
                            .roundHalfUpCents())
                    .dividendsNotDesignated(dividendsNotDesignated)
                    .foreignIncome(box25Foreign)
                    .foreignTaxPaid(
                            income.foreignIncome().isPositive()
                                    ? income.foreignTaxPaid().times(Ratio.of(box25Foreign, income.foreignIncome()))
                                    : Money.ZERO)
                    .incomePayable(EstateT3Slip.IncomePayable.of(allocation))
                    .build();
        }
    }

    /**
     * s. 104(6)(b) B(i), until the end of the year of the death s. 104(4)(a) fixes: (A) what's payable to anyone but
     * the individual whose death it is, and in that year (B) the taxable capital gains s. 104(4) included, paid out or
     * not, less what of them (A) counts (docs/model/estate-tax.md, Readings).
     *
     * @param total the year's income before the allocations, without what s. 75(2) makes a contributor's
     */
    private static WorkingMoney notDeductible(EstateIncome income, Rate inclusion, Money total) {
        WorkingMoney toOthers = income.allocations().stream()
                .filter(a -> !a.individualWhoseDeathIsThatDeath() && !a.deemedIncomeOfThePerson())
                .map(a -> a.income(inclusion))
                .reduce(WorkingMoney.ZERO, WorkingMoney::plus);
        WorkingMoney deemed = income.deathDeemedDispositionGains()
                .atLeastZero()
                .toWorking()
                .times(inclusion)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .toWorking();
        WorkingMoney inToOthers =
                toOthers.minus(total.toWorking().minus(deemed)).atLeastZero().min(deemed);
        return toOthers.plus(deemed).minus(inToOthers);
    }
}
