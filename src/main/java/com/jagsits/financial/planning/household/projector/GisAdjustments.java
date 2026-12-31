package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What the calculator adjusts once a base year's income is determined (its request's paid) and what is still to be
 * recovered out of later payments (its request's recovering): the province's top-up paid on a person's own statement
 * of estimated income for a year not yet run when it was filed, kept past the year; and the months paid on a base
 * year's return, kept until the year's end in case a rework reassesses it (OAS Act s. 18, 37(1)). One a projection.
 */
final class GisAdjustments {

    /** Each person's months of the latest July-to-December half paid on its base year's returns, by request. */
    private final Map<PersonId, List<OnBaseYear>> onBaseYear = new HashMap<>();

    private final Map<PersonId, Map<Year, Federal>> found = new HashMap<>();
    private final Map<PersonId, Money> federalRecovering = new HashMap<>();
    private final Map<PersonId, Federal> federalOwed = new LinkedHashMap<>();

    /**
     * What a month of the payment period's July-to-December half paid on the request, whose base year a rework the
     * year's end knows may reassess; an earlier half's no longer kept.
     */
    @SuppressWarnings("ReferenceEquality") // the same request asked again, not an equal one of another month
    void paidOnBaseYear(PersonId id, GisRequest request, GisRequest.PaidMonth paid) {
        var kept = onBaseYear.computeIfAbsent(id, _ -> new ArrayList<>());
        if (!kept.isEmpty()
                && Year.from(kept.getFirst().months().getFirst().getMonth()).getValue()
                        != paid.getMonth().getYear()) {
            kept.clear();
        }
        if (kept.isEmpty() || kept.getLast().request() != request) {
            kept.add(OnBaseYear.builder()
                    .request(request)
                    .months(new ArrayList<>())
                    .build());
        }
        kept.getLast().months().add(paid);
    }

    /** The months of the year's July-to-December half paid on the person's base year's returns, by request. */
    List<OnBaseYear> paidOnBaseYear(PersonId id, Year year) {
        var kept = onBaseYear.getOrDefault(id, List.of());
        return kept.isEmpty()
                        || Year.from(kept.getFirst().months().getFirst().getMonth())
                                .equals(year)
                ? kept
                : List.of();
    }

    /**
     * What the base year's reassessment adjusts federally: what is recovered out of later payments (s. 18(a), 37(1)),
     * and what is paid (s. 18(b)) with the next payment, each net of what an earlier rework of the same base year
     * found.
     */
    void found(PersonId id, Year baseYear, Federal adjustment) {
        var earlier = found.computeIfAbsent(id, _ -> new HashMap<>()).put(baseYear, adjustment);
        var more = earlier == null ? adjustment : adjustment.minus(earlier);
        if (!more.recovered().isZero()) {
            federalRecovering.merge(id, more.recovered(), Money::plus);
        }
        var shortfall = more.toBuilder().recovered(Money.ZERO).build();
        if (!shortfall.isNone()) {
            federalOwed.merge(id, shortfall, Federal::plus);
        }
    }

    private final Map<PersonId, Map<Year, ProvincialGisSupplement.Adjustment>> foundProvincially = new HashMap<>();

    /**
     * What the base year's reassessment adjusts of the province's top-up: what is paid with the next payment and what
     * is recovered out of later top-ups, by the province's Act's limits, each net of what an earlier rework of the same
     * base year found.
     */
    void foundProvincially(PersonId id, Year baseYear, ProvincialGisSupplement.Adjustment adjustment) {
        var earlier =
                foundProvincially.computeIfAbsent(id, _ -> new HashMap<>()).put(baseYear, adjustment);
        Money payment = adjustment.payment();
        Money recovery = adjustment.recovery();
        if (earlier != null) {
            payment = payment.minus(earlier.payment());
            recovery = recovery.minus(earlier.recovery());
        }
        owe(id, payment);
        if (recovery.isPositive()) {
            recover(id, adjustment.toBuilder().recovery(recovery).build());
        }
    }

    /**
     * What each still owes of a federal recovery (OAS Act s. 37(2)) less what is still owed to them (s. 18(b)), none of
     * either kept: once the household's last year is settled, the estates'.
     */
    Map<PersonId, Money> takeFederalDebts() {
        var debts = new LinkedHashMap<PersonId, Money>(federalRecovering);
        federalOwed.forEach((id, owed) ->
                debts.merge(id, owed.supplement().plus(owed.allowance()).negate(), Money::plus));
        federalRecovering.clear();
        federalOwed.clear();
        return debts;
    }

    /** Whether anything federal is still to be recovered or paid. */
    boolean federalDue() {
        return !federalRecovering.isEmpty() || !federalOwed.isEmpty();
    }

    /** The federal shortfall owed to whoever the test takes (s. 18(b)), no longer kept. */
    Map<PersonId, Federal> takeFederalOwed(Predicate<PersonId> whose) {
        var taken = new LinkedHashMap<PersonId, Federal>();
        federalOwed.entrySet().removeIf(e -> {
            if (!whose.test(e.getKey())) {
                return false;
            }
            taken.put(e.getKey(), e.getValue());
            return true;
        });
        return taken;
    }

    private final Map<Filing, Map<YearMonth, GisRequest.PaidMonth>> shown = new LinkedHashMap<>();
    private final Map<PersonId, List<GisRequest.ProvincialRecovery>> recoveries = new HashMap<>();
    private final Map<PersonId, Money> owed = new LinkedHashMap<>();

    /** What the province owes the person, paid with the next payment. */
    void owe(PersonId id, Money amount) {
        if (amount.isPositive()) {
            owed.merge(id, amount, Money::plus);
        }
    }

    private final Map<PersonId, Money> owedToEstates = new LinkedHashMap<>();

    /** What the province owes an estate, paid with the next payment. */
    void oweEstate(PersonId id, Money amount) {
        owedToEstates.merge(id, amount, Money::plus);
    }

    /** What is owed to estates, no longer kept. */
    Map<PersonId, Money> takeEstatesOwed() {
        var taken = new LinkedHashMap<>(owedToEstates);
        owedToEstates.clear();
        return taken;
    }

    /** What is owed to whoever the test takes, no longer kept. */
    Map<PersonId, Money> takeOwed(Predicate<PersonId> whose) {
        var taken = new LinkedHashMap<PersonId, Money>();
        owed.entrySet().removeIf(e -> {
            if (!whose.test(e.getKey())) {
                return false;
            }
            taken.put(e.getKey(), e.getValue());
            return true;
        });
        return taken;
    }

    /** Whether anything estimated the year, or anything is still owed. */
    boolean due(Year year) {
        return !owed.isEmpty()
                || shown.keySet().stream().anyMatch(f -> f.estimated().equals(year));
    }

    /** What was paid for the month on the filing's statement. */
    void paid(Filing filing, GisRequest.PaidMonth paid) {
        shown.computeIfAbsent(filing, _ -> new LinkedHashMap<>()).put(paid.getMonth(), paid);
    }

    /** The filings whose statements estimated the year, each with what it paid by month, no longer kept. */
    Map<Filing, Map<YearMonth, GisRequest.PaidMonth>> estimating(Year year) {
        var due = new LinkedHashMap<Filing, Map<YearMonth, GisRequest.PaidMonth>>();
        var each = shown.entrySet().iterator();
        while (each.hasNext()) {
            var entry = each.next();
            if (entry.getKey().estimated().equals(year)) {
                due.put(entry.getKey(), entry.getValue());
                each.remove();
            }
        }
        return due;
    }

    /** What the province's adjustment recovers out of the person's top-up after, to be withheld by the calculator. */
    void recover(PersonId id, ProvincialGisSupplement.Adjustment adjustment) {
        recoveries
                .computeIfAbsent(id, _ -> new ArrayList<>())
                .add(GisRequest.ProvincialRecovery.builder()
                        .amount(adjustment.recovery())
                        .deductionBy(adjustment.firstDeductionBy())
                        .build());
    }

    /**
     * What is still to be recovered as of the month, as the month's request takes it: the federal (OAS Act s. 18(a),
     * 37(2.1)) out of any of its payments; the province's recoveries, oldest first, each out of what its top-up has
     * left, one that may no longer be withheld by the province's Act dropped. None, nothing.
     */
    GisRequest.@Nullable Recovering recovering(PersonId id, YearMonth month, ProvincialGisSupplement province) {
        var owed = recoveries.get(id);
        if (owed != null) {
            boolean goesOn = province.recoveryContinuesOnceBegun();
            owed.removeIf(r -> !r.withheldIn(month, goesOn));
        }
        Money federal = federalRecovering.getOrDefault(id, Money.ZERO);
        if (!federal.isPositive() && (owed == null || owed.isEmpty())) {
            return null;
        }
        return GisRequest.Recovering.builder()
                .federal(federal)
                .provincial(owed == null ? List.of() : List.copyOf(owed))
                .build();
    }

    /**
     * What the month's payment withheld: of the federal recovery, and of the province's, oldest first among those the
     * month could take ({@link #recovering}), as the calculator takes them.
     */
    void withheld(PersonId id, YearMonth month, ProvincialGisSupplement province, GisCalculator.Withheld withheld) {
        Money federal = withheld.supplement().plus(withheld.allowance()).plus(withheld.pension());
        if (federal.isPositive()) {
            federalRecovering.computeIfPresent(id, (_, left) -> {
                Money rest = left.minus(federal);
                return rest.isPositive() ? rest : null;
            });
        }
        Money amount = withheld.provincialSupplement();
        var owed = recoveries.get(id);
        if (owed == null || !amount.isPositive()) {
            return;
        }
        boolean goesOn = province.recoveryContinuesOnceBegun();
        for (int i = 0; i < owed.size() && amount.isPositive(); i++) {
            var r = owed.get(i);
            if (r.withheldIn(month, goesOn)) {
                Money taken = amount.min(r.getAmount());
                amount = amount.minus(taken);
                owed.set(i, r.withAmount(r.getAmount().minus(taken)).withBegun(true));
            }
        }
        owed.removeIf(r -> !r.getAmount().isPositive());
    }

    /**
     * What each person the test takes (one who has died) still owes of a federal recovery, a debt due (OAS Act s.
     * 37(2)) their estate's, and what is still owed to them (s. 18(b)), each no longer kept: what is owed to them is set
     * off against the debt (s. 37(2.1): "payable ... to the person's estate"), the supplement's first, so one of the
     * two is left.
     */
    Map<PersonId, EstateSettled> takeEstates(Predicate<PersonId> whose) {
        var settled = new LinkedHashMap<PersonId, EstateSettled>();
        var owedThem = takeFederalOwed(whose);
        var debts = new LinkedHashMap<PersonId, Money>();
        federalRecovering.entrySet().removeIf(e -> {
            if (!whose.test(e.getKey())) {
                return false;
            }
            debts.put(e.getKey(), e.getValue());
            return true;
        });
        var ids = new LinkedHashSet<>(debts.keySet());
        ids.addAll(owedThem.keySet());
        for (var id : ids) {
            Money debt = debts.getOrDefault(id, Money.ZERO);
            var owed = owedThem.getOrDefault(id, Federal.NONE);
            Money supplement = owed.supplement().atLeastZero();
            Money fromSupplement = supplement.min(debt);
            debt = debt.minus(fromSupplement);
            Money allowance = owed.allowance().atLeastZero();
            Money fromAllowance = allowance.min(debt);
            debt = debt.minus(fromAllowance);
            settled.put(
                    id,
                    EstateSettled.builder()
                            .debt(debt)
                            .supplement(supplement.minus(fromSupplement))
                            .allowance(allowance.minus(fromAllowance))
                            .build());
        }
        return settled;
    }

    /**
     * What is left once a dead person's federal debt and what is owed to them are set off.
     *
     * @param debt what the estate still owes
     * @param supplement what is still owed to the estate of the supplement
     * @param allowance what is still owed to the estate of the Allowance
     */
    @Builder
    record EstateSettled(Money debt, Money supplement, Money allowance) {
        EstateSettled {
            requireNonNull(debt);
            requireNonNull(supplement);
            requireNonNull(allowance);
        }
    }

    /** A request of a July-to-December half and the months it paid. */
    @Builder
    record OnBaseYear(
            GisRequest request,

            @SharedMutable("accumulates paid months for the same GisRequest in paidOnBaseYear")
            List<GisRequest.PaidMonth> months) {
        OnBaseYear {
            requireNonNull(request);
            requireNonNull(months);
        }
    }

    /**
     * A base year's federal adjustment.
     *
     * @param recovered what is withheld from later payments: s. 18(a)'s deduction and s. 37(1)'s excess
     * @param supplement s. 18(b)'s shortfall of the supplement, paid
     * @param allowance s. 18(b)'s (with s. 26) shortfall of the applicant's own Allowance, paid
     */
    @Builder(toBuilder = true)
    record Federal(Money recovered, Money supplement, Money allowance) {
        static final Federal NONE = Federal.builder()
                .recovered(Money.ZERO)
                .supplement(Money.ZERO)
                .allowance(Money.ZERO)
                .build();

        Federal {
            requireNonNull(recovered);
            requireNonNull(supplement);
            requireNonNull(allowance);
        }

        Federal plus(Federal other) {
            return Federal.builder()
                    .recovered(recovered.plus(other.recovered))
                    .supplement(supplement.plus(other.supplement))
                    .allowance(allowance.plus(other.allowance))
                    .build();
        }

        Federal minus(Federal other) {
            return Federal.builder()
                    .recovered(recovered.minus(other.recovered))
                    .supplement(supplement.minus(other.supplement))
                    .allowance(allowance.minus(other.allowance))
                    .build();
        }

        boolean isNone() {
            return recovered.isZero() && supplement.isZero() && allowance.isZero();
        }
    }

    /**
     * A statement filed for a half: the request it was filed with, whose applicant's own statement it is, the event,
     * and the calendar year it estimated.
     */
    @Builder(toBuilder = true)
    record Filing(
            GisRequest request,
            PersonId applicant,
            EstimatedIncomes.ProvincialEvent event,
            YearMonth half,
            Year estimated) {
        Filing {
            requireNonNull(request);
            requireNonNull(applicant);
            requireNonNull(event);
            requireNonNull(half);
            requireNonNull(estimated);
        }
    }

    Snapshot snapshot() {
        return new Snapshot(
                copyFound(found),
                new HashMap<>(federalRecovering),
                new LinkedHashMap<>(federalOwed),
                copyFoundProvincially(foundProvincially),
                copyShown(shown),
                copyRecoveries(recoveries),
                new LinkedHashMap<>(owed),
                new LinkedHashMap<>(owedToEstates),
                copyOnBaseYear(onBaseYear));
    }

    void restore(Snapshot snapshot) {
        found.clear();
        found.putAll(copyFound(snapshot.found));
        federalRecovering.clear();
        federalRecovering.putAll(snapshot.federalRecovering);
        federalOwed.clear();
        federalOwed.putAll(snapshot.federalOwed);
        foundProvincially.clear();
        foundProvincially.putAll(copyFoundProvincially(snapshot.foundProvincially));
        shown.clear();
        shown.putAll(copyShown(snapshot.shown));
        recoveries.clear();
        recoveries.putAll(copyRecoveries(snapshot.recoveries));
        owed.clear();
        owed.putAll(snapshot.owed);
        owedToEstates.clear();
        owedToEstates.putAll(snapshot.owedToEstates);
        onBaseYear.clear();
        onBaseYear.putAll(copyOnBaseYear(snapshot.onBaseYear));
    }

    private static Map<PersonId, Map<Year, Federal>> copyFound(Map<PersonId, Map<Year, Federal>> source) {
        var copy = new HashMap<PersonId, Map<Year, Federal>>(source.size());
        source.forEach((id, byYear) -> copy.put(id, new HashMap<>(byYear)));
        return copy;
    }

    private static Map<PersonId, Map<Year, ProvincialGisSupplement.Adjustment>> copyFoundProvincially(
            Map<PersonId, Map<Year, ProvincialGisSupplement.Adjustment>> source) {
        var copy = new HashMap<PersonId, Map<Year, ProvincialGisSupplement.Adjustment>>(source.size());
        source.forEach((id, byYear) -> copy.put(id, new HashMap<>(byYear)));
        return copy;
    }

    private static Map<Filing, Map<YearMonth, GisRequest.PaidMonth>> copyShown(
            Map<Filing, Map<YearMonth, GisRequest.PaidMonth>> source) {
        var copy = new LinkedHashMap<Filing, Map<YearMonth, GisRequest.PaidMonth>>(source.size());
        source.forEach((filing, byMonth) -> copy.put(filing, new LinkedHashMap<>(byMonth)));
        return copy;
    }

    private static Map<PersonId, List<GisRequest.ProvincialRecovery>> copyRecoveries(
            Map<PersonId, List<GisRequest.ProvincialRecovery>> source) {
        var copy = new HashMap<PersonId, List<GisRequest.ProvincialRecovery>>(source.size());
        source.forEach((id, list) -> copy.put(id, new ArrayList<>(list)));
        return copy;
    }

    private static Map<PersonId, List<OnBaseYear>> copyOnBaseYear(Map<PersonId, List<OnBaseYear>> source) {
        var copy = new HashMap<PersonId, List<OnBaseYear>>(source.size());
        source.forEach((id, list) -> {
            var copiedList = new ArrayList<OnBaseYear>(list.size());
            for (var item : list) {
                copiedList.add(OnBaseYear.builder()
                        .request(item.request())
                        .months(new ArrayList<>(item.months()))
                        .build());
            }
            copy.put(id, copiedList);
        });
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<PersonId, Map<Year, Federal>> found;
        private final Map<PersonId, Money> federalRecovering;
        private final Map<PersonId, Federal> federalOwed;
        private final Map<PersonId, Map<Year, ProvincialGisSupplement.Adjustment>> foundProvincially;
        private final Map<Filing, Map<YearMonth, GisRequest.PaidMonth>> shown;
        private final Map<PersonId, List<GisRequest.ProvincialRecovery>> recoveries;
        private final Map<PersonId, Money> owed;
        private final Map<PersonId, Money> owedToEstates;
        private final Map<PersonId, List<OnBaseYear>> onBaseYear;
    }
}
