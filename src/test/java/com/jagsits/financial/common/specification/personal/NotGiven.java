package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * How a request's refusals gather (docs/testing.md, Reference models), in one place: R0, the refusals of the request as given; R1, the refusals of
 * the request with every field of R0 read as not given (a claim nil, an election not made, a fact its absent default),
 * worked once; the request refuses R0 ∪ R1, no third pass. A refused claim is no deduction claimed (s. 118.93 reads
 * the deductions), and what a later check reads of it is what the request reads without it.
 */
final class NotGiven {

    private static final Pattern INDEXED = Pattern.compile("^([a-zA-Z0-9]+)\\[(\\d+)]\\.(.+)$");

    private NotGiven() {}

    /** R0 ∪ R1 for {@code asGiven}, the one pass, and {@code without}, the case with the fields read as not given. */
    static <C> List<String> refusals(
            C c, Function<C, List<String>> asGiven, java.util.function.BiFunction<C, Collection<String>, C> without) {
        var r0 = asGiven(c, asGiven, without);
        var malformed = r0.stream().filter(NotGiven::isMalformed).toList();
        if (!malformed.isEmpty()) {
            return malformed;
        }
        var all = new LinkedHashSet<String>(r0);
        if (!r0.isEmpty()) {
            var r1 = asGiven.apply(without.apply(c, r0));
            all.addAll(r1);
        }
        return List.copyOf(all);
    }

    /**
     * R0: the request's refusals as given, s. 118.93's cap across the returns ({@code rightsOrThingsReturn.claims})
     * reading the deductions the returns claim, so none of a claim refused beside it: a refused claim is no deduction
     * claimed.
     */
    private static <C> List<String> asGiven(
            C c, Function<C, List<String>> asGiven, java.util.function.BiFunction<C, Collection<String>, C> without) {
        var given = asGiven.apply(c);
        var others = given.stream().filter(f -> !isCap(f)).toList();
        if (others.isEmpty() || others.stream().anyMatch(NotGiven::isMalformed)) {
            return given;
        }
        var refused = new LinkedHashSet<String>(others);
        asGiven.apply(without.apply(c, others)).stream().filter(NotGiven::isCap).forEach(refused::add);
        return List.copyOf(refused);
    }

    /**
     * A field the request's shape refuses before any return is worked (a balance of a loss year the year can't deduct
     * from, a pre-1986 balance past its losses, a part year's CPP facts not given, an election to stop contributing or
     * its revocation refused): refused alone, the gathering being the returns'.
     */
    static boolean isMalformed(String field) {
        return java.util.stream.Stream.of(
                        PersonalTaxModel.NET_CAPITAL_LOSSES,
                        PersonalTaxModel.NON_CAPITAL_LOSSES,
                        PersonalTaxModel.PRE_1986_CAPITAL_LOSS_BALANCE,
                        PayDeductionsModel.PENSIONABLE_EARNINGS,
                        PayDeductionsModel.PENSIONABLE_MONTHS,
                        PayDeductionsModel.CPP_ELECTED_TO_STOP,
                        PayDeductionsModel.CPP_ELECTION_REVOKED,
                        PayDeductionsModel.BIRTH_DATE,
                        PayDeductionsModel.CPP_RETIREMENT_PENSION_FIRST_PAYMENT)
                .anyMatch(name -> field.equals(name) || field.endsWith("." + name));
    }

    /**
     * A claim held to a limit other claims move: s. 118.93's one total; and line 25300's part of the year's own net
     * capital loss (s. 111(2)), held to the loss, which a capital loss transferred to the year (s. 164(6)) adds to: a
     * refused transfer is none, so the claim past the loss it leaves is refused as given (R0), and R1 reads both as nil.
     */
    private static boolean isCap(String field) {
        return field.endsWith("rightsOrThingsReturn.claims")
                || field.equals(PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM)
                || field.endsWith("." + PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
    }

    /** One person's case with each refused field (unprefixed, or {@code dependants[<j>].}) read as not given. */
    static PersonalTaxCase person(PersonalTaxCase c, Collection<String> fields) {
        var slots = slots(
                c.childAge() != null,
                c.secondChildAge() != null,
                c.adultDependantIncome() != null,
                c.secondAdultDependantIncome() != null);
        PersonalTaxCase changed = c;
        for (String field : fields) {
            changed = person(changed, field, slots);
        }
        return changed;
    }

    /** A couple's case with each refused field ({@code people[<i>].} or {@code dependants[<j>].}) read as not given. */
    // BigDecimalEquals: splitShare is the case's own instance unless set to ZERO below, and then it is applied, at
    // ZERO's scale.
    @SuppressWarnings("BigDecimalEquals")
    static CoupleCase couple(CoupleCase couple, Collection<String> fields) {
        var slots = slots(
                couple.childAge() != null,
                couple.first().secondChildAge() != null,
                couple.parentIncome() != null,
                couple.secondParentIncome() != null);
        PersonalTaxCase first = couple.first();
        PersonalTaxCase second = couple.second();
        BigDecimal splitShare = couple.splitShare();
        for (String field : fields) {
            Matcher m = INDEXED.matcher(field);
            if (!m.matches()) {
                throw new IllegalStateException("no not-given reading: " + field);
            }
            int index = Integer.parseInt(m.group(2));
            String rest = m.group(3);
            if (m.group(1).equals("people")) {
                if (rest.equals("t1032.splitPensionAmount")) {
                    splitShare = BigDecimal.ZERO;
                } else if (index == 0) {
                    first = person(first, rest, slots);
                } else {
                    second = person(second, rest, slots);
                }
            } else if (m.group(1).equals("dependants")) {
                Slot slot = slots.get(index);
                if (rest.startsWith("medicalExpenses[")) {
                    Matcher item = INDEXED.matcher(rest);
                    if (!item.matches()) {
                        throw new IllegalStateException("no not-given reading: " + field);
                    }
                    int i = Integer.parseInt(item.group(2));
                    int own = slot.medical(first).size();
                    if (i < own) {
                        first = slot.withMedical(first, medicalItem(slot.medical(first), i, item.group(3), field));
                    } else {
                        second = slot.withMedical(
                                second, medicalItem(slot.medical(second), i - own, item.group(3), field));
                    }
                } else {
                    first = dependantClaim(first, slot, rest, field);
                    second = dependantClaim(second, slot, rest, field);
                }
            } else {
                throw new IllegalStateException("no not-given reading: " + field);
            }
        }
        var changed = couple.withPeople(first, second);
        // The T1032's amount is the election's: a field read as not given leaves it (CoupleCase.withSplit); its own
        // field read as not given, none.
        return splitShare.equals(couple.splitShare())
                ? changed.withSplit(couple.split())
                : changed.withSplitShare(splitShare);
    }

    private static PersonalTaxCase person(PersonalTaxCase c, String field, List<Slot> slots) {
        Matcher m = INDEXED.matcher(field);
        if (m.matches()) {
            int index = Integer.parseInt(m.group(2));
            String rest = m.group(3);
            return switch (m.group(1)) {
                case "dependants" -> {
                    Slot slot = slots.get(index);
                    if (rest.startsWith("medicalExpenses[")) {
                        Matcher item = INDEXED.matcher(rest);
                        if (!item.matches()) {
                            throw new IllegalStateException("no not-given reading: " + field);
                        }
                        yield slot.withMedical(
                                c, medicalItem(slot.medical(c), Integer.parseInt(item.group(2)), item.group(3), field));
                    }
                    yield dependantClaim(c, slot, rest, field);
                }
                case "medicalExpenses" ->
                    // The request's list puts the amount paid for themselves first (PersonalTaxEngine), never refused.
                    c.toBuilder()
                            .ownMedicalExpenses(medicalItem(
                                    c.ownMedicalExpenses(),
                                    c.medicalExpenses().signum() > 0 ? index - 1 : index,
                                    rest,
                                    field))
                            .build();
                case "spouseMedicalExpenses" ->
                    c.toBuilder()
                            .spouseMedicalExpenses(medicalItem(c.spouseMedicalExpenses(), index, rest, field))
                            .build();
                case "childCarePayments" -> {
                    var payments = new ArrayList<>(c.childCarePayments());
                    var payment = payments.get(index);
                    payments.set(
                            index,
                            switch (rest) {
                                case "dependantId" -> PersonalTaxCase.ChildCarePayment.of(null, payment.amount());
                                case "amount" -> PersonalTaxCase.ChildCarePayment.of(payment.target(), BigDecimal.ZERO);
                                default -> throw new IllegalStateException("no not-given reading: " + field);
                            });
                    yield c.toBuilder().childCarePayments(payments).build();
                }
                case "t3Slips" -> {
                    if (!rest.equals("qualifyingPensionIncome")) {
                        throw new IllegalStateException("no not-given reading: " + field);
                    }
                    var slips = new ArrayList<>(c.t3Slips());
                    slips.set(
                            index,
                            slips.get(index).toBuilder()
                                    .qualifyingPensionIncome(BigDecimal.ZERO)
                                    .build());
                    yield c.toBuilder().t3Slips(slips).build();
                }
                default -> throw new IllegalStateException("no not-given reading: " + field);
            };
        }
        if (field.startsWith("finalReturnClaims.")) {
            var claims = c.finalReturnClaims();
            return claims == null
                    ? c
                    : c.toBuilder()
                            .finalReturnClaims(nil(claims, field.substring("finalReturnClaims.".length()), field))
                            .build();
        }
        if (field.startsWith("rightsOrThingsReturn.claims.")) {
            var claims = c.rightsOrThingsClaims();
            return claims == null
                    ? c
                    : c.toBuilder()
                            .rightsOrThingsClaims(
                                    nil(claims, field.substring("rightsOrThingsReturn.claims.".length()), field))
                            .build();
        }
        return switch (field) {
            case PersonalTaxModel.NET_CAPITAL_LOSSES_CLAIM ->
                c.toBuilder().netCapitalLossesClaim(BigDecimal.ZERO).build();
            case PersonalTaxModel.NET_CAPITAL_LOSSES ->
                c.toBuilder().netCapitalLosses(Map.of()).build();
            case PersonalTaxModel.NON_CAPITAL_LOSSES ->
                c.toBuilder().nonCapitalLosses(Map.of()).build();
            case PersonalTaxModel.PRE_1986_CAPITAL_LOSS_BALANCE ->
                c.toBuilder().pre1986CapitalLossBalance(BigDecimal.ZERO).build();
            case PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM ->
                c.toBuilder().netCapitalLossForYearClaimed(BigDecimal.ZERO).build();
            case PersonalTaxModel.CAPITAL_LOSSES_TRANSFERRED ->
                c.toBuilder().capitalLossesTransferred(BigDecimal.ZERO).build();
            case PersonalTaxModel.TERMINAL_LOSS_TRANSFERRED ->
                c.toBuilder().terminalLossTransferred(BigDecimal.ZERO).build();
            case PersonalTaxModel.RENTAL_TERMINAL_LOSS_TRANSFERRED ->
                c.toBuilder().rentalTerminalLossTransferred(BigDecimal.ZERO).build();
            case PersonalTaxModel.NON_CAPITAL_LOSSES_CLAIM ->
                c.toBuilder().nonCapitalLossesClaim(BigDecimal.ZERO).build();
            case PersonalTaxModel.GIFTS_CLAIM ->
                c.toBuilder().giftsClaim(BigDecimal.ZERO).build();
            case "cppDisabilityBenefits" ->
                c.toBuilder().cppDisabilityBenefits(BigDecimal.ZERO).build();
            case PersonalTaxModel.MINIMUM_TAX_CARRYOVER_CLAIM ->
                c.toBuilder().minimumTaxCarryoverClaim(BigDecimal.ZERO).build();
            case PersonalTaxModel.SPOUSE_AMOUNT_CLAIM ->
                c.toBuilder().claimsSpouseAmount(false).build();
            case PersonalTaxModel.PROVINCIAL_SPOUSE_AMOUNT_CLAIM ->
                c.toBuilder().claimsProvincialSpouseAmount(false).build();
            case PersonalTaxModel.DISABILITY_AMOUNT_CLAIM ->
                c.toBuilder().claimsDisabilityAmount(false).build();
            case PersonalTaxModel.FOREIGN_TAX_DEDUCTION ->
                c.toBuilder().foreignTaxDeducted(BigDecimal.ZERO).build();
            case PersonalTaxModel.FOREIGN_TAX_CREDIT ->
                c.toBuilder().foreignTaxCreditClaimed(BigDecimal.ZERO).build();
            case "rightsOrThingsReturn" ->
                c.toBuilder()
                        .electsRightsOrThings(false)
                        .rightsOrThingsClaims(null)
                        .rightsOrThingsClaimsSpouseAmount(null)
                        .rightsOrThingsClaimsProvincialSpouseAmount(null)
                        .build();
            case "finalReturnClaims" -> c.toBuilder().finalReturnClaims(null).build();
            // Nothing carried back: the year before's claim as last assessed.
            case GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE ->
                c.toBuilder().giftsClaimedInYearBefore(null).build();
            case GiftCarryBackModel.GIFTS_MADE_BY_THEM ->
                c.toBuilder().giftsMadeByThem(BigDecimal.ZERO).build();
            case PersonalTaxModel.ESTATE_GIFTS ->
                c.toBuilder().estateGifts(BigDecimal.ZERO).build();
            case "rightsOrThingsReturn.claimsSpouseAmount" ->
                c.toBuilder()
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaims(
                                c.rightsOrThingsClaims() == null
                                        ? null
                                        : c.rightsOrThingsClaims().toBuilder()
                                                .claimsSpouseAmount(false)
                                                .build())
                        .build();
            case "rightsOrThingsReturn.claimsProvincialSpouseAmount" ->
                c.toBuilder()
                        .rightsOrThingsClaimsProvincialSpouseAmount(false)
                        .rightsOrThingsClaims(
                                c.rightsOrThingsClaims() == null
                                        ? null
                                        : c.rightsOrThingsClaims().toBuilder()
                                                .claimsProvincialSpouseAmount(false)
                                                .build())
                        .build();
            case "rightsOrThingsReturn.claims" ->
                c.rightsOrThingsClaims() == null
                        ? c
                        : c.toBuilder()
                                .rightsOrThingsClaims(allNil(c.rightsOrThingsClaims()))
                                .build();
            case LossCarryBackModel.LOSS_CARRYBACK ->
                c.toBuilder()
                        .nonCapitalLossCarriedBack(List.of())
                        .netCapitalLossCarriedBack(List.of())
                        .build();
            default -> {
                int non = LossCarryBackModel.NON_CAPITAL_FIELDS.indexOf(field);
                int net = LossCarryBackModel.NET_CAPITAL_FIELDS.indexOf(field);
                if (non >= 0) {
                    yield c.toBuilder()
                            .nonCapitalLossCarriedBack(nilAt(c.nonCapitalLossCarriedBack(), non))
                            .build();
                }
                if (net >= 0) {
                    yield c.toBuilder()
                            .netCapitalLossCarriedBack(nilAt(c.netCapitalLossCarriedBack(), net))
                            .build();
                }
                throw new IllegalStateException("no not-given reading: " + field);
            }
        };
    }

    private static List<BigDecimal> nilAt(List<BigDecimal> lines, int offset) {
        var changed = new ArrayList<>(lines);
        if (offset < changed.size()) {
            changed.set(offset, BigDecimal.ZERO);
        }
        return changed;
    }

    /** The dependant's claim {@code rest} (its {@code claims.<field>}) on {@code c}'s claims for it, named nobody. */
    private static PersonalTaxCase dependantClaim(PersonalTaxCase c, Slot slot, String rest, String field) {
        var claims = slot.claims(c);
        if (claims == null) {
            return c;
        }
        var b = claims.toBuilder();
        switch (rest) {
            case "claims.eligibleDependantClaimantId" -> b.eligibleDependantClaimant(null);
            case "claims.caregiverClaimantId" -> b.caregiverClaimant(null);
            case "claims.disabilityClaimantId" -> b.disabilityClaimant(null);
            case "claims.rightsOrThingsEligibleDependantClaimantId" -> b.rightsOrThingsEligibleDependantClaimant(null);
            case "claims.provincialEligibleDependantClaimantId" -> b.provincialEligibleDependantClaimant(null);
            case "claims.rightsOrThingsProvincialEligibleDependantClaimantId" ->
                b.rightsOrThingsProvincialEligibleDependantClaimant(null);
            default -> throw new IllegalStateException("no not-given reading: " + field);
        }
        return slot.withClaims(c, b.build());
    }

    private static List<PersonalTaxCase.MedicalExpense> medicalItem(
            List<PersonalTaxCase.MedicalExpense> items, int index, String rest, String field) {
        var changed = new ArrayList<>(items);
        var e = changed.get(index);
        changed.set(
                index,
                switch (rest) {
                    case "payerId" -> e.toBuilder().payer(null).build();
                    case "careOrSupervision" ->
                        e.toBuilder().careOrSupervision(BigDecimal.ZERO).build();
                    case "kind" ->
                        e.toBuilder()
                                .kind(PersonalTaxCase.MedicalExpenseKind.OTHER)
                                .build();
                    default -> throw new IllegalStateException("no not-given reading: " + field);
                });
        return changed;
    }

    /** The return's claim of {@code line} (the request's name) nil. */
    private static PersonalTaxCase.SeparateReturnClaims nil(
            PersonalTaxCase.SeparateReturnClaims claims, String line, String field) {
        var b = claims.toBuilder();
        BigDecimal nil = BigDecimal.ZERO;
        switch (line) {
            case "disabilityAmount" -> b.disabilityAmount(nil);
            case "disabilityAmountTransferredFromDependant" -> b.disabilityAmountTransferredFromDependant(nil);
            case "allowableMedicalExpenses" -> b.allowableMedicalExpenses(nil);
            case "canadaEmploymentAmount" -> b.canadaEmploymentAmount(nil);
            case "tuitionAmount" -> b.tuitionAmount(nil);
            case "tuitionTransferredFromChild" -> b.tuitionTransferredFromChild(nil);
            case "homeBuyersAmount" -> b.homeBuyersAmount(nil);
            case "adoptionExpenses" -> b.adoptionExpenses(nil);
            case "pensionAmount" -> b.pensionAmount(nil);
            case "cppEiAmounts" -> b.cppEiAmounts(nil);
            case "giftsClaimed" -> b.giftsClaimed(nil);
            case "otherPaymentsDeduction" -> b.otherPaymentsDeduction(nil);
            case "treatyExemptDeduction" -> b.treatyExemptDeduction(nil);
            case "usSocialSecurityDeduction" -> b.usSocialSecurityDeduction(nil);
            case "provincialDisabilityAmount" -> b.ontarioDisabilityAmount(nil);
            case "provincialDisabilityAmountTransferredFromDependant" -> b.ontarioDependantDisabilityAmount(nil);
            case "provincialAllowableMedicalExpenses" -> b.ontarioMedicalExpenses(nil);
            case "provincialTuitionAmount" -> b.ontarioTuitionAmount(nil);
            case "provincialAdoptionExpenses" -> b.ontarioAdoptionExpenses(nil);
            case "provincialPensionAmount" -> b.ontarioPensionAmount(nil);
            case "provincialCppEiAmounts" -> b.ontarioCppEiAmounts(nil);
            default -> throw new IllegalStateException("no not-given reading: " + field);
        }
        return b.build();
    }

    /** Every amount the return claims nil, its spouse amount elections as given. */
    private static PersonalTaxCase.SeparateReturnClaims allNil(PersonalTaxCase.SeparateReturnClaims claims) {
        BigDecimal nil = BigDecimal.ZERO;
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(nil)
                .disabilityAmountTransferredFromDependant(nil)
                .allowableMedicalExpenses(nil)
                .canadaEmploymentAmount(nil)
                .tuitionAmount(nil)
                .tuitionTransferredFromChild(nil)
                .homeBuyersAmount(nil)
                .adoptionExpenses(nil)
                .pensionAmount(nil)
                .cppEiAmounts(nil)
                .giftsClaimed(nil)
                .otherPaymentsDeduction(nil)
                .treatyExemptDeduction(nil)
                .usSocialSecurityDeduction(nil)
                .claimsSpouseAmount(claims.claimsSpouseAmount())
                .claimsProvincialSpouseAmount(claims.claimsProvincialSpouseAmount())
                .ontarioDisabilityAmount(nil)
                .ontarioDependantDisabilityAmount(nil)
                .ontarioMedicalExpenses(nil)
                .ontarioTuitionAmount(nil)
                .ontarioAdoptionExpenses(nil)
                .ontarioPensionAmount(nil)
                .ontarioCppEiAmounts(nil)
                .build();
    }

    /** The request's dependants in its order: the first child, the second, the first adult, the second. */
    private static List<Slot> slots(boolean firstChild, boolean secondChild, boolean firstAdult, boolean secondAdult) {
        var slots = new ArrayList<Slot>();
        if (firstChild) {
            slots.add(Slot.FIRST_CHILD);
        }
        if (secondChild) {
            slots.add(Slot.SECOND_CHILD);
        }
        if (firstAdult) {
            slots.add(Slot.FIRST_ADULT);
        }
        if (secondAdult) {
            slots.add(Slot.SECOND_ADULT);
        }
        return slots;
    }

    private enum Slot {
        FIRST_CHILD,
        SECOND_CHILD,
        FIRST_ADULT,
        SECOND_ADULT;

        PersonalTaxCase.@Nullable DependantClaims claims(PersonalTaxCase c) {
            return switch (this) {
                case FIRST_CHILD -> c.firstChildClaims();
                case SECOND_CHILD -> c.secondChildClaims();
                case FIRST_ADULT -> c.firstAdultClaims();
                case SECOND_ADULT -> c.secondAdultClaims();
            };
        }

        PersonalTaxCase withClaims(PersonalTaxCase c, PersonalTaxCase.DependantClaims claims) {
            var b = c.toBuilder();
            return switch (this) {
                case FIRST_CHILD -> b.firstChildClaims(claims).build();
                case SECOND_CHILD -> b.secondChildClaims(claims).build();
                case FIRST_ADULT -> b.firstAdultClaims(claims).build();
                case SECOND_ADULT -> b.secondAdultClaims(claims).build();
            };
        }

        List<PersonalTaxCase.MedicalExpense> medical(PersonalTaxCase c) {
            return switch (this) {
                case FIRST_CHILD -> c.firstChildMedicalExpenses();
                case SECOND_CHILD -> c.secondChildMedicalExpenses();
                case FIRST_ADULT -> c.firstAdultMedicalExpenses();
                case SECOND_ADULT -> c.secondAdultMedicalExpenses();
            };
        }

        PersonalTaxCase withMedical(PersonalTaxCase c, List<PersonalTaxCase.MedicalExpense> items) {
            var b = c.toBuilder();
            return switch (this) {
                case FIRST_CHILD -> b.firstChildMedicalExpenses(items).build();
                case SECOND_CHILD -> b.secondChildMedicalExpenses(items).build();
                case FIRST_ADULT -> b.firstAdultMedicalExpenses(items).build();
                case SECOND_ADULT -> b.secondAdultMedicalExpenses(items).build();
            };
        }
    }
}
