package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.calculate;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.request;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRatesTestUtils;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ResolvableType;

/**
 * The optimizing calculator's policies, on the engine alone (docs/testing.md: optimality tested on the pure
 * calculator, never against a second search): each election it chooses is the one its rule names, read from the
 * filings the rule reads. A request giving the election is the pure calculator's, so each candidate is filed by giving
 * it.
 */
class ElectingCorporateTaxCalculatorTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId MIDCO = CorporationId.of("midco");

    /** Further than any payout a dollar more can still pay out (ElectingCorporateTaxCalculator.LARGER_TRIED). */
    private static final long CENTS_PAST = 300;

    private static final Divided NIL = new Divided(Money.ZERO, Money.ZERO);

    /**
     * {@code CREDIT_FIRST}: the deduction chosen is nil or the foreign tax the credits leave unused with nil deducted
     * (at most the tax paid) at the dollar rounded down (line 407 is a dollar line, and never past the unused tax), and
     * its own Part I tax is no higher than the other's, a tie to the deduction. The tax paid is drawn at the cent, so
     * the unused tax has cents.
     */
    @Property(tries = Tries.NORMAL)
    void creditFirstChoosesTheLessTaxOfItsTwo(@ForAll("foreignTaxAtTheCent") Foreign f) {
        var request = request(single(f, null));
        var chosen = tax(calculate(request), OPCO);
        var credited = tax(calculate(request(single(f, Money.ZERO))), OPCO);
        Money unused = unused(f, credited).roundedTo(Money.DOLLAR, RoundingMode.FLOOR);
        if (!f.taxPaid().isPositive()) {
            // Nothing to deduct: the election doesn't arise, so nothing is chosen.
            assertThat(chosen.foreignTaxDeduction()).isEqualTo(Money.ZERO);
            assertThat(made(chosen, ElectingCorporateTaxCalculator.FOREIGN_TAX_DEDUCTION))
                    .isEmpty();
            return;
        }
        assertThat(made(chosen, ElectingCorporateTaxCalculator.FOREIGN_TAX_DEDUCTION))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.policy()).isEqualTo("CREDIT_FIRST");
                    assertThat(e.amount()).isEqualTo(chosen.foreignTaxDeduction());
                });
        if (!unused.isPositive()) {
            assertThat(chosen.foreignTaxDeduction()).isEqualTo(Money.ZERO);
            return;
        }
        var deducted = tax(calculate(request(single(f, unused))), OPCO);
        assertThat(chosen.foreignTaxDeduction()).isIn(Money.ZERO, unused);
        if (partI(deducted).isGreaterThan(partI(credited))) {
            assertThat(chosen.foreignTaxDeduction()).isEqualTo(Money.ZERO);
            assertThat(partI(chosen)).isEqualTo(partI(credited));
        } else {
            assertThat(chosen.foreignTaxDeduction()).isEqualTo(unused);
            assertThat(partI(chosen)).isEqualTo(partI(deducted));
        }
    }

    /** A deduction given is filed as given, at its dollar, and named in no election. */
    @Property(tries = Tries.NORMAL)
    void aGivenDeductionPassesThrough(@ForAll("foreignTax") Foreign f, @ForAll("shares") BigDecimal share) {
        Money given = f.taxPaid().times(share).toMoney(Precision.DOLLARS, RoundingMode.DOWN);
        var tax = tax(calculate(request(single(f, given))), OPCO);
        assertThat(tax.foreignTaxDeduction()).isEqualTo(given);
        assertThat(made(tax, ElectingCorporateTaxCalculator.FOREIGN_TAX_DEDUCTION))
                .isEmpty();
    }

    /**
     * {@code MOST_THE_TAX_CAN_USE}: line 632 left out is claimed at the largest whole dollar up to column 1I (the line
     * 632 a filing claiming all the foreign tax line 407 leaves writes) whose own filing writes it as claimed and whose
     * room covers it (A18): the chosen claim does, and every whole dollar above it up to 1I, filed, doesn't, so no claim
     * the search's bound passes over fits (most of the draws whose room falls short of 1I have more than $100 between
     * the claim and 1I). It is named
     * in the elections, and the year filed with that claim given is the same year. The election is one the pure
     * calculator takes only given where foreign tax is paid.
     */
    @Property(tries = Tries.NORMAL)
    void theCreditIsTheMostTheTaxCanUse(@ForAll("creditRooms") Foreign f, @ForAll("shares") BigDecimal share) {
        Money deduction = f.taxPaid().times(share).toMoney(Precision.DOLLARS, RoundingMode.DOWN);
        var chosen = tax(calculate(request(single(f, deduction, null))), OPCO);
        var all = tax(calculate(request(single(f, deduction, f.taxPaid().minus(deduction)))), OPCO);
        Money most = all.federal().nonBusinessForeignTaxCredit();
        Money claimed = chosen.federal().nonBusinessForeignTaxCredit();
        assertThat(claimed).isLessThanOrEqualTo(most);
        assertThat(claimed).isLessThanOrEqualTo(ElectingCorporateTaxCalculator.roomFor(chosen.federal()));
        for (Money c = claimed.plus(Money.DOLLAR); !c.isGreaterThan(most); c = c.plus(Money.DOLLAR)) {
            var larger = tax(calculate(request(single(f, deduction, c))), OPCO).federal();
            assertThat(larger.nonBusinessForeignTaxCredit().equals(c)
                            && !ElectingCorporateTaxCalculator.roomFor(larger).isLessThan(c))
                    .as("a claim of %s, above the %s chosen, fits", c, claimed)
                    .isFalse();
        }
        assertThat(made(chosen, ElectingCorporateTaxCalculator.FOREIGN_TAX_CREDIT))
                .hasSize(f.taxPaid().isPositive() ? 1 : 0)
                .allSatisfy(e -> {
                    assertThat(e.policy()).isEqualTo("MOST_THE_TAX_CAN_USE");
                    assertThat(e.amount()).isEqualTo(claimed);
                });
        var given = tax(calculate(request(single(f, deduction, claimed))), OPCO);
        assertThat(given.withElections(chosen.elections())).isEqualTo(chosen);
        boolean taken = ElectingCorporateTaxCalculator.FOREIGN_TAX_CREDITS.given(request(single(f, deduction, null)));
        assertThat(taken).isEqualTo(!f.taxPaid().isPositive());
    }

    /**
     * On a connected pair (the recipient's Part IV reads the payer's refund, which the payer's deduction moves), each
     * corporation's deduction is the one chosen with the other's given: the rule's objective, each corporation's own
     * Part I tax, reads only its own line 407.
     */
    @Property(tries = Tries.NORMAL)
    void aConnectedPairChoosesEachOnItsOwn(
            @ForAll("foreignTax") Foreign payer,
            @ForAll("foreignTax") Foreign recipient,
            @ForAll("dividends") Money dividend) {
        var both = calculate(request(pair(payer, null, recipient, null, dividend)));
        Money payers = tax(both, OPCO).foreignTaxDeduction();
        Money recipients = tax(both, HOLDCO).foreignTaxDeduction();
        var payerGiven = calculate(request(pair(payer, payers, recipient, null, dividend)));
        var recipientGiven = calculate(request(pair(payer, null, recipient, recipients, dividend)));
        assertThat(tax(payerGiven, HOLDCO).foreignTaxDeduction()).isEqualTo(recipients);
        assertThat(tax(recipientGiven, OPCO).foreignTaxDeduction()).isEqualTo(payers);
    }

    /**
     * {@code MOST_TO_HOLDERS}: the payout chosen is all the corporation has (given, it isn't refused), and no cent of
     * the next three dollars is: each leaves something undistributed, more or less, so none larger is all it has. Three
     * dollars is enough: a payout d more brings at most 38 1/3% of d and a dollar's rounding more refund (Part III and
     * III.1 only lower it), so anything past $1.62 more leaves it short.
     */
    @Property(tries = Tries.NORMAL)
    void aWindUpPaysOutTheMostThatIsAllItHas(@ForAll("windUps") WindUp w) {
        var chosen = tax(calculate(request(windUp(w, null))), OPCO);
        Money x = chosen.getWindUp().fundsDistributed();
        assertThat(made(chosen, ElectingCorporateTaxCalculator.PAYOUT))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.policy()).isEqualTo("MOST_TO_HOLDERS");
                    assertThat(e.amount()).isEqualTo(x);
                });
        assertThatNoException().isThrownBy(() -> calculate(request(windUp(w, x))));
        for (long cents = 1; cents <= CENTS_PAST; cents++) {
            Money larger = x.plus(Money.of(BigDecimal.valueOf(cents, 2)));
            assertThatThrownBy(() -> calculate(request(windUp(w, larger))))
                    .as("a payout of %s", larger)
                    .isInstanceOf(InvalidRequestException.class);
        }
    }

    /**
     * {@code MOST_THE_YEAR_CAN_USE}: from the filing with every claim at nil, line 225 is s. 111(1.1)'s least in full,
     * rounded up to the dollar; line 260 2H up to the income line 332 leaves; line 130 line 102 up to what the gifts
     * leave. Each is named in the elections, and filed as chosen.
     */
    @Property(tries = Tries.NORMAL)
    void theClaimsAreTheMostTheYearCanUse(@ForAll("losses") Losses l) {
        var chosen = tax(calculate(request(losses(l, true))), OPCO);
        var nil = tax(calculate(request(losses(l, false))), OPCO);
        Money least = nil.netCapitalLossesDeductible();
        Money capital = least.isPositive()
                ? least.dividedBy(nil.capitalGainsInclusionRate()).toMoney(Precision.DOLLARS, RoundingMode.CEILING)
                : Money.ZERO;
        Money income = nil.netIncome()
                .minus(nil.taxableDividendsDeductible())
                .minus(least.roundedToDollar())
                .atLeastZero();
        Money gifts = nil.schedule2().maximumDeduction().min(income).roundedToDollar();
        Money nonCapital = nil.schedule4()
                .nonCapital()
                .beginning()
                .min(income.minus(gifts).atLeastZero())
                .roundedToDollar();
        assertThat(claim(chosen, ElectingCorporateTaxCalculator.CAPITAL_LOSSES)).isEqualTo(capital);
        assertThat(claim(chosen, ElectingCorporateTaxCalculator.DONATIONS)).isEqualTo(gifts);
        assertThat(claim(chosen, ElectingCorporateTaxCalculator.NON_CAPITAL_LOSSES))
                .isEqualTo(nonCapital);
        assertThat(chosen.netCapitalLossDeduction()).isEqualTo(least.roundedToDollar());
        assertThat(chosen.donationsDeducted()).isEqualTo(gifts);
        assertThat(chosen.nonCapitalLossDeduction()).isEqualTo(nonCapital);
    }

    /**
     * s. 111(1)(a) has no limit to the year's income: a given non-capital loss claim past income is filed whole,
     * reducing taxable income to nil (s. 248(1)) and consuming the claim (s. 111(3)(a)(i)) without creating a new
     * non-capital loss (s. 111(8) E(b)).
     */
    @Test
    void aGivenNonCapitalLossClaimPastIncomeIsFiledWhole() {
        var req = request("""
                {"id": "opco",
                  "activeBusinessIncome": 10000,
                  "opening": {"nonCapitalLosses": 50000},
                  "claims": {"nonCapitalLosses": 30000}
                }""");
        var tax = tax(calculate(req), OPCO);
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of("30000"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLoss()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLosses()).isEqualTo(Money.of("20000"));
    }

    /**
     * The claim left out, a later year's loss carried back is still deducted whole past the income: the loss year's
     * request is its claim (s. 111(1)(a)), once the 20,000 carried in is (s. 111(3)(b)(i)), and none of it is a loss
     * (s. 111(8) E(b)).
     */
    @Test
    void aLossCarriedBackIsDeductedWholePastIncomeWithTheClaimLeftOut() {
        var req = request("""
                {"id": "opco",
                  "activeBusinessIncome": 20000,
                  "opening": {"nonCapitalLosses": 20000},
                  "nonCapitalLossesCarriedBack": 32334
                }""");
        var tax = tax(calculate(req), OPCO);
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of("52334"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLoss()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLosses()).isEqualTo(Money.ZERO);
    }

    /**
     * The claim left out, a later year's loss carried back is deducted whole even where a subsidiary's loss is deemed
     * the corporation's for this year itself (s. 88(1.1)(c)): line 105 holds that one, but it is no loss of a year
     * before, so line 130 can't take it (s. 111(1)(a)), and it isn't among the earlier losses s. 111(3)(b)(i) has
     * deducted first. Worked by hand: calendar 2026, no income, no loss of its own before; $10,000 of a later year's loss
     * carried back (line 102 with it); the subsidiary's $50,000 keyed by December 31, 2026, its winding-up commenced
     * November 1, 2025 (line 105). Line 130 is $10,000, taxable income nil, and the $50,000 alone is carried forward.
     * Counted among the earlier losses, the $50,000 left unclaimed held the carried-back loss back: line 130 nil.
     */
    @Test
    void aLossCarriedBackIsDeductedWholeBesideASubsidiarysLossOfTheYear() {
        var req = request("""
                {"id": "opco",
                  "opening": {"woundUpSubsidiaries": [{"taxableIncome": 0, "businessLimit": 0,
                      "windingUpCommenced": "2025-11-01", "nonCapitalLosses": {"2026-12-31": 50000}}]},
                  "nonCapitalLossesCarriedBack": 10000
                }""");
        var tax = tax(calculate(req), OPCO);
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of("10000"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLosses()).isEqualTo(Money.of("50000"));
    }

    /**
     * A holder's income read with its payer's claims chosen: OpCo's $30,000 of interest takes its $30,000 of losses,
     * so its taxable income, s. 129(4)'s refundable portion, its non-eligible RDTOH and its refund on the $30,000
     * dividend are nil; HoldCo's Part IV in respect of it (s. 186(1)(b), its share of the refund) is nil, so s. 55(2)
     * makes all of it past the nil safe income a gain: $15,000 taxable, line 320 nil, and its claim $15,000 of its
     * $50,000. Read from OpCo claiming nil, the refund would be $9,200 (30 2/3% of $30,000), leaving $24,000 a dividend
     * and a $3,000 claim, $12,000 of HoldCo's income left to tax at nil (a comparison's group, 2026-12-04).
     */
    @Test
    void aHoldersClaimIsReadWithItsPayersClaimsChosen() {
        var tax = calculate(request("""
                {"id": "opco", "name": "OpCo", "associatedGroup": "family",
                 "investmentIncome": {"interest": 30000},
                 "opening": {"nonCapitalLosses": 30000}, "dividendsPaid": {"nonEligible": 30000}},
                {"id": "holdco", "name": "HoldCo", "associatedGroup": "family",
                 "opening": {"nonCapitalLosses": 50000},
                 "dividendsReceived": [{"fromCorporationId": "opco",
                   "payerShareholdings": {"corporationId": "opco",
                     "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100}],
                     "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]},
                   "dividends": {"nonEligible": 30000}, "safeIncome": 0}]}
                """));
        assertThat(tax(tax, OPCO).nonCapitalLossDeduction()).isEqualTo(Money.of("30000"));
        assertThat(tax(tax, OPCO).dividendRefund().nonEligible()).isEqualTo(Money.ZERO);
        var holdco = tax(tax, HOLDCO);
        assertThat(holdco.netIncome()).isEqualTo(Money.of("15000"));
        assertThat(holdco.taxableDividendsDeductible()).isEqualTo(Money.ZERO);
        assertThat(claim(holdco, ElectingCorporateTaxCalculator.NON_CAPITAL_LOSSES))
                .isEqualTo(Money.of("15000"));
        assertThat(holdco.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(holdco.nonCapitalLosses()).isEqualTo(Money.of("35000"));
    }

    /** Where the year's income leaves part of the 20,000 carried in undeducted, s. 111(3)(b)(i) bars the carry-back. */
    @Test
    void aLossCarriedBackWaitsOnTheEarlierLossesWithTheClaimLeftOut() {
        var req = request("""
                {"id": "opco",
                  "activeBusinessIncome": 15000,
                  "opening": {"nonCapitalLosses": 20000},
                  "nonCapitalLossesCarriedBack": 32334
                }""");
        var tax = tax(calculate(req), OPCO);
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of("15000"));
        assertThat(tax.nonCapitalLosses()).isEqualTo(Money.of("37334"));
    }

    /**
     * {@code QUARTERLY_WHERE_IT_QUALIFIES}: the frequency left out is quarterly where the filing shows it qualifies,
     * else monthly; the option left out is {@code FIRST_INSTALMENT_BASE} (the policy's), named only where instalments
     * are required, and the province's the federal one ({@code AS_THE_FEDERAL}). The year files as given them.
     */
    @Property(tries = Tries.NORMAL)
    void theInstalmentsAreChosenByTheirRules(@ForAll("instalmentYears") Instalments i) {
        var chosen = tax(calculate(request(instalments(i, null))), OPCO);
        var payments = chosen.payments();
        var frequency = payments.qualifiesForQuarterly() ? InstalmentFrequency.QUARTERLY : InstalmentFrequency.MONTHLY;
        assertThat(payments.frequency()).isEqualTo(frequency);
        assertThat(made(chosen, ElectingCorporateTaxCalculator.INSTALMENT_FREQUENCY))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.option()).isEqualTo(frequency.name());
                    assertThat(e.policy()).isEqualTo("QUARTERLY_WHERE_IT_QUALIFIES");
                });
        var option = made(chosen, ElectingCorporateTaxCalculator.INSTALMENT_OPTION);
        if (payments.federalInstalmentsRequired()) {
            assertThat(option).singleElement().satisfies(e -> {
                assertThat(e.option()).isEqualTo("FIRST_INSTALMENT_BASE");
                assertThat(e.policy()).isEqualTo("FIRST_INSTALMENT_BASE");
            });
        } else {
            assertThat(option).isEmpty();
        }
        var provincial = made(chosen, "Taxation Act, 2007 s. 116(1)");
        if (payments.provincialInstalmentsRequired()) {
            assertThat(provincial).singleElement().satisfies(e -> {
                assertThat(e.option()).isEqualTo("FIRST_INSTALMENT_BASE");
                assertThat(e.policy()).isEqualTo("AS_THE_FEDERAL");
            });
        } else {
            assertThat(provincial).isEmpty();
        }
        var given = tax(calculate(request(instalments(i, frequency))), OPCO);
        assertThat(given.payments()).isEqualTo(payments);
        assertThat(made(given, ElectingCorporateTaxCalculator.INSTALMENT_FREQUENCY))
                .isEmpty();
    }

    /**
     * The pure calculator refuses an instalment option left out only once the year's tax shows instalments are
     * required, federal or the province's.
     */
    @Property(tries = Tries.NORMAL)
    void thePureCalculatorRefusesAnOptionLeftOutWhereInstalmentsAreRequired(@ForAll("instalmentYears") Instalments i) {
        var request = normalized(request(instalments(i, InstalmentFrequency.MONTHLY)));
        var response = calculatePure(request);
        var payments = tax(response, OPCO).payments();
        assertThat(DefaultCorporateTaxCalculator.missing(request, response))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrderElementsOf(Stream.of(
                                payments.federalInstalmentsRequired() ? "corporations[0].instalmentOption" : null,
                                payments.provincialInstalmentsRequired()
                                        ? "corporations[0].provincialInstalments.instalmentOption"
                                        : null)
                        .filter(java.util.Objects::nonNull)
                        .toList());
    }

    /**
     * {@code IN_FULL}: each designation left out is the most s. 88(1)(d) allows, read from the filing with it and those
     * above it at nil and those below as chosen; on a chain, the lower first.
     */
    @Property(tries = Tries.NORMAL)
    void theBumpIsTheMostItAllows(@ForAll("bumps") Bump b, @ForAll boolean chain) {
        var chosen = calculate(request(bumps(b, chain, null, null, null)));
        Money lower = bump(tax(chosen, chain ? MIDCO : HOLDCO));
        Money payout = tax(chosen, HOLDCO).getWindUp().fundsDistributed();
        var atNil = normalized(request(bumps(b, chain, Money.ZERO, Money.ZERO, payout)));
        var lowest = WindingUpSubsidiaryOf.builder()
                .parent(chain ? MIDCO : HOLDCO)
                .subsidiary(0)
                .build();
        assertThat(lower).isEqualTo(getRequired(WindingUp.mostBumps(atNil, calculatePure(atNil)), lowest));
        if (chain) {
            var above = normalized(request(bumps(b, true, lower, Money.ZERO, payout)));
            var top =
                    WindingUpSubsidiaryOf.builder().parent(HOLDCO).subsidiary(0).build();
            assertThat(bump(tax(chosen, HOLDCO)))
                    .isEqualTo(getRequired(WindingUp.mostBumps(above, calculatePure(above)), top));
        }
    }

    /**
     * {@code UP_TO_THE_ACCOUNT} and {@code UP_TO_THE_POOL}: each wind-up's split left out is read from the filing with
     * it and those above it at nil, those below as chosen and the payouts as chosen: the capital dividend its deemed
     * dividend up to the CDA immediately before it, the eligible designation what that leaves up to the GRIP left. On
     * a chain the subsidiary's first, since its capital and eligible dividends join its parent's CDA and GRIP. Each is
     * named where a deemed dividend is paid, and filed as chosen.
     */
    @Property(tries = Tries.NORMAL)
    void theSplitIsUpToTheAccountAndThePool(@ForAll("splits") Split s, @ForAll boolean chain) {
        var chosen = calculate(request(splits(s, chain, null, null, null)));
        var opco = tax(chosen, OPCO);
        var holdcoPaid = chain ? tax(chosen, HOLDCO).getWindUp().fundsDistributed() : null;
        var payouts = new Payouts(opco.getWindUp().fundsDistributed(), holdcoPaid);
        var atNil = normalized(request(splits(s, chain, NIL, NIL, payouts)));
        var lower = rule(getRequired(WindingUp.rooms(atNil, calculatePure(atNil)), OPCO));
        assertThatTheSplitIs(opco, lower);
        if (chain) {
            var above = normalized(request(splits(s, true, lower, NIL, payouts)));
            var upper = rule(getRequired(WindingUp.rooms(above, calculatePure(above)), HOLDCO));
            assertThatTheSplitIs(tax(chosen, HOLDCO), upper);
        }
    }

    /** The pure calculator refuses a split left out only once the year shows the wind-up pays a deemed dividend. */
    @Property(tries = Tries.NORMAL)
    void thePureCalculatorRefusesASplitLeftOutWhereADeemedDividendIsPaid(@ForAll("splits") Split s) {
        Money paid = tax(calculate(request(splits(s, false, null, null, null))), OPCO)
                .getWindUp()
                .fundsDistributed();
        var request = normalized(request(splits(s, false, null, null, new Payouts(paid, null))));
        var response = calculatePure(request);
        var out = tax(response, OPCO).getWindUp();
        assertThat(DefaultCorporateTaxCalculator.missing(request, response))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrderElementsOf(
                        out.fundsDistributed()
                                        .minus(out.paidUpCapitalReturned())
                                        .isPositive()
                                ? java.util.List.of(
                                        "corporations[1].windUp.capitalDividendElected",
                                        "corporations[1].windUp.eligibleDividendDesignated")
                                : java.util.List.of());
    }

    /** The pure calculator refuses the s. 184(3) election left out where the wind-up's capital dividend is given. */
    @Property(tries = Tries.NORMAL)
    void thePureCalculatorRefusesTheSeparateDividendLeftOutWhereTheCapitalDividendIsGiven(@ForAll("splits") Split s) {
        var out = tax(calculate(request(splits(s, false, null, null, null))), OPCO)
                .getWindUp();
        var given = new Divided(out.capitalDividend(), out.eligibleDividend());
        var request = normalized(request(splits(s, false, given, null, new Payouts(out.fundsDistributed(), null))
                .replace(NOT_SEPARATE, "")));
        var response = calculatePure(request);
        var paid = tax(response, OPCO).getWindUp();
        assertThat(DefaultCorporateTaxCalculator.missing(request, response))
                .extracting(ValidationError::field)
                .containsExactlyElementsOf(
                        paid.fundsDistributed()
                                        .minus(paid.paidUpCapitalReturned())
                                        .isPositive()
                                ? java.util.List.of("corporations[1].windUp.separateDividend")
                                : java.util.List.of());
    }

    /** A given capital carry-back with precedingYears passes untouched and round-trips through the pure path. */
    @Test
    void aGivenCapitalCarryBackWithPrecedingYearsPassesUntouched() {
        var req = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "opening": {"notional": {"nonEligibleRdtoh": 3067, "cda": 10000}},
                      "claims": {"carryBack": {"capitalLossToFirstYear": 4000}},
                      "windUp": {"cash": 14983, "investments": 10000, "investmentsCostBase": 20000}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {"id": "opco", "name": "OpCo", "investmentIncome": {"capitalGains": 20000}}
                      ]
                    }
                  ]
                }
                """);
        var context = SpecificationContextEngine.context();
        var normalizer = context.getBean(CorporateTaxNormalizer.class);
        var calculator = context.getBean(CorporateTaxCalculator.class);
        var optimized = calculator.optimized(normalizer.normalize(req));
        var result = optimized.result();
        var tax = tax(result, OPCO);
        assertThat(tax.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.of(4000));
        assertThat(tax.schedule4().capital().closing()).isEqualTo(Money.of(6000));
        assertThat(made(tax, ElectingCorporateTaxCalculator.CARRY_BACK_FIRST)).isEmpty();
        assertThat(result.precedingYears()).hasSize(1);
        assertThat(result.precedingYears().getFirst().year()).isEqualTo(Year.of(2026));
        assertThat(result.precedingTaxChange(OPCO).isNegative()).isTrue();
        var pureResult = calculator.calculate(optimized.request());
        assertThat(pureResult.corporations().get(OPCO).netTax()).isEqualTo(tax.netTax());
        assertThat(pureResult.corporations().get(OPCO).getWindUp().fundsDistributed())
                .isEqualTo(tax.getWindUp().fundsDistributed());
        assertThat(pureResult.precedingYears()).isEqualTo(result.precedingYears());
    }

    /**
     * {@code MOST_TAX_A_DOLLAR_FIRST} on a small loss across two preceding years with differing marginal rates:
     * chooses the highest net tax per dollar deducted first, verified against every whole-dollar split.
     */
    @Test
    void capitalCarryBackChoosesYearWithMostTaxPerDollarAgainstEveryWholeDollar() {
        String preceding = """
                [
                  {
                    "year": 2027,
                    "corporations": [
                      {
                        "id": "opco",
                        "name": "OpCo",
                        "investmentIncome": {"capitalGains": 24}
                      }
                    ]
                  },
                  {
                    "year": 2026,
                    "corporations": [
                      {
                        "id": "opco",
                        "name": "OpCo",
                        "investmentIncome": {"capitalGains": 40},
                        "dividendsPaid": {"nonEligible": 40}
                      }
                    ]
                  }
                ]
                """;
        var req = fullRequest("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "investmentIncome": {"capitalGains": -40}
                    }
                  ],
                  "precedingYears": %s
                }
                """.formatted(preceding));
        var chosen = calculate(req);
        var tax = tax(chosen, OPCO);
        assertThat(tax.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.of(24));
        assertThat(tax.schedule4().capital().carryBackToSecondYear()).isEqualTo(Money.of(16));
        assertThat(tax.schedule4().capital().closing()).isEqualTo(Money.ZERO);
        assertThat(claim(tax, ElectingCorporateTaxCalculator.CARRY_BACK_FIRST)).isEqualTo(Money.of(24));
        assertThat(claim(tax, ElectingCorporateTaxCalculator.CARRY_BACK_SECOND)).isEqualTo(Money.of(16));

        Money chosenRefund = chosen.precedingTaxChange(OPCO).negate();
        Money bestRefund = Money.ZERO;
        for (int first = 0; first <= 40; first++) {
            int second = 40 - first;
            var trial = fullRequest("""
                    {
                      "year": 2028,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "investmentIncome": {"capitalGains": -40},
                          "claims": {"carryBack": {"capitalLossToFirstYear": %d, "capitalLossToSecondYear": %d}}
                        }
                      ],
                      "precedingYears": %s
                    }
                    """.formatted(first, second, preceding));
            Money refund = calculate(trial).precedingTaxChange(OPCO).negate();
            if (refund.isGreaterThan(bestRefund)) {
                bestRefund = refund;
            }
        }
        assertThat(chosenRefund).isEqualTo(bestRefund);
    }

    /**
     * {@code MOST_TAX_A_DOLLAR_FIRST} for a non-capital loss across two preceding years of differing marginal rates:
     * the year returning the most per dollar (2026, at 3.2% Ontario for half the year) first, as much as it takes, then
     * the other; no split of the loss in steps of $100 returns more net tax.
     */
    @Test
    void nonCapitalCarryBackChoosesYearWithMostTaxPerDollarAgainstEverySplit() {
        String preceding = """
                [
                  {
                    "year": 2027,
                    "corporations": [{"id": "opco", "name": "OpCo", "activeBusinessIncome": 5000}]
                  },
                  {
                    "year": 2026,
                    "corporations": [{"id": "opco", "name": "OpCo", "activeBusinessIncome": 2000}]
                  }
                ]
                """;
        var req = fullRequest("""
                {
                  "year": 2028,
                  "corporations": [{"id": "opco", "name": "OpCo", "activeBusinessIncome": -3000}],
                  "precedingYears": %s
                }
                """.formatted(preceding));
        var chosen = calculate(req);
        var tax = tax(chosen, OPCO);
        assertThat(tax.schedule4().nonCapital().carryBackToFirstYear()).isEqualTo(Money.of(1000));
        assertThat(tax.schedule4().nonCapital().carryBackToSecondYear()).isEqualTo(Money.of(2000));
        assertThat(tax.schedule4().nonCapital().closing()).isEqualTo(Money.ZERO);
        assertThat(claim(tax, ElectingCorporateTaxCalculator.NON_CAPITAL_CARRY_BACK_FIRST))
                .isEqualTo(Money.of(1000));
        assertThat(claim(tax, ElectingCorporateTaxCalculator.NON_CAPITAL_CARRY_BACK_SECOND))
                .isEqualTo(Money.of(2000));

        Money chosenRefund = chosen.precedingTaxChange(OPCO).negate();
        Money bestRefund = Money.ZERO;
        for (int first = 0; first <= 3000; first += 100) {
            var trial = fullRequest("""
                    {
                      "year": 2028,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "activeBusinessIncome": -3000,
                          "claims": {"carryBack": {"nonCapitalLossToFirstYear": %d, "nonCapitalLossToSecondYear": %d}}
                        }
                      ],
                      "precedingYears": %s
                    }
                    """.formatted(first, 3000 - first, preceding));
            Money refund = calculate(trial).precedingTaxChange(OPCO).negate();
            if (refund.isGreaterThan(bestRefund)) {
                bestRefund = refund;
            }
        }
        assertThat(chosenRefund).isEqualTo(bestRefund);
    }

    /**
     * Carrying back to year t-2 lowers t-2's closing RDTOH, cascading through t-1's dividend refund (s. 129(1), (4)),
     * and when the loss exceeds t-2's taxable capital gains only the amount actually deducted is carried back.
     */
    @Test
    void capitalCarryBackCascadesRdtohThroughIntermediateYearAndRespectsClaimedCap() {
        var req = fullRequest("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "windUp": {"cash": 50000, "investments": 10000, "investmentsCostBase": 40000}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2027,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "opening": {"notional": {"nonEligibleRdtoh": 3067}},
                          "dividendsPaid": {"nonEligible": 8000}
                        }
                      ]
                    },
                    {
                      "year": 2026,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "investmentIncome": {"capitalGains": 20000}
                        }
                      ]
                    }
                  ]
                }
                """);
        var result = calculate(req);
        var tax = tax(result, OPCO);
        assertThat(tax.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.ZERO);
        assertThat(tax.schedule4().capital().carryBackToSecondYear()).isEqualTo(Money.of(20000));
        assertThat(tax.schedule4().capital().closing()).isEqualTo(Money.of(10000));
        assertThat(result.precedingYears())
                .extracting(CorporateTaxResponse.ReassessedYear::year)
                .containsExactly(Year.of(2027), Year.of(2026));
        assertThat(result.precedingYears().get(0).corporations().get(OPCO).netTax())
                .isEqualTo(Money.of(3067));
        assertThat(result.precedingYears().get(1).corporations().get(OPCO).netTax())
                .isEqualTo(Money.of(-5017));
        assertThat(result.precedingTaxChange(OPCO)).isEqualTo(Money.of(-1950));
        assertThat(tax.getWindUp().fundsDistributed()).isEqualTo(Money.of(61950));
    }

    /** A subsidiary's capital carry-back is chosen before its parent so the parent sees its post-refund payout. */
    @Test
    void capitalCarryBackSubsidiaryRunsBeforeParent() {
        var req = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "sub",
                      "name": "SubCo",
                      "opening": {"notional": {"nonEligibleRdtoh": 3067, "cda": 10000}},
                      "windUp": {
                        "cash": 14983,
                        "investments": 10000,
                        "investmentsCostBase": 20000,
                        "shareClasses": [{"id": "common"}],
                        "shareholders": [{"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 1}]}]
                      }
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "windUp": {
                        "cash": 10000,
                        "subsidiaries": [{"corporationId": "sub"}]
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {"id": "sub", "name": "SubCo", "investmentIncome": {"capitalGains": 20000}},
                        {"id": "holdco", "name": "HoldCo"}
                      ]
                    }
                  ]
                }
                """);
        var result = calculate(req);
        var subId = CorporationId.of("sub");
        var subTax = tax(result, subId);
        var holdcoTax = tax(result, HOLDCO);
        assertThat(subTax.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.of(10000));
        assertThat(subTax.getWindUp().fundsDistributed()).isEqualTo(Money.of(29025));
        assertThat(holdcoTax.getWindUp().fundsDistributed()).isEqualTo(Money.of(39025));
    }

    /** Carrying back past the year's own capital loss or to a year the corporation did not file in is refused. */
    @Test
    void capitalCarryBackRefusedPastOwnLossOrToUnfiledYear() {
        var pastLoss = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "investmentIncome": {"capitalGains": -4000},
                      "claims": {"carryBack": {"capitalLossToFirstYear": 6000}}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {"id": "opco", "name": "OpCo", "investmentIncome": {"capitalGains": 20000}}
                      ]
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> calculate(pastLoss))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(e -> assertThat(((InvalidRequestException) e).getErrors())
                        .extracting(ValidationError::field)
                        .contains("corporations[0].claims.carryBack"));

        var unfiledYear = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "investmentIncome": {"capitalGains": -4000},
                      "claims": {"carryBack": {"capitalLossToSecondYear": 2000}}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {"id": "opco", "name": "OpCo", "investmentIncome": {"capitalGains": 20000}}
                      ]
                    }
                  ]
                }
                """);
        assertThatThrownBy(() -> calculate(unfiledYear))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(e -> assertThat(((InvalidRequestException) e).getErrors())
                        .extracting(ValidationError::field)
                        .contains("corporations[0].claims.carryBack.capitalLossToSecondYear"));
    }

    /** An odd-dollar capital loss carried back does not overshoot its own net capital loss on round-trip. */
    @Test
    void oddDollarCapitalLossCarryBackRoundTripsCleanly() {
        var req = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "investmentIncome": {"capitalGains": -15001}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {"id": "opco", "name": "OpCo", "investmentIncome": {"capitalGains": 30000}}
                      ]
                    }
                  ]
                }
                """);
        var context = SpecificationContextEngine.context();
        var normalizer = context.getBean(CorporateTaxNormalizer.class);
        var calculator = context.getBean(CorporateTaxCalculator.class);
        var optimized = calculator.optimized(normalizer.normalize(req));
        var result = optimized.result();
        var pureResult = calculator.calculate(optimized.request());
        assertThat(pureResult.corporations().get(OPCO).schedule4().capital().carryBackToFirstYear())
                .isEqualTo(result.corporations().get(OPCO).schedule4().capital().carryBackToFirstYear());
        assertThat(pureResult.precedingYears()).isEqualTo(result.precedingYears());
    }

    /** A subsidiary's capital carry-back still runs before its parent when the parent is listed first. */
    @Test
    void capitalCarryBackParentListedBeforeSubsidiaryStillRunsSubsidiaryFirst() {
        var req = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "windUp": {
                        "cash": 10000,
                        "subsidiaries": [{"corporationId": "sub"}]
                      }
                    },
                    {
                      "id": "sub",
                      "name": "SubCo",
                      "opening": {"notional": {"nonEligibleRdtoh": 3067, "cda": 10000}},
                      "windUp": {
                        "cash": 14983,
                        "investments": 10000,
                        "investmentsCostBase": 20000,
                        "shareClasses": [{"id": "common"}],
                        "shareholders": [{"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 1}]}]
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {"id": "sub", "name": "SubCo", "investmentIncome": {"capitalGains": 20000}},
                        {"id": "holdco", "name": "HoldCo"}
                      ]
                    }
                  ]
                }
                """);
        var result = calculate(req);
        var subTax = tax(result, CorporationId.of("sub"));
        var holdcoTax = tax(result, HOLDCO);
        assertThat(subTax.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.of(10000));
        assertThat(subTax.getWindUp().fundsDistributed()).isEqualTo(Money.of(29025));
        assertThat(holdcoTax.getWindUp().fundsDistributed()).isEqualTo(Money.of(39025));
    }

    /**
     * s. 111(3)(b): a preceding year whose explicit capital loss claim left earlier net capital losses unexhausted
     * cannot receive a carry-back from a later year.
     */
    @Test
    void capitalCarryBackBlockedWhenExplicitPrecedingClaimLeavesEarlierLossesUnexhausted() {
        var req = fullRequest("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "investmentIncome": {"capitalGains": -10000}
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {
                          "id": "opco",
                          "name": "OpCo",
                          "investmentIncome": {"capitalGains": 20000},
                          "opening": {"netCapitalLosses": {"2024-12-31": 5000}},
                          "claims": {"capitalLosses": 2000}
                        }
                      ]
                    }
                  ]
                }
                """);
        var chosen = calculate(req);
        assertThat(tax(chosen, OPCO).schedule4().capital().carryBackToFirstYear())
                .isEqualTo(Money.ZERO);
        assertThat(chosen.precedingYears()).isEmpty();
    }

    /** A preceding year before the first stored year produces a single violation on {@code precedingYears[0].year}. */
    @Test
    void preFirstStoredPrecedingYearProducesSingleViolation() {
        var req = fullRequest("""
                {
                  "year": 2026,
                  "corporations": [{"id": "opco", "name": "OpCo"}],
                  "precedingYears": [
                    {"year": 2025, "corporations": [{"id": "opco", "name": "OpCo"}]}
                  ]
                }
                """);
        var validator = SpecificationContextEngine.context().getBean(jakarta.validation.Validator.class);
        var violations = validator.validate(req);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("precedingYears[0].year");
    }

    private static CorporateTaxRequest fullRequest(String json) {
        return Json.mapper().readValue(json, CorporateTaxRequest.class);
    }

    /** The split as the rules read it from {@code rooms}. */
    private static Divided rule(WindingUpRooms rooms) {
        Money deemed = rooms.deemedDividend();
        Money capital = deemed.min(rooms.capitalDividendAccount());
        return new Divided(capital, deemed.minus(capital).min(rooms.generalRateIncomePool()));
    }

    private void assertThatTheSplitIs(CorporateTax tax, Divided split) {
        var out = tax.getWindUp();
        assertThat(out.capitalDividend()).isEqualTo(split.capital());
        assertThat(out.eligibleDividend()).isEqualTo(split.eligible());
        var capital = made(tax, ElectingCorporateTaxCalculator.CAPITAL_DIVIDEND);
        var eligible = made(tax, ElectingCorporateTaxCalculator.ELIGIBLE_DESIGNATION);
        if (!out.fundsDistributed().minus(out.paidUpCapitalReturned()).isPositive()) {
            assertThat(capital).isEmpty();
            assertThat(eligible).isEmpty();
            return;
        }
        assertThat(capital).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(split.capital());
            assertThat(e.policy()).isEqualTo("UP_TO_THE_ACCOUNT");
        });
        assertThat(eligible).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(split.eligible());
            assertThat(e.policy()).isEqualTo("UP_TO_THE_POOL");
        });
    }

    /** A wind-up's capital dividend elected and eligible designation. */
    record Divided(Money capital, Money eligible) {}

    /** OpCo's payout and, on a chain, HoldCo's. */
    record Payouts(Money opco, @Nullable Money holdco) {}

    @Builder(toBuilder = true)
    record Split(
            Money cash,
            Money investments,
            Money costBase,
            Money grip,
            Money cda,
            Money nerdtoh,
            Money parentGrip,
            Money parentCda) {}

    @Provide
    Arbitrary<Split> splits() {
        return Combinators.combine(
                        cents(0, 300_000),
                        cents(0, 200_000),
                        cents(0, 200_000),
                        dollars(0, 100_000),
                        dollars(0, 100_000),
                        dollars(0, 30_000),
                        dollars(0, 50_000),
                        dollars(0, 50_000))
                .as((cash, investments, costBase, grip, cda, nerdtoh, parentGrip, parentCda) -> Split.builder()
                        .cash(cash)
                        .investments(investments)
                        .costBase(costBase)
                        .grip(grip)
                        .cda(cda)
                        .nerdtoh(nerdtoh)
                        .parentGrip(parentGrip)
                        .parentCda(parentCda)
                        .build());
    }

    /**
     * OpCo winding up, paying out to HoldCo winding up with it, or (no chain) to holders the request doesn't name, HoldCo
     * then not winding up; each split and the payouts given where not null.
     */
    private static String splits(
            Split s, boolean chain, @Nullable Divided lower, @Nullable Divided upper, @Nullable Payouts payouts) {
        String opco = """
                {"id": "opco", "name": "OpCo", "instalments": "MONTHLY",
                 "opening": {"notional": {"grip": %s, "cda": %s, "nonEligibleRdtoh": %s}},
                 "windUp": {"cash": %s, "investments": %s, "investmentsCostBase": %s, "paidUpCapital": 100%s%s}}
                """.formatted(
                        s.grip(),
                        s.cda(),
                        s.nerdtoh(),
                        s.cash(),
                        s.investments(),
                        s.costBase(),
                        divided(lower),
                        payouts == null ? "" : ", \"fundsDistributed\": " + payouts.opco());
        if (!chain) {
            return "{\"id\": \"holdco\", \"name\": \"HoldCo\", \"instalments\": \"MONTHLY\"}, " + opco;
        }
        Money holdcoPaid = payouts == null ? null : payouts.holdco();
        String holdco = """
                {"id": "holdco", "name": "HoldCo", "instalments": "MONTHLY",
                 "opening": {"notional": {"grip": %s, "cda": %s}},
                 "windUp": {"paidUpCapital": 100, "subsidiaries": [{"corporationId": "opco", "payoutShare": 1}]%s%s}}
                """.formatted(
                        s.parentGrip(),
                        s.parentCda(),
                        divided(upper),
                        holdcoPaid == null ? "" : ", \"fundsDistributed\": " + holdcoPaid);
        return holdco + ", " + opco;
    }

    private static final String NOT_SEPARATE = ", \"separateDividend\": false";

    private static String divided(@Nullable Divided split) {
        return split == null
                ? ""
                : ", \"capitalDividendElected\": " + split.capital() + ", \"eligibleDividendDesignated\": "
                        + split.eligible() + NOT_SEPARATE;
    }

    @Builder(toBuilder = true)
    record Bump(
            Money investments,
            Money costBase,
            Money sharesCostBase,
            Money dividends,
            Money valueAtControl,
            Money costAtControl) {}

    @Provide
    Arbitrary<Bump> bumps() {
        return Combinators.combine(
                        dollars(0, 200_000),
                        dollars(0, 200_000),
                        dollars(0, 250_000),
                        dollars(0, 20_000),
                        dollars(0, 200_000),
                        dollars(0, 200_000))
                .as((investments, costBase, shares, dividends, value, cost) -> Bump.builder()
                        .investments(investments)
                        .costBase(costBase)
                        .sharesCostBase(shares)
                        .dividends(dividends)
                        .valueAtControl(value)
                        .costAtControl(cost)
                        .build());
    }

    @Builder(toBuilder = true)
    record Losses(Money business, Money gains, Money netCapital, Money nonCapital, Money giftsCarried, Money gifts) {}

    @Builder(toBuilder = true)
    record Instalments(
            Money business, Money interest, Money lastYearsTax, Money lastYearsProvincialTax, Money lastYearsIncome) {}

    @Provide
    Arbitrary<Losses> losses() {
        return Combinators.combine(
                        dollars(-100_000, 400_000),
                        cents(-50_000, 200_000),
                        cents(0, 150_000),
                        cents(0, 300_000),
                        dollars(0, 50_000),
                        dollars(0, 50_000))
                .as((business, gains, netCapital, nonCapital, giftsCarried, gifts) -> Losses.builder()
                        .business(business)
                        .gains(gains)
                        .netCapital(netCapital)
                        .nonCapital(nonCapital)
                        .giftsCarried(giftsCarried)
                        .gifts(gifts)
                        .build());
    }

    @Provide
    Arbitrary<Instalments> instalmentYears() {
        return Combinators.combine(
                        dollars(0, 900_000),
                        cents(0, 200_000),
                        dollars(0, 120_000),
                        dollars(0, 40_000),
                        dollars(0, 900_000))
                .as((business, interest, tax, provincial, income) -> Instalments.builder()
                        .business(business)
                        .interest(interest)
                        .lastYearsTax(tax)
                        .lastYearsProvincialTax(provincial)
                        .lastYearsIncome(income)
                        .build());
    }

    /** @param rental a rental loss, where foreign income from property is more than the investment income it's in */
    @Builder(toBuilder = true)
    record Foreign(Money business, Money interest, Money income, Money taxPaid, Money rental) {}

    @Builder(toBuilder = true)
    record WindUp(Money cash, Money investments, Money costBase, Money interest, Money nerdtoh, Money erdtoh) {}

    @Provide
    Arbitrary<Foreign> foreignTax() {
        return Combinators.combine(dollars(-50_000, 600_000), cents(0, 200_000), cents(1, 150_000), shares())
                .as((business, interest, income, share) -> Foreign.builder()
                        .business(business)
                        .interest(interest)
                        .income(income)
                        .taxPaid(income.times(share).toMoney(Precision.DOLLARS, RoundingMode.DOWN))
                        .rental(Money.ZERO)
                        .build());
    }

    /** {@link #foreignTax} with the tax paid at the cent. */
    @Provide
    Arbitrary<Foreign> foreignTaxAtTheCent() {
        return Combinators.combine(
                        foreignTax(), Arbitraries.longs().between(0, 99).map(c -> Money.of(BigDecimal.valueOf(c, 2))))
                .as((f, cents) -> f.taxPaid().plus(cents).isGreaterThan(f.income())
                        ? f
                        : f.toBuilder().taxPaid(f.taxPaid().plus(cents)).build());
    }

    /**
     * {@link #foreignTax}, and half the time a small business beside foreign income a rental loss mostly offsets, so
     * line 405 binds and the general reduction's room is small: there the credit can pass the tax the other deductions leave, and line 638's H can be nil.
     */
    @Provide
    Arbitrary<Foreign> creditRooms() {
        var tight = Combinators.combine(dollars(0, 40_000), cents(1, 60_000), shares(), shares())
                .as((business, income, paid, offset) -> Foreign.builder()
                        .business(business)
                        .interest(Money.ZERO)
                        .income(income)
                        .taxPaid(income.times(paid).toMoney(Precision.DOLLARS, RoundingMode.DOWN))
                        .rental(income.times(offset)
                                .toMoney(Precision.DOLLARS, RoundingMode.DOWN)
                                .negate())
                        .build());
        // Business income with the small business deduction beside foreign income a rental loss takes most of the net
        // income from: column 1I is then the tax otherwise payable, which the deduction and the reduction leave the
        // room short of, and the search's legs are long.
        var binding = Combinators.combine(
                        dollars(10_000, 500_000),
                        cents(1_000, 300_000),
                        sharesBetween("0.3", "1"),
                        sharesBetween("0.5", "1"))
                .as((business, income, paid, offset) -> Foreign.builder()
                        .business(business)
                        .interest(Money.ZERO)
                        .income(income)
                        .taxPaid(income.times(paid).toMoney(Precision.DOLLARS, RoundingMode.DOWN))
                        .rental(business.plus(income)
                                .times(offset)
                                .toMoney(Precision.DOLLARS, RoundingMode.DOWN)
                                .negate())
                        .build());
        return Arbitraries.oneOf(foreignTax(), tight, binding);
    }

    @Provide
    Arbitrary<WindUp> windUps() {
        return Combinators.combine(
                        cents(0, 300_000),
                        cents(0, 500_000),
                        cents(0, 500_000),
                        cents(0, 50_000),
                        dollars(0, 60_000),
                        dollars(0, 20_000))
                .as((cash, investments, costBase, interest, nerdtoh, erdtoh) -> WindUp.builder()
                        .cash(cash)
                        .investments(investments)
                        .costBase(costBase)
                        .interest(interest)
                        .nerdtoh(nerdtoh)
                        .erdtoh(erdtoh)
                        .build());
    }

    @Provide
    Arbitrary<Money> dividends() {
        return dollars(1, 50_000);
    }

    private static Arbitrary<BigDecimal> sharesBetween(String low, String high) {
        return Arbitraries.bigDecimals()
                .between(new BigDecimal(low), new BigDecimal(high))
                .ofScale(4);
    }

    @Provide
    Arbitrary<BigDecimal> shares() {
        return Arbitraries.bigDecimals()
                .between(BigDecimal.ZERO, BigDecimal.ONE)
                .ofScale(2);
    }

    private static Arbitrary<Money> dollars(long from, long to) {
        return Arbitraries.longs().between(from, to).map(Money::of);
    }

    private static Arbitrary<Money> cents(long fromDollars, long toDollars) {
        return Arbitraries.longs()
                .between(fromDollars * 100, toDollars * 100)
                .map(c -> Money.of(BigDecimal.valueOf(c, 2)));
    }

    private static String single(Foreign f, Money deduction) {
        return """
                {"id": "opco", "name": "OpCo", "activeBusinessIncome": %s,
                 "investmentIncome": {"interest": %s, "foreignNonBusinessIncome": %s, "foreignNonBusinessTaxPaid": %s}%s}
                """.formatted(f.business(), f.interest(), f.income(), f.taxPaid(), claims(deduction));
    }

    /** With line 407 given and line 632 given where {@code credit} is. */
    private static String single(Foreign f, Money deduction, @Nullable Money credit) {
        return """
                {"id": "opco", "name": "OpCo", "activeBusinessIncome": %s,
                 "investmentIncome": {"interest": %s, "foreignNonBusinessIncome": %s, "foreignNonBusinessTaxPaid": %s,
                  "rentalIncome": %s},
                 "claims": {"foreignNonBusinessIncomeTaxDeducted": %s%s}}
                """.formatted(
                        f.business(),
                        f.interest(),
                        f.income(),
                        f.taxPaid(),
                        f.rental(),
                        deduction,
                        credit == null ? "" : ", \"foreignTaxCredit\": " + credit);
    }

    private static String pair(
            Foreign payer, Money payerDeduction, Foreign recipient, Money recipientDeduction, Money dividend) {
        return """
                {"id": "opco", "name": "OpCo", "associatedGroup": "family", "activeBusinessIncome": %s,
                 "investmentIncome": {"interest": %s, "foreignNonBusinessIncome": %s, "foreignNonBusinessTaxPaid": %s},
                 "opening": {"notional": {"nonEligibleRdtoh": 40000}}, "dividendsPaid": {"nonEligible": %s}%s},
                {"id": "holdco", "name": "HoldCo", "associatedGroup": "family",
                 "investmentIncome": {"interest": %s, "foreignNonBusinessIncome": %s, "foreignNonBusinessTaxPaid": %s},
                 "dividendsReceived": [{"fromCorporationId": "opco",
                   "payerShareholdings": {"corporationId": "opco",
                     "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100}],
                     "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]},
                   "dividends": {"nonEligible": %s}}]%s}
                """.formatted(
                        payer.business(),
                        payer.interest(),
                        payer.income(),
                        payer.taxPaid(),
                        dividend,
                        claims(payerDeduction),
                        recipient.interest(),
                        recipient.income(),
                        recipient.taxPaid(),
                        dividend,
                        claims(recipientDeduction));
    }

    private static String windUp(WindUp w, Money fundsDistributed) {
        return """
                {"id": "opco", "name": "OpCo", "investmentIncome": {"interest": %s},
                 "opening": {"notional": {"nonEligibleRdtoh": %s, "eligibleRdtoh": %s}},
                 "windUp": {"cash": %s, "investments": %s, "investmentsCostBase": %s, "paidUpCapital": 100%s}}
                """.formatted(
                        w.interest(),
                        w.nerdtoh(),
                        w.erdtoh(),
                        w.cash(),
                        w.investments(),
                        w.costBase(),
                        fundsDistributed == null ? "" : ", \"fundsDistributed\": " + fundsDistributed);
    }

    /**
     * HoldCo winding up OpCo's property into it, or on a chain MidCo's, which winds up OpCo's into itself; each
     * designation and HoldCo's payout given where not null (the instalments given, as the pure calculator needs them;
     * the payout doesn't move what its subsidiaries distribute).
     */
    private static String bumps(Bump b, boolean chain, Money lower, Money upper, Money payout) {
        String paid = payout == null ? "" : "\"fundsDistributed\": " + payout + ", ";
        String subsidiary = """
                {"corporationId": "%s", "payoutShare": 1, "propertyDistributed": true,
                 "lastAcquiredControl": {"investmentsFairMarketValue": %s, "investmentsCostAmount": %s}%s}
                """;
        String opco = """
                {"id": "opco", "name": "OpCo", "instalments": "MONTHLY", "windUp": {"investments": %s, "investmentsCostBase": %s,
                 "shareClasses": [{"id": "common", "paidUpCapital": 100}], %s}}
                """.formatted(
                b.investments(), b.costBase(), heldBy(chain ? "midco" : "holdco", b.sharesCostBase(), b.dividends()));
        String toOpco = subsidiary.formatted("opco", b.valueAtControl(), b.costAtControl(), designated(lower));
        if (!chain) {
            return "{\"id\": \"holdco\", \"name\": \"HoldCo\", \"instalments\": \"MONTHLY\", \"windUp\": {" + paid
                    + "\"subsidiaries\": ["
                    + toOpco + "]}}, " + opco;
        }
        String toMidco = subsidiary.formatted("midco", b.valueAtControl(), b.costAtControl(), designated(upper));
        return "{\"id\": \"holdco\", \"name\": \"HoldCo\", \"instalments\": \"MONTHLY\", \"windUp\": {" + paid
                + "\"subsidiaries\": ["
                + toMidco + "]}}, "
                + "{\"id\": \"midco\", \"name\": \"MidCo\", \"instalments\": \"MONTHLY\", \"windUp\": {"
                + "\"shareClasses\": [{\"id\": \"common\"}], " + heldBy("holdco", b.sharesCostBase(), Money.ZERO)
                + ", \"subsidiaries\": ["
                + toOpco
                + "]}}, " + opco;
    }

    /**
     * s. 88(1)(d)(ii): a parent's bump on shares distributed in kind cannot exceed A − (B + C) on its part of the
     * shares. With 90% of 3 shares and $100.01 excess at control, the exact limit is $90.009: the engine floors to
     * $90.00 (never rounds half up to $90.01) and refuses $90.01 when given.
     */
    @Test
    void sharesBumpLimitFloorsAtTheCentSoDesignationNeverExceedsLimit() {
        String template = """
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "instalments": "MONTHLY",
                      "windUp": {
                        "cash": 0,
                        "paidUpCapital": 0,
                        "shareClasses": [{"id": "common", "issuedShares": 10}],
                        "shareholders": [
                          {
                            "corporationId": "holdco",
                            "holdings": [{"shareClassId": "common", "shares": 9, "adjustedCostBase": 500}]
                          }
                        ],
                        "sharesDistributed": [
                          {
                            "corporationId": "held",
                            "shares": 3,
                            "fairMarketValue": 300,
                            "adjustedCostBase": 100,
                            "lastAcquiredControl": {"fairMarketValue": 200.01, "costAmount": 100}%s
                          }
                        ]
                      }
                    }
                  ]
                }""";

        var chosen = normalized(Json.mapper().readValue(template.formatted(""), CorporateTaxRequest.class));
        var tax = calculate(chosen).corporations().get(CorporationId.of("opco"));
        assertThat(tax).isNotNull();
        var received = tax.windUp().shareholders().getFirst().sharesReceived().getFirst();
        // Parent's 9/10 of $100 ACB is $90.00, plus floored bump $90.00 (not $90.01 from half-up of $90.009) = $180.00.
        assertThat(received.cost()).isEqualTo(Money.of("180.00"));

        var pastLimit = normalized(
                Json.mapper().readValue(template.formatted(", \"bumpDesignated\": 90.01"), CorporateTaxRequest.class));
        assertThatThrownBy(() -> calculate(pastLimit))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("bumpDesignated")
                .hasMessageContaining("$90.00");
    }

    /**
     * Every share of its one class held by {@code parent}: wound up into it under s. 88(1), at the cost base and with
     * the dividends received its subsidiary entry gives.
     */
    private static String heldBy(String parent, Money costBase, Money dividends) {
        return """
                "shareholders": [{"corporationId": "%s", "holdings": [{"shareClassId": "common", "shares": 1,
                 "adjustedCostBase": %s, "dividendsReceived": %s}]}]""".formatted(parent, costBase, dividends);
    }

    private static String designated(Money bump) {
        return bump == null ? "" : ", \"bumpDesignated\": " + bump;
    }

    private static Money bump(CorporateTax tax) {
        return made(tax, ElectingCorporateTaxCalculator.BUMP).stream()
                .map(e -> java.util.Objects.requireNonNull(e.amount()))
                .findFirst()
                .orElse(Money.ZERO);
    }

    private static CorporateTaxRequest normalized(CorporateTaxRequest request) {
        return SpecificationContextEngine.context()
                .getBean(CorporateTaxNormalizer.class)
                .normalize(request);
    }

    private static CorporateTaxResponse calculatePure(CorporateTaxRequest request) {
        return pure().worked(Elected.of(request, java.util.List.of()));
    }

    /** With {@code leftOut}, every claim left to the rule; else each at nil. */
    private static String losses(Losses l, boolean leftOut) {
        return """
                {"id": "opco", "name": "OpCo", "activeBusinessIncome": %s, "investmentIncome": {"capitalGains": %s},
                 "donations": %s,
                 "opening": {"netCapitalLosses": {"2024-12-31": %s}, "nonCapitalLosses": %s, "donations": {"2024-12-31": %s}}%s}
                """.formatted(
                l.business(),
                l.gains(),
                l.gifts(),
                l.netCapital(),
                l.nonCapital(),
                l.giftsCarried(),
                leftOut ? "" : ", \"claims\": {\"capitalLosses\": 0, \"donations\": 0, \"nonCapitalLosses\": 0}");
    }

    private static String instalments(Instalments i, InstalmentFrequency frequency) {
        return """
                {"id": "opco", "name": "OpCo", "activeBusinessIncome": %s, "investmentIncome": {"interest": %s},
                 "opening": {"federalTax": %s, "provincialTax": %s, "taxableIncome": %s}%s}
                """.formatted(
                        i.business(),
                        i.interest(),
                        i.lastYearsTax(),
                        i.lastYearsProvincialTax(),
                        i.lastYearsIncome(),
                        frequency == null ? "" : ", \"instalments\": \"" + frequency + "\"");
    }

    private static DefaultCorporateTaxCalculator pure() {
        var context = SpecificationContextEngine.context();
        var reference = ReferenceDataTestUtils.of();
        var capitalRules = CapitalPropertyBeanConfig.capitalPropertyRules(reference);
        var prescribedRates = PrescribedRatesTestUtils.of();
        return new DefaultCorporateTaxCalculator(
                tables(context),
                provinces(context),
                context.getBean(TimeLimits.class),
                prescribedRates,
                capitalRules.file().getSmallHoldingThreshold(),
                capitalRules.used(),
                "test");
    }

    @SuppressWarnings("unchecked") // The bean asked for by its generic type.
    private static ByYear<CorporateTaxTables> tables(ApplicationContext context) {
        return (ByYear<CorporateTaxTables>)
                context.getBeanProvider(ResolvableType.forClassWithGenerics(ByYear.class, CorporateTaxTables.class))
                        .getObject();
    }

    @SuppressWarnings("unchecked") // The bean asked for by its generic type.
    private static ByProvince<ProvincialCorporateTax> provinces(ApplicationContext context) {
        return (ByProvince<ProvincialCorporateTax>) context.getBeanProvider(
                        ResolvableType.forClassWithGenerics(ByProvince.class, ProvincialCorporateTax.class))
                .getObject();
    }

    private static java.util.List<ElectionMade> made(CorporateTax tax, String election) {
        return tax.elections().stream()
                .filter(e -> e.election().equals(election))
                .toList();
    }

    private static Money claim(CorporateTax tax, String election) {
        var made = made(tax, election);
        return made.isEmpty()
                ? Money.ZERO
                : java.util.Objects.requireNonNull(made.getFirst().amount());
    }

    private static String claims(Money deduction) {
        return deduction == null ? "" : ", \"claims\": {\"foreignNonBusinessIncomeTaxDeducted\": " + deduction + "}";
    }

    private static CorporateTax tax(CorporateTaxResponse response, CorporationId id) {
        return getRequired(response.corporations(), id);
    }

    /** Of the province's credit, only what its tax took counts as used: line 408 can pass it (5E nil at least). */
    private static Money unused(Foreign f, CorporateTax credited) {
        var provincial = credited.provincial();
        Money provincialUsed = provincial
                .basicTax()
                .minus(provincial.smallBusinessDeduction())
                .atLeastZero()
                .min(provincial.nonBusinessForeignTaxCredit());
        return f.taxPaid()
                .minus(credited.federal().nonBusinessForeignTaxCredit())
                .minus(provincialUsed)
                .min(f.taxPaid());
    }

    @Test
    void payableStepResolvesArtificialDesignation2CycleAndRoundTripsOnPurePath() {
        var context = SpecificationContextEngine.context();
        var calc = context.getBean(CorporateTaxCalculator.class);
        var norm = context.getBean(CorporateTaxNormalizer.class);
        var req = norm.normalize(request("""
                {
                  "id": "c",
                  "province": "ON",
                  "taxYearStart": "2026-01-01",
                  "taxYearEnd": "2026-06-26",
                  "artificialEligibleDesignation": true,
                  "opening": {
                    "notional": {
                      "eligibleRdtoh": 157,
                      "nonEligibleRdtoh": 30,
                      "grip": 16630,
                      "cdaNetGains": 112.87
                    }
                  },
                  "windUp": {
                    "cash": 0.41,
                    "investments": 1777.70,
                    "investmentsCostBase": 15523.19,
                    "paidUpCapital": 0.09
                  }
                }"""));
        var opt = calc.optimized(req);
        var corp = tax(opt.result(), CorporationId.of("c"));
        assertThat(corp.getWindUp().fundsDistributed()).isEqualTo(Money.of("1488.58"));
        assertThat(corp.warnings()).noneMatch(w -> w.code().equals("SOLVER_NOT_CONVERGED"));
        var pure = calc.calculate(opt.request());
        assertThat(tax(pure, CorporationId.of("c")).getWindUp().fundsDistributed())
                .isEqualTo(Money.of("1488.58"));
    }

    @Test
    void purePathRefusesFundsDistributedWhenDeemedDividendZeroLeavesSplitsNull() {
        var context = SpecificationContextEngine.context();
        var calc = context.getBean(CorporateTaxCalculator.class);
        var norm = context.getBean(CorporateTaxNormalizer.class);
        var req = norm.normalize(request("""
                {
                  "id": "c",
                  "province": "ON",
                  "instalments": "MONTHLY",
                  "instalmentOption": "FIRST_INSTALMENT_BASE",
                  "provincialInstalments": {
                    "_type": "ON",
                    "instalmentOption": "FIRST_INSTALMENT_BASE"
                  },
                  "windUp": {
                    "cash": 100,
                    "paidUpCapital": 10,
                    "fundsDistributed": 10
                  }
                }"""));
        assertThatThrownBy(() -> calc.calculate(CorporateTaxCalculator.elected(req)))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(e -> assertThat(((InvalidRequestException) e).getErrors())
                        .anyMatch(err -> err.field().equals("corporations[0].windUp.fundsDistributed")));
    }

    @Test
    void purePathRefusesNonStepRefundDipWhenZeroUndistributedPayoutExists() {
        var context = SpecificationContextEngine.context();
        var calc = context.getBean(CorporateTaxCalculator.class);
        var norm = context.getBean(CorporateTaxNormalizer.class);
        var req = norm.normalize(request("""
                {
                  "id": "c",
                  "province": "ON",
                  "instalments": "MONTHLY",
                  "instalmentOption": "FIRST_INSTALMENT_BASE",
                  "provincialInstalments": {
                    "_type": "ON",
                    "instalmentOption": "FIRST_INSTALMENT_BASE"
                  },
                  "dividendsPaid": {"eligible": 0.25, "nonEligible": 1.10},
                  "opening": {
                    "notional": {"nonEligibleRdtoh": 10, "grip": 10}
                  },
                  "windUp": {
                    "cash": 1.15,
                    "paidUpCapital": 0,
                    "fundsDistributed": 1.24,
                    "capitalDividendElected": 0,
                    "eligibleDividendDesignated": 1.24,
                    "separateDividend": false
                  }
                }"""));
        assertThatThrownBy(() -> calc.calculate(CorporateTaxCalculator.elected(req)))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(e -> assertThat(((InvalidRequestException) e).getErrors())
                        .anyMatch(err -> err.field().equals("corporations[0].windUp.fundsDistributed")));
    }

    /**
     * Of a wind-up's payouts that are each all it has: one keeping the capital dividend elected whole first (the
     * owner's convention, 2026-11-30), even over one found from more dollars tried or paying more; then, as before it
     * (the owner's, 2026-11-18), the most dollars more tried that are kept, then the largest. Without an election, an
     * exact payout and a payable side a dollar and more past it found from a dollar more: the larger.
     */
    @Test
    void aPayoutKeepingTheCapitalDividendWholeIsPreferredThenTheMostDollarsMore() {
        var preferred = ElectingCorporateTaxCalculator.PayoutFound.PREFERRED;
        var cut = found("776260.72", false, 0);
        var cutFromMore = found("776262.10", false, 2);
        var whole = found("776261.36", true, 0);
        var wholeLarger = found("776262.36", true, 0);
        assertThat(Stream.of(cut, whole).max(preferred)).contains(whole);
        assertThat(Stream.of(cut, cutFromMore, whole).max(preferred)).contains(whole);
        assertThat(Stream.of(cut, whole, wholeLarger).max(preferred)).contains(wholeLarger);

        var exact = found("1500.00", true, 0);
        var payableDollarMore = found("1501.37", true, 1);
        assertThat(Stream.of(exact, payableDollarMore).max(preferred)).contains(payableDollarMore);
        var twoMore = found("1502.00", true, 2);
        var oneMorePayingMore = found("1502.40", true, 1);
        assertThat(Stream.of(exact, oneMorePayingMore, twoMore).max(preferred)).contains(twoMore);
    }

    /**
     * Guard against stale cache keys in {@link ElectingCorporateTaxCalculator}'s shared wind-up caches
     * ({@code unpaidCache} and {@code roomsAtZeroCache}, docs/architecture.md, Caches): changing any field a
     * zero-payout wind-up or its CDA/GRIP rooms depends on returns the changed result, while varying fields outside the
     * normalized key (cash, paid-up capital, line 100) still yields exact results matching a fresh calculator.
     */
    @Test
    void windUpCachesRespondToEveryDependentFieldChange() {
        var base = request("""
                {"id": "opco",
                 "activeBusinessIncome": 10000,
                 "opening": {"notional": {"cda": 5000, "grip": 4000, "nonEligibleRdtoh": 3000}},
                 "windUp": {"cash": 50000, "investments": 20000, "investmentsCostBase": 10000, "paidUpCapital": 1000}}
                """);
        var first = tax(calculate(base), OPCO);

        // Varying fields normalized out of the cache keys (cash, paidUpCapital, capitalDividendElected) must still
        // yield exact results.
        var moreCash = base.withCorporations(List.of(base.getCorporations()
                .getFirst()
                .withWindUp(base.getCorporations().getFirst().getWindUp().withCash(Money.of("80000")))));
        assertThat(tax(calculate(moreCash), OPCO).getWindUp().fundsDistributed())
                .isGreaterThan(first.getWindUp().fundsDistributed());

        var higherPuc = base.withCorporations(List.of(base.getCorporations()
                .getFirst()
                .withWindUp(base.getCorporations().getFirst().getWindUp().withPaidUpCapital(Money.of("20000")))));
        assertThat(tax(calculate(higherPuc), OPCO).getWindUp().paidUpCapitalReturned())
                .isEqualTo(Money.of("20000"));

        var lowerLine100 = base.withCorporations(List.of(base.getCorporations()
                .getFirst()
                .withWindUp(
                        base.getCorporations().getFirst().getWindUp().withCapitalDividendElected(Money.of("1000")))));
        assertThat(tax(calculate(lowerLine100), OPCO).getWindUp().capitalDividend())
                .isEqualTo(Money.of("1000"));

        // Varying fields that unpaidCache and roomsAtZeroCache depend on must never return stale cached figures.
        var higherGain = base.withCorporations(List.of(base.getCorporations()
                .getFirst()
                .withWindUp(base.getCorporations().getFirst().getWindUp().withInvestments(Money.of("40000")))));
        assertThat(tax(calculate(higherGain), OPCO).netTax()).isNotEqualTo(first.netTax());
        assertThat(tax(calculate(higherGain), OPCO).getWindUp().capitalDividend())
                .isGreaterThan(first.getWindUp().capitalDividend());

        var higherCda = request("""
                {"id": "opco",
                 "activeBusinessIncome": 10000,
                 "opening": {"notional": {"cda": 12000, "grip": 4000, "nonEligibleRdtoh": 3000}},
                 "windUp": {"cash": 50000, "investments": 20000, "investmentsCostBase": 10000, "paidUpCapital": 1000}}
                """);
        assertThat(tax(calculate(higherCda), OPCO).getWindUp().capitalDividend())
                .isGreaterThan(first.getWindUp().capitalDividend());

        var higherGrip = request("""
                {"id": "opco",
                 "activeBusinessIncome": 10000,
                 "opening": {"notional": {"cda": 5000, "grip": 14000, "nonEligibleRdtoh": 3000}},
                 "windUp": {"cash": 50000, "investments": 20000, "investmentsCostBase": 10000, "paidUpCapital": 1000}}
                """);
        assertThat(tax(calculate(higherGrip), OPCO).getWindUp().eligibleDividend())
                .isGreaterThan(first.getWindUp().eligibleDividend());

        var higherRdtoh = request("""
                {"id": "opco",
                 "activeBusinessIncome": 10000,
                 "opening": {"notional": {"cda": 5000, "grip": 4000, "nonEligibleRdtoh": 9000}},
                 "windUp": {"cash": 50000, "investments": 20000, "investmentsCostBase": 10000, "paidUpCapital": 1000}}
                """);
        assertThat(tax(calculate(higherRdtoh), OPCO).getWindUp().dividendRefund())
                .isGreaterThan(first.getWindUp().dividendRefund());

        var priorDividend = request("""
                {"id": "opco",
                 "activeBusinessIncome": 10000,
                 "dividendsPaid": {"capital": 2000},
                 "opening": {"notional": {"cda": 5000, "grip": 4000, "nonEligibleRdtoh": 3000}},
                 "windUp": {"cash": 50000, "investments": 20000, "investmentsCostBase": 10000, "paidUpCapital": 1000}}
                """);
        assertThat(tax(calculate(priorDividend), OPCO).getWindUp().capitalDividend())
                .isLessThan(first.getWindUp().capitalDividend());
    }

    private static ElectingCorporateTaxCalculator.PayoutFound found(
            String payout, boolean capitalDividendWhole, int dollarsMore) {
        return ElectingCorporateTaxCalculator.PayoutFound.builder()
                .payout(Money.of(payout))
                .capitalDividendWhole(capitalDividendWhole)
                .dollarsMore(dollarsMore)
                .build();
    }

    private static Money partI(CorporateTax tax) {
        return tax.federal().total().plus(tax.provincial().total());
    }
}
