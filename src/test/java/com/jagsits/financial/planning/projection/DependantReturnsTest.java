package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord;
import java.time.Year;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Verifies dependant single-person tax returns, school tuition transfers (T1 line 32400), and carryforwards. */
class DependantReturnsTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void dependantWithIncomeFilesReturnAndReducesInfirmCaregiverCredit() {
        var alex = PersonId.of("alex");
        var child = PersonId.of("child");

        var baseProj = project(planJson(true, "[]", ""));
        var incProj = project(planJson(true, "[]", """
                ,{
                  "_type": "SALARY",
                  "id": "child-job",
                  "personId": "child",
                  "amount": { "_type": "FIXED", "value": 25000 },
                  "starts": { "_type": "DATE", "date": "2026-01-01" },
                  "ends": { "_type": "DATE", "date": "2026-12-31" },
                  "toAccountId": "cash"
                }
                """));

        var baseYear = baseProj.years().getFirst().household();
        var incYear = incProj.years().getFirst().household();

        assertThat(baseYear.dependantTaxes()).isNull();
        assertThat(incYear.dependantTaxes()).containsKey(child);

        var childTax = incYear.dependantTaxes().get(child).nominal();
        assertThat(childTax.totalIncome()).isEqualTo(Money.of(25_000));
        assertThat(childTax.netIncome()).isEqualTo(Money.of(25_000));
        assertThat(childTax.totalTax()).isGreaterThan(Money.ZERO);

        var baseParentTax = baseYear.taxes().get(alex).nominal();
        var incParentTax = incYear.taxes().get(alex).nominal();
        assertThat(incParentTax.federalCreditsAtRate()).isLessThan(baseParentTax.federalCreditsAtRate());
    }

    @Test
    void dependantWithSchoolTuitionTransfersUpToFiveThousandToParentAndCarriesForwardRemainder() {
        var alex = PersonId.of("alex");
        var student = PersonId.of("child");

        var proj = project(planJson(false, """
                [
                  { "from": "2026-09", "to": "2026-12", "attendance": "FULL_TIME", "tuition": 8000 }
                ]
                """, """
                ,{
                  "_type": "OTHER",
                  "id": "student-2027",
                  "personId": "child",
                  "amount": { "_type": "FIXED", "value": 30000 },
                  "starts": { "_type": "DATE", "date": "2027-01-01" },
                  "ends": { "_type": "DATE", "date": "2027-12-31" },
                  "toAccountId": "cash"
                }
                """));

        var year2026 = proj.years().stream()
                .filter(y -> y.year().equals(Year.of(2026)))
                .findFirst()
                .orElseThrow()
                .household();
        var year2027 = proj.years().stream()
                .filter(y -> y.year().equals(Year.of(2027)))
                .findFirst()
                .orElseThrow()
                .household();

        var student2026 = year2026.dependantTaxes().get(student).nominal();
        assertThat(student2026.schedule11()).isNotNull();
        assertThat(student2026.schedule11().tuitionFees()).isEqualTo(Money.of(8_000));
        assertThat(student2026.schedule11().transferred()).isEqualTo(Money.of(5_000));
        assertThat(student2026.schedule11().unusedCarriedForward()).isEqualTo(Money.of(3_000));

        var parent2026 = year2026.taxes().get(alex).nominal();
        assertThat(parent2026.federalCredits().tuitionFromChildren()).isEqualTo(Money.of(5_000));

        var student2027 = year2027.dependantTaxes().get(student).nominal();
        assertThat(student2027.schedule11()).isNotNull();
        assertThat(student2027.schedule11().unusedCarriedIn()).isEqualTo(Money.of(3_000));
        assertThat(student2027.schedule11().unusedClaimed()).isEqualTo(Money.of(3_000));
    }

    @Test
    void dependantWithOverThreeFullTimeSchoolMonthsIsExcludedFromCwb() {
        var student = PersonId.of("child");
        String summerWages = """
                ,{
                  "_type": "SALARY",
                  "id": "summer-job",
                  "personId": "child",
                  "amount": { "_type": "FIXED", "value": 12000 },
                  "starts": { "_type": "DATE", "date": "2026-01-01" },
                  "ends": { "_type": "DATE", "date": "2026-12-31" },
                  "toAccountId": "cash"
                }
                """;
        // Birth 2007-01-01 -> age 19 in 2026; $12,000 salary < $27,392 -> single CWB $1,665 unless student > 13 weeks.
        var fullTimeFourMonths = project(planJson(false, """
                [
                  { "from": "2026-09", "to": "2026-12", "attendance": "FULL_TIME", "tuition": 0 }
                ]
                """, summerWages));
        var fullTimeThreeMonths = project(planJson(false, """
                [
                  { "from": "2026-09", "to": "2026-11", "attendance": "FULL_TIME", "tuition": 0 }
                ]
                """, summerWages));
        var partTimeFourMonths = project(planJson(false, """
                [
                  { "from": "2026-09", "to": "2026-12", "attendance": "PART_TIME", "tuition": 0 }
                ]
                """, summerWages));

        var fourFull = fullTimeFourMonths
                .years()
                .getFirst()
                .household()
                .dependantTaxes()
                .get(student)
                .nominal();
        var threeFull = fullTimeThreeMonths
                .years()
                .getFirst()
                .household()
                .dependantTaxes()
                .get(student)
                .nominal();
        var fourPart = partTimeFourMonths
                .years()
                .getFirst()
                .household()
                .dependantTaxes()
                .get(student)
                .nominal();

        assertThat(fourFull.workersBenefitDeemedPaid()).isEqualTo(Money.ZERO);
        assertThat(threeFull.workersBenefitDeemedPaid()).isEqualTo(Money.of(1_665));
        assertThat(fourPart.workersBenefitDeemedPaid()).isEqualTo(Money.of(1_665));
    }

    @Test
    void singleTaxpayerClaimsNonInfirmParentEligibleDependantUntilLifeExpectancyAndNoChildCredits() {
        var alex = PersonId.of("alex");
        var pat = PersonId.of("pat");
        String requestJson = """
                {
                  "startDate": "2026-01-01",
                  "assumptions": {
                    "inflationRate": 0,
                    "annualReturnRate": 0
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51,
                      "cpp": {
                        "_type": "EARNINGS",
                        "starts": { "_type": "AGE", "personId": "alex", "age": 65 },
                        "disabilities": [
                          { "from": "2026-01" }
                        ],
                        "earnings": {
                          "2020": 60000,
                          "2021": 60000,
                          "2022": 60000,
                          "2023": 60000,
                          "2024": 60000,
                          "2025": 60000
                        }
                      }
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "pat",
                      "name": "Pat",
                      "type": "PARENT_OR_GRANDPARENT",
                      "descendantIds": ["alex"],
                      "birthDate": "1946-01-01",
                      "lifeExpectancy": 80,
                      "infirm": false,
                      "disabilityTaxCredit": false
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "cashFlowAccount": true
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" },
                      "toAccountId": "cash"
                    },
                    {
                      "_type": "OTHER",
                      "id": "pat-income",
                      "personId": "pat",
                      "amount": { "_type": "FIXED", "value": 5000 },
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": []
                  }
                }
                """;
        var proj = project(requestJson);

        var y2026 = proj.years().get(0);
        var y2027 = proj.years().get(1);

        // Non-infirm parent qualifies for s. 118(1)(b)(ii)(D) reduced by parent's $5,000 income ($16,452 - $5,000 =
        // $11,452).
        var tax2026 = y2026.household().taxes().get(alex).nominal();
        assertThat(tax2026.federalCredits().eligibleDependant()).isEqualTo(Money.of(11_452));
        assertThat(y2026.household().dependantTaxes()).containsKey(pat);
        assertThat(y2026.ages()).containsKey(pat);
        assertThat(y2026.household().childBenefits()).isNull();
        assertThat(y2026.household()
                        .governmentPensions()
                        .get(alex)
                        .nominal()
                        .cpp()
                        .children())
                .isEqualTo(Money.ZERO);

        // After Pat's lifeExpectancy (80 -> 2026), Pat has no age, no return, no income paid, and no claim in 2027.
        var tax2027 = y2027.household().taxes().get(alex).nominal();
        assertThat(tax2027.federalCredits().eligibleDependant()).isEqualTo(Money.ZERO);
        assertThat(y2027.household().dependantTaxes()).isNull();
        assertThat(y2027.ages()).doesNotContainKey(pat);

        // Mapped child benefit, sales tax credit, and CPP requests all ignore PARENT_OR_GRANDPARENT.
        var req = json.readValue(requestJson, ProjectionRequest.class);
        var householdRequests = fromPlan.calculatorRequests(
                ProjectionEngine.FromPlanRequest.builder().plan(req).build());
        assertThat(householdRequests.childBenefits().getChildren()).isEmpty();
        assertThat(householdRequests.salesTaxCredits().getIndividual().getChildren())
                .isEmpty();
        assertThat(householdRequests.salesTaxCredits().getIndividual().findMarriedOrParentSince())
                .isEmpty();

        var personRequests = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                .plan(req)
                .subject(ProjectionEngine.FromPlanRequest.Subject.OfPerson.builder()
                        .personId(alex)
                        .build())
                .build());
        assertThat(((CppEarningsRecord) personRequests.cpp().getSource()).getFamilyAllowanceMonths())
                .isEmpty();

        // YoungestDependantAge refuses a plan whose only dependant is PARENT_OR_GRANDPARENT.
        var youngestReq = json.readValue("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "pat",
                      "name": "Pat",
                      "type": "PARENT_OR_GRANDPARENT",
                      "birthDate": "1946-01-01"
                    }
                  ],
                  "accounts": [{ "_type": "CHEQUING", "id": "cash", "ownerId": "alex", "balance": 50000 }],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "YOUNGEST_DEPENDANT_AGE", "age": 18 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex" }
                }
                """, ProjectionRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(youngestReq))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("needs a child dependant in the plan");
    }

    @Test
    void emptyDescendantIdsInTwoTaxpayerPlanRelatesParentToBothWithoutMakingTaxpayersSiblings() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var pat = PersonId.of("pat");
        var req = json.readValue("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "sam",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "pat",
                      "name": "Pat",
                      "type": "PARENT_OR_GRANDPARENT",
                      "birthDate": "1946-01-01"
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": ["alex", "sam"],
                      "startDate": "2010-01-01",
                      "endDate": "2020-01-01",
                      "divorceDate": "2021-01-01"
                    }
                  ],
                  "accounts": [{ "_type": "CHEQUING", "id": "cash", "ownerId": "alex", "balance": 50000 }],
                  "budget": { "ageBasisPersonId": "alex" }
                }
                """, ProjectionRequest.class);
        var events = engine.calendar(req).events();
        assertThat(events.isRelated(pat, alex, Year.of(2026))).isTrue();
        assertThat(events.isRelated(pat, sam, Year.of(2026))).isTrue();
        assertThat(events.isRelated(alex, sam, Year.of(2026))).isFalse();
    }

    @Test
    void dependantTaxIsPaidFromHouseholdCashAndRefundableCreditIsCollected() {
        var child = PersonId.of("child");
        // $50,000 salary in 2026 (above CWB phase-out): positive net tax paid in 2027 (April 30 balance);
        // $12,000 salary in 2027 (last year, not a student): CWB refund ($1,665) collected on December 31, 2027.
        var proj = project(planJson(false, "[]", """
                ,{
                  "_type": "SALARY",
                  "id": "child-2026",
                  "personId": "child",
                  "amount": { "_type": "FIXED", "value": 50000 },
                  "starts": { "_type": "DATE", "date": "2026-01-01" },
                  "ends": { "_type": "DATE", "date": "2026-12-31" },
                  "toAccountId": "cash"
                },
                {
                  "_type": "SALARY",
                  "id": "child-2027",
                  "personId": "child",
                  "amount": { "_type": "FIXED", "value": 12000 },
                  "starts": { "_type": "DATE", "date": "2027-01-01" },
                  "ends": { "_type": "DATE", "date": "2027-12-31" },
                  "toAccountId": "cash"
                }
                """));
        var base = project(planJson(false, "[]", ""));

        var y2026 = proj.years().get(0);
        var y2027 = proj.years().get(1);
        var childTax2026 = y2026.household().dependantTaxes().get(child).nominal();
        var childTax2027 = y2027.household().dependantTaxes().get(child).nominal();
        assertThat(childTax2026.totalTax()).isGreaterThan(Money.ZERO);
        assertThat(childTax2026.workersBenefitDeemedPaid()).isEqualTo(Money.ZERO);
        assertThat(childTax2027.workersBenefitDeemedPaid()).isEqualTo(Money.of(1_709));
        assertThat(y2026.nominal().flows().personalTax())
                .isEqualTo(base.years().get(0).nominal().flows().personalTax().plus(childTax2026.totalTax()));
        // Cash at end of 2027 drops by 2026 tax paid and rises by 2027 CWB refund (net of 2027 tax).
        Money expectedDelta = childTax2027
                .workersBenefitDeemedPaid()
                .minus(childTax2026.totalTax())
                .minus(childTax2027.totalTax());
        assertThat(y2027.nominal()
                        .cashBalance()
                        .minus(base.years().get(1).nominal().cashBalance()))
                .isEqualTo(expectedDelta);
    }

    @Test
    void dependantCorporateDividendsAreTaxedUnderTosiForMinorAndExcludedForAdultWhenTosiFree() {
        var minor = PersonId.of("minor");
        var adult = PersonId.of("adult");
        String requestJson = """
                {
                  "startDate": "2026-01-01",
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "minor",
                      "name": "Minor",
                      "birthDate": "2015-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "adult",
                      "name": "Adult",
                      "birthDate": "1995-01-01"
                    }
                  ],
                  "accounts": [
                    { "_type": "CHEQUING", "id": "cash", "ownerId": "alex", "balance": 50000, "cashFlowAccount": true }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [
                        { "id": "common", "_type": "COMMON", "paidUpCapital": 100 }
                      ],
                      "shareholders": [
                        { "holderId": "alex", "holdings": [{ "shareClassId": "common", "shares": 50 }], "activeInBusiness": true },
                        { "holderId": "minor", "holdings": [{ "shareClassId": "common", "shares": 25 }] },
                        { "holderId": "adult", "holdings": [{ "shareClassId": "common", "shares": 25 }], "tosiExcluded": true }
                      ],
                      "accounts": [
                        { "_type": "CHEQUING", "id": "corp-cash", "balance": 100000 }
                      ],
                      "dividends": [
                        {
                          "id": "div-1",
                          "shareClassId": "common",
                          "type": "NON_ELIGIBLE",
                          "amount": { "_type": "FIXED", "value": 40000 },
                          "frequency": "SINGLE",
                          "starts": { "_type": "DATE", "date": "2026-06-01" }
                        }
                      ]
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex", "expenses": [], "transfers": [] }
                }
                """;
        var proj = project(requestJson);
        var y2026 = proj.years().getFirst();
        var minorTax = y2026.household().dependantTaxes().get(minor).nominal();
        var adultTax = y2026.household().dependantTaxes().get(adult).nominal();
        assertThat(minorTax.splitNonEligibleDividends()).isEqualTo(Money.of(10_000));
        assertThat(minorTax.totalTax()).isGreaterThan(adultTax.totalTax());
        assertThat(adultTax.splitNonEligibleDividends()).isEqualTo(Money.ZERO);
        assertThat(adultTax.income().nonEligibleDividends()).isEqualTo(Money.of(10_000));
        assertThat(proj.warnings()).extracting(w -> w.nominal().code()).containsExactly("TOSI");
        assertThat(proj.warnings().getFirst().nominal().about()).contains(minor);
    }

    @Test
    void dependantCrossYearSuperficialLossReassessesPriorYearReturnWithoutDoubleCounting() {
        var child = PersonId.of("child");
        // Adult child (born 2000-01-01):
        // - 2026-06-01: sells kid-gain ($20,000 proceeds, $10,000 ACB) -> +$10,000 capital gain.
        // - 2026-12-20: sells half of kid-loss ($10,000 proceeds, $15,000 ACB) -> -$5,000 capital loss.
        // - 2027-01-10 (within 30 days): buys $10,000 of XEQT in kid-loss -> denies 2026's -$5,000 loss (ITA
        //   s. 40(2)(g)(i)), reassessing 2026 to $5,000 taxable capital gains and adding $5,000 to kid-loss ACB
        //   (s. 53(1)(f)(i), total ACB $30,000).
        // - 2027-06-01: sells all of kid-loss ($20,000 proceeds, $30,000 ACB) -> -$10,000 capital loss ($5,000 net
        //   capital loss carried forward to 2028; no double counting of the denied $5,000).
        String requestJson = """
                {
                  "startDate": "2026-01-01",
                  "harvestLosses": false,
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0, "chequingReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2028-12-31",
                      "lifeExpectancy": 58
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2000-01-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "CHEQUING",
                      "id": "kid-cash",
                      "ownerId": "child",
                      "balance": 20000,
                      "annualReturnRate": 0
                    },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "kid-gain",
                      "ownerId": "child",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "gain-etf",
                            "name": "Gain ETF",
                            "balance": 20000,
                            "annualReturnRate": 0,
                            "security": "GAIN",
                            "adjustedCostBase": 10000
                          }
                        ]
                      }
                    },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "kid-loss",
                      "ownerId": "child",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "xeqt-etf",
                            "name": "XEQT ETF",
                            "balance": 20000,
                            "annualReturnRate": 0,
                            "security": "XEQT",
                            "adjustedCostBase": 30000
                          }
                        ]
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "child-salary",
                      "personId": "child",
                      "amount": { "_type": "FIXED", "value": 30000 },
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2028-12-31" },
                      "toAccountId": "kid-cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "sell-gain-2026",
                        "amount": { "_type": "FIXED", "value": 20000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "kid-gain",
                        "toAccountId": "kid-cash"
                      },
                      {
                        "id": "sell-loss-dec-2026",
                        "amount": { "_type": "FIXED", "value": 10000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-12-20" },
                        "fromAccountId": "kid-loss",
                        "toAccountId": "kid-cash"
                      },
                      {
                        "id": "rebuy-jan-2027",
                        "amount": { "_type": "FIXED", "value": 10000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2027-01-10" },
                        "fromAccountId": "kid-cash",
                        "toAccountId": "kid-loss"
                      },
                      {
                        "id": "sell-all-2027",
                        "amount": { "_type": "FIXED", "value": 20000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2027-06-01" },
                        "fromAccountId": "kid-loss",
                        "toAccountId": "kid-cash"
                      }
                    ]
                  }
                }
                """;
        var proj = project(requestJson);
        var y2026 = proj.years().get(0);
        var y2027 = proj.years().get(1);

        var child2026 = y2026.household().dependantTaxes().get(child).nominal();
        assertThat(child2026.taxableCapitalGains()).isEqualTo(Money.of(5_000));
        assertThat(y2027.nominal().flows().reassessedTax()).isGreaterThan(Money.ZERO);

        var child2027 = y2027.household().dependantTaxes().get(child).nominal();
        assertThat(child2027.netCapitalLosses()).containsEntry(Year.of(2027), Money.of(5_000));
    }

    @Test
    void dependantNetCapitalLossCarriesForwardAcrossYears() {
        var child = PersonId.of("child");
        String requestJson = """
                {
                  "startDate": "2026-01-01",
                  "harvestLosses": false,
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0, "chequingReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2000-01-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "CHEQUING",
                      "id": "kid-cash",
                      "ownerId": "child",
                      "balance": 10000,
                      "annualReturnRate": 0
                    },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "kid-loss",
                      "ownerId": "child",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "loss-etf",
                            "name": "Loss ETF",
                            "balance": 10000,
                            "annualReturnRate": 0,
                            "adjustedCostBase": 20000
                          }
                        ]
                      }
                    },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "kid-gain",
                      "ownerId": "child",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "gain-etf",
                            "name": "Gain ETF",
                            "balance": 20000,
                            "annualReturnRate": 0,
                            "adjustedCostBase": 10000
                          }
                        ]
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "child-salary-2027",
                      "personId": "child",
                      "amount": { "_type": "FIXED", "value": 30000 },
                      "starts": { "_type": "DATE", "date": "2027-01-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" },
                      "toAccountId": "kid-cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "sell-loss-2026",
                        "amount": { "_type": "FIXED", "value": 10000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "kid-loss",
                        "toAccountId": "kid-cash"
                      },
                      {
                        "id": "sell-gain-2027",
                        "amount": { "_type": "FIXED", "value": 20000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2027-06-01" },
                        "fromAccountId": "kid-gain",
                        "toAccountId": "kid-cash"
                      }
                    ]
                  }
                }
                """;
        var proj = project(requestJson);
        var child2026 =
                proj.years().get(0).household().dependantTaxes().get(child).nominal();
        var child2027 =
                proj.years().get(1).household().dependantTaxes().get(child).nominal();

        assertThat(child2026.netCapitalLosses()).containsEntry(Year.of(2026), Money.of(5_000));
        assertThat(child2027.findNetCapitalLossDeduction()).contains(Money.of(5_000));
        assertThat(child2027.netCapitalLosses()).isEmpty();
        assertThat(child2027.taxableIncome()).isEqualTo(Money.of(30_000));
    }

    @Test
    void zeroTaxDependantCarriesUnusedRrspContributionsForwardInsteadOfWastingThem() {
        var child = PersonId.of("child");
        // 2026: $20,000 salary -> accrues $3,600 RRSP room for 2027.
        // 2027: $8,000 salary ($0 tax payable) + $3,600 RRSP contribution -> deducts $0, carries $3,600 forward.
        // 2028: $40,000 salary + $1,440 new RRSP contribution -> deducts all $5,040, carries $0 forward.
        String requestJson = """
                {
                  "startDate": "2026-01-01",
                  "harvestLosses": false,
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0, "chequingReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2028-12-31",
                      "lifeExpectancy": 58
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2000-01-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RRSP",
                      "id": "kid-rrsp",
                      "ownerId": "child",
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "child-2026",
                      "personId": "child",
                      "amount": { "_type": "FIXED", "value": 20000 },
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2026-12-31" },
                      "toAccountId": "cash"
                    },
                    {
                      "_type": "SALARY",
                      "id": "child-2027",
                      "personId": "child",
                      "amount": { "_type": "FIXED", "value": 8000 },
                      "starts": { "_type": "DATE", "date": "2027-01-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" },
                      "toAccountId": "cash"
                    },
                    {
                      "_type": "SALARY",
                      "id": "child-2028",
                      "personId": "child",
                      "amount": { "_type": "FIXED", "value": 40000 },
                      "starts": { "_type": "DATE", "date": "2028-01-01" },
                      "ends": { "_type": "DATE", "date": "2028-12-31" },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "kid-rrsp-contrib",
                        "amount": { "_type": "RRSP_ROOM" },
                        "frequency": "YEARLY",
                        "starts": { "_type": "DATE", "date": "2026-03-15" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-rrsp"
                      }
                    ]
                  }
                }
                """;
        var proj = project(requestJson);
        var y2027 = proj.years().get(1).household();
        var y2028 = proj.years().get(2).household();

        assertThat(y2027.accounts().get(AccountId.of("kid-rrsp")).nominal().closing())
                .isEqualTo(Money.of(3_600));
        var tax2027 = y2027.dependantTaxes().get(child).nominal();
        assertThat(tax2027.totalTax()).isEqualTo(Money.ZERO);
        assertThat(tax2027.rrspDeduction()).isEqualTo(Money.ZERO);
        var rrsp2027 = y2027.contributionRoom().get(child).nominal().rrsp();
        assertThat(rrsp2027.contributed()).isEqualTo(Money.of(3_600));
        assertThat(rrsp2027.deducted()).isEqualTo(Money.ZERO);
        assertThat(rrsp2027.carriedForward()).isEqualTo(Money.of(3_600));

        var tax2028 = y2028.dependantTaxes().get(child).nominal();
        assertThat(tax2028.rrspDeduction()).isEqualTo(Money.of(5_040));
        var rrsp2028 = y2028.contributionRoom().get(child).nominal().rrsp();
        assertThat(rrsp2028.deducted()).isEqualTo(Money.of(5_040));
        assertThat(rrsp2028.carriedForward()).isEqualTo(Money.ZERO);
    }

    @Test
    void enteredNonCorporateDependantDividendsFlowIntoDependantYearAndTotalsAndReturns() {
        var child = PersonId.of("child");
        var capOnly = PersonId.of("capOnly");
        String requestJson = """
                {
                  "startDate": "2026-01-01",
                  "assumptions": { "inflationRate": 0, "annualReturnRate": 0 },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2015-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "capOnly",
                      "name": "Taylor",
                      "birthDate": "2000-01-01"
                    }
                  ],
                  "accounts": [
                    { "_type": "CHEQUING", "id": "cash", "ownerId": "alex", "balance": 50000, "cashFlowAccount": true }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [
                        { "id": "common", "_type": "COMMON", "paidUpCapital": 100 }
                      ],
                      "shareholders": [
                        { "holderId": "alex", "holdings": [{ "shareClassId": "common", "shares": 75 }], "activeInBusiness": true },
                        { "holderId": "child", "holdings": [{ "shareClassId": "common", "shares": 25 }] }
                      ],
                      "accounts": [
                        { "_type": "CHEQUING", "id": "corp-cash", "balance": 100000 }
                      ],
                      "dividends": [
                        {
                          "id": "div-1",
                          "shareClassId": "common",
                          "type": "NON_ELIGIBLE",
                          "amount": { "_type": "FIXED", "value": 16000 },
                          "frequency": "SINGLE",
                          "starts": { "_type": "DATE", "date": "2026-06-01" }
                        }
                      ]
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "DIVIDEND",
                      "id": "child-elig",
                      "personId": "child",
                      "dividendType": "ELIGIBLE",
                      "amount": { "_type": "FIXED", "value": 3000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-06-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" }
                    },
                    {
                      "_type": "DIVIDEND",
                      "id": "child-non-elig",
                      "personId": "child",
                      "dividendType": "NON_ELIGIBLE",
                      "amount": { "_type": "FIXED", "value": 2000 },
                      "frequency": "SINGLE",
                      "starts": { "_type": "DATE", "date": "2026-06-01" }
                    },
                    {
                      "_type": "DIVIDEND",
                      "id": "child-cap",
                      "personId": "child",
                      "dividendType": "CAPITAL",
                      "amount": { "_type": "FIXED", "value": 1000 },
                      "frequency": "SINGLE",
                      "starts": { "_type": "DATE", "date": "2026-06-01" }
                    },
                    {
                      "_type": "DIVIDEND",
                      "id": "cap-only-div",
                      "personId": "capOnly",
                      "dividendType": "CAPITAL",
                      "amount": { "_type": "FIXED", "value": 2500 },
                      "frequency": "SINGLE",
                      "starts": { "_type": "DATE", "date": "2026-06-01" }
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex", "expenses": [], "transfers": [] }
                }
                """;
        var req = json.readValue(requestJson, ProjectionRequest.class);
        normalizer.validate(req);
        var proj = engine.project(normalizer.normalize(req).value(), false);

        var y2026 = proj.years().get(0).household();
        var y2027 = proj.years().get(1).household();
        var totals = proj.summary().totals().dependants();

        // Child: 2026 has $3,000 eligible + $2,000 non-eligible + $1,000 capital (entered) + $4,000 corporate
        // = $10,000; 2027 has $3,000 eligible (entered) -> totals $13,000.
        assertThat(y2026.dependants().get(child).nominal().dividends()).isEqualTo(Money.of(10_000));
        assertThat(y2027.dependants().get(child).nominal().dividends()).isEqualTo(Money.of(3_000));
        assertThat(totals.get(child).nominal().dividends()).isEqualTo(Money.of(13_000));

        var childTax2026 = y2026.dependantTaxes().get(child).nominal();
        assertThat(childTax2026.income().eligibleDividends()).isEqualTo(Money.of(3_000));
        assertThat(childTax2026.income().nonEligibleDividends()).isEqualTo(Money.of(2_000));
        assertThat(childTax2026.splitNonEligibleDividends()).isEqualTo(Money.of(4_000));
        assertThat(childTax2026.splitEligibleDividends()).isEqualTo(Money.ZERO);

        // Capital-only dependant: tax-free under ITA s. 83(2) so no T1 return filed, yet dividends roll up on
        // year/totals.
        assertThat(y2026.dependantTaxes()).doesNotContainKey(capOnly);
        assertThat(y2026.dependants().get(capOnly).nominal().dividends()).isEqualTo(Money.of(2_500));
        assertThat(y2027.dependants().get(capOnly).nominal().dividends()).isEqualTo(Money.ZERO);
        assertThat(totals.get(capOnly).nominal().dividends()).isEqualTo(Money.of(2_500));
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        var req = json.readValue(requestJson, ProjectionRequest.class);
        var normalized = normalizer.normalize(req);
        return engine.project(normalized.value(), false);
    }

    private static String planJson(boolean infirm, String schoolJson, String extraIncomeJson) {
        return """
        {
          "startDate": "2026-01-01",
          "assumptions": {
            "inflationRate": 0,
            "annualReturnRate": 0
          },
          "people": [
            {
              "_type": "TAXPAYER",
              "id": "alex",
              "name": "Alex",
              "birthDate": "1976-01-01",
              "retirementDate": "2027-12-31",
              "lifeExpectancy": 51
            },
            {
              "_type": "DEPENDANT",
              "id": "child",
              "name": "Sam",
              "birthDate": "2007-01-01",
              "infirm": %s,
              "school": %s
            }
          ],
          "accounts": [
            {
              "_type": "CHEQUING",
              "id": "cash",
              "ownerId": "alex",
              "balance": 50000,
              "cashFlowAccount": true
            }
          ],
          "incomes": [
            {
              "_type": "SALARY",
              "id": "alex-salary",
              "personId": "alex",
              "amount": { "_type": "FIXED", "value": 100000 },
              "starts": { "_type": "DATE", "date": "2026-01-01" },
              "ends": { "_type": "DATE", "date": "2027-12-31" },
              "toAccountId": "cash"
            }
            %s
          ],
          "budget": {
            "ageBasisPersonId": "alex",
            "expenses": [],
            "transfers": []
          }
        }
        """.formatted(infirm, schoolJson, extraIncomeJson);
    }
}
