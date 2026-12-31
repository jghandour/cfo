package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Each corporation's estate freeze and its payouts, and when a corporation the plan's corporations own may close. */
final class CorporationOptions {

    private CorporationOptions() {}

    static List<Offer> offers(PlanCalendar calendar, OptionAges ages) {
        var plan = calendar.normalized();
        var start = Year.from(calendar.startDate());
        var offers = new ArrayList<Offer>();
        plan.getCorporations().forEach(c -> {
            var freeze = EstateFreeze.open(c, plan, calendar);
            freeze.ifPresent(offers::add);
            if (freeze.isPresent() || c.findFreeze().isPresent()) {
                offers.add(FreezePayout.offer(c));
            }
        });
        closable(plan.getCorporations()).forEach(c -> {
            var offered = closings(calendar, c, start, ages);
            if (!offered.isEmpty()) {
                offers.add(CorporationClosing.open(
                        c.getId(),
                        offered,
                        c.findCloses()
                                .<Closing>map(
                                        d -> Closing.On.builder().closes(d).build())
                                .orElseGet(() -> Closing.Never.builder().build())));
            }
        });
        offers.addAll(SharesRolloverElection.offers(calendar));
        return offers;
    }

    /**
     * Every day a closing offered may fall on, for any corporation, in the plan's order, each once: the days that bound
     * a corporation's realizing windows besides its business's own ({@link GainsOptions}).
     */
    static List<PlanDate> closingDays(PlanCalendar calendar, OptionAges ages) {
        var start = Year.from(calendar.startDate());
        return closable(calendar.normalized().getCorporations())
                .flatMap(c -> closings(calendar, c, start, ages).stream())
                .flatMap(c -> c.findCloses().stream())
                .distinct()
                .toList();
    }

    /** The corporations whose every shareholder is one of the plan's corporations: those a closing is offered for. */
    private static Stream<Corporation> closable(List<Corporation> corporations) {
        return corporations.stream()
                .filter(c -> !c.getShareholders().isEmpty()
                        && c.getShareholders().stream()
                                .allMatch(h -> corporations.stream()
                                        .anyMatch(o -> o.getId().equals(h.getHolderId()))));
    }

    /**
     * When a corporation the plan's corporations own may close: never (when it closes now), or at each person's
     * retirement and {@link OptionAges#beforeOasAndRrif} ages, one a year, in the plan's years, but the year it closes
     * now, and before the day an earlier death's estate winds it up, which the plan refuses a closing from
     * (EarlierEstates).
     */
    private static List<Closing> closings(PlanCalendar calendar, Corporation corporation, Year start, OptionAges ages) {
        var events = calendar.events();
        var own = events.findClosing(corporation.getId()).map(Year::from);
        var windUp = events.findDissolution(corporation.getId()).map(LifeEvents.Dissolution::day);
        Predicate<LocalDate> beforeTheWindUp =
                day -> windUp.filter(w -> !day.isBefore(w)).isEmpty();
        var years = new LinkedHashMap<Year, Closing>();
        for (var person : calendar.normalized().getTaxpayers()) {
            LocalDate retirement = events.getRetirement(person.getId());
            if (beforeTheWindUp.test(retirement)) {
                years.putIfAbsent(
                        Year.from(retirement),
                        Closing.On.builder()
                                .closes(PlanDate.Retirement.builder()
                                        .personId(person.getId())
                                        .build())
                                .build());
            }
            for (int age : ages.beforeOasAndRrif()) {
                LocalDate birthday = events.getBirthday(person.getId(), age);
                if (beforeTheWindUp.test(birthday)) {
                    years.putIfAbsent(
                            Year.from(birthday),
                            Closing.On.builder()
                                    .closes(PlanDate.Age.builder()
                                            .personId(person.getId())
                                            .age(age)
                                            .build())
                                    .build());
                }
            }
        }
        var dated = years.entrySet().stream()
                .filter(e -> !e.getKey().isBefore(start)
                        && !e.getKey().isAfter(calendar.lastYear())
                        && own.filter(e.getKey()::equals).isEmpty())
                .map(Map.Entry::getValue);
        return Stream.concat(own.isPresent() ? Stream.of(Closing.Never.builder().build()) : Stream.empty(), dated)
                .toList();
    }
}
