package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Computes per-payer medical expense totals for both federal (ITA s. 118.2(1): B line 33099 and D line 33199) and each
 * taxpayer's province, holding each payer's attendant care for a patient to that payer's own s. 118.2(2)(b.1) limit
 * ("the individual" is the payer; $20,000 where the payer dies in the year), the payer's entries in request order, plus federal s. 118.2 care/supervision expenses for under-18 patients (ITA s. 118.3(1) C(a)(ii)(A)).
 */
final class MedicalExpenses {

    private MedicalExpenses() {}

    @Builder
    record Summary(
            Map<PersonId, TaxpayerIncome.MedicalAmounts> federal,
            Map<PersonId, TaxpayerIncome.MedicalAmounts> provincial,
            Map<PersonId, Money> taxpayerCare,
            List<Money> dependantCare) {

        Summary {
            federal = Maps.copyOf(federal);
            provincial = Maps.copyOf(provincial);
            taxpayerCare = Maps.copyOf(taxpayerCare);
            dependantCare = List.copyOf(dependantCare);
        }

        static final Summary NONE = Summary.builder()
                .federal(Map.of())
                .provincial(Map.of())
                .taxpayerCare(Map.of())
                .dependantCare(List.of())
                .build();

        TaxpayerIncome.MedicalAmounts federalFor(PersonId id) {
            return federal.getOrDefault(id, TaxpayerIncome.MedicalAmounts.NONE);
        }

        TaxpayerIncome.MedicalAmounts provincialFor(PersonId id) {
            return provincial.getOrDefault(id, TaxpayerIncome.MedicalAmounts.NONE);
        }

        Money taxpayerCareFor(PersonId id) {
            return taxpayerCare.getOrDefault(id, Money.ZERO);
        }

        Money dependantCareFor(int index) {
            return index < dependantCare.size() ? dependantCare.get(index) : Money.ZERO;
        }
    }

    static Summary compute(
            TaxTables federal,
            Map<PersonId, TaxTables> provincial,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants) {
        boolean any = false;
        for (var income : incomes.values()) {
            if (!income.credits().medicalExpenses().isEmpty()) {
                any = true;
                break;
            }
        }
        if (!any) {
            for (int i = 0; i < dependants.size(); i++) {
                if (!dependants.get(i).medicalExpenses().isEmpty()) {
                    any = true;
                    break;
                }
            }
        }
        if (!any) {
            return Summary.NONE;
        }
        var ids = List.copyOf(incomes.keySet());
        var fedB = new LinkedHashMap<PersonId, Money>();
        var fedD = new LinkedHashMap<PersonId, Money>();
        var provB = new LinkedHashMap<PersonId, Money>();
        var provD = new LinkedHashMap<PersonId, Money>();
        var taxpayerCare = new LinkedHashMap<PersonId, Money>();
        var dependantCare = new ArrayList<Money>(Collections.nCopies(dependants.size(), Money.ZERO));
        int underAge = federal.getCredits().getDisabilitySupplement().getUnderAge();
        int adultFromAge = federal.getCredits().getCaregiver().getAdultFromAge();
        var fedCredits = federal.getCredits();
        var accumulator = new PatientAccumulator(fedCredits, provincial, incomes, ids);

        for (var id : ids) {
            var income = getRequired(incomes, id);
            var expenses = income.credits().medicalExpenses();
            if (!expenses.isEmpty()) {
                var allowed = couple ? ids : List.of(id);
                Money care = accumulator.accumulate(expenses, allowed, income.age() < underAge, fedB, provB);
                if (care.isPositive()) {
                    taxpayerCare.put(id, care);
                }
            }
        }

        for (int j = 0; j < dependants.size(); j++) {
            var d = dependants.get(j);
            if (d.medicalExpenses().isEmpty()) {
                continue;
            }
            var allowed = new ArrayList<PersonId>(ids.size());
            for (var id : ids) {
                if (d.claimants().contains(id)) {
                    allowed.add(id);
                }
            }
            if (allowed.isEmpty()) {
                continue;
            }
            boolean inB = d.age() < adultFromAge && d.type().isChild();
            if (inB) {
                Money care = accumulator.accumulate(d.medicalExpenses(), allowed, d.age() < underAge, fedB, provB);
                dependantCare.set(j, care);
            } else {
                var depFed = new LinkedHashMap<PersonId, Money>();
                var depProv = new LinkedHashMap<PersonId, Money>();
                Money care = accumulator.accumulate(d.medicalExpenses(), allowed, d.age() < underAge, depFed, depProv);
                dependantCare.set(j, care);
                Money depNet = d.netIncome().atLeastZero();
                Money fedFloor = fedCredits
                        .getMedicalExpenseThreshold()
                        .min(depNet.times(fedCredits.getMedicalExpenseIncomeRate())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                for (var payer : allowed) {
                    Money f = depFed.getOrDefault(payer, Money.ZERO);
                    if (f.isPositive()) {
                        fedD.merge(payer, f.minus(fedFloor).atLeastZero(), Money::plus);
                    }
                    Money p = depProv.getOrDefault(payer, Money.ZERO);
                    if (p.isPositive()) {
                        var pc = getRequired(provincial, payer).getCredits();
                        Money provFloor = pc.getMedicalExpenseThreshold()
                                .min(depNet.times(pc.getMedicalExpenseIncomeRate())
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                        Money allowable = p.minus(provFloor).atLeastZero();
                        if (pc.getMedicalDependantCap() != null) {
                            allowable = allowable.min(pc.getMedicalDependantCap());
                        }
                        provD.merge(payer, allowable, Money::plus);
                    }
                }
            }
        }

        var federalOut = new LinkedHashMap<PersonId, TaxpayerIncome.MedicalAmounts>();
        var provincialOut = new LinkedHashMap<PersonId, TaxpayerIncome.MedicalAmounts>();
        for (var id : ids) {
            federalOut.put(
                    id,
                    TaxpayerIncome.MedicalAmounts.builder()
                            .selfAndChildren(fedB.getOrDefault(id, Money.ZERO))
                            .otherDependants(fedD.getOrDefault(id, Money.ZERO))
                            .build());
            provincialOut.put(
                    id,
                    TaxpayerIncome.MedicalAmounts.builder()
                            .selfAndChildren(provB.getOrDefault(id, Money.ZERO))
                            .otherDependants(provD.getOrDefault(id, Money.ZERO))
                            .build());
        }
        return Summary.builder()
                .federal(federalOut)
                .provincial(provincialOut)
                .taxpayerCare(taxpayerCare)
                .dependantCare(dependantCare)
                .build();
    }

    @RequiredArgsConstructor
    private static final class PatientAccumulator {

        private final TaxTables.Credits fedCredits;
        private final Map<PersonId, TaxTables> provincial;
        private final Map<PersonId, TaxpayerIncome> incomes;
        private final List<PersonId> ids;

        Money accumulate(
                List<PersonalTaxRequest.MedicalExpense> entries,
                List<PersonId> allowed,
                boolean trackCare,
                Map<PersonId, Money> fedTarget,
                Map<PersonId, Money> provTarget) {
            Money care = Money.ZERO;
            for (var payer : ids) {
                if (!allowed.contains(payer)) {
                    continue;
                }
                boolean dies = getRequired(incomes, payer).status().diesThisYear();
                Money fedCap =
                        dies ? fedCredits.getMedicalAttendantCareDeathCap() : fedCredits.getMedicalAttendantCareCap();
                var provCredits = getRequired(provincial, payer).getCredits();
                Money provCap =
                        dies ? provCredits.getMedicalAttendantCareDeathCap() : provCredits.getMedicalAttendantCareCap();
                Money fedUsedB1 = Money.ZERO;
                Money provUsedB1 = Money.ZERO;
                for (int i = 0; i < entries.size(); i++) {
                    var e = entries.get(i);
                    if (!payer.equals(e.getPayerId())) {
                        continue;
                    }
                    Money fedAllowed;
                    Money provAllowed;
                    if (e.getKind() == MedicalExpenseKind.ATTENDANT_CARE_CAP) {
                        fedAllowed = e.getAmount().min(fedCap.minus(fedUsedB1).atLeastZero());
                        fedUsedB1 = fedUsedB1.plus(fedAllowed);
                        provAllowed =
                                e.getAmount().min(provCap.minus(provUsedB1).atLeastZero());
                        provUsedB1 = provUsedB1.plus(provAllowed);
                    } else {
                        fedAllowed = e.getAmount();
                        provAllowed = e.getAmount();
                    }
                    fedTarget.merge(payer, fedAllowed, Money::plus);
                    provTarget.merge(payer, provAllowed, Money::plus);
                    if (trackCare) {
                        care = care.plus(
                                e.getKind() == MedicalExpenseKind.OTHER ? e.getCareOrSupervision() : fedAllowed);
                    }
                }
            }
            return care;
        }
    }
}
