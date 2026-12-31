package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The T1's Step 5, federal tax, from the Act: the non-refundable credits (lines 30000 to 35000), the tax on taxable
 * income, the dividend tax credit (40425) and net federal tax (42000), for one person in 2026.
 *
 * <p>Sources: the Act as stored: s. 117(2), 117.1(1) and (3), 118(1)(c) and the basic personal amount's formula,
 * 118(3), 118(10), 118(11), 121, 248(1) "appropriate percentage"; the T1 General 2025
 * (src/test/resources/forms/t1-2025.txt) for the lines. 2026's indexed amounts as T4127 (122nd edition, January 2026,
 * src/test/resources/forms/t4127-2026-01.txt) and CRA's indexation page (forms/cra-indexation-2026-03.txt) publish
 * them: the brackets $58,523, $117,045, $181,440, $258,482; the basic personal amount $16,452 to $14,829 ($1,623 over
 * $77,042); the age amount $9,208 above $46,432; the Canada employment amount $1,501. s. 118.7 takes the base
 * contributions and premiums payable, each below its maximum here.
 *
 * <p>Facts the law asks that the request can't express: whether a pension (line 11500) is qualified pension income
 * (s. 118(7)), which under 65 decides s. 118(3); the case's is. For a person under 18, the care or supervision paid
 * for them by anyone outside the case and included in a deduction under s. 63, 64 or 118.2 (s. 118.3(1) C(a)(ii)(A),
 * TA 2007 s. 9(12) M): only their own medical expenses' care or supervision is, the rest none.
 */
public final class FederalTaxModel {

    static BigDecimal lowestRate(PersonalTaxCase c) {
        return PersonalReferenceData.federal(c.year()).creditRate();
    }

    static BigDecimal topRate(PersonalTaxCase c) {
        var brackets = PersonalReferenceData.federal(c.year()).brackets();
        return brackets.get(brackets.size() - 1).rate();
    }

    static BigDecimal topUpRate(PersonalTaxCase c) {
        var fed = PersonalReferenceData.federal(c.year());
        return c.year() <= fed.topUpLastYear() ? fed.topUpRate() : BigDecimal.ZERO;
    }

    private static BigDecimal rate(PersonalTaxCase c, int bracket) {
        return PersonalReferenceData.federal(c.year()).brackets().get(bracket).rate();
    }

    static BigDecimal tuitionTransferMax(PersonalTaxCase c) {
        return PersonalReferenceData.federal(c.year()).tuitionTransferMax();
    }

    static BigDecimal basicPersonalAmountMax(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::basicPersonalMax);
    }

    private FederalTaxModel() {}

    /** The gifts claimed, kept with the lines for Ontario and the minimum tax; not a line. */
    private static final String GIFTS_CLAIMED = "GIFTS_CLAIMED";

    /** s. 120.4(3)'s floor, kept with the lines for the foreign credit; not a line. */
    private static final String SPLIT_FLOOR = "SPLIT_FLOOR";

    /** s. 120.4(3)'s (A + B) − C, its floor before any deduction under s. 121 or 126 (D nil); not a line. */
    private static final String SPLIT_FLOOR_BEFORE_DEDUCTIONS = "SPLIT_FLOOR_BEFORE_DEDUCTIONS";

    /**
     * s. 120.4(3)'s B: the lesser of s. 117(2.1)(a)'s Canada workers benefit deemed paid and (b)'s advances. A couple's
     * return has the couple's (CoupleCase); one alone, their own benefit and advances (WorkersBenefitModel).
     */
    static BigDecimal workersBenefitAddBack(PersonalTaxCase c) {
        if (c.settledWorkersBenefitAddBack() != null) {
            return c.settledWorkersBenefitAddBack();
        }
        boolean alone = (c.spouseNetIncome() == null && !c.noSpouseAtYearEnd()) || c.separatedInYear();
        return alone
                ? line(WorkersBenefitModel.single(c)).min(WorkersBenefitModel.advancedWorkersBenefitLimit(c))
                : BigDecimal.ZERO;
    }

    public record Regular(BigDecimal basicFederalTax, BigDecimal credits) {}

    /** The gifts used to determine the s. 118.1(3) amount deducted, as {@link #regularLines} claims them. */
    public static BigDecimal giftsClaimed(PersonalTaxCase c) {
        return new BigDecimal(regularLines(c).get(GIFTS_CLAIMED));
    }

    public static Regular regular(PersonalTaxCase c) {
        var lines = regularLines(c);
        return new Regular(new BigDecimal(lines.get("T1.42900")), new BigDecimal(lines.get("T1.33800")));
    }

    public static Map<String, String> lines(PersonalTaxCase c) {
        return worked(c).lines();
    }

    /**
     * What s. 126(1) allows (T2209 line 3 with line 1 in full): Ontario's s. 21(2) D and the special foreign tax credit
     * (s. 127.54(2)(a)) read the credit "deductible", whatever is claimed.
     */
    static BigDecimal foreignCreditDeductible(PersonalTaxCase c) {
        return worked(c).foreignCreditDeductible();
    }

    /** The claimed credit past what s. 126(1) allows, short of line 1: cut, with its warning and by how much. */
    public static final String PAST_THE_LIMIT = "WARNING.FOREIGN_TAX_CREDIT_PAST_THE_LIMIT";

    /** The return's lines and the foreign tax credit s. 126(1) allows, which no line shows. */
    private record Worked(Map<String, String> lines, BigDecimal foreignCreditDeductible) {}

    private static Worked worked(PersonalTaxCase c) {
        // Its own copy: the regular lines are kept for the case's next ask.
        var lines = new LinkedHashMap<>(regularLines(c));
        lines.remove(GIFTS_CLAIMED);
        BigDecimal splitFloor = new BigDecimal(lines.remove(SPLIT_FLOOR));
        BigDecimal floorBeforeDeductions = new BigDecimal(lines.remove(SPLIT_FLOOR_BEFORE_DEDUCTIONS));
        var regular = new Regular(new BigDecimal(lines.get("T1.42900")), new BigDecimal(lines.get("T1.33800")));
        BigDecimal minimum = MinimumTaxModel.minimumAmount(c, regular.credits());
        lines.putAll(MinimumTaxModel.lines(c, regular.credits()));
        // s. 126(1): the lesser of the non-business-income tax and the foreign share of the tax otherwise payable,
        // which s. 126(7) takes before the dividend credit (s. 121).
        // s. 126(7)'s A takes in s. 120.4(2)'s tax on split income, before s. 121, and after s. 120.2's carryover,
        // which A doesn't name.
        BigDecimal taxOnTaxableIncome = onTheChart(c, PersonalTaxModel.taxableIncome(c));
        BigDecimal splitTax = line(PersonalTaxModel.splitIncome(c).multiply(topRate(c)));
        BigDecimal credits = new BigDecimal(lines.get("T1.35000"));
        // "before making any deduction under any of sections 121, 122.3, 125 to 127.41": s. 120.4(3) keeps that tax at
        // least (A + B) − C, its D (ss. 121 and 126) not yet deducted. s. 117(2.1) adds its amount "except for the
        // purposes of ... Subdivision C", s. 126's, so A's tax is without it; s. 120.4(3)'s B is "the lesser of the
        // amounts determined under paragraphs 117(2.1)(a) and (b)", not the amount added, so in the floor.
        BigDecimal otherwisePayable = taxOnTaxableIncome
                .add(splitTax)
                .subtract(credits)
                .subtract(new BigDecimal(lines.get("T1.40427")))
                .max(floorBeforeDeductions)
                .max(BigDecimal.ZERO);
        BigDecimal room = otherwisePayable.multiply(PersonalTaxModel.foreignShare(c));
        // T2209 line 1, the tax less the s. 20(12) deduction (s. 126(7)(c)), and line 2, the room.
        BigDecimal lineOne = PersonalTaxModel.creditableTax(c);
        // The amount deductible under s. 126(1): the lesser of (a) and (b), with no other cap. Ontario's s. 21(2) D
        // ("deductible ... under subsection 126 (1)"), s. 127.54(2)(a) and s. 120.2(3)(c)(ii) ("amounts deductible
        // under section 126") read it; s. 126(2)(c)(ii) reads the amount "deducted", a distinction the Act makes.
        BigDecimal deductible = line(lineOne.min(room));
        // The amount deducted, line 40500: "such part ... as the taxpayer may claim" (s. 126(1)(a)) up to what is
        // deductible, and no more than the tax left for it to come off, after the dividend tax credit and above s.
        // 120.4(3)'s floor, which s. 126 credits on other income can't cross (a non-refundable credit gives no refund).
        BigDecimal claim = c.foreignTaxCreditClaimed();
        BigDecimal credit = (claim == null ? deductible : claim.min(deductible))
                .min(regular.basicFederalTax().subtract(splitFloor).max(BigDecimal.ZERO));
        lines.put("T1.40500", cents(credit));
        lines.put(
                PAST_THE_LIMIT,
                cents(
                        claim == null || claim.compareTo(lineOne) == 0
                                ? BigDecimal.ZERO
                                : claim.subtract(credit).max(BigDecimal.ZERO)));
        // s. 127.5: the minimum amount less the special foreign tax credit (s. 127.54(2)(a): the credit "deductible")
        // where Division E's tax, after the s. 126 credit claimed and including s. 117(2.1)'s ACWB add-back (s. 127.5
        // is not in s. 117(2.1)'s exceptions), is less.
        BigDecimal minimumLeft =
                minimum.subtract(specialForeignTaxCredit(c, deductible)).max(BigDecimal.ZERO);
        BigDecimal regularAfterForeign = regular.basicFederalTax().subtract(credit);
        // Line 40600, "Line 132 minus line 133": line 42900 less line 40500.
        lines.put("T1.40600", cents(regularAfterForeign.max(BigDecimal.ZERO)));
        BigDecimal minimumTax = minimumLeft
                .subtract(regularAfterForeign)
                .subtract(workersBenefitAddBack(c))
                .max(BigDecimal.ZERO);
        BigDecimal line41700 = regularAfterForeign.add(minimumTax);
        // Line 41700: line 40600 less lines 41000 to 41600 (none the case has), or where the minimum tax is the more,
        // T691's (Part 5, line 41700). Line 42000 adds lines 41500 and 41800 (Step6Model; the case has no line 41800):
        // the model's T1.42000 here is line 42000 before line 41500.
        lines.put("T1.41700", cents(line41700));
        lines.put("T1.42000", cents(line41700));
        return new Worked(lines, deductible);
    }

    /**
     * s. 127.54(2): the greater of (a) the s. 126 credits and (b) the lesser of the foreign taxes, 2/3 of the
     * non-business-income tax (s. 126(7), net of what s. 20(11) and (12) deduct), and 20.5% of the foreign income, the
     * income from the property for which it was paid (s. 127.52(1)(d) changes nothing for interest). A U.S. state's
     * tax on the U.S. social security benefits is in neither: s. 127.54(1) takes the non-business-income taxes "as
     * defined in subsection 126(7)" paid "to the governments of countries other than Canada", and that definition's
     * words never reach a state, which s. 126(6)(a) brings in "For the purposes of this section" (s. 126) alone; where
     * the Act means a political subdivision outside s. 126 it says so (s. 152(4)(b)(iii), s. 161(6.1)(a)). So the
     * benefits aren't foreign income either; the state's tax reaches (a), the s. 126 credit, alone.
     */
    public static BigDecimal specialForeignTaxCredit(PersonalTaxCase c, BigDecimal credit) {
        BigDecimal foreignTaxes = line(PersonalTaxModel.nonBusinessIncomeTax(c)
                .subtract(PersonalTaxModel.foreignTaxDeductedUnder2012(c))
                .max(BigDecimal.ZERO)
                .multiply(BigDecimal.TWO)
                .divide(new BigDecimal("3"), MathContext.DECIMAL128));
        BigDecimal limit = line(PersonalTaxModel.foreignPropertyIncome(c)
                .multiply(PersonalReferenceData.federal(c.year()).minimumTaxRate()));
        return credit.max(foreignTaxes.min(limit));
    }

    static BigDecimal employmentEntitled(PersonalTaxCase c) {
        return c.employmentIncome()
                .min(PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::canadaEmployment));
    }

    static BigDecimal pensionEntitled(PersonalTaxCase c) {
        return PersonalTaxModel.pensionForCredit(c)
                .min(PersonalReferenceData.federal(c.year()).pensionIncomeMax());
    }

    static BigDecimal cppEiEntitled(PersonalTaxCase c) {
        return c.baseCppContributions()
                .add(SelfEmployedCppModel.contributions(c).credit())
                .add(c.eiPremiums());
    }

    static BigDecimal claimedDisability(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        if (fc != null && fc.disabilityAmount() != null) {
            return fc.disabilityAmount();
        }
        return disabilityAmount(c);
    }

    static BigDecimal claimedDependantDisability(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        if (fc != null && fc.disabilityAmountTransferredFromDependant() != null) {
            return fc.disabilityAmountTransferredFromDependant();
        }
        return disabilityFromAllDependants(c);
    }

    static BigDecimal claimedMedical(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        if (fc != null && fc.allowableMedicalExpenses() != null) {
            return fc.allowableMedicalExpenses();
        }
        return medicalExpenseAmount(c);
    }

    static BigDecimal claimedEmployment(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.canadaEmploymentAmount() != null ? fc.canadaEmploymentAmount() : employmentEntitled(c);
    }

    static BigDecimal claimedPension(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.pensionAmount() != null ? fc.pensionAmount() : pensionEntitled(c);
    }

    static BigDecimal claimedAdoption(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.adoptionExpenses() != null ? fc.adoptionExpenses() : adoptionAmount(c);
    }

    static BigDecimal claimedHomeBuyers(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.homeBuyersAmount() != null ? fc.homeBuyersAmount() : homeBuyersAmount(c);
    }

    static BigDecimal claimedCppEi(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.cppEiAmounts() != null ? fc.cppEiAmounts() : cppEiEntitled(c);
    }

    static BigDecimal claimedTuitionFromChild(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.tuitionTransferredFromChild() != null
                ? fc.tuitionTransferredFromChild()
                : c.tuitionFromChild().min(tuitionTransferMax(c));
    }

    static @Nullable BigDecimal explicitGiftsClaim(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.giftsClaimed() != null ? fc.giftsClaimed() : c.giftsClaim();
    }

    private static Map<String, String> regularLines(PersonalTaxCase c) {
        return LastCases.federalLines(c, FederalTaxModel::regularLinesWorked);
    }

    private static Map<String, String> regularLinesWorked(PersonalTaxCase c) {
        // s. 118(4)(a.2): s. 118(1)'s references to income for a year, (1.1)'s H among them, are to the income with no
        // s. 20(1)(ww) deduction.
        BigDecimal basic = basicPersonalAmount(c, PersonalTaxModel.incomeWithoutSplitDeduction(c));
        BigDecimal employment = claimedEmployment(c);
        BigDecimal pension = claimedPension(c);
        // s. 118(2): the income with no s. 20(1)(ww) deduction.
        BigDecimal age = ageAmount(c, c.age(), PersonalTaxModel.ageIncome(c));
        BigDecimal disability = claimedDisability(c);
        BigDecimal adoption = claimedAdoption(c);
        BigDecimal homeBuyers = claimedHomeBuyers(c);
        // s. 118.7 B(a)-(c): base CPP (line 30800), self-employed base CPP (line 31000) and EI premiums (line 31200).
        BigDecimal selfEmployedCpp = SelfEmployedCppModel.contributions(c).credit();
        BigDecimal cppEi = claimedCppEi(c);
        BigDecimal cppClaimed = cppEi.min(c.baseCppContributions());
        BigDecimal seCppClaimed = cppEi.subtract(cppClaimed).min(selfEmployedCpp);
        BigDecimal eiClaimed = cppEi.subtract(cppClaimed).subtract(seCppClaimed).max(BigDecimal.ZERO);
        BigDecimal withoutClaims = basic.add(age)
                .add(disability)
                .add(adoption)
                .add(homeBuyers)
                .add(c.transferFromSpouse())
                .add(cppEi)
                .add(employment)
                .add(pension);
        BigDecimal tax = onTheChart(c, PersonalTaxModel.taxableIncome(c));
        BigDecimal dividendCredit = dividendTaxCredit(PersonalTaxModel.allDividends(c));
        BigDecimal splitNonEligibleCredit = nonEligibleDividendTaxCredit(c, c.splitNonEligibleDividends());
        BigDecimal splitEligibleCredit = eligibleDividendTaxCredit(c, c.splitEligibleDividends());
        BigDecimal splitCredit = splitNonEligibleCredit.add(splitEligibleCredit);
        BigDecimal splitTax = line(PersonalTaxModel.splitIncome(c).multiply(topRate(c)));
        // The caregiver amounts are claimed whatever the tax, so they come before the claims that look for it.
        BigDecimal caregiver = caregiverAmountForChild(c);
        PersonalTaxCase secondParent = PersonalTaxModel.secondDependant(c);
        // s. 118(4)(c): no (d) for a dependant the person (or another) is entitled to deduct (b) for; once (b) is
        // deducted for one dependant, s. 118(4)(a) ends entitlement to (b) for any other dependant.
        BigDecimal adultCaregiver = adultCaregiverAmounts(c, secondParent);
        BigDecimal dependantDisability = claimedDependantDisability(c);
        BigDecimal rate = lowestRate(c);
        // s. 120.4(2) adds the top rate on split income (T1206 line 8 / T1 line 40424); (3) keeps the tax at least
        // A − (C + D) (T1206 line 22 = line 15 − line 21), C the s. 118.3 credits ((2)'s too, line 14), D the
        // dividend credit on the split dividends (line 21; no s. 117(2.1) or s. 126 amount here).
        BigDecimal floor = splitTax.subtract(
                        line(disability.add(dependantDisability).multiply(rate)))
                .subtract(splitCredit)
                .max(BigDecimal.ZERO);
        // s. 118(1)(a) and (b) are claimed whatever the tax ("there may be deducted"), as the case gives the claims.
        BigDecimal dependant = eligibleDependantAmount(c, basic);
        BigDecimal others =
                withoutClaims.add(dependant).add(caregiver).add(adultCaregiver).add(dependantDisability);
        // (e) reads the entitlement to (a), line 30300 the claim ("may be deducted"): (a)'s turns on its facts alone,
        // so
        // a claim of (b) for another dependant leaves it (s. 118(4)(a) limits what is deducted under (a) and (b), not
        // (e)).
        boolean entitledToSpouse = PersonalTaxModel.supportsSpouse(c);
        BigDecimal spouseEntitled =
                entitledToSpouse ? spouseAmount(c, basic, spouseIncome(c), c.spouseInfirm()) : BigDecimal.ZERO;
        BigDecimal spouse = PersonalTaxModel.claimsSpouseAmount(c) ? spouseEntitled : BigDecimal.ZERO;
        // s. 118(1)(e): for an infirm spouse entitled under (a), and for each parent entitled under (b), what (d)
        // would give above statutory (a) or (b) (even if (a) or (b) is declined on line 30300/30400).
        BigDecimal spouseCaregiver = (entitledToSpouse ? caregiverTopUpForSpouse(c, spouseEntitled) : BigDecimal.ZERO)
                .add(adultTopUpAmounts(c, secondParent, basic));
        BigDecimal beforeTuition = others.add(spouse).add(spouseCaregiver);
        // s. 118.92: s. 118.61, then s. 118.5, after the credits above and before s. 118.8 (the transfer is in them
        // here, as Schedule 2's amount; s. 118.61(2)(b)'s list leaves it out).
        BigDecimal computedTuition = tuitionClaimed(
                c,
                tuitionRoom(
                        c,
                        firstFigure(c),
                        splitTax,
                        beforeTuition.subtract(c.transferFromSpouse()),
                        disability,
                        dependantDisability));
        var fc = c.finalReturnClaims();
        BigDecimal tuition = fc != null && fc.tuitionAmount() != null ? fc.tuitionAmount() : computedTuition;
        // s. 118.9, after s. 118.5: the child's s. 118.81 amount, of which (a) caps the credit at $5,000's.
        BigDecimal fromChild = claimedTuitionFromChild(c);
        BigDecimal medical = claimedMedical(c);
        BigDecimal amounts = beforeTuition.add(tuition).add(fromChild).add(medical);
        BigDecimal credits = line(amounts.multiply(rate));
        // The gifts last: they carry forward five years (s. 118.1(1) "total charitable gifts"), so they are claimed
        // only up to the tax the other credits, their top-up and the dividend credit leave above s. 120.4(3)'s floor.
        BigDecimal room =
                tax.add(splitTax).subtract(credits).subtract(dividendCredit).subtract(floor);
        BigDecimal first = rate.multiply(PersonalReferenceData.federal(c.year()).topUpDonationsUpTo());
        // s. 118.1(3) "such amount as the individual claims": a claim given is line 34000 to line 9's limit, whatever
        // the tax can use.
        BigDecimal givenGiftsClaim = explicitGiftsClaim(c);
        BigDecimal claimed = givenGiftsClaim != null
                ? givenGiftsClaim.min(giftsLimit(c))
                : giftsClaimed(c, room.subtract(line(topUp(c, credits, first))));
        if (givenGiftsClaim == null && donationCredit(c, claimed).compareTo(first) < 0) {
            // Within the first $200 the gifts' credit is in s. 118(11)'s F as it is, so its top-up grows with it.
            claimed = giftsClaimed(
                    c, creditWithinTheFirst200(c, credits, room.subtract(topUp(c, credits, BigDecimal.ZERO))));
        }
        BigDecimal gifts = donationCredit(c, claimed);
        BigDecimal topUp = line(topUp(c, credits, gifts));
        BigDecimal nonRefundable = credits.add(gifts).add(topUp);
        BigDecimal carryover = minimumTaxCarryoverDeducted(
                c,
                tax.subtract(nonRefundable).subtract(dividendCredit),
                MinimumTaxModel.carryoverFloor(c, credits, MinimumTaxModel.giftsCredit(donationCredit(c, claimed))));
        // Past the carryover's room the tax is s. 120.4(2)'s and more, at least the floor already.
        BigDecimal basicFederalTax = tax.add(splitTax)
                .subtract(nonRefundable)
                .subtract(dividendCredit)
                .max(BigDecimal.ZERO)
                .max(floor)
                .subtract(carryover);
        var lines = new LinkedHashMap<String, String>();
        lines.put(SPLIT_FLOOR, cents(floor));
        lines.put(
                SPLIT_FLOOR_BEFORE_DEDUCTIONS,
                cents(splitTax.add(workersBenefitAddBack(c))
                        .subtract(line(disability.add(dependantDisability).multiply(rate)))));
        lines.put("T1.30000", cents(basic));
        boolean hasChildDisability =
                (c.childAge() != null && c.childDisabled()) || (c.secondChildAge() != null && c.secondChildDisabled());
        if (c.spouseNetIncome() != null) {
            lines.put("T1.30300", cents(spouse));
            lines.put("T1.30425", cents(spouseCaregiver));
            lines.put("T1.30450", cents(adultCaregiver));
            lines.put("T1.31800", cents(dependantDisability));
            lines.put("T1.32600", cents(c.transferFromSpouse()));
        } else if (c.adultDependantIncome() != null || c.secondAdultDependantIncome() != null) {
            lines.put("T1.30425", cents(spouseCaregiver));
            lines.put("T1.30450", cents(adultCaregiver));
            lines.put("T1.31800", cents(dependantDisability));
        } else if (hasChildDisability || dependantDisability.signum() > 0) {
            lines.put("T1.31800", cents(dependantDisability));
        }
        lines.put("T1.30100", cents(age));
        if (PersonalTaxModel.hasChild(c)
                || c.adultDependantIncome() != null
                || c.secondAdultDependantIncome() != null
                || dependant.signum() > 0) {
            lines.put("T1.30400", cents(dependant));
            lines.put("T1.30500", cents(caregiver));
        }
        lines.put("T1.31600", cents(disability));
        lines.put("T1.30800", cents(cppClaimed));
        lines.put("T1.31000", cents(seCppClaimed));
        lines.put("T1.31200", cents(eiClaimed));
        lines.put("T1.31260", cents(employment));
        lines.put("T1.31270", cents(homeBuyers));
        lines.put("T1.31300", cents(adoption));
        lines.put("T1.32300", cents(tuition));
        lines.put("T1.32400", cents(fromChild));
        lines.put("T1.31400", cents(pension));
        lines.put("T1.33200", cents(medical));
        lines.put("T1.33500", cents(amounts));
        lines.put("T1.33800", cents(credits));
        lines.put("T1.34900", cents(gifts));
        lines.put(GIFTS_CLAIMED, claimed.toPlainString());
        lines.put("T1.34990", cents(topUp));
        lines.put("T1.35000", cents(nonRefundable));
        // T1206 line 8 / T1 line 40424 is gross federal tax on split income; T1 line 40425 is the full dividend tax
        // credit across all taxable dividends (regular and split combined), while T1206 lines 19 to 22 compute the
        // split dividend tax credit and s. 120.4(3) floor (A − (C + D)) that line 42900 reads.
        lines.put("T1.40424", cents(splitTax));
        // Line 40400, "Line 119 plus line 120": the chart's tax on taxable income (line 76, at the cent) and line
        // 40424.
        lines.put("T1.40400", cents(line(tax).add(splitTax)));
        lines.put("T1.40425", cents(dividendCredit));
        lines.put("T1206.8", cents(splitTax));
        lines.put("T1206.19", cents(splitNonEligibleCredit));
        lines.put("T1206.20", cents(splitEligibleCredit));
        lines.put("T1206.21", cents(splitCredit));
        lines.put("T1206.22", cents(floor));
        lines.put("T1.40427", cents(carryover));
        lines.put("T1.42900", cents(basicFederalTax));
        lines.put("T1.42000", cents(basicFederalTax));
        return lines;
    }

    /**
     * Line 40427, s. 120.2(1): of the minimum tax carried in (T691 Part 8 line 1, the seven years before's, (a)), the
     * amount claimed, no more than (b): the tax but for s. 120.2, s. 120 and s. 120.4(2), without s. 126, so the tax on
     * taxable income less the non-refundable credits and the whole dividend credit (s. 121, the split dividends' too:
     * T691 Part 8 line 9 takes T1206's tax on split income out of line 40400), less the minimum amount (s. 127.51, in
     * the year of death too: s. 127.55(c) switches off s. 127.5 alone). Past the carryover, refused
     * (PersonalTaxModel.refusals).
     */
    private static BigDecimal minimumTaxCarryoverDeducted(
            PersonalTaxCase c, BigDecimal taxWithoutSplitIncome, BigDecimal minimumAmount) {
        if (c.minimumTaxCarryover().signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal room = taxWithoutSplitIncome
                .max(BigDecimal.ZERO)
                .subtract(minimumAmount)
                .max(BigDecimal.ZERO);
        return PersonalTaxModel.claimOf(c.minimumTaxCarryoverClaim(), c.minimumTaxCarryover())
                .min(room);
    }

    /** Line 40427 as {@link #regularLines} deducts it. */
    public static BigDecimal minimumTaxCarryoverDeducted(PersonalTaxCase c) {
        return new BigDecimal(regularLines(c).get("T1.40427"));
    }

    /**
     * s. 120.2(3): the minimum amount past (b), the tax but for s. 120 without s. 126 (line 42900, after the carryover
     * deducted), and (c), the special foreign tax credit past the s. 126 credit deductible, at the 2/3 that (iii) the
     * foreign taxes are of (iv) the tax without "2/3 of" (the cases' foreign tax all non-business-income tax).
     */
    public static BigDecimal additionalTaxForCarryover(PersonalTaxCase c) {
        var regular = regular(c);
        BigDecimal minimum = MinimumTaxModel.minimumAmount(c, regular.credits());
        if (minimum.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal deductible = foreignCreditDeductible(c);
        BigDecimal foreignPart = line(specialForeignTaxCredit(c, deductible)
                .subtract(deductible)
                .max(BigDecimal.ZERO)
                .multiply(BigDecimal.TWO)
                .divide(new BigDecimal("3"), MathContext.DECIMAL128));
        return line(minimum.subtract(regular.basicFederalTax())
                .subtract(foreignPart)
                .max(BigDecimal.ZERO));
    }

    /**
     * s. 118(1)(c): A + C − C × E, E nil to s. 117(2)(d)'s first amount and the lesser of 1 and the income's share of
     * the way to (e)'s. The Act doesn't round E; the amount goes on line 30000 to the cent.
     */
    public static BigDecimal basicPersonalAmount(PersonalTaxCase c, BigDecimal income) {
        BigDecimal from = PersonalReferenceData.federalBracket(c, 3);
        BigDecimal max = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::basicPersonalMax);
        if (income.compareTo(from) <= 0) {
            return max;
        }
        BigDecimal min = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::basicPersonalMin);
        BigDecimal e = income.subtract(from)
                .divide(PersonalReferenceData.federalBracket(c, 4).subtract(from), MathContext.DECIMAL128)
                .min(BigDecimal.ONE);
        return line(max.subtract(max.subtract(min).multiply(e)));
    }

    /**
     * s. 118(2): attained 65 before the end of the year, the amount less 15% of the income above the threshold, nil
     * where that is more.
     */
    public static BigDecimal ageAmount(PersonalTaxCase c, int age, BigDecimal income) {
        var fed = PersonalReferenceData.federal(c.year());
        if (age < fed.ageFromAge()) {
            return BigDecimal.ZERO;
        }
        BigDecimal threshold = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::ageThreshold);
        BigDecimal reduction =
                line(income.subtract(threshold).max(BigDecimal.ZERO).multiply(fed.ageReductionRate()));
        BigDecimal amount = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::ageAmount);
        return line(amount.subtract(reduction).max(BigDecimal.ZERO));
    }

    /** Whether the person claims the eligible dependant amount, as {@link #regularLines} decides it. */
    public static boolean claimsEligibleDependant(PersonalTaxCase c) {
        return new BigDecimal(regularLines(c).getOrDefault("T1.30400", "0")).signum() != 0;
    }

    /** Whether the person claims the spouse amount, as {@link #regularLines} decides it. */
    public static boolean claimsSpouseAmount(PersonalTaxCase c) {
        return new BigDecimal(regularLines(c).getOrDefault("T1.30300", "0")).signum() != 0;
    }

    /**
     * s. 118(1)(a)(ii): C + C.01 − C.1, C $2,150 for an infirm spouse (CRA's 2026 $2,740), C.01 the person's basic
     * personal amount, C.1 the spouse's income; nil alone or where that is more.
     */
    public static BigDecimal spouseAmount(
            PersonalTaxCase c, BigDecimal basic, @Nullable BigDecimal spouseIncome, boolean infirm) {
        if (spouseIncome == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal addition = infirm
                ? PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::spouseInfirmAddition)
                : BigDecimal.ZERO;
        return addition.add(basic).subtract(spouseIncome).max(BigDecimal.ZERO);
    }

    /**
     * s. 118.8's B − C for the spouse {@code s}, as an amount (Schedule 2's line 32600): B their age, pension, s.
     * 118.3(1) and (b.1) credits (no tuition here; C(a) lets no (b.1) be deducted); C(a) their tax on taxable income
     * less only the credits it names that they have (s. 118(1)(c), (10), 118.01, 118.05, 118.7), the dividend credit
     * and the top-up not deducted; C(b) the lesser of their s. 118.5 amount and their tax after (ii)'s list (all of s.
     * 118, 118.01 to 118.07, 118.3, 118.61, 118.7).
     */
    public static BigDecimal unusedAmounts(PersonalTaxCase s) {
        return transfer(s).amounts();
    }

    /**
     * s. 118.81's A for {@code s}: the tuition the year's return transfers to a spouse (s. 118.8) or, with none, to a
     * parent or grandparent (s. 118.9), as designated (s. 118.81(b)); s. 118.61(1)'s E.
     */
    public static BigDecimal tuitionTransferred(PersonalTaxCase s) {
        return transfer(s).tuition();
    }

    /** s. 118.8's B − C and, in it, s. 118.81's A. */
    private record Transfer(BigDecimal amounts, BigDecimal tuition) {}

    private static Transfer transfer(PersonalTaxCase s) {
        // s. 118(2)'s B: the income with no s. 20(1)(ww) deduction.
        // B's s. 118.3(1) amount is what's deductible on the final return: s. 118.93 holds it to what a separate return
        // of rights or things leaves (its claimed amount, where the case gives one).
        BigDecimal disability = claimedDisability(s);
        BigDecimal pensionClaimed = claimedPension(s);
        BigDecimal transferable = ageAmount(s, s.age(), PersonalTaxModel.incomeWithoutSplitDeduction(s))
                .add(pensionClaimed)
                .add(disability)
                .add(caregiverAmountForChild(s));
        // C(a) lets s. 118.3 be deducted, and B transfers s. 118.3(1): the spouse's own disability amount does both, as
        // written (docs/model/personal-tax.md, Spouse transfers).
        PersonalTaxCase secondParent = PersonalTaxModel.secondDependant(s);
        BigDecimal dependantDisability = claimedDependantDisability(s);
        BigDecimal kept = basicPersonalAmount(s, PersonalTaxModel.incomeWithoutSplitDeduction(s))
                .add(disability)
                // C(a)'s "118.3" takes in the s. 118.3(2) amount for a dependant, which B doesn't name.
                .add(dependantDisability)
                .add(claimedEmployment(s))
                // C(a)'s "118.01 to 118.07": the spouse's adoption amount.
                .add(claimedAdoption(s))
                // And the spouse's home buyers' amount (s. 118.05) and s. 118.7 (lines 30800, 31000, 31200).
                .add(claimedHomeBuyers(s))
                .add(claimedCppEi(s));
        BigDecimal rate = lowestRate(s);
        BigDecimal splitTax = line(PersonalTaxModel.splitIncome(s).multiply(topRate(s)));
        BigDecimal spouseFirstFigure = firstFigure(s);
        BigDecimal grossBase = spouseFirstFigure.add(line(splitTax.divide(rate, MathContext.DECIMAL128)));
        // s. 118.61(2)(b)'s list, and C(b)(ii)'s ("any of sections 118 to 118.07"): C(a)'s, the transferable ones (s.
        // 118(2), (3), (1)(b.1)) and the caregiver amount for an infirm parent (s. 118(1)(d), (4)(c)), the disability
        // amount once: as the final return claims it, in both kept and transferable (s. 118.61(2)(b)'s "118.3").
        BigDecimal adultCaregiver = adultCaregiverAmounts(s, secondParent);
        // And s. 118(1)(a), (b) and (e) as the spouse's return claims them: "any of sections 118 to 118.07" (C(b)(ii),
        // s. 118.81(a)) reads all of s. 118, where C(a)'s list names only (c) and (10).
        BigDecimal basic = basicPersonalAmount(s, PersonalTaxModel.incomeWithoutSplitDeduction(s));
        boolean entitledToSpouse = PersonalTaxModel.supportsSpouse(s);
        BigDecimal spouseEntitled =
                entitledToSpouse ? spouseAmount(s, basic, spouseIncome(s), s.spouseInfirm()) : BigDecimal.ZERO;
        BigDecimal spouseAndDependants = (PersonalTaxModel.claimsSpouseAmount(s) ? spouseEntitled : BigDecimal.ZERO)
                .add(eligibleDependantAmount(s, basic))
                .add(entitledToSpouse ? caregiverTopUpForSpouse(s, spouseEntitled) : BigDecimal.ZERO)
                .add(adultTopUpAmounts(s, secondParent, basic));
        BigDecimal roomCredits = kept.add(transferable)
                .add(adultCaregiver)
                .add(spouseAndDependants)
                .subtract(disability);
        BigDecimal room =
                line(tuitionRoom(s, spouseFirstFigure, splitTax, roomCredits, disability, dependantDisability));
        // C(a)'s s. 118.61: the spouse's carried tuition, as far as their tax takes it and as claimed on final return.
        var fc = s.finalReturnClaims();
        BigDecimal carriedTuition = fc != null && fc.tuitionAmount() != null
                ? s.tuitionCarriedForward().min(fc.tuitionAmount()).min(room)
                : s.tuitionCarriedForward().min(room);
        kept = kept.add(carriedTuition);
        // C(a) and C(b)(ii) are taxes payable under this Part: with s. 120.4(2)'s tax on split income, and not less
        // than s. 120.4(3)'s A − C, C the s. 118.3 credits deducted on the return (D's ss. 121 and 126 aren't).
        BigDecimal splitFloor = splitTax.subtract(
                        line(disability.add(dependantDisability).multiply(rate)))
                .max(BigDecimal.ZERO);
        // C(b)(ii)'s and s. 118.81 B's "any of sections 118 to 118.07" take in s. 118(11)'s top-up on the credits they
        // deduct (E); s. 118.61(2)(b)'s "subsections 118(1) to (10)" and C(a)'s list don't.
        BigDecimal afterList = room.subtract(carriedTuition).multiply(rate).max(splitFloor);
        BigDecimal listTopUp = topUp(s, roomCredits.add(carriedTuition).multiply(rate), BigDecimal.ZERO)
                .min(afterList.subtract(splitFloor).max(BigDecimal.ZERO));
        BigDecimal listRoom = afterList.subtract(listTopUp).divide(rate, MathContext.DECIMAL128);
        // C(b): the lesser of their s. 118.5 credit and their tax after C(b)(ii)'s list.
        BigDecimal tuitionOfYear = fc != null && fc.tuitionAmount() != null
                ? fc.tuitionAmount()
                        .subtract(carriedTuition)
                        .max(BigDecimal.ZERO)
                        .min(listRoom)
                : s.tuitionFees().min(listRoom);
        BigDecimal taxLeft =
                grossBase.subtract(kept).multiply(rate).max(splitFloor).max(BigDecimal.ZERO);
        // A: s. 118.81, the lesser of (a) the credit on their s. 118.5 fees, up to $5,000's, less their tax after ss.
        // 118 to 118.07, 118.3, 118.61 and 118.7 (the room less the carried tuition), and (b) what they designate; nil
        // below 0 (s. 257).
        BigDecimal tuitionTransferred = s.tuitionFees()
                .min(tuitionTransferMax(s))
                .subtract(listRoom)
                .max(BigDecimal.ZERO)
                .min(s.tuitionDesignated());
        // A + B − C, nil below 0.
        return new Transfer(
                line(tuitionTransferred
                        .add(transferable)
                        .subtract(taxLeft.divide(rate, MathContext.DECIMAL128)
                                .subtract(tuitionOfYear)
                                .max(BigDecimal.ZERO))
                        .max(BigDecimal.ZERO)),
                tuitionTransferred);
    }

    /** T1 line 33099: medical expenses for self, spouse or common-law partner, and dependent children under 18. */
    public static BigDecimal line33099(PersonalTaxCase c) {
        return PersonalTaxModel.medicalSummary(c).line33099();
    }

    /** T1 line 33199: allowable amount of medical expenses for other dependants (s. 118.2(1) D). */
    public static BigDecimal line33199(PersonalTaxCase c) {
        return PersonalTaxModel.medicalSummary(c).line33199();
    }

    /**
     * s. 118.2(1): (B − C) + D, B line 33099, C the lesser of indexed $1,813 (2025 $2,834, 2026 $2,890) and 3% of net
     * income, D line 33199 (each dependant's E − F its own formula, so nil at least, s. 257). B − C is part of the
     * formula, not one: only the whole is floored (s. 257), so C past B comes off D, where Schedule 1 floors line
     * 33099's part first.
     */
    public static BigDecimal medicalExpenseAmount(PersonalTaxCase c) {
        var summary = PersonalTaxModel.medicalSummary(c);
        BigDecimal threshold = PersonalTaxModel.federalMedicalThreshold(c)
                .min(line(PersonalTaxModel.netIncome(c)
                        .max(BigDecimal.ZERO)
                        .multiply(PersonalReferenceData.federal(c.year()).medicalExpenseIncomeRate())));
        return summary.line33099().subtract(threshold).add(summary.line33199()).max(BigDecimal.ZERO);
    }

    /** Whether {@code c} would, but for s. 118.3(1)(c), satisfy s. 118.3(1). */
    static boolean hasQualifiedDisabilityWithoutBar(PersonalTaxCase c) {
        return c.disability() && !PersonalTaxModel.hasAttendantMedicalOnSelf(c);
    }

    /**
     * s. 118.3(1): A × (B + C), B the indexed disability amount (2025 $10,138, 2026 $10,341); C under 18 (C(a)) the
     * supplement less the care above its threshold, else nil; nil when declined ({@code claimsDisabilityAmount ==
     * false}).
     */
    public static BigDecimal disabilityAmount(PersonalTaxCase c) {
        if (!c.disability() || Boolean.FALSE.equals(c.claimsDisabilityAmount())) {
            return BigDecimal.ZERO;
        }
        BigDecimal amount = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::disability);
        return c.age() < 18 ? amount.add(supplement(c, PersonalTaxModel.ownCareOrSupervision(c))) : amount;
    }

    /**
     * Schedule 11 line 11 / Schedule 2 line 7: line 26000 as written up to the first bracket's top, else line 76 as
     * written divided by the lowest rate and rounded cent half-up.
     */
    static BigDecimal firstFigure(PersonalTaxCase c) {
        return firstFigureForIncome(c, line(PersonalTaxModel.taxableIncome(c)));
    }

    /** Same for an explicit taxable income (such as a separate {@code s. 70(2)} return). */
    static BigDecimal firstFigureForIncome(PersonalTaxCase c, BigDecimal taxable) {
        return taxable.compareTo(PersonalReferenceData.federalBracket(c, 1)) <= 0
                ? taxable
                : line(onTheChart(c, taxable).divide(lowestRate(c), MathContext.DECIMAL128));
    }

    /**
     * s. 118.61(2)(b), (1) C using the latest lowest rate (preserved signature).
     */
    public static BigDecimal tuitionRoom(
            BigDecimal firstFigure,
            BigDecimal splitTax,
            BigDecimal credits,
            BigDecimal disability,
            BigDecimal dependantDisability) {
        return tuitionRoom(
                PersonalReferenceData.latestFederal().creditRate(),
                firstFigure,
                splitTax,
                credits,
                disability,
                dependantDisability);
    }

    /** Same with {@code c}'s year's lowest rate. */
    public static BigDecimal tuitionRoom(
            PersonalTaxCase c,
            BigDecimal firstFigure,
            BigDecimal splitTax,
            BigDecimal credits,
            BigDecimal disability,
            BigDecimal dependantDisability) {
        return tuitionRoom(lowestRate(c), firstFigure, splitTax, credits, disability, dependantDisability);
    }

    private static BigDecimal tuitionRoom(
            BigDecimal lowestRate,
            BigDecimal firstFigure,
            BigDecimal splitTax,
            BigDecimal credits,
            BigDecimal disability,
            BigDecimal dependantDisability) {
        BigDecimal grossBase = firstFigure.add(line(splitTax.divide(lowestRate, MathContext.DECIMAL128)));
        BigDecimal floorTax = splitTax.subtract(
                        line(disability.add(dependantDisability).multiply(lowestRate)))
                .max(BigDecimal.ZERO);
        BigDecimal floorBase = line(floorTax.divide(lowestRate, MathContext.DECIMAL128));
        return grossBase.subtract(credits).max(floorBase).max(BigDecimal.ZERO);
    }

    /**
     * s. 118.61(2): the lesser of the credits carried in and the room; s. 118.5(1)(a): the year's fees, up to what is
     * left (s. 118.61(1) C), the rest carried forward.
     */
    public static BigDecimal tuitionClaimed(PersonalTaxCase c, BigDecimal tuitionRoom) {
        // Schedule 11 line 13, written: line 11 (line 76 ÷ the rate) less line 12.
        BigDecimal room = line(tuitionRoom);
        BigDecimal carried = c.tuitionCarriedForward().min(room);
        return carried.add(c.tuitionFees().min(room.subtract(carried)));
    }

    /**
     * s. 118.05(3): $10,000 (not indexed: s. 117.1(2) doesn't name it), of which the person claims the share s.
     * 118.05(4) leaves them.
     */
    public static BigDecimal homeBuyersAmount(PersonalTaxCase c) {
        return c.homeBuyersAmount().min(PersonalReferenceData.federal(c.year()).homeBuyersAmount());
    }

    /**
     * s. 118.01(2) B: the lesser of (a) $15,000, indexed by s. 117.1(2)(j) to $19,972 for 2026 (CRA's indexation page),
     * and (b) C − D, the one child's eligible adoption expenses less what reimburses them.
     */
    public static BigDecimal adoptionAmount(PersonalTaxCase c) {
        return c.adoptionExpenses()
                .subtract(c.adoptionReimbursements())
                .max(BigDecimal.ZERO)
                .min(PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::adoptionExpensesMax));
    }

    static boolean adultEligibleForB(PersonalTaxCase c) {
        return c.adultDependantIncome() != null
                && !c.adultEligibleDependantElsewhere()
                && c.effectiveAdultRelationship() != PersonalTaxCase.Relationship.NIECE_OR_NEPHEW
                && (c.effectiveAdultInfirm()
                        || c.effectiveAdultRelationship() == PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT);
    }

    /**
     * s. 118(1)(b)(iv): D + D.01 − D.1, D nil but for (I)/(II), D.01 the basic personal amount, D.1 the dependant's
     * income; nil where that is more. (iii)'s basic personal amount is line 30000's.
     */
    public static BigDecimal eligibleDependantAmount(PersonalTaxCase c, BigDecimal basic) {
        PersonalTaxModel.requireDependantClaims(c);
        PersonalTaxModel.DependantSlot slot = PersonalTaxModel.eligibleDependantSlot(c, false);
        return slot == null ? BigDecimal.ZERO : eligibleDependantAmountForSlot(c, basic, slot);
    }

    /** s. 118(1)(b)(iv) for an explicit dependant slot. */
    static BigDecimal eligibleDependantAmountForSlot(
            PersonalTaxCase c, BigDecimal basic, PersonalTaxModel.DependantSlot slot) {
        boolean ownChildCoveredByB1 = slot.isChild() && slot.relationship() == PersonalTaxCase.Relationship.CHILD;
        BigDecimal d = slot.infirm() && !ownChildCoveredByB1
                ? PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::spouseInfirmAddition)
                : BigDecimal.ZERO;
        return d.add(basic).subtract(slot.netIncome()).max(BigDecimal.ZERO);
    }

    /** The spouse's income for the year as s. 118(4)(a.2) reads it: with no s. 20(1)(ww) deduction. */
    static @Nullable BigDecimal spouseIncome(PersonalTaxCase c) {
        BigDecimal net = c.spouseNetIncome();
        return net == null ? null : net.add(c.spouseSplitIncome());
    }

    /**
     * Which dependant {@code c} actually claims {@code s. 118(1)(b)} (line 30400) for, or {@code null} if neither
     * {@code (b)} is claimed for anyone nor eligible; used by {@code s. 118(4)(a)} which ends entitlement to
     * {@code (b)} for every other dependant once {@code (b)} is claimed for one.
     */
    static PersonalTaxCase.@Nullable ChildTarget claimedEligibleDependantTarget(PersonalTaxCase c) {
        PersonalTaxModel.requireDependantClaims(c);
        if (PersonalTaxModel.claimsSpouseAmount(c)
                || !PersonalTaxModel.canClaimBForPerson(c, c.spouseNetIncome() != null)) {
            return null;
        }
        PersonalTaxModel.DependantSlot slot = PersonalTaxModel.eligibleDependantSlot(c, false);
        if (slot == null || !slotEligibleForB(slot)) {
            return null;
        }
        var claims = java.util.Objects.requireNonNull(slot.claims());
        var me = c.claimantSelf();
        if ((!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me))
                || (claims.eligibleDependantClaimantIds() != null
                        && !claims.eligibleDependantClaimantIds().contains(me))) {
            return null;
        }
        return PersonalTaxModel.targetOfSlot(c, slot);
    }

    private static boolean slotEligibleForB(PersonalTaxModel.DependantSlot slot) {
        return slot.relationship() != PersonalTaxCase.Relationship.NIECE_OR_NEPHEW
                && (slot.isChild()
                        || slot.infirm()
                        || slot.relationship() == PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT);
    }

    static boolean claimedBOnOtherDependant(PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        var claimed = claimedEligibleDependantTarget(rootCase);
        return claimed != null && claimed != target;
    }

    static int slotIndexForTarget(PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        return switch (target) {
            case FIRST_CHILD -> 0;
            case SECOND_CHILD -> rootCase.childAge() != null ? 1 : 0;
            case FIRST_ADULT -> (rootCase.childAge() != null ? 1 : 0) + (rootCase.secondChildAge() != null ? 1 : 0);
            case SECOND_ADULT ->
                (rootCase.childAge() != null ? 1 : 0)
                        + (rootCase.secondChildAge() != null ? 1 : 0)
                        + (rootCase.adultDependantIncome() != null ? 1 : 0);
            case UNKNOWN -> -1;
        };
    }

    /**
     * Whether the person is entitled to s. 118(1)(b) for their first qualifying adult dependant: unmarried/separated at
     * a time in the year and not claiming (a) or claiming (b) for another dependant (s. 118(4)(a)), supporting them at
     * home. s. 118(4)(c) then keeps (d) from each.
     */
    public static boolean entitledUnderBForParents(PersonalTaxCase c) {
        return entitledUnderBForParents(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT);
    }

    static boolean entitledUnderBForParents(
            PersonalTaxCase parentCase, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        // (b) is for one "who does not claim a deduction for the year because of paragraph (a)": a survivor/separated,
        // newly joined, or unmarried individual claiming neither (a) nor another's (b) is still entitled to (b).
        if (!adultEligibleForB(parentCase)
                || PersonalTaxModel.claimsSpouseAmount(rootCase)
                || !PersonalTaxModel.canClaimBForPerson(rootCase, rootCase.spouseNetIncome() != null)
                || claimedBOnOtherDependant(rootCase, target)) {
            return false;
        }
        if (parentCase.firstAdultClaims() != null) {
            var claims = parentCase.firstAdultClaims();
            var me = rootCase.claimantSelf();
            if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me)) {
                return false;
            }
            if (claims.eligibleDependantClaimantIds() != null
                    && !claims.eligibleDependantClaimantIds().contains(me)) {
                return false;
            }
            var fedB = claims.eligibleDependantClaimant();
            return fedB == null || fedB == PersonalTaxCase.Claimant.NOBODY || fedB == me;
        }
        return true;
    }

    static boolean adultBarredUnderFourC(PersonalTaxCase c) {
        return adultBarredUnderFourC(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT);
    }

    static boolean adultBarredUnderFourC(
            PersonalTaxCase parentCase, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        if (parentCase.adultDependantIncome() == null) {
            return false;
        }
        boolean spouseEntitled = target == PersonalTaxCase.ChildTarget.SECOND_ADULT
                ? rootCase.spouseMayClaimSecondAdultAsEligibleDependant()
                : rootCase.spouseMayClaimFirstAdultAsEligibleDependant();
        if (spouseEntitled) {
            return true;
        }
        var claims = parentCase.firstAdultClaims();
        if (claims == null) {
            return entitledUnderBForParents(parentCase, rootCase, target);
        }
        return isBarredUnderFourC(rootCase, slotIndexForTarget(rootCase, target), claims);
    }

    private static boolean isBarredUnderFourC(
            PersonalTaxCase rootCase, int slotIndex, PersonalTaxCase.DependantClaims claims) {
        var allSlots = PersonalTaxModel.dependantSlots(rootCase);
        PersonalTaxModel.DependantSlot slot = null;
        for (var s : allSlots) {
            if (s.index() == slotIndex) {
                slot = s;
                break;
            }
        }
        if (slot == null) {
            return false;
        }
        return PersonalTaxModel.adultBarredByFourC(java.util.List.of(rootCase), slot, claims, allSlots);
    }

    private static BigDecimal adultCaregiverAmounts(PersonalTaxCase c, PersonalTaxCase secondParent) {
        BigDecimal first = adultBarredUnderFourC(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                ? BigDecimal.ZERO
                : caregiverAmountForAdult(c);
        BigDecimal second = adultBarredUnderFourC(secondParent, c, PersonalTaxCase.ChildTarget.SECOND_ADULT)
                ? BigDecimal.ZERO
                : caregiverAmountForAdult(secondParent);
        return first.add(second);
    }

    private static BigDecimal adultTopUpAmounts(PersonalTaxCase c, PersonalTaxCase secondParent, BigDecimal basic) {
        BigDecimal first = entitledUnderBForParents(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                ? caregiverAboveB(c, basic)
                : BigDecimal.ZERO;
        BigDecimal second = entitledUnderBForParents(secondParent, c, PersonalTaxCase.ChildTarget.SECOND_ADULT)
                ? caregiverAboveB(secondParent, basic)
                : BigDecimal.ZERO;
        return first.add(second);
    }

    /**
     * s. 118(1)(e) for the case's first parent: (d)'s amount above the statutory amount determined under (b)(iv) for
     * them (D + D.01 - D.1), even if (b) was declined rather than claimed on line 30400.
     */
    static BigDecimal caregiverAboveB(PersonalTaxCase c, BigDecimal basic) {
        BigDecimal income = c.adultDependantIncome();
        if (income == null || !c.effectiveAdultInfirm()) {
            return BigDecimal.ZERO;
        }
        BigDecimal d = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::caregiverAdultAmount)
                .subtract(income.subtract(PersonalReferenceData.federalAmount(
                                c, PersonalReferenceData.FederalYear::caregiverAdultThreshold))
                        .max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
        BigDecimal b = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::spouseInfirmAddition)
                .add(basic)
                .subtract(income)
                .max(BigDecimal.ZERO);
        return d.subtract(b).max(BigDecimal.ZERO);
    }

    /** Whether the person claims s. 118(1)(b) for the qualifying adult dependant, which (4)(c) then keeps from (d). */
    public static boolean eligibleDependantForParent(PersonalTaxCase c) {
        PersonalTaxModel.requireDependantClaims(c);
        return adultEligibleForB(c)
                && c.firstAdultClaims() != null
                && c.firstAdultClaims().eligibleDependantClaimant() == c.claimantSelf();
    }

    /**
     * s. 118(1)(b.1): $2,150 (CRA's 2026 $2,740) for each infirm child under 18 living with both parents ((i)), claimed
     * by the parent the case names, or of a person alone who may deduct (b) for them, or could but for (4)(a)'s one
     * person and (4)(b)'s same domestic establishment ((ii)(A), (B)); (b)(iv)'s D is then nil.
     */
    public static BigDecimal caregiverAmountForChild(PersonalTaxCase c) {
        // Only the person's own child: a grandchild's, a sibling's or a niece's is (b)(iv)'s D(II) at most. Each child
        // its own parent's to claim (s. 118(4)(b.1)).
        PersonalTaxModel.requireDependantClaims(c);
        boolean noFullYearTogether = c.spouseNetIncome() == null
                || (c.noSpouseAtYearEnd() && !c.deathOnLastDay())
                || c.joinedInYear()
                || c.separatedInYear();
        boolean failsB1iiConditions = (c.spouseNetIncome() != null
                && ((c.finalReturn() && !c.spouseDiedEarlier()) || PersonalTaxModel.claimsSpouseAmount(c)));
        int infirm = 0;
        if (c.childAge() != null && c.childInfirm() && c.ownChild()) {
            var claims = java.util.Objects.requireNonNull(c.firstChildClaims());
            boolean claimsFirst = claims.caregiverClaimant() == c.claimantSelf();
            boolean firstBarredByOtherB = claims.eligibleDependantClaimant() != null
                    && claims.eligibleDependantClaimant() != PersonalTaxCase.Claimant.NOBODY
                    && claims.eligibleDependantClaimant() != c.claimantSelf();
            boolean firstPermitted = !noFullYearTogether || (!failsB1iiConditions && !firstBarredByOtherB);
            if (claimsFirst && firstPermitted) {
                infirm++;
            }
        }
        if (c.secondChildAge() != null && c.secondChildInfirm() && c.secondChildOwn()) {
            var claims = java.util.Objects.requireNonNull(c.secondChildClaims());
            boolean claimsSecond = claims.caregiverClaimant() == c.claimantSelf();
            boolean secondBarredByOtherB = claims.eligibleDependantClaimant() != null
                    && claims.eligibleDependantClaimant() != PersonalTaxCase.Claimant.NOBODY
                    && claims.eligibleDependantClaimant() != c.claimantSelf();
            boolean secondPermitted = !noFullYearTogether || (!failsB1iiConditions && !secondBarredByOtherB);
            if (claimsSecond && secondPermitted) {
                infirm++;
            }
        }
        if (infirm == 0) {
            return BigDecimal.ZERO;
        }
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::caregiverChildUnder18)
                .multiply(BigDecimal.valueOf(infirm));
    }

    /**
     * s. 118(1)(d): $6,883 − E for an infirm dependant of 18 or older, E their income above $16,163 (CRA's 2026: $8,773
     * and $20,601); nil where E is the more.
     */
    public static BigDecimal caregiverAmountForAdult(PersonalTaxCase c) {
        BigDecimal income = c.adultDependantIncome();
        if (income == null || !c.effectiveAdultInfirm()) {
            return BigDecimal.ZERO;
        }
        if (c.firstAdultClaims() != null) {
            if (c.firstAdultClaims().caregiverClaimant() != c.claimantSelf() || c.adultCaregiverElsewhere()) {
                return BigDecimal.ZERO;
            }
        } else if (c.adultCaregiverElsewhere()) {
            return BigDecimal.ZERO;
        }
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::caregiverAdultAmount)
                .subtract(income.subtract(PersonalReferenceData.federalAmount(
                                c, PersonalReferenceData.FederalYear::caregiverAdultThreshold))
                        .max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 118(1)(e): for an infirm spouse claimed under (a), what (d) would give (s. 118(1)(d)(ii)(A), barred by (4)(c))
     * above what (a) gives (line 30425). Where (a) gives nil the total is the same whether (4)(c) bars (d) or not:
     * (d)'s amount for the spouse, on the form's line 30425.
     */
    public static BigDecimal caregiverTopUpForSpouse(PersonalTaxCase c, BigDecimal spouseAmount) {
        BigDecimal income = spouseIncome(c);
        if (!c.spouseInfirm() || income == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal d = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::caregiverAdultAmount)
                .subtract(income.subtract(PersonalReferenceData.federalAmount(
                                c, PersonalReferenceData.FederalYear::caregiverAdultThreshold))
                        .max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
        return d.subtract(spouseAmount).max(BigDecimal.ZERO);
    }

    /**
     * s. 118.3(2) for the parent claimed under (d) ((a)(i)(B)) and for any disabled child claimed under (a) by
     * {@code c}: (c) their s. 118.3(1) credit (plus under-18 supplement less care expenses above threshold) less (d)
     * their tax before any credit but s. 118 to 118.07 and 118.7, as an amount (line 31800).
     */
    public static BigDecimal disabilityFromDependant(PersonalTaxCase c) {
        return disabilityFromAdultDependant(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                .add(disabilityFromChildren(c));
    }

    static BigDecimal disabilityFromAllDependants(PersonalTaxCase c) {
        return disabilityFromAdultDependant(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                .add(disabilityFromAdultDependant(
                        PersonalTaxModel.secondDependant(c), c, PersonalTaxCase.ChildTarget.SECOND_ADULT))
                .add(disabilityFromChildren(c));
    }

    static boolean adultEntitledToDisabilityTransfer(PersonalTaxCase c, boolean ontario) {
        return adultEntitledToDisabilityTransfer(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT, ontario);
    }

    static boolean adultEntitledToDisabilityTransfer(
            PersonalTaxCase c, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target, boolean ontario) {
        BigDecimal income = c.adultDependantIncome();
        if (income == null || !c.adultDependantDisabled()) {
            return false;
        }
        boolean elsewhere = ontario ? c.ontarioAdultDisabilityElsewhere() : c.adultDisabilityElsewhere();
        if (elsewhere) {
            return false;
        }
        boolean canRelAndInfirm = c.effectiveAdultInfirm()
                || c.effectiveAdultRelationship() == PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT;
        if (!canRelAndInfirm) {
            return false;
        }
        var claims = c.firstAdultClaims();
        if (claims == null) {
            return true;
        }
        var me = rootCase.claimantSelf();
        if (claims.disabilityClaimant() != me || !notOtherB(rootCase, claims)) {
            return false;
        }
        if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me)) {
            return false;
        }
        boolean canViaBIfUnmarried = c.effectiveAdultRelationship() != PersonalTaxCase.Relationship.NIECE_OR_NEPHEW;
        boolean canViaD = c.effectiveAdultInfirm() && !adultBarredUnderFourC(c, rootCase, target);
        return canViaBIfUnmarried || canViaD;
    }

    static boolean childEntitledToDisabilityTransfer(PersonalTaxCase c, boolean firstChild) {
        return childQualifiesUnder118_3_2(c, firstChild, true, false);
    }

    /**
     * s. 118.3(2)(a): claimed or could have claimed (b) (related under s. 251(6), ignoring marriage/income) or (d)
     * (infirm, at 18 not barred by (4)(c)); optionally requiring {@code disabilityClaimant == me} and no (2)(b)
     * medical.
     */
    static boolean childQualifiesUnder118_3_2(
            PersonalTaxCase c, boolean firstChild, boolean requireClaimantMatch, boolean requireNotAttendantMedical) {
        Integer age = firstChild ? c.childAge() : c.secondChildAge();
        boolean disabled = firstChild ? c.childDisabled() : c.secondChildDisabled();
        if (age == null || !disabled) {
            return false;
        }
        var medical = firstChild ? c.firstChildMedicalExpenses() : c.secondChildMedicalExpenses();
        if (requireNotAttendantMedical && PersonalTaxModel.hasAttendantMedical(medical)) {
            return false;
        }
        boolean unrelated = firstChild ? c.childUnrelated() : c.secondChildUnrelated();
        boolean infirm = firstChild ? c.childInfirm() : c.secondChildInfirm();
        var claims = firstChild ? c.firstChildClaims() : c.secondChildClaims();
        if (claims == null) {
            throw PersonalTaxModel.open("dependants[" + (firstChild ? 0 : (c.childAge() != null ? 1 : 0)) + "].claims");
        }
        var me = c.claimantSelf();
        if (requireClaimantMatch && claims.disabilityClaimant() != me) {
            return false;
        }
        if (claims.disabilityClaimant() == PersonalTaxCase.Claimant.ELSEWHERE || !notOtherB(c, claims)) {
            return false;
        }
        if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me)) {
            return false;
        }
        boolean canViaBIfUnmarried = !unrelated;
        int slotIndex = slotIndexForTarget(
                c, firstChild ? PersonalTaxCase.ChildTarget.FIRST_CHILD : PersonalTaxCase.ChildTarget.SECOND_CHILD);
        boolean canViaD = infirm && !isBarredUnderFourC(c, slotIndex, claims);
        return canViaBIfUnmarried || canViaD;
    }

    private static BigDecimal disabilityFromAdultDependant(
            PersonalTaxCase c, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        if (!adultEntitledToDisabilityTransfer(c, rootCase, target, false)) {
            return BigDecimal.ZERO;
        }
        BigDecimal income = java.util.Objects.requireNonNull(c.adultDependantIncome());
        BigDecimal rate = lowestRate(c);
        BigDecimal tax = taxOn(c, income)
                .subtract(basicPersonalAmount(c, income)
                        .add(ageAmount(c, c.adultDependantAge(), income))
                        .multiply(rate))
                .max(BigDecimal.ZERO);
        return line(PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::disability)
                .subtract(tax.divide(rate, MathContext.DECIMAL128))
                .max(BigDecimal.ZERO));
    }

    private static BigDecimal disabilityFromChildren(PersonalTaxCase c) {
        BigDecimal amount = BigDecimal.ZERO;
        if (childEntitledToDisabilityTransfer(c, true)) {
            amount = amount.add(disabilityFromChild(
                    c, c.childAge(), c.childNetIncome(), PersonalTaxModel.childCareForDisabledChild(c, true)));
        }
        if (childEntitledToDisabilityTransfer(c, false)) {
            amount = amount.add(disabilityFromChild(
                    c,
                    c.secondChildAge(),
                    c.secondChildNetIncome(),
                    PersonalTaxModel.childCareForDisabledChild(c, false)));
        }
        return amount;
    }

    static boolean notOtherB(PersonalTaxCase c, PersonalTaxCase.DependantClaims claims) {
        var fedB = claims.eligibleDependantClaimant();
        var rotB = claims.rightsOrThingsEligibleDependantClaimant();
        var me = c.claimantSelf();
        return (fedB == null || fedB == PersonalTaxCase.Claimant.NOBODY || fedB == me)
                && (rotB == null || rotB == PersonalTaxCase.Claimant.NOBODY || rotB == me);
    }

    /** The under-18 supplement less the care or supervision above its threshold, nil at least. */
    private static BigDecimal supplement(PersonalTaxCase c, BigDecimal careExpenses) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::disabilitySupplement)
                .subtract(careExpenses
                        .subtract(PersonalReferenceData.federalAmount(
                                c, PersonalReferenceData.FederalYear::disabilityCareThreshold))
                        .max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 118.3(1), (2) for a disabled child: B ($6,000 indexed) plus under-18 C ($3,500 indexed less care expenses
     * above $2,050 indexed), less the child's own tax above their basic personal credit.
     */
    public static BigDecimal disabilityFromChild(
            PersonalTaxCase c, @Nullable Integer age, BigDecimal childIncome, BigDecimal careExpenses) {
        if (age == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal amount = PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::disability);
        if (age < 18) {
            amount = amount.add(supplement(c, careExpenses));
        }
        BigDecimal rate = lowestRate(c);
        BigDecimal tax = taxOn(c, childIncome)
                .subtract(basicPersonalAmount(c, childIncome).multiply(rate))
                .max(BigDecimal.ZERO);
        return line(amount.subtract(tax.divide(rate, MathContext.DECIMAL128)).max(BigDecimal.ZERO));
    }

    /**
     * s. 118.1(1) "total gifts": the available gifts (own and household, including five-year carryforwards), no more
     * than 75% of the income (or 100% in the year of death or preceding year).
     */
    public static BigDecimal totalGifts(PersonalTaxCase c) {
        return PersonalTaxModel.totalAvailableGifts(c).min(giftsLimit(c));
    }

    /** Schedule 9 line 9: (ii), in the year of death or immediately preceding year, the income; (iii) else 75%. */
    public static BigDecimal giftsLimit(PersonalTaxCase c) {
        BigDecimal income = PersonalTaxModel.netIncome(c).max(BigDecimal.ZERO);
        return c.finalReturn() || c.diesNextYear()
                ? income
                : line(income.multiply(PersonalReferenceData.federal(c.year()).donationNetIncomeLimitShare()))
                        .min(income);
    }

    /**
     * s. 118.1(3): A × B + C × D + E × F, B the first $200, D what's above it out of the taxable income above
     * s. 117(2)(e)'s first amount at 33% (the highest individual percentage), F the rest at 29%; all claimed (line
     * 34900).
     */
    public static BigDecimal donationCredit(PersonalTaxCase c, BigDecimal gifts) {
        var fed = PersonalReferenceData.federal(c.year());
        BigDecimal b = gifts.min(fed.donationFirstTier());
        BigDecimal above = gifts.subtract(b);
        BigDecimal d = above.min(PersonalTaxModel.taxableIncome(c)
                .subtract(PersonalReferenceData.federalBracket(c, 4))
                .max(BigDecimal.ZERO));
        BigDecimal f = above.subtract(d);
        // Schedule 9 lines 20 to 22, each written, line 23 their sum.
        return line(b.multiply(lowestRate(c)))
                .add(line(d.multiply(fed.donationHighIncomeRate())))
                .add(line(f.multiply(fed.donationAboveFirstTierRate())));
    }

    /**
     * The gifts claimed: s. 118.1(3) lets the person claim any amount up to the formula's, and the model's rule claims
     * them last, the gifts whose credit brings {@code taxLeft} to nil, the rest left to carry forward; all of them
     * where their credit is the less. Schedule 9 has the claim written in cents: the least cent whose written credit
     * (lines 20 to 23, each half up to the cent) brings the tax to nil, which the exact inverse's ceiling can pass by a
     * cent or two.
     */
    public static BigDecimal giftsClaimed(PersonalTaxCase c, BigDecimal taxLeft) {
        return giftsClaimed(c, totalGifts(c), taxLeft);
    }

    /** The same of {@code all} the gifts, s. 118.1(3)'s D on {@code c}'s taxable income. */
    static BigDecimal giftsClaimed(PersonalTaxCase c, BigDecimal all, BigDecimal taxLeft) {
        BigDecimal claim = exactGiftsClaimed(c, all, taxLeft).setScale(2, java.math.RoundingMode.CEILING);
        BigDecimal cent = new BigDecimal("0.01");
        while (claim.compareTo(all) < 0 && donationCredit(c, claim).compareTo(taxLeft) < 0) {
            claim = claim.add(cent);
        }
        while (claim.signum() > 0 && donationCredit(c, claim.subtract(cent)).compareTo(taxLeft) >= 0) {
            claim = claim.subtract(cent);
        }
        return claim;
    }

    private static BigDecimal exactGiftsClaimed(PersonalTaxCase c, BigDecimal all, BigDecimal taxLeft) {
        if (donationCredit(c, all).compareTo(taxLeft) <= 0) {
            return all;
        }
        if (taxLeft.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        var fed = PersonalReferenceData.federal(c.year());
        BigDecimal rate = lowestRate(c);
        BigDecimal firstTier = fed.donationFirstTier();
        BigDecimal first = rate.multiply(firstTier);
        if (taxLeft.compareTo(first) <= 0) {
            return taxLeft.divide(rate, MathContext.DECIMAL128);
        }
        BigDecimal rest = taxLeft.subtract(first);
        BigDecimal topBand = PersonalTaxModel.taxableIncome(c)
                .subtract(PersonalReferenceData.federalBracket(c, 4))
                .max(BigDecimal.ZERO);
        BigDecimal highRate = fed.donationHighIncomeRate();
        BigDecimal inTopBand = topBand.multiply(highRate);
        BigDecimal above = rest.compareTo(inTopBand) <= 0
                ? rest.divide(highRate, MathContext.DECIMAL128)
                : topBand.add(
                        rest.subtract(inTopBand).divide(fed.donationAboveFirstTierRate(), MathContext.DECIMAL128));
        return firstTier.add(above).min(all);
    }

    /**
     * Exact unrounded s. 118.1(3) donation tax credit for {@code s. 118.93} comparison across returns.
     */
    static BigDecimal exactDonationCredit(PersonalTaxCase c, BigDecimal taxable, BigDecimal gifts) {
        var fed = PersonalReferenceData.federal(c.year());
        BigDecimal b = gifts.min(fed.donationFirstTier());
        BigDecimal above = gifts.subtract(b);
        BigDecimal d = above.min(
                taxable.subtract(PersonalReferenceData.federalBracket(c, 4)).max(BigDecimal.ZERO));
        BigDecimal f = above.subtract(d);
        return b.multiply(lowestRate(c))
                .add(d.multiply(fed.donationHighIncomeRate()))
                .add(f.multiply(fed.donationAboveFirstTierRate()));
    }

    /**
     * Maximum s. 118.61 + s. 118.5 tuition amount claimable on a return with {@code firstFigure}, {@code splitTax},
     * and {@code beforeTuition} (ss. 118(1)-(10), 118.01-118.07, 118.3, 118.7).
     */
    static BigDecimal tuitionMax(
            PersonalTaxCase c,
            BigDecimal firstFigure,
            BigDecimal splitTax,
            BigDecimal beforeTuition,
            BigDecimal disability,
            BigDecimal dependantDisability) {
        return tuitionClaimed(c, tuitionRoom(c, firstFigure, splitTax, beforeTuition, disability, dependantDisability));
    }

    /**
     * T1 Step 5 Part A, lines 70 to 76: s. 117(2)'s tax as the chart writes it, the amount above the bracket at its
     * rate (line 74) plus the tax up to the bracket (line 75, the form's printed figure, the exact tax to the cent:
     * 2025's $8,319.38 is $8,319.375).
     */
    public static BigDecimal onTheChart(PersonalTaxCase c, BigDecimal taxable) {
        int count = PersonalReferenceData.federal(c.year()).brackets().size();
        BigDecimal below = BigDecimal.ZERO;
        int i = 0;
        while (i + 1 < count && taxable.compareTo(PersonalReferenceData.federalBracket(c, i + 1)) > 0) {
            below = PersonalReferenceData.federalBracket(c, i + 1);
            i++;
        }
        return line(taxOn(c, below))
                .add(line(taxable.subtract(below).max(BigDecimal.ZERO).multiply(rate(c, i))));
    }

    /** s. 117(2)(a) to (e). */
    public static BigDecimal taxOn(PersonalTaxCase c, BigDecimal taxable) {
        int count = PersonalReferenceData.federal(c.year()).brackets().size();
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal below = BigDecimal.ZERO;
        for (int i = 0; i < count; i++) {
            BigDecimal top = i + 1 < count ? PersonalReferenceData.federalBracket(c, i + 1) : taxable.max(below);
            BigDecimal inBand = taxable.min(top).subtract(below).max(BigDecimal.ZERO);
            tax = tax.add(inBand.multiply(rate(c, i)));
            below = top;
        }
        return tax;
    }

    /**
     * The gifts' credit g within the first $200 that, with what it adds to s. 118(11)'s top-up (F, D on what of
     * {@code credits} + g is past B × C), takes {@code room} to nil: g + D × (the part of g past B × C − credits).
     */
    private static BigDecimal creditWithinTheFirst200(PersonalTaxCase c, BigDecimal credits, BigDecimal room) {
        if (room.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal kink = topUpThreshold(c).subtract(credits).max(BigDecimal.ZERO);
        if (room.compareTo(kink) <= 0) {
            return room;
        }
        return kink.add(room.subtract(kink).divide(BigDecimal.ONE.add(topUpRate(c)), MathContext.DECIMAL128));
    }

    /**
     * s. 118(11): (A − B × C) × D, A the credits deducted under the listed provisions (E) and the gifts' credit up to
     * $200 at the appropriate percentage (F), nil where A is the less.
     */
    public static BigDecimal topUp(PersonalTaxCase c, BigDecimal credits, BigDecimal gifts) {
        BigDecimal rate = lowestRate(c);
        BigDecimal d = topUpRate(c);
        if (d.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal f =
                gifts.min(rate.multiply(PersonalReferenceData.federal(c.year()).topUpDonationsUpTo()));
        return credits.add(f).subtract(topUpThreshold(c)).max(BigDecimal.ZERO).multiply(d);
    }

    /**
     * s. 118(11)'s B × C, the lowest rate on the first bracket's top: the Federal Worksheet's line 4 for line 34990,
     * written at the cent (docs/model/conventions.md, A form's precision).
     */
    private static BigDecimal topUpThreshold(PersonalTaxCase c) {
        return line(lowestRate(c).multiply(PersonalReferenceData.federalBracket(c, 1)));
    }

    /**
     * s. 121(a) and (b): 9/13 of the s. 82(1)(b)(i) gross-up and 6/11 of the (b)(ii) one, the gross-ups as line 12000's
     * amounts less the dividends.
     */
    public static BigDecimal dividendTaxCredit(PersonalTaxCase c) {
        BigDecimal total = nonEligibleDividendTaxCredit(c, c.nonEligibleDividends())
                .add(eligibleDividendTaxCredit(c, c.eligibleDividends()));
        for (var slip : c.t5Slips()) {
            total = total.add(nonEligibleDividendTaxCredit(c, slip.nonEligibleDividends()))
                    .add(eligibleDividendTaxCredit(c, slip.eligibleDividends()));
        }
        for (var slip : c.t3Slips()) {
            total = total.add(nonEligibleDividendTaxCredit(c, slip.nonEligibleDividends()))
                    .add(eligibleDividendTaxCredit(c, slip.eligibleDividends()));
        }
        return total;
    }

    private static BigDecimal nonEligibleDividendTaxCredit(PersonalTaxCase c, BigDecimal cashDividends) {
        BigDecimal grossUp = PersonalTaxModel.nonEligibleGrossUp(cashDividends);
        return line(grossUp.multiply(PersonalReferenceData.federal(c.year()).nonEligibleDividendCreditRate()));
    }

    private static BigDecimal eligibleDividendTaxCredit(PersonalTaxCase c, BigDecimal cashDividends) {
        BigDecimal grossUp = PersonalTaxModel.eligibleGrossUp(cashDividends);
        return line(grossUp.multiply(PersonalReferenceData.federal(c.year()).eligibleDividendCreditRate()));
    }

    private static BigDecimal line(BigDecimal amount) {
        return PersonalTaxModel.line(amount);
    }

    private static String cents(BigDecimal amount) {
        return PersonalTaxModel.cents(amount);
    }
}
