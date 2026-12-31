package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.cpp.CppServiceCanadaEstimate;
import com.jagsits.financial.planning.person.EarningsCppPension;
import com.jagsits.financial.planning.person.EstimateCppPension;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each plan's CPP request for the page (CppRequests.pageRequest, Fill from plan) against what the plan says: the
 * first taxpayer with CPP, their birth date, the plan's start year and inflation, the source the plan gives (the
 * statement's years before the start, its family allowance months and disabilities as given; or Service Canada's
 * estimate at 65), each start age with the plan's first payment's in detail, and the election to stop where the plan's
 * CPP stops contributing. And the projection's use: where the plan's first payment is the month after a birthday, no
 * disability or s. 70(2) start, no sharing, and the person lives through its year, the page's pension at that age is
 * what the projection pays each month of it.
 */
final class CppRequestsChecks implements WithAssertions {

    @Autowired
    CppCalculator calculator;

    final JsonMapper json = Json.mapper();

    /** The plans theMappedRequestGivesWhatTheProjectionPays compared with a statement and pay by month. */
    private final Set<String> checkedByMonth = ConcurrentHashMap.newKeySet();

    /** The plans it compared with an election to stop. */
    private final Set<String> checkedElected = ConcurrentHashMap.newKeySet();

    /**
     * Where every plan ran, dealt to {@code shards} classes in one run, the comparison reached at least one of each kind
     * it's there for: each shard writes the plans it reached to {@code dir} (the run's own), and the one that finds
     * every shard's there asserts over all of them ({@link ShardLines}); a run of some of the shards proves nothing
     * either way.
     */
    void theShardsReachedThePlansItsFor(Path dir, int shard, int shards) throws IOException {
        var lines = new ArrayList<String>();
        checkedByMonth.forEach(label -> lines.add("M " + label));
        checkedElected.forEach(label -> lines.add("E " + label));
        var all = ShardLines.ofEveryShard(dir, shard, shards, lines);
        if (all.isEmpty()) {
            return;
        }
        var byMonth = new HashSet<String>();
        var elected = new HashSet<String>();
        for (var line : all.get()) {
            (line.startsWith("M ") ? byMonth : elected).add(line.substring(2));
        }
        assertReached(byMonth, elected);
    }

    private void assertReached(Set<String> byMonth, Set<String> elected) {
        assertThat(byMonth)
                .as("plans compared with a statement and pay by month")
                .isNotEmpty();
        assertThat(elected).as("plans compared with an election to stop").isNotEmpty();
    }

    void theMappedRequestIsThePlans(PlanCase plan) {
        var request = plan.request();
        var person = withCpp(request);
        if (person == null) {
            return;
        }
        var cpp = person.findCpp().orElseThrow();
        var mapped = mapped(plan, person);
        var projected = plan.projectionTree();
        Year start = Year.from(
                LocalDate.parse(projected.path("summary").path("startDate").asString()));
        assertThat(mapped.getBirthDate()).isEqualTo(person.getBirthDate());
        assertThat(mapped.findAsOfYear()).contains(start);
        assertThat(mapped.getInflationRate()).isEqualTo(request.getAssumptions().getInflationRate());
        switch (cpp) {
            case EarningsCppPension earnings -> {
                assertThat(mapped.getSource()).isInstanceOf(CppEarningsRecord.class);
                var record = (CppEarningsRecord) mapped.getSource();
                earnings.getEarnings().forEach((year, amount) -> {
                    if (year.isBefore(start)) {
                        assertThat(record.getEarnings()).containsEntry(year, amount);
                    }
                });
                assertThat(record.getEarnings().keySet())
                        .allSatisfy(year -> assertThat(year).isLessThan(start));
                assertThat(record.getIncomeReceived().keySet())
                        .allSatisfy(month -> assertThat(Year.from(month)).isGreaterThanOrEqualTo(start));
                assertThat(record.getDisabilities()).hasSameSizeAs(earnings.getDisabilities());
                assertThat(record.findFutureEarnings()).isEmpty();
            }
            case EstimateCppPension estimate -> {
                assertThat(mapped.getSource()).isInstanceOf(CppServiceCanadaEstimate.class);
                var given = (CppServiceCanadaEstimate) mapped.getSource();
                assertThat(given.getAnnualAt65()).isEqualTo(estimate.getAnnualAt65());
                // EACH_AGE gives no post-retirement benefit, all an estimate's months are for.
                assertThat(given.getIncomeReceived()).isEmpty();
            }
        }
        var each = (CppCalculator.EachAge) mapped.getStarts();
        assertThat(each.findElectedToStop().isPresent()).isEqualTo(cpp.isStopsContributing());
        assertThat(each.findDetailStartAge()).isPresent();
    }

    void theMappedRequestGivesWhatTheProjectionPays(PlanCase plan) {
        var request = plan.request();
        var person = withCpp(request);
        if (person == null
                || request.isCppSharing()
                || person.findCpp()
                        .filter(c -> c instanceof EarningsCppPension e
                                && !e.getDisabilities().isEmpty())
                        .isPresent()) {
            return;
        }
        var mapped = mapped(plan, person);
        int age = ((CppCalculator.EachAge) mapped.getStarts())
                .findDetailStartAge()
                .orElseThrow();
        YearMonth first = YearMonth.from(person.getBirthDate().plusYears(age)).plusMonths(1);
        var projected = plan.projectionTree();
        var year = year(projected, Year.from(first));
        // The plan's own first payment, a month after a birthday, in a year it lives through: only then is the page's
        // start age the plan's.
        if (year == null
                || !first.equals(pensionStart(projected, person))
                || !died(projected, person)
                        .isAfter(first.atEndOfMonth().withMonth(12).withDayOfMonth(31))) {
            return;
        }
        BigDecimal projection = year.path("household")
                .path("governmentPensions")
                .path(person.getId().value())
                .path("nominal")
                .path("cpp")
                .path("retirement")
                .decimalValue();
        // A pattern switch, not instanceof (docs/code.md, Value classes).
        //noinspection SwitchStatementWithTooFewBranches
        var estimates = switch (calculator.calculate(mapped)) {
            case CppCalculator.EachAgeResponse r -> r.estimates();
            default -> throw new IllegalStateException("An EACH_AGE request's response");
        };
        var at = estimates.stream()
                .filter(e -> e.pension().startAge() == age)
                .findFirst()
                .orElseThrow();
        if (!at.pension().firstPayment().equals(first)) {
            return;
        }
        if (mapped.getSource() instanceof CppEarningsRecord record
                && !record.getIncomeReceived().isEmpty()) {
            checkedByMonth.add(plan.label());
        }
        if (mapped.getStarts().findElectedToStop().isPresent()) {
            checkedElected.add(plan.label());
        }
        BigDecimal months = BigDecimal.valueOf(13L - first.getMonthValue());
        assertThat(at.pension().nominal().monthly().amount().multiply(months))
                .as(plan.label())
                .isEqualByComparingTo(projection);
    }

    /** The person's death in the projection; with none, after any year. */
    private static LocalDate died(JsonNode projected, Taxpayer person) {
        for (var e : projected.path("summary").path("events")) {
            var event = e.path("event");
            if (event.path("_type").asString().equals("Death")
                    && event.path("personId").asString().equals(person.getId().value())) {
                return LocalDate.parse(event.path("date").asString());
            }
        }
        return LocalDate.MAX;
    }

    /** The month the projection first pays the person's CPP. */
    private static @Nullable YearMonth pensionStart(JsonNode projected, Taxpayer person) {
        for (var e : projected.path("summary").path("events")) {
            var event = e.path("event");
            if (event.path("_type").asString().equals("PensionStart")
                    && event.path("pension").asString().equals("CPP")
                    && event.path("personId").asString().equals(person.getId().value())) {
                return YearMonth.from(LocalDate.parse(event.path("date").asString()));
            }
        }
        return null;
    }

    private static @Nullable JsonNode year(JsonNode projected, Year year) {
        for (var y : projected.path("years")) {
            if (y.path("year").asInt() == year.getValue()) {
                return y;
            }
        }
        return null;
    }

    /** The plan's first taxpayer with CPP; none without. */
    private static @Nullable Taxpayer withCpp(ProjectionRequest request) {
        return request.getTaxpayers().stream()
                .filter(p -> p.findCpp().isPresent())
                .findFirst()
                .orElse(null);
    }

    private CppEstimateRequest mapped(PlanCase plan, Taxpayer person) {
        var mapped = plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                        .personId(person.getId())
                        .build())
                .cpp();
        assertThat(mapped).as("the person's CPP request").isNotNull();
        return mapped;
    }
}
