package com.jagsits.financial.estate;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CarryBack;
import com.jagsits.financial.corporate.tax.Claims;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.InstalmentFrequency;
import com.jagsits.financial.corporate.tax.InstalmentOption;
import com.jagsits.financial.corporate.tax.OntarioInstalments;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.ProvincialInstalments;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.T2Schedule53PriorYear;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Asking;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendFound;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendSearcher;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.ClassPart;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.LossCarriedBackSearcher;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineHeld;
import com.jagsits.financial.estate.SharesAtDeath.Payout;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distributions;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OutsideAssociate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.PolicyAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Redemption;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SubsidiaryWoundUp;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.estate.SharesAtDeathRules.WindUpDisposition;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder;
import java.lang.annotation.Annotation;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class SharesAtDeathValidatorsPart2Test implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId OTHER_PERSON = PersonId.of("pat");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId NEWCO = CorporationId.of("newco");
    private static final CorporationId EXTCO = CorporationId.of("extco");
    private static final ShareClassId CLS_A = ShareClassId.of("class-a");
    private static final ShareClassId CLS_B = ShareClassId.of("class-b");
    private static final PolicyId POL1 = PolicyId.of("pol-1");
    private static final Year Y2026 = Year.of(2026);
    private static final LocalDate DEATH = LocalDate.parse("2026-06-15");

    private static final PersonalTaxResponse BASE_PERSONAL = PersonalTaxEngineTestUtils.calculator()
            .calculate(PersonalTaxRequest.builder()
                    .year(Y2026)
                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                            .id(ALEX)
                            .age(60)
                            .dateOfDeath(DEATH)
                            .build()))
                    .build());

    private static final GraduatedRateEstateTax BASE_ESTATE = EstateIncomeTaxTestUtils.calculate(
                    EstateIncomeTaxRequest.builder()
                            .year(Y2026)
                            .dateOfDeath(DEATH)
                            .taxYearEnd(LocalDate.parse("2026-12-31"))
                            .build())
            .tax();

    private static final CorporateTax BASE_CORP_TAX = CorporateTaxTestUtils.calculator()
            .calculate(CorporateTaxRequest.builder()
                    .year(Y2026)
                    .corporations(List.of(CorporateTaxYear.builder()
                            .id(OPCO)
                            .windUp(WindUpYear.builder().cash(Money.of("1000")).build())
                            .build()))
                    .build())
            .corporations()
            .get(OPCO);

    private static PersonalTaxRequest.Taxpayer alexDying() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .age(60)
                .dateOfDeath(DEATH)
                .build();
    }

    private static PersonalTaxRequest.Taxpayer samDying() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .age(58)
                .dateOfDeath(LocalDate.parse("2026-07-01"))
                .build();
    }

    private static PersonalTaxRequest.Taxpayer samAlive() {
        return PersonalTaxRequest.Taxpayer.builder().id(SAM).age(58).build();
    }

    private static PersonalTaxRequest onePersonFinalReturns() {
        return PersonalTaxRequest.builder()
                .year(Y2026)
                .people(List.of(alexDying()))
                .build();
    }

    private static CorporateTaxYear simpleCorp(CorporationId id) {
        return CorporateTaxYear.builder()
                .id(id)
                .windUp(WindUpYear.builder().cash(Money.of("10000")).build())
                .build();
    }

    private static Holding simpleHolding(PersonId holder, CorporationId corp) {
        return Holding.builder().holderId(holder).corporationId(corp).build();
    }

    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder baseRequest() {
        return SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(onePersonFinalReturns())
                .corporations(List.of(simpleCorp(OPCO)))
                .holdings(List.of(simpleHolding(ALEX, OPCO)));
    }

    private <A extends Annotation> List<ValidationError> check(
            ConstraintValidator<A, SharesAtDeathRequest> validator, @Nullable SharesAtDeathRequest request) {
        var recorder = new Recorder();
        boolean valid = validator.isValid(request, recorder.context());
        if (valid) {
            assertThat(recorder.errors).isEmpty();
        }
        return List.copyOf(recorder.errors);
    }

    private static final class Recorder {

        private final List<ValidationError> errors = new ArrayList<>();
        private final java.util.Map<String, Object> params = new java.util.HashMap<>();

        ConstraintValidatorContext context() {
            return (ConstraintValidatorContext) Proxy.newProxyInstance(
                    HibernateConstraintValidatorContext.class.getClassLoader(),
                    new Class<?>[] {HibernateConstraintValidatorContext.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "disableDefaultConstraintViolation" -> null;
                        case "getDefaultConstraintMessageTemplate" -> "default-message";
                        case "unwrap" -> ((Class<?>) args[0]).cast(proxy);
                        case "addMessageParameter" -> {
                            params.put((String) args[0], args[1]);
                            yield proxy;
                        }
                        case "buildConstraintViolationWithTemplate" -> {
                            String msg = (String) args[0];
                            for (var entry : params.entrySet()) {
                                msg = msg.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
                            }
                            params.clear();
                            yield proxy(ConstraintViolationBuilder.class, msg, new ArrayList<>(), proxy);
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }

        private Object proxy(Class<?> iface, String message, List<String> nodes, Object ctxProxy) {
            return Proxy.newProxyInstance(
                    iface.getClassLoader(), new Class<?>[] {iface}, (_, method, args) -> switch (method.getName()) {
                        case "addPropertyNode" -> {
                            nodes.add((String) args[0]);
                            yield proxy(method.getReturnType(), message, nodes, ctxProxy);
                        }
                        case "addContainerElementNode" -> {
                            nodes.add("<elem>");
                            yield proxy(method.getReturnType(), message, nodes, ctxProxy);
                        }
                        case "inIterable" -> proxy(method.getReturnType(), message, nodes, ctxProxy);
                        case "atIndex", "atKey" -> {
                            int target = nodes.size() - 2;
                            nodes.set(target, nodes.get(target) + "[" + args[0] + "]");
                            if ("<elem>".equals(nodes.getLast())) {
                                nodes.removeLast();
                            }
                            yield proxy(method.getReturnType(), message, nodes, ctxProxy);
                        }
                        case "addConstraintViolation" -> {
                            errors.add(ValidationError.of(String.join(".", nodes), message));
                            yield ctxProxy;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    @Nested
    class RulesAndNormalizer {

        @Test
        void windUpDispositionPlusOutlaysBranches() {
            var withOutlays = WindUpDisposition.builder()
                    .proceedsOfDisposition(Money.of("100"))
                    .adjustedCostBase(Money.of("200"))
                    .outlaysAndExpenses(Money.of("25"))
                    .stopLossReduction(Money.ZERO)
                    .capitalGain(Money.of("-125"))
                    .build();
            var withoutOutlays = WindUpDisposition.builder()
                    .proceedsOfDisposition(Money.of("50"))
                    .adjustedCostBase(Money.of("60"))
                    .stopLossReduction(Money.ZERO)
                    .capitalGain(Money.of("-10"))
                    .build();

            assertThat(withOutlays.plus(withoutOutlays).outlaysAndExpenses()).isEqualByComparingTo(Money.of("25"));
            assertThat(withOutlays.plus(withOutlays).outlaysAndExpenses()).isEqualByComparingTo(Money.of("50"));
            assertThat(withoutOutlays.plus(withOutlays).outlaysAndExpenses()).isEqualByComparingTo(Money.of("25"));
            assertThat(withoutOutlays.plus(withoutOutlays).outlaysAndExpenses()).isNull();
        }

        @Test
        void normalizerCompleteHandlesNullFinalReturnsAndPeople() {
            var normalizer = (DefaultSharesAtDeathNormalizer) SharesAtDeathTestUtils.normalizer();

            var noReturns = normalizer.complete(SharesAtDeathRequest.builder().build());
            assertThat(noReturns.getYear()).isEqualTo(Y2026);
            assertThat(noReturns.getFinalReturns()).isNull();

            var nullPeople = normalizer.complete(baseRequest()
                    .finalReturns(onePersonFinalReturns().withPeople(null))
                    .build());
            assertThat(nullPeople.getFinalReturns().getPeople()).isNull();

            var personWithBirthDate = PersonalTaxRequest.Taxpayer.builder()
                    .id(ALEX)
                    .birthDate(LocalDate.parse("1966-01-01"))
                    .dateOfDeath(DEATH)
                    .build();
            var listWithNull = normalizer.complete(baseRequest()
                    .finalReturns(onePersonFinalReturns().withPeople(Arrays.asList(null, personWithBirthDate)))
                    .build());
            assertThat(listWithNull.getFinalReturns().getPeople().get(0)).isNull();
            assertThat(listWithNull.getFinalReturns().getPeople().get(1).getAge())
                    .isEqualTo(60);
        }

        @Test
        void estateRulesDateChecks() {
            var rules = EstateIncomeTaxTestUtils.RULES;
            assertThat(rules.createdInTime(rules.getLifetimeBenefitTrustsFrom().minusDays(1)))
                    .isFalse();
            assertThat(rules.createdInTime(rules.getLifetimeBenefitTrustsFrom()))
                    .isTrue();

            assertThat(rules.lastFiscalPeriodEnds(LocalDate.parse("2010-01-01")))
                    .isEqualTo(rules.getTestamentaryTrustFiscalPeriodsUntil());
            assertThat(rules.lastFiscalPeriodEnds(LocalDate.parse("2025-01-01")))
                    .isEqualTo(LocalDate.parse("2028-01-01"));

            LocalDate trustsStart = rules.getTrustsFrom().atDay(1);
            assertThat(rules.covers(trustsStart.minusDays(1))).isFalse();
            assertThat(rules.covers(trustsStart)).isTrue();

            LocalDate created = LocalDate.parse("2026-06-15");
            assertThat(rules.settlorOldEnough(
                            created.minusYears(rules.getSettlorAge()).plusDays(1), created))
                    .isFalse();
            assertThat(rules.settlorOldEnough(created.minusYears(rules.getSettlorAge()), created))
                    .isTrue();
        }
    }

    @Nested
    class CorporationsToWindUpTests {

        private final CorporationsToWindUp.Validator validator = new CorporationsToWindUp.Validator();

        @Test
        void nullGuardsAndEmptyOrUnwantedFields() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withHoldings(null)))
                    .isEmpty();
            assertThat(CorporationsToWindUp.Validator.windsUp(
                            baseRequest().build().withHoldings(null)))
                    .isFalse();

            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().corporations(List.of()).build()))
                    .containsExactly(ValidationError.of("corporations", "must not be empty"));

            var spouseOnly = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .people(List.of(alexDying(), samAlive()))
                            .build())
                    .holdings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .passesTo(PassesTo.SPOUSE)
                            .build()))
                    .build();
            assertThat(check(validator, spouseOnly.withCorporations(null))).isEmpty();

            var spouseWithWindUpFields = spouseOnly.toBuilder()
                    .windUpYear(Y2026)
                    .corporations(List.of(simpleCorp(SUBCO)))
                    .windUpElections(List.of(WindUpElections.builder()
                            .corporationId(SUBCO)
                            .corporations(List.of(
                                    CorporateTaxElections.builder().id(SUBCO).build()))
                            .build()))
                    .subsidiariesWoundUp(List.of(
                            SubsidiaryWoundUp.builder().corporationId(SUBCO).build()))
                    .precedingYears(List.of(CorporateTaxRequest.builder()
                            .year(Year.of(2025))
                            .corporations(List.of(simpleCorp(SUBCO)))
                            .build()))
                    .outsideAssociates(List.of(OutsideAssociate.builder()
                            .corporationId(EXTCO)
                            .associatedGroup("g1")
                            .build()))
                    .build();
            assertThat(check(validator, spouseWithWindUpFields))
                    .extracting(ValidationError::field)
                    .containsExactlyInAnyOrder(
                            "windUpYear",
                            "corporations",
                            "windUpElections",
                            "subsidiariesWoundUp",
                            "precedingYears",
                            "outsideAssociates");
        }
    }

    @Nested
    class CapitalDividendElectedOnceTests {

        private final CapitalDividendElectedOnce.Validator validator = new CapitalDividendElectedOnce.Validator();

        @Test
        void nullGuardsAndDuplicateOrMatchingFiftyPercentLine100() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withHoldings(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();

            var corpNoId = CorporateTaxYear.builder()
                    .windUp(WindUpYear.builder()
                            .capitalDividendElected(Money.of("100"))
                            .build())
                    .build();
            var corpElected = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .capitalDividendElected(Money.of("100"))
                            .build())
                    .build();
            var req = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .people(List.of(alexDying(), samDying()))
                            .build())
                    .build()
                    .withCorporations(Arrays.asList(null, corpNoId, corpElected, simpleCorp(OPCO)))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder()
                                    .holderId(ALEX)
                                    .way(Way.FIFTY_PERCENT_SOLUTION)
                                    .fiftyPercentSolutionCapitalDividend(Money.of("50"))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .fiftyPercentSolutionCapitalDividend(Money.of("50"))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .way(Way.FIFTY_PERCENT_SOLUTION)
                                    .fiftyPercentSolutionCapitalDividend(Money.of("50"))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(OPCO)
                                    .way(Way.FIFTY_PERCENT_SOLUTION)
                                    .fiftyPercentSolutionCapitalDividend(Money.of("50"))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(OPCO)
                                    .way(Way.FIFTY_PERCENT_SOLUTION)
                                    .fiftyPercentSolutionCapitalDividend(Money.of("75"))
                                    .build()));

            assertThat(check(validator, req))
                    .containsExactly(
                            ValidationError.of("holdings[2].fiftyPercentSolutionCapitalDividend", "default-message"),
                            ValidationError.of(
                                    "holdings[5].fiftyPercentSolutionCapitalDividend",
                                    CapitalDividendElectedOnce.Validator.DIFFERENT));
        }
    }

    @Nested
    class DividendsOfAHoldingTests {

        private final DividendsOfAHolding.Validator validator = new DividendsOfAHolding.Validator();

        @Test
        void nullGuardsEstateDividendsAndOldSharesCost() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withHoldings(null)))
                    .isEmpty();

            var validOldShare = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .oldShareTaxableDividendsReceived(Money.of("10"))
                    .oldShareAdjustedCostBase(Money.of("100"))
                    .build();
            var missingOldCost = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .oldShareTaxableDividendsReceived(Money.of("10"))
                    .build();
            var nullOldDivs = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .build()
                    .withOldShareCapitalDividendsReceived(null)
                    .withOldShareTaxableDividendsReceived(null);
            var overEstateCap = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .capitalDividendsReceivedByTheEstate(Money.of("50"))
                    .build();
            var overEstateTax = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .taxableDividendsReceivedByTheEstate(Money.of("50"))
                    .build();

            var req = baseRequest()
                    .build()
                    .withHoldings(Arrays.asList(
                            null,
                            simpleHolding(ALEX, OPCO).withFixedClaimShares(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .taxableDividendsReceived(Money.of("100"))
                                    .fixedClaimShares(List.of(validOldShare))
                                    .build()
                                    .withCapitalDividendsReceived(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .fixedClaimShares(List.of(nullOldDivs))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .taxableDividendsReceived(Money.of("100"))
                                    .fixedClaimShares(List.of(missingOldCost))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .capitalDividendsReceivedByTheEstate(Money.of("10"))
                                    .fixedClaimShares(List.of(overEstateCap))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .taxableDividendsReceivedByTheEstate(Money.of("10"))
                                    .fixedClaimShares(List.of(overEstateTax))
                                    .build()));

            assertThat(check(validator, req))
                    .extracting(ValidationError::field)
                    .containsExactly(
                            "holdings[4].fixedClaimShares",
                            "holdings[5].fixedClaimShares",
                            "holdings[6].fixedClaimShares");
        }
    }

    @Nested
    class PaidUpCapitalOfItsClassesTests {

        private final PaidUpCapitalOfItsClasses.Validator validator = new PaidUpCapitalOfItsClasses.Validator();

        @Test
        void nullGuardsAndRefusedPaidUpCapitalOnHoldingsAndOthers() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();

            var classedCorp = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder()
                            .shareClasses(List.of(
                                    WindUpYear.ClassOfShares.builder().id(CLS_A).build()))
                            .build())
                    .build();
            var nullClassesCorp = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .windUp(WindUpYear.builder().build().withShareClasses(null))
                    .build();
            var noIdCorp = CorporateTaxYear.builder()
                    .windUp(WindUpYear.builder().build())
                    .build();

            var withNullLists = baseRequest()
                    .build()
                    .withCorporations(Arrays.asList(null, noIdCorp, nullClassesCorp, classedCorp))
                    .withHoldings(null)
                    .withOtherHoldings(null);
            assertThat(check(validator, withNullLists)).isEmpty();

            var withViolations = baseRequest()
                    .build()
                    .withCorporations(List.of(classedCorp))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(ALEX).build(),
                            Holding.builder().corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .sharesPaidUpCapital(Money.of("10"))
                                    .build(),
                            simpleHolding(SAM, OPCO)))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder().payoutShare(Rate.of("0.5")).build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .sharesPaidUpCapital(Money.of("10"))
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .build()));

            assertThat(check(validator, withViolations))
                    .extracting(ValidationError::field)
                    .containsExactly("holdings[3].sharesPaidUpCapital", "otherHoldings[2].sharesPaidUpCapital");
        }
    }

    @Nested
    class ClassesOfAHoldingTests {

        private final ClassesOfAHolding.Validator validator = new ClassesOfAHolding.Validator();

        @Test
        void nullGuardsPartialClassesAndTotalsExceeded() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withHoldings(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();

            var classedCorp = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .shareClasses(List.of(
                                    WindUpYear.ClassOfShares.builder().id(CLS_A).build()))
                            .build())
                    .build();
            var nullClassesCorp = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .windUp(WindUpYear.builder().build().withShareClasses(null))
                    .build();
            var noIdCorp = CorporateTaxYear.builder().build();

            var onlyPuc = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .sharesPaidUpCapital(Money.of("10"))
                    .build();
            var onlyAcb = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .sharesAdjustedCostBase(Money.of("10"))
                    .build();
            var bothSmall = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .sharesAdjustedCostBase(Money.of("10"))
                    .sharesPaidUpCapital(Money.of("10"))
                    .build();
            var overAcb = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .sharesAdjustedCostBase(Money.of("200"))
                    .sharesPaidUpCapital(Money.of("10"))
                    .build();
            var overPuc = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.ONE)
                    .sharesAdjustedCostBase(Money.of("10"))
                    .sharesPaidUpCapital(Money.of("200"))
                    .build();

            var req = baseRequest()
                    .build()
                    .withCorporations(Arrays.asList(null, noIdCorp, nullClassesCorp, classedCorp, simpleCorp(OPCO)))
                    .withHoldings(Arrays.asList(
                            null,
                            simpleHolding(ALEX, OPCO).withFixedClaimShares(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .fixedClaimShares(List.of(onlyPuc))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .fixedClaimShares(List.of(onlyPuc))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .fixedClaimShares(List.of(onlyAcb))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .sharesAdjustedCostBase(Money.of("100"))
                                    .fixedClaimShares(List.of(bothSmall))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .sharesPaidUpCapital(Money.of("100"))
                                    .fixedClaimShares(List.of(bothSmall))
                                    .build()
                                    .withSharesAdjustedCostBase(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .sharesAdjustedCostBase(Money.of("100"))
                                    .sharesPaidUpCapital(Money.of("100"))
                                    .fixedClaimShares(List.of(overAcb))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .sharesAdjustedCostBase(Money.of("100"))
                                    .sharesPaidUpCapital(Money.of("100"))
                                    .fixedClaimShares(List.of(overPuc))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .sharesAdjustedCostBase(Money.of("100"))
                                    .sharesPaidUpCapital(Money.of("100"))
                                    .fixedClaimShares(List.of(bothSmall))
                                    .build()));

            assertThat(check(validator, req))
                    .extracting(ValidationError::field)
                    .containsExactly(
                            "holdings[3].fixedClaimShares",
                            "holdings[4].fixedClaimShares",
                            "holdings[5].fixedClaimShares",
                            "holdings[6].fixedClaimShares",
                            "holdings[7].fixedClaimShares",
                            "holdings[8].fixedClaimShares");
        }
    }

    @Nested
    class KnownFixedClaimsTests {

        private final KnownFixedClaims.Validator validator = new KnownFixedClaims.Validator();

        @Test
        void nullGuardsDuplicatesWrongCorpAndFractionArithmetic() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withFixedClaims(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withHoldings(null)))
                    .isEmpty();

            var cOpco = FixedClaim.builder()
                    .id("c1")
                    .corporationId(OPCO)
                    .redemptionValue(Money.of("1000"))
                    .build();
            var cSubco = FixedClaim.builder()
                    .id("c2")
                    .corporationId(SUBCO)
                    .redemptionValue(Money.of("1000"))
                    .build();
            var cNoId = FixedClaim.builder()
                    .corporationId(OPCO)
                    .redemptionValue(Money.of("100"))
                    .build();

            assertThat(check(
                            validator,
                            baseRequest().fixedClaims(List.of(cOpco)).build().withOtherHoldings(null)))
                    .isEmpty();

            var req = baseRequest()
                    .build()
                    .withFixedClaims(Arrays.asList(null, cNoId, cOpco, cOpco, cSubco))
                    .withHoldings(Arrays.asList(
                            null,
                            simpleHolding(ALEX, OPCO).withFixedClaimShares(null),
                            simpleHolding(ALEX, OPCO)
                                    .withFixedClaimShares(Arrays.asList(
                                            null,
                                            FixedClaimShare.builder()
                                                    .share(Rate.of("0.5"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("missing")
                                                    .share(Rate.of("0.5"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c2")
                                                    .share(Rate.of("0.5"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .shares(BigDecimal.ONE)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .shares(BigDecimal.ZERO)
                                                    .issuedShares(BigDecimal.TEN)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .shares(BigDecimal.ONE)
                                                    .issuedShares(BigDecimal.ZERO)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .share(Rate.ZERO)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .shares(BigDecimal.ONE)
                                                    .issuedShares(BigDecimal.valueOf(3))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .shares(BigDecimal.ONE)
                                                    .issuedShares(BigDecimal.valueOf(3))
                                                    .build()))))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.2"))
                                    .build()
                                    .withFixedClaimShares(null),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.2"))
                                    .build()
                                    .withFixedClaimShares(Arrays.asList(
                                            null,
                                            FixedClaimShare.builder()
                                                    .share(Rate.of("0.1"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("missing")
                                                    .share(Rate.of("0.1"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c2")
                                                    .share(Rate.of("0.1"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .share(Rate.ZERO)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .shares(BigDecimal.valueOf(3))
                                                    .issuedShares(BigDecimal.valueOf(4))
                                                    .build()))));

            assertThat(check(validator, req))
                    .extracting(ValidationError::field)
                    .containsExactly(
                            "fixedClaims[3].id",
                            "holdings[2].fixedClaimShares",
                            "holdings[2].fixedClaimShares",
                            "otherHoldings[2].fixedClaimShares");
        }
    }

    @Nested
    class ClassedFixedClaimsTests {

        private final ClassedFixedClaims.Validator validator = new ClassedFixedClaims.Validator();

        @Test
        void nullGuardsClassLookupAndForbiddenShareFields() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withFixedClaims(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();

            var clsWithRedemption = WindUpYear.ClassOfShares.builder()
                    .id(CLS_A)
                    .redemptionValue(Money.of("1000"))
                    .build();
            var clsWithoutRedemption =
                    WindUpYear.ClassOfShares.builder().id(CLS_B).build();
            var classedCorp = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder()
                            .build()
                            .withShareClasses(Arrays.asList(null, clsWithoutRedemption, clsWithRedemption)))
                    .build();
            var nullClassesCorp = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .windUp(WindUpYear.builder().build().withShareClasses(null))
                    .build();
            var unclassedCorp = simpleCorp(HOLDCO);
            var noWindUpCorp = CorporateTaxYear.builder().id(NEWCO).build();
            var noIdCorp = CorporateTaxYear.builder().build();

            var validClassedClaim = FixedClaim.builder()
                    .id("c-classed")
                    .corporationId(OPCO)
                    .shareClassId(CLS_A)
                    .build();
            var classedNoId =
                    FixedClaim.builder().corporationId(OPCO).shareClassId(CLS_A).build();

            assertThat(check(
                            validator,
                            baseRequest()
                                    .corporations(List.of(classedCorp))
                                    .fixedClaims(List.of(validClassedClaim))
                                    .build()
                                    .withHoldings(null)
                                    .withOtherHoldings(null)))
                    .isEmpty();

            var req = baseRequest()
                    .build()
                    .withCorporations(
                            Arrays.asList(null, noIdCorp, classedCorp, nullClassesCorp, unclassedCorp, noWindUpCorp))
                    .withFixedClaims(Arrays.asList(
                            null,
                            FixedClaim.builder().id("c-no-corp").build(),
                            FixedClaim.builder()
                                    .id("c-missing-class")
                                    .corporationId(OPCO)
                                    .build(),
                            FixedClaim.builder()
                                    .id("c-missing-redemption")
                                    .corporationId(SUBCO)
                                    .build(),
                            FixedClaim.builder()
                                    .id("c-no-windup-class")
                                    .corporationId(NEWCO)
                                    .shareClassId(CLS_A)
                                    .build(),
                            FixedClaim.builder()
                                    .id("c-unclassed-class")
                                    .corporationId(HOLDCO)
                                    .shareClassId(CLS_A)
                                    .build(),
                            FixedClaim.builder()
                                    .id("c-unknown-class")
                                    .corporationId(OPCO)
                                    .shareClassId(ShareClassId.of("missing"))
                                    .build(),
                            FixedClaim.builder()
                                    .id("c-no-redemp-class")
                                    .corporationId(OPCO)
                                    .shareClassId(CLS_B)
                                    .build(),
                            FixedClaim.builder()
                                    .id("c-both")
                                    .corporationId(OPCO)
                                    .shareClassId(CLS_A)
                                    .redemptionValue(Money.of("50"))
                                    .build(),
                            classedNoId,
                            validClassedClaim))
                    .withHoldings(Arrays.asList(
                            null,
                            simpleHolding(ALEX, OPCO).withFixedClaimShares(null),
                            Holding.builder().corporationId(OPCO).build(),
                            simpleHolding(ALEX, OPCO)
                                    .withFixedClaimShares(Arrays.asList(
                                            null,
                                            FixedClaimShare.builder()
                                                    .claimId("other")
                                                    .share(Rate.ONE)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c-classed")
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c-classed")
                                                    .share(Rate.of("0.5"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c-classed")
                                                    .shares(BigDecimal.ONE)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c-classed")
                                                    .issuedShares(BigDecimal.TEN)
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c-classed")
                                                    .sharesPaidUpCapital(Money.of("10"))
                                                    .build()))))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .build()
                                    .withFixedClaimShares(null),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("c-classed")
                                            .share(Rate.of("0.5"))
                                            .build()))
                                    .build()));

            assertThat(check(validator, req))
                    .extracting(ValidationError::field)
                    .containsExactly(
                            "fixedClaims[2].shareClassId",
                            "fixedClaims[3].redemptionValue",
                            "fixedClaims[4].shareClassId",
                            "fixedClaims[5].shareClassId",
                            "fixedClaims[6].shareClassId",
                            "fixedClaims[7].shareClassId",
                            "fixedClaims[8].redemptionValue",
                            "holdings[3].fixedClaimShares",
                            "holdings[3].fixedClaimShares",
                            "holdings[3].fixedClaimShares",
                            "holdings[3].fixedClaimShares",
                            "otherHoldings[2].fixedClaimShares");
        }

        @Test
        void heldCountsMatchingCorporateAndOtherShareholders() {
            var windUp = WindUpYear.builder()
                    .shareholders(List.of(
                            WindUpYear.Shareholder.builder()
                                    .corporationId(HOLDCO)
                                    .holdings(List.of(
                                            WindUpYear.Holding.builder()
                                                    .shareClassId(CLS_A)
                                                    .shares(BigDecimal.valueOf(3))
                                                    .build(),
                                            WindUpYear.Holding.builder()
                                                    .shareClassId(CLS_B)
                                                    .shares(BigDecimal.valueOf(9))
                                                    .build()))
                                    .build(),
                            WindUpYear.Shareholder.builder()
                                    .corporationId(SUBCO)
                                    .holdings(List.of(WindUpYear.Holding.builder()
                                            .shareClassId(CLS_A)
                                            .shares(BigDecimal.valueOf(5))
                                            .build()))
                                    .build()))
                    .otherShareholders(List.of(
                            WindUpYear.OtherShareholder.builder()
                                    .holderId(ALEX)
                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                            .shareClassId(CLS_A)
                                            .shares(BigDecimal.valueOf(7))
                                            .build()))
                                    .build(),
                            WindUpYear.OtherShareholder.builder()
                                    .holderId(SAM)
                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                            .shareClassId(CLS_A)
                                            .shares(BigDecimal.valueOf(2))
                                            .build()))
                                    .build()))
                    .build();

            assertThat(ClassedFixedClaims.Validator.held(windUp, CLS_A, List.of(HOLDCO, ALEX)))
                    .isEqualByComparingTo(BigDecimal.TEN);
        }
    }

    @Nested
    class KnownOtherHoldingsTests {

        private final KnownOtherHoldings.Validator validator = new KnownOtherHoldings.Validator();

        @Test
        void nullGuardsReferencesDividendsCyclesAndShares() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withOtherHoldings(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();

            assertThat(check(validator, baseRequest().build().withHoldings(null).withFixedClaims(null)))
                    .isEmpty();

            var corpWithDivs = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder().build().withSubsidiaries(null))
                    .build()
                    .withDividendsReceived(Arrays.asList(
                            null,
                            TaxableDividendReceived.builder()
                                    .fromCorporationId(EXTCO)
                                    .build(),
                            TaxableDividendReceived.builder()
                                    .fromCorporationId(SUBCO)
                                    .build()));
            var corpNullDivs = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .windUp(WindUpYear.builder()
                            .build()
                            .withSubsidiaries(Arrays.asList(
                                    null,
                                    Subsidiary.builder().build(),
                                    Subsidiary.builder().corporationId(EXTCO).build())))
                    .build()
                    .withDividendsReceived(null);
            var corpNoWindUp = CorporateTaxYear.builder().id(HOLDCO).build();
            var corpNoId = CorporateTaxYear.builder().build();

            var spouseOnlyCorp = CorporationId.of("spouse-co");
            var req = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .people(List.of(alexDying(), samAlive()))
                            .build())
                    .build()
                    .withCorporations(Arrays.asList(null, corpNoId, corpWithDivs, corpNullDivs, corpNoWindUp))
                    .withFixedClaims(Arrays.asList(
                            null,
                            FixedClaim.builder().corporationId(OPCO).build(),
                            FixedClaim.builder()
                                    .id("c-opco")
                                    .corporationId(OPCO)
                                    .build()))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(ALEX).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(spouseOnlyCorp)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.valueOf(-1))
                                    .issuedShares(BigDecimal.TEN)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.ONE)
                                    .issuedShares(BigDecimal.ZERO)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.ONE)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .issuedShares(BigDecimal.TEN)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("-0.1"))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.valueOf(6))
                                    .issuedShares(BigDecimal.TEN)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.valueOf(5))
                                    .issuedShares(BigDecimal.TEN)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .payoutShare(Rate.of("0.6"))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .payoutShare(Rate.of("0.6"))
                                    .build()))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder().payoutShare(Rate.of("0.1")).build(),
                            OtherHolding.builder()
                                    .corporationId(spouseOnlyCorp)
                                    .payoutShare(Rate.of("0.2"))
                                    .build()
                                    .withFixedClaimShares(null),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .holderCorporationId(OPCO)
                                    .shares(BigDecimal.ONE)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .holderCorporationId(EXTCO)
                                    .shares(BigDecimal.valueOf(-1))
                                    .issuedShares(BigDecimal.TEN)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.ONE)
                                    .issuedShares(BigDecimal.ZERO)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("-0.1"))
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(SUBCO)
                                    .payoutShare(Rate.ZERO)
                                    .build()
                                    .withFixedClaimShares(Arrays.asList(
                                            null,
                                            FixedClaimShare.builder()
                                                    .share(Rate.of("0.1"))
                                                    .build(),
                                            FixedClaimShare.builder()
                                                    .claimId("c-opco")
                                                    .share(Rate.of("0.1"))
                                                    .build())),
                            // Cycle B <-> C reached from A -> B (triggers seen.add false) and 3-node cycle
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .holderCorporationId(SUBCO)
                                    .payoutShare(Rate.ZERO)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(SUBCO)
                                    .holderCorporationId(HOLDCO)
                                    .payoutShare(Rate.ZERO)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(HOLDCO)
                                    .holderCorporationId(SUBCO)
                                    .payoutShare(Rate.ZERO)
                                    .build()));

            var errors = check(validator, req);
            assertThat(errors)
                    .extracting(ValidationError::field)
                    .contains(
                            "otherHoldings[3].holderCorporationId",
                            "otherHoldings[4].holderCorporationId",
                            "otherHoldings[7].fixedClaimShares",
                            "holdings[9].shares",
                            "holdings[11].payoutShare",
                            "otherHoldings[9].holderCorporationId",
                            "otherHoldings[10].holderCorporationId",
                            "corporations[3].windUp.subsidiaries[2].corporationId",
                            "corporations[2].dividendsReceived[2].fromCorporationId");

            var threeCycle = baseRequest()
                    .corporations(List.of(simpleCorp(OPCO), simpleCorp(SUBCO), simpleCorp(HOLDCO)))
                    .otherHoldings(List.of(
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .holderCorporationId(SUBCO)
                                    .payoutShare(Rate.ZERO)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(SUBCO)
                                    .holderCorporationId(HOLDCO)
                                    .payoutShare(Rate.ZERO)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(HOLDCO)
                                    .holderCorporationId(OPCO)
                                    .payoutShare(Rate.ZERO)
                                    .build()))
                    .build();
            assertThat(check(validator, threeCycle))
                    .extracting(ValidationError::field)
                    .containsExactly(
                            "otherHoldings[0].holderCorporationId",
                            "otherHoldings[1].holderCorporationId",
                            "otherHoldings[2].holderCorporationId");
        }
    }

    @Nested
    class WindUpsListEveryHoldingTests {

        private final WindUpsListEveryHolding.Validator validator = new WindUpsListEveryHolding.Validator();

        @Test
        void nullGuardsZeroSharesDuplicatesAndHolderCollections() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();

            var corpNullClasses = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .windUp(WindUpYear.builder().build().withShareClasses(null))
                    .build();
            var corpClassed = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder()
                            .shareClasses(List.of(
                                    WindUpYear.ClassOfShares.builder().id(CLS_A).build()))
                            .build()
                            .withShareholders(Arrays.asList(
                                    null,
                                    WindUpYear.Shareholder.builder().build(),
                                    WindUpYear.Shareholder.builder()
                                            .corporationId(HOLDCO)
                                            .build()))
                            .withOtherShareholders(Arrays.asList(
                                    null,
                                    WindUpYear.OtherShareholder.builder()
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .build(),
                                    WindUpYear.OtherShareholder.builder()
                                            .holderId(ALEX)
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .build())))
                    .build();
            var corpNullHolders = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .shareClasses(List.of(
                                    WindUpYear.ClassOfShares.builder().id(CLS_A).build()))
                            .build()
                            .withShareholders(null)
                            .withOtherShareholders(null))
                    .build();

            var nullLists = baseRequest()
                    .build()
                    .withCorporations(Arrays.asList(
                            null, CorporateTaxYear.builder().build(), corpNullClasses, corpClassed, corpNullHolders))
                    .withHoldings(null)
                    .withOtherHoldings(null);
            assertThat(check(validator, nullLists)).isEmpty();

            var req = baseRequest()
                    .build()
                    .withCorporations(List.of(corpClassed))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(ALEX).build(),
                            Holding.builder().corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.ZERO)
                                    .build()
                                    .withFixedClaimShares(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.ZERO)
                                    .build()
                                    .withFixedClaimShares(Arrays.asList(
                                            null,
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .share(Rate.ZERO)
                                                    .shares(BigDecimal.ZERO)
                                                    .build())),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.ZERO)
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("c1")
                                            .shares(BigDecimal.TEN)
                                            .build()))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .build()
                                    .withWindUpHolderIds(Arrays.asList((PartyId) null)),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .build()))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder().payoutShare(Rate.of("0.5")).build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.ZERO)
                                    .shares(BigDecimal.ZERO)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.TEN)
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .holderCorporationId(HOLDCO)
                                    .payoutShare(Rate.ZERO)
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("c1")
                                            .share(Rate.of("0.5"))
                                            .build()))
                                    .build()));

            assertThat(check(validator, req))
                    .extracting(ValidationError::field)
                    .containsExactly("holdings[6]", "holdings[7]", "otherHoldings[3]");
        }
    }

    @Nested
    class FinalReturnElectionsOfTheRequestTests {

        private final FinalReturnElectionsOfTheRequest.Validator validator =
                new FinalReturnElectionsOfTheRequest.Validator();

        @Test
        void nullGuardsFilingSelectionAndConflictChecks() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withFinalReturnElections(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withFinalReturns(null)))
                    .isEmpty();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .finalReturns(onePersonFinalReturns().withPeople(null))
                                    .build()))
                    .isEmpty();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .finalReturns(onePersonFinalReturns().withDependants(null))
                                    .build()))
                    .isEmpty();

            var emptyElections = PersonalTaxElections.builder()
                    .people(List.of(
                            PersonalTaxElections.Person.builder().id(ALEX).build()))
                    .build();

            var badSelectors = baseRequest()
                    .build()
                    .withFinalReturnElections(Arrays.asList(
                            null,
                            FinalReturnElections.builder()
                                    .deceasedId(ALEX)
                                    .jointly(true)
                                    .elections(emptyElections)
                                    .build(),
                            FinalReturnElections.builder()
                                    .jointly(true)
                                    .way(Way.DOUBLE_TAX)
                                    .elections(emptyElections)
                                    .build(),
                            FinalReturnElections.builder()
                                    .jointly(false)
                                    .elections(emptyElections)
                                    .build(),
                            FinalReturnElections.builder()
                                    .way(Way.DOUBLE_TAX)
                                    .elections(emptyElections)
                                    .build(),
                            FinalReturnElections.builder()
                                    .deceasedId(ALEX)
                                    .elections(emptyElections)
                                    .build(),
                            FinalReturnElections.builder()
                                    .jointly(true)
                                    .elections(emptyElections)
                                    .build(),
                            FinalReturnElections.builder().elections(null).build(),
                            FinalReturnElections.builder()
                                    .elections(emptyElections.withPeople(null))
                                    .build(),
                            FinalReturnElections.builder()
                                    .elections(emptyElections.withDependants(null))
                                    .build()));

            assertThat(check(validator, badSelectors))
                    .extracting(ValidationError::field)
                    .contains(
                            "finalReturnElections[1]",
                            "finalReturnElections[2]",
                            "finalReturnElections[3]",
                            "finalReturnElections[4]",
                            "finalReturnElections[5]",
                            "finalReturnElections[6].jointly");

            // Joint with null holdings, with spouse-only holding (passesToTheEstate == false), and with 2 estate
            // holders
            var jointNullHoldings = baseRequest()
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .jointly(true)
                            .elections(emptyElections)
                            .build()))
                    .build()
                    .withHoldings(null);
            assertThat(check(validator, jointNullHoldings))
                    .extracting(ValidationError::field)
                    .containsExactly("finalReturnElections[0].jointly");

            var jointSpouseHolding = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .people(List.of(alexDying(), samAlive()))
                            .build())
                    .holdings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .passesTo(PassesTo.SPOUSE)
                            .build()))
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .jointly(true)
                            .elections(PersonalTaxElections.builder()
                                    .people(List.of(
                                            PersonalTaxElections.Person.builder()
                                                    .id(ALEX)
                                                    .build(),
                                            PersonalTaxElections.Person.builder()
                                                    .id(SAM)
                                                    .build()))
                                    .build())
                            .build()))
                    .build();
            assertThat(check(validator, jointSpouseHolding))
                    .extracting(ValidationError::field)
                    .containsExactly("finalReturnElections[0].jointly");

            var twoHolders = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .people(List.of(alexDying(), samDying()))
                            .build())
                    .corporations(List.of(simpleCorp(OPCO)))
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .jointly(true)
                            .elections(PersonalTaxElections.builder()
                                    .people(List.of(
                                            PersonalTaxElections.Person.builder()
                                                    .id(ALEX)
                                                    .build(),
                                            PersonalTaxElections.Person.builder()
                                                    .id(SAM)
                                                    .build()))
                                    .build())
                            .build()))
                    .build()
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            simpleHolding(ALEX, OPCO),
                            simpleHolding(SAM, OPCO)));
            assertThat(check(validator, twoHolders)).isEmpty();

            // diesInTheYear branches: no dateOfDeath, wrong year, null request year, and null taxpayer element
            var alivePerson =
                    PersonalTaxRequest.Taxpayer.builder().id(SAM).age(50).build();
            var wrongYearPerson = PersonalTaxRequest.Taxpayer.builder()
                    .id(OTHER_PERSON)
                    .age(50)
                    .dateOfDeath(LocalDate.parse("2025-05-01"))
                    .build();
            var deathChecks = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .build()
                            .withPeople(Arrays.asList(null, alexDying(), alivePerson, wrongYearPerson)))
                    .corporations(List.of(simpleCorp(OPCO)))
                    .holdings(List.of(simpleHolding(ALEX, OPCO)))
                    .finalReturnElections(List.of(
                            FinalReturnElections.builder()
                                    .deceasedId(SAM)
                                    .way(Way.DOUBLE_TAX)
                                    .elections(PersonalTaxElections.builder()
                                            .build()
                                            .withPeople(Arrays.asList(
                                                    null,
                                                    PersonalTaxElections.Person.builder()
                                                            .id(ALEX)
                                                            .build(),
                                                    PersonalTaxElections.Person.builder()
                                                            .id(SAM)
                                                            .build(),
                                                    PersonalTaxElections.Person.builder()
                                                            .id(OTHER_PERSON)
                                                            .build())))
                                    .build(),
                            FinalReturnElections.builder()
                                    .deceasedId(OTHER_PERSON)
                                    .way(Way.DOUBLE_TAX)
                                    .elections(PersonalTaxElections.builder()
                                            .build()
                                            .withPeople(Arrays.asList(
                                                    null,
                                                    PersonalTaxElections.Person.builder()
                                                            .id(ALEX)
                                                            .build(),
                                                    PersonalTaxElections.Person.builder()
                                                            .id(SAM)
                                                            .build(),
                                                    PersonalTaxElections.Person.builder()
                                                            .id(OTHER_PERSON)
                                                            .build())))
                                    .build()))
                    .build();
            assertThat(check(validator, deathChecks))
                    .extracting(ValidationError::field)
                    .containsExactly("finalReturnElections[0].deceasedId", "finalReturnElections[1].deceasedId");

            // Request with null year and spouse-only holding (passesToTheEstate returns false across
            // null/other/no-corp/spouse)
            var noYearSpouseOnly = SharesAtDeathRequest.builder()
                    .finalReturns(PersonalTaxRequest.builder()
                            .people(List.of(alexDying(), samAlive()))
                            .build())
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .deceasedId(ALEX)
                            .elections(PersonalTaxElections.builder()
                                    .people(List.of(
                                            PersonalTaxElections.Person.builder()
                                                    .id(ALEX)
                                                    .build(),
                                            PersonalTaxElections.Person.builder()
                                                    .id(SAM)
                                                    .build()))
                                    .build())
                            .build()))
                    .build()
                    .withHoldings(Arrays.asList(
                            null,
                            simpleHolding(OTHER_PERSON, SUBCO),
                            Holding.builder().holderId(ALEX).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build()));
            assertThat(check(validator, noYearSpouseOnly)).isEmpty();

            // Null holdings with deceased-only filing (passesToTheEstate L189 false)
            var nullHoldingsSpouseFiling = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(onePersonFinalReturns())
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .deceasedId(ALEX)
                            .elections(emptyElections)
                            .build()))
                    .build()
                    .withHoldings(null);
            assertThat(check(validator, nullHoldingsSpouseFiling)).isEmpty();
        }

        @Test
        void personAndDependantElectionConflicts() {
            var claimsAlex = PersonalTaxRequest.Dependant.Claims.builder()
                    .eligibleDependantClaimantId(ALEX)
                    .build();
            var claimsSam = PersonalTaxRequest.Dependant.Claims.builder()
                    .eligibleDependantClaimantId(SAM)
                    .build();

            var household = PersonalTaxRequest.builder()
                    .year(Y2026)
                    .people(List.of(alexDying().withGiftsClaimed(Money.of("100")), samAlive()))
                    .dependants(List.of(
                            PersonalTaxRequest.Dependant.builder()
                                    .age(10)
                                    .claims(claimsAlex)
                                    .build(),
                            PersonalTaxRequest.Dependant.builder()
                                    .age(12)
                                    .claims(claimsAlex)
                                    .build(),
                            PersonalTaxRequest.Dependant.builder()
                                    .age(14)
                                    .claims(claimsAlex)
                                    .build(),
                            PersonalTaxRequest.Dependant.builder().age(16).build()))
                    .build();

            var entryElections = PersonalTaxElections.builder()
                    .people(List.of(
                            PersonalTaxElections.Person.builder()
                                    .id(ALEX)
                                    .giftsClaimed(Money.of("100"))
                                    .nonCapitalLossesClaimed(Money.of("50"))
                                    .build(),
                            PersonalTaxElections.Person.builder()
                                    .id(SAM)
                                    .giftsClaimed(Money.of("20"))
                                    .build()))
                    .build()
                    .withDependants(Arrays.asList(
                            null,
                            PersonalTaxElections.Dependant.builder().build(),
                            PersonalTaxElections.Dependant.builder()
                                    .claims(claimsAlex)
                                    .build(),
                            PersonalTaxElections.Dependant.builder()
                                    .claims(claimsAlex)
                                    .build()));
            var matching = baseRequest()
                    .finalReturns(household)
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .elections(entryElections)
                            .build()))
                    .build();
            assertThat(check(validator, matching)).isEmpty();

            var conflicting = baseRequest()
                    .finalReturns(household)
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .elections(PersonalTaxElections.builder()
                                    .people(List.of(
                                            PersonalTaxElections.Person.builder()
                                                    .id(ALEX)
                                                    .giftsClaimed(Money.of("200"))
                                                    .build(),
                                            PersonalTaxElections.Person.builder()
                                                    .id(SAM)
                                                    .build()))
                                    .dependants(List.of(
                                            PersonalTaxElections.Dependant.builder()
                                                    .claims(claimsSam)
                                                    .build(),
                                            PersonalTaxElections.Dependant.builder()
                                                    .build(),
                                            PersonalTaxElections.Dependant.builder()
                                                    .build(),
                                            PersonalTaxElections.Dependant.builder()
                                                    .build()))
                                    .build())
                            .build()))
                    .build();
            assertThat(check(validator, conflicting))
                    .containsExactly(
                            ValidationError.of(
                                    "finalReturnElections[0].elections.people[0].giftsClaimed",
                                    FinalReturnElectionsOfTheRequest.Validator.OWN),
                            ValidationError.of(
                                    "finalReturnElections[0].elections.dependants[0].claims",
                                    FinalReturnElectionsOfTheRequest.Validator.OWN));

            // Lined with null dependant in household and null person in elections matching null-id person in household
            var nullDepInHousehold = baseRequest()
                    .finalReturns(
                            onePersonFinalReturns().withDependants(Arrays.asList((PersonalTaxRequest.Dependant) null)))
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .elections(PersonalTaxElections.builder()
                                    .people(List.of(PersonalTaxElections.Person.builder()
                                            .id(ALEX)
                                            .build()))
                                    .dependants(List.of(PersonalTaxElections.Dependant.builder()
                                            .build()))
                                    .build())
                            .build()))
                    .build();
            assertThat(check(validator, nullDepInHousehold)).isEmpty();

            var nullIdTaxpayer = PersonalTaxRequest.Taxpayer.builder().age(60).build();
            var nullGivenPerson = baseRequest()
                    .finalReturns(onePersonFinalReturns().withPeople(List.of(nullIdTaxpayer)))
                    .finalReturnElections(List.of(FinalReturnElections.builder()
                            .elections(PersonalTaxElections.builder()
                                    .build()
                                    .withPeople(Arrays.asList((PersonalTaxElections.Person) null)))
                            .build()))
                    .build();
            assertThat(check(validator, nullGivenPerson)).isEmpty();
        }
    }

    @Nested
    class WindUpElectionsOfTheRequestTests {

        private final WindUpElectionsOfTheRequest.Validator validator = new WindUpElectionsOfTheRequest.Validator();

        @Test
        void nullGuardsPipelineAndHelperMethods() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withWindUpElections(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withFinalReturns(null)))
                    .isEmpty();

            // Pipeline entry with no year/windUpYear (L125)
            var pipelineHolding = Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .pipeline(Holding.Pipeline.builder()
                            .purchaserCorporationId(NEWCO)
                            .distributedOnWindingUp(false)
                            .build()
                            .withPaidUpCapital(null))
                    .build();
            var pipelineEntry = WindUpElections.builder()
                    .corporationId(NEWCO)
                    .corporations(List.of(
                            CorporateTaxElections.builder().id(OPCO).build(),
                            CorporateTaxElections.builder().id(NEWCO).build()))
                    .build();
            var noYearPipeline = SharesAtDeathRequest.builder()
                    .finalReturns(onePersonFinalReturns())
                    .corporations(List.of(simpleCorp(OPCO)))
                    .holdings(List.of(pipelineHolding))
                    .windUpElections(List.of(pipelineEntry))
                    .build();
            assertThat(check(validator, noYearPipeline)).isEmpty();

            // Pipeline entry with year and null paidUpCapital (L140)
            var nullPucPipeline = noYearPipeline.withYear(Y2026);
            assertThat(check(validator, nullPucPipeline)).isEmpty();

            // Pipeline entry where opCo has no windUp -> PipelineRules.group returns empty (L143)
            var emptyGroupPipeline = noYearPipeline
                    .withYear(Y2026)
                    .withCorporations(
                            List.of(CorporateTaxYear.builder().id(OPCO).build()));
            assertThat(check(validator, emptyGroupPipeline)).isEmpty();

            // Direct helper tests: onTheEntry, onTheCorporation, group (cycle, diamond, missing)
            var nonCorpError = ValidationError.of("year", "bad year");
            assertThat(WindUpElectionsOfTheRequest.Validator.onTheEntry(
                            nonCorpError, 0, List.of(OPCO), baseRequest().build()))
                    .isEqualTo(nonCorpError);
            var electionError = ValidationError.of("corporations[0].businessLimitShare", "bad share");
            assertThat(WindUpElectionsOfTheRequest.Validator.onTheEntry(
                            electionError, 1, List.of(OPCO), baseRequest().build()))
                    .isEqualTo(
                            ValidationError.of("windUpElections[1].corporations[0].businessLimitShare", "bad share"));
            var nonElectionError = ValidationError.of("corporations[0].activeBusinessIncome", "bad income");
            assertThat(WindUpElectionsOfTheRequest.Validator.onTheCorporation(
                            nonElectionError, List.of(OPCO), Arrays.asList(null, simpleCorp(SUBCO)), "atDeath."))
                    .isEqualTo(ValidationError.of("atDeath.corporations[0].activeBusinessIncome", "bad income"));
            assertThat(WindUpElectionsOfTheRequest.Validator.onTheCorporation(
                            nonCorpError, List.of(OPCO), List.of(simpleCorp(OPCO)), "atDeath."))
                    .isEqualTo(ValidationError.of("atDeath.year", "bad year"));

            var corpA = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .subsidiaries(List.of(
                                    Subsidiary.builder().corporationId(OPCO).build(),
                                    Subsidiary.builder().corporationId(SUBCO).build(),
                                    Subsidiary.builder().corporationId(EXTCO).build()))
                            .build())
                    .build();
            var corpB = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder()
                            .subsidiaries(List.of(
                                    Subsidiary.builder().corporationId(NEWCO).build(),
                                    Subsidiary.builder().corporationId(HOLDCO).build()))
                            .build())
                    .build();
            var corpC = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .windUp(WindUpYear.builder()
                            .subsidiaries(List.of(
                                    Subsidiary.builder().corporationId(NEWCO).build()))
                            .build())
                    .build();
            var corpD = simpleCorp(NEWCO);
            var grouped = WindUpElectionsOfTheRequest.Validator.group(
                    HOLDCO, Map.of(HOLDCO, corpA, OPCO, corpB, SUBCO, corpC, NEWCO, corpD));
            assertThat(grouped.keySet()).containsExactly(NEWCO, OPCO, SUBCO, HOLDCO);
        }

        @Test
        void alignmentConflictsProvincialMismatchCarryBackAndRefusedFilter() {
            var otherProvince = new ProvincialInstalments() {
                @Override
                public Province province() {
                    return null;
                }

                @Override
                public Optional<InstalmentOption> findInstalmentOption() {
                    return Optional.empty();
                }

                @Override
                public Optional<Money> findEstimatedTax() {
                    return Optional.empty();
                }

                @Override
                public ProvincialInstalments applyTo(ProvincialInstalments existing) {
                    return this;
                }
            };

            var subDist = SubsidiaryPropertyDistributed.builder()
                    .corporationId(SUBCO)
                    .distributionDate(LocalDate.parse("2026-06-01"))
                    .lossesToPrecedingYear(true)
                    .build();
            var sharesDist = WindUpYear.SharesDistributed.builder()
                    .corporationId(EXTCO)
                    .shares(BigDecimal.ONE)
                    .bumpDesignated(Money.of("100"))
                    .build();
            var corp = CorporateTaxYear.builder()
                    .id(OPCO)
                    .provincialInstalments(OntarioInstalments.builder()
                            .instalmentOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                            .build())
                    .claims(Claims.builder()
                            .foreignNonBusinessIncomeTaxDeducted(Money.of("50"))
                            .carryBack(CarryBack.builder()
                                    .capitalLossToFirstYear(Money.of("100"))
                                    .build())
                            .build())
                    .subsidiaryDistributions(List.of(subDist))
                    .windUp(WindUpYear.builder()
                            .cash(Money.of("1000"))
                            .sharesDistributed(List.of(sharesDist))
                            .build())
                    .build();

            // Conflict on provincialInstalments province mismatch, subsidiaryDistributions, sharesDistributed bump,
            // carryBack form conflict,
            // plus before.contains(e) filtering existing foreignTax error while newly introduced error is reported
            var entry = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(CorporateTaxElections.builder()
                            .id(OPCO)
                            .provincialInstalments(otherProvince)
                            .claims(CorporateTaxElections.Claimed.builder()
                                    .carryBack(CorporateTaxElections.CarryBackElections.builder()
                                            .netCapitalLossToFirstYear(Money.of("50"))
                                            .build())
                                    .build())
                            .subsidiaryDistributions(List.of(CorporateTaxElections.SubsidiaryDistribution.builder()
                                    .corporationId(SUBCO)
                                    .lossesToPrecedingYear(false)
                                    .build()))
                            .windUp(CorporateTaxElections.WindUp.builder()
                                    .sharesDistributed(List.of(CorporateTaxElections.Bump.builder()
                                            .corporationId(EXTCO)
                                            .bumpDesignated(Money.of("200"))
                                            .build()))
                                    .build())
                            .build()))
                    .build();

            var errors = check(
                    validator,
                    baseRequest()
                            .corporations(List.of(corp))
                            .windUpElections(List.of(entry))
                            .build());
            assertThat(errors)
                    .extracting(ValidationError::field)
                    .contains(
                            "windUpElections[0].corporations[0].claims.carryBack.netCapitalLossToFirstYear",
                            "windUpElections[0].corporations[0].provincialInstalments",
                            "windUpElections[0].corporations[0].subsidiaryDistributions[0].lossesToPrecedingYear",
                            "windUpElections[0].corporations[0].windUp.sharesDistributed[0].bumpDesignated");

            // Misaligned subsidiaryDistributions, misaligned sharesDistributed, windUp on non-winding-up corp, null
            // claims/lists
            var nonWindingCorp = CorporateTaxYear.builder().id(OPCO).build().withSubsidiaryDistributions(null);
            var misalignedEntry = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(CorporateTaxElections.builder()
                            .id(OPCO)
                            .subsidiaryDistributions(List.of(CorporateTaxElections.SubsidiaryDistribution.builder()
                                    .corporationId(SUBCO)
                                    .build()))
                            .windUp(CorporateTaxElections.WindUp.builder().build())
                            .build()
                            .withClaims(null)))
                    .build();
            assertThat(check(
                            validator,
                            SharesAtDeathRequest.builder()
                                    .finalReturns(onePersonFinalReturns())
                                    .corporations(List.of(nonWindingCorp))
                                    .holdings(List.of(simpleHolding(ALEX, OPCO)))
                                    .windUpElections(List.of(misalignedEntry))
                                    .build()))
                    .extracting(ValidationError::field)
                    .containsExactlyInAnyOrder(
                            "windUpElections[0].corporations[0].subsidiaryDistributions",
                            "windUpElections[0].corporations[0].windUp");

            // Misaligned sharesDistributed & null lists / null elements in lines() and bumps()
            var corpNullDistElem = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder()
                            .cash(Money.of("1000"))
                            .sharesDistributed(List.of(WindUpYear.SharesDistributed.builder()
                                    .shares(BigDecimal.ONE)
                                    .build()))
                            .build())
                    .build()
                    .withSubsidiaryDistributions(List.of(SubsidiaryPropertyDistributed.builder()
                            .distributionDate(LocalDate.parse("2026-06-01"))
                            .build()));
            var entryNullElems = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(CorporateTaxElections.builder()
                            .id(OPCO)
                            .windUp(CorporateTaxElections.WindUp.builder()
                                    .build()
                                    .withSharesDistributed(Arrays.asList((CorporateTaxElections.Bump) null)))
                            .build()
                            .withSubsidiaryDistributions(
                                    Arrays.asList((CorporateTaxElections.SubsidiaryDistribution) null))))
                    .build();
            assertThat(check(
                            validator,
                            SharesAtDeathRequest.builder()
                                    .finalReturns(onePersonFinalReturns())
                                    .corporations(List.of(corpNullDistElem))
                                    .holdings(List.of(simpleHolding(ALEX, OPCO)))
                                    .windUpElections(List.of(entryNullElems))
                                    .build()))
                    .isEmpty();

            var corpNullSharesDist = CorporateTaxYear.builder()
                    .id(OPCO)
                    .windUp(WindUpYear.builder().cash(Money.of("1000")).build().withSharesDistributed(null))
                    .build()
                    .withSubsidiaryDistributions(Arrays.asList((SubsidiaryPropertyDistributed) null));
            var entryMisalignedShares = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(CorporateTaxElections.builder()
                            .id(OPCO)
                            .windUp(CorporateTaxElections.WindUp.builder()
                                    .sharesDistributed(List.of(CorporateTaxElections.Bump.builder()
                                            .corporationId(EXTCO)
                                            .build()))
                                    .build())
                            .build()
                            .withSubsidiaryDistributions(null)))
                    .build();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .corporations(List.of(corpNullSharesDist))
                                    .windUpElections(List.of(entryMisalignedShares))
                                    .build()))
                    .extracting(ValidationError::field)
                    .containsExactly("windUpElections[0].corporations[0].windUp.sharesDistributed");

            // Entry with null sharesDistributed list (L550 bumps entry == null, year omitted so applyTo is skipped)
            var entryNullSharesList = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(CorporateTaxElections.builder()
                            .id(OPCO)
                            .windUp(CorporateTaxElections.WindUp.builder()
                                    .build()
                                    .withSharesDistributed(null))
                            .build()))
                    .build();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .windUpElections(List.of(entryNullSharesList))
                                    .build()
                                    .withYear(null)))
                    .isEmpty();

            // Newly introduced corporate error reported via onTheEntry (L185)
            var entryNewError = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(CorporateTaxElections.builder()
                            .id(OPCO)
                            .claims(CorporateTaxElections.Claimed.builder()
                                    .foreignNonBusinessIncomeTaxDeducted(Money.of("50"))
                                    .build())
                            .windUp(CorporateTaxElections.WindUp.builder().build())
                            .build()))
                    .build();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .windUpElections(List.of(entryNewError))
                                    .build()))
                    .extracting(ValidationError::field)
                    .contains("windUpElections[0].corporations[0].claims.foreignNonBusinessIncomeTaxDeducted");
        }
    }

    @Nested
    class RoutesOfTheWindUpsTests {

        private final RoutesOfTheWindUps.Validator validator = new RoutesOfTheWindUps.Validator();

        @Test
        void nullGuardsAtDeathSubsidiaryRoutesAndOutsideAssociates() {
            assertThat(check(validator, null)).isEmpty();
            assertThat(check(validator, baseRequest().build().withCorporations(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withSubsidiariesWoundUp(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withPrecedingYears(null)))
                    .isEmpty();
            assertThat(check(validator, baseRequest().build().withOutsideAssociates(null)))
                    .isEmpty();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .build()
                                    .withCorporations(
                                            List.of(CorporateTaxYear.builder().build()))))
                    .isEmpty();
            assertThat(check(
                            validator,
                            baseRequest()
                                    .build()
                                    .withWindUpElections(
                                            List.of(WindUpElections.builder().build()))))
                    .isEmpty();

            // atDeath with null precedingYears, null outsideAssociates, null windUpYear, and route-free error
            var atDeathNulls = baseRequest()
                    .atDeath(AtDeath.builder()
                            .corporations(List.of(simpleCorp(OPCO)))
                            .build()
                            .withPrecedingYears(null))
                    .atDeaths(List.of(
                            AtDeath.builder()
                                    .deceasedId(ALEX)
                                    .corporations(List.of(simpleCorp(OPCO)))
                                    .build()
                                    .withOutsideAssociates(null),
                            AtDeath.builder()
                                    .deceasedId(SAM)
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(OPCO)
                                            .outsideAssociates(
                                                    OutsideAssociates.builder().build())
                                            .build()))
                                    .build()))
                    .build();
            assertThat(check(validator, atDeathNulls))
                    .extracting(ValidationError::field)
                    .containsExactly("atDeaths[1].corporations[0].outsideAssociates");

            // Route-written checks: duplicate subsidiary, parent subsidiaryDistributions naming it, shares/issuedShares
            // on subsidiary,
            // outsideAssociates null element, null corpId, duplicate corpId, request corpId, null/unknown group
            var subWindUp = WindUpYear.builder()
                    .cash(Money.of("1000"))
                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                            .id(CLS_A)
                            .issuedShares(BigDecimal.TEN)
                            .build()))
                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                            .corporationId(HOLDCO)
                            .holdings(List.of(WindUpYear.Holding.builder()
                                    .shareClassId(CLS_A)
                                    .shares(BigDecimal.TEN)
                                    .build()))
                            .build()))
                    .build();
            var subCorp = CorporateTaxYear.builder()
                    .id(SUBCO)
                    .associatedGroup("g1")
                    .windUp(subWindUp)
                    .build();
            var parentCorp = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .associatedGroup("g1")
                    .subsidiaryDistributions(List.of(
                            SubsidiaryPropertyDistributed.builder()
                                    .corporationId(EXTCO)
                                    .distributionDate(LocalDate.parse("2026-06-01"))
                                    .build(),
                            SubsidiaryPropertyDistributed.builder()
                                    .corporationId(SUBCO)
                                    .distributionDate(LocalDate.parse("2026-06-01"))
                                    .build()))
                    .windUp(WindUpYear.builder()
                            .cash(Money.of("1000"))
                            .subsidiaries(List.of(Subsidiary.builder()
                                    .corporationId(SUBCO)
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .build()))
                            .build())
                    .build();
            var noWindUpCorp = CorporateTaxYear.builder().id(OPCO).build();

            var req = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(onePersonFinalReturns())
                    .corporations(List.of(noWindUpCorp, subCorp, parentCorp))
                    .holdings(List.of(simpleHolding(ALEX, HOLDCO)))
                    .build()
                    .withSubsidiariesWoundUp(Arrays.asList(
                            null,
                            SubsidiaryWoundUp.builder().build(),
                            SubsidiaryWoundUp.builder().corporationId(SUBCO).build(),
                            SubsidiaryWoundUp.builder().corporationId(SUBCO).build()))
                    .withOutsideAssociates(Arrays.asList(
                            null,
                            OutsideAssociate.builder().build(),
                            OutsideAssociate.builder()
                                    .corporationId(HOLDCO)
                                    .associatedGroup("g1")
                                    .build(),
                            OutsideAssociate.builder()
                                    .corporationId(EXTCO)
                                    .associatedGroup("g1")
                                    .build(),
                            OutsideAssociate.builder()
                                    .corporationId(EXTCO)
                                    .associatedGroup("unknown-group")
                                    .build()));

            assertThat(check(validator, req))
                    .extracting(ValidationError::field)
                    .contains(
                            "corporations[2].windUp.subsidiaries[0].shares",
                            "corporations[2].windUp.subsidiaries[0].issuedShares",
                            "subsidiariesWoundUp[3].corporationId",
                            "corporations[2].subsidiaryDistributions[1]",
                            "outsideAssociates[2].corporationId",
                            "outsideAssociates[4].corporationId",
                            "outsideAssociates[4].associatedGroup");
        }
    }

    @Nested
    class SharesAtDeathCalculatorHelpersTests {

        @Test
        void givesWhatItsReadingsReadAndSubGuards() {
            var base = baseRequest().build();
            assertThat(base.givesWhatItsReadingsRead()).isTrue();

            // givesItsCorporations false branches
            assertThat(base.withCorporations(Arrays.asList((CorporateTaxYear) null))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder().build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .build()
                                    .withLifeInsurance(Arrays.asList((CorporateLifeInsurance) null))))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                            .date(DEATH)
                                            .build()
                                            .withProceeds(null)))
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                            .date(DEATH)
                                            .proceeds(Money.of("100"))
                                            .build()))
                                    .build()))
                            .givesItsCorporations())
                    .isTrue();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder().build().withSubsidiaries(Arrays.asList((Subsidiary)
                                            null)))
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .build()
                                            .withShareClasses(Arrays.asList((WindUpYear.ClassOfShares) null)))
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .build()
                                            .withShareholders(Arrays.asList((WindUpYear.Shareholder) null)))
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                    .corporationId(HOLDCO)
                                                    .build()
                                                    .withHoldings(Arrays.asList((WindUpYear.Holding) null))))
                                            .build())
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                    .corporationId(HOLDCO)
                                                    .holdings(List.of(WindUpYear.Holding.builder()
                                                            .shares(BigDecimal.ONE)
                                                            .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                    .corporationId(HOLDCO)
                                                    .holdings(List.of(WindUpYear.Holding.builder()
                                                            .shareClassId(CLS_A)
                                                            .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .build()
                                            .withOtherShareholders(Arrays.asList((WindUpYear.OtherShareholder) null)))
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(ALEX)
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .build()
                                                    .withHoldings(Arrays.asList((WindUpYear.SharesOfAClass) null))))
                                            .build())
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(ALEX)
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                            .shares(BigDecimal.ONE)
                                                            .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withCorporations(List.of(CorporateTaxYear.builder()
                                    .id(OPCO)
                                    .windUp(WindUpYear.builder()
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(ALEX)
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                            .shareClassId(CLS_A)
                                                            .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withAtDeath(AtDeath.builder()
                                    .corporations(
                                            List.of(CorporateTaxYear.builder().build()))
                                    .build())
                            .givesItsCorporations())
                    .isFalse();
            assertThat(base.withAtDeaths(Arrays.asList((AtDeath) null)).givesItsCorporations())
                    .isFalse();
            assertThat(base.withAtDeaths(List.of(AtDeath.builder()
                                    .corporations(
                                            List.of(CorporateTaxYear.builder().build()))
                                    .build()))
                            .givesItsCorporations())
                    .isFalse();

            // givesItsElections false branches
            assertThat(base.withWindUpElections(Arrays.asList((WindUpElections) null))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withWindUpElections(
                                    List.of(WindUpElections.builder().build()))
                            .givesItsElections())
                    .isFalse();
            assertThat(base.withWindUpElections(List.of(WindUpElections.builder()
                                    .corporationId(OPCO)
                                    .build()
                                    .withCorporations(Arrays.asList((CorporateTaxElections) null))))
                            .givesItsElections())
                    .isFalse();
            assertThat(base.withWindUpElections(List.of(WindUpElections.builder()
                                    .corporationId(OPCO)
                                    .corporations(List.of(
                                            CorporateTaxElections.builder().build()))
                                    .build()))
                            .givesItsElections())
                    .isFalse();
            assertThat(base.withWindUpElections(List.of(WindUpElections.builder()
                                    .corporationId(OPCO)
                                    .corporations(List.of(CorporateTaxElections.builder()
                                            .id(OPCO)
                                            .windUp(CorporateTaxElections.WindUp.builder()
                                                    .build()
                                                    .withSubsidiaries(Arrays.asList((CorporateTaxElections.Bump) null)))
                                            .build()))
                                    .build()))
                            .givesItsElections())
                    .isFalse();

            // givesItsDeaths false branches
            assertThat(base.withFinalReturns(null).givesWhatItsReadingsRead()).isFalse();
            assertThat(base.withFinalReturns(onePersonFinalReturns()
                                    .withPeople(Arrays.asList((PersonalTaxRequest.Taxpayer) null)))
                            .givesItsDeaths())
                    .isFalse();
            assertThat(base.withFinalReturns(onePersonFinalReturns()
                                    .withPeople(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .age(60)
                                            .build())))
                            .givesItsDeaths())
                    .isFalse();
            assertThat(base.withEstates(Arrays.asList((Estate) null)).givesItsDeaths())
                    .isFalse();
            assertThat(base.withEstates(List.of(Estate.builder().build())).givesItsDeaths())
                    .isFalse();

            // holdings, pipeline, precedingYears, lifeInsurancePolicies false branches
            assertThat(base.withHoldings(Arrays.asList((Holding) null)).givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withHoldings(List.of(
                                    Holding.builder().corporationId(OPCO).build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withHoldings(
                                    List.of(Holding.builder().holderId(ALEX).build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withHoldings(List.of(Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .pipeline(Holding.Pipeline.builder()
                                            .distributedOnWindingUp(false)
                                            .build())
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withHoldings(List.of(Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .pipeline(Holding.Pipeline.builder()
                                            .purchaserCorporationId(NEWCO)
                                            .build())
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withPrecedingYears(Arrays.asList((CorporateTaxRequest) null))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withPrecedingYears(
                                    List.of(CorporateTaxRequest.builder().build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withYear(null)
                            .withPrecedingYears(List.of(CorporateTaxRequest.builder()
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(OPCO)
                                            .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                    .date(DEATH)
                                                    .proceeds(Money.of("100"))
                                                    .build()))
                                            .build()))
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isTrue();
            assertThat(base.withPrecedingYears(List.of(CorporateTaxRequest.builder()
                                    .year(Year.of(2025))
                                    .build()
                                    .withCorporations(Arrays.asList((CorporateTaxYear) null))))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withPrecedingYears(List.of(CorporateTaxRequest.builder()
                                    .year(Year.of(2025))
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(OPCO)
                                            .build()
                                            .withLifeInsurance(Arrays.asList((CorporateLifeInsurance) null))))
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withPrecedingYears(List.of(CorporateTaxRequest.builder()
                                    .year(Year.of(2025))
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(OPCO)
                                            .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                    .date(DEATH)
                                                    .build()
                                                    .withProceeds(null)))
                                            .build()))
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withLifeInsurancePolicies(Arrays.asList((LifeInsurancePolicy) null))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .insuredId(ALEX)
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(ALEX)
                                    .build()
                                    .withAtDeaths(Arrays.asList((PolicyAtDeath) null))))
                            .givesWhatItsReadingsRead())
                    .isFalse();
            assertThat(base.withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(ALEX)
                                    .atDeaths(List.of(PolicyAtDeath.builder()
                                            .deceasedId(ALEX)
                                            .build()))
                                    .build()))
                            .givesWhatItsReadingsRead())
                    .isTrue();
        }

        @Test
        void policyRoutesYearsReadClosingsAndShareHelpers() {
            var policyNoInsured =
                    LifeInsurancePolicy.builder().corporationId(OPCO).build();
            var base = baseRequest().build();
            assertThat(base.insuredDiedOn(policyNoInsured)).isEmpty();
            assertThat(base.insuredOfTheRequest(policyNoInsured)).isFalse();

            // broughtByTheDeathOf with proceeds received and insuredDateOfDeath missing vs after death
            var corpWithPolicy = CorporateTaxYear.builder()
                    .id(OPCO)
                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                            .id(POL1)
                            .date(DEATH)
                            .proceeds(Money.of("500"))
                            .build()))
                    .windUp(WindUpYear.builder().cash(Money.of("1000")).build())
                    .build();
            var reqWithPolicy =
                    baseRequest().corporations(List.of(corpWithPolicy)).build();
            var policyNoDate = LifeInsurancePolicy.builder()
                    .corporationId(OPCO)
                    .insuredId(OTHER_PERSON)
                    .lifeInsuranceId(POL1)
                    .build();
            var policyLaterDate = policyNoDate.withInsuredDateOfDeath(DEATH);
            assertThat(reqWithPolicy.broughtByTheDeathOf(policyNoDate, ALEX)).isFalse();
            assertThat(reqWithPolicy.broughtByTheDeathOf(policyLaterDate, ALEX)).isTrue();

            // receiptAsStood with year == null
            assertThat(reqWithPolicy.withYear(null).receipt(policyNoDate, ALEX)).isPresent();

            // routesWritten & listedPayingOut branches
            var corpSubShares = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .subsidiaries(List.of(Subsidiary.builder()
                                    .corporationId(SUBCO)
                                    .shares(BigDecimal.ONE)
                                    .build()))
                            .build())
                    .build();
            assertThat(base.withCorporations(List.of(corpSubShares)).routesWritten())
                    .isFalse();

            var corpSubIssued = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .subsidiaries(List.of(Subsidiary.builder()
                                    .corporationId(SUBCO)
                                    .issuedShares(BigDecimal.TEN)
                                    .build()))
                            .build())
                    .build();
            assertThat(base.withCorporations(List.of(corpSubIssued)).routesWritten())
                    .isFalse();

            var corpSubDistributed = CorporateTaxYear.builder()
                    .id(HOLDCO)
                    .windUp(WindUpYear.builder()
                            .subsidiaries(List.of(Subsidiary.builder()
                                    .corporationId(SUBCO)
                                    .propertyDistributed(true)
                                    .build()))
                            .build())
                    .build();
            assertThat(base.withCorporations(List.of(corpSubDistributed)).routesWritten())
                    .isTrue();

            // yearsRead with null atDeaths entry and null windUpYear; closingsOf with null year
            var withNullAtDeaths = base.withAtDeaths(Arrays.asList(
                    null,
                    AtDeath.builder().corporations(List.of(simpleCorp(OPCO))).build()));
            assertThat(withNullAtDeaths.yearsRead()).isNotEmpty();
            assertThat(base.withYear(null).closingsOf(ALEX)).isEmpty();
            assertThat(base.redeems(OPCO)).isFalse();
            var redeemed = base.withHoldings(List.of(Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .redemption(Redemption.builder()
                            .date(LocalDate.parse("2026-07-01"))
                            .affiliatedImmediatelyAfter(false)
                            .build())
                    .build()));
            assertThat(redeemed.closingsOf(ALEX)).containsExactly(LocalDate.parse("2026-07-01"));

            // Holding helpers: rollsOver, heldInTheWindUpBy, getPayoutShare, getPayoutRatio
            var estateHolding = simpleHolding(ALEX, OPCO);
            assertThat(estateHolding.rollsOver()).isFalse();
            assertThat(estateHolding.heldInTheWindUpBy()).containsExactly(ALEX);
            assertThat(estateHolding.withWindUpHolderIds(List.of(SAM)).heldInTheWindUpBy())
                    .containsExactly(SAM);

            var hShares = Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .shares(BigDecimal.ONE)
                    .issuedShares(BigDecimal.valueOf(4))
                    .build();
            assertThat(hShares.getPayoutShare()).isEqualByComparingTo(Rate.of("0.25"));
            assertThat(hShares.getPayoutRatio()).isEqualTo(Ratio.of(BigDecimal.ONE, BigDecimal.valueOf(4)));
            var hOnlyShares = hShares.withIssuedShares(null);
            assertThat(hOnlyShares.getPayoutShare()).isEqualByComparingTo(Rate.ONE);
            assertThat(hOnlyShares.getPayoutRatio()).isEqualTo(Ratio.ONE);
            var hOnlyIssued = estateHolding.withIssuedShares(BigDecimal.TEN);
            assertThat(hOnlyIssued.getPayoutShare()).isEqualByComparingTo(Rate.ONE);
            assertThat(hOnlyIssued.getPayoutRatio()).isEqualTo(Ratio.ONE);
            var hRate = estateHolding.withPayoutShare(Rate.of("0.5"));
            assertThat(hRate.getPayoutShare()).isEqualByComparingTo(Rate.of("0.5"));
            assertThat(hRate.getPayoutRatio()).isEqualTo(Ratio.of(Rate.of("0.5")));

            // OtherHolding helpers: heldInTheWindUpBy, getPayoutShare, getPayoutRatio
            var oHolderId = OtherHolding.builder()
                    .corporationId(OPCO)
                    .holderId(ALEX)
                    .shares(BigDecimal.ONE)
                    .issuedShares(BigDecimal.valueOf(2))
                    .build();
            assertThat(oHolderId.heldInTheWindUpBy()).contains(ALEX);
            assertThat(oHolderId.getPayoutShare()).isEqualByComparingTo(Rate.of("0.5"));
            assertThat(oHolderId.getPayoutRatio()).isEqualTo(Ratio.of(BigDecimal.ONE, BigDecimal.valueOf(2)));
            var oCorpId = OtherHolding.builder()
                    .corporationId(OPCO)
                    .holderCorporationId(HOLDCO)
                    .shares(BigDecimal.ONE)
                    .payoutShare(Rate.of("0.25"))
                    .build();
            assertThat(oCorpId.heldInTheWindUpBy()).contains(HOLDCO);
            assertThat(oCorpId.getPayoutShare()).isEqualByComparingTo(Rate.of("0.25"));
            assertThat(oCorpId.getPayoutRatio()).isEqualTo(Ratio.of(Rate.of("0.25")));
            var oRateOnly = OtherHolding.builder()
                    .corporationId(OPCO)
                    .payoutShare(Rate.of("0.75"))
                    .build();
            assertThat(oRateOnly.heldInTheWindUpBy()).isEmpty();
            assertThat(oRateOnly.getPayoutShare()).isEqualByComparingTo(Rate.of("0.75"));
            assertThat(oRateOnly.getPayoutRatio()).isEqualTo(Ratio.of(Rate.of("0.75")));

            // FixedClaimShare helpers: getShare, getShareRatio
            var fShares = FixedClaimShare.builder()
                    .claimId("c1")
                    .shares(BigDecimal.ONE)
                    .issuedShares(BigDecimal.valueOf(4))
                    .build();
            assertThat(fShares.getShare()).isEqualByComparingTo(Rate.of("0.25"));
            assertThat(fShares.getShareRatio()).isEqualTo(Ratio.of(BigDecimal.ONE, BigDecimal.valueOf(4)));
            var fHalf = fShares.withIssuedShares(null).withShare(Rate.of("0.5"));
            assertThat(fHalf.getShare()).isEqualByComparingTo(Rate.of("0.5"));
            assertThat(fHalf.getShareRatio()).isEqualTo(Ratio.of(Rate.of("0.5")));
            var fRate = FixedClaimShare.builder()
                    .claimId("c1")
                    .share(Rate.of("0.2"))
                    .build();
            assertThat(fRate.getShare()).isEqualByComparingTo(Rate.of("0.2"));
            assertThat(fRate.getShareRatio()).isEqualTo(Ratio.of(Rate.of("0.2")));

            // Distributions.find, get, with
            var dist = Distribution.builder()
                    .paidUpCapital(Money.of("10"))
                    .capital(Money.of("20"))
                    .eligible(Money.of("30"))
                    .nonEligible(Money.of("40"))
                    .build();
            var ds = Distributions.builder()
                    .build()
                    .with(Payout.WIND_UP, dist)
                    .with(Payout.FIFTY_PERCENT_SOLUTION, dist)
                    .with(Payout.PIPELINE, dist);
            assertThat(ds.find(Payout.WIND_UP)).contains(dist);
            assertThat(ds.find(Payout.FIFTY_PERCENT_SOLUTION)).contains(dist);
            assertThat(ds.find(Payout.PIPELINE)).contains(dist);
            assertThat(ds.get(Payout.PIPELINE)).isEqualTo(dist);
        }
    }

    @Nested
    class CapitalDividendsChosenTests {

        private static WindUpPaidOut paidOut(Money funds, Money puc, Money cap, Money elig, Money nonElig) {
            return WindUpPaidOut.builder()
                    .capitalGain(Money.ZERO)
                    .fundsDistributed(funds)
                    .paidUpCapitalReturned(puc)
                    .capitalDividend(cap)
                    .eligibleDividend(elig)
                    .nonEligibleDividend(nonElig)
                    .dividendRefund(Money.ZERO)
                    .build();
        }

        private static CorporateTax corpTaxWith(WindUpPaidOut windUp) {
            return BASE_CORP_TAX.toBuilder().windUp(windUp).build();
        }

        private static SharesAtDeath.Outcome syntheticOutcome(Money toHeirs, Money taxOnShares, Money excess) {
            return SharesAtDeath.Outcome.builder()
                    .finalReturn(BASE_PERSONAL.people().get(ALEX).tax())
                    .estate(BASE_ESTATE)
                    .estateDisposition(WindUpDisposition.builder()
                            .proceedsOfDisposition(Money.ZERO)
                            .adjustedCostBase(excess)
                            .stopLossReduction(Money.ZERO)
                            .capitalGain(excess.negate())
                            .build())
                    .capitalDividend(Money.ZERO)
                    .capitalLossesTransferred(Money.ZERO)
                    .capitalGain(Money.of("1000"))
                    .estateTax(Money.ZERO)
                    .taxOnShares(taxOnShares)
                    .toHeirs(toHeirs)
                    .dividendRefundForgone(Money.ZERO)
                    .partIII1Tax(Money.ZERO)
                    .finalReturnElections(PersonalTaxElections.builder().build())
                    .build();
        }

        private static Held heldFor(
                Holding holding,
                CorporateTax wholeTax,
                Map<CorporationId, CorporateTax> limitedGroup,
                WindUpPaidOut paid) {
            var part = ClassPart.builder()
                    .value(Money.of("1000"))
                    .gain(Money.of("1000"))
                    .dividends(paid)
                    .capitalReceivedByTheEstate(Money.ZERO)
                    .taxableReceivedByTheEstate(Money.ZERO)
                    .build();
            return Held.builder()
                    .corporationId(holding.getCorporationId())
                    .value(Money.of("1000"))
                    .adjustedCostBase(Money.ZERO)
                    .gain(Money.of("1000"))
                    .windUp(wholeTax.getWindUp())
                    .limitedWindUp(paid)
                    .windUpClasses(List.of(part))
                    .limitedClasses(List.of(part))
                    .wholeTax(wholeTax)
                    .limitedGroup(limitedGroup)
                    .residual(wholeTax.getWindUp().fundsDistributed())
                    .limitedResidual(paid.fundsDistributed())
                    .residualShare(holding.getPayoutRatio())
                    .windUpGiven(false)
                    .limitedGiven(false)
                    .affiliated(false)
                    .build();
        }

        private static CorporateTaxCalculator stubCorpCalc(
                Function<Money, Map<CorporationId, CorporateTax>> responder) {
            return new CorporateTaxCalculator() {
                @Override
                public OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(
                        CorporateTaxRequest request) {
                    Money limit = request.getCorporations()
                            .getLast()
                            .getWindUp()
                            .findCapitalDividendElected()
                            .orElse(Money.ZERO);
                    var response = CorporateTaxResponse.builder()
                            .engine(Engine.of("test", TablesUsed.NONE))
                            .year(Y2026)
                            .corporations(responder.apply(limit))
                            .build();
                    return OptimizingCalculator.Optimized.<CorporateTaxRequest, CorporateTaxResponse>builder()
                            .request(Elected.of(request, List.of()))
                            .result(response)
                            .elections(List.of())
                            .build();
                }

                @Override
                public CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried) {
                    return optimized(request).result();
                }

                @Override
                public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
                    return optimized(request.request()).result();
                }

                @Override
                public TablesUsed tablesUsed(Year year) {
                    return TablesUsed.NONE;
                }
            };
        }

        private static CapitalDividendsChosen.Work stubWork(
                Function<List<Held>, SharesAtDeath.Outcome> outcomeFn,
                Function<List<Held>, CapitalDividendsChosen.WholeCarriedBack> wholeFn,
                Function<Held, List<Money>> stopLossFn,
                Function<WindUpPaidOut, WindUpPaidOut> paidTransform) {
            return new CapitalDividendsChosen.Work() {
                @Override
                public Held held(
                        Holding holding,
                        Money value,
                        CorporateTax wholeTax,
                        Map<CorporationId, CorporateTax> limitedGroup,
                        @Nullable PipelineHeld pipeline) {
                    var corpWindUp =
                            limitedGroup.get(holding.getCorporationId()).getWindUp();
                    return heldFor(holding, wholeTax, limitedGroup, paidTransform.apply(corpWindUp));
                }

                @Override
                public Money mostCarriedBack(List<Held> held, int searched) {
                    return Money.of("100");
                }

                @Override
                public CapitalDividendsChosen.WholeCarriedBack wholeCarriedBack(
                        Way way,
                        PersonId person,
                        List<Held> held,
                        Province province,
                        PersonalTaxResponse withoutShares) {
                    return wholeFn.apply(held);
                }

                @Override
                public List<Money> stopLossReductions(Held held) {
                    return stopLossFn.apply(held);
                }

                @Override
                public SharesAtDeath.Outcome outcome(
                        Way way,
                        PersonId person,
                        List<Held> held,
                        Province province,
                        PersonalTaxResponse withoutShares) {
                    return outcomeFn.apply(held);
                }

                @Override
                public WorkingMoney filingNoise() {
                    return DefaultSharesAtDeathCalculator.finalReturnNoise(
                            PersonalTaxEngineTestUtils.calculator(), Province.DEFAULT);
                }

                @Override
                public WorkingMoney baseReturnNoise(PersonId person, Province province) {
                    return DefaultSharesAtDeathCalculator.finalReturnNoise(
                                    PersonalTaxEngineTestUtils.calculator(), province)
                            .plus(DefaultSharesAtDeathCalculator.estateDividendsNoise(
                                    EstateIncomeTaxTestUtils.CALCULATOR, province));
                }
            };
        }

        private static CapitalDividendsChosen chosenFor(
                SharesAtDeathRequest request,
                CorporateTaxCalculator corpCalc,
                @Nullable CapitalDividendSearcher searcher,
                @Nullable LossCarriedBackSearcher lcbSearcher,
                int limit,
                boolean derivedChecked,
                CapitalDividendsChosen.Work work) {
            var context = RunContext.builder()
                    .request(request)
                    .asking(new Asking())
                    .choosing(true)
                    .holdings(Map.of(ALEX, request.getHoldings()))
                    .build();
            var windUps = new WindUpFiler(context, List.of(), Y2026, corpCalc, (h, e) -> {
                throw new UnsupportedOperationException();
            });
            var estateReturns = new EstateReturns(
                    context, EstateIncomeTaxTestUtils.CALCULATOR, InflationIndex.of(Y2026, Rate.ZERO));
            var finalReturnsFiler = new FinalReturnsFiler(context, List.of(), PersonalTaxEngineTestUtils.calculator());
            var lcb = new LossCarriedBackChosen(context, finalReturnsFiler, estateReturns, lcbSearcher);
            return new CapitalDividendsChosen(
                    context, windUps, estateReturns, lcb, searcher, limit, derivedChecked, work);
        }

        private static CapitalDividendsChosen.Work constantWork(Money toHeirs, Money taxOnShares) {
            return stubWork(
                    h -> syntheticOutcome(toHeirs, taxOnShares, Money.of("100")),
                    h -> CapitalDividendsChosen.WholeCarriedBack.builder()
                            .toHeirs(toHeirs)
                            .excess(Money.of("100"))
                            .finalReturnsTax(Money.of("5000"))
                            .payout(Money.of("1000"))
                            .raiseBound(WorkingMoney.ZERO)
                            .build(),
                    h -> List.of(Money.ZERO),
                    Function.identity());
        }

        @Test
        void shortcutsZeroFundsZeroShareAndNullSearcher() {
            var zeroFundsWithCap = paidOut(Money.ZERO, Money.ZERO, Money.of("100"), Money.ZERO, Money.ZERO);
            var normalWhole = paidOut(Money.of("1000"), Money.ZERO, Money.of("100"), Money.ZERO, Money.of("900"));
            var corpCalc = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(paidOut(
                            Money.of("1000"),
                            Money.ZERO,
                            limit,
                            Money.ZERO,
                            Money.of("1000").minus(limit)))));

            // L148: elected present with fundsDistributed == 0; L161: all > 0 with fundsDistributed == 0
            var hElectedZero = Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .fiftyPercentSolutionCapitalDividend(Money.of("50"))
                    .build();
            var hAllZero = simpleHolding(ALEX, OPCO);
            var hGivenZeroShare = Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .payoutShare(Rate.ZERO)
                    .distributions(Distributions.builder()
                            .fiftyPercentSolution(Distribution.builder()
                                    .paidUpCapital(Money.ZERO)
                                    .capital(Money.of("40"))
                                    .eligible(Money.ZERO)
                                    .nonEligible(Money.ZERO)
                                    .build())
                            .build())
                    .build();

            var req = baseRequest()
                    .holdings(List.of(hElectedZero, hAllZero, hGivenZeroShare))
                    .build();
            var wholeZeroTax = corpTaxWith(zeroFundsWithCap);
            var wholeNormalTax = corpTaxWith(normalWhole);
            var heldList = List.of(
                    heldFor(hElectedZero, wholeZeroTax, Map.of(OPCO, wholeZeroTax), zeroFundsWithCap),
                    heldFor(hAllZero, wholeZeroTax, Map.of(OPCO, wholeZeroTax), zeroFundsWithCap),
                    heldFor(hGivenZeroShare, wholeNormalTax, Map.of(OPCO, wholeNormalTax), normalWhole));

            var chosen =
                    chosenFor(req, corpCalc, null, null, 100, false, constantWork(Money.of("900"), Money.of("100")));
            var result = chosen.withBestCapitalDividends(ALEX, heldList, BASE_PERSONAL);
            assertThat(result).hasSize(3);
            assertThat(result.get(2).limitedWhole().capitalDividend()).isEqualByComparingTo(Money.of("100"));

            // L187: searcher == null throws on pure path
            var pureReq = baseRequest().build();
            var pureHeld = List.of(
                    heldFor(simpleHolding(ALEX, OPCO), wholeNormalTax, Map.of(OPCO, wholeNormalTax), normalWhole));
            var pureChosen = chosenFor(
                    pureReq, corpCalc, null, null, 100, false, constantWork(Money.of("900"), Money.of("100")));
            assertThatThrownBy(() -> pureChosen.withBestCapitalDividends(ALEX, pureHeld, BASE_PERSONAL))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("50% solution capital dividend not given on pure path");
        }

        @Test
        void boundedSearchHeirsBoundsRaiseBranchesAndFallback() {
            var whole = paidOut(Money.of("1000"), Money.ZERO, Money.of("100"), Money.ZERO, Money.of("900"));
            var wholeTax = corpTaxWith(whole);
            var corpCalc = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(paidOut(
                            Money.of("1000"),
                            Money.ZERO,
                            limit,
                            Money.ZERO,
                            Money.of("1000").minus(limit)))));

            var baseTaxpayer = PersonalTaxRequest.Taxpayer.builder()
                    .id(ALEX)
                    .age(60)
                    .dateOfDeath(DEATH)
                    .otherIncome(Money.of("50000"))
                    .estateGifts(Money.of("1000"))
                    .build();
            var reqRaises = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .people(List.of(baseTaxpayer))
                            .build())
                    .corporations(List.of(simpleCorp(OPCO)))
                    .holdings(List.of(simpleHolding(ALEX, OPCO)))
                    .estates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of("1000"))
                            .build()))
                    .build();
            var withoutSharesRaises = PersonalTaxEngineTestUtils.calculator().calculate(reqRaises.getFinalReturns());
            LossCarriedBackSearcher lcbSearcher = (excess, shape, fn) -> Solved.<Money>builder()
                    .value(excess)
                    .convergence(Convergence.NONE)
                    .build();
            CapitalDividendSearcher simpleSearcher = (h, noise, high, ceiling, lim, eval) -> {
                var unusedZero = eval.apply(Money.ZERO);
                var unusedHigh = eval.apply(high);
                return CapitalDividendFound.builder()
                        .value(Money.ZERO)
                        .convergence(Convergence.NONE)
                        .build();
            };

            // 1) raises == true, useRaisedFloor == false (raiseBound == 0), settles (L246, L247, L272, L480, L485,
            // L509)
            Money raisesBaseTax = withoutSharesRaises.totalTax();
            var workUnraised = stubWork(
                    h -> syntheticOutcome(Money.of("900"), Money.of("100"), Money.of("100")),
                    h -> CapitalDividendsChosen.WholeCarriedBack.builder()
                            .toHeirs(Money.of("900"))
                            .excess(Money.of("100"))
                            .finalReturnsTax(raisesBaseTax)
                            .payout(Money.of("1000"))
                            .raiseBound(WorkingMoney.ZERO)
                            .build(),
                    h -> List.of(Money.of("10")), // L410: positive at nil!
                    Function.identity());
            var held = List.of(heldFor(simpleHolding(ALEX, OPCO), wholeTax, Map.of(OPCO, wholeTax), whole));
            var c1 = chosenFor(reqRaises, corpCalc, simpleSearcher, lcbSearcher, 500, false, workUnraised);
            assertThat(c1.withBestCapitalDividends(ALEX, held, withoutSharesRaises))
                    .hasSize(1);

            // 2) raises == true, useRaisedFloor == true (raiseBound > margin), settles
            var workRaised = stubWork(
                    h -> syntheticOutcome(Money.of("900"), Money.of("100"), Money.of("100")),
                    h -> CapitalDividendsChosen.WholeCarriedBack.builder()
                            .toHeirs(Money.of("900"))
                            .excess(Money.of("100"))
                            .finalReturnsTax(raisesBaseTax)
                            .payout(Money.of("1000"))
                            .raiseBound(WorkingMoney.of(new BigDecimal("50")))
                            .build(),
                    h -> List.of(Money.ZERO),
                    Function.identity());
            var c2 = chosenFor(reqRaises, corpCalc, simpleSearcher, lcbSearcher, 500, false, workRaised);
            assertThat(c2.withBestCapitalDividends(ALEX, held, withoutSharesRaises))
                    .hasSize(1);

            // 3) raises == true, bounded search stops short (limit = 1) -> falls back to searched (L272 false)
            var c3 = chosenFor(reqRaises, corpCalc, simpleSearcher, lcbSearcher, 1, false, workUnraised);
            assertThat(c3.withBestCapitalDividends(ALEX, held, withoutSharesRaises))
                    .hasSize(1);

            // 4) raises == false (household donations, no estate donations), exercises HeirsBounds with raises == false
            var reqNoRaise = SharesAtDeathRequest.builder()
                    .year(Y2026)
                    .finalReturns(PersonalTaxRequest.builder()
                            .year(Y2026)
                            .donations(Money.of("1000"))
                            .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                    .id(ALEX)
                                    .age(60)
                                    .dateOfDeath(DEATH)
                                    .otherIncome(Money.of("50000"))
                                    .build()))
                            .build())
                    .corporations(List.of(simpleCorp(OPCO)))
                    .holdings(List.of(simpleHolding(ALEX, OPCO)))
                    .build();
            var withoutNoRaise = PersonalTaxEngineTestUtils.calculator().calculate(reqNoRaise.getFinalReturns());
            var workNoRaise = stubWork(
                    h -> syntheticOutcome(Money.of("900"), Money.of("100"), Money.of("100")),
                    h -> CapitalDividendsChosen.WholeCarriedBack.builder()
                            .toHeirs(Money.of("900"))
                            .excess(Money.of("100"))
                            .finalReturnsTax(withoutNoRaise.totalTax())
                            .payout(Money.of("1000"))
                            .raiseBound(WorkingMoney.ZERO)
                            .build(),
                    h -> List.of(Money.ZERO),
                    Function.identity());
            var c4 = chosenFor(reqNoRaise, corpCalc, simpleSearcher, lcbSearcher, 500, false, workNoRaise);
            assertThat(c4.withBestCapitalDividends(ALEX, held, withoutNoRaise)).hasSize(1);
        }

        @Test
        void searchedAtTheBestUnreachableCeilingsAndZeroHoldingDividendLevel() {
            var whole = paidOut(Money.of("1000"), Money.ZERO, Money.of("100"), Money.ZERO, Money.of("900"));
            var wholeTax = corpTaxWith(whole);
            var corpCalc = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(paidOut(
                            Money.of("1000"),
                            Money.ZERO,
                            limit,
                            Money.ZERO,
                            Money.of("1000").minus(limit)))));
            var held = List.of(heldFor(simpleHolding(ALEX, OPCO), wholeTax, Map.of(OPCO, wholeTax), whole));

            CapitalDividendSearcher okSearcher = (h, noise, high, ceiling, lim, eval) -> {
                var unusedZero = eval.apply(Money.ZERO);
                var unusedHigh = eval.apply(high);
                return CapitalDividendFound.builder()
                        .value(Money.ZERO)
                        .convergence(Convergence.NONE)
                        .build();
            };

            // L314 + L316 true: taxOnShares == 0, toHeirs = 500 < ceiling (1000), skips first search -> runs second
            // search
            var unreachableWork = stubWork(
                    h -> syntheticOutcome(Money.of("500"), Money.ZERO, Money.of("100")),
                    h -> CapitalDividendsChosen.WholeCarriedBack.builder()
                            .toHeirs(Money.of("500"))
                            .excess(Money.of("100"))
                            .finalReturnsTax(Money.ZERO)
                            .payout(Money.of("1000"))
                            .raiseBound(WorkingMoney.ZERO)
                            .build(),
                    h -> List.of(Money.ZERO),
                    // L644: zero dividend on holding paid
                    w -> paidOut(w.fundsDistributed(), w.fundsDistributed(), Money.ZERO, Money.ZERO, Money.ZERO));
            var cUnreachable =
                    chosenFor(baseRequest().build(), corpCalc, okSearcher, null, 100, false, unreachableWork);
            assertThat(cUnreachable.withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // L316 false: taxOnShares == 0, toHeirs = 1000 == ceiling
            var cAtCeiling = chosenFor(
                    baseRequest().build(),
                    corpCalc,
                    okSearcher,
                    null,
                    100,
                    false,
                    constantWork(Money.of("1000"), Money.ZERO));
            assertThat(cAtCeiling.withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // L592: request finalReturns.precedingYears non-empty -> ceiling == null
            var reqWithPreceding = baseRequest()
                    .finalReturns(onePersonFinalReturns().toBuilder()
                            .precedingYears(List.of(PersonalTaxRequest.builder()
                                    .year(Year.of(2025))
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .id(ALEX)
                                            .age(59)
                                            .build()))
                                    .build()))
                            .build())
                    .build();
            var cReqPrec = chosenFor(
                    reqWithPreceding,
                    corpCalc,
                    okSearcher,
                    null,
                    100,
                    false,
                    constantWork(Money.of("900"), Money.of("100")));
            assertThat(cReqPrec.withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // L593 & L329 (ceiling == null with missed > 0): withoutShares.precedingYears non-empty
            var withoutWithPreceding = BASE_PERSONAL.toBuilder()
                    .precedingYears(List.of(PersonalTaxResponse.ReassessedYear.builder()
                            .year(Year.of(2025))
                            .people(Map.of())
                            .build()))
                    .build();
            CapitalDividendSearcher missedSearcher = (h, noise, high, ceiling, lim, eval) -> {
                var unusedZero = eval.apply(Money.ZERO);
                return CapitalDividendFound.builder()
                        .value(Money.ZERO)
                        .convergence(Convergence.builder()
                                .measure(Convergence.Measure.UNEXPLORED)
                                .steps(1)
                                .limit(1)
                                .missed(Money.of("10"))
                                .build())
                        .build();
            };
            var cWithoutPrec = chosenFor(
                    baseRequest().build(),
                    corpCalc,
                    missedSearcher,
                    null,
                    100,
                    false,
                    constantWork(Money.of("900"), Money.of("100")));
            assertThat(cWithoutPrec.withBestCapitalDividends(ALEX, held, withoutWithPreceding))
                    .hasSize(1);
        }

        @Test
        void limitedToWithinDerivedCheckAndSameToothRejectionBranches() {
            var whole = paidOut(Money.of("1000"), Money.ZERO, Money.of("100"), Money.ZERO, Money.of("900"));
            var wholeTax = corpTaxWith(whole);
            var held = List.of(heldFor(simpleHolding(ALEX, OPCO), wholeTax, Map.of(OPCO, wholeTax), whole));
            var work = constantWork(Money.of("900"), Money.of("100"));

            CapitalDividendSearcher midSearcher = (h, noise, high, ceiling, lim, eval) -> {
                var unusedZero = eval.apply(Money.ZERO);
                var unusedHigh = eval.apply(high);
                var unusedMid = eval.apply(Money.of("50"));
                return CapitalDividendFound.builder()
                        .value(Money.ZERO)
                        .convergence(Convergence.NONE)
                        .build();
            };

            // L688 + L690 false: derivedWindUpsChecked == true and filed matches derived
            var exactCalc = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(paidOut(
                            Money.of("1000"),
                            Money.ZERO,
                            limit,
                            Money.ZERO,
                            Money.of("1000").minus(limit)))));
            var cMatch = chosenFor(baseRequest().build(), exactCalc, midSearcher, null, 100, true, work);
            assertThat(cMatch.withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // L690 true: derivedWindUpsChecked == true and filed at 50 mismatches derived -> throws
            // IllegalStateException
            var mismatchCalc = stubCorpCalc(limit -> {
                Money nonElig = limit.equals(Money.of("50"))
                        ? Money.of("940")
                        : Money.of("1000").minus(limit);
                return Map.of(OPCO, corpTaxWith(paidOut(Money.of("1000"), Money.ZERO, limit, Money.ZERO, nonElig)));
            });
            var cMismatch = chosenFor(baseRequest().build(), mismatchCalc, midSearcher, null, 100, true, work);
            assertThatThrownBy(() -> cMismatch.withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("line 100");

            // sameTooth L710 branch 1: shareholders non-empty
            var sh = WindUpPaidOut.Shareholder.builder()
                    .corporationId(HOLDCO)
                    .paidUpCapitalReturned(Money.ZERO)
                    .capitalDividend(Money.ZERO)
                    .eligibleDividend(Money.ZERO)
                    .nonEligibleDividend(Money.ZERO)
                    .sharesGainOrLoss(Money.ZERO)
                    .build();
            var calcShareholders = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(
                            paidOut(
                                            Money.of("1000"),
                                            Money.ZERO,
                                            limit,
                                            Money.ZERO,
                                            Money.of("1000").minus(limit))
                                    .toBuilder()
                                    .shareholders(List.of(sh))
                                    .build())));
            assertThat(chosenFor(baseRequest().build(), calcShareholders, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L710 branch 2: parentId != null
            var calcParent = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(
                            paidOut(
                                            Money.of("1000"),
                                            Money.ZERO,
                                            limit,
                                            Money.ZERO,
                                            Money.of("1000").minus(limit))
                                    .toBuilder()
                                    .parentId(HOLDCO)
                                    .build())));
            assertThat(chosenFor(baseRequest().build(), calcParent, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L710 branch 3: transferredToParent != null
            var transferred = WindUpPaidOut.TransferredToParent.builder()
                    .eligibleRdtoh(Money.ZERO)
                    .nonEligibleRdtoh(Money.ZERO)
                    .capitalGains(Money.ZERO)
                    .capitalDividendsReceived(Money.ZERO)
                    .lifeInsurance(Money.ZERO)
                    .capitalDividendsPayable(Money.ZERO)
                    .gripAddition(Money.ZERO)
                    .capitalLosses(Money.ZERO)
                    .build();
            var calcTransferred = stubCorpCalc(limit -> Map.of(
                    OPCO,
                    corpTaxWith(
                            paidOut(
                                            Money.of("1000"),
                                            Money.ZERO,
                                            limit,
                                            Money.ZERO,
                                            Money.of("1000").minus(limit))
                                    .toBuilder()
                                    .transferredToParent(transferred)
                                    .build())));
            assertThat(chosenFor(baseRequest().build(), calcTransferred, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L713 branch 1: a.capitalDividend != below.getKey
            var calcCapA = stubCorpCalc(limit -> {
                Money cap = limit.isZero() ? Money.of("1") : limit;
                return Map.of(
                        OPCO,
                        corpTaxWith(paidOut(
                                Money.of("1000"),
                                Money.ZERO,
                                cap,
                                Money.ZERO,
                                Money.of("1000").minus(cap))));
            });
            assertThat(chosenFor(baseRequest().build(), calcCapA, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L713 branch 2: b.capitalDividend != above.getKey
            var calcCapB = stubCorpCalc(limit -> {
                Money cap = limit.equals(Money.of("100")) ? Money.of("90") : limit;
                return Map.of(
                        OPCO,
                        corpTaxWith(paidOut(
                                Money.of("1000"),
                                Money.ZERO,
                                cap,
                                Money.ZERO,
                                Money.of("1000").minus(cap))));
            });
            assertThat(chosenFor(baseRequest().build(), calcCapB, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L718: nonEligibleDividend != funds - puc - elig - cap
            var calcNonEligMismatch = stubCorpCalc(limit -> Map.of(
                    OPCO, corpTaxWith(paidOut(Money.of("1000"), Money.ZERO, limit, Money.ZERO, Money.of("500")))));
            assertThat(chosenFor(baseRequest().build(), calcNonEligMismatch, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L730: other corporation in group differs between below and above
            var calcOtherDiff = stubCorpCalc(limit -> {
                var map = new LinkedHashMap<CorporationId, CorporateTax>();
                map.put(
                        OPCO,
                        corpTaxWith(paidOut(
                                Money.of("1000"),
                                Money.ZERO,
                                limit,
                                Money.ZERO,
                                Money.of("1000").minus(limit))));
                map.put(
                        SUBCO,
                        corpTaxWith(
                                paidOut(Money.of("500").plus(limit), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)));
                return map;
            });
            assertThat(chosenFor(baseRequest().build(), calcOtherDiff, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);

            // sameTooth L734: above has extra corporation (different map sizes)
            var calcSizeDiff = stubCorpCalc(limit -> {
                var map = new LinkedHashMap<CorporationId, CorporateTax>();
                map.put(
                        OPCO,
                        corpTaxWith(paidOut(
                                Money.of("1000"),
                                Money.ZERO,
                                limit,
                                Money.ZERO,
                                Money.of("1000").minus(limit))));
                if (limit.equals(Money.of("100"))) {
                    map.put(SUBCO, wholeTax);
                }
                return map;
            });
            assertThat(chosenFor(baseRequest().build(), calcSizeDiff, midSearcher, null, 100, false, work)
                            .withBestCapitalDividends(ALEX, held, BASE_PERSONAL))
                    .hasSize(1);
        }
    }

    @Nested
    class EndToEndRefusalsPart2 {

        private void assertRefused(SharesAtDeathRequest request, ValidationError... expected) {
            assertThatThrownBy(() -> SharesAtDeathTestUtils.calculate(request))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
        }

        @Test
        void refusesPolicyFiguresForAnotherDeath() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-02-01"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .supportsSpouse(true)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-10-01"))
                                                    .id(PersonId.of("p2"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .supportsSpouse(true)
                                                    .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesAdjustedCostBase(Money.of(50))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("p2"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesAdjustedCostBase(Money.of(50))
                                            .build()))
                            .atDeaths(List.of(AtDeath.builder()
                                    .deceasedId(PersonId.of("p1"))
                                    .windUpYear(Year.of(2026))
                                    .corporations(List.of(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(80000))
                                                            .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                                    .id(ShareClassId.of("common"))
                                                                    .paidUpCapital(Money.of(100))
                                                                    .build()))
                                                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                                    .corporationId(CorporationId.of("holdco"))
                                                                    .holdings(List.of(WindUpYear.Holding.builder()
                                                                            .shareClassId(ShareClassId.of("common"))
                                                                            .shares(new BigDecimal("100"))
                                                                            .adjustedCostBase(Money.of(100))
                                                                            .build()))
                                                                    .build()))
                                                            .build())
                                                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                            .id(PolicyId.of("policy-on-alex"))
                                                            .date(LocalDate.parse("2026-02-01"))
                                                            .proceeds(Money.of(50000))
                                                            .adjustedCostBasis(Money.of(5000))
                                                            .build()))
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(60000))
                                                            .paidUpCapital(Money.of(100))
                                                            .subsidiaries(List.of(Subsidiary.builder()
                                                                    .corporationId(CorporationId.of("opco"))
                                                                    .build()))
                                                            .build())
                                                    .build()))
                                    .build()))
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .insuredId(PersonId.of("p1"))
                                    .cashSurrenderValue(Money.of(5000))
                                    .adjustedCostBasis(Money.of(5000))
                                    .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                    .atDeaths(List.of(PolicyAtDeath.builder()
                                            .deceasedId(PersonId.of("p2"))
                                            .adjustedCostBasis(Money.of(5000))
                                            .fairMarketValue(Money.of(5000))
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "lifeInsurancePolicies[0].atDeaths[0].deceasedId",
                            "must be a deceased of the holdings whose value immediately before their death reads the policy's corporation: no other value takes its figures"));
        }

        @Test
        void refusesPolicyOfACorporationNoValueReads() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-02-01"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .supportsSpouse(true)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-10-01"))
                                                    .id(PersonId.of("p2"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .supportsSpouse(true)
                                                    .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p2"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("1"))
                                    .sharesAdjustedCostBase(Money.of(50))
                                    .build()))
                            .atDeaths(List.of(AtDeath.builder()
                                    .deceasedId(PersonId.of("p1"))
                                    .windUpYear(Year.of(2026))
                                    .corporations(List.of(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(80000))
                                                            .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                                    .id(ShareClassId.of("common"))
                                                                    .paidUpCapital(Money.of(100))
                                                                    .build()))
                                                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                                    .corporationId(CorporationId.of("holdco"))
                                                                    .holdings(List.of(WindUpYear.Holding.builder()
                                                                            .shareClassId(ShareClassId.of("common"))
                                                                            .shares(new BigDecimal("100"))
                                                                            .adjustedCostBase(Money.of(100))
                                                                            .build()))
                                                                    .build()))
                                                            .build())
                                                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                            .id(PolicyId.of("policy-on-alex"))
                                                            .date(LocalDate.parse("2026-02-01"))
                                                            .proceeds(Money.of(50000))
                                                            .adjustedCostBasis(Money.of(5000))
                                                            .build()))
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(60000))
                                                            .paidUpCapital(Money.of(100))
                                                            .subsidiaries(List.of(Subsidiary.builder()
                                                                    .corporationId(CorporationId.of("opco"))
                                                                    .build()))
                                                            .build())
                                                    .build()))
                                    .build()))
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .insuredId(PersonId.of("p1"))
                                    .cashSurrenderValue(Money.of(5000))
                                    .adjustedCostBasis(Money.of(5000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "lifeInsurancePolicies[0].corporationId",
                            "must be a corporation whose value immediately before a death of the holdings reads it: one of the request's corporations, or one closed between a death and the wind-up that the entry of a deceased of the holdings gives"));
        }

        @Test
        void refusesPolicyReceipts() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(250000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .lifeInsurance(List.of(
                                            CorporateLifeInsurance.builder()
                                                    .id(PolicyId.of("policy-on-alex"))
                                                    .date(LocalDate.parse("2026-06-15"))
                                                    .proceeds(Money.of(200000))
                                                    .adjustedCostBasis(Money.of(20000))
                                                    .build(),
                                            CorporateLifeInsurance.builder()
                                                    .id(PolicyId.of("policy-on-alex"))
                                                    .date(LocalDate.parse("2026-06-15"))
                                                    .proceeds(Money.of(1000))
                                                    .adjustedCostBasis(Money.ZERO)
                                                    .build()))
                                    .build()))
                            .lifeInsurancePolicies(List.of(
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .cashSurrenderValue(Money.of(12000))
                                            .adjustedCostBasis(Money.of(20000))
                                            .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .lifeInsuranceId(PolicyId.of("policy-on-sam"))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                            .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "corporations[0].lifeInsurance[1].id", "must name a policy no other row of the year names"),
                    ValidationError.of(
                            "lifeInsurancePolicies[1].lifeInsuranceId",
                            "must name a Schedule 89 row (lifeInsurance[].id) of its corporation's year of the death as a deceased's value reads it: their atDeaths entry's, else atDeath's, else corporations' (or the preceding year of the death they open with)"),
                    ValidationError.of(
                            "lifeInsurancePolicies[2].lifeInsuranceId", "must name a row no other policy names"));
        }

        @Test
        void refusesPolicyWorthLessThanItsSurrender() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(250000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                            .id(PolicyId.of("policy-on-alex"))
                                            .date(LocalDate.parse("2026-06-15"))
                                            .proceeds(Money.of(200000))
                                            .adjustedCostBasis(Money.of(20000))
                                            .build()))
                                    .build()))
                            .lifeInsurancePolicies(List.of(
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .cashSurrenderValue(Money.of(30000))
                                            .adjustedCostBasis(Money.of(20000))
                                            .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p2"))
                                            .cashSurrenderValue(Money.of(4000))
                                            .adjustedCostBasis(Money.of(3000))
                                            .fairMarketValue(Money.of(3500))
                                            .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "lifeInsurancePolicies[1].fairMarketValue",
                            "must be at least its cash surrender value: its holder can surrender it for that (s. 148(9))"));
        }

        @Test
        void refusesPrecedingYearCorporationNull() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2027-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(250000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .build()))
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .insuredId(PersonId.of("p1"))
                                    .adjustedCostBasis(Money.of(20000))
                                    .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .precedingYears(List.of(CorporateTaxRequest.builder()
                                    .year(Year.of(2026))
                                    .corporations(Arrays.asList(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .build(),
                                            null))
                                    .build()))
                            .build(),
                    ValidationError.of("precedingYears[0].corporations[1]", "must not be null"));
        }

        @Test
        void refusesPrecedingYearWithoutItsYear() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(250000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .build()))
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .insuredId(PersonId.of("p1"))
                                    .adjustedCostBasis(Money.of(20000))
                                    .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .precedingYears(List.of(CorporateTaxRequest.builder()
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of("precedingYears[0].year", "must be given"));
        }

        @Test
        void refusesPrecedingYearsAndFutureTaxConsequences() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(140000))
                                                    .paidUpCapital(Money.of(100000))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.of(40000), Money.ZERO))
                                                    .build())
                                            .futureTaxConsequences(List.of(T2Schedule53PriorYear.builder()
                                                    .yearsBefore(1)
                                                    .taxableIncomeBefore(Money.of(5000))
                                                    .build()))
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("midco"))
                                            .name("MidCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .build()))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.ZERO, Money.of(1000000)))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("topco"))
                                            .name("TopCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("midco"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("opco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .sharesAdjustedCostBase(Money.ZERO)
                                    .sharesPaidUpCapital(Money.ZERO)
                                    .way(Way.LOSS_CARRY_BACK)
                                    .build()))
                            .otherHoldings(List.of(
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .holderCorporationId(CorporationId.of("midco"))
                                            .payoutShare(Rate.of("0"))
                                            .sharesPaidUpCapital(Money.of(100000))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("preferred")
                                                    .share(Rate.of("1"))
                                                    .build()))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("midco"))
                                            .holderCorporationId(CorporationId.of("topco"))
                                            .payoutShare(Rate.of("1"))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("topco"))
                                            .payoutShare(Rate.of("1"))
                                            .build()))
                            .precedingYears(List.of(CorporateTaxRequest.builder()
                                    .year(Year.of(2026))
                                    .corporations(List.of(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("midco"))
                                                    .name("MidCo")
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("topco"))
                                                    .name("TopCo")
                                                    .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "corporations[0].futureTaxConsequences",
                            "must be left out when precedingYears are given: the calculator works Schedule 53 Part 2 from them"));
        }

        @Test
        void refusesRedemption() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-12-31"))
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-12-31"))
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("wholeco"))
                                            .name("WholeCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("bothco"))
                                            .name("BothCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("subco"))
                                                            .payoutShare(Rate.of("0.5"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("subco"))
                                            .name("SubCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("pipeco"))
                                            .name("PipeCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("spouseco"))
                                            .name("SpouseCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("opco"))
                                            .payoutShare(Rate.of("0.3"))
                                            .sharesFairMarketValue(Money.of(30000))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .fiftyPercentSolutionCapitalDividend(Money.of(1000))
                                            .distributions(Distributions.builder()
                                                    .windUp(Distribution.builder()
                                                            .paidUpCapital(Money.of(30))
                                                            .capital(Money.ZERO)
                                                            .eligible(Money.ZERO)
                                                            .nonEligible(Money.of(29970))
                                                            .build())
                                                    .build())
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-02"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .subsection83_2Elected(true)
                                                    .eligibleDividendDesignated(Money.of(1000))
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("sam"))
                                            .corporationId(CorporationId.of("opco"))
                                            .payoutShare(Rate.of("0.3"))
                                            .sharesFairMarketValue(Money.of(30000))
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("wholeco"))
                                            .sharesFairMarketValue(Money.of(100000))
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("subco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesFairMarketValue(Money.of(50000))
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("sam"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesFairMarketValue(Money.of(50000))
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("sam"))
                                            .corporationId(CorporationId.of("bothco"))
                                            .payoutShare(Rate.of("0.3"))
                                            .sharesFairMarketValue(Money.of(30000))
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("bothco"))
                                            .payoutShare(Rate.of("0.3"))
                                            .sharesFairMarketValue(Money.of(30000))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("sam"))
                                            .corporationId(CorporationId.of("pipeco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesFairMarketValue(Money.of(50000))
                                            .way(Way.PIPELINE)
                                            .pipeline(Holding.Pipeline.builder()
                                                    .purchaserCorporationId(CorporationId.of("newco"))
                                                    .distributedOnWindingUp(false)
                                                    .build())
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("spouseco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesFairMarketValue(Money.of(50000))
                                            .passesTo(PassesTo.SPOUSE)
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[4].redemption",
                            "must be left out: a holding corporation's redemption pays from its subsidiaries' dividends first, which isn't modelled"),
                    ValidationError.of(
                            "holdings[7].pipeline",
                            "must be on a corporation every share of every class of which the deceased holds alone"),
                    ValidationError.of(
                            "holdings[0].redemption",
                            "must be left out: one deceased's shares redeemed a request, their classes sharing the CDA and the s. 84(3) dividends of a moment otherwise"),
                    ValidationError.of(
                            "holdings[0].distributions",
                            "must be left out: a redemption pays the price the calculator works, no wind-up's distributions"),
                    ValidationError.of(
                            "holdings[8].passesTo",
                            "send each death on its own request, the first's recipientCost the second's sharesAdjustedCostBase"),
                    ValidationError.of(
                            "holdings[0].redemption.date",
                            "must be the day after the corporation's year in corporations ends: its value and pools on the day are that year's closing"),
                    ValidationError.of(
                            "holdings[0].way",
                            "must not be FIFTY_PERCENT_SOLUTION beside a redemption: a redemption's dividend is elected whole or not, the 50% solution's limited capital dividend isn't modelled on a redemption"),
                    ValidationError.of(
                            "holdings[1].pipeline",
                            "must be given where another holding of the same deceased gives pipeline"),
                    ValidationError.of(
                            "holdings[7].redemption",
                            "must be left out: the pipeline buys every share; a redeemed corporation runs on with other holders"),
                    ValidationError.of(
                            "holdings[8].payoutShare",
                            "must be left out: shares passing to the spouse are counted by number, shares and issuedShares"),
                    ValidationError.of(
                            "holdings[7].pipeline",
                            "must close after the deceased's death: the corporation's wind-up year ends 2026-12-31, on or before the death 2026-12-31"),
                    ValidationError.of(
                            "corporations[3].windUp.subsidiaries[0].corporationId",
                            "must be one of otherHoldings, held by this corporation"),
                    ValidationError.of(
                            "holdings[2].redemption",
                            "must be left out: a corporation all the estate's is wound up (s. 84(2)), not redeemed"),
                    ValidationError.of(
                            "holdings[0].redemption.eligibleDividendDesignated",
                            "must be left out: an elected dividend's taxable excess is non-eligible, s. 184(3)"),
                    ValidationError.of(
                            "holdings[5].pipeline",
                            "must be given where another holding of the same deceased gives pipeline"),
                    ValidationError.of(
                            "holdings[3].redemption",
                            "must be left out: a corporation held by another of the request's corporations redeeming the estate's shares leaves that one's wind-up holding them, which isn't modelled"),
                    ValidationError.of("holdings[4].redemption.affiliatedImmediatelyAfter", "must not be null"),
                    ValidationError.of(
                            "holdings[0].fiftyPercentSolutionCapitalDividend",
                            "must be left out beside a redemption: a redemption's dividend is elected whole or not (redemption.subsection83_2Elected); a capital part less than the CDA allows isn't modelled"),
                    ValidationError.of(
                            "holdings[5].redemption",
                            "must be left out: send it on a request of its own, a corporation is wound up or redeems the estate's shares, not both"),
                    ValidationError.of(
                            "holdings[1].redemption",
                            "must be left out: one deceased's shares redeemed a request, their classes sharing the CDA and the s. 84(3) dividends of a moment otherwise"),
                    ValidationError.of(
                            "holdings[4].pipeline",
                            "must be given where another holding of the same deceased gives pipeline"),
                    ValidationError.of(
                            "holdings[8].redemption",
                            "must be left out: shares passing to the spouse or a spouse trust aren't the estate's to redeem"));
        }

        @Test
        void refusesRedemptionFigures() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("alex"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(1000000))
                                                    .paidUpCapital(Money.of(1000))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.of(100000), Money.ZERO, Money.ZERO, Money.ZERO))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("thinco"))
                                            .name("ThinCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(50000))
                                                    .paidUpCapital(Money.of(90000))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("frozenco"))
                                            .name("FrozenCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(300000))
                                                    .paidUpCapital(Money.of(200))
                                                    .build())
                                            .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("opco"))
                                            .shares(new BigDecimal("300"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .sharesAdjustedCostBase(Money.of(300))
                                            .sharesPaidUpCapital(Money.of(300))
                                            .sharesFairMarketValue(Money.of(300000))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .subsection83_2Elected(false)
                                                    .eligibleDividendDesignated(Money.of(150000))
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("thinco"))
                                            .shares(new BigDecimal("300"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .sharesAdjustedCostBase(Money.of(27000))
                                            .sharesPaidUpCapital(Money.of(27000))
                                            .sharesFairMarketValue(Money.of(15000))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .subsection83_2Elected(false)
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("frozenco"))
                                            .payoutShare(Rate.of("0"))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("frozen")
                                                    .share(Rate.of("0.6"))
                                                    .build()))
                                            .sharesAdjustedCostBase(Money.of(60))
                                            .sharesPaidUpCapital(Money.of(60))
                                            .sharesFairMarketValue(Money.of(180000))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .redemption(Redemption.builder()
                                                    .date(LocalDate.parse("2027-01-01"))
                                                    .subsection83_2Elected(false)
                                                    .affiliatedImmediatelyAfter(false)
                                                    .build())
                                            .build()))
                            .otherHoldings(List.of(
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .shares(new BigDecimal("700"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .sharesPaidUpCapital(Money.of(700))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("thinco"))
                                            .shares(new BigDecimal("700"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .sharesPaidUpCapital(Money.of(63000))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("frozenco"))
                                            .payoutShare(Rate.of("1"))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("frozen")
                                                    .share(Rate.of("0.4"))
                                                    .build()))
                                            .sharesPaidUpCapital(Money.of(140))
                                            .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("frozen")
                                    .corporationId(CorporationId.of("frozenco"))
                                    .redemptionValue(Money.of(500000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].redemption.eligibleDividendDesignated",
                            "must be at most the corporation's general rate income pool at the end of its year in corporations less the eligible dividends it paid in that year, their excessive designations excepted (s. 89(1), 89(14)): $100000"),
                    ValidationError.of(
                            "holdings[1].redemption",
                            "the corporation can't pay the price: after it, its assets would be worth less than its liabilities and its stated capital left (OBCA s. 30(2)(b))"),
                    ValidationError.of(
                            "holdings[2].redemption",
                            "the corporation can't pay the price: after it, its assets would be worth less than its liabilities and the claims ranking with or ahead of the class (OBCA s. 32(2)(b))"));
        }

        @Test
        void refusesRedemptionStatedCapital() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("alex"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(1000000))
                                            .paidUpCapital(Money.of(1000))
                                            .statedCapital(Money.of(1200000))
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.of(100000), Money.ZERO, Money.ZERO, Money.of(200000)))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("alex"))
                                    .corporationId(CorporationId.of("opco"))
                                    .shares(new BigDecimal("300"))
                                    .issuedShares(new BigDecimal("1000"))
                                    .sharesAdjustedCostBase(Money.of(300))
                                    .sharesPaidUpCapital(Money.of(300))
                                    .sharesFairMarketValue(Money.of(300000))
                                    .way(Way.DOUBLE_TAX)
                                    .redemption(Redemption.builder()
                                            .date(LocalDate.parse("2027-01-01"))
                                            .subsection83_2Elected(false)
                                            .affiliatedImmediatelyAfter(false)
                                            .build())
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .shares(new BigDecimal("700"))
                                    .issuedShares(new BigDecimal("1000"))
                                    .sharesPaidUpCapital(Money.of(700))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].redemption",
                            "the corporation can't pay the price: after it, its assets would be worth less than its liabilities and its stated capital left (OBCA s. 30(2)(b))"));
        }

        @Test
        void refusesRedemptionStatedCapitalAtTheCent() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("alex"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of("1133.32"))
                                            .shareClasses(List.of(
                                                    WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("voting"))
                                                            .issuedShares(new BigDecimal("3"))
                                                            .paidUpCapital(Money.of(50))
                                                            .statedCapital(Money.of(100))
                                                            .remainingProperty(false)
                                                            .build(),
                                                    WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("common"))
                                                            .issuedShares(new BigDecimal("1000"))
                                                            .paidUpCapital(Money.of(1000))
                                                            .remainingProperty(true)
                                                            .build()))
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(PartyId.of("alex"))
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .holdings(List.of(
                                                            WindUpYear.SharesOfAClass.builder()
                                                                    .shareClassId(ShareClassId.of("voting"))
                                                                    .shares(new BigDecimal("1"))
                                                                    .build(),
                                                            WindUpYear.SharesOfAClass.builder()
                                                                    .shareClassId(ShareClassId.of("common"))
                                                                    .shares(new BigDecimal("500"))
                                                                    .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("alex"))
                                    .corporationId(CorporationId.of("opco"))
                                    .sharesAdjustedCostBase(Money.of("516.67"))
                                    .sharesFairMarketValue(Money.of("566.66"))
                                    .way(Way.DOUBLE_TAX)
                                    .redemption(Redemption.builder()
                                            .date(LocalDate.parse("2027-01-01"))
                                            .subsection83_2Elected(false)
                                            .affiliatedImmediatelyAfter(false)
                                            .build())
                                    .payoutShare(Rate.of("0.5"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].redemption",
                            "the corporation can't pay the price: after it, its assets would be worth less than its liabilities and its stated capital left (OBCA s. 30(2)(b))"));
        }

        @Test
        void refusesRoutesGiven() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(140000))
                                                    .paidUpCapital(Money.of(100000))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.of(40000), Money.ZERO))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("midco"))
                                            .name("MidCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .payoutShare(Rate.of("1"))
                                                            .propertyDistributed(true)
                                                            .build()))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.ZERO, Money.of(1000000)))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("topco"))
                                            .name("TopCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("midco"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("opco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .sharesAdjustedCostBase(Money.ZERO)
                                    .sharesPaidUpCapital(Money.ZERO)
                                    .way(Way.LOSS_CARRY_BACK)
                                    .build()))
                            .otherHoldings(List.of(
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .holderCorporationId(CorporationId.of("midco"))
                                            .payoutShare(Rate.of("0"))
                                            .sharesPaidUpCapital(Money.of(100000))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("preferred")
                                                    .share(Rate.of("1"))
                                                    .build()))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("midco"))
                                            .holderCorporationId(CorporationId.of("topco"))
                                            .payoutShare(Rate.of("1"))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("topco"))
                                            .payoutShare(Rate.of("1"))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "corporations[1].windUp.subsidiaries[0].payoutShare",
                            "must be left out where the routes are written (subsidiariesWoundUp, precedingYears, outsideAssociates or a payoutShare left out): the calculator works it from the subsidiary's own wind-up"),
                    ValidationError.of(
                            "corporations[1].windUp.subsidiaries[0].propertyDistributed",
                            "must be false where the routes are written: the route goes in subsidiariesWoundUp[]"));
        }

        @Test
        void refusesSpouseFilingBesideAnEstateHolding() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(2000000))
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.ZERO, Money.ZERO, Money.ZERO, Money.of(1000000)))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000000))
                                    .way(Way.FIFTY_PERCENT_SOLUTION)
                                    .build()))
                            .finalReturnElections(List.of(FinalReturnElections.builder()
                                    .deceasedId(PersonId.of("p1"))
                                    .elections(PersonalTaxElections.builder()
                                            .people(List.of(PersonalTaxElections.Person.builder()
                                                    .id(PersonId.of("p1"))
                                                    .build()))
                                            .build())
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturnElections[0]",
                            "must name a filing the calculation reports: a holding's holder in a way, the joint filing of two deaths, the returns without the shares, or a holder alone where every holding passes to the spouse"));
        }

        @Test
        void refusesSpouseFilingPassingRefused() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .id(PersonId.of("alex"))
                                            .name("Alex")
                                            .age(80)
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .pensionPlanIncome(Money.of(30000))
                                            .build()))
                                    .build())
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("alex"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .passesTo(PassesTo.SPOUSE_TRUST)
                                    .shares(new BigDecimal("1000"))
                                    .issuedShares(new BigDecimal("1000"))
                                    .sharesAdjustedCostBase(Money.of(50000))
                                    .build()))
                            .finalReturnElections(List.of(FinalReturnElections.builder()
                                    .deceasedId(PersonId.of("alex"))
                                    .elections(PersonalTaxElections.builder()
                                            .people(List.of(PersonalTaxElections.Person.builder()
                                                    .id(PersonId.of("alex"))
                                                    .build()))
                                            .build())
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturnElections[0]",
                            "must name a filing the calculation reports: a holding's holder in a way, the joint filing of two deaths, the returns without the shares, or a holder alone where every holding passes to the spouse"),
                    ValidationError.of("holdings[0].corporationId", "must be one of the corporations"),
                    ValidationError.of("corporations", "must not be empty"),
                    ValidationError.of("holdings[0].passesTo", "no spouse in finalReturns to take them"));
        }

        @Test
        void refusesSpouseRollover() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .pensionPlanIncome(Money.of(30000))
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .pensionPlanIncome(Money.of(20000))
                                                    .build()))
                                    .build())
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("opco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .way(Way.DOUBLE_TAX)
                                            .subsection70_5ElectedShares(new BigDecimal("10"))
                                            .vestedIndefeasibly(false)
                                            .residentInCanadaImmediatelyBeforeDeath(true)
                                            .shareClassId(ShareClassId.of("common"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco2"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .way(Way.DOUBLE_TAX)
                                            .sharesPaidUpCapital(Money.of(10))
                                            .windUpHolderIds(List.of(PartyId.of("alex")))
                                            .subsection70_5ElectedShares(new BigDecimal("5"))
                                            .fiftyPercentSolutionCapitalDividend(Money.of(100))
                                            .payoutShare(Rate.of("0.5"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco3"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("100"))
                                            .subsection70_5ElectedShares(new BigDecimal("150"))
                                            .sharesFairMarketValue(Money.of(1000))
                                            .issuedShares(new BigDecimal("1000"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco4"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("100"))
                                            .subsection70_5ElectedShares(new BigDecimal("2.5"))
                                            .sharesFairMarketValue(Money.of(1000))
                                            .issuedShares(new BigDecimal("1000"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco4"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("100"))
                                            .residentInCanadaImmediatelyBeforeDeath(false)
                                            .issuedShares(new BigDecimal("1000"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco5"))
                                            .passesTo(PassesTo.SUCCESSOR)
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco6"))
                                            .passesTo(PassesTo.SPOUSE_TRUST)
                                            .shares(new BigDecimal("100"))
                                            .issuedShares(new BigDecimal("100"))
                                            .spouseResidentInCanadaImmediatelyBeforeDeath(false)
                                            .capitalDividendsReceivedByTheEstate(Money.of(100))
                                            .taxableDividendsReceivedByTheEstate(Money.of(200))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco8"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("10"))
                                            .issuedShares(new BigDecimal("10"))
                                            .distributions(Distributions.builder()
                                                    .windUp(Distribution.builder()
                                                            .paidUpCapital(Money.of(50))
                                                            .capital(Money.ZERO)
                                                            .eligible(Money.ZERO)
                                                            .nonEligible(Money.of(40000))
                                                            .build())
                                                    .build())
                                            .pipeline(Holding.Pipeline.builder()
                                                    .purchaserCorporationId(CorporationId.of("newco"))
                                                    .distributedOnWindingUp(false)
                                                    .note(Money.of(120000))
                                                    .build())
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("pref")
                                                    .build()))
                                            .build()))
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .investments(Money.of(600000))
                                            .investmentsCostBase(Money.of(400000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .build(),
                    ValidationError.of("holdings[5].corporationId", "must be one of the corporations"),
                    ValidationError.of(
                            "holdings[6].taxableDividendsReceivedByTheEstate",
                            "must be left out: the estate never holds shares passing to the spouse"),
                    ValidationError.of(
                            "holdings[0].subsection70_5ElectedShares",
                            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6), (6.2))"),
                    ValidationError.of(
                            "holdings[1].sharesPaidUpCapital",
                            "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of(
                            "holdings[0].vestedIndefeasibly",
                            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6), (6.2))"),
                    ValidationError.of(
                            "holdings[7].fixedClaimShares", "must be one of the holding's corporation's fixed claims"),
                    ValidationError.of(
                            "holdings[1].way", "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of(
                            "holdings[4].sharesFairMarketValue",
                            "give sharesFairMarketValue or the corporations as they stood: the shares' value at death"),
                    ValidationError.of(
                            "holdings[7].fixedClaimShares",
                            "must be left out: shares passing to the spouse aren't wound up (a fixed class is a holding of its own, naming its class)"),
                    ValidationError.of(
                            "holdings[6].capitalDividendsReceivedByTheEstate",
                            "must be left out: the estate never holds shares passing to the spouse"),
                    ValidationError.of(
                            "holdings[4].residentInCanadaImmediatelyBeforeDeath",
                            "one death, one residence: must be as on the deceased's first holding passing to the spouse"),
                    ValidationError.of(
                            "holdings[7].pipeline", "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of(
                            "holdings[4].shareClassId", "one class's shares are one pool (s. 47(1)): one holding"),
                    ValidationError.of(
                            "holdings[1].sharesFairMarketValue",
                            "give sharesFairMarketValue or the corporations as they stood: the shares' value at death"),
                    ValidationError.of(
                            "holdings[1].payoutShare",
                            "must be left out: shares passing to the spouse are counted by number, shares and issuedShares"),
                    ValidationError.of(
                            "holdings[1].fiftyPercentSolutionCapitalDividend",
                            "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of(
                            "holdings[1].subsection70_5ElectedShares",
                            "a number of shares needs the holding's shares by number"),
                    ValidationError.of(
                            "holdings[0].shareClassId",
                            "must be left out: the estate's holding is all the deceased's shares of the corporation, its fixed classes in fixedClaimShares"),
                    ValidationError.of(
                            "holdings[3].subsection70_5ElectedShares",
                            "must be a whole number of shares, or all of them: the election is share by share (s. 248(1) \"property\")"),
                    ValidationError.of(
                            "holdings[7].distributions",
                            "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of(
                            "holdings[6].spouseResidentInCanadaImmediatelyBeforeDeath",
                            "must be left out: a spouse trust's rollover doesn't read the spouse's residence, s. 70(6)(b)"),
                    ValidationError.of(
                            "holdings[5].passesTo",
                            "must be ESTATE, SPOUSE or SPOUSE_TRUST: shares have no successor holder, and a child's are the estate's case (s. 70(9)'s farm rollover is out of scope)"),
                    ValidationError.of(
                            "holdings[7].fixedClaimShares[0].share", "must give share or shares and issuedShares"),
                    ValidationError.of(
                            "holdings[1].windUpHolderIds",
                            "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of(
                            "holdings[0].residentInCanadaImmediatelyBeforeDeath",
                            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6), (6.2))"),
                    ValidationError.of(
                            "holdings[2].subsection70_5ElectedShares", "must be at most the holding's shares"));
        }

        @Test
        void refusesSpouseRolloverClasses() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .pensionPlanIncome(Money.of(30000))
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .pensionPlanIncome(Money.of(20000))
                                                    .build()))
                                    .build())
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shareClassId(ShareClassId.of("common"))
                                            .shares(new BigDecimal("999"))
                                            .issuedShares(new BigDecimal("2000"))
                                            .sharesAdjustedCostBase(Money.of(100000))
                                            .subsection70_5ElectedShares(new BigDecimal("400"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shareClassId(ShareClassId.of("preferred"))
                                            .shares(new BigDecimal("1000"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .sharesAdjustedCostBase(Money.of(100000))
                                            .subsection70_5ElectedShares(new BigDecimal("1"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco2"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .payoutShare(Rate.of("0.5"))
                                            .sharesAdjustedCostBase(Money.of(10))
                                            .sharesFairMarketValue(Money.of(100))
                                            .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .holderId(PartyId.of("sam"))
                                    .shares(new BigDecimal("1000"))
                                    .issuedShares(new BigDecimal("2000"))
                                    .build()))
                            .corporations(List.of())
                            .atDeaths(List.of(AtDeath.builder()
                                    .deceasedId(PersonId.of("alex"))
                                    .windUpYear(Year.of(2026))
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(600000))
                                                    .shareClasses(List.of(
                                                            WindUpYear.ClassOfShares.builder()
                                                                    .id(ShareClassId.of("preferred"))
                                                                    .paidUpCapital(Money.of(1000))
                                                                    .redemptionValue(Money.of(100000))
                                                                    .issuedShares(new BigDecimal("1000"))
                                                                    .build(),
                                                            WindUpYear.ClassOfShares.builder()
                                                                    .id(ShareClassId.of("common"))
                                                                    .paidUpCapital(Money.of(200))
                                                                    .issuedShares(new BigDecimal("2000"))
                                                                    .build()))
                                                    .otherShareholders(List.of(
                                                            WindUpYear.OtherShareholder.builder()
                                                                    .holderId(PartyId.of("alex"))
                                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                                    .holdings(
                                                                            List.of(WindUpYear.SharesOfAClass.builder()
                                                                                    .shareClassId(
                                                                                            ShareClassId.of("common"))
                                                                                    .shares(new BigDecimal("1000"))
                                                                                    .build()))
                                                                    .build(),
                                                            WindUpYear.OtherShareholder.builder()
                                                                    .holderId(PartyId.of("sam"))
                                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                                    .holdings(List.of(
                                                                            WindUpYear.SharesOfAClass.builder()
                                                                                    .shareClassId(ShareClassId.of(
                                                                                            "preferred"))
                                                                                    .shares(new BigDecimal("1000"))
                                                                                    .build(),
                                                                            WindUpYear.SharesOfAClass.builder()
                                                                                    .shareClassId(
                                                                                            ShareClassId.of("common"))
                                                                                    .shares(new BigDecimal("1000"))
                                                                                    .build()))
                                                                    .build()))
                                                    .build())
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].shares",
                            "must be the deceased's shares of the class in the corporation's windUp.otherShareholders as it stood"),
                    ValidationError.of(
                            "holdings[2].payoutShare",
                            "must be left out: shares passing to the spouse are counted by number, shares and issuedShares"),
                    ValidationError.of(
                            "holdings[1].shareClassId",
                            "must be a class the corporation's windUp.otherShareholders as it stood list the deceased's shares of"));
        }

        @Test
        void refusesSpouseRolloverDeaths() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .pensionPlanIncome(Money.of(30000))
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .dateOfDeath(LocalDate.parse("2026-09-01"))
                                                    .pensionPlanIncome(Money.of(20000))
                                                    .build()))
                                    .build())
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("1000"))
                                            .issuedShares(new BigDecimal("2000"))
                                            .sharesAdjustedCostBase(Money.of(50000))
                                            .sharesFairMarketValue(Money.of(400000))
                                            .subsection70_5ElectedShares(new BigDecimal("300"))
                                            .sharesPaidUpCapital(Money.of(10))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("sam"))
                                            .corporationId(CorporationId.of("holdco2"))
                                            .passesTo(PassesTo.SPOUSE_TRUST)
                                            .shares(new BigDecimal("100"))
                                            .issuedShares(new BigDecimal("100"))
                                            .sharesAdjustedCostBase(Money.of(1000))
                                            .subsection70_5ElectedShares(new BigDecimal("50"))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("100"))
                                            .issuedShares(new BigDecimal("2000"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].sharesPaidUpCapital",
                            "must be left out: shares passing to the spouse aren't wound up"),
                    ValidationError.of("corporations", "must not be empty"),
                    ValidationError.of(
                            "holdings[0].passesTo",
                            "send each death on its own request, the first's recipientCost the second's sharesAdjustedCostBase"),
                    ValidationError.of(
                            "holdings[0].subsection70_5ElectedShares",
                            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6), (6.2))"),
                    ValidationError.of(
                            "holdings[1].subsection70_5ElectedShares",
                            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6), (6.2))"),
                    ValidationError.of("holdings[0].corporationId", "must be one of the corporations"),
                    ValidationError.of(
                            "holdings[2].passesTo",
                            "send each death on its own request, the first's recipientCost the second's sharesAdjustedCostBase"),
                    ValidationError.of("holdings[1].corporationId", "must be one of the corporations"),
                    ValidationError.of(
                            "holdings[2].shareClassId", "one class's shares are one pool (s. 47(1)): one holding"),
                    ValidationError.of("holdings[2].corporationId", "must be one of the corporations"),
                    ValidationError.of(
                            "holdings[1].sharesFairMarketValue",
                            "give sharesFairMarketValue or the corporations as they stood: the shares' value at death"),
                    ValidationError.of(
                            "holdings[1].passesTo",
                            "send each death on its own request, the first's recipientCost the second's sharesAdjustedCostBase"));
        }

        @Test
        void refusesSpouseRolloverElectedDividends() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .pensionPlanIncome(Money.of(60000))
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .pensionPlanIncome(Money.of(20000))
                                                    .build()))
                                    .build())
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("1000"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .sharesAdjustedCostBase(Money.of(500000))
                                            .sharesFairMarketValue(Money.of(300000))
                                            .capitalDividendsReceived(Money.of(50000))
                                            .subsection70_5ElectedShares(new BigDecimal("500"))
                                            .electedSharesCapitalDividendsReceived(Money.of(60000))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("opco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("100"))
                                            .issuedShares(new BigDecimal("100"))
                                            .sharesAdjustedCostBase(Money.of(10000))
                                            .sharesFairMarketValue(Money.of(5000))
                                            .taxableDividendsReceived(Money.of(2000))
                                            .subsection70_5ElectedShares(new BigDecimal("100"))
                                            .electedSharesTaxableDividendsReceived(Money.of(1000))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("realtyco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("100"))
                                            .issuedShares(new BigDecimal("100"))
                                            .sharesAdjustedCostBase(Money.of(10000))
                                            .capitalDividendsReceived(Money.of(3000))
                                            .electedSharesCapitalDividendsReceived(Money.of(1000))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("investco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .vestedIndefeasibly(false)
                                            .shares(new BigDecimal("100"))
                                            .issuedShares(new BigDecimal("100"))
                                            .sharesAdjustedCostBase(Money.of(10000))
                                            .sharesFairMarketValue(Money.of(5000))
                                            .taxableDividendsReceived(Money.of(3000))
                                            .subsection70_5ElectedShares(new BigDecimal("50"))
                                            .electedSharesTaxableDividendsReceived(Money.of(1000))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[2].electedSharesCapitalDividendsReceived",
                            "must be left out: no share is elected"),
                    ValidationError.of(
                            "holdings[1].electedSharesTaxableDividendsReceived",
                            "must be the holding's taxableDividendsReceived: every share is elected"),
                    ValidationError.of(
                            "holdings[0].electedSharesCapitalDividendsReceived",
                            "must be at most the holding's capitalDividendsReceived"),
                    ValidationError.of(
                            "holdings[3].electedSharesTaxableDividendsReceived",
                            "must be left out: s. 70(6) doesn't apply, every share deemed sold at its value"));
        }

        @Test
        void refusesSpouseRolloverNoSpouse() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .id(PersonId.of("alex"))
                                            .name("Alex")
                                            .age(80)
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .pensionPlanIncome(Money.of(30000))
                                            .build()))
                                    .build())
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("alex"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .passesTo(PassesTo.SPOUSE_TRUST)
                                    .shares(new BigDecimal("1000"))
                                    .issuedShares(new BigDecimal("1000"))
                                    .sharesAdjustedCostBase(Money.of(50000))
                                    .build()))
                            .build(),
                    ValidationError.of("corporations", "must not be empty"),
                    ValidationError.of("holdings[0].corporationId", "must be one of the corporations"),
                    ValidationError.of("holdings[0].passesTo", "no spouse in finalReturns to take them"));
        }

        @Test
        void refusesSpouseRolloverNothingWoundUp() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .pensionPlanIncome(Money.of(60000))
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .pensionPlanIncome(Money.of(20000))
                                                    .build()))
                                    .build())
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("alex"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .shares(new BigDecimal("1000"))
                                    .issuedShares(new BigDecimal("1000"))
                                    .sharesAdjustedCostBase(Money.of(50000))
                                    .build()))
                            .windUpElections(List.of(WindUpElections.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .corporations(List.of(CorporateTaxElections.builder()
                                            .id(CorporationId.of("holdco"))
                                            .build()))
                                    .build()))
                            .subsidiariesWoundUp(List.of(SubsidiaryWoundUp.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .propertyDistributed(false)
                                    .build()))
                            .estates(List.of(Estate.builder()
                                    .deceasedId(PersonId.of("alex"))
                                    .build()))
                            .outsideAssociates(List.of(OutsideAssociate.builder()
                                    .corporationId(CorporationId.of("sibling"))
                                    .associatedGroup("alex-family")
                                    .businessLimitShare(Rate.of("0.6"))
                                    .adjustedAggregateInvestmentIncome(Money.of(60000))
                                    .taxableCapital(Money.ZERO)
                                    .build()))
                            .precedingYears(List.of(CorporateTaxRequest.builder()
                                    .year(Year.of(2026))
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of("windUpYear", "must be left out: nothing is wound up"),
                    ValidationError.of("precedingYears", "must be left out: nothing is wound up"),
                    ValidationError.of("outsideAssociates", "must be left out: nothing is wound up"),
                    ValidationError.of("windUpElections[0].corporationId", "must be one of the corporations"),
                    ValidationError.of("estates[0].deceasedId", "must be one of the holdings' holders"),
                    ValidationError.of("windUpElections", "must be left out: nothing is wound up"),
                    ValidationError.of(
                            "outsideAssociates[0].associatedGroup",
                            "must be a group some corporation of the request files with"),
                    ValidationError.of("subsidiariesWoundUp", "must be left out: nothing is wound up"),
                    ValidationError.of(
                            "subsidiariesWoundUp[0].corporationId", "must be one of the request's corporations"));
        }

        @Test
        void refusesSpouseRolloverWoundUp() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("alex"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .pensionPlanIncome(Money.of(30000))
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("sam"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .pensionPlanIncome(Money.of(20000))
                                                    .build()))
                                    .build())
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("opco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .payoutShare(Rate.of("0.5"))
                                            .way(Way.DOUBLE_TAX)
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("alex"))
                                            .corporationId(CorporationId.of("opco"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .shares(new BigDecimal("500"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .subsection70_5ElectedShares(new BigDecimal("0"))
                                            .issuedShares(new BigDecimal("1000"))
                                            .build()))
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .investments(Money.of(600000))
                                            .investmentsCostBase(Money.of(400000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[1].passesTo",
                            "send it on a request of its own: the estate's wind-up would wind up the spouse's shares too, as another holder's, which this request can't cost"),
                    ValidationError.of(
                            "holdings[1].subsection70_5ElectedShares",
                            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6), (6.2))"),
                    ValidationError.of("holdings[1].corporationId", "is already held by this holder"));
        }

        @Test
        void refusesSubsidiaryNinetyFivePercentInKind() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(50)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .investments(Money.of(100000))
                                                    .investmentsCostBase(Money.of(40000))
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .investments(Money.of(40000))
                                                    .investmentsCostBase(Money.of(100000))
                                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("common"))
                                                            .paidUpCapital(Money.ZERO)
                                                            .build()))
                                                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                            .corporationId(CorporationId.of("holdco"))
                                                            .holdings(List.of(WindUpYear.Holding.builder()
                                                                    .shareClassId(ShareClassId.of("common"))
                                                                    .shares(new BigDecimal("19"))
                                                                    .adjustedCostBase(Money.ZERO)
                                                                    .build()))
                                                            .build()))
                                                    .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                            .holderId(PartyId.of("sam"))
                                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                            .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                                    .shareClassId(ShareClassId.of("common"))
                                                                    .shares(new BigDecimal("1"))
                                                                    .build()))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .subsidiariesWoundUp(List.of(SubsidiaryWoundUp.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .propertyDistributed(true)
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(140000))
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderCorporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("0.95"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "subsidiariesWoundUp[0].propertyDistributed",
                            "must be false where another holds some of the subsidiary's shares: its property is distributed only to a parent holding every share (s. 88(1); docs/model/README.md, Scope)"));
        }

        @Test
        void refusesSubsidiaryNinetyFivePercentUnlistedInKind() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(50)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .investments(Money.of(100000))
                                                    .investmentsCostBase(Money.of(40000))
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .investments(Money.of(40000))
                                                    .investmentsCostBase(Money.of(100000))
                                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("common"))
                                                            .paidUpCapital(Money.ZERO)
                                                            .issuedShares(new BigDecimal("20"))
                                                            .build()))
                                                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                            .corporationId(CorporationId.of("holdco"))
                                                            .holdings(List.of(WindUpYear.Holding.builder()
                                                                    .shareClassId(ShareClassId.of("common"))
                                                                    .shares(new BigDecimal("19"))
                                                                    .adjustedCostBase(Money.ZERO)
                                                                    .build()))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .subsidiariesWoundUp(List.of(SubsidiaryWoundUp.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .propertyDistributed(true)
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(140000))
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderCorporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("0.95"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "subsidiariesWoundUp[0].propertyDistributed",
                            "must be false where another holds some of the subsidiary's shares: its property is distributed only to a parent holding every share (s. 88(1); docs/model/README.md, Scope)"));
        }

        @Test
        void refusesTerm100PolicyWithoutItsBasis() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .lastAcquiredControl(
                                                                    Subsidiary.LastAcquiredControl.builder()
                                                                            .investmentsFairMarketValue(Money.of(30000))
                                                                            .investmentsCostAmount(Money.of(10000))
                                                                            .build())
                                                            .build()))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                    .id(PolicyId.of("policy-on-alex"))
                                                    .date(LocalDate.parse("2026-06-15"))
                                                    .proceeds(Money.of(50000))
                                                    .adjustedCostBasis(Money.of(20000))
                                                    .build()))
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(50000))
                                                    .investments(Money.of(30000))
                                                    .investmentsCostBase(Money.of(10000))
                                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("common"))
                                                            .paidUpCapital(Money.ZERO)
                                                            .build()))
                                                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                            .corporationId(CorporationId.of("holdco"))
                                                            .holdings(List.of(WindUpYear.Holding.builder()
                                                                    .shareClassId(ShareClassId.of("common"))
                                                                    .shares(new BigDecimal("100"))
                                                                    .adjustedCostBase(Money.of(30000))
                                                                    .build()))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .insuredId(PersonId.of("p1"))
                                    .cashSurrenderValue(Money.ZERO)
                                    .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.ZERO)
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderCorporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("1"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "lifeInsurancePolicies[0].adjustedCostBasis",
                            "must be given for a policy in force, with a cash surrender value or none: the value's wind-up disposes of it (s. 88(1)(a)(iii), 148(7), (1))"));
        }

        @Test
        void refusesWindUpAfterNewYearsDay() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2029))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-01-01"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.ZERO, Money.ZERO, Money.ZERO, Money.of(40000)))
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .paidUpCapital(Money.of(40))
                                            .build())
                                    .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("holdco"))
                                    .redemptionValue(Money.of(10))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(30))
                                    .sharesPaidUpCapital(Money.of(30))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "windUpYear",
                            "must be within the estate's first three taxation years: a death on January 1 has them end by the December 31 two years on"));
        }

        @Test
        void refusesWindUpElections() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(140000))
                                                    .paidUpCapital(Money.of(100000))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.of(40000), Money.ZERO))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("midco"))
                                            .name("MidCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .payoutShare(Rate.of("0.606557"))
                                                            .build()))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.ZERO, Money.of(1000000)))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("topco"))
                                            .name("TopCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("midco"))
                                                            .payoutShare(Rate.of("1"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("opco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .sharesAdjustedCostBase(Money.ZERO)
                                    .sharesPaidUpCapital(Money.ZERO)
                                    .way(Way.LOSS_CARRY_BACK)
                                    .build()))
                            .otherHoldings(List.of(
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .holderCorporationId(CorporationId.of("midco"))
                                            .payoutShare(Rate.of("0"))
                                            .sharesPaidUpCapital(Money.of(100000))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("preferred")
                                                    .share(Rate.of("1"))
                                                    .build()))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("midco"))
                                            .holderCorporationId(CorporationId.of("topco"))
                                            .payoutShare(Rate.of("1"))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("topco"))
                                            .payoutShare(Rate.of("1"))
                                            .build()))
                            .windUpElections(List.of(
                                    WindUpElections.builder()
                                            .corporationId(CorporationId.of("nope"))
                                            .corporations(List.of(CorporateTaxElections.builder()
                                                    .id(CorporationId.of("nope"))
                                                    .build()))
                                            .build(),
                                    WindUpElections.builder()
                                            .corporationId(CorporationId.of("topco"))
                                            .corporations(List.of(
                                                    CorporateTaxElections.builder()
                                                            .id(CorporationId.of("topco"))
                                                            .build(),
                                                    CorporateTaxElections.builder()
                                                            .id(CorporationId.of("midco"))
                                                            .build(),
                                                    CorporateTaxElections.builder()
                                                            .id(CorporationId.of("opco"))
                                                            .build()))
                                            .build(),
                                    WindUpElections.builder()
                                            .corporationId(CorporationId.of("topco"))
                                            .corporations(List.of(
                                                    CorporateTaxElections.builder()
                                                            .id(CorporationId.of("opco"))
                                                            .build(),
                                                    CorporateTaxElections.builder()
                                                            .id(CorporationId.of("midco"))
                                                            .windUp(CorporateTaxElections.WindUp.builder()
                                                                    .subsidiaries(
                                                                            List.of(CorporateTaxElections.Bump.builder()
                                                                                    .corporationId(
                                                                                            CorporationId.of("topco"))
                                                                                    .build()))
                                                                    .build())
                                                            .build(),
                                                    CorporateTaxElections.builder()
                                                            .id(CorporationId.of("topco"))
                                                            .build()))
                                            .build(),
                                    WindUpElections.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .fiftyPercentSolutionCapitalDividend(Money.of(10))
                                            .corporations(List.of(CorporateTaxElections.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .windUp(CorporateTaxElections.WindUp.builder()
                                                            .capitalDividendElected(Money.of(5))
                                                            .build())
                                                    .build()))
                                            .build(),
                                    WindUpElections.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .fiftyPercentSolutionCapitalDividend(Money.of(10))
                                            .corporations(List.of(CorporateTaxElections.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .build()))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "windUpElections[1].corporations",
                            "must be the corporation and its subsidiaries, each before its parent"),
                    ValidationError.of("windUpElections[2]", "must name a wind-up no other entry names"),
                    ValidationError.of(
                            "windUpElections[3].corporations[0].windUp.capitalDividendElected",
                            "must be left out: the entry's fiftyPercentSolutionCapitalDividend is its line 100"),
                    ValidationError.of("windUpElections[4]", "must name a wind-up no other entry names"),
                    ValidationError.of("windUpElections[0].corporationId", "must be one of the corporations"),
                    ValidationError.of(
                            "windUpElections[2].corporations[1].windUp.subsidiaries",
                            "must be the wind-up's subsidiaries, in its order"));
        }

        @Test
        void refusesWindUpElectionsCorporateRules() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .investments(Money.of(600000))
                                            .investmentsCostBase(Money.of(400000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .instalments(InstalmentFrequency.MONTHLY)
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .build()))
                            .windUpElections(List.of(WindUpElections.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .corporations(List.of(CorporateTaxElections.builder()
                                            .id(CorporationId.of("holdco"))
                                            .instalments(InstalmentFrequency.QUARTERLY)
                                            .instalmentOption(InstalmentOption.ESTIMATED_TAX)
                                            .claims(CorporateTaxElections.Claimed.builder()
                                                    .foreignNonBusinessIncomeTaxDeducted(Money.of(100))
                                                    .build())
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of("corporations[0].estimatedTax", "must be given: option 1 pays by the estimate"),
                    ValidationError.of(
                            "windUpElections[0].corporations[0].claims.foreignNonBusinessIncomeTaxDeducted",
                            "must be at most the foreign non-business tax paid on the foreign income from property"),
                    ValidationError.of(
                            "windUpElections[0].corporations[0].instalments",
                            "must be the corporation's own where it gives it"));
        }

        @Test
        void refusesWindUpElectionsLeftOut() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .investments(Money.of(600000))
                                            .investmentsCostBase(Money.of(400000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .build()))
                            .windUpElections(List.of(WindUpElections.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .corporations(List.of(CorporateTaxElections.builder()
                                            .id(CorporationId.of("holdco"))
                                            .windUp(CorporateTaxElections.WindUp.builder()
                                                    .capitalDividendElected(Money.ZERO)
                                                    .build())
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "windUpElections[0]",
                            "must give every election the wind-up takes: ITA s. 89(14), ITA s. 184(3), ITA s. 84(2)(a), ITA s. 157(1), (1.1) and the province's Act"));
        }

        @Test
        void refusesWindUpElectionsNoFiling() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .investments(Money.of(600000))
                                            .investmentsCostBase(Money.of(400000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .build()))
                            .windUpElections(List.of(WindUpElections.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .fiftyPercentSolutionCapitalDividend(Money.of("1.23"))
                                    .corporations(List.of(CorporateTaxElections.builder()
                                            .id(CorporationId.of("holdco"))
                                            .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "windUpElections[0]",
                            "must name a wind-up the calculation files: a holding's corporation, or one no other holds, whole or at a holding's fiftyPercentSolutionCapitalDividend where it distributes"));
        }

        @Test
        void refusesWindUpHoldingNotListed() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(60)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.of(100), Money.ZERO, Money.ZERO, Money.ZERO))
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(200))
                                            .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                    .id(ShareClassId.of("common"))
                                                    .paidUpCapital(Money.of("0.02"))
                                                    .issuedShares(new BigDecimal("100"))
                                                    .build()))
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(PartyId.of("sam"))
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                            .shareClassId(ShareClassId.of("common"))
                                                            .shares(new BigDecimal("25"))
                                                            .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .payoutShare(Rate.of("0.25"))
                                    .sharesAdjustedCostBase(Money.ZERO)
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0]",
                            "must be listed among the corporation's windUp shareholders or otherShareholders, as its wind-up gives its shareClasses (s. 84(2): each class's payout and excess among its holders by their shares)"));
        }

        @Test
        void refusesWindUpShareholderWithoutItsCorporation() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(50)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .investments(Money.of(100000))
                                                    .investmentsCostBase(Money.of(40000))
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .investments(Money.of(40000))
                                                    .investmentsCostBase(Money.of(100000))
                                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("common"))
                                                            .paidUpCapital(Money.ZERO)
                                                            .build()))
                                                    .shareholders(List.of(
                                                            WindUpYear.Shareholder.builder()
                                                                    .corporationId(CorporationId.of("holdco"))
                                                                    .holdings(List.of(WindUpYear.Holding.builder()
                                                                            .shareClassId(ShareClassId.of("common"))
                                                                            .shares(new BigDecimal("1"))
                                                                            .adjustedCostBase(Money.ZERO)
                                                                            .build()))
                                                                    .build(),
                                                            WindUpYear.Shareholder.builder()
                                                                    .holdings(List.of(WindUpYear.Holding.builder()
                                                                            .shareClassId(ShareClassId.of("common"))
                                                                            .shares(new BigDecimal("1"))
                                                                            .adjustedCostBase(Money.ZERO)
                                                                            .build()))
                                                                    .build()))
                                                    .build())
                                            .build()))
                            .subsidiariesWoundUp(List.of(SubsidiaryWoundUp.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(140000))
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderCorporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("1"))
                                    .build()))
                            .build(),
                    ValidationError.of("corporations[1].windUp.shareholders[1].corporationId", "must not be null"));
        }

        @Test
        void refusesWindUpStatedCapitalBesideClasses() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
                                            .id(PersonId.of("alex"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(1000000))
                                            .statedCapital(Money.of(1200000))
                                            .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                    .id(ShareClassId.of("common"))
                                                    .paidUpCapital(Money.of(1000))
                                                    .issuedShares(new BigDecimal("1000"))
                                                    .build()))
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(PartyId.of("alex"))
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                            .shareClassId(ShareClassId.of("common"))
                                                            .shares(new BigDecimal("300"))
                                                            .build()))
                                                    .build()))
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.of(100000), Money.ZERO, Money.ZERO, Money.of(200000)))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("alex"))
                                    .corporationId(CorporationId.of("opco"))
                                    .sharesAdjustedCostBase(Money.of(300))
                                    .sharesFairMarketValue(Money.of(300000))
                                    .way(Way.DOUBLE_TAX)
                                    .redemption(Redemption.builder()
                                            .date(LocalDate.parse("2027-01-01"))
                                            .subsection83_2Elected(false)
                                            .affiliatedImmediatelyAfter(false)
                                            .build())
                                    .payoutShare(Rate.of("0.3"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "corporations[0].windUp.statedCapital",
                            "must be left out with shareClasses: theirs are the accounts"));
        }

        @Test
        void refusesYearBeforeFirstStoredTable() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2025))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2025-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .investments(Money.of(600000))
                                            .investmentsCostBase(Money.of(400000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .build()))
                            .build(),
                    ValidationError.of("year", "must be 2026 or later: no earlier year's figures are stored"));
        }
    }
}
