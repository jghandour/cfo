package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * A final return's line 34000 chosen past what its federal tax can use where the gifts it leaves are lost
 * (docs/model/personal-tax.md, Conventions, Gifts claimed at a death): the least claim leaving the household's tax
 * least, tested on the engine alone (docs/testing.md, A calculator, complete, (10)).
 */
class GiftsClaimedAtDeathTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();
    private final IndexedByYear<TaxTables.Federal> federalTaxTables = PersonalTaxEngineTestUtils.federalTables();
    private final ByProvince<ProvincialTax> provincialTaxes = PersonalTaxEngineTestUtils.provincialTaxes();
    private final ByProvince<ProvincialTrustTax> provincialTrustTaxes =
            PersonalTaxEngineTestUtils.provincialTrustTaxes();
    private final PensionSplitSearch pensionSplitSearch = PersonalTaxEngineTestUtils.pensionSplitSearch();
    private final PersonalTaxRules personalTaxRules = PersonalTaxEngineTestUtils.rules();
    private final PayrollDeductionCalculator payrollDeductionCalculator =
            PersonalTaxEngineTestUtils.payrollDeductionCalculator();
    private final TaxPayments taxPayments = PersonalTaxEngineTestUtils.taxPayments();

    private static PersonalTaxRequest.Taxpayer alex(String interest) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(60)
                .interestAndInvestmentIncome(Money.of(interest))
                .build();
    }

    private static PersonalTaxRequest.Taxpayer dying(String interest, String gifts) {
        return alex(interest).toBuilder()
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .ownGifts(Money.of(gifts))
                .build();
    }

    private static PersonalTaxRequest yearBefore(PersonalTaxRequest.Taxpayer... people) {
        var preceding = new ArrayList<PersonalTaxRequest.Taxpayer>(people.length);
        for (var p : people) {
            preceding.add(p.toBuilder().age(p.getAge() - 1).build());
        }
        return PersonalTaxRequest.builder()
                .year(Year.of(2025))
                .people(preceding)
                .build();
    }

    private static Money claimed(PersonalTaxResponse response, PersonId id) {
        return Objects.requireNonNull(response.people().get(id))
                .tax()
                .findAllowableDonations()
                .orElse(Money.ZERO);
    }

    private static Money payable(PersonalTaxResponse response) {
        return response.people().values().stream()
                .map(p -> p.tax().everyReturnsTax())
                .collect(Money.summing());
    }

    private static PersonalTaxRequest withClaim(PersonalTaxRequest request, Money claim) {
        return request.toBuilder()
                .people(request.getPeople().stream()
                        .map(p -> p.getId().equals(ALEX) ? p.withGiftsClaimed(claim) : p)
                        .toList())
                .build();
    }

    /**
     * Alone, the year before with no tax to take the gifts back: the claim is the least whose credits leave the
     * provincial tax least too, the gifts it leaves lost. A cent less leaves more tax; the whole gift no less.
     */
    @Test
    void lostGiftsTakeTheProvincialTaxAtTheLeastClaim() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "60000")))
                .precedingYears(List.of(yearBefore(alex("16000"))))
                .build();
        var chosen = calculate(request);
        Money claim = claimed(chosen, ALEX);
        var withoutTheYearBefore =
                calculate(request.toBuilder().precedingYears(List.of()).build());

        assertThat(claim).isGreaterThan(claimed(withoutTheYearBefore, ALEX));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(payable(calculate(withClaim(request, claim.minus(Money.CENT)))))
                .isGreaterThan(payable(chosen));
        assertThat(payable(calculate(withClaim(request, Money.of("60000"))))).isEqualTo(payable(chosen));
    }

    /**
     * From the surtax (Taxation Act, 2007 s. 48) through the tax reduction (s. 8(3)): $400,000 of interest, the federal
     * tax used up near a $338,000 claim, where the Ontario tax after credits is about $6,190, past the first surtax
     * threshold ($5,818), each dollar then cutting 11.16% × 1.2, later 11.16%, and below $600 twice that. By hand
     * (2026): Ontario tax on $400,000 is $44,563.99; less the basic personal amount's credit ($12,989 × 5.05% =
     * $655.94) and the gifts' ($200 × 5.05% + 11.16% of the rest) it is nil once it is $300 or less (the reduction
     * being 2 × $300 less it), which is first at a claim of $390,862.59 (credit $43,608.05, leaving $300.00): a cent
     * less leaves $300.01, and $0.02 of tax.
     */
    @Test
    void theLeastClaimIsFoundPastTheSurtax() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("400000", "400000")))
                .precedingYears(List.of(yearBefore(alex("16000"))))
                .build();
        var chosen = calculate(request);

        assertThat(claimed(chosen, ALEX)).isEqualTo(Money.of("390862.59"));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(chosen.warnings()).isEmpty();
    }

    /**
     * A separate return of rights or things (s. 70(2)) beside the final return: each claim the least leaving the
     * household's tax least, the gifts left lost. A cent less on either leaves more tax; a dollar more on either no
     * less.
     */
    @Test
    void theSeparateReturnsClaimRisesToo() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("70000", "60000").toBuilder()
                        .employmentIncomeOwedAtDeath(Money.of("40000"))
                        .build()))
                .precedingYears(List.of(yearBefore(alex("16000"))))
                .build();
        var optimized = calculator.optimized(normalizer.normalize(request));
        var written = optimized.request().request();
        var chosen = optimized.result();
        var separate = written.getPeople().getFirst().getRightsOrThingsReturn();
        assertThat(separate.isElected()).isTrue();
        Money finalClaim = written.getPeople().getFirst().findGiftsClaimed().orElseThrow();
        Money separateClaim = separate.findClaims()
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                .orElseThrow();

        for (var change : new Money[] {Money.CENT.negate(), Money.DOLLAR}) {
            var finalChanged = calculator.calculate(withClaims(written, finalClaim.plus(change), separateClaim));
            var separateChanged = calculator.calculate(withClaims(written, finalClaim, separateClaim.plus(change)));
            if (change.isNegative()) {
                assertThat(payable(finalChanged)).isGreaterThan(payable(chosen));
                assertThat(payable(separateChanged)).isGreaterThan(payable(chosen));
            } else {
                assertThat(payable(finalChanged)).isGreaterThanOrEqualTo(payable(chosen));
                assertThat(payable(separateChanged)).isGreaterThanOrEqualTo(payable(chosen));
            }
        }
    }

    private static PersonalTaxRequest withClaims(PersonalTaxRequest written, Money finalClaim, Money separateClaim) {
        var p = written.getPeople().getFirst();
        var separate = p.getRightsOrThingsReturn();
        var claims = separate.getClaims();
        return written.toBuilder()
                .people(List.of(p.toBuilder()
                        .giftsClaimed(finalClaim)
                        .rightsOrThingsReturn(separate.toBuilder()
                                .claims(claims.toBuilder()
                                        .giftsClaimed(separateClaim)
                                        .build())
                                .build())
                        .build()))
                .build();
    }

    /**
     * With no year before in the request, nothing says what it would take back (s. 118.1(1) "total charitable gifts"
     * (c)(i)(B)): the claim stays at what the federal tax can use, the federal tax nil and the provincial left.
     */
    @Test
    void withoutTheYearBeforeTheClaimStopsAtTheFederalTax() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "60000")))
                .build());
        var tax = response.people().get(ALEX).tax();

        assertThat(tax.netFederalTax()).isEqualTo(Money.ZERO);
        assertThat(tax.provincial().tax()).isGreaterThan(Money.ZERO);
        assertThat(claimed(response, ALEX)).isEqualTo(Money.of("35595.61"));
    }

    /**
     * A survivor carries the household's gifts forward (s. 118.1(1) "total charitable gifts" (c)(i)(A)): where a raise
     * would take the pool's older gifts before Alex's own (s. 118.1(2.1)), there is none, the pool left as the claim to
     * the federal tax leaves it.
     */
    @Test
    void aSurvivorsPoolIsNotTaken() {
        var sam = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(58)
                .interestAndInvestmentIncome(Money.of("10000"))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donationsCarriedForward(Map.of(Year.of(2024), Money.of("50000")))
                .people(List.of(dying("80000", "800"), sam))
                .precedingYears(List.of(yearBefore(alex("16000"), sam)))
                .build();
        var chosen = calculate(request);
        var federalOnly =
                calculate(request.toBuilder().precedingYears(List.of()).build());

        assertThat(claimed(chosen, ALEX)).isEqualTo(claimed(federalOnly, ALEX));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isGreaterThan(Money.ZERO);
        assertThat(Money.sum(chosen.carriedForward().donations().values()))
                .isEqualTo(Money.sum(federalOnly.carriedForward().donations().values()));
    }

    /**
     * One who died in a year before (in the request's preceding years, so no return of theirs is left to file) survives
     * no one: the household's earlier gifts Alex's final return leaves are lost, and the raise reaches them. By hand,
     * as for any $80,000 final return (2026): Ontario tax $5,110.47 (5.05% of $53,891 and 9.15% of the $26,109 past
     * it), less the basic personal amount's credit ($655.94) and the gifts' ($10.10 on $200, 11.16% past it), is nil
     * once it is $300 or less, first at $37,336.43 (credit $4,154.53; a cent less leaves $300.01), within the $50,800
     * Alex may claim.
     */
    @Test
    void oneWhoDiedBeforeIsNoSurvivor() {
        var sam = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(58)
                .build();
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donationsCarriedForward(Map.of(Year.of(2024), Money.of("50000")))
                .people(List.of(dying("80000", "800"), sam))
                .precedingYears(List.of(yearBefore(
                        alex("16000"),
                        sam.toBuilder()
                                .dateOfDeath(LocalDate.parse("2025-03-31"))
                                .build())))
                .build();
        var chosen = calculate(request);

        assertThat(claimed(chosen, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * The household's gifts of the year five before expire at the year's end (s. 118.1(1) "total charitable gifts": the
     * year or the five preceding), so a survivor can't claim what Alex's final return leaves of them: they're lost, and
     * the raise reaches them, s. 118.1(2.1) drawing them first. By hand, as in {@link #oneWhoDiedBeforeIsNoSurvivor}:
     * $37,336.43, within the $50,800 Alex may claim; Sam, with $10,000 of interest, has no tax to take them.
     */
    @Test
    void theHouseholdsExpiringGiftsAreLostWithASurvivor() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donationsCarriedForward(Map.of(Year.of(2021), Money.of("50000")))
                .people(List.of(dying("80000", "800"), sam()))
                .precedingYears(List.of(yearBefore(alex("16000"), sam())))
                .build();
        var chosen = calculate(request);

        assertThat(claimed(chosen, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * Sam's own gifts of 2021 expire too, so the year's expired gifts count as lost past what Alex's return has of
     * them: the raise's first try, $70,000 (the claim to the federal tax and every gift counted lost, Sam's expiring
     * ones among them), passes the $50,000 Alex has (the household's $20,000 and Alex's own $30,000) and is refused at
     * it, so it is lowered to it rather than given up. By hand, as in {@link #oneWhoDiedBeforeIsNoSurvivor}:
     * $37,336.43.
     */
    @Test
    void aRaiseRefusedPastTheGiftsIsLoweredToThem() {
        var sam = sam().toBuilder()
                .ownGiftsCarriedForward(Map.of(Year.of(2021), Money.of("30000")))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donationsCarriedForward(Map.of(Year.of(2021), Money.of("20000")))
                .people(List.of(dying("80000", "30000"), sam))
                .precedingYears(List.of(yearBefore(alex("16000"), sam())))
                .build();
        var chosen = calculate(request);

        assertThat(claimed(chosen, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * Alone, the year before's claim rises past its federal tax: 2025 claimed $30,000 of 2023's $35,000 as filed, and
     * the $16,000 final return has no tax to take the gifts. A rise takes the $5,000 of 2023's left first (s.
     * 118.1(2.1)), so it carries some of Alex's 2026 gifts back (s. 152(6)(c)) only past $35,000. By hand (2025):
     * Ontario tax on $80,000 is $5,151.67 (5.05% of $52,886 and 9.15% of the $27,114 past it); less the basic personal
     * amount's credit ($12,747 × 5.05% = $643.72) and the gifts' ($10.10 on $200, 11.16% past it) it is nil once it is
     * $294 or less (the reduction being 2 × $294 less it), first at $37,868.87 (credit $4,213.95, leaving $294.00; a
     * cent less leaves $294.01): past $35,000, within the $45,000 the year before may claim.
     */
    @Test
    void theYearBeforesRisePassesTheEarlierGifts() {
        var chosen = calculate(yearBeforeWithEarlierGifts("35000", "5000", "10000"));
        var reassessed = chosen.precedingYears().getFirst().people().get(ALEX);

        assertThat(reassessed.giftsClaimedAfter()).isEqualTo(Money.of("37868.87"));
    }

    /**
     * Gifts of six years before the death (2020 in 2026) are within the year before's five (2025, s. 118.1(1)) and no
     * later return's, and s. 118.1(2.1) draws them first. 2025 ($80,000, federal tax already nil at $36,800) leaves
     * $700 of 2020's $37,500 unclaimed, and Alex has $1,000 of 2026 own gifts: without counting 2020's $700 as lost,
     * the raise stops at $37,800.00, short of the $37,868.87 that leaves Ontario tax nil (worked by hand above).
     */
    @Test
    void theYearBeforesRiseCountsGiftsExpiredAtTheEndOfTheYearBefore() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("16000", "1000")))
                .precedingYears(List.of(yearBefore(alex("80000").toBuilder()
                                .giftsClaimed(Money.of("36800"))
                                .ownGiftsCarriedForward(Map.of(Year.of(2020), Money.of("37500")))
                                .build())
                        .toBuilder()
                        .build()))
                .build();
        var chosen = calculate(request);
        var reassessed = chosen.precedingYears().getFirst().people().get(ALEX);

        assertThat(reassessed.giftsClaimedAfter()).isEqualTo(Money.of("37868.87"));
    }

    /**
     * The same with a household gift of six years before the death beside a survivor: 2020's $700 left by 2025 already
     * expired at the end of 2025, so the survivor can never claim it, and counting it lets the raise reach $37,868.87
     * without drawing on any carried-forward household pool.
     */
    @Test
    void theYearBeforesRiseCountsHouseholdGiftsExpiredAtTheEndOfTheYearBeforeBesideASurvivor() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(dying("16000", "1000"), sam()))
                .precedingYears(List.of(
                        yearBefore(
                                        alex("80000").toBuilder()
                                                .giftsClaimed(Money.of("36800"))
                                                .build(),
                                        sam())
                                .toBuilder()
                                .donationsCarriedForward(Map.of(Year.of(2020), Money.of("37500")))
                                .build()))
                .build();
        var chosen = calculate(request);
        var reassessed = chosen.precedingYears().getFirst().people().get(ALEX);

        assertThat(reassessed.giftsClaimedAfter()).isEqualTo(Money.of("37868.87"));
    }

    /**
     * Where the earlier gifts no return claims reach past the least claim leaving the tax least, the year before's rise
     * must pass them to carry anything back: with $30,000 of 2023's $60,000 left, the least is $37,868.87 (above), but
     * a rise to it is of 2023's gifts alone (s. 118.1(2.1)), no carry-back (s. 152(6)(c)). The household's earlier
     * gifts are lost (no one survives), so the claim is the least that carries back a cent of Alex's 2026 gifts,
     * $60,000.01: past $37,868.87 the Ontario tax is nil, and past the federal need (about $36,700) so is the federal.
     */
    @Test
    void theYearBeforesRiseCarriesACentBackPastTheEarlierGifts() {
        var chosen = calculate(yearBeforeWithEarlierGifts("60000", "30000", "800"));
        var reassessed = chosen.precedingYears().getFirst().people().get(ALEX);

        assertThat(reassessed.giftsClaimedAfter()).isEqualTo(Money.of("60000.01"));
    }

    /**
     * A year before's claim given within its earlier gifts ($30,000 as assessed, $30,000 of 2023's left) carries none
     * of the year of death's back (s. 118.1(2.1)): refused, as a s. 152(4) request rather than a carry-back.
     */
    @Test
    void aRiseOfEarlierGiftsAloneIsRefused() {
        var request = yearBeforeWithEarlierGifts("60000", "30000", "800");
        var given = request.toBuilder()
                .people(List.of(request.getPeople().getFirst().withGiftsClaimedInYearBefore(Money.of("40000"))))
                .build();

        assertThatThrownBy(() -> calculate(given))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("giftsClaimedInYearBefore")
                .hasMessageContaining("s. 118.1(2.1) gives a rise within them only earlier gifts");
    }

    /**
     * Alex alone dying in 2026 with a $16,000 final return; 2025 at $80,000 claimed $30,000 of 2023's {@code
     * inThe2023} as filed, the rest carried into 2026; Alex's own 2026 gifts {@code own}.
     */
    private static PersonalTaxRequest yearBeforeWithEarlierGifts(String inThe2023, String left, String own) {
        return PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donationsCarriedForward(Map.of(Year.of(2023), Money.of(left)))
                .people(List.of(dying("16000", own)))
                .precedingYears(List.of(
                        yearBefore(alex("80000").toBuilder()
                                        .giftsClaimed(Money.of("30000"))
                                        .build())
                                .toBuilder()
                                .donationsCarriedForward(Map.of(Year.of(2023), Money.of(inThe2023)))
                                .build()))
                .build();
    }

    /**
     * Alex's own gifts (made when Sam wasn't Alex's spouse) were never Sam's to claim (s. 118.1(1) "total charitable
     * gifts" (c)(i)(A)), so what Alex's final return leaves of them is lost though Sam survives, and with no older pool
     * the raise draws nothing of Sam's. By hand, as in {@link #oneWhoDiedBeforeIsNoSurvivor}: $37,336.43.
     */
    @Test
    void theDeceasedsOwnGiftsAreLostBesideASurvivor() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(dying("80000", "60000"), sam()))
                .precedingYears(List.of(yearBefore(alex("16000"), sam())))
                .build();
        var chosen = calculate(request);

        assertThat(claimed(chosen, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(claimed(chosen, SAM)).isEqualTo(Money.ZERO);
    }

    /**
     * Both die in the year: no one survives to claim the pool, so each final return's raise takes of it, Alex's first,
     * Sam's from what Alex's leaves. By hand, each an $80,000 final return as in {@link #oneWhoDiedBeforeIsNoSurvivor}:
     * $37,336.43 each, $74,672.86 together, within the pool's $100,000.
     */
    @Test
    void twoDeathsShareThePool() {
        var samDying = alex("80000").toBuilder()
                .id(SAM)
                .dateOfDeath(LocalDate.parse("2026-09-30"))
                .build();
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donations(Money.of("100000"))
                .people(List.of(dying("80000", "0"), samDying))
                .precedingYears(List.of(yearBefore(
                        alex("16000"), alex("16000").toBuilder().id(SAM).build())))
                .build();
        var chosen = calculate(request);

        assertThat(claimed(chosen, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(claimed(chosen, SAM)).isEqualTo(Money.of("37336.43"));
        assertThat(chosen.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(chosen.people().get(SAM).tax().provincial().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * A final return's raise that meets a refusal on {@code giftsClaimedInYearBefore} other than {@code mayTake}'s
     * (whose figure doesn't move with the final return's claim) gives up at once after one filing instead of retrying
     * through all four rounds, leaving the claim chosen to the federal tax.
     */
    @Test
    void aNonMayTakeRefusalOnTheYearBeforeStopsAtOnce() {
        var normalized = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "60000").toBuilder()
                        .giftsClaimedInYearBefore(Money.of("1000"))
                        .build()))
                .precedingYears(List.of(yearBefore(alex("16000"))))
                .build());
        var pureEngine =
                new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments);
        var electingEngine = new ElectingPersonalTaxEngine(pureEngine, pensionSplitSearch);
        var refusedTries = new AtomicInteger();
        var yearBeforeField = RefusedField.person(0, RefusedField.TaxpayerField.GIFTS_CLAIMED_IN_YEAR_BEFORE);
        var withoutRaise = calculator.calculate(normalized.toBuilder()
                .policy(PersonalTaxPolicy.builder()
                        .giftsClaimed(PersonalTaxPolicy.GiftsClaimed.UP_TO_THE_FEDERAL_TAX)
                        .build())
                .build());
        var baseClaim = claimed(withoutRaise, ALEX);
        var refusingPure =
                new DefaultPersonalTaxCalculator(
                        pureEngine, personalTaxRules, payrollDeductionCalculator, taxPayments, "test") {
                    @Override
                    Calculated chosenWithoutMarginalRates(
                            PersonalTaxRequest request,
                            PersonalTaxEngine electing,
                            @Nullable PersonalTaxRequest withoutChildCare,
                            PrecedingYears.@Nullable Session preceding) {
                        var givenClaim = request.getPeople().getFirst().findGiftsClaimed();
                        if (givenClaim.isPresent() && givenClaim.get().isGreaterThan(baseClaim)) {
                            refusedTries.incrementAndGet();
                            throw new RefusedRequest(List.of(Refusal.past(
                                    yearBeforeField,
                                    Money.of("900"),
                                    "must claim no more than the $900 of gifts the year before may claim")));
                        }
                        return super.chosenWithoutMarginalRates(request, electing, withoutChildCare, preceding);
                    }
                };
        var electing = new ElectingPersonalTaxCalculator(refusingPure, electingEngine, personalTaxRules);
        var chosen = electing.calculate(normalized);

        assertThat(refusedTries.get()).isEqualTo(1);
        assertThat(claimed(chosen, ALEX)).isEqualTo(baseClaim);
    }

    /**
     * A final return with estate gifts (s. 118.1(1) (c)(i)(C)) and no preceding year: left alone, the raise stops at
     * the federal tax ($35,595.61 on $80,000 of interest: $28 + 29% × $35,395.61 = $10,292.73, leaving $4,404.39 of
     * $40,000 for the estate's T3s). Told the T3 claims none, all $4,404.39 is lost, so the claim rises to $37,336.43
     * (worked by hand in {@link #oneWhoDiedBeforeIsNoSurvivor}: Ontario tax nil, $2,663.57 carried forward), and {@code
     * UP_TO_THE_FEDERAL_TAX} still stops at the federal tax.
     */
    @Test
    void lostEstateGiftsRaiseTheFinalReturnWithoutAPrecedingYear() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .estateGifts(Money.of("40000"))
                        .build()))
                .build());
        var withoutT3Known = calculator.optimized(request).result();
        var withNoneOnT3 = calculator.optimized(request, Map.of(ALEX, Money.ZERO));
        var withPolicyCap = calculator.optimized(
                request.toBuilder()
                        .policy(PersonalTaxPolicy.builder()
                                .giftsClaimed(PersonalTaxPolicy.GiftsClaimed.UP_TO_THE_FEDERAL_TAX)
                                .build())
                        .build(),
                Map.of(ALEX, Money.ZERO));

        assertThat(claimed(withoutT3Known, ALEX)).isEqualTo(Money.of("35595.61"));
        assertThat(claimed(withNoneOnT3.result(), ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(withNoneOnT3.result().people().get(ALEX).tax().provincial().tax())
                .isEqualTo(Money.ZERO);
        assertThat(withNoneOnT3.result().carriedForward().estateGifts().get(ALEX))
                .isEqualTo(Money.of("2663.57"));
        // The written complete request reproduces the raised filing on the pure path.
        assertThat(calculator
                        .calculate(withNoneOnT3.request())
                        .people()
                        .get(ALEX)
                        .tax())
                .isEqualTo(withNoneOnT3.result().people().get(ALEX).tax());
        assertThat(claimed(withPolicyCap.result(), ALEX)).isEqualTo(Money.of("35595.61"));
    }

    /**
     * Where the estate's T3 claims part of the left estate gifts ($3,404.39 of $4,404.39 left), only the remaining
     * $1,000.00 is lost: the final return raises to at most $36,595.61, and the least cent giving the same Ontario
     * donation credit ($10.10 + 11.16% × $36,395.57 = $4,071.85) is $36,595.57, leaving $3,404.43 (at least the T3's
     * $3,404.39) in {@code carriedForward.estateGifts}. Where the T3 claims all $4,404.39, nothing is lost and the
     * final return stays at the federal tax.
     */
    @Test
    void partialT3ClaimCapsTheEstateGiftRaiseAndKeepsTheT3sShare() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .estateGifts(Money.of("40000"))
                        .build()))
                .build());
        var partial = calculator.optimizedAndGiven(request, Map.of(ALEX, Money.of("3404.39")));
        var full = calculator.optimized(request, Map.of(ALEX, Money.of("4404.39")));

        assertThat(claimed(partial.optimized().result(), ALEX)).isEqualTo(Money.of("36595.57"));
        assertThat(claimed(partial.given(), ALEX)).isEqualTo(Money.of("36595.57"));
        assertThat(partial.optimized().result().carriedForward().estateGifts().get(ALEX))
                .isEqualTo(Money.of("3404.43"));
        assertThat(partial.given().carriedForward().estateGifts().get(ALEX)).isEqualTo(Money.of("3404.43"));
        assertThat(claimed(full.result(), ALEX)).isEqualTo(Money.of("35595.61"));
    }

    /**
     * Beside a surviving spouse: with no unclaimed pooled gifts ahead of the estate gifts, lost estate gifts raise the
     * final return to $37,336.43; with unclaimed pooled gifts left over (which are consumed before estate gifts and
     * carry forward to the survivor), no raise can reach the estate gifts without drawing the survivor's pool, so the
     * claim stays at the federal tax.
     */
    @Test
    void lostEstateGiftsBesideASurvivorRespectTheSurvivorsPool() {
        var noPool = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(
                        dying("80000", "0").toBuilder()
                                .estateGifts(Money.of("40000"))
                                .build(),
                        sam()))
                .build());
        var withPool = noPool.toBuilder().donations(Money.of("40000")).build();

        var raisedNoPool =
                calculator.optimized(noPool, Map.of(ALEX, Money.ZERO)).result();
        var raisedWithPool =
                calculator.optimized(withPool, Map.of(ALEX, Money.ZERO)).result();

        assertThat(claimed(raisedNoPool, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(raisedNoPool.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(claimed(raisedWithPool, ALEX)).isEqualTo(Money.of("35595.61"));
        assertThat(raisedWithPool.carriedForward().donations().get(Year.of(2026)))
                .isEqualTo(Money.of("4404.39"));
    }

    /**
     * With a separate return of rights or things (s. 70(2)), the final return and the separate return share the lost
     * estate gifts in order without crossing the T3's reserved share: here $80,000 of interest on the final return,
     * $80,000 of owed employment on the separate return (leaving Ontario tax positive after its federal claim), and
     * $90,000 of estate gifts; reserving all but $2,500 of what federal claims leave lets the final return take what
     * brings its Ontario tax to nil ($1,740.82) and the separate return take up to the remaining $759.18, leaving at
     * least the T3's reserved share in carriedForward.
     */
    @Test
    void lostEstateGiftsRaiseFinalAndSeparateReturnWithoutCrossingTheT3sShare() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .employmentIncomeOwedAtDeath(Money.of("80000"))
                        .estateGifts(Money.of("90000"))
                        .build()))
                .build());
        var base = calculator.optimized(request).result();
        Money baseLeft = base.carriedForward().estateGifts().get(ALEX);
        Money reserved = baseLeft.minus(Money.of("2500"));
        var raised = calculator.optimized(request, Map.of(ALEX, reserved)).result();

        assertThat(raised.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(raised.people().get(ALEX).tax().findRightsOrThingsDonations().orElse(Money.ZERO))
                .isGreaterThan(base.people()
                        .get(ALEX)
                        .tax()
                        .findRightsOrThingsDonations()
                        .orElse(Money.ZERO));
        assertThat(raised.carriedForward().estateGifts().get(ALEX))
                .isGreaterThanOrEqualTo(reserved)
                .isLessThan(reserved.plus(Money.of("0.10")));
    }

    /**
     * With a preceding year and {@code giftsClaimedInYearBefore} already held (as the projection's carry-back holds
     * it), lost estate gifts raise the final return's claim without moving the year before's held claim.
     */
    @Test
    void lostEstateGiftsWithHeldYearBeforeRaiseOnlyTheFinalReturn() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .estateGifts(Money.of("40000"))
                        .giftsClaimedInYearBefore(Money.ZERO)
                        .build()))
                .precedingYears(List.of(yearBefore(alex("16000"))))
                .build());
        var raised = calculator.optimized(request, Map.of(ALEX, Money.ZERO)).result();

        assertThat(claimed(raised, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(raised.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        assertThat(raised.precedingYears()).isEmpty();
    }

    /**
     * A separate return's gifts claim left out beside its lines given, where the year before's claim given takes every
     * gift, the final return's claim given cut by it ({@link YearBeforeGifts}): the year as its gifts carried back
     * leave it has none for the separate return, whose claim is still the calculator's to fill (Conventions, s.
     * 118.93's one total, (iii)) and is written back, nil, so the request returned files the year as given too,
     * before its gifts go back. Note that {@code claimed == 0} on the final return restates the engine's cut of the
     * given claim when the year before takes every gift.
     */
    @Test
    void theSeparateReturnsClaimLeftOutIsWrittenWhereTheYearBeforeTakesEveryGift() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .estateGifts(Money.of("40000"))
                        .giftsClaimed(Money.of("5000"))
                        .giftsClaimedInYearBefore(Money.of("40000"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.ZERO)
                                        .build())
                                .build())
                        .build()))
                .precedingYears(List.of(yearBefore(alex("80000"))))
                .build());
        var optimized = calculator.optimized(request);
        var written = optimized.request().request().getPeople().getFirst();

        assertThat(written.getRightsOrThingsReturn().getClaims().findGiftsClaimed())
                .contains(Money.ZERO);
        assertThat(claimed(optimized.result(), ALEX)).isEqualTo(Money.ZERO);
        assertThat(optimized
                        .result()
                        .precedingYears()
                        .getFirst()
                        .people()
                        .get(ALEX)
                        .giftsClaimedAfter())
                .isEqualTo(Money.of("40000.00"));
        assertThat(OptimizedRoundTripTest.filed(calculator.calculate(optimized.request())))
                .isEqualTo(OptimizedRoundTripTest.filed(optimized.result()));
    }

    /**
     * ITA s. 118.1(1) "total gifts" (a)(ii) vs (iii): when the preceding year leaves {@code giftsClaimed} out with
     * {@code diesNextYear = false}, its "as last assessed" claim is capped at the living 75% of net income (not 100%),
     * while the reassessment for gifts carried back from the year of death may raise line 34000 up to 100% of net
     * income.
     */
    @Test
    void precedingYearWithOmittedGiftsClaimUsesLivingSeventyFivePercentLimitAsAssessed() {
        // 2025 (living): $20,000 income and $18,000 of own gifts, giftsClaimed omitted -> living 75% cap = $15,000.
        // 2026 (death): $10,000 income and $5,000 of estate gifts carried back -> 2025 reassessed up to 100% ($20,000).
        var yearBeforeLiving = PersonalTaxRequest.builder()
                .year(Year.of(2025))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(60)
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .ownGifts(Money.of("18000"))
                        .build()))
                .build();
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("10000", "0").toBuilder()
                        .estateGifts(Money.of("5000"))
                        .giftsClaimedInYearBefore(Money.of("20000"))
                        .build()))
                .precedingYears(List.of(yearBeforeLiving))
                .build());
        var response = calculator.calculate(request);
        var reassessed2025 = response.precedingYears().getFirst().people().get(ALEX);

        assertThat(reassessed2025.giftsClaimedBefore()).isLessThanOrEqualTo(Money.of("15000"));
        assertThat(reassessed2025.giftsClaimedAfter()).isEqualTo(Money.of("20000"));
    }

    /**
     * With a preceding year and {@code giftsClaimedInYearBefore} left out, lost estate gifts raise both the final
     * return and the year before past the federal tax: $80,000 in 2026 and $80,000 in 2025 with $100,000 of estate
     * gifts and nil on the T3 leaves both returns with Ontario tax nil ($37,336.43 on 2026, and 2025 raised past its
     * federal-tax claim).
     */
    @Test
    void lostEstateGiftsWithOmittedYearBeforeRaiseFinalAndYearBefore() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .estateGifts(Money.of("100000"))
                        .build()))
                .precedingYears(List.of(yearBefore(alex("80000"))))
                .build());
        var base = calculator.optimized(request).result();
        var raised = calculator.optimized(request, Map.of(ALEX, Money.ZERO)).result();

        assertThat(claimed(raised, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(raised.people().get(ALEX).tax().provincial().tax()).isEqualTo(Money.ZERO);
        Money yearBeforeBase =
                base.precedingYears().getFirst().people().get(ALEX).giftsClaimedAfter();
        Money yearBeforeRaised =
                raised.precedingYears().getFirst().people().get(ALEX).giftsClaimedAfter();
        assertThat(yearBeforeRaised).isGreaterThan(yearBeforeBase);
        assertThat(raised.precedingYears().getFirst().people().get(ALEX).taxChange())
                .isLessThan(base.precedingYears().getFirst().people().get(ALEX).taxChange());
    }

    /**
     * When both spouses die in the year without a preceding year, each in {@code estateGiftsClaimedByEstate} raises
     * their own estate gifts independently, while one omitted from the map keeps their estate gifts for their T3.
     */
    @Test
    void twoDeathsWithoutAPrecedingYearRaiseOnlyThoseInTheMap() {
        var samDying = alex("80000").toBuilder()
                .id(SAM)
                .dateOfDeath(LocalDate.parse("2026-09-30"))
                .estateGifts(Money.of("40000"))
                .build();
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(
                        dying("80000", "0").toBuilder()
                                .estateGifts(Money.of("40000"))
                                .build(),
                        samDying))
                .build());
        var onlyAlex = calculator.optimized(request, Map.of(ALEX, Money.ZERO)).result();
        var both = calculator
                .optimized(request, Map.of(ALEX, Money.ZERO, SAM, Money.ZERO))
                .result();

        assertThat(claimed(onlyAlex, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(claimed(onlyAlex, SAM)).isEqualTo(Money.of("35595.61"));
        assertThat(claimed(both, ALEX)).isEqualTo(Money.of("37336.43"));
        assertThat(claimed(both, SAM)).isEqualTo(Money.of("37336.43"));
    }

    /**
     * Without a preceding year, five-years-back gifts sitting in {@code carriedForward.donationsExpired} could still
     * be claimed on the omitted year before (within its five-year window), so they block the estate-gift raise just
     * like unclaimed own or pooled gifts.
     */
    @Test
    void expiringGiftsBlockEstateGiftRaiseWithoutAPrecedingYear() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("80000", "0").toBuilder()
                        .ownGiftsCarriedForward(Map.of(Year.of(2021), Money.of("40000")))
                        .estateGifts(Money.of("40000"))
                        .build()))
                .build());
        var raised = calculator.optimized(request, Map.of(ALEX, Money.ZERO)).result();

        assertThat(claimed(raised, ALEX)).isEqualTo(Money.of("35595.61"));
        assertThat(raised.carriedForward().donationsExpired()).isEqualTo(Money.of("4404.39"));
    }

    /**
     * Beside a survivor with a death-year pooled gift made by the survivor ({@code giftsMadeByThem = 0}): the final
     * return cannot reach the estate gifts past the survivor's pool, while the year before (which cannot carry back
     * the survivor's death-year gift) still raises on the lost estate gifts.
     */
    @Test
    void survivorsDeathYearPoolBlocksFinalReturnWhileYearBeforeStillRaisesEstateGifts() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .donations(Money.of("40000"))
                .people(List.of(
                        dying("80000", "0").toBuilder()
                                .estateGifts(Money.of("60000"))
                                .build(),
                        sam()))
                .precedingYears(List.of(yearBefore(alex("80000"), sam())))
                .build());
        var base = calculator.optimized(request).result();
        var raised = calculator.optimized(request, Map.of(ALEX, Money.ZERO)).result();

        assertThat(claimed(raised, ALEX)).isEqualTo(claimed(base, ALEX));
        Money yearBeforeBase =
                base.precedingYears().getFirst().people().get(ALEX).giftsClaimedAfter();
        Money yearBeforeRaised =
                raised.precedingYears().getFirst().people().get(ALEX).giftsClaimedAfter();
        assertThat(yearBeforeRaised).isGreaterThan(yearBeforeBase);
    }

    /**
     * Validation on {@code estateGiftsClaimedByEstate}: rejects negative amounts and anyone not dying in the year
     * (unknown id or living spouse), and safely clamps an amount past {@code carriedForward.estateGifts} to no raise.
     */
    @Test
    void estateGiftsClaimedByEstateValidatesKeysAndAmounts() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(
                        dying("80000", "0").toBuilder()
                                .estateGifts(Money.of("40000"))
                                .build(),
                        sam()))
                .build());

        assertThatIllegalArgumentException()
                .isThrownBy(() -> calculator.optimized(request, Map.of(ALEX, Money.of("-1"))));
        assertThatIllegalArgumentException().isThrownBy(() -> calculator.optimized(request, Map.of(SAM, Money.ZERO)));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> calculator.optimized(request, Map.of(PersonId.of("nobody"), Money.ZERO)));

        var excess =
                calculator.optimized(request, Map.of(ALEX, Money.of("999999"))).result();
        assertThat(claimed(excess, ALEX)).isEqualTo(Money.of("35595.61"));
    }

    /**
     * When the year before has uncovered federal tax and {@code estateGiftsClaimedByEstate} reserves a share of
     * {@code estateGifts} for the estate's T3, carrying back to the year before takes only the excess past the T3's
     * reserved share, leaving {@code estateGiftsClaimedByEstate} intact on {@code carriedForward.estateGifts}.
     */
    @Test
    void yearBeforeNeverStealsReservedEstateGiftsWhenUncoveredFederalTaxRemains() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(dying("0", "0").toBuilder()
                        .estateGifts(Money.of("20000"))
                        .build()))
                .precedingYears(List.of(yearBefore(alex("100000"))))
                .build());
        Money keptForT3 = Money.of("15000");
        var optimized = calculator.optimized(request, Map.of(ALEX, keptForT3));
        var result = optimized.result();

        assertThat(result.carriedForward().estateGifts().get(ALEX)).isEqualTo(keptForT3);
        assertThat(result.precedingYears().getFirst().people().get(ALEX).giftsClaimedAfter())
                .isEqualTo(Money.of("5000"));
    }

    private static PersonalTaxRequest.Taxpayer sam() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(58)
                .interestAndInvestmentIncome(Money.of("10000"))
                .build();
    }
}
