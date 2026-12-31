package com.jagsits.financial.app;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.testing.FormPrecision;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.estate.PropertyAtDeath;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.personal.registered.RespCalculator;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.ParentCorporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.investment.SuspendedLoss;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.CalculatorRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.trust.TrustYear;
import com.jagsits.financial.realty.RealPropertyCalculator;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.StreamSupport;
import org.apache.commons.lang3.StringUtils;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * The identities every projection's books must keep, each checked on the plan's one run (the projection both ways,
 * every year's requests and the corporations' as filed: {@link PlanCase}). Amounts are compared as the response writes
 * them, to the cent. Within a year an identity holds nominal and real; across years, nominal only.
 *
 * <p>On the response: each account's balance moves by its flows and opens at last year's close; holdings add up to
 * their account's value and cost base, a corporation's accounts to its cash, portfolio and cost base; RRSP, RRIF and
 * LIF payments are within their owner's and the household's income; each RRIF or LIF pays its minimum; RRSP and TFSA
 * room (and the RRSP's undeducted contributions) carry from year to year, the RRSP deduction the return's; a
 * corporation's pools close at their opening plus additions less reductions and open at last year's close (each RDTOH
 * at nil at least), the dividend refund what comes off the RDTOH, the CDA's reduction the capital dividends paid; over
 * the plan, the household's and each corporation's booked tax is its returns' tax (reassessments in the year assessed)
 * less carry-back refunds, and what was withheld, paid in instalments (the start year's before the start among them)
 * and settled, plus what's owed at the end; pay overpayments are within what pays deducted; each recovery tax is the
 * return's by benefit; each return's taxable dividends came on its slips; the spouse amount is claimed only while
 * married; and each year's net worth, milestone and after-tax estate add up.
 *
 * <p>On the explained trace (the plain projection with a trace added): each corporation's dividends to each taxpayer
 * are what they booked from it (payerId), those to a holder outside the plan (holderId) its DEPENDANT_DIVIDENDS
 * warnings (warned once with what was paid in all, so compared over the plan); each funding draw's cash is the
 * taxpayers' part declared for it (in all, not by holder: that part names no one, their CorporateDividend flows
 * splitting it); each employee's T4 is what was booked them of its pays (box 14) and withheld (box 22); each
 * corporation remits what its pays held back and its payroll tax less what it still owes; every transfer between the
 * household and a corporation (debts, loans, advances, expenses paid for it) nets to nil; each trust's T3 slips, gains
 * whole, are what the household booked from it, paid or deemed as its income, and what of the dependants' payouts isn't
 * attributed; each taxpayer's slip, box by box, is what was booked them from the trust; and every trust or corporate
 * flow names its source (trustId, deceasedId for an estate's payout, payerId, corporationId).
 *
 * <p>The two cross-checks: each person's return each year is the personal tax calculator's on what the response reports
 * (to the cent), and each corporation's year the corporate tax calculator's on what its row reports, what the response
 * doesn't report taken from the year's calculator request. The real side is checked once, as the nominal deflated: each
 * year's every amount on it its nominal's divided by the year's inflation factor, whatever isn't money the same.
 *
 * <p>A check also counts what it found, and over every plan must have found its least: the plans are dealt to shards,
 * so each writes its counts and the one that finds every shard's adds them up ({@link ShardLines}).
 */
final class ProjectionInvariantsChecks implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PersonalTaxCalculator calculator;

    @Autowired
    CorporateTaxCalculator corporateTaxCalculator;

    @Autowired
    AssociationCalculator associationCalculator;

    @Autowired
    RespRules respRules;

    record RealPropertyAsked(
            RealPropertyCalculator.RealPropertyRequest request, RealPropertyCalculator.RealProperty response) {}

    record PropertyAtDeathAsked(PropertyAtDeathCalculator.PropertyAtDeathRequest request, PropertyAtDeath response) {}

    record RespAsked(RespCalculator.RespRequest request, RespCalculator.RespResponse response) {}

    @NullMarked
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {

        @Bean
        static BeanPostProcessor recordingRealPropertyAndResp() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof RealPropertyCalculator) {
                        return Proxy.newProxyInstance(
                                bean.getClass().getClassLoader(),
                                new Class<?>[] {RealPropertyCalculator.class},
                                (_, m, args) -> {
                                    try {
                                        var result = m.invoke(bean, args);
                                        if (m.getName().equals("calculate")) {
                                            RecordedCalls.add(new RealPropertyAsked(
                                                    (RealPropertyCalculator.RealPropertyRequest) args[0],
                                                    (RealPropertyCalculator.RealProperty) result));
                                        }
                                        return result;
                                    } catch (InvocationTargetException e) {
                                        throw e.getCause();
                                    }
                                });
                    }
                    if (bean instanceof PropertyAtDeathCalculator) {
                        return Proxy.newProxyInstance(
                                bean.getClass().getClassLoader(),
                                new Class<?>[] {PropertyAtDeathCalculator.class},
                                (_, m, args) -> {
                                    try {
                                        var result = m.invoke(bean, args);
                                        if (m.getName().equals("calculate")) {
                                            RecordedCalls.add(new PropertyAtDeathAsked(
                                                    (PropertyAtDeathCalculator.PropertyAtDeathRequest) args[0],
                                                    (PropertyAtDeath) result));
                                        }
                                        return result;
                                    } catch (InvocationTargetException e) {
                                        throw e.getCause();
                                    }
                                });
                    }
                    if (bean instanceof RespCalculator) {
                        return Proxy.newProxyInstance(
                                bean.getClass().getClassLoader(),
                                new Class<?>[] {RespCalculator.class},
                                (_, m, args) -> {
                                    try {
                                        var result = m.invoke(bean, args);
                                        if (m.getName().equals("calculate")) {
                                            RecordedCalls.add(new RespAsked(
                                                    (RespCalculator.RespRequest) args[0],
                                                    (RespCalculator.RespResponse) result));
                                        }
                                        return result;
                                    } catch (InvocationTargetException e) {
                                        throw e.getCause();
                                    }
                                });
                    }
                    return bean;
                }
            };
        }
    }

    /** What each check has counted over the plans it ran on, by its name. */
    private final Map<String, Integer> counted = new TreeMap<>();

    /** A check made on each plan's run: what it counts, and the least it must find over every plan. */
    record Invariant(String name, String counts, int least, boolean needsCorporationOrTrust, PerPlan perPlan) {

        /** Whether the check has anything to read in the plan (a valid one's). */
        boolean reaches(PlanCase plan) {
            return !needsCorporationOrTrust
                    || !plan.request().getCorporations().isEmpty()
                    || !plan.request().getTrusts().isEmpty();
        }
    }

    @FunctionalInterface
    interface PerPlan {
        void on(Run run, Tally tally);
    }

    /** What a check found on a plan: what's broken, and how many it checked. */
    static final class Tally {
        private final List<String> broken = new ArrayList<>();
        private int checked;
    }

    /** The plan as the checks name it: its request as written and as read, and its projection as the endpoint's. */
    record Plan(String name, JsonNode request, ProjectionRequest projectionRequest, JsonNode response) {}

    /** One plan's run, read the ways the checks read it: explained (typed and as a tree) and plain. */
    record Run(PlanCase of) {

        Plan plan() {
            return new Plan(of.label(), of.raw(), of.request(), of.projectionTree());
        }

        ProjectionResponse projection() {
            return of.projectionWithExplanation();
        }

        JsonNode explained() {
            return of.projectionWithExplanationTree();
        }

        ProjectionResponse plainProjection() {
            return of.projection();
        }

        JsonNode plain() {
            return of.projectionTree();
        }

        Map<Year, CalculatorRequests> ofEachYear() {
            return of.calculatorRequestsOfEachYear();
        }

        Map<Year, List<CorporateTaxRequest>> filed() {
            return of.corporateTaxRequestsAsFiled();
        }
    }

    List<Invariant> invariants() {
        return List.of(
                new Invariant(
                        "eachAccountMovesByItsFlows",
                        "account rows checked",
                        1000,
                        false,
                        this::eachAccountMovesByItsFlows),
                new Invariant(
                        "eachReturnsDividendsCameOnItsSlips",
                        "returns checked",
                        1000,
                        false,
                        this::eachReturnsDividendsCameOnItsSlips),
                new Invariant(
                        "eachAccountOpensAtLastYearsClose",
                        "account years checked",
                        1000,
                        false,
                        this::eachAccountOpensAtLastYearsClose),
                new Invariant(
                        "theTaxBookedIsTheReturnsTax", "plans checked", 250, false, this::theTaxBookedIsTheReturnsTax),
                new Invariant(
                        "eachRecoveryIsTheReturnsByBenefit",
                        "people's years checked",
                        1000,
                        false,
                        this::eachRecoveryIsTheReturnsByBenefit),
                new Invariant(
                        "eachPortfolioIsItsHoldings",
                        "accounts with holdings checked",
                        600,
                        false,
                        this::eachPortfolioIsItsHoldings),
                new Invariant(
                        "eachDebtRollsForwardFromLastYear",
                        "debt years checked",
                        10,
                        false,
                        this::eachDebtRollsForwardFromLastYear),
                new Invariant(
                        "eachCorporationIsItsAccounts",
                        "corporation rows checked",
                        400,
                        true,
                        this::eachCorporationIsItsAccounts),
                new Invariant(
                        "eachTaxableWithdrawalIsOnAReturn",
                        "people's years with taxable withdrawals checked",
                        400,
                        false,
                        this::eachTaxableWithdrawalIsOnAReturn),
                new Invariant(
                        "contributionRoomCarriesFromYearToYear",
                        "people's rooms checked",
                        2000,
                        false,
                        this::contributionRoomCarriesFromYearToYear),
                new Invariant(
                        "eachCorporatePoolClosesByItsAdditionsAndReductions",
                        "pools checked",
                        2000,
                        true,
                        this::eachCorporatePoolClosesByItsAdditionsAndReductions),
                new Invariant(
                        "eachCorporatePoolOpensAtLastYearsClose",
                        "pools checked",
                        1500,
                        true,
                        this::eachCorporatePoolOpensAtLastYearsClose),
                new Invariant(
                        "eachCorporateRdtohOpensNextYearAtNilAtLeast",
                        "pools checked",
                        1000,
                        true,
                        this::eachCorporateRdtohOpensNextYearAtNilAtLeast),
                new Invariant(
                        "thePaysOverpaymentsAreWithinWhatTheyDeducted",
                        "years with an overpayment",
                        5,
                        false,
                        this::thePaysOverpaymentsAreWithinWhatTheyDeducted),
                new Invariant(
                        "theTaxBookedIsWhatWasPaidAndOwed",
                        "plans checked",
                        250,
                        false,
                        this::theTaxBookedIsWhatWasPaidAndOwed),
                new Invariant(
                        "eachCorporationsTaxBookedIsWhatItPaidAndOwed",
                        "plans with corporations checked",
                        50,
                        true,
                        this::eachCorporationsTaxBookedIsWhatItPaidAndOwed),
                new Invariant(
                        "theSpouseAmountIsClaimedOnlyWhileMarried",
                        "spouse amounts claimed",
                        20,
                        false,
                        this::theSpouseAmountIsClaimedOnlyWhileMarried),
                new Invariant(
                        "eachRetirementFundPaysItsMinimum",
                        "funds' minimums checked",
                        100,
                        false,
                        this::eachRetirementFundPaysItsMinimum),
                new Invariant(
                        "eachCorporationRemitsWhatItsPaysHeldBack",
                        "corporations with payroll checked",
                        20,
                        true,
                        this::eachCorporationRemitsWhatItsPaysHeldBack),
                new Invariant(
                        "eachCorporateAccountsBalanceMovesByItsFlows",
                        "corporate accounts checked",
                        200,
                        true,
                        this::eachCorporateAccountsBalanceMovesByItsFlows),
                new Invariant(
                        "eachTrustsBalancesAndTaxAreConsistent",
                        "trust years checked",
                        50,
                        true,
                        this::eachTrustsBalancesAndTaxAreConsistent),
                new Invariant(
                        "eachTrustPaysLastYearsBalanceOwing",
                        "trust years checked",
                        30,
                        true,
                        this::eachTrustPaysLastYearsBalanceOwing),
                new Invariant(
                        "eachTrustOpensAtLastYearsClose",
                        "trust years checked",
                        30,
                        true,
                        this::eachTrustOpensAtLastYearsClose),
                new Invariant(
                        "eachTrustsInYearCashRollsForward",
                        "pure-cash trust years checked",
                        10,
                        true,
                        this::eachTrustsInYearCashRollsForward),
                new Invariant(
                        "eachShareholderLoanOpensAtLastYearsClose",
                        "loan accounts' years checked",
                        100,
                        true,
                        this::eachShareholderLoanOpensAtLastYearsClose),
                new Invariant(
                        "fhsaRoomCarriesFromYearToYear",
                        "people's FHSA years checked",
                        20,
                        false,
                        this::fhsaRoomCarriesFromYearToYear),
                new Invariant(
                        "eachTaxableFhsaWithdrawalIsOnTheOwnersReturn",
                        "people's FHSA years checked",
                        20,
                        false,
                        this::eachTaxableFhsaWithdrawalIsOnTheOwnersReturn),
                new Invariant(
                        "eachTaxableRespPaymentIsOnTheRecipientsReturn",
                        "RESP taxable payment years checked",
                        10,
                        false,
                        this::eachTaxableRespPaymentIsOnTheRecipientsReturn),
                new Invariant(
                        "eachRespPoolAndPartX5TaxIsConsistent",
                        "RESP years and AIP checks",
                        5,
                        false,
                        this::eachRespPoolAndPartX5TaxIsConsistent),
                new Invariant(
                        "eachRealPropertysAcbAndUccAreContinuous",
                        "real-property year steps checked",
                        10,
                        false,
                        this::eachRealPropertysAcbAndUccAreContinuous),
                new Invariant(
                        "eachFamilyUnitDesignatesAtMostOnePropertyPerYear",
                        "PRE dispositions checked",
                        5,
                        false,
                        this::eachFamilyUnitDesignatesAtMostOnePropertyPerYear),
                new Invariant(
                        "eachPreDesignationRespectsSection45Sub2RentalBounds",
                        "PRE rental-bound dispositions checked",
                        5,
                        false,
                        this::eachPreDesignationRespectsSection45Sub2RentalBounds),
                new Invariant(
                        "eachDependantTaxIsConsistent",
                        "dependant tax returns checked",
                        20,
                        false,
                        this::eachDependantTaxIsConsistent),
                new Invariant(
                        "theEstateIsTheLastYearsNetWorthAfterTheDeath",
                        "ends of plans checked",
                        500,
                        false,
                        this::theEstateIsTheLastYearsNetWorthAfterTheDeath),
                new Invariant(
                        "theRealSideIsTheNominalDeflated",
                        "real amounts checked",
                        10_000,
                        false,
                        this::theRealSideIsTheNominalDeflated),
                new Invariant(
                        "eachNextOpeningIsAtItsSchedulesPrecision",
                        "corporation years checked",
                        1000,
                        false,
                        this::eachNextOpeningIsAtItsSchedulesPrecision),
                new Invariant(
                        "eachCorporationsDividendsAreWhatItsHoldersBooked",
                        "payers checked",
                        100,
                        true,
                        this::eachCorporationsDividendsAreWhatItsHoldersBooked),
                new Invariant(
                        "eachTrustsPayoutsAreItsSlips",
                        "trusts' years checked",
                        50,
                        true,
                        this::eachTrustsPayoutsAreItsSlips),
                new Invariant(
                        "eachTrustsDividendsByTypeAreItsSlips",
                        "trusts' years and types checked",
                        50,
                        true,
                        this::eachTrustsDividendsByTypeAreItsSlips),
                new Invariant(
                        "eachTrustSlipIsWhatWasBooked",
                        "slips' boxes checked",
                        100,
                        true,
                        this::eachTrustSlipIsWhatWasBooked),
                new Invariant(
                        "eachFundingDrawIsTheDividendsDeclaredForIt",
                        "draws checked",
                        50,
                        true,
                        this::eachFundingDrawIsTheDividendsDeclaredForIt),
                new Invariant("eachT4IsWhatWasBooked", "T4s checked", 100, false, this::eachT4IsWhatWasBooked),
                new Invariant(
                        "eachPersonsT4DeductionsAreWhatWasBooked",
                        "people's T4 deductions checked",
                        100,
                        false,
                        this::eachPersonsT4DeductionsAreWhatWasBooked),
                new Invariant(
                        "everyTransferInsideThePlanNetsToNil",
                        "transfers checked",
                        10,
                        true,
                        this::everyTransferInsideThePlanNetsToNil),
                new Invariant(
                        "everyTrustOrCorporateFlowNamesItsSource",
                        "flows checked",
                        1000,
                        false,
                        this::everyTrustOrCorporateFlowNamesItsSource),
                new Invariant(
                        "eachCorporatePoolAddsItsPartsAndPaysItsDividends",
                        "corporation years checked",
                        400,
                        false,
                        this::eachCorporatePoolAddsItsPartsAndPaysItsDividends),
                new Invariant(
                        "aGiftByWillIsDeductedOnce",
                        "estates with gifts checked",
                        0,
                        false,
                        this::aGiftByWillIsDeductedOnce),
                new Invariant(
                        "eachReturnIsTheCalculators", "returns checked", 1000, false, this::eachReturnIsTheCalculators),
                new Invariant(
                        "theCorporateTaxCalculatorGivesEachCorporationsYear",
                        "corporation years checked",
                        400,
                        false,
                        new TheCorporateTaxCalculator()::givesEachCorporationsYear));
    }

    /** The check holds on the plan's run; what it counted there is kept for {@link #theShardsFoundTheLeast}. */
    void holds(Invariant invariant, PlanCase plan) {
        var tally = new Tally();
        invariant.perPlan().on(new Run(plan), tally);
        counted.merge(invariant.name(), tally.checked, Integer::sum);
        assertThat(tally.broken).isEmpty();
    }

    /**
     * Where every plan ran, dealt to {@code shards} classes in one run, each check found its least over all of them: a
     * check that reaches nothing proves nothing. A run of some of the shards proves nothing either way.
     */
    void theShardsFoundTheLeast(Path dir, int shard, int shards) throws IOException {
        var mine = counted.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue())
                .toList();
        var all = ShardLines.ofEveryShard(dir, shard, shards, mine);
        if (all.isEmpty()) {
            return;
        }
        var found = new HashMap<String, Integer>();
        for (var line : all.get()) {
            found.merge(
                    StringUtils.substringBefore(line, " "),
                    Integer.parseInt(StringUtils.substringAfter(line, " ")),
                    Integer::sum);
        }
        for (var invariant : invariants()) {
            assertThat(found.getOrDefault(invariant.name(), 0))
                    .as(invariant.counts())
                    .isGreaterThan(invariant.least());
        }
    }

    /**
     * The accounts whose withdrawals are income to someone (s. 146(8), 146.3(5)), unless rolled over or unlocked.
     */
    private static final Set<String> TAXED_ON_WITHDRAWAL =
            Set.of("RRSP", "GROUP_RRSP", "SPOUSAL_RRSP", "RRIF", "SPOUSAL_RRIF", "LIRA", "LIF");

    static final String CHILD_DIVIDEND = "corporations/corporate-attribution-child-dividend";
    static final String OPCO_HOLDCO = "corporations/corporations-opco-holdco";

    /**
     * A cent on the $100 the marginal rate is worked out on (scenario files hold rates to within 0.00005).
     */
    private static final BigDecimal RATE = new BigDecimal("0.0001");

    private static final Set<String> LOANS = Set.of("SHAREHOLDER_LOAN", "DUE_FROM_SHAREHOLDER");

    /** A real total's parts' rounding at the cent, each half a cent at most. */
    private static final Money DEFLATED_PARTS = Money.of("0.05");

    private static final BigDecimal RATE_FROM_PARTS = new BigDecimal("0.00001");

    /**
     * closing = opening + deposits − withdrawals + growth + income.
     */
    private void eachAccountMovesByItsFlows(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var entry : year.path("household").path("accounts").properties()) {
                var a = entry.getValue().path("nominal");
                tally.checked++;
                BigDecimal moved = amount(a, "opening")
                        .add(amount(a, "deposits"))
                        .subtract(amount(a, "withdrawals"))
                        .add(amount(a, "growth"))
                        .add(amount(a, "income"));
                BigDecimal off = amount(a, "closing").subtract(moved);
                if (off.signum() != 0) {
                    broken.add("%s %s %s: closing off by %s".formatted(plan.name(), yearOf(year), entry.getKey(), off));
                }
            }
        }
    }

    /**
     * In every return a projection reports, line 12000's taxable dividends are its T5 and T3 slips': every dividend
     * the lines hold came on a slip. Each figure is written to the cent: a cent a slip, and the line's own.
     */
    private void eachReturnsDividendsCameOnItsSlips(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var returns = new ArrayList<JsonNode>();
        returnsWithDividends(plan.response(), returns);
        for (var tax : returns) {
            tally.checked++;
            BigDecimal slips = BigDecimal.ZERO;
            int count = 0;
            for (var kind : List.of("t5Slips", "t3Slips")) {
                for (var slip : tax.path(kind)) {
                    slips = slips.add(amount(slip, "taxableEligibleDividends"))
                            .add(amount(slip, "taxableNonEligibleDividends"));
                    count++;
                }
            }
            BigDecimal lines = amount(tax, "taxableDividends");
            if (lines.subtract(slips).abs().compareTo(new BigDecimal("0.01").multiply(BigDecimal.valueOf(count + 1)))
                    > 0) {
                broken.add("%s: line 12000 %s, the slips' %s".formatted(plan.name(), lines, slips));
            }
        }
    }

    /** Each return in a response: an object with line 12000's taxable dividends. */
    private static void returnsWithDividends(JsonNode node, List<JsonNode> returns) {
        if (node.isObject() && node.has("taxableDividends") && node.has("splitEligibleDividends")) {
            returns.add(node);
        }
        for (var child : node) {
            returnsWithDividends(child, returns);
        }
    }

    /**
     * Each account, the household's and each corporation's, opens the year at its last year's close.
     */
    private void eachAccountOpensAtLastYearsClose(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var last = new HashMap<String, BigDecimal>();
        for (var year : plan.response().path("years")) {
            var accounts = new ArrayList<Map.Entry<String, JsonNode>>();
            year.path("household")
                    .path("accounts")
                    .properties()
                    .forEach(e -> accounts.add(
                            Map.entry("household " + e.getKey(), e.getValue().path("nominal"))));
            for (var corporation : corporateRows(year)) {
                corporation
                        .getValue()
                        .path("accounts")
                        .properties()
                        .forEach(e -> accounts.add(Map.entry(corporation.getKey() + " " + e.getKey(), e.getValue())));
            }
            for (var account : accounts) {
                var closed = last.put(account.getKey(), amount(account.getValue(), "closing"));
                if (closed != null) {
                    tally.checked++;
                    check(
                            broken,
                            "%s %s %s: opening".formatted(plan.name(), yearOf(year), account.getKey()),
                            amount(account.getValue(), "opening"),
                            closed);
                }
            }
        }
    }

    /**
     * Over the plan, the tax booked is the returns' tax (each as reworked since, with its rights or things return) less
     * what carry-backs refunded (as they stand now).
     */
    private void theTaxBookedIsTheReturnsTax(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        tally.checked++;
        BigDecimal returns = BigDecimal.ZERO;
        BigDecimal booked = BigDecimal.ZERO;
        for (var year : plan.response().path("years")) {
            for (var tax : year.path("household").path("taxes")) {
                returns = returns.add(amount(tax.path("nominal"), "totalTax"))
                        .add(amount(tax.path("nominal"), "rightsOrThingsTax"));
            }
            for (var tax : year.path("household").path("dependantTaxes")) {
                returns = returns.add(amount(tax.path("nominal"), "totalTax"))
                        .add(amount(tax.path("nominal"), "rightsOrThingsTax"));
            }
            for (var carryBack : year.path("household").path("lossCarryBacks")) {
                returns = returns.subtract(amount(carryBack.path("nominal"), "refund"));
            }
            for (var carryBack : year.path("household").path("giftCarryBacks")) {
                returns = returns.subtract(amount(carryBack.path("nominal"), "refund"));
            }
            booked = booked.add(taxBooked(year.path("nominal")));
        }
        if (returns.subtract(booked).signum() != 0) {
            broken.add("%s: returns' tax %s, booked %s".formatted(plan.name(), returns, booked));
        }
    }

    /**
     * Each person's recovery tax is their return's (line 42200), split by benefit: the OAS pension's never past the
     * pension, the rest never past the GIS and the Allowance.
     */
    private void eachRecoveryIsTheReturnsByBenefit(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var entry : year.path("household").path("governmentPensions").properties()) {
                var pensions = entry.getValue().path("nominal");
                var oas = pensions.path("oas");
                String row = "%s %s %s".formatted(plan.name(), yearOf(year), entry.getKey());
                tally.checked++;
                BigDecimal supplementsRecovery = amount(pensions, "supplementsRecovery");
                check(
                        broken,
                        row + " recovery",
                        amount(pensions, "recovery"),
                        amount(oas, "recovery").add(supplementsRecovery));
                check(
                        broken,
                        row + " recovery, the return's",
                        amount(pensions, "recovery"),
                        amount(
                                year.path("household")
                                        .path("taxes")
                                        .path(entry.getKey())
                                        .path("nominal"),
                                "oasRecovery"));
                if (amount(oas, "net").signum() < 0) {
                    broken.add("%s: OAS net %s".formatted(row, amount(oas, "net")));
                }
                if (supplementsRecovery
                                .subtract(amount(pensions.path("gis"), "total"))
                                .subtract(amount(pensions, "allowance"))
                                .signum()
                        > 0) {
                    broken.add("%s: supplements recovery %s".formatted(row, supplementsRecovery));
                }
            }
        }
    }

    /**
     * An account's holdings add up to its closing value and cost base.
     */
    private void eachPortfolioIsItsHoldings(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            var rows = new ArrayList<Map.Entry<String, JsonNode>>();
            year.path("household")
                    .path("accounts")
                    .properties()
                    .forEach(e -> rows.add(
                            Map.entry("household " + e.getKey(), e.getValue().path("nominal"))));
            for (var corporation : corporateRows(year)) {
                for (var account : corporation.getValue().path("accounts").properties()) {
                    var a = account.getValue();
                    if (!LOANS.contains(a.path("type").asString())) {
                        rows.add(Map.entry(corporation.getKey() + " " + account.getKey(), a));
                    }
                }
            }
            for (var row : rows) {
                var a = row.getValue();
                if (!a.has("investments")) {
                    continue;
                }
                tally.checked++;
                BigDecimal value = BigDecimal.ZERO;
                BigDecimal costBase = BigDecimal.ZERO;
                var where = "%s %s %s".formatted(plan.name(), yearOf(year), row.getKey());
                for (var holding : a.path("investments")) {
                    value = value.add(amount(holding, "value"));
                    costBase = costBase.add(amount(holding, "adjustedCostBase"));
                    if ("CASH".equals(holding.path("type").asString())) {
                        check(
                                broken,
                                where + " cash holding ACB",
                                amount(holding, "adjustedCostBase"),
                                amount(holding, "value"));
                    }
                }
                check(broken, where + ": holdings' value", amount(a, "closing"), value);
                check(broken, where + ": holdings' cost base", amount(a, "adjustedCostBase"), costBase);
            }
        }
    }

    /**
     * Each household and corporate debt's opening balance matches the previous year's closing balance, and closing
     * balance never goes negative.
     */
    private void eachDebtRollsForwardFromLastYear(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var lastHousehold = new HashMap<String, BigDecimal>();
        var lastCorporate = new HashMap<String, BigDecimal>();
        for (var year : plan.response().path("years")) {
            String y = yearOf(year);
            for (var entry : year.path("household").path("debts").properties()) {
                var d = entry.getValue().path("nominal");
                tally.checked++;
                BigDecimal opening = amount(d, "openingBalance");
                BigDecimal closing = amount(d, "closingBalance");
                if (closing.signum() < 0) {
                    broken.add("%s %s household debt %s: negative closing %s"
                            .formatted(plan.name(), y, entry.getKey(), closing));
                }
                var prev = lastHousehold.put(entry.getKey(), closing);
                if (prev != null) {
                    check(
                            broken,
                            "%s %s household debt %s: opening".formatted(plan.name(), y, entry.getKey()),
                            opening,
                            prev);
                }
            }
            for (var corporation : corporateRows(year)) {
                for (var entry : corporation.getValue().path("debts").properties()) {
                    var d = entry.getValue();
                    tally.checked++;
                    BigDecimal opening = amount(d, "openingBalance");
                    BigDecimal closing = amount(d, "closingBalance");
                    String key = corporation.getKey() + "." + entry.getKey();
                    if (closing.signum() < 0) {
                        broken.add(
                                "%s %s corporate debt %s: negative closing %s".formatted(plan.name(), y, key, closing));
                    }
                    var prev = lastCorporate.put(key, closing);
                    if (prev != null) {
                        check(broken, "%s %s corporate debt %s: opening".formatted(plan.name(), y, key), opening, prev);
                    }
                }
            }
        }
    }

    /**
     * A corporation's accounts add up to its cash and portfolio (opening and closing) and cost base, but for its
     * shareholder loans either way.
     */
    private void eachCorporationIsItsAccounts(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var corporation : corporateRows(year)) {
                var c = corporation.getValue();
                BigDecimal opening = BigDecimal.ZERO;
                BigDecimal closing = BigDecimal.ZERO;
                BigDecimal costBase = BigDecimal.ZERO;
                for (var account : c.path("accounts").properties()) {
                    var a = account.getValue();
                    if (LOANS.contains(a.path("type").asString())) {
                        continue;
                    }
                    opening = opening.add(amount(a, "opening"));
                    closing = closing.add(amount(a, "closing"));
                    costBase = costBase.add(amount(a, "adjustedCostBase"));
                }
                tally.checked++;
                var where = "%s %s %s".formatted(plan.name(), yearOf(year), corporation.getKey());
                check(
                        broken,
                        where + ": opening cash and portfolio",
                        amount(c, "openingCash").add(amount(c, "openingPortfolio")),
                        opening);
                check(broken, where + ": cash and portfolio", amount(c, "cash").add(amount(c, "portfolio")), closing);
                check(broken, where + ": cost base", amount(c, "adjustedCostBase"), costBase);
            }
        }
    }

    /**
     * What's taken from an RRSP, RRIF or LIF is on a return the year it's taken: the owner's total income (line 15000)
     * is at least what their own plans paid out, but what passed at death (taxed to whoever the engine says) and what a
     * spousal plan's warning says was taxed to the contributor (s. 146(8.3), whatever the plan's kind: one becomes a
     * spousal plan by a transfer from one), which is on the contributor's; and the household's is at least everything
     * they paid out. Rollovers to a spouse's plan, direct transfers and amounts unlocked into an RRSP aren't income.
     */
    private void eachTaxableWithdrawalIsOnAReturn(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var owners = new HashMap<String, String>();
        for (var account : plan.request().path("accounts")) {
            owners.put(account.path("id").asString(), account.path("ownerId").asString());
        }
        var attributed = new HashMap<String, Map<String, JsonNode>>();
        for (var warning : plan.response().path("warnings")) {
            var w = warning.path("nominal");
            if (w.path("code").asString().equals("SPOUSAL_ATTRIBUTION")) {
                attributed
                        .computeIfAbsent(w.path("year").asString(), _ -> new HashMap<>())
                        .put(w.path("about").path(0).asString(), w);
            }
        }
        for (var year : plan.response().path("years")) {
            var taxes = year.path("household").path("taxes");
            var byOwner = new HashMap<String, BigDecimal>();
            var yearsAttributed = attributed.getOrDefault(yearOf(year), Map.of());
            BigDecimal household = BigDecimal.ZERO;
            for (var entry : year.path("household").path("accounts").properties()) {
                var a = entry.getValue().path("nominal");
                var type = a.path("type").asString();
                if (!TAXED_ON_WITHDRAWAL.contains(type)) {
                    continue;
                }
                var personal = a.path("personal");
                BigDecimal taxable = amount(a, "withdrawals")
                        .subtract(amount(personal, "rolledOverAtDeath"))
                        .subtract(amount(personal, "unlocked"))
                        .subtract(amount(personal, "transferredDirectly"));
                household = household.add(taxable);
                if (taxable.signum() > 0) {
                    var owner = owners.get(entry.getKey());
                    if (owner == null) {
                        broken.add("%s's %s has no owner".formatted(plan.name(), entry.getKey()));
                        continue;
                    }
                    var attribution = yearsAttributed.get(entry.getKey());
                    BigDecimal toContributor = attribution == null ? BigDecimal.ZERO : amount(attribution, "amount");
                    byOwner.merge(
                            owner,
                            taxable.subtract(amount(personal, "taxedAtDeath")).subtract(toContributor),
                            BigDecimal::add);
                    if (attribution != null) {
                        byOwner.merge(attribution.path("about").path(1).asString(), toContributor, BigDecimal::add);
                    }
                }
            }
            for (var owner : byOwner.entrySet()) {
                tally.checked++;
                BigDecimal income = amount(taxes.path(owner.getKey()).path("nominal"), "totalIncome");
                if (owner.getValue().subtract(income).signum() > 0) {
                    broken.add("%s %s %s: withdrew %s, total income %s"
                            .formatted(plan.name(), yearOf(year), owner.getKey(), owner.getValue(), income));
                }
            }
            BigDecimal income = BigDecimal.ZERO;
            for (var tax : taxes) {
                income = income.add(amount(tax.path("nominal"), "totalIncome"));
            }
            if (household.subtract(income).signum() > 0) {
                broken.add("%s %s: the household withdrew %s, total income %s"
                        .formatted(plan.name(), yearOf(year), household, income));
            }
        }
    }

    /**
     * Each person's RRSP and TFSA room: what's left is the opening room plus the new less what was contributed, and
     * opens next year's; RRSP contributions not yet deducted carry forward less what's deducted, which is the return's
     * RRSP deduction (line 20800). Next year's opening and the carry forward, nominal only; the first year's from the
     * last return's (the RRSP deduction limit less the unused contributions, which carry forward).
     */
    private void contributionRoomCarriesFromYearToYear(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var last = new HashMap<String, JsonNode>();
        for (var person : plan.request().path("people")) {
            last.put(
                    person.path("id").asString() + " rrsp",
                    Json.mapper()
                            .createObjectNode()
                            .put(
                                    "roomRemaining",
                                    amount(person.path("opening"), "rrspRoom")
                                            .subtract(amount(person.path("opening"), "unusedRrspContributions")))
                            .put("carriedForward", amount(person.path("opening"), "unusedRrspContributions")));
        }
        for (var year : plan.response().path("years")) {
            for (var person : year.path("household").path("contributionRoom").properties()) {
                for (var kind : List.of("rrsp", "tfsa")) {
                    var room = person.getValue().path("nominal").path(kind);
                    var where = "%s %s %s %s".formatted(plan.name(), yearOf(year), person.getKey(), kind);
                    tally.checked++;
                    check(
                            broken,
                            where + ": room remaining",
                            amount(room, "roomRemaining"),
                            amount(room, "opening").add(amount(room, "newRoom")).subtract(amount(room, "contributed")));
                    if (kind.equals("rrsp")) {
                        check(
                                broken,
                                where + ": deducted",
                                amount(room, "deducted"),
                                amount(
                                        year.path("household")
                                                .path("taxes")
                                                .path(person.getKey())
                                                .path("nominal"),
                                        "rrspDeduction"));
                    }
                    var before = last.put(person.getKey() + " " + kind, room);
                    if (before != null) {
                        check(broken, where + ": opening", amount(room, "opening"), amount(before, "roomRemaining"));
                    }
                    if (kind.equals("rrsp") && before != null) {
                        check(
                                broken,
                                where + ": carried forward",
                                amount(room, "carriedForward"),
                                amount(before, "carriedForward")
                                        .add(amount(room, "contributed"))
                                        .subtract(amount(room, "deducted")));
                    }
                }
            }
        }
    }

    /**
     * A corporation's GRIP, RDTOH and CDA each close at their opening plus additions less reductions.
     */
    private void eachCorporatePoolClosesByItsAdditionsAndReductions(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var corporation : corporateRows(year)) {
                var tax = corporation.getValue().path("tax");
                for (var pool : List.of("grip", "eligibleRdtoh", "nonEligibleRdtoh", "cda")) {
                    var p = tax.path(pool);
                    tally.checked++;
                    check(
                            broken,
                            "%s %s %s %s: closing".formatted(plan.name(), yearOf(year), corporation.getKey(), pool),
                            amount(p, "closing"),
                            amount(p, "opening").add(amount(p, "additions")).subtract(amount(p, "reductions")));
                }
            }
        }
    }

    /**
     * A corporation's GRIP, RDTOH and CDA open each year at the last year's close.
     */
    private void eachCorporatePoolOpensAtLastYearsClose(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var last = new HashMap<String, BigDecimal>();
        for (var year : plan.response().path("years")) {
            for (var corporation : corporateRows(year)) {
                var row = corporation.getValue();
                var tax = row.path("tax");
                for (var pool : List.of("grip", "eligibleRdtoh", "nonEligibleRdtoh", "cda")) {
                    var p = tax.path(pool);
                    // What a loss carried back took off each RDTOH (lossCarryBackReductions) comes off the
                    // return's closing.
                    var closed = last.put(
                            corporation.getKey() + " " + pool,
                            amount(p, "closing")
                                    .subtract(
                                            pool.endsWith("Rdtoh")
                                                    ? amount(row.path("lossCarryBackReductions"), pool)
                                                    : BigDecimal.ZERO));
                    if (closed != null) {
                        tally.checked++;
                        check(
                                broken,
                                "%s %s %s %s: opening".formatted(plan.name(), yearOf(year), corporation.getKey(), pool),
                                amount(p, "opening"),
                                closed);
                    }
                }
            }
        }
    }

    /**
     * Each RDTOH a year closes with, less what its losses carried back (and a payer's through its Part IV) took off it
     * (lossCarryBackReductions), is nil at least (s. 129(4) "the amount, if any"): what next year and a wind-up the day
     * after a last death open with (NextOpening, no floor of their own).
     */
    private void eachCorporateRdtohOpensNextYearAtNilAtLeast(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var corporation : corporateRows(year)) {
                var row = corporation.getValue();
                for (var pool : List.of("eligibleRdtoh", "nonEligibleRdtoh")) {
                    tally.checked++;
                    BigDecimal opens = amount(row.path("tax").path(pool), "closing")
                            .subtract(amount(row.path("lossCarryBackReductions"), pool));
                    if (opens.signum() < 0) {
                        broken.add("%s %s %s %s: opens next year at %s"
                                .formatted(plan.name(), yearOf(year), corporation.getKey(), pool, opens));
                    }
                }
            }
        }
    }

    /**
     * Each year, what the return refunds of the CPP and EI the pays deducted (T1 lines 44800 and 45000) is part of what
     * they deducted (from the start, and in the start year those before it): never negative, never more.
     */
    private void thePaysOverpaymentsAreWithinWhatTheyDeducted(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            var nominal = year.path("nominal");
            BigDecimal overpaid = amount(nominal, "payOverpayments");
            BigDecimal deducted =
                    amount(nominal, "payrollDeductions").add(amount(nominal, "payrollDeductionsBeforeStart"));
            if (overpaid.signum() < 0 || overpaid.compareTo(deducted) > 0) {
                broken.add("%s %s: %s refunded of %s deducted"
                        .formatted(plan.name(), year.path("year").asString(), overpaid, deducted));
            }
            if (overpaid.signum() > 0) {
                tally.checked++;
            }
        }
    }

    /**
     * Over the plan, the household's tax booked is what it paid (withheld, that from the pays before the start among
     * it, the CPP and EI overpaid from pay, instalments, those before the start among them, balances settled net of
     * refunds, the Canada workers benefit each return deems paid, line 45300, less the advances of it each adds back,
     * line 41500, but the last year's January advance after the plan, which the plan never pays out and its balance
     * nets), less a rework's benefit overpayments repaid with a balance or owed at the end (household.overpayments: not
     * tax) plus what it owes at the end, less what it owed at the start (each person's opening taxOwing); an earlier
     * death's tax on shares that leave the household is paid by that estate from the shares
     * (shares-at-death-no-spouse), and an estate leaving the household pays its final return's balance
     * (separated-spouse-will-revoked): what its afterTaxEstate took off what the will gave with what the province owes
     * and the CPP death benefit it keeps after its own T3, less its probate, the shares' tax it pays from them
     * (corporations-estate-leaving-household-breaks-association) and what the deceased owed the corporations
     * (owedToCorporations), a refund being in neither.
     */
    private void theTaxBookedIsWhatWasPaidAndOwed(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var years = plan.response().path("years");
        tally.checked++;
        BigDecimal booked = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (var year : years) {
            var nominal = year.path("nominal");
            booked = booked.add(taxBooked(nominal));
            paid = paid.add(amount(nominal, "taxWithheld"))
                    .add(amount(nominal, "taxWithheldBeforeStart"))
                    .add(amount(nominal, "payOverpayments"))
                    .add(amount(nominal, "taxInstalments"))
                    .add(amount(nominal, "taxInstalmentsBeforeStart"))
                    .add(amount(nominal, "taxSettled"))
                    .add(amount(nominal, "workersBenefitAdvanceAfterPlan"));
            for (var tax : year.path("household").path("taxes")) {
                // Every payment the returns deem (lines 45300, 45200, 47900) is paid against the tax, line 41500
                // in it.
                paid = paid.add(amount(tax.path("nominal"), "workersBenefit"))
                        .add(amount(tax.path("nominal"), "medicalExpenseSupplement"))
                        .add(amount(tax.path("nominal").path("provincial"), "refundableCredits"));
            }
            for (var tax : year.path("household").path("dependantTaxes")) {
                paid = paid.add(amount(tax.path("nominal"), "workersBenefit"))
                        .add(amount(tax.path("nominal"), "medicalExpenseSupplement"))
                        .add(amount(tax.path("nominal").path("provincial"), "refundableCredits"));
            }
            // A rework's benefit overpayments are repaid with a balance (or owed by the estate), not tax.
            for (var person : year.path("household").path("overpayments")) {
                for (var benefit : person.path("nominal")) {
                    for (var part : benefit) {
                        paid = paid.subtract(part.decimalValue());
                    }
                }
            }
        }
        BigDecimal owedAtStart = BigDecimal.ZERO;
        for (var person : plan.request().path("people")) {
            owedAtStart = owedAtStart.add(amount(person.path("opening"), "taxOwing"));
        }
        var lastYear = years.get(years.size() - 1).path("year").asString();
        BigDecimal paidByEstates = BigDecimal.ZERO;
        for (var estate : plan.response().path("summary").path("estates")) {
            var nominal = estate.path("nominal");
            if (!nominal.path("date").asString().startsWith(lastYear)) {
                paidByEstates = paidByEstates.add(amount(nominal, "sharesFinalReturnTax"));
            }
            if (nominal.has("afterTaxEstate")) {
                paidByEstates = paidByEstates
                        .add(amount(nominal, "primaryWill"))
                        .add(amount(nominal, "secondaryWill"))
                        .add(amount(nominal, "provincialGisSupplementOwed"))
                        .add(amount(nominal, "cppDeathBenefit"))
                        .subtract(amount(nominal.path("estateReturn"), "incomeAllocations"))
                        .subtract(amount(nominal.path("estateReturn"), "totalTax"))
                        .subtract(amount(nominal.path("probate"), "tax"))
                        // The will's gifts to charities: not tax.
                        .subtract(amount(nominal, "charitableGiftsByWill"))
                        .subtract(amount(nominal, "afterTaxEstate"))
                        // The shares' tax it pays from them: their final return's, counted above, and its own.
                        .subtract(amount(nominal, "sharesFinalReturnTax"))
                        .subtract(amount(nominal, "sharesEstateTax"))
                        // The deceased's debt to the corporations: not tax.
                        .subtract(amount(nominal, "owedToCorporations"));
            }
        }
        BigDecimal owedAtEnd = amount(years.get(years.size() - 1).path("nominal"), "taxOwing");
        BigDecimal off =
                booked.subtract(paid).subtract(owedAtEnd).add(owedAtStart).subtract(paidByEstates);
        // Each year's amounts are rounded to the cent.
        if (off.signum() != 0) {
            broken.add("%s: booked %s, paid %s, owed %s at the end and %s at the start, paid by estates %s: off by %s"
                    .formatted(plan.name(), booked, paid, owedAtEnd, owedAtStart, paidByEstates, off));
        }
    }

    /**
     * Over the plan, the corporations' tax booked (their returns as filed, and what reworking them since added, in the
     * year it's assessed) less what carry-backs refunded is what their rows' returns (each as it stands now) give less
     * those refunds; and each corporation's is what it paid (instalments, balances settled net of refunds) plus what it
     * owes at the end, less what it owed at the start (its opening taxOwing and last year's instalments still to pay,
     * its unpaidInstalments, s. 157(1)), the start year's instalments due before the start among what it paid.
     */
    private void eachCorporationsTaxBookedIsWhatItPaidAndOwed(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var years = plan.response().path("years");
        BigDecimal booked = BigDecimal.ZERO;
        BigDecimal returns = BigDecimal.ZERO;
        var returnsLessRefunds = new HashMap<String, BigDecimal>();
        var paid = new HashMap<String, BigDecimal>();
        var owing = new HashMap<String, BigDecimal>();
        for (var year : years) {
            booked = booked.add(amount(year.path("nominal"), "corporateTax"))
                    .add(amount(year.path("nominal"), "corporateReassessedTax"));
            for (var corporation : corporateRows(year)) {
                var c = corporation.getValue();
                BigDecimal tax = amount(c.path("tax"), "netTax");
                returns = returns.add(tax);
                // Its losses carried back and the others' (its Part IV on their refunds, by the notices of
                // reassessment they bring) are assessed with the loss year, its earlier rows as filed.
                BigDecimal byPayers = BigDecimal.ZERO;
                for (var notice : c.path("reassessedByPayers")) {
                    byPayers = byPayers.add(amount(notice, "balance"));
                }
                if (byPayers.subtract(amount(c, "payersCarryBackTax")).signum() != 0) {
                    broken.add("%s %s %s: payers' notices %s, payersCarryBackTax %s"
                            .formatted(
                                    plan.name(),
                                    yearOf(year),
                                    corporation.getKey(),
                                    byPayers,
                                    amount(c, "payersCarryBackTax")));
                }
                returnsLessRefunds.merge(
                        corporation.getKey(),
                        tax.subtract(amount(c.path("lossCarryBack"), "refund")).add(byPayers),
                        BigDecimal::add);
                paid.merge(
                        corporation.getKey(),
                        amount(c, "taxPaid").add(amount(c, "taxInstalmentsBeforeStart")),
                        BigDecimal::add);
                owing.put(corporation.getKey(), amount(c, "taxOwing").add(amount(c, "taxInstalmentsOwing")));
            }
        }
        if (paid.isEmpty()) {
            return;
        }
        tally.checked++;
        if (booked.subtract(returns).signum() != 0) {
            broken.add("%s: corporate tax booked %s, the returns' %s".formatted(plan.name(), booked, returns));
        }
        for (var corporation : plan.request().path("corporations")) {
            var id = corporation.path("id").asString();
            if (!paid.containsKey(id)) {
                continue;
            }
            BigDecimal owedAtStart = amount(corporation.path("opening"), "taxOwing");
            for (var instalment : corporation.path("unpaidInstalments")) {
                owedAtStart = owedAtStart.add(amount(instalment, "amount"));
            }
            BigDecimal off = getRequired(returnsLessRefunds, id)
                    .subtract(getRequired(paid, id))
                    .subtract(getRequired(owing, id))
                    .add(owedAtStart);
            // Each year's amounts are rounded to the cent.
            if (off.signum() != 0) {
                broken.add("%s %s: returns less refunds %s, paid %s, owed %s at the end: off by %s"
                        .formatted(
                                plan.name(),
                                id,
                                getRequired(returnsLessRefunds, id),
                                getRequired(paid, id),
                                getRequired(owing, id),
                                off));
            }
        }
    }

    /**
     * The spouse amount is claimed only by one married at some time in the year and not separated (ITA s. 118(1)(a)):
     * never after the year of a separation (but for a union since), nor in a year it begins on January 1.
     */
    private void theSpouseAmountIsClaimedOnlyWhileMarried(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var separations = new ArrayList<JsonNode>();
        var unions = new ArrayList<JsonNode>();
        for (var e : plan.response().path("summary").path("events")) {
            var event = e.path("event");
            switch (event.path("_type").asString()) {
                case "Separation" -> separations.add(event);
                case "Union" -> unions.add(event);
                default -> {}
            }
        }
        for (var year : plan.response().path("years")) {
            Year y = Year.of(year.path("year").asInt());
            for (var tax : year.path("household").path("taxes").properties()) {
                if (!tax.getValue().path("nominal").path("spouseAmountClaimed").asBoolean()) {
                    continue;
                }
                tally.checked++;
                var person = tax.getKey();
                for (var separation : separations) {
                    if (!involves(separation, person)) {
                        continue;
                    }
                    var date = LocalDate.parse(separation.path("date").asString());
                    boolean apart = Year.from(date).isBefore(y) || date.equals(y.atDay(1));
                    boolean unitedSince = unions.stream()
                            .anyMatch(u -> involves(u, person)
                                    && LocalDate.parse(u.path("date").asString())
                                            .isAfter(date)
                                    && !Year.from(LocalDate.parse(u.path("date").asString()))
                                            .isAfter(y));
                    if (apart && !unitedSince) {
                        broken.add("%s %s %s: claims the spouse amount, separated %s"
                                .formatted(plan.name(), y, person, date));
                    }
                }
            }
        }
    }

    private static boolean involves(JsonNode event, String person) {
        return event.path("first").asString().equals(person)
                || event.path("second").asString().equals(person);
    }

    /**
     * A RRIF or LIF pays out at least its year's minimum, whatever it moved directly to another of its annuitant's
     * (s. 146.3(2)(e.1), (e.2)) or passed on at a death. Money unlocked counts: a withdrawal on a shortened life
     * expectancy or non-residency is paid out of the fund (s. 146.3(1) "minimum amount"), and the one-time unlocking
     * moves money only in a LIF's first year, which has no minimum.
     */
    private void eachRetirementFundPaysItsMinimum(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var account : year.path("household").path("accounts").properties()) {
                var row = account.getValue().path("nominal");
                var personal = row.path("personal");
                if (!personal.has("minimumWithdrawal")) {
                    continue;
                }
                tally.checked++;
                BigDecimal paidOut = amount(row, "withdrawals")
                        .subtract(amount(personal, "transferredDirectly"))
                        .subtract(amount(personal, "taxedAtDeath"))
                        .subtract(amount(personal, "rolledOverAtDeath"));
                if (amount(personal, "minimumWithdrawal").subtract(paidOut).signum() > 0) {
                    broken.add("%s %s %s: paid out %s, its minimum %s"
                            .formatted(
                                    plan.name(),
                                    yearOf(year),
                                    account.getKey(),
                                    paidOut,
                                    amount(personal, "minimumWithdrawal")));
                }
            }
        }
    }

    /**
     * Over the plan, what a corporation's pays held back (with its own CPP and EI) and its payroll tax is what it
     * remitted, each remittance on its own day, and what it still owes at the end.
     */
    private void eachCorporationRemitsWhatItsPaysHeldBack(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var explained = run.explained();
        LocalDate startDate =
                LocalDate.parse(explained.path("summary").path("startDate").asString());
        var years = explained.path("years");
        var owed = new HashMap<String, BigDecimal>();
        for (var corp : plan.request().path("corporations")) {
            String id = corp.path("id").asString();
            for (var due : corp.path("payrollTaxBefore").path("amountsOwing")) {
                owed.merge(id, amount(due, "amount"), BigDecimal::add);
            }
            for (var due : corp.path("unpaidRemittances")) {
                owed.merge(id, amount(due, "amount"), BigDecimal::add);
            }
        }
        var lastSeen = new HashMap<String, JsonNode>();
        for (var year : years) {
            for (var corp : year.path("corporations").properties()) {
                var nominal = corp.getValue().path("nominal");
                lastSeen.put(corp.getKey(), nominal);
                BigDecimal beforeStart = amount(nominal, "payrollTaxInstalmentsBeforeStart");
                if (beforeStart.signum() != 0) {
                    owed.merge(corp.getKey(), beforeStart.negate(), BigDecimal::add);
                }
            }
            for (var corporation : year.path("trace").path("corporations").properties()) {
                for (var flow : corporation.getValue()) {
                    BigDecimal moved = switch (flow.path("_type").asString()) {
                        case "Payroll" ->
                            LocalDate.parse(flow.path("date").asString()).isBefore(startDate)
                                    ? BigDecimal.ZERO
                                    : amount(flow, "remitted");
                        case "PayrollTax" -> amount(flow, "amount");
                        case "PayrollRemittance" -> amount(flow, "amount").negate();
                        default -> BigDecimal.ZERO;
                    };
                    if (moved.signum() != 0) {
                        owed.merge(corporation.getKey(), moved, BigDecimal::add);
                    }
                }
            }
        }
        if (owed.isEmpty()) {
            return;
        }
        for (var corporation : owed.entrySet()) {
            var c = lastSeen.get(corporation.getKey());
            if (c == null) {
                continue;
            }
            tally.checked++;
            check(
                    broken,
                    "%s %s: held back and payroll tax less remitted".formatted(plan.name(), corporation.getKey()),
                    corporation.getValue(),
                    amount(c, "payrollRemittancesOwing").add(amount(c, "payrollTaxOwing")));
        }
    }

    /** Each corporate account's balance moves by its opening + deposits - withdrawals + income + growth. */
    private void eachCorporateAccountsBalanceMovesByItsFlows(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var corp : corporateRows(year)) {
                for (var entry : corp.getValue().path("accounts").properties()) {
                    var a = entry.getValue();
                    tally.checked++;
                    BigDecimal expected = amount(a, "opening")
                            .add(amount(a, "deposits"))
                            .subtract(amount(a, "withdrawals"))
                            .add(amount(a, "income"))
                            .add(amount(a, "growth"));
                    check(
                            broken,
                            "%s %s %s %s: closing".formatted(plan.name(), yearOf(year), corp.getKey(), entry.getKey()),
                            amount(a, "closing"),
                            expected);
                }
            }
        }
    }

    /** Each active trust's investments are non-negative and its T3 totalTax equals federal + provincial. */
    private void eachTrustsBalancesAndTaxAreConsistent(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var entry : year.path("trusts").properties()) {
                var t = entry.getValue().path("nominal");
                tally.checked++;
                if (amount(t, "investments").signum() < 0) {
                    broken.add("%s %s %s: negative trust investments %s"
                            .formatted(plan.name(), yearOf(year), entry.getKey(), amount(t, "investments")));
                }
                var tax = t.path("tax");
                check(
                        broken,
                        "%s %s %s: T3 totalTax".formatted(plan.name(), yearOf(year), entry.getKey()),
                        amount(tax, "totalTax"),
                        amount(tax, "federalTax").add(amount(tax.path("provincial"), "tax")));
            }
        }
    }

    /**
     * A trust pays in a year what its T3 of the year before left owing (line 78, a refund negative) less the tax a loss
     * carried back from that year refunds (T3A): the cash it paid is the last return's balance, year to year; the first
     * year's, from the opening balance owing, isn't checked.
     */
    private void eachTrustPaysLastYearsBalanceOwing(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var last = new HashMap<String, JsonNode>();
        var lastYear = new HashMap<String, Integer>();
        for (var year : plan.response().path("years")) {
            int calendar = Integer.parseInt(yearOf(year));
            for (var entry : year.path("trusts").properties()) {
                var t = entry.getValue().path("nominal");
                var before = last.put(entry.getKey(), t);
                var beforeYear = lastYear.put(entry.getKey(), calendar);
                if (before == null || beforeYear == null || beforeYear != calendar - 1) {
                    continue;
                }
                tally.checked++;
                check(
                        broken,
                        "%s %s %s: tax paid, last year's balance owing"
                                .formatted(plan.name(), yearOf(year), entry.getKey()),
                        amount(t, "taxPaid"),
                        amount(before.path("step5"), "balanceOwingOrRefund")
                                .subtract(amount(before.path("lossCarryBack"), "refund")));
            }
        }
    }

    /** Each trust opens each consecutive year at the cash and investments the year before closed with. */
    private void eachTrustOpensAtLastYearsClose(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var last = new HashMap<TrustId, TrustYear>();
        for (var year : run.plainProjection().years()) {
            for (var entry : year.trusts().entrySet()) {
                var t = entry.getValue().nominal();
                var before = last.put(entry.getKey(), t);
                if (before == null || !before.year().plusYears(1).equals(t.year())) {
                    continue;
                }
                tally.checked++;
                var where = "%s %s %s".formatted(plan.name(), t.year(), entry.getKey());
                check(
                        broken,
                        where + ": opening cash",
                        t.openingCash().amount(),
                        before.cash().amount());
                check(
                        broken,
                        where + ": opening investments",
                        t.openingInvestments().amount(),
                        before.investments().amount());
            }
        }
    }

    /**
     * For every trust year with no investments (pure cash), closing cash equals opening cash plus corporate dividends
     * and capital returned, less cash payouts to the household, corporations and dependants, loan interest paid, prior
     * year tax paid, and current-year instalments paid.
     */
    private void eachTrustsInYearCashRollsForward(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var trustIds = new HashSet<String>();
        plan.projectionRequest().getTrusts().forEach(t -> trustIds.add(t.getId().value()));
        if (trustIds.isEmpty()) {
            return;
        }
        LocalDate startDate = plan.projectionRequest().getStartDate();
        var explained = run.explained();
        var dividendsReceived = new HashMap<String, BigDecimal>();
        var capitalReturned = new HashMap<String, BigDecimal>();
        var paidToHousehold = new HashMap<String, BigDecimal>();
        var paidToCorporations = new HashMap<String, BigDecimal>();
        var paidToDependants = new HashMap<String, BigDecimal>();

        for (var yearNode : explained.path("years")) {
            String y = yearOf(yearNode);
            for (var flow : yearNode.path("trace").path("household")) {
                String trustId = flow.path("trustId").asString("");
                if (!trustIds.contains(trustId)) {
                    continue;
                }
                if ("Income".equals(flow.path("_type").asString())) {
                    paidToHousehold.merge(trustId + " " + y, amount(flow, "gross"), BigDecimal::add);
                }
            }
            for (var payer : yearNode.path("trace").path("corporations").properties()) {
                for (var flow : payer.getValue()) {
                    if (!payer.getKey().equals(flow.path("corporationId").asString(""))) {
                        continue;
                    }
                    String dateText = flow.path("date").asString("");
                    if (dateText.isEmpty()) {
                        continue;
                    }
                    LocalDate date = LocalDate.parse(dateText);
                    if (date.isBefore(startDate)) {
                        continue;
                    }
                    String flowYear = String.valueOf(date.getYear());
                    String type = flow.path("_type").asString();
                    switch (type) {
                        case "Dividend" -> {
                            String to = flow.path("recipientId")
                                    .asString(flow.path("holderId").asString(""));
                            if (trustIds.contains(to)) {
                                dividendsReceived.merge(to + " " + flowYear, amount(flow, "amount"), BigDecimal::add);
                            }
                        }
                        case "CapitalReturned" -> {
                            String holder = flow.path("holderId").asString("");
                            if (trustIds.contains(holder)) {
                                capitalReturned.merge(holder + " " + flowYear, amount(flow, "amount"), BigDecimal::add);
                            }
                        }
                        case "FromTrust" -> {
                            String trustId = flow.path("trustId").asString("");
                            if (trustIds.contains(trustId)) {
                                paidToCorporations.merge(
                                        trustId + " " + flowYear, amount(flow, "amount"), BigDecimal::add);
                            }
                        }
                        default -> {}
                    }
                }
            }
        }
        for (var warning : explained.path("warnings")) {
            var w = warning.path("nominal");
            if ("TRUST_DEPENDANT_ALLOCATION".equals(w.path("code").asString())) {
                String trustId = w.path("about").path(0).asString("");
                String wYear = w.path("year").asString("");
                if (trustIds.contains(trustId) && !wYear.isEmpty()) {
                    paidToDependants.merge(trustId + " " + wYear, amount(w, "amount"), BigDecimal::add);
                }
            }
        }

        for (var year : run.plainProjection().years()) {
            for (var entry : year.trusts().entrySet()) {
                var t = entry.getValue().nominal();
                if (!t.openingInvestments().isZero()
                        || !t.investments().isZero()
                        || !t.paidOut().isEmpty()) {
                    continue;
                }
                tally.checked++;
                String key = entry.getKey().value() + " " + t.year();
                BigDecimal expected = t.openingCash()
                        .amount()
                        .add(dividendsReceived.getOrDefault(key, BigDecimal.ZERO))
                        .add(capitalReturned.getOrDefault(key, BigDecimal.ZERO))
                        .subtract(paidToHousehold.getOrDefault(key, BigDecimal.ZERO))
                        .subtract(paidToCorporations.getOrDefault(key, BigDecimal.ZERO))
                        .subtract(paidToDependants.getOrDefault(key, BigDecimal.ZERO))
                        .subtract(t.request().getCarryingCharges().amount())
                        .subtract(t.taxPaid().amount())
                        .subtract(t.step5().instalmentsPaid().amount());
                check(
                        broken,
                        "%s %s %s: in-year trust cash roll-forward".formatted(plan.name(), t.year(), entry.getKey()),
                        t.cash().amount(),
                        expected);
            }
        }
    }

    /**
     * A shareholder loan or due-from-shareholder account opens each year (each taxation year, for a corporation with
     * a year end that isn't December 31) at the close of the one before. Beside the same check made of every account,
     * it reads the two kinds by the request's account types, so it counts them.
     */
    private void eachShareholderLoanOpensAtLastYearsClose(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var loans = new HashSet<String>();
        for (var corporation : plan.request().path("corporations")) {
            for (var account : corporation.path("accounts")) {
                String type = account.path("_type").asString();
                if (LOANS.contains(type)) {
                    loans.add(corporation.path("id").asString() + " "
                            + account.path("id").asString());
                }
            }
        }
        if (loans.isEmpty()) {
            return;
        }
        var last = new HashMap<String, BigDecimal>();
        for (var year : plan.response().path("years")) {
            for (var corporation : corporateRows(year)) {
                for (var account : corporation.getValue().path("accounts").properties()) {
                    String key = corporation.getKey() + " " + account.getKey();
                    if (!loans.contains(key)) {
                        continue;
                    }
                    var closed = last.put(key, amount(account.getValue(), "closing"));
                    if (closed != null) {
                        tally.checked++;
                        check(
                                broken,
                                "%s %s %s: opening".formatted(plan.name(), yearOf(year), key),
                                amount(account.getValue(), "opening"),
                                closed);
                    }
                }
            }
        }
    }

    /**
     * Each person's FHSA room: the deduction is the return's (line 20805), the contributions not yet deducted carry
     * forward no more than last year's plus what was contributed less what was deducted (Schedule 15 line 58; less
     * only where transfers out of the FHSA take them), and the participation room next year opens with is no more than
     * what this year's opening and new room less its contributions leave (s. 146.6: the carry-forward is capped, and
     * ends with the participation period). That last holds where the person has no excess FHSA amount in either year
     * and no taxable FHSA income on the return: a designation or an excess-reducing withdrawal adds to it.
     */
    private void fhsaRoomCarriesFromYearToYear(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var last = new HashMap<String, JsonNode>();
        var lastYear = new HashMap<String, Integer>();
        var lastFhsaIncome = new HashMap<String, BigDecimal>();
        for (var year : plan.response().path("years")) {
            int calendar = Integer.parseInt(yearOf(year));
            var taxes = year.path("household").path("taxes");
            for (var person : year.path("household").path("contributionRoom").properties()) {
                var room = person.getValue().path("nominal").path("fhsa");
                if (!room.isObject()) {
                    continue;
                }
                var where = "%s %s %s FHSA".formatted(plan.name(), yearOf(year), person.getKey());
                tally.checked++;
                var tax = taxes.path(person.getKey()).path("nominal");
                if (!tax.isObject()) {
                    tax = year.path("household")
                            .path("dependantTaxes")
                            .path(person.getKey())
                            .path("nominal");
                }
                BigDecimal fhsaIncome = BigDecimal.ZERO;
                if (tax.isObject()) {
                    check(broken, where + ": deducted", amount(room, "deducted"), amount(tax, "fhsaDeduction"));
                    fhsaIncome = amount(tax.path("income"), "fhsaIncome");
                }
                var before = last.put(person.getKey(), room);
                var beforeYear = lastYear.put(person.getKey(), calendar);
                var beforeIncome = lastFhsaIncome.put(person.getKey(), fhsaIncome);
                if (before == null || beforeYear == null || beforeYear != calendar - 1) {
                    continue;
                }
                BigDecimal unused = amount(before, "carriedForward")
                        .add(amount(room, "contributed"))
                        .subtract(amount(room, "deducted"));
                if (amount(room, "carriedForward").compareTo(unused) > 0) {
                    broken.add("%s: carried forward %s, more than last year's and this year's net %s"
                            .formatted(where, amount(room, "carriedForward"), unused));
                }
                if (amount(before, "newRoom").signum() > 0
                        && amount(before, "excess").signum() == 0
                        && amount(room, "excess").signum() == 0
                        && (beforeIncome == null || beforeIncome.signum() == 0)) {
                    BigDecimal left = amount(before, "opening")
                            .add(amount(before, "newRoom"))
                            .subtract(amount(before, "contributed"))
                            .max(BigDecimal.ZERO);
                    if (amount(room, "opening").compareTo(left) > 0) {
                        broken.add("%s: opening participation room %s, more than last year's unused %s"
                                .formatted(where, amount(room, "opening"), left));
                    }
                }
            }
        }
    }

    /**
     * What an owner took from their FHSAs as taxable withdrawals in a year (the trace's withdrawals of that character,
     * which a qualifying withdrawal's transfer and a rollover into an RRSP aren't) is what their return has on line
     * 12905 (T4FHSA box 22, s. 146.6(6)).
     */
    private void eachTaxableFhsaWithdrawalIsOnTheOwnersReturn(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var owners = new HashMap<String, String>();
        for (var account : plan.request().path("accounts")) {
            if (account.path("_type").asString().equals("FHSA")) {
                owners.put(
                        account.path("id").asString(), account.path("ownerId").asString());
            }
        }
        if (owners.isEmpty()) {
            return;
        }
        for (var year : run.explained().path("years")) {
            var taxed = new HashMap<String, BigDecimal>();
            var household = year.path("household");
            for (var owner : new HashSet<>(owners.values())) {
                if (household.path("taxes").path(owner).path("nominal").isObject()
                        || household
                                .path("dependantTaxes")
                                .path(owner)
                                .path("nominal")
                                .isObject()) {
                    taxed.put(owner, BigDecimal.ZERO);
                }
            }
            for (var flow : year.path("trace").path("household")) {
                var owner = owners.get(flow.path("fromAccountId").asString(""));
                if (owner != null
                        && taxed.containsKey(owner)
                        && flow.path("_type").asString().equals("Withdrawal")
                        && flow.path("character").asString().equals("FHSA_WITHDRAWAL")) {
                    taxed.merge(owner, amount(flow, "amount"), BigDecimal::add);
                }
            }
            for (var owner : taxed.entrySet()) {
                tally.checked++;
                var taxNode = household.path("taxes").path(owner.getKey()).path("nominal");
                if (!taxNode.isObject()) {
                    taxNode = household
                            .path("dependantTaxes")
                            .path(owner.getKey())
                            .path("nominal");
                }
                var income = taxNode.path("income");
                check(
                        broken,
                        "%s %s %s: taxable FHSA income, line 12905"
                                .formatted(plan.name(), yearOf(year), owner.getKey()),
                        amount(income, "fhsaIncome"),
                        owner.getValue());
            }
        }
    }

    /**
     * Every RESP educational assistance payment (s. 146.1(7), T4A box 042) lands on the student beneficiary's T1 line
     * 13000 (other income), and every accumulated income payment (s. 146.1(7.1), T4A box 040) lands on the subscriber's
     * T1 line 13000.
     */
    private void eachTaxableRespPaymentIsOnTheRecipientsReturn(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : run.plainProjection().years()) {
            var household = year.household();
            for (var entry : household.respEap().entrySet()) {
                var eap = entry.getValue();
                if (!eap.isPositive()) {
                    continue;
                }
                tally.checked++;
                var where = "%s %s %s: RESP EAP on line 13000".formatted(plan.name(), year.year(), entry.getKey());
                var depTaxes = household.dependantTaxes();
                var tax = depTaxes == null ? null : depTaxes.get(entry.getKey());
                if (tax == null) {
                    broken.add(where + ": no dependant return for EAP " + eap);
                } else {
                    var line13000 = tax.nominal().income().otherIncome();
                    if (line13000.isLessThan(eap)) {
                        broken.add("%s: line 13000 %s < EAP %s".formatted(where, line13000, eap));
                    }
                }
            }
            for (var entry : household.respAip().entrySet()) {
                var aip = entry.getValue();
                if (!aip.isPositive()) {
                    continue;
                }
                tally.checked++;
                var where = "%s %s %s: RESP AIP on line 13000".formatted(plan.name(), year.year(), entry.getKey());
                var tax = household.taxes().get(entry.getKey());
                if (tax == null) {
                    broken.add(where + ": no return for AIP " + aip);
                } else {
                    var line13000 = tax.nominal().income().otherIncome();
                    if (line13000.isLessThan(aip)) {
                        broken.add("%s: line 13000 %s < AIP %s".formatted(where, line13000, aip));
                    }
                }
            }
        }
    }

    /**
     * RESP pool continuity and ITA s. 204.94(2) Part X.5 additional tax against deducted {@code AIP_ROLLOVER}:
     * every RESP account closes non-negative and at nil once an {@code AIP_ROLLOVER} terminates it; EAP + AIP stay
     * within RESP withdrawals; recorded {@code RespCalculator} calls have non-negative pools and exact EAP
     * apportionment; and each subscriber's Part X.5 additional tax matches 20% of AIP less the deducted RRSP rollover
     * (capped at the lifetime limit).
     */
    private void eachRespPoolAndPartX5TaxIsConsistent(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var respOwners = new HashMap<AccountId, PersonId>();
        var respCountByOwner = new HashMap<PersonId, Integer>();
        for (var account : plan.projectionRequest().getAccounts()) {
            if (account instanceof RespAccount resp) {
                respOwners.put(resp.getId(), resp.getOwnerId());
                respCountByOwner.merge(resp.getOwnerId(), 1, Integer::sum);
            }
        }
        if (respOwners.isEmpty()) {
            return;
        }

        var explainedYears = new HashMap<Year, JsonNode>();
        for (var yearNode : run.explained().path("years")) {
            explainedYears.put(Year.of(Integer.parseInt(yearOf(yearNode))), yearNode);
        }

        var priorReductionsUsed = new HashMap<PersonId, Money>();
        for (var year : run.plainProjection().years()) {
            var household = year.household();
            var yearNode = explainedYears.get(year.year());
            Money totalRespWithdrawals = Money.ZERO;
            for (var entry : respOwners.entrySet()) {
                var acct = household.accounts().get(entry.getKey());
                if (acct == null) {
                    continue;
                }
                tally.checked++;
                var nom = acct.nominal();
                if (nom.closing().isNegative()) {
                    broken.add("%s %s %s: negative RESP closing %s"
                            .formatted(plan.name(), year.year(), entry.getKey(), nom.closing()));
                }
                totalRespWithdrawals = totalRespWithdrawals.plus(nom.withdrawals());
            }

            var rolledByOwner = new HashMap<PersonId, Money>();
            var rolledAccounts = new HashSet<AccountId>();
            if (yearNode != null) {
                for (var flow : yearNode.path("trace").path("household")) {
                    if (!"Transfer".equals(flow.path("_type").asString())
                            || !"AIP_ROLLOVER".equals(flow.path("reason").asString())) {
                        continue;
                    }
                    String fromId = flow.path("fromAccountId").asString("");
                    if (fromId.isEmpty()) {
                        continue;
                    }
                    var accountId = AccountId.of(fromId);
                    var ownerId = respOwners.get(accountId);
                    if (ownerId != null) {
                        Money amt = money(flow, "amount");
                        rolledByOwner.merge(ownerId, amt, Money::plus);
                        rolledAccounts.add(accountId);
                    }
                }
            }
            for (var accountId : rolledAccounts) {
                var acct = household.accounts().get(accountId);
                if (acct != null && !acct.nominal().closing().isZero()) {
                    broken.add("%s %s %s: RESP not closed after AIP_ROLLOVER, closing %s"
                            .formatted(
                                    plan.name(),
                                    year.year(),
                                    accountId,
                                    acct.nominal().closing()));
                }
            }

            Money totalEap = Money.sum(household.respEap().values());
            Money totalAip = Money.sum(household.respAip().values());
            if (totalEap.plus(totalAip).isGreaterThan(totalRespWithdrawals.plus(Money.CENT))) {
                broken.add("%s %s: RESP EAP+AIP %s exceeds RESP withdrawals %s"
                        .formatted(plan.name(), year.year(), totalEap.plus(totalAip), totalRespWithdrawals));
            }

            for (var taxEntry : household.taxes().entrySet()) {
                var personId = taxEntry.getKey();
                if (!respCountByOwner.containsKey(personId)) {
                    continue;
                }
                var tax = taxEntry.getValue().nominal();
                Money aip = household.respAip().getOrDefault(personId, Money.ZERO);
                Money rolledOver = rolledByOwner.getOrDefault(personId, Money.ZERO);
                Money actualPartX5 = tax.respAipAdditionalTax() == null ? Money.ZERO : tax.respAipAdditionalTax();
                if (rolledOver.isGreaterThan(aip)) {
                    broken.add("%s %s %s: AIP_ROLLOVER %s exceeds AIP %s"
                            .formatted(plan.name(), year.year(), personId, rolledOver, aip));
                }
                if (aip.isZero()) {
                    if (!actualPartX5.isZero()) {
                        broken.add("%s %s %s: Part X.5 tax %s with zero AIP"
                                .formatted(plan.name(), year.year(), personId, actualPartX5));
                    }
                    continue;
                }
                tally.checked++;
                Money priorUsed = priorReductionsUsed.getOrDefault(personId, Money.ZERO);
                Money lifetimeRemaining =
                        respRules.aipRrspRolloverLifetimeMax().minus(priorUsed).atLeastZero();
                Money deductedRollover = rolledOver.min(tax.rrspDeduction());
                Money reduction = aip.min(deductedRollover).min(lifetimeRemaining);
                Money expectedPartX5 = aip.minus(reduction)
                        .atLeastZero()
                        .times(respRules.aipAdditionalTaxRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                int plans = respCountByOwner.getOrDefault(personId, 1);
                Money tolerance = Money.CENT.times(plans);
                if (actualPartX5.minus(expectedPartX5).abs().isGreaterThan(tolerance)) {
                    broken.add("%s %s %s: Part X.5 tax %s, expected %s (AIP %s, rolled %s, RRSP deducted %s)"
                            .formatted(
                                    plan.name(),
                                    year.year(),
                                    personId,
                                    actualPartX5,
                                    expectedPartX5,
                                    aip,
                                    rolledOver,
                                    tax.rrspDeduction()));
                }
                priorReductionsUsed.put(personId, priorUsed.plus(reduction));
            }
        }

        for (var asked : run.of().recorded(RespAsked.class)) {
            var req = asked.request();
            var resp = asked.response();
            if (req.getGrantAccountBalance().isNegative()
                    || req.getClbAccountBalance().isNegative()
                    || req.getAccumulatedIncomeBalance().isNegative()
                    || req.getPriorAipRrspReductionsUsed().isNegative()) {
                broken.add("%s %s: negative RESP pool balance in RespRequest".formatted(plan.name(), req.getYear()));
            }
            var eap = resp.eapApportionment();
            Money parts = eap.clbPortion()
                    .plus(eap.cesgPortion())
                    .plus(eap.provincialGrantPortion())
                    .plus(eap.incomePortion());
            if (!parts.equals(eap.totalEap())) {
                broken.add("%s %s: RESP EAP portions %s != totalEap %s"
                        .formatted(plan.name(), req.getYear(), parts, eap.totalEap()));
            }
        }
    }

    /**
     * Real-property ACB and depreciable-class UCC continuity across recorded {@link RealPropertyCalculator} calls:
     * non-negative ACB/UCC, CCA within maximum, UCC closing-to-opening roll-forward across consecutive rental years,
     * and ACB stability unless reset by an unelected change of use or a death disposition.
     */
    private void eachRealPropertysAcbAndUccAreContinuous(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var recorded = run.of().recorded(RealPropertyAsked.class);
        if (recorded.isEmpty()) {
            return;
        }
        var deathYears = new HashSet<Year>();
        plan.projectionRequest()
                .getTaxpayers()
                .forEach(p ->
                        run.of().calendar().events().findDeath(p.getId()).ifPresent(d -> deathYears.add(Year.from(d))));

        final class PropertyStep {
            final Year year;
            Money totalAcb = Money.ZERO;
            boolean hadDisposition;
            boolean unelectedCou;

            @Nullable
            Money newAcb;

            PropertyStep(Year year) {
                this.year = year;
            }
        }

        final class ClassStep {
            final Year year;
            Money openingUcc = Money.ZERO;
            Money closingUcc = Money.ZERO;
            boolean hadDispositionOrCou;

            ClassStep(Year year) {
                this.year = year;
            }
        }

        var stepsByProperty = new LinkedHashMap<String, List<PropertyStep>>();
        var stepsByClass = new LinkedHashMap<String, List<ClassStep>>();
        for (var asked : recorded) {
            var req = asked.request();
            var resp = asked.response();
            boolean isCorp = req.getOwner().getType() == RealPropertyCalculator.OwnerType.CORPORATION;
            boolean requestHadDispositionOrCou = !resp.changeOfUseResults().isEmpty()
                    || req.getProperties().stream()
                            .anyMatch(p -> p.findDisposition().isPresent());
            for (var cls : resp.classes()) {
                tally.checked++;
                if (cls.openingUndepreciatedCapitalCost().isNegative()
                        || cls.closingUndepreciatedCapitalCost().isNegative()
                        || cls.capitalCostAllowanceClaimed().isNegative()
                        || cls.capitalCostAllowanceClaimed().isGreaterThan(cls.maximumCapitalCostAllowance())) {
                    broken.add("%s %s %s: invalid UCC/CCA (open %s, cca %s, max %s, close %s)"
                            .formatted(
                                    plan.name(),
                                    req.getYear(),
                                    cls.classId(),
                                    cls.openingUndepreciatedCapitalCost(),
                                    cls.capitalCostAllowanceClaimed(),
                                    cls.maximumCapitalCostAllowance(),
                                    cls.closingUndepreciatedCapitalCost()));
                }
                String classKey = (isCorp ? "CORP:" : "IND:") + cls.classId();
                var classList = stepsByClass.computeIfAbsent(classKey, _ -> new ArrayList<>());
                ClassStep classStep;
                if (!isCorp && !classList.isEmpty() && classList.getLast().year.equals(req.getYear())) {
                    classStep = classList.getLast();
                } else {
                    classStep = new ClassStep(req.getYear());
                    classList.add(classStep);
                }
                classStep.openingUcc = classStep.openingUcc.plus(cls.openingUndepreciatedCapitalCost());
                classStep.closingUcc = classStep.closingUcc.plus(cls.closingUndepreciatedCapitalCost());
                classStep.hadDispositionOrCou |= requestHadDispositionOrCou;
            }
            for (var prop : req.getProperties()) {
                var list = stepsByProperty.computeIfAbsent(prop.getId(), _ -> new ArrayList<>());
                PropertyStep step;
                if (!isCorp && !list.isEmpty() && list.getLast().year.equals(req.getYear())) {
                    step = list.getLast();
                } else {
                    step = new PropertyStep(req.getYear());
                    list.add(step);
                }
                step.totalAcb = step.totalAcb.plus(prop.getAdjustedCostBase());
                if (prop.findDisposition().isPresent()) {
                    step.hadDisposition = true;
                }
                for (var cou : resp.changeOfUseResults()) {
                    if (cou.propertyId().equals(prop.getId()) && !cou.elected()) {
                        step.unelectedCou = true;
                        if (cou.newAdjustedCostBase() != null) {
                            step.newAcb = step.newAcb == null
                                    ? cou.newAdjustedCostBase()
                                    : step.newAcb.plus(cou.newAdjustedCostBase());
                        }
                    }
                }
            }
        }

        for (var entry : stepsByClass.entrySet()) {
            String classKey = entry.getKey();
            ClassStep prev = null;
            for (var step : entry.getValue()) {
                if (prev != null && !prev.hadDispositionOrCou) {
                    Year prevYear = prev.year;
                    boolean deathBetween =
                            deathYears.stream().anyMatch(d -> !d.isBefore(prevYear) && !d.isAfter(step.year));
                    if (!deathBetween) {
                        check(
                                broken,
                                "%s %s %s: opening UCC".formatted(plan.name(), step.year, classKey),
                                step.openingUcc.amount(),
                                prev.closingUcc.amount());
                    }
                }
                prev = step;
            }
        }

        for (var entry : stepsByProperty.entrySet()) {
            String propertyId = entry.getKey();
            PropertyStep prev = null;
            for (var step : entry.getValue()) {
                tally.checked++;
                if (step.totalAcb.isNegative()) {
                    broken.add(
                            "%s %s %s: negative ACB %s".formatted(plan.name(), step.year, propertyId, step.totalAcb));
                }
                if (prev != null && !prev.hadDisposition) {
                    Year prevYear = prev.year;
                    boolean deathBetween =
                            deathYears.stream().anyMatch(d -> !d.isBefore(prevYear) && !d.isAfter(step.year));
                    if (prev.unelectedCou && prev.newAcb != null) {
                        check(
                                broken,
                                "%s %s %s: ACB after unelected change of use"
                                        .formatted(plan.name(), step.year, propertyId),
                                step.totalAcb.amount(),
                                prev.newAcb.amount());
                    } else if (!prev.unelectedCou && !deathBetween) {
                        check(
                                broken,
                                "%s %s %s: ACB continuity".formatted(plan.name(), step.year, propertyId),
                                step.totalAcb.amount(),
                                prev.totalAcb.amount());
                    }
                }
                prev = step;
            }
        }
    }

    /**
     * ITA s. 54 "principal residence" (c)(ii)(B): at most one property may be designated per family unit for any
     * calendar year after 1981, and no disposition may designate a year already in {@code familyUnitYearsDesignated}.
     */
    private void eachFamilyUnitDesignatesAtMostOnePropertyPerYear(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var propertyOwners = new HashMap<String, List<String>>();
        for (var prop : plan.request().path("properties")) {
            var owners = new ArrayList<String>();
            for (var owner : prop.path("owners")) {
                var pid = owner.path("personId").asString("");
                if (!pid.isEmpty()) {
                    owners.add(pid);
                }
            }
            Collections.sort(owners);
            var id = prop.path("id").asString("");
            if (!id.isEmpty()) {
                propertyOwners.put(id, owners);
            }
        }
        var separationYear = Optional.<Integer>empty();
        var sepText = plan.request().path("separation").path("date").asString("");
        if (!sepText.isEmpty()) {
            separationYear = Optional.of(LocalDate.parse(sepText).getYear());
        }
        var designatedByUnitAndYear = new HashMap<String, String>();
        for (var asked : run.of().recorded(RealPropertyAsked.class)) {
            var req = asked.request();
            if (req.getOwner().getType() != RealPropertyCalculator.OwnerType.INDIVIDUAL) {
                continue;
            }
            for (var disp : asked.response().dispositions()) {
                var pre = disp.principalResidenceExemption();
                if (pre == null) {
                    continue;
                }
                tally.checked++;
                var owners = propertyOwners.getOrDefault(disp.propertyId(), List.of());
                for (int y : pre.yearsDesignated()) {
                    if (y <= 1981) {
                        continue;
                    }
                    if (req.getFamilyUnitYearsDesignated().contains(y)) {
                        broken.add("%s %s %s: designated year %d already spent by family unit"
                                .formatted(plan.name(), req.getYear(), disp.propertyId(), y));
                    }
                    String unit = (separationYear.isPresent() && y >= separationYear.get() && !owners.isEmpty())
                            ? String.join(",", owners)
                            : "HOUSEHOLD";
                    String key = unit + ":" + y;
                    var existing = designatedByUnitAndYear.putIfAbsent(key, disp.propertyId());
                    if (existing != null && !existing.equals(disp.propertyId())) {
                        broken.add("%s %s: year %d designated to both %s and %s in unit %s"
                                .formatted(plan.name(), req.getYear(), y, existing, disp.propertyId(), unit));
                    }
                }
            }
        }
        for (var asked : run.of().recorded(PropertyAtDeathAsked.class)) {
            var req = asked.request();
            for (var prop : req.getProperties()) {
                var designated = prop.findDesignatedYears();
                if (designated.isEmpty() || designated.get().isEmpty()) {
                    continue;
                }
                tally.checked++;
                var owners = propertyOwners.getOrDefault(prop.getId(), List.of());
                for (Year yr : designated.get()) {
                    int y = yr.getValue();
                    if (y <= 1981) {
                        continue;
                    }
                    String unit = (separationYear.isPresent() && y >= separationYear.get() && !owners.isEmpty())
                            ? String.join(",", owners)
                            : "HOUSEHOLD";
                    String key = unit + ":" + y;
                    var existing = designatedByUnitAndYear.putIfAbsent(key, prop.getId());
                    if (existing != null && !existing.equals(prop.getId())) {
                        broken.add("%s %s: year %d designated to both %s and %s in unit %s"
                                .formatted(plan.name(), req.getDateOfDeath(), y, existing, prop.getId(), unit));
                    }
                }
            }
        }
    }

    /**
     * ITA s. 45(2) and s. 54 "principal residence" (d): after a s. 45(2) change-of-use election, at most 4
     * non-inhabited rental years may be designated (none beyond {@code firstNonInhabitedYear + 3} while still rented);
     * after an unelected change of use to rental (without returning to personal use), no PRE years may be designated.
     */
    private void eachPreDesignationRespectsSection45Sub2RentalBounds(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var s45Sub2ElectedOn = new HashMap<String, LocalDate>();
        var rentedUntil = new HashMap<String, LocalDate>();
        var convertedWithoutElection = new HashSet<String>();
        var chronological = run.of().recorded(RealPropertyAsked.class).stream()
                .filter(a -> a.request().getOwner().getType() == RealPropertyCalculator.OwnerType.INDIVIDUAL)
                .sorted(Comparator.comparing(a -> a.request().getYear()))
                .toList();

        for (var asked : chronological) {
            var req = asked.request();
            var couDates = new HashMap<String, LocalDate>();
            var dispKinds = new HashMap<String, RealPropertyCalculator.DispositionKind>();
            for (var prop : req.getProperties()) {
                prop.findChangeOfUse().ifPresent(cou -> couDates.put(prop.getId(), cou.getDate()));
                prop.findDisposition().ifPresent(d -> dispKinds.put(prop.getId(), d.getKind()));
            }
            // Check dispositions before applying same-year change-of-use transitions: an unelected personal-to-rental
            // change of use emits a deemed disposition in the same response that lawfully claims PRE for prior years.
            for (var disp : asked.response().dispositions()) {
                var pre = disp.principalResidenceExemption();
                if (pre == null || dispKinds.get(disp.propertyId()) == RealPropertyCalculator.DispositionKind.DEATH) {
                    continue;
                }
                tally.checked++;
                if (convertedWithoutElection.contains(disp.propertyId())
                        && !pre.yearsDesignated().isEmpty()) {
                    broken.add("%s %s %s: PRE designated %s after unelected rental conversion"
                            .formatted(plan.name(), req.getYear(), disp.propertyId(), pre.yearsDesignated()));
                }
                LocalDate electedOn = s45Sub2ElectedOn.get(disp.propertyId());
                if (electedOn != null) {
                    int firstNonInhabitedYear =
                            electedOn.getDayOfYear() == 1 ? electedOn.getYear() : electedOn.getYear() + 1;
                    LocalDate until = rentedUntil.get(disp.propertyId());
                    int rentalYearsDesignated = 0;
                    for (int y : pre.yearsDesignated()) {
                        boolean inRentalWindow = y >= firstNonInhabitedYear && (until == null || y < until.getYear());
                        if (inRentalWindow) {
                            rentalYearsDesignated++;
                            if (y >= firstNonInhabitedYear + 4) {
                                broken.add("%s %s %s: PRE designated rental year %d beyond s. 45(2) 4-year cap from %d"
                                        .formatted(
                                                plan.name(),
                                                req.getYear(),
                                                disp.propertyId(),
                                                y,
                                                firstNonInhabitedYear));
                            }
                        }
                    }
                    if (rentalYearsDesignated > 4) {
                        broken.add("%s %s %s: PRE designated %d rental years under s. 45(2) (max 4)"
                                .formatted(plan.name(), req.getYear(), disp.propertyId(), rentalYearsDesignated));
                    }
                }
            }
            for (var cou : asked.response().changeOfUseResults()) {
                LocalDate date = couDates.get(cou.propertyId());
                if (cou.toIncome()) {
                    rentedUntil.remove(cou.propertyId());
                    if (cou.elected() && date != null) {
                        s45Sub2ElectedOn.put(cou.propertyId(), date);
                        convertedWithoutElection.remove(cou.propertyId());
                    } else if (!cou.elected()) {
                        s45Sub2ElectedOn.remove(cou.propertyId());
                        convertedWithoutElection.add(cou.propertyId());
                    }
                } else {
                    if (date != null) {
                        rentedUntil.put(cou.propertyId(), date);
                    }
                    convertedWithoutElection.remove(cou.propertyId());
                }
            }
        }
        for (var asked : run.of().recorded(PropertyAtDeathAsked.class)) {
            var req = asked.request();
            for (var prop : req.getProperties()) {
                var designated = prop.findDesignatedYears();
                if (designated.isEmpty()) {
                    continue;
                }
                tally.checked++;
                if (convertedWithoutElection.contains(prop.getId())
                        && !designated.get().isEmpty()) {
                    broken.add("%s %s %s: PRE designated %s at death after unelected rental conversion"
                            .formatted(plan.name(), req.getDateOfDeath(), prop.getId(), designated.get()));
                }
                LocalDate electedOn = s45Sub2ElectedOn.get(prop.getId());
                if (electedOn != null) {
                    int firstNonInhabitedYear =
                            electedOn.getDayOfYear() == 1 ? electedOn.getYear() : electedOn.getYear() + 1;
                    LocalDate until = rentedUntil.get(prop.getId());
                    int rentalYearsDesignated = 0;
                    for (Year yr : designated.get()) {
                        int y = yr.getValue();
                        boolean inRentalWindow = y >= firstNonInhabitedYear && (until == null || y < until.getYear());
                        if (inRentalWindow) {
                            rentalYearsDesignated++;
                            if (y >= firstNonInhabitedYear + 4) {
                                broken.add(
                                        "%s %s %s: PRE designated rental year %d at death beyond s. 45(2) 4-year cap from %d"
                                                .formatted(
                                                        plan.name(),
                                                        req.getDateOfDeath(),
                                                        prop.getId(),
                                                        y,
                                                        firstNonInhabitedYear));
                            }
                        }
                    }
                    if (rentalYearsDesignated > 4) {
                        broken.add("%s %s %s: PRE designated %d rental years at death under s. 45(2) (max 4)"
                                .formatted(plan.name(), req.getDateOfDeath(), prop.getId(), rentalYearsDesignated));
                    }
                }
            }
        }
    }

    /** Each dependant tax return reported on household.dependantTaxes matches federal + provincial + OAS recovery. */
    private void eachDependantTaxIsConsistent(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        for (var year : plan.response().path("years")) {
            for (var entry : year.path("household").path("dependantTaxes").properties()) {
                var tax = entry.getValue().path("nominal");
                tally.checked++;
                check(
                        broken,
                        "%s %s %s: dependant totalTax".formatted(plan.name(), yearOf(year), entry.getKey()),
                        amount(tax, "totalTax"),
                        amount(tax, "federalTax")
                                .add(amount(tax, "selfEmployedCppPayable"))
                                .add(amount(tax.path("provincial"), "total"))
                                .add(amount(tax, "oasRecovery")));
            }
        }
    }

    /**
     * Each year's net worth and each milestone's add up (combined is the household's and the corporations', total adds
     * the property); the end of the plan's is the last year's, and its after-tax estate is the total with the
     * corporations at what the last estates' shares leave after their tax, less those estates' probate and the tax on
     * the real estate's gain at the death, with the CPP death benefit an estate keeps less its own T3's tax (one
     * leaving the household has its own afterTaxEstate; a T3 with the wind-up's dividends on it is the whole one, its
     * shares' part already in taxOnShares), and with the family's shares, what goes to the heirs.
     */
    private void theEstateIsTheLastYearsNetWorthAfterTheDeath(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        var years = plan.response().path("years");
        var last = years.get(years.size() - 1);
        for (var year : years) {
            addsUp(
                    broken,
                    "%s %s net worth".formatted(plan.name(), yearOf(year)),
                    year.path("nominal").path("netWorth"));
        }
        for (var milestone : plan.response().path("summary").path("milestones")) {
            var worth = milestone.path("nominal");
            var where = "%s %s".formatted(plan.name(), milestone.path("type").asString());
            addsUp(broken, where, worth);
            if (!milestone.path("type").asString().equals("END_OF_PLAN")) {
                continue;
            }
            tally.checked++;
            var lastWorth = last.path("nominal").path("netWorth");
            for (var field : List.of("household", "corporations", "estates", "property", "combined", "total")) {
                check(
                        broken,
                        where + " " + field + ", the last year's",
                        amount(worth, field),
                        amount(lastWorth, field));
            }
            BigDecimal estate = amount(worth, "total")
                    .subtract(amount(worth, "corporations"))
                    .subtract(amount(worth, "estates"))
                    .subtract(amount(last.path("nominal"), "realEstateFinalReturnTax"));
            for (var e : plan.response().path("summary").path("estates")) {
                var atDeath = e.path("nominal");
                if (atDeath.path("date").asString().startsWith(yearOf(last))) {
                    estate = estate.add(amount(atDeath, "shares"))
                            .subtract(amount(atDeath, "taxOnShares"))
                            .subtract(amount(atDeath.path("probate"), "tax"))
                            .subtract(amount(atDeath, "charitableGiftsByWill"));
                    if (!atDeath.has("afterTaxEstate")) {
                        var estateReturn = atDeath.path("estateReturn");
                        estate = estate.add(amount(atDeath, "cppDeathBenefit"))
                                .subtract(amount(estateReturn, "incomeAllocations"))
                                .subtract(amount(estateReturn, "totalTax"));
                        // Where the wind-up's dividends are on the benefit's return, that T3 is the whole one
                        // (sharesEstateTax its part, already in taxOnShares): taken off once.
                        if (amount(estateReturn, "actualDividends").signum() > 0) {
                            estate = estate.add(amount(atDeath, "sharesEstateTax"));
                        }
                    }
                }
            }
            check(broken, where + " after-tax estate", amount(worth, "afterTaxEstate"), estate);
            check(
                    broken,
                    where + " to heirs",
                    amount(worth, "toHeirs"),
                    amount(worth, "afterTaxEstate").add(amount(worth, "familyShares")));
        }
    }

    private static void addsUp(List<String> broken, String where, JsonNode worth) {
        check(
                broken,
                where + ": combined",
                amount(worth, "combined"),
                amount(worth, "household").add(amount(worth, "corporations")).add(amount(worth, "estates")));
        check(
                broken,
                where + ": total",
                amount(worth, "total"),
                amount(worth, "combined").add(amount(worth, "property")));
    }

    private static BigDecimal taxBooked(JsonNode nominal) {
        return amount(nominal, "personalTax")
                .add(amount(nominal, "sharesFinalReturnTax"))
                .add(amount(nominal, "realEstateFinalReturnTax"))
                .add(amount(nominal, "reassessedTax"));
    }

    /**
     * A class's dividend to a dependant paid in two years is booked in the household trace each year, taxed on the
     * dependant's return under TOSI, and warned once with TOSI in the first year:
     * projections/corporations/corporate-attribution-child-dividend, its single dividend on Kid's preferred shares made
     * yearly to 2027, holds eachCorporationsDividends' identity.
     */
    void aDependantsDividendsOverTwoYearsAreBookedOverThePlan(PlanCase plan) {
        var request = (ObjectNode) plan.raw().deepCopy();
        ((ObjectNode) request.path("people").path(1)).put("birthDate", "2010-07-01");
        var dividend = (ObjectNode)
                request.path("corporations").path(0).path("dividends").path(0);
        dividend.put("frequency", "YEARLY");
        dividend.putObject("ends").put("_type", "DATE").put("date", "2027-12-31");
        var projectionRequest = Json.mapper().treeToValue(request, ProjectionRequest.class);
        JsonNode response = Json.mapper().valueToTree(engine.project(projectionRequest, true));
        var declared = new TreeMap<String, BigDecimal>();
        for (var year : response.path("years")) {
            for (var flow : year.path("trace").path("corporations").path("holdco")) {
                if ("Dividend".equals(flow.path("_type").asString())
                        && "kid".equals(flow.path("holderId").asString(""))) {
                    declared.merge(yearOf(year), amount(flow, "amount"), BigDecimal::add);
                }
            }
            assertThat(year.path("household").path("dependantTaxes").has("kid")).isTrue();
        }
        assertThat(declared).as("Kid's part each year").containsOnlyKeys("2026", "2027");
        var tosiWarnings = StreamSupport.stream(response.path("warnings").spliterator(), false)
                .map(w -> w.path("nominal"))
                .filter(w -> "TOSI".equals(w.path("code").asString())
                        && "kid".equals(w.path("about").path(0).asString()))
                .toList();
        assertThat(tosiWarnings).as("one TOSI warning in the first year").hasSize(1);
        assertThat(tosiWarnings.getFirst().path("year").asString()).isEqualTo("2026");
        var broken = new ArrayList<String>();
        assertThat(dividendsBooked("two years", response, Set.of("p1", "kid"), broken))
                .isPositive();
        assertThat(broken).isEmpty();
    }

    /**
     * A salary and a scheduled dividend from one corporation: its T4 names only the salary, and holds eachT4's
     * identity (projections/corporations/corporations-opco-holdco, its OpCo salary paid by HoldCo, which pays the
     * dividend too).
     */
    void aT4NamesOnlyItsEmployersSalaries(PlanCase plan) {
        var request = (ObjectNode) plan.raw().deepCopy();
        for (var income : request.path("incomes")) {
            if ("SALARY".equals(income.path("_type").asString())) {
                ((ObjectNode) income).put("payerId", "holdco");
            }
        }
        var projectionRequest = Json.mapper().treeToValue(request, ProjectionRequest.class);
        JsonNode response = Json.mapper().valueToTree(engine.project(projectionRequest, true));
        var named = new TreeSet<String>();
        for (var year : response.path("years")) {
            for (var slip : year.path("trace").path("t4Slips")) {
                assertThat(slip.path("payerId").asString()).isEqualTo("holdco");
                slip.path("incomeIds").forEach(id -> named.add(id.asString()));
            }
        }
        assertThat(named).containsExactly("salary");
        var broken = new ArrayList<String>();
        assertThat(t4sBooked("salary and dividend", response, broken)).isPositive();
        assertThat(broken).isEmpty();
    }

    /**
     * The real side is the nominal deflated (each response record's deflate), so the identities the other checks test
     * hold on it as they do on the nominal, which they test: each year's every amount of money on a real side is its
     * nominal's divided by the year's inflation factor, at the cent; a real total is its parts deflated, each at the
     * cent, added, so it may be a few cents from its own nominal deflated (DEFLATED_PARTS), and a rate worked from real
     * amounts a few millionths from the nominal's. Whatever else isn't money (a count, a flag) is the same.
     */
    private void theRealSideIsTheNominalDeflated(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var projection = run.projection();
        JsonNode exact = EXACT.valueToTree(projection);
        for (int i = 0; i < projection.years().size(); i++) {
            var year = exact.path("years").get(i);
            var factor = projection.years().get(i).inflationFactor();
            checked += realSides(broken, plan.name() + " " + yearOf(year), year, factor);
        }
        tally.checked += checked;
    }

    /** Each real side under this node against its nominal side. */
    private static int realSides(List<String> broken, String where, JsonNode node, Factor factor) {
        int checked = 0;
        if (node.isObject() && node.has("nominal") && node.has("real")) {
            checked += deflated(broken, where, node.path("nominal"), node.path("real"), factor);
        }
        if (node.isArray()) {
            int i = 0;
            for (var child : node) {
                checked += realSides(broken, where + "[" + i++ + "]", child, factor);
            }
        } else {
            for (var child : node.properties()) {
                if (!child.getKey().equals("nominal") && !child.getKey().equals("real")) {
                    checked += realSides(broken, where + "." + child.getKey(), child.getValue(), factor);
                }
            }
        }
        return checked;
    }

    /** The real side, field by field, against the nominal: money deflated, all else the same. */
    private static int deflated(List<String> broken, String where, JsonNode nominal, JsonNode real, Factor factor) {
        if (nominal.isString() && nominal.asString().startsWith(MONEY)) {
            var expected = Money.of(new BigDecimal(nominal.asString().substring(MONEY.length())))
                    .deflate(factor);
            var actual = real.isString() && real.asString().startsWith(MONEY)
                    ? Money.of(new BigDecimal(real.asString().substring(MONEY.length())))
                    : null;
            if (actual == null || actual.minus(expected).abs().isGreaterThan(DEFLATED_PARTS)) {
                broken.add("%s: real %s, the nominal deflated %s".formatted(where, real, expected));
            }
            return 1;
        }
        if (!nominal.isContainer()) {
            boolean rate = nominal.isNumber()
                    && real.isNumber()
                    && !nominal.isIntegralNumber()
                    && nominal.decimalValue()
                                    .subtract(real.decimalValue())
                                    .abs()
                                    .compareTo(RATE_FROM_PARTS)
                            <= 0;
            if (!nominal.equals(real) && !rate) {
                broken.add("%s: real %s, nominal %s".formatted(where, real, nominal));
            }
            return 0;
        }
        if (nominal.size() != real.size()) {
            broken.add("%s: real has %s entries, nominal %s".formatted(where, real.size(), nominal.size()));
        }
        int checked = 0;
        if (nominal.isArray()) {
            for (int i = 0; i < Math.min(nominal.size(), real.size()); i++) {
                checked += deflated(broken, where + "[" + i + "]", nominal.get(i), real.get(i), factor);
            }
        } else {
            for (var child : nominal.properties()) {
                checked += deflated(
                        broken, where + "." + child.getKey(), child.getValue(), real.path(child.getKey()), factor);
            }
        }
        return checked;
    }

    /**
     * Each corporation's balances carried from its return (its next opening: the GRIP, the RDTOH, the losses) at their
     * schedule's precision, the dollar. Nominal only: the real side is the nominal deflated for reading.
     */
    private void eachNextOpeningIsAtItsSchedulesPrecision(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var projection = run.projection();
        for (var year : projection.years()) {
            for (var corporation : year.corporations().entrySet()) {
                for (var row : corporateRows(corporation.getValue().nominal())) {
                    checked++;
                    for (var off : FormPrecision.offPrecision(row.tax().nextOpening())) {
                        broken.add("%s %s %s next opening: %s"
                                .formatted(plan.name(), year.year(), corporation.getKey(), off));
                    }
                }
            }
        }
        tally.checked += checked;
    }

    private static final String MONEY = "money:";

    /** Money as the projection holds it, written as tagged text, so only amounts of money are read as such. */
    private static final JsonMapper EXACT =
            Json.mapper().rebuild().addMixIn(Money.class, ExactMoney.class).build();

    @JsonSerialize(using = ExactMoneySerializer.class)
    private abstract static class ExactMoney {}

    private static final class ExactMoneySerializer extends StdSerializer<Money> {
        ExactMoneySerializer() {
            super(Money.class);
        }

        @Override
        public void serialize(Money value, JsonGenerator generator, SerializationContext c) {
            generator.writeString(MONEY + value.amount().toPlainString());
        }
    }

    /**
     * A corporation's pools: each one's additions are its parts (an RDTOH's less what the losses took off its Part IV
     * tax, s. 129(4.2), and with the subsidiaries' net RDTOH wound up into it, T2 lines 525 and 540; the CDA's with
     * Schedule 89 Part 2A's, lines 084, 086 and 088, each of the gains and life insurance parts in the account only
     * above nil with its opening's, which the year's request as filed gives); the dividend refund is what comes off the
     * RDTOH (s. 129(1)); the CDA pays the capital dividends (s. 83(2)), all of them but what passed it, which pays Part
     * III tax, and the capital dividends that became payable by the subsidiaries wound up into it (Part 2A, line 094).
     */
    private void eachCorporatePoolAddsItsPartsAndPaysItsDividends(Run run, Tally tally) {
        var parts = Map.of(
                "grip",
                List.of("afterTaxIncome", "eligibleDividendsReceived"),
                "eligibleRdtoh",
                List.of("partI", "portfolioDividends", "connectedDividends"),
                "nonEligibleRdtoh",
                List.of("partI", "portfolioDividends", "connectedDividends"),
                "cda",
                List.of("capitalGains", "capitalDividendsReceived", "lifeInsurance"));
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        Map<Year, List<CorporateTaxRequest>> filed = null;
        for (var year : plan.response().path("years")) {
            for (var corporation : corporateRows(year)) {
                var c = corporation.getValue();
                var tax = c.path("tax");
                if (tax.isMissingNode()) {
                    continue;
                }
                checked++;
                var where = "%s %s %s".formatted(plan.name(), yearOf(year), corporation.getKey());
                var woundUp = tax.path("schedule89").path("woundUpSubsidiaries");
                for (var pool : parts.entrySet()) {
                    BigDecimal added = BigDecimal.ZERO;
                    var additions = tax.path("additions").path(pool.getKey());
                    for (var part : pool.getValue()) {
                        added = added.add(amount(additions, part));
                    }
                    added = added.subtract(amount(additions, "lossReduction")).add(amount(additions, "transferred"));
                    if (pool.getKey().equals("cda") && !woundUp.isEmpty()) {
                        // Part 2A's gains and life insurance join its own, each part in the account only above
                        // nil together with the opening's (not in the response: the year's request as filed).
                        if (filed == null) {
                            filed = run.filed();
                        }
                        var rowEnd = LocalDate.parse(c.path("taxYearEnd").asString());
                        var opening = getRequired(filed, Year.parse(yearOf(year))).stream()
                                .flatMap(req -> req.getCorporations().stream())
                                .filter(r -> r.getId().equals(CorporationId.of(corporation.getKey()))
                                        && r.findTaxYearEnd().equals(Optional.of(rowEnd)))
                                .findFirst()
                                .orElseThrow()
                                .getOpening()
                                .getNotionalAtStart();
                        BigDecimal gainsBefore =
                                opening.cdaNetGains().atLeastZero().amount();
                        BigDecimal insuranceBefore =
                                opening.cdaLifeInsurance().atLeastZero().amount();
                        BigDecimal gains = gainsBefore.add(amount(additions, "capitalGains"));
                        BigDecimal insurance = insuranceBefore.add(amount(additions, "lifeInsurance"));
                        for (var subsidiary : woundUp) {
                            gains = gains.add(amount(subsidiary, "capitalGains"));
                            insurance = insurance.add(amount(subsidiary, "lifeInsurance"));
                            added = added.add(amount(subsidiary, "capitalDividendsReceived"));
                        }
                        added = added.add(gains.max(BigDecimal.ZERO)
                                        .subtract(gainsBefore)
                                        .subtract(amount(additions, "capitalGains")))
                                .add(insurance
                                        .max(BigDecimal.ZERO)
                                        .subtract(insuranceBefore)
                                        .subtract(amount(additions, "lifeInsurance")));
                    }
                    check(
                            broken,
                            where + " " + pool.getKey() + ": additions",
                            amount(tax.path(pool.getKey()), "additions"),
                            added);
                }
                check(
                        broken,
                        where + ": dividend refund",
                        amount(tax.path("dividendRefund"), "total"),
                        amount(tax.path("eligibleRdtoh"), "reductions")
                                .add(amount(tax.path("nonEligibleRdtoh"), "reductions")));
                BigDecimal capital = amount(c.path("dividendsPaid").path("toPeople"), "capital")
                        .add(amount(c.path("dividendsPaid").path("toCorporations"), "capital"));
                // What's past the CDA isn't taken off it, and pays Part III tax, 3/5 of it (s. 184(2)), to the
                // cent.
                BigDecimal fromCda = amount(tax.path("cda"), "reductions");
                for (var subsidiary : woundUp) {
                    fromCda = fromCda.subtract(amount(subsidiary, "capitalDividendsPayable"));
                }
                BigDecimal partIII = capital.subtract(fromCda).multiply(new BigDecimal("0.6"));
                if (fromCda.subtract(capital).signum() > 0
                        || partIII.subtract(amount(tax, "partIIITax")).signum() != 0) {
                    broken.add("%s: capital dividends %s, CDA reduced by %s, Part III tax %s"
                            .formatted(where, capital, fromCda, amount(tax, "partIIITax")));
                }
            }
        }
        tally.checked += checked;
    }

    /**
     * A will's gifts are deducted once (s. 118.1(1) "total charitable gifts", "to the extent it is not otherwise
     * included"): what the final return and the year before deduct of the estate's gifts their requests bring them
     * (estateGifts less what the calculator carries forward of them, each year's request the projection makes) and
     * what the estate's T3 claims add up to no more than the will gives.
     */
    private void aGiftByWillIsDeductedOnce(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var estates = new ArrayList<JsonNode>();
        for (var estate : plan.response().path("summary").path("estates")) {
            if (amount(estate.path("nominal"), "charitableGiftsByWill").signum() > 0) {
                estates.add(estate.path("nominal"));
            }
        }
        if (estates.isEmpty()) {
            return;
        }
        var ofEachYear = run.ofEachYear();
        for (var estate : estates) {
            var id = estate.path("personId").asString();
            var death = Year.parse(estate.path("date").asString().substring(0, 4));
            Money deducted = estateGiftsDeducted(ofEachYear.get(death), id)
                    .plus(estateGiftsDeducted(ofEachYear.get(death.minusYears(1)), id))
                    .plus(money(estate.path("estateReturn"), "donationsClaimed"));
            Money given = money(estate, "charitableGiftsByWill");
            checked++;
            if (deducted.isGreaterThan(given)) {
                broken.add("%s %s %s: the will gives %s, its returns and T3 deduct %s"
                        .formatted(plan.name(), death, id, given, deducted));
            }
        }
        tally.checked += checked;
    }

    /** What the year's return of {@code id} deducts of the estate's gifts its request brings it: none without one. */
    private Money estateGiftsDeducted(ProjectionEngine.@Nullable CalculatorRequests year, String id) {
        var request = year == null ? null : year.personalTax();
        if (request == null) {
            return Money.ZERO;
        }
        var person = request.getPeople().stream()
                .filter(p -> p.getId().value().equals(id))
                .findFirst();
        if (person.isEmpty() || !person.get().getEstateGifts().isPositive()) {
            return Money.ZERO;
        }
        Money left = calculator
                .calculate(request)
                .carriedForward()
                .estateGifts()
                .getOrDefault(person.get().getId(), Money.ZERO);
        return person.get().getEstateGifts().minus(left);
    }

    /**
     * Each person's return each year is the personal tax calculator's on what the response reports for it: every amount
     * and flag the return and the calculator both write, to the cent. What the response doesn't report is from the
     * request the projection makes for the year (calculatorRequests). A separate return of rights or things isn't the
     * calculator's, so its tax isn't compared.
     */
    private void eachReturnIsTheCalculators(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var births = new HashMap<String, Integer>();
        for (var person : plan.request().path("people")) {
            births.put(
                    person.path("id").asString(),
                    LocalDate.parse(person.path("birthDate").asString()).getYear());
        }
        var ofEachYear = run.ofEachYear();
        JsonNode lastYear = null;
        for (var year : plan.response().path("years")) {
            var taxes = year.path("household").path("taxes");
            var before = lastYear;
            lastYear = year;
            if (taxes.isEmpty()) {
                continue;
            }
            var y = Year.parse(yearOf(year));
            var made = getRequired(ofEachYear, y).personalTax();
            if (made == null) {
                broken.add("%s %s: no personal tax request".formatted(plan.name(), y));
                continue;
            }
            var people = new ArrayList<PersonalTaxRequest.Taxpayer>();
            for (var person : made.getPeople()) {
                var id = person.getId().value();
                var reported = taxes.path(id).path("nominal");
                writtenAsAsked(broken, "%s %s %s".formatted(plan.name(), y, id), reported, person);
                var pay = person.findPayDeductions();
                var carried = person.toBuilder();
                if (before != null) {
                    var last = before.path("household").path("taxes").path(id).path("nominal");
                    var carriedBack = before.path("household")
                            .path("lossCarryBacks")
                            .path(id)
                            .path("nominal");
                    // Last year's balances, its own less what T1A carried back of it.
                    var balances = new TreeMap<Year, Money>();
                    last.path("netCapitalLosses")
                            .properties()
                            .forEach(e -> balances.put(
                                    Year.parse(e.getKey()),
                                    Money.of(e.getValue().decimalValue())));
                    balances.merge(
                            y.minusYears(1),
                            sum(carriedBack.path("netCapitalLosses")).negate(),
                            Money::plus);
                    balances.values().removeIf(Money::isZero);
                    var nonCapital = new TreeMap<Year, Money>();
                    last.path("nonCapitalLosses")
                            .properties()
                            .forEach(e -> nonCapital.put(
                                    Year.parse(e.getKey()),
                                    Money.of(e.getValue().decimalValue())));
                    nonCapital.merge(
                            y.minusYears(1),
                            sum(carriedBack.path("nonCapitalLosses")).negate(),
                            Money::plus);
                    nonCapital.values().removeIf(Money::isZero);
                    carried.netCapitalLosses(balances).nonCapitalLosses(nonCapital);
                }
                people.add(carried.province(Province.valueOf(year.path("household")
                                .path("provinces")
                                .path(id)
                                .asString()))
                        .age(y.getValue() - getRequired(births, id))
                        // CPP Act s. 13 needs birthDate when businesses are present; otherwise check age alone.
                        .birthDate(person.getBusinesses().isEmpty() ? null : person.getBirthDate())
                        .rrspDeduction(money(reported, "rrspDeduction"))
                        .carryingCharges(money(reported, "carryingCharges"))
                        .shareholderLoanRepaid(money(reported, "shareholderLoanDeduction"))
                        .payDeductions(pay.map(p -> p.withEnhancedCppContributions(money(reported, "cppDeduction")))
                                .orElse(null))
                        .build());
            }
            var calculated =
                    calculator.calculate(made.toBuilder().people(people).build());
            for (var person : calculated.people().entrySet()) {
                checked++;
                var id = person.getKey().value();
                sameReturn(
                        broken,
                        "%s %s %s".formatted(plan.name(), y, id),
                        taxes.path(id).path("nominal"),
                        Json.mapper().valueToTree(person.getValue().tax()));
            }
            var alive = year.path("household").path("provinces");
            if (calculated.people().size() != alive.size()) {
                broken.add("%s %s: %s alive, the calculator's returns %s"
                        .formatted(
                                plan.name(),
                                y,
                                alive.size(),
                                calculated.people().keySet()));
            }
        }
        tally.checked += checked;
    }

    /**
     * Each income line the return writes is its request's amount to the cent: the lines it doesn't place itself (the
     * pensions on 11500 and a RRIF's payments, line 13000 that takes them before 65, and line 10100 where a final
     * return takes the rights or things are its own).
     */
    private static void writtenAsAsked(
            List<String> broken, String where, JsonNode reported, PersonalTaxRequest.Taxpayer asked) {
        var income = reported.path("income");
        var lines = new LinkedHashMap<String, Money>();
        if (!asked.getEmploymentIncomeOwedAtDeath().isPositive()) {
            lines.put("employmentIncome", asked.getEmploymentIncome());
        }
        lines.put("oasPension", asked.getOasPension());
        lines.put("cppBenefits", asked.getCppBenefits());
        lines.put(
                "interestAndInvestmentIncome",
                asked.getInterestAndInvestmentIncome()
                        .plus(asked.getSlipInterest())
                        .plus(asked.getSlipForeignIncome()));
        lines.put("rentalIncome", asked.getRentalIncome());
        lines.put("rrspIncome", asked.getRrspIncome());
        lines.put("netFederalSupplements", asked.getNetFederalSupplements());
        lines.put("eligibleDividends", asked.getEligibleDividends());
        lines.put("nonEligibleDividends", asked.getNonEligibleDividends());
        lines.put("sharesGainOrLoss", asked.getSharesGainOrLoss());
        lines.put("capitalLossesTransferred", asked.getCapitalLossesTransferred());
        lines.put("realEstateGainOrLoss", asked.getRealEstateGainOrLoss());
        lines.put("bondsGainOrLoss", asked.getBondsGainOrLoss());
        lines.put("personalUseGain", asked.getPersonalUseGain());
        lines.put("slipCapitalGains", asked.getSlipCapitalGains());
        lines.put("trustCapitalGains", asked.getTrustCapitalGains());
        lines.put("foreignNonBusinessIncome", asked.getTotalForeignNonBusinessIncome());
        lines.put("foreignNonBusinessTaxPaid", asked.getTotalForeignNonBusinessTaxPaid());
        lines.forEach((field, amount) -> {
            var written = money(income, field);
            if (!written.minus(amount).isZero()) {
                broken.add("%s income %s: written %s, asked %s".formatted(where, field, written, amount));
            }
        });
        if (!money(reported, "splitEligibleDividends")
                        .minus(asked.getSplitEligibleDividends())
                        .isZero()
                || !money(reported, "splitNonEligibleDividends")
                        .minus(asked.getSplitNonEligibleDividends())
                        .isZero()) {
            broken.add("%s split dividends: written as other than asked".formatted(where));
        }
    }

    /**
     * Every field either writes, nested ones by their path: amounts exactly, rates within {@link #RATE}.
     */
    private static void sameReturn(List<String> broken, String where, JsonNode reported, JsonNode calculated) {
        var fields = new TreeSet<String>();
        fields.addAll(reported.propertyNames());
        fields.addAll(calculated.propertyNames());
        fields.remove("rightsOrThingsTax");
        for (var field : fields) {
            var r = reported.path(field);
            var c = calculated.path(field);
            if (r.isObject() || c.isObject()) {
                sameReturn(broken, where + " " + field, r, c);
            } else if (field.endsWith("Slips")) {
                sameSlips(broken, where + " " + field, r, c);
            } else if (r.isArray() || c.isArray()) {
                if (!r.equals(c)) {
                    broken.add("%s %s: %s, the calculator %s".formatted(where, field, r, c));
                }
            } else if (r.isBoolean() || c.isBoolean() || r.isString() || c.isString()) {
                if (!r.equals(c)) {
                    broken.add("%s %s: %s, the calculator %s".formatted(where, field, r, c));
                }
            } else if (amount(reported, field)
                            .subtract(amount(calculated, field))
                            .abs()
                            .compareTo(field.endsWith("Rate") ? RATE : BigDecimal.ZERO)
                    > 0) {
                broken.add("%s %s: %s, the calculator %s"
                        .formatted(where, field, amount(reported, field), amount(calculated, field)));
            }
        }
    }

    /** A person's slips: the same slips by payer, each box equal, in any order. */
    private static void sameSlips(List<String> broken, String where, JsonNode reported, JsonNode calculated) {
        var reportedByPayer = new TreeMap<String, JsonNode>();
        var calculatedByPayer = new TreeMap<String, JsonNode>();
        reported.forEach(slip -> reportedByPayer.put(slip.path("payerId").asString(), slip));
        calculated.forEach(slip -> calculatedByPayer.put(slip.path("payerId").asString(), slip));
        if (reported.size() != reportedByPayer.size()
                || calculated.size() != calculatedByPayer.size()
                || !reportedByPayer.keySet().equals(calculatedByPayer.keySet())) {
            broken.add("%s: slips from %s, the calculator's from %s"
                    .formatted(where, reportedByPayer.keySet(), calculatedByPayer.keySet()));
            return;
        }
        reportedByPayer.forEach(
                (payer, slip) -> sameReturn(broken, where + " " + payer, slip, calculatedByPayer.get(payer)));
    }

    private static Money sum(JsonNode amounts) {
        Money sum = Money.ZERO;
        for (var amount : amounts) {
            sum = sum.plus(Money.of(amount.decimalValue()));
        }
        return sum;
    }

    static Money money(JsonNode node, String field) {
        return Money.of(amount(node, field));
    }

    /**
     * Each corporation's dividends are what each holder booked from it: its Dividend flows to a person (taxpayer or
     * dependant, recipientId or holderId) are, each year, that person's Income flows naming it payerId (the start
     * year's before the start among them, on both sides: the trace's paidBeforeStart, its return's alone), but in a
     * year after a taxpayer's death, when the holder is the estate, out of the plan, and the only dividend its
     * shares' redemption (MANDATORY); a funding draw's to the taxpayers (naming no one) is eachFundingDraw's; a
     * dividend to a trust or a corporation is the receiver's (its payouts, its own trace); and none else names no one
     * but a wind-up's with no holders entered (MANDATORY), which leaves the plan.
     */
    private void eachCorporationsDividendsAreWhatItsHoldersBooked(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        checked += dividendsBooked(plan.name(), run.explained(), personIds(plan), broken);
        tally.checked += checked;
    }

    /**
     * eachCorporationsDividends' identity on one projection: the holders checked (each person's years from each payer),
     * each total exactly; and every dividend names who it's paid to, but a funding draw's to the taxpayers.
     */
    static int dividendsBooked(String name, JsonNode response, Set<String> people, List<String> broken) {
        int checked = 0;
        for (var year : response.path("years")) {
            var totals = new TreeMap<String, Totals>();
            for (var payer : year.path("trace").path("corporations").properties()) {
                for (var flow : payer.getValue()) {
                    if (!"Dividend".equals(flow.path("_type").asString())
                            || !payer.getKey().equals(flow.path("corporationId").asString(""))) {
                        continue;
                    }
                    String to = flow.path("recipientId")
                            .asString(flow.path("holderId").asString(""));
                    if (people.contains(to) && !year.path("ages").has(to)) {
                        // a holder dead before the year: the estate holds the shares (s. 70(5)), out of the plan,
                        // paid only its shares' redemption (EarlierRedemptions, MANDATORY)
                        if (!"MANDATORY".equals(flow.path("origin").asString())) {
                            broken.add("%s %s %s: a dividend paid to %s after the death, %s"
                                    .formatted(name, yearOf(year), payer.getKey(), to, flow));
                        }
                    } else if (people.contains(to)) {
                        totals.computeIfAbsent(payer.getKey() + " to " + to, _ -> new Totals())
                                .paid(amount(flow, "amount"));
                    } else if (to.isEmpty()
                            && !"STRATEGY".equals(flow.path("origin").asString())
                            && !"MANDATORY".equals(flow.path("origin").asString())) {
                        broken.add("%s %s %s: a dividend paid to no one, %s"
                                .formatted(name, yearOf(year), payer.getKey(), flow));
                    }
                }
            }
            var incomes = new ArrayList<JsonNode>();
            year.path("trace").path("household").forEach(incomes::add);
            year.path("trace").path("paidBeforeStart").forEach(incomes::add);
            for (var flow : incomes) {
                String payer = flow.path("payerId").asString("");
                if (!payer.isEmpty() && "Income".equals(flow.path("_type").asString())) {
                    totals.computeIfAbsent(
                                    payer + " to " + flow.path("personId").asString(), _ -> new Totals())
                            .booked(amount(flow, "gross"));
                }
            }
            for (var entry : totals.entrySet()) {
                checked++;
                entry.getValue().check(broken, "%s %s %s: booked".formatted(name, yearOf(year), entry.getKey()));
            }
        }
        return checked;
    }

    /** Two sides of an identity summed. */
    private static final class Totals {
        private BigDecimal paid = BigDecimal.ZERO;
        private BigDecimal booked = BigDecimal.ZERO;

        void paid(BigDecimal amount) {
            paid = paid.add(amount);
        }

        void booked(BigDecimal amount) {
            booked = booked.add(amount);
        }

        void check(List<String> broken, String what) {
            if (booked.compareTo(paid) != 0) {
                broken.add("%s %s, expected %s".formatted(what, booked, paid));
            }
        }
    }

    /**
     * Each trust's payouts in a year are its T3 slips, every box with its gains whole (incomeAllocations counts their
     * taxable half): the taxpayers' slips are what the household booked from it (trustId), paid (Income, gross) or
     * deemed (DeemedIncome, s. 75(2), s. 74.3, s. 56(4.1)) as the trust's income (TRUST_*), a contributor's net
     * capital loss among them (s. 75(2), then s. 74.2(1)(b) their spouse's: in brackets on a slip of its own), and the
     * foreign income s. 75(2) makes theirs (INTEREST, on their return as investment income, the slip's box 25); each
     * dependant's are what of their payout (TRUST_DEPENDANT_ALLOCATION) isn't attributed, so never
     * more than they were paid, and what is attributed is within what the household was deemed, but in a year the trust
     * paid out past its income (the taxpayers' cash with no income from it, NON_TAXABLE, or its slips short of its
     * payouts), where the rest of a dependant's payout is capital, no one's; no slip names anyone else; and whatever
     * the household booked from a trust is in a year it has a T3. Each total exactly.
     */
    private void eachTrustsPayoutsAreItsSlips(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var request = plan.projectionRequest();
        var taxpayers = new HashMap<String, String>();
        request.getTaxpayers()
                .forEach(p -> taxpayers.put(p.displayName(), p.getId().value()));
        var dependants = new HashMap<String, String>();
        request.getDependants()
                .forEach(d -> dependants.put(d.displayName(), d.getId().value()));
        var corporations = new HashMap<String, String>();
        request.getCorporations()
                .forEach(c -> corporations.put(c.displayName(), c.getId().value()));
        // A corporate beneficiary's slips' dividends, by corporation, year and box: its return's own (s. 104(19)).
        var toCorporations = new HashMap<String, BigDecimal>();
        var response = run.explained();
        var booked = new HashMap<String, Totals>();
        var deemed = new HashMap<String, BigDecimal>();
        var pastIncome = new HashSet<String>();
        var paidOut = new HashMap<String, BigDecimal>();
        for (var year : response.path("years")) {
            for (var flow : year.path("trace").path("household")) {
                String trust = flow.path("trustId").asString("");
                String key = trust + " " + yearOf(year);
                switch (trust.isEmpty() ? "" : flow.path("_type").asString()) {
                    case "Income" -> {
                        paidOut.merge(key, amount(flow, "gross"), BigDecimal::add);
                        if ("NON_TAXABLE".equals(flow.path("character").asString())) {
                            pastIncome.add(key);
                        } else {
                            booked.computeIfAbsent(key, _ -> new Totals()).booked(amount(flow, "gross"));
                        }
                    }
                    case "DeemedIncome" -> {
                        if (onASlip(flow)) {
                            booked.computeIfAbsent(key, _ -> new Totals()).booked(amount(flow, "amount"));
                            // A contributor's loss is none of a dependant's payout.
                            deemed.merge(key, amount(flow, "amount").max(BigDecimal.ZERO), BigDecimal::add);
                        }
                    }
                    default -> {}
                }
            }
        }
        var paid = new HashMap<String, BigDecimal>();
        for (var warning : response.path("warnings")) {
            var w = warning.path("nominal");
            if ("TRUST_DEPENDANT_ALLOCATION".equals(w.path("code").asString())) {
                paid.merge(
                        String.join(
                                " ",
                                w.path("about").path(0).asString(),
                                w.path("year").asString(),
                                w.path("about").path(1).asString()),
                        amount(w, "amount"),
                        BigDecimal::add);
            }
        }
        var rows = new TreeSet<String>();
        for (var row : response.path("years")
                .valueStream()
                .flatMap(y -> y.path("trusts").properties().stream())
                .toList()) {
            var t = row.getValue().path("nominal");
            String key = row.getKey() + " " + t.path("year").asInt();
            rows.add(key);
            String where = plan.name() + " " + key;
            var toTaxpayers = booked.getOrDefault(key, new Totals());
            BigDecimal attributed = BigDecimal.ZERO;
            var toDependants = new HashMap<String, BigDecimal>();
            BigDecimal slips = BigDecimal.ZERO;
            for (var slip : t.path("tax").path("slips")) {
                String name = slip.path("name").asString();
                BigDecimal boxes = amount(slip, "eligibleDividends")
                        .add(amount(slip, "nonEligibleDividends"))
                        .add(amount(slip, "otherIncome"))
                        .add(amount(slip, "foreignIncome"))
                        .add(amount(slip, "capitalGains"));
                if (corporations.containsKey(name)) {
                    for (var box : List.of("eligibleDividends", "nonEligibleDividends")) {
                        toCorporations.merge(
                                corporations.get(name) + " " + t.path("year").asInt() + " " + box,
                                amount(slip, box),
                                BigDecimal::add);
                    }
                    continue;
                }
                slips = slips.add(boxes);
                if (taxpayers.containsKey(name)) {
                    toTaxpayers.paid(boxes);
                } else if (dependants.containsKey(name)) {
                    toDependants.merge(dependants.get(name), boxes, BigDecimal::add);
                } else {
                    broken.add("%s: a slip to %s, no one in the plan".formatted(where, name));
                }
            }
            BigDecimal payouts = paidOut.getOrDefault(key, BigDecimal.ZERO);
            for (var dependant : dependants.values()) {
                payouts = payouts.add(paid.getOrDefault(key + " " + dependant, BigDecimal.ZERO));
            }
            // Past its income, a payout's capital part is on no slip: the slips fall short of the payouts, a
            // dependant's alone too, where no taxpayer is paid cash with no income (NON_TAXABLE).
            boolean past = pastIncome.contains(key) || payouts.compareTo(slips) > 0;
            for (var dependant : dependants.values()) {
                BigDecimal slipped = toDependants.getOrDefault(dependant, BigDecimal.ZERO);
                BigDecimal payout = paid.getOrDefault(key + " " + dependant, BigDecimal.ZERO);
                if (slipped.subtract(payout).signum() > 0) {
                    broken.add("%s %s: slips %s, paid %s".formatted(where, dependant, slipped, payout));
                }
                attributed = attributed.add(payout.subtract(slipped).max(BigDecimal.ZERO));
            }
            checked++;
            toTaxpayers.check(broken, where + ": the household's from the trust, the taxpayers' slips");
            // Past the income the rest of a dependant's payout is capital, no one's, so what's attributed of it
            // may pass what was deemed. No bound the other way: the deemed holds s. 75(2)'s on what the trust
            // kept or paid the taxpayers too, which the trace doesn't tell from a dependant's.
            BigDecimal deemedOfYear = deemed.getOrDefault(key, BigDecimal.ZERO);
            if (!past && attributed.subtract(deemedOfYear).signum() > 0) {
                broken.add(
                        "%s: dependants' payouts attributed %s, deemed %s".formatted(where, attributed, deemedOfYear));
            }
        }
        booked.keySet().stream()
                .filter(key -> !rows.contains(key))
                .forEach(key -> broken.add("%s %s: booked from a trust with no T3".formatted(plan.name(), key)));
        // A corporate beneficiary booked at least its slips' dividends as received (its Schedule 3's rows), each
        // designated at the cent, rounded down, past what its own holdings of the plan's corporations paid it. Under
        // ITA s. 104(13)(a) and (19), a trust's calendar-year slip t is included in the beneficiary's taxation year
        // containing December 31 of t (which for a non-December year end is the row reported in t + 1).
        for (var year : response.path("years")) {
            for (var entry : corporateRows(year)) {
                String corporation = entry.getKey();
                if (!corporations.containsValue(corporation)) {
                    continue;
                }
                var rowNode = entry.getValue();
                int slipYear = Integer.parseInt(yearOf(year));
                String startStr = rowNode.path("taxYearStart").asString("");
                String endStr = rowNode.path("taxYearEnd").asString("");
                if (!startStr.isEmpty() && !endStr.isEmpty()) {
                    var start = LocalDate.parse(startStr);
                    var end = LocalDate.parse(endStr);
                    if (!end.equals(Years.lastDay(Year.of(slipYear)))) {
                        var priorDec31 = Years.lastDay(Year.of(slipYear - 1));
                        if (!priorDec31.isBefore(start) && !priorDec31.isAfter(end)) {
                            slipYear = slipYear - 1;
                        } else {
                            // Stub year containing no December 31 receives no trust slip income.
                            continue;
                        }
                    }
                }
                var received = rowNode.path("dividendsReceived");
                for (var box : List.of("eligibleDividends", "nonEligibleDividends")) {
                    BigDecimal slipped =
                            toCorporations.getOrDefault(corporation + " " + slipYear + " " + box, BigDecimal.ZERO);
                    BigDecimal got = amount(received, box.equals("eligibleDividends") ? "eligible" : "nonEligible");
                    if (slipped.subtract(got).signum() > 0) {
                        broken.add("%s %s %s: slips' %s %s, received %s"
                                .formatted(plan.name(), corporation, yearOf(year), box, slipped, got));
                    }
                }
            }
        }
        tally.checked += checked;
    }

    /**
     * What the household booked as each trust's dividends of a type in a year, paid (Income, gross) or deemed
     * (DeemedIncome), is the taxpayers' T3 slips' box of that type, to the cent. Each row and each payment's cash,
     * the household's ledger checks it itself as each year closes (DividendLedger.checkTrustsPaid), failing the
     * projection where it isn't so; this holds the response to the slips.
     */
    private void eachTrustsDividendsByTypeAreItsSlips(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var request = plan.projectionRequest();
        if (request.getTrusts().isEmpty()) {
            return;
        }
        var taxpayers = new HashSet<String>();
        request.getTaxpayers().forEach(p -> taxpayers.add(p.displayName()));
        var response = run.explained();
        var booked = new TreeMap<String, BigDecimal>();
        for (var year : response.path("years")) {
            for (var flow : year.path("trace").path("household")) {
                String trust = flow.path("trustId").asString("");
                String type = slipBox(flow.path("character").asString());
                String kind = flow.path("_type").asString();
                if (!trust.isEmpty() && type != null && (kind.equals("Income") || kind.equals("DeemedIncome"))) {
                    String key = trust + " " + yearOf(year) + " " + type;
                    booked.merge(key, amount(flow, kind.equals("Income") ? "gross" : "amount"), BigDecimal::add);
                }
            }
        }
        var slipped = new TreeMap<String, BigDecimal>();
        for (var year : response.path("years")) {
            for (var row : year.path("trusts").properties()) {
                var t = row.getValue().path("nominal");
                String key = row.getKey() + " " + t.path("year").asInt();
                for (var slip : t.path("tax").path("slips")) {
                    if (taxpayers.contains(slip.path("name").asString())) {
                        for (var type : List.of("eligibleDividends", "nonEligibleDividends")) {
                            slipped.merge(key + " " + type, amount(slip, type), BigDecimal::add);
                        }
                    }
                }
            }
        }
        var keys = new TreeSet<>(booked.keySet());
        keys.addAll(slipped.keySet());
        for (var key : keys) {
            BigDecimal household = booked.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal slips = slipped.getOrDefault(key, BigDecimal.ZERO);
            checked++;
            if (household.compareTo(slips) != 0) {
                broken.add(
                        "%s %s: the household booked %s, the slips %s".formatted(plan.name(), key, household, slips));
            }
        }
        tally.checked += checked;
    }

    /** The T3 slip box a trust's flow of this character is on; null: none of the dividends' boxes. */
    private static @Nullable String slipBox(String character) {
        return switch (character) {
            case "TRUST_ELIGIBLE_DIVIDEND" -> "eligibleDividends";
            case "TRUST_NON_ELIGIBLE_DIVIDEND" -> "nonEligibleDividends";
            default -> null;
        };
    }

    /**
     * Each taxpayer's T3 slips from a trust in a year, by box (eligible and non-eligible dividends, other income,
     * capital gains, foreign income), are what the trace booked them from that trust (trustId) of the character, paid
     * (Income, gross) or deemed (DeemedIncome) as the trust's income, by their slips summed (a contributor's net
     * capital loss, s. 75(2), then s. 74.2(1)(b) their spouse's, on a slip of its own), to the cent. The trust pays out
     * no foreign income (it keeps it, a convention: docs/model/trusts.md), so the foreign box is what s. 75(2) makes a
     * contributor's (INTEREST); and whatever the household booked from a trust is in a year it has a T3. Its dividends
     * are as the year's T1 read them (TrustDesignation: designated at the cent, the rest in box 26, s. 104(19)(a)(i),
     * (13)(a)) where it records them.
     */
    private void eachTrustSlipIsWhatWasBooked(Run run, Tally tally) {
        var boxes = Map.of(
                "eligibleDividends", "TRUST_ELIGIBLE_DIVIDEND",
                "nonEligibleDividends", "TRUST_NON_ELIGIBLE_DIVIDEND",
                "otherIncome", "TRUST_INCOME",
                "capitalGains", "TRUST_CAPITAL_GAIN",
                "foreignIncome", "INTEREST");
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var names = new HashMap<String, String>();
        plan.projectionRequest()
                .getTaxpayers()
                .forEach(p -> names.put(p.displayName(), p.getId().value()));
        var response = run.explained();
        var booked = new HashMap<String, BigDecimal>();
        var designated = new HashMap<String, BigDecimal>();
        var years = new TreeSet<String>();
        for (var year : response.path("years")) {
            for (var flow : year.path("trace").path("household")) {
                String trust = flow.path("trustId").asString("");
                if (flow.path("_type").asString().equals("TrustDesignation")) {
                    String slip = String.join(
                            " ", trust, yearOf(year), flow.path("personId").asString());
                    designated.merge(
                            slip + " TRUST_ELIGIBLE_DIVIDEND", amount(flow, "eligibleDividends"), BigDecimal::add);
                    designated.merge(
                            slip + " TRUST_NON_ELIGIBLE_DIVIDEND",
                            amount(flow, "nonEligibleDividends"),
                            BigDecimal::add);
                    booked.merge(slip + " TRUST_INCOME", amount(flow, "dividendsNotDesignated"), BigDecimal::add);
                    continue;
                }
                BigDecimal amount =
                        switch (trust.isEmpty() ? "" : flow.path("_type").asString()) {
                            case "Income" -> amount(flow, "gross");
                            case "DeemedIncome" -> onASlip(flow) ? amount(flow, "amount") : null;
                            default -> null;
                        };
                if (amount == null) {
                    continue;
                }
                years.add(trust + " " + yearOf(year));
                booked.merge(
                        String.join(
                                " ",
                                trust,
                                yearOf(year),
                                flow.path("personId").asString(),
                                flow.path("character").asString()),
                        amount,
                        BigDecimal::add);
            }
        }
        booked.putAll(designated);
        for (var row : response.path("years")
                .valueStream()
                .flatMap(y -> y.path("trusts").properties().stream())
                .toList()) {
            var t = row.getValue().path("nominal");
            String trustYear = row.getKey() + " " + t.path("year").asString();
            years.remove(trustYear);
            var slipped = new HashMap<String, BigDecimal>();
            for (var slip : t.path("tax").path("slips")) {
                var person = names.get(slip.path("name").asString());
                if (person == null) {
                    continue;
                }
                for (var box : boxes.entrySet()) {
                    slipped.merge(person + " " + box.getValue(), amount(slip, box.getKey()), BigDecimal::add);
                }
            }
            for (var person : names.values()) {
                for (var character : boxes.values()) {
                    String key = person + " " + character;
                    checked++;
                    check(
                            broken,
                            "%s %s %s: slip".formatted(plan.name(), trustYear, key),
                            slipped.getOrDefault(key, BigDecimal.ZERO),
                            booked.getOrDefault(trustYear + " " + key, BigDecimal.ZERO));
                }
            }
        }
        years.forEach(key -> broken.add("%s %s: booked from a trust with no T3".formatted(plan.name(), key)));
        tally.checked += checked;
    }

    /**
     * Whether income the trace deems a taxpayer's from a trust is on a T3 slip: the trust's income (TRUST_*) and the
     * foreign income s. 75(2) makes a contributor's (INTEREST), not the gains a rollout or a deemed disposition makes
     * theirs (CAPITAL_GAIN).
     */
    private static boolean onASlip(JsonNode deemed) {
        String character = deemed.path("character").asString();
        return character.startsWith("TRUST_") || character.equals("INTEREST");
    }

    /**
     * Each funding draw's cash from a corporation in a year (the household's CorporateDividend flows naming it payerId)
     * is the taxpayers' part of the dividends it declared for the draw (its Dividend flows the strategy made naming
     * neither a recipient nor a holder, on the classes FundingDividendClasses chose), each total exactly. The other
     * holders' parts name them: a trust's or a corporation's its recipientId, a dependant's its holderId
     * (eachCorporationsDividends').
     */
    private void eachFundingDrawIsTheDividendsDeclaredForIt(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var response = run.explained();
        for (var year : response.path("years")) {
            var totals = new TreeMap<String, Totals>();
            for (var payer : year.path("trace").path("corporations").properties()) {
                for (var flow : payer.getValue()) {
                    if ("Dividend".equals(flow.path("_type").asString())
                            && payer.getKey().equals(flow.path("corporationId").asString(""))
                            && "STRATEGY".equals(flow.path("origin").asString())
                            && flow.path("recipientId").asString("").isEmpty()
                            && flow.path("holderId").asString("").isEmpty()) {
                        totals.computeIfAbsent(payer.getKey(), _ -> new Totals())
                                .paid(amount(flow, "amount"));
                    }
                }
            }
            for (var flow : year.path("trace").path("household")) {
                if ("CorporateDividend".equals(flow.path("_type").asString())) {
                    totals.computeIfAbsent(flow.path("payerId").asString(""), _ -> new Totals())
                            .booked(amount(flow, "amount"));
                }
            }
            for (var entry : totals.entrySet()) {
                checked++;
                entry.getValue().check(broken, "%s %s %s: drawn".formatted(plan.name(), yearOf(year), entry.getKey()));
            }
        }
        tally.checked += checked;
    }

    /**
     * Each employee's T4 from each employer is what the trace booked them of its pays, to the cent: box 14 the
     * gross of the Income flows of the employer's salaries to them (the employee's, or an heir's of a salary owed at
     * the death, earnerId) and the taxable benefits that employer gave them as an employee (TaxableBenefit, its
     * payerId); box 22 what was withheld. A salary owed at the death paid in a later year to an estate that leaves the
     * household books nothing (the estate claims its tax withheld on the deceased's return: docs/model/estates.md), so
     * a T4 of someone whose estate left (its own afterTaxEstate) with nothing booked is left out. A T4 counts the pays
     * from January: in the start year, those before the start are the trace's paidBeforeStart, booked to the return
     * alone.
     */
    private void eachT4IsWhatWasBooked(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        checked += t4sBooked(plan.name(), run.explained(), broken);
        tally.checked += checked;
    }

    /**
     * What each person's T4s deducted of CPP and EI (boxes 16, 16A and 18, every employer's), with the EI premiums
     * beside box 18 its pays required but didn't deduct (line 31200 takes them: ITA s. 118.7(a), payable), is what the
     * trace booked deducted from their pays: their Income flows' CPP and EI deductions as the return takes them (base
     * and enhanced CPP, EI premiums, and the overpayments and premiums not refunded), shared out over the pays. The
     * return's figure is the required amount where too little was deducted, so this flags that too. A T4 counts the
     * pays from January: in the start year, those before the start are the trace's paidBeforeStart. To the cent.
     */
    private void eachPersonsT4DeductionsAreWhatWasBooked(Run run, Tally tally) {
        var characters = Set.of(
                "CPP_CONTRIBUTION",
                "CPP_ENHANCED_CONTRIBUTION",
                "CPP_OVERPAYMENT",
                "EI_PREMIUM",
                "EI_OVERPAYMENT",
                "EI_PREMIUM_NOT_REFUNDED");
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        for (var year : run.explained().path("years")) {
            var slipped = new TreeMap<String, BigDecimal>();
            for (var slip : year.path("trace").path("t4Slips")) {
                var t4 = slip.path("slip");
                slipped.merge(
                        slip.path("employeeId").asString(),
                        amount(t4, "cpp")
                                .add(amount(t4, "secondAdditionalCpp"))
                                .add(amount(t4, "eiPremiums"))
                                .add(amount(slip, "eiPremiumsNotDeducted")),
                        BigDecimal::add);
            }
            var booked = new HashMap<String, BigDecimal>();
            for (var flow : withPaidBeforeStart(year.path("trace"))) {
                if (!"Income".equals(flow.path("_type").asString())) {
                    continue;
                }
                String earner =
                        flow.path("earnerId").asString(flow.path("personId").asString(""));
                for (var entry : flow.path("deductions").path("byCharacter").properties()) {
                    if (characters.contains(entry.getKey())) {
                        booked.merge(earner, entry.getValue().decimalValue(), BigDecimal::add);
                    }
                }
            }
            for (var entry : slipped.entrySet()) {
                String person = entry.getKey();
                BigDecimal deducted = booked.getOrDefault(person, BigDecimal.ZERO);
                checked++;
                if (entry.getValue().compareTo(deducted) != 0) {
                    broken.add("%s %s %s: boxes 16, 16A and 18 %s, booked deducted %s"
                            .formatted(plan.name(), yearOf(year), person, entry.getValue(), deducted));
                }
            }
        }
        tally.checked += checked;
    }

    /** A year's trace's household flows, with the start year's pays before the start booked to its return alone. */
    private static List<JsonNode> withPaidBeforeStart(JsonNode trace) {
        var flows = new ArrayList<JsonNode>();
        trace.path("household").forEach(flows::add);
        trace.path("paidBeforeStart").forEach(flows::add);
        return flows;
    }

    /** eachT4's identity on one projection: the T4s checked. */
    static int t4sBooked(String name, JsonNode response, List<String> broken) {
        var departed = new TreeSet<String>();
        for (var estate : response.path("summary").path("estates")) {
            if (estate.path("nominal").has("afterTaxEstate")) {
                departed.add(estate.path("nominal").path("personId").asString());
            }
        }
        int checked = 0;
        for (var year : response.path("years")) {
            var slips = year.path("trace").path("t4Slips");
            var flows = withPaidBeforeStart(year.path("trace"));
            for (var slip : slips) {
                String employee = slip.path("employeeId").asString();
                String payer = slip.path("payerId").asString("");
                var incomes = new TreeSet<String>();
                slip.path("incomeIds").forEach(id -> incomes.add(id.asString()));
                BigDecimal income = BigDecimal.ZERO;
                BigDecimal withheld = BigDecimal.ZERO;
                int rows = 0;
                for (var flow : flows) {
                    String type = flow.path("_type").asString();
                    String earner =
                            flow.path("earnerId").asString(flow.path("personId").asString(""));
                    if (type.equals("Income")
                            && earner.equals(employee)
                            && incomes.contains(flow.path("incomeId").asString(""))) {
                        income = income.add(amount(flow, "gross"));
                        withheld = withheld.add(amount(flow, "withheld"));
                        rows++;
                    } else if (type.equals("TaxableBenefit")
                            && flow.path("employee").asBoolean()
                            && employee.equals(flow.path("personId").asString())
                            && (!payer.isEmpty()
                                    ? payer.equals(flow.path("payerId").asString(""))
                                    : incomes.contains(flow.path("incomeId").asString("")))) {
                        income = income.add(amount(flow, "amount"));
                        rows++;
                    }
                }
                if (rows == 0
                        && departed.contains(employee)
                        && !year.path("ages").has(employee)) {
                    // Paid after the death to an estate leaving the household: nothing reaches it, the estate
                    // claims the tax withheld on the deceased's return (docs/model/estates.md).
                    continue;
                }
                String where =
                        "%s %s %s from %s".formatted(name, yearOf(year), employee, payer.isEmpty() ? incomes : payer);
                checked++;
                var t4 = slip.path("slip");
                if (amount(t4, "employmentIncome").compareTo(income) != 0) {
                    broken.add("%s: box 14 %s, booked %s".formatted(where, amount(t4, "employmentIncome"), income));
                }
                if (amount(t4, "incomeTaxDeducted").compareTo(withheld) != 0) {
                    broken.add(
                            "%s: box 22 %s, withheld %s".formatted(where, amount(t4, "incomeTaxDeducted"), withheld));
                }
            }
        }
        return checked;
    }

    /**
     * Every transfer between the household and a corporation nets to nil, by year, corporation and account: what a
     * shareholder repays a corporation of what they owe it and its interest (the household's RepaidToCorporation) is
     * what the corporation booked repaid and received as interest (ShareholderRepaid, InterestFromShareholder, its
     * debtAccountId); what a corporation repays of a shareholder's loan to it (its LoanRepayment, loanAccountId) is
     * what the household booked repaid them (LoanRepayment naming it payerId; a scheduled loan's, a Deposit naming it);
     * what a corporation advances a shareholder (LentToShareholder) is what the household booked borrowed from it (a
     * Deposit, BORROWED_FROM_CORPORATION, naming it payerId); and what a shareholder pays of a corporation's expense
     * (PaidForCorporation) is the expense it booked through their loan (its Expense with a loanAccountId); what a
     * taxpayer pays for a freeze's new shares (SubscribedForShares) is what the corporation booked issued to them
     * (SharesIssued, its subscriberId). What the
     * household puts in a trust (ToTrust) isn't closed against the trust's side, which the trace doesn't hold: the
     * trusts' payouts and slips hold their books (eachTrustsPayoutsAreItsSlips). What the estate of a shareholder dead
     * before the year pays, leaving the household, is paid from outside the plan: over the plan, it's what the estate
     * owed the corporations (its owedToCorporations, docs/model/estates.md).
     */
    private void everyTransferInsideThePlanNetsToNil(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var debtors = new HashMap<String, String>();
        for (var corporation : plan.request().path("corporations")) {
            for (var account : corporation.path("accounts")) {
                debtors.put(
                        "debt " + corporation.path("id").asString() + " "
                                + account.path("id").asString(),
                        account.path("shareholderId").asString(""));
            }
        }
        var taxpayers = new HashSet<String>();
        for (var person : plan.request().path("people")) {
            if (person.path("_type").asString().equals("TAXPAYER")) {
                taxpayers.add(person.path("id").asString());
            }
        }
        var response = run.explained();
        var fromEstates = new TreeMap<String, Totals>();
        for (var year : response.path("years")) {
            var totals = new TreeMap<String, Totals>();
            for (var flow : year.path("trace").path("household")) {
                switch (flow.path("_type").asString()) {
                    case "RepaidToCorporation" ->
                        totals.computeIfAbsent(
                                        "debt " + flow.path("corporationId").asString() + " "
                                                + flow.path("debtAccountId").asString(),
                                        _ -> new Totals())
                                .booked(amount(flow, "amount"));
                    case "LoanRepayment" ->
                        totals.computeIfAbsent(
                                        "loan " + flow.path("payerId").asString() + " "
                                                + flow.path("loanAccountId").asString(),
                                        _ -> new Totals())
                                .booked(amount(flow, "amount"));
                    case "PaidForCorporation" ->
                        totals.computeIfAbsent(
                                        "paid for "
                                                + flow.path("corporationId").asString() + " "
                                                + flow.path("expenseId").asString(),
                                        _ -> new Totals())
                                .booked(amount(flow, "amount"));
                    case "SubscribedForShares" ->
                        totals.computeIfAbsent(
                                        "subscribed "
                                                + flow.path("corporationId").asString() + " "
                                                + flow.path("personId").asString(),
                                        _ -> new Totals())
                                .booked(amount(flow, "amount"));
                    case "Deposit" -> {
                        if (flow.path("reason").asString().equals("BORROWED_FROM_CORPORATION")) {
                            totals.computeIfAbsent(
                                            "advance " + flow.path("payerId").asString(""), _ -> new Totals())
                                    .booked(amount(flow, "amount"));
                        } else if (flow.has("payerId")) {
                            totals.computeIfAbsent(
                                            "loan " + flow.path("payerId").asString() + " "
                                                    + flow.path("loanAccountId").asString(),
                                            _ -> new Totals())
                                    .booked(amount(flow, "amount"));
                        }
                    }
                    default -> {}
                }
            }
            for (var corporation : year.path("trace").path("corporations").properties()) {
                for (var flow : corporation.getValue()) {
                    switch (flow.path("_type").asString()) {
                        case "ShareholderRepaid", "InterestFromShareholder" ->
                            totals.computeIfAbsent(
                                            "debt " + corporation.getKey() + " "
                                                    + flow.path("debtAccountId").asString(),
                                            _ -> new Totals())
                                    .paid(amount(flow, "amount"));
                        case "LoanRepayment" ->
                            totals.computeIfAbsent(
                                            "loan " + corporation.getKey() + " "
                                                    + flow.path("loanAccountId").asString(),
                                            _ -> new Totals())
                                    .paid(amount(flow, "amount"));
                        case "LentToShareholder" ->
                            totals.computeIfAbsent("advance " + corporation.getKey(), _ -> new Totals())
                                    .paid(amount(flow, "amount"));
                        case "SharesIssued" -> {
                            // A taxpayer's subscription is the household's; anyone else's comes from outside.
                            String subscriber = flow.path("subscriberId").asString();
                            if (taxpayers.contains(subscriber)) {
                                totals.computeIfAbsent(
                                                "subscribed " + corporation.getKey() + " " + subscriber,
                                                _ -> new Totals())
                                        .paid(amount(flow, "amount"));
                            }
                        }
                        case "Expense" -> {
                            if (flow.has("loanAccountId")) {
                                totals.computeIfAbsent(
                                                "paid for " + corporation.getKey() + " "
                                                        + flow.path("expenseId").asString(),
                                                _ -> new Totals())
                                        .paid(amount(flow, "amount"));
                            }
                        }
                        case "InterCorporateLoanAdvance" -> {
                            var key = "inter-corporate loan "
                                    + flow.path("loanId").asString()
                                    + " advance";
                            if (corporation
                                    .getKey()
                                    .equals(flow.path("corporationId").asString(""))) {
                                totals.computeIfAbsent(key, _ -> new Totals()).paid(amount(flow, "amount"));
                            } else if (corporation
                                    .getKey()
                                    .equals(flow.path("borrowerId").asString(""))) {
                                totals.computeIfAbsent(key, _ -> new Totals()).booked(amount(flow, "amount"));
                            }
                        }
                        case "InterCorporateLoanRepayment", "InterCorporateLoanInterest" -> {
                            var key = "inter-corporate loan "
                                    + flow.path("loanId").asString()
                                    + " " + flow.path("_type").asString();
                            if (corporation
                                    .getKey()
                                    .equals(flow.path("corporationId").asString(""))) {
                                totals.computeIfAbsent(key, _ -> new Totals()).paid(amount(flow, "amount"));
                            } else if (corporation
                                    .getKey()
                                    .equals(flow.path("lenderId").asString(""))) {
                                totals.computeIfAbsent(key, _ -> new Totals()).booked(amount(flow, "amount"));
                            }
                        }
                        default -> {}
                    }
                }
            }
            for (var entry : totals.entrySet()) {
                String debtor = debtors.getOrDefault(entry.getKey(), "");
                if (!debtor.isEmpty()
                        && entry.getValue().booked.signum() == 0
                        && !year.path("ages").has(debtor)) {
                    // Paid by the estate of a shareholder dead before the year, leaving the household: its
                    // owedToCorporations, compared over the plan below.
                    fromEstates.computeIfAbsent(debtor, _ -> new Totals()).paid(entry.getValue().paid);
                    continue;
                }
                checked++;
                entry.getValue()
                        .check(
                                broken,
                                "%s %s %s: the household's".formatted(plan.name(), yearOf(year), entry.getKey()));
            }
        }
        for (var estate : response.path("summary").path("estates")) {
            var e = estate.path("nominal");
            if (e.has("owedToCorporations") && !owedToItsOwnWindUp(plan, e)) {
                fromEstates
                        .computeIfAbsent(e.path("personId").asString(), _ -> new Totals())
                        .booked(amount(e, "owedToCorporations"));
            }
        }
        for (var entry : fromEstates.entrySet()) {
            checked++;
            entry.getValue()
                    .check(
                            broken,
                            "%s %s's estate: what it owed the corporations".formatted(plan.name(), entry.getKey()));
        }
        tally.checked += checked;
    }

    /**
     * Whether what the estate owed at the death is owed only to corporations it winds up itself the day after the year
     * of the death (an earlier death with no heir to the shares): none of them has a year after it, so the debt is
     * settled within that wind-up, the receivable distributed to the estate that owes it.
     */
    private static boolean owedToItsOwnWindUp(Plan plan, JsonNode estate) {
        String person = estate.path("personId").asString();
        int deathYear = Integer.parseInt(estate.path("date").asString().substring(0, 4));
        var creditors = new ArrayList<String>();
        for (var c : plan.request().path("corporations")) {
            for (var account : c.path("accounts")) {
                if (LOANS.contains(account.path("_type").asString())
                        && person.equals(account.path("shareholderId").asString())) {
                    creditors.add(c.path("id").asString());
                }
            }
        }
        return !creditors.isEmpty()
                && creditors.stream()
                        .allMatch(id -> StreamSupport.stream(
                                        plan.response().path("years").spliterator(), false)
                                .filter(y -> y.path("year").asInt() > deathYear)
                                .noneMatch(y -> y.path("corporations").has(id)));
    }

    /**
     * Every trust or corporate flow in the explained trace names its source: the household's of a trust payout's
     * character (TRUST_*) its trustId, or the deceased whose estate paid it on (deceasedId), but a fund's distribution
     * in an account (its accountId); a corporation's dividend to the household (CorporateDividend) or loan repaid to a
     * shareholder (LoanRepayment) its payerId; what the household pays a corporation (RepaidToCorporation,
     * PaidForCorporation, SubscribedForShares) its corporationId; and each corporation's flows their corporationId, the
     * corporation they're listed under, but what it received (its recipientId for dividends, return of capital, shares
     * disposed of to it; borrowerId on an inter-corporate advance; lenderId on an inter-corporate repayment or interest
     * payment), the payer's. And explaining a projection only adds its trace: the rest is the plain projection's.
     */
    private void everyTrustOrCorporateFlowNamesItsSource(Run run, Tally tally) {
        var plan = run.plan();
        var broken = tally.broken;
        int checked = 0;
        var explained = run.explained();
        for (var year : explained.path("years")) {
            String where = plan.name() + " " + yearOf(year);
            for (var flow : year.path("trace").path("household")) {
                String type = flow.path("_type").asString();
                String unnamed = null;
                if (flow.path("character").asString("").startsWith("TRUST_")
                        && flow.path("accountId").asString("").isEmpty()) {
                    unnamed = flow.path("deceasedId").asString("").isEmpty() ? "trustId" : "deceasedId";
                } else if (type.equals("CorporateDividend")
                        || type.equals("CorporateCapitalReturned")
                        || type.equals("LoanRepayment")) {
                    unnamed = "payerId";
                } else if (type.equals("RepaidToCorporation")
                        || type.equals("PaidForCorporation")
                        || type.equals("SubscribedForShares")) {
                    unnamed = "corporationId";
                }
                if (unnamed != null) {
                    checked++;
                    if (flow.path(unnamed).asString("").isEmpty()) {
                        broken.add("%s: no %s on %s".formatted(where, unnamed, flow));
                    }
                }
            }
            for (var corporation : year.path("trace").path("corporations").properties()) {
                for (var flow : corporation.getValue()) {
                    checked++;
                    String payer = flow.path("corporationId").asString("");
                    String type = flow.path("_type").asString();
                    String receiver = switch (type) {
                        case "InterCorporateLoanAdvance" ->
                            flow.path("borrowerId").asString("");
                        case "InterCorporateLoanRepayment", "InterCorporateLoanInterest" ->
                            flow.path("lenderId").asString("");
                        default -> flow.path("recipientId").asString("");
                    };
                    boolean received = corporation.getKey().equals(receiver);
                    if (payer.isEmpty() || !(received || corporation.getKey().equals(payer))) {
                        broken.add("%s %s: not its corporation's, %s".formatted(where, corporation.getKey(), flow));
                    }
                }
            }
        }
        JsonNode plain = run.plain();
        var withoutTrace = explained.deepCopy();
        withoutTrace.path("years").forEach(year -> ((ObjectNode) year).remove("trace"));
        if (!withoutTrace.equals(plain)) {
            broken.add(plan.name() + ": explained, it isn't the plain projection with a trace");
        }
        tally.checked += checked;
    }

    /**
     * Each year's corporate tax is what the corporate tax calculator gives for the year as the response reports it, the
     * year's corporations together (so each associated group, and next year's business limit from the corporations
     * still there then). A row's opening is the plan's (the first year) or the last year's row. What the response
     * doesn't report is taken from the projection's own request for the year as filed (its closing corporations'
     * wind-ups gone, what they passed given on each parent: ProjectionEngine.corporateTaxRequestsAsFiled), held to the
     * row's totals where it has one. Every amount of the row's tax must come out the same to the cent, once
     * the row's loss carry-back reductions are taken off its pools.
     */
    class TheCorporateTaxCalculator {

        private final CorporateTaxCalculator calculator = corporateTaxCalculator;

        private final AssociationCalculator associationCalculator =
                ProjectionInvariantsChecks.this.associationCalculator;

        private void givesEachCorporationsYear(Run run, Tally tally) {
            var plan = run.plan();
            var broken = tally.broken;
            int checked = 0;
            if (plan.request().path("corporations").isEmpty()) {
                return;
            }
            var request = plan.projectionRequest();
            var planned = request.getCorporations().stream().collect(toMap(Corporation::getId, c -> c));
            var projection = run.plainProjection();
            var calendar = engine.calendar(request);
            var filedOfEachYear = run.filed();
            var years = projection.years();
            var closes = new HashMap<CorporationId, Year>();
            var closesDay = new HashMap<CorporationId, LocalDate>();
            projection.summary().events().forEach(e -> {
                if (e.event() instanceof LifeEvent.CorporationClosing(var corporationId, var date)) {
                    closes.put(corporationId, Year.from(date));
                    closesDay.put(corporationId, date);
                }
            });
            var last = new HashMap<CorporationId, CorporateYear>();
            var lastSheet = new HashMap<CorporationId, BalanceSheet>();
            for (int i = 0; i < years.size(); i++) {
                var year = years.get(i);
                if (year.corporations().isEmpty()) {
                    continue;
                }
                var next = i + 1 < years.size()
                        ? years.get(i + 1).corporations()
                        : Map.<CorporationId, NominalAndReal<CorporateYear>>of();
                var filedRequests = getRequired(filedOfEachYear, year.year());
                for (int reqIndex = 0; reqIndex < filedRequests.size(); reqIndex++) {
                    boolean secondYearRequest = reqIndex > 0;
                    var internal = filedRequests.get(reqIndex);
                    var corporations = new ArrayList<CorporateTaxYear>();
                    var rowsById = new HashMap<CorporationId, CorporateYear>();
                    for (var c : internal.getCorporations()) {
                        var outer = getRequired(year.corporations(), c.getId()).nominal();
                        if (secondYearRequest
                                && (outer.findEarlierYear().isEmpty()
                                        || !c.findTaxYearEnd().equals(Optional.of(outer.taxYearEnd())))) {
                            // Stand-in or filedAcross row for an associate in a second-in-year cohort's request:
                            // passed as asked.
                            corporations.add(c);
                            continue;
                        }
                        var row = outer.findEarlierYear()
                                .filter(e -> c.findTaxYearEnd().equals(Optional.of(e.taxYearEnd())))
                                .orElse(outer);
                        rowsById.put(c.getId(), row);
                        var where = "%s %s %s".formatted(plan.name(), year.year(), c.getId());
                        heldToTheRow(broken, where, c, row);
                        carriedBackAsFiled(broken, where, row);
                        // The year's balance sheet, as a rework left it, is what the next year opens with.
                        if (lastSheet.containsKey(c.getId())
                                && !c.getOpening().findBalanceSheet().equals(Optional.of(lastSheet.get(c.getId())))) {
                            broken.add("%s: last year's balance sheet, asked %s, opened with %s"
                                    .formatted(
                                            where,
                                            lastSheet.get(c.getId()),
                                            c.getOpening().findBalanceSheet().orElse(null)));
                        }
                        c.findBalanceSheet().ifPresent(sheet -> lastSheet.put(c.getId(), sheet));
                        // A subsidiary wound up into its parent (s. 88(1)) passes it the losses still suspended as its
                        // winding-up begins, the parent's from then.
                        var corporation = getRequired(planned, c.getId());
                        Money suspendedBefore = planned.values().stream()
                                .filter(s -> parent(s, calendar, year.year())
                                        .filter(c.getId()::equals)
                                        .isPresent())
                                .map(s -> SuspendedLoss.total(getRequired(year.corporations(), s.getId())
                                        .nominal()
                                        .passedOnLosses()))
                                .reduce(
                                        last.containsKey(c.getId())
                                                ? SuspendedLoss.total(
                                                        last.get(c.getId()).suspendedAtYearEnd())
                                                : Money.ZERO,
                                        Money::plus)
                                .minus(SuspendedLoss.total(row.passedOnLosses()));
                        // The row's first and last days are the asked return's lines 060 and 061.
                        if (!c.findTaxYearStart().equals(Optional.of(row.taxYearStart()))
                                || !c.findTaxYearEnd().equals(Optional.of(row.taxYearEnd()))) {
                            broken.add("%s: its row's taxation year %s to %s, asked %s to %s"
                                    .formatted(
                                            where,
                                            row.taxYearStart(),
                                            row.taxYearEnd(),
                                            c.findTaxYearStart().orElse(null),
                                            c.findTaxYearEnd().orElse(null)));
                        }
                        var fromRow = fromRow(year.year(), c, row, last.get(c.getId()), suspendedBefore, corporation);
                        // Its losses carried forward are its parent's once it's wound up into it (s. 88(1.1), (1.2)).
                        if (parent(corporation, calendar, year.year()).isPresent()
                                && closesDay.containsKey(c.getId())
                                && closesDay.get(c.getId()).isBefore(row.taxYearStart())) {
                            fromRow = fromRow.withOpening(fromRow.getOpening()
                                    .withNetCapitalLosses(Map.of())
                                    .withNonCapitalLosses(Money.ZERO));
                        }
                        // What its subsidiaries wound up into it last year passed it (s. 88(1.1), (1.2)), worked
                        // here from each one's own return up the chain, not read from the opening the calculator wrote:
                        // its opening's rows carry them (Schedule 4 lines 105 and 205), its own pools not, but for
                        // those its own return deducted in the year of receipt.
                        var expected = new ArrayList<Opening.WoundUpSubsidiary>();
                        // One itself wound up last year takes none of theirs: they pass on with its own (s. 88(1.1),
                        // (1.2)).
                        boolean closedLastYear = year.year().minusYears(1).equals(closes.get(c.getId()));
                        for (var s : request.getCorporations()) {
                            if (!closedLastYear && woundUpInto(s, c.getId(), calendar, closes, year.year(), last)) {
                                var losses = new TreeMap<Year, Money>();
                                var capitalLosses = new TreeMap<Year, Money>();
                                passedUp(
                                        s,
                                        request.getCorporations(),
                                        calendar,
                                        closes,
                                        year.year(),
                                        last,
                                        losses,
                                        capitalLosses);
                                // Keyed by the last day of its year ending in each calendar year, as the wind-up
                                // keeps them while every plan's corporation has one year end a calendar year.
                                var dated = new TreeMap<LocalDate, Money>();
                                losses.forEach((y, amount) -> dated.merge(
                                        corporation.taxYearEndingIn(y).end(), amount, Money::plus));
                                var capital = new TreeMap<LocalDate, Money>();
                                capitalLosses.forEach((y, amount) -> capital.merge(
                                        corporation.taxYearEndingIn(y).end(), amount, Money::plus));
                                // Those its return deducted in the year of receipt are in its own Schedule 4 instead.
                                var received = getRequired(last, c.getId()).tax().receivedOnWindingUp().stream()
                                        .filter(r -> r.subsidiary().equals(s.getId()))
                                        .findFirst();
                                if (received.isPresent()) {
                                    dated.keySet()
                                            .removeAll(received.get()
                                                    .nonCapitalLosses()
                                                    .keySet());
                                    received.get()
                                            .netCapitalLosses()
                                            .forEach(loss -> capital.remove(loss.lossYearEnd()));
                                }
                                expected.add(Opening.WoundUpSubsidiary.builder()
                                        .nonCapitalLosses(dated)
                                        .netCapitalLosses(capital)
                                        .build());
                            }
                        }
                        var given = fromRow.getOpening().getWoundUpSubsidiaries();
                        if (closedLastYear) {
                            // Its rows stay on its opening with their losses passed on (CorporationState.passLosses:
                            // the parent's for its years after the winding-up began, s. 88(1.1), (1.2)), so a
                            // subsidiary wound up into it is still named but carries no loss here, and its opening is
                            // its row's as it stands.
                            for (var g : given) {
                                if (!g.getNonCapitalLosses().isEmpty()
                                        || !g.getNetCapitalLosses().isEmpty()) {
                                    broken.add("%s: wound up last year, its opening's subsidiaries carry losses"
                                            .formatted(where));
                                }
                            }
                        } else if (given.size() != expected.size()) {
                            broken.add("%s: %d subsidiaries wound up into it last year, its opening gives %d"
                                    .formatted(where, expected.size(), given.size()));
                        } else if (!expected.isEmpty()) {
                            var rows = new ArrayList<Opening.WoundUpSubsidiary>();
                            for (int k = 0; k < given.size(); k++) {
                                rows.add(given.get(k).toBuilder()
                                        .nonCapitalLosses(expected.get(k).getNonCapitalLosses())
                                        .netCapitalLosses(expected.get(k).getNetCapitalLosses())
                                        .build());
                            }
                            var opening = fromRow.getOpening();
                            fromRow = fromRow.withOpening(opening.toBuilder()
                                    .woundUpSubsidiaries(rows)
                                    .build());
                        }
                        corporations.add(fromRow);
                    }
                    var asked = internal.toBuilder().corporations(corporations).build();
                    var calculated = calculator.calculate(asked).corporations();
                    var nextYearLimits = calculator
                            .calculate(asked.withCorporations(asked.getCorporations().stream()
                                    .map(c -> {
                                        var row = rowsById.get(c.getId());
                                        boolean closesByEnd = closesDay.containsKey(c.getId())
                                                && (row != null
                                                        ? !closesDay
                                                                .get(c.getId())
                                                                .isAfter(row.taxYearEnd())
                                                        : !closes.get(c.getId()).isAfter(year.year()));
                                        return closesByEnd
                                                ? c.withAssociatedGroup(null)
                                                        .withOutsideAssociates(null)
                                                        .withFirstYearBusinessLimit(null)
                                                : c;
                                    })
                                    .toList()))
                            .corporations();
                    for (var c : internal.getCorporations()) {
                        if (!rowsById.containsKey(c.getId())) {
                            continue;
                        }
                        var outer = getRequired(year.corporations(), c.getId()).nominal();
                        var row = getRequired(rowsById, c.getId());
                        // A corporation closing by the taxation year's end has no next year to grind a limit for.
                        boolean closesNow = closesDay.containsKey(c.getId())
                                && !closesDay.get(c.getId()).isAfter(row.taxYearEnd());
                        var tax = getRequired(calculated, c.getId())
                                .withNextYearBusinessLimit(
                                        closesNow
                                                ? Money.ZERO
                                                : getRequired(nextYearLimits, c.getId())
                                                        .nextYearBusinessLimit());
                        // A year reworked since (the next year's reassessed tax) keeps the payments it was filed with.
                        CorporateYear following = row.taxYearEnd().equals(outer.taxYearEnd())
                                ? (next.containsKey(c.getId())
                                        ? next.get(c.getId())
                                                .nominal()
                                                .findEarlierYear()
                                                .orElse(next.get(c.getId()).nominal())
                                        : null)
                                : outer;
                        boolean reworked =
                                following != null && !following.reassessedTax().isZero();
                        checked++;
                        compare(
                                broken,
                                "%s %s %s tax".formatted(plan.name(), year.year(), c.getId()),
                                tree(row.tax(), reworked),
                                tree(tax, reworked));
                        last.put(c.getId(), row);
                    }
                }
            }
            tally.checked += checked;
        }

        /** Whether it closed last year wound up into the parent under s. 88(1), its last year's row known. */
        private boolean woundUpInto(
                Corporation subsidiary,
                CorporationId parent,
                ProjectionEngine.PlanCalendar calendar,
                Map<CorporationId, Year> closes,
                Year year,
                Map<CorporationId, CorporateYear> last) {
            return parent(subsidiary, calendar, year).filter(parent::equals).isPresent()
                    && last.containsKey(subsidiary.getId())
                    && year.minusYears(1).equals(closes.get(subsidiary.getId()));
        }

        /**
         * The losses its winding-up passes to its parent, each by its loss year's calendar year: its own carried forward
         * from its last return (Schedule 4's closings, the net capital losses at their rates) and, up the chain, those
         * its own subsidiaries wound up into it in the same year passed it.
         */
        private void passedUp(
                Corporation subsidiary,
                List<Corporation> corporations,
                ProjectionEngine.PlanCalendar calendar,
                Map<CorporationId, Year> closes,
                Year year,
                Map<CorporationId, CorporateYear> last,
                Map<Year, Money> nonCapital,
                Map<Year, Money> netCapital) {
            var tax = getRequired(last, subsidiary.getId()).tax();
            tax.nonCapitalLossesByYear().forEach((y, amount) -> nonCapital.merge(Year.from(y), amount, Money::plus));
            tax.netCapitalLosses().forEach((y, amount) -> netCapital.merge(Year.from(y), amount, Money::plus));
            for (var below : corporations) {
                if (woundUpInto(below, subsidiary.getId(), calendar, closes, year, last)) {
                    passedUp(below, corporations, calendar, closes, year, last, nonCapital, netCapital);
                }
            }
        }

        /**
         * The corporation it's wound up into under s. 88(1): for one closing, as immediately before its winding-up
         * (ParentCorporation.atClosing, the day before its last, its shares a holder wound up before it passed on held
         * by that holder's parent, s. 88(1)(a)); else as at {@code year}.
         */
        private Optional<CorporationId> parent(
                Corporation corporation, ProjectionEngine.PlanCalendar calendar, Year year) {
            var corporations = calendar.normalized().getCorporations();
            var normalized = corporations.stream()
                    .filter(c -> c.getId().equals(corporation.getId()))
                    .findFirst()
                    .orElseThrow();
            var associations = Associations.of(associationCalculator, corporations, calendar.events());
            var windingsUp = Shareholders.of(
                    calendar.normalized().getTrusts(), corporations, calendar.events(), SharesAtDeaths.NONE);
            return calendar.events()
                    .findClosing(corporation.getId())
                    .map(day -> ParentCorporation.atClosing(normalized, windingsUp, associations, day))
                    .orElseGet(() -> ParentCorporation.find(
                            normalized,
                            parent -> associations.notAtArmsLengthPersons(parent, TaxYear.calendar(year)),
                            year));
        }

        /**
         * The year's request as the row reports it (its days, lines 060 and 061, among them), the rest as the
         * projection asked: its association among them, the year's from the shareholdings (Associations, ITA s. 256),
         * which no row reports.
         *
         * @param suspendedBefore the losses suspended as the year starts, and those its subsidiaries' winding-up passed
         *     to it in the year, less those its own passed to its parent
         */
        private static CorporateTaxYear fromRow(
                Year year,
                CorporateTaxYear asked,
                CorporateYear row,
                @Nullable CorporateYear last,
                Money suspendedBefore,
                Corporation planned) {
            var paid = row.dividendsPaid().toPeople().plus(row.dividendsPaid().toCorporations());
            // The return takes the eligible dividends as designated, the parts elected non-eligible among them (line
            // 150), and the election (line 180); the row pays those parts as non-eligible (s. 185.1(2)(b)).
            Money elected = row.tax().schedule55().elected();
            return asked.toBuilder()
                    // Its taxation year's days as the row reports them (T2 lines 060, 061).
                    .taxYearStart(row.taxYearStart())
                    .taxYearEnd(row.taxYearEnd())
                    .activeBusinessIncome(row.activeBusinessIncome())
                    .donations(row.householdExpenses().donations())
                    // The statements' gain or loss on disposal, which the row doesn't report but in Schedule 1: as
                    // filed (each loss in full when sold, before s. 40(3.4) and s. 112(3)(b)).
                    .gainOnDisposalOfAssets(asked.findGainOnDisposalOfAssets().orElse(null))
                    .lossOnDisposalOfAssets(asked.findLossOnDisposalOfAssets().orElse(null))
                    .investmentIncome(asked.getInvestmentIncome().toBuilder()
                            .capitalGains(row.realizedGain()
                                    .plus(row.capitalGainDistributions())
                                    .plus(row.harvestedGain())
                                    .minus(row.harvestedLoss())
                                    .plus(row.rebalancedGain())
                                    .plus(SuspendedLoss.total(row.suspendedAtYearEnd()))
                                    .minus(suspendedBefore)
                                    // Its sales' losses as s. 112(3)(b) deems them, less the dividends on the shares.
                                    .plus(Objects.requireNonNullElse(row.lessDividendsReceived(), Money.ZERO))
                                    .plus(row.findSharesGainOrLoss().orElse(Money.ZERO))
                                    .plus(row.realEstateCapitalGains()))
                            .build())
                    .dividendsPaid(paid.toBuilder()
                            .eligible(paid.eligible().plus(elected))
                            .nonEligible(paid.nonEligible().minus(elected))
                            .build())
                    .excessiveDesignationElected(elected)
                    .receivedOnWindingUp(asked.getReceivedOnWindingUp())
                    .opening(last == null ? planOpening(planned, row) : opening(year, asked.getOpening(), last, row))
                    .build();
        }

        /**
         * The plan's opening; {@code precedingCalendarYear} is kept only when the first taxation year starts after
         * January 1 of the calendar year it ends in.
         */
        private static @Nullable Opening planOpening(Corporation planned, CorporateYear row) {
            // None for a corporation the plan gives no opening: its first year has no preceding year (s. 157(1.2)).
            var opening = planned.findOpening().orElse(null);
            if (opening == null) {
                return null;
            }
            boolean sameCalendarYear =
                    Year.from(row.taxYearStart().minusDays(1)).equals(Year.from(row.taxYearEnd()));
            if (!sameCalendarYear) {
                opening = opening.withPrecedingCalendarYear(null);
            }
            return opening;
        }

        /**
         * What last year's row carries into this year: its pools as they closed (the GRIP and RDTOH before last year's
         * eligible dividends and refund, which this year's return takes off), its losses and gifts carried forward (its
         * return's, with a carry-back filed in it), its tax owing with what this year reassessed of it, its Part I tax
         * (none once it's closed) and taxable income, and whether it claimed the small business deduction. Its tax
         * owing is last year's with what this year's January rework assessed: its own return's change, the refund it
         * took back of last year's losses carried back (lossCarryBackRefundRepaid, last year's carry-back being as it
         * stands now), and the notices a payer's carry-back of last year it cut brings (reassessedByPayers by last
         * year's loss).
         */
        private static Opening opening(Year year, Opening asked, CorporateYear last, CorporateYear row) {
            boolean closed = row.closed();
            var tax = last.tax();
            var carriedBack = last.lossCarryBackReductions();
            Money eligibleRefund = tax.eligibleRdtoh().reductions();
            Money nonEligibleRefund = tax.nonEligibleRdtoh().reductions();
            var paid = last.dividendsPaid();
            return asked.toBuilder()
                    .notional(asked.getNotional().toBuilder()
                            .grip(tax.grip().closing())
                            .eligibleRdtoh(tax.eligibleRdtoh()
                                    .closing()
                                    .plus(eligibleRefund)
                                    .minus(carriedBack == null ? Money.ZERO : carriedBack.eligibleRdtoh()))
                            .nonEligibleRdtoh(tax.nonEligibleRdtoh()
                                    .closing()
                                    .plus(nonEligibleRefund)
                                    .minus(carriedBack == null ? Money.ZERO : carriedBack.nonEligibleRdtoh()))
                            .cda(tax.cda().closing())
                            .build())
                    // Schedule 53 line 300, in dollars.
                    .eligibleDividendsPaid(paid.toPeople()
                            .eligible()
                            .plus(paid.toCorporations().eligible())
                            .roundedToDollar())
                    .dividendRefundFromEligibleRdtoh(eligibleRefund)
                    .dividendRefundFromNonEligibleRdtoh(nonEligibleRefund)
                    .adjustedAggregateInvestmentIncome(tax.adjustedAggregateInvestmentIncome())
                    .netCapitalLosses(tax.netCapitalLosses())
                    .nonCapitalLosses(tax.nonCapitalLosses())
                    .donations(tax.donationsCarriedForward())
                    .taxOwing(last.taxOwing()
                            .plus(row.reassessedTax())
                            .plus(last.lossCarryBackRefundRepaid())
                            .plus(row.reassessedByPayers().stream()
                                    .filter(r -> Year.from(r.lossYear()).equals(year.minusYears(1)))
                                    .map(CorporateYear.Reassessment::balance)
                                    .collect(Money.summing())))
                    .federalTax(closed ? Money.ZERO : tax.nextOpening().getFederalTax())
                    .provincialTax(closed ? Money.ZERO : tax.nextOpening().getProvincialTax())
                    .taxableIncome(tax.nextOpening().findTaxableIncome().orElseThrow())
                    .businessLimit(tax.nextOpening().findBusinessLimit().orElse(null))
                    .smallBusinessDeductionClaimed(
                            tax.federal().smallBusinessDeduction().isPositive())
                    .build();
        }

        /**
         * What the projection asked that the row doesn't report, held to the row's totals: its investment income (its
         * portfolio's, its T5 slips' box 13, its cash's and its shareholders' and plan corporations' interest) and the
         * dividends it received (its accounts' and corporations'), its meals and entertainment, and the insurance's CDA
         * credit within the proceeds.
         */
        private static void heldToTheRow(List<String> broken, String where, CorporateTaxYear asked, CorporateYear row) {
            var income = asked.getInvestmentIncome();
            var received = asked.getDividendsReceived().stream()
                    .map(TaxableDividendReceived::getDividends)
                    .reduce(Dividends.NONE, Dividends::plus);
            var shareholders = row.interestFromShareholders();
            Money fromShareholders = shareholders == null ? Money.ZERO : shareholders;
            var corporations = row.interestFromCorporations();
            Money fromCorporations = corporations == null ? Money.ZERO : corporations;
            check(
                    broken,
                    where + ": investment income and dividends received",
                    income.getInterest()
                            .plus(asked.getSlipInterest())
                            .plus(income.getForeignNonBusinessIncome())
                            .plus(received.eligible())
                            .plus(received.nonEligible()),
                    row.investmentIncome()
                            .plus(row.cashInterest())
                            .plus(fromShareholders)
                            .plus(fromCorporations)
                            .plus(row.dividendsReceived().eligible())
                            .plus(row.dividendsReceived().nonEligible()));
            check(
                    broken,
                    where + ": capital dividends received",
                    received.capital(),
                    row.dividendsReceived().capital());
            Money askedMeals = asked.getMealsAndEntertainment()
                    .plus(income.getMealsAndEntertainment())
                    .plus(asked.getLongHaulTruckDriverMeals());
            Money householdMeals = row.householdExpenses().mealsAndEntertainment();
            // Running costs with a meals category also enter askedMeals while row.runningCosts() reports them whole.
            if (askedMeals.compareTo(householdMeals) < 0
                    || (!row.runningCosts().isPositive() && !askedMeals.equals(householdMeals))) {
                broken.add(where + ": meals and entertainment: asked " + askedMeals + ", reported " + householdMeals);
            }
            check(
                    broken,
                    where + ": life insurance proceeds",
                    Money.sum(asked.getLifeInsurance().stream()
                            .map(CorporateLifeInsurance::getProceeds)
                            .toList()),
                    row.insuranceProceeds());
        }

        /**
         * The losses the row carries back as its filed Schedule 4 asks them: to each of the three years before, its
         * non-capital loss on lines 901 to 903 and 911 to 913 (s. 111(1)(a)), its net capital loss (s. 111(1)(b)) on
         * 951 to 953 in full, at the law's inclusion rate in dollars, half up; none on any line where it carries none
         * back.
         */
        private static void carriedBackAsFiled(List<String> broken, String where, CorporateYear row) {
            var lines = row.tax().schedule4();
            var nonCapital = lines.nonCapital();
            var capital = lines.capital();
            var filedNonCapital = List.of(
                    nonCapital.carryBackToFirstYear().plus(nonCapital.carryBackForPartIVToFirstYear()),
                    nonCapital.carryBackToSecondYear().plus(nonCapital.carryBackForPartIVToSecondYear()),
                    nonCapital.carryBackToThirdYear().plus(nonCapital.carryBackForPartIVToThirdYear()));
            var filedCapital = List.of(
                    capital.carryBackToFirstYear(), capital.carryBackToSecondYear(), capital.carryBackToThirdYear());
            var carried = row.lossCarryBack();
            LocalDate firstPriorEnd = row.taxYearStart().minusDays(1);
            for (int back = 1; back <= 3; back++) {
                LocalDate to = TaxYear.sameDayIn(Year.from(firstPriorEnd).minusYears(back - 1), firstPriorEnd);
                Money nonCapitalLoss = carried == null
                        ? Money.ZERO
                        : carried.nonCapitalLosses().getOrDefault(to, Money.ZERO);
                check(
                        broken,
                        where + ": non-capital loss carried back to " + to + ", lines 90" + back + " and 91" + back,
                        nonCapitalLoss.roundedToDollar(),
                        filedNonCapital.get(back - 1));
                Money netCapitalLoss = carried == null
                        ? Money.ZERO
                        : carried.netCapitalLosses().getOrDefault(to, Money.ZERO);
                check(
                        broken,
                        where + ": net capital loss carried back to " + to + " in full, line 95" + back,
                        netCapitalLoss
                                .dividedBy(row.tax().lawInclusionRate())
                                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP),
                        filedCapital.get(back - 1));
            }
        }

        private static void check(List<String> broken, String what, Money asked, Money reported) {
            if (asked.minus(reported).abs().isPositive()) {
                broken.add("%s: asked %s, reported %s".formatted(what, asked, reported));
            }
        }

        /**
         * The tax as the row writes it (no id, name or warnings), without its payments for a year reworked since, nor
         * the balance owing its next opening carries from them.
         */
        private static JsonNode tree(CorporateTax tax, boolean reworked) {
            ObjectNode tree = Json.mapper().valueToTree(tax);
            tree.remove(List.of("id", "name", "warnings"));
            if (reworked) {
                tree.remove("payments");
                ((ObjectNode) tree.path("nextOpening")).remove(List.of("taxOwing", "taxOwingDue"));
            }
            return tree;
        }

        /**
         * Every amount to the cent (one the JSON leaves out is zero), every other value the same.
         */
        private static void compare(List<String> broken, String where, JsonNode reported, JsonNode calculated) {
            if (reported.isObject() || calculated.isObject()) {
                var names = new TreeSet<String>();
                names.addAll(reported.propertyNames());
                names.addAll(calculated.propertyNames());
                for (var name : names) {
                    compare(broken, where + "." + name, reported.path(name), calculated.path(name));
                }
            } else if (reported.isNumber() || calculated.isNumber()) {
                BigDecimal r = reported.isNumber() ? reported.decimalValue() : BigDecimal.ZERO;
                BigDecimal c = calculated.isNumber() ? calculated.decimalValue() : BigDecimal.ZERO;
                if (r.subtract(c).signum() != 0) {
                    broken.add("%s: reported %s, calculated %s".formatted(where, r, c));
                }
            } else if (!reported.equals(calculated)) {
                broken.add("%s: reported %s, calculated %s".formatted(where, reported, calculated));
            }
        }
    }

    static void check(List<String> broken, String what, BigDecimal reported, BigDecimal expected) {
        if (reported.compareTo(expected) != 0) {
            broken.add("%s %s, expected %s".formatted(what, reported, expected));
        }
    }

    /** Each corporation's nominal rows of {@code year} in chronological order (an {@code earlierYear} before its row). */
    static List<Map.Entry<String, JsonNode>> corporateRows(JsonNode year) {
        var rows = new ArrayList<Map.Entry<String, JsonNode>>();
        for (var corporation : year.path("corporations").properties()) {
            var nominal = corporation.getValue().path("nominal");
            if (nominal.has("earlierYear") && !nominal.path("earlierYear").isNull()) {
                rows.add(Map.entry(corporation.getKey(), nominal.path("earlierYear")));
            }
            rows.add(Map.entry(corporation.getKey(), nominal));
        }
        return rows;
    }

    /** The corporation's rows of a calendar year in chronological order (an {@code earlierYear} before its row). */
    private static List<CorporateYear> corporateRows(CorporateYear row) {
        return row.findEarlierYear().map(earlier -> List.of(earlier, row)).orElseGet(() -> List.of(row));
    }

    static String yearOf(JsonNode year) {
        return year.path("year").asString();
    }

    static BigDecimal amount(JsonNode node, String field) {
        return node.has(field) ? node.get(field).decimalValue() : BigDecimal.ZERO;
    }

    private static Set<String> personIds(Plan plan) {
        var ids = new TreeSet<String>();
        plan.projectionRequest().getTaxpayers().forEach(p -> ids.add(p.getId().value()));
        plan.projectionRequest().getDependants().forEach(d -> ids.add(d.getId().value()));
        return ids;
    }
}
