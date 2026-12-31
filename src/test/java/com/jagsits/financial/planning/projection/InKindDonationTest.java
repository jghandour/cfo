package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class InKindDonationTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final AccountId CHEQUING = AccountId.of("chequing");
    private static final AccountId INVESTMENTS = AccountId.of("investments");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final Year Y2026 = Year.of(2026);
    private static final Year Y2027 = Year.of(2027);

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();

    @Test
    void personalInKindGiftExemptsRegularGainAppliesAmtAndCreditsFullFmv() {
        var inKindRequest = parse(personalPlanJson(100_000, 200_000, 40_000, true));
        var cashBaseline = parse(personalPlanJson(100_000, 200_000, 40_000, false)
                .replace("\"fromAccountId\": \"investments\",", "\"fromAccountId\": \"chequing\","));

        var inKindResult = engine.project(inKindRequest, true);
        var cashResult = engine.project(cashBaseline, false);
        var y2026 = inKindResult.years().getFirst();
        var alexTax = y2026.household().taxes().get(ALEX).nominal();
        var cashTax =
                cashResult.years().getFirst().household().taxes().get(ALEX).nominal();

        // ITA s. 38(a.1): 0% regular capital gain, full $100,000 FMV donation credit.
        assertThat(alexTax.taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(alexTax.income().bondsGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(alexTax.allowableDonations()).isEqualTo(Money.of(100_000));
        assertThat(alexTax.federalDonationCredit()).isEqualTo(cashTax.federalDonationCredit());

        // 30% of the $80,000 gifted capital gain ($24,000) enters T691 AMT ATI (s. 127.52(1)(d.1)).
        assertThat(alexTax.t691().adjustedTaxableIncome().minus(cashTax.t691().adjustedTaxableIncome()))
                .isEqualTo(Money.of(24_000));

        var asked = fromPlan.calculatorRequestsOfEachYear(inKindRequest, RunInputs.PLAN)
                .get(Y2026)
                .personalTax()
                .getPeople()
                .getFirst();
        assertThat(asked.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.of(80_000));
        assertThat(asked.getSharesGainOrLoss()).isEqualTo(Money.ZERO);

        // Securities left the account directly (closing value $100k, ACB $20k); chequing did not pay the gift.
        var account = y2026.household().accounts().get(INVESTMENTS).nominal();
        assertThat(account.opening()).isEqualTo(Money.of(200_000));
        assertThat(account.withdrawals()).isEqualTo(Money.of(100_000));
        assertThat(account.closing()).isEqualTo(Money.of(100_000));
        assertThat(account.adjustedCostBase()).isEqualTo(Money.of(20_000));
        assertThat(account.realizedGain()).isEqualTo(Money.ZERO);
        assertThat(y2026.household().accounts().get(CHEQUING).nominal().withdrawals())
                .isEqualTo(Money.ZERO);

        var traceJson = Json.mapper().valueToTree(y2026.trace());
        assertThat(traceJson.path("household"))
                .anySatisfy(flow -> {
                    assertThat(flow.path("_type").asString()).isEqualTo("Withdrawal");
                    assertThat(flow.path("reason").asString()).isEqualTo("GIFT_IN_KIND");
                    assertThat(Money.of(flow.path("amount").decimalValue())).isEqualTo(Money.of(100_000));
                })
                .anySatisfy(flow -> {
                    assertThat(flow.path("_type").asString()).isEqualTo("GiftedSecuritiesGain");
                    assertThat(Money.of(flow.path("amount").decimalValue())).isEqualTo(Money.of(80_000));
                });
    }

    @Test
    void personalInKindShortfallFundsRemainderInCash() {
        var request = parse(personalPlanJson(60_000, 40_000, 10_000, true));
        var result = engine.project(request, false);
        var y2026 = result.years().getFirst();
        var alexTax = y2026.household().taxes().get(ALEX).nominal();

        assertThat(y2026.nominal().flows().shortfall()).isEqualTo(Money.ZERO);
        assertThat(alexTax.allowableDonations()).isEqualTo(Money.of(60_000));
        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.ZERO);

        var investments = y2026.household().accounts().get(INVESTMENTS).nominal();
        assertThat(investments.closing()).isEqualTo(Money.ZERO);
        assertThat(investments.adjustedCostBase()).isEqualTo(Money.ZERO);
        assertThat(investments.withdrawals()).isEqualTo(Money.of(40_000));

        // The remaining $20,000 shortfall came out of chequing in cash.
        assertThat(y2026.household().accounts().get(CHEQUING).nominal().withdrawals())
                .isEqualTo(Money.of(20_000));

        var asked = fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN)
                .get(Y2026)
                .personalTax()
                .getPeople()
                .getFirst();
        assertThat(asked.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.of(30_000));
    }

    @Test
    void personalInKindGiftAttributesGainUnderSection74_2() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 62},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 62}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "gift-to-sam",
                        "name": "Alex funds Sam",
                        "amount": {"_type": "FIXED", "value": 100000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-01-01"},
                        "fromAccountId": "chequing",
                        "toAccountId": "sam-broker"
                      }
                    ],
                    "expenses": [
                      {
                        "id": "sam-charity",
                        "name": "Sam in-kind gift",
                        "amount": {"_type": "FIXED", "value": 60000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2027-01-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "sam-broker",
                        "donor": "p2"
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000},
                    {
                      "id": "sam-broker",
                      "name": "Sam broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p2",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "sam-eq", "name": "Equity", "security": "XEQT", "balance": 0, "annualReturnRate": 0.2, "adjustedCostBase": 0}
                        ]
                      }
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": ["p1", "p2"]
                }
                """);

        var requests = fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN)
                .get(Y2027)
                .personalTax()
                .getPeople();
        var alex = requests.stream()
                .filter(p -> p.getId().equals(ALEX))
                .findFirst()
                .orElseThrow();
        var sam =
                requests.stream().filter(p -> p.getId().equals(SAM)).findFirst().orElseThrow();

        // Sam's $60,000 in-kind gift disposes half of $120,000 ($100,000 ACB): $10,000 gain attributes to Alex (s.
        // 74.2(1)).
        assertThat(alex.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.of(10_000));
        assertThat(sam.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(alex.getSharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(sam.getSharesGainOrLoss()).isEqualTo(Money.ZERO);
    }

    @Test
    void jointAccountInKindGiftSplitsPerOwnerGainAndLossUnderSection47() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 61},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 61}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "joint-gift",
                        "name": "Joint gift",
                        "amount": {"_type": "FIXED", "value": 40000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "joint"
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                    {
                      "id": "p1-broker",
                      "name": "Alex broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "p1-eq", "name": "Equity", "security": "XEQT", "balance": 40000, "adjustedCostBase": 80000}
                        ]
                      }
                    },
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
                          {"id": "j-eq", "name": "Equity", "security": "XEQT", "balance": 40000, "adjustedCostBase": 20000}
                        ]
                      }
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": ["p1", "p2"]
                }
                """);

        var requests = fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN)
                .get(Y2026)
                .personalTax()
                .getPeople();
        var alex = requests.stream()
                .filter(p -> p.getId().equals(ALEX))
                .findFirst()
                .orElseThrow();
        var sam =
                requests.stream().filter(p -> p.getId().equals(SAM)).findFirst().orElseThrow();

        // Alex averages XEQT across p1-broker ($40k / $80k ACB) and his 50% joint share ($20k / $10k ACB): ACB $30k on
        // $20k proceeds = -$10k s. 38(b) loss.
        assertThat(alex.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(alex.getSharesGainOrLoss()).isEqualTo(Money.of(-10_000));

        // Sam has no other XEQT: $20k proceeds / $10k ACB = +$10k s. 38(a.1) gain.
        assertThat(sam.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.of(10_000));
        assertThat(sam.getSharesGainOrLoss()).isEqualTo(Money.ZERO);

        var result = engine.project(request, false);
        assertThat(result.years()
                        .getFirst()
                        .household()
                        .accounts()
                        .get(AccountId.of("p1-broker"))
                        .nominal()
                        .adjustedCostBase())
                .isEqualTo(Money.of(60_000));
    }

    @Test
    void jointSplitInKindFollowedBySameDayCashSaleKeepsBothCoOwnersCashProceeds() {
        // Same-day $20k in-kind gift (Alex loses -$5k, Sam gains +$5k) followed by a $10k cash expense from the joint
        // account must keep both co-owners' cash-sale proceeds ($5k each) rather than dropping Sam's to $0.
        var request = parse(jointAsymmetricPlanJson(61, 0, 0, """
                {
                  "id": "joint-gift",
                  "name": "Joint in-kind gift",
                  "amount": {"_type": "FIXED", "value": 20000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2026-06-01"},
                  "credit": "DONATION",
                  "inKind": true,
                  "fromAccountId": "joint"
                },
                {
                  "id": "same-day-cash",
                  "name": "Same-day cash purchase",
                  "amount": {"_type": "FIXED", "value": 10000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2026-06-01"},
                  "fromAccountId": "joint"
                }""", "", ""));

        var people = fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN)
                .get(Y2026)
                .personalTax()
                .getPeople();
        var alex =
                people.stream().filter(p -> p.getId().equals(ALEX)).findFirst().orElseThrow();
        var sam = people.stream().filter(p -> p.getId().equals(SAM)).findFirst().orElseThrow();

        // Alex: -$5k gift loss + -$2.5k cash sale loss = -$7.5k; Sam: +$5k s. 38(a.1) gift gain + +$2.5k cash sale
        // gain.
        assertThat(alex.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(alex.getSharesGainOrLoss()).isEqualTo(Money.of(-7_500));
        assertThat(sam.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.of(5_000));
        assertThat(sam.getSharesGainOrLoss()).isEqualTo(Money.of(2_500));

        var y2026 = engine.project(request, false).years().getFirst().household();
        assertThat(y2026.taxes().get(ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(-7_500));
        assertThat(y2026.taxes().get(SAM).nominal().income().sharesGainOrLoss()).isEqualTo(Money.of(2_500));
    }

    @Test
    void jointSplitInKindWithSameYearSuperficialLossAssignsDeniedAddBackToLossOwnerOnly() {
        var request = parse(jointAsymmetricPlanJson(61, 20_000, 0, """
                {
                  "id": "joint-gift",
                  "name": "Joint in-kind gift",
                  "amount": {"_type": "FIXED", "value": 40000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2026-06-01"},
                  "credit": "DONATION",
                  "inKind": true,
                  "fromAccountId": "joint"
                }""", """
                {
                  "id": "rebuy",
                  "name": "Alex reacquires XEQT",
                  "amount": {"_type": "FIXED", "value": 20000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2026-06-15"},
                  "fromAccountId": "chequing",
                  "toAccountId": "p1-rebuy"
                }""", """
                ,
                {
                  "id": "p1-rebuy",
                  "name": "Alex rebuy broker",
                  "_type": "NON_REGISTERED",
                  "ownerId": "p1",
                  "holdings": {
                    "_type": "LISTED",
                    "investments": [
                      {"id": "p1-eq2", "name": "Equity", "security": "XEQT", "balance": 0, "adjustedCostBase": 0}
                    ]
                  }
                }"""));

        var y2026 = engine.project(request, false).years().getFirst().household();
        // Alex's -$10k loss is 100% superficial (s. 54) and offset on Alex alone; Sam's Schedule 3 stays $0.
        assertThat(y2026.taxes().get(ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.ZERO);
        assertThat(y2026.taxes().get(SAM).nominal().income().sharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(y2026.accounts().get(AccountId.of("p1-rebuy")).nominal().adjustedCostBase())
                .isEqualTo(Money.of(30_000));

        var people = fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN)
                .get(Y2026)
                .personalTax()
                .getPeople();
        var sam = people.stream().filter(p -> p.getId().equals(SAM)).findFirst().orElseThrow();
        assertThat(sam.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.of(10_000));
    }

    @Test
    void jointSplitInKindWithNextYearSuperficialReworkAssignsDeniedAddBackToLossOwnerOnly() {
        String expensesJson = """
                {
                  "id": "realize-gain",
                  "name": "Alex realizes 2026 gain",
                  "amount": {"_type": "FIXED", "value": 20000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2026-03-01"},
                  "fromAccountId": "p1-gains"
                },
                {
                  "id": "joint-gift",
                  "name": "Joint in-kind gift",
                  "amount": {"_type": "FIXED", "value": 40000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2026-12-15"},
                  "credit": "DONATION",
                  "inKind": true,
                  "fromAccountId": "joint"
                }""";
        String extraAccountsJson = """
                ,
                {
                  "id": "p1-gains",
                  "name": "Alex gains account",
                  "_type": "NON_REGISTERED",
                  "ownerId": "p1",
                  "holdings": {
                    "_type": "LISTED",
                    "investments": [
                      {"id": "p1-goog", "name": "Tech", "security": "GOOG", "balance": 20000, "adjustedCostBase": 0}
                    ]
                  }
                },
                {
                  "id": "p1-rebuy",
                  "name": "Alex rebuy broker",
                  "_type": "NON_REGISTERED",
                  "ownerId": "p1",
                  "holdings": {
                    "_type": "LISTED",
                    "investments": [
                      {"id": "p1-eq2", "name": "Equity", "security": "XEQT", "balance": 0, "adjustedCostBase": 0}
                    ]
                  }
                }""";
        var request = parse(jointAsymmetricPlanJson(62, 20_000, 100_000, expensesJson, """
                {
                  "id": "jan-rebuy",
                  "name": "Alex reacquires XEQT in January",
                  "amount": {"_type": "FIXED", "value": 20000},
                  "frequency": "SINGLE",
                  "starts": {"_type": "DATE", "date": "2027-01-05"},
                  "fromAccountId": "chequing",
                  "toAccountId": "p1-rebuy"
                }""", extraAccountsJson));

        var years = engine.project(request, false).years();
        var y2026 = years.get(0).household();
        var y2027 = years.get(1);
        // After 2027's January rebuy, SuperficialRework updates 2026 adding all $10,000 back to Alex's reworked
        // return ($20k GOOG less $0 allowed loss) and leaving Sam at $0 (NOT split 50/50 across Sam).
        assertThat(y2026.taxes().get(ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(20_000));
        assertThat(y2026.taxes().get(SAM).nominal().income().sharesGainOrLoss()).isEqualTo(Money.ZERO);

        // Control: same 2026 plan without the January 2027 rebuy, where Alex's 2026 return keeps the -$10,000 loss
        // ($10,000 net gain). The 2027 reassessedTax must equal the full tax increase on Alex's reworked 2026 return.
        var noRebuy = parse(jointAsymmetricPlanJson(62, 20_000, 100_000, expensesJson, "", extraAccountsJson));
        var noRebuyY2026 = engine.project(noRebuy, false).years().getFirst().household();
        assertThat(noRebuyY2026.taxes().get(ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of(10_000));
        Money expectedReassessedTax = y2026.taxes()
                .get(ALEX)
                .nominal()
                .totalTax()
                .minus(noRebuyY2026.taxes().get(ALEX).nominal().totalTax());

        assertThat(expectedReassessedTax).isGreaterThan(Money.ZERO);
        assertThat(y2027.nominal().flows().reassessedTax()).isEqualTo(expectedReassessedTax);
        // ITA s. 47(1) pools p1-broker ($40k) and p1-rebuy ($20k) at Alex's 2027 death: $90k total ACB averages to
        // $60k on p1-broker and $30k on p1-rebuy.
        assertThat(y2027.household()
                        .accounts()
                        .get(AccountId.of("p1-rebuy"))
                        .nominal()
                        .adjustedCostBase())
                .isEqualTo(Money.of(30_000));
        assertThat(y2027.household()
                        .accounts()
                        .get(AccountId.of("p1-broker"))
                        .nominal()
                        .adjustedCostBase()
                        .plus(y2027.household()
                                .accounts()
                                .get(AccountId.of("p1-rebuy"))
                                .nominal()
                                .adjustedCostBase()))
                .isEqualTo(Money.of(90_000));
    }

    @Test
    void jointSpousalAttributedInKindWithSuperficialLossAttributesDeniedAddBackToFunder() {
        // Joint account seeded partially by Sam (p2) so !funders.isOwn(); Alex (p1) realizes a loss that becomes
        // superficial when Alex reacquires XEQT 14 days later.
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 61},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 61}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "sam-funds-joint",
                        "name": "Sam deposits into joint",
                        "amount": {"_type": "FIXED", "value": 20000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-02-01"},
                        "fromAccountId": "sam-chequing",
                        "toAccountId": "joint"
                      },
                      {
                        "id": "alex-rebuy",
                        "name": "Alex reacquires XEQT",
                        "amount": {"_type": "FIXED", "value": 20000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-15"},
                        "fromAccountId": "chequing",
                        "toAccountId": "p1-rebuy"
                      }
                    ],
                    "expenses": [
                      {
                        "id": "joint-gift",
                        "name": "Joint in-kind gift",
                        "amount": {"_type": "FIXED", "value": 40000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "joint"
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Alex cash", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000},
                    {"id": "sam-chequing", "name": "Sam cash", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000},
                    {
                      "id": "p1-broker",
                      "name": "Alex broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "p1-eq", "name": "Equity", "security": "XEQT", "balance": 40000, "adjustedCostBase": 80000}
                        ]
                      }
                    },
                    {
                      "id": "p1-rebuy",
                      "name": "Alex rebuy broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "p1-eq2", "name": "Equity", "security": "XEQT", "balance": 0, "adjustedCostBase": 0}
                        ]
                      }
                    },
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
                          {"id": "j-eq", "name": "Equity", "security": "XEQT", "balance": 20000, "adjustedCostBase": 10000}
                        ]
                      }
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": ["p1", "p2"]
                }
                """);

        var y2026 = engine.project(request, false).years().getFirst().household();
        assertThat(y2026.taxes().get(ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.ZERO);
        assertThat(y2026.taxes().get(SAM).nominal().income().sharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(y2026.accounts().get(AccountId.of("p1-rebuy")).nominal().adjustedCostBase())
                .isEqualTo(Money.of("31666.67"));
    }

    @Test
    void corporateInKindGiftAddsHundredPercentToCdaAndEnablesSameYearCapitalDividend() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2026-12-31", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "corp-gift",
                        "name": "In-kind donation",
                        "amount": {"_type": "FIXED", "value": 50000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "opco-investments",
                        "paidBy": {"corporationId": "opco"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true, "holdings": [{"shareClassId": "common", "shares": 100}]}],
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 100000}},
                      "dividends": [
                        {
                          "id": "cap-div",
                          "name": "Capital dividend",
                          "shareClassId": "common",
                          "amount": {"_type": "FIXED", "value": 40000},
                          "type": "CAPITAL",
                          "frequency": "SINGLE",
                          "starts": {"_type": "DATE", "date": "2026-09-01"}
                        }
                      ],
                      "accounts": [
                        {"id": "opco-chequing", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 100000},
                        {
                          "id": "opco-investments",
                          "name": "OpCo Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {"_type": "SUMMARY", "balance": 100000, "adjustedCostBase": 20000}
                        }
                      ]
                    }
                  ]
                }
                """);

        var response = engine.project(request, true);
        var y2026 = response.years().getFirst();
        var opco = y2026.corporations().get(OPCO).nominal();
        var tax = opco.tax();

        // 0% taxable gain (s. 38(a.1)), 0 AAII, 0 NERDTOH, $50k donation deduction on $100k ABI.
        assertThat(tax.schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.of(40_000));
        assertThat(tax.schedule6().shares()).isEqualTo(Money.ZERO);
        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.aggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.adjustedAggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonEligibleRdtoh().additions()).isEqualTo(Money.ZERO);
        assertThat(tax.donationsDeducted()).isEqualTo(Money.of(50_000));
        assertThat(tax.taxableIncome()).isEqualTo(Money.of(50_000));

        // 100% of the $40,000 capital gain entered CDA on June 1 and funded the September 1 capital dividend tax-free.
        assertThat(tax.additions().cda().capitalGains()).isEqualTo(Money.of(40_000));
        assertThat(tax.cda().closing()).isEqualTo(Money.ZERO);
        assertThat(tax.partIIITax()).isEqualTo(Money.ZERO);
        assertThat(opco.dividendsPaid().toPeople().capital()).isEqualTo(Money.of(40_000));
        assertThat(y2026.household().taxes().get(ALEX).nominal().totalTax()).isEqualTo(Money.ZERO);

        // Portfolio dropped from $100k ($20k ACB) to $50k ($10k ACB); cash paid only the $40k dividend.
        var portfolio = opco.accounts().get(AccountId.of("opco-investments"));
        assertThat(portfolio.closing()).isEqualTo(Money.of(50_000));
        assertThat(portfolio.adjustedCostBase()).isEqualTo(Money.of(10_000));
        assertThat(opco.portfolioGrowth()).isEqualTo(Money.ZERO);
        assertThat(opco.sales()).isEqualTo(Money.ZERO);
    }

    @Test
    void depreciatedSecuritiesInKindGiftGoesToOrdinaryCapitalLossForPersonAndCorporation() {
        // Alex dies in 2028, so 2026 is not the year before a death: there s. 111(2) would deduct the bond's own
        // net capital loss against any income, lowering the federal tax the gift's claim is held to.
        var personalBondLoss = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 52}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "name": "Salary", "personId": "p1", "amount": {"_type": "FIXED", "value": 100000}, "frequency": "YEARLY"}
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Gift bond",
                        "amount": {"_type": "FIXED", "value": 40000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "investments"
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000},
                    {
                      "id": "investments",
                      "name": "Bonds",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "bond", "name": "Gov bond", "type": "DEBT_OF_A_GOVERNMENT", "balance": 40000, "adjustedCostBase": 60000}
                        ]
                      }
                    }
                  ]
                }
                """);

        var pReq = fromPlan.calculatorRequestsOfEachYear(personalBondLoss, RunInputs.PLAN)
                .get(Y2026)
                .personalTax()
                .getPeople()
                .getFirst();
        assertThat(pReq.getGiftedSecuritiesCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(pReq.getBondsGainOrLoss()).isEqualTo(Money.of(-20_000));
        assertThat(engine.project(personalBondLoss, false)
                        .years()
                        .getFirst()
                        .household()
                        .taxes()
                        .get(ALEX)
                        .nominal()
                        .allowableDonations())
                .isEqualTo(Money.of(40_000));

        var corpLoss = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Gift equity",
                        "amount": {"_type": "FIXED", "value": 40000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "opco-investments",
                        "paidBy": {"corporationId": "opco"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 80000}},
                      "accounts": [
                        {"id": "opco-chequing", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 20000},
                        {
                          "id": "opco-investments",
                          "name": "OpCo Equity",
                          "_type": "NON_REGISTERED",
                          "holdings": {"_type": "SUMMARY", "balance": 40000, "adjustedCostBase": 60000}
                        }
                      ]
                    }
                  ]
                }
                """);

        var opcoTax = engine.project(corpLoss, false)
                .years()
                .getFirst()
                .corporations()
                .get(OPCO)
                .nominal()
                .tax();
        assertThat(opcoTax.schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(opcoTax.schedule6().shares()).isEqualTo(Money.of(-20_000));
        assertThat(opcoTax.schedule6().totalCapitalLosses()).isEqualTo(Money.of(20_000));
        assertThat(opcoTax.donationsDeducted()).isEqualTo(Money.of(40_000));
    }

    @Test
    void depreciatedInKindGiftTriggersSuperficialLossWhenReacquiredWithin30Days() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "name": "Salary", "personId": "p1", "amount": {"_type": "FIXED", "value": 100000}, "frequency": "YEARLY"}
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Gift equity at loss",
                        "amount": {"_type": "FIXED", "value": 40000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "investments"
                      }
                    ],
                    "transfers": [
                      {
                        "id": "rebuy",
                        "name": "Reacquire identical ETF",
                        "amount": {"_type": "FIXED", "value": 40000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-15"},
                        "fromAccountId": "chequing",
                        "toAccountId": "other"
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000},
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "eq", "name": "Equity", "security": "XEQT", "balance": 40000, "adjustedCostBase": 60000}
                        ]
                      }
                    },
                    {
                      "id": "other",
                      "name": "Other broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "eq2", "name": "Equity", "security": "XEQT", "balance": 0, "adjustedCostBase": 0}
                        ]
                      }
                    }
                  ]
                }
                """);

        var year = engine.project(request, false).years().getFirst().household();
        assertThat(year.taxes().get(ALEX).nominal().income().sharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(year.taxes().get(ALEX).nominal().allowableDonations()).isEqualTo(Money.of(40_000));
        // $20,000 denied under s. 54 / s. 40(2)(g)(i) moves onto the substitute XEQT holding's ACB (s. 53(1)(f)).
        assertThat(year.accounts().get(AccountId.of("other")).nominal().adjustedCostBase())
                .isEqualTo(Money.of(60_000));
    }

    @Test
    void postClosingCorporateInKindDonationFallsBackToHouseholdCash() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2028-01-01", "lifeExpectancy": 52}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "name": "Salary", "personId": "p1", "amount": {"_type": "FIXED", "value": 80000}, "frequency": "YEARLY"}
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Recurring donation",
                        "amount": {"_type": "FIXED", "value": 10000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "opco-investments",
                        "paidBy": {"corporationId": "opco"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "closes": {"_type": "DATE", "date": "2026-12-31"},
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 50000}},
                      "accounts": [
                        {"id": "opco-chequing", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 30000},
                        {
                          "id": "opco-investments",
                          "name": "OpCo Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {"_type": "SUMMARY", "balance": 20000, "adjustedCostBase": 4000}
                        }
                      ]
                    }
                  ]
                }
                """);

        var response = engine.project(request, false);
        var y2026Corp = response.years().get(0).corporations().get(OPCO).nominal();
        assertThat(y2026Corp.tax().schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.of(8_000));

        // After closing at 2026-12-31, 2027's payment falls back to household cash rather than failing on a closed
        // corporate account.
        var y2027 = response.years().get(1);
        assertThat(y2027.household().taxes().get(ALEX).nominal().allowableDonations())
                .isEqualTo(Money.of(10_000));
        assertThat(y2027.household().accounts().get(CHEQUING).nominal().withdrawals())
                .isGreaterThanOrEqualTo(Money.of(10_000));
    }

    @Test
    void inKindExpenseIsNotSharedByGroupShares() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "name": "Salary", "personId": "p1", "amount": {"_type": "FIXED", "value": 100000}, "frequency": "YEARLY"}
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "In-kind gift",
                        "group": "Charity",
                        "amount": {"_type": "FIXED", "value": 20000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "inKind": true,
                        "fromAccountId": "investments"
                      }
                    ],
                    "groupShares": [
                      {
                        "group": "Charity",
                        "paidBy": {"corporationId": "opco", "share": 0.5}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000},
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {"_type": "SUMMARY", "balance": 40000, "adjustedCostBase": 10000}
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-chequing", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 20000}]
                    }
                  ]
                }
                """);

        var year = engine.project(request, false).years().getFirst();
        assertThat(year.nominal().spendingPaidByCorporations()).isEqualTo(Money.ZERO);
        assertThat(year.household().taxes().get(ALEX).nominal().allowableDonations())
                .isEqualTo(Money.of(20_000));
    }

    @Test
    void refusesInvalidInKindConfigurations() {
        assertRefused("""
                "credit": "MEDICAL_EXPENSE",
                "forPersonId": "p1",
                "inKind": true,
                "fromAccountId": "investments"
                """, "must be DONATION when inKind is true");
        assertRefused("""
                "inKind": true,
                "fromAccountId": "investments"
                """, "must be DONATION when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true
                """, "must be given when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "chequing"
                """, "must be a non-registered account when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "tfsa"
                """, "must be a non-registered account when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "opco-investments"
                """, "must be a household non-registered account when paidBy is left out");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "investments",
                "paidBy": {"corporationId": "opco"}
                """, "must be a non-registered account of opco when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "holdco-investments",
                "paidBy": {"corporationId": "opco"}
                """, "must be a non-registered account of opco when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "opco-investments",
                "paidBy": {"corporationId": "opco", "share": 0.5}
                """, "must be 1 when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "opco-investments",
                "paidBy": {"corporationId": "opco", "method": "REIMBURSED"}
                """, "must be DIRECT when inKind is true");
        assertRefused("""
                "credit": "DONATION",
                "inKind": true,
                "fromAccountId": "opco-investments",
                "paidBy": {"corporationId": "opco", "taxableBenefitToId": "p1"}
                """, "must be left out when inKind is true");
    }

    private void assertRefused(String expenseFields, String expectedMessage) {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Gift",
                        "amount": {"_type": "FIXED", "value": 10000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        %s
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000},
                    {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 10000}},
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {"_type": "SUMMARY", "balance": 20000, "adjustedCostBase": 10000}
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [
                        {"id": "opco-chequing", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 10000},
                        {"id": "opco-investments", "name": "OpCo Inv", "_type": "NON_REGISTERED", "holdings": {"_type": "SUMMARY", "balance": 20000, "adjustedCostBase": 5000}}
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [
                        {"id": "holdco-chequing", "name": "HoldCo Cash", "_type": "CHEQUING", "balance": 10000},
                        {"id": "holdco-investments", "name": "HoldCo Inv", "_type": "NON_REGISTERED", "holdings": {"_type": "SUMMARY", "balance": 20000, "adjustedCostBase": 5000}}
                      ]
                    }
                  ]
                }
                """.formatted(expenseFields));

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(expectedMessage);
    }

    private ProjectionRequest parse(String raw) {
        return Json.mapper().readValue(raw, ProjectionRequest.class);
    }

    private static String personalPlanJson(long donationAmount, long invBalance, long invAcb, boolean inKind) {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01", "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "name": "Salary", "personId": "p1", "amount": {"_type": "FIXED", "value": 300000}, "frequency": "YEARLY"}
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Gift",
                        "amount": {"_type": "FIXED", "value": %d},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "credit": "DONATION",
                        "fromAccountId": "investments",
                        "inKind": %s
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 150000},
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "eq", "name": "Equity", "security": "XEQT", "balance": %d, "adjustedCostBase": %d}
                        ]
                      }
                    }
                  ]
                }
                """.formatted(donationAmount, inKind, invBalance, invAcb);
    }

    private static String jointAsymmetricPlanJson(
            int lifeExpectancy,
            long chequingBalance,
            long alexSalary,
            String expensesJson,
            String transfersJson,
            String extraAccountsJson) {
        String incomes = alexSalary > 0 ? """
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "name": "Salary", "personId": "p1", "amount": {"_type": "FIXED", "value": %d}, "frequency": "YEARLY"}
                  ],""".formatted(alexSalary) : "";
        String alexRetired = alexSalary > 0 ? "2028-01-01" : "2020-01-01";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "%s", "lifeExpectancy": %d},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1966-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": %d}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "harvestLosses": false,
                  %s
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [%s],
                    "expenses": [%s]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": %d},
                    {
                      "id": "p1-broker",
                      "name": "Alex broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "p1-eq", "name": "Equity", "security": "XEQT", "balance": 40000, "adjustedCostBase": 80000}
                        ]
                      }
                    },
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
                          {"id": "j-eq", "name": "Equity", "security": "XEQT", "balance": 40000, "adjustedCostBase": 20000}
                        ]
                      }
                    }%s
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": ["p1", "p2"]
                }
                """.formatted(
                        alexRetired,
                        lifeExpectancy,
                        lifeExpectancy,
                        incomes,
                        transfersJson,
                        expensesJson,
                        chequingBalance,
                        extraAccountsJson);
    }
}
