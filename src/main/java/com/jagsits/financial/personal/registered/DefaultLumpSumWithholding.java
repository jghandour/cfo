package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

final class DefaultLumpSumWithholding implements LumpSumWithholding {

    private final RrspRules federal;
    private final ByProvince<ProvincialLumpSumWithholding> provinces;
    /** Each province's, worked out once from the tables. */
    // IdentityHashMapUsage: keyed by the province's strategy bean, each looked up by the very bean it was put with.
    @SuppressWarnings("IdentityHashMapUsage")
    private final Map<ProvincialLumpSumWithholding, WithholdingSchedule> schedules = new IdentityHashMap<>();

    DefaultLumpSumWithholding(RrspRules federal, ByProvince<ProvincialLumpSumWithholding> provinces) {
        this.federal = federal;
        this.provinces = provinces;
        provinces.all().forEach(province -> schedules.put(province, schedule(province)));
    }

    @Override
    public WithholdingSchedule schedule(Province province) {
        return getRequired(schedules, provinces.get(province));
    }

    @Override
    public TablesUsed tablesUsed(Province province) {
        return federal.tablesUsed().plus(provinces.get(province).tablesUsed());
    }

    @Override
    public TablesUsed tablesUsed() {
        return provinces.all().stream()
                .map(ProvincialLumpSumWithholding::tablesUsed)
                .reduce(federal.tablesUsed(), TablesUsed::plus);
    }

    /** Each tier where the federal or the province's rate changes, with the two rates together on all of a payment. */
    private WithholdingSchedule schedule(ProvincialLumpSumWithholding province) {
        var limits = new TreeSet<>(federal.withholdingTierLimits());
        limits.addAll(province.tierLimits());
        var rates = new ArrayList<Rate>();
        limits.forEach(limit -> rates.add(rate(province, limit)));
        rates.add(
                rate(province, limits.isEmpty() ? Money.ZERO : limits.getLast().plus(Money.CENT)));
        return WithholdingSchedule.builder()
                .limits(List.copyOf(limits))
                .rates(rates)
                .build();
    }

    private Rate rate(ProvincialLumpSumWithholding province, Money amount) {
        return federal.withholdingRate(amount).plus(province.rate(amount));
    }
}
