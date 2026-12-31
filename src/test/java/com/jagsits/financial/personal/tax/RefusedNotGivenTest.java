package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.RefusedField.CarrybackLine;
import com.jagsits.financial.personal.tax.RefusedField.ClaimsLine;
import com.jagsits.financial.personal.tax.RefusedField.ClaimsReturn;
import com.jagsits.financial.personal.tax.RefusedField.DependantClaim;
import com.jagsits.financial.personal.tax.RefusedField.MedicalExpenseFact;
import com.jagsits.financial.personal.tax.RefusedField.MedicalExpenseField;
import com.jagsits.financial.personal.tax.RefusedField.ReturnLine;
import com.jagsits.financial.personal.tax.RefusedField.T3SlipLine;
import com.jagsits.financial.personal.tax.RefusedField.TaxpayerField;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class RefusedNotGivenTest implements WithAssertions {

    /** A line left out of the readings would leave a refused line claimed in R1; one wired wrong, another nil. */
    @Test
    void eachSeparateReturnLineReadsItsOwnFieldNil() throws ReflectiveOperationException {
        var lines = new LinkedHashMap<
                String,
                BiFunction<
                        PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder,
                        Money,
                        PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder>>();
        for (var line : ClaimsLine.values()) {
            lines.put(
                    ReturnLine.of(ClaimsReturn.FINAL_RETURN, line).path().substring("finalReturnClaims.".length()),
                    line::with);
        }
        var given = PersonalTaxRequest.SeparateReturnClaims.builder();
        for (var line : ClaimsLine.values()) {
            given = line.with(given, Money.of(1));
        }
        assertEachLineSetsItsField(
                PersonalTaxRequest.SeparateReturnClaims.class,
                lines,
                given.build(),
                PersonalTaxRequest.SeparateReturnClaims::toBuilder,
                PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder::build);
    }

    @Test
    void eachCarryBackLineReadsItsOwnFieldNil() throws ReflectiveOperationException {
        var lines = new LinkedHashMap<
                String,
                BiFunction<
                        T1ALossCarryback.T1ALossCarrybackBuilder, Money, T1ALossCarryback.T1ALossCarrybackBuilder>>();
        for (var line : CarrybackLine.values()) {
            lines.put(line.path().substring("lossCarryback.".length()), line::with);
        }
        var given = T1ALossCarryback.builder();
        for (var line : CarrybackLine.values()) {
            given = line.with(given, Money.of(1));
        }
        assertEachLineSetsItsField(
                T1ALossCarryback.class,
                lines,
                given.build(),
                T1ALossCarryback::toBuilder,
                T1ALossCarryback.T1ALossCarrybackBuilder::build);
    }

    /** Gap 3: a separate return not elected must leave its claims out, so they are read absent, not false or nil. */
    @Test
    void aSeparateReturnNotElectedHasItsClaimsReadAbsent() {
        var request = request(PersonalTaxRequest.RightsOrThingsReturn.builder()
                .elected(false)
                .claimsSpouseAmount(true)
                .claimsProvincialSpouseAmount(true)
                .claims(PersonalTaxRequest.SeparateReturnClaims.builder().build())
                .build());

        var read = RefusedNotGiven.read(request, separateReturnClaimsRefused(), _ -> true);

        var separate = read.getPeople().getFirst().findRightsOrThingsReturn().orElseThrow();
        assertThat(separate.findClaimsSpouseAmount()).isEmpty();
        assertThat(separate.findClaimsProvincialSpouseAmount()).isEmpty();
        assertThat(separate.findClaims()).isEmpty();
    }

    @Test
    void anElectedSeparateReturnHasItsClaimsReadNotClaimed() {
        var request = request(PersonalTaxRequest.RightsOrThingsReturn.builder()
                .elected(true)
                .claimsSpouseAmount(true)
                .claimsProvincialSpouseAmount(true)
                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                        .giftsClaimed(Money.of(100))
                        .build())
                .build());

        var read = RefusedNotGiven.read(request, separateReturnClaimsRefused(), _ -> true);

        var separate = read.getPeople().getFirst().findRightsOrThingsReturn().orElseThrow();
        assertThat(separate.findClaimsSpouseAmount()).contains(false);
        assertThat(separate.findClaimsProvincialSpouseAmount()).contains(false);
        assertThat(separate.findClaims().orElseThrow().findGiftsClaimed()).contains(Money.ZERO);
    }

    @Test
    void aProvincialSpouseAmountThatFollowsTheFederalClaimIsReadAbsent() {
        var request = request(null)
                .withPeople(List.of(request(null).getPeople().getFirst().withClaimsProvincialSpouseAmount(true)));

        var read = RefusedNotGiven.read(
                request,
                List.of(refused(RefusedField.person(0, TaxpayerField.CLAIMS_PROVINCIAL_SPOUSE_AMOUNT))),
                _ -> false);

        assertThat(read.getPeople().getFirst().findClaimsProvincialSpouseAmount())
                .isEmpty();
    }

    /**
     * Each field the calculator refuses (R0's and R1's: its own rules, the engine's s. 118.93 lines and caps, the
     * household's dependant claims, the T1A's, a preceding year's), at the path the refusal shows, each read as not
     * given to another request. The engine's lines are every s. 118.93 line ({@link ClaimsLine}) on either return.
     */
    @Test
    void everyFieldTheCalculatorRefusesHasAReading() {
        var paths = new ArrayList<>(List.of(
                "claimsSpouseAmount",
                "claimsProvincialSpouseAmount",
                "claimsDisabilityAmount",
                "giftsClaimed",
                "giftsMadeByThem",
                "giftsClaimedInYearBefore",
                "estateGifts",
                "netCapitalLossesClaimed",
                "nonCapitalLossesClaimed",
                "netCapitalLossForYearClaimed",
                "capitalLossesTransferred",
                "terminalLossTransferred",
                "rentalTerminalLossTransferred",
                "minimumTaxCarryoverClaimed",
                "foreignNonBusinessIncomeTaxDeducted",
                "foreignTaxCreditClaimed",
                "t1032.splitPensionAmount",
                "rightsOrThingsReturn",
                "rightsOrThingsReturn.claimsSpouseAmount",
                "rightsOrThingsReturn.claimsProvincialSpouseAmount",
                "rightsOrThingsReturn.claims",
                "finalReturnClaims",
                "finalReturnClaims.giftsClaimed",
                "lossCarryback",
                "t3Slips[0].qualifyingPensionIncome",
                "medicalExpenses[0].payerId",
                "medicalExpenses[0].careOrSupervision",
                "medicalExpenses[0].kind"));
        List.of(
                        "disabilityAmount",
                        "disabilityAmountTransferredFromDependant",
                        "allowableMedicalExpenses",
                        "canadaEmploymentAmount",
                        "tuitionAmount",
                        "tuitionTransferredFromChild",
                        "homeBuyersAmount",
                        "adoptionExpenses",
                        "pensionAmount",
                        "cppEiAmounts",
                        "giftsClaimed",
                        "otherPaymentsDeduction",
                        "treatyExemptDeduction",
                        "usSocialSecurityDeduction",
                        "provincialDisabilityAmount",
                        "provincialDisabilityAmountTransferredFromDependant",
                        "provincialAllowableMedicalExpenses",
                        "provincialTuitionAmount",
                        "provincialAdoptionExpenses",
                        "provincialPensionAmount",
                        "provincialCppEiAmounts")
                .forEach(line -> {
                    paths.add("rightsOrThingsReturn.claims." + line);
                    if (!line.equals("giftsClaimed")) {
                        paths.add("finalReturnClaims." + line);
                    }
                });
        List.of(
                        "nonCapitalLossToFirstYear",
                        "nonCapitalLossToSecondYear",
                        "nonCapitalLossToThirdYear",
                        "netCapitalLossToFirstYear",
                        "netCapitalLossToSecondYear",
                        "netCapitalLossToThirdYear")
                .forEach(line -> paths.add("lossCarryback." + line));
        var expected = new ArrayList<String>();
        paths.forEach(path -> expected.add("people[0]." + path));
        expected.addAll(List.of(
                "dependants[0].claims.eligibleDependantClaimantId",
                "dependants[0].claims.rightsOrThingsEligibleDependantClaimantId",
                "dependants[0].claims.provincialEligibleDependantClaimantId",
                "dependants[0].claims.rightsOrThingsProvincialEligibleDependantClaimantId",
                "dependants[0].claims.caregiverClaimantId",
                "dependants[0].claims.disabilityClaimantId",
                "dependants[0].medicalExpenses[0].payerId",
                "dependants[0].medicalExpenses[0].careOrSupervision",
                "dependants[0].medicalExpenses[0].kind"));
        for (var path : List.copyOf(expected)) {
            expected.add("precedingYears[0]." + path);
        }
        var fields = everyField();
        var request = everythingGiven();
        var withPrecedingYear = request.withPrecedingYears(List.of(request));

        assertThat(fields.stream().map(RefusedField::path)).containsExactlyInAnyOrderElementsOf(expected);
        for (var field : fields) {
            assertThat(RefusedNotGiven.read(withPrecedingYear, List.of(refused(field)), _ -> true))
                    .as(field.path())
                    .isNotEqualTo(withPrecedingYear);
        }
    }

    /** A preceding year's refused spouse amount is that year's: it reads nothing of the loss year's entitlement. */
    @Test
    void aPrecedingYearsClaimReadsNoEntitlement() {
        var spouseAmount = RefusedField.person(0, TaxpayerField.CLAIMS_SPOUSE_AMOUNT);

        assertThat(spouseAmount.readsEntitlement()).isTrue();
        assertThat(RefusedField.precedingYear(0, spouseAmount).readsEntitlement())
                .isFalse();
    }

    /** A T1032 refused as missing beside the spouse's is already not given: read as it is. */
    @Test
    void aMissingT1032IsReadAsGiven() {
        var request = everythingGiven();

        assertThat(RefusedNotGiven.read(
                        request, List.of(refused(RefusedField.person(0, TaxpayerField.T1032))), _ -> true))
                .isEqualTo(request);
    }

    /** Every field a refusal can name, the first of each list's, the T1032 missing aside, and a preceding year's. */
    private static List<RefusedField> everyField() {
        var own = new ArrayList<RefusedField.PersonField>();
        Arrays.stream(TaxpayerField.values())
                .filter(f -> f != TaxpayerField.T1032)
                .forEach(own::add);
        for (var claims : ClaimsReturn.values()) {
            for (var line : ClaimsLine.values()) {
                own.add(ReturnLine.of(claims, line));
            }
        }
        own.addAll(List.of(CarrybackLine.values()));
        own.add(T3SlipLine.of(0));
        var dependants = new ArrayList<RefusedField.DependantField>(List.of(DependantClaim.values()));
        for (var fact : MedicalExpenseFact.values()) {
            own.add(MedicalExpenseField.of(0, fact));
            dependants.add(MedicalExpenseField.of(0, fact));
        }
        var fields = new ArrayList<RefusedField>();
        own.forEach(field -> fields.add(RefusedField.person(0, field)));
        dependants.forEach(field -> fields.add(RefusedField.dependant(0, field)));
        for (var field : List.copyOf(fields)) {
            fields.add(RefusedField.precedingYear(0, field));
        }
        return fields;
    }

    /** A request giving every field a refusal can name, none at what it's read as. */
    private static PersonalTaxRequest everythingGiven() {
        var claims = PersonalTaxRequest.SeparateReturnClaims.builder();
        for (var line : ClaimsLine.values()) {
            claims = line.with(claims, Money.of(1));
        }
        var alex = PersonId.of("alex");
        var expense = PersonalTaxRequest.MedicalExpense.builder()
                .payerId(alex)
                .amount(Money.of(100))
                .careOrSupervision(Money.of(10))
                .kind(MedicalExpenseKind.ATTENDANT_OR_NURSING_WITH_DTC)
                .build();
        var separate = PersonalTaxRequest.RightsOrThingsReturn.builder()
                .elected(true)
                .claimsSpouseAmount(true)
                .claimsProvincialSpouseAmount(true)
                .claims(claims.build())
                .build();
        var person = request(separate).getPeople().getFirst().toBuilder()
                .claimsSpouseAmount(true)
                .claimsProvincialSpouseAmount(true)
                .claimsDisabilityAmount(true)
                .giftsClaimed(Money.of(1))
                .giftsMadeByThem(Money.of(1))
                .giftsClaimedInYearBefore(Money.of(1))
                .estateGifts(Money.of(1))
                .netCapitalLossesClaimed(Money.of(1))
                .nonCapitalLossesClaimed(Money.of(1))
                .netCapitalLossForYearClaimed(Money.of(1))
                .capitalLossesTransferred(Money.of(1))
                .terminalLossTransferred(Money.of(1))
                .rentalTerminalLossTransferred(Money.of(1))
                .minimumTaxCarryoverClaimed(Money.of(1))
                .foreignNonBusinessIncomeTaxDeducted(Money.of(1))
                .foreignTaxCreditClaimed(Money.of(1))
                .t1032(PersonalTaxRequest.PensionSplitElection.builder()
                        .splitPensionAmount(Money.of(1))
                        .build())
                .finalReturnClaims(claims.build())
                .lossCarryback(T1ALossCarryback.of(
                        List.of(Money.of(1), Money.of(1), Money.of(1)), List.of(Money.of(1), Money.of(1), Money.of(1))))
                .t3Slips(List.of(T3Slip.builder()
                        .otherIncome(Money.of(10))
                        .qualifyingPensionIncome(Money.of(1))
                        .build()))
                .medicalExpenses(List.of(expense))
                .build();
        return request(null).withPeople(List.of(person)).toBuilder()
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .medicalExpenses(List.of(expense))
                        .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                .eligibleDependantClaimantId(alex)
                                .rightsOrThingsEligibleDependantClaimantId(alex)
                                .provincialEligibleDependantClaimantId(alex)
                                .rightsOrThingsProvincialEligibleDependantClaimantId(alex)
                                .caregiverClaimantId(alex)
                                .disabilityClaimantId(alex)
                                .build())
                        .build()))
                .build();
    }

    private <T, B> void assertEachLineSetsItsField(
            Class<T> type,
            Map<String, BiFunction<B, Money, B>> lines,
            T given,
            Function<T, B> toBuilder,
            Function<B, T> build)
            throws ReflectiveOperationException {
        var fields = Arrays.stream(type.getDeclaredFields())
                .filter(f -> f.getType() == Money.class && !Modifier.isStatic(f.getModifiers()))
                .toList();
        assertThat(lines.keySet())
                .containsExactlyInAnyOrderElementsOf(
                        fields.stream().map(Field::getName).toList());
        for (var field : fields) {
            field.setAccessible(true);
            T nil = build.apply(lines.get(field.getName()).apply(toBuilder.apply(given), Money.ZERO));
            for (var other : fields) {
                other.setAccessible(true);
                assertThat(other.get(nil))
                        .as(field.getName() + " read nil, " + other.getName())
                        .isEqualTo(other.equals(field) ? Money.ZERO : Money.of(1));
            }
        }
    }

    private static List<Refusal> separateReturnClaimsRefused() {
        return List.of(
                refused(RefusedField.person(0, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS_SPOUSE_AMOUNT)),
                refused(RefusedField.person(0, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS_PROVINCIAL_SPOUSE_AMOUNT)),
                refused(RefusedField.person(0, TaxpayerField.RIGHTS_OR_THINGS_CLAIMS)));
    }

    private static Refusal refused(RefusedField field) {
        return Refusal.of(field, "refused");
    }

    private static PersonalTaxRequest request(PersonalTaxRequest.@Nullable RightsOrThingsReturn separate) {
        return PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("alex"))
                        .province(Province.ON)
                        .age(70)
                        .rightsOrThingsReturn(separate)
                        .build()))
                .build();
    }
}
