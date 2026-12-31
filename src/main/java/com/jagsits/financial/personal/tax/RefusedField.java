package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A field of the request a refusal names (docs/testing.md, Reference models): its path, as the refusal's {@code
 * ValidationError.field()} shows it, and its reading as not given, R1's. A claim is not claimed: a line nil, the
 * spouse amount false, a dependant's claimant nobody (s. 118.93 caps the deductions claimed, and a refused claim is
 * none). A field the request must leave out (a separate return not elected, a province whose credits follow the
 * federal claim, a final return's gifts on the person's own line) is absent. An election is not made, and a fact takes
 * its absent default.
 */
sealed interface RefusedField {

    String path();

    /**
     * {@code request} with the field read as not given.
     *
     * @param ownChoice whether a province's spouse amount and amount for an eligible dependant are the return's own
     *     choice ({@link ProvincialTax#ownSpouseOrDependantChoice}); where not, its claim must be left out
     */
    PersonalTaxRequest notGiven(PersonalTaxRequest request, Predicate<Province> ownChoice);

    /**
     * Whether it's a claim {@link DependantClaimants#dependantClaimsRefused} reads for who is entitled to (a) or (b): the
     * spouse amount on either return, the amount for an eligible dependant on either, and the caregiver amount (s.
     * 118(4)(b)'s agreement through (b.1)(ii)), of the year itself.
     */
    boolean readsEntitlement();

    static RefusedField person(int person, PersonField field) {
        return OfPerson.builder().person(person).field(field).build();
    }

    static RefusedField dependant(int dependant, DependantField field) {
        return OfDependant.builder().dependant(dependant).field(field).build();
    }

    /** {@code field} of the preceding year at {@code index}, as the loss year's request names it. */
    static RefusedField precedingYear(int index, RefusedField field) {
        return OfPrecedingYear.builder().index(index).field(field).build();
    }

    @Builder(toBuilder = true)
    record OfPerson(int person, PersonField field) implements RefusedField {

        public OfPerson {
            requireNonNull(field);
        }

        @Override
        public String path() {
            return "people[" + person + "]." + field.path();
        }

        @Override
        public PersonalTaxRequest notGiven(PersonalTaxRequest request, Predicate<Province> ownChoice) {
            var people = new ArrayList<>(request.getPeople());
            var p = people.get(person);
            people.set(person, field.notGiven(p, ownChoice.test(p.getProvince())));
            return request.withPeople(people);
        }

        @Override
        public boolean readsEntitlement() {
            return field.readsEntitlement();
        }
    }

    @Builder(toBuilder = true)
    record OfDependant(int dependant, DependantField field) implements RefusedField {

        public OfDependant {
            requireNonNull(field);
        }

        @Override
        public String path() {
            return "dependants[" + dependant + "]." + field.path();
        }

        @Override
        public PersonalTaxRequest notGiven(PersonalTaxRequest request, Predicate<Province> ownChoice) {
            var dependants = new ArrayList<>(request.getDependants());
            dependants.set(dependant, field.notGiven(dependants.get(dependant)));
            return request.withDependants(dependants);
        }

        @Override
        public boolean readsEntitlement() {
            return field.readsEntitlement();
        }
    }

    /** A field a preceding year's own filing refuses. */
    @Builder(toBuilder = true)
    record OfPrecedingYear(int index, RefusedField field) implements RefusedField {

        public OfPrecedingYear {
            requireNonNull(field);
        }

        @Override
        public String path() {
            return "precedingYears[" + index + "]." + field.path();
        }

        @Override
        public PersonalTaxRequest notGiven(PersonalTaxRequest request, Predicate<Province> ownChoice) {
            var years = new ArrayList<>(request.getPrecedingYears());
            years.set(index, field.notGiven(years.get(index), ownChoice));
            return request.withPrecedingYears(years);
        }

        /** That year's claim: it says nothing of who is entitled in the loss year. */
        @Override
        public boolean readsEntitlement() {
            return false;
        }
    }

    /** A person's field. */
    sealed interface PersonField permits TaxpayerField, ReturnLine, CarrybackLine, T3SlipLine, MedicalExpenseField {

        String path();

        /**
         * The person's taxpayer with this field read as not given.
         *
         * @param ownChoice whether the person's province's spouse amount is the return's own choice
         */
        PersonalTaxRequest.Taxpayer notGiven(PersonalTaxRequest.Taxpayer p, boolean ownChoice);

        default boolean readsEntitlement() {
            return false;
        }
    }

    /** A dependant's field. */
    sealed interface DependantField permits DependantClaim, MedicalExpenseField {

        String path();

        PersonalTaxRequest.Dependant notGiven(PersonalTaxRequest.Dependant d);

        default boolean readsEntitlement() {
            return false;
        }
    }

    /** A person's own field, not a line of a return's claims, a list's or the T1A's. */
    @RequiredArgsConstructor
    enum TaxpayerField implements PersonField {
        CLAIMS_SPOUSE_AMOUNT("claimsSpouseAmount", (p, own) -> p.withClaimsSpouseAmount(false)),
        CLAIMS_PROVINCIAL_SPOUSE_AMOUNT(
                "claimsProvincialSpouseAmount", (p, own) -> p.withClaimsProvincialSpouseAmount(own ? false : null)),
        CLAIMS_DISABILITY_AMOUNT("claimsDisabilityAmount", (p, own) -> p.withClaimsDisabilityAmount(false)),
        GIFTS_CLAIMED("giftsClaimed", (p, own) -> p.withGiftsClaimed(Money.ZERO)),
        /** Not given: none of the household's gifts made by them. */
        GIFTS_MADE_BY_THEM("giftsMadeByThem", (p, own) -> p.withGiftsMadeByThem(Money.ZERO)),
        /** Not given: the year before's claim as last assessed, nothing carried back. */
        GIFTS_CLAIMED_IN_YEAR_BEFORE("giftsClaimedInYearBefore", (p, own) -> p.withGiftsClaimedInYearBefore(null)),
        /** Not given: none of the estate's gifts. */
        ESTATE_GIFTS("estateGifts", (p, own) -> p.withEstateGifts(Money.ZERO)),
        NET_CAPITAL_LOSSES_CLAIMED("netCapitalLossesClaimed", (p, own) -> p.withNetCapitalLossesClaimed(Money.ZERO)),
        NON_CAPITAL_LOSSES_CLAIMED("nonCapitalLossesClaimed", (p, own) -> p.withNonCapitalLossesClaimed(Money.ZERO)),
        NET_CAPITAL_LOSS_FOR_YEAR_CLAIMED(
                "netCapitalLossForYearClaimed", (p, own) -> p.withNetCapitalLossForYearClaimed(Money.ZERO)),
        CAPITAL_LOSSES_TRANSFERRED("capitalLossesTransferred", (p, own) -> p.withCapitalLossesTransferred(Money.ZERO)),
        TERMINAL_LOSS_TRANSFERRED("terminalLossTransferred", (p, own) -> p.withTerminalLossTransferred(Money.ZERO)),
        RENTAL_TERMINAL_LOSS_TRANSFERRED(
                "rentalTerminalLossTransferred", (p, own) -> p.withRentalTerminalLossTransferred(Money.ZERO)),
        MINIMUM_TAX_CARRYOVER_CLAIMED(
                "minimumTaxCarryoverClaimed", (p, own) -> p.withMinimumTaxCarryoverClaimed(Money.ZERO)),
        FOREIGN_NON_BUSINESS_INCOME_TAX_DEDUCTED(
                "foreignNonBusinessIncomeTaxDeducted",
                (p, own) -> p.withForeignNonBusinessIncomeTaxDeducted(Money.ZERO)),
        FOREIGN_TAX_CREDIT_CLAIMED("foreignTaxCreditClaimed", (p, own) -> p.withForeignTaxCreditClaimed(Money.ZERO)),
        /** Refused as missing beside the spouse's: already not given. */
        T1032("t1032", (p, own) -> p),
        T1032_SPLIT_PENSION_AMOUNT(
                "t1032.splitPensionAmount",
                (p, own) -> p.withT1032(p.findT1032()
                        .map(t -> t.toBuilder().splitPensionAmount(Money.ZERO).build())
                        .orElse(null))),
        RIGHTS_OR_THINGS_RETURN("rightsOrThingsReturn", (p, own) -> p.withRightsOrThingsReturn(null)),
        RIGHTS_OR_THINGS_CLAIMS_SPOUSE_AMOUNT(
                "rightsOrThingsReturn.claimsSpouseAmount",
                (p, own) -> withSeparateReturn(
                        p,
                        r -> r.toBuilder()
                                .claimsSpouseAmount(r.isElected() ? false : null)
                                .build())),
        RIGHTS_OR_THINGS_CLAIMS_PROVINCIAL_SPOUSE_AMOUNT(
                "rightsOrThingsReturn.claimsProvincialSpouseAmount",
                (p, own) -> withSeparateReturn(
                        p,
                        r -> r.toBuilder()
                                .claimsProvincialSpouseAmount((r.isElected() && own) ? false : null)
                                .build())),
        /** The separate return's claims, and the cross-return credit-total caps (s. 118.93): every line nil. */
        RIGHTS_OR_THINGS_CLAIMS(
                "rightsOrThingsReturn.claims",
                (p, own) -> withSeparateReturn(
                        p,
                        r -> r.toBuilder()
                                .claims(
                                        r.isElected()
                                                ? ClaimsLine.allNil(
                                                        r.findClaims().orElse(null))
                                                : null)
                                .build())),
        FINAL_RETURN_CLAIMS("finalReturnClaims", (p, own) -> p.withFinalReturnClaims(null)),
        LOSS_CARRYBACK("lossCarryback", (p, own) -> p.withLossCarryback(CarrybackLine.allNil())),
        ;

        private final String path;

        @SuppressWarnings("ImmutableEnumChecker") // the lambdas are pure, holding nothing
        private final BiFunction<PersonalTaxRequest.Taxpayer, Boolean, PersonalTaxRequest.Taxpayer> reading;

        @Override
        public String path() {
            return path;
        }

        @Override
        public PersonalTaxRequest.Taxpayer notGiven(PersonalTaxRequest.Taxpayer p, boolean ownChoice) {
            return reading.apply(p, ownChoice);
        }

        @Override
        public boolean readsEntitlement() {
            return this == CLAIMS_SPOUSE_AMOUNT || this == RIGHTS_OR_THINGS_CLAIMS_SPOUSE_AMOUNT;
        }
    }

    /** The return whose s. 118.93 lines are given: the final return's, or the separate return of rights or things'. */
    @RequiredArgsConstructor
    enum ClaimsReturn {
        FINAL_RETURN("finalReturnClaims."),
        RIGHTS_OR_THINGS_RETURN("rightsOrThingsReturn.claims.");

        private final String prefix;
    }

    /** A line of a return's s. 118.93 claims: each Money field of {@link PersonalTaxRequest.SeparateReturnClaims}. */
    @RequiredArgsConstructor
    enum ClaimsLine {
        DISABILITY_AMOUNT(
                "disabilityAmount",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::disabilityAmount),
        DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT(
                "disabilityAmountTransferredFromDependant",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder
                        ::disabilityAmountTransferredFromDependant),
        ALLOWABLE_MEDICAL_EXPENSES(
                "allowableMedicalExpenses",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::allowableMedicalExpenses),
        CANADA_EMPLOYMENT_AMOUNT(
                "canadaEmploymentAmount",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::canadaEmploymentAmount),
        TUITION_AMOUNT(
                "tuitionAmount", PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::tuitionAmount),
        TUITION_TRANSFERRED_FROM_CHILD(
                "tuitionTransferredFromChild",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::tuitionTransferredFromChild),
        HOME_BUYERS_AMOUNT(
                "homeBuyersAmount",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::homeBuyersAmount),
        ADOPTION_EXPENSES(
                "adoptionExpenses",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::adoptionExpenses),
        PENSION_AMOUNT(
                "pensionAmount", PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::pensionAmount),
        CPP_EI_AMOUNTS(
                "cppEiAmounts", PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::cppEiAmounts),
        GIFTS_CLAIMED(
                "giftsClaimed", PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::giftsClaimed),
        OTHER_PAYMENTS_DEDUCTION(
                "otherPaymentsDeduction",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::otherPaymentsDeduction),
        TREATY_EXEMPT_DEDUCTION(
                "treatyExemptDeduction",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::treatyExemptDeduction),
        US_SOCIAL_SECURITY_DEDUCTION(
                "usSocialSecurityDeduction",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::usSocialSecurityDeduction),
        PROVINCIAL_DISABILITY_AMOUNT(
                "provincialDisabilityAmount",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::provincialDisabilityAmount),
        PROVINCIAL_DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT(
                "provincialDisabilityAmountTransferredFromDependant",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder
                        ::provincialDisabilityAmountTransferredFromDependant),
        PROVINCIAL_ALLOWABLE_MEDICAL_EXPENSES(
                "provincialAllowableMedicalExpenses",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder
                        ::provincialAllowableMedicalExpenses),
        PROVINCIAL_TUITION_AMOUNT(
                "provincialTuitionAmount",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::provincialTuitionAmount),
        PROVINCIAL_ADOPTION_EXPENSES(
                "provincialAdoptionExpenses",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::provincialAdoptionExpenses),
        PROVINCIAL_PENSION_AMOUNT(
                "provincialPensionAmount",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::provincialPensionAmount),
        PROVINCIAL_CPP_EI_AMOUNTS(
                "provincialCppEiAmounts",
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::provincialCppEiAmounts);

        private final String field;

        @SuppressWarnings("ImmutableEnumChecker") // the lambdas are pure, holding nothing
        private final BiFunction<
                        PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder,
                        Money,
                        PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder>
                setter;

        PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder with(
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims, @Nullable Money amount) {
            return setter.apply(claims, amount);
        }

        /** Every line of the return's claims nil: none claimed. */
        static PersonalTaxRequest.SeparateReturnClaims allNil(PersonalTaxRequest.@Nullable SeparateReturnClaims given) {
            var nil = given == null ? PersonalTaxRequest.SeparateReturnClaims.builder() : given.toBuilder();
            for (var line : values()) {
                nil = line.with(nil, Money.ZERO);
            }
            return nil.build();
        }
    }

    /** A line of a return's s. 118.93 claims, nil; the final return's gifts are the person's own line, left out. */
    @Builder(toBuilder = true)
    record ReturnLine(ClaimsReturn claims, ClaimsLine line) implements PersonField {

        public ReturnLine {
            requireNonNull(claims);
            requireNonNull(line);
        }

        static ReturnLine of(ClaimsReturn claims, ClaimsLine line) {
            return ReturnLine.builder().claims(claims).line(line).build();
        }

        @Override
        public String path() {
            return claims.prefix + line.field;
        }

        @Override
        public PersonalTaxRequest.Taxpayer notGiven(PersonalTaxRequest.Taxpayer p, boolean ownChoice) {
            return switch (claims) {
                case FINAL_RETURN -> {
                    var nil = line == ClaimsLine.GIFTS_CLAIMED ? null : Money.ZERO;
                    yield p.withFinalReturnClaims(p.findFinalReturnClaims()
                            .map(c -> line.with(c.toBuilder(), nil).build())
                            .orElse(null));
                }
                case RIGHTS_OR_THINGS_RETURN ->
                    withSeparateReturn(
                            p,
                            r -> r.toBuilder()
                                    .claims(r.findClaims()
                                            .map(c -> line.with(c.toBuilder(), Money.ZERO)
                                                    .build())
                                            .orElse(null))
                                    .build());
            };
        }
    }

    /** A line of Form T1A's carry-back, nil: each Money field of {@link T1ALossCarryback}. */
    @RequiredArgsConstructor
    enum CarrybackLine implements PersonField {
        NON_CAPITAL_LOSS_TO_FIRST_YEAR(
                "nonCapitalLossToFirstYear", T1ALossCarryback.T1ALossCarrybackBuilder::nonCapitalLossToFirstYear),
        NON_CAPITAL_LOSS_TO_SECOND_YEAR(
                "nonCapitalLossToSecondYear", T1ALossCarryback.T1ALossCarrybackBuilder::nonCapitalLossToSecondYear),
        NON_CAPITAL_LOSS_TO_THIRD_YEAR(
                "nonCapitalLossToThirdYear", T1ALossCarryback.T1ALossCarrybackBuilder::nonCapitalLossToThirdYear),
        NET_CAPITAL_LOSS_TO_FIRST_YEAR(
                "netCapitalLossToFirstYear", T1ALossCarryback.T1ALossCarrybackBuilder::netCapitalLossToFirstYear),
        NET_CAPITAL_LOSS_TO_SECOND_YEAR(
                "netCapitalLossToSecondYear", T1ALossCarryback.T1ALossCarrybackBuilder::netCapitalLossToSecondYear),
        NET_CAPITAL_LOSS_TO_THIRD_YEAR(
                "netCapitalLossToThirdYear", T1ALossCarryback.T1ALossCarrybackBuilder::netCapitalLossToThirdYear);

        private static final List<CarrybackLine> NON_CAPITAL = List.of(
                NON_CAPITAL_LOSS_TO_FIRST_YEAR, NON_CAPITAL_LOSS_TO_SECOND_YEAR, NON_CAPITAL_LOSS_TO_THIRD_YEAR);
        private static final List<CarrybackLine> NET_CAPITAL = List.of(
                NET_CAPITAL_LOSS_TO_FIRST_YEAR, NET_CAPITAL_LOSS_TO_SECOND_YEAR, NET_CAPITAL_LOSS_TO_THIRD_YEAR);

        private final String field;

        @SuppressWarnings("ImmutableEnumChecker") // the lambdas are pure, holding nothing
        private final BiFunction<
                        T1ALossCarryback.T1ALossCarrybackBuilder, Money, T1ALossCarryback.T1ALossCarrybackBuilder>
                setter;

        /** The non-capital loss's line to the year {@code offset} years before the loss year. */
        static CarrybackLine nonCapital(int offset) {
            return NON_CAPITAL.get(offset - 1);
        }

        /** The net capital loss's line to the year {@code offset} years before the loss year. */
        static CarrybackLine netCapital(int offset) {
            return NET_CAPITAL.get(offset - 1);
        }

        T1ALossCarryback.T1ALossCarrybackBuilder with(
                T1ALossCarryback.T1ALossCarrybackBuilder carryback, Money amount) {
            return setter.apply(carryback, amount);
        }

        static T1ALossCarryback allNil() {
            var nil = T1ALossCarryback.builder();
            for (var line : values()) {
                nil = line.with(nil, Money.ZERO);
            }
            return nil.build();
        }

        @Override
        public String path() {
            return "lossCarryback." + field;
        }

        @Override
        public PersonalTaxRequest.Taxpayer notGiven(PersonalTaxRequest.Taxpayer p, boolean ownChoice) {
            var given = p.findLossCarryback().orElse(T1ALossCarryback.NONE);
            return p.withLossCarryback(with(given.toBuilder(), Money.ZERO).build());
        }
    }

    /** A T3 slip's box 31, qualifying pension income, nil. */
    @Builder(toBuilder = true)
    record T3SlipLine(int slip) implements PersonField {

        static T3SlipLine of(int slip) {
            return T3SlipLine.builder().slip(slip).build();
        }

        @Override
        public String path() {
            return "t3Slips[" + slip + "].qualifyingPensionIncome";
        }

        @Override
        public PersonalTaxRequest.Taxpayer notGiven(PersonalTaxRequest.Taxpayer p, boolean ownChoice) {
            var slips = new ArrayList<>(p.getT3Slips());
            slips.set(
                    slip,
                    slips.get(slip).toBuilder()
                            .qualifyingPensionIncome(Money.ZERO)
                            .build());
            return p.withT3Slips(slips);
        }
    }

    /** A dependant's claim, its claimant nobody. */
    @RequiredArgsConstructor
    enum DependantClaim implements DependantField {
        ELIGIBLE_DEPENDANT_CLAIMANT_ID(
                "eligibleDependantClaimantId", c -> c.toBuilder().eligibleDependantClaimantId(null)),
        RIGHTS_OR_THINGS_ELIGIBLE_DEPENDANT_CLAIMANT_ID(
                "rightsOrThingsEligibleDependantClaimantId",
                c -> c.toBuilder().rightsOrThingsEligibleDependantClaimantId(null)),
        PROVINCIAL_ELIGIBLE_DEPENDANT_CLAIMANT_ID(
                "provincialEligibleDependantClaimantId",
                c -> c.toBuilder().provincialEligibleDependantClaimantId(null)),
        RIGHTS_OR_THINGS_PROVINCIAL_ELIGIBLE_DEPENDANT_CLAIMANT_ID(
                "rightsOrThingsProvincialEligibleDependantClaimantId",
                c -> c.toBuilder().rightsOrThingsProvincialEligibleDependantClaimantId(null)),
        CAREGIVER_CLAIMANT_ID("caregiverClaimantId", c -> c.toBuilder().caregiverClaimantId(null)),
        DISABILITY_CLAIMANT_ID("disabilityClaimantId", c -> c.toBuilder().disabilityClaimantId(null));

        private final String field;

        @SuppressWarnings("ImmutableEnumChecker") // the lambdas are pure, holding nothing
        private final Function<PersonalTaxRequest.Dependant.Claims, PersonalTaxRequest.Dependant.Claims.ClaimsBuilder>
                nobody;

        @Override
        public String path() {
            return "claims." + field;
        }

        @Override
        public PersonalTaxRequest.Dependant notGiven(PersonalTaxRequest.Dependant d) {
            var claims = d.findClaims()
                    .orElseThrow(() -> new IllegalStateException(
                            "A refused claim of a dependant whose claims aren't given: " + path()));
            return d.withClaims(nobody.apply(claims).build());
        }

        @Override
        public boolean readsEntitlement() {
            return this == ELIGIBLE_DEPENDANT_CLAIMANT_ID
                    || this == RIGHTS_OR_THINGS_ELIGIBLE_DEPENDANT_CLAIMANT_ID
                    || this == CAREGIVER_CLAIMANT_ID;
        }
    }

    /** A medical expense's fact, a person's or a dependant's. */
    @RequiredArgsConstructor
    enum MedicalExpenseFact {
        /** Its absent default, other. */
        KIND("kind", e -> e.withKind(MedicalExpenseKind.OTHER)),
        CARE_OR_SUPERVISION("careOrSupervision", e -> e.withCareOrSupervision(Money.ZERO)),
        /** Paid by a payer who may not claim it (the payer has no absent default): claiming nothing. */
        PAYER_ID("payerId", e -> e.withAmount(Money.ZERO).withCareOrSupervision(Money.ZERO));

        private final String field;

        @SuppressWarnings("ImmutableEnumChecker") // the lambdas are pure, holding nothing
        private final UnaryOperator<PersonalTaxRequest.MedicalExpense> reading;
    }

    @Builder(toBuilder = true)
    record MedicalExpenseField(int expense, MedicalExpenseFact fact) implements PersonField, DependantField {

        public MedicalExpenseField {
            requireNonNull(fact);
        }

        static MedicalExpenseField of(int expense, MedicalExpenseFact fact) {
            return MedicalExpenseField.builder().expense(expense).fact(fact).build();
        }

        @Override
        public String path() {
            return "medicalExpenses[" + expense + "]." + fact.field;
        }

        @Override
        public PersonalTaxRequest.Taxpayer notGiven(PersonalTaxRequest.Taxpayer p, boolean ownChoice) {
            return p.withMedicalExpenses(notGiven(p.getMedicalExpenses()));
        }

        @Override
        public PersonalTaxRequest.Dependant notGiven(PersonalTaxRequest.Dependant d) {
            return d.withMedicalExpenses(notGiven(d.getMedicalExpenses()));
        }

        private List<PersonalTaxRequest.MedicalExpense> notGiven(List<PersonalTaxRequest.MedicalExpense> given) {
            var expenses = new ArrayList<>(given);
            expenses.set(expense, fact.reading.apply(expenses.get(expense)));
            return expenses;
        }

        @Override
        public boolean readsEntitlement() {
            return false;
        }
    }

    private static PersonalTaxRequest.Taxpayer withSeparateReturn(
            PersonalTaxRequest.Taxpayer p, UnaryOperator<PersonalTaxRequest.RightsOrThingsReturn> change) {
        return p.withRightsOrThingsReturn(
                p.findRightsOrThingsReturn().map(change).orElse(null));
    }
}
