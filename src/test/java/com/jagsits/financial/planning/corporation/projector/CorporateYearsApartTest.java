package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyTestUtils;
import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationTestUtils;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.hst.HstTestUtils;
import com.jagsits.financial.payroll.PayrollTestUtils;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.account.SharedAccountTestUtils;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.CorporationModelTestUtils;
import com.jagsits.financial.planning.corporation.model.CorporationNormalizer;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoan;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The corporations' years run apart from the household (CorporateProjector.project), and in step with it
 * (CorporateProjector.start, driven as LockstepFunding drives it): each by its own year end, its first the one holding
 * the plan's start, a row in each calendar year one of its years ends in (lines 060 and 061 its
 * year's), the calendar year's cohorts closed in the order of their last days. Built below the endpoint here to test
 * the projector directly on normalized corporations with a June 30 year end.
 */
class CorporateYearsApartTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");
    private static final LocalDate JANUARY_1_2026 = LocalDate.parse("2026-01-01");
    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final LocalDate MARCH_15_2026 = LocalDate.parse("2026-03-15");
    private static final LocalDate OCTOBER_15_2026 = LocalDate.parse("2026-10-15");

    /**
     * $10,000 of cash earning 2% (its interest some investment income, so its pools aren't all nil), $120,000 a year.
     */
    private static final String HOLDCO_JSON = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "businessIncome": {"amount": {"_type": "FIXED", "value": 120000}},
              "accounts": [
                {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                 "balance": 10000, "minimumBalance": 0, "annualReturnRate": 0.02}
              ]
            }
            """;

    private static final String OPCO_JSON = """
            {
              "id": "opco",
              "name": "OpCo",
              "businessIncome": {"amount": {"_type": "FIXED", "value": 80000}},
              "shareClasses": [{"id": "common", "_type": "COMMON"}],
              "accounts": [
                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                 "balance": 5000, "minimumBalance": 0, "annualReturnRate": 0.02}
              ]
            }
            """;

    /** $20,000 of non-eligible RDTOH from its last return, $200,000 of cash earning nothing, $80,000 a year. */
    private static final String OPCO_WITH_RDTOH_JSON = """
            {
              "id": "opco",
              "name": "OpCo",
              "businessIncome": {"amount": {"_type": "FIXED", "value": 80000}},
              "shareClasses": [{"id": "common", "_type": "COMMON"}],
              "opening": {"notional": {"nonEligibleRdtoh": 20000}},
              "accounts": [
                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                 "balance": 200000, "minimumBalance": 0, "annualReturnRate": 0}
              ]
            }
            """;

    /** $300,000 a year of business income: HoldCo's and OpCo's in the groups across year ends. */
    private static final String HOLDCO_300_JSON = HOLDCO_JSON.replace("120000", "300000");

    private static final String OPCO_300_JSON = OPCO_JSON.replace("80000", "300000");

    private static final Assumptions ASSUMPTIONS = Assumptions.builder()
            .inflationRate(Rate.ZERO)
            .wageGrowthRate(Rate.ZERO)
            .shelterRate(Rate.ZERO)
            .indexationRate(Rate.ZERO)
            .build();

    /** The household's funding order names no pools. */
    private static final FundingDividendPools NO_POOLS = new FundingDividendPools() {
        @Override
        public List<List<DividendPool>> of(CorporationId corporationId, Year year) {
            return List.of();
        }

        @Override
        public List<List<DividendPool>> topUps(CorporationId corporationId) {
            return List.of();
        }
    };

    private final CorporateTaxCalculator corporateTaxCalculator = CorporateTaxTestUtils.calculator();
    private final AssociationCalculator associationCalculator = AssociationTestUtils.calculator();
    private final CapitalPropertyCalculator capitalProperty = CapitalPropertyTestUtils.calculator();
    private final CorporationNormalizer corporationNormalizer = CorporationModelTestUtils.normalizer();
    private final AccountNormalizer accountNormalizer = SharedAccountTestUtils.normalizer();
    private final CorporateProjector projector = new CorporateProjectorBeanConfig()
            .corporateProjector(
                    corporateTaxCalculator,
                    CorporateTaxTestUtils.rules(),
                    CapitalPropertyTestUtils.rules(),
                    HstTestUtils.calculator(),
                    PayrollTestUtils.calculator());

    /**
     * A June 30 HoldCo alone, the plan January 1, 2026 to December 31, 2028: its first year July 1, 2025 to June 30,
     * 2026 (Corporation.taxYearContaining), run from the plan's start; then July 1, 2026 to June 30, 2027 and July 1,
     * 2027 to June 30, 2028, a row each in 2026, 2027 and 2028. Its cash and its pools each open where the last row
     * closed. An expense of $1,000 on October 15, 2026, given with 2026's flows, falls in the year ending June 30,
     * 2027: carried to its close, it's 2027's row's and not 2026's.
     *
     * <p>Its $120,000 a year accrues by days, each calendar year's amount over that year's days
     * (BusinessAccruals.accrual):
     * <ul>
     * <li>2026's row: the plan's January 1 to June 30, 2026, 181 days of 365: 120,000 × 181 / 365 = 59,506.849 →
     *     $59,506.85 booked (its business income). The year's July 1 to December 31, 2025, before the plan, accrues on
     *     the return alone (BusinessAccruals.beforeStart: undated income is the fiscal year's whole): 120,000 × 184 /
     *     365 = 60,493.151 → $60,493.15, so its active business income is the year's $120,000.00.</li>
     * <li>2027's row: 120,000 × 184 / 365 + 120,000 × 181 / 365 = $120,000.00 booked; less the $1,000 expense, an
     *     active business income of $119,000.00.</li>
     * <li>2028's row, February 29, 2028 among its days: 120,000 × 184 / 365 + 120,000 × 182 / 366 = 60,493.1507 +
     *     59,672.1311 = 120,165.2818 → $120,165.28, its active business income the same.</li>
     * </ul>
     */
    @Test
    void aJune30HoldCoAloneHasARowForEachYearEndingInTheCalendarYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var expense = expense(LocalDate.parse("2026-10-15"));

        var years = run(JANUARY_1_2026, List.of(holdco), List.of(expense)).years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        var rows = years.stream().map(y -> row(y, HOLDCO)).toList();
        assertThat(rows)
                .extracting(CorporateYear::taxYearStart, CorporateYear::taxYearEnd)
                .containsExactly(
                        tuple(LocalDate.parse("2025-07-01"), LocalDate.parse("2026-06-30")),
                        tuple(LocalDate.parse("2026-07-01"), LocalDate.parse("2027-06-30")),
                        tuple(LocalDate.parse("2027-07-01"), LocalDate.parse("2028-06-30")));
        assertThat(rows.getFirst().openingCash()).isEqualTo(Money.of(10_000));
        for (int i = 1; i < rows.size(); i++) {
            assertThat(rows.get(i).openingCash())
                    .as("%s's opening cash", years.get(i).year())
                    .isEqualTo(rows.get(i - 1).cash());
            assertThat(opening(years.get(i), HOLDCO))
                    .as("%s's opening pools", years.get(i).year())
                    .isEqualTo(rows.get(i - 1).nextOpening().getNotional());
        }
        assertThat(rows)
                .extracting(CorporateYear::businessIncome)
                .containsExactly(Money.of("59506.85"), Money.of("120000.00"), Money.of("120165.28"));
        assertThat(rows)
                .extracting(CorporateYear::activeBusinessIncome)
                .containsExactly(Money.of("120000.00"), Money.of("119000.00"), Money.of("120165.28"));
        assertThat(years.get(0).booked().getOrDefault(HOLDCO, List.of())).noneMatch(CorporateYearsApartTest::isExpense);
        assertThat(years.get(1).booked().get(HOLDCO)).anyMatch(CorporateYearsApartTest::isExpense);
    }

    /**
     * The same June 30 HoldCo in step with the household (M3a), driven as LockstepFunding drives it: 2026 starts with
     * its year ending June 30, 2026 open, the first to end (nextLastDay); the household's first day after it, July 2,
     * closes it (closeBefore, after June 30's draws: the household draws none on HoldCo here, so nothing of its year's
     * segment is left to freeze, M3b) and opens the next at once, July 1, 2026 to June 30, 2027, whose quote on July 2
     * reads it (a CDA nil at its opening and on the day: no gain, no capital dividend received, so $0.00 below it); a
     * day of the closed year throws. 2026's end assembles the row of the year that ended June 30, 2026, and carries the
     * October 15 expense to the open year; 2027 starts with that year still open (not replaced) and closes it on July
     * 2, 2027, 2027's end assembling its row.
     *
     * <p>Each row is the one run apart from the household gives (the rounds going on from the run advanced as the
     * household's days went, as they do for a December 31 year): so its business income $59,506.85 and active business
     * income $120,000.00 in 2026's row and $120,000.00 and $119,000.00 in 2027's (worked in
     * aJune30HoldCoAloneHasARowForEachYearEndingInTheCalendarYear), and 2027's opening cash 2026's row's closing cash.
     */
    @Test
    void aJune30HoldCoInStepClosesItsYearOnTheHouseholdsFirstDayAfterIt() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var expense = expense(LocalDate.parse("2026-10-15"));
        var apart = run(JANUARY_1_2026, List.of(holdco), List.of(expense)).years();
        var simulation = inStep(JANUARY_1_2026, List.of(holdco));
        var july2 = LocalDate.parse("2026-07-02");

        simulation.startHouseholdYear(Year.of(2026), List.of(expense));
        assertThat(simulation.nextLastDay()).isEqualTo(LocalDate.parse("2026-06-30"));
        simulation.advance(LocalDate.parse("2026-02-02"), List.of(), Set.of());
        simulation.advance(LocalDate.parse("2026-06-01"), List.of(), Set.of());
        assertThat(simulation.closeBefore(july2, List.of(), Set.of(), LoansNotRepaid.NONE))
                .containsExactly(entry(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30)));
        assertThat(simulation.nextLastDay()).isEqualTo(LocalDate.parse("2027-06-30"));
        simulation.advance(july2, List.of(), Set.of());
        var below = simulation.cdaBelowOpening(HOLDCO, july2, List.of(), Money.ZERO);
        assertThat(below).isNotNull();
        assertThat(requireNonNull(below).isZero()).isTrue();
        assertThat(simulation.netAssetsOn(HOLDCO, july2, List.of())).isNotNull();
        var june30 = LocalDate.parse("2026-06-30");
        assertThatThrownBy(() -> simulation.cdaBelowOpening(HOLDCO, june30, List.of(), Money.ZERO))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("is closed");
        simulation.advance(LocalDate.parse("2026-11-02"), List.of(expense), Set.of());
        var first = simulation.yearEnded(Year.of(2026), List.of(expense), LoansNotRepaid.NONE);

        simulation.startHouseholdYear(Year.of(2027), List.of());
        assertThat(simulation.nextLastDay()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(simulation.closeBefore(LocalDate.parse("2027-07-02"), List.of(), Set.of(), LoansNotRepaid.NONE))
                .containsExactly(entry(HOLDCO, TaxYear.endingIn(Year.of(2027), JUNE_30)));
        var second = simulation.yearEnded(Year.of(2027), List.of(), LoansNotRepaid.NONE);

        var rows = List.of(row(first, HOLDCO), row(second, HOLDCO));
        assertThat(first.corporations()).containsOnlyKeys(HOLDCO);
        assertThat(rows)
                .extracting(CorporateYear::taxYearStart, CorporateYear::taxYearEnd)
                .containsExactly(
                        tuple(LocalDate.parse("2025-07-01"), LocalDate.parse("2026-06-30")),
                        tuple(LocalDate.parse("2026-07-01"), LocalDate.parse("2027-06-30")));
        assertThat(rows)
                .extracting(CorporateYear::businessIncome)
                .containsExactly(Money.of("59506.85"), Money.of("120000.00"));
        assertThat(rows)
                .extracting(CorporateYear::activeBusinessIncome)
                .containsExactly(Money.of("120000.00"), Money.of("119000.00"));
        assertThat(rows.get(1).openingCash()).isEqualTo(rows.get(0).cash());
        assertThat(first.booked().getOrDefault(HOLDCO, List.of())).noneMatch(CorporateYearsApartTest::isExpense);
        assertThat(second.booked().get(HOLDCO)).anyMatch(CorporateYearsApartTest::isExpense);
        for (int i = 0; i < rows.size(); i++) {
            assertThat(rows.get(i))
                    .as("%s's row", apart.get(i).year())
                    .usingRecursiveComparison()
                    .isEqualTo(row(apart.get(i), HOLDCO));
        }
    }

    /**
     * The June 30 HoldCo in step, its cash earning nothing (so its income is its business's alone), valued on December
     * 31, 2026 inside its year July 1, 2026 to June 30, 2027 (V1; Owner's question 2): 2026's row is still the year
     * that ended June 30, 2026, and the year's December 31 (atYearEnd) has HoldCo as it stood that day.
     *
     * <p>Traced by hand, not run:
     * <ul>
     * <li>The valued year is July 1 to December 31, 2026 (lines 060 and 061), 184 days. It opens with the cash the
     *     year ended June 30, 2026 closed with.</li>
     * <li>Its business income: 120,000 × 184 / 365 = 60,493.1507 → $60,493.15 (BusinessAccruals.accrual, 2026's amount
     *     over 2026's days); less the $1,000 expense of October 15, an active business income of $59,493.15.</li>
     * <li>The tax a year ending December 31 owes on it: the business limit for 184 days, 500,000 × 184 / 365 =
     *     $252,054.79, covers it all, so 9% federal (38% less the 10% abatement and the 19% small business deduction)
     *     and 2.2% Ontario (from July 1, 2026): 59,493.15 × 11.2% = 6,663.2328 → $6,663.23, within a dollar for the
     *     lines the return rounds.</li>
     * <li>Its net assets that day: its cash less that tax as far as the instalments the run paid by December 31
     *     didn't pay it (the row's tax owing and instalments owing: the tax less the year's instalments paid); it has
     *     no investments and owes nothing else.</li>
     * <li>The calendar year's flows (calendarBooked) are those dated in 2026 of both years: the October 15 expense
     *     among them, which the row's own flows (booked, the year ended June 30) don't hold.</li>
     * </ul>
     * The valuation runs a copy: the year ending June 30, 2027 then closes as it does run apart from the household.
     */
    @Test
    void aJune30HoldCoOpenOnDecember31IsValuedThatDay() {
        var holdco = juneThirty(corporation(HOLDCO_JSON.replace("0.02", "0"), ALEX, JANUARY_1_2026));
        var expense = expense(LocalDate.parse("2026-10-15"));
        var apart = run(JANUARY_1_2026, List.of(holdco), List.of(expense)).years();
        var simulation = inStep(JANUARY_1_2026, List.of(holdco));
        var july2 = LocalDate.parse("2026-07-02");

        simulation.startHouseholdYear(Year.of(2026), List.of(expense));
        assertThat(simulation.closeBefore(july2, List.of(), Set.of(), LoansNotRepaid.NONE))
                .containsExactly(entry(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30)));
        simulation.advance(july2, List.of(), Set.of());
        simulation.advance(LocalDate.parse("2026-11-02"), List.of(expense), Set.of());
        var first = simulation.yearEnded(Year.of(2026), List.of(expense), LoansNotRepaid.NONE);
        simulation.startHouseholdYear(Year.of(2027), List.of());
        simulation.closeBefore(LocalDate.parse("2027-07-02"), List.of(), Set.of(), LoansNotRepaid.NONE);
        var second = simulation.yearEnded(Year.of(2027), List.of(), LoansNotRepaid.NONE);

        var closed = row(first, HOLDCO);
        assertThat(closed.taxYearEnd()).isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(first.notValued()).isEmpty();
        assertThat(first.valued()).containsOnlyKeys(HOLDCO);
        var valued = row(first.atYearEnd(), HOLDCO);
        assertThat(valued).isSameAs(first.valued().get(HOLDCO).row());
        assertThat(valued.taxYearStart()).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(valued.taxYearEnd()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(valued.openingCash()).isEqualTo(closed.cash());
        assertThat(valued.businessIncome()).isEqualTo(Money.of("60493.15"));
        assertThat(valued.activeBusinessIncome()).isEqualTo(Money.of("59493.15"));
        Money tax = valued.tax().netTax();
        assertThat(tax.minus(Money.of("6663.23")).abs().isLessThan(Money.of(1)))
                .as("the valued year's tax %s", tax)
                .isTrue();
        assertThat(valued.taxOwing().plus(valued.taxInstalmentsOwing())).isEqualTo(tax.minus(valued.taxInstalments()));
        assertThat(valued.portfolio().isZero()).isTrue();
        assertThat(valued.netAssets())
                .isEqualTo(valued.cash().minus(valued.taxOwing()).minus(valued.taxInstalmentsOwing()));
        var asked = first.valued().get(HOLDCO).asked();
        assertThat(asked.findTaxYearStart()).contains(LocalDate.parse("2026-07-01"));
        assertThat(asked.findTaxYearEnd()).contains(LocalDate.parse("2026-12-31"));
        assertThat(asked.getOpening().getNotional())
                .isEqualTo(closed.nextOpening().getNotional());
        // Asked as a year ending December 31, 2026, the second ending in 2026: its years that ended in 2025 are the
        // return the year ended June 30, 2026 opened from (the plan's opening: no investment income), given beside
        // its last return's (s. 125(5.1)); alone, it names no group and gives no first year's limit (s. 125(5)(a)).
        assertThat(asked.getOpening().findPrecedingCalendarYear())
                .hasValueSatisfying(preceding -> assertThat(
                                preceding.getAdjustedAggregateInvestmentIncome().isZero())
                        .isTrue());
        assertThat(asked.findFirstYearBusinessLimit()).isEmpty();
        assertThat(first.booked().getOrDefault(HOLDCO, List.of())).noneMatch(CorporateYearsApartTest::isExpense);
        var calendar = first.calendarBooked().get(HOLDCO);
        assertThat(calendar).anyMatch(CorporateYearsApartTest::isExpense);
        assertThat(calendar).allMatch(f -> Year.from(f.date()).equals(Year.of(2026)));
        assertThat(row(second, HOLDCO))
                .as("the year ending June 30, 2027, valued on the way")
                .usingRecursiveComparison()
                .isEqualTo(row(apart.get(1), HOLDCO));
        // Apart from the household the open year is prepared on December 31, valued from a run of its own begun then,
        // and kept to its close: the same valuation.
        assertThat(apart.getFirst().notValued()).isEmpty();
        assertThat(row(apart.getFirst().atYearEnd(), HOLDCO))
                .as("valued apart from the household")
                .usingRecursiveComparison()
                .isEqualTo(valued);
    }

    /**
     * HoldCo's first taxation year in a plan starting September 1, 2026, July 1, 2026 to June 30, 2027, open on
     * December 31, 2026 with no row in the calendar year, isn't valued that day (V1c): asked as a taxation year ending
     * December 31, 2026, its last year (the plan's opening's, ended June 30, 2026) ended in the same calendar year, so
     * s. 125(5.1)(a)(iii) and (b) E read its years that ended in 2025, the year before the opening's, which the plan
     * doesn't hold. The year's December 31 throws when read; the plan runs on, and its year closes June 30, 2027.
     * Every year ending December 31, nothing is valued and the year's December 31 is the year itself (no call more:
     * each close is its valuation).
     */
    @Test
    void aFirstTaxationYearOpenedFromAReturnOfTheSameCalendarYearIsNotValuedOnItsDecember31() {
        var start = LocalDate.parse("2026-09-01");
        var withOpening = HOLDCO_JSON.replace("\"accounts\":", "\"opening\": {},\n  \"accounts\":");
        var holdco = juneThirty(corporation(withOpening, ALEX, start));

        var years = run(start, List.of(holdco), List.of()).years();

        var first = years.getFirst();
        assertThat(first.corporations()).isEmpty();
        assertThat(first.valued()).isEmpty();
        assertThat(first.notValued()).containsOnlyKeys(HOLDCO);
        assertThatThrownBy(first::atYearEnd)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("holdco")
                .hasMessageContaining("V1c");
        assertThatThrownBy(first::calendarBooked)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("V1c");
        // Its second December 31, inside the year July 1, 2027 to June 30, 2028, is valued: the year it closed on
        // June 30, 2027 opened from the plan's opening, whose figures are those of its years that ended in 2026.
        assertThat(years.get(1).notValued()).isEmpty();
        assertThat(years.get(1).valued()).containsOnlyKeys(HOLDCO);
        assertThat(requireNonNull(years.get(1).valued().get(HOLDCO))
                        .asked()
                        .getOpening()
                        .findPrecedingCalendarYear())
                .isPresent();

        var december = run(JANUARY_1_2026, List.of(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026)), List.of())
                .years();
        for (var year : december) {
            assertThat(year.valued()).isEmpty();
            assertThat(year.notValued()).isEmpty();
            assertThat(year.atYearEnd()).isSameAs(year);
            assertThat(year.calendarBooked()).isSameAs(year.booked());
        }
    }

    /**
     * A November 30 HoldCo, valued on December 31, 2026 with the tax of its year ended November 30, 2026 not yet due
     * (its balance-due day two or three months after its year end, s. 157(1)(b)): the valued row owes that balance with
     * the open year's own tax, and the valuation says which is which (lastYearsTaxOwing), so a wind-up from it takes
     * only the open year's as the year's own. Not run, traced by hand: the valued year is December 1 to December 31,
     * 2026, 31 days, its business income 120,000 × 31 / 365 = 10,191.78; last year's part is the closed row's tax
     * owing, none of it paid in December; the rest is the valued year's tax less its instalments paid.
     */
    @Test
    void lastYearsTaxUnpaidOnDecember31IsOwedInTheValuationAndToldApart() {
        var holdco = corporation(HOLDCO_JSON.replace("0.02", "0"), ALEX, JANUARY_1_2026)
                .withTaxYearEnd(MonthDay.parse("--11-30"));

        var first = run(JANUARY_1_2026, List.of(holdco), List.of()).years().getFirst();

        var closed = row(first, HOLDCO);
        assertThat(closed.taxYearEnd()).isEqualTo(LocalDate.parse("2026-11-30"));
        assertThat(closed.taxOwing().isPositive()).isTrue();
        assertThat(first.notValued()).isEmpty();
        var valuation = requireNonNull(first.valued().get(HOLDCO));
        var valued = valuation.row();
        assertThat(valued.taxYearStart()).isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(valued.taxYearEnd()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(valued.businessIncome()).isEqualTo(Money.of("10191.78"));
        assertThat(valuation.lastYearsTaxOwing()).isEqualTo(closed.taxOwing().plus(closed.taxInstalmentsOwing()));
        assertThat(valued.taxOwing().plus(valued.taxInstalmentsOwing()))
                .isEqualTo(valuation
                        .lastYearsTaxOwing()
                        .plus(valued.tax().netTax())
                        .minus(valued.taxInstalments()));
        assertThat(valued.netAssets())
                .isEqualTo(valued.cash().minus(valued.taxOwing()).minus(valued.taxInstalmentsOwing()));
    }

    /**
     * The household draws on the June 30 HoldCo $3,000 non-eligible on March 2, 2026 and $4,000 non-eligible on
     * September 1, 2026, each given the simulation as LockstepFunding gives it: March's before the close and with the
     * taxpayers' receipt of its year (receivedByPeople by taxation year), September's after it, carried to the year
     * ending June 30, 2027, its receipt given before that year's close in 2027. The year ending June 30, 2026's row
     * books and pays out March's dividend alone ($3,000 to people), the next year's September's alone ($4,000); Alex's
     * receipts on HoldCo's shares (s. 112(3)(a)) hold March's once the first year closes and September's once the
     * second does, never before. Structure where the figures are the draws themselves; the shortfalls per close
     * (drewShort) and HoldCo's capacity asked in February 2027 are LockstepFunding's, tested in LockstepFundingTest
     * (aYearClosingWithTheHouseholdsDividendsInItFreezesItsSegmentAndCloses,
     * aTaxationYearsCapacityTakesOffItsDeclaredDividendsOfTheNextHouseholdYear), what the household's 2027 takes off
     * it of 2026's draws EarlierDrawsTest's.
     */
    @Test
    void aJune30HoldCoInStepTakesEachDrawInItsOwnTaxationYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var simulation = inStep(JANUARY_1_2026, List.of(holdco));
        var march2 = LocalDate.parse("2026-03-02");
        var september1 = LocalDate.parse("2026-09-01");
        var march = drawn(march2, 3_000);
        var september = drawn(september1, 4_000);
        var inMarch = receipt(march2, 3_000);
        var inSeptember = receipt(september1, 4_000);
        var endingJune2026 = TaxYear.endingIn(Year.of(2026), JUNE_30);
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);

        simulation.startHouseholdYear(Year.of(2026), List.of());
        simulation.advance(LocalDate.parse("2026-04-01"), List.of(march), Set.of());
        simulation.receivedByPeople(HOLDCO, endingJune2026, List.of(inMarch));
        assertThat(simulation.closeBefore(LocalDate.parse("2026-07-02"), List.of(march), Set.of(), LoansNotRepaid.NONE))
                .containsExactly(entry(HOLDCO, endingJune2026));
        assertThat(simulation.receivedOnShares(HOLDCO)).containsExactly(inMarch);
        simulation.advance(LocalDate.parse("2026-10-01"), List.of(september), Set.of());
        var first = simulation.yearEnded(Year.of(2026), List.of(september), LoansNotRepaid.NONE);
        assertThat(simulation.receivedOnShares(HOLDCO)).containsExactly(inMarch);

        simulation.startHouseholdYear(Year.of(2027), List.of());
        simulation.receivedByPeople(HOLDCO, endingJune2027, List.of(inSeptember));
        assertThat(simulation.closeBefore(LocalDate.parse("2027-07-02"), List.of(), Set.of(), LoansNotRepaid.NONE))
                .containsExactly(entry(HOLDCO, endingJune2027));
        var second = simulation.yearEnded(Year.of(2027), List.of(), LoansNotRepaid.NONE);

        assertThat(simulation.receivedOnShares(HOLDCO)).containsExactly(inMarch, inSeptember);
        assertThat(row(first, HOLDCO).taxYearEnd()).isEqualTo(endingJune2026.end());
        assertThat(row(second, HOLDCO).taxYearEnd()).isEqualTo(endingJune2027.end());
        assertThat(row(first, HOLDCO).dividendsPaid().toPeople())
                .isEqualTo(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(3_000)));
        assertThat(row(second, HOLDCO).dividendsPaid().toPeople())
                .isEqualTo(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(4_000)));
        assertThat(first.booked().get(HOLDCO))
                .anyMatch(f -> f instanceof CorporateFlow.Dividend d && d.date().equals(march2))
                .noneMatch(
                        f -> f instanceof CorporateFlow.Dividend d && d.date().equals(september1));
        assertThat(second.booked().get(HOLDCO))
                .anyMatch(f -> f instanceof CorporateFlow.Dividend d && d.date().equals(september1))
                .noneMatch(
                        f -> f instanceof CorporateFlow.Dividend d && d.date().equals(march2));
    }

    /** The household's non-eligible draw on HoldCo that day, as LockstepFunding assembles it. */
    private static CorporateFlow.Dividend drawn(LocalDate day, long amount) {
        return CorporateFlow.Dividend.builder()
                .date(day)
                .amount(Money.of(amount))
                .corporationId(HOLDCO)
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.STRATEGY)
                .build();
    }

    /** Alex's part of that draw, as the household's books typed it. */
    private static DividendReceived receipt(LocalDate day, long amount) {
        return DividendReceived.builder()
                .personId(ALEX)
                .payerId(HOLDCO)
                .date(day)
                .dividends(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(amount)))
                .build();
    }

    /** The October 15, 2026 expense as booked (its funding may name the account it came from). */
    private static boolean isExpense(CorporateFlow flow) {
        return flow instanceof CorporateFlow.Expense e
                && e.date().equals(LocalDate.parse("2026-10-15"))
                && e.amount().equals(Money.of(1_000));
    }

    /**
     * With an unrelated December 31 OpCo beside it (held by Sam, HoldCo by Alex: neither associated with the other nor
     * connected), each calendar year closes two cohorts, HoldCo's June 30 then OpCo's December 31, each corporation's
     * rows its own years; OpCo's rows are what it gets run alone.
     */
    @Test
    void anUnrelatedDecember31OpCoBesideItRunsAsItDoesAlone() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_JSON, SAM, JANUARY_1_2026);

        var both = run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years();
        var alone = run(JANUARY_1_2026, List.of(opco), List.of()).years();

        assertThat(both).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        for (int i = 0; i < both.size(); i++) {
            var y = both.get(i).year();
            assertThat(both.get(i).corporations()).containsOnlyKeys(HOLDCO, OPCO);
            assertThat(row(both.get(i), HOLDCO).taxYearEnd()).isEqualTo(LocalDate.of(y.getValue(), 6, 30));
            assertThat(row(both.get(i), OPCO).taxYearStart()).isEqualTo(y.atDay(1));
            assertThat(row(both.get(i), OPCO).taxYearEnd()).isEqualTo(y.atMonthDay(MonthDay.parse("--12-31")));
            assertThat(row(both.get(i), OPCO))
                    .as("OpCo's %s", y)
                    .usingRecursiveComparison()
                    .isEqualTo(row(alone.get(i), OPCO));
        }
    }

    /**
     * The plan starting September 1, 2026, a June 30 HoldCo's first year is July 1, 2026 to June 30, 2027: none of its
     * years ends in 2026, which has no row of it; its first row is 2027's, its second 2028's.
     */
    @Test
    void aJune30HoldCoInAPlanStartingSeptember1HasNoRowInItsFirstCalendarYear() {
        var start = LocalDate.parse("2026-09-01");
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, start));

        var years = run(start, List.of(holdco), List.of()).years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        assertThat(years.getFirst().corporations()).isEmpty();
        assertThat(List.of(row(years.get(1), HOLDCO), row(years.get(2), HOLDCO)))
                .extracting(CorporateYear::taxYearStart, CorporateYear::taxYearEnd)
                .containsExactly(
                        tuple(LocalDate.parse("2026-07-01"), LocalDate.parse("2027-06-30")),
                        tuple(LocalDate.parse("2027-07-01"), LocalDate.parse("2028-06-30")));
    }

    /** Every corporation's year December 31: one cohort a year, a row each, lines 060 and 061 the calendar year's. */
    @Test
    void december31CorporationsHaveACalendarYearRowEach() {
        var holdco = corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026);
        var opco = corporation(OPCO_JSON, SAM, JANUARY_1_2026);

        var years = run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        for (var year : years) {
            var y = year.year();
            assertThat(year.corporations()).containsOnlyKeys(HOLDCO, OPCO);
            for (var row : year.corporations().values()) {
                assertThat(row.taxYearStart()).isEqualTo(y.atDay(1));
                assertThat(row.taxYearEnd()).isEqualTo(y.atMonthDay(MonthDay.parse("--12-31")));
            }
        }
    }

    /**
     * HoldCo (June 30) holds all of OpCo (December 31). OpCo opens with $20,000 of non-eligible RDTOH and earns no
     * investment income (its cash earns nothing, its $80,000 a year is business income), and pays HoldCo a $30,000
     * non-eligible dividend on March 15, 2026 and another on October 15, 2026: both in its year 2026, the first in
     * HoldCo's year ending June 30, 2026 and the second in its year ending June 30, 2027.
     *
     * <p>OpCo's 2026 return, at its December 31, 2026 close: taxable dividends paid $60,000 (Schedule 3 line 460), its
     * dividend refund the lesser of 38 1/3% × 60,000 = $23,000 and its non-eligible RDTOH at the year's end, $20,000
     * (s. 129(1)(a)(ii)(A)): $20,000, the cap.
     *
     * <p>HoldCo's Part IV on each dividend is its share of that refund (s. 186(1)(b): OpCo's refund "for its taxation
     * year in which it paid the dividend"): 20,000 × 30,000 / 60,000 = $10,000 each. The plan's first run:
     * <ul>
     * <li>its year ending June 30, 2026 closes before OpCo's 2026 has: filed on OpCo's year as it stands, no run before
     *     it, its dividends paid so far ($30,000) with no refund, so Part IV nil (line 712);</li>
     * <li>OpCo's close reassesses that return: Part IV $10,000 more, owed with HoldCo's next balance;</li>
     * <li>its year ending June 30, 2027 reads OpCo's 2026 as closed ($60,000 paid, $20,000 refunded): Part IV $10,000
     *     on October's dividend, and its row carries the reassessment: a notice for 2026, found in 2026, Part IV and
     *     balance $10,000 each (payersCarryBackTax $10,000).</li>
     * </ul>
     */
    @Test
    void aJune30HoldCoFilesOnADecember31OpCosYearAsItStandsAndIsReassessedAtItsClose() {
        var years = run(JANUARY_1_2026, holdCoHoldingOpCo(true, false), DIVIDENDS_OF_2026)
                .years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        assertTheFirstRunOfAJune30HoldCo(years);
        assertThat(row(years.get(2), HOLDCO).tax().partIVTax()).isEqualTo(Money.ZERO);
    }

    /**
     * The same driven in step with the household through 2027, as LockstepFunding drives it: the same returns for
     * 2026 and 2027.
     */
    @Test
    void aJune30HoldCoInStepFilesOnADecember31OpCosYearAsItStandsAndIsReassessedAtItsClose() {
        assertTheFirstRunOfAJune30HoldCo(inStepThrough2027(holdCoHoldingOpCo(true, false)));
    }

    /** 2026's and 2027's rows of the first run, HoldCo's year ending June 30. */
    private void assertTheFirstRunOfAJune30HoldCo(List<CorporationsYear> years) {
        var first = years.get(0);
        var second = years.get(1);
        assertThat(row(first, OPCO).tax().dividendRefund().total()).isEqualTo(Money.of(20_000));
        assertThat(row(first, HOLDCO).tax().partIVTax()).isEqualTo(Money.ZERO);
        assertThat(row(second, HOLDCO).tax().partIVTax()).isEqualTo(Money.of(10_000));
        // Each a line for OpCo's taxation year in which it paid the dividend, calendar 2026 (Schedule 3 column D).
        var opcos2026 = LocalDate.parse("2026-12-31");
        assertThat(payerFigures(first))
                .containsExactly(PayerYear.builder()
                        .taxYearEnd(opcos2026)
                        .taxableDividendsPaid(Money.of(30_000))
                        .build());
        assertThat(payerFigures(second))
                .containsExactly(PayerYear.builder()
                        .taxYearEnd(opcos2026)
                        .taxableDividendsPaid(Money.of(60_000))
                        .nonEligibleDividendRefund(Money.of(20_000))
                        .build());
        assertThat(row(first, HOLDCO).payersCarryBackTax()).isEqualTo(Money.ZERO);
        assertThat(row(first, HOLDCO).reassessedByPayers()).isEmpty();
        assertThat(row(second, HOLDCO).payersCarryBackTax()).isEqualTo(Money.of(10_000));
        assertThat(row(second, HOLDCO).reassessedByPayers())
                .extracting(
                        CorporateYear.Reassessment::year,
                        CorporateYear.Reassessment::lossYear,
                        CorporateYear.Reassessment::partIVTax,
                        CorporateYear.Reassessment::balance)
                .containsExactly(tuple(
                        LocalDate.parse("2026-06-30"),
                        LocalDate.parse("2026-12-31"),
                        Money.of(10_000),
                        Money.of(10_000)));
    }

    /**
     * The same plan's second run, OpCo's 2026 return as the first run filed it (LastRunPools.tax): HoldCo's year
     * ending June 30, 2026 files on it, taxable dividends paid $60,000 and a refund of $20,000, so Part IV $10,000
     * there and $10,000 in the year ending June 30, 2027; OpCo's close finds its figures as filed and reassesses
     * nothing.
     */
    @Test
    void aJune30HoldCoFilesOnADecember31OpCosYearAsTheLastRunFiledIt() {
        var corporations = holdCoHoldingOpCo(true, false);
        var first = run(JANUARY_1_2026, corporations, DIVIDENDS_OF_2026).years();

        var second = simulation(
                        JANUARY_1_2026, corporations, true, DIVIDENDS_OF_2026, lastRunOf(first, OPCO, Year.of(2026)))
                .years();

        assertThat(second)
                .extracting(year -> row(year, HOLDCO).tax().partIVTax())
                .containsExactly(Money.of(10_000), Money.of(10_000), Money.ZERO);
        assertThat(second)
                .allSatisfy(year ->
                        assertThat(row(year, HOLDCO).reassessedByPayers()).isEmpty());
        assertThat(second)
                .extracting(year -> row(year, HOLDCO).payersCarryBackTax())
                .containsOnly(Money.ZERO);
    }

    /**
     * The reverse: HoldCo (December 31) holds all of OpCo (June 30), the same dividends. March 15, 2026 is in OpCo's
     * year ending June 30, 2026: taxable dividends paid $30,000, refund the lesser of 38 1/3% × 30,000 = $11,500 and
     * its $20,000 of non-eligible RDTOH: $11,500, leaving $8,500. October 15, 2026 is in its year ending June 30, 2027:
     * $30,000 paid, refund the lesser of $11,500 and the $8,500 left: $8,500, the cap.
     *
     * <p>HoldCo's 2026 holds both dividends. The first run, at its December 31, 2026 close: OpCo's year ending June
     * 30, 2026 is closed, Part IV 11,500 × 30,000 / 30,000 = $11,500; its year ending June 30, 2027 is open and no
     * run has filed it, no refund: nil. Filed: $11,500. OpCo's close on June 30, 2027 reassesses HoldCo's 2026: Part IV
     * 8,500 × 30,000 / 30,000 = $8,500 more, on HoldCo's 2027 row (a notice for 2026 found in 2027). HoldCo receives no
     * dividend in 2027: Part IV nil.
     */
    @Test
    void aDecember31HoldCoFilesOnAJune30OpCosOpenYearAndIsReassessedAtItsClose() {
        var years = run(JANUARY_1_2026, holdCoHoldingOpCo(false, true), DIVIDENDS_OF_2026)
                .years();

        assertTheFirstRunOfADecember31HoldCo(years);
        assertThat(row(years.get(2), HOLDCO).tax().partIVTax()).isEqualTo(Money.ZERO);
    }

    /** The same in step, through 2027. */
    @Test
    void aDecember31HoldCoInStepFilesOnAJune30OpCosOpenYearAndIsReassessedAtItsClose() {
        assertTheFirstRunOfADecember31HoldCo(inStepThrough2027(holdCoHoldingOpCo(false, true)));
    }

    /** 2026's and 2027's rows of the first run, OpCo's year ending June 30. */
    private void assertTheFirstRunOfADecember31HoldCo(List<CorporationsYear> years) {
        var first = years.get(0);
        var second = years.get(1);
        assertThat(row(first, OPCO).tax().dividendRefund().total()).isEqualTo(Money.of(11_500));
        assertThat(row(second, OPCO).tax().dividendRefund().total()).isEqualTo(Money.of(8_500));
        assertThat(row(first, HOLDCO).tax().partIVTax()).isEqualTo(Money.of(11_500));
        assertThat(row(second, HOLDCO).tax().partIVTax()).isEqualTo(Money.ZERO);
        assertThat(payerFigures(first))
                .containsExactly(
                        // A line for each of OpCo's taxation years (Schedule 3 column D): the one ended June 30,
                        // 2026 and the one open to June 30, 2027.
                        PayerYear.builder()
                                .taxYearEnd(LocalDate.parse("2026-06-30"))
                                .taxableDividendsPaid(Money.of(30_000))
                                .nonEligibleDividendRefund(Money.of(11_500))
                                .build(),
                        PayerYear.builder()
                                .taxYearEnd(LocalDate.parse("2027-06-30"))
                                .taxableDividendsPaid(Money.of(30_000))
                                .build());
        assertThat(row(first, HOLDCO).payersCarryBackTax()).isEqualTo(Money.ZERO);
        assertThat(row(second, HOLDCO).payersCarryBackTax()).isEqualTo(Money.of(8_500));
        assertThat(row(second, HOLDCO).reassessedByPayers())
                .extracting(
                        CorporateYear.Reassessment::year,
                        CorporateYear.Reassessment::lossYear,
                        CorporateYear.Reassessment::partIVTax,
                        CorporateYear.Reassessment::balance)
                .containsExactly(tuple(
                        LocalDate.parse("2026-12-31"),
                        LocalDate.parse("2027-06-30"),
                        Money.of(8_500),
                        Money.of(8_500)));
    }

    /**
     * The reverse's second run, OpCo's year ending June 30, 2027 as the first run filed it: HoldCo's 2026 files Part IV
     * of $11,500 + $8,500 = $20,000, and nothing is reassessed.
     */
    @Test
    void aDecember31HoldCoFilesOnAJune30OpCosOpenYearAsTheLastRunFiledIt() {
        var corporations = holdCoHoldingOpCo(false, true);
        var first = run(JANUARY_1_2026, corporations, DIVIDENDS_OF_2026).years();

        var second = simulation(
                        JANUARY_1_2026, corporations, true, DIVIDENDS_OF_2026, lastRunOf(first, OPCO, Year.of(2027)))
                .years();

        assertThat(second)
                .extracting(year -> row(year, HOLDCO).tax().partIVTax())
                .containsExactly(Money.of(20_000), Money.ZERO, Money.ZERO);
        assertThat(second)
                .allSatisfy(year ->
                        assertThat(row(year, HOLDCO).reassessedByPayers()).isEmpty());
    }

    /**
     * Both years ending December 31: one cohort a year, OpCo's row in HoldCo's request, no payer's figures given on a
     * row and nothing reassessed. HoldCo's 2026 Part IV is all of OpCo's refund: 20,000 × 60,000 / 60,000 = $20,000.
     */
    @Test
    void aDecember31HoldCoAndOpCoAreOneCohortWithNoPayersFiguresGiven() {
        var years = run(JANUARY_1_2026, holdCoHoldingOpCo(false, false), DIVIDENDS_OF_2026)
                .years();

        assertThat(years)
                .extracting(year -> row(year, HOLDCO).tax().partIVTax())
                .containsExactly(Money.of(20_000), Money.ZERO, Money.ZERO);
        assertThat(years).allSatisfy(year -> assertThat(payerFigures(year)).isEmpty());
        assertThat(years)
                .allSatisfy(year ->
                        assertThat(row(year, HOLDCO).reassessedByPayers()).isEmpty());
    }

    /** OpCo's $30,000 non-eligible dividends to HoldCo of March 15 and October 15, 2026, on its common shares. */
    private static final List<CorporateFlow.Scheduled> DIVIDENDS_OF_2026 =
            List.of(toHoldCo(LocalDate.parse("2026-03-15")), toHoldCo(LocalDate.parse("2026-10-15")));

    private static CorporateFlow.Dividend toHoldCo(LocalDate day) {
        return CorporateFlow.Dividend.builder()
                .date(day)
                .amount(Money.of(30_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .origin(FlowOrigin.SCHEDULED)
                .build();
    }

    /**
     * Alex's HoldCo holding all 100 of the common shares of an OpCo that opens with $20,000 of non-eligible RDTOH and
     * $200,000 of cash earning nothing; each with a June 30 year end where asked, else December 31.
     */
    private List<Corporation> holdCoHoldingOpCo(boolean holdCoJune30, boolean opCoJune30) {
        var holdco = corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026);
        var opco =
                corporation(OPCO_WITH_RDTOH_JSON, ALEX, JANUARY_1_2026).withShareholders(List.of(holder(HOLDCO, 100)));
        return List.of(holdCoJune30 ? juneThirty(holdco) : holdco, opCoJune30 ? juneThirty(opco) : opco);
    }

    /**
     * 2026 and 2027 driven in step, the household's first day after June 30 the July 2 of each year, with
     * {@link #DIVIDENDS_OF_2026} known as 2026 starts; the years as the simulation reports them.
     */
    private List<CorporationsYear> inStepThrough2027(List<Corporation> corporations) {
        var simulation = inStep(JANUARY_1_2026, corporations);
        for (var year : years(2026, 2027)) {
            var flows = year.equals(Year.of(2026)) ? DIVIDENDS_OF_2026 : List.<CorporateFlow.Scheduled>of();
            simulation.startHouseholdYear(year, flows);
            simulation.closeBefore(year.atMonthDay(MonthDay.parse("--07-02")), flows, Set.of(), LoansNotRepaid.NONE);
            simulation.yearEnded(year, flows, LoansNotRepaid.NONE);
        }
        return simulation.years();
    }

    /** The plan's last run as having filed {@code payer}'s year ending in {@code year} as {@code years} has it. */
    private static LastRunPools lastRunOf(List<CorporationsYear> years, CorporationId payer, Year year) {
        var filed = years.stream()
                .filter(y -> y.year().equals(year))
                .findFirst()
                .map(y -> row(y, payer).tax())
                .orElseThrow();
        return new LastRunPools() {
            @Override
            public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId of, Year in) {
                return Collections.emptySortedMap();
            }

            @Override
            public @Nullable CorporateTax tax(CorporationId of, Year in) {
                return of.equals(payer) && in.equals(year) ? filed : null;
            }
        };
    }

    /** The figures given for OpCo's taxation years on HoldCo's Schedule 3 rows from it, as filed, in their order. */
    private static List<PayerYear> payerFigures(CorporationsYear year) {
        return requireNonNull(year.taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .flatMap(c -> c.getDividendsReceived().stream())
                .filter(d -> d.getFromCorporationId().equals(OPCO))
                .flatMap(d -> d.findPayer().stream())
                .toList();
    }

    /**
     * In step, a June 30 HoldCo (Alex's) beside a December 31 OpCo (Sam's) wound up on March 1, 2026, the household
     * drawing $2,000 non-eligible on OpCo on January 15 and February 15: OpCo's closing joins HoldCo's June 30 cohort,
     * the first year end on or after it. Both draws are frozen in OpCo's closing year and included in its return.
     */
    @Test
    void aDecember31ClosingInAJune30CohortClosesInStep() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_JSON, SAM, JANUARY_1_2026);
        var closing = new LifeEvent.CorporationClosing(OPCO, LocalDate.parse("2026-03-01"));
        var simulation = simulation(
                JANUARY_1_2026,
                List.of(holdco, opco),
                false,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var draws = List.<CorporateFlow.Scheduled>of(
                opcoDraw(LocalDate.parse("2026-01-15")), opcoDraw(LocalDate.parse("2026-02-15")));

        simulation.startHouseholdYear(Year.of(2026), List.of());
        simulation.advance(LocalDate.parse("2026-03-02"), draws, Set.of());
        simulation.closeBefore(LocalDate.parse("2026-07-02"), draws, Set.of(), LoansNotRepaid.NONE);
        var y2026 = simulation.yearEnded(Year.of(2026), draws, LoansNotRepaid.NONE);

        var opcoRow = row(y2026, OPCO);
        assertThat(opcoRow.taxYearStart()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(opcoRow.taxYearEnd()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(y2026.booked().getOrDefault(OPCO, List.of()).stream()
                        .filter(CorporateFlow.Dividend.class::isInstance)
                        .map(CorporateFlow.Dividend.class::cast)
                        .filter(d -> d.origin() == FlowOrigin.STRATEGY)
                        .map(CorporateFlow.Dividend::amount)
                        .reduce(Money.ZERO, Money::plus))
                .isEqualTo(Money.of(4_000));
        assertThat(opcoRow.dividendsPaid().toPeople().nonEligible()).isGreaterThanOrEqualTo(Money.of(4_000));
    }

    /**
     * A June 30 corporation closing on September 30, 2026 files two taxation years ending in 2026: its regular year
     * (2025-07-01..2026-06-30) on {@code earlierYear} and its short closing year (2026-07-01..2026-09-30) on the
     * outer row, both apart and in step. {@code calendarBooked} holds only 2026 flows from both years, pools chain from
     * the earlier year into the closing year, and no row is produced for 2027.
     */
    @Test
    void aJune30CorporationClosingInSeptemberFilesTwoTaxationYearsInOneCalendarYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var closing = new LifeEvent.CorporationClosing(HOLDCO, LocalDate.parse("2026-09-30"));

        var apart = simulation(
                JANUARY_1_2026,
                List.of(holdco),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var years = apart.years();
        assertThat(years)
                .extracting(CorporationsYear::year)
                .containsExactly(Year.of(2026), Year.of(2027), Year.of(2028));
        var y2026 = years.getFirst();
        var closingRow = row(y2026, HOLDCO);
        assertThat(closingRow.taxYearStart()).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(closingRow.taxYearEnd()).isEqualTo(LocalDate.parse("2026-09-30"));
        assertThat(closingRow.findEarlierYear()).isPresent();
        var earlier = closingRow.findEarlierYear().orElseThrow();
        assertThat(earlier.taxYearStart()).isEqualTo(LocalDate.parse("2025-07-01"));
        assertThat(earlier.taxYearEnd()).isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(row(years.get(1), HOLDCO).closed()).isTrue();
        var holdcoCalendarFlows = y2026.calendarBooked().getOrDefault(HOLDCO, List.of());
        assertThat(holdcoCalendarFlows)
                .allSatisfy(f -> assertThat(f.date().getYear()).isEqualTo(2026));
        assertThat(holdcoCalendarFlows).anySatisfy(f -> assertThat(f.date()).isBefore(LocalDate.parse("2026-07-01")));
        assertThat(holdcoCalendarFlows).anySatisfy(f -> assertThat(f.date()).isAfter(LocalDate.parse("2026-06-30")));

        // Same corporation driven in step with the household produces the same two taxation years.
        var step = simulation(
                JANUARY_1_2026,
                List.of(holdco),
                false,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        step.startHouseholdYear(Year.of(2026), List.of());
        step.closeBefore(LocalDate.parse("2026-07-02"), List.of(), Set.of(), LoansNotRepaid.NONE);
        var step2026 = step.yearEnded(Year.of(2026), List.of(), LoansNotRepaid.NONE);
        var stepRow = row(step2026, HOLDCO);
        assertThat(stepRow.taxYearStart()).isEqualTo(closingRow.taxYearStart());
        assertThat(stepRow.taxYearEnd()).isEqualTo(closingRow.taxYearEnd());
        assertThat(stepRow.tax().netTax()).isEqualTo(closingRow.tax().netTax());
        assertThat(stepRow.findEarlierYear()).isPresent();
        assertThat(stepRow.findEarlierYear().orElseThrow().tax().netTax())
                .isEqualTo(earlier.tax().netTax());
    }

    /**
     * A June 30 corporation associated with a December 31 corporation (both Alex's) closing on September 30, 2026: its
     * second taxation year ending in 2026 carries {@code firstYearBusinessLimit} from its first 2026 taxation year
     * (ITA s. 125(5)(a)) and both taxation years feed the group's 2027 AAII grind.
     */
    @Test
    void aJune30CorporationClosingInSeptemberAssociatedWithDecember31GetsFirstYearLimit() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_JSON, ALEX, JANUARY_1_2026);
        var closing = new LifeEvent.CorporationClosing(HOLDCO, LocalDate.parse("2026-09-30"));

        var apart = simulation(
                JANUARY_1_2026,
                List.of(holdco, opco),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var y2026 = apart.years().getFirst();
        var holdcoRow = row(y2026, HOLDCO);
        var earlier = holdcoRow.findEarlierYear().orElseThrow();
        assertThat(earlier.taxYearEnd()).isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(holdcoRow.taxYearStart()).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(holdcoRow.taxYearEnd()).isEqualTo(LocalDate.parse("2026-09-30"));
        // Second taxation year in the calendar year receives the Schedule 23 business limit from its first year
        // prorated by 92/365 under s. 125(5)(b).
        assertThat(holdcoRow.tax().smallBusinessDeduction().businessLimit().businessLimit())
                .isGreaterThan(Money.ZERO)
                .isLessThan(
                        earlier.tax().smallBusinessDeduction().businessLimit().businessLimit());
        assertThat(row(y2026, OPCO)
                        .tax()
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimit())
                .isGreaterThan(Money.ZERO);
    }

    /**
     * A plan starting September 1, 2026 with a June 30 corporation closing November 30, 2026: its regular year ending
     * June 30, 2027 is shortened by the closing to 2026-07-01..2026-11-30, so it files a single short closing year in
     * 2026 (no earlier year) and no row in 2027.
     */
    @Test
    void aJune30CorporationClosingInNovemberOfTheStartYearFilesAShortClosingYear() {
        var start = LocalDate.parse("2026-09-01");
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, start));
        var closing = new LifeEvent.CorporationClosing(HOLDCO, LocalDate.parse("2026-11-30"));

        var apart = simulation(
                start,
                List.of(holdco),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var years = apart.years();
        var holdco2026 = row(years.getFirst(), HOLDCO);
        assertThat(holdco2026.taxYearStart()).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(holdco2026.taxYearEnd()).isEqualTo(LocalDate.parse("2026-11-30"));
        assertThat(holdco2026.findEarlierYear()).isEmpty();
        assertThat(row(years.get(1), HOLDCO).closed()).isTrue();
    }

    /**
     * A June 30 subsidiary wholly owned by a December 31 parent wound up on June 30, 2026 under s. 88(1)
     * ({@code distributedOnWindingUp = true}): OpCo closes in the June 30 cohort, and HoldCo's December 31 return
     * receives OpCo's notional accounts and non-capital loss via {@code subsidiaryPropertyDistributed}.
     */
    @Test
    void aCrossCohortSection88WindUpTransfersAccountsAndLossesToParent() {
        var holdco = corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026);
        var opcoBase = juneThirty(corporation(OPCO_JSON, ALEX, JANUARY_1_2026))
                .withShareholders(List.of(holder(HOLDCO, 100)))
                .withDistributedOnWindingUp(true)
                .withOpening(Opening.builder()
                        .notional(Opening.builder().build().getNotional().toBuilder()
                                .eligibleRdtoh(Money.of(3_000))
                                .nonEligibleRdtoh(Money.of(2_000))
                                .cda(Money.of(10_000))
                                .cdaNetGains(Money.of(10_000))
                                .grip(Money.of(15_000))
                                .build())
                        .nonCapitalLosses(Money.of(5_000))
                        .build());
        var closing = new LifeEvent.CorporationClosing(OPCO, LocalDate.parse("2026-06-30"));

        var apart = simulation(
                JANUARY_1_2026,
                List.of(holdco, opcoBase),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var y2026 = apart.years().getFirst();
        var opcoRow = row(y2026, OPCO);
        var holdcoRow = row(y2026, HOLDCO);
        var holdcoRequest = requireNonNull(y2026.taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdcoRequest.getSubsidiaryDistributions()).hasSize(1);
        assertThat(holdcoRow.tax().receivedOnWindingUp()).hasSize(1);
        var transferred = holdcoRow.tax().receivedOnWindingUp().getFirst().transferred();
        assertThat(transferred.eligibleRdtoh())
                .isEqualTo(opcoRow.tax().eligibleRdtoh().closing());
        assertThat(transferred.nonEligibleRdtoh())
                .isEqualTo(opcoRow.tax().nonEligibleRdtoh().closing());
        assertThat(transferred.capitalGains()).isEqualTo(opcoRow.tax().cdaNetGains());
        assertThat(transferred.gripAddition()).isEqualTo(opcoRow.tax().grip().closing());
        // HoldCo's closing CDA reflects OpCo's CDA immediately (s. 87(2)(z.1)); OpCo's GRIP transfers to HoldCo in
        // its next taxation year (2027, s. 89(6) Schedule 53 line 240).
        assertThat(holdcoRow.tax().cda().closing()).isGreaterThanOrEqualTo(Money.of(10_000));
        assertThat(row(apart.years().get(1), HOLDCO).tax().grip().closing()).isGreaterThanOrEqualTo(Money.of(15_000));
    }

    /**
     * A December 31 subsidiary wholly owned by a June 30 parent wound up on December 31, 2026 under s. 88(1)
     * ({@code distributedOnWindingUp = true}): OpCo closes in 2026 and is not in HoldCo's 2027 request, so HoldCo's
     * 2027 return receives OpCo's accounts via {@code subsidiaryDistributions[].transferred}.
     */
    @Test
    void aCrossCalendarYearSection88WindUpTransfersViaOutsideDistribution() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_JSON, ALEX, JANUARY_1_2026)
                .withShareholders(List.of(holder(HOLDCO, 100)))
                .withDistributedOnWindingUp(true)
                .withOpening(Opening.builder()
                        .notional(Opening.builder().build().getNotional().toBuilder()
                                .eligibleRdtoh(Money.of(3_000))
                                .nonEligibleRdtoh(Money.of(2_000))
                                .cda(Money.of(10_000))
                                .cdaNetGains(Money.of(10_000))
                                .grip(Money.of(15_000))
                                .build())
                        .nonCapitalLosses(Money.of(5_000))
                        .build());
        var closing = new LifeEvent.CorporationClosing(OPCO, LocalDate.parse("2026-12-31"));

        var apart = simulation(
                JANUARY_1_2026,
                List.of(holdco, opco),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var opco2026 = row(apart.years().get(0), OPCO);
        var y2027 = apart.years().get(1);
        var holdco2027 = row(y2027, HOLDCO);
        var holdcoRequest = requireNonNull(y2027.taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdcoRequest.getSubsidiaryDistributions()).hasSize(1);
        var transferred = holdcoRequest
                .getSubsidiaryDistributions()
                .getFirst()
                .findTransferred()
                .orElseThrow();
        assertThat(transferred.getEligibleRdtoh())
                .isEqualTo(opco2026.tax().eligibleRdtoh().closing());
        assertThat(transferred.getNonEligibleRdtoh())
                .isEqualTo(opco2026.tax().nonEligibleRdtoh().closing());
        assertThat(transferred.getCapitalGains()).isEqualTo(opco2026.tax().cdaNetGains());
        assertThat(transferred.getGripAddition())
                .isEqualTo(opco2026.tax().grip().closing());
        assertThat(holdco2027.tax().cda().closing()).isGreaterThanOrEqualTo(Money.of(10_000));
        assertThat(row(apart.years().get(2), HOLDCO).tax().grip().closing()).isGreaterThanOrEqualTo(Money.of(15_000));
    }

    /**
     * A June 30 corporation associated with a December 31 corporation (both Alex's) that closes on June 30, 2026: on
     * run 1 HoldCo files first with its own estimate, then OpCo's December 31 close settles the group's Schedule 23
     * agreement and reassesses HoldCo across year ends without throwing. On run 2, HoldCo's closing year opens with
     * run 1's settled agreement and converges cleanly.
     */
    @Test
    void aWoundUpJune30CorporationReassessedAcrossYearEndsConvergesOnSecondRun() {
        var highIncomeHoldco = juneThirty(corporation(HOLDCO_JSON.replace("120000", "400000"), ALEX, JANUARY_1_2026));
        var highIncomeOpco = corporation(OPCO_JSON.replace("80000", "350000"), ALEX, JANUARY_1_2026);
        var closing = new LifeEvent.CorporationClosing(HOLDCO, LocalDate.parse("2026-06-30"));

        var run1 = simulation(
                JANUARY_1_2026,
                List.of(highIncomeHoldco, highIncomeOpco),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var run1Holdco = row(run1.years().getFirst(), HOLDCO);

        var run2 = simulation(
                JANUARY_1_2026,
                List.of(highIncomeHoldco, highIncomeOpco),
                true,
                List.of(),
                lastRunOf(run1.years(), HOLDCO, Year.of(2026)),
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var run2Holdco = row(run2.years().getFirst(), HOLDCO);
        assertThat(run2Holdco.tax().smallBusinessDeduction().businessLimit().businessLimit())
                .isEqualTo(run1Holdco
                        .tax()
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimit());
        assertThat(run2Holdco.tax().netTax()).isEqualTo(run1Holdco.tax().netTax());
    }

    /**
     * A June 30 corporation closing on September 30, 2026 whose short closing year incurs a non-capital loss carries
     * that loss back to its first taxation year ending in 2026 (2025-07-01..2026-06-30, the first preceding taxation
     * year under ITA s. 111(1)(a)), reducing {@code earlierYear}'s reassessed tax.
     */
    @Test
    void aSecondTaxationYearLossCarriesBackToFirstYearInSameCalendarYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var closing = new LifeEvent.CorporationClosing(HOLDCO, LocalDate.parse("2026-09-30"));
        var bigExpense = CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2026-08-15"))
                .amount(Money.of(80_000))
                .corporationId(HOLDCO)
                .expenseId(ExpenseId.of("closing-costs"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();

        var withLoss = simulation(
                JANUARY_1_2026,
                List.of(holdco),
                true,
                List.of(bigExpense),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));
        var withoutLoss = simulation(
                JANUARY_1_2026,
                List.of(holdco),
                true,
                List.of(),
                LastRunPools.NONE,
                List.of(),
                TrustPayoutsToCorporations.NONE,
                List.of(closing));

        var closingRow = row(withLoss.years().getFirst(), HOLDCO);
        assertThat(closingRow.findEarlierYear()).isPresent();
        assertThat(closingRow.tax().nonCapitalLoss()).isGreaterThan(Money.ZERO);
        var carryBack = requireNonNull(closingRow.lossCarryBack());
        assertThat(carryBack.nonCapitalLosses()).containsKey(LocalDate.parse("2026-06-30"));
        assertThat(carryBack.nonCapitalLosses().get(LocalDate.parse("2026-06-30")))
                .isGreaterThan(Money.ZERO);
        assertThat(carryBack.refund()).isGreaterThan(Money.ZERO);
        assertThat(row(withoutLoss.years().getFirst(), HOLDCO).lossCarryBack()).isNull();
    }

    /**
     * Carrying a net capital loss back from a June 30 taxation year (2026-07-01..2027-06-30) straddling a stress-case
     * capital gains inclusion rate change (2/3 from 2027-01-01): a $60,000 capital loss realized on October 15, 2026
     * (at 1/2 inclusion, giving a $30,000 net capital loss whose year's effective rate is 1/2 rather than 2027's 2/3)
     * carried back to 2026 (1/2 inclusion) must carry {@code 2027 -> 0.50} on
     * {@code netCapitalLossCarriedBackInclusionRates} in {@link CorporateReworks#reworked}, so 2026 deducts the full
     * $30,000 rather than adjusting it by (1/2) / (2/3) = 3/4 to $22,500 (ITA s. 111(1.1)(a)).
     */
    @Test
    void carryingBackNetCapitalLossFromStraddlingYearPreservesLossYearInclusionRate() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var state = CorporateYearRuns.state(holdco, JANUARY_1_2026);
        var cache = new RequestCache<CorporateTaxRequest, CorporateTaxResponse>(corporateTaxCalculator::calculate, 64);
        var reworks = new CorporateReworks(
                corporateTaxCalculator,
                List.of(holdco),
                cache,
                Map.of(HOLDCO, state),
                new TradeRecord(
                        affiliation(List.of(holdco)),
                        Map.of(),
                        new RequestCache<>(capitalProperty::calculate, 16),
                        CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                                .file()
                                .getSuperficialLossPeriodDays()));
        var twoThirdsFrom2027 = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(Year.of(2027))
                        .rate(Rate.of("0.6666666667"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();

        var req2026 = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .lawChanges(twoThirdsFrom2027)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .province(Province.ON)
                        .taxYearStart(LocalDate.parse("2025-07-01"))
                        .taxYearEnd(LocalDate.parse("2026-06-30"))
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(100_000))
                                .build())
                        .build()))
                .build();
        var tax2026 = requireNonNull(cache.answer(req2026).corporations().get(HOLDCO));
        reworks.file(Year.of(2026), req2026);

        var req2027 = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .lawChanges(twoThirdsFrom2027)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .province(Province.ON)
                        .taxYearStart(LocalDate.parse("2026-07-01"))
                        .taxYearEnd(LocalDate.parse("2027-06-30"))
                        .opening(Opening.builder()
                                .notional(Opening.builder().build().getNotional().toBuilder()
                                        .nonEligibleRdtoh(
                                                tax2026.nonEligibleRdtoh().closing())
                                        .cda(tax2026.cda().closing())
                                        .cdaNetGains(tax2026.cdaNetGains())
                                        .build())
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(-60_000))
                                .build())
                        .capitalDividendAccountDays(List.of(CdaDay.builder()
                                .date(LocalDate.parse("2026-10-15"))
                                .capitalGains(Money.of(-60_000))
                                .build()))
                        .build()))
                .build();
        var tax2027 = requireNonNull(cache.answer(req2027).corporations().get(HOLDCO));
        assertThat(tax2027.capitalGainsInclusionRate()).isEqualTo(Rate.of("0.5"));
        assertThat(tax2027.netCapitalLoss()).isEqualTo(Money.of(30_000));
        reworks.file(Year.of(2027), req2027);

        var carried = reworks.carryBack(
                TaxYear.builder()
                        .start(LocalDate.parse("2026-07-01"))
                        .end(LocalDate.parse("2027-06-30"))
                        .build(),
                HOLDCO,
                tax2027,
                req2027,
                (_, _) -> {});
        assertThat(carried.lossCarryBack().netCapitalLosses())
                .containsEntry(LocalDate.parse("2026-06-30"), Money.of(30_000));

        // Compare refund against directly re-running 2026 with $30,000 net capital loss carried back at 0.5 inclusion.
        var direct2026 = req2026.withCorporations(List.of(req2026.getCorporations().getFirst().toBuilder()
                .netCapitalLossesCarriedBack(Map.of(LocalDate.parse("2027-06-30"), Money.of(30_000)))
                .netCapitalLossCarriedBackInclusionRates(Map.of(LocalDate.parse("2027-06-30"), Rate.of("0.5")))
                .build()));
        var expectedRefund = tax2026.netTax()
                .minus(requireNonNull(cache.answer(direct2026).corporations().get(HOLDCO))
                        .netTax());
        assertThat(carried.lossCarryBack().refund()).isEqualTo(expectedRefund);
    }

    /**
     * Two taxation years ending in the same calendar year (FY2027 ending June 30, 2027 at 1/2 inclusion, and a closing
     * short year ending October 31, 2027 at 2/3 inclusion) both carry net capital losses back into FY2026 (ending June
     * 30, 2026) under their own distinct loss-year end dates ({@code 2027-06-30} and {@code 2027-10-31}) and their own
     * inclusion rates, with no blended rate: the combined refund equals re-running FY2026 with both carried-back
     * balances directly.
     */
    @Test
    void twoTaxationYearsEndingInOneCalendarYearCarryBackAtOwnEndDatesAndRates() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var state = CorporateYearRuns.state(holdco, JANUARY_1_2026);
        var cache = new RequestCache<CorporateTaxRequest, CorporateTaxResponse>(corporateTaxCalculator::calculate, 64);
        var reworks = new CorporateReworks(
                corporateTaxCalculator,
                List.of(holdco),
                cache,
                Map.of(HOLDCO, state),
                new TradeRecord(
                        affiliation(List.of(holdco)),
                        Map.of(),
                        new RequestCache<>(capitalProperty::calculate, 16),
                        CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                                .file()
                                .getSuperficialLossPeriodDays()));
        var twoThirdsFrom2027 = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(Year.of(2027))
                        .rate(Rate.of("0.6666666667"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();

        var ty2026 = TaxYear.builder()
                .start(LocalDate.parse("2025-07-01"))
                .end(LocalDate.parse("2026-06-30"))
                .build();
        var req2026 = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .lawChanges(twoThirdsFrom2027)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .province(Province.ON)
                        .taxYearStart(ty2026.start())
                        .taxYearEnd(ty2026.end())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(100_000))
                                .build())
                        .build()))
                .build();
        var tax2026 = requireNonNull(cache.answer(req2026).corporations().get(HOLDCO));
        reworks.file(Year.of(2026), req2026);

        // First taxation year ending in 2027: loss realized in Oct 2026 (at 1/2 inclusion -> $20,000 net capital loss).
        var ty2027First = TaxYear.builder()
                .start(LocalDate.parse("2026-07-01"))
                .end(LocalDate.parse("2027-06-30"))
                .build();
        var req2027First = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .lawChanges(twoThirdsFrom2027)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .province(Province.ON)
                        .taxYearStart(ty2027First.start())
                        .taxYearEnd(ty2027First.end())
                        .opening(Opening.builder()
                                .notional(Opening.builder().build().getNotional().toBuilder()
                                        .nonEligibleRdtoh(
                                                tax2026.nonEligibleRdtoh().closing())
                                        .cda(tax2026.cda().closing())
                                        .cdaNetGains(tax2026.cdaNetGains())
                                        .build())
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(-40_000))
                                .build())
                        .capitalDividendAccountDays(List.of(CdaDay.builder()
                                .date(LocalDate.parse("2026-10-15"))
                                .capitalGains(Money.of(-40_000))
                                .build()))
                        .build()))
                .build();
        var tax2027First =
                requireNonNull(cache.answer(req2027First).corporations().get(HOLDCO));
        assertThat(tax2027First.capitalGainsInclusionRate()).isEqualTo(Rate.of("0.5"));
        assertThat(tax2027First.netCapitalLoss()).isEqualTo(Money.of(20_000));
        reworks.file(Year.of(2027), req2027First);
        var carried1 = reworks.carryBack(ty2027First, HOLDCO, tax2027First, req2027First, (_, _) -> {});
        assertThat(carried1.lossCarryBack().netCapitalLosses()).containsEntry(ty2026.end(), Money.of(20_000));

        // Second taxation year ending in 2027: closing short year Jul 1..Oct 31, 2027 at 2/3 inclusion (-$30,000
        // capital
        // loss -> $20,000 net capital loss at 2/3 inclusion).
        var ty2027Second = TaxYear.builder()
                .start(LocalDate.parse("2027-07-01"))
                .end(LocalDate.parse("2027-10-31"))
                .build();
        var req2027Second = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .lawChanges(twoThirdsFrom2027)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .province(Province.ON)
                        .taxYearStart(ty2027Second.start())
                        .taxYearEnd(ty2027Second.end())
                        .opening(tax2027First.nextOpening().toBuilder()
                                .precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                        .adjustedAggregateInvestmentIncome(tax2026.adjustedAggregateInvestmentIncome())
                                        .build())
                                .notional(tax2027First.nextOpening().getNotional().toBuilder()
                                        .nonEligibleRdtoh(tax2027First
                                                .nonEligibleRdtoh()
                                                .closing()
                                                .plus(carried1.notional().nonEligibleRdtoh()))
                                        .build())
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(-30_000))
                                .build())
                        .build()))
                .build();
        var tax2027Second =
                requireNonNull(cache.answer(req2027Second).corporations().get(HOLDCO));
        assertThat(tax2027Second.capitalGainsInclusionRate()).isEqualTo(Rate.of("0.6666666667"));
        assertThat(tax2027Second.netCapitalLoss()).isEqualTo(Money.of(20_000));
        reworks.fileSecondYear(Year.of(2027), Set.of(HOLDCO), req2027Second, Map.of(HOLDCO, ty2027Second), Map.of());
        var carried2 = reworks.carryBack(ty2027Second, HOLDCO, tax2027Second, req2027Second, (_, _) -> {});
        assertThat(carried2.lossCarryBack().netCapitalLosses()).containsEntry(ty2026.end(), Money.of(20_000));

        // Direct FY2026 return with BOTH carried-back balances under their own end dates & rates must match total
        // refund.
        var direct2026 = req2026.withCorporations(List.of(req2026.getCorporations().getFirst().toBuilder()
                .netCapitalLossesCarriedBack(Map.of(
                        ty2027First.end(), Money.of(20_000),
                        ty2027Second.end(), Money.of(20_000)))
                .netCapitalLossCarriedBackInclusionRates(Map.of(
                        ty2027First.end(), Rate.of("0.5"),
                        ty2027Second.end(), Rate.of("0.6666666667")))
                .build()));
        var expectedCombinedRefund = tax2026.netTax()
                .minus(requireNonNull(cache.answer(direct2026).corporations().get(HOLDCO))
                        .netTax());
        assertThat(carried1.lossCarryBack()
                        .refund()
                        .plus(carried2.lossCarryBack().refund()))
                .isEqualTo(expectedCombinedRefund);
    }

    /** The household's $2,000 non-eligible draw on OpCo that day. */
    private static CorporateFlow.Dividend opcoDraw(LocalDate day) {
        return CorporateFlow.Dividend.builder()
                .date(day)
                .amount(Money.of(2_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.STRATEGY)
                .build();
    }

    /** HoldCo lends OpCo $100,000, owed at the plan's start, at 5%, OpCo deducting the interest from its business. */
    private static final InterCorporateLoan LOAN = InterCorporateLoan.builder()
            .id(InterCorporateLoanId.of("loan"))
            .lenderId(HOLDCO)
            .borrowerId(OPCO)
            .advances(List.of(InterCorporateLoan.Advance.builder()
                    .amount(Money.of(100_000))
                    .build()))
            .interestRate(Rate.of("0.05"))
            .interestDeductible(true)
            .deductibleFrom(DeductibleFrom.BUSINESS_INCOME)
            .build();

    /**
     * Two June 30 corporations, both Alex's (associated, s. 256(1)(b)), one cohort, HoldCo lending OpCo $100,000 at 5%
     * (M6a), apart from the household. A calendar year's interest is $100,000 x 5% = $5,000, settled December 31, which
     * falls in the taxation year beginning the July 1 before it; January to June is 181 days, $100,000 x 5% x 181 / 365
     * = $2,479.45, July to December the rest, $2,520.55.
     * <ul>
     * <li>The year ending June 30, 2026 (2026's rows): the days before the start, July to December 2025, $2,520.55 (the
     *     principal owed at the start taken as owed then, InterCorporateLoanBook.BeforeStart), and January to June
     *     2026's $2,479.45: HoldCo's interest from corporations $5,000.00 (s. 12(3)), all of it s. 129(6)'s (OpCo
     *     deducts it from its business); OpCo's active business income its $80,000 (184 / 365 of it before the start,
     *     on the return alone) less the $5,000 (s. 20(1)(c)), $75,000.00. No loan cash: the plan's January to June
     *     2026 holds no flow.</li>
     * <li>The year ending June 30, 2027 (2027's rows): the rest of 2026's, $2,520.55, and January to June 2027's
     *     $2,479.45: $5,000.00 and $75,000.00 again; OpCo pays 2026's $5,000 on December 31, 2026 in it, as 2026's loan
     *     row committed it (asked: OpCo's year holding the day not yet run; paid in full here, M6d otherwise).</li>
     * <li>The year ending June 30, 2028 (2028's rows), February 29, 2028 among its days: the rest of 2027's, $2,520.55,
     *     and January to June 2028's 182 days of 366, $100,000 x 5% x 182 / 366 = $2,486.338..., $2,486.34: $5,006.89;
     *     OpCo's business income 80,000 x 184 / 365 + 80,000 x 182 / 366 = 40,328.767 + 39,781.421 = $80,110.19, less
     *     the $5,006.89, $75,103.30; December 31, 2027's $5,000 paid in it.</li>
     * </ul>
     * The loan's own rows stay the calendar years': $5,000 included and paid, $100,000 owed.
     */
    @Test
    void aLoanBetweenJune30CorporationsRunsByEachSidesYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, ALEX, JANUARY_1_2026));

        var years = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(),
                        LastRunPools.NONE,
                        List.of(LOAN),
                        TrustPayoutsToCorporations.NONE)
                .years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        assertThat(years)
                .extracting(year -> row(year, HOLDCO).interestFromCorporations())
                .containsExactly(Money.of(5_000), Money.of(5_000), Money.of("5006.89"));
        assertThat(years)
                .extracting(year -> row(year, OPCO).activeBusinessIncome())
                .containsExactly(Money.of(75_000), Money.of(75_000), Money.of("75103.30"));
        assertThat(years)
                .extracting(CorporateYearsApartTest::deductiblePortions)
                .containsExactly(
                        List.of(tuple(OPCO, Money.of(5_000))),
                        List.of(tuple(OPCO, Money.of(5_000))),
                        List.of(tuple(OPCO, Money.of("5006.89"))));
        for (var year : years) {
            var loan = requireNonNull(year.interCorporateLoans().get(LOAN.getId()));
            assertThat(loan.interestIncluded()).isEqualTo(Money.of(5_000));
            assertThat(loan.interestPaid()).isEqualTo(Money.of(5_000));
            assertThat(loan.closingBalance()).isEqualTo(Money.of(100_000));
        }
        assertThat(interestPaidOn(years.get(0), OPCO)).isEmpty();
        assertThat(interestPaidOn(years.get(1), OPCO)).containsExactly(LocalDate.parse("2026-12-31"));
        assertThat(interestPaidOn(years.get(2), OPCO)).containsExactly(LocalDate.parse("2027-12-31"));
        // Both are valued on December 31, 2026 (V1b lifted): each open year's July 1 to December 31 run includes the
        // loan's accrued interest for those 184 days ($5,000 × 184 / 365 = $2,520.55) and its December 31 balance.
        assertThat(years.getFirst().notValued()).isEmpty();
        assertThat(years.getFirst().valued()).containsOnlyKeys(HOLDCO, OPCO);
        var holdcoValued = requireNonNull(years.getFirst().valued().get(HOLDCO));
        var opcoValued = requireNonNull(years.getFirst().valued().get(OPCO));
        assertThat(holdcoValued.row().interestFromCorporations()).isEqualTo(Money.of("2520.55"));
        // OpCo's July 1 to December 31 active business income (184/365 of $80,000 = $40,328.77) less $2,520.55 loan
        // interest deduction = $37,808.22.
        assertThat(opcoValued.row().activeBusinessIncome()).isEqualTo(Money.of("37808.22"));
        assertThat(years.getFirst().atYearEnd().corporations()).containsOnlyKeys(HOLDCO, OPCO);
        assertThat(years.getFirst().calendarBooked()).containsKey(HOLDCO).containsKey(OPCO);
    }

    /**
     * The same pair in step with the household, driven as LockstepFunding drives it with no draws: each year closes on
     * the household's first day after June 30 and the next opens at once with the calendar year's flows dated in it
     * (December 31's settlement), the year after's given it as that household year starts. The rows' interest are the
     * run apart's (aLoanBetweenJune30CorporationsRunsByEachSidesYear): $5,000.00 and $75,000.00 in each of 2026's and
     * 2027's, OpCo's December 31, 2026 payment in the year ending June 30, 2027.
     */
    @Test
    void aLoanBetweenJune30CorporationsRunsInStep() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, ALEX, JANUARY_1_2026));
        var simulation = simulation(
                JANUARY_1_2026,
                List.of(holdco, opco),
                false,
                List.of(),
                LastRunPools.NONE,
                List.of(LOAN),
                TrustPayoutsToCorporations.NONE);

        simulation.startHouseholdYear(Year.of(2026), List.of());
        assertThat(simulation.closeBefore(LocalDate.parse("2026-07-02"), List.of(), Set.of(), LoansNotRepaid.NONE))
                .containsOnlyKeys(HOLDCO, OPCO);
        var first = simulation.yearEnded(Year.of(2026), List.of(), LoansNotRepaid.NONE);
        simulation.startHouseholdYear(Year.of(2027), List.of());
        assertThat(simulation.closeBefore(LocalDate.parse("2027-07-02"), List.of(), Set.of(), LoansNotRepaid.NONE))
                .containsOnlyKeys(HOLDCO, OPCO);
        var second = simulation.yearEnded(Year.of(2027), List.of(), LoansNotRepaid.NONE);

        for (var year : List.of(first, second)) {
            assertThat(row(year, HOLDCO).interestFromCorporations())
                    .as("HoldCo's interest in %s", year.year())
                    .isEqualTo(Money.of(5_000));
            assertThat(row(year, OPCO).activeBusinessIncome())
                    .as("OpCo's active business income in %s", year.year())
                    .isEqualTo(Money.of(75_000));
        }
        assertThat(interestPaidOn(first, OPCO)).isEmpty();
        assertThat(interestPaidOn(second, OPCO)).containsExactly(LocalDate.parse("2026-12-31"));
    }

    /**
     * A June 30 HoldCo lending a December 31 OpCo, both Alex's (associated; neither holds the other), two cohorts a
     * year, apart from the household.
     * <ul>
     * <li>HoldCo's year ending June 30, 2026: its days before the start, $2,520.55, and January to June 2026's
     *     $2,479.45, unpaid at its year end: $5,000.00 (s. 12(3)), s. 129(6)'s all of it (OpCo, outside its cohort,
     *     deducts it from its business in its own year).</li>
     * <li>OpCo's 2026: the calendar year's $5,000 (s. 20(1)(c); its year began on the start, no days before it), its
     *     active business income $80,000 - $5,000 = $75,000.00; it pays the $5,000 on December 31, 2026.</li>
     * <li>HoldCo's year ending June 30, 2027: the rest of 2026's, $2,520.55, and January to June 2027's $2,479.45:
     *     $5,000.00; it receives December 31, 2026's $5,000 in it, as OpCo's 2026 paid it. OpCo's 2027: $5,000,
     *     $75,000.00.</li>
     * <li>HoldCo's year ending June 30, 2028: the rest of 2027's, $2,520.55, and January to June 2028's 182 days of
     *     366, $2,486.34 (aLoanBetweenJune30CorporationsRunsByEachSidesYear): $5,006.89. OpCo's 2028: $100,000 x 5% x
     *     366 / 366 = $5,000, $75,000.00.</li>
     * </ul>
     */
    @Test
    void aJune30HoldCoLendingADecember31OpCoTakesItsInterestByItsOwnYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_JSON, ALEX, JANUARY_1_2026);

        var years = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(),
                        LastRunPools.NONE,
                        List.of(LOAN),
                        TrustPayoutsToCorporations.NONE)
                .years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        for (var year : years) {
            var y = year.year();
            assertThat(row(year, HOLDCO).taxYearEnd()).isEqualTo(y.atMonthDay(JUNE_30));
            assertThat(row(year, OPCO).taxYearEnd()).isEqualTo(y.atMonthDay(MonthDay.parse("--12-31")));
            assertThat(row(year, OPCO).activeBusinessIncome())
                    .as("OpCo's active business income in %s", y)
                    .isEqualTo(Money.of(75_000));
            assertThat(interestPaidOn(year, OPCO)).containsExactly(y.atMonthDay(MonthDay.parse("--12-31")));
            var loan = requireNonNull(year.interCorporateLoans().get(LOAN.getId()));
            assertThat(loan.interestIncluded()).isEqualTo(Money.of(5_000));
            assertThat(loan.interestPaid()).isEqualTo(Money.of(5_000));
        }
        assertThat(years)
                .extracting(year -> row(year, HOLDCO).interestFromCorporations())
                .containsExactly(Money.of(5_000), Money.of(5_000), Money.of("5006.89"));
        assertThat(years)
                .extracting(CorporateYearsApartTest::deductiblePortions)
                .containsExactly(
                        List.of(tuple(OPCO, Money.of(5_000))),
                        List.of(tuple(OPCO, Money.of(5_000))),
                        List.of(tuple(OPCO, Money.of("5006.89"))));
    }

    /**
     * The reverse: a December 31 HoldCo lending a June 30 OpCo, both Alex's, apart from the household.
     * <ul>
     * <li>OpCo's year ending June 30, 2026 (closed first): its days before the start, $2,520.55, and January to June
     *     2026's $2,479.45 deducted (s. 20(1)(c)): $80,000 - $5,000 = $75,000.00; no loan cash in it.</li>
     * <li>HoldCo's 2026: the calendar year's $5,000.00 (s. 12(3)), s. 129(6)'s all of it: OpCo, closed earlier in 2026
     *     and outside HoldCo's cohort, is associated with it in HoldCo's year and deducts the interest from its
     *     business, in its years ending June 30, 2026 and 2027 ("for any taxation year"). December 31's $5,000 is
     *     committed as asked, OpCo's year holding the day not yet run.</li>
     * <li>OpCo's year ending June 30, 2027: $2,520.55 + $2,479.45 = $5,000, $75,000.00; it pays December 31, 2026's
     *     $5,000 in it, as committed. HoldCo's 2027: $5,000.00.</li>
     * <li>OpCo's year ending June 30, 2028: $2,520.55 + $2,486.34 = $5,006.89, its business income $80,110.19 less
     *     it, $75,103.30 (aLoanBetweenJune30CorporationsRunsByEachSidesYear); December 31, 2027's $5,000 paid in it.
     *     HoldCo's 2028: $100,000 x 5% x 366 / 366 = $5,000.00.</li>
     * </ul>
     */
    @Test
    void aDecember31HoldCoLendingAJune30OpCoTakesItsInterestByItsOwnYear() {
        var holdco = corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026);
        var opco = juneThirty(corporation(OPCO_JSON, ALEX, JANUARY_1_2026));

        var years = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(),
                        LastRunPools.NONE,
                        List.of(LOAN),
                        TrustPayoutsToCorporations.NONE)
                .years();

        assertThat(years).extracting(CorporationsYear::year).containsExactly(years(2026, 2028));
        for (var year : years) {
            var y = year.year();
            assertThat(row(year, HOLDCO).taxYearEnd()).isEqualTo(y.atMonthDay(MonthDay.parse("--12-31")));
            assertThat(row(year, OPCO).taxYearEnd()).isEqualTo(y.atMonthDay(JUNE_30));
            assertThat(row(year, HOLDCO).interestFromCorporations())
                    .as("HoldCo's interest in %s", y)
                    .isEqualTo(Money.of(5_000));
            assertThat(deductiblePortions(year)).containsExactly(tuple(OPCO, Money.of(5_000)));
            var loan = requireNonNull(year.interCorporateLoans().get(LOAN.getId()));
            assertThat(loan.interestIncluded()).isEqualTo(Money.of(5_000));
            assertThat(loan.interestPaid()).isEqualTo(Money.of(5_000));
        }
        assertThat(years)
                .extracting(year -> row(year, OPCO).activeBusinessIncome())
                .containsExactly(Money.of(75_000), Money.of(75_000), Money.of("75103.30"));
        assertThat(interestPaidOn(years.get(0), OPCO)).isEmpty();
        assertThat(interestPaidOn(years.get(1), OPCO)).containsExactly(LocalDate.parse("2026-12-31"));
        assertThat(interestPaidOn(years.get(2), OPCO)).containsExactly(LocalDate.parse("2027-12-31"));
    }

    /** HoldCo's s. 129(6) rows on the calendar year's request as filed: each payer and its deductible portion. */
    private static List<Tuple> deductiblePortions(CorporationsYear year) {
        return requireNonNull(year.taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .flatMap(c -> c.getFromAssociatedCorporations().stream())
                .map(r -> new Tuple(r.getPayerId(), r.getDeductiblePortion()))
                .toList();
    }

    /** The days the corporation's year in the row paid the loan's interest, each the $5,000 of a calendar year. */
    private static List<LocalDate> interestPaidOn(CorporationsYear year, CorporationId payer) {
        return year.booked().getOrDefault(payer, List.of()).stream()
                .filter(f -> f instanceof CorporateFlow.InterCorporateLoanInterest i
                        && i.corporationId().equals(payer)
                        && i.amount().equals(Money.of(5_000)))
                .map(CorporateFlow::date)
                .toList();
    }

    /**
     * A June 30 OpCo pays a trust $1,000 non-eligible on March 15, 2026 (its year ending June 30, 2026) and on October
     * 15, 2026 (its next), the trust paying a June 30 HoldCo October's whole as its income. The trust's taxation year
     * is the calendar year (s. 249(1)(c)): 2026's payouts are decided, at the close of the years ending June 30, 2027,
     * on both receipts, March's from OpCo's year closed the June 30 before; HoldCo takes October's $1,000 in its year
     * ending June 30, 2027, in which the trust's 2026 year ends (s. 104(13)(a), (19)), and none in the year before.
     */
    @Test
    void aTrustPaysAJune30HoldCoItsOctoberPayoutInTheYearEndingTheNextJune30() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var asked = new HashMap<Year, List<TrustReceipt>>();
        var paying = trustPaying((year, received) -> {
            asked.put(year, received);
            return received.stream()
                    .filter(r -> r.date().equals(OCTOBER_15_2026))
                    .map(r -> payout(r, r.amount(), r.amount()))
                    .toList();
        });

        var years = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(toTrust(MARCH_15_2026), toTrust(OCTOBER_15_2026)),
                        LastRunPools.NONE,
                        List.of(),
                        paying)
                .years();

        assertThat(asked.get(Year.of(2026)))
                .extracting(TrustReceipt::date, TrustReceipt::amount)
                .containsExactlyInAnyOrder(
                        tuple(MARCH_15_2026, Money.of(1_000)), tuple(OCTOBER_15_2026, Money.of(1_000)));
        assertThat(fromTrust(years.get(0))).isEmpty();
        assertThat(row(years.get(1), HOLDCO).taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(fromTrust(years.get(1)))
                .extracting(
                        CorporateFlow.FromTrust::date,
                        CorporateFlow.FromTrust::amount,
                        CorporateFlow.FromTrust::payerId,
                        CorporateFlow.FromTrust::character)
                .containsExactly(tuple(
                        OCTOBER_15_2026, Money.of(1_000), OPCO, TaxCharacter.fromTrust(DividendType.NON_ELIGIBLE)));
        assertThat(fromTrust(years.get(2))).isEmpty();
    }

    /**
     * Reading 16 (s. 104(13)(a), (19)): the trust paying HoldCo March 15, 2026's $1,000 as its income: HoldCo's year
     * ending June 30, 2026 ends before the trust's December 31, 2026, so 2026 receives the $1,000 cash as NON_TAXABLE
     * (zero Part IV in 2026), and 2027 (holding December 31, 2026) includes the $1,000 designated dividend on December
     * 31, 2026 with zero cash moved, reading OpCo's closed 2026 PayerYear on Schedule 3.
     */
    @Test
    void aPayoutInAYearEndingBeforeTheTrustsSplitsCashAndIncome() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var paying = trustPaying((_, received) ->
                received.stream().map(r -> payout(r, r.amount(), r.amount())).toList());

        var years = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(toTrust(MARCH_15_2026)),
                        LastRunPools.NONE,
                        List.of(),
                        paying)
                .years();

        assertThat(fromTrust(years.get(0)))
                .extracting(
                        CorporateFlow.FromTrust::date,
                        CorporateFlow.FromTrust::amount,
                        CorporateFlow.FromTrust::income,
                        CorporateFlow.FromTrust::character)
                .containsExactly(tuple(MARCH_15_2026, Money.of(1_000), Money.ZERO, TaxCharacter.NON_TAXABLE));
        assertThat(row(years.get(0), HOLDCO).tax().partIV().total()).isEqualTo(Money.ZERO);

        assertThat(fromTrust(years.get(1)))
                .extracting(
                        CorporateFlow.FromTrust::date,
                        CorporateFlow.FromTrust::amount,
                        CorporateFlow.FromTrust::income,
                        CorporateFlow.FromTrust::paidDate,
                        CorporateFlow.FromTrust::character)
                .containsExactly(tuple(
                        LocalDate.parse("2026-12-31"),
                        Money.ZERO,
                        Money.of(1_000),
                        MARCH_15_2026,
                        TaxCharacter.fromTrust(DividendType.NON_ELIGIBLE)));
        var holdcoReq2027 = requireNonNull(years.get(1).taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdcoReq2027.getDividendsReceived()).anySatisfy(d -> {
            assertThat(d.getFromCorporationId()).isEqualTo(OPCO);
            assertThat(d.findDesignatedByTrustId()).isPresent();
            assertThat(d.findPayer()).isPresent();
            assertThat(d.findPayer().orElseThrow().findTaxYearEnd()).contains(LocalDate.parse("2026-06-30"));
        });
    }

    /**
     * M7b: the trust paying HoldCo March 15, 2026's $1,000 as capital when it is 2026's sole receipt, and $900 once
     * October's receipt is known: Run 1 records the move and full-year receipts in {@code LastRunPools}; Run 2 decides
     * HoldCo's 2026 close on both receipts ($900) and settles with no move.
     */
    @Test
    void aPayoutAClosedYearTookDecidedOtherwiseLaterSettlesOnNextRun() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var paying = trustPaying((_, received) -> received.stream()
                .filter(r -> r.date().equals(MARCH_15_2026))
                .map(r -> payout(r, received.size() == 1 ? Money.of(1_000) : Money.of(900), Money.ZERO))
                .toList());
        var pools = new RecordingTrustPools();

        simulation(
                JANUARY_1_2026,
                List.of(holdco, opco),
                true,
                List.of(toTrust(MARCH_15_2026), toTrust(OCTOBER_15_2026)),
                pools,
                List.of(),
                paying);
        assertThat(pools.movedYears).contains(Year.of(2026));

        pools.nextRun();
        var run2 = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(toTrust(MARCH_15_2026), toTrust(OCTOBER_15_2026)),
                        pools,
                        List.of(),
                        paying)
                .years();
        assertThat(pools.movedYears).isEmpty();
        assertThat(fromTrust(run2.get(0)))
                .extracting(CorporateFlow.FromTrust::date, CorporateFlow.FromTrust::amount)
                .containsExactly(tuple(MARCH_15_2026, Money.of(900)));
    }

    /**
     * M7b: the trust paying HoldCo nothing of March 15, 2026's $1,000 while it is 2026's sole receipt, and $1,000 once
     * October's receipt is known: Run 1 records the move and full-year receipts; Run 2 delivers March's $1,000 in 2026
     * and settles with no move.
     */
    @Test
    void aPayoutOfAClosedYearDecidedOnlyLaterSettlesOnNextRun() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var paying = trustPaying((_, received) -> received.size() == 1
                ? List.of()
                : received.stream()
                        .filter(r -> r.date().equals(MARCH_15_2026))
                        .map(r -> payout(r, r.amount(), Money.ZERO))
                        .toList());
        var pools = new RecordingTrustPools();

        simulation(
                JANUARY_1_2026,
                List.of(holdco, opco),
                true,
                List.of(toTrust(MARCH_15_2026), toTrust(OCTOBER_15_2026)),
                pools,
                List.of(),
                paying);
        assertThat(pools.movedYears).contains(Year.of(2026));

        pools.nextRun();
        var run2 = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(toTrust(MARCH_15_2026), toTrust(OCTOBER_15_2026)),
                        pools,
                        List.of(),
                        paying)
                .years();
        assertThat(pools.movedYears).isEmpty();
        assertThat(fromTrust(run2.get(0)))
                .extracting(CorporateFlow.FromTrust::date, CorporateFlow.FromTrust::amount)
                .containsExactly(tuple(MARCH_15_2026, Money.of(1_000)));
    }

    /**
     * P1 trust path in both directions:
     * <ul>
     *   <li>June 30 OpCo paying a trust on March 15 (closed OpCo 2026 year) and October 15 (open OpCo 2027 year) to a
     *       December 31 HoldCo: HoldCo's 2026 Schedule 3 carries both rows with their payer year ends (2026-06-30 and
     *       2027-06-30).</li>
     *   <li>December 31 OpCo paying a trust on March 15 to a June 30 HoldCo: HoldCo's 2026 receives cash alone, and
     *       HoldCo's 2027 includes the designated dividend on December 31, 2026 with OpCo's closed 2026-12-31
     *       PayerYear.</li>
     * </ul>
     */
    @Test
    void aTrustPayingAcrossYearEndsResolvesBothDirections() {
        var paying = trustPaying((_, received) ->
                received.stream().map(r -> payout(r, r.amount(), r.amount())).toList());

        // Direction 1: June 30 OpCo -> Trust -> December 31 HoldCo (March 15 closed + October 15 open).
        var decHoldco = corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026);
        var juneOpco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var years1 = simulation(
                        JANUARY_1_2026,
                        List.of(decHoldco, juneOpco),
                        true,
                        List.of(toTrust(MARCH_15_2026), toTrust(OCTOBER_15_2026)),
                        LastRunPools.NONE,
                        List.of(),
                        paying)
                .years();
        var holdco2026Req = requireNonNull(years1.get(0).taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdco2026Req.getDividendsReceived())
                .filteredOn(d -> d.findDesignatedByTrustId().isPresent())
                .extracting(d -> d.findPayer().orElseThrow().findTaxYearEnd().orElseThrow())
                .containsExactlyInAnyOrder(LocalDate.parse("2026-06-30"), LocalDate.parse("2027-06-30"));

        // Direction 2: December 31 OpCo -> Trust -> June 30 HoldCo (Reading 16 cash in 2026, income on 2026-12-31 in
        // 2027).
        var juneHoldco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var decOpco = corporation(OPCO_JSON, SAM, JANUARY_1_2026);
        var years2 = simulation(
                        JANUARY_1_2026,
                        List.of(juneHoldco, decOpco),
                        true,
                        List.of(toTrust(MARCH_15_2026)),
                        LastRunPools.NONE,
                        List.of(),
                        paying)
                .years();
        assertThat(fromTrust(years2.get(0)))
                .extracting(
                        CorporateFlow.FromTrust::date,
                        CorporateFlow.FromTrust::amount,
                        CorporateFlow.FromTrust::income,
                        CorporateFlow.FromTrust::character)
                .containsExactly(tuple(MARCH_15_2026, Money.of(1_000), Money.ZERO, TaxCharacter.NON_TAXABLE));
        assertThat(fromTrust(years2.get(1)))
                .extracting(
                        CorporateFlow.FromTrust::date,
                        CorporateFlow.FromTrust::amount,
                        CorporateFlow.FromTrust::income,
                        CorporateFlow.FromTrust::character)
                .containsExactly(tuple(
                        LocalDate.parse("2026-12-31"),
                        Money.ZERO,
                        Money.of(1_000),
                        TaxCharacter.fromTrust(DividendType.NON_ELIGIBLE)));
        var holdco2027Req = requireNonNull(years2.get(1).taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdco2027Req.getDividendsReceived())
                .filteredOn(d -> d.findDesignatedByTrustId().isPresent())
                .extracting(d -> d.findPayer().orElseThrow().findTaxYearEnd().orElseThrow())
                .containsExactly(LocalDate.parse("2026-12-31"));
    }

    /**
     * M7b: when a trust's receipts drop to zero on a later run after an earlier run recorded receipts for that
     * calendar year, {@code trustPayoutsByDate} still checks frozen payouts and clears {@code settledTrustReceipts} so
     * stale receipts do not persist.
     */
    @Test
    void trustReceiptsDroppingToZeroClearsSettledReceipts() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var paying = trustPaying((_, received) ->
                received.stream().map(r -> payout(r, r.amount(), Money.ZERO)).toList());
        var pools = new RecordingTrustPools();

        simulation(
                JANUARY_1_2026, List.of(holdco, opco), true, List.of(toTrust(MARCH_15_2026)), pools, List.of(), paying);
        pools.nextRun();
        assertThat(pools.trustReceipts(Year.of(2026))).isNotEmpty();

        // Run 2 with no trust dividends: 2026 closes with zero receipts and clears settled receipts for 2026.
        simulation(JANUARY_1_2026, List.of(holdco, opco), true, List.of(), pools, List.of(), paying);
        pools.nextRun();
        assertThat(pools.trustReceipts(Year.of(2026))).isEmpty();
    }

    private static final class RecordingTrustPools implements LastRunPools {
        private final Map<Year, List<TrustReceipt>> active = new HashMap<>();
        private final Map<Year, List<TrustReceipt>> next = new HashMap<>();
        private final Set<Year> movedYears = new HashSet<>();

        @Override
        public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year) {
            return Collections.emptySortedMap();
        }

        @Override
        public List<TrustReceipt> trustReceipts(Year trustYear) {
            return active.getOrDefault(trustYear, List.of());
        }

        @Override
        public void settledTrustReceipts(Year trustYear, List<TrustReceipt> receipts) {
            next.put(trustYear, List.copyOf(receipts));
        }

        @Override
        public void trustPayoutsMoved(Year trustYear, Money moved) {
            movedYears.add(trustYear);
        }

        void nextRun() {
            active.putAll(next);
            next.clear();
            movedYears.clear();
        }
    }

    /**
     * In step, driven as LockstepFunding drives it: OpCo and HoldCo both June 30, OpCo paying the trust $1,000
     * non-eligible on March 15, 2026, October 15, 2026 and February 15, 2027; the trust pays HoldCo October's whole as
     * its income and February's whole as capital (no income of HoldCo's: its cash of the day), nothing of March's. The
     * flows before a day hold what the trusts paid by then, as LockstepFunding.fromTrusts gives them for the runs
     * going day by day: October's $1,000 before November 2, 2026, February's $1,000 before July 2, 2027.
     *
     * <p>The years ending June 30, 2026 close before July 2, 2026 with March's receipt alone: HoldCo is paid nothing.
     * 2026's end carries the years open past it October's dividend and, decided on 2026's two receipts (March's from
     * the year closed, October's from the year's flows), October's $1,000 payout. The years ending June 30, 2027 close
     * before July 2, 2027: the close takes neither the payout carried nor February's given before the day, its rounds
     * deciding both, so HoldCo's year books each once: $1,000 of income dated October 15, 2026 and $1,000 of capital
     * dated February 15, 2027; either booked twice (the day-by-day flows left among the close's) would show as a
     * second flow of its day. HoldCo's cash at June 30, 2027 is what the run apart from the household leaves it, with
     * the same $2,000 received once.
     */
    @Test
    void inStepAJune30HoldCoBooksEachPayoutOnceInItsYear() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(OPCO_JSON, SAM, JANUARY_1_2026));
        var february15 = LocalDate.parse("2027-02-15");
        var paying = trustPaying((_, received) -> received.stream()
                .filter(r -> !r.date().equals(MARCH_15_2026))
                .map(r -> payout(r, r.amount(), r.date().equals(OCTOBER_15_2026) ? r.amount() : Money.ZERO))
                .toList());
        var march = toTrust(MARCH_15_2026);
        var october = toTrust(OCTOBER_15_2026);
        var february = toTrust(february15);
        var beforeNovember = new ArrayList<CorporateFlow.Scheduled>(List.of(march, october));
        beforeNovember.addAll(paidHoldCo(OCTOBER_15_2026, Money.of(1_000)));
        var beforeJuly2027 = new ArrayList<CorporateFlow.Scheduled>(List.of(february));
        beforeJuly2027.addAll(paidHoldCo(february15, Money.ZERO));
        var apart = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(march, october, february),
                        LastRunPools.NONE,
                        List.of(),
                        paying)
                .years();
        var simulation = simulation(
                JANUARY_1_2026, List.of(holdco, opco), false, List.of(), LastRunPools.NONE, List.of(), paying);

        simulation.startHouseholdYear(Year.of(2026), List.of(march, october));
        simulation.advance(LocalDate.parse("2026-04-01"), List.of(march), Set.of());
        assertThat(simulation.closeBefore(LocalDate.parse("2026-07-02"), List.of(march), Set.of(), LoansNotRepaid.NONE))
                .containsOnlyKeys(HOLDCO, OPCO);
        simulation.advance(LocalDate.parse("2026-11-02"), beforeNovember, Set.of());
        var first = simulation.yearEnded(Year.of(2026), List.of(march, october), LoansNotRepaid.NONE);

        simulation.startHouseholdYear(Year.of(2027), List.of(february));
        assertThat(simulation.closeBefore(LocalDate.parse("2027-07-02"), beforeJuly2027, Set.of(), LoansNotRepaid.NONE))
                .containsOnlyKeys(HOLDCO, OPCO);
        var second = simulation.yearEnded(Year.of(2027), List.of(february), LoansNotRepaid.NONE);

        assertThat(fromTrust(first)).isEmpty();
        assertThat(row(second, HOLDCO).taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(fromTrust(second))
                .extracting(
                        CorporateFlow.FromTrust::date,
                        CorporateFlow.FromTrust::amount,
                        CorporateFlow.FromTrust::character)
                .containsExactlyInAnyOrder(
                        tuple(OCTOBER_15_2026, Money.of(1_000), TaxCharacter.fromTrust(DividendType.NON_ELIGIBLE)),
                        tuple(february15, Money.of(1_000), TaxCharacter.NON_TAXABLE));
        assertThat(row(second, HOLDCO).cash())
                .isEqualTo(row(apart.get(1), HOLDCO).cash());
    }

    /**
     * What the trust paid HoldCo of OpCo's $1,000 of the day, {@code income} of it its income, as LockstepFunding gives
     * it among the flows before a day (CorporateFlow.FromTrust.of).
     */
    private static List<CorporateFlow.FromTrust> paidHoldCo(LocalDate day, Money income) {
        var receipt = TrustReceipt.builder()
                .trustId(TRUST)
                .payerId(OPCO)
                .date(day)
                .type(DividendType.NON_ELIGIBLE)
                .amount(Money.of(1_000))
                .build();
        return CorporateFlow.FromTrust.of(payout(receipt, receipt.amount(), income));
    }

    /** The trusts paying HoldCo of OpCo's dividends as {@code paid} decides each calendar year's. */
    private static TrustPayoutsToCorporations trustPaying(
            BiFunction<Year, List<TrustReceipt>, List<TrustPayout>> paid) {
        return new TrustPayoutsToCorporations() {
            @Override
            public boolean paysAny() {
                return true;
            }

            @Override
            public List<TrustPayout> paid(Year year, List<TrustReceipt> received) {
                return paid.apply(year, received);
            }

            @Override
            public List<TrustPayout> paidThrough(LocalDate through, List<TrustReceipt> funding) {
                return List.of();
            }

            @Override
            public Set<CorporationId> reachedFrom(CorporationId payerId) {
                return payerId.equals(OPCO) ? Set.of(HOLDCO) : Set.of();
            }
        };
    }

    /** OpCo's $1,000 non-eligible dividend to the trust on the day. */
    private static CorporateFlow.Dividend toTrust(LocalDate day) {
        return CorporateFlow.Dividend.builder()
                .date(day)
                .amount(Money.of(1_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(TRUST)
                .origin(FlowOrigin.SCHEDULED)
                .build();
    }

    /** The trust's payout to HoldCo out of the receipt, on its day: {@code income} of it the trust's income. */
    private static TrustPayout payout(TrustReceipt receipt, Money amount, Money income) {
        return TrustPayout.builder()
                .trustId(receipt.trustId())
                .payerId(receipt.payerId())
                .date(receipt.date())
                .type(receipt.type())
                .personId(HOLDCO)
                .taxpayerId(HOLDCO)
                .kind(TrustPayout.Kind.TO_CORPORATION)
                .amount(amount)
                .income(income)
                .build();
    }

    /** What the trusts paid HoldCo in its year in the row, as booked. */
    private static List<CorporateFlow.FromTrust> fromTrust(CorporationsYear year) {
        return year.booked().getOrDefault(HOLDCO, List.of()).stream()
                .filter(CorporateFlow.FromTrust.class::isInstance)
                .map(CorporateFlow.FromTrust.class::cast)
                .toList();
    }

    /**
     * A June 30 HoldCo owing Alex $50,000 on an ON_DEMAND shareholder loan runs in step (not run, the figures by hand),
     * driven as LockstepFunding drives it. As 2026 starts its ledger is the opening $50,000, of its year ending June
     * 30, 2026; what it owes as the next year begins isn't known before the close between (M8). It repays $8,000 on
     * March 2, 2026 (of its $10,000 of cash); the household asks $5,000 more on March 16 that it can't repay, and
     * $4,000 on November 20. The close on the household's first day after June 30, 2026 posts the ledger, $50,000 -
     * $8,000 = $42,000 as the year from July 1, 2026 begins, and warns of March's $5,000 in the row of the year ending
     * June 30, 2026, the only loan warning of the household's 2026; November's $4,000, in the year ending June 30,
     * 2027, is warned of at that year's close, in the household's 2027.
     */
    @Test
    void shareholderLoansOfAJune30CorporationRunByItsTaxationYear() {
        var json = HOLDCO_JSON.replace("\"annualReturnRate\": 0.02}", """
                "annualReturnRate": 0.02},
                {"id": "holdco-loan", "name": "Due to Alex", "_type": "SHAREHOLDER_LOAN", "shareholderId": "alex",
                 "balance": 50000, "repayment": {"_type": "ON_DEMAND"}}""");
        var holdco = juneThirty(corporation(json, ALEX, JANUARY_1_2026));
        assertThat(holdco.shareholderLoans()).hasSize(1);
        var loan = AccountId.of("holdco-loan");
        var endingJune2026 = TaxYear.endingIn(Year.of(2026), JUNE_30);
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        var repaid = CorporateFlow.LoanRepayment.builder()
                .date(LocalDate.parse("2026-03-02"))
                .amount(Money.of(8_000))
                .corporationId(HOLDCO)
                .loanAccountId(loan)
                .build();
        var march = LoansNotRepaid.builder()
                .scheduled(Map.of())
                .asked(Map.of(loan, new TreeMap<>(Map.of(LocalDate.parse("2026-03-16"), Money.of(5_000)))))
                .build();
        var both = march.toBuilder()
                .asked(Map.of(
                        loan,
                        new TreeMap<>(Map.of(
                                LocalDate.parse("2026-03-16"),
                                Money.of(5_000),
                                LocalDate.parse("2026-11-20"),
                                Money.of(4_000)))))
                .build();
        var simulation = inStep(JANUARY_1_2026, List.of(holdco));

        simulation.startHouseholdYear(Year.of(2026), List.of());
        assertThat(simulation.loanOwed(loan, endingJune2026)).isEqualTo(Money.of(50_000));
        // Ahead of the June 30 close on the first run (no last-run opening yet), falls back to the live opening.
        assertThat(simulation.loanOwed(loan, endingJune2027)).isEqualTo(Money.of(50_000));
        assertThat(simulation.closeBefore(LocalDate.parse("2026-07-02"), List.of(repaid), Set.of(), march))
                .containsExactly(entry(HOLDCO, endingJune2026));
        assertThat(simulation.loanOwed(loan, endingJune2027)).isEqualTo(Money.of(42_000));
        var first = simulation.yearEnded(Year.of(2026), List.of(repaid), both);
        assertThat(loanWarnings(first)).containsExactly(Money.of(5_000));

        simulation.startHouseholdYear(Year.of(2027), List.of());
        simulation.closeBefore(LocalDate.parse("2027-07-02"), List.of(), Set.of(), both);
        var second = simulation.yearEnded(Year.of(2027), List.of(), both);
        assertThat(loanWarnings(second)).containsExactly(Money.of(4_000));
    }

    /** What the year's rows warn a shareholder loan couldn't repay, each warning's amount. */
    private static List<Money> loanWarnings(CorporationsYear year) {
        return year.warnings().stream()
                .filter(w -> w.code().equals("SHAREHOLDER_LOAN_NOT_REPAID"))
                .map(w -> requireNonNull(w.amount()))
                .toList();
    }

    /**
     * M5c (2) & V1c: the plan starts September 1, 2026; HoldCo (June 30) and OpCo (December 31) are associated.
     * <ul>
     * <li>Without an opening on HoldCo (newly incorporated July 1, 2026), HoldCo had no taxation year ending in 2026,
     *     so OpCo receives 100% of 2026's business limit ($500,000; $300,000 SBD on its $300,000 business income).</li>
     * <li>With an opening on HoldCo (its year ending June 30, 2026 filed before the plan with
     *     {@code openingBusinessLimitShare = 0.40} and 2025 {@code precedingCalendarYear.adjustedAggregateInvestmentIncome = $100,000}),
     *     OpCo's 2026 agreement receives the remaining 60% ($300,000 allocated), reduced 50% by HoldCo's 2025 AAII to
     *     $150,000; and HoldCo is valued on December 31, 2026 with {@code firstYearBusinessLimit = $200,000} and its
     *     2025 {@code precedingCalendarYear} figures, while its June 30, 2027 close strips {@code precedingCalendarYear}.</li>
     * </ul>
     */
    @Test
    void anAssociatesYearEndedBeforeThePlanSuppliesItsFiledShareAndPrecedingFigures() {
        var start = LocalDate.parse("2026-09-01");
        var newHoldco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, start));
        var opco = corporation(OPCO_300_JSON, ALEX, start);

        var withoutOpening = run(start, List.of(newHoldco, opco), List.of()).years();
        var opco2026New = row(withoutOpening.getFirst(), OPCO);
        assertThat(opco2026New.tax().smallBusinessDeduction().businessLimit().reducedBusinessLimit())
                .isEqualTo(Money.of(500_000));
        assertThat(withoutOpening.getFirst().notValued()).isEmpty();
        assertThat(withoutOpening.getFirst().valued()).containsOnlyKeys(HOLDCO);

        var withOpeningJson = HOLDCO_300_JSON.replace("\"accounts\":", """
                  "opening": {
                    "associated": true,
                    "businessLimitShare": 0.40,
                    "precedingCalendarYear": {
                      "adjustedAggregateInvestmentIncome": 100000
                    }
                  },
                  "accounts":\
                """);
        var existingHoldco = juneThirty(corporation(withOpeningJson, ALEX, start));

        var withOpening = run(start, List.of(existingHoldco, opco), List.of()).years();
        var opco2026 = row(withOpening.getFirst(), OPCO);
        var opcoLimit = opco2026.tax().smallBusinessDeduction().businessLimit();
        assertThat(requireNonNull(opcoLimit.schedule23()).percentage()).isEqualTo(Rate.of("0.6"));
        assertThat(opcoLimit.businessLimit()).isEqualTo(Money.of(300_000));
        assertThat(opcoLimit.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(100_000));
        assertThat(opcoLimit.reducedBusinessLimit()).isEqualTo(Money.of(150_000));
        // HoldCo valued on December 31, 2026: firstYearBusinessLimit = 40% of $500,000 = $200,000, preceding AAII =
        // $100,000.
        assertThat(withOpening.getFirst().notValued()).isEmpty();
        var holdcoValued = requireNonNull(withOpening.getFirst().valued().get(HOLDCO));
        assertThat(holdcoValued.asked().findFirstYearBusinessLimit()).contains(Money.of(200_000));
        assertThat(holdcoValued.asked().getOpening().findPrecedingCalendarYear())
                .map(
                        com.jagsits.financial.corporate.tax.Opening.PrecedingCalendarYear
                                ::getAdjustedAggregateInvestmentIncome)
                .contains(Money.of(100_000));
        // HoldCo's real close on June 30, 2027 strips precedingCalendarYear (its last year ended in 2026, preceding
        // 2027).
        var holdco2027Req = requireNonNull(withOpening.get(1).taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdco2027Req.getOpening().findPrecedingCalendarYear()).isEmpty();
    }

    /**
     * HoldCo (June 30) and OpCo (December 31), both all Alex's (associated in both their years, s. 256(1)(a)), $300,000
     * of business income a year each, apart from the household, the plan's first run (nothing from a run before).
     * Calendar 2026's group is HoldCo's year July 1, 2025 to June 30, 2026 and OpCo's calendar 2026 (s. 249(1.1)),
     * Schedule 23's one agreement for 2026 (line 050). The default policy is LEAST_TAX: the steps of greatest saving
     * first, filed where it saves strictly more than LARGEST_INCOME_FIRST's agreement (LeastTaxAgreement).
     * <ul>
     * <li>HoldCo's close, June 30, 2026: OpCo hasn't closed and no run has filed its 2026, so it's a stand-in row in
     *     the group (apart, no round of it open: its business income accrued over 2026, 300,000 x 365 / 365 = $300,000),
     *     no percentage given on either; the ground $500,000 (adjusted aggregate investment income under $50,000,
     *     taxable capital under $10,000,000: no grind). Each dollar of a member's limit saves the federal small
     *     business rate's worth, the same for both, and Ontario's by its year's days
     *     (OntarioSchedule500.smallBusinessWorth: the general 11.5% less the small business rate, 3.2% to June 30,
     *     2026 and 2.2% from July 1, 2026): HoldCo's year, all of it before July 1, 2026, 11.5% - 3.2% = 8.3%; OpCo's
     *     2026, 181 days at 8.3% and 184 at 11.5% - 2.2% = 9.3%, (0.083 x 181 + 0.093 x 184) / 365 = 8.8041%. So
     *     OpCo's steps come first, to its $300,000 (300,000 / 500,000 = 60.00%), HoldCo the rest, 40.00%: Ontario
     *     saves 100,000 x (8.8041% - 8.3%) = $504.11 more than LARGEST_INCOME_FIRST's 60% to HoldCo (the tie in the
     *     request's order), so it's filed. HoldCo files 40%: line 410 500,000 x 40% = $200,000 (a 365-day year), its
     *     own answer alone taken.</li>
     * <li>OpCo's close, December 31, 2026: HoldCo closed earlier in 2026, filed at 40%, given as an outside associate;
     *     the agreement leaves OpCo 100% - 40% = 60% (BusinessLimits.left), its $300,000 exactly: 60.00%,
     *     $300,000.</li>
     * </ul>
     * 2026's two limits $500,000, no more (s. 125(3)(a)). A December 31 pair
     * (aDecember31GroupIsOneCohortWithNothingAcross) gives HoldCo 60%: both years then calendar 2026, Ontario's worth
     * the same, the tie to the plan's order.
     */
    @Test
    void anAssociatedGroupAcrossYearEndsFilesEachAtItsYearEndInTheFirstRun() {
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);

        var first =
                run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years().getFirst();

        assertThat(first.year()).isEqualTo(Year.of(2026));
        assertThat(percentage(first, HOLDCO)).isEqualTo(Rate.of("0.40"));
        assertThat(percentage(first, OPCO)).isEqualTo(Rate.of("0.60"));
        assertThat(limit(first, HOLDCO)).isEqualTo(Money.of(200_000));
        assertThat(limit(first, OPCO)).isEqualTo(Money.of(300_000));
        assertThat(limit(first, HOLDCO).plus(limit(first, OPCO))).isEqualTo(Money.of(500_000));
        // HoldCo's year July 1, 2026 to June 30, 2027, open on December 31, 2026, is valued in its group: OpCo, whose
        // 2026 has closed, an outside associate at the 60% its return filed, the last agreement's; HoldCo left 100% -
        // 60% = 40% of the $500,000 over the valued year's 184 days: 200,000 x 184 / 365 = 100,821.918 -> $100,822
        // (T2 line 410 in dollars).
        assertThat(first.notValued()).isEmpty();
        var valuation = requireNonNull(first.valued().get(HOLDCO));
        assertThat(valuation.asked().getAssociatedGroup()).isNotNull();
        // Asked as a year ending December 31, 2026, HoldCo's second ending in 2026, associated with OpCo in both: no
        // more than its first one's limit (s. 125(5)(a)), the $200,000 its June 30, 2026 return was allocated
        // (Schedule 23, column 6), which the 40% left it here equals.
        assertThat(valuation.asked().findFirstYearBusinessLimit()).contains(Money.of(200_000));
        assertThat(valuation.asked().getOpening().findPrecedingCalendarYear()).isPresent();
        assertThat(valuation.asked().findOutsideAssociates().flatMap(OutsideAssociates::findBusinessLimitShare))
                .contains(Rate.of("0.60"));
        assertThat(valuation
                        .row()
                        .tax()
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimit())
                .isEqualTo(Money.of(100_822));
    }

    /**
     * The same group's second run, OpCo's 2026 return as the first run filed it but at 25% (given by hand, so the last
     * run's percentage is seen to be the one read, and the agreement to move at the last close).
     * <ul>
     * <li>HoldCo's close, June 30, 2026: OpCo an outside associate at 25%, given, and the agreement leaves HoldCo 75%:
     *     line 410 $375,000, its $300,000 of business income all within it. That is HoldCo's return as filed.</li>
     * <li>OpCo's close, December 31, 2026, the group's last of 2026: HoldCo's row as filed beside OpCo's, no percentage
     *     given, and the agreement chosen over both as the first run's was
     *     (anAssociatedGroupAcrossYearEndsFilesEachAtItsYearEndInTheFirstRun): OpCo 60.00%, $300,000; HoldCo 40.00%,
     *     $200,000. One agreement for 2026 (Schedule 23, line 050; s. 125(3)), so HoldCo's return is reassessed on it:
     *     $100,000 of its income leaves the small business deduction. Federal: the deduction less 19% x 100,000 =
     *     $19,000 (s. 125(1), (1.1)), the general rate reduction more by 13% x 100,000 = $13,000 (s. 123.4(2)), Part I
     *     up $6,000. Ontario, HoldCo's year all before July 1, 2026: (11.5% - 3.2%) x 100,000 = $8,300. Net tax up
     *     $14,300.00. Its GRIP at the year's end up 72% x 100,000 = $72,000 (s. 89(1) "general rate income pool"),
     *     no RDTOH moved.</li>
     * <li>2026's row shows HoldCo as reassessed (40%, $200,000); its net tax as filed, with OpCo's, is netTaxAsFiled.
     *     The $14,300 is owed with the balance of HoldCo's year ending June 30, 2027 (2027's row), its notice of
     *     reassessment for 2026 there. That year opens on the return as reassessed: its GRIP 72% x (300,000 + its
     *     interest - 200,000 - its interest, the aggregate investment income) = $72,000 where the return as filed
     *     left none (all $300,000 within the $375,000), and with no eligible dividend paid in either year 2027's
     *     return opens with the $72,000 (Schedule 53, line 100).</li>
     * <li>2026's request as filed and as asked hold the group whole: both rows in one group, no outside associate on
     *     either.</li>
     * </ul>
     */
    @Test
    void anEarlierMembersReturnIsReassessedOnTheAgreementOfTheCalendarYearsLastClose() {
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);
        var first =
                run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years().getFirst();
        var filed = atPercentage(row(first, OPCO).tax(), Rate.of("0.25"));

        var years = simulation(JANUARY_1_2026, List.of(holdco, opco), true, List.of(), lastRunOf(OPCO, filed))
                .years();

        var second = years.getFirst();
        assertThat(second.year()).isEqualTo(Year.of(2026));
        assertThat(percentage(second, HOLDCO)).isEqualTo(Rate.of("0.40"));
        assertThat(limit(second, HOLDCO)).isEqualTo(Money.of(200_000));
        assertThat(percentage(second, OPCO)).isEqualTo(Rate.of("0.60"));
        assertThat(limit(second, OPCO)).isEqualTo(Money.of(300_000));
        assertThat(second.reassessedAcross()).containsOnlyKeys(HOLDCO);
        var change = requireNonNull(second.reassessedAcross().get(HOLDCO));
        assertThat(change.netTax()).isEqualTo(Money.of(14_300));
        assertThat(change.grip()).isEqualTo(Money.of(72_000));
        assertThat(change.eligibleRdtohAfterRefund()).isEqualTo(Money.ZERO);
        assertThat(change.nonEligibleRdtohAfterRefund()).isEqualTo(Money.ZERO);
        assertThat(second.netTaxAsFiled())
                .isEqualTo(row(second, HOLDCO)
                        .tax()
                        .netTax()
                        .plus(row(second, OPCO).tax().netTax())
                        .minus(Money.of(14_300)));
        for (var request : List.of(requireNonNull(second.taxRequest()), requireNonNull(second.askedRequest()))) {
            assertThat(request.getCorporations())
                    .extracting(CorporateTaxYear::getId)
                    .containsExactly(HOLDCO, OPCO);
            assertThat(request.getCorporations())
                    .allSatisfy(r -> assertThat(r.findOutsideAssociates()).isEmpty());
            assertThat(request.getCorporations())
                    .extracting(CorporateTaxYear::getAssociatedGroup)
                    .doesNotContainNull()
                    .containsOnly(request.getCorporations().getFirst().getAssociatedGroup());
        }
        var next = row(years.get(1), HOLDCO);
        assertThat(next.taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(row(second, HOLDCO).tax().grip().closing()).isEqualTo(Money.of(72_000));
        assertThat(opening(years.get(1), HOLDCO).grip()).isEqualTo(Money.of(72_000));
        assertThat(next.payersCarryBackTax()).isEqualTo(Money.of(14_300));
        assertThat(next.reassessedByPayers())
                .extracting(
                        CorporateYear.Reassessment::year,
                        CorporateYear.Reassessment::partITax,
                        CorporateYear.Reassessment::provincialTax,
                        CorporateYear.Reassessment::balance)
                .containsExactly(
                        tuple(LocalDate.parse("2026-06-30"), Money.of(6_000), Money.of(8_300), Money.of(14_300)));
    }

    /**
     * The plan's first run where the later member's year doesn't end as its stand-in had it, and the run after it.
     * OpCo pays a deductible expense of $50,000 on December 1, 2026: its active business income for 2026 is $250,000,
     * where its stand-in at HoldCo's close, June 30, 2026, is its business income as it accrues, $300,000.
     * <ul>
     * <li>First run, HoldCo's close: as anAssociatedGroupAcrossYearEndsFilesEachAtItsYearEndInTheFirstRun, OpCo's
     *     steps first to the stand-in's $300,000 (60%), HoldCo files 40%, $200,000.</li>
     * <li>First run, OpCo's close, the group's last of 2026: OpCo's steps first (Ontario's 8.8041% a dollar against
     *     HoldCo's 8.3%), to its $250,000: 250,000 / 500,000 = 50.00%; HoldCo the rest, 50.00%, $250,000, all within
     *     its $300,000. It saves 50,000 x (8.8041% - 8.3%) more than LARGEST_INCOME_FIRST's (HoldCo's $300,000 first,
     *     OpCo $200,000), so it's filed. HoldCo is reassessed from $200,000 to $250,000: $50,000 more of its income
     *     deducts, its net tax down 50,000 x (19% - 13% + 8.3%) = $7,150.00, its GRIP down 72% x 50,000 = $36,000.</li>
     * <li>Second run, OpCo's 2026 as the first run filed it (50%): HoldCo's close has OpCo an outside associate at 50%
     *     and is left 50%, $250,000, filed. OpCo's close chooses the same agreement over both rows, so HoldCo's
     *     return doesn't move: no reassessment, and the plan's runs end there (YearsReassessedAcross).</li>
     * </ul>
     */
    @Test
    void aStandInThatMovedIsReassessedInTheFirstRunAndFiledOnInTheNext() {
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);
        var expense = List.<CorporateFlow.Scheduled>of(CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2026-12-01"))
                .amount(Money.of(50_000))
                .corporationId(OPCO)
                .expenseId(ExpenseId.of("consulting"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build());

        var first = run(JANUARY_1_2026, List.of(holdco, opco), expense).years().getFirst();

        assertThat(row(first, OPCO).activeBusinessIncome()).isEqualTo(Money.of(250_000));
        assertThat(percentage(first, HOLDCO)).isEqualTo(Rate.of("0.50"));
        assertThat(limit(first, HOLDCO)).isEqualTo(Money.of(250_000));
        assertThat(percentage(first, OPCO)).isEqualTo(Rate.of("0.50"));
        assertThat(limit(first, OPCO)).isEqualTo(Money.of(250_000));
        assertThat(first.reassessedAcross()).containsOnlyKeys(HOLDCO);
        var change = requireNonNull(first.reassessedAcross().get(HOLDCO));
        assertThat(change.netTax()).isEqualTo(Money.of(-7_150));
        assertThat(change.grip()).isEqualTo(Money.of(-36_000));

        var second = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        expense,
                        lastRunOf(OPCO, row(first, OPCO).tax()))
                .years()
                .getFirst();

        assertThat(second.reassessedAcross()).isEmpty();
        assertThat(percentage(second, HOLDCO)).isEqualTo(Rate.of("0.50"));
        assertThat(limit(second, HOLDCO)).isEqualTo(Money.of(250_000));
        assertThat(percentage(second, OPCO)).isEqualTo(Rate.of("0.50"));
        assertThat(limit(second, OPCO)).isEqualTo(Money.of(250_000));
        assertThat(row(second, HOLDCO).tax().netTax())
                .isEqualTo(row(first, HOLDCO).tax().netTax());
    }

    /** The plan's last run having filed the corporation's 2026 so, and nothing else. */
    private static LastRunPools lastRunOf(CorporationId id, CorporateTax filed) {
        return new LastRunPools() {
            @Override
            public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year) {
                return Collections.emptySortedMap();
            }

            @Override
            public @Nullable CorporateTax tax(CorporationId payer, Year year) {
                return payer.equals(id) && year.equals(Year.of(2026)) ? filed : null;
            }
        };
    }

    /**
     * The same two with December 31 years: one cohort a year, nothing across, the calendar group's request as before,
     * no outside associate on either row; largest income first, the tie in the plan's order: HoldCo 60.00%, OpCo
     * 40.00%, $300,000 and $200,000.
     */
    @Test
    void aDecember31GroupIsOneCohortWithNothingAcross() {
        var holdco = corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026);
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);

        var first =
                run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years().getFirst();

        assertThat(requireNonNull(first.taxRequest()).getCorporations())
                .allSatisfy(r -> assertThat(r.findOutsideAssociates()).isEmpty());
        assertThat(percentage(first, HOLDCO)).isEqualTo(Rate.of("0.60"));
        assertThat(percentage(first, OPCO)).isEqualTo(Rate.of("0.40"));
        assertThat(limit(first, HOLDCO)).isEqualTo(Money.of(300_000));
        assertThat(limit(first, OPCO)).isEqualTo(Money.of(200_000));
    }

    /**
     * M8: A June 30 HoldCo paying a quarterly GRIP pool dividend in step to Alex (across June 30, 2026) and to a
     * December 31 OpCo (across year ends): {@code dividendsToPeople(2026)} returns only 2026's payments across both
     * overlapping taxation years (T1 ending June 30, 2026 and T2 starting July 1, 2026), and {@code LastRunPools}
     * records {@code assumedOpening} ahead of June 30 and {@code openedWith} at June 30 so a second run uses T2's real
     * post-close opening.
     */
    @Test
    void poolDividendsInStepSpanYearEndAndRecordOpeningForNextRun() {
        var holdcoJson = """
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 200000, "minimumBalance": 0, "annualReturnRate": 0.0}
                  ],
                  "opening": {"notional": {"grip": 40000}},
                  "shareClasses": [{"id": "common", "_type": "COMMON"}],
                  "dividends": [
                    {"id": "grip-div", "shareClassId": "common", "type": "ELIGIBLE",
                     "amount": {"_type": "GENERAL_RATE_INCOME_POOL"},
                     "frequency": "QUARTERLY", "starts": {"_type": "DATE", "date": "2026-03-15"},
                     "ends": {"_type": "DATE", "date": "2028-12-31"}}
                  ]
                }""";
        var holdco = juneThirty(corporation(holdcoJson, ALEX, JANUARY_1_2026))
                .withShareholders(List.of(holder(ALEX, 50), holder(OPCO, 50)));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);
        var assumed = new HashMap<TaxYear, LastRunPools.OpeningOf>();
        var opened = new HashMap<TaxYear, LastRunPools.OpeningOf>();
        var pools = new LastRunPools() {
            @Override
            public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year) {
                return Collections.emptySortedMap();
            }

            @Override
            public void assumedOpening(CorporationId payer, TaxYear taxYear, OpeningOf a) {
                if (payer.equals(HOLDCO)) {
                    assumed.putIfAbsent(taxYear, a);
                }
            }

            @Override
            public void openedWith(CorporationId payer, TaxYear taxYear, OpeningOf o) {
                if (payer.equals(HOLDCO)) {
                    opened.put(taxYear, o);
                }
            }
        };
        var simulation = simulation(JANUARY_1_2026, List.of(holdco, opco), false, List.of(), pools);
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);

        var toPeople2026 = simulation.dividendsToPeople(Year.of(2026));
        assertThat(toPeople2026).isNotEmpty();
        assertThat(toPeople2026).allSatisfy(d -> assertThat(Year.from(d.date())).isEqualTo(Year.of(2026)));
        assertThat(assumed).containsKey(endingJune2027);
        List<CorporateFlow.Scheduled> paidToPeople = toPeople2026.stream()
                .map(d -> (CorporateFlow.Scheduled) CorporateFlow.Dividend.builder()
                        .date(d.date())
                        .amount(d.amount())
                        .corporationId(d.corporationId())
                        .type(d.type())
                        .holderId(d.holderId())
                        .elected(d.elected())
                        .origin(FlowOrigin.SCHEDULED)
                        .build())
                .toList();

        simulation.startHouseholdYear(Year.of(2026), paidToPeople);
        simulation.closeBefore(LocalDate.parse("2026-07-02"), paidToPeople, Set.of(), LoansNotRepaid.NONE);
        assertThat(opened).containsKey(endingJune2027);
        // After T1 paid its $40,000 GRIP pool out by June 30, 2026 ($20,000 to Alex + $20,000 to OpCo), T2 opens with
        // $0 GRIP (unlike run 1's assumption).
        assertThat(opened.get(endingJune2027).notional().grip()).isEqualTo(Money.ZERO);
        assertThat(assumed.get(endingJune2027).notional().grip()).isEqualTo(Money.of(40_000));
        simulation.yearEnded(Year.of(2026), paidToPeople, LoansNotRepaid.NONE);
    }

    /**
     * M8 (apart): A June 30 HoldCo paying a quarterly GRIP pool dividend to a December 31 OpCo apart from the
     * household: HoldCo's FY2026 pays its $40,000 GRIP in March and June 2026, closing on June 30 with $0 GRIP, so its
     * FY2027 (starting July 1, 2026) pays $0 in September and December 2026 (sized from the real June 30 close).
     */
    @Test
    void poolDividendsApartSizeNextYearFromRealClose() {
        var holdcoJson = """
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 200000, "minimumBalance": 0, "annualReturnRate": 0.0}
                  ],
                  "opening": {"notional": {"grip": 40000}},
                  "shareClasses": [{"id": "common", "_type": "COMMON"}],
                  "dividends": [
                    {"id": "grip-div", "shareClassId": "common", "type": "ELIGIBLE",
                     "amount": {"_type": "GENERAL_RATE_INCOME_POOL"},
                     "frequency": "QUARTERLY", "starts": {"_type": "DATE", "date": "2026-03-15"},
                     "ends": {"_type": "DATE", "date": "2028-12-31"}}
                  ]
                }""";
        var holdco =
                juneThirty(corporation(holdcoJson, ALEX, JANUARY_1_2026)).withShareholders(List.of(holder(OPCO, 100)));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);

        var years = run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years();
        var holdco2026 = row(years.getFirst(), HOLDCO);
        var holdco2027 = row(years.get(1), HOLDCO);

        assertThat(holdco2026.tax().schedule55().eligibleDividendsPaid()).isEqualTo(Money.of(40_000));
        assertThat(holdco2027.tax().schedule55().eligibleDividendsPaid()).isEqualTo(Money.ZERO);
    }

    /**
     * M5c (1): HoldCo (June 30) and OpCo (December 31), associated in 2026 and 2027. HoldCo earns $100,000 business
     * income in 2026 (paying Part I tax) and incurs a $150,000 deductible expense in 2027 (creating a $50,000
     * non-capital loss). HoldCo carries its 2027 non-capital loss back to 2026 without throwing M5c and receives its
     * carry-back refund while keeping the group's association with OpCo intact.
     */
    @Test
    void aLossInAGroupAssociatedAcrossYearEndsCarriesBackCleanly() {
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);
        var bigExpense = CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2027-03-15"))
                .amount(Money.of(350_000))
                .corporationId(HOLDCO)
                .expenseId(ExpenseId.of("loss"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();

        var years =
                run(JANUARY_1_2026, List.of(holdco, opco), List.of(bigExpense)).years();
        var holdco2027 = row(years.get(1), HOLDCO);

        assertThat(holdco2027.lossCarryBack()).isNotNull();
        assertThat(requireNonNull(holdco2027.lossCarryBack()).nonCapitalLosses())
                .containsKey(LocalDate.parse("2026-06-30"));
        assertThat(requireNonNull(holdco2027.lossCarryBack()).refund().isPositive())
                .isTrue();
    }

    /**
     * P4 (safe income on hand, s. 55(2) across year ends): OpCo (December 31, opening safe income $40,000) pays a
     * $60,000 non-eligible dividend to HoldCo (June 30) on March 15, 2026 (while OpCo's 2026 is open) and another
     * $40,000 on November 15, 2026 (both in OpCo's 2026). HoldCo's FY2026 receives the $40,000 safe income on March
     * 15's $60,000 dividend (deeming $20,000 a capital gain under s. 55(2)), and HoldCo's FY2027 receives $0 safe
     * income on November 15's $40,000 dividend (no double-counting of OpCo's opening safe income across HoldCo's two
     * taxation years).
     */
    @Test
    void safeIncomeOnHandAppliesAcrossYearEndsWithoutDoubleCounting() {
        var opcoJson = """
                {
                  "id": "opco",
                  "name": "OpCo",
                  "accounts": [
                    {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 200000, "minimumBalance": 0, "annualReturnRate": 0.0}
                  ],
                  "opening": {},
                  "openingSafeIncome": 40000,
                  "shareClasses": [{"id": "common", "_type": "COMMON"}]
                }""";
        var opco = corporation(opcoJson, ALEX, JANUARY_1_2026).withShareholders(List.of(holder(HOLDCO, 100)));
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var march = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-03-15"))
                .amount(Money.of(60_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .origin(FlowOrigin.SCHEDULED)
                .build();
        var november = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-11-15"))
                .amount(Money.of(40_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .origin(FlowOrigin.SCHEDULED)
                .build();

        var run1Pools = new RecordingPools();
        var run1 = simulation(JANUARY_1_2026, List.of(holdco, opco), true, List.of(march, november), run1Pools)
                .years();
        run1Pools.captureTaxes(run1);
        var run2Pools = run1Pools.forNextRun();
        var run2 = simulation(JANUARY_1_2026, List.of(holdco, opco), true, List.of(march, november), run2Pools)
                .years();

        for (var years : List.of(run1, run2)) {
            var holdco2026Row = requireNonNull(years.getFirst().taxRequest()).getCorporations().stream()
                    .filter(c -> c.getId().equals(HOLDCO))
                    .findFirst()
                    .orElseThrow();
            var holdco2027Row = requireNonNull(years.get(1).taxRequest()).getCorporations().stream()
                    .filter(c -> c.getId().equals(HOLDCO))
                    .findFirst()
                    .orElseThrow();

            assertThat(holdco2026Row.getDividendsReceived())
                    .singleElement()
                    .satisfies(d -> assertThat(d.findSafeIncome()).contains(Money.of(40_000)));
            assertThat(holdco2027Row.getDividendsReceived())
                    .singleElement()
                    .satisfies(d -> assertThat(d.findSafeIncome()).contains(Money.ZERO));
            // March's $20,000 excess and November's $40,000 excess are each deemed capital gains under s. 55(2)(c).
            assertThat(row(years.getFirst(), HOLDCO).tax().schedule6().capitalGainsOrLosses())
                    .isEqualTo(Money.of(20_000));
            assertThat(row(years.get(1), HOLDCO).tax().schedule6().capitalGainsOrLosses())
                    .isEqualTo(Money.of(40_000));
        }
        // Run 2 carries full-year safeIncomeByDay from Run 1's OpCo close, so HoldCo settles with zero reassessment.
        assertThat(run2.getFirst().holderReassessedAcross()).isEmpty();
    }

    /**
     * P4 (carry-back past a close & holder on figures): OpCo (December 31, NERDTOH $38,333, $100,000 investment
     * interest) pays HoldCo (June 30) a $100,000 non-eligible dividend on November 15, 2026; HoldCo files FY2027 (June
     * 30, 2027) on OpCo's 2026 figures (Part IV = $38,333). In 2027, OpCo incurs a $150,000 expense creating a
     * non-capital loss carried back to 2026 after HoldCo's FY2027 already closed, reducing OpCo's 2026 dividend refund
     * and reassessing HoldCo's Part IV (taken on HoldCo's FY2028 close, with no P4 throw).
     */
    @Test
    void carryBackPastACloseReassessesHolderOnFiguresAcrossYearEnds() {
        var opcoJson = """
                {
                  "id": "opco",
                  "name": "OpCo",
                  "accounts": [
                    {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 2000000, "minimumBalance": 0, "annualReturnRate": 0.05}
                  ],
                  "opening": {},
                  "shareClasses": [{"id": "common", "_type": "COMMON"}]
                }""";
        var opco = corporation(opcoJson, ALEX, JANUARY_1_2026).withShareholders(List.of(holder(HOLDCO, 100)));
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var div2026 = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-11-15"))
                .amount(Money.of(100_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .origin(FlowOrigin.SCHEDULED)
                .build();
        var loss2027 = CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2027-08-15"))
                .amount(Money.of(250_000))
                .corporationId(OPCO)
                .expenseId(ExpenseId.of("loss"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();

        var years = run(JANUARY_1_2026, List.of(holdco, opco), List.of(div2026, loss2027))
                .years();
        var holdco2028 = row(years.get(2), HOLDCO);

        assertThat(row(years.get(1), OPCO).lossCarryBack()).isNotNull();
        // HoldCo's FY2027 Part IV was reassessed down when OpCo carried 2027's loss back to 2026; the reassessment
        // notice and tax adjustment arrive on HoldCo's next close (FY2028).
        assertThat(holdco2028.reassessedByPayers()).isNotEmpty();
        assertThat(holdco2028.reassessedByPayers().getFirst().partIVTax().isNegative())
                .isTrue();
    }

    /**
     * P3 (2-run convergence): OpCo (December 31, $40,000 cash, $50,000 CDA, $300,000 business income, $80,000 expense
     * on March 1) declares a $40,000 capital dividend to HoldCo (June 30) on April 15, 2026. On Run 1, when HoldCo
     * closes on June 30, OpCo's Round 1 open run (no instalments yet) pays $35,000; when OpCo closes on December 31,
     * its settled monthly instalments leave less cash on April 15 so OpCo pays less than $35,000. Run 1 records
     * {@code settledPaidAcross} without throwing P3, and Run 2 feeds those settled flows into HoldCo's books and CDA
     * so HoldCo's received dividend matches OpCo's paid dividend to the cent.
     */
    @Test
    void payerPayingDifferentCashAtCloseRecordsSettledFlowsAndConvergesOnRun2() {
        var opcoJson = """
                {
                  "id": "opco",
                  "name": "OpCo",
                  "businessIncome": {"amount": {"_type": "FIXED", "value": 300000}},
                  "accounts": [
                    {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 40000, "minimumBalance": 0, "annualReturnRate": 0.0}
                  ],
                  "opening": {"federalTax": 60000, "provincialTax": 40000, "taxableIncome": 400000, "notional": {"cda": 50000}},
                  "instalments": "MONTHLY",
                  "shareClasses": [{"id": "common", "_type": "COMMON"}]
                }""";
        var opco = corporation(opcoJson, ALEX, JANUARY_1_2026).withShareholders(List.of(holder(HOLDCO, 100)));
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var marchExpense = CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2026-03-01"))
                .amount(Money.of(100_000))
                .corporationId(OPCO)
                .expenseId(ExpenseId.of("supplier"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();
        var aprilDiv = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-04-15"))
                .amount(Money.of(40_000))
                .corporationId(OPCO)
                .type(DividendType.CAPITAL)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .origin(FlowOrigin.SCHEDULED)
                .build();
        var run1Pools = new RecordingPools();
        var flows = List.<CorporateFlow.Scheduled>of(marchExpense, aprilDiv);

        var run1 = simulation(JANUARY_1_2026, List.of(holdco, opco), true, flows, run1Pools)
                .years();
        run1Pools.captureTaxes(run1);
        Money opcoPaidRun1 = bookedDividendTo(run1.getFirst(), OPCO, HOLDCO);
        Money holdcoReceivedRun1 = bookedDividendTo(run1.getFirst(), HOLDCO, HOLDCO);
        // OpCo's settled close paid less cash on April 15 than HoldCo's June 30 close assumed from OpCo's open run.
        assertThat(opcoPaidRun1).isLessThan(holdcoReceivedRun1);

        var run2Pools = run1Pools.forNextRun();
        var run2 = simulation(JANUARY_1_2026, List.of(holdco, opco), true, flows, run2Pools)
                .years();
        Money opcoPaidRun2 = bookedDividendTo(run2.getFirst(), OPCO, HOLDCO);
        Money holdcoReceivedRun2 = bookedDividendTo(run2.getFirst(), HOLDCO, HOLDCO);
        assertThat(holdcoReceivedRun2).isEqualTo(opcoPaidRun2);
        assertThat(row(run2.getFirst(), HOLDCO).cash())
                .isLessThan(row(run1.getFirst(), HOLDCO).cash());
    }

    /**
     * M5c (1) on a 3-cohort associated group (SubCo March 31, HoldCo June 30, OpCo December 31): HoldCo closes in the
     * middle cohort with a non-capital loss in 2027 (carried back to 2026) while SubCo has already closed and OpCo is
     * still open. {@code applyChosen} overlays OpCo's stand-in without duplicating SubCo (already in
     * {@code outsideAssociates}).
     */
    @Test
    void threeCohortGroupMiddleLossCarriesBackWithoutDuplicatingEarlierCohort() {
        var subcoJson = HOLDCO_300_JSON
                .replace("\"holdco\"", "\"subco\"")
                .replace("\"HoldCo\"", "\"SubCo\"")
                .replace("\"holdco-cash\"", "\"subco-cash\"");
        var subco = corporation(subcoJson, ALEX, JANUARY_1_2026).withTaxYearEnd(MonthDay.parse("--03-31"));
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);
        var bigExpense = CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2027-03-15"))
                .amount(Money.of(350_000))
                .corporationId(HOLDCO)
                .expenseId(ExpenseId.of("loss"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();

        var years = run(JANUARY_1_2026, List.of(subco, holdco, opco), List.of(bigExpense))
                .years();
        var holdco2027 = row(years.get(1), HOLDCO);

        assertThat(holdco2027.lossCarryBack()).isNotNull();
        assertThat(requireNonNull(holdco2027.lossCarryBack()).nonCapitalLosses())
                .containsKey(LocalDate.parse("2026-06-30"));
        assertThat(requireNonNull(holdco2027.lossCarryBack()).refund().isPositive())
                .isTrue();
    }

    /**
     * Defect 1 (end-to-end): OpCo (December 31, $20,000 opening NERDTOH) pays HoldCo (June 30) a $60,000 non-eligible
     * dividend on March 15, 2026. On Run 1, HoldCo files FY2026 with $0 Part IV (OpCo's 2026 not yet closed), so OpCo's
     * December 31 close reassesses HoldCo and populates {@code holderReassessedAcross}; on Run 2 (given Run 1's OpCo
     * return), HoldCo files on OpCo's true refund and {@code holderReassessedAcross} is empty.
     */
    @Test
    void holderReassessedAcrossPopulatesOnRun1AndSettlesOnRun2() {
        var opco =
                corporation(OPCO_WITH_RDTOH_JSON, ALEX, JANUARY_1_2026).withShareholders(List.of(holder(HOLDCO, 100)));
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var march = CorporateFlow.Dividend.builder()
                .date(MARCH_15_2026)
                .amount(Money.of(60_000))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .origin(FlowOrigin.SCHEDULED)
                .build();
        var run1Pools = new RecordingPools();

        var run1 = simulation(JANUARY_1_2026, List.of(holdco, opco), true, List.of(march), run1Pools)
                .years();
        assertThat(run1.getFirst().holderReassessedAcross()).singleElement().satisfies(h -> {
            assertThat(h.corporationId()).isEqualTo(HOLDCO);
            assertThat(h.taxYear())
                    .isEqualTo(TaxYear.builder()
                            .start(LocalDate.parse("2025-07-01"))
                            .end(LocalDate.parse("2026-06-30"))
                            .build());
            assertThat(h.change().netTax().isPositive()).isTrue();
        });

        run1Pools.captureTaxes(run1);
        var run2 = simulation(JANUARY_1_2026, List.of(holdco, opco), true, List.of(march), run1Pools.forNextRun())
                .years();
        assertThat(run2.getFirst().holderReassessedAcross()).isEmpty();
    }

    private static Money bookedDividendTo(CorporationsYear year, CorporationId bookOwner, CorporationId recipient) {
        return year.booked().getOrDefault(bookOwner, List.of()).stream()
                .filter(CorporateFlow.Dividend.class::isInstance)
                .filter(f -> f.findRecipient().filter(recipient::equals).isPresent())
                .map(CorporateFlow::amount)
                .collect(Money.summing());
    }

    /** Records a run's taxes, openings and settled cross-year-end flows to feed into a second run. */
    private static final class RecordingPools implements LastRunPools {
        private final Map<CorporationId, Map<Year, CorporateTax>> taxes = new HashMap<>();
        private final Map<CorporationId, Map<TaxYear, OpeningOf>> openings = new HashMap<>();
        private final Map<List<Object>, SettledPaidAcross> paidAcross = new HashMap<>();

        @Override
        public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year) {
            return Collections.emptySortedMap();
        }

        @Override
        public @Nullable CorporateTax tax(CorporationId payer, Year year) {
            return taxes.getOrDefault(payer, Map.of()).get(year);
        }

        @Override
        public @Nullable OpeningOf openingOf(CorporationId payer, TaxYear taxYear) {
            return openings.getOrDefault(payer, Map.of()).get(taxYear);
        }

        @Override
        public void openedWith(CorporationId payer, TaxYear taxYear, OpeningOf opened) {
            openings.computeIfAbsent(payer, _ -> new HashMap<>()).put(taxYear, opened);
        }

        @Override
        public @Nullable SettledPaidAcross paidAcross(CorporationId payer, CorporationId holder, TaxYear payerYear) {
            return paidAcross.get(List.of(payer, holder, payerYear));
        }

        @Override
        public void settledPaidAcross(
                CorporationId payer, CorporationId holder, TaxYear payerYear, SettledPaidAcross settled) {
            paidAcross.put(List.of(payer, holder, payerYear), settled);
        }

        void captureTaxes(List<CorporationsYear> years) {
            for (var year : years) {
                year.corporations()
                        .forEach((id, row) ->
                                taxes.computeIfAbsent(id, _ -> new HashMap<>()).put(year.year(), row.tax()));
            }
        }

        RecordingPools forNextRun() {
            var next = new RecordingPools();
            taxes.forEach((id, byYear) -> next.taxes.put(id, new HashMap<>(byYear)));
            openings.forEach((id, byYear) -> next.openings.put(id, new HashMap<>(byYear)));
            next.paidAcross.putAll(paidAcross);
            return next;
        }
    }

    /**
     * Defect 2 (nextYearBusinessLimit across year ends): HoldCo (June 30) and OpCo (December 31), associated in 2026.
     * OpCo earns $100,000 of passive investment interest in 2026 (grinding the group's 2027 business limit by
     * ($100,000 - $50,000) * 5 = $250,000 down to $250,000 under s. 125(5.1)(b)). Even when HoldCo's 2026 return does
     * not move at OpCo's close, HoldCo's 2026 row's {@code nextYearBusinessLimit} is refreshed from the calendar
     * year's full group request to $250,000 (not the $500,000 seen when HoldCo closed on June 30 before OpCo earned its
     * 2026 AAII).
     */
    @Test
    void nextYearBusinessLimitOfEarlierCohortRefreshedAtGroupsLastClose() {
        var opcoPassiveJson = """
                {
                  "id": "opco",
                  "name": "OpCo",
                  "accounts": [
                    {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 2000000, "minimumBalance": 0, "annualReturnRate": 0.05}
                  ],
                  "opening": {},
                  "shareClasses": [{"id": "common", "_type": "COMMON"}]
                }""";
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(opcoPassiveJson, ALEX, JANUARY_1_2026);

        var first =
                run(JANUARY_1_2026, List.of(holdco, opco), List.of()).years().getFirst();

        // OpCo's 2026 AAII ($100,000) + HoldCo's interest ($817) = $100,817 -> group's 2027 business limit is
        // $500,000 - 5 * $50,817 = $245,915 (both members agree; before OpCo's close HoldCo saw $500,000).
        assertThat(row(first, OPCO).tax().nextYearBusinessLimit()).isEqualTo(Money.of(245_915));
        assertThat(row(first, HOLDCO).tax().nextYearBusinessLimit()).isEqualTo(Money.of(245_915));
    }

    /**
     * Defect 3 (inter-corporate loan payment in plan's last calendar year by an open fiscal payer): HoldCo (June 30,
     * only $1,000 cash) borrows $100,000 from SubCo (also June 30) at 5% interest, with interest settled on December
     * 31. In 2028 (the plan's last calendar year), HoldCo's FY2029 (July 1, 2028 – June 30, 2029) never closes in the
     * plan, yet HoldCo cannot pay the $5,000 interest due December 31, 2028: {@code reconcileOpenAtPlanEnd} checks
     * HoldCo's open run through December 31, 2028 so the loan row records what HoldCo actually paid (under $5,000), not
     * the unpayable $5,000 committed as asked.
     */
    @Test
    void interCorporateLoanPaymentInLastCalendarYearCheckedAgainstOpenPayer() {
        var borrowerJson = """
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 10500, "minimumBalance": 0, "annualReturnRate": 0.0}
                  ],
                  "opening": {},
                  "shareClasses": [{"id": "common", "_type": "COMMON"}]
                }""";
        var lenderJson = """
                {
                  "id": "opco",
                  "name": "OpCo",
                  "accounts": [
                    {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true,
                     "balance": 50000, "minimumBalance": 0, "annualReturnRate": 0.0}
                  ],
                  "opening": {},
                  "shareClasses": [{"id": "common", "_type": "COMMON"}]
                }""";
        var holdco = juneThirty(corporation(borrowerJson, ALEX, JANUARY_1_2026));
        var opco = juneThirty(corporation(lenderJson, ALEX, JANUARY_1_2026));
        var loanId = InterCorporateLoanId.of("loan-1");
        var loan = InterCorporateLoan.builder()
                .id(loanId)
                .name("OpCo to HoldCo")
                .lenderId(OPCO)
                .borrowerId(HOLDCO)
                .advances(List.of(InterCorporateLoan.Advance.builder()
                        .amount(Money.of(100_000))
                        .build()))
                .interestRate(Rate.of("0.05"))
                .interestDeductible(true)
                .deductibleFrom(DeductibleFrom.INVESTMENT_INCOME)
                .build();

        var years = simulation(
                        JANUARY_1_2026,
                        List.of(holdco, opco),
                        true,
                        List.of(),
                        LastRunPools.NONE,
                        List.of(loan),
                        TrustPayoutsToCorporations.NONE)
                .years();
        var lastYear = years.getLast();
        var loan2028 = requireNonNull(lastYear.interCorporateLoans().get(loanId));

        // HoldCo had $10,500 cash: paid $5,000 in 2026 and $5,000 in 2027, leaving $500 on Dec 31, 2028 (< $5,000 due).
        assertThat(loan2028.interestPaid()).isEqualTo(Money.of(500));
        assertThat(loan2028.interestOwing()).isEqualTo(Money.of(4_500));
    }

    /**
     * V1c: HoldCo (June 30) starts September 1, 2026 with an opening return from June 30, 2026 and its 2025
     * {@code opening.precedingCalendarYear} ($100,000 AAII). On December 31, 2026 HoldCo IS valued (second year in
     * 2026), with its business limit ground 50% by its 2025 AAII; its real close on June 30, 2027 strips
     * {@code precedingCalendarYear} and uses its 2026 opening ($0 AAII, no grind).
     */
    @Test
    void aFirstTaxationYearWithPrecedingCalendarYearIsValuedOnDecember31() {
        var start = LocalDate.parse("2026-09-01");
        var withPreceding = HOLDCO_300_JSON.replace("\"accounts\":", """
                "opening": {
                    "precedingCalendarYear": {
                      "adjustedAggregateInvestmentIncome": 100000
                    }
                  },
                  "accounts":\
                """);
        var holdco = juneThirty(corporation(withPreceding, ALEX, start));

        var years = run(start, List.of(holdco), List.of()).years();

        var first = years.getFirst();
        assertThat(first.corporations()).isEmpty();
        assertThat(first.notValued()).isEmpty();
        var valued = requireNonNull(first.valued().get(HOLDCO));
        assertThat(valued.asked().getOpening().findPrecedingCalendarYear())
                .map(Opening.PrecedingCalendarYear::getAdjustedAggregateInvestmentIncome)
                .contains(Money.of(100_000));
        // 184 days / 365 of $500,000: A $252,054.79, line 410 $252,055; G = A × 5 × $50,000 / $500,000 = $126,027.40,
        // $126,027 (s. 125(5.1)(b) on A); line 426 $252,055 − $126,027 = $126,028.
        var valuedLimit = valued.row().tax().smallBusinessDeduction().businessLimit();
        assertThat(valuedLimit.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(100_000));
        assertThat(valuedLimit.reducedBusinessLimit()).isEqualTo(Money.of(126_028));
        // June 30, 2027 real close strips precedingCalendarYear and has $0 AAII grind.
        var closedLimit =
                row(years.get(1), HOLDCO).tax().smallBusinessDeduction().businessLimit();
        assertThat(closedLimit.adjustedAggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(closedLimit.reducedBusinessLimit()).isEqualTo(Money.of(500_000));
    }

    /**
     * V1b (connected corporations): OpCo (December 31, held wholly by HoldCo) opens with $20,000 NERDTOH and pays
     * HoldCo a $30,000 non-eligible dividend on November 15, 2026. On December 31, 2026 HoldCo (June 30, open) IS
     * valued: its valued cash includes the $30,000 received and its valued Part IV tax equals OpCo's 2026 dividend
     * refund (s. 186(1)(b)). Also tests two open non-December-31 connected corporations (OpCo March 31, HoldCo June 30)
     * valued together on December 31, 2026: a May 15 dividend (outside HoldCo's July 1–Dec 31 open year) is NOT
     * double-counted in HoldCo's valuation, while an October 15 dividend IS included.
     */
    @Test
    void connectedCorporationsAreValuedOnDecember31AcrossYearEnds() {
        var holdco = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var opcoJson = OPCO_JSON.replace("\"accounts\":", """
                "opening": {
                    "notional": { "nonEligibleRdtoh": 20000 }
                  },
                  "accounts":\
                """);
        var opco = corporation(opcoJson, ALEX, JANUARY_1_2026).withShareholders(List.of(holder(HOLDCO, 100)));
        var novDividend = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-11-15"))
                .amount(Money.of(30_000))
                .corporationId(OPCO)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.SCHEDULED)
                .build();

        var years =
                run(JANUARY_1_2026, List.of(holdco, opco), List.of(novDividend)).years();

        var first = years.getFirst();
        assertThat(first.notValued()).isEmpty();
        var opco2026 = row(first, OPCO);
        var holdcoValued = requireNonNull(first.valued().get(HOLDCO));
        assertThat(holdcoValued.row().tax().partIV().total())
                .isEqualTo(opco2026.tax().dividendRefund().total());
        assertThat(holdcoValued.row().tax().partIV().total().isPositive()).isTrue();

        // Two open non-December-31 corporations: OpCo (March 31) pays HoldCo (June 30) on May 15 (HoldCo's closed
        // 2025-07-01..2026-06-30 year) and October 15 (HoldCo's open 2026-07-01..2026-12-31 valuation).
        var opcoMarch = corporation(opcoJson, ALEX, JANUARY_1_2026)
                .withTaxYearEnd(MonthDay.parse("--03-31"))
                .withShareholders(List.of(holder(HOLDCO, 100)));
        var mayDiv = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-05-15"))
                .amount(Money.of(10_000))
                .corporationId(OPCO)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.SCHEDULED)
                .build();
        var octDiv = CorporateFlow.Dividend.builder()
                .date(LocalDate.parse("2026-10-15"))
                .amount(Money.of(20_000))
                .corporationId(OPCO)
                .recipientId(HOLDCO)
                .shareClassId(ShareClassId.of("common"))
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.SCHEDULED)
                .build();

        var bothOpen = run(JANUARY_1_2026, List.of(holdco, opcoMarch), List.of(mayDiv, octDiv))
                .years();
        assertThat(bothOpen.getFirst().notValued()).isEmpty();
        assertThat(bothOpen.getFirst().valued()).containsOnlyKeys(HOLDCO, OPCO);
        var holdcoOpenAsked =
                requireNonNull(bothOpen.getFirst().valued().get(HOLDCO)).asked();
        // Only the October 15 dividend ($20,000) falls in HoldCo's July 1–December 31 valuation window.
        Money receivedInValuation = holdcoOpenAsked.getDividendsReceived().stream()
                .map(d -> d.getDividends().total())
                .collect(Money.summing());
        assertThat(receivedInValuation).isEqualTo(Money.of(20_000));
    }

    /**
     * V1b (shareholder debt): HoldCo (June 30) holds a DueFromShareholderAccount with $100,000 owed by Alex and $5,000
     * of 2026 interest paid January 15, 2027. On December 31, 2026 HoldCo IS valued: its July 1 to December 31
     * valuation includes the s. 12(3) interest accrued in those 184 days ($5,000 - $5,000 × 181/365 = $2,520.55) in both
     * interest income and {@code dueFromShareholders}.
     */
    @Test
    void aCorporationOwedByItsShareholdersIsValuedWithAccruedInterestOnDecember31() {
        var debtId = AccountId.of("alex-debt");
        var debt = DueFromShareholderAccount.builder()
                .id(debtId)
                .shareholderId(ALEX)
                .advances(List.of(DueFromShareholderAccount.Advance.builder()
                        .year(Year.of(2025))
                        .amount(Money.of(100_000))
                        .build()))
                .interestPaid(List.of(DueFromShareholderAccount.InterestPaid.builder()
                        .year(Year.of(2026))
                        .date(LocalDate.parse("2027-01-15"))
                        .amount(Money.of(5_000))
                        .build()))
                .build()
                .startingOn(JANUARY_1_2026, LocalDate.parse("2025-06-30"));
        var base = juneThirty(corporation(HOLDCO_JSON, ALEX, JANUARY_1_2026));
        var accounts = new ArrayList<>(base.getAccounts());
        accounts.add(debt);
        var holdco = base.withAccounts(accounts);

        // June 30, 2026 closes with Jan 1–Jun 30 accrued interest ($2,479.45).
        var juneAccrued = CorporateFlow.InterestFromShareholder.builder()
                .date(LocalDate.parse("2026-06-30"))
                .amount(Money.ZERO)
                .income(Money.of("2479.45"))
                .corporationId(HOLDCO)
                .debtAccountId(debtId)
                .build();
        var janPaid = CorporateFlow.InterestFromShareholder.builder()
                .date(LocalDate.parse("2027-01-15"))
                .amount(Money.of(5_000))
                .income(Money.of("2520.55"))
                .corporationId(HOLDCO)
                .debtAccountId(debtId)
                .build();

        var years = run(JANUARY_1_2026, List.of(holdco), List.of(juneAccrued, janPaid))
                .years();

        var first = years.getFirst();
        assertThat(first.notValued()).isEmpty();
        var valued = requireNonNull(first.valued().get(HOLDCO));
        // July 1–Dec 31 accrued interest ($2,520.55) included in valued interest income and receivable.
        assertThat(valued.asked().getInvestmentIncome().getInterest()).isEqualTo(Money.of("2520.55"));
        assertThat(valued.row().findDueFromShareholders()).contains(Money.of("105000.00"));
        assertThat(valued.row().dueFromEachShareholder().get(ALEX)).isEqualTo(Money.of("105000.00"));
    }

    /**
     * V1b (suspended loss): HoldCo (June 30) holds a stock at a $20,000 unrealized loss, sells it to pay a November 15,
     * 2026 expense, and repurchases the same stock on November 20, 2026 (within 30 days, s. 40(3.4) suspends the loss).
     * On December 31, 2026 HoldCo IS valued with the suspended loss recorded in {@code suspendedAtYearEnd}, without
     * publishing or corrupting its real June 30, 2027 close.
     */
    @Test
    void aCorporationWithSuspendedLossesIsValuedWithoutPollutingTradeRecord() {
        var json = """
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    { "_type": "CHEQUING", "id": "holdco-cash", "balance": 0, "cashFlowAccount": true },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "holdco-inv",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "xeqt",
                            "name": "XEQT",
                            "security": "XEQT",
                            "balance": 80000,
                            "adjustedCostBase": 100000,
                            "annualReturnRate": 0
                          }
                        ]
                      }
                    }
                  ]
                }
                """;
        var holdco = juneThirty(corporation(json, ALEX, JANUARY_1_2026));
        var expenseNov = CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2026-11-15"))
                .amount(Money.of(10_000))
                .corporationId(HOLDCO)
                .expenseId(ExpenseId.of("fees"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();
        var incomeNov = CorporateFlow.BusinessIncome.builder()
                .date(LocalDate.parse("2026-11-20"))
                .amount(Money.of(20_000))
                .corporationId(HOLDCO)
                .build();
        var buyBackNov = CorporateFlow.Transfer.builder()
                .date(LocalDate.parse("2026-11-20"))
                .amount(Money.of(20_000))
                .corporationId(HOLDCO)
                .fromAccountId(AccountId.of("holdco-cash"))
                .toAccountId(AccountId.of("holdco-inv"))
                .origin(FlowOrigin.SCHEDULED)
                .build();

        var years = run(JANUARY_1_2026, List.of(holdco), List.of(expenseNov, incomeNov, buyBackNov))
                .years();

        var first = years.getFirst();
        assertThat(first.notValued()).isEmpty();
        var valued = requireNonNull(first.valued().get(HOLDCO));
        assertThat(valued.row().suspendedAtYearEnd()).isNotEmpty();
        // Real close on June 30, 2027 still succeeds cleanly and reports the suspended loss too.
        assertThat(row(years.get(1), HOLDCO).suspendedAtYearEnd()).isNotEmpty();
    }

    /**
     * V2c ({@code runTo} across year ends): HoldCo (June 30) and OpCo (December 31), associated, plan ends December 31,
     * 2028.
     * <ul>
     * <li>Day after last death (2029-01-01, no post-death flows): {@code runTo} returns empty (ShareValues winds up
     *     each from 2028's {@code atYearEnd()}).</li>
     * <li>Before HoldCo's year end (2029-04-01): both run to 2029-04-01 in one cohort.</li>
     * <li>Exact day after HoldCo's year end (2029-07-01): HoldCo closes 2029-06-30; OpCo runs to 2029-07-01.</li>
     * <li>After HoldCo's year end (2029-09-15): HoldCo closes 2029-06-30, then runs a second taxation year
     *     2029-07-01..2029-09-15 (with {@code precedingCalendarYear} and {@code firstYearBusinessLimit}) beside OpCo's
     *     2029-01-01..2029-09-15.</li>
     * </ul>
     */
    @Test
    void runToStepsCohortsAcrossYearEndsForLaterWindUpDays() {
        var holdco = juneThirty(corporation(HOLDCO_300_JSON, ALEX, JANUARY_1_2026));
        var opco = corporation(OPCO_300_JSON, ALEX, JANUARY_1_2026);

        var simJan1 = run(JANUARY_1_2026, List.of(holdco, opco), List.of());
        assertThat(simJan1.runTo(LocalDate.parse("2029-01-01"), List.of())).isEmpty();

        var simApr1 = run(JANUARY_1_2026, List.of(holdco, opco), List.of());
        var apr1 = simApr1.runTo(LocalDate.parse("2029-04-01"), List.of());
        assertThat(apr1).hasSize(1);
        assertThat(row(apr1.getFirst(), HOLDCO).taxYearStart()).isEqualTo(LocalDate.parse("2028-07-01"));
        assertThat(row(apr1.getFirst(), HOLDCO).taxYearEnd()).isEqualTo(LocalDate.parse("2029-04-01"));
        assertThat(row(apr1.getFirst(), OPCO).taxYearStart()).isEqualTo(LocalDate.parse("2029-01-01"));
        assertThat(row(apr1.getFirst(), OPCO).taxYearEnd()).isEqualTo(LocalDate.parse("2029-04-01"));

        var simJul1 = run(JANUARY_1_2026, List.of(holdco, opco), List.of());
        var jul1 = simJul1.runTo(LocalDate.parse("2029-07-01"), List.of());
        assertThat(jul1).hasSize(1);
        assertThat(row(jul1.getFirst(), HOLDCO).taxYearStart()).isEqualTo(LocalDate.parse("2029-07-01"));
        assertThat(row(jul1.getFirst(), HOLDCO).taxYearEnd()).isEqualTo(LocalDate.parse("2029-07-01"));
        assertThat(row(jul1.getFirst(), OPCO).taxYearEnd()).isEqualTo(LocalDate.parse("2029-07-01"));

        var simSep15 = run(JANUARY_1_2026, List.of(holdco, opco), List.of());
        var sep15 = simSep15.runTo(LocalDate.parse("2029-09-15"), List.of());
        assertThat(sep15).hasSize(1);
        assertThat(row(sep15.getFirst(), HOLDCO).taxYearStart()).isEqualTo(LocalDate.parse("2029-07-01"));
        assertThat(row(sep15.getFirst(), HOLDCO).taxYearEnd()).isEqualTo(LocalDate.parse("2029-09-15"));
        assertThat(row(sep15.getFirst(), OPCO).taxYearStart()).isEqualTo(LocalDate.parse("2029-01-01"));
        assertThat(row(sep15.getFirst(), OPCO).taxYearEnd()).isEqualTo(LocalDate.parse("2029-09-15"));
        var holdcoSepReq = requireNonNull(sep15.getFirst().taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(HOLDCO))
                .findFirst()
                .orElseThrow();
        assertThat(holdcoSepReq.getOpening().findPrecedingCalendarYear()).isPresent();
        assertThat(holdcoSepReq.findFirstYearBusinessLimit()).isPresent();
    }

    /** Its percentage of the group's business limit as filed (Schedule 23 column 5). */
    private static Rate percentage(CorporationsYear year, CorporationId id) {
        return requireNonNull(row(year, id)
                        .tax()
                        .smallBusinessDeduction()
                        .businessLimit()
                        .schedule23())
                .percentage();
    }

    /** Its business limit as filed (T2 line 410). */
    private static Money limit(CorporationsYear year, CorporationId id) {
        return row(year, id).tax().smallBusinessDeduction().businessLimit().businessLimit();
    }

    /** The return with its Schedule 23 percentage replaced. */
    private static CorporateTax atPercentage(CorporateTax tax, Rate percentage) {
        var deduction = tax.smallBusinessDeduction();
        var lines = deduction.businessLimit();
        var columns = requireNonNull(lines.schedule23());
        return tax.toBuilder()
                .smallBusinessDeduction(deduction.toBuilder()
                        .businessLimit(lines.toBuilder()
                                .schedule23(columns.toBuilder()
                                        .percentage(percentage)
                                        .build())
                                .build())
                        .build())
                .build();
    }

    /**
     * The corporations' run apart from the household: no funding rule, no pools paid, no wind-ups, nothing from a
     * round before, no trusts; Alex and Sam, unrelated, each alive through 2028, the plan's last year.
     */
    private CorporateSimulation run(
            LocalDate start, List<Corporation> corporations, List<CorporateFlow.Scheduled> flows) {
        return simulation(start, corporations, true, flows, LastRunPools.NONE);
    }

    /** The same corporations started in step with the household, which the test then drives as LockstepFunding does. */
    private CorporateSimulation inStep(LocalDate start, List<Corporation> corporations) {
        return simulation(start, corporations, false, List.of(), LastRunPools.NONE);
    }

    /**
     * @param apart run apart with {@code flows} (CorporateProjector.project), else only started
     * @param lastRun what the plan's last run found: none before the first
     */
    private CorporateSimulation simulation(
            LocalDate start,
            List<Corporation> corporations,
            boolean apart,
            List<CorporateFlow.Scheduled> flows,
            LastRunPools lastRun) {
        return simulation(start, corporations, apart, flows, lastRun, List.of(), TrustPayoutsToCorporations.NONE);
    }

    /** The same with these loans between the corporations and what the trusts pay them. */
    private CorporateSimulation simulation(
            LocalDate start,
            List<Corporation> corporations,
            boolean apart,
            List<CorporateFlow.Scheduled> flows,
            LastRunPools lastRun,
            List<InterCorporateLoan> loans,
            TrustPayoutsToCorporations trustPayouts) {
        return simulation(start, corporations, apart, flows, lastRun, loans, trustPayouts, List.of());
    }

    /** The same with these corporations' closings among the plan's events. */
    private CorporateSimulation simulation(
            LocalDate start,
            List<Corporation> corporations,
            boolean apart,
            List<CorporateFlow.Scheduled> flows,
            LastRunPools lastRun,
            List<InterCorporateLoan> loans,
            TrustPayoutsToCorporations trustPayouts,
            List<LifeEvent.CorporationClosing> closings) {
        return simulation(start, corporations, apart, flows, lastRun, loans, trustPayouts, closings, LawChanges.NONE);
    }

    /** The same with these stress-case law changes. */
    private CorporateSimulation simulation(
            LocalDate start,
            List<Corporation> corporations,
            boolean apart,
            List<CorporateFlow.Scheduled> flows,
            LastRunPools lastRun,
            List<InterCorporateLoan> loans,
            TrustPayoutsToCorporations trustPayouts,
            List<LifeEvent.CorporationClosing> closings,
            LawChanges lawChanges) {
        var timeline = Timeline.of(start, List.of(person(ALEX, "Alex"), person(SAM, "Sam")));
        var all = new ArrayList<LifeEvent>(timeline.peopleEvents());
        all.addAll(closings);
        var events = LifeEvents.of(all);
        var plan = CorporatePlan.builder()
                .corporations(corporations)
                .market(Market.constant(ASSUMPTIONS, Year.from(start)))
                .timeline(timeline)
                .events(events)
                .associations(Associations.of(associationCalculator, corporations, events, List.of(ALEX, SAM)))
                .shareholders(Shareholders.AS_ENTERED)
                .interCorporateLoans(loans)
                .lawChanges(lawChanges)
                .build();
        var policies = CorporatePolicies.builder()
                .funding(Map.of())
                .dividendPools(NO_POOLS)
                .lossHarvesting(LossHarvesting.OFF)
                .build();
        var windUps =
                CorporateWindUps.builder().policies(Map.of()).freezes(Map.of()).build();
        var round = CorporateRound.builder()
                .trades(new TradeRecord(
                        affiliation(corporations),
                        Map.of(),
                        new RequestCache<>(capitalProperty::calculate, 16),
                        CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                                .file()
                                .getSuperficialLossPeriodDays()))
                .elections(lastRun)
                .payrolls(Map.of())
                .yearEndValues((_, _) -> Associations.Worth.builder()
                        .paidOut(Map.of())
                        .frozen(Map.of())
                        .build())
                .trustPayouts(trustPayouts)
                .build();
        return apart
                ? projector.project(plan, policies, windUps, round, flows, projector.caches())
                : projector.start(plan, policies, windUps, round, projector.caches());
    }

    /** Each party affiliated with itself alone, each corporation's year end its own. */
    private static Affiliation affiliation(List<Corporation> corporations) {
        return new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
                return corporations.stream()
                        .filter(c -> c.getId().equals(corporation))
                        .findFirst()
                        .flatMap(Corporation::findTaxYearEnd);
            }
        };
    }

    /** The corporation of this JSON as the plan normalizes it in Ontario, held wholly by {@code holder}. */
    private Corporation corporation(String json, PersonId holder, LocalDate start) {
        var given = Json.mapper().readValue(json, Corporation.class);
        var normalized = corporationNormalizer
                .normalize(given, new HashSet<>(), start, Province.ON, List.of())
                .value();
        return normalized
                .withAccounts(normalized.getAccounts().stream()
                        .map(a -> accountNormalizer.normalize(a, ASSUMPTIONS))
                        .toList())
                .withShareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(holder)
                        .activeInBusiness(true)
                        .build()));
    }

    private static Corporation juneThirty(Corporation corporation) {
        return corporation.withTaxYearEnd(JUNE_30);
    }

    private static Corporation.Shareholder holder(PartyId holder, int shares) {
        return Corporation.Shareholder.builder()
                .holderId(holder)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(ShareClassId.of("common"))
                        .shares(BigDecimal.valueOf(shares))
                        .build()))
                .build();
    }

    /** Born January 1, 1960, their last year 2028; in Ontario. */
    private static Taxpayer person(PersonId id, String name) {
        return Taxpayer.builder()
                .id(id)
                .name(name)
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2030-01-01"))
                .lifeExpectancy(68)
                .residences(List.of(Residence.builder()
                        .from(LocalDate.MIN)
                        .province(Province.ON)
                        .build()))
                .opening(Taxpayer.Opening.builder()
                        .undeductedRrspPremiums(Money.ZERO)
                        .build())
                .build();
    }

    /** HoldCo's deductible expense of $1,000 on the day. */
    private static CorporateFlow.Expense expense(LocalDate day) {
        return CorporateFlow.Expense.builder()
                .date(day)
                .amount(Money.of(1_000))
                .corporationId(HOLDCO)
                .expenseId(ExpenseId.of("bookkeeping"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .build();
    }

    private static CorporateYear row(CorporationsYear year, CorporationId id) {
        return requireNonNull(year.corporations().get(id), () -> id + " has no row in " + year.year());
    }

    /** The pools its year's return opened with, as filed. */
    private static NotionalAccounts opening(CorporationsYear year, CorporationId id) {
        return requireNonNull(year.taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow()
                .getOpening()
                .getNotional();
    }

    private static Year[] years(int first, int last) {
        return IntStream.rangeClosed(first, last).mapToObj(Year::of).toArray(Year[]::new);
    }
}
