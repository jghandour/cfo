package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.household.projector.DependantBookedIncome;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Timeline;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The household's returns' stale-key guard: kept by the year and the incomes, and dropped for a year whose medical
 * expenses or donations change, so each set of incomes, each change of the year's expenses and the next year once the
 * first is committed, asked for after the others filled the cache, is taxed as it is with nothing kept (the cache once
 * missed medical expenses and donations).
 */
class HouseholdTaxTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final Year FIRST = Year.of(2026);
    private static final Year SECOND = Year.of(2027);
    private static final Year THIRD = Year.of(2028);
    private static final PersonId CHILD = PersonId.of("child");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PersonalTaxEngine taxEngine = PlanningTestUtils.personalTaxEngine();
    private final PersonalTaxCalculator personalTaxCalculator = PlanningTestUtils.personalTaxCalculator();
    private final PersonalTaxRules taxRules = PlanningTestUtils.personalTaxRules();

    @Test
    void eachYearIncomeAndYearsExpensesIsTaxedAsWithNothingKept() {
        var plan = Json.mapper()
                .readValue(
                        Path.of("src/test/resources/scenarios/projections/household/couple-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var calendar = engine.calendar(plan);
        var low = Map.of(ALEX, payAndOtherIncome(60_000));
        var high = Map.of(ALEX, payAndOtherIncome(90_000));
        var medical = Map.of(
                ALEX,
                List.of(PersonalTaxRequest.MedicalExpense.builder()
                        .payerId(ALEX)
                        .amount(Money.of(6_000))
                        .build()));
        List<Consumer<HouseholdTax>> steps = List.of(
                tax -> tax.paid(FIRST, Map.of(), Money.ZERO, Map.of(), Map.of()),
                tax -> tax.paid(FIRST, medical, Money.ZERO, Map.of(), Map.of()),
                tax -> tax.paid(FIRST, medical, Money.of(2_000), Map.of(), Map.of()),
                tax -> tax.addSplit(FIRST, ALEX, SplitDividends.of(Money.ZERO, Money.ZERO, Money.of(2_000))),
                tax -> tax.commit(FIRST, low));
        var kept = householdTax(calendar);
        Map<PersonId, PersonalTax> before = Map.of();
        for (int i = 0; i < steps.size(); i++) {
            steps.get(i).accept(kept);
            var fresh = householdTax(calendar);
            steps.subList(0, i + 1).forEach(step -> step.accept(fresh));
            var year = i < steps.size() - 1 ? FIRST : SECOND;
            for (var income : List.of(low, high)) {
                assertThat(kept.of(year, income))
                        .as("%s %s after step %s", year, income, i)
                        .isEqualTo(fresh.of(year, income));
            }
            assertThat(kept.of(year, low))
                    .as("after step %s", i)
                    .isNotEqualTo(before)
                    .isNotEqualTo(kept.of(year, high));
            before = kept.of(year, low);
        }
    }

    /**
     * A final return's gifts carried back stay through a later rework of the year of death (a survivor's loss, a
     * superficial loss): the year before's claim as reassessed and every claim of the year of death as first chosen
     * are held, so the gifts that went back are claimed once.
     */
    @Test
    void aFinalReturnsGiftsCarriedBackAreHeldThroughARework() {
        var plan = Json.mapper()
                .readValue(
                        Path.of(
                                        "src/test/resources/scenarios/projections/estates/gifts-carried-back-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var tax = householdTax(engine.calendar(plan));
        var both = Map.of(ALEX, pay(100_000), SAM, pay(60_000));
        tax.paid(FIRST, Map.of(), Money.ZERO, Map.of(), Map.of());
        var firstYear = tax.of(FIRST, both);
        tax.commit(FIRST, both);
        tax.paid(
                SECOND,
                Map.of(),
                Money.of(100_000),
                Map.of(ALEX, Map.of(LocalDate.parse("2027-03-01"), Money.of(90_000))),
                Map.of(LocalDate.parse("2027-04-01"), Money.of(10_000)));
        var asFirstFiled = tax.of(SECOND, both);
        tax.commit(SECOND, both);

        var back = tax.giftCarryBacks(SECOND).get(ALEX);
        assertThat(back).isNotNull();
        assertThat(back.gifts().isPositive()).isTrue();
        var refiled = tax.of(SECOND, both);
        assertThat(claimed(refiled)).isEqualTo(claimed(asFirstFiled));
        // No minimum tax: the year of death's tax doesn't move, the refund is the year before's.
        assertThat(totalTax(refiled)).isEqualTo(totalTax(asFirstFiled));
        assertThat(back.refund().isPositive()).isTrue();
        assertThat(back.refund().isGreaterThan(totalTax(firstYear))).isFalse();

        var more = ReturnAmounts.NONE.withLines(
                T1Income.builder().otherIncome(Money.of(5_000)).build());
        tax.rework(SECOND, Map.of(SAM, more));
        var reworked =
                tax.of(SECOND, Map.of(ALEX, pay(100_000), SAM, pay(60_000).plus(more)));
        assertThat(claimed(reworked)).isEqualTo(claimed(asFirstFiled));
        assertThat(Money.sum(claimed(reworked).values()))
                .isLessThanOrEqualTo(Money.of(100_000).minus(back.gifts()));
    }

    /**
     * A will's gifts the year before no longer claims once a rework lowers its claim are the estate's T3's (s. 118.1(1)
     * "total charitable gifts" (c)(ii)): the year before's line 34000, held, is taken to its line 9 limit, all of its
     * net income ((a)(ii)), and what that frees is left by the year before (estateGiftsLeft), out of what the deceased
     * claimed, not back on the final return. No plan reaches it (docs/model/estates.md: a rework only adds to a
     * year's income), so the rework here is one no plan makes, a loss taking net income under the claim.
     */
    @Test
    void aWillsGiftsAYearBeforeReworkedLeavesAreTheEstates() {
        var plan = Json.mapper()
                .readValue(
                        Path.of("src/test/resources/scenarios/projections/estates/gifts-by-will-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var tax = householdTax(engine.calendar(plan), Map.of(ALEX, Money.of(100_000)));
        var first = Map.of(ALEX, pay(100_000), SAM, pay(60_000));
        tax.paid(FIRST, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.commit(FIRST, first);
        var second = Map.of(ALEX, pay(100_000), SAM, pay(60_000));
        tax.paid(SECOND, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.commit(SECOND, second);

        Money yearBefore = tax.estateGiftsClaimedInYearBefore(ALEX, SECOND);
        Money finalReturn = tax.estateGiftsDeducted(ALEX, SECOND);
        assertThat(yearBefore.isPositive()).isTrue();
        assertThat(yearBefore.plus(finalReturn)).isLessThan(Money.of(100_000));

        var loss = ReturnAmounts.NONE.withLines(
                T1Income.builder().rentalIncome(Money.of(-80_000)).build());
        tax.rework(FIRST, Map.of(ALEX, loss));

        var reassessed = tax.asReassessed(FIRST).get(ALEX);
        assertThat(reassessed).isNotNull();
        Money limit = reassessed.netIncome();
        assertThat(limit).isLessThan(yearBefore);
        assertThat(reassessed.findAllowableDonations()).contains(limit);
        assertThat(tax.estateGiftsClaimedInYearBefore(ALEX, SECOND)).isEqualTo(limit);
        // What the rework freed is the T3's: the deceased's claims fall by it, the final return's own unchanged.
        assertThat(tax.estateGiftsDeducted(ALEX, SECOND)).isEqualTo(finalReturn);
        assertThat(Money.of(100_000)
                        .minus(tax.estateGiftsClaimedInYearBefore(ALEX, SECOND))
                        .minus(tax.estateGiftsDeducted(ALEX, SECOND)))
                .isEqualTo(
                        Money.of(100_000).minus(yearBefore).minus(finalReturn).plus(yearBefore.minus(limit)));
    }

    /**
     * A loss and gifts carried back from the same year of death (the review's M2): the loss's refund, the gifts' and
     * the year of death's own change filed again add up to the change in both years' tax, nothing left out between
     * them (the year before's claims held as assessed among it).
     */
    @Test
    void aLossAndGiftsCarriedBackTogetherGiveBackTheChangeInBothYears() {
        var plan = Json.mapper()
                .readValue(
                        Path.of(
                                        "src/test/resources/scenarios/projections/estates/gifts-carried-back-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var tax = householdTax(engine.calendar(plan));
        var gains = ReturnAmounts.NONE.withLines(
                T1Income.builder().sharesGainOrLoss(Money.of(60_000)).build());
        var first = Map.of(ALEX, pay(100_000).plus(gains), SAM, pay(60_000));
        tax.paid(FIRST, Map.of(), Money.ZERO, Map.of(), Map.of());
        var firstYear = tax.of(FIRST, first);
        tax.commit(FIRST, first);
        var loss = ReturnAmounts.NONE.withLines(
                T1Income.builder().rentalIncome(Money.of(-30_000)).build());
        var second = Map.of(ALEX, loss, SAM, pay(60_000));
        tax.paid(
                SECOND,
                Map.of(),
                Money.of(100_000),
                Map.of(ALEX, Map.of(LocalDate.parse("2027-03-01"), Money.of(90_000))),
                Map.of(LocalDate.parse("2027-04-01"), Money.of(10_000)));
        var asFirstFiled = tax.of(SECOND, second);
        var losses = tax.commit(SECOND, second);

        assertThat(losses).containsKey(ALEX);
        var gifts = tax.giftCarryBacks(SECOND);
        assertThat(gifts).containsKey(ALEX);
        Money refunds = Money.sum(
                        losses.values().stream().map(LossCarryBack::refund).toList())
                .plus(Money.sum(
                        gifts.values().stream().map(GiftCarryBack::refund).toList()))
                .minus(Money.sum(tax.refiled(SECOND).values()));
        Money change = payable(firstYear)
                .plus(payable(asFirstFiled))
                .minus(payable(tax.asReassessed(FIRST)))
                .minus(payable(tax.asReassessed(SECOND)));
        assertThat(refunds).isEqualTo(change);
        // The year of death's own change, settled with its balance (Reading 8): the return filed again less as first
        // filed, the refunds the year before's alone.
        assertThat(Money.sum(tax.refiled(SECOND).values()))
                .isEqualTo(payable(tax.asReassessed(SECOND)).minus(payable(asFirstFiled)));
    }

    /**
     * A loss carried back whose loss year's own tax moves (the re-review's S-5): Sam's 2027 $20,000 net capital loss
     * goes back to 2026's $20,000 of taxable gains, where 2026's claim of its $20,000 of gifts falls from $12,675.85 to
     * $448.23; 2027 claims what it no longer does ($19,551.77 where it claimed $7,324.15), its tax $5,674.78 less. The
     * loss's refund is 2026's change alone, $305.87; 2027's fall is settled with its balance (refiled), and the refund
     * as it stands now (carryBacksNow, read again from its earlier years and what the years after them saved) is the
     * one committed, nothing repaid.
     */
    @Test
    void aLossRefundIsTheEarlierYearsChangeTheLossYearsOwnSettledWithItsBalance() {
        var plan = Json.mapper()
                .readValue(
                        Path.of(
                                        "src/test/resources/scenarios/projections/estates/gifts-carried-back-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var tax = householdTax(engine.calendar(plan));
        var gains = ReturnAmounts.NONE.withLines(
                T1Income.builder().sharesGainOrLoss(Money.of(40_000)).build());
        var first = Map.of(ALEX, ReturnAmounts.NONE, SAM, pay(50_000).plus(gains));
        tax.paid(FIRST, Map.of(), Money.of(20_000), Map.of(), Map.of(LocalDate.parse("2026-04-01"), Money.of(20_000)));
        var firstYear = tax.of(FIRST, first);
        tax.commit(FIRST, first);
        var loss = ReturnAmounts.NONE.withLines(
                T1Income.builder().sharesGainOrLoss(Money.of(-40_000)).build());
        var second = Map.of(ALEX, ReturnAmounts.NONE, SAM, pay(150_000).plus(loss));
        tax.paid(SECOND, Map.of(), Money.ZERO, Map.of(), Map.of());
        var asFirstFiled = tax.of(SECOND, second);
        var losses = tax.commit(SECOND, second);

        var back = losses.get(SAM);
        assertThat(back).isNotNull();
        Money lossYearChange = payable(tax.asReassessed(SECOND)).minus(payable(asFirstFiled));
        assertThat(lossYearChange.isNegative()).isTrue();
        assertThat(Money.sum(tax.refiled(SECOND).values())).isEqualTo(lossYearChange);
        assertThat(back.refund()).isEqualTo(payable(firstYear).minus(payable(tax.asReassessed(FIRST))));
        var now = tax.carryBacksNow(SECOND);
        assertThat(now.get(SAM)).isNotNull();
        assertThat(now.get(SAM).refund()).isEqualTo(back.refund());
        assertThat(tax.refundsRepaid(SECOND, now)).isEmpty();
    }

    /**
     * The death years decided after the run (the re-review's MUST-1, MUST-2): the last, and with corporations an earlier
     * one where someone dies whose shares no one in the plan inherits; without corporations only the last.
     */
    @Test
    void theDeathYearsDecidedAfterTheRun() {
        var plan = Json.mapper()
                .readValue(
                        Path.of(
                                        "src/test/resources/scenarios/projections/estates/gifts-carried-back-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var calendar = engine.calendar(plan);
        var normalized = calendar.normalized();
        var timeline = Timeline.of(normalized.getStartDate(), normalized.getTaxpayers());
        assertThat(HouseholdTaxFacts.decidedAfterRun(timeline, calendar.events(), false))
                .containsExactly(timeline.getLastYear());
        // Alex dies in 2027: with corporations, 2027 waits too where no one in the plan inherits Alex's shares.
        var withCorporations = HouseholdTaxFacts.decidedAfterRun(timeline, calendar.events(), true);
        assertThat(withCorporations).contains(timeline.getLastYear());
        assertThat(withCorporations.contains(SECOND))
                .isEqualTo(com.jagsits.financial.planning.shareholder.InheritedShares.heir(calendar.events(), ALEX)
                        .isEmpty());
    }

    @Test
    void dependantCarriesForwardNetCapitalAndNonCapitalLossesAcrossNonFilingYear() {
        var plan = Json.mapper()
                .readValue(
                        Path.of("src/test/resources/scenarios/projections/household/couple-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var child = Dependant.builder()
                .id(CHILD)
                .name("Child")
                .birthDate(LocalDate.parse("2000-01-01"))
                .build();
        var tax = householdTaxWithDependants(engine.calendar(plan), List.of(child));
        var parents = Map.of(ALEX, pay(60_000), SAM, pay(60_000));

        // 2026: -$10,000 capital loss ($5,000 net capital loss) + $3,000 carrying charges ($3,000 non-capital loss).
        tax.paid(FIRST, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.setDependantBookedIncome(
                FIRST,
                Map.of(
                        CHILD,
                        DependantBookedIncome.NONE.toBuilder()
                                .accountIncome(ReturnAmounts.NONE.toBuilder()
                                        .lines(T1Income.builder()
                                                .sharesGainOrLoss(Money.of(-10_000))
                                                .build())
                                        .carryingCharges(Money.of(3_000))
                                        .build())
                                .build()));
        tax.commit(FIRST, parents);

        var dep2026 = tax.dependantPersonalTaxes(FIRST).get(CHILD);
        assertThat(dep2026).isNotNull();
        assertThat(dep2026.netCapitalLosses()).containsEntry(FIRST, Money.of(5_000));
        assertThat(dep2026.nonCapitalLosses()).containsEntry(FIRST, Money.of(3_000));

        // 2027: non-filing gap year — both loss carry-forwards must still pass into 2028.
        tax.paid(SECOND, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.commit(SECOND, parents);
        assertThat(tax.dependantPersonalTaxes(SECOND)).doesNotContainKey(CHILD);

        // 2028: $30,000 other income + $10,000 capital gain ($5,000 taxable) -> deducts both 2026 losses.
        tax.paid(THIRD, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.setDependantBookedIncome(
                THIRD,
                Map.of(
                        CHILD,
                        DependantBookedIncome.NONE.toBuilder()
                                .accountIncome(ReturnAmounts.NONE.withLines(T1Income.builder()
                                        .otherIncome(Money.of(30_000))
                                        .sharesGainOrLoss(Money.of(10_000))
                                        .build()))
                                .build()));
        var dep2028 = tax.dependantPersonalTaxes(THIRD).get(CHILD);
        assertThat(dep2028).isNotNull();
        assertThat(dep2028.findNetCapitalLossDeduction()).contains(Money.of(5_000));
        assertThat(dep2028.findNonCapitalLossDeduction()).contains(Money.of(3_000));
        assertThat(dep2028.netCapitalLosses()).isEmpty();
        assertThat(dep2028.nonCapitalLosses()).isEmpty();
        assertThat(dep2028.taxableIncome()).isEqualTo(Money.of(27_000));
    }

    @Test
    void reworkingDependantSuperficialLossReassessesPriorYearAndClearsCarryForward() {
        var plan = Json.mapper()
                .readValue(
                        Path.of("src/test/resources/scenarios/projections/household/couple-survivor/request.json")
                                .toFile(),
                        ProjectionRequest.class);
        var child = Dependant.builder()
                .id(CHILD)
                .name("Child")
                .birthDate(LocalDate.parse("2000-01-01"))
                .build();
        var tax = householdTaxWithDependants(engine.calendar(plan), List.of(child));
        var parents = Map.of(ALEX, pay(60_000), SAM, pay(60_000));

        // 2026: -$10,000 capital loss -> $5,000 net capital loss carried into 2027.
        tax.paid(FIRST, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.setDependantBookedIncome(
                FIRST,
                Map.of(
                        CHILD,
                        DependantBookedIncome.NONE.toBuilder()
                                .accountIncome(ReturnAmounts.NONE.withLines(T1Income.builder()
                                        .sharesGainOrLoss(Money.of(-10_000))
                                        .build()))
                                .build()));
        tax.commit(FIRST, parents);
        assertThat(tax.dependantPersonalTaxes(FIRST).get(CHILD).netCapitalLosses())
                .containsEntry(FIRST, Money.of(5_000));

        // 2027: cross-year superficial loss denies the entire -$10,000 loss on 2026's return.
        var reassessment = tax.rework(
                FIRST,
                Map.of(
                        CHILD,
                        ReturnAmounts.NONE.withLines(T1Income.builder()
                                .sharesGainOrLoss(Money.of(10_000))
                                .build())));
        assertThat(reassessment.totalTax()).isEqualTo(Money.ZERO);
        assertThat(tax.dependantPersonalTaxes(FIRST)).doesNotContainKey(CHILD);

        // 2027 gain can no longer claim the denied 2026 loss (no double counting).
        tax.paid(SECOND, Map.of(), Money.ZERO, Map.of(), Map.of());
        tax.setDependantBookedIncome(
                SECOND,
                Map.of(
                        CHILD,
                        DependantBookedIncome.NONE.toBuilder()
                                .accountIncome(ReturnAmounts.NONE.withLines(T1Income.builder()
                                        .otherIncome(Money.of(30_000))
                                        .sharesGainOrLoss(Money.of(10_000))
                                        .build()))
                                .build()));
        var dep2027 = tax.dependantPersonalTaxes(SECOND).get(CHILD);
        assertThat(dep2027).isNotNull();
        assertThat(dep2027.findNetCapitalLossDeduction()).isEmpty();
        assertThat(dep2027.taxableIncome()).isEqualTo(Money.of(35_000));
    }

    private static Money payable(Map<PersonId, PersonalTax> taxes) {
        return Money.sum(taxes.values().stream().map(HouseholdTax::payable).toList());
    }

    private static Map<PersonId, Money> claimed(Map<PersonId, PersonalTax> taxes) {
        var claimed = new LinkedHashMap<PersonId, Money>();
        taxes.forEach((id, t) -> claimed.put(id, t.findAllowableDonations().orElse(Money.ZERO)));
        return claimed;
    }

    private static Money totalTax(Map<PersonId, PersonalTax> taxes) {
        return Money.sum(taxes.values().stream().map(PersonalTax::totalTax).toList());
    }

    private HouseholdTax householdTax(ProjectionEngine.PlanCalendar calendar) {
        return householdTax(calendar, Map.of());
    }

    private HouseholdTax householdTax(
            ProjectionEngine.PlanCalendar calendar, Map<PersonId, Money> charitableGiftsByWill) {
        return householdTax(
                calendar, charitableGiftsByWill, calendar.normalized().getDependants());
    }

    private HouseholdTax householdTaxWithDependants(
            ProjectionEngine.PlanCalendar calendar, List<Dependant> dependants) {
        return householdTax(calendar, Map.of(), dependants);
    }

    private HouseholdTax householdTax(
            ProjectionEngine.PlanCalendar calendar,
            Map<PersonId, Money> charitableGiftsByWill,
            List<Dependant> dependants) {
        var plan = calendar.normalized();
        var timeline = Timeline.of(plan.getStartDate(), plan.getTaxpayers());
        var facts = HouseholdTaxFacts.builder()
                .timeline(timeline)
                .events(calendar.events())
                .market(Market.constant(plan.getAssumptions(), timeline.getStartYear()))
                .lawChanges(LawChanges.NONE)
                .pensionSplitting(_ -> plan.getPensionIncomeSplitting())
                .dependants(dependants)
                .dependantIncomes(DependantIncomes.NONE)
                .supporters(plan.findSupporterIds().map(Set::copyOf).orElse(Set.of()))
                .charitableGiftsByWill(charitableGiftsByWill)
                .decidedAfterRun(HouseholdTaxFacts.decidedAfterRun(timeline, calendar.events(), false))
                .build();
        return new HouseholdTax(taxEngine, personalTaxCalculator, taxRules, facts, _ -> Map.of(), Map.of(), Map.of());
    }

    private static ReturnAmounts pay(long amount) {
        return ReturnAmounts.NONE.withLines(
                T1Income.builder().employmentIncome(Money.of(amount)).build());
    }

    /** With other income a split of it (TOSI) can be taken out of. */
    private static ReturnAmounts payAndOtherIncome(long pay) {
        return ReturnAmounts.NONE.withLines(T1Income.builder()
                .employmentIncome(Money.of(pay))
                .otherIncome(Money.of(5_000))
                .build());
    }
}
