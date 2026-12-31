package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.estate.PassesTo;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Projection tests for electing out of the spousal rollover at death (ITA s. 70(6.2)): identical properties pooled
 * across opted-out and rolled-over accounts (s. 47(1)), joint accounts with own or spousal-funded units (s. 74.2(1)),
 * capital losses vs personal-use property (ss. 54(c), 40(2)(g)(iii)), joint real estate step-up, corporate account
 * refusal, and calculator request mapping.
 */
class SpousalRolloverOptOutTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");

    /**
     * Alex holds XEQT in two accounts: one opting out of the spousal rollover (s. 70(6.2)) and one rolling over
     * (s. 70(6)). Both pool under s. 47(1) before the deemed disposition steps the opted-out account's ACB to FMV,
     * and the rolled-over account passes to Sam at the pooled ACB.
     */
    @Test
    void poolsIdenticalPropertiesAcrossOptedOutAndRolledOverAccountsBeforeDeathStepUp() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000},
                    {
                      "id": "opted-out",
                      "name": "Opted out",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "h1", "security": "XEQT", "balance": 10000, "adjustedCostBase": 2000,
                           "annualReturnRate": 0, "electedOutOfSpousalRolloverShare": 1}
                        ]
                      }
                    },
                    {
                      "id": "rolled",
                      "name": "Rolled",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "h2", "security": "XEQT", "balance": 10000, "adjustedCostBase": 8000,
                           "annualReturnRate": 0}
                        ]
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0).household();
        var optedOut =
                getRequired(year2026.accounts(), AccountId.of("opted-out")).nominal();
        var rolled = getRequired(year2026.accounts(), AccountId.of("rolled")).nominal();

        assertThat(requireNonNull(optedOut.personal()).gainAtDeath()).isEqualTo(Money.of(5000));
        assertThat(requireNonNull(optedOut.personal()).rolledOverAtDeath()).isEqualTo(Money.ZERO);
        assertThat(optedOut.adjustedCostBase()).isEqualTo(Money.of(10000));

        assertThat(requireNonNull(rolled.personal()).gainAtDeath()).isEqualTo(Money.ZERO);
        assertThat(requireNonNull(rolled.personal()).rolledOverAtDeath()).isEqualTo(Money.of(10000));
        assertThat(rolled.adjustedCostBase()).isEqualTo(Money.of(5000));

        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(5000));
    }

    /**
     * When both accounts holding the same security opt out, both dispose against the s. 47(1) pooled pre-death ACB
     * rather than re-averaging after the first account steps up to FMV.
     */
    @Test
    void poolsIdenticalPropertiesOnceWhenMultipleAccountsOptOut() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000},
                    {
                      "id": "first",
                      "name": "First",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "h1", "security": "XEQT", "balance": 10000, "adjustedCostBase": 2000,
                           "annualReturnRate": 0, "electedOutOfSpousalRolloverShare": 1}
                        ]
                      }
                    },
                    {
                      "id": "second",
                      "name": "Second",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "h2", "security": "XEQT", "balance": 10000, "adjustedCostBase": 8000,
                           "annualReturnRate": 0, "electedOutOfSpousalRolloverShare": 1}
                        ]
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0).household();
        assertThat(requireNonNull(getRequired(year2026.accounts(), AccountId.of("first"))
                                .nominal()
                                .personal())
                        .gainAtDeath())
                .isEqualTo(Money.of(5000));
        assertThat(requireNonNull(getRequired(year2026.accounts(), AccountId.of("second"))
                                .nominal()
                                .personal())
                        .gainAtDeath())
                .isEqualTo(Money.of(5000));
        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(10000));
    }

    /**
     * One account electing half its XEQT units, the other none: Alex's units of both are pooled at the $5,000 average
     * (s. 47(1)) first, so the elected half carries $2,500 of cost against its $5,000 value (s. 70(5)), and the rest of
     * both accounts rolls over at that average (s. 70(6)).
     */
    @Test
    void poolsIdenticalPropertiesBeforeAPartialElection() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000},
                    {
                      "id": "first",
                      "name": "First",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "h1", "security": "XEQT", "balance": 10000, "adjustedCostBase": 2000,
                           "annualReturnRate": 0, "electedOutOfSpousalRolloverShare": 0.5}
                        ]
                      }
                    },
                    {
                      "id": "second",
                      "name": "Second",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "h2", "security": "XEQT", "balance": 10000, "adjustedCostBase": 8000,
                           "annualReturnRate": 0}
                        ]
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0).household();
        var first = getRequired(year2026.accounts(), AccountId.of("first")).nominal();
        var second = getRequired(year2026.accounts(), AccountId.of("second")).nominal();

        assertThat(requireNonNull(first.personal()).gainAtDeath()).isEqualTo(Money.of(2500));
        assertThat(requireNonNull(first.personal()).rolledOverAtDeath()).isEqualTo(Money.of(5000));
        // The elected half at its $5,000 value, the other at its $2,500 share of the average.
        assertThat(first.adjustedCostBase()).isEqualTo(Money.of(7500));

        assertThat(requireNonNull(second.personal()).gainAtDeath()).isEqualTo(Money.ZERO);
        assertThat(requireNonNull(second.personal()).rolledOverAtDeath()).isEqualTo(Money.of(10000));
        assertThat(second.adjustedCostBase()).isEqualTo(Money.of(5000));

        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(2500));
    }

    /**
     * A joint non-registered account electing out realizes only the deceased spouse's half at first death, stepping
     * up that half's ACB to FMV while leaving the surviving spouse's half at its original ACB (even when interest is
     * earned in the death year).
     */
    @Test
    void stepsUpDeceasedJointShareOnlyAndPreservesSurvivorCostBase() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000},
                    {
                      "id": "joint",
                      "name": "Joint",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "ownerShare": 0.5,
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "growth", "balance": 100000, "adjustedCostBase": 60000, "annualReturnRate": 0.10,
                           "electedOutOfSpousalRolloverShare": 1},
                          {"id": "income", "balance": 10000, "adjustedCostBase": 10000, "annualReturnRate": 0.05,
                           "yields": {"interestRate": 0.05}, "electedOutOfSpousalRolloverShare": 1}
                        ]
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0).household();
        var joint2026 = getRequired(year2026.accounts(), AccountId.of("joint")).nominal();
        assertThat(joint2026.closing()).isEqualTo(Money.of(120500));
        assertThat(requireNonNull(joint2026.personal()).gainAtDeath()).isEqualTo(Money.of(25000));
        assertThat(requireNonNull(joint2026.personal()).rolledOverAtDeath()).isEqualTo(Money.ZERO);
        // Survivor keeps own half's $30,000 ACB plus Alex's stepped-up $55,000 FMV on growth, plus $10,500 ACB on
        // income = $95,500.
        assertThat(joint2026.adjustedCostBase()).isEqualTo(Money.of(95500));
        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(25000));
        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().interestAndInvestmentIncome())
                .isEqualTo(Money.of(250));
        assertThat(getRequired(year2026.taxes(), SAM).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.ZERO);

        var year2027 = response.years().get(1).household();
        var joint2027 = getRequired(year2027.accounts(), AccountId.of("joint")).nominal();
        assertThat(joint2027.closing()).isEqualTo(Money.of("132024.99"));
        // Second death realizes $121,000 - $85,000 = $36,000 on growth ($25k + $5.5k on Sam's half, $5.5k on Alex's
        // stepped-up half), plus $0 on reinvested income.
        assertThat(requireNonNull(joint2027.personal()).gainAtDeath()).isEqualTo(Money.of("35999.99"));
        assertThat(getRequired(year2027.taxes(), SAM).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of("35999.99"));
    }

    /**
     * Where Sam funded Alex's half of a joint non-registered account and Alex elects out under s. 70(6.2), Alex's
     * deemed disposition immediately before death (s. 70(5)(a)) occurs while Sam is alive and resident in Canada, so
     * ITA s. 74.2(1)(a) & (e) attribute the resulting capital gain back to Sam.
     */
    @Test
    void attributesSpousalFundedJointShareGainAtDeathUnderSection74_2() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {"id": "fund", "amount": {"_type": "FIXED", "value": 100000}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2026-01-01"},
                       "fromAccountId": "chequing", "toAccountId": "joint"}
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 120000,
                     "cashFlowAccount": true},
                    {
                      "id": "joint",
                      "name": "Joint",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "ownerShare": 0.5,
                      "holdings": {
                        "_type": "SUMMARY",
                        "electedOutOfSpousalRolloverShare": 1,
                        "balance": 0,
                        "adjustedCostBase": 0,
                        "annualReturnRate": 0.10
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0).household();
        var joint2026 = getRequired(year2026.accounts(), AccountId.of("joint")).nominal();
        assertThat(requireNonNull(joint2026.personal()).gainAtDeath()).isEqualTo(Money.of(5000));
        assertThat(joint2026.adjustedCostBase()).isEqualTo(Money.of(105000));
        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.ZERO);
        assertThat(getRequired(year2026.taxes(), SAM).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(5000));
    }

    /**
     * Electing s. 70(5) on unrealized losses with a surviving spouse: s. 54(c) excludes deemed dispositions on death
     * from superficial loss denial on capital property (non-registered investments and rentals), whereas personal-use
     * property losses (cottages) are denied under s. 40(2)(g)(iii) while still stepping cost down to FMV. Joint real
     * estate steps up only the deceased's half.
     */
    @Test
    void handlesOptOutLossesAndJointRealEstateCorrectly() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 50000},
                    {
                      "id": "loss-investments",
                      "name": "Loss Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "electedOutOfSpousalRolloverShare": 1,
                        "balance": 80000,
                        "adjustedCostBase": 100000,
                        "annualReturnRate": 0
                      }
                    }
                  ],
                  "properties": [
                    {
                      "id": "rental-loss",
                      "name": "Rental Loss",
                      "type": "RENTAL",
                      "ownerId": "p1",
                      "value": 300000,
                      "adjustedCostBase": 400000,
                      "electOutOfSpousalRollover": true,
                      "growth": {"_type": "RATE", "rate": 0}
                    },
                    {
                      "id": "cottage-loss",
                      "name": "Cottage Loss",
                      "type": "COTTAGE",
                      "principalResidence": true,
                      "ownerId": "p1",
                      "value": 200000,
                      "adjustedCostBase": 250000,
                      "electOutOfSpousalRollover": true,
                      "growth": {"_type": "RATE", "rate": 0}
                    },
                    {
                      "id": "joint-cottage",
                      "name": "Joint Cottage",
                      "type": "COTTAGE",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "value": 500000,
                      "adjustedCostBase": 300000,
                      "electOutOfSpousalRollover": true,
                      "growth": {"_type": "RATE", "rate": 0.10}
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0).household();
        var lossInv = getRequired(year2026.accounts(), AccountId.of("loss-investments"))
                .nominal();
        assertThat(requireNonNull(lossInv.personal()).gainAtDeath()).isEqualTo(Money.of(-20000));
        assertThat(lossInv.adjustedCostBase()).isEqualTo(Money.of(80000));
        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(-20000));

        // 2026 joint cottage grows 10% to $550,000 -> Alex's half $275k - $150k = $125,000 gain;
        // rental loses -$100,000; cottage-loss personal-use loss is denied ($0); net real estate gain = $25,000.
        assertThat(getRequired(year2026.taxes(), ALEX).nominal().income().realEstateGainOrLoss())
                .isEqualTo(Money.of(25000));
        assertThat(response.summary().estates().get(0).nominal().realEstateGain())
                .isEqualTo(Money.of(25000));

        // 2027: joint cottage grows 10% to $605,000; Sam's ACB = $150k (own half) + $275k (Alex's stepped-up half) =
        // $425k
        // -> $180,000 gain. cottage-loss ACB stepped down to $200k -> $0 gain. rental-loss ACB stepped down to $300k ->
        // $0.
        var year2027 = response.years().get(1).household();
        assertThat(getRequired(year2027.taxes(), SAM).nominal().income().realEstateGainOrLoss())
                .isEqualTo(Money.of(180000));
        assertThat(response.summary().estates().get(1).nominal().realEstateGain())
                .isEqualTo(Money.of(180000));
    }

    /**
     * Corporate accounts cannot opt out (no spouse/death), and calculator requests suppress subsection70_5Elected when
     * the asset does not pass to a spouse (last death or will revoked on separation).
     */
    @Test
    void validatesCorporateAccountsAndMapsCalculatorRequestsCleanly() {
        var corpInvalid = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 60}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [
                        {"id": "corp-cash", "name": "Cash", "_type": "CHEQUING", "balance": 1000},
                        {"id": "corp-inv", "name": "Inv", "_type": "NON_REGISTERED",
                         "holdings": {"_type": "SUMMARY", "balance": 5000, "adjustedCostBase": 5000,
                                      "electedOutOfSpousalRolloverShare": 1}}
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.validate(corpInvalid))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].accounts[1].holdings.electedOutOfSpousalRolloverShare");

        // An election out on the account needs a spouse in the plan (ValidSpousalRolloverElections): the separated
        // plan's is left out, the cottage's alone elected.
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 56},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                     "retirementDate": "2020-01-01", "lifeExpectancy": 57}
                  ],
                  %s
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 1000},
                    {"id": "alex-inv", "name": "Alex Inv", "_type": "NON_REGISTERED", "ownerId": "p1",
                     "holdings": {"_type": "SUMMARY", "balance": 10000, "adjustedCostBase": 5000%s}}
                  ],
                  "properties": [
                    {"id": "cottage", "name": "Cottage", "type": "COTTAGE", "ownerId": "p1",
                     "value": 300000, "adjustedCostBase": 200000, "electOutOfSpousalRollover": true}
                  ]
                }
                """;
        var separated = Json.mapper().readValue(plan.formatted("""
                                "relationships": [
                                  {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "2000-01-01",
                                   "endDate": "2023-01-01", "affairsSettledDate": "2023-06-01"}
                                ],""", ""), ProjectionRequest.class);

        // Revoked will -> passesTo = ESTATE -> calculator request must not set subsection70_5Elected = true.
        var alexPropertyAtDeath = requireNonNull(fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(separated)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfPerson.builder()
                                .personId(ALEX)
                                .build())
                        .build())
                .propertyAtDeath());
        assertThat(alexPropertyAtDeath.getProperties()).allSatisfy(p -> {
            assertThat(p.getPassesTo()).isEqualTo(PassesTo.ESTATE);
            assertThat(p.isSubsection70_5Elected()).isFalse();
        });

        // Married couple (no separation): passing to SPOUSE sets subsection70_5Elected = true when opted out.
        var married = Json.mapper()
                .readValue(plan.formatted("", ", \"electedOutOfSpousalRolloverShare\": 1"), ProjectionRequest.class)
                .withSupporterIds(java.util.List.of(ALEX));
        var marriedPropertyAtDeath =
                requireNonNull(fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                                .plan(married)
                                .subject(ProjectionEngine.FromPlanRequest.Subject.OfPerson.builder()
                                        .personId(ALEX)
                                        .build())
                                .build())
                        .propertyAtDeath());
        assertThat(marriedPropertyAtDeath.getProperties()).allSatisfy(p -> {
            assertThat(p.getPassesTo()).isEqualTo(PassesTo.SPOUSE);
            assertThat(p.isSubsection70_5Elected()).isTrue();
        });
    }
}
