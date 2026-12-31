package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.InstalmentOption;
import com.jagsits.financial.corporate.tax.OntarioInstalments;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.LongStream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The optimizing calculator's policies, on the engine alone (docs/testing.md: optimality tested on the pure
 * calculator, never against a second search), over the requests stored as its fixtures
 * (src/test/resources/estate/shares-at-death, {@link SharesAtDeathTestUtils#fixture}): each candidate is filed by
 * giving it.
 */
class ElectingSharesAtDeathCalculatorTest implements WithAssertions {

    private static final long WITHIN = 500;

    private static final int DRAWN = 10;

    /** Given every election the chosen ones, the response is the same, with no election reported as chosen. */
    @ParameterizedTest
    @ValueSource(strings = {"fifty-percent-best-capital-dividend", "ways-out-tie", "two-deaths", "holdco"})
    void givenElectionsPassUntouched(String scenario) {
        var request = request(scenario);
        var chosen = calculate(request);
        var elected = elected(request, chosen);
        var given = calculate(elected);
        assertThat(given.deceased().values()).allSatisfy(d -> {
            assertThat(d.elections()).isEmpty();
            assertThat(d.holdings().values())
                    .allSatisfy(h -> assertThat(h.elections()).isEmpty());
        });
        assertThat(withoutElections(given)).isEqualTo(withoutElections(chosen));
    }

    /**
     * Given every wind-up's elections as corporate tax's electing calculator chose them, each wind-up is filed on its
     * pure path, choosing nothing: the same figures, no corporation's election reported chosen (the
     * elections passed in: docs/model/shares-at-death.md).
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "fifty-percent-best-capital-dividend",
                "two-deaths",
                "holdco",
                "holder-capital-dividends-more",
                "given-fixed-claim-refund-kept"
            })
    void givenWindUpElectionsAreFiledOnThePurePath(String scenario) {
        var request = request(scenario);
        var chosen = calculate(request);
        var filed = withWindUpElections(elected(request, chosen));
        assertThat(filed.getWindUpElections()).isNotEmpty();
        assertThat(validator().validate(filed)).isEmpty();
        var corporate = new Counting(corporateTax());
        var given = new ElectingSharesAtDeathCalculator(pure(corporate)).calculate(filed);
        assertThat(corporate.optimized).hasValue(0);
        assertThat(given.corporations().values())
                .allSatisfy(c -> assertThat(c.elections()).isEmpty());
        assertThat(withoutCorporationsElections(withoutElections(given)))
                .isEqualTo(withoutCorporationsElections(withoutElections(
                        chosen.toBuilder().engine(given.engine()).build())));
    }

    /**
     * Given every reported filing's elections as personal tax chooses them, each reported filing is filed with its
     * entry, and the figures are the same. The rules' trials (a way tried, a line 100 tried) take the entry of the
     * filing they try too, at the gain tried, so the way and the line 100 are chosen under the elections given.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "fifty-percent-best-capital-dividend",
                "two-deaths",
                "fifty-percent-and-another",
                "holdco",
                "given-fixed-claim-refund-kept",
                "holder-capital-dividends-more"
            })
    void givenFinalReturnElectionsAreTakenByEveryReportedFiling(String scenario) {
        var request = request(scenario);
        var chosen = calculate(request);
        var personal = PersonalTaxEngineTestUtils.calculator();
        var entries = new java.util.ArrayList<FinalReturnElections>();
        var reported = new java.util.HashSet<java.util.Map<PersonId, SharesOnFinalReturn>>();
        java.util.function.BiConsumer<java.util.Map<PersonId, SharesOnFinalReturn>, FinalReturnElections> add =
                (gains, entry) -> {
                    reported.add(nonNil(gains));
                    entries.add(entry.withElections(notTheRules(
                            PersonalTaxElections.of(personal.optimized(withGains(request.getFinalReturns(), gains))
                                    .request()
                                    .request()))));
                };
        add.accept(java.util.Map.of(), FinalReturnElections.builder().build());
        chosen.deceased().forEach((person, d) -> {
            for (var way : Way.values()) {
                if (d.findOutcome(way).isEmpty()) {
                    continue;
                }
                add.accept(
                        java.util.Map.of(person, SharesOnFinalReturn.of(d.outcome(way))),
                        FinalReturnElections.builder()
                                .deceasedId(person)
                                .way(way)
                                .build());
            }
        });
        if (chosen.deceased().size() > 1) {
            var gains = new java.util.HashMap<PersonId, SharesOnFinalReturn>();
            chosen.deceased().forEach((person, d) -> gains.put(person, SharesOnFinalReturn.of(d.outcome(d.way()))));
            add.accept(gains, FinalReturnElections.builder().jointly(true).build());
        }
        var filed = new java.util.ArrayList<java.util.Map<PersonId, SharesOnFinalReturn>>();
        var given = new ElectingSharesAtDeathCalculator(
                        pure(new GainsFiled(personal, request.getFinalReturns(), filed), corporateTax()))
                .calculate(request.withFinalReturnElections(entries));
        assertThat(filed).containsAll(reported);
        assertThat(given.withoutShares()).isEqualTo(chosen.withoutShares());
        chosen.deceased().forEach((person, d) -> {
            var other = getRequired(given.deceased(), person);
            assertThat(other.way()).isEqualTo(d.way());
            assertThat(other.finalReturnTax()).isEqualTo(d.finalReturnTax());
            for (var way : Way.values()) {
                if (d.findOutcome(way).isEmpty()) {
                    continue;
                }
                assertThat(other.outcome(way).taxOnShares())
                        .isEqualTo(d.outcome(way).taxOnShares());
                assertThat(other.outcome(way).finalReturn())
                        .isEqualTo(d.outcome(way).finalReturn());
            }
        });
    }

    /**
     * The same elections but for a nil s. 20(12) deduction written where none was (the returns pay no foreign tax), so
     * each entry's complete request is no filing of the rules' and the pure calculation files it itself.
     */
    private static PersonalTaxElections notTheRules(PersonalTaxElections elections) {
        return elections.withPeople(elections.getPeople().stream()
                .map(p -> p.findForeignNonBusinessIncomeTaxDeducted().isPresent()
                        ? p
                        : p.withForeignNonBusinessIncomeTaxDeducted(Money.ZERO))
                .toList());
    }

    /**
     * Each final return filing's elections left out, the step writes personal tax's choice into the request, and the
     * electing calculator takes the step's own calculation for the pure one. That holds because the pure calculation
     * of the request written files each return as a hit on the rule's (PersonalTaxElections' round trip): worked again
     * after the rules, it makes no pure personal call and gives the same forms.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "fifty-percent-best-capital-dividend",
                "two-deaths",
                "fifty-percent-and-another",
                "holdco",
                "given-fixed-claim-refund-kept",
                "holder-capital-dividends-more"
            })
    void thePureFinalReturnsAreTheRules(String scenario) {
        var request = request(scenario);
        var personal = PersonalTaxEngineTestUtils.calculator();
        var counted = new GainsFiled(personal, request.getFinalReturns(), new java.util.ArrayList<>());
        var chosen = new ElectingSharesAtDeathCalculator(pure(counted, corporateTax())).calculate(request);
        assertThat(counted.filed).isEmpty();
        assertThat(chosen)
                .isEqualTo(
                        calculate(request).toBuilder().engine(chosen.engine()).build());
        var pure = pure(counted, corporateTax());
        var asking = new DefaultSharesAtDeathCalculator.Asking();
        var elected = ElectingSharesAtDeathCalculator.WAYS.given(request)
                ? request
                : pure.withWaysOut(
                        request,
                        asking,
                        ElectingSharesAtDeathCalculator.CAPITAL_DIVIDEND_SEARCHER,
                        ElectingSharesAtDeathCalculator::searchLossCarriedBack);
        if (!pure.capitalDividendsLeft(elected, asking).isEmpty()) {
            elected = pure.withCapitalDividends(
                    elected,
                    asking,
                    ElectingSharesAtDeathCalculator.CAPITAL_DIVIDEND_SEARCHER,
                    ElectingSharesAtDeathCalculator::searchLossCarriedBack);
        }
        if (!pure.lossCarriedBackLeft(elected, asking, ElectingSharesAtDeathCalculator::searchLossCarriedBack)
                .isEmpty()) {
            elected = pure.withLossCarriedBack(elected, asking, ElectingSharesAtDeathCalculator::searchLossCarriedBack);
        }
        if (!pure.windUpsGiven(elected, asking)) {
            elected = pure.withWindUpElections(elected, asking);
        }
        var written = pure.withFinalReturnElections(elected, asking);
        var rules = pure.calculate(Elected.of(written, List.of()), asking);
        assertThat(pure.calculated(written, asking)).isEqualTo(rules);
        assertThat(counted.filed).isEmpty();
    }

    /**
     * A pure filing reports its elections as given, hit or miss (the returns with the shares none chosen, though
     * personal tax chose some of them): two deaths sent back with each way's entry from the response's own
     * Outcome.finalReturnElections give the same response, the ways left out or given.
     */
    @Test
    void theEntriesSentBackFileTheSameReturns() {
        var request = request("two-deaths");
        var first = calculate(request);
        assertThat(first.finalReturns().people().values())
                .allSatisfy(person -> assertThat(person.elections()).isEmpty());
        var entries = new java.util.ArrayList<FinalReturnElections>();
        first.deceased().forEach((person, d) -> {
            for (var way : Way.values()) {
                if (d.findOutcome(way).isEmpty()) {
                    continue;
                }
                entries.add(FinalReturnElections.builder()
                        .deceasedId(person)
                        .way(way)
                        .elections(d.outcome(way).finalReturnElections())
                        .build());
            }
        });
        var sentBack = request.withFinalReturnElections(entries);
        var again = calculate(sentBack);
        assertThat(again).isEqualTo(first.toBuilder().engine(again.engine()).build());
        var waysGiven = calculate(sentBack.withHoldings(sentBack.getHoldings().stream()
                .map(h ->
                        h.withWay(getRequired(first.deceased(), h.getHolderId()).way()))
                .toList()));
        assertThat(waysGiven.finalReturns()).isEqualTo(first.finalReturns());
        assertThat(waysGiven.withoutShares()).isEqualTo(first.withoutShares());
        first.deceased().forEach((person, d) -> {
            for (var way : Way.values()) {
                if (d.findOutcome(way).isEmpty()) {
                    continue;
                }
                assertThat(getRequired(waysGiven.deceased(), person).outcome(way))
                        .isEqualTo(d.outcome(way));
            }
        });
    }

    /** The gains other than nil: a filing's as {@link GainsFiled} sees it. */
    private static java.util.Map<PersonId, SharesOnFinalReturn> nonNil(
            java.util.Map<PersonId, SharesOnFinalReturn> gains) {
        var kept = new java.util.HashMap<PersonId, SharesOnFinalReturn>();
        gains.forEach((person, shares) -> {
            if (!shares.equals(SharesOnFinalReturn.gain(Money.ZERO))) {
                kept.put(person, shares);
            }
        });
        return kept;
    }

    /** The household's returns as the filer files them: each gain at death on the shares, the elected losses apart. */
    private static PersonalTaxRequest withGains(
            PersonalTaxRequest household, java.util.Map<PersonId, SharesOnFinalReturn> gains) {
        return household.withPeople(household.getPeople().stream()
                .map(p -> gains.containsKey(p.getId()) ? gains.get(p.getId()).filedOn(p) : p)
                .toList());
    }

    /**
     * Personal tax, each pure filing's shares kept: each person's sharesGainOrLoss and capitalLossesTransferred past the
     * household's.
     */
    private static final class GainsFiled implements PersonalTaxCalculator {

        private final PersonalTaxCalculator calculator;
        private final PersonalTaxRequest household;
        private final List<java.util.Map<PersonId, SharesOnFinalReturn>> filed;

        GainsFiled(
                PersonalTaxCalculator calculator,
                PersonalTaxRequest household,
                List<java.util.Map<PersonId, SharesOnFinalReturn>> filed) {
            this.calculator = calculator;
            this.household = household;
            this.filed = filed;
        }

        @Override
        public PersonalTaxResponse calculate(PersonalTaxRequest request) {
            return calculator.calculate(request);
        }

        @Override
        public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(PersonalTaxRequest request) {
            return calculator.optimized(request);
        }

        @Override
        public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
                PersonalTaxRequest request, java.util.Map<PersonId, Money> estateGiftsClaimedByEstate) {
            return calculator.optimized(request, estateGiftsClaimedByEstate);
        }

        @Override
        public Money pensionSplitMargin(Province giver, Province receiver) {
            return calculator.pensionSplitMargin(giver, receiver);
        }

        @Override
        public ProvincialSolverBounds solverBounds(Province province) {
            return calculator.solverBounds(province);
        }

        @Override
        public OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request) {
            return calculator.optimizedAndGiven(request);
        }

        @Override
        public OptimizedAndGiven optimizedAndGiven(
                PersonalTaxRequest request, java.util.Map<PersonId, Money> estateGiftsClaimedByEstate) {
            return calculator.optimizedAndGiven(request, estateGiftsClaimedByEstate);
        }

        @Override
        public OptimizedAndGiven optimizedAndGivenForTrial(
                PersonalTaxRequest request, java.util.Map<PersonId, Money> estateGiftsClaimedByEstate) {
            return calculator.optimizedAndGivenForTrial(request, estateGiftsClaimedByEstate);
        }

        @Override
        public PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request) {
            var gains = new java.util.HashMap<PersonId, SharesOnFinalReturn>();
            var people = request.request().getPeople();
            for (int i = 0; i < people.size(); i++) {
                var asked = household.getPeople().get(i);
                var shares = SharesOnFinalReturn.of(
                        people.get(i).getSharesGainOrLoss().minus(asked.getSharesGainOrLoss()),
                        people.get(i).getCapitalLossesTransferred().minus(asked.getCapitalLossesTransferred()));
                gains.put(people.get(i).getId(), shares);
            }
            filed.add(nonNil(gains));
            return calculator.calculate(request);
        }

        @Override
        public MarginalRates marginalRates(Year year, com.jagsits.financial.common.Province province, int age) {
            return calculator.marginalRates(year, province, age);
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return calculator.tablesUsed(year);
        }
    }

    /**
     * A filing as personal tax chooses that personal tax refuses (no entry naming it: here the fallback of an entry
     * refused) is refused with what the filings before it refused, not alone: the returns without the shares' entry
     * refused on its own field, then the double tax's return, its entry refused too, refused as personal tax chooses.
     */
    @Test
    void aRefusalAsPersonalTaxChoosesIsGatheredWithTheEntries() {
        var request = request("final-return-elections-given");
        var entries = request.getFinalReturnElections().stream()
                .map(entry ->
                        entry.findDeceasedId().isEmpty() || entry.findWay().orElseThrow() == Way.DOUBLE_TAX
                                ? entry.withElections(entry.getElections()
                                        .withPeople(entry.getElections().getPeople().stream()
                                                .map(person -> person.withGiftsClaimed(Money.of("20000")))
                                                .toList()))
                                : entry)
                .toList();
        var refused = ValidationError.of("people[0].age", "refused with the shares");
        var personal = new RefusingWithShares(PersonalTaxEngineTestUtils.calculator(), refused);
        assertThatThrownBy(() -> pure(personal, corporateTax())
                        .calculated(
                                withWindUpElections(request.withFinalReturnElections(entries)),
                                new DefaultSharesAtDeathCalculator.Asking()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                // A set, in no particular order (docs/api.md): Set.copyOf's differs from run to run.
                                .containsExactlyInAnyOrder(
                                        "finalReturnElections[0].elections.people[0].giftsClaimed",
                                        "finalReturns.people[0].age"));
    }

    /** Personal tax refusing every filing as it chooses where a person's gain on their shares isn't nil. */
    private static final class RefusingWithShares implements PersonalTaxCalculator {

        private final PersonalTaxCalculator calculator;
        private final ValidationError refused;

        RefusingWithShares(PersonalTaxCalculator calculator, ValidationError refused) {
            this.calculator = calculator;
            this.refused = refused;
        }

        @Override
        public PersonalTaxResponse calculate(PersonalTaxRequest request) {
            return calculator.calculate(request);
        }

        @Override
        public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(PersonalTaxRequest request) {
            return calculator.optimized(request);
        }

        @Override
        public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
                PersonalTaxRequest request, java.util.Map<PersonId, Money> estateGiftsClaimedByEstate) {
            return calculator.optimized(request, estateGiftsClaimedByEstate);
        }

        @Override
        public Money pensionSplitMargin(Province giver, Province receiver) {
            return calculator.pensionSplitMargin(giver, receiver);
        }

        @Override
        public ProvincialSolverBounds solverBounds(Province province) {
            return calculator.solverBounds(province);
        }

        @Override
        public OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request) {
            return optimizedAndGiven(request, java.util.Map.of());
        }

        @Override
        public OptimizedAndGiven optimizedAndGiven(
                PersonalTaxRequest request, java.util.Map<PersonId, Money> estateGiftsClaimedByEstate) {
            if (request.getPeople().stream()
                    .anyMatch(p -> !p.getSharesGainOrLoss().equals(Money.ZERO))) {
                throw new InvalidRequestException(List.of(refused));
            }
            return calculator.optimizedAndGiven(request, estateGiftsClaimedByEstate);
        }

        @Override
        public PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request) {
            return calculator.calculate(request);
        }

        @Override
        public MarginalRates marginalRates(Year year, com.jagsits.financial.common.Province province, int age) {
            return calculator.marginalRates(year, province, age);
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return calculator.tablesUsed(year);
        }
    }

    /** On the electing path the pure calculation's filings are the rules': no corporate call of its own. */
    @Test
    void thePureFilingsAreTheRules() {
        var request = request("holdco");
        var corporate = new Counting(corporateTax());
        new ElectingSharesAtDeathCalculator(pure(corporate)).calculate(request);
        assertThat(corporate.pure).hasValue(0);
    }

    /** Each filing's elections are those corporate tax's electing calculator chooses for that wind-up. */
    @Test
    void theElectionsChosenAreCorporateTaxs() {
        var request = request("holdco");
        var filed = withWindUpElections(elected(request, calculate(request)));
        var whole = filed.getWindUpElections().stream()
                .filter(e -> e.findFiftyPercentSolutionCapitalDividend().isEmpty())
                .findFirst()
                .orElseThrow();
        var group = whole.getCorporations().stream()
                .map(e -> request.getCorporations().stream()
                        .filter(c -> c.getId().equals(e.getId()))
                        .findFirst()
                        .orElseThrow())
                .toList();
        var optimized = corporateTax()
                .optimized(CorporateTaxRequest.builder()
                        .year(request.getWindUpYear())
                        .corporations(group)
                        .build());
        assertThat(whole.getCorporations())
                .isEqualTo(optimized.request().request().getCorporations().stream()
                        .map(CorporateTaxElections::of)
                        .toList());
    }

    /** An entry naming no wind-up the calculation files is refused on it. */
    @Test
    void anEntryNamingNoFilingIsRefused() {
        var request = request("holdco");
        var filed = withWindUpElections(elected(request, calculate(request)));
        var first = filed.getWindUpElections().getFirst();
        var strayCorporations = first.getCorporations().stream()
                .map(c -> c.getId().equals(first.getCorporationId())
                                && c.findWindUp().isPresent()
                        ? c.withWindUp(c.findWindUp().get().withCapitalDividendElected(null))
                        : c)
                .toList();
        var stray =
                first.withFiftyPercentSolutionCapitalDividend(Money.of("1.23")).withCorporations(strayCorporations);
        var entries = new java.util.ArrayList<>(filed.getWindUpElections());
        entries.add(stray);
        var place = entries.size() - 1;
        var invalid = filed.withWindUpElections(entries);
        assertThat(validator().validate(invalid)).isEmpty();
        assertThatThrownBy(() -> calculate(invalid))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("windUpElections[" + place + "]"));
    }

    /** A subsidiary cycle in corporations does not overflow validation of windUpElections. */
    @Test
    void subsidiaryCycleDoesNotOverflowValidation() {
        var request = request("holdco");
        var c = request.getCorporations().getFirst();
        var cycle = c.withWindUp(c.getWindUp().toBuilder()
                .subsidiaries(
                        List.of(Subsidiary.builder().corporationId(c.getId()).build()))
                .build());
        var entry = SharesAtDeathCalculator.WindUpElections.builder()
                .corporationId(c.getId())
                .corporations(
                        List.of(CorporateTaxElections.builder().id(c.getId()).build()))
                .build();
        var invalid = request.withCorporations(List.of(cycle)).withWindUpElections(List.of(entry));
        assertThat(validator().validate(invalid)).isNotEmpty();
    }

    /** Non-election fact fields under windUp stay on corporations[k], not windUpElections[f]. */
    @Test
    void windUpFactFieldsRouteToCorporationsNotWindUpElections() {
        var request = request("holdco");
        var id = request.getCorporations().getFirst().getId();
        var fact = WindUpElectionsOfTheRequest.Validator.onTheEntry(
                ValidationError.of("corporations[0].windUp.distributedOnWindingUp", "msg"), 0, List.of(id), request);
        var election = WindUpElectionsOfTheRequest.Validator.onTheEntry(
                ValidationError.of("corporations[0].windUp.fundsDistributed", "msg"), 0, List.of(id), request);
        assertThat(fact.field()).isEqualTo("corporations[0].windUp.distributedOnWindingUp");
        assertThat(election.field()).isEqualTo("windUpElections[0].corporations[0].windUp.fundsDistributed");
    }

    /** Partial provincialInstalments on the corporation does not conflict with completing it on windUpElections. */
    @Test
    void partialProvincialInstalmentsMergesWithoutConflict() {
        var request = request("holdco");
        var c = request.getCorporations().getFirst();
        var withProvinceOnly =
                c.withProvincialInstalments(OntarioInstalments.builder().build());
        var entry = SharesAtDeathCalculator.WindUpElections.builder()
                .corporationId(c.getId())
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(c.getId())
                        .provincialInstalments(OntarioInstalments.builder()
                                .instalmentOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                                .build())
                        .build()))
                .build();
        var valid = request.withCorporations(List.of(withProvinceOnly)).withWindUpElections(List.of(entry));
        assertThat(validator().validate(valid)).isEmpty();
    }

    /** Both carry-back forms on a windUpElections entry, or across corporations[k] and windUpElections[f], are refused. */
    @Test
    void carryBackBothFormsOnWindUpElectionsOrAcrossCorporationAndEntryRefused() {
        var request = request("holdco");
        var c = request.getCorporations().getFirst();
        var bothOnEntry = SharesAtDeathCalculator.WindUpElections.builder()
                .corporationId(c.getId())
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(c.getId())
                        .claims(CorporateTaxElections.Claimed.builder()
                                .carryBack(CorporateTaxElections.CarryBackElections.builder()
                                        .capitalLossToFirstYear(Money.of(2000))
                                        .netCapitalLossToFirstYear(Money.of(1000))
                                        .build())
                                .build())
                        .build()))
                .build();
        assertThat(validator().validate(request.withCorporations(List.of(c)).withWindUpElections(List.of(bothOnEntry))))
                .isNotEmpty();

        var corpWithFull = c.withClaims(
                c.getClaims().withCarryBack(c.getClaims().getCarryBack().withCapitalLossToFirstYear(Money.of(2000))));
        var entryWithNet = SharesAtDeathCalculator.WindUpElections.builder()
                .corporationId(c.getId())
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(c.getId())
                        .claims(CorporateTaxElections.Claimed.builder()
                                .carryBack(CorporateTaxElections.CarryBackElections.builder()
                                        .netCapitalLossToFirstYear(Money.of(1000))
                                        .build())
                                .build())
                        .build()))
                .build();
        assertThat(validator()
                        .validate(request.withCorporations(List.of(corpWithFull))
                                .withWindUpElections(List.of(entryWithNet))))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("windUpElections[0].corporations[0].claims.carryBack.netCapitalLossToFirstYear");
    }

    /** When a corporation gives its own capitalDividendElected, no duplicate 50% solution filing is demanded. */
    @Test
    void corporationCapitalDividendElectedNeedsOnlyTheWholeFiling() {
        var request = request("fifty-percent-best-capital-dividend");
        var c = request.getCorporations().getFirst();
        var givenLine100 = request.withCorporations(
                List.of(c.withWindUp(c.getWindUp().withCapitalDividendElected(Money.of("10000")))));
        var chosen = calculate(givenLine100);
        var filed = withWindUpElections(elected(givenLine100, chosen));
        assertThat(filed.getWindUpElections()).hasSize(1);
        assertThat(filed.getWindUpElections().getFirst().findFiftyPercentSolutionCapitalDividend())
                .isEmpty();
        assertThat(validator().validate(filed)).isEmpty();
    }

    /** On the pure path a filing whose entry leaves an election out is refused on the entry. */
    @Test
    void aFilingWithAnElectionLeftOutIsRefused() {
        var request = request("holdco");
        var filed = withWindUpElections(elected(request, calculate(request)));
        var entries = new java.util.ArrayList<>(filed.getWindUpElections());
        var first = entries.getFirst();
        var top = first.getCorporations().getLast();
        entries.set(
                0,
                first.withCorporations(
                        List.of(top.withWindUp(top.findWindUp().orElseThrow().withFundsDistributed(null)))));
        assertThatThrownBy(() -> calculate(filed.withWindUpElections(entries)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("windUpElections[0]"));
    }

    /**
     * {@code MOST_TO_ESTATE}: no whole cent within $5 of the line 100 chosen, nor any of ten drawn over [0, the CDA's
     * part], leaves the estate's 50% solution more than the search's stated bound above it; every cent where that part
     * is $20 or less. The bound is the convention's band (docs/model/shares-at-death.md, 50% solution capital
     * dividend), at its most for the request.
     */
    @ParameterizedTest
    @ValueSource(strings = {"fifty-percent-best-capital-dividend", "fifty-percent-solution"})
    void noCapitalDividendLeavesTheEstateMore(String scenario) {
        var request = request(scenario).toBuilder()
                .holdings(request(scenario).getHoldings().stream()
                        .map(h -> h.withWay(Way.FIFTY_PERCENT_SOLUTION))
                        .toList())
                .build();
        var chosen = calculate(request);
        var holding = request.getHoldings().getFirst();
        var deceased = getRequired(chosen.deceased(), holding.getHolderId());
        var made = getRequired(deceased.holdings(), holding.getCorporationId()).elections();
        assertThat(made).singleElement().satisfies(e -> assertThat(e.policy()).isEqualTo("MOST_TO_ESTATE"));
        long at = cents(made.getFirst().amount());
        long part = cents(getRequired(chosen.corporations(), holding.getCorporationId())
                .getWindUp()
                .capitalDividend());
        Money most = deceased.fiftyPercentSolution().toHeirs();
        BigDecimal band = CapitalDividendBand.atMost(
                SharesAtDeathTestUtils.normalizer().normalize(request), PersonalTaxEngineTestUtils.calculator());
        var random = new Random(scenario.hashCode());
        var tried = part <= 2_000
                ? LongStream.rangeClosed(0, part).boxed().toList()
                : LongStream.concat(
                                LongStream.rangeClosed(Math.max(0, at - WITHIN), Math.min(part, at + WITHIN)),
                                random.longs(DRAWN, 0, part + 1))
                        .boxed()
                        .toList();
        tried.parallelStream().forEach(cents -> {
            var at100 = request.withHoldings(
                    List.of(holding.withFiftyPercentSolutionCapitalDividend(Money.of(BigDecimal.valueOf(cents, 2)))));
            Money toEstate = getRequired(calculate(at100).deceased(), holding.getHolderId())
                    .fiftyPercentSolution()
                    .toHeirs();
            assertThat(toEstate.minus(most).amount())
                    .as("line 100 at %s cents", cents)
                    .isLessThanOrEqualTo(band);
        });
    }

    /**
     * {@code MOST_TO_HEIRS}: the way taken leaves the heirs the most of the three, the first in Way's order on a tie;
     * with two estates, each keeps its way on the other's.
     */
    @ParameterizedTest
    @ValueSource(strings = {"ways-out-tie", "two-deaths", "holdco", "insurance-cda"})
    void theWayTakenLeavesTheHeirsTheMost(String scenario) {
        var request = request(scenario);
        var chosen = calculate(request);
        var elected = elected(request, chosen);
        chosen.deceased().forEach((person, d) -> {
            assertThat(d.elections())
                    .singleElement()
                    .satisfies(e -> assertThat(e.policy()).isEqualTo("MOST_TO_HEIRS"));
            for (var other : Way.values()) {
                if (d.findOutcome(other).isEmpty()) {
                    continue;
                }
                var tried = calculate(withWay(elected, person, other));
                Money taken =
                        getRequired(chosen.deceased(), person).outcome(d.way()).toHeirs();
                Money there =
                        getRequired(tried.deceased(), person).outcome(other).toHeirs();
                if (other.compareTo(d.way()) < 0) {
                    assertThat(there).as("%s %s", person, other).isLessThan(taken);
                } else {
                    assertThat(there).as("%s %s", person, other).isLessThanOrEqualTo(taken);
                }
            }
        });
    }

    /**
     * NOT_ELECTED, what it promises (docs/testing.md, A calculator, complete, 10): a number left out files nil, every
     * share rolled over, the row's elections saying so; given nil, the same row, no election reported chosen.
     */
    @Test
    void aNumberLeftOutIsNotElected() {
        var request = request("spouse-rollover-policy");
        assertThat(request.getHoldings().getFirst().findSubsection70_5ElectedShares())
                .isEmpty();
        var chosen = calculate(request);
        var row = getRequired(chosen.rolledOver(), PersonId.of("alex")).getFirst();
        assertThat(row.subsection70_5ElectedShares()).isZero();
        assertThat(row.capitalGain()).isNull();
        assertThat(row.recipientCost())
                .isEqualTo(request.getHoldings().getFirst().getSharesAdjustedCostBase());
        assertThat(row.elections()).singleElement().satisfies(e -> {
            assertThat(e.election()).isEqualTo(ElectingSharesAtDeathCalculator.SUBSECTION_70_5_ELECTED_SHARES);
            assertThat(e.policy()).isEqualTo(SharesAtDeathPolicy.Subsection70_5ElectedShares.NOT_ELECTED.name());
        });
        var given = calculate(request.withHoldings(request.getHoldings().stream()
                .map(h -> h.withSubsection70_5ElectedShares(BigDecimal.ZERO))
                .toList()));
        var givenRow = getRequired(given.rolledOver(), PersonId.of("alex")).getFirst();
        assertThat(givenRow.elections()).isEmpty();
        assertThat(givenRow.toBuilder().elections(List.of()).build())
                .isEqualTo(row.toBuilder().elections(List.of()).build());
        assertThat(given.finalReturns()).isEqualTo(chosen.finalReturns());
    }

    /**
     * Every holding passing to the spouse: the deceased's return with the rows' gains is a filing of its own, its entry
     * ({@code deceasedId} alone) filed as given on personal tax's pure path, as the estate's filings are, the returns
     * the same as personal tax chooses them where the entry gives its choice; an entry naming a way, none being
     * reported, is refused.
     */
    @Test
    void theReturnWithTheSpousesSharesTakesItsEntry() {
        var request = request("spouse-rollover-elected");
        var alex = PersonId.of("alex");
        var chosen = calculate(request);
        var gains = java.util.Map.of(
                alex,
                SharesOnFinalReturn.gain(getRequired(chosen.schedule3(), alex).sharesGainOrLoss()));
        var personal = PersonalTaxEngineTestUtils.calculator();
        var entry = FinalReturnElections.builder()
                .deceasedId(alex)
                .elections(notTheRules(
                        PersonalTaxElections.of(personal.optimized(withGains(request.getFinalReturns(), gains))
                                .request()
                                .request())))
                .build();
        var filed = new java.util.ArrayList<java.util.Map<PersonId, SharesOnFinalReturn>>();
        var given = new ElectingSharesAtDeathCalculator(
                        pure(new GainsFiled(personal, request.getFinalReturns(), filed), corporateTax()))
                .calculate(request.withFinalReturnElections(List.of(entry)));
        assertThat(filed).contains(gains);
        chosen.finalReturns().people().forEach((id, person) -> {
            var other = getRequired(given.finalReturns().people(), id);
            assertThat(other.tax().withMarginalRate(person.tax().marginalRate()))
                    .as("%s", id)
                    .isEqualTo(person.tax());
        });
        assertThat(given.rolledOver()).isEqualTo(chosen.rolledOver());
        assertThatThrownBy(() -> calculate(request.withFinalReturnElections(List.of(entry.withWay(Way.DOUBLE_TAX)))))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("finalReturnElections[0]"));
    }

    /** A number given is filed as given: the row's number is it, and no election is reported chosen. */
    @Test
    void aNumberGivenIsFiledAsGiven() {
        var request = request("spouse-rollover-elected");
        var given = request.getHoldings().getFirst().findSubsection70_5ElectedShares();
        assertThat(given).hasValueSatisfying(n -> assertThat(n).isPositive());
        var row = getRequired(calculate(request).rolledOver(), PersonId.of("alex"))
                .getFirst();
        assertThat(row.subsection70_5ElectedShares()).isEqualByComparingTo(given.orElseThrow());
        assertThat(row.elections()).isEmpty();
    }

    /**
     * With a holding passing to the estate beside those passing to the spouse, the estate's elections are chosen as
     * they'd be with the spouse's numbers given as the policy fills them: the spouse's number, chosen or given, moves
     * none of the estate's.
     */
    @Test
    void theEstatesElectionsAreUnchangedByTheSpouses() {
        var scenario = request("spouse-rollover-and-estate");
        var leftOut = scenario.withHoldings(scenario.getHoldings().stream()
                .map(h -> scenario.passesToTheEstate(h) ? h.withWay(null) : h.withSubsection70_5ElectedShares(null))
                .toList());
        var givenNil = leftOut.withHoldings(leftOut.getHoldings().stream()
                .map(h -> leftOut.passesToTheEstate(h) ? h : h.withSubsection70_5ElectedShares(BigDecimal.ZERO))
                .toList());
        var chosen = calculate(leftOut);
        var filed = calculate(givenNil);
        assertThat(getRequired(chosen.rolledOver(), PersonId.of("alex")))
                .allSatisfy(row -> assertThat(row.elections()).isNotEmpty());
        assertThat(getRequired(filed.rolledOver(), PersonId.of("alex")))
                .allSatisfy(row -> assertThat(row.elections()).isEmpty());
        assertThat(getRequired(chosen.deceased(), PersonId.of("alex")).elections())
                .isNotEmpty();
        assertThat(chosen.deceased()).isEqualTo(filed.deceased());
        assertThat(chosen.finalReturns()).isEqualTo(filed.finalReturns());
    }

    /** The pure calculator can't be handed a request leaving an election out: every one missing named together. */
    @Test
    void thePureCalculatorRefusesEveryMissingElection() {
        var request = request("fifty-percent-best-capital-dividend")
                .withHoldings(request("fifty-percent-best-capital-dividend").getHoldings().stream()
                        .map(h -> h.withWay(null))
                        .toList());
        var capitalDividends = new com.jagsits.financial.common.Election<SharesAtDeathRequest>() {
            @Override
            public String formLine() {
                return ElectingSharesAtDeathCalculator.CAPITAL_DIVIDEND;
            }

            @Override
            public boolean given(SharesAtDeathRequest r) {
                return r.getHoldings().stream()
                        .allMatch(
                                h -> h.findFiftyPercentSolutionCapitalDividend().isPresent());
            }
        };
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Elected.of(request, List.of(capitalDividends, ElectingSharesAtDeathCalculator.WAYS)))
                .withMessage("Elections not given: T2054 line 100, ITA s. 164(6) and 83(2)");
    }

    /** Line 100 past the deemed dividend is refused on the holding's fiftyPercentSolutionCapitalDividend (s. 83(2)). */
    @Test
    void line100PastDeemedDividendIsRefusedOnTheHolding() {
        var request = request("fifty-percent-best-capital-dividend");
        var holding = request.getHoldings().getFirst();
        var invalid =
                request.withHoldings(List.of(holding.withFiftyPercentSolutionCapitalDividend(Money.of("3000000"))));
        assertThatThrownBy(() -> calculate(invalid))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("holdings[0].fiftyPercentSolutionCapitalDividend"));
    }

    /** Line 100 given where the wind-up distributes nothing is refused on the holding (s. 83(2), 88(2)(b)(i)). */
    @Test
    void line100OnNoDistributionIsRefused() {
        var request = request("fifty-percent-best-capital-dividend");
        var emptyCorp = request.getCorporations().getFirst();
        var noCash = emptyCorp.withWindUp(emptyCorp.getWindUp().withCash(Money.ZERO));
        var holding = request.getHoldings().getFirst();
        var invalid = request.withCorporations(List.of(noCash))
                .withHoldings(List.of(holding.withFiftyPercentSolutionCapitalDividend(Money.of("100"))));
        assertThatThrownBy(() -> calculate(invalid))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("holdings[0].fiftyPercentSolutionCapitalDividend"));
    }

    /** Two estates both taking the 50% solution with different line 100s are refused (s. 84(2), 88(2)(b)(iv)). */
    @Test
    void coHoldersTakingFiftyPercentWithDifferentLine100sAreRefused() {
        var request = request("ways-out-tie");
        var first = request.getHoldings().get(0);
        var second = request.getHoldings().get(1);
        var givenWays = request.withHoldings(List.of(
                first.withWay(Way.FIFTY_PERCENT_SOLUTION).withFiftyPercentSolutionCapitalDividend(Money.of("0.11")),
                second.withWay(Way.FIFTY_PERCENT_SOLUTION).withFiftyPercentSolutionCapitalDividend(Money.of("0.36"))));
        assertThat(validator().validate(givenWays))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("holdings[1].fiftyPercentSolutionCapitalDividend");

        var oneChosen = request.withHoldings(List.of(
                first.withWay(null).withFiftyPercentSolutionCapitalDividend(Money.of("0.11")),
                second.withWay(Way.FIFTY_PERCENT_SOLUTION).withFiftyPercentSolutionCapitalDividend(Money.of("0.36"))));
        assertThat(validator().validate(oneChosen)).isEmpty();
        assertThatThrownBy(() -> calculate(oneChosen))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("holdings[1].fiftyPercentSolutionCapitalDividend"));
    }

    /** A holding's worked-back line 100 is reported without a policy; a non-50% holding reports no line 100. */
    @Test
    void line100ReportedWithoutPolicyWhenWorkedBackAndOnlyOnFiftyPercentSolution() {
        var workedBack = calculate(request("given-fixed-claim-refund-kept"));
        var workedBackHolding = workedBack.deceased().values().iterator().next();
        assertThat(workedBackHolding.way()).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
        assertThat(workedBackHolding.holdings().values())
                .singleElement()
                .satisfies(h -> assertThat(h.elections()).singleElement().satisfies(e -> {
                    assertThat(e.election()).isEqualTo(ElectingSharesAtDeathCalculator.CAPITAL_DIVIDEND);
                    assertThat(e.policy()).isNull();
                }));

        var notFifty = calculate(request("holdco"));
        var notFiftyDeceased = notFifty.deceased().values().iterator().next();
        assertThat(notFiftyDeceased.way()).isNotEqualTo(Way.FIFTY_PERCENT_SOLUTION);
        assertThat(notFiftyDeceased.holdings().values())
                .allSatisfy(h -> assertThat(h.elections()).isEmpty());
    }

    /** Corporate tax's request-level rules run on each group of corporations[] (@ValidCorporations). */
    @Test
    void requestLevelCorporateRulesRunOnCorporations() {
        var request = request("holdco");
        var holdco = request.getCorporations().getFirst();
        var bad = holdco.withWindUp(
                holdco.getWindUp().withDistributedOnWindingUp(true).withFundsDistributed(Money.of("100")));
        var invalid = request.withCorporations(List.of(bad));
        assertThat(validator().validate(invalid))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("corporations[0].windUp.fundsDistributed");
    }

    /**
     * A subsidiary's capitalDividendElected error in windUpElections stays on the subsidiary's entry even when the
     * parent is filed at a 50% solution line 100.
     */
    @Test
    void subsidiaryCapitalDividendErrorInWindUpElectionsStaysOnSubsidiaryEntry() {
        var base = request("fifty-percent-best-capital-dividend");
        var holdco = base.getCorporations().getFirst();
        var subId = com.jagsits.financial.common.id.CorporationId.of("subco");
        var sub = com.jagsits.financial.corporate.tax.CorporateTaxYear.builder()
                .id(subId)
                .name("SubCo")
                .windUp(com.jagsits.financial.corporate.tax.WindUpYear.builder()
                        .cash(Money.of("1000"))
                        .build())
                .build();
        var parentWithSub = holdco.withWindUp(holdco.getWindUp().toBuilder()
                .subsidiaries(List.of(Subsidiary.builder()
                        .corporationId(subId)
                        .payoutShare(com.jagsits.financial.common.Rate.ONE)
                        .sharesAdjustedCostBase(Money.ZERO)
                        .build()))
                .build());
        var withSub = base.withCorporations(List.of(sub, parentWithSub))
                .withHoldings(List.of(
                        base.getHoldings().getFirst().withFiftyPercentSolutionCapitalDividend(Money.of("10000"))));
        var filed = withWindUpElections(withSub);
        var entries = new java.util.ArrayList<>(filed.getWindUpElections());
        int fiftyPlace = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).findFiftyPercentSolutionCapitalDividend().isPresent()) {
                fiftyPlace = i;
                break;
            }
        }
        assertThat(fiftyPlace).isGreaterThanOrEqualTo(0);
        var entry = entries.get(fiftyPlace);
        var badCorporations = entry.getCorporations().stream()
                .map(c -> c.getId().equals(subId)
                        ? c.withWindUp(c.findWindUp().orElseThrow().withCapitalDividendElected(Money.of("5000")))
                        : c)
                .toList();
        entries.set(fiftyPlace, entry.withCorporations(badCorporations));
        var invalid = filed.withWindUpElections(entries);
        int expectedPlace = fiftyPlace;
        assertThatThrownBy(() -> calculate(invalid))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("windUpElections[" + expectedPlace
                                        + "].corporations[0].windUp.capitalDividendElected")
                                .doesNotContain("holdings[0].fiftyPercentSolutionCapitalDividend"));
    }

    /**
     * With nil CDA and one co-holder electing line 100 past CDA (Part III tax) while the other leaves line 100 out,
     * both 50% holdings share the one Part-III-reduced wind-up and capital dividend (s. 84(2), 88(2)(b)(iv)).
     */
    @Test
    void coHoldersWithNilCdaShareGivenLine100PastCda() {
        var base = request("ways-out-tie");
        var corp = base.getCorporations().getFirst();
        var nilCda = corp.withOpening(null).withWindUp(corp.getWindUp().withCash(Money.of("10000")));
        var first = base.getHoldings().get(0);
        var second = base.getHoldings().get(1);
        var asked = base.withCorporations(List.of(nilCda))
                .withHoldings(List.of(
                        first.withWay(Way.FIFTY_PERCENT_SOLUTION)
                                .withFiftyPercentSolutionCapitalDividend(Money.of("1000")),
                        second.withWay(Way.FIFTY_PERCENT_SOLUTION).withFiftyPercentSolutionCapitalDividend(null)));
        var result = calculate(asked);
        var h1 = getRequired(getRequired(result.deceased(), first.getHolderId()).holdings(), corp.getId());
        var h2 =
                getRequired(getRequired(result.deceased(), second.getHolderId()).holdings(), corp.getId());
        assertThat(h1.corporationWindUp()).isEqualTo(h2.corporationWindUp());
        assertThat(h1.corporationWindUp().capitalDividend()).isEqualTo(Money.of("1000"));
        assertThat(h1.paid().capital().plus(h2.paid().capital())).isEqualTo(Money.of("1000"));
        assertThat(h2.elections())
                .singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(Money.of("1000")));
    }

    /**
     * When one co-holder gives 50% solution with a higher line 100 and the other leaves way and line 100 out, the
     * second co-holder's chosen way is evaluated at the first co-holder's given line 100 (MOST_TO_HEIRS).
     */
    @Test
    void coHolderLeavingWayAndLine100OutEvaluatesAtGivenCoHolderLine100() {
        var base = request("ways-out-tie");
        var first = base.getHoldings().get(0);
        var second = base.getHoldings().get(1);
        var asked = base.withHoldings(List.of(
                first.withWay(Way.FIFTY_PERCENT_SOLUTION).withFiftyPercentSolutionCapitalDividend(Money.of("0.58")),
                second.withWay(null).withFiftyPercentSolutionCapitalDividend(null)));
        var chosen = calculate(asked);
        var secondWay = getRequired(chosen.deceased(), second.getHolderId()).way();
        Money taken = getRequired(chosen.deceased(), second.getHolderId())
                .outcome(secondWay)
                .toHeirs();
        for (var other : Way.values()) {
            if (getRequired(chosen.deceased(), second.getHolderId())
                    .findOutcome(other)
                    .isEmpty()) {
                continue;
            }
            var tried = calculate(asked.withHoldings(List.of(
                    first.withWay(Way.FIFTY_PERCENT_SOLUTION).withFiftyPercentSolutionCapitalDividend(Money.of("0.58")),
                    second.withWay(other)
                            .withFiftyPercentSolutionCapitalDividend(
                                    other == Way.FIFTY_PERCENT_SOLUTION ? Money.of("0.58") : null))));
            Money there = getRequired(tried.deceased(), second.getHolderId())
                    .outcome(other)
                    .toHeirs();
            assertThat(there).as("second %s", other).isLessThanOrEqualTo(taken);
        }
    }

    private static SharesAtDeathRequest withWay(SharesAtDeathRequest request, PersonId person, Way way) {
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> h.getHolderId().equals(person) ? h.withWay(way) : h)
                .toList());
    }

    /** The request with each election the response reports chosen given as it was chosen. */
    private static SharesAtDeathRequest elected(SharesAtDeathRequest request, SharesAtDeath chosen) {
        var withHoldings = request.withHoldings(request.getHoldings().stream()
                .map(h -> {
                    var deceased = getRequired(chosen.deceased(), h.getHolderId());
                    var held = h.withWay(deceased.way());
                    var made = getRequired(deceased.holdings(), h.getCorporationId())
                            .elections();
                    return made.isEmpty()
                            ? held
                            : held.withFiftyPercentSolutionCapitalDividend(
                                    made.getFirst().amount());
                })
                .toList());
        var estates = new java.util.ArrayList<>(withHoldings.getEstates());
        chosen.deceased()
                .forEach((person, d) -> d.elections().stream()
                        .filter(e -> e.election().equals(ElectingSharesAtDeathCalculator.LOSS_CARRIED_BACK))
                        .findFirst()
                        .ifPresent(made -> {
                            for (int i = 0; i < estates.size(); i++) {
                                if (estates.get(i).getDeceasedId().equals(person)) {
                                    estates.set(i, estates.get(i).withLossCarriedBack(made.amount()));
                                    return;
                                }
                            }
                            estates.add(SharesAtDeathCalculator.Estate.builder()
                                    .deceasedId(person)
                                    .lossCarriedBack(made.amount())
                                    .build());
                        }));
        return withHoldings.withEstates(estates);
    }

    private static SharesAtDeath withoutElections(SharesAtDeath response) {
        var deceased = new java.util.LinkedHashMap<PersonId, SharesAtDeath.Deceased>();
        response.deceased().forEach((person, d) -> {
            var holdings = new java.util.LinkedHashMap<>(d.holdings());
            holdings.replaceAll((_, h) -> h.toBuilder().elections(List.of()).build());
            deceased.put(
                    person,
                    d.toBuilder().holdings(holdings).elections(List.of()).build());
        });
        return response.toBuilder().deceased(deceased).build();
    }

    private static SharesAtDeathRequest withWindUpElections(SharesAtDeathRequest elected) {
        var asking = new DefaultSharesAtDeathCalculator.Asking();
        var pure = pure(corporateTax());
        return pure.withWindUpElections(
                pure.withCapitalDividends(elected, asking, ElectingSharesAtDeathCalculator::searchCapitalDividend),
                asking);
    }

    private static SharesAtDeath withoutCorporationsElections(SharesAtDeath response) {
        var corporations = new java.util.LinkedHashMap<>(response.corporations());
        corporations.replaceAll((_, c) -> c.withElections(List.of()));
        return response.toBuilder().corporations(corporations).build();
    }

    private static CorporateTaxCalculator corporateTax() {
        return CorporateTaxTestUtils.calculator();
    }

    private static DefaultSharesAtDeathCalculator pure(CorporateTaxCalculator corporate) {
        return pure(PersonalTaxEngineTestUtils.calculator(), corporate);
    }

    private static DefaultSharesAtDeathCalculator pure(
            PersonalTaxCalculator personal, CorporateTaxCalculator corporate) {
        return new DefaultSharesAtDeathCalculator(
                personal, EstateIncomeTaxTestUtils.CALCULATOR, corporate, SharesAtDeathTestUtils.rules(), "test");
    }

    private static DefaultSharesAtDeathCalculator pureStoppedShort(
            CorporateTaxCalculator corporate, int capitalDividendLimit, int refundKeptRounds) {
        return new DefaultSharesAtDeathCalculator(
                PersonalTaxEngineTestUtils.calculator(),
                EstateIncomeTaxTestUtils.CALCULATOR,
                corporate,
                SharesAtDeathTestUtils.rules(),
                "test",
                capitalDividendLimit,
                refundKeptRounds,
                false);
    }

    /** Corporate tax's calls, counted by path. */
    private static final class Counting implements CorporateTaxCalculator {

        private final CorporateTaxCalculator calculator;
        private final AtomicInteger optimized = new AtomicInteger();
        private final AtomicInteger pure = new AtomicInteger();

        Counting(CorporateTaxCalculator calculator) {
            this.calculator = calculator;
        }

        @Override
        public Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(CorporateTaxRequest request) {
            optimized.incrementAndGet();
            return calculator.optimized(request);
        }

        @Override
        public CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried) {
            optimized.incrementAndGet();
            return calculator.tried(request, tried);
        }

        @Override
        public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
            pure.incrementAndGet();
            return calculator.calculate(request);
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return calculator.tablesUsed(year);
        }
    }

    private static long cents(Money money) {
        return money.amount().movePointRight(2).longValueExact();
    }

    /**
     * A line 100 search stopped short by its evaluations' limit says so, naming the deceased and the corporation, and
     * leaves the figures as the search's best; run to the end it says nothing (Solver.CAPITAL_DIVIDEND).
     */
    @Test
    void aCapitalDividendSearchThatStopsShortWarns() {
        var request = request("fifty-percent-best-capital-dividend");
        var complete = calculate(request);
        var stopped = new ElectingSharesAtDeathCalculator(pureStoppedShort(corporateTax(), 3, RefundKept.ROUNDS))
                .calculate(request);

        assertThat(complete.warnings()).isEmpty();
        assertThat(stopped.warnings()).singleElement().satisfies(w -> {
            assertThat(w.code()).isEqualTo("CAPITAL_DIVIDEND_NOT_SETTLED");
            assertThat(w.year()).isEqualTo(request.getYear());
            assertThat(w.about())
                    .containsExactly(
                            request.getHoldings().getFirst().getHolderId(),
                            request.getHoldings().getFirst().getCorporationId());
        });
    }

    /**
     * A line 100 search is never a quiet miss: stopped at any limit, it either settles on the cent the search run to
     * the end chooses or warns, a cent still at stake being short of the cent the law asks (s. 83(2)).
     */
    @Test
    void aCapitalDividendSearchStoppedShortOfTheCentWarns() {
        var request = request("fifty-percent-best-capital-dividend");
        var holding = request.getHoldings().getFirst();
        Money complete = chosenLine100(calculate(request), holding);
        for (int limit : new int[] {3, 10, 30, 100, 300, 1_000}) {
            var stopped = new ElectingSharesAtDeathCalculator(
                            pureStoppedShort(corporateTax(), limit, RefundKept.ROUNDS))
                    .calculate(request);
            boolean warned = stopped.warnings().stream().anyMatch(w -> w.code().equals("CAPITAL_DIVIDEND_NOT_SETTLED"));
            assertThat(warned || chosenLine100(stopped, holding).equals(complete))
                    .as("at %d evaluations: %s against %s", limit, chosenLine100(stopped, holding), complete)
                    .isTrue();
        }
    }

    /**
     * The class's breakpoint, from the law (s. 112(3.2)(a)): the estate's loss L on the shares is their value at death,
     * $60,000 (no paid-up capital returned), the gain at death G $60,000, the deemed dividend D $60,000 (s. 84(2)), the
     * holding the whole (s = 1). The reduction is the lesser of the capital dividends x and L less the taxable ones (D −
     * x) past half the lesser of L and G: [½·min(L, G) + max(0, s·D − L)] / s = $30,000, a cent of it from $30,000.01.
     * Line 100 there leaves the heirs the payout (the gifts' credits take the shares' tax), as does every cent to
     * $30,000.02 (from $30,000.03 the stop-loss's gain is taxed a cent): the convention elects the breakpoint, no line
     * 100 proved to leave the heirs more by more than the band, and the bounded search settles it with the heirs'
     * amount read at its anchors alone.
     */
    @Test
    void theClassesBreakpointFromTheLawIsElected() {
        var request = giftsAtTheBreakpoint(SharesAtDeathPolicy.LossCarriedBack.MOST_TO_ESTATE);
        var holding = request.getHoldings().getFirst();

        var response = calculate(request);

        assertThat(chosenLine100(response, holding)).isEqualTo(Money.of("30000.00"));
        assertThat(response.warnings()).isEmpty();
        // Settled by the bounded search: the levelled search, its fallback, never runs.
        var levelled = new java.util.concurrent.atomic.AtomicInteger();
        DefaultSharesAtDeathCalculator.CapitalDividendSearcher counted = (h, noise, high, ceiling, limit, evaluate) -> {
            levelled.incrementAndGet();
            return ElectingSharesAtDeathCalculator.searchCapitalDividend(h, noise, high, ceiling, limit, evaluate);
        };
        var chosen = pure(corporateTax())
                .withCapitalDividends(
                        request,
                        new DefaultSharesAtDeathCalculator.Asking(),
                        counted,
                        ElectingSharesAtDeathCalculator::searchLossCarriedBack);
        assertThat(levelled).hasValue(0);
        assertThat(chosen.getHoldings().getFirst().findFiftyPercentSolutionCapitalDividend())
                .contains(Money.of("30000.00"));
    }

    /**
     * Where the bound doesn't apply (the whole excess carried back, IN_FULL), the levelled search runs: held to 500
     * evaluations, the search on the ceiling at nil can't close the range where the T3's tax is nil (the heirs there the
     * payout, the ceiling the tax without the shares above it), so the proved least is asked and the search runs again
     * on the tight ceilings, which settle it on $30,000.02, the last of the cents leaving the heirs the payout. The
     * convention then elects the breakpoint, $30,000.00, which leaves them as much.
     */
    @Test
    void aLine100SearchUnsettledOnTheCeilingAtNilSettlesOnTheTightOnes() {
        var request = giftsAtTheBreakpoint(SharesAtDeathPolicy.LossCarriedBack.IN_FULL);
        var holding = request.getHoldings().getFirst();
        Money complete = chosenLine100(calculate(request), holding);
        record Search(@Nullable Money ceiling, Money found, boolean settled) {}
        var searches = new java.util.ArrayList<Search>();
        DefaultSharesAtDeathCalculator.CapitalDividendSearcher recorded =
                (h, noise, high, ceiling, limit, evaluate) -> {
                    var found = ElectingSharesAtDeathCalculator.searchCapitalDividend(
                            h, noise, high, ceiling, limit, evaluate);
                    searches.add(new Search(
                            ceiling, found.value(), found.convergence().missed().isZero()));
                    return found;
                };

        var chosen = pureStoppedShort(corporateTax(), 500, RefundKept.ROUNDS)
                .withCapitalDividends(
                        request,
                        new DefaultSharesAtDeathCalculator.Asking(),
                        recorded,
                        ElectingSharesAtDeathCalculator::searchLossCarriedBack);

        assertThat(searches).hasSize(2);
        var first = searches.get(0);
        var second = searches.get(1);
        assertThat(first.settled()).as("the search on the ceiling at nil").isFalse();
        assertThat(second.settled()).as("the search on the tight ceilings").isTrue();
        assertThat(second.ceiling()).isNotNull().isLessThan(first.ceiling());
        assertThat(second.found()).isEqualTo(Money.of("30000.02"));
        assertThat(complete).isEqualTo(Money.of("30000.00"));
        assertThat(chosen.getHoldings().getFirst().findFiftyPercentSolutionCapitalDividend())
                .contains(complete);
    }

    /** A holding wound up on the 50% solution whose class's breakpoint is $30,000, gifts on both returns. */
    private static SharesAtDeathRequest giftsAtTheBreakpoint(SharesAtDeathPolicy.LossCarriedBack lossCarriedBack) {
        var request = normalized(Json.mapper().readValue("""
                {
                  "year": 2026,
                  "finalReturns": {
                    "people": [
                      {"dateOfDeath": "2026-06-15", "id": "p1", "name": "Alex", "age": 80,
                       "rrifPayments": 100000, "ownGifts": 10000}
                    ]
                  },
                  "corporations": [
                    {"id": "holdco", "name": "HoldCo", "windUp": {"cash": 60000},
                     "opening": {"notional": {"cda": 40000}}}
                  ],
                  "holdings": [
                    {"holderId": "p1", "corporationId": "holdco", "sharesAdjustedCostBase": 0,
                     "way": "FIFTY_PERCENT_SOLUTION"}
                  ],
                  "estates": [{"deceasedId": "p1", "donations": 15000}]
                }
                """, SharesAtDeathRequest.class));
        return request.toBuilder()
                .policy(request.getPolicy().toBuilder()
                        .lossCarriedBack(lossCarriedBack)
                        .build())
                .build();
    }

    private static Money chosenLine100(SharesAtDeath response, SharesAtDeathCalculator.Holding holding) {
        var deceased = getRequired(response.deceased(), holding.getHolderId());
        return getRequired(deceased.holdings(), holding.getCorporationId())
                .elections()
                .getFirst()
                .amount();
    }

    /**
     * A corporation's refund kept that doesn't settle in its rounds is paid as the last round has it, and the response
     * says so, naming the corporation (Solver.REFUND_KEPT); settled in them all it says nothing.
     */
    @Test
    void aRefundKeptThatDoesNotSettleWarns() {
        var request = request("given-part-iii-1-another-holder");
        var complete = calculate(request);
        var stopped =
                new ElectingSharesAtDeathCalculator(pureStoppedShort(corporateTax(), 4_000, 1)).calculate(request);

        assertThat(complete.warnings()).extracting(Warning::code).doesNotContain("REFUND_KEPT_NOT_SETTLED");
        assertThat(stopped.warnings())
                .filteredOn(w -> w.code().equals("REFUND_KEPT_NOT_SETTLED"))
                .isNotEmpty()
                .allSatisfy(w -> assertThat(w.about()).hasSize(1));
    }

    /**
     * Given its preceding years the request's corporations are route-free: each subsidiary's payoutShare is worked from
     * its own wind-up (WindUpGroups), the figures those the given payoutShare (to its six places) gave.
     */
    @Test
    void routeFreeYearsAreWorkedFromTheSubsidiarysOwnWindUp() {
        var given = request("holder-capital-dividends-more");
        var routeFree = given.toBuilder()
                .corporations(given.getCorporations().stream()
                        .map(c -> c.withWindUp(c.getWindUp()
                                .withSubsidiaries(c.getWindUp().getSubsidiaries().stream()
                                        .map(s -> s.withPayoutShare(null))
                                        .toList())))
                        .toList())
                .precedingYears(List.of(CorporateTaxRequest.builder()
                        .year(given.findWindUpYear()
                                .or(given::findYear)
                                .orElseThrow()
                                .minusYears(1))
                        .corporations(given.getCorporations().stream()
                                .map(c -> c.withWindUp(null))
                                .toList())
                        .build()))
                .build();

        var expected = calculate(given);
        var actual = calculate(routeFree);

        actual.deceased()
                .forEach((person, d) -> assertThat(d.outcome(d.way()).toHeirs())
                        .isEqualTo(getRequired(expected.deceased(), person)
                                .outcome(d.way())
                                .toHeirs()));
    }

    /**
     * The wind-up's own loss carried back into a preceding year the request gives (precedingYears[], s. 111(1)(b),
     * 152(6)(c)): corporate tax's wire-contract-preceding-years, checked by hand, its 2026 year the corporation's
     * preceding one and Alex holding every share. OpCo's $10,000 capital loss on selling its investments carries its
     * $5,000 net capital loss back to 2026, whose reassessment refunds $2,509 and takes $1,534 off its RDTOH: it pays
     * out $29,025 ($27,492 of cash and investments and the $1,533 refund on its non-eligible dividend), $5,000 a capital
     * dividend; without the preceding year, the loss has nowhere to go and it pays out $28,050 ($14,983 and $10,000,
     * and its $3,067 RDTOH refunded on its non-eligible dividend, 38 1/3% of it being more).
     */
    @Test
    void aWindUpsLossIsCarriedBackIntoThePrecedingYearsGiven() {
        String request = """
                {
                  "year": 2026,
                  "windUpYear": 2027,
                  "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 50}]},
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "opening": {"notional": {"nonEligibleRdtoh": 3067, "cda": 10000}},
                      "windUp": {"cash": 14983, "investments": 10000, "investmentsCostBase": 20000}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [{"id": "opco", "name": "OpCo", "investmentIncome": {"capitalGains": 20000}}]
                    }
                  ],
                  "holdings": [{"holderId": "p1", "corporationId": "opco", "sharesAdjustedCostBase": 0}]
                }
                """;
        var read = Json.mapper().readValue(request, SharesAtDeathRequest.class);
        var carried = calculate(normalized(read));
        var alone =
                calculate(normalized(read.toBuilder().precedingYears(List.of()).build()));

        var windUp = getRequired(carried.corporations(), OPCO).getWindUp();
        assertThat(windUp.fundsDistributed()).isEqualTo(Money.of(29_025));
        assertThat(windUp.capitalDividend()).isEqualTo(Money.of(5_000));
        assertThat(getRequired(alone.corporations(), OPCO).getWindUp().fundsDistributed())
                .isEqualTo(Money.of(28_050));
    }

    /**
     * The wind-up year's non-capital loss carried back too (s. 111(1)(a), 152(6)(c)): corporate tax's carry-back chosen
     * from its preceding years, checked by hand, its 2028 year OpCo's wind-up with $100,000 of cash and Alex holding
     * every share. Its $50,000 business loss goes $30,000 to 2026 (its whole $3,509 of tax back) and $20,000 to 2027
     * ($2,240 back), so it pays out the $105,749; without the preceding years, the $100,000.
     */
    @Test
    void aWindUpsNonCapitalLossIsCarriedBackToo() {
        String request = """
                {
                  "year": 2027,
                  "windUpYear": 2028,
                  "finalReturns": {"people": [{"dateOfDeath": "2027-12-31", "id": "p1", "name": "Alex", "age": 50}]},
                  "corporations": [
                    {"id": "opco", "name": "OpCo", "activeBusinessIncome": -50000, "windUp": {"cash": 100000}}
                  ],
                  "precedingYears": [
                    {"year": 2027, "corporations": [{"id": "opco", "name": "OpCo", "activeBusinessIncome": 100000}]},
                    {"year": 2026, "corporations": [{"id": "opco", "name": "OpCo", "activeBusinessIncome": 30000}]}
                  ],
                  "holdings": [{"holderId": "p1", "corporationId": "opco", "sharesAdjustedCostBase": 0}]
                }
                """;
        var read = Json.mapper().readValue(request, SharesAtDeathRequest.class);

        assertThat(getRequired(calculate(normalized(read)).corporations(), OPCO)
                        .getWindUp()
                        .fundsDistributed())
                .isEqualTo(Money.of(105_749));
        assertThat(getRequired(
                                calculate(normalized(read.toBuilder()
                                                .precedingYears(List.of())
                                                .build()))
                                        .corporations(),
                                OPCO)
                        .getWindUp()
                        .fundsDistributed())
                .isEqualTo(Money.of(100_000));
    }

    /**
     * Value-at-death caps explicit Part IV carry-back claims (Schedule 4 lines 911 to 913) and combined lines
     * 901-903 + 911-913 to the value year's own non-capital loss left after a policy's s. 148(1) gain.
     */
    @Test
    void aValueYearsPartIVCarryBackIsCutToItsOwnLoss() {
        String template = """
                {
                  "year": 2027,
                  "windUpYear": 2027,
                  "finalReturns": {"people": [{"dateOfDeath": "2027-06-30", "id": "p1", "name": "Alex", "age": 70}]},
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "activeBusinessIncome": -5000,
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": %s,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "nonCapitalLossForPartIVToFirstYear": %s,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      },
                      "lifeInsurance": [{"id": "pol1", "date": "2027-06-30", "proceeds": 6000, "adjustedCostBasis": 1500}],
                      "windUp": {"cash": 56000, "paidUpCapital": 50000}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "dividendsReceived": [{"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}]
                        }
                      ]
                    }
                  ],
                  "lifeInsurancePolicies": [
                    {
                      "corporationId": "opco",
                      "insuredId": "p1",
                      "lifeInsuranceId": "pol1",
                      "cashSurrenderValue": 5500,
                      "adjustedCostBasis": 1500
                    }
                  ],
                  "holdings": [{"holderId": "p1", "corporationId": "opco", "sharesAdjustedCostBase": 1000}]
                }
                """;
        var partIVOnly = calculate(
                normalized(Json.mapper().readValue(template.formatted("0", "3000"), SharesAtDeathRequest.class)));
        var combined = calculate(
                normalized(Json.mapper().readValue(template.formatted("700", "3000"), SharesAtDeathRequest.class)));

        // Value year: $5,000 business loss less $4,000 s. 148(1) gain leaves $1,000 non-capital loss.
        // Lines 901-903 take first, then lines 911-913: 0+1000 cuts 2026 Part IV tax from $11,500 to $11,117 ($383
        // refund); 700+300 cuts it to $11,385 ($115 refund).
        assertThat(partIVOnly.deceased().get(PersonId.of("p1")).proceedsOfDisposition())
                .isEqualTo(Money.of("55883.00"));
        assertThat(combined.deceased().get(PersonId.of("p1")).proceedsOfDisposition())
                .isEqualTo(Money.of("55615.00"));
    }

    /**
     * When a subsidiary's carry-back refund reduces the parent's s. 112(3) capital loss on the subsidiary's shares,
     * shrinking the parent's non-capital loss in valueAtDeath, the parent's carry-back claim is cut against that
     * post-refund loss rather than failing PrecedingYears.refused.
     */
    @Test
    void aParentsValueYearCarryBackIsCutAfterSubsidiaryRefund() {
        String request = """
                {
                  "year": 2028,
                  "windUpYear": 2028,
                  "finalReturns": {"people": [{"dateOfDeath": "2028-06-30", "id": "p1", "name": "Alex", "age": 70}]},
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "activeBusinessIncome": -12000,
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 7552,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      },
                      "lifeInsurance": [{"id": "pol1", "date": "2028-06-30", "proceeds": 5000, "adjustedCostBasis": 4000}],
                      "windUp": {
                        "cash": 5000,
                        "investments": 20000,
                        "investmentsCostBase": 0,
                        "paidUpCapital": 10000,
                        "subsidiaries": [{"corporationId": "opco"}]
                      }
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "activeBusinessIncome": -10000,
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 10000,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      },
                      "windUp": {
                        "cash": 10000,
                        "shareClasses": [{"id": "common", "paidUpCapital": 10000, "issuedShares": 100}],
                        "shareholders": [
                          {"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 80, "adjustedCostBase": 20000}]}
                        ],
                        "otherShareholders": [
                          {"holderId": "outsider", "kind": "INDIVIDUAL", "holdings": [{"shareClassId": "common", "shares": 20}]}
                        ]
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2027,
                      "corporations": [
                        {"id": "holdco", "name": "HoldCo", "activeBusinessIncome": 100000},
                        {"id": "opco", "name": "OpCo", "activeBusinessIncome": 100000}
                      ]
                    }
                  ],
                  "lifeInsurancePolicies": [
                    {
                      "corporationId": "holdco",
                      "insuredId": "p1",
                      "lifeInsuranceId": "pol1",
                      "cashSurrenderValue": 5000,
                      "adjustedCostBasis": 4000
                    }
                  ],
                  "holdings": [{"holderId": "p1", "corporationId": "holdco", "sharesAdjustedCostBase": 1000}],
                  "otherHoldings": [{"corporationId": "opco", "holderCorporationId": "holdco", "payoutShare": 0.8}]
                }
                """;
        // OpCo carries back $10,000 to 2027 ($1,120 refund) and pays HoldCo $8,000 PUC + $896 dividend, cutting
        // HoldCo's s. 112(3) loss on OpCo shares to $11,104 ($4,448 taxable net gain) and its non-capital loss with the
        // policy's $1,000 s. 148(1) income to $6,552 ($734 whole-dollar refund in 2027); HoldCo pays out $8,896 +
        // $20,000 + $5,000 + $734 = $34,630.
        var response = calculate(normalized(Json.mapper().readValue(request, SharesAtDeathRequest.class)));
        assertThat(response.deceased().get(PersonId.of("p1")).proceedsOfDisposition())
                .isEqualTo(Money.of("34630.00"));
    }

    /**
     * A route given on subsidiariesWoundUp is the one taken: subsidiary-route-chosen's HoldCo and OpCo, worked from the
     * law in projections/estates/shares-at-death-subsidiary-property-distributed. In kind (propertyDistributed true,
     * s. 88(1)(a), (c)) OpCo's bonds pass at their $100,000 cost and HoldCo's sale nets them against its own $60,000
     * gain: it pays out $140,000; not in kind OpCo sells them, pays HoldCo its $40,000, and HoldCo's $60,000 gain is
     * taxed ($5,850 after its dividend refund): $134,150.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aRouteGivenOnTheListIsTaken(boolean inKind) {
        var given = request("subsidiary-route-chosen");
        var routed = given.toBuilder()
                .subsidiariesWoundUp(List.of(SharesAtDeathCalculator.SubsidiaryWoundUp.builder()
                        .corporationId(OPCO)
                        .propertyDistributed(inKind)
                        .build()))
                .build();

        var chosen = calculate(routed);

        assertThat(getRequired(chosen.corporations(), CorporationId.of("holdco"))
                        .getWindUp()
                        .fundsDistributed())
                .isEqualTo(Money.of(inKind ? 140_000 : 134_150));
    }

    /** The routes' own checks: a route only for an s. 88(1) subsidiary of the request, an associate outside it. */
    @Test
    void routesAreRefusedWhereTheyNameNoSubsidiaryOrAnAssociateInsideTheRequest() {
        var given = request("holder-capital-dividends-more");
        var asked = given.toBuilder()
                .subsidiariesWoundUp(List.of(SharesAtDeathCalculator.SubsidiaryWoundUp.builder()
                        .corporationId(CorporationId.of("opco"))
                        .propertyDistributed(true)
                        .build()))
                .outsideAssociates(List.of(SharesAtDeathCalculator.OutsideAssociate.builder()
                        .corporationId(CorporationId.of("opco"))
                        .associatedGroup("nobody")
                        .build()))
                .build();

        var errors = validator().validate(asked);

        assertThat(errors)
                .extracting(v -> v.getPropertyPath().toString())
                .contains(
                        "subsidiariesWoundUp[0].corporationId",
                        "outsideAssociates[0].corporationId",
                        "outsideAssociates[0].associatedGroup");
    }

    /**
     * The ROUTES step takes each route: OpCo's investments, with a gain, go out in kind at their cost amount (s.
     * 88(1)(a)), no tax, leaving the heirs more than selling them; its cash alone leaves them the same either way, so
     * the route paying HoldCo's holders the most is kept, on its tie the way not in kind. Each chosen route's heirs'
     * amount is at least the other route's given, and the response names it on OpCo's year with the policy.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theRoutesStepChoosesEachRoute(boolean inKind) {
        var request = routed(inKind, null);

        var chosen = calculate(request);
        var other = calculate(routed(inKind, !inKind));

        var made = getRequired(chosen.corporations(), OPCO).elections().stream()
                .filter(e -> e.election().equals(ElectingSharesAtDeathCalculator.ROUTE))
                .toList();
        assertThat(made)
                .singleElement()
                .satisfies(e -> assertThat(e.option()).isEqualTo(String.valueOf(inKind)))
                .satisfies(e -> assertThat(e.policy()).isEqualTo("MOST_TO_HEIRS"));
        assertThat(toHeirs(chosen).minus(toHeirs(other)).isPositive()).isEqualTo(inKind);
        assertThat(toHeirs(chosen).minus(toHeirs(other)).isNegative()).isFalse();
    }

    /** A route given is kept, though the other leaves the heirs more, and the response names no election for it. */
    @Test
    void aGivenRouteIsKept() {
        var given = calculate(routed(true, false));
        var chosen = calculate(routed(true, null));

        assertThat(getRequired(given.corporations(), OPCO).elections())
                .extracting(e -> e.election())
                .doesNotContain(ElectingSharesAtDeathCalculator.ROUTE);
        assertThat(toHeirs(chosen).minus(toHeirs(given)).isPositive()).isTrue();
    }

    /**
     * A listed subsidiary's {@code distributedOnWindingUp} is its way out not in kind (way 2: sold and all it has
     * distributed on the winding-up), and the in-kind route clears it (a subsidiary distributing its property doesn't
     * distribute what it sold it for): left out, the in-kind route is tried as given in kind with the flag left out
     * (given in kind beside it is refused), and the route taken leaves the heirs the more of it and not in kind, given
     * with the flag, a tie not in kind (here they tie: OpCo's gain is realized once either way, by OpCo sold, by HoldCo
     * in kind).
     */
    @Test
    void theInKindRouteClearsTheWayNotInKind() {
        List<Consumer<ObjectNode>> sold = List.of(c -> {
            investmentsWithAGain(c);
            ((ObjectNode) c.get("windUp")).put("distributedOnWindingUp", true);
        });

        var chosen = calculate(routed(sold, Arrays.asList((Boolean) null)));
        var inKind = calculate(routed(true, true));
        var notInKind = calculate(routed(sold, List.of(false)));

        assertThat(toHeirs(inKind)).isEqualTo(toHeirs(notInKind));
        assertThat(getRequired(chosen.corporations(), OPCO).elections())
                .filteredOn(e -> e.election().equals(ElectingSharesAtDeathCalculator.ROUTE))
                .singleElement()
                .satisfies(e -> assertThat(e.option()).isEqualTo("false"));
        assertThat(toHeirs(chosen)).isEqualTo(toHeirs(notInKind));
    }

    /**
     * A wind-up election only one route takes fixes it, read from windUpElections by election fields alone: the
     * parent's positive bump for the subsidiary in kind, the subsidiary's own payout not; both given are refused
     * together.
     */
    @Test
    void aRouteFixingElectionFixesTheRoute() {
        var bump = SharesAtDeathCalculator.WindUpElections.builder()
                .corporationId(HOLDCO)
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(HOLDCO)
                        .windUp(CorporateTaxElections.WindUp.builder()
                                .subsidiaries(List.of(CorporateTaxElections.Bump.builder()
                                        .corporationId(OPCO)
                                        .bumpDesignated(Money.of("5000"))
                                        .build()))
                                .build())
                        .build()))
                .build();
        var payout = SharesAtDeathCalculator.WindUpElections.builder()
                .corporationId(OPCO)
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(OPCO)
                        .windUp(CorporateTaxElections.WindUp.builder()
                                .eligibleDividendDesignated(Money.ZERO)
                                .build())
                        .build()))
                .build();
        var request = routed(false, null);

        assertThat(CorporateTaxElections.isElectionField(SharesAtDeathRequest.ROUTE_IN_KIND))
                .isTrue();
        assertThat(SharesAtDeathRequest.ROUTE_NOT_IN_KIND.keySet()).allMatch(CorporateTaxElections::isElectionField);
        assertThat(request.withWindUpElections(List.of(bump)).findRouteFixed(OPCO))
                .contains(true);
        assertThat(request.withWindUpElections(List.of(payout)).findRouteFixed(OPCO))
                .contains(false);
        assertThat(request.findRouteFixed(OPCO)).isEmpty();
        assertThat(validator().validate(request.withWindUpElections(List.of(bump, payout))))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("subsidiariesWoundUp[0]");
        assertThat(validator()
                        .validate(request.withWindUpElections(List.of(bump))
                                .withSubsidiariesWoundUp(List.of(SharesAtDeathCalculator.SubsidiaryWoundUp.builder()
                                        .corporationId(OPCO)
                                        .propertyDistributed(false)
                                        .build()))))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("subsidiariesWoundUp[0].propertyDistributed");
    }

    /**
     * A route-fixing election given on the corporations' own years fixes the route as given in windUpElections:
     * HoldCo's year designating a $5,000 bump for OpCo (subsidiary-bumped-with-a-policy's, its control last acquired
     * with investments worth $20,000 more than their cost amount) takes only in kind, OpCo's year designating an
     * eligible dividend on its payout only not in kind. Each is run once as the route it fixes, with no election named
     * for it; neither route's trial refuses the request on an election only the other takes.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aRouteFixingElectionOnTheYearFixesTheRoute(boolean inKind) {
        Consumer<ObjectNode> bump = ElectingSharesAtDeathCalculatorTest::bumpOnTheYear;
        List<Consumer<ObjectNode>> payout =
                List.of(c -> ((ObjectNode) c.get("windUp")).put("eligibleDividendDesignated", 0));
        List<Consumer<ObjectNode>> subsidiaries = inKind ? List.of(_ -> {}) : payout;
        Consumer<ObjectNode> changed = inKind ? bump : _ -> {};
        var request = routed(subsidiaries, Arrays.asList((Boolean) null), changed);

        assertThat(request.findRouteFixed(OPCO)).contains(inKind);
        assertThat(validator().validate(request)).isEmpty();
        var chosen = calculate(request);
        assertThat(getRequired(chosen.corporations(), OPCO).elections())
                .extracting(e -> e.election())
                .doesNotContain(ElectingSharesAtDeathCalculator.ROUTE);
        assertThat(toHeirs(chosen)).isEqualTo(toHeirs(calculate(routed(subsidiaries, List.of(inKind), changed))));
    }

    /**
     * Each route tried keeps what personal tax refuses of its final returns its own, raised only where its run is kept
     * (ElectingSharesAtDeathCalculator raises the kept run's): a route whose entries personal tax refuses leaves
     * another route's run, sharing the final returns' filings, unrefused, and itself refuses only when asked. A
     * request's own asking still refuses at the end of its calculation.
     */
    @Test
    void eachRouteTriedKeepsItsOwnRefusals() {
        var refused = withWindUpElections(normalized(Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "finalReturns": {
                            "people": [{ "dateOfDeath": "2026-06-15", "id": "p1", "name": "Alex", "age": 80 }]
                          },
                          "corporations": [{
                            "id": "holdco",
                            "name": "HoldCo",
                            "windUp": {
                              "cash": 100000,
                              "investments": 600000,
                              "investmentsCostBase": 400000,
                              "paidUpCapital": 100
                            }
                          }],
                          "holdings": [{ "holderId": "p1", "corporationId": "holdco", "sharesAdjustedCostBase": 100 }],
                          "finalReturnElections": [
                            { "elections": { "people": [{ "id": "p1" }] } },
                            { "deceasedId": "p1", "way": "DOUBLE_TAX", "elections": { "people": [{ "id": "p1" }] } },
                            {
                              "deceasedId": "p1",
                              "way": "LOSS_CARRY_BACK",
                              "elections": { "people": [{ "id": "p1", "giftsClaimed": 5 }] }
                            },
                            {
                              "deceasedId": "p1",
                              "way": "FIFTY_PERCENT_SOLUTION",
                              "elections": { "people": [{ "id": "p1", "giftsClaimed": 5 }] }
                            }
                          ]
                        }
                        """, SharesAtDeathRequest.class)));
        var valid = refused.withFinalReturnElections(List.of());
        var pure = pure(corporateTax());
        var shared = new DefaultSharesAtDeathCalculator.Asking();
        var notKept = shared.route();
        var kept = shared.route();

        pure.calculated(refused, notKept);
        pure.calculated(valid, kept);

        assertThatCode(kept::refuseFinalReturns).doesNotThrowAnyException();
        assertThatThrownBy(notKept::refuseFinalReturns).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> pure.calculated(refused, new DefaultSharesAtDeathCalculator.Asking()))
                .isInstanceOf(InvalidRequestException.class);
    }

    /**
     * What else refuses a listed subsidiary's route (RoutesOfTheWindUps.routeFixed): its own payout elections, given on
     * its year, beside its route given in kind (only paying out before the winding-up takes them) or beside its
     * distributedOnWindingUp (no route takes them); in kind given beside its distributedOnWindingUp (its property
     * distributed in kind or sold, not both).
     */
    @Test
    void aRouteIsRefusedAgainstWhatOnlyTheOtherTakes() {
        Consumer<ObjectNode> payout = c -> ((ObjectNode) c.get("windUp")).put("eligibleDividendDesignated", 0);
        Consumer<ObjectNode> sold = c -> ((ObjectNode) c.get("windUp")).put("distributedOnWindingUp", true);

        assertThat(refusals(() -> routed(List.of(payout), List.of(true))))
                .contains("subsidiariesWoundUp[0].propertyDistributed: must not be true with its own payout elections"
                        + " given, in windUpElections or the corporations: only paying out before the winding-up takes"
                        + " them");
        assertThat(refusals(() -> routed(List.of(payout.andThen(sold)), Arrays.asList((Boolean) null))))
                .contains("subsidiariesWoundUp[0]: must not have its own payout elections given, in windUpElections"
                        + " or the corporations, beside its distributedOnWindingUp: no route takes them");
        assertThat(refusals(() -> routed(List.of(sold), List.of(true))))
                .contains("subsidiariesWoundUp[0].propertyDistributed: must not be true beside its"
                        + " distributedOnWindingUp: its property is distributed in kind or sold, not both");
    }

    /** Each refusal of the request, its path and message: normalizing it, else validating it. */
    private static List<String> refusals(java.util.function.Supplier<SharesAtDeathRequest> request) {
        try {
            return validator().validate(request.get()).stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .toList();
        } catch (InvalidRequestException e) {
            return e.getErrors().stream()
                    .map(error -> error.field() + ": " + error.message())
                    .toList();
        }
    }

    /**
     * HoldCo's year designating a $5,000 bump for OpCo, subsidiary-bumped-with-a-policy's: its shares' cost $60,000,
     * its control last acquired with investments worth $80,000 that cost $60,000.
     */
    private static void bumpOnTheYear(ObjectNode tree) {
        var corporations = (ArrayNode) tree.get("corporations");
        var entry = (ObjectNode)
                corporations.get(0).get("windUp").get("subsidiaries").get(0);
        // Its $60,000 cost base is its holdings' on OpCo's wind-up, which lists HoldCo by class.
        entry.put("bumpDesignated", 5_000);
        entry.putObject("lastAcquiredControl")
                .put("investmentsFairMarketValue", 80_000)
                .put("investmentsCostAmount", 60_000);
    }

    /**
     * A route a given election fixes is run once, as given: OpCo left out with HoldCo's bump for it designated
     * ({@link #bumpOnTheYear}) files corporate tax as often as OpCo given in kind, the same answer, and names no
     * election for the route.
     */
    @Test
    void aFixedRouteIsRunOnce() {
        List<Consumer<ObjectNode>> cash = List.of(_ -> {});
        var fixed = new Counting(corporateTax());
        var given = new Counting(corporateTax());

        var chosen = new ElectingSharesAtDeathCalculator(pure(fixed))
                .calculate(routed(
                        cash, Arrays.asList((Boolean) null), ElectingSharesAtDeathCalculatorTest::bumpOnTheYear));
        var inKind = new ElectingSharesAtDeathCalculator(pure(given))
                .calculate(routed(cash, List.of(true), ElectingSharesAtDeathCalculatorTest::bumpOnTheYear));

        assertThat(fixed.optimized).hasValue(given.optimized.get());
        assertThat(fixed.pure).hasValue(given.pure.get());
        assertThat(chosen).isEqualTo(inKind.toBuilder().engine(chosen.engine()).build());
        assertThat(chosen.corporations().values().stream().flatMap(t -> t.elections().stream()))
                .extracting(e -> e.election())
                .doesNotContain(ElectingSharesAtDeathCalculator.ROUTE);
    }

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    /**
     * subsidiary-bumped-with-a-policy's HoldCo and OpCo route-free, OpCo listed with {@code route}: holding investments
     * of $50,000 that cost $20,000 ({@code gain}), else its $50,000 of cash.
     */
    private static SharesAtDeathRequest routed(boolean gain, @Nullable Boolean route) {
        return routed(
                List.of(gain ? ElectingSharesAtDeathCalculatorTest::investmentsWithAGain : _ -> {}),
                Arrays.asList(route));
    }

    /** OpCo's $50,000 of investments, cost $20,000, in place of its cash. */
    private static void investmentsWithAGain(ObjectNode subsidiary) {
        investments(subsidiary, 50_000, 20_000);
    }

    private static void investments(ObjectNode subsidiary, long value, long cost) {
        var windUp = (ObjectNode) subsidiary.get("windUp");
        windUp.remove("cash");
        windUp.put("investments", value);
        windUp.put("investmentsCostBase", cost);
    }

    /**
     * subsidiary-bumped-with-a-policy's HoldCo route-free with a subsidiary for each of {@code subsidiaries} (OpCo,
     * then OpCo2, ...), each a copy of its OpCo wholly HoldCo's changed as given, listed with its route.
     */
    private static SharesAtDeathRequest routed(
            List<Consumer<ObjectNode>> subsidiaries, List<@Nullable Boolean> routes) {
        return routed(subsidiaries, routes, _ -> {});
    }

    /** {@link #routed(List, List)}, then {@code changed} on the request's tree. */
    private static SharesAtDeathRequest routed(
            List<Consumer<ObjectNode>> subsidiaries, List<@Nullable Boolean> routes, Consumer<ObjectNode> changed) {
        var tree = (ObjectNode)
                Json.mapper().readTree(SharesAtDeathTestUtils.fixtureJson("subsidiary-bumped-with-a-policy"));
        tree.remove("lifeInsurancePolicies");
        var corporations = (ArrayNode) tree.get("corporations");
        var holdco = (ObjectNode) corporations.get(0);
        var opco = (ObjectNode) corporations.get(1);
        var entries = ((ObjectNode) holdco.get("windUp")).putArray("subsidiaries");
        var others = tree.putArray("otherHoldings");
        var listed = tree.putArray("subsidiariesWoundUp");
        corporations.remove(1);
        for (int i = 0; i < subsidiaries.size(); i++) {
            var id = i == 0 ? "opco" : "opco" + (i + 1);
            var subsidiary = opco.deepCopy();
            subsidiary.put("id", id);
            subsidiaries.get(i).accept(subsidiary);
            corporations.add(subsidiary);
            entries.addObject().put("corporationId", id);
            others.addObject()
                    .put("corporationId", id)
                    .put("holderCorporationId", "holdco")
                    .put("payoutShare", 1);
            var entry = listed.addObject().put("corporationId", id);
            var route = routes.get(i);
            if (route != null) {
                entry.put("propertyDistributed", route);
            }
        }
        changed.accept(tree);
        var read = Json.mapper().treeToValue(tree, SharesAtDeathRequest.class);
        return SharesAtDeathTestUtils.normalizer().normalize(read);
    }

    /**
     * Every combination of the routes left out is tried, not one at a time. OpCo holds investments worth $50,000 that
     * cost $80,000, OpCo2 investments worth $80,000 that cost $50,000, both wholly HoldCo's. In kind each is deemed
     * disposed of at its cost amount (s. 88(1)(a)) and HoldCo, taking it at that cost (s. 88(1)(c)), sells it on its
     * own winding-up: both in kind, HoldCo realizes the $30,000 loss and the $30,000 gain in one year, netted (s.
     * 3(b)), no tax. Either alone in kind leaves the loss in one corporation and the gain in another, the loss of no
     * use to either: the same tax as neither in kind, so each flip alone is a tie and one at a time from neither keeps
     * neither. The rule takes both in kind, more than each other combination given.
     */
    @Test
    void everyCombinationOfTheRoutesIsTried() {
        var subsidiaries =
                List.<Consumer<ObjectNode>>of(c -> investments(c, 50_000, 80_000), c -> investments(c, 80_000, 50_000));

        var chosen = calculate(routed(subsidiaries, Arrays.asList(null, null)));
        Money neither = toHeirs(calculate(routed(subsidiaries, List.of(false, false))));
        Money loss = toHeirs(calculate(routed(subsidiaries, List.of(true, false))));
        Money gain = toHeirs(calculate(routed(subsidiaries, List.of(false, true))));

        assertThat(chosen.corporations().values().stream()
                        .flatMap(t -> t.elections().stream())
                        .filter(e -> e.election().equals(ElectingSharesAtDeathCalculator.ROUTE)))
                .extracting(e -> e.option())
                .containsExactly("true", "true");
        assertThat(loss).isEqualTo(neither);
        assertThat(gain).isEqualTo(neither);
        assertThat(toHeirs(chosen).minus(neither).isPositive()).isTrue();
    }

    /**
     * Not in kind leaves the heirs strictly more where the subsidiary has its own gain for its loss: OpCo realized a
     * $30,000 capital gain earlier in its year and holds investments worth $50,000 that cost $80,000 (and $30,000 of
     * cash). Selling them, its $30,000 loss nets its gain in its own year (s. 3(b)), no tax; in kind they're deemed
     * disposed of at their cost amount (s. 88(1)(a)), so its gain is taxed, and HoldCo, which has no gain, realizes the
     * loss on its own winding-up to no use.
     */
    @Test
    void notInKindLeavesMoreWhereTheSubsidiaryNetsItsOwnLoss() {
        List<Consumer<ObjectNode>> subsidiaries = List.of(c -> {
            investments(c, 50_000, 80_000);
            ((ObjectNode) c.get("windUp")).put("cash", 30_000);
            c.putObject("investmentIncome").put("capitalGains", 30_000);
        });

        var chosen = calculate(routed(subsidiaries, Arrays.asList((Boolean) null)));
        Money inKind = toHeirs(calculate(routed(subsidiaries, List.of(true))));

        assertThat(getRequired(chosen.corporations(), OPCO).elections())
                .filteredOn(e -> e.election().equals(ElectingSharesAtDeathCalculator.ROUTE))
                .extracting(e -> e.option())
                .containsExactly("false");
        assertThat(toHeirs(chosen).minus(inKind).isPositive()).isTrue();
    }

    /**
     * A nil bump designated for the subsidiary designates nothing, which either route takes, so it fixes no route:
     * notInKindLeavesMoreWhereTheSubsidiaryNetsItsOwnLoss's OpCo, HoldCo's year designating $0 for it, is still chosen
     * not in kind.
     */
    @Test
    void aNilBumpFixesNoRoute() {
        List<Consumer<ObjectNode>> subsidiaries = List.of(c -> {
            investments(c, 50_000, 80_000);
            ((ObjectNode) c.get("windUp")).put("cash", 30_000);
            c.putObject("investmentIncome").put("capitalGains", 30_000);
        });
        Consumer<ObjectNode> nilBump = tree -> ((ObjectNode) tree.get("corporations")
                        .get(0)
                        .get("windUp")
                        .get("subsidiaries")
                        .get(0))
                .put("bumpDesignated", 0);
        var request = routed(subsidiaries, Arrays.asList((Boolean) null), nilBump);

        assertThat(request.findRouteFixed(OPCO)).isEmpty();
        assertThat(getRequired(calculate(request).corporations(), OPCO).elections())
                .filteredOn(e -> e.election().equals(ElectingSharesAtDeathCalculator.ROUTE))
                .extracting(e -> e.option())
                .containsExactly("false");
    }

    @Test
    void wayOutPoliciesChooseAndReportTheirPolicy() {
        var request = request("holdco");
        for (var wayOut : SharesAtDeathPolicy.WayOut.values()) {
            var result = calculate(request.withPolicy(
                    SharesAtDeathPolicy.builder().wayOut(wayOut).build()));
            assertThat(result.deceased().values()).allSatisfy(d -> {
                assertThat(d.elections())
                        .filteredOn(e -> e.election().equals(ElectingSharesAtDeathCalculator.WAY_OUT))
                        .extracting(e -> e.policy())
                        .containsExactly(wayOut.name());
                if (wayOut == SharesAtDeathPolicy.WayOut.LEAST_TAX) {
                    assertThat(d.way()).isEqualTo(d.cheapest());
                }
            });
        }
    }

    @Test
    void propertyDistributedPoliciesReportTheirPolicy() {
        List<Consumer<ObjectNode>> subsidiaries = List.of(c -> {
            investments(c, 50_000, 80_000);
            ((ObjectNode) c.get("windUp")).put("cash", 30_000);
            c.putObject("investmentIncome").put("capitalGains", 30_000);
        });
        var base = routed(subsidiaries, Arrays.asList((Boolean) null));
        for (var policy : SharesAtDeathPolicy.PropertyDistributed.values()) {
            var result = calculate(base.withPolicy(
                    SharesAtDeathPolicy.builder().propertyDistributed(policy).build()));
            assertThat(getRequired(result.corporations(), OPCO).elections())
                    .filteredOn(e -> e.election().equals(ElectingSharesAtDeathCalculator.ROUTE))
                    .extracting(e -> e.policy())
                    .containsExactly(policy.name());
        }
    }

    /**
     * Explicit {@code estates[].lossCarriedBack} carries back that exact part under {@code LOSS_CARRY_BACK} and
     * {@code FIFTY_PERCENT_SOLUTION} (keeping the unused loss in {@code estate.netCapitalLoss}), is ignored under
     * {@code DOUBLE_TAX} (nil transferred), and passes through the pure calculator with no {@code LOSS_CARRIED_BACK}
     * election reported.
     */
    @Test
    void explicitPartialLossCarriedBackIsAppliedExactly() {
        var base = request("fifty-percent-best-capital-dividend");
        var p1 = base.getHoldings().getFirst().getHolderId();
        var full = calculate(withWay(base, p1, Way.LOSS_CARRY_BACK));
        Money excess = getRequired(full.deceased(), p1)
                .lossCarryBack()
                .estateDisposition()
                .carriedBack();
        Money partial = Money.of("25000.00");
        assertThat(partial).isLessThan(excess);

        for (Money given : List.of(partial, Money.ZERO)) {
            var withGiven = base.withEstates(List.of(SharesAtDeathCalculator.Estate.builder()
                    .deceasedId(p1)
                    .lossCarriedBack(given)
                    .build()));
            var result = calculate(withGiven);
            var d = getRequired(result.deceased(), p1);
            assertThat(d.elections())
                    .extracting(e -> e.election())
                    .doesNotContain(ElectingSharesAtDeathCalculator.LOSS_CARRIED_BACK);
            assertThat(d.doubleTax().capitalLossesTransferred()).isEqualTo(Money.ZERO);
            assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(given);
            assertThat(d.fiftyPercentSolution().capitalLossesTransferred())
                    .isEqualTo(given.min(
                            d.fiftyPercentSolution().estateDisposition().carriedBack()));
            assertThat(d.lossCarryBack().estate().netCapitalLoss())
                    .isEqualTo(
                            excess.minus(given).times(Rate.of("0.5")).toMoney(Precision.CENTS, RoundingMode.HALF_UP));

            var electedPartial = withWindUpElections(elected(withWay(withGiven, p1, Way.LOSS_CARRY_BACK), result));
            var filledReturns = pure(corporateTax())
                    .withFinalReturnElections(electedPartial, new DefaultSharesAtDeathCalculator.Asking());
            var pureResult = pure(corporateTax()).calculate(Elected.of(filledReturns, List.of()));
            assertThat(withoutElections(pureResult).deceased())
                    .isEqualTo(withoutElections(result).deceased());
        }
    }

    /**
     * Explicit {@code estates[].lossCarriedBack} past the estate's net capital loss excess (s. 164(6)(a)) is refused
     * under {@code LOSS_CARRY_BACK}, {@code FIFTY_PERCENT_SOLUTION}, and {@code DOUBLE_TAX} when no way has enough
     * loss; negative values are refused by Bean Validation.
     */
    @Test
    void lossCarriedBackPastExcessIsRefused() {
        var base = request("fifty-percent-best-capital-dividend");
        var p1 = base.getHoldings().getFirst().getHolderId();
        var full = calculate(withWay(base, p1, Way.LOSS_CARRY_BACK));
        Money excess = getRequired(full.deceased(), p1)
                .lossCarryBack()
                .estateDisposition()
                .carriedBack();
        var negative = base.withEstates(List.of(SharesAtDeathCalculator.Estate.builder()
                .deceasedId(p1)
                .lossCarriedBack(Money.of("-1.00"))
                .build()));
        assertThat(validator().validate(negative))
                .extracting(v -> v.getPropertyPath().toString())
                .contains("estates[0].lossCarriedBack");

        for (var way : List.of(Way.LOSS_CARRY_BACK, Way.FIFTY_PERCENT_SOLUTION, Way.DOUBLE_TAX)) {
            var tooMuch = withWay(base, p1, way)
                    .withEstates(List.of(SharesAtDeathCalculator.Estate.builder()
                            .deceasedId(p1)
                            .lossCarriedBack(excess.plus(Money.CENT))
                            .build()));
            assertThatThrownBy(() -> calculate(tooMuch))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            e -> assertThat(e.getErrors())
                                    .extracting(ValidationError::field)
                                    .containsExactly("estates[0].lossCarriedBack"));
        }
    }

    /**
     * When carrying back 100% of the estate's loss drops the deceased's net income below the higher-earning spouse and
     * wipes out a child-care deduction (s. 63(2)) that only the spouse can claim against earned income, {@code
     * LossCarriedBack.MOST_TO_ESTATE} chooses a partial carry-back that keeps final-return tax lower and leaves the
     * heirs strictly more than {@code IN_FULL}; passing the chosen election back reproduces the same result with no
     * election reported.
     */
    @Test
    void partialLossCarriedBackChosenWhenLowerFinalTaxAndInFullPolicy() {
        var death = LocalDate.parse("2026-06-30");
        var p1 = PersonId.of("p1");
        var p2 = PersonId.of("p2");
        var child = PersonId.of("child");
        var opco = CorporationId.of("opco");
        var base = normalized(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .supportingPersons(true)
                        .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                                .id(child)
                                .age(5)
                                .build()))
                        .people(List.of(
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(p1)
                                        .name("Alex")
                                        .age(40)
                                        .dateOfDeath(death)
                                        .interestAndInvestmentIncome(Money.of(100_000))
                                        .build(),
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(p2)
                                        .name("Sam")
                                        .age(40)
                                        .employmentIncome(Money.of(163_000))
                                        .childCarePayments(List.of(PersonalTaxRequest.ChildCarePayment.builder()
                                                .dependantId(child)
                                                .amount(Money.of(8_000))
                                                .build()))
                                        .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(opco)
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(320_000))
                                .paidUpCapital(Money.of(120_000))
                                .build())
                        .build()))
                .holdings(List.of(SharesAtDeathCalculator.Holding.builder()
                        .holderId(p1)
                        .corporationId(opco)
                        .sharesAdjustedCostBase(Money.ZERO)
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .build());

        var partial = calculate(base);
        var inFull = calculate(base.withPolicy(SharesAtDeathPolicy.builder()
                .lossCarriedBack(SharesAtDeathPolicy.LossCarriedBack.IN_FULL)
                .build()));

        var partialDeceased = getRequired(partial.deceased(), p1);
        var inFullDeceased = getRequired(inFull.deceased(), p1);
        Money excess = partialDeceased.lossCarryBack().estateDisposition().carriedBack();
        assertThat(partialDeceased.lossCarryBack().capitalLossesTransferred()).isLessThan(excess);
        assertThat(inFullDeceased.lossCarryBack().capitalLossesTransferred()).isEqualTo(excess);
        assertThat(partialDeceased.lossCarryBack().toHeirs())
                .isGreaterThan(inFullDeceased.lossCarryBack().toHeirs());
        assertThat(partialDeceased.elections()).singleElement().satisfies(e -> {
            assertThat(e.election()).isEqualTo(ElectingSharesAtDeathCalculator.LOSS_CARRIED_BACK);
            assertThat(e.amount()).isEqualTo(partialDeceased.lossCarryBack().capitalLossesTransferred());
            assertThat(e.policy()).isEqualTo("MOST_TO_ESTATE");
        });
        assertThat(inFullDeceased.elections()).isEmpty();

        var given = calculate(elected(base, partial));
        assertThat(getRequired(given.deceased(), p1).elections()).isEmpty();
        assertThat(withoutElections(given)).isEqualTo(withoutElections(partial));
    }

    /**
     * On a large estate ({@code excess = $1,000,000}, 20-step grid width {@code $50,000}), when deceased's income
     * crosses the surviving spouse's strictly inside {@code (0, $50,000)} so spouse reclaims the s. 63(2) child-care
     * deduction, seeded threshold candidates discover the discontinuous optimum instead of defaulting to {@code IN_FULL}.
     */
    @Test
    void partialLossCarriedBackFindsDiscontinuousChildCareJumpOnLargeEstate() {
        var death = LocalDate.parse("2026-06-30");
        var p1 = PersonId.of("p1");
        var p2 = PersonId.of("p2");
        var child = PersonId.of("child");
        var opco = CorporationId.of("opco");
        var base = normalized(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .supportingPersons(true)
                        .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                                .id(child)
                                .age(5)
                                .build()))
                        .people(List.of(
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(p1)
                                        .name("Alex")
                                        .age(40)
                                        .dateOfDeath(death)
                                        .interestAndInvestmentIncome(Money.of(110_000))
                                        .build(),
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(p2)
                                        .name("Sam")
                                        .age(40)
                                        .employmentIncome(Money.of(163_000))
                                        .childCarePayments(List.of(PersonalTaxRequest.ChildCarePayment.builder()
                                                .dependantId(child)
                                                .amount(Money.of(8_000))
                                                .build()))
                                        .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(opco)
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(1_100_000))
                                .paidUpCapital(Money.of(100_000))
                                .build())
                        .build()))
                .holdings(List.of(SharesAtDeathCalculator.Holding.builder()
                        .holderId(p1)
                        .corporationId(opco)
                        .sharesAdjustedCostBase(Money.of(6_000))
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .build());

        var partial = calculate(base);
        var inFull = calculate(base.withPolicy(SharesAtDeathPolicy.builder()
                .lossCarriedBack(SharesAtDeathPolicy.LossCarriedBack.IN_FULL)
                .build()));

        var partialDeceased = getRequired(partial.deceased(), p1);
        var inFullDeceased = getRequired(inFull.deceased(), p1);
        Money excess = partialDeceased.lossCarryBack().estateDisposition().carriedBack();
        assertThat(excess).isEqualTo(Money.of(1_000_000));
        // Crossing occurs at unused = $12,000.02 (< $50,000 first grid step): carried back = $987,999.98.
        assertThat(partialDeceased.lossCarryBack().capitalLossesTransferred())
                .isGreaterThan(Money.of(950_000))
                .isLessThan(excess);
        assertThat(partialDeceased.lossCarryBack().toHeirs())
                .isGreaterThan(inFullDeceased.lossCarryBack().toHeirs());
    }

    /**
     * Dependant medical expenses under s. 118.2(1) in a couple also mark final returns as potentially non-monotone; the
     * claim then moving between the spouses, the whole excess isn't proved on the T3's gifts and {@link
     * DefaultSharesAtDeathCalculator.LossCarriedBackSearcher} is invoked; without gifts on the T3 it reads no part, so
     * the final returns' tax alone is proved and nothing is searched.
     */
    @Test
    void dependantMedicalExpensesTriggerLossCarryBackSearchInCouple() {
        var death = LocalDate.parse("2026-06-30");
        var p1 = PersonId.of("p1");
        var p2 = PersonId.of("p2");
        var child = PersonId.of("child");
        var opco = CorporationId.of("opco");
        var returns = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .supportingPersons(true)
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .id(child)
                        .age(10)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(p1)
                                .amount(Money.of(10_000))
                                .build()))
                        .build()))
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(p1)
                                .name("Alex")
                                .age(40)
                                .dateOfDeath(death)
                                .interestAndInvestmentIncome(Money.of(120_000))
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(p2)
                                .name("Sam")
                                .age(40)
                                .employmentIncome(Money.of(90_000))
                                .build()))
                .build();
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(returns))
                .isTrue();
        var withoutDependantMedical = returns.withDependants(List.of());
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(withoutDependantMedical))
                .isFalse();

        var request = normalized(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(returns)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(opco)
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(300_000))
                                .paidUpCapital(Money.of(100_000))
                                .build())
                        .build()))
                .holdings(List.of(SharesAtDeathCalculator.Holding.builder()
                        .holderId(p1)
                        .corporationId(opco)
                        .sharesAdjustedCostBase(Money.ZERO)
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .build());
        var searcherCalls = new AtomicInteger();
        DefaultSharesAtDeathCalculator.LossCarriedBackSearcher counted = (excess, shape, tax) -> {
            searcherCalls.incrementAndGet();
            return ElectingSharesAtDeathCalculator.searchLossCarriedBack(excess, shape, tax);
        };
        pure(corporateTax()).withLossCarriedBack(request, new DefaultSharesAtDeathCalculator.Asking(), counted);
        assertThat(searcherCalls.get()).as("no gifts on the T3").isZero();

        var withGifts = request.withEstates(List.of(SharesAtDeathCalculator.Estate.builder()
                .deceasedId(p1)
                .donations(Money.of(1_000))
                .build()));
        pure(corporateTax()).withLossCarriedBack(withGifts, new DefaultSharesAtDeathCalculator.Asking(), counted);
        assertThat(searcherCalls.get()).as("gifts on the T3").isGreaterThan(0);
    }

    /**
     * {@code MOST_TO_ESTATE} on the estate's whole outcome, its T3's tax with the final returns': with the estate's
     * gifts, carrying back less than the whole keeps the child-care deduction with the spouse (s. 63(2)) and lowers the
     * final returns' tax, but raises the deceased's income, so the final return claims more of the gifts and the T3,
     * taxed on the redemption's dividend, keeps fewer (s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)). The
     * whole excess leaves the estate the most; on the final returns' tax alone the search took $990,253.99, $58.84 less.
     */
    @Test
    void theLossCarriedBackLeavesTheEstateTheMostWithItsGifts() {
        var request = childCareCouple(300_000, 5_000);
        var chosen = getRequired(calculate(request).deceased(), ALEX).lossCarryBack();
        Money excess = chosen.estateDisposition().carriedBack();
        var whole = getRequired(calculate(withLossCarriedBack(request, excess)).deceased(), ALEX)
                .lossCarryBack();

        assertThat(chosen.capitalLossesTransferred()).isEqualTo(excess);
        assertThat(chosen.toHeirs()).isEqualTo(whole.toHeirs());
    }

    /**
     * The search for the loss carried back is proved over every cent: a dip $5 deep and $10 wide, between any grid's
     * points, is found (a grid of twentieths of the excess, refined about its best, took the whole excess).
     */
    @Test
    void theLossCarriedBackSearchFindsANarrowDip() {
        Money excess = Money.of(10_000);
        Money dip = Money.of("6123.45");
        var found = ElectingSharesAtDeathCalculator.searchLossCarriedBack(
                excess,
                Optimum.Shape.builder()
                        .noise(WorkingMoney.of(new BigDecimal("0.2")))
                        .steepest(BigDecimal.TWO)
                        .build(),
                c -> {
                    Money off = c.minus(dip).abs();
                    return (off.isLessThan(Money.of(5)) ? Money.of(95).plus(off) : Money.of(100)).toWorking();
                });

        assertThat(found.value()).isEqualTo(dip);
        assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /**
     * A loss carried back's search that stops short with a cent at stake warns, naming the deceased, where the part it
     * chose is the one reported (without gifts, the spouse keeping the child-care deduction, a part is searched).
     */
    @Test
    void aLossCarriedBackSearchStoppedShortWarns() {
        var request = childCareCouple(0, 5_000);
        var pure = pure(corporateTax());
        var asking = new DefaultSharesAtDeathCalculator.Asking();
        var stoppedShort = Convergence.builder()
                .measure(Convergence.Measure.UNEXPLORED)
                .steps(20_000)
                .limit(20_000)
                .missed(Money.of(3))
                .build();
        var written = pure.withLossCarriedBack(
                request,
                asking,
                (excess, shape, tax) -> Solved.of(
                        ElectingSharesAtDeathCalculator.searchLossCarriedBack(excess, shape, tax)
                                .value(),
                        stoppedShort));

        var warnings = pure.calculated(written, asking).warnings();

        assertThat(warnings)
                .filteredOn(Solver.LOSS_CARRIED_BACK::warned)
                .singleElement()
                .satisfies(w -> {
                    assertThat(w.about()).containsExactly(ALEX);
                    assertThat(w.amount()).isEqualTo(Money.of(3));
                });
    }

    /**
     * {@code MOST_TO_ESTATE}'s promise, on the engine alone: no whole cent within a dollar of the part carried back,
     * nor any of ten drawn over the excess, nor the whole, leaves the estate more than the outcome's noise twice above
     * it (LossCarriedBackChosen: the whole stands unless a part is proved lower by more), where less than the whole is
     * chosen (without gifts, the spouse keeping the child-care deduction) and where the whole is (with them).
     */
    @ParameterizedTest
    @ValueSource(longs = {0, 300_000})
    void noLossCarriedBackLeavesTheEstateMore(long gifts) {
        var request = childCareCouple(gifts, 5_000);
        var chosen = getRequired(calculate(request).deceased(), ALEX).lossCarryBack();
        long at = cents(chosen.capitalLossesTransferred());
        long excess = cents(chosen.estateDisposition().carriedBack());
        if (gifts == 0) {
            assertThat(at).as("a part, not the whole").isLessThan(excess);
        } else {
            assertThat(at).isEqualTo(excess);
        }
        var random = new Random(gifts);
        var tried = LongStream.concat(
                        LongStream.of(excess),
                        LongStream.concat(
                                LongStream.rangeClosed(Math.max(0, at - 100), Math.min(excess, at + 100)),
                                random.longs(DRAWN, 0, excess + 1)))
                .boxed()
                .toList();
        tried.parallelStream().forEach(cents -> {
            Money given = Money.of(BigDecimal.valueOf(cents, 2));
            Money toEstate = getRequired(
                            calculate(withLossCarriedBack(request, given)).deceased(), ALEX)
                    .lossCarryBack()
                    .toHeirs();
            assertThat(toEstate.minus(chosen.toHeirs()))
                    .as("carried back %s", given)
                    .isLessThanOrEqualTo(OUTCOME_ROUNDING);
        });
    }

    /**
     * One deceased giving by will, the T3's gains nil with the whole carried back: the final returns' tax is proved
     * never below its value with the whole less the margin (NeverBelow), so the whole stands with no search.
     */
    @Test
    void theWholeExcessIsProvedForOneDeceasedWithTheEstatesGifts() {
        var request = alone(200_000, false);
        var searched = new AtomicInteger();
        var asking = new DefaultSharesAtDeathCalculator.Asking();
        pure(corporateTax()).withLossCarriedBack(request, asking, (excess, shape, tax) -> {
            searched.incrementAndGet();
            return ElectingSharesAtDeathCalculator.searchLossCarriedBack(excess, shape, tax);
        });
        var chosen = getRequired(calculate(request).deceased(), ALEX).lossCarryBack();

        assertThat(searched.get()).isZero();
        assertThat(asking.finalReturnsTaxCarriedBack).isNotEmpty();
        assertThat(chosen.capitalLossesTransferred())
                .isEqualTo(chosen.estateDisposition().carriedBack());
    }

    /**
     * The same deceased paying foreign tax: a gift can shrink the room of its credit (s. 126), so the final returns'
     * claim of the estate's gifts isn't proved never to fall as the income rises, the proof isn't taken and the search
     * runs; what it chooses leaves the estate no less than the whole.
     */
    @Test
    void withoutTheProofTheSearchChoosesForOneDeceased() {
        var request = alone(200_000, true);
        var searched = new AtomicInteger();
        pure(corporateTax())
                .withLossCarriedBack(request, new DefaultSharesAtDeathCalculator.Asking(), (excess, shape, tax) -> {
                    searched.incrementAndGet();
                    return ElectingSharesAtDeathCalculator.searchLossCarriedBack(excess, shape, tax);
                });
        var chosen = getRequired(calculate(request).deceased(), ALEX).lossCarryBack();
        var whole = getRequired(
                        calculate(withLossCarriedBack(
                                        request, chosen.estateDisposition().carriedBack()))
                                .deceased(),
                        ALEX)
                .lossCarryBack();

        assertThat(searched.get()).isPositive();
        assertThat(chosen.toHeirs()).isGreaterThanOrEqualTo(whole.toHeirs());
    }

    /**
     * Alex alone, dying with $110,000 of interest and shares worth about $1,100,000 redeemed by the estate (a
     * $1,000,000 net capital loss, s. 164(6)(a)), the estate giving {@code gifts} by will; with {@code foreignTax}, $150
     * of foreign tax on $1,000 of foreign non-business income.
     */
    private static SharesAtDeathRequest alone(long gifts, boolean foreignTax) {
        var opco = CorporationId.of("opco");
        var alex = PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .age(70)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .interestAndInvestmentIncome(Money.of(110_000))
                .estateGifts(Money.of(gifts));
        if (foreignTax) {
            alex.foreignNonBusinessIncome(Money.of(1_000)).foreignNonBusinessTaxPaid(Money.of(150));
        }
        return normalized(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(alex.build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(opco)
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(1_100_000))
                                .paidUpCapital(Money.of(100_000))
                                .build())
                        .build()))
                .holdings(List.of(SharesAtDeathCalculator.Holding.builder()
                        .holderId(ALEX)
                        .corporationId(opco)
                        .sharesAdjustedCostBase(Money.of(6_000))
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .estates(List.of(SharesAtDeathCalculator.Estate.builder()
                        .deceasedId(ALEX)
                        .donations(Money.of(gifts))
                        .build()))
                .build());
    }

    private static final PersonId ALEX = PersonId.of("p1");

    /**
     * Twice the estate's outcome's noise with the household's gifts (LossCarriedBackChosen: the final returns' lines,
     * $0.08645, the gifts', $0.0456, the spouse's return's, $0.0776, and the T3's, $0.0711: $0.5615, to the cent below):
     * what a part carried back may leave the estate above the whole without being proved to.
     */
    private static final Money OUTCOME_ROUNDING = Money.of("0.56");

    /**
     * Alex, dying with $110,000 of interest and shares worth about $1,100,000 redeemed by the estate (a $1,000,000
     * net capital loss, s. 164(6)(a)), the estate giving {@code gifts} by will; Sam earning $163,000 and paying {@code
     * childCare} for their child, deducted by the lower-income spouse (s. 63(2)).
     */
    private static SharesAtDeathRequest childCareCouple(long gifts, long childCare) {
        var sam = PersonId.of("p2");
        var child = PersonId.of("child");
        var opco = CorporationId.of("opco");
        var estate = SharesAtDeathCalculator.Estate.builder().deceasedId(ALEX);
        if (gifts > 0) {
            estate.donations(Money.of(gifts));
        }
        return normalized(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .supportingPersons(true)
                        .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                                .id(child)
                                .age(5)
                                .build()))
                        .people(List.of(
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(ALEX)
                                        .name("Alex")
                                        .age(40)
                                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                                        .interestAndInvestmentIncome(Money.of(110_000))
                                        .estateGifts(Money.of(gifts))
                                        .build(),
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(sam)
                                        .name("Sam")
                                        .age(40)
                                        .employmentIncome(Money.of(163_000))
                                        .childCarePayments(List.of(PersonalTaxRequest.ChildCarePayment.builder()
                                                .dependantId(child)
                                                .amount(Money.of(childCare))
                                                .build()))
                                        .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(opco)
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(1_100_000))
                                .paidUpCapital(Money.of(100_000))
                                .build())
                        .build()))
                .holdings(List.of(SharesAtDeathCalculator.Holding.builder()
                        .holderId(ALEX)
                        .corporationId(opco)
                        .sharesAdjustedCostBase(Money.of(6_000))
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .estates(List.of(estate.build()))
                .build());
    }

    private static SharesAtDeathRequest withLossCarriedBack(SharesAtDeathRequest request, Money carriedBack) {
        return request.withEstates(List.of(request.getEstates().getFirst().withLossCarriedBack(carriedBack)));
    }

    private static Money toHeirs(SharesAtDeath result) {
        return result.deceased().values().stream()
                .map(d -> d.outcome(d.way()).toHeirs())
                .collect(Money.summing());
    }

    /**
     * redemptionCapitalDividend's MOST_TO_ESTATE (docs/testing.md, A calculator, complete, 10): its election left out,
     * the s. 83(2) election chosen leaves the estate no less than either filed as given (both worked, the measure not
     * monotone: electing spares the estate's tax on the capital part but, past (iii)'s half, cuts the loss carried back,
     * s. 112(3.2)), one the rest of the request refuses not a choice, and is reported with its policy.
     */
    @ParameterizedTest
    @ValueSource(strings = {"redeemed-policy", "redeemed-price-worked", "redeemed-two-classes", "redeemed-not-elected"})
    void redemptionCapitalDividendLeavesTheEstateTheMost(String scenario) {
        var request = withRedemption(request(scenario), r -> r.withSubsection83_2Elected(null));
        var chosen = calculate(request);
        var row = redemption(chosen);
        assertThat(row.elections())
                .anySatisfy(e -> assertThat(e)
                        .isEqualTo(ElectionMade.builder()
                                .election(ElectingSharesAtDeathCalculator.REDEMPTION_CAPITAL_DIVIDEND)
                                .option(String.valueOf(row.subsection83_2Elected()))
                                .policy("MOST_TO_ESTATE")
                                .build()));
        Money most = toEstate(chosen);
        for (boolean elected : new boolean[] {false, true}) {
            SharesAtDeath given;
            try {
                given = calculate(withRedemption(request, r -> r.withSubsection83_2Elected(elected)));
            } catch (InvalidRequestException refused) {
                // The rest of the request refuses it (a loss carried back past what it leaves): not a choice.
                assertThat(elected).isNotEqualTo(row.subsection83_2Elected());
                continue;
            }
            assertThat(toEstate(given)).isLessThanOrEqualTo(most);
            if (elected == row.subsection83_2Elected()) {
                assertThat(toEstate(given)).isEqualTo(most);
            }
        }
    }

    /**
     * redemptionEligibleDividend's UP_TO_THE_ROOM: not elected, the taxable dividends designated eligible up to the
     * GRIP's room, the room past them all of them, reported with its policy; elected, none designated nor reported.
     */
    @Test
    void redemptionEligibleDividendFillsTheRoom() {
        var row = redemption(calculate(request("redeemed-not-elected")));
        assertThat(row.eligibleDividend()).isEqualTo(Money.of("100000"));
        assertThat(row.nonEligibleDividend()).isEqualTo(Money.of("199700"));
        assertThat(row.elections())
                .containsExactly(ElectionMade.builder()
                        .election(ElectingSharesAtDeathCalculator.REDEMPTION_ELIGIBLE_DIVIDEND)
                        .amount(Money.of("100000"))
                        .policy("UP_TO_THE_ROOM")
                        .build());
        var wide = redemption(calculate(requestWith("redeemed-not-elected", "\"grip\": 100000", "\"grip\": 1000000")));
        assertThat(wide.eligibleDividend()).isEqualTo(Money.of("299700"));
        assertThat(wide.nonEligibleDividend()).isEqualTo(Money.ZERO);
        var elected = redemption(calculate(request("redeemed-elected")));
        assertThat(elected.eligibleDividend()).isEqualTo(Money.ZERO);
        assertThat(elected.elections()).isEmpty();
    }

    /**
     * The GRIP's room is the pool at the year's end less what s. 89(1) "general rate income pool" G takes off the next
     * year's: the year's eligible dividends less their excessive designations. Of $576.35 paid within the pool all
     * comes off ($100,000 − $576.35); designated to raise it artificially ((c)), all of it is excessive and nothing
     * comes off ($100,000, not the cents the designation in dollars leaves). Both for UP_TO_THE_ROOM and a designation
     * given.
     */
    @ParameterizedTest
    @CsvSource({"false, 99423.65", "true, 100000"})
    void redemptionEligibleRoomIsThePoolLessWhatNextYearTakesOff(boolean artificial, String room) {
        String paid =
                "\"name\": \"OpCo\", \"dividendsPaid\": {\"eligible\": 576.35}, \"artificialEligibleDesignation\": "
                        + artificial + ",";
        var request = requestWith("redeemed-not-elected", "\"name\": \"OpCo\",", paid);
        assertThat(redemption(calculate(request)).eligibleDividend()).isEqualTo(Money.of(room));
        var atTheRoom =
                redemption(calculate(withRedemption(request, r -> r.withEligibleDividendDesignated(Money.of(room)))));
        assertThat(atTheRoom.eligibleDividend()).isEqualTo(Money.of(room));
        var past = withRedemption(
                request, r -> r.withEligibleDividendDesignated(Money.of(room).plus(Money.of("0.01"))));
        assertThatThrownBy(() -> calculate(past))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .anySatisfy(error -> assertThat(error.field())
                                        .isEqualTo("holdings[0].redemption.eligibleDividendDesignated")));
    }

    /**
     * When the estate's first T3 leaves part of {@code estates[].donations} unclaimed (lost), each way's final return
     * raises its gift claim past the federal tax for provincial credit (Ontario Taxation Act, 2007 s. 9(21)), even when
     * {@code estateGifts < donations} (partial {@code brought}); {@code withoutShares} stays unraised, and feeding
     * {@code outcome.finalReturnElections()} back reproduces the raised filing and T3.
     */
    @Test
    void lostWillGiftsRaiseFinalReturnPastFederalTaxAndRoundTrip() {
        var opco = CorporationId.of("opco");
        var request = normalized(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(70)
                                .dateOfDeath(LocalDate.parse("2026-06-30"))
                                .interestAndInvestmentIncome(Money.of(100_000))
                                .estateGifts(Money.of(150_000))
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(opco)
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(110_000))
                                .paidUpCapital(Money.of(100_000))
                                .build())
                        .build()))
                .holdings(List.of(SharesAtDeathCalculator.Holding.builder()
                        .holderId(ALEX)
                        .corporationId(opco)
                        .sharesAdjustedCostBase(Money.of(50_000))
                        .way(Way.DOUBLE_TAX)
                        .build()))
                .estates(List.of(SharesAtDeathCalculator.Estate.builder()
                        .deceasedId(ALEX)
                        .donations(Money.of(200_000))
                        .build()))
                .build());

        var result = calculate(request);
        var deceased = getRequired(result.deceased(), ALEX);
        var outcome = deceased.outcome(Way.DOUBLE_TAX);
        var raisedFinal = outcome.finalReturn();
        var withoutShares = getRequired(result.withoutShares(), ALEX);

        // Final return raises past federal tax to wipe out provincial tax (leaving only OHP), while T3 still claims on
        // the $10,000 non-eligible wind-up dividend ($11,500 grossed up).
        assertThat(raisedFinal.netFederalTax()).isEqualTo(Money.ZERO);
        assertThat(raisedFinal.provincial().total()).isEqualTo(raisedFinal.nonDecreasingTaxFloor());
        assertThat(outcome.estate().donationsClaimed()).isGreaterThan(Money.ZERO);
        assertThat(outcome.estate().donationsCarriedForward()).isGreaterThan(Money.ZERO);

        // WITHOUT_SHARES stays unraised at the federal tax (provincial tax still positive above OHP).
        assertThat(withoutShares.provincial().total()).isGreaterThan(withoutShares.nonDecreasingTaxFloor());

        // Round-tripping the reported finalReturnElections reproduces the exact raised outcome.
        var explicit = request.withFinalReturnElections(List.of(FinalReturnElections.builder()
                .deceasedId(ALEX)
                .way(Way.DOUBLE_TAX)
                .elections(outcome.finalReturnElections())
                .build()));
        var roundTripped = getRequired(calculate(explicit).deceased(), ALEX).outcome(Way.DOUBLE_TAX);
        assertThat(roundTripped.finalReturn()).isEqualTo(outcome.finalReturn());
        assertThat(roundTripped.estate()).isEqualTo(outcome.estate());
        assertThat(roundTripped.taxOnShares()).isEqualTo(outcome.taxOnShares());
    }

    /** The request with each holding's redemption {@code changed}. */
    private static SharesAtDeathRequest withRedemption(
            SharesAtDeathRequest request, UnaryOperator<SharesAtDeathCalculator.Redemption> changed) {
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> h.findRedemption()
                        .map(r -> h.withRedemption(changed.apply(r)))
                        .orElse(h))
                .toList());
    }

    /** The response's one redemption. */
    private static SharesAtDeath.Redeemed redemption(SharesAtDeath result) {
        return result.deceased().values().stream()
                .flatMap(d -> d.holdings().values().stream())
                .map(SharesAtDeath.Holding::redemption)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow();
    }

    /** What the shares leave the estates, each the way it takes. */
    private static Money toEstate(SharesAtDeath result) {
        return result.deceased().values().stream()
                .map(d -> d.outcome(d.way()).toHeirs())
                .collect(Money.summing());
    }

    /** A fixture's request with {@code given} in its JSON read as {@code read}. */
    private static SharesAtDeathRequest requestWith(String fixture, String given, String read) {
        var json = SharesAtDeathTestUtils.fixtureJson(fixture);
        if (!json.contains(given)) {
            throw new IllegalArgumentException(fixture + " has no " + given);
        }
        return normalized(Json.mapper().readValue(json.replace(given, read), SharesAtDeathRequest.class));
    }

    /** A fixture's request, normalized. */
    private static SharesAtDeathRequest request(String fixture) {
        return normalized(SharesAtDeathTestUtils.fixture(fixture));
    }

    private static SharesAtDeathRequest normalized(SharesAtDeathRequest read) {
        return SharesAtDeathTestUtils.normalizer().normalize(read);
    }

    private static SharesAtDeath calculate(SharesAtDeathRequest request) {
        return SharesAtDeathTestUtils.calculator().calculate(request);
    }

    private static Validator validator() {
        return SharesAtDeathTestUtils.validator();
    }
}
