package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Test factory for the shares at death calculator, its rules, validator, and normalizer without Spring, as
 * {@link EstateBeanConfig} wires them, on the tests' clock (October 30, 2026 in Toronto, docs/testing.md); the
 * calculator with its searches checked or held short; the requests stored as fixtures; the parts of a request the
 * worked examples build theirs from; and the parts the reference model's cases share (the one holding of
 * {@code person} in {@code corporation}, a winding-up corporation from the compact table, the stored cases).
 */
public final class SharesAtDeathTestUtils {

    /** The reference model's cases' deceased and corporation. */
    private static final PersonId CASE_PERSON = PersonId.of("person");

    private static final CorporationId CASE_CORPORATION = CorporationId.of("corporation");

    /**
     * Requests the tests start from as JSON (src/test/resources/estate/shares-at-death), each a whole case a test
     * changes or checks a property over: the electing calculator's policies, the forms' lines adding up, the derived
     * wind-ups.
     */
    private static final Path FIXTURES = Path.of("src/test/resources/estate/shares-at-death");

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final EstateBeanConfig CONFIG = new EstateBeanConfig();

    private static final SharesAtDeathRules RULES = CONFIG.sharesAtDeathRules(REFERENCE);
    private static final SharesAtDeathCalculator CALCULATOR = CONFIG.sharesAtDeathCalculator(
            PersonalTaxEngineTestUtils.calculator(),
            EstateIncomeTaxTestUtils.CALCULATOR,
            CorporateTaxTestUtils.calculator(),
            RULES,
            "test");
    private static final Validator VALIDATOR = ValidatorTestUtils.of(
            customValidators(),
            CALCULATOR,
            PersonalTaxEngineTestUtils.calculator(),
            CorporateTaxTestUtils.calculator());
    private static final SharesAtDeathNormalizer NORMALIZER =
            CONFIG.sharesAtDeathNormalizer(VALIDATOR, EstateIncomeTaxTestUtils.CLOCK);

    private SharesAtDeathTestUtils() {}

    public static SharesAtDeathCalculator calculator() {
        return CALCULATOR;
    }

    public static SharesAtDeathRules rules() {
        return RULES;
    }

    public static SharesAtDeathNormalizer normalizer() {
        return NORMALIZER;
    }

    public static Validator validator() {
        return VALIDATOR;
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    public static SharesAtDeath calculate(SharesAtDeathRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /** The request built, normalized and calculated. */
    public static SharesAtDeath calculate(SharesAtDeathRequest.SharesAtDeathRequestBuilder request) {
        return calculate(request.build());
    }

    /** A request of 2026 with these final returns. */
    public static SharesAtDeathRequest.SharesAtDeathRequestBuilder sharesAtDeath(
            PersonalTaxRequest.Taxpayer... people) {
        return SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(
                        PersonalTaxRequest.builder().people(List.of(people)).build());
    }

    /** A person of {@code age} dying on {@code dateOfDeath}, with no income given. */
    public static PersonalTaxRequest.Taxpayer.TaxpayerBuilder deceased(
            String id, String name, int age, String dateOfDeath) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(PersonId.of(id))
                .name(name)
                .age(age)
                .dateOfDeath(day(dateOfDeath));
    }

    /** A corporation wound up holding {@code cash}, its paid-up capital {@code paidUpCapital}, nothing else. */
    public static CorporateTaxYear.CorporateTaxYearBuilder windingUp(
            String id, String name, String cash, String paidUpCapital) {
        return CorporateTaxYear.builder()
                .id(CorporationId.of(id))
                .name(name)
                .windUp(WindUpYear.builder()
                        .cash(money(cash))
                        .paidUpCapital(money(paidUpCapital))
                        .build());
    }

    /** A corporation's opening capital dividend account and GRIP, nothing else. */
    public static Opening opening(String cda, String grip) {
        return Opening.builder()
                .notional(notional(money(grip), Money.ZERO, Money.ZERO, money(cda)))
                .build();
    }

    /** Notional accounts, the capital dividend account all net gains. */
    public static NotionalAccounts notional(Money grip, Money eligibleRdtoh, Money nonEligibleRdtoh, Money cda) {
        return NotionalAccounts.builder()
                .grip(grip)
                .eligibleRdtoh(eligibleRdtoh)
                .nonEligibleRdtoh(nonEligibleRdtoh)
                .cda(cda)
                .cdaNetGains(cda)
                .cdaLifeInsurance(Money.ZERO)
                .cdaCapitalDividendsReceived(Money.ZERO)
                .cdaCapitalDividendsPaid(Money.ZERO)
                .build();
    }

    /** The holder's holding of the corporation's shares. */
    public static Holding.HoldingBuilder holdingOf(String holderId, String corporationId) {
        return Holding.builder().holderId(PersonId.of(holderId)).corporationId(CorporationId.of(corporationId));
    }

    /** The deceased's estate, {@code lossCarriedBack} of its loss carried back to the final return (s. 164(6)). */
    public static Estate lossCarriedBack(String deceasedId, String lossCarriedBack) {
        return Estate.builder()
                .deceasedId(PersonId.of(deceasedId))
                .lossCarriedBack(money(lossCarriedBack))
                .build();
    }

    /** A share class of a corporation's wind-up. */
    public static WindUpYear.ClassOfShares.ClassOfSharesBuilder shareClass(
            String id, String issuedShares, String paidUpCapital) {
        return WindUpYear.ClassOfShares.builder()
                .id(ShareClassId.of(id))
                .issuedShares(new BigDecimal(issuedShares))
                .paidUpCapital(money(paidUpCapital));
    }

    /** A shareholder's shares of one class in a corporation's wind-up. */
    public static WindUpYear.SharesOfAClass sharesOf(String shareClass, String shares) {
        return WindUpYear.SharesOfAClass.builder()
                .shareClassId(ShareClassId.of(shareClass))
                .shares(new BigDecimal(shares))
                .build();
    }

    /**
     * The electing calculator with each line 100 its search derives inside a tooth also filed, throwing where the
     * filing differs from the derived wind-up ({@code Run.limitedToWithin}).
     */
    public static SharesAtDeathCalculator derivedWindUpsChecked() {
        return new ElectingSharesAtDeathCalculator(new DefaultSharesAtDeathCalculator(
                PersonalTaxEngineTestUtils.calculator(),
                EstateIncomeTaxTestUtils.CALCULATOR,
                CorporateTaxTestUtils.calculator(),
                RULES,
                "test",
                DefaultSharesAtDeathCalculator.CAPITAL_DIVIDEND_LIMIT,
                RefundKept.ROUNDS,
                true));
    }

    /** The engine's calculator, each line 100 search stopped at {@code capitalDividendLimit} evaluations. */
    public static SharesAtDeathCalculator stoppedShort(int capitalDividendLimit) {
        return new ElectingSharesAtDeathCalculator(new DefaultSharesAtDeathCalculator(
                PersonalTaxEngineTestUtils.calculator(),
                EstateIncomeTaxTestUtils.CALCULATOR,
                CorporateTaxTestUtils.calculator(),
                RULES,
                "test",
                capitalDividendLimit,
                RefundKept.ROUNDS,
                false));
    }

    /** The fixtures' names, sorted. */
    public static List<String> fixtures() {
        try (var files = Files.list(FIXTURES)) {
            return files.map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - ".json".length()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The fixture's request as JSON. */
    public static String fixtureJson(String name) {
        try {
            return Files.readString(FIXTURES.resolve(name + ".json"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The fixture's request, as read (not normalized). */
    public static SharesAtDeathRequest fixture(String name) {
        return Json.mapper().readValue(fixtureJson(name), SharesAtDeathRequest.class);
    }

    /** A request stored under src/test/resources/estate/specification. */
    public static SharesAtDeathRequest stored(String name) throws IOException {
        try (var in =
                requireNonNull(SharesAtDeathTestUtils.class.getResourceAsStream("/estate/specification/" + name))) {
            return Json.mapper().readValue(in.readAllBytes(), SharesAtDeathRequest.class);
        }
    }

    /** The reference model's case's one holding: {@code person}'s in {@code corporation}. */
    public static SharesAtDeath.Holding holding(SharesAtDeath response) {
        return requireNonNull(
                requireNonNull(response.deceased().get(CASE_PERSON)).holdings().get(CASE_CORPORATION));
    }

    /** The most the case's holding's pipeline note can be: its hard cost, at most its value less NewCo's PUC. */
    public static Money pipelineNoteLimit(SharesAtDeath response) {
        var h = holding(response);
        var p = requireNonNull(h.pipeline());
        return p.hardCost()
                .min(h.proceedsOfDisposition())
                .min(h.proceedsOfDisposition().minus(p.paidUpCapital()))
                .atLeastZero();
    }

    /** The request with its first holding changed. */
    public static SharesAtDeathRequest withHolding(SharesAtDeathRequest request, UnaryOperator<Holding> change) {
        var holdings = new ArrayList<>(request.getHoldings());
        holdings.set(0, change.apply(holdings.getFirst()));
        return request.withHoldings(holdings);
    }

    /** What corporate tax's wind-up of the corporation pays out, worked on its own. */
    public static WindUpPaidOut plainWindUpOf(Year year, CorporateTaxYear corpYear) {
        return requireNonNull(CorporateTaxTestUtils.calculator()
                        .calculate(CorporateTaxTestUtils.normalizer()
                                .normalize(CorporateTaxRequest.builder()
                                        .year(year)
                                        .corporations(List.of(corpYear))
                                        .build()))
                        .corporations()
                        .get(corpYear.getId()))
                .getWindUp();
    }

    /**
     * Builds a single winding-up corporation from the inline examples' compact table: cash, investments, investments
     * cost base, then paid-up capital, ERDTOH, NERDTOH, GRIP and CDA net gains (each divided by 10, with RDTOH/GRIP
     * floored to whole dollars and PUC/CDA to cents), plus optional active business income, interest and taxable
     * dividends paid.
     */
    public static CorporateTaxYear corporation(LocalDate windUp, List<BigDecimal> a) {
        LocalDate end = windUp.getDayOfYear() == 1 ? windUp.minusDays(1) : windUp;
        LocalDate start = LocalDate.of(end.getYear(), 1, 1);
        Money puc = Money.of(a.get(3).movePointLeft(1).setScale(2, RoundingMode.DOWN));
        Money erdtoh = Money.of(a.get(4).movePointLeft(1).setScale(0, RoundingMode.DOWN));
        Money nerdtoh = Money.of(a.get(5).movePointLeft(1).setScale(0, RoundingMode.DOWN));
        Money grip = Money.of(a.get(6).movePointLeft(1).setScale(0, RoundingMode.DOWN));
        Money cdaNetGains = Money.of(a.get(7).movePointLeft(1).setScale(2, RoundingMode.DOWN));
        Money abi = a.size() > 8 ? Money.of(a.get(8)) : Money.ZERO;
        Money interest = a.size() > 9 ? Money.of(a.get(9)) : Money.ZERO;
        Money paid = a.size() > 10 ? Money.of(a.get(10)) : Money.ZERO;
        Money eligiblePaid = paid.min(grip);
        Money nonEligiblePaid = paid.minus(eligiblePaid);
        return CorporateTaxYear.builder()
                .id(CASE_CORPORATION)
                .taxYearStart(start)
                .taxYearEnd(end)
                .activeBusinessIncome(abi)
                .investmentIncome(
                        CorporateInvestmentIncome.builder().interest(interest).build())
                .dividendsPaid(Dividends.builder()
                        .capital(Money.ZERO)
                        .eligible(eligiblePaid)
                        .nonEligible(nonEligiblePaid)
                        .build())
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(grip)
                                .eligibleRdtoh(erdtoh)
                                .nonEligibleRdtoh(nerdtoh)
                                .cda(cdaNetGains.atLeastZero())
                                .cdaNetGains(cdaNetGains)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(a.get(0)))
                        .investments(Money.of(a.get(1)))
                        .investmentsCostBase(Money.of(a.get(2)))
                        .paidUpCapital(puc)
                        .build())
                .build();
    }

    private static Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>
            customValidators() {
        var map = new HashMap<
                Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>();
        map.putAll(PersonalTaxEngineTestUtils.validators());
        map.putAll(CorporateTaxTestUtils.validators());
        return Map.copyOf(map);
    }
}
