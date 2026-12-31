package com.jagsits.financial.common.specification.personal;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The rights-or-things return (ITA s. 70(2)): the salary owed at death taxed as if another person's whose only income
 * it is ((a), (b): the income the return is taxed on), with the deductions "to which the taxpayer was entitled" under
 * ss. 110, 118 to 118.7 and 118.9 "in computing the taxpayer's ... tax payable" ((c)).
 *
 * <p>Reading of (c) (settled by three independent readings of the Act, two to one): the relative clause names whose
 * entitlement and in which computation, so each deduction is the taxpayer's own, worked on the taxpayer's facts and
 * income for the year as the final return has them; (b) settles only the income taxed. s. 118.93 then pools the
 * deductions it lists (s. 118(3), (10), ss. 118.01 to 118.7, 118.9) across the returns, their total held to one
 * return's ("if no separate returns were filed": the combined income); s. 118(1), (2) and (11) are in neither list, so
 * the personal, age and caregiver amounts, worked on the final return's income, go in full on each return. So: the
 * basic personal amount's C.01 and the age amount on the final return's income; the medical expense threshold (C) the
 * final return's; the Canada employment amount within the final return's employment income (nil where it has none);
 * the pension amount the taxpayer's, claimable here with no pension income; the gifts' limit (s. 118.1(1) "total
 * gifts" (a)(ii)) the final return's net income and s. 118.1(3)'s D on its taxable income. Ontario's the same
 * (Taxation Act, 2007 s. 8 para. 11, s. 9: its credits on the federal entitlements), with its surtax, reduction (A
 * alone) and LIFT on the separate return's own income (s. 21.1 claimed there as on the final return, nothing limiting
 * the two; no spouse's income in its adjusted income, s. 122.6: the deceased has no cohabiting spouse at the end of the
 * year), and no health premium (s. 24(5)).
 *
 * <p>Where either return's claims are given, s. 118.93's one total (the request's convention, taken as given, not a
 * reading): one return's listed amounts, its tuition among them, and its gifts credit less both returns' gifts credits,
 * that part at the lowest rate rounded down ({@link #room}); Ontario's the same with its own lines, rate and credit.
 * The claims given stand, refused only where they alone (the final return's tuition beside them) pass it. The final
 * return's lines left out are claimed in full, the deceased's own, in the order 33200, 31600, 31800, 31260, 31400, CPP
 * and EI, 31300, 31270 (Ontario's 58769, 58440, 58480, 58360, CPP and EI, 58330), each but line 33200 within one
 * return's, together within what the total leaves after every claim given on both returns and the final return's
 * tuition, its gifts left out counted at the most it can claim and the separate return's at none. The separate
 * return's take the rest: its gifts left out first ({@link #separateGiftsLeftOut}), then its listed lines in the same
 * order, each within the deceased's entitlement on the final return's figures and, but line 33200, one return's; its
 * tuition lines left out nil.
 */
public final class RightsOrThingsModel {

    private RightsOrThingsModel() {}

    static @Nullable Boolean rotClaimsSpouseAmount(@Nullable PersonalTaxCase c) {
        if (c == null) {
            return null;
        }
        var rc = c.rightsOrThingsClaims();
        return (rc != null && rc.claimsSpouseAmount() != null)
                ? rc.claimsSpouseAmount()
                : c.rightsOrThingsClaimsSpouseAmount();
    }

    static @Nullable Boolean rotClaimsProvincialSpouseAmount(@Nullable PersonalTaxCase c) {
        if (c == null) {
            return null;
        }
        var rc = c.rightsOrThingsClaims();
        return (rc != null && rc.claimsProvincialSpouseAmount() != null)
                ? rc.claimsProvincialSpouseAmount()
                : c.rightsOrThingsClaimsProvincialSpouseAmount();
    }

    private static boolean hasAnyRotDependantClaimant(PersonalTaxCase c, boolean provincial) {
        for (PersonalTaxModel.DependantSlot slot : PersonalTaxModel.dependantSlots(c)) {
            var claims = slot.claims();
            if (claims == null) {
                continue;
            }
            var claimant = provincial
                    ? claims.rightsOrThingsProvincialEligibleDependantClaimant()
                    : claims.rightsOrThingsEligibleDependantClaimant();
            if (claimant != null) {
                return true;
            }
        }
        return false;
    }

    private record ResolvedRotChoice(boolean claimsFedA, PersonalTaxModel.@Nullable DependantSlot fedBSlot) {}

    /**
     * The separate return's (a) or (b) (s. 70(2)(c): the deductions s. 118(1) gives, the person's to claim), as the
     * case gives them: its spouse amount claim and the dependant it names, if any; left open where it has someone to
     * claim.
     */
    private static ResolvedRotChoice resolveRotChoice(PersonalTaxCase c) {
        Boolean rotSpouse = rotClaimsSpouseAmount(c);
        var slot = PersonalTaxModel.rightsOrThingsEligibleDependantSlot(c, false);
        if (rotSpouse == null
                && slot == null
                && (PersonalTaxModel.supportsSpouse(c)
                        || !PersonalTaxModel.dependantSlots(c).isEmpty())) {
            throw PersonalTaxModel.open("rightsOrThingsReturn.claimsSpouseAmount");
        }
        return new ResolvedRotChoice(Boolean.TRUE.equals(rotSpouse) && PersonalTaxModel.supportsSpouse(c), slot);
    }

    /**
     * The separate return's tax, {@code finalReturn} the final return as claimed (from {@link #finalReturn}). Supports
     * explicit {@code rightsOrThingsClaims}, {@code (a)}/{@code (b)} elections (including neither), and
     * Ontario explicit elections; falls back to {@code E7}/{@code E8}/{@code E10} defaults when omitted.
     */
    public static BigDecimal tax(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        var choice = resolveRotChoice(c);
        return tax(c, finalReturn, choice.claimsFedA(), choice.fedBSlot());
    }

    /**
     * The prefix of the separate return's own lines, as the response's rightsOrThingsCredits and its ON428 give them.
     */
    public static final String SEPARATE = "RIGHTS_OR_THINGS.";

    /**
     * The separate return's Schedule 1 lines 30000 to 33500 and its ON428's 58040 to 58800, each under {@link
     * #SEPARATE}: the lines for a spouse, a dependant and caregivers as one sum (the T1's 30300 to 30500, ON428's 58120
     * to 58185), and the CPP and EI amounts as one (the request's one claim of them).
     */
    static Map<String, String> lines(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        var choice = resolveRotChoice(c);
        var f = federalAmounts(c, finalReturn, choice.claimsFedA(), choice.fedBSlot());
        var o = ontarioAmounts(c, finalReturn, choice.claimsFedA(), choice.fedBSlot());
        var out = new java.util.LinkedHashMap<String, String>();
        out.put(SEPARATE + "T1.30000", cents(f.basic()));
        out.put(SEPARATE + "T1.30100", cents(f.age()));
        out.put(
                SEPARATE + "T1.30300 to 30500",
                cents(f.spouse()
                        .add(f.dependant())
                        .add(f.caregiverChild())
                        .add(f.adultCaregiver())
                        .add(f.adultTopUp())));
        out.put(SEPARATE + "T1.30800, 31000 and 31200", cents(f.cppEi()));
        out.put(SEPARATE + "T1.31260", cents(f.employment()));
        out.put(SEPARATE + "T1.31270", cents(f.homeBuyers()));
        out.put(SEPARATE + "T1.31300", cents(f.adoption()));
        out.put(SEPARATE + "T1.31400", cents(f.pension()));
        out.put(SEPARATE + "T1.31600", cents(f.disability()));
        out.put(SEPARATE + "T1.31800", cents(f.dependantDisability()));
        out.put(SEPARATE + "T1.32300", cents(f.tuition()));
        out.put(SEPARATE + "T1.32400", cents(f.tuitionFromChild()));
        out.put(SEPARATE + "T1.33200", cents(f.medical()));
        out.put(SEPARATE + "T1.33500", cents(f.totalAmounts()));
        out.put(SEPARATE + "ON428.58040", cents(o.basic()));
        out.put(SEPARATE + "ON428.58080", cents(o.age()));
        out.put(
                SEPARATE + "ON428.58120 to 58185",
                cents(o.choice().spouse().add(o.choice().dependant()).add(o.adultCaregiver())));
        out.put(SEPARATE + "ON428.58240, 58280 and 58300", cents(o.cppEi()));
        out.put(SEPARATE + "ON428.58330", cents(o.adoption()));
        out.put(SEPARATE + "ON428.58360", cents(o.pension()));
        out.put(SEPARATE + "ON428.58440", cents(o.disability()));
        out.put(SEPARATE + "ON428.58480", cents(o.dependantDisability()));
        out.put(SEPARATE + "ON428.58560", cents(o.tuition()));
        out.put(SEPARATE + "ON428.58769", cents(o.medical()));
        out.put(SEPARATE + "ON428.58800", cents(o.totalAmounts()));
        var s110 = separateSection110(c, finalReturn);
        out.put(SEPARATE + "T1.25000", cents(s110.get(0)));
        out.put(SEPARATE + "T1.25600.f", cents(s110.get(1)));
        out.put(SEPARATE + "T1.25600.h", cents(s110.get(2)));
        return out;
    }

    private static String cents(BigDecimal amount) {
        return PersonalTaxModel.line(amount).toPlainString();
    }

    /** Gifts claimed on the separate s. 70(2) return ({@link #separateGifts}). */
    public static BigDecimal separateGiftsClaimed(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        return separateGifts(c, finalReturn);
    }

    /** Dependant claimed under s. 118(1)(b) on the separate s. 70(2) return, if any (positive 30400). */
    static PersonalTaxCase.@Nullable ChildTarget claimedEligibleDependantTarget(PersonalTaxCase c) {
        var choice = resolveRotChoice(c);
        var slot = choice.fedBSlot();
        if (choice.claimsFedA() || slot == null) {
            return null;
        }
        BigDecimal basic = basicPersonalAmount(c);
        return FederalTaxModel.eligibleDependantAmountForSlot(c, basic, slot).signum() > 0
                ? PersonalTaxModel.targetOfSlot(c, slot)
                : null;
    }

    private static BigDecimal tax(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot) {
        BigDecimal gifts = separateGifts(c, finalReturn);
        return federal(c, finalReturn, gifts, claimsFedA, fedBSlot)
                .add(ontario(c, finalReturn, gifts, claimsFedA, fedBSlot));
    }

    /**
     * The final return without the rights or things, its s. 118.93 claims as the case gives them
     * ({@code finalReturnClaims}), each listed line it leaves out as the request's convention fills it ({@link
     * #finalFill}), resolved into the claims; both returns' left out, the split is the calculator's to choose, which
     * the model doesn't.
     */
    public static PersonalTaxCase finalReturn(PersonalTaxCase c) {
        if (c.finalReturnClaims() == null && c.rightsOrThingsClaims() == null) {
            throw PersonalTaxModel.open("finalReturnClaims");
        }
        return filledFinalReturn(c);
    }

    private static final Cache<PersonalTaxCase, PersonalTaxCase> FILLED_FINAL_RETURN_CACHE =
            Caffeine.newBuilder().maximumSize(256).build();

    /** {@link #finalReturn}, the final return's lines left out filled whether or not the separate return's are given. */
    private static PersonalTaxCase filledFinalReturn(PersonalTaxCase c) {
        return Objects.requireNonNull(FILLED_FINAL_RETURN_CACHE.get(c, RightsOrThingsModel::computeFilledFinalReturn));
    }

    private static PersonalTaxCase computeFilledFinalReturn(PersonalTaxCase c) {
        PersonalTaxCase rawFin = taxpayer(c);
        PersonalTaxCase one = oneReturn(c);
        var given = c.finalReturnClaims() == null
                ? PersonalTaxCase.SeparateReturnClaims.builder().build()
                : c.finalReturnClaims();
        var s110Final = finalSection110(c, rawFin, one, given);
        var givenWithS110 = withSection110(given, s110Final);
        PersonalTaxCase fin =
                rawFin.toBuilder().finalReturnClaims(givenWithS110).build();
        var fed = finalFill(
                fin,
                one,
                givenWithS110,
                finalExtra(true, c, fin),
                federalGiven(givenWithS110),
                RightsOrThingsModel::federalTuition,
                RightsOrThingsModel::federalEntitled,
                RightsOrThingsModel::withFederal);
        var on = finalFill(
                fin,
                one,
                givenWithS110,
                finalExtra(false, c, fin),
                ontarioGiven(givenWithS110),
                RightsOrThingsModel::ontarioTuition,
                RightsOrThingsModel::ontarioEntitled,
                RightsOrThingsModel::withOntario);
        return fin.toBuilder()
                .finalReturnClaims(withOntario(withFederal(givenWithS110, fed), on))
                .build();
    }

    /** Final return's s. 110 deductions (25000, 25600(f), 25600(h)) filled under s. 114.2. */
    private static List<BigDecimal> finalSection110(
            PersonalTaxCase c, PersonalTaxCase rawFin, PersonalTaxCase one, PersonalTaxCase.SeparateReturnClaims fc) {
        PersonalTaxCase uncappedFin = rawFin.toBuilder().finalReturnClaims(null).build();
        PersonalTaxCase uncappedOne = one.toBuilder().finalReturnClaims(null).build();
        var fullFinal = List.of(
                PersonalTaxModel.otherPaymentsDeduction(uncappedFin),
                PersonalTaxModel.treatyExemptDeduction(uncappedFin),
                PersonalTaxModel.usSocialSecurityDeduction(uncappedFin));
        var rc = c.rightsOrThingsClaims();
        BigDecimal sepGivenTotal = rc == null
                ? BigDecimal.ZERO
                : orNil(rc.otherPaymentsDeduction())
                        .add(orNil(rc.treatyExemptDeduction()))
                        .add(orNil(rc.usSocialSecurityDeduction()));
        var fcGiven = java.util.Arrays.<@Nullable BigDecimal>asList(
                fc.otherPaymentsDeduction(), fc.treatyExemptDeduction(), fc.usSocialSecurityDeduction());
        BigDecimal fcGivenTotal = BigDecimal.ZERO;
        for (BigDecimal g : fcGiven) {
            if (g != null) {
                fcGivenTotal = fcGivenTotal.add(g);
            }
        }
        BigDecimal oneTotal = PersonalTaxModel.section110Deductions(uncappedOne);
        BigDecimal room =
                oneTotal.subtract(fcGivenTotal).subtract(sepGivenTotal).max(BigDecimal.ZERO);
        var filled = new java.util.ArrayList<BigDecimal>(3);
        for (int i = 0; i < 3; i++) {
            BigDecimal g = fcGiven.get(i);
            if (g != null) {
                filled.add(g);
            } else {
                BigDecimal taken = fullFinal.get(i).min(room);
                filled.add(taken);
                room = room.subtract(taken);
            }
        }
        return filled;
    }

    /** Separate return's s. 110 deductions (25000, 25600(f), 25600(h)) filled under s. 114.2. */
    static List<BigDecimal> separateSection110(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        PersonalTaxCase uncappedFin =
                taxpayer(c).toBuilder().finalReturnClaims(null).build();
        PersonalTaxCase uncappedOne =
                oneReturn(c).toBuilder().finalReturnClaims(null).build();
        var entitlement = List.of(
                PersonalTaxModel.otherPaymentsDeduction(uncappedFin),
                PersonalTaxModel.treatyExemptDeduction(uncappedFin),
                PersonalTaxModel.usSocialSecurityDeduction(uncappedFin));
        var rc = c.rightsOrThingsClaims();
        var sepGiven = rc == null
                ? java.util.Collections.<@Nullable BigDecimal>nCopies(3, null)
                : java.util.Arrays.<@Nullable BigDecimal>asList(
                        rc.otherPaymentsDeduction(), rc.treatyExemptDeduction(), rc.usSocialSecurityDeduction());
        BigDecimal sepGivenTotal = BigDecimal.ZERO;
        for (BigDecimal g : sepGiven) {
            if (g != null) {
                sepGivenTotal = sepGivenTotal.add(g);
            }
        }
        BigDecimal finalFiledTotal = PersonalTaxModel.section110Deductions(finalReturn);
        BigDecimal oneTotal = PersonalTaxModel.section110Deductions(uncappedOne);
        BigDecimal room =
                oneTotal.subtract(finalFiledTotal).subtract(sepGivenTotal).max(BigDecimal.ZERO);
        var filled = new java.util.ArrayList<BigDecimal>(3);
        for (int i = 0; i < 3; i++) {
            BigDecimal g = sepGiven.get(i);
            if (g != null) {
                filled.add(g);
            } else {
                BigDecimal taken = entitlement.get(i).min(room);
                filled.add(taken);
                room = room.subtract(taken);
            }
        }
        return filled;
    }

    private static BigDecimal separateSection110Total(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        return sum(separateSection110(c, finalReturn));
    }

    private static PersonalTaxCase.SeparateReturnClaims withSection110(
            PersonalTaxCase.SeparateReturnClaims g, List<BigDecimal> s110) {
        return g.toBuilder()
                .otherPaymentsDeduction(s110.get(0))
                .treatyExemptDeduction(s110.get(1))
                .usSocialSecurityDeduction(s110.get(2))
                .build();
    }

    /**
     * The request's convention for the final return's listed lines left out (the class's Javadoc): each claimed in
     * full, the deceased's own on the final return, in order, but together never past what one return's total leaves
     * after the lines given and the tuition the final return claims; each, but line 33200, at most one return's. The
     * tuition counted is what the final return claims beside the lines so filled; where it then claims more, the lines
     * are filled again beside the tuition it claims with none of them (the convention's words).
     */
    private static List<BigDecimal> finalFill(
            PersonalTaxCase fin,
            PersonalTaxCase one,
            PersonalTaxCase.SeparateReturnClaims given,
            BigDecimal extra,
            List<@Nullable BigDecimal> lines,
            java.util.function.Function<PersonalTaxCase, BigDecimal> tuition,
            java.util.function.Function<PersonalTaxCase, List<BigDecimal>> entitlements,
            java.util.function.BiFunction<
                            PersonalTaxCase.SeparateReturnClaims,
                            List<BigDecimal>,
                            PersonalTaxCase.SeparateReturnClaims>
                    claiming) {
        boolean anyNull = false;
        for (var g : lines) {
            if (g == null) {
                anyNull = true;
                break;
            }
        }
        if (!anyNull) {
            return lines.stream().map(Objects::requireNonNull).toList();
        }
        List<BigDecimal> entitled = entitlements.apply(fin);
        List<BigDecimal> oneReturn = entitlements.apply(one);
        BigDecimal oneTuition = tuition.apply(one).add(extra);
        var nils = new java.util.ArrayList<BigDecimal>(lines.size());
        var full = new java.util.ArrayList<BigDecimal>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal g = lines.get(i);
            nils.add(g == null ? BigDecimal.ZERO : g);
            full.add(g == null ? entitled.get(i) : g);
        }
        java.util.function.Function<List<BigDecimal>, BigDecimal> tuitionBeside = filled -> tuition.apply(
                fin.toBuilder().finalReturnClaims(claiming.apply(given, filled)).build());
        BigDecimal counted = tuitionBeside.apply(full);
        List<BigDecimal> filled = fill(lines, oneTuition.subtract(counted), entitled, oneReturn, zeros(lines.size()));
        BigDecimal total =
                oneReturn.stream().reduce(BigDecimal.ZERO, BigDecimal::add).add(oneTuition);
        BigDecimal filledTotal =
                filled.stream().reduce(BigDecimal.ZERO, BigDecimal::add).add(tuitionBeside.apply(filled));
        if (filledTotal.compareTo(total) > 0) {
            filled = fill(
                    lines, oneTuition.subtract(tuitionBeside.apply(nils)), entitled, oneReturn, zeros(lines.size()));
        }
        return filled;
    }

    /**
     * What s. 118.93's one total holds beside the listed lines one return could claim, less the separate return's
     * claims given, for the final return's lines left out (the request's convention): the gifts' part, the final
     * return's gifts counted as given (to its limit) or, left out, at the most it can claim (the deceased's gifts to
     * its net income), the separate return's as given (within what the final return leaves of the available gifts and
     * to its limit) or, left out, at none.
     */
    private static BigDecimal finalExtra(boolean federal, PersonalTaxCase c, PersonalTaxCase fin) {
        BigDecimal limit = FederalTaxModel.giftsLimit(fin);
        BigDecimal available = PersonalTaxModel.totalAvailableGifts(c);
        BigDecimal explicit = FederalTaxModel.explicitGiftsClaim(c);
        BigDecimal finalGifts = (explicit != null ? explicit : available).min(limit);
        var rc = c.rightsOrThingsClaims();
        BigDecimal separateGifts = rc != null && rc.giftsClaimed() != null
                ? rc.giftsClaimed()
                        .min(available.subtract(finalGifts).max(BigDecimal.ZERO))
                        .min(limit)
                : BigDecimal.ZERO;
        return room(federal, c, fin, finalGifts, separateGifts).subtract(separateGiven(federal, rc));
    }

    private static List<BigDecimal> zeros(int size) {
        return java.util.Collections.nCopies(size, BigDecimal.ZERO);
    }

    private static List<@Nullable BigDecimal> federalGiven(PersonalTaxCase.SeparateReturnClaims g) {
        return java.util.Arrays.<@Nullable BigDecimal>asList(
                g.allowableMedicalExpenses(),
                g.disabilityAmount(),
                g.disabilityAmountTransferredFromDependant(),
                g.canadaEmploymentAmount(),
                g.pensionAmount(),
                g.cppEiAmounts(),
                g.adoptionExpenses(),
                g.homeBuyersAmount());
    }

    /** The separate return's federal lines given, those left out nil. */
    private static List<BigDecimal> givenOrNil(PersonalTaxCase.@Nullable SeparateReturnClaims rc) {
        var out = new java.util.ArrayList<BigDecimal>();
        if (rc == null) {
            return zeros(8);
        }
        for (BigDecimal g : federalGiven(rc)) {
            out.add(orNil(g));
        }
        return out;
    }

    private static List<@Nullable BigDecimal> ontarioGiven(PersonalTaxCase.SeparateReturnClaims g) {
        return java.util.Arrays.<@Nullable BigDecimal>asList(
                g.ontarioMedicalExpenses(),
                g.ontarioDisabilityAmount(),
                g.ontarioDependantDisabilityAmount(),
                g.ontarioPensionAmount(),
                g.ontarioCppEiAmounts(),
                g.ontarioAdoptionExpenses());
    }

    private static PersonalTaxCase.SeparateReturnClaims withFederal(
            PersonalTaxCase.SeparateReturnClaims g, List<BigDecimal> f) {
        return g.toBuilder()
                .allowableMedicalExpenses(f.get(MEDICAL))
                .disabilityAmount(f.get(DISABILITY))
                .disabilityAmountTransferredFromDependant(f.get(DEPENDANT_DISABILITY))
                .canadaEmploymentAmount(f.get(EMPLOYMENT))
                .pensionAmount(f.get(PENSION))
                .cppEiAmounts(f.get(CPP_EI))
                .adoptionExpenses(f.get(ADOPTION))
                .homeBuyersAmount(f.get(HOME_BUYERS))
                .build();
    }

    private static PersonalTaxCase.SeparateReturnClaims withOntario(
            PersonalTaxCase.SeparateReturnClaims g, List<BigDecimal> o) {
        return g.toBuilder()
                .ontarioMedicalExpenses(o.get(ON_MEDICAL))
                .ontarioDisabilityAmount(o.get(ON_DISABILITY))
                .ontarioDependantDisabilityAmount(o.get(ON_DEPENDANT_DISABILITY))
                .ontarioPensionAmount(o.get(ON_PENSION))
                .ontarioCppEiAmounts(o.get(ON_CPP_EI))
                .ontarioAdoptionExpenses(o.get(ON_ADOPTION))
                .build();
    }

    /** The taxpayer's year as the final return has it: the salary owed at death on the separate return. */
    private static PersonalTaxCase taxpayer(PersonalTaxCase c) {
        return c.toBuilder().employmentOwedAtDeath(BigDecimal.ZERO).build();
    }

    /** s. 118(1)(c): C.01 on the taxpayer's income as the final return has it (s. 70(2)(c)). */
    private static BigDecimal basicPersonalAmount(PersonalTaxCase c) {
        return FederalTaxModel.basicPersonalAmount(c, PersonalTaxModel.incomeWithoutSplitDeduction(taxpayer(c)));
    }

    /**
     * The return s. 118.93 measures against, "if no separate returns were filed": the rights or things on the final
     * return, its s. 20(12) deduction the final return's claim.
     */
    static PersonalTaxCase oneReturn(PersonalTaxCase c) {
        return PersonalTaxModel.onFinalReturn(c);
    }

    /** s. 118.93's federal lines, in the order the request's convention fills them. */
    private static final int MEDICAL = 0;

    private static final int DISABILITY = 1;
    private static final int DEPENDANT_DISABILITY = 2;
    private static final int EMPLOYMENT = 3;
    private static final int PENSION = 4;
    private static final int CPP_EI = 5;
    private static final int ADOPTION = 6;
    private static final int HOME_BUYERS = 7;

    /** Ontario's counterparts (Taxation Act, 2007 s. 8 para. 11), in their order. */
    private static final int ON_MEDICAL = 0;

    private static final int ON_DISABILITY = 1;
    private static final int ON_DEPENDANT_DISABILITY = 2;
    private static final int ON_PENSION = 3;
    private static final int ON_CPP_EI = 4;
    private static final int ON_ADOPTION = 5;

    /**
     * The separate return's federal claims of s. 118.93's listed lines (but tuition and gifts): each the case's, else
     * the request's convention (the class's Javadoc). The deceased's entitlement is the final return's (s. 70(2)(c)).
     */
    static List<BigDecimal> federalClaims(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        var rc = c.rightsOrThingsClaims();
        PersonalTaxCase one = oneReturn(c);
        var given = rc == null ? java.util.Collections.<@Nullable BigDecimal>nCopies(8, null) : federalGiven(rc);
        // The tuition lines are listed too (ss. 118.5, 118.61, 118.9): one return's total takes them as one return
        // would claim them, less the final return's claim and the separate return's given (nil left out).
        BigDecimal tuition = federalTuition(one)
                .subtract(federalTuition(finalReturn))
                .subtract(
                        rc == null
                                ? BigDecimal.ZERO
                                : orNil(rc.tuitionAmount()).add(orNil(rc.tuitionTransferredFromChild())));
        return fill(
                given,
                tuition.add(room(
                        true,
                        c,
                        finalReturn,
                        FederalTaxModel.giftsClaimed(finalReturn),
                        separateGifts(c, finalReturn))),
                federalEntitled(finalReturn),
                federalEntitled(one),
                List.of(
                        FederalTaxModel.claimedMedical(finalReturn),
                        FederalTaxModel.claimedDisability(finalReturn),
                        FederalTaxModel.claimedDependantDisability(finalReturn),
                        FederalTaxModel.claimedEmployment(finalReturn),
                        FederalTaxModel.claimedPension(finalReturn),
                        FederalTaxModel.claimedCppEi(finalReturn),
                        FederalTaxModel.claimedAdoption(finalReturn),
                        FederalTaxModel.claimedHomeBuyers(finalReturn)));
    }

    /** Each federal listed line's entitlement on {@code r}'s facts and income. */
    private static List<BigDecimal> federalEntitled(PersonalTaxCase r) {
        return List.of(
                FederalTaxModel.medicalExpenseAmount(r),
                FederalTaxModel.disabilityAmount(r),
                federalDependantDisability(r),
                FederalTaxModel.employmentEntitled(r),
                FederalTaxModel.pensionEntitled(r),
                FederalTaxModel.cppEiEntitled(r),
                FederalTaxModel.adoptionAmount(r),
                FederalTaxModel.homeBuyersAmount(r));
    }

    /** Ontario's the same. */
    static List<BigDecimal> ontarioClaims(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        var rc = c.rightsOrThingsClaims();
        PersonalTaxCase one = oneReturn(c);
        var given = rc == null ? java.util.Collections.<@Nullable BigDecimal>nCopies(6, null) : ontarioGiven(rc);
        BigDecimal tuition = ontarioTuition(one)
                .subtract(ontarioTuition(finalReturn))
                .subtract(rc == null ? BigDecimal.ZERO : orNil(rc.ontarioTuitionAmount()));
        return fill(
                given,
                tuition.add(room(
                        false,
                        c,
                        finalReturn,
                        FederalTaxModel.giftsClaimed(finalReturn),
                        separateGifts(c, finalReturn))),
                ontarioEntitled(finalReturn),
                ontarioEntitled(one),
                List.of(
                        OntarioTaxModel.claimedMedical(finalReturn),
                        OntarioTaxModel.claimedDisability(finalReturn),
                        OntarioTaxModel.claimedDependantDisability(finalReturn),
                        OntarioTaxModel.claimedPension(finalReturn),
                        OntarioTaxModel.claimedCppEi(finalReturn),
                        OntarioTaxModel.claimedAdoption(finalReturn)));
    }

    /**
     * s. 118.93's one total, the request's convention (finalReturnClaims, rightsOrThingsReturn.claims): one return's
     * listed amounts and gifts credit, the gifts' part as amounts at the lowest rate: one return's gifts credit (all
     * the gifts available within its limit) less the credits of {@code finalGifts} and {@code separateGifts} (each s.
     * 118.1(3)'s formula unrounded, D on the final return's taxable income), divided by the lowest rate and rounded
     * down. Federal, or Ontario's the same on its own credit (Taxation Act, 2007 s. 8 para. 11, s. 9(21)).
     */
    private static BigDecimal room(
            boolean federal, PersonalTaxCase c, PersonalTaxCase fin, BigDecimal finalGifts, BigDecimal separateGifts) {
        PersonalTaxCase one = oneReturn(c);
        BigDecimal credit = credit(federal, one, FederalTaxModel.totalGifts(one))
                .subtract(credit(federal, fin, finalGifts))
                .subtract(credit(federal, fin, separateGifts));
        return credit.divide(rate(federal, c), 2, java.math.RoundingMode.FLOOR);
    }

    private static BigDecimal rate(boolean federal, PersonalTaxCase c) {
        return federal ? FederalTaxModel.lowestRate(c) : OntarioTaxModel.lowestRate(c);
    }

    /** The gifts credit of {@code gifts} on return {@code r}, unrounded. */
    private static BigDecimal credit(boolean federal, PersonalTaxCase r, BigDecimal gifts) {
        return federal
                ? FederalTaxModel.exactDonationCredit(r, PersonalTaxModel.taxableIncome(r), gifts)
                : OntarioTaxModel.exactDonationCredit(gifts);
    }

    /** One return's listed amounts, its tuition among them. */
    private static BigDecimal oneListed(boolean federal, PersonalTaxCase one) {
        return federal
                ? sum(federalEntitled(one)).add(federalTuition(one))
                : sum(ontarioEntitled(one)).add(ontarioTuition(one));
    }

    /** The separate return's listed lines given, its tuition among them (none left out). */
    private static BigDecimal separateGiven(boolean federal, PersonalTaxCase.@Nullable SeparateReturnClaims rc) {
        if (rc == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = federal
                ? orNil(rc.tuitionAmount()).add(orNil(rc.tuitionTransferredFromChild()))
                : orNil(rc.ontarioTuitionAmount());
        for (BigDecimal g : federal ? federalGiven(rc) : ontarioGiven(rc)) {
            total = total.add(orNil(g));
        }
        return total;
    }

    /** The final return's listed lines as claimed, its tuition among them. */
    private static BigDecimal finalClaimed(boolean federal, PersonalTaxCase finalReturn) {
        return federal
                ? sum(List.of(
                                FederalTaxModel.claimedMedical(finalReturn),
                                FederalTaxModel.claimedDisability(finalReturn),
                                FederalTaxModel.claimedDependantDisability(finalReturn),
                                FederalTaxModel.claimedEmployment(finalReturn),
                                FederalTaxModel.claimedPension(finalReturn),
                                FederalTaxModel.claimedCppEi(finalReturn),
                                FederalTaxModel.claimedAdoption(finalReturn),
                                FederalTaxModel.claimedHomeBuyers(finalReturn)))
                        .add(federalTuition(finalReturn))
                : sum(List.of(
                                OntarioTaxModel.claimedMedical(finalReturn),
                                OntarioTaxModel.claimedDisability(finalReturn),
                                OntarioTaxModel.claimedDependantDisability(finalReturn),
                                OntarioTaxModel.claimedPension(finalReturn),
                                OntarioTaxModel.claimedCppEi(finalReturn),
                                OntarioTaxModel.claimedAdoption(finalReturn)))
                        .add(ontarioTuition(finalReturn));
    }

    /**
     * The separate return's gifts: as given, held to its limit (s. 118.1(1) "total gifts" (a)(ii), the taxpayer's
     * income as the final return has it); left out, {@link #separateGiftsLeftOut}.
     */
    private static BigDecimal separateGifts(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        var rc = c.rightsOrThingsClaims();
        if (rc != null && rc.giftsClaimed() != null) {
            return rc.giftsClaimed().min(FederalTaxModel.giftsLimit(finalReturn));
        }
        return separateGiftsLeftOut(c, finalReturn);
    }

    /**
     * The request's convention for the separate return's gifts left out, before its listed lines left out: the gifts
     * the final return's claim leaves, within the limit, held to what the one total then leaves after the final
     * return's claims and this return's lines given, federally and in Ontario each (the most whose unrounded credit
     * fits), and to what this return's federal tax, its lines left out not yet claimed, can use.
     */
    private static BigDecimal separateGiftsLeftOut(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        var limits = separateGiftsLimits(c, finalReturn);
        BigDecimal most = limits.left().min(limits.federal()).min(limits.ontario());
        if (most.signum() == 0) {
            return BigDecimal.ZERO;
        }
        var choice = resolveRotChoice(c);
        BigDecimal taxLeft = federal(c, finalReturn, BigDecimal.ZERO, choice.claimsFedA(), choice.fedBSlot(), true);
        return most.min(FederalTaxModel.giftsClaimed(finalReturn, most, taxLeft));
    }

    /**
     * The separate return's gifts left out, each bound: {@code left} what the final return's claim leaves within the
     * limit, {@code federal} and {@code ontario} the most of it whose credit what the one total leaves takes.
     */
    public record GiftsLimits(BigDecimal left, BigDecimal federal, BigDecimal ontario) {}

    /** {@link GiftsLimits} for {@code c}, its final return as {@link #finalReturn} works it. */
    public static GiftsLimits separateGiftsLimits(PersonalTaxCase c) {
        return separateGiftsLimits(c, finalReturn(c));
    }

    private static GiftsLimits separateGiftsLimits(PersonalTaxCase c, PersonalTaxCase finalReturn) {
        BigDecimal finalGifts = FederalTaxModel.giftsClaimed(finalReturn);
        BigDecimal left = PersonalTaxModel.totalAvailableGifts(c)
                .subtract(finalGifts)
                .max(BigDecimal.ZERO)
                .min(FederalTaxModel.giftsLimit(finalReturn));
        PersonalTaxCase one = oneReturn(c);
        var most = new BigDecimal[2];
        for (boolean federal : new boolean[] {true, false}) {
            BigDecimal r = rate(federal, c);
            BigDecimal cap = oneListed(federal, one)
                    .multiply(r)
                    .add(credit(federal, one, FederalTaxModel.totalGifts(one)))
                    .subtract(finalClaimed(federal, finalReturn)
                            .add(separateGiven(federal, c.rightsOrThingsClaims()))
                            .multiply(r))
                    .subtract(credit(federal, finalReturn, finalGifts));
            most[federal ? 0 : 1] = mostWithin(federal, finalReturn, left, cap);
        }
        return new GiftsLimits(left, most[0], most[1]);
    }

    /** The most of {@code all}, to the cent, whose unrounded credit on {@code fin} is within {@code cap}. */
    private static BigDecimal mostWithin(boolean federal, PersonalTaxCase fin, BigDecimal all, BigDecimal cap) {
        if (cap.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        if (credit(federal, fin, all).compareTo(cap) <= 0) {
            return all;
        }
        long low = 0;
        long high =
                all.setScale(2, java.math.RoundingMode.DOWN).movePointRight(2).longValueExact();
        while (low < high) {
            long mid = (low + high + 1) / 2;
            if (credit(federal, fin, BigDecimal.valueOf(mid, 2)).compareTo(cap) <= 0) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return BigDecimal.valueOf(low, 2);
    }

    private static List<BigDecimal> ontarioEntitled(PersonalTaxCase r) {
        return List.of(
                OntarioTaxModel.medicalExpenseAmount(r),
                OntarioTaxModel.disabilityAmount(r),
                ontarioDependantDisability(r),
                OntarioTaxModel.pensionEntitled(r),
                OntarioTaxModel.cppEiEntitled(r),
                OntarioTaxModel.adoptionAmount(r));
    }

    /**
     * The convention: the rest of one return's total ({@code oneReturn}'s entitlements, and {@code tuitionLeft}: what
     * one return's tuition lines leave beside both returns' claims of them) less the final return's claims and the
     * lines given, taken in order by each line left out, within the deceased's entitlement and, but the first (the
     * medical expenses), one return's.
     */
    private static List<BigDecimal> fill(
            List<@Nullable BigDecimal> given,
            BigDecimal tuitionLeft,
            List<BigDecimal> entitled,
            List<BigDecimal> oneReturn,
            List<BigDecimal> onFinal) {
        BigDecimal rest = sum(oneReturn).subtract(sum(onFinal)).add(tuitionLeft);
        for (BigDecimal g : given) {
            rest = g == null ? rest : rest.subtract(g);
        }
        var out = new java.util.ArrayList<BigDecimal>(given.size());
        for (int i = 0; i < given.size(); i++) {
            BigDecimal g = given.get(i);
            if (g != null) {
                out.add(g);
                continue;
            }
            BigDecimal within = i == 0 ? entitled.get(i) : entitled.get(i).min(oneReturn.get(i));
            BigDecimal claim = rest.max(BigDecimal.ZERO).min(within.max(BigDecimal.ZERO));
            rest = rest.subtract(claim);
            out.add(claim);
        }
        return out;
    }

    private static BigDecimal federalTuition(PersonalTaxCase r) {
        var fc = r.finalReturnClaims();
        if (fc != null && fc.tuitionAmount() != null) {
            return fc.tuitionAmount()
                    .setScale(2, RoundingMode.HALF_UP)
                    .add(FederalTaxModel.claimedTuitionFromChild(r).setScale(2, RoundingMode.HALF_UP));
        }
        if (r.tuitionCarriedForward().signum() == 0 && r.tuitionFees().signum() == 0) {
            return FederalTaxModel.claimedTuitionFromChild(r).setScale(2, RoundingMode.HALF_UP);
        }
        return tuitionLines(FederalTaxModel.lines(r), "T1.32300", "T1.32400");
    }

    private static BigDecimal ontarioTuition(PersonalTaxCase r) {
        var fc = r.finalReturnClaims();
        if (fc != null && fc.ontarioTuitionAmount() != null) {
            return fc.ontarioTuitionAmount().setScale(2, RoundingMode.HALF_UP);
        }
        if (r.ontarioTuitionCarriedForward().signum() == 0) {
            return BigDecimal.ZERO;
        }
        return tuitionLines(OntarioTaxModel.lines(r), "ON428.58560");
    }

    private static BigDecimal tuitionLines(Map<String, String> lines, String... names) {
        BigDecimal total = BigDecimal.ZERO;
        for (String name : names) {
            total = total.add(new BigDecimal(lines.getOrDefault(name, "0")));
        }
        return total;
    }

    private static BigDecimal orNil(@Nullable BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    private static BigDecimal sum(List<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal federalDisability(PersonalTaxCase c) {
        return FederalTaxModel.disabilityAmount(c).add(federalDependantDisability(c));
    }

    static BigDecimal federalDependantDisability(PersonalTaxCase c) {
        return FederalTaxModel.disabilityFromAllDependants(c);
    }

    static BigDecimal ontarioDisability(PersonalTaxCase c) {
        return OntarioTaxModel.disabilityAmount(c).add(ontarioDependantDisability(c));
    }

    static BigDecimal ontarioDependantDisability(PersonalTaxCase c) {
        return OntarioTaxModel.disabilityFromAllDependants(c);
    }

    /**
     * What the final return leaves the separate return of the amounts s. 118.93 caps across both (Taxation Act, 2007
     * s. 8 para. 11 for Ontario's): each listed line as the request's convention fills it with none of the separate
     * return's given, and the gifts the final return's claim leaves, within the separate return's limit (s. 118.1(1)
     * "total gifts" (a)(ii): the taxpayer's income, as the final return has it). The generators draw the separate
     * return's claims within it.
     */
    public static PersonalTaxCase.SeparateReturnClaims leftForSeparateReturn(PersonalTaxCase c) {
        PersonalTaxCase none = c.toBuilder().rightsOrThingsClaims(null).build();
        PersonalTaxCase finalReturn = filledFinalReturn(c);
        var fed = federalClaims(none, finalReturn);
        var on = ontarioClaims(none, finalReturn);
        var s110 = separateSection110(none, finalReturn);
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .allowableMedicalExpenses(fed.get(MEDICAL))
                .disabilityAmount(fed.get(DISABILITY))
                .disabilityAmountTransferredFromDependant(fed.get(DEPENDANT_DISABILITY))
                .canadaEmploymentAmount(fed.get(EMPLOYMENT))
                .pensionAmount(fed.get(PENSION))
                .cppEiAmounts(fed.get(CPP_EI))
                .adoptionExpenses(fed.get(ADOPTION))
                .homeBuyersAmount(fed.get(HOME_BUYERS))
                .giftsClaimed(PersonalTaxModel.totalAvailableGifts(c)
                        .subtract(FederalTaxModel.giftsClaimed(finalReturn))
                        .max(BigDecimal.ZERO)
                        .min(FederalTaxModel.giftsLimit(finalReturn)))
                .ontarioMedicalExpenses(on.get(ON_MEDICAL))
                .ontarioDisabilityAmount(on.get(ON_DISABILITY))
                .ontarioDependantDisabilityAmount(on.get(ON_DEPENDANT_DISABILITY))
                .ontarioPensionAmount(on.get(ON_PENSION))
                .ontarioCppEiAmounts(on.get(ON_CPP_EI))
                .ontarioAdoptionExpenses(on.get(ON_ADOPTION))
                .otherPaymentsDeduction(s110.get(0))
                .treatyExemptDeduction(s110.get(1))
                .usSocialSecurityDeduction(s110.get(2))
                .build();
    }

    private record RotFederalAmounts(
            BigDecimal basic,
            BigDecimal spouse,
            BigDecimal dependant,
            BigDecimal caregiverChild,
            BigDecimal adultCaregiver,
            BigDecimal adultTopUp,
            BigDecimal disability,
            BigDecimal dependantDisability,
            BigDecimal medical,
            BigDecimal age,
            BigDecimal employment,
            BigDecimal tuition,
            BigDecimal tuitionFromChild,
            BigDecimal homeBuyers,
            BigDecimal adoption,
            BigDecimal pension,
            BigDecimal cppEi) {

        BigDecimal totalAmounts() {
            return basic.add(spouse)
                    .add(dependant)
                    .add(caregiverChild)
                    .add(adultCaregiver)
                    .add(adultTopUp)
                    .add(disability)
                    .add(dependantDisability)
                    .add(medical)
                    .add(age)
                    .add(employment)
                    .add(tuition)
                    .add(tuitionFromChild)
                    .add(homeBuyers)
                    .add(adoption)
                    .add(pension)
                    .add(cppEi);
        }
    }

    private static RotFederalAmounts federalAmounts(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot) {
        return federalAmounts(c, finalReturn, claimsFedA, fedBSlot, false);
    }

    /** {@code givenOnly}: the listed lines left out not yet claimed (nil), the given ones as given. */
    private static RotFederalAmounts federalAmounts(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot,
            boolean givenOnly) {
        BigDecimal basic = basicPersonalAmount(c);
        BigDecimal spouse = spouseAmount(c, basic, claimsFedA);
        BigDecimal dependant =
                fedBSlot != null ? FederalTaxModel.eligibleDependantAmountForSlot(c, basic, fedBSlot) : BigDecimal.ZERO;
        BigDecimal caregiverChild = FederalTaxModel.caregiverAmountForChild(c);
        boolean overrideFed = hasAnyRotDependantClaimant(c, false) || rotClaimsSpouseAmount(c) != null;
        PersonalTaxCase rotAdultCtx = rotAdultContext(c, claimsFedA, fedBSlot, overrideFed);
        PersonalTaxCase secondRotParent = PersonalTaxModel.secondDependant(rotAdultCtx);
        BigDecimal adultCaregiver = adultCaregiverAmountOnRot(
                        rotAdultCtx, rotAdultCtx, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                .add(adultCaregiverAmountOnRot(secondRotParent, rotAdultCtx, PersonalTaxCase.ChildTarget.SECOND_ADULT));
        BigDecimal adultTopUp = adultTopUpOnRot(
                        rotAdultCtx, rotAdultCtx, PersonalTaxCase.ChildTarget.FIRST_ADULT, basic)
                .add(adultTopUpOnRot(secondRotParent, rotAdultCtx, PersonalTaxCase.ChildTarget.SECOND_ADULT, basic));
        var rc = c.rightsOrThingsClaims();
        List<BigDecimal> claims = givenOnly ? givenOrNil(rc) : federalClaims(c, finalReturn);
        BigDecimal tuition = rc != null && rc.tuitionAmount() != null ? rc.tuitionAmount() : BigDecimal.ZERO;
        BigDecimal tuitionFromChild = rc != null && rc.tuitionTransferredFromChild() != null
                ? rc.tuitionTransferredFromChild()
                : BigDecimal.ZERO;
        return new RotFederalAmounts(
                basic,
                spouse,
                dependant,
                caregiverChild,
                adultCaregiver,
                adultTopUp,
                claims.get(DISABILITY),
                claims.get(DEPENDANT_DISABILITY),
                claims.get(MEDICAL),
                FederalTaxModel.ageAmount(c, c.age(), PersonalTaxModel.ageIncome(taxpayer(c))),
                claims.get(EMPLOYMENT),
                tuition,
                tuitionFromChild,
                claims.get(HOME_BUYERS),
                claims.get(ADOPTION),
                claims.get(PENSION),
                claims.get(CPP_EI));
    }

    private static BigDecimal adultCaregiverAmountOnRot(
            PersonalTaxCase p, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target) {
        return FederalTaxModel.adultBarredUnderFourC(p, rootCase, target)
                ? BigDecimal.ZERO
                : FederalTaxModel.caregiverAmountForAdult(p);
    }

    private static BigDecimal adultTopUpOnRot(
            PersonalTaxCase p, PersonalTaxCase rootCase, PersonalTaxCase.ChildTarget target, BigDecimal basic) {
        BigDecimal income = p.adultDependantIncome();
        if (income == null
                || !p.effectiveAdultInfirm()
                || !FederalTaxModel.entitledUnderBForParents(p, rootCase, target)) {
            return BigDecimal.ZERO;
        }
        return FederalTaxModel.caregiverAboveB(p, basic);
    }

    /**
     * Context case for separate return's adult s. 118(4)(a)/(c)/(d)/(e) and Ontario s. 9(6.1)/(7.1) evaluation. A
     * separate return claiming (a) has the final return's entitlements to (b) (s. 70(2)(c): the deductions "to which
     * the taxpayer was entitled"; its claim of (a) is another person's, s. 70(2)(a)), so an infirm adult that
     * entitlement bars from (d) there (s. 118(4)(c)) stays barred, with (e)'s excess, as on the final return.
     */
    private static PersonalTaxCase rotAdultContext(
            PersonalTaxCase c,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot,
            boolean overrideFedChoices) {
        if (!overrideFedChoices || claimsFedA) {
            return c;
        }
        PersonalTaxCase.@Nullable ChildTarget fedTarget =
                fedBSlot == null ? null : PersonalTaxModel.targetOfSlot(c, fedBSlot);
        var me = c.claimantSelf();
        return c.toBuilder()
                .claimsSpouseAmount(claimsFedA)
                .firstChildClaims(remapRotBClaim(
                        c.firstChildClaims(), claimsFedA, PersonalTaxCase.ChildTarget.FIRST_CHILD == fedTarget, me))
                .secondChildClaims(remapRotBClaim(
                        c.secondChildClaims(), claimsFedA, PersonalTaxCase.ChildTarget.SECOND_CHILD == fedTarget, me))
                .firstAdultClaims(remapRotBClaim(
                        c.firstAdultClaims(), claimsFedA, PersonalTaxCase.ChildTarget.FIRST_ADULT == fedTarget, me))
                .secondAdultClaims(remapRotBClaim(
                        c.secondAdultClaims(), claimsFedA, PersonalTaxCase.ChildTarget.SECOND_ADULT == fedTarget, me))
                .build();
    }

    private static PersonalTaxCase.@Nullable DependantClaims remapRotBClaim(
            PersonalTaxCase.@Nullable DependantClaims claims,
            boolean claimsFedA,
            boolean isChosenBTarget,
            PersonalTaxCase.Claimant me) {
        if (claims == null && !isChosenBTarget) {
            return null;
        }
        var builder = claims != null ? claims.toBuilder() : PersonalTaxCase.DependantClaims.builder();
        if (claims != null && claims.eligibleDependantClaimant() == PersonalTaxCase.Claimant.ELSEWHERE) {
            return claims;
        }
        if (claimsFedA || !isChosenBTarget) {
            return builder.eligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                    .build();
        }
        return builder.eligibleDependantClaimant(me).build();
    }

    private static BigDecimal federal(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            BigDecimal gifts,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot) {
        return federal(c, finalReturn, gifts, claimsFedA, fedBSlot, false);
    }

    private static BigDecimal federal(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            BigDecimal gifts,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot,
            boolean givenOnly) {
        BigDecimal owed = c.employmentOwedAtDeath();
        BigDecimal taxable =
                owed.subtract(separateSection110Total(c, finalReturn)).max(BigDecimal.ZERO);
        var amts = federalAmounts(c, finalReturn, claimsFedA, fedBSlot, givenOnly);
        BigDecimal credits = line(amts.totalAmounts().multiply(FederalTaxModel.lowestRate(c)));
        BigDecimal giftCredit = FederalTaxModel.donationCredit(finalReturn, gifts);
        BigDecimal topUp = line(FederalTaxModel.topUp(c, credits, giftCredit));
        return FederalTaxModel.onTheChart(c, taxable)
                .subtract(credits)
                .subtract(topUp)
                .subtract(giftCredit)
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 118(1)(a)(ii), C.01 this return's basic personal amount (s. 70(2)(a), (b): its only income the rights or
     * things), on the claim; (e)'s top-up on the entitlement to (a) (s. 70(2)(c) "was entitled to"), claimed or not,
     * as on the final return.
     */
    private static BigDecimal spouseAmount(PersonalTaxCase c, BigDecimal basic, boolean claimsFedA) {
        if (!PersonalTaxModel.supportsSpouse(c)) {
            return BigDecimal.ZERO;
        }
        BigDecimal spouse = FederalTaxModel.spouseAmount(c, basic, FederalTaxModel.spouseIncome(c), c.spouseInfirm());
        return (claimsFedA ? spouse : BigDecimal.ZERO).add(FederalTaxModel.caregiverTopUpForSpouse(c, spouse));
    }

    /**
     * s. 9(3) or (4) (OntarioTaxModel.spouseOrDependant), on explicit separate-return provincial elections or the
     * entitlements s. 70(2)(c) gives this return (following the final return's non-claim of (a)).
     */
    private static OntarioTaxModel.Choice ontarioSpouseOrDependant(PersonalTaxCase c) {
        Boolean rotProvSpouse = rotClaimsProvincialSpouseAmount(c);
        boolean hasExplicitRotProvDep = hasAnyRotDependantClaimant(c, true);
        if (rotProvSpouse != null || hasExplicitRotProvDep) {
            var explicitSlot = PersonalTaxModel.rightsOrThingsEligibleDependantSlot(c, true);
            if (explicitSlot != null) {
                return new OntarioTaxModel.Choice(
                        BigDecimal.ZERO,
                        OntarioTaxModel.eligibleDependantAmountForSlot(c, explicitSlot),
                        explicitSlot.index());
            }
            if (Boolean.TRUE.equals(rotProvSpouse)) {
                return new OntarioTaxModel.Choice(
                        PersonalTaxModel.supportsSpouse(c) ? OntarioTaxModel.spouseAmount(c) : BigDecimal.ZERO,
                        BigDecimal.ZERO);
            }
            if (Boolean.FALSE.equals(rotProvSpouse) || !PersonalTaxModel.supportsSpouse(c)) {
                return new OntarioTaxModel.Choice(BigDecimal.ZERO, BigDecimal.ZERO);
            }
            return new OntarioTaxModel.Choice(OntarioTaxModel.spouseAmount(c), BigDecimal.ZERO);
        }
        if (PersonalTaxModel.supportsSpouse(c)
                || !PersonalTaxModel.dependantSlots(c).isEmpty()) {
            throw PersonalTaxModel.open("rightsOrThingsReturn.claimsProvincialSpouseAmount");
        }
        return new OntarioTaxModel.Choice(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private record RotOntarioAmounts(
            BigDecimal basic,
            OntarioTaxModel.Choice choice,
            BigDecimal adultCaregiver,
            BigDecimal disability,
            BigDecimal dependantDisability,
            BigDecimal medical,
            BigDecimal age,
            BigDecimal tuition,
            BigDecimal adoption,
            BigDecimal pension,
            BigDecimal cppEi) {

        BigDecimal totalAmounts() {
            return basic.add(choice.spouse())
                    .add(choice.dependant())
                    .add(adultCaregiver)
                    .add(disability)
                    .add(dependantDisability)
                    .add(medical)
                    .add(age)
                    .add(tuition)
                    .add(adoption)
                    .add(pension)
                    .add(cppEi);
        }
    }

    private static RotOntarioAmounts ontarioAmounts(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot) {
        var choice = ontarioSpouseOrDependant(c);
        var rc = c.rightsOrThingsClaims();
        var claims = ontarioClaims(c, finalReturn);
        BigDecimal tuition =
                rc != null && rc.ontarioTuitionAmount() != null ? rc.ontarioTuitionAmount() : BigDecimal.ZERO;
        boolean overrideFed = hasAnyRotDependantClaimant(c, false) || rotClaimsSpouseAmount(c) != null;
        PersonalTaxCase rotAdultCtx = rotAdultContext(c, claimsFedA, fedBSlot, overrideFed);
        return new RotOntarioAmounts(
                OntarioTaxModel.basicPersonalAmount(c),
                choice,
                OntarioTaxModel.adultCaregiverAmounts(rotAdultCtx),
                claims.get(ON_DISABILITY),
                claims.get(ON_DEPENDANT_DISABILITY),
                claims.get(ON_MEDICAL),
                OntarioTaxModel.ageAmount(c, c.age(), PersonalTaxModel.ageIncome(taxpayer(c))),
                tuition,
                claims.get(ON_ADOPTION),
                claims.get(ON_PENSION),
                claims.get(ON_CPP_EI));
    }

    /** s. 9(21) on the gifts used federally here; para. 11's cap holds, each return's first $200 at the lower rate. */
    private static BigDecimal ontario(
            PersonalTaxCase c,
            PersonalTaxCase finalReturn,
            BigDecimal gifts,
            boolean claimsFedA,
            PersonalTaxModel.@Nullable DependantSlot fedBSlot) {
        BigDecimal owed = c.employmentOwedAtDeath();
        BigDecimal taxable =
                owed.subtract(separateSection110Total(c, finalReturn)).max(BigDecimal.ZERO);
        var amts = ontarioAmounts(c, finalReturn, claimsFedA, fedBSlot);
        BigDecimal basic = OntarioTaxModel.onTheChart(c, taxable)
                .subtract(line(amts.totalAmounts().multiply(OntarioTaxModel.lowestRate(c))))
                .subtract(OntarioTaxModel.donationCredit(gifts))
                .max(BigDecimal.ZERO);
        BigDecimal before = basic.add(OntarioTaxModel.surtax(c, basic));
        BigDecimal reduction = OntarioTaxModel.basicReduction(c)
                .multiply(BigDecimal.TWO)
                .subtract(before)
                .max(BigDecimal.ZERO)
                .min(before);
        BigDecimal after = before.subtract(reduction);
        // s. 21.1(4): the employment income and both adjusted incomes this return's own (s. 70(2)(b): "that other
        // person's only income"), never the final return's. ITA s. 122.6's adjusted income adds the income of the
        // "cohabiting spouse or common-law partner ... at the end of the year", and one who died in the year has none
        // then, whatever the day (a marriage ends with the death; s. 122.7(12)(c) deems the relation for the workers
        // benefit alone): as on the final return, no spouse's income.
        BigDecimal lift = OntarioTaxModel.lift(owed, owed, owed).min(after);
        return after.subtract(lift);
    }

    /** Separate-return refusals for a single person. */
    static List<String> refusals(PersonalTaxCase c) {
        return householdSeparateReturnRefusals(c, c, null, BigDecimal.ZERO, -1, null);
    }

    /**
     * Separate-return refusals for {@code c} (either standalone {@code personIndex < 0} or person {@code personIndex}
     * in a couple), accounting for any shared-pool gifts claimed by {@code spouse} on {@code oneReturn(c)}'s
     * counterfactual.
     *
     * @param asWorked {@code c} with the gifts as its returns are worked (in a couple, the pool less the spouse's draw):
     *     the separate return's lines left out take the gifts' credit room on these (the request's convention)
     * @param finalGiftsClaimed in a couple, the gifts the final return claims as the returns are worked, beside the
     *     spouse's draw on the pool ({@code c} carries the whole pool, merged, for the one-return counterfactual):
     *     s. 118.93 counts "deductions claimed"; none, the final return's claim worked from {@code c}
     */
    static List<String> householdSeparateReturnRefusals(
            PersonalTaxCase c,
            PersonalTaxCase asWorked,
            @Nullable PersonalTaxCase spouse,
            BigDecimal spousePoolDraw,
            int personIndex,
            @Nullable BigDecimal finalGiftsClaimed) {
        var refused = new LinkedHashSet<String>();
        String prefix = personIndex >= 0 ? "people[" + personIndex + "]." : "";
        boolean canElect = c.finalReturn()
                && c.employmentOwedAtDeath().signum() > 0
                && !Boolean.FALSE.equals(c.electsRightsOrThings());
        if (!canElect) {
            if (c.rightsOrThingsClaims() != null
                    || Boolean.TRUE.equals(c.electsRightsOrThings())
                    || c.rightsOrThingsClaimsSpouseAmount() != null
                    || c.rightsOrThingsClaimsProvincialSpouseAmount() != null) {
                refused.add(prefix + "rightsOrThingsReturn");
            }
            if (c.finalReturnClaims() != null) {
                refused.add(prefix + "finalReturnClaims");
            }
            return List.copyOf(refused);
        }
        Boolean rotSpouse = rotClaimsSpouseAmount(c);
        if (Boolean.TRUE.equals(rotSpouse) && !PersonalTaxModel.supportsSpouse(c)) {
            refused.add(prefix + "rightsOrThingsReturn.claimsSpouseAmount");
        }
        Boolean rotProvSpouse = rotClaimsProvincialSpouseAmount(c);
        if (Boolean.TRUE.equals(rotProvSpouse) && !PersonalTaxModel.supportsSpouse(c)) {
            refused.add(prefix + "rightsOrThingsReturn.claimsProvincialSpouseAmount");
        }
        PersonalTaxCase finalRet = finalReturn(c);
        // Single-return gift pool overflow for separate return (couple pool overflow handled by
        // CoupleCase.giftsRefusals)
        var fc = c.finalReturnClaims();
        var rc = c.rightsOrThingsClaims();
        if (personIndex < 0 && spouse == null && rc != null && rc.giftsClaimed() != null) {
            BigDecimal avail = PersonalTaxModel.totalAvailableGifts(c);
            BigDecimal fg = FederalTaxModel.explicitGiftsClaim(c);
            // A claim past line 9's limit is claimed to it (s. 118.1(3) "there may be deducted").
            BigDecimal finalUsed =
                    fg != null ? fg.min(FederalTaxModel.giftsLimit(finalRet)) : FederalTaxModel.giftsClaimed(finalRet);
            if (rc.giftsClaimed().compareTo(avail) > 0
                    || finalUsed.add(rc.giftsClaimed()).compareTo(avail) > 0) {
                refused.add(prefix + "rightsOrThingsReturn.claims.giftsClaimed");
            }
        }
        // s. 118.1(1) "total gifts" (a)(ii), by s. 70(2)(c) the taxpayer's: in the year of death the income as the
        // final
        // return has it; a claim past it is past the entitlement, which the request refuses.
        if (rc != null
                && rc.giftsClaimed() != null
                && rc.giftsClaimed().compareTo(FederalTaxModel.giftsLimit(finalRet)) > 0) {
            refused.add(prefix + "rightsOrThingsReturn.claims.giftsClaimed");
        }
        if (fc == null && rc == null) {
            return List.copyOf(refused);
        }
        // Each line within its entitlement, whatever the gifts: s. 118.93 reads the claims as the request gives them; a
        // refused one is read as not given in R1 (NotGiven), not here.
        if (fc != null) {
            checkFinalReturnLineEntitlements(finalRet, finalRet, fc, prefix, refused);
        }
        if (rc != null) {
            checkSeparateReturnLineEntitlements(finalRet, rc, prefix, refused);
        }
        // A claim refused on its own field (the gifts past their limit or the pool) is refused there before any total.
        if (refused.contains(prefix + "rightsOrThingsReturn.claims.giftsClaimed")) {
            return List.copyOf(refused);
        }
        // s. 118.93's one total and Taxation Act, 2007 s. 8 para. 11's (the request's convention): the claims given
        // alone, the final return's tuition beside them, held to it; the gifts claims given at what they deduct.
        PersonalTaxCase finalAsWorked = finalReturn(asWorked);
        PersonalTaxCase one = oneReturn(asWorked);
        BigDecimal limit = FederalTaxModel.giftsLimit(finalRet);
        BigDecimal explicit = FederalTaxModel.explicitGiftsClaim(c);
        BigDecimal finalGifts = explicit == null
                ? BigDecimal.ZERO
                : finalGiftsClaimed != null ? finalGiftsClaimed : explicit.min(limit);
        BigDecimal separateGifts =
                rc != null && rc.giftsClaimed() != null ? rc.giftsClaimed().min(limit) : BigDecimal.ZERO;
        for (boolean federal : new boolean[] {true, false}) {
            BigDecimal r = rate(federal, c);
            BigDecimal finalLines = federal ? federalTuition(finalAsWorked) : ontarioTuition(finalAsWorked);
            if (fc != null) {
                for (BigDecimal g : federal ? federalGiven(fc) : ontarioGiven(fc)) {
                    finalLines = finalLines.add(orNil(g));
                }
            }
            BigDecimal given = finalLines
                    .add(separateGiven(federal, rc))
                    .multiply(r)
                    .add(credit(federal, finalAsWorked, finalGifts))
                    .add(credit(federal, finalAsWorked, separateGifts));
            BigDecimal total =
                    oneListed(federal, one).multiply(r).add(credit(federal, one, FederalTaxModel.totalGifts(one)));
            if (given.subtract(total).compareTo(PersonalTaxModel.TIE) > 0) {
                refused.add(prefix + "rightsOrThingsReturn.claims");
            }
        }
        // ITA s. 114.2: combined s. 110 deductions across both returns may not exceed one return's total.
        BigDecimal finalS110 = PersonalTaxModel.section110Deductions(finalAsWorked);
        BigDecimal sepS110 = separateSection110Total(asWorked, finalAsWorked);
        BigDecimal maxS110 = PersonalTaxModel.section110Deductions(
                one.toBuilder().finalReturnClaims(null).build());
        if (finalS110.add(sepS110).compareTo(maxS110) > 0) {
            refused.add(prefix + "rightsOrThingsReturn.claims");
        }
        return List.copyOf(refused);
    }

    private static void checkFinalReturnLineEntitlements(
            PersonalTaxCase finalRet,
            PersonalTaxCase finalRetForTuition,
            PersonalTaxCase.SeparateReturnClaims fc,
            String prefix,
            Set<String> refused) {
        if (exceeds(fc.disabilityAmount(), FederalTaxModel.disabilityAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.disabilityAmount");
        }
        if (exceeds(fc.disabilityAmountTransferredFromDependant(), federalDependantDisability(finalRet))) {
            refused.add(prefix + "finalReturnClaims.disabilityAmountTransferredFromDependant");
        }
        if (exceeds(fc.allowableMedicalExpenses(), FederalTaxModel.medicalExpenseAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.allowableMedicalExpenses");
        }
        if (exceeds(fc.canadaEmploymentAmount(), FederalTaxModel.employmentEntitled(finalRet))) {
            refused.add(prefix + "finalReturnClaims.canadaEmploymentAmount");
        }
        if (exceeds(
                fc.tuitionTransferredFromChild(),
                finalRet.tuitionFromChild().min(FederalTaxModel.tuitionTransferMax(finalRet)))) {
            refused.add(prefix + "finalReturnClaims.tuitionTransferredFromChild");
        }
        if (exceeds(fc.homeBuyersAmount(), FederalTaxModel.homeBuyersAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.homeBuyersAmount");
        }
        if (exceeds(fc.adoptionExpenses(), FederalTaxModel.adoptionAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.adoptionExpenses");
        }
        if (exceeds(fc.pensionAmount(), FederalTaxModel.pensionEntitled(finalRet))) {
            refused.add(prefix + "finalReturnClaims.pensionAmount");
        }
        if (exceeds(fc.cppEiAmounts(), FederalTaxModel.cppEiEntitled(finalRet))) {
            refused.add(prefix + "finalReturnClaims.cppEiAmounts");
        }
        if (fc.tuitionAmount() != null) {
            BigDecimal maxTuition = maxFederalTuitionOnFinal(finalRetForTuition);
            if (exceeds(fc.tuitionAmount(), maxTuition)) {
                refused.add(prefix + "finalReturnClaims.tuitionAmount");
            }
        }
        if (exceeds(fc.ontarioDisabilityAmount(), OntarioTaxModel.disabilityAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.provincialDisabilityAmount");
        }
        if (exceeds(fc.ontarioDependantDisabilityAmount(), ontarioDependantDisability(finalRet))) {
            refused.add(prefix + "finalReturnClaims.provincialDisabilityAmountTransferredFromDependant");
        }
        if (exceeds(fc.ontarioMedicalExpenses(), OntarioTaxModel.medicalExpenseAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.provincialAllowableMedicalExpenses");
        }
        if (exceeds(fc.ontarioAdoptionExpenses(), OntarioTaxModel.adoptionAmount(finalRet))) {
            refused.add(prefix + "finalReturnClaims.provincialAdoptionExpenses");
        }
        if (exceeds(fc.ontarioPensionAmount(), OntarioTaxModel.pensionEntitled(finalRet))) {
            refused.add(prefix + "finalReturnClaims.provincialPensionAmount");
        }
        if (exceeds(fc.ontarioCppEiAmounts(), OntarioTaxModel.cppEiEntitled(finalRet))) {
            refused.add(prefix + "finalReturnClaims.provincialCppEiAmounts");
        }
        if (fc.ontarioTuitionAmount() != null) {
            BigDecimal maxOnTuition = maxOntarioTuitionOnFinal(finalRetForTuition);
            if (exceeds(fc.ontarioTuitionAmount(), maxOnTuition)) {
                refused.add(prefix + "finalReturnClaims.provincialTuitionAmount");
            }
        }
        PersonalTaxCase uncappedFinal =
                finalRet.toBuilder().finalReturnClaims(null).build();
        if (exceeds(fc.otherPaymentsDeduction(), PersonalTaxModel.otherPaymentsDeduction(uncappedFinal))) {
            refused.add(prefix + "finalReturnClaims.otherPaymentsDeduction");
        }
        if (exceeds(fc.treatyExemptDeduction(), PersonalTaxModel.treatyExemptDeduction(uncappedFinal))) {
            refused.add(prefix + "finalReturnClaims.treatyExemptDeduction");
        }
        if (exceeds(fc.usSocialSecurityDeduction(), PersonalTaxModel.usSocialSecurityDeduction(uncappedFinal))) {
            refused.add(prefix + "finalReturnClaims.usSocialSecurityDeduction");
        }
    }

    /**
     * Each separate-return line within the taxpayer's entitlement (s. 70(2)(c)), worked on the year as the final
     * return {@code finalRet} has it, its tuition room too (s. 118.61(2): the taxpayer's tax payable); s. 118.93's
     * total is held apart.
     */
    private static void checkSeparateReturnLineEntitlements(
            PersonalTaxCase finalRet, PersonalTaxCase.SeparateReturnClaims rc, String prefix, Set<String> refused) {
        String at = prefix + "rightsOrThingsReturn.claims.";
        var fed = federalEntitled(finalRet);
        if (exceeds(rc.allowableMedicalExpenses(), fed.get(MEDICAL))) {
            refused.add(at + "allowableMedicalExpenses");
        }
        if (exceeds(rc.disabilityAmount(), fed.get(DISABILITY))) {
            refused.add(at + "disabilityAmount");
        }
        if (exceeds(rc.disabilityAmountTransferredFromDependant(), fed.get(DEPENDANT_DISABILITY))) {
            refused.add(at + "disabilityAmountTransferredFromDependant");
        }
        if (exceeds(rc.canadaEmploymentAmount(), fed.get(EMPLOYMENT))) {
            refused.add(at + "canadaEmploymentAmount");
        }
        if (exceeds(rc.pensionAmount(), fed.get(PENSION))) {
            refused.add(at + "pensionAmount");
        }
        if (exceeds(rc.cppEiAmounts(), fed.get(CPP_EI))) {
            refused.add(at + "cppEiAmounts");
        }
        if (exceeds(rc.adoptionExpenses(), fed.get(ADOPTION))) {
            refused.add(at + "adoptionExpenses");
        }
        if (exceeds(rc.homeBuyersAmount(), fed.get(HOME_BUYERS))) {
            refused.add(at + "homeBuyersAmount");
        }
        if (exceeds(
                rc.tuitionTransferredFromChild(),
                finalRet.tuitionFromChild().min(FederalTaxModel.tuitionTransferMax(finalRet)))) {
            refused.add(at + "tuitionTransferredFromChild");
        }
        if (rc.tuitionAmount() != null && exceeds(rc.tuitionAmount(), maxFederalTuitionOnFinal(finalRet))) {
            refused.add(at + "tuitionAmount");
        }
        var on = ontarioEntitled(finalRet);
        if (exceeds(rc.ontarioMedicalExpenses(), on.get(ON_MEDICAL))) {
            refused.add(at + "provincialAllowableMedicalExpenses");
        }
        if (exceeds(rc.ontarioDisabilityAmount(), on.get(ON_DISABILITY))) {
            refused.add(at + "provincialDisabilityAmount");
        }
        if (exceeds(rc.ontarioDependantDisabilityAmount(), on.get(ON_DEPENDANT_DISABILITY))) {
            refused.add(at + "provincialDisabilityAmountTransferredFromDependant");
        }
        if (exceeds(rc.ontarioPensionAmount(), on.get(ON_PENSION))) {
            refused.add(at + "provincialPensionAmount");
        }
        PersonalTaxCase uncappedFinal =
                finalRet.toBuilder().finalReturnClaims(null).build();
        if (exceeds(rc.otherPaymentsDeduction(), PersonalTaxModel.otherPaymentsDeduction(uncappedFinal))) {
            refused.add(at + "otherPaymentsDeduction");
        }
        if (exceeds(rc.treatyExemptDeduction(), PersonalTaxModel.treatyExemptDeduction(uncappedFinal))) {
            refused.add(at + "treatyExemptDeduction");
        }
        if (exceeds(rc.usSocialSecurityDeduction(), PersonalTaxModel.usSocialSecurityDeduction(uncappedFinal))) {
            refused.add(at + "usSocialSecurityDeduction");
        }
        if (exceeds(rc.ontarioCppEiAmounts(), on.get(ON_CPP_EI))) {
            refused.add(at + "provincialCppEiAmounts");
        }
        if (exceeds(rc.ontarioAdoptionExpenses(), on.get(ON_ADOPTION))) {
            refused.add(at + "provincialAdoptionExpenses");
        }
        if (rc.ontarioTuitionAmount() != null
                && exceeds(rc.ontarioTuitionAmount(), maxOntarioTuitionOnFinal(finalRet))) {
            refused.add(at + "provincialTuitionAmount");
        }
    }

    private static BigDecimal maxFederalTuitionOnFinal(PersonalTaxCase finalRet) {
        if (finalRet.tuitionCarriedForward().signum() == 0
                && finalRet.tuitionFees().signum() == 0) {
            return BigDecimal.ZERO;
        }
        var map = FederalTaxModel.lines(finalRet);
        BigDecimal before = new BigDecimal(map.get("T1.33500"))
                .subtract(new BigDecimal(map.getOrDefault("T1.32300", "0")))
                .subtract(new BigDecimal(map.getOrDefault("T1.33200", "0")))
                .subtract(new BigDecimal(map.getOrDefault("T1.32400", "0")))
                .subtract(new BigDecimal(map.getOrDefault("T1.32600", "0")));
        BigDecimal splitTax = new BigDecimal(map.getOrDefault("T1.40424", "0"));
        BigDecimal dis = new BigDecimal(map.getOrDefault("T1.31600", "0"));
        BigDecimal depDis = new BigDecimal(map.getOrDefault("T1.31800", "0"));
        return FederalTaxModel.tuitionMax(
                finalRet, FederalTaxModel.firstFigure(finalRet), splitTax, before, dis, depDis);
    }

    private static BigDecimal maxOntarioTuitionOnFinal(PersonalTaxCase finalRet) {
        if (finalRet.ontarioTuitionCarriedForward().signum() == 0) {
            return BigDecimal.ZERO;
        }
        var map = OntarioTaxModel.lines(finalRet);
        BigDecimal before = new BigDecimal(map.get("ON428.58800"))
                .subtract(new BigDecimal(map.getOrDefault("ON428.58560", "0")))
                .subtract(new BigDecimal(map.getOrDefault("ON428.58769", "0")))
                .subtract(new BigDecimal(map.getOrDefault("ON428.58640", "0")));
        return OntarioTaxModel.tuitionClaimed(finalRet, OntarioTaxModel.firstFigure(finalRet), before);
    }

    private static boolean exceeds(@Nullable BigDecimal claimed, BigDecimal entitled) {
        return claimed != null && (claimed.signum() < 0 || claimed.compareTo(entitled) > 0);
    }

    private static BigDecimal line(BigDecimal amount) {
        return PersonalTaxModel.line(amount);
    }
}
