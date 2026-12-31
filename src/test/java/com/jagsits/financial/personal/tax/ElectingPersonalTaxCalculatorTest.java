package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The calculator's elections written back, on the engine alone (docs/model/personal-tax.md, How it works): given back
 * into the request with the household's claims and child care's first pass's elections, the pure calculator files the
 * returns the electing one did; a request giving every election is the pure calculator's; one leaving an election out
 * is refused by it. Each policy's optimality is {@link ElectingPersonalTaxEngineTest}'s.
 */
class ElectingPersonalTaxCalculatorTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/personal-tax");

    private static final IndexedByYear<TaxTables.Federal> FEDERAL_TAX_TABLES =
            PersonalTaxEngineTestUtils.federalTables();
    private static final ByProvince<ProvincialTax> PROVINCIAL_TAXES = PersonalTaxEngineTestUtils.provincialTaxes();
    private static final ByProvince<ProvincialTrustTax> PROVINCIAL_TRUST_TAXES =
            PersonalTaxEngineTestUtils.provincialTrustTaxes();
    private static final PensionSplitSearch PENSION_SPLIT_SEARCH = PersonalTaxEngineTestUtils.pensionSplitSearch();
    private static final PersonalTaxRules RULES = PersonalTaxEngineTestUtils.rules();
    private static final PayrollDeductionCalculator PAYROLL_DEDUCTIONS =
            PersonalTaxEngineTestUtils.payrollDeductionCalculator();
    private static final TaxPayments TAX_PAYMENTS = PersonalTaxEngineTestUtils.taxPayments();
    private static final PersonalTaxNormalizer NORMALIZER = PersonalTaxEngineTestUtils.normalizer();
    private static final DefaultPersonalTaxEngine ENGINE =
            new DefaultPersonalTaxEngine(FEDERAL_TAX_TABLES, PROVINCIAL_TAXES, PROVINCIAL_TRUST_TAXES, TAX_PAYMENTS);
    private static final DefaultPersonalTaxCalculator SHARED_PURE =
            new DefaultPersonalTaxCalculator(ENGINE, RULES, PAYROLL_DEDUCTIONS, TAX_PAYMENTS, "test");
    private static final ElectingPersonalTaxCalculator SHARED_ELECTING = new ElectingPersonalTaxCalculator(
            SHARED_PURE, new ElectingPersonalTaxEngine(ENGINE, PENSION_SPLIT_SEARCH), RULES);
    private static final Map<String, Optional<PersonalTaxRequest>> REQUEST_CACHE = new java.util.HashMap<>();
    private static final Map<String, Optional<ElectingPersonalTaxCalculator.Written>> WRITTEN_CACHE =
            new java.util.HashMap<>();
    private static final Map<String, Optional<Optimized<PersonalTaxRequest, PersonalTaxResponse>>> OPTIMIZED_CACHE =
            new java.util.HashMap<>();

    private final PersonalTaxRules rules = RULES;
    private final PersonalTaxNormalizer normalizer = NORMALIZER;

    DefaultPersonalTaxCalculator pure;
    ElectingPersonalTaxCalculator electing;

    @BeforeEach
    void calculators() {
        pure = SHARED_PURE;
        electing = SHARED_ELECTING;
    }

    static Stream<String> scenarios() throws IOException {
        try (var dirs = Files.list(SCENARIOS)) {
            return dirs
                    .filter(d -> Files.exists(d.resolve("request.json")))
                    .map(d -> d.getFileName().toString())
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    /** Every election written in and filed on the pure path: the same returns the electing engine filed. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void writtenBackFilesTheSameReturns(String scenario) {
        var written = written(scenario);
        if (written == null) {
            return;
        }
        assertThat(withoutMarginalRates(
                        pure.calculated(written.request(), written.preceding()).response()))
                .isEqualTo(withoutMarginalRates(written.calculated().response()));
    }

    /**
     * The household's elections given back alone, as a filer gives back the response's elections[]: every return as
     * filed, the claims and child care's first pass's chosen again.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void givenBackFilesTheSameReturns(String scenario) {
        var written = written(scenario);
        if (written == null) {
            return;
        }
        var request = written.request().request();
        assertThat(taxes(electing.calculate(request)))
                .isEqualTo(taxes(written.calculated().response()));
    }

    /**
     * What {@code optimized} returns files as the calculator chose: its request, given back as an {@link Elected}, is
     * its result and {@code calculate}'s, child care's first pass included.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void optimizedGivenBackIsItsResult(String scenario) {
        var optimized = optimized(scenario);
        if (optimized == null) {
            return;
        }
        var result = optimized.result();
        var chosen = optimized.request();
        assertThat(optimized.elections()).hasSameSizeAs(ElectingPersonalTaxCalculator.ELECTIONS);
        assertThat(taxes(electing.calculate(chosen))).isEqualTo(taxes(result));
        assertThat(taxes(electing.calculate(java.util.Objects.requireNonNull(request(scenario)))))
                .isEqualTo(taxes(result));
    }

    /**
     * Every election {@code optimized} reports is the field its request has written: the response's elections[] and
     * the request it returns can't disagree.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void electionsReportedAreTheFieldsWritten(String scenario) {
        var optimized = optimized(scenario);
        if (optimized == null) {
            return;
        }
        var written = optimized.request().request();
        for (int i = 0; i < written.getPeople().size(); i++) {
            var w = written.getPeople().get(i);
            for (var reported : optimized.result().people().get(w.getId()).elections()) {
                assertThat(asWritten(reported, written, w))
                        .as(reported.election())
                        .contains(reported);
            }
        }
    }

    /** {@code reported} with its value read from the written request's field it names, the person's {@code w}. */
    private Optional<ElectionMade> asWritten(
            ElectionMade reported, PersonalTaxRequest written, PersonalTaxRequest.Taxpayer w) {
        String name = reported.election();
        Function<Optional<Money>, Optional<ElectionMade>> amount =
                m -> m.map(a -> reported.toBuilder().amount(a).option(null).build());
        Function<Optional<String>, Optional<ElectionMade>> option =
                o -> o.map(a -> reported.toBuilder().option(a).amount(null).build());
        Function<Optional<Boolean>, Optional<ElectionMade>> claimed = c -> option.apply(
                c.map(b -> b ? ElectingPersonalTaxCalculator.CLAIMED : ElectingPersonalTaxCalculator.NOT_CLAIMED));
        Function<Function<PersonalTaxRequest.Dependant.Claims, Optional<PersonId>>, Optional<ElectionMade>> naming =
                field -> {
                    var option0 = reported.option();
                    if (option0 == null || !option0.startsWith("dependants[")) {
                        return Optional.empty();
                    }
                    int k = Integer.parseInt(option0.substring("dependants[".length(), option0.length() - 1));
                    var claimant = written.getDependants().get(k).findClaims().flatMap(field);
                    return option.apply(claimant.filter(w.getId()::equals).map(_ -> option0));
                };
        var province = w.getProvince();
        var finalClaims = w.findFinalReturnClaims();
        var carryback = w.findLossCarryback();
        if (ElectingPersonalTaxCalculator.NON_CAPITAL_CARRY_BACKS.contains(name)) {
            int k = ElectingPersonalTaxCalculator.NON_CAPITAL_CARRY_BACKS.indexOf(name);
            return amount.apply(carryback.map(l -> l.nonCapitalLosses().get(k)));
        }
        if (ElectingPersonalTaxCalculator.NET_CAPITAL_CARRY_BACKS.contains(name)) {
            int k = ElectingPersonalTaxCalculator.NET_CAPITAL_CARRY_BACKS.indexOf(name);
            return amount.apply(carryback.map(l -> l.netCapitalLosses().get(k)));
        }
        for (boolean rightsOrThings : new boolean[] {false, true}) {
            String prefix = rightsOrThings ? ElectingPersonalTaxCalculator.RIGHTS_OR_THINGS + ", " : "";
            if (name.equals(prefix + rules.provincialFormLines(province, PersonalTaxRules.LikeCredit.SPOUSE_AMOUNT))) {
                return claimed.apply(w.findClaimsProvincialSpouseAmount(rightsOrThings));
            }
            if (name.equals(prefix
                    + rules.provincialFormLines(province, PersonalTaxRules.LikeCredit.ELIGIBLE_DEPENDANT_AMOUNT))) {
                return naming.apply(
                        rightsOrThings
                                ? PersonalTaxRequest.Dependant.Claims
                                        ::findRightsOrThingsProvincialEligibleDependantClaimantId
                                : PersonalTaxRequest.Dependant.Claims::findProvincialEligibleDependantClaimantId);
            }
        }
        var separateClaims = w.findRightsOrThingsReturn().flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims);
        for (boolean rightsOrThings : new boolean[] {false, true}) {
            String prefix = rightsOrThings ? ElectingPersonalTaxCalculator.RIGHTS_OR_THINGS + ", " : "";
            var claims = rightsOrThings ? separateClaims : finalClaims;
            for (var line : ListedLine.values()) {
                if (name.equals(prefix + line.federalName())) {
                    return amount.apply(claims.flatMap(line::federal));
                }
                if (electing.listedProvincial(province, line)
                        .filter(provincial -> name.equals(prefix + provincial))
                        .isPresent()) {
                    return amount.apply(claims.flatMap(line::provincial));
                }
            }
        }
        return switch (name) {
            case ElectingPersonalTaxCalculator.SPLIT_PENSION_AMOUNT ->
                amount.apply(w.findT1032().map(PersonalTaxRequest.PensionSplitElection::getSplitPensionAmount));
            case ElectingPersonalTaxCalculator.FOREIGN_TAX_DEDUCTION ->
                amount.apply(w.findForeignNonBusinessIncomeTaxDeducted());
            case ElectingPersonalTaxCalculator.RIGHTS_OR_THINGS ->
                option.apply(w.findRightsOrThingsReturn().map(r -> r.isElected() ? "ELECTED" : "NOT_ELECTED"));
            case ElectingPersonalTaxCalculator.NET_CAPITAL_LOSSES -> amount.apply(w.findNetCapitalLossesClaimed());
            case ElectingPersonalTaxCalculator.NET_CAPITAL_LOSS_FOR_YEAR ->
                amount.apply(w.findNetCapitalLossForYearClaimed());
            case ElectingPersonalTaxCalculator.NON_CAPITAL_LOSSES -> amount.apply(w.findNonCapitalLossesClaimed());
            case ElectingPersonalTaxCalculator.MINIMUM_TAX_CARRYOVER ->
                amount.apply(w.findMinimumTaxCarryoverClaimed());
            case ElectingPersonalTaxCalculator.FOREIGN_TAX_CREDIT -> amount.apply(w.findForeignTaxCreditClaimed());
            case ElectingPersonalTaxCalculator.GIFTS -> amount.apply(w.findGiftsClaimed());
            case ElectingPersonalTaxCalculator.GIFTS_CARRIED_BACK -> amount.apply(w.findGiftsClaimedInYearBefore());
            case ReturnRules.SEPARATE_RETURN_GIFTS ->
                amount.apply(separateClaims.flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed));
            case ElectingPersonalTaxCalculator.SPOUSE_AMOUNT -> claimed.apply(w.findClaimsSpouseAmount());
            case ElectingPersonalTaxCalculator.ELIGIBLE_DEPENDANT_AMOUNT ->
                naming.apply(PersonalTaxRequest.Dependant.Claims::findEligibleDependantClaimantId);
            case ElectingPersonalTaxCalculator.CAREGIVER_AMOUNT_FOR_CHILDREN,
                    ElectingPersonalTaxCalculator.CAREGIVER_AMOUNT_FOR_ADULTS ->
                naming.apply(PersonalTaxRequest.Dependant.Claims::findCaregiverClaimantId);
            case ElectingPersonalTaxCalculator.DISABILITY_AMOUNT_TRANSFERRED ->
                naming.apply(PersonalTaxRequest.Dependant.Claims::findDisabilityClaimantId);
            default -> throw new AssertionError("An election the test doesn't read: " + name);
        };
    }

    @Test
    void electionsOfARequestAppliedToItGiveItBack() {
        var request = request("wire-contract-separate-return");
        assertThat(request).isNotNull();
        var chosen = electing.optimized(request).request().request();
        var elections = PersonalTaxElections.of(chosen);
        assertThat(elections.getPeople()).hasSameSizeAs(request.getPeople());
        assertThat(elections.applyTo(request)).isEqualTo(chosen);
        assertThat(PersonalTaxElections.of(request).applyTo(request)).isEqualTo(request);
    }

    /** A complete request's elections, applied to it with them left out, give it back; their JSON does too. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void completeRequestsElectionsApplyBack(String scenario) throws JacksonException {
        var written = written(scenario);
        if (written == null) {
            return;
        }
        var complete = written.request().request();
        var elections = PersonalTaxElections.of(complete);
        assertThat(elections.applyTo(stripped(complete))).isEqualTo(complete);
        assertThat(JSON.readValue(JSON.writeValueAsString(elections), PersonalTaxElections.class))
                .isEqualTo(elections);
    }

    private static PersonalTaxRequest stripped(PersonalTaxRequest request) {
        return request.withPeople(request.getPeople().stream()
                        .map(p -> p.withT1032(null)
                                .withForeignNonBusinessIncomeTaxDeducted(null)
                                .withForeignTaxCreditClaimed(null)
                                .withNetCapitalLossesClaimed(null)
                                .withNonCapitalLossesClaimed(null)
                                .withMinimumTaxCarryoverClaimed(null)
                                .withGiftsClaimed(null)
                                .withClaimsSpouseAmount(null)
                                .withClaimsProvincialSpouseAmount(null)
                                .withRightsOrThingsReturn(null)
                                .withFinalReturnClaims(null)
                                .withLossCarryback(null))
                        .toList())
                .withDependants(request.getDependants().stream()
                        .map(d -> d.withClaims(null))
                        .toList());
    }

    /**
     * A request giving every election the household makes is the pure calculator's with the claims chosen for it, and
     * names none chosen.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void completeRequestIsThePureCalculators(String scenario) {
        var optimized = optimized(scenario);
        if (optimized == null) {
            return;
        }
        // The request returned: the written one with the lines s. 118.93's convention filled beside claims given.
        var request = optimized.request().request();
        var response = electing.calculate(request);
        var again = electing.written(request);
        assertThat(taxes(response))
                .isEqualTo(taxes(
                        pure.calculated(Elected.of(request, ElectingPersonalTaxCalculator.ELECTIONS), again.preceding())
                                .response()));
        assertThat(response.people().values().stream()
                        .flatMap(p -> p.elections().stream())
                        .map(e -> e.election()))
                .doesNotContain(
                        ElectingPersonalTaxCalculator.SPLIT_PENSION_AMOUNT,
                        ElectingPersonalTaxCalculator.RIGHTS_OR_THINGS,
                        ListedLine.DISABILITY.federalName(),
                        ElectingPersonalTaxCalculator.FOREIGN_TAX_DEDUCTION);
    }

    /**
     * s. 111(1.1)(a): a 2024 net capital loss carried in at its half, the year's inclusion rate raised to two thirds:
     * the claim left out is written as all of the pool at the year's rate, which the gains can take.
     */
    @Test
    void netCapitalLossesClaimWrittenAtTheYearsRate() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2026))
                                .rate(Rate.of(BigDecimal.valueOf(2).divide(BigDecimal.valueOf(3), Money.MC)))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("sam"))
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .sharesGainOrLoss(Money.of("30000"))
                        .netCapitalLosses(Map.of(Year.of(2024), Money.of("3000")))
                        .build()))
                .build());
        var optimized = electing.optimized(request);
        var sam = optimized.request().request().getPeople().getFirst();

        assertThat(sam.findNetCapitalLossesClaimed()).contains(Money.of("4000.00"));
        assertThat(taxes(electing.calculate(optimized.request()))).isEqualTo(taxes(optimized.result()));
    }

    @Test
    void separateReturnsGiftsWrittenOnTheFinalReturnsOwnLine() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("8000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("sam"))
                        .province(Province.ON)
                        .age(60)
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build());
        var optimized = electing.optimized(request);
        var written = optimized.request().request();
        var sam = written.getPeople().getFirst();

        assertThat(sam.findGiftsClaimed()).isPresent();
        assertThat(sam.findFinalReturnClaims().flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed))
                .isEmpty();
        // The separate return's own line, as it claimed them.
        assertThat(sam.findRightsOrThingsReturn()
                        .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed))
                .contains(optimized
                        .result()
                        .people()
                        .get(PersonId.of("sam"))
                        .tax()
                        .findRightsOrThingsDonations()
                        .orElse(Money.ZERO));
        assertThat(electing.optimized(written).request().request()).isEqualTo(written);
        assertThat(withoutMarginalRates(electing.calculate(optimized.request())))
                .isEqualTo(withoutMarginalRates(optimized.result()));
        // The other field the gifts could go on, the final return's s. 118.93 claims, the request refuses.
        var onFinalReturnClaims = written.withPeople(List.of(sam.withGiftsClaimed(null)
                .withFinalReturnClaims(sam
                        .findFinalReturnClaims()
                        .orElseGet(() -> PersonalTaxRequest.SeparateReturnClaims.builder()
                                .build())
                        .toBuilder()
                        .giftsClaimed(sam.findGiftsClaimed().orElseThrow())
                        .build())));
        assertThatThrownBy(() -> electing.calculate(onFinalReturnClaims))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("finalReturnClaims.giftsClaimed");
    }

    /**
     * The separate return's gifts are the legal representative's to split with the final return's (s. 118.93): the
     * pure path, given the final return's claim and not the separate return's, refuses it rather than file a default.
     */
    @Test
    void separateReturnsGiftsLeftOutRefusedOnThePurePath() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("8000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("sam"))
                        .province(Province.ON)
                        .age(60)
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build());
        var written = electing.optimized(request).request().request();
        var sam = written.getPeople().getFirst();
        var separate = sam.findRightsOrThingsReturn().orElseThrow();
        var claims = separate.findClaims().orElseThrow();
        assertThat(claims.findGiftsClaimed())
                .hasValueSatisfying(g -> assertThat(g.isPositive()).isTrue());
        var leftOut = written.withPeople(List.of(sam.withRightsOrThingsReturn(separate.toBuilder()
                .claims(claims.toBuilder().giftsClaimed(null).build())
                .build())));

        assertThatThrownBy(() -> electing.calculate(Elected.of(leftOut, ElectingPersonalTaxCalculator.ELECTIONS)))
                .isInstanceOf(ElectionNotGiven.class)
                .extracting(e -> ((ElectionNotGiven) e).formLine())
                .isEqualTo(ReturnRules.SEPARATE_RETURN_GIFTS);
        // Chosen, the same as the separate return's claim written back.
        assertThat(taxes(electing.calculate(leftOut))).isEqualTo(taxes(electing.calculate(written)));
    }

    /**
     * The separate return's gifts claim chosen is reported among the elections made, as written back, so the response's
     * elections[] gives every field the request returned writes; given, it's not reported.
     */
    @Test
    void separateReturnsGiftsChosenAreReportedAsWrittenBack() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("8000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("sam"))
                        .province(Province.ON)
                        .age(60)
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build());
        var written = electing.optimized(request).request().request();
        Money claimed = written.getPeople()
                .getFirst()
                .findRightsOrThingsReturn()
                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                .orElseThrow();

        assertThat(electing.calculate(request).people().get(PersonId.of("sam")).elections())
                .filteredOn(e -> e.election().equals(ReturnRules.SEPARATE_RETURN_GIFTS))
                .singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(claimed));
        assertThat(electing.calculate(written).people().get(PersonId.of("sam")).elections())
                .noneMatch(e -> e.election().equals(ReturnRules.SEPARATE_RETURN_GIFTS));
    }

    @Test
    void sharedAmountsChosenAreReportedAsWrittenBack() {
        for (var medical : List.of("0", "4000")) {
            var medicalEntry = Money.of(medical).isPositive()
                    ? List.of(PersonalTaxRequest.MedicalExpense.builder()
                            .payerId(PersonId.of("sam"))
                            .amount(Money.of(medical))
                            .build())
                    : List.<PersonalTaxRequest.MedicalExpense>of();
            var request = normalizer.normalize(PersonalTaxRequest.builder()
                    .year(Year.of(2026))
                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                            .id(PersonId.of("sam"))
                            .province(Province.ON)
                            .age(60)
                            .disability(true)
                            .medicalExpenses(medicalEntry)
                            .interestAndInvestmentIncome(Money.of("30000"))
                            .dateOfDeath(LocalDate.parse("2026-06-30"))
                            .employmentIncomeOwedAtDeath(Money.of("20000"))
                            .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                    .build())
                            .build()))
                    .build());
            var written = electing.written(request);
            var claims = written.request()
                    .request()
                    .getPeople()
                    .getFirst()
                    .findFinalReturnClaims()
                    .orElseThrow();
            var reported = electing.calculate(request).people().get(PersonId.of("sam")).elections().stream()
                    .filter(e -> e.election().startsWith(ElectingPersonalTaxCalculator.SHARED_AMOUNTS))
                    .collect(java.util.stream.Collectors.toMap(e -> e.election(), e -> e.amount()));
            var expected = new java.util.HashMap<String, Money>();
            for (var line : ListedLine.values()) {
                line.federal(claims).ifPresent(a -> expected.put(line.federalName(), a));
                electing.listedProvincial(Province.ON, line)
                        .ifPresent(name -> line.provincial(claims).ifPresent(a -> expected.put(name, a)));
            }
            assertThat(reported).as(medical).containsExactlyInAnyOrderEntriesOf(expected);
            Money fedDis = claims.findDisabilityAmount()
                    .orElse(Money.ZERO)
                    .plus(claims.findDisabilityAmountTransferredFromDependant().orElse(Money.ZERO));
            assertThat(fedDis.isPositive()).isTrue();
            assertThat(taxes(electing.calculate(written.request().request())))
                    .isEqualTo(taxes(written.calculated().response()));
        }
    }

    /**
     * Every line s. 118.93 lists that the request leaves out, on both returns, is an election in the response, its
     * amount the line as filed (the separate return's named with "ITA s. 70(2), " before it): with neither return's
     * claims given (the calculator's split), the final return's given alone and the separate return's given in part
     * (the convention's fill: the rest of one return's total). The request returned gives each of them, and the
     * elections given back as both returns' claims file the same. Sam, 66, disabled, $15,000 of salary (six pensionable
     * months), $20,000 of RRIF payments, $30,000 of interest and $4,000 of medical expenses, dies June 30, 2026, owed
     * $20,000 of salary, the separate return elected.
     */
    @Test
    void everyListedLineLeftOutIsReportedAndFilesTheSameGivenBack() {
        var finalGiven = PersonalTaxRequest.SeparateReturnClaims.builder()
                .disabilityAmount(Money.ZERO)
                .provincialDisabilityAmount(Money.ZERO)
                .allowableMedicalExpenses(Money.ZERO)
                .provincialAllowableMedicalExpenses(Money.ZERO)
                .build();
        var separateGiven = PersonalTaxRequest.SeparateReturnClaims.builder()
                .allowableMedicalExpenses(Money.of("500"))
                .provincialAllowableMedicalExpenses(Money.of("500"))
                .build();
        var givens = new ArrayList<List<PersonalTaxRequest.@Nullable SeparateReturnClaims>>();
        givens.add(java.util.Arrays.asList(null, null));
        givens.add(java.util.Arrays.asList(finalGiven, null));
        givens.add(java.util.Arrays.asList(finalGiven, separateGiven));
        String onSeparate = ElectingPersonalTaxCalculator.RIGHTS_OR_THINGS + ", ";
        for (var given : givens) {
            var request = samDying(given.get(0), given.get(1));
            var person = electing.calculate(request).people().get(PersonId.of("sam"));
            var tax = person.tax();
            var reported = new java.util.HashMap<String, Money>();
            person.elections().stream()
                    .filter(e -> e.election().contains(ElectingPersonalTaxCalculator.SHARED_AMOUNTS))
                    .forEach(e -> reported.put(e.election(), e.amount()));
            var finalFiled = ListedLine.asFiled(tax.federalCredits(), tax.provincial());
            var separateFiled = ListedLine.asFiled(
                    tax.findRightsOrThingsCredits().orElseThrow(),
                    java.util.Objects.requireNonNull(tax.rightsOrThingsProvincial()));
            var expected = new java.util.HashMap<String, Money>();
            var finalBack =
                    given.get(0) == null ? PersonalTaxRequest.SeparateReturnClaims.builder() : given.get(0).toBuilder();
            var separateBack =
                    given.get(1) == null ? PersonalTaxRequest.SeparateReturnClaims.builder() : given.get(1).toBuilder();
            for (var line : ListedLine.values()) {
                var names = new ArrayList<String>();
                names.add(line.federalName());
                electing.listedProvincial(Province.ON, line).ifPresent(names::add);
                for (int i = 0; i < names.size(); i++) {
                    boolean onT1 = i == 0;
                    for (boolean separate : List.of(false, true)) {
                        var g = given.get(separate ? 1 : 0);
                        var filed = separate ? separateFiled : finalFiled;
                        if (g == null || (onT1 ? line.federal(g) : line.provincial(g)).isEmpty()) {
                            Money amount = (onT1 ? line.federal(filed) : line.provincial(filed)).orElseThrow();
                            expected.put((separate ? onSeparate : "") + names.get(i), amount);
                            var back = separate ? separateBack : finalBack;
                            if (onT1) {
                                line.setFederal(back, amount);
                            } else {
                                line.setProvincial(back, amount);
                            }
                        }
                    }
                }
            }

            assertThat(reported).as("%s", given).containsExactlyInAnyOrderEntriesOf(expected);
            var returned =
                    electing.optimized(request).request().request().getPeople().getFirst();
            assertThat(returned.findFinalReturnClaims()).as("%s", given).contains(finalBack.build());
            assertThat(returned.findRightsOrThingsReturn().flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims))
                    .as("%s", given)
                    .contains(separateBack.build());
            assertThat(taxes(electing.calculate(samDying(finalBack.build(), separateBack.build()))))
                    .as("%s", given)
                    .isEqualTo(taxes(electing.calculate(request)));
        }
    }

    private PersonalTaxRequest samDying(
            PersonalTaxRequest.@Nullable SeparateReturnClaims finalClaims,
            PersonalTaxRequest.@Nullable SeparateReturnClaims separateClaims) {
        return normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("sam"))
                        .province(Province.ON)
                        .age(66)
                        .disability(true)
                        .employmentIncome(Money.of("15000"))
                        .pensionableEarnings(Money.of("15000"))
                        .pensionableMonths(6)
                        .rrifPayments(Money.of("20000"))
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(PersonId.of("sam"))
                                .amount(Money.of("4000"))
                                .build()))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .finalReturnClaims(finalClaims)
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(separateClaims)
                                .build())
                        .build()))
                .build());
    }

    /**
     * A couple's claims chosen: the spouse amount on each return, claimed or not, and their infirm child's caregiver
     * and disability amounts on one claimant's entries, as the returns file them.
     */
    @Test
    void claimantsChosenAreReportedOnTheirOwnEntries() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .people(List.of(
                        earner("alex", "90000").toBuilder().supportsSpouse(true).build(), earner("sam", "4000")))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(10)
                        .infirm(true)
                        .disabilityTaxCredit(true)
                        .build()))
                .build());
        var people = electing.calculate(request).people();
        var alex = options(people.get(PersonId.of("alex")));
        var sam = options(people.get(PersonId.of("sam")));
        assertThat(alex)
                .containsEntry(ElectingPersonalTaxCalculator.SPOUSE_AMOUNT, ElectingPersonalTaxCalculator.CLAIMED);
        assertThat(sam)
                .containsEntry(ElectingPersonalTaxCalculator.SPOUSE_AMOUNT, ElectingPersonalTaxCalculator.NOT_CLAIMED);
        var child = Map.of(
                ElectingPersonalTaxCalculator.CAREGIVER_AMOUNT_FOR_CHILDREN, "dependants[0]",
                ElectingPersonalTaxCalculator.DISABILITY_AMOUNT_TRANSFERRED, "dependants[0]");
        assertThat(alex.entrySet().containsAll(child.entrySet())
                        != sam.entrySet().containsAll(child.entrySet()))
                .isTrue();
        var claimant = alex.containsKey(ElectingPersonalTaxCalculator.DISABILITY_AMOUNT_TRANSFERRED)
                ? people.get(PersonId.of("alex"))
                : people.get(PersonId.of("sam"));
        assertThat(claimant.tax().federalCredits().dependantDisability().isPositive())
                .isTrue();
    }

    /**
     * A survivor supporting their spouse and claiming the amount for an eligible dependant for their child: Ontario's
     * own choice between s. 9(3) and s. 9(4) is reported (the spouse amount not claimed, the child claimed).
     */
    @Test
    void provincialChoiceIsReported() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        earner("alex", "60000").toBuilder().supportsSpouse(true).build(),
                        earner("sam", "5000").toBuilder()
                                .dateOfDeath(java.time.LocalDate.parse("2026-06-30"))
                                .build()))
                .dependants(
                        List.of(PersonalTaxRequest.Dependant.builder().age(8).build()))
                .build());
        var elections = options(electing.calculate(request).people().get(PersonId.of("alex")));
        assertThat(elections)
                .containsEntry(ElectingPersonalTaxCalculator.ELIGIBLE_DEPENDANT_AMOUNT, "dependants[0]")
                .containsEntry(
                        rules.provincialFormLines(Province.ON, PersonalTaxRules.LikeCredit.SPOUSE_AMOUNT),
                        ElectingPersonalTaxCalculator.NOT_CLAIMED)
                .containsEntry(
                        rules.provincialFormLines(Province.ON, PersonalTaxRules.LikeCredit.ELIGIBLE_DEPENDANT_AMOUNT),
                        "dependants[0]");
    }

    /**
     * A small loss carried back as {@link PersonalTaxPolicy.LossCarryBack#MOST_TAX_A_DOLLAR_FIRST} chooses it, against
     * every split of it over the three years filed in $500 steps given as T1A lines: none gives back more tax. Each
     * year's income is taxed at a rate of its own, one year (2027's) at a higher one a dollar than the others.
     */
    @Test
    void carryBackChosenGivesBackAsMuchAsAnySplit() {
        Money unit = Money.of(500);
        var chosen = electing.calculate(carryingBack(null));
        Money chosenChange = taxChange(chosen);
        assertThat(chosenChange.isNegative()).isTrue();
        assertThat(chosen.carriedForward().lossCarrybacks().get(ALEX).nonCapitalLoss())
                .isEqualTo(unit.times(3));
        for (int first = 0; first <= 3; first++) {
            for (int second = 0; first + second <= 3; second++) {
                var lines = List.of(unit.times(first), unit.times(second), unit.times(3 - first - second));
                var given = electing.calculate(carryingBack(T1ALossCarryback.of(lines, ZEROS)));
                assertThat(chosenChange.isGreaterThan(taxChange(given)))
                        .as("split %s", lines)
                        .isFalse();
            }
        }
        assertThat(chosen.people().get(ALEX).elections())
                .anySatisfy(e -> assertThat(e.election()).isEqualTo("T1A line 66270"))
                .anySatisfy(e -> assertThat(e.policy())
                        .isEqualTo(PersonalTaxPolicy.LossCarryBack.MOST_TAX_A_DOLLAR_FIRST.name()));
    }

    /**
     * s. 152(6)(c) with s. 118.61(1): a carry-back to 2025 frees the tuition 2025 claimed, and 2026, reworked with the
     * unused tuition 2025 then leaves, claims it. Alex, alone in Ontario, has $20,000 of interest in 2025 and $10,000
     * of tuition carried in: the federal tax, 14.5% of $20,000 less the basic personal amount's 14.5% of $16,129, takes
     * $3,871 of it, $6,129 carried to 2026; Ontario's, 5.05% of $20,000 less 5.05% of $12,747 ($366.28), less the tax
     * reduction's $588 less that ($221.72), is $144.56 (no LIFT credit: no employment income). 2027's $3,871
     * non-capital loss carried to 2025 leaves $16,129 of taxable income: no federal tax for the tuition to take, all
     * $10,000 going on, and an Ontario tax of $170.79 the reduction takes whole, $144.56 less. 2026 ($40,000 of
     * interest, room for $23,548 of tuition past its basic personal amount) claims the $3,871 more at 14%: $541.94 less
     * tax. Worked before the run but for 2025's Ontario tax, first taken as nil by a LIFT credit that needs employment
     * income.
     */
    @Test
    void carryBackReworksTheLaterYearWithTheTuitionItFrees() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(earner("alex", "0").toBuilder()
                        .rentalIncome(Money.of("-3871"))
                        .lossCarryback(T1ALossCarryback.of(List.of(Money.ZERO, Money.of(3871), Money.ZERO), ZEROS))
                        .build()))
                .precedingYears(List.of(
                        PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(earner("alex", "40000").toBuilder()
                                        .tuitionCarriedForward(Money.of(6129))
                                        .build()))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2025))
                                .people(List.of(earner("alex", "20000").toBuilder()
                                        .tuitionCarriedForward(Money.of(10000))
                                        .build()))
                                .build()))
                .build());
        var response = electing.calculate(request);
        assertThat(response.precedingYears())
                .extracting(PersonalTaxResponse.ReassessedYear::year)
                .containsExactly(Year.of(2026), Year.of(2025));
        assertThat(response.precedingYears().get(0).people().get(ALEX).taxChange())
                .isEqualTo(Money.of("-541.94"));
        assertThat(response.precedingYears().get(1).people().get(ALEX).taxChange())
                .isEqualTo(Money.of("-144.56"));
    }

    /**
     * A preceding year's filing whose search stopped short (child care's elections, here given to every filing of it)
     * reaches the reassessment's warnings once a year, though the year is filed as last assessed and again: 2027's
     * $3,871 loss carried to 2025 reworks 2025 and 2026 (carryBackReworksTheLaterYearWithTheTuitionItFrees).
     */
    @Test
    void precedingYearsStoppedShortReachTheReassessmentOnce() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(earner("alex", "0").toBuilder()
                        .rentalIncome(Money.of("-3871"))
                        .lossCarryback(T1ALossCarryback.of(List.of(Money.ZERO, Money.of(3871), Money.ZERO), ZEROS))
                        .build()))
                .precedingYears(List.of(
                        PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(earner("alex", "40000").toBuilder()
                                        .tuitionCarriedForward(Money.of(6129))
                                        .build()))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2025))
                                .people(List.of(earner("alex", "20000").toBuilder()
                                        .tuitionCarriedForward(Money.of(10000))
                                        .build()))
                                .build()))
                .build());
        Function<Year, Warning> childCare = year -> Solver.CHILD_CARE.notSettled(
                year,
                List.of(ALEX),
                Convergence.builder()
                        .measure(Convergence.Measure.NO_CHANGE)
                        .steps(2)
                        .limit(2)
                        .missed(Money.CENT)
                        .build());
        var session = new PrecedingYears.Session(
                request,
                year -> {
                    var filed = electing.calculate(year);
                    var warnings = new ArrayList<>(filed.warnings());
                    warnings.add(childCare.apply(year.getYear()));
                    return filed.withWarnings(warnings);
                },
                rules);

        var applied = session.reassess(
                Map.of(ALEX, request.getPeople().getFirst().findLossCarryback().orElseThrow()), null);

        assertThat(applied.unsettled())
                .containsExactlyInAnyOrder(childCare.apply(Year.of(2026)), childCare.apply(Year.of(2025)));
    }

    /**
     * s. 152(6)(c) with s. 118.61(1)'s A: the loss year carries in the unused tuition the year before it leaves as
     * reassessed. Alex, alone in Ontario, has $20,000 of taxable capital gains in 2026 and $10,000 of tuition carried
     * in: the federal tax, 14% of $20,000 less the basic personal amount's 14% of $16,452 ($496.72), takes $3,548 of
     * it, $6,452 carried to 2027. In 2027 (its published amounts) Alex has $30,000 of interest and a $3,548 net
     * capital loss (half of $7,096), carried back to 2026: its taxable income falls to $16,452, no federal tax for the
     * tuition to take, all $10,000 going on, and Ontario's tax, 5.05% of $16,452 less 5.05% of $12,989 ($174.89),
     * within the tax reduction's $600, is nil, $108.12 less (5.05% of $20,000 less $655.94 is $354.06, less the
     * reduction's $245.94). 2027, filed with $10,000 of tuition carried in rather than $6,452, claims the $3,548 more
     * at 14% ($13,121 of room past its $16,879 basic personal amount): $496.72 less federal tax, $436.94 rather than
     * $933.66. Ontario reads no federal tuition: 5.05% of $30,000 less $669.68 (5.05% of $13,261), no reduction, and
     * the $300 health premium, $1,145.32. Worked before the run on 2026's amounts, and again on 2027's when they were
     * published (2026-12-16).
     */
    @Test
    void carryBackFilesTheLossYearWithTheTuitionTheYearBeforeFrees() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(earner("alex", "30000").toBuilder()
                        .slipCapitalGains(Money.of("-7096"))
                        .tuitionCarriedForward(Money.of(6452))
                        .lossCarryback(T1ALossCarryback.of(ZEROS, List.of(Money.of(3548), Money.ZERO, Money.ZERO)))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(earner("alex", "0").toBuilder()
                                .slipCapitalGains(Money.of(40000))
                                .tuitionCarriedForward(Money.of(10000))
                                .build()))
                        .build()))
                .build());
        var response = electing.calculate(request);
        assertThat(response.precedingYears())
                .extracting(PersonalTaxResponse.ReassessedYear::year)
                .containsExactly(Year.of(2026));
        assertThat(response.precedingYears().get(0).people().get(ALEX).taxChange())
                .isEqualTo(Money.of("-108.12"));
        var alex = response.people().get(ALEX).tax();
        assertThat(alex.netFederalTax()).isEqualTo(Money.of("436.94"));
        assertThat(alex.totalTax()).isEqualTo(Money.of("1582.26"));
        assertThat(response.carriedForward().tuition().getOrDefault(ALEX, Money.ZERO))
                .isEqualTo(Money.ZERO);
    }

    /**
     * {@link PersonalTaxPolicy.GiftsCarriedBack#YEAR_OF_DEATH_FIRST}, what it promises, on the engine alone:
     * the year before's line 34000 as reassessed is the least cent leaving its regular federal tax nil, raised past it
     * by the gifts the year of death leaves, which are lost, to the least cent leaving its tax (federal and provincial)
     * least (docs/model/personal-tax.md, Conventions, Gifts claimed at a death), or all it may claim (its limit, all of
     * net income, or its pool); the year of death's line 34000 is what it is with nothing
     * carried back; and the household's tax over both years is no more than with nothing carried back. Alex, alone,
     * dies in 2026 with $40,000 of interest and {@code gifts} of their own; 2025 had {@code income} of interest and
     * $5,000 of own gifts, all claimed.
     */
    @ParameterizedTest
    @CsvSource({"90000, 120000", "30000, 120000", "200000, 30000", "90000, 400000"})
    void giftsCarriedBackFillTheYearBeforesFederalTaxFromWhatTheYearOfDeathLeaves(String gifts, String income) {
        var yearBefore = earner("alex", income).toBuilder()
                .ownGifts(Money.of(5000))
                .giftsClaimed(Money.of(5000))
                .build();
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(earner("alex", "40000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .ownGifts(Money.of(gifts))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(yearBefore))
                        .build()))
                .build());
        var optimized = electing.optimized(request);
        var chosen = optimized.request().request();
        Money claim = chosen.getPeople().get(0).findGiftsClaimedInYearBefore().orElseThrow();
        var withNone =
                request.withPeople(List.of(request.getPeople().get(0).withGiftsClaimedInYearBefore(Money.of(5000))));
        var none = electing.calculate(withNone);
        var carried = optimized.result();

        // The year of death's claim stands.
        assertThat(carried.people().get(ALEX).tax().findAllowableDonations())
                .isEqualTo(none.people().get(ALEX).tax().findAllowableDonations());
        // The household's tax over both years is no more.
        Money before = carried.precedingYears().isEmpty()
                ? Money.ZERO
                : carried.precedingYears().getFirst().people().get(ALEX).taxChange();
        assertThat(carried.people().get(ALEX).tax().totalTax().plus(before))
                .isLessThanOrEqualTo(none.people().get(ALEX).tax().totalTax());
        // The year before, as the reassessment files it: its own gifts and those the year of death leaves in the pool.
        Money left = none.carriedForward()
                .ownDonations()
                .getOrDefault(ALEX, Map.of())
                .getOrDefault(Year.of(2026), Money.ZERO);
        Function<Money, PersonalTax> filed = c -> electing.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(yearBefore.toBuilder()
                                .diesNextYear(true)
                                .ownGiftsCarriedForward(Map.of(Year.of(2026), left))
                                .giftsClaimed(c)
                                .build()))
                        .build()))
                .people()
                .get(ALEX)
                .tax();
        Money whole = Money.of(5000).plus(left).min(Money.of(income));
        assertThat(claim).isGreaterThanOrEqualTo(Money.of(5000));
        if (claim.isLessThan(whole) && claim.isGreaterThan(Money.of(5000))) {
            assertThat(filed.apply(claim).netFederalTax()).isEqualTo(Money.ZERO);
            assertThat(filed.apply(claim.minus(Money.CENT)).totalTax())
                    .isGreaterThan(filed.apply(claim).totalTax());
            assertThat(filed.apply(claim.plus(Money.DOLLAR).min(whole)).totalTax())
                    .isEqualTo(filed.apply(claim).totalTax());
        } else if (claim.equals(Money.of(5000))) {
            assertThat(left.isZero() || filed.apply(claim).netFederalTax().isZero())
                    .isTrue();
        } else {
            assertThat(claim).isEqualTo(whole);
        }
    }

    /**
     * s. 118.1(1) "total charitable gifts": a gift counts "to the extent it is not otherwise included in determining an
     * amount that is deducted ... for any taxation year", and the earlier gifts the year of death's claim took stay
     * with it (s. 118.1(2.1)). Alex dies in 2026 with $3,000 of their own gifts and claims $8,000 (given): the $5,000
     * of 2023 gifts carried in, then the $3,000. 2025 left those 2023 gifts unclaimed. The year before may take only
     * Alex's $3,000 (the 2023 gifts are the year of death's): $3,000 goes back, the year of death's claim cut to
     * $5,000, its 2023 gifts kept; $6,000 is refused with the $3,000 it may take. Worked before the run.
     */
    @Test
    void theYearBeforeTakesNoGiftTheYearOfDeathClaimed() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donationsCarriedForward(Map.of(Year.of(2023), Money.of(5000)))
                .people(List.of(earner("alex", "40000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .ownGifts(Money.of(3000))
                        .giftsClaimed(Money.of(8000))
                        .giftsClaimedInYearBefore(Money.of(3000))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .donationsCarriedForward(Map.of(Year.of(2023), Money.of(5000)))
                        .people(List.of(earner("alex", "60000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());
        var response = electing.calculate(request);

        var reassessed = response.precedingYears().getFirst().people().get(ALEX);
        assertThat(reassessed.giftsClaimedBefore()).isEqualTo(Money.ZERO);
        assertThat(reassessed.giftsClaimedAfter()).isEqualTo(Money.of(3000));
        assertThat(response.people().get(ALEX).tax().findAllowableDonations()).contains(Money.of(5000));
        assertThat(response.carriedForward().donations()).isEmpty();
        assertThat(response.carriedForward().ownDonations()).isEmpty();
        var past = request.withPeople(
                List.of(request.getPeople().getFirst().withGiftsClaimedInYearBefore(Money.of(6000))));
        assertThatThrownBy(() -> electing.calculate(past))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].giftsClaimedInYearBefore")
                .hasMessageContaining("must claim no more than the $3000.00 of gifts the year before may take");
    }

    /**
     * Each gift deducted once, with two dying (the comparison's seed -6355702777586122302, shrunk): Alex and Sam both
     * die in 2026. The household's $5,530 of 2026 gifts (Alex's) and $6,186.04 of 2025's are $11,716.04; Alex claims
     * $8,887.30 and Sam $6,186.04, $15,073.34 in all, so $3,357.30 of Alex's own $4,935.69 are claimed and only
     * $1,578.39 are left. The year before may take only those of Alex's own: the year of death's claims stand, and the
     * pure path files what the electing one chose (it once read Alex's claim as taking the pool first and refused its
     * own choice). Worked before the run.
     */
    @Test
    void twoDyingTheYearBeforeTakesOnlyTheOwnGiftsTheClaimsLeave() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(5530))
                .donationsCarriedForward(Map.of(Year.of(2025), Money.of("6186.04")))
                .people(List.of(
                        earner("alex", "90000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGifts(Money.of("4935.69"))
                                .giftsMadeByThem(Money.of(5530))
                                .giftsClaimed(Money.of("8887.30"))
                                .build(),
                        earner("sam", "90000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .giftsClaimed(Money.of("6186.04"))
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(
                                earner("alex", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build()))
                        .build()))
                .build());
        var optimized = electing.optimized(request);
        var alex = optimized.request().request().getPeople().getFirst();

        assertThat(alex.findGiftsClaimedInYearBefore()).contains(Money.of("1578.39"));
        assertThat(optimized.result().people().get(ALEX).tax().findAllowableDonations())
                .contains(Money.of("8887.30"));
        assertThat(optimized.result().people().get(PersonId.of("sam")).tax().findAllowableDonations())
                .contains(Money.of("6186.04"));
        assertThat(optimized.result().carriedForward().ownDonations()).isEmpty();
    }

    /**
     * Carry-back seed 1085: every gift of the year of death goes back, so the written request leaves the final
     * return's claim out (nothing is left to claim). Filed as written, on the pure path, the year before's plan files
     * the year of death before its gifts go back and reads that claim as nil, never refusing an election the request
     * needn't make. Alex dies in 2028 with $122,656.26 of their own gifts, all claimed in 2027 with its $4,180.54.
     */
    @Test
    void allTheGiftsGoneBackTheClaimLeftOutIsFiledAsWritten() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(earner("alex", "50000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2028-05-13"))
                        .ownGifts(Money.of("122656.26"))
                        .giftsClaimedInYearBefore(Money.of("126836.80"))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2027))
                        .donations(Money.of("4180.54"))
                        .people(List.of(earner("alex", "300000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());
        var optimized = electing.optimized(request);
        var written = optimized.request().request();

        assertThat(written.getPeople().getFirst().findGiftsClaimed()).isEmpty();
        assertThat(taxes(electing.calculate(Elected.of(written, ElectingPersonalTaxCalculator.ELECTIONS))))
                .isEqualTo(taxes(optimized.result()));
    }

    /**
     * A pooled gift is made by one person (s. 118.1(1) "total charitable gifts" (c)(i)(B), "by the individual"):
     * the dying people's gifts made by them together are within the household's, each positive one refused past
     * them (carry-back seeds 1399, 402); a survivor's, refused on its own, counts for nothing.
     */
    @Test
    void giftsMadeByThemTogetherPastTheHouseholdsAreRefused() {
        Function<Boolean, PersonalTaxRequest> household = samDies -> normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(1000))
                .people(List.of(
                        earner("alex", "60000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .giftsMadeByThem(Money.of(700))
                                .giftsClaimed(Money.ZERO)
                                .build(),
                        earner("sam", "60000").toBuilder()
                                .dateOfDeath(samDies ? LocalDate.parse("2026-07-18") : null)
                                .giftsMadeByThem(Money.of(500))
                                .giftsClaimed(Money.ZERO)
                                .build()))
                .build());

        assertThatThrownBy(() -> electing.calculate(household.apply(true)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .contains("people[0].giftsMadeByThem", "people[1].giftsMadeByThem"));
        assertThatThrownBy(() -> electing.calculate(household.apply(false)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .contains("people[1].giftsMadeByThem")
                                .doesNotContain("people[0].giftsMadeByThem"));
    }

    /**
     * A claim past what the year before may take is refused where a year the losses carried back refile refuses a
     * field of its own, that field read as not given (carry-back seed 709). Alex dies in 2028 and carries a net capital
     * loss back to 2025, whose return claims a spouse amount with no spouse; 2027 left $650 of Alex's own gifts, which
     * the final return claims, so of the $1,650 the year before may claim it may take only the year of death's own
     * $1,000 (each gift deducted once).
     */
    @Test
    void pastWhatTheYearBeforeMayTakeIsRefusedBesideARefiledYearsOwnRefusal() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(earner("alex", "60000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2028-07-18"))
                        .slipCapitalGains(Money.of("-3000"))
                        .ownGifts(Money.of(1000))
                        .ownGiftsCarriedForward(Map.of(Year.of(2027), Money.of(650)))
                        .giftsClaimed(Money.of(650))
                        .giftsClaimedInYearBefore(Money.of(1650))
                        .lossCarryback(T1ALossCarryback.of(ZEROS, List.of(Money.ZERO, Money.ZERO, Money.of(1500))))
                        .build()))
                .precedingYears(List.of(
                        PersonalTaxRequest.builder()
                                .year(Year.of(2025))
                                .people(List.of(earner("alex", "50000").toBuilder()
                                        .slipCapitalGains(Money.of(10000))
                                        .claimsSpouseAmount(true)
                                        .build()))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(earner("alex", "50000")))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2027))
                                .people(List.of(earner("alex", "70000").toBuilder()
                                        .ownGifts(Money.of(650))
                                        .giftsClaimed(Money.ZERO)
                                        .build()))
                                .build()))
                .build());

        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .contains(
                                        "precedingYears[0].people[0].claimsSpouseAmount",
                                        "people[0].giftsClaimedInYearBefore"))
                .hasMessageContaining("of gifts the year before may take");
    }

    /**
     * Another's claim of the year before given past what it deducted (line 34000 held to 75% of net income) is held at
     * what it deducted when the year is reassessed: the household's gifts it left undeducted are the raise's to take,
     * and no claim of the year is refused for them (carry-back seed 113, s. 118.1(1) "total charitable gifts", "to the
     * extent it is not otherwise included in determining an amount that is deducted"). 2025: the household's $20,000,
     * Sam's claim of all of it held to $15,000; Alex, dying in 2026 with $10,000 of their own, claims $8,000 back.
     */
    @Test
    void anothersClaimPastWhatItDeductedIsHeldAtWhatItDeducted() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        earner("alex", "60000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGifts(Money.of(10000))
                                .giftsClaimed(Money.ZERO)
                                .giftsClaimedInYearBefore(Money.of(8000))
                                .build(),
                        earner("sam", "20000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .donations(Money.of(20000))
                        .people(List.of(
                                earner("alex", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "20000").toBuilder()
                                        .giftsClaimed(Money.of(20000))
                                        .build()))
                        .build()))
                .build());
        var result = electing.calculate(request);

        var assessed = result.precedingYears().getFirst();
        assertThat(assessed.people().get(ALEX).giftsClaimedAfter()).isEqualTo(Money.of(8000));
    }

    /**
     * A year before that refuses a field of its own leaves the year's refusals gathered beside it (carry-back seed
     * 1843288346374993158): the carry-back's checks read the year before with that field as not given rather than
     * refusing in place of the year. Sam dies in 2028, carrying gifts back, and names themselves, married all year, for
     * an infirm child's eligible dependant and caregiver amounts: the marriage bars the eligible dependant amount, and
     * so the caregiver amount its entitlement would have given (s. 118(4)(c), (1)(b.1)(ii)). 2027 has Sam claim a
     * spouse amount without supporting Alex.
     */
    @Test
    void aYearBeforesOwnRefusalLeavesTheYearsGathered() {
        var sam = PersonId.of("sam");
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(
                        earner("alex", "60000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build(),
                        earner("sam", "60000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2028-12-10"))
                                .ownGifts(Money.of(5000))
                                .giftsClaimed(Money.ZERO)
                                .giftsClaimedInYearBefore(Money.of(2000))
                                .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(7)
                        .infirm(true)
                        .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                .eligibleDependantClaimantId(sam)
                                .provincialEligibleDependantClaimantId(sam)
                                .caregiverClaimantId(sam)
                                .build())
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2027))
                        .people(List.of(
                                earner("alex", "60000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "60000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .claimsSpouseAmount(true)
                                        .build()))
                        .build()))
                .build());

        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .contains(
                                        "dependants[0].claims.eligibleDependantClaimantId",
                                        "dependants[0].claims.caregiverClaimantId",
                                        "precedingYears[0].people[1].claimsSpouseAmount"));
    }

    /**
     * Two dying, both year-before claims chosen: each raise is lowered by what it alone would take of the gifts the
     * year of death's claims took, never another's. Alex and Sam die in 2026 with $1,000 of their own gifts each;
     * Sam's final return claims the household's $2,000 of 2025, which the year before also sees. Alex's 2025 tax uses
     * a little of Alex's own; Sam's would use the 2025 pool too, which the year of death claimed: only Sam's raise is
     * lowered, to the $1,000 of their own, and the year of death's claims stand.
     */
    @Test
    void twoDyingEachRaiseIsLoweredByWhatItAloneTakesOfTheYearOfDeaths() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donationsCarriedForward(Map.of(Year.of(2025), Money.of(2000)))
                .people(List.of(
                        earner("alex", "40000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGifts(Money.of(1000))
                                .giftsClaimed(Money.ZERO)
                                .build(),
                        earner("sam", "40000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGifts(Money.of(1000))
                                .giftsClaimed(Money.of(2000))
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .donations(Money.of(2000))
                        .people(List.of(
                                earner("alex", "17000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build()))
                        .build()))
                .build());
        var optimized = electing.optimized(request);
        var written = optimized.request().request().getPeople();
        var alexAlone = electing.optimized(request.withPeople(List.of(
                        request.getPeople().get(0),
                        request.getPeople().get(1).withGiftsClaimedInYearBefore(Money.of(1000)))))
                .request()
                .request()
                .getPeople()
                .getFirst();

        assertThat(written.get(1).findGiftsClaimedInYearBefore()).contains(Money.of(1000));
        assertThat(written.getFirst().findGiftsClaimedInYearBefore())
                .isEqualTo(alexAlone.findGiftsClaimedInYearBefore())
                .hasValueSatisfying(g -> assertThat(g.isPositive()).isTrue());
        assertThat(optimized.result().people().get(PersonId.of("sam")).tax().findAllowableDonations())
                .contains(Money.of(2000));
    }

    /**
     * A claim of the year of death past line 9's limit deducts the limit; the gifts past it are no deduction's (s.
     * 118.1(1)), so the year before may take them and the claim stands (carry-back seed 1379): a carry-back chosen
     * never refuses a valid request. Alex, alone, dies in 2026 with $40,000 of income and $60,000 of their own gifts,
     * all claimed; the year before's claim is left out.
     */
    @Test
    void aClaimPastTheLimitLeavesTheGiftsPastItToTheYearBefore() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(earner("alex", "40000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-07-18"))
                        .ownGifts(Money.of(60000))
                        .giftsClaimed(Money.of(60000))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(earner("alex", "100000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());
        var optimized = electing.optimized(request);

        assertThat(optimized.result().precedingYears()).isNotEmpty();
        assertThat(optimized.result().people().get(ALEX).tax().findAllowableDonations())
                .contains(Money.of(40000));
    }

    /**
     * A claim of the year of death past its gifts is refused (s. 118.1(1) "total charitable gifts"), carried back or
     * not: the hold at what a claim deducted is only for one within the gifts and past line 9's limit (carry-back seed
     * 110). Alex, alone, dies in 2026 with $2,000 of income (line 9's limit), $2,320 of their own gifts and the
     * household's $1,490, claims $13,436.09, carries $1,000 back (of the gifts the limit leaves), and a non-capital
     * loss the year hasn't (refused, the year before then read without it).
     */
    @Test
    void aClaimPastTheGiftsIsRefusedWithACarryBack() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(1490))
                .people(List.of(earner("alex", "2000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-07-18"))
                        .ownGifts(Money.of(2320))
                        .giftsClaimed(Money.of("13436.09"))
                        .giftsClaimedInYearBefore(Money.of(1000))
                        .lossCarryback(T1ALossCarryback.of(List.of(Money.of(1500), Money.ZERO, Money.ZERO), ZEROS))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(earner("alex", "100000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());

        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .contains("people[0].giftsClaimed")
                                .anyMatch(field -> field.startsWith("people[0].lossCarryback")));
    }

    /**
     * A couple's claims of the year of death are held to the household's gifts as their returns file them, with a
     * carry-back too (s. 118.1(1) "to the extent it is not otherwise included in determining an amount that is
     * deducted"; carry-back seed 776514736099732061). 2026: the household's $1,000, made by Sam, who dies with $1,000
     * of their own and $1,500 of income (line 9's limit); Sam claims $1,900.01, Alex $100, a cent past them as given.
     * Sam's return deducts $1,500, $500 of them the household's, so Alex's $100 stands, and Sam carries back the $400
     * the limit leaves.
     */
    @Test
    void claimsTogetherAreHeldToTheHouseholdsAsFiledWithACarryBack() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(1000))
                .people(List.of(
                        earner("alex", "60000").toBuilder()
                                .giftsClaimed(Money.of(100))
                                .build(),
                        earner("sam", "1500").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGifts(Money.of(1000))
                                .giftsMadeByThem(Money.of(1000))
                                .giftsClaimed(Money.of("1900.01"))
                                .giftsClaimedInYearBefore(Money.of(400))
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(
                                earner("alex", "60000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "60000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build()))
                        .build()))
                .build());

        var response = electing.calculate(request);
        var sam = PersonId.of("sam");
        assertThat(response.people().get(sam).tax().findAllowableDonations()).contains(Money.of(1500));
        assertThat(response.people().get(ALEX).tax().findAllowableDonations()).contains(Money.of(100));
        assertThat(response.precedingYears().getFirst().people().get(sam).giftsClaimedAfter())
                .isEqualTo(Money.of(400));
    }

    /**
     * A person who died in a preceding year has no gift carry-back, as no loss carry-back (carry-back seed
     * -2687492787411357231): given, the claim is refused; left out, none is chosen and no year is reassessed. Alex's
     * 2027 return is marked a final return, and Alex dies again in 2028 with $1,000 of their own gifts.
     */
    @ParameterizedTest
    @CsvSource(
            value = {"1000", "null"},
            nullValues = "null")
    void aPersonWhoDiedInAPrecedingYearCarriesNoGiftsBack(@Nullable String given) {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(earner("alex", "60000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2028-07-18"))
                        .ownGifts(Money.of(1000))
                        .giftsClaimed(Money.ZERO)
                        .giftsClaimedInYearBefore(given == null ? null : Money.of(given))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2027))
                        .people(List.of(earner("alex", "100000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2027-08-20"))
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());

        if (given != null) {
            assertThatThrownBy(() -> electing.calculate(request))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            e -> assertThat(e.getErrors())
                                    .extracting(error -> error.field())
                                    .contains("people[0].giftsClaimedInYearBefore"));
        } else {
            var optimized = electing.optimized(request);
            assertThat(optimized.request().request().getPeople().getFirst().findGiftsClaimedInYearBefore())
                    .isEmpty();
            assertThat(optimized.result().precedingYears()).isEmpty();
        }
    }

    /**
     * A separate return's claim of gifts past what it may claim as given is refused, whatever the carry-back's cut
     * would leave it (carry-back seed -7025296384755903803). Alex dies in 2026 with $5,000 of rights or things on a
     * separate return claiming $5,000 of gifts, and a $1,000 rental loss: the separate return's gifts are held to the
     * deceased's income as the final return has it (s. 70(2)(c), s. 118.1(1) "total gifts" (a)(ii);
     * docs/model/personal-tax.md, Readings, The separate return's credits), nil here, so the line itself is refused.
     * Alex carries $9,000 of their $10,000 back.
     */
    @Test
    void aSeparateReturnsGiftsPastItsLimitAreRefusedAsGivenWithACarryBack() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(earner("alex", "0").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-07-18"))
                        .rentalIncome(Money.of("-1000"))
                        .employmentIncomeOwedAtDeath(Money.of(5000))
                        .ownGifts(Money.of(10000))
                        .giftsClaimed(Money.ZERO)
                        .giftsClaimedInYearBefore(Money.of(9000))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .giftsClaimed(Money.of(5000))
                                        .build())
                                .build())
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(earner("alex", "100000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());

        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .contains("people[0].rightsOrThingsReturn.claims.giftsClaimed"));
    }

    /**
     * A separate return's claims within s. 118.93's cap as given stand, whatever the carry-back's cut would leave the
     * cap (carry-back seed -3714515852000045158). Alex dies in 2026 with $20,000 of salary, $5,000 of rights or things
     * on a separate return claiming nothing, and $4,000 of medical expenses on the final return, whose lower income
     * leaves more of them over its 3% than one return would: as given, the $10,000 of gifts one return would claim
     * covers that, and Alex carries all $10,000 back.
     */
    @Test
    void aSeparateReturnWithinTheCapAsGivenStandsWithACarryBack() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(earner("alex", "20000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-07-18"))
                        .employmentIncomeOwedAtDeath(Money.of(5000))
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(PersonId.of("alex"))
                                .amount(Money.of(4000))
                                .build()))
                        .ownGifts(Money.of(10000))
                        .giftsClaimed(Money.ZERO)
                        .giftsClaimedInYearBefore(Money.of(10000))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .giftsClaimed(Money.ZERO)
                                        .build())
                                .build())
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(earner("alex", "100000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                        .build()))
                .build());

        assertThat(electing.calculate(request)
                        .people()
                        .get(PersonId.of("alex"))
                        .tax()
                        .findRightsOrThingsTax())
                .isPresent();
    }

    /**
     * The year before may claim the household's gifts another's claim there named past what it deducted (carry-back
     * seed 182, s. 118.1(1) "to the extent it is not otherwise included in determining an amount that is deducted").
     * 2025: the household's $20,000, all of it claimed by Sam, whose line 34000 deducts $15,000 (75% of $20,000 of
     * income). Alex dies in 2026 with $1,000 of their own and claims $5,500 back: the $5,000 Sam's claim left first (s.
     * 118.1(2.1)), then $500 of Alex's own, so some of the year of death's goes back (s. 152(6)(c)).
     */
    @Test
    void theYearBeforeMayClaimWhatAnothersClaimThereLeftUndeducted() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        earner("alex", "60000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGifts(Money.of(1000))
                                .giftsClaimed(Money.ZERO)
                                .giftsClaimedInYearBefore(Money.of(5500))
                                .build(),
                        earner("sam", "20000").toBuilder()
                                .giftsClaimed(Money.ZERO)
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .donations(Money.of(20000))
                        .people(List.of(
                                earner("alex", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "20000").toBuilder()
                                        .giftsClaimed(Money.of(20000))
                                        .build()))
                        .build()))
                .build());

        assertThat(electing.calculate(request)
                        .precedingYears()
                        .getFirst()
                        .people()
                        .get(ALEX)
                        .giftsClaimedAfter())
                .isEqualTo(Money.of(5500));
    }

    /**
     * A reassessed year's row counts the tax of a separate return of rights or things filed in it (s. 70(2)). 2025: Sam
     * dies with salary owed on a separate return; both returns claim no gifts, and their medical expenses, left out,
     * are filled within the one total the two share (s. 118.93), which counts the household's $20,000 of gifts. Alex
     * dies in 2026 and claims $22,000 back, the household's 2025 gifts first (s. 118.1(2.1)): Sam's lines are filled
     * again within the lower total, the separate return's tax rises, and the row gives each return's tax before and
     * after, its change the sum of both.
     */
    @Test
    void aReassessedYearsRowCountsItsSeparateReturnsTax() {
        var sam = PersonId.of("sam");
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(earner("alex", "60000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2026-07-18"))
                        .ownGifts(Money.of(3000))
                        .giftsClaimed(Money.ZERO)
                        .giftsClaimedInYearBefore(Money.of(22000))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .donations(Money.of(20000))
                        .people(List.of(
                                earner("alex", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "80000").toBuilder()
                                        .dateOfDeath(LocalDate.parse("2025-07-18"))
                                        .employmentIncomeOwedAtDeath(Money.of(60000))
                                        .giftsClaimed(Money.ZERO)
                                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                                .payerId(sam)
                                                .amount(Money.of(30000))
                                                .build()))
                                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .elected(true)
                                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                        .giftsClaimed(Money.ZERO)
                                                        .build())
                                                .build())
                                        .build()))
                        .build()))
                .build());

        var rows = electing.calculate(request).precedingYears().getFirst().people();
        var row = rows.get(sam);
        assertThat(row.totalTaxBefore()).isEqualTo(Money.of("10480.95"));
        assertThat(row.totalTaxAfter()).isEqualTo(Money.of("10505.44"));
        assertThat(row.rightsOrThingsTaxBefore()).isEqualTo(Money.of("3800.95"));
        assertThat(row.rightsOrThingsTaxAfter()).isEqualTo(Money.of("9046.39"));
        assertThat(row.taxChange()).isEqualTo(Money.of("5269.93"));
        assertThat(rows.get(ALEX).rightsOrThingsTaxBefore()).isNull();
        assertThat(rows.get(ALEX).rightsOrThingsTaxAfter()).isNull();
    }

    /**
     * Pooled gifts that go back cut only the claims that took them (carry-back seeds 1102, 508, 770). 2026: the
     * household's $10,000, $4,000 of them made by Alex, who dies, all claimed by Sam; Alex's final return claims the
     * $500 of their own 2025 gifts. Alex's $4,000 carried back cuts Sam's claim to $6,000; Alex's stands.
     */
    @Test
    void pooledGiftsGoneBackCutOnlyTheClaimsThatTookThem() {
        var sam = PersonId.of("sam");
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(10000))
                .people(List.of(
                        earner("alex", "60000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-07-18"))
                                .ownGiftsCarriedForward(Map.of(Year.of(2025), Money.of(500)))
                                .giftsMadeByThem(Money.of(4000))
                                .giftsClaimed(Money.of(500))
                                .giftsClaimedInYearBefore(Money.of(4000))
                                .build(),
                        earner("sam", "100000").toBuilder()
                                .giftsClaimed(Money.of(10000))
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(
                                earner("alex", "100000").toBuilder()
                                        .ownGifts(Money.of(500))
                                        .giftsClaimed(Money.ZERO)
                                        .build(),
                                earner("sam", "100000").toBuilder()
                                        .giftsClaimed(Money.ZERO)
                                        .build()))
                        .build()))
                .build());
        var result = electing.calculate(request);

        assertThat(result.people().get(ALEX).tax().findAllowableDonations()).contains(Money.of(500));
        assertThat(result.people().get(sam).tax().findAllowableDonations()).contains(Money.of(6000));
    }

    /**
     * s. 152(6)(c), "in respect of a gift made in a subsequent taxation year": with no gifts of the year of death,
     * nothing is carried back, though the year before left its own gifts unclaimed with tax to take them. Alex dies in
     * 2027 with no gifts; 2026 had $9,159.30 of the household's gifts, $590.63 claimed. Left out, the claim isn't
     * written and no year is reassessed; given past the claim as last assessed, it is refused.
     */
    @Test
    void noGiftsOfTheYearOfDeathCarryNothingBack() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(earner("alex", "40000").toBuilder()
                        .dateOfDeath(LocalDate.parse("2027-08-23"))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .donations(Money.of("9159.30"))
                        .people(List.of(earner("alex", "120000").toBuilder()
                                .giftsClaimed(Money.of("590.63"))
                                .build()))
                        .build()))
                .build());
        var optimized = electing.optimized(request);

        assertThat(optimized.result().precedingYears()).isEmpty();
        assertThat(optimized.request().request().getPeople().getFirst().findGiftsClaimedInYearBefore())
                .isEmpty();
        assertThat(optimized.result().people().get(ALEX).elections())
                .noneMatch(e -> e.election().equals(ElectingPersonalTaxCalculator.GIFTS_CARRIED_BACK));
        var raised = request.withPeople(
                List.of(request.getPeople().getFirst().withGiftsClaimedInYearBefore(Money.of(5000))));
        assertThatThrownBy(() -> electing.calculate(raised))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].giftsClaimedInYearBefore")
                .hasMessageContaining("with no gifts of the year of death, nothing is carried back");
        var asAssessed = request.withPeople(
                List.of(request.getPeople().getFirst().withGiftsClaimedInYearBefore(Money.of("590.63"))));
        assertThat(electing.calculate(asAssessed).precedingYears()).isEmpty();
    }

    /**
     * s. 118.1(1) "total charitable gifts" (c)(i)(B): the year before may claim the year of death's gifts only past its
     * own pool's reach. Alex dies in 2026 with $10,000 of their own gifts; 2025 had $1,000, all claimed: the year
     * before may claim $11,000, so $20,000 is refused with that figure; and dying in 2027 with only 2025 filed, the
     * claim is a carry-back to a year not filed. The invalid scenario holds the others; a field takes one refusal.
     */
    @Test
    void giftsCarriedBackPastThePoolOrToAYearNotFiledAreRefused() {
        var dying = earner("alex", "40000").toBuilder()
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .ownGifts(Money.of(10000))
                .giftsClaimedInYearBefore(Money.of(20000))
                .build();
        var pastThePool = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(earner("alex", "50000").toBuilder()
                                .ownGifts(Money.of(1000))
                                .giftsClaimed(Money.of(1000))
                                .build()))
                        .build()))
                .build());
        assertThatThrownBy(() -> electing.calculate(pastThePool))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].giftsClaimedInYearBefore")
                .hasMessageContaining("must claim no more than the $11000.00 of gifts the year before may claim");
        var notFiled = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(dying.withDateOfDeath(LocalDate.parse("2027-06-30"))))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(earner("alex", "50000")))
                        .build()))
                .build());
        assertThatThrownBy(() -> electing.calculate(notFiled))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].giftsClaimedInYearBefore")
                .hasMessageContaining("must carry back only to a preceding year the person filed in");
    }

    /**
     * s. 120.2(1)(a), "the 7 taxation years immediately preceding the particular year": the minimum tax a reassessed
     * year leaves unused reaches the loss year only from the seven years before it. Alex, alone in Ontario, has $30,000
     * of interest in 2026 and $1,000 of minimum tax carried in from {@code from}: the federal tax, 14% of $30,000 less
     * the basic personal amount's 14% of $16,452 ($1,896.72), takes it all (no minimum amount on that income). 2029's
     * $10,000 non-capital loss, carried to 2026, leaves $20,000 of taxable income and a federal tax of 14% of $3,548,
     * $496.72, all the carryover 2026 can now take: $503.28 of {@code from}'s is left, passed over 2027 and 2028 (not
     * filed). From 2023 (six years before 2029) it reaches 2029, which, with no income, carries it on; from 2021
     * (eight) it never was in 2029's pool, so neither carries on nor expires there. Worked before the run.
     */
    @ParameterizedTest
    @CsvSource({"2023, 503.28", "2021, 0"})
    void carryBackPassesOnTheMinimumTaxOnlyWithinTheYearsItReaches(Year from, String carried) {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2029))
                .people(List.of(earner("alex", "0").toBuilder()
                        .rentalIncome(Money.of("-10000"))
                        .lossCarryback(T1ALossCarryback.of(List.of(Money.ZERO, Money.ZERO, Money.of(10000)), ZEROS))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(earner("alex", "30000").toBuilder()
                                .minimumTaxCarriedForward(Map.of(from, Money.of(1000)))
                                .build()))
                        .build()))
                .build());
        var response = electing.calculate(request);
        assertThat(response.precedingYears())
                .extracting(PersonalTaxResponse.ReassessedYear::year)
                .containsExactly(Year.of(2026));
        var carriedForward = response.carriedForward();
        assertThat(carriedForward.minimumTax().getOrDefault(ALEX, Map.of()).getOrDefault(from, Money.ZERO))
                .isEqualTo(Money.of(carried));
        assertThat(carriedForward.minimumTaxExpired().getOrDefault(ALEX, Money.ZERO))
                .isEqualTo(Money.ZERO);
    }

    /**
     * A loss year refused for the gifts its separate return of rights or things claims (Alex, dying in 2028, has
     * none), which leaves it unfileable as given (s. 118.93's cap), still has its T1A refused with it: a line to 2026,
     * which Alex didn't file. R1 files the year with the gifts claimed and that line read as not given, so what's
     * left, $1,500 to 2027, is within the $1,500 loss (amount L; credits, the loss worked before them, s. 111(8)): the
     * refused line counts in no total. Before, the $1,600 given was held to it.
     */
    @Test
    void carryBackRefusedBesideTheLossYearsOwnRefusal() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(earner("alex", "0").toBuilder()
                        .dateOfDeath(LocalDate.parse("2028-06-30"))
                        .rentalIncome(Money.of("-1500"))
                        .employmentIncomeOwedAtDeath(Money.of(5000))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .giftsClaimed(Money.of(500))
                                        .build())
                                .build())
                        .lossCarryback(T1ALossCarryback.of(List.of(Money.of(1500), Money.of(100), Money.ZERO), ZEROS))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2027))
                        .people(List.of(earner("alex", "70000")))
                        .build()))
                .build());
        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .containsExactlyInAnyOrder(
                                        "people[0].rightsOrThingsReturn.claims.giftsClaimed",
                                        "people[0].lossCarryback.nonCapitalLossToSecondYear"));
    }

    /**
     * R0's refusals stand whatever the filing that looks for a separate return's lines past their entitlement,
     * with them read as not given, can't file. Carry-back survey seed 407232: R0 refuses T3 box 31 past box 26, and
     * that filing meets a dependant's claim no option of the returns leaves (R1's to refuse); were its refusal to stand
     * in for R0's, box 31 would go unrefused and R1, reading it as given, would miss the T1032 split past s. 60.03(1)'s
     * maximum with box 31 nil.
     */
    @Test
    void refusalsStandBesideASeparateReturnFilingsOwn() throws IOException {
        var given = JSON.readValue(
                Files.readString(
                        Path.of("src/test/resources/personal-tax/refusals-beside-an-unfileable-dependant-claim.json")),
                PersonalTaxRequest.class);
        // lawChanges isn't read from JSON: the seed's stress case, two thirds of gains included from 2028.
        var request = normalizer.normalize(given.toBuilder()
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2028))
                                .rate(Rate.of(new BigDecimal("0.6667")))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .build());
        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .containsExactlyInAnyOrder(
                                        "dependants[0].claims.caregiverClaimantId",
                                        "dependants[0].claims.eligibleDependantClaimantId",
                                        "people[0].t1032.splitPensionAmount",
                                        "people[0].t3Slips[0].qualifyingPensionIncome",
                                        "precedingYears[0].dependants[0].claims.provincialEligibleDependantClaimantId",
                                        "precedingYears[1].dependants[0].claims.eligibleDependantClaimantId",
                                        "precedingYears[1].dependants[0].claims.provincialEligibleDependantClaimantId",
                                        "precedingYears[1].dependants[1].claims.caregiverClaimantId",
                                        "precedingYears[1].dependants[1].claims.eligibleDependantClaimantId",
                                        "precedingYears[1].dependants[1].claims.provincialEligibleDependantClaimantId",
                                        "precedingYears[1].people[1].giftsClaimed"));
    }

    /**
     * A request refused for another field gains no refusal of the s. 118.93 claims it leaves out (the comparison's try
     * 98, seed -316955078107996335). Read with the refused claim of the year's own net capital loss as not given (R1),
     * the claim is open in the year the electing engine files, and one of its candidate splits, worked on the year as if
     * no separate return were filed, passes Ontario's total by $6.55 as its filing reads it: that candidate is no lawful
     * split, so it is passed over, not refused as the request's.
     */
    @Test
    void aRefusalBesideASplitChosenNamesOnlyTheRequestsFields() throws IOException {
        var request = normalizer.normalize(JSON.readValue(
                Files.readString(Path.of("src/test/resources/personal-tax/refused-beside-a-split-chosen.json")),
                PersonalTaxRequest.class));
        assertThatThrownBy(() -> electing.optimized(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .containsExactly("people[0].netCapitalLossForYearClaimed"));
    }

    /**
     * The same year with $1,501 to 2027 beside the refused line: past the $1,500 loss on its own, so refused as
     * well, R1 reading only the refused line as nil.
     */
    @Test
    void carryBackPastTheLossBesideARefusedLineRefused() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(earner("alex", "0").toBuilder()
                        .dateOfDeath(LocalDate.parse("2028-06-30"))
                        .rentalIncome(Money.of("-1500"))
                        .employmentIncomeOwedAtDeath(Money.of(5000))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .giftsClaimed(Money.of(500))
                                        .build())
                                .build())
                        .lossCarryback(T1ALossCarryback.of(List.of(Money.of(1501), Money.of(100), Money.ZERO), ZEROS))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2027))
                        .people(List.of(earner("alex", "70000")))
                        .build()))
                .build());
        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .containsExactlyInAnyOrder(
                                        "people[0].rightsOrThingsReturn.claims.giftsClaimed",
                                        "people[0].lossCarryback.nonCapitalLossToSecondYear",
                                        "people[0].lossCarryback"));
    }

    /**
     * Alex dies December 24, 2026, and Sam December 28, owed salary, the separate return of rights or things
     * elected. Sam supports Alex and claims the spouse amount, names their parent for the eligible dependant amount on
     * both returns (s. 118(1)(b)'s opening words: not beside (a)), and claims gifts with none on both returns, as does
     * Alex. The gifts claims are left out (chosen, nothing refused of itself) and the year filed, so both returns'
     * namings are refused with them, the final return's spouse amount barring (b) on each; the separate return's not
     * claiming the spouse amount is then a claim of neither, which stands; before, the gifts alone.
     */
    @Test
    void separateReturnsNamingRefusedBesideARefusedGiftsClaim() {
        var sam = PersonId.of("sam");
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        earner("alex", "50000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-12-24"))
                                .giftsClaimed(Money.of("1416.63"))
                                .build(),
                        earner("sam", "60000").toBuilder()
                                .dateOfDeath(LocalDate.parse("2026-12-28"))
                                .employmentIncomeOwedAtDeath(Money.of("26896"))
                                .supportsSpouse(true)
                                .claimsSpouseAmount(true)
                                .giftsClaimed(Money.of("929.06"))
                                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .claimsSpouseAmount(false)
                                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .giftsClaimed(Money.of("2581.63"))
                                                .build())
                                        .build())
                                .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(70)
                        .type(PersonalTaxRequest.Dependant.Type.PARENT_OR_GRANDPARENT)
                        .netIncome(Money.of("1948.10"))
                        .claimantIds(List.of(sam))
                        .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                .eligibleDependantClaimantId(sam)
                                .rightsOrThingsEligibleDependantClaimantId(sam)
                                .build())
                        .build()))
                .build());
        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .containsExactlyInAnyOrder(
                                        "people[0].giftsClaimed",
                                        "people[1].giftsClaimed",
                                        "people[1].rightsOrThingsReturn.claims.giftsClaimed",
                                        "dependants[0].claims.eligibleDependantClaimantId",
                                        "dependants[0].claims.rightsOrThingsEligibleDependantClaimantId"));
    }

    /**
     * Alex, a single parent of two, dies in 2028 owed salary, the separate return elected, and carries the year's
     * loss back to 2027, where Alex's spouse amount without a spouse is refused (in both of the loss year's passes). A
     * return claiming (b) for the 13-year-old is entitled to (b) for no other (s. 118(4)(a)), so the separate
     * return's Ontario s. 9(4) naming the 8-year-old is refused: by the separate return's own (b) where it claims one,
     * else by the final return's (s. 70(2)(c)).
     */
    @Test
    void separateReturnsProvincialNamingBesideAClaimOfTheFederalAmountForAnother() {
        var alex = PersonId.of("alex");
        for (boolean separateReturnsOwn : new boolean[] {false, true}) {
            var request = normalizer.normalize(PersonalTaxRequest.builder()
                    .year(Year.of(2028))
                    .people(List.of(earner("alex", "0").toBuilder()
                            .dateOfDeath(LocalDate.parse("2028-06-30"))
                            .rentalIncome(Money.of("-1500"))
                            .employmentIncomeOwedAtDeath(Money.of(30000))
                            .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                    .elected(true)
                                    .claimsSpouseAmount(false)
                                    .claimsProvincialSpouseAmount(false)
                                    .build())
                            .lossCarryback(T1ALossCarryback.of(List.of(Money.ZERO, Money.of(1500), Money.ZERO), ZEROS))
                            .build()))
                    .dependants(List.of(
                            PersonalTaxRequest.Dependant.builder()
                                    .age(13)
                                    .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                            .eligibleDependantClaimantId(separateReturnsOwn ? null : alex)
                                            .rightsOrThingsEligibleDependantClaimantId(separateReturnsOwn ? alex : null)
                                            .build())
                                    .build(),
                            PersonalTaxRequest.Dependant.builder()
                                    .age(8)
                                    .claims(PersonalTaxRequest.Dependant.Claims.builder()
                                            .rightsOrThingsProvincialEligibleDependantClaimantId(alex)
                                            .build())
                                    .build()))
                    .precedingYears(List.of(PersonalTaxRequest.builder()
                            .year(Year.of(2027))
                            .people(List.of(earner("alex", "70000").toBuilder()
                                    .claimsSpouseAmount(true)
                                    .build()))
                            .build()))
                    .build());
            assertThatThrownBy(() -> electing.calculate(request))
                    .as("the separate return's own (b): %s", separateReturnsOwn)
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            e -> assertThat(e.getErrors())
                                    .extracting(error -> error.field())
                                    .contains(
                                            "precedingYears[0].people[0].claimsSpouseAmount",
                                            "dependants[1].claims.rightsOrThingsProvincialEligibleDependantClaimantId"));
        }
    }

    /**
     * The household gives $100 and neither spouse gives their own. Alex claims $500, past their own gifts and the
     * household's ($0 + $100), and is refused for it alone; Sam's $100 is within the household's, and Alex's refused
     * claim counts in no total that decides it (s. 118.1(1) "total charitable gifts" (c)(i)), so Sam's stands.
     */
    @Test
    void validGiftsClaimStandsBesideTheOthersRefusedOne() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(100))
                .people(List.of(
                        earner("alex", "50000").toBuilder()
                                .giftsClaimed(Money.of(500))
                                .build(),
                        earner("sam", "60000").toBuilder()
                                .giftsClaimed(Money.of(100))
                                .build()))
                .build());
        assertThatThrownBy(() -> electing.calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(error -> error.field())
                                .containsExactly("people[0].giftsClaimed"));
    }

    /**
     * A claim past line 9's limit takes of the household's gifts only what it deducts (s. 118.1(1) "to the extent it
     * is not otherwise included in determining an amount that is deducted"). The household gives $1,000; Alex, with
     * $10,000 of income and $8,000 of their own gifts, claims $9,000 and deducts the limit's $7,500, none of the
     * household's; Sam's $1,000 stands beside it.
     */
    @Test
    void aClaimPastTheLimitLeavesTheHouseholdsGiftsToTheOther() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of(1000))
                .people(List.of(
                        earner("alex", "10000").toBuilder()
                                .ownGifts(Money.of(8000))
                                .giftsClaimed(Money.of(9000))
                                .build(),
                        earner("sam", "60000").toBuilder()
                                .giftsClaimed(Money.of(1000))
                                .build()))
                .build());

        var people = electing.calculate(request).people();
        assertThat(people.get(ALEX).tax().findAllowableDonations()).contains(Money.of(7500));
        assertThat(people.get(PersonId.of("sam")).tax().findAllowableDonations())
                .contains(Money.of(1000));
    }

    private static final PersonId ALEX = PersonId.of("alex");
    private static final List<Money> ZEROS = List.of(Money.ZERO, Money.ZERO, Money.ZERO);

    private static Money taxChange(PersonalTaxResponse response) {
        return response.precedingYears().stream()
                .flatMap(y -> y.people().values().stream())
                .map(PersonalTaxResponse.Reassessed::taxChange)
                .collect(Money.summing());
    }

    /** $1,500 of 2028's rent lost by Alex, with 2025's, 2026's and 2027's returns ($70,000 of interest in 2027). */
    private PersonalTaxRequest carryingBack(T1ALossCarryback given) {
        var preceding = Map.of(2027, "70000", 2026, "52000", 2025, "52000").entrySet().stream()
                .map(filed -> PersonalTaxRequest.builder()
                        .year(Year.of(filed.getKey()))
                        .people(List.of(earner("alex", filed.getValue())))
                        .build())
                .toList();
        return normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2028))
                .people(List.of(earner("alex", "0").toBuilder()
                        .rentalIncome(Money.of("-1500"))
                        .lossCarryback(given)
                        .build()))
                .precedingYears(preceding)
                .build());
    }

    /** Each person's part of the response as filed: without the elections it names. */
    static Map<PersonId, PersonalTaxResponse.Person> asFiled(PersonalTaxResponse response) {
        var people = new LinkedHashMap<PersonId, PersonalTaxResponse.Person>();
        response.people().forEach((id, p) -> people.put(id, p.withElections(List.of())));
        return people;
    }

    private static Map<String, String> options(PersonalTaxResponse.Person person) {
        var options = new LinkedHashMap<String, String>();
        person.elections().stream().filter(e -> e.option() != null).forEach(e -> options.put(e.election(), e.option()));
        return options;
    }

    private static PersonalTaxRequest.Taxpayer earner(String id, String interest) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(PersonId.of(id))
                .province(Province.ON)
                .age(45)
                .interestAndInvestmentIncome(Money.of(interest))
                .build();
    }

    /**
     * A positive donations pool where federal tax room is nil still reports {@code Schedule 9 line 34000} with
     * amount {@code $0.00} under {@code LEAST_TAX}, while an explicit {@code giftsClaimed} of nil
     * reports no election.
     */
    @Test
    void positiveDonationsPoolWithNilClaimStillReportsElection() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donationsCarriedForward(Map.of(Year.of(2025), Money.of("1000")))
                .people(List.of(earner("sam", "5000")))
                .build());
        var elections =
                electing.calculate(request).people().get(PersonId.of("sam")).elections();
        assertThat(elections).anySatisfy(e -> {
            assertThat(e.election()).isEqualTo(ElectingPersonalTaxCalculator.GIFTS);
            assertThat(e.amount()).isEqualTo(Money.ZERO);
            assertThat(e.policy()).isEqualTo(PersonalTaxPolicy.GiftsClaimed.LEAST_TAX.name());
        });
        var givenNil = normalizer.normalize(request.toBuilder()
                .people(List.of(earner("sam", "5000").toBuilder()
                        .giftsClaimed(Money.ZERO)
                        .build()))
                .build());
        assertThat(electing.calculate(givenNil).people().get(PersonId.of("sam")).elections())
                .noneMatch(e -> e.election().equals(ElectingPersonalTaxCalculator.GIFTS));
    }

    @Test
    void pureCalculatorRefusesAnElectionLeftOut() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .people(List.of(person("alex", 30000), person("sam", 0)))
                .build();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Elected.of(request, ElectingPersonalTaxCalculator.ELECTIONS))
                .withMessageContaining(ElectingPersonalTaxCalculator.SPLIT_PENSION_AMOUNT);
    }

    private static PersonalTaxRequest.Taxpayer person(String id, long pension) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(PersonId.of(id))
                .age(70)
                .pensionPlanIncome(Money.of(pension))
                .build();
    }

    private static JsonNode taxes(PersonalTaxResponse response) {
        return withoutMarginalRates(response).get("people");
    }

    /**
     * The response as {@link OptimizedRoundTripTest#filed} compares it, the marginal rates set aside among the rest.
     */
    private static JsonNode withoutMarginalRates(PersonalTaxResponse response) {
        return OptimizedRoundTripTest.filed(response);
    }

    private ElectingPersonalTaxCalculator.@org.jspecify.annotations.Nullable Written written(String scenario) {
        return WRITTEN_CACHE
                .computeIfAbsent(scenario, s -> {
                    var request = request(s);
                    if (request == null) {
                        return Optional.empty();
                    }
                    try {
                        return Optional.of(SHARED_ELECTING.written(request));
                    } catch (InvalidRequestException e) {
                        // A refusal's scenario.
                        return Optional.empty();
                    }
                })
                .orElse(null);
    }

    private @org.jspecify.annotations.Nullable Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
            String scenario) {
        return OPTIMIZED_CACHE
                .computeIfAbsent(scenario, s -> {
                    var request = request(s);
                    if (request == null) {
                        return Optional.empty();
                    }
                    try {
                        return Optional.of(SHARED_ELECTING.optimized(request));
                    } catch (InvalidRequestException e) {
                        // A refusal's scenario.
                        return Optional.empty();
                    }
                })
                .orElse(null);
    }

    private @org.jspecify.annotations.Nullable PersonalTaxRequest request(String scenario) {
        return REQUEST_CACHE
                .computeIfAbsent(scenario, s -> {
                    try {
                        return Optional.of(NORMALIZER.normalize(JSON.readValue(
                                SCENARIOS.resolve(s).resolve("request.json").toFile(), PersonalTaxRequest.class)));
                    } catch (InvalidRequestException | JacksonException e) {
                        // A refusal's scenario.
                        return Optional.empty();
                    }
                })
                .orElse(null);
    }
}
