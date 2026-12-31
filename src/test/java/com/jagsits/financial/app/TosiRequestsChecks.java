package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tosi.TosiCalculator;
import com.jagsits.financial.personal.tosi.TosiNormalizer;
import com.jagsits.financial.personal.tosi.TosiRequest;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.ParentRelationship;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.Trust;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The projection's own TOSI requests (DefaultTosi, what it asks the calculator for each person, corporation and year)
 * are ones the calculator's endpoint takes, and the plan's facts: the individual a taxpayer with their birth date,
 * resident in Canada at the year's end as their periods abroad have it (anyone without, resident throughout), a parent
 * resident unless the plan names parents none of whom is (a taxpayer's, none in the plan: taken as resident); their
 * source individuals plan people alive and resident at some time in the year (a minor's parent too); their hours in each corporation those the plan
 * gives for the year, else 20 where their holding is marked active in it or in a corporation holding it, directly or
 * through others (the convention), and their earlier years likewise; the plan's corporations, each carrying on a
 * business while its business income runs or, a specified investment business, every year, to its closing, its
 * services and professional facts the plan's, those actively engaged in it its holders marked active and the taxpayers
 * active in it; the spouse a taxpayer, the deceased spouse one who died by the year with the projection's day of
 * death and, for a death before it, the corporations as in their last year; each dividend nominal, from a plan
 * corporation, and inherited only from one who died before the year.
 */
class TosiRequestsChecks implements WithAssertions {

    private static final BigDecimal ACTIVE_HOURS = BigDecimal.valueOf(20);

    @Autowired
    PlanNormalizer plans;

    @Autowired
    TosiNormalizer normalizer;

    final JsonMapper json = Json.mapper();

    @NullMarked
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {

        @Bean
        static BeanPostProcessor recordingTosi() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof TosiCalculator)) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(
                            bean.getClass().getClassLoader(), new Class<?>[] {TosiCalculator.class}, (_, m, args) -> {
                                if (m.getName().equals("calculate")) {
                                    RecordedCalls.add(args[0]);
                                }
                                try {
                                    return m.invoke(bean, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
                }
            };
        }
    }

    void theProjectionAsksThePlansFacts(PlanCase plan) {
        var entered = plan.request();
        if (entered.getCorporations().isEmpty()) {
            return;
        }
        asksThePlansFacts(entered, plan.projectionTree(), plan.recorded(TosiRequest.class));
    }

    /** The TOSI requests the projection asked of a plan, against the plan's facts. */
    void asksThePlansFacts(ProjectionRequest entered, JsonNode projected, List<TosiRequest> asked) {
        var differences = new ArrayList<String>();
        new Plan(plans.normalize(entered).value(), projected).check(asked, differences);
        assertThat(differences).isEmpty();
    }

    /**
     * The plan, normalized, with the projection's deaths and closings, a corporation an earlier estate wound up closed on
     * its last row's December 31.
     */
    private final class Plan {
        private final ProjectionRequest plan;
        private final Map<PersonId, LocalDate> deaths = new HashMap<>();
        private final Map<CorporationId, LocalDate> closings = new HashMap<>();
        private final Set<PersonId> people = new HashSet<>();
        private final Set<CorporationId> corporations;

        Plan(ProjectionRequest plan, JsonNode projected) {
            this.plan = plan;
            for (var row : projected.path("summary").path("events")) {
                var event = row.path("event");
                switch (event.path("_type").asString()) {
                    case "Death" ->
                        deaths.put(
                                PersonId.of(event.path("personId").asString()),
                                LocalDate.parse(event.path("date").asString()));
                    case "CorporationClosing" ->
                        closings.put(
                                CorporationId.of(event.path("corporationId").asString()),
                                LocalDate.parse(event.path("date").asString()));
                    default -> {}
                }
            }
            // A corporation an earlier death's estate winds up has no row from the year of its January 1 wind-up: to
            // the household's records that's a closing on the December 31 before (LifeEvents.findLastDay).
            var rowed = new HashSet<String>();
            for (var year : projected.path("years")) {
                var rows = year.path("corporations");
                for (var id : rowed) {
                    if (!rows.has(id)) {
                        closings.putIfAbsent(
                                CorporationId.of(id),
                                LocalDate.of(year.path("year").asInt(), 1, 1).minusDays(1));
                    }
                }
                rows.propertyNames().forEach(rowed::add);
            }
            plan.getTaxpayers().forEach(t -> people.add(t.getId()));
            plan.getDependants().forEach(d -> people.add(d.getId()));
            corporations =
                    plan.getCorporations().stream().map(Corporation::getId).collect(Collectors.toSet());
        }

        void check(List<TosiRequest> asked, List<String> differences) {
            if (asked.isEmpty()) {
                differences.add("no TOSI request for a plan with corporations");
            }
            for (var request : asked) {
                String about = request.getIndividual().getId().value() + " " + request.getYear() + ": ";
                try {
                    var normalized = normalizer.normalize(request);
                    var written = json.writeValueAsString(normalized);
                    var sent = normalizer.normalize(json.readValue(written, TosiRequest.class));
                    if (!json.writeValueAsString(sent).equals(written) || !sameRates(normalized, sent)) {
                        differences.add(about + "changed across JSON");
                    }
                } catch (RuntimeException e) {
                    differences.add(about + "refused, " + e.getMessage());
                }
                checkRequest(request, about, differences);
            }
        }

        private static boolean sameRates(TosiRequest a, TosiRequest b) {
            return sameHoldings(a.getIndividual(), b.getIndividual())
                    && sameOptionalIndividual(a.findSpouse(), b.findSpouse())
                    && a.getOtherSpouses().size() == b.getOtherSpouses().size()
                    && IntStream.range(0, a.getOtherSpouses().size())
                            .allMatch(i -> sameHoldings(
                                    a.getOtherSpouses().get(i),
                                    b.getOtherSpouses().get(i)))
                    && sameOptionalIndividual(a.findDeceasedSpouse(), b.findDeceasedSpouse())
                    && sameCorporations(a.getCorporations(), b.getCorporations())
                    && sameCorporations(a.getDeceasedSpouseCorporations(), b.getDeceasedSpouseCorporations())
                    && sameDividends(a.getDividends(), b.getDividends());
        }

        private static boolean sameOptionalIndividual(
                Optional<TosiRequest.Individual> a, Optional<TosiRequest.Individual> b) {
            return a.isPresent() == b.isPresent() && (a.isEmpty() || sameHoldings(a.get(), b.get()));
        }

        private static boolean sameDividends(List<TosiRequest.Dividend> a, List<TosiRequest.Dividend> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!sameOptionalIndividual(
                        a.get(i).findInheritedFrom(), b.get(i).findInheritedFrom())) {
                    return false;
                }
                var da = a.get(i).getDerivedFrom();
                var db = b.get(i).getDerivedFrom();
                if (da.size() != db.size()) {
                    return false;
                }
                for (int j = 0; j < da.size(); j++) {
                    if (!da.get(j).getPart().equals(db.get(j).getPart())) {
                        return false;
                    }
                }
            }
            return true;
        }

        private static boolean sameHoldings(TosiRequest.Individual a, TosiRequest.Individual b) {
            if (a.getHoldings().size() != b.getHoldings().size()) {
                return false;
            }
            for (int i = 0; i < a.getHoldings().size(); i++) {
                var ha = a.getHoldings().get(i);
                var hb = b.getHoldings().get(i);
                if (!ha.findVotes().equals(hb.findVotes()) || !ha.findValue().equals(hb.findValue())) {
                    return false;
                }
            }
            return true;
        }

        private static boolean sameCorporations(List<TosiRequest.Corporation> a, List<TosiRequest.Corporation> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                var sa = a.get(i).getShareholders();
                var sb = b.get(i).getShareholders();
                if (sa.size() != sb.size()) {
                    return false;
                }
                for (int j = 0; j < sa.size(); j++) {
                    if (!sa.get(j).getValue().equals(sb.get(j).getValue())) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void checkRequest(TosiRequest request, String about, List<String> differences) {
            Year year = request.getYear();
            var individual = request.getIndividual();
            var person = plan.findPerson(individual.getId());
            if (person.isEmpty()) {
                differences.add(about + "not a person in the plan");
                return;
            }
            if (!individual.getBirthDate().equals(person.get().getBirthDate())) {
                differences.add(about + "born " + individual.getBirthDate());
            }
            if (individual.isNotResidentInCanada() == residentAtEnd(individual.getId(), year)) {
                differences.add(about + "notResidentInCanada " + individual.isNotResidentInCanada());
            }
            if (individual.isNoParentResidentInCanada() != noParentResident(individual.getId(), year)) {
                differences.add(about + "noParentResidentInCanada " + individual.isNoParentResidentInCanada());
            }
            for (var source : individual.getSourceIndividuals()) {
                if (!people.contains(source) || source.equals(individual.getId())) {
                    differences.add(about + "source individual " + source + " isn't another of the plan's people");
                } else if (!residentAtSomeTime(source, year)) {
                    differences.add(about + "source individual " + source + " not resident in " + year);
                }
            }
            checkHoldings(person.get(), individual, year, about, differences);
            checkCorporations(request.getCorporations(), year, about, differences);
            Stream.concat(request.findSpouse().stream(), request.getOtherSpouses().stream())
                    .forEach(spouse -> {
                        if (taxpayer(spouse.getId())
                                .filter(t -> t.getBirthDate().equals(spouse.getBirthDate()))
                                .isEmpty()) {
                            differences.add(about + "spouse " + spouse.getId() + " isn't the plan's taxpayer");
                        }
                    });
            var deceased = request.findDeceasedSpouse();
            deceased.ifPresent(spouse -> {
                var died = Optional.ofNullable(deaths.get(spouse.getId()));
                if (died.isEmpty()
                        || !spouse.findDeathDate().equals(died)
                        || Year.from(died.get()).isAfter(year)) {
                    differences.add(about + "deceased spouse " + spouse.getId() + " died " + spouse.findDeathDate()
                            + ", the projection's " + died);
                }
            });
            boolean lastYearBefore = deceased.flatMap(TosiRequest.Individual::findDeathDate)
                    .filter(died -> Year.from(died).isBefore(year))
                    .isPresent();
            if (lastYearBefore == request.getDeceasedSpouseCorporations().isEmpty()) {
                differences.add(about + request.getDeceasedSpouseCorporations().size()
                        + " deceased spouse's corporations, the death before the year " + lastYearBefore);
            }
            if (lastYearBefore) {
                Year last = Year.from(
                        deceased.flatMap(TosiRequest.Individual::findDeathDate).orElseThrow());
                checkCorporations(request.getDeceasedSpouseCorporations(), last, about + "deceased's ", differences);
            }
            for (var dividend : request.getDividends()) {
                if (!corporations.contains(dividend.getCorporationId())
                        || dividend.getTaxableAmount().compareTo(Money.of(1)) != 0) {
                    differences.add(about + "dividend " + dividend);
                }
                dividend.findInheritedFrom().ifPresent(from -> {
                    var died = Optional.ofNullable(deaths.get(from.getId()));
                    if (died.isEmpty()
                            || !from.findDeathDate().equals(died)
                            || !Year.from(died.get()).isBefore(year)) {
                        differences.add(about + "inherited from " + from.getId() + ", died " + died);
                    }
                });
            }
        }

        /** The hours the plan gives, else 20 where active by the flag or the convention; the earlier years alike. */
        private void checkHoldings(
                Person person, TosiRequest.Individual individual, Year year, String about, List<String> differences) {
            var marked = new HashSet<CorporationId>();
            var held = new HashSet<CorporationId>();
            for (var c : plan.getCorporations()) {
                for (var h : c.getShareholders()) {
                    if (h.getHolderId()
                            .findPerson()
                            .filter(person.getId()::equals)
                            .isPresent()) {
                        held.add(c.getId());
                        if (h.isActiveInBusiness()) {
                            marked.add(c.getId());
                        }
                    }
                    // A trust's shares are its settlor's before they go in and its beneficiaries' once rolled out.
                    h.getHolderId()
                            .findTrust()
                            .flatMap(id -> plan.getTrusts().stream()
                                    .filter(t -> t.getId().equals(id))
                                    .findFirst())
                            .filter(t -> t.findSettlorId()
                                            .filter(person.getId()::equals)
                                            .isPresent()
                                    || t.getBeneficiaries().stream()
                                            .anyMatch(b -> b.getBeneficiaryId().equals(person.getId())))
                            .ifPresent(_ -> held.add(c.getId()));
                }
                c.findFreeze()
                        .ifPresent(f -> f.getShareholders().stream()
                                .filter(h -> h.getHolderId()
                                        .findPerson()
                                        .filter(person.getId()::equals)
                                        .isPresent())
                                .findFirst()
                                .ifPresent(_ -> held.add(c.getId())));
            }
            var beneath = beneath(marked);
            var hoursWorked = person instanceof Taxpayer t ? t.getHoursWorked() : List.<Taxpayer.HoursWorked>of();
            var activeIn = person instanceof Taxpayer t ? t.getActiveIn() : List.<CorporationId>of();
            var worked = hoursWorked.stream()
                    .map(Taxpayer.HoursWorked::getCorporationId)
                    .collect(Collectors.toSet());
            for (var holding : individual.getHoldings()) {
                var c = holding.getCorporationId();
                if (!corporations.contains(c)) {
                    differences.add(about + "a holding in " + c + ", not the plan's");
                    continue;
                }
                if (!held.contains(c) && !beneath.contains(c) && !activeIn.contains(c) && !worked.contains(c)) {
                    differences.add(about + "a holding in " + c + ", neither held, active nor worked in");
                }
                // A taxpayer active in it without shares marked active is so only for a trust's payouts.
                if (activeIn.contains(c) && !marked.contains(c) && !beneath.contains(c)) {
                    continue;
                }
                boolean active = marked.contains(c) || beneath.contains(c);
                var given = hoursWorked.stream()
                        .filter(w -> w.getCorporationId().equals(c))
                        .toList();
                BigDecimal hours = given.stream()
                        .filter(w -> w.getYear().equals(year))
                        .map(Taxpayer.HoursWorked::getAverageWeeklyHours)
                        .findFirst()
                        .orElse(active ? ACTIVE_HOURS : BigDecimal.ZERO);
                if (holding.getAverageWeeklyHours().compareTo(hours) != 0) {
                    differences.add(about + c + " " + holding.getAverageWeeklyHours() + " hours, the plan's " + hours);
                }
                var entered = plan.getCorporations().stream()
                        .filter(k -> k.getId().equals(c))
                        .findFirst()
                        .orElseThrow();
                Year first = Year.from(plan.getStartDate());
                // An earlier year given counts at 20 hours or more; one not given, active: in the plan where the
                // business runs that year; before it from 18, where it ran then (from its start, one starting in the
                // plan's first year taken as already running).
                long years = 0;
                for (Year y = Year.of(person.getBirthDate().getYear()); y.isBefore(year); y = y.plusYears(1)) {
                    Year at = y;
                    var hoursThen = given.stream()
                            .filter(w -> w.getYear().equals(at))
                            .map(Taxpayer.HoursWorked::getAverageWeeklyHours)
                            .findFirst();
                    if (hoursThen.isPresent()) {
                        years += hoursThen.get().compareTo(ACTIVE_HOURS) >= 0 ? 1 : 0;
                    } else if (active && y.isBefore(first)) {
                        var income = entered.getBusinessIncome();
                        Year start = income == null
                                ? null
                                : income.findStartDate().map(Year::from).orElse(first);
                        boolean ran = entered.isSpecifiedInvestmentBusiness()
                                || (start != null
                                        && !start.isAfter(first)
                                        && (start.equals(first) || !y.isBefore(start)));
                        years += ran && y.getValue() >= person.getBirthDate().getYear() + 18 ? 1 : 0;
                    } else if (active) {
                        years += carriesOnBusiness(entered, y) ? 1 : 0;
                    }
                }
                if (holding.getPriorYearsActivelyEngaged() != years) {
                    differences.add(about + c + " " + holding.getPriorYearsActivelyEngaged() + " earlier years, the "
                            + "plan's " + years);
                }
            }
            for (var c : beneath) {
                if (individual.getHoldings().stream()
                        .noneMatch(h -> h.getCorporationId().equals(c))) {
                    differences.add(about + "no holding in " + c + ", beneath one marked active");
                }
            }
            for (var c : worked) {
                if (individual.getHoldings().stream()
                        .noneMatch(h -> h.getCorporationId().equals(c))) {
                    differences.add(about + "no holding in " + c + ", the plan's hours worked in it");
                }
            }
        }

        private void checkCorporations(
                List<TosiRequest.Corporation> asked, Year year, String about, List<String> differences) {
            var ids = asked.stream().map(TosiRequest.Corporation::getId).collect(Collectors.toSet());
            if (!ids.equals(corporations)) {
                differences.add(about + "corporations " + ids + ", the plan's " + corporations);
            }
            var byId = new HashMap<CorporationId, Corporation>();
            plan.getCorporations().forEach(c -> byId.put(c.getId(), c));
            for (var c : asked) {
                var entered = byId.get(c.getId());
                if (entered == null) {
                    continue;
                }
                if (c.isCarriesOnBusiness() != carriesOnBusiness(entered, year)) {
                    differences.add(about + c.getId() + " carriesOnBusiness " + c.isCarriesOnBusiness());
                }
                var facts = entered.findExcludedSharesFacts();
                if (c.isServicesIncome()
                                != facts.filter(Corporation.ExcludedSharesFacts::isServicesIncome)
                                        .isPresent()
                        || c.isProfessionalCorporation()
                                != facts.filter(Corporation.ExcludedSharesFacts::isProfessionalCorporation)
                                        .isPresent()) {
                    differences.add(about + c.getId() + " services or professional facts not the plan's");
                }
                var engaged = new HashSet<PersonId>();
                entered.getShareholders().stream()
                        .filter(Corporation.Shareholder::isActiveInBusiness)
                        .flatMap(h -> h.getHolderId().findPerson().stream())
                        .forEach(engaged::add);
                plan.getTaxpayers().stream()
                        .filter(t -> t.getActiveIn().contains(c.getId()))
                        .forEach(t -> engaged.add(t.getId()));
                if (!Set.copyOf(c.getActivelyEngaged()).equals(engaged)) {
                    differences.add(about + c.getId() + " actively engaged " + c.getActivelyEngaged() + ", the plan's "
                            + engaged);
                }
                for (var holder : c.getShareholders()) {
                    if (holder.findPersonId().filter(this::personOrBeneficiary).isEmpty()
                            && holder.findCorporationId()
                                    .filter(corporations::contains)
                                    .isEmpty()) {
                        differences.add(about + c.getId() + " held by " + holder + ", not the plan's");
                    }
                }
            }
        }

        private boolean personOrBeneficiary(PersonId id) {
            return people.contains(id)
                    || plan.getTrusts().stream()
                            .flatMap(t -> t.getBeneficiaries().stream())
                            .map(Trust.Beneficiary::getBeneficiaryId)
                            .anyMatch(id::equals);
        }

        /** Its business income's years or, a specified investment business, every year; either to its closing. */
        private boolean carriesOnBusiness(Corporation c, Year year) {
            var closing = Optional.ofNullable(closings.get(c.getId())).map(Year::from);
            if (closing.filter(year::isAfter).isPresent()) {
                return false;
            }
            if (c.isSpecifiedInvestmentBusiness()) {
                return true;
            }
            var income = c.getBusinessIncome();
            return income != null
                    && income.findStartDate()
                            .map(Year::from)
                            .filter(year::isBefore)
                            .isEmpty()
                    && income.findEndDate()
                            .map(Year::from)
                            .filter(year::isAfter)
                            .isEmpty();
        }

        /** The corporations those given hold the shares of, directly or through others, as the plan enters them. */
        private Set<CorporationId> beneath(Set<CorporationId> tops) {
            var found = new HashSet<CorporationId>();
            var pending = new ArrayDeque<>(tops);
            while (!pending.isEmpty()) {
                var holder = pending.pop();
                for (var c : plan.getCorporations()) {
                    if (c.getShareholders().stream()
                                    .anyMatch(h -> h.getHolderId()
                                            .findCorporation()
                                            .filter(holder::equals)
                                            .isPresent())
                            && found.add(c.getId())) {
                        pending.add(c.getId());
                    }
                }
            }
            return found;
        }

        private Optional<Taxpayer> taxpayer(PersonId id) {
            return plan.getTaxpayers().stream()
                    .filter(t -> t.getId().equals(id))
                    .findFirst();
        }

        private List<PeriodAbroad> ceased(PersonId id) {
            return taxpayer(id).flatMap(Taxpayer::findOas).stream()
                    .flatMap(oas -> oas.getPeriodsAbroad().stream())
                    .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE)
                    .toList();
        }

        /**
         * Not away on the year's last day: back by it (the day back is spent resident), or not yet gone; dying in the
         * year, immediately before the death ("specified individual" (a)): back before the day of the death, or gone
         * after it.
         */
        private boolean residentAtEnd(PersonId id, Year year) {
            var died =
                    Optional.ofNullable(deaths.get(id)).filter(d -> Year.from(d).equals(year));
            if (died.isPresent()) {
                LocalDate death = died.get();
                return ceased(id).stream()
                        .noneMatch(p -> !p.getFrom().isAfter(death)
                                && p.findTo()
                                        .filter(back -> back.isBefore(death))
                                        .isEmpty());
            }
            LocalDate last = year.atDay(year.length());
            return ceased(id).stream()
                    .noneMatch(p -> !p.getFrom().isAfter(last)
                            && p.findTo().filter(back -> !back.isAfter(last)).isEmpty());
        }

        /** Alive at some time in the year (dead before it, resident at no time in it), not away all of it. */
        private boolean residentAtSomeTime(PersonId id, Year year) {
            LocalDate first = year.atDay(1);
            var died = Optional.ofNullable(deaths.get(id));
            if (died.filter(first::isAfter).isPresent()) {
                return false;
            }
            // Dying in the year, resident at some time up to the death.
            LocalDate last = died.filter(d -> Year.from(d).equals(year)).orElse(year.atDay(year.length()));
            return ceased(id).stream()
                    .noneMatch(p -> !p.getFrom().isAfter(first)
                            && p.findTo().filter(back -> !back.isAfter(last)).isEmpty());
        }

        /** The plan names parents (a dependant's; with none named, the taxpayers), none resident at some time. */
        private boolean noParentResident(PersonId id, Year year) {
            if (taxpayer(id).isPresent()) {
                return false;
            }
            var named = plan.getRelationships().stream()
                    .flatMap(r -> Relationship.findParent(r).stream())
                    .filter(p -> p.getChildId().equals(id))
                    .map(ParentRelationship::getParentId)
                    .toList();
            var parents = named.isEmpty()
                    ? plan.getTaxpayers().stream().map(Taxpayer::getId).toList()
                    : named;
            return parents.stream().noneMatch(parent -> residentAtSomeTime(parent, year));
        }
    }
}
