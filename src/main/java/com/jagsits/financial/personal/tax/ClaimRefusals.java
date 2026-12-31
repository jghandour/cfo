package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.HouseholdClaims.PROVINCIAL_CLAIM_UNFILEABLE;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.RefusedField.ClaimsLine;
import com.jagsits.financial.personal.tax.RefusedField.ClaimsReturn;
import com.jagsits.financial.personal.tax.RefusedField.DependantClaim;
import com.jagsits.financial.personal.tax.RefusedField.TaxpayerField;
import java.util.*;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;

/**
 * The refusals of the household's claims as the request gives them, before the year is filed: the dependants as the
 * returns claim them, the amount for an eligible dependant, the own amounts, the province's spouse and eligible
 * dependant amounts (by its rules where it chooses its own), the separate return of rights or things' claims, and the
 * refusals filing finds read back onto the request's fields. Who claims; {@link LimitRefusals} refuses how much a
 * request gives past what the law allows, and {@link SeparateReturnLimits} the separate return's claims past its
 * entitlement as the engine files it.
 */
@RequiredArgsConstructor
final class ClaimRefusals {

    private final PersonalTaxRules rules;

    /**
     * The amount for an eligible dependant claimed as given (line 30400), on the final return or the separate return of
     * rights or things (s. 70(2)(c)): by one of their claimants who may claim it for them (s. 118(1)(b)(ii)), at some
     * time in the year without a spouse ((b)(i)), not claiming the spouse amount on the final return ((b)'s opening
     * words: a final return claiming (a) leaves no entitlement to (b) for the year), the separate return's given as not
     * claimed, and for one dependant only (s. 118(4)(a)), one claimant only ((b)). What the household's returns leave
     * a separate return to claim (the spouse amount among them) is the engine's to refuse.
     */
    void refuseEligibleDependantClaims(
            int adultFromAge,
            PersonalTaxRequest request,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants,
            List<Refusal> errors) {
        for (var naming : List.of(EligibleDependantNaming.FEDERAL, EligibleDependantNaming.FEDERAL_RIGHTS_OR_THINGS)) {
            for (int j = 0; j < dependants.size(); j++) {
                var d = dependants.get(j);
                var claimant = naming.claimant(d);
                if (claimant == null) {
                    continue;
                }
                int index = j;
                var income = incomes.get(claimant);
                (income == null
                                ? Optional.of(NOT_ONE_OF_THE_PEOPLE)
                                : federalEntitlementRefused(naming, d, claimant, income, request, adultFromAge)
                                        .or(() -> naming.oneOnlyRefused(
                                                dependants, index, claimant, request.coupleAllYear())))
                        .ifPresent(m -> errors.add(Refusal.of(naming.field(index), m)));
            }
        }
    }

    private static final String NOT_ONE_OF_THE_PEOPLE = "must be one of the people";

    /** Who may claim the federal amount for an eligible dependant on the return {@code naming} is: s. 118(1)(b). */
    private static Optional<String> federalEntitlementRefused(
            EligibleDependantNaming naming,
            ClaimedDependant dependant,
            PersonId claimant,
            TaxpayerIncome income,
            PersonalTaxRequest request,
            int adultFromAge) {
        boolean claimsSpouseAmount = income.credits().supportsSpouse()
                && Boolean.TRUE.equals(income.elections().claimsSpouseAmount());
        if (!naming.rightsOrThings()) {
            return eligibilityRefused(dependant, claimant, income, request, adultFromAge)
                    .or(() -> claimsSpouseAmount
                            ? Optional.of("must not claim the spouse amount to claim the amount for an eligible"
                                    + " dependant (s. 118(1)(b))")
                            : Optional.empty());
        }
        if (!Boolean.FALSE.equals(income.separateReturns().claimsSpouseAmount())) {
            return Optional.of("must file a separate return of rights or things given as not claiming the spouse amount"
                    + " (rightsOrThingsReturn.claimsSpouseAmount false, s. 118(4)(a))");
        }
        if (claimsSpouseAmount) {
            return Optional.of(
                    "must not claim the spouse amount on the final return to claim the amount for an eligible"
                            + " dependant on the separate return of rights or things (s. 118(1)(b))");
        }
        return eligibilityRefused(dependant, claimant, income, request, adultFromAge);
    }

    /** s. 118(1)(b)(ii): one who may claim it for them; (b)(i): without a spouse at some time in the year. */
    private static Optional<String> eligibilityRefused(
            ClaimedDependant dependant,
            PersonId claimant,
            TaxpayerIncome income,
            PersonalTaxRequest request,
            int adultFromAge) {
        if (!DependantClaimants.qualifies(dependant, claimant, adultFromAge)) {
            return Optional.of("must be a claimant who may claim the amount for an eligible dependant for them: a"
                    + " related dependant under " + adultFromAge + " at some time in the year (" + adultFromAge
                    + " or younger at its end), infirm, or a parent or grandparent (s. 118(1)(b)(ii))");
        }
        return DependantClaimants.withoutSpouseAtSomeTime(income, request.twoOfACouple())
                ? Optional.empty()
                : Optional.of("must be without a spouse at some time in the year to claim it (s. 118(1)(b)(i))");
    }

    /** Each violation under s. 118.93 (and its provincial counterpart) gathered on the person's return claims. */
    static List<Refusal> finalReturnClaimsRefused(PersonalTaxRequest request, FinalReturnClaimsPastEntitlement past) {
        var people = request.getPeople();
        int i = 0;
        while (!people.get(i).getId().equals(past.id())) {
            i++;
        }
        int person = i;
        return past.violations().stream()
                .map(v -> Refusal.builder()
                        .field(RefusedField.person(person, v.field()))
                        .message(v.message())
                        .most(v.most())
                        .build())
                .toList();
    }

    /** A province's spouse amount or amount for an eligible dependant given that no option of the returns leaves. */
    static List<Refusal> provincialClaimRefused(PersonalTaxRequest request, ProvincialClaimUnfileable unfileable) {
        var dependants = request.getDependants();
        for (int j = 0; j < dependants.size(); j++) {
            var claims = dependants.get(j).findClaims().orElse(null);
            if (claims == null) {
                continue;
            }
            var named = unfileable.rightsOrThings()
                    ? claims.findRightsOrThingsProvincialEligibleDependantClaimantId()
                    : claims.findProvincialEligibleDependantClaimantId();
            if (named.filter(unfileable.claimant()::equals).isPresent()) {
                return List.of(Refusal.of(
                        EligibleDependantNaming.provincial(unfileable.rightsOrThings())
                                .field(j),
                        PROVINCIAL_CLAIM_UNFILEABLE));
            }
        }
        var people = request.getPeople();
        int i = 0;
        while (!people.get(i).getId().equals(unfileable.claimant())) {
            i++;
        }
        return List.of(Refusal.of(
                RefusedField.person(i, provincialSpouseAmount(unfileable.rightsOrThings())),
                PROVINCIAL_CLAIM_UNFILEABLE));
    }

    /** The province's spouse amount on the final return or on the separate return of rights or things. */
    private static TaxpayerField provincialSpouseAmount(boolean rightsOrThings) {
        return rightsOrThings
                ? TaxpayerField.RIGHTS_OR_THINGS_CLAIMS_PROVINCIAL_SPOUSE_AMOUNT
                : TaxpayerField.CLAIMS_PROVINCIAL_SPOUSE_AMOUNT;
    }

    private static final String FOLLOWS_THE_FEDERAL_CLAIM =
            "must be left out: the province's credits follow the federal claim";

    /**
     * The province's spouse amount or amount for an eligible dependant given, each return's in its claimant's province:
     * refused where the province's credits follow the federal claim; where they're the person's own choice ({@link
     * ProvincialTax#ownSpouseOrDependantChoice}), as the province's own rules refuse them ({@link
     * ProvincialTax#spouseAmountRefused}, {@link ProvincialTax#eligibleDependantRefused}). What the return's other
     * entitlements leave is the engine's to refuse. The federal claims they read count only where no other rule refuses
     * them, every rule that refuses the federal amount for an eligible dependant's naming having run.
     */
    void refuseProvincialClaims(
            int adultFromAge,
            PersonalTaxRequest request,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants,
            List<Refusal> errors) {
        var people = request.getPeople();
        var claims = PersonalTaxRules.ProvincialClaims.builder()
                .request(request)
                .incomes(incomes)
                .dependants(federalNamingsStanding(dependants, errors))
                .adultFromAge(adultFromAge)
                .build();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            for (boolean rightsOrThings : new boolean[] {false, true}) {
                if (p.findClaimsProvincialSpouseAmount(rightsOrThings).isEmpty()) {
                    continue;
                }
                int person = i;
                var at = RefusedField.person(i, provincialSpouseAmount(rightsOrThings));
                refusedByTheProvince(
                                p.getProvince(),
                                () -> rules.provincialSpouseAmountRefused(
                                        p.getProvince(), claims, person, rightsOrThings))
                        .ifPresent(m -> errors.add(Refusal.of(at, m)));
            }
        }
        for (int j = 0; j < dependants.size(); j++) {
            for (boolean rightsOrThings : new boolean[] {false, true}) {
                var naming = EligibleDependantNaming.provincial(rightsOrThings);
                var claimant = naming.claimant(dependants.get(j));
                if (claimant == null) {
                    continue;
                }
                var at = naming.field(j);
                var person =
                        people.stream().filter(p -> p.getId().equals(claimant)).findFirst();
                if (person.isEmpty()) {
                    errors.add(Refusal.of(at, NOT_ONE_OF_THE_PEOPLE));
                    continue;
                }
                var province = person.get().getProvince();
                int dependant = j;
                refusedByTheProvince(
                                province,
                                () -> rules.provincialEligibleDependantRefused(
                                        province, claims, dependant, rightsOrThings))
                        .ifPresent(m -> errors.add(Refusal.of(at, m)));
            }
        }
    }

    /** The dependants, each federal naming of the amount for an eligible dependant {@code refused} refuses as not given. */
    private static List<ClaimedDependant> federalNamingsStanding(
            List<ClaimedDependant> dependants, List<Refusal> refused) {
        var standing = new ArrayList<ClaimedDependant>(dependants.size());
        for (int j = 0; j < dependants.size(); j++) {
            var d = dependants.get(j);
            if (refusedField(refused, EligibleDependantNaming.FEDERAL.field(j))) {
                d = d.withEligibleDependantClaimant(null);
            }
            if (refusedField(refused, EligibleDependantNaming.FEDERAL_RIGHTS_OR_THINGS.field(j))) {
                d = d.withRightsOrThingsClaimant(null);
            }
            standing.add(d);
        }
        return standing;
    }

    private static boolean refusedField(List<Refusal> refused, RefusedField field) {
        return refused.stream().anyMatch(err -> err.field().equals(field));
    }

    /** A claim of the province's like credits refused where they follow the federal claim, else as its rules refuse. */
    private Optional<String> refusedByTheProvince(Province province, Supplier<Optional<String>> byItsRules) {
        return rules.ownSpouseOrDependantChoice(province) ? byItsRules.get() : Optional.of(FOLLOWS_THE_FEDERAL_CLAIM);
    }

    /** Each separate return's given claim the household's returns leave it in none of their options. */
    static List<Refusal> rightsOrThingsClaimsRefused(
            PersonalTaxRequest request, RightsOrThingsClaimUnfileable unfileable) {
        var people = request.getPeople();
        var errors = new ArrayList<Refusal>();
        for (int i = 0; i < people.size(); i++) {
            if (unfileable.ids().contains(people.get(i).getId())) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS_SPOUSE_AMOUNT),
                        "must be a claim the separate return of rights or things may make beside the final returns"
                                + " (s. 70(2)(c)): the spouse amount the final return claims or one supporting their"
                                + " spouse is entitled to; an amount for an eligible dependant beside no spouse amount on"
                                + " the final return, for one nobody else in the home claims it for or is entitled to"
                                + " it for without agreeing (s. 118(4)(b)); or neither"));
            }
        }
        return errors;
    }

    /**
     * The household's refusals of the dependants' given claims no option of the returns can file ({@link
     * DependantClaimants#dependantClaimsRefused}), gathered with a province's claim the filing met first.
     */
    static List<Refusal> householdDependantRefusals(
            PersonalTaxRequest request,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants,
            int adultFromAge) {
        return DependantClaimants.dependantClaimsRefused(
                incomes, request.twoOfACouple(), request::spouseInTheYear, dependants, adultFromAge);
    }

    /**
     * A separate return of rights or things is elected by one owed them at death (s. 70(2)); its claims and the final
     * return's are given only with it elected, the final return's gifts on the person's own line, and no line claimed
     * without any entitlement to it ({@link #refuseSeparateReturnClaimsWithoutEntitlement}).
     */
    static void refuseRightsOrThingsReturnsWithoutRightsOrThings(PersonalTaxRequest request, List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            if (p.findRightsOrThingsReturn().isPresent()
                    && !p.getEmploymentIncomeOwedAtDeath().isPositive()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.RIGHTS_OR_THINGS_RETURN),
                        "a separate return of rights or things needs rights or things owed at death (s. 70(2))"));
            }
            boolean elected = p.findRightsOrThingsReturn()
                    .map(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                    .orElse(false);
            if (p.findFinalReturnClaims().isPresent() && !elected) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.FINAL_RETURN_CLAIMS),
                        "must be given with rightsOrThingsReturn elected: what the final return claims of the amounts"
                                + " it shares with a separate return of rights or things (s. 118.93)"));
            }
            var notElected = p.findRightsOrThingsReturn().filter(r -> !r.isElected());
            if (notElected
                    .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaimsSpouseAmount)
                    .isPresent()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS_SPOUSE_AMOUNT),
                        "must be left out: the separate return of rights or things isn't elected"));
            }
            if (notElected
                    .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaimsProvincialSpouseAmount)
                    .isPresent()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS_PROVINCIAL_SPOUSE_AMOUNT),
                        "must be left out: the separate return of rights or things isn't elected"));
            }
            if (notElected
                    .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                    .isPresent()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS),
                        "must be left out: the separate return of rights or things isn't elected"));
            }
            if (!elected) {
                continue;
            }
            var fc = p.findFinalReturnClaims();
            if (fc.isPresent()) {
                if (fc.get().findGiftsClaimed().isPresent()) {
                    errors.add(Refusal.of(
                            returnLine(i, ClaimsReturn.FINAL_RETURN, ClaimsLine.GIFTS_CLAIMED),
                            "must be given on the person's giftsClaimed for the final return"));
                }
                refuseSeparateReturnClaimsWithoutEntitlement(
                        request, p, i, ClaimsReturn.FINAL_RETURN, fc.get(), errors);
            }
            var rc = p.findRightsOrThingsReturn().flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims);
            if (rc.isPresent()) {
                refuseSeparateReturnClaimsWithoutEntitlement(
                        request, p, i, ClaimsReturn.RIGHTS_OR_THINGS_RETURN, rc.get(), errors);
            }
        }
    }

    static RefusedField returnLine(int person, ClaimsReturn claims, ClaimsLine line) {
        return RefusedField.person(person, RefusedField.ReturnLine.of(claims, line));
    }

    /** A return's s. 118.93 lines claimed where the person has no entitlement to them at all. */
    private static void refuseSeparateReturnClaimsWithoutEntitlement(
            PersonalTaxRequest request,
            PersonalTaxRequest.Taxpayer p,
            int person,
            ClaimsReturn claims,
            PersonalTaxRequest.SeparateReturnClaims c,
            List<Refusal> errors) {
        if (!p.isDisability()
                || Boolean.FALSE.equals(p.findClaimsDisabilityAmount().orElse(null))) {
            if (c.findDisabilityAmount().filter(Money::isPositive).isPresent()) {
                errors.add(Refusal.of(
                        returnLine(person, claims, ClaimsLine.DISABILITY_AMOUNT),
                        "must be nil or omitted: the person is not claiming or not eligible for the disability tax"
                                + " credit (s. 118.3(1))"));
            }
            if (c.findProvincialDisabilityAmount().filter(Money::isPositive).isPresent()) {
                errors.add(Refusal.of(
                        returnLine(person, claims, ClaimsLine.PROVINCIAL_DISABILITY_AMOUNT),
                        "must be nil or omitted: the person is not claiming or not eligible for the disability tax"
                                + " credit"));
            }
        }
        boolean hasDtcDependant = request.getDependants().stream()
                .anyMatch(d -> d.isDisabilityTaxCredit()
                        && (d.getClaimantIds().isEmpty() || d.getClaimantIds().contains(p.getId())));
        if (!hasDtcDependant) {
            if (c.findDisabilityAmountTransferredFromDependant()
                    .filter(Money::isPositive)
                    .isPresent()) {
                errors.add(Refusal.of(
                        returnLine(person, claims, ClaimsLine.DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT),
                        "must be nil or omitted: no dependant with the disability tax credit names this claimant (s."
                                + " 118.3(2))"));
            }
            if (c.findProvincialDisabilityAmountTransferredFromDependant()
                    .filter(Money::isPositive)
                    .isPresent()) {
                errors.add(Refusal.of(
                        returnLine(person, claims, ClaimsLine.PROVINCIAL_DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT),
                        "must be nil or omitted: no dependant with the disability tax credit names this claimant"));
            }
        }
        if (p.getTuitionTransfersFromChildren().isEmpty()
                && c.findTuitionTransferredFromChild().filter(Money::isPositive).isPresent()) {
            errors.add(Refusal.of(
                    returnLine(person, claims, ClaimsLine.TUITION_TRANSFERRED_FROM_CHILD),
                    "must be nil or omitted: no tuition is transferred from a child or grandchild (s. 118.9)"));
        }
        if (!p.getHomeBuyersAmount().isPositive()
                && c.findHomeBuyersAmount().filter(Money::isPositive).isPresent()) {
            errors.add(Refusal.of(
                    returnLine(person, claims, ClaimsLine.HOME_BUYERS_AMOUNT),
                    "must be nil or omitted: no home buyers' amount is claimed (s. 118.05)"));
        }
        if (p.getAdoptions().isEmpty()) {
            if (c.findAdoptionExpenses().filter(Money::isPositive).isPresent()) {
                errors.add(Refusal.of(
                        returnLine(person, claims, ClaimsLine.ADOPTION_EXPENSES),
                        "must be nil or omitted: no adoption expenses are claimed (s. 118.01)"));
            }
            if (c.findProvincialAdoptionExpenses().filter(Money::isPositive).isPresent()) {
                errors.add(Refusal.of(
                        returnLine(person, claims, ClaimsLine.PROVINCIAL_ADOPTION_EXPENSES),
                        "must be nil or omitted: no adoption expenses are claimed"));
            }
        }
    }

    /**
     * A dependant's caregiver amount and disability amount claimed as given (lines 30450, 30500, 31800): each by one
     * of their claimants independently, the caregiver amount for one infirm (and a child under 18 for s.
     * 118(1)(b.1)), the disability amount for one with the disability tax credit who claimed or could have claimed (b)
     * or (d) (s. 118.3(2)(a)(ii), read with s. 118(4)(b) and (c)).
     */
    void refuseOwnAmountsClaims(
            int adultFromAge, PersonalTaxRequest request, List<ClaimedDependant> dependants, List<Refusal> errors) {
        for (int j = 0; j < dependants.size(); j++) {
            var dependant = dependants.get(j);
            var claims = request.getDependants().get(j).findClaims();
            if (claims.isEmpty()) {
                continue;
            }
            var caregiverAt = RefusedField.dependant(j, DependantClaim.CAREGIVER_CLAIMANT_ID);
            var disabilityAt = RefusedField.dependant(j, DependantClaim.DISABILITY_CLAIMANT_ID);
            var caregiver = claims.get().findCaregiverClaimantId();
            var disability = claims.get().findDisabilityClaimantId();
            caregiver.ifPresent(id -> {
                if (!dependant.claimants().contains(id)) {
                    errors.add(Refusal.of(caregiverAt, "must be one of their claimants"));
                } else if (!dependant.infirm()) {
                    errors.add(
                            Refusal.of(
                                    caregiverAt,
                                    "must be for a dependant who is infirm to claim the caregiver amount (s. 118(1)(b.1), (d))"));
                } else if (dependant.age() < adultFromAge && !dependant.type().isChild()) {
                    errors.add(Refusal.of(
                            caregiverAt,
                            "must be a child of the claimant to claim the caregiver amount for one under "
                                    + adultFromAge + " at the end of the year (s. 118(1)(b.1))"));
                }
            });
            disability.ifPresent(id -> {
                if (!dependant.claimants().contains(id)) {
                    errors.add(Refusal.of(disabilityAt, "must be one of their claimants"));
                } else if (!dependant.disabilityTaxCredit()) {
                    errors.add(Refusal.of(
                            disabilityAt,
                            "must be for a dependant eligible for the disability tax credit to claim their disability"
                                    + " amount (s. 118.3(2))"));
                } else if ((dependant.eligibleDependantClaimant() != null
                                && !dependant.eligibleDependantClaimant().equals(id))
                        || (dependant.rightsOrThingsClaimant() != null
                                && !dependant.rightsOrThingsClaimant().equals(id))) {
                    errors.add(Refusal.of(
                            disabilityAt,
                            "must be the claimant of the amount for an eligible dependant when someone claims it for"
                                    + " them (s. 118.3(2)(a)(ii), s. 118(4)(b), (c))"));
                } else if (!LimitRefusals.mayHaveClaimedForThem(dependant, adultFromAge)) {
                    errors.add(Refusal.of(
                            disabilityAt,
                            "must be a dependant for whom the claimant claimed or could have claimed s. 118(1)(b) or"
                                    + " (d) (s. 118.3(2)(a)(ii))"));
                }
            });
        }
    }

    /**
     * The spouse amount is claimed only by one who supports their spouse (s. 118(1)(a)): a spouse in the year (in
     * the year two separated, while married) and named as supporting (`supportsSpouse`).
     */
    static void refuseSpouseAmountsWithoutASpouse(PersonalTaxRequest request, List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            if (!p.findClaimsSpouseAmount().orElse(false)) {
                continue;
            }
            var at = RefusedField.person(i, TaxpayerField.CLAIMS_SPOUSE_AMOUNT);
            if (!request.spouseInTheYear(p.getId())) {
                errors.add(Refusal.of(at, "must have a spouse in the year to claim the spouse amount"));
            } else if (!p.isSupportsSpouse()) {
                errors.add(Refusal.of(at, "must support their spouse to claim the spouse amount (s. 118(1)(a))"));
            }
        }
    }
}
