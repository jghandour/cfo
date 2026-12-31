package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The electing engine's choices, each against the pure engine given every value of the election: a given election is
 * filed untouched, a missing one refused by the pure engine, and each policy's choice what its rule says.
 */
class ElectingPersonalTaxEngineTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final InflationIndex INFLATION = InflationIndex.of(YEAR, Rate.ZERO);
    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();
    private final IndexedByYear<TaxTables.Federal> federalTaxTables = PersonalTaxEngineTestUtils.federalTables();
    private final ByProvince<ProvincialTax> provincialTaxes = PersonalTaxEngineTestUtils.provincialTaxes();
    private final ByProvince<ProvincialTrustTax> provincialTrustTaxes =
            PersonalTaxEngineTestUtils.provincialTrustTaxes();
    private final TaxPayments taxPayments = PersonalTaxEngineTestUtils.taxPayments();

    DefaultPersonalTaxEngine pure;

    @BeforeEach
    void pure() {
        pure = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments);
    }

    @Test
    void pureEngineRefusesTheSeparateReturnLeftOut() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> returns(pure, "100000", null))
                .withMessageContaining("ITA s. 70(2)");
    }

    @Test
    void givenSeparateReturnIsFiledUntouched() {
        for (var elected : List.of(true, false)) {
            assertThat(returns(engine, "100000", elected)).isEqualTo(pureReturns("100000", elected));
        }
    }

    /**
     * {@code LEAST_TAX}: the election leaving the less tax less the workers benefit; on a tie, not elected. The returns
     * compared: the pure engine's, given the claims nil, files its final return with each line capped (s. 118.93's one
     * total), the electing engine's with none given, the same returns.
     */
    @Test
    void separateReturnChosenForTheLeastTax() {
        for (var interest : List.of("3000", "100000")) {
            var notElected = pureReturns(interest, false);
            var elected = pureReturns(interest, true);
            var chosen = returns(engine, interest, null);

            assertThat(chosen.taxes())
                    .isEqualTo((total(elected).isLessThan(total(notElected)) ? elected : notElected).taxes());
        }
        assertThat(returns(engine, "100000", null).taxes())
                .isEqualTo(pureReturns("100000", true).taxes());
        assertThat(returns(engine, "3000", null).taxes())
                .isEqualTo(pureReturns("3000", false).taxes());
    }

    private static Money total(PersonalTaxEngine.Household household) {
        return household.taxes().values().stream()
                .map(t -> t.totalTax()
                        .plus(t.findRightsOrThingsTax().orElse(Money.ZERO))
                        .minus(t.workersBenefitDeemedPaid()))
                .collect(Money.summing());
    }

    /** The household's tax less every payment its returns deem: {@code LEAST_TAX}'s score (docs/model). */
    private static Money lessDeemed(PersonalTaxEngine.Household household) {
        return DefaultPersonalTaxEngine.householdTax(household)
                .minus(household.taxes().values().stream()
                        .map(t -> t.paymentsDeemed().total())
                        .collect(Money.summing()));
    }

    /** The pure engine given the year's elections and each filing's claims as their rules choose them. */
    private PersonalTaxEngine.Household filed(FilingYear year) {
        return pure.householdReturns(Elected.of(
                pure.choosing(ElectingPersonalTaxEngine.RULES)
                        .filings(year, null)
                        .year(),
                ElectingPersonalTaxEngine.ELECTIONS));
    }

    private static FilingYear year(Map<PersonId, TaxpayerIncome> incomes, PensionSplitting splitting, boolean couple) {
        return FilingYear.of(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .incomes(withRules(incomes))
                .policy(PersonalTaxPolicy.builder().pensionSplit(splitting).build())
                .couple(couple)
                .donations(Money.ZERO)
                .dependants(List.of())
                .inflation(INFLATION)
                .build());
    }

    private PersonalTaxEngine.Household pureReturns(String interest, @Nullable Boolean elected) {
        return filed(year(
                Map.of(SAM, deceased(interest, "5000", elected, Boolean.TRUE.equals(elected) ? NOTHING : null)),
                PensionSplitting.LEAST_TAX,
                false));
    }

    private static PersonalTaxEngine.Household returns(
            PersonalTaxEngine engine, String interest, @Nullable Boolean elected) {
        return engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .incomes(
                        Map.of(SAM, deceased(interest, "5000", elected, Boolean.TRUE.equals(elected) ? NOTHING : null)))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .couple(false)
                .inflation(INFLATION)
                .build());
    }

    private static final PersonalTaxRequest.SeparateReturnClaims NOTHING =
            PersonalTaxRequest.SeparateReturnClaims.builder()
                    .disabilityAmount(Money.ZERO)
                    .disabilityAmountTransferredFromDependant(Money.ZERO)
                    .provincialDisabilityAmount(Money.ZERO)
                    .provincialDisabilityAmountTransferredFromDependant(Money.ZERO)
                    .allowableMedicalExpenses(Money.ZERO)
                    .provincialAllowableMedicalExpenses(Money.ZERO)
                    .build();

    @Test
    void pureEngineRefusesTheFinalReturnClaimsLeftOut() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pure.householdReturns(
                        Elected.of(withMedicalExpenses(null), ElectingPersonalTaxEngine.ELECTIONS)))
                .withMessageContaining("ITA s. 118.93");
    }

    /**
     * {@code LEAST_TAX}: the final return's ways of claiming what it shares with the separate return (s. 118.93) are
     * eight where there are medical expenses: the two from the claims chosen before (least on the final return, all s.
     * 118.3 on it), s. 118.93's four listed-line splits (the s. 118.2 amount first on the final return, or all on the
     * separate return, the other listed lines the least the final return's tax needs or all of them, the request's own
     * default: RightsOrThingsReturns.listedOnTheReturns) and the request's own convention's two (every line left out,
     * and the same with the s. 118.2 amount nil: RightsOrThingsReturns.addConventionsWays). The one chosen leaves the
     * least of the documented score, the household's tax less the payments the returns deem, of all eight; each way
     * given files as chosen.
     */
    @Test
    void finalReturnClaimsChosenForTheLeastTax() {
        var year = withMedicalExpenses(null);
        var options = pure.finalReturnClaimOptions(
                year, pure.choosing(ElectingPersonalTaxEngine.RULES).unclaimed(year));
        assertThat(options).hasSize(8);
        var filed = options.stream().map(this::filed).toList();
        var rest = filed.getFirst();

        var chosen = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .incomes(year.incomes())
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .couple(false)
                .inflation(INFLATION)
                .build());

        assertThat(filed).contains(chosen);
        assertThat(lessDeemed(chosen))
                .isEqualTo(filed.stream()
                        .map(ElectingPersonalTaxEngineTest::lessDeemed)
                        .min(Money::compareTo)
                        .orElseThrow());
        var claims = requireNonNull(options.get(0).incomes().get(SAM))
                .separateReturns()
                .finalReturnClaims();
        var disabilityClaim = deceased("22000", "30000", true, claims, Money.of(8_000));
        assertThat(engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                        .year(YEAR)
                        .incomes(Map.of(
                                SAM,
                                disabilityClaim.toBuilder()
                                        .credits(disabilityClaim.credits().toBuilder()
                                                .disability(true)
                                                .build())
                                        .build()))
                        .policy(PersonalTaxPolicy.builder()
                                .pensionSplit(PensionSplitting.LEAST_TAX)
                                .build())
                        .couple(false)
                        .inflation(INFLATION)
                        .build()))
                .isEqualTo(rest);
    }

    /**
     * {@code LEAST_TAX} to the cent: a 2027 final return (interest, a trust's income and gains, CPP benefits, RRIF
     * payments, $3,920 of medical expenses) beside $29,134.28 of salary owed at death on a separate return, the
     * comparison's case (seed 5306145609657258622, try 2761). The request's own default (every listed line on the final
     * return at the deceased's own, the separate return the rest of one return's total) is a way weighed, filing the
     * same claims and tax as the default given, and the way chosen leaves no more than any way weighed, to the cent: the
     * two returns' rounding is all the medical expenses' place moves at 14%. By hand, the default's final return claims
     * line 33200 at the deceased's own, on 3% of its own net income: $4,242.57 + $36,062.00 + $8,455.56 + ½ × $7,742.16
     * + $24,592.00 − $465.00 = $76,758.21, 3% $2,302.75 (under the threshold), $3,920.00 − $2,302.75 = $1,617.25.
     */
    @Test
    void finalReturnClaimsChosenForTheLeastTaxToTheCent() {
        var year2027 = Year.of(2027);
        var inflation = InflationIndex.of(year2027, Rate.of("0.029"));
        var sam = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(46)
                .lines(T1Income.builder()
                        .cppBenefits(Money.of("4242.57"))
                        .interestAndInvestmentIncome(Money.of("36062.00"))
                        .otherIncome(Money.of("8455.56"))
                        .trustCapitalGains(Money.of("7742.16"))
                        .build())
                .deductions(TaxpayerIncome.Deductions.NONE.toBuilder()
                        .movingExpenses(Money.of("465.00"))
                        .build())
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("3920.00"))
                                .build()))
                        .ownGifts(Money.of("411.36"))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .gifts(new Claim.Given(Money.of("411.36")))
                        .build())
                .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                        .rrifPayments(Money.of("24592.00"))
                        .build())
                .separateReturns(TaxpayerIncome.SeparateReturns.NONE.toBuilder()
                        .rightsOrThings(Money.of("29134.28"))
                        .elected(true)
                        .build())
                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                        .provincialCarriedForward(Money.of("1654.72"))
                        .designated(Money.of("207.23"))
                        .build())
                .status(TaxpayerIncome.Status.NONE.toBuilder()
                        .diesThisYear(true)
                        .diesThisYearOrNext(true)
                        .diesBeforeYearEnd(true)
                        .build())
                .build();
        var incomes = withRules(Map.of(SAM, sam));
        var year = FilingYear.of(PersonalTaxEngine.HouseholdYear.builder()
                .year(year2027)
                .incomes(incomes)
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .couple(false)
                .donations(Money.ZERO)
                .dependants(List.of())
                .inflation(inflation)
                .build());
        var options = pure.finalReturnClaimOptions(
                year, pure.choosing(ElectingPersonalTaxEngine.RULES).unclaimed(year));

        var chosen = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(year2027)
                .incomes(incomes)
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .couple(false)
                .inflation(inflation)
                .build());
        var asDefault = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(year2027)
                .incomes(withRules(Map.of(
                        SAM,
                        sam.withSeparateReturns(sam.separateReturns()
                                .withFinalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .build())))))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .couple(false)
                .inflation(inflation)
                .build());

        var filed = options.stream().map(this::filed).toList();
        assertThat(requireNonNull(asDefault.taxes().get(SAM)).federalCredits().medicalExpenses())
                .isEqualTo(Money.of("1617.25"));
        assertThat(filed).anySatisfy(way -> {
            assertThat(asFiled(way)).isEqualTo(asFiled(asDefault));
            assertThat(lessDeemed(way)).isEqualTo(lessDeemed(asDefault));
        });
        assertThat(filed).allSatisfy(way -> assertThat(lessDeemed(chosen)).isLessThanOrEqualTo(lessDeemed(way)));
    }

    /**
     * The request's own default (the final return's listed lines claimed in full up to what one return's total leaves
     * after its tuition, the separate return the rest: {@code finalReturnClaims} given with every line left out) is a
     * way {@code LEAST_TAX} weighs, so its choice never leaves more than the default, across final returns with a
     * tuition carry-forward and a line 33200 (on 3% of their own income) above one return's: where fewer listed lines
     * leave the final return tax for more of the carry-forward, the default is filled again beside the tuition it
     * claims (Conventions, s. 118.93's one total). By hand (2026, no CPP or EI): $40,000
     * of salary, $6,000 of medical expenses, $50,000 owed, a $17,500 carry-forward: the final return's line 33200 $6,000
     * − 3% × $40,000 = $4,800, one return's $6,000 − $2,700 = $3,300; in full beside the Canada employment amount
     * ($1,501 on both) the final return needs $40,000 − $16,452 − $4,800 − $1,501 = $17,247 of the carry-forward, one
     * return all $17,500: the final return's lines held $1,247 under in full leave it tax for all $17,500, $253 past
     * one return's total, unless filled again beside the $17,500.
     */
    @Test
    void finalReturnClaimsChosenNeverLeaveMoreThanTheDefault() {
        for (var income : List.of(List.of("20000", "0"), List.of("30000", "0"), List.of("0", "40000"))) {
            for (String owed : List.of("20000", "50000")) {
                for (long medical : List.of(3_000L, 6_000L)) {
                    for (long tuition : List.of(3_000L, 10_000L, 17_500L)) {
                        String interest = income.get(0);
                        var deceased = deceased(interest, owed, true, null, Money.of(medical));
                        var sam = deceased.toBuilder()
                                .lines(deceased.lines().toBuilder()
                                        .employmentIncome(Money.of(income.get(1)))
                                        .build())
                                .tuition(deceased.tuition().toBuilder()
                                        .carriedForward(Money.of(tuition))
                                        .build())
                                .build();
                        var chosen = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                                .year(YEAR)
                                .incomes(withRules(Map.of(SAM, sam)))
                                .policy(PersonalTaxPolicy.builder()
                                        .pensionSplit(PensionSplitting.LEAST_TAX)
                                        .build())
                                .couple(false)
                                .inflation(INFLATION)
                                .build());
                        var asDefault = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                                .year(YEAR)
                                .incomes(withRules(Map.of(
                                        SAM,
                                        sam.withSeparateReturns(sam.separateReturns()
                                                .withFinalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                        .build())))))
                                .policy(PersonalTaxPolicy.builder()
                                        .pensionSplit(PensionSplitting.LEAST_TAX)
                                        .build())
                                .couple(false)
                                .inflation(INFLATION)
                                .build());
                        var year = year(Map.of(SAM, sam), PensionSplitting.LEAST_TAX, false);
                        var defaultClaims = asFiled(asDefault);
                        var weighed = new ArrayList<SeparateReturnClaimsFiled>();
                        for (var option : pure.finalReturnClaimOptions(
                                year,
                                pure.choosing(ElectingPersonalTaxEngine.RULES).unclaimed(year))) {
                            try {
                                weighed.add(asFiled(filed(option)));
                            } catch (FinalReturnClaimsPastEntitlement _) {
                                // A way past s. 118.93's total is refused, never chosen.
                            }
                        }
                        String which = "interest %s, salary %s, owed %s, medical %s, tuition %s"
                                .formatted(interest, income.get(1), owed, medical, tuition);
                        assertThat(weighed).as(which).contains(defaultClaims);
                        assertThat(lessDeemed(chosen)).as(which).isLessThanOrEqualTo(lessDeemed(asDefault));
                    }
                }
            }
        }
    }

    /** Both returns' claims of s. 118.93's listed lines, as filed. */
    @Builder
    private record SeparateReturnClaimsFiled(
            PersonalTaxRequest.SeparateReturnClaims finalReturn, PersonalTaxRequest.SeparateReturnClaims separate) {}

    private static SeparateReturnClaimsFiled asFiled(PersonalTaxEngine.Household household) {
        var deceased = requireNonNull(household.taxes().get(SAM));
        return SeparateReturnClaimsFiled.builder()
                .finalReturn(ListedLine.asFiled(deceased.federalCredits(), deceased.provincial()))
                .separate(ListedLine.asFiled(
                        deceased.findRightsOrThingsCredits().orElseThrow(),
                        requireNonNull(deceased.rightsOrThingsProvincial())))
                .build();
    }

    /**
     * Both the electing engine and the pure engine work s. 118.93's one return ("if no separate returns were
     * filed") on the deceased's s. 20(12) claim as filed, so chosen, refiled, and explicitly given all agree. By hand
     * (2026): the final return's net income $15,000 less the $3,000 deducted (s. 20(12)), $12,000, is taxed nil under
     * its basic personal amount (14% × $12,000 = $1,680.00 < $2,303.28; Ontario $606.00 < $655.94), so the medical
     * expenses go to the separate return. There, on the deceased's figures (s. 70(2)(c)): $8,000 less 3% of the final
     * return's $12,000, $7,640; the Canada employment amount nil (no employment income on the final return); s.
     * 118.93's one return (net income $42,000) could deduct $6,740 of medical expenses and $1,501 of the Canada
     * employment amount, $8,241, so the $7,640 claimed is within it. Federal $4,200.00 − 14% × ($16,452 + $7,640) =
     * $827.12. Ontario (Taxation Act, 2007 s. 8 para. 11, no employment amount): the medical expenses held to one
     * return's $6,740; $1,515.00 − 5.05% × ($12,989 + $6,740) = $518.69, the reduction 2 × $300 − $518.69 = $81.31, the
     * LIFT credit (on the return's own $30,000: $875.00) taking the $437.38 left: nil.
     */
    @Test
    void sharedAmountsReadTheDeductionAsFiled() {
        var sam = deceased("15000", "30000", true, null, Money.of(8_000));
        sam = sam.withLines(sam.lines().toBuilder()
                .foreignNonBusinessIncome(Money.of(20_000))
                .foreignNonBusinessTaxPaid(Money.of(3_000))
                .build());
        var year = withMedicalExpenses(null).withIncomes(withRules(Map.of(SAM, sam)));
        var chosen = engine.householdReturns(year, null);
        var given = engine.householdReturns(
                year.withIncomes(withRules(Map.of(
                        SAM,
                        sam.toBuilder()
                                .elections(sam.elections().toBuilder()
                                        .foreignTaxDeduction(Money.of(3_000))
                                        .build())
                                .build()))),
                null);

        assertThat(requireNonNull(chosen.household().taxes().get(SAM)).foreignNonBusinessIncomeTaxDeducted())
                .isEqualTo(Money.of(3_000));
        assertThat(rightsOrThingsTax(chosen.household()))
                .isEqualTo(rightsOrThingsTax(given.household()))
                .isEqualTo(Money.of("827.12"));
    }

    private static Money rightsOrThingsTax(PersonalTaxEngine.Household household) {
        return requireNonNull(household.taxes().get(SAM))
                .findRightsOrThingsTax()
                .orElseThrow();
    }

    private static FilingYear withMedicalExpenses(PersonalTaxRequest.@Nullable SeparateReturnClaims claims) {
        var base = deceased("22000", "30000", true, claims, Money.of(8_000));
        return FilingYear.of(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .incomes(withRules(Map.of(
                        SAM,
                        base.toBuilder()
                                .credits(base.credits().toBuilder()
                                        .disability(true)
                                        .build())
                                .build())))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .couple(false)
                .donations(Money.ZERO)
                .dependants(List.of())
                .inflation(INFLATION)
                .build());
    }

    /** Each return given the rules the electing engine gives it ({@link ReturnRules#DEFAULT}). */
    private static Map<PersonId, TaxpayerIncome> withRules(Map<PersonId, TaxpayerIncome> incomes) {
        var ruled = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((id, income) -> ruled.put(id, income.withRules(ReturnRules.DEFAULT)));
        return ruled;
    }

    /** Each return's own elections left out without its rules are refused, each by its line. */
    @Test
    void pureEngineRefusesAReturnsOwnElectionsLeftOutWithoutItsRules() {
        var alone = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(50)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(60_000))
                        .build())
                .build();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pure.tax(
                        YEAR,
                        alone.toBuilder()
                                .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                                        .nonCapitalLosses(new TreeMap<>(Map.of(YEAR.minusYears(1), Money.of(5_000))))
                                        .build())
                                .build(),
                        INFLATION))
                .withMessageContaining(ReturnRules.LOSSES);
        var foreignTaxed = alone.withLines(alone.lines().toBuilder()
                .foreignNonBusinessIncome(Money.of(10_000))
                .foreignNonBusinessTaxPaid(Money.of(1_000))
                .build());
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pure.tax(YEAR, foreignTaxed.withRules(ReturnRules.DEFAULT), INFLATION))
                .withMessageContaining(ElectingPersonalTaxEngine.FOREIGN_TAX_DEDUCTION.formLine());
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pure.tax(
                        YEAR,
                        foreignTaxed.toBuilder()
                                .elections(foreignTaxed.elections().toBuilder()
                                        .foreignTaxDeduction(Money.ZERO)
                                        .build())
                                .build(),
                        INFLATION))
                .withMessageContaining(ReturnRules.FOREIGN_TAX_CREDIT);
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        pure.tax(YEAR, alone.withClaims(alone.claims().withDonations(Money.of(1_000))), INFLATION))
                .withMessageContaining(ReturnRules.GIFTS);
    }

    /** The electing engine files a return leaving its own elections out by the default rules. */
    @Test
    void returnsOwnElectionsChosenByTheDefaultRules() {
        var income = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(50)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(60_000))
                        .foreignNonBusinessIncome(Money.of(10_000))
                        .foreignNonBusinessTaxPaid(Money.of(1_000))
                        .build())
                .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                        .nonCapitalLosses(new TreeMap<>(Map.of(YEAR.minusYears(1), Money.of(5_000))))
                        .build())
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .minimumTaxCarryover(Money.of(800))
                        .build())
                .build();
        income = income.withClaims(income.claims().withDonations(Money.of(1_000)));

        assertThat(engine.tax(YEAR, income, INFLATION))
                .isEqualTo(pure.choosing(ElectingPersonalTaxEngine.RULES)
                        .tax(YEAR, income.withRules(ReturnRules.DEFAULT), INFLATION));
    }

    private static TaxpayerIncome deceased(
            String interest,
            String rightsOrThings,
            @Nullable Boolean elected,
            PersonalTaxRequest.@Nullable SeparateReturnClaims claims) {
        return deceased(interest, rightsOrThings, elected, claims, Money.ZERO);
    }

    private static TaxpayerIncome deceased(
            String interest,
            String rightsOrThings,
            @Nullable Boolean elected,
            PersonalTaxRequest.@Nullable SeparateReturnClaims claims,
            Money medical) {
        return TaxpayerIncome.builder()
                .province(Province.ON)
                .age(60)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(interest))
                        .build())
                .credits(
                        medical.isPositive()
                                ? TaxpayerIncome.Credits.NONE.toBuilder()
                                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                                .payerId(SAM)
                                                .amount(medical)
                                                .build()))
                                        .build()
                                : TaxpayerIncome.Credits.NONE)
                .separateReturns(TaxpayerIncome.SeparateReturns.NONE.toBuilder()
                        .rightsOrThings(Money.of(rightsOrThings))
                        .elected(elected)
                        .finalReturnClaims(claims)
                        .build())
                .status(TaxpayerIncome.Status.NONE.toBuilder()
                        .diesThisYear(true)
                        .diesThisYearOrNext(true)
                        .diesBeforeYearEnd(true)
                        .build())
                .build();
    }

    private static final PersonId ALEX = PersonId.of("alex");

    @Test
    void givenSplitIsFiledUntouched() {
        var given = couple(Money.of(1_234), Money.ZERO);

        assertThat(households(engine, given, PensionSplitting.LEAST_TAX))
                .isEqualTo(pureHouseholds(given, PensionSplitting.LEAST_TAX));
    }

    @Test
    void pureEngineRefusesTheSplitLeftOut() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pureHouseholds(couple(null, null), PensionSplitting.LEAST_TAX))
                .withMessageContaining("T1032 line 22");
    }

    @Test
    void notElectedSplitsNothing() {
        assertThat(households(engine, couple(null, null), PensionSplitting.NOT_ELECTED))
                .isEqualTo(pureHouseholds(couple(Money.ZERO, Money.ZERO), PensionSplitting.NOT_ELECTED));
    }

    @Test
    void shareOfTheMaximumSplitsLine21TimesTheShare() {
        var incomes = couple(null, null);
        assertThat(engine.maximumSplitPensionAmounts(YEAR, incomes, INFLATION)).containsEntry(ALEX, Money.of(3_000));
        var share = PensionSplitting.ShareOfTheMaximum.builder()
                .pensionerId(ALEX)
                .share(Rate.of("0.25"))
                .build();

        assertThat(households(engine, incomes, share))
                .isEqualTo(pureHouseholds(couple(Money.of(750), Money.ZERO), share));
    }

    /**
     * {@code LEAST_TAX}: no whole dollar of line 21's $3,000 leaves the couple more than {@link
     * PensionSplitting.LeastTax#NEAR_THE_LEAST} less tax than the chosen split (neither claims the spouse amount, so
     * the couple's tax before the claims is the household's).
     */
    @Test
    void leastTaxSplitLeavesNoWholeDollarLower() {
        var chosen = households(engine, couple(null, null), PensionSplitting.LEAST_TAX);
        var amount = requireNonNull(chosen.taxes().get(ALEX)).splitPensionDeduction();
        assertThat(pureHouseholds(couple(amount, Money.ZERO), PensionSplitting.LEAST_TAX))
                .isEqualTo(chosen);
        Money least = total(chosen);
        for (int dollars = 0; dollars <= 3_000; dollars++) {
            var other = pureHouseholds(couple(Money.of(dollars), Money.ZERO), PensionSplitting.LEAST_TAX);
            assertThat(total(other)).isGreaterThanOrEqualTo(least.minus(PensionSplitting.LeastTax.NEAR_THE_LEAST));
        }
    }

    private static Map<PersonId, TaxpayerIncome> couple(@Nullable Money alexSplits, @Nullable Money samSplits) {
        var alex = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(70)
                .lines(T1Income.builder()
                        .pensionIncome(Money.of(6_000))
                        .interestAndInvestmentIncome(Money.of(150_000))
                        .build())
                .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                        .eligible(Money.of(6_000))
                        .qualified(Money.of(6_000))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .splitPensionAmount(alexSplits)
                        .build())
                .build();
        var sam = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(70)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(30_000))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .splitPensionAmount(samSplits)
                        .build())
                .build();
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.put(ALEX, alex);
        incomes.put(SAM, sam);
        return incomes;
    }

    private PersonalTaxEngine.Household pureHouseholds(
            Map<PersonId, TaxpayerIncome> incomes, PensionSplitting splitting) {
        return filed(year(incomes, splitting, true));
    }

    /**
     * One supporting the other on a low income, the spouse amount claimed or not is open: the pure engine refuses it
     * left out, and files it given.
     */
    @Test
    void pureEngineRefusesTheClaimsLeftOut() {
        var incomes = new LinkedHashMap<>(couple(Money.ZERO, Money.ZERO));
        incomes.put(
                ALEX,
                requireNonNull(incomes.get(ALEX)).toBuilder()
                        .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                .supportsSpouse(true)
                                .build())
                        .build());
        incomes.put(
                SAM,
                requireNonNull(incomes.get(SAM)).toBuilder()
                        .lines(T1Income.builder()
                                .interestAndInvestmentIncome(Money.of(5_000))
                                .build())
                        .build());
        var open = year(incomes, PensionSplitting.NOT_ELECTED, true);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pure.householdReturns(Elected.of(open, ElectingPersonalTaxEngine.ELECTIONS)))
                .withMessageContaining("ITA ss. 118 to 118.8");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> pure.filings(open, null))
                .withMessageContaining("ITA ss. 118 to 118.8");
        var given = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((id, income) -> given.put(
                id,
                income.toBuilder()
                        .elections(income.elections().toBuilder()
                                .claimsSpouseAmount(false)
                                .build())
                        .build()));
        assertThat(pure.filings(open.withIncomes(withRules(given)), null).claimants())
                .isNotNull();
    }

    /**
     * The claims and s. 20(12) deductions their rules choose, written on the returns, file the same returns on the pure
     * engine; the claims written with the deductions left out, {@code CREDIT_FIRST} chooses them as within the claims'
     * rule.
     */
    @Test
    void chosenClaimsAndDeductionsGivenBackFileTheSame() {
        var incomes = new LinkedHashMap<>(couple(Money.ZERO, Money.ZERO));
        incomes.put(
                SAM,
                requireNonNull(incomes.get(SAM)).toBuilder()
                        .lines(T1Income.builder()
                                .interestAndInvestmentIncome(Money.of(30_000))
                                .foreignNonBusinessIncome(Money.of(10_000))
                                .foreignNonBusinessTaxPaid(Money.of(3_000))
                                .build())
                        .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                        .payerId(SAM)
                                        .amount(Money.of(5_000))
                                        .build()))
                                .build())
                        .build());
        var year = year(incomes, PensionSplitting.NOT_ELECTED, true);
        var chosen = households(engine, incomes, PensionSplitting.NOT_ELECTED);
        var filings = pure.choosing(ElectingPersonalTaxEngine.RULES).filings(year, null);
        var deducted = requireNonNull(filings.household().taxes().get(SAM)).foreignNonBusinessIncomeTaxDeducted();
        assertThat(requireNonNull(deducted).isPositive()).isTrue();
        var spouseClaim = requireNonNull(filings.claimants()).spouseClaim();
        var claimsOnly = new LinkedHashMap<PersonId, TaxpayerIncome>();
        year.incomes()
                .forEach((id, income) -> claimsOnly.put(
                        id,
                        income.toBuilder()
                                .elections(income.elections().toBuilder()
                                        .claimsSpouseAmount(spouseClaim.contains(id))
                                        .build())
                                .build()));
        var written = new LinkedHashMap<>(claimsOnly);
        var samClaimsOnly = requireNonNull(claimsOnly.get(SAM));
        written.put(
                SAM,
                samClaimsOnly.toBuilder()
                        .elections(samClaimsOnly.elections().toBuilder()
                                .foreignTaxDeduction(deducted)
                                .build())
                        .build());

        assertThat(pure.householdReturns(Elected.of(year.withIncomes(written), ElectingPersonalTaxEngine.ELECTIONS))
                        .taxes())
                .isEqualTo(chosen.taxes());
        assertThat(pure.choosing(ElectingPersonalTaxEngine.RULES)
                        .filings(year.withIncomes(claimsOnly), null)
                        .household()
                        .taxes())
                .isEqualTo(chosen.taxes());
    }

    /**
     * When every return's {@code giftsClaimed} is given, {@code HouseholdClaims.LEAST_TAX} ranks options by total
     * tax with those given gifts rather than tax before gifts.
     */
    @Test
    void householdClaimsWithGivenGiftsRanksByTotalTaxWithGivenGifts() {
        // Alex has $60,000 income with $45,000 explicit gifts that already zero out Alex's federal & Ontario tax;
        // Sam has $50,000 income with explicit $0 gifts (so Sam needs both caregiver and disability credits).
        // Ranking with given gifts gives both credits to Sam, whereas ranking before gifts gave them to Alex.
        var alex = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(50)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(60_000))
                        .build())
                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                        .ownGifts(Money.of(45_000))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .gifts(new Claim.Given(Money.of(45_000)))
                        .splitPensionAmount(Money.ZERO)
                        .build())
                .build();
        var sam = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(48)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(50_000))
                        .build())
                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                        .gifts(new Claim.Given(Money.ZERO))
                        .splitPensionAmount(Money.ZERO)
                        .build())
                .build();
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.put(ALEX, alex);
        incomes.put(SAM, sam);
        var child = ClaimedDependant.builder()
                .age(10)
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .netIncome(Money.ZERO)
                .infirm(true)
                .disabilityTaxCredit(true)
                .claimants(new LinkedHashSet<>(List.of(ALEX, SAM)))
                .build();
        var chosen = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .incomes(incomes)
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .couple(true)
                .dependants(List.of(child))
                .inflation(INFLATION)
                .build());
        // Sam gets the child's caregiver & disability credits because Alex's given gifts already cover Alex's tax.
        assertThat(requireNonNull(chosen.taxes().get(SAM)).federalCredits().caregiverChildren())
                .isGreaterThan(Money.ZERO);
        assertThat(requireNonNull(chosen.taxes().get(SAM)).federalCredits().dependantDisability())
                .isGreaterThan(Money.ZERO);
        assertThat(requireNonNull(chosen.taxes().get(ALEX)).federalCredits().caregiverChildren())
                .isEqualTo(Money.ZERO);
    }

    /**
     * {@code MOST_THE_YEAR_CAN_USE} stops line 25300 at net income even in {@code diesThisYearOrNext} (s. 111(2)),
     * avoiding silently converting non-expiring net capital losses into expiring non-capital losses, while an explicit
     * {@code netCapitalLossesClaimed} deducts in full and creates a non-capital loss under s. 111(8) E(b).
     */
    @Test
    void defaultNetCapitalLossClaimStopsAtNetIncomeEvenInYearOfDeath() {
        var base = TaxpayerIncome.builder()
                .province(Province.ON)
                .age(70)
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(5_000))
                        .build())
                .taxableDeductions(TaxpayerIncome.TaxableDeductions.NONE.toBuilder()
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(Year.of(2024), Money.of(12_000))))
                        .build())
                .status(TaxpayerIncome.Status.NONE.toBuilder()
                        .diesThisYear(true)
                        .diesThisYearOrNext(true)
                        .build())
                .build();
        var chosen = engine.tax(YEAR, base, INFLATION);
        assertThat(chosen.findNetCapitalLossDeduction()).contains(Money.of(5_000));
        assertThat(chosen.nonCapitalLossForYear()).isEqualTo(Money.ZERO);
        assertThat(chosen.netCapitalLosses()).isEqualTo(Map.of(Year.of(2024), Money.of(7_000)));

        var explicit = engine.tax(
                YEAR,
                base.toBuilder()
                        .elections(base.elections().toBuilder()
                                .netCapitalLosses(new Claim.Given(Money.of(12_000)))
                                .build())
                        .build(),
                INFLATION);
        assertThat(explicit.findNetCapitalLossDeduction()).contains(Money.of(12_000));
        assertThat(explicit.nonCapitalLossForYear()).isEqualTo(Money.of(7_000));
        assertThat(explicit.netCapitalLosses()).isEmpty();
    }

    /**
     * {@code PensionSplitting.LEAST_TAX} on ranges too wide for every cent (those are {@code PensionSplitLeastTaxTest}'s):
     * the household's tax no more than the couple's margin ({@link PensionSplitSearch#margin}) over any whole dollar's across the range or any
     * cent's within $5 of the split chosen, at a bracket's edge with tuition too; with a split last year, {@link
     * PensionSplitting.LeastTax#NEAR_THE_LEAST} more.
     */
    @Test
    void pensionSplitLeastTaxWithinItsMarginAtWholeDollarsAndLocalCentsIncludingBracketEdgeWithTuition() {
        var standard = new LinkedHashMap<PersonId, TaxpayerIncome>();
        standard.put(
                ALEX,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(70)
                        .lines(T1Income.builder()
                                .pensionIncome(Money.of(6_000))
                                .interestAndInvestmentIncome(Money.of(57_000))
                                .build())
                        .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                                .eligible(Money.of(6_000))
                                .build())
                        .build());
        standard.put(
                SAM,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(68)
                        .lines(T1Income.builder()
                                .interestAndInvestmentIncome(Money.of(48_000))
                                .build())
                        .build());

        var bracketEdgeTuition = new LinkedHashMap<PersonId, TaxpayerIncome>();
        bracketEdgeTuition.put(
                ALEX,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(70)
                        .lines(T1Income.builder()
                                .pensionIncome(Money.of(6_000))
                                .interestAndInvestmentIncome(Money.of(54_500))
                                .build())
                        .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                                .eligible(Money.of(6_000))
                                .build())
                        .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                                .fees(Money.of(5_000))
                                .build())
                        .build());
        bracketEdgeTuition.put(
                SAM,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(68)
                        .lines(T1Income.builder()
                                .interestAndInvestmentIncome(Money.of(52_500))
                                .build())
                        .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                                .fees(Money.of(4_000))
                                .build())
                        .build());

        var nearLastYear = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var standardAlex = requireNonNull(standard.get(ALEX));
        nearLastYear.put(
                ALEX,
                standardAlex.toBuilder()
                        .pension(standardAlex.pension().toBuilder()
                                .splitDeductionLastYear(Money.of(1_500))
                                .build())
                        .build());
        nearLastYear.put(SAM, requireNonNull(standard.get(SAM)));

        for (var incomes : List.of(standard, bracketEdgeTuition, nearLastYear)) {
            var chosen = households(engine, incomes, PensionSplitting.LEAST_TAX);
            Money chosenSplit = requireNonNull(chosen.taxes().get(ALEX)).splitPensionDeduction();
            Money chosenTax = total(chosen);
            Money max = requireNonNull(
                    engine.maximumSplitPensionAmounts(YEAR, incomes, INFLATION).get(ALEX));
            Money limit = chosenTax.minus(margin());
            if (incomes.equals(nearLastYear)) {
                limit = limit.minus(PensionSplitting.LeastTax.NEAR_THE_LEAST);
            }

            for (Money trial = Money.ZERO; !trial.isGreaterThan(max); trial = trial.plus(Money.DOLLAR)) {
                Money trialTax = total(withExplicitSplit(incomes, trial));
                assertThat(trialTax)
                        .as("dollar trial %s vs chosen %s", trial, chosenSplit)
                        .isGreaterThanOrEqualTo(limit);
            }
            Money from = chosenSplit.minus(Money.of(5)).atLeastZero();
            Money to = chosenSplit.plus(Money.of(5)).min(max);
            for (Money trial = from; !trial.isGreaterThan(to); trial = trial.plus(Money.CENT)) {
                Money trialTax = total(withExplicitSplit(incomes, trial));
                assertThat(trialTax)
                        .as("cent trial %s vs chosen %s", trial, chosenSplit)
                        .isGreaterThanOrEqualTo(limit);
            }
        }
    }

    /**
     * Explicit {@code finalReturnClaims.disabilityAmountTransferredFromDependant} past the dependant's 31800
     * entitlement in every household-claims option throws {@link FinalReturnClaimsPastEntitlement}, not an empty
     * {@code InvalidRequestException}.
     */
    @Test
    void explicitFinalReturnDependantDisabilityPastEntitlementThrowsFinalReturnClaimsPastEntitlement() {
        var excessive = PersonalTaxRequest.SeparateReturnClaims.builder()
                .disabilityAmountTransferredFromDependant(Money.of(25_000))
                .build();
        var sam = deceased("40000", "15000", true, excessive);
        var child = ClaimedDependant.builder()
                .age(10)
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .netIncome(Money.of(25_000))
                .disabilityTaxCredit(true)
                .claimants(new LinkedHashSet<>(List.of(SAM)))
                .build();

        assertThatThrownBy(() -> engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                        .year(YEAR)
                        .incomes(Map.of(SAM, sam))
                        .policy(PersonalTaxPolicy.builder()
                                .pensionSplit(PensionSplitting.NOT_ELECTED)
                                .build())
                        .couple(false)
                        .dependants(List.of(child))
                        .inflation(INFLATION)
                        .build()))
                .isInstanceOf(FinalReturnClaimsPastEntitlement.class)
                .satisfies(e -> assertThat(((FinalReturnClaimsPastEntitlement) e).violations())
                        .extracting(v -> v.field().path())
                        .contains("finalReturnClaims.disabilityAmountTransferredFromDependant"));
    }

    /**
     * Two deceased spouses both electing s. 70(2) with open {@code finalReturnClaims} produce all cross-combinations
     * even when {@code HouseholdClaims.validOptions} has a single option: each one's six ways before the convention's,
     * as {@link #finalReturnClaimsChosenForTheLeastTax}'s, crossed, thirty-six, and the full cross-product of each
     * one's convention ways ({@code NONE_GIVEN}, {@code MEDICAL_ON_SEPARATE_RETURN}) beside each other and the other's
     * rest, eight more (thirty-six plus eight, forty-four).
     */
    @Test
    void twoDeceasedSpousesOpenFinalReturnClaimsProduceCrossCombinations() {
        var alexBase = deceased("22000", "30000", true, null, Money.of(8_000));
        var alex = alexBase.toBuilder()
                .credits(alexBase.credits().toBuilder()
                        .disability(true)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(ALEX)
                                .amount(Money.of(8_000))
                                .build()))
                        .build())
                .elections(alexBase.elections().toBuilder()
                        .splitPensionAmount(Money.ZERO)
                        .build())
                .build();
        var samBase = deceased("22000", "30000", true, null, Money.of(8_000));
        var sam = samBase.toBuilder()
                .credits(samBase.credits().toBuilder().disability(true).build())
                .elections(samBase.elections().toBuilder()
                        .splitPensionAmount(Money.ZERO)
                        .build())
                .build();
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.put(ALEX, alex);
        incomes.put(SAM, sam);
        var year = year(incomes, PensionSplitting.NOT_ELECTED, true);
        var options = pure.finalReturnClaimOptions(
                year, pure.choosing(ElectingPersonalTaxEngine.RULES).unclaimed(year));
        assertThat(options).hasSize(44);
        assertThat(households(engine, incomes, PensionSplitting.NOT_ELECTED)).isNotNull();
    }

    /**
     * {@code LEAST_TAX}: a dip narrower than a twentieth of the range is the least. Alex at $78,750 and Sam at
     * $65,250, in the same brackets, leave the couple's tax flat as the split moves, but for Ontario's health premium:
     * Alex's falls $150 as his income passes down through its ramp from $72,600 to $72,000 (a split of $6,150 to
     * $6,750), and Sam's rises $150 as hers passes up through the same ramp (a split of $6,750 to $7,350): the least,
     * about $150 lower, is at a split of $6,750, all of the dip between two points of a grid of $1,500 (a twentieth of
     * Alex's $30,000).
     */
    @Test
    void leastTaxSplitFindsADipBetweenTheGridsPoints() {
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.put(
                ALEX,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(70)
                        .lines(T1Income.builder()
                                .pensionIncome(Money.of(60_000))
                                .interestAndInvestmentIncome(Money.of(18_750))
                                .build())
                        .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                                .eligible(Money.of(60_000))
                                .qualified(Money.of(60_000))
                                .build())
                        .build());
        incomes.put(
                SAM,
                TaxpayerIncome.builder()
                        .province(Province.ON)
                        .age(70)
                        .lines(T1Income.builder()
                                .pensionIncome(Money.of(10_000))
                                .interestAndInvestmentIncome(Money.of(55_250))
                                .build())
                        .pension(TaxpayerIncome.Pension.NONE.toBuilder()
                                .eligible(Money.of(10_000))
                                .qualified(Money.of(10_000))
                                .build())
                        .build());

        Money chosen = total(households(engine, incomes, PensionSplitting.LEAST_TAX));

        Money atTheDip = total(withExplicitSplit(incomes, Money.of(6_750)));
        assertThat(atTheDip)
                .isLessThan(total(withExplicitSplit(incomes, Money.ZERO)).minus(Money.of(100)));
        assertThat(chosen).isLessThanOrEqualTo(atTheDip.plus(margin()));
    }

    /** The search's margin for a couple in Ontario, rounded up to the cent. */
    private Money margin() {
        return PensionSplitSearch.margin(pure.lineNoise(Province.ON).times(2))
                .toMoney(Money.CENT, RoundingMode.CEILING);
    }

    private PersonalTaxEngine.Household withExplicitSplit(Map<PersonId, TaxpayerIncome> incomes, Money alexSplit) {
        var explicit = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var alex = requireNonNull(incomes.get(ALEX));
        explicit.put(
                ALEX,
                alex.toBuilder()
                        .elections(alex.elections().toBuilder()
                                .splitPensionAmount(alexSplit)
                                .build())
                        .build());
        var sam = requireNonNull(incomes.get(SAM));
        explicit.put(
                SAM,
                sam.toBuilder()
                        .elections(sam.elections().toBuilder()
                                .splitPensionAmount(Money.ZERO)
                                .build())
                        .build());
        return households(engine, explicit, PensionSplitting.LEAST_TAX);
    }

    private static PersonalTaxEngine.Household households(
            PersonalTaxEngine engine, Map<PersonId, TaxpayerIncome> incomes, PensionSplitting splitting) {
        return engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .incomes(incomes)
                .policy(PersonalTaxPolicy.builder().pensionSplit(splitting).build())
                .couple(true)
                .inflation(INFLATION)
                .build());
    }
}
