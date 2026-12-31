package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end projection tests for unincorporated businesses (sole proprietorships, Form T2125, ITA s. 9) and
 * {@code Expense.businessPart} (including work-space-in-home ITA s. 18(12) carry-forwards).
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class SelfEmploymentProjectionTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final AccountId CHEQUING = AccountId.of("chequing");

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    FromPlan fromPlan;

    @Autowired
    PersonalTaxCalculator personalTaxCalculator;

    @Autowired
    JsonMapper json;

    @Test
    void selfEmployedIncomeExpensesRrspCppAndFromPlan() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1962-01-15",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 68,
                      "cpp": {
                        "_type": "EARNINGS",
                        "starts": {"_type": "AGE", "personId": "p1", "age": 65},
                        "earnings": {"2025": 0}
                      }
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "name": "Alex Consulting",
                      "ownerId": "p1",
                      "type": "BUSINESS",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 100000},
                        "ends": {"_type": "DATE", "date": "2027-12-31"}
                      },
                      "runningCosts": [
                        {
                          "name": "Software",
                          "amount": {"_type": "FIXED", "value": 10000},
                          "category": "GENERAL"
                        },
                        {
                          "name": "Client meals",
                          "amount": {"_type": "FIXED", "value": 2000},
                          "category": "MEALS_AND_ENTERTAINMENT"
                        }
                      ]
                    }
                  ]
                }
                """);
        var response = project(req);
        var year2026 = response.years().get(0);
        var year2027 = response.years().get(1);

        // T2125: 100,000 gross - 10,000 general - 50% of 2,000 meals = 89,000 net.
        var tax2026 = year2026.household().taxes().get(ALEX).nominal();
        assertThat(tax2026.businesses()).hasSize(1);
        assertThat(tax2026.businesses().getFirst().grossIncome()).isEqualTo(Money.of(100_000));
        assertThat(tax2026.businesses().getFirst().mealsAndEntertainment()).isEqualTo(Money.of(1_000));
        assertThat(tax2026.businesses().getFirst().netIncome()).isEqualTo(Money.of(89_000));
        assertThat(tax2026.selfEmployedCppPayable()).isGreaterThan(Money.ZERO);
        assertThat(tax2026.selfEmployedCppDeduction()).isGreaterThan(Money.ZERO);

        // RRSP room in 2027 = 18% of 89,000 = 16,020.
        assertThat(year2027.household()
                        .contributionRoom()
                        .get(ALEX)
                        .nominal()
                        .rrsp()
                        .newRoom())
                .isEqualTo(Money.of(16_020));

        // CPP retirement pension in 2028 (age 66, started Feb 2027) is positive because 2026 self-employed earnings fed
        // CPP.
        assertThat(pensionTotal(response, 2, "cpp")).isGreaterThan(Money.ZERO);

        // Cash in chequing grew by 100,000 income - 12,000 cash running costs = +88,000 in 2026.
        assertThat(year2026.household().accounts().get(CHEQUING).nominal().closing())
                .isEqualTo(Money.of(108_000));

        // FromPlan reproduces the exact 2026 PersonalTaxRequest and total tax.
        var standalone = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfYear.builder()
                                .year(Year.of(2026))
                                .build())
                        .build())
                .personalTax();
        assertThat(standalone).isNotNull();
        var standaloneTax =
                personalTaxCalculator.calculate(standalone).people().get(ALEX).tax();
        assertThat(standaloneTax.totalTax()).isEqualTo(tax2026.totalTax());
        assertThat(standaloneTax.selfEmployedCppPayable()).isEqualTo(tax2026.selfEmployedCppPayable());
    }

    @Test
    void salariedAndSelfEmployedUsesSchedule8Part5AndT4SlipsInFromPlan() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-04-15",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 43
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "incomes": [
                    {
                      "id": "job",
                      "personId": "p1",
                      "_type": "SALARY",
                      "amount": {"_type": "FIXED", "value": 50000},
                      "frequency": "YEARLY"
                    }
                  ],
                  "businesses": [
                    {
                      "id": "side",
                      "ownerId": "p1",
                      "type": "PROFESSIONAL",
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 40000}}
                    }
                  ]
                }
                """);
        var response = project(req);
        var tax2026 = response.years().get(0).household().taxes().get(ALEX).nominal();

        assertThat(tax2026.federalCredits().cppContributions()).isGreaterThan(Money.ZERO);
        assertThat(tax2026.selfEmployedCppPayable()).isGreaterThan(Money.ZERO);
        assertThat(tax2026.selfEmployedCppDeduction()).isGreaterThan(Money.ZERO);

        var standalone = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfYear.builder()
                                .year(Year.of(2026))
                                .build())
                        .build())
                .personalTax();
        assertThat(standalone).isNotNull();
        var taxpayerReq = standalone.getPeople().getFirst();
        assertThat(taxpayerReq.getT4Slips()).hasSize(1);
        assertThat(taxpayerReq.findPayDeductions()).isEmpty();
        var standaloneTax =
                personalTaxCalculator.calculate(standalone).people().get(ALEX).tax();
        assertThat(standaloneTax.totalTax()).isEqualTo(tax2026.totalTax());
        assertThat(standaloneTax.selfEmployedCppPayable()).isEqualTo(tax2026.selfEmployedCppPayable());
    }

    @Test
    void selfEmployedElectsToStopUsesSection13Point1Point2() {
        // Born 1961-05-15, started CPP at 60 (already in pay), turns 65 in May 2026, stopsContributing=true.
        // With no employment income, Schedule 8 election (CPP Act s. 13(1.2)) takes effect June 2026 -> 5 months in
        // 2026, 0 months in 2027.
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-05-15",
                      "retirementDate": "2021-01-01",
                      "lifeExpectancy": 68,
                      "cpp": {
                        "_type": "EARNINGS",
                        "starts": {"_type": "AGE", "personId": "p1", "age": 60},
                        "stopsContributing": true,
                        "earnings": {"2000": 40000, "2001": 40000, "2002": 40000, "2003": 40000, "2004": 40000}
                      }
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 60000}}
                    }
                  ]
                }
                """);
        var response = project(req);
        var tax2026 = response.years().get(0).household().taxes().get(ALEX).nominal();
        var tax2027 = response.years().get(1).household().taxes().get(ALEX).nominal();

        assertThat(tax2026.selfEmployedCppPayable()).isGreaterThan(Money.ZERO);
        // 5/12 of 60,000 = 25,000 pensionable net self-employment earnings on Schedule 8 Part 4 line 1.
        assertThat(tax2026.schedule8().selfEmployedEarnings()).isEqualTo(Money.of(25_000));
        // Stopped in 2026 -> nil CPP in 2027.
        assertThat(tax2027.selfEmployedCppPayable()).isEqualTo(Money.ZERO);
    }

    @Test
    void selfEmployedGisCessationStatementRestoresGis() {
        var withBusiness = project(parse(gisPlan(true)));
        var withoutBusiness = project(parse(gisPlan(false)));

        // Base year 2026 has 30,000 business income -> GIS in Jul-Dec 2027 is lower than without business.
        // Business ends 2028-06-30 -> CEASED_BUSINESS statement (OAS Act s. 14(6)) applies from July 2028, restoring
        // 2029 full-year GIS to match withoutBusiness.
        assertThat(gis(withBusiness, 1)).isLessThan(gis(withoutBusiness, 1));
        assertThat(gis(withBusiness, 2)).isGreaterThan(gis(withBusiness, 1));
        assertThat(gis(withBusiness, 3)).isEqualTo(gis(withoutBusiness, 3));
        assertThat(gis(withBusiness, 3)).isGreaterThan(Money.ZERO);
    }

    @Test
    void workSpaceInHomeCarriesForwardAndKeepsFullPropertyTaxForTrillium() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 43
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "prop-tax",
                        "name": "Property tax",
                        "amount": {"_type": "FIXED", "value": 10000},
                        "frequency": "YEARLY",
                        "credit": "PROPERTY_TAX",
                        "businessPart": {
                          "businessId": "b1",
                          "share": 0.2,
                          "workSpaceInHome": true
                        }
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 20000}
                      },
                      "runningCosts": [
                        {
                          "name": "One-time setup",
                          "amount": {"_type": "FIXED", "value": 19000},
                          "ends": {"_type": "DATE", "date": "2026-12-31"}
                        }
                      ]
                    }
                  ]
                }
                """);
        var response = project(req);
        var b2026 = response.years()
                .get(0)
                .household()
                .taxes()
                .get(ALEX)
                .nominal()
                .businesses()
                .getFirst();
        var b2027 = response.years()
                .get(1)
                .household()
                .taxes()
                .get(ALEX)
                .nominal()
                .businesses()
                .getFirst();

        // 2026: 20,000 - 19,000 = 1,000 before work space; 20% of 10,000 = 2,000 work space -> 1,000 allowed, 1,000
        // carried forward (line 7O).
        assertThat(b2026.workSpaceInHome()).isEqualTo(Money.of(1_000));
        assertThat(b2026.workSpaceInHomeCarryForward()).isEqualTo(Money.of(1_000));
        assertThat(b2026.netIncome()).isEqualTo(Money.ZERO);

        // 2027: 20,000 before work space; 2,000 current + 1,000 carry-in (line 7L) = 3,000 allowed, 0 carry-out,
        // 17,000 net.
        assertThat(b2027.workSpaceInHome()).isEqualTo(Money.of(3_000));
        assertThat(b2027.workSpaceInHomeCarryForward()).isEqualTo(Money.ZERO);
        assertThat(b2027.netIncome()).isEqualTo(Money.of(17_000));
    }

    @Test
    void cppSection33InstalmentsIncludedWhenTaxInstalmentsApply() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 45,
                      "instalments": "AUTO"
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 100000}}
                    }
                  ]
                }
                """);
        var response = project(req);
        var tax2026 = response.years().get(0).household().taxes().get(ALEX).nominal();

        // 2026 net tax owing > $3,000 and self-employed CPP > $40 -> 2027 & 2028 instalments include both income tax
        // and CPP s. 33(3) contributions; 2028's instalments equal 2027's totalTax (including line 42100), the year
        // before's.
        assertThat(tax2026.selfEmployedCppPayable()).isGreaterThan(Money.of(40));
        var req2027 = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfYear.builder()
                                .year(Year.of(2027))
                                .build())
                        .build())
                .personalTax();
        var req2028 = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfYear.builder()
                                .year(Year.of(2028))
                                .build())
                        .build())
                .personalTax();
        assertThat(req2027).isNotNull();
        assertThat(req2028).isNotNull();
        assertThat(req2027.getPeople().getFirst().getInstalmentsPaid()).isGreaterThan(Money.ZERO);
        Money paid2028 = req2028.getPeople().getFirst().getInstalmentsPaid();
        Money incomeTaxOnly = tax2026.totalTax().minus(tax2026.selfEmployedCppPayable());
        assertThat(paid2028).isGreaterThan(incomeTaxOnly);
        // Quarterly half-up rounding on income tax and CPP separately can differ from the annual total by at most
        // $0.02.
        var tax2027 = response.years().get(1).household().taxes().get(ALEX).nominal();
        assertThat(paid2028.minus(tax2027.totalTax()).abs()).isLessThanOrEqualTo(Money.of("0.02"));
    }

    @Test
    void selfEmployedQuickMethodHstBooksAssistanceForgoneItcsAndCash() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 44
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "name": "Alex Consulting",
                      "ownerId": "p1",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 100000},
                        "hst": {
                          "method": "QUICK",
                          "businessType": "SERVICES",
                          "revenue": 100000,
                          "taxableExpenses": 10000
                        }
                      }
                    }
                  ]
                }
                """);
        var response = project(req);
        var year2026 = response.years().get(0);
        var tax2026 = year2026.household().taxes().get(ALEX).nominal();
        var t2125 = tax2026.businesses().getFirst();

        // Ontario 13% HST on $100,000 sales = $13,000 collected; quick method SERVICES 8.8% on $113,000 = $9,944
        // less 1% credit on first $30,000 ($300) = $9,644 remitted -> $3,356 quickMethodAssistance (line 3F, ITA
        // s. 12(1)(x)); forgone ITCs = 13% of $10,000 = $1,300 deducted on line 9270 -> net income = $102,056.
        assertThat(t2125.netSales()).isEqualTo(Money.of(100_000));
        assertThat(t2125.quickMethodAssistance()).isEqualTo(Money.of(3_356));
        assertThat(t2125.grossIncome()).isEqualTo(Money.of(103_356));
        assertThat(t2125.totalExpenses()).isEqualTo(Money.of(1_300));
        assertThat(t2125.netIncome()).isEqualTo(Money.of(102_056));
        // Cash in chequing grew by $100,000 + $2,056 net HST kept = $102,056 (opening $10,000 -> $112,056).
        assertThat(year2026.household().accounts().get(CHEQUING).nominal().closing())
                .isEqualTo(Money.of("112056.00"));

        // FromPlan carries lines 3B, 3D, 3E and matches T1 total tax to the cent.
        var standalone = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfYear.builder()
                                .year(Year.of(2026))
                                .build())
                        .build())
                .personalTax();
        assertThat(standalone).isNotNull();
        var form = standalone.getPeople().getFirst().getBusinesses().getFirst();
        assertThat(form.getSalesTaxAndAdjustments()).isEqualTo(Money.of(13_000));
        assertThat(form.getQuickMethodTaxCollected()).isEqualTo(Money.of(13_000));
        assertThat(form.getQuickMethodTaxRemitted()).isEqualTo(Money.of(9_644));
        var standaloneTax =
                personalTaxCalculator.calculate(standalone).people().get(ALEX).tax();
        assertThat(standaloneTax.totalTax()).isEqualTo(tax2026.totalTax());
    }

    @Test
    void selfEmployedRegularMethodHstReportsSalesTaxWithoutQuickMethodAssistance() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 44
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 100000},
                        "hst": {
                          "method": "REGULAR",
                          "businessType": "SERVICES",
                          "revenue": 100000,
                          "taxableExpenses": 10000
                        }
                      }
                    }
                  ]
                }
                """);
        var response = project(req);
        var t2125 = response.years()
                .get(0)
                .household()
                .taxes()
                .get(ALEX)
                .nominal()
                .businesses()
                .getFirst();
        assertThat(t2125.netSales()).isEqualTo(Money.of(100_000));
        assertThat(t2125.quickMethodAssistance()).isEqualTo(Money.ZERO);
        assertThat(t2125.netIncome()).isEqualTo(Money.of(100_000));
        assertThat(response.years()
                        .get(0)
                        .household()
                        .accounts()
                        .get(CHEQUING)
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(110_000));
    }

    @Test
    void etaSection127AssociatesCoordinateQuickMethodAcrossProprietorshipAndCorporation() {
        // Alex owns a sole proprietorship ($250k revenue) AND 100% of OpCo ($250k revenue).
        // Individually each has $282,500 HST-included revenue (<= $400k limit), but under ETA s. 127(2) and
        // Streamlined Accounting Regulations s. 2(3)(b) their combined $565,000 exceeds $400,000 -> BOTH are
        // ineligible for the quick method.
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 44
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 250000},
                        "hst": {
                          "method": "QUICK",
                          "businessType": "SERVICES",
                          "revenue": 250000,
                          "taxableExpenses": 0
                        }
                      }
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "taxYearEnd": "--12-31",
                      "accounts": [
                        {"id": "corp-cash", "name": "Corp Cash", "_type": "CHEQUING", "balance": 10000, "cashFlowAccount": true}
                      ],
                      "shareClasses": [
                        {"_type": "COMMON", "id": "common", "name": "Common"}
                      ],
                      "shareholders": [
                        {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                      ],
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 250000},
                        "hst": {
                          "method": "QUICK",
                          "businessType": "SERVICES",
                          "revenue": 250000,
                          "taxableExpenses": 0
                        }
                      }
                    }
                  ]
                }
                """);
        var response = project(req);
        var year2026 = response.years().get(0);
        // Proprietorship is ineligible -> zero quick-method assistance, net income stays $250,000.
        var t2125 =
                year2026.household().taxes().get(ALEX).nominal().businesses().getFirst();
        assertThat(t2125.quickMethodAssistance()).isEqualTo(Money.ZERO);
        assertThat(t2125.netIncome()).isEqualTo(Money.of(250_000));

        // Corporation is also ineligible -> zero HST kept in corporate business income (active income stays $250,000).
        var corpTax =
                year2026.corporations().get(CorporationId.of("opco")).nominal().tax();
        assertThat(corpTax.taxableIncome()).isEqualTo(Money.of(250_000));

        // FromPlan HST page request for OpCo carries Alex's proprietorship's supplies & tax and calendar quarters.
        var hstPage = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfCorporation.builder()
                                .corporationId(CorporationId.of("opco"))
                                .build())
                        .build())
                .hst();
        assertThat(hstPage).isNotNull();
        assertThat(hstPage.getAssociatedSupplies()).isEqualTo(Money.of(250_000));
        assertThat(hstPage.findAssociatedTax()).contains(Money.of(32_500));
    }

    @Test
    void twoProprietorshipsSameOwnerCombineQuickMethodThreshold() {
        var req = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 44
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 200000},
                        "hst": {"method": "QUICK", "businessType": "SERVICES", "revenue": 200000}
                      }
                    },
                    {
                      "id": "b2",
                      "ownerId": "p1",
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 200000},
                        "hst": {"method": "QUICK", "businessType": "SERVICES", "revenue": 200000}
                      }
                    }
                  ]
                }
                """);
        var response = project(req);
        var businesses =
                response.years().get(0).household().taxes().get(ALEX).nominal().businesses();
        assertThat(businesses).hasSize(2);
        // Combined HST-included supplies = $452,000 > $400,000 -> both ineligible.
        assertThat(businesses)
                .allSatisfy(b -> assertThat(b.quickMethodAssistance()).isEqualTo(Money.ZERO));
    }

    @Test
    void validationRefusesInvalidBusinessesAndBusinessParts() {
        // Dependant owner refused.
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1985-01-01", "retirementDate": "2030-01-01", "lifeExpectancy": 45},
                    {"_type": "DEPENDANT", "id": "c1", "name": "Sam", "birthDate": "2015-01-01", "type": "CHILD"}
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}],
                  "businesses": [
                    {"id": "b1", "ownerId": "c1", "businessIncome": {"amount": {"_type": "FIXED", "value": 10000}}}
                  ]
                }
                """);

        // Disallowed ExpenseCategory on running cost refused.
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1985-01-01", "retirementDate": "2030-01-01", "lifeExpectancy": 45}
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 10000}},
                      "runningCosts": [
                        {"name": "PHSP", "amount": {"_type": "FIXED", "value": 500}, "category": "PRIVATE_HEALTH_SERVICES_PLAN"}
                      ]
                    }
                  ]
                }
                """);

        // INVESTMENT_INCOME on running cost deductibleFrom refused.
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1985-01-01", "retirementDate": "2030-01-01", "lifeExpectancy": 45}
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}],
                  "businesses": [
                    {
                      "id": "b1",
                      "ownerId": "p1",
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 10000}},
                      "runningCosts": [
                        {"name": "Inv", "amount": {"_type": "FIXED", "value": 500}, "deductibleFrom": "INVESTMENT_INCOME"}
                      ]
                    }
                  ]
                }
                """);

        // businessPart with DONATION credit refused.
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1985-01-01", "retirementDate": "2030-01-01", "lifeExpectancy": 45}
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "e1",
                        "name": "Gift",
                        "amount": {"_type": "FIXED", "value": 500},
                        "credit": "DONATION",
                        "businessPart": {"businessId": "b1", "share": 0.5}
                      }
                    ]
                  },
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}],
                  "businesses": [
                    {"id": "b1", "ownerId": "p1", "businessIncome": {"amount": {"_type": "FIXED", "value": 10000}}}
                  ]
                }
                """);

        // toAccountId owned by another person refused.
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1985-01-01", "retirementDate": "2030-01-01", "lifeExpectancy": 45},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1985-01-01", "retirementDate": "2030-01-01", "lifeExpectancy": 45}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000, "cashFlowAccount": true},
                    {"id": "sam-cash", "name": "Sam Cash", "_type": "CHEQUING", "ownerId": "p2", "balance": 1000}
                  ],
                  "businesses": [
                    {"id": "b1", "ownerId": "p1", "toAccountId": "sam-cash", "businessIncome": {"amount": {"_type": "FIXED", "value": 10000}}}
                  ]
                }
                """);
    }

    private void assertInvalid(String planJson) {
        assertThatThrownBy(() -> normalizer.validate(parse(planJson))).isInstanceOf(InvalidRequestException.class);
    }

    private ProjectionRequest parse(String planJson) {
        return json.readValue(planJson, ProjectionRequest.class);
    }

    private ProjectionEngine.ProjectionResponse project(ProjectionRequest request) {
        normalizer.validate(request);
        return engine.project(normalizer.normalize(request).value(), false);
    }

    private Money gis(ProjectionEngine.ProjectionResponse projection, int year) {
        return pensionTotal(projection, year, "gis");
    }

    private Money pensionTotal(ProjectionEngine.ProjectionResponse projection, int year, String pension) {
        var node = json.valueToTree(projection
                .years()
                .get(year)
                .household()
                .governmentPensions()
                .get(ALEX)
                .nominal());
        return Money.of(node.path(pension).path("total").asString("0"));
    }

    private static String gisPlan(boolean withBusiness) {
        String businesses = withBusiness ? """
                ,
                "businesses": [
                  {
                    "id": "b1",
                    "ownerId": "p1",
                    "businessIncome": {
                      "amount": {"_type": "FIXED", "value": 30000},
                      "ends": {"_type": "DATE", "date": "2028-06-30"}
                    }
                  }
                ]
                """ : "";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1959-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 72,
                      "oas": {"starts": {"_type": "AGE", "personId": "p1", "age": 65}}
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}
                  ]%s
                }
                """.formatted(businesses);
    }
}
