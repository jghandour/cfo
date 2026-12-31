package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.ClaimedDependant;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Picks which spouse in a couple pays their reassignable medical expenses so the household's combined tax less
 * refundable medical expense supplement (ITA ss. 118.2, 122.51) is least. Keeps the original paying-account assignment
 * on a tie.
 */
final class MedicalExpenseOptimizer {

    private MedicalExpenseOptimizer() {}

    @Builder(toBuilder = true)
    record Choice(
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medicalByPatient,
            PersonalTaxEngine.Household household) {

        Choice {
            medicalByPatient = copyOf(medicalByPatient);
            requireNonNull(household);
        }
    }

    static Choice optimize(
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> raw,
            Set<PersonId> aliveSpouses,
            List<ClaimedDependant> dependants,
            @Nullable PersonId preferredPayer,
            Function<Map<PersonId, List<PersonalTaxRequest.MedicalExpense>>, PersonalTaxEngine.Household> evaluate,
            java.util.function.BiFunction<
                            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>>,
                            PersonalTaxEngine.ElectedSplit,
                            PersonalTaxEngine.Household>
                    evaluateFixedSplit) {
        if (raw.isEmpty() || aliveSpouses.size() != 2) {
            return Choice.builder()
                    .medicalByPatient(raw)
                    .household(evaluate.apply(raw))
                    .build();
        }
        var spouseList = List.copyOf(aliveSpouses);
        PersonId first =
                preferredPayer != null && aliveSpouses.contains(preferredPayer) ? preferredPayer : spouseList.get(0);
        PersonId second = first.equals(spouseList.get(0)) ? spouseList.get(1) : spouseList.get(0);
        var reassignable = reassignablePatients(raw, aliveSpouses, dependants);
        if (reassignable.isEmpty()) {
            return Choice.builder()
                    .medicalByPatient(raw)
                    .household(evaluate.apply(raw))
                    .build();
        }
        boolean attendantCap = hasAttendantCareCap(raw, reassignable);
        var firstCandidate = reassignAll(raw, reassignable, first, null);
        var firstHousehold = evaluate.apply(firstCandidate);
        if (!attendantCap && dominates(firstHousehold, first, second)) {
            return Choice.builder()
                    .medicalByPatient(firstCandidate)
                    .household(firstHousehold)
                    .build();
        }
        var electedSplit = electedSplitOf(firstHousehold);
        var candidates = new ArrayList<Map<PersonId, List<PersonalTaxRequest.MedicalExpense>>>();
        candidates.add(firstCandidate);
        addUnique(candidates, reassignAll(raw, reassignable, second, null));
        if (attendantCap) {
            addUnique(candidates, raw);
            addUnique(candidates, reassignAll(raw, reassignable, first, second));
            addUnique(candidates, reassignAll(raw, reassignable, second, first));
        }
        Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> bestMedical = firstCandidate;
        PersonalTaxEngine.Household bestHousehold = firstHousehold;
        Money bestNet = netTax(firstHousehold);
        for (int i = 1; i < candidates.size(); i++) {
            var candidate = candidates.get(i);
            // When pension splitting is active, screen each alternative at the primary candidate's elected split
            // first so equalized-income couples skip redundant full PensionSplitSearch runs.
            if (electedSplit != null) {
                var screened = evaluateFixedSplit.apply(candidate, electedSplit);
                if (!netTax(screened).isLessThan(bestNet)) {
                    continue;
                }
            }
            var household = evaluate.apply(candidate);
            Money net = netTax(household);
            if (net.isLessThan(bestNet)) {
                bestNet = net;
                bestMedical = candidate;
                bestHousehold = household;
            }
        }
        return Choice.builder()
                .medicalByPatient(bestMedical)
                .household(bestHousehold)
                .build();
    }

    /**
     * Sufficient condition under which {@code other} cannot beat {@code primary} for ordinary (non-attendant-cap)
     * medical expenses: {@code primary} has lower-or-equal net income (lower 3% threshold), and either gets nil
     * allowable medical expenses (so {@code other} also gets nil) or uses its full federal and provincial credits with
     * no AMT, rights-or-things, provincial surtax, or s. 122.51 working-income supplement advantage on {@code other}.
     */
    private static boolean dominates(PersonalTaxEngine.Household household, PersonId primary, PersonId other) {
        var p = household.taxes().get(primary);
        var o = household.taxes().get(other);
        if (p == null || o == null || p.netIncome().isGreaterThan(o.netIncome())) {
            return false;
        }
        if (p.federalCredits().medicalExpenses().isZero()
                && p.provincial().medicalExpenseAmount().isZero()) {
            return true;
        }
        if (!p.federalTaxAfterCredits().isPositive()
                || !p.provincial().tax().isPositive()
                || isPositive(p.minimumTax())
                || isPositive(o.minimumTax())
                || isPositive(p.rightsOrThingsTax())
                || isPositive(o.rightsOrThingsTax())) {
            return false;
        }
        if (o.provincial().hasSurtax() && !p.provincial().atTopSurtaxTier()) {
            return false;
        }
        return !hasWorkingIncome(o) || hasWorkingIncome(p);
    }

    private static boolean isPositive(@Nullable Money amount) {
        return amount != null && amount.isPositive();
    }

    private static boolean hasWorkingIncome(com.jagsits.financial.personal.tax.PersonalTax tax) {
        var income = tax.income();
        return income != null
                && (income.employmentIncome().isPositive()
                        || income.netSelfEmploymentIncome().isPositive());
    }

    private static PersonalTaxEngine.@Nullable ElectedSplit electedSplitOf(PersonalTaxEngine.Household household) {
        for (var entry : household.taxes().entrySet()) {
            Money split = entry.getValue().splitPensionDeduction();
            if (split.isPositive()) {
                return PersonalTaxEngine.ElectedSplit.builder()
                        .fromId(entry.getKey())
                        .amount(split)
                        .build();
            }
        }
        return null;
    }

    private static Money netTax(PersonalTaxEngine.Household household) {
        Money total = Money.ZERO;
        for (var tax : household.taxes().values()) {
            total = total.plus(tax.everyReturnsTax()).minus(tax.paymentsDeemed().medicalExpenseSupplement());
        }
        return total;
    }

    private static Set<PersonId> reassignablePatients(
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> raw,
            Set<PersonId> aliveSpouses,
            List<ClaimedDependant> dependants) {
        var byDependant = new LinkedHashMap<PersonId, ClaimedDependant>();
        for (var d : dependants) {
            if (d.id() != null) {
                byDependant.put(d.id(), d);
            }
        }
        var result = new java.util.LinkedHashSet<PersonId>();
        for (var patientId : raw.keySet()) {
            if (aliveSpouses.contains(patientId)) {
                result.add(patientId);
                continue;
            }
            var dep = byDependant.get(patientId);
            if (dep != null && dep.claimants().containsAll(aliveSpouses)) {
                result.add(patientId);
            }
        }
        return Set.copyOf(result);
    }

    private static boolean hasAttendantCareCap(
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> raw, Set<PersonId> reassignable) {
        for (var patientId : reassignable) {
            for (var e : raw.getOrDefault(patientId, List.of())) {
                if (e.getKind() == MedicalExpenseKind.ATTENDANT_CARE_CAP
                        && e.getAmount().isPositive()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> reassignAll(
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> raw,
            Set<PersonId> reassignable,
            PersonId primary,
            @Nullable PersonId splitAttendantWith) {
        var out = new LinkedHashMap<PersonId, List<PersonalTaxRequest.MedicalExpense>>();
        raw.forEach((patientId, entries) -> {
            if (!reassignable.contains(patientId)) {
                out.put(patientId, entries);
                return;
            }
            var totals = new LinkedHashMap<MedicalExpenseKind, Money>();
            var careTotals = new LinkedHashMap<MedicalExpenseKind, Money>();
            for (var e : entries) {
                totals.merge(e.getKind(), e.getAmount(), Money::plus);
                careTotals.merge(e.getKind(), e.getCareOrSupervision(), Money::plus);
            }
            var reassigned = new ArrayList<PersonalTaxRequest.MedicalExpense>();
            totals.forEach((kind, amount) -> {
                if (splitAttendantWith != null
                        && kind == MedicalExpenseKind.ATTENDANT_CARE_CAP
                        && amount.isPositive()) {
                    var weights = new LinkedHashMap<PersonId, BigDecimal>();
                    weights.put(primary, BigDecimal.ONE);
                    weights.put(splitAttendantWith, BigDecimal.ONE);
                    amount.sharedAmong(weights).forEach((payer, share) -> {
                        if (share.isPositive()) {
                            reassigned.add(PersonalTaxRequest.MedicalExpense.builder()
                                    .payerId(payer)
                                    .amount(share)
                                    .kind(kind)
                                    .build());
                        }
                    });
                } else {
                    reassigned.add(PersonalTaxRequest.MedicalExpense.builder()
                            .payerId(primary)
                            .amount(amount)
                            .kind(kind)
                            .careOrSupervision(careTotals.getOrDefault(kind, Money.ZERO))
                            .build());
                }
            });
            out.put(patientId, List.copyOf(reassigned));
        });
        return Map.copyOf(out);
    }

    private static void addUnique(
            List<Map<PersonId, List<PersonalTaxRequest.MedicalExpense>>> list,
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> candidate) {
        if (!list.contains(candidate)) {
            list.add(candidate);
        }
    }

    private static Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> copyOf(
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> map) {
        var copy = new LinkedHashMap<PersonId, List<PersonalTaxRequest.MedicalExpense>>();
        map.forEach((k, v) -> copy.put(k, List.copyOf(v)));
        return Map.copyOf(copy);
    }
}
