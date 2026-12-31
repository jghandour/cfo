package com.jagsits.financial.common;

import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

final class DefaultTimeLimits implements TimeLimits {

    private final Undated<Holidays> federal;
    private final ByProvince<ProvincialHolidays> provinces;

    DefaultTimeLimits(Undated<Holidays> federal, List<ProvincialHolidays> provinces) {
        this.federal = federal;
        this.provinces = ByProvince.of(provinces, ProvincialHolidays::province);
    }

    @Override
    public LocalDate dueOn(LocalDate due, Jurisdiction jurisdiction) {
        return holidays(jurisdiction).dueOn(due);
    }

    @Override
    public LocalDate dueOn(LocalDate due, Jurisdiction jurisdiction, List<DayOfWeek> closed) {
        return holidays(jurisdiction).dueOn(due, closed);
    }

    @Override
    public Holidays holidays(Jurisdiction jurisdiction) {
        return read(jurisdiction).file();
    }

    @Override
    public TablesUsed tablesUsed(Jurisdiction jurisdiction) {
        return read(jurisdiction).used();
    }

    private Undated<Holidays> read(Jurisdiction jurisdiction) {
        return jurisdiction.findProvince().map(p -> provinces.get(p).holidays()).orElse(federal);
    }
}
