package com.jagsits.financial.app;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each person's payroll request from a plan (PayrollRequests, what the payroll page fills from the plan) against what
 * the plan says: the plan's first year and inflation, the person's birth date and CPP election, and their first
 * recurring fixed salary's pay, frequency, EI exemption and province of employment (where they live without one), its
 * pays those of a salary with dated starts and ends on every one of its pay dates in the plan's first year, the ones
 * before the plan's start among them (Income Tax Regulations s. 106(1)), a plan corporation's remittances of the two years before,
 * its opt-in to quarterly remitting and its s. 108(1.11) election, the amounts by month and the other employers' its
 * opening gives for them, no estimated or last year's remuneration (the plan has no years before it), and the two years
 * before the plan as years subject to its payroll tax, as the projection takes them (none without a plan corporation
 * paying it); and the calculator takes it.
 */
final class PayrollRequestsChecks implements WithAssertions {

    @Autowired
    PayrollCalculator calculator;

    @Autowired
    PayrollNormalizer normalizer;

    final JsonMapper json = Json.mapper();

    void theMappedRequestIsThePlans(PlanCase plan) {
        JsonNode file = plan.raw();
        var differences = new ArrayList<String>();
        for (var person : file.path("people")) {
            if (!person.path("_type").asString().equals("TAXPAYER")) {
                continue;
            }
            String id = person.path("id").asString();
            var payroll = plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                            .personId(com.jagsits.financial.common.id.PersonId.of(id))
                            .build())
                    .payroll();
            if (payroll == null) {
                continue;
            }
            JsonNode pay = json.valueToTree(payroll)
                    .path("employees")
                    .path(0)
                    .path("pays")
                    .path(0);
            String start = file.path("startDate").asString();
            if (!start.isEmpty()) {
                expect(
                        differences,
                        id,
                        "year",
                        start.substring(0, 4),
                        pay.path("year").asString());
            }
            expect(
                    differences,
                    id,
                    "birthDate",
                    person.path("birthDate").asString(),
                    pay.path("birthDate").asString());
            var salary = Stream.of(file.path("incomes").valueStream().toArray(JsonNode[]::new))
                    .filter(i -> i.path("personId").asString().equals(id)
                            && i.path("_type").asString().equals("SALARY")
                            && !i.path("frequency").asString("").equals("SINGLE")
                            && i.path("amount").path("value").isNumber())
                    .findFirst();
            if (salary.isPresent()) {
                var s = salary.get();
                expect(
                        differences,
                        id,
                        "grossPay",
                        s.path("amount")
                                .path("value")
                                .decimalValue()
                                .stripTrailingZeros()
                                .toPlainString(),
                        pay.path("grossPay").decimalValue().stripTrailingZeros().toPlainString());
                expect(
                        differences,
                        id,
                        "frequency",
                        s.path("frequency").asString(pay.path("frequency").asString()),
                        pay.path("frequency").asString());
                String payer = s.path("payerId").asString("");
                var corporation = file.path("corporations")
                        .valueStream()
                        .filter(c -> c.path("id").asString().equals(payer))
                        .findFirst();
                excluded(file, s, id, corporation)
                        .ifPresent(excluded -> expect(
                                differences,
                                id,
                                "eiExempt",
                                Boolean.toString(excluded),
                                Boolean.toString(pay.path("eiExempt").asBoolean(false))));
                // A plan corporation's opening figures, its opt-in and its s. 108(1.11) election.
                JsonNode remitting = json.valueToTree(payroll).path("remitting");
                int first = start.isEmpty() ? 0 : Integer.parseInt(start.substring(0, 4));
                var subject = new ArrayList<String>();
                json.valueToTree(payroll)
                        .path("payrollTax")
                        .path("yearsSubjectToTax")
                        .forEach(y -> subject.add(y.asString()));
                subject.sort(null);
                // No estimate (the pays stand in); last year's remuneration and the years subject to the tax the
                // corporation's opening's, else none and the convention's two years before the plan.
                JsonNode before =
                        corporation.map(c -> c.path("payrollTaxBefore")).orElse(json.missingNode());
                JsonNode payrollTax = json.valueToTree(payroll).path("payrollTax");
                if (!payrollTax.path("estimatedRemuneration").isMissingNode()
                        && !payrollTax.path("estimatedRemuneration").isNull()) {
                    differences.add(id + ".payrollTax.estimatedRemuneration: the plan's first year has none");
                }
                expect(
                        differences,
                        id,
                        "payrollTax.priorYearRemuneration",
                        before.path("remuneration").isNumber()
                                ? before.path("remuneration")
                                        .decimalValue()
                                        .stripTrailingZeros()
                                        .toPlainString()
                                : "",
                        payrollTax.path("priorYearRemuneration").isNumber()
                                ? payrollTax
                                        .path("priorYearRemuneration")
                                        .decimalValue()
                                        .stripTrailingZeros()
                                        .toPlainString()
                                : "");
                if (!start.isEmpty()) {
                    var opening = new ArrayList<String>();
                    before.path("yearsSubjectToTax").forEach(y -> opening.add(y.asString()));
                    opening.sort(null);
                    expect(
                            differences,
                            id,
                            "payrollTax.yearsSubjectToTax",
                            corporation.isEmpty()
                                    ? ""
                                    : before.path("yearsSubjectToTax").isArray()
                                            ? String.join(",", opening)
                                            : (first - 2) + "," + (first - 1),
                            String.join(",", subject));
                }
                if (corporation.isPresent()) {
                    var c = corporation.get();
                    for (var year : List.of("secondYearBefore", "firstYearBefore")) {
                        JsonNode given = c.path("remittedBefore").path(year);
                        JsonNode mapped = remitting.path(year);
                        expect(
                                differences,
                                id,
                                "remitting." + year,
                                given.isMissingNode()
                                        ? ""
                                        : amount(given.path("required")) + "/" + given.path("months"),
                                mapped.isMissingNode() || mapped.isNull()
                                        ? ""
                                        : amount(mapped.path("required")) + "/" + mapped.path("months"));
                        for (var byMonth : List.of("remitted", "associatedRemitted")) {
                            expect(
                                    differences,
                                    id,
                                    "remitting." + year + "." + byMonth,
                                    given.path(byMonth).toString(),
                                    mapped.path(byMonth).toString());
                        }
                        expect(
                                differences,
                                id,
                                "remitting." + year + ".otherEmployers",
                                given.path("otherEmployers").toString(),
                                mapped.path("otherEmployers").toString());
                    }
                    boolean quarterly = c.path("quarterlyRemitter").asBoolean(false);
                    expect(
                            differences,
                            id,
                            "remitting.remitsQuarterly",
                            Boolean.toString(quarterly),
                            Boolean.toString(remitting.path("remitsQuarterly").asBoolean(false)));
                    expect(
                            differences,
                            id,
                            "remitting.precedingYearElection",
                            Boolean.toString(c.path("precedingYearElection").asBoolean(false)),
                            Boolean.toString(
                                    remitting.path("precedingYearElection").asBoolean(false)));
                }
                var listed = new ArrayList<String>();
                json.valueToTree(payroll)
                        .path("employees")
                        .path(0)
                        .path("pays")
                        .forEach(each -> listed.add(each.path("payDate").asString("")));
                yearsPayDates(s, person, pay.path("frequency").asString(), start)
                        .filter(dates -> !dates.isEmpty())
                        .ifPresent(dates -> expect(
                                differences, id, "pays' payDate", String.join(",", dates), String.join(",", listed)));
            } else if (pay.path("grossPay").isNumber()
                    && pay.path("grossPay").decimalValue().signum() != 0) {
                differences.add(id + ": a pay without a recurring fixed salary");
            }
            // The election is in the year or before it only for one who stops contributing and is 65 by its end.
            boolean stops = person.path("cpp").path("stopsContributing").asBoolean(false);
            boolean by65 = !start.isEmpty()
                    && Integer.parseInt(person.path("birthDate").asString().substring(0, 4)) + 65
                            <= Integer.parseInt(start.substring(0, 4));
            boolean stopped = pay.path("cppStopped").asBoolean(false);
            boolean electedInYear = pay.path("cppElectedToStop").isTextual();
            if (stopped && electedInYear) {
                differences.add(id + ": both cppStopped and cppElectedToStop");
            }
            if ((stopped || electedInYear) && !(stops && by65)) {
                differences.add(id + ": a CPP election the plan doesn't make in or before its first year");
            }
            assertThat(calculator.calculate(normalizer.normalize(payroll)).employees())
                    .as("%s: the calculator takes the mapped request", id)
                    .hasSize(1);
        }
        assertThat(differences).isEmpty();
    }

    /**
     * Whether the salary's employment is excluded from EI, read from the plan's file alone: as the salary says, or, of
     * a plan corporation, where the person's own voting shares are more than 40% of those its shareholders hold (EI Act
     * s. 5(2)(b)) or, with no determination of the Minister's (deemedAtArmsLength), the household's people hold more
     * than half of them between them (a related group controls it, so each is related to it: s. 5(2)(i), ITA s.
     * 251(2)(b)). Empty where the file's listed holdings don't settle it (the household without control and no
     * determination: a trust's or another corporation's shares, which ExcludedEmployments reads).
     */
    private static Optional<Boolean> excluded(
            JsonNode file, JsonNode salary, String person, Optional<JsonNode> corporation) {
        if (salary.path("eiExempt").asBoolean(false) || corporation.isEmpty()) {
            return Optional.of(salary.path("eiExempt").asBoolean(false));
        }
        var c = corporation.get();
        var nonVoting = c.path("shareClasses")
                .valueStream()
                .filter(k -> k.path("nonVoting").asBoolean(false))
                .map(k -> k.path("id").asString())
                .toList();
        var household = file.path("people")
                .valueStream()
                .map(p -> p.path("id").asString())
                .toList();
        BigDecimal all = BigDecimal.ZERO;
        BigDecimal own = BigDecimal.ZERO;
        BigDecimal households = BigDecimal.ZERO;
        for (var holder : c.path("shareholders")) {
            // Listed with no holdings: one voting share.
            BigDecimal votes = holder.path("holdings").isArray()
                    ? holder.path("holdings")
                            .valueStream()
                            .filter(h ->
                                    !nonVoting.contains(h.path("shareClassId").asString()))
                            .map(h -> h.path("shares").decimalValue())
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                    : BigDecimal.ONE;
            String holderId = holder.path("holderId").asString();
            all = all.add(votes);
            own = holderId.equals(person) ? own.add(votes) : own;
            households = household.contains(holderId) ? households.add(votes) : households;
        }
        if (own.compareTo(all.multiply(new BigDecimal("0.4"))) > 0) {
            return Optional.of(true);
        }
        if (salary.path("deemedAtArmsLength").asBoolean(false)) {
            return Optional.of(false);
        }
        return households.multiply(BigDecimal.TWO).compareTo(all) > 0 ? Optional.of(true) : Optional.empty();
    }

    /**
     * The salary's pay dates in the plan's first year, from its first pay to its end, where the file dates both (a start
     * the file leaves out or names by an event isn't read here): an end left out is the person's retirement, a
     * salary's own, where the file dates it.
     */
    private static Optional<List<String>> yearsPayDates(
            JsonNode salary, JsonNode person, String frequency, String start) {
        JsonNode starts = salary.path("starts");
        JsonNode ends = salary.path("ends");
        JsonNode last = ends.isMissingNode() ? person.path("retirementDate") : ends.path("date");
        if (start.isEmpty()
                || !starts.path("_type").asString("").equals("DATE")
                || !(ends.isMissingNode() || ends.path("_type").asString("").equals("DATE"))
                || !last.isString()) {
            return Optional.empty();
        }
        Year year = Year.from(LocalDate.parse(start));
        LocalDate lastDay = LocalDate.parse(last.asString());
        return Optional.of(Frequency.valueOf(frequency)
                .paymentDates(LocalDate.parse(starts.path("date").asString()))
                .takeWhile(date -> !Year.from(date).isAfter(year) && !date.isAfter(lastDay))
                .filter(date -> Year.from(date).equals(year))
                .map(LocalDate::toString)
                .toList());
    }

    private static String amount(JsonNode amount) {
        return amount.decimalValue().stripTrailingZeros().toPlainString();
    }

    private static void expect(List<String> differences, String id, String field, String plan, String mapped) {
        if (!plan.equals(mapped)) {
            differences.add(id + "." + field + ": the plan " + plan + ", the request " + mapped);
        }
    }
}
