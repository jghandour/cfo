package com.jagsits.financial.estate;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.NeverBelow;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Asking;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.LossCarriedBackSearcher;
import com.jagsits.financial.estate.FinalReturnsFiler.FinalReturnFiling;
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
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class SharesAtDeathValidatorsPart1Test implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId CASEY = PersonId.of("casey");
    private static final PersonId CHILD = PersonId.of("child");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId NEWCO = CorporationId.of("newco");
    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREF = ShareClassId.of("pref");
    private static final PolicyId POL1 = PolicyId.of("pol-1");

    private static PersonalTaxRequest.Taxpayer deceased(PersonId id, LocalDate dateOfDeath) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .age(60)
                .province(Province.ON)
                .dateOfDeath(dateOfDeath)
                .build();
    }

    private static PersonalTaxRequest.Taxpayer living(PersonId id) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .age(60)
                .province(Province.ON)
                .build();
    }

    private static CorporateTaxYear woundUpCorp(CorporationId id) {
        return CorporateTaxYear.builder()
                .id(id)
                .name(id.value())
                .province(Province.ON)
                .windUp(WindUpYear.builder().cash(Money.of(100_000)).build())
                .build();
    }

    private static SharesAtDeathRequest baseRequest() {
        return SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))))
                        .build())
                .corporations(List.of(woundUpCorp(OPCO)))
                .holdings(List.of(
                        Holding.builder().holderId(ALEX).corporationId(OPCO).build()))
                .build();
    }

    private static SharesAtDeathRequest coupleRequest() {
        return SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .couple(true)
                        .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15")), living(SAM)))
                        .build())
                .corporations(List.of(woundUpCorp(OPCO)))
                .holdings(List.of(
                        Holding.builder().holderId(ALEX).corporationId(OPCO).build()))
                .build();
    }

    private static List<ValidationError> beanErrors(SharesAtDeathRequest request) {
        return SharesAtDeathTestUtils.validator().validate(request).stream()
                .map(ValidationError::of)
                .toList();
    }

    private static List<ValidationError> estateErrors(EstateIncomeTaxRequest request) {
        return EstateIncomeTaxTestUtils.VALIDATOR.validate(request).stream()
                .map(ValidationError::of)
                .toList();
    }

    private <T> List<ValidationError> runValidator(
            ConstraintValidator<?, T> validator, @Nullable T value, String defaultMessage) {
        var captured = new ArrayList<ValidationError>();
        var context = capturingContext(defaultMessage, captured);
        boolean valid = validator.isValid(value, context);
        assertThat(valid).isEqualTo(captured.isEmpty());
        return captured;
    }

    private <T> List<ValidationError> runValidator(ConstraintValidator<?, T> validator, @Nullable T value) {
        return runValidator(validator, value, "default");
    }

    private static ConstraintValidatorContext capturingContext(String defaultMessage, List<ValidationError> errors) {
        ConstraintValidatorContext[] self = new ConstraintValidatorContext[1];
        var params = new java.util.HashMap<String, Object>();
        InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "disableDefaultConstraintViolation" -> null;
            case "getDefaultConstraintMessageTemplate" -> defaultMessage;
            case "unwrap" -> ((Class<?>) args[0]).cast(self[0]);
            case "addMessageParameter" -> {
                params.put((String) args[0], args[1]);
                yield self[0];
            }
            case "buildConstraintViolationWithTemplate" -> {
                String msg = (String) args[0];
                for (var entry : params.entrySet()) {
                    msg = msg.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
                }
                params.clear();
                yield violationBuilder(msg, errors, self[0]);
            }
            default -> throw new UnsupportedOperationException(method.getName());
        };
        self[0] = (ConstraintValidatorContext) Proxy.newProxyInstance(
                HibernateConstraintValidatorContext.class.getClassLoader(),
                new Class<?>[] {HibernateConstraintValidatorContext.class},
                handler);
        return self[0];
    }

    private static ConstraintValidatorContext.ConstraintViolationBuilder violationBuilder(
            String message, List<ValidationError> errors, ConstraintValidatorContext context) {
        var nodes = new ArrayList<String>();
        InvocationHandler handler = new InvocationHandler() {
            @Override
            public @Nullable Object invoke(Object proxy, Method method, @Nullable Object[] args) {
                return switch (method.getName()) {
                    case "addPropertyNode" -> {
                        nodes.add((String) args[0]);
                        yield proxy(
                                ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderCustomizableContext
                                        .class,
                                this);
                    }
                    case "addContainerElementNode" -> {
                        nodes.add("");
                        yield proxy(
                                ConstraintValidatorContext.ConstraintViolationBuilder
                                        .ContainerElementNodeBuilderCustomizableContext.class,
                                this);
                    }
                    case "inIterable" -> proxy(method.getReturnType(), this);
                    case "atIndex", "atKey" -> {
                        int target = nodes.size() - 2;
                        nodes.set(target, nodes.get(target) + "[" + args[0] + "]");
                        yield proxy(method.getReturnType(), this);
                    }
                    case "addConstraintViolation" -> {
                        String path = String.join(
                                ".", nodes.stream().filter(s -> !s.isEmpty()).toList());
                        errors.add(ValidationError.of(path, message));
                        yield context;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            }
        };
        return proxy(ConstraintValidatorContext.ConstraintViolationBuilder.class, handler);
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }

    private NeverBelow failedNeverBelow() {
        var nb = new NeverBelow(Optimum.Shape.builder()
                .steepest(BigDecimal.ONE)
                .noise(WorkingMoney.ZERO)
                .build());
        nb.leastOver(
                c -> c.isZero() ? WorkingMoney.of(new BigDecimal("100")) : WorkingMoney.of(new BigDecimal("200")),
                Money.ZERO,
                Money.of(1),
                WorkingMoney.of(new BigDecimal("50")),
                10);
        assertThat(nb.failed()).isTrue();
        return nb;
    }

    @Nested
    class WindsUpTests {

        private final WindsUp.Validator validator = new WindsUp.Validator();

        @Test
        void handlesNullPresentAndMissingWindUp() {
            assertThat(runValidator(validator, null, "must not be null")).isEmpty();
            assertThat(runValidator(validator, woundUpCorp(OPCO), "must not be null"))
                    .isEmpty();

            var noWindUp = CorporateTaxYear.builder().id(OPCO).build();
            assertThat(runValidator(validator, noWindUp, "must not be null"))
                    .containsExactly(ValidationError.of("windUp", "must not be null"));

            var request = baseRequest().withCorporations(List.of(noWindUp));
            assertThat(beanErrors(request)).contains(ValidationError.of("corporations[0].windUp", "must not be null"));
        }
    }

    @Nested
    class WindsUpInTheFirstThreeYearsTests {

        private final WindsUpInTheFirstThreeYears.Validator validator = new WindsUpInTheFirstThreeYears.Validator();

        @Test
        void guardsAndRangeChecks() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withYear(null))).isEmpty();
            assertThat(runValidator(validator, baseRequest().withWindUpYear(null)))
                    .isEmpty();
            assertThat(runValidator(
                            validator, baseRequest().withWindUpYear(YEAR).withFinalReturns(null)))
                    .isEmpty();

            var before = baseRequest().withWindUpYear(Year.of(2025));
            assertThat(runValidator(validator, before, "default"))
                    .containsExactly(ValidationError.of("windUpYear", "default"));

            var tooLate = baseRequest().withWindUpYear(Year.of(2030));
            assertThat(runValidator(validator, tooLate, "default"))
                    .containsExactly(ValidationError.of("windUpYear", "default"));

            var jan1 = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-01-01"))))
                            .build())
                    .withWindUpYear(Year.of(2029));
            assertThat(beanErrors(jan1)).anySatisfy(e -> {
                assertThat(e.field()).isEqualTo("windUpYear");
                assertThat(e.message()).contains("January 1");
            });

            var validThird = baseRequest().withWindUpYear(Year.of(2029));
            assertThat(runValidator(validator, validThird)).isEmpty();
        }
    }

    @Nested
    class EstateYearHoldsTheWindUpTests {

        private final EstateYearHoldsTheWindUp.Validator validator = new EstateYearHoldsTheWindUp.Validator();

        @Test
        void guardsAndBoundaryChecks() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withYear(null))).isEmpty();
            assertThat(runValidator(validator, baseRequest().withFinalReturns(null)))
                    .isEmpty();

            var endBeforeWindUp = baseRequest()
                    .withWindUpYear(Year.of(2027))
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2026-12-31"))
                            .build()));
            assertThat(runValidator(validator, endBeforeWindUp, "default"))
                    .containsExactly(ValidationError.of("estates[0].taxYearEnd", "default"));

            var endAfterWindUpPlusOne = baseRequest()
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2028-05-31"))
                            .build()));
            assertThat(runValidator(validator, endAfterWindUpPlusOne, "default"))
                    .containsExactly(ValidationError.of("estates[0].taxYearEnd", "default"));

            var endBeforeDeath = baseRequest()
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2026-05-01"))
                            .build()));
            assertThat(runValidator(validator, endBeforeDeath, "default"))
                    .containsExactly(ValidationError.of("estates[0].taxYearEnd", "default"));

            var jan1AfterThird = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-01-01"))))
                            .build())
                    .withWindUpYear(Year.of(2028))
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2029-01-15"))
                            .build()));
            assertThat(runValidator(validator, jan1AfterThird, "default"))
                    .containsExactly(ValidationError.of("estates[0].taxYearEnd", "default"));
        }

        @Test
        void closingBeforeDeathNoDeathDateAndDefaultYearOutside() {
            var closingBeforeDeath = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2026-03-31"))))
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2026-12-31"))
                            .build()));
            assertThat(runValidator(validator, closingBeforeDeath))
                    .singleElement()
                    .satisfies(e -> {
                        assertThat(e.field()).isEqualTo("estates[0].taxYearEnd");
                        assertThat(e.message()).contains("2026-03-31");
                    });

            var noDeathValid = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(living(ALEX)))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2026-12-31"))
                            .build()));
            assertThat(runValidator(validator, noDeathValid)).isEmpty();

            var noDeathTooOld = noDeathValid
                    .withCorporations(List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2026-06-30"))))
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .taxYearEnd(LocalDate.parse("2027-06-30"))
                            .build()));
            assertThat(runValidator(validator, noDeathTooOld))
                    .singleElement()
                    .extracting(ValidationError::field)
                    .isEqualTo("estates[0].taxYearEnd");

            var defaultAfterThird = baseRequest()
                    .withWindUpYear(Year.of(2029))
                    .withCorporations(List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2029-12-31"))));
            assertThat(beanErrors(defaultAfterThird)).anySatisfy(e -> {
                assertThat(e.field()).isEqualTo("windUpYear");
                assertThat(e.message()).contains("closes after it");
            });

            var splitClosings = baseRequest()
                    .withWindUpYear(Year.of(2027))
                    .withCorporations(List.of(
                            woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2027-03-31")),
                            woundUpCorp(HOLDCO).withTaxYearEnd(LocalDate.parse("2027-12-31"))))
                    .withHoldings(List.of(
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .build()));
            assertThat(runValidator(validator, splitClosings)).singleElement().satisfies(e -> {
                assertThat(e.field()).isEqualTo("windUpYear");
                assertThat(e.message()).contains("2027-03-31");
            });
        }
    }

    @Nested
    class EstateFiscalPeriodsOnOneDayTests {

        private final EstateFiscalPeriodsOnOneDay.Validator validator =
                new EstateFiscalPeriodsOnOneDay.Validator(EstateIncomeTaxTestUtils.RULES);

        @Test
        void guardsSameDayDifferentDaysAndNullMaps() {
            assertThat(runValidator(validator, null)).isEmpty();

            var interVivos = EstateIncomeTaxRequest.builder()
                    .year(YEAR)
                    .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                    .build();
            assertThat(runValidator(validator, interVivos)).isEmpty();

            var oneDay = EstateIncomeTaxRequest.builder()
                    .year(YEAR)
                    .trustType(EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE)
                    .dateOfDeath(LocalDate.parse("2022-06-15"))
                    .taxYearEnd(LocalDate.parse("2026-12-31"))
                    .netCapitalLosses(Map.of(LocalDate.parse("2023-03-31"), Money.of(100)))
                    .nonCapitalLosses(Map.of(LocalDate.parse("2024-03-31"), Money.of(100)))
                    .build();
            assertThat(runValidator(validator, oneDay)).isEmpty();
            assertThat(estateErrors(oneDay)).noneMatch(e -> e.message().contains("fiscal periods ending on one day"));

            var twoDays = EstateIncomeTaxRequest.builder()
                    .year(YEAR)
                    .trustType(EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE)
                    .dateOfDeath(LocalDate.parse("2022-06-15"))
                    .taxYearEnd(LocalDate.parse("2026-12-31"))
                    .netCapitalLosses(Map.of(LocalDate.parse("2023-03-31"), Money.of(100)))
                    .nonCapitalLosses(Map.of(LocalDate.parse("2024-05-31"), Money.of(100)))
                    .build();
            assertThat(estateErrors(twoDays))
                    .filteredOn(e -> e.message().contains("fiscal periods ending on one day"))
                    .extracting(ValidationError::field)
                    .containsExactlyInAnyOrder("netCapitalLosses", "nonCapitalLosses");

            var nullNetCapital = EstateIncomeTaxRequest.builder()
                    .year(YEAR)
                    .trustType(EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE)
                    .dateOfDeath(LocalDate.parse("2022-06-15"))
                    .taxYearEnd(LocalDate.parse("2026-12-31"))
                    .nonCapitalLosses(Map.of(LocalDate.parse("2023-03-31"), Money.of(100)))
                    .minimumTaxCarriedForward(Map.of(LocalDate.parse("2024-05-31"), Money.of(100)))
                    .build()
                    .withNetCapitalLosses(null);
            assertThat(runValidator(validator, nullNetCapital, "msg"))
                    .containsExactlyInAnyOrder(
                            ValidationError.of("nonCapitalLosses", "msg"),
                            ValidationError.of("minimumTaxCarriedForward", "msg"));
        }
    }

    @Nested
    class EstateGiftsWithinDonationsTests {

        private final EstateGiftsWithinDonations.Validator validator = new EstateGiftsWithinDonations.Validator();

        @Test
        void nullGuardsAndViolations() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withEstates(null))).isEmpty();

            var nullEstateFields = baseRequest()
                    .withEstates(Arrays.asList(
                            null,
                            Estate.builder().deceasedId(null).build(),
                            Estate.builder().deceasedId(ALEX).build().withDonations(null),
                            Estate.builder().deceasedId(ALEX).build().withDonationsClaimedInYearBefore(null)));
            assertThat(runValidator(validator, nullEstateFields)).isEmpty();

            assertThat(runValidator(validator, baseRequest().withHoldings(null)))
                    .isEmpty();
            assertThat(runValidator(validator, baseRequest().withFinalReturns(null)))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withFinalReturns(
                                            baseRequest().getFinalReturns().withPeople(null))))
                    .isEmpty();

            var nullPeopleFields = baseRequest()
                    .withFinalReturns(baseRequest()
                            .getFinalReturns()
                            .withPeople(Arrays.asList(
                                    null,
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withEstateGifts(null))));
            assertThat(runValidator(validator, nullPeopleFields)).isEmpty();

            var overLimits = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withEstateGifts(Money.of(600))))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(500))
                            .donationsClaimedInYearBefore(Money.of(600))
                            .donationsClaimed(Money.of(100))
                            .build()));
            assertThat(beanErrors(overLimits))
                    .contains(
                            ValidationError.of(
                                    "estates[0].donationsClaimedInYearBefore", "must not be more than donations"),
                            ValidationError.of(
                                    "estates[0].donationsClaimed",
                                    "must not be more than donations less donationsClaimedInYearBefore"),
                            ValidationError.of(
                                    "finalReturns.people[0].estateGifts",
                                    "must not be more than the estate's donations less its"
                                            + " donationsClaimedInYearBefore"));
        }
    }

    @Nested
    class ValidShareRatioTests {

        private final ValidShareRatio.Validator validator = new ValidShareRatio.Validator();

        @Test
        void nullGuardsAndAllRatioCombinations() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withFixedClaims(null)
                                    .withHoldings(null)
                                    .withOtherHoldings(null)))
                    .isEmpty();

            var classed = FixedClaim.builder()
                    .id("c1")
                    .corporationId(OPCO)
                    .shareClassId(PREF)
                    .build();
            var nullElements = baseRequest()
                    .withFixedClaims(Arrays.asList(
                            null,
                            FixedClaim.builder().id(null).corporationId(OPCO).build(),
                            classed))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .build()
                                    .withFixedClaimShares(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .build()
                                    .withFixedClaimShares(Arrays.asList(
                                            null,
                                            FixedClaimShare.builder()
                                                    .claimId("c1")
                                                    .build()))))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .build()));
            assertThat(runValidator(validator, nullElements)).isEmpty();

            var invalid = baseRequest()
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .shares(BigDecimal.TEN)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .issuedShares(BigDecimal.TEN)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.ONE)
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("unclassed")
                                            .shares(BigDecimal.TEN)
                                            .issuedShares(BigDecimal.ONE)
                                            .build()))
                                    .build()))
                    .withOtherHoldings(List.of(
                            OtherHolding.builder().corporationId(OPCO).build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .issuedShares(BigDecimal.TEN)
                                    .build()));
            var errors = runValidator(validator, invalid);
            assertThat(errors)
                    .contains(
                            ValidationError.of("holdings[0].shares", "must be given with issuedShares"),
                            ValidationError.of("holdings[1].issuedShares", "must be given with shares"),
                            ValidationError.of(
                                    "holdings[1].payoutShare", "cannot be given with shares and issuedShares"),
                            ValidationError.of(
                                    "holdings[2].payoutShare", "cannot be given with shares and issuedShares"),
                            ValidationError.of("holdings[2].shares", "cannot exceed issuedShares"),
                            ValidationError.of("holdings[2].fixedClaimShares[0].shares", "cannot exceed issuedShares"),
                            ValidationError.of(
                                    "otherHoldings[0].payoutShare", "must give payoutShare or shares and issuedShares"),
                            ValidationError.of("otherHoldings[1].issuedShares", "must be given with shares"));
            assertThat(errors).noneMatch(e -> e.field().equals("otherHoldings[1].payoutShare"));
        }
    }

    @Nested
    class HoldersDieInTheYearTests {

        private final HoldersDieInTheYear.Validator validator = new HoldersDieInTheYear.Validator();

        @Test
        void guardsUnknownAndDuplicateHoldersAndEstates() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withHoldings(null)))
                    .isEmpty();
            assertThat(runValidator(validator, baseRequest().withFinalReturns(null)))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withFinalReturns(
                                            baseRequest().getFinalReturns().withPeople(null))))
                    .isEmpty();

            var noCorpsNoEstates = baseRequest()
                    .withCorporations(null)
                    .withEstates(null)
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(null).corporationId(OPCO).build(),
                            Holding.builder().holderId(ALEX).corporationId(null).build(),
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build()));
            assertThat(runValidator(validator, noCorpsNoEstates))
                    .containsExactly(
                            ValidationError.of("holdings[3].corporationId", "must be one of the corporations"));

            var complex = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .build()
                            .withPeople(
                                    Arrays.asList(null, living(ALEX), deceased(SAM, LocalDate.parse("2026-06-15")))))
                    .withCorporations(List.of(woundUpCorp(OPCO), woundUpCorp(HOLDCO)))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(null).corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(CASEY)
                                    .corporationId(OPCO)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .way(Way.DOUBLE_TAX)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .way(Way.LOSS_CARRY_BACK)
                                    .build()))
                    .withEstates(Arrays.asList(
                            null,
                            Estate.builder().deceasedId(null).build(),
                            Estate.builder().deceasedId(CHILD).build(),
                            Estate.builder().deceasedId(ALEX).build(),
                            Estate.builder().deceasedId(ALEX).build()));
            var errors = runValidator(validator, complex, "must not be null");
            assertThat(errors)
                    .contains(
                            ValidationError.of("holdings[2].holderId", "must be one of finalReturns' people"),
                            ValidationError.of("finalReturns.people[1].dateOfDeath", "must not be null"),
                            ValidationError.of("holdings[4].way", "must be the same for each of the holder's holdings"),
                            ValidationError.of("holdings[4].corporationId", "is already held by this holder"),
                            ValidationError.of("estates[2].deceasedId", "must be one of the holdings' holders"),
                            ValidationError.of("estates[4].deceasedId", "is already given"));
            assertThat(errors.stream()
                            .filter(e -> e.field().equals("finalReturns.people[1].dateOfDeath"))
                            .count())
                    .isEqualTo(1);

            var spouseOnlyHolding = coupleRequest()
                    .withCorporations(List.of())
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(SUBCO)
                            .passesTo(PassesTo.SPOUSE)
                            .build()))
                    .withEstates(List.of(Estate.builder().deceasedId(ALEX).build()));
            assertThat(runValidator(validator, spouseOnlyHolding))
                    .containsExactly(
                            ValidationError.of("estates[0].deceasedId", "must be one of the holdings' holders"));
        }
    }

    @Nested
    class ValidCorporationsTests {

        private final ValidCorporations.Validator validator = new ValidCorporations.Validator();

        @Test
        void guardsAtDeathPoliciesNullListsCyclesAndOutsideGroups() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withCorporations(null)))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withCorporations(List.of(
                                            CorporateTaxYear.builder().id(null).build()))))
                    .isEmpty();

            var atDeathNullYear = AtDeath.builder()
                    .windUpYear(null)
                    .corporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder().build().withLifeInsurancePolicies(null))))
                    .build();
            assertThat(runValidator(validator, baseRequest().withAtDeath(atDeathNullYear)))
                    .isEmpty();

            var atDeathWithPolicy = AtDeath.builder()
                    .windUpYear(YEAR)
                    .corporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .lifeInsurancePolicies(List.of(WindUpYear.LifeInsurancePolicy.builder()
                                            .cashSurrenderValue(Money.of(100))
                                            .adjustedCostBasis(Money.of(50))
                                            .build()))
                                    .build())))
                    .build()
                    .withOutsideAssociates(null);
            assertThat(runValidator(validator, baseRequest().withHoldings(null).withAtDeath(atDeathWithPolicy)))
                    .contains(ValidationError.of(
                            "atDeath.corporations[0].windUp.lifeInsurancePolicies",
                            "must be left out: a corporation's policies immediately before the death are the"
                                    + " request's lifeInsurancePolicies[]"));

            // Cycle of two non-holding corporations A <-> B plus null/id-less holdings
            var corpA = woundUpCorp(HOLDCO)
                    .withWindUp(WindUpYear.builder()
                            .subsidiaries(List.of(Subsidiary.builder()
                                    .corporationId(SUBCO)
                                    .payoutShare(Rate.ONE)
                                    .build()))
                            .build());
            var corpB = woundUpCorp(SUBCO)
                    .withWindUp(WindUpYear.builder()
                            .subsidiaries(List.of(Subsidiary.builder()
                                    .corporationId(HOLDCO)
                                    .payoutShare(Rate.ONE)
                                    .build()))
                            .build());
            var withCycle = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO), corpA, corpB))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(ALEX).corporationId(null).build(),
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build()));
            assertThat(runValidator(validator, withCycle)).isNotEmpty();

            // withOutsideGroups: sibling blank/non-blank, outsideAssociates null/blank/non-blank,
            // two group members sharing the same associatedGroup, one without group, one in an external-free group,
            // one with own outsideAssociates
            var sub3Id = CorporationId.of("sub3");
            var parent = woundUpCorp(OPCO)
                    .withAssociatedGroup("grp")
                    .withWindUp(WindUpYear.builder()
                            .subsidiaries(List.of(
                                    Subsidiary.builder()
                                            .corporationId(SUBCO)
                                            .payoutShare(Rate.ONE)
                                            .build(),
                                    Subsidiary.builder()
                                            .corporationId(NEWCO)
                                            .payoutShare(Rate.ONE)
                                            .build(),
                                    Subsidiary.builder()
                                            .corporationId(sub3Id)
                                            .payoutShare(Rate.ONE)
                                            .build()))
                            .build());
            var sub1 = woundUpCorp(SUBCO).withAssociatedGroup("grp");
            var sub2 = woundUpCorp(NEWCO);
            var sub3 = woundUpCorp(sub3Id).withAssociatedGroup("solo");
            var siblingBlank = woundUpCorp(HOLDCO).withAssociatedGroup("   ");
            var siblingAlready = woundUpCorp(CorporationId.of("other"))
                    .withAssociatedGroup("own")
                    .withOutsideAssociates(OutsideAssociates.builder().build());
            var outsideGroupsReq = baseRequest()
                    .withCorporations(List.of(parent, sub1, sub2, sub3, siblingBlank, siblingAlready))
                    .withOutsideAssociates(Arrays.asList(
                            null,
                            OutsideAssociate.builder()
                                    .corporationId(CorporationId.of("ext1"))
                                    .associatedGroup(null)
                                    .build(),
                            OutsideAssociate.builder()
                                    .corporationId(CorporationId.of("ext2"))
                                    .associatedGroup("  ")
                                    .build(),
                            OutsideAssociate.builder()
                                    .corporationId(CorporationId.of("ext3"))
                                    .associatedGroup("grp")
                                    .build()));
            assertThat(runValidator(validator, outsideGroupsReq)).isEmpty();
        }
    }

    @Nested
    class ValidRedemptionsTests {

        private final ValidRedemptions.Validator validator = new ValidRedemptions.Validator();

        private Redemption redemption(LocalDate date) {
            return Redemption.builder()
                    .date(date)
                    .affiliatedImmediatelyAfter(false)
                    .build();
        }

        @Test
        void guardsOneDayDateAndDifferentDeceased() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withHoldings(null)))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withCorporations(List.of(
                                            CorporateTaxYear.builder().id(null).build()))))
                    .isEmpty();
            assertThat(runValidator(validator, baseRequest().withHoldings(Collections.singletonList(null))))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withHoldings(List.of(Holding.builder()
                                            .holderId(null)
                                            .corporationId(OPCO)
                                            .build()))))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withHoldings(List.of(Holding.builder()
                                            .holderId(ALEX)
                                            .corporationId(null)
                                            .build()))))
                    .isEmpty();

            // One-day corporation year matching redemption date (onItsOneDay == true) and non-redeeming second deceased
            var oneDayCorp = woundUpCorp(OPCO)
                    .withTaxYearStart(LocalDate.parse("2026-01-01"))
                    .withTaxYearEnd(LocalDate.parse("2026-01-01"));
            var oneDayReq = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15")),
                                    deceased(SAM, LocalDate.parse("2026-06-15"))))
                            .build())
                    .withCorporations(List.of(oneDayCorp, woundUpCorp(HOLDCO)))
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .redemption(redemption(LocalDate.parse("2026-01-01")))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(HOLDCO)
                                    .build()));
            assertThat(runValidator(validator, oneDayReq)).isEmpty();

            // taxYearStart matches date but taxYearEnd does not (onItsOneDay L263 false)
            var mismatchEnd = oneDayReq.withCorporations(
                    List.of(oneDayCorp.withTaxYearEnd(LocalDate.parse("2026-12-31")), woundUpCorp(HOLDCO)));
            assertThat(runValidator(validator, mismatchEnd))
                    .containsExactly(
                            ValidationError.of("holdings[0].redemption.date", ValidRedemptions.Validator.DATE));

            // taxYearStart absent and date != closingDay + 1 (onItsOneDay L262 false)
            var noStart = oneDayReq.withCorporations(
                    List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2026-06-30")), woundUpCorp(HOLDCO)));
            assertThat(runValidator(
                            validator,
                            noStart.withHoldings(List.of(Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .redemption(redemption(LocalDate.parse("2026-06-30")))
                                    .build()))))
                    .containsExactly(
                            ValidationError.of("holdings[0].redemption.date", ValidRedemptions.Validator.DATE));

            // Null date, missing corp year, null windUpYear, and taxYearEnd in another year (inTheYear == false)
            var nullDateAndYear = baseRequest()
                    .withYear(null)
                    .withCorporations(List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2025-12-31"))))
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .redemption(redemption(null))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(SUBCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .redemption(redemption(LocalDate.parse("2026-07-01")))
                                    .build()));
            assertThat(runValidator(validator, nullDateAndYear)).isEmpty();

            var outOfYear = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2025-12-31"))))
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .payoutShare(Rate.of("0.5"))
                            .redemption(redemption(LocalDate.parse("2026-07-01")))
                            .build()));
            assertThat(runValidator(validator, outOfYear)).isEmpty();
        }

        @Test
        void refusalReasonsAndCorporateLinks() {
            var base = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2026-06-30"))));
            var okDate = LocalDate.parse("2026-07-01");

            // TO_THE_SPOUSE + FIFTY_PERCENT_SOLUTION + LINE_100 + DISTRIBUTIONS + ELIGIBLE_ELECTED
            var spouseRedeem = base.withHoldings(List.of(Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .passesTo(PassesTo.SPOUSE)
                    .way(Way.FIFTY_PERCENT_SOLUTION)
                    .fiftyPercentSolutionCapitalDividend(Money.of(10))
                    .distributions(Distributions.builder().build())
                    .redemption(Redemption.builder()
                            .date(okDate)
                            .affiliatedImmediatelyAfter(false)
                            .subsection83_2Elected(true)
                            .eligibleDividendDesignated(Money.of(10))
                            .build())
                    .build()));
            assertThat(runValidator(validator, spouseRedeem))
                    .contains(
                            ValidationError.of("holdings[0].way", ValidRedemptions.Validator.FIFTY_PERCENT_SOLUTION),
                            ValidationError.of(
                                    "holdings[0].fiftyPercentSolutionCapitalDividend",
                                    ValidRedemptions.Validator.LINE_100),
                            ValidationError.of("holdings[0].redemption", ValidRedemptions.Validator.TO_THE_SPOUSE),
                            ValidationError.of("holdings[0].distributions", ValidRedemptions.Validator.DISTRIBUTIONS),
                            ValidationError.of(
                                    "holdings[0].redemption.eligibleDividendDesignated",
                                    ValidRedemptions.Validator.ELIGIBLE_ELECTED));

            // PIPELINE via pipeline field and via Way.PIPELINE
            var withPipelineField = base.withHoldings(List.of(Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .payoutShare(Rate.of("0.5"))
                    .pipeline(Holding.Pipeline.builder()
                            .purchaserCorporationId(NEWCO)
                            .distributedOnWindingUp(false)
                            .build())
                    .redemption(redemption(okDate))
                    .build()));
            assertThat(runValidator(validator, withPipelineField))
                    .containsExactly(ValidationError.of("holdings[0].redemption", ValidRedemptions.Validator.PIPELINE));

            var withPipelineWay = base.withHoldings(List.of(Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .payoutShare(Rate.of("0.5"))
                    .way(Way.PIPELINE)
                    .redemption(redemption(okDate))
                    .build()));
            assertThat(runValidator(validator, withPipelineWay))
                    .containsExactly(ValidationError.of("holdings[0].redemption", ValidRedemptions.Validator.PIPELINE));

            // TWO_DECEASED
            var twoRedeemed = base.withHoldings(List.of(
                    Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .payoutShare(Rate.of("0.5"))
                            .redemption(redemption(okDate))
                            .build(),
                    Holding.builder()
                            .holderId(SAM)
                            .corporationId(OPCO)
                            .payoutShare(Rate.of("0.5"))
                            .redemption(redemption(okDate))
                            .build()));
            assertThat(runValidator(validator, twoRedeemed))
                    .contains(ValidationError.of("holdings[0].redemption", ValidRedemptions.Validator.TWO_DECEASED));

            // WOUND_UP_TOO
            var woundUpToo = base.withHoldings(List.of(
                    Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .payoutShare(Rate.of("0.5"))
                            .redemption(redemption(okDate))
                            .build(),
                    Holding.builder()
                            .holderId(SAM)
                            .corporationId(OPCO)
                            .payoutShare(Rate.of("0.5"))
                            .build()));
            assertThat(runValidator(validator, woundUpToo))
                    .containsExactly(
                            ValidationError.of("holdings[0].redemption", ValidRedemptions.Validator.WOUND_UP_TOO));

            // WHOLE
            var whole = base.withHoldings(List.of(Holding.builder()
                    .holderId(ALEX)
                    .corporationId(OPCO)
                    .redemption(redemption(okDate))
                    .build()));
            assertThat(runValidator(validator, whole))
                    .containsExactly(ValidationError.of("holdings[0].redemption", ValidRedemptions.Validator.WHOLE));

            // HOLDING_CORPORATION & HELD_BY_A_CORPORATION via subsidiaries (incl. null id), shareholders, otherHoldings
            var parent = woundUpCorp(HOLDCO)
                    .withTaxYearEnd(LocalDate.parse("2026-06-30"))
                    .withWindUp(WindUpYear.builder()
                            .subsidiaries(List.of(
                                    Subsidiary.builder().corporationId(SUBCO).build(),
                                    Subsidiary.builder().corporationId(null).build()))
                            .build());
            var sub = woundUpCorp(SUBCO)
                    .withTaxYearEnd(LocalDate.parse("2026-06-30"))
                    .withWindUp(WindUpYear.builder()
                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                    .corporationId(HOLDCO)
                                    .build()))
                            .build());
            var linked = baseRequest()
                    .withCorporations(
                            List.of(parent, sub, woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2026-06-30"))))
                    .withOtherHoldings(Arrays.asList(
                            null,
                            OtherHolding.builder().corporationId(null).build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .build(),
                            OtherHolding.builder()
                                    .corporationId(OPCO)
                                    .holderCorporationId(NEWCO)
                                    .payoutShare(Rate.of("0.2"))
                                    .build()))
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .redemption(redemption(okDate))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(SUBCO)
                                    .payoutShare(Rate.of("0.5"))
                                    .redemption(redemption(okDate))
                                    .build(),
                            Holding.builder()
                                    .holderId(CASEY)
                                    .corporationId(OPCO)
                                    .payoutShare(Rate.of("0.3"))
                                    .redemption(redemption(okDate))
                                    .build()));
            assertThat(runValidator(validator, linked))
                    .containsExactlyInAnyOrder(
                            ValidationError.of(
                                    "holdings[0].redemption", ValidRedemptions.Validator.HOLDING_CORPORATION),
                            ValidationError.of(
                                    "holdings[1].redemption", ValidRedemptions.Validator.HELD_BY_A_CORPORATION),
                            ValidationError.of(
                                    "holdings[2].redemption", ValidRedemptions.Validator.HELD_BY_A_CORPORATION));

            // Direct refused() call with a null element in subsidiaries (L245)
            var withNullSub = base.withCorporations(List.of(woundUpCorp(OPCO)
                            .withTaxYearEnd(LocalDate.parse("2026-06-30"))
                            .withWindUp(
                                    WindUpYear.builder().build().withSubsidiaries(Collections.singletonList(null)))))
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .payoutShare(Rate.of("0.5"))
                            .redemption(redemption(okDate))
                            .build()));
            assertThat(ValidRedemptions.Validator.refused(withNullSub))
                    .containsExactly(ValidationError.of(
                            "holdings[0].redemption", ValidRedemptions.Validator.HOLDING_CORPORATION));
        }
    }

    @Nested
    class SharesToTheSpouseTests {

        private final SharesToTheSpouse.Validator validator = new SharesToTheSpouse.Validator();

        @Test
        void helperNullGuardsAndSpouseOf() {
            var req = coupleRequest();
            assertThat(SharesToTheSpouse.Validator.spouseRefused(
                            req,
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build()))
                    .isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseRefused(
                            req,
                            Holding.builder()
                                    .holderId(null)
                                    .corporationId(OPCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build()))
                    .isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseRefused(
                            req,
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(null)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build()))
                    .isEmpty();

            assertThat(SharesToTheSpouse.Validator.spouseOf(null, ALEX)).isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseOf(
                            req.getFinalReturns().withPeople(null), ALEX))
                    .isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseOf(
                            req.getFinalReturns().withPeople(Arrays.asList(null, living(SAM))), ALEX))
                    .isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseOf(
                            req.getFinalReturns().withPeople(List.of(living(null), living(SAM))), ALEX))
                    .isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseOf(baseRequest().getFinalReturns(), ALEX))
                    .isEmpty();
            assertThat(SharesToTheSpouse.Validator.spouseOf(req.getFinalReturns(), ALEX))
                    .contains(SAM);

            var withNullAtDeathCorp = req.withAtDeath(AtDeath.builder()
                    .windUpYear(YEAR)
                    .build()
                    .withCorporations(Arrays.asList(null, woundUpCorp(HOLDCO), woundUpCorp(OPCO))));
            assertThat(SharesToTheSpouse.Validator.asStood(
                            withNullAtDeathCorp,
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build()))
                    .isPresent();

            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, req.withHoldings(null))).isEmpty();
            assertThat(runValidator(validator, req.withFinalReturns(null))).isEmpty();
        }

        @Test
        void passesToRefusalsR1DedupAndEstateFields() {
            var badPasses = baseRequest()
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(null).corporationId(OPCO).build(),
                            Holding.builder().holderId(ALEX).corporationId(null).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .passesTo(PassesTo.SUCCESSOR)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .subsection70_5ElectedShares(BigDecimal.ONE)
                                    .vestedIndefeasibly(false)
                                    .residentInCanadaImmediatelyBeforeDeath(true)
                                    .spouseResidentInCanadaImmediatelyBeforeDeath(true)
                                    .electedSharesCapitalDividendsReceived(Money.of(10))
                                    .electedSharesTaxableDividendsReceived(Money.of(10))
                                    .shareClassId(COMMON)
                                    .build()));
            var errors = runValidator(validator, badPasses);
            assertThat(errors)
                    .extracting(ValidationError::field)
                    .contains(
                            "holdings[3].passesTo",
                            "holdings[4].passesTo",
                            "holdings[4].subsection70_5ElectedShares",
                            "holdings[4].vestedIndefeasibly",
                            "holdings[4].residentInCanadaImmediatelyBeforeDeath",
                            "holdings[4].spouseResidentInCanadaImmediatelyBeforeDeath",
                            "holdings[4].electedSharesCapitalDividendsReceived",
                            "holdings[4].electedSharesTaxableDividendsReceived",
                            "holdings[4].shareClassId");

            // R1 dedup: refused SPOUSE holding (no spouse) with duplicate shareClassId (named by R0 & R1)
            // and vestedIndefeasibly = false (named only by R1)
            var refusedDuplicate = baseRequest()
                    .withCorporations(List.of())
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(COMMON)
                                    .sharesFairMarketValue(Money.of(100))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(COMMON)
                                    .vestedIndefeasibly(false)
                                    .sharesFairMarketValue(Money.of(100))
                                    .build()));
            var r1Errors = runValidator(validator, refusedDuplicate);
            assertThat(r1Errors)
                    .contains(ValidationError.of("holdings[1].vestedIndefeasibly", SharesToTheSpouse.NO_ROLLOVER));
            assertThat(r1Errors.stream()
                            .filter(e -> e.field().equals("holdings[1].shareClassId"))
                            .count())
                    .isEqualTo(1);

            // woundUp with null corporations + estate holding of same corp, and spouse dying in request
            var woundUpViaHolding = coupleRequest()
                    .withCorporations(null)
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .sharesFairMarketValue(Money.of(100))
                                    .build()));
            assertThat(runValidator(validator, woundUpViaHolding)).anySatisfy(e -> {
                assertThat(e.field()).isEqualTo("holdings[2].passesTo");
                assertThat(e.message()).contains("send it on a request of its own");
            });

            var spouseAlsoDies = coupleRequest()
                    .withCorporations(Collections.singletonList(null))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .sharesFairMarketValue(Money.of(100))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(HOLDCO)
                                    .build()));
            assertThat(runValidator(validator, spouseAlsoDies)).anySatisfy(e -> {
                assertThat(e.field()).isEqualTo("holdings[1].passesTo");
                assertThat(e.message()).contains("send each death on its own request");
            });
        }

        @Test
        void oldShareDividendsRequireOldCostOnSpouseHoldingsAndAreRefusedOnEstateHoldings() {
            var estateWithOldShares = baseRequest()
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .oldShareCapitalDividendsReceived(Money.of(100))
                                    .oldShareTaxableDividendsReceived(Money.of(50))
                                    .oldShareAdjustedCostBase(Money.of(200))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .build()
                                    .withOldShareCapitalDividendsReceived(null)
                                    .withOldShareTaxableDividendsReceived(null)));
            assertThat(runValidator(validator, estateWithOldShares))
                    .extracting(ValidationError::field)
                    .containsExactlyInAnyOrder(
                            "holdings[0].oldShareCapitalDividendsReceived",
                            "holdings[0].oldShareTaxableDividendsReceived",
                            "holdings[0].oldShareAdjustedCostBase");

            var spouseOldShareChecks = coupleRequest()
                    .withCorporations(List.of())
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c1"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .sharesFairMarketValue(Money.of(100))
                                    .oldShareCapitalDividendsReceived(Money.of(50))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c2"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .sharesFairMarketValue(Money.of(100))
                                    .oldShareTaxableDividendsReceived(Money.of(25))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c3"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .sharesFairMarketValue(Money.of(100))
                                    .oldShareCapitalDividendsReceived(Money.of(50))
                                    .oldShareTaxableDividendsReceived(Money.of(25))
                                    .oldShareAdjustedCostBase(Money.of(100))
                                    .build()));
            assertThat(runValidator(validator, spouseOldShareChecks))
                    .extracting(ValidationError::field)
                    .containsExactlyInAnyOrder(
                            "holdings[0].oldShareAdjustedCostBase", "holdings[1].oldShareAdjustedCostBase");
        }

        @Test
        void leftOutElectedDividendsResidenceAndValuedListed() {
            var nullFieldsLeftOut = coupleRequest()
                    .withCorporations(List.of())
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(SUBCO)
                            .passesTo(PassesTo.SPOUSE)
                            .sharesFairMarketValue(Money.of(100))
                            .build()
                            .withFixedClaimShares(null)
                            .withWindUpHolderIds(null)
                            .withCapitalDividendsReceivedByTheEstate(null)
                            .withTaxableDividendsReceivedByTheEstate(Money.of(10))));
            assertThat(runValidator(validator, nullFieldsLeftOut))
                    .containsExactly(ValidationError.of(
                            "holdings[0].taxableDividendsReceivedByTheEstate", SharesToTheSpouse.NOT_THE_ESTATES));

            var electedChecks = coupleRequest()
                    .withCorporations(List.of())
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c0"))
                                    .sharesFairMarketValue(Money.of(100))
                                    .electedSharesCapitalDividendsReceived(Money.of(10))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c1"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .subsection70_5ElectedShares(BigDecimal.ZERO)
                                    .electedSharesCapitalDividendsReceived(Money.of(10))
                                    .sharesFairMarketValue(Money.of(100))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c2"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .subsection70_5ElectedShares(BigDecimal.valueOf(5))
                                    .electedSharesCapitalDividendsReceived(Money.of(10))
                                    .sharesFairMarketValue(Money.of(100))
                                    .build()
                                    .withCapitalDividendsReceived(null),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c3"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .subsection70_5ElectedShares(BigDecimal.TEN)
                                    .capitalDividendsReceived(Money.of(100))
                                    .electedSharesCapitalDividendsReceived(Money.of(50))
                                    .sharesFairMarketValue(Money.of(100))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("c4"))
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .subsection70_5ElectedShares(BigDecimal.TEN)
                                    .capitalDividendsReceived(Money.of(100))
                                    .electedSharesCapitalDividendsReceived(Money.of(100))
                                    .sharesFairMarketValue(Money.of(100))
                                    .spouseResidentInCanadaImmediatelyBeforeDeath(false)
                                    .build()));
            assertThat(runValidator(validator, electedChecks))
                    .contains(
                            ValidationError.of(
                                    "holdings[0].electedSharesCapitalDividendsReceived",
                                    "must be left out: no share is elected"),
                            ValidationError.of(
                                    "holdings[1].electedSharesCapitalDividendsReceived",
                                    "must be left out: no share is elected"),
                            ValidationError.of(
                                    "holdings[3].electedSharesCapitalDividendsReceived",
                                    "must be the holding's capitalDividendsReceived: every share is elected"),
                            ValidationError.of(
                                    "holdings[4].spouseResidentInCanadaImmediatelyBeforeDeath",
                                    "one death, one residence: must be as on the deceased's first holding passing to"
                                            + " the spouse"));

            // valued() with !givesItsCorporations()
            var badCorps = coupleRequest()
                    .withCorporations(List.of())
                    .withAtDeath(AtDeath.builder()
                            .windUpYear(YEAR)
                            .corporations(
                                    List.of(CorporateTaxYear.builder().id(null).build()))
                            .build())
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(SUBCO)
                            .passesTo(PassesTo.SPOUSE)
                            .build()));
            assertThat(runValidator(validator, badCorps)).isEmpty();

            // valued() & listed() with shareClasses and otherShareholders
            var classedCorp = woundUpCorp(SUBCO)
                    .withWindUp(WindUpYear.builder()
                            .shareClasses(List.of(
                                    WindUpYear.ClassOfShares.builder()
                                            .id(COMMON)
                                            .issuedShares(BigDecimal.TEN)
                                            .build(),
                                    WindUpYear.ClassOfShares.builder()
                                            .id(PREF)
                                            .issuedShares(BigDecimal.TEN)
                                            .build()))
                            .otherShareholders(List.of(
                                    WindUpYear.OtherShareholder.builder()
                                            .holderId(null)
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .build(),
                                    WindUpYear.OtherShareholder.builder()
                                            .holderId(ALEX)
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                    .shareClassId(COMMON)
                                                    .shares(BigDecimal.TEN)
                                                    .build()))
                                            .build()))
                            .build());
            var classedReq = coupleRequest()
                    .withCorporations(List.of())
                    .withAtDeath(AtDeath.builder()
                            .windUpYear(YEAR)
                            .corporations(List.of(classedCorp))
                            .build())
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(ShareClassId.of("unknown"))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(PREF)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .shareClassId(COMMON)
                                    .shares(BigDecimal.valueOf(5))
                                    .issuedShares(BigDecimal.TEN)
                                    .build()));
            assertThat(runValidator(validator, classedReq))
                    .contains(
                            ValidationError.of(
                                    "holdings[0].shareClassId",
                                    "must not be null: the corporation's wind-up gives its share classes"),
                            ValidationError.of(
                                    "holdings[1].shareClassId",
                                    "must name one of the corporation's windUp.shareClasses"),
                            ValidationError.of(
                                    "holdings[2].shareClassId",
                                    "must be a class the corporation's windUp.otherShareholders as it stood list the"
                                            + " deceased's shares of"),
                            ValidationError.of(
                                    "holdings[3].shares",
                                    "must be the deceased's shares of the class in the corporation's"
                                            + " windUp.otherShareholders as it stood"));
        }
    }

    @Nested
    class PoliciesAtDeathTests {

        private final PoliciesAtDeath.Validator validator = new PoliciesAtDeath.Validator();

        @Test
        void atDeathGuardsDuplicateCorpsShareholdersAndClosedSince() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withCorporations(null)))
                    .isEmpty();
            assertThat(runValidator(validator, baseRequest().withFinalReturns(null)))
                    .isEmpty();

            var twoDeceased = PersonalTaxRequest.builder()
                    .year(YEAR)
                    .couple(true)
                    .people(List.of(
                            deceased(ALEX, LocalDate.parse("2026-06-15")),
                            deceased(SAM, LocalDate.parse("2026-08-15"))))
                    .build();

            // atDeath with deceasedId set, empty corporations, windUpYear null, and atDeaths with null/unknown/dup
            var atDeathIssues = baseRequest()
                    .withYear(null)
                    .withFinalReturns(twoDeceased)
                    .withAtDeath(
                            AtDeath.builder().deceasedId(ALEX).windUpYear(null).build())
                    .withAtDeaths(List.of(
                            AtDeath.builder().deceasedId(null).windUpYear(YEAR).build(),
                            AtDeath.builder().deceasedId(CASEY).windUpYear(YEAR).build(),
                            AtDeath.builder()
                                    .deceasedId(ALEX)
                                    .windUpYear(YEAR)
                                    .corporations(List.of(woundUpCorp(OPCO), woundUpCorp(OPCO)))
                                    .build(),
                            AtDeath.builder()
                                    .deceasedId(ALEX)
                                    .windUpYear(YEAR)
                                    .corporations(List.of(woundUpCorp(OPCO)))
                                    .build()));
            assertThat(runValidator(validator, atDeathIssues))
                    .extracting(ValidationError::field)
                    .contains(
                            "atDeath.deceasedId",
                            "atDeaths[0].deceasedId",
                            "atDeaths[1].deceasedId",
                            "atDeaths[2].corporations",
                            "atDeaths[3].deceasedId");

            // windUpYear before year-1 and after year+1
            var badYears = baseRequest()
                    .withAtDeath(AtDeath.builder()
                            .windUpYear(Year.of(2024))
                            .corporations(List.of(woundUpCorp(OPCO)))
                            .build())
                    .withAtDeaths(List.of(AtDeath.builder()
                            .deceasedId(ALEX)
                            .windUpYear(Year.of(2028))
                            .corporations(List.of(woundUpCorp(OPCO)))
                            .build()));
            assertThat(runValidator(validator, badYears))
                    .extracting(ValidationError::field)
                    .contains("atDeath.windUpYear", "atDeaths[0].windUpYear");

            // knownShareholders (windUp null, holderId null, self, unknown) + closedSince (null id, self, valid sub)
            var noWindUp = CorporateTaxYear.builder().id(OPCO).build();
            var opcoWithLinks = woundUpCorp(OPCO)
                    .withWindUp(WindUpYear.builder()
                            .subsidiaries(List.of(
                                    Subsidiary.builder().corporationId(null).build(),
                                    Subsidiary.builder().corporationId(OPCO).build(),
                                    Subsidiary.builder().corporationId(SUBCO).build()))
                            .shareholders(List.of(
                                    WindUpYear.Shareholder.builder()
                                            .corporationId(null)
                                            .build(),
                                    WindUpYear.Shareholder.builder()
                                            .corporationId(OPCO)
                                            .build(),
                                    WindUpYear.Shareholder.builder()
                                            .corporationId(NEWCO)
                                            .build(),
                                    WindUpYear.Shareholder.builder()
                                            .corporationId(SUBCO)
                                            .build()))
                            .build());
            var linksReq = baseRequest()
                    .withAtDeath(AtDeath.builder()
                            .windUpYear(YEAR)
                            .corporations(List.of(opcoWithLinks, woundUpCorp(SUBCO)))
                            .build())
                    .withAtDeaths(List.of(AtDeath.builder()
                            .deceasedId(ALEX)
                            .windUpYear(YEAR)
                            .corporations(List.of(noWindUp))
                            .build()));
            assertThat(runValidator(validator, linksReq))
                    .contains(
                            ValidationError.of(
                                    "atDeath.corporations[0].windUp.shareholders[1].corporationId",
                                    "must be another of atDeath's corporations"),
                            ValidationError.of(
                                    "atDeath.corporations[0].windUp.shareholders[2].corporationId",
                                    "must be another of atDeath's corporations"));

            // toTheSpouse with atDeath (deceased == null) and atDeaths for each person
            var spouseAtDeaths = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15")), living(SAM)))
                            .build())
                    .withCorporations(List.of(woundUpCorp(OPCO)))
                    .withHoldings(List.of(
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .sharesFairMarketValue(Money.of(100))
                                    .build()))
                    .withAtDeath(AtDeath.builder()
                            .windUpYear(YEAR)
                            .corporations(List.of(woundUpCorp(OPCO), woundUpCorp(SUBCO)))
                            .build())
                    .withAtDeaths(List.of(AtDeath.builder()
                            .deceasedId(ALEX)
                            .windUpYear(YEAR)
                            .corporations(List.of(woundUpCorp(OPCO), woundUpCorp(SUBCO)))
                            .build()));
            assertThat(runValidator(validator, spouseAtDeaths)).isEmpty();
        }

        @Test
        void policyValuingProceedsFairMarketValueAndAtDeathsFigures() {
            var twoDeceased = PersonalTaxRequest.builder()
                    .year(YEAR)
                    .couple(true)
                    .people(List.of(
                            deceased(ALEX, LocalDate.parse("2026-06-15")),
                            deceased(SAM, LocalDate.parse("2026-08-15"))))
                    .build();

            // Closed-since corp only in SAM's atDeaths while holdings belong only to ALEX -> deceasedValuing empty
            var closedOnlyForSam = baseRequest()
                    .withFinalReturns(twoDeceased)
                    .withAtDeaths(List.of(AtDeath.builder()
                            .deceasedId(SAM)
                            .windUpYear(YEAR)
                            .corporations(List.of(
                                    woundUpCorp(OPCO)
                                            .withWindUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(SUBCO)
                                                            .build()))
                                                    .build()),
                                    woundUpCorp(SUBCO)))
                            .build()))
                    .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                            .corporationId(SUBCO)
                            .insuredId(ALEX)
                            .adjustedCostBasis(Money.ZERO)
                            .build()));
            assertThat(runValidator(validator, closedOnlyForSam))
                    .singleElement()
                    .satisfies(e -> {
                        assertThat(e.field()).isEqualTo("lifeInsurancePolicies[0].corporationId");
                        assertThat(e.message()).contains("reads it");
                    });

            // Empty holdings: deceasedOfTheHoldings empty (hits L162, L218, L326, L340)
            var emptyHoldings = baseRequest()
                    .withHoldings(List.of())
                    .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                            .corporationId(OPCO)
                            .insuredId(ALEX)
                            .atDeaths(List.of(
                                    PolicyAtDeath.builder().deceasedId(ALEX).build()))
                            .build()));
            assertThat(runValidator(validator, emptyHoldings)).isEmpty();

            // Schedule 89 receipt + insuredDateOfDeath rules + paid out before death (adjustedCostBasis & atDeaths)
            var corpWithProceeds = woundUpCorp(OPCO)
                    .withLifeInsurance(List.of(CorporateLifeInsurance.builder()
                            .id(POL1)
                            .date(LocalDate.parse("2026-02-01"))
                            .proceeds(Money.of(100_000))
                            .adjustedCostBasis(Money.of(10_000))
                            .build()));
            var paidOutBefore = baseRequest()
                    .withFinalReturns(twoDeceased)
                    .withCorporations(List.of(corpWithProceeds))
                    .withLifeInsurancePolicies(List.of(
                            // outside + received + missing insuredDateOfDeath
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(CASEY)
                                    .lifeInsuranceId(POL1)
                                    .adjustedCostBasis(Money.of(100))
                                    .fairMarketValue(Money.of(100))
                                    .build(),
                            // outside + not received + insuredDateOfDeath present (refused)
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(CASEY)
                                    .insuredDateOfDeath(LocalDate.parse("2026-02-01"))
                                    .adjustedCostBasis(Money.of(100))
                                    .fairMarketValue(Money.of(100))
                                    .build(),
                            // inside + insuredDateOfDeath present (refused) + notAtArmsLengthWith null
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(ALEX)
                                    .insuredDateOfDeath(LocalDate.parse("2026-06-15"))
                                    .adjustedCostBasis(Money.of(100))
                                    .build()
                                    .withNotAtArmsLengthWith(null)));
            assertThat(runValidator(validator, paidOutBefore))
                    .extracting(ValidationError::field)
                    .contains(
                            "lifeInsurancePolicies[0].insuredDateOfDeath",
                            "lifeInsurancePolicies[1].insuredDateOfDeath",
                            "lifeInsurancePolicies[2].insuredDateOfDeath");

            // Paid out before death: adjustedCostBasis refused on policy & on atDeaths entry; valid when left out
            var paidOutBeforeWithDate = baseRequest()
                    .withCorporations(List.of(corpWithProceeds))
                    .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                            .corporationId(OPCO)
                            .insuredId(CASEY)
                            .lifeInsuranceId(POL1)
                            .insuredDateOfDeath(LocalDate.parse("2026-02-01"))
                            .adjustedCostBasis(Money.of(100))
                            .atDeaths(List.of(PolicyAtDeath.builder()
                                    .deceasedId(ALEX)
                                    .adjustedCostBasis(Money.of(100))
                                    .build()))
                            .build()));
            assertThat(runValidator(validator, paidOutBeforeWithDate))
                    .contains(
                            ValidationError.of(
                                    "lifeInsurancePolicies[0].adjustedCostBasis",
                                    "must be left out: the policy was paid out before the death"),
                            ValidationError.of(
                                    "lifeInsurancePolicies[0].atDeaths[0].adjustedCostBasis",
                                    "must be left out: the policy was paid out before this death"));

            var paidOutValid = baseRequest()
                    .withCorporations(List.of(corpWithProceeds))
                    .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                            .corporationId(OPCO)
                            .insuredId(CASEY)
                            .lifeInsuranceId(POL1)
                            .insuredDateOfDeath(LocalDate.parse("2026-02-01"))
                            .build()));
            assertThat(runValidator(validator, paidOutValid)).isEmpty();

            // notAtArmsLengthWith: living person and insured himself
            var badNal = baseRequest()
                    .withLifeInsurancePolicies(List.of(
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(CASEY)
                                    .adjustedCostBasis(Money.ZERO)
                                    .notAtArmsLengthWith(List.of(SAM))
                                    .build(),
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(ALEX)
                                    .adjustedCostBasis(Money.ZERO)
                                    .notAtArmsLengthWith(List.of(ALEX))
                                    .build()));
            assertThat(runValidator(validator, badNal))
                    .containsExactly(
                            ValidationError.of(
                                    "lifeInsurancePolicies[0].notAtArmsLengthWith",
                                    "must be the request's deceased, the insured not among them"),
                            ValidationError.of(
                                    "lifeInsurancePolicies[1].notAtArmsLengthWith",
                                    "must be the request's deceased, the insured not among them"));

            // fairMarketValue vs cashSurrenderValue on policy and atDeaths entries (hits L274-275, L381-386, L463-476)
            var fmvChecks = baseRequest()
                    .withFinalReturns(twoDeceased)
                    .withHoldings(List.of(
                            Holding.builder().holderId(ALEX).corporationId(OPCO).build(),
                            Holding.builder().holderId(SAM).corporationId(OPCO).build()))
                    .withLifeInsurancePolicies(List.of(
                            // Policy FMV < CSV; SAM entry has no FMV (L464, L465 false), ALEX entry gives FMV < CSV
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(CASEY)
                                    .cashSurrenderValue(Money.of(500))
                                    .adjustedCostBasis(Money.of(100))
                                    .fairMarketValue(Money.of(400))
                                    .atDeaths(List.of(
                                            PolicyAtDeath.builder()
                                                    .deceasedId(null)
                                                    .build(),
                                            PolicyAtDeath.builder()
                                                    .deceasedId(ALEX)
                                                    .fairMarketValue(Money.of(300))
                                                    .build(),
                                            PolicyAtDeath.builder()
                                                    .deceasedId(SAM)
                                                    .adjustedCostBasis(Money.of(100))
                                                    .build()))
                                    .build(),
                            // Policy FMV < CSV, but both ALEX & SAM entries give FMV >= CSV (L274 false, L383 false)
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(CASEY)
                                    .cashSurrenderValue(Money.of(500))
                                    .adjustedCostBasis(Money.of(100))
                                    .fairMarketValue(Money.of(400))
                                    .atDeaths(List.of(
                                            PolicyAtDeath.builder()
                                                    .deceasedId(ALEX)
                                                    .fairMarketValue(Money.of(600))
                                                    .build(),
                                            PolicyAtDeath.builder()
                                                    .deceasedId(SAM)
                                                    .fairMarketValue(Money.of(600))
                                                    .build()))
                                    .build(),
                            // Policy on ALEX: SAM values at FMV, ALEX entry gives FMV (refused at L386)
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(ALEX)
                                    .cashSurrenderValue(Money.of(500))
                                    .adjustedCostBasis(Money.of(100))
                                    .fairMarketValue(Money.of(600))
                                    .atDeaths(List.of(PolicyAtDeath.builder()
                                            .deceasedId(ALEX)
                                            .fairMarketValue(Money.of(600))
                                            .build()))
                                    .build(),
                            // Policy with null cashSurrenderValue (L473 false)
                            LifeInsurancePolicy.builder()
                                    .corporationId(OPCO)
                                    .insuredId(CASEY)
                                    .adjustedCostBasis(Money.of(100))
                                    .fairMarketValue(Money.of(400))
                                    .build()
                                    .withCashSurrenderValue(null)));
            var fmvErrors = runValidator(validator, fmvChecks);
            assertThat(fmvErrors)
                    .extracting(ValidationError::field)
                    .containsExactlyInAnyOrder(
                            "lifeInsurancePolicies[0].fairMarketValue",
                            "lifeInsurancePolicies[0].atDeaths[1].fairMarketValue",
                            "lifeInsurancePolicies[2].atDeaths[0].fairMarketValue");

            // Policy atDeaths entry naming a deceased whose value does not read the closed-since corp (L340, L369)
            var entryNotValuing = baseRequest()
                    .withFinalReturns(twoDeceased)
                    .withAtDeaths(List.of(AtDeath.builder()
                            .deceasedId(ALEX)
                            .windUpYear(YEAR)
                            .corporations(List.of(
                                    woundUpCorp(OPCO)
                                            .withWindUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(SUBCO)
                                                            .build()))
                                                    .build()),
                                    woundUpCorp(SUBCO)))
                            .build()))
                    .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                            .corporationId(SUBCO)
                            .insuredId(ALEX)
                            .adjustedCostBasis(Money.ZERO)
                            .atDeaths(List.of(
                                    PolicyAtDeath.builder().deceasedId(SAM).build()))
                            .build()));
            assertThat(runValidator(validator, entryNotValuing)).singleElement().satisfies(e -> {
                assertThat(e.field()).isEqualTo("lifeInsurancePolicies[0].atDeaths[0].deceasedId");
                assertThat(e.message()).contains("no other value takes its figures");
            });
        }
    }

    @Nested
    class ValidPipelineTests {

        private final ValidPipeline.Validator validator = new ValidPipeline.Validator();

        private Holding.Pipeline pipeline(CorporationId purchaser) {
            return Holding.Pipeline.builder()
                    .purchaserCorporationId(purchaser)
                    .distributedOnWindingUp(false)
                    .build();
        }

        @Test
        void guardsNullListsPurchaserAndClosingDayChecks() {
            assertThat(runValidator(validator, null)).isEmpty();
            assertThat(runValidator(validator, baseRequest().withHoldings(null)))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withCorporations(List.of(
                                            CorporateTaxYear.builder().id(null).build()))))
                    .isEmpty();
            assertThat(runValidator(
                            validator,
                            baseRequest()
                                    .withWindUpElections(List.of(WindUpElections.builder()
                                            .corporationId(null)
                                            .build()))))
                    .isEmpty();

            var nullLists = baseRequest()
                    .withOtherHoldings(null)
                    .withFixedClaims(null)
                    .withFinalReturns(null)
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder()
                                    .holderId(null)
                                    .corporationId(null)
                                    .pipeline(pipeline(null))
                                    .build()
                                    .withCapitalDividendsReceivedByTheEstate(null)));
            assertThat(runValidator(validator, nullLists)).isEmpty();

            var nullElements = coupleRequest()
                    .withFinalReturns(coupleRequest().getFinalReturns().withPeople(null))
                    .withOtherHoldings(Arrays.asList(
                            null, OtherHolding.builder().corporationId(null).build()))
                    .withFixedClaims(Arrays.asList(
                            null,
                            FixedClaim.builder().id("c1").corporationId(null).build(),
                            FixedClaim.builder().id(null).corporationId(OPCO).build()))
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .pipeline(pipeline(NEWCO))
                            .build()));
            assertThat(runValidator(validator, nullElements)).isEmpty();

            var spouseSkipped = coupleRequest()
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .pipeline(pipeline(NEWCO))
                                    .build()));
            assertThat(runValidator(validator, spouseSkipped)).isEmpty();

            // Final returns people containing null / id == null; closingDay checks (unknown corp, no death,
            // null windUpYear, wrong year taxYearEnd, closing on/before death)
            var badClosing = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .build()
                            .withPeople(Arrays.asList(
                                    null, living(null), deceased(ALEX, LocalDate.parse("2026-06-15")), living(SAM))))
                    .withCorporations(List.of(
                            woundUpCorp(OPCO).withTaxYearEnd(LocalDate.parse("2026-06-15")),
                            woundUpCorp(HOLDCO).withTaxYearEnd(LocalDate.parse("2025-12-31"))))
                    .withAtDeath(AtDeath.builder()
                            .windUpYear(YEAR)
                            .corporations(List.of(woundUpCorp(SUBCO)))
                            .build())
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .capitalDividendsReceivedByTheEstate(Money.of(10))
                                    .taxableDividendsReceivedByTheEstate(Money.of(10))
                                    .pipeline(pipeline(SUBCO))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .pipeline(pipeline(NEWCO))
                                    .build(),
                            Holding.builder()
                                    .holderId(SAM)
                                    .corporationId(CorporationId.of("missing"))
                                    .pipeline(pipeline(NEWCO))
                                    .build()));
            assertThat(runValidator(validator, badClosing))
                    .contains(
                            ValidationError.of(
                                    "holdings[0].capitalDividendsReceivedByTheEstate",
                                    "must be 0 with pipeline: the estate sells the shares immediately after the death"),
                            ValidationError.of(
                                    "holdings[0].taxableDividendsReceivedByTheEstate",
                                    "must be 0 with pipeline: the estate sells the shares immediately after the death"),
                            ValidationError.of(
                                    "holdings[0].pipeline.purchaserCorporationId",
                                    "must not be one of the request's corporations"),
                            ValidationError.of(
                                    "holdings[0].pipeline",
                                    "must close after the deceased's death: the corporation's wind-up year ends"
                                            + " 2026-06-15, on or before the death 2026-06-15"),
                            ValidationError.of(
                                    "holdings[2].pipeline.purchaserCorporationId",
                                    "must name a corporation no other pipeline holding names"));

            var nullWindUpYear = baseRequest()
                    .withYear(null)
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .pipeline(pipeline(NEWCO))
                            .build()));
            assertThat(runValidator(validator, nullWindUpYear)).isEmpty();

            // way = PIPELINE without pipeline, distributions.pipeline without pipeline, inconsistent pipeline across
            // holdings
            var missingPipeline = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO), woundUpCorp(HOLDCO)))
                    .withHoldings(List.of(
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(OPCO)
                                    .pipeline(pipeline(NEWCO))
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .way(Way.PIPELINE)
                                    .distributions(Distributions.builder()
                                            .pipeline(Distribution.builder()
                                                    .paidUpCapital(Money.ZERO)
                                                    .capital(Money.ZERO)
                                                    .eligible(Money.ZERO)
                                                    .nonEligible(Money.ZERO)
                                                    .build())
                                            .build())
                                    .build()));
            assertThat(runValidator(validator, missingPipeline))
                    .containsExactlyInAnyOrder(
                            ValidationError.of("holdings[1].way", "must not be PIPELINE without pipeline"),
                            ValidationError.of(
                                    "holdings[1].distributions.pipeline", "must not be given without pipeline"),
                            ValidationError.of(
                                    "holdings[1].pipeline",
                                    "must be given where another holding of the same deceased gives pipeline"));
        }

        @Test
        void soleHolderShareRatiosWindUpHoldersAndFixedClaims() {
            var baseHolding =
                    Holding.builder().holderId(ALEX).corporationId(OPCO).build();

            // holdsEveryShare direct calls with null lists & elements (L229, L232, L236, L240, L243)
            assertThat(ValidPipeline.Validator.holdsEveryShare(baseRequest().withCorporations(null), baseHolding))
                    .isTrue();
            var withNulls = coupleRequest()
                    .withCorporations(Arrays.asList(
                            null,
                            woundUpCorp(HOLDCO),
                            CorporateTaxYear.builder().id(OPCO).build()))
                    .withHoldings(Arrays.asList(
                            null,
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(HOLDCO)
                                    .build(),
                            Holding.builder()
                                    .holderId(ALEX)
                                    .corporationId(SUBCO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            baseHolding))
                    .withOtherHoldings(Arrays.asList(
                            null, OtherHolding.builder().corporationId(null).build()))
                    .withFixedClaims(Arrays.asList(
                            null,
                            FixedClaim.builder().id("x").corporationId(HOLDCO).build(),
                            FixedClaim.builder().id(null).corporationId(OPCO).build()));
            assertThat(ValidPipeline.Validator.holdsEveryShare(withNulls, baseHolding))
                    .isTrue();

            // Multiple estate holdings or an otherHolding -> false (L256)
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest().withHoldings(List.of(baseHolding, baseHolding.withHolderId(SAM))),
                            baseHolding))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest()
                                    .withOtherHoldings(List.of(OtherHolding.builder()
                                            .corporationId(OPCO)
                                            .payoutShare(Rate.of("0.1"))
                                            .build())),
                            baseHolding))
                    .isFalse();

            // shares/issuedShares branches (L259-265)
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest(),
                            baseHolding.withShares(BigDecimal.TEN).withIssuedShares(BigDecimal.TEN)))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest(),
                            baseHolding.withShares(BigDecimal.ONE).withIssuedShares(BigDecimal.TEN)))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest(),
                            baseHolding.withShares(BigDecimal.valueOf(-1)).withIssuedShares(BigDecimal.TEN)))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest(),
                            baseHolding.withShares(BigDecimal.TEN).withIssuedShares(BigDecimal.ZERO)))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(baseRequest(), baseHolding.withShares(BigDecimal.TEN)))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest(), baseHolding.withIssuedShares(BigDecimal.TEN)))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest(), baseHolding.withPayoutShare(Rate.of("0.5"))))
                    .isFalse();

            // windUpHolderIds with null, otherShareholders/shareholders/shareClasses null & non-null (L279-319)
            var holdingWithNullId = baseHolding.withWindUpHolderIds(Arrays.asList(ALEX, HOLDCO, null));
            var nullWindUpLists = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .build()
                                    .withOtherShareholders(null)
                                    .withShareholders(null)
                                    .withShareClasses(null))));
            assertThat(ValidPipeline.Validator.holdsEveryShare(nullWindUpLists, holdingWithNullId))
                    .isTrue();

            // shareClasses non-empty, no listed holders (hasListedHolders == false, L307)
            var classesNoHolders = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                            .id(COMMON)
                                            .issuedShares(BigDecimal.TEN)
                                            .build()))
                                    .build())));
            assertThat(ValidPipeline.Validator.holdsEveryShare(classesNoHolders, baseHolding))
                    .isTrue();

            // otherShareholders & shareholders with null elements / null ids (without shareClasses so held() isn't
            // called, hitting L285, L286, L294, L295)
            var nullElementsInHolders = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .build()
                                    .withOtherShareholders(Arrays.asList(
                                            null,
                                            WindUpYear.OtherShareholder.builder()
                                                    .holderId(null)
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .build(),
                                            WindUpYear.OtherShareholder.builder()
                                                    .holderId(ALEX)
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .build()))
                                    .withShareholders(Arrays.asList(
                                            null,
                                            WindUpYear.Shareholder.builder()
                                                    .corporationId(null)
                                                    .build(),
                                            WindUpYear.Shareholder.builder()
                                                    .corporationId(HOLDCO)
                                                    .build())))));
            assertThat(ValidPipeline.Validator.holdsEveryShare(nullElementsInHolders, holdingWithNullId))
                    .isTrue();

            // otherShareholders with shareClasses (incl. id == null class at L309) and allowed holder
            var otherHolderAllowed = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .shareClasses(List.of(
                                            WindUpYear.ClassOfShares.builder()
                                                    .id(null)
                                                    .build(),
                                            WindUpYear.ClassOfShares.builder()
                                                    .id(COMMON)
                                                    .issuedShares(BigDecimal.TEN)
                                                    .build()))
                                    .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                            .holderId(ALEX)
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                    .shareClassId(COMMON)
                                                    .shares(BigDecimal.TEN)
                                                    .build()))
                                            .build()))
                                    .build())));
            assertThat(ValidPipeline.Validator.holdsEveryShare(otherHolderAllowed, baseHolding))
                    .isTrue();

            // held < issued on shareClasses (L314)
            var partialClass = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                            .id(COMMON)
                                            .issuedShares(BigDecimal.TEN)
                                            .build()))
                                    .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                            .holderId(ALEX)
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                    .shareClassId(COMMON)
                                                    .shares(BigDecimal.ONE)
                                                    .build()))
                                            .build()))
                                    .build())));
            assertThat(ValidPipeline.Validator.holdsEveryShare(partialClass, baseHolding))
                    .isFalse();

            // Disallowed otherShareholder (L287)
            var otherDisallowed = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                            .holderId(SAM)
                                            .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                            .build()))
                                    .build())));
            assertThat(ValidPipeline.Validator.holdsEveryShare(otherDisallowed, baseHolding))
                    .isFalse();

            // shareholders: allowed corp (via windUpHolderIds) with shareClasses, disallowed corp
            var corpShareholderAllowed = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                            .id(COMMON)
                                            .issuedShares(BigDecimal.TEN)
                                            .build()))
                                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                                            .corporationId(HOLDCO)
                                            .holdings(List.of(WindUpYear.Holding.builder()
                                                    .shareClassId(COMMON)
                                                    .shares(BigDecimal.TEN)
                                                    .build()))
                                            .build()))
                                    .build())));
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            corpShareholderAllowed, baseHolding.withWindUpHolderIds(List.of(ALEX, HOLDCO))))
                    .isTrue();

            var corpShareholderDisallowed = baseRequest()
                    .withCorporations(List.of(woundUpCorp(OPCO)
                            .withWindUp(WindUpYear.builder()
                                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                                            .corporationId(SUBCO)
                                            .build()))
                                    .build())));
            assertThat(ValidPipeline.Validator.holdsEveryShare(corpShareholderDisallowed, baseHolding))
                    .isFalse();

            // claimWhollyHeld: classed and unclassed (L327-364)
            var classedClaim = FixedClaim.builder()
                    .id("pref-claim")
                    .corporationId(OPCO)
                    .shareClassId(PREF)
                    .build();
            var unclassedClaim = FixedClaim.builder()
                    .id("freeze")
                    .corporationId(OPCO)
                    .redemptionValue(Money.of(1000))
                    .build();

            // fixedClaimShares == null (L327)
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest().withFixedClaims(List.of(unclassedClaim)),
                            baseHolding.withFixedClaimShares(null)))
                    .isFalse();

            // Classed claim: not listed, windUp null, shareClasses null, class not found, partial held, wholly held
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest().withFixedClaims(List.of(classedClaim)),
                            baseHolding.withFixedClaimShares(Arrays.asList(
                                    null,
                                    FixedClaimShare.builder().claimId("other").build()))))
                    .isFalse();
            var claimShare = FixedClaimShare.builder().claimId("pref-claim").build();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest()
                                    .withCorporations(List.of(
                                            CorporateTaxYear.builder().id(OPCO).build()))
                                    .withFixedClaims(List.of(classedClaim)),
                            baseHolding.withFixedClaimShares(List.of(claimShare))))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest()
                                    .withCorporations(List.of(woundUpCorp(OPCO)
                                            .withWindUp(
                                                    WindUpYear.builder().build().withShareClasses(null))))
                                    .withFixedClaims(List.of(classedClaim)),
                            baseHolding.withFixedClaimShares(List.of(claimShare))))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest()
                                    .withCorporations(List.of(woundUpCorp(OPCO)
                                            .withWindUp(WindUpYear.builder()
                                                    .build()
                                                    .withShareClasses(Arrays.asList(
                                                            null,
                                                            WindUpYear.ClassOfShares.builder()
                                                                    .id(COMMON)
                                                                    .issuedShares(BigDecimal.TEN)
                                                                    .build())))))
                                    .withFixedClaims(List.of(classedClaim)),
                            baseHolding.withFixedClaimShares(List.of(claimShare))))
                    .isFalse();
            var classedCorpPartial = woundUpCorp(OPCO)
                    .withWindUp(WindUpYear.builder()
                            .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                    .id(PREF)
                                    .issuedShares(BigDecimal.TEN)
                                    .redemptionValue(Money.of(1000))
                                    .build()))
                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                    .holderId(ALEX)
                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                            .shareClassId(PREF)
                                            .shares(BigDecimal.valueOf(5))
                                            .build()))
                                    .build()))
                            .build());
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest()
                                    .withCorporations(List.of(classedCorpPartial))
                                    .withFixedClaims(List.of(classedClaim)),
                            baseHolding.withFixedClaimShares(List.of(claimShare))))
                    .isFalse();
            var classedCorpFull = woundUpCorp(OPCO)
                    .withWindUp(WindUpYear.builder()
                            .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                    .id(PREF)
                                    .issuedShares(BigDecimal.TEN)
                                    .redemptionValue(Money.of(1000))
                                    .build()))
                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                    .holderId(ALEX)
                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                    .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                            .shareClassId(PREF)
                                            .shares(BigDecimal.TEN)
                                            .build()))
                                    .build()))
                            .build());
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            baseRequest()
                                    .withCorporations(List.of(classedCorpFull))
                                    .withFixedClaims(List.of(classedClaim)),
                            baseHolding.withFixedClaimShares(List.of(claimShare))))
                    .isTrue();

            // Unclassed claim: null/other share, issuedShares <= 0, shares/issued full, shares/issued partial,
            // rate share == 1, neither share nor both shares+issued
            var unclassedReq = baseRequest().withFixedClaims(List.of(unclassedClaim));
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            unclassedReq,
                            baseHolding.withFixedClaimShares(Arrays.asList(
                                    null,
                                    FixedClaimShare.builder()
                                            .claimId("other")
                                            .share(Rate.ONE)
                                            .build(),
                                    FixedClaimShare.builder()
                                            .claimId("freeze")
                                            .shares(BigDecimal.TEN)
                                            .issuedShares(BigDecimal.ZERO)
                                            .build()))))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            unclassedReq,
                            baseHolding.withFixedClaimShares(List.of(FixedClaimShare.builder()
                                    .claimId("freeze")
                                    .shares(BigDecimal.TEN)
                                    .issuedShares(BigDecimal.TEN)
                                    .build()))))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            unclassedReq,
                            baseHolding.withFixedClaimShares(List.of(FixedClaimShare.builder()
                                    .claimId("freeze")
                                    .shares(BigDecimal.ONE)
                                    .issuedShares(BigDecimal.TEN)
                                    .build()))))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            unclassedReq,
                            baseHolding.withFixedClaimShares(List.of(FixedClaimShare.builder()
                                    .claimId("freeze")
                                    .share(Rate.ONE)
                                    .build()))))
                    .isTrue();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            unclassedReq,
                            baseHolding.withFixedClaimShares(List.of(FixedClaimShare.builder()
                                    .claimId("freeze")
                                    .shares(BigDecimal.TEN)
                                    .build()))))
                    .isFalse();
            assertThat(ValidPipeline.Validator.holdsEveryShare(
                            unclassedReq,
                            baseHolding.withFixedClaimShares(List.of(FixedClaimShare.builder()
                                    .claimId("freeze")
                                    .issuedShares(BigDecimal.TEN)
                                    .build()))))
                    .isFalse();
        }

        @Test
        void routeConflictsWithWindUpElections() {
            var bumpElection = CorporateTaxElections.builder()
                    .id(NEWCO)
                    .windUp(CorporateTaxElections.WindUp.builder()
                            .subsidiaries(List.of(CorporateTaxElections.Bump.builder()
                                    .corporationId(OPCO)
                                    .bumpDesignated(Money.of(100))
                                    .build()))
                            .build())
                    .build();
            var payoutElection = CorporateTaxElections.builder()
                    .id(OPCO)
                    .windUp(CorporateTaxElections.WindUp.builder()
                            .fundsDistributed(Money.of(100))
                            .build())
                    .build();
            var neutralElection = CorporateTaxElections.builder().id(OPCO).build();

            var nonPurchaserEntry = WindUpElections.builder()
                    .corporationId(OPCO)
                    .corporations(List.of(neutralElection))
                    .build();
            var bothRoutes = WindUpElections.builder()
                    .corporationId(NEWCO)
                    .corporations(List.of(bumpElection, payoutElection))
                    .build();
            var inKindOnly = WindUpElections.builder()
                    .corporationId(NEWCO)
                    .corporations(List.of(bumpElection))
                    .build();
            var notInKindOnly = WindUpElections.builder()
                    .corporationId(NEWCO)
                    .corporations(List.of(payoutElection))
                    .build();
            var neitherRoute = WindUpElections.builder()
                    .corporationId(NEWCO)
                    .corporations(List.of(neutralElection))
                    .build();

            var base = baseRequest()
                    .withHoldings(List.of(Holding.builder()
                            .holderId(ALEX)
                            .corporationId(OPCO)
                            .pipeline(pipeline(NEWCO))
                            .build()));

            assertThat(runValidator(validator, base.withWindUpElections(List.of(nonPurchaserEntry, bothRoutes))))
                    .singleElement()
                    .satisfies(e -> {
                        assertThat(e.field()).isEqualTo("windUpElections[1]");
                        assertThat(e.message()).contains("no pipeline route takes both");
                    });

            assertThat(runValidator(
                            validator,
                            base.withHoldings(List.of(Holding.builder()
                                            .holderId(ALEX)
                                            .corporationId(OPCO)
                                            .pipeline(pipeline(NEWCO).withPropertyDistributed(false))
                                            .build()))
                                    .withWindUpElections(List.of(inKindOnly))))
                    .singleElement()
                    .satisfies(e -> {
                        assertThat(e.field()).isEqualTo("holdings[0].pipeline.propertyDistributed");
                        assertThat(e.message()).contains("must not be false with bumpDesignated");
                    });

            assertThat(runValidator(
                            validator,
                            base.withHoldings(List.of(Holding.builder()
                                            .holderId(ALEX)
                                            .corporationId(OPCO)
                                            .pipeline(pipeline(NEWCO).withPropertyDistributed(true))
                                            .build()))
                                    .withWindUpElections(List.of(inKindOnly))))
                    .isEmpty();

            assertThat(runValidator(validator, base.withWindUpElections(List.of(inKindOnly))))
                    .isEmpty();

            assertThat(runValidator(
                            validator,
                            base.withHoldings(List.of(Holding.builder()
                                            .holderId(ALEX)
                                            .corporationId(OPCO)
                                            .pipeline(pipeline(NEWCO).withPropertyDistributed(true))
                                            .build()))
                                    .withWindUpElections(List.of(notInKindOnly))))
                    .singleElement()
                    .satisfies(e -> {
                        assertThat(e.field()).isEqualTo("holdings[0].pipeline.propertyDistributed");
                        assertThat(e.message()).contains("must not be true with payout elections");
                    });

            assertThat(runValidator(
                            validator,
                            base.withHoldings(List.of(Holding.builder()
                                            .holderId(ALEX)
                                            .corporationId(OPCO)
                                            .pipeline(pipeline(NEWCO).withPropertyDistributed(false))
                                            .build()))
                                    .withWindUpElections(List.of(notInKindOnly))))
                    .isEmpty();

            assertThat(runValidator(validator, base.withWindUpElections(List.of(notInKindOnly, neitherRoute))))
                    .isEmpty();
        }
    }

    @Nested
    class LossCarriedBackChosenTests {

        private record Fixture(LossCarriedBackChosen chosen, RunContext context, PersonalTaxResponse withoutShares) {}

        private Fixture fixture(
                SharesAtDeathRequest request, boolean choosing, @Nullable LossCarriedBackSearcher searcher) {
            var asking = new Asking();
            var context = RunContext.builder()
                    .request(request)
                    .asking(asking)
                    .choosing(choosing)
                    .holdings(Map.of(ALEX, request.getHoldings()))
                    .build();
            var filer = new FinalReturnsFiler(
                    context, request.getFinalReturnElections(), PersonalTaxEngineTestUtils.calculator());
            var estateReturns =
                    new EstateReturns(context, EstateIncomeTaxTestUtils.CALCULATOR, InflationIndex.of(YEAR, Rate.ZERO));
            var chosen = new LossCarriedBackChosen(context, filer, estateReturns, searcher);
            var withoutShares = filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
            return new Fixture(chosen, context, withoutShares);
        }

        private LossCarriedBackSearcher endpointSearcher(Money pick, Money missed) {
            return (excess, shape, outcomeTax) -> {
                var unusedZero = outcomeTax.apply(Money.ZERO);
                var unusedExcess = outcomeTax.apply(excess);
                var unusedPick = outcomeTax.apply(pick);
                return Solved.of(
                        pick,
                        Convergence.builder()
                                .measure(Convergence.Measure.UNEXPLORED)
                                .steps(2)
                                .limit(10)
                                .missed(missed)
                                .build());
            };
        }

        private LossCarriedBackChosen.EstatesYear estatesYear(Money gainsWithAllCarriedBack) {
            return LossCarriedBackChosen.EstatesYear.builder()
                    .province(Province.ON)
                    .dividends(List.of())
                    .gainsWithAllCarriedBack(gainsWithAllCarriedBack)
                    .lossDenied(Money.ZERO)
                    .build();
        }

        @Test
        void basicGuardsOutcomeTaxAndPositiveEstateGains() {
            // Estate has gifts, NO explicit finalReturnElections -> outcomeTax raises gifts (L153 true & L156)
            var withEstateGifts = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(60_000))
                                    .withEstateGifts(Money.of(50_000))))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(50_000))
                            .build()));
            var f = fixture(withEstateGifts, true, endpointSearcher(Money.ZERO, Money.of(2)));

            assertThat(f.chosen()
                            .capitalLossesTransferred(
                                    Way.DOUBLE_TAX,
                                    ALEX,
                                    Money.of(100),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    f.withoutShares()))
                    .isEqualTo(Money.ZERO);

            // Positive estate gains -> wholeExcessStands returns false (L205), searcher runs & records missed > 0
            Money transferred = f.chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(500),
                            Money.of(10_000),
                            estatesYear(Money.of(1000)),
                            f.withoutShares());
            assertThat(transferred).isNotNull();
            assertThat(f.context().asking().lossCarriedBackSearches).isNotEmpty();

            // Cache hit on second call
            assertThat(f.chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(500),
                                    Money.of(10_000),
                                    estatesYear(Money.of(1000)),
                                    f.withoutShares()))
                    .isEqualTo(transferred);

            // Explicit finalReturnElections entry -> outcomeTax sees !filer.gives(filing) == false (L153, L656)
            var withExplicitElections = withEstateGifts.withFinalReturnElections(List.of(FinalReturnElections.builder()
                    .deceasedId(ALEX)
                    .way(Way.LOSS_CARRY_BACK)
                    .elections(PersonalTaxElections.builder()
                            .people(List.of(PersonalTaxElections.Person.builder()
                                    .id(ALEX)
                                    .build()))
                            .build())
                    .build()));
            var fExplicit = fixture(withExplicitElections, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fExplicit.chosen().raisesGifts(Way.LOSS_CARRY_BACK, ALEX))
                    .isFalse();
            fExplicit
                    .chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(100),
                            Money.of(10_000),
                            estatesYear(Money.of(1000)),
                            fExplicit.withoutShares());

            // Estate without gifts -> outcomeTax sees !hasGifts (L153 false)
            var noGifts = fixture(baseRequest(), true, endpointSearcher(Money.ZERO, Money.ZERO));
            noGifts.chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(100),
                            Money.of(10_000),
                            estatesYear(Money.of(1000)),
                            noGifts.withoutShares());

            // Static raiseBound & precedingTotalTax
            assertThat(LossCarriedBackChosen.raiseBound(Money.of(100), true, Rate.of("0.35"), Money.of("0.25")))
                    .isEqualTo(WorkingMoney.ZERO);
            assertThat(LossCarriedBackChosen.raiseBound(Money.of(100), false, Rate.of("0.35"), Money.of("0.25"))
                            .isPositive())
                    .isTrue();
            assertThat(f.chosen().precedingTotalTax()).isEqualTo(Money.ZERO);
        }

        @Test
        void soleDeceasedMonotoneProofsAProofBProofCAndShapeFailureVoiding() {
            // Sole deceased monotone WITH raisesGifts == true (L216 true)
            var monoRaises = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(200_000))
                                    .withEstateGifts(Money.of(500))))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(500))
                            .build()));
            var fMonoRaises = fixture(monoRaises, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fMonoRaises
                            .chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(100),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    fMonoRaises.withoutShares()))
                    .isEqualTo(Money.of(100));

            // Sole deceased monotone WITH raisesGifts == false (L216 false)
            var monoNoRaise = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(200_000))
                                    .withOwnGifts(Money.of(500))))
                            .build());
            var fMonoNoRaise = fixture(monoNoRaise, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fMonoNoRaise
                            .chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(100),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    fMonoNoRaise.withoutShares()))
                    .isEqualTo(Money.of(100));

            // Proof A succeeds (L258 true, L262 true): $300k income + $270k estateGifts leaves ~$24k estateLeft
            // and ~$3.3k ON tax after federal tax hits 0; T3 has $0 income so lost = estateLeft, keptForT3 = 0
            var proofAReq = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(300_000))
                                    .withEstateGifts(Money.of(270_000))))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(270_000))
                            .build()));
            var fProofA = fixture(proofAReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fProofA.chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(10),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    fProofA.withoutShares()))
                    .isEqualTo(Money.of(10));

            // Proof A fails (pre-failed NeverBelow -> L258 true, L262 false, L338 false) and falls through to L300
            // with lost > 0, keptForT3 == 0 (L300 second operand false)
            var fProofAFail = fixture(proofAReq, true, endpointSearcher(Money.of(10), Money.ZERO));
            var keyA = List.<Object>of(ALEX, Way.LOSS_CARRY_BACK, Money.of(1000), Optional.empty());
            fProofAFail.context().asking().finalReturnsTaxCarriedBack.put(keyA, failedNeverBelow());
            fProofAFail
                    .chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(10),
                            Money.of(1000),
                            estatesYear(Money.ZERO),
                            fProofAFail.withoutShares());

            // Proof B succeeds (L258 false, L271 false, L275 true, L287 true, L739 false): T3 uses all estateLeft ->
            // lost = 0
            var proofBReq = proofAReq.withEstates(List.of(Estate.builder()
                    .deceasedId(ALEX)
                    .otherIncome(Money.of(150_000))
                    .donations(Money.of(270_000))
                    .build()));
            var fProofB = fixture(proofBReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fProofB.chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(10),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    fProofB.withoutShares()))
                    .isEqualTo(Money.of(10));

            // Proof B fails (baseProofs failed -> L287 false) & lost == 0 (L300 first operand false)
            var fProofBFail = fixture(proofBReq, true, endpointSearcher(Money.of(10), Money.ZERO));
            var baseKeyB = List.<Object>of(ALEX, Way.LOSS_CARRY_BACK, Money.of(1000), Optional.empty(), false);
            fProofBFail.context().asking().finalReturnsTaxCarriedBack.put(baseKeyB, failedNeverBelow());
            fProofBFail
                    .chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(10),
                            Money.of(1000),
                            estatesYear(Money.ZERO),
                            fProofBFail.withoutShares());

            // Proof C succeeds (L258 false, L275 false, L300 both true, L309 true, L340 true, L739 true):
            // T3 has $20,000 income (uses ~$10k, loses ~$14k -> both lost > 0 and keptForT3 > 0, ON tax still positive)
            var proofCReq = proofAReq.withEstates(List.of(Estate.builder()
                    .deceasedId(ALEX)
                    .otherIncome(Money.of(20_000))
                    .donations(Money.of(270_000))
                    .build()));
            var fProofC = fixture(proofCReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fProofC.chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(10),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    fProofC.withoutShares()))
                    .isEqualTo(Money.of(10));

            // Proof C fails (pre-failed NeverBelow on keptKey -> L309 false)
            var fProofCFail = fixture(proofCReq, true, endpointSearcher(Money.of(10), Money.ZERO));
            var keptKey = fProofC.context()
                    .asking()
                    .wholeExcessesProved
                    .keySet()
                    .iterator()
                    .next();
            assertThat(keptKey).hasSize(5);
            fProofCFail.context().asking().finalReturnsTaxCarriedBack.put(keptKey, failedNeverBelow());
            fProofCFail
                    .chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(10),
                            Money.of(1000),
                            estatesYear(Money.ZERO),
                            fProofCFail.withoutShares());

            // noEstateLeft == true (L723 true, L271 true): couple where ALEX claims all $5,000 estateGifts,
            // with Proof A's NeverBelow failed so execution reaches L271 with noEstateLeft == true
            var noLeftCouple = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000))
                                            .withEstateGifts(Money.of(5000)),
                                    living(SAM).withOtherIncome(Money.of(50_000))))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(5000))
                            .build()));
            var fNoLeft = fixture(noLeftCouple, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fNoLeft.context()
                    .asking()
                    .finalReturnsTaxCarriedBack
                    .put(List.of(ALEX, Way.LOSS_CARRY_BACK, Money.of(1000), Optional.empty()), failedNeverBelow());
            assertThat(fNoLeft.chosen()
                            .capitalLossesTransferred(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(10),
                                    Money.of(1000),
                                    estatesYear(Money.ZERO),
                                    fNoLeft.withoutShares()))
                    .isEqualTo(Money.of(10));

            // leastOver shape failure & voiding (L348 true, L351 loop): steepest = 0, noise = 0 flips to failed!
            var coupleNonRaise = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donations(Money.of(1000))
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000)),
                                    living(SAM).withOtherIncome(Money.of(50_000))))
                            .build());
            var fVoid = fixture(coupleNonRaise, true, endpointSearcher(Money.of(1000), Money.ZERO));
            var voidKey = List.<Object>of(ALEX, Way.LOSS_CARRY_BACK, Money.of(10_000), Optional.empty());
            fVoid.context()
                    .asking()
                    .finalReturnsTaxCarriedBack
                    .put(
                            voidKey,
                            new NeverBelow(Optimum.Shape.builder()
                                    .steepest(new BigDecimal("0.0001"))
                                    .noise(WorkingMoney.ZERO)
                                    .build()));
            fVoid.context().asking().wholeExcessesProved.put(voidKey, new ArrayList<>(List.of(Money.of(500))));
            fVoid.chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(1000),
                            Money.of(10_000),
                            estatesYear(Money.ZERO),
                            fVoid.withoutShares());
            assertThat(fVoid.context().asking().wholeExcessesProved.get(voidKey))
                    .isEmpty();
            assertThat(fVoid.context().asking().lossCarriedBackSearches)
                    .containsKey(LossCarriedBackChosen.searchedKey(
                            ALEX, Way.LOSS_CARRY_BACK, Money.of(10_000), Money.of(500)));
        }

        @Test
        void householdTaxFloorCoupleBranchesFloorsAndProveFloor() {
            // 1) donationsExpired > 0 (L386), otherFixed == false, poolUnclaimed == true (L400, L407)
            var expiredReq = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donationsCarriedForward(Map.of(Year.of(2021), Money.of(50_000)))
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(10_000)),
                                    living(SAM).withOtherIncome(Money.of(10_000))))
                            .build());
            var proofScope = LossCarriedBackChosen.ProofScope.builder()
                    .way(Way.LOSS_CARRY_BACK)
                    .person(ALEX)
                    .estateProvince(Province.DEFAULT)
                    .gainAtDeath(Money.of(1000))
                    .filingNoise(WorkingMoney.ZERO)
                    .build();
            var fExpired = fixture(expiredReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fExpired.chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("1000")),
                            WorkingMoney.ZERO,
                            false);

            // 2) other with giftsClaimed present (L398, L399 true -> otherFixed == true -> L407)
            var otherFixedReq = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donations(Money.of(50_000))
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000)),
                                    living(SAM)
                                            .withOtherIncome(Money.of(50_000))
                                            .withGiftsClaimed(Money.ZERO)))
                            .build());
            var fOtherFixed = fixture(otherFixedReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fOtherFixed
                    .chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("1000")),
                            WorkingMoney.ZERO,
                            false);

            // 3) fixed == true via finalReturnElections (L396 true)
            var fixedReq = otherFixedReq.withFinalReturnElections(List.of(FinalReturnElections.builder()
                    .deceasedId(ALEX)
                    .way(Way.LOSS_CARRY_BACK)
                    .elections(PersonalTaxElections.builder()
                            .people(List.of(
                                    PersonalTaxElections.Person.builder()
                                            .id(ALEX)
                                            .build(),
                                    PersonalTaxElections.Person.builder()
                                            .id(SAM)
                                            .build()))
                            .build())
                    .build()));
            var fFixed = fixture(fixedReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fFixed.chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("1000")),
                            WorkingMoney.ZERO,
                            false);

            // 4) poolUnclaimed == false, other has unclaimed ownDonations (L402 true)
            var ownUnclaimedReq = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000)),
                                    living(SAM)
                                            .withOtherIncome(Money.of(20_000))
                                            .withOwnGifts(Money.of(50_000))))
                            .build());
            var fOwnUnclaimed = fixture(ownUnclaimedReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fOwnUnclaimed
                    .chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("1000")),
                            WorkingMoney.ZERO,
                            false);

            // 5) poolUnclaimed == false, no ownDonations, other (second deceased) has unclaimed estateGifts (L406 true)
            var estateUnclaimedReq = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000)),
                                    deceased(SAM, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(20_000))
                                            .withEstateGifts(Money.of(50_000))))
                            .build());
            var fEstateUnclaimed = fixture(estateUnclaimedReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fEstateUnclaimed
                    .chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("1000")),
                            WorkingMoney.ZERO,
                            false);

            // 6) poolUnclaimed == false, no ownDonations, no estateGifts unclaimed -> otherUnclaimed == false (L407)
            var noneUnclaimedReq = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donations(Money.of(100))
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000)),
                                    living(SAM).withOtherIncome(Money.of(50_000))))
                            .build());
            var fNoneUnclaimed = fixture(noneUnclaimedReq, true, endpointSearcher(Money.ZERO, Money.ZERO));
            // useRaisedFloor == true with raisesGifts == false (L501, L519, L529) & level < wanted (L516)
            fNoneUnclaimed
                    .chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("1")),
                            WorkingMoney.of(new BigDecimal("100")),
                            true);
            // least != null (L530 true) and least == null (L530 false when target is huge)
            fNoneUnclaimed
                    .chosen()
                    .proveFloor(
                            proofScope, Money.of(10), WorkingMoney.of(new BigDecimal("1000")), WorkingMoney.ZERO, true);
            fNoneUnclaimed
                    .chosen()
                    .proveFloor(
                            proofScope,
                            Money.of(10),
                            WorkingMoney.of(new BigDecimal("999999")),
                            WorkingMoney.ZERO,
                            false);

            // proveFloor with useRaisedFloor == true && raisesGifts == true (L529 true) & precedingYears non-empty
            // (L503)
            var raisesCouple = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(60_000))
                                            .withEstateGifts(Money.of(50_000)),
                                    living(SAM).withOtherIncome(Money.of(100_000))))
                            .precedingYears(List.of(PersonalTaxRequest.builder()
                                    .year(Year.of(2025))
                                    .people(List.of(living(ALEX).withOtherIncome(Money.of(50_000))))
                                    .build()))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(50_000))
                            .build()));
            var fRaisesPrec = fixture(raisesCouple, true, endpointSearcher(Money.ZERO, Money.ZERO));
            fRaisesPrec
                    .chosen()
                    .proveFloor(
                            proofScope, Money.of(10), WorkingMoney.of(new BigDecimal("1000")), WorkingMoney.ZERO, true);

            // floorsApply (L459-466), floorUpTo (L476, L479), floorsHold (L537, L539)
            assertThat(fNoneUnclaimed.chosen().floorsApply(Way.DOUBLE_TAX, ALEX, fNoneUnclaimed.withoutShares()))
                    .isFalse();
            assertThat(fNoneUnclaimed.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fNoneUnclaimed.withoutShares()))
                    .isTrue();
            var fNotChoosing = fixture(noneUnclaimedReq, false, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fNotChoosing.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fNotChoosing.withoutShares()))
                    .isFalse();
            var fNoSearcher = fixture(noneUnclaimedReq, true, null);
            assertThat(fNoSearcher.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fNoSearcher.withoutShares()))
                    .isFalse();
            var fInFull = fixture(
                    noneUnclaimedReq.withPolicy(SharesAtDeathPolicy.builder()
                            .lossCarriedBack(SharesAtDeathPolicy.LossCarriedBack.IN_FULL)
                            .build()),
                    true,
                    endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fInFull.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fInFull.withoutShares()))
                    .isFalse();
            var fGiven = fixture(
                    noneUnclaimedReq.withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .lossCarriedBack(Money.of(10))
                            .build())),
                    true,
                    endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fGiven.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fGiven.withoutShares()))
                    .isFalse();

            // floorUpTo & floorsHold with useRaisedFloor true/false, null rungs, failed proofs, hit/miss
            assertThat(fRaisesPrec.chosen().floorUpTo(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), Money.of(5), true))
                    .isNotNull();
            assertThat(fRaisesPrec.chosen().floorUpTo(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), Money.of(5), false))
                    .isNull();
            assertThat(fRaisesPrec.chosen().floorsHold(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), true))
                    .isTrue();
            assertThat(fRaisesPrec.chosen().floorsHold(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), false))
                    .isTrue();

            var baseKey = List.<Object>of(ALEX, Way.LOSS_CARRY_BACK, Money.of(1000), Optional.empty(), false);
            fRaisesPrec.context().asking().finalReturnsTaxCarriedBack.put(baseKey, failedNeverBelow());
            fRaisesPrec
                    .context()
                    .asking()
                    .floorsCarriedBack
                    .put(baseKey, new TreeMap<>(Map.of(Money.of(10), WorkingMoney.ZERO)));
            assertThat(fRaisesPrec.chosen().floorUpTo(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), Money.of(5), false))
                    .isNull();
            assertThat(fRaisesPrec.chosen().floorsHold(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), false))
                    .isFalse();

            // raisesGifts: couple where SAM is first and ALEX has 0 estateGifts (L659)
            var samFirstZero = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .people(List.of(living(SAM), deceased(ALEX, LocalDate.parse("2026-06-15"))))
                            .build())
                    .withEstates(List.of(Estate.builder()
                            .deceasedId(ALEX)
                            .donations(Money.of(100))
                            .build()));
            assertThat(fixture(samFirstZero, true, null).chosen().raisesGifts(Way.LOSS_CARRY_BACK, ALEX))
                    .isFalse();
        }

        @Test
        void premiseChecksMonotonicityForeignTaxAndLeastTax() {
            var base = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donations(Money.of(100))
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withOtherIncome(Money.of(100_000)),
                                    living(SAM).withOtherIncome(Money.of(50_000))))
                            .build());
            var fBase = fixture(base, true, endpointSearcher(Money.ZERO, Money.ZERO));

            // withoutShares.precedingYears() non-empty -> hits L553, L574, L620
            var reassessedYear = PersonalTaxResponse.ReassessedYear.builder()
                    .year(Year.of(2025))
                    .people(Map.of())
                    .build();
            var withReassessed = fBase.withoutShares().withPrecedingYears(List.of(reassessedYear));
            assertThat(fBase.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, withReassessed))
                    .isFalse();
            // Also hit wholeExcessStands L228 (reassesses true when !premise and !hasGifts)
            fBase.chosen()
                    .capitalLossesTransferred(
                            Way.LOSS_CARRY_BACK,
                            ALEX,
                            Money.of(10),
                            Money.of(1000),
                            estatesYear(Money.ZERO),
                            withReassessed);

            // employmentIncomeOwedAtDeath > 0 (L576 first, L621)
            var owed = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(100_000))
                                    .withEmploymentIncomeOwedAtDeath(Money.of(1000))))
                            .build());
            var fOwed = fixture(owed, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fOwed.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fOwed.withoutShares()))
                    .isFalse();
            assertThat(fOwed.chosen()
                            .isMonotone(Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), Money.of(10), fOwed.withoutShares()))
                    .isFalse();

            // foreignNonBusinessTaxPaid > 0 (L576 second, L641, L644, L646, L647)
            var foreignNoGifts = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(100_000))
                                    .withInterestAndInvestmentIncome(Money.of(5000))
                                    .withForeignNonBusinessIncome(Money.of(5000))
                                    .withForeignNonBusinessTaxPaid(Money.of(500))))
                            .build());
            var fForeignNoGifts = fixture(foreignNoGifts, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fForeignNoGifts.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fForeignNoGifts.withoutShares()))
                    .isFalse();
            assertThat(fForeignNoGifts
                            .chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(1000),
                                    Money.of(10),
                                    fForeignNoGifts.withoutShares()))
                    .isTrue();

            // foreignTax > 0 with gifts: headroom (L644 false, L646 true, L647 true)
            var foreignHeadroom = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(100_000))
                                    .withInterestAndInvestmentIncome(Money.of(5000))
                                    .withForeignNonBusinessIncome(Money.of(5000))
                                    .withForeignNonBusinessTaxPaid(Money.of(500))
                                    .withOwnGifts(Money.of(500))))
                            .build());
            var fForeignHeadroom = fixture(foreignHeadroom, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fForeignHeadroom
                            .chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(1000),
                                    Money.of(10),
                                    fForeignHeadroom.withoutShares()))
                    .isTrue();

            // foreignTax > 0 with s. 20(12) deduction taken (L646 false)
            var foreignDeducted = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(100_000))
                                    .withInterestAndInvestmentIncome(Money.of(5000))
                                    .withForeignNonBusinessIncome(Money.of(5000))
                                    .withForeignNonBusinessTaxPaid(Money.of(500))
                                    .withForeignNonBusinessIncomeTaxDeducted(Money.of(100))
                                    .withOwnGifts(Money.of(500))))
                            .build());
            var fForeignDeducted = fixture(foreignDeducted, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fForeignDeducted
                            .chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(1000),
                                    Money.of(10),
                                    fForeignDeducted.withoutShares()))
                    .isFalse();

            // foreignTax > 0, no s. 20(12) deduction, basicFederalTax < foreignTax (L646 true, L647 false)
            var foreignLowTax = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withInterestAndInvestmentIncome(Money.of(25_000))
                                    .withForeignNonBusinessIncome(Money.of(25_000))
                                    .withForeignNonBusinessTaxPaid(Money.of(3500))
                                    .withForeignNonBusinessIncomeTaxDeducted(Money.ZERO)
                                    .withOwnGifts(Money.of(500))))
                            .build());
            var fForeignLowTax = fixture(foreignLowTax, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fForeignLowTax
                            .chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(1000),
                                    Money.of(10),
                                    fForeignLowTax.withoutShares()))
                    .isFalse();

            // Couple with medicalExpenses (L583), childCarePayments (L582), dependant medicalExpenses (L585), t1032
            // (L587)
            var coupleMedical = base.withFinalReturns(base.getFinalReturns()
                    .withPeople(List.of(
                            deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(100_000))
                                    .withMedicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                            .payerId(ALEX)
                                            .amount(Money.of(5000))
                                            .build())),
                            living(SAM).withOtherIncome(Money.of(50_000)))));
            var fMedical = fixture(coupleMedical, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fMedical.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fMedical.withoutShares()))
                    .isFalse();

            var coupleChildCare = base.withFinalReturns(PersonalTaxRequest.builder()
                    .year(YEAR)
                    .couple(true)
                    .donations(Money.of(100))
                    .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                            .id(CHILD)
                            .age(5)
                            .build()))
                    .people(List.of(
                            deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(100_000))
                                    .withChildCarePayments(List.of(PersonalTaxRequest.ChildCarePayment.builder()
                                            .dependantId(CHILD)
                                            .amount(Money.of(1000))
                                            .build())),
                            living(SAM).withOtherIncome(Money.of(50_000))))
                    .build());
            var fChildCare = fixture(coupleChildCare, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fChildCare.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fChildCare.withoutShares()))
                    .isFalse();

            var coupleDepMedical = base.withFinalReturns(base.getFinalReturns()
                    .withDependants(List.of(PersonalTaxRequest.Dependant.builder()
                            .id(CHILD)
                            .age(5)
                            .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                    .payerId(ALEX)
                                    .amount(Money.of(1000))
                                    .build()))
                            .build())));
            var fDepMedical = fixture(coupleDepMedical, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fDepMedical.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fDepMedical.withoutShares()))
                    .isFalse();

            var couplePension = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donations(Money.of(100))
                            .people(List.of(
                                    deceased(ALEX, LocalDate.parse("2026-06-15"))
                                            .withAge(70)
                                            .withPensionPlanIncome(Money.of(40_000)),
                                    living(SAM).withAge(70).withOtherIncome(Money.of(10_000))))
                            .build());
            var fPension = fixture(couplePension, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fPension.chosen().floorsApply(Way.LOSS_CARRY_BACK, ALEX, fPension.withoutShares()))
                    .isFalse();

            // isMonotone: no non-monotone feature (L601 true), unknown person (L636), filed.precedingYears non-empty
            // (L632)
            var fPlain = fixture(baseRequest(), true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fPlain.chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), Money.of(10), fPlain.withoutShares()))
                    .isTrue();
            assertThat(fForeignHeadroom
                            .chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK,
                                    CASEY,
                                    Money.of(1000),
                                    Money.of(10),
                                    fForeignHeadroom.withoutShares()))
                    .isFalse();

            var withPriorYear = baseRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15"))
                                    .withOtherIncome(Money.of(10_000))
                                    .withOwnGifts(Money.of(50_000))))
                            .precedingYears(List.of(PersonalTaxRequest.builder()
                                    .year(Year.of(2025))
                                    .people(List.of(living(ALEX).withOtherIncome(Money.of(100_000))))
                                    .build()))
                            .build());
            var fPrior = fixture(withPriorYear, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fPrior.chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK, ALEX, Money.of(1000), Money.of(10), fPrior.withoutShares()))
                    .isFalse();
            assertThat(fPrior.chosen()
                            .isMonotone(
                                    Way.LOSS_CARRY_BACK,
                                    ALEX,
                                    Money.of(1000),
                                    Money.of(10),
                                    fPrior.withoutShares().withPrecedingYears(List.of())))
                    .isFalse();

            // leastTax (L777, L782, L783, L792)
            assertThat(fPlain.chosen().leastTax(Way.DOUBLE_TAX, ALEX, Money.of(100), Money.of(1000), WorkingMoney.ZERO))
                    .isNotNull();
            assertThat(fPlain.chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.ZERO, Money.of(1000), WorkingMoney.ZERO))
                    .isNotNull();
            assertThat(fPlain.chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.of(100), Money.of(1000), WorkingMoney.ZERO))
                    .isNotNull();
            assertThat(fForeignHeadroom
                            .chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.of(10), Money.of(1000), WorkingMoney.ZERO))
                    .isNotNull();
            assertThat(fPrior.chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.of(10), Money.of(1000), WorkingMoney.ZERO))
                    .isNotNull();

            // Couple with taxAt(0) == 0 (L792 first true)
            var zeroTaxCouple = coupleRequest()
                    .withFinalReturns(PersonalTaxRequest.builder()
                            .year(YEAR)
                            .couple(true)
                            .donations(Money.of(100))
                            .people(List.of(deceased(ALEX, LocalDate.parse("2026-06-15")), living(SAM)))
                            .build());
            var fZeroTax = fixture(zeroTaxCouple, true, endpointSearcher(Money.ZERO, Money.ZERO));
            assertThat(fZeroTax.chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.of(100), Money.of(100), WorkingMoney.ZERO))
                    .isNotNull();

            // Couple with taxAt(0) > 0 and taxAt(most) == 0 (L792 first false, second true)
            assertThat(fZeroTax.chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.of(50_000), Money.of(50_000), WorkingMoney.ZERO))
                    .isNotNull();

            // Couple with taxAt(0) > 0 and taxAt(most) > 0 on tiny $10 range (L792 both false -> Optimum.lowest)
            assertThat(fBase.chosen()
                            .leastTax(Way.LOSS_CARRY_BACK, ALEX, Money.of(10), Money.of(1000), WorkingMoney.ZERO))
                    .isNotNull();
        }
    }

    @Nested
    class EndToEndRefusalsPart1 {

        private void assertRefused(SharesAtDeathRequest request, ValidationError... expected) {
            assertThatThrownBy(() -> SharesAtDeathTestUtils.calculate(request))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
        }

        @Test
        void refusesAtDeathClosedCorporation() {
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
                                                            .cash(Money.of(30000))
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
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(60000))
                                                            .paidUpCapital(Money.of(100))
                                                            .build())
                                                    .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "atDeaths[0].corporations",
                            "must be the request's corporations, each once as it stood immediately before the death, any a holding passing to the spouse names, and any closed since, each a subsidiary another of them lists"));
        }

        @Test
        void refusesAtDeathCorporations() {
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
                                                    .cash(Money.of(100000))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .atDeath(AtDeath.builder()
                                    .windUpYear(Year.of(2027))
                                    .corporations(List.of(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(100000))
                                                            .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                                    .corporationId(CorporationId.of("ghost"))
                                                                    .build()))
                                                            .build())
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .windUp(WindUpYear.builder()
                                                            .subsidiaries(List.of(
                                                                    Subsidiary.builder()
                                                                            .corporationId(CorporationId.of("opco"))
                                                                            .build(),
                                                                    Subsidiary.builder()
                                                                            .corporationId(CorporationId.of("ghost"))
                                                                            .build()))
                                                            .build())
                                                    .build()))
                                    .precedingYears(List.of(CorporateTaxRequest.builder()
                                            .year(Year.of(2030))
                                            .corporations(List.of(CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .build()))
                                            .build()))
                                    .deceasedId(PersonId.of("p1"))
                                    .build())
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderCorporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("1"))
                                    .build()))
                            .atDeaths(List.of(AtDeath.builder()
                                    .deceasedId(PersonId.of("p9"))
                                    .windUpYear(Year.of(2027))
                                    .corporations(List.of(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(100000))
                                                            .build())
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .windUp(WindUpYear.builder()
                                                            .subsidiaries(List.of(Subsidiary.builder()
                                                                    .corporationId(CorporationId.of("opco"))
                                                                    .build()))
                                                            .build())
                                                    .build()))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "atDeath.corporations[0].windUp.shareholders[0].corporationId",
                            "must be another of atDeath's corporations"),
                    ValidationError.of(
                            "atDeath.deceasedId",
                            "must be left out: atDeath is every death's, atDeaths[] a particular one's"),
                    ValidationError.of(
                            "atDeath.precedingYears[0].year",
                            "must be one of the three years before the year the corporations wind up in or its own"),
                    ValidationError.of(
                            "atDeath.corporations[1].windUp.subsidiaries[1].corporationId",
                            "must be another corporation in the request, winding up"),
                    ValidationError.of(
                            "atDeaths[0].deceasedId", "must be one of the request's people who died, each once"));
        }

        @Test
        void refusesAtDeathCycle() {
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
                                                    .cash(Money.of(100000))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("opco"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .atDeath(AtDeath.builder()
                                    .windUpYear(Year.of(2200))
                                    .corporations(List.of(
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("opco"))
                                                    .name("OpCo")
                                                    .windUp(WindUpYear.builder()
                                                            .cash(Money.of(100000))
                                                            .subsidiaries(List.of(Subsidiary.builder()
                                                                    .corporationId(CorporationId.of("holdco"))
                                                                    .build()))
                                                            .build())
                                                    .build(),
                                            CorporateTaxYear.builder()
                                                    .id(CorporationId.of("holdco"))
                                                    .name("HoldCo")
                                                    .windUp(WindUpYear.builder()
                                                            .subsidiaries(List.of(Subsidiary.builder()
                                                                    .corporationId(CorporationId.of("opco"))
                                                                    .build()))
                                                            .build())
                                                    .build()))
                                    .build())
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderCorporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("1"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "atDeath.windUpYear",
                            "must be the year of the death, the one before or the next: the corporations' taxation year as they stood immediately before the death ends in it"),
                    ValidationError.of("atDeath.corporations", "dividends between corporations can't go in a circle"));
        }

        @Test
        void refusesCapitalDividendElected() {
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
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(2000000))
                                                    .capitalDividendElected(Money.of(500000))
                                                    .build())
                                            .opening(Opening.builder()
                                                    .notional(SharesAtDeathTestUtils.notional(
                                                            Money.ZERO, Money.ZERO, Money.ZERO, Money.of(1000000)))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .build())
                                            .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .sharesAdjustedCostBase(Money.of(1000000))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .fiftyPercentSolutionCapitalDividend(Money.of(400000))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("opco"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .fiftyPercentSolutionCapitalDividend(Money.of(-1))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[1].fiftyPercentSolutionCapitalDividend", "must be greater than or equal to 0"),
                    ValidationError.of(
                            "holdings[0].fiftyPercentSolutionCapitalDividend",
                            "must not be given where the corporation's windUp gives capitalDividendElected"));
        }

        @Test
        void refusesClaimsAndWindUpYear() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2030))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-08-15"))
                                                    .id(PersonId.of("p2"))
                                                    .name("Sam")
                                                    .age(78)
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
                            .fixedClaims(List.of(
                                    FixedClaim.builder()
                                            .id("pref")
                                            .corporationId(CorporationId.of("holdco"))
                                            .redemptionValue(Money.of(10000))
                                            .build(),
                                    FixedClaim.builder()
                                            .id("pref")
                                            .corporationId(CorporationId.of("holdco"))
                                            .redemptionValue(Money.of(-1))
                                            .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .fixedClaimShares(List.of(
                                                    FixedClaimShare.builder()
                                                            .claimId("pref")
                                                            .share(Rate.of("0.6"))
                                                            .build(),
                                                    FixedClaimShare.builder()
                                                            .claimId("other")
                                                            .share(Rate.of("0.5"))
                                                            .build()))
                                            .distributions(Distributions.builder()
                                                    .windUp(Distribution.builder()
                                                            .paidUpCapital(Money.of(50))
                                                            .capital(Money.ZERO)
                                                            .eligible(Money.of(-1))
                                                            .build())
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("p2"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .payoutShare(Rate.of("0.5"))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("pref")
                                                    .share(Rate.of("0.6"))
                                                    .build()))
                                            .build()))
                            .build(),
                    ValidationError.of("fixedClaims[1].id", "duplicate id pref"),
                    ValidationError.of(
                            "windUpYear",
                            "must be within the estate's first three taxation years: the year of death to three years on"),
                    ValidationError.of(
                            "holdings[0].distributions.windUp.eligible", "must be greater than or equal to 0"),
                    ValidationError.of(
                            "holdings[0].fixedClaimShares", "must be one of the holding's corporation's fixed claims"),
                    ValidationError.of("fixedClaims[1].redemptionValue", "must be greater than or equal to 0"),
                    ValidationError.of("holdings[1].fixedClaimShares", "must add up to no more than all of claim pref"),
                    ValidationError.of("holdings[0].distributions.windUp.nonEligible", "must not be null"));
        }

        @Test
        void refusesClasses() {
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
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.ZERO, Money.ZERO, Money.ZERO, Money.of(150000)))
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(200000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("holdco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("preferred")
                                            .share(Rate.of("1"))
                                            .sharesAdjustedCostBase(Money.of(100000))
                                            .sharesPaidUpCapital(Money.of(60000))
                                            .build()))
                                    .sharesAdjustedCostBase(Money.of(100000))
                                    .sharesPaidUpCapital(Money.of(50000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].fixedClaimShares",
                            "must each give sharesAdjustedCostBase and sharesPaidUpCapital, with the holding's sharesPaidUpCapital, adding up to no more than the holding's"));
        }

        @Test
        void refusesCorporationsOwnOutsideAssociates() {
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
                                            .associatedGroup("alex")
                                            .outsideAssociates(OutsideAssociates.builder()
                                                    .adjustedAggregateInvestmentIncome(Money.of(60000))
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
                            "corporations[2].outsideAssociates",
                            "must be left out where the routes are written: the associates outside the request go in outsideAssociates[], and the request's own outside a wind-up's group are taken from their years"));
        }

        @Test
        void refusesDividendsOfClasses() {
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
                                    .opening(Opening.builder()
                                            .notional(SharesAtDeathTestUtils.notional(
                                                    Money.ZERO, Money.ZERO, Money.ZERO, Money.of(150000)))
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(200000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("holdco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("preferred")
                                            .share(Rate.of("1"))
                                            .sharesAdjustedCostBase(Money.of(100000))
                                            .sharesPaidUpCapital(Money.of(50000))
                                            .capitalDividendsReceived(Money.of(20000))
                                            .build()))
                                    .sharesAdjustedCostBase(Money.of(100000))
                                    .sharesPaidUpCapital(Money.of(50000))
                                    .capitalDividendsReceived(Money.of(10000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].fixedClaimShares",
                            "must give capitalDividendsReceived and taxableDividendsReceived, with those on the old shares, and capitalDividendsReceivedByTheEstate and taxableDividendsReceivedByTheEstate adding up to no more than the holding's, and oldShareAdjustedCostBase with the old shares' dividends"));
        }

        @Test
        void refusesEstateDividendsBeforeTheWindUp() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-12-31"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-12-31"))
                                                    .id(PersonId.of("p2"))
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
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(200000))
                                                    .paidUpCapital(Money.of(50000))
                                                    .build())
                                            .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("preferred")
                                    .corporationId(CorporationId.of("holdco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("opco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .capitalDividendsReceivedByTheEstate(Money.of(1000))
                                            .taxableDividendsReceivedByTheEstate(Money.of(1000))
                                            .pipeline(Holding.Pipeline.builder()
                                                    .purchaserCorporationId(CorporationId.of("newco"))
                                                    .distributedOnWindingUp(false)
                                                    .outlaysAndExpenses(Money.of(2000))
                                                    .build())
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("p2"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("preferred")
                                                    .share(Rate.of("1"))
                                                    .sharesAdjustedCostBase(Money.of(100000))
                                                    .sharesPaidUpCapital(Money.of(50000))
                                                    .taxableDividendsReceivedByTheEstate(Money.of(20000))
                                                    .build()))
                                            .sharesAdjustedCostBase(Money.of(100000))
                                            .sharesPaidUpCapital(Money.of(50000))
                                            .taxableDividendsReceivedByTheEstate(Money.of(10000))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].taxableDividendsReceivedByTheEstate",
                            "must be 0 with pipeline: the estate sells the shares immediately after the death"),
                    ValidationError.of(
                            "holdings[1].fixedClaimShares",
                            "must give capitalDividendsReceived and taxableDividendsReceived, with those on the old shares, and capitalDividendsReceivedByTheEstate and taxableDividendsReceivedByTheEstate adding up to no more than the holding's, and oldShareAdjustedCostBase with the old shares' dividends"),
                    ValidationError.of(
                            "holdings[0].capitalDividendsReceivedByTheEstate",
                            "must be 0 with pipeline: the estate sells the shares immediately after the death"));
        }

        @Test
        void refusesEstateNull() {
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
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .estates(Collections.<Estate>singletonList(null))
                            .build(),
                    ValidationError.of("estates[0]", "must not be null"));
        }

        @Test
        void refusesEstateTaxYearEnd() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2027))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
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
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("0.5"))
                                    .sharesAdjustedCostBase(Money.of(50))
                                    .build()))
                            .inflationRate(Rate.of("0.02"))
                            .estates(List.of(Estate.builder()
                                    .deceasedId(PersonId.of("p1"))
                                    .taxYearEnd(LocalDate.parse("2029-12-30"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "estates[0].taxYearEnd",
                            "must end in the wind-up's year or the next, within the estate's first three taxation years from the death"));
        }

        @Test
        void refusesEstateTaxYearEndBeforeTheClosing() {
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
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .taxYearEnd(LocalDate.parse("2027-06-30"))
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .build()))
                            .inflationRate(Rate.of("0.02"))
                            .estates(List.of(Estate.builder()
                                    .deceasedId(PersonId.of("p1"))
                                    .taxYearEnd(LocalDate.parse("2027-01-31"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "estates[0].taxYearEnd",
                            "must end on or after the closing of each corporation the deceased's shares are in, and less than twelve months after it (s. 249(5)): one closes 2027-06-30"));
        }

        @Test
        void refusesEstateYearClosingsApart() {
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
                                            .taxYearEnd(LocalDate.parse("2027-03-31"))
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
                                                    .build())
                                            .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("opco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "windUpYear",
                            "must have the deceased's corporations close within one of the estate's taxation years of twelve months from the death, or the estate's taxYearEnd given: one closes 2027-03-31"));
        }

        @Test
        void refusesEstateYearClosingsApartLeapDay() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2030))
                            .windUpYear(Year.of(2032))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2030-03-01"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(70)
                                            .build()))
                                    .build())
                            .corporations(List.of(
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .taxYearEnd(LocalDate.parse("2032-02-29"))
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
                                                    .build())
                                            .build()))
                            .holdings(List.of(
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("opco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .build(),
                                    Holding.builder()
                                            .holderId(PersonId.of("p1"))
                                            .corporationId(CorporationId.of("holdco"))
                                            .sharesAdjustedCostBase(Money.of(100))
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "windUpYear",
                            "must have the deceased's corporations close within one of the estate's taxation years of twelve months from the death, or the estate's taxYearEnd given: one closes 2032-02-29"));
        }

        @Test
        void refusesEstateYearPastTheThird() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .windUpYear(Year.of(2029))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-12-31"))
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
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .payoutShare(Rate.of("0.5"))
                                    .sharesAdjustedCostBase(Money.of(50))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "windUpYear",
                            "must be within the estate's first three taxation years, the third ending 2029-12-30: a corporation closes after it"));
        }

        @Test
        void refusesFields() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .age(80)
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                            .fromCorporationId(CorporationId.of("holdco"))
                                            .build()))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(-1))
                                    .sharesFairMarketValue(Money.of(-2))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "corporations[0].dividendsReceived[0].fromCorporationId",
                            "must be another corporation's id"),
                    ValidationError.of("holdings[0].holderId", "must not be null"),
                    ValidationError.of("holdings[0].sharesFairMarketValue", "must be greater than or equal to 0"),
                    ValidationError.of(
                            "corporations[0].dividendsReceived[0].fromCorporationId",
                            "must be from a payer outside the request: a corporation in it pays its parent through windUp.subsidiaries"),
                    ValidationError.of("corporations[0].windUp", "must not be null"),
                    ValidationError.of("finalReturns.people[0].id", "must not be null"),
                    ValidationError.of("holdings[0].sharesAdjustedCostBase", "must be greater than or equal to 0"));
        }

        @Test
        void refusesFinalReturnElections() {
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
                                    .dependants(Collections.<PersonalTaxRequest.Dependant>singletonList(null))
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .jointly(true)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .dependants(List.of(PersonalTaxElections.Dependant.builder()
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .dependants(List.of(PersonalTaxElections.Dependant.builder()
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p2"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(-1))
                                                            .build()))
                                                    .dependants(List.of(PersonalTaxElections.Dependant.builder()
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .dependants(List.of(PersonalTaxElections.Dependant.builder()
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p9"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .dependants(List.of(PersonalTaxElections.Dependant.builder()
                                                            .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of("finalReturnElections[4]", "must name a filing no other entry names"),
                    ValidationError.of(
                            "finalReturnElections[5].deceasedId",
                            "must be one of finalReturns' people dying in the year"),
                    ValidationError.of(
                            "finalReturnElections[3].elections.people[0].giftsClaimed",
                            "must be greater than or equal to 0"),
                    ValidationError.of("finalReturns.dependants[0]", "must not be null"),
                    ValidationError.of(
                            "finalReturnElections[2].elections.people",
                            "must be finalReturns' people, in its order and as many"),
                    ValidationError.of(
                            "finalReturnElections[1]",
                            "must name a filing the calculation reports: a holding's holder in a way, the joint filing of two deaths, the returns without the shares, or a holder alone where every holding passes to the spouse"),
                    ValidationError.of(
                            "finalReturnElections[2].elections.dependants", "must be as many as finalReturns'"),
                    ValidationError.of(
                            "finalReturnElections[0].jointly",
                            "must be left out with fewer than two deaths in the year"));
        }

        @Test
        void refusesFinalReturnElectionsNotGiven() {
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
                                    .donations(Money.of(1000))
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(1000))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(1000))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(1000))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of("finalReturnElections[0].elections", "must give Schedule 9 line 34000"));
        }

        @Test
        void refusesFinalReturnElectionsOwn() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .giftsClaimed(Money.of(500))
                                            .build()))
                                    .donations(Money.of(1000))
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(400))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturnElections[1].elections.people[0].giftsClaimed",
                            "must be the person's own where it gives it"));
        }

        @Test
        void refusesFinalReturnElectionsRefused() {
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(5))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .giftsClaimed(Money.of(5))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturnElections[3].elections.people[0].giftsClaimed",
                            "must be at most their own gifts and the household's: $0.00"),
                    ValidationError.of(
                            "finalReturnElections[2].elections.people[0].giftsClaimed",
                            "must be at most their own gifts and the household's: $0.00"));
        }

        @Test
        void refusesFinalReturnElectionsRefusedOnFinalReturns() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .giftsClaimed(Money.of(5))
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(PersonalTaxElections.Person.builder()
                                                            .id(PersonId.of("p1"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturns.people[0].giftsClaimed",
                            "must be at most their own gifts and the household's: $0.00"));
        }

        @Test
        void refusesFinalReturnElectionsRefusedTwice() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .otherIncome(Money.of(20000))
                                                    .supportsSpouse(false)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("p2"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .otherIncome(Money.of(40000))
                                                    .giftsClaimed(Money.of(500))
                                                    .build()))
                                    .donations(Money.of(1000))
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .giftsClaimed(Money.of(500))
                                                                    .t1032(
                                                                            PersonalTaxRequest.PensionSplitElection
                                                                                    .builder()
                                                                                    .splitPensionAmount(Money.ZERO)
                                                                                    .build())
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .giftsClaimed(Money.of(500))
                                                                    .t1032(
                                                                            PersonalTaxRequest.PensionSplitElection
                                                                                    .builder()
                                                                                    .splitPensionAmount(Money.ZERO)
                                                                                    .build())
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .giftsClaimed(Money.of(1000))
                                                                    .t1032(
                                                                            PersonalTaxRequest.PensionSplitElection
                                                                                    .builder()
                                                                                    .splitPensionAmount(Money.ZERO)
                                                                                    .build())
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .giftsClaimed(Money.of(1000))
                                                                    .t1032(
                                                                            PersonalTaxRequest.PensionSplitElection
                                                                                    .builder()
                                                                                    .splitPensionAmount(Money.ZERO)
                                                                                    .build())
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturnElections[2].elections.people[0].giftsClaimed",
                            "with the other's, must claim at most the household's gifts past their own: $1000.00"),
                    ValidationError.of(
                            "finalReturnElections[3].elections.people[0].giftsClaimed",
                            "with the other's, must claim at most the household's gifts past their own: $1000.00"),
                    ValidationError.of(
                            "finalReturns.people[1].giftsClaimed",
                            "with the other's, must claim at most the household's gifts past their own: $1000.00 (finalReturnElections[2], [3])"));
        }

        @Test
        void refusesFinalReturnElectionsUnmatched() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-07-01"))
                                                    .id(PersonId.of("p2"))
                                                    .name("Sam")
                                                    .age(78)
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
                            .finalReturnElections(List.of(
                                    FinalReturnElections.builder()
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.LOSS_CARRY_BACK)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p1"))
                                            .way(Way.FIFTY_PERCENT_SOLUTION)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build(),
                                    FinalReturnElections.builder()
                                            .deceasedId(PersonId.of("p2"))
                                            .way(Way.DOUBLE_TAX)
                                            .elections(PersonalTaxElections.builder()
                                                    .people(List.of(
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p1"))
                                                                    .build(),
                                                            PersonalTaxElections.Person.builder()
                                                                    .id(PersonId.of("p2"))
                                                                    .build()))
                                                    .build())
                                            .build()))
                            .build(),
                    ValidationError.of(
                            "finalReturnElections[4]",
                            "must name a filing the calculation reports: a holding's holder in a way, the joint filing of two deaths, the returns without the shares, or a holder alone where every holding passes to the spouse"));
        }

        @Test
        void refusesFixedClaimNotItsClass() {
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
                                            .shareClasses(List.of(
                                                    WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("preferred"))
                                                            .paidUpCapital(Money.of(50))
                                                            .redemptionValue(Money.of(100))
                                                            .issuedShares(new BigDecimal("10"))
                                                            .build(),
                                                    WindUpYear.ClassOfShares.builder()
                                                            .id(ShareClassId.of("common"))
                                                            .paidUpCapital(Money.of("0.02"))
                                                            .issuedShares(new BigDecimal("100"))
                                                            .build()))
                                            .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                    .holderId(PartyId.of("p1"))
                                                    .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                    .holdings(List.of(
                                                            WindUpYear.SharesOfAClass.builder()
                                                                    .shareClassId(ShareClassId.of("common"))
                                                                    .shares(new BigDecimal("25"))
                                                                    .build(),
                                                            WindUpYear.SharesOfAClass.builder()
                                                                    .shareClassId(ShareClassId.of("preferred"))
                                                                    .shares(new BigDecimal("10"))
                                                                    .build()))
                                                    .build()))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .payoutShare(Rate.of("0.25"))
                                    .sharesAdjustedCostBase(Money.ZERO)
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("pref")
                                            .shares(new BigDecimal("5"))
                                            .issuedShares(new BigDecimal("10"))
                                            .build()))
                                    .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("pref")
                                    .corporationId(CorporationId.of("opco"))
                                    .shareClassId(ShareClassId.of("preferred"))
                                    .redemptionValue(Money.of(100))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "fixedClaims[0].redemptionValue",
                            "must not be given beside shareClassId: the class's redemption value is the claim's"),
                    ValidationError.of(
                            "holdings[0].fixedClaimShares",
                            "must leave out share, shares, issuedShares and sharesPaidUpCapital for claim pref: its class's on the wind-up are the claim's"));
        }

        @Test
        void refusesOldSharesDividends() {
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
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(12000))
                                            .paidUpCapital(Money.of(12000))
                                            .build())
                                    .build()))
                            .fixedClaims(List.of(FixedClaim.builder()
                                    .id("frozen")
                                    .corporationId(CorporationId.of("opco"))
                                    .redemptionValue(Money.of(100000))
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .fixedClaimShares(List.of(FixedClaimShare.builder()
                                            .claimId("frozen")
                                            .share(Rate.of("1"))
                                            .sharesAdjustedCostBase(Money.of(50000))
                                            .sharesPaidUpCapital(Money.of(12000))
                                            .capitalDividendsReceived(Money.of(1000))
                                            .oldShareCapitalDividendsReceived(Money.of(30000))
                                            .oldShareTaxableDividendsReceived(Money.of(5000))
                                            .build()))
                                    .sharesAdjustedCostBase(Money.of(50000))
                                    .sharesPaidUpCapital(Money.of(12000))
                                    .capitalDividendsReceived(Money.of(31000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].fixedClaimShares",
                            "must give capitalDividendsReceived and taxableDividendsReceived, with those on the old shares, and capitalDividendsReceivedByTheEstate and taxableDividendsReceivedByTheEstate adding up to no more than the holding's, and oldShareAdjustedCostBase with the old shares' dividends"));
        }

        @Test
        void refusesOtherHoldings() {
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
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .investments(Money.of(600000))
                                                    .investmentsCostBase(Money.of(400000))
                                                    .paidUpCapital(Money.of(100))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("midco"))
                                            .name("MidCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(1000))
                                                    .build())
                                            .build(),
                                    CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(1000))
                                                    .subsidiaries(List.of(Subsidiary.builder()
                                                            .corporationId(CorporationId.of("midco"))
                                                            .payoutShare(Rate.of("1"))
                                                            .build()))
                                                    .build())
                                            .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .build()))
                            .otherHoldings(List.of(
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("elsewhere"))
                                            .payoutShare(Rate.of("0.5"))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .holderCorporationId(CorporationId.of("holdco"))
                                            .fixedClaimShares(List.of(FixedClaimShare.builder()
                                                    .claimId("none")
                                                    .share(Rate.of("0.5"))
                                                    .build()))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .holderCorporationId(CorporationId.of("midco"))
                                            .payoutShare(Rate.of("0.6"))
                                            .build(),
                                    OtherHolding.builder()
                                            .corporationId(CorporationId.of("midco"))
                                            .holderCorporationId(CorporationId.of("holdco"))
                                            .payoutShare(Rate.of("0.1"))
                                            .build()))
                            .build(),
                    ValidationError.of("otherHoldings[1].holderCorporationId", "must be another of the corporations"),
                    ValidationError.of(
                            "otherHoldings[3].holderCorporationId",
                            "must not be held, through others, by the corporation it holds"),
                    ValidationError.of(
                            "otherHoldings[2].holderCorporationId",
                            "must not be held, through others, by the corporation it holds"),
                    ValidationError.of(
                            "otherHoldings[2].payoutShare",
                            "must leave the corporation's holdings no more than all its payout"),
                    ValidationError.of(
                            "corporations[2].windUp.subsidiaries[0].corporationId",
                            "must be one of otherHoldings, held by this corporation"),
                    ValidationError.of("otherHoldings[0].corporationId", "must be one of the corporations"),
                    ValidationError.of(
                            "otherHoldings[1].fixedClaimShares",
                            "must be one of the holding's corporation's fixed claims"),
                    ValidationError.of(
                            "otherHoldings[1].payoutShare", "must give payoutShare or shares and issuedShares"));
        }

        @Test
        void refusesOutsideInsuredDeath() {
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
                                                    .id(PolicyId.of("policy-on-sam"))
                                                    .date(LocalDate.parse("2026-03-01"))
                                                    .proceeds(Money.of(50000))
                                                    .adjustedCostBasis(Money.of(10000))
                                                    .build()))
                                    .build()))
                            .lifeInsurancePolicies(List.of(
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .cashSurrenderValue(Money.of(12000))
                                            .adjustedCostBasis(Money.of(20000))
                                            .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                            .insuredDateOfDeath(LocalDate.parse("2026-06-15"))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p2"))
                                            .lifeInsuranceId(PolicyId.of("policy-on-sam"))
                                            .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "lifeInsurancePolicies[1].insuredDateOfDeath",
                            "must be given for a policy whose proceeds were received in the year on the death of an insured not of the request: whether it was in force immediately before the death turns on it"),
                    ValidationError.of(
                            "lifeInsurancePolicies[0].insuredDateOfDeath",
                            "must be left out: the insured's final return gives their date of death, or no proceeds were received under the policy in the year"));
        }

        @Test
        void refusesPaidUpCapitalNotItsClasses() {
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
                                                    .holderId(PartyId.of("p1"))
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
                                    .sharesPaidUpCapital(Money.of(1))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].sharesPaidUpCapital",
                            "must be left out: the corporation's wind-up gives its share classes, whose paid-up capital is the holders' by their shares (s. 89(1), 84(2))"));
        }

        @Test
        void refusesPipelinePaidUpCapitalPastConsideration() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                            .dateOfDeath(LocalDate.parse("2026-06-15"))
                                            .id(PersonId.of("p1"))
                                            .name("Alex")
                                            .age(80)
                                            .otherIncome(Money.of(300000))
                                            .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .taxYearEnd(LocalDate.parse("2026-12-31"))
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .sharesAdjustedCostBase(Money.of(100))
                                    .way(Way.PIPELINE)
                                    .pipeline(Holding.Pipeline.builder()
                                            .purchaserCorporationId(CorporationId.of("newco"))
                                            .distributedOnWindingUp(false)
                                            .valuationDayExcess(Money.of(25000))
                                            .capitalGainsDeductionClaimed(Money.of(15000))
                                            .paidUpCapital(Money.of(70000))
                                            .note(Money.of(50000))
                                            .build())
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].pipeline.paidUpCapital",
                            "must be at most the consideration for NewCo's shares, their value at death less the note (OBCA s. 24(4)): $50000.00"));
        }

        @Test
        void refusesPipelinePartialHolder() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PersonId.of("p2"))
                                                    .name("Sam")
                                                    .age(78)
                                                    .build()))
                                    .build())
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("opco"))
                                    .name("OpCo")
                                    .taxYearEnd(LocalDate.parse("2026-12-31"))
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(100000))
                                            .paidUpCapital(Money.of(100))
                                            .build())
                                    .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("opco"))
                                    .payoutShare(Rate.of("0.5"))
                                    .sharesAdjustedCostBase(Money.of(50))
                                    .pipeline(Holding.Pipeline.builder()
                                            .purchaserCorporationId(CorporationId.of("newco"))
                                            .distributedOnWindingUp(false)
                                            .build())
                                    .build()))
                            .otherHoldings(List.of(OtherHolding.builder()
                                    .corporationId(CorporationId.of("opco"))
                                    .holderId(PartyId.of("p2"))
                                    .payoutShare(Rate.of("0.5"))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "holdings[0].pipeline",
                            "must be on a corporation every share of every class of which the deceased holds alone"));
        }

        @Test
        void refusesPoliciesAtDeath() {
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
                            .corporations(List.of(CorporateTaxYear.builder()
                                    .id(CorporationId.of("holdco"))
                                    .name("HoldCo")
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(250000))
                                            .paidUpCapital(Money.of(50000))
                                            .build())
                                    .build()))
                            .atDeath(AtDeath.builder()
                                    .windUpYear(Year.of(2027))
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(CorporationId.of("opco"))
                                            .name("OpCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(100000))
                                                    .build())
                                            .build()))
                                    .build())
                            .lifeInsurancePolicies(List.of(
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("opco"))
                                            .insuredId(PersonId.of("p1"))
                                            .cashSurrenderValue(Money.of(12000))
                                            .adjustedCostBasis(Money.of(10000))
                                            .atDeaths(List.of(
                                                    PolicyAtDeath.builder()
                                                            .deceasedId(PersonId.of("p1"))
                                                            .cashSurrenderValue(Money.of(12500))
                                                            .build(),
                                                    PolicyAtDeath.builder()
                                                            .deceasedId(PersonId.of("p1"))
                                                            .build()))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p2"))
                                            .cashSurrenderValue(Money.of(4000))
                                            .adjustedCostBasis(Money.of(3000))
                                            .atDeaths(List.of(PolicyAtDeath.builder()
                                                    .deceasedId(PersonId.of("p2"))
                                                    .cashSurrenderValue(Money.of(4100))
                                                    .build()))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .cashSurrenderValue(Money.of(12000))
                                            .fairMarketValue(Money.of(15000))
                                            .adjustedCostBasis(Money.of(10000))
                                            .build(),
                                    LifeInsurancePolicy.builder()
                                            .corporationId(CorporationId.of("holdco"))
                                            .insuredId(PersonId.of("p1"))
                                            .cashSurrenderValue(Money.of(3000))
                                            .build()))
                            .holdings(List.of(Holding.builder()
                                    .holderId(PersonId.of("p1"))
                                    .corporationId(CorporationId.of("holdco"))
                                    .sharesAdjustedCostBase(Money.of(1000))
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "lifeInsurancePolicies[0].atDeaths[1].deceasedId",
                            "must be one of the request's people who died, each once"),
                    ValidationError.of(
                            "lifeInsurancePolicies[1].atDeaths[0].deceasedId",
                            "must be one of the request's people who died, each once"),
                    ValidationError.of(
                            "lifeInsurancePolicies[3].adjustedCostBasis",
                            "must be given for a policy in force, with a cash surrender value or none: the value's wind-up disposes of it (s. 88(1)(a)(iii), 148(7), (1))"),
                    ValidationError.of(
                            "lifeInsurancePolicies[1].fairMarketValue",
                            "must be given for a policy in force that s. 70(5.3) doesn't reach for a deceased of the holdings (its insured at arm's length with them)"),
                    ValidationError.of(
                            "lifeInsurancePolicies[2].fairMarketValue",
                            "must be left out: s. 70(5.3) values the policy at its cash surrender value, or it was paid out before the death"),
                    ValidationError.of(
                            "lifeInsurancePolicies[0].corporationId",
                            "must be one of the request's corporations, or one its atDeath or atDeaths entry gives: closed between a death and the wind-up, or whose shares pass to the spouse"),
                    ValidationError.of(
                            "atDeath.corporations",
                            "must be the request's corporations, each once as it stood immediately before the death, any a holding passing to the spouse names, and any closed since, each a subsidiary another of them lists"));
        }

        @Test
        void refusesPoliciesInTheWindUp() {
            assertRefused(
                    SharesAtDeathRequest.builder()
                            .year(Year.of(2026))
                            .finalReturns(PersonalTaxRequest.builder()
                                    .people(List.of(
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-06-15"))
                                                    .id(PersonId.of("p1"))
                                                    .name("Alex")
                                                    .age(80)
                                                    .supportsSpouse(true)
                                                    .build(),
                                            PersonalTaxRequest.Taxpayer.builder()
                                                    .dateOfDeath(LocalDate.parse("2026-09-15"))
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
                                            .lifeInsurancePolicies(List.of(WindUpYear.LifeInsurancePolicy.builder()
                                                    .cashSurrenderValue(Money.of(1000))
                                                    .adjustedCostBasis(Money.ZERO)
                                                    .build()))
                                            .build())
                                    .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                            .id(PolicyId.of("policy-on-sam"))
                                            .date(LocalDate.parse("2026-09-15"))
                                            .proceeds(Money.of(50000))
                                            .adjustedCostBasis(Money.ZERO)
                                            .build()))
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
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(CorporationId.of("holdco"))
                                            .name("HoldCo")
                                            .windUp(WindUpYear.builder()
                                                    .cash(Money.of(90000))
                                                    .paidUpCapital(Money.of(100))
                                                    .lifeInsurancePolicies(
                                                            List.of(WindUpYear.LifeInsurancePolicy.builder()
                                                                    .cashSurrenderValue(Money.of(1000))
                                                                    .adjustedCostBasis(Money.ZERO)
                                                                    .build()))
                                                    .build())
                                            .build()))
                                    .build()))
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .insuredId(PersonId.of("p2"))
                                    .notAtArmsLengthWith(List.of(PersonId.of("p1")))
                                    .lifeInsuranceId(PolicyId.of("policy-on-sam"))
                                    .adjustedCostBasis(Money.ZERO)
                                    .build()))
                            .build(),
                    ValidationError.of(
                            "atDeaths[0].corporations[0].windUp.lifeInsurancePolicies",
                            "must be left out: a corporation's policies immediately before the death are the request's lifeInsurancePolicies[]"));
        }

        @Test
        void refusesPoliciesWithoutHoldings() {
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
                            .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                    .corporationId(CorporationId.of("holdco"))
                                    .insuredId(PersonId.of("p1"))
                                    .cashSurrenderValue(Money.of(12000))
                                    .adjustedCostBasis(Money.of(20000))
                                    .lifeInsuranceId(PolicyId.of("policy-on-alex"))
                                    .fairMarketValue(Money.of(15000))
                                    .build()))
                            .holdings(List.of())
                            .build(),
                    ValidationError.of("corporations", "must be left out: nothing is wound up"),
                    ValidationError.of("holdings", "must not be empty"));
        }
    }
}
