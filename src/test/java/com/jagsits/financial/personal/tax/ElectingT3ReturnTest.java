package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The T3's elections chosen (ElectingT3Return), on the engine alone: the elections the return shows, given back, file
 * the same return in one pure call; given, nothing is chosen; left out where the pure return needs them, refused
 * together.
 */
class ElectingT3ReturnTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final InflationIndex PRICES = InflationIndex.of(YEAR, Rate.ZERO);

    private static final int CASES = 300;

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    @Test
    void theElectionsChosenFileTheSameReturn() {
        var random = new Random(20261125L);
        int filed = 0;
        for (int i = 0; i < CASES; i++) {
            var income = drawn(random);
            GraduatedRateEstateTax chosen;
            try {
                chosen = engine.graduatedRateEstate(YEAR, income, PRICES);
            } catch (InvalidRequestException refused) {
                continue;
            }
            filed++;
            var given = asChosen(income, chosen);
            var pure = engine.graduatedRateEstate(YEAR, Elected.of(given, EstateIncome.ELECTIONS), PRICES);

            assertThat(pure.toBuilder()
                            .incomeShareOfPayouts(chosen.incomeShareOfPayouts())
                            .warnings(chosen.warnings())
                            .elections(chosen.elections())
                            .build())
                    .as("case %d: %s", i, income)
                    .isEqualTo(chosen);
            assertThat(engine.graduatedRateEstate(YEAR, given, PRICES).elections())
                    .as("case %d given back", i)
                    .isEmpty();
        }
        assertThat(filed).isGreaterThan(CASES / 2);
    }

    @Test
    void eachElectionChosenIsNamedWithItsPolicy() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(10_000))
                        .donations(Money.of(500))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(2_000)))
                        .build(),
                PRICES);

        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .containsExactly(
                        tuple(ElectingT3Return.NON_CAPITAL_LOSSES, Money.of(2_000), "MOST_THE_YEAR_CAN_USE"),
                        tuple(ElectingT3Return.DONATIONS, tax.donationsClaimed(), "LEAST_TAX"));
    }

    /**
     * $10,000 of interest all paid to Alex, $6,000 of non-capital losses, line 28 by MOST_THE_LOSSES_CAN_USE: the slip
     * is the whole payout (UP_TO_THE_INCOME), nothing to designate on it (IN_FULL), s. 104(13.1) keeps $6,000 in the
     * trust, line 29 claims the $4,000 it leaves (IN_FULL), and line 34 takes the $6,000, set by line 28's rule, as line
     * 35 at nil.
     */
    @Test
    void theSlipsAndLine28sLossesAreNamedWithTheirPolicies() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(10_000))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(6_000)))
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(10_000))
                                .build()))
                        .policy(T3Policy.DEFAULT.withAmountsDesignated(
                                T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE))
                        .build(),
                PRICES);

        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .startsWith(
                        tuple("ITA s. 104(6)(b), allocations[0]", Money.of(10_000), "UP_TO_THE_INCOME"),
                        tuple("ITA s. 104(19), (21), (22), allocations[0]", Money.ZERO, "IN_FULL"),
                        tuple(ElectingT3Return.INCOME_DESIGNATED, Money.of(6_000), "MOST_THE_LOSSES_CAN_USE"),
                        tuple(ElectingT3Return.GAINS_DESIGNATED, Money.ZERO, "MOST_THE_LOSSES_CAN_USE"),
                        tuple(ElectingT3Return.INCOME_ALLOCATIONS, Money.of(4_000), "IN_FULL"),
                        tuple(ElectingT3Return.NET_CAPITAL_LOSSES, Money.ZERO, "MOST_THE_LOSSES_CAN_USE"),
                        tuple(ElectingT3Return.NON_CAPITAL_LOSSES, Money.of(6_000), "MOST_THE_LOSSES_CAN_USE"));
    }

    @Test
    void theElectionsLeftOutAreRefusedTogether() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(10_000))
                .donations(Money.of(500))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(2_000)))
                .build();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> Elected.of(income, EstateIncome.ELECTIONS))
                .withMessage("Elections not given: T3 lines 35 and 34, T3 Schedule 11A line 11125");
    }

    /**
     * MOST_THE_LOSSES_CAN_USE never alters a given line 35 or line 34: $10,000 of gains ($5,000 taxable) all paid out,
     * $5,000 net capital losses with line 35 given as $2,000, $1,000 non-capital losses with line 34 given as $400.
     * Line 28 designates $2,000 under s. 104(13.2) and $400 under s. 104(13.1), leaving line 35 at $2,000 and line 34
     * at $400, and reporting neither loss line in {@code elections[]}.
     */
    @Test
    void mostTheLossesCanUseKeepsGivenLossDeductions() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of(10_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(5_000))))
                        .netCapitalLossDeduction(Money.of(2_000))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                        .nonCapitalLossDeduction(Money.of(400))
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(10_000))
                                .build()))
                        .policy(T3Policy.DEFAULT.withAmountsDesignated(
                                T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE))
                        .build(),
                PRICES);

        assertThat(tax.incomeDesignated()).isEqualTo(Money.of(2_400));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(2_000));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(400));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.elections())
                .extracting(ElectionMade::election)
                .doesNotContain(ElectingT3Return.NET_CAPITAL_LOSSES, ElectingT3Return.NON_CAPITAL_LOSSES);
        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount)
                .contains(
                        tuple(ElectingT3Return.GAINS_DESIGNATED, Money.of(2_000)),
                        tuple(ElectingT3Return.INCOME_DESIGNATED, Money.of(400)));
    }

    /**
     * Optimality of {@link T3Policy.DonationsClaimed#LEAST_TAX}: brute-force every whole cent across a small gift
     * range including the $200 rate threshold and foreign tax credit room, confirming the chosen claim achieves the
     * minimum total tax and is the least claim doing so.
     */
    @Test
    void leastTaxDonationClaimMatchesBruteForceEveryCent() {
        var base = EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(500))
                .foreignIncome(Money.of(400))
                .foreignTaxPaid(Money.of(60))
                .donations(Money.of(220))
                .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, base, PRICES);

        Money bestClaim = Money.ZERO;
        Money bestTax = engine.graduatedRateEstate(
                        YEAR,
                        base.toBuilder()
                                .donationsClaimed(new Claim.Given(Money.ZERO))
                                .build(),
                        PRICES)
                .totalTax();
        for (int cents = 1; cents <= 22_000; cents++) {
            Money claim = Money.of(BigDecimal.valueOf(cents, 2));
            var at = engine.graduatedRateEstate(
                    YEAR,
                    base.toBuilder().donationsClaimed(new Claim.Given(claim)).build(),
                    PRICES);
            if (at.totalTax().isLessThan(bestTax)) {
                bestTax = at.totalTax();
                bestClaim = claim;
            }
        }
        assertThat(chosen.totalTax()).isEqualTo(bestTax);
        assertThat(chosen.donationsClaimed()).isEqualTo(bestClaim);
    }

    /**
     * Optimality of {@link T3Policy.IncomePayable#UP_TO_THE_INCOME}: the chosen slips leave non-negative trust income
     * before allocations + gross-ups - payouts, and adding 1 cent to any non-s. 75(2) box that is still below its
     * payout would drive trust income negative (or exceeds the payout).
     */
    @Test
    void upToTheIncomeLeavesNoExtraCentUncut() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of("300.01"))
                .eligibleDividends(Money.of("200.03"))
                .investmentIncome(Money.of("150.07"))
                .carryingCharges(Money.of("123.45"))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of("200.01"))
                                .eligibleDividends(Money.of("100.01"))
                                .otherIncome(Money.of("100.04"))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .capitalGains(Money.of("100.00"))
                                .eligibleDividends(Money.of("100.02"))
                                .otherIncome(Money.of("50.03"))
                                .build()))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, income, PRICES);

        assertThat(chosen.netIncome()).isBetween(Money.ZERO, Money.of("0.01"));
        assertThat(chosen.incomeShareOfPayouts()).isLessThan(Rate.ONE);
        // Any remaining $0.01 cannot fit another eligible dividend cent ($0.0138) or exceed netIncome + $0.01 of other
        // income without triggering SLIPS_PAST_THE_INCOME.
        var asChosen = asChosen(income, chosen);
        Money overOther = chosen.netIncome().plus(Money.CENT);
        for (int i = 0; i < asChosen.allocations().size(); i++) {
            var a = asChosen.allocations().get(i);
            var s = java.util.Objects.requireNonNull(a.slip());
            var bumpedOther = new ArrayList<>(asChosen.allocations());
            bumpedOther.set(
                    i,
                    a.toBuilder()
                            .slip(s.toBuilder()
                                    .otherIncome(s.otherIncome().plus(overOther))
                                    .build())
                            .build());
            var refiledOther = engine.graduatedRateEstate(
                    YEAR, asChosen.toBuilder().allocations(bumpedOther).build(), PRICES);
            assertThat(refiledOther.warnings()).extracting(w -> w.code()).contains(T3Return.SLIPS_PAST_THE_INCOME);
            var bumpedDiv = new ArrayList<>(asChosen.allocations());
            bumpedDiv.set(
                    i,
                    a.toBuilder()
                            .slip(s.toBuilder()
                                    .eligibleDividends(s.eligibleDividends().plus(Money.CENT))
                                    .build())
                            .build());
            var refiledDiv = engine.graduatedRateEstate(
                    YEAR, asChosen.toBuilder().allocations(bumpedDiv).build(), PRICES);
            assertThat(refiledDiv.warnings()).extracting(w -> w.code()).contains(T3Return.SLIPS_PAST_THE_INCOME);
        }
    }

    /**
     * {@link T3Policy.ForeignTaxDeduction#CREDIT_FIRST} (the default): a GRE with $2,000 of Canadian interest, $1,000
     * of foreign income, $150 of foreign tax, and $1,500 of non-capital losses leaves $54.75 of foreign tax uncovered
     * by federal and Ontario credits while total tax is still positive ($190.50). CREDIT_FIRST deducts the uncovered
     * balance under s. 20(12), lowers total tax below NOT_ELECTED, matches brute-force every cent, and reports
     * {@code CREDIT_FIRST} in {@code elections[]}.
     */
    @Test
    void creditFirstDeductsUncoveredForeignTaxAndMatchesBruteForce() {
        var base = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(2_000))
                .foreignIncome(Money.of(1_000))
                .foreignTaxPaid(Money.of(150))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_500)))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, base, PRICES);
        var notElected = engine.graduatedRateEstate(
                YEAR,
                base.toBuilder()
                        .policy(T3Policy.DEFAULT.withForeignTaxDeduction(T3Policy.ForeignTaxDeduction.NOT_ELECTED))
                        .build(),
                PRICES);

        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isGreaterThan(Money.ZERO);
        assertThat(chosen.totalTax()).isLessThan(notElected.totalTax());
        assertThat(chosen.elections())
                .filteredOn(e -> e.election().equals(ElectingT3Return.FOREIGN_TAX_DEDUCTION))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.amount()).isEqualTo(chosen.foreignNonBusinessIncomeTaxDeducted());
                    assertThat(e.policy()).isEqualTo(T3Policy.ForeignTaxDeduction.CREDIT_FIRST.name());
                });
        Money minTax = notElected.totalTax();
        for (int cents = 1; cents <= 15_000; cents++) {
            Money d = Money.of(BigDecimal.valueOf(cents, 2));
            var at = engine.graduatedRateEstate(
                    YEAR,
                    base.toBuilder().foreignNonBusinessIncomeTaxDeducted(d).build(),
                    PRICES);
            if (at.totalTax().isLessThan(minTax)) {
                minTax = at.totalTax();
            }
        }
        assertThat(chosen.totalTax()).isEqualTo(minTax);
    }

    /**
     * Safety guard under AMT: an inter vivos trust with large capital gains (triggering AMT) and foreign income whose
     * 15% tax is only 2/3 covered by the AMT special foreign tax credit with zero Ontario tax room. Deducting the
     * uncovered 1/3 would shrink the 2/3 special credit faster than AMT falls, raising total tax, so CREDIT_FIRST
     * keeps the s. 20(12) deduction at nil.
     */
    @Test
    void creditFirstSafetyGuardKeepsNilWhenAmtDeductionWouldRaiseTax() {
        var base = EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .capitalGains(Money.of(100_000))
                .eligibleDividends(Money.of(20_000))
                .foreignIncome(Money.of(10_000))
                .foreignTaxPaid(Money.of(1_500))
                .donations(Money.of(40_000))
                .build();

        var chosen = engine.graduatedRateEstate(YEAR, base, PRICES);
        var atNil = engine.graduatedRateEstate(
                YEAR,
                base.toBuilder().foreignNonBusinessIncomeTaxDeducted(Money.ZERO).build(),
                PRICES);

        assertThat(chosen.totalTax()).isLessThanOrEqualTo(atNil.totalTax());
    }

    /**
     * When {@code foreignTaxCreditClaimed} is explicitly given (e.g. $0 or $50), {@code CREDIT_FIRST} respects the
     * remaining creditable bound {@code creditable - foreignTaxCreditClaimed} and never throws an invalid-request error.
     */
    @Test
    void creditFirstRespectsExplicitForeignTaxCreditClaimed() {
        var zero = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .foreignIncome(Money.of(1_000))
                        .foreignTaxPaid(Money.of(150))
                        .foreignTaxCreditClaimed(new Claim.Given(Money.ZERO))
                        .build(),
                PRICES);
        var partial = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .foreignIncome(Money.of(1_000))
                        .foreignTaxPaid(Money.of(150))
                        .foreignTaxCreditClaimed(new Claim.Given(Money.of(50)))
                        .build(),
                PRICES);

        // With foreignTaxCreditClaimed = $0 on $1,000 foreign income / $150 foreign tax (GRE), Ontario's s. 21(2) D is
        // the federal amount deductible, the lesser of the $150 - d left and 14% * ($1,000 - d), so its credit, C - D,
        // leaves some of what's left uncovered at every d short of $150: all of it is deducted, Ontario's credit nil.
        assertThat(zero.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of(150));
        assertThat(((OntarioEstateTaxAmounts) zero.provincial()).foreignTaxCredit())
                .isEqualTo(Money.ZERO);
        assertThat(zero.federalForeignTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(partial.federalForeignTaxCredit()).isEqualTo(Money.of(50));
        assertThat(partial.foreignNonBusinessIncomeTaxDeducted()).isLessThanOrEqualTo(Money.of(100));
    }

    /**
     * {@link T3Policy.ForeignTaxDeduction#CREDIT_FIRST} where the gift claim takes the tax to nil: the GRE's $463.79 of
     * creditable foreign tax, at nil deducted, is credited federally $458.94 on the return as filed (its own least-tax
     * gift claim), Ontario's credit nil (its tax nil), so $4.85 is left uncovered (s. 20(12)). At $4.85 deducted, the
     * return as filed, again choosing its own gift claim, credits the $458.94 the deduction leaves: nothing uncovered,
     * so $4.85 is the deduction. Each round reads that filed return but for line 11180's room, gift claim included; one
     * whose tax took the whole room's credit claimed less in gifts, so measured less uncovered and stopped at $4.70.
     */
    @Test
    void creditFirstRoundsReadTheGiftClaimAsFiled() {
        var base = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of("19109.78"))
                .eligibleDividends(Money.of("7616.96"))
                .investmentIncome(Money.of("38033.02"))
                .foreignIncome(Money.of("22147.55"))
                .foreignTaxPaid(Money.of("463.79"))
                .donations(Money.of("37070.74"))
                .build();
        var atNil = engine.graduatedRateEstate(
                YEAR,
                base.toBuilder().foreignNonBusinessIncomeTaxDeducted(Money.ZERO).build(),
                PRICES);
        var atDeduction = engine.graduatedRateEstate(
                YEAR,
                base.toBuilder()
                        .foreignNonBusinessIncomeTaxDeducted(Money.of("4.85"))
                        .build(),
                PRICES);
        // Schedule 11 at nil: $12,646.61 on taxable income less the $10,608.88 gift credit and the $1,578.79 dividend
        // tax credit leaves $458.94 for the foreign tax credit to come off; the least-tax gift claim stops there.
        assertThat(atNil.federalForeignTaxCredit()).isEqualTo(Money.of("458.94"));
        assertThat(((OntarioEstateTaxAmounts) atNil.provincial()).foreignTaxCredit())
                .isEqualTo(Money.ZERO);
        assertThat(atDeduction.federalForeignTaxCredit()).isEqualTo(Money.of("458.94"));
        assertThat(atDeduction.totalTax()).isEqualTo(Money.ZERO);
        var chosen = engine.graduatedRateEstate(YEAR, base, PRICES);
        assertThat(chosen.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of("4.85"));
        assertThat(chosen.donationsClaimed()).isEqualTo(atDeduction.donationsClaimed());
        assertThat(chosen.totalTax()).isEqualTo(Money.ZERO);
    }

    /**
     * $1,000 of interest, Alex's $1,000 payout given a slip of $800 of other income and Sam's $800 payout given none:
     * the slips given, taken as theirs, and Sam's payout pass the income ($1,600), so the one share 1,000 / 1,600 cuts
     * both to $500, the slips given warned past the income.
     */
    @Test
    void slipsGivenPastTheIncomeAreCutWithTheOnesChosenAndWarned() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(1_000))
                        .allocations(List.of(
                                EstateAllocation.builder()
                                        .name("Alex")
                                        .otherIncome(Money.of(1_000))
                                        .slip(EstateAllocation.Slip.builder()
                                                .capitalGains(Money.ZERO)
                                                .nonEligibleDividends(Money.ZERO)
                                                .eligibleDividends(Money.ZERO)
                                                .foreignIncome(Money.ZERO)
                                                .otherIncome(Money.of(800))
                                                .build())
                                        .build(),
                                EstateAllocation.builder()
                                        .name("Sam")
                                        .otherIncome(Money.of(800))
                                        .build()))
                        .build(),
                PRICES);

        assertThat(tax.slips()).extracting(EstateT3Slip::otherIncome).containsExactly(Money.of(500), Money.of(500));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.warnings()).extracting(w -> w.code()).contains(T3Return.SLIPS_PAST_THE_INCOME);
    }

    /**
     * $10,000 of interest, $500 of gifts claimed in full as given, $2,000 of non-capital losses left out: line 34 takes
     * the losses whole against the $10,000 (MOST_THE_YEAR_CAN_USE), the only election chosen.
     */
    @Test
    void theLossesAreChosenBesideAGiftClaimGiven() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(10_000))
                        .donations(Money.of(500))
                        .donationsClaimed(new Claim.Given(Money.of(500)))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(2_000)))
                        .build(),
                PRICES);

        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .containsExactly(tuple(ElectingT3Return.NON_CAPITAL_LOSSES, Money.of(2_000), "MOST_THE_YEAR_CAN_USE"));
    }

    /**
     * $4,000 of capital gains kept ($2,000 taxable), $1,000 of 2024 net capital losses with line 35 left out, $500 of
     * non-capital losses with line 34 given as $500: line 35 takes the $1,000 against the gains kept
     * (UP_TO_THE_GAINS_KEPT), line 34 stays as given. Taxable income $2,000 - $1,000 - $500 = $500.
     */
    @Test
    void lineThirtyFiveIsChosenBesideLineThirtyFourGiven() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of(4_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000))))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(500)))
                        .nonCapitalLossDeduction(Money.of(500))
                        .build(),
                PRICES);

        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .containsExactly(tuple(ElectingT3Return.NET_CAPITAL_LOSSES, Money.of(1_000), "UP_TO_THE_GAINS_KEPT"));
        assertThat(tax.netIncome()).isEqualTo(Money.of(2_000));
        assertThat(tax.taxableIncome()).isEqualTo(Money.of(500));
    }

    /**
     * $300,000 of interest, a $300 minimum tax carryover left out, the foreign tax credit given as nil: s. 120.2(1)
     * deducts the lesser of the $300 and the tax otherwise payable less the minimum amount (some $72,000 of federal tax
     * on $300,000 at the graduated rates against 20.5% of what passes the exemption, some $25,000), so the whole $300.
     */
    @Test
    void theCarryoverIsChosenBesideAForeignTaxCreditGiven() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(300_000))
                        .minimumTaxCarryover(Money.of(300))
                        .foreignTaxCreditClaimed(new Claim.Given(Money.ZERO))
                        .build(),
                PRICES);

        assertThat(tax.minimumTax().carryoverApplied()).isEqualTo(Money.of(300));
        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .containsExactly(tuple(ElectingT3Return.CARRYOVER, Money.of(300), "MOST_THE_YEAR_CAN_USE"));
    }

    /**
     * $300,000 of interest and $1,000 of foreign income kept, $150 of foreign tax on it, the $300 minimum tax carryover
     * claimed as given: 15% of the $1,000 is creditable, all $150 (s. 20(11) deducts nothing), and s. 126(1)(b)'s limit,
     * the tax otherwise payable times $1,000 / $301,000, passes $150 at any average rate past 15% (the graduated rates
     * on $301,000 are past it), so the federal credit takes the $150 whole (IN_FULL) and leaves nothing for s. 20(12)
     * to deduct (CREDIT_FIRST).
     */
    @Test
    void theForeignTaxCreditIsChosenBesideACarryoverClaimGivenAndLeavesNothingToDeduct() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(300_000))
                        .foreignIncome(Money.of(1_000))
                        .foreignTaxPaid(Money.of(150))
                        .minimumTaxCarryover(Money.of(300))
                        .minimumTaxCarryoverClaimed(new Claim.Given(Money.of(300)))
                        .build(),
                PRICES);

        assertThat(tax.federalForeignTaxCredit()).isEqualTo(Money.of(150));
        assertThat(tax.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.ZERO);
        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .containsExactlyInAnyOrder(
                        tuple(ElectingT3Return.FOREIGN_TAX_DEDUCTION, Money.ZERO, "CREDIT_FIRST"),
                        tuple(ElectingT3Return.FOREIGN_TAX_CREDIT, Money.of(150), "IN_FULL"));
    }

    /**
     * $10,000 of interest and $1,000 of foreign income, all of it paid to Alex, $150 of foreign tax: the tax goes with
     * the income designated to him (s. 104(22)), so the trust keeps no foreign income, credits none and has none to
     * deduct under s. 20(12).
     */
    @Test
    void nothingIsDeductedWhereTheForeignIncomeIsAllPaidOut() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(10_000))
                        .foreignIncome(Money.of(1_000))
                        .foreignTaxPaid(Money.of(150))
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .foreignIncome(Money.of(1_000))
                                .build()))
                        .build(),
                PRICES);

        assertThat(tax.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.ZERO);
        assertThat(tax.federalForeignTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(tax.elections())
                .extracting(ElectionMade::election, ElectionMade::amount, ElectionMade::policy)
                .contains(tuple(ElectingT3Return.FOREIGN_TAX_DEDUCTION, Money.ZERO, "CREDIT_FIRST"));
    }

    /**
     * Alex paid $1,000 of capital gains and $100 of other income, his slip giving no box 21 and $700 in box 26: of the
     * payout, box 26 can be at most its other income and the taxable part of the gains box 21 leaves, $100 + $500 =
     * $600. Refused before the rule cuts Sam's payout (on no slip) and Alex's to the income.
     */
    @Test
    void aBox26PastWhatItsPayoutCanBeIsRefusedBeforeTheSlipsAreChosen() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(1_000))
                .investmentIncome(Money.of(100))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(1_000))
                                .otherIncome(Money.of(100))
                                .slip(slip(Money.ZERO, Money.of(700)))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(5_000))
                                .build()))
                .build();

        assertThatThrownBy(() -> engine.graduatedRateEstate(YEAR, income, PRICES))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("allocations[0].slip.otherIncome"));
    }

    /** The same box 26 on a return given every election, filed by the pure return alone: refused there too. */
    @Test
    void aBox26PastWhatItsPayoutCanBeIsRefusedOnTheReturnGivenEveryElection() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(1_000))
                .investmentIncome(Money.of(100))
                .amountsDesignated(T3Return.NOT_DESIGNATED)
                .incomeAllocations(Money.of(600))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .capitalGains(Money.of(1_000))
                        .otherIncome(Money.of(100))
                        .slip(slip(Money.ZERO, Money.of(700)))
                        .build()))
                .build();

        assertThatThrownBy(() -> engine.graduatedRateEstate(YEAR, Elected.of(income, EstateIncome.ELECTIONS), PRICES))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("allocations[0].slip.otherIncome"));
    }

    /**
     * $10,000 of capital gains ($5,000 taxable) all paid to Alex on a slip designating them all in box 21, $1,000 of
     * interest paid to Sam on no slip, $2,000 of 2024 net capital losses claimed on line 35: s. 104(21)(d) bounds the
     * designations by the net taxable capital gains, $5,000 - $2,000 = $3,000 (s. 104(21.3)), past which Alex's slip
     * reports them, so the return warns of it though the rule chose Sam's slip.
     */
    @Test
    void aSlipGivenPastTheNetTaxableCapitalGainsIsWarnedBesideOnesChosen() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of(10_000))
                        .investmentIncome(Money.of(1_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(2_000))))
                        .netCapitalLossDeduction(Money.of(2_000))
                        .allocations(List.of(
                                EstateAllocation.builder()
                                        .name("Alex")
                                        .capitalGains(Money.of(10_000))
                                        .slip(slip(Money.of(10_000), Money.ZERO))
                                        .build(),
                                EstateAllocation.builder()
                                        .name("Sam")
                                        .otherIncome(Money.of(1_000))
                                        .build()))
                        .build(),
                PRICES);

        assertThat(tax.warnings()).extracting(w -> w.code()).contains(T3Return.GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS);
    }

    /**
     * $10,000 of interest all paid to Alex on no slip, line 28 given as $1,000 of income and no losses: the trust's
     * taxable income would be the $1,000, past nil, so s. 104(13.3) voids the designation, and the return says so though
     * the slips were chosen.
     */
    @Test
    void aVoidDesignationIsWarnedWhereTheSlipsAreChosen() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(10_000))
                        .amountsDesignated(EstateIncome.Designations.builder()
                                .income(Money.of(1_000))
                                .taxableCapitalGains(Money.ZERO)
                                .build())
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(10_000))
                                .build()))
                        .build(),
                PRICES);

        assertThat(tax.warnings()).extracting(w -> w.code()).contains(T3Return.DESIGNATION_INVALID);
    }

    /**
     * $10,000 of capital gains ($5,000 taxable) all paid to Alex, $2,000 of interest kept, line 28 given as $1,000 of
     * taxable capital gains, $3,000 of 2024 net capital losses and $2,000 of non-capital losses, lines 35 and 34 left
     * out: the designation keeps $1,000 of the gains paid out, the only gains the trust keeps, so line 35 takes $1,000
     * (UP_TO_THE_GAINS_KEPT) and line 34 the $2,000 of the $3,000 net income left, taxable income nil.
     */
    @Test
    void lineThirtyFiveLeftOutTakesTheGainsLineTwentyEightKeeps() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of(10_000))
                        .investmentIncome(Money.of(2_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(3_000))))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(2_000)))
                        .amountsDesignated(EstateIncome.Designations.builder()
                                .income(Money.ZERO)
                                .taxableCapitalGains(Money.of(1_000))
                                .build())
                        .allocations(List.of(EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(10_000))
                                .build()))
                        .build(),
                PRICES);

        assertThat(tax.netIncome()).isEqualTo(Money.of(3_000));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(1_000));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(2_000));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
    }

    private static EstateAllocation.Slip slip(Money capitalGains, Money otherIncome) {
        return EstateAllocation.Slip.builder()
                .capitalGains(capitalGains)
                .nonEligibleDividends(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .foreignIncome(Money.ZERO)
                .otherIncome(otherIncome)
                .build();
    }

    /** Every election the request left out, as the return filed it. */
    private static EstateIncome asChosen(EstateIncome income, GraduatedRateEstateTax tax) {
        var allocations = new ArrayList<EstateAllocation>();
        var slips = tax.slips();
        for (int i = 0; i < income.allocations().size(); i++) {
            var allocation = income.allocations().get(i);
            var payable = slips.get(i).incomePayable();
            allocations.add(
                    payable == null
                            ? allocation
                            : allocation.toBuilder()
                                    .slip(EstateAllocation.Slip.builder()
                                            .capitalGains(payable.capitalGains())
                                            .eligibleDividends(payable.eligibleDividends())
                                            .nonEligibleDividends(payable.nonEligibleDividends())
                                            .foreignIncome(payable.foreignIncome())
                                            .otherIncome(payable.otherIncome())
                                            .build())
                                    .build());
        }
        return income.toBuilder()
                .allocations(allocations)
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(made(tax, ElectingT3Return.INCOME_DESIGNATED))
                        .taxableCapitalGains(made(tax, ElectingT3Return.GAINS_DESIGNATED))
                        .build())
                .netCapitalLossDeduction(
                        income.netCapitalLossDeduction() != null
                                ? income.netCapitalLossDeduction()
                                : tax.netCapitalLossDeduction())
                .nonCapitalLossDeduction(
                        income.nonCapitalLossDeduction() != null
                                ? income.nonCapitalLossDeduction()
                                : tax.nonCapitalLossDeduction())
                .incomeAllocations(tax.incomeAllocations())
                .donationsClaimed(new Claim.Given(tax.donationsClaimed()))
                .minimumTaxCarryoverClaimed(new Claim.Given(tax.minimumTax().carryoverApplied()))
                .foreignNonBusinessIncomeTaxDeducted(tax.foreignNonBusinessIncomeTaxDeducted())
                .foreignTaxCreditClaimed(new Claim.Given(tax.federalForeignTaxCredit()))
                .build();
    }

    private static Money made(GraduatedRateEstateTax tax, String election) {
        return tax.elections().stream()
                .filter(e -> e.election().equals(election))
                .map(ElectionMade::amount)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(Money.ZERO);
    }

    private static EstateIncome drawn(Random random) {
        var allocations = new ArrayList<EstateAllocation>();
        int count = random.nextInt(3);
        for (int i = 0; i < count; i++) {
            allocations.add(EstateAllocation.builder()
                    .name(i == 0 ? "Alex" : "Sam")
                    .capitalGains(money(random, 3_000))
                    .eligibleDividends(money(random, 2_000))
                    .otherIncome(money(random, 3_000))
                    .foreignIncome(random.nextBoolean() ? money(random, 500) : Money.ZERO)
                    .build());
        }
        boolean lossGiven = random.nextInt(4) == 0;
        Money netCapitalLosses = random.nextBoolean() ? money(random, 3_000) : Money.ZERO;
        return EstateIncome.builder()
                .rates(random.nextBoolean() ? TrustRates.GRADUATED : TrustRates.TOP)
                .province(Province.ON)
                .capitalGains(money(random, 8_000))
                .eligibleDividends(money(random, 4_000))
                .investmentIncome(money(random, 6_000))
                .foreignIncome(money(random, 1_000))
                .foreignTaxPaid(money(random, 150))
                .carryingCharges(random.nextInt(5) == 0 ? money(random, 500) : Money.ZERO)
                .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), netCapitalLosses)))
                // At most the losses, as the request's validation has it.
                .netCapitalLossDeduction(lossGiven ? money(random, 500).min(netCapitalLosses) : null)
                .nonCapitalLosses(
                        Map.of(LocalDate.parse("2024-12-31"), random.nextBoolean() ? money(random, 3_000) : Money.ZERO))
                .donations(random.nextBoolean() ? money(random, 5_000) : Money.ZERO)
                .minimumTaxCarryover(random.nextInt(4) == 0 ? money(random, 800) : Money.ZERO)
                .allocations(List.copyOf(allocations))
                .policy(T3Policy.DEFAULT.withAmountsDesignated(
                        random.nextBoolean()
                                ? T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE
                                : T3Policy.AmountsDesignated.NOT_ELECTED))
                .build();
    }

    private static Money money(Random random, int most) {
        return Money.of(BigDecimal.valueOf(random.nextLong(most * 100L + 1), 2));
    }
}
