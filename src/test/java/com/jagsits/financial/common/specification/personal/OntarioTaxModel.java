package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * ON428 from the Taxation Act, 2007 (src/test/resources/law/on-taxation-act-2026-07-01.txt): the tax on taxable income
 * (line 8), the non-refundable credits (58040 to 61500) and the dividend tax credit (61520), for 2026.
 *
 * <p>Sources: s. 3(1)'s rates, s. 6(1)'s brackets indexed by s. 23 (2026's $53,891 and $107,785 as T4127, January 2026,
 * src/test/resources/forms/t4127-2026-01.txt publishes them; $150,000 and $220,000 not indexed); s. 9's credits at
 * TD1ON 2026's amounts (forms/td1on-2026.txt): the basic personal amount $12,989, the age amount $6,342 above $47,210,
 * the pension amount $1,796; s. 19.1(a.3) and (b). The lines as ON428 2025 (forms/on428-2025.txt) numbers them.; the
 * surtax (s. 16), the reduction (s. 20), LIFT (s. 21.1), the health premium (s. 24) and the Ontario tax (line 90), in
 * ON428's order.
 *
 * <p>Where both parents die the same day, the child's eligible individual (ITA s. 122.6) immediately before the child
 * ceased to be their qualified dependant takes the reduction's B (s. 20(6)(b)(i)) and, for an infirm child, C (s.
 * 20(7)(b), one person only), as the request names them (PersonalTaxCase.childEligibleIndividual). Not named, the
 * model takes the engine's convention (docs/model/personal-tax.md, Household claims search and tie-breaking): for an
 * infirm child, the one claiming an amount for them (s. 118(1)(b.1), or s. 9(6.1) at 18 for s. 20(7)(b)), chosen by the
 * owner's rule; else of the child's claimants the higher net income. CoupleCase names them as claiming the child.
 */
public final class OntarioTaxModel {

    static BigDecimal lowestRate(PersonalTaxCase c) {
        return PersonalReferenceData.ontario(c.year()).creditRate();
    }

    static BigDecimal basicPersonalAmount(PersonalTaxCase c) {
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::basicPersonal);
    }

    static BigDecimal basicReduction(PersonalTaxCase c) {
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::basicReduction);
    }

    static BigDecimal medicalThreshold(PersonalTaxCase c) {
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::medicalExpenseThreshold);
    }

    static BigDecimal medicalDependantCap(PersonalTaxCase c) {
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::medicalDependantCap);
    }

    private OntarioTaxModel() {}

    /** The return's ON428 lines. */
    public static Map<String, String> lines(PersonalTaxCase c) {
        return worked(c);
    }

    static BigDecimal pensionEntitled(PersonalTaxCase c) {
        return PersonalTaxModel.pensionForCredit(c)
                .min(PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::pensionIncomeMax));
    }

    static BigDecimal cppEiEntitled(PersonalTaxCase c) {
        return c.baseCppContributions()
                .add(SelfEmployedCppModel.contributions(c).credit())
                .add(c.eiPremiums());
    }

    static BigDecimal claimedDisability(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        if (fc != null && fc.ontarioDisabilityAmount() != null) {
            return fc.ontarioDisabilityAmount();
        }
        return disabilityAmount(c);
    }

    static BigDecimal claimedDependantDisability(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        if (fc != null && fc.ontarioDependantDisabilityAmount() != null) {
            return fc.ontarioDependantDisabilityAmount();
        }
        return disabilityFromAllDependants(c);
    }

    static BigDecimal claimedMedical(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        if (fc != null && fc.ontarioMedicalExpenses() != null) {
            return fc.ontarioMedicalExpenses();
        }
        return medicalExpenseAmount(c);
    }

    static BigDecimal claimedAdoption(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.ontarioAdoptionExpenses() != null ? fc.ontarioAdoptionExpenses() : adoptionAmount(c);
    }

    static BigDecimal claimedPension(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.ontarioPensionAmount() != null ? fc.ontarioPensionAmount() : pensionEntitled(c);
    }

    static BigDecimal claimedCppEi(PersonalTaxCase c) {
        var fc = c.finalReturnClaims();
        return fc != null && fc.ontarioCppEiAmounts() != null ? fc.ontarioCppEiAmounts() : cppEiEntitled(c);
    }

    private static Map<String, String> worked(PersonalTaxCase c) {
        BigDecimal netIncome = PersonalTaxModel.netIncome(c);
        BigDecimal age = ageAmount(c, c.age(), PersonalTaxModel.ageIncome(c));
        BigDecimal pension = claimedPension(c);
        BigDecimal disability = claimedDisability(c);
        // Match FederalTaxModel: whether the taxpayer claims s. 118(1)(a) (including when (ii) line 30300 is $0.00
        // because C.01 basic personal amount is part of (a)), barring s. 118(1)(b) and TA 2007 s. 9(4).
        var choice = spouseOrDependant(c);
        BigDecimal dependant = choice.dependant();
        // s. 9(6.1) follows s. 118(1)(d), which (4)(c) keeps from a parent the person is entitled to claim under (b);
        // (7.1) then gives what (6.1) would above (4)'s credit for them, G.1 as s. 9(4)'s formula determines it.
        BigDecimal adultCaregiver = adultCaregiverAmounts(c);
        BigDecimal dependantDisability = claimedDependantDisability(c);
        BigDecimal medical = claimedMedical(c);
        BigDecimal adoption = claimedAdoption(c);
        BigDecimal selfEmployedCpp = SelfEmployedCppModel.contributions(c).credit();
        BigDecimal cppEi = claimedCppEi(c);
        BigDecimal cppClaimed = cppEi.min(c.baseCppContributions());
        BigDecimal seCppClaimed = cppEi.subtract(cppClaimed).min(selfEmployedCpp);
        BigDecimal eiClaimed = cppEi.subtract(cppClaimed).subtract(seCppClaimed).max(BigDecimal.ZERO);
        BigDecimal lowestRate = lowestRate(c);
        BigDecimal basicPersonal = basicPersonalAmount(c);
        BigDecimal others = basicPersonal
                .add(dependant)
                .add(adultCaregiver)
                .add(dependantDisability)
                .add(disability)
                .add(c.ontarioTransferFromSpouse())
                .add(age)
                // s. 9(9): s. 118.7's amount (lines 58240, 58280 and 58300).
                .add(cppEi)
                .add(adoption)
                .add(pension);
        BigDecimal spouse = choice.spouse();
        // s. 9(14): after the credits under (2) to (13) (s. 8 para. 2's order), the lesser of (a) the basic personal
        // income tax (s. 6's alone, using ON(S11) line 2's first figure) they leave and (b) the unused credits carried
        // in.
        BigDecimal computedTuition = tuitionClaimed(
                c,
                firstFigure(c),
                others.subtract(c.ontarioTransferFromSpouse()).add(spouse));
        var fc = c.finalReturnClaims();
        BigDecimal tuition =
                fc != null && fc.ontarioTuitionAmount() != null ? fc.ontarioTuitionAmount() : computedTuition;
        // s. 9(20) after (14), s. 8 para. 2.
        BigDecimal amounts = others.add(spouse).add(tuition).add(medical);
        BigDecimal credits = line(amounts.multiply(lowestRate));
        var lines = new LinkedHashMap<String, String>();
        lines.put("ON428.58769", cents(medical));
        lines.put("ON428.8", cents(onTheChart(c, PersonalTaxModel.taxableIncome(c))));
        lines.put("ON428.58040", cents(basicPersonal));
        lines.put("ON428.58080", cents(age));
        if (PersonalTaxModel.hasChild(c)
                || c.adultDependantIncome() != null
                || c.secondAdultDependantIncome() != null
                || dependant.signum() > 0
                || PersonalTaxModel.eligibleDependantSlot(c, true) != null) {
            lines.put("ON428.58160", cents(dependant));
        }
        lines.put("ON428.58440", cents(disability));
        lines.put("ON428.58330", cents(adoption));
        lines.put("ON428.58560", cents(tuition));
        boolean hasChildDisability =
                (c.childAge() != null && c.childDisabled()) || (c.secondChildAge() != null && c.secondChildDisabled());
        if (c.spouseNetIncome() != null) {
            lines.put("ON428.58120", cents(spouse));
            lines.put("ON428.58185", cents(adultCaregiver));
            lines.put("ON428.58480", cents(dependantDisability));
            lines.put("ON428.58640", cents(c.ontarioTransferFromSpouse()));
        } else if (c.adultDependantIncome() != null || c.secondAdultDependantIncome() != null) {
            lines.put("ON428.58185", cents(adultCaregiver));
            lines.put("ON428.58480", cents(dependantDisability));
        } else if (hasChildDisability || dependantDisability.signum() > 0) {
            lines.put("ON428.58480", cents(dependantDisability));
        }
        lines.put("ON428.58240", cents(cppClaimed));
        lines.put("ON428.58280", cents(seCppClaimed));
        lines.put("ON428.58300", cents(eiClaimed));
        lines.put("ON428.58360", cents(pension));
        lines.put("ON428.58800", cents(amounts));
        lines.put("ON428.58840", cents(credits));
        BigDecimal dividendCredit = dividendTaxCredit(PersonalTaxModel.allDividends(c));
        // s. 12.1(2): the top marginal tax rate (s. 3(1), 20.53%) on split income, outside the surtax's gross tax
        // amount (s. 16(2) takes ss. 11 and 12 only); (4) keeps the tax at least A − (C + D).
        BigDecimal splitTax = line(PersonalTaxModel.splitIncome(c)
                .multiply(PersonalReferenceData.ontario(c.year()).splitIncomeRate()));
        BigDecimal splitCredit = dividendTaxCredit(PersonalTaxModel.onlySplitDividends(c));
        BigDecimal splitFloor = splitTax.subtract(splitCredit)
                .subtract(line(disability.add(dependantDisability).multiply(lowestRate)))
                .max(BigDecimal.ZERO);

        // ON428 line 61510 writes gross Ontario tax on split income; line 61520 writes the full Ontario dividend tax
        // credit across all taxable dividends (regular and split combined).
        lines.put("ON428.61510", cents(splitTax));
        lines.put("ON428.61520", cents(dividendCredit));
        BigDecimal gifts = donationCredit(FederalTaxModel.giftsClaimed(c));
        lines.put("ON428.58969", cents(gifts));
        lines.put("ON428.61500", cents(credits.add(gifts)));
        BigDecimal beforeCarryover = onTheChart(c, PersonalTaxModel.taxableIncome(c))
                .subtract(credits)
                .subtract(gifts)
                .max(BigDecimal.ZERO);
        BigDecimal carryover = carryoverCredit(c, beforeCarryover, dividendCredit, additionalTax(c, beforeCarryover));
        lines.put("ON428.61540", cents(carryover));
        // s. 16(2) para. 4: the surtax's gross tax amount after subdivision d's credits, s. 15's; s. 21(4) para. 2's
        // tax
        // otherwise payable leaves s. 15 in.
        BigDecimal basic = beforeCarryover.subtract(carryover);
        BigDecimal surtax = surtax(c, basic);
        BigDecimal additional = additionalTax(c, basic);
        BigDecimal beforeReduction = basic.add(splitTax)
                .add(surtax)
                .subtract(dividendCredit)
                .max(BigDecimal.ZERO)
                .add(additional)
                .max(splitFloor);
        // Lines 80 and 62140 as the credits deducted: s. 20(1) and 21.1(3.1) deduct them "in computing" the tax, so no
        // more than the tax they bring to nil (the form writes line 80 before that cap).
        // s. 20(9)(a) and 21.1(2)(d): neither where the federal tax is the minimum tax (Division E.1), the excess
        // positive however little of it the additional tax's share keeps.
        boolean minimumTax = minimumTaxExcess(c).signum() > 0;
        BigDecimal reduction = minimumTax
                ? BigDecimal.ZERO
                : personalAmount(c, netIncome)
                        .multiply(BigDecimal.TWO)
                        .subtract(beforeReduction)
                        .max(BigDecimal.ZERO)
                        .min(beforeReduction)
                        // s. 12.1(4): the tax stays at least its floor.
                        .min(beforeReduction.subtract(splitFloor).max(BigDecimal.ZERO));
        BigDecimal afterReduction = beforeReduction.subtract(reduction);
        // s. 21(2): the lesser of A, the non-business-income tax less the federal credit, and B, the foreign share of
        // the tax otherwise payable (line 81), s. 12.1(2)'s tax on split income in it (s. 21(4) para. 2 leaves out only
        // ss. 13, 14, 19.1, 19.2, 20.1, 21.1 and 22), as F has the split income.
        // D: s. 21(2) reads the federal credit "deductible under subsection 126 (1)", whatever is claimed; where the
        // federal tax is determined under s. 127.5, s. 21(3)'s special foreign tax credit (s. 127.54(2)) × C / I,
        // where C includes U.S. state tax on U.S. social security (s. 21(4) para. 1, ITA s. 126(6)) and I is s.
        // 127.54(1)'s foreign taxes without "2/3 of" (excluding that state tax). When I is nil, the ratio is taken as
        // 1.
        BigDecimal federalCredit;
        if (minimumTax) {
            BigDecimal special = FederalTaxModel.specialForeignTaxCredit(c, FederalTaxModel.foreignCreditDeductible(c));
            BigDecimal i =
                    PersonalTaxModel.nonBusinessIncomeTax(c).subtract(PersonalTaxModel.foreignTaxDeductedUnder2012(c));
            federalCredit = i.signum() > 0
                    ? line(special.multiply(PersonalTaxModel.creditableTax(c)).divide(i, MathContext.DECIMAL128))
                    : special;
        } else {
            federalCredit = FederalTaxModel.foreignCreditDeductible(c);
        }
        // s. 15(1)(a)'s room with s. 19.1 read out takes no dividend credit off, and the surtax follows that carryover.
        BigDecimal otherwiseBasic = beforeCarryover.subtract(
                carryoverCredit(c, beforeCarryover, BigDecimal.ZERO, additionalTax(c, beforeCarryover)));
        BigDecimal room = otherwisePayable(
                        c, netIncome, otherwiseBasic.add(splitTax), surtax(c, otherwiseBasic), minimumTax, splitFloor)
                .multiply(foreignShare(c))
                .min(afterReduction.subtract(splitFloor).max(BigDecimal.ZERO));
        BigDecimal foreignCredit = line(PersonalTaxModel.creditableTax(c)
                .subtract(federalCredit)
                .max(BigDecimal.ZERO)
                .min(room));
        BigDecimal afterForeign = afterReduction.subtract(foreignCredit);
        BigDecimal lift = minimumTax
                ? BigDecimal.ZERO
                // s. 21.1(4): s. 122.6's adjusted income, without s. 20(1)(ww)'s deduction of split income, the
                // spouse's only where they are the cohabiting spouse at the end of the year, the calendar year's
                // (s. 249(1)(c)), the deceased's as well: neither has one in a year one dies, whatever the day, the
                // deceased's final return whatever else the case gives.
                : lift(
                                c.employmentIncome(),
                                PersonalTaxModel.incomeWithoutSplitDeduction(c),
                                c.noSpouseAtYearEnd() || c.separatedInYear() || c.finalReturn()
                                        ? PersonalTaxModel.incomeWithoutSplitDeduction(c)
                                        : PersonalTaxModel.incomeWithoutSplitDeduction(c)
                                                .add(Objects.requireNonNullElse(c.spouseNetIncome(), BigDecimal.ZERO))
                                                .add(c.spouseSplitIncome()))
                        .min(afterForeign)
                        .min(afterForeign.subtract(splitFloor).max(BigDecimal.ZERO));
        BigDecimal afterLift = afterForeign.subtract(lift);
        // s. 24(0.1): X + Y, Y the split income where s. 12.1 applies.
        BigDecimal premium = healthPremium(PersonalTaxModel.taxableIncome(c).add(PersonalTaxModel.splitIncome(c)));
        lines.put("ON428.68", cents(surtax));
        lines.put("ON428.72", cents(additional));
        lines.put("ON428.80", cents(reduction));
        lines.put("ON428.82", cents(foreignCredit));
        lines.put("ON428.62140", cents(lift));
        lines.put("ON428.88", cents(afterLift));
        lines.put("ON428.89", cents(premium));
        lines.put("ON428.90", cents(afterLift.add(premium)));
        return lines;
    }

    /**
     * s. 15(1): the tax credit in respect of minimum tax, the lesser of (a), the basic personal income tax less the
     * subdivision b credits and s. 19.1's dividend credit (ss. 13, 14 and 20.1 repealed), and (b), s. 15(4)'s
     * carryforward amount, F × I / J × H: the federal s. 120.2 deduction at the lowest rate over s. 127.51's 20.5%, H 1
     * (all the income Ontario's), unrounded (ON428 line 59 prints 24.63%); none where s. 19.2 applies (s. 15(2)).
     */
    private static BigDecimal carryoverCredit(
            PersonalTaxCase c, BigDecimal basic, BigDecimal dividendCredit, BigDecimal additional) {
        BigDecimal federal = FederalTaxModel.minimumTaxCarryoverDeducted(c);
        if (federal.signum() == 0 || additional.signum() > 0) {
            return BigDecimal.ZERO;
        }
        return line(basic.subtract(dividendCredit)
                .max(BigDecimal.ZERO)
                .min(federal.multiply(lowestRate(c))
                        .divide(PersonalReferenceData.federal(c.year()).minimumTaxRate(), MathContext.DECIMAL128)));
    }

    /** The s. 9(3) and s. 9(4) amounts a return claims (one nil) and the winning dependant slot index (-1 if none). */
    record Choice(BigDecimal spouse, BigDecimal dependant, int slotIndex) {
        Choice(BigDecimal spouse, BigDecimal dependant) {
            this(spouse, dependant, -1);
        }
    }

    /**
     * s. 9(3) or (4), the person's own choice, as the case gives it: the dependant it names for s. 9(4), else s. 9(3)
     * claimed or declined; each asks only that the person be "entitled to a deduction under" s. 118(1)(a) or (b), and
     * s. 8 para. 6's s. 118(4)(a) allows one of them, for one person. Open where there is someone to claim it for.
     */
    static Choice spouseOrDependant(PersonalTaxCase c) {
        boolean hasExplicitProvDep = PersonalTaxModel.dependantSlots(c).stream()
                .anyMatch(s -> s.claims() != null && s.claims().provincialEligibleDependantClaimant() != null);
        if (c.claimsProvincialSpouseAmount() != null || hasExplicitProvDep) {
            PersonalTaxModel.DependantSlot explicitSlot = PersonalTaxModel.eligibleDependantSlot(c, true);
            if (explicitSlot != null) {
                return new Choice(
                        BigDecimal.ZERO, eligibleDependantAmountForSlot(c, explicitSlot), explicitSlot.index());
            }
            if (Boolean.TRUE.equals(c.claimsProvincialSpouseAmount())) {
                return new Choice(
                        PersonalTaxModel.supportsSpouse(c) ? spouseAmount(c) : BigDecimal.ZERO, BigDecimal.ZERO);
            }
            if (Boolean.FALSE.equals(c.claimsProvincialSpouseAmount()) || !PersonalTaxModel.supportsSpouse(c)) {
                return new Choice(BigDecimal.ZERO, BigDecimal.ZERO);
            }
            return new Choice(spouseAmount(c), BigDecimal.ZERO);
        }
        if (PersonalTaxModel.supportsSpouse(c)
                || !PersonalTaxModel.dependantSlots(c).isEmpty()) {
            throw PersonalTaxModel.open("claimsProvincialSpouseAmount");
        }
        return new Choice(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /**
     * Whether a claim of s. 9(4) for {@code slot} has the entitlement to s. 118(1)(b) it asks for (the refusals'
     * reading of {@link #spouseOrDependant}'s): a dependant the person naming it isn't entitled to (b) for can't be
     * named. Read from {@code slot}'s claims as they stand (never a refused one); s. 118(4)(a)'s bar, a (b)
     * claimed for another dependant, is the caller's, read from the same claims.
     */
    static boolean entitledUnderFederalB(PersonalTaxCase c, PersonalTaxModel.DependantSlot slot) {
        if (slot.relationship() == PersonalTaxCase.Relationship.NIECE_OR_NEPHEW
                || (!slot.isChild()
                        && !slot.infirm()
                        && slot.relationship() != PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT)) {
            return false;
        }
        boolean hasSpouse = c.spouseNetIncome() != null;
        if (!PersonalTaxModel.canClaimBForPerson(c, hasSpouse)) {
            return false;
        }
        var claims = slot.claims();
        var me = c.claimantSelf();
        if (claims != null) {
            if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me)) {
                return false;
            }
            if (claims.eligibleDependantClaimantIds() != null
                    && !claims.eligibleDependantClaimantIds().contains(me)) {
                return false;
            }
            var fedB = claims.eligibleDependantClaimant();
            var rotB = claims.rightsOrThingsEligibleDependantClaimant();
            if (fedB != null && fedB != PersonalTaxCase.Claimant.NOBODY && fedB != me) {
                return false;
            }
            // Another's (b.1) for the child where (i) fails is theirs through (ii), which only the one who may or could
            // deduct (b) for the child has: s. 118(4)(b)'s agreement is theirs, so this person isn't entitled.
            var cg = claims.caregiverClaimant();
            boolean bothParentsAllYear = hasSpouse
                    && !c.joinedInYear()
                    && !c.separatedInYear()
                    && (!c.noSpouseAtYearEnd() || c.deathOnLastDay());
            if (slot.isChild()
                    && !bothParentsAllYear
                    && cg != null
                    && cg != PersonalTaxCase.Claimant.NOBODY
                    && cg != PersonalTaxCase.Claimant.ELSEWHERE
                    && cg != me) {
                return false;
            }
            // s. 118(4)(b): with the spouse otherwise entitled for them too and no agreement given (neither return's
            // (b) for them, nor a (b.1) through (ii)), neither is entitled.
            boolean agreed = fedB == me || rotB == me || (slot.isChild() && !bothParentsAllYear && cg == me);
            if (!agreed && PersonalTaxModel.spouseMayClaimSlot(c, slot)) {
                return false;
            }
            return rotB == null || rotB == PersonalTaxCase.Claimant.NOBODY || rotB == me;
        }
        throw PersonalTaxModel.open("dependants[" + slot.index() + "].claims");
    }

    /** s. 9(4) amount for an explicit or inferred dependant slot. */
    static BigDecimal eligibleDependantAmountForSlot(PersonalTaxCase c, PersonalTaxModel.DependantSlot slot) {
        BigDecimal base = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::spouseBase);
        BigDecimal threshold =
                PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::spouseThreshold);
        return base.add(threshold)
                .subtract(slot.netIncome())
                .max(BigDecimal.ZERO)
                .min(base);
    }

    /** s. 9(3)'s $7,541 - (B - $754), as an amount, for one entitled under s. 118(1)(a). */
    static BigDecimal spouseAmount(PersonalTaxCase c) {
        BigDecimal base = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::spouseBase);
        BigDecimal threshold =
                PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::spouseThreshold);
        return base.add(threshold)
                .subtract(java.util.Objects.requireNonNull(c.spouseNetIncome()).add(c.spouseSplitIncome()))
                .max(BigDecimal.ZERO)
                .min(base);
    }

    /**
     * s. 19.2(2): where the federal tax is the minimum amount (s. 127.5), (3.1)'s (G − H) × I, I the lowest rate over
     * s. 127.51's 20.5%, plus (4)'s surtax on it: the surtax on the gross tax amount with it less the surtax without.
     */
    public static BigDecimal additionalTax(PersonalTaxCase c, BigDecimal grossTax) {
        BigDecimal excess = minimumTaxExcess(c);
        if (excess.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal basicAdditional = line(excess.multiply(lowestRate(c))
                .divide(PersonalReferenceData.federal(c.year()).minimumTaxRate(), 10, RoundingMode.HALF_UP));
        return basicAdditional.add(surtax(c, grossTax.add(basicAdditional)).subtract(surtax(c, grossTax)));
    }

    /**
     * s. 19.2(3.1)'s G − H: the federal minimum amount less the special foreign tax credit, over Division E's tax
     * (including s. 117(2.1)'s ACWB add-back, which s. 117(2.1) does not except for s. 127.5); positive where the
     * federal tax is determined under s. 127.5.
     */
    private static BigDecimal minimumTaxExcess(PersonalTaxCase c) {
        var regular = FederalTaxModel.regular(c);
        // G, the minimum amount less the special foreign tax credit (s. 127.54(2)(a), the credit deductible); H,
        // Division E's tax, after the s. 126 credit claimed and including s. 117(2.1)'s ACWB add-back.
        // Division E's s. 126 credit wherever non-business-income tax is paid: on the foreign property or a U.S.
        // state's on the U.S. social security benefits.
        boolean foreignTax = PersonalTaxModel.totalForeignTaxPaid(c).signum() > 0
                || c.usSocialSecurityStateTaxPaid().signum() > 0;
        BigDecimal credit = foreignTax ? new BigDecimal(FederalTaxModel.lines(c).get("T1.40500")) : BigDecimal.ZERO;
        BigDecimal deductible = foreignTax ? FederalTaxModel.foreignCreditDeductible(c) : BigDecimal.ZERO;
        return MinimumTaxModel.minimumAmount(c, regular.credits())
                .subtract(FederalTaxModel.specialForeignTaxCredit(c, deductible))
                .max(BigDecimal.ZERO)
                .subtract(regular.basicFederalTax().subtract(credit))
                .subtract(FederalTaxModel.workersBenefitAddBack(c));
    }

    /**
     * s. 16(1) on s. 16(2)'s gross tax amount: the basic tax less the non-refundable credits (subdivision b), no
     * additional tax (ss. 11, 12) and no subdivision d credit here. The dividend credit (s. 19.1) is subdivision f's,
     * after the surtax.
     */
    public static BigDecimal surtax(PersonalTaxCase c, BigDecimal grossTax) {
        // ON428 lines 66 and 67, each a line of its own, then their sum (68).
        var tiers = PersonalReferenceData.ontario(c.year()).surtaxTiers();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < tiers.size(); i++) {
            total = total.add(line(grossTax.subtract(PersonalReferenceData.ontarioSurtaxThreshold(c, i))
                    .max(BigDecimal.ZERO)
                    .multiply(tiers.get(i).rate())));
        }
        return total;
    }

    /**
     * s. 21.1(3.1): the lesser of $875 and the lowest rate on the employment income, less 5% of the greater excess,
     * nil where that is more. Alone, the person's adjusted income and personal adjusted income are both the net income
     * (no amount of s. 122.6's adjustments here), so the excess over $32,500 is the greater.
     */
    public static BigDecimal lift(BigDecimal employmentIncome, BigDecimal netIncome, BigDecimal familyIncome) {
        var on = PersonalReferenceData.latestOntario();
        BigDecimal d = on.liftMaximum().min(line(employmentIncome.multiply(on.liftRate())));
        BigDecimal personal = netIncome.subtract(on.liftIndividualThreshold()).max(BigDecimal.ZERO);
        BigDecimal family = familyIncome.subtract(on.liftFamilyThreshold()).max(BigDecimal.ZERO);
        BigDecimal e = line(personal.max(family).multiply(on.liftReductionRate()));
        return line(d.subtract(e).max(BigDecimal.ZERO));
    }

    /** s. 24(2) on s. 24(0.1)'s combined income. */
    public static BigDecimal healthPremium(BigDecimal combined) {
        var tiers = PersonalReferenceData.latestOntario().healthPremiumTiers();
        PersonalReferenceData.HealthPremiumTier matched = null;
        for (var tier : tiers) {
            if (combined.compareTo(tier.from()) > 0) {
                matched = tier;
            }
        }
        if (matched == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal computed = matched.base().add(matched.rate().multiply(combined.subtract(matched.from())));
        return line(computed.min(matched.cap()));
    }

    /** s. 9's age credit: 65 by the end of the year, the amount less 15% of the income above the threshold. */
    public static BigDecimal ageAmount(PersonalTaxCase c, int age, BigDecimal income) {
        var on = PersonalReferenceData.ontario(c.year());
        if (age < on.ageFromAge()) {
            return BigDecimal.ZERO;
        }
        BigDecimal threshold = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::ageThreshold);
        BigDecimal reduction =
                line(income.subtract(threshold).max(BigDecimal.ZERO).multiply(on.ageReductionRate()));
        BigDecimal amount = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::ageAmount);
        return line(amount.subtract(reduction).max(BigDecimal.ZERO));
    }

    /**
     * s. 21(2)'s E / F: E the federal s. 126(1)(b)(i) income; F the income earned in Ontario and the split income, less
     * (H) the federal (ii)(A)(III) deductions; nil where F is nil. Not stored (no engine code cites it), relied on: ITR
     * s. 2601(1), "the individual's income earned in the taxation year in the particular province is the individual's
     * income for the taxation year", the income after s. 20(1)(ww).
     */
    private static BigDecimal foreignShare(PersonalTaxCase c) {
        BigDecimal f = PersonalTaxModel.netIncome(c)
                .add(PersonalTaxModel.splitIncome(c))
                .subtract(PersonalTaxModel.otherPaymentsDeduction(c))
                .subtract(PersonalTaxModel.treatyExemptDeduction(c))
                .subtract(PersonalTaxModel.netCapitalLossesClaimed(c));
        return f.signum() <= 0
                ? BigDecimal.ZERO
                : PersonalTaxModel.qualifyingIncome(c).divide(f, MathContext.DECIMAL128);
    }

    /**
     * s. 9(17)'s Y − Z for the spouse {@code s}, as an amount (ON428 line 58640): Y their age, pension and disability
     * credits ((8), (10), (12)); Z their AA − BB, AA their Division B tax without reference to s. 19.2 and with no
     * amount deducted under that Division (basic tax under s. 6, surtax under s. 16 on it since no subdivision b or d
     * credits are deducted there, and split tax under s. 12.1(2)) less the credits AA names ((2), (9), (11) and (14)),
     * BB nil (Ontario having no s. 9(15) or (16) tuition or education credits).
     */
    public static BigDecimal unusedAmounts(PersonalTaxCase s) {
        // s. 9(8)'s H: the income with no s. 20(1)(ww) deduction.
        // Y's s. 9(12) amount is what the final return deducts, a separate return's claim off it (s. 118.93's cap).
        BigDecimal disability = claimedDisability(s);
        BigDecimal pensionClaimed = claimedPension(s);
        BigDecimal adoptionClaimed = claimedAdoption(s);
        BigDecimal cppEiClaimed = claimedCppEi(s);
        BigDecimal transferable = ageAmount(s, s.age(), PersonalTaxModel.incomeWithoutSplitDeduction(s))
                .add(pensionClaimed)
                .add(disability);
        BigDecimal kept = basicPersonalAmount(s).add(cppEiClaimed).add(adoptionClaimed);
        BigDecimal basicTax = onTheChart(s, PersonalTaxModel.taxableIncome(s));
        BigDecimal spouseFirstFigure = firstFigure(s);
        // AA's (14): the spouse's carried tuition, after their (2) to (13) credits (ON(S11) uses first figure alone).
        BigDecimal adultCaregiver = adultCaregiverAmounts(s);
        BigDecimal dependantDisability = claimedDependantDisability(s);
        BigDecimal maxTuition = tuitionClaimed(
                s, spouseFirstFigure, kept.add(transferable).add(adultCaregiver).add(dependantDisability));
        var fc = s.finalReturnClaims();
        BigDecimal carriedTuition = fc != null && fc.ontarioTuitionAmount() != null
                ? maxTuition.min(fc.ontarioTuitionAmount())
                : maxTuition;
        kept = kept.add(carriedTuition);
        // s. 9(17) AA: Division B tax without s. 19.2 and with no amount deducted under Division B includes basic tax
        // (s. 6, ON428 line 8 as written), Ontario surtax (s. 16(1) on basicTax per s. 16(2)), and tax on split income
        // (s. 12.1(2)), less the kept credits; when neither surtax nor split tax applies, ON(S2) subtracts kept
        // directly
        // from the spouse's first figure.
        BigDecimal surtax = surtax(s, basicTax);
        BigDecimal lowestRate = lowestRate(s);
        BigDecimal splitTax = line(PersonalTaxModel.splitIncome(s)
                .multiply(PersonalReferenceData.ontario(s.year()).splitIncomeRate()));
        BigDecimal taxBaseLeft = surtax.signum() == 0 && splitTax.signum() == 0
                ? spouseFirstFigure.subtract(kept).max(BigDecimal.ZERO)
                : basicTax.add(surtax)
                        .add(splitTax)
                        .subtract(kept.multiply(lowestRate))
                        .max(BigDecimal.ZERO)
                        .divide(lowestRate, MathContext.DECIMAL128);
        return line(transferable.subtract(taxBaseLeft).max(BigDecimal.ZERO));
    }

    /**
     * s. 20(3)'s A + B + C: the basic reduction, and C's $379 (s. 20(5), indexed: T4127 2026's $554) for a spouse who
     * transfers their s. 9(12) credit to the person (s. 20(7)(c)), the person having the greater income (s. 20(2)).
     * B's for the child under 18 (s. 20(6): a qualified dependant of whom the person is the eligible individual).
     */
    public static BigDecimal personalAmount(PersonalTaxCase c, BigDecimal netIncome) {
        // Both dying the same day, each child's eligible individual immediately before the deaths takes B and C (s.
        // 20(6)(b)(i); s. 20(7): no one else may include C once they include B); not named (the second child never
        // is), the parent the child's claims name, else the higher net income (PersonalTaxModel.namedByClaims, the
        // class Javadoc's convention).
        Boolean named = c.childEligibleIndividual();
        boolean sameDay = c.finalReturn() && c.spouseDiedSameDay();
        BigDecimal spouseIncome = c.spouseNetIncome();
        boolean sameDayClaimant =
                sameDay && (named != null ? named : PersonalTaxModel.namedByClaims(c, true, netIncome, spouseIncome));
        boolean sameDaySecondClaimant = sameDay && PersonalTaxModel.namedByClaims(c, false, netIncome, spouseIncome);
        // s. 20(2) reaches only a person residing with a cohabiting spouse on December 31, at any time of it: neither
        // spouse does in a year one of them dies before it or they live separate and apart at year end; a death on
        // December 31 leaves them together that day.
        boolean apartOnDecember31 = (c.noSpouseAtYearEnd() && !c.deathOnLastDay()) || c.separatedInYear();
        boolean includes = spouseIncome == null
                || apartOnDecember31
                || PersonalTaxModel.compareIncomes(netIncome, spouseIncome) > 0;
        boolean infirmSpouse = spouseIncome != null && c.spouseDisabilityTransferred() && includes;
        BigDecimal basicRed = basicReduction(c);
        BigDecimal depRed =
                PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::dependantReduction);
        BigDecimal amount = infirmSpouse ? basicRed.add(depRed) : basicRed;
        // s. 20(7)(a): an infirm dependant of 18 or older for whom the person has s. 9(6.1), the higher-income spouse
        // (s. 20(2)). (2) is exclusive for every dependant it names: (6)(b) and (7) already admit "the individual or
        // the individual's cohabiting spouse", so its only work is choosing which of them includes one; at equal
        // incomes neither "exceeds", and no one includes a child, an infirm dependant or the spouse.
        if (!includes) {
            return amount;
        }
        amount = amount.add(
                depRed.multiply(BigDecimal.valueOf(c.householdAdultDependants() + adultDependantCredits(c))));
        // B: each child under 18, but on a final return in a year a spouse dies before Dec 31: s. 20(6)(b)(ii) gives
        // the child to the eligible individual at the end of the year, the survivor, and the deceased has no
        // cohabiting spouse then.
        boolean deceasedFirst =
                c.finalReturn() && c.noSpouseAtYearEnd() && !c.deathOnLastDay() && !c.spouseDiedEarlier();
        boolean first =
                c.childAge() != null && (!deceasedFirst || sameDayClaimant) && !c.childsEligibleIndividualElsewhere();
        boolean second = c.secondChildAge() != null && (!deceasedFirst || sameDaySecondClaimant);
        // C (s. 20(7)(b)): either entitled to s. 9(13) (disabled child), OR would have s. 9(6.1) at 18 (infirm child
        // not barred by s. 118(4)(c), respecting s. 118(4)(a) once (b) is claimed for another dependant).
        boolean firstInfirmInC = infirmChildWouldHaveSixPointOneAt18(c, true);
        boolean secondInfirmInC = infirmChildWouldHaveSixPointOneAt18(c, false);
        boolean cohabitingOnDec31 = spouseIncome != null && !apartOnDecember31;
        boolean firstInC =
                (firstInfirmInC && c.childInfirm()) || childHas9_13ForTaxReduction(c, true, cohabitingOnDec31);
        boolean secondInC =
                (secondInfirmInC && c.secondChildInfirm()) || childHas9_13ForTaxReduction(c, false, cohabitingOnDec31);
        return amount.add(childAmount(c, first, firstInC)).add(childAmount(c, second, secondInC));
    }

    private static boolean infirmChildWouldHaveSixPointOneAt18(PersonalTaxCase c, boolean firstChild) {
        if ((firstChild ? c.childAge() : c.secondChildAge()) == null) {
            return false;
        }
        if (firstChild ? c.childUnrelated() : c.secondChildUnrelated()) {
            return true;
        }
        var claims = firstChild ? c.firstChildClaims() : c.secondChildClaims();
        if (claims != null
                && (claims.eligibleDependantClaimant() == PersonalTaxCase.Claimant.ELSEWHERE
                        || claims.rightsOrThingsEligibleDependantClaimant() == PersonalTaxCase.Claimant.ELSEWHERE)) {
            return false;
        }
        boolean spouseEntitled = firstChild
                ? c.spouseMayClaimChildAsEligibleDependant()
                : c.spouseMayClaimSecondChildAsEligibleDependant();
        if (spouseEntitled) {
            return false;
        }
        return !selfEntitledToFederalBForChild(c, firstChild, claims);
    }

    private static boolean selfEntitledToFederalBForChild(
            PersonalTaxCase c, boolean firstChild, PersonalTaxCase.@Nullable DependantClaims claims) {
        boolean hasSpouse = c.spouseNetIncome() != null;
        if (!PersonalTaxModel.canClaimBForPerson(c, hasSpouse) || PersonalTaxModel.claimsSpouseAmount(c)) {
            return false;
        }
        var target = firstChild ? PersonalTaxCase.ChildTarget.FIRST_CHILD : PersonalTaxCase.ChildTarget.SECOND_CHILD;
        if (FederalTaxModel.claimedBOnOtherDependant(c, target)) {
            return false;
        }
        if (claims != null) {
            var me = c.claimantSelf();
            if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(me)) {
                return false;
            }
            if (claims.eligibleDependantClaimantIds() != null
                    && !claims.eligibleDependantClaimantIds().contains(me)) {
                return false;
            }
            var fedB = claims.eligibleDependantClaimant();
            var rotB = claims.rightsOrThingsEligibleDependantClaimant();
            return (fedB == null || fedB == PersonalTaxCase.Claimant.NOBODY || fedB == me)
                    && (rotB == null || rotB == PersonalTaxCase.Claimant.NOBODY || rotB == me);
        }
        throw PersonalTaxModel.open("dependants[" + (firstChild || c.childAge() == null ? 0 : 1) + "].claims");
    }

    private static boolean childHas9_13ForTaxReduction(
            PersonalTaxCase c, boolean firstChild, boolean cohabitingOnDec31) {
        boolean disabled = firstChild ? c.childDisabled() : c.secondChildDisabled();
        if (!disabled) {
            return false;
        }
        var claims = firstChild ? c.firstChildClaims() : c.secondChildClaims();
        if (claims == null) {
            if (FederalTaxModel.childQualifiesUnder118_3_2(c, firstChild, false, true)) {
                return true;
            }
            if (!cohabitingOnDec31) {
                return false;
            }
            return FederalTaxModel.childQualifiesUnder118_3_2(
                    c.toBuilder()
                            .spouseClaimedChildAsEligibleDependant(false)
                            .spouseClaimedSecondChildAsEligibleDependant(false)
                            .build(),
                    firstChild,
                    false,
                    true);
        }
        if (FederalTaxModel.childQualifiesUnder118_3_2(c, firstChild, false, true)) {
            return true;
        }
        if (!cohabitingOnDec31) {
            return false;
        }
        PersonalTaxCase other = c.toBuilder()
                .taxpayer(
                        c.claimantSelf() == PersonalTaxCase.Claimant.FIRST
                                ? PersonalTaxCase.Claimant.SECOND
                                : PersonalTaxCase.Claimant.FIRST)
                .build();
        return FederalTaxModel.childQualifiesUnder118_3_2(other, firstChild, false, true);
    }

    /** A child's eligible amounts in the personal amount: B, and C as well where {@code inC}. */
    private static BigDecimal childAmount(PersonalTaxCase c, boolean present, boolean inC) {
        if (!present) {
            return BigDecimal.ZERO;
        }
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::dependantReduction)
                .multiply(inC ? BigDecimal.TWO : BigDecimal.ONE);
    }

    /**
     * s. 9(6.1): A × ($21,195 − E.1), E.1 the greater of the dependant's income and $16,401 (TD1ON-WS 2026: $27,066 and
     * $20,944), as an amount; nil where E.1 is the more.
     */
    public static BigDecimal caregiverAmountForAdult(PersonalTaxCase c) {
        BigDecimal income = c.adultDependantIncome();
        if (income == null || !c.effectiveAdultInfirm() || c.ontarioAdultCaregiverElsewhere()) {
            return BigDecimal.ZERO;
        }
        if (c.firstAdultClaims() != null && c.firstAdultClaims().caregiverClaimant() != c.claimantSelf()) {
            return BigDecimal.ZERO;
        }
        return caregiverBaseForAdult(c, income);
    }

    private static BigDecimal caregiverBaseForAdult(PersonalTaxCase c, BigDecimal income) {
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::caregiverAdultBase)
                .subtract(income.max(PersonalReferenceData.ontarioAmount(
                        c, PersonalReferenceData.OntarioYear::caregiverAdultThreshold)))
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 9(13): N, the dependant's (12) credit (including under-18 supplement less care expenses above threshold for a
     * child), less P, their Ontario tax less their (2) and (8) credits, as an amount (ON428 line 58480).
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

    private static BigDecimal disabilityFromAdultDependant(
            PersonalTaxCase c, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        if (!FederalTaxModel.adultEntitledToDisabilityTransfer(c, rootCase, target, true)) {
            return BigDecimal.ZERO;
        }
        BigDecimal income = java.util.Objects.requireNonNull(c.adultDependantIncome());
        BigDecimal lowestRate = lowestRate(c);
        BigDecimal tax = taxOn(c, income)
                .subtract(basicPersonalAmount(c)
                        .add(ageAmount(c, c.adultDependantAge(), income))
                        .multiply(lowestRate))
                .max(BigDecimal.ZERO);
        return line(PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::disability)
                .subtract(tax.divide(lowestRate, MathContext.DECIMAL128))
                .max(BigDecimal.ZERO));
    }

    private static BigDecimal disabilityFromChildren(PersonalTaxCase c) {
        BigDecimal amount = BigDecimal.ZERO;
        if (FederalTaxModel.childEntitledToDisabilityTransfer(c, true)) {
            amount = amount.add(disabilityFromChild(
                    c, c.childAge(), c.childNetIncome(), PersonalTaxModel.childCareForDisabledChild(c, true)));
        }
        if (FederalTaxModel.childEntitledToDisabilityTransfer(c, false)) {
            amount = amount.add(disabilityFromChild(
                    c,
                    c.secondChildAge(),
                    c.secondChildNetIncome(),
                    PersonalTaxModel.childCareForDisabledChild(c, false)));
        }
        return amount;
    }

    /** The under-18 supplement less the care or supervision above its threshold, nil at least. */
    private static BigDecimal supplement(PersonalTaxCase c, BigDecimal careExpenses) {
        return PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::disabilitySupplement)
                .subtract(careExpenses
                        .subtract(PersonalReferenceData.ontarioAmount(
                                c, PersonalReferenceData.OntarioYear::disabilityCareThreshold))
                        .max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 9(12), (13) for a disabled child: N ($7,175 indexed plus under-18 supplement $4,185 indexed less care expenses
     * above $2,451 indexed) less the child's Ontario tax above their basic personal credit.
     */
    public static BigDecimal disabilityFromChild(
            PersonalTaxCase c, @Nullable Integer age, BigDecimal childIncome, BigDecimal careExpenses) {
        if (age == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal amount = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::disability);
        if (age < 18) {
            amount = amount.add(supplement(c, careExpenses));
        }
        BigDecimal lowestRate = lowestRate(c);
        BigDecimal tax = taxOn(c, childIncome)
                .subtract(basicPersonalAmount(c).multiply(lowestRate))
                .max(BigDecimal.ZERO);
        return line(
                amount.subtract(tax.divide(lowestRate, MathContext.DECIMAL128)).max(BigDecimal.ZERO));
    }

    /** How many infirm adults {@code c} is entitled to s. 9(4), (6.1) or (13) for (s. 20(7)(a)). */
    public static int adultDependantCredits(PersonalTaxCase c) {
        return (hasAdultDependantCredit(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT) ? 1 : 0)
                + (hasAdultDependantCredit(
                                PersonalTaxModel.secondDependant(c), c, PersonalTaxCase.ChildTarget.SECOND_ADULT)
                        ? 1
                        : 0);
    }

    /** Whether {@code rootCase} is entitled to s. 9(4), (6.1) or (13) for {@code parentCase} ({@code target}). */
    static boolean hasAdultDependantCredit(
            PersonalTaxCase parentCase, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        // Entitled to (4) where s. 118(4)(c) bars (d), else to (6.1) through s. 118(1)(d): the case's parent is infirm,
        // 18 or older and dependent on the person.
        if (parentCase.adultDependantIncome() == null || !parentCase.effectiveAdultInfirm()) {
            return false;
        }
        Boolean inC = parentCase.adultInC();
        if (inC != null) {
            return inC;
        }
        if (parentCase.firstAdultClaims() != null) {
            var claims = parentCase.firstAdultClaims();
            var me = rootCase.claimantSelf();
            boolean inIds =
                    claims.claimantIds().isEmpty() || claims.claimantIds().contains(me);
            boolean viaFedB = FederalTaxModel.entitledUnderBForParents(parentCase, rootCase, target)
                    && claims.eligibleDependantClaimant() != PersonalTaxCase.Claimant.ELSEWHERE;
            boolean viaSixPointOne = !FederalTaxModel.adultBarredUnderFourC(parentCase, rootCase, target)
                    && !parentCase.ontarioAdultCaregiverElsewhere()
                    && inIds;
            boolean viaThirteen = parentCase.adultDependantDisabled()
                    && !parentCase.ontarioAdultDisabilityElsewhere()
                    && (claims.disabilityClaimant() == me || (claims.disabilityClaimant() == null && inIds));
            return viaFedB || viaSixPointOne || viaThirteen;
        }
        return !parentCase.ontarioAdultCaregiverElsewhere();
    }

    /**
     * ON428 line 58689: medical expenses for self, spouse or common-law partner, and children under 18 (TA 2007 s.
     * 9(20) EE).
     */
    public static BigDecimal line58689(PersonalTaxCase c) {
        return PersonalTaxModel.medicalSummary(c).line58689();
    }

    /** ON428 line 58729: allowable amount of medical expenses for other dependants (TA 2007 s. 9(20) GG). */
    public static BigDecimal line58729(PersonalTaxCase c) {
        return PersonalTaxModel.medicalSummary(c).line58729();
    }

    /**
     * s. 9(20): (EE − FF) + GG, EE line 58689, FF the lesser of $2,010 indexed (2025 $2,885, 2026 $2,940) and 3% of
     * net income, GG line 58729 (each dependant's E − F, nil at least by the federal Act's s. 257, held to its cap).
     * EE − FF isn't floored: FF past EE comes off GG. Reading: the whole, where negative, is nil: the stored Act has no
     * s. 257, but s. 9(20) entitles the individual to "a tax credit", and a negative one would add to the tax.
     */
    static BigDecimal medicalExpenseAmount(PersonalTaxCase c) {
        var summary = PersonalTaxModel.medicalSummary(c);
        BigDecimal ff = medicalThreshold(c)
                .min(line(PersonalTaxModel.netIncome(c)
                        .max(BigDecimal.ZERO)
                        .multiply(PersonalReferenceData.ontario(c.year()).medicalExpenseIncomeRate())));
        return summary.line58689().subtract(ff).add(summary.line58729()).max(BigDecimal.ZERO);
    }

    /**
     * s. 9(6.1), or (7.1) above (4)'s credit for a parent the person is entitled to claim under s. 118(1)(b), for the
     * case's parents.
     */
    static BigDecimal adultCaregiverAmounts(PersonalTaxCase c) {
        PersonalTaxCase secondParent = PersonalTaxModel.secondDependant(c);
        return adultCaregiverForParent(c, c, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                .add(adultCaregiverForParent(secondParent, c, PersonalTaxCase.ChildTarget.SECOND_ADULT));
    }

    private static BigDecimal adultCaregiverForParent(
            PersonalTaxCase parentCase, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        if (FederalTaxModel.adultBarredUnderFourC(parentCase, rootCase, target)) {
            return FederalTaxModel.entitledUnderBForParents(parentCase, rootCase, target)
                    ? caregiverAboveCredit(parentCase)
                    : BigDecimal.ZERO;
        }
        return caregiverAmountForAdult(parentCase);
    }

    /**
     * s. 9(7.1) for the case's first parent: F.1, (6.1)'s credit but for (4)(c), less G.1. G.1 is "the individual's
     * tax credit determined ... in respect of the person under subsection (4)": the credit s. 9(4)'s formula gives for
     * them, whether or not it is the one deducted (s. 8 para. 6 applies s. 118(4)(a) to what is deducted, not to what
     * is determined; F.1 is likewise a credit that "would be determined"), as federal (e) reads the amount "determined
     * under paragraph ... (b)".
     */
    private static BigDecimal caregiverAboveCredit(PersonalTaxCase c) {
        BigDecimal income = c.adultDependantIncome();
        if (income == null || !c.effectiveAdultInfirm()) {
            return BigDecimal.ZERO;
        }
        BigDecimal f1 = caregiverBaseForAdult(c, income);
        BigDecimal base = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::spouseBase);
        BigDecimal threshold =
                PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::spouseThreshold);
        BigDecimal g = base.add(threshold).subtract(income).max(BigDecimal.ZERO).min(base);
        return f1.subtract(g).max(BigDecimal.ZERO);
    }

    /**
     * s. 9(21): (A × HH) + 11.16% of the rest, HH the first $200 of the total gifts used federally; ON428 lines 47 and
     * 48, each written, line 58969 their sum.
     */
    public static BigDecimal donationCredit(BigDecimal gifts) {
        var on = PersonalReferenceData.latestOntario();
        BigDecimal hh = gifts.min(on.donationFirstTier());
        return line(hh.multiply(on.creditRate()))
                .add(line(gifts.subtract(hh).multiply(on.donationAboveFirstTierRate())));
    }

    /** Unrounded Ontario donation credit for {@code TA 2007 s. 8 para. 11} across returns. */
    static BigDecimal exactDonationCredit(BigDecimal gifts) {
        var on = PersonalReferenceData.latestOntario();
        BigDecimal hh = gifts.min(on.donationFirstTier());
        return hh.multiply(on.creditRate()).add(gifts.subtract(hh).multiply(on.donationAboveFirstTierRate()));
    }

    /**
     * s. 9(12), entitled under s. 118.3(1) (nil if declined or barred under s. 118.3(1)(c)): 2025 $10,298, 2026
     * $10,494; under 18, M ((a)) the supplement less the care above its threshold added.
     */
    public static BigDecimal disabilityAmount(PersonalTaxCase c) {
        if (!c.disability()
                || Boolean.FALSE.equals(c.claimsDisabilityAmount())
                || (!PersonalTaxModel.patientClaims31600(c) && PersonalTaxModel.hasAttendantMedicalOnSelf(c))) {
            return BigDecimal.ZERO;
        }
        BigDecimal amount = PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::disability);
        return c.age() < 18 ? amount.add(supplement(c, PersonalTaxModel.ownCareOrSupervision(c))) : amount;
    }

    /**
     * ON(S11) line 2 / ON(S2) line 5: line 26000 as written up to the first bracket's top, else ON428 line 8 as written
     * divided by the lowest rate and rounded cent half-up.
     */
    static BigDecimal firstFigure(PersonalTaxCase c) {
        return firstFigureForIncome(c, line(PersonalTaxModel.taxableIncome(c)));
    }

    /** Same for an explicit taxable income (such as a separate {@code s. 70(2)} return). */
    static BigDecimal firstFigureForIncome(PersonalTaxCase c, BigDecimal taxable) {
        return taxable.compareTo(PersonalReferenceData.ontarioBracket(c, 1)) <= 0
                ? taxable
                : line(onTheChart(c, taxable).divide(lowestRate(c), MathContext.DECIMAL128));
    }

    /**
     * s. 9(14), as an amount: the lesser of (b) the credits carried in and (a) {@code firstFigure} (s. 6 basic
     * personal income tax using ON(S11) line 2, without split tax or surtax) less the {@code credits} under s. 9(2) to
     * (13).
     */
    public static BigDecimal tuitionClaimed(PersonalTaxCase c, BigDecimal firstFigure, BigDecimal credits) {
        // ON(S11)'s room, written: firstFigure minus ON428 line 31 credits.
        BigDecimal room = line(firstFigure.subtract(credits).max(BigDecimal.ZERO));
        return c.ontarioTuitionCarriedForward().min(room);
    }

    /**
     * s. 9(11) J: the lesser of (a) $10,835 (2009's, s. 23(1) para. 2: $15,846 for 2026) and (b) K − L, the expenses in
     * the federal s. 118.01(2) claim less what reimburses them.
     */
    public static BigDecimal adoptionAmount(PersonalTaxCase c) {
        return c.adoptionExpenses()
                .subtract(c.adoptionReimbursements())
                .max(BigDecimal.ZERO)
                .min(PersonalReferenceData.ontarioAmount(c, PersonalReferenceData.OntarioYear::adoptionExpensesMax));
    }

    /**
     * Whether s. 9(17) moves some of the spouse {@code s}'s (12) credit: their disability amount, taken last, is not
     * all used by Z.
     */
    public static boolean transfersDisability(PersonalTaxCase s) {
        // The s. 9(12) amount the return claims: a final return's given claims (s. 118.93) or its share.
        return claimedDisability(s).signum() > 0 && unusedAmounts(s).signum() > 0;
    }

    /**
     * s. 21(4) 2.'s "tax otherwise payable": the tax under the Division without s. 19.1 (the dividend credit), 19.2,
     * 21.1 and 22, the reduction (s. 20) in it, worked on that tax: s. 20(10)'s own tax otherwise payable leaves out
     * only ss. 21, 21.1 and 22, so the reduction too reads the Division without s. 19.1 (s. 20(9)(a) still bars it
     * under the minimum tax).
     */
    private static BigDecimal otherwisePayable(
            PersonalTaxCase c,
            BigDecimal netIncome,
            BigDecimal basic,
            BigDecimal surtax,
            boolean minimumTax,
            BigDecimal splitFloor) {
        BigDecimal tax = basic.add(surtax);
        BigDecimal reduction = minimumTax
                ? BigDecimal.ZERO
                : personalAmount(c, netIncome)
                        .multiply(BigDecimal.TWO)
                        .subtract(tax)
                        .max(BigDecimal.ZERO)
                        .min(tax)
                        .min(tax.subtract(splitFloor).max(BigDecimal.ZERO));
        return tax.subtract(reduction).max(BigDecimal.ZERO);
    }

    /**
     * ON428 Part A, lines 1 to 8: s. 6(1)'s tax as the chart writes it, the amount above the bracket at its rate
     * (line 6) plus the tax up to the bracket (line 7, the form's printed figure, the exact tax to the cent: 2025's
     * $7,510.09 is $7,510.0865).
     */
    public static BigDecimal onTheChart(PersonalTaxCase c, BigDecimal base) {
        var brackets = PersonalReferenceData.ontario(c.year()).brackets();
        int count = brackets.size();
        BigDecimal below = BigDecimal.ZERO;
        int i = 0;
        while (i + 1 < count && base.compareTo(PersonalReferenceData.ontarioBracket(c, i + 1)) > 0) {
            below = PersonalReferenceData.ontarioBracket(c, i + 1);
            i++;
        }
        return line(taxOn(c, below))
                .add(line(base.subtract(below)
                        .max(BigDecimal.ZERO)
                        .multiply(brackets.get(i).rate())));
    }

    /** s. 6(1), paragraphs 1 to 5. */
    public static BigDecimal taxOn(PersonalTaxCase c, BigDecimal base) {
        var brackets = PersonalReferenceData.ontario(c.year()).brackets();
        int count = brackets.size();
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal below = BigDecimal.ZERO;
        for (int i = 0; i < count; i++) {
            BigDecimal top = i + 1 < count ? PersonalReferenceData.ontarioBracket(c, i + 1) : base.max(below);
            tax = tax.add(base.min(top)
                    .subtract(below)
                    .max(BigDecimal.ZERO)
                    .multiply(brackets.get(i).rate()));
            below = top;
        }
        return tax;
    }

    public static BigDecimal dividendTaxCredit(PersonalTaxCase c) {
        BigDecimal nonEligibleGrossUp = PersonalTaxModel.nonEligibleGrossUp(c.nonEligibleDividends());
        BigDecimal eligibleGrossUp = PersonalTaxModel.eligibleGrossUp(c.eligibleDividends());
        for (var slip : c.t5Slips()) {
            nonEligibleGrossUp =
                    nonEligibleGrossUp.add(PersonalTaxModel.nonEligibleGrossUp(slip.nonEligibleDividends()));
            eligibleGrossUp = eligibleGrossUp.add(PersonalTaxModel.eligibleGrossUp(slip.eligibleDividends()));
        }
        for (var slip : c.t3Slips()) {
            nonEligibleGrossUp =
                    nonEligibleGrossUp.add(PersonalTaxModel.nonEligibleGrossUp(slip.nonEligibleDividends()));
            eligibleGrossUp = eligibleGrossUp.add(PersonalTaxModel.eligibleGrossUp(slip.eligibleDividends()));
        }
        var on = PersonalReferenceData.ontario(c.year());
        // Worksheet ON428 for line 61520: each kind's credit a line of its own (lines 1 and 2), then their sum (3).
        return line(nonEligibleGrossUp.multiply(on.nonEligibleDividendCreditRate()))
                .add(line(eligibleGrossUp.multiply(on.eligibleDividendCreditRate())));
    }

    private static BigDecimal line(BigDecimal amount) {
        return PersonalTaxModel.line(amount);
    }

    private static String cents(BigDecimal amount) {
        return PersonalTaxModel.cents(amount);
    }
}
